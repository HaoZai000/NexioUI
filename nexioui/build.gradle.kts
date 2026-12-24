// NexioUI：可复用的 Compose Multiplatform 控件库。
// 所有实现位于 commonMain，Android / JVM / iOS / 鸿蒙共用同一份源码。

group = "com.haooz.nexioui"
version = "0.1.17"

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    `maven-publish`
}

// JitPack 的 Linux 构建机无法编译 Kotlin/Native：-Pnexioui.ios=false 时只发布 android / jvm。
val buildIos = providers.gradleProperty("nexioui.ios").getOrElse("true").toBoolean()

kotlin {
    compilerOptions {
        // 库里有 expect/actual class（如 GlassShaderProgram 包装），Kotlin 仍标 Beta。
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    android {
        namespace = "com.haooz.nexioui"
        // Compose 1.13 的 AAR 元数据要求 compileSdk ≥ 37.1
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 26
        // commonTest 存在但不声明 host test，AGP 会告警。
        withHostTest {}
    }
    jvm()
    if (buildIos) {
        iosArm64()
        iosSimulatorArm64()
    }
    // Web（Wasm）：给 :gallery 组件画廊在浏览器里原生绘制用。
    val buildWasm = providers.gradleProperty("nexioui.wasm").getOrElse("true").toBoolean()
    if (buildWasm) {
        wasmJs {
            browser()
        }
    }

    sourceSets {
        // 桌面 / iOS 共用 Skiko 后端；Android 使用原生 Canvas。
        val skikoMain = create("skikoMain") {
            dependsOn(commonMain.get())
        }
        getByName("jvmMain").dependsOn(skikoMain)
        if (buildWasm) {
            getByName("wasmJsMain").dependsOn(skikoMain)
        }
        if (buildIos) {
            val iosMain = maybeCreate("iosMain").apply { dependsOn(commonMain.get()) }
            iosMain.dependsOn(skikoMain)
            getByName("iosArm64Main").dependsOn(iosMain)
            getByName("iosSimulatorArm64Main").dependsOn(iosMain)
        }

        commonMain.dependencies {
            api(libs.compose.foundation)
            api(libs.compose.ui)
            api(libs.compose.material3)
            api(libs.softglass)
            implementation(libs.navigationevent.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            // 显式坐标同样带全平台 skiko 二进制。
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
            // 手势 / 布局契约测试（runComposeUiTest）
            implementation(libs.compose.ui.test)
        }
    }
}

// JitPack 通过 maven-publish 产物发布：
// com.github.HaoZai000.NexioUI:nexioui:<tag>
publishing {
    publications.withType<org.gradle.api.publish.maven.MavenPublication>().configureEach {
        pom {
            name.set("NexioUI")
            description.set("可复用的 Compose Multiplatform 控件库，Android / JVM / iOS 共用一套源码。")
            url.set("https://github.com/HaoZai000/NexioUI")
            licenses {
                license {
                    name.set("The Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                }
            }
            developers {
                developer {
                    id.set("HaoZai000")
                    name.set("HaoZai000")
                }
            }
            scm {
                connection.set("scm:git:https://github.com/HaoZai000/NexioUI.git")
                developerConnection.set("scm:git:ssh://git@github.com/HaoZai000/NexioUI.git")
                url.set("https://github.com/HaoZai000/NexioUI")
            }
        }
    }
}

// skiko 用 System.load 加载本地库；JDK 24+ 不带这个开关会打 restricted method 警告。
tasks.withType<Test>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
