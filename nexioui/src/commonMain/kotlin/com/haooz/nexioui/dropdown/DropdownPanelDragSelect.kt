package com.haooz.nexioui.dropdown

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirstOrNull
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.melt.glassTransform
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.haooz.nexioui.internal.DragTransform as InternalDragTransform
import com.haooz.nexioui.internal.computeDragTransform as computeInternalDragTransform

/** 玻璃控件沿拖动方向的拉伸倍率。 */
const val GlassDragStretchRatio = 0.008f

/** 玻璃控件拖动位移阻尼。 */
const val GlassDragTranslationDamping = 0.028f

/** 玻璃控件满按压时的放大幅度（相对自身尺寸）。 */
const val GlassDragPressScale = 0.04f

private const val DragSelectReadyFraction = 0.98f
private val ScrollTapSlop = 12.dp

/** 悬停计时的静止容差：手指抖动小于该距离不打断 0.5s 停留。 */
private val HoverSlop = 8.dp

/** 按压高光进度：按下快（0.15s）、松开慢（0.4s），与 InteractiveHighlight 同一时序。 */
private val PressDownSpec = spring(dampingRatio = 1f, stiffness = 1755f, visibilityThreshold = 0.001f)
private val PressUpSpec = spring(dampingRatio = 1f, stiffness = 246f, visibilityThreshold = 0.001f)

/** 按压形变位移回弹（按 0→1 的归一化进度插值，便于弹簧越过 0 再回弹）。 */
private val PressOffsetSpec =
    spring(dampingRatio = 0.5f, stiffness = 300f, visibilityThreshold = 0.001f)

/** 遮罩形态：Fade 逐项淡变；Sliding 整块连贯滑动。 */
enum class DropdownMaskMode { Fade, Sliding }

/** Sliding 遮罩几何弹簧；侧栏分组项上移复用同一条曲线以保持同步。 */
internal val DropdownMaskSpring =
    spring(dampingRatio = 0.85f, stiffness = 700f, visibilityThreshold = 0.01f)
private const val DropdownMaskFadeInMs = 90
private const val DropdownMaskFadeOutMs = 220

/** Sliding 几何目标快照；snapshotFlow 按值去重。 */
private data class TargetGeom(
    val start: Float,
    val end: Float,
    val cross0: Float,
    val cross1: Float,
    val visible: Boolean,
)

/** 按压 + 拉伸 + 阻尼位移的计算结果。 */
data class DragTransform(
    val scaleX: Float,
    val scaleY: Float,
    val translationX: Float,
    val translationY: Float,
)

/**
 * 按压缩放 + 沿拖动方向拉伸 + tanh 阻尼位移。
 *
 * 与 `internal.computeDragTransform` 共用同一份计算；公开入口供应用层玻璃控件复用。
 * 长条控件需传 `shapeAspectRatio = 1f`，否则纵向拉伸会被比例惩罚吃掉。
 */
fun computeDragTransform(
    width: Float,
    height: Float,
    fraction: Float,
    pressProgress: Float,
    offset: Offset,
    shapeAspectRatio: Float? = null,
    stretchRatio: Float = GlassDragStretchRatio,
    translationDamping: Float = GlassDragTranslationDamping,
    pressScale: Float = GlassDragPressScale,
): DragTransform {
    val transform: InternalDragTransform = computeInternalDragTransform(
        width = width,
        height = height,
        fraction = fraction,
        pressProgress = pressProgress,
        offset = offset,
        shapeAspectRatio = shapeAspectRatio,
        stretchRatio = stretchRatio,
        translationDamping = translationDamping,
        pressScale = pressScale,
    )
    return DragTransform(
        scaleX = transform.scaleX,
        scaleY = transform.scaleY,
        translationX = transform.translationX,
        translationY = transform.translationY,
    )
}

/** 滑选轴向。登记、命中与手势三处共用。 */
enum class DragSelectAxis { Vertical, Horizontal }

