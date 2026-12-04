package com.haooz.nexioui.scrolledge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 锁住材质判据：只有「内容真的滚过阈值」才算。
 *
 * 这些断言就是全站顶栏 / 弹窗标题栏材质的行为契约，任何改动都必须先过这一关。
 */
class ScrollEdgeStateTest {

    private val threshold = 30f

    @Test
    fun 没有滚动容器接管时不亮材质() {
        val edge = ScrollEdgeState()
        assertFalse(edge.isBound)
        assertFalse(edge.isUnderEdge(threshold))
    }

    @Test
    fun 滚过阈值才亮_回到顶部立刻灭() {
        val edge = ScrollEdgeState()
        val source = ScrollEdgeSource(reportsScroll = true)
        edge.attach(source)

        assertFalse(edge.isUnderEdge(threshold), "停在顶部不该亮")

        source.scrolledPx = threshold + 1f
        assertTrue(edge.isUnderEdge(threshold), "滚过阈值该亮")

        source.scrolledPx = 0f
        assertFalse(edge.isUnderEdge(threshold), "回到顶部必须灭")
    }

    @Test
    fun 往下拉回弹不触发材质() {
        val edge = ScrollEdgeState()
        val source = ScrollEdgeSource(reportsScroll = true)
        edge.attach(source)

        // 往下拉：内容被拉离顶端，位移为正
        source.overScrollPx = 220f
        assertFalse(edge.isUnderEdge(threshold), "下拉回弹不该让材质出现")

        source.overScrollPx = threshold
        assertFalse(edge.isUnderEdge(threshold), "没超过阈值同样不算")
    }

    @Test
    fun 内容不足一屏时向上顶出边缘要触发材质() {
        val edge = ScrollEdgeState()
        val source = ScrollEdgeSource(reportsScroll = true)
        edge.attach(source)

        // 短页面滚不动：scrolledPx 恒为 0，只有向上顶这一条路
        assertEquals(0f, edge.scrolledPx)

        // 往上顶：内容被推过底端、钻进组件下方，位移为负
        source.overScrollPx = -(threshold + 1f)
        assertTrue(edge.isUnderEdge(threshold), "内容真的钻到组件下方了，该出材质")

        // 回弹结束
        source.overScrollPx = 0f
        assertFalse(edge.isUnderEdge(threshold), "回弹归位后必须灭")
    }

    @Test
    fun 只负责回弹的外层容器不参与滚动判据() {
        val edge = ScrollEdgeState()
        val inner = ScrollEdgeSource(reportsScroll = true)
        val outer = ScrollEdgeSource(reportsScroll = false)

        edge.attach(inner)
        inner.scrolledPx = 120f
        // 外层回弹容器后挂上来，不能把内层列表的真实位移顶掉
        edge.attach(outer)
        outer.overScrollPx = 90f

        assertEquals(120f, edge.scrolledPx, "滚动位移应取带位置的那个容器")
        assertTrue(edge.isUnderEdge(threshold))
    }

    @Test
    fun 容器摘下后归零() {
        val edge = ScrollEdgeState()
        val source = ScrollEdgeSource(reportsScroll = true)
        edge.attach(source)
        source.scrolledPx = 400f
        assertTrue(edge.isUnderEdge(threshold))

        edge.detach(source)
        assertFalse(edge.isUnderEdge(threshold))
        assertEquals(0f, edge.scrolledPx)
    }

    @Test
    fun 同一页多个容器以后挂上来的为准() {
        val edge = ScrollEdgeState()
        val first = ScrollEdgeSource(reportsScroll = true)
        val second = ScrollEdgeSource(reportsScroll = true)
        edge.attach(first)
        first.scrolledPx = 500f
        edge.attach(second)

        assertEquals(0f, edge.scrolledPx, "后挂的容器接管判据")
        second.scrolledPx = 60f
        assertEquals(60f, edge.scrolledPx)
    }
}
