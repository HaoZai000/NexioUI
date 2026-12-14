package com.haooz.nexioui.gallery

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document

/**
 * 组件画廊入口。Compose for Web（Wasm）把整个页面画在一块 canvas 上，
 * 所以这里的每个控件都是库里真实的组合函数，而不是截图或 DOM 复刻。
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(document.body!!) {
        GalleryApp()
    }
}
