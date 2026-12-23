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
 * 由调用方驱动进度的形变，用于自带展开/收起时钟的页面。
 *
 * 库负责源卡隐藏与点击续开、实时源几何解析、背景聚合，以及并行上层模糊/压暗。
 * [sourceBounds] 仅用于将源几何换算到非根坐标系。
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
    /** 当前形变进度，超出范围时由库 clamp 到 0..1。 */
    progress: () -> Float,
    /** 是否正在退出；退出期间点击源卡会触发 [onReopen]。 */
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
    val currentSourceIds by rememberUpdatedState(sourceIds)
    val exclusions = LocalMorphSourceExclusions.current

    fun fallbackSourceRect(): Rect =
        Rect(cardLeft, cardTop, cardLeft + cardWidth, cardTop + cardHeight)

    fun resolveSourceBounds(): Rect? = exclusions.resolveTransitionSourceBounds(
        ids = currentSourceIds,
        override = currentSourceBounds?.invoke(),
        fallback = fallbackSourceRect(),
    )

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
            resolveSourceBounds() ?: fallbackSourceRect()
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
 * 仅叠加来自上层并行形变的模糊与压暗，不缩放或裁剪本层。
 *
 * 使用离屏合成与 `SrcAtop`，只作用于本层已有像素，透明区域不会被压暗。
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
