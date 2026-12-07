package com.haooz.nexioui.nativetextfield

import android.content.Context
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import com.haooz.nexioui.textfield.applySelectionHandlesTint
import com.haooz.nexioui.textfield.applyWeightedTypeface
import com.haooz.nexioui.textfield.forceRelayoutOnAttach
import com.haooz.nexioui.theme.NexioTheme
import kotlinx.coroutines.delay

/** 原生 `EditText` 包装；使用系统长按菜单与原生选择手柄。 */
@Composable
actual fun NativeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    hint: String,
    textStyle: TextStyle,
    singleLine: Boolean,
    maxLines: Int,
    maxLength: Int,
    textAlign: TextAlign,
    enabled: Boolean,
    requestFocus: Boolean,
    keyboardOptions: KeyboardOptions,
    password: Boolean,
    onFocusChanged: ((Boolean) -> Unit)?,
    onDone: (() -> Unit)?,
) {
    val textColor = textStyle.color.takeIf { it != Color.Unspecified }
        ?: NexioTheme.colorScheme.onSurface
    val hintColor = NexioTheme.colorScheme.onSurfaceVariantActions
    val themeColor = NexioTheme.colorScheme.primary

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val view = LocalView.current
    val editTextHolder = remember { mutableStateOf<EditText?>(null) }
    val lastRequestFocus = remember { mutableStateOf(requestFocus) }
    val currentOnFocusChanged by rememberUpdatedState(onFocusChanged)
    val currentOnDone by rememberUpdatedState(onDone)

    // requestFocus 变为 true 时聚焦并在 EditText 就绪后弹出键盘；
    // 由 true 变为 false 时视为容器关闭，收起键盘并清除焦点。
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
            delay(150)
            editTextHolder.value?.let { editText ->
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                // SHOW_IMPLICIT 在 API 36 弃用：0 即「无附加标志」，行为与原来一致
                imm.showSoftInput(editText, 0)
            }
        } else if (lastRequestFocus.value) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(view.windowToken, 0)
            focusManager.clearFocus()
        }
        lastRequestFocus.value = requestFocus
    }

    // 组件移除（收起浮层 / 离开页面）时收起键盘并清除焦点，
    // 否则原生 EditText 被移除后输入法仍会停在屏幕上。
    DisposableEffect(Unit) {
        onDispose {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val token = editTextHolder.value?.windowToken ?: view.windowToken
            imm.hideSoftInputFromWindow(token, 0)
            focusManager.clearFocus()
        }
    }

    val textWatcher = remember(onValueChange) {
        object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                s?.toString()?.let { onValueChange(it) }
            }
        }
    }

    AndroidView(
        factory = { context ->
            EditText(context).apply {
                setText(value)
                this.hint = hint
                this.isSingleLine = singleLine
                this.maxLines = maxLines
                setTextColor(textColor.toArgb())
                setHintTextColor(hintColor.toArgb())
                textSize = textStyle.fontSize.value

                // 未指定字重时取 Medium，与 skiko 兜底实现保持一致
                val weight = textStyle.fontWeight?.weight ?: FontWeight.Medium.weight
                applyWeightedTypeface(typeface, weight)

                // 多行必须带 MULTI_LINE 标志，否则输入法只给「完成」不换行
                val baseType = when (keyboardOptions.keyboardType) {
                    KeyboardType.Uri ->
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                    KeyboardType.Email ->
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                    KeyboardType.Password ->
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    KeyboardType.Number -> InputType.TYPE_CLASS_NUMBER
                    KeyboardType.Phone -> InputType.TYPE_CLASS_PHONE
                    KeyboardType.Decimal ->
                        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    else -> InputType.TYPE_CLASS_TEXT
                }
                inputType = if (singleLine) {
                    baseType
                } else {
                    baseType or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                }
                if (password) {
                    transformationMethod = PasswordTransformationMethod.getInstance()
                }
                imeOptions = keyboardOptions.toImeOptions(singleLine)

                textAlignment = textAlign.toEditTextAlignment()

                if (maxLength < Int.MAX_VALUE) {
                    filters = arrayOf(InputFilter.LengthFilter(maxLength))
                }

                // 声明了 editor action 就必须自己收尾：不挂监听时按键系统什么都不做。
                setOnEditorActionListener { v, actionId, _ ->
                    val isDoneAction = actionId == EditorInfo.IME_ACTION_DONE ||
                        actionId == EditorInfo.IME_ACTION_GO ||
                        actionId == EditorInfo.IME_ACTION_SEARCH ||
                        actionId == EditorInfo.IME_ACTION_SEND
                    if (!isDoneAction) {
                        false
                    } else {
                        val done = currentOnDone
                        if (done != null) {
                            done()
                        } else if (singleLine) {
                            v.finishEditing()
                        }
                        true
                    }
                }

                setOnFocusChangeListener { _, focused ->
                    currentOnFocusChanged?.invoke(focused)
                }

                background = null
                setPadding(0, 0, 0, 0)

                applySelectionHandlesTint(themeColor.toArgb())
                highlightColor = themeColor.copy(alpha = 0.2f).toArgb()

                addTextChangedListener(textWatcher)

                // 列表滚出滚回 / 页面切走再回来时，原生 View 会被摘下再挂回，挂回后要自己刷新
                forceRelayoutOnAttach()

                editTextHolder.value = this
            }
        },
        update = { editText ->
            if (editText.text.toString() != value) {
                editText.removeTextChangedListener(textWatcher)
                editText.setText(value)
                editText.setSelection(editText.text.length)
                editText.addTextChangedListener(textWatcher)
            }
            editText.isEnabled = enabled
            // 配色必须在 update 里重设：原生 View 只在 factory 里刷一次的话，
            // 切深浅色后要等控件被销毁重建（离开页面再回来）才跟得上。
            // TextView 的 setTextColor / setHintTextColor 内部会比对旧值，同色不会重复触发重排。
            editText.setTextColor(textColor.toArgb())
            editText.setHintTextColor(hintColor.toArgb())
            editText.highlightColor = themeColor.copy(alpha = 0.2f).toArgb()
            editText.imeOptions = keyboardOptions.toImeOptions(singleLine)
            if (editText.textSize != textStyle.fontSize.value) {
                editText.textSize = textStyle.fontSize.value
            }
            if (editText.hint?.toString() != hint) {
                editText.hint = hint
            }
            val alignment = textAlign.toEditTextAlignment()
            if (editText.textAlignment != alignment) {
                editText.textAlignment = alignment
            }
            // 掩码随焦点切换：聚焦显示明文、失焦恢复掩码
            val transformation = if (password) {
                PasswordTransformationMethod.getInstance()
            } else {
                null
            }
            if (editText.transformationMethod !== transformation) {
                // setTransformationMethod 内部会重设文本，先存光标再还原
                val start = editText.selectionStart
                val end = editText.selectionEnd
                editText.transformationMethod = transformation
                if (start >= 0 && end >= 0) {
                    val length = editText.length()
                    editText.setSelection(
                        start.coerceAtMost(length),
                        end.coerceAtMost(length),
                    )
                }
            }
        },
        modifier = modifier.focusRequester(focusRequester),
    )
}

