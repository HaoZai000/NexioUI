package com.haooz.nexioui.interaction

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.haooz.softglass.GlassEnvironment
import com.haooz.softglass.backdrop.LocalGlassPressLight
import com.haooz.softglass.glass.GlassPressLightState
import com.haooz.softglass.platform.GlassRuntimeShader
import com.haooz.softglass.platform.asComposeShader
import com.haooz.softglass.platform.createGlassRuntimeShader
import com.haooz.softglass.platform.isRuntimeShaderSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 按压跟手高光：只观察指针不消费事件；以按下点为光源做 Lambert 漫反射 + 环境光，固定设备像素半径，按下展开、熄灭扩散。所有按压高光共用本实现。
 *
 * @param animationScope 驱动高光与回弹动画的作用域。
 * @param position 将手指位置映射到绘制坐标系。
 * @param positionOverride 非空时完全接管光斑位置（共享手势 / 跨层绘制用）。
 * @param radiusScale 光斑半径倍率（绘制期读取）。
 * @param radiusBaseDp 光斑最终半径；null 时取 Slider 的固定 500px。
 * @param pressProgressOverride 由外部状态驱动按压进度；非 null 时忽略自身手势。
 * @param pressFrozen 为 true 时把按压进度强制为 0（绘制期读取）；截图冻结本体用，避免快照拍到放大态。
 * @param isDark 当前是否深色（绘制期读取，可跟随主题变化），决定光强。
 */
class InteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
    val positionOverride: (() -> Offset)? = null,
    val radiusScale: () -> Float = { 1f },
    val radiusBaseDp: Dp? = null,
    val pressProgressOverride: (() -> Float)? = null,
    val pressFrozen: () -> Boolean = { false },
    val isDark: () -> Boolean = { false },
    /** 由上层传入或自动创建；按压光斑同步给同一控件的柔光玻璃 shader，由它在融球并集场里连续绘制高光。 */
    glassLight: GlassPressLightState? = null,
    /** 柔光实际渲染时才跳过独立高光层；无材质档仍走原本的 Overlay 高光。 */
    val useGlassLight: () -> Boolean = { glassLight != null },
    /** dp → px 换算用密度（snapshotFlow 里没有 DrawScope）。 */
    val densityPx: () -> Float = { GlassEnvironment.density },
) {

    /** 高光状态本体：即使未指定 glassLight 也自动持有，统一接入时不要求组件自己创建。 */
    val pressLight: GlassPressLightState = glassLight ?: GlassPressLightState()

    private companion object {
        /** Slider 按压响应的固有振荡周期（秒）。 */
        const val PRESS_RESPONSE = 0.15f

        /** Slider 熄灭响应的固有振荡周期（秒）。 */
        const val RELEASE_RESPONSE = 0.4f

        /** 光斑最终半径（设备像素），与 Slider 的 OpaqueMedium1 预设一致。 */
        const val DEFAULT_END_RADIUS_PX = 500f

        /** 初始半径占最终半径的比例（Slider 为 100 / 500）。 */
        const val START_RADIUS_RATIO = 0.2f

        /** 光强：在原厂 `OpaqueMedium1`（0.6 / 0.8）基础上整体提亮。 */
        const val INTENSITY_LIGHT = 0.8f
        const val INTENSITY_DARK = 1f

        /** COUI `OpaqueMedium1` 预设的光照参数。 */
        const val AMBIENT = 0.4f
        const val DIFFUSE = 0.4f
        /** 光源高度 / 光斑半径，取自原厂 200 / 500，小控件按同比例缩放，避免光斑被高度吃掉。 */
        const val LIGHT_HEIGHT_RATIO = 0.4f
        const val NOISE = 0.08f
        const val DITHER = 0f

        const val SPRING_DAMPING_RATIO = 0.5f
        const val SPRING_STIFFNESS = 300f
    }

    private val visibilityThreshold = 0.001f
    private val offsetVisibilityThreshold = Offset(visibilityThreshold, visibilityThreshold)

    private fun responseStiffness(response: Float): Float {
        val omega = (2.0 * kotlin.math.PI / response).toFloat()
        return omega * omega
    }

    /** 按下与松开走 Slider 的两套时序：快进慢出。 */
    private val pressProgressAnimationSpec =
        spring(1f, responseStiffness(PRESS_RESPONSE), visibilityThreshold)
    private val releaseProgressAnimationSpec =
        spring(1f, responseStiffness(RELEASE_RESPONSE), visibilityThreshold)
    private val positionAnimationSpec =
        spring(SPRING_DAMPING_RATIO, SPRING_STIFFNESS, offsetVisibilityThreshold)

    /** 当前是否处于熄灭阶段：熄灭时半径会额外扩散到 2×。 */
    private var releasing = false

    /** 触发 snapshotFlow 重算释放半径（releasing 本身不是 State）。 */
    private var releaseEpoch by mutableIntStateOf(0)

    private val pressProgressAnimation = Animatable(0f, visibilityThreshold)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, offsetVisibilityThreshold)

    /** 形变位移；松手回到 0，高光则原地淡出。 */
    private val dragOffsetAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, offsetVisibilityThreshold)

    private var startPosition = Offset.Zero
    val pressProgress: Float
        get() = if (pressFrozen()) 0f else (pressProgressOverride?.invoke() ?: pressProgressAnimation.value)
    val offset: Offset get() = if (pressFrozen()) Offset.Zero else dragOffsetAnimation.value

    private suspend fun playPress() {
        releasing = false
        releaseEpoch++
        pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec)
    }

    private suspend fun playRelease() {
        releasing = true
        releaseEpoch++
        pressProgressAnimation.animateTo(0f, releaseProgressAnimationSpec)
    }

    /**
     * 外部强制松开：控件在按压中途被移除交互（按钮收起 / 水滴缩回）时调用，
     * 否则松开动画不会播放，高光会卡在按下态、整块控件发亮。
     */
    fun release() {
        animationScope.launch {
            launch { playRelease() }
            launch { dragOffsetAnimation.animateTo(Offset.Zero, positionAnimationSpec) }
        }
    }

    private var lastSize = Size.Zero

    private data class LightKey(
        val active: Boolean,
        val x: Float,
        val y: Float,
        val radius: Float,
        val intensity: Float,
    )

    init {
            val target = pressLight
            animationScope.launch {
                try {
                    snapshotFlow {
                        val useGlass = useGlassLight()
                        releaseEpoch
                        val frozen = pressFrozen()
                        val progress = if (frozen) 0f else (pressProgressOverride?.invoke() ?: pressProgressAnimation.value)
                        val size = lastSize
                        if (!useGlass || frozen || progress <= 0.0005f || size.width <= 0f || size.height <= 0f) {
                            LightKey(false, 0f, 0f, 500f, 0f)
                        } else {
                            val density = densityPx().coerceAtLeast(0.01f)
                            val end = ((radiusBaseDp?.value?.times(density)?.times(1.5f))
                                ?: DEFAULT_END_RADIUS_PX) * radiusScale()
                            val start = end * START_RADIUS_RATIO
                            val radius = start + (end - start) * progress +
                                if (releasing) 2f * end * (1f - progress) else 0f
                            val raw = positionOverride?.invoke() ?: position(size, positionAnimation.value)
                            val light = Offset(raw.x.coerceIn(0f, size.width), raw.y.coerceIn(0f, size.height))
                            val intensity = (if (isDark()) INTENSITY_DARK else INTENSITY_LIGHT) * progress
                            LightKey(
                                active = true,
                                x = light.x - size.width * 0.5f,
                                y = light.y - size.height * 0.5f,
                                radius = radius,
                                intensity = intensity,
                            )
                        }
                    }.collect { key ->
                        target.update(
                            active = key.active,
                            x = key.x,
                            y = key.y,
                            radius = key.radius,
                            intensity = key.intensity,
                            ambient = AMBIENT,
                            diffuse = DIFFUSE,
                            heightRatio = LIGHT_HEIGHT_RATIO,
                            noise = NOISE,
                        )
                    }
                } finally {
                    target.clear()
                }
            }
    }

    /**
     * 在绘制阶段画当前光效。Slider 这类需要把光效扣在自身内容之上的组件可直接调用，
     * 其余组件用 [modifier] 即可。
     */
    fun drawHighlight(scope: DrawScope) {
        with(scope) {
            lastSize = size
            if (useGlassLight()) return
            val progress = if (pressFrozen()) 0f else (pressProgressOverride?.invoke() ?: pressProgressAnimation.value)
            if (progress <= 0f) {
                releasing = false
                return
            }

            // 显式给了基准的控件沿用原口径：基准 × 1.5；没给的走 Slider 的固定 500px
            val end = ((radiusBaseDp?.toPx()?.times(1.5f)) ?: DEFAULT_END_RADIUS_PX) * radiusScale()
            val start = end * START_RADIUS_RATIO
            val radius = start + (end - start) * progress +
                if (releasing) 2f * end * (1f - progress) else 0f
            // 手势层与绘制层的原点可能不同（玻璃阴影 / padding），夹回自身范围内
            val raw = positionOverride?.invoke() ?: position(size, positionAnimation.value)
            val light = Offset(raw.x.coerceIn(0f, size.width), raw.y.coerceIn(0f, size.height))
            val shader = shader ?: return
            val intensity = (if (isDark()) INTENSITY_DARK else INTENSITY_LIGHT) * progress
            shader.setFloatUniform("u_lightPosAndHeight", light.x, light.y, radius, intensity)
            shader.setFloatUniform("u_lightColorAndAmbient", 1f, 1f, 1f, AMBIENT)
            shader.setFloatUniform("u_lightingParams", DIFFUSE, radius * LIGHT_HEIGHT_RATIO, NOISE, DITHER)
            // 与 COUISpotLightEffectDrawable 一致：整层铺 shader，混合交给 Overlay
            drawRect(ShaderBrush(shader.asComposeShader()), blendMode = BlendMode.Overlay)
        }
    }

    private val shader: GlassRuntimeShader? =
        if (isRuntimeShaderSupported()) {
            // 与原厂一致：编译失败时退化为无光效，而不是让 shader 异常冒到组合里
            runCatching { createGlassRuntimeShader(SpotlightShader) }.getOrNull()
        } else {
            null
        }

    val modifier: Modifier = Modifier.drawWithContent {
        drawHighlight(this)
        drawContent()
    }

    val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
        inspectDragGestures(
            onDragStart = { down ->
                startPosition = down.position
                animationScope.launch {
                    launch { playPress() }
                    launch { positionAnimation.snapTo(startPosition) }
                    launch { dragOffsetAnimation.snapTo(Offset.Zero) }
                }
            },
            onDragEnd = {
                animationScope.launch {
                    launch { playRelease() }
                    launch { dragOffsetAnimation.animateTo(Offset.Zero, positionAnimationSpec) }
                }
            },
            onDragCancel = {
                animationScope.launch {
                    launch { playRelease() }
                    launch { dragOffsetAnimation.animateTo(Offset.Zero, positionAnimationSpec) }
                }
            },
            observeConsumed = true,
        ) { change, _ ->
            animationScope.launch {
                positionAnimation.snapTo(change.position)
                dragOffsetAnimation.snapTo(change.position - startPosition)
            }
        }
    }
}


/**
 * 把 [highlight] 的按压光源注入当前组合子树，[com.haooz.softglass.backdrop.drawBackdrop]
 * 默认就会自动接入；组件不再需要手动创建 [GlassPressLightState] 或逐处传 pressLight。
 */
@Composable
fun ProvideGlassPressLight(highlight: InteractiveHighlight, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalGlassPressLight provides if (highlight.useGlassLight()) highlight.pressLight else null,
        content = content,
    )
}
