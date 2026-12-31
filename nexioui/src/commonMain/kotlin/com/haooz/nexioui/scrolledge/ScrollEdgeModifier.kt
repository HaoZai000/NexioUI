package com.haooz.nexioui.scrolledge

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import com.haooz.nexioui.overscroll.OverscrollEngine
import com.haooz.nexioui.overscroll.isOverScrollPlatformEnabled
import com.haooz.nexioui.topappbar.SharedScrollBehavior
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 把一个滚动容器接到页面的边缘状态上：弹簧越界回弹 + 真实滚动位置上报。
 *
 * 位置直接问容器自己（`LazyListState` / `ScrollState`），不靠 nestedScroll 累加，
 * 所以程序化滚动、内容变短、数据刷新、跨页复用都不会让材质判据跑偏。
 *
 * ```
 * LazyColumn(state = listState, modifier = Modifier.scrollEdge(listState, scrollBehavior))
 * ```
 *
 * 两条几何约束（「不足一屏」页面的坑都在这里）：
 * 1. 不额外裁内容——滚动容器已裁在自己边界内，外面再裁会把「容器高度 == 内容高度」
 *    的页面从底边切掉一截；只有向上顶出边缘时才裁。
 * 2. 阻尼基准是容器自己的高度，不是窗口高度。
 *
 * @param overscroll 外层已有回弹容器时传 false，只上报位置。
 */
