# AGENT.md — NexioUI 组件使用规范（给 AI 的手册）

本文件是给代码生成代理看的**操作手册**：写 NexioUI 界面之前先读它，按这里的模式调用，不要临场发明 API。
人类向的功能介绍见 [README.md](README.md)，版本变更见 [CHANGELOG.md](CHANGELOG.md)。

- 包根：`com.haooz.nexioui.*`，全部在 `commonMain`，Android / Desktop / iOS / Web（wasmJs）以及鸿蒙源码变体共用。
- 玻璃材质与圆角几何来自独立库 SoftGlass：`com.haooz.softglass.*`。采样层在 `backdrop` / `backdrop.backdrops`（接口 `GlassBackdrop`、`rememberLayerBackdrop`、`Modifier.layerBackdrop`），形状在 `shape`（G2 连续圆角，见 §2.5.1）。
- 文中的「应用内参考」指 `NexioSchedule/ui-shared` 的真实调用点，可直接照抄结构。

## 目录

0. 生成代码前的自检
1. 最小可运行骨架
2. 全局约定（主题 / 文字 / 间距 / 图标 / 玻璃与 G2 圆角 / 动效 / 无障碍）
3. 容器与骨架（Scaffold / Surface / Card / CardExpand / Divider / SmallTitle）
4. 文本
5. 按钮（Button / TextButton / Flat* / IconButton）
6. 选择与输入（Switch / Checkbox / Slider / SegmentedControl / NumberPicker / 日历 / 取色 / 胶囊滑块）
7. 表单与偏好（BasicComponent / Arrow / Switch / Checkbox / OptionDropdownMenu / SearchBar）
8. 反馈与进度
9. 浮层、菜单与弹层
10. 导航（BottomBar / TabletNavigation / 返回手势 / NexioNavStack / 可折叠顶栏 / 滚动）
11. 动效与形变（MorphTransition / 曲线续播 / ArcBend / 动态背景）
12. 主题扩展与窗口圆角
13. 组合配方（设置页 / 底部表单 / 形变详情 / 页面栈 / 平板分栏 / 对话框）
14. 反模式（红线）
15. 组件速查表
16. 构建与平台

## 0. 生成代码前的自检

写任何界面代码前，逐条确认：

1. **根节点有 `NexioTheme`**，否则所有 `NexioTheme.colorScheme.*` 取到默认值、字体会错。
2. **页面骨架用 `Scaffold`**，不要自己拼 `Column` + 状态栏 padding；`Scaffold` 负责 insets、顶栏、底栏、FAB、snackbar 和**弹层宿主**。
3. **文本用 `NexioText`**，不要 `Text`；字号从 `NexioTheme.textStyles` 取，不要写 `fontSize = 14.sp` 散落各处。
4. **颜色只用语义 token**（`NexioTheme.colorScheme.surface` 等），不写 `Color(0xFF...)`（用户数据如课程卡颜色除外）。
5. **带 `backdrop: GlassBackdrop` 参数的组件必须传真 backdrop**，传 `null`/不传会退化成纯色或直接编不过。
6. **弹窗、菜单、底部弹层走库内组件**；不要用 `androidx.compose.ui.window.Dialog` / Material3 `AlertDialog` / `DropdownMenu`。
7. **返回手势交给 `NavigationBackHandlerFor` 或 `NexioNavStack.onBack`**；不要自己写 `BackHandler`。
8. **圆角只用 SoftGlass G2**：`continuousClip` / `continuousSurface` / `ContinuousRoundedRectangle` / `ContinuousCapsule`，不写 `RoundedCornerShape`、`CircleShape`、`drawRoundRect`（§2.5.1）。
9. 控件全部写进 `commonMain`，不写 `if (isAndroid)` 分支；平台差异走 `expect/actual` 或参数注入（例：屏幕圆角 `ScreenCornerRadiiPx`）。

违反其中任意一条，视觉和手感就会和库的基准不一致 —— 这些控件的光照、按压、模糊、弹簧都是成套的。

## 1. 最小可运行骨架

```kotlin
@Composable
fun App() {
    NexioTheme(isDark = isSystemInDarkTheme()) {
        val pageBackdrop = rememberLayerBackdrop()      // 整页采样层
        Scaffold(
            modifier = Modifier.layerBackdrop(pageBackdrop), // 铺在页面根，玻璃才采得到背景
            topBar = {
                CollapsibleTopAppBar(
                    title = "课程表",
                    scrollBehavior = scrollBehavior,
                    endAction = { backdropAlpha, _ ->
                        IconButton(
                            onClick = { },
                            backdrop = pageBackdrop,
                            icon = NexioIcons.Add,
                            contentDescription = "添加",
                            backdropAlpha = backdropAlpha,
                        )
                    },
                )
            },
            bottomBar = { /* BottomBar / 底栏留白 */ },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Card { NexioText("今天没有课", style = NexioTheme.textStyles.body2) } }
            }
        }
    }
}
```

要点：

- `Scaffold` 的 `content` 是 `(PaddingValues) -> Unit`，**必须消费**这个 padding（顶栏高度、导航栏、系统栏都在里面）。
- `Scaffold` 已经内置 `popupHost = { NexioPopupHost() }`，页面里**不要**再放第二个 `NexioPopupHost`。
- `rememberLayerBackdrop()` + `Modifier.layerBackdrop(backdrop)` 是玻璃的唯一样例来源；子组件拿同一个 `backdrop` 引用，不要在半路新建。

## 2. 全局约定

### 2.1 主题

```kotlin
NexioTheme(
    isDark = isSystemInDarkTheme(),
    colorScheme = if (dark) NexioDarkColorScheme else NexioLightColorScheme,
    textStyles = NexioTextStyles(),
    isDynamicColor = false,   // 开启后按壁纸取色（宿主自行实现取色）
) { /* content */ }

NexioTheme.colorScheme   // NexioColorScheme
NexioTheme.textStyles    // NexioTextStyles
NexioTheme.isDark        // Boolean，控件内部用来选材质口径
```

`NexioColorScheme` 常用 token：

| token | 用途 |
| --- | --- |
| `primary` / `onPrimary` | 主操作、强调、选中态 |
| `primaryContainer` / `onPrimaryContainer` | 强调块（填空色卡片） |
| `background` / `onBackground` | 页面底色与正文 |
| `surface` / `onSurface` | 卡片、面板、顶栏底色 |
| `surfaceVariant` / `onSurfaceVariant` | 次级容器、次要文字（灰） |
| `onSurfaceVariantSummary` | 说明文字（更淡） |
| `onSurfaceVariantActions` | 右侧动作/图标 |
| `outline` / `dividerLine` | 描边、分割线 |
| `disabledPrimaryButton` / `disabledSecondaryVariant` / `disabledOnPrimary` | 禁用态 |

### 2.2 文字

```kotlin
NexioText("标题", style = NexioTheme.textStyles.title4)
NexioText("正文", style = NexioTheme.textStyles.main)
NexioText("说明", style = NexioTheme.textStyles.footnote1, color = NexioTheme.colorScheme.onSurfaceVariant)
```

`NexioTextStyles` 档位（默认值）：

| 档位 | 字号 | 场景 |
| --- | --- | --- |
| `title1` / `title2` / `title3` / `title4` | 32 / 24 / 20 / 18 sp | 大标题、页面标题、卡片标题 |
| `headline1` / `headline2` | 17 / 16 sp | 列表主文字、按钮文案 |
| `main` / `paragraph` | 17 sp（后者带 1.2 行高） | 正文 |
| `body1` / `body2` | 16 / 14 sp | 次级正文 |
| `subtitle` | 14 sp 加粗 | 分组小标题 |
| `footnote1` / `footnote2` | 13 / 11 sp | 说明、角标 |
| `button` | 17 sp | 按钮内文字 |

规则：**同一个页面里最多用到三档字号**；说明文字用 `footnote1`，不要用 `body2` 再手动调色。

### 2.3 间距与圆角

| 项 | 值 | 来源 |
| --- | --- | --- |
| 页面水平留白 | 手机 16dp / 平板 20dp | 应用 `AppRoutes.segmentControlModifier()` |
| 卡片间距 | 12dp | `Arrangement.spacedBy(12.dp)` |
| 卡片圆角 | 20dp | `CardDefaults.CornerRadius` |
| 按钮圆角 | 16dp | `ButtonDefaults.CornerRadius` |
| 图标按钮 | 42dp 圆 / 40dp 方块 | `IconButtonDefaults.ButtonHeight` / `FlatIconButtonDefaults` |
| 弹层圆角 | 取 `DialogDefaults` / 面板默认，不要另写 | — |

上表所有圆角在实现上都是 SoftGlass 的 G2 连续圆角；自己加容器时用 `Modifier.continuousClip(dp)` / `ContinuousRoundedRectangle(dp)`，**不要用 `RoundedCornerShape` 或 `CircleShape`**（理由与替代写法见 §2.5.1）。

### 2.4 图标

```kotlin
NexioIcons.Add          // 默认字重 = Regular
NexioIcons.Light.Add    // 细
NexioIcons.Medium.Add   // 中粗
NexioIcons.Demibold.Add // 最粗
```

- 图标是 `ImageVector`，直接传给 `IconButton(icon = ...)` 或 `Icon(...)`。
- 尺寸：图标按钮内 24dp（`IconButtonDefaults.IconSize`），行内 20dp，标题旁 23dp。
- 名字按语义取：`Add` / `Close` / `ChevronBackward` / `ChevronForward` / `More` / `Search` / `Delete` / `Edit` / `Check` / `ArrowRight` / `ArrowUpDown` / `Sidebar` / `Filter` / `GridView` / `ListView` 等；不确定时先 `grep "val NexioIcons\." -r`，不要自造矢量图。

### 2.5 材质与玻璃（最容易写错的一块）

两个库分工明确：**SoftGlass 管像素**（采样层、G2 连续圆角几何、模糊/折射/方向光），**NexioUI 管控件**（把上面这些包成按钮、卡片、弹层）。所以采样层、圆角形状、光学参数一律从 SoftGlass 取，不要在应用里自绘 Path 或手算模糊。

#### 2.5.1 圆角一律 G2（硬约束）

NexioUI 的每个圆角都是 SoftGlass 的 G2 连续圆角（`Continuity.Default` 即 `G2Continuity`）：角部是「肩部贝塞尔 → 圆弧 → 肩部贝塞尔」，曲率连续，不是四分之一圆。自己写布局时也只能用这一套：

