package com.haooz.nexioui.navstack

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

/**
 * 转场进度 0..1，栈顶与常驻主界面各持一份，由宿主施加视差。
 * 主界面那份只在 depth 跨越 0/1 时驱动。
 */
@Stable
class NavTransitionState(initialValue: Float = 0f) {
    // 显式 .floatValue：委托操作符只在 @Composable 上下文可用，这是个普通类
    private val raw = mutableFloatStateOf(initialValue)

    /** 当前进度；只在 layout / draw lambda 里读，组合期读会逐帧重组。 */
    val value: Float get() = raw.floatValue

    /** 突变代数：作废旧动画，保证跟手值不被入场动画盖回。 */
    private var mutation = 0

    /**
     * 从当前值续播到 [target]。
     * @return false 表示被打断，调用方不要跑收尾。
     */
    suspend fun animateTo(target: Float, spec: AnimationSpec<Float>): Boolean {
        val token = ++mutation
        animate(
            initialValue = raw.floatValue,
            targetValue = target,
            initialVelocity = 0f,
            animationSpec = spec,
        ) { value, _ -> if (token == mutation) raw.floatValue = value }
        return token == mutation
    }

    /** 预测性返回跟手：逐帧直接落值、不播动画，并把正在跑的转场动画挤掉（见 [mutation]）。 */
    fun snapTo(target: Float) {
        mutation++
        raw.floatValue = target.coerceIn(0f, 1f)
    }
}

/** 主界面与下层页共用的转场视差系数（[NavTransitionConfig.parallax] 的默认值）。 */
const val NAV_PARALLAX = 0.24f

/** initialValue 仅首次组合生效，栈恢复时不重播入场。 */
@Composable
fun rememberNavTransitionState(initialValue: Float = 0f): NavTransitionState =
    remember { NavTransitionState(initialValue) }

/**
 * 主界面外层容器：按进度施加视差，完全被推走即停画。
 *
 * 被推开的这段同时冻结层内动效（[LocalContentFrozen]），并把整层位移写进
 * [LocalMainLayerTranslation]，供按窗口坐标采壁纸的玻璃补偿采样点。
 *
 * @param parallax 下层被推走的比例，须与 [NexioNavStack] 的配置一致，否则两层的位移对不上。
 */
@Composable
fun MainLayerTransition(
    state: NavTransitionState,
    modifier: Modifier = Modifier,
    parallax: Float = NAV_PARALLAX,
    paused: () -> Boolean = { state.value >= 1f },
    content: @Composable () -> Unit,
) {
    // 主界面精确归位才补一帧重采样，中间帧不变则不重绘
    val settledEpoch = remember { mutableIntStateOf(0) }
    LaunchedEffect(state) {
        var wasSettled = true
        snapshotFlow { state.value }.collect { v ->
            val settled = v <= 0f
            if (settled && !wasSettled) settledEpoch.intValue++
            wasSettled = settled
        }
    }
    // 稳定引用：draw 期读，组合期读会逐帧重组
    val redraw: () -> Unit = remember(state) { { settledEpoch.intValue } }
    // 整层位移：layout 期写，玻璃在 draw 期读
    val translation = remember { MainLayerTranslation() }
    // 主界面被推开/拉回的那段同样冻结内容动效，只搬这一层的像素
    val frozen = remember { derivedStateOf { state.value > 0f && state.value < 1f } }
    CompositionLocalProvider(
        LocalMainLayerRedrawSignal provides redraw,
        LocalMainLayerTranslation provides translation,
        LocalContentFrozen provides frozen.value,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .skipDrawWhen(paused)
                .layout { measurable, constraints ->
                    // 原样 measure，位移只在 place 阶段施加，子节点不重测
                    val placeable = measurable.measure(constraints)
                    val dx = (-parallax * state.value * placeable.width).roundToInt()
                    translation.dxPx = dx.toFloat()
                    layout(placeable.width, placeable.height) {
                        placeable.place(dx, 0)
                    }
                },
        ) { content() }
    }
}

/**
 * 在整段开/关曲线上截取 [fromProgress] 到 [toProgress] 的剩余段，
 * 供打断续播与手势吸附使用，保证中途接手时速度连续。
 *
 * 与 [com.haooz.nexioui.motion.resumeOnCurve] 同源，区别是支持反向通道（退场）与最短时长。
 *
 * > 派生转场（如平板双栏、引导页的自绘层级）可以拿它对齐页面栈的节奏。
 *
 * @param totalDurationMillis 整段时长。
 * @param invertGlobal 为 true 时全局进度为 `1 - easing(u)`（退场）。
 * @param minDurationMillis 剩余段的最短时长，避免距离极小时看起来没反应。
 */
fun resumeOnCurveRange(
    fromProgress: Float,
    toProgress: Float,
    fullEasing: Easing,
    totalDurationMillis: Int,
    invertGlobal: Boolean = false,
    minDurationMillis: Int = 0,
): Pair<Int, Easing> {
    val from = fromProgress.coerceIn(0f, 1f)
    val to = toProgress.coerceIn(0f, 1f)
    val span = to - from
    if (kotlin.math.abs(span) < 1e-4f) {
        return minDurationMillis.coerceAtMost(totalDurationMillis) to fullEasing
    }

    val eAtFrom = if (invertGlobal) 1f - from else from
    val u0 = inverseEasingTime(fullEasing, eAtFrom)
    val durationMs = ((1f - u0) * totalDurationMillis).toInt()
        .coerceIn(minDurationMillis, totalDurationMillis)

    val local = Easing { fraction ->
        val u = u0 + (1f - u0) * fraction.coerceIn(0f, 1f)
        val e = fullEasing.transform(u)
        val global = if (invertGlobal) 1f - e else e
        ((global - from) / span).coerceIn(0f, 1f)
    }
    return durationMs to local
}

/** 二分求 `easing(u) = progress` 的 u。 */
private fun inverseEasingTime(easing: Easing, progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f) return 0f
    if (p >= 1f) return 1f
    var lo = 0f
    var hi = 1f
    repeat(18) {
        val mid = (lo + hi) * 0.5f
        if (easing.transform(mid) < p) lo = mid else hi = mid
    }
    return (lo + hi) * 0.5f
}
