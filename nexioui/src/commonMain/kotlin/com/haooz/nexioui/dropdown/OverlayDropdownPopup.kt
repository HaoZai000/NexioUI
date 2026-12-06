package com.haooz.nexioui.dropdown

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.overlaydialog.OverlayDialog
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop

/**
 * 单个 [DropdownEntry] 的弹层。
 *
 * @param show 是否显示。
 * @param onDismiss 关闭回调。
 * @param onDismissFinished 退场动画完成回调。
 * @param maxHeight 最大高度。
 * @param renderInRootScaffold 是否在根容器渲染；弹层始终使用窗口层，避免定位被裁剪。
 * @param liquidGlassBackdrop 玻璃采样层。
 * @param onFractionProgress 展开进度回调。
 * @param collapseSize 收起态尺寸。
 * @param collapseExtra 收起态尺寸补偿。
 * @param collapseContent 收起态内容。
 * @param dragSelectState 跟手滑选状态。
 */
@Composable
fun OverlayDropdownPopup(
    entry: DropdownEntry,
    show: Boolean,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
    maxHeight: Dp?,
    dropdownColors: DropdownColors,
    renderInRootScaffold: Boolean,
    collapseOnSelection: Boolean = true,
    liquidGlassBackdrop: GlassBackdrop? = null,
    onFractionProgress: ((Float) -> Unit)? = null,
    collapseSize: IntSize? = null,
    collapseExtra: DpSize = DpSize.Zero,
    collapseContent: (@Composable () -> Unit)? = null,
    dragSelectState: DropdownPanelDragSelectState? = null,
) {
    val entries = remember(entry) { listOf(entry) }
    OverlayDropdownPopup(
        entries = entries,
        show = show,
        onDismiss = onDismiss,
        onDismissFinished = onDismissFinished,
        maxHeight = maxHeight,
        dropdownColors = dropdownColors,
        renderInRootScaffold = renderInRootScaffold,
        collapseOnSelection = collapseOnSelection,
        liquidGlassBackdrop = liquidGlassBackdrop,
        onFractionProgress = onFractionProgress,
        collapseSize = collapseSize,
        collapseExtra = collapseExtra,
        collapseContent = collapseContent,
        dragSelectState = dragSelectState,
    )
}

/** 一个或多个 [DropdownEntry] 分组的弹层。 */
@Composable
fun OverlayDropdownPopup(
    entries: List<DropdownEntry>,
    show: Boolean,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
    maxHeight: Dp?,
    dropdownColors: DropdownColors,
    renderInRootScaffold: Boolean,
    collapseOnSelection: Boolean = entries.size <= 1,
    liquidGlassBackdrop: GlassBackdrop? = null,
    onFractionProgress: ((Float) -> Unit)? = null,
    collapseSize: IntSize? = null,
    collapseExtra: DpSize = DpSize.Zero,
    collapseContent: (@Composable () -> Unit)? = null,
    dragSelectState: DropdownPanelDragSelectState? = null,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val currentCollapseOnSelection by rememberUpdatedState(collapseOnSelection)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentHapticFeedback by rememberUpdatedState(hapticFeedback)

    // 二级菜单与 MorphDropdownMenu 同模型：不是独立浮层，而是同一弹层容器的最后一个 slot。
    val submenuState = remember { DropdownSubmenuState() }
    val submenuProgress = remember { Animatable(0f) }
    var submenuMounted by remember { mutableStateOf(false) }
    val submenuOpen = submenuState.expandedKey != null

    LaunchedEffect(show) {
        if (!show) {
            submenuState.reset()
            if (submenuMounted) {
                submenuProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.95f, stiffness = 900f, visibilityThreshold = 0.0001f),
                )
                submenuMounted = false
                submenuState.isMounted = false
                submenuState.panelHeightPx = 0f
            } else {
                submenuProgress.snapTo(0f)
            }
        }
    }
    LaunchedEffect(submenuOpen) {
        if (submenuOpen) {
            submenuMounted = true
            submenuState.isMounted = true
            submenuProgress.animateTo(
                targetValue = 1f,
                // 低刚度保持柔和，低阻尼让回弹清楚可见。
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f, visibilityThreshold = 0.0001f),
            )
        } else if (submenuMounted && show) {
            submenuProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 620f, visibilityThreshold = 0.0001f),
            )
            // 与面板移除同一次快照提交，一级行在面板消失的同一帧恢复。
            submenuMounted = false
            submenuState.isMounted = false
            submenuState.panelHeightPx = 0f
        }
    }

    // 叶子条目被选中：先收二级，再执行回调并按需收起整块菜单。
    val onItemActivated: (DropdownItem) -> Unit = remember {
        { item ->
            currentHapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            submenuState.collapse()
            item.onClick?.invoke()
            if (currentCollapseOnSelection) currentOnDismiss()
        }
    }

    DropdownPopupLayout(
        show = show,
        maxHeight = maxHeight,
        liquidGlassBackdrop = liquidGlassBackdrop,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        onFractionProgress = onFractionProgress,
        collapseSize = collapseSize,
        collapseExtra = collapseExtra,
        collapseContent = collapseContent,
        dragSelectState = dragSelectState,
        renderInRootScaffold = renderInRootScaffold,
        // 二级展开时一级不再接收新手势；但正在进行的拖拽要保活，便于跨到二级继续滑选。
        dragSelectEnabled = { !submenuOpen || dragSelectState?.isDragging == true },
        submenuProgress = { submenuProgress.value },
        submenuState = submenuState,
        submenuMounted = submenuMounted,
        // 点空白处直接关闭整个弹层（含二级），与返回键一致。
        onScrimClick = onDismiss,
    ) {
        DropdownEntriesColumn(
            onFitsOnScreen = { fits -> dragSelectState?.fitsOnScreen = fits },
        ) {
            DropdownEntriesPopupContent(
                entries = entries,
                dropdownColors = dropdownColors,
                onItemActivated = onItemActivated,
            )
        }
    }
}

