package com.lalilu.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource

data class ContextMenuAction(
    val label: String,
    val icon: DrawableResource,
    val destructive: Boolean = false,
    val perform: () -> Unit,
)

/** Overlay in the same Box that received the pointer. The anchor is in local pixels. */
@Composable
fun AppContextMenu(
    anchor: IntOffset,
    actions: List<ContextMenuAction>,
    touchTargets: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surface = if (colors.surface.luminance() > 0.5f) colors.surfaceContainerLowest else colors.surfaceContainerHigh

    Box(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
        Box(Modifier.absoluteOffset { anchor }) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = onDismiss,
                modifier = Modifier.widthIn(min = 144.dp),
                shape = RoundedCornerShape(6.dp),
                containerColor = surface,
                tonalElevation = 0.dp,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                actions.forEachIndexed { index, action ->
                    if (action.destructive && index > 0 && !actions[index - 1].destructive) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            color = colors.outlineVariant,
                        )
                    }
                    val foreground = if (action.destructive) colors.error else colors.onSurface
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .clickable(role = Role.Button) {
                                onDismiss()
                                action.perform()
                            }
                            .heightIn(min = if (touchTargets) 48.dp else 32.dp)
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
    }
}
