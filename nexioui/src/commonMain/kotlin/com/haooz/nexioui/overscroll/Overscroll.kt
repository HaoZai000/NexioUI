// 派生自 compose-miuix-ui（Apache-2.0），已按 NexioUI 的 API 与包结构重写。

package com.haooz.nexioui.overscroll

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScrollModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import com.haooz.nexioui.scrolledge.ScrollEdgeSource
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 越界滚动状态：是否正在越界，以及当前越界位移（正值为向下/向右）。 */
class OverScrollState {
    var isOverScrollActive by mutableStateOf(false)
        internal set

    /** 超出滚动偏移量，正值表示向下超出，负值表示向上超出 */
    var offset by mutableFloatStateOf(0f)
        internal set
}

/** 当前作用域的越界状态；配合 [overScrollVertical] / [overScrollHorizontal] 使用。 */
val LocalOverScrollState = compositionLocalOf { OverScrollState() }

/**
 * 给可垂直滚动容器加上弹簧越界回弹。
 *
 * @param edge 把真实回弹位移上报给它（材质判据据此认为「内容被顶出边缘」）；不传只保留回弹。
 */
@Stable
fun Modifier.overScrollVertical(
    edge: com.haooz.nexioui.scrolledge.ScrollEdgeState? = null,
    nestedScrollToParent: Boolean = true,
    isEnabled: () -> Boolean = { isOverScrollPlatformEnabled() },
): Modifier = overScrollOutOfBound(
    isVertical = true,
    edge = edge,
    nestedScrollToParent = nestedScrollToParent,
    isEnabled = isEnabled,
)

/** 给可水平滚动容器加上弹簧越界回弹。 */
@Stable
fun Modifier.overScrollHorizontal(
    nestedScrollToParent: Boolean = true,
    isEnabled: () -> Boolean = { isOverScrollPlatformEnabled() },
): Modifier = overScrollOutOfBound(
    isVertical = false,
    nestedScrollToParent = nestedScrollToParent,
    isEnabled = isEnabled,
)

@Stable
fun Modifier.overScrollOutOfBound(
    isVertical: Boolean = true,
    edge: com.haooz.nexioui.scrolledge.ScrollEdgeState? = null,
    nestedScrollToParent: Boolean = true,
    isEnabled: () -> Boolean = { isOverScrollPlatformEnabled() },
): Modifier {
    if (!isEnabled()) return this
    // 不在这里叠 clipToBounds：裁剪由 OverscrollNode.measure 的图层按位移方向决定。
    return this.then(OverscrollElement(isVertical, nestedScrollToParent, edge))
}

private data class OverscrollElement(
    val isVertical: Boolean,
    val nestedScrollToParent: Boolean,
    val edge: com.haooz.nexioui.scrolledge.ScrollEdgeState?,
) : ModifierNodeElement<OverscrollNode>() {
    override fun create(): OverscrollNode = OverscrollNode(isVertical, nestedScrollToParent, edge)
    override fun update(node: OverscrollNode) {
        node.update(isVertical, nestedScrollToParent, edge)
        node.invalidatePlacement()
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "overScrollOutOfBound"
        properties["isVertical"] = isVertical
        properties["nestedScrollToParent"] = nestedScrollToParent
    }
}