/** 菜单项登记信息。 */
class DropdownPanelEntry internal constructor() {
    internal var start = 0f
    internal var end = 0f
    /** Sliding 遮罩几何；用 snapshot 状态，形变或布局变化时遮罩能跟随。 */
    internal var maskLeft by mutableFloatStateOf(0f)
    internal var maskTop by mutableFloatStateOf(0f)
    internal var maskRight by mutableFloatStateOf(0f)
    internal var maskBottom by mutableFloatStateOf(0f)
    internal var coordinates: LayoutCoordinates? = null
    internal var action: (() -> Unit)? = null
    /** 命中层级：一级 0，二级 1；只命中当前最高层。 */
    internal var layer = 0
    /** 静止悬停 0.5s 后触发；叶子项为 null。 */
    internal var hoverAction: (() -> Unit)? = null
    internal var enabled = true
}

/** 滑选状态。 */
class DropdownPanelDragSelectState(
    val axis: DragSelectAxis = DragSelectAxis.Vertical,
    val maskMode: DropdownMaskMode = DropdownMaskMode.Fade,
) {
    private val entries = mutableStateListOf<DropdownPanelEntry>()
    private val selectedEntries = mutableStateListOf<DropdownPanelEntry>()

    /** 常驻选中项：未滑选时 Sliding 遮罩停在它上面。 */
    val pinnedEntry: DropdownPanelEntry? get() = selectedEntries.firstOrNull()

    /** 命中项；null 表示松手不执行。 */
    var selected by mutableStateOf<DropdownPanelEntry?>(null)
        internal set

    /** Sliding 几何目标；滑出面板时钳到最近项。 */
    var maskTarget by mutableStateOf<DropdownPanelEntry?>(null)
        internal set

    /** 一屏装不下时禁用跟手滑选，纵向手势归滚动。 */
    var fitsOnScreen by mutableStateOf(true)
        internal set

    internal var submenuScroll: ScrollState? = null

    internal val canDragSelect: Boolean
        get() = if (submenuActive) (submenuScroll?.maxValue ?: 0) == 0 else fitsOnScreen

    var panelTopInRoot by mutableFloatStateOf(0f)
    var panelLeftInRoot by mutableFloatStateOf(0f)

    /** 是否处于按住拖拽中。 */
    var isDragging by mutableStateOf(false)
        internal set

    /** 指针移动计数；悬停计时用它判定“是否静止”。 */
    var moveVersion by mutableIntStateOf(0)
        internal set

    /** 悬停收起后的本次手势内，一级父项不再响应点击，避免松手又展开。 */
    internal var suppressParentClick = false

    /**
     * 菜单祖先手势节点坐标。一级面板与二级面板共用同一个手势节点，
     * 指针位置、按压高光与形变都只从这一份来源读取，跨层不再交接状态。
     */
    internal var hostCoordinates: LayoutCoordinates? = null

    /** 祖先节点在 root 中的位置，用于把指针换算到 root 坐标与各层局部坐标。 */
    internal var hostBoundsInRoot: Rect? = null

    /** 指针在祖先节点局部坐标中的位置。绘制期会读它定位高光，必须保持为 snapshot 状态。 */
    internal var pointerHost by mutableStateOf(Offset.Zero)

    /** 一级面板内容区（root 坐标）；按压必须落在这里或二级面板内才接管。 */
    internal var contentBoundsInRoot: Rect? = null

    /** 一级按压高光绘制节点坐标。 */
    internal var firstLevelHighlightCoordinates: LayoutCoordinates? = null

    /** 二级面板当前占位（root 坐标）；null 表示未挂载。只在手势期读取，不进 snapshot。 */
    internal var submenuBoundsInRoot: Rect? = null

    /** 二级是否接管按压与命中：二级展开即为 true，收起一开始即 false */
    internal var submenuActive by mutableStateOf(false)
        private set

    /** 按压高光进度：整次手势唯一一份，一级与二级共用。 */
    var press by mutableFloatStateOf(0f)
        internal set

    /** 两级各存一份形变位移（root 坐标差） */
    var firstLevelOffset by mutableStateOf(Offset.Zero)
        private set
    var submenuOffset by mutableStateOf(Offset.Zero)
        private set

    /** 各自形变位移的基准点（祖先局部坐标）。 */
    private var firstLevelAnchor = Offset.Zero
    private var submenuAnchor = Offset.Zero

    /** 驱动按压动画的作用域；由面板在组合期注入。 */
    private var animationScope: CoroutineScope? = null
    private var pressJob: Job? = null
    private var offsetJob: Job? = null

    internal fun bindAnimationScope(scope: CoroutineScope) {
        animationScope = scope
    }

    /** 按下：高光快进，并接管位移。 */
    internal fun playPress() {
        val scope = animationScope ?: return
        pressJob?.cancel()
        offsetJob?.cancel()
        offsetJob = null
        pressJob = scope.launch {
            animate(press, 1f, animationSpec = PressDownSpec) { value, _ -> press = value }
        }
    }

    /** 按下时把两层的形变基准都落到按下点。 */
    internal fun resetPressOffsetAnchor() {
        offsetJob?.cancel()
        offsetJob = null
        firstLevelAnchor = pointerHost
        submenuAnchor = pointerHost
        firstLevelOffset = Offset.Zero
        submenuOffset = Offset.Zero
    }

    /** 手势中跟手更新当前层的形变位移。 */
    internal fun updatePressOffset() {
        offsetJob?.cancel()
        offsetJob = null
        if (submenuActive) {
            submenuOffset = pointerHost - submenuAnchor
        } else {
            firstLevelOffset = pointerHost - firstLevelAnchor
        }
    }

    /**
     * 设置二级是否接管。
     *
     * 接手的层从当前点重新起算；交出的层保持原位移，由门控平滑淡出，不会突然缩一下。
     */
    internal fun setSubmenuActive(active: Boolean) {
        if (submenuActive == active) return
        submenuActive = active
        if (!isDragging) return
        if (active) {
            submenuAnchor = pointerHost
            submenuOffset = Offset.Zero
        } else {
            firstLevelAnchor = pointerHost
            firstLevelOffset = Offset.Zero
        }
    }

    /** 抬手：高光慢出，两层形变都回弹。 */
    internal fun playRelease() {
        val scope = animationScope ?: return
        pressJob?.cancel()
        pressJob = scope.launch {
            animate(press, 0f, animationSpec = PressUpSpec) { value, _ -> press = value }
            press = 0f
        }
        val startFirst = firstLevelOffset
        val startSubmenu = submenuOffset
        if (startFirst == Offset.Zero && startSubmenu == Offset.Zero) return
        offsetJob?.cancel()
        offsetJob = scope.launch {
            // 弹簧会越过 0 再回弹，形成松手后的余振。
            animate(0f, 1f, animationSpec = PressOffsetSpec) { fraction, _ ->
                val remain = 1f - fraction
                firstLevelOffset = startFirst * remain
                submenuOffset = startSubmenu * remain
            }
            firstLevelOffset = Offset.Zero
            submenuOffset = Offset.Zero
        }
    }

    /** 手势节点卸载时立即落地，避免下次展开残留上一轮的高光。 */
    internal fun resetPress() {
        pressJob?.cancel()
        offsetJob?.cancel()
        pressJob = null
        offsetJob = null
        press = 0f
        firstLevelOffset = Offset.Zero
        submenuOffset = Offset.Zero
        firstLevelAnchor = Offset.Zero
        submenuAnchor = Offset.Zero
        isDragging = false
        submenuActive = false
    }

    /** 指针在 root 中的位置。 */
    internal val pointerInRoot: Offset
        get() = hostCoordinates?.takeIf { it.isAttached }?.localToRoot(pointerHost)
            ?: hostBoundsInRoot?.topLeft?.plus(pointerHost) ?: pointerHost

    /** 高光此刻归哪一层：二级接管时为 1，否则 0。 */
    val pressLayer: Int
        get() = if (submenuActive) 1 else 0

    /** 把指针换算到某个绘制节点的局部坐标。 */
    internal fun pointerIn(coordinates: LayoutCoordinates): Offset {
        val host = hostCoordinates ?: return Offset.Zero
        if (!host.isAttached || !coordinates.isAttached) return Offset.Zero
        return coordinates.localPositionOf(host, pointerHost)
    }

    /** 指针在面板内容坐标中的滑选轴位置 */
    internal fun axisPositionInPanel(pointInHost: Offset): Float {
        val host = hostCoordinates
        val panel = panelCoordinates
        // 二级行按根坐标登记。一级面板此时缩至 96%，反变换会让越靠下的点击偏移越大。
        if (submenuActive && host != null && host.isAttached) {
            val root = host.localToRoot(pointInHost)
            return if (axis == DragSelectAxis.Horizontal) root.x - panelLeftInRoot else root.y - panelTopInRoot
        }
        if (host != null && panel != null && host.isAttached && panel.isAttached) {
            val local = panel.localPositionOf(host, pointInHost)
            return if (axis == DragSelectAxis.Horizontal) local.x else local.y
        }
        val root = hostBoundsInRoot?.topLeft?.plus(pointInHost) ?: pointInHost
        return if (axis == DragSelectAxis.Horizontal) {
            root.x - panelLeftInRoot
        } else {
            root.y - panelTopInRoot
        }
    }

    /** 按下点是否落在菜单上：二级展开时只认二级面板，其余交给关闭层。 */
    internal fun containsMenu(pointInRoot: Offset): Boolean {
        val submenu = submenuBoundsInRoot
        if (submenu != null) return submenu.contains(pointInRoot)
        return (contentBoundsInRoot ?: hostBoundsInRoot)?.contains(pointInRoot) == true
    }

    private var lastAxisPosition = 0f
    private var lastHoverAnchor = 0f

    /** 悬停动作触发后抑制再次触发，直到指针移动；避免收起后原地又展开。 */
    internal var hoverSuppressed = false

    internal fun suppressHover() {
        hoverSuppressed = true
    }

    // 滑选遮罩按层各用一份容器，避免一级/二级共享 state 时互相改写坐标基准。
    private val maskContainers = mutableMapOf<Int, LayoutCoordinates?>()

    /** 一级内容层坐标：行据此取未受面板按压缩放影响的相对位置。 */
    internal var panelCoordinates: LayoutCoordinates? = null

    internal fun register(entry: DropdownPanelEntry) {
        if (!entries.contains(entry)) entries.add(entry)
    }

    internal fun unregister(entry: DropdownPanelEntry) {
        entries.remove(entry)
        selectedEntries.remove(entry)
        if (selected === entry) selected = null
    }

    internal fun setPinned(entry: DropdownPanelEntry, pinned: Boolean) {
        if (pinned) {
            if (!selectedEntries.contains(entry)) selectedEntries.add(entry)
        } else {
            selectedEntries.remove(entry)
        }
    }

    internal fun updateBounds(entry: DropdownPanelEntry, start: Float, end: Float) {
        entry.start = start
        entry.end = end
    }

    /** 只走布局链，不含 graphicsLayer 矩阵，形变时结果恒定。 */
    internal fun updateItemRect(entry: DropdownPanelEntry) {
        val coordinates = entry.coordinates ?: return
        val container = maskContainers[entry.layer] ?: return
        if (!coordinates.isAttached || !container.isAttached) return
        val position = container.localPositionOf(coordinates, Offset.Zero)
        val left = position.x
        val top = position.y
        val right = position.x + coordinates.size.width
        val bottom = position.y + coordinates.size.height
        if (entry.maskLeft == left && entry.maskTop == top &&
            entry.maskRight == right && entry.maskBottom == bottom
        ) return
        entry.maskLeft = left
        entry.maskTop = top
        entry.maskRight = right
        entry.maskBottom = bottom
    }

    /** 容器坐标就绪后补算该层。 */
    internal fun updateMaskContainer(layer: Int, container: LayoutCoordinates) {
        maskContainers[layer] = container
        for (entry in entries) if (entry.layer == layer) updateItemRect(entry)
    }

    internal fun beginHover(position: Float) {
        hoverSuppressed = false
        lastAxisPosition = position
        lastHoverAnchor = position
        moveVersion++
    }

    internal fun updatePointer(position: Float, hoverSlop: Float) {
        lastAxisPosition = position
        // 只把超过容差的移动算作“动了”，否则微抖会不断重置悬停计时。
        if (abs(position - lastHoverAnchor) >= hoverSlop) {
            hoverSuppressed = false
            lastHoverAnchor = position
            moveVersion++
        }
    }

    /** 布局层级变化后按最后指针位置重新命中（如二级刚展开）。 */
    internal fun retarget() {
        if (isDragging) hitTest(lastAxisPosition)
    }

    internal fun hitTest(position: Float): DropdownPanelEntry? {
        val layer = activeLayer()
        var hit: DropdownPanelEntry? = null
        for (entry in entries) {
            if (entry.enabled && entry.layer == layer && position >= entry.start && position < entry.end) {
                hit = entry
                break
            }
        }
        selected = hit
        maskTarget = hit ?: nearestEntry(position, layer)
        return hit
    }

    /** 当前参与命中的最高层；二级 entries 存在时一级不再命中。 */
    private fun activeLayer(): Int {
        var highest = 0
        for (entry in entries) {
            if (entry.enabled && entry.layer > highest) highest = entry.layer
        }
        return highest
    }

    /** 未命中时钳到最近项：滑到底为末项、滑到顶为首项。 */
    private fun nearestEntry(position: Float, layer: Int): DropdownPanelEntry? {
        var nearest: DropdownPanelEntry? = null
        var best = Float.MAX_VALUE
        for (entry in entries) {
            if (!entry.enabled || entry.layer != layer) continue
            val distance = abs((entry.start + entry.end) * 0.5f - position)
            if (distance < best) {
                best = distance
                nearest = entry
            }
        }
        return nearest
    }

    internal fun clear() {
        selected = null
        // 归位到常驻选中项，避免遮罩停在最近项。
        maskTarget = null
    }
}

