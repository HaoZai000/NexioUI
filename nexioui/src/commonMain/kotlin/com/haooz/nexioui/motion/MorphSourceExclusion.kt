package com.haooz.nexioui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * 形变快照的「源排除」集合：
 * 录整页快照期间让指定源元素在绘制期整笔跳过，源背后的页面内容照常入画
 */
@Stable
class MorphSourceExclusions {
    private var excluded: Set<Any> = emptySet()
    private val hiddenOwners = mutableMapOf<Any, Set<Any>>()
    private var hiddenIds: Set<Any> = emptySet()

    /** 登记过的排除节点：集合变化时只失效排除状态真正变化的节点。 */
    private val nodes = mutableSetOf<MorphSourceExclusionNode>()

    /** 已登记的可反向打开形变：源卡在退出动画期间被点击时由库直接续开。 */
    private val morphs = mutableMapOf<Any, Pair<Set<Any>, MorphTransition>>()

    /**
     * 当前仍在过渡中的形变参与者（展开/收起/续开/跟手）。
     * 同一集合里的多个形变不用调用方拿协调器，就能自动共享背景进度并互压旧覆盖层。
     */
    private val participants = mutableStateListOf<MorphParticipant>()
    private var nextParticipantOrder = 0L

    /** 这一遍绘制里 [id] 是否应跳过；只应在绘制期读（[morphSourceExclusion] 内部会读）。 */
    fun isExcluded(id: Any): Boolean = id in excluded || id in hiddenIds

    internal fun register(node: MorphSourceExclusionNode) {
        nodes.add(node)
    }

    internal fun unregister(node: MorphSourceExclusionNode) {
        nodes.remove(node)
    }

    /**
     * 只失效排除状态发生变化的源节点，迫使它们所在的缓存图层在下一帧开头重录。
     *
     * 连续形变打断时排除集合通常只增减一个会话的 id（如 {A} → {A, B} → {B}）；
     * 无差别失效屏幕上所有源节点会把未变化的卡片缓存图层也打回重录，白白放大每帧绘制成本。
     */
    private fun invalidateChanged(previous: Set<Any>, current: Set<Any>) {
        for (node in nodes) {
            if ((node.id in previous) != (node.id in current)) node.invalidateDraw()
        }
    }

    /**
     * 按宿主（例如一个 LiveMirroredMorphBackdrop）登记形变期间要隐藏的源 id；
     * 多个宿主并行时取并集，只隐藏真正参与形变的源卡。
     */
    fun setHiddenSources(owner: Any, ids: Set<Any>) {
        if (ids.isEmpty()) {
            clearHiddenSources(owner)
            return
        }
        if (hiddenOwners[owner] == ids) return
        hiddenOwners[owner] = ids
        val previous = hiddenIds
        val current = hiddenOwners.values.flatten().toSet()
        hiddenIds = current
        invalidateChanged(previous, current)
    }

    fun clearHiddenSources(owner: Any) {
        if (hiddenOwners.remove(owner) == null) return
        val previous = hiddenIds
        val current = hiddenOwners.values.flatten().toSet()
        hiddenIds = current
        invalidateChanged(previous, current)
    }

    /** 登记一个正在使用这些源卡的形变；退出期间源卡点击会反向打开该形变，无需宿主额外接手势。 */
    fun registerMorph(owner: Any, ids: Set<Any>, morph: MorphTransition) {
        if (ids.isEmpty()) {
            morphs.remove(owner)
            return
        }
        morphs[owner] = ids to morph
    }

    fun unregisterMorph(owner: Any) {
        morphs.remove(owner)
    }

    internal fun nextParticipantOrder(): Long = nextParticipantOrder++

    internal fun registerParticipant(participant: MorphParticipant) {
        if (participants.none { it === participant }) participants.add(participant)
    }

    /** 再次交互（如退出途中反向续开）：把该形变提到层序最上，成为最新交互的顶层。 */
    internal fun promoteParticipant(participant: MorphParticipant) {
        if (participants.none { it === participant }) return
        participant.order = nextParticipantOrder++
    }

    internal fun unregisterParticipant(participant: MorphParticipant) {
        participants.remove(participant)
    }

    /** 只有层序最高的形变参与返回分发，避免下层/退出中的会话抢走顶层返回。 */
    internal fun isTopParticipant(participant: MorphParticipant): Boolean {
        val mine = participant.orderState.longValue
        for (i in participants.indices) {
            val other = participants[i]
            if (other !== participant && other.orderState.longValue > mine) return false
        }
        return true
    }

    /** 同一组内仍在过渡（或本身是已落定顶层页）的形变取更展开的一份背景缩放。 */
    internal fun aggregateScale(self: MorphParticipant, raw: Float): Float {
        var best = raw
        for (i in participants.indices) {
            val other = participants[i]
            if (other === self || !other.contributesToBackdrop()) continue
            val value = other.rawScale()
            if (value < best) best = value
        }
        return best
    }

    internal fun aggregateBlur(self: MorphParticipant, raw: Float): Float {
        var best = raw
        for (i in participants.indices) {
            val other = participants[i]
            if (other === self || !other.contributesToBackdrop()) continue
            val value = other.rawBlur()
            if (value > best) best = value
        }
        return best
    }

    internal fun aggregateDim(self: MorphParticipant, raw: Float): Float {
        var best = raw
        for (i in participants.indices) {
            val other = participants[i]
            if (other === self || !other.contributesToBackdrop()) continue
            val value = other.rawDim()
            if (value > best) best = value
        }
        return best
    }

    /**
     * 其他并行形变当前共享背景的缩放（不含自己）。
     * 用于源卡最终落点/起点：背景被其他形变缩小时，源卡在图面上也是缩过的。
     */
    internal fun otherScale(self: MorphParticipant): Float {
        var best = 1f
        for (i in participants.indices) {
            val other = participants[i]
            if (other === self || !other.contributesToBackdrop()) continue
            val value = other.rawScale()
            if (value < best) best = value
        }
        return best
    }

