package com.lalilu.lmusic.impl

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.lalilu.lhistory.entity.DailyListening
import com.lalilu.lhistory.entity.HistoryDay
import com.lalilu.lhistory.entity.LHistory
import com.lalilu.lhistory.entity.ListeningStats
import com.lalilu.lhistory.repository.ILHistoryDatabase
import com.lalilu.lhistory.repository.LHistoryDao
import com.lalilu.lmedia.data.database.AudioLibraryCounts
import com.lalilu.lmedia.data.database.ILMediaDatabase
import com.lalilu.lmedia.data.database.LAlbumDao
import com.lalilu.lmedia.data.database.LArtistDao
import com.lalilu.lmedia.data.database.LAudioDao
import com.lalilu.lmedia.data.database.LFolderDao
import com.lalilu.lmedia.data.database.LGenreDao
import com.lalilu.lmedia.data.database.LMediaDao
import com.lalilu.lmedia.data.database.PlaybackFailureDao
import com.lalilu.lmedia.data.database.relation.CrossRefLAudioXAlbum
import com.lalilu.lmedia.data.database.relation.CrossRefLAudioXGenre
import com.lalilu.lmedia.data.database.relation.CrossRefLAudioXLArtist
import com.lalilu.lmedia.data.database.relation.QueryLAlbumWithAudios
import com.lalilu.lmedia.data.database.relation.QueryLArtistWithAudios
import com.lalilu.lmedia.data.database.relation.QueryLAudioWithRelations
import com.lalilu.lmedia.data.database.relation.QueryLGenreWithAudios
import com.lalilu.lmedia.data.entity.LAlbumEntity
import com.lalilu.lmedia.data.entity.LArtistEntity
import com.lalilu.lmedia.data.entity.LAudioEntity
import com.lalilu.lmedia.data.entity.LFolderEntity
import com.lalilu.lmedia.data.entity.LGenreEntity
import com.lalilu.lmedia.data.entity.PlaybackFailureEntity
import com.lalilu.lplaylist.entity.LPlaylist
import com.lalilu.lplaylist.repository.ILPlaylistDatabase
import com.lalilu.lplaylist.repository.LPlaylistDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.koin.core.annotation.Single

/**
 * mingwX64（Windows 原生桌面端）的数据层：不落盘，全部放在内存里。
 *
 * `androidx.room3` 与 `androidx.sqlite` 都没有 Windows 原生产品，KSP 也不支持 Kotlin/Native，
 * 所以 native 端没有 Room 可生成的实现类。这里用普通 Kotlin 结构顶替同一批接口：
 *
 * - 写操作真的写进内存（媒体库共享一份 [MediaLibraryStore] 快照，历史 / 歌单 / 失败记录各自一份）；
 * - 读操作从同一份内存状态派生 `Flow`，或者直接读当前值；
 * - 需要 `PagingSource` 的地方给一个按内存列表切片的分页实现。
 *
 * 关掉应用数据全部丢失，这是 native 桌面端当前阶段接受的取舍（见
 * `docs/desktop-native-migration.md`）。
 */
class MingwDatabase : ILMediaDatabase, ILHistoryDatabase, ILPlaylistDatabase {
    private val mediaStore = MediaLibraryStore()

    private val audioDaoImpl: LAudioDao = InMemoryAudioDao(mediaStore)
    private val playbackFailureDaoImpl: PlaybackFailureDao = InMemoryPlaybackFailureDao()
    private val artistDaoImpl: LArtistDao = InMemoryArtistDao(mediaStore)
    private val albumDaoImpl: LAlbumDao = InMemoryAlbumDao(mediaStore)
    private val genreDaoImpl: LGenreDao = InMemoryGenreDao(mediaStore)
    private val folderDaoImpl: LFolderDao = InMemoryFolderDao(mediaStore)
    private val mediaDaoImpl: LMediaDao = InMemoryMediaDao(mediaStore)
    private val historyDaoImpl: LHistoryDao = InMemoryHistoryDao()
    private val playlistDaoImpl: LPlaylistDao = InMemoryPlaylistDao()

