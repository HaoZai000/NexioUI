package com.haooz.nexioui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.haooz.nexioui.navigationback.rememberNavigationBack
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import com.haooz.nexioui.window.toShape
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 展开曲线（先快后慢）；位移另用更陡的一条，让卡片先到位。 */
private val OpenEase = OobeQuartOutEasing
private val TransOpenEase = OobeFifthpowerOutEasing

/** 返回手势滑到底时，页面相对起手缩放的缩小倍数。 */
private const val PREDICTIVE_BACK_SCALE = 0.4f

/** 手势缩放的锚点横向偏移（占屏宽比例），朝滑动来向的反面偏。 */
private const val PREDICTIVE_ANCHOR_SHIFT = 1.0f

/** 滑动起始边缘，取值与 `navigationevent` 的 `EDGE_*` 一致。 */
private const val EDGE_LEFT = 0
private const val EDGE_RIGHT = 1
private const val EDGE_NONE = 2

/** 收起弹簧；纵向另开一条更软的，让位移先落地。 */
private const val EXIT_SPRING_DAMPING = 0.78f
private const val EXIT_SPRING_STIFFNESS = 250f
private const val EXIT_SPRING_THRESHOLD = 0.0006f
private const val EXIT_TRANS_SPRING_DAMPING = 0.85f
private const val EXIT_TRANS_SPRING_STIFFNESS = 200f

/** 收起越界（进度 < 0）时，尺寸与裁切额外收敛的增益。 */
private const val EXIT_OVERSHOOT_SHRINK_GAIN = 0.2f
private const val EXIT_CLIP_OVERSHOOT_GAIN = 0.4f

/** 缩放贴到 1 即视为全屏；[MIN_SCALE] / [MIN_PROGRESS] 是防零尺寸、防除零的下限。 */
private const val FULL_SCALE_EPSILON = 0.999f
private const val MIN_SCALE = 0.05f
private const val MIN_PROGRESS = 0.001f

/** 圆角从胶囊过渡到屏幕圆角走完的进度。 */
private const val HOLD_RADIUS_END_PROGRESS = 0.7f

/** 内容 / 快照透明度的分担区间：快照先退、内容后起。 */
private const val SNAPSHOT_ALPHA_STEPS = 3f
private const val CONTENT_ALPHA_START = 0.1f
private const val CONTENT_ALPHA_SPAN = 0.5f

/** 纵向跟手的阻尼与饱和：位移越大越钝，避免页面被甩出屏。 */
private const val FOLLOW_Y_DAMPING = 0.65f
private const val FOLLOW_Y_RANGE = 0.25f
private const val FOLLOW_Y_SOFTEN = 6.5f

/** 段锁胶囊（hold = true）锁到多大进度：展开 0.16、收起 0.2。 */
const val HoldOpenDefault = 0.16f
const val HoldExitDefault = 0.2f

/** 展开时长；位移略快于缩放。 */
const val MORPH_OPEN_MILLIS = 570
const val MORPH_OPEN_TRANS_MILLIS = 510

/** 收起时背景模糊消退时长。 */
const val MORPH_EXIT_BLUR_MILLIS = 320

/** 手势提交后，手势进度与缩放锚点放开的时长。 */
const val MORPH_GESTURE_RELEASE_MILLIS = 140

/** 背景快照的收缩比例，1 为不缩。 */
const val MORPH_BACKGROUND_SHRINK = 0.9f

/** 背景快照缩放的展开 / 收起时长（比页面慢一拍，形成错峰）。 */
const val MORPH_BACKGROUND_SCALE_OPEN_MILLIS = 750
const val MORPH_BACKGROUND_SCALE_EXIT_MILLIS = 520

/** 背景压暗峰值（深色模式）：黑幕 alpha = 展开进度 × 该值。 */
const val MORPH_BACKGROUND_DIM = 0.5f

/** 浅色模式的背景压暗峰值，比深色弱。 */
const val MORPH_BACKGROUND_DIM_LIGHT = 0.45f

/** 浅色模式下非全屏形变（卡片/浮层类）的背景压暗峰值。 */
const val MORPH_BACKGROUND_DIM_LIGHT_CARD = 0.32f

/** 按深浅模式换算压暗 alpha：深色保持原值，浅色按比例减弱到 [lightMax]。 */
fun Float.morphDimAlpha(isDark: Boolean, lightMax: Float = MORPH_BACKGROUND_DIM_LIGHT): Float =
    if (isDark) this else this * (lightMax / MORPH_BACKGROUND_DIM)

/** 预测性返回拖动时背景回弹的比例：只跟手一半。 */
private const val PREDICTIVE_BACKGROUND_FOLLOW = 0.5f

/** 按宿主速率换算时长，`speed` 越大越快。 */
private fun morphMillis(base: Int, speed: Float): Int =
    (base / speed.coerceAtLeast(0.1f)).roundToInt().coerceAtLeast(1)

/** 跟手曲线的刹车起点：前 80% 线性跟手，之后指数收敛到底。 */
private const val MORPH_DRAG_TAIL = 0.8f

/** 刹车曲线在终点的取值，用来把推到底归一化到 1。 */
private const val MORPH_DRAG_TAIL_END = 0.9264f

/** 反解查表的采样段数：32 段在 1200px 屏上误差 < 1px。 */
private const val MORPH_DRAG_SAMPLES = 32

private fun anchorShift(edge: Int): Float = when (edge) {
    EDGE_LEFT -> PREDICTIVE_ANCHOR_SHIFT
    EDGE_RIGHT -> -PREDICTIVE_ANCHOR_SHIFT
    else -> 0f
}

/** 跟手采样与实际绘制共用同一条左缘轨迹。 */
private fun interruptedAnchorX(
    screenWidth: Float,
    frozenScale: Float,
    startLeft: Float,
    normalX: Float,
    shift: Float,
    gesture: Float,
    scale: Float,
    closeFade: Float = Float.NaN,
): Float {
    val remain = if (closeFade.isNaN()) {
        ((1f - scale) / (1f - frozenScale).coerceAtLeast(MIN_PROGRESS)).coerceIn(0f, 1f)
    } else {
        closeFade
    }
    val fullScale = 1f + (PREDICTIVE_BACK_SCALE - 1f) * gesture
    val referenceLeft = (0.5f + shift * gesture) * screenWidth * (1f - fullScale)
    val left = startLeft * (1f - gesture) + referenceLeft * frozenScale
    val anchor = (left - normalX) / (screenWidth * (1f - scale)).coerceAtLeast(1f)
    return anchor * remain + 0.5f * (1f - remain)
}

