package com.lalilu.lhome.extensions

import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lalilu.RemixIcon
import com.lalilu.component.AdaptiveLookaheadScope
import com.lalilu.component.LazyGridContent
import com.lalilu.component.adaptiveGridPadding
import com.lalilu.lhome.component.homeLayout
import com.lalilu.navigation.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource


object EntryPanel : LazyGridContent {

    val screenEntry = mutableStateOf<List<Screen>>(emptyList())

    @Composable
    override fun register(): LazyGridScope.() -> Unit {
        LaunchedEffect(Unit) {
            if (screenEntry.value.isEmpty()) {
                screenEntry.value = listOf(
                    "/pages/songs",
                    "/pages/artists",
                    "/pages/albums",
                    "/pages/history",
                    "/pages/playlist",
                    "/pages/search",
                    "/media_source",
                    "/log",
                    "/settings"
                ).mapNotNull { AppRouter.route(it).get() }
                    .distinctBy { it.key }
            }
        }

        return fun LazyGridScope.() {
            val entries = screenEntry.value
            if (entries.isEmpty()) return

            // 入口跨行时保留同一组合节点，让位置和宽度从当前值过渡到新网格。
            item(key = "home_entries", span = { GridItemSpan(maxLineSpan) }) {
                val columns = homeLayout().entryColumns
                AdaptiveLookaheadScope lookahead@{
                    Grid(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = adaptiveGridPadding())
                            .animateBounds(this@lookahead),
                        config = {
                            // 不同语言的入口文案共用相同的列宽。
                            repeat(columns) { column(minmax(0.dp, 1.fr)) }
                            columnGap(8.dp)
                            rowGap(8.dp)
                        }
                    ) {
                        entries.forEach { item ->
                            key(item.key) {
                                val info = (item.actualScreen() as? ScreenInfoFactory)?.provideScreenInfo()
                                EntryItem(
                                    modifier = Modifier.animateBounds(this@lookahead),
                                    title = info?.title?.invoke() ?: item.key,
                                    icon = info?.icon ?: RemixIcon.System.errorWarningLine,
                                    onClick = { AppRouter.intent(NavIntent.Jump(item)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryItem(
    modifier: Modifier = Modifier,
    title: String,
    icon: DrawableResource,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.7f else 1f,
        label = "entry-item-press-alpha"
    )

    val borderColor = if (isPressed)
        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    else
        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)

    val containerColor = if (isPressed)
        MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
    else
        MaterialTheme.colorScheme.surfaceContainerLow

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(vertical = 16.dp, horizontal = 16.dp)
            .alpha(pressedAlpha)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = vectorResource(icon),
                contentDescription = title,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                maxLines = 1
            )
        }
    }
}