@Stable
fun Modifier.scrollEdge(
    state: LazyListState,
    behavior: SharedScrollBehavior?,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { readLazyScrollPx(state) },
    edge = behavior?.edge,
    ambient = false,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/** 见 [scrollEdge]（`ScrollState` 版）。 */
@Stable
fun Modifier.scrollEdge(
    state: ScrollState,
    behavior: SharedScrollBehavior?,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { state.value.toFloat() },
    edge = behavior?.edge,
    ambient = false,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/** 见 [scrollEdge]（交错网格版）。 */
@Stable
fun Modifier.scrollEdge(
    state: LazyStaggeredGridState,
    behavior: SharedScrollBehavior?,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { readStaggeredScrollPx(state) },
    edge = behavior?.edge,
    ambient = false,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/** 接到页面壳 / 弹窗下发的那份边缘状态（`LocalScrollEdgeState`）。 */
@Stable
fun Modifier.scrollEdge(
    state: LazyListState,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { readLazyScrollPx(state) },
    edge = null,
    ambient = true,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/** 接到页面壳 / 弹窗下发的那份边缘状态（`LocalScrollEdgeState`）。 */
@Stable
fun Modifier.scrollEdge(
    state: ScrollState,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { state.value.toFloat() },
    edge = null,
    ambient = true,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/** 接到页面壳 / 弹窗下发的那份边缘状态（`LocalScrollEdgeState`，交错网格版）。 */
@Stable
fun Modifier.scrollEdge(
    state: LazyStaggeredGridState,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { readStaggeredScrollPx(state) },
    edge = null,
    ambient = true,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/**
 * 显式指定接管者，[edge] 为 null 表示「只回弹、不参与任何材质判定」。
 *
 * 同一页有多个滚动容器（分页预组合、并列分栏）时用它把非当前容器摘出去，
 * 保证材质只反映真正在滚的那一个。
 */
@Stable
fun Modifier.scrollEdge(
    state: LazyListState,
    edge: ScrollEdgeState?,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { readLazyScrollPx(state) },
    edge = edge,
    ambient = false,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/** 见上（`ScrollState` 版）。 */
@Stable
fun Modifier.scrollEdge(
    state: ScrollState,
    edge: ScrollEdgeState?,
    overscroll: Boolean = true,
    nestedScrollToParent: Boolean = true,
): Modifier = scrollEdgeInternal(
    key = state,
    read = { state.value.toFloat() },
    edge = edge,
    ambient = false,
    overscroll = overscroll,
    nestedScrollToParent = nestedScrollToParent,
)

/**
 * 必须是扩展函数、必须 `this.then(...)`。
 *
 * 写成普通函数直接 `return ScrollEdgeElement(...)` 会静默丢掉接收者：
 * `Modifier.fillMaxSize().scrollEdge(state)` 里的 `fillMaxSize()` 就没了，容器退回内容高度。
 */
private fun Modifier.scrollEdgeInternal(
    key: Any,
    read: () -> Float,
    edge: ScrollEdgeState?,
    ambient: Boolean,
    overscroll: Boolean,
    nestedScrollToParent: Boolean,
): Modifier {
    val enabled = overscroll && isOverScrollPlatformEnabled()
    return this.then(ScrollEdgeElement(key, read, edge, ambient, nestedScrollToParent, enabled))
}

private class ScrollEdgeElement(
    private val key: Any,
    private val read: () -> Float,
    private val edge: ScrollEdgeState?,
    private val ambient: Boolean,
    private val nestedScrollToParent: Boolean,
    private val overscrollEnabled: Boolean,
) : ModifierNodeElement<ScrollEdgeNode>() {

    override fun create(): ScrollEdgeNode =
        ScrollEdgeNode(key, read, edge, ambient, nestedScrollToParent, overscrollEnabled)

    override fun update(node: ScrollEdgeNode) {
        node.update(key, read, edge, ambient, nestedScrollToParent, overscrollEnabled)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScrollEdgeElement) return false
        return other.key === key &&
            other.read === read &&
            other.edge === edge &&
            other.ambient == ambient &&
            other.nestedScrollToParent == nestedScrollToParent &&
            other.overscrollEnabled == overscrollEnabled
    }

    override fun hashCode(): Int {
        // 不能用 System.identityHashCode：commonMain 里没有 java.lang.System（iOS 编译直接失败）。
        // equals 用 `===` 比 key，同一对象必然同 hashCode，所以 key.hashCode() 满足契约。
        var result = key.hashCode()
        result = 31 * result + read.hashCode()
        result = 31 * result + (edge?.hashCode() ?: 0)
        result = 31 * result + ambient.hashCode()
        result = 31 * result + nestedScrollToParent.hashCode()
        result = 31 * result + overscrollEnabled.hashCode()
        return result
    }
}

/**
 * 一个滚动容器的唯一接入点：回弹 + 真实位置上报。
 *
 * 位置用 [snapshotFlow] 观测容器状态后写入上报通道。不能用 `derivedStateOf`：
 * 派生状态在修饰符节点里记不到读取依赖，值会静默停在 0（表现为「只有回弹能触发材质」）。
 */
private class ScrollEdgeNode(
    key: Any,
    read: () -> Float,
    edge: ScrollEdgeState?,
    ambient: Boolean,
    nestedScrollToParent: Boolean,
    overscrollEnabled: Boolean,
) : DelegatingNode(),
    CompositionLocalConsumerModifierNode,
    LayoutModifierNode,
    NestedScrollConnection {

    private var key: Any = key
    private var read: () -> Float = read
    private var requestedEdge: ScrollEdgeState? = edge
    private var useAmbientEdge: Boolean = ambient
    private var overscrollEnabled: Boolean = overscrollEnabled
    private var boundEdge: ScrollEdgeState? = null

    private val source = ScrollEdgeSource(reportsScroll = true) {
        // 节点复用时取最新的 state，节点离开页面后动画随作用域取消。
        if (isAttached) coroutineScope.launch {
            when (val state = key) {
                is LazyListState -> state.animateScrollToItem(0)
                is LazyStaggeredGridState -> state.animateScrollToItem(0)
                is ScrollState -> state.animateScrollTo(0)
            }
        }
    }

    private val engine = OverscrollEngine(isVertical = true, nestedScrollToParent = nestedScrollToParent)

    private var scrollObserver: Job? = null

    init {
        engine.onOffsetChanged = { source.overScrollPx = it }
    }

    override fun onAttach() {
        super.onAttach()
        engine.attached = overscrollEnabled
        engine.invalidatePlacement = { invalidatePlacement() }
        engine.launchAnimation = { block -> coroutineScope.launch(block = block) }
        bindEdge()
        delegate(nestedScrollModifierNode(this, engine.dispatcher))
        startObservingScroll()
    }

    override fun onDetach() {
        super.onDetach()
        stopObservingScroll()
        engine.attached = false
        engine.reset()
        engine.invalidatePlacement = null
        engine.launchAnimation = null
        boundEdge?.detach(source)
        boundEdge = null
        source.scrolledPx = 0f
    }

    fun update(
        key: Any,
        read: () -> Float,
        edge: ScrollEdgeState?,
        ambient: Boolean,
        nestedScrollToParent: Boolean,
        overscrollEnabled: Boolean,
    ) {
        val scrollSourceChanged = this.key !== key
        this.key = key
        this.read = read
        this.requestedEdge = edge
        this.useAmbientEdge = ambient
        engine.nestedScrollToParent = nestedScrollToParent
        if (this.overscrollEnabled != overscrollEnabled) {
            this.overscrollEnabled = overscrollEnabled
            engine.attached = overscrollEnabled
            if (!overscrollEnabled) engine.reset()
        }
        if (!isAttached) return
        bindEdge()
        // 只有换了滚动容器才重开观测：同一容器只换 lambda 时，观测读的是最新字段。
        if (scrollSourceChanged) startObservingScroll()
    }

    private fun startObservingScroll() {
        stopObservingScroll()
        scrollObserver = coroutineScope.launch {
            snapshotFlow { this@ScrollEdgeNode.read() }
                .distinctUntilChanged()
                .collect { value -> source.scrolledPx = value }
        }
    }

    private fun stopObservingScroll() {
        scrollObserver?.cancel()
        scrollObserver = null
    }

    private fun bindEdge() {
        if (!isAttached) return
        val target = if (useAmbientEdge) currentValueOf(LocalScrollEdgeState) else requestedEdge
        if (target === boundEdge) return
        boundEdge?.detach(source)
        boundEdge = target
        target?.attach(source)
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        if (overscrollEnabled) {
            // 阻尼基准取容器自己的高度：容器矮时回弹幅度跟着收窄，内容不会被整段推出去。
            engine.setRange(placeable.height.toFloat())
        }
        // 容器铺满可用高度时才敢两侧都裁；容器比可用高度矮（弹窗贴合内容）时只裁向上那一侧。
        val fillsAvailable = constraints.hasBoundedHeight && placeable.height >= constraints.maxHeight
        return layout(placeable.width, placeable.height) {
            val roundedOffset = if (overscrollEnabled) engine.roundedOffset() else 0f
            if (roundedOffset == 0f) {
                // 静止时不建图层，省掉逐帧合成开销。
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    translationY = roundedOffset
                    // 向上顶：必须裁，否则盖到顶栏上。向下拉：容器铺满时裁（裁线即可视区边界），
                    // 容器比可用高度矮时不裁，否则会把该看见的内容从底边切掉一截。
                    clip = roundedOffset < 0f || fillsAvailable
                }
            }
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!overscrollEnabled) return Offset.Zero
        return engine.onPreScroll(available, source)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (!overscrollEnabled) return Offset.Zero
        return engine.onPostScroll(consumed, available, source)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!overscrollEnabled) return Velocity.Zero
        return engine.onPreFling(available)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (!overscrollEnabled) return Velocity.Zero
        return engine.onPostFling(consumed, available)
    }
}

/**
 * 列表真实滚出视口顶端多少像素。
 *
 * 只用官方语义明确的一对量：`firstVisibleItemIndex` / `firstVisibleItemScrollOffset`。
 * 首项未滚出时就是精确位移（停在顶部必然是 0）；已滚出说明早过任何阈值，给个足够大的有限值即可。
 *
 * 不用 `viewportStartOffset`（恒等于 `-beforeContentPadding`）与 `visibleItemsInfo[].offset`
 * （相对容器起点，首项被回收后不再代表累计位移）。
 */
private fun readLazyScrollPx(state: LazyListState): Float {
    val index = state.firstVisibleItemIndex
    val offset = state.firstVisibleItemScrollOffset
    return if (index == 0) offset.toFloat() else FIRST_ITEM_PASSED_PX + offset
}

/** 交错网格：语义与 [readLazyScrollPx] 完全一致。 */
private fun readStaggeredScrollPx(state: LazyStaggeredGridState): Float {
    val index = state.firstVisibleItemIndex
    val offset = state.firstVisibleItemScrollOffset
    return if (index == 0) offset.toFloat() else FIRST_ITEM_PASSED_PX + offset
}

/** 首项已滚出视口时的占位位移（px）：远大于任何材质阈值，且保持有限值。 */
private const val FIRST_ITEM_PASSED_PX = 100_000f
