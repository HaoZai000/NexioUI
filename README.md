# NexioUI

可复用的 Compose Multiplatform 控件库，面向 HyperOS / COUI 风格的手机与平板界面。

> 当前版本为 `0.2.6`，依赖 SoftGlass `0.1.16`。升级前请留意 [CHANGELOG](CHANGELOG.md)。
>
> 用 AI 生成界面代码时，先让它读 [AGENT.md](AGENT.md)：那是按「每个组件怎么调、有哪些红线」写的操作手册。

## 特点

- **一套 API 多端**：控件 API 全部定义在 `commonMain`；平台差异收敛成 12 组 `expect` / `actual`，`jvmMain` 与 `iosMain` 共用 `skikoMain`，Android 走原生 Canvas / `RuntimeShader`。`wasmJs` 目标同样挂在 `skikoMain` 上，编出来的就是浏览器里直接绘制的那套组件（[组件画廊](#组件画廊) 用的就是它）；鸿蒙不发独立制品，由下游 `ohos/` 工程直接编本仓库源码（`commonMain` + `skikoMain`）。
- **HyperOS 风格控件**：卡片、按钮、开关、滑块、分段控件、搜索栏、数字选择器、日期区间日历、偏好设置项、顶栏 / 底栏、底部弹窗、对话框等。
- **液态玻璃材质**：基于 [SoftGlass](https://github.com/HaoZai000/SoftGlass) 的采样与着色器，四档材质由 `NexioMaterial.level` 统一切换。
- **圆角一律 G2**：所有圆角（卡片、按钮、弹层、屏幕物理圆角、自绘 Path）都走 SoftGlass 的 G2 连续圆角（`Continuity.Default`），曲率连续，不用 `RoundedCornerShape` / `CircleShape` 的圆弧近似。
- **统一按压反馈**：一套 COUI 光照 shader 做按压高光（Android `RuntimeShader`、桌面 / iOS Skiko `RuntimeEffect`），叠加整块淡色指示器，不使用 Material 水波纹。
- **滚动与动效**：弹簧回弹 overscroll、`scrollEdge` 滚动边缘状态、滚动触感、页面栈转场（`navstack`，含视差与玻璃采样信号）、共享元素形变、曲线续接、弧形弯折、水波纹、背景特效。

## 支持平台

| 平台 | 目标 | 要求 |
| --- | --- | --- |
| Android | `android` | minSdk 26；本库以 compileSdk 37 构建 |
| Desktop | `jvm` | 构建用 JDK 17 |
| iOS | `iosArm64` / `iosSimulatorArm64` | iOS 15（Kotlin/Native 默认最低版本，本库未覆盖） |
| Web | `wasmJs` | 浏览器支持 Wasm 即可；ES module + Skiko 渲染，文本不用另配字体 |

依赖（按仓库当前源码）：Compose Multiplatform `1.13.0`、Kotlin `2.5.0`、SoftGlass `0.1.16`、AGP `9.5.3`、Gradle `9.9.3`。制品按 CMP `1.13.0` 构建。

下游 Android 工程的 `compileSdk` 必须 **≥ 37.1**：发布出来的 `nexioui-android` AAR 里 `minCompileSdk=37.1`（SoftGlass 同样如此），低于这个值会在依赖校验阶段直接报错，和在不在本仓库里无关。

## 组件画廊

在线地址：<https://haozai000.github.io/NexioUI/>（push 到 `main` 后由 `.github/workflows/gallery.yml` 自动构建发布）。

一页摆开九段：材质与玻璃 / 容器与骨架 / 文本 / 按钮 / 选择与输入 / 表单与偏好 / 进度 / 浮层 / 导航。**没有一张截图，也不是用 CSS 复刻**——每个控件都是 `:nexioui` 的 wasmJs 产物，由 Compose 在浏览器里现场绘制：柔光折射、G2 连续圆角、按压光照都来自真组件，页首切四档材质或深浅色，整页立刻跟着变。

```bash
./gradlew :gallery:wasmJsBrowserDistribution
# 产物：gallery/build/dist/wasmJs/productionExecutable/（index.html + gallery.js + skiko.wasm）
# 本地看：cd 到该目录后 python3 -m http.server 8099
```

- 源码在 `gallery/src/wasmJsMain/kotlin/com/haooz/nexioui/gallery/`：`GalleryApp.kt`（骨架 / 墙纸 / 纸张 / 侧栏）、`Chrome.kt`（页首、展位、代码块）、`Sections.kt`（九段控件）。
- 玻璃成立的前提是分层：墙纸与纸张画在 `Modifier.layerBackdrop` 的录制层里，玻璃控件挂在录制层**之外**去采样它，并用 `recordKey` 控制是否重录（写法见 AGENT.md §2.5.2）。
- 首次构建会由 Kotlin 插件下载 Node 与 Binaryen；`gradle.properties` 里设了 `kotlin.js.yarn=false` 走 npm，`settings.gradle.kts` 里配了 Node.js / Yarn / Binaryen 三个 Ivy 仓库，所以 `repositoriesMode` 从 `FAIL_ON_PROJECT_REPOS` 放宽成了 `PREFER_SETTINGS`。

## 安装

`0.2.6` 可使用本仓库的 [Maven 分支](https://github.com/HaoZai000/NexioUI/tree/maven-repo)。其中包含 Android、JVM、iOS 和对应的 SoftGlass 制品。若项目已配置 JitPack，请把以下仓库放在它前面。

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://raw.githubusercontent.com/HaoZai000/NexioUI/maven-repo") {
            content {
                includeGroup("com.github.HaoZai000.NexioUI")
                includeGroup("com.github.HaoZai000.SoftGlass")
            }
        }
    }
}
```

```kotlin
// build.gradle.kts
dependencies {
    implementation("com.github.HaoZai000.NexioUI:nexioui:0.2.6")
}
```

- 本库 `api` 暴露 `compose.foundation`、`compose.ui`、`compose.material3` 与 `softglass`，下游不用再单独声明；`kotlinx-coroutines`、`kotlinx-datetime`、`navigationevent-compose` 是 `implementation`，不传递。
- 坐标是「仓库 + 模块」两级。`com.github.HaoZai000.NexioUI`（不带模块）只有聚合 POM，缺 KMP 变体元数据，KMP 工程会卡在变体匹配。
- **JitPack 只产出 Android / JVM**：构建机是 Linux，`jitpack.yml` 用 `-Pnexioui.ios=false` 关掉 Kotlin/Native。iOS 可直接使用上面的 Maven 分支。

## 快速开始

```kotlin
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import com.haooz.nexioui.button.Button
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.scaffold.Scaffold
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme

