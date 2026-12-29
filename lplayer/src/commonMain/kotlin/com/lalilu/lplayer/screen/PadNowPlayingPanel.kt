package com.lalilu.lplayer.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.lalilu.RemixIcon
import com.lalilu.common.ext.requestFor
import com.lalilu.component.PointerTooltip
import com.lalilu.component.trackTooltipPointer
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lplayer.action.PlayerAction
import com.lalilu.lplayer.components.slideTransition
import com.lalilu.lplayer.extensions.PlayMode
import com.lalilu.lplayer.playback.PlaybackMode
import com.lalilu.navigation.ActionContext
import com.lalilu.navigation.ScreenAction
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named

@Composable
internal fun PadButton(
    icon: DrawableResource,
    label: String,
    modifier: Modifier = Modifier,
    iconSize: Dp = 25.dp,
    tint: Color = Color.White,
    background: Color = Color.Transparent,
    selection: Float = 0f,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val cursor = remember { mutableStateOf(IntOffset.Zero) }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val hover by animateFloatAsState(if (hovered) 1f else 0f, tween(200, easing = PadToolEase))
    val scale by animateFloatAsState(if (pressed) .91f else if (hovered) 1.06f else 1f)
    Box(
        modifier.size(44.dp).scale(scale).clip(CircleShape)
            .background(background)
            .background(Color.White.copy(alpha = .094f * hover * (1f - selection)))
            .trackTooltipPointer(cursor)
            .clickable(source, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(vectorResource(icon), label, Modifier.size(iconSize), tint)
        if (hovered && !pressed) PointerTooltip(label, null, cursor)
    }
}

@Composable
internal fun PadNowPlayingPanel(
    modifier: Modifier,
    layout: PadPlayerLayout,
    quiet: Boolean,
    immersionProgress: State<Float>,
    currentItem: LAudio?,
    isPlaying: Boolean,
    mode: PlaybackMode,
    timeline: PlaybackTimelineState,
    accent: State<Color>,
    mix: State<Float>,
    immersive: Boolean,
    onToggleCover: () -> Unit,
    queueOpen: Boolean,
    onToggleQueue: () -> Unit,
) {
    val unit = layout.unit
    val button = (unit * 2.5f).coerceIn(40.dp, 52.dp)
    val tool = (unit * 1.45f).coerceAtLeast(21.dp)
    // 歌曲信息移到进度条前先让出位置，唤醒时也等文字移开再显现控件。
    val lowerControls = Modifier.graphicsLayer {
        alpha = (1f - immersionProgress.value * 4f).coerceIn(0f, 1f)
    }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().offset(y = -layout.metadataLift * mix.value).height(layout.metadataHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(
                currentItem?.let { it.title to it.subtitle } ?: ("LMusic" to "…"),
                // 5 个单位定位右侧按钮。两行文字按字体实际高度测量，围绕同一中线排列。
                modifier = Modifier.weight(1f).padding(end = 6.dp)
                    .offset { IntOffset(0, (layout.sink * immersionProgress.value).roundToPx()) }
                    .wrapContentHeight(unbounded = true),
                transitionSpec = { slideTransition(duration = 400, movement = 48) },
                contentAlignment = Alignment.CenterStart,
            ) { (title, artist) ->
                Column {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(15.sp, (unit.value * (2.12f + .48f * mix.value)).sp),
                        overflow = TextOverflow.Ellipsis,
                        color = Color.White,
                    )
                    Text(
                        text = artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = (unit.value * 1.24f).sp,
                        lineHeight = 1.5.em,
                        color = Color.White.copy(alpha = .80f),
                    )
                }
            }
            Box(Modifier.width(button * 2)) {
                PadControls(quiet) {
                    Row {
                        PadButton(
                            if (immersive) RemixIcon.Media.image2Line else RemixIcon.Editor.focusMode,
                            if (immersive) "切换至方形封面" else "切换至沉浸封面",
                            Modifier.size(button), tool, onClick = onToggleCover,
                        )
                        val selected by animateFloatAsState(
                            if (queueOpen) 1f else 0f, tween(200, easing = PadToolEase), label = "QueueSelected",
                        )
                        PadButton(
                            RemixIcon.Media.playListLine, if (queueOpen) "收起队列，返回歌词" else "展开播放队列",
                            Modifier.size(button), tool,
                            tint = lerp(Color.White.copy(alpha = .85f), accent.value, selected),
                            background = accent.value.copy(alpha = .16f * selected),
                            selection = selected,
                            onClick = onToggleQueue,
                        )
                    }
                }
            }
        }

        PadControls(quiet, Modifier.offset(y = unit * 6.55f).then(lowerControls)) {
            PadSeekBar(
                modifier = Modifier.fillMaxWidth().height(unit * 2.8f),
                unit = unit, timeline = timeline, accent = accent,
            )
        }

        PadControls(quiet, Modifier.align(Alignment.BottomCenter).then(lowerControls)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (icon, label, next) = when (mode) {
                    PlaybackMode.SINGLE_LOOP -> Triple(RemixIcon.Media.repeatOneFill, "单曲循环", PlayMode.Shuffle)
                    PlaybackMode.SHUFFLE -> Triple(RemixIcon.Media.shuffleFill, "随机播放", PlayMode.ListRecycle)
                    PlaybackMode.LOOP -> Triple(RemixIcon.Media.orderPlayFill, "列表循环", PlayMode.RepeatOne)
                    PlaybackMode.SEQUENTIAL -> Triple(RemixIcon.Media.orderPlayFill, "顺序播放", PlayMode.ListRecycle)
                }
                PadButton(icon, label, Modifier.size(button), tool, Color.White.copy(alpha = .8f)) {
                    PlayerAction.SetPlayMode(next).action()
                }
                PadButton(RemixIcon.Media.skipBackLine, "上一首", Modifier.size(button), unit * 2f) {
                    PlayerAction.SkipToPrevious.action()
                }
                PadButton(
                    if (isPlaying) RemixIcon.Media.pauseFill else RemixIcon.Media.playFill,
                    if (isPlaying) "暂停" else "播放",
                    Modifier.size(unit * 4f), unit * 2.2f, Color(0xFF22232A), accent.value,
                ) { PlayerAction.PlayOrPause.action() }
                PadButton(RemixIcon.Media.skipForwardLine, "下一首", Modifier.size(button), unit * 2f) {
                    PlayerAction.SkipToNext.action()
                }
                val mediaId = currentItem?.playbackId
                key(mediaId) {
                    val like = remember {
                        mediaId?.let {
                            requestFor<ScreenAction>(named("like_action")) { parametersOf(it) } as? ScreenAction.Dynamic
                        }
                    }
                    Box(Modifier.size(button), contentAlignment = Alignment.Center) {
                        if (like != null) like.content(ActionContext(iconOnly = true))
                        else Icon(vectorResource(RemixIcon.HealthAndMedical.heart3Line), "我喜欢", Modifier.size(tool), Color.LightGray)
                    }
                }
            }
        }
    }
}
