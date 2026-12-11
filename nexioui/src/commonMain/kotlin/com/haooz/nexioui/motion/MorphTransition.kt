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
import kotlin.time.TimeSource
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** 展开：前快后慢。 */
private val OpenEase = OobeQuartOutEasing

/** 位移展开比缩放更陡，让卡片先到位。 */
private val TransOpenEase = OobeFifthpowerOutEasing

/** 预测返回滑到底时页面缩到全屏的倍数。 */
private const val PREDICTIVE_BACK_SCALE = 0.4f

/** 预测返回缩放锚点的横向偏移比例，朝滑动来向的反面偏。 */
private const val PREDICTIVE_ANCHOR_SHIFT = 1.0f

/** HyperOS 返回手势进度上限 */
private const val HYPER_OS_GESTURE_CAP = 0.5f

/** 与 navigationevent 的 EDGE_* 取值一致。 */
private const val EDGE_LEFT = 0
private const val EDGE_RIGHT = 1
private const val EDGE_NONE = 2

/** 页面展开时长。 */
const val MORPH_OPEN_MILLIS = 580
/** 展开时的位移时长（比缩放略快，卡片先到位）。 */
const val MORPH_OPEN_TRANS_MILLIS = 520

/** 页面收起时长（弹簧的标称收尾时长，宿主的淡出按它对时）。 */
const val MORPH_EXIT_MILLIS = 520
/** 收起时背景模糊的消退时长 */
const val MORPH_EXIT_BLUR_MILLIS = 320
/** 收起整段 spring 驱动 */
private const val EXIT_SPRING_DAMPING = 0.78f
private const val EXIT_SPRING_STIFFNESS = 250f
/** 退出 Y 轴：更软的弹簧 */
private const val EXIT_TRANS_SPRING_DAMPING = 0.85f
private const val EXIT_TRANS_SPRING_STIFFNESS = 200f
/** 收尾阈值 */
private const val EXIT_SPRING_THRESHOLD = 0.0006f
/** 过冲阶段尺寸跟着缩的比例 */
private const val EXIT_OVERSHOOT_SHRINK_GAIN = 0.2f
/** 裁切吃多少份越界 */
private const val EXIT_CLIP_OVERSHOOT_GAIN = 0.4f

/** 预测返回松手后的回弹 / 放开锚点时长。 */
const val MORPH_GESTURE_SETTLE_MILLIS = 180
const val MORPH_GESTURE_RELEASE_MILLIS = 140

/** 认为页面已回到全屏的缩放阈值。 */
private const val FULL_SCALE_EPSILON = 0.999f

/** 形变背景快照的收缩比例（1 = 原尺寸）。 */
const val MORPH_BACKGROUND_SHRINK = 0.9f

/** 背景快照缩放的展开时长。*/
const val MORPH_BACKGROUND_SCALE_OPEN_MILLIS = 760

/** 背景快照缩放的收起时长。 */
const val MORPH_BACKGROUND_SCALE_EXIT_MILLIS = 520

/** 「纵深」转场的背景压暗峰值：黑幕 alpha = 进度 × 它。 */
const val MORPH_BACKGROUND_DIM = 0.5f

/** 圆形保持段结束后，圆角到屏幕圆角的过渡终点进度。 */
private const val CIRCLE_HOLD_RADIUS_END = 0.7f

/** 按调用方速率换算时长：speed > 1 更快，非全屏的小面板用得上。 */
private fun morphMillis(base: Int, speed: Float): Int =
    (base / speed.coerceAtLeast(0.1f)).roundToInt().coerceAtLeast(1)

/** 卡片 → 全屏形变的一帧状态。 */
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
    /** 缩放锚点横向比例，0.5 为屏幕正中；直接喂给 `transformOrigin`。 */
    val anchorX: Float,
    /** 圆形保持段阈值 */
    val circleHold: Float = 0f,
)

