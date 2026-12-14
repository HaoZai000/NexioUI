package com.haooz.nexioui.motion

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathHitTester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

/**
 * 保留的绘制图层，可限定到其局部像素坐标中的一块区域，作为形变 / 转场的快照源。
 *
 * 裁剪走 `GraphicsLayer` + `clipRect`；[frozen] 在 Android 上是硬件位图，只能上屏绘制，
 * 喂给软件 canvas 会抛 `Software rendering doesn't support hardware bitmaps`。
 */
class TransitionLayerSnapshot(
    val layer: GraphicsLayer,
    val bounds: Rect? = null,
) {
    /** 源区域：给了 [bounds] 用它，否则取整层尺寸。 */
    internal val sourceBounds: Rect
        get() = bounds ?: Rect(0f, 0f, layer.size.width.toFloat(), layer.size.height.toFloat())

    private val frozenState = mutableStateOf<ImageBitmap?>(null)

    /**
     * 源图层的光栅化副本（整层尺寸，[bounds] 仍在绘制期裁）。
     *
     * `drawLayer` 是活引用，每帧重放整页绘制列表；副本是单张纹理，适合源内容固定、
     * 需要反复绘制的转场背景，也避免源内容被隐藏后重放跟着消失。
     * 经 state 写入：只失效绘制，不触发重组。
     */
    var frozen: ImageBitmap?
        get() = frozenState.value
        set(value) {
            frozenState.value = value
        }
}

/**
 * 光栅化为 [frozen]，失败则保留活引用重放。
 *
 * 有一次性回读开销，须在形变开始前调用。
 */
suspend fun TransitionLayerSnapshot.freezeSource() {
    if (frozen != null) return
    frozen = runCatching { layer.toImageBitmap() }.getOrNull()
}

/**
 * 按 [shape] 的 G2 轮廓录一帧，轮廓外不落像素。
 *
 * [block] 里只能画自绘内容或 `drawLayer`——裁剪块内调 `drawContent()` 子内容会被裁掉。
 */
fun GraphicsLayer.recordShaped(
    density: Density,
    layoutDirection: LayoutDirection,
    size: IntSize,
    shape: Shape,
    block: DrawScope.() -> Unit,
) {
    record(density, layoutDirection, size) {
        val outline = shape.createOutline(
            Size(size.width.toFloat(), size.height.toFloat()),
            layoutDirection,
            this,
        )
        clipPath(Path().apply { addOutline(outline) }) { block() }
    }
}

/**
 * 用源卡片快照铺成形变页面的底：外轮廓按 [sourceShape] 贴图，逐帧可见边界仍由
 * 外层 `morphClip` 负责。
 *
 * 快照不可用时画 [background]；淡出期间先铺 [sourceBackground] 再渐显，避免抗锯齿
 * 边缘透出亮底。
 */
fun Modifier.morphSnapshotBackground(
    morph: MorphTransition,
    snapshot: TransitionLayerSnapshot?,
    background: Color,
    sourceShape: Shape,
    sourceBackground: Color = background,
): Modifier = drawWithCache {
    val drawSource = snapshot?.let { morphSnapshotPainter(it, sourceShape) }
    onDrawBehind {
        val frame = morph.state.value
        if (drawSource == null || frame.snapshotAlpha <= 0f) {
            drawRect(background)
        } else {
            drawRect(sourceBackground)
            drawSource(frame.clipBottom)
            if (frame.snapshotAlpha < 1f) drawRect(background, alpha = 1f - frame.snapshotAlpha)
        }
    }
}

/**
 * 快照贴图 + 下半部轮廓外按底边取样纵向拉伸，铺满页面长高后多出来的区域。
 *
 * [shape] 必须与抓取快照时的圆角一致，否则贴图与拉伸带的边界会错开。
 */
