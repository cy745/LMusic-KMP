package com.lalilu.lplayer.components

import com.lalilu.animateThemeColor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lalilu.RemixIcon
import com.lalilu.extensions.LocalSharedCoverHandoff
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedMap
import com.lalilu.extensions.rememberSharedCoverRequest
import com.lalilu.extensions.rememberSharedMap
import com.lalilu.lmedia.rememberMediaCoverRequest
import com.lalilu.preview.PreviewPresets
import com.lalilu.preview.preview
import org.jetbrains.compose.resources.vectorResource


@Composable
fun SongCard(
    modifier: Modifier = Modifier,
    id: String,
    imageData: Any? = null,
    title: String = "",
    subtitle: String = "",
    extraText: String = "",
    enabled: Boolean = true,
    failureReason: String? = null,
    pad: PadQueueStyle? = null,
    showNowPlaying: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    actions: (@Composable (SharedMap) -> Unit)? = null,
    onClick: () -> Unit = {},
    onLongClick: ((SharedMap) -> Unit)? = null,
) = SharedContext(
    sharedMap = rememberSharedMap(
        id = id,
        keys = listOf(
            "BOUND",
            "COVER",
            "TITLE",
            "SUBTITLE"
        )
    )
) {
    val compact = pad != null
    val interaction = remember { MutableInteractionSource() }
    val coverData = rememberMediaCoverRequest(imageData)
    // 宽屏队列已有整行悬停动画，默认点击反馈会额外叠一层深色。
    val feedback = if (compact) {
        val pressed by interaction.collectIsPressedAsState()
        val focused by interaction.collectIsFocusedAsState()
        Modifier.drawBehind {
            if (pressed || focused) drawRect(Color.White.copy(alpha = if (pressed) .12f else .08f))
        }
    } else Modifier

    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .fillMaxWidth()
            .then(feedback)
            .combinedClickable(
                interactionSource = if (compact) interaction else null,
                indication = if (compact) null else LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
                onLongClick = { onLongClick?.invoke(sharedMap) }
            )
            .padding(horizontal = pad?.horizontalPadding ?: 16.dp, vertical = pad?.unit?.times(.78f) ?: 16.dp)
            .sharedBoundsV2("BOUND"),
        horizontalArrangement = Arrangement.spacedBy(pad?.gap ?: 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier,
            color = if (compact) Color.Transparent else animateThemeColor(MaterialTheme.colorScheme.surface).value,
            tonalElevation = if (compact) 0.dp else 2.dp,
            shape = RoundedCornerShape(pad?.unit?.times(.55f) ?: 5.dp)
        ) {
            RetainedSongCover(
                modifier = Modifier
                    .size(pad?.cover ?: 64.dp)
                    .aspectRatio(1f)
                    .sharedElementV2("COVER")
                    .combinedClickable(
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = null,
                        onLongClick = {
                            onLongClick?.invoke(sharedMap)
                        },
                        onClick = onClick
                    ),
                model = coverData,
                identity = id,
                fadeFirst = !compact,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(pad?.unit?.times(.32f) ?: 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pad != null && showNowPlaying) {
                    Icon(
                        vectorResource(RemixIcon.Media.voiceprintLine), "当前播放",
                        Modifier.padding(end = pad.unit * .3f).size(pad.unit * 1.25f), tint = pad.accent,
                    )
                }
                Text(
                    modifier = Modifier.sharedBoundsV2("TITLE"),
                    text = title.ifBlank { "Unknown Title" },
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor,
                    maxLines = if (compact) 1 else Int.MAX_VALUE,
                    overflow = if (compact) TextOverflow.Ellipsis else TextOverflow.Clip,
                    fontWeight = if (compact) FontWeight.SemiBold else FontWeight.Black,
                    fontSize = pad?.unit?.value?.sp ?: 14.sp,
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    modifier = Modifier
                        .sharedElementV2("SUBTITLE")
                        .alpha(0.6f)
                        .weight(1f),
                    text = subtitle.ifBlank { "Unknown Artist" },
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = pad?.let { (it.unit.value * .83f).sp } ?: MaterialTheme.typography.bodySmall.fontSize,
                    maxLines = if (compact) 1 else Int.MAX_VALUE,
                    overflow = if (compact) TextOverflow.Ellipsis else TextOverflow.Clip,
                    color = if (compact) Color.White else MaterialTheme.colorScheme.onBackground,
                )

                if (extraText.isNotBlank()) {
                    Text(
                        modifier = Modifier
                            .alpha(0.6f),
                        text = extraText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            if (failureReason != null) {
                Text(
                    text = "播放失败 · $failureReason · 点击重试",
                    color = androidx.compose.ui.graphics.Color(0xFFD84343),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        actions?.invoke(sharedMap)
    }
}

@Preview
@Composable
private fun SongCardPreview() = preview {
    Column {
        repeat<PreviewPresets>(
            count = 10,
            key = "SONGS",
            shuffle = true
        ) {
            SongCard(
                id = stringValue("title"),
                title = stringValue("title"),
                subtitle = stringValue("subtitle")
            )
        }
    }
}

/** Only ready images become animation targets; a pending/failed replacement cannot erase the cover. */
@Composable
private fun RetainedSongCover(modifier: Modifier, model: Any?, identity: String, fadeFirst: Boolean) = key(identity) {
    val context = LocalPlatformContext.current
    val pixels = with(LocalDensity.current) { 64.dp.roundToPx() }
    val request = remember(context, model, pixels) {
        ImageRequest.Builder(context).data(model).size(pixels).crossfade(false).build()
    }
    val handoff = LocalSharedCoverHandoff.current
    val loader = rememberAsyncImagePainter(rememberSharedCoverRequest(request))
    val result by loader.state.collectAsState()
    val success = result as? AsyncImagePainter.State.Success
    SideEffect { if (success != null) handoff?.displayed = success.result.memoryCacheKey }
    RetainedSongCoverImage(success?.painter, modifier, fadeFirst)
}

@Composable
internal fun RetainedSongCoverImage(loaded: Painter?, modifier: Modifier = Modifier, fadeFirst: Boolean = true) {
    var ready by remember { mutableStateOf<Painter?>(null) }
    LaunchedEffect(loaded) { if (loaded != null) ready = loaded }
    AnimatedContent(
        targetState = ready,
        modifier = modifier,
        transitionSpec = {
            // New image fades over an opaque old image, then the old layer is removed.
            val enter = if (!fadeFirst && initialState == null) EnterTransition.None else fadeIn(tween(180))
            (enter togetherWith ExitTransition.KeepUntilTransitionsFinished)
                .apply { targetContentZIndex = 1f }
        },
        label = "SongCover",
    ) { painter ->
        if (painter != null) Image(painter, "Song Card Image", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize())
    }
}
