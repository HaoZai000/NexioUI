/** 输入框的 skiko 实现（JVM 桌面 / iOS）：BasicTextField + 共享外壳。 */
package com.haooz.nexioui.textfield

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.shape.continuousBackground
import com.haooz.softglass.shape.continuousBorder
import kotlinx.coroutines.flow.collect

private enum class LabelAnimState { Hidden, Placeholder, Normal, Floating }

/**
 * 行数上限换算：单行走 [TextFieldLineLimits.SingleLine]，多行按调用方给的 min/max 行。
 */
private fun lineLimitsOf(singleLine: Boolean, maxLines: Int, minLines: Int): TextFieldLineLimits =
    if (singleLine) {
        TextFieldLineLimits.SingleLine
    } else {
        TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines)
    }

/** 未设上限（[Int.MAX_VALUE]）时不挂过滤器，省掉每次输入的缓冲复制。 */
private fun Int.trimTransformation(): InputTransformation? =
    if (this >= Int.MAX_VALUE) null else InputTransformation.maxLengthTrim(this)

@Composable
actual fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    insideMargin: DpSize,
    cornerRadius: Dp,
    label: String,
    useLabelAsPlaceholder: Boolean,
    enabled: Boolean,
    readOnly: Boolean,
    textStyle: TextStyle,
    leadingIcon: @Composable (() -> Unit)?,
    trailingIcon: @Composable (() -> Unit)?,
    singleLine: Boolean,
    maxLines: Int,
    minLines: Int,
    maxLength: Int,
    requestFocus: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val isFocused = remember { mutableStateOf(false) }
    val lastRequestFocus = remember { mutableStateOf(requestFocus) }

    // 对外仍是受控组件（value + onValueChange），内部走 TextFieldState。
    val state = rememberTextFieldState(value)
    val latestValue = rememberUpdatedState(value)
    val latestOnValueChange = rememberUpdatedState(onValueChange)

    // true 时聚焦（键盘随焦点由平台输入法管理）；由 true 变为 false 视为关闭并清除焦点。
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
        } else if (lastRequestFocus.value) {
            focusManager.clearFocus()
        }
        lastRequestFocus.value = requestFocus
    }
    DisposableEffect(Unit) {
        onDispose { focusManager.clearFocus() }
    }

    // 外部改值（清空、程序设值）才回灌；由输入引起的变化不回灌，否则光标会被顶到末尾。
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    // 输入 → 回调。快照流只在 text 变化时发射，选区移动不会把父层状态拖起来。
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .collect { text -> if (text != latestValue.value) latestOnValueChange.value(text) }
    }

    val themeColor = NexioTheme.colorScheme.primary
    val baseTextColor = textStyle.color.takeIf { it.isSpecified }
        ?: NexioTheme.colorScheme.onSurface
    val textColor = baseTextColor
    val hintColor = NexioTheme.colorScheme.onSurfaceVariantActions

    TextFieldShell(
        text = state.text.toString(),
        modifier = modifier,
        insideMargin = insideMargin,
        cornerRadius = cornerRadius,
        label = label,
        useLabelAsPlaceholder = useLabelAsPlaceholder,
        enabled = enabled,
        isFocused = isFocused.value,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
    ) {
        BasicTextField(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused.value = it.isFocused },
            enabled = enabled,
            readOnly = readOnly,
            // 与 Android 的 InputFilter.LengthFilter 等价：超长部分截掉，而不是整次输入作废。
            inputTransformation = maxLength.trimTransformation(),
            textStyle = textStyle.copy(
                color = textColor,
                fontWeight = textStyle.fontWeight ?: FontWeight.Medium,
            ),
            cursorBrush = SolidColor(themeColor),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            lineLimits = lineLimitsOf(singleLine, maxLines, minLines),
            decorator = TextFieldDecorator { innerTextField ->
                Box(contentAlignment = Alignment.TopStart) {
                    if (state.text.isEmpty() && useLabelAsPlaceholder && label.isNotEmpty()) {
                        NexioText(
                            text = label,
                            style = textStyle.copy(
                                color = hintColor,
                                fontWeight = textStyle.fontWeight ?: FontWeight.Medium,
                            ),
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

@Composable
actual fun TextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier,
    insideMargin: DpSize,
    cornerRadius: Dp,
    label: String,
    useLabelAsPlaceholder: Boolean,
    enabled: Boolean,
    readOnly: Boolean,
    textStyle: TextStyle,
    leadingIcon: @Composable (() -> Unit)?,
    trailingIcon: @Composable (() -> Unit)?,
    singleLine: Boolean,
    maxLines: Int,
    minLines: Int,
    requestFocus: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val isFocused = remember { mutableStateOf(false) }
    val lastRequestFocus = remember { mutableStateOf(requestFocus) }

    val state = rememberTextFieldState(value.text, value.selection)
    val latestValue = rememberUpdatedState(value)
    val latestOnValueChange = rememberUpdatedState(onValueChange)
    // 自己发出去的值别再回灌：父层慢一帧时回灌会把光标拽回改动之前的位置。
    val lastEmitted = remember { mutableStateOf<TextFieldValue?>(null) }

    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
        } else if (lastRequestFocus.value) {
            focusManager.clearFocus()
        }
        lastRequestFocus.value = requestFocus
    }
    DisposableEffect(Unit) {
        onDispose { focusManager.clearFocus() }
    }

    LaunchedEffect(value) {
        if (lastEmitted.value == value) return@LaunchedEffect
        if (state.text.toString() == value.text && state.selection == value.selection) {
            return@LaunchedEffect
        }
        state.edit {
            replace(0, length, value.text)
            selection = TextRange(
                value.selection.start.coerceIn(0, length),
                value.selection.end.coerceIn(0, length),
            )
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { TextFieldValue(state.text.toString(), state.selection) }
            .collect { tv ->
                lastEmitted.value = tv
                val current = latestValue.value
                if (tv.text != current.text || tv.selection != current.selection) {
                    latestOnValueChange.value(tv)
                }
            }
    }

    val themeColor = NexioTheme.colorScheme.primary
    val baseTextColor = textStyle.color.takeIf { it.isSpecified }
        ?: NexioTheme.colorScheme.onSurface
    val textColor = baseTextColor
    val hintColor = NexioTheme.colorScheme.onSurfaceVariantActions

    TextFieldShell(
        text = state.text.toString(),
        modifier = modifier,
        insideMargin = insideMargin,
        cornerRadius = cornerRadius,
        label = label,
        useLabelAsPlaceholder = useLabelAsPlaceholder,
        enabled = enabled,
        isFocused = isFocused.value,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
    ) {
        BasicTextField(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused.value = it.isFocused },
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle.copy(
                color = textColor,
                fontWeight = textStyle.fontWeight ?: FontWeight.Medium,
            ),
            cursorBrush = SolidColor(themeColor),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            lineLimits = lineLimitsOf(singleLine, maxLines, minLines),
            decorator = TextFieldDecorator { innerTextField ->
                // 占位符贴顶，与 Android 原生 hint 位置一致
                Box(contentAlignment = Alignment.TopStart) {
                    if (state.text.isEmpty() && useLabelAsPlaceholder && label.isNotEmpty()) {
                        NexioText(
                            text = label,
                            style = textStyle.copy(
                                color = hintColor,
                                fontWeight = textStyle.fontWeight ?: FontWeight.Medium,
                            ),
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

/**
 * 共享外壳：连续圆角背景 + 聚焦主色描边动画 + 浮动标签 + 前后图标。
 * 标签状态机与布局结构与 Android 实现保持一致，仅输入区由调用方提供。
 */
@Composable
private fun TextFieldShell(
    text: String,
    modifier: Modifier,
    insideMargin: DpSize,
    cornerRadius: Dp,
    label: String,
    useLabelAsPlaceholder: Boolean,
    enabled: Boolean,
    isFocused: Boolean,
    leadingIcon: @Composable (() -> Unit)?,
    trailingIcon: @Composable (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val themeColor = NexioTheme.colorScheme.primary
    // 对话框内面板本身已偏亮/偏暗，沿用 secondaryContainer 会糊成一片，改用半透明叠加色。
    val backgroundColor = if (LocalNexioTextFieldInDialog.current) {
        if (NexioTheme.isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.06f)
    } else {
        NexioTheme.colorScheme.secondaryContainer
    }
    val labelColor = NexioTheme.colorScheme.onSurfaceVariantActions

    val labelState = remember(text, label, useLabelAsPlaceholder) {
        when {
            label.isEmpty() -> LabelAnimState.Hidden
            useLabelAsPlaceholder && text.isNotEmpty() -> LabelAnimState.Placeholder
            text.isNotEmpty() -> LabelAnimState.Floating
            else -> LabelAnimState.Normal
        }
    }

    val borderColor by animateColorAsState(if (isFocused) themeColor else Color.Transparent)
    val borderWidth by animateDpAsState(if (isFocused) 2.dp else 0.dp)

    val labelAnim by animateDpAsState(
        when (labelState) {
            LabelAnimState.Floating -> -insideMargin.height / 2
            LabelAnimState.Placeholder, LabelAnimState.Normal -> 0.dp
            LabelAnimState.Hidden -> 0.dp
        },
    )
    val labelFontSize by animateDpAsState(
        when (labelState) {
            LabelAnimState.Floating -> 10.dp
            else -> 17.dp
        },
    )

    Box(
        modifier = modifier
            .continuousBackground(color = backgroundColor, cornerRadius = cornerRadius)
            .continuousBorder(width = borderWidth, color = borderColor, cornerRadius = cornerRadius),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leadingIcon?.invoke()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(
                        start = insideMargin.width,
                        end = insideMargin.width,
                        top = insideMargin.height,
                        bottom = insideMargin.height,
                    ),
                contentAlignment = Alignment.TopStart,
            ) {
                if (labelState == LabelAnimState.Floating ||
                    (labelState == LabelAnimState.Normal && !useLabelAsPlaceholder)
                ) {
                    NexioText(
                        text = label,
                        fontSize = labelFontSize.value.sp,
                        color = labelColor,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.offset { IntOffset(0, labelAnim.roundToPx()) },
                        textAlign = TextAlign.Start,
                    )
                }
                Box(
                    modifier = Modifier.offset(
                        y = if (labelState == LabelAnimState.Floating) insideMargin.height / 2 else 0.dp,
                    ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    content()
                }
            }
            trailingIcon?.invoke()
        }
    }
}
