package com.lalilu.lmedia.component

import com.lalilu.animateThemeColor
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalilu.extensions.SharedCoverImage
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.rememberSharedMap
import com.lalilu.lmedia.rememberMediaCoverRequest
import com.lalilu.lmedia.audioPlaybackStatus
import com.lalilu.lmedia.domain.model.LAudio
import com.lalilu.lmedia.domain.model.AudioPlaybackPresentation
import com.lalilu.preview.PreviewPresets
import com.lalilu.preview.preview

@Composable
fun AudioItemCard(
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    sharedMapPrefix: String = "",
    id: String,
    title: String,
    subtitle: String,
    imageData: Any = Unit,
    enabled: Boolean = true,
    isSelecting: () -> Boolean = { false },
    isSelected: () -> Boolean = { false },
    onEnterSelect: () -> Unit = {},
    onSelect: () -> Unit = {},
    onPlay: () -> Unit = {},
    table: SongRowLayout? = null,
    current: Boolean = false,
    onNavigateToDetail: (sharedMap: Map<String, String>) -> Unit = {}
) = SharedContext(
    sharedMap = rememberSharedMap(
        id = id,
        keys = listOf("COVER", "TITLE", "SUBTITLE"),
        prefix = sharedMapPrefix
    )
) {
    val coverData = rememberMediaCoverRequest(imageData)
    val playbackStatus = (imageData as? LAudio)?.let { audioPlaybackStatus(it) }
    val failure = playbackStatus as? AudioPlaybackPresentation.Failed
    val canInteract = when (playbackStatus) {
        AudioPlaybackPresentation.SourceNotReady -> false
        is AudioPlaybackPresentation.Failed -> true
        else -> enabled
    }
    val selectionColor = animateThemeColor(MaterialTheme.colorScheme.primaryContainer)
    val selectionAlpha = animateFloatAsState(if (isSelected()) 1f else 0f, label = "selection_bg")

    Row(
        modifier = modifier
            .alpha(if (canInteract) 1f else 0.38f)
            .clip(RoundedCornerShape(2.dp))
            .drawBehind { if (selectionAlpha.value > 0f) drawRect(selectionColor.value, alpha = selectionAlpha.value) }
            .combinedClickable(
                enabled = canInteract,
                onClick = { if (isSelecting()) onSelect() else onPlay() },
                onLongClick = { if (isSelecting()) onEnterSelect() else onNavigateToDetail(sharedMap) }
            )
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .then(if (table != null) Modifier.heightIn(min = 64.dp) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(if (table == null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (table?.page == SongListPage.Album) {
            SongMetadataCell(imageData as? LAudio, table, SongField.Track)
        }
        Column(
            modifier = Modifier.weight(1f).padding(end = if (table == null) 0.dp else 14.dp),
        ) {
            val highlight = current && table != null
            val titleColor = animateThemeColor(
                when {
                    !highlight -> MaterialTheme.colorScheme.onBackground
                    isSelected() -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.primary
                }
            ).value
            val indicator = if (highlight) Modifier
                .semantics { stateDescription = "当前播放" }
                .drawBehind {
                    val unit = 1.dp.toPx()
                    val center = size.height / 2
                    fun bar(x: Int, height: Int) {
                        val dx = x * unit
                        drawLine(titleColor, Offset(dx, center - height * unit), Offset(dx, center + height * unit),
                            strokeWidth = 1.5f * unit, cap = StrokeCap.Round)
                    }
                    bar(1, 2)
                    bar(4, 4)
                    bar(7, 6)
                    bar(10, 3)
                    bar(13, 2)
                }.padding(start = 20.dp) else Modifier
            Text(
                modifier = indicator.sharedBoundsV2("TITLE"),
                text = title,
                maxLines = if (table == null) Int.MAX_VALUE else 1,
                overflow = if (table == null) TextOverflow.Clip else TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                fontWeight = FontWeight.Black,
                fontSize = 14.sp,
            )
            if (table?.showSubtitle != false) Text(
                modifier = Modifier
                    .then(if (failure != null && table != null) Modifier.clipToBounds() else Modifier)
                    .then(table?.subtitleHeight() ?: Modifier)
                    .padding(top = 6.dp)
                    .graphicsLayer { alpha = 0.6f * (table?.subtitleFraction() ?: 1f) }
                    .sharedBoundsV2("SUBTITLE"),
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (failure != null) {
                Text(
                    modifier = Modifier.padding(top = 6.dp),
                    text = "播放失败 · ${failure.reason.displayMessage} · 点击重试",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFD84343),
                )
            }
        }

        table?.fields?.forEach { field ->
            if (!field.fixed) key(field) { SongMetadataCell(imageData as? LAudio, table, field) }
        }

        if (table?.cover == false) Spacer(Modifier.width(44.dp))
        else SharedCoverImage(
            modifier = coverModifier
                .then(table?.coverWidth() ?: Modifier)
                .graphicsLayer { alpha = table?.coverFraction() ?: 1f }
                .sharedElementV2("COVER")
                .size(64.dp)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .border(
                    width = 1f.dp,
                    color = MaterialTheme.colorScheme.onBackground.copy(0.2f),
                    shape = RoundedCornerShape(8.dp)
                )
                .background(MaterialTheme.colorScheme.onBackground.copy(0.15f))
                .combinedClickable(
                    enabled = canInteract,
                    onClick = { if (isSelecting()) onSelect() else onPlay() },
                    onLongClick = { onEnterSelect() }
                ),
            model = coverData,
            contentScale = ContentScale.Crop,
            contentDescription = "Cover for $title"
        )
    }
}

@Composable
private fun SongMetadataCell(song: LAudio?, table: SongRowLayout, field: SongField) {
    Text(
        text = remember(song, field) { song?.columnText(field) ?: "—" },
        modifier = table.columnWidth(field).padding(end = 14.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Preview
@Composable
private fun AudioItemCardPreview() = preview {
    Column(modifier = Modifier) {
        repeat<PreviewPresets>(key = "SONGS", count = 10, shuffle = true) {
            AudioItemCard(
                modifier = Modifier.fillMaxWidth()
                    .padding(8.dp),
                id = stringValue("title"),
                title = stringValue("title"),
                subtitle = stringValue("subtitle"),
                imageData = intValue("imageData")
            )
        }
    }
}
