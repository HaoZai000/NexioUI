package com.haooz.nexioui.motion

import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.haooz.nexioui.ensureSkikoBackend
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 形变逐帧求解的黄金值。
 *
 * 哈希覆盖 `solveMorphFrame` 的全部输出字段与裁切形状的外框圆角，参数网格跨越所有分支。
 * 重构若动了任何一帧的手感，哈希就会变——那时要么退回改动，要么明确知道自己改了动画。
 * 断言失败只给哈希，定位靠小步改：每一步单独跑一遍，哈希在哪个改动上变了就是它。
 */
class MorphFrameGoldenTest {

    @Test
    fun solveMatchesGolden() {
        var hash = SEED
        forEachFrame { _, state, _ -> hash = hash.mix(state.fields()) }
        assertEquals(GOLDEN_SOLVE, hash)
    }

    /** 提交回卡片那一段（`midOpen && closing`）是唯一允许单独调手感的区域，其余帧必须原样。 */
    @Test
    fun solveMatchesGoldenOutsideMidOpenClose() {
        var hash = SEED
        forEachFrame { _, state, frame ->
            if (!(frame.midOpen && frame.closing)) hash = hash.mix(state.fields())
        }
        assertEquals(GOLDEN_OTHER, hash)
    }

    /** 提交回卡片那一段在带上「上缘」时的求解，单独锁一份：主网格走的是 NaN，覆盖不到这条分支。 */
    @Test
    fun closeYMatchesGolden() {
        var hash = SEED
        var frames = 0
        forEachCloseYFrame { state ->
            hash = hash.mix(state.fields())
            frames++
        }
        assertTrue(frames > 0)
        assertEquals(GOLDEN_CLOSE_Y, hash)
    }

    @Test
    fun clipShapeMatchesGolden() {
        // 圆角外框要构造 Outline，前提是图形后端已注册（见 ensureSkikoBackend 注释）。
        ensureSkikoBackend()
        var hash = SEED
        forEachFrame { index, state, _ ->
            if (index % 13 == 0) hash = hash.mix(clipFields(state))
        }
        assertEquals(GOLDEN_CLIP, hash)
    }
}

/**
 * 覆盖率优先的参数网格：每个分支至少被走到一次。
 *
 * 两组几何 × 六维参数 × 四个布尔的全交叉，再跳过状态机不会出现的组合，
 * 帧数过百万，足够卡住任何一处手感漂移。
 *
 * 有意改了手感时：把断言里的实际哈希写回常量，并在提交说明里写清改的是哪一段。
 */
