package com.haooz.nexioui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** 形变源标识；[scope] 区分不同页面里的同名源，`null` 表示全局唯一。 */
@Immutable
data class MorphSourceKey(
    val id: Any,
    val scope: Any? = null,
)

internal fun Any.toMorphSourceKey(): MorphSourceKey =
    this as? MorphSourceKey ?: MorphSourceKey(this)

private fun MorphSourceKey.matches(key: MorphSourceKey): Boolean =
    if (scope != null) this == key else id == key.id

private fun Set<MorphSourceKey>.matches(key: MorphSourceKey): Boolean =
    any { it.matches(key) }

private fun Set<Any>.toMorphSourceKeys(): Set<MorphSourceKey> =
    mapTo(HashSet(size)) { it.toMorphSourceKey() }

/**
 * 源节点的实时几何。
 *
 * 坐标在读取时按当前布局变换现算（兼容滚动与翻页）；完全离开根视口或节点回收后
 * 保留最后一次可见矩形。
 */
@Stable
class MorphSourceRegistration internal constructor(
    val keys: Set<MorphSourceKey>,
) {
    private var coordinates: LayoutCoordinates? = null
    private var rootCoordinates: LayoutCoordinates? = null
    private var rootViewportCache: Rect? = null
    private var rootViewportRoot: LayoutCoordinates? = null
    private var rootViewportWidth = 0
    private var rootViewportHeight = 0
    private var lastRect: Rect? = null
    private var lastVisibleRect: Rect? = null

    /** 绑定节点的布局坐标。 */
    fun updateCoordinates(coords: LayoutCoordinates) {
        if (coordinates !== coords) rootCoordinates = null
        coordinates = coords
    }

    /** 解除坐标绑定，保留最后可见矩形作为兜底。 */
    fun detach() {
        coordinates = null
        rootCoordinates = null
    }

    /** 缓存的根坐标：节点未重新放置时不逐帧回溯父链。 */
    private fun root(): LayoutCoordinates? {
        val cached = rootCoordinates
        if (cached != null && cached.isAttached) return cached
        val root = runCatching { coordinates?.takeIf { it.isAttached }?.findRootCoordinates() }.getOrNull()
        rootCoordinates = root
        return root
    }

    /** 根视口矩形；根与尺寸不变时复用缓存，避免逐帧分配。 */
    private fun rootViewport(): Rect? {
        val root = root() ?: return null
        val width = root.size.width
        val height = root.size.height
        if (!(width > 0 && height > 0)) return null
        val cached = rootViewportCache
        if (cached != null && rootViewportRoot === root &&
            rootViewportWidth == width && rootViewportHeight == height
        ) {
            return cached
        }
        val rect = Rect(0f, 0f, width.toFloat(), height.toFloat())
        rootViewportRoot = root
        rootViewportWidth = width
        rootViewportHeight = height
        rootViewportCache = rect
        return rect
    }

    /** 根坐标矩形；完全离开视口后返回最后可见位置。 */
    fun boundsInRoot(viewport: Rect? = null): Rect? {
        val coords = coordinates
        if (coords != null && coords.isAttached) {
            val live = coords.rootRect()
            if (live != null) {
                lastRect = live
                val vp = viewport ?: rootViewport()
                if (vp == null || !vp.isUsable()) {
                    if (viewport == null) lastVisibleRect = live
                    return live
                }
                if (live.overlaps(vp)) {
                    lastVisibleRect = live
                    return live
                }
                return lastVisibleRect?.takeIf { it.isUsable() } ?: live
            }
        }
        return lastVisibleRect?.takeIf { it.isUsable() } ?: lastRect?.takeIf { it.isUsable() }
    }

    internal fun isLiveVisible(viewport: Rect? = null): Boolean {
        val coords = coordinates ?: return false
        if (!coords.isAttached) return false
        val live = coords.rootRect() ?: return false
        val vp = viewport ?: rootViewport() ?: return true
        return !vp.isUsable() || live.overlaps(vp)
    }
}

