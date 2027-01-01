package com.haooz.nexioui.motion

import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.haooz.nexioui.ensureSkikoBackend
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 全屏预测性返回松手提交的首帧连续性：跟手帧与提交帧在同一组笔画量下，
 * 页面外框位置和圆角轮廓不应出现肉眼可见的跳变（尤其是跟手进度不满 1 就提交时）。
 */
class MorphReleaseContinuityTest {

    private data class Visual(
        val left: Float,
        val top: Float,
        val outlineLength: Float,
        val radiusFactor: Float,
    )

    private fun visual(frame: MorphFrame, width: Float, height: Float, radii: ScreenCornerRadiiPx): Visual {
        val state = solveMorphFrame(frame)
        val holder = object : State<MorphAnimState> {
            override val value: MorphAnimState = state
        }
        val shape = MorphClipShape(radii, 32f, holder)
        val outline = shape.createOutline(Size(width, height), LayoutDirection.Ltr, Density(2.75f, 1f))
        val length = when (outline) {
            is Outline.Generic -> PathMeasure().apply { setPath(outline.path, false) }.length
            is Outline.Rounded -> 2f * (size(outline, width, height))
            is Outline.Rectangle -> 2f * (outline.rect.width + outline.rect.height)
        }
        return Visual(
            left = state.translationX + state.anchorX * width * (1f - state.scale),
            top = state.translationY + 0.5f * height * (1f - state.scale),
            outlineLength = length * state.scale,
            radiusFactor = visualRadiusFactor(state),
        )
    }

    private fun size(outline: Outline.Rounded, width: Float, height: Float): Float = width + height

    /** 圆角形状实际画到屏幕上的半径系数（形状内半径 × 图层缩放）。 */
    private fun visualRadiusFactor(state: MorphAnimState): Float {
        val gestureCompensate = (1f - state.gesture) / state.scale + state.gesture
        val frozenCompensate = 1f / state.shapeScale
        val compensate = frozenCompensate * state.midOpenFade + gestureCompensate * (1f - state.midOpenFade)
        return compensate * state.scale
    }

    @Test
    fun releaseCommitKeepsFramePositionAndRadius() {
        ensureSkikoBackend()
        val radii = ScreenCornerRadiiPx(48f, 48f, 40f, 40f)
        val geometries = arrayOf(
            floatArrayOf(60f, 300f, 480f, 200f, 1080f, 2400f),
            floatArrayOf(0f, 600f, 1080f, 1200f, 1080f, 2400f),
        )
        val gestures = floatArrayOf(0.2f, 0.5f, 0.8f)
        val followYs = floatArrayOf(-180f, 0f, 160f)
        val edges = intArrayOf(0, 1)

        for (g in geometries) {
            val cardLeft = g[0]
            val cardTop = g[1]
            val cardW = g[2]
            val cardH = g[3]
            val screenW = g[4]
            val screenH = g[5]
            val ratio = cardW / screenW
            for (gesture in gestures) {
                // 全屏起手跟手时的 scaleProgress：与 onGestureProgress 的映射一致
                val targetSp = if (ratio >= 0.999f) {
                    0.4f
                } else {
                    (0.4f - ratio) / (1f - ratio)
                }
                val scaleProgress = 1f + (targetSp - 1f) * gesture
                for (rawY in followYs) for (edge in edges) {
                    val pre = MorphFrame(
                        cardLeft = cardLeft, cardTop = cardTop, cardWidth = cardW, cardHeight = cardH,
                        screenWidth = screenW, screenHeight = screenH, embedded = false,
                        progress = 1f, transY = 1f, scaleProgress = scaleProgress,
                        gesture = gesture, gestureScaleBase = 1f, midOpen = false, midOpenProgress = 1f,
                        gestureActive = true, closeFromGesture = false, closing = false,
                        openHold = 0f, exitHold = 0f, edge = edge, followYRaw = rawY,
                    )
                    val post = pre.copy(
                        gestureActive = false,
                        closeFromGesture = true,
                        closing = true,
                        releaseGesture = gesture,
                    )
                    val a = visual(pre, screenW, screenH, radii)
                    val b = visual(post, screenW, screenH, radii)
                    assertTrue(abs(a.left - b.left) < 0.01f, "left ${gesture} $rawY $edge: ${a.left} -> ${b.left}")
                    assertTrue(abs(a.top - b.top) < 0.01f, "top ${gesture} $rawY $edge: ${a.top} -> ${b.top}")
                    assertTrue(
                        abs(a.outlineLength - b.outlineLength) < 0.05f,
                        "outline ${gesture} $rawY $edge: ${a.outlineLength} -> ${b.outlineLength}",
                    )
                    assertTrue(
                        abs(a.radiusFactor - b.radiusFactor) < 1e-4f,
                        "radius ${gesture} $rawY $edge: ${a.radiusFactor} -> ${b.radiusFactor}",
                    )
                }
            }
        }
    }

    @Test
    fun exitOvershootMovesPastTheSourceAndShrinksAroundTheVisibleCenter() {
        val source = MorphFrame(
            cardLeft = 60f, cardTop = 300f, cardWidth = 480f, cardHeight = 200f,
            screenWidth = 1080f, screenHeight = 2400f, embedded = false,
            progress = 0f, transY = 0f, scaleProgress = 0f, gesture = 0f,
            gestureScaleBase = 1f, midOpen = false, midOpenProgress = 1f,
            gestureActive = false, closeFromGesture = false, closing = true,
            openHold = 0f, exitHold = 0f, edge = 2, followYRaw = 0f,
        )
        for (frame in listOf(
            source,
            source.copy(cardLeft = 800f, cardWidth = 160f, cardHeight = 720f),
            source.copy(cardLeft = 0f, cardWidth = 1080f, exitHold = 0.2f),
            source.copy(
                midOpen = true, closeFromGesture = true, midOpenProgress = 0.5f,
                holdLeftX = 200f, holdTopY = 600f, holdTransY = 0.75f,
            ),
        )) {
            val rest = solveMorphFrame(frame)
            for ((p, factor) in listOf(-0.08f to 0.97f, -0.02f to 0.98f, -0.005f to 0.995f, 0f to 1f)) {
                val y = p * 0.3f
                val state = solveMorphFrame(frame.copy(progress = p, scaleProgress = p, transY = y))
                val w = frame.screenWidth * state.scale
                val h = state.clipBottom * state.scale
                assertEquals(frame.cardWidth * factor, w, 0.001f)
                assertEquals(frame.cardHeight * factor, h, 0.001f)
                assertEquals(rest.clipBottom, state.clipBottom, 0.001f)
                val cx = frame.cardLeft + frame.cardWidth / 2f
                val cy = frame.cardTop + frame.cardHeight / 2f
                val dx = if (frame.midOpen) (frame.holdLeftX - frame.cardLeft) * p / frame.midOpenProgress
                    else (frame.screenWidth / 2f - cx) * p
                val dy = if (frame.midOpen) (frame.holdTopY - frame.cardTop) * y / frame.holdTransY
                    else (frame.screenHeight / 2f - cy) * y
                val left = state.translationX + state.anchorX * frame.screenWidth * (1f - state.scale)
                val top = state.translationY + frame.screenHeight / 2f * (1f - state.scale)
                assertEquals(cx + dx, left + w / 2f, 0.001f)
                assertEquals(cy + dy, top + h / 2f, 0.001f)
            }
        }
    }
}