```kotlin
import com.haooz.softglass.shape.*

Modifier.continuousClip(20.dp)                          // 只裁剪
Modifier.continuousSurface(color, 20.dp)                // 裁剪 + 填充
Modifier.continuousBackground(color, 20.dp)             // 只填充，不裁子节点
Modifier.continuousBorder(1.dp, color, 20.dp)           // G2 描边：宽、色、半径
ContinuousRoundedRectangle(20.dp)                       // 当 Shape 用
ContinuousCapsule()                                     // 胶囊；1:1 时轮廓正好是圆
ContinuousRoundedRectangle(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
```

**禁止**：`RoundedCornerShape`、`CircleShape`、`Modifier.clip(RoundedCornerShape(...))`、`drawRoundRect`、手写 `Path.addRoundRect`。半径也不要新造——卡片 20dp（`CardDefaults.CornerRadius`）、按钮 16dp（`ButtonDefaults.CornerRadius`），一律从组件默认值取。

适用范围：只要这个圆角是**能被看到、能被复用**的形状（组件外形、裁剪、玻璃 Path、屏幕物理圆角）就必须 G2；进度条轨道、阴影与模糊偏移路径这类一次性绘制图元，库内部仍用 `drawRoundRect` / `addRoundRect` 当画法，你写业务代码时不要模仿这一层。

三条一致性要求（来自 SoftGlass 的使用约束）：

1. 半径只有一个来源。玻璃的 Path 裁剪与 shader 距离场必须传同一个半径和尺寸，不一致会在边界露一圈 1px 亮边。
2. `Modifier.softGlass` 的场固定按 `Continuity.Default` 求，自定义 `Continuity` 只在 Path / 裁剪侧生效——要改连续性就整块一起换，别只换一侧。
3. 别把胶囊换回 `Outline.Rounded`：半径吃满短边时 G2 轮廓是「肩部贝塞尔 + 90° 圆弧」，原生给的是半圆，两者不重合。

#### 2.5.2 采样层

```kotlin
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop

val pageBackdrop = rememberLayerBackdrop()                 // recordScale 0.1–1，越小越省内存
Scaffold(modifier = Modifier.layerBackdrop(pageBackdrop)) { ... }

// 弹窗/底部弹层用的采样层：优先复用整页层
val dialogBackdrop = overlayDialogBackdrop(pageBackdrop)
```

注意包名分两层：`rememberLayerBackdrop` / `Modifier.layerBackdrop` 在 `com.haooz.softglass.backdrop.backdrops`，接口 `GlassBackdrop` 在 `com.haooz.softglass.backdrop`。

`recordKey` 一旦给了，key 不变就跳过重录——此时滚动、动画必须靠 `mustRecord` 回调或把状态并进 key，否则玻璃停在旧像素上。

铁律：玻璃节点不能画在它采样的那棵子树里，必须是录制层的兄弟或更外层，否则会采到自己、变成糊团或全黑；`recordLayer` 只 `runCatching` 吞异常，**不会报错**。投影要画在节点边界之外，祖先带 `graphicsLayer { alpha }` 进场动画时必须 `compositingStrategy = CompositingStrategy.ModulateAlpha`。lambda 与 `mustRecord` / `recordKey` 走引用比较，记得用 `remember` 包住。

必须传 `backdrop` 的组件：`IconButton`、`TextButton`、`SegmentedControl`、`BottomBar`、`ProgressiveBlurTopBar`、`MorphDropdownMenu`、`TabletNavigation`（可空）、`SearchBar`（可空）、`BlurBottomSheet` / `OverlayDialog` / `OverlayPopup` / `OverlayDropdownPopup`（可空）、`NexioNavStack` 无此参数但依赖页内玻璃设置。

#### 2.5.3 材质档

```kotlin
NexioMaterial.level = NexioMaterialLevel.Soft   // 柔光（默认）
// Liquid 液态 / Frosted 清透磨砂 / None 无材质
NexioMaterial.glassBlurDp()        // 小控件模糊半径
NexioMaterial.glassEffectsEnabled()
```

规则：控件内部的模糊半径、底色 alpha、折射都从 `NexioMaterial` 读，**调用点不要写死 blur 或半透明色**；档位数值只在 SoftGlass 的 `GlassTuning` 里维护。需要自定义玻璃样式时传 `baseStyle = NexioMaterial.chromeGlassStyle(isDark = NexioTheme.isDark)`，不要从 `GlassPreset` 另起一套。

#### 2.5.4 融球、按压高光与投影

- 控件已按材质档接入融球与按压高光：`IconButton` / `TextButton` / `SegmentedControl` / `BottomBar` / `TabletNavigation` / `MorphDropdownMenu` / `SearchBar` 内部已传 `melt = glassEffectsOn`、`rememberGlassMeltBinding` 与 `GlassPressLightState`。自定义玻璃控件用 `rememberGlassMeltBinding(enabled = glassEffectsOn)` + `drawBackdrop(..., melt = glassEffectsOn, meltBinding = binding)`；`NexioNavStack` / `NexioPopupHost` / `DialogLayout` 已按路由 / 弹层分层包 `GlassMeltGroup`，业务侧不要再套一层。
- 自定义 shader 的玻璃（如液态透镜）**不要开 `melt`**：融球路径会跳过 `clipToOwnShape`，依赖实时玻璃 shader 自己用并集场裁透明，自定义 shader 不裁会画成矩形。也与「嵌在底栏里的滑块」一样，嵌套在另一块玻璃里本来就不参与融球。
- 投影统一用 SoftGlass 的 `Modifier.glassShadow(binding, glassShape, radius, color, offset, spread, scaleX, scaleY, padding, bud, additionalShadow)`，不要自己 `drawBehind` 画玻璃投影；融球时它会用同一并集场通过 `DstIn` 扣掉材质，邻居 / 桥面不会被后画阴影盖住。
- 按压高光：`InteractiveHighlight(useGlassLight = { NexioMaterial.glassEffectsEnabled() })`，把 `interactiveHighlight.pressLight` 经 `ProvideGlassPressLight(interactiveHighlight)` 注入子树；`drawBackdrop` 默认读取 `LocalGlassPressLight.current`。无材质档 `useGlassLight()` 为 false，自动退回独立 Overlay 高光层。

### 2.6 动效

```kotlin
folmeSpring<Float>(damping = 1f, response = 0.3f)     // 库的统一弹簧
OobeQuartOutSoftStartEasing                          // 页面入场
SecondaryPageExitEasing                              // 页面出场
OobeCubicOutEasing / OobeQuartOutEasing / OobeFifthpowerOutEasing
resumeTween(from, totalMillis, easing)               // 打断后按原曲线续播
```

规则：交互动效不要手写 `CubicBezierEasing`，库里已有成套曲线；形变展开/收起时长用 `MORPH_OPEN_MILLIS` 等常量，不要另设。

### 2.7 无障碍与语义

- `IconButton` 的 `contentDescription` 必填（可为 `null` 仅当旁边有文字标签）。
- 可点击的容器（`Card(onClick=)`、`BasicComponent(onClick=)`、`ArrowPreference`）传 `onClickLabel` / `role = Role.Button`。
- 纯装饰图标用 `contentDescription = null`。

## 3. 容器与骨架

### 3.1 `Scaffold`

`com.haooz.nexioui.scaffold.Scaffold`

```kotlin
Scaffold(
    topBar = { ... },
    bottomBar = { ... },
    floatingActionButton = { ... },
    floatingActionButtonPosition = FabPosition.End,       // Start / Center / End / EndOverlay
    floatingToolbar = { ... },
    floatingToolbarPosition = ToolbarPosition.BottomCenter, // TopStart / CenterStart / BottomCenter …
    snackbarHost = { ... },
    popupHost = { NexioPopupHost() },                     // 默认值就是它，别改
    containerColor = NexioTheme.colorScheme.surface,
    contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
) { padding -> /* 页面内容，必须消费 padding */ }
```

- 一个页面**只有一个** `Scaffold`；嵌套弹窗不需要再套。
- 平板右栏/分栏时，右栏自己可以有 `Scaffold`，但 `popupHost` 仍走根 Scaffold（`renderInRootScaffold = true`）。
- 应用内参考 `ui-shared/.../components/DocumentPageScaffold.kt`：它把 `Scaffold` + 顶栏 + `layerBackdrop` + `overlayDialogBackdrop` 封装成二级页骨架。

### 3.2 `Surface`

```kotlin
Surface(color = NexioTheme.colorScheme.surface) { /* content */ }
Surface(onClick = { }, shape = SurfaceDefaults.Shape) { /* 可点击面板 */ }
```

用于「一整块面板」而非卡片列表项；有 `onClick` 重载时自带水波纹/指示器，不要再套 `clickable`。

### 3.3 `Card`

```kotlin
// 纯展示
Card {
    NexioText("高等数学", style = NexioTheme.textStyles.headline1)
    NexioText("周一 1-2 节", style = NexioTheme.textStyles.footnote1)
}

// 可点击 + 按压缩放
Card(
    onClick = { open() },
    pressFeedbackType = PressFeedbackType.Sink,   // None 默认 / Sink 按压缩小
    holdDownState = pressed,
    cornerRadius = CardDefaults.CornerRadius,     // 20dp
    colors = CardDefaults.defaultColors(color = cardColor),
) { /* ColumnScope */ }
```

- 内容槽是 `ColumnScope`，内部自带纵向排列；卡片内边距由 `insideMargin` 控制（默认 0，内容自己加 `padding`）。
- 列表项点击用 `Card(onClick=)`，不要 `Modifier.clickable`。
- 应用内参考 `ui-shared/.../activities/classschedule/` 的课程卡；玻璃卡片是 `ScheduleGlassSurface` + `Card` 组合，不在库内。

### 3.4 `CardExpand`（卡片内的展开区）

```kotlin
CardExpand(
    visible = expanded,
    expandFrom = Alignment.Top,   // 从顶边向下长
    fade = true,
) { /* 展开后才显示的内容 */ }
```

配合 `Modifier.cardContentSize()` 让**外层卡片**随内容尺寸平滑变化（内部用 `CardDefaults.SizeAnimation`）。展开/收起的按钮用 `ArrowPreference` 或自定义行，不要自己 `AnimatedVisibility`。

### 3.5 `Divider`

```kotlin
HorizontalDivider()                       // 全应用统一口径，不传参数
VerticalDivider(modifier = Modifier.height(20.dp))
```

默认值就是全应用口径：**0.8dp 粗**，浅色 6% 黑、深色 10% 白（`DividerDefaults.Thickness`、`NexioTheme.colorScheme.dividerLine`）。所以**不要传 `thickness` / `color`**，也不要手画 `Box(height = 0.5.dp).background(...)` 或 `Spacer + background`——需要内缩时只加 `modifier = Modifier.padding(...)`，要更细或更粗说明这个位置本来就不该是分割线，用别的元素表达。偏好项组件（`BasicComponent` / `ArrowPreference` / `SwitchPreference`）之间由调用方放 `HorizontalDivider`。

