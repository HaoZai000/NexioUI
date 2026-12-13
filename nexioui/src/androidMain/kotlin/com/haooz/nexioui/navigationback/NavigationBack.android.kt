package com.haooz.nexioui.navigationback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.NavigationEventState
import androidx.navigationevent.compose.rememberNavigationEventState

/**
 * Android 实现：包住 androidx.navigationevent。
 *
 * 进度 = 手指水平位移 / 屏宽，与系统 [NavigationEvent.progress] 无关；
 * 所有消费端共用这一条口径。处理器收回调后立即交出去，不做任何延时。
 */
@Composable
actual fun rememberNavigationBack(): NavigationBackState {
    val navigationEventState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    // 手势首帧 touchX / touchY：跟手位移与位移进度的基准（NaN = 无手势）
    val gestureStartX = remember { floatArrayOf(Float.NaN) }
    val gestureStartY = remember { floatArrayOf(Float.NaN) }
    // 首帧所在边缘。换边即视为新手势：左缘起点套到右缘会算出负位移，进度恒 0。
    val gestureStartEdge = remember { intArrayOf(NavigationEvent.EDGE_NONE) }
    val currentWindowInfo by rememberUpdatedState(LocalWindowInfo.current)
    // 进度不做平滑——它是整条转场的时间轴
    val visualProgressSmoother = remember { SwipeSmoother() }
    val swipeXSmoother = remember { SwipeSmoother() }
    val swipeYSmoother = remember { SwipeSmoother() }

    LaunchedEffect(navigationEventState) {
        snapshotFlow { navigationEventState.transitionState }.collect { transition ->
            if (transition !is NavigationEventTransitionState.InProgress) {
                gestureStartX[0] = Float.NaN
                gestureStartY[0] = Float.NaN
                gestureStartEdge[0] = NavigationEvent.EDGE_NONE
            }
        }
    }

    return remember(navigationEventState) {
        NavigationBackState(
            isTransitioningBack = { gestureEvent(navigationEventState) != null },
            backProgress = {
                val event = gestureEvent(navigationEventState)
                if (event == null) {
                    gestureStartX[0] = Float.NaN
                    null
                } else {
                    val widthPx = currentWindowInfo.containerSize.width.toFloat()
                    val travel = fingerTravelX(event, gestureStartX, gestureStartEdge)
                    if (travel == null || widthPx <= 0f) {
                        0f
                    } else {
                        (travel / widthPx).coerceIn(0f, 1f)
                    }
                }
            },
            backProgressSmoothed = {
                val event = gestureEvent(navigationEventState)
                if (event == null) {
                    visualProgressSmoother.reset()
                    null
                } else {
                    val widthPx = currentWindowInfo.containerSize.width.toFloat()
                    val travel = fingerTravelX(event, gestureStartX, gestureStartEdge)
                    if (travel == null || widthPx <= 0f) {
                        0f
                    } else {
                        visualProgressSmoother.of((travel / widthPx).coerceIn(0f, 1f))
                    }
                }
            },
            backSwipeEdge = {
                gestureEvent(navigationEventState)?.swipeEdge ?: NavigationEvent.EDGE_NONE
            },
            // 垂直跟随：touchY − 首帧 touchY。touchY == 0 是非触摸事件（返回键），返回 null。
            backSwipeOffsetY = {
                val event = gestureEvent(navigationEventState)
                val y = event?.touchY ?: 0f
                if (event != null && y > 0f) {
                    if (gestureStartY[0].isNaN()) gestureStartY[0] = y
                    swipeYSmoother.of(y - gestureStartY[0])
                } else {
                    if (event == null) {
                        gestureStartY[0] = Float.NaN
                        swipeYSmoother.reset()
                    }
                    null
                }
            },
            // 水平跟手：touchX − 首帧 touchX，语义与垂直对称。
            onHandler = {
                NavigationBackHandler(
                    state = navigationEventState,
                    isBackEnabled = enabled,
                    onBackCompleted = onBackCompleted,
                    onBackCancelled = onBackCancelled,
                )
            },
        )
    }
}

/** 当前处于「后退手势进行中」的那一帧事件；不是手势时为 null。 */
private fun gestureEvent(state: NavigationEventState<*>): NavigationEvent? {
    val transition = state.transitionState
    return if (transition is NavigationEventTransitionState.InProgress &&
        transition.direction == NavigationEventTransitionState.TRANSITIONING_BACK
    ) {
        transition.latestEvent
    } else {
        null
    }
}

/**
 * 单个跟手量的低通状态：同一个 [NavigationEvent] 只推进一次，
 * 因此多个消费端每帧重复取值不会把平滑跑快。
 */
private class SwipeSmoother {
    private var lastRaw = Float.NaN
    private var value = Float.NaN

    fun reset() {
        lastRaw = Float.NaN
        value = Float.NaN
    }

    fun of(raw: Float): Float {
        // 同一帧被多个消费端重复取用时原始值相同，直接返回上次结果，不重复推进
        if (raw == lastRaw) return value
        lastRaw = raw
        value = smoothSignal(value, raw)
        return value
    }
}
