package com.haooz.nexioui.motion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.haooz.softglass.platform.isRenderEffectSupported

/**
 * 给整块内容叠一层降采样的模糊：半径 > 0 时把内容录进一个全屏图层，再经半分辨率画布
 * 降采样、模糊并放大回全屏。
 *
 * 模糊按像素填充，离屏缓冲边长减半后 GPU 成本约降到 1/4，模糊本身会掩盖降采样差异
 * （同 [MirroredSnapshotBackdrop] 的做法）。半径在绘制期读取，不触发重组；
 * 半径为 0 时直接绘制内容，不记图层、不占离屏缓冲。
 *
 * @param blurRadiusPx 模糊半径（px），按内容原始像素计
 */
@Composable
fun HalfResBlurBox(
    blurRadiusPx: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val contentLayer = rememberGraphicsLayer()
    val effectSupported = remember { isRenderEffectSupported() }
    Box(modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (effectSupported && blurRadiusPx() > 0.01f) {
                        contentLayer.record { this@drawWithContent.drawContent() }
                    } else {
                        drawContent()
                    }
                }
        ) {
            content()
        }
        if (effectSupported) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize(0.5f)
                    .graphicsLayer {
                        scaleX = 2f
                        scaleY = 2f
                        transformOrigin = TransformOrigin(0f, 0f)
                        val radius = blurRadiusPx()
                        renderEffect = if (radius > 0.01f) {
                            val half = radius * 0.5f
                            BlurEffect(null, half, half, TileMode.Clamp)
                        } else null
                    }
            ) {
                if (blurRadiusPx() > 0.01f) {
                    scale(0.5f, 0.5f, pivot = Offset.Zero) { drawLayer(contentLayer) }
                }
            }
        }
    }
}