    override fun playbackFailureDao(): PlaybackFailureDao = playbackFailureDaoImpl
    override fun audioDao(): LAudioDao = audioDaoImpl
    override fun artistDao(): LArtistDao = artistDaoImpl
    override fun albumDao(): LAlbumDao = albumDaoImpl
    override fun genreDao(): LGenreDao = genreDaoImpl
    override fun folderDao(): LFolderDao = folderDaoImpl
    override fun mediaDao(): LMediaDao = mediaDaoImpl
    override fun historyDao(): LHistoryDao = historyDaoImpl
    override fun playlistDao(): LPlaylistDao = playlistDaoImpl
}

/**
 * 纯内存数据库绑定。
 *
 * 注意：**不要**绑定 `LMusicDatabase::class`——那个类只存在于有 room3 制品的源集里（roomMain），
 * mingwX64 编译时它根本不存在。
 */
@Single(binds = [ILMediaDatabase::class, ILHistoryDatabase::class, ILPlaylistDatabase::class])
fun provideMingwDatabase(): MingwDatabase = MingwDatabase()

/* -------------------------------------------------------------------------------------------------
 * 媒体库内存状态
 * ------------------------------------------------------------------------------------------------- */

/**
 * 媒体库的一份不可变快照。
 *
 * 所有媒体类 DAO 共用同一个 [MediaLibraryStore]，每次写入整体替换快照，读操作从快照派生，
 * 这样 Flow 能自然收到变更。规模只有用户自己的曲库，不做索引优化。
 */
private data class MediaSnapshot(
    val audios: Map<String, LAudioEntity> = emptyMap(),
    val artists: Map<String, LArtistEntity> = emptyMap(),
    val albums: Map<String, LAlbumEntity> = emptyMap(),
    val genres: Map<String, LGenreEntity> = emptyMap(),
    val folders: Map<String, LFolderEntity> = emptyMap(),
    val artistRelations: List<CrossRefLAudioXLArtist> = emptyList(),
    val albumRelations: List<CrossRefLAudioXAlbum> = emptyList(),
    val genreRelations: List<CrossRefLAudioXGenre> = emptyList(),
) {
    /** song_id 是 l_audio 的主键，重复写入等价于 REPLACE。 */
    fun upsertAudios(values: List<LAudioEntity>): MediaSnapshot =
        copy(audios = audios + values.associateBy { it.playbackId })

    fun upsertArtists(values: List<LArtistEntity>): MediaSnapshot =
        copy(artists = artists + values.associateBy { it.id })

    fun upsertAlbums(values: List<LAlbumEntity>): MediaSnapshot =
        copy(albums = albums + values.associateBy { it.id })

    fun upsertGenres(values: List<LGenreEntity>): MediaSnapshot =
        copy(genres = genres + values.associateBy { it.id })

    fun upsertFolders(values: List<LFolderEntity>): MediaSnapshot =
        copy(folders = folders + values.associateBy { it.id })

    // 关系表的主键是 (实体 id, song_id)；REPLACE 语义下新写入的行覆盖旧行，
    // 所以把新行放在前面再去重。
    fun upsertArtistRelations(values: List<CrossRefLAudioXLArtist>): MediaSnapshot =
        copy(artistRelations = (values + artistRelations).distinctBy { it.artistId to it.songId })

    fun upsertAlbumRelations(values: List<CrossRefLAudioXAlbum>): MediaSnapshot =
        copy(albumRelations = (values + albumRelations).distinctBy { it.albumId to it.songId })

    fun upsertGenreRelations(values: List<CrossRefLAudioXGenre>): MediaSnapshot =
        copy(genreRelations = (values + genreRelations).distinctBy { it.genreId to it.songId })
}

