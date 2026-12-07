package com.haooz.nexioui.blurbottomsheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.material.NexioGlassStyle
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.backdrop.effects.runtimeShaderEffect
import com.haooz.softglass.glass.BrightLargeTone
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.SheetFill
import com.haooz.softglass.glass.applySoftGlass
import com.haooz.softglass.platform.isRenderEffectSupported

/** 弹层内容区玻璃层的柔光 shader 缓存键。 */
private const val SHEET_GLASS_BAND_KEY = "NexioSoftGlassLiveSheetBand"

/** 弹层当前是否真的走玻璃材质。 */
internal fun sheetGlassActive(backdrop: GlassBackdrop?): Boolean =
    backdrop != null &&
        isRenderEffectSupported() &&
        NexioMaterial.glassEffectsEnabled()

/**
 * 弹层内容区的玻璃层，不裁切、不加边光，尺寸由调用方给出。
 * 非玻璃档不绘制任何东西。
 */
@Composable
internal fun Modifier.sheetGlassLayer(
    shape: Shape,
    cornerRadius: Dp,
    backdrop: GlassBackdrop?,
): Modifier {
    if (!sheetGlassActive(backdrop)) return this
    val isDark = NexioTheme.isDark
    val blurDp = NexioMaterial.glassSheetBlurDp()
    val glassStyle = NexioMaterial.chromeGlassStyle(
        base = NexioGlassStyle,
        isDark = isDark,
        fill = SheetFill,
        tone = BrightLargeTone,
    )
    val radiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    // drawBackdrop 按引用比较 shape / effects，这里必须给稳定引用，否则每帧重录采样层。
    val shapeBlock: () -> Shape = remember(shape) { { shape } }
    val effects: GlassEffectScope.() -> Unit = remember(blurDp, glassStyle, radiusPx) {
        {
            blur(blurDp.dp.toPx())
            runtimeShaderEffect(
                key = SHEET_GLASS_BAND_KEY,
                shaderString = SOFT_GLASS_LIVE_SHADER,
                uniformShaderName = "content",
            ) {
                applySoftGlass(
                    style = glassStyle,
                    width = size.width,
                    height = size.height,
                    radiusPx = radiusPx,
                )
            }
        }
    }
    return drawBackdrop(
        backdrop = requireNotNull(backdrop),
        shadow = null,
        shape = shapeBlock,
        effects = effects,
    )
}
