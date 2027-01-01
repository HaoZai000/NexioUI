package com.haooz.nexioui.motion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.platform.isRenderEffectSupported
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 实时版「镜像背景」：把 [content] 实时录进 GraphicsLayer，按 [shrink] 居中缩小，
 * 四周露出部分用同一份实时内容的镜像补齐（3×3 平铺、四角双向翻转）。
 */
@Composable
fun LiveMirroredMorphBackdrop(
    shrink: () -> Float,
    blurRadiusPx: () -> Float,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color.Black,
    /** 全屏压暗透明度（0..1）：绘制期读取，不缩放、不参与模糊。 */
    dimAlpha: () -> Float = { 0f },
    dimColor: Color = Color.Black,
    /** 本次形变的源卡片 id：只隐藏这些源卡，多个动画并行时取并集。 */
    sourceIds: Set<Any> = emptySet(),
    /** 源卡隐藏条件，默认按背景缩放/模糊是否激活判断。 */
    hideSources: () -> Boolean = { shrink() < 1f || blurRadiusPx() > 0f },
    /** 是否被上层不透明全屏页完全遮住：遮住时停掉录制、镜像与模糊，避免空转。 */
    covered: () -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    val effectSupported = remember { isRenderEffectSupported() }
    // 与镜像背景同口径：模糊在离屏缓冲上按半分辨率做，GPU 成本约降到 1/4
    val resolution = if (effectSupported) 0.5f else 1f
    val liveLayer = rememberGraphicsLayer()
    // 只在进入/离开形变时切换录制状态；动画期间内容不随进度逐帧重录。
    val currentShrink = rememberUpdatedState(shrink)
    val currentBlurRadius = rememberUpdatedState(blurRadiusPx)
    val recording = remember {
        derivedStateOf {
            currentShrink.value() < 1f || currentBlurRadius.value() > 0.01f
        }
    }
    // 形变期间只隐藏参与本次形变的源卡片；布尔值不变时不逐帧触发收集。
    val exclusions = LocalMorphSourceExclusions.current
    val currentHideSources = rememberUpdatedState(hideSources)
    val hideActive = remember { derivedStateOf { currentHideSources.value() } }
    val hideOwner = remember { Any() }
    val currentSourceIds by rememberUpdatedState(sourceIds)
    LaunchedEffect(exclusions, hideOwner) {
        snapshotFlow { hideActive.value to currentSourceIds }
            .distinctUntilChanged()
            .collect { [active, ids] ->
                if (active) exclusions.setHiddenSources(hideOwner, ids)
                else exclusions.clearHiddenSources(hideOwner)
            }
    }
    DisposableEffect(exclusions, hideOwner) {
        onDispose { exclusions.clearHiddenSources(hideOwner) }
    }
    var mirrorReady by remember { mutableStateOf(false) }
    val currentCovered = rememberUpdatedState(covered)
    // 录制起止只在协程里观察，不在组合期订阅 recording，避免背景缩放归位那一帧触发重组。
    LaunchedEffect(Unit) {
        snapshotFlow { recording.value }.collectLatest { active ->
            if (active) {
                do {
                    withFrameNanos { }
                } while (recording.value && currentCovered.value())
                if (recording.value) mirrorReady = true
            } else {
                mirrorReady = false
            }
        }
    }

    Box(modifier.fillMaxSize().clipToBounds()) {
        // 实时内容：形变中只录进 liveLayer、不直接画；空闲时直接画
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (recording.value) {
                        if (!covered()) {
                            liveLayer.record { this@drawWithContent.drawContent() }
                            if (!mirrorReady) drawLayer(liveLayer)
                        }
                    } else {
                        drawContent()
                    }
                },
        ) {
            BackdropRecordingLayer(recording = { recording.value }) {
                content()
            }
        }

        // 整屏模糊 + 3×3 镜像平铺：只读进度，不触发组合/布局
        Canvas(
            modifier = Modifier
                .fillMaxSize(resolution)
                .graphicsLayer {
                    scaleX = 1f / resolution
                    scaleY = 1f / resolution
                    transformOrigin = TransformOrigin(0f, 0f)
                    // 半径按缓冲尺寸折算，放大后视觉半径与整屏一致
                    val radius = blurRadiusPx() * resolution
                    renderEffect = if (!covered() && radius > 0.01f && effectSupported) {
                        BlurEffect(null, radius, radius, TileMode.Clamp)
                    } else {
                        null
                    }
                },
        ) {
            if (covered() || !mirrorReady) return@Canvas
            val factor = shrink().coerceIn(0f, 1f)
            // 缩小后镜像只依赖比例，模糊半径的变化留给外层 graphicsLayer。
            if (factor >= 1f && blurRadiusPx() <= 0.01f) return@Canvas

            drawRect(backgroundColor)
            val source = liveLayer.size
            if (source.width <= 0 || source.height <= 0) return@Canvas

            val width = size.width * factor
            val height = size.height * factor
            val left = (size.width - width) * 0.5f
            val top = (size.height - height) * 0.5f
            val right = left + width
            val bottom = top + height
            val baseX = size.width / source.width
            val baseY = size.height / source.height

            for (xi in -1..1) {
                val clipLeft = when (xi) {
                    -1 -> 0f
                    0 -> left
                    else -> right
                }
                val clipRight = when (xi) {
                    -1 -> left
                    0 -> right
                    else -> size.width
                }
                if (clipRight <= clipLeft) continue

                for (yi in -1..1) {
                    val clipTop = when (yi) {
                        -1 -> 0f
                        0 -> top
                        else -> bottom
                    }
                    val clipBottom = when (yi) {
                        -1 -> top
                        0 -> bottom
                        else -> size.height
                    }
                    if (clipBottom <= clipTop) continue

                    val scaleX = (if (xi == 0) 1f else -1f) * factor * baseX
                    val scaleY = (if (yi == 0) 1f else -1f) * factor * baseY
                    val destX = if (xi > 0) right + width else left
                    val destY = if (yi > 0) bottom + height else top

                    clipRect(clipLeft, clipTop, clipRight, clipBottom) {
                        translate(destX, destY) {
                            scale(scaleX, scaleY, pivot = Offset.Zero) {
                                drawLayer(liveLayer)
                            }
                        }
                    }
                }
            }
        }

        // 压暗：始终全屏、独立于缩放/模糊层，只在绘制期读进度。
        // 必须独占一层：进度逐帧变化若落在根图层上，会把上面被录制的实时页面整棵重录一遍。
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (covered()) 0f else dimAlpha().coerceIn(0f, 1f) },
        ) {
            if (!covered()) drawRect(dimColor)
        }
    }
}

