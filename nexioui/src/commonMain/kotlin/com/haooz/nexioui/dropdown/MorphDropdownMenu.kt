package com.haooz.nexioui.dropdown

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.haooz.nexioui.interaction.InteractiveHighlight
import com.haooz.nexioui.internal.drawBlurredPathShadow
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
import com.haooz.softglass.glass.BrightLargeTone
import com.haooz.softglass.glass.BrightTone
import com.haooz.softglass.glass.GlassFill
import com.haooz.softglass.glass.GlassTone
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.SoftGlassStyle
import com.haooz.softglass.glass.ThemeFill
import com.haooz.softglass.glass.applySoftGlass
import com.haooz.softglass.shape.ContinuousCapsule
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.semantics.onClick as onSemanticsClick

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

    /**
     * 最近一次展开的来源行键。收起动画期间仍保留，
     * 一级据此只隐藏被点击的那一行，其余行不动。
     */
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

/** 面板外投影档位，与 ListPopup 的同值副本须同步，否则两种弹窗阴影深浅不一。 */
private val ShadowColorLight = Color(0x1A000000)
private val ShadowColorDark = Color(0x2E000000)
private const val ShadowBlur = 12f
private const val ShadowExtend = 2f
/** 环形路径重复描边会累积浓度，alpha 需放大。 */
private const val ShadowAlphaGain = 3.2f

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
    // 整块控件随顶栏一起平移（非当前页移出屏幕外）。
    offsetPx: () -> Offset = { Offset.Zero },
    // 顶栏滚动材质透明度：收起态跟随它渐显渐隐，展开时按 fraction 渐显。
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
    content: @Composable ColumnScope.() -> Unit
) {
    val isLightTheme = !NexioTheme.isDark
    // 与顶栏玻璃按钮同色（同一个 alpha 来源）：收起态即该按钮，形变时玻璃不突变。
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
    // 收起态圆按钮材质。两套共用 fill，形变时底色不跳。
    // 实例保持稳定，择一发生在 draw 期 —— 组合期更换会让 effects 每帧换引用、重录采样层。
    val collapsedGlassStyle = NexioMaterial.chromeGlassStyle(
        base = baseStyle,
        isDark = !isLightTheme,
        fill = fill,
        tone = BrightTone,
    )
    val useSoftGlass = NexioMaterial.glassEffectsEnabled()
    val panelCornerRadiusPx = with(LocalDensity.current) { PanelCornerRadius.toPx() }
    // 面板形状只有一份：材质层 drawBackdrop 与内容层 clip 必须共用，否则圆角错位。
    // shape / shapeBlock 需 remember 成稳定引用（drawBackdrop 按引用比较）。
    val panelShape: Shape = remember { ContinuousRoundedRectangle(PanelCornerRadius) }
    val panelShapeBlock: () -> Shape = remember(panelShape) { { panelShape } }
    val triggerIconTint = if (isLightTheme) Color.Black.copy(0.85f) else Color.White.copy(0.85f)
    val hapticFeedback = LocalHapticFeedback.current
    // 锚点迁移进度：比尺寸更快到 1，先移向面板中心再放大。
    val originProgress = remember { Animatable(0f) }
    // 退出回弹脉冲（1 → 欠阻尼 → 0，取越过 0 的部分）。
    val settleBounce = remember { Animatable(1f) }
    // 展开过才播退出动画，首帧不播。
    var hasOpened by remember { mutableStateOf(false) }
    // 跟手滑选：菜单项各自登记位置，整块遮罩连贯滑动。
    val dragSelectState = remember {
        DropdownPanelDragSelectState(maskMode = DropdownMaskMode.Sliding)
    }
    // 二级菜单：独立一层叠在一级之上。
    val submenuState = remember { DropdownSubmenuState() }
    // 拖拽结束后二级转为普通展开态，之后点表头/点空白按常规关闭。
    LaunchedEffect(dragSelectState.isDragging) {
        if (!dragSelectState.isDragging && submenuState.openedByHover) {
            submenuState.openedByHover = false
        }
    }
    // 静止悬停 0.5s：一级父项触发展开，二级表头触发收起。
    LaunchedEffect(dragSelectState) {
        snapshotFlow {
            Triple(dragSelectState.selected, dragSelectState.isDragging, dragSelectState.moveVersion)
        }.collectLatest { (selected, dragging, _) ->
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
    // 按压高光：进度与位置都来自共享状态，指针在一级时绘制，进入二级即交还。
    val interactiveHighlight = remember(coroutineScope, dragSelectState) {
        InteractiveHighlight(
            animationScope = coroutineScope,
            isDark = { GlassEnvironment.isDark },
            pressProgressOverride = {
                if (dragSelectState.pressLayer == 0) dragSelectState.press else 0f
            },
            positionOverride = {
                val coordinates = dragSelectState.firstLevelHighlightCoordinates
                if (coordinates != null) dragSelectState.pointerIn(coordinates) else Offset.Zero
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
                pressProgress = dragSelectState.press * firstLevelGate.value,
                offset = dragSelectState.firstLevelOffset * firstLevelGate.value,
                density = this,
                stretchRatio = GlassDragStretchRatio,
                translationDamping = GlassDragTranslationDamping,
                pressScaleDp = 2f,
            )
            scaleX = drag.scaleX
            scaleY = drag.scaleY
        }
    }

    navBackState.handler(
        enabled = show && onDismiss != null,
        onBackCancelled = {
            onBackCancelled?.invoke()
            coroutineScope.launch {
                if (backProgress.value > 0f) {
                    fraction.animateTo(1f, animationSpec = tween(150))
                    originProgress.animateTo(1f, animationSpec = tween(150))
                    backProgress.snapTo(0f)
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
        snapshotFlow { navBackState.backProgress() }
            .collect { progress ->
                if (progress != null && predictiveBackEnabled) {
                    val p = progress.coerceIn(0f, 1f)
                    backProgress.snapTo(p)
                    onBackProgress?.invoke(p)
                    fraction.snapTo(1f - p)
                    // 与普通退场同一条 ease-out：锚点先归位，再随尺寸收起。
                    // 直接线性会让整段手势都保持居中补偿，和普通返回的路径不一致。
                    originProgress.snapTo((1f - MorphExitEasing.transform(p)).coerceIn(0f, 1f))
                }
            }
    }

    LaunchedEffect(show) {
        if (show) {
            hasOpened = true
            launch {
                fraction.animateTo(
                    1f,
                    spring(dampingRatio = 0.77f, stiffness = 220f, visibilityThreshold = 0.0001f)
                )
            }
            launch {
                originProgress.animateTo(
                    1f,
                    spring(dampingRatio = 0.77f, stiffness = 420f, visibilityThreshold = 0.0001f)
                )
            }
            settleBounce.snapTo(1f)
        } else if (!hasOpened) {
            // 首帧（从未展开）：直接归位，不播退出动画。
            fraction.snapTo(0f)
            originProgress.snapTo(0f)
            settleBounce.snapTo(0f)
        } else {
            launch {
                fraction.animateTo(
                    0f,
                    spring(dampingRatio = 0.85f, stiffness = 650f, visibilityThreshold = 0.0001f)
                )
            }
            // 退出位移回弹：独立欠阻尼 spring，与尺寸 spring 解耦。
            launch {
                settleBounce.snapTo(1f)
                settleBounce.animateTo(
                    0f,
                    spring(dampingRatio = 0.52f, stiffness = 220f, visibilityThreshold = 0.0001f)
                )
            }
            // 这里必须等锚点动画跑完，不能立刻 snapTo（会取消上面的动画）。
            originProgress.animateTo(0f, tween(340, easing = MorphExitEasing))
            fraction.snapTo(0f)
            originProgress.snapTo(0f)
        }
    }

    // 读 fraction 驱动尺寸；不钳到 1，保留 spring 过冲。
    val f = fraction.value
    // 模糊与折射共用 8 档量化：effects lambda 换引用才重算，每帧换会每帧重建 RenderEffect。
    val blurStep = (f.coerceIn(0f, 1f) * 8f).roundToInt()
    val expandStep = blurStep / 8f
    // 展开态模糊 12dp，无材质档恒 0。
    val blurDp = if (NexioMaterial.isNone()) 0f
    else NexioMaterial.glassBlurDp() + 6f * expandStep
    // 面板自然高度：内容全尺寸测量所得，作为高度插值终点。
    var panelHeightPx by remember { mutableIntStateOf(0) }
    val targetHeight = if (panelHeightPx > 0) {
        with(LocalDensity.current) { panelHeightPx.toDp() }
    } else {
        ButtonDiameter
    }
    // 材质可见度：滚动值与展开进度取大（出现早、消失晚）。
    val materialVisible = max(materialAlpha, (f * 5f).coerceIn(0f, 1f))
    // 内容模糊：清晰(0)→模糊(中途)→清晰(1)。
    val contentBlur = 6.dp * (1f - abs(2f * f - 1f)).coerceIn(0f, 1f)
    val width = lerp(ButtonDiameter, PanelWidth, f)
    val height = lerp(ButtonDiameter, targetHeight, f)
    // 内容随容器等比缩放，保留过冲。
    val contentScale = (width.value / PanelWidth.value).coerceAtLeast(0f)

    // 二级玻璃采样 = 页面采样 + 一级菜单本身：单独录一层一级内容供二级采样。
    val firstLevelBackdrop = rememberLayerBackdrop()
    val submenuBackdrop = rememberCombinedBackdrop(backdrop, firstLevelBackdrop)

    // 唯一手势挂在同时包住一级面板与二级面板的祖先节点上：
    // 按住过程中即使二级盖住指针，手势与高光也不会被换掉。
    Box(
        modifier = modifier
            .padding(MorphDropdownShadowPadding)
            .then(
                when {
                    // 纯面板模式完全收起时，这块透明壳与外部触发器重合，仍挂手势会吃掉点击。
                    triggerIcon == null && !show && f <= 0.001f -> Modifier
                    else -> Modifier.dropdownPanelDragSelect(
                        state = dragSelectState,
                        fraction = { fraction.value },
                        hapticFeedback = hapticFeedback,
                    )
                }
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .graphicsLayer {
                    val o = offsetPx()
                    // 绕「右上角→正中心」迁移锚点缩放的位移（p=originProgress，s=宽/面板宽）。
                    val p = originProgress.value
                    val s = size.width / PanelWidth.toPx()
                    val k = 0.5f * p * (1f - s)
                    // 退出位移回弹：沿收回方向越过终点再弹回，进入为 0。
                    val pulse = (-settleBounce.value).coerceAtLeast(0f)
                    val bouncePx = pulse * 12f * density

                    // 按压/拖拽形变；二级接管时一级保持静止，交给二级拉伸。
                    val drag = computeDragTransform(
                        width = size.width,
                        height = size.height,
                        fraction = f,
                        pressProgress = dragSelectState.press * firstLevelGate.value,
                        offset = dragSelectState.firstLevelOffset * firstLevelGate.value,
                        density = this,
                        stretchRatio = GlassDragStretchRatio,
                        translationDamping = GlassDragTranslationDamping,
                        pressScaleDp = 2f,
                    )
                    translationX = o.x - PanelWidth.toPx() * k + bouncePx + drag.translationX
                    translationY = o.y + targetHeight.toPx() * k - bouncePx + drag.translationY

                    // 二级展开时一级以右上角为锚点缩到 0.96。
                    val shrink = 1f - 0.04f * submenuProgress.value
                    scaleX = shrink
                    scaleY = shrink
                    transformOrigin = TransformOrigin(1f, 0f)
                }
                .size(width = width, height = height)
                // 面板 root 位置：菜单项据此把 boundsInRoot 换算成面板局部坐标。
                .onGloballyPositioned {
                    val bounds = it.boundsInRoot()
                    dragSelectState.panelTopInRoot = bounds.top
                    dragSelectState.panelCoordinates = it
                    dragSelectState.contentBoundsInRoot = bounds
                }
                .drawBehind {
                    // 环形阴影（外圈减内圈），模糊/外扩随材质衰减。
                    // 用 materialVisible 而非 materialAlpha：展开后即使顶栏材质透明也要有阴影。
                    val spread = materialVisible
                    if (spread > 0.01f) {
                        val shadowColor = if (isLightTheme) ShadowColorLight else ShadowColorDark
                        val blurRadius = ShadowBlur * density * spread
                        val shadowSpread = ShadowExtend * density * spread
                        val r = PanelCornerRadius.toPx()
                        val ringPath = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(
                                        -shadowSpread, -shadowSpread,
                                        size.width + shadowSpread, size.height + shadowSpread,
                                    ),
                                    cornerRadius = CornerRadius(r + shadowSpread, r + shadowSpread),
                                ),
                                Path.Direction.Clockwise,
                            )
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(0f, 0f, size.width, size.height),
                                    cornerRadius = CornerRadius(r, r),
                                ),
                                Path.Direction.CounterClockwise,
                            )
                        }
                        drawBlurredPathShadow(
                            path = ringPath,
                            // alpha × ShadowAlphaGain 在浮点域 clamp。
                            color = shadowColor.copy(
                                alpha = (shadowColor.alpha * ShadowAlphaGain).coerceAtMost(1f),
                            ),
                            blurRadius = blurRadius.coerceAtLeast(0.1f),
                        )
                    }
                }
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
            // 无材质档的容器色同样要稳定引用，避免每次重组新建 lambda 重录采样层。
            val solidSurface: (DrawScope.() -> Unit)? = remember(containerColor, useSoftGlass) {
                if (useSoftGlass) null else {
                    { drawRect(containerColor) }
                }
            }
            // 材质层：可见度只挂这一层。挂在装内容的玻璃壳上会连按压高光一起隐掉，
            // 且 0<alpha<1 走离屏合成会把溢出的菜单内容硬裁到矩形 buffer。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = materialVisible
                        clip = false
                    }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shadow = null,
                        shape = panelShapeBlock,
                        effects = glassEffects,
                        layerBlock = glassLayerBlock,
                        // 柔光自己画玻璃色与方向光；无材质档必须留容器色。
                        onDrawSurface = solidSurface
                    )
            )

            // 内容层：与材质层平级，不吃材质 alpha。拆开后需自己裁成同一形状，
            // 并复用同一份 layerBlock 形变，保证按压拉伸时高光/菜单项与玻璃严丝合缝。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    // 二级挂载时把整个一级内容层录进采样层，二级玻璃才能采到一级当前所见。
                    .then(if (submenuMounted) Modifier.layerBackdrop(firstLevelBackdrop) else Modifier)
                    .graphicsLayer(glassLayerBlock)
                    .clip(panelShape)
            ) {
                // 按压高光夹在材质与菜单内容之间；指针进入二级时由二级承载，避免两级串层。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .onGloballyPositioned { dragSelectState.firstLevelHighlightCoordinates = it }
                        .then(interactiveHighlight.modifier)
                )

                // 菜单内容：全尺寸居中、按中心缩放，随容器长大被裁出。
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .requiredWidth(PanelWidth)
                        .wrapContentHeight(align = Alignment.CenterVertically, unbounded = true)
                        .onSizeChanged { panelHeightPx = it.height }
                        .graphicsLayer {
                            // 内容可见窗口：f<0.3 全隐、f>0.7 全显。
                            alpha = ((f - 0.3f) / 0.4f).coerceIn(0f, 1f)
                            scaleX = contentScale
                            scaleY = contentScale
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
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

            // 收起态图标：不进玻璃层，材质 alpha 不会连它一起隐掉。
            if (triggerIcon != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(ButtonDiameter)
                        // 裁成圆，避免 clickable 涟漪按矩形绘制。
                        .clip(ContinuousCapsule())
                        .graphicsLayer {
                            // 图标从右上角移向容器中心，到达时刚好淡完；退出更早出现。
                            val iconK = if (show) 2.5f else 1.7f
                            val p = (fraction.value * iconK).coerceIn(0f, 1f)
                            alpha = 1f - p
                            translationX = p * (ButtonDiameter.toPx() / 2f - width.toPx() / 2f)
                            translationY = p * (height.toPx() / 2f - ButtonDiameter.toPx() / 2f)
                        }
                       // 高光由 interactiveHighlight 提供，不要默认涟漪。
                        .clickable(
                            enabled = !show && onExpand != null,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                            onExpand?.invoke()
                        },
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

        // 二级菜单：叠在一级之上，画在面板 Box 之外，一级缩小/压暗不会带它一起动。
        if (submenuMounted) {
            // 拦截一级点击：点空白处先收二级；收起动画开始即撤掉，避免挡住一级。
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
            // 面板自身有 8dp 上内边距，整体上移这么多首行才与被点行重合；
            // 布局只能整像素落位，余量交给二级面板的 graphicsLayer 补回。
            val insetPx = with(LocalDensity.current) { SubmenuContentVerticalPadding.toPx() }
            val exactOffsetPx = (submenuState.anchorTopPx - insetPx).coerceAtLeast(0f)
            val submenuOffsetPx = exactOffsetPx.roundToInt()
            val submenuOffsetRemainderPx = exactOffsetPx - submenuOffsetPx
            // 整块菜单退场/预测返回时，二级快速淡出，避免它跟着一级慢慢缩。
            // fraction 从 1 降到 0.75 的过程内淡完，即退场前 25% 就消失。
            val submenuQuickFade: () -> Float = {
                ((fraction.value - 0.75f) / 0.25f).coerceIn(0f, 1f)
            }
            DropdownSubmenuPanel(
                progress = { submenuProgress.value },
                // 高度走原始 progress；仅材质/阴影早出晚消。
                materialAlpha = {
                    dropdownSubmenuMaterialAlpha(submenuProgress.value, submenuOpen) * submenuQuickFade()
                },
                // 收起后仍要显示表头行：它正好盖住被隐藏的一级被点行，不能中途留白。
                contentAlpha = { submenuQuickFade() },
                dragState = dragSelectState,
                // 收起时阴影比材质更早消失；展开时与材质一致。
                shadowAlpha = {
                    val p = submenuProgress.value
                    val base = dropdownSubmenuMaterialAlpha(p, submenuOpen) * submenuQuickFade()
                    if (submenuOpen) base
                    else base * ((p - 0.2f) / 0.8f).coerceIn(0f, 1f)
                },
                menuFraction = { fraction.value },
                anchorTopPx = submenuState.anchorTopPx,
                anchorOffsetRemainderPx = submenuOffsetRemainderPx,
                onHeight = { submenuState.panelHeightPx = it },
                // 收起动画一开始就关掉本层命中，指针不必移动，命中立即回落到一级。
                entriesEnabled = submenuOpen,
                // 展开时随进度下移 8dp，收起反向归位。
                slideDown = true,
                backdrop = submenuBackdrop,
                fill = fill,
                tone = tone,
                collapsedHeightPx = submenuState.anchorHeightPx,
                header = submenuState.header,
                content = submenuState.content,
                baseStyle = baseStyle,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(0, submenuOffsetPx) },
            )
        }
    }
}

/**
 * 一级菜单条目。
 *
 * 传 [children] 即成为可展开项：右侧出现箭头，点按在一级之上叠一层二级菜单，
 * 二级首行就是本项，分割线之后是 [children]。一级内容不被替换，收起二级即恢复原样。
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
    // 本行在 root 里的顶部与高度：二级对齐锚点与展开起点。
    var rowTopInRoot by remember { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(0f) }

    // 展开期间持续刷新子级内容：调用方每次重组给的是新 lambda。
    if (expanded) {
        SideEffect { submenu.content = children }
    }

    val expandSubmenu: (Boolean) -> Unit = { byHover ->
        if (children != null && submenu != null && (!byHover || !expanded)) {
            val anchor = (rowTopInRoot - (dragSelect?.panelTopInRoot ?: 0f)).coerceAtLeast(0f)
            submenu.expand(
                key = key,
                anchorTopPx = anchor,
                anchorHeightPx = rowHeightPx,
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
            .onGloballyPositioned {
                rowTopInRoot = it.boundsInRoot().top
                rowHeightPx = it.size.height.toFloat()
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
