package com.haooz.nexioui.motion

import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.haooz.nexioui.ensureSkikoBackend
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** 超高源卡在 progress 已到 1f、scale 仍小于 1f 的回弹阶段不能被裁切高度钳回屏幕高度。 */
class MorphTallClipTest {

    private fun outlineBottom(state: MorphAnimState, width: Float, height: Float): Float {
        val holder = object : State<MorphAnimState> {
            override val value: MorphAnimState = state
        }
        val shape = MorphClipShape(ScreenCornerRadiiPx(0f, 0f, 0f, 0f), 0f, holder)
        val outline = shape.createOutline(Size(width, height), LayoutDirection.Ltr, Density(2.75f, 1f))
        return when (outline) {
            is Outline.Rectangle -> outline.rect.bottom
            else -> error("expected rectangle outline, got $outline")
        }
    }

    @Test
    fun tallSourceReboundKeepsLongClipBelowScaleOne() {
        ensureSkikoBackend()
        val screenH = 2400f
        val scale = 0.98f
        val clipBottom = screenH / scale
        val state = MorphAnimState(
            bgAlpha = 0f,
            snapshotAlpha = 1f,
            contentAlpha = 1f,
            translationX = 0f,
            translationY = 0f,
            scale = scale,
            clipBottom = clipBottom,
            progress = 1f,
            gesture = 0f,
            anchorX = 0.5f,
            tallSource = true,
        )
        val bottom = outlineBottom(state, 1080f, screenH)
        assertTrue(
            abs(bottom - clipBottom) < 0.01f,
            "tall source rebound clamp: expected $clipBottom, got $bottom",
        )
    }
}
