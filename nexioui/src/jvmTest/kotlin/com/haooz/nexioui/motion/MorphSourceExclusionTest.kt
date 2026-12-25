package com.haooz.nexioui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.ensureSkikoBackend
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 锁住「列表行作为形变源被排除」这条行为。
 *
 * 列表行上面压着多层会缓存绘制指令的 `graphicsLayer`：`LazyColumn` 的
 * `clipScrollableContainer`、懒加载项自带的放置图层，以及 `Card` 的 `continuousSurface`。
 * 排除集合只改普通字段，不主动失效这些图层的话，录制整页快照时它们直接重放旧画面，
 * 源行照样留在快照里。失效必须在绘制期之外调用，才会在下一帧根绘制开头重录。
 */
@OptIn(ExperimentalTestApi::class)
class MorphSourceExclusionTest {

    @Test
    fun 列表行在录制整页快照时被整笔排除() = runComposeUiTest {
        ensureSkikoBackend()
        val rowDraws = IntArray(2)
        var request by mutableIntStateOf(0)
        var snapshotShown by mutableIntStateOf(0)
        val lastRecorded = intArrayOf(-1)
        val exclusionsHolder = arrayOfNulls<MorphSourceExclusions>(1)
        setContent {
            val recomposed = request
            val exclusions = rememberMorphSourceExclusions()
            exclusionsHolder[0] = exclusions
            val pageLayer = rememberGraphicsLayer()

            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        if (lastRecorded[0] != request) {
                            pageLayer.record { this@drawWithContent.drawContent() }
                            lastRecorded[0] = request
                            drawLayer(pageLayer)
                        } else if (snapshotShown == 0) {
                            drawContent()
                        }
                    }
            ) {
                CompositionLocalProvider(LocalMorphSourceExclusions provides exclusions) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        item(key = "routines") {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth()) {
                                    RowItem(
                                        id = "a",
                                        counter = rowDraws,
                                        index = 0,
                                        onClick = {},
                                    )
                                    RowItem(
                                        id = "b",
                                        counter = rowDraws,
                                        index = 1,
                                        onClick = {},
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        assertEquals(1, rowDraws[0], "首帧两行都应画过")
        assertEquals(1, rowDraws[1], "首帧两行都应画过")

        runOnIdle {
            rowDraws[0] = 0
            rowDraws[1] = 0
            exclusionsHolder[0]!!.excludeSources(setOf<Any>("a"))
            snapshotShown = 1
            request++
        }
        waitForIdle()
        assertEquals(0, rowDraws[0], "被排除的源行不应进入快照")
        assertEquals(1, rowDraws[1], "未排除的行照常入画")

        // 录完恢复后，实时页面再画时源行必须回来
        runOnIdle {
            rowDraws[0] = 0
            rowDraws[1] = 0
            exclusionsHolder[0]!!.restoreSources()
            snapshotShown = 0
            request++
        }
        waitForIdle()
        assertEquals(1, rowDraws[0], "快照结束后实时页面应重新画出源行")
        assertEquals(1, rowDraws[1], "快照结束后实时页面应重新画出全部行")
    }
    @Test
    fun 排除集合切换只失效状态变化的源节点() = runComposeUiTest {
        ensureSkikoBackend()
        val ids = listOf("a", "b", "c")
        val rowDraws = IntArray(3)
        var request by mutableIntStateOf(0)
        val lastRecorded = intArrayOf(-1)
        val exclusionsHolder = arrayOfNulls<MorphSourceExclusions>(1)
        setContent {
            val recomposed = request
            val exclusions = rememberMorphSourceExclusions()
            exclusionsHolder[0] = exclusions
            val pageLayer = rememberGraphicsLayer()
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        if (lastRecorded[0] != request) {
                            pageLayer.record { this@drawWithContent.drawContent() }
                            lastRecorded[0] = request
                            drawLayer(pageLayer)
                        } else {
                            drawContent()
                        }
                    }
            ) {
                CompositionLocalProvider(LocalMorphSourceExclusions provides exclusions) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(ids) { id ->
                            Card(Modifier.fillMaxWidth()) {
                                RowItem(
                                    id = id,
                                    counter = rowDraws,
                                    index = ids.indexOf(id),
                                    onClick = {},
                                )
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        assertEquals(1, rowDraws[0])
        assertEquals(1, rowDraws[1])
        assertEquals(1, rowDraws[2])

        runOnIdle {
            rowDraws.fill(0)
            exclusionsHolder[0]!!.excludeSources(setOf<Any>("a", "b"))
            request++
        }
        waitForIdle()
        assertEquals(0, rowDraws[0], "新排除的 a 不应入画")
        assertEquals(0, rowDraws[1], "新排除的 b 不应入画")

        // {a, b} → {b}：只有 a 从排除变回可见，c 的排除状态没变，不应被失效重录
        runOnIdle {
            rowDraws.fill(0)
            exclusionsHolder[0]!!.excludeSources(setOf<Any>("b"))
            request++
        }
        waitForIdle()
        assertEquals(1, rowDraws[0], "不再排除的 a 应恢复绘制")
        assertEquals(0, rowDraws[1], "仍被排除的 b 保持跳过")
        assertEquals(0, rowDraws[2], "排除状态未变的 c 不应被连带失效重录")

        // restore：只恢复仍被排除的 b
        runOnIdle {
            rowDraws.fill(0)
            exclusionsHolder[0]!!.restoreSources()
            request++
        }
        waitForIdle()
        assertEquals(1, rowDraws[1], "恢复后 b 应重新绘制")
        assertEquals(0, rowDraws[2], "从未被排除的 c 不应被连带失效重录")
    }

    @Test
    fun 带作用域的同名源只隐藏匹配作用域() = runComposeUiTest {
        ensureSkikoBackend()
        val draws = IntArray(2)
        var request by mutableIntStateOf(0)
        val exclusionsHolder = arrayOfNulls<MorphSourceExclusions>(1)
        setContent {
            request
            val exclusions = rememberMorphSourceExclusions()
            exclusionsHolder[0] = exclusions
            CompositionLocalProvider(LocalMorphSourceExclusions provides exclusions) {
                Column(Modifier.fillMaxSize()) {
                    RowItem(MorphSourceKey("course", "week-1"), draws, 0, {})
                    RowItem(MorphSourceKey("course", "week-2"), draws, 1, {})
                }
            }
        }
        waitForIdle()
        assertEquals(1, draws[0])
        assertEquals(1, draws[1])

        runOnIdle {
            draws.fill(0)
            exclusionsHolder[0]!!.excludeSources(setOf(MorphSourceKey("course", "week-1")))
            request++
        }
        waitForIdle()
        assertEquals(0, draws[0], "只隐藏 week-1 的源")
        assertEquals(1, draws[1], "另一个作用域的同名源不受影响")

        runOnIdle {
            draws.fill(0)
            exclusionsHolder[0]!!.restoreSources()
            request++
        }
        waitForIdle()
        assertEquals(1, draws[0])
        assertEquals(1, draws[1])
    }

    @Test
    fun 源节点实时矩形跟随布局且滑出后停在最后可见位置() = runComposeUiTest {
        ensureSkikoBackend()
        var x by mutableIntStateOf(10)
        var present by mutableStateOf(true)
        val exclusionsHolder = arrayOfNulls<MorphSourceExclusions>(1)
        setContent {
            val exclusions = rememberMorphSourceExclusions()
            exclusionsHolder[0] = exclusions
            CompositionLocalProvider(LocalMorphSourceExclusions provides exclusions) {
                Box(Modifier.fillMaxSize()) {
                    if (present) {
                        Box(
                            Modifier
                                .offset { IntOffset(x, 0) }
                                .size(48.dp)
                                .morphSourceExclusion("src")
                        )
                    }
                }
            }
        }
        waitForIdle()
        val exclusions = exclusionsHolder[0]!!
        val start = exclusions.sourceBounds("src")
        assertNotNull(start)
        assertEquals(10f, start.left, 2f)

        runOnIdle { x = 300 }
        waitForIdle()
        val moved = exclusions.sourceBounds("src")
        assertNotNull(moved)
        assertEquals(300f, moved.left, 2f)
        assertEquals(start.width, moved.width, 1f)

        runOnIdle { x = 100_000 }
        waitForIdle()
        val offscreen = exclusions.sourceBounds("src")
        assertNotNull(offscreen)
        assertEquals(moved, offscreen, "完全滑出根视口后停在最后可见矩形")

        runOnIdle { present = false }
        waitForIdle()
        val detached = exclusions.sourceBounds("src")
        assertNotNull(detached)
        assertEquals(moved, detached, "源节点离开组合后仍保留最后可用矩形")
    }

    @Test
    fun 落定后仍覆盖的浮层继续压暗模糊下层而普通路由页恢复() {
        val exclusions = MorphSourceExclusions()
        val lower = MorphParticipant(
            initialOrder = exclusions.nextParticipantOrder(),
            isActive = { true },
            rawScale = { 0.9f },
            rawBlur = { 1f },
            rawDim = { 0.5f },
        )
        exclusions.registerParticipant(lower)

        val persistentTop = MorphParticipant(
            initialOrder = exclusions.nextParticipantOrder(),
            isActive = { false },
            rawScale = { 0.9f },
            rawBlur = { 1f },
            rawDim = { 0.5f },
            contributesWhenInactive = true,
        )
        exclusions.registerParticipant(persistentTop)
        assertEquals(1f, exclusions.aboveBlur(lower), "常驻浮层落定后仍应模糊下层")
        assertEquals(0.5f, exclusions.aboveDim(lower), "常驻浮层落定后仍应压暗下层")

        exclusions.unregisterParticipant(persistentTop)
        val opaqueRoute = MorphParticipant(
            initialOrder = exclusions.nextParticipantOrder(),
            isActive = { false },
            rawScale = { 0.9f },
            rawBlur = { 1f },
            rawDim = { 0.5f },
        )
        exclusions.registerParticipant(opaqueRoute)
        assertEquals(0f, exclusions.aboveBlur(lower), "不透明路由页落定后不再模糊下层")
        assertEquals(0f, exclusions.aboveDim(lower), "不透明路由页落定后不再压暗下层")
    }

    @Test
    fun 镜像背景动画区间内不随进度重录内容() = runComposeUiTest {
        ensureSkikoBackend()
        val contentDraws = intArrayOf(0)
        var shrink by mutableFloatStateOf(0.9f)
        var dim by mutableFloatStateOf(0.1f)
        setContent {
            LiveMirroredMorphBackdrop(
                shrink = { shrink },
                blurRadiusPx = { 0f },
                dimAlpha = { dim },
                backgroundColor = Color.Black,
            ) {
                Box(
                    Modifier.fillMaxSize().drawWithContent {
                        contentDraws[0]++
                        drawContent()
                    }
                )
            }
        }
        waitForIdle()
        val initial = contentDraws[0]
        assertTrue(initial > 0)

        // 压暗进度也逐帧变化时，压暗层必须独占图层，不能把根图层里的实时内容带着一起重录。
        runOnIdle {
            shrink = 0.8f
            dim = 0.5f
        }
        waitForIdle()
        assertEquals(initial, contentDraws[0], "仍在动画区间时只更新图层变换与压暗，不重录内容")

        runOnIdle {
            shrink = 1f
            dim = 0f
        }
        waitForIdle()
        assertTrue(contentDraws[0] > initial, "回到空闲态后恢复直接绘制")
    }

}

@Composable
private fun RowItem(
    id: Any,
    counter: IntArray,
    index: Int,
    onClick: () -> Unit,
) {
    val graphicsContext = LocalGraphicsContext.current
    val layer = remember { graphicsContext.createGraphicsLayer() }
    val recordDirty = remember { booleanArrayOf(true) }
    SideEffect { recordDirty[0] = true }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        modifier = morphSourceExclusion(id)
            .drawWithContent {
                counter[index]++
                if (recordDirty[0]) {
                    layer.record {
                        drawRect(Color.Gray)
                        this@drawWithContent.drawContent()
                    }
                    recordDirty[0] = false
                    drawLayer(layer)
                } else {
                    drawContent()
                }
            }
            .onGloballyPositioned { coords[0] = it }
            .height(56.dp)
            .fillMaxWidth()
            .clickable { onClick() }
            .background(if (index == 0) Color.Red else Color.Blue)
    )
}
