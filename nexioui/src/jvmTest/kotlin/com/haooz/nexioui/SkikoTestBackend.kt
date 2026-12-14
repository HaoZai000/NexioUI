package com.haooz.nexioui

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.registerSkikoComposeImplementation

/**
 * CMP 1.13 起图形后端改成由宿主显式注册（`application {}` / `ImageComposeScene` /
 * `runComposeUiTest` 里做的就是这件事）。纯 JVM 单测没有宿主，碰到 `Outline` / `ColorFilter`
 * 之类的平台类就会抛「No Compose UI graphics implementation is registered」，
 * 而且成不成功还取决于同 JVM 里别的用例有没有先注册过——顺序一变就随机红。
 *
 * 注册幂等（同一实例重复注册是 no-op），所以需要的用例开头调一次即可。
 */
@OptIn(InternalComposeUiApi::class)
internal fun ensureSkikoBackend() {
    registerSkikoComposeImplementation()
}
