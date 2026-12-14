/**
 * TextView 与 Typeface 的高版本 API 兼容层（minSdk 26）。
 *
 * - 带 weight 的 `Typeface.create` 需要 API 28，低版本退化为传统粗细档位。
 * - `textCursorDrawable` / `textSelectHandle*` 需要 API 29，低版本跳过着色，
 *   保留系统默认光标与手柄。
 */
package com.haooz.nexioui.textfield

import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.widget.TextView

private val supportsWeightedTypeface: Boolean
    get() = Build.VERSION.SDK_INT >= 28

private val supportsTextDrawables: Boolean
    get() = Build.VERSION.SDK_INT >= 29

/**
 * 按 fontWeight(1..1000) 设置 [TextView.typeface]。
 *
 * [weight] 为 `null` 表示调用方没指定字重：此时**保持控件原有 typeface**（跟随系统字体与主题），
 * 一个字节都不改。不给默认档位是有原因的——`sans-serif` 主族在多数 ROM 上只有 400 一档真实字面
 * （HyperOS 上就是 Roboto-Regular，MiSans 只挂在 `lang="zh"` 的 fallback 上），
 * 强行要 500 只能取最接近的 400，个别机型还会合成加粗，数字看着比周围文字更糊。
 */
internal fun TextView.applyWeightedTypeface(base: Typeface?, weight: Int?) {
    if (weight == null) return
    typeface = if (supportsWeightedTypeface) {
        Typeface.create(base, weight, false)
    } else {
        Typeface.create(base, legacyStyleForWeight(weight))
    }
}

/** fontWeight(1..1000) → 传统 Typeface 粗细档位。 */
private fun legacyStyleForWeight(weight: Int): Int =
    if (weight >= 600) Typeface.BOLD else Typeface.NORMAL

/** 给系统光标与选择手柄统一着色（API 29+；低版本静默跳过）。 */
internal fun TextView.applySelectionHandlesTint(color: Int) {
    if (!supportsTextDrawables) return
    // 光标与手柄是系统内部 Drawable，个别 ROM 上 setTint 会抛；逐个兜住，一个失败不影响其余。
    ignoreFailure { textCursorDrawable?.setTint(color) }
    ignoreFailure { textSelectHandle?.setTint(color) }
    ignoreFailure { textSelectHandleLeft?.setTint(color) }
    ignoreFailure { textSelectHandleRight?.setTint(color) }
}

/** 只求别崩的调用：异常丢弃（与 App 侧同名工具同义，库内不引 :core）。 */
private inline fun ignoreFailure(block: () -> Unit) {
    try {
        block()
    } catch (_: Throwable) {
    }
}

/**
 * 挂回窗口时强制重排重绘。
 *
 * Compose 的 `AndroidViewHolder` 在节点摘下时 `removeAllViewsInLayout()`、挂回时再 `addView`；
 * 这段时间里 `onMeasure` 走的是「子 View 不在自己名下 → 直接按约束尺寸交差」的短路分支，
 * 原生 View 因此带着上一次的测量结果和显示列表回来 —— 文字还在，但不重排就不画，
 * 要等用户点一下触发一次布局才现形（列表滚出滚回、页面切走再回来都是这条路径）。
 * 在这里补一次 requestLayout + invalidate，让它一挂回就自己刷新。
 */
internal fun View.forceRelayoutOnAttach() {
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            // 挂回往往正处在布局过程中，此时直接 requestLayout 会被系统丢弃（还会打一条 warning），
            // 挪到下一帧再重排；invalidate 可以立刻生效，先把旧显示列表作废。
            v.invalidate()
            v.post { v.requestLayout() }
        }

        override fun onViewDetachedFromWindow(v: View) = Unit
    })
}
