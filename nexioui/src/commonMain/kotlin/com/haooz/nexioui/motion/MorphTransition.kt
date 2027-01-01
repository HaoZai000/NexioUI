package com.haooz.nexioui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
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
import androidx.compose.ui.geometry.RoundRect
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

/** 展开缓动；位移使用更陡的一条。 */
private val OpenEase = OobeQuartOutEasing
private val TransOpenEase = OobeFifthpowerOutEasing

/** 预测性返回拖动到底时的相对缩放。 */
private const val PREDICTIVE_BACK_SCALE = 0.4f

/** 手势缩放锚点的横向偏移（屏宽比例）。 */
private const val PREDICTIVE_ANCHOR_SHIFT = 1.0f

/** 滑动起始边缘，与 `navigationevent` 的 `EDGE_*` 一致。 */
private const val EDGE_LEFT = 0
private const val EDGE_RIGHT = 1
private const val EDGE_NONE = 2

/** 收起弹簧；纵向使用更软的参数以先落位。 */
private const val EXIT_SPRING_DAMPING = 0.78f
private const val EXIT_SPRING_STIFFNESS = 250f
private const val EXIT_SPRING_THRESHOLD = 0.0006f
private const val EXIT_TRANS_SPRING_DAMPING = 0.85f
private const val EXIT_TRANS_SPRING_STIFFNESS = 200f

/** 收起弹簧通常越界约 2%，高速打断时也只让整卡压缩 3%。 */
private const val MAX_EXIT_SHRINK = 0.03f

/** 缩放 >= 1 视为全屏；下限用于避免除零。 */
private const val FULL_SCALE_EPSILON = 0.999f
private const val MIN_SCALE = 0.05f
private const val MIN_PROGRESS = 0.001f

/** 胶囊圆角过渡到屏幕圆角的进度终点。 */
private const val HOLD_RADIUS_END_PROGRESS = 0.7f

/** 快照固定在底层，页面内容展开在 progress 0.3、收起在 0.4 附近淡入淡出。 */
internal const val CONTENT_ALPHA_START_OPEN = 0.1f
internal const val CONTENT_ALPHA_START_EXIT = 0.2f
internal const val CONTENT_ALPHA_SPAN = 0.4f

/** 纵向跟手的阻尼与饱和。 */
private const val FOLLOW_Y_DAMPING = 0.65f
private const val FOLLOW_Y_RANGE = 0.25f
private const val FOLLOW_Y_SOFTEN = 6.5f

/** 段锁胶囊（`hold = true`）在展开 / 收起段锁住的进度。 */
const val HoldOpenDefault = 0.16f
const val HoldExitDefault = 0.2f

/** 展开时长（毫秒）。 */
const val MORPH_OPEN_MILLIS = 570
const val MORPH_OPEN_TRANS_MILLIS = 510

/** 退出总进度达到该值时开始交接淡出。 */
private const val EXIT_FADE_START_PROGRESS = 0.86f

/** 收起时背景模糊消退时长（毫秒）。 */
const val MORPH_EXIT_BLUR_MILLIS = 320

/** 手势提交后释放手势进度与缩放锚点的时长（毫秒）。 */
const val MORPH_GESTURE_RELEASE_MILLIS = 140

/** 背景快照缩放下限（1 为不缩放）。 */
const val MORPH_BACKGROUND_SHRINK = 0.9f

/** 背景缩放展开 / 收起时长（毫秒）。 */
const val MORPH_BACKGROUND_SCALE_OPEN_MILLIS = 750
const val MORPH_BACKGROUND_SCALE_EXIT_MILLIS = 520

/** 深色模式背景压暗峰值。 */
const val MORPH_BACKGROUND_DIM = 0.5f

/** 浅色模式背景压暗峰值。 */
const val MORPH_BACKGROUND_DIM_LIGHT = 0.45f

/** 浅色模式卡片 / 浮层形变的背景压暗峰值。 */
const val MORPH_BACKGROUND_DIM_LIGHT_CARD = 0.32f

/** 按深浅模式换算压暗 alpha：浅色按比例减弱到 [lightMax]。 */
fun Float.morphDimAlpha(isDark: Boolean, lightMax: Float = MORPH_BACKGROUND_DIM_LIGHT): Float =
    if (isDark) this else this * (lightMax / MORPH_BACKGROUND_DIM)

/** 预测性返回拖动时背景回弹的跟手比例。 */
private const val PREDICTIVE_BACKGROUND_FOLLOW = 0.5f

/** 按速率倍率 [speed] 换算动画时长。 */
private fun morphMillis(base: Int, speed: Float): Int =
    (base / speed.coerceAtLeast(0.1f)).roundToInt().coerceAtLeast(1)

/** 按动画规格估算到目标 0 的总时长（含弹簧回弹收敛）。 */
private fun settleMillis(
    initialValue: Float,
    initialVelocity: Float,
    spec: AnimationSpec<Float>,
): Int = (
    TargetBasedAnimation(
        animationSpec = spec,
        typeConverter = Float.VectorConverter,
        initialValue = initialValue,
        targetValue = 0f,
        initialVelocity = initialVelocity,
    ).durationNanos / 1_000_000L
    ).toInt().coerceAtLeast(1)

/** 跟手曲线刹车起点：前 80% 线性，之后指数收敛。 */
private const val MORPH_DRAG_TAIL = 0.8f

private val morphDragTailEnd = MORPH_DRAG_TAIL + (1f - MORPH_DRAG_TAIL) * (1f - exp(-1f))

private fun anchorShift(edge: Int): Float = when (edge) {
    EDGE_LEFT -> PREDICTIVE_ANCHOR_SHIFT
    EDGE_RIGHT -> -PREDICTIVE_ANCHOR_SHIFT
    else -> 0f
}

/** 只把手势新增的缩小量换成横移，打断前的缩放仍绕中心，避免把源卡到屏幕边缘的距离带进来。 */
private fun interruptedAnchorX(frozenScale: Float, scale: Float, shift: Float, gesture: Float): Float {
    if (scale >= 1f) return 0.5f
    val dragShrink = frozenScale * (1f - PREDICTIVE_BACK_SCALE) * gesture
    return 0.5f + shift * (dragShrink / (1f - scale)).coerceIn(0f, 1f)
}

