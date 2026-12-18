package com.haooz.nexioui.dropdown

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.haooz.nexioui.interaction.InteractiveHighlight
import com.haooz.nexioui.interaction.ProvideGlassPressLight
import com.haooz.nexioui.internal.drawBlurredPathShadow
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.navigationback.LocalNexioPredictiveBackEnabled
import com.haooz.nexioui.navigationback.rememberNavigationBack
import com.haooz.nexioui.overlaydialog.LocalNexioDialogInnerStates
import com.haooz.nexioui.overlaydialog.LocalNexioDialogStates
import com.haooz.nexioui.overlaydialog.LocalNexioRootDialogStates
import com.haooz.nexioui.overlaydialog.NexioDialogEntry
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCombinedBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.backdrop.effects.runtimeShaderEffect
import com.haooz.softglass.glass.BrightLargeTone
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.ThemeFill
import com.haooz.softglass.glass.applySoftGlass
import com.haooz.softglass.platform.isRenderEffectSupported
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

// 进场：尺寸 spring 0.77/220，锚点迁移 spring 0.77/420。
private val FractionEnterAnimSpec =
    spring(dampingRatio = 0.77f, stiffness = 220f, visibilityThreshold = 0.0001f)
// 退场：尺寸 spring 0.85/650，锚点迁移 tween(340)。
private val FractionExitAnimSpec =
    spring(dampingRatio = 0.85f, stiffness = 650f, visibilityThreshold = 0.0001f)
private val OriginEnterAnimSpec =
    spring(dampingRatio = 0.77f, stiffness = 420f, visibilityThreshold = 0.0001f)
private val OriginExitAnimSpec =
    tween<Float>(340, easing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f))
/** 面板圆角。 */
private val PanelCornerRadius = 25.dp

/** 面板外投影预留的留白。 */
private val PopupShadowPadding = 24.dp

/** 玻璃盒为 spring 过冲额外撑出的余量。 */
private val PopupOvershootRoom = 14.dp

/** 弹窗内容相对面板的额外占位，定位时需扣回。 */
private val PopupChrome = PopupShadowPadding + PopupOvershootRoom

/** 弹窗相对锚点的补偿。 */
private val DropdownAnchorOffsetX = 7.dp
private val DropdownAnchorOffsetY = 5.dp

private const val PopupGlassKey = "NexioSoftGlassLiveDropdownPopup"

private const val ShadowArgbLight = 0x1A000000
private const val ShadowArgbDark = 0x2E000000
private const val ShadowBlur = 12f
private const val ShadowExtend = 2f
private const val ShadowAlphaGain = 3.2f

private const val ContainerAlphaEnter = 7f
private const val ContainerAlphaExit = 3.6f
private const val ContentEnterFrom = 0.22f
private const val ContentEnterTo = 0.62f
private const val ContentExitFrom = 0.30f
private const val ContentExitTo = 0.78f
private const val CollapseIconKEnter = 3.2f
private const val CollapseIconKExit = 1.7f

/** layout 阶段算出的锚点角，普通对象，draw 同帧可读。 */
internal class DropdownPopupAnchors {
    var rightAligned: Boolean = false
    var showAbove: Boolean = false
}

/** 下拉弹窗定位：优先向下，空间不足翻到上方，最后居中；水平按对齐方式并钳制在窗口内。 */
private class DropdownPopupPositionProvider(
    private val offsetX: Int,
    private val offsetY: Int,
    private val chromePx: Int,
    private val safeTop: Int,
    private val safeBottom: Int,
    private val alignEnd: Boolean,
    private val alignBelow: Boolean,
    private val anchors: DropdownPopupAnchors,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val windowBounds = IntRect(
            left = 0,
            top = safeTop,
            right = windowSize.width,
            bottom = (windowSize.height - safeBottom).coerceAtLeast(safeTop),
        )
        val panelWidth = (popupContentSize.width - 2 * chromePx).coerceAtLeast(1)
        val panelHeight = (popupContentSize.height - 2 * chromePx).coerceAtLeast(1)

        val spaceBelow = windowBounds.bottom - anchorBounds.bottom
        val spaceAbove = anchorBounds.top - windowBounds.top
        val panelTop: Int
        val showAbove: Boolean
        when {
            // 二级菜单必须从该行向下生长，翻到上方首行会对不齐。
            alignBelow -> {
                panelTop = anchorBounds.top - offsetY
                showAbove = false
            }
            spaceBelow > panelHeight -> {
                panelTop = anchorBounds.top - offsetY
                showAbove = false
            }
            spaceAbove > panelHeight -> {
                panelTop = anchorBounds.bottom - panelHeight + offsetY
                showAbove = true
            }
            else -> {
                panelTop = anchorBounds.top + anchorBounds.height / 2 - panelHeight / 2
                showAbove = false
            }
        }

        val desiredLeft = if (alignEnd) {
            anchorBounds.right - panelWidth + offsetX
        } else {
            anchorBounds.left + offsetX
        }
        val maxLeft = (windowBounds.right - panelWidth).coerceAtLeast(windowBounds.left)
        val panelLeft = desiredLeft.coerceIn(windowBounds.left, maxLeft)
        val maxTop = (windowBounds.bottom - panelHeight).coerceAtLeast(windowBounds.top)
        val top = panelTop.coerceIn(windowBounds.top, maxTop)

        anchors.rightAligned = alignEnd
        anchors.showAbove = showAbove
        return IntOffset(panelLeft - chromePx, top - chromePx)
    }
}

