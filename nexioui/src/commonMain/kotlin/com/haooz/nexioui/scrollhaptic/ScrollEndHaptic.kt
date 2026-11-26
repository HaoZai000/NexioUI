// 派生自 compose-miuix-ui（Apache-2.0），已按 NexioUI 的 API 与包结构重写。

package com.haooz.nexioui.scrollhaptic

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScrollModifierNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

private const val PRE_SCROLL_RESET_THRESHOLD = 1.0f
private const val POST_FLING_AVAILABLE_VELOCITY_THRESHOLD = 1.0f
private const val POST_FLING_CONSUMED_VELOCITY_THRESHOLD = 25.0f

/** 滚动列表甩到边界时触发一次触感反馈。[orientation] 与滚动方向保持一致。 */
fun Modifier.scrollEndHaptic(
    hapticFeedbackType: HapticFeedbackType = HapticFeedbackType.TextHandleMove,
    orientation: Orientation = Orientation.Vertical,
): Modifier = this.then(ScrollEndHapticElement(hapticFeedbackType, orientation))

private class ScrollEndHapticNode(
    private var hapticFeedbackType: HapticFeedbackType,
    private var orientation: Orientation,
) : DelegatingNode(),
    CompositionLocalConsumerModifierNode,
    NestedScrollConnection {

    private val hapticFeedback: HapticFeedback
        get() = currentValueOf(LocalHapticFeedback)

    private enum class ScrollEndHapticState {
        /** Not scrolled to the boundary. */
        Idle,

        /** Scrolled to the top boundary. */
        TopBoundaryHit,

        /** Scrolled to the bottom boundary. */
        BottomBoundaryHit,
    }

    private var scrollEndHapticState = ScrollEndHapticState.Idle

    private val Offset.axis: Float
        get() = if (orientation == Orientation.Vertical) y else x

    private val Velocity.axis: Float
        get() = if (orientation == Orientation.Vertical) y else x

    private fun Float.filter(tolerance: Float): Boolean = abs(this) < tolerance

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!isAttached) return Offset.Zero
        val delta = available.axis
        // Reset state when scrolling from a boundary into content.
        if (scrollEndHapticState == ScrollEndHapticState.TopBoundaryHit && delta < -PRE_SCROLL_RESET_THRESHOLD) {
            scrollEndHapticState = ScrollEndHapticState.Idle
        } else if (scrollEndHapticState == ScrollEndHapticState.BottomBoundaryHit && delta > PRE_SCROLL_RESET_THRESHOLD) {
            scrollEndHapticState = ScrollEndHapticState.Idle
        }
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (!isAttached) return Velocity.Zero
        val availableAxis = available.axis
        val consumedAxis = consumed.axis
        // Flinging beyond the top/left boundary.
        if (availableAxis > POST_FLING_AVAILABLE_VELOCITY_THRESHOLD &&
            !consumedAxis.filter(POST_FLING_CONSUMED_VELOCITY_THRESHOLD)
        ) {
            if (scrollEndHapticState != ScrollEndHapticState.TopBoundaryHit) {
                hapticFeedback.performHapticFeedback(hapticFeedbackType)
                scrollEndHapticState = ScrollEndHapticState.TopBoundaryHit
            }
        }
        // Flinging beyond the bottom/right boundary.
        else if (availableAxis < -POST_FLING_AVAILABLE_VELOCITY_THRESHOLD &&
            !consumedAxis.filter(POST_FLING_CONSUMED_VELOCITY_THRESHOLD)
        ) {
            if (scrollEndHapticState != ScrollEndHapticState.BottomBoundaryHit) {
                hapticFeedback.performHapticFeedback(hapticFeedbackType)
                scrollEndHapticState = ScrollEndHapticState.BottomBoundaryHit
            }
        }
        return Velocity.Zero
    }

    override fun onAttach() {
        delegate(nestedScrollModifierNode(this, null))
    }

    override fun onDetach() {
        super.onDetach()
        scrollEndHapticState = ScrollEndHapticState.Idle
    }

    fun update(hapticFeedbackType: HapticFeedbackType, orientation: Orientation) {
        this.hapticFeedbackType = hapticFeedbackType
        this.orientation = orientation
    }
}

private data class ScrollEndHapticElement(
    private val hapticFeedbackType: HapticFeedbackType,
    private val orientation: Orientation,
) : ModifierNodeElement<ScrollEndHapticNode>() {
    override fun create() = ScrollEndHapticNode(hapticFeedbackType, orientation)

    override fun update(node: ScrollEndHapticNode) {
        node.update(hapticFeedbackType, orientation)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "scrollEndHaptic"
        properties["hapticFeedbackType"] = hapticFeedbackType
        properties["orientation"] = orientation
    }
}