/** 媒体类 DAO 共享的内存状态容器。 */
private class MediaLibraryStore {
    private val state = MutableStateFlow(MediaSnapshot())

    /** 供 Flow 查询使用，写入后订阅方会收到新快照。 */
    val snapshot: StateFlow<MediaSnapshot> = state.asStateFlow()

    /** 供 suspend 查询使用：拿当下这一份。 */
    val current: MediaSnapshot get() = state.value

    fun edit(block: (MediaSnapshot) -> MediaSnapshot) {
        state.update(block)
    }
}

/** 把一条音频补全成 Room `@Transaction` 查询原本会返回的关联结构。 */
private fun MediaSnapshot.audioRow(audio: LAudioEntity): QueryLAudioWithRelations {
    val artistIds = artistRelations.filter { it.songId == audio.playbackId }.map { it.artistId }
    val albumIds = albumRelations.filter { it.songId == audio.playbackId }.map { it.albumId }
    val genreIds = genreRelations.filter { it.songId == audio.playbackId }.map { it.genreId }

    return QueryLAudioWithRelations(
        audio = audio,
        artists = artistIds.mapNotNull(artists::get),
        albums = albumIds.mapNotNull(albums::get),
        genres = genreIds.mapNotNull(genres::get),
    )
}

private fun MediaSnapshot.artistRow(artist: LArtistEntity): QueryLArtistWithAudios =
    QueryLArtistWithAudios(
        artist = artist,
        audios = artistRelations.filter { it.artistId == artist.id }.mapNotNull { audios[it.songId] },
    )

private fun MediaSnapshot.albumRow(album: LAlbumEntity): QueryLAlbumWithAudios =
    QueryLAlbumWithAudios(
        album = album,
        audios = albumRelations.filter { it.albumId == album.id }.mapNotNull { audios[it.songId] },
    )

private fun MediaSnapshot.genreRow(genre: LGenreEntity): QueryLGenreWithAudios =
    QueryLGenreWithAudios(
        genre = genre,
        audios = genreRelations.filter { it.genreId == genre.id }.mapNotNull { audios[it.songId] },
    )

/* -------------------------------------------------------------------------------------------------
 * 媒体库 DAO
 * ------------------------------------------------------------------------------------------------- */

private class InMemoryAudioDao(
    private val store: MediaLibraryStore,
) : LAudioDao {
    override fun observeLibraryCounts(): Flow<AudioLibraryCounts> = store.snapshot.map { snapshot ->
        val total = snapshot.audios.size
        val available = snapshot.audios.values.count { it.available }
        AudioLibraryCounts(
            total = total,
            available = available,
            unavailable = total - available,
        )
    }

    override suspend fun insert(audio: LAudioEntity) {
        store.edit { it.upsertAudios(listOf(audio)) }
    }

    override suspend fun insertAll(audios: List<LAudioEntity>) {
        store.edit { it.upsertAudios(audios) }
    }

    override suspend fun update(audio: LAudioEntity) {
        store.edit { it.upsertAudios(listOf(audio)) }
    }

    override suspend fun delete(audio: LAudioEntity) {
        store.edit { it.copy(audios = it.audios - audio.playbackId) }
    }

    override fun getAllAudioWithRelations(): Flow<List<QueryLAudioWithRelations>> =
        store.snapshot.map { snapshot -> snapshot.audios.values.map(snapshot::audioRow) }

    override fun getAudiosWithRelations(ids: List<String>): Flow<List<QueryLAudioWithRelations>> =
        store.snapshot.map { snapshot ->
            snapshot.audios.values.filter { it.id in ids }.map(snapshot::audioRow)
        }

    override fun getAudiosByPlaybackIds(playbackIds: List<String>): Flow<List<LAudioEntity>> =
        store.snapshot.map { snapshot ->
            playbackIds.distinct().mapNotNull(snapshot.audios::get)
        }
}