private fun LayoutCoordinates.rootRect(): Rect? {
    val origin = localToRoot(Offset.Zero)
    val w = size.width.toFloat()
    val h = size.height.toFloat()
    if (!(w > 0f && h > 0f) || !origin.x.isFinite() || !origin.y.isFinite()) return null
    val rect = Rect(origin.x, origin.y, origin.x + w, origin.y + h)
    return rect.takeIf { it.isUsable() }
}

private fun Rect.isUsable(): Boolean = width > 0f && height > 0f && isFinite

/** 创建并登记一组源标识的实时几何注册。 */
@Composable
fun rememberMorphSourceRegistration(vararg keys: MorphSourceKey): MorphSourceRegistration {
    val exclusions = LocalMorphSourceExclusions.current
    val keyList = keys.toList()
    val registration = remember(exclusions, keyList) {
        MorphSourceRegistration(keyList.toSet())
    }
    DisposableEffect(exclusions, registration) {
        exclusions.registerSource(registration)
        onDispose { exclusions.unregisterSource(registration) }
    }
    return registration
}

/** 跟踪该节点的实时布局，不影响绘制与触摸。 */
fun Modifier.morphSource(registration: MorphSourceRegistration): Modifier =
    this.then(MorphSourceTrackingElement(registration))

private class MorphSourceTrackingElement(
    val registration: MorphSourceRegistration,
) : ModifierNodeElement<MorphSourceTrackingNode>() {
    override fun create(): MorphSourceTrackingNode = MorphSourceTrackingNode(registration)

    override fun update(node: MorphSourceTrackingNode) {
        node.swapRegistration(registration)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "morphSource"
        properties["keys"] = registration.keys
    }

    override fun equals(other: Any?): Boolean =
        other is MorphSourceTrackingElement && other.registration === registration

    override fun hashCode(): Int = registration.hashCode()
}

private class MorphSourceTrackingNode(
    var registration: MorphSourceRegistration,
) : Modifier.Node(), LayoutAwareModifierNode {
    private var lastCoordinates: LayoutCoordinates? = null

    override fun onPlaced(coordinates: LayoutCoordinates) {
        lastCoordinates = coordinates
        registration.updateCoordinates(coordinates)
    }

    internal fun swapRegistration(next: MorphSourceRegistration) {
        if (registration === next) return
        registration.detach()
        registration = next
        lastCoordinates?.takeIf { it.isAttached }?.let { next.updateCoordinates(it) }
    }

    override fun onDetach() {
        registration.detach()
        lastCoordinates = null
    }
}

/** 形变源节点、实时几何与自动并行状态的共享注册表。 */
@Stable
class MorphSourceExclusions {
    private var excluded: Set<MorphSourceKey> = emptySet()
    private val hiddenOwners = mutableMapOf<Any, Set<MorphSourceKey>>()
    private var hiddenIds: Set<MorphSourceKey> = emptySet()

    /** 已登记的排除节点。 */
    private val nodes = mutableSetOf<MorphSourceExclusionNode>()

    /** 源标识到可续开形变的映射。 */
    private val morphs = mutableMapOf<Any, Pair<Set<MorphSourceKey>, MorphTransition>>()

    /** 源标识到实时几何注册的映射，同一源可有多个并存实例。 */
    private val sources = mutableMapOf<MorphSourceKey, MutableList<MorphSourceRegistration>>()

    /** 按源 id 的二级索引：无作用域查询免去逐帧全表扫描。 */
    private val sourcesById = mutableMapOf<Any, MutableList<MorphSourceRegistration>>()

    /** 节点离开组合后保留的矩形。 */
    private val detachedSourceBounds = mutableMapOf<MorphSourceKey, Rect>()

    /** 当前形变参与者，用于自动并行协调。 */
    private val participants = mutableStateListOf<MorphParticipant>()
    private var nextParticipantOrder = 0L

    /** 已持有 [MorphSourceKey] 时免去每帧拆箱分配。 */
    internal fun isExcludedKey(key: MorphSourceKey): Boolean =
        excluded.matches(key) || hiddenIds.matches(key)

    internal fun register(node: MorphSourceExclusionNode) {
        nodes.add(node)
    }

    internal fun unregister(node: MorphSourceExclusionNode) {
        nodes.remove(node)
    }

