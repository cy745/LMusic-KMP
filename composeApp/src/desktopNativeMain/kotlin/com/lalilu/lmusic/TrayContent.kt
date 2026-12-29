package com.lalilu.lmusic

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.toBitmap
import com.lalilu.RemixIcon
import com.lalilu.lmedia.MediaCoverRequest
import com.lalilu.lmedia.domain.source.PlatformMediaSource
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.components.loadCoverWithRetry
import com.lalilu.lplayer.components.coverPalette
import com.lalilu.lplayer.core.systemArtworkRequests
import com.lalilu.lplayer.extensions.PlayMode
import com.lalilu.lplayer.playback.PlaybackMode
import com.lalilu.lplaylist.repository.PlaylistRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import com.lalilu.lmusic.deeplink.PlayerBottomSheetController

internal data class TrayPalette(val background: Color, val accent: Color)

internal fun trayPalette(seed: Color): TrayPalette {
    fun mix(base: Color, ratio: Float) = Color(
        base.red + (seed.red - base.red) * ratio,
        base.green + (seed.green - base.green) * ratio,
        base.blue + (seed.blue - base.blue) * ratio,
    )
    return TrayPalette(mix(Color(0xff101521), .18f), mix(Color.White, .44f))
}

internal data class TrayArtwork(val id: String, val bitmap: ImageBitmap, val palette: TrayPalette, val png: ByteArray?)

@Composable
internal fun BindArtwork(tray: DesktopTray, encode: Boolean) {
    val sources = koinInject<PlatformMediaSource>()
    DisposableEffect(tray) { onDispose { tray.artwork = null } }
    LaunchedEffect(tray, sources, encode) {
        tray.collectArtwork(LPlayer.instance.systemArtworkRequests(sources),
            SingletonImageLoader.get(PlatformContext.INSTANCE), encode)
    }
}

