package com.haooz.nexioui.navstack

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw

/**
 * 本页是否正在绘制（没被上层页面盖住）。页内自持的逐帧动画据此暂停：
 * [skipDrawWhen] 只挡绘制，动画循环仍会每帧请求绘制，被盖住时白白跑满帧率。
 *
 * 由 [NexioNavStack] 的每一层提供，页面内容自行读取。
 */
val LocalPageVisible = compositionLocalOf { true }

/**
 * 转场滑动期间本页内容被冻结：页内自持的动效（流光背景、着色器时钟、滚动的采样录制）
 * 应停在当前帧，等进度落定再继续。
 *
 * 多 Activity 转场之所以稳，是因为两侧 Activity 在动画期间都不再逐帧重绘，系统只搬快照；
 * 单 Activity 里两层都活着，若不冻结，新旧两套动效会和滑动抢同一帧的预算。
 * 消费方需自行保证暂停/恢复相位连续（[com.haooz.nexioui.background.BgEffectBackgroundWithPreset] 的
 * `dynamicBackground` 与 `layerBackdrop` 的 `mustRecord` 都是这样）。
 *
 * 由 [NexioNavStack] 与 [MainLayerTransition] 在转场中间态提供。
 */
val LocalContentFrozen = compositionLocalOf { false }

/**
 * 暂停这一层的绘制但保留组合与状态：只挡 draw，布局与重组不受影响，静止时因此无开销。
 *
 * @param paused 在 draw 阶段求值，可安全读取快照状态（变化自动触发失效重画）。
 */
fun Modifier.skipDrawWhen(paused: () -> Boolean): Modifier = this then SkipDrawElement(paused)

/** [SkipDrawElement.update] 里必须显式 [invalidateDraw] */
private data class SkipDrawElement(
    private val paused: () -> Boolean,
) : ModifierNodeElement<SkipDrawNode>() {
    override fun create() = SkipDrawNode(paused)
    override fun update(node: SkipDrawNode) {
        node.paused = paused
        node.invalidateDraw()
    }
}

private class SkipDrawNode(
    var paused: () -> Boolean,
) : Modifier.Node(), DrawModifierNode {
    override fun ContentDrawScope.draw() {
        if (!paused()) drawContent()
    }
}

/**
 * 转场到位时触发重采样的离散脉冲。
 *
 * 玻璃、模糊等「按窗口坐标采背景」的材质在页面被推开期间采样坐标要靠
 * [LocalMainLayerTranslation] 补偿；归位后还需要补一帧，否则会停在转场途中的旧纹理上
 * （表现为卡片纹理「跳变归位」）。提供方只在完全归位的那一刻自增，转场中不变。
 */
val LocalMainLayerRedrawSignal = staticCompositionLocalOf { {} }

/**
 * 主界面整层的转场位移（px，负 = 左移），供「按窗口坐标采壁纸」的玻璃补回。
 *
 * 普通字段而非 State：材质在 draw 期读它，读 State 会订阅无效化，逐帧触发重绘。
 */
@Stable
class MainLayerTranslation {
    var dxPx: Float = 0f
}

/** 相对主界面整层位移的读取入口，由 [MainLayerTransition] 提供。 */
val LocalMainLayerTranslation = staticCompositionLocalOf { MainLayerTranslation() }
