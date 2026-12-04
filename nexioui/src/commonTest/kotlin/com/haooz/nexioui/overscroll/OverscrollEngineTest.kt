package com.haooz.nexioui.overscroll

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 锁住回弹的两条硬约束：
 *
 * 1. 阻尼基准是「容器自己的高度」，不是窗口高度 —— 不足一屏的页面 / 半屏弹窗，
 *    回弹幅度必须跟着容器收窄，否则内容会被整段推出自己的可视区域。
 * 2. 容器还没量出来（高度 0）时绝不能算出 NaN —— NaN 一旦传进 layout，整页会画不出来。
 */
class OverscrollEngineTest {

    private fun engine(range: Float): Pair<OverscrollEngine, () -> Float> {
        val engine = OverscrollEngine(isVertical = true, nestedScrollToParent = false)
        engine.attached = true
        var offset = 0f
        engine.onOffsetChanged = { offset = it }
        engine.setRange(range)
        return engine to { offset }
    }

    private fun OverscrollEngine.dragBy(px: Float) {
        onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, px),
            source = NestedScrollSource.UserInput,
        )
    }

    @Test
    fun 阻尼基准跟着容器高度走() {
        val (tall, tallOffset) = engine(range = 900f)
        val (short, shortOffset) = engine(range = 300f)

        // 手指位移一样多时，矮容器被推出去的更少
        tall.dragBy(300f)
        short.dragBy(300f)

        assertTrue(tallOffset() > 0f, "往下拉应该有位移")
        assertTrue(shortOffset() > 0f, "往下拉应该有位移")
        assertTrue(
            abs(shortOffset()) < abs(tallOffset()),
            "容器更矮时回弹幅度必须更小：short=${shortOffset()} tall=${tallOffset()}",
        )
    }

    @Test
    fun 位移永远不会超过容器高度的三分之一() {
        val (engine, offset) = engine(range = 600f)
        // 手指位移远超基准长度：阻尼公式上限是 range/3
        repeat(20) { engine.dragBy(200f) }
        assertTrue(
            abs(offset()) <= 600f / 3f + 1f,
            "越界位移必须被阻尼钳住，实际 ${offset()}",
        )
    }

    @Test
    fun 容器高度为零时不产生NaN位移() {
        val (engine, offset) = engine(range = 0f)
        engine.dragBy(240f)
        assertEquals(0f, offset(), "高度为 0 时不能算出位移，更不能算出 NaN")
    }

    @Test
    fun 反向拖动先吃掉越界位移() {
        val (engine, offset) = engine(range = 600f)
        engine.dragBy(400f)
        val pushed = offset()
        assertTrue(pushed > 0f)

        // 往回拖同样的距离，越界位移必须被抵消掉
        engine.dragBy(-400f)
        assertEquals(0f, offset(), "往回拖应先把越界量吃掉，实际 ${offset()}")
    }
}