    /** 层序比 [self] 更高、仍在过渡中的形变（画在它上面）的模糊进度。 */
    internal fun aboveBlur(self: MorphParticipant): Float {
        var best = 0f
        for (i in participants.indices) {
            val other = participants[i]
            if (other.order <= self.order || !other.isActive()) continue
            val value = other.rawBlur()
            if (value > best) best = value
        }
        return best
    }

    /** 层序比 [self] 更高、仍在过渡中的形变（画在它上面）的压暗 alpha。 */
    internal fun aboveDim(self: MorphParticipant): Float {
        var best = 0f
        for (i in participants.indices) {
            val other = participants[i]
            if (other.order <= self.order || !other.isActive()) continue
            val value = other.rawDim()
            if (value > best) best = value
        }
        return best
    }

    /** 找到该源卡上正在退出的形变；多个时取层序最高的一个。 */
    internal fun findReopenable(id: Any): MorphTransition? {
        var found: MorphTransition? = null
        for ([ids, morph] in morphs.values) {
            if (id in ids && morph.canReopen &&
                (found == null || morph.layerOrder.value > found.layerOrder.value)
            ) {
                found = morph
            }
        }
        return found
    }

    /**
     * 开始排除 [ids] 这些源（必须在绘制期外调用）。
     *
     * 切换字段并失效相关图层；下一帧根绘制开头图层重录时，源元素已被跳过。
     * 与 [restoreSources] 成对使用。
     */
    fun excludeSources(ids: Set<Any>) {
        if (ids == excluded) return
        val previous = excluded
        excluded = ids
        invalidateChanged(previous, ids)
    }

    /** 结束排除，恢复实时页面里源元素的绘制（必须在绘制期外调用）。 */
    fun restoreSources() {
        if (excluded.isEmpty()) return
        val previous = excluded
        excluded = emptySet()
        invalidateChanged(previous, emptySet())
    }
}

/** 一个正在使用形变的参与者：库内自动聚合背景与旧覆盖层效果的最小信息。 */
internal class MorphParticipant(
    initialOrder: Long,
    val isActive: () -> Boolean,
    val rawScale: () -> Float,
    val rawBlur: () -> Float,
    val rawDim: () -> Float,
    /** 顶层并行浮层落定后仍保持共享背景状态（课程卡多实例浮层）；嵌套父页保持 false。 */
    val contributesWhenInactive: Boolean = false,
) {
    /** 层序：越大越靠上；重新交互时由 [MorphSourceExclusions.promoteParticipant] 提升。 */
    internal val orderState = mutableLongStateOf(initialOrder)
    var order: Long
        get() = orderState.longValue
        internal set(value) { orderState.longValue = value }

    fun contributesToBackdrop(): Boolean = isActive() || contributesWhenInactive
}

/** 没有提供者时共用的空集合：永远不排除任何源。 */
private val EmptyMorphSourceExclusions = MorphSourceExclusions()

/**
 * 当前页面提供的源排除集合。
 *
 * 页面根用 [LocalMorphSourceExclusions] 提供后，形变源元素用 [morphSourceExclusion] 标记；
 * 没有提供时源元素照常绘制。
 */
val LocalMorphSourceExclusions = staticCompositionLocalOf { EmptyMorphSourceExclusions }

/** 记住一份源排除集合，供页面根提供给 [LocalMorphSourceExclusions]。 */
@Composable
fun rememberMorphSourceExclusions(): MorphSourceExclusions = remember { MorphSourceExclusions() }

/**
 * 把本节点标记为形变源：快照录制期间若命中 [id]，这一遍绘制整笔跳过
 * （不是 alpha = 0，子节点的绘制与自身底色都不发生），源背后真实的页面内容照常画进快照。
 *
 * 判定在绘制期求值，不触发重组；布局占位不变，所以源矩形与相邻节点几何都不受影响。
 */
@Suppress("ModifierFactoryUnreferencedReceiver")
@Composable
fun Modifier.morphSourceExclusion(id: Any): Modifier {
    val exclusions = LocalMorphSourceExclusions.current
    val element = remember(id, exclusions) { MorphSourceExclusionElement(id, exclusions) }
    return this.then(element)
}

/**
 * 无接收者入口：[Modifier.morphSourceExclusion] 的等价写法，供直接把它当作 Modifier 使用的调用点。
 */
@Composable
fun morphSourceExclusion(id: Any): Modifier = Modifier.morphSourceExclusion(id)

/**
 * 一个节点对应多个源 id（例如同名课程聚合成的一张卡）：命中其中任意一个都整笔跳过。
 */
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
            if (node.isAttached) node.exclusions.unregister(node)
            node.id = id
            node.exclusions = exclusions
            if (node.isAttached) exclusions.register(node)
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
) : Modifier.Node(), DrawModifierNode, PointerInputModifierNode {

    private var pointerId: PointerId? = null
    private var downPosition = Offset.Zero
    private var downMorph: MorphTransition? = null
    private var moved = false

    override fun onAttach() {
        exclusions.register(this)
    }

    override fun onDetach() {
        exclusions.unregister(this)
    }

    override fun ContentDrawScope.draw() {
        if (!exclusions.isExcluded(id)) drawContent()
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        val changes = pointerEvent.changes
        val current = pointerId
        if (current == null) {
            if (changes.size != 1) return
            val change = changes[0]
            if (!change.changedToDownIgnoreConsumed()) return
            val morph = exclusions.findReopenable(id) ?: return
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
                // 消费抬起，取消源卡自身点击，只做反向续开。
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
