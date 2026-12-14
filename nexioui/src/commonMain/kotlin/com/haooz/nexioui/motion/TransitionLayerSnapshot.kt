package com.haooz.nexioui.motion

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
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

/** 快照的源区域：指定了 [TransitionLayerSnapshot.bounds] 用 bounds，否则取整层尺寸。 */
internal fun snapshotSourceBounds(snapshot: TransitionLayerSnapshot): Rect =
    snapshot.bounds ?: Rect(
        0f,
        0f,
        snapshot.layer.size.width.toFloat(),
        snapshot.layer.size.height.toFloat(),
    )

/**
 * 底部拉伸取样时沿轮廓向内收的像素数（行、列各收这么多）。
 *
 * 轮廓最外一行 / 一列都是与背景混合的抗锯齿像素：圆角弧接近水平处要向上收行，接近竖直处
 * 还要向左右收列，否则拉伸带里会混进一段底色而不是快照里的卡片色。
 */
private const val EDGE_SAMPLE_INSET = 2

/** 轮廓行 [contour] 沿路径向内（向上）退 [EDGE_SAMPLE_INSET] 行，取纯卡内色。 */
private fun edgeSampleRow(contour: Int, height: Int): Int =
    (contour - EDGE_SAMPLE_INSET).coerceIn(0, (height - 1).coerceAtLeast(0))

/** 有光栅化副本就画它，否则重放源图层。 */
internal fun DrawScope.drawSnapshot(snapshot: TransitionLayerSnapshot) {
    val frozen = snapshot.frozen
    if (frozen != null) drawImage(frozen) else drawLayer(snapshot.layer)
}

/**
 * 保留的绘制图层，可限定到其局部像素坐标中的一块区域。
 *
 * 裁剪用 `GraphicsLayer` + `clipRect`。`toImageBitmap()` 在 Android 上
 * 返回硬件位图，喂给软件 canvas 会抛 `Software rendering doesn't support hardware bitmaps`。
 *
 * 由宿主用 `rememberGraphicsLayer()` 录一张，再包成本类喂给形变或转场背景。
 */
class TransitionLayerSnapshot(
    val layer: GraphicsLayer,
    val bounds: Rect? = null,
) {
    private val frozenState = mutableStateOf<ImageBitmap?>(null)

    /**
     * 源图层的光栅化副本（整层尺寸，裁剪仍按 [bounds] 在绘制期做）。
     *
     * `drawLayer` 是活引用：每帧重放整页绘制列表（镜像平铺会重复重放多次）。副本是
     * 单张纹理，适合源内容固定、需要整屏反复绘制的转场背景。也顺手解决源内容在
     * 形变期间被隐藏后重放内容跟着消失的问题。
     * Android 上是硬件位图，仅用于上屏绘制；经 state 写入，只失效绘制不触发重组。
     */
    var frozen: ImageBitmap?
        get() = frozenState.value
        set(value) {
            frozenState.value = value
        }
}

/**
 * 把 [TransitionLayerSnapshot.layer] 光栅化后原地替换 [frozen]，失败则保留活引用重放。
 *
 * 整页快照光栅化有一次性回读开销，须在形变开始前调用。
 */
suspend fun TransitionLayerSnapshot.freezeSource() {
    if (frozen != null) return
    frozen = runCatching { layer.toImageBitmap() }.getOrNull()
}

/**
 * 按 [shape] 的 G2 轮廓录一帧，轮廓外不落像素。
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

/** [recordShaped] 的绘制期版本：密度、布局方向、尺寸都取当前 [DrawScope]。 */
fun DrawScope.recordShaped(
    layer: GraphicsLayer,
    shape: Shape,
    size: IntSize = IntSize(this.size.width.toInt(), this.size.height.toInt()),
    block: DrawScope.() -> Unit,
) = layer.recordShaped(drawContext.density, layoutDirection, size, shape, block)

/**
 * 用源卡片快照铺成形变页面的底：外轮廓按 [sourceShape] 贴图，外层 `morphClip`
 * 仍负责逐帧变化的可见边界。
 *
 * 快照不可用时画 [background]；[snapshotAlpha] 淡出期间先铺 [sourceBackground] 再渐显
 * [background]，避免抗锯齿边缘透出亮底。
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
            // 先铺暗卡再淡入目标底色，避免抗锯齿边缘透出亮底。
            if (frame.snapshotAlpha < 1f) drawRect(background, alpha = 1f - frame.snapshotAlpha)
        }
    }
}

internal fun CacheDrawScope.morphSnapshotPainter(
    snapshot: TransitionLayerSnapshot,
    shape: Shape,
): (DrawScope.(Float) -> Unit)? {
    val source = snapshotSourceBounds(snapshot)
    if (source.isEmpty || size.isEmpty()) return null
    val outline = shape.createOutline(source.size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val factor = size.width / source.width
    val mid = source.height / 2f
    val edge = obtainGraphicsLayer()
    val width = source.width.toInt().coerceAtLeast(1)
    // 圆角弧接近竖直的一小段贴着左右边缘：只向上退行，取到的还是与背景混合的抗锯齿像素，
    // 拉伸带里就会混进一段底色。取样列也要往形状内侧收，收过的列单独成段。
    val xInset = EDGE_SAMPLE_INSET.coerceAtMost((width - 1) / 2)
    val frozen = snapshot.frozen
    edge.record(size = IntSize(width, 1)) {
        // 圆钮直接用圆方程，避免把圆弧转成二次曲线时引入采样误差。
        val hit = when (outline) {
            is Outline.Rounded -> outline.roundRect::contains
            is Outline.Rectangle -> outline.rect::contains
            is Outline.Generic -> PathHitTester(path)::contains
        }
        // 沿下轮廓走，每列取最后一个仍在路径内的像素。相邻同高列合并，直边只重放一次。
        // 取样点再往轮廓内侧退：最外一行是与背景混合的抗锯齿像素，直接拉伸就是一条暗边。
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
                // 只填下半部轮廓之外的区域；圆角从弧线上开始，直边从底边开始。
                if (bottom > mid) clipPath(path, ClipOp.Difference) {
                    translate(top = mid) {
                        scale(1f, bottom - mid, pivot = Offset.Zero) { drawLayer(edge) }
                    }
                }
            }
        }
    }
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
            // 源区域只算一次，避免每帧分配 Rect
            private val source: Rect = snapshotSourceBounds(snapshot)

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
