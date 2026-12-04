package com.haooz.nexioui.blurbottomsheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.NavigationEventState
import androidx.navigationevent.compose.rememberNavigationEventState
import com.haooz.nexioui.scrolledge.ScrollEdgeState
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.nexioui.topbarmaterial.TopBarMaterialThreshold
import com.haooz.softglass.platform.GlassRuntimeShader
import com.haooz.softglass.platform.asComposeShader
import com.haooz.softglass.platform.createGlassRuntimeShader
import com.haooz.softglass.platform.isRuntimeShaderSupported
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import com.haooz.softglass.shape.G2CornerField
import com.haooz.softglass.shape.G2CornerGeometry
import com.haooz.softglass.shape.G2SdfCommon
import kotlinx.coroutines.launch

/** 弹窗边缘高光着色器 */
internal val SHEET_RIM_SHADER = """
uniform float2 uSize;
uniform float uRadius;
uniform float2 uExt;
uniform float4 uBezA;
uniform float4 uBezB;
uniform float4 uEnds;
uniform float4 uArc;
uniform float uEdgePx;
uniform float uTopAlpha;
uniform float uBottomAlpha;
uniform float2 uLight;
uniform float uFlat;
""" + G2SdfCommon.HELPERS_GLSL + G2CornerField.SDF_GLSL + """
float sdShape(float2 p) {
    float2 n;
    return g2CornerSd(uSize * 0.5 - abs(p), n);
}

float2 normalAt(float2 p) {
    float e = 0.75;
    float dx = sdShape(p + float2(e, 0.0)) - sdShape(p - float2(e, 0.0));
    float dy = sdShape(p + float2(0.0, e)) - sdShape(p - float2(0.0, e));
    float len = length(float2(dx, dy));
    return len > 1e-5 ? float2(dx, dy) / len : float2(0.0, -1.0);
}

half4 main(float2 fragCoord) {
    float2 hs = uSize * 0.5;
    float2 p = fragCoord - hs;
    float2 ab = hs - abs(p);
    float edge = uEdgePx;
    float reach = edge + 1.5;

    float sd;
    float2 n;
    if (ab.x > uExt.x + reach) {
        sd = -ab.y;
        n = float2(0.0, p.y > 0.0 ? 1.0 : -1.0);
    } else if (ab.y > uExt.y + reach) {
        sd = -ab.x;
        n = float2(p.x > 0.0 ? 1.0 : -1.0, 0.0);
    } else {
        sd = sdShape(p);
        n = normalAt(p);
    }
    if (sd > 0.0) {
        return half4(0.0);
    }
    float d = -sd;
    float ndl = dot(n, normalize(uLight));
    float t = clamp(d / max(edge, 0.001), 0.0, 1.0);
    float f = 1.0 - smoothstep(uFlat, 1.0, t);
    float fromTop = p.y + hs.y;
    float fromBottom = hs.y - p.y;
    float topAmt = clamp(ndl, 0.0, 1.0) * (1.0 - smoothstep(0.0, uRadius * 1.3, fromTop));
    float bottomAmt = clamp(-ndl, 0.0, 1.0) * (1.0 - smoothstep(0.0, uRadius * 1.3, fromBottom));
    float amount = topAmt * uTopAlpha + bottomAmt * uBottomAlpha;
    float a = clamp(f * amount, 0.0, 1.0);
    return half4(half3(1.0) * half(a), half(a));
}
"""

/**
 * 角部几何与画笔的缓存。
 *
 * Skiko 后端的 `makeShader()` 会在取出时把 uniform 冻结成快照，所以画笔必须在
 * uniform 写完之后再取；半径 / 尺寸变化时重建一次，其余帧复用。
 */
private class SheetRimBrush(private val shader: GlassRuntimeShader) {
    private var keyRadius = Float.NaN
    private var keyWidth = Float.NaN
    private var keyHeight = Float.NaN
    private var brush: ShaderBrush? = null

    fun of(radiusPx: Float, size: Size): ShaderBrush {
        val cached = brush
        if (cached != null && radiusPx == keyRadius &&
            size.width == keyWidth && size.height == keyHeight
        ) {
            return cached
        }
        val geometry: G2CornerGeometry = G2CornerField.of(radiusPx, size)
        shader.setFloatUniform("uSize", size.width, size.height)
        shader.setFloatUniform("uRadius", radiusPx)
        shader.setFloatUniform("uExt", geometry.extentUniform)
        shader.setFloatUniform("uBezA", geometry.bezierAUniform)
        shader.setFloatUniform("uBezB", geometry.bezierBUniform)
        shader.setFloatUniform("uEnds", geometry.endsUniform)
        shader.setFloatUniform("uArc", geometry.arcUniform)
        val fresh = ShaderBrush(shader.asComposeShader())
        brush = fresh
        keyRadius = radiusPx
        keyWidth = size.width
        keyHeight = size.height
        return fresh
    }
}

