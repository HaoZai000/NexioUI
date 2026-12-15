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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 一次并行的「卡片 ⇄ 全屏页」形变会话：背景协调器只管理会话的生命周期、源卡排除和
 * 共享背景进度；页面内容、卡片几何等业务数据放进 [payload]。
 *
 * @param sourceIds 该会话的源卡在背景快照里要排除的源 id 集合（与 [morphSourceExclusion] 对应）
 * @param payload 宿主自定义业务数据
 */
@Stable
class ParallelMorphSession<T> internal constructor(
    val id: Long,
    val sourceIds: Set<Any>,
    val payload: T,
) {
    /** 已放行展开动画（背景快照就位后再等两帧；之前覆盖层以起点卡态上屏） */
    var started by mutableStateOf(false)
        internal set

    /** 退出动画进行中：点击落在命中区外可交还宿主穿透到下层入口 */
    var exiting by mutableStateOf(false)
        internal set

    /** 退出动画已播完，等新背景快照不再排除本会话后与覆盖层同帧移除 */
    var finishPending by mutableStateOf(false)
        internal set

    /**
     * 对应覆盖层的形变控制器。`rememberMorphTransition` 每帧返回新包装实例，但内部 state 稳定；
     * 用 [attachMorph] 写入时按 state 判等，避免自触发重组。
     */
    var morph by mutableStateOf<MorphTransition?>(null)
        internal set

    fun attachMorph(morph: MorphTransition) {
        if (this.morph?.state !== morph.state) this.morph = morph
    }
}

/**
 * 多个形变会话并行时的共享背景协调器。
 *
 * 规则：
 * - 所有由覆盖层接管源卡的会话（含退出中的）都排除出背景快照；A 退出 + B 展开时背景排除 `{A, B}`。
 * - A 退出播完（[onExitFinished]）后先等只排除剩余会话的新快照（A 卡回到背景）冻结完成，
 *   再在同一协程帧里换快照并移除 A 的覆盖层，避免空洞。
 * - 新会话在 [open] 时立刻可上屏起点卡态（不闪空），等其排除快照就位两帧后才 [ParallelMorphSession.started]。
 * - 共享背景缩放取所有会话中更展开的一份（值最小），模糊取进度更高的一份（值最大）；
 *   退出中的覆盖层可读 [otherBackdropScale]/[otherBackdropBlur] 对齐背景里的源卡与模糊。
 *
 * 只在 Compose 主线程调用；快照录制由宿主的 [captureBackdrop] 完成（内部已串行化、可取消）。
 *
 * @param T 会话业务数据类型
 */