@Composable
fun App() {
    NexioTheme(isDark = isSystemInDarkTheme()) {
        Scaffold { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                Card {
                    NexioText("NexioUI")
                }
                Button(onClick = { /* ... */ }) {
                    NexioText("确定")
                }
            }
        }
    }
}
```

`NexioTheme` 一并下发语义色板、文字样式、`LocalIndication`（整块淡色按压指示器）与 `LocalOverscrollFactory`（弹簧回弹），所以子控件不需要各自再包一层：

```kotlin
NexioTheme.colorScheme.primary
NexioTheme.colorScheme.surfaceContainerHighest   // 共 41 个语义槽位
NexioTheme.textStyles.body1                      // main / paragraph / body / title / footnote…
NexioTheme.isDark
NexioTheme.isDynamicColor
```

`Scaffold` 同时也是弹层宿主：`popupHost` 槽默认就是 `NexioPopupHost()`，对话框、底部弹窗、下拉菜单都注册到它下发的那份弹层列表里，按注册顺序叠在底栏之后。**没有 `Scaffold` 祖先时行为不一样**：对话框与底部弹窗退化成内联 `Box(fillMaxSize().zIndex(1f))`（能显示，但盖不住底栏、会被父布局裁剪）；下拉菜单则直接不出现（取不到列表就 `return`）。

## 液态玻璃怎么接

玻璃组件（`TextButton`、`IconButton`、`SegmentedControl`、`BottomBar`、`ProgressiveBlurTopBar`、`MorphDropdownMenu`…）都要一个 `GlassBackdrop` 采样源。最简做法是先录一层页面内容，再把它交给玻璃组件：

```kotlin
@Composable
fun Page() {
    val backdrop = rememberLayerBackdrop()

    Box(Modifier.fillMaxSize()) {
        // 录制层：只包要被采样的内容
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop),
        ) {
            Content()
        }

        // 玻璃必须画在录制层之外，否则会采样到「上一帧的自己」
        TextButton(text = "确定", onClick = { /* ... */ }, backdrop = backdrop)
    }
}
```

按钮、底栏和搜索框按材质档选择绘制方式。玻璃档在融球 shader 中混合按压高光与表面颜色，`glassShadow` 按并集轮廓扣除投影。无材质档通过 `solidMeltSurface` 连接相邻的实色控件，可保留不同的底色，不录制或采样背景。两类表面共用 `GlassMeltGroup` 的触发范围（默认间隙小于 8dp），分别寻找同类邻居。

三条必须守住的约束：

1. **录制层与玻璃互为兄弟。** 玻璃节点可以是录制层的兄弟、或更外层，但不能是它的子孙。子孙就是自采样：不崩，但画面是自反馈的糊团。
2. **动态背景需要明确的重录条件。** `layerBackdrop(backdrop)` 首次绘制、尺寸或修饰符参数变化时会录制。默认 `recordKey = null`。滚动和动画可更新 `recordKey` 或通过 `mustRecord` 请求重录。无法用两者描述的内容用 `alwaysRecord = true` 在每次绘制时重录。`BlurBottomSheet` 的 `contentRecordKey` / `contentMustRecord` 同理。
3. **采样精度可降。** `rememberLayerBackdrop(recordScale = 0.5f)` 把录制纹理按比例缩小，省内存、牺牲锐度，取值范围 `0.1–1`。

重录后玻璃会自动重新采样（`LayerBackdrop.contentVersion` 是快照状态，采样节点在绘制期读它），所以不用手动刷新——前提是重录确实发生了。

### 圆角只有一个来源：G2

两库分工是「SoftGlass 出像素、NexioUI 出控件」：采样层、圆角几何、模糊与折射都来自 SoftGlass，NexioUI 只是把 `ContinuousRoundedRectangle` 之类的形状包进各控件。所以自己加容器时也要用同一套形状，不要退回 Compose 的圆弧近似：

```kotlin
import com.haooz.softglass.shape.*