/**
 * 弹层宿主：负责进出场动画、锚点定位与面板绘制。
 *
 * 与对话框一样挂进 Scaffold 的弹层宿主，在同一窗口绘制 —— 独立 `Popup` 窗口拿不到
 * NavigationEventDispatcher（返回键 / 预测性返回失效），且窗口销毁晚于组合会闪一帧空白。
 *
 * @param anchorBoundsOverride 锚点覆盖：非空时改用调用方给的窗口矩形。
 * @param contentFade 内容是否随进度淡出；二级菜单传 false，避免一级行硬隐藏时出现空白。
 * @param submenuProgress 二级展开进度；一级面板据此退后（缩放 + 压暗）。
 * @param alignBelow 强制从锚点向下展开（二级菜单用），不做翻转。
 * @param contentScaleOnEnter 进场是否缩放内容；二级菜单传 false，由面板矩形直接裁剪高度。
 */
@Composable
internal fun DropdownPopupLayout(
    show: Boolean,
    maxHeight: Dp?,
    liquidGlassBackdrop: GlassBackdrop?,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    onFractionProgress: ((Float) -> Unit)?,
    collapseSize: IntSize?,
    collapseExtra: DpSize,
    collapseContent: (@Composable () -> Unit)?,
    dragSelectState: DropdownPanelDragSelectState?,
    renderInRootScaffold: Boolean = true,
    alignEnd: Boolean = true,
    anchorOffsetX: Dp = DropdownAnchorOffsetX,
    anchorOffsetY: Dp = DropdownAnchorOffsetY,
    anchorBoundsOverride: (() -> IntRect)? = null,
    contentFade: Boolean = true,
    submenuProgress: () -> Float = { 0f },
    submenuState: DropdownSubmenuState? = null,
    submenuMounted: Boolean = false,
    onScrimClick: () -> Unit = onDismissRequest,
    alignBelow: Boolean = false,
    contentScaleOnEnter: Boolean = true,
    content: @Composable () -> Unit,
) {
    val fractionProgress = remember { Animatable(0f) }
    val originProgress = remember { Animatable(0f) }
    // 返回收起进度，仅作为乘子与 fraction/origin 相乘：
    // 预测性手势和普通返回都驱动同一个乘子，因此同一进度下视觉完全一致。
    val backDismiss = remember { Animatable(0f) }
    val backScope = rememberCoroutineScope()
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    val currentOnDismissFinished by rememberUpdatedState(onDismissFinished)
    val internalVisible = remember { mutableStateOf(false) }

    // 锚点：本组合位于触发区所在行内，父节点即触发区，取窗口坐标供弹层定位。
    val anchorBounds = remember { mutableStateOf(IntRect.Zero) }
    Spacer(
        modifier = Modifier.onGloballyPositioned { coordinates ->
            val parent = coordinates.parentLayoutCoordinates ?: return@onGloballyPositioned
            val position = parent.positionInWindow()
            anchorBounds.value = IntRect(
                left = position.x.roundToInt(),
                top = position.y.roundToInt(),
                right = position.x.roundToInt() + parent.size.width,
                bottom = position.y.roundToInt() + parent.size.height,
            )
        },
    )

    val navBackState = rememberNavigationBack()
    val predictiveBackEnabled by rememberUpdatedState(LocalNexioPredictiveBackEnabled.current)
    navBackState.handler(
        enabled = show,
        onBackCompleted = {
            // 退回普通退场，和点空白走同一套动画；把已完成的手势进度并入原始进度。
            backScope.launch {
                val visible = (1f - backDismiss.value).coerceIn(0f, 1f)
                if (visible < 1f) {
                    fractionProgress.snapTo(fractionProgress.value * visible)
                    originProgress.snapTo(originProgress.value * visible)
                    backDismiss.snapTo(0f)
                }
                currentOnDismiss.invoke()
            }
        },
        onBackCancelled = {
            backScope.launch(start = CoroutineStart.UNDISPATCHED) {
                val remain = (1f - backDismiss.value).coerceIn(0f, 1f)
                if (remain < 1f) {
                    // 取消：把已经吃掉的手势乘子并回展开进度（几何上完全等价，不跳），
                    // 再按原来的进场弹簧长回去，不再另开一段固定 150ms 的回弹。
                    fractionProgress.snapTo(fractionProgress.value * remain)
                    originProgress.snapTo(originProgress.value * remain)
                    backDismiss.snapTo(0f)
                    launch { fractionProgress.animateTo(1f, FractionEnterAnimSpec) }
                    launch { originProgress.animateTo(1f, OriginEnterAnimSpec) }
                }
            }
        },
    )
    // 预测性手势进度直接作为收起乘子。
    LaunchedEffect(Unit) {
        snapshotFlow { navBackState.backProgressSmoothed() }.collect { progress ->
            if (progress != null && predictiveBackEnabled) {
                backDismiss.snapTo(progress.coerceIn(0f, 1f))
            }
        }
    }

    LaunchedEffect(show) {
        if (show) {
            internalVisible.value = true
            // 每次进场复位返回乘子，避免沿用上次返回收起的残留值。
            backDismiss.snapTo(0f)
            launch { fractionProgress.animateTo(1f, FractionEnterAnimSpec) }
            launch { originProgress.animateTo(1f, OriginEnterAnimSpec) }
        } else {
            if (!internalVisible.value) return@LaunchedEffect
            launch { fractionProgress.animateTo(0f, FractionExitAnimSpec) }
            // 等锚点动画收尾后再整体退场。
            originProgress.animateTo(0f, OriginExitAnimSpec)
            fractionProgress.snapTo(0f)
            originProgress.snapTo(0f)
            // 先让面板在 fraction=0 的精确几何上完整画完一帧，再摘掉收起态内容。
            // 只等一帧不够：withFrameNanos 在帧首恢复，随后置 invisible 会让该帧重组就摘掉内容。
            withFrameNanos { }
            withFrameNanos { }
            internalVisible.value = false
            currentOnDismissFinished.invoke()
        }
    }

    val currentOnFractionProgress by rememberUpdatedState(onFractionProgress)
    LaunchedEffect(Unit) {
        currentOnFractionProgress?.let { callback ->
            snapshotFlow { fractionProgress.value }.collect { callback(it) }
        }
    }

    if (!show && !internalVisible.value) return

    // 弹层列表：优先挂到当前对话框自己的弹层（窗内下拉必须画在面板之上），
    // 其次是最外层 / 当前 Scaffold 的弹层宿主。
    val states = LocalNexioDialogInnerStates.current
        ?: if (renderInRootScaffold) {
            LocalNexioRootDialogStates.current ?: LocalNexioDialogStates.current
        } else {
            LocalNexioDialogStates.current
        } ?: return

    val entry = remember { NexioDialogEntry() }
    SideEffect {
        entry.content = {
            DropdownPopupOverlay(
                show = show,
                anchorBounds = anchorBoundsOverride ?: { anchorBounds.value },
                maxHeight = maxHeight,
                liquidGlassBackdrop = liquidGlassBackdrop,
                fractionProgress = { fractionProgress.value * (1f - backDismiss.value.coerceIn(0f, 1f)) },
                originProgress = { originProgress.value * (1f - backDismiss.value.coerceIn(0f, 1f)) },
                collapseSize = collapseSize,
                collapseExtra = collapseExtra,
                // 与触发区内容共用 internalVisible：置 false 的重组里收起态内容同帧消失、
                // 触发区内容同帧出现，不会叠印。
                collapseContent = collapseContent.takeIf { internalVisible.value },
                dragSelectState = dragSelectState,
                alignEnd = alignEnd,
                anchorOffsetX = anchorOffsetX,
                anchorOffsetY = anchorOffsetY,
                contentScaleOnEnter = contentScaleOnEnter,
                contentFade = contentFade,
                submenuProgress = submenuProgress,
                submenuState = submenuState,
                submenuMounted = submenuMounted,
                onScrimClick = onScrimClick,
                alignBelow = alignBelow,
                content = content,
            )
        }
    }
    DisposableEffect(states, entry) {
        states.add(entry)
        onDispose { states.remove(entry) }
    }
}

