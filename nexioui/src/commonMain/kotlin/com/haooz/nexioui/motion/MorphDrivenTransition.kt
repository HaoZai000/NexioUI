package com.haooz.nexioui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import com.haooz.softglass.platform.isRenderEffectSupported

/**
 * 外部驱动进度版的 morph：保留自带展开/收起时钟的页面（如课程卡多卡错峰浮层）接入
 * 库内自动并行、源卡隐藏、连续打断与实时背景的能力。
 *
 * 页面自己的卡片曲线完全由调用方的 [progress] / [closing] 驱动，库只负责：
 * - 按 [sourceIds] 在形变生命周期内隐藏源卡，并登记退出中点击源卡自动 [MorphTransition.reopen]；
 * - 把 [backgroundScaleProgress] / [backgroundBlurProgress] / [backgroundDimProgress]
 *   转成实时背景状态，并在同一 [LocalMorphSourceExclusions] 组内自动聚合；
 * - 通过 [Modifier.morphAboveBackdrop] 给被更晚形变压在下面的页面叠模糊与压暗。
 */
@Composable
fun rememberDrivenMorphTransition(
    cardLeft: Float,
    cardTop: Float,
    cardWidth: Float,
    cardHeight: Float,
    screenWidth: Float,
    screenHeight: Float,
    screenCornerRadius: ScreenCornerRadiiPx,
    startCornerRadiusDp: Float,
    /** 当前形变进度 0..1（由调用方自己的时钟驱动，可为负越界由库 clamp）。 */
    progress: () -> Float,
    /** 是否处于退出动画中；退出中点击源卡会被库拦截并调用 [onReopen]。 */
    closing: () -> Boolean,
    canReopen: () -> Boolean = closing,
    onCloseRequest: () -> Unit = {},
    onReopen: () -> Unit = {},
    backgroundScaleProgress: () -> Float = progress,
    backgroundBlurProgress: () -> Float = progress,
    backgroundDimProgress: () -> Float = progress,
    sourceScale: () -> Float = { 1f },
    sourceIds: Set<Any> = emptySet(),
    sourceBounds: (() -> Rect?)? = null,
): MorphTransition {
    val currentSourceBounds by rememberUpdatedState(sourceBounds)
    val density = LocalDensity.current
    val startCornerRadiusPx = startCornerRadiusDp * density.density
    val currentProgress by rememberUpdatedState(progress)
    val currentClosing by rememberUpdatedState(closing)
    val currentCanReopen by rememberUpdatedState(canReopen)
    val currentOnCloseRequest by rememberUpdatedState(onCloseRequest)
    val currentOnReopen by rememberUpdatedState(onReopen)
    val currentScaleProg by rememberUpdatedState(backgroundScaleProgress)
    val currentBlurProg by rememberUpdatedState(backgroundBlurProgress)
    val currentDimProg by rememberUpdatedState(backgroundDimProgress)
    val currentSourceScale by rememberUpdatedState(sourceScale)

    val rawAnimState = remember {
        derivedStateOf {
            val p = currentProgress().coerceIn(0f, 1f)
            MorphAnimState(
                bgAlpha = (p * MORPH_BACKGROUND_DIM).coerceIn(0f, MORPH_BACKGROUND_DIM),
                snapshotAlpha = (1f - p * 3f).coerceIn(0f, 1f),
                contentAlpha = ((p - 0.1f) / 0.5f).coerceIn(0f, 1f),
                translationX = 0f,
                translationY = 0f,
                scale = 1f,
                clipBottom = screenHeight,
                progress = p,
                gesture = 0f,
                anchorX = 0.5f,
            )
        }
    }
    val rawBackgroundScaleState = remember {
        derivedStateOf {
            val p = currentScaleProg().coerceIn(0f, 1f)
            1f + (MORPH_BACKGROUND_SHRINK - 1f) * p
        }
    }
    val rawBackgroundBlurState = remember {
        derivedStateOf { currentBlurProg().coerceIn(0f, 1f) }
    }
    val rawBackgroundDimState = remember {
        derivedStateOf {
            (currentDimProg().coerceIn(0f, 1f) * MORPH_BACKGROUND_DIM)
                .coerceIn(0f, MORPH_BACKGROUND_DIM)
        }
    }

    val exclusions = LocalMorphSourceExclusions.current
    val hideOwner = remember { Any() }
    val participant = remember {
        MorphParticipant(
            initialOrder = exclusions.nextParticipantOrder(),
            isActive = {
                currentClosing() || currentProgress() < 0.999f
            },
            rawScale = { rawBackgroundScaleState.value },
            rawBlur = { rawBackgroundBlurState.value },
            rawDim = { rawBackgroundDimState.value },
            contributesWhenInactive = true,
        )
    }
    val parallelSourceScaleState = remember {
        derivedStateOf {
            minOf(
                currentSourceScale().coerceIn(0.01f, 1f),
                exclusions.otherScale(participant),
            )
        }
    }
    val backgroundScaleState = remember {
        derivedStateOf {
            val raw = rawBackgroundScaleState.value
            if (participant.isActive()) exclusions.aggregateScale(participant, raw) else raw
        }
    }
    val backgroundBlurState = remember {
        derivedStateOf {
            val raw = rawBackgroundBlurState.value
            if (participant.isActive()) exclusions.aggregateBlur(participant, raw) else raw
        }
    }
    val animState = remember {
        derivedStateOf {
            val raw = rawAnimState.value
            if (participant.isActive()) {
                raw.copy(bgAlpha = exclusions.aggregateDim(participant, rawBackgroundDimState.value))
            } else {
                raw
            }
        }
    }
    val clipShape = remember(screenCornerRadius, startCornerRadiusPx) {
        MorphClipShape(screenCornerRadius, startCornerRadiusPx, animState)
    }
    val transition = MorphTransition(
        state = animState,
        clipShape = clipShape,
        animating = remember { derivedStateOf { currentClosing() } },
        backgroundScale = backgroundScaleState,
        backgroundBlur = backgroundBlurState,
        rawBackgroundScale = rawBackgroundScaleState,
        rawBackgroundBlur = rawBackgroundBlurState,
        layerOrder = participant.orderState,
        sourceScale = parallelSourceScaleState,
        boundsProvider = {
            val live = currentSourceBounds?.invoke()
            if (live != null && live.width > 0f && live.height > 0f) {
                live
            } else {
                Rect(cardLeft, cardTop, cardLeft + cardWidth, cardTop + cardHeight)
            }
        },
        onClose = { onBeforeFinish ->
            currentOnCloseRequest()
            onBeforeFinish?.invoke()
        },
        onReopen = {
            exclusions.promoteParticipant(participant)
            currentOnReopen()
        },
        canReopenProvider = { currentCanReopen() && currentClosing() },
        aboveBackdropBlurProvider = { exclusions.aboveBlur(participant) },
        aboveBackdropDimProvider = { exclusions.aboveDim(participant) },
    )

    DisposableEffect(exclusions, hideOwner, sourceIds) {
        exclusions.setHiddenSources(hideOwner, sourceIds)
        onDispose {
            exclusions.clearHiddenSources(hideOwner)
            exclusions.unregisterMorph(hideOwner)
            exclusions.unregisterParticipant(participant)
        }
    }
    SideEffect {
        exclusions.registerMorph(hideOwner, sourceIds, transition)
        exclusions.registerParticipant(participant)
    }
    return transition
}