/**
 * 弹窗式面板上下方向的高光描边，直接作为画笔绘制，不建离屏层。
 *
 * @param animatedRadiusPx 每帧返回的圆角（px），用于形变中的面板；返回 null 时用 [cornerRadius]。
 * @param alpha 整体不透明度，形变面板用它淡出。
 */
@Composable
fun Modifier.sheetRimHighlight(
    isDark: Boolean,
    cornerRadius: Dp,
    animatedRadiusPx: (() -> Float)? = null,
    alpha: () -> Float = { 1f },
): Modifier {
    if (!isRuntimeShaderSupported()) return this
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }
    val edgePx = with(density) { 2.2.dp.toPx() }
    val flat = if (isDark) 0f else 0.45f
    val topAlpha = if (isDark) 0.24f else 1f
    val bottomAlpha = if (isDark) 0.14f else 0.82f
    // 半径是 uniform，编译期只依赖光学参数。
    val shader = remember(edgePx, topAlpha, bottomAlpha, flat) {
        createGlassRuntimeShader(SHEET_RIM_SHADER).apply {
            setFloatUniform("uEdgePx", edgePx)
            setFloatUniform("uTopAlpha", topAlpha)
            setFloatUniform("uBottomAlpha", bottomAlpha)
            setFloatUniform("uLight", 0f, -1f)
            setFloatUniform("uFlat", flat)
        }
    }
    val rim = remember(shader) { SheetRimBrush(shader) }
    return this.drawWithContent {
        drawContent()
        val radius = animatedRadiusPx?.invoke() ?: radiusPx
        drawRect(brush = rim.of(radius, size), alpha = alpha().coerceIn(0f, 1f))
    }
}

/** 内容顶部随滚动渐隐的遮罩。 */
internal fun Modifier.sheetTopOpacityMask(
    height: Dp,
    strength: () -> Float,
): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
    val maskHeight = height.toPx()
    val stops = arrayOf(
        0f to Color.White.copy(alpha = 0.85f),
        0.45f to Color.White.copy(alpha = 0.55f),
        0.7f to Color.White.copy(alpha = 0.32f),
        0.85f to Color.White.copy(alpha = 0.14f),
        0.93f to Color.White.copy(alpha = 0.05f),
        1f to Color.Transparent,
    )
    val brush = Brush.verticalGradient(
        colorStops = stops,
        startY = 0f,
        endY = maskHeight,
    )
    onDrawWithContent {
        drawContent()
        val progress = strength().coerceIn(0f, 1f)
        if (progress > 0f) {
            drawRect(
                brush = brush,
                size = Size(size.width, maskHeight),
                alpha = progress,
                blendMode = BlendMode.DstOut,
            )
        }
    }
}

/**
 * 弹窗标题栏材质：判据来自弹窗自己的 [ScrollEdgeState]。
 *
 * **内容里的滚动容器必须写 `Modifier.scrollEdge(state)`**（接上 `LocalScrollEdgeState`），
 * 否则材质永远不出现且不报错。判据与全站一致：真滚到标题栏下面、或被向上顶出边缘才算，往下拉不算。
 */
@Composable
internal fun rememberSheetTopBarMaterial(edge: ScrollEdgeState): SheetTopBarMaterial {
    val thresholdPx = with(LocalDensity.current) { TopBarMaterialThreshold.toPx() }
    val showMaterial by remember(edge, thresholdPx) {
        derivedStateOf { edge.isUnderEdge(thresholdPx) }
    }
    val shadowAlpha = remember { Animatable(0f) }
    val backdropAlpha = remember { Animatable(0f) }
    val material = remember(shadowAlpha, backdropAlpha) { SheetTopBarMaterial(backdropAlpha, shadowAlpha) }
    LaunchedEffect(showMaterial) {
        val target = if (showMaterial) 1f else 0f
        val spec: AnimationSpec<Float> = if (showMaterial) {
            spring(dampingRatio = 1f, stiffness = 110f)
        } else {
            spring(dampingRatio = 1f, stiffness = 250f)
        }
        launch { shadowAlpha.animateTo(target, spec) }
        launch { backdropAlpha.animateTo(target, spec) }
    }
    return material
}

/** 返回手势状态；宿主未提供返回分发器时只保留点击外部关闭。 */
internal class BlurBottomSheetBackState(
    private val state: NavigationEventState<out NavigationEventInfo>?,
) {

    /** 手势进度 0f→1f；非手势期间为 null。 */
    fun backProgress(): Float? {
        val transition = state?.transitionState ?: return null
        return if (transition is NavigationEventTransitionState.InProgress &&
            transition.direction == NavigationEventTransitionState.TRANSITIONING_BACK
        ) {
            transition.latestEvent.progress
        } else {
            null
        }
    }

    @Composable
    fun handler(
        enabled: Boolean,
        onBackCompleted: () -> Unit,
        onBackCancelled: () -> Unit,
    ) {
        val current = state ?: return
        NavigationBackHandler(
            state = current,
            isBackEnabled = enabled,
            onBackCancelled = onBackCancelled,
            onBackCompleted = onBackCompleted,
        )
    }
}