private class InMemoryArtistDao(
    private val store: MediaLibraryStore,
) : LArtistDao {
    override suspend fun insert(artist: LArtistEntity) {
        store.edit { it.upsertArtists(listOf(artist)) }
    }

    override suspend fun insertAll(artists: List<LArtistEntity>) {
        store.edit { it.upsertArtists(artists) }
    }

    override suspend fun insertRelation(relations: List<CrossRefLAudioXLArtist>) {
        store.edit { it.upsertArtistRelations(relations) }
    }

    override suspend fun update(artist: LArtistEntity) {
        store.edit { it.upsertArtists(listOf(artist)) }
    }

    override suspend fun delete(artist: LArtistEntity) {
        store.edit { it.copy(artists = it.artists - artist.id) }
    }

    override fun getAllArtistWithAudios(): Flow<List<QueryLArtistWithAudios>> =
        store.snapshot.map { snapshot -> snapshot.artists.values.map(snapshot::artistRow) }

    override fun getArtistWithAudios(artistId: String): Flow<QueryLArtistWithAudios?> =
        store.snapshot.map { snapshot -> snapshot.artists[artistId]?.let(snapshot::artistRow) }

    override fun getArtistsWithAudios(artistIds: List<String>): Flow<List<QueryLArtistWithAudios>> =
        store.snapshot.map { snapshot ->
            artistIds.distinct().mapNotNull(snapshot.artists::get).map(snapshot::artistRow)
        }

    override fun getAudiosByArtist(artistId: String): Flow<List<LAudioEntity>> =
        store.snapshot.map { snapshot ->
            snapshot.artistRelations
                .filter { it.artistId == artistId }
                .mapNotNull { snapshot.audios[it.songId] }
        }

    override fun getArtistIdsByAudioIds(audioIds: List<String>): Flow<List<String>> =
        store.snapshot.map { snapshot ->
            snapshot.artistRelations.filter { it.songId in audioIds }.map { it.artistId }
        }
}

private class InMemoryAlbumDao(
    private val store: MediaLibraryStore,
) : LAlbumDao {
    override suspend fun insert(album: LAlbumEntity) {
        store.edit { it.upsertAlbums(listOf(album)) }
    }

    override suspend fun insertAll(albums: List<LAlbumEntity>) {
        store.edit { it.upsertAlbums(albums) }
    }

    override suspend fun insertRelation(relations: List<CrossRefLAudioXAlbum>) {
        store.edit { it.upsertAlbumRelations(relations) }
    }

    override suspend fun update(album: LAlbumEntity) {
        store.edit { it.upsertAlbums(listOf(album)) }
    }

    override suspend fun delete(album: LAlbumEntity) {
        store.edit { it.copy(albums = it.albums - album.id) }
    }

    override fun getAllAlbumWithAudios(): Flow<List<QueryLAlbumWithAudios>> =
        store.snapshot.map { snapshot -> snapshot.albums.values.map(snapshot::albumRow) }

    override fun getAlbumWithAudios(id: String): Flow<QueryLAlbumWithAudios?> =
        store.snapshot.map { snapshot -> snapshot.albums[id]?.let(snapshot::albumRow) }

    override fun getAlbumsWithAudios(ids: List<String>): Flow<List<QueryLAlbumWithAudios>> =
        store.snapshot.map { snapshot ->
            ids.distinct().mapNotNull(snapshot.albums::get).map(snapshot::albumRow)
        }

    override fun getAudiosByAlbum(albumId: String): Flow<List<LAudioEntity>> =
        store.snapshot.map { snapshot ->
            snapshot.albumRelations
                .filter { it.albumId == albumId }
                .mapNotNull { snapshot.audios[it.songId] }
        }
}