/** 面板级滑选状态；为 null 时条目回退到普通点击。 */
val LocalDropdownPanelDragSelect =
    compositionLocalOf<DropdownPanelDragSelectState?> { null }

/** 当前条目所属命中层级：一级 0，二级 1。 */
internal val LocalDropdownDragLayer = compositionLocalOf { 0 }

/** 当前层条目是否参与命中：二级收起动画期间关掉，命中立刻交还一级。 */
internal val LocalDropdownEntriesEnabled = compositionLocalOf { true }

/**
 * 面板唯一手势，挂在同时包住一级面板与二级面板的祖先节点上。
 *
 * 祖先节点始终在命中路径上，因此按住过程中无论一级还是二级覆盖指针，
 * 手势都不会中断；高光、形变与命中都从同一份 [DropdownPanelDragSelectState] 读取。
 * Sliding 模式还需另挂 [dropdownPanelSlidingMask]，菜单项不能再挂 clickable。
 *
 * @param enabled 为 false 时本次手势完全不参与。
 */
fun Modifier.dropdownPanelDragSelect(
    state: DropdownPanelDragSelectState,
    fraction: () -> Float,
    hapticFeedback: HapticFeedback,
    enabled: () -> Boolean = { true },
): Modifier = composed {
    DisposableEffect(state) {
        onDispose { state.resetPress() }
    }
    Modifier
        .onGloballyPositioned { coordinates ->
            state.hostCoordinates = coordinates
            state.hostBoundsInRoot = coordinates.boundsInRoot()
        }
        .dragSelectGestures(state, fraction, hapticFeedback, enabled)
}