private fun forEachFrame(onFrame: (Int, MorphAnimState, MorphFrame) -> Unit) {
    val geometries = arrayOf(
        floatArrayOf(60f, 300f, 480f, 200f, 1080f, 2400f),
        floatArrayOf(200f, 120f, 300f, 180f, 2048f, 1536f),
    )
    val progresses = floatArrayOf(-0.08f, 0f, 0.12f, 0.45f, 0.78f, 1f)
    val transYs = floatArrayOf(0f, 0.6f, 1f)
    val scaleProgresses = floatArrayOf(0f, 0.35f, 1f)
    val gestures = floatArrayOf(0f, 0.18f, 0.35f, 1f)
    val bases = floatArrayOf(0.45f, 1f)
    val midOpenProgresses = floatArrayOf(0.3f, 0.45f)
    val holds = floatArrayOf(0f, 0.35f)
    val followYS = floatArrayOf(0f, 130f)
    val holdAnchors = floatArrayOf(Float.NaN, 0.62f)
    val holdGaps = floatArrayOf(Float.NaN, 250f)
    // 跟手位置相对自然落位的偏移：NaN 表示这一帧不走「偏移收掉」（跟手期与取消）
    val holdLefts = floatArrayOf(Float.NaN, 700f, 178f, -40f)
    val edges = intArrayOf(0, 1, 2)
    val flags = booleanArrayOf(false, true)

    var index = 0
    for (g in geometries) {
        for (p in progresses) for (ty in transYs) for (sp in scaleProgresses) {
            for (gesture in gestures) for (base in bases) for (mop in midOpenProgresses) {
                for (hold in holds) for (follow in followYS) for (edge in edges) {
                    for (midOpen in flags) for (active in flags) {
                        for (closeFromGesture in flags) for (closing in flags) {
                            for (ha in holdAnchors) for (hg in holdGaps) for (hl in holdLefts) {
                                // 续开只会往前长：p 回到 midOpenProgress 之前的状态机不存在
                                if (midOpen && !closing && p < mop) continue
                                val frame = MorphFrame(
                                    cardLeft = g[0],
                                    cardTop = g[1],
                                    cardWidth = g[2],
                                    cardHeight = g[3],
                                    screenWidth = g[4],
                                    screenHeight = g[5],
                                    embedded = false,
                                    progress = p,
                                    transY = ty,
                                    scaleProgress = sp,
                                    gesture = gesture,
                                    gestureScaleBase = base,
                                    midOpen = midOpen,
                                    midOpenProgress = mop,
                                    gestureActive = active,
                                    closeFromGesture = closeFromGesture,
                                    closing = closing,
                                    openHold = hold,
                                    exitHold = hold,
                                    edge = edge,
                                    followYRaw = follow,
                                    holdAnchorX = ha,
                                    holdClipGap = hg,
                                    holdLeftX = hl,
                                )
                                onFrame(index, solveMorphFrame(frame), frame)
                                index++
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun forEachCloseYFrame(onFrame: (MorphAnimState) -> Unit) {
    val geometries = arrayOf(
        floatArrayOf(60f, 300f, 480f, 200f, 1080f, 2400f),
        floatArrayOf(200f, 120f, 300f, 180f, 2048f, 1536f),
    )
    val progresses = floatArrayOf(0f, 0.12f, 0.45f, 0.78f)
    val transYs = floatArrayOf(0f, 0.6f)
    val scaleProgresses = floatArrayOf(0f, 0.35f, 1f)
    val gestures = floatArrayOf(0f, 0.35f, 1f)
    val bases = floatArrayOf(0.45f, 1f)
    val midOpenProgresses = floatArrayOf(0.3f, 0.45f)
    val holdTops = floatArrayOf(Float.NaN, 640f, 120f, -40f)
    val holdLefts = floatArrayOf(Float.NaN, 700f)
    val followYS = floatArrayOf(0f, 130f)

    for (g in geometries) {
        for (p in progresses) for (ty in transYs) for (sp in scaleProgresses) {
            for (gesture in gestures) for (base in bases) for (mop in midOpenProgresses) {
                for (ht in holdTops) for (hl in holdLefts) for (follow in followYS) {
                    onFrame(
                        solveMorphFrame(
                            MorphFrame(
                                cardLeft = g[0], cardTop = g[1], cardWidth = g[2], cardHeight = g[3],
                                screenWidth = g[4], screenHeight = g[5], embedded = false,
                                progress = p, transY = ty, scaleProgress = sp, gesture = gesture,
                                gestureScaleBase = base, midOpen = true, midOpenProgress = mop,
                                gestureActive = false, closeFromGesture = true, closing = true,
                                openHold = 0f, exitHold = 0f, edge = 2,
                                followYRaw = follow, holdAnchorX = Float.NaN,
                                holdClipGap = Float.NaN, holdLeftX = hl, holdTopY = ht,
                                holdTransY = ty,
                            )
                        )
                    )
                }
            }
        }
    }
}

private const val SEED = 1125899906842597L

private fun Long.mix(value: Float): Long = this * 31 + value.toRawBits()
private fun Long.mix(values: List<Float>): Long = values.fold(this) { acc, v -> acc.mix(v) }

private fun MorphAnimState.fields(): List<Float> = listOf(
    bgAlpha, snapshotAlpha, contentAlpha, translationX, translationY, scale, clipBottom,
    progress, gesture, anchorX, hold, midOpenFade, shapeScale,
    if (midOpen) 1f else 0f,
)

/** 裁切形状的可见输出：外框 + 八个圆角分量。 */
private fun clipFields(state: MorphAnimState): List<Float> {
    val holder = object : State<MorphAnimState> {
        override val value: MorphAnimState = state
    }
    val shape = MorphClipShape(
        screenCornerRadiusPx = ScreenCornerRadiiPx(48f, 48f, 40f, 40f),
        startCornerRadiusPx = 32f,
        animState = holder,
    )
    val outline = shape.createOutline(
        size = Size(1080f, 2400f),
        layoutDirection = LayoutDirection.Ltr,
        density = Density(2.75f, 1f),
    )
    return when (outline) {
        is Outline.Rectangle -> outline.rect.run { listOf(left, top, right, bottom) }
        is Outline.Rounded -> outline.roundRect.run {
            listOf(
                left, top, right, bottom,
                topLeftCornerRadius.x, topLeftCornerRadius.y,
                topRightCornerRadius.x, topRightCornerRadius.y,
                bottomRightCornerRadius.x, bottomRightCornerRadius.y,
                bottomLeftCornerRadius.x, bottomLeftCornerRadius.y,
            )
        }
        is Outline.Generic -> outline.path.getBounds().run { listOf(left, top, right, bottom) }
    }
}

private const val GOLDEN_SOLVE = -2065978412055032475L
private const val GOLDEN_OTHER = 2891443940913584997L
private const val GOLDEN_CLIP = -4317466628296185556L
private const val GOLDEN_CLOSE_Y = -647828035155359253L