/** 只按起手几何采样一次页面中心轨迹（几何不变可直接复用），拖动时按位移反查手势参数。 */
private fun morphDragCurve(
    screenWidth: Float,
    frozenScale: Float,
    startLeft: Float,
    shift: Float,
): Easing {
    if (shift == 0f || screenWidth <= 0f) return LinearEasing
    val normalX = startLeft - 0.5f * screenWidth * (1f - frozenScale)
    fun centerAt(g: Float): Float {
        val scale = frozenScale * (1f - (1f - PREDICTIVE_BACK_SCALE) * g)
        val anchor = interruptedAnchorX(screenWidth, frozenScale, startLeft, normalX, shift, g, scale)
        val left = anchor * screenWidth * (1f - scale) + normalX
        return left + 0.5f * scale * screenWidth
    }

    val origin = centerAt(0f)
    val total = centerAt(1f) - origin
    val distance = abs(total)
    if (distance < 1f) return LinearEasing
    val dir = if (total < 0f) -1f else 1f
    val n = MORPH_DRAG_SAMPLES
    val pos = FloatArray(n + 1)
    for (i in 1 until n) {
        val offset = (centerAt(i / n.toFloat()) - origin) * dir
        pos[i] = maxOf(pos[i - 1], offset)
    }
    pos[n] = maxOf(pos[n - 1], distance)

    return Easing { progress ->
        val t = progress.coerceIn(0f, 1f)
        val tail = 1f - MORPH_DRAG_TAIL
        val fade = if (t <= MORPH_DRAG_TAIL) t else
            MORPH_DRAG_TAIL + tail * (1f - exp(-(t - MORPH_DRAG_TAIL) / tail))
        val target = fade / MORPH_DRAG_TAIL_END * distance
        var lo = 0
        var hi = n
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (pos[mid] <= target) lo = mid else hi = mid
        }
        val span = pos[hi] - pos[lo]
        val frac = if (span < 1e-4f) 0f else ((target - pos[lo]) / span).coerceIn(0f, 1f)
        (lo + frac) / n
    }
}

/** 缩放解：等宽面板反解不出宽差，跟手时用两条进度的差表示额外缩放。 */
internal fun morphScale(cardRatio: Float, scaleProgress: Float, openProgress: Float = scaleProgress): Float =
    if (cardRatio >= FULL_SCALE_EPSILON) {
        cardRatio + (1f - cardRatio) * openProgress + (scaleProgress - openProgress)
    } else {
        cardRatio + (1f - cardRatio) * scaleProgress
    }

/** 与 [morphScale] 配对：把手势终点的实际缩放换回动画进度。 */
private fun morphDragTarget(cardRatio: Float, baseProgress: Float, baseScale: Float): Float {
    val target = baseScale * PREDICTIVE_BACK_SCALE
    return if (cardRatio >= FULL_SCALE_EPSILON) {
        baseProgress + (target - baseScale)
    } else {
        (target - cardRatio) / (1f - cardRatio)
    }
}

/** 卡片 → 全屏形变的一帧状态，由 [rememberMorphTransition] 逐帧产出。 */
data class MorphAnimState(
    val bgAlpha: Float,
    val snapshotAlpha: Float,
    val contentAlpha: Float,
    val translationX: Float,
    val translationY: Float,
    val scale: Float,
    val clipBottom: Float,
    val progress: Float,
    val gesture: Float,
    val anchorX: Float,
    val hold: Float = 0f,
    val midOpen: Boolean = false,
    val midOpenFade: Float = 0f,
    val shapeScale: Float = 1f,
)

/** 求解一帧所需的全部输入（纯数据）。 */
internal data class MorphFrame(
    val cardLeft: Float,
    val cardTop: Float,
    val cardWidth: Float,
    val cardHeight: Float,
    val screenWidth: Float,
    val screenHeight: Float,
    val embedded: Boolean,
    val progress: Float,
    val transY: Float,
    val scaleProgress: Float,
    val gesture: Float,
    val gestureScaleBase: Float,
    val midOpen: Boolean,
    val midOpenProgress: Float,
    val gestureActive: Boolean,
    val releaseGesture: Float = 1f,
    val closeFromGesture: Boolean,
    val closing: Boolean,
    val openHold: Float,
    val exitHold: Float,
    val edge: Int,
    val followYRaw: Float,
    val holdAnchorX: Float = Float.NaN,
    val holdClipGap: Float = Float.NaN,
    val holdLeftX: Float = Float.NaN,
    val holdTopY: Float = Float.NaN,
    val holdTransY: Float = Float.NaN,
)

/** 可见高度：按进度从源卡片高长到屏幕高。 */
private fun visualHeightAt(
    sp: Float,
    cardHeight: Float,
    screenHeight: Float,
): Float = cardHeight + (screenHeight - cardHeight) * sp

/** 锚点外推的开启程度：起手帧为 0、掉一点缩放到 1；从全屏起手恒为 1。 */
private fun gestureAnchorFade(scale: Float, frozenScale: Float): Float =
    if (frozenScale >= 1f - MIN_PROGRESS) {
        1f
    } else {
        ((frozenScale - scale) / (1f - frozenScale)).coerceIn(0f, 1f)
    }

