package com.lalilu.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource

data class ContextMenuAction(
    val label: String,
    val icon: DrawableResource,
    val destructive: Boolean = false,
    val perform: () -> Unit,
)

/** Each invocation owns its anchor and content, even when the same item is opened twice. */
class ContextMenuRequest(
    val anchor: IntOffset,
    val actions: List<ContextMenuAction>,
    val touchTargets: Boolean,
    val header: (@Composable () -> Unit)? = null,
)

/** Keep this host in the pointer's Box. A null request lets the last popup finish fading out. */
@Composable
fun AppContextMenu(request: ContextMenuRequest?, onDismiss: () -> Unit) {
    val current by rememberUpdatedState(request)
    val dismiss by rememberUpdatedState(onDismiss)
    val margin = with(LocalDensity.current) { 4.dp.roundToPx() }
    AnimatedContent(
        targetState = request,
        // The popup is drawn in a separate layer. Animate its contents, not the anchor probe.
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        label = "Context menu",
    ) { entry ->
        if (entry == null) return@AnimatedContent
        val active = entry === current
        val opacity by transition.animateFloat(
            transitionSpec = { tween(if (targetState == EnterExitState.Visible) 120 else 90) },
            label = "Menu opacity",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val position = remember(entry, margin) {
            MenuPosition(PointerPopupPositionProvider(margin = margin) { entry.anchor })
        }
        val popup = menuPopupConfig(active, entry.touchTargets)
        Popup(
            popupPositionProvider = position,
            onDismissRequest = { if (entry === current) dismiss() },
            properties = popup.properties,
        ) {
            MenuPanel(
                request = entry,
                interactive = entry === current,
                modifier = popup.modifier.graphicsLayer { alpha = opacity },
            ) { action ->
                if (entry === current) {
                    dismiss()
                    action.perform()
                }
            }
        }
    }
}

internal class MenuPopupConfig(
    val properties: PopupProperties,
    val modifier: Modifier = Modifier,
)

internal expect fun menuPopupConfig(active: Boolean, touchTargets: Boolean): MenuPopupConfig

internal fun defaultMenuPopup(active: Boolean, touchTargets: Boolean) = MenuPopupConfig(
    PopupProperties(
        focusable = active && touchTargets,
        dismissOnBackPress = active,
        dismissOnClickOutside = active,
    )
)

// An exiting scene layer can have an empty input area. Preserve the last placement,
// including any edge flip, while the full panel fades out.
private class MenuPosition(private val delegate: PopupPositionProvider) : PopupPositionProvider {
    private var lastPosition = IntOffset.Zero

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        if (popupContentSize != IntSize.Zero) {
            lastPosition = delegate.calculatePosition(anchorBounds, windowSize, layoutDirection, popupContentSize)
        }
        return lastPosition
    }
}

@Composable
private fun MenuPanel(
    request: ContextMenuRequest,
    interactive: Boolean,
    modifier: Modifier,
    select: (ContextMenuAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    val semantics = if (interactive) {
        Modifier.testTag("app-context-menu")
    } else {
        Modifier.testTag("app-context-menu-exiting").clearAndSetSemantics {}
    }
    Column(
        modifier.widthIn(min = 144.dp, max = 256.dp).width(IntrinsicSize.Max)
            .appMenuSurface()
            .then(semantics)
            // Removing the scroll layer during dismissal can leave only the shadow visible.
            .verticalScroll(scroll, enabled = interactive)
            .padding(4.dp),
    ) {
        if (request.header != null) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { request.header() }
            }
            AppMenuDivider()
        }
        request.actions.forEachIndexed { index, action ->
            if (action.destructive && index > 0 && !request.actions[index - 1].destructive) {
                AppMenuDivider()
            }
            val foreground = if (action.destructive) colors.error else colors.onSurface
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(3.dp))
                    .then(if (interactive) Modifier.clickable(role = Role.Button) { select(action) } else Modifier)
                    .heightIn(min = if (request.touchTargets) 48.dp else 32.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(vectorResource(action.icon), contentDescription = null, modifier = Modifier.size(15.dp), tint = foreground)
                Text(action.label, style = MaterialTheme.typography.bodySmall, color = foreground)
            }
        }
    }
}

@Composable
fun AppMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/** Shared floating surface for context actions, column pickers and drag previews. */
@Composable
fun Modifier.appMenuSurface(): Modifier {
    val colors = MaterialTheme.colorScheme
    val surface = if (colors.surface.luminance() > 0.5f) colors.surfaceContainerLowest else colors.surfaceContainerHigh
    val shape = RoundedCornerShape(8.dp)
    return this.graphicsLayer {
        this.shape = shape
        shadowElevation = 6.dp.toPx()
        clip = true
    }.background(surface).border(1.dp, colors.outlineVariant, shape)
}