/** [DropdownEntry] 的弹窗对话。 */
@Composable
fun OverlayDropdownDialog(
    entry: DropdownEntry,
    title: String,
    dialogButtonString: String,
    show: Boolean,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
    dropdownColors: DropdownColors,
    popupModifier: Modifier = Modifier,
    renderInRootScaffold: Boolean = true,
    collapseOnSelection: Boolean = true,
    liquidGlassBackdrop: GlassBackdrop? = null,
) {
    val entries = remember(entry) { listOf(entry) }
    OverlayDropdownDialog(
        entries = entries,
        title = title,
        dialogButtonString = dialogButtonString,
        show = show,
        onDismiss = onDismiss,
        onDismissFinished = onDismissFinished,
        dropdownColors = dropdownColors,
        popupModifier = popupModifier,
        renderInRootScaffold = renderInRootScaffold,
        collapseOnSelection = collapseOnSelection,
        liquidGlassBackdrop = liquidGlassBackdrop,
    )
}

/** 一个或多个 [DropdownEntry] 分组的弹窗对话。 */
@Composable
fun OverlayDropdownDialog(
    entries: List<DropdownEntry>,
    title: String,
    dialogButtonString: String,
    show: Boolean,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
    dropdownColors: DropdownColors,
    popupModifier: Modifier = Modifier,
    renderInRootScaffold: Boolean = true,
    collapseOnSelection: Boolean = entries.size <= 1,
    liquidGlassBackdrop: GlassBackdrop? = null,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val currentCollapseOnSelection by rememberUpdatedState(collapseOnSelection)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentHapticFeedback by rememberUpdatedState(hapticFeedback)
    val onItemActivated: (DropdownItem) -> Unit = remember {
        { item ->
            currentHapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            item.onClick?.invoke()
            if (currentCollapseOnSelection) currentOnDismiss()
        }
    }

    OverlayDialog(
        show = show,
        modifier = popupModifier,
        title = title,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        insideMargin = DpSize(0.dp, 24.dp),
        renderInRootScaffold = renderInRootScaffold,
        liquidGlassBackdrop = liquidGlassBackdrop,
    ) {
        Column {
            LazyColumn(
                modifier = Modifier.heightIn(max = 440.dp),
            ) {
                dropdownEntriesDialogItems(
                    entries = entries,
                    dropdownColors = dropdownColors,
                    onItemActivated = onItemActivated,
                )
            }
            TextButton(
                modifier = Modifier
                    .padding(start = 24.dp, top = 12.dp, end = 24.dp)
                    .fillMaxWidth(),
                onClick = onDismiss,
            ) {
                NexioText(
                    text = dialogButtonString,
                    color = NexioTheme.colorScheme.primary,
                )
            }
        }
    }
}
