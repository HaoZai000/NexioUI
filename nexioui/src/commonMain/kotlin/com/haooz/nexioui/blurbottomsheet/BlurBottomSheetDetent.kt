package com.haooz.nexioui.blurbottomsheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** 弹窗吸附档位。 */
internal enum class BlurBottomSheetDetent {
    CONTENT,
    EXPANDED,
    DISMISS,
}

/** 根据当前展开比例、收起位移与速度决定落点。 */
internal fun resolveBlurBottomSheetDetent(
    expansionFraction: Float,
    dismissOffsetPx: Float,
    velocityY: Float,
    velocityThresholdPx: Float,
    dismissThresholdPx: Float,
    /** 打开即全屏：只有「满高 + 下拉关闭」两态*/
    alwaysExpanded: Boolean = false,
): BlurBottomSheetDetent {
    if (dismissOffsetPx > dismissThresholdPx) return BlurBottomSheetDetent.DISMISS
    if (expansionFraction <= 0.001f && velocityY > velocityThresholdPx) {
        return BlurBottomSheetDetent.DISMISS
    }
    if (velocityY < -velocityThresholdPx) return BlurBottomSheetDetent.EXPANDED
    if (velocityY > velocityThresholdPx) {
        return if (alwaysExpanded) BlurBottomSheetDetent.DISMISS else BlurBottomSheetDetent.CONTENT
    }
    return if (expansionFraction >= 0.5f) {
        BlurBottomSheetDetent.EXPANDED
    } else {
        BlurBottomSheetDetent.CONTENT
    }
}

/** 内容当前是否处于展开（全屏）状态。 */
val LocalBlurBottomSheetContentExpanded = compositionLocalOf { false }

/**
 * 弹窗的展开 / 收起状态机。
 *
 * 拖动时累加位移，松手后由弹簧吸附到内容高度或全屏高度，超过阈值则关闭。
 */
@Stable
class BlurBottomSheetDetentState {
    var alwaysExpanded: Boolean = false
    private val dragExpansion = mutableFloatStateOf(0f)
    private val settleExpansion = Animatable(0f)
    private val dragDismissOffset = mutableFloatStateOf(0f)
    private val settleDismissOffset = Animatable(0f)

    /** 内容自然高度：由 [blurBottomSheetDetentHeight] 在测量阶段汇报 */
    val naturalHeightPx = mutableIntStateOf(0)
    /** 收起态的显示高度：向 [naturalHeightPx] 弹簧收敛 */
    private val animatedCollapsedHeight = Animatable(0f)

    val displayCollapsedHeightPx: Float
        get() = animatedCollapsedHeight.value

    private var expansionRangePx = 0

    val expansionFraction: Float
        get() = (dragExpansion.floatValue + settleExpansion.value).coerceIn(0f, 1f)

    val dismissOffsetPx: Float
        get() = (dragDismissOffset.floatValue + settleDismissOffset.value).coerceAtLeast(0f)

    fun reportNaturalHeight(heightPx: Int) {
        if (heightPx > 0 && naturalHeightPx.intValue != heightPx) {
            naturalHeightPx.intValue = heightPx
        }
    }

    suspend fun observeNaturalHeightAndSync() {
        snapshotFlow { naturalHeightPx.intValue }
            .distinctUntilChanged()
            .collectLatest { target ->
                if (target > 0) syncCollapsedHeight()
            }
    }

