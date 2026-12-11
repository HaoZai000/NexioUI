package com.haooz.nexioui.motion

/**
 * 当前运行平台是否为小米 HyperOS。
 *
 * 只用于返回手势进度的设备特判（HyperOS 的系统手势进度推得又快又满），
 * 判断不到就按普通设备处理。
 */
internal expect fun currentPlatformIsHyperOs(): Boolean