### 3.6 `SmallTitle`（分组小标题）

```kotlin
SmallTitle("外观")
```

灰字小标题，左内边距与列表项对齐；`hasWallpaper = true` 时按壁纸底调整对比度（桌面壁纸页用）。

## 4. 文本

`NexioText`（`com.haooz.nexioui.text.NexioText`）是唯一文本入口，支持 `String` 与 `AnnotatedString` 两个重载。

```kotlin
NexioText(
    text = "第 3 周",
    style = NexioTheme.textStyles.footnote1,      // 默认 main
    color = NexioTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)
```

- `fontSize` / `fontWeight` 只在**标题层级临时微调**时用；语义上应优先选 `style` 档位。
- 富文本（部分加粗、行内图标）用 `AnnotatedString` 重载，不要拼多个 `Text`。
- 需要点击高亮时传 `onTextLayout` 之外的方式（`ClickableText` 不在库内），优先把整行做成可点击容器。

## 5. 按钮

四种形态，选择顺序：**页面主/次操作 → `TextButton`；表单提交 → `Button`；纯图标 → `IconButton`（玻璃）；工具栏/行内图标 → `FlatIconButton`；文字链 → `FlatTextButton`**。

### 5.1 `Button`（玻璃胶囊，内容槽）

```kotlin
Button(
    onClick = { save() },
    colors = ButtonDefaults.buttonColorsPrimary(),   // 主色；默认是中性次按钮
) {
    Icon(NexioIcons.Check, contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(6.dp))
    NexioText("保存", style = NexioTheme.textStyles.button)
}
```

- `ButtonDefaults.buttonColors()` 中性、`buttonColorsPrimary()` 主色；`contentColor` 由 colors 决定，不要再手动设文字色。
- 内容槽是 `RowScope`（可放图标 + 文字），`insideMargin` 默认 `16dp × 13dp`。

### 5.2 `TextButton`（玻璃文字按钮，必须 backdrop）

```kotlin
TextButton(text = "开始导入", onClick = { }, backdrop = pageBackdrop, primary = true)
TextButton(text = "取消", onClick = { }, backdrop = pageBackdrop, primary = false)
```

- 这是应用里「底部主操作」的标准形态（`AppRoutes.BottomActionButton`）。
- 默认 `primary = true`；`fillColor` / `textColor` 仅在需要与页面主色对齐时覆盖。

### 5.3 `FlatTextButton` / `FlatIconButton`（无玻璃的平铺）

```kotlin
FlatTextButton(text = "全部", onClick = { }, colors = ButtonDefaults.textButtonColors())
FlatIconButton(onClick = { }, backgroundColor = NexioTheme.colorScheme.surfaceVariant) {
    Icon(NexioIcons.More, contentDescription = "更多")
}
```

- 用在已有一层卡片/面板之上，避免玻璃叠玻璃导致采样发糊。
- `FlatIconButton` 默认 40dp 方块、40dp 圆角，用于行内操作。

### 5.4 `IconButton`（玻璃圆形/自定义内容，必须 backdrop）

```kotlin
IconButton(
    onClick = { },
    backdrop = pageBackdrop,
    icon = NexioIcons.Add,
    contentDescription = "添加",
    backdropAlpha = backdropAlpha,   // 顶栏收起时由 CollapsibleTopAppBar 下发
    iconSize = IconButtonDefaults.IconSize,   // 24dp
)

// 自定义内容（文字/组合）
IconButton(onClick, backdrop = pageBackdrop, contentDescription = "切换") { /* content */ }
```

- 顶栏里的按钮一律用它；`backdropAlpha` / `shadowAlpha` 由 `CollapsibleTopAppBar` 的 `startAction/endAction` 回调给你，**不要写死 1f**。
- `highlightRadiusScale` 控制按压高光范围，默认 1f。

## 6. 选择与输入

### 6.1 `Switch`

```kotlin
Switch(checked = dark, onCheckedChange = { dark = it })
Switch(checked = value, onCheckedChange = null, enabled = false)   // 只读态
```

- 自带按压缩放、轨道/滑块配色；不要自己画 Toggle。
- 颜色要变时传 `colors = SwitchDefaults.colors(...)`，不要 `Modifier.background`。

### 6.2 `Checkbox`

```kotlin
Checkbox(
    state = if (done) ToggleableState.On else ToggleableState.Off,   // 也支持 Indeterminate
    onClick = { done = !done },
    colors = CheckboxDefaults.colors(),
    enabled = true,
)
```

- **状态由调用方持有**：`onClick` 传 `null` 即禁用点击（列表多选未就绪时这么用）。
- 勾选动画（描边生长、叉号收缩）在组件内，不要叠加自定义 `animate*AsState`。
- 应用内参考 `ui-shared/.../screens/AddCourseDialog.kt:1665`、`:1800`（全选/半选即用 `ToggleableState` 表达）。

### 6.3 `Slider`

```kotlin
Slider(
    value = ratio,
    onValueChange = { ratio = it },
    valueRange = 0f..1f,
    steps = 0,
    onValueChangeFinished = { persist(ratio) },
)

// 带关键点吸附（如透明度档位、字号档位）
Slider(
    value = size,
    onValueChange = { size = it },
    valueRange = 12f..24f,
    showKeyPoints = true,
    keyPoints = listOf(14f, 16f, 20f, 24f),
    magnetThreshold = 0.02f,
    settleToKeyPoints = true,
)
```

- 只有「离散档位」才传 `steps` / `keyPoints`；连续值保持默认。
- 触感档位用 `hapticEffect = SliderHapticEffect.*`，默认即可，不要自己调 `HapticFeedback`。

### 6.4 `SegmentedControl`（必须 backdrop）

```kotlin
SegmentedControl(
    options = listOf("今天", "本周"),
    selectedIndex = tab,
    onSelect = { tab = it },
    backdrop = pageBackdrop,
    containerHeight = SegmentedControlDefaults.ContainerHeight,
    selectOnPress = false,
)
```

- 每段文字用短词（≤3 字），不要塞长句。
- `freezeKey` / `alignKey`：外部尺寸/位置变化时改这两个 key 触发重新对齐，不要重建组件。
- 应用内参考 `ui-shared/.../navigation/AppRoutes.kt` 的页内分段控件（放在标题下方 8dp）。

### 6.5 `NumberPicker`

```kotlin
NumberPicker(
    value = week,
    onValueChange = { week = it },
    range = 1..30,
    label = { "第 $it 周" },
    visibleItemCount = 5,
    wrapAround = false,
    orientation = NumberPickerOrientation.Vertical,   // 也支持 Horizontal
)
```

- 单位写在 `label` 里，不要在外部再拼一个 `NexioText("周")` 贴在右边。
- `wrapAround = true` 只在「选分钟」这类循环值上用。

### 6.6 `DateRangeCalendar` / `DualDateCalendar`

```kotlin
DateRangeCalendar(
    selectedStart = start,
    selectedEnd = end,                 // null = 仍在选终点
    onRangeSelected = { s, e -> start = s; end = e },
    mode = CalendarMode.Range,         // Range / Single（按库内枚举取）
    yearRange = 1970..2100,
    initialMonth = start,
    showHeader = true,                 // false 只留日期格，嵌卡片时用
    contentPadding = PaddingValues(0.dp),
    strings = CalendarStrings.Default, // 本地化入口，见下
)
```

- 所有文案走 `CalendarStrings`：`weekdayLabels`、`monthTitle(year, month)`、`previousMonthContentDescription`、`nextMonthContentDescription`、`pickDateLabel`、`dateSeparator`、`formatDate`。**不要在控件外面自己排星期行**。
- 嵌在底部弹层/卡片里时传 `showHeader = false` + `contentPadding`，避免双标题。
- 双日期（调课、换课）用 `DualDateCalendar(primaryDate, secondaryDate, onPrimaryChange, onSecondaryChange, …)`，主/次颜色用 `primaryColor` / `secondaryColor` 区分。

### 6.7 `ColorPalette` + `HsvAlphaSlider`

```kotlin
ColorPalette(
    color = cardColor,
    onColorChanged = { cardColor = it },
    rows = 7,
    hueColumns = 12,
    includeGrayColumn = true,
    showPreview = true,
)
HsvAlphaSlider(
    currentHue = h, currentSaturation = s, currentValue = v, currentAlpha = a,
    onAlphaChanged = { a = it },
)
```

- 色相/明度网格 + 透明度条是两个组件，需要透明度时一起放，间距 12dp。
- 颜色值用 `Color`，存库时转 ARGB；`Color.toHsv()` 可用来回填。

### 6.8 `CapsuleSlider` —— 不要直接调用

`CapsuleSlider` 是**参数对象**（内缩、拖尾、按压比等常量），由 `SegmentedControl`、`BottomBar`、`TabletNavigation`、反馈类型选择共用。
新组件需要同款胶囊滑块时，复用 `CapsuleSelector` + `Modifier.capsuleBounds(...)` / `Modifier.capsuleSliderPill(...)`，并把数值从 `CapsuleSlider` 取，**不要在调用点另写一套 dp**。

## 7. 表单与偏好

设置页的组装顺序固定：`SmallTitle` 分组 → 若干偏好项 → `HorizontalDivider` 分隔。

### 7.1 `BasicComponent`（行骨架）

```kotlin
BasicComponent(
    title = "课程颜色",
    summary = "用于课表与小组件",
    startAction = { /* 左侧图标 */ },
    endActions = { NexioText("蓝色", style = NexioTheme.textStyles.footnote1) },
    bottomAction = { /* 行下方附加内容 */ },
    onClick = { openColorPicker() },
    onClickLabel = "选择课程颜色",
    role = Role.Button,
    holdDownState = pressed,
    enabled = true,
)

// 第二重载：不给 title，整行内容自己排（内部是 ColumnScope）
BasicComponent(onClick = { open() }, insideMargin = BasicComponentDefaults.InsideMargin) {
    NexioText("自定义行", style = NexioTheme.textStyles.main)
}
```

- `BasicComponent` 是 `ArrowPreference` / `SwitchPreference` / `CheckboxPreference` 的底层；有 `title` 的重载只能填槽（`startAction`/`endActions`/`bottomAction`），**整行自由排版用无 `title` 的内容重载**。标准形态优先用对应的 Preference。
- `endActions` 是 `RowScope`，右侧文字/图标放这里；不要再手动 `Row` 包一层。

### 7.2 `ArrowPreference`（跳转行）

