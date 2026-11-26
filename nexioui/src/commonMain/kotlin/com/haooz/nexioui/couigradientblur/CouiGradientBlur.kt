package com.haooz.nexioui.couigradientblur

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope

/** 与 COUI 的 CouiGradientDirection 一一对应。 */
enum class CouiGradientDirection(val vertical: Boolean, val reverse: Boolean) {
    TopToBottom(true, false),
    BottomToTop(true, true),
    LeftToRight(false, false),
    RightToLeft(false, true),
}

/**
 * 仅模糊背景；长度单位为 px，效果链仍由 [effects] 在同一张采样层上执行。
 *
 * [fadeHeightPx] / [gradientSpeed] / [fullBlurFraction] 的语义与 COUI 原实现一致：
 * [gradientSpeed] 为 null 时用 smoothstep，否则用 `1 - pow(position, speed)`。
 */
@Composable
internal expect fun Modifier.drawCouiGradientBackdrop(
    backdrop: GlassBackdrop,
    fadeHeightPx: Float,
    referenceBlurRadiusPx: Float,
    gradientSpeed: Float?,
    direction: CouiGradientDirection,
    fullBlurFraction: Float,
    effects: GlassEffectScope.() -> Unit,
): Modifier
