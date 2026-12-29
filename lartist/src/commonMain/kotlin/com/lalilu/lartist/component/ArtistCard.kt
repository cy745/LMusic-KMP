package com.lalilu.lartist.component

import com.lalilu.animateThemeColor
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalilu.extensions.SharedCoverImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedMap
import com.lalilu.extensions.rememberSharedMap
import com.lalilu.lartist.lartist.generated.resources.Res
import com.lalilu.lartist.lartist.generated.resources.artist_detail_count
import com.lalilu.lmedia.domain.model.LArtist
import com.lalilu.lmedia.domain.model.nameRangeInCredit
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun artistSubtitle(artist: LArtist): androidx.compose.ui.text.AnnotatedString? {
    val subtitle = artist.subtitle.takeIf { it.isNotBlank() } ?: return null
    val title = artist.title
    val color = animateThemeColor(MaterialTheme.colorScheme.primary).value
    return remember(subtitle, title, color) {
        buildAnnotatedString {
            append(subtitle)
            artist.nameRangeInCredit()?.let { range ->
                addStyle(SpanStyle(color = color), range.first, range.last + 1)
            }
        }
    }
}

@Composable
fun ArtistCard(
    modifier: Modifier = Modifier,
    artist: LArtist,
    sharedMapPrefix: String = "",
    contentPadding: PaddingValues = PaddingValues(start = 20.dp, end = 10.dp),
    onClick: (SharedMap) -> Unit = {}
) = SharedContext(
    sharedMap = rememberSharedMap(
        id = artist.id,
        keys = listOf("TITLE", "SUBTITLE"),
        prefix = sharedMapPrefix
    )
) {
    val interactionSource = remember { MutableInteractionSource() }
    val title = artist.title
    val context = LocalPlatformContext.current

    Row(
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                role = Role.Button,
                onClick = { onClick(sharedMap) }
            )
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .wrapContentHeight()
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                modifier = Modifier
                    .sharedBoundsV2("TITLE")
                    .basicMarquee(
                        iterations = Int.MAX_VALUE,
                        spacing = MarqueeSpacing(30.dp)
                    ),
                maxLines = 1,
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyMedium,
                overflow = TextOverflow.Ellipsis
            )

            artistSubtitle(artist)?.let { annotatedSubtitle ->
                Text(
                    modifier = Modifier.sharedBoundsV2("SUBTITLE"),
                    maxLines = 1,
                    text = annotatedSubtitle,
                    fontSize = 10.sp,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground.copy(0.5f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val isPressed by interactionSource.collectIsPressedAsState()
            val borderColor = if (isPressed) animateThemeColor(MaterialTheme.colorScheme.primary).value.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)

            val containerColor = if (isPressed) animateThemeColor(MaterialTheme.colorScheme.primary).value.copy(alpha = 0.06f)
            else animateThemeColor(MaterialTheme.colorScheme.surfaceContainerLow).value

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(containerColor)
                    .border(
                        width = 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(8.dp)
                    )
            ) {
                val textColor = animateThemeColor(MaterialTheme.colorScheme.background).value

                SharedCoverImage(
                    modifier = Modifier
                        .height(64.dp)
                        .drawWithContent {
                            drawContent()
                            drawRect(color = textColor, alpha = 0.5f)
                        }
                        .aspectRatio(2f / 1f),
                    model = remember(artist, context) {
                        ImageRequest.Builder(context)
                            .data(artist)
                            .crossfade(true)
                            .build()
                    },
                    contentScale = ContentScale.Crop,
                    contentDescription = "Song Card Image"
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(Res.string.artist_detail_count, artist.trackCount),
                    maxLines = 1,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    overflow = TextOverflow.Ellipsis
                )
//                PlayingTipIcon(isPlaying = isPlaying)
            }
        }
    }
}