internal suspend fun DesktopTray.collectArtwork(
    requests: Flow<MediaCoverRequest?>,
    loader: ImageLoader,
    encode: Boolean,
) {
    requests.collectLatest { request ->
        artwork = null
        if (request == null) return@collectLatest
        try {
            val image = loader.loadCoverWithRetry(
                ImageRequest.Builder(PlatformContext.INSTANCE).data(request).size(512).build()
            ) ?: return@collectLatest
            artwork = withContext(Dispatchers.Default) {
                val bitmap = image.toBitmap().asComposeImageBitmap()
                val png = if (encode) {
                    val skia = org.jetbrains.skia.Image.makeFromBitmap(bitmap.asSkiaBitmap())
                    try {
                        skia.encodeToData()?.let { data -> try { data.bytes } finally { data.close() } }
                    } finally { skia.close() }
                } else null
                val seed = runCatching { bitmap.coverPalette().feature }.getOrDefault(DefaultSeed)
                TrayArtwork(request.audio.playbackId, bitmap, trayPalette(seed), png)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            co.touchlab.kermit.Logger.w("Unable to prepare tray artwork", failure)
        }
    }
}

private val DefaultSeed = Color(0xff8194d4)
private val White = Color(0xfff6f8fc)

private enum class TrayMode(val value: PlaybackMode, val preference: PlayMode, val label: String) {
    Loop(PlaybackMode.LOOP, PlayMode.ListRecycle, "列表循环"),
    Single(PlaybackMode.SINGLE_LOOP, PlayMode.RepeatOne, "单曲循环"),
    Random(PlaybackMode.SHUFFLE, PlayMode.Shuffle, "随机播放"),
    Ordered(PlaybackMode.SEQUENTIAL, PlayMode.Sequential, "顺序播放"),
}

@Composable
internal fun TrayContent(tray: DesktopTray) {
    val player = LPlayer.instance
    val playerSheet = koinInject<PlayerBottomSheetController>()
    val song by remember { player.queue.currentItemFlow() }.collectAsState(player.queue.currentItem())
    val playing by player.wantsToPlay.collectAsState()
    val previous by remember { player.canSkipPrevious }.collectAsState(false)
    val next by remember { player.canSkipNext }.collectAsState(false)
    val mode by player.playbackMode.collectAsState()
    val id = song?.playbackId
    val art = tray.artwork?.takeIf { it.id == id }
    val colors = art?.palette ?: trayPalette(DefaultSeed)
    val shape = RoundedCornerShape(TRAY_CORNER_RADIUS.dp)
    var submenu by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().clip(shape).background(colors.background)
        .border(1.dp, colors.accent.copy(alpha = .32f), shape)) {
        Box(Modifier.fillMaxWidth().height(160.dp)) {
            if (art != null) {
                Image(art.bitmap, null, Modifier.align(Alignment.TopEnd).size(232.dp, 160.dp),
                    contentScale = ContentScale.Crop)
            } else {
                Icon(vectorResource(RemixIcon.Media.music2Line), null,
                    Modifier.align(Alignment.CenterEnd).size(146.dp), tint = colors.accent.copy(.16f))
            }
            val base = colors.background
            Spacer(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                .25f to base, .56f to base.copy(.78f), .79f to base.copy(.08f), 1f to base.copy(0f)
            )).background(Brush.verticalGradient(
                .40f to base.copy(0f), .76f to base.copy(.84f), 1f to base
            )))
        }
        val title = song?.title?.ifBlank { "未知歌曲" } ?: "暂无播放"
        Text(title.replace('\n', ' '), Modifier.offset(21.dp, 23.dp).width(226.dp),
            color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (title.length > 12) 18.sp else 22.sp,
            lineHeight = 29.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.offset(22.dp, 52.dp).size(201.dp, 35.dp), contentAlignment = Alignment.CenterStart) {
            Text(song?.subtitle?.ifBlank { "未知歌手" } ?: "LMusic", color = White,
                fontSize = 14.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Transport(39, "上一首", RemixIcon.Media.skipBackFill, previous) { PlayerAction.SkipToPrevious.action() }
        Transport(99, if (playing) "暂停" else "播放",
            if (playing) RemixIcon.Media.pauseFill else RemixIcon.Media.playFill, id != null,
            colors.accent, tray::togglePlayback)
        Transport(159, "下一首", RemixIcon.Media.skipForwardFill, next) { PlayerAction.SkipToNext.action() }
        Favourite(id, tray.actions)
        DividerAt(160)
        MenuRow(166, RemixIcon.Business.windowLine, "显示主窗口", tray::restore)
        MenuRow(209, RemixIcon.Media.repeatLine, "播放模式", { submenu = !submenu }) {
            Text(TrayMode.entries.first { it.value == mode }.label, color = White.copy(.72f), fontSize = 13.sp)
            Icon(vectorResource(RemixIcon.Arrows.arrowRightSLine), null,
                Modifier.padding(start = 9.dp).size(16.dp), tint = White.copy(.72f))
        }
        MenuRow(252, RemixIcon.System.settings2Line, "设置", { tray.settings(playerSheet) })
        DividerAt(305)
        MenuRow(312, RemixIcon.Device.shutDownLine, "退出 LMusic", tray.exit)
        if (submenu) {
            Spacer(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { submenu = false })
            Column(Modifier.offset(163.dp, 174.dp).width(136.dp).clip(RoundedCornerShape(12.dp))
                .background(White.copy(.10f).compositeOver(colors.background)).padding(vertical = 5.dp)) {
                TrayMode.entries.forEach { item ->
                    Row(Modifier.fillMaxWidth().height(39.dp).clickable {
                        PlayerAction.SetPlayMode(item.preference).action()
                        submenu = false
                    }.padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.label, Modifier.weight(1f), fontSize = 14.sp, color = White)
                        if (item.value == mode) Icon(vectorResource(RemixIcon.System.checkLine), "当前",
                            Modifier.size(18.dp), tint = colors.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun DividerAt(y: Int) {
    Spacer(Modifier.offset(19.dp, y.dp).size(272.dp, 1.dp).background(White.copy(.15f)))
}

@Composable
private fun MenuRow(y: Int, icon: DrawableResource, label: String, action: () -> Unit,
    end: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.offset(9.dp, y.dp).size(292.dp, 43.dp).clip(RoundedCornerShape(9.dp))
        .clickable(role = Role.Button, onClick = action).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(vectorResource(icon), null, Modifier.size(18.dp), tint = White.copy(.85f))
        Text(label, Modifier.padding(start = 15.dp).weight(1f), color = White, fontSize = 14.sp)
        end()
    }
}

@Composable
private fun Transport(x: Int, label: String, icon: DrawableResource, enabled: Boolean,
    background: Color = Color.Transparent, action: () -> Unit) {
    val primary = background != Color.Transparent
    Box(Modifier.offset((x - 21).dp, 101.dp).size(42.dp).clip(CircleShape).background(background)
        .clickable(enabled = enabled, role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
        val ink = if (primary) Color(0xff111b24) else White
        Icon(vectorResource(icon), label, Modifier.size(if (primary) 24.dp else 22.dp),
            tint = if (enabled) ink else ink.copy(.38f))
    }
}

@Composable
private fun Favourite(id: String?, scope: CoroutineScope) = key(id) {
    val repo = koinInject<PlaylistRepository>()
    val liked = if (id == null) null else remember { repo.isItemInFavourite(id) }.collectAsState(null).value
    var saving by remember { mutableStateOf(false) }
    Transport(274, if (liked == true) "取消喜欢" else "喜欢",
        if (liked == true) RemixIcon.HealthAndMedical.heart3Fill else RemixIcon.HealthAndMedical.heart3Line,
        liked != null && !saving) {
        if (id != null && liked != null && !saving) {
            saving = true
            scope.launch {
                try {
                    if (liked) repo.removeMediaIdsFromFavourite(listOf(id)) else repo.addMediaIdsToFavourite(listOf(id))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    co.touchlab.kermit.Logger.w("Unable to change favourite", failure)
                } finally { saving = false }
            }
        }
    }
}
