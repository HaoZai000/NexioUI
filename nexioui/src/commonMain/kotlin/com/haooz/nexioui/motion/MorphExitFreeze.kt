package com.haooz.nexioui.motion

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

/** 移出命中测试的图层位移（px）。 */
private const val MORPH_FROZEN_OFFSET_PX = -1_000_000f

/**
 * 在 [active] 期间将内容移出命中测试，同时保留原位绘制。
 *
 * 内容子树保持组合与状态，触摸穿透到下层；[live] 为 true 时每帧录制，否则冻结首帧。
 */
@Composable
fun ExitPassthrough(
    active: () -> Boolean,
    modifier: Modifier = Modifier,
    live: Boolean = false,
    content: @Composable () -> Unit,
) {
    val exitLayer = rememberGraphicsLayer()
    val covered = remember { mutableStateOf(false) }
    val recorded = remember { booleanArrayOf(false) }
    val activeNow = active()
    val currentActive by rememberUpdatedState(activeNow)

    // 退出与续开切换时同帧复位，避免续开后仍停在位移层。
    SideEffect {
        if (!activeNow) {
            covered.value = false
            recorded[0] = false
        } else if (live) {
            covered.value = true
        }
    }
    LaunchedEffect(activeNow, live) {
        if (!activeNow || live) return@LaunchedEffect
        while (!recorded[0] && currentActive) withFrameNanos { }
        if (!currentActive) return@LaunchedEffect
        withFrameNanos { }
        if (currentActive) covered.value = true
    }

    Box(modifier = modifier) {
        // 位移层必须位于录制子树外层，否则录制内容会随图层一起移走。
        Box(
            modifier = Modifier.graphicsLayer {
                if (covered.value) translationX = MORPH_FROZEN_OFFSET_PX
            },
        ) {
            Box(
                modifier = Modifier.drawWithContent {
                    if (covered.value) {
                        if (live) {
                            exitLayer.record { this@drawWithContent.drawContent() }
                            recorded[0] = true
                        }
                        return@drawWithContent
                    }
                    if (!live && currentActive) {
                        exitLayer.record { this@drawWithContent.drawContent() }
                        recorded[0] = true
                    }
                    drawContent()
                },
            ) {
                content()
            }
        }
        // 绘制在内容之后；live 模式同帧录制并上屏。
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    if (covered.value) drawLayer(exitLayer)
                },
        )
    }
}

/**
 * 退出动画期间把页面冻结为静态图层并移出命中测试。
 *
 * 仅在 [MorphTransition.animating] 变化时切换，不逐帧读取进度。
 */
@Composable
fun MorphExitFreeze(
    morph: MorphTransition,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    ExitPassthrough(
        active = { morph.animating.value },
        modifier = modifier,
        content = content,
    )
}