private class OverscrollNode(
    isVertical: Boolean,
    nestedScrollToParent: Boolean,
    edge: com.haooz.nexioui.scrolledge.ScrollEdgeState?,
) : DelegatingNode(), CompositionLocalConsumerModifierNode, LayoutModifierNode, NestedScrollConnection {

    private val localDensity: Density get() = currentValueOf(LocalDensity)
    private val windowInfo: WindowInfo get() = currentValueOf(LocalWindowInfo)
    private val overScrollState: OverScrollState get() = currentValueOf(LocalOverScrollState)

    private val engine = OverscrollEngine(isVertical, nestedScrollToParent)

    /** 上报通道：一个容器一个，把「内容被顶出边缘多少像素」交给边缘状态。 */
    private val edgeSink = ScrollEdgeSource(reportsScroll = false)

    /** 当前绑定的边缘状态。可能随组合变化（如分页只让当前页接管），所以不能是构造时定死。 */
    private var boundEdge: com.haooz.nexioui.scrolledge.ScrollEdgeState? = null
    private var requestedEdge: com.haooz.nexioui.scrolledge.ScrollEdgeState? = edge

    init {
        engine.onOffsetChanged = { offset ->
            edgeSink.overScrollPx = offset
            overScrollState.offset = offset
        }
    }

    override fun onAttach() {
        super.onAttach()
        engine.attached = true
        engine.invalidatePlacement = { invalidatePlacement() }
        engine.launchAnimation = { block -> coroutineScope.launch(block = block) }
        engine.onActiveChanged = { active ->
            if (overScrollState.isOverScrollActive != active) {
                overScrollState.isOverScrollActive = active
            }
        }
        engine.prepare(localDensity, windowInfo)
        bindEdge()
        delegate(nestedScrollModifierNode(this, engine.dispatcher))
    }

    override fun onDetach() {
        super.onDetach()
        engine.attached = false
        engine.reset()
        boundEdge?.detach(edgeSink)
        boundEdge = null
        overScrollState.isOverScrollActive = false
        overScrollState.offset = 0f
        engine.invalidatePlacement = null
        engine.launchAnimation = null
        engine.onActiveChanged = null
    }

    fun update(isVertical: Boolean, nestedScrollToParent: Boolean, edge: com.haooz.nexioui.scrolledge.ScrollEdgeState?) {
        engine.isVertical = isVertical
        engine.nestedScrollToParent = nestedScrollToParent
        requestedEdge = edge
        if (!isAttached) return
        engine.prepare(localDensity, windowInfo)
        bindEdge()
    }

    private fun bindEdge() {
        if (!isAttached || requestedEdge === boundEdge) return
        boundEdge?.detach(edgeSink)
        boundEdge = requestedEdge
        requestedEdge?.attach(edgeSink)
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        engine.prepare(localDensity, windowInfo)
        val placeable = measurable.measure(constraints)
        // 与 ScrollEdgeNode 同一条规则：铺满可用高度时两侧都裁，否则只裁向上那一侧。
        val fillsAvailable = constraints.hasBoundedHeight && placeable.height >= constraints.maxHeight
        return layout(placeable.width, placeable.height) {
            val roundedOffset = engine.roundedOffset()
            if (roundedOffset == 0f) {
                // 静止时不建图层，省掉逐帧合成开销。
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    if (engine.isVertical) translationY = roundedOffset
                    else translationX = roundedOffset
                    clip = roundedOffset < 0f || fillsAvailable
                }
            }
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        engine.onPreScroll(available, source)

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        engine.onPostScroll(consumed, available, source)

    override suspend fun onPreFling(available: Velocity): Velocity = engine.onPreFling(available)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        engine.onPostFling(consumed, available)
}

/**
 * 越界回弹的全部物理与手势状态。
 *
 * 只做计算，不碰组合与布局：宿主（[OverscrollNode] / `ScrollEdgeNode`）负责摆放位移与上报。
 * 物理参数与 compose-miuix-ui 的原始实现一致。
 */
internal class OverscrollEngine(
    var isVertical: Boolean,
    var nestedScrollToParent: Boolean,
) {
    val dispatcher = NestedScrollDispatcher()

    var attached = false

    /** 位移变化回调：宿主据此上报真实回弹量。 */
    var onOffsetChanged: ((Float) -> Unit)? = null

    /** 越界状态翻转回调。 */
    var onActiveChanged: ((Boolean) -> Unit)? = null

    /** 请求重新摆放。 */
    var invalidatePlacement: (() -> Unit)? = null

    /** 宿主协程作用域，弹簧动画挂在上面。 */
    var launchAnimation: ((suspend CoroutineScope.() -> Unit) -> Job)? = null

    private val springEngine = SpringEngine()
    private var animationJob: Job? = null
    private val offsetThreshold = 1f
    private var lastPlacedOffset = 0f
    private var rawTouchAccumulation = 0f
    private var scrollRange: Float = 0f
    private var cachedScrollRangeDensity: Density? = null
    private var cachedScrollRangeWindowInfo: WindowInfo? = null

    var offset = 0f
        private set(value) {
            if (field != value) {
                field = value
                onOffsetChanged?.invoke(value)
                val rounded = round(value)
                if (rounded != lastPlacedOffset) {
                    lastPlacedOffset = rounded
                    invalidatePlacement?.invoke()
                }
            }
        }

    fun roundedOffset(): Float = round(offset)

    fun prepare(density: Density, windowInfo: WindowInfo) {
        if (density == cachedScrollRangeDensity && windowInfo == cachedScrollRangeWindowInfo) return
        cachedScrollRangeDensity = density
        cachedScrollRangeWindowInfo = windowInfo
        scrollRange = with(density) {
            if (isVertical) windowInfo.containerSize.height.toFloat()
            else windowInfo.containerSize.width.toFloat()
        }
    }

    /**
     * 直接给定阻尼基准长度（px）。有真实容器的宿主（`ScrollEdgeNode`）用它代替 [prepare]：
     * 幅度按容器高度算，容器比窗口矮时跟着收窄。
     */
    fun setRange(px: Float) {
        if (px > 0f && px != scrollRange) scrollRange = px
    }

    fun reset() {
        offset = 0f
        rawTouchAccumulation = 0f
        onActiveChanged?.invoke(false)
    }

    private fun publishActive() {
        val isActive = abs(offset) > offsetThreshold
        onActiveChanged?.invoke(isActive)
    }

    private fun startSpringAnimation(initialVelocity: Float = 0f) {
        if (abs(offset) <= offsetThreshold && initialVelocity == 0f) {
            reset()
            return
        }
        animationJob?.cancel()
        animationJob = launchAnimation?.invoke {
            springEngine.runSettleAnimation(
                startValue = offset,
                initialVelocity = initialVelocity,
                onFrame = { currentPos -> offset = currentPos },
                onSettle = { if (abs(offset) <= offsetThreshold) reset() },
            )
        }
    }

    private fun applyDrag(delta: Float) {
        // scrollRange 为 0 时阻尼公式会算出 NaN，NaN 传进 layout 整页就画不出来。
        if (delta == 0f || scrollRange <= 0f) return
        rawTouchAccumulation += delta
        rawTouchAccumulation = rawTouchAccumulation.coerceIn(-scrollRange, scrollRange)
        val normalized = min(abs(rawTouchAccumulation) / scrollRange, 1.0f)
        val dampedDist = SpringMath.obtainDampingDistance(normalized, scrollRange)
        offset = sign(rawTouchAccumulation) * dampedDist
    }

    private fun syncRawAccumulationFromOffset() {
        if (scrollRange <= 0f) return
        rawTouchAccumulation = sign(offset) * SpringMath.obtainTouchDistance(offset, scrollRange)
    }

    fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!attached) return Offset.Zero
        publishActive()
        if (source != NestedScrollSource.UserInput) return dispatcher.dispatchPreScroll(available, source)
        if (animationJob?.isActive == true) syncRawAccumulationFromOffset()
        animationJob?.cancel()
        val parentConsumed = if (nestedScrollToParent) dispatcher.dispatchPreScroll(available, source) else Offset.Zero
        val realAvailable = available - parentConsumed
        val delta = if (isVertical) realAvailable.y else realAvailable.x
        if (abs(offset) <= offsetThreshold || sign(delta) == sign(rawTouchAccumulation)) return parentConsumed
        if (sign(delta) != sign(rawTouchAccumulation)) {
            val actualConsumed = if (abs(rawTouchAccumulation) <= abs(delta)) -rawTouchAccumulation else delta
            if (abs(rawTouchAccumulation) <= abs(delta)) reset() else applyDrag(actualConsumed)
            return if (isVertical) Offset(parentConsumed.x, actualConsumed + parentConsumed.y)
            else Offset(actualConsumed + parentConsumed.x, parentConsumed.y)
        }
        applyDrag(delta)
        return if (isVertical) Offset(parentConsumed.x, available.y) else Offset(available.x, parentConsumed.y)
    }

    fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!attached) return Offset.Zero
        publishActive()
        val parentConsumed = if (nestedScrollToParent) {
            dispatcher.dispatchPostScroll(consumed, available, source)
        } else {
            Offset.Zero
        }
        if (source != NestedScrollSource.UserInput) {
            val edgeLeftover = if (isVertical) available.y else available.x
            val consumedAxis = if (isVertical) consumed.y else consumed.x
            if (abs(consumedAxis) < 1.5f && abs(edgeLeftover) > 0.5f) {
                animationJob?.cancel()
                applyDrag(edgeLeftover * 0.35f)
            }
            return parentConsumed
        }
        animationJob?.cancel()
        val realAvailable = available - parentConsumed
        val delta = if (isVertical) realAvailable.y else realAvailable.x
        applyDrag(delta)
        return if (isVertical) Offset(parentConsumed.x, available.y) else Offset(available.x, parentConsumed.y)
    }

    suspend fun onPreFling(available: Velocity): Velocity {
        if (!attached) return Velocity.Zero
        publishActive()
        animationJob?.cancel()
        val parentConsumed = if (nestedScrollToParent) dispatcher.dispatchPreFling(available) else Velocity.Zero
        val realAvailable = available - parentConsumed
        val velocity = if (isVertical) realAvailable.y else realAvailable.x
        if (abs(offset) > offsetThreshold) {
            startSpringAnimation(velocity)
            return parentConsumed + if (isVertical) Velocity(0f, realAvailable.y / 2.13333f)
            else Velocity(realAvailable.x / 2.13333f, 0f)
        }
        return parentConsumed
    }

    suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (!attached) return Velocity.Zero
        publishActive()
        animationJob?.cancel()
        val parentConsumed = if (nestedScrollToParent) dispatcher.dispatchPostFling(consumed, available) else Velocity.Zero
        val realAvailable = available - parentConsumed
        // 甩边预置/弹回用列表给出的 available，不依赖 parent 是否吞掉速度
        val rawVelocity = OverscrollMath.settleVelocity(if (isVertical) available.y else available.x)
        val velocity = if (abs(offset) > offsetThreshold) {
            OverscrollMath.settleVelocity(if (isVertical) realAvailable.y else realAvailable.x)
        } else {
            rawVelocity
        }
        if (abs(offset) <= offsetThreshold && abs(rawVelocity) > 8f) {
            val preset = (rawVelocity * 0.02f)
                .coerceIn(-scrollRange * 0.05f, scrollRange * 0.05f)
            if (abs(preset) > offsetThreshold) {
                offset = preset
                syncRawAccumulationFromOffset()
                onActiveChanged?.invoke(true)
            }
        }
        startSpringAnimation(if (abs(offset) > offsetThreshold) rawVelocity else velocity)
        return parentConsumed + if (isVertical) Velocity(0f, velocity) else Velocity(velocity, 0f)
    }
}
