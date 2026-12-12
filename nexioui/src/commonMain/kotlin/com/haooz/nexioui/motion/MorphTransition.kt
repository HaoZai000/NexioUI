package com.haooz.nexioui.motion

import androidx.compose.animation.core.Animatable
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
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineStart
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

/** 圆角从圆形过渡到屏幕圆角的终点进度。 */
private const val CIRCLE_RADIUS_END_PROGRESS = 0.7f

/** 内容 / 快照透明度的分担区间：快照先退、内容后起。 */
private const val SNAPSHOT_ALPHA_STEPS = 3f
private const val CONTENT_ALPHA_START = 0.1f
private const val CONTENT_ALPHA_SPAN = 0.5f

/** 纵向跟手的阻尼与饱和：位移越大越钝，避免页面被甩出屏。 */
private const val FOLLOW_Y_DAMPING = 0.65f
private const val FOLLOW_Y_RANGE = 0.25f
private const val FOLLOW_Y_SOFTEN = 6.5f

/** 页面展开时长。 */
const val MORPH_OPEN_MILLIS = 580

/** 展开时的位移时长，略快于缩放。 */
const val MORPH_OPEN_TRANS_MILLIS = 520

/** 收起时背景模糊的消退时长。 */
const val MORPH_EXIT_BLUR_MILLIS = 320

/** 返回手势取消后的回弹时长。 */
const val MORPH_GESTURE_SETTLE_MILLIS = 180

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
    val circleHold: Float = 0f,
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
    val openCircleHold: Float,
    val exitCircleHold: Float,
    val edge: Int,
    val followYRaw: Float,
)