```kotlin
ArrowPreference(
    title = "作息时间",
    summary = "上下课时间与提醒",
    endActions = { NexioText("默认", style = NexioTheme.textStyles.footnote1) },
    onClick = { navigate(Settings.TimeConfig) },
)
```

自带尾部箭头；`endActions` 里放当前值摘要（右侧、箭头左边）。

### 7.3 `SwitchPreference` / `CheckboxPreference`

```kotlin
SwitchPreference(
    checked = enabled,
    onCheckedChange = { enabled = it },
    title = "动态背景",
    summary = "跟随壁纸流动",
)

CheckboxPreference(
    title = "显示周末",
    checked = showWeekend,
    onCheckedChange = { showWeekend = it },
    checkboxLocation = CheckboxLocation.End,   // 默认 Start
)
```

- 开关类设置**整行可点**，点击行为由组件内部处理，不要再套 `clickable`。
- `onCheckedChange = null` 表示只读展示。

### 7.4 `OptionDropdownMenu`（行内下拉选择）

```kotlin
OptionDropdownMenu(
    entry = DropdownEntry(
        items = listOf(
            DropdownItem(text = "每天", selected = repeat == Daily),
            DropdownItem(text = "每周", selected = repeat == Weekly),
            DropdownItem(text = "自定义…", onClick = { openCustom() }),
        ),
    ),
    title = "重复",
    summary = "按天还是按周",
)
```

- 选项数据模型：`DropdownEntry(items, enabled)` + `DropdownItem(text, enabled, selected, onClick, icon, summary, children)`。
- `children` 非空 = 可展开子菜单（该项本身不可选），二级面板由库处理。
- 自定义面板/弹层里的下拉用 `OverlayDropdownPopup` / `OverlayDropdownDialog`（见 §9）。
- 应用内参考 `ui-shared/.../screens/AgendaRepeatSheets.kt`。

### 7.5 `SearchBar` / `InputField`

```kotlin
SearchBar(
    inputField = {
        InputField(
            query = q,
            onQueryChange = { q = it },
            onSearch = { runSearch(it) },
            expanded = expanded,
            onExpandedChange = { expanded = it },
            label = "搜索课程",
            backdrop = pageBackdrop,
            backdropAlpha = 1f,
        )
    },
    expanded = expanded,
    onExpandedChange = { expanded = it },
    actionIcon = NexioIcons.Filter,
    onActionClick = { openFilter() },
    backdrop = pageBackdrop,
    backdropAlpha = 1f,
) { /* 展开后的结果列表 */ }
```

- `SearchBar` 是外壳（展开/收起、动作按钮、结果区），`InputField` 是输入框本体，两者一起用；单独用 `InputField` 时 `expanded` 传 `false`。
- 展开结果必须放在 `SearchBar` 的 `content` 槽（`ColumnScope`），不要另开浮层。
- 应用内参考 `ui-shared/.../activities/eduimport/EducationalImportScreen.kt`。

## 8. 反馈与进度

### 8.1 `ProgressBar`（HyperOS 细线条进度）

```kotlin
ProgressBar(progress = 0.42f)          // 确定进度 0..1
ProgressBar(progress = null)           // 不确定态
ProgressBar(
    progress = p,
    color = NexioTheme.colorScheme.primary,
    foreground = NexioTheme.colorScheme.onSurfaceVariantActions,
    darkSurface = NexioTheme.isDark,
)
```

- 用于页内「细线」进度（下载、导入）；高度默认 `ProgressBarDefaults.BarHeight`，不要改。
- 应用内参考 `ui-shared/.../screens/AiFeaturesScreen.kt`。

### 8.2 `LinearProgressIndicator` / `CircularProgressIndicator`

```kotlin
LinearProgressIndicator(progress = p)
CircularProgressIndicator(progress = p, size = 24.dp)   // progress = null 为旋转态
CircularProgressIndicator(progress = null)              // 未知进度
```

- 颜色走 `colors = ProgressIndicatorDefaults.progressIndicatorColors()`，不要手填 `color`。
- 按钮内的小转圈：`CircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)`。

### 8.3 `InfiniteProgressIndicator`（轨道 + 绕行点）

```kotlin
InfiniteProgressIndicator(size = 20.dp, strokeWidth = 2.dp, orbitingDotSize = 3.dp)
```

用于「AI 正在生成」「正在计算」这类**无进度**的持续任务；不要和 `progress` 型组件混用。

### 8.4 `WaterRippleOverlay`

```kotlin
if (supportsWaterRipple()) {
    WaterRippleOverlay(progress = ripple)   // ripple: Animatable<Float, AnimationVector1D>
}
```

- 必须由调用方驱动 `Animatable`（0→1），组件只负责绘制；`durationMillis` 与动画时长保持一致。
- 在不支持 RuntimeShader 的平台 `supportsWaterRipple()` 返回 false，**必须判空跳过**，不要硬画。

## 9. 浮层、菜单与弹层

浮层的统一前提：宿主 `Scaffold` 的 `popupHost` 默认就是 `NexioPopupHost()`；库内的 `OverlayDialog` / `OverlayPopup` / `OverlayDropdownPopup` 通过 `renderInRootScaffold = true` 把自己挂到那上面。**不要新增第二套弹层宿主**。

### 9.1 `OverlayDialog`（居中对话框）

```kotlin
OverlayDialog(
    show = confirm,
    title = "删除这节课？",
    summary = "删除后不可恢复",
    liquidGlassBackdrop = overlayDialogBackdrop(pageBackdrop),
    enableWindowDim = true,
    onDismissRequest = { confirm = false },
    onDismissFinished = { },
) {
    // 内容：自定义行、输入框等
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton("取消", onClick = { confirm = false }, backdrop = dialogBackdrop, primary = false)
        TextButton("删除", onClick = { delete() }, backdrop = dialogBackdrop, primary = true)
    }
}
```

- 按钮**由调用方放进 content**，库不预设「确定/取消」；按钮用 `TextButton`（玻璃）或 `Button`。
- 关闭动画结束再清状态用 `onDismissFinished`；`onDismissRequest` 只负责把 `show` 置 false。
- 预测性返回默认跟随 `LocalNexioPredictiveBackEnabled`，不要在外部再拦。

### 9.2 `OverlayPopup` + `PopupColumn`（锚点弹层）

```kotlin
OverlayPopup(
    show = menu,
    onDismissRequest = { menu = false },
    onDismissFinished = { },
    alignment = PopupAlignment.End,      // Start 贴左缘 / End 贴右缘
    anchorOffsetX = PopupDefaults.AnchorOffsetX,
    anchorOffsetY = PopupDefaults.AnchorOffsetY,
    maxHeight = 320.dp,
    liquidGlassBackdrop = dialogBackdrop,
    collapseSize = triggerSize,          // 从触发区长成面板
) {
    PopupColumn { /* 行 */ }
}
```

- 面板优先向下展开、空间不足翻到锚点上方；`collapseSize` 给触发区尺寸可获得「长出来」的形变。
- 行内条目用 `Modifier.dropdownPanelEntry(...)` 可获得同款悬停/按压/滑选反馈（见 §9.6）。
- 应用内参考 `ui-shared/.../activities/HolidaySettingsScreen.kt`。

### 9.3 `BlurBottomSheet`（手机底部弹层）

```kotlin
BlurBottomSheet(
    show = sheet,
    title = "添加课程",
    dimBackground = false,                     // HyperOS 默认不压暗
    onDismissRequest = { sheet = false },
    endAction = { TextButton("保存", onClick = save, backdrop = sheetBackdrop) },
    header = { /* 常驻区：不随内容滚动，玻璃控件放这里才采不到自己 */ },
    isAlwaysExpanded = false,                  // true = 打开即满高，只能下拉关闭
    liquidGlassBackdrop = dialogBackdrop,
    contentRecordKey = "add-course",
) {
    // 可滚动内容
}
```

- 玻璃控件放在 `header` 或 `Scaffold` 之外的常驻区，否则会采样到弹层自身产生「糊上糊」。
- 弹层内的下拉/日期面板用 `BlurBottomSheet` 的嵌套能力（`LocalSheetContentBackdrop`），不要另开 `Dialog`。
- 高度档位（detent）：`BlurBottomSheetDetentState` + `Modifier.blurBottomSheetDetentHeight(state)`；多档高度（半屏/全屏）用它，不要手算 `heightIn`。
- 需要给面板描边高光时用 `Modifier.sheetRimHighlight(isDark, cornerRadius)`。

### 9.4 `BlurBottomSheetTablet`（平板右栏/居中面板）

```kotlin
BlurBottomSheetTablet(
    show = sheet,
    title = "课程详情",
    sheetMaxWidth = 560.dp,
    isBottomAligned = false,        // false = 居中卡片；true = 贴底
    onDismissRequest = { sheet = false },
    liquidGlassBackdrop = paneBackdrop,
) { /* content */ }
```

手机/平板共用一套表单时，按 `isTabletWidth()` 在 `BlurBottomSheet` 与 `BlurBottomSheetTablet` 之间切换（应用内 `AddCourseDialog` 即如此）。

### 9.5 `MorphDropdownMenu`（从圆形按钮长成菜单）

```kotlin
MorphDropdownMenu(
    show = menu,
    backdrop = pageBackdrop,
    triggerIcon = NexioIcons.More,
    triggerContentDescription = "更多",
    offsetPx = { Offset(x, y) },       // 收起态圆按钮相对父容器的位置
    expandUpward = false,              // 屏幕底部的触发器传 true
    onDismiss = { menu = false },
    onExpand = { },
    materialAlpha = 1f,
) {
    MorphDropdownMenuItem(text = "编辑") { edit() }
    MorphDropdownMenuItem(text = "删除") { remove() }
}
```

- 收起态就是一颗 42dp 玻璃圆按钮，展开成面板；**不要在外面再放一个 `IconButton`**。
- 条目统一用 `MorphDropdownMenuItem`，保证高度/分隔/按压一致。
- 应用内参考 `ui-shared/.../navigation/AppRoutes.kt`（顶栏「更多」）。

### 9.6 `OverlayDropdownPopup` / `OverlayDropdownDialog`（下拉的浮层形态）

```kotlin
OverlayDropdownPopup(
    entries = listOf(entry),
    show = dropdown,
    onDismiss = { dropdown = false },
    onDismissFinished = { },
    maxHeight = 360.dp,
    dropdownColors = DropdownDefaults.dropdownColors(),
    renderInRootScaffold = true,
    liquidGlassBackdrop = dialogBackdrop,
)

OverlayDropdownDialog(
    entry = entry,
    title = "选择重复方式",
    dialogButtonString = "完成",
    show = dialog,
    onDismiss = { dialog = false },
    onDismissFinished = { },
    dropdownColors = DropdownDefaults.dropdownColors(),
)
```