/** 把 Compose 的 [ImeAction] 映射成 Android 的 editor action。 */
private fun KeyboardOptions.toImeOptions(singleLine: Boolean): Int = when (imeAction) {
    ImeAction.Go -> EditorInfo.IME_ACTION_GO
    ImeAction.Search -> EditorInfo.IME_ACTION_SEARCH
    ImeAction.Send -> EditorInfo.IME_ACTION_SEND
    ImeAction.Next -> EditorInfo.IME_ACTION_NEXT
    ImeAction.Previous -> EditorInfo.IME_ACTION_PREVIOUS
    ImeAction.Done -> EditorInfo.IME_ACTION_DONE
    ImeAction.None -> EditorInfo.IME_ACTION_NONE
    else -> if (singleLine) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NONE
}

/** 单行输入框「完成」：失焦并收起键盘。 */
private fun View.finishEditing() {
    clearFocus()
    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
        ?.hideSoftInputFromWindow(windowToken, 0)
}

/** Compose 的 [TextAlign] → 原生 `TextView` 的 alignment 常量。 */
private fun TextAlign.toEditTextAlignment(): Int = when (this) {
    TextAlign.Center -> EditText.TEXT_ALIGNMENT_CENTER
    TextAlign.End, TextAlign.Right -> EditText.TEXT_ALIGNMENT_VIEW_END
    else -> EditText.TEXT_ALIGNMENT_VIEW_START
}