@Composable
internal fun rememberBlurBottomSheetBackState(): BlurBottomSheetBackState {
    val owner = LocalNavigationEventDispatcherOwner.current
    return if (owner != null) {
        val navState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        remember(navState) { BlurBottomSheetBackState(navState) }
    } else {
        remember { BlurBottomSheetBackState(null) }
    }
}

/** 顶部拖拽把手：按下放大，拖动时回传位移与松手速度。 */
@Composable
internal fun BlurBottomSheetDragHandle(
    onDrag: (Float) -> Unit = {},
    onDragStarted: suspend () -> Unit = {},
    onDragStopped: suspend (Float) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val pressScale = remember { Animatable(1f) }
    val pressWidth = remember { Animatable(45f) }
    var isPressing by remember { mutableStateOf(false) }
    val handleShape = remember { ContinuousRoundedRectangle(2.dp) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .zIndex(2f)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitFirstDown(requireUnconsumed = false)
                        isPressing = true
                        scope.launch {
                            launch { pressScale.animateTo(1.15f, tween(100)) }
                            launch { pressWidth.animateTo(55f, tween(100)) }
                        }
                        while (awaitPointerEvent().changes.any { it.pressed }) {
                            // 持续跟踪直到把手抬起。
                        }
                        isPressing = false
                        scope.launch {
                            launch { pressScale.animateTo(1f, tween(150)) }
                            launch { pressWidth.animateTo(45f, tween(150)) }
                        }
                    }
                }
            }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState(onDrag),
                onDragStarted = { onDragStarted() },
                onDragStopped = { onDragStopped(it) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(pressWidth.value.dp)
                .height(4.dp)
                .graphicsLayer { scaleY = pressScale.value }
                .clip(handleShape)
                .background(
                    NexioTheme.colorScheme.onSurfaceVariantSummary.copy(
                        alpha = 0.2f + if (isPressing) 0.15f else 0f,
                    ),
                ),
        )
    }
}

/**
 * 弹窗顶部渐隐底色与标题栏。
 *
 * @param titleBarHeight 标题栏固定高度，保证有无操作按钮时标题都垂直居中。
 * @param titleBarModifier 附加到标题栏（不含渐变层）的修饰符，用于平板版的水平避让。
 * @param headerTopPadding 标题栏与 [header] 之间的竖向间距；0 表示两者紧贴。
 * @param header 标题栏下方的常驻内容（如分段控件）
 */
@Composable
internal fun BlurBottomSheetHeader(
    title: String,
    sheetBgColor: Color,
    titleBarHeight: Dp,
    titleBarModifier: Modifier = Modifier,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    headerTopPadding: Dp = 0.dp,
    header: (@Composable () -> Unit)? = null,
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        val titleBarPx = with(LocalDensity.current) { titleBarHeight.toPx() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(titleBarHeight + 72.dp)
                .zIndex(1f)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to sheetBgColor,
                            0.2f to sheetBgColor.copy(alpha = 0.95f),
                            0.5f to sheetBgColor.copy(alpha = 0.8f),
                            0.8f to sheetBgColor.copy(alpha = 0.45f),
                            1.0f to sheetBgColor.copy(alpha = 0f),
                        ),
                        startY = 0f,
                        endY = titleBarPx,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(titleBarHeight)
                    .then(titleBarModifier),
            ) {
                NexioText(
                    text = title,
                    modifier = Modifier.align(Alignment.Center),
                    fontSize = NexioTheme.textStyles.title4.fontSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    color = NexioTheme.colorScheme.onSurface,
                )
                if (startAction != null) {
                    Box(modifier = Modifier.align(Alignment.CenterStart)) {
                        startAction()
                    }
                }
                if (endAction != null) {
                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                        endAction()
                    }
                }
            }
            if (header != null) {
                // 用 layout 而不是 Spacer：headerTopPadding 允许为负（把滑块往上收紧），
                // Spacer 的高度不能是负数。这里把它换算成「子项高度 +dy、起点也下移 dy」，
                // dy < 0 时高度同步变矮，父级让位高度才会跟着减，不会在底部留下空档。
                Box(
                    modifier = Modifier.layout { measurable, constraints ->
                        val dy = headerTopPadding.roundToPx()
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, (placeable.height + dy).coerceAtLeast(0)) {
                            placeable.place(0, dy)
                        }
                    },
                ) {
                    header()
                }
            }
        }
    }
}
