package com.haooz.nexioui.motion

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathHitTester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlin.math.ceil
import kotlin.math.sqrt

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
 * 形变页底色与源卡片快照底层：快照固定透明度 1，页面内容在其上按进度整体淡入淡出。
 * 外轮廓按 [sourceShape] 贴图，逐帧可见边界仍由外层 `morphClip` 负责。
 */
@Composable
fun Modifier.morphSnapshotBackground(
    morph: MorphTransition,
    snapshot: TransitionLayerSnapshot?,
    background: Color,
    sourceShape: Shape,
): Modifier {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val bandLayer = rememberGraphicsLayer()
    val bandState = remember(snapshot, sourceShape, density, layoutDirection) {
        mutableStateOf<ImageBitmap?>(null)
    }
    // 底部像素拉伸改为一次性烘焙成 1px 高的 GPU 位图条，绘制期只用一次 drawImage 纵向放大。
    // 不再逐帧输出上百条 drawRect，也不从冻结位图 readPixels（硬件位图回读会额外拷贝整张图）。
    //
    // 实时快照在展开起步阶段先走图层重放兜底，等形变基本落定（progress 连续两帧 ≥ 0.999）
    // 再烘焙，避免起步帧同时叠上首次背景录层与模糊建缓冲；冻结快照直接烘焙 1px 条。
    LaunchedEffect(snapshot, sourceShape, density, layoutDirection) {
        val target = snapshot
        val strip = if (target == null) null else try {
            if (target.frozen == null) {
                while (true) {
                    snapshotFlow { morph.state.value.progress >= 0.999f }.first { it }
                    withFrameNanos { }
                    if (morph.state.value.progress >= 0.999f) break
                }
            }
            bakeSnapshotEdgeStrip(bandLayer, target, sourceShape, density, layoutDirection)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            null
        }
        bandState.value = strip
    }
    return drawWithCache {
        val drawSource = snapshot?.let { morphSnapshotPainter(it, sourceShape) { bandState.value } }
        onDrawBehind {
            if (background.alpha > 0f) drawRect(background)
            drawSource?.invoke(this, morph.state.value.clipBottom)
        }
    }
}

/**
 * 快照贴图 + 轮廓外按底边取样纵向拉伸，把可见区铺成一块完整的快照层（长高后多出来的
 * 区域、圆角 / 胶囊上半部轮廓外的缺口都由拉伸带兜住，可见区不透明、不会透出背面）。
 *
 * 拉伸带是预先烘焙好的 1px 高 [ImageBitmap]，每帧只做一次 `drawImage` 纵向拉伸；
 * 烘焙完成前（仅实时快照）退回图层重放兜底。
 *
 * [shape] 必须与抓取快照时的圆角一致，否则贴图与拉伸带的边界会错开。
 * [band] 返回烘焙好的 1px 拉伸条；尚未就绪（或烘焙失败）时按需退回图层重放。
 */
