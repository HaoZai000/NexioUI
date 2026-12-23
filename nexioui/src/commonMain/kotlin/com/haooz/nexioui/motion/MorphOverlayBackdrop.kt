package com.haooz.nexioui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.platform.isRenderEffectSupported

/**
 * 形变页统一根修饰符：缩放/裁剪 + 并行时自动叠在上面形变的模糊与压暗。
 *
 * 调用方只需要把它挂在页面根上；同一 [LocalMorphSourceExclusions] 集合里层序更高、仍在
 * 过渡的形变会自动压暗并模糊本页，重新交互（反向续开）的形变会提升层序并画在最上层，
 * 不需要调用方传协调器进度或额外挂覆盖层修饰符。
 * 模糊层在缩放层外，避免被缩小后的图层边界裁出硬边；所有进度都在绘制期读取，不触发重组。
 */
@Composable
fun Modifier.morphPage(
    morph: MorphTransition,
    dimColor: Color = Color.Unspecified,
    dimLightMax: Float = MORPH_BACKGROUND_DIM_LIGHT,
    overlayBlurDp: Float = 12f,
): Modifier {
    val isDark = NexioTheme.isDark
    val resolvedDimColor = if (dimColor == Color.Unspecified) {
        if (isDark) Color(0xFF2C2C2C) else Color.Black
    } else {
        dimColor
    }
    val density = LocalDensity.current
    val blurPx = with(density) { overlayBlurDp.dp.toPx() }
    val effectSupported = remember { isRenderEffectSupported() }
    val layerOrder = morph.layerOrder.value
    return this
        .zIndex(layerOrder.toFloat())
        .graphicsLayer {
            val progress = morph.aboveBackdropBlur()
            val radius = progress * blurPx
            renderEffect = if (radius > 0.01f && effectSupported) {
                BlurEffect(null, radius, radius, TileMode.Clamp)
            } else {
                null
            }
        }
        .graphicsLayer {
            val s = morph.state.value
            clip = false
            transformOrigin = TransformOrigin(s.anchorX, 0.5f)
            scaleX = s.scale
            scaleY = s.scale
            translationX = s.translationX
            translationY = s.translationY
        }
        .morphClip(morph)
        .drawWithContent {
            drawContent()
            val raw = morph.aboveBackdropDim()
            val alpha = if (isDark) raw else raw * (dimLightMax / MORPH_BACKGROUND_DIM)
            if (alpha > 0.001f) {
                drawRect(resolvedDimColor.copy(alpha = alpha.coerceIn(0f, 1f)))
            }
        }
}