/** 形变期间给实时内容套一层离屏合成层 */
@Composable
private fun BackdropRecordingLayer(
    recording: () -> Boolean,
    content: @Composable () -> Unit,
) {
    val active = recording()
    val cachedLayer = if (active) {
        Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    } else {
        Modifier
    }
    Box(modifier = Modifier.fillMaxSize().then(cachedLayer)) {
        content()
    }
}

/**
 * 直接按 [morph] 的聚合背景状态驱动镜像背景。
 *
 * 源卡隐藏由 [rememberMorphTransition] / [rememberDrivenMorphTransition] 管理；
 * 默认背景与颜色跟随深浅主题。
 */
@Composable
fun LiveMirroredMorphBackdrop(
    morph: MorphTransition,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color.Unspecified,
    blurRadiusDp: Float = 12f,
    dimLightMax: Float = MORPH_BACKGROUND_DIM_LIGHT,
    dimColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadiusDp.dp.toPx() }
    val isDark = NexioTheme.isDark
    val resolvedBackground = if (backgroundColor == Color.Unspecified) {
        NexioTheme.colorScheme.surface
    } else {
        backgroundColor
    }
    val resolvedDimColor = if (dimColor == Color.Unspecified) {
        if (isDark) Color(0xFF2C2C2C) else Color.Black
    } else {
        dimColor
    }
    LiveMirroredMorphBackdrop(
        shrink = { morph.backgroundScale.value },
        blurRadiusPx = { morph.backgroundBlur.value * blurPx },
        modifier = modifier,
        backgroundColor = resolvedBackground,
        dimAlpha = { morph.state.value.bgAlpha.morphDimAlpha(isDark, dimLightMax) },
        dimColor = resolvedDimColor,
        covered = { morph.isOpaqueCovered() },
        content = content,
    )
}