/** 位移与缩放共用同一进度，末段减速后仍恰好到达缩放终点。 */
internal fun interruptedDragProgress(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    val tail = 1f - MORPH_DRAG_TAIL
    val fade = if (t <= MORPH_DRAG_TAIL) t else
        MORPH_DRAG_TAIL + tail * (1f - exp(-(t - MORPH_DRAG_TAIL) / tail))
    return fade / morphDragTailEnd
}

/** 由卡片缩放比与进度求解缩放。 */
internal fun morphScale(cardRatio: Float, scaleProgress: Float, openProgress: Float = scaleProgress): Float =
    if (cardRatio >= FULL_SCALE_EPSILON) {
        cardRatio + (1f - cardRatio) * openProgress + (scaleProgress - openProgress)
    } else {
        cardRatio + (1f - cardRatio) * scaleProgress
    }

/** 将跟手终点的缩放换算回动画进度。 */
internal fun morphDragTarget(cardRatio: Float, baseProgress: Float, baseScale: Float): Float {
    val target = baseScale * PREDICTIVE_BACK_SCALE
    return if (cardRatio >= FULL_SCALE_EPSILON) {
        baseProgress + (target - baseScale)
    } else {
        (target - cardRatio) / (1f - cardRatio)
    }
}

/** 卡片到全屏形变的一帧状态。 */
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
    /** 源卡横纵比是否比屏幕更狭长：此情形首帧可见区会高于页面布局高度，不能按布局高度收口。 */
    val tallSource: Boolean = false,
) {
    /** 是否确实以不透明全屏盖住下 */
    val coversScreenOpaque: Boolean
        get() = progress >= 1f && contentAlpha >= 1f && gesture <= 0f && scale >= 1f - 1e-4f
}

/** 单帧求解输入。 */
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
    val dragFrom: MorphAnimState? = null,
)

/** 按进度从源卡片高度过渡到屏幕高度。 */
private fun visualHeightAt(
    sp: Float,
    cardHeight: Float,
    screenHeight: Float,
): Float = cardHeight + (screenHeight - cardHeight) * sp

/** 锚点外推的启用程度。 */
private fun gestureAnchorFade(scale: Float, frozenScale: Float): Float =
    if (frozenScale >= 1f - MIN_PROGRESS) {
        1f
    } else {
        ((frozenScale - scale) / (1f - frozenScale)).coerceIn(0f, 1f)
    }

/** 将 [MorphFrame] 求解为 [MorphAnimState]；纯函数。 */
internal fun solveMorphFrame(frame: MorphFrame): MorphAnimState = with(frame) {
    if (!(cardWidth > 0f && cardHeight > 0f && screenWidth > 0f)) {
        return@with MorphAnimState(0f, 1f, 1f, 0f, 0f, 1f, screenHeight, 1f, 0f, 0.5f)
    }

    val p = progress
    val bgAlpha = if (embedded) {
        0f
    } else {
        (p * MORPH_BACKGROUND_DIM).coerceIn(0f, MORPH_BACKGROUND_DIM)
    }
    val snapshotAlpha = 1f
    val contentStart = if (closing) CONTENT_ALPHA_START_EXIT else CONTENT_ALPHA_START_OPEN
    val contentAlpha = ((p - contentStart) / CONTENT_ALPHA_SPAN).coerceIn(0f, 1f)

    val hold = (if (closing && !midOpen) exitHold else openHold)
        .coerceIn(0f, HOLD_RADIUS_END_PROGRESS)

    val cardRatio = cardWidth / screenWidth
    val tallSource = cardHeight > screenHeight * cardRatio
    // 位移继续沿弹簧越过落点；宽高和裁切停在源卡几何，最后再整体缩放。
    val sizeP = p.coerceAtLeast(0f)
    val baseScale = if (p < 0f) cardRatio else morphScale(cardRatio, scaleProgress, p)
    val scale = baseScale.coerceAtLeast(MIN_SCALE)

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

    val visualHeight = visualHeightAt(sizeP, cardHeight, screenHeight)

    val normalX = (cardLeft + cardWidth / 2f - screenWidth / 2f) * (1f - p)
    // 回弹中再滑，沿用上一帧的可见中心和局部裁切。新手势只叠加本次的位移和缩放。
    val dragClip = dragFrom?.let { if (it.tallSource) it.clipBottom else minOf(it.clipBottom, screenHeight) }
    val translationX = when {
        dragFrom != null -> dragFrom.translationX + (dragFrom.anchorX - 0.5f) * screenWidth * (1f - dragFrom.scale)
        midOpen && closing && !holdLeftX.isNaN() ->
            cardLeft + (holdLeftX - cardLeft) * commitFade -
                0.5f * screenWidth * (1f - scale)
        midOpen || closeFromGesture -> normalX
        else -> normalX * (1f - gesture)
    }

    val cardCenterY = cardTop + cardHeight / 2f
    val screenCenterY = screenHeight / 2f
    val targetCenterY = cardCenterY + (screenCenterY - cardCenterY) * transY
    val openScale = morphScale(cardRatio, sizeP)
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
        dragFrom != null && dragClip != null ->
            dragFrom.translationY + (dragClip - screenHeight) * 0.5f * (dragFrom.scale - scale) + followY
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
        midOpen || dragFrom != null -> interruptedAnchorX(frozenScale, scale, shift, gesture)
        closeFromGesture && !gestureActive -> 0.5f + shift * p
        gestureActive || gesture > 0f -> 0.5f + shift * gestureAnchorFade(scale, frozenScale)
        else -> 0.5f
    }

    val frozenLayerClip = visualHeight / frozenScale.coerceAtLeast(MIN_SCALE)
    val rawClipBottom = when {
        midOpen && !closing && !holdClipGap.isNaN() -> {
            val u = ((p - midOpenProgress) / (1f - midOpenProgress).coerceAtLeast(MIN_PROGRESS))
                .coerceIn(0f, 1f)
            visualHeight - holdClipGap * (1f - u)
        }
        midOpen -> frozenLayerClip * scale * midOpenFade + visualHeight * (1f - midOpenFade)
        gestureActive -> frozenLayerClip * scale
        // 狭长源卡没有页面高度上限；从全屏取消时保持跟手裁切，避免底边突然伸长。
        !closing && gesture > 0f && tallSource -> visualHeight * scale
        // 狭长源卡手势松手：从手势冻结裁切连续过渡回正常收起裁切，避免提交首帧跳变。
        closeFromGesture && gesture > 0f && tallSource -> {
            val remain = (gesture / releaseGesture.coerceAtLeast(MIN_PROGRESS)).coerceIn(0f, 1f)
            val frozenRaw = frozenLayerClip * scale
            frozenRaw + (visualHeight - frozenRaw) * (1f - remain)
        }
        else -> visualHeight * scale * gesture + visualHeight * (1f - gesture)
    }

    // 图层绕页面锚点缩放，补回它与可见卡片中心的差，避免缩小时再沿某一边漂移。
    val clipBottom = dragClip ?: (rawClipBottom / scale)
    val shrink = scale * (-p).coerceIn(0f, MAX_EXIT_SHRINK)
    MorphAnimState(
        bgAlpha = bgAlpha,
        snapshotAlpha = snapshotAlpha,
        contentAlpha = contentAlpha,
        translationX = translationX + (0.5f - anchorX) * screenWidth * shrink,
        translationY = translationY + (clipBottom - screenHeight) * 0.5f * shrink,
        scale = scale - shrink,
        clipBottom = clipBottom,
        progress = sizeP,
        gesture = gesture,
        anchorX = anchorX,
        hold = hold,
        midOpen = midOpen,
        midOpenFade = midOpenFade,
        shapeScale = shapeScale,
        tallSource = tallSource,
    )
}