    /** 把显示高度收敛到当前的自然高度 */
    suspend fun syncCollapsedHeight() {
        val target = naturalHeightPx.intValue
        if (target <= 0) return
        if (animatedCollapsedHeight.value <= 0f) {
            animatedCollapsedHeight.snapTo(target.toFloat())
        } else if (animatedCollapsedHeight.value.roundToInt() != target) {
            animatedCollapsedHeight.animateTo(
                targetValue = target.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.9f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }
    /** 打开时设定初始档位：1f = 直接满高（不再随内容高度变化）。 */
    suspend fun setInitialExpansion(fraction: Float) {
        settleExpansion.snapTo(fraction.coerceIn(0f, 1f))
    }

    fun updateExpansionRange(maxHeightPx: Int) {
        expansionRangePx = if (alwaysExpanded) {
            0
        } else {
            (maxHeightPx - naturalHeightPx.intValue).coerceAtLeast(0)
        }
    }

    suspend fun reset() {
        settleExpansion.stop()
        settleDismissOffset.stop()
        settleExpansion.snapTo(0f)
        settleDismissOffset.snapTo(0f)
        animatedCollapsedHeight.stop()
        animatedCollapsedHeight.snapTo(0f)
        naturalHeightPx.intValue = 0
        dragExpansion.floatValue = 0f
        dragDismissOffset.floatValue = 0f
        expansionRangePx = 0
    }

    suspend fun beginDrag() {
        val pendingExpansion = expansionFraction
        val pendingDismissOffset = dismissOffsetPx
        settleExpansion.stop()
        settleDismissOffset.stop()
        settleExpansion.snapTo(0f)
        settleDismissOffset.snapTo(0f)
        dragExpansion.floatValue = pendingExpansion
        dragDismissOffset.floatValue = pendingDismissOffset
    }

    fun dragBy(deltaY: Float) {
        var remaining = deltaY
        var expansion = expansionFraction
        var dismissOffset = dismissOffsetPx
        val range = expansionRangePx.toFloat()

        if (remaining < 0f) {
            val restoredOffset = minOf(-remaining, dismissOffset)
            dismissOffset -= restoredOffset
            remaining += restoredOffset
            if (range > 0f) expansion = (expansion - remaining / range).coerceIn(0f, 1f)
        } else if (remaining > 0f) {
            if (range > 0f) {
                val collapsedDistance = expansion * range
                val collapseDistance = minOf(remaining, collapsedDistance)
                expansion = (expansion - collapseDistance / range).coerceIn(0f, 1f)
                remaining -= collapseDistance
            }
            dismissOffset += remaining
        }

        dragExpansion.floatValue = expansion
        dragDismissOffset.floatValue = dismissOffset
    }

    suspend fun settle(
        velocityY: Float,
        velocityThresholdPx: Float,
        dismissThresholdPx: Float,
        onDismiss: () -> Unit,
    ) {
        val target = resolveBlurBottomSheetDetent(
            expansionFraction = expansionFraction,
            dismissOffsetPx = dismissOffsetPx,
            velocityY = velocityY,
            velocityThresholdPx = velocityThresholdPx,
            dismissThresholdPx = dismissThresholdPx,
            alwaysExpanded = alwaysExpanded,
        )
        if (target == BlurBottomSheetDetent.DISMISS) {
            onDismiss()
            return
        }

        val startExpansion = expansionFraction
        val startDismissOffset = dismissOffsetPx
        val targetExpansion = if (target == BlurBottomSheetDetent.EXPANDED) 1f else 0f
        val initialVelocity = if (expansionRangePx > 0) {
            (-velocityY / expansionRangePx).coerceIn(-4f, 4f)
        } else {
            0f
        }
        dragExpansion.floatValue = 0f
        dragDismissOffset.floatValue = 0f
        settleExpansion.snapTo(startExpansion)
        settleDismissOffset.snapTo(startDismissOffset)
        coroutineScope {
            launch {
                settleExpansion.animateTo(
                    targetValue = targetExpansion,
                    animationSpec = spring(
                        dampingRatio = 0.9f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    initialVelocity = initialVelocity,
                )
            }
            launch {
                settleDismissOffset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.9f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
        }
    }
}

/** 按展开比例在内容高度与可用最大高度之间取当前高度。 */
fun Modifier.blurBottomSheetDetentHeight(
    state: BlurBottomSheetDetentState,
): Modifier = layout { measurable, constraints ->
    val maxHeight = constraints.maxHeight
    val naturalPlaceable = measurable.measure(constraints.copy(minHeight = 0))
    val natural = naturalPlaceable.height
    val fraction = state.expansionFraction
    val isContentStretched = fraction > 0.001f && natural >= maxHeight
    if (state.alwaysExpanded) {
        state.reportNaturalHeight(maxHeight)
    } else if (!isContentStretched) {
        state.reportNaturalHeight(natural)
    }
    state.updateExpansionRange(maxHeight)

    val collapsed = state.displayCollapsedHeightPx.let {
        // 还没收敛出收起高度时先用自然高度，避免第一帧把内容压成 0
        if (it <= 0.5f) natural.toFloat() else it
    }
    val target = if (fraction <= 0.001f) {
        collapsed
    } else {
        collapsed + (maxHeight - collapsed) * fraction
    }.roundToInt().coerceIn(0, maxHeight)

    if (target == natural) {
        // 静止态：内容自己就是这个高度，那一次自然测量直接拿来用
        layout(naturalPlaceable.width, natural) { naturalPlaceable.place(0, 0) }
    } else {
        val placeable = measurable.measure(
            constraints.copy(minHeight = target, maxHeight = target)
        )
        layout(placeable.width, target) { placeable.place(0, 0) }
    }
}