/** 把 [MorphFrame] 解成一帧 [MorphAnimState]；纯函数，不读任何外部状态。 */
internal fun solveMorphFrame(frame: MorphFrame): MorphAnimState = with(frame) {
    if (!(cardWidth > 0f && cardHeight > 0f && screenWidth > 0f)) {
        return@with MorphAnimState(0f, 0f, 1f, 0f, 0f, 1f, screenHeight, 1f, 0f, 0.5f)
    }

    val p = progress
    val bgAlpha = if (embedded) {
        0f
    } else {
        (p * MORPH_BACKGROUND_DIM).coerceIn(0f, MORPH_BACKGROUND_DIM)
    }
    val snapshotAlpha = (1f - p * SNAPSHOT_ALPHA_STEPS).coerceIn(0f, 1f)
    val contentAlpha = ((p - CONTENT_ALPHA_START) / CONTENT_ALPHA_SPAN).coerceIn(0f, 1f)

    val hold = (if (closing && !midOpen) exitHold else openHold)
        .coerceIn(0f, HOLD_RADIUS_END_PROGRESS)

    val cardRatio = cardWidth / screenWidth
    val sizeP = p + if (p < 0f) -p * EXIT_OVERSHOOT_SHRINK_GAIN else 0f
    val scaleRaw = morphScale(cardRatio, scaleProgress, p)
    val scale = (
        if (p < 0f && scaleRaw < cardRatio) {
            cardRatio - (cardRatio - scaleRaw) * EXIT_OVERSHOOT_SHRINK_GAIN
        } else {
            scaleRaw
        }
        ).coerceAtLeast(MIN_SCALE)

    val frozenScale = morphScale(cardRatio, gestureScaleBase, midOpenProgress)
    val midOpenFade = if (midOpen) {
        minOf(
            p / midOpenProgress,
            (1f - p) / (1f - midOpenProgress).coerceAtLeast(MIN_PROGRESS),
        ).coerceIn(0f, 1f)
    } else {
        0f
    }
    val commitFade = if (midOpen && closing) {
        (p / midOpenProgress.coerceAtLeast(MIN_PROGRESS)).coerceAtMost(1f)
    } else {
        midOpenFade
    }
    val commitFadeY = if (midOpen && closing && holdTransY > 0.1f) {
        (transY / holdTransY).coerceAtMost(1f)
    } else {
        commitFade
    }
    val shapeScale = frozenScale * midOpenFade + scale * (1f - midOpenFade)

    fun heightAt(sp: Float): Float = visualHeightAt(sp, cardHeight, screenHeight)
    // 裁切不过冲：保持段开着时，进度冲过 0 也不把可见高度压到源卡片之下。
    val visualHeight = heightAt(if (hold > 0f) p.coerceAtLeast(0f) else sizeP)
    val clipHeight = if (hold > 0f) visualHeight else if (p < 0f) {
        heightAt(p * EXIT_CLIP_OVERSHOOT_GAIN)
    } else {
        visualHeight
    }

    val normalX = (cardLeft + cardWidth / 2f - screenWidth / 2f) * (1f - p)
    val translationX = when {
        midOpen && closing && !holdLeftX.isNaN() ->
            cardLeft + (holdLeftX - cardLeft) * commitFade -
                0.5f * screenWidth * (1f - scale)
        midOpen || closeFromGesture -> normalX
        else -> normalX * (1f - gesture)
    }

    val cardCenterY = cardTop + cardHeight / 2f
    val screenCenterY = screenHeight / 2f
    val targetCenterY = cardCenterY + (screenCenterY - cardCenterY) * transY
    val openScale = morphScale(cardRatio, p)
    val anchorScale = if (midOpen) maxOf(scale, openScale) else scale
    val normalY = targetCenterY - screenHeight / 2f * (1f - anchorScale) - visualHeight / 2f +
        if (closeFromGesture && !midOpen) p * (1f - scale) * visualHeight / 2f else 0f

    val damping = FOLLOW_Y_DAMPING * gesture
    val followRange = screenHeight * FOLLOW_Y_RANGE
    val followAtFullGesture =
        followYRaw * FOLLOW_Y_DAMPING / (1f + abs(followYRaw) / (followRange * FOLLOW_Y_SOFTEN))
    val followY = followYRaw * damping / (1f + abs(followYRaw) / (followRange * FOLLOW_Y_SOFTEN))
    val followYClose = followAtFullGesture *
        releaseGesture.coerceIn(0f, 1f) * p.coerceIn(0f, 1f)

    val translationY = when {
        midOpen && closing && !holdTopY.isNaN() ->
            cardTop + (holdTopY - cardTop) * commitFadeY -
                0.5f * screenHeight * (1f - scale)
        midOpen -> {
            val centerHold = (screenHeight - visualHeight) * (scale - shapeScale) / 2f
            normalY + centerHold + followY
        }
        gesture > 0f && !closeFromGesture -> followY
        closing && closeFromGesture -> normalY + followYClose
        else -> normalY + followY
    }

    val shift = anchorShift(edge)
    val anchorX = when {
        midOpen && closing && !holdLeftX.isNaN() -> 0.5f
        midOpen && !closing && !holdAnchorX.isNaN() -> holdAnchorX
        midOpen -> interruptedAnchorX(
            screenWidth, frozenScale, 0.5f * screenWidth * (1f - frozenScale) + normalX,
            normalX, shift, gesture, scale, closeFade = if (closing) midOpenFade else Float.NaN,
        )
        closeFromGesture && !gestureActive -> 0.5f + shift * p
        gestureActive || gesture > 0f -> 0.5f + shift * gestureAnchorFade(scale, frozenScale)
        else -> 0.5f
    }

    val frozenLayerClip = clipHeight / frozenScale.coerceAtLeast(MIN_SCALE)
    val rawClipBottom = when {
        midOpen && !closing && !holdClipGap.isNaN() -> {
            val u = ((p - midOpenProgress) / (1f - midOpenProgress).coerceAtLeast(MIN_PROGRESS))
                .coerceIn(0f, 1f)
            clipHeight - holdClipGap * (1f - u)
        }
        midOpen -> frozenLayerClip * scale * midOpenFade + clipHeight * (1f - midOpenFade)
        gestureActive -> frozenLayerClip * scale
        else -> clipHeight * scale * gesture + clipHeight * (1f - gesture)
    }

    MorphAnimState(
        bgAlpha = bgAlpha,
        snapshotAlpha = snapshotAlpha,
        contentAlpha = contentAlpha,
        translationX = translationX,
        translationY = translationY,
        scale = scale,
        clipBottom = rawClipBottom / scale,
        progress = p.coerceAtLeast(0f),
        gesture = gesture,
        anchorX = anchorX,
        hold = hold,
        midOpen = midOpen,
        midOpenFade = midOpenFade,
        shapeScale = shapeScale,
    )
}

/**
 * 页面裁切形状。宽度每次取回调的 `size`：本形状是 remember 单例，
 * 沿用旧宽度会在分屏 / 折叠 / 横竖切换后把裁切停在旧值。
 */
internal class MorphClipShape(
    private val screenCornerRadiusPx: ScreenCornerRadiiPx,
    private val startCornerRadiusPx: Float,
    private val animState: State<MorphAnimState>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val s = animState.value
        val holdEnd = s.hold.coerceIn(0f, HOLD_RADIUS_END_PROGRESS)

        val bottom = if (s.progress >= 1f && s.gesture <= 0f) {
            size.height
        } else {
            s.clipBottom.coerceIn(0f, size.height)
        }
        val targetWidth = if (s.hold > 0f) minOf(size.width, bottom) else size.width
        val capsuleRadiusPx = targetWidth * s.scale / 2f

        val radiusPx = when {
            s.gesture > 0f && !s.midOpen -> screenCornerRadiusPx
            s.progress >= 1f -> if (s.scale >= FULL_SCALE_EPSILON) {
                ScreenCornerRadiiPx.Zero
            } else {
                screenCornerRadiusPx
            }
            s.hold > 0f && s.progress <= holdEnd -> ScreenCornerRadiiPx.uniform(capsuleRadiusPx)
            s.hold > 0f -> {
                val span = (HOLD_RADIUS_END_PROGRESS - holdEnd).coerceAtLeast(MIN_PROGRESS)
                val fraction = ((s.progress - holdEnd) / span).coerceIn(0f, 1f)
                screenCornerRadiusPx.interpolateFrom(capsuleRadiusPx, fraction)
            }
            s.progress <= HOLD_RADIUS_END_PROGRESS ->
                screenCornerRadiusPx.interpolateFrom(
                    startCornerRadiusPx,
                    (s.progress / HOLD_RADIUS_END_PROGRESS).coerceIn(0f, 1f),
                )
            else -> screenCornerRadiusPx
        }

        val targetLeft = (size.width - targetWidth) / 2f
        val target = Size(targetWidth, bottom)
        if (radiusPx == ScreenCornerRadiiPx.Zero) {
            return Outline.Rectangle(Rect(Offset(targetLeft, 0f), target))
        }
        val gestureCompensate = (1f - s.gesture) / s.scale + s.gesture
        val frozenCompensate = 1f / s.shapeScale
        val compensate = frozenCompensate * s.midOpenFade + gestureCompensate * (1f - s.midOpenFade)
        val outline = radiusPx.scaled(compensate).toShape(density)
            .createOutline(target, layoutDirection, density)
        if (targetLeft == 0f) return outline
        return Outline.Generic(Path().apply {
            addOutline(outline)
            translate(Offset(targetLeft, 0f))
        })
    }
}