/**
 * 页面裁剪形状。宽度每次取回调的 `size`，避免分屏或旋转后沿用旧尺寸。
 */
internal class MorphClipShape(
    private val screenCornerRadiusPx: ScreenCornerRadiiPx,
    private val startCornerRadiusPx: Float,
    private val animState: State<MorphAnimState>,
) : Shape {
    private var cachedState: MorphAnimState? = null
    private var cachedSize: Size = Size.Zero
    private var cachedLayoutDirection: LayoutDirection = LayoutDirection.Ltr
    private var cachedDensity: Float = Float.NaN
    private var cachedOutline: Outline? = null
    private var cachedTarget = Size.Zero
    private var cachedRadii: ScreenCornerRadiiPx? = null
    private var cachedRoundedPath: Path? = null
    private var cachedRoundedRect: RoundRect? = null

    /** 复用同一个 Path 承接圆角裁剪，避免整页裁剪每帧新建路径；仅在同一轮廓变化前有效。 */
    internal fun roundedClipPath(rect: RoundRect): Path {
        val cached = cachedRoundedPath
        if (cached != null && cachedRoundedRect == rect) return cached
        val path = cached ?: Path().also { cachedRoundedPath = it }
        path.reset()
        path.addRoundRect(rect)
        cachedRoundedRect = rect
        return path
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val s = animState.value
        val cached = cachedOutline
        if (cached != null &&
            cachedSize == size &&
            cachedLayoutDirection == layoutDirection &&
            cachedDensity == density.density &&
            (s === cachedState || s == cachedState)
        ) {
            return cached
        }
        val outline = computeOutline(s, size, layoutDirection, density)
        cachedState = s
        cachedSize = size
        cachedLayoutDirection = layoutDirection
        cachedDensity = density.density
        cachedOutline = outline
        return outline
    }

    private fun computeOutline(
        s: MorphAnimState,
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val holdEnd = s.hold.coerceIn(0f, HOLD_RADIUS_END_PROGRESS)

        val bottom = if (s.tallSource) {
            s.clipBottom.coerceAtLeast(0f)
        } else if (s.progress >= 1f && s.gesture <= 0f) {
            size.height
        } else {
            s.clipBottom.coerceIn(0f, size.height)
        }
        val targetWidth = if (s.hold > 0f) minOf(size.width, bottom) else size.width
        // 落点后的缩放也作用于圆角，补偿只算到落点时的卡片尺寸。
        val radiusScale = if (s.progress == 0f && s.gesture == 0f) s.shapeScale else s.scale
        val capsuleRadiusPx = targetWidth * radiusScale / 2f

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
            cachedRadii = null
            return Outline.Rectangle(Rect(Offset(targetLeft, 0f), target))
        }
        val gestureCompensate = (1f - s.gesture) / radiusScale + s.gesture
        val frozenCompensate = 1f / s.shapeScale
        val compensate = frozenCompensate * s.midOpenFade + gestureCompensate * (1f - s.midOpenFade)
        // 平移和绕中心回弹只改变外层矩阵。按实际裁切尺寸和补偿后的半径复用 G2 轮廓。
        val radii = radiusPx.scaled(compensate)
        if (cachedTarget == target && cachedRadii == radii && cachedSize == size &&
            cachedDensity == density.density && cachedLayoutDirection == layoutDirection
        ) {
            cachedOutline?.let { return it }
        }
        cachedTarget = target
        cachedRadii = radii
        val outline = radii.toShape(density)
            .createOutline(target, layoutDirection, density)
        if (targetLeft == 0f) return outline
        return Outline.Generic(Path().apply {
            addOutline(outline)
            translate(Offset(targetLeft, 0f))
        })
    }
}