/**
 * 只叠“上面并行形变”的整屏模糊与压暗，不缩放不裁剪自己的页面。
 * 用于自己负责卡片几何的多卡形变浮层（如课程展开浮层）。
 * 压暗只作用在本层已有像素上（Offscreen + SrcATop），透明区域保持透明，
 * 避免透明卡片浮层在并行时把整屏背景一起压暗。
 */
@Composable
fun Modifier.morphAboveBackdrop(
    morph: MorphTransition,
    dimColor: Color = Color.Unspecified,
    dimLightMax: Float = MORPH_BACKGROUND_DIM_LIGHT,
    overlayBlurDp: Float = 12f,
): Modifier {
    val isDark = NexioTheme.isDark
    val resolvedDimColor = if (dimColor == Color.Unspecified) {
        if (isDark) Color(0xFF2C2C2C) else Color.Black
    } else {
        dimColor
    }
    val density = LocalDensity.current
    val blurPx = with(density) { overlayBlurDp.dp.toPx() }
    val effectSupported = remember { isRenderEffectSupported() }
    return this
        .zIndex(morph.layerOrder.value.toFloat())
        .graphicsLayer {
            val radius = morph.aboveBackdropBlur() * blurPx
            val hasEffect = radius > 0.01f || morph.aboveBackdropDim() > 0.001f
            compositingStrategy = if (hasEffect) {
                CompositingStrategy.Offscreen
            } else {
                CompositingStrategy.Auto
            }
            renderEffect = if (radius > 0.01f && effectSupported) {
                BlurEffect(null, radius, radius, TileMode.Clamp)
            } else {
                null
            }
        }
        .drawWithContent {
            drawContent()
            val raw = morph.aboveBackdropDim()
            val alpha = if (isDark) raw else raw * (dimLightMax / MORPH_BACKGROUND_DIM)
            if (alpha > 0.001f) {
                drawRect(
                    color = resolvedDimColor.copy(alpha = alpha.coerceIn(0f, 1f)),
                    blendMode = BlendMode.SrcAtop,
                )
            }
        }
}
