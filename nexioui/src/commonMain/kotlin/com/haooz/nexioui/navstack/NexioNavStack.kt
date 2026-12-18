package com.haooz.nexioui.navstack

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import com.haooz.nexioui.navigationback.SWIPE_SMOOTH_ALPHA
import com.haooz.nexioui.navigationback.rememberNavigationBack
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import com.haooz.softglass.melt.GlassMeltGroup
import com.haooz.nexioui.window.toShape
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** 最近一次导航的方向，供转场动画判方向。 */
enum class NavStackDirection { Push, Pop }

/**
 * 页面栈叠加层：整栈常驻组合，由单一进度驱动滑入滑出与视差。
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
 * @param direction 最近一次导航方向。
 * @param lastPopped 最近一次出栈的条目：已不在 [routes] 里，但退出转场还要把它画完。
 * @param mainTransition 主界面首层进度，视差由宿主施加。
 * @param transitionState 外置栈顶进度，原生宿主可逐帧读取；不传则内部持有。
 * @param onBack 预测性返回提交后的出栈动作；为 null 时本组件不接管返回手势。
 * @param predictiveBackEnabled 绘制期读取的开关，关闭后手势不起手（滑到底仍走程序化退场）。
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
    val progress = transitionState ?: rememberNavTransitionState(initialValue = 1f)

    // 闭包里要读最新栈：调用方可能每帧传新 list，捕获组合期快照会算错深度。
    val latestRoutes = rememberUpdatedState(routes)

    // 已出栈、仍在播放退场动画的层。
    var outgoing by remember { mutableStateOf<ExitingLayer<T>?>(null) }

    // 与下方 backProgress 共用同一次 remember，保证跟手动画连续。
    val back = rememberNavigationBack()

    fun destroyExiting(exiting: ExitingLayer<T>) {
        outgoing = null
        // 进度停在 0 会把新栈顶摆到屏外，须同帧拉回。
        progress.snapTo(1f)
        // 先销 key 再清 outgoing：provider 在 onDispose 写回状态，顺序反了会残留。
        stateHolder.removeState(exiting.key)
    }

    /** 从当前进度续播退场；播完才真正移除这一层。 */
    suspend fun settleExit() {
        val exiting = outgoing ?: return
        val [dur, easing] = resumeOnCurveRange(
            fromProgress = progress.value,
            toProgress = 0f,
            fullEasing = config.exitEasing,
            totalDurationMillis = config.exitMillis,
            invertGlobal = true,
            minDurationMillis = config.minGestureSettleMillis,
        )
        val finished = coroutineScope {
            val exit = async { progress.animateTo(0f, tween(dur, easing = easing)) }
            // 首层 pop 揭开的是主界面，视差由宿主施加。
            if (latestRoutes.value.isEmpty()) launch { mainTransition.animateTo(0f, tween(dur, easing = easing)) }
            exit.await()
        }
        // 收尾途中可能又 push 了新页，此时不能动新页的入场。
        if (outgoing !== exiting) return
        if (finished) {
            destroyExiting(exiting)
        } else if (progress.value <= 0f && !back.isTransitioningBack()) {
            // 手势已结束且页面完全滑出时补做移除，避免该层长期留在渲染列表。
            destroyExiting(exiting)
        }
    }

    // 导航同步须在组合期完成：LaunchedEffect 晚一帧会闪。
    var lastRoute by remember { mutableStateOf(current) }
    // 上次同步的整栈快照：一帧内退多层时用于算出被跳过层的 key。
    var renderedRoutes by remember { mutableStateOf(routes.toList()) }
    if (lastRoute !== current) {
        lastRoute = current
        val before = renderedRoutes
        renderedRoutes = routes.toList()
        when (direction) {
            NavStackDirection.Push -> {
                val interrupted = outgoing
                // 出场未播完又 push：旧层须同帧摘除，否则会盖住新页。
                outgoing = null
                interrupted?.let { stateHolder.removeState(it.key) }
                // 同一条目被打断时从当前进度续播，换条目才归零推入。
                if (interrupted?.route !== current) progress.snapTo(0f)
            }
            NavStackDirection.Pop -> {
                // 出栈仅移出列表，栈顶那层仍要播完退场，状态由 settleExit 清理。
                outgoing?.let { stateHolder.removeState(it.key) }
                // 一帧退多层时，中间层不会进 outgoing，只能在这里销 key。
                val removedKeys = if (before.size > routes.size) {
                    layerKeys(before, null, routeKey).first.drop(routes.size)
                } else {
                    emptyList()
                }
                removedKeys.dropLast(1).forEach { stateHolder.removeState(it) }
                outgoing = lastPopped?.let { popped ->
                    ExitingLayer(
                        popped,
                        removedKeys.lastOrNull() ?: poppedLayerKey(routes + popped, routeKey),
                    )
                }
            }
        }
    }

    // ── 预测性返回 ──
    back.handler(
        enabled = onBack != null && routes.isNotEmpty(),
        onBackCompleted = { onBack?.invoke() },
        onBackCancelled = {
            if (outgoing != null) {
                // 打断的是未播完的出场：回弹即将其播完。
                scope.launch { settleExit() }
            } else {
                val [dur, easing] = enterSettle(progress.value, config, config.minGestureRestoreMillis)
                val depth = latestRoutes.value.size
                scope.launch { playEnter(progress, mainTransition, depth, dur, easing) }
            }
        },
    )

    // 手势期的转场进度本身走一阶低通：横移、压暗、绘制判定、收尾时长全部跟着变平滑。
    // NaN 表示不在手势中。
    var smoothedTarget by remember { mutableFloatStateOf(Float.NaN) }

    // 手势期间 backProgress 为 0..1，非手势为 null（skiko 恒为 null）。
    LaunchedEffect(Unit) {
        var gestureBase = 1f
        var mainGestureBase = 1f
        var sawGesture = false
        snapshotFlow { back.backProgress() }.collect { gestureProgress ->
            if (gestureProgress == null) {
                // 补收尾：手势结束后仍有层滑出屏外。
                if (sawGesture && outgoing != null && progress.value <= 0f) {
                    scope.launch { settleExit() }
                }
                sawGesture = false
                smoothedTarget = Float.NaN
                return@collect
            }
            if (!predictiveBackEnabled()) return@collect
            if (!sawGesture) {
                sawGesture = true
                gestureBase = progress.value.coerceIn(0f, 1f)
                mainGestureBase = mainTransition.value.coerceIn(0f, 1f)
            }
            val remain = (1f - gestureProgress).coerceIn(0f, 1f)
            // snapTo 覆盖仍在执行的转场，避免下一帧把手势值盖回。
            val target = gestureBase * remain
            val snapped = if (smoothedTarget.isNaN()) {
                target
            } else {
                smoothedTarget + (target - smoothedTarget) * SWIPE_SMOOTH_ALPHA
            }
            smoothedTarget = snapped
            progress.snapTo(snapped)
            if (latestRoutes.value.size == 1) mainTransition.snapTo(mainGestureBase * remain)
        }
    }

    // 路由变化即起一段动画；被打断则从当前进度续播。
    LaunchedEffect(current) {
        if (direction == NavStackDirection.Pop) {
            settleExit()
        } else {
            withFrameNanos { }
            val [dur, easing] = enterSettle(progress.value, config, minDuration = 0)
            playEnter(progress, mainTransition, latestRoutes.value.size, dur, easing)
        }
    }

    NavLayerStack(
        routes = routes,
        exiting = outgoing,
        progress = progress,
        stateHolder = stateHolder,
        routeKey = routeKey,
        screenCornerRadii = screenCornerRadii,
        config = config,
        modifier = modifier.fillMaxSize(),
        onOverlayActivityChanged = onOverlayActivityChanged,
        content = content,
    )
}