/** 形变控制器；宿主读取 [state] 与 [clipShape] 绘制页面。 */
class MorphTransition internal constructor(
    val state: State<MorphAnimState>,
    val clipShape: Shape,
    val animating: State<Boolean>,
    /** 背景缩放（1 为原始尺寸）。 */
    val backgroundScale: State<Float> = mutableStateOf(1f),
    /** 背景模糊进度（0..1）。 */
    val backgroundBlur: State<Float> = mutableStateOf(0f),
    /** 聚合前的自身背景缩放。 */
    internal val rawBackgroundScale: State<Float> = backgroundScale,
    /** 层序，越大越靠上。 */
    val layerOrder: State<Long> = mutableLongStateOf(0L),
    /** 合并并行背景缩放后的实际源卡缩放。 */
    val sourceScale: State<Float> = mutableStateOf(1f),
    /** 退出末段交接淡出透明度（1 → 0）；可在 `rememberMorphTransition` 传 `exitFade = false` 关闭。 */
    val exitFadeAlpha: State<Float> = mutableStateOf(1f),
    private val onClose: (onBeforeFinish: (() -> Unit)?) -> Unit,
    private val onReopen: () -> Unit = {},
    private val canReopenProvider: () -> Boolean = { false },
    private val aboveBackdropBlurProvider: () -> Float = { 0f },
    private val aboveBackdropDimProvider: () -> Float = { 0f },
    /** 展开时背景缩放与模糊是否都已落定（供快照拉伸带烘焙延后执行）。 */
    internal val backgroundSettled: () -> Boolean = { true },
) {
    /** 协调器监听续开的入口。 */
    internal var reopenListener: (() -> Unit)? = null

    /** 不透明覆盖状态提供方；由 `MorphOverlayPage` 登记，绘制期按需读取，不在组合期订阅。 */
    private var opaqueCoveredState: State<Boolean>? = null

    internal fun bindOpaqueCovered(state: State<Boolean>?) {
        opaqueCoveredState = state
    }

    internal fun unbindOpaqueCovered(state: State<Boolean>) {
        if (opaqueCoveredState === state) opaqueCoveredState = null
    }

    internal fun isOpaqueCovered(): Boolean = opaqueCoveredState?.value ?: false

    /** 当前是否处于可续开的退出动画中。 */
    val canReopen: Boolean get() = canReopenProvider()
    /** 更高层并行形变的模糊进度。 */
    internal fun aboveBackdropBlur(): Float = aboveBackdropBlurProvider()
    /** 更高层并行形变的压暗透明度。 */
    internal fun aboveBackdropDim(): Float = aboveBackdropDimProvider()
    fun close(onBeforeFinish: (() -> Unit)? = null) = onClose(onBeforeFinish)
    /** 从当前位置反向播回全屏，并提升到最上层。 */
    fun reopen() {
        if (!canReopen) return
        onReopen()
        reopenListener?.invoke()
    }
}

