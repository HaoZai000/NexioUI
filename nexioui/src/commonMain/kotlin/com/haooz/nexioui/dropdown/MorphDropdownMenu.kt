package com.haooz.nexioui.dropdown

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.fastFirstOrNull
import com.haooz.nexioui.interaction.InteractiveHighlight
import com.haooz.nexioui.interaction.ProvideGlassPressLight
import com.haooz.nexioui.material.NexioGlassStyle
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.navigationback.LocalNexioPredictiveBackEnabled
import com.haooz.nexioui.navigationback.rememberNavigationBack
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.GlassEnvironment
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCombinedBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.backdrop.effects.runtimeShaderEffect
import com.haooz.softglass.backdrop.shadow.glassShadow
import com.haooz.softglass.glass.BrightLargeTone
import com.haooz.softglass.glass.BrightTone
import com.haooz.softglass.glass.GlassFill
import com.haooz.softglass.glass.GlassTone
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.SoftGlassStyle
import com.haooz.softglass.glass.ThemeFill
import com.haooz.softglass.glass.applySoftGlass
import com.haooz.softglass.melt.glassTransform
import com.haooz.softglass.melt.rememberGlassMeltBinding
import com.haooz.softglass.shape.ContinuousCapsule
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.semantics.onClick as onSemanticsClick

/** 进场：尺寸 spring 0.77/220，锚点迁移 spring 0.77/420（取消回位复用同一条曲线）。 */
private val MenuEnterFractionSpec =
    spring(dampingRatio = 0.77f, stiffness = 220f, visibilityThreshold = 0.0001f)
private val MenuEnterOriginSpec =
    spring(dampingRatio = 0.77f, stiffness = 420f, visibilityThreshold = 0.0001f)

/** 外层为阴影预留的内缩；外部按占位槽真实位置摆放时需减掉。跨模块须 public。 */
val MorphDropdownShadowPadding = 24.dp

@Stable
class DropdownSubmenuState {
    /** 当前展开项的唯一键；null 表示未展开。 */
    var expandedKey: Any? by mutableStateOf(null)
        private set

    /** 展开项在一级面板内的顶部偏移（px）。 */
    var anchorTopPx: Float by mutableFloatStateOf(0f)
        private set

    /** 被展开行的高度（px）。 */
    var anchorHeightPx: Float by mutableFloatStateOf(0f)
        private set

    /**
     * 二级面板当前高度（px）。0 表示面板不在场上。
     */
    var panelHeightPx: Float by mutableFloatStateOf(0f)
        internal set

    /** 最近一次展开的来源行键  */
    var sourceKey: Any? by mutableStateOf(null)
        private set

    /**
     * 二级面板是否在场。与 [panelHeightPx] 不同，此标志在面板移除的同一帧置 false，
     * 一级行据此同帧恢复，不会因面板最后一帧测量写回高度而多藏一帧。
     */
    var isMounted: Boolean by mutableStateOf(false)
        internal set

    /** 本次展开是否由滑选悬停触发；只有此时二级共享一级的滑选状态。 */
    var openedByHover: Boolean by mutableStateOf(false)
        internal set

    /** 表头已被悬停激活：此时在表头松手会收起二级。 */
    var headerArmed: Boolean by mutableStateOf(false)
        internal set

    /** 本次拖拽中是否滑到过二级子项；滑回表头后才允许 0.5s 自动收起。 */
    var visitedChildren: Boolean by mutableStateOf(false)
        internal set

    /** 二级材质不透明度，由菜单逐帧写入。 */
    internal var materialAlpha: () -> Float = { 1f }

    /** 展开项自身（二级首行）。 */
    internal var header: (@Composable () -> Unit)? by mutableStateOf(null)

    /** 展开项的子级内容。 */
    internal var content: (@Composable () -> Unit)? by mutableStateOf(null)
    internal fun expand(
        key: Any,
        anchorTopPx: Float,
        anchorHeightPx: Float,
        header: @Composable () -> Unit,
        content: @Composable () -> Unit,
        byHover: Boolean = false,
    ) {
        this.anchorTopPx = anchorTopPx
        this.anchorHeightPx = anchorHeightPx
        this.header = header
        this.content = content
        this.sourceKey = key
        this.openedByHover = byHover
        headerArmed = false
        visitedChildren = false
        expandedKey = key
    }
    internal fun collapse() {
        openedByHover = false
        headerArmed = false
        visitedChildren = false
        expandedKey = null
    }

    /**
     * 复位展开状态。只清 expandedKey —— 内容与锚点必须保留：
     * 整块菜单收起时二级还要用现有内容演完「缩回一行」的动画。
     */
    internal fun reset() {
        openedByHover = false
        headerArmed = false
        visitedChildren = false
        expandedKey = null
    }
}

/** 向菜单项下发二级菜单状态；null 表示不支持二级。 */
internal val LocalDropdownSubmenu =
    compositionLocalOf<DropdownSubmenuState?> { null }

/** 形变面板的柔光 shader 缓存键（与顶栏按钮分开，尺寸不同）。 */
private const val LIVE_DROPDOWN_GLASS_KEY = "NexioSoftGlassLiveDropdown"

/** 展开进度超过此值切到大控件材质：收起态是 42dp 圆按钮，半程后已长成面板。 */
private const val EXPANDED_TONE_THRESHOLD = 0.5f

