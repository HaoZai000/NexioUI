package com.haooz.nexioui.dropdown

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.theme.NexioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

/** 弹窗内容最大宽度。 */
private val PopupMaxWidth = 288.dp

/** 参与宽度测量的最大条目数。 */
private const val MaxItemsForWidth = 8

/** 参与高度测量的最大条目数。 */
private const val MaxItemsForHeight = 8

/**
 * 弹窗内容列：宽度对齐最宽子项，钳制在 200dp~288dp，超高时纵向滚动。
 *
 * @param onFitsOnScreen 内容是否一屏装得下，拖选据此决定是否接管纵向手势。
 * @param onWidth 内容列实测宽度；二级面板直接使用，不能拿带 chrome 的面板矩形反喂。
 * @param scrollResetKey 换层时复位滚动位置（子菜单应停在顶部）。
 * @param fixedWidth 仅在确实需要外部锁宽时使用；普通弹层留 null，避免宽度反馈。
 */
@Composable
internal fun DropdownEntriesColumn(
    onFitsOnScreen: (Boolean) -> Unit = {},
    onWidth: (Int) -> Unit = {},
    scrollResetKey: Any? = null,
    fixedWidth: Dp? = null,
    content: @Composable () -> Unit,
) {
    val scrollState = rememberScrollState()

    // 换层后回到顶部：子菜单首行是上级项，停在上次位置会看不到它。
    LaunchedEffect(scrollResetKey) {
        if (scrollResetKey != null && scrollState.value != 0) scrollState.scrollTo(0)
    }

    val forcedWidthPx = fixedWidth?.let { with(LocalDensity.current) { it.roundToPx() } }
    val measurePolicy = remember(forcedWidthPx) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints,
            ): MeasureResult {
                val minPx = DropdownDefaults.MinWidth.roundToPx()
                val maxPx = PopupMaxWidth.roundToPx()
                val widthCount = min(MaxItemsForWidth, measurables.size)
                var maxIntrinsic = 0
                for (index in 0 until widthCount) {
                    val width = measurables[index].maxIntrinsicWidth(constraints.maxHeight)
                    if (width > maxIntrinsic) maxIntrinsic = width
                }
                val parentMin = constraints.minWidth
                val parentMax = constraints.maxWidth
                val upper = maxOf(maxPx, parentMin).coerceAtMost(parentMax)
                val lower = maxOf(minPx, parentMin).coerceAtMost(upper)
                val listWidth = forcedWidthPx ?: maxIntrinsic.coerceIn(lower, upper)

                val childConstraints = constraints.copy(
                    minWidth = listWidth,
                    maxWidth = listWidth,
                    minHeight = 0,
                )

                val placeables = ArrayList<Placeable>(measurables.size)
                var listHeight = 0
                for (index in measurables.indices) {
                    val placeable = measurables[index].measure(childConstraints)
                    placeables.add(placeable)
                    listHeight += placeable.height
                }

                return layout(listWidth, listHeight) {
                    var currentY = 0
                    for (index in placeables.indices) {
                        val placeable = placeables[index]
                        placeable.placeRelative(0, currentY)
                        currentY += placeable.height
                    }
                }
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int,
            ): Int {
                val minPx = DropdownDefaults.MinWidth.roundToPx()
                val maxPx = PopupMaxWidth.roundToPx()
                val widthCount = min(MaxItemsForWidth, measurables.size)
                var maxIntrinsic = 0
                for (index in 0 until widthCount) {
                    val intrinsic = measurables[index].maxIntrinsicWidth(Int.MAX_VALUE)
                    if (intrinsic > maxIntrinsic) maxIntrinsic = intrinsic
                }
                val listWidth = forcedWidthPx ?: maxIntrinsic.coerceIn(minPx, maxPx)

                val heightCount = min(MaxItemsForHeight, measurables.size)
                var height = 0
                for (index in 0 until heightCount) {
                    height += measurables[index].minIntrinsicHeight(listWidth)
                }
                return height
            }
        }
    }

    Layout(
        content = content,
        modifier = Modifier
            .focusGroup()
            .height(IntrinsicSize.Min)
            .verticalScroll(state = scrollState)
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 620f),
            )
            .onGloballyPositioned { onWidth(it.size.width) },
        measurePolicy = measurePolicy,
    )

    // maxValue 在内容被 maxHeight 压缩时也会变化，因此用 snapshotFlow 观察。
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.maxValue <= 1 }
            .collect { onFitsOnScreen(it) }
    }
}