/** 形变控制器：宿主读 [state] / [clipShape] 绘制页面，[close] 播退出。 */
class MorphTransition internal constructor(
    val state: State<MorphAnimState>,
    val clipShape: Shape,
    val animating: State<Boolean>,
    /** 背景缩放：1f 为原尺寸，展开到底为 [MORPH_BACKGROUND_SHRINK]。 */
    val backgroundScale: State<Float> = mutableStateOf(1f),
    /** 背景模糊进度 0..1，宿主自行乘最大模糊值；拖动中不变。 */
    val backgroundBlur: State<Float> = mutableStateOf(0f),
    /** 未与其他并行形变聚合前的自身背景进度，供协调器区分「其他会话」用。 */
    internal val rawBackgroundScale: State<Float> = backgroundScale,
    internal val rawBackgroundBlur: State<Float> = backgroundBlur,
    /** 当前层序：越大越靠上，用于 morphPage / 宿主外层的 zIndex 及重新交互后的上层压暗判定。 */
    val layerOrder: State<Long> = mutableLongStateOf(0L),
    /** 当前实际使用的源卡缩放：调用方 sourceScale 与其他并行形变背景缩放的合并结果。 */
    val sourceScale: State<Float> = mutableStateOf(1f),
    private val boundsProvider: () -> Rect = { Rect.Zero },
    private val onClose: (onBeforeFinish: (() -> Unit)?) -> Unit,
    private val onReopen: () -> Unit = {},
    private val canReopenProvider: () -> Boolean = { false },
    private val aboveBackdropBlurProvider: () -> Float = { 0f },
    private val aboveBackdropDimProvider: () -> Float = { 0f },
) {
    /** 并行协调器等宿主监听反向续开，不需要页面调用方额外转发。 */
    internal var reopenListener: (() -> Unit)? = null

    /** 源卡片当前矩形（px），收起落点。 */
    val cardBounds: Rect get() = boundsProvider()
    /** 当前正处于可被打断反向续开的退出动画中。 */
    val canReopen: Boolean get() = canReopenProvider()
    /** 画在自身之上的并行形变模糊进度（绘制期调用）。 */
    internal fun aboveBackdropBlur(): Float = aboveBackdropBlurProvider()
    /** 画在自身之上的并行形变压暗 alpha（绘制期调用）。 */
    internal fun aboveBackdropDim(): Float = aboveBackdropDimProvider()
    fun close(onBeforeFinish: (() -> Unit)? = null) = onClose(onBeforeFinish)
    /** 退出动画被源卡点击等打断：从当前位置反向播回全屏，并把层序提到最上。 */
    fun reopen() {
        if (!canReopen) return
        onReopen()
        reopenListener?.invoke()
    }
}

/**
 * 记住一套「卡片 ⇄ 全屏」形变。
 *
 * @param cardLeft / cardTop / cardWidth / cardHeight 源卡片矩形（px）；宽高为 0 不播形变
 * @param screenWidth / screenHeight 屏幕尺寸（px），形变坐标系的基准
 * @param screenCornerRadius 屏幕物理圆角
 * @param startCornerRadiusDp 源卡片圆角（dp）
 * @param onBackStart 开始收起时立即回调（宿主借此藏栏、禁入口）
 * @param onBack 收起动画结束后回调
 * @param interceptBack 返回被拦截时调用，返回 true 表示已自行处理
 * @param embedded 内嵌模式（平板右栏）：直接到全屏静态态，不播形变、不拦返回
 * @param autoStart 为 false 时先停在起点，由调用方放行，避免动画首帧空洞
 * @param autoStartSignal 可选的一次性放行信号（如 `{ session.started }`）：在协程里收集，
 *   不在组合期读其状态，状态变为 true 后立即放行展开（不再额外等一帧）。非空时忽略 [autoStart]，
 *   适合宿主状态高频变化、不希望放行动画触发整页重组的场景。
 * @param predictiveBackEnabled 是否启用预测性返回（绘制期读取）
 * @param speed 时长速率倍率，1 为全屏页基准
 * @param hold / openHold / exitHold 段锁胶囊：展开与收起各锁到多大进度
 * @param sourceScale 源卡片在当前屏幕上的显示缩放（围绕屏幕中心，1 为原始页面坐标）。
 *   并行形变时页面从「已被其他会话缩放过的背景」上起飞或落回，用它让起点/落点对齐背景里的源卡。
 */
