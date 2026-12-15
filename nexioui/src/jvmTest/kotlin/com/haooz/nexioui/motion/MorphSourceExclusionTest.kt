package com.haooz.nexioui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.ensureSkikoBackend
import kotlin.test.Test
import kotlin.test.assertEquals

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

}

@Composable
private fun RowItem(
    id: String,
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
