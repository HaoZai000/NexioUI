package com.haooz.nexioui.scrolledge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 锁住「不足一屏的页面，下方空白区也能拖出回弹」这条行为。
 *
 * 空白区能不能拖，取决于**滚动容器有没有盖住那片区域**；容器能不能盖住，取决于
 * `scrollEdge` 前面的 `fillMaxSize()` 还在不在。所以这里同时断言两件事：
 * 1. 加了 `scrollEdge` 之后容器高度必须仍等于可视区（= 前面的修饰符没被吞掉）；
 * 2. 空白区的下拉 / 上滑必须真的走到嵌套滚动上（= 手势能到回弹引擎）。
 *
 * 这两条曾经一起挂过：`scrollEdgeInternal` 早期写成普通函数直接 `return ScrollEdgeElement(...)`，
 * 接收者被静默丢弃，`fillMaxSize()` 消失，容器退回内容高度 —— 表现就是「内容少的页面在下方空白处
 * 滑动没反应」，回弹时内容还会从内容底边被切掉一截。
 */
@OptIn(ExperimentalTestApi::class)
class ScrollEdgeHitAreaTest {

    private class Recorder : NestedScrollConnection {
        var pre = 0f
        var post = 0f

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            pre += available.y
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            post += available.y
            return Offset.Zero
        }
    }

    @Test
    fun scrollEdge不能吞掉前面的修饰符_Column版() = runComposeUiTest {
        val recorder = Recorder()
        setContent {
            val scrollState = rememberScrollState()
            Box(Modifier.fillMaxSize().nestedScroll(recorder).testTag("page")) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEdge(scrollState)
                        .testTag("content")
                        .verticalScroll(scrollState),
                ) {
                    Box(Modifier.height(120.dp).fillMaxWidth().background(Color.Red))
                }
            }
        }
        waitForIdle()

        val page = onNodeWithTag("page").fetchSemanticsNode().size.height
        val content = onNodeWithTag("content").fetchSemanticsNode().size.height
        assertEquals(page, content, "fillMaxSize() 必须还在：容器高度应等于可视区，实际 $content / $page")

        assertBlankAreaDrags(recorder)
    }

    @Test
    fun scrollEdge不能吞掉前面的修饰符_LazyColumn版() = runComposeUiTest {
        val recorder = Recorder()
        setContent {
            val listState = rememberLazyListState()
            Box(Modifier.fillMaxSize().nestedScroll(recorder).testTag("page")) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEdge(listState)
                        .testTag("content"),
                    contentPadding = PaddingValues(bottom = 60.dp),
                ) {
                    item { Box(Modifier.height(120.dp).fillMaxWidth().background(Color.Red)) }
                }
            }
        }
        waitForIdle()

        val page = onNodeWithTag("page").fetchSemanticsNode().size.height
        val content = onNodeWithTag("content").fetchSemanticsNode().size.height
        assertEquals(page, content, "fillMaxSize() 必须还在：容器高度应等于可视区，实际 $content / $page")

        assertBlankAreaDrags(recorder)
    }

    @Test
    fun scrollEdge后面的修饰符也还在() = runComposeUiTest {
        setContent {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEdge(scrollState)
                    .padding(horizontal = 20.dp)
                    .verticalScroll(scrollState)
                    .testTag("content"),
            ) {
                Box(Modifier.height(120.dp).fillMaxWidth().background(Color.Red))
            }
        }
        waitForIdle()

        val page = onNodeWithTag("content").fetchSemanticsNode().size.height
        assertTrue(page > 400, "链上其余修饰符不能被影响，实际高度 $page")
    }

    /** 在页面底部（内容之外的空白区）上下拖，位移必须真的进到嵌套滚动链上。 */
    private fun ComposeUiTest.assertBlankAreaDrags(recorder: Recorder) {
        onNodeWithTag("page").performTouchInput {
            swipeDown(startY = bottom - 320f, endY = bottom - 20f)
        }
        waitForIdle()
        assertTrue(recorder.post > 0f, "空白区下拉必须产生嵌套滚动位移，实际 ${recorder.post}")

        recorder.pre = 0f
        recorder.post = 0f
        onNodeWithTag("page").performTouchInput {
            swipeUp(startY = bottom - 20f, endY = bottom - 320f)
        }
        waitForIdle()
        assertTrue(recorder.post < 0f, "空白区上滑必须产生嵌套滚动位移，实际 ${recorder.post}")
    }
}
