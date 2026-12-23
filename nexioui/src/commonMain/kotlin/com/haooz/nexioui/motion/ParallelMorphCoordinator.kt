package com.haooz.nexioui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 一次并行的「卡片 ⇄ 全屏页」形变会话：背景协调器只管理会话的生命周期和共享背景进度；
 * 页面内容、卡片几何等业务数据放进 [payload]。
 */
@Stable
class ParallelMorphSession<T> internal constructor(
    val id: Long,
    val sourceIds: Set<Any>,
    val payload: T,
) {
    /** 已放行展开动画（覆盖层挂载后等一帧，之前以起点卡态上屏） */
    var started by mutableStateOf(false)
        internal set

    /** 退出动画进行中：共享背景仍按剩余会话聚合，退出结束后移除会话。 */
    var exiting by mutableStateOf(false)
        internal set

    /**
     * 对应覆盖层的形变控制器。`rememberMorphTransition` 每帧返回新包装实例，但内部 state 稳定；
     * 用 [attachMorph] 写入时按 state 判等，避免自触发重组。
     */
    var morph by mutableStateOf<MorphTransition?>(null)
        internal set

    /** 该会话被反向续开（源卡点击或同源再次 open）时通知协调器把它提到最上层。 */
    internal var onReopened: (() -> Unit)? = null

    fun attachMorph(morph: MorphTransition) {
        val listener: () -> Unit = {
            exiting = false
            onReopened?.invoke()
        }
        val previous = this.morph
        if (previous?.state !== morph.state) this.morph = morph
        // rememberMorphTransition 每次重组返回新包装；新包装会被登记到源排除集合，
        // 旧包装仍留在会话上供协调器读状态，两边都要挂上监听。
        morph.reopenListener = listener
        if (previous != null && previous !== morph) previous.reopenListener = listener
    }
}

/**
 * 多个形变会话并行时的共享背景协调器。背景直接绘制实时页面，不再录制快照：
 * 缩放取所有会话中更展开的一份（值最小），模糊取进度更高的一份（值最大），压暗取最高值。
 */
@Stable
class ParallelMorphCoordinator<T> internal constructor(
    private val scope: CoroutineScope,
    private val onSessionRemoved: (ParallelMorphSession<T>) -> Unit,
) {
    /** 当前所有形变会话（按最近交互排序，末尾的会话画在最上层） */
    val sessions: List<ParallelMorphSession<T>>
        field = mutableStateListOf<ParallelMorphSession<T>>()

    /** 是否还有形变会话。只在 0 ↔ 1 时变化，宿主据此切换实时背景层。 */
    var hasSessions by mutableStateOf(false)
        private set

    private var nextId = 0L

    /** 当前有未退出的会话（会挡住下层交互，宿主据此忽略新的打开） */
    val hasBlockingSession: Boolean
        get() = sessions.any { !it.exiting }

    /**
     * 登记一次新形变会话。覆盖层先以起点卡态上屏，一帧后放行展开。
     *
     * 若同一批源卡上还有正在退出的会话，直接让它从当前位置反向续开并提到会话列表末尾
     * （重新成为最上层），而不是叠出第二个会话；其他源卡的新会话正常并行创建并位于最上层。
     */
    fun open(sourceIds: Set<Any>, payload: T): ParallelMorphSession<T> {
        val revivable = sessions.lastOrNull { session ->
            session.exiting && session.morph?.canReopen == true &&
                session.sourceIds.any { it in sourceIds }
        }
        if (revivable != null) {
            promoteSession(revivable)
            revivable.exiting = false
            revivable.morph?.reopen()
            return revivable
        }
        val session = ParallelMorphSession(id = nextId++, sourceIds = sourceIds, payload = payload)
        session.onReopened = { promoteSession(session) }
        sessions.add(session)
        if (!hasSessions) hasSessions = true
        scope.launch {
            withFrameNanos { }
            if (sessions.any { it === session }) session.started = true
        }
        return session
    }

    /** 把会话移到列表末尾：组合顺序与共享层序同步提升，后绘制、命中优先。 */
    internal fun promoteSession(session: ParallelMorphSession<T>) {
        val index = sessions.indexOf(session)
        if (index < 0 || index == sessions.lastIndex) return
        sessions.removeAt(index)
        sessions.add(session)
    }

    /** 覆盖层开始退出动画。 */
    fun onExitStart(session: ParallelMorphSession<T>) {
        if (session.exiting) return
        session.exiting = true
    }

    /** 退出动画播完：直接移除覆盖层，共享背景由剩余会话或实时页面接管。 */
    fun onExitFinished(session: ParallelMorphSession<T>) {
        if (!sessions.remove(session)) return
        onSessionRemoved(session)
        if (sessions.isEmpty()) hasSessions = false
    }

    /** 所有会话里更展开的背景缩放（1 为原始页面，越小进度越高）。绘制期读取不触发重组。 */
    fun backdropScale(): Float {
        var scale = 1f
        for (i in sessions.indices) {
            val candidate = sessions[i].morph?.backgroundScale?.value ?: continue
            if (candidate < scale) scale = candidate
        }
        return scale
    }

    /** 所有会话里更高的背景模糊进度（0..1，宿主自行乘最大模糊半径）。绘制期读取不触发重组。 */
    fun backdropBlur(): Float {
        var blur = 0f
        for (i in sessions.indices) {
            val candidate = sessions[i].morph?.backgroundBlur?.value ?: continue
            if (candidate > blur) blur = candidate
        }
        return blur
    }

    /** 所有会话里更高的背景压暗透明度（0..1）；绘制期读取不触发重组。 */
    fun backdropDim(): Float {
        var dim = 0f
        for (i in sessions.indices) {
            val candidate = sessions[i].morph?.state?.value?.bgAlpha ?: continue
            if (candidate > dim) dim = candidate
        }
        return dim
    }

    /** 除 [session] 外其他会话里更展开的背景缩放；用于该会话覆盖层源卡落点/起点对齐共享背景。 */
    fun otherBackdropScale(session: ParallelMorphSession<T>): Float {
        var scale = 1f
        for (i in sessions.indices) {
            val other = sessions[i]
            if (other === session) continue
            val candidate = other.morph?.rawBackgroundScale?.value ?: continue
            if (candidate < scale) scale = candidate
        }
        return scale
    }
}

/** 记住一个 [ParallelMorphCoordinator]。 */
@Composable
fun <T> rememberParallelMorphCoordinator(
    onSessionRemoved: (ParallelMorphSession<T>) -> Unit = {},
): ParallelMorphCoordinator<T> {
    val scope = rememberCoroutineScope()
    val currentRemoved = rememberUpdatedState(onSessionRemoved)
    return remember(scope) {
        ParallelMorphCoordinator(
            scope = scope,
            onSessionRemoved = { session -> currentRemoved.value(session) },
        )
    }
}