/** Sliding 遮罩：画在内容之上，挂在装菜单项的容器上。 */
fun Modifier.dropdownPanelSlidingMask(
    state: DropdownPanelDragSelectState,
    shape: Shape? = null,
    highlightPadding: PaddingValues = PaddingValues(0.dp),
    /** 只跟随指定层级的条目；一级 0、二级 1，避免两级遮罩互相串。 */
    layerFilter: Int? = null,
): Modifier = composed {
    if (state.maskMode != DropdownMaskMode.Sliding) return@composed Modifier

    val maskStart = remember { Animatable(0f) }
    val maskEnd = remember { Animatable(0f) }
    val maskAlpha = remember { Animatable(0f) }
    /** 非滑选轴边界（容器局部坐标），不进 snapshot。 */
    val maskCross = remember { floatArrayOf(0f, 0f) }

    // 几何目标：滑选跟手，松手或未滑选时归到常驻选中项。
    // 读取矩形四个值（而非仅 entry 引用），形变恢复时遮罩能跟着走。
    LaunchedEffect(state) {
        snapshotFlow {
            val target = state.maskTarget ?: state.pinnedEntry ?: return@snapshotFlow null
            if (layerFilter != null && target.layer != layerFilter) return@snapshotFlow null
            val horizontal = state.axis == DragSelectAxis.Horizontal
            TargetGeom(
                start = if (horizontal) target.maskLeft else target.maskTop,
                end = if (horizontal) target.maskRight else target.maskBottom,
                cross0 = if (horizontal) target.maskTop else target.maskLeft,
                cross1 = if (horizontal) target.maskBottom else target.maskRight,
                visible = maskAlpha.value > 0.01f,
            )
        }.collect { geom ->
            if (geom == null) return@collect
            maskCross[0] = geom.cross0
            maskCross[1] = geom.cross1
            if (geom.visible) {
                this@LaunchedEffect.launch { maskStart.animateTo(geom.start, DropdownMaskSpring) }
                this@LaunchedEffect.launch { maskEnd.animateTo(geom.end, DropdownMaskSpring) }
            } else {
                maskStart.snapTo(geom.start)
                maskEnd.snapTo(geom.end)
            }
        }
    }
    // 透明度：滑选中或有常驻选中项时常亮；手势进入其他层级时本层隐藏。
    LaunchedEffect(state) {
        snapshotFlow {
            val sel = state.selected
            if (sel != null) {
                layerFilter == null || sel.layer == layerFilter
            } else {
                val pinned = state.pinnedEntry
                pinned != null && (layerFilter == null || pinned.layer == layerFilter)
            }
        }.collectLatest { visible ->
            maskAlpha.animateTo(
                if (visible) 1f else 0f,
                tween(if (visible) DropdownMaskFadeInMs else DropdownMaskFadeOutMs),
            )
        }
    }

    val appDark = NexioTheme.isDark
    val maskColor = dropdownPanelEntryHighlightColor(appDark)
    val maskShape = remember(shape) { shape ?: ContinuousRoundedRectangle(17.dp) }
    Modifier
        .onGloballyPositioned { state.updateMaskContainer(layerFilter ?: 0, it) }
        .drawWithContent {
            drawContent()
            val alpha = maskAlpha.value
            if (alpha <= 0f) return@drawWithContent
            val padLeft = highlightPadding.calculateLeftPadding(layoutDirection).toPx()
            val padTop = highlightPadding.calculateTopPadding().toPx()
            val padRight = highlightPadding.calculateRightPadding(layoutDirection).toPx()
            val padBottom = highlightPadding.calculateBottomPadding().toPx()
            val rect = if (state.axis == DragSelectAxis.Horizontal) {
                Rect(
                    maskStart.value + padLeft, maskCross[0] + padTop,
                    maskEnd.value - padRight, maskCross[1] - padBottom,
                )
            } else {
                Rect(
                    maskCross[0] + padLeft, maskStart.value + padTop,
                    maskCross[1] - padRight, maskEnd.value - padBottom,
                )
            }
            drawShapedRect(rect, maskShape, maskColor.copy(alpha = maskColor.alpha * alpha))
        }
}