internal fun CacheDrawScope.morphSnapshotPainter(
    snapshot: TransitionLayerSnapshot,
    shape: Shape,
    band: () -> ImageBitmap? = { null },
): (DrawScope.(Float) -> Unit)? {
    val source = snapshot.sourceBounds
    if (source.isEmpty || size.isEmpty()) return null
    val outline = shape.createOutline(source.size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val factor = size.width / source.width
    val width = source.width.toInt().coerceAtLeast(1)
    val edge = if (band() == null && snapshot.frozen == null) {
        snapshotEdgeRuns(source, outline, width)?.let { runs ->
            obtainGraphicsLayer().also { layer ->
                layer.record(size = IntSize(width, 1)) { drawSnapshotEdgeRuns(snapshot, runs) }
            }
        }
    } else null
    return { clipBottom ->
        val bottom = clipBottom.coerceIn(0f, size.height) / factor
        if (bottom > 0f) {
            scale(factor, factor, pivot = Offset.Zero) {
                clipRect(right = source.width, bottom = bottom) {
                    val strip = band()
                    if (strip != null) {
                        val height = ceil(bottom).coerceAtLeast(1f).toInt().coerceAtLeast(1)
                        drawImage(
                            image = strip,
                            srcOffset = IntOffset(0, 0),
                            srcSize = IntSize(strip.width, 1),
                            dstOffset = IntOffset(0, 0),
                            dstSize = IntSize(strip.width, height),
                            filterQuality = FilterQuality.None,
                        )
                    } else if (edge != null) {
                        scale(1f, bottom, pivot = Offset.Zero) { drawLayer(edge) }
                    }
                    clipPath(path) {
                        translate(-source.left, -source.top) { drawSnapshot(snapshot) }
                    }
                }
            }
        }
    }
}

private class SnapshotEdgeRuns(
    val starts: IntArray,
    val ends: IntArray,
    val dxs: IntArray,
    val sampleYs: IntArray,
) {
    val size: Int get() = starts.size
}

/**
 * 把底部取样环一次性录进 1px 高的图层并拿成位图条。
 *
 * 冻结快照（Android 上常为硬件位图）直接用 `drawImage` 进硬件图层，不做整图
 * `readPixels` 回读；实时快照通过裁切重放源图层取样。结果都是可直接拉伸的 1px 位图。
 */
internal suspend fun bakeSnapshotEdgeStrip(
    layer: GraphicsLayer,
    snapshot: TransitionLayerSnapshot,
    shape: Shape,
    density: Density,
    layoutDirection: LayoutDirection,
): ImageBitmap? {
    val source = snapshot.sourceBounds
    if (source.isEmpty) return null
    val width = source.width.toInt().coerceAtLeast(1)
    val outline = shape.createOutline(source.size, layoutDirection, density)
    val runs = snapshotEdgeRuns(source, outline, width) ?: return null
    layer.record(density, layoutDirection, IntSize(width, 1)) {
        drawSnapshotEdgeRuns(snapshot, runs)
    }
    return runCatching { layer.toImageBitmap() }.getOrNull()
}

private fun snapshotEdgeRuns(
    source: Rect,
    outline: Outline,
    width: Int,
): SnapshotEdgeRuns? {
    val height = source.height.toInt()
    if (height <= 0) return null
    val mid = source.height / 2f
    // 圆钮直接用圆方程，避免把圆弧转成二次曲线时引入采样误差。
    val hit: (Offset) -> Boolean = when (outline) {
        is Outline.Rounded -> outline.roundRect::contains
        is Outline.Rectangle -> outline.rect::contains
        is Outline.Generic -> PathHitTester(Path().apply { addOutline(outline) })::contains
    }
    val contours = FloatArray(width)
    var contour = height - 1
    // 先求每列 G2 底边界的精确 y 坐标（含圆角弧线）。
    for (x in 0 until width) {
        val px = x + 0.5f
        var y = contour
        while (y > mid.toInt() && !hit(Offset(px, y + 0.5f))) y--
        while (y + 1 < height && hit(Offset(px, y + 1.5f))) y++
        contour = y
        var inside = y + 0.5f
        var outside = (y + 1.5f).coerceAtMost(source.height)
        if (!hit(Offset(px, inside))) {
            contours[x] = outside
        } else {
            repeat(4) {
                val m = (inside + outside) * 0.5f
                if (hit(Offset(px, m))) inside = m else outside = m
            }
            contours[x] = (inside + outside) * 0.5f
        }
    }
    // 沿底部整圈（直边 + 圆角）取一条等距内缩的像素环
    val sampleDxs = IntArray(width)
    val sampleDs = IntArray(width)
    for (x in 0 until width) {
        val left = contours[(x - 1).coerceAtLeast(0)]
        val right = contours[(x + 1).coerceAtMost(width - 1)]
        val span = ((x + 1).coerceAtMost(width - 1) - (x - 1).coerceAtLeast(0)).coerceAtLeast(1)
        val slope = ((right - left) / span).coerceIn(-8f, 8f)
        val norm = sqrt(1f + slope * slope)
        val sampleX = (x + 0.5f + slope / norm * EDGE_SAMPLE_MARGIN)
            .toInt().coerceIn(0, width - 1)
        sampleDxs[x] = sampleX - x
        sampleDs[x] = (contours[x] - EDGE_SAMPLE_MARGIN / norm)
            .toInt().coerceIn(0, height - 1)
    }
    val starts = IntArray(width)
    val ends = IntArray(width)
    val dxs = IntArray(width)
    val sampleYs = IntArray(width)
    var count = 0
    fun addRun(start: Int, end: Int, dx: Int, sampleY: Int) {
        if (start == end) return
        starts[count] = start
        ends[count] = end
        dxs[count] = dx
        sampleYs[count] = sampleY
        count++
    }
    var start = 0
    for (x in 1 until width) {
        if (sampleDxs[x] != sampleDxs[x - 1] || sampleDs[x] != sampleDs[x - 1]) {
            addRun(start, x, sampleDxs[start], sampleDs[start])
            start = x
        }
    }
    addRun(start, width, sampleDxs[start], sampleDs[start])
    return SnapshotEdgeRuns(starts.copyOf(count), ends.copyOf(count), dxs.copyOf(count), sampleYs.copyOf(count))
}

private fun DrawScope.drawSnapshotEdgeRuns(snapshot: TransitionLayerSnapshot, runs: SnapshotEdgeRuns) {
    val source = snapshot.sourceBounds
    val frozen = snapshot.frozen
    for (i in 0 until runs.size) {
        val start = runs.starts[i]
        val end = runs.ends[i]
        val dx = runs.dxs[i]
        val sampleY = runs.sampleYs[i]
        val span = end - start
        if (frozen != null) {
            drawImage(
                frozen,
                srcOffset = IntOffset(source.left.toInt() + start + dx, source.top.toInt() + sampleY),
                srcSize = IntSize(span, 1),
                dstOffset = IntOffset(start, 0),
                dstSize = IntSize(span, 1),
                filterQuality = FilterQuality.None,
            )
        } else {
            clipRect(left = start.toFloat(), right = end.toFloat(), top = 0f, bottom = 1f) {
                translate(-source.left - dx, -source.top - sampleY) {
                    drawLayer(snapshot.layer)
                }
            }
        }
    }
}

/** 沿 G2 底边轮廓向内取样的法向距离（px），整圈直边与圆角一致。 */
private const val EDGE_SAMPLE_MARGIN = 2f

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