private class InMemoryGenreDao(
    private val store: MediaLibraryStore,
) : LGenreDao {
    override suspend fun insert(genre: LGenreEntity) {
        store.edit { it.upsertGenres(listOf(genre)) }
    }

    override suspend fun insertAll(genres: List<LGenreEntity>) {
        store.edit { it.upsertGenres(genres) }
    }

    override suspend fun insertRelation(relations: List<CrossRefLAudioXGenre>) {
        store.edit { it.upsertGenreRelations(relations) }
    }

    override suspend fun update(genre: LGenreEntity) {
        store.edit { it.upsertGenres(listOf(genre)) }
    }

    override suspend fun delete(genre: LGenreEntity) {
        store.edit { it.copy(genres = it.genres - genre.id) }
    }

    override fun getAllGenreWithAudios(): Flow<List<QueryLGenreWithAudios>> =
        store.snapshot.map { snapshot -> snapshot.genres.values.map(snapshot::genreRow) }

    override fun getGenreWithAudios(id: String): Flow<QueryLGenreWithAudios?> =
        store.snapshot.map { snapshot -> snapshot.genres[id]?.let(snapshot::genreRow) }

    override fun getAudiosByGenre(genreId: String): Flow<List<LAudioEntity>> =
        store.snapshot.map { snapshot ->
            snapshot.genreRelations
                .filter { it.genreId == genreId }
                .mapNotNull { snapshot.audios[it.songId] }
        }
}

private class InMemoryFolderDao(
    private val store: MediaLibraryStore,
) : LFolderDao {
    override suspend fun insert(folder: LFolderEntity) {
        store.edit { it.upsertFolders(listOf(folder)) }
    }

    override suspend fun update(folder: LFolderEntity) {
        store.edit { it.upsertFolders(listOf(folder)) }
    }

    override suspend fun delete(folder: LFolderEntity) {
        store.edit { it.copy(folders = it.folders - folder.id) }
    }

    override fun getAllFolder(): Flow<List<LFolderEntity>> =
        store.snapshot.map { it.folders.values.toList() }

    override fun getFolder(id: String): Flow<LFolderEntity?> =
        store.snapshot.map { it.folders[id] }
}

