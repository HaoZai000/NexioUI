package com.haooz.nexioui.dropdown

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 两套菜单共用的滑选命中逻辑：优化改写后用这组测试锁住行为。
 *
 * 这里只测纯状态逻辑，不依赖 Compose 宿主；命中口径变了（层级优先级、最近项钳制、
 * 禁用项跳过）会直接让滑选落到错误的条目上。
 */
class DropdownHitTestTest {

    private fun register(
        state: DropdownPanelDragSelectState,
        layer: Int,
        start: Float,
        end: Float,
        enabled: Boolean = true,
    ): DropdownPanelEntry = DropdownPanelEntry().apply {
        this.layer = layer
        this.enabled = enabled
        state.register(this)
        state.updateBounds(this, start, end)
    }

    @Test
    fun 二级展开时一级不再命中() {
        val state = DropdownPanelDragSelectState()
        val first = register(state, layer = 0, start = 0f, end = 100f)
        val second = register(state, layer = 1, start = 0f, end = 100f)

        assertSame(second, state.hitTest(50f), "最高层应优先命中")
        assertSame(second, state.maskTarget)

        // 收起动画一开始二级条目被禁用，命中必须立刻交还一级。
        second.enabled = false
        assertSame(first, state.hitTest(50f))
    }

    @Test
    fun 滑出条目时钳到最近项但不选中() {
        val state = DropdownPanelDragSelectState()
        val entry = register(state, layer = 0, start = 20f, end = 40f)

        assertNull(state.hitTest(0f), "落在条目外不应选中")
        assertSame(entry, state.maskTarget, "遮罩应停在最近项")

        assertNull(state.hitTest(100f))
        assertSame(entry, state.maskTarget)
    }

    @Test
    fun 禁用项不参与命中也不作为最近项() {
        val state = DropdownPanelDragSelectState()
        register(state, layer = 0, start = 0f, end = 50f, enabled = false)
        val enabled = register(state, layer = 0, start = 50f, end = 100f)

        assertNull(state.hitTest(25f))
        assertSame(enabled, state.maskTarget)
    }

    @Test
    fun 未上报内容区时退回手势节点范围() {
        val state = DropdownPanelDragSelectState()
        state.hostBoundsInRoot = Rect(10f, 20f, 110f, 80f)

        assertTrue(state.containsMenu(Offset(20f, 30f)))
        assertFalse(state.containsMenu(Offset(5f, 30f)))
    }
}
