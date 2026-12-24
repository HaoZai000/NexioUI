package com.haooz.nexioui.motion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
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
            currentShrink.value() < 0.999f || currentBlurRadius.value() > 0.01f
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

    Box(modifier.fillMaxSize().clipToBounds()) {
        // 实时内容：形变中只录进 liveLayer、不直接画；空闲时直接画
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (recording.value) {
                        liveLayer.record { this@drawWithContent.drawContent() }
                    } else {
                        drawContent()
                    }
                },
        ) {
            content()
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
                    renderEffect = if (radius > 0.01f && effectSupported) {
                        BlurEffect(null, radius, radius, TileMode.Clamp)
                    } else {
                        null
                    }
                },
        ) {
            val factor = shrink().coerceIn(0f, 1f)
            val radius = blurRadiusPx()
            if (factor >= 0.999f && radius <= 0.01f) return@Canvas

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

        // 压暗：始终全屏、独立于缩放/模糊层，只在绘制期读进度
        Canvas(modifier = Modifier.fillMaxSize()) {
            val alpha = dimAlpha()
            if (alpha > 0.001f) drawRect(dimColor.copy(alpha = alpha.coerceIn(0f, 1f)))
        }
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
        content = content,
    )
}