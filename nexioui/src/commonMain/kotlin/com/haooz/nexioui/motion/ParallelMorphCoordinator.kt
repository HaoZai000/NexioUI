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

/** 一个并行形变会话；页面业务数据存放在 [payload]。 */
@Stable
class ParallelMorphSession<T> internal constructor(
    val id: Long,
    val sourceIds: Set<Any>,
    val payload: T,
) {
    /** 是否已放行展开动画。 */
    var started by mutableStateOf(false)
        internal set

    /** 是否正在播放退出动画。 */
    var exiting by mutableStateOf(false)
        internal set

    /**
     * 当前形变控制器。`rememberMorphTransition` 每次重组返回新包装实例，但内部状态稳定；
     * [attachMorph] 按 `state` 判等写入，避免自触发重组。
     */
    var morph by mutableStateOf<MorphTransition?>(null)
        internal set

    /** 会话被续开时用于置顶。 */
    internal var onReopened: (() -> Unit)? = null

    fun attachMorph(morph: MorphTransition) {
        val listener: () -> Unit = {
            exiting = false
            onReopened?.invoke()
        }
        val previous = this.morph
        if (previous?.state !== morph.state) this.morph = morph
        // 新旧包装都保留监听：旧实例仍可能留在会话上供状态读取。
        morph.reopenListener = listener
        if (previous != null && previous !== morph) previous.reopenListener = listener
    }
}

/**
 * 多个并行形变会话的背景协调器。
 *
 * 背景效果直接作用于实时页面：缩放取更展开值（最小），模糊与压暗取进度最高值。
 */
@Stable
class ParallelMorphCoordinator<T> internal constructor(
    private val scope: CoroutineScope,
    private val onSessionRemoved: (ParallelMorphSession<T>) -> Unit,
) {
    /** 当前所有会话，按最近交互排序，末尾最上层。 */
    val sessions: List<ParallelMorphSession<T>>
        field = mutableStateListOf<ParallelMorphSession<T>>()

    /** 是否存在形变会话。 */
    var hasSessions by mutableStateOf(false)
        private set

    private var nextId = 0L

    /** 是否存在尚未退出的会话。 */
    val hasBlockingSession: Boolean
        get() = sessions.any { !it.exiting }

    /**
     * 打开一次形变会话。
     *
     * 若同一批源卡有正在退出且可续开的会话，则反向续开并置顶；否则创建新会话。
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

    /** 将会话移至列表末尾并置顶。 */
    internal fun promoteSession(session: ParallelMorphSession<T>) {
        val index = sessions.indexOf(session)
        if (index < 0 || index == sessions.lastIndex) return
        sessions.removeAt(index)
        sessions.add(session)
    }

    /** 通知覆盖层开始退出。 */
    fun onExitStart(session: ParallelMorphSession<T>) {
        if (session.exiting) return
        session.exiting = true
    }

    /** 移除已退出的会话。 */
    fun onExitFinished(session: ParallelMorphSession<T>) {
        if (!sessions.remove(session)) return
        onSessionRemoved(session)
        if (sessions.isEmpty()) hasSessions = false
    }

    /** 所有会话的聚合背景缩放（1 为原始页面）。 */
    fun backdropScale(): Float {
        var scale = 1f
        for (i in sessions.indices) {
            val candidate = sessions[i].morph?.backgroundScale?.value ?: continue
            if (candidate < scale) scale = candidate
        }
        return scale
    }

    /** 所有会话的聚合背景模糊进度（0..1）。 */
    fun backdropBlur(): Float {
        var blur = 0f
        for (i in sessions.indices) {
            val candidate = sessions[i].morph?.backgroundBlur?.value ?: continue
            if (candidate > blur) blur = candidate
        }
        return blur
    }

    /** 所有会话的聚合背景压暗透明度（0..1）。 */
    fun backdropDim(): Float {
        var dim = 0f
        for (i in sessions.indices) {
            val candidate = sessions[i].morph?.state?.value?.bgAlpha ?: continue
            if (candidate > dim) dim = candidate
        }
        return dim
    }

    /** 除 [session] 外其他会话的聚合背景缩放。 */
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

/** 记住一个 [ParallelMorphCoordinator] 实例。 */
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
