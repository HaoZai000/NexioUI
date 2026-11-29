pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\.HaoZai000.*") }
        }
    }
}

rootProject.name = "nexioui"
include(":nexioui")

// 本地有 SoftGlass 源码时走复合构建，否则回落到 JitPack 坐标。
val softglassSource = file("../softglass")
if (softglassSource.resolve("build.gradle.kts").exists()) {
    includeBuild(softglassSource) {
        dependencySubstitution {
            substitute(module("com.github.HaoZai000.SoftGlass:softglass")).using(project(":"))
        }
    }
}
