package com.haooz.nexioui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import kotlinx.coroutines.launch

/** 展开曲线：先快后慢。 */
private val OpenEase = OobeQuartOutEasing

/** 位移曲线：比缩放更陡，让卡片先到位。 */
private val TransOpenEase = OobeFifthpowerOutEasing

/** 返回手势滑到底时，页面相对起手缩放的缩小倍数。 */
private const val PREDICTIVE_BACK_SCALE = 0.4f

/** 返回手势缩放锚点的横向偏移比例，朝滑动来向的反面偏移。 */
private const val PREDICTIVE_ANCHOR_SHIFT = 1.0f

/** 滑动起始边缘，取值与 `navigationevent` 的 `EDGE_*` 一致。 */
private const val EDGE_LEFT = 0
private const val EDGE_RIGHT = 1
private const val EDGE_NONE = 2

/** 收起弹簧。 */
private const val EXIT_SPRING_DAMPING = 0.78f
private const val EXIT_SPRING_STIFFNESS = 250f
private const val EXIT_SPRING_THRESHOLD = 0.0006f

/** 收起时的纵向弹簧，比整体更软。 */
private const val EXIT_TRANS_SPRING_DAMPING = 0.85f
private const val EXIT_TRANS_SPRING_STIFFNESS = 200f

/** 收起越界阶段，尺寸跟着缩小、裁切跟着收敛的增益。 */
private const val EXIT_OVERSHOOT_SHRINK_GAIN = 0.2f
private const val EXIT_CLIP_OVERSHOOT_GAIN = 0.4f

/** 缩放达到该值即视为已回到全屏。 */
private const val FULL_SCALE_EPSILON = 0.999f

/** 缩放下限，避免退化成零尺寸。 */
private const val MIN_SCALE = 0.05f

/** 进度归一化的下限，避免冻结进度为 0 时除零。 */
private const val MIN_PROGRESS = 0.001f

/** 圆角从胶囊过渡到屏幕圆角的终点进度。 */
private const val HOLD_RADIUS_END_PROGRESS = 0.7f

/** 内容 / 快照透明度的分担区间：快照先退、内容后起。 */
private const val SNAPSHOT_ALPHA_STEPS = 3f
private const val CONTENT_ALPHA_START = 0.1f
private const val CONTENT_ALPHA_SPAN = 0.5f

/** 纵向跟手的阻尼与饱和：位移越大越钝，避免页面被甩出屏。 */
private const val FOLLOW_Y_DAMPING = 0.65f
private const val FOLLOW_Y_RANGE = 0.25f
private const val FOLLOW_Y_SOFTEN = 6.5f

/** 段锁胶囊：展开阶段锁胶囊的默认进度上限（hold = true 时生效）。 */
const val HoldOpenDefault = 0.16f
/** 段锁胶囊：收起阶段锁胶囊的默认进度上限（hold = true 时生效）。 */
const val HoldExitDefault = 0.2f
/** 页面展开时长。 */
const val MORPH_OPEN_MILLIS = 580

/** 展开时的位移时长，略快于缩放。 */
const val MORPH_OPEN_TRANS_MILLIS = 520

/** 收起时背景模糊的消退时长。 */
const val MORPH_EXIT_BLUR_MILLIS = 320

/** 返回手势提交后，手势进度与缩放锚点的放开时长。 */
const val MORPH_GESTURE_RELEASE_MILLIS = 140

/** 形变背景快照的收缩比例，1 表示不收缩。 */
const val MORPH_BACKGROUND_SHRINK = 0.9f

/** 背景快照缩放的展开时长。 */
const val MORPH_BACKGROUND_SCALE_OPEN_MILLIS = 760

/** 背景快照缩放的收起时长。 */
const val MORPH_BACKGROUND_SCALE_EXIT_MILLIS = 520

/** 背景压暗峰值：黑幕 alpha = 展开进度 × 该值。 */
const val MORPH_BACKGROUND_DIM = 0.5f

