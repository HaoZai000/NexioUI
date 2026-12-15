package com.haooz.nexioui.motion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.haooz.nexioui.ensureSkikoBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 锁住并行形变的背景排除集合顺序与「先录下一张快照、再移除旧覆盖层」的交接顺序。 */
@OptIn(ExperimentalTestApi::class)
class ParallelMorphCoordinatorTest {

    @Test
    fun 退出中与会话一起排除_播完后先换快照再移除() = runComposeUiTest {
        ensureSkikoBackend()
        val events = mutableListOf<String>()
        var coordinator by mutableStateOf<ParallelMorphCoordinator<String>?>(null)
        setContent {
            coordinator = rememberParallelMorphCoordinator(
                captureBackdrop = { exclude ->
                    events += "capture:${exclude.map { it.toString() }.sorted()}"
                    null
                },
                onSessionRemoved = { session -> events += "remove:${session.payload}" },
            )
        }
        waitForIdle()
        val c = coordinator!!
        runOnIdle {
            c.open(setOf<Any>("a"), "A")
        }
        waitForIdle()
        runOnIdle {
            val a = c.sessions.single()
            c.onExitStart(a)
            c.open(setOf<Any>("b"), "B")
        }
        waitForIdle()
        runOnIdle {
            val a = c.sessions.first()
            c.onExitFinished(a)
        }
        waitForIdle()
        assertEquals(
            listOf(
                "capture:[a]",
                "capture:[a, b]",
                "capture:[b]",
                "remove:A",
            ),
            events,
            "A 退出中与 B 一起排除；A 播完后先录只排除 B 的快照，再移除 A",
        )
        assertEquals(listOf("B"), c.sessions.map { it.payload })

        events.clear()
        runOnIdle {
            c.onExitFinished(c.sessions.single())
        }
        waitForIdle()
        assertEquals(emptyList(), c.sessions)
        assertEquals(listOf("remove:B"), events, "最后一个会话播完直接移除，不再重录背景")
    }

    @Test
    fun 连续打断时取消过期录制_只落最新排除集合的快照() = runComposeUiTest {
        ensureSkikoBackend()
        val starts = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
        var coordinator by mutableStateOf<ParallelMorphCoordinator<String>?>(null)
        setContent {
            val gc = LocalGraphicsContext.current
            val snapshot = remember(gc) { TransitionLayerSnapshot(gc.createGraphicsLayer()) }
            coordinator = rememberParallelMorphCoordinator(
                captureBackdrop = { exclude ->
                    val key = exclude.map { it.toString() }.sorted().joinToString(",")
                    starts += key
                    val gate = gates.getOrPut(key) { CompletableDeferred() }
                    try {
                        gate.await()
                    } catch (e: CancellationException) {
                        cancelled += key
                        throw e
                    }
                    snapshot
                },
            )
        }
        waitForIdle()
        val c = coordinator!!
        runOnIdle { c.open(setOf<Any>("a"), "A") }
        waitForIdle()
        assertEquals(listOf("a"), starts, "A 的录制已启动并挂起")

        // A 退出中立即点开 B：正在录的 {a} 已过期，取消后只按 {a, b} 录一次
        runOnIdle {
            c.onExitStart(c.sessions.single())
            c.open(setOf<Any>("b"), "B")
        }
        waitForIdle()
        assertEquals(listOf("a", "a,b"), starts)
        assertTrue("a" in cancelled, "过期录制应被取消，而不是等它白录完")

        runOnIdle { gates["a,b"]!!.complete(Unit) }
        waitForIdle()
        assertEquals(listOf("A", "B"), c.sessions.map { it.payload })
        assertTrue(c.sessions[1].started, "新会话在最新快照就位两帧后放行")

        // A 退出播完：先录只排除 B 的快照，冻结后才移除 A
        runOnIdle { c.onExitFinished(c.sessions.first()) }
        waitForIdle()
        assertEquals(listOf("a", "a,b", "b"), starts, "A 播完后按剩余会话重新录制")
        assertEquals(listOf("A", "B"), c.sessions.map { it.payload }, "新快照未就位前不卸载 A")
        runOnIdle { gates["b"]!!.complete(Unit) }
        waitForIdle()
        assertEquals(listOf("B"), c.sessions.map { it.payload })
    }

    @Test
    fun 同排除集合的重复请求不取消正在进行的录制() = runComposeUiTest {
        ensureSkikoBackend()
        val starts = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        var coordinator by mutableStateOf<ParallelMorphCoordinator<String>?>(null)
        setContent {
            val gc = LocalGraphicsContext.current
            val snapshot = remember(gc) { TransitionLayerSnapshot(gc.createGraphicsLayer()) }
            coordinator = rememberParallelMorphCoordinator(
                captureBackdrop = { exclude ->
                    starts += exclude.map { it.toString() }.sorted().joinToString(",")
                    gate.await()
                    snapshot
                },
            )
        }
        waitForIdle()
        val c = coordinator!!
        runOnIdle { c.open(setOf<Any>("a"), "A") }
        waitForIdle()
        // 同一排除集合再次请求：不应取消并重启当前录制
        runOnIdle { c.open(setOf<Any>("a"), "B") }
        waitForIdle()
        assertEquals(listOf("a"), starts)
        runOnIdle { gate.complete(Unit) }
        waitForIdle()
        assertEquals(listOf("a"), starts)
        assertFalse(c.sessions.any { it.payload == "A" && it.started }, "被后一次待放行会话覆盖的旧会话不再放行")
        assertTrue(c.sessions.first { it.payload == "B" }.started)
    }

