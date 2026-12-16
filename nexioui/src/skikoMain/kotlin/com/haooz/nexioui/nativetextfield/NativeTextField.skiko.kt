package com.haooz.nexioui.nativetextfield

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.haooz.nexioui.theme.NexioTheme
import kotlinx.coroutines.flow.collect

/**
 * skiko（JVM 桌面 / iOS / wasmJs）兜底实现。
 *
 * 与 Android actual 的对齐点：主题色光标与选中高亮、hint 颜色、默认 Medium 字重、
 * `textStyle.color` 未指定时回退 `onSurface`、IME Done。
 * 平台固有差异：没有系统长按菜单与原生选择手柄。
 *
 * 输入层走 [TextFieldState]；密码框用 [BasicSecureTextField]。
 */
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
    val themeColor = NexioTheme.colorScheme.primary
    val textColor = textStyle.color.takeIf { it.isSpecified }
        ?: NexioTheme.colorScheme.onSurface
    val hintColor = NexioTheme.colorScheme.onSurfaceVariantActions

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val lastRequestFocus = remember { mutableStateOf(requestFocus) }

    val state = rememberTextFieldState(value)
    val latestValue = rememberUpdatedState(value)
    val latestOnValueChange = rememberUpdatedState(onValueChange)

    // true 时聚焦；由 true 变为 false 视为关闭并清除焦点。
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
        } else if (lastRequestFocus.value) {
            focusManager.clearFocus()
        }
        lastRequestFocus.value = requestFocus
    }

    // 外部改值才回灌，输入引起的变化不回来，避免光标被顶到末尾。
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .collect { text -> if (text != latestValue.value) latestOnValueChange.value(text) }
    }

    val resolvedTextStyle = textStyle.copy(
        color = textColor,
        fontWeight = textStyle.fontWeight ?: FontWeight.Medium,
        textAlign = textAlign,
    )
    val resolvedKeyboardOptions = KeyboardOptions(
        keyboardType = keyboardOptions.keyboardType,
        // 调用方显式指定了搜索/发送等回车键时保留，只有默认时才按「完成」处理
        imeAction = if (onDone != null && keyboardOptions.imeAction == ImeAction.Default) {
            ImeAction.Done
        } else {
            keyboardOptions.imeAction
        },
    )
    val resolvedDecorator = TextFieldDecorator { innerTextField ->
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = when (textAlign) {
                TextAlign.Center -> Alignment.Center
                TextAlign.End, TextAlign.Right -> Alignment.CenterEnd
                else -> Alignment.CenterStart
            },
        ) {
            if (state.text.isEmpty() && hint.isNotEmpty()) {
                Text(
                    text = hint,
                    modifier = Modifier.fillMaxWidth(),
                    style = textStyle.copy(
                        color = hintColor,
                        fontWeight = textStyle.fontWeight ?: FontWeight.Medium,
                        textAlign = textAlign,
                    ),
                )
            }
            innerTextField()
        }
    }
    // 与 Android 的 InputFilter.LengthFilter 等价：输入侧截断
    val inputTransformation = if (maxLength >= Int.MAX_VALUE) {
        null
    } else {
        InputTransformation.maxLengthTrim(maxLength)
    }
    val fieldModifier = modifier
        .focusRequester(focusRequester)
        .onFocusChanged { onFocusChanged?.invoke(it.isFocused) }

    // 密码字段按输入类型判定，避免「聚焦明文 / 失焦掩码」时在 BasicSecureTextField 与
    // BasicTextField 之间切换重建，导致失焦后文本不显示。明文/掩码改用混淆模式切换。
    val isSecretField = password || keyboardOptions.keyboardType == KeyboardType.Password
    if (isSecretField) {
        BasicSecureTextField(
            state = state,
            modifier = fieldModifier,
            enabled = enabled,
            inputTransformation = inputTransformation,
            textStyle = resolvedTextStyle,
            keyboardOptions = resolvedKeyboardOptions,
            onKeyboardAction = onDone?.let { done -> KeyboardActionHandler { done() } },
            cursorBrush = SolidColor(themeColor),
            decorator = resolvedDecorator,
            // BasicSecureTextField 没有 lineLimits：密码框按单行处理（与 Android 的
            // PasswordTransformation 一致，桌面/移动端的密码框都不换行）。
            textObfuscationMode = if (password) TextObfuscationMode.Hidden else TextObfuscationMode.Visible,
        )
    } else {
        BasicTextField(
            state = state,
            modifier = fieldModifier,
            enabled = enabled,
            inputTransformation = inputTransformation,
            textStyle = resolvedTextStyle,
            keyboardOptions = resolvedKeyboardOptions,
            onKeyboardAction = onDone?.let { done -> KeyboardActionHandler { done() } },
            cursorBrush = SolidColor(themeColor),
            decorator = resolvedDecorator,
            lineLimits = singleLineLineLimits(singleLine, maxLines),
        )
    }
}

/** 单行走 [TextFieldLineLimits.SingleLine]，多行按 [maxLines] 封顶。 */
private fun singleLineLineLimits(singleLine: Boolean, maxLines: Int): TextFieldLineLimits =
    if (singleLine) {
        TextFieldLineLimits.SingleLine
    } else {
        TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines)
    }