/** 圆形保持段的可见高度：先按圆形直径，再过渡到屏幕高度。 */
private fun visualHeightAt(
    sp: Float,
    circleHold: Float,
    circleSide: Float,
    cardHeight: Float,
    screenHeight: Float,
): Float = when {
    circleHold <= 0f -> cardHeight + (screenHeight - cardHeight) * sp
    sp <= circleHold -> circleSide
    else -> circleSide + (screenHeight - circleSide) *
        ((sp - circleHold) / (1f - circleHold)).coerceIn(0f, 1f)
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

    val cardRatio = cardWidth / screenWidth
    val sizeP = p + if (p < 0f) -p * EXIT_OVERSHOOT_SHRINK_GAIN else 0f
    val scaleRaw = cardRatio + (1f - cardRatio) * scaleProgress
    val scale = (
        if (p < 0f && scaleRaw < cardRatio) {
            cardRatio - (cardRatio - scaleRaw) * EXIT_OVERSHOOT_SHRINK_GAIN
        } else {
            scaleRaw
        }
        ).coerceAtLeast(MIN_SCALE)

    val circleHold = (if (closing && !midOpen) exitCircleHold else openCircleHold)
        .coerceIn(0f, CIRCLE_RADIUS_END_PROGRESS)

    val frozenScale = cardRatio + (1f - cardRatio) * gestureScaleBase
    val midOpenFade = if (midOpen) {
        minOf(
            p / midOpenProgress,
            (1f - p) / (1f - midOpenProgress).coerceAtLeast(MIN_PROGRESS),
        ).coerceIn(0f, 1f)
    } else {
        0f
    }
    val shapeScale = frozenScale * midOpenFade + scale * (1f - midOpenFade)
    val circleSide = screenWidth * shapeScale

    val visualHeight = visualHeightAt(sizeP, circleHold, circleSide, cardHeight, screenHeight)
    val clipSizeP = if (p < 0f) p * EXIT_CLIP_OVERSHOOT_GAIN else sizeP
    val clipHeight = visualHeightAt(clipSizeP, circleHold, circleSide, cardHeight, screenHeight)

    val normalX = (cardLeft + cardWidth / 2f - screenWidth / 2f) * (1f - p)
    val translationX = if (midOpen || closeFromGesture) normalX else normalX * (1f - gesture)

    val cardCenterY = cardTop + cardHeight / 2f
    val screenCenterY = screenHeight / 2f
    val targetCenterY = cardCenterY + (screenCenterY - cardCenterY) * transY
    val openScale = cardRatio + (1f - cardRatio) * p
    val anchorScale = if (midOpen) maxOf(scale, openScale) else scale
    val commitBias =
        if (closeFromGesture && !midOpen) p * (1f - scale) * visualHeight / 2f else 0f
    val normalY =
        targetCenterY - screenHeight / 2f * (1f - anchorScale) - visualHeight / 2f + commitBias

    val damping = FOLLOW_Y_DAMPING * gesture
    val followRange = screenHeight * FOLLOW_Y_RANGE
    val followY = followYRaw * damping / (1f + abs(followYRaw) / (followRange * FOLLOW_Y_SOFTEN))

    val translationY = if (midOpen) {
        val centerHold = (screenHeight - visualHeight) * (scale - shapeScale) / 2f
        normalY + centerHold + followY
    } else if (gesture > 0f && !closeFromGesture) {
        followY
    } else {
        normalY
    }

    val anchorShift = when (edge) {
        EDGE_LEFT -> PREDICTIVE_ANCHOR_SHIFT
        EDGE_RIGHT -> -PREDICTIVE_ANCHOR_SHIFT
        else -> 0f
    }
    val anchorX = when {
        midOpen -> {
            val fullScale = 1f + (PREDICTIVE_BACK_SCALE - 1f) * gesture
            val referenceLeft = (0.5f + anchorShift * gesture) *
                screenWidth * (1f - fullScale)
            val startLeft = 0.5f * screenWidth * (1f - frozenScale) + translationX
            val leftAtGesture = startLeft * (1f - gesture) + referenceLeft * frozenScale
            val interruptAnchor = (leftAtGesture - translationX) /
                (screenWidth * (1f - scale)).coerceAtLeast(1f)
            interruptAnchor * midOpenFade + 0.5f * (1f - midOpenFade)
        }
        gestureActive -> 0.5f + anchorShift
        closeFromGesture -> 0.5f + anchorShift * p
        gesture > 0f -> 0.5f + anchorShift
        else -> 0.5f
    }

    val predictiveClip = clipHeight * scale
    val frozenLayerClip = clipHeight / frozenScale.coerceAtLeast(MIN_SCALE)
    val rawClipBottom = when {
        midOpen -> frozenLayerClip * scale * midOpenFade + clipHeight * (1f - midOpenFade)
        gestureActive -> predictiveClip
        else -> predictiveClip * gesture + clipHeight * (1f - gesture)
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
        circleHold = circleHold,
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
private class MorphClipShape(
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
        val holdEnd = s.circleHold.coerceIn(0f, CIRCLE_RADIUS_END_PROGRESS)
        val circleRadiusPx = size.width / 2f * s.shapeScale

        val radiusPx = when {
            s.gesture > 0f && !s.midOpen -> screenCornerRadiusPx
            s.progress >= 1f -> if (s.scale >= FULL_SCALE_EPSILON) {
                ScreenCornerRadiiPx.Zero
            } else {
                screenCornerRadiusPx
            }
            s.circleHold > 0f && s.progress <= s.circleHold -> ScreenCornerRadiiPx.uniform(circleRadiusPx)
            s.circleHold > 0f -> {
                val span = (CIRCLE_RADIUS_END_PROGRESS - holdEnd).coerceAtLeast(MIN_PROGRESS)
                val fraction = ((s.progress - s.circleHold) / span).coerceIn(0f, 1f)
                screenCornerRadiusPx.interpolateFrom(circleRadiusPx, fraction)
            }
            s.progress <= CIRCLE_RADIUS_END_PROGRESS ->
                screenCornerRadiusPx.interpolateFrom(
                    startCornerRadiusPx,
                    (s.progress / CIRCLE_RADIUS_END_PROGRESS).coerceIn(0f, 1f),
                )
            else -> screenCornerRadiusPx
        }

        val bottom = if (s.progress >= 1f && s.gesture <= 0f) {
            size.height
        } else {
            s.clipBottom.coerceAtMost(size.height)
        }
        val target = Size(size.width, bottom)
        if (radiusPx == ScreenCornerRadiiPx.Zero) {
            return Outline.Rectangle(Rect(Offset.Zero, target))
        }
        val gestureCompensate = (1f - s.gesture) / s.scale + s.gesture
        val frozenCompensate = 1f / s.shapeScale
        val compensate = frozenCompensate * s.midOpenFade + gestureCompensate * (1f - s.midOpenFade)
        return radiusPx.scaled(compensate).toShape(density).createOutline(target, layoutDirection, density)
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
 * @param autoStart 为 false 时先停在起点，由调用方放行，避免动画首帧出现空洞。
 * @param predictiveBackEnabled 是否启用预测性返回（绘制期读取）
 * @param speed 时长速率倍率，1 为全屏页基准
 * @param openCircleHold 展开时进度不大于该值的这一段保持为一个圆，0 表示不启用
 * @param exitCircleHold 收起时进度不大于该值的这一段同样保持为圆，0 表示不启用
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
    openCircleHold: Float = 0f,
    exitCircleHold: Float = 0f,
): MorphTransition {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val hasCardBounds = cardWidth > 0f && cardHeight > 0f && screenWidth > 0f
    val openMillis = morphMillis(MORPH_OPEN_MILLIS, speed)
    val openTransMillis = morphMillis(MORPH_OPEN_TRANS_MILLIS, speed)
    val settleMillis = morphMillis(MORPH_GESTURE_SETTLE_MILLIS, speed)
    val releaseMillis = morphMillis(MORPH_GESTURE_RELEASE_MILLIS, speed)

    val initial = if (embedded) 1f else 0f
    val animProgress = remember { Animatable(initial) }
    val animTransY = remember { Animatable(initial) }
    val scaleProgress = remember { Animatable(initial) }
    val gestureProgress = remember { Animatable(0f) }
    val centerLock = remember { Animatable(0f) }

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
    val openCircleHoldState = rememberUpdatedState(openCircleHold)
    val exitCircleHoldState = rememberUpdatedState(exitCircleHold)

    /** 手势取消或返回被拦截：回弹全屏、放开锚点，补完被冻结的展开动画。 */
    fun settleBack() {
        gestureActive = false
        gestureSkipped = false
        val resumeOpen = gestureMidOpen
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val settle = tween<Float>(settleMillis)
            coroutineScope {
                if (gestureProgress.value > 0f) {
                    launch { scaleProgress.animateTo(1f, settle) }
                    launch { gestureProgress.animateTo(0f, settle) }
                    launch { centerLock.animateTo(0f, settle) }
                } else {
                    launch { centerLock.animateTo(0f, settle) }
                }
                if (resumeOpen) {
                    if (animProgress.value < FULL_SCALE_EPSILON) {
                        launch { animProgress.animateTo(1f, tween(settleMillis, easing = OpenEase)) }
                    }
                    if (animTransY.value < FULL_SCALE_EPSILON) {
                        launch {
                            animTransY.animateTo(1f, tween(settleMillis, easing = TransOpenEase))
                        }
                    }
                }
            }
            gestureMidOpen = false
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
                launch { centerLock.animateTo(0f, tween(releaseMillis)) }
                launch { scaleProgress.animateTo(0f, exitSpec) }
                launch { animProgress.animateTo(0f, exitSpec) }
                launch { animTransY.animateTo(0f, exitTransSpec) }
            }
            val backgroundTotal = morphMillis(MORPH_BACKGROUND_SCALE_EXIT_MILLIS, speed)
            val backgroundTail = backgroundTotal - exitMark.elapsedNow().inWholeMilliseconds
            if (backgroundTail > 0) delay(backgroundTail.milliseconds)
            gestureMidOpen = false
            onBeforeFinish?.invoke()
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

    /** 处理一帧返回手势进度：起手时记录基线，之后只跟手更新缩放与手势进度。 */
    suspend fun onGestureProgress(progress: Float) {
        if (progress <= 0f || embeddedState.value) {
            gestureSkipped = false
            return
        }
        if (animatingState.value || !hasCardBounds) return
        if (!currentPredictiveBackEnabled()) return
        if (gestureSkipped) return

        if (!gestureActive && animProgress.value <= 0f && animTransY.value <= 0f) {
            gestureSkipped = true
            return
        }

        if (!gestureActive) {
            followYRawHolder[0] = 0f
            gestureScaleBase = scaleProgress.value
            gestureMidOpen = animProgress.value < FULL_SCALE_EPSILON ||
                animTransY.value < FULL_SCALE_EPSILON
            gestureMidOpenProgress = animProgress.value.coerceAtLeast(MIN_PROGRESS)
            if (gestureMidOpen) {
                animProgress.stop()
                animTransY.stop()
            }
            centerLock.snapTo(1f)
            gestureEdge = navigationBackState.backSwipeEdge()
        }
        gestureActive = true
        gestureProgress.snapTo(progress)

        val width = screenWidthState.value
        val cardRatio = if (width > 0f) cardWidthState.value / width else 0f
        val baseScale = cardRatio + (1f - cardRatio) * gestureScaleBase
        val targetScale = baseScale * PREDICTIVE_BACK_SCALE
        val targetSp = (targetScale - cardRatio) / (1f - cardRatio)
        scaleProgress.snapTo(gestureScaleBase + (targetSp - gestureScaleBase) * progress)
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
            solveMorphFrame(
                MorphFrame(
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
                    openCircleHold = openCircleHoldState.value,
                    exitCircleHold = exitCircleHoldState.value,
                    edge = gestureEdge,
                    followYRaw = followYRawHolder[0],
                ),
            )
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
    // MorphClipShape 只读 size / density，不读布局方向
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