private class InMemoryMediaDao(
    private val store: MediaLibraryStore,
) : LMediaDao {
    override suspend fun insertAudio(list: List<LAudioEntity>) {
        store.edit { it.upsertAudios(list) }
    }

    override suspend fun insertArtist(list: List<LArtistEntity>) {
        store.edit { it.upsertArtists(list) }
    }

    override suspend fun insertAlbum(list: List<LAlbumEntity>) {
        store.edit { it.upsertAlbums(list) }
    }

    override suspend fun insertGenre(list: List<LGenreEntity>) {
        store.edit { it.upsertGenres(list) }
    }

    override suspend fun insertArtistRelation(list: List<CrossRefLAudioXLArtist>) {
        store.edit { it.upsertArtistRelations(list) }
    }

    override suspend fun insertAlbumRelation(list: List<CrossRefLAudioXAlbum>) {
        store.edit { it.upsertAlbumRelations(list) }
    }

    override suspend fun insertGenreRelation(list: List<CrossRefLAudioXGenre>) {
        store.edit { it.upsertGenreRelations(list) }
    }

    override suspend fun getAudioBySource(source: String): List<LAudioEntity> =
        store.current.audios.values.filter { it.mediaSourceName == source }

    override suspend fun getAudioByIds(ids: List<String>): List<LAudioEntity> =
        store.current.audios.values.filter { it.id in ids }

    override suspend fun deleteArtistRelationsBySongIds(songIds: List<String>) {
        store.edit { snapshot ->
            snapshot.copy(artistRelations = snapshot.artistRelations.filterNot { it.songId in songIds })
        }
    }

    override suspend fun deleteAlbumRelationsBySongIds(songIds: List<String>) {
        store.edit { snapshot ->
            snapshot.copy(albumRelations = snapshot.albumRelations.filterNot { it.songId in songIds })
        }
    }

    override suspend fun deleteGenreRelationsBySongIds(songIds: List<String>) {
        store.edit { snapshot ->
            snapshot.copy(genreRelations = snapshot.genreRelations.filterNot { it.songId in songIds })
        }
    }

    // 关系表没有外键级联，悬空关系按“歌曲存在且可用”判断。
    override suspend fun deleteArtistRelationsWithoutAvailableAudio() {
        store.edit { snapshot ->
            snapshot.copy(
                artistRelations = snapshot.artistRelations
                    .filter { snapshot.audios[it.songId]?.available == true }
            )
        }
    }

    override suspend fun deleteAlbumRelationsWithoutAvailableAudio() {
        store.edit { snapshot ->
            snapshot.copy(
                albumRelations = snapshot.albumRelations
                    .filter { snapshot.audios[it.songId]?.available == true }
            )
        }
    }

    override suspend fun deleteGenreRelationsWithoutAvailableAudio() {
        store.edit { snapshot ->
            snapshot.copy(
                genreRelations = snapshot.genreRelations
                    .filter { snapshot.audios[it.songId]?.available == true }
            )
        }
    }

    override suspend fun deleteUnavailableAudios() {
        store.edit { snapshot -> snapshot.copy(audios = snapshot.audios.filterValues { it.available }) }
    }

    override suspend fun markAudiosFromRemovedSourcesUnavailable(activeSourceNames: List<String>) {
        val active = activeSourceNames.toSet()
        store.edit { snapshot ->
            snapshot.copy(
                audios = snapshot.audios.mapValues { (_, audio) ->
                    if (audio.mediaSourceName in active) audio else audio.copy(available = false)
                }
            )
        }
    }

    override suspend fun markAllAudiosUnavailable() {
        store.edit { snapshot ->
            snapshot.copy(audios = snapshot.audios.mapValues { (_, audio) -> audio.copy(available = false) })
        }
    }

    override suspend fun markAudiosFromSourceUnavailable(sourceName: String) {
        store.edit { snapshot ->
            snapshot.copy(
                audios = snapshot.audios.mapValues { (_, audio) ->
                    if (audio.mediaSourceName == sourceName) audio.copy(available = false) else audio
                }
            )
        }
    }

    override suspend fun deleteOrphanArtists() {
        store.edit { snapshot ->
            snapshot.copy(
                artists = snapshot.artists.filterKeys { id ->
                    snapshot.artistRelations.any { it.artistId == id }
                }
            )
        }
    }

    override suspend fun deleteOrphanAlbums() {
        store.edit { snapshot ->
            snapshot.copy(
                albums = snapshot.albums.filterKeys { id ->
                    snapshot.albumRelations.any { it.albumId == id }
                }
            )
        }
    }

    override suspend fun deleteOrphanGenres() {
        store.edit { snapshot ->
            snapshot.copy(
                genres = snapshot.genres.filterKeys { id ->
                    snapshot.genreRelations.any { it.genreId == id }
                }
            )
        }
    }
}

private class InMemoryPlaybackFailureDao : PlaybackFailureDao {
    private val state = MutableStateFlow<Map<String, PlaybackFailureEntity>>(emptyMap())

    override fun observeAll(): Flow<List<PlaybackFailureEntity>> =
        state.map { it.values.toList() }

    override suspend fun record(playbackId: String, reason: String, occurredAtMillis: Long) {
        val failure = PlaybackFailureEntity(
            playbackId = playbackId,
            reason = reason,
            occurredAtMillis = occurredAtMillis,
        )
        state.update { it + (playbackId to failure) }
    }

    override suspend fun clear(playbackId: String) {
        state.update { it - playbackId }
    }
}

/* -------------------------------------------------------------------------------------------------
 * 播放历史
 * ------------------------------------------------------------------------------------------------- */

private data class HistorySnapshot(
    val records: List<LHistory> = emptyList(),
    val days: List<HistoryDay> = emptyList(),
)

