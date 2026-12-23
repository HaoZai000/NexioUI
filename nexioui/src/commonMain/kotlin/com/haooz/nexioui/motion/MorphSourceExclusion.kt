package com.haooz.nexioui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo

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
    return remember(id, exclusions) { MorphSourceExclusionElement(id, exclusions) }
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
    ids.forEach { id -> result = morphSourceExclusion(id) }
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
) : Modifier.Node(), DrawModifierNode {

    override fun onAttach() {
        exclusions.register(this)
    }

    override fun onDetach() {
        exclusions.unregister(this)
    }

    override fun ContentDrawScope.draw() {
        if (!exclusions.isExcluded(id)) drawContent()
    }
}
