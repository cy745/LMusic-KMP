package com.lalilu.lalbum.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Transition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalilu.component.PointerTooltip
import com.lalilu.component.trackTooltipPointer
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedMap
import com.lalilu.extensions.rememberSharedMap
import com.lalilu.lmedia.domain.model.LAlbum
import kotlin.math.abs

@Composable
internal fun AlbumGridCard(
    album: LAlbum,
    compact: Boolean,
    labels: Transition<Boolean>,
    modifier: Modifier = Modifier,
    onClick: (SharedMap) -> Unit,
) = SharedContext(rememberSharedMap(album.id, listOf("BOUND", "COVER", "TITLE", "SUBTITLE"))) {
    val placement = remember(album.id) { AlbumCoverPlacement() }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val cursor = remember { mutableStateOf(IntOffset.Zero) }
    var titleWrapped by remember(album.title) { mutableStateOf(false) }
    var artistClipped by remember(album.subtitle) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Column(
        modifier.fillMaxWidth().trackTooltipPointer(cursor)
            .clickable(
                interactionSource = interactions,
                indication = null,
                role = Role.Button,
                onClickLabel = album.title,
                onClick = { onClick(sharedMap) },
            )
    ) {
        AlbumCoverCard(
            modifier = Modifier
                .sharedElementV2("COVER", renderInOverlayDuringTransition = !placement.landed)
                .onPlaced(placement::onPlaced),
            imageData = { album },
            interactionSource = interactions,
            onClick = null,
        )
        labels.AnimatedVisibility(
            visible = { it },
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
        ) {
            Column(Modifier.fillMaxWidth().padding(vertical = if (compact) 10.dp else 7.dp)) {
                Text(
                    text = album.title,
                    modifier = Modifier.sharedBoundsV2("TITLE"),
                    fontSize = 14.sp,
                    lineHeight = if (compact) 22.sp else 23.sp,
                    fontWeight = if (compact) FontWeight.Normal else FontWeight.Bold,
                    color = if (compact) colors.onBackground.copy(alpha = 0.8f) else colors.onBackground,
                    onTextLayout = { titleWrapped = it.lineCount > 1 },
                )
                if (!compact && album.subtitle.isNotBlank()) {
                    Text(
                        text = album.subtitle,
                        modifier = Modifier.padding(top = 1.dp).sharedBoundsV2("SUBTITLE"),
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = colors.onBackground.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { artistClipped = it.hasVisualOverflow },
                    )
                }
            }
        }
        if (hovered && (!labels.targetState || titleWrapped || (!compact && artistClipped))) {
            PointerTooltip(
                title = album.title,
                subtitle = if (album.subtitle.isBlank()) "专辑" else "专辑 · ${album.subtitle}",
                cursor = cursor,
            )
        }
    }
}

// The cover is the square first child of the card. Hand it back to the waterfall as
// its spring settles, before disposal of the detail page tears down the shared overlay.
// Wait for movement first: the initial placement can already be at the destination.
private class AlbumCoverPlacement {
    private var moved = false
    var landed by mutableStateOf(false)
        private set

    fun onPlaced(cover: LayoutCoordinates) {
        val card = cover.parentLayoutCoordinates ?: return
        val offset = cover.positionInParent()
        // Allow the final pixels of spring motion and integer placement rounding.
        val atRest = abs(cover.size.width - card.size.width) <= 2 &&
            abs(cover.size.height - card.size.width) <= 2 &&
            abs(offset.x) <= 2 && abs(offset.y) <= 2
        if (!atRest) moved = true
        landed = moved && atRest
    }
}
