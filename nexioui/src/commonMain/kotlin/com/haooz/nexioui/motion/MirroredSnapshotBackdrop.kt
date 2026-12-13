package com.haooz.nexioui.motion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import com.haooz.softglass.platform.isRenderEffectSupported

/**
 * 用整页快照充当转场期间的下层背景：按 [shrink] 居中缩小，四周露出部分用快照镜像
 * 补齐（3×3 平铺、四角双向翻转），因此不会露出下面的实时页面。
 *
 * 缩放、模糊都作用在快照而非实时页面，被形变/转场推走的页面无需重绘。
 * [shrink] / [blurRadiusPx] 只在绘制阶段读取，不触发组合或布局。
 *
 * @param shrink 1 表示原尺寸，0.9 表示缩到九成；四周由镜像填充。
 * @param blurRadiusPx 模糊半径（px），0 表示不模糊。
 * @param backgroundColor 镜像也补不满时的兜底色（一般给主题 surface）。
 */
@Composable
fun MirroredSnapshotBackdrop(
    snapshot: TransitionLayerSnapshot,
    shrink: () -> Float,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color.Black,
    blurRadiusPx: () -> Float = { 0f },
) {
    val effectSupported = remember { isRenderEffectSupported() }
    // 源区域只算一次，绘制阶段不再分配
    val source = remember(snapshot) { snapshotSourceBounds(snapshot) }
    // 整屏模糊与 3×3 平铺都是按像素填充的操作：离屏缓冲边长减半后 GPU 成本约降到 1/4，
    // 模糊本身会掩盖降采样差异。没有渲染效果时不需要模糊，也不降采样。
    val resolution = if (effectSupported) 0.5f else 1f

    Box(modifier.fillMaxSize().clipToBounds()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize(resolution)
                .graphicsLayer {
                    scaleX = 1f / resolution
                    scaleY = 1f / resolution
                    transformOrigin = TransformOrigin(0f, 0f)
                    // 半径按缓冲尺寸折算，放大后视觉半径与整屏一致
                    val radius = blurRadiusPx() * resolution
                    renderEffect = if (radius > 0.01f && effectSupported) {
                        BlurEffect(null, radius, radius, TileMode.Clamp)
                    } else {
                        null
                    }
                }
        ) {
            drawRect(backgroundColor)
            if (source.width <= 0f || source.height <= 0f) return@Canvas

            val factor = shrink().coerceIn(0f, 1f)
            val width = size.width * factor
            val height = size.height * factor
            val left = (size.width - width) * 0.5f
            val top = (size.height - height) * 0.5f
            val right = left + width
            val bottom = top + height
            // 图层像素 → 容器像素的基准比例
            val baseX = size.width / source.width
            val baseY = size.height / source.height

            for (xi in -1..1) {
                val clipLeft = when (xi) {
                    -1 -> 0f
                    0 -> left
                    else -> right
                }
                val clipRight = when (xi) {
                    -1 -> left
                    0 -> right
                    else -> size.width
                }
                if (clipRight <= clipLeft) continue

                for (yi in -1..1) {
                    val clipTop = when (yi) {
                        -1 -> 0f
                        0 -> top
                        else -> bottom
                    }
                    val clipBottom = when (yi) {
                        -1 -> top
                        0 -> bottom
                        else -> size.height
                    }
                    if (clipBottom <= clipTop) continue

                    val scaleX = (if (xi == 0) 1f else -1f) * factor * baseX
                    val scaleY = (if (yi == 0) 1f else -1f) * factor * baseY
                    val destX = if (xi > 0) right + width else left
                    val destY = if (yi > 0) bottom + height else top

                    clipRect(clipLeft, clipTop, clipRight, clipBottom) {
                        translate(destX, destY) {
                            scale(scaleX, scaleY, pivot = Offset.Zero) {
                                translate(-source.left, -source.top) { drawSnapshot(snapshot) }
                            }
                        }
                    }
                }
            }
        }
    }
}