@Composable
fun rememberMorphTransition(
    cardLeft: Float,
    cardTop: Float,
    cardWidth: Float,
    cardHeight: Float,
    screenWidth: Float,
    screenHeight: Float,
    screenCornerRadius: ScreenCornerRadiiPx,
    startCornerRadiusDp: Float,
    onBackStart: () -> Unit,
    onBack: () -> Unit,
    /** 退出动画被反向续开时立即回调（宿主据此撤回退出意图，与 [onBackStart] 对称）。 */
    onReopen: () -> Unit = {},
    interceptBack: () -> Boolean = { false },
    embedded: Boolean = false,
    autoStart: Boolean = true,
    autoStartSignal: (() -> Boolean)? = null,
    predictiveBackEnabled: () -> Boolean = { true },
    speed: Float = 1f,
    hold: Boolean = false,
    openHold: Float = HoldOpenDefault,
    exitHold: Float = HoldExitDefault,
    sourceScale: () -> Float = { 1f },
    /** 本次形变的源卡片 id：动画期间只隐藏这些源卡。 */
    sourceIds: Set<Any> = emptySet(),
    /** 源卡片实时矩形（px，与 [cardLeft] 等同坐标系）；底层页面滚动时用它在绘制期更新起落点。 */
    sourceBounds: (() -> Rect?)? = null,
): MorphTransition {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val hasCardBounds = cardWidth > 0f && cardHeight > 0f && screenWidth > 0f
    val openMillis = morphMillis(MORPH_OPEN_MILLIS, speed)
    val openTransMillis = morphMillis(MORPH_OPEN_TRANS_MILLIS, speed)
    val releaseMillis = morphMillis(MORPH_GESTURE_RELEASE_MILLIS, speed)

    val initial = if (embedded) 1f else 0f
    val animProgress = remember { Animatable(initial) }
    val animTransY = remember { Animatable(initial) }
    val scaleProgress = remember { Animatable(initial) }
    val gestureProgress = remember { Animatable(0f) }

    // 背景模糊/缩放由 morph 自己驱动，宿主只读值：开、关、续开、打断都在这里对齐；
    // 各段时长沿用原来的错峰（缩放 750/520、模糊 570/320）。
    val backgroundScaleProgress = remember { Animatable(if (embedded) 1f else 0f) }
    val backgroundBlurProgress = remember { Animatable(if (embedded) 1f else 0f) }

    /** 手势起手时的缩放进度：既是跟手缩放的起点，也是冻结几何（裁切/锚点）的基准。 */
    var gestureScaleBase by remember { mutableFloatStateOf(1f) }

    var gestureMidOpen by remember { mutableStateOf(false) }
    var gestureSkipped by remember { mutableStateOf(false) }
    var gestureMidOpenProgress by remember { mutableFloatStateOf(1f) }
    var gestureActive by remember { mutableStateOf(false) }
    var closeFromGesture by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var gestureEdge by remember { mutableIntStateOf(EDGE_NONE) }
    val animatingState = remember { mutableStateOf(false) }
    // 退出：收起途中被点回时整段取消，否则两条协程会抢同一批 Animatable。
    var closeJob by remember { mutableStateOf<Job?>(null) }
    // 续开段标记：重复点击不该把它重启一遍。
    var reopening by remember { mutableStateOf(false) }
    val followYRawHolder = remember { floatArrayOf(0f) }
    val gestureAnchorHolder = remember { floatArrayOf(0.5f) }
    val gestureClipGapHolder = remember { floatArrayOf(0f) }
    val gestureLeftHolder = remember { floatArrayOf(Float.NaN) }
    val gestureTopHolder = remember { floatArrayOf(Float.NaN) }
    val gestureTransYHolder = remember { floatArrayOf(Float.NaN) }
    var holdAnchor by remember { mutableStateOf(false) }
    var releaseGesture by remember { mutableFloatStateOf(1f) }
    /** 跟手拖动叠在背景缩放上的抬升量（0.5 × 手势进度），单独存放以便折进背景进度时不动页面手势。 */
    var backgroundFollow by remember { mutableFloatStateOf(0f) }

    val startCornerRadiusPx = startCornerRadiusDp * density.density
    val navigationBackState = rememberNavigationBack()

    // 宿主每帧都可能传来新的 lambda 与几何值，统一取最新值
    val currentOnBackStart by rememberUpdatedState(onBackStart)
    val currentOnBack by rememberUpdatedState(onBack)
    val currentOnReopen by rememberUpdatedState(onReopen)
    val currentInterceptBack by rememberUpdatedState(interceptBack)
    val currentPredictiveBackEnabled by rememberUpdatedState(predictiveBackEnabled)
    val cardLeftState = rememberUpdatedState(cardLeft)
    val cardTopState = rememberUpdatedState(cardTop)
    val cardWidthState = rememberUpdatedState(cardWidth)
    val cardHeightState = rememberUpdatedState(cardHeight)
    val sourceScaleState = rememberUpdatedState(sourceScale)
    val sourceBoundsState = rememberUpdatedState(sourceBounds)
    val screenWidthState = rememberUpdatedState(screenWidth)
    val screenHeightState = rememberUpdatedState(screenHeight)
    val embeddedState = rememberUpdatedState(embedded)
    val holdState = rememberUpdatedState(hold)
    val openHoldState = rememberUpdatedState(openHold)
    val exitHoldState = rememberUpdatedState(exitHold)
    val autoStartSignalState = rememberUpdatedState(autoStartSignal)
    // 并行组会实时算出「其他形变把共享背景缩了多少」，源卡落点/起点必须跟着它走。
    // 先在 holder 里占位，等 participant 建好后再回填 derived state，避免几何求解读组合期快照。
    val effectiveSourceScaleHolder = remember { arrayOfNulls<State<Float>>(1) }
    fun currentSourceScale(): Float =
        (effectiveSourceScaleHolder[0]?.value ?: sourceScaleState.value()).coerceIn(0.01f, 1f)

    // 回弹全屏：新手势接手时取消，免旧协程收尾时清掉新锚点。
    var settleJob by remember { mutableStateOf<Job?>(null) }

    // 交接残差收尾：连续交接时取消上一段，免两条协程同时写权重。
    var handoffJob by remember { mutableStateOf<Job?>(null) }

    /**
     * 几何交接残差：换解（收起→续开、续开→手势 / 收起）时，记下上一帧画面的
     * 位置、底部裁切、形态，下一帧按差值补齐，再用一段短动画收掉。
     */
    val handoffPending = remember { booleanArrayOf(false) }
    val handoffFrom = remember { floatArrayOf(0f, 0f, 0f, 0f) }
    val handoffDelta = remember { floatArrayOf(0f, 0f, 0f, 0f) }
    var handoffWeight by remember { mutableFloatStateOf(0f) }

    suspend fun foldBackgroundFollow() {
        val lift = backgroundFollow
        if (lift <= 0f) return
        backgroundFollow = 0f
        backgroundScaleProgress.snapTo(
            (backgroundScaleProgress.value - lift).coerceIn(0f, 1f)
        )
    }

    /** 手势取消或返回被拦截：回弹全屏、放开锚点，补完被冻结的展开动画。 */
    fun settleBack() {
        if (closing) {
            if (!reopening) return
            reopening = false
            closing = false
            animatingState.value = false
        }
        settleJob?.cancel()
        gestureActive = false
        gestureSkipped = false
        holdAnchor = gestureMidOpen
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            coroutineScope {
                foldBackgroundFollow()
                if (animProgress.value < 1f - MIN_PROGRESS) {
                    val spec = resumeTween(animProgress.value, openMillis, OpenEase)
                    launch { animProgress.animateTo(1f, spec) }
                }
                if (animTransY.value < 1f - MIN_PROGRESS) {
                    val spec = resumeTween(animTransY.value, openTransMillis, TransOpenEase)
                    launch { animTransY.animateTo(1f, spec) }
                }
                val scaleSpec = resumeTween(scaleProgress.value, openMillis, OpenEase)
                if (gestureProgress.value > 0f || scaleProgress.value < 1f) {
                    launch { scaleProgress.animateTo(1f, scaleSpec) }
                }
                launch { gestureProgress.animateTo(0f, scaleSpec) }
                if (backgroundScaleProgress.value < 1f) {
                    launch {
                        backgroundScaleProgress.animateTo(
                            1f,
                            resumeTween(
                                backgroundScaleProgress.value,
                                morphMillis(MORPH_BACKGROUND_SCALE_OPEN_MILLIS, speed),
                                OobeQuartOutEasing,
                            ),
                        )
                    }
                }
                if (backgroundBlurProgress.value < 1f) {
                    launch {
                        backgroundBlurProgress.animateTo(
                            1f,
                            resumeTween(
                                backgroundBlurProgress.value,
                                morphMillis(MORPH_OPEN_MILLIS, speed),
                                OobeQuartOutEasing,
                            ),
                        )
                    }
                }
            }
            gestureMidOpen = false
            holdAnchor = false
        }
    }

    /** 标记一次几何交接：下一帧按新几何求出各分量后补齐差值，再按 [durationMillis] 收掉。 */
    fun startHandoff(durationMillis: Int = releaseMillis, easing: Easing = LinearEasing) {
        // 上一段没收完又换几何：取消它，权重只由最新一段驱动，否则两条曲线轮流写同一个值。
        handoffJob?.cancel()
        handoffPending[0] = true
        handoffWeight = 1f
        handoffJob = scope.launch {
            animate(1f, 0f, animationSpec = tween(durationMillis, easing = easing)) { v, _ ->
                handoffWeight = v
            }
            handoffJob = null
        }
    }

    /** 播放退出形变；[onBeforeFinish] 在动画播完、`onBack` 之前调用。 */
    fun playClose(onBeforeFinish: (() -> Unit)?) {
        if (!hasCardBounds) {
            currentOnBackStart()
            onBeforeFinish?.invoke()
            currentOnBack()
            return
        }
        // 续开途中允许再按返回：直接接着收起，不必等它播完。
        val wasReopening = reopening
        if (animatingState.value && !wasReopening) return
        val fromGesture = gestureActive
        releaseGesture = if (fromGesture) gestureProgress.value.coerceIn(0f, 1f) else 1f
        settleJob?.cancel()
        animatingState.value = true
        gestureActive = false
        gestureSkipped = false
        closing = true
        reopening = false
        closeFromGesture = fromGesture
        if (!fromGesture) {
            // 这次没走手势：别把上一次手势留下的落点/进度当成起点，否则一开始就会偏。
            gestureLeftHolder[0] = Float.NaN
            gestureTopHolder[0] = Float.NaN
        }
        if (wasReopening || !fromGesture) startHandoff()
        currentOnBackStart()

        val exitMark = TimeSource.Monotonic.markNow()
        val exitSpec = spring(
            dampingRatio = EXIT_SPRING_DAMPING,
            stiffness = EXIT_SPRING_STIFFNESS * speed * speed,
            visibilityThreshold = EXIT_SPRING_THRESHOLD,
        )
        val exitTransSpec = spring(
            dampingRatio = EXIT_TRANS_SPRING_DAMPING,
            stiffness = EXIT_TRANS_SPRING_STIFFNESS * speed * speed,
            visibilityThreshold = EXIT_SPRING_THRESHOLD,
        )
        closeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            foldBackgroundFollow()
            // 普通收起不带手势残量；手势提交保留 gestureProgress，让 140ms 松手补间把圆角/跟手偏移平滑收回。
            if (!fromGesture && gestureProgress.value > 0f) gestureProgress.snapTo(0f)
            coroutineScope {
                launch { gestureProgress.animateTo(0f, tween(releaseMillis)) }
                launch {
                    backgroundScaleProgress.animateTo(
                        0f,
                        tween(
                            morphMillis(MORPH_BACKGROUND_SCALE_EXIT_MILLIS, speed),
                            easing = OobeCubicOutEasing,
                        ),
                    )
                }
                launch {
                    backgroundBlurProgress.animateTo(
                        0f,
                        tween(morphMillis(MORPH_EXIT_BLUR_MILLIS, speed), easing = OobeCubicOutEasing),
                    )
                }
                launch { scaleProgress.animateTo(0f, exitSpec) }
                launch { animProgress.animateTo(0f, exitSpec) }
                launch { animTransY.animateTo(0f, exitTransSpec) }
            }
            val backgroundTotal = morphMillis(MORPH_BACKGROUND_SCALE_EXIT_MILLIS, speed)
            val backgroundTail = backgroundTotal - exitMark.elapsedNow().inWholeMilliseconds
            if (backgroundTail > 0) delay(backgroundTail.milliseconds)
            gestureMidOpen = false
            onBeforeFinish?.invoke()
            // 收完必须放开 animating，否则下一次 autoStart 会被这里的守卫永久挡掉。
            animatingState.value = false
            closing = false
            closeJob = null
            currentOnBack()
        }
    }

    // 只依赖起手基线和几何，不读逐帧变化的 gestureProgress / scaleProgress。
    val dragCurve by remember {
        derivedStateOf {
            val width = screenWidthState.value
            if (width <= 0f) return@derivedStateOf LinearEasing
            val f = currentSourceScale()
            val sourceWidth = cardWidthState.value * f
            val sourceCenterX = width * 0.5f + (cardLeftState.value + cardWidthState.value / 2f - width * 0.5f) * f
            val frozen = morphScale(sourceWidth / width, gestureScaleBase, gestureMidOpenProgress)
            val normalX = (sourceCenterX - width / 2f) * (1f - gestureMidOpenProgress)
            val startLeft = 0.5f * width * (1f - frozen) + normalX
            morphDragCurve(width, frozen, startLeft, anchorShift(gestureEdge))
        }
    }

    /** 处理一帧返回手势进度：起手时记录基线，之后只跟手更新缩放与手势进度。 */
    suspend fun onGestureProgress(progress: Float) {
        if (progress <= 0f || embeddedState.value) {
            gestureSkipped = false
            return
        }
        // 续开途中允许预测性返回再把它打断；正在收起（playClose）时仍然挡掉。
        if (!hasCardBounds) return
        if (animatingState.value && !reopening) return
        if (!currentPredictiveBackEnabled()) return
        if (gestureSkipped) return

        if (!gestureActive && animProgress.value <= 0f && animTransY.value <= 0f &&
            !animProgress.isRunning && !animTransY.isRunning
        ) {
            gestureSkipped = true
            return
        }

        if (!gestureActive) {
            val wasReopening = reopening
            settleJob?.cancel()
            if (wasReopening) {
                // 续开被手势打断：交接收在上面那一帧，这里按正常起手重新取基线。
                reopening = false
                closing = false
                closeFromGesture = false
                animatingState.value = false
                startHandoff()
            }
            followYRawHolder[0] = 0f
            holdAnchor = false
            // 基线一律取当前缩放进度：跟手起点、冻结几何（frozenScale）、拖动终点换算共用它。
            // 续开被打断时也不能沿用旧基线，否则 frozenScale 与当前 scale 对不上，
            // 底部裁切和圆角补偿会在起手帧跳一下。
            gestureScaleBase = scaleProgress.value
            gestureMidOpen = animProgress.value < FULL_SCALE_EPSILON ||
                animTransY.value < FULL_SCALE_EPSILON
            gestureMidOpenProgress = animProgress.value.coerceAtLeast(MIN_PROGRESS)
            animProgress.stop()
            animTransY.stop()
            backgroundScaleProgress.stop()
            backgroundBlurProgress.stop()
            gestureEdge = navigationBackState.backSwipeEdge()
        }
        gestureActive = true
        val width = screenWidthState.value
        val f = currentSourceScale()
        val cardRatio = if (width > 0f) cardWidthState.value * f / width else 0f
        val baseScale = morphScale(cardRatio, gestureScaleBase, gestureMidOpenProgress)
        val drag = if (gestureMidOpen) dragCurve.transform(progress) else progress
        gestureProgress.snapTo(drag)
        backgroundFollow = PREDICTIVE_BACKGROUND_FOLLOW * drag

        val targetSp = morphDragTarget(cardRatio, gestureScaleBase, baseScale)
        scaleProgress.snapTo(gestureScaleBase + (targetSp - gestureScaleBase) * drag)
    }

    /** 收起播到一半被点回：取消退出，展开动画从当前位置接着播。 */
    fun reopen() {
        if (!closing || reopening) return
        reopening = true
        closeJob?.cancel()
        closeJob = null
        settleJob?.cancel()
        gestureActive = false
        gestureSkipped = false
        holdAnchor = false
        currentOnReopen()
        val remainMillis = resumeOnCurve(animProgress.value, openMillis, OpenEase).first
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.stop()
            gestureProgress.snapTo(0f)
            gestureEdge = EDGE_NONE
            startHandoff(remainMillis, OpenEase)
            foldBackgroundFollow()
            gestureMidOpen = false
            followYRawHolder[0] = 0f
            closing = false
            closeFromGesture = false
            coroutineScope {
                launch {
                    animProgress.animateTo(1f, resumeTween(animProgress.value, openMillis, OpenEase))
                }
                launch {
                    animTransY.animateTo(1f, resumeTween(animTransY.value, openTransMillis, TransOpenEase))
                }
                launch { scaleProgress.animateTo(1f, resumeTween(scaleProgress.value, openMillis, OpenEase)) }
                launch {
                    backgroundScaleProgress.animateTo(
                        1f,
                        resumeTween(
                            backgroundScaleProgress.value,
                            morphMillis(MORPH_BACKGROUND_SCALE_OPEN_MILLIS, speed),
                            OobeQuartOutEasing,
                        ),
                    )
                }
                launch {
                    backgroundBlurProgress.animateTo(
                        1f,
                        resumeTween(
                            backgroundBlurProgress.value,
                            morphMillis(MORPH_OPEN_MILLIS, speed),
                            OobeQuartOutEasing,
                        ),
                    )
                }
            }
            gestureMidOpen = false
            followYRawHolder[0] = 0f
            animatingState.value = false
            reopening = false
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { navigationBackState.backProgressSmoothed() }
            .collect { progress ->
                if (progress != null) onGestureProgress(progress)
            }
    }

    LaunchedEffect(autoStart, autoStartSignal == null) {
        closeFromGesture = false
        closing = false
        holdAnchor = false
        if (embedded) {
            scaleProgress.snapTo(1f)
            animProgress.snapTo(1f)
            animTransY.snapTo(1f)
            return@LaunchedEffect
        }
        if (!hasCardBounds) return@LaunchedEffect
        if (animatingState.value) return@LaunchedEffect
        val signal = autoStartSignalState.value
        if (signal != null) {
            // 待放行状态在收集器里读，不经过组合期；宿主会话放行不再触发整页重组。
            snapshotFlow { signal() }.first { it }
            if (animatingState.value) return@LaunchedEffect
            closeFromGesture = false
            closing = false
            holdAnchor = false
        } else {
            if (!autoStart) return@LaunchedEffect
            withFrameNanos { }
        }
        launch { scaleProgress.animateTo(1f, tween(openMillis, easing = OpenEase)) }
        launch { animProgress.animateTo(1f, tween(openMillis, easing = OpenEase)) }
        launch { animTransY.animateTo(1f, tween(openTransMillis, easing = TransOpenEase)) }
        launch {
            backgroundScaleProgress.animateTo(
                1f,
                tween(morphMillis(MORPH_BACKGROUND_SCALE_OPEN_MILLIS, speed), easing = OobeQuartOutEasing),
            )
        }
        launch {
            backgroundBlurProgress.animateTo(
                1f,
                tween(morphMillis(MORPH_OPEN_MILLIS, speed), easing = OobeQuartOutEasing),
            )
        }
    }

    val rawBackgroundScaleState = remember {
        derivedStateOf {
            val base = 1f + (MORPH_BACKGROUND_SHRINK - 1f) * backgroundScaleProgress.value
            // 拖动时只往回放一半，松手后自动收回，所以这里叠一个跟手量的偏移
            val lift = (1f - MORPH_BACKGROUND_SHRINK) * backgroundFollow
            (base + lift).coerceAtMost(1f)
        }
    }
    val rawBackgroundBlurState = remember { derivedStateOf { backgroundBlurProgress.value } }

    val rawAnimState = remember {
        derivedStateOf {
            val width = screenWidthState.value
            val height = screenHeightState.value
            val liveBounds = sourceBoundsState.value?.invoke()
                ?.takeIf { it.width > 0f && it.height > 0f }
            val f = currentSourceScale()
            val sourceWidth = (liveBounds?.width ?: cardWidthState.value) * f
            val sourceHeight = (liveBounds?.height ?: cardHeightState.value) * f
            val sourceLeft = width * 0.5f + ((liveBounds?.left ?: cardLeftState.value) - width * 0.5f) * f
            val sourceTop = height * 0.5f + ((liveBounds?.top ?: cardTopState.value) - height * 0.5f) * f
            val raw = if (sourceWidth > 0f && sourceHeight > 0f && width > 0f) {
                navigationBackState.backSwipeOffsetY()
            } else {
                null
            }
            if (raw != null) followYRawHolder[0] = raw
            val frame = MorphFrame(
                cardLeft = sourceLeft,
                cardTop = sourceTop,
                cardWidth = sourceWidth,
                cardHeight = sourceHeight,
                screenWidth = width,
                screenHeight = height,
                embedded = embeddedState.value,
                progress = animProgress.value,
                transY = animTransY.value,
                scaleProgress = scaleProgress.value,
                gesture = gestureProgress.value,
                gestureScaleBase = gestureScaleBase,
                midOpen = gestureMidOpen,
                midOpenProgress = gestureMidOpenProgress,
                gestureActive = gestureActive,
                releaseGesture = releaseGesture,
                closeFromGesture = closeFromGesture,
                closing = closing,
                openHold = if (holdState.value) openHoldState.value else 0f,
                exitHold = if (holdState.value) exitHoldState.value else 0f,
                edge = gestureEdge,
                followYRaw = followYRawHolder[0],
                holdAnchorX = if (holdAnchor) gestureAnchorHolder[0] else Float.NaN,
                holdClipGap = if (holdAnchor) gestureClipGapHolder[0] else Float.NaN,
                holdLeftX = if (closing) gestureLeftHolder[0] else Float.NaN,
                holdTopY = if (closing) gestureTopHolder[0] else Float.NaN,
                holdTransY = if (closing) gestureTransYHolder[0] else Float.NaN,
            )
            val solved = solveMorphFrame(frame)
            val solvedLeft = solved.translationX + width * solved.anchorX * (1f - solved.scale)
            val solvedTop = solved.translationY + 0.5f * height * (1f - solved.scale)
            if (handoffPending[0]) {
                handoffDelta[0] = handoffFrom[0] - solvedLeft
                handoffDelta[1] = handoffFrom[1] - solvedTop
                handoffDelta[2] = handoffFrom[2] - solved.clipBottom
                handoffDelta[3] = handoffFrom[3] - solved.shapeScale
                handoffPending[0] = false
            }
            val weight = handoffWeight
            val state = if (weight != 0f) {
                solved.copy(
                    translationX = solved.translationX + handoffDelta[0] * weight,
                    translationY = solved.translationY + handoffDelta[1] * weight,
                    clipBottom = solved.clipBottom + handoffDelta[2] * weight,
                    shapeScale = solved.shapeScale + handoffDelta[3] * weight,
                )
            } else {
                solved
            }
            handoffFrom[0] = state.translationX + width * state.anchorX * (1f - state.scale)
            handoffFrom[1] = state.translationY + 0.5f * height * (1f - state.scale)
            handoffFrom[2] = state.clipBottom
            handoffFrom[3] = state.shapeScale
            if (frame.gestureActive && frame.midOpen) {
                gestureAnchorHolder[0] = state.anchorX
                val win = state.clipBottom * state.scale
                gestureLeftHolder[0] =
                    state.anchorX * width * (1f - state.scale) + state.translationX
                gestureTopHolder[0] = state.translationY + 0.5f * height * (1f - state.scale)
                gestureTransYHolder[0] = frame.transY
                val cardRatio = if (width > 0f) sourceWidth / width else 0f
                val frozen = morphScale(cardRatio, gestureScaleBase, gestureMidOpenProgress)
                gestureClipGapHolder[0] =
                    win * ((frozen / state.scale.coerceAtLeast(0.01f)) - 1f).coerceAtLeast(0f)
            }
            state
        }
    }

    // 同一源排除集合里的形变自动成组：任何两个同时过渡的 morph 无需调用方拿协调器，
    // 背景缩放/模糊/压暗直接取更展开的一份；更晚开始的形变会自动压暗/模糊它下面的旧覆盖层。
    val exclusions = LocalMorphSourceExclusions.current
    val hideOwner = remember { Any() }
    val participant = remember {
        MorphParticipant(
            initialOrder = exclusions.nextParticipantOrder(),
            isActive = {
                closing || reopening ||
                    animProgress.value < 0.999f || scaleProgress.value < 0.999f ||
                    animTransY.value < 0.999f ||
                    backgroundScaleProgress.value < 0.999f ||
                    backgroundBlurProgress.value < 0.999f
            },
            rawScale = { rawBackgroundScaleState.value },
            rawBlur = { rawBackgroundBlurState.value },
            rawDim = { rawAnimState.value.bgAlpha },
        )
    }
    val effectiveSourceScaleState = remember {
        derivedStateOf {
            minOf(
                sourceScaleState.value().coerceIn(0.01f, 1f),
                exclusions.otherScale(participant),
            )
        }
    }
    effectiveSourceScaleHolder[0] = effectiveSourceScaleState
    val backgroundScaleState = remember {
        derivedStateOf {
            val raw = rawBackgroundScaleState.value
            if (participant.isActive()) exclusions.aggregateScale(participant, raw) else raw
        }
    }
    val backgroundBlurState = remember {
        derivedStateOf {
            val raw = rawBackgroundBlurState.value
            if (participant.isActive()) exclusions.aggregateBlur(participant, raw) else raw
        }
    }
    val animState = remember {
        derivedStateOf {
            val raw = rawAnimState.value
            if (participant.isActive()) {
                raw.copy(bgAlpha = exclusions.aggregateDim(participant, raw.bgAlpha))
            } else {
                raw
            }
        }
    }

    val clipShape = remember(screenCornerRadius, startCornerRadiusPx) {
        MorphClipShape(screenCornerRadius, startCornerRadiusPx, animState)
    }

    val transition = MorphTransition(
        state = animState,
        clipShape = clipShape,
        animating = animatingState,
        backgroundScale = backgroundScaleState,
        backgroundBlur = backgroundBlurState,
        rawBackgroundScale = rawBackgroundScaleState,
        rawBackgroundBlur = rawBackgroundBlurState,
        layerOrder = participant.orderState,
        sourceScale = effectiveSourceScaleState,
        boundsProvider = {
            val live = sourceBoundsState.value?.invoke()
            if (live != null && live.width > 0f && live.height > 0f) {
                live
            } else {
                Rect(
                    cardLeftState.value,
                    cardTopState.value,
                    cardLeftState.value + cardWidthState.value,
                    cardTopState.value + cardHeightState.value,
                )
            }
        },
        onClose = { playClose(it) },
        onReopen = {
            exclusions.promoteParticipant(participant)
            reopen()
        },
        canReopenProvider = { closing && !reopening },
        // 即使本页自身已落定（isActive=false），新的上层形变开始过渡时也要压暗/模糊本页。
        aboveBackdropBlurProvider = { exclusions.aboveBlur(participant) },
        aboveBackdropDimProvider = { exclusions.aboveDim(participant) },
    )
    // 并行时只有层序最高的覆盖层接管返回；否则先开但还在退出的会话会抢消费，顶层关不掉。
    navigationBackState.handler(
        enabled = !embedded && exclusions.isTopParticipant(participant),
        onBackCancelled = { settleBack() },
        onBackCompleted = {
            when {
                animatingState.value && !reopening -> Unit
                currentInterceptBack() -> settleBack()
                !hasCardBounds -> {
                    currentOnBackStart()
                    currentOnBack()
                }
                else -> playClose(null)
            }
        },
    )

    // 形变页存在期间（展开中、停留、收起动画中）源卡始终隐藏，页面销毁时才恢复
    DisposableEffect(exclusions, hideOwner, sourceIds) {
        exclusions.setHiddenSources(hideOwner, sourceIds)
        onDispose {
            exclusions.clearHiddenSources(hideOwner)
            exclusions.unregisterMorph(hideOwner)
            exclusions.unregisterParticipant(participant)
        }
    }
    // 库内自动登记：退出动画中点击源卡默认反向续开，并加入自动并行分组。
    SideEffect {
        exclusions.registerMorph(hideOwner, sourceIds, transition)
        exclusions.registerParticipant(participant)
    }
    return transition
}

/** 按当前形变状态裁剪页面内容，必须在绘制阶段调用。 */
fun Modifier.morphClip(morph: MorphTransition): Modifier = drawWithContent {
    when (val outline = morph.clipShape.createOutline(size, LayoutDirection.Ltr, this)) {
        is Outline.Rectangle -> {
            val r = outline.rect
            if (r.left <= 0f && r.top <= 0f && r.right >= size.width && r.bottom >= size.height) {
                drawContent()
            } else {
                clipRect(r.left, r.top, r.right, r.bottom) { this@drawWithContent.drawContent() }
            }
        }
        is Outline.Rounded -> clipPath(Path().apply { addRoundRect(outline.roundRect) }) {
            this@drawWithContent.drawContent()
        }
        is Outline.Generic -> clipPath(outline.path) { this@drawWithContent.drawContent() }
    }
}
