package com.haooz.nexioui.couigradientblur

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.CompositingStrategy as ComposeCompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.platform.GlassRuntimeShader
import com.haooz.softglass.platform.asSkikoRuntimeShader
import com.haooz.softglass.platform.createGlassRuntimeShader
import org.jetbrains.skia.ImageFilter
import kotlin.math.ceil

private const val BlurOffsetPx = 2f
private const val SigmaScale = 0.57735f

@Composable
internal actual fun Modifier.drawCouiGradientBackdrop(
    backdrop: GlassBackdrop,
    fadeHeightPx: Float,
    referenceBlurRadiusPx: Float,
    gradientSpeed: Float?,
    direction: CouiGradientDirection,
    fullBlurFraction: Float,
    effects: GlassEffectScope.() -> Unit,
): Modifier {
    require(gradientSpeed == null || gradientSpeed.isFinite() && gradientSpeed > 0f)
    val holder = remember(
        backdrop, fadeHeightPx, referenceBlurRadiusPx, gradientSpeed, direction, fullBlurFraction,
    ) {
        CouiGradientHolder(fadeHeightPx, referenceBlurRadiusPx, gradientSpeed, direction, fullBlurFraction)
    }
    val padding = holder.padding
    return this
        .then(CouiGradientLifecycleElement(holder))
        .graphicsLayer {
            shape = RectangleShape
            clip = true
            compositingStrategy = ComposeCompositingStrategy.Offscreen
        }
        .drawBackdrop(
            backdrop = backdrop,
            shape = { RectangleShape },
            effects = {
                // COUI 采样层外扩，效果链拿到的是未含 padding 的可见尺寸。
                this.padding = padding
                effects()
            },
            shadow = null,
            onDrawBackdrop = { source -> holder.draw(this, source) },
        )
}

private data class CouiGradientLifecycleElement(
    val holder: CouiGradientHolder,
) : ModifierNodeElement<CouiGradientLifecycleNode>() {
    override fun create(): CouiGradientLifecycleNode = CouiGradientLifecycleNode(holder)
    override fun update(node: CouiGradientLifecycleNode) { node.holder = holder }
    override fun InspectorInfo.inspectableProperties() { name = "couiGradientBlur" }
}

private class CouiGradientLifecycleNode(
    var holder: CouiGradientHolder,
) : Modifier.Node() {
    override fun onAttach() {
        holder.passes = List(2) { requireGraphicsContext().createGraphicsLayer() }
    }

    override fun onDetach() {
        holder.passes.forEach { requireGraphicsContext().releaseGraphicsLayer(it) }
        holder.passes = emptyList()
        holder.renderer = null
        holder.rendererDensity = null
    }
}

/** 持有两遍卷积的图层与 Renderer；节点只负责创建、释放图层。 */
private class CouiGradientHolder(
    private val fadeHeightPx: Float,
    referenceBlurRadiusPx: Float,
    private val gradientSpeed: Float?,
    private val direction: CouiGradientDirection,
    private val fullBlurFraction: Float,
) {
    // 将宿主的参考半径换算为 COUI 核：原权重 sigma=radius/3，采样间距为 2px。
    private val kernelRadius = ceil(
        (referenceBlurRadiusPx * SigmaScale + 0.5f) * 3f / BlurOffsetPx,
    ).toInt()

    // 覆盖最大采样偏移和线性插值的外沿，不让边界 Clamp 进入可见区域。
    val padding: Float = kernelRadius * BlurOffsetPx + 1f

    var passes: List<GraphicsLayer> = emptyList()
    var renderer: CouiGradientRenderer? = null
    var rendererDensity: Density? = null

    fun draw(scope: DrawScope, drawBackdrop: DrawScope.() -> Unit) {
        if (passes.size != 2 || scope.size.width <= 0f || scope.size.height <= 0f) {
            scope.drawBackdrop()
            return
        }
        val density = Density(scope.density, scope.fontScale)
        val current = renderer?.takeIf { rendererDensity == density } ?: CouiGradientRenderer(
            fadeHeightPx, padding, kernelRadius, gradientSpeed, direction, fullBlurFraction, density, passes,
        ).also {
            renderer = it
            rendererDensity = density
        }
        // 原实现的 effectScope.size 是不含 padding 的可见尺寸。
        current.extent = if (direction.vertical) {
            (scope.size.height - 2f * padding).coerceAtLeast(1f)
        } else {
            (scope.size.width - 2f * padding).coerceAtLeast(1f)
        }
        current.draw(scope, drawBackdrop)
    }
}

