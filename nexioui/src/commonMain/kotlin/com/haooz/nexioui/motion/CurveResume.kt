package com.haooz.nexioui.motion

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import kotlin.math.roundToInt

/** 剩余段的进度下限，避免从终点起步时除零。 */
private const val RESUME_MIN_PROGRESS = 0.001f

/**
 * 在整段原曲线上截取「被打断处 → 终点」的剩余段。
 *
 * 给预测性返回用：手势打断入场动画后松手，不该另开一条固定时长的回弹，而应接着原曲线跑完剩下的行程，
 * 这样速度、缓急都跟没被打断时一致。`from` 为当前已到达的进度，返回「剩余时长 + 归一化缓动」。
 */
fun resumeOnCurve(
    from: Float,
    totalMillis: Int,
    fullEasing: Easing,
): Pair<Int, Easing> {
    val progress = from.coerceIn(0f, 1f)
    val u0 = inverseEasingTime(fullEasing, progress)
    val span = (1f - progress).coerceAtLeast(RESUME_MIN_PROGRESS)
    val duration = ((1f - u0) * totalMillis).roundToInt().coerceAtLeast(1)
    return duration to Easing { fraction ->
        val u = u0 + (1f - u0) * fraction.coerceIn(0f, 1f)
        ((fullEasing.transform(u) - progress) / span).coerceIn(0f, 1f)
    }
}

/**
 * 反向的续接：通道当前在 [from]、要收回 0 时，跟着原曲线「下落段」的剩余部分走。
 *
 * 等价于把当前位置映射成「已经飞完多少」，再取剩下的那一段；`from = 1` 时就是原时长原曲线。
 */
fun resumeOnCurveBack(
    from: Float,
    totalMillis: Int,
    fullEasing: Easing,
): Pair<Int, Easing> = resumeOnCurve(1f - from, totalMillis, fullEasing)

/** [resumeOnCurve] 的 tween 形式，直接喂给 `animateTo`。 */
fun resumeTween(
    from: Float,
    totalMillis: Int,
    easing: Easing,
): TweenSpec<Float> = resumeOnCurve(from, totalMillis, easing).let { (d, e) -> tween(d, easing = e) }

/** [resumeOnCurveBack] 的 tween 形式，用于收回 0 的通道。 */
fun resumeTweenBack(
    from: Float,
    totalMillis: Int,
    easing: Easing,
): TweenSpec<Float> =
    resumeOnCurveBack(from, totalMillis, easing).let { (d, e) -> tween(d, easing = e) }

/** 二分求 `easing(u) = progress` 的 u。 */
internal fun inverseEasingTime(easing: Easing, progress: Float): Float {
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
