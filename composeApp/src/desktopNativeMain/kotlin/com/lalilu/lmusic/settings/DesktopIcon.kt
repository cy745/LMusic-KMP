package com.lalilu.lmusic.settings

import androidx.compose.runtime.Composable
import com.lalilu.lmusic.DESKTOP_ICON
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.io.encoding.Base64

@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
internal val desktopIcon by lazy { Base64.decode(DESKTOP_ICON).decodeToImageBitmap() }

@Composable
internal fun rememberUpdateIcon() = desktopIcon