@Stable
class ParallelMorphCoordinator<T> internal constructor(
    private val scope: CoroutineScope,
    private val captureBackdrop: suspend (Set<Any>) -> TransitionLayerSnapshot?,
    private val onSessionRemoved: (ParallelMorphSession<T>) -> Unit,
) {
    private val _sessions = mutableStateListOf<ParallelMorphSession<T>>()

    /** 当前所有形变会话（按打开顺序，后打开的画在上层） */
    val sessions: List<ParallelMorphSession<T>> get() = _sessions

    /** 当前共享背景快照；无会话时为 null，宿主直接画实时页面 */
    var backgroundSnapshot by mutableStateOf<TransitionLayerSnapshot?>(null)
        private set

    /**
     * 是否还有形变会话。只在 0 ↔ 1 时变化：并行增加/减少会话不会让只读这个布尔值的宿主重组。
     */
    var hasSessions by mutableStateOf(false)
        private set

    private var backgroundExcluded: Set<Any> = emptySet()
    private val backgroundMutex = Mutex()
    private var backgroundJob: Job? = null
    private var workerSerial = 0L
    private var activeWorkerId = 0L
    private var capturingWorkerId = 0L
    private var captureTarget: Set<Any>? = null
    private var waitingWorkerId = 0L
    private var waitingTarget: Set<Any>? = null
    private var waitingSession: ParallelMorphSession<T>? = null
    private var requestSerial = 0L
    private var pendingStart: ParallelMorphSession<T>? = null
    private var nextId = 0L

    /** 当前有未退出且未播完的会话（会挡住下层交互，宿主据此忽略新的打开） */
    val hasBlockingSession: Boolean
        get() = _sessions.any { !it.exiting && !it.finishPending }

    /**
     * 登记一次新形变会话。会话立即出现在 [sessions] 中（覆盖层以起点卡态上屏，不会露出
     * 被排除的源卡空洞）；共享背景排除集合更新并冻结两帧后再放行展开。
     */
    fun open(sourceIds: Set<Any>, payload: T): ParallelMorphSession<T> {
        val session = ParallelMorphSession(
            id = nextId++,
            sourceIds = sourceIds,
            payload = payload,
        )
        _sessions.add(session)
        if (!hasSessions) hasSessions = true
        pendingStart = session
        requestBackgroundSnapshot()
        return session
    }

    /** 覆盖层开始退出动画：保持源卡排除（覆盖层还在画它），直到 [onExitFinished] 后才交还背景。 */
    fun onExitStart(session: ParallelMorphSession<T>) {
        if (session.exiting || session.finishPending) return
        session.exiting = true
    }

    /** 退出途中点回源卡、动画由收转开：撤回退出意图。 */
    fun onReopen(session: ParallelMorphSession<T>) {
        if (!session.exiting) return
        session.exiting = false
    }

    /**
     * 退出动画播完。先标记 [ParallelMorphSession.finishPending]：若有其他未播完会话，
     * 等录制出不再排除本会话的背景快照后，与移除覆盖层同帧生效；若全部会话都已播完，
     * 直接全部移除并清空背景快照。
     */
    fun onExitFinished(session: ParallelMorphSession<T>) {
        if (session.finishPending) return
        session.finishPending = true
        if (_sessions.none { !it.finishPending }) {
            removeSessions(_sessions.filter { it.finishPending })
            teardownBackground()
            return
        }
        requestBackgroundSnapshot()
    }

    /**
     * 宿主页面内容或尺寸变化时按当前排除集合重新录制共享背景；不重播形变，无会话时忽略。
     * 新快照冻结后才替换，旧背景继续显示到就位，避免闪回实时页面。
     */
    fun refreshBackdrop() {
        if (_sessions.isEmpty()) return
        backgroundExcluded = emptySet()
        requestBackgroundSnapshot()
    }

    /** 所有会话里更展开的背景缩放（1 为原始页面，越小进度越高）。绘制期读取不触发重组。 */
    fun backdropScale(): Float {
        var scale = 1f
        for (i in _sessions.indices) {
            val candidate = _sessions[i].morph?.backgroundScale?.value ?: continue
            if (candidate < scale) scale = candidate
        }
        return scale
    }

    /** 所有会话里更高的背景模糊进度（0..1，宿主自行乘最大模糊半径）。绘制期读取不触发重组。 */
    fun backdropBlur(): Float {
        var blur = 0f
        for (i in _sessions.indices) {
            val candidate = _sessions[i].morph?.backgroundBlur?.value ?: continue
            if (candidate > blur) blur = candidate
        }
        return blur
    }

    /** 除 [session] 外其他会话里更展开的背景缩放；用于该会话覆盖层源卡落点/起点对齐共享背景。 */
    fun otherBackdropScale(session: ParallelMorphSession<T>): Float {
        var scale = 1f
        for (i in _sessions.indices) {
            val other = _sessions[i]
            if (other === session) continue
            val candidate = other.morph?.backgroundScale?.value ?: continue
            if (candidate < scale) scale = candidate
        }
        return scale
    }

    /** 除 [session] 外其他会话里更高的背景模糊进度；用于退出中覆盖层叠共享模糊。 */
    fun otherBackdropBlur(session: ParallelMorphSession<T>): Float {
        var blur = 0f
        for (i in _sessions.indices) {
            val other = _sessions[i]
            if (other === session) continue
            val candidate = other.morph?.backgroundBlur?.value ?: continue
            if (candidate > blur) blur = candidate
        }
        return blur
    }

    /**
     * 当前应排除出背景快照的源：所有仍由覆盖层接管源卡的会话。
     * 退出中的卡片仍被自己的覆盖层画着，所以 A 退出 + B 展开时排除 `{A, B}`；
     * A 播完（[ParallelMorphSession.finishPending]）后先录只排除 `{B}` 的下一张，再同帧移除 A 覆盖层。
     */
    private fun requiredExclusions(): Set<Any> =
        _sessions.asSequence()
            .filter { !it.finishPending }
            .flatMap { it.sourceIds.asSequence() }
            .toSet()

    private fun removeSessions(removed: List<ParallelMorphSession<T>>) {
        removed.forEach { session ->
            if (_sessions.remove(session)) {
                if (pendingStart === session) pendingStart = null
                onSessionRemoved(session)
            }
        }
        if (hasSessions && _sessions.isEmpty()) hasSessions = false
    }

    private fun teardownBackground() {
        backgroundJob?.cancel()
        backgroundJob = null
        activeWorkerId = 0L
        pendingStart = null
        backgroundSnapshot = null
        backgroundExcluded = emptySet()
        if (_sessions.isEmpty()) hasSessions = false
    }

    private fun clearBackdropOnly() {
        pendingStart = null
        backgroundSnapshot = null
        backgroundExcluded = emptySet()
    }

    /**
     * 按当前会话状态安排共享背景快照与放行动画。
     *
     * 连续打断（A 退出中立即点开 B、又点开 C）时会频繁请求：只有「正在录制/等待的排除集合
     * 或待放行会话已经过期」才取消重启；同集合录制中或同一会话等待期间的新请求只记版本号，
     * 由当前工作协程下一轮复查，避免无谓取消带来的恢复/重排除、整页重录与额外两帧等待。
     * 同一时刻只有一条工作协程，取消旧任务由宿主 `captureBackdrop` 自己保证恢复现场。
     */
    private fun requestBackgroundSnapshot() {
        val target = requiredExclusions()
        val active = backgroundJob
        requestSerial++
        if (active != null && active.isActive) {
            val staleCapture = capturingWorkerId == activeWorkerId && captureTarget != target
            val staleWait = waitingWorkerId == activeWorkerId &&
                (waitingTarget != target || (pendingStart != null && pendingStart !== waitingSession))
            if (!staleCapture && !staleWait) return
            active.cancel()
            backgroundJob = null
        }
        val workerId = ++workerSerial
        activeWorkerId = workerId
        // 立即起跑：请求发生在点击/动画回调里，尽快切好排除集合并请求下一帧录制，
        // 不把起跑拖到下一次主线程调度，减少打断后到新快照上屏的帧数。
        backgroundJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                while (true) {
                    val loopSerial = requestSerial
                    val exclude = requiredExclusions()
                    if (backgroundSnapshot == null || backgroundExcluded != exclude) {
                        val captured = backgroundMutex.withLock {
                            // 等锁期间状态可能又变了：过期的录制直接跳过，按最新集合继续
                            if (requiredExclusions() != exclude) {
                                null
                            } else {
                                capturingWorkerId = workerId
                                captureTarget = exclude
                                try {
                                    captureBackdrop(exclude)
                                } finally {
                                    if (capturingWorkerId == workerId) {
                                        capturingWorkerId = 0L
                                        captureTarget = null
                                    }
                                }
                            }
                        }
                        if (requiredExclusions() != exclude) continue
                        if (captured != null) {
                            backgroundExcluded = exclude
                            backgroundSnapshot = captured
                        }
                    }
                    // 旧会话先等新快照（不再排除它）冻结完成后，才在同一协程帧里换快照并移除
                    // 覆盖层，旧卡由背景无缝接管
                    val finished = _sessions.filter { it.finishPending }
                    if (finished.isNotEmpty()) {
                        removeSessions(finished)
                        if (_sessions.isEmpty()) {
                            clearBackdropOnly()
                            break
                        }
                    }
                    val pending = pendingStart
                    if (pending != null && !pending.finishPending) {
                        // 等待期间保留 pendingStart：若旧会话这时退出播完导致取消重启，
                        // 新工作协程仍能看到这个待放行会话，不会把它永久停在起点卡态。
                        waitingWorkerId = workerId
                        waitingTarget = exclude
                        waitingSession = pending
                        try {
                            // 覆盖层已以起点卡态上屏；新快照替换旧画面后再等两帧放行动画
                            withFrameNanos { }
                            withFrameNanos { }
                        } finally {
                            if (waitingWorkerId == workerId) {
                                waitingWorkerId = 0L
                                waitingTarget = null
                                waitingSession = null
                            }
                        }
                        // 等待期间若背景因新会话/新请求重录，先回到循环处理最新状态
                        if (requiredExclusions() != exclude) continue
                        if (_sessions.any { it === pending }) pending.started = true
                        if (pendingStart === pending) pendingStart = null
                    }
                    if (requestSerial == loopSerial && pendingStart == null) break
                }
            } finally {
                if (activeWorkerId == workerId) {
                    backgroundJob = null
                }
            }
        }
    }
}

/**
 * 记住一个 [ParallelMorphCoordinator]。
 *
 * @param captureBackdrop 宿主按排除集合录制一帧当前页面并冻结为快照；实现里必须保证
 *   「设置排除 → 等录制 → 取快照 → freezeSource → 恢复排除」在取消安全的作用域内完成
 */
@Composable
fun <T> rememberParallelMorphCoordinator(
    captureBackdrop: suspend (Set<Any>) -> TransitionLayerSnapshot?,
    onSessionRemoved: (ParallelMorphSession<T>) -> Unit = {},
): ParallelMorphCoordinator<T> {
    val scope = rememberCoroutineScope()
    val currentCapture = rememberUpdatedState(captureBackdrop)
    val currentRemoved = rememberUpdatedState(onSessionRemoved)
    return remember(scope) {
        ParallelMorphCoordinator(
            scope = scope,
            captureBackdrop = { exclude -> currentCapture.value(exclude) },
            onSessionRemoved = { session -> currentRemoved.value(session) },
        )
    }
}