/** 弹层窗口内容：铺满宿主，空白处点击关闭，面板按锚点摆放。 */
@Composable
private fun DropdownPopupOverlay(
    show: Boolean,
    anchorBounds: () -> IntRect,
    maxHeight: Dp?,
    liquidGlassBackdrop: GlassBackdrop?,
    fractionProgress: () -> Float,
    originProgress: () -> Float,
    collapseSize: IntSize?,
    collapseExtra: DpSize,
    collapseContent: (@Composable () -> Unit)?,
    dragSelectState: DropdownPanelDragSelectState?,
    alignEnd: Boolean,
    anchorOffsetX: Dp,
    anchorOffsetY: Dp,
    contentScaleOnEnter: Boolean,
    contentFade: Boolean,
    submenuProgress: () -> Float,
    submenuState: DropdownSubmenuState?,
    submenuMounted: Boolean,
    onScrimClick: () -> Unit,
    alignBelow: Boolean,
    content: @Composable () -> Unit,
) {
    val anchors = remember { DropdownPopupAnchors() }
    val currentOnScrimClick by rememberUpdatedState(onScrimClick)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val windowInfo = LocalWindowInfo.current
    val safeDrawing = WindowInsets.safeDrawing
    val safeTop = safeDrawing.getTop(density)
    val safeBottom = safeDrawing.getBottom(density)
    val chromePx = with(density) { PopupChrome.roundToPx() }
    val offsetXPx = with(density) { anchorOffsetX.roundToPx() }
    val offsetYPx = with(density) { anchorOffsetY.roundToPx() }
    // End 对齐 = LTR 贴锚点右缘，RTL 贴左缘。
    val resolvedAlignEnd = alignEnd == (layoutDirection == LayoutDirection.Ltr)
    val positionProvider = remember(
        chromePx, offsetXPx, offsetYPx, safeTop, safeBottom, resolvedAlignEnd, alignBelow, anchors,
    ) {
        DropdownPopupPositionProvider(
            offsetX = offsetXPx,
            offsetY = offsetYPx,
            chromePx = chromePx,
            safeTop = safeTop,
            safeBottom = safeBottom,
            alignEnd = resolvedAlignEnd,
            alignBelow = alignBelow,
            anchors = anchors,
        )
    }
    var hostPositionInWindow by remember { mutableStateOf(Offset.Zero) }
    val hapticFeedback = LocalHapticFeedback.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { hostPositionInWindow = it.positionInWindow() }
            .pointerInput(Unit) { detectTapGestures { currentOnScrimClick() } }
            .then(
                if (dragSelectState != null) {
                    Modifier.dropdownPanelDragSelect(
                        state = dragSelectState,
                        fraction = { fractionProgress() },
                        hapticFeedback = hapticFeedback,
                    )
                } else {
                    Modifier
                }
            )
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    constraints.copy(minWidth = 0, minHeight = 0),
                )
                val anchor = anchorBounds()
                if (anchor == IntRect.Zero) {
                    layout(constraints.maxWidth, constraints.maxHeight) { }
                } else {
                    val offset = positionProvider.calculatePosition(
                        anchorBounds = anchor,
                        windowSize = windowInfo.containerSize,
                        layoutDirection = layoutDirection,
                        popupContentSize = IntSize(placeable.width, placeable.height),
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(
                            offset.x - hostPositionInWindow.x.roundToInt(),
                            offset.y - hostPositionInWindow.y.roundToInt(),
                        )
                    }
                }
            },
    ) {
        DropdownPopupPanel(
            show = show,
            maxHeight = maxHeight,
            fractionProgress = fractionProgress,
            originProgress = originProgress,
            anchors = anchors,
            liquidGlassBackdrop = liquidGlassBackdrop,
            collapseSize = collapseSize,
            collapseExtra = collapseExtra,
            collapseContent = collapseContent,
            dragSelectState = dragSelectState,
            contentScaleOnEnter = contentScaleOnEnter,
            contentFade = contentFade,
            submenuProgress = submenuProgress,
            submenuState = submenuState,
            submenuMounted = submenuMounted,
            content = content,
        )
    }
}

