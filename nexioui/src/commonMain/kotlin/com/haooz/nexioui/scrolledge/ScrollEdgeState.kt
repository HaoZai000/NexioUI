package com.haooz.nexioui.scrolledge

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * 组件边缘下方内容的真实状态，两个真值都由滚动容器自己上报，不做累计。
 *
 * - [scrolledPx]：内容被滚出边缘多少像素（停在顶部必为 0）。
 * - [pushedUpPx]：内容被向上顶出边缘多少像素（不足一屏、滚不动的页面只能靠它）。
 *
 * 判据见 [isUnderEdge]：滚进去了或被顶上去了才算；往下拉（内容被拉离边缘）不算。
 */
@Stable
class ScrollEdgeState {

    /** 已挂上来的滚动容器；后挂的生效。 */
    private val sources = mutableStateListOf<ScrollEdgeSource>()

    /** 是否有容器接管。没有接管时判据恒 false，不会凭空亮材质。 */
    val isBound: Boolean
        get() = sources.isNotEmpty()

    /** 与 scrolledPx 使用同一个容器，避免误滚动后台页面或外层回弹容器。 */
    internal val scrollToTop: (() -> Unit)?
        get() = sources.lastOrNull { it.reportsScroll }?.scrollToTop

    /** 内容滚出边缘的位移（px，>= 0）。取最近挂上来的「带位置」的容器。 */
    val scrolledPx: Float
        get() = sources.lastOrNull { it.reportsScroll }?.scrolledPx ?: 0f

    /** 当前最大越界位移（px，正 = 被拉离顶端，负 = 被推过底端）。只供采样重录。 */
    val overScrollPx: Float
        get() {
            var result = 0f
            for (i in sources.indices) {
                val value = sources[i].overScrollPx
                if (abs(value) > abs(result)) result = value
            }
            return result
        }

    /** 内容被向上顶出边缘的位移（px，>= 0）。下拉方向不算。 */
    val pushedUpPx: Float
        get() {
            var result = 0f
            for (i in sources.indices) {
                val value = -sources[i].overScrollPx
                if (value > result) result = value
            }
            return result
        }

    /** 内容是否真的位于组件边缘下方：滚过阈值，或被向上顶出阈值。 */
    fun isUnderEdge(thresholdPx: Float): Boolean =
        scrolledPx > thresholdPx || pushedUpPx > thresholdPx

    internal fun attach(source: ScrollEdgeSource) {
        if (!sources.contains(source)) sources.add(source)
    }

    internal fun detach(source: ScrollEdgeSource) {
        sources.remove(source)
    }
}

/**
 * 一个容器上报给 [ScrollEdgeState] 的通道。
 *
 * 普通状态量，观测到变化直接写 —— 不用 `derivedStateOf`：派生状态在修饰符节点里可能记不到
 * 读取依赖，值会静默停在 0（表现为「只有回弹能触发材质」）。
 */
@Stable
internal class ScrollEdgeSource(
    /** 是否提供滚动位置；只负责回弹的外层容器为 false。 */
    val reportsScroll: Boolean,
    val scrollToTop: (() -> Unit)? = null,
) {
    var scrolledPx by mutableFloatStateOf(0f)
    var overScrollPx by mutableFloatStateOf(0f)
}

/** 当前作用域的边缘状态，由页面壳 / 弹窗下发；没有下发时为 null（只回弹、不参与材质）。 */
val LocalScrollEdgeState = compositionLocalOf<ScrollEdgeState?> { null }