/**
 * 记住一套卡片 ⇄ 全屏形变。
 *
 * @param cardLeft / cardTop / cardWidth / cardHeight 源卡片矩形（px）；宽高为 0 时不播放
 * @param screenWidth / screenHeight 坐标基准尺寸（px）
 * @param screenCornerRadius 屏幕物理圆角
 * @param startCornerRadiusDp 源卡片圆角（dp）
 * @param onBackStart 开始收起时回调
 * @param onBack 退出动画与交接淡出结束后回调
 * @param interceptBack 返回被拦截时调用，返回 `true` 表示已处理
 * @param embedded 内嵌模式：直接显示全屏态，不播放动画
 * @param autoStart 为 `false` 时停在起点，由调用方放行
 * @param autoStartSignal 一次性放行信号（协程内收集，不触发组合期读取）
 * @param predictiveBackEnabled 是否启用预测性返回
 * @param speed 时长倍率
 * @param hold / openHold / exitHold 段锁胶囊的锁定进度
 * @param sourceScale 源卡片在当前屏幕上的缩放（1 为原始坐标）
 * @param sourceIds 源标识集合；动画期间隐藏这些源并监听点击续开
 * @param sourceBounds 源矩形覆盖；仅在需要换算到非根坐标系时提供
 * @param exitFade 退出末段交接淡出；默认开启，传 `false` 关闭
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
    /** 退出被续开时回调。 */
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
    /** 源标识集合（全局 id 或带作用域的 [MorphSourceKey]）；形变期间隐藏并监听点击续开。 */
    sourceIds: Set<Any> = emptySet(),
    /** 源卡当前矩形（px）；仅用于非根坐标系换算，默认从已登记源节点解析。 */
    sourceBounds: (() -> Rect?)? = null,
    /** 退出末段交接淡出；默认开启，传 `false` 关闭。 */
    exitFade: Boolean = true,
): MorphTransition {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // 控制器与本地函数只创建一次，入参变化统一走 updatedState 实时读，避免重组时重建包装实例。
    val speedState = rememberUpdatedState(speed)
    val hasCardBoundsState = rememberUpdatedState(cardWidth > 0f && cardHeight > 0f && screenWidth > 0f)
    val exitFadeState = rememberUpdatedState(exitFade)
    fun openMillis(): Int = morphMillis(MORPH_OPEN_MILLIS, speedState.value)
    fun openTransMillis(): Int = morphMillis(MORPH_OPEN_TRANS_MILLIS, speedState.value)
    fun releaseMillis(): Int = morphMillis(MORPH_GESTURE_RELEASE_MILLIS, speedState.value)

    val initial = if (embedded) 1f else 0f
    val animProgress = remember { Animatable(initial) }
    val animTransY = remember { Animatable(initial) }
    val scaleProgress = remember { Animatable(initial) }
    val gestureProgress = remember { Animatable(0f) }
    // 跟手期间只写数值。松手时一次性交还动画，避免每个触摸事件两次 snapTo 和互斥切换。
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var dragScaleProgress by remember { mutableFloatStateOf(0f) }

    suspend fun resumeFromDrag() {
        gestureProgress.snapTo(dragProgress)
        scaleProgress.snapTo(dragScaleProgress)
    }

    val backgroundScaleProgress = remember { Animatable(if (embedded) 1f else 0f) }
    val backgroundBlurProgress = remember { Animatable(if (embedded) 1f else 0f) }

    /** 跟手起手时的缩放进度。 */
    var gestureScaleBase by remember { mutableFloatStateOf(1f) }

    var gestureMidOpen by remember { mutableStateOf(false) }
    var gestureSkipped by remember { mutableStateOf(false) }
    var gestureMidOpenProgress by remember { mutableFloatStateOf(1f) }
    var gestureActive by remember { mutableStateOf(false) }
    var closeFromGesture by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var gestureEdge by remember { mutableIntStateOf(EDGE_NONE) }
    val animatingState = remember { mutableStateOf(false) }
    var closeJob by remember { mutableStateOf<Job?>(null) }
    var reopening by remember { mutableStateOf(false) }
    // 退出末段交接：恢复源卡绘制并淡出整层，避免末帧层级/裁剪切换跳动。
    var sourcesHidden by remember { mutableStateOf(true) }
    val exitFadeAlphaState = remember { mutableFloatStateOf(1f) }
    val hideOwner = remember { Any() }
    val followYRawHolder = remember { floatArrayOf(0f) }
    val gestureAnchorHolder = remember { floatArrayOf(0.5f) }
    val gestureClipGapHolder = remember { floatArrayOf(0f) }
    val gestureLeftHolder = remember { floatArrayOf(Float.NaN) }
    val gestureTopHolder = remember { floatArrayOf(Float.NaN) }
    val gestureTransYHolder = remember { floatArrayOf(Float.NaN) }
    var holdAnchor by remember { mutableStateOf(false) }
    var releaseGesture by remember { mutableFloatStateOf(1f) }
    /** 拖动叠加在背景缩放上的抬升量（0.5 × 手势进度）。 */
    var backgroundFollow by remember { mutableFloatStateOf(0f) }

    val startCornerRadiusPx = startCornerRadiusDp * density.density
    val navigationBackState = rememberNavigationBack()

    // 宿主每帧可能传入新的 lambda 与几何，统一读取最新值。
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
    val sourceIdsState = rememberUpdatedState(sourceIds)
    val exclusions = LocalMorphSourceExclusions.current
    val screenWidthState = rememberUpdatedState(screenWidth)
    val screenHeightState = rememberUpdatedState(screenHeight)
    val embeddedState = rememberUpdatedState(embedded)
    val holdState = rememberUpdatedState(hold)
    val openHoldState = rememberUpdatedState(openHold)
    val exitHoldState = rememberUpdatedState(exitHold)
    val autoStartSignalState = rememberUpdatedState(autoStartSignal)
    // 占位：participant 创建后回填聚合缩放状态，避免组合期读取快照。
    val effectiveSourceScaleHolder = remember { arrayOfNulls<State<Float>>(1) }
    fun currentSourceScale(): Float =
        (effectiveSourceScaleHolder[0]?.value ?: sourceScaleState.value()).coerceIn(0.01f, 1f)

    var settleJob by remember { mutableStateOf<Job?>(null) }
    var handoffJob by remember { mutableStateOf<Job?>(null) }

    // 直接同步排除表，避免等重组导致源卡恢复比 morph 淡出晚一帧。
    fun setSourcesHidden(hidden: Boolean) {
        sourcesHidden = hidden
        if (hidden) {
            exclusions.setHiddenSources(hideOwner, sourceIdsState.value)
        } else {
            exclusions.clearHiddenSources(hideOwner)
        }
    }

    /** 换解时记录上一帧几何，按差值补齐后用短动画收敛。 */
    val handoffPending = remember { booleanArrayOf(false) }
    val lastRendered = remember { arrayOfNulls<MorphAnimState>(1) }
    var dragFrom by remember { mutableStateOf<MorphAnimState?>(null) }
    // 跟手期间固定源卡位置和倍率，松手后再接回实时布局。
    var dragBounds by remember { mutableStateOf(Rect.Zero) }
    var dragSourceScale by remember { mutableFloatStateOf(1f) }
    val dragScaleTarget = remember { floatArrayOf(1f) }
    val handoffDelta = remember { FloatArray(5) }
    var handoffWeight by remember { mutableFloatStateOf(0f) }

    fun resolveSourceBounds(): Rect {
        val left = cardLeftState.value
        val top = cardTopState.value
        val fallback = Rect(left, top, left + cardWidthState.value, top + cardHeightState.value)
        return exclusions.resolveTransitionSourceBounds(
            ids = sourceIdsState.value,
            override = sourceBoundsState.value?.invoke(),
            fallback = fallback,
        ) ?: fallback
    }

    fun needsDragHandoff(): Boolean = dragFrom != null ||
        dragSourceScale != currentSourceScale() || dragBounds != resolveSourceBounds()

    suspend fun foldBackgroundFollow() {
        val lift = backgroundFollow
        if (lift <= 0f) return
        backgroundFollow = 0f
        backgroundScaleProgress.snapTo(
            (backgroundScaleProgress.value - lift).coerceIn(0f, 1f)
        )
    }

    /** 标记一次几何交接，按 [durationMillis] 收敛残差。 */
    fun startHandoff(durationMillis: Int = releaseMillis(), easing: Easing = LinearEasing) {
        // 连续换几何时只保留最新一段驱动权重。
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

    /** 手势取消或返回被拦截：回弹到全屏。 */
    fun settleBack() {
        gestureSkipped = false
        // 开关关闭或系统只发了起始事件时，没有接管动画，取消也不应打断续开。
        if (!gestureActive) return
        settleJob?.cancel()
        gestureActive = false
        if (needsDragHandoff()) {
            dragFrom = null
            startHandoff()
        }
        holdAnchor = gestureMidOpen
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            resumeFromDrag()
            coroutineScope {
                foldBackgroundFollow()
                // 覆盖判定需要精确到 1，最后不到千分之一的行程也要跑完。
                if (animProgress.value < 1f) {
                    val spec = resumeTween(animProgress.value, openMillis(), OpenEase)
                    launch { animProgress.animateTo(1f, spec) }
                }
                if (animTransY.value < 1f) {
                    val spec = resumeTween(animTransY.value, openTransMillis(), TransOpenEase)
                    launch { animTransY.animateTo(1f, spec) }
                }
                val scaleSpec = resumeTween(scaleProgress.value, openMillis(), OpenEase)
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
                                morphMillis(MORPH_BACKGROUND_SCALE_OPEN_MILLIS, speedState.value),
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
                                morphMillis(MORPH_OPEN_MILLIS, speedState.value),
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

    /** 播放退出形变；[onBeforeFinish] 在动画结束、`onBack` 之前调用。 */
    fun playClose(onBeforeFinish: (() -> Unit)?) {
        if (!hasCardBoundsState.value) {
            currentOnBackStart()
            onBeforeFinish?.invoke()
            currentOnBack()
            return
        }
        // 续开途中允许返回直接切换为收起。
        val wasReopening = reopening
        if (animatingState.value && !wasReopening) return
        val fromGesture = gestureActive
        releaseGesture = if (fromGesture) dragProgress.coerceIn(0f, 1f) else 1f
        settleJob?.cancel()
        animatingState.value = true
        gestureActive = false
        gestureSkipped = false
        closing = true
        reopening = false
        closeFromGesture = fromGesture
        if (!fromGesture) {
            // 非手势收起时清除上次手势落点。
            gestureLeftHolder[0] = Float.NaN
            gestureTopHolder[0] = Float.NaN
        }
        if (!fromGesture || needsDragHandoff()) startHandoff()
        dragFrom = null
        currentOnBackStart()

        val speedNow = speedState.value
        val exitFadeNow = exitFadeState.value
        val exitMark = TimeSource.Monotonic.markNow()
        val exitSpec = spring(
            dampingRatio = EXIT_SPRING_DAMPING,
            stiffness = EXIT_SPRING_STIFFNESS * speedNow * speedNow,
            visibilityThreshold = EXIT_SPRING_THRESHOLD,
        )
        val exitTransSpec = spring(
            dampingRatio = EXIT_TRANS_SPRING_DAMPING,
            stiffness = EXIT_TRANS_SPRING_STIFFNESS * speedNow * speedNow,
            visibilityThreshold = EXIT_SPRING_THRESHOLD,
        )
        val closeTotalMillis = maxOf(
            releaseMillis(),
            morphMillis(MORPH_BACKGROUND_SCALE_EXIT_MILLIS, speedNow),
            morphMillis(MORPH_EXIT_BLUR_MILLIS, speedNow),
            settleMillis(animProgress.value, animProgress.velocity, exitSpec),
            settleMillis(animTransY.value, animTransY.velocity, exitTransSpec),
            settleMillis(if (fromGesture) dragScaleProgress else scaleProgress.value, scaleProgress.velocity, exitSpec),
        )
        closeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (fromGesture) resumeFromDrag()
            foldBackgroundFollow()
            // 手势提交保留 gestureProgress，由松手补间收回。
            if (!fromGesture && gestureProgress.value > 0f) gestureProgress.snapTo(0f)
            coroutineScope {
                // 按退出总进度驱动交接；关闭时源卡保持隐藏到卸载。
                if (exitFadeNow) {
                    launch {
                        animate(
                            initialValue = 0f,
                            targetValue = 1f,
                            animationSpec = tween(closeTotalMillis, easing = LinearEasing),
                        ) { progress, _ ->
                            if (progress >= EXIT_FADE_START_PROGRESS) {
                                if (sourcesHidden) setSourcesHidden(false)
                                val fade = ((progress - EXIT_FADE_START_PROGRESS) /
                                    (1f - EXIT_FADE_START_PROGRESS)).coerceIn(0f, 1f)
                                exitFadeAlphaState.floatValue = 1f - fade
                            }
                        }
                        if (sourcesHidden) setSourcesHidden(false)
                        exitFadeAlphaState.floatValue = 0f
                    }
                }
                launch { gestureProgress.animateTo(0f, tween(releaseMillis())) }
                launch {
                    backgroundScaleProgress.animateTo(
                        0f,
                        tween(
                            morphMillis(MORPH_BACKGROUND_SCALE_EXIT_MILLIS, speedNow),
                            easing = OobeCubicOutEasing,
                        ),
                    )
                }
                launch {
                    backgroundBlurProgress.animateTo(
                        0f,
                        tween(morphMillis(MORPH_EXIT_BLUR_MILLIS, speedNow), easing = OobeCubicOutEasing),
                    )
                }
                launch { scaleProgress.animateTo(0f, exitSpec) }
                launch { animProgress.animateTo(0f, exitSpec) }
                launch { animTransY.animateTo(0f, exitTransSpec) }
            }
            val backgroundTotal = morphMillis(MORPH_BACKGROUND_SCALE_EXIT_MILLIS, speedNow)
            val backgroundTail = backgroundTotal - exitMark.elapsedNow().inWholeMilliseconds
            if (backgroundTail > 0) delay(backgroundTail.milliseconds)
            gestureMidOpen = false
            onBeforeFinish?.invoke()
            if (exitFadeNow) {
                if (sourcesHidden) setSourcesHidden(false)
                exitFadeAlphaState.floatValue = 0f
            }
            // 必须复位 animating，否则后续 autoStart 会被拦截。
            animatingState.value = false
            closing = false
            closeJob = null
            currentOnBack()
        }
    }

    /** 处理一帧预测性返回手势进度。 */
    suspend fun onGestureProgress(progress: Float) {
        if (progress <= 0f || embeddedState.value) {
            gestureSkipped = false
            return
        }
        // 续开可被手势打断，收起中保持阻止。
        if (!hasCardBoundsState.value) return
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
            dragFrom = if (wasReopening || settleJob?.isActive == true || handoffWeight > 0f) lastRendered[0] else null
            if (dragFrom != null) {
                handoffJob?.cancel()
                handoffPending[0] = false
                handoffWeight = 0f
            }
            settleJob?.cancel()
            if (wasReopening) {
                // 续开被手势打断：按正常起手重新取基线。
                reopening = false
                closing = false
                closeFromGesture = false
                animatingState.value = false
            }
            followYRawHolder[0] = 0f
            holdAnchor = false
            dragBounds = resolveSourceBounds()
            dragSourceScale = currentSourceScale()
            val ratio = dragBounds.width * dragSourceScale / screenWidthState.value
            gestureLeftHolder[0] = Float.NaN
            gestureTopHolder[0] = Float.NaN
            // 新手势接管尚未收敛的交接时，反算上一帧实际显示的缩放进度。
            val from = dragFrom
            gestureScaleBase = if (from != null) {
                if (animProgress.value < 0f) animProgress.snapTo(0f)
                if (ratio >= FULL_SCALE_EPSILON) {
                    from.scale - ratio * (1f - animProgress.value)
                } else {
                    (from.scale - ratio) / (1f - ratio)
                }
            } else scaleProgress.value
            gestureMidOpen = animProgress.value < FULL_SCALE_EPSILON ||
                animTransY.value < FULL_SCALE_EPSILON
            gestureMidOpenProgress = animProgress.value.coerceAtLeast(MIN_PROGRESS)
            val baseScale = morphScale(ratio, gestureScaleBase, gestureMidOpenProgress)
            dragScaleTarget[0] = morphDragTarget(ratio, gestureScaleBase, baseScale)
            animProgress.stop()
            animTransY.stop()
            scaleProgress.stop()
            gestureProgress.stop()
            backgroundScaleProgress.stop()
            backgroundBlurProgress.stop()
            gestureEdge = navigationBackState.backSwipeEdge()
        }
        gestureActive = true
        val drag = if (gestureMidOpen) interruptedDragProgress(progress) else progress
        dragProgress = drag
        backgroundFollow = PREDICTIVE_BACKGROUND_FOLLOW * drag

        dragScaleProgress = gestureScaleBase + (dragScaleTarget[0] - gestureScaleBase) * drag
    }

    /** 收起途中被点击：取消退出并反向展开。 */
    fun reopen() {
        if (!closing || reopening) return
        reopening = true
        closeJob?.cancel()
        closeJob = null
        setSourcesHidden(true)
        exitFadeAlphaState.floatValue = 1f
        settleJob?.cancel()
        gestureActive = false
        gestureSkipped = false
        holdAnchor = false
        currentOnReopen()
        val remainMillis = resumeOnCurve(animProgress.value, openMillis(), OpenEase).first
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            gestureProgress.stop()
            gestureProgress.snapTo(0f)
            gestureEdge = EDGE_NONE
            // 负半波显示的是源卡整体缩放，续开时两条进度必须一起穿过零点。
            if (animProgress.value < 0f) scaleProgress.snapTo(animProgress.value)
            startHandoff(remainMillis, OpenEase)
            foldBackgroundFollow()
            gestureMidOpen = false
            followYRawHolder[0] = 0f
            closing = false
            closeFromGesture = false
            coroutineScope {
                launch {
                    animProgress.animateTo(1f, resumeTween(animProgress.value, openMillis(), OpenEase))
                }
                launch {
                    animTransY.animateTo(1f, resumeTween(animTransY.value, openTransMillis(), TransOpenEase))
                }
                launch { scaleProgress.animateTo(1f, resumeTween(scaleProgress.value, openMillis(), OpenEase)) }
                launch {
                    backgroundScaleProgress.animateTo(
                        1f,
                        resumeTween(
                            backgroundScaleProgress.value,
                            morphMillis(MORPH_BACKGROUND_SCALE_OPEN_MILLIS, speedState.value),
                            OobeQuartOutEasing,
                        ),
                    )
                }
                launch {
                    backgroundBlurProgress.animateTo(
                        1f,
                        resumeTween(
                            backgroundBlurProgress.value,
                            morphMillis(MORPH_OPEN_MILLIS, speedState.value),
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
        setSourcesHidden(true)
        exitFadeAlphaState.floatValue = 1f
        if (embeddedState.value) {
            scaleProgress.snapTo(1f)
            animProgress.snapTo(1f)
            animTransY.snapTo(1f)
            return@LaunchedEffect
        }
        if (!hasCardBoundsState.value) return@LaunchedEffect
        if (animatingState.value) return@LaunchedEffect
        val signal = autoStartSignalState.value
        if (signal != null) {
            // 在收集器内读取放行状态，避免组合期订阅。
            snapshotFlow { signal() }.first { it }
            if (animatingState.value) return@LaunchedEffect
            closeFromGesture = false
            closing = false
            holdAnchor = false
        } else {
            if (!autoStart) return@LaunchedEffect
            withFrameNanos { }
        }
        launch { scaleProgress.animateTo(1f, tween(openMillis(), easing = OpenEase)) }
        launch { animProgress.animateTo(1f, tween(openMillis(), easing = OpenEase)) }
        launch { animTransY.animateTo(1f, tween(openTransMillis(), easing = TransOpenEase)) }
        launch {
            backgroundScaleProgress.animateTo(
                1f,
                tween(
                    morphMillis(MORPH_BACKGROUND_SCALE_OPEN_MILLIS, speedState.value),
                    easing = OobeQuartOutEasing,
                ),
            )
        }
        launch {
            backgroundBlurProgress.animateTo(
                1f,
                tween(morphMillis(MORPH_OPEN_MILLIS, speedState.value), easing = OobeQuartOutEasing),
            )
        }
    }

    val rawBackgroundScaleState = remember {
        derivedStateOf {
            val base = 1f + (MORPH_BACKGROUND_SHRINK - 1f) * backgroundScaleProgress.value
            // 拖动时叠回一部分缩放，松手后收回。
            val lift = (1f - MORPH_BACKGROUND_SHRINK) * backgroundFollow
            (base + lift).coerceAtMost(1f)
        }
    }
    val rawBackgroundBlurState = remember { derivedStateOf { backgroundBlurProgress.value } }

    val rawAnimState = remember {
        derivedStateOf {
            val width = screenWidthState.value
            val height = screenHeightState.value
            val bounds = if (gestureActive) dragBounds else resolveSourceBounds()
            val f = if (gestureActive) dragSourceScale else currentSourceScale()
            val sourceWidth = bounds.width * f
            val sourceHeight = bounds.height * f
            val sourceLeft = width * 0.5f + (bounds.left - width * 0.5f) * f
            val sourceTop = height * 0.5f + (bounds.top - height * 0.5f) * f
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
                scaleProgress = if (gestureActive) dragScaleProgress else scaleProgress.value,
                gesture = if (gestureActive) dragProgress else gestureProgress.value,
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
                dragFrom = dragFrom,
            )
            val solved = solveMorphFrame(frame)
            if (handoffPending[0]) {
                val from = lastRendered[0] ?: solved
                handoffDelta[0] = from.translationX + width * from.anchorX * (1f - from.scale) -
                    (solved.translationX + width * solved.anchorX * (1f - solved.scale))
                handoffDelta[1] = from.translationY + 0.5f * height * (1f - from.scale) -
                    (solved.translationY + 0.5f * height * (1f - solved.scale))
                handoffDelta[2] = from.clipBottom - solved.clipBottom
                handoffDelta[3] = from.shapeScale - solved.shapeScale
                handoffDelta[4] = from.scale - solved.scale
                handoffPending[0] = false
            }
            val weight = handoffWeight
            val state = if (weight != 0f) {
                // 同步补偿缩放锚点，保持可见左上角不动。
                val scale = (solved.scale + handoffDelta[4] * weight).coerceAtLeast(MIN_SCALE)
                val delta = scale - solved.scale
                solved.copy(
                    scale = scale,
                    translationX = solved.translationX + handoffDelta[0] * weight + width * solved.anchorX * delta,
                    translationY = solved.translationY + handoffDelta[1] * weight + height * 0.5f * delta,
                    clipBottom = solved.clipBottom + handoffDelta[2] * weight,
                    shapeScale = solved.shapeScale + handoffDelta[3] * weight,
                )
            } else {
                solved
            }
            lastRendered[0] = state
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

    // 同一排除集合内的形变自动并行：背景聚合，后开始的层压暗并模糊下层。
    val participation = rememberMorphParticipation(
        exclusions = exclusions,
        isActive = {
            closing || reopening || gestureActive ||
                animProgress.value < 1f || scaleProgress.value < 1f ||
                animTransY.value < 1f ||
                backgroundScaleProgress.value < 1f ||
                backgroundBlurProgress.value < 1f
        },
        rawScale = { rawBackgroundScaleState.value },
        rawBlur = { rawBackgroundBlurState.value },
        // 聚合只读进度，不触发依赖源卡倍率的几何求解。
        rawDim = {
            if (embeddedState.value || !hasCardBoundsState.value) 0f
            else animProgress.value.coerceIn(0f, 1f) * MORPH_BACKGROUND_DIM
        },
        rawState = rawAnimState,
        baseSourceScale = { sourceScaleState.value() },
        visibility = { exitFadeAlphaState.floatValue },
    )
    val participant = participation.participant
    val animState = participation.state
    effectiveSourceScaleHolder[0] = participation.sourceScale

    val clipShape = remember(screenCornerRadius, startCornerRadiusPx) {
        MorphClipShape(screenCornerRadius, startCornerRadiusPx, animState)
    }

    val transition = remember(
        animState,
        clipShape,
        animatingState,
        participation,
        participant,
        rawBackgroundScaleState,
        exitFadeAlphaState,
        exclusions,
        hideOwner,
    ) {
        MorphTransition(
            state = animState,
            clipShape = clipShape,
            animating = animatingState,
            backgroundScale = participation.backgroundScale,
            backgroundBlur = participation.backgroundBlur,
            rawBackgroundScale = rawBackgroundScaleState,
            layerOrder = participant.orderState,
            sourceScale = participation.sourceScale,
            exitFadeAlpha = exitFadeAlphaState,
            onClose = { playClose(it) },
            onReopen = {
                exclusions.promoteParticipant(participant)
                reopen()
            },
            canReopenProvider = { closing && !reopening },
            // 即使本页已落定，新的上层形变仍需压暗并模糊本页。
            aboveBackdropBlurProvider = { exclusions.aboveBlur(participant) },
            aboveBackdropDimProvider = { exclusions.aboveDim(participant) },
            backgroundSettled = {
                backgroundScaleProgress.value >= 1f && backgroundBlurProgress.value >= 1f
            },
        )
    }
    // 仅层序最高的参与者处理返回，避免下层或退出中的会话抢占。
    navigationBackState.handler(
        enabled = !embedded && exclusions.isTopParticipant(participant),
        onBackCancelled = { settleBack() },
        onBackCompleted = {
            when {
                animatingState.value && !reopening -> Unit
                currentInterceptBack() -> settleBack()
                !hasCardBoundsState.value -> {
                    currentOnBackStart()
                    currentOnBack()
                }
                else -> playClose(null)
            }
        },
    )

    // 形变生命周期内隐藏源卡；交接淡出开始时恢复源卡绘制。
    // 只挂在 effect 里读状态，不在组合期订阅，避免退出淡出起点把整页拖进重组。
    fun currentHiddenSourceIds(): Set<Any> =
        if (sourcesHidden) sourceIdsState.value else emptySet()
    DisposableEffect(exclusions, hideOwner) {
        exclusions.setHiddenSources(hideOwner, currentHiddenSourceIds())
        onDispose {
            exclusions.clearHiddenSources(hideOwner)
            exclusions.unregisterMorph(hideOwner)
            exclusions.unregisterParticipant(participant)
        }
    }
    // 登记续开监听与自动并行参与者。
    SideEffect {
        exclusions.setHiddenSources(hideOwner, currentHiddenSourceIds())
        exclusions.registerMorph(hideOwner, sourceIdsState.value, transition)
        exclusions.registerParticipant(participant)
    }
    return transition
}

/** 形变与并行组的聚合结果。 */
internal class MorphParticipation internal constructor(
    val participant: MorphParticipant,
    val sourceScale: State<Float>,
    val backgroundScale: State<Float>,
    val backgroundBlur: State<Float>,
    val state: State<MorphAnimState>,
)

/** 创建参与者，并按同组其他形变聚合背景与源缩放。 */
@Composable
internal fun rememberMorphParticipation(
    exclusions: MorphSourceExclusions,
    isActive: () -> Boolean,
    rawScale: () -> Float,
    rawBlur: () -> Float,
    rawDim: () -> Float,
    rawState: State<MorphAnimState>,
    baseSourceScale: () -> Float,
    visibility: () -> Float = { 1f },
    contributesWhenInactive: Boolean = false,
): MorphParticipation {
    val participant = remember {
        MorphParticipant(
            initialOrder = exclusions.nextParticipantOrder(),
            isActive = isActive,
            rawScale = rawScale,
            rawBlur = rawBlur,
            rawDim = rawDim,
            visibility = visibility,
            contributesWhenInactive = contributesWhenInactive,
        )
    }
    val sourceScale = remember {
        derivedStateOf {
            minOf(
                baseSourceScale().coerceIn(0.01f, 1f),
                exclusions.otherScale(participant),
            )
        }
    }
    val backgroundScale = remember {
        derivedStateOf {
            val raw = rawScale()
            if (participant.isActive()) exclusions.aggregateScale(participant, raw) else raw
        }
    }
    val backgroundBlur = remember {
        derivedStateOf {
            val raw = rawBlur()
            if (participant.isActive()) exclusions.aggregateBlur(participant, raw) else raw
        }
    }
    val state = remember {
        derivedStateOf {
            val raw = rawState.value
            if (participant.isActive()) {
                val dim = exclusions.aggregateDim(participant, rawDim())
                if (dim == raw.bgAlpha) raw else raw.copy(bgAlpha = dim)
            } else {
                raw
            }
        }
    }
    return remember(participant, sourceScale, backgroundScale, backgroundBlur, state) {
        MorphParticipation(participant, sourceScale, backgroundScale, backgroundBlur, state)
    }
}

/** 按当前形变状态裁剪页面内容，需在绘制阶段调用。 */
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
        is Outline.Rounded -> {
            val roundedShape = morph.clipShape as? MorphClipShape
            val path = roundedShape?.roundedClipPath(outline.roundRect)
                ?: Path().apply { addRoundRect(outline.roundRect) }
            clipPath(path) {
                this@drawWithContent.drawContent()
            }
        }
        is Outline.Generic -> clipPath(outline.path) { this@drawWithContent.drawContent() }
    }
}