/** 按下 → 命中 → 滑选 → 松手执行。收起态不接管；装不下时只补点选。 */
private fun Modifier.dragSelectGestures(
    state: DropdownPanelDragSelectState,
    fraction: () -> Float,
    hapticFeedback: HapticFeedback,
    enabled: () -> Boolean,
): Modifier = pointerInput(state) {
    val scrollSlop = ScrollTapSlop.toPx()
    val hoverSlop = HoverSlop.toPx()
    // 指针在祖先局部坐标里，换成与条目登记一致的「一级面板内容坐标」。
    fun axisOf(pointInHost: Offset): Float = state.axisPositionInPanel(pointInHost)
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // 上层已吃掉本次点击（如二级菜单展开）时直接退出，等抬手后重新开始。
        if (!enabled()) return@awaitEachGesture
        if (fraction() < DragSelectReadyFraction) return@awaitEachGesture
        state.pointerHost = down.position
        val downRoot = state.pointerInRoot
        // 面板外的按压不接管，空白处点击仍然关闭菜单。
        if (!state.containsMenu(downRoot)) return@awaitEachGesture
        state.suppressParentClick = false
        if (!state.canDragSelect) {
            val pressed = state.hitTest(axisOf(down.position))
            var tapped = false
            while (true) {
                val change = awaitPointerEvent()
                    .changes.fastFirstOrNull { it.id == down.id } ?: break
                if (abs(change.position.y - down.position.y) > scrollSlop ||
                    abs(change.position.x - down.position.x) > scrollSlop
                ) break
                if (!change.pressed) {
                    tapped = !change.isConsumed && pressed != null && state.hitTest(axisOf(change.position)) === pressed
                    if (tapped) change.consume()
                    break
                }
            }
            state.clear()
            if (tapped) pressed?.action?.invoke()
            return@awaitEachGesture
        }
        down.consume()
        state.isDragging = true
        state.beginHover(axisOf(down.position))
        state.playPress()
        state.resetPressOffsetAnchor()
        var lastHit = state.hitTest(axisOf(down.position))
        try {
            while (true) {
                val change = awaitPointerEvent()
                    .changes.fastFirstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                state.pointerHost = change.position
                state.updatePointer(axisOf(change.position), hoverSlop)
                state.updatePressOffset()
                val hit = state.hitTest(axisOf(change.position))
                if (hit != null && hit !== lastHit) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                lastHit = hit
                change.consume()
            }
            val hit = state.selected
            state.clear()
            hit?.action?.invoke()
        } finally {
            state.isDragging = false
            state.playRelease()
        }
    }
}