/** 面板：内容与玻璃在同一测量 pass 内完成，收起时从触发区尺寸真实插值。 */
@Composable
private fun DropdownPopupPanel(
    show: Boolean,
    maxHeight: Dp?,
    fractionProgress: () -> Float,
    originProgress: () -> Float,
    anchors: DropdownPopupAnchors,
    liquidGlassBackdrop: GlassBackdrop?,
    collapseSize: IntSize?,
    collapseExtra: DpSize,
    collapseContent: (@Composable () -> Unit)?,
    dragSelectState: DropdownPanelDragSelectState?,
    contentScaleOnEnter: Boolean,
    contentFade: Boolean,
    submenuProgress: () -> Float,
    submenuState: DropdownSubmenuState?,
    submenuMounted: Boolean,
    content: @Composable () -> Unit,
) {
    val localDensity = LocalDensity.current
    val isDark = NexioTheme.isDark
    val backgroundColor = NexioTheme.colorScheme.surfaceContainer
    val fallbackCollapsePx = with(localDensity) { 28.dp.toPx() }
    val extraWidth = with(localDensity) { collapseExtra.width.toPx() }
    val extraHeight = with(localDensity) { collapseExtra.height.toPx() }
    val collapseWidth = (collapseSize?.width?.takeIf { it > 0 }?.toFloat() ?: fallbackCollapsePx) + extraWidth
    val collapseHeight = (collapseSize?.height?.takeIf { it > 0 }?.toFloat() ?: fallbackCollapsePx) + extraHeight
    val overshootRoomPx = with(localDensity) { PopupOvershootRoom.toPx() }
    val cornerRadiusPx = with(localDensity) { PanelCornerRadius.toPx() }

    val glassEnabled = NexioMaterial.glassEffectsEnabled()
    val glassBlur = NexioMaterial.glassPanelBlurDp()
    val glassStyle = NexioMaterial.chromeGlassStyle(isDark = isDark, tone = BrightLargeTone)
    val surfaceAlpha = if (NexioMaterial.isNone()) {
        1f
    } else {
        NexioMaterial.glassSurfaceAlpha(if (isDark) 0.8f else 0.72f, isDark)
    }.coerceIn(0f, 1f)
    val useGlass = liquidGlassBackdrop != null && glassEnabled && isRenderEffectSupported()

    val glassEffects: GlassEffectScope.() -> Unit = remember(glassBlur, glassEnabled, glassStyle, cornerRadiusPx) {
        {
            if (glassEnabled) {
                blur(glassBlur.dp.toPx())
                runtimeShaderEffect(
                    key = PopupGlassKey,
                    shaderString = SOFT_GLASS_LIVE_SHADER,
                    uniformShaderName = "content",
                ) {
                    applySoftGlass(
                        style = glassStyle,
                        width = size.width,
                        height = size.height,
                        radiusPx = cornerRadiusPx,
                    )
                }
            }
        }
    }

    val style = DropdownPanelStyle(
        cornerRadius = PanelCornerRadius,
        backgroundColor = backgroundColor,
        isDark = isDark,
        overshootRoomPx = overshootRoomPx,
        collapseWidth = collapseWidth,
        collapseHeight = collapseHeight,
        liquidGlassBackdrop = if (useGlass) liquidGlassBackdrop else null,
        glassEffects = glassEffects,
        surfaceAlpha = surfaceAlpha,
        fractionProgress = fractionProgress,
        originProgress = originProgress,
        isEntering = show,
        anchors = anchors,
        contentScaleOnEnter = contentScaleOnEnter,
        contentFade = contentFade,
        submenuProgress = submenuProgress,
    )

    val dragScope = rememberCoroutineScope()
    SideEffect { dragSelectState?.bindAnimationScope(dragScope) }
    // 按压高光由共享状态驱动：指针在一级时绘制，进入二级即交还二级。
    // 层级判断放在绘制期读取，指针移动不会触发这一层的重组。
    val dragHighlight = remember(dragScope, isDark, dragSelectState) {
        InteractiveHighlight(
            animationScope = dragScope,
            isDark = { isDark },
            useGlassLight = { style.liquidGlassBackdrop != null },
            pressProgressOverride = {
                if (dragSelectState != null && dragSelectState.pressLayer == 0) dragSelectState.press else 0f
            },
            positionOverride = {
                val coordinates = dragSelectState?.firstLevelHighlightCoordinates
                if (dragSelectState != null && coordinates != null) dragSelectState.pointerIn(coordinates) else Offset.Zero
            },
        )
    }

    // 二级玻璃采样 = 页面采样 + 一级菜单本身：单独录一层一级内容，二级才能采到一级条目。
    val firstLevelBackdrop = rememberLayerBackdrop()
    val submenuBackdrop: GlassBackdrop? = if (liquidGlassBackdrop != null) {
        rememberCombinedBackdrop(liquidGlassBackdrop, firstLevelBackdrop)
    } else {
        null
    }

    // 唯一手势挂在同时包住一级面板与二级面板的祖先节点上：按住过程中层怎么切换都不会断。
    val panelInteractive = dragSelectState != null
    // 二级接管时一级形变平滑退出，交还时平滑恢复；位移基准在换层时已重置，不会跳一下。
    val firstLevelGate = animateFloatAsState(
        targetValue = if (dragSelectState?.submenuActive == true) 0f else 1f,
        animationSpec = tween(140),
        label = "firstLevelActiveGate",
    )
    SubcomposeLayout(
        modifier = Modifier
            .padding(PopupShadowPadding)
            .then(
                if (panelInteractive) {
                    Modifier.dropdownPanelDragTransform(
                        fraction = { fractionProgress() },
                        pressProgress = { dragSelectState.press * firstLevelGate.value },
                        dragOffset = {
                            dragSelectState.firstLevelOffset * firstLevelGate.value
                        },
                    )
                } else {
                    Modifier
                }
            ),
    ) { constraints ->
        val roomPx = overshootRoomPx.roundToInt()
        // 面板随展开键提前挂载：p=0 时内容尚不可见，一级行也还没隐藏，换手不会差帧。
        val submenuSlotMounted = submenuMounted || submenuState?.expandedKey != null
        val maxContentWidth = if (constraints.maxWidth == Constraints.Infinity) {
            Constraints.Infinity
        } else {
            (constraints.maxWidth - 2 * roomPx).coerceAtLeast(0)
        }
        val heightCap = maxHeight?.roundToPx() ?: Constraints.Infinity
        val maxContentHeight = min(
            if (constraints.maxHeight == Constraints.Infinity) {
                Constraints.Infinity
            } else {
                (constraints.maxHeight - 2 * roomPx).coerceAtLeast(0)
            },
            heightCap,
        )

        // 一级内容层：只提供锚点与坐标，手势在祖先节点上。
        val contentPlaceable = subcompose(PopupSlot.Content) {
            Box(
                modifier = Modifier
                    // panelTopInRoot 与行 boundsInRoot 在同一层取，差值才是行在面板内的位置。
                    .onGloballyPositioned { coordinates ->
                        val bounds = coordinates.boundsInRoot()
                        dragSelectState?.panelTopInRoot = bounds.top
                        dragSelectState?.panelLeftInRoot = bounds.left
                        dragSelectState?.panelCoordinates = coordinates
                        dragSelectState?.contentBoundsInRoot = bounds
                    }
                    .then(
                        // 一级菜单在二级展开期间会跟着 submenuProgress 压暗，逐帧在变，保持逐帧重录
                        if (submenuSlotMounted) {
                            Modifier.layerBackdrop(firstLevelBackdrop, alwaysRecord = true)
                        } else Modifier,
                    )
            ) {
                if (dragSelectState != null) {
                    CompositionLocalProvider(
                        LocalDropdownPanelDragSelect provides dragSelectState,
                        LocalDropdownSubmenu provides submenuState,
                        LocalDropdownSubmenuProgress provides submenuProgress,
                    ) {
                        DropdownPopupMenuLayer(style = style, content = content)
                    }
                } else {
                    CompositionLocalProvider(
                        LocalDropdownSubmenu provides submenuState,
                        LocalDropdownSubmenuProgress provides submenuProgress,
                    ) {
                        DropdownPopupMenuLayer(style = style, content = content)
                    }
                }
            }
        }.first().measure(
            constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = maxContentWidth,
                maxHeight = maxContentHeight,
            )
        )

        val naturalWidth = contentPlaceable.width.toFloat().coerceAtLeast(1f)
        val naturalHeight = contentPlaceable.height.toFloat().coerceAtLeast(1f)
        val canvasWidth = naturalWidth + 2 * overshootRoomPx
        val canvasHeight = naturalHeight + 2 * overshootRoomPx
        val rect = style.rectOf(naturalWidth, naturalHeight)

        val glassPlaceable = subcompose(PopupSlot.Glass) {
            DropdownGlassCanvas(
                style = style,
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                rect = rect,
                collapseContent = collapseContent,
                highlight = dragHighlight,
                highlightState = dragSelectState,
            )
        }.first().measure(
            Constraints.fixed(canvasWidth.roundToInt(), canvasHeight.roundToInt()),
        )

        // 拦截层：盖住一级，点空白处先收二级。收起动画开始即撤掉，避免挡住一级。
        val scrimPlaceable = if (submenuState?.expandedKey != null) {
            subcompose(PopupSlot.Scrim) {
                Box(
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { submenuState.collapse() },
                )
            }.first().measure(
                Constraints.fixed(canvasWidth.roundToInt(), canvasHeight.roundToInt()),
            )
        } else {
            null
        }
        val submenuInsetPx = with(localDensity) { SubmenuContentVerticalPadding.toPx() }

        val showAbove = anchors.showAbove
        val downBaseExactPx = (submenuState?.anchorTopPx ?: 0f) - submenuInsetPx
        val upBaseExactPx = roomPx + (submenuState?.anchorTopPx ?: 0f) +
            (submenuState?.anchorHeightPx ?: 0f) + submenuInsetPx
        val submenuBaseExactPx = if (showAbove) upBaseExactPx else downBaseExactPx
        val submenuBaseIntPx = submenuBaseExactPx.roundToInt()
        val submenuOffsetRemainderPx = submenuBaseExactPx - submenuBaseIntPx
        val submenuPlaceable = if (submenuSlotMounted && submenuState != null) {
            // 整块菜单退场/预测返回时，二级快速淡出，避免它跟着一级慢慢缩。
            // fraction 从 1 降到 0.75 的过程内淡完，即退场前 25% 就消失。
            val submenuQuickFade: () -> Float = {
                ((fractionProgress() - 0.75f) / 0.25f).coerceIn(0f, 1f)
            }
            subcompose(PopupSlot.Submenu) {
                DropdownSubmenuPanel(
                    progress = submenuProgress,
                    // 高度走原始 progress；仅材质/阴影早出晚消。
                    materialAlpha = {
                        dropdownSubmenuMaterialAlpha(
                            submenuProgress(),
                            submenuState.expandedKey != null,
                        ) * submenuQuickFade()
                    },
                    // 内容与一级行隐藏共用 p>0 判据：p=0 时面板尚未显示、一级行仍可见，
                    // 一过 0 两者在同一帧互换，既不会先空一帧、也不会重叠出重影。
                    contentAlpha = { if (submenuProgress() > 0.001f) submenuQuickFade() else 0f },
                    dragState = dragSelectState,
                    // 收起时阴影比材质更早消失；展开时与材质一致。
                    shadowAlpha = {
                        val p = submenuProgress()
                        val expanding = submenuState.expandedKey != null
                        val base = dropdownSubmenuMaterialAlpha(p, expanding) * submenuQuickFade()
                        if (expanding) base
                        else base * ((p - 0.2f) / 0.8f).coerceIn(0f, 1f)
                    },
                    menuFraction = fractionProgress,
                    anchorTopPx = submenuState.anchorTopPx,
                    anchorOffsetRemainderPx = submenuOffsetRemainderPx,
                    collapsedHeightPx = submenuState.anchorHeightPx,
                    // 二级与一级同宽，箭头与勾选才会落在同一条竖线上。
                    panelWidth = with(localDensity) { contentPlaceable.width.toDp() },
                    onHeight = { height ->
                        if (submenuState.panelHeightPx != height) submenuState.panelHeightPx = height
                    },
                    // 收起动画一开始就关掉本层命中，指针不必移动，命中立即回落到一级。
                    entriesEnabled = submenuState.expandedKey != null,
                    // 跟随一级的翻转方向：上翻时贴行底向上生长。
                    expandUpward = showAbove,
                    // 列表版二级随展开进度让开 8dp，上翻由面板内部取负。
                    slideDown = true,
                    backdrop = submenuBackdrop,
                    fill = ThemeFill,
                    tone = BrightLargeTone,
                    header = submenuState.header,
                    content = submenuState.content,
                )
            }.first().measure(Constraints())
        } else {
            null
        }

        layout(canvasWidth.roundToInt(), canvasHeight.roundToInt()) {
            glassPlaceable.place(0, 0)
            contentPlaceable.place(roomPx, roomPx)
            scrimPlaceable?.place(0, 0)
            if (submenuState != null && submenuPlaceable != null) {
                val y = if (showAbove) {
                    submenuBaseIntPx - submenuPlaceable.height
                } else {
                    roomPx + submenuBaseIntPx
                }
                submenuPlaceable.place(roomPx, y)
            }
        }
    }
}

