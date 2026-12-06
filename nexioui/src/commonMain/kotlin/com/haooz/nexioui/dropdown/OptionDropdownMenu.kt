package com.haooz.nexioui.dropdown

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.basiccomponent.BasicComponent
import com.haooz.nexioui.basiccomponent.BasicComponentColors
import com.haooz.nexioui.basiccomponent.BasicComponentDefaults
import com.haooz.nexioui.theme.NexioTheme

private fun resolveSelectedText(entries: List<DropdownEntry>): String? {
    for ((items) in entries) {
        for ((text, _, selected, _, _, _, children) in items) {
            if (selected) return text
            // 选中项可能在子菜单里，触发区要显示真正的选中项。
            children?.let { children ->
                children.firstOrNull { it.selected }?.let { return it.text }
            }
        }
    }
    return null
}

/**
 * 触发区内容：选中文字 + 右侧下拉箭头。
 *
 * 同一份内容渲染两处且尺寸一致：`BasicComponent` 的 endActions（弹窗外静态行，兼实测收起尺寸）
 * 与弹窗内收起态（`collapseContent`）。因 [DropdownArrowEndAction] 是 RowScope 扩展，这里也是。
 *
 * @param alpha 整体透明度，必须在组合期读取：退场结束与弹窗移除要在同一次重组生效，
 *   否则触发区会提前冒出来与收起态内容叠字。
 */
@Composable
private fun RowScope.DropdownTriggerContent(
    selectedText: String?,
    actionColor: Color,
    alpha: Float,
) {
    if (selectedText != null) {
        Text(
            text = selectedText,
            fontSize = 14.2.sp,
            color = NexioTheme.colorScheme.onSurfaceVariantActions,
            maxLines = 1,
            modifier = Modifier
                .padding(end = 8.dp)
                .graphicsLayer { this.alpha = alpha },
        )
    }
    DropdownArrowEndAction(
        actionColor = actionColor,
        modifier = Modifier.graphicsLayer { this.alpha = alpha },
    )
}

/**
 * 收起态胶囊的默认额外补偿：收起尺寸 = 「选中文字 + 箭头」实测尺寸 + 此补偿，
 * 只加在 lerp 起点（展开终点仍是面板自然尺寸）。单页可用 `collapseExtra` 覆盖。
 */
private val DefaultCollapseExtra = DpSize(14.dp, 10.dp)

/**
 * 以 [BasicComponent] 包装的 [OverlayDropdownPopup]，对应单个 [DropdownEntry]。
 *
 * [summary] 为 null 时自动显示当前选中的 [DropdownItem] 文本。
 */
