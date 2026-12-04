package com.haooz.nexioui.topappbar

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 顶栏直接放进 `Scaffold`（`topBar` 非空）的页面，用它算列表的 `contentPadding.top`。
 *
 * 这里直接按「状态栏 + 当前顶栏高 + [gap]」算，内容恒定距顶栏底边 [gap]，折叠前后一致。
 */
@Composable
fun topBarContentTopPadding(
    scrollBehavior: SharedScrollBehavior?,
    gap: Dp = 8.dp,
): Dp {
    val statusBar = WindowInsets.systemBars
        .only(WindowInsetsSides.Top)
        .asPaddingValues()
        .calculateTopPadding()
    val barHeight = with(LocalDensity.current) { (scrollBehavior?.currentHeightPx ?: 0f).toDp() }
    return statusBar + barHeight + gap
}
