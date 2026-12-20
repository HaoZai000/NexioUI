package com.haooz.nexioui.overlaydialog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.haooz.softglass.melt.GlassMeltGroup

/**
 * 弹层宿主里的一条弹窗。
 *
 * 内容用可变状态持有：`DialogLayout` 每次重组只刷新内容，注册 / 注销交给宿主列表负责，
 * 这样退场动画播完、调用方移除 `DialogLayout` 时宿主能干净地摘掉这一条。
 */
internal class NexioDialogEntry {
    var content: @Composable () -> Unit by mutableStateOf({})
}

/** 当前 [com.haooz.nexioui.scaffold.Scaffold] 自己的弹层列表（`renderInRootScaffold = false` 用）。 */
internal val LocalNexioDialogStates = staticCompositionLocalOf<SnapshotStateList<NexioDialogEntry>?> { null }

/** 最外层 Scaffold 的弹层列表；嵌套 Scaffold 会原样继承（`renderInRootScaffold = true` 用）。 */
internal val LocalNexioRootDialogStates = staticCompositionLocalOf<SnapshotStateList<NexioDialogEntry>?> { null }

/**
 * 单个对话框自己的弹层列表。
 * 由对话框自己在面板之后再画一遍 —— 不依赖宿主 Scaffold
 */
internal val LocalNexioDialogInnerStates = staticCompositionLocalOf<SnapshotStateList<NexioDialogEntry>?> { null }

/**
 * 当前对话框面板内容的采样层。
 */
val LocalNexioDialogContentBackdrop = androidx.compose.runtime.compositionLocalOf<com.haooz.softglass.backdrop.GlassBackdrop?> { null }

/** 就地绘制的弹层（无 Scaffold 宿主时 [DialogLayout] 的回退路径）可见性计数。 */
@Stable
class NexioInlineDialogPresence {
    internal var visibleCount by mutableIntStateOf(0)

    /** 子树里是否还有就地绘制的弹层处于可见（含退场动画进行中）状态。 */
    val hasVisibleDialogs: Boolean get() = visibleCount > 0
}

/** 提供 [NexioInlineDialogPresence] 的宿主作用域；不提供时就地弹层照常绘制，只是不上报。 */
val LocalNexioInlineDialogPresence = staticCompositionLocalOf<NexioInlineDialogPresence?> { null }

/** 对话框内的弹层宿主：空列表时不占位、不吃点击。 */
@Composable
internal fun NexioDialogInnerHost(states: SnapshotStateList<NexioDialogEntry>) {
    if (states.isEmpty()) return
    Box(modifier = Modifier.fillMaxSize()) {
        states.forEach { entry ->
            key(entry) {
                // 每个弹层独立融球组，避免弹窗/下拉里的玻璃控件与底下页面或其它弹层互融。
                GlassMeltGroup(modifier = Modifier.fillMaxSize()) { entry.content() }
            }
        }
    }
}

/**
 * 弹层宿主：由 [com.haooz.nexioui.scaffold.Scaffold] 的 `popupHost` 槽调用。
 *
 * 必须放在 Scaffold 内、且由 Scaffold 在底栏之后绘制 —— 底部弹窗 / 对话框要盖住底栏，
 * 靠的就是这一层，而不是页面内容里的 `zIndex`。
 */
@Composable
fun NexioPopupHost() {
    val states = LocalNexioDialogStates.current ?: return
    if (states.isEmpty()) return
    Box(modifier = Modifier.fillMaxSize()) {
        states.forEach { entry ->
            key(entry) {
                GlassMeltGroup(modifier = Modifier.fillMaxSize()) { entry.content() }
            }
        }
    }
}
