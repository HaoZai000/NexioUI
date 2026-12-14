package com.haooz.nexioui.blurbottomsheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 弹窗高度变化必须是逐帧过渡，两个方向都要。
 *
 * 曾经的实现只在「变高」时看起来有动画：变矮时 layout 会拿更小的约束把内容重测一遍，
 * 高度直接落到新值。这个测试逐帧采样贴合高度，专抓「一帧到底」。
 */
@OptIn(ExperimentalTestApi::class)
class BlurBottomSheetHeightAnimTest {

    @Test
    fun shrinkIsAnimated() = runComposeUiTest {
        mainClock.autoAdvance = false
        val state = BlurBottomSheetDetentState()
        var contentHeight by mutableStateOf(600.dp)
        val heights = mutableListOf<Int>()

        setContent {
            // 与 BlurBottomSheet 同一套驱动：常驻观察自然高度
            LaunchedEffect(state) {
                state.observeNaturalHeightAndSync()
            }
            Box(Modifier.size(400.dp, 800.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 采样点必须在 detent 外层：它才是弹窗框的真实高度
                        .onSizeChanged { heights.add(it.height) }
                        .blurBottomSheetDetentHeight(state),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(contentHeight)
                            .background(Color.Red),
                    )
                }
            }
        }

        // 打开态：直接落到自然高度，不应有从 0 长出来的过程
        mainClock.advanceTimeBy(300)
        val expanded = heights.lastOrNull() ?: 0
        assertTrue(expanded > 0, "首帧高度不应为 0")

        heights.clear()
        contentHeight = 200.dp
        // 逐帧推进，收集这段收缩过程
        repeat(40) { mainClock.advanceTimeByFrame() }

        val frames = heights.distinct()
        val shrunk = frames.last()
        val intermediates = frames.filter { it in (shrunk + 1) until expanded }
        assertTrue(
            intermediates.isNotEmpty(),
            "变矮应逐帧过渡，实测高度序列=$frames（起点 $expanded，终点 $shrunk）",
        )
    }
}
