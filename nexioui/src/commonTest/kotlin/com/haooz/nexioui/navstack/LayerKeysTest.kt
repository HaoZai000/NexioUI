package com.haooz.nexioui.navstack

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 层 key 分配契约：裸 id 只在首次出现时用，重复出现顺延 `#2`/`#3`
 * （同一帧两次 `SaveableStateProvider(同 key)` 会让 SaveableStateHolder 抛异常崩屏），
 * 退场层必须沿用它在栈里时的 key（换 key 会让 `ReusableContent` 整层重建、滚动位置归零）。
 */
class LayerKeysTest {
    private data class Route(val id: String)

    @Test
    fun firstOccurrenceBareIdRepeatsSuffixed() {
        val (stackKeys, exitKey) = layerKeys(
            listOf(Route("a"), Route("a"), Route("b")),
            exiting = null,
            routeKey = { it.id },
        )
        assertEquals(listOf("a", "a#2", "b"), stackKeys)
        assertNull(exitKey)
    }

    @Test
    fun exitingLayerKeepsTheKeyItHadInTheStack() {
        val stackBeforePop = listOf(Route("a"), Route("b"))
        val keyInStack = poppedLayerKey(stackBeforePop) { it.id }
        assertEquals("b", keyInStack)

        val exiting = ExitingLayer(stackBeforePop.last(), keyInStack)
        // 出栈后这一帧：栈内 key 是同一套分配的前 N 个，退场层仍是出栈前的最后一个
        val (stackKeys, exitKey) = layerKeys(listOf(Route("a")), exiting) { it.id }
        assertEquals(listOf("a"), stackKeys)
        assertEquals(keyInStack, exitKey)
        assertTrue(stackKeys.none { it == exitKey })
    }

    @Test
    fun exitingKeySurvivesDuplicateRoutesInStack() {
        val stackBeforePop = listOf(Route("a"), Route("a"))
        val exiting = ExitingLayer(stackBeforePop.last(), poppedLayerKey(stackBeforePop) { it.id })
        assertEquals("a#2", exiting.key)

        val (stackKeys, exitKey) = layerKeys(listOf(Route("a")), exiting) { it.id }
        assertEquals(listOf("a"), stackKeys)
        assertEquals(exiting.key, exitKey)
        assertTrue(stackKeys.none { it == exitKey })
    }

    @Test
    fun keysStayUniqueAcrossAWholeStack() {
        val stackKeys = layerKeys(
            listOf(Route("a"), Route("a"), Route("a"), Route("b"), Route("b")),
            exiting = null,
            routeKey = { it.id },
        ).first
        assertEquals(listOf("a", "a#2", "a#3", "b", "b#2"), stackKeys)
        assertEquals(stackKeys.size, stackKeys.toSet().size)
    }
}