    internal fun registerSource(registration: MorphSourceRegistration) {
        for (key in registration.keys) {
            detachedSourceBounds.remove(key)
            sources.getOrPut(key) { mutableListOf() } += registration
            sourcesById.getOrPut(key.id) { mutableListOf() } += registration
        }
    }

    internal fun unregisterSource(registration: MorphSourceRegistration) {
        val fallback = registration.boundsInRoot()
        for (key in registration.keys) {
            sources[key]?.let { list ->
                list -= registration
                if (list.isEmpty()) sources.remove(key)
            }
            sourcesById[key.id]?.let { list ->
                list -= registration
                if (list.isEmpty()) sourcesById.remove(key.id)
            }
            if (fallback != null && fallback.isUsable()) detachedSourceBounds[key] = fallback
        }
    }

    /**
     * 解析源标识的根坐标矩形。
     *
     * 多实例时优先可见且距 [near] 最近者；无活跃节点时返回回收前的兜底矩形。
     */
    fun sourceBounds(key: Any, viewport: Rect? = null, near: Rect? = null): Rect? {
        val target = key.toMorphSourceKey()
        if (target.scope != null) {
            val list = sources[target] ?: return detachedSourceBounds[target]
            return if (list.size == 1) {
                list[0].boundsInRoot(viewport)
            } else {
                pickSourceBounds(list, viewport, near)
            }
        }
        val list = sourcesById[target.id]
        if (list.isNullOrEmpty()) {
            return detachedSourceBounds.entries.firstOrNull { it.key.id == target.id }?.value
        }
        var single: MorphSourceRegistration? = null
        var multiple = false
        for (i in list.indices) {
            val candidate = list[i]
            if (single == null) {
                single = candidate
            } else if (single !== candidate) {
                multiple = true
                break
            }
        }
        if (!multiple) return single!!.boundsInRoot(viewport)
        val all = ArrayList<MorphSourceRegistration>(list.size)
        for (i in list.indices) {
            val candidate = list[i]
            if (all.none { it === candidate }) all += candidate
        }
        return pickSourceBounds(all, viewport, near)
    }

    private fun pickSourceBounds(
        candidates: Iterable<MorphSourceRegistration>,
        viewport: Rect?,
        near: Rect?,
    ): Rect? {
        var best: Rect? = null
        var bestVisible = false
        var bestDistance = Float.MAX_VALUE
        for (registration in candidates) {
            val bounds = registration.boundsInRoot(viewport) ?: continue
            val visible = registration.isLiveVisible(viewport)
            val distance = if (near == null || !near.isUsable()) {
                0f
            } else {
                val dx = bounds.center.x - near.center.x
                val dy = bounds.center.y - near.center.y
                dx * dx + dy * dy
            }
            if (best == null || (visible && !bestVisible) ||
                (visible == bestVisible && distance < bestDistance)
            ) {
                best = bounds
                bestVisible = visible
                bestDistance = distance
            }
        }
        return best
    }

    internal fun resolveTransitionSourceBounds(
        ids: Set<Any>,
        override: Rect?,
        fallback: Rect,
    ): Rect? {
        if (override != null && override.width > 0f && override.height > 0f) return override
        if (ids.isEmpty()) return null
        val near = fallback.takeIf { it.width > 0f && it.height > 0f }
        for (id in ids) {
            val found = sourceBounds(id, near = near)
            if (found != null && found.width > 0f && found.height > 0f) return found
        }
        return null
    }

    /** 仅失效排除状态发生变化的节点，避免无关缓存图层重录。 */
    private fun invalidateChanged(previous: Set<MorphSourceKey>, current: Set<MorphSourceKey>) {
        for (node in nodes) {
            val key = node.key
            if (previous.matches(key) != current.matches(key)) {
                node.invalidateDraw()
            }
        }
    }

    /** 登记 [owner] 需要隐藏的源；多个宿主取并集。 */
    fun setHiddenSources(owner: Any, ids: Set<Any>) {
        if (ids.isEmpty()) {
            clearHiddenSources(owner)
            return
        }
        val keys = ids.toMorphSourceKeys()
        if (hiddenOwners[owner] == keys) return
        hiddenOwners[owner] = keys
        val previous = hiddenIds
        val current = hiddenOwners.values.flatten().toSet()
        hiddenIds = current
        invalidateChanged(previous, current)
    }