/** 与 `ORDER BY startTime DESC, id DESC` 一致。 */
private val HISTORY_ORDER: Comparator<LHistory> =
    compareByDescending<LHistory> { it.startTime }.thenByDescending { it.id }

private class InMemoryHistoryDao : LHistoryDao {
    private val state = MutableStateFlow(HistorySnapshot())

    override suspend fun recordCount(): Long = state.value.records.size.toLong()

    override suspend fun dayCount(): Long = state.value.days.size.toLong()

    override suspend fun save(history: LHistory): Long {
        // 自增主键语义：id 为 0 的视为新记录，分配当前最大值 + 1。
        val id = if (history.id > 0L) {
            history.id
        } else {
            (state.value.records.maxOfOrNull { it.id } ?: 0L) + 1L
        }
        state.update { snapshot ->
            snapshot.copy(records = snapshot.records.filterNot { it.id == id } + history.copy(id = id))
        }
        return id
    }

    override suspend fun update(vararg history: LHistory) {
        val incoming = history.associateBy { it.id }
        state.update { snapshot ->
            snapshot.copy(records = snapshot.records.map { incoming[it.id] ?: it })
        }
    }

    override suspend fun updateHistory(id: Long, duration: Long, repeatCount: Int, startTime: Long) {
        state.update { snapshot ->
            snapshot.copy(
                records = snapshot.records.map { record ->
                    if (record.id == id) {
                        record.copy(duration = duration, repeatCount = repeatCount, startTime = startTime)
                    } else {
                        record
                    }
                }
            )
        }
    }

    override suspend fun clearRecords() {
        state.update { it.copy(records = emptyList()) }
    }

    override suspend fun clearDays() {
        state.update { it.copy(days = emptyList()) }
    }

    override suspend fun saveDays(days: List<HistoryDay>) {
        state.update { snapshot ->
            // 主键是 (historyId, dayStart)
            val incoming = days.associateBy { it.historyId to it.dayStart }
            snapshot.copy(
                days = snapshot.days.filterNot { (it.historyId to it.dayStart) in incoming } + days
            )
        }
    }

    override fun statistics(from: Long, until: Long): Flow<ListeningStats> = state.map { snapshot ->
        // 与 SQL 的 INNER JOIN 一致：没有对应历史行的 day 不参与统计。
        val rows = snapshot.days
            .filter { it.dayStart >= from && it.dayStart < until }
            .mapNotNull { day ->
                snapshot.records.firstOrNull { it.id == day.historyId }?.let { record -> day to record }
            }
        ListeningStats(
            duration = rows.sumOf { it.first.duration },
            playCount = rows.sumOf { it.first.playCount },
            songCount = rows.map { it.second.contentId }.distinct().size,
        )
    }

    override fun dailyListening(from: Long, until: Long): Flow<List<DailyListening>> = state.map { snapshot ->
        // `toSortedMap` 是 JVM 专有扩展，native 上直接用 sortedBy 排 dayStart
        snapshot.days
            .filter { it.dayStart >= from && it.dayStart < until }
            .filter { day -> snapshot.records.any { it.id == day.historyId } }
            .groupBy { it.dayStart }
            .entries
            .sortedBy { it.key }
            .map { (dayStart, days) ->
                DailyListening(dayStart = dayStart, duration = days.sumOf { it.duration })
            }
    }

    override suspend fun delete(vararg history: LHistory) {
        val ids = history.map { it.id }.toSet()
        state.update { snapshot -> snapshot.copy(records = snapshot.records.filterNot { it.id in ids }) }
    }

    override fun getAllData(): PagingSource<Int, LHistory> = historyPagingSource {
        state.value.records.filter { it.duration >= 0L }.sortedWith(HISTORY_ORDER)
    }

    override fun getRange(from: Long, until: Long): PagingSource<Int, LHistory> = historyPagingSource {
        state.value.records
            .filter { it.duration >= 0L && it.startTime >= from && it.startTime < until }
            .sortedWith(HISTORY_ORDER)
    }

