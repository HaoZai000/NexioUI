package com.haooz.nexioui.overscroll

// 浏览器里滚动由 DOM / 指针事件驱动，没有 Android 那套 overscroll 回弹，也不需要 nest 触感。
internal actual fun isOverScrollPlatformEnabled(): Boolean = false
