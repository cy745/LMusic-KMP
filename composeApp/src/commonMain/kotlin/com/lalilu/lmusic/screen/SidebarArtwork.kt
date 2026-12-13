package com.lalilu.lmusic.screen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import co.touchlab.kermit.Logger
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.lalilu.lmedia.rememberMediaCoverRequest
import com.lalilu.navigation.ScreenInfoFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEmpty

private object PendingCover

/** A provider can fail either while constructing its flow or later during collection. */
internal fun ScreenInfoFactory.sidebarCover(): Flow<Any?>? {
    val source = try {
        provideScreenCover()
    } catch (error: Exception) {
        reportCoverFailure(error)
        return null
    }
    return source?.onEmpty { emit(null) }?.catch { error ->
        reportCoverFailure(error)
        emit(null)
    }
}

private fun reportCoverFailure(error: Throwable) {
    if (error is CancellationException || error !is Exception) throw error
    Logger.withTag("SidebarArtwork").w { "Cover unavailable (${error::class.simpleName})" }
}

/** Only visible cells collect the page's cover provider. Never request an original-size album image. */
@Composable
internal fun SidebarArtwork(info: SidebarRowInfo, tint: Color, compact: Float) {
    val cover = info.cover
    val model = if (cover == null) null else key(cover) {
        cover.collectAsState(initial = PendingCover).value
    }
    val request = rememberMediaCoverRequest(model)
    val painter = if (request == null || request === PendingCover) null else {
        val context = LocalPlatformContext.current
        rememberAsyncImagePainter(remember(request, context) {
            ImageRequest.Builder(context).data(request).size(96).build()
        })
    }
    val state = painter?.state?.collectAsState()?.value
    val ready = state is AsyncImagePainter.State.Success
    val loading = model === PendingCover || painter != null && !ready && state !is AsyncImagePainter.State.Error
    val opacity by animateFloatAsState(if (ready) 1f else 0f, tween(180))
    val side = (24 + 15 * compact).dp
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        if (ready) {
            Image(
                painter, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape((4 + compact).dp))
                    .alpha(opacity).testTag("sidebar-cover"),
            )
            if (info.icon != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp)
                        .size((12 + 4 * compact).dp).alpha(opacity)
                        .background(Color.Black.copy(alpha = 0.44f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(info.icon, null, tint = Color.White, modifier = Modifier.size((9 + 2 * compact).dp))
                }
            }
        } else if (loading) {
            CircularProgressIndicator(Modifier.size(14.dp).testTag("sidebar-loading"), color = tint, strokeWidth = 1.6.dp)
        } else if (info.icon != null) {
            Icon(info.icon, null, tint = tint, modifier = Modifier.size(18.dp))
        } else if (compact > 0f) {
            Text(info.title.take(1), color = tint)
        }
    }
}
