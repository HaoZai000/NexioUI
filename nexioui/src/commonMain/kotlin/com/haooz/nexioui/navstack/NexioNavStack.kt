package com.haooz.nexioui.navstack

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import com.haooz.nexioui.navigationback.LocalRouteBackEnabled
import com.haooz.nexioui.navigationback.rememberNavigationBack
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import com.haooz.softglass.melt.GlassMeltGroup
import com.haooz.nexioui.window.toShape
import kotlin.math.roundToInt

/** 最近一次导航的方向，供转场动画判方向。 */
enum class NavStackDirection { Push, Pop }

/**
 * 页面栈叠加层：整栈常驻组合，每页独立滑入滑出，视差跟随上层覆盖程度。
 *
 * 主界面**不**属于这个栈 —— 它是常驻底座，由宿主任意放置，只在栈跨越 0/1 时被
 * [MainLayerTransition] 按 [NavTransitionConfig.parallax] 推开。
 *
 * ## 调用方要负责的三件事
 * 1. 传 [screenCornerRadii]。转场中栈顶会被裁成屏幕圆角卡片，读不到真实圆角时传
 *    `ScreenCornerRadiiPx.Zero` 会退化成直角，和下层页边缘对不上。
 * 2. 页面内容读 [LocalPageVisible] / [LocalContentFrozen] 来暂停自身动效与背景采样，
 *    否则转场途中新旧两套动效会抢同一帧预算。
 * 3. 用玻璃/壁纸采样时读 [LocalMainLayerTranslation] 反补坐标、读 [LocalMainLayerRedrawSignal]
 *    在归位补一帧，否则转场中采样点会跟着层平移而「采歪」。
 *
 * ## 状态
 * 每层用 [SaveableStateHolder] 托管 saveable 状态；[routeKey] 必须对同一条目稳定
 * （不要用下标或随机值），重复出现的 key 会自动加 `#2` / `#3`。
 *
 * @param routes 只读栈快照，下标 0 = 最深的子页，末位 = 栈顶。
 * @param current 当前栈顶；为空表示没有子页（主界面直接可见）。
 * @param direction 保留兼容参数，实际方向由每页是否仍在栈中决定。
 * @param lastPopped 保留兼容参数，退场层直接沿用上次组合的条目。
 * @param mainTransition 主界面首层进度，视差由宿主施加。
 * @param transitionState 外置栈顶进度，原生宿主可逐帧读取；不传则内部持有。
 * @param onBack 预测性返回提交后的出栈动作；为 null 时本组件不接管返回手势。
 * @param predictiveBackEnabled 手势期间读取的开关，关闭后手势不起手（滑到底仍走程序化退场）。
 */
