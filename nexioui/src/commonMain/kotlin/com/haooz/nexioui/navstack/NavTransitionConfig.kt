package com.haooz.nexioui.navstack

import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Immutable
import com.haooz.nexioui.motion.OobeQuartOutSoftStartEasing
import com.haooz.nexioui.motion.SecondaryPageExitEasing

/**
 * 页面栈转场的可调参数：时长、曲线、下层视差与被压暗程度。
 *
 * 默认值就是 NexioUI 的基准手感（横移整屏、下层退 24%、黑幕 42%、600/320ms）。
 * 调用方想跟自己的玻璃、壁纸采样对齐时，只改 [parallax] 这一项就够 ——
 * [MainLayerTransition] 传同一个值即可。
 */
@Immutable
data class NavTransitionConfig(
    /** 入场时长（ms）。 */
    val enterMillis: Int = 600,
    /** 出场时长（ms）。 */
    val exitMillis: Int = 320,
    /** 被覆盖层上黑幕的峰值 alpha，随进度线性变化。 */
    val scrimAlpha: Float = 0.42f,
    /** 直接下层被推走的比例（相对屏宽）。 */
    val parallax: Float = NAV_PARALLAX,
    /** 入场曲线：更晚进入减速，尾段更长。 */
    val enterEasing: Easing = OobeQuartOutSoftStartEasing,
    /** 出场曲线：起步更缓，后段正常滑出。 */
    val exitEasing: Easing = SecondaryPageExitEasing,
    /** 手势吸附的最短时长：距离极小时也播放一小段，避免看起来无响应。 */
    val minGestureSettleMillis: Int = 100,
    /** 手势取消回弹的最短时长。 */
    val minGestureRestoreMillis: Int = 200,
) {
    companion object {
        /** 默认配置，等价于 NexioUI 基准手感。 */
        val Default = NavTransitionConfig()
    }
}
