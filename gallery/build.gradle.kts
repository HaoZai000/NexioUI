import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// NexioUI 组件画廊：Compose Multiplatform 的 Web（Wasm）目标，把库里的真组件原样画在浏览器里。
// 产物：gallery/build/dist/wasmJs/productionExecutable（index.html + gallery.js + skiko.wasm）。

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

@OptIn(ExperimentalWasmDsl::class)
kotlin {
    wasmJs {
        browser {
            commonWebpackConfig {
                outputFileName = "gallery.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        wasmJsMain.dependencies {
            implementation(project(":nexioui"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            // 日历组件用 kotlinx-datetime 的 LocalDate，画廊要直接传值
            implementation(libs.kotlinx.datetime)
        }
    }
}