/** 收起态圆按钮直径，也是容器变换的起点尺寸。 */
private val ButtonDiameter = 42.dp

/** 退场锚点迁移曲线：普通退场与预测性手势共用，保证两条路径的位移进程一致。 */
private val MorphExitEasing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)

/** 面板宽度与圆角。 */
private val PanelWidth = 200.dp
private val PanelCornerRadius = 25.dp

/**
 * 右上角「更多」按钮与下拉菜单是同一个控件（容器变换）：fraction=0 时为 42dp 玻璃圆，
 * fraction=1 时长成 [PanelWidth] × 面板高的圆角矩形。展开后支持跟手滑选，无长按门槛。
 */
@Composable
fun MorphDropdownMenu(
    show: Boolean,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
    fraction: Animatable<Float, *> = remember { Animatable(0f) },
    onDismiss: (() -> Unit)? = null,
    onBackProgress: ((Float) -> Unit)? = null,
    onBackCancelled: (() -> Unit)? = null,
    triggerIcon: ImageVector? = null,
    triggerIconSize: Dp = 23.dp,
    triggerContentDescription: String? = null,
    onExpand: (() -> Unit)? = null,
    offsetPx: () -> Offset = { Offset.Zero },
    materialAlpha: Float = 1f,
    /**
     * 材质填充策略，默认 [ThemeFill]（浅色白 0.55 / 深色黑 0.45），与顶栏玻璃按钮一致：
     * 收起态那颗 42dp 圆就是按钮，形变过程中材质不能突变。
     */
    fill: GlassFill = ThemeFill,
    /** 展开态面板材质基调，默认 [BrightLargeTone]；收起态圆按钮固定用 [BrightTone]。 */
    tone: GlassTone = BrightLargeTone,
    /** 玻璃基准样式，应用可替换。 */
    baseStyle: SoftGlassStyle = NexioGlassStyle,
    /** 展开方向：true 时底边固定、向上展开，供屏幕底部的触发器使用。 */
    expandUpward: Boolean = false,
    /** 收起态圆钮图标着色；null 使用默认黑白主题色，沉浸式顶栏可传入随背景变化的颜色。 */
    triggerTint: Color? = null,
    /** 收起态圆钮底色，绘制在图标下方；用于主图上的半透明黑底等自定义触发器。 */
    triggerBackground: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit
) {
    val isLightTheme = !NexioTheme.isDark
    val containerColor = if (NexioTheme.isDynamicColor) NexioTheme.colorScheme.surfaceContainer
        .copy(alpha = NexioMaterial.glassSurfaceAlpha(if (isLightTheme) 0.76f else 0.84f, isLightTheme))
    else if (isLightTheme) Color(0xFFFAFAFA).copy(NexioMaterial.glassSurfaceAlpha(0.76f, isLight = true))
        else Color(0xFF242424).copy(NexioMaterial.glassSurfaceAlpha(0.84f, isLight = false))
    // 展开态面板材质。
    val panelGlassStyle = NexioMaterial.chromeGlassStyle(
        base = baseStyle,
        isDark = !isLightTheme,
        fill = fill,
        tone = tone,
    )
    val collapsedGlassStyle = NexioMaterial.chromeGlassStyle(
        base = baseStyle,
        isDark = !isLightTheme,
        fill = fill,
        tone = BrightTone,
    )
    val useSoftGlass = NexioMaterial.glassEffectsEnabled()
    val panelCornerRadiusPx = with(LocalDensity.current) { PanelCornerRadius.toPx() }
    val panelShape: Shape = remember { ContinuousRoundedRectangle(PanelCornerRadius) }
    val panelShapeBlock: () -> Shape = remember(panelShape) { { panelShape } }
    val triggerIconTint = triggerTint ?: if (isLightTheme) Color.Black.copy(0.85f) else Color.White.copy(0.85f)
    val hapticFeedback = LocalHapticFeedback.current
    val originProgress = remember { Animatable(0f) }
    val settleBounce = remember { Animatable(1f) }
    var hasOpened by remember { mutableStateOf(false) }
    // 退场动画（含位移回弹）完整播完前保持不融球，回到收起态再恢复。
    var exiting by remember { mutableStateOf(false) }
    val dragSelectState = remember {
        DropdownPanelDragSelectState(maskMode = DropdownMaskMode.Sliding)
    }
    val submenuState = remember { DropdownSubmenuState() }
    val menuScroll = rememberScrollState()
    LaunchedEffect(menuScroll) {
        snapshotFlow { menuScroll.maxValue == 0 }.collect { dragSelectState.fitsOnScreen = it }
    }
    LaunchedEffect(dragSelectState.isDragging) {
        if (!dragSelectState.isDragging && submenuState.openedByHover) {
            submenuState.openedByHover = false
        }
    }
    // 静止悬停 0.5s：一级父项触发展开，二级表头触发收起。
    LaunchedEffect(dragSelectState) {
        snapshotFlow {
            Triple(dragSelectState.selected, dragSelectState.isDragging, dragSelectState.moveVersion)
        }.collectLatest { [selected, dragging, _] ->
            // 滑到二级子项后，表头才允许松手收起/悬停自动收起。
            if (selected != null && selected.layer > 0 && selected.hoverAction == null) {
                submenuState.headerArmed = true
                submenuState.visitedChildren = true
            }
            val hover = selected?.hoverAction
            if (!dragging || hover == null) return@collectLatest
            delay(500.milliseconds)
            if (dragSelectState.selected !== selected || !dragSelectState.isDragging ||
                dragSelectState.hoverSuppressed
            ) {
                return@collectLatest
            }
            // 表头收起后抑制原地再次展开；一级父项展开不抑制，仍在原地也允许再次停留。
            if (selected.layer > 0) dragSelectState.suppressHover()
            hover.invoke()
            // 等条目完成注册/注销（含层级启停）后再重新命中，避免落到已失效的 entry。
            withFrameNanos { }
            withFrameNanos { }
            dragSelectState.retarget()
        }
    }
    val submenuProgress = remember { Animatable(0f) }
    var submenuMounted by remember { mutableStateOf(false) }
    SideEffect { submenuState.materialAlpha = { submenuProgress.value } }
    val submenuOpen = submenuState.expandedKey != null
    // 整块菜单被直接关掉：二级用更紧的 spring 快速收回。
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
            // 手势在祖先节点上，二级可以直接卸载：收起结束同一帧换回一级被点行，
            // 既不残留面板，也不会出现空白帧。
            submenuMounted = false
            submenuState.isMounted = false
            submenuState.panelHeightPx = 0f
        }
    }

    // 预测性返回始终注册，避免动画未播完时抓不到手势。
    val navBackState = rememberNavigationBack()
    val backProgress = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    SideEffect { dragSelectState.bindAnimationScope(coroutineScope) }
    // 二级接管时一级形变平滑退出，交还时平滑恢复；位移基准在换层时已重置，不会跳一下。
    val firstLevelGate = animateFloatAsState(
        targetValue = if (dragSelectState.submenuActive) 0f else 1f,
        animationSpec = tween(140),
        label = "morphFirstLevelGate",
    )
    val collapsedPress = remember { Animatable(0f) }
    val collapsedDrag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val expandedNow = rememberUpdatedState(show)
    val collapsedTriggerGesture: Modifier = Modifier.collapsedTrigger(
        enabled = !expandedNow.value,
        scope = coroutineScope,
        onPress = {
            coroutineScope.launch { collapsedPress.animateTo(1f, tween(90)) }
            coroutineScope.launch { collapsedDrag.snapTo(Offset.Zero) }
        },
        onCancelPress = {
            coroutineScope.launch { collapsedPress.animateTo(0f, tween(240)) }
        },
        onUp = {
            coroutineScope.launch { collapsedPress.animateTo(0f, tween(240)) }
            coroutineScope.launch {
                collapsedDrag.animateTo(Offset.Zero, spring(dampingRatio = 0.6f, stiffness = 500f))
            }
        },
        onDrag = { delta -> coroutineScope.launch { collapsedDrag.snapTo(delta) } },
        onClick = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            onExpand?.invoke()
        },
    )
    // 展开过程中收起态那颗按钮已淡出，进度归零，避免形变叠加。
    LaunchedEffect(show) {
        if (show) {
            collapsedPress.snapTo(0f)
            collapsedDrag.snapTo(Offset.Zero)
        }
    }
    // 收起态没有指针位置（手势没接管），高光固定落在圆按钮中心。
    val collapsedCenter = remember { floatArrayOf(0f, 0f) }
    // 按压进度：收起态看自身 clickable，展开态看跟手手势，两者不重叠。
    val pressProgress: () -> Float = {
        val collapsed = if (dragSelectState.pressLayer == 0) collapsedPress.value else 0f
        maxOf(dragSelectState.press, collapsed)
    }
    // 按压高光：进度与位置都来自共享状态，指针在一级时绘制，进入二级即交还。
    val interactiveHighlight = remember(coroutineScope, dragSelectState) {
        InteractiveHighlight(
            animationScope = coroutineScope,
            isDark = { GlassEnvironment.isDark },
            useGlassLight = { NexioMaterial.glassEffectsEnabled() },
            pressProgressOverride = {
                if (dragSelectState.pressLayer == 0) pressProgress() else 0f
            },
            positionOverride = {
                val coordinates = dragSelectState.firstLevelHighlightCoordinates
                if (coordinates != null && fraction.value > 0.001f) {
                    dragSelectState.pointerIn(coordinates)
                } else {
                    Offset(
                        collapsedCenter[0] + collapsedDrag.value.x,
                        collapsedCenter[1] + collapsedDrag.value.y,
                    )
                }
            },
        )
    }
    // 拉伸交给 drawBackdrop 的 layerBlock，源库采样时自动逆缩放；二级接管时不拉伸一级。
    val glassLayerBlock: GraphicsLayerScope.() -> Unit =
        remember(dragSelectState, fraction) {
        {
            val drag = computeDragTransform(
                width = size.width,
                height = size.height,
                fraction = fraction.value,
                pressProgress = pressProgress() * firstLevelGate.value,
                offset = dragSelectState.firstLevelOffset * firstLevelGate.value + collapsedDrag.value,
            )
            scaleX = drag.scaleX
            scaleY = drag.scaleY
        }
    }
    navBackState.handler(
        enabled = show && onDismiss != null,
        onBackCancelled = {
            onBackCancelled?.invoke()
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                if (backProgress.value > 0f) {
                    // 取消：手势已经把面板压回锚点，直接按进场那两条弹簧长回去，不再另开固定 150ms。
                    backProgress.snapTo(0f)
                    launch { fraction.animateTo(1f, MenuEnterFractionSpec) }
                    launch { originProgress.animateTo(1f, MenuEnterOriginSpec) }
                }
            }
        },
        onBackCompleted = {
            onDismiss?.invoke()
        },
    )
    val predictiveBackEnabled by rememberUpdatedState(LocalNexioPredictiveBackEnabled.current)
    // 逐帧收手势进度：菜单缩回锚点。
    LaunchedEffect(Unit) {
        snapshotFlow { navBackState.backProgressSmoothed() }
            .collect { progress ->
                if (progress != null && predictiveBackEnabled) {
                    val p = progress.coerceIn(0f, 1f)
                    backProgress.snapTo(p)
                    onBackProgress?.invoke(p)
                    fraction.snapTo(1f - p)
                    originProgress.snapTo((1f - MorphExitEasing.transform(p)).coerceIn(0f, 1f))
                }
            }
    }
    LaunchedEffect(show) {
        if (show) {
            if (menuScroll.value != 0) menuScroll.scrollTo(0)
            hasOpened = true
            exiting = false
            launch {
                fraction.animateTo(1f, MenuEnterFractionSpec)
            }
            launch {
                originProgress.animateTo(1f, MenuEnterOriginSpec)
            }
            settleBounce.snapTo(1f)
        } else if (!hasOpened) {
            // 首帧（从未展开）：直接归位，不播退出动画。
            fraction.snapTo(0f)
            originProgress.snapTo(0f)
            settleBounce.snapTo(0f)
        } else {
            exiting = true
            try {
                val fractionJob = launch {
                    fraction.animateTo(
                        0f,
                        spring(dampingRatio = 0.85f, stiffness = 650f, visibilityThreshold = 0.0001f)
                    )
                }
                // 退出位移回弹：独立欠阻尼 spring，与尺寸 spring 解耦。
                val bounceJob = launch {
                    settleBounce.snapTo(1f)
                    settleBounce.animateTo(
                        0f,
                        spring(dampingRatio = 0.52f, stiffness = 220f, visibilityThreshold = 0.0001f)
                    )
                }
                // 这里必须等锚点动画跑完，不能立刻 snapTo
                originProgress.animateTo(0f, tween(340, easing = MorphExitEasing))
                fractionJob.join()
                bounceJob.join()
                fraction.snapTo(0f)
                originProgress.snapTo(0f)
            } finally {
                exiting = false
            }
        }
    }
    val f = fraction.value
    val blurStep = (f.coerceIn(0f, 1f) * 8f).roundToInt()
    val expandStep = blurStep / 8f
    val blurDp = if (NexioMaterial.isNone()) 0f
    else NexioMaterial.glassBlurDp() + 6f * expandStep
    var panelHeightPx by remember { mutableIntStateOf(0) }
    val targetHeight = if (panelHeightPx > 0) {
        with(LocalDensity.current) { panelHeightPx.toDp() }
    } else {
        ButtonDiameter
    }
    val materialVisible = max(materialAlpha, (f * 5f).coerceIn(0f, 1f))
    val materialAlphaState = rememberUpdatedState(materialVisible)
    val materialLayerBlock: GraphicsLayerScope.() -> Unit = remember(glassLayerBlock) {
        {
            glassLayerBlock()
            // 透明度必须和拉伸/位移在同一层：若外层单独 alpha<1，离屏层会按旧 bounds 裁掉形变内容。
            alpha = materialAlphaState.value
        }
    }
    // 展开即退出融球，退场动画期间也保持退出，完全收起后再恢复。
    val meltInButtonState = useSoftGlass && !show && !exiting && f <= 0.001f && materialAlpha > 0.01f
    val meltBinding = rememberGlassMeltBinding(enabled = meltInButtonState)
    val contentBlur = 6.dp * (1f - abs(2f * f - 1f)).coerceIn(0f, 1f)
    val width = lerp(ButtonDiameter, PanelWidth, f)
    val height = lerp(ButtonDiameter, targetHeight, f)
    val contentScale = (width.value / PanelWidth.value).coerceAtLeast(0f)

    // 二级玻璃采样 = 页面采样 + 一级菜单本身：单独录一层一级内容供二级采样。
    val firstLevelBackdrop = rememberLayerBackdrop()
    val submenuBackdrop = rememberCombinedBackdrop(backdrop, firstLevelBackdrop)
    val collapsed = !show && f <= 0.001f
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val heightLimit = with(LocalDensity.current) {
        if (windowHeight > 0) windowHeight.toDp() else Dp.Infinity
    }
    ProvideGlassPressLight(interactiveHighlight) {
        BoxWithConstraints(
            modifier = Modifier
                .heightIn(max = heightLimit)
                .padding(MorphDropdownShadowPadding)
                .then(if (collapsed) Modifier else modifier)
                .then(if (submenuMounted) Modifier.fillMaxHeight() else Modifier)
                .then(
                    when {
                        collapsed -> Modifier
                        else -> Modifier.dropdownPanelDragSelect(
                            state = dragSelectState,
                            fraction = { fraction.value },
                            hapticFeedback = hapticFeedback,
                        )
                    }
                )
        ) {
            Box(
                modifier = (if (collapsed) modifier else Modifier)

                    // 向上展开贴外层底边：高度增长全部向上
                    .align(if (expandUpward) Alignment.BottomEnd else Alignment.TopEnd)
                    .glassTransform(meltBinding) {
                        val o = offsetPx()
                        val p = originProgress.value
                        val s = size.width / PanelWidth.toPx()
                        val k = 0.5f * p * (1f - s)
                        val pulse = (-settleBounce.value).coerceAtLeast(0f)
                        val bouncePx = pulse * 12f * density
                        val drag = computeDragTransform(
                            width = size.width,
                            height = size.height,
                            fraction = f,
                            pressProgress = pressProgress() * firstLevelGate.value,
                            offset = dragSelectState.firstLevelOffset * firstLevelGate.value + collapsedDrag.value,
                        )
                        translationX = o.x - PanelWidth.toPx() * k + bouncePx + drag.translationX
                        translationY = if (expandUpward) {

                            // 镜像正向下移的展开位移：向上展开时改为上移，回弹方向一并翻转

                            o.y - targetHeight.toPx() * k + bouncePx + drag.translationY
                        } else {
                            o.y + targetHeight.toPx() * k - bouncePx + drag.translationY
                        }

                        // 二级展开时一级缩到 0.96。下翻锚右上角、上翻锚右下角

                        val shrink = 1f - 0.04f * submenuProgress.value
                        scaleX = shrink
                        scaleY = shrink
                        transformOrigin = if (expandUpward) {
                            TransformOrigin(1f, 1f)
                        } else {
                            TransformOrigin(1f, 0f)
                        }
                    }
                    .size(width = width, height = height)

                    // 面板 root 位置：菜单项据此把 boundsInRoot 换算成面板局部坐标。
                    .onGloballyPositioned {
                        val bounds = it.boundsInRoot()
                        dragSelectState.panelTopInRoot = bounds.top
                        dragSelectState.panelCoordinates = it
                        dragSelectState.contentBoundsInRoot = bounds
                    }
                    .glassShadow(
                        binding = meltBinding,
                        glassShape = panelShapeBlock,
                        radius = 24.dp * materialVisible.coerceIn(0f, 1f),
                        color = Color.Black.copy(alpha = if (materialVisible > 0.01f) 0.1f else 0f),
                        offset = androidx.compose.ui.unit.DpOffset.Zero,
                        spread = 2.dp * materialVisible.coerceIn(0f, 1f),
                        padding = 36.dp,
                    )
            ) {

                // 采样效果：blur 随展开档位过渡；无材质档整体关。

                val glassEffects: GlassEffectScope.() -> Unit =
                    remember(blurStep, blurDp, panelGlassStyle, collapsedGlassStyle, useSoftGlass) {
                        {
                            if (useSoftGlass) {
                                blur(blurDp.dp.toPx())
                                runtimeShaderEffect(
                                    key = LIVE_DROPDOWN_GLASS_KEY,
                                    shaderString = SOFT_GLASS_LIVE_SHADER,
                                    uniformShaderName = "content",
                                ) {

                                    // 收起态/展开态两套材质，在 draw 期按进度择一。

                                    val activeStyle = if (fraction.value < EXPANDED_TONE_THRESHOLD) {
                                        collapsedGlassStyle
                                    } else {
                                        panelGlassStyle
                                    }
                                    applySoftGlass(
                                        style = activeStyle,
                                        width = size.width,
                                        height = size.height,
                                        radiusPx = panelCornerRadiusPx,
                                    )
                                }
                            }
                        }
                    }
                val solidSurface: (DrawScope.() -> Unit)? = remember(containerColor, useSoftGlass) {
                    if (useSoftGlass) null else {
                        { drawRect(containerColor) }
                    }
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shadow = null,
                            shape = panelShapeBlock,
                            effects = glassEffects,
                            layerBlock = materialLayerBlock,
                            onDrawSurface = solidSurface,
                            melt = meltInButtonState,
                            meltBinding = meltBinding,
                        )
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()

                        // 二级展开期间一级面板逐帧在变，保持逐帧重录
                        .then(
                            if (submenuMounted) {
                                Modifier.layerBackdrop(firstLevelBackdrop, alwaysRecord = true)
                            } else Modifier
                        )
                        .graphicsLayer(glassLayerBlock)
                        .clip(panelShape)
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .onGloballyPositioned {
                                dragSelectState.firstLevelHighlightCoordinates = it
                                collapsedCenter[0] = it.size.width / 2f
                                collapsedCenter[1] = it.size.height / 2f
                            }
                            .then(interactiveHighlight.modifier)
                    )

                    // 菜单内容：按面板中心缩放；向上展开镜像成底边对齐、底边锚点。

                    Column(
                        modifier = Modifier
                            .align(if (expandUpward) Alignment.BottomCenter else Alignment.Center)
                            .requiredWidth(PanelWidth)
                            .wrapContentHeight(
                                align = if (expandUpward) Alignment.Bottom else Alignment.CenterVertically,
                                unbounded = true,
                            )
                            .heightIn(max = this@BoxWithConstraints.maxHeight)
                            .onSizeChanged { panelHeightPx = it.height }
                            .verticalScroll(menuScroll, reverseScrolling = expandUpward)
                            .graphicsLayer {

                                // 内容可见窗口：f<0.3 全隐、f>0.7 全显。

                                alpha = ((f - 0.3f) / 0.4f).coerceIn(0f, 1f)
                                scaleX = contentScale
                                scaleY = contentScale
                                transformOrigin = if (expandUpward) {
                                    TransformOrigin(0.5f, 1f)
                                } else {
                                    TransformOrigin(0.5f, 0.5f)
                                }
                            }
                            .blur(contentBlur)
                            .padding(vertical = 8.dp)

                            // 滑选遮罩与菜单项同容器，父层变换一起带。
                            .dropdownPanelSlidingMask(dragSelectState, layerFilter = 0)
                    ) {
                        CompositionLocalProvider(
                            LocalDropdownPanelDragSelect provides dragSelectState,
                            LocalDropdownSubmenu provides submenuState,
                        ) {
                            content()
                        }
                    }

                    // 二级展开时把一级整体压暗（裁在面板圆角内）。

                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .drawBehind {
                                val p = submenuProgress.value
                                if (p > 0.001f) {

                                    // 深浅色统一压向面板底色，不简单压黑/压白。

                                    drawRect(containerColor.copy(alpha = 0.32f * p))
                                }
                            },
                    )
                }

                // 收起态图标

                if (triggerIcon != null) {
                    Box(
                        modifier = Modifier
                            .align(if (expandUpward) Alignment.BottomEnd else Alignment.TopEnd)
                            .size(ButtonDiameter)
                            .clip(ContinuousCapsule())
                            .graphicsLayer {
                                val iconK = if (show) 2.5f else 1.7f
                                val p = (fraction.value * iconK).coerceIn(0f, 1f)
                                alpha = 1f - p
                                translationX = p * (ButtonDiameter.toPx() / 2f - width.toPx() / 2f)

                                // 面板中心相对圆钮中心的位移方向随展开方向翻转

                                val centerShift = p * (height.toPx() / 2f - ButtonDiameter.toPx() / 2f)
                                translationY = if (expandUpward) -centerShift else centerShift
                                val press = computeDragTransform(
                                    width = size.width,
                                    height = size.height,
                                    fraction = 0f,
                                    pressProgress = collapsedPress.value,
                                    offset = Offset.Zero,
                                )
                                scaleX = press.scaleX
                                scaleY = press.scaleY
                            }
                            .background(triggerBackground)
                            .then(
                                if (!show && onExpand != null) collapsedTriggerGesture else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = triggerIcon,
                            contentDescription = triggerContentDescription,
                            modifier = Modifier.size(triggerIconSize),
                            tint = triggerIconTint,
                        )
                    }
                }
            }

            // 二级菜单

            if (submenuMounted) {
                if (submenuState.expandedKey != null) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { submenuState.collapse() },
                    )
                }
                val insetPx = with(LocalDensity.current) { SubmenuContentVerticalPadding.toPx() }
                val targetHeightPx = with(LocalDensity.current) { targetHeight.toPx() }
                val submenuSlidePx = with(LocalDensity.current) { 8.dp.toPx() }

                // 锚点固定、单向生长：向下贴行顶边，向上贴行底边，各让开一个内容内边距。

                val downOffsetPx = (submenuState.anchorTopPx - insetPx).coerceAtLeast(0f)
                val downOffsetInt = downOffsetPx.roundToInt()

                // 上翻 slide 为上移 8dp，offset 少退一个 inset，两者抵消后底边贴行底。

                val upOffsetPx = with(LocalDensity.current) {
                    (targetHeight.toPx() - submenuState.anchorTopPx -
                        submenuState.anchorHeightPx - insetPx).coerceAtLeast(0f)
                }
                val upOffsetInt = upOffsetPx.roundToInt()
                val submenuOffsetRemainderPx = if (expandUpward) {
                    upOffsetInt - upOffsetPx
                } else {
                    downOffsetPx - downOffsetInt
                }
                val submenuQuickFade: () -> Float = {
                    ((fraction.value - 0.75f) / 0.25f).coerceIn(0f, 1f)
                }
                DropdownSubmenuPanel(
                    progress = { submenuProgress.value },
                    materialAlpha = {
                        dropdownSubmenuMaterialAlpha(submenuProgress.value, submenuOpen) * submenuQuickFade()
                    },
                    contentAlpha = { submenuQuickFade() },
                    dragState = dragSelectState,
                    // 交接给一级后仍保持按住放大，直到二级收起完；收起过程不再缩回 1。
                    pressProgress = { dragSelectState.press },
                    // 缩放锚到一级面板中心（包含展开让位的 8dp），越靠下的行才不会越偏下。
                    pressOrigin = { _, height ->
                        val slide = if (expandUpward) -submenuSlidePx else submenuSlidePx
                        val openSlide = slide * submenuProgress.value.coerceIn(0f, 1f)
                        val pivotY = if (expandUpward) {
                            height + upOffsetPx - openSlide - targetHeightPx / 2f
                        } else {
                            targetHeightPx / 2f - (downOffsetPx + openSlide)
                        }
                        TransformOrigin(0.5f, if (height > 0f) pivotY / height else 0.5f)
                    },
                    shadowAlpha = {
                        val p = submenuProgress.value
                        val base = dropdownSubmenuMaterialAlpha(p, submenuOpen) * submenuQuickFade()
                        if (submenuOpen) base
                        else base * ((p - 0.2f) / 0.8f).coerceIn(0f, 1f)
                    },
                    menuFraction = { fraction.value },
                    anchorTopPx = submenuState.anchorTopPx,
                    anchorOffsetRemainderPx = submenuOffsetRemainderPx,
                    onHeight = { height ->
                        if (submenuState.panelHeightPx != height) submenuState.panelHeightPx = height
                    },
                    entriesEnabled = submenuOpen,
                    slideDown = true,
                    expandUpward = expandUpward,
                    backdrop = submenuBackdrop,
                    fill = fill,
                    tone = tone,
                    collapsedHeightPx = submenuState.anchorHeightPx,
                    header = submenuState.header,
                    content = submenuState.content,
                    baseStyle = baseStyle,
                    modifier = Modifier
                        .align(if (expandUpward) Alignment.BottomStart else Alignment.TopStart)
                        .layout { measurable, bounds ->
                            val panel = measurable.measure(bounds)
                            layout(panel.width, panel.height) {
                                // 二级滑出 8dp 的位移也要留在可点区域内。空间不足时只移动二级。
                                val slide = (submenuSlidePx * submenuProgress.value.coerceIn(0f, 1f)).roundToInt()
                                val room = (bounds.maxHeight - panel.height).coerceAtLeast(0)
                                val anchor = if (expandUpward) upOffsetInt else downOffsetInt
                                val shift = (anchor + slide).coerceIn(0, room) - slide
                                panel.place(0, if (expandUpward) -shift else shift)
                            }
                        },
                )
            }
        }
    }
}