    /** 清除 [owner] 的隐藏源登记。 */
    fun clearHiddenSources(owner: Any) {
        if (hiddenOwners.remove(owner) == null) return
        val previous = hiddenIds
        val current = hiddenOwners.values.flatten().toSet()
        hiddenIds = current
        invalidateChanged(previous, current)
    }

    /** 登记可被源节点点击续开的形变。 */
    fun registerMorph(owner: Any, ids: Set<Any>, morph: MorphTransition) {
        val keys = ids.toMorphSourceKeys()
        if (keys.isEmpty()) {
            morphs.remove(owner)
            return
        }
        morphs[owner] = keys to morph
    }

    /** 解除可续开形变登记。 */
    fun unregisterMorph(owner: Any) {
        morphs.remove(owner)
    }

    internal fun nextParticipantOrder(): Long = nextParticipantOrder++

    internal fun registerParticipant(participant: MorphParticipant) {
        if (participants.none { it === participant }) participants.add(participant)
    }

    /** 重新交互时提升层序。 */
    internal fun promoteParticipant(participant: MorphParticipant) {
        if (participants.none { it === participant }) return
        participant.order = nextParticipantOrder++
    }

    internal fun unregisterParticipant(participant: MorphParticipant) {
        participants.remove(participant)
    }

    /** 是否为层序最高的参与者。 */
    internal fun isTopParticipant(participant: MorphParticipant): Boolean {
        val mine = participant.orderState.longValue
        for (i in participants.indices) {
            val other = participants[i]
            if (other !== participant && other.orderState.longValue > mine) return false
        }
        return true
    }

    // 少量卡片直接读取。更多层时共享两次扫描，层序变化才重建索引。
    private val stack = derivedStateOf { participants.sortedByDescending { it.order } }
    private val backdrop = derivedStateOf { parallelBackdrops(stack.value) }

    private fun shared(self: MorphParticipant): LayerBackdrop? =
        if (participants.size > 4) backdrop.value[self] else null

    private inline fun others(
        self: MorphParticipant,
        aboveOnly: Boolean = false,
        read: (MorphParticipant) -> Unit,
    ) {
        val layers = participants.toList()
        for (i in layers.indices) {
            val other = layers[i]
            if (other === self || (aboveOnly && other.order <= self.order)) continue
            if (other.contributesToBackdrop()) read(other)
        }
    }

    internal fun aggregateScale(self: MorphParticipant, raw: Float): Float {
        shared(self)?.let { return minOf(raw, it.scale) }
        var best = raw
        others(self) { best = minOf(best, it.effectiveScale()) }
        return best
    }

    internal fun aggregateBlur(self: MorphParticipant, raw: Float): Float {
        shared(self)?.let { return maxOf(raw, it.blur) }
        var best = raw
        others(self) { best = maxOf(best, it.effectiveBlur()) }
        return best
    }

    internal fun aggregateDim(self: MorphParticipant, raw: Float): Float {
        shared(self)?.let { return maxOf(raw, it.dim) }
        var best = raw
        others(self) { best = maxOf(best, it.effectiveDim()) }
        return best
    }

    internal fun otherScale(self: MorphParticipant): Float = aggregateScale(self, 1f)

    internal fun aboveBlur(self: MorphParticipant): Float {
        shared(self)?.let { return it.aboveBlur }
        var best = 0f
        others(self, aboveOnly = true) { best = maxOf(best, it.effectiveBlur()) }
        return best
    }

    internal fun aboveDim(self: MorphParticipant): Float {
        shared(self)?.let { return it.aboveDim }
        var best = 0f
        others(self, aboveOnly = true) { best = maxOf(best, it.effectiveDim()) }
        return best
    }

    /** 查找该源上可续开的最高层形变。 */
    internal fun findReopenable(id: Any): MorphTransition? {
        val key = id.toMorphSourceKey()
        var found: MorphTransition? = null
        for ([ids, morph] in morphs.values) {
            if (ids.matches(key) && morph.canReopen &&
                (found == null || morph.layerOrder.value > found.layerOrder.value)
            ) {
                found = morph
            }
        }
        return found
    }

