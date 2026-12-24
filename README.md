# NexioUI / SoftGlass Maven 仓库（iOS 变体）

`main` 分支是源码；这个 `maven-repo` 分支只放发布好的 Maven 制品，补上 JitPack 编不了的 iOS 变体（`iosArm64` / `iosSimulatorArm64`）。

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        maven("https://cdn.jsdelivr.net/gh/HaoZai000/NexioUI@maven-repo") {
            content {
                includeGroup("com.github.HaoZai000.NexioUI")
                includeGroup("com.github.HaoZai000.SoftGlass")
            }
        }
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\.HaoZai000.*") }
        }
        // 镜像不可用时改回：maven("https://raw.githubusercontent.com/HaoZai000/NexioUI/maven-repo")
        google()
        mavenCentral()
    }
}
```

坐标与 JitPack 一致：

- `com.github.HaoZai000.NexioUI:nexioui:0.1.16`（本仓库含全部变体：android / jvm / iosArm64 / iosSimulatorArm64）
- `com.github.HaoZai000.SoftGlass:softglass:0.1.12`（同上；NexioUI 的传递依赖直接命中这里）