    override suspend fun getById(id: Long): LHistory? =
        state.value.records.firstOrNull { it.id == id }

    override suspend fun getLatestHistory(): LHistory? =
        state.value.records.maxByOrNull { it.id }

    override fun getFlow(limit: Int): Flow<List<LHistory>> = state.map { snapshot ->
        // 按 contentId 去重，只保留最近一条（等价于 SQL 里的 GROUP BY contentId + max(startTime)）
        snapshot.records
            .filter { it.duration >= 0L }
            .groupBy { it.contentId }
            .values
            .mapNotNull { records -> records.maxByOrNull { it.startTime } }
            .sortedWith(HISTORY_ORDER)
            .take(limit)
    }

    override fun getFlowWithCount(limit: Int): Flow<Map<LHistory, Int>> = state.map { snapshot ->
        snapshot.records
            .filter { it.duration >= 0L }
            .groupBy { it.contentId }
            .values
            .mapNotNull { records ->
                records.maxByOrNull { it.startTime }
                    ?.let { latest -> latest to records.sumOf { it.playCount } }
            }
            .sortedWith(compareByDescending<Pair<LHistory, Int>> { (history, _) -> history.startTime })
            .take(limit)
            .associate { (history, count) -> history to count }
    }

    override fun getFlowIdsMapWithCount(limit: Int): Flow<Map<String, Int>> = state.map { snapshot ->
        snapshot.records
            .filter { it.duration >= 0L }
            .groupBy { it.contentId }
            .entries
            .take(limit)
            .associate { (contentId, records) -> contentId to records.sumOf { it.playCount } }
    }

    override fun getFlowIdsMapWithLastTime(limit: Int): Flow<Map<String, Long>> = state.map { snapshot ->
        snapshot.records
            .filter { it.duration >= 0L }
            .groupBy { it.contentId }
            .entries
            .take(limit)
            .associate { (contentId, records) ->
                contentId to (records.maxOfOrNull { it.startTime } ?: 0L)
            }
    }
}

/** 按内存列表切片的分页实现：`key` 就是已经取到的条数。 */
private fun historyPagingSource(source: () -> List<LHistory>): PagingSource<Int, LHistory> =
    object : PagingSource<Int, LHistory>() {
        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, LHistory> {
            val rows = source()
            val offset = (params.key ?: 0).coerceAtLeast(0)
            if (offset >= rows.size) {
                return LoadResult.Page(data = emptyList<LHistory>(), prevKey = null, nextKey = null)
            }

            val end = minOf(offset + params.loadSize, rows.size)
            return LoadResult.Page(
                data = rows.subList(offset, end).toList(),
                prevKey = null,
                nextKey = end.takeIf { it < rows.size },
            )
        }

        override fun getRefreshKey(state: PagingState<Int, LHistory>): Int? = null
    }

/* -------------------------------------------------------------------------------------------------
 * 歌单
 * ------------------------------------------------------------------------------------------------- */

private class InMemoryPlaylistDao : LPlaylistDao {
    // 保持插入顺序：PlaylistRepositoryImpl 的 save() 依赖列表顺序决定新歌单放在最前面。
    private val state = MutableStateFlow<List<LPlaylist>>(emptyList())

    override suspend fun insertAll(playlists: List<LPlaylist>) {
        state.update { current ->
            val merged = current.toMutableList()
            playlists.forEach { playlist ->
                val index = merged.indexOfFirst { it.id == playlist.id }
                if (index >= 0) {
                    merged[index] = playlist
                } else {
                    merged.add(playlist)
                }
            }
            merged
        }
    }

    override suspend fun removeAll() {
        state.value = emptyList()
    }

    override suspend fun getAll(): List<LPlaylist> = state.value

    override fun getAllFlow(): Flow<List<LPlaylist>> = state.asStateFlow()
}