private enum class PopupSlot { Content, Glass, Scrim, Submenu }

/** 面板绘制参数。 */
private class DropdownPanelStyle(
    val cornerRadius: Dp,
    val backgroundColor: Color,
    val isDark: Boolean,
    val overshootRoomPx: Float,
    val collapseWidth: Float,
    val collapseHeight: Float,
    val liquidGlassBackdrop: GlassBackdrop?,
    val glassEffects: GlassEffectScope.() -> Unit,
    val surfaceAlpha: Float,
    val fractionProgress: () -> Float,
    val originProgress: () -> Float,
    val isEntering: Boolean,
    val contentScaleOnEnter: Boolean,
    val contentFade: Boolean,
    val submenuProgress: () -> Float,
    private val anchors: DropdownPopupAnchors,
) {
    private val anchorRight: () -> Boolean = { anchors.rightAligned }
    private val anchorBottom: () -> Boolean = { anchors.showAbove }

    fun containerAlpha(fraction: Float): Float =
        (fraction * if (isEntering) ContainerAlphaEnter else ContainerAlphaExit).coerceIn(0f, 1f)

    fun contentAlpha(fraction: Float): Float {
        val from = if (isEntering) ContentEnterFrom else ContentExitFrom
        val to = if (isEntering) ContentEnterTo else ContentExitTo
        return ((fraction - from) / (to - from)).coerceIn(0f, 1f)
    }

    /** 驼峰模糊：两端清晰、中间最糊。 */
    fun contentBlur(fraction: Float): Dp =
        6.dp * (1f - abs(2f * fraction - 1f)).coerceIn(0f, 1f)

    /** 面板矩形 [left, top, width, height]（px），原点在玻璃画布左上角。 */
    fun rectOf(naturalWidth: Float, naturalHeight: Float): (Float, Float) -> FloatArray = { canvasWidth, canvasHeight ->
        val fraction = fractionProgress()
        val baseWidth = collapseWidth + (naturalWidth - collapseWidth) * fraction
        val baseHeight = collapseHeight + (naturalHeight - collapseHeight) * fraction
        val progress = originProgress()
        val entryScale = if (naturalWidth > 0f) baseWidth / naturalWidth else 1f
        val migration = 0.5f * progress * (1f - entryScale)
        val migrationX = (if (anchorRight()) -1f else 1f) * naturalWidth * migration
        val migrationY = (if (anchorBottom()) -1f else 1f) * naturalHeight * migration

        var rawWidth = baseWidth
        var rawHeight = baseHeight
        var rawLeft = (if (anchorRight()) naturalWidth - rawWidth else 0f) + migrationX
        var rawTop = (if (anchorBottom()) naturalHeight - rawHeight else 0f) + migrationY

        // 二级展开时一级退后：在面板矩形层缩到 0.96，只作用一级玻璃/内容，
        val subShrink = 1f - 0.04f * submenuProgress().coerceIn(0f, 1f)
        if (subShrink < 0.999f) {
            val nextWidth = rawWidth * subShrink
            if (anchorRight()) rawLeft += rawWidth - nextWidth
            rawWidth = nextWidth
            val nextHeight = rawHeight * subShrink
            if (anchorBottom()) rawTop += rawHeight - nextHeight
            rawHeight = nextHeight
        }

        val maxWidth = maxOf(canvasWidth, naturalWidth + 2 * overshootRoomPx)
        val maxHeight = maxOf(canvasHeight, naturalHeight + 2 * overshootRoomPx)
        val width = rawWidth.coerceIn(0f, maxWidth)
        val height = rawHeight.coerceIn(0f, maxHeight)
        val left = (rawLeft + overshootRoomPx).coerceIn(0f, (maxWidth - width).coerceAtLeast(0f))
        val top = (rawTop + overshootRoomPx).coerceIn(0f, (maxHeight - height).coerceAtLeast(0f))
        floatArrayOf(left, top, width, height)
    }
}