@Composable
fun <T> NexioNavStack(
    routes: List<T>,
    current: T?,
    direction: NavStackDirection,
    lastPopped: T?,
    routeKey: (T) -> String,
    mainTransition: NavTransitionState,
    modifier: Modifier = Modifier,
    transitionState: NavTransitionState? = null,
    screenCornerRadii: ScreenCornerRadiiPx = ScreenCornerRadiiPx.Zero,
    config: NavTransitionConfig = NavTransitionConfig.Default,
    onOverlayActivityChanged: ((Boolean) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    predictiveBackEnabled: () -> Boolean = { true },
    content: @Composable (layerKey: String, T) -> Unit,
) {
    val stateHolder = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val motion = remember(scope, stateHolder) { NavStackMotion<T>(scope, stateHolder) }
    motion.reconcile(routes, routeKey)
    val pages = motion.pages
    SideEffect {
        motion.applyStack(mainTransition, transitionState, config)
        onOverlayActivityChanged?.invoke(pages.isNotEmpty())
    }

    val back = rememberNavigationBack()
    val enabled = rememberUpdatedState(onBack != null && current != null)
    val predictive = rememberUpdatedState(predictiveBackEnabled)
    back.handler(
        enabled = enabled.value,
        onBackCompleted = { motion.finishGesture(routes, onBack) },
        onBackCancelled = { motion.finishGesture(routes, null) },
    )
    LaunchedEffect(back, motion) {
        snapshotFlow { back.backProgress() }.collect { travel ->
            motion.follow(travel, enabled.value && predictive.value())
        }
    }

    val density = LocalDensity.current
    val clipShape = remember(screenCornerRadii, density) {
        if (screenCornerRadii.maxRadius > 0f) screenCornerRadii.toShape(density) else null
    }
    Box(modifier.fillMaxSize()) {
        for (page in pages) key(page.key) {
            PageLayer(
                page = page,
                config = config,
                clipShape = clipShape,
                interactive = page === motion.current,
                exiting = motion.isExiting(page),
            ) {
                stateHolder.SaveableStateProvider(page.key) { content(page.key, page.route) }
            }
        }
    }
}

/**
 * 单层页面：按自身宽度比例横向摆位。
 *
 * 不用 `offset`（位移进入 constraints，每帧重测）或 `graphicsLayer`（离屏 layer 干扰
 * `layerBackdrop` 采样）。黑幕在 layout 外层，圆角在内层。
 */
@Composable
private fun PageLayer(
    page: NavPage<*>,
    config: NavTransitionConfig,
    clipShape: Shape?,
    interactive: Boolean,
    exiting: Boolean,
    content: @Composable () -> Unit,
) {
    val visible = remember(page) { derivedStateOf { page.progress > 0f && page.above < 1f } }
    val frozen = remember(page) {
        derivedStateOf { page.progress < 1f || (page.above > 0f && page.above < 1f) }
    }

    Box(
        Modifier
            .fillMaxSize()
            // 退场层不能保留全屏触摸拦截，当前页即使还被它覆盖也要能接手。
            .then(
                if (exiting) {
                    Modifier
                } else if (!interactive) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                    .changes.forEach { it.consume() }
                            }
                        }
                    }
                } else {
                    // 栈顶层占住命中测试但不消费：页面空白处点击不会落穿到底座或被盖页面，
                    // 子控件手势照常进入 Main pass。
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent()
                            }
                        }
                    }
                },
            )
            .skipDrawWhen { !visible.value }
            .drawWithContent {
                val p = page.progress
                if (p < 1f && p > 0f) drawRect(Color.Black, alpha = config.scrimAlpha * p)
                if (exiting) {
                    // 抵消布局阶段的命中位移，保留原轨迹，不额外录制整页。
                    translate(left = -2f * size.width) { this@drawWithContent.drawContent() }
                } else {
                    drawContent()
                }
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    // 未完全入场的页面只承担已进入部分的视差，离屏时恰好回到右边界。
                    val p = page.progress
                    val fraction = 1f - p - config.parallax * page.above * p
                    // 子控件也有独立命中区，整棵退场子树移到窗口外，留出视差和触摸扩展量。
                    val inputOffset = if (exiting) 2 * placeable.width else 0
                    placeable.place(inputOffset + (fraction * placeable.width).roundToInt(), 0)
                }
            }
            .clipDuringTransition(clipShape) { page.progress < 1f },
    ) {
        // 每个路由页各自一个融球注册表：下层页面静止时只跳过绘制、节点仍在组合树里，
        // 不隔离的话栈顶页面的融球按钮会把被盖住页面的隐藏按钮当成邻居。
        GlassMeltGroup(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalRouteBackEnabled provides (LocalRouteBackEnabled.current && interactive),
                LocalPageVisible provides (LocalPageVisible.current && visible.value),
                LocalContentFrozen provides (LocalContentFrozen.current || frozen.value),
            ) { content() }
        }
    }
}

// ── 层 key ──────────────────────────────────────────────────────────────────

/** 正在播放退场的层；key 与条目一同保存，销毁时栈可能已变化。 */
internal class ExitingLayer<T>(val route: T, val key: String)

/**
 * 为每层分配 [SaveableStateHolder] key：首次用 [routeKey] 原值，重复出现依次加 `#2` / `#3`。
 *
 * 须边分配边占坑：预占会导致 key 与事后复算不一致，`removeState` 静默落空。
 */
internal fun <T> layerKeys(
    routes: List<T>,
    exiting: ExitingLayer<T>?,
    routeKey: (T) -> String,
): Pair<List<String>, String?> {
    val used = HashSet<String>(routes.size + 1)
    val stackKeys = routes.map { route ->
        var candidate = routeKey(route)
        var n = 2
        while (!used.add(candidate)) candidate = "${routeKey(route)}#${n++}"
        candidate
    }
    return stackKeys to exiting?.key
}

/** 出栈那层在栈内时用的 key（= 出栈前栈最后一个元素分配到的 key）。 */
internal fun <T> poppedLayerKey(stackBeforePop: List<T>, routeKey: (T) -> String): String =
    layerKeys(stackBeforePop, null, routeKey).first.last()