/** 按调用方速率换算时长，`speed` 大于 1 更快。 */
private fun morphMillis(base: Int, speed: Float): Int =
    (base / speed.coerceAtLeast(0.1f)).roundToInt().coerceAtLeast(1)

/** 打断展开后的跟手 */
private const val MORPH_DRAG_TAIL = 0.8f

/** 末端刹车曲线上 fade(1) 的取值，用来把推到底归一化到 1。 */
private const val MORPH_DRAG_TAIL_END = 0.9264f

/** 反解查表的采样段数：32 段在 1200px 屏上误差 < 1px。 */
private const val MORPH_DRAG_SAMPLES = 32

private fun anchorShift(edge: Int): Float = when (edge) {
    EDGE_LEFT -> PREDICTIVE_ANCHOR_SHIFT
    EDGE_RIGHT -> -PREDICTIVE_ANCHOR_SHIFT
    else -> 0f
}

/** 跟手采样和实际绘制共用同一条左缘轨迹。 */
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

/** 只在起手几何变化时采样页面中心，拖动时按距离反查手势参数。 */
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

/** 等宽面板没有可反解的宽差。两条进度平时同步，跟手时用它们的差直接表示额外缩放。 */
internal fun morphScale(cardRatio: Float, scaleProgress: Float, openProgress: Float = scaleProgress): Float =
    if (cardRatio >= FULL_SCALE_EPSILON) {
        cardRatio + (1f - cardRatio) * openProgress + (scaleProgress - openProgress)
    } else {
        cardRatio + (1f - cardRatio) * scaleProgress
    }

/** 与 [morphScale] 配对：将手势终点的实际缩放换回动画进度。 */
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

/** 求解一帧所需的全部输入 */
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

/** 可见高度：全程按进度从源卡片高过渡到屏幕高度；保持段不改尺寸，只改圆角口径。 */
private fun visualHeightAt(
    sp: Float,
    cardHeight: Float,
    screenHeight: Float,
): Float = cardHeight + (screenHeight - cardHeight) * sp

/**
 * 锚点外推的开启程度：起手那一帧（缩放还没掉）恒为 0，往下掉一点就迅速到 1。
 * 从全屏态起手（frozenScale = 1）时恒为 1，手感和以前完全一样。
 */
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
    // 只有裁切不过冲：保持段开着时，进度冲过 0 也不把可见高度压到源卡片之下。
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
    val followYClose = followAtFullGesture * p.coerceIn(0f, 1f)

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
 * 页面裁切形状。
 *
 * 宽度取每次回调的 `size`：本形状是 remember 单例，分屏、折叠屏、横竖切换后
 * 沿用旧宽度会让裁切停在旧值。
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

/** 形变控制器：宿主读 [state] / [clipShape] 绘制页面，用 [close] 播放退出形变。 */
class MorphTransition internal constructor(
    val state: State<MorphAnimState>,
    val clipShape: Shape,
    val animating: State<Boolean>,
    private val onClose: (onBeforeFinish: (() -> Unit)?) -> Unit,
) {
    fun close(onBeforeFinish: (() -> Unit)? = null) = onClose(onBeforeFinish)
}