/**
 * 一级菜单条目。
 *
 * @param summary 副标题；可展开项建议给出当前取值。
 * @param submenuKey 展开状态唯一键，默认用 [text]。
 */
@Composable
fun MorphDropdownMenuItem(
    text: String,
    onClick: () -> Unit = {},
    @Suppress("ModifierParameter") modifier: Modifier = Modifier,
    icon: @Composable (() -> Unit)? = null,
    summary: String? = null,
    selected: Boolean = false,
    submenuKey: Any? = null,
    children: (@Composable () -> Unit)? = null,
) {
    val submenu = LocalDropdownSubmenu.current
    // 组合期读取：二级面板移除与一级行恢复必须在同一次重组生效。
    val submenuMounted = submenu?.isMounted == true
    val key = submenuKey ?: text
    val hasSubmenu = children != null && submenu != null
    val expanded = hasSubmenu && submenu.expandedKey == key
    val dragSelect = LocalDropdownPanelDragSelect.current
    // 二级面板内的行按 layer 1 命中；一级行保持 0。
    val isSubmenuRow = LocalDropdownDragLayer.current > 0
    // 本行在 root 里的顶部与高度只在展开回调里读：用普通容器承接布局回调，
    // 避免每次位置写入都触发这一行重组。
    val rowMetrics = remember { FloatArray(2) }

    // 展开期间持续刷新子级内容：调用方每次重组给的是新 lambda。
    if (expanded) {
        SideEffect { submenu.content = children }
    }
    val expandSubmenu: (Boolean) -> Unit = { byHover ->
        if (children != null && submenu != null && (!byHover || !expanded)) {
            val anchor = rowMetrics[0].coerceAtLeast(0f)
            submenu.expand(
                key = key,
                anchorTopPx = anchor,
                anchorHeightPx = rowMetrics[1],
                byHover = byHover,
                header = {
                    SubmenuRow(
                        text = text,
                        summary = summary,
                        icon = icon,
                        hasSubmenu = true,
                        // 退出时箭头要转回 0°，必须现读展开状态。
                        expanded = submenu.expandedKey != null,
                        arrowStartDegrees = 0f,
                        selected = false,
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
                content = children,
            )
        }
    }
    val handleClick: () -> Unit = {
        val openKey = submenu?.expandedKey
        when {
            // 二级展开着：一级条目一律不响应（面板手势用 requireUnconsumed=false，可能仍送到这里）。
            openKey != null && !expanded && !isSubmenuRow -> Unit
            submenu == null || children == null -> onClick()
            expanded -> submenu.collapse()
            dragSelect?.suppressParentClick == true -> Unit
            else -> expandSubmenu(false)
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(ContinuousRoundedRectangle(17.dp))
            .onGloballyPositioned { coordinates ->
                // 用按压缩放层内部的坐标节点换算：panelCoordinates 在缩放层外，
                // 直接相对它会带上按压缩放矩阵，锚点越靠下偏移越大。
                rowMetrics[0] = dragSelect?.firstLevelHighlightCoordinates
                    ?.localPositionOf(coordinates, Offset.Zero)?.y
                    ?: (coordinates.boundsInRoot().top - (dragSelect?.panelTopInRoot ?: 0f))
                rowMetrics[1] = coordinates.size.height.toFloat()
            }
            .graphicsLayer {
                // 只隐掉被点击展开的那一行；其余行保持原样，不随二级面板覆盖而消失。
                val sub = submenu
                if (sub != null && submenuMounted && sub.sourceKey == key) {
                    alpha = 0f
                }
            }
            .then(
                if (dragSelect == null) {
                    // 二级面板不在面板手势层里，必须自挂 clickable。
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = handleClick,
                    )
                } else {
                    // 登记纵向区间供面板命中测试 + 绘制跟手高亮。
                    Modifier.dropdownPanelEntry(
                        enabled = true,
                        action = handleClick,
                        onHoverSettled = if (children != null && submenu != null && !isSubmenuRow) {
                            { expandSubmenu(true) }
                        } else {
                            null
                        },
                    )
                }
            )
            // 无障碍点击动作：菜单项不再挂 clickable，但读屏/键盘仍需能触发。
            .semantics {
                role = Role.Button
                onSemanticsClick {
                    handleClick()
                    true
                }
            }
            .padding(horizontal = 14.dp, vertical = 10.5.dp)
    ) {
        val rowIcon: (@Composable (Modifier) -> Unit)? = icon?.let { content -> { _: Modifier -> content() } }
        DropdownMenuRowContent(
            text = text,
            summary = summary,
            icon = rowIcon,
            hasSubmenu = hasSubmenu,
            expanded = expanded,
            arrowStartDegrees = 0f,
            selected = !hasSubmenu && selected,
        )
    }
}

/** 二级菜单行：二级面板不在跟手滑选手势层里，直接挂 clickable。 */
@Composable
private fun SubmenuRow(
    text: String,
    summary: String?,
    icon: @Composable (() -> Unit)?,
    hasSubmenu: Boolean,
    expanded: Boolean,
    arrowStartDegrees: Float,
    selected: Boolean,
    onClick: () -> Unit,
    onHoverSettled: (() -> Unit)? = null,
) {
    val rowIcon: (@Composable (Modifier) -> Unit)? = icon?.let { content -> { _: Modifier -> content() } }
    DropdownSubmenuRow(
        text = text,
        summary = summary,
        icon = rowIcon,
        hasSubmenu = hasSubmenu,
        expanded = expanded,
        arrowStartDegrees = arrowStartDegrees,
        selected = selected,
        onClick = onClick,
        onHoverSettled = onHoverSettled,
    )
}

/**
 * 收起态触发按钮的手势：共享命中、按下不消费、位移超 slop 即放弃点击。
 */
private fun Modifier.collapsedTrigger(
    enabled: Boolean,
    scope: CoroutineScope,
    onPress: () -> Unit,
    onCancelPress: () -> Unit,
    onUp: () -> Unit,
    onDrag: (Offset) -> Unit,
    onClick: () -> Unit,
): Modifier = this then CollapsedTriggerElement(
    enabled, scope, onPress, onCancelPress, onUp, onDrag, onClick,
)

private data class CollapsedTriggerElement(
    val enabled: Boolean,
    val scope: CoroutineScope,
    val onPress: () -> Unit,
    val onCancelPress: () -> Unit,
    val onUp: () -> Unit,
    val onDrag: (Offset) -> Unit,
    val onClick: () -> Unit,
) : ModifierNodeElement<CollapsedTriggerNode>() {
    override fun create(): CollapsedTriggerNode =
        CollapsedTriggerNode(enabled, scope, onPress, onCancelPress, onUp, onDrag, onClick)
    override fun update(node: CollapsedTriggerNode) {
        node.enabled = enabled
        node.scope = scope
        node.onPress = onPress
        node.onCancelPress = onCancelPress
        node.onUp = onUp
        node.onDrag = onDrag
        node.onClick = onClick
    }
}

private class CollapsedTriggerNode(
    var enabled: Boolean,
    var scope: CoroutineScope,
    var onPress: () -> Unit,
    var onCancelPress: () -> Unit,
    var onUp: () -> Unit,
    var onDrag: (Offset) -> Unit,
    var onClick: () -> Unit,
) : PointerInputModifierNode, Modifier.Node() {

    private var downId: PointerId? = null
    private var downPosition = Offset.Zero
    private var moved = false
    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass != PointerEventPass.Main) return
        if (!enabled) {
            // 展开态：按钮已淡出，把残留的按压收回
            if (downId != null) {
                downId = null
                moved = true
                onCancelPress()
            }
            return
        }
        val active = downId
        if (active == null) {
            val down = pointerEvent.changes.fastFirstOrNull { it.changedToDownIgnoreConsumed() }
                ?: return
            downId = down.id
            downPosition = down.position
            moved = false
            onPress()
            return
        }
        val change = pointerEvent.changes.fastFirstOrNull { it.id == active } ?: return
        if (change.pressed) {
            val delta = change.position - downPosition
            if (!moved) {
                val slop = with(requireDensity()) { 8.dp.toPx() }
                // 只用来否决点击：高光不跟着消失，拖动时它该跟手亮着
                if (delta.getDistance() > slop) moved = true
            }
            // 跟手拉伸照旧：位移交给 computeDragTransform 压缩，这里只记录
            if (delta != Offset.Zero) onDrag(delta)
            return
        }
        downId = null
        onUp()
        // 位移超 slop、或抬手已被下层（翻页）消费：都不算点击
        if (!moved && !change.isConsumed) onClick()
    }
    override fun onCancelPointerInput() {
        if (downId != null) onCancelPress()
        downId = null
        moved = true
    }

    /** 不独占命中：让同位置的下层 pager 也能收到这根手指。 */
    override fun sharePointerInputWithSiblings(): Boolean = true
}