/**
 * 页面裁切形状。
 *
 * 宽度取每次回调的 `size`：clipShape 是 remember 单例，分屏、折叠屏、横竖切换后
 * 捕获旧宽度会让裁切停在旧值。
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
        val circleRadiusPx = size.width / 2f * s.scale
        val holdEnd = s.circleHold.coerceIn(0f, CIRCLE_HOLD_RADIUS_END)
        val radiusPx = when {
            s.gesture > 0f -> screenCornerRadiusPx
            s.progress >= 1f -> if (s.scale >= FULL_SCALE_EPSILON) {
                ScreenCornerRadiiPx.Zero
            } else {
                screenCornerRadiusPx
            }
            s.circleHold > 0f && s.progress <= s.circleHold ->
                ScreenCornerRadiiPx.uniform(circleRadiusPx)
            s.circleHold > 0f -> {
                val span = (CIRCLE_HOLD_RADIUS_END - holdEnd).coerceAtLeast(0.001f)
                val fraction = ((s.progress - s.circleHold) / span).coerceIn(0f, 1f)
                screenCornerRadiusPx.interpolateFrom(circleRadiusPx, fraction)
            }
            s.progress <= 0.7f ->
                screenCornerRadiusPx.interpolateFrom(
                    startCornerRadiusPx,
                    (s.progress / 0.7f).coerceIn(0f, 1f),
                )
            else -> screenCornerRadiusPx
        }
        val bottom = if (s.progress >= 1f && s.gesture <= 0f) {
            size.height
        } else {
            s.clipBottom.coerceAtMost(size.height)
        }
        val target = Size(size.width, bottom)
        // 全屏静止态不裁圆角，省掉每帧构建 squircle path。
        if (radiusPx == ScreenCornerRadiiPx.Zero) {
            return Outline.Rectangle(Rect(Offset.Zero, target))
        }
        // 预测返回不补偿，正常形变除以 scale，按手势平滑过渡，避免松手时圆角跳变。
        val compensate = (1f - s.gesture) / s.scale + s.gesture
        return radiusPx.scaled(compensate).toShape(density).createOutline(target, layoutDirection, density)
    }
}

/** 形变控制器：宿主读 [state] / [clipShape] 绘制页面，用 [close] 播放退出形变。 */
class MorphTransition internal constructor(
    /** 当前帧的形变状态。 */
    val state: State<MorphAnimState>,
    /** 页面裁切形状，交给 `Modifier.morphClip`。 */
    val clipShape: Shape,
    /** 是否正在播放进出形变，宿主据此隐藏原生 chrome。 */
    val animating: State<Boolean>,
    private val onClose: (onBeforeFinish: (() -> Unit)?) -> Unit,
) {
    /** 播放退出形变，动画结束后先回调 [onBeforeFinish] 再走 `onBack`。 */
    fun close(onBeforeFinish: (() -> Unit)? = null) = onClose(onBeforeFinish)
}