@Composable
fun OptionDropdownMenu(
    entry: DropdownEntry,
    title: String,
    modifier: Modifier = Modifier,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    summary: String? = null,
    summaryColor: BasicComponentColors = BasicComponentDefaults.summaryColor(),
    dropdownColors: DropdownColors = DropdownDefaults.dropdownColors(),
    startAction: @Composable (() -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
    maxHeight: Dp? = null,
    enabled: Boolean = true,
    renderInRootScaffold: Boolean = true,
    collapseOnSelection: Boolean = true,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    liquidGlassBackdrop: com.haooz.softglass.backdrop.GlassBackdrop? = null,
    collapseExtra: DpSize = DefaultCollapseExtra,
) {
    val entries = remember(entry) { listOf(entry) }
    OptionDropdownMenu(
        entries = entries,
        title = title,
        modifier = modifier,
        titleColor = titleColor,
        summary = summary,
        summaryColor = summaryColor,
        dropdownColors = dropdownColors,
        startAction = startAction,
        bottomAction = bottomAction,
        insideMargin = insideMargin,
        maxHeight = maxHeight,
        enabled = enabled,
        renderInRootScaffold = renderInRootScaffold,
        collapseOnSelection = collapseOnSelection,
        onExpandedChange = onExpandedChange,
        liquidGlassBackdrop = liquidGlassBackdrop,
        collapseExtra = collapseExtra,
    )
}

/** 以 [BasicComponent] 包装的 [OverlayDropdownPopup]，对应一个或多个 [DropdownEntry] 分组。 */
@Composable
fun OptionDropdownMenu(
    entries: List<DropdownEntry>,
    title: String,
    modifier: Modifier = Modifier,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    summary: String? = null,
    summaryColor: BasicComponentColors = BasicComponentDefaults.summaryColor(),
    dropdownColors: DropdownColors = DropdownDefaults.dropdownColors(),
    startAction: @Composable (() -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
    maxHeight: Dp? = null,
    enabled: Boolean = true,
    renderInRootScaffold: Boolean = true,
    collapseOnSelection: Boolean = entries.size <= 1,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    liquidGlassBackdrop: com.haooz.softglass.backdrop.GlassBackdrop? = null,
    collapseExtra: DpSize = DefaultCollapseExtra,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isDropdownExpanded = remember { mutableStateOf(false) }
    val isHoldDown = remember { mutableStateOf(false) }
    val hapticFeedback = LocalHapticFeedback.current
    val currentHapticFeedback by rememberUpdatedState(hapticFeedback)
    val currentOnExpandedChange = rememberUpdatedState(onExpandedChange)

    // 触发内容只在彻底退场后显示。不能用 fraction 判断：退场 spring 阻尼 0.85 会过冲到负值
    // 并在 0 附近振荡，阈值会误判。onDismissFinished 是动画全部结束、snapTo(0) 后才发出的信号。
    var popupFullyDismissed by remember { mutableStateOf(true) }

    val setExpanded: (Boolean) -> Unit = remember {
        { expanded ->
            if (isDropdownExpanded.value != expanded) {
                isDropdownExpanded.value = expanded
                currentOnExpandedChange.value?.invoke(expanded)
            }
        }
    }

    // 展开后延后两帧再藏：第一帧画出收起态，第二帧确保已上屏，避免中间空一帧。
    LaunchedEffect(isDropdownExpanded.value) {
        if (isDropdownExpanded.value) {
            repeat(2) { withFrameNanos { } }
            popupFullyDismissed = false
        }
    }

    // 弹窗展开进度，驱动触发内容淡入淡出。
    val fractionState = remember { mutableStateOf(0f) }
    // 触发区实测尺寸，作为弹窗收起态起点尺寸。
    var triggerSize by remember { mutableStateOf(IntSize.Zero) }
    // 退场后是否显示触发区内容。硬切：展开立即消失，退场结束立即出现。
    // 节点保留并只置 alpha=0：该 Row 挂了 onSizeChanged 上报 collapseSize，
    // 摘掉会让 triggerSize 归零，弹窗就不知道从哪长出。组合期读取，与弹窗移除同帧切换。
    val triggerAlpha: Float = if (popupFullyDismissed) 1f else 0f

    // 跟手滑选状态必须由本组件持有：弹层挂在 Scaffold 宿主里，滑动结果要跨层回传。
    val dragSelectState = remember {
        DropdownPanelDragSelectState(maskMode = DropdownMaskMode.Sliding)
    }

    val nonEmptyEntries = entries.filter { it.items.isNotEmpty() }
    val hasEntries = nonEmptyEntries.isNotEmpty()
    val actualEnabled = enabled && hasEntries
    val selectedText = resolveSelectedText(nonEmptyEntries)
    val actionColor = if (actualEnabled) {
        NexioTheme.colorScheme.onSurfaceVariantActions
    } else {
        NexioTheme.colorScheme.disabledOnSecondaryVariant
    }

    val handleClick = remember(actualEnabled) {
        {
            if (actualEnabled) {
                setExpanded(!isDropdownExpanded.value)
                if (isDropdownExpanded.value) {
                    isHoldDown.value = true
                    currentHapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
            }
        }
    }

    BasicComponent(
        modifier = modifier,
        interactionSource = interactionSource,
        insideMargin = insideMargin,
        title = title,
        titleColor = titleColor,
        summary = summary,
        summaryColor = summaryColor,
        startAction = startAction,
        endActions = {
            // 实测触发区尺寸，作为弹窗收起态起点；用 Row 包一层以从该内容原位长出。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.onSizeChanged { triggerSize = it },
            ) {
                DropdownTriggerContent(
                    selectedText = selectedText,
                    actionColor = actionColor,
                    alpha = triggerAlpha,
                )
            }
            if (hasEntries) {
                OverlayDropdownPopup(
                    entries = nonEmptyEntries,
                    show = isDropdownExpanded.value,
                    onDismiss = { setExpanded(false) },
                    onDismissFinished = {
                        isHoldDown.value = false
                        popupFullyDismissed = true
                    },
                    maxHeight = maxHeight,
                    dropdownColors = dropdownColors,
                    renderInRootScaffold = renderInRootScaffold,
                    collapseOnSelection = collapseOnSelection,
                    liquidGlassBackdrop = liquidGlassBackdrop,
                    onFractionProgress = { fraction ->
                        fractionState.value = fraction
                    },
                    collapseSize = triggerSize,
                    collapseExtra = collapseExtra,
                    dragSelectState = dragSelectState,
                    // 收起态显示同样的「选中文字 + 箭头」，弹窗由它原位长成菜单。
                    collapseContent = {
                        DropdownTriggerContent(
                            selectedText = selectedText,
                            actionColor = actionColor,
                            alpha = 1f,
                        )
                    },
                )
            }
        },
        bottomAction = bottomAction,
        onClick = handleClick,
        role = Role.DropdownList,
        holdDownState = isHoldDown.value,
        enabled = actualEnabled,
    )
}