/** 面板整体形变，挂在玻璃壳与内容层的共同父层。 */
fun Modifier.dropdownPanelDragTransform(
    fraction: () -> Float,
    pressProgress: () -> Float,
    dragOffset: () -> Offset,
    /** 按压缩放量；父层已统一缩放时可传 0，避免重复放大。 */
    pressScale: Float = GlassDragPressScale,
    /** 按压缩放锚点；默认沿用图层中心。 */
    pressOrigin: ((width: Float, height: Float) -> TransformOrigin)? = null,
): Modifier = composed {
    glassTransform {
        val transform = computeDragTransform(
            width = size.width,
            height = size.height,
            fraction = fraction(),
            pressProgress = pressProgress(),
            offset = dragOffset(),
            pressScale = pressScale,
        )
        scaleX = transform.scaleX
        scaleY = transform.scaleY
        translationX = transform.translationX
        translationY = transform.translationY
        if (pressOrigin != null) {
            transformOrigin = pressOrigin(size.width, size.height)
        }
    }
}

private fun dropdownPanelEntryHighlightColor(isDark: Boolean): Color =
    if (isDark) Color.White.copy(0.1f) else Color.Black.copy(0.06f)

private fun DrawScope.drawShapedRect(rect: Rect, shape: Shape, color: Color) {
    val width = rect.width
    val height = rect.height
    if (width <= 0f || height <= 0f) return
    val outline = shape.createOutline(Size(width, height), layoutDirection, this)
    withTransform({ translate(rect.left, rect.top) }) {
        when (outline) {
            is Outline.Rectangle ->
                clipRect(0f, 0f, width, height) { drawRect(color) }
            is Outline.Rounded ->
                clipPath(Path().apply { addRoundRect(outline.roundRect) }) { drawRect(color) }
            is Outline.Generic ->
                clipPath(Path().apply { addPath(outline.path) }) { drawRect(color) }
        }
    }
}