/** 原厂渐进 Gaussian 先横后纵，每遍保留原尺寸中间图，不使用多级缩小图混合。 */
private class CouiGradientRenderer(
    private val fadeHeightPx: Float,
    private val padding: Float,
    kernelRadius: Int,
    private val gradientSpeed: Float?,
    private val direction: CouiGradientDirection,
    private val fullBlurFraction: Float,
    private val density: Density,
    private val passes: List<GraphicsLayer>,
) {
    private val shaders = List(2) { index ->
        createGlassRuntimeShader(gradientGaussianShader(kernelRadius, gradientSpeed)).apply {
            setFloatUniform(
                "in_blurOffset",
                if (index == 0) BlurOffsetPx else 0f,
                if (index == 1) BlurOffsetPx else 0f,
            )
        }
    }
    private var lastSize = IntSize.Zero
    private var lastExtent = Float.NaN
    private var recordedSize = IntSize.Zero
    private var recordedLayoutDirection: LayoutDirection? = null

    var extent: Float = 0f

    init {
        passes.forEach {
            it.compositingStrategy = CompositingStrategy.Offscreen
            it.clip = true
        }
    }

    fun draw(scope: DrawScope, drawBackdrop: DrawScope.() -> Unit) {
        if (scope.size.width <= 0f || scope.size.height <= 0f) return
        // scope 是宿主采样层的录制 Canvas，尺寸已经含外扩 padding。
        val paddedSize = IntSize(scope.size.width.toInt(), scope.size.height.toInt())
        updateEffects(paddedSize)
        // 新 Canvas 不继承采样层的 padding 平移；独立 Density 避免 DrawScope 循环代理。
        passes[0].record(density, scope.layoutDirection, paddedSize) {
            translate(padding, padding) { drawBackdrop() }
        }
        // 独立图层落实两次栅格化，不让第二遍在 Shader 内嵌套执行第一遍卷积。
        if (recordedSize != paddedSize || recordedLayoutDirection != scope.layoutDirection) {
            passes[1].record(density, scope.layoutDirection, paddedSize) { drawLayer(passes[0]) }
            recordedSize = paddedSize
            recordedLayoutDirection = scope.layoutDirection
        }
        scope.translate(-padding, -padding) { drawLayer(passes[1]) }
    }

    private fun updateEffects(size: IntSize) {
        if (lastSize == size && lastExtent == extent) return
        shaders.forEachIndexed { index, shader ->
            shader.setFloatUniform("inputSize", size.width.toFloat(), size.height.toFloat())
            val gradientHeight = if (gradientSpeed == null) fadeHeightPx
                else (extent * (1f - fullBlurFraction.coerceIn(0f, .95f))).coerceAtLeast(1f)
            val sign = if (direction.reverse) -1f else 1f
            shader.setFloatUniform(
                "gradientAxis",
                if (direction.vertical) 0f else sign,
                if (direction.vertical) sign else 0f,
            )
            val origin = if (direction.reverse) -padding - extent else padding
            shader.setFloatUniform("gradientTop", origin + extent - gradientHeight)
            shader.setFloatUniform("gradientHeight", gradientHeight)
            // RenderEffect 保存 uniform 快照；仅几何改变时更新，普通滚动复用。
            passes[index].renderEffect = shader.asRenderEffect()
        }
        lastSize = size
        lastExtent = extent
    }
}

private fun GlassRuntimeShader.asRenderEffect(): RenderEffect =
    ImageFilter.makeRuntimeShader(asSkikoRuntimeShader(), "child", null).asComposeRenderEffect()

// libhwui.so: OplusGradientGaussianBlurEffect::make_blur_effect, 保留整数半径、权重和剩余中心权重。
// shortcut: 噪声种子固定，不复刻原厂逐次随机的时间变化。
private fun gradientGaussianShader(kernelRadius: Int, gradientSpeed: Float?): String = """
    const int in_blurRadius = $kernelRadius;
    const float PI = 3.1415926;
    uniform shader child;
    uniform float2 inputSize;
    uniform float gradientTop;
    uniform float gradientHeight;
    uniform float2 gradientAxis;
    uniform half2 in_blurOffset;

    float4 sampleChild(float2 coord) {
        return child.eval(clamp(coord, float2(0.5), inputSize - 0.5));
    }

    float interleavedGradientNoise(float2 coord) {
        const float3 magicNumbers = float3(0.06711056, 0.00583715, 52.9829189);
        return fract(magicNumbers.z * fract(dot(coord, magicNumbers.xy)));
    }

    half4 main(float2 coord) {
        float4 c = sampleChild(coord);
        float position = clamp((dot(coord, gradientAxis) - gradientTop) / gradientHeight, 0.0, 1.0);
        float ratio = ${if (gradientSpeed == null) "smoothstep(0.0, 1.0, 1.0 - position)" else "1.0 - pow(position, ${gradientSpeed})"};
        int radius = int(float(in_blurRadius) * ratio);
        if (radius <= 1) return half4(c);
        if (c.a == 0.0) return half4(0.0);
        float2 offset = float2(0.0);
        float sumWeight = 0.0;
        float4 finalColor = float4(0.0);
        float sigma = float(radius) / 3.0;
        float decay = exp(-0.5 / (sigma * sigma));
        float ratioStep = decay * decay;
        float nextWeightRatio = decay * ratioStep;
        float weight = decay / sqrt(2.0 * PI * sigma * sigma);
        for (int i = 1; i <= in_blurRadius; i++) {
            if (i > radius) break;
            offset.x = min(in_blurOffset.x, float(radius)) * float(i);
            offset.y = min(in_blurOffset.y, float(radius)) * float(i);
            finalColor += sampleChild(coord - offset) * weight;
            finalColor += sampleChild(coord + offset) * weight;
            sumWeight += 2.0 * weight;
            weight *= nextWeightRatio;
            nextWeightRatio *= ratioStep;
        }
        finalColor += c * (1.0 - sumWeight);
        if (finalColor.a <= 0.0) return half4(0.0);
        finalColor = float4(finalColor.rgb * (c.a / finalColor.a), c.a);
        float noise = interleavedGradientNoise(coord + 0.5) - 0.5;
        finalColor.rgb = clamp(finalColor.rgb + noise * c.a / 200.0, float3(0.0), float3(c.a));
        return half4(finalColor);
    }
""".trimIndent()
