package com.haooz.nexioui.blurbottomsheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.platform.isRenderEffectSupported

/** 弹层当前是否真的走玻璃材质。 */
internal fun sheetGlassActive(backdrop: GlassBackdrop?): Boolean =
    backdrop != null &&
        isRenderEffectSupported() &&
        NexioMaterial.glassEffectsEnabled()

/**
 * 弹层内容区的玻璃层：采样层只用 RenderEffect 模糊，再叠一层磨砂底膜
 * 顶/底高光描边由 [sheetRimHighlight] 单独负责。非玻璃档不绘制任何东西
 *
 * @param surfaceColor 弹层表面色，用来调模糊层之上的磨砂底膜。
 */
@Composable
internal fun Modifier.sheetGlassLayer(
    shape: Shape,
    backdrop: GlassBackdrop?,
    surfaceColor: Color,
): Modifier {
    if (!sheetGlassActive(backdrop)) return this
    val blurDp = NexioMaterial.glassSheetBlurDp()
    val isDark = NexioTheme.isDark
    val surfaceTint = surfaceColor.copy(alpha = if (isDark) 0.80f else 0.78f)
    // drawBackdrop 按引用比较 shape / effects，这里必须给稳定引用，否则每帧重录采样层。
    val shapeBlock: () -> Shape = remember(shape) { { shape } }
    val effects: GlassEffectScope.() -> Unit = remember(blurDp) {
        { blur(blurDp.dp.toPx()) }
    }
    // 底膜画在模糊层之上、内容之下，受 drawBackdrop 的 shape 裁切。
    val drawSurface: DrawScope.() -> Unit = remember(surfaceTint) {
        { drawRect(surfaceTint) }
    }
    val opaqueSurface = surfaceColor.copy(alpha = 1f)
    val drawBackdropInput: DrawScope.(DrawScope.() -> Unit) -> Unit = remember(opaqueSurface) {
        { source ->
            drawRect(
                color = opaqueSurface,
                topLeft = Offset(-size.width, -size.height),
                size = Size(size.width * 3f, size.height * 3f),
            )
            source()
        }
    }
    return drawBackdrop(
        backdrop = requireNotNull(backdrop),
        shadow = null,
        shape = shapeBlock,
        effects = effects,
        onDrawSurface = drawSurface,
        onDrawBackdrop = drawBackdropInput,
    )
}