/** 面板矩形 Shape，每帧换实例以强制轮廓重算。 */
private class AnimatedPanelRectShape(
    private val rectKey: List<Int>,
    private val cornerRadius: Dp,
    private val rectProvider: (Float, Float) -> FloatArray,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val rect = rectProvider(size.width, size.height)
        val base = ContinuousRoundedRectangle(cornerRadius)
            .createOutline(Size(rect[2], rect[3]), layoutDirection, density)
        val offset = Offset(rect[0], rect[1])
        return when (base) {
            is Outline.Rounded -> Outline.Rounded(base.roundRect.translate(offset))
            is Outline.Generic -> Outline.Generic(
                Path().apply {
                    addPath(base.path)
                    translate(offset)
                }
            )
            else -> base
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AnimatedPanelRectShape) return false
        return rectKey == other.rectKey
    }

    override fun hashCode(): Int = rectKey.hashCode()
}

/** 内容层：按宽度等比缩放并移到面板矩形中心。 */
@Composable
private fun DropdownPopupMenuLayer(
    style: DropdownPanelStyle,
    content: @Composable () -> Unit,
) {
    val dragSelect = LocalDropdownPanelDragSelect.current
    // 帧号只在本节点读：父面板不再逐帧重组，菜单项内容不跟着重建。
    val frame = remember { derivedStateOf { (style.fractionProgress() * 400f).roundToInt() } }.value
    val clipShape = AnimatedPanelRectShape(
        rectKey = listOf(frame),
        cornerRadius = style.cornerRadius,
        rectProvider = { width, height ->
            val rect = style.rectOf(width, height)(
                width + 2 * style.overshootRoomPx,
                height + 2 * style.overshootRoomPx,
            )
            floatArrayOf(
                rect[0] - style.overshootRoomPx,
                rect[1] - style.overshootRoomPx,
                rect[2],
                rect[3],
            )
        },
    )

    Box(
        modifier = Modifier
            .clip(clipShape)
            .graphicsLayer {
                val fraction = style.fractionProgress()
                // 本节点实测尺寸即内容自然尺寸。
                val rect = style.rectOf(size.width, size.height)(
                    size.width + 2 * style.overshootRoomPx,
                    size.height + 2 * style.overshootRoomPx,
                )
                alpha = if (style.contentFade) style.contentAlpha(fraction) else 1f
                if (style.contentScaleOnEnter) {
                    // 浮点除法可能得到 0.99999，会导致亚像素偏移、与二级对不齐。
                    val rawScale = if (size.width > 0f) rect[2] / size.width else 1f
                    val contentScale = if (abs(rawScale - 1f) < 0.002f) 1f else rawScale
                    scaleX = contentScale
                    scaleY = contentScale
                    if (style.submenuProgress().coerceIn(0f, 1f) > 0.001f) {
                        // 二级展开时一级退到 0.96，锚点固定右上角：
                        // 列表上翻只是面板整体翻到锚点上方，内部内容仍从上到下排，
                        // 所以缩放锚点不随翻转镜像；用中心锚点会让首行每帧上漂约 1dp。
                        transformOrigin = TransformOrigin(1f, 0f)
                        translationX = rect[0] - style.overshootRoomPx - size.width * (1f - contentScale)
                        translationY = rect[1] - style.overshootRoomPx
                    } else {
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        translationX = rect[0] + rect[2] / 2f - (style.overshootRoomPx + size.width / 2f)
                        translationY = rect[1] + rect[3] / 2f - (style.overshootRoomPx + size.height / 2f)
                    }
                } else {
                    // 不缩放：内容左上角对齐面板矩形，高度由裁剪逐步露出。
                    scaleX = 1f
                    scaleY = 1f
                    translationX = rect[0] - style.overshootRoomPx
                    translationY = rect[1] - style.overshootRoomPx
                }
            }
            .blur(if (style.contentFade) style.contentBlur(style.fractionProgress()) else 0.dp)
            .then(
                if (dragSelect?.maskMode == DropdownMaskMode.Sliding) {
                    Modifier.dropdownPanelSlidingMask(dragSelect, layerFilter = 0)
                } else {
                    Modifier
                }
            ),
    ) {
        content()
        // 二级展开时一级压面板色。
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val p = style.submenuProgress()
                    if (p > 0.001f) drawRect(style.backgroundColor.copy(alpha = 0.32f * p))
                },
        )
    }
}

