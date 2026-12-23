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

/** 退出期把内容层移出命中测试的图层位移（px）；图层变换同时跳过内容绘制。 */
private const val MORPH_FROZEN_OFFSET_PX = -1_000_000f

/**
 * 退出动画期间把内容移出命中测试，但仍在原位绘制。
 *
 * 退出开始时亮起覆盖层：原内容子树保留组合与状态并移到屏幕外，命中测试随图层逆变换离开
 * 屏幕范围，触摸原生落到下层实时页面。[live] 为 false 时只把开始那一刻录成静态层（内容不再变化）；
 * 为 true 时退出期间逐帧重录，适合自带退场动画的浮层。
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

    // 退出/续开切换时同帧复位，避免续开后还停在位移层上，命中坐标整体偏掉。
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
        // 位移层必须在录制子树外层：放进去会被录成冻结层的子层，位移时连画面一起移走。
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
        // 覆盖层画在内容之后，live 模式同帧录制、同帧上屏。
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
 * 退出动画期间把页面内容冻结成一层非交互画面。
 *
 * 动画开始那一刻把内容录进 [rememberGraphicsLayer]，下一帧起只绘制这层静态画面，
 * 原内容子树仍保留组合与状态，但移到屏幕外：命中测试随图层逆变换离开屏幕范围，
 * 触摸会原生落到下层实时页面（滚动、回弹、嵌套滚动、横向切换全部保持原样）。
 * 只在 [MorphTransition.animating] 翻转时工作，不读取逐帧进度。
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