/**
 * 记住一套「卡片 ⇄ 全屏」形变。
 *
 * @param cardLeft 源卡片左边缘（px）
 * @param cardTop 源卡片上边缘（px）
 * @param cardWidth 源卡片宽（px），为 0 表示没有可交叉的卡片，不播形变
 * @param cardHeight 源卡片高（px）
 * @param screenWidth 屏幕宽（px）
 * @param screenHeight 屏幕高（px）
 * @param screenCornerRadius 屏幕物理圆角（px）
 * @param startCornerRadiusDp 源卡片圆角（dp）
 * @param onBackStart 开始收起时立即回调
 * @param onBack 收起动画结束后回调
 * @param interceptBack 返回被拦截时调用，返回 true 表示已处理
 * @param embedded 内嵌模式（平板右栏）：直接到全屏静态态，不播形变、不拦返回
 * @param autoStart false 时先停在起点（卡片态）不播展开：调用方借此先把「起点卡图」
 * 上屏，再藏掉源卡、拍整页快照，最后置 true 放行动画，动画首帧就不会有空洞。
 * @param predictiveBackEnabled 预测性返回动画是否启用（绘制期读取）。
 * @param speed 时长速率倍率：1 为全屏页基准，大于 1 用于小面板等需要更快的场景。
 * @param openCircleHold 展开时进度 ≤ 该值的这一段，形状保持为一个圆，0 表示不启用
 * @param exitCircleHold 收起时进度 ≤ 该值的这一段同样保持为圆，0 表示不启用。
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
    val gestureSettleMillis = morphMillis(MORPH_GESTURE_SETTLE_MILLIS, speed)
    val gestureReleaseMillis = morphMillis(MORPH_GESTURE_RELEASE_MILLIS, speed)

    /** 手势进度上限，非 HyperOS 设备为 1。 */
    val gestureCap = remember { if (currentPlatformIsHyperOs()) HYPER_OS_GESTURE_CAP else 1f }

    val initial = if (embedded) 1f else 0f
    val animProgress = remember { Animatable(initial) }
    val animTransY = remember { Animatable(initial) }
    val scaleProgress = remember { Animatable(initial) }
    /** 手势进度 0..1，大于 0 表示预测返回进行中。 */
    val gestureBackProgress = remember { Animatable(0f) }
    val centerLock = remember { Animatable(0f) }

    /** 手势起点的缩放位置，打开动画未播完就滑返回时从当前位置接着缩。 */
    var gestureScaleBase by remember { mutableFloatStateOf(1f) }
    var isGestureActive by remember { mutableStateOf(false) }
    /**
     * 本次关闭是否由预测返回手势触发：提交时位移走「屏幕中心 → 卡片中心」的直线，
     * 避免混入顶部锚点补偿。
     */
    var closeFromGesture by remember { mutableStateOf(false) }
    /** 正在收起：圆形保持段用收起阈值，而不是展开阈值。 */
    var closingPhase by remember { mutableStateOf(false) }
    var gestureEdge by remember { mutableIntStateOf(EDGE_NONE) }
    val animatingState = remember { mutableStateOf(false) }

    val startCornerRadiusPx = startCornerRadiusDp * density.density
    val navigationBackState = rememberNavigationBack()

    // 宿主的 lambda 与几何值每帧都可能换实例，统一用 UpdatedState 取最新值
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

    /** 手势取消或返回被拦截：回弹全屏并平滑放开锚点。 */
    fun settleBack() {
        isGestureActive = false
        scope.launch {
            if (gestureBackProgress.value > 0f) {
                coroutineScope {
                    launch { scaleProgress.animateTo(1f, tween(gestureSettleMillis)) }
                    launch { gestureBackProgress.animateTo(0f, tween(gestureSettleMillis)) }
                    launch { centerLock.animateTo(0f, tween(gestureSettleMillis)) }
                }
            } else {
                centerLock.animateTo(0f, tween(gestureSettleMillis))
            }
        }
    }

    /** 播放退出形变；[onBeforeFinish] 在动画播完、`onBack` 之前调用。 */
    fun playClose(onBeforeFinish: (() -> Unit)?) {
        if (!hasCardBounds) {
            onBeforeFinish?.invoke()
            currentOnBackStart()
            currentOnBack()
            return
        }
        if (animatingState.value) return
        animatingState.value = true
        isGestureActive = false
        closingPhase = true
        closeFromGesture = gestureBackProgress.value > 0f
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
                // 缩放中心从屏幕中心平滑过渡回卡片锚点，形变位移随之接管
                launch { gestureBackProgress.animateTo(0f, tween(gestureReleaseMillis)) }
                launch { centerLock.animateTo(0f, tween(gestureReleaseMillis)) }
                launch { scaleProgress.animateTo(0f, exitSpec) }
                launch { animProgress.animateTo(0f, exitSpec) }
                launch { animTransY.animateTo(0f, exitTransSpec) }
            }
            val backgroundTotal = morphMillis(MORPH_BACKGROUND_SCALE_EXIT_MILLIS, speed)
            val backgroundTail = backgroundTotal - exitMark.elapsedNow().inWholeMilliseconds
            if (backgroundTail > 0) delay(backgroundTail.milliseconds)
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

    // 逐帧收集返回手势进度，单独协程避免手势期间反复重启 LaunchedEffect
    LaunchedEffect(Unit) {
        // backProgress() 已内含「转场进行中且方向为后退」判定，非手势期间为 null
        snapshotFlow { navigationBackState.backProgress() }
            .collect { raw ->
                val progress = (raw ?: return@collect).coerceAtMost(gestureCap)
                // 0 是松手后的收尾推送，不能 snap 掉进行中的回弹动画
                if (progress <= 0f || embeddedState.value) return@collect
                if (animatingState.value || !hasCardBounds) return@collect
                if (!currentPredictiveBackEnabled()) return@collect

                if (!isGestureActive) {
                    // 手势第一帧记下当前缩放位置，打开未播完时从当前位置接着缩
                    gestureScaleBase = scaleProgress.value
                    centerLock.snapTo(1f)
                    gestureEdge = navigationBackState.backSwipeEdge()
                }
                isGestureActive = true
                gestureBackProgress.snapTo(progress)

                val width = screenWidthState.value
                val cardRatio = if (width > 0f) {
                    (cardWidthState.value / width).coerceIn(0f, 0.9f)
                } else {
                    0f
                }
                val targetSp = (PREDICTIVE_BACK_SCALE - cardRatio) / (1f - cardRatio)
                scaleProgress.snapTo(gestureScaleBase + (targetSp - gestureScaleBase) * progress)
            }
    }

    LaunchedEffect(autoStart) {
        closeFromGesture = false
        closingPhase = false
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
        var lastFollowYRaw = 0f
        derivedStateOf {
            val cardLeft = cardLeftState.value
            val cardTop = cardTopState.value
            val cardWidth = cardWidthState.value
            val cardHeight = cardHeightState.value
            val screenWidth = screenWidthState.value
            val screenHeight = screenHeightState.value
            val embedded = embeddedState.value
            val centerLockWeight = 1f - centerLock.value

            if (!(cardWidth > 0f && cardHeight > 0f && screenWidth > 0f)) {
                MorphAnimState(0f, 0f, 1f, 0f, 0f, 1f, screenHeight, 1f, 0f, 0.5f)
            } else {
                val p = animProgress.value
                val ty = animTransY.value
                val bgAlpha = if (embedded) {
                    0f
                } else {
                    (p * MORPH_BACKGROUND_DIM).coerceIn(0f, MORPH_BACKGROUND_DIM)
                }
                val snapAlpha = (1f - p * 3f).coerceIn(0f, 1f)
                val contAlpha = ((p - 0.1f) / 0.5f).coerceIn(0f, 1f)
                val cardRatio = cardWidth / screenWidth
                val sizeK = if (p < 0f) -p * EXIT_OVERSHOOT_SHRINK_GAIN else 0f
                val sizeP = p + sizeK
                val scaleRaw = cardRatio + (1f - cardRatio) * scaleProgress.value
                val scale = (
                    if (scaleRaw < cardRatio) {
                        cardRatio - (cardRatio - scaleRaw) * EXIT_OVERSHOOT_SHRINK_GAIN
                    } else {
                        scaleRaw
                    }
                    ).coerceAtLeast(0.05f)

                val circleHold = (if (closingPhase) {
                    exitCircleHoldState.value
                } else {
                    openCircleHoldState.value
                }).coerceIn(0f, CIRCLE_HOLD_RADIUS_END)
                val circleSide = screenWidth * scale
                fun heightAt(sp: Float): Float = when {
                    circleHold <= 0f -> cardHeight + (screenHeight - cardHeight) * sp
                    sp <= circleHold -> circleSide
                    else -> circleSide + (screenHeight - circleSide) *
                        ((sp - circleHold) / (1f - circleHold)).coerceIn(0f, 1f)
                }
                val visualHeight = heightAt(sizeP)
                // 裁切也参与越界，但只取一部分：底线不静止，回弹幅度又小于尺寸与位移
                val clipSizeP = if (p < 0f) p * EXIT_CLIP_OVERSHOOT_GAIN else sizeP
                val clipHeight = heightAt(clipSizeP)

                val gesture = gestureBackProgress.value
                val normalX = (cardLeft + cardWidth / 2f - screenWidth / 2f) * (1f - p)
                val translationX = if (closeFromGesture) {
                    (cardLeft + cardWidth / 2f - screenWidth / 2f) * (1f - p)
                } else {
                    normalX * (1f - gesture)
                }

                // 可见区域中心 Y 沿曲线插值，不依赖 p 与 ty 的时间差
                val cardCenterY = cardTop + cardHeight / 2f
                val screenCenterY = screenHeight / 2f
                val targetCenterY = cardCenterY + (screenCenterY - cardCenterY) * ty
                val normalY = targetCenterY - screenHeight / 2f * (1f - scale) - visualHeight / 2f
                val startScale = (cardRatio + (1f - cardRatio) * gestureScaleBase).coerceAtLeast(0.05f)
                val normalYStart = targetCenterY - screenHeight / 2f * (1f - startScale) -
                    visualHeight / 2f
                val lockedY = normalYStart * (1f - gesture)

                val rawY = navigationBackState.backSwipeOffsetY()
                if (rawY != null) lastFollowYRaw = rawY
                val followRange = screenHeight * 0.25f
                val damping = 0.65f * gesture
                val followY = lastFollowYRaw * damping / (1f + abs(lastFollowYRaw) / (followRange * 6.5f))
                val translationY = when {
                    isGestureActive -> followY
                    closeFromGesture -> (cardTop - screenHeight / 2f * (1f - cardRatio)) * (1f - p) + followY * p
                    else -> normalY * (1f - gesture) * centerLockWeight + lockedY * centerLock.value +
                        followY * gesture
                }

                // 缩放锚点在手势首帧按 edge 定好，期间不变；松手后按时间轴回中心
                val anchorShift = when (gestureEdge) {
                    EDGE_LEFT -> PREDICTIVE_ANCHOR_SHIFT
                    EDGE_RIGHT -> -PREDICTIVE_ANCHOR_SHIFT
                    else -> 0f
                }
                val anchorX = when {
                    isGestureActive -> 0.5f + anchorShift
                    closeFromGesture -> 0.5f + anchorShift * p
                    else -> 0.5f + anchorShift * gesture
                }

                // 手势期间裁切跟随「当前展开高度 × 缩放」；松手过渡期按 gesture 插值衔接
                val predictiveClip = clipHeight * scale
                val rawClipBottom = if (isGestureActive) {
                    predictiveClip
                } else {
                    predictiveClip * gesture + clipHeight * (1f - gesture)
                }

                MorphAnimState(
                    bgAlpha = bgAlpha,
                    snapshotAlpha = snapAlpha,
                    contentAlpha = contAlpha,
                    translationX = translationX,
                    translationY = translationY,
                    scale = scale,
                    clipBottom = rawClipBottom / scale,
                    progress = p.coerceAtLeast(0f),
                    gesture = gesture,
                    anchorX = anchorX,
                    circleHold = circleHold,
                )
            }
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