/** 玻璃画布：外投射阴影 + 材质 + 按压高光 + 收起态内容。 */
@Composable
private fun DropdownGlassCanvas(
    style: DropdownPanelStyle,
    canvasWidth: Float,
    canvasHeight: Float,
    rect: (Float, Float) -> FloatArray,
    collapseContent: (@Composable () -> Unit)?,
    highlight: InteractiveHighlight,
    highlightState: DropdownPanelDragSelectState? = null,
) {
    val frame = remember { derivedStateOf { (style.fractionProgress() * 400f).roundToInt() } }.value
    val panelShape: Shape = AnimatedPanelRectShape(
        rectKey = listOf(frame, canvasWidth.roundToInt(), canvasHeight.roundToInt()),
        cornerRadius = style.cornerRadius,
        rectProvider = rect,
    )

    ProvideGlassPressLight(highlight) {
    Box(
        modifier = Modifier.dropdownPanelShadow(
            rect = rect,
            cornerRadius = style.cornerRadius,
            isDark = style.isDark,
            spread = { style.containerAlpha(style.fractionProgress()) },
        ),
    ) {
        DropdownMaterialLayer(
            style = style,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            rect = rect,
        )

        // 按压高光夹在材质层与内容层之间；指针进入二级时由二级承载。
        Box(
            modifier = Modifier
                .matchParentSize()
                .onGloballyPositioned { highlightState?.firstLevelHighlightCoordinates = it }
                .clip(panelShape)
                .then(highlight.modifier),
        )

        if (collapseContent != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        val enterK = if (style.isEntering) CollapseIconKEnter else CollapseIconKExit
                        val progress = (style.fractionProgress() * enterK).coerceIn(0f, 1f)
                        alpha = 1f - progress
                        val panelRect = rect(canvasWidth, canvasHeight)
                        translationX = panelRect[0] + panelRect[2] / 2f - size.width / 2f
                        translationY = panelRect[1] + panelRect[3] / 2f - size.height / 2f
                    },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    collapseContent()
                }
            }
        }
    }
    }
}