- 行内小下拉 → `OptionDropdownMenu`；浮层下拉 → `OverlayDropdownPopup`；需要标题 + 确认按钮的整屏选择 → `OverlayDropdownDialog`。
- 自定义面板里的条目：`Modifier.dropdownPanelEntry(enabled, selected, layer, action = { ... })`，滑选/按下反馈由它统一；配合 `DropdownPanelDragSelectState` + `Modifier.dropdownPanelDragSelect/slidingMask/dragTransform` 才能得到库标准的拖拽选择手感。

## 10. 导航

### 10.1 `BottomBar`（手机底部玻璃 tab，必须 backdrop）

```kotlin
BottomBar(
    items = listOf(
        BottomBarItem(icon = NexioIcons.Home, label = "课表"),
        BottomBarItem(icon = NexioIcons.Alarm, label = "今日"),
        BottomBarItem(icon = NexioIcons.GridView, label = "统计"),
    ),
    selectedIndex = tab,
    onSelect = { tab = it },
    backdrop = pageBackdrop,
)
```

- 3–5 项；`label` 建议 2 字。选中态胶囊滑块由 `CapsuleSelector` 内部驱动。
- 手机横屏底栏传 `horizontalItems = true`：页签改为「图标在左、文字在右」横排；默认 `false` 为竖排（图标在上、文字在下）。
- tab 切换只改 `selectedIndex`，页面切换动效自己做（横向 pager 或 `Crossfade` 之外的库内方案），不要重建 `BottomBar`。

### 10.2 `TabletNavigation`（平板侧栏 ⇄ 顶栏胶囊）

```kotlin
val navState = remember { TabletNavState(expanded = true, topBarMode = false) }

TabletNavigation(
    items = listOf(
        TabletNavItem(icon = NexioIcons.Home, label = "课表", inTopBar = true),
        TabletNavItem(icon = NexioIcons.Alarm, label = "今日", inTopBar = true),
        TabletNavItem(icon = NexioIcons.GridView, label = "统计", sectionTitle = "数据"),
    ),
    selectedIndex = tab,
    onSelect = { tab = it },
    backdrop = pageBackdrop,
    state = navState,
    screenCornerRadiusPx = screenCornerRadius.maxRadius,
    navigationLabel = "主导航",
    backToNow = { /* 顶栏胶囊右侧的「回到现在」 */ },
)
```

- `TabletNavState` 同时驱动「展开/折叠」与「侧栏→顶栏胶囊形变」，宿主只需改 `expanded` / `topBarMode`。
- 内容区随导航横移时，所有「按屏幕坐标采样」的玻璃都要在重绘信号里带上 `navState.samplingSignal()`，否则玻璃会漂。
- `screenCornerRadiusPx` 传实测屏幕圆角，侧栏贴边圆角才对得上。
- 应用内参考 `ui-shared/.../components/LiquidNavigationRail.kt`。

### 10.3 返回手势 `NavigationBackHandlerFor`

```kotlin
NavigationBackHandlerFor(
    enabled = canGoBack,
    onBackCompleted = { pop() },
    onBackCancelled = { /* 手势取消，通常不用做事 */ },
)
```

- 只在「自绘层级/自建页面容器」里用；用 `NexioNavStack` 时它已经内部接好，不要重复接。
- 想读手势进度做跟手动画：`val back = rememberNavigationBack()`，`back.backProgress()`（0..1 或 null）、`back.backProgressSmoothed()`、`back.backSwipeEdge()`。

### 10.4 `NexioNavStack`（页面栈转场，推荐所有二级页都用它）

```kotlin
val stack = remember { mutableStateListOf<Page>() }
val mainTransition = rememberNavTransitionState(initialValue = if (stack.isEmpty()) 0f else 1f)

MainLayerTransition(mainTransition) {
    HomeScreen()                       // 常驻底座，不参与栈
}

NexioNavStack(
    routes = stack,
    current = stack.lastOrNull(),
    direction = direction,             // NavStackDirection.Push / Pop
    lastPopped = lastPopped,           // 出栈后仍要画完退场的那一页
    routeKey = { it.id },              // 必须稳定，不要用下标
    mainTransition = mainTransition,
    screenCornerRadii = screenCornerRadii,
    onOverlayActivityChanged = { active -> /* 通知原生层是否拦截输入 */ },
    onBack = { pop() },
    predictiveBackEnabled = { true },
) { key, page ->
    PageContent(page)
}
```

**契约（不遵守观感就不同）**：

| 要求 | 原因 |
| --- | --- |
| `routes` 传只读快照，`routeKey` 稳定 | 每层 `SaveableStateHolder` 靠它恢复状态 |
| 页面根节点读 `LocalPageVisible` / `LocalContentFrozen` 暂停自身动效 | 转场途中两层都活着，不冻结会抢帧 |
| 玻璃采样读 `LocalMainLayerTranslation.dxPx` 反补坐标、读 `LocalMainLayerRedrawSignal` 在归位补一帧 | 否则主界面被推开时玻璃采歪、归位跳变 |
| `screenCornerRadii` 传实测值 | 转场中栈顶裁成圆角卡片，传 `Zero` 会露直角 |

`NavTransitionConfig` 可改 `enterMillis / exitMillis / scrimAlpha / parallax / enterEasing / exitEasing`；
改视差时 `MainLayerTransition(parallax = 同一个值)` 必须同步。派生转场对齐节奏用 `resumeOnCurveRange(...)`。

### 10.5 可折叠顶栏三件套

```kotlin
val scrollBehavior = rememberSharedScrollBehavior()   // 内部持有 CollapsibleTopAppBarState

Scaffold(
    topBar = {
        CollapsibleTopAppBar(
            title = "设置",
            largeTitle = "设置",
            scrollBehavior = scrollBehavior,
            startAction = { backdropAlpha, shadowAlpha -> /* 返回按钮 */ },
            endAction = { backdropAlpha, shadowAlpha -> /* 动作按钮 */ },
            titleStartAligned = isTabletWidth(),     // 平板让开侧栏
        )
    },
) { padding ->
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .scrollEdge(listState, scrollBehavior)   // 滚动 → 顶栏收放 + 边缘光
            .collapsibleTopInset(scrollBehavior),
        contentPadding = PaddingValues(top = topBarContentTopPadding(scrollBehavior)),
    ) { /* items */ }
}
```

- 三件套缺一不可：`rememberSharedScrollBehavior` + `Modifier.scrollEdge(state, behavior)` + 内容顶部 `topBarContentTopPadding(behavior)`。
- 顶栏按钮的 `backdropAlpha` / `shadowAlpha` 由 `startAction/endAction` 回调给出，必须透传给 `IconButton`，否则顶栏收起时按钮不会跟着变淡。
- 需要「滚动到某个位置才显示材质」时，用 `rememberTopBarMaterialState(edge = scrollBehavior.edge)` 并传给 `materialState`。

### 10.6 `ProgressiveBlurTopBar`（网页/全屏内容上的渐进模糊条）

```kotlin
ProgressiveBlurTopBar(
    backdrop = pageBackdrop,
    tintIntensity = 0.2f,
    blurAlpha = backdropAlpha,
    resampleKey = resampleKey,
    maskAlpha = { alpha },
)
```

- 用于 WebView、图片详情这类「内容顶到状态栏」的页面；普通列表页用 `CollapsibleTopAppBar`。
- `useFakeProgressiveBlur` / `useGradientMask` 一般不要手动传，让它跟随 `NexioMaterial` 档位自动降级。
- 应用内参考 `ui-shared/.../screens/CourseEditScreen.kt`。

### 10.7 滚动与触感

```kotlin
Modifier
    .scrollEdge(listState, scrollBehavior)     // 滚动边缘状态，驱动顶栏/mask
    .overScrollVertical()                      // 弹簧回弹
    .scrollEndHaptic()                         // 滚到边界/落定触感

Modifier.overScrollHorizontal()
Modifier.overScrollOutOfBound(isVertical = false)   // 内容小于容器时也能拖出回弹
```

- `scrollEdge` 必须挂在**滚动容器本身**，不是父 Box。
- 需要读取边缘状态做联动：`LocalScrollEdgeState.current` 或 `scrollBehavior.edge`（`scrolledPx` / `overScrollPx` / `atTop`）。
- 触感类型用默认 `HapticFeedbackType.TextHandleMove`；要改传参数，不要自己调 `LocalHapticFeedback`。

## 11. 动效与形变

### 11.1 `MorphTransition`（卡片 → 全屏）

最小可用结构：`morph` 常驻，按目标状态放行；源卡与浮层共享同一个 `LocalMorphSourceExclusions`。

```kotlin
data class MorphTarget(
    val rect: Rect,
    val key: MorphSourceKey,
    val snapshot: TransitionLayerSnapshot?,
)

var target by remember { mutableStateOf<MorphTarget?>(null) }

val morph = rememberMorphTransition(
    cardLeft = target?.rect?.left ?: 0f,
    cardTop = target?.rect?.top ?: 0f,
    cardWidth = target?.rect?.width ?: 0f,
    cardHeight = target?.rect?.height ?: 0f,
    screenWidth = screenW,
    screenHeight = screenH,
    screenCornerRadius = screenCornerRadii,
    startCornerRadiusDp = 16f,
    onBackStart = { /* 退出开始 */ },
    onBack = { target = null },                         // 收起播完后再清数据/卸载浮层
    sourceIds = target?.let { setOf<Any>(it.key) } ?: emptySet(),
    autoStart = target != null,
)

// 源卡片：自动登记实时几何、隐藏与点击续开
Card(modifier = Modifier.morphSourceExclusion(MorphSourceKey("course-$id", "home")))

// 底层实时页面与镜像背景
LiveMirroredMorphBackdrop(morph = morph) { MainPage() }

// 浮层：缩放/裁剪/快照底图/内容淡入/退出命中隔离开箱即用
if (target != null) {
    MorphOverlayPage(
        morph = morph,
        snapshot = target?.snapshot,
        sourceShape = ContinuousRoundedRectangle(16.dp),
        backgroundColor = NexioTheme.colorScheme.surface,
    ) {
        DetailPage(onBack = { morph.close() })
    }
}
```

