/** 页面转场共用的缓动与时长常量。 */
package com.haooz.nexioui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 三次缓出。 */
val OobeCubicOutEasing = Easing { fraction ->
    1f - (1f - fraction) * (1f - fraction) * (1f - fraction)
}

/** 4.5 次幂缓出（快起慢停）。 */
val OobeQuartOutEasing = Easing { fraction ->
    val inverse = 1f - fraction
    1f - inverse.pow(4.5f)
}

/** [OobeQuartOutEasing] 的零初速版本：前段做 Hermite 平滑，后段保持强减速。 */
val OobeQuartOutSoftStartEasing = Easing { fraction ->
    val t = fraction.coerceIn(0f, 1f)
    val k = 0.48f
    val shaped = if (t <= k) {
        // 三次 Hermite 段：value(0) = value'(0) = 0，value(k) = k，value'(k) = 1
        -t * t * t / (k * k) + 2f * t * t / k
    } else {
        t
    }
    val inverse = 1f - shaped
    1f - inverse.pow(4.5f)
}

/** 二级页退出缓动。 */
val SecondaryPageExitEasing = CubicBezierEasing(0.36f, 0.18f, 0.3f, 0.85f)

/** 整页转场、缩放与弹窗让位共用缓动。 */
val CustomizePageEasing = CubicBezierEasing(0.3f, 0.5f, 0.2f, 1.0f)

/** 封面快照时序（毫秒）：元素入场需在 [CUSTOMIZE_COVER_WINDOW_MILLIS] 内完成。 */
const val CUSTOMIZE_COVER_HOLD_MILLIS = 32
const val CUSTOMIZE_COVER_SCALE_MILLIS = 400
const val CUSTOMIZE_COVER_FADE_MILLIS = 120
const val CUSTOMIZE_COVER_WINDOW_MILLIS =
    CUSTOMIZE_COVER_HOLD_MILLIS + CUSTOMIZE_COVER_SCALE_MILLIS + CUSTOMIZE_COVER_FADE_MILLIS

/** 五次方缓出，比 [OobeQuartOutEasing] 更陡。 */
val OobeFifthpowerOutEasing = Easing { fraction ->
    val inverse = 1f - fraction
    1f - inverse * inverse * inverse * inverse * inverse
}

/** 引导完成进入主界面的时序（毫秒）。 */
const val OOBE_HOME_ENTER_MILLIS = 700
const val OOBE_HOME_FADE_MILLIS = 230
const val OOBE_HOME_FADE_DELAY_MILLIS = 60

/** 正弦缓出。 */
val OobeSinOutEasing = Easing { fraction -> sin(fraction * PI.toFloat() / 2f) }

/** 主界面入场的欠阻尼弹簧响应，过冲一次后在 1f 处收敛。 */
val OobeHomeSpringEasing = Easing { fraction ->
    if (fraction <= 0f) return@Easing 0f
    if (fraction >= 1f) return@Easing 1f
    val dampingRatio = 0.65f
    val angularFrequency = 10.5f
    val dampedFrequency = angularFrequency * sqrt(1f - dampingRatio * dampingRatio)
    val envelope = exp((-dampingRatio * angularFrequency * fraction).toDouble()).toFloat()
    1f - envelope * (
        cos(dampedFrequency * fraction) +
            dampingRatio / sqrt(1f - dampingRatio * dampingRatio) * sin(dampedFrequency * fraction)
        )
}
