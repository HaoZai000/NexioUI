package com.haooz.nexioui.blurbottomsheet

import org.jetbrains.skia.RuntimeEffect
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 弹窗描边着色器的编译守卫。
 *
 * 着色器只在真机编译，语法错误不会在 Kotlin 编译期暴露；
 * 这里用 Skia 的运行时着色器编译器把同一份源码过一遍。
 */
class SheetRimShaderCompileTest {

    @Test
    fun rimShaderCompiles() {
        RuntimeEffect.makeForShader(SHEET_RIM_SHADER)
        for (required in listOf(
            "uniform float2 uSize",
            "uniform float2 uExt",
            "uniform float4 uBezA",
            "uniform float4 uBezB",
            "uniform float4 uEnds",
            "uniform float4 uArc",
            "g2CornerSd",
        )) {
            assertTrue(SHEET_RIM_SHADER.contains(required), "着色器缺少：$required")
        }
    }
}
