package com.haooz.nexioui.topbarmaterial

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.anim.folmeSpring
import com.haooz.nexioui.scrolledge.ScrollEdgeState
import com.haooz.nexioui.topappbar.SharedScrollBehavior

/** 顶栏材质出现的唯一阈值：内容滚过 10dp。 */
val TopBarMaterialThreshold: Dp = 10.dp

/**
 * 本页顶栏的材质状态（由页面壳下发）。
 *
 * 头部组件挂在顶栏下方，必须读同一实例才能与返回键同帧出现；各建一份必然差一帧。
 */
val LocalTopBarMaterial: ProvidableCompositionLocal<TopBarMaterialState?> =
    compositionLocalOf { null }

/** 材质出现的弹簧（唯一来源）。 */
val TopBarMaterialShowSpec: AnimationSpec<Float> = folmeSpring(damping = 1.0f, response = 0.6f)

/** 材质消失的弹簧（唯一来源）。 */
val TopBarMaterialHideSpec: AnimationSpec<Float> = folmeSpring(damping = 1.0f, response = 0.4f)

/**
 * 一页顶栏的材质状态。
 *
 * 一个页面只能有一个实例：渐变遮罩、按钮玻璃 / 阴影、分段胶囊、搜索框全读它，才「一起出现、一起消失」。
 * [alpha] 是绘制期读取的稳定 lambda：逐帧变化只失效绘制，不进组合。
 */
@Stable
class TopBarMaterialState(initiallyVisible: Boolean) {

    internal val animatable = Animatable(if (initiallyVisible) 1f else 0f)

    /** 绘制期读取（`graphicsLayer` / `draw` 阶段）。不要放进组合期分支。 */
    val alpha: () -> Float = { animatable.value }

    /** 当前判定（无动画），供需要在布局期分支的调用方使用。 */
    var visible: Boolean = initiallyVisible
        internal set

    internal suspend fun settleTo(visible: Boolean) {
        this.visible = visible
        animatable.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = if (visible) TopBarMaterialShowSpec else TopBarMaterialHideSpec,
        )
    }
}

/**
 * 判据由调用方给：页面自己有「材质何时出现」的进度时用它。
 *
 * 初值取当前判定——首帧进页面材质该有就有，不会从 0 弹一次。
 */
@Composable
fun rememberTopBarMaterialState(visible: Boolean): TopBarMaterialState {
    val state = remember { TopBarMaterialState(visible) }
    LaunchedEffect(state, visible) {
        state.settleTo(visible)
    }
    return state
}

/**
 * 判据由调用方以 lambda 给：页面已有自己的「是否滚起」信号时用它
 * （lambda 在 `derivedStateOf` 里求值，逐帧变化不触发重组）。
 */
@Composable
fun rememberTopBarMaterialState(visibleProvider: () -> Boolean): TopBarMaterialState {
    val visible by remember(visibleProvider) { derivedStateOf { visibleProvider() } }
    return rememberTopBarMaterialState(visible)
}

/**
 * 标准判据：内容是否真的滚到顶栏下方（滚过 [TopBarMaterialThreshold]）。
 *
 * 唯一来源是 [ScrollEdgeState]（位移由容器上报，程序化滚动 / 列表被替换都不会误判）。
 * 不足一屏的页面靠「被向上顶出边缘」出材质；往下拉不算。
 */
@Composable
fun rememberTopBarMaterialState(edge: ScrollEdgeState): TopBarMaterialState {
    val thresholdPx = with(LocalDensity.current) { TopBarMaterialThreshold.toPx() }
    val visible by remember(edge, thresholdPx) {
        derivedStateOf { edge.isUnderEdge(thresholdPx) }
    }
    return rememberTopBarMaterialState(visible)
}

/**
 * 页面壳版本：读折叠顶栏自带的边缘状态。
 *
 * 页内滚动容器用 `Modifier.scrollEdge(state, scrollBehavior)` 接上即可；[scrollBehavior] 为 null 时恒不出材质。
 */
@Composable
fun rememberTopBarMaterialState(scrollBehavior: SharedScrollBehavior?): TopBarMaterialState {
    val thresholdPx = with(LocalDensity.current) { TopBarMaterialThreshold.toPx() }
    val visible by remember(scrollBehavior, thresholdPx) {
        derivedStateOf { scrollBehavior?.edge?.isUnderEdge(thresholdPx) == true }
    }
    return rememberTopBarMaterialState(visible)
}