    /** 设置快照排除的源；须在绘制期外调用。与 [restoreSources] 成对使用。 */
    fun excludeSources(ids: Set<Any>) {
        val keys = ids.toMorphSourceKeys()
        if (keys == excluded) return
        val previous = excluded
        excluded = keys
        invalidateChanged(previous, keys)
    }

    /** 清除快照排除；须在绘制期外调用。 */
    fun restoreSources() {
        if (excluded.isEmpty()) return
        val previous = excluded
        excluded = emptySet()
        invalidateChanged(previous, emptySet())
    }
}

/** 每层只读其他层的贡献，自身的原始值由调用方合并。 */
private class LayerBackdrop(
    val aboveScale: Float,
    val aboveBlur: Float,
    val aboveDim: Float,
    var scale: Float,
    var blur: Float,
    var dim: Float,
)

/** 从上到下记录遮挡，再从下到上合并下层。每层只采样一次。 */
private fun parallelBackdrops(layers: List<MorphParticipant>): Map<MorphParticipant, LayerBackdrop> {
    val result = HashMap<MorphParticipant, LayerBackdrop>(layers.size)
    var scale = 1f
    var blur = 0f
    var dim = 0f
    for (layer in layers) {
        val active = layer.contributesToBackdrop()
        val value = LayerBackdrop(
            scale, blur, dim,
            if (active) layer.effectiveScale() else 1f,
            if (active) layer.effectiveBlur() else 0f,
            if (active) layer.effectiveDim() else 0f,
        )
        result[layer] = value
        scale = minOf(scale, value.scale)
        blur = maxOf(blur, value.blur)
        dim = maxOf(dim, value.dim)
    }
    scale = 1f
    blur = 0f
    dim = 0f
    for (i in layers.indices.reversed()) {
        val value = result.getValue(layers[i])
        val ownScale = value.scale
        val ownBlur = value.blur
        val ownDim = value.dim
        value.scale = minOf(value.aboveScale, scale)
        value.blur = maxOf(value.aboveBlur, blur)
        value.dim = maxOf(value.aboveDim, dim)
        scale = minOf(scale, ownScale)
        blur = maxOf(blur, ownBlur)
        dim = maxOf(dim, ownDim)
    }
    return result
}

/** 形变参与者的最小状态。 */
internal class MorphParticipant(
    initialOrder: Long,
    val isActive: () -> Boolean,
    val rawScale: () -> Float,
    val rawBlur: () -> Float,
    val rawDim: () -> Float,
    /** 层可见度（0..1）：退出淡出期间按比例削弱本层对聚合背景的影响。 */
    val visibility: () -> Float = { 1f },
    /** 落定后是否继续参与背景聚合与对下层的压暗/模糊。 */
    val contributesWhenInactive: Boolean = false,
) {
    /** 层序，越大越靠上。 */
    internal val orderState = mutableLongStateOf(initialOrder)
    var order: Long
        get() = orderState.longValue
        internal set(value) { orderState.longValue = value }

    fun contributesToBackdrop(): Boolean = isActive() || contributesWhenInactive

    private fun visible(): Float = visibility().coerceIn(0f, 1f)

    fun effectiveScale(): Float = 1f + (rawScale() - 1f) * visible()

    fun effectiveBlur(): Float = rawBlur() * visible()

    fun effectiveDim(): Float = rawDim() * visible()
}

/** 未提供局部集合时使用的共享实例。 */
private val GlobalMorphSourceExclusions = MorphSourceExclusions()

/** 当前页面的源注册与排除集合。 */
val LocalMorphSourceExclusions = staticCompositionLocalOf { GlobalMorphSourceExclusions }

/** 创建页面级源注册与排除集合。 */
@Composable
fun rememberMorphSourceExclusions(): MorphSourceExclusions = remember { MorphSourceExclusions() }

/**
 * 将节点标记为形变源：排除期间跳过该节点绘制，并登记实时几何供形变解析。
 */
@Suppress("ModifierFactoryUnreferencedReceiver")
@Composable
fun Modifier.morphSourceExclusion(id: Any): Modifier {
    val exclusions = LocalMorphSourceExclusions.current
    val element = remember(id, exclusions) { MorphSourceExclusionElement(id, exclusions) }
    return this.then(element)
}