Modifier.continuousClip(20.dp)                        // 裁剪
Modifier.continuousSurface(color, 20.dp)              // 裁剪 + 填充
Modifier.continuousBackground(color, 20.dp)            // 只填充，不裁子节点
Modifier.continuousBorder(1.dp, color, 20.dp)          // G2 描边：宽、色、半径
ContinuousCapsule()                                    // 胶囊；1:1 时即正圆
```

- `RoundedCornerShape`、`CircleShape`、`drawRoundRect`、手写 `Path.addRoundRect` 都不要用：G2 的角是「肩部贝塞尔 → 圆弧 → 肩部贝塞尔」，原生圆角是四分之一圆，混用会在边界看得出错位。
- 玻璃的 Path 裁剪和 shader 距离场必须传同一个半径与尺寸，否则边界会露一圈 1px 亮边；`Modifier.softGlass` 的场固定按 `Continuity.Default` 求，自定义 `Continuity` 只在 Path / 裁剪侧生效。
- 屏幕物理圆角走 `ScreenCornerRadiiPx.toShape(density)`，它内部就是 `ContinuousRoundedRectangle`；自绘时用 `Path.addScreenCornerRect(...)` 而不是 `addRoundRect`。
- 边界：只要圆角是能看见、能被复用的形状（组件外形、裁剪、玻璃 Path、屏幕物理圆角）就必须 G2；进度条轨道、阴影与模糊偏移路径是一次性绘制图元，库内部仍按 `drawRoundRect` 画，业务代码不要照抄那一层。

### 材质档位

```kotlin
NexioMaterial.level = NexioMaterialLevel.Liquid
```

| 档 | 口径 |
| --- | --- |
| `Soft`（默认） | 柔光玻璃：折射 + 方向光全开，模糊 6 / 面板 12 / 对话框 16 / 底弹层 24 |
| `Liquid` | 液态玻璃：折射换液态位移场、调色走清透口径，模糊压低到 4 / 8 / 12 / 20 |
| `Frosted` | 清透磨砂：关折射与边光，底色不降 alpha（drop = 0），模糊照旧 |
| `None` | 关闭玻璃采样和模糊，按钮等控件使用 G2 实色表面，实色融球和按压反馈仍然有效 |

无材质融球与玻璃共用 `GlassMeltGroup` 的间隙和隔离规则，实色只与实色连接。单独使用 `Modifier.solidMeltSurface` 无需传入背景。若要让一组控件保持独立，外层使用 `GlassMeltGroup(config = GlassMeltConfig(enabled = false))`。

四个模糊半径分别由 `NexioMaterial.glassBlurDp()` / `glassPanelBlurDp()` / `glassDialogBlurDp()` / `glassSheetBlurDp()` 读取，数值只在 SoftGlass 的 `GlassTuning` 里维护，调用点不要自己写 dp。

`NexioMaterial` 是**全局可变单例**（`var level` 是 `mutableStateOf`），不是 CompositionLocal：控件在组合 / 绘制期读它，设置页改一次就全站生效，但无法按页面或按弹层覆盖。`NexioMaterial.chromeGlassStyle(base, isDark, fill, tone)` 是玻璃样式的统一出口，`Liquid` 档的 `liquidRefraction` 与 `liquidClear()` 已在里面处理，`Frosted` / `None` 会把 `refractionScale` 归零并关掉 `edgeHighlight`。

## 组件概览

| 分类 | 包 | 内容 |
| --- | --- | --- |
| 主题与材质 | `theme` `material` `color` | 色板、文字样式、四档材质、HSV 工具 |
| 反馈 | `indication` `pressfeedback` `interaction` `scrollhaptic` | 淡色指示器、按压下沉、按压高光、滚动触感 |
| 滚动 | `overscroll` `scrolledge` `topappbar` | 弹簧回弹、滚动边缘状态、`SharedScrollBehavior` |
| 布局与容器 | `scaffold` `surface` `card` `cardexpand` `divider` `smalltitle` `text` `basiccomponent` | 脚手架、卡片、可展开卡片、分隔线、小标题、文本、设置行基元 |
| 顶栏 / 底栏 | `topappbar` `progressiveblurtopbar` `topbarmaterial` `bottombar` `tabletnav` | 折叠顶栏、渐进模糊顶栏、顶栏材质状态、底栏、平板导航 |
| 按钮与选择 | `button` `textbutton` `iconbutton` `checkbox` `switch` `slider` `capsuleslider` `segmentedcontrol` | 按钮、开关、滑块、胶囊选择器、分段控件 |
| 输入 | `textfield` `nativetextfield` `searchbar` `numberpicker` `daterangecalendar` | 输入框、原生输入框、搜索栏、数字 / 日期区间选择 |
| 弹层与导航 | `overlaydialog` `overlaypopup` `blurbottomsheet` `dropdown` `navigationback` `navstack` | 对话框、弹出菜单、底部弹窗、下拉菜单、预测性返回、页面栈转场（视差 / 黑幕 / 转场期圆角裁剪 / 玻璃采样信号） |
| 偏好设置 | `arrowpreference` `checkboxpreference` `switchpreference` | 设置页条目 |
| 进度 | `progressbar` `progressindicator` | 进度条、线性 / 环形 / 无限加载指示器 |
| 动效与特效 | `anim` `motion` `ripple` `background` `window` `colorpalette` | 弹簧、形变转场与并行动画协调（`ParallelMorphCoordinator`）、绘制期源排除（`MorphSourceExclusions`）、实时镜像背景（`LiveMirroredMorphBackdrop`）、接入即自动并行与旧覆盖层模糊/压暗（`Modifier.morphPage` / `Modifier.morphAboveBackdrop`）、外部进度驱动 morph（`rememberDrivenMorphTransition`）、并行外层层序（`Modifier.morphLayer`）与按共享背景缩放的源卡落点、形变快照（`TransitionLayerSnapshot`）、曲线续接（`resumeOnCurve*`）、弧形弯折、水波纹、背景特效、屏幕物理圆角（G2）、取色器 |
| 图标 | `icon` | 160+ 矢量图标：`NexioIcons.Basic.*` 是 8 个基础集，其余每个名字提供默认与 `Light / Normal / Regular / Medium / Demibold` 五档粗细 |

`couigradientblur`（COUI 两遍可变半径高斯）是内部实现：唯一公开的是方向枚举 `CouiGradientDirection`，`Modifier.drawCouiGradientBackdrop(...)` 是 `internal expect`；模糊带本身由 `ProgressiveBlurTopBar` 消费，业务侧不直接调。

## 几个值得先知道的点

**下拉菜单的二级。** `DropdownItem.children` 非空即为可展开项：本行不可选中，点按在原地叠出下一层，下一层首行是本项（箭头顺时针转 90°），分割线之后才是子项。二级展开时叠一层透明拦截区，点空白先收二级、再点才收菜单；预测性返回手势则直接收整块（进度逐帧接到收起动画上）。`MorphDropdownMenu` 是 42dp 玻璃按钮形变成面板，`OptionDropdownMenu` 是设置项行 + 弹层，两者共用同一套二级行、面板与动画状态；滑选时悬停即可展开二级并连续滑选。

**滚动边缘只有一个真相。** `Modifier.scrollEdge(state, behavior)` 把滚动容器的真实位移写进 `behavior.edge`（`SharedScrollBehavior.edge`）。三种容器（LazyList / 普通 `ScrollState` / 交错网格）各有两版：显式传 `behavior` 的，和不传、改读 `LocalScrollEdgeState` 的环境版。同一页有多个滚动容器时（分页预组合、并列分栏），传 `edge: ScrollEdgeState?` 把非当前容器摘出去（传 null 即只回弹、不参与材质判定）。`ScrollEdgeState` 提供 `scrolledPx`、`overScrollPx`、`pushedUpPx` 与 `isUnderEdge(thresholdPx)`；顶栏材质出现的阈值固定在 `TopBarMaterialThreshold = 10.dp`。

**顶栏一页一个材质状态。** `CollapsibleTopAppBar` 拿 `TopBarMaterialState`，挂在下方的头部组件必须读同一个实例（`LocalTopBarMaterial`），各建一份必然差一帧。`alpha` 是绘制期读取的 lambda，逐帧变化不进组合。

**滑动触感。** `Modifier.scrollEndHaptic(orientation = Orientation.Horizontal)` 在甩到边界时给一次反馈，方向和滚动方向一致。

**滑块吸附。** `Slider(settleToKeyPoints = true, keyPoints = listOf(...))`：抬手、甩动、点按都直接落到最近锚点；`magnetThreshold` 控制吸附范围。

**弹窗采样。** `OverlayDialog` 的 `liquidGlassBackdrop` 默认读 `LocalOverlayDialogBackdrop.current`（宿主下发的弹窗专用层）；页面侧统一用 `overlayDialogBackdrop(pageBackdrop)` 判定：宿主显式提供了弹窗层就用它，否则回落到整页采样层。

## 构建与测试

需要 JDK 17+；Android 目标需要 Android SDK（`ANDROID_HOME` 或 `local.properties`）。

```bash
./gradlew :nexioui:jvmTest                          # JVM 编译 + Compose 契约测试
./gradlew :nexioui:assembleAndroidMain              # Android 编译
./gradlew :nexioui:compileKotlinIosSimulatorArm64   # iOS 编译（macOS，需 softglass 源码并排）
./gradlew :nexioui:publishToMavenLocal              # 本地发布，验证产物
```

iOS 编译依赖 `settings.gradle.kts` 里的复合构建：同级目录存在 `softglass` 源码时替换坐标，不存在则回落到 JitPack——而 JitPack 没有 iOS klib，所以纯二进制方式编不了 iOS。CI 的做法是把 SoftGlass 仓库 checkout 到同级目录再编译，其中 `ref: 0.1.16` 是硬编码，升级 SoftGlass 时要同步修改 `ci.yml`、`gallery.yml` 和 `gradle/libs.versions.toml`，并运行 `./gradlew kotlinWasmUpgradePackageLock`。

发布：仓库打 tag 后由 JitPack 构建（`-Pnexioui.ios=false`，只出 Android / JVM），坐标为 `com.github.HaoZai000.NexioUI:nexioui:<tag>`。

iOS 制品：JitPack 不编 Kotlin/Native，`iosArm64` / `iosSimulatorArm64` 变体发布在仓库的 `maven-repo` 分支（坐标与 JitPack 相同，同时带上 SoftGlass 的 iOS 制品）。下游加一个仓库即可，jsDelivr 镜像优先、raw GitHub 兜底：

```kotlin
maven("https://cdn.jsdelivr.net/gh/HaoZai000/NexioUI@maven-repo") {
    content {
        includeGroup("com.github.HaoZai000.NexioUI")
        includeGroup("com.github.HaoZai000.SoftGlass")
    }
}
// 镜像不可用时改回：maven("https://raw.githubusercontent.com/HaoZai000/NexioUI/maven-repo")
```

## 第三方与许可

本项目以 [Apache License 2.0](LICENSE) 开源。部分控件派生自同样使用 Apache-2.0 的 [compose-miuix-ui](https://github.com/miuix-kotlin-multiplatform/miuix)（控件、偏好设置项、overscroll、弹簧与搜索栏）与 AndroidLiquidGlass-kmp（拖拽形变动画）；液态玻璃材质以依赖形式来自 [SoftGlass](https://github.com/HaoZai000/SoftGlass)。另有少量动效参数与视觉表现参考小米 HyperOS 开机引导与 COUI。完整清单见 [NOTICE](NOTICE)，使用或再分发前请一并阅读。
