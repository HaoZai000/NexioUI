package com.haooz.nexioui.navstack

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import com.haooz.nexioui.navigationback.smoothSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 每一页独立保留横移进度。退场页在原槽位画到离屏，续开复用同一实例。 */
internal class NavPage<T>(val key: String, route: T, initial: Float) {
    var route by mutableStateOf(route)
    var progress by mutableFloatStateOf(initial)
    var above by mutableFloatStateOf(0f)
    var exiting = false
    var animation: Job? = null
}

/** 逻辑栈决定返回目标，绘制栈还包含正在退场的页面。 */
internal class NavStackMotion<T>(
    private val scope: CoroutineScope,
    private val holder: SaveableStateHolder,
) {
    private var snapshot by mutableStateOf<List<T>?>(null)
    private var activeKeys by mutableStateOf<Set<String>>(emptySet())
    var pages by mutableStateOf<List<NavPage<T>>>(emptyList())
        private set
    var current by mutableStateOf<NavPage<T>?>(null)
        private set

    // 命中测试与路由同帧切换，不等 SideEffect 启动退场动画。
    fun isExiting(page: NavPage<T>): Boolean = page.key !in activeKeys

    private lateinit var main: NavTransitionState
    private var top: NavTransitionState? = null
    private lateinit var config: NavTransitionConfig
    private var drag: NavPage<T>? = null
    private var base = 1f
    private var smoothed = Float.NaN
    private var interrupted = false
    private var newGesture = true

    /** 组合期只同步槽位，不读逐帧进度。整栈比较也能识别 A → B → A 一次退两层。 */
    fun reconcile(routes: List<T>, routeKey: (T) -> String) {
        if (snapshot == routes) return
        val initial = snapshot == null
        snapshot = routes.toList()
        val keys = layerKeys(routes, null, routeKey).first
        activeKeys = keys.toSet()
        val slots = pages.indices.associateBy { pages[it].key }
        val ordered = pages.toMutableList()
        var previous = -1
        var last: NavPage<T>? = null
        keys.forEachIndexed { index, key ->
            val slot = slots[key]
            val page = if (slot == null) {
                NavPage(key, routes[index], if (initial) 1f else 0f)
            } else {
                pages[slot].also { it.route = routes[index] }
            }
            // 保留尚在离场的上层。新页放到最上面，已有页面仅在逻辑顺序改变时移动。
            if (slot == null || slot <= previous) {
                if (slot != null) ordered.remove(page)
                ordered.add(page)
                previous = pages.size
            } else {
                previous = slot
            }
            last = page
        }
        current = last
        pages = ordered
    }

    /** 提交组合后再切换动画，已在同方向运动的页面继续原轨迹。 */
    fun applyStack(
        mainTransition: NavTransitionState,
        transitionState: NavTransitionState?,
        settings: NavTransitionConfig,
    ) {
        main = mainTransition
        top = transitionState
        config = settings
        if (drag != null && drag !== current) {
            interrupted = true
            drag = null
        }
        for (page in pages) {
            val exiting = isExiting(page)
            if (page.exiting != exiting) {
                page.exiting = exiting
                settle(page)
            } else if (!exiting && page !== drag && page.animation == null && page.progress < 1f) {
                settle(page)
            }
        }
        publish(refreshAll = true)
    }

    /** 同一次写入同步前景、遮挡和主界面，避免跟手时视差先走一帧。 */
    private fun publish(refreshAll: Boolean = false) {
        val layers = pages
        var coverage = 0f
        for (index in layers.indices.reversed()) {
            val page = layers[index]
            // 一旦遇到已完全遮住的页面，更深层不再参与本帧更新。
            if (!refreshAll && coverage >= 1f && page.above >= 1f) break
            page.above = coverage
            coverage = maxOf(coverage, page.progress)
        }
        if (main.value != coverage) main.snapTo(coverage)
        top?.let {
            val value = layers.lastOrNull()?.progress ?: 1f
            if (it.value != value) it.snapTo(value)
        }
    }

    private fun settle(page: NavPage<T>, restore: Boolean = false) {
        page.animation?.cancel()
        val exit = page.exiting
        val target = if (exit) 0f else 1f
        val from = page.progress
        // 同帧退多层时已被完全遮住的中间页无需再入画。
        val skip = exit && page.above >= 1f
        page.animation = scope.launch {
            if (!skip && from != target) {
                val total = if (exit) config.exitMillis else config.enterMillis
                val minimum = when {
                    exit -> config.minGestureSettleMillis
                    restore -> config.minGestureRestoreMillis
                    else -> 0
                }
                val (duration, easing) = resumeOnCurveRange(
                    from, target, if (exit) config.exitEasing else config.enterEasing,
                    total, invertGlobal = exit, minDurationMillis = minimum.coerceAtMost(total),
                )
                animate(from, target, animationSpec = tween(duration, easing = easing)) { value, _ ->
                    page.progress = value.coerceIn(0f, 1f)
                    publish()
                }
            }
            page.animation = null
            page.progress = target
            if (exit && isExiting(page)) {
                holder.removeState(page.key)
                pages = pages - page
            }
            publish()
        }
    }

    fun follow(travel: Float?, enabled: Boolean) {
        if (travel == null) {
            newGesture = true
            return
        }
        if (!enabled) return
        if (newGesture) {
            interrupted = false
            newGesture = false
            smoothed = Float.NaN
        }
        if (interrupted) return
        val page = current ?: return
        if (drag == null) {
            if (travel <= 0f) {
                smoothed = 0f
                return
            }
            drag = page
            page.animation?.cancel()
            page.animation = null
            base = page.progress
        }
        if (drag !== page) return
        smoothed = smoothSignal(smoothed, travel.coerceIn(0f, 1f))
        page.progress = base * (1f - smoothed)
        publish()
    }

    /** 导航已换页时丢弃旧手势的回调，避免多退一层。 */
    fun finishGesture(routes: List<T>, onBack: (() -> Unit)?) {
        val page = drag
        drag = null
        // 可观察列表可能已入栈，组合尚未把新栈顶交给控制器。
        val stale = interrupted || (page != null && (page !== current || snapshot != routes))
        smoothed = Float.NaN
        interrupted = false
        if (!stale) onBack?.invoke()
        // 宿主可能拦截返回。若随后真的出栈，applyStack 会接管本次回弹。
        if (page != null && page === current) settle(page, restore = true)
    }
}