/** 带作用域的源标记；不同页面中的同名源互不影响。 */
@Suppress("ModifierFactoryUnreferencedReceiver")
@Composable
fun Modifier.morphSourceExclusion(id: Any, scope: Any?): Modifier =
    morphSourceExclusion(MorphSourceKey(id, scope))

/** [Modifier.morphSourceExclusion] 的无接收者版本。 */
@Composable
fun morphSourceExclusion(id: Any): Modifier = Modifier.morphSourceExclusion(id)

/** 一个节点对应多个源标识。 */
@Composable
fun Modifier.morphSourceExclusions(ids: Set<Any>): Modifier {
    var result = this
    ids.forEach { id -> result = result.morphSourceExclusion(id) }
    return result
}

private class MorphSourceExclusionElement(
    val id: Any,
    val exclusions: MorphSourceExclusions,
) : ModifierNodeElement<MorphSourceExclusionNode>() {

    override fun create(): MorphSourceExclusionNode = MorphSourceExclusionNode(id, exclusions)

    override fun update(node: MorphSourceExclusionNode) {
        if (node.id != id || node.exclusions !== exclusions) {
            if (node.isAttached) node.detachBindings()
            node.id = id
            node.key = id.toMorphSourceKey()
            node.exclusions = exclusions
            if (node.isAttached) node.attachBindings()
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "morphSourceExclusion"
        properties["id"] = id
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MorphSourceExclusionElement) return false
        return id == other.id && exclusions === other.exclusions
    }

    override fun hashCode(): Int = 31 * id.hashCode() + exclusions.hashCode()
}

internal class MorphSourceExclusionNode(
    var id: Any,
    var exclusions: MorphSourceExclusions,
) : Modifier.Node(), DrawModifierNode, PointerInputModifierNode, LayoutAwareModifierNode {

    private var pointerId: PointerId? = null
    private var downPosition = Offset.Zero
    private var downMorph: MorphTransition? = null
    private var moved = false
    private var registration: MorphSourceRegistration? = null
    private var lastCoordinates: LayoutCoordinates? = null

    var key: MorphSourceKey = id.toMorphSourceKey()
        internal set

    override fun onAttach() {
        attachBindings()
    }

    override fun onDetach() {
        detachBindings()
        lastCoordinates = null
    }

    internal fun attachBindings() {
        exclusions.register(this)
        val source = MorphSourceRegistration(setOf(key))
        lastCoordinates?.takeIf { it.isAttached }?.let(source::updateCoordinates)
        registration = source
        exclusions.registerSource(source)
    }

    internal fun detachBindings() {
        exclusions.unregister(this)
        registration?.let { source ->
            exclusions.unregisterSource(source)
            source.detach()
        }
        registration = null
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        lastCoordinates = coordinates
        registration?.updateCoordinates(coordinates)
    }

    override fun ContentDrawScope.draw() {
        if (!exclusions.isExcludedKey(key)) drawContent()
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        val changes = pointerEvent.changes
        val current = pointerId
        if (current == null) {
            if (changes.size != 1) return
            val change = changes[0]
            if (!change.changedToDownIgnoreConsumed()) return
            val morph = exclusions.findReopenable(key) ?: return
            pointerId = change.id
            downPosition = change.position
            downMorph = morph
            moved = false
            return
        }
        val change = changes.firstOrNull { it.id == current }
        if (change == null) {
            resetPointer()
            return
        }
        if (changes.size > 1 || change.isConsumed) moved = true
        if (!change.pressed) {
            val morph = downMorph
            val shouldReopen = !moved && morph != null && morph.canReopen
            resetPointer()
            if (shouldReopen) {
                // 消费抬起事件，避免同时触发源卡点击。
                change.consume()
                morph.reopen()
            }
            return
        }
        if ((change.position - downPosition).getDistance() > with(requireDensity()) { 8.dp.toPx() }) {
            moved = true
        }
    }

    override fun onCancelPointerInput() {
        resetPointer()
    }

    private fun resetPointer() {
        pointerId = null
        downMorph = null
        moved = false
    }
}