/** 材质层：节点本身就是面板矩形，自带淡入淡出。 */
@Composable
private fun DropdownMaterialLayer(
    style: DropdownPanelStyle,
    canvasWidth: Float,
    canvasHeight: Float,
    rect: (Float, Float) -> FloatArray,
) {
    val panelShape: Shape = ContinuousRoundedRectangle(style.cornerRadius)
    val backdrop = style.liquidGlassBackdrop
    // 外层只负责把材质节点摆到面板矩形；绘制修饰符必须挂在「面板大小」的内层上，
    // 否则 clip / drawBackdrop 会以整块画布为坐标系，玻璃与采样整体偏移。
    Box(
        modifier = Modifier.layout { measurable, _ ->
            val panelRect = rect(canvasWidth, canvasHeight)
            val width = panelRect[2].roundToInt().coerceAtLeast(0)
            val height = panelRect[3].roundToInt().coerceAtLeast(0)
            val placeable = measurable.measure(Constraints.fixed(width, height))
            layout(canvasWidth.roundToInt(), canvasHeight.roundToInt()) {
                placeable.place(panelRect[0].roundToInt(), panelRect[1].roundToInt())
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = style.containerAlpha(style.fractionProgress()) }
                .clip(panelShape)
                .then(
                    if (backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shadow = null,
                            shape = { panelShape },
                            effects = style.glassEffects,
                            onDrawSurface = null,
                        )
                    } else {
                        Modifier.drawBehind {
                            drawRect(style.backgroundColor.copy(alpha = style.surfaceAlpha))
                        }
                    }
                ),
        )
    }
}

/** 面板外投射阴影：环形路径 + 模糊，强度随展开进度衰减。 */
private fun Modifier.dropdownPanelShadow(
    rect: (Float, Float) -> FloatArray,
    cornerRadius: Dp,
    isDark: Boolean,
    spread: () -> Float,
): Modifier = drawBehind {
    val strength = spread()
    if (strength <= 0.01f) return@drawBehind

    val panelRect = rect(size.width, size.height)
    val extend = ShadowExtend * density * strength
    val blurRadius = ShadowBlur * density * strength
    val radius = cornerRadius.toPx()
    val argb = if (isDark) ShadowArgbDark else ShadowArgbLight
    val shadowAlpha = (((argb ushr 24) * ShadowAlphaGain).coerceAtMost(255f)) / 255f

    val path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(
                    panelRect[0] - extend,
                    panelRect[1] - extend,
                    panelRect[0] + panelRect[2] + extend,
                    panelRect[1] + panelRect[3] + extend,
                ),
                cornerRadius = CornerRadius(radius + extend, radius + extend),
            ),
            Path.Direction.Clockwise,
        )
        addRoundRect(
            RoundRect(
                rect = Rect(
                    panelRect[0],
                    panelRect[1],
                    panelRect[0] + panelRect[2],
                    panelRect[1] + panelRect[3],
                ),
                cornerRadius = CornerRadius(radius, radius),
            ),
            Path.Direction.CounterClockwise,
        )
    }
    drawBlurredPathShadow(
        path = path,
        color = Color.Black.copy(alpha = shadowAlpha),
        blurRadius = blurRadius.coerceAtLeast(0.1f),
    )
}
