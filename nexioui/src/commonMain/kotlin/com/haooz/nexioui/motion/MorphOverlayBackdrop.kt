package com.haooz.nexioui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import com.haooz.softglass.platform.isRenderEffectSupported

/**
 * 并行形变中旧覆盖层的模糊：挂在 morphClip 外层，模糊不被页面裁剪形状裁掉。
 * 绘制期读取与背景相同的实时进度，不触发组合重组。
 */
@Composable
fun Modifier.morphOverlayBlur(blurRadiusPx: () -> Float): Modifier {
    val effectSupported = remember { isRenderEffectSupported() }
    return graphicsLayer {
        val radius = blurRadiusPx()
        renderEffect = if (radius > 0.01f && effectSupported) {
            BlurEffect(null, radius, radius, TileMode.Clamp)
        } else {
            null
        }
    }
}

/**
 * 并行形变中旧覆盖层的压暗：挂在 morphClip 内层，只压该覆盖层页面自身。
 * 绘制期读取与背景相同的实时进度，不触发组合重组。
 */
fun Modifier.morphOverlayDim(
    dimAlpha: () -> Float,
    dimColor: Color = Color.Black,
): Modifier = drawWithContent {
    drawContent()
    val alpha = dimAlpha()
    if (alpha > 0.001f) drawRect(dimColor.copy(alpha = alpha.coerceIn(0f, 1f)))
}
