package com.lalilu.lmusic.screen

import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.navigation.AppRouter
import com.lalilu.navigation.Screen
import com.lalilu.navigation.ScreenWrapper
import com.lalilu.navigation.uniqueScreenKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Only the arguments needed to reopen a page survive a restart. */
@Serializable
internal data class SidebarRoute(
    val path: String,
    val strings: Map<String, String> = emptyMap(),
    val lists: Map<String, List<String>> = emptyMap(),
) {
    fun open(title: String? = null, artist: String? = null): Screen? = AppRouter.route(path).withParams(strings + lists).apply {
        if (title != null) with("sidebarTitle", title)
        if (artist != null) with("sidebarArtist", artist)
    }.get()
}

/** Shared page identity for pinning, selection and navigation. See docs/ui/sidebar-navigation.md. */
internal fun Screen.sidebarRoute(): SidebarRoute? {
    val entry = this as? ScreenWrapper ?: return null
    val path = entry.route ?: return null
    val strings = mutableMapOf<String, String>()
    val lists = mutableMapOf<String, List<String>>()
    for ((key, value) in entry.metadata) {
        when (key) {
            "album", "artist", "song", "sharedMap", "singleTop", "singleInstance", "sidebarTitle", "sidebarArtist" -> continue
        }
        when (value) {
            null -> Unit
            is String -> strings[key] = value
            is List<*> -> {
                if (value.any { it !is String }) return null
                lists[key] = value.filterIsInstance<String>()
            }
            else -> return null // An unknown argument cannot be safely replayed.
        }
    }
    return SidebarRoute(path, strings, lists)
}

internal fun Screen.sidebarTitle(): String? {
    val args = (this as? ScreenWrapper)?.metadata ?: return null
    return ((args["song"] as? LAudio)?.title ?: (args["album"] as? LAlbum)?.title
        ?: (args["artist"] as? LArtist)?.title ?: args["sidebarTitle"] as? String
        ?: args["fileName"] as? String ?: args["title"] as? String)?.takeIf { it.isNotBlank() }
}

internal fun Screen.sidebarArtist(): String? {
    val args = (this as? ScreenWrapper)?.metadata ?: return null
    return ((args["song"] as? LAudio)?.subtitle ?: (args["album"] as? LAlbum)?.subtitle
        ?: args["sidebarArtist"] as? String)?.takeIf { it.isNotBlank() }
}

internal sealed interface SidebarEntry {
    val key: String
}

@Serializable
internal data class SidebarPin(
    val id: String,
    val route: SidebarRoute,
    val title: String? = null,
    val artist: String? = null,
) : SidebarEntry {
    override val key get() = "pin:$id"
}

@Serializable
internal data class SidebarGroup(
    val id: String,
    val title: String,
    val pins: List<SidebarPin>,
    val collapsed: Boolean = false,
    val grid: Boolean = false,
) : SidebarEntry {
    override val key get() = "group:$id"
}

@Serializable
internal data class SidebarLayout(
    val groups: List<SidebarGroup>,
    val ungrouped: List<SidebarPin> = emptyList(),
    // Older preferences had no mixed order and displayed every standalone pin first.
    private val order: List<String> = emptyList(),
) {
    @Transient
    val topLevel: List<SidebarEntry> = run {
        val entries = (ungrouped + groups).associateByTo(linkedMapOf()) { it.key }
        order.mapNotNull { entries.remove(it) } + entries.values
    }

    fun nextKey(key: String): String? = topLevel.getOrNull(topLevel.indexOfFirst { it.key == key } + 1)?.key

    fun withoutPin(id: String) = copy(
        groups = groups.map { group -> group.copy(pins = group.pins.filterNot { it.id == id }) },
        ungrouped = ungrouped.filterNot { it.id == id },
        order = order - "pin:$id",
    )

    fun toggleGrid(id: String) = copy(groups = groups.map {
        if (it.id == id) it.copy(grid = !it.grid) else it
    })

    fun toggleGroup(id: String) = copy(groups = groups.map {
        if (it.id == id) it.copy(collapsed = !it.collapsed) else it
    })

    fun removeEmptyGroup(id: String): SidebarLayout {
        val group = groups.find { it.id == id && it.pins.isEmpty() } ?: return this
        return copy(groups = groups - group, order = order - group.key)
    }

    /** A root slot is identified by the next entry's key, including when it is a group. */
    fun insertOutside(pin: SidebarPin, beforeKey: String?): SidebarLayout {
        if (beforeKey == pin.key) return this
        return fromEntries(withoutPin(pin.id).topLevel.insertBefore(pin, beforeKey) { it.key })
    }

    fun insert(pin: SidebarPin, groupId: String, beforeId: String?): SidebarLayout {
        if (beforeId == pin.id || groups.none { it.id == groupId }) return this
        val remaining = withoutPin(pin.id)
        return remaining.copy(groups = remaining.groups.map { group ->
            if (group.id != groupId) group else group.copy(
                collapsed = false, pins = group.pins.insertBefore(pin, beforeId) { it.id }
            )
        })
    }

    /** Replace the standalone target in place, keeping the two pins' identities for placement. */
    fun combine(pin: SidebarPin, targetId: String): SidebarLayout {
        if (pin.id == targetId) return this
        val target = ungrouped.find { it.id == targetId } ?: return this
        val group = SidebarGroup(uniqueScreenKey(), randomGroupTitle(), listOf(target, pin))
        return fromEntries(withoutPin(pin.id).topLevel.map { if (it.key == target.key) group else it })
    }

    private fun randomGroupTitle(): String {
        val used = groups.mapTo(mutableSetOf()) { it.title }
        val names = listOf("序曲", "回声", "和弦", "间奏", "旋律", "节拍", "圆舞曲", "小夜曲", "变奏", "音阶", "共鸣", "即兴")
        names.filterNot { it in used }.randomOrNull()?.let { return it }
        val base = names.random()
        var number = 2
        while ("$base $number" in used) number++
        return "$base $number"
    }

    fun moveGroup(id: String, beforeKey: String?): SidebarLayout {
        val group = groups.find { it.id == id } ?: return this
        if (beforeKey == group.key) return this
        return fromEntries((topLevel - group).insertBefore(group, beforeKey) { it.key })
    }

    companion object {
        private fun fromEntries(entries: List<SidebarEntry>) = SidebarLayout(
            entries.filterIsInstance<SidebarGroup>(), entries.filterIsInstance<SidebarPin>(), entries.map { it.key }
        )

        fun defaults(): SidebarLayout {
            fun pin(path: String) = SidebarPin(path, SidebarRoute(path))
            return fromEntries(listOf(
                pin("/home"),
                SidebarGroup("Discover", "Discover", listOf(pin("/pages/songs"), pin("/pages/albums"), pin("/pages/artists"))),
                pin("/pages/history"),
                SidebarGroup("Library", "Library", listOf(pin("/media_source"), pin("/log"))),
                pin("/settings"),
            ))
        }
    }
}

private fun <T> List<T>.insertBefore(item: T, beforeId: String?, id: (T) -> String): List<T> {
    val index = indexOfFirst { id(it) == beforeId }
    return toMutableList().apply { add(if (index < 0) size else index, item) }
}