- 生命周期：保持 `morph` 常驻，用 `autoStart = target != null` 放行；`sourceIds` 只在浮层存在期间非空，`target`/浮层必须在 `onBack` 回调里再清。
- 退出交接：按退出总进度（含弹簧回弹收敛）驱动，默认开启；进度达到 86% 后恢复源卡绘制，并在余下进度内把 `morphPage` 整层从 1 淡出到 0，淡出时长随实际动画时长变化，不额外拉长总时长。最后才调用 `onBack` 供宿主卸载浮层。传 `exitFade = false` 可关闭末段淡出（源卡保持隐藏到浮层卸载）。自定义根只要用 `morphPage` / `MorphOverlayPage` 即自动生效，手动 `morphClip` 根需自行应用 `morph.exitFadeAlpha`，在 `morphPage` 外单独绘制的阴影/装饰也需乘 `morph.exitFadeAlpha`。`rememberDrivenMorphTransition` 由调用方管理生命周期，不自动执行这段淡出。
- `MorphOverlayPage` 已包含 `morphPage(morph)`、`morphSnapshotBackground`、`morphContentAlpha(morph)` 与 `ExitPassthrough`。自定义层级时按顺序组合：`Modifier.fillMaxSize().morphPage(morph)` + 页面内容层 `.morphContentAlpha(morph)`，退出冻结包 `MorphExitFreeze(morph)` 或 `ExitPassthrough`。快照固定在底层（alpha 恒为 1），整个页面内容层按进度淡入淡出。
- `MorphAnimState` 字段：`bgAlpha`、`snapshotAlpha`、`contentAlpha`、`scale`、`translationX/Y`、`clipBottom`、`progress`、`gesture`、`anchorX`、`hold`。**别自己算缩放**，全读它。
- `openHold` / `exitHold` 启用「保持段」：圆角按胶囊口径取（半径 = 可见短边一半），宽度夹到不超过高，因此形状只会是竖胶囊或圆；高度长过屏宽后自动回落整宽。不传或传 0 是普通圆角插值。
- 退出用 `morph.close()`；需要「先播完再回调」传 `morph.close { after() }`。
- 源卡片快照用 `Modifier.layerBackdrop` 录制或宿主截图，不要让目标页实时渲染源卡片；贴底用 §11.2 的 `morphSnapshotBackground`，整页快捷方式用 `MorphOverlayPage`。
- 形变是「单页」转场，**不是页面栈**；多级页面用 §10.4。

### 11.2 形变快照与实时镜像背景

```kotlin
// 1) 卡片快照：整页录一遍，按源轮廓裁出卡片并冻结成纹理
val pageLayer = rememberGraphicsLayer()
val cardLayer = rememberGraphicsLayer()
val snapshot = TransitionLayerSnapshot(cardLayer)          // 可传 bounds 只取其中一块
snapshot.freezeSource()                                     // 形变开始前光栅化，suspend

// 2) 当形变页的底（外轮廓按形状贴快照，逐帧可见边界交给 morphClip）
Modifier
    .morphClip(morph)
    .morphSnapshotBackground(morph, snapshot, NexioTheme.colorScheme.background, ContinuousCapsule())

// 3) 当转场背景：直接传 morph，自动读取聚合后的背景进度与主题压暗
LiveMirroredMorphBackdrop(
    morph = morph,
    backgroundColor = NexioTheme.colorScheme.surface,
    blurRadiusDp = 12f,
) { /* 实时一级页 */ }
```

- `LiveMirroredMorphBackdrop(morph = ...)` 是推荐入口：`shrink`、`blurRadiusPx`、`dimAlpha`、深浅色压暗自动跟随，源卡隐藏由 transition 自己管理；只有独立驱动背景或需要覆盖进度时才用 `shrink = { ... }` 原重载，并自行传 `sourceIds`。
- 录制只做一次：`drawWithContent` 里用「请求号 ≠ 已录号」门控，`withFrameNanos` 等一帧确认录完；每帧重录整页会直接掉帧。
- `freezeSource()` 把活图层换成单张纹理，形变页底部用 `morphSnapshotBackground` 贴这张卡片快照；`MorphOverlayPage` 已封装这一层。
- `freezeSource()` 走 `toImageBitmap()`，Android 上是硬件位图，**只能上屏绘制**，别再喂软件 canvas。
- 原始重载直接收回调：`shrink` / `blurRadiusPx` / `dimAlpha` 只在绘制期读，不触发组合或布局；空闲时直绘不录层；模糊整屏半分辨率处理，无渲染效果平台自动跳过模糊；压暗由独立全屏层绘制，不跟缩放/模糊耦合。
- 需要单张快照按比例摆放时仍可用 `TransitionLayerImage(snapshot, modifier = ...)`（不分配、不光栅化）。

### 11.2.1 并行动画与连续打断

- **接入即天然并行**：同一 `LocalMorphSourceExclusions` 提供者下，只要组件使用 `rememberMorphTransition` 并给形变页挂 `Modifier.morphPage(morph)`，多个不同源的形变就自动组成并行组，无需调用方写协调逻辑。同组活跃形变自动聚合实时背景：`morph.backgroundScale` 取更展开（min）、`morph.backgroundBlur` 与 `morph.state.bgAlpha` 取更强（max）；层序更高（后开始或最近再次交互）且仍在过渡的形变会自动让下面的形变页通过 `morphPage` 绘制期叠上整屏模糊与压暗（模糊层在缩放层外），上层落定后自动恢复，不会把已稳定展开的父页误模糊；下层自身即使已落定，上层过渡期间仍会被压暗/模糊。重新交互（退出中反向续开）会把该形变提到层序最上，`morphPage` 按层序设置 `zIndex`，保证最新交互的页面画在最上层。背景始终是实时镜像页，不录背景快照。
- 同源连续打断天然支持：退出中点击正在退出的源卡，由 `rememberMorphTransition(sourceIds = ...)` 自动拦截并 `reopen()`，从当前位置反向续开且不触发源卡原点击；拖拽超过 8dp 不拦截，保留滚动。点开另一张源卡则天然形成并行，旧覆盖层按共享进度被上一层模糊/压暗。可选 `onReopen` 用于复位页面外部退出态。
- 自带展开/收起时钟的多卡形变页（如课程展开浮层）用 `rememberDrivenMorphTransition` 接入同一套能力：

```kotlin
val driven = rememberDrivenMorphTransition(
    cardLeft = enterRect.left, cardTop = enterRect.top,
    cardWidth = enterRect.width, cardHeight = enterRect.height,
    screenWidth = screenW, screenHeight = screenH,
    screenCornerRadius = screenCornerRadii,
    startCornerRadiusDp = 20f,
    progress = { page.value },
    closing = { closing },
    sourceIds = setOf(MorphSourceKey("course-$id", scope)),
)
ExitPassthrough(
    active = { closing },
    modifier = Modifier.fillMaxSize().morphAboveBackdrop(driven),
    live = true,
) { /* 浮层内容 */ }
```

  卡片曲线由调用方时钟驱动，库只映射实时背景/聚合/源几何；根布局挂 `Modifier.morphAboveBackdrop(morph)`，只叠上层并行形变的模糊与压暗，不缩放或裁剪自身。
- 并行/连续打断时，源卡最终大小与位置按「其他并行形变把共享背景缩了多少」自动换算（`MorphTransition.sourceScale`，无需调用方手算）；协调器外层包装根需挂 `Modifier.morphLayer(session)`（直接 morph 用 `Modifier.morphLayer(morph)`），把层序 zIndex 放在真正的兄弟节点上，避免页面内部 `morphPage` 的 zIndex 被外层包装挡住。
- 一个覆盖层要承载多个业务 payload 会话（同一页面开多个实例）时，用 `rememberParallelMorphCoordinator<T>(onSessionRemoved)` 管理会话：`open(sourceIds, payload)` 建会话，覆盖层 `session.attachMorph(morph)` 挂上形变，退出/完成调 `onExitStart(session)` / `onExitFinished(session)`；同源退出中再次 `open` 自动反向续开并移到 `sessions` 末尾（最上层），异源正常并行。它与直接 `rememberMorphTransition` 同组，`backdropScale()` / `backdropBlur()` / `backdropDim()` 可用于 `LiveMirroredMorphBackdrop`，`otherBackdropScale(session)` 对齐源卡起点。
- `rememberMorphTransition` 的 `autoStartSignal` 用于一次性的会话放行信号（如 `{ session.started }`），在协程里收集后直接放行、不触发重组；`sourceScale` 默认 1。可选 `onReopen` 用于页面外部状态在反向续开时复位。
- 动画期间允许滑动底层实时页面：路由/浮层的挡触摸层在退场时放开（如 `HostedOverlay(touchBlocked = ...)`），覆盖层内容用 `ExitPassthrough(active = ..., live = ...) { ... }` 包住——退出开始后原内容子树通过外层图层位移移出命中测试（组合与状态保留），触摸原生落到下层页面，滚动、回弹、嵌套滚动、横向切换无需转发。`live = false`（`MorphExitFreeze(morph)` 的默认行为）在退出前录一次静态帧；自带逐帧退场动画的浮层用 `live = true` 每帧重录。源卡实时几何由库按 `sourceIds` 自动跟踪（滑出视口与节点回收有兜底），只有需要换算到页面/面板局部坐标时才传 `sourceBounds` 覆盖，源卡仍按 `sourceIds` 全程隐藏。

### 11.2.2 源几何、绘制期排除与续开

- **作用域标识**：`MorphSourceKey(id, scope)` 区分不同页面/周页/日期页里的同名源；全局唯一源可直接传 id。`scope = null` 表示全局唯一。
- **源节点标记与几何**：源元素挂 `Modifier.morphSourceExclusion(key)`（按 id + scope 可用 `morphSourceExclusion(id, scope)`；一个节点对应多个源 id 用 `Modifier.morphSourceExclusions(ids)`）。库自动在读取时按 `LayoutCoordinates.localToRoot` 计算实时矩形，pager 翻页/列表滚动无回调也会跟随；完全滑出根视口后停在最后一次可见位置，节点离开组合也保留最后可用矩形。`rememberMorphTransition(sourceIds = setOf(key))` / `rememberDrivenMorphTransition(sourceIds = ...)` 直接按同一 key 解析，不用手写 `sourceBounds`。
- **自定义源节点**：不是 `morphSourceExclusion` 的节点（如逐卡录制）用 `rememberMorphSourceRegistration(key)` 创建注册，节点挂 `Modifier.morphSource(registration)`（或 `registration.updateCoordinates(coords)` / `detach()`），再将同一 key 传给 transition；`sourceBounds` 仅用于把根坐标换算到页面/面板局部坐标。
- **隐藏与续开**：`rememberMorphTransition(sourceIds = ...)` / `rememberDrivenMorphTransition(sourceIds = ...)` 登记隐藏与可续开（独立使用旧版 `LiveMirroredMorphBackdrop(sourceIds = ...)` 时也登记）；退出中点击带同 key 的源节点会消费点击并调用 `MorphTransition.reopen()`，拖拽超过 8dp 不拦截。`morphSourceExclusion` 保留原 modifier 链和 clickable；`IconButton` 的 `morphSourceExclusionId` 只排除按钮本体三层、保留外圈阴影。手动切换用 `rememberMorphSourceExclusions()` 的 `setHiddenSources(owner, ids)` / `clearHiddenSources(owner)`；`excludeSources` / `restoreSources` 仍用于快照录制，必须在绘制期外调用。`LazyColumn` / `Card` 缓存图层由库自动失效重录。
- **作用域隔离**：建议页面根用 `rememberMorphSourceExclusions()` + `CompositionLocalProvider(LocalMorphSourceExclusions provides exclusions)` 同时包住源卡与浮层；未提供时使用库内全局共享注册表，单页仍可用，但不同页面会共享同一分组。
- `Float.morphDimAlpha(isDark, lightMax = MORPH_BACKGROUND_DIM_LIGHT)` 按深浅色换算背景压暗 alpha，浅色不要直接用深色峰值 `0.5f`。
- `:gallery` 的 Morph 示例是单帧捕获 + 实时镜像背景的参考；完整并行/驱动/协调器写法见 `NexioSchedule` 中 `CourseScheduleAppOverlayLayers`、`ExpandOverlay` 与 `AppRoutes` 的接线。

