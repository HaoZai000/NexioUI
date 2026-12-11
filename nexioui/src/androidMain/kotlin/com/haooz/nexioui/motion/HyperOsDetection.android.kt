package com.haooz.nexioui.motion

import android.os.Build

internal actual fun currentPlatformIsHyperOs(): Boolean {
    val family = listOf(Build.MANUFACTURER, Build.BRAND).map { it.orEmpty().lowercase() }
    if (family.none { it == "xiaomi" || it == "redmi" || it == "poco" }) return false
    if (readSystemProperty("ro.mi.os.version.name").isNotEmpty()) return true
    if (readSystemProperty("ro.mi.os.version.incremental").isNotEmpty()) return true
    // 兜底：HyperOS 的 build 串以 OS 开头（OS2.0.x），MIUI 是 V14.x
    return Build.VERSION.INCREMENTAL.orEmpty().startsWith("OS", ignoreCase = true) ||
        Build.DISPLAY.orEmpty().startsWith("OS", ignoreCase = true)
}

private fun readSystemProperty(key: String): String = runCatching {
    val clazz = Class.forName("android.os.SystemProperties")
    val get = clazz.getMethod("get", String::class.java)
    (get.invoke(null, key) as? String).orEmpty()
}.getOrDefault("")