/**
 * 记住一套「卡片 ⇄ 全屏」形变。
 *
 * @param cardLeft 源卡片左边缘（px）
 * @param cardTop 源卡片上边缘（px）
 * @param cardWidth 源卡片宽（px），为 0 不播形变
 * @param cardHeight 源卡片高（px）
 * @param screenWidth 屏幕宽（px）
 * @param screenHeight 屏幕高（px）
 * @param screenCornerRadius 屏幕物理圆角（px）
 * @param startCornerRadiusDp 源卡片圆角（dp）
 * @param onBackStart 开始收起时立即回调
 * @param onBack 收起动画结束后回调
 * @param interceptBack 返回被拦截时调用，返回 true 表示已处理
 * @param embedded 内嵌模式（平板右栏）：直接到全屏静态态，不播形变、不拦返回
 * @param autoStart 为 false 时先停在起点，由调用方放行，避免动画首帧出现空洞
 * @param predictiveBackEnabled 是否启用预测性返回（绘制期读取）
 * @param speed 时长速率倍率，1 为全屏页基准
 * @param hold 是否启用「段锁胶囊」
 * @param openHold 启用 [hold] 后，展开阶段进度不大于该值的一段锁成胶囊
 * @param exitHold 启用 [hold] 后，收起阶段进度不大于该值的一段同样锁成胶囊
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
    interceptBack: () -> Boolean = { false },
    embedded: Boolean = false,
    autoStart: Boolean = true,
    predictiveBackEnabled: () -> Boolean = { true },
    speed: Float = 1f,
    hold: Boolean = false,
    openHold: Float = HoldOpenDefault,
    exitHold: Float = HoldExitDefault,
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

    /** 手势起手时的缩放位置：打开未播完就滑返回时，从当前位置接着缩。 */
    var gestureScaleBase by remember { mutableFloatStateOf(1f) }
    var gestureMidOpen by remember { mutableStateOf(false) }
    var gestureSkipped by remember { mutableStateOf(false) }
    var gestureMidOpenProgress by remember { mutableFloatStateOf(1f) }
    var gestureActive by remember { mutableStateOf(false) }
    var closeFromGesture by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var gestureEdge by remember { mutableIntStateOf(EDGE_NONE) }
    val animatingState = remember { mutableStateOf(false) }
    val followYRawHolder = remember { floatArrayOf(0f) }
    val gestureAnchorHolder = remember { floatArrayOf(0.5f) }
    val gestureClipGapHolder = remember { floatArrayOf(0f) }
    val gestureLeftHolder = remember { floatArrayOf(Float.NaN) }
    val gestureTopHolder = remember { floatArrayOf(Float.NaN) }
    val gestureTransYHolder = remember { floatArrayOf(Float.NaN) }
    var holdAnchor by remember { mutableStateOf(false) }

    val startCornerRadiusPx = startCornerRadiusDp * density.density
    val navigationBackState = rememberNavigationBack()

    // 宿主每帧都可能传来新的 lambda 与几何值，统一取最新值
    val currentOnBackStart by rememberUpdatedState(onBackStart)
    val currentOnBack by rememberUpdatedState(onBack)
    val currentInterceptBack by rememberUpdatedState(interceptBack)
    val currentPredictiveBackEnabled by rememberUpdatedState(predictiveBackEnabled)
    val cardLeftState = rememberUpdatedState(cardLeft)
    val cardTopState = rememberUpdatedState(cardTop)
    val cardWidthState = rememberUpdatedState(cardWidth)
    val cardHeightState = rememberUpdatedState(cardHeight)
    val screenWidthState = rememberUpdatedState(screenWidth)
    val screenHeightState = rememberUpdatedState(screenHeight)
    val embeddedState = rememberUpdatedState(embedded)
    val holdState = rememberUpdatedState(hold)
    val openHoldState = rememberUpdatedState(openHold)
    val exitHoldState = rememberUpdatedState(exitHold)

    // 再次接手时取消整段回弹，不能让旧协程在收尾时清掉新手势的锚点。
    var settleJob by remember { mutableStateOf<Job?>(null) }

    /** 手势取消或返回被拦截：回弹全屏、放开锚点，补完被冻结的展开动画。 */
    fun settleBack() {
        settleJob?.cancel()
        gestureActive = false
        gestureSkipped = false
        holdAnchor = gestureMidOpen
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            coroutineScope {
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
            }
            gestureMidOpen = false
            holdAnchor = false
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
        if (animatingState.value) return
        settleJob?.cancel()
        animatingState.value = true
        gestureActive = false
        gestureSkipped = false
        closing = true
        closeFromGesture = gestureProgress.value > 0f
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
        scope.launch {
            coroutineScope {
                launch { gestureProgress.animateTo(0f, tween(releaseMillis)) }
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
            currentOnBack()
        }
    }

    navigationBackState.handler(
        enabled = !embedded,
        onBackCancelled = { settleBack() },
        onBackCompleted = {
            when {
                animatingState.value -> Unit
                currentInterceptBack() -> settleBack()
                !hasCardBounds -> {
                    currentOnBackStart()
                    currentOnBack()
                }
                else -> playClose(null)
            }
        },
    )

    // 只依赖起手基线和几何，不读逐帧变化的 gestureProgress / scaleProgress。
    val dragCurve by remember {
        derivedStateOf {
            val width = screenWidthState.value
            val sourceWidth = cardWidthState.value
            if (width <= 0f) return@derivedStateOf LinearEasing
            val frozen = morphScale(sourceWidth / width, gestureScaleBase, gestureMidOpenProgress)
            val normalX = (cardLeftState.value + sourceWidth / 2f - width / 2f) * (1f - gestureMidOpenProgress)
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
        if (animatingState.value || !hasCardBounds) return
        if (!currentPredictiveBackEnabled()) return
        if (gestureSkipped) return

        if (!gestureActive && animProgress.value <= 0f && animTransY.value <= 0f &&
            !animProgress.isRunning && !animTransY.isRunning
        ) {
            gestureSkipped = true
            return
        }

        if (!gestureActive) {
            settleJob?.cancel()
            followYRawHolder[0] = 0f
            holdAnchor = false
            gestureScaleBase = scaleProgress.value
            gestureMidOpen = animProgress.value < FULL_SCALE_EPSILON ||
                animTransY.value < FULL_SCALE_EPSILON
            gestureMidOpenProgress = animProgress.value.coerceAtLeast(MIN_PROGRESS)
            animProgress.stop()
            animTransY.stop()
            gestureEdge = navigationBackState.backSwipeEdge()
        }
        gestureActive = true
        val width = screenWidthState.value
        val cardRatio = if (width > 0f) cardWidthState.value / width else 0f
        val baseScale = morphScale(cardRatio, gestureScaleBase, gestureMidOpenProgress)
        val drag = if (gestureMidOpen) dragCurve.transform(progress) else progress
        gestureProgress.snapTo(drag)

        val targetSp = morphDragTarget(cardRatio, gestureScaleBase, baseScale)
        scaleProgress.snapTo(gestureScaleBase + (targetSp - gestureScaleBase) * drag)
    }

    LaunchedEffect(Unit) {
        snapshotFlow { navigationBackState.backProgressSmoothed() }
            .collect { progress ->
                if (progress != null) onGestureProgress(progress)
            }
    }

    LaunchedEffect(autoStart) {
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
        if (!autoStart) return@LaunchedEffect
        withFrameNanos { }
        launch { scaleProgress.animateTo(1f, tween(openMillis, easing = OpenEase)) }
        launch { animProgress.animateTo(1f, tween(openMillis, easing = OpenEase)) }
        launch { animTransY.animateTo(1f, tween(openTransMillis, easing = TransOpenEase)) }
    }

    val animState = remember {
        derivedStateOf {
            val width = screenWidthState.value
            val height = screenHeightState.value
            val sourceWidth = cardWidthState.value
            val sourceHeight = cardHeightState.value
            val raw = if (sourceWidth > 0f && sourceHeight > 0f && width > 0f) {
                navigationBackState.backSwipeOffsetY()
            } else {
                null
            }
            if (raw != null) followYRawHolder[0] = raw
            val frame = MorphFrame(
                cardLeft = cardLeftState.value,
                cardTop = cardTopState.value,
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
            val state = solveMorphFrame(frame)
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

    val clipShape = remember(screenCornerRadius, startCornerRadiusPx) {
        MorphClipShape(screenCornerRadius, startCornerRadiusPx, animState)
    }

    return MorphTransition(
        state = animState,
        clipShape = clipShape,
        animating = animatingState,
        onClose = { playClose(it) },
    )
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