### 11.3 曲线续播

```kotlin
resumeTween(from = progress.value, totalMillis = 320, easing = SecondaryPageExitEasing)
resumeTweenBack(from = p, totalMillis = 320, easing = SecondaryPageExitEasing)
resumeOnCurveRange(from, to, easing, totalDurationMillis, invertGlobal, minDurationMillis)
```

手势打断动画后不要「另开一条固定时长」的动画，用这几个函数接着原曲线跑完，速度才连续。

### 11.4 `ArcBend`（拉伸时的弧形弯折）

```kotlin
Modifier.arcBend(
    shape = ArcBendShape.InwardOutward,   // 或 RightShrink
    amplitude = { stretch * 0.3f },       // 绘制期读，避免重组
    axis = ArcBendAxis.Horizontal,
    visible = { stretch > 0f },
)
```

`InwardOutward` 的 amplitude 是无量纲比例（0.2–0.5）；`RightShrink` 是相对半径的收缩量。用于下拉刷新、拖拽拉伸的自绘容器。

### 11.5 `BgEffectBackground`（动态背景）

```kotlin
BgEffectBackground(
    dynamicBackground = LocalPageVisible.current,   // 被盖住时必须停
    isDark = NexioTheme.isDark,
    timeScale = 1f,
) { /* 页面内容 */ }
```

- `dynamicBackground` 一定要接 `LocalPageVisible`（页面栈场景再 `&& !LocalContentFrozen`），否则后台页一直跑 shader。
- 需要自定义配色时用 `BgEffectBackgroundWithPreset(presetOverride = …, timeScale = …)`；预设枚举在 `BgEffectConfig`。
- 应用内参考 `ui-shared/.../activities/weather/WeatherScreen.kt:184`。

## 12. 主题扩展与窗口圆角

### 12.1 自定义主题

```kotlin
NexioTheme(
    isDark = true,
    colorScheme = NexioDarkColorScheme.copy(primary = brand, onPrimary = Color.White),
    textStyles = NexioTextStyles(title1 = TextStyle(fontSize = 30.sp)),
    isDynamicColor = true,
) { content }
```

- 只允许**整体替换 token**，不要在控件上逐个传 `color`。
- 强制深浅色（不跟随系统）时直接传 `isDark`；控件内部读 `NexioTheme.isDark` 选材质口径，所以「宿主强制深色」也能正确着色。

### 12.2 屏幕物理圆角

```kotlin
val radii: ScreenCornerRadiiPx = /* 各平台实测，读不到传 Zero */
Modifier.clip(ScreenCornerRadiiPx.uniform(44f).toShape(density))   // 裁成屏幕外形
path.addScreenCornerRect(width, height, radii)                     // 自绘时补外形
```

- `ScreenCornerRadiiPx` 是四角像素值；`toShape(density)` 得到 `Shape`，内部已是 `ContinuousRoundedRectangle`（G2），不需要也不允许再套一层 `RoundedCornerShape`。
- 自己按同样轮廓自绘时用 `Modifier.continuousClip(...)` 或 `Path.addContinuousRoundRect(...)`，别用 `Path.addRoundRect`——弧线端点对不上屏幕物理圆角，会露边。
- 平板的 `TabletNavigation(screenCornerRadiusPx = radii.maxRadius)`、`NexioNavStack(screenCornerRadii = radii)`、`MorphTransition(screenCornerRadius = radii)` 都要传，**不要传 0** 当作「没有圆角」。

## 13. 组合配方

### 13.1 标准设置页

```kotlin
NexioTheme {
    val backdrop = rememberLayerBackdrop()
    val behavior = rememberSharedScrollBehavior()
    Scaffold(
        modifier = Modifier.layerBackdrop(backdrop),
        topBar = {
            CollapsibleTopAppBar(
                title = "设置", scrollBehavior = behavior,
                startAction = { alpha, _ ->
                    IconButton({ pop() }, backdrop, NexioIcons.ChevronBackward, "返回", backdropAlpha = alpha)
                },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().scrollEdge(listState, behavior),
            contentPadding = PaddingValues(top = topBarContentTopPadding(behavior), bottom = 24.dp),
        ) {
            item { SmallTitle("外观") }
            item {
                SwitchPreference(
                    checked = dark, onCheckedChange = { dark = it },
                    title = "深色模式",
                )
            }
            item { HorizontalDivider() }
            item {
                ArrowPreference(
                    title = "字体大小",
                    onClick = { nav.push(FontSize) },
                    endActions = { NexioText("标准", style = NexioTheme.textStyles.footnote1) },
                )
            }
            item { HorizontalDivider() }
            item { SmallTitle("数据") }
            item { ArrowPreference(title = "备份与恢复", onClick = { nav.push(Backup) }) }
        }
    }
}
```

### 13.2 底部弹层表单

```kotlin
BlurBottomSheet(
    show = sheet,
    title = "添加课程",
    onDismissRequest = { sheet = false },
    endAction = {
        TextButton("保存", onClick = ::save, backdrop = sheetBackdrop, enabled = valid)
    },
    header = { /* 名称输入等常驻区 */ },
    liquidGlassBackdrop = overlayDialogBackdrop(pageBackdrop),
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        ArrowPreference(
            title = "上课时间",
            onClick = { pickTime = true },
            endActions = { NexioText(timeText, style = NexioTheme.textStyles.footnote1) },
        )
        HorizontalDivider()
        OptionDropdownMenu(entry = weekEntry, title = "周次")
        HorizontalDivider()
        SwitchPreference(checked = remind, onCheckedChange = { remind = it }, title = "上课提醒")
    }
}
```

### 13.3 详情页形变（卡片 → 全屏）

1. 卡片点击时记录 `rect` 与卡片快照，设置 `target = MorphTarget(rect, MorphSourceKey(id, scope), snapshot)`。
2. 宿主常驻 `rememberMorphTransition(...)`，`autoStart = target != null`，`sourceIds` 只在 `target != null` 时非空；源卡挂 `Modifier.morphSourceExclusion(key)`。
3. 底层页面用 `LiveMirroredMorphBackdrop(morph = morph)`；浮层用 `MorphOverlayPage(morph = morph, snapshot = ..., sourceShape = ..., backgroundColor = ...) { DetailPage() }`。
4. 返回：内部返回按钮调 `morph.close()`；收紧时在 `onBack` 里把 `target = null` 并卸载浮层。预测返回由 `rememberNavigationBack`/`NavigationBackHandlerFor` 接管，若宿主已有返回拦截请在页面内 `interceptBack` 里处理。

### 13.4 页面栈

见 §10.4。要点：主界面用 `MainLayerTransition` 包住、栈用 `NexioNavStack`、`routeKey` 稳定、页面读两个信号。

### 13.5 平板分栏

```kotlin
Row(Modifier.fillMaxSize()) {
    TabletNavigation(items, selected, onSelect, pageBackdrop, navState, screenCornerRadiusPx = radii.maxRadius)
    Box(Modifier.weight(1f)) {
        when (selected) {
            0 -> CoursePane()
            1 -> TodayPane()
        }
    }
}
// 详情用 BlurBottomSheetTablet 或右侧内嵌 MorphTransition(embedded = true)
```

### 13.6 确认对话框

```kotlin
OverlayDialog(
    show = confirm,
    title = "退出登录？",
    summary = "本地数据会保留",
    liquidGlassBackdrop = overlayDialogBackdrop(pageBackdrop),
    onDismissRequest = { confirm = false },
    onDismissFinished = { },
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton("取消", onClick = { confirm = false }, backdrop = dialogBackdrop, primary = false)
        TextButton("退出", onClick = ::logout, backdrop = dialogBackdrop, primary = true)
    }
}
```

## 14. 反模式（红线）

1. **用 Material3 `Button` / `Switch` / `Slider` / `TextField` / `AlertDialog` / `DropdownMenu` 顶替库内控件** —— 光照、按压、圆角、字重全部不一致。
2. **`NexioTheme` 之外取色**：`Color(0xFF3482FF)`、`MaterialTheme.colorScheme.*` 都是错的。
3. **`Text` 代替 `NexioText`**（除与 Material 混排的三方组件内部文本）。
4. **圆角不走 G2**：`RoundedCornerShape`、`CircleShape`、`Modifier.clip(RoundedCornerShape(...))`、`drawRoundRect`、`Path.addRoundRect` 全部禁止，一律 `continuousClip` / `continuousSurface` / `ContinuousRoundedRectangle` / `ContinuousCapsule`（§2.5.1）。
5. **玻璃组件不传 backdrop 或每层新建 backdrop**：同一页面必须共用一个 `rememberLayerBackdrop()`。
6. **自己写页面切换动画**（`AnimatedContent` / `Crossfade` / 手搓 translate）代替 `NexioNavStack`；自己写卡片放大代替 `MorphTransition`。
7. **自己接 `BackHandler`** 而与 `NexioNavStack` / `NavigationBackHandlerFor` 抢返回。
8. **弹层不走 `Scaffold.popupHost`**，或再放一个 `NexioPopupHost`。
9. **玻璃叠玻璃**：卡片里再放 `IconButton` 玻璃按钮时，先确认采样层是页面层而不是卡片层，否则模糊会糊成一团；层级深时改用 `FlatIconButton`。
10. **硬编码模糊/半透明**：`blur(16.dp)`、`alpha = 0.6f` 之类应来自 `NexioMaterial` 或主题 token。
11. **在 `commonMain` 写平台分支**，或用 `expect/actual` 之外的反射取平台能力。
12. **`show = true/false` 直接删节点**：弹层/形变必须先置 `show = false`，等 `onDismissFinished` / `onBack` 再清数据，否则退场动画被截断。
13. **给 `NexioNavStack` 传 `screenCornerRadii = Zero`**：转场中栈顶会露直角。