// ── 转场动画 ────────────────────────────────────────────────────────────────

/** 按当前进度续播入场；首层同时把主界面推到底。 */
private suspend fun playEnter(
    progress: NavTransitionState,
    mainTransition: NavTransitionState,
    depth: Int,
    dur: Int,
    easing: Easing,
) = coroutineScope {
    launch { progress.animateTo(1f, tween(dur, easing = easing)) }
    if (depth >= 1) launch { mainTransition.animateTo(1f, tween(dur, easing = easing)) }
}

private fun enterSettle(
    from: Float,
    config: NavTransitionConfig,
    minDuration: Int,
): Pair<Int, Easing> =
    resumeOnCurveRange(
        fromProgress = from,
        toProgress = 1f,
        fullEasing = config.enterEasing,
        totalDurationMillis = config.enterMillis,
        minDurationMillis = minDuration,
    )

// ── 层栈渲染 ────────────────────────────────────────────────────────────────

/**
 * 整栈按顺序渲染：栈顶常画、直接下层仅在转场中画、更深层只保留组合不画。
 *
 * 层槽位只由下标决定：栈仅在尾部增删，下标稳定，`rememberSaveable` 不会重建。
 */
@Composable
private fun <T> NavLayerStack(
    routes: List<T>,
    exiting: ExitingLayer<T>?,
    progress: NavTransitionState,
    stateHolder: SaveableStateHolder,
    routeKey: (T) -> String,
    screenCornerRadii: ScreenCornerRadiiPx,
    config: NavTransitionConfig,
    modifier: Modifier,
    onOverlayActivityChanged: ((Boolean) -> Unit)? = null,
    content: @Composable (layerKey: String, T) -> Unit,
) {
    val [stackKeys, exitKey] = layerKeys(routes, exiting, routeKey)
    val layers: List<T> = if (exiting != null) routes + exiting.route else routes
    val renderKeys: List<String> = if (exitKey != null) stackKeys + exitKey else stackKeys

    // 出场动画期间同样拦截原生输入，直到该层绘制完成。
    SideEffect { onOverlayActivityChanged?.invoke(layers.isNotEmpty()) }

    // 转场中把栈顶裁成圆角卡片；下层为被揭开的内容，不加轮廓。
    val density = LocalDensity.current
    val clipShape = remember(screenCornerRadii, density) {
        if (screenCornerRadii.maxRadius > 0f) screenCornerRadii.toShape(density) else null
    }
    val inFlight: () -> Boolean = { progress.value > 0f && progress.value < 1f }
    // 黑幕只压暗被覆盖的内容；进度精确到 1 才撤销，避免 0.999 提前归零。
    val scrimAlpha: () -> Float = {
        if (progress.value < 1f) config.scrimAlpha * progress.value else 0f
    }

    Box(modifier) {
        val topIndex = layers.lastIndex
        for (index in layers.indices) {
            val isTop = index == topIndex
            val isDirectUnder = index == topIndex - 1
            val fraction: () -> Float = when {
                isTop -> ({ 1f - progress.value })
                isDirectUnder -> ({ -config.parallax * progress.value })
                else -> ({ -config.parallax })
            }
            // 直接下层不能按「0<p<1」判断：push 起始帧 p=0，栈顶仍在屏外，下层必须绘制。
            val paused: () -> Boolean = when {
                isTop -> ({ false })
                isDirectUnder -> ({ progress.value >= 1f })
                else -> ({ true })
            }
            PageLayer(
                fraction = fraction,
                paused = paused,
                clipShape = if (isTop) clipShape else null,
                scrimAlpha = if (isTop) scrimAlpha else null,
                inFlight = inFlight,
                blocked = !isTop,
            ) {
                stateHolder.SaveableStateProvider(renderKeys[index]) {
                    content(renderKeys[index], layers[index])
                }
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
    fraction: () -> Float,
    paused: () -> Boolean,
    clipShape: Shape? = null,
    /** 非 null 时在本层内容下方绘制全屏黑幕，仅栈顶传入。 */
    scrimAlpha: (() -> Float)? = null,
    inFlight: () -> Boolean = { false },
    /** 非栈顶层：吞掉所有触摸，避免点穿到被盖住的页面。 */
    blocked: Boolean = false,
    content: @Composable () -> Unit,
) {
    val pausedLatest = rememberUpdatedState(paused)
    val visible = remember { derivedStateOf { !pausedLatest.value() } }
    val inFlightLatest = rememberUpdatedState(inFlight)
    val frozen = remember { derivedStateOf { inFlightLatest.value() } }

    Box(
        Modifier
            .fillMaxSize()
            // 被覆盖的层仅跳过绘制，事件仍会到达：须在 Initial 阶段先于子节点消费。
            .then(
                if (blocked) {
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
            .skipDrawWhen(paused)
            .then(
                if (scrimAlpha == null) {
                    Modifier
                } else {
                    Modifier.drawBehind {
                        val alpha = scrimAlpha()
                        if (alpha > 0.001f) drawRect(Color.Black.copy(alpha = alpha))
                    }
                },
            )
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.place((fraction() * placeable.width).roundToInt(), 0)
                }
            }
            .clipDuringTransition(clipShape, inFlight),
    ) {
        // 每个路由页各自一个融球注册表：下层页面静止时只跳过绘制、节点仍在组合树里，
        // 不隔离的话栈顶页面的融球按钮会把被盖住页面的隐藏按钮当成邻居。
        GlassMeltGroup(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalPageVisible provides visible.value,
                LocalContentFrozen provides frozen.value,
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