internal fun CacheDrawScope.morphSnapshotPainter(
    snapshot: TransitionLayerSnapshot,
    shape: Shape,
): (DrawScope.(Float) -> Unit)? {
    val source = snapshot.sourceBounds
    if (source.isEmpty || size.isEmpty()) return null
    val outline = shape.createOutline(source.size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val factor = size.width / source.width
    val mid = source.height / 2f
    val width = source.width.toInt().coerceAtLeast(1)
    val frozen = snapshot.frozen
    // 贴左右边缘的列只向上退行仍落在抗锯齿带里，还要把取样列向形状内侧收；
    // 收过的列取样偏移不同，所以单独断开成段。
    val xInset = EDGE_SAMPLE_INSET.coerceAtMost((width - 1) / 2)
    val edge = obtainGraphicsLayer()
    edge.record(size = IntSize(width, 1)) {
        // 圆钮直接用圆方程，避免把圆弧转成二次曲线时引入采样误差。
        val hit = when (outline) {
            is Outline.Rounded -> outline.roundRect::contains
            is Outline.Rectangle -> outline.rect::contains
            is Outline.Generic -> PathHitTester(path)::contains
        }
        // 逐列取最后一个仍在路径内的像素定下轮廓，相邻同高列合并成一段。
        val height = source.height.toInt()
        var contour = height - 1
        var sample = edgeSampleRow(contour, height)
        var start = 0
        fun emit(end: Int) {
            if (start == end) return
            val dx = when {
                start < xInset -> xInset
                start >= width - xInset -> -xInset
                else -> 0
            }
            val srcLeft = (start + dx).coerceIn(0, width - 1)
            val srcRight = (end + dx).coerceIn(srcLeft + 1, width)
            if (frozen != null) {
                drawImage(
                    frozen,
                    srcOffset = IntOffset(source.left.toInt() + srcLeft, source.top.toInt() + sample),
                    srcSize = IntSize(srcRight - srcLeft, 1),
                    dstOffset = IntOffset(start, 0),
                    dstSize = IntSize(end - start, 1),
                    filterQuality = FilterQuality.None,
                )
            } else {
                clipRect(left = start.toFloat(), right = end.toFloat()) {
                    translate(-source.left - dx, -source.top - sample) { drawLayer(snapshot.layer) }
                }
            }
            start = end
        }
        for (x in 0 until width) {
            var y = contour
            while (y > mid.toInt() && !hit(Offset(x + 0.5f, y + 0.5f))) y--
            while (y + 1 < source.height && hit(Offset(x + 0.5f, y + 1.5f))) y++
            if (y != contour || x == xInset || x == width - xInset) {
                emit(x)
                contour = y
                sample = edgeSampleRow(y, height)
            }
        }
        emit(width)
    }
    return { clipBottom ->
        val bottom = clipBottom.coerceIn(0f, size.height) / factor
        scale(factor, factor, pivot = Offset.Zero) {
            clipRect(right = source.width, bottom = bottom) {
                clipPath(path) {
                    translate(-source.left, -source.top) { drawSnapshot(snapshot) }
                }
                // 只填下半部轮廓之外的区域：圆角从弧线开始，直边从底边开始。
                if (bottom > mid) clipPath(path, ClipOp.Difference) {
                    translate(top = mid) {
                        scale(1f, bottom - mid, pivot = Offset.Zero) { drawLayer(edge) }
                    }
                }
            }
        }
    }
}

/** 底部拉伸取样沿轮廓向内收的像素数（行、列各收）。最外一圈是与背景混合的抗锯齿像素。 */
private const val EDGE_SAMPLE_INSET = 2

/** 轮廓行 [contour] 向内退 [EDGE_SAMPLE_INSET] 行，取纯卡内色。 */
private fun edgeSampleRow(contour: Int, height: Int): Int =
    (contour - EDGE_SAMPLE_INSET).coerceIn(0, (height - 1).coerceAtLeast(0))

/** 有光栅化副本就画它，否则重放源图层。 */
internal fun DrawScope.drawSnapshot(snapshot: TransitionLayerSnapshot) {
    val frozen = snapshot.frozen
    if (frozen != null) drawImage(frozen) else drawLayer(snapshot.layer)
}

/** 按 [contentScale] / [alignment] 布局快照，不分配、不光栅化位图。 */
@Composable
fun TransitionLayerImage(
    snapshot: TransitionLayerSnapshot,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.TopCenter,
) {
    val painter = remember(snapshot, snapshot.layer.size) {
        object : Painter() {
            private val source: Rect = snapshot.sourceBounds

            override val intrinsicSize: Size
                get() = source.size.takeIf { it.width > 0f && it.height > 0f } ?: Size.Unspecified

            override fun DrawScope.onDraw() {
                if (source.width <= 0f || source.height <= 0f) return
                clipRect {
                    scale(size.width / source.width, size.height / source.height, pivot = Offset.Zero) {
                        translate(-source.left, -source.top) { drawSnapshot(snapshot) }
                    }
                }
            }
        }
    }
    Image(
        painter = painter,
        contentDescription = null,
        modifier = modifier.clipToBounds(),
        contentScale = contentScale,
        alignment = alignment,
    )
}