## 15. 组件速查表

| 包 | 入口 | 必备参数 / 备注 |
| --- | --- | --- |
| `theme` | `NexioTheme` / `NexioTheme.colorScheme` / `NexioTheme.textStyles` | 根节点必须有 |
| `scaffold` | `Scaffold` | `content: (PaddingValues) -> Unit`，内置 `NexioPopupHost` |
| `surface` | `Surface` | 面板/可点击面板 |
| `card` | `Card` / `CardDefaults` / `PressFeedbackType` | `onClick` 重载才有按压 |
| `cardexpand` | `CardExpand` / `Modifier.cardContentSize()` | 卡片内展开区 |
| `text` | `NexioText` | 唯一文本入口 |
| `divider` | `HorizontalDivider` / `VerticalDivider` / `DividerDefaults` | 默认 0.8dp、6% 黑 / 10% 白，别传参 |
| `smalltitle` | `SmallTitle` | 分组标题 |
| `button` | `Button` / `FlatTextButton` / `FlatIconButton` / `ButtonDefaults` | `TextButton` 在 `textbutton` 包 |
| `textbutton` | `TextButton` | `backdrop: GlassBackdrop` |
| `iconbutton` | `IconButton` | `backdrop` + `icon`/`content` + `contentDescription` |
| `switch` | `Switch` / `SwitchDefaults` | `onCheckedChange` 可空 |
| `checkbox` | `Checkbox` / `CheckboxDefaults` | `state: ToggleableState` + `onClick` |
| `slider` | `Slider` / `SliderDefaults` | 关键点吸附用 `keyPoints` |
| `segmentedcontrol` | `SegmentedControl` | `backdrop` + 短文案 options |
| `numberpicker` | `NumberPicker` | `range` + `label` |
| `daterangecalendar` | `DateRangeCalendar` / `DualDateCalendar` / `CalendarStrings` | 文案全部走 `strings` |
| `colorpalette` | `ColorPalette` / `HsvAlphaSlider` | 成对使用 |
| `basiccomponent` | `BasicComponent` / `BasicComponentDefaults` | 所有偏好项的底层 |
| `arrowpreference` | `ArrowPreference` | 跳转行 |
| `switchpreference` | `SwitchPreference` | 整行可点 |
| `checkboxpreference` | `CheckboxPreference` / `CheckboxLocation` | 整行可点 |
| `dropdown` | `OptionDropdownMenu` / `DropdownEntry` / `DropdownItem` | `children` 建子菜单 |
| `dropdown`（低层） | `MorphDropdownMenu` / `MorphDropdownMenuItem` / `Modifier.dropdownPanelEntry` | 形变菜单必须传 `backdrop` |
| `searchbar` | `SearchBar` / `InputField` | 两者成对；结果放 `content` |
| `progressbar` | `ProgressBar` | `progress = null` 不确定态 |
| `progressindicator` | `Linear`/`Circular`/`InfiniteProgressIndicator` | 持续任务用 Infinite |
| `ripple` | `WaterRippleOverlay` / `supportsWaterRipple()` | 调用方驱动 `Animatable` |
| `overlaydialog` | `OverlayDialog` / `overlayDialogBackdrop()` | 按钮由 content 提供 |
| `overlaypopup` | `OverlayPopup` / `PopupColumn` / `PopupAlignment` | 锚点弹层 |
| `blurbottomsheet` | `BlurBottomSheet` / `BlurBottomSheetTablet` / `BlurBottomSheetDetentState` | 玻璃控件放 `header` |
| `overlaydialog`（低层） | `NexioPopupHost` | `Scaffold` 已内置 |
| `bottombar` | `BottomBar` / `BottomBarItem` | `backdrop` 必填 |
| `tabletnav` | `TabletNavigation` / `TabletNavState` / `TabletNavItem` | 采样信号 `samplingSignal()` |
| `navigationback` | `NavigationBackHandlerFor` / `rememberNavigationBack` | 不要与 `NexioNavStack` 重复接 |
| `navstack` | `NexioNavStack` / `MainLayerTransition` / `NavTransitionConfig` / `resumeOnCurveRange` | 见 §10.4 契约 |
| `navstack`（信号） | `LocalPageVisible` / `LocalContentFrozen` / `LocalMainLayerTranslation` / `LocalMainLayerRedrawSignal` / `Modifier.skipDrawWhen` | 页面内容与玻璃采样必须读 |
| `navstack`（裁剪） | `Modifier.clipDuringTransition` / `clipScreenCorners` | 自绘转场复用 |
| `topappbar` | `CollapsibleTopAppBar` / `rememberSharedScrollBehavior` / `Modifier.scrollEdge` / `topBarContentTopPadding` | 三件套 |
| `topbarmaterial` | `rememberTopBarMaterialState` | 材质随滚动显隐 |
| `progressiveblurtopbar` | `ProgressiveBlurTopBar` | 全屏内容页 |
| `motion` | `rememberMorphTransition` / `rememberDrivenMorphTransition` / `rememberParallelMorphCoordinator` / `MorphSourceKey` / `morphSourceExclusion` / `rememberMorphSourceRegistration` / `morphSource` / `morphPage` / `MorphOverlayPage` / `morphAboveBackdrop` / `morphClip` / `morphSnapshotBackground` / `LiveMirroredMorphBackdrop` / `rememberMorphSourceExclusions` / `resumeOnCurve*` / `arcBend` | 形变、自动并行、实时镜像背景、覆盖层模糊压暗、源几何/排除、快照背景与曲线 |
| `anim` | `folmeSpring(damping, response)` | 唯一弹簧工厂 |
| `scrolledge` / `overscroll` / `scrollhaptic` | `Modifier.scrollEdge` / `overScroll*` / `scrollEndHaptic` | 挂滚动容器 |
| `background` | `BgEffectBackground` / `BgEffectBackgroundWithPreset` / `BgEffectConfig` | `dynamicBackground` 接可见性 |
| `material` | `NexioMaterial` / `NexioMaterialLevel` / `NexioGlassStyle` | 全局材质档 |
| `window` | `ScreenCornerRadiiPx` / `toShape` / `addScreenCornerRect` | 圆角逐层传，`toShape` 已是 G2 |
| `softglass.shape` | `ContinuousRoundedRectangle` / `ContinuousCapsule` / `continuousClip` / `continuousSurface` / `continuousBackground` / `continuousBorder` | **唯一允许的圆角来源**（G2） |
| `softglass.backdrop` | `rememberLayerBackdrop` / `Modifier.layerBackdrop` / `LayerBackdrop.contentVersion` | 玻璃的采样层，详见 §2.5.2 |
| `pressfeedback` | `SinkFeedback` | 自定义 clickable 的按压指示器 |
| `icon` | `NexioIcons.*`（含 `Light`/`Normal`/`Regular`/`Medium`/`Demibold`） | 别自造矢量 |
| `color` | `Color.toHsv()` / `Hsv` | 取色器回填 |
| `couigradientblur` | `CouiGradientDirection` | 低层，一般不直接用 |

## 16. 构建与平台

- 依赖坐标：`com.github.HaoZai000.NexioUI:nexioui:<version>`（JitPack），与 SoftGlass 同仓构建；本地有源码时用 `includeBuild` 复合构建。
- `softglass` 由本库以 `api` 传递，下游不用单独声明；G2 形状的导入前缀是 `com.haooz.softglass.shape`（`ContinuousRoundedRectangle` / `ContinuousCapsule` / `continuousClip` / `continuousSurface` / `continuousBackground` / `continuousBorder`），采样层在 `com.haooz.softglass.backdrop.backdrops`（`rememberLayerBackdrop` / `Modifier.layerBackdrop`；接口 `GlassBackdrop` 在 `com.haooz.softglass.backdrop`，这两个包别混）。
- Android `compileSdk` 必须 ≥ 37（AAR 内 `minCompileSdk=37`），`minSdk 26`；Desktop 构建用 JDK 17+；iOS 15+。
- 鸿蒙没有独立制品：`ohos/nexioui` 变体直接编译本仓库 `commonMain` + `skikoMain` 源码，并 mock `androidx.navigationevent`（返回键由宿主 BackDispatcher 消费）。
- 所有新组件必须写在 `commonMain`；平台差异只允许 `expect/actual`，且 `actual` 放在 `androidMain` / `skikoMain`（`jvmMain`、`iosMain` 继承）。
- `wasmJs` 目标已开（默认开，`-Pnexioui.wasm=false` 可关）：`wasmJsMain` 也继承 `skikoMain`，所以 JVM / iOS / Web 共用同一份 Skiko 实现；只有 overscroll 这类平台判断需要 `Platform.wasm.kt`。
- `:gallery` 是 Compose for Web 的组件画廊（wasmJs），由 `.github/workflows/gallery.yml` 发布到 GitHub Pages；画廊里放的是真组件，改完库重新构建即可看到新样子（构建命令 `./gradlew :gallery:wasmJsBrowserDistribution`）。
- **发版流程（改代码后要发新版时照此执行）**：
  1. 更新版本与文档：`nexioui/build.gradle.kts` 的 `version`、`CHANGELOG.md` 新增版本段、`README.md` 的状态与坐标；SoftGlass 有改动时同步 `gradle/libs.versions.toml`、`.github/workflows/ci.yml` 的 softglass `ref` 与 README。
  2. 两仓库分别提交 `chore(release): …`，打与版本号同名的轻量 tag（如 `0.1.14`），`git push origin main` + 推 tag；JitPack 按 tag 自动产出 android / jvm，用 `https://jitpack.io/api/builds/com.github.HaoZai000.NexioUI/<tag>` 确认 `status: ok`。
  3. iOS 变体（JitPack 编不了）：命令行默认没有 java，先 `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`。把两仓库的 `group` 临时改为 JitPack 坐标（`com.github.HaoZai000.NexioUI` / `com.github.HaoZai000.SoftGlass`），分别 `./gradlew publishToMavenLocal -Dmaven.repo.local=<临时目录> -Psoftglass.wasm=false`（softglass）与 `./gradlew :nexioui:publishToMavenLocal -Dmaven.repo.local=<临时目录> -Pnexioui.wasm=false`，**记得还原 group**（`git checkout --`）。再把临时目录内容推到 NexioUI 仓库的孤儿分支 `maven-repo`（保留该分支根 README 与旧版本目录），公共仓库地址与下游用法见 README「iOS 制品」段。