/** 条目分割线：0.5dp，浅色 6% 黑 / 深色 10% 白。 */
@Composable
internal fun DropdownDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        thickness = 0.5.dp,
        color = if (NexioTheme.isDark) {
            Color.White.copy(alpha = 0.1f)
        } else {
            Color.Black.copy(alpha = 0.06f)
        },
    )
}

/** 二级展开进度：由弹层提供，一级被点行按它隐藏 */
internal val LocalDropdownSubmenuProgress = compositionLocalOf<() -> Float> { { 0f } }

/**
 * 一级菜单内容，按 [DropdownEntry] 分组。
 *
 * 二级菜单与 MorphDropdownMenu 同模型：从 [LocalDropdownSubmenu] 读取共享状态，
 * 行位置同样按 rowTopInRoot - panelTopInRoot 换算。
 */
@Composable
internal fun DropdownEntriesPopupContent(
    entries: List<DropdownEntry>,
    dropdownColors: DropdownColors,
    onItemActivated: (DropdownItem) -> Unit,
) {
    val density = LocalDensity.current
    val firstRowInsetPx = with(density) { DropdownRowOuterInset.toPx() }
    val submenu = LocalDropdownSubmenu.current
    val dragSelect = LocalDropdownPanelDragSelect.current
    // 与二级面板同一组合来源：面板内容的显隐与一级行隐藏共用这一进度，避免错帧。
    val submenuProgress = LocalDropdownSubmenuProgress.current
    // 拖拽结束后二级转为普通展开态，之后点表头/点空白按常规关闭。
    LaunchedEffect(dragSelect?.isDragging) {
        val state = dragSelect ?: return@LaunchedEffect
        if (!state.isDragging && submenu?.openedByHover == true) {
            submenu.openedByHover = false
        }
    }
    // 静止悬停 0.5s：一级父项触发展开，二级表头触发收起。
    LaunchedEffect(dragSelect) {
        val state = dragSelect ?: return@LaunchedEffect
        snapshotFlow { Triple(state.selected, state.isDragging, state.moveVersion) }
            .collectLatest { (selected, dragging, _) ->
                // 滑到二级子项后，表头才允许松手收起/悬停自动收起。
                if (selected != null && selected.layer > 0 && selected.hoverAction == null) {
                    submenu?.headerArmed = true
                    submenu?.visitedChildren = true
                }
                val hover = selected?.hoverAction
                if (!dragging || hover == null) return@collectLatest
                delay(500.milliseconds)
                if (state.selected !== selected || !state.isDragging || state.hoverSuppressed) {
                    return@collectLatest
                }
                // 表头收起后抑制原地再次展开；一级父项展开不抑制，仍在原地也允许再次停留。
                if (selected.layer > 0) state.suppressHover()
                hover.invoke()
                // 等条目完成注册/注销（含层级启停）后再重新命中，避免落到已失效的 entry。
                withFrameNanos { }
                withFrameNanos { }
                state.retarget()
            }
    }
    val lastEntryIdx = entries.lastIndex
    entries.forEachIndexed { entryIdx, entry ->
        val lastItemIdx = entry.items.lastIndex
        val isFirstEntry = entryIdx == 0
        val isLastEntry = entryIdx == lastEntryIdx
        entry.items.forEachIndexed { itemIdx, option ->
            key(entryIdx, itemIdx) {
                val isFirstRow = isFirstEntry && itemIdx == 0
                val expanded = submenu != null && submenu.expandedKey === option
                var rowTopInPanel by remember { mutableFloatStateOf(0f) }
                var rowHeightPx by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier
                        .onGloballyPositioned { coordinates ->
                            rowTopInPanel = dragSelect?.panelCoordinates
                                ?.localPositionOf(coordinates, Offset.Zero)?.y
                                ?: (coordinates.boundsInRoot().top - (dragSelect?.panelTopInRoot ?: 0f))
                            rowHeightPx = coordinates.size.height.toFloat()
                        }
                        .graphicsLayer {
                            val sub = submenu
                            if (sub != null && sub.sourceKey === option && submenuProgress() > 0.001f) {
                                alpha = 0f
                            }
                        },
                ) {
                    val expandSubmenu: (Boolean) -> Unit = { byHover ->
                        if (option.hasChildren && submenu != null &&
                            (!byHover || submenu.expandedKey !== option)
                        ) {
                            val anchor = rowTopInPanel.coerceAtLeast(0f)
                            val anchorTop = anchor + if (isFirstRow) firstRowInsetPx else 0f
                            val anchorHeight = (rowHeightPx - if (isFirstRow) firstRowInsetPx else 0f)
                                .coerceAtLeast(1f)
                            submenu.expand(
                                key = option,
                                anchorTopPx = anchorTop,
                                anchorHeightPx = anchorHeight,
                                byHover = byHover,
                                header = {
                                    DropdownSubmenuRow(
                                        text = option.text,
                                        summary = option.summary,
                                        icon = option.icon?.let { itemIcon ->
                                            { rowModifier: Modifier -> itemIcon(rowModifier) }
                                        },
                                        hasSubmenu = true,
                                        expanded = submenu.expandedKey != null,
                                        arrowStartDegrees = 0f,
                                        selected = false,
                                        enabled = option.enabled,
                                        colors = dropdownColors,
                                        onClick = {
                                            if (!submenu.openedByHover || submenu.headerArmed ||
                                                submenu.visitedChildren
                                            ) {
                                                submenu.collapse()
                                            }
                                        },
                                        onHoverSettled = {
                                            if (submenu.visitedChildren || !submenu.openedByHover) {
                                                // 悬停收起后本次手势内不再让父项点击重新展开。
                                                dragSelect?.suppressParentClick = true
                                                submenu.collapse()
                                            } else {
                                                submenu.headerArmed = true
                                            }
                                        },
                                    )
                                },
                                content = {
                                    option.children.orEmpty().forEach { child ->
                                        DropdownSubmenuRow(
                                            text = child.text,
                                            summary = child.summary,
                                            icon = child.icon?.let { itemIcon ->
                                                { rowModifier: Modifier -> itemIcon(rowModifier) }
                                            },
                                            hasSubmenu = false,
                                            expanded = false,
                                            arrowStartDegrees = 0f,
                                            selected = child.selected,
                                            enabled = child.enabled && !child.hasChildren,
                                            colors = dropdownColors,
                                            onClick = { onItemActivated(child) },
                                        )
                                    }
                                },
                            )
                        }
                    }
                    DropdownImpl(
                        item = option,
                        optionSize = entry.items.size,
                        isSelected = !option.hasChildren && option.selected,
                        index = itemIdx,
                        dropdownColors = dropdownColors,
                        enabled = entry.enabled && option.enabled,
                        submenuExpanded = expanded,
                        isFirst = isFirstRow,
                        isLast = isLastEntry && itemIdx == lastItemIdx,
                        onSelectedIndexChange = {
                            if (option.hasChildren && submenu != null) {
                                if (dragSelect?.suppressParentClick != true) expandSubmenu(false)
                            } else {
                                onItemActivated(option)
                            }
                        },
                        onHoverSettled = if (option.hasChildren && submenu != null) {
                            { expandSubmenu(true) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        if (entryIdx != lastEntryIdx) {
            DropdownDivider()
        }
    }
}

/** 向 [LazyListScope] 添加 [DropdownEntry] 分组，用于对话面板（不支持二级）。 */
internal fun LazyListScope.dropdownEntriesDialogItems(
    entries: List<DropdownEntry>,
    dropdownColors: DropdownColors,
    onItemActivated: (DropdownItem) -> Unit,
) {
    val lastEntryIdx = entries.lastIndex
    entries.forEachIndexed { entryIdx, entry ->
        items(entry.items.size, key = { itemIdx -> "$entryIdx-$itemIdx" }) { itemIdx ->
            val item = entry.items[itemIdx]
            DropdownImpl(
                item = item,
                optionSize = entry.items.size,
                isSelected = !item.hasChildren && item.selected,
                index = itemIdx,
                dropdownColors = dropdownColors,
                enabled = entry.enabled && item.enabled && !item.hasChildren,
                dialogMode = true,
                onSelectedIndexChange = { onItemActivated(item) },
            )
        }
        if (entryIdx != lastEntryIdx) {
            item(key = "divider-$entryIdx") {
                DropdownDivider()
            }
        }
    }
}