/**
 * 菜单项：登记区间与容器局部矩形，并按 Fade 模式绘制遮罩。
 *
 * 必须在项底色绘制之后，否则高亮会被不透明白底吞掉。
 */
@Composable
fun Modifier.dropdownPanelEntry(
    enabled: Boolean,
    state: DropdownPanelDragSelectState? = null,
    highlightPadding: PaddingValues = PaddingValues(0.dp),
    highlightShape: Shape = RectangleShape,
    selected: Boolean = false,
    layer: Int? = null,
    onHoverSettled: (() -> Unit)? = null,
    action: () -> Unit,
): Modifier = composed {
    val dragSelect = state ?: LocalDropdownPanelDragSelect.current
    val resolvedLayer = layer ?: LocalDropdownDragLayer.current
    // 本层是否参与命中：二级收起动画期间关掉，命中立即回落到一级。
    val entryEnabled = enabled && LocalDropdownEntriesEnabled.current
    val entry = remember(dragSelect) { DropdownPanelEntry() }
    DisposableEffect(dragSelect, entry) {
        dragSelect?.register(entry)
        onDispose { dragSelect?.unregister(entry) }
    }
    SideEffect {
        entry.action = action
        entry.enabled = entryEnabled
        entry.layer = resolvedLayer
        entry.hoverAction = onHoverSettled
        dragSelect?.setPinned(entry, selected)
    }
    val registered = this.onGloballyPositioned {
        val dragState = dragSelect ?: return@onGloballyPositioned
        val bounds = it.boundsInRoot()
        if (dragState.axis == DragSelectAxis.Horizontal) {
            val left = bounds.left - dragState.panelLeftInRoot
            dragState.updateBounds(entry, left, bounds.right - dragState.panelLeftInRoot)
        } else {
            val top = bounds.top - dragState.panelTopInRoot
            dragState.updateBounds(entry, top, bounds.bottom - dragState.panelTopInRoot)
        }
        entry.coordinates = it
        dragState.updateItemRect(entry)
    }
    if (dragSelect?.maskMode == DropdownMaskMode.Sliding) return@composed registered

    val dragSelected = dragSelect?.selected
    val visible = if (dragSelected != null) dragSelected === entry else selected
    val maskAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(150),
        label = "dropdownPanelEntryAlpha",
    )
    val appDark = NexioTheme.isDark
    val highlightColor = dropdownPanelEntryHighlightColor(appDark)
    registered.drawBehind {
        if (maskAlpha <= 0f) return@drawBehind
        val padLeft = highlightPadding.calculateLeftPadding(layoutDirection).toPx()
        val padTop = highlightPadding.calculateTopPadding().toPx()
        val padRight = highlightPadding.calculateRightPadding(layoutDirection).toPx()
        val padBottom = highlightPadding.calculateBottomPadding().toPx()
        drawShapedRect(
            Rect(
                padLeft,
                padTop,
                (size.width - padRight).coerceAtLeast(padLeft),
                (size.height - padBottom).coerceAtLeast(padTop),
            ),
            highlightShape,
            highlightColor.copy(alpha = highlightColor.alpha * maskAlpha),
        )
    }
}
