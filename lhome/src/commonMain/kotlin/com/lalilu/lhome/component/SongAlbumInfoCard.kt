package com.lalilu.lhome.component

import com.lalilu.themeBackground
import com.lalilu.animateThemeColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lalilu.RemixIcon
import com.lalilu.component.WrapBox
import com.lalilu.extensions.SharedContext
import com.lalilu.extensions.SharedCoverImage
import com.lalilu.extensions.SharedMap
import com.lalilu.extensions.rememberSharedMap
import com.lalilu.lhome.lhome.generated.resources.Res
import com.lalilu.lhome.lhome.generated.resources.album_track_count
import com.lalilu.lmedia.domain.model.LAlbum
import com.lalilu.preview.PreviewPresets
import com.lalilu.preview.preview
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun SongAlbumInfoCard(
    modifier: Modifier = Modifier,
    album: LAlbum,
    year: String? = null,
    trackCount: Int? = null,
    onClick: (SharedMap) -> Unit = {}
) = SharedContext(rememberSharedMap(album.id, listOf("COVER"), prefix = "song-album:")) {
    val count = trackCount?.takeIf { it > 0 }?.let {
        pluralStringResource(Res.plurals.album_track_count, it, it)
    }

    SongAlbumInfoCard(
        modifier = modifier,
        imageData = album,
        coverModifier = Modifier.sharedElementV2("COVER"),
        title = album.title,
        subTitle = album.subtitle,
        details = listOfNotNull(year, count).joinToString("  ·  "),
        onClick = { onClick(sharedMap) }
    )
}

@Composable
fun SongAlbumInfoCard(
    modifier: Modifier = Modifier,
    imageData: Any,
    coverModifier: Modifier = Modifier,
    title: String,
    subTitle: String? = null,
    details: String = "",
    onClick: () -> Unit = {}
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 0.5.dp,
            color = animateThemeColor(MaterialTheme.colorScheme.primary).value.copy(0.1f)
        ),
        tonalElevation = 2.dp,
        onClick = onClick
    ) {
        WrapBox(
            background = {
                AsyncImage(
                    modifier = Modifier.fillMaxSize()
                        .alpha(0.3f)
                        .blur(25.dp),
                    model = ImageRequest.Builder(LocalPlatformContext.current)
                        .crossfade(true)
                        .data(imageData)
                        .build(),
                    contentScale = ContentScale.Crop,
                    contentDescription = null
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = 12.dp, top = 12.dp, end = 14.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(width = 76.dp, height = 60.dp)) {
                    AlbumDisc(Modifier.align(Alignment.CenterEnd).size(54.dp))
                    val shape = RoundedCornerShape(8.dp)
                    // 封套始终不透明，加载中或失败时也不会透出下层的唱片。
                    Box(
                        modifier = coverModifier.size(60.dp)
                            .clip(shape)
                            .themeBackground(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(0.1f), shape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = vectorResource(RemixIcon.Media.discLine),
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        key(imageData) {
                            SharedCoverImage(
                                modifier = Modifier.fillMaxSize(),
                                model = imageData,
                                contentScale = ContentScale.Crop,
                                contentDescription = null
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(text = title, style = MaterialTheme.typography.titleSmall)
                    if (!subTitle.isNullOrBlank()) {
                        Text(
                            text = subTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(0.7f)
                        )
                    }
                    if (details.isNotBlank()) {
                        Text(
                            text = details,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(0.55f)
                        )
                    }
                }
            }
        }
    }
}

// Only the sleeve participates in the shared cover transition.
@Composable
private fun AlbumDisc(modifier: Modifier) {
    Canvas(modifier) {
        val vinyl = Color(0xff141518)
        val reflection = Color(0xff42454a)
        drawCircle(Brush.sweepGradient(listOf(vinyl, reflection, vinyl, reflection, vinyl)))
        repeat(5) { index ->
            drawCircle(
                color = Color.White.copy(alpha = 0.13f),
                radius = size.minDimension / 2 - (1 + 3 * index).dp.toPx(),
                style = Stroke(0.5.dp.toPx())
            )
        }
    }
}

@Preview
@Composable
fun SongAlbumInfoCardPreview() = preview() {
    enableNetworkImage()
    setFallbackUrl("https://www.dmoe.cc/random.php")

    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat<PreviewPresets>(key = "SONGS", count = 10, shuffle = true) {
            val album = LAlbum(
                id = "1",
                title = stringValue("title"),
                subtitle = stringValue("subtitle")
            )

            SongAlbumInfoCard(
                modifier = Modifier,
                album = album
            )
        }
    }
}
