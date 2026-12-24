package com.haooz.nexioui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.platform.isRenderEffectSupported

/**
 * 形变页根修饰符：应用缩放与裁剪，并叠加层序更高的并行形变的模糊与压暗。
 *
 * 同一 [LocalMorphSourceExclusions] 组内自动协调层序与背景效果；进度在绘制期读取。
 */
@Composable
fun Modifier.morphPage(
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
    val layerOrder = morph.layerOrder.value
    return this
        .zIndex(layerOrder.toFloat())
        .graphicsLayer {
            val progress = morph.aboveBackdropBlur()
            val radius = progress * blurPx
            alpha = morph.exitFadeAlpha.value
            renderEffect = if (radius > 0.01f && effectSupported) {
                BlurEffect(null, radius, radius, TileMode.Clamp)
            } else {
                null
            }
        }
        .graphicsLayer {
            val s = morph.state.value
            clip = false
            transformOrigin = TransformOrigin(s.anchorX, 0.5f)
            scaleX = s.scale
            scaleY = s.scale
            translationX = s.translationX
            translationY = s.translationY
        }
        .morphClip(morph)
        .drawWithContent {
            drawContent()
            val raw = morph.aboveBackdropDim()
            val alpha = if (isDark) raw else raw * (dimLightMax / MORPH_BACKGROUND_DIM)
            if (alpha > 0.001f) {
                drawRect(resolvedDimColor.copy(alpha = alpha.coerceIn(0f, 1f)))
            }
        }
}

/** 按形变进度整页淡入淡出；完全显示时不多套图层，淡入淡出期间复用 Paint 与边界矩形。 */
fun Modifier.morphContentAlpha(morph: MorphTransition): Modifier = drawWithCache {
    val paint = Paint()
    val bounds = Rect(0f, 0f, size.width, size.height)
    onDrawWithContent {
        val alpha = morph.state.value.contentAlpha
        when {
            alpha <= 0f -> Unit
            alpha >= 1f -> drawContent()
            else -> {
                paint.alpha = alpha
                val canvas = drawContext.canvas
                canvas.saveLayer(bounds, paint)
                drawContent()
                canvas.restore()
            }
        }
    }
}

/**
 * 标准形变页容器：应用 [morphPage]、可选快照底、页面整体淡入淡出与退出命中隔离。
 *
 * [snapshot] 与 [sourceShape] 同时提供时用快照铺底，否则只铺 [backgroundColor]。
 */
@Composable
fun MorphOverlayPage(
    morph: MorphTransition,
    modifier: Modifier = Modifier,
    snapshot: TransitionLayerSnapshot? = null,
    sourceShape: Shape? = null,
    backgroundColor: Color = Color.Unspecified,
    dimColor: Color = Color.Unspecified,
    dimLightMax: Float = MORPH_BACKGROUND_DIM_LIGHT,
    overlayBlurDp: Float = 12f,
    exitPassthrough: Boolean = true,
    content: @Composable () -> Unit,
) {
    val resolvedBackground = if (backgroundColor == Color.Unspecified) {
        NexioTheme.colorScheme.surface
    } else {
        backgroundColor
    }
    // 不透明底 + 完全展开且内容已全显：整页盖住屏幕，底下的实时模糊背景可以停画。
    val coversScreen = remember(morph, resolvedBackground) {
        derivedStateOf {
            resolvedBackground.alpha >= 0.999f &&
                morph.state.value.progress >= 1f &&
                morph.state.value.contentAlpha >= 1f
        }
    }
    // 组合阶段直接写入：状态只在 true/false 翻转时通知绘制层，且赶在当帧绘制前生效。
    morph.opaqueCovered.value = coversScreen.value
    DisposableEffect(morph) {
        onDispose { morph.opaqueCovered.value = false }
    }
    val pageModifier = Modifier.morphPage(morph, dimColor, dimLightMax, overlayBlurDp)
    val surfaceModifier = if (snapshot != null && sourceShape != null) {
        pageModifier.morphSnapshotBackground(morph, snapshot, resolvedBackground, sourceShape)
    } else {
        pageModifier.background(resolvedBackground)
    }
    Box(modifier.fillMaxSize().then(surfaceModifier)) {
        Box(Modifier.fillMaxSize().morphContentAlpha(morph)) {
            if (exitPassthrough) {
                ExitPassthrough(
                    active = { morph.animating.value },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    content()
                }
            } else {
                content()
            }
        }
    }
}