    @Test
    fun 等待放行期间旧会话退出完成_待放行会话不丢失() = runComposeUiTest {
        ensureSkikoBackend()
        val starts = mutableListOf<String>()
        var coordinator by mutableStateOf<ParallelMorphCoordinator<String>?>(null)
        setContent {
            val gc = LocalGraphicsContext.current
            val snapshot = remember(gc) { TransitionLayerSnapshot(gc.createGraphicsLayer()) }
            coordinator = rememberParallelMorphCoordinator(
                captureBackdrop = { exclude ->
                    starts += exclude.map { it.toString() }.sorted().joinToString(",")
                    snapshot
                },
            )
        }
        waitForIdle()
        val c = coordinator!!
        runOnIdle { c.open(setOf<Any>("a"), "A") }
        waitForIdle()
        val a = c.sessions.single()
        assertTrue(a.started, "A 已正常展开")

        // A 退出中打开 B，B 正在等两帧放行时 A 就退出播完：工作协程取消重启后 B 仍须被放行
        runOnIdle {
            c.onExitStart(a)
            c.open(setOf<Any>("b"), "B")
            c.onExitFinished(a)
        }
        waitForIdle()
        assertEquals(listOf("B"), c.sessions.map { it.payload })
        assertTrue(c.sessions.single().started, "等待期间重启不能丢掉待放行会话")
        assertEquals(listOf("a", "a,b", "b"), starts, "按剩余会话重新录制背景快照")
    }

    @Test
    fun 连续多轮打断_每轮新会话都能放行且旧会话正常移除() = runComposeUiTest {
        ensureSkikoBackend()
        val removed = mutableListOf<String>()
        var coordinator by mutableStateOf<ParallelMorphCoordinator<String>?>(null)
        setContent {
            val gc = LocalGraphicsContext.current
            val snapshot = remember(gc) { TransitionLayerSnapshot(gc.createGraphicsLayer()) }
            coordinator = rememberParallelMorphCoordinator(
                captureBackdrop = { snapshot },
                onSessionRemoved = { session -> removed += session.payload },
            )
        }
        waitForIdle()
        val c = coordinator!!
        val payloads = listOf("A", "B", "C", "D", "A2")
        val sources = listOf("a", "b", "c", "d", "a")
        runOnIdle { c.open(setOf<Any>("a"), "A") }
        waitForIdle()
        assertTrue(c.sessions.single().started)

        for (i in 1 until payloads.size) {
            val prev = c.sessions.single()
            // 上一轮退出中立即点开下一张卡，同时上一轮很快退出播完（会取消等待中的放行并重启）
            runOnIdle {
                c.onExitStart(prev)
                c.open(setOf<Any>(sources[i]), payloads[i])
                c.onExitFinished(prev)
            }
            waitForIdle()
            val live = c.sessions.single()
            assertEquals(payloads[i], live.payload)
            assertTrue(live.started, "第 ${i + 1} 轮（${payloads[i]}）在等待期重启后仍被放行")
            assertEquals(payloads.take(i), removed, "旧会话按轮次移除")
        }
        // 收尾：最后一轮退出播完直接卸载，不再重录
        runOnIdle { c.onExitFinished(c.sessions.single()) }
        waitForIdle()
        assertEquals(emptyList(), c.sessions)
        assertFalse(c.hasSessions)
        assertEquals(5, removed.size)
    }

    @Test
    fun 页面内容刷新时按当前排除集合重录背景且不重播动画() = runComposeUiTest {
        ensureSkikoBackend()
        val starts = mutableListOf<String>()
        var coordinator by mutableStateOf<ParallelMorphCoordinator<String>?>(null)
        setContent {
            val gc = LocalGraphicsContext.current
            val snapshot = remember(gc) { TransitionLayerSnapshot(gc.createGraphicsLayer()) }
            coordinator = rememberParallelMorphCoordinator(
                captureBackdrop = { exclude ->
                    starts += exclude.map { it.toString() }.sorted().joinToString(",")
                    snapshot
                },
            )
        }
        waitForIdle()
        val c = coordinator!!
        runOnIdle { c.open(setOf<Any>("a"), "A") }
        waitForIdle()
        assertEquals(listOf("a"), starts)
        val a = c.sessions.single()
        assertTrue(a.started)

        runOnIdle { c.refreshBackdrop() }
        waitForIdle()
        assertEquals(listOf("a", "a"), starts, "内容刷新按同一排除集合重录背景")
        assertEquals(listOf(a), c.sessions, "刷新不影响会话生命周期")
        assertTrue(a.started, "刷新不重播展开动画")
    }
}
