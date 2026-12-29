package com.lalilu.lmedia.component

import com.lalilu.animateThemeColor
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import com.lalilu.RemixIcon
import com.lalilu.component.AppMenuDivider
import com.lalilu.component.appMenuSurface
import com.lalilu.lmedia.sortable.SortManager
import com.lalilu.lmedia.sortable.cycleColumn
import com.lalilu.lmedia.sortable.descending
import com.lalilu.lmedia.sortable.sortKey
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.vectorResource

internal val SongHeaderHeight = 44.dp
private val optionHeight = 32.dp

@Composable
internal fun SongTableHeader(
    layout: SongTableLayout,
    settings: SongColumnSettings,
    onPreview: (SongColumnSettings?) -> Unit,
    onChange: (SongColumnSettings) -> Unit,
    modifier: Modifier = Modifier,
    sorter: SortManager? = null,
    motion: SongRowLayout? = null,
) {
    val columns = motion ?: rememberSongRowLayout(layout) ?: return
    val selection = sorter?.selection?.collectAsState()?.value
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var open by remember { mutableStateOf(false) }
    val drag = remember { ColumnDragState() }
    val movable = layout.fields.filterNot { it.fixed }
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    Box(
        modifier.fillMaxWidth().height(SongHeaderHeight).padding(horizontal = 16.dp)
            .onPreviewKeyEvent {
                if (it.key != Key.Escape || drag.active == null) return@onPreviewKeyEvent false
                drag.cancel()
                onPreview(null)
                true
            }
            .focusRequester(focus).focusable()
            .pointerInput(Unit) {
                awaitEachGesture {
                    var event: PointerEvent
                    do {
                        event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.none { it.changedToDownIgnoreConsumed() })
                    if (event.buttons.isSecondaryPressed) {
                        event.changes.first { it.changedToDownIgnoreConsumed() }.consume()
                        open = true
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            columns.fields.forEach { field ->
                key(field) {
                    val active = drag.active == field
                    val width = if (field == SongField.Title) Modifier.weight(1f)
                        else columns.columnWidth(field, lifted = active)
                    Box(width.offset(x = (-12).dp).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        val source = remember { MutableInteractionSource() }
                        val hovered by source.collectIsHoveredAsState()
                        val focused by source.collectIsFocusedAsState()
                        val keyboardFocus = focused && inputMode.inputMode == InputMode.Keyboard
                        val hot = (hovered || keyboardFocus) && drag.active == null
                        val descending = selection?.descending(field)
                        val sortable = sorter?.supportedActions?.any { it.key() == field.sortKey } == true
                        val tint = if (hot) animateThemeColor(colors.primary).value else colors.onSurfaceVariant
                        val order = if (field.fixed || field !in movable) Modifier else Modifier
                            .semantics { contentDescription = field.label + "，拖动换序" }
                            .moveKeys(field, movable, vertical = false) { target, after ->
                                onChange(settings.move(layout.page, field, target, after))
                            }
                            .columnDrag(longPressOnTouch = true, onDrag = { start, delta ->
                                if (drag.cancelled) return@columnDrag
                                if (drag.active == null) focus.requestFocus()
                                val x = layout.start(field) + with(density) { (start + delta).toDp().value } - 12
                                val target = layout.dropTarget(field, x + 12f)
                                val next = settings.move(layout.page, field, target, movable.indexOf(target) > movable.indexOf(field))
                                drag.update(field, x, next)
                                onPreview(next)
                            }, onEnd = { commit ->
                                drag.finish(commit, onChange)
                                onPreview(null)
                            })
                        Row(
                            Modifier.fillMaxWidth().height(32.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (active || hot) animateThemeColor(colors.primary).value.copy(alpha = .11f) else Color.Transparent)
                                .semantics {
                                    stateDescription = when (descending) {
                                        true -> "降序"
                                        false -> "升序"
                                        null -> "未排序"
                                    }
                                }
                                .then(order)
                                .clickable(source, indication = null, enabled = sortable, role = Role.Button) {
                                    if (drag.active == null) scope.launch { sorter?.cycleColumn(field) }
                                }
                                .padding(start = 12.dp, end = 6.dp)
                                .graphicsLayer { alpha = if (active) drag.reveal else 1f },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(field.label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium,
                                color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (sortable) SortIndicator(descending, hot)
                        }
                        val index = layout.fields.indexOf(field)
                        if (index >= 0 && index < layout.fields.lastIndex && drag.active == null) {
                            ColumnDivider(Modifier.align(Alignment.CenterEnd), layout, settings,
                                layout.fields[index + 1], onPreview, onChange)
                        }
                    }
                }
            }
            Box(columns.coverWidth().width(64.dp), contentAlignment = Alignment.CenterEnd) {
                IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
                    val tint = if (open) animateThemeColor(colors.primary).value else colors.onSurfaceVariant
                    Canvas(Modifier.size(18.dp).semantics { contentDescription = "显示列" }) {
                        for (i in 0..2) {
                            val y = size.height * (i + 1) / 4
                            val x = size.width * if (i == 1) .66f else .34f
                            drawLine(tint, Offset(0f, y), Offset(size.width, y), 1.4.dp.toPx())
                            drawCircle(tint, 2.dp.toPx(), Offset(x, y))
                        }
                    }
                }
                if (open) ColumnMenu(layout, settings, onChange, onDismiss = { open = false })
            }
        }
        drag.active?.let { field ->
            DragChip(drag, field, layout.start(field), vertical = false, descending = selection?.descending(field))
        }
    }
}

@Composable
private fun SortIndicator(descending: Boolean?, hot: Boolean) {
    val color = animateThemeColor(MaterialTheme.colorScheme.primary).value
    val rotation by animateFloatAsState(if (descending == true) 180f else 0f, columnTween())
    val opacity by animateFloatAsState(if (descending != null) 1f else if (hot) .78f else 0f, columnTween())
    Canvas(Modifier.size(14.dp).graphicsLayer { rotationZ = rotation; alpha = opacity }) {
        fun line(x: Float, y: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(x.dp.toPx(), y.dp.toPx()), Offset(x2.dp.toPx(), y2.dp.toPx()),
                strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
        if (descending == null) {
            line(4f, 5f, 7f, 2f)
            line(7f, 2f, 10f, 5f)
            line(4f, 9f, 7f, 12f)
            line(7f, 12f, 10f, 9f)
        } else {
            line(7f, 12f, 7f, 2f)
            line(3f, 6f, 7f, 2f)
            line(7f, 2f, 11f, 6f)
        }
    }
}

private fun SongTableLayout.start(field: SongField) =
    fields.takeWhile { it != field }.sumOf { widths.getValue(it) }.toFloat()

private fun SongTableLayout.dropTarget(field: SongField, x: Float): SongField {
    val movable = fields.filterNot { it.fixed }
    val index = movable.indexOf(field)
    val before = movable.take(index).firstOrNull { x <= start(it) + widths.getValue(it) / 2f }
    val after = movable.drop(index + 1).lastOrNull { x >= start(it) + widths.getValue(it) / 2f }
    return before ?: after ?: field
}

@Composable
private fun ColumnDivider(
    modifier: Modifier,
    layout: SongTableLayout,
    settings: SongColumnSettings,
    right: SongField,
    onPreview: (SongColumnSettings?) -> Unit,
    onChange: (SongColumnSettings) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val density = LocalDensity.current
    var pending by remember { mutableStateOf<SongColumnSettings?>(null) }
    val left = layout.fields[layout.fields.indexOf(right) - 1]
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.width(14.dp).height(36.dp)
            .semantics { contentDescription = "调整" + left.label + "列宽，双击恢复" }
            .hoverable(source)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = if (event.isShiftPressed) 24 else 8
                val delta = when (event.key) {
                    Key.DirectionLeft -> -step
                    Key.DirectionRight -> step
                    Key.Enter -> null
                    else -> return@onKeyEvent false
                }
                onChange(settings.resize(layout, right, delta))
                true
            }.focusable()
            .columnDrag(onDrag = { _, delta ->
                pending = settings.resize(layout, right, with(density) { delta.toDp().value.roundToInt() })
                onPreview(pending)
            }, onEnd = { commit ->
                if (commit) pending?.let(onChange)
                pending = null
                onPreview(null)
            })
            .pointerInput(layout, settings) {
                detectTapGestures(onDoubleTap = { onChange(settings.resize(layout, right, null)) })
            },
        contentAlignment = Alignment.Center
    ) {
        Spacer(Modifier.width(1.dp).height(16.dp)
            .background(if (hovered || pending != null) animateThemeColor(colors.primary).value else colors.outlineVariant))
    }
}

@Composable
private fun ColumnMenu(
    layout: SongTableLayout,
    settings: SongColumnSettings,
    onChange: (SongColumnSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val ordered = settings.ordered(layout.page)
    val drag = remember { ColumnDragState() }
    val preview = (drag.pending ?: settings).ordered(layout.page)
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    Popup(
        popupPositionProvider = ColumnMenuPosition,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier.width(192.dp).appMenuSurface()
                .semantics { dismiss { onDismiss(); true } }
                .verticalScroll(rememberScrollState()).padding(4.dp)
        ) {
            layout.fields.filter { it.fixed }.forEach { field ->
                Row(Modifier.fillMaxWidth().height(optionHeight).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { ColumnLock() }
                    Text(field.label, Modifier.weight(1f).padding(start = 8.dp),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    ColumnHint("固定")
                }
            }
            AppMenuDivider()
            Box(Modifier.fillMaxWidth().height(optionHeight * ordered.size)) {
                ordered.forEachIndexed { index, field ->
                    key(field) {
                        val y by animateFloatAsState(preview.indexOf(field) * optionHeight.value, columnTween())
                        val active = drag.active == field
                        val checked = field in layout.requested
                        val hint = when {
                            checked && field !in layout.fields -> "空间不足"
                            field == SongField.Artist && !checked -> "单独成列"
                            else -> ""
                        }
                        MenuOption(
                            field.label, checked, hint, drag.takeIf { active },
                            Modifier.offset { IntOffset(0, y.dp.roundToPx()) }, hasGrip = true,
                            onClick = { onChange(settings.toggle(field, !checked)) }
                        ) {
                            Box(
                                Modifier.size(optionHeight).semantics { contentDescription = "移动" + field.label }
                                    .moveKeys(field, ordered, vertical = true) { to, after ->
                                        onChange(settings.move(layout.page, field, to, after))
                                    }
                                    .focusable()
                                    .columnDrag(vertical = true, onDrag = { _, dy ->
                                        val top = index * optionHeight.value + with(density) { dy.toDp().value }
                                        val to = (top / optionHeight.value).roundToInt().coerceIn(ordered.indices)
                                        drag.update(field, top + optionHeight.value / 2,
                                            settings.move(layout.page, field, ordered[to], to > index))
                                    }, onEnd = { drag.finish(it, onChange) }),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(vectorResource(RemixIcon.Editor.draggable), null, Modifier.size(16.dp),
                                    tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                drag.active?.let { field ->
                    DragChip(drag, field, ordered.indexOf(field) * optionHeight.value, vertical = true)
                }
            }
            AppMenuDivider()
            MenuOption("显示封面", settings.cover, onClick = { onChange(settings.copy(cover = !settings.cover)) }) {
                Icon(vectorResource(RemixIcon.Media.imageLine), null, Modifier.padding(horizontal = 8.dp).size(16.dp),
                    tint = colors.onSurfaceVariant)
            }
            MenuOption("恢复默认", onClick = { onChange(SongColumnSettings()) }) {
                Icon(vectorResource(RemixIcon.System.refreshLine), null, Modifier.padding(horizontal = 8.dp).size(16.dp),
                    tint = colors.onSurfaceVariant)
            }
        }
    }
}

private object ColumnMenuPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width
            else anchorBounds.left
        val y = if (anchorBounds.bottom + popupContentSize.height <= windowSize.height) anchorBounds.bottom
            else anchorBounds.top - popupContentSize.height
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        )
    }
}

@Composable
private fun MenuOption(
    label: String,
    checked: Boolean? = null,
    hint: String = "",
    drag: ColumnDragState? = null,
    modifier: Modifier = Modifier,
    hasGrip: Boolean = false,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val action = if (checked == null) Modifier.clickable(onClick = onClick)
        else Modifier.toggleable(checked, role = Role.Checkbox) { onClick() }
    Row(
        modifier.fillMaxWidth().height(optionHeight).clip(RoundedCornerShape(4.dp))
            .hoverable(source)
            .background(if (hovered || drag != null) animateThemeColor(colors.primary).value.copy(alpha = .11f) else Color.Transparent)
            .then(if (hasGrip) Modifier else action)
            .graphicsLayer { alpha = drag?.reveal ?: 1f },
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Row(Modifier.weight(1f).fillMaxHeight().then(if (hasGrip) action else Modifier).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodySmall)
            if (hint.isNotEmpty()) ColumnHint(hint)
            if (checked == true) {
                Icon(vectorResource(RemixIcon.System.checkLine), null, Modifier.size(16.dp), tint = animateThemeColor(colors.primary).value)
            }
        }
    }
}

private class ColumnDragState {
    var active by mutableStateOf<SongField?>(null)
    var position by mutableFloatStateOf(0f)
    var pending by mutableStateOf<SongColumnSettings?>(null)
    var cancelled by mutableStateOf(false)
    var landing by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    val reveal get() = ((progress - .65f) / .35f).coerceIn(0f, 1f)

    fun update(field: SongField, center: Float, next: SongColumnSettings) {
        active = field
        progress = 0f
        position = center
        pending = next
        landing = false
    }

    fun cancel() {
        cancelled = !landing
        pending = null
        active = null
        landing = false
    }

    fun finish(commit: Boolean, onChange: (SongColumnSettings) -> Unit) {
        if (commit && !cancelled) pending?.let(onChange)
        pending = null
        landing = active != null
        cancelled = false
    }
}

@Composable
private fun DragChip(
    drag: ColumnDragState, field: SongField, destination: Float, vertical: Boolean, descending: Boolean? = null,
) {
    LaunchedEffect(field, drag.landing) {
        if (drag.landing) {
            animate(0f, 1f, animationSpec = columnTween()) { value, _ -> drag.progress = value }
            drag.active = null
            drag.landing = false
        }
    }
    val colors = MaterialTheme.colorScheme
    val padding = if (vertical) 8.dp else 10.dp
    val gap = if (vertical) 8.dp else 5.dp
    val grip = 16.dp
    Row(
        Modifier.zIndex(2f).layout { measurable, constraints ->
            val chip = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(chip.width, chip.height) {
                val start = drag.position.dp.toPx() - (if (vertical) chip.height else chip.width) / 2f
                // Align the floating label with its destination, accounting for the grip.
                val end = destination.dp.toPx() - if (vertical) 0f else (padding + grip + gap).toPx()
                val pos = (start + (end - start) * drag.progress).roundToInt()
                val lift = (-3.dp.toPx() * (1f - drag.progress)).roundToInt()
                chip.placeRelative(if (vertical) 0 else pos, if (vertical) pos else lift)
            }
        }.graphicsLayer { alpha = 1f - drag.reveal }
            .appMenuSurface().height(optionHeight).padding(horizontal = padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        Icon(vectorResource(RemixIcon.Editor.draggable), null, Modifier.size(grip), tint = colors.onSurfaceVariant)
        Text(field.label, color = animateThemeColor(colors.primary).value,
            style = if (vertical) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelMedium)
        if (descending != null) SortIndicator(descending, false)
    }
}

@Composable
private fun ColumnHint(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ColumnLock() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .65f)
    Canvas(Modifier.size(12.dp)) {
        val pen = Stroke(1.2.dp.toPx())
        drawArc(color, 180f, 180f, false, Offset(3.dp.toPx(), 1.dp.toPx()), Size(6.dp.toPx(), 7.dp.toPx()), style = pen)
        drawRect(color, Offset(2.dp.toPx(), 5.dp.toPx()), Size(8.dp.toPx(), 6.dp.toPx()), style = pen)
    }
}

private fun Modifier.moveKeys(
    field: SongField, fields: List<SongField>, vertical: Boolean,
    move: (SongField, Boolean) -> Unit,
) = onKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown || !event.isAltPressed) return@onKeyEvent false
    val direction = when (event.key) {
        if (vertical) Key.DirectionUp else Key.DirectionLeft -> -1
        if (vertical) Key.DirectionDown else Key.DirectionRight -> 1
        else -> return@onKeyEvent false
    }
    fields.getOrNull(fields.indexOf(field) + direction)?.let { move(it, direction > 0) }
    true
}

// 在按下时冻结列宽、顺序及回调。拖动重排预览会触发重组，不能用每一帧的新宽度累加位移。
@Composable
private fun Modifier.columnDrag(
    vertical: Boolean = false,
    longPressOnTouch: Boolean = false,
    onDrag: (start: Float, distance: Float) -> Unit,
    onEnd: (commit: Boolean) -> Unit,
): Modifier {
    val latestDrag by rememberUpdatedState(onDrag)
    val latestEnd by rememberUpdatedState(onEnd)
    return pointerHoverIcon(PointerIcon.Hand).pointerInput(vertical, longPressOnTouch) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture
            if (longPressOnTouch && down.type == PointerType.Touch) {
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            }
            val update = latestDrag
            val finish = latestEnd
            val start = if (vertical) down.position.y else down.position.x
            var total = 0f
            var moved = false
            var completed = false
            try {
                completed = drag(down.id) { change ->
                    val changeBy = change.positionChange()
                    total += if (vertical) changeBy.y else changeBy.x
                    if (moved || kotlin.math.abs(total) > (if (longPressOnTouch) 6.dp else 2.dp).toPx()) {
                        moved = true
                        change.consume()
                        update(start, total)
                    }
                }
            } finally {
                if (moved) finish(completed)
            }
        }
    }
}
