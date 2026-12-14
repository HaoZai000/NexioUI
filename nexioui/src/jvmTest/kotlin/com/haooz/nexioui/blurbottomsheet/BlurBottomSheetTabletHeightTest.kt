package com.haooz.nexioui.blurbottomsheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 平板弹窗的内容高度变化必须是逐帧的。
 *
 * 平板是居中悬浮的弹窗，高度变化时上沿随之移动，所以直接采样内容在 root 里的 top
 * 就能看出高度有没有分帧过渡（一帧到位时 top 只出现两个值）。
 */
@OptIn(ExperimentalTestApi::class)
class BlurBottomSheetTabletHeightTest {

    @Test
    fun tabletShrinkIsAnimated() = runComposeUiTest {
        mainClock.autoAdvance = false
        var contentHeight by mutableStateOf(500.dp)
        val tops = mutableListOf<Float>()

        setContent {
            Box(Modifier.fillMaxSize()) {
                BlurBottomSheetTablet(
                    show = true,
                    title = "T",
                    onDismissRequest = {},
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { tops.add(it.boundsInRoot().top) },
                    ) {
                        Spacer(Modifier.fillMaxWidth().height(contentHeight))
                    }
                }
            }
        }

        // 打开动画 + 首次收敛
        mainClock.advanceTimeBy(700)
        tops.clear()

        contentHeight = 200.dp
        repeat(40) { mainClock.advanceTimeByFrame() }

        val frames = tops.distinct()
        assertTrue(
            frames.size > 2,
            "平板变矮应逐帧过渡，实测内容 top 序列=$frames",
        )
    }

    @Test
    fun tabletGrowIsAnimated() = runComposeUiTest {
        mainClock.autoAdvance = false
        var contentHeight by mutableStateOf(200.dp)
        val tops = mutableListOf<Float>()

        setContent {
            Box(Modifier.fillMaxSize()) {
                BlurBottomSheetTablet(
                    show = true,
                    title = "T",
                    onDismissRequest = {},
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { tops.add(it.boundsInRoot().top) },
                    ) {
                        Spacer(Modifier.fillMaxWidth().height(contentHeight))
                    }
                }
            }
        }

        mainClock.advanceTimeBy(700)
        tops.clear()

        contentHeight = 500.dp
        repeat(40) { mainClock.advanceTimeByFrame() }

        val frames = tops.distinct()
        assertTrue(
            frames.size > 2,
            "平板变高应逐帧过渡，实测内容 top 序列=$frames",
        )
    }

    /** 贴近真实：内容是可滚动 Column，卡片数量变化决定自然高度。 */
    @Test
    fun tabletScrollableContentShrinkIsAnimated() = runComposeUiTest {
        mainClock.autoAdvance = false
        var cardCount by mutableStateOf(6)
        val tops = mutableListOf<Float>()

        setContent {
            Box(Modifier.fillMaxSize()) {
                BlurBottomSheetTablet(
                    show = true,
                    title = "T",
                    onDismissRequest = {},
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .onGloballyPositioned { tops.add(it.boundsInRoot().top) },
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        repeat(cardCount) {
                            Spacer(Modifier.fillMaxWidth().height(80.dp))
                        }
                    }
                }
            }
        }

        mainClock.advanceTimeBy(700)
        tops.clear()

        cardCount = 2
        repeat(40) { mainClock.advanceTimeByFrame() }

        val frames = tops.distinct()
        assertTrue(
            frames.size > 2,
            "可滚动内容变矮应逐帧过渡，实测 top 序列=$frames",
        )
    }
}
