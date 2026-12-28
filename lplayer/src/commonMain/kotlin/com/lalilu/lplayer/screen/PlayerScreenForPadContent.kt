package com.lalilu.lplayer.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.lalilu.LocalSeedColor
import com.lalilu.RemixIcon
import com.lalilu.component.BottomSheetState
import com.lalilu.component.BottomSheetValue
import com.lalilu.component.LocalWindowActive
import com.lalilu.llyricview.LyricContent
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lplayer.LPlayer
import com.lalilu.lplayer.LPlayerKV
import com.lalilu.lplayer.components.CoverPalette
import com.lalilu.lplayer.components.PlaylistItems
import com.lalilu.lplayer.playback.PlaybackMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

val LocalPadPlayerSheet = staticCompositionLocalOf<BottomSheetState?> { null }

// 两种模式共用同一条进度带和固定的歌曲信息基线，封面裁切只随窗口和模式改变。
internal class PadPlayerLayout(val width: Dp, val height: Dp, topInset: Dp = 0.dp) {
    private val available = height - topInset
    val unit = minOf((available / 53f).coerceIn(10.dp, 22.dp), (width / 68f).coerceAtLeast(13.dp))
    val top = topInset + (available * .027f).coerceIn(8.dp, 28.dp)
    val queueUnit = maxOf(14.dp, unit)
    val paneTop = top - topInset + maxOf(44.dp, unit * 2.59f) + 6.dp
    private val header = topInset + paneTop - 6.dp + unit * 1.5f
    private val gap = unit * 1.85f
    val controlsHeight = unit * 14.45f
    private val limit = height - controlsHeight - minOf(unit * 4.1f, available * .075f)
    val side = minOf(width * .385f, limit - header - gap, unit * 29f).coerceAtLeast(0.dp)
    val artTop = header + (limit - header - side - gap).coerceAtLeast(0.dp) * .49f
    val controlsTop = minOf(artTop + side + gap, height - controlsHeight - 4.dp).coerceAtLeast(0.dp)
    val sink = unit * 9.7f
    val immersiveSize = maxOf(controlsTop * 1.6f, height * 1.06f, width * .89f)
    val immersiveX = minOf(0.dp, width * .285f - immersiveSize * .5f)
    val immersiveY = minOf(0.dp, controlsTop * .365f - immersiveSize * .375f) * .68f
    val wide = minOf(width * .38f, unit * 34f)
    val normal = minOf(wide, maxOf(side, unit * 24f))
    private val edge = width * .5f - unit * 4.8f
    val center = maxOf(width * .267f, edge - normal * .5f)
    val wideCenter = maxOf(width * .25f, edge - wide * .5f)
}

@Composable
internal fun PlayerScreenForPadContent(
    modifier: Modifier = Modifier,
    currentItem: State<LAudio?>,
    coverData: () -> Any?,
    timeline: PlaybackTimelineState,
    sampledPlaybackKey: () -> Any?,
    isPlaying: State<Boolean>,
    lyricContent: State<LyricContent>,
    queue: Flow<PlaylistItems>,
    pending: State<LAudio?> = LPlayer.instance.pendingNext.collectAsState(),
    immersive: MutableState<Boolean> = LPlayerKV.immersiveCover,
    mode: State<PlaybackMode> = LPlayer.instance.playbackMode.collectAsState(),
) {
    val seed = LocalSeedColor.current
    var palette by remember { mutableStateOf(CoverPalette(seed.value)) }
    val sheet = LocalPadPlayerSheet.current
    val visible by remember(sheet) {
        derivedStateOf {
            sheet == null || sheet.progress(BottomSheetValue.Collapsed, BottomSheetValue.Expanded) > 0f
        }
    }
    val accent = animateColorAsState(palette.accent, tween(500), label = "PadAccent")
    val playlistState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val drawer = remember { PadDrawer(scope) }
    val toggleQueue = { drawer.settle(!drawer.open) }
    val mix = animateFloatAsState(
        if (immersive.value) 1f else 0f,
        tween(580, easing = PadEase),
        label = "PadCoverMode",
    )

    val window = LocalPadImmersion.current
    val rest = window ?: remember { PadImmersion() }
    val expanded by remember(sheet) {
        derivedStateOf { sheet == null || sheet.progress(BottomSheetValue.Collapsed, BottomSheetValue.Expanded) >= 1f }
    }
    val browsing = remember { mutableStateOf(false) }
    rest.Timer(immersive.value && expanded && LocalWindowActive.current && currentItem.value != null &&
        !drawer.open && !drawer.moving && !browsing.value)
    val quiet = rest.quiet
    val sink = animateFloatAsState(
        if (quiet) 1f else 0f,
        if (quiet) tween(760, delayMillis = 80, easing = PadEase) else tween(380, easing = PadEase),
        label = "PadTitleSink",
    )
    val input = if (window == null) rest.observeInput(modifier) else modifier
    Box(input.fillMaxSize().clipToBounds()) {
        PadAmbientBackground(palette, visible && isPlaying.value)
        // 桌面标题栏通过 statusBars 提供高度。控件和方形封面避开它，沉浸图仍铺到窗口顶端。
        val insets = WindowInsets.safeDrawing.union(WindowInsets.statusBars)
        val topInset = insets.asPaddingValues().calculateTopPadding()
        val edges = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(edges)) {
            val layout = remember(maxWidth, maxHeight, topInset) { PadPlayerLayout(maxWidth, maxHeight, topInset) }
            PadCover(layout, mix, sink, coverData) {
                palette = it
                seed.value = it.base
            }
            PadNowPlayingPanel(
                modifier = Modifier
                    .offset(
                        x = lerp(layout.center - layout.normal / 2, layout.wideCenter - layout.wide / 2, mix.value),
                        y = layout.controlsTop,
                    )
                    .size(lerp(layout.normal, layout.wide, mix.value), layout.controlsHeight),
                unit = layout.unit,
                quiet = quiet,
                titleOffset = { layout.sink * sink.value },
                currentItem = currentItem.value,
                isPlaying = isPlaying.value,
                mode = mode.value,
                timeline = timeline,
                accent = accent,
                mix = mix,
                immersive = immersive.value,
                onToggleCover = { immersive.value = !immersive.value },
                queueOpen = drawer.open,
                onToggleQueue = toggleQueue,
            )
            PadContentPanel(
                modifier = Modifier.align(Alignment.CenterEnd).padding(top = topInset).fillMaxHeight().fillMaxWidth(.5f),
                layout = layout,
                drawer = drawer,
                quiet = quiet,
                browsing = browsing,
                accent = accent,
                onToggleQueue = toggleQueue,
                currentTime = { timeline.lyricPositionMs },
                sampledPlaybackKey = sampledPlaybackKey,
                lyricContent = lyricContent,
                visible = visible,
            ) { queueModifier ->
                PlaylistPanel(queueModifier, queue, playlistState, layout.queueUnit, accent.value, isPlaying, pending, mode)
            }
            PadControls(quiet, Modifier.offset(maxWidth * .03f, layout.top)) {
                PadButton(
                    RemixIcon.Arrows.arrowDownSLine, "收起播放页",
                    iconSize = maxOf(28.dp, layout.unit * 2f),
                    background = Color.Black.copy(alpha = mix.value * .18f),
                ) { scope.launch { sheet?.collapse() } }
            }
        }
    }
}
