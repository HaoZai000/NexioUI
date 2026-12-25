# NexioUI AI 使用手册

给代码生成代理看的调用手册：写界面时直接照这里的 API、参数和结构调用，不要临场发明组件或手搓同款效果。

- 包根：`com.haooz.nexioui.*`，全部在 `commonMain`。
- 玻璃与圆角几何来自 SoftGlass：`com.haooz.softglass.backdrop` / `.backdrop.backdrops` / `.shape`；NexioUI 已通过 `api` 传递，不用单独声明。
- 完整业务接入参考：`NexioSchedule/ui-shared`。

## 0. 硬规则

1. 根节点必须包 `NexioTheme`。
2. 页面骨架必须用 `Scaffold`；`Scaffold` 默认内置 `NexioPopupHost`，不要重复放。
3. 文本：库入口是 `NexioText`；NexioSchedule 业务页统一用应用层 `ui.components.text.material.Text` / `text.miuix.Text`（都委托 `NexioText`，保留文字变化过渡），不要直接 import `NexioText`。颜色用 `NexioTheme.colorScheme`；正文/标题优先 `NexioTheme.textStyles`，设计稿要求时允许 `fontSize` / `fontWeight` 微调（如列表摘要 14.5sp、底栏标签 11sp），不要另造全局 TextStyle。
4. 玻璃采样层：页面内容用 `val pageBackdrop = rememberLayerBackdrop()` + `Modifier.layerBackdrop(pageBackdrop)` 录制；顶栏/浮层按钮传这个引用，`OverlayDialog` / `OverlayPopup` 等传 `overlayDialogBackdrop(pageBackdrop)`（应用里常叫 `dialogBackdrop`）。不要传 `null`，也不要在每层新建。
5. 圆角只用 G2：`continuousClip` / `continuousSurface` / `ContinuousRoundedRectangle` / `ContinuousCapsule`。
6. 弹窗、菜单、底部弹层只用库内组件；不要用 Material3 / foundation 的 `AlertDialog`、`DropdownMenu`、`Dialog`。
7. 返回只用 `NexioNavStack` 或 `NavigationBackHandlerFor`；不要手写 `BackHandler`。
8. 弹层/形变关闭：先 `show = false` / `morph.close()`，等 `onDismissFinished` / `onBack` 再卸载数据。
9. 业务代码只在 `commonMain` 写，不写平台分支；平台差异走 `expect/actual` 或参数注入。
10. 形变是否落定、是否撤销压暗/模糊/覆盖态，用 `progress >= 1f` 或“动画器真正停止”判断，禁止用 `0.999f` 近似。
11. 不要用 Material3 组件或自己画库内已有控件（按钮、开关、滑块、输入框、顶栏、底栏、弹层等）。

## 1. 最小骨架

```kotlin
@Composable
fun App() {
    NexioTheme(isDark = isSystemInDarkTheme()) {
        val pageBackdrop = rememberLayerBackdrop()
        val scrollBehavior = rememberSharedScrollBehavior()
        val listState = rememberLazyListState()
        val material = rememberTopBarMaterialState(scrollBehavior)

        CompositionLocalProvider(LocalScrollEdgeState provides scrollBehavior.edge) {
            Scaffold(
                modifier = Modifier.background(NexioTheme.colorScheme.surface),
                topBar = {},
            ) { _ ->
                Box(Modifier.fillMaxSize()) {
                    // 采样层只包内容：顶栏与浮层在层外，避免玻璃采到自己
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(pageBackdrop, recordKey = "home"),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .scrollEdge(listState, scrollBehavior)
                                .collapsibleTopInset(scrollBehavior),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = topBarContentTopPadding(scrollBehavior),
                                bottom = 24.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item { Card { NexioText("今天没有课", style = NexioTheme.textStyles.body2) } }
                        }
                    }
                    ProgressiveBlurTopBar(backdrop = pageBackdrop) {
                        CollapsibleTopAppBar(
                            title = "课程表",
                            scrollBehavior = scrollBehavior,
                            materialState = material,
                            contentPadding = {},
                            endAction = { backdropAlpha, shadowAlpha ->
                                IconButton(
                                    onClick = { },
                                    backdrop = pageBackdrop,
                                    icon = NexioIcons.Add,
                                    contentDescription = "添加",
                                    backdropAlpha = backdropAlpha,
                                    shadowAlpha = shadowAlpha,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
```

- NexioSchedule 业务页优先直接套应用层 `DocumentPageScaffold` / `PageHeaderContent`；它已处理内容采样层、顶栏玻璃兄弟层、滚动重录与 `LocalScrollEdgeState`，不要另写一份。
- 不要把 `Modifier.layerBackdrop` 挂在 `Scaffold` 根上，否则顶栏玻璃按钮在自身采样子树内。
- 使用可折叠顶栏三件套时用 `topBarContentTopPadding` + `collapsibleTopInset` 算顶部，不要重复叠加 `padding(padding)`。
- 整页只有一个录制层：`rememberLayerBackdrop()` + 内容容器 `Modifier.layerBackdrop(pageBackdrop)`；弹窗传 `overlayDialogBackdrop(pageBackdrop)`。

## 2. 全局约定

### 2.1 主题

```kotlin
NexioTheme(
    isDark = isSystemInDarkTheme(),
    colorScheme = if (isDark) NexioDarkColorScheme else NexioLightColorScheme,
    textStyles = NexioTextStyles(),
    isDynamicColor = false,
) { /* content */ }
```

常用 token：

| token | 用途 |
| --- | --- |
| `primary` / `onPrimary` | 主操作、选中态 |
| `primaryContainer` / `onPrimaryContainer` | 强调块 |
| `background` / `onBackground` | 页面底色 / 正文 |
| `surface` / `onSurface` | 卡片、面板、顶栏 |
| `surfaceVariant` / `onSurfaceVariant` | 次级容器 / 次要文字 |
| `onSurfaceVariantSummary` / `onSurfaceVariantActions` | 说明文字 / 右侧动作 |
| `outline` / `dividerLine` | 描边 / 分割线 |
| `disabledPrimaryButton` / `disabledSecondaryVariant` / `disabledOnPrimary` | 禁用态 |

### 2.2 文字

```kotlin
NexioText("标题", style = NexioTheme.textStyles.title4)
NexioText("正文", style = NexioTheme.textStyles.main)
NexioText("说明", style = NexioTheme.textStyles.footnote1, color = NexioTheme.colorScheme.onSurfaceVariant)
```

| 档位 | 字号 | 场景 |
| --- | --- | --- |
| `title1/2/3/4` | 32 / 24 / 20 / 18sp | 大标题、页面标题、卡片标题 |
| `headline1/2` | 17 / 16sp | 列表主文字、按钮文案 |
| `main` / `paragraph` | 17sp | 正文 |
| `body1/2` | 16 / 14sp | 次级正文 |
| `subtitle` | 14sp 加粗 | 分组标题 |
| `footnote1/2` | 13 / 11sp | 说明、角标 |
| `button` | 17sp | 按钮文字 |

- 正文/说明优先套 `textStyles`；应用内常见列表摘要用 `fontSize = 14.5.sp` + `onSurfaceVariantActions`，底栏标签 `11.sp`，可按设计稿微调，但不要新增全局 TextStyle。
- 富文本用 `NexioText(AnnotatedString, ...)`（应用层 `Text` 同样支持），不要拼多个 `Text`。

### 2.3 间距与圆角

| 项 | 值 |
| --- | --- |
| 页面水平留白 | 手机 16dp / 平板 20dp |
| 卡片间距 | 12dp |
| 卡片圆角 | `CardDefaults.CornerRadius`（20dp） |
| 按钮圆角 | `ButtonDefaults.CornerRadius`（16dp） |
| 玻璃图标按钮 | `IconButtonDefaults.ButtonHeight`（42dp 圆） |
| 行内方块按钮 | `FlatIconButtonDefaults`（40dp） |

只允许用 SoftGlass G2 形状：

```kotlin
import com.haooz.softglass.shape.*

Modifier.continuousClip(20.dp)
Modifier.continuousSurface(color, 20.dp)
Modifier.continuousBackground(color, 20.dp)
Modifier.continuousBorder(1.dp, color, 20.dp)
ContinuousRoundedRectangle(20.dp)
ContinuousCapsule()
ContinuousRoundedRectangle(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
```

禁止：`RoundedCornerShape`、`CircleShape`、`Modifier.clip(RoundedCornerShape(...))`、`drawRoundRect`、`Path.addRoundRect`。半径优先取组件默认值，不要另造。

### 2.4 图标

```kotlin
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.extended.Add      // 扩展图标必须显式 import 对应文件
import com.haooz.nexioui.icon.basic.Search      // Basic 图标从 icon.basic 导入

NexioIcons.Add
NexioIcons.Light.Add
NexioIcons.Medium.Add
NexioIcons.Basic.Search
```

- 图标是扩展属性：用哪个图标就 import 那个图标文件；`Basic.*` 在 `com.haooz.nexioui.icon.basic`，其余在 `com.haooz.nexioui.icon.extended`（应用内 `NexioIcons.Normal.Close`、`NexioIcons.Basic.Check`、`NexioIcons.Album` 都是这么导进来的）。
- 直接传给 `IconButton(icon = ...)` / `Icon(...)`；尺寸用 `IconButtonDefaults.IconSize`、行内 20dp、标题旁 23dp。
- 先查已有图标：`Add` / `Normal.Close` / `ChevronBackward` / `ChevronForward` / `More` / `Normal.Search` / `Delete` / `Edit` / `Basic.Check` / `Basic.ArrowRight` / `Basic.ArrowUpDown` / `Basic.Sidebar` / `Filter` / `GridView` / `ListView` / `Album` / `Months` / `Settings`；不要自造矢量。

### 2.5 玻璃材质

采样层：

```kotlin
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop

val pageBackdrop = rememberLayerBackdrop()
Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop)) { content() }

val dialogBackdrop = overlayDialogBackdrop(pageBackdrop)
```

- 包名：`rememberLayerBackdrop` / `layerBackdrop` 在 `com.haooz.softglass.backdrop.backdrops`；接口 `GlassBackdrop` 在 `com.haooz.softglass.backdrop`。
- 下文示例里的 `dialogBackdrop` 一律指 `overlayDialogBackdrop(pageBackdrop)`；顶栏/普通控件用 `pageBackdrop`，弹窗/浮层用 `dialogBackdrop`。
- `Modifier.layerBackdrop` 只挂内容容器，不挂 `Scaffold` 根；玻璃节点必须在录制层的兄弟或更外层，不能画在它采样的子树里。
- 使用了 `recordKey` 时，滚动/动画必须通过 `mustRecord` 或把状态并入 key 触发重录；lambda 用 `remember` 包住（`DocumentPageScaffold` 已内置）。
- 必须传 `backdrop` 的组件：`IconButton`、`TextButton`、`SegmentedControl`、`BottomBar`、`ProgressiveBlurTopBar`、`MorphDropdownMenu`、`TabletNavigation`、`SearchBar`，传页面录制层 `pageBackdrop`。
- `OverlayDialog`、`OverlayPopup`、`OverlayDropdownPopup`、`BlurBottomSheet` 传 `overlayDialogBackdrop(pageBackdrop)`（或依赖默认 `LocalOverlayDialogBackdrop`）；弹层内再开弹层时自动切到弹层自己的采样层。

材质档：

```kotlin
NexioMaterial.level = NexioMaterialLevel.Soft   // Soft / Liquid / Frosted / None
NexioMaterial.glassBlurDp()
NexioMaterial.glassEffectsEnabled()
```

- 模糊半径、底色 alpha、折射统一从 `NexioMaterial` 读，不在调用点写死。
- 自定义玻璃样式传 `baseStyle = NexioMaterial.chromeGlassStyle(isDark = NexioTheme.isDark)`，不要另起 `GlassPreset`。

融球 / 高光 / 阴影：

- 标准控件已内置接入，业务侧不要再包 `GlassMeltGroup`。
- 自定义 shader 玻璃不要开 `melt`；嵌在另一块玻璃里的控件也不参与融球。
- 投影用 `Modifier.glassShadow(...)`；按压高光用 `InteractiveHighlight` + `ProvideGlassPressLight`，不要自己 `drawBehind`。

### 2.6 动效

```kotlin
folmeSpring<Float>(damping = 1f, response = 0.3f)
OobeQuartOutSoftStartEasing
SecondaryPageExitEasing
OobeCubicOutEasing / OobeQuartOutEasing / OobeFifthpowerOutEasing
resumeTween(from, totalMillis, easing)
```

- 库内弹簧用 `folmeSpring(damping, response)`；业务侧优先复用已有 `*Spec` 常量，确需自定义用 `spring(dampingRatio, stiffness)`，不要手写 `CubicBezierEasing`。
- 形变时长用 `MORPH_OPEN_MILLIS` 等库常量。

### 2.7 无障碍

- `IconButton` 的 `contentDescription` 必填，纯装饰图标传 `null`。
- 可点击容器传 `onClickLabel` / `role = Role.Button`。

## 3. 容器

### 3.1 Scaffold

```kotlin
Scaffold(
    topBar = { /* ... */ },
    bottomBar = { /* ... */ },
    floatingActionButton = { /* ... */ },
    floatingActionButtonPosition = FabPosition.End,
    floatingToolbar = { /* ... */ },
    floatingToolbarPosition = ToolbarPosition.BottomCenter,
    snackbarHost = { /* ... */ },
    popupHost = { NexioPopupHost() }, // 默认值，不要改
    containerColor = NexioTheme.colorScheme.surface,
    contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
) { padding -> /* 消费 padding */ }
```

- 一个页面只放一个 `Scaffold`；分栏右栏可用独立 `Scaffold`，`renderInRootScaffold = true` 的弹层仍挂根 Scaffold。

### 3.2 Surface / Card

```kotlin
Surface(color = NexioTheme.colorScheme.surface) { /* 面板 */ }
Surface(onClick = { }, shape = SurfaceDefaults.Shape) { /* 可点击面板 */ }
```

```kotlin
Card {
    NexioText("高等数学", style = NexioTheme.textStyles.headline1)
}

Card(
    onClick = { open() },
    showIndication = true,
    pressFeedbackType = PressFeedbackType.Sink,
    holdDownState = pressed,
    insideMargin = PaddingValues(16.dp),
    cornerRadius = CardDefaults.CornerRadius,
    colors = CardDefaults.defaultColors(color = cardColor),
) { /* ColumnScope */ }
```

- `Card(onClick=)` 默认 `showIndication = false`、`pressFeedbackType = None`，也就是默认没有明显按压反馈；需要亮起/水波传 `showIndication = true`，需要下沉传 `pressFeedbackType = PressFeedbackType.Sink`（应用里两者常同时传）。
- `Surface(onClick=)` 默认使用 `LocalIndication`，已有点击反馈。
- 裸 `Modifier.clickable` 需要自定义反馈时，`indication` 传 `NexioIndication(...)` 或 `SinkFeedback()`（主题默认 `LocalIndication` 已是 `NexioIndication`），不要用 Material ripple。
- 两者都不要再额外套 `Modifier.clickable`；卡片内边距用 `insideMargin`（应用列表明细卡片常用 `PaddingValues(0.dp)`，行内容自己控 padding），内容槽为 `ColumnScope`。

### 3.3 CardExpand / Divider / SmallTitle

```kotlin
CardExpand(visible = expanded, expandFrom = Alignment.Top, fade = true) { /* 展开内容 */ }

HorizontalDivider()
VerticalDivider(modifier = Modifier.height(20.dp))

SmallTitle("外观")
```

- `CardExpand` 配合外层卡片 `Modifier.cardContentSize()`，不要自己 `AnimatedVisibility`。
- 分割线默认不传参，需要内缩只加 `Modifier.padding(...)`；弱分隔线可传 `color = colors.outline.copy(alpha = 0.2f)`，胶囊竖线可传 `thickness` + `color`（如 `CampusUpdateScreen` / `CustomizeScheduleScreen` 的特例）。
- `SmallTitle` 用作设置分组标题。

## 4. 文本

```kotlin
NexioText(
    text = "第 3 周",
    style = NexioTheme.textStyles.footnote1,
    color = NexioTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)
```

- 库入口是 `NexioText`；NexioSchedule 业务页统一 import 应用层 `text.material.Text` 或 `text.miuix.Text`（都委托 `NexioText`），不要直接 import `NexioText`。
- 颜色用 `colorScheme`；正文/说明优先 `textStyles`，按设计稿允许用 `fontSize` / `fontWeight` 微调，但不要另造全局 TextStyle。

## 5. 按钮

选择顺序：主/次页面操作 → `TextButton` 或 `Button`；纯图标 → `IconButton`（玻璃）；工具栏/行内 → `FlatIconButton`；文字链 → `FlatTextButton`。

### 5.1 Button

```kotlin
Button(
    onClick = { save() },
    colors = ButtonDefaults.buttonColorsPrimary(), // 默认是中性按钮
) {
    Icon(NexioIcons.Basic.Check, contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(6.dp))
    NexioText("保存", style = NexioTheme.textStyles.button)
}
```

内容槽是 `RowScope`；文字颜色由 `colors` 决定，不再手动设色。底部主操作常配 `modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)`。

### 5.2 TextButton（必须 backdrop）

```kotlin
TextButton(text = "开始导入", onClick = { }, backdrop = pageBackdrop, primary = true)
TextButton(text = "取消", onClick = { }, backdrop = pageBackdrop, primary = false)
```

- `TextButton` 是玻璃胶囊按钮，用于页面底部主操作（应用里 `BottomActionButton` 即封装它）。
- 弹窗里的取消/确认不用 `TextButton`，用下节 `FlatTextButton`，避免在弹层里再叠一层玻璃。

### 5.3 FlatTextButton / FlatIconButton

```kotlin
FlatTextButton(text = "全部", onClick = { }, colors = ButtonDefaults.textButtonColors())
FlatTextButton(text = "确定", onClick = { save() }, colors = ButtonDefaults.textButtonColorsPrimary())
FlatTextButton(text = "删除", onClick = { remove() }, textColor = Color(0xFFF44336))
FlatIconButton(onClick = { }, backgroundColor = NexioTheme.colorScheme.surfaceVariant) {
    Icon(NexioIcons.More, contentDescription = "更多")
}
```

用于已有卡片/面板/弹窗之上，避免玻璃叠玻璃；弹窗底部两个按钮用 `Modifier.weight(1f)` 等宽。

### 5.4 IconButton（必须 backdrop）

```kotlin
IconButton(
    onClick = { },
    backdrop = pageBackdrop,
    icon = NexioIcons.Add,
    contentDescription = "添加",
    backdropAlpha = backdropAlpha,
    shadowAlpha = shadowAlpha,
    iconSize = IconButtonDefaults.IconSize,
)

// 页面顶栏返回按钮（DocumentPageScaffold 标准写法）
IconButton(
    onClick = onBack,
    backdrop = pageBackdrop,
    icon = NexioIcons.ChevronBackward,
    contentDescription = "返回",
    performHapticFeedback = false,
    iconSize = 25.dp,
    iconOffset = DpOffset(x = (-2).dp, y = 0.dp),
    backdropAlpha = backdropAlpha,
    shadowAlpha = shadowAlpha,
)

IconButton(
    onClick = { },
    backdrop = pageBackdrop,
    contentDescription = "切换",
) { /* 自定义内容 */ }
```

- 顶栏按钮必须透传 `startAction/endAction` 给的 `backdropAlpha` / `shadowAlpha`，不要写死 `1f`。

## 6. 选择与输入

### 6.1 Switch / Checkbox

```kotlin
Switch(checked = dark, onCheckedChange = { dark = it })
Switch(checked = value, onCheckedChange = null, enabled = false)

Checkbox(
    state = if (done) ToggleableState.On else ToggleableState.Off,
    onClick = { done = !done },
    colors = CheckboxDefaults.colors(),
    enabled = true,
)
```

- 颜色用 `SwitchDefaults.colors(...)` / `CheckboxDefaults.colors()`；不要自己画 Toggle 或叠加动画。
- `onClick = null` 表示禁用点击。

### 6.2 Slider

```kotlin
Slider(
    value = ratio,
    onValueChange = { ratio = it },
    valueRange = 0f..1f,
    steps = 0,
    onValueChangeFinished = { persist(ratio) },
)

Slider(
    value = size,
    onValueChange = { size = it },
    valueRange = 12f..24f,
    showKeyPoints = true,
    keyPoints = listOf(14f, 16f, 20f, 24f),
    magnetThreshold = 0.02f,
    settleToKeyPoints = true,
    hapticEffect = SliderHapticEffect.Step,
    modifier = Modifier.fillMaxWidth(),
)
```

- 离散档位才传 `steps` / `keyPoints`；档位吸附常用 `magnetThreshold = 0.01f..0.05f`，档位即全部可选值时 `settleToKeyPoints = true`。
- 离散档位滑块用 `hapticEffect = SliderHapticEffect.Step`（应用 `CustomizeControls` 即如此），不要用默认触感。

### 6.3 SegmentedControl（必须 backdrop）

```kotlin
SegmentedControl(
    options = listOf("今天", "本周"),
    selectedIndex = tab,
    onSelect = { tab = it },
    backdrop = pageBackdrop,
    modifier = Modifier
        .fillMaxWidth()
        .padding(top = 8.dp)
        .padding(horizontal = if (isTabletWidth()) 20.dp else 16.dp),
    surfaceAlpha = LocalTopBarMaterial.current?.alpha?.invoke() ?: 1f,
)
```

- 顶栏下方分段控件用应用内 `segmentControlModifier()`；采样传当前顶栏材质 alpha：`LocalTopBarMaterial.current?.alpha?.invoke() ?: 1f`。
- 弹层 header 里采样用 `LocalSheetContentBackdrop.current ?: pageBackdrop`，表面透明度用 `LocalSheetTopBarMaterial.current.backdropAlpha`。
- 主界面切页/切 tab 的段控常传 `selectOnPress = true` 与 `freezeKey` / `alignKey`，让点击立即切换、尺寸变化不重建组件；普通页内筛选保持默认 `selectOnPress = false`。
- 每段短词 ≤3 字；`containerHeight` 保持 `SegmentedControlDefaults.ContainerHeight`。

### 6.4 NumberPicker

```kotlin
NumberPicker(
    value = hour,
    onValueChange = { hour = it },
    range = 0..23,
    label = { it.toString().padStart(2, '0') },
    visibleItemCount = 3,
    itemHeight = 60.dp,
    textStyle = NexioTheme.textStyles.title1,
    wrapAround = true,
    modifier = Modifier.weight(1f),
)
```

- 时间/档位选择器常用 `visibleItemCount = 3`、`itemHeight = 60.dp`；主档位文字用 `title1`，说明型档位用 `title2`。
- 单位放 `label`；小时/分钟这类循环值用 `wrapAround = true`，有明确起止的档位保持 `false`。

### 6.5 日历与取色

```kotlin
DateRangeCalendar(
    selectedStart = start,
    selectedEnd = end,
    onRangeSelected = { s, e -> start = s; end = e },
    mode = CalendarMode.Range,
    yearRange = 1970..2100,
    initialMonth = start,
    showHeader = true,
    contentPadding = 0.dp,
    strings = CalendarStrings.Default,
)

DualDateCalendar(primaryDate, secondaryDate, onPrimaryChange, onSecondaryChange)

ColorPalette(
    color = cardColor,
    onColorChanged = { cardColor = it },
    modifier = Modifier.padding(horizontal = 16.dp),
    cornerRadius = 20.dp,
    indicatorRadius = 12.dp,
    rows = 7,
    hueColumns = 12,
    includeGrayColumn = true,
    showPreview = true,
)
```

- `DateRangeCalendar.contentPadding` 是 `Dp`，不是 `PaddingValues`；应用常用 `contentPadding = 0.dp`、`mode = CalendarMode.Single/Range`。
- 日历所有文案走 `CalendarStrings`；嵌卡片/弹层用 `showHeader = false`。
- `ColorPalette` 已内置 `HsvAlphaSlider`，直接调用它即可，不要再单独放一个 `HsvAlphaSlider`（NexioSchedule 里没有单独使用它的页面）。`cornerRadius` / `indicatorRadius` 按应用弹窗取色器传 `20.dp` / `12.dp`。
- `CapsuleSlider` 不是组件入口，不要直接调用；需要同款滑块用 `CapsuleSelector` + `Modifier.capsuleBounds(...)` / `capsuleSliderPill(...)`。

### 6.6 TextField / NativeTextField

```kotlin
// 弹窗/卡片内的带壳输入框（新建学期、作息名称等）
TextField(
    value = semesterName,
    onValueChange = { semesterName = it },
    label = "学期名称",
    useLabelAsPlaceholder = true,
    singleLine = true,
    requestFocus = showDialog,
    modifier = Modifier.fillMaxWidth(),
)

// 设置行右侧无边框内联输入（账号、域名、数值编辑）
NativeTextField(
    value = host,
    onValueChange = { host = it },
    modifier = Modifier.weight(1f),
    hint = "example.com",
    textStyle = TextStyle(
        fontSize = 17.sp,
        fontWeight = FontWeight.Medium,
        color = NexioTheme.colorScheme.onSurface,
    ),
    singleLine = true,
    textAlign = TextAlign.End,
    enabled = enabled,
    keyboardOptions = KeyboardOptions(
        keyboardType = KeyboardType.Uri,
        autoCorrectEnabled = false,
    ),
    onFocusChanged = { focused = it },
    onDone = { submit() },
)
```

- `TextField` 自带 20dp 圆角容器，用于弹窗/卡片里的独立输入；`requestFocus` 控制弹窗打开自动聚焦。
- `NativeTextField` 无边框，放在已有卡片或设置行内；文字样式手动传 `TextStyle`（应用常用 17sp Medium + `onSurface`），右侧对齐传 `textAlign = TextAlign.End`。
- 密码/密钥用 `password = masked && !focused`，不要让明文常驻；长度限制用 `maxLength` 或在 `onValueChange` 里截断换行。
- 不要用 Material3 `OutlinedTextField` / `BasicTextField` 替代。

## 7. 表单与偏好

```kotlin
BasicComponent(
    title = "课程颜色",
    summary = "用于课表与小组件",
    startAction = { /* 左图标 */ },
    endActions = { NexioText("蓝色", style = NexioTheme.textStyles.footnote1) },
    bottomAction = { /* 行下附加内容 */ },
    onClick = { openColorPicker() },
    onClickLabel = "选择课程颜色",
    role = Role.Button,
    holdDownState = pressed,
    enabled = true,
)

BasicComponent(onClick = { open() }, insideMargin = BasicComponentDefaults.InsideMargin) {
    NexioText("自定义行", style = NexioTheme.textStyles.main)
}
```

- 有 `title` 的重载只填槽；整行自由排版用无 `title` 内容重载。
- `endActions` 已是 `RowScope`，简单内容直接排；需要 `weight` 或额外内边距时可再包一层 `Row`（应用 `CourseReminderScreen` 即如此）。
- 空态提示行（无点击）只传 `title` / `summary`，或用 `titleColor = BasicComponentDefaults.titleColor(...)` 降级文字色。

```kotlin
ArrowPreference(
    title = "作息时间",
    summary = "上下课时间与提醒",
    endActions = { NexioText("默认", style = NexioTheme.textStyles.footnote1) },
    onClick = { navigate(Settings.TimeConfig) },
)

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
    checkboxLocation = CheckboxLocation.End,
)
```

- `ArrowPreference` 自带箭头，`endActions` 放当前值摘要。
- `SwitchPreference` / `CheckboxPreference` 整行可点，不要再套 `clickable`。
- 设置页顺序固定：`SmallTitle` → 偏好项 → `HorizontalDivider`。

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
    liquidGlassBackdrop = dialogBackdrop, // 当前页/弹层采样层
)
```

- 行内下拉默认自带轻量面板；在玻璃页/弹层里展开时传当前 `liquidGlassBackdrop`，与页面材质一致。
- `DropdownItem.children` 非空表示可展开子菜单；单选组用 `selected = true`，带动作的项传 `onClick`（`collapseOnSelection = true` 默认选后收起）。
- 浮层里的下拉用 `OverlayDropdownPopup` / `OverlayDropdownDialog`（§9.6）。

```kotlin
SearchBar(
    modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
    inputField = {
        InputField(
            query = q,
            onQueryChange = { q = it },
            onSearch = { expanded = false },
            expanded = expanded,
            onExpandedChange = { expanded = it },
            label = "搜索课程",
            backdrop = pageBackdrop,
            backdropAlpha = backdropAlpha,
            shadowAlpha = shadowAlpha,
            isLightTheme = { !NexioTheme.isDark },
        )
    },
    expanded = expanded,
    onExpandedChange = { expanded = it },
    actionIcon = NexioIcons.Normal.Close,
    onActionClick = { q = ""; expanded = false },
    backdrop = pageBackdrop,
    backdropAlpha = backdropAlpha,
) { /* 展开后的结果，ColumnScope */ }
```

- `SearchBar` 外壳 + `InputField` 本体一起用；结果放 `content` 槽，不再另开浮层。
- `InputField` 的 `shadowAlpha` / `isLightTheme` 必传（`SearchBar` 本身没有这两个参数）；顶栏搜索框的 `backdropAlpha` / `shadowAlpha` 从当前顶栏材质回调透传，不要写死 `1f`。

## 8. 反馈与进度

```kotlin
ProgressBar(progress = 0.42f)                  // 确定进度
ProgressBar(progress = null)                   // 不确定态
ProgressBar(
    progress = p,
    color = NexioTheme.colorScheme.primary,
    foreground = NexioTheme.colorScheme.onSurfaceVariantActions,
    darkSurface = NexioTheme.isDark,
)

LinearProgressIndicator(progress = p)
CircularProgressIndicator(progress = p, size = 24.dp)
CircularProgressIndicator(progress = null)
CircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)

InfiniteProgressIndicator(size = 20.dp, strokeWidth = 2.dp, orbitingDotSize = 3.dp)
```

- `ProgressBar` 是细线进度；`InfiniteProgressIndicator` 只用于无进度持续任务。
- 进度指示器颜色用 `ProgressIndicatorDefaults.progressIndicatorColors()`。
- `WaterRippleOverlay` 内部已判断平台支持，直接调用；只有自己包 shader 绘制层时才需要 `supportsWaterRipple()`：

```kotlin
WaterRippleOverlay(progress = ripple) // Animatable<Float, AnimationVector1D>
```


## 9. 浮层、菜单与弹层

统一挂在 `Scaffold` 内置 `NexioPopupHost`；`renderInRootScaffold = true` 的弹层自动挂到根 Scaffold，不要再建宿主。

### 9.1 OverlayDialog

```kotlin
OverlayDialog(
    show = confirm,
    title = "删除这节课？",
    summary = "删除后不可恢复",
    liquidGlassBackdrop = dialogBackdrop,
    enableWindowDim = true,
    onDismissRequest = { confirm = false },
    onDismissFinished = { },
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlatTextButton(
            text = "取消",
            onClick = { confirm = false },
            modifier = Modifier.weight(1f),
        )
        FlatTextButton(
            text = "删除",
            onClick = { delete() },
            textColor = Color(0xFFF44336),
            modifier = Modifier.weight(1f),
        )
    }
}
```

- 按钮由 content 提供，库不预置确定/取消；弹窗内用 `FlatTextButton`（弹窗内不再叠玻璃 `TextButton`），确认按钮传 `colors = ButtonDefaults.textButtonColorsPrimary()`，危险操作传 `textColor = Color(0xFFF44336)`。
- `liquidGlassBackdrop` 传 `overlayDialogBackdrop(pageBackdrop)`（应用里叫 `dialogBackdrop` / 页面内容参数里的 `liquidGlassBackdrop`）；弹层内再开弹窗用它提供的 `LocalOverlayDialogBackdrop` 语义。
- `onDismissRequest` 只把 `show` 置 false；清数据等 `onDismissFinished`。

### 9.2 OverlayPopup + PopupColumn

```kotlin
OverlayPopup(
    show = menu,
    onDismissRequest = { menu = false },
    onDismissFinished = { },
    alignment = PopupAlignment.End,
    anchorOffsetX = PopupDefaults.AnchorOffsetX,
    anchorOffsetY = PopupDefaults.AnchorOffsetY,
    maxHeight = 320.dp,
    liquidGlassBackdrop = dialogBackdrop,
    collapseSize = triggerSize,
) {
    PopupColumn { /* 行 */ }
}
```

行内条目可用 `Modifier.dropdownPanelEntry(...)` 获得标准按压/滑选反馈。

### 9.3 BlurBottomSheet / BlurBottomSheetTablet

```kotlin
var sheetBackdrop by remember { mutableStateOf<GlassBackdrop?>(null) }
BlurBottomSheet(
    show = sheet,
    title = "添加课程",
    dimBackground = true,
    onDismissRequest = { sheet = false },
    endAction = {
        val material = LocalSheetTopBarMaterial.current
        IconButton(
            onClick = save,
            backdrop = LocalSheetContentBackdrop.current ?: dialogBackdrop,
            icon = NexioIcons.Ok,
            contentDescription = "确定",
            modifier = Modifier.padding(end = 16.dp),
            iconSize = 25.dp,
            backdropAlpha = material.backdropAlpha,
            shadowAlpha = material.shadowAlpha,
        )
    },
    header = { /* 常驻区；分段控件等玻璃控件放这里 */ },
    isAlwaysExpanded = false,
    onSheetContentBackdropCreated = { sheetBackdrop = it },
    liquidGlassBackdrop = dialogBackdrop,
    contentRecordKey = "add-course",
) { /* 可滚动内容 */ }

BlurBottomSheetTablet(
    show = sheet,
    title = "课程详情",
    dimBackground = true,
    sheetMaxWidth = 560.dp,
    isBottomAligned = false,
    onDismissRequest = { sheet = false },
    onSheetContentBackdropCreated = { sheetBackdrop = it },
    liquidGlassBackdrop = dialogBackdrop,
) { /* content */ }
```

- 弹层默认传 `dimBackground = true`；标题栏动作按钮是 `IconButton`，采样层与材质从 `LocalSheetContentBackdrop` / `LocalSheetTopBarMaterial` 取。
- 玻璃控件放 `header`，不要放进会采到弹层自身的内容区；header 里的分段控件用 `LocalSheetContentBackdrop.current ?: liquidGlassBackdrop`，表面 alpha 用 `LocalSheetTopBarMaterial.current.backdropAlpha`。
- 弹层内再开 `OverlayDialog` 传 `onSheetContentBackdropCreated` 保存的 `sheetBackdrop ?: liquidGlassBackdrop`，不要另开 `Dialog` 或新建 `rememberLayerBackdrop()`。
- 多高度档位用 `BlurBottomSheetDetentState` + `Modifier.blurBottomSheetDetentHeight(state)`。
- 手机/平板按 `isTabletWidth()` 在两个 sheet 间切换。

### 9.4 MorphDropdownMenu

```kotlin
MorphDropdownMenu(
    show = menu,
    backdrop = pageBackdrop,
    triggerIcon = NexioIcons.More,
    triggerContentDescription = "更多",
    offsetPx = { Offset(x, y) },
    expandUpward = false,
    onDismiss = { menu = false },
    onExpand = { },
    materialAlpha = 1f,
) {
    MorphDropdownMenuItem(text = "编辑") { edit() }
    MorphDropdownMenuItem(text = "删除") { remove() }
}
```

收起态自带 42dp 玻璃圆按钮，外面不要再放 `IconButton`。

### 9.5 下拉浮层形态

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

选择顺序：行内小下拉 → `OptionDropdownMenu`；浮层下拉 → `OverlayDropdownPopup`；带标题+确认 → `OverlayDropdownDialog`。

## 10. 导航

### 10.1 BottomBar（必须 backdrop）

```kotlin
BottomBar(
    items = listOf(
        BottomBarItem(icon = NexioIcons.Album, label = "今日"),
        BottomBarItem(icon = NexioIcons.Months, label = "课表"),
    ),
    selectedIndex = selectedTab,
    onSelect = onTabSelected,
    backdrop = pageBackdrop,
    height = 56.dp,
    modifier = Modifier.fillMaxWidth(),
)
```

- 应用主界面底栏固定 `height = 56.dp`，右侧设置圆钮是独立 `IconButton`（同一 `backdrop`），不与胶囊融合；Liquid 档用 `LiquidGlassBottomBar` 替代。
- 3–5 项，label 建议 2 字；横屏传 `horizontalItems = true`；切页只改 `selectedIndex`。

### 10.2 TabletNavigation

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
    backToNow = { BackToNowButton() }, // 顶栏插槽，放可点击 Composable，不是回调
)
```

- `backToNow` 是 `@Composable () -> Unit` 插槽，不能写成普通点击回调。
- 内容横移时，按屏幕坐标采样的玻璃重绘信号必须带 `navState.samplingSignal()`。

### 10.3 返回手势

```kotlin
NavigationBackHandlerFor(
    enabled = canGoBack,
    onBackCompleted = { pop() },
    onBackCancelled = { },
)
```

- 使用 `NexioNavStack` 时已内部接好，不要重复接。
- 读手势进度：`val back = rememberNavigationBack()`，用 `back.backProgress()` / `back.backProgressSmoothed()` / `back.backSwipeEdge()`。

### 10.4 NexioNavStack

```kotlin
val stack = remember { mutableStateListOf<Page>() }
val mainTransition = rememberNavTransitionState(initialValue = if (stack.isEmpty()) 0f else 1f)

MainLayerTransition(mainTransition) {
    HomeScreen()
}

NexioNavStack(
    routes = stack,
    current = stack.lastOrNull(),
    direction = direction,
    lastPopped = lastPopped,
    routeKey = { it.id },
    mainTransition = mainTransition,
    screenCornerRadii = screenCornerRadii,
    onOverlayActivityChanged = { active -> /* 通知原生层是否拦截输入 */ },
    onBack = { pop() },
    predictiveBackEnabled = { true },
) { key, page ->
    PageContent(page)
}
```

必须遵守：

| 要求 | 做法 |
| --- | --- |
| 路由身份 | `routeKey` 稳定，不用下标；`routes` 传只读快照 |
| 页面暂停 | 页面根读 `LocalPageVisible` / `LocalContentFrozen` 暂停自身动效 |
| 玻璃采样 | 读 `LocalMainLayerTranslation.dxPx` 反补坐标；读 `LocalMainLayerRedrawSignal` 归位补帧 |
| 物理圆角 | `screenCornerRadii` 传实测值，不要传 `Zero` |

- `MainLayerTransition(parallax = X)` 改视差时，`NavTransitionConfig.parallax` 必须同步为同一个值。
- 派生转场用 `resumeOnCurveRange(...)` 对齐曲线。

### 10.5 可折叠顶栏三件套

```kotlin
val behavior = rememberSharedScrollBehavior()
val material = rememberTopBarMaterialState(behavior)

CompositionLocalProvider(LocalScrollEdgeState provides behavior.edge) {
    Scaffold(topBar = {}) { _ ->
        Box(Modifier.fillMaxSize()) {
            // 内容采样层
            Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEdge(listState, behavior)
                        .collapsibleTopInset(behavior),
                    contentPadding = PaddingValues(top = topBarContentTopPadding(behavior)),
                ) { /* items */ }
            }
            // 顶栏是采样层外的兄弟节点
            ProgressiveBlurTopBar(backdrop = pageBackdrop) {
                CollapsibleTopAppBar(
                    title = "设置",
                    largeTitle = "设置",
                    scrollBehavior = behavior,
                    materialState = material,
                    contentPadding = {},
                    startAction = { backdropAlpha, shadowAlpha -> /* 返回 IconButton */ },
                    endAction = { backdropAlpha, shadowAlpha -> /* 动作 IconButton */ },
                )
            }
        }
    }
}
```

- 必须同时使用 `rememberSharedScrollBehavior` + `Modifier.scrollEdge` + `topBarContentTopPadding` + `collapsibleTopInset`；`LocalScrollEdgeState provides behavior.edge` 提供给顶栏和页内材质组件。
- 顶栏 `IconButton` 的 `backdrop` 传录制层 `pageBackdrop`，并透传回调给的 `backdropAlpha` / `shadowAlpha`。
- `material` 用 `rememberTopBarMaterialState(behavior)`，不要自己写滚动阈值；`CollapsibleTopAppBar` 的 `contentPadding = {}`，顶部间距由列表 `contentPadding` + `collapsibleTopInset` 控制。
- 业务二级页直接套 `DocumentPageScaffold`，不要复制这三件套接线。

### 10.6 ProgressiveBlurTopBar

```kotlin
ProgressiveBlurTopBar(
    backdrop = pageBackdrop,
    height = if (fixedTitleOnly) CollapsibleTopAppBarDefaults.CollapsedHeight else Dp.Unspecified,
) {
    CollapsibleTopAppBar(
        title = title,
        largeTitle = title,
        scrollBehavior = scrollBehavior,
        materialState = material,
        contentPadding = {},
        startAction = { backdropAlpha, shadowAlpha -> /* 返回按钮 */ },
    )
}
```

- 应用标准二级页（`DocumentPageScaffold`）用 `ProgressiveBlurTopBar` 包住 `CollapsibleTopAppBar`，不是只给 WebView/图片页用。
- `ProgressiveBlurTopBar` 是采样层外的兄弟节点，放在内容采样 Box 之后；不要把它塞进采样层子树。
- `useFakeProgressiveBlur` / `useGradientMask` 默认读全局开关，不手动传；`tintIntensity` 默认 0.2。

### 10.7 滚动与触感

```kotlin
Modifier
    .scrollEdge(listState, scrollBehavior)
    .overScrollVertical()
    .scrollEndHaptic()

Modifier.overScrollHorizontal()
Modifier.overScrollOutOfBound(isVertical = false)
```

- `scrollEdge` 挂滚动容器本身，不挂父 Box。
- 边缘状态读 `LocalScrollEdgeState.current` 或 `behavior.edge`（`scrolledPx` / `overScrollPx` / `atTop`）。
- 触感用默认 `HapticFeedbackType.TextHandleMove`，不要自己调 `LocalHapticFeedback`。

## 11. 动效与形变

### 11.1 卡片 → 全屏：MorphTransition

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
    onBack = { target = null },
    sourceIds = target?.let { setOf<Any>(it.key) } ?: emptySet(),
    autoStart = target != null,
)

Card(modifier = Modifier.morphSourceExclusion(MorphSourceKey("course-$id", "home"))) { /* 源卡 */ }

LiveMirroredMorphBackdrop(morph = morph) { MainPage() }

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

调用规则：

- `morph` 常驻；`autoStart = target != null` 控制展开；`sourceIds` 只在浮层存在期间非空；`target` / 浮层在 `onBack` 回调里再清。
- `MorphOverlayPage` 应用内常传 `dimLightMax = MORPH_BACKGROUND_DIM_LIGHT_CARD` 对齐卡片背景压暗；`sourceBounds = { liveRect }` 用于源卡在可滚动列表里位置变化（面板内嵌还要传 `screenWidth/Height = panelSize` 与面板圆角）。
- 其他常用参数：`embedded = true` 用于平板内嵌；`autoStartSignal = { started }` 用于协程放行且不重组；`interceptBack = { ... }` 在页面内处理外部返回；`speed` 调速；`hold = true` 跟手保持；`onReopen` 在退出反向续开时复位业务态。
- 退出用 `morph.close()`；需要播完再回调用 `morph.close { after() }`。
- 默认退出末段有交接淡出：86% 后恢复源卡并把 `morphPage` 淡出，最后才回调 `onBack`。传 `exitFade = false` 可关闭。自定义根若不用 `morphPage` / `MorphOverlayPage`，需自行应用 `morph.exitFadeAlpha`（含自绘阴影/装饰）。
- `MorphOverlayPage` 已含 `morphPage`、`morphSnapshotBackground`、`morphContentAlpha`、`ExitPassthrough`。自定义时按顺序组合：`Modifier.fillMaxSize().morphPage(morph)` + `.morphContentAlpha(morph)` + `MorphExitFreeze(morph)` / `ExitPassthrough`。
- 状态读 `morph.state.value`（`bgAlpha` / `snapshotAlpha` / `contentAlpha` / `scale` / `translationX/Y` / `clipBottom` / `progress` / `gesture` / `anchorX` / `hold`），不要自己算缩放。
- `openHold` / `exitHold` 控制胶囊保持段；不传或 0 为普通圆角插值。
- 源卡快照用 `TransitionLayerSnapshot` 录制，不要让目标页实时渲染源卡。
- 单页形变用 `MorphTransition`；多级页面用 `NexioNavStack`。

### 11.2 快照与实时镜像背景

```kotlin
val pageLayer = rememberGraphicsLayer()
val cardLayer = rememberGraphicsLayer()
val snapshot = TransitionLayerSnapshot(cardLayer) // 可传 bounds 裁其中一块
snapshot.freezeSource()                           // 形变开始前调用，suspend

Modifier
    .morphClip(morph)
    .morphSnapshotBackground(morph, snapshot, NexioTheme.colorScheme.background, ContinuousCapsule())

LiveMirroredMorphBackdrop(
    morph = morph,
    backgroundColor = NexioTheme.colorScheme.surface,
    blurRadiusDp = 12f,
) { /* 实时一级页 */ }
```

- 背景优先用 `LiveMirroredMorphBackdrop(morph = ...)`：自动跟随聚合进度/深浅色压暗，源卡隐藏由 transition 管理。
- 独立驱动背景才用 `shrink = { ... }` 原重载，此时自行传 `sourceIds`；回调只在绘制期读。
- `freezeSource()` 是 suspend；Android 上结果是硬件位图，只能上屏绘制。
- 单张快照按比例摆放用 `TransitionLayerImage(snapshot, modifier = ...)`。
- `MorphDropdownMenu` 的 `backdrop` 传页面录制层；顶栏随滚动位移时可传 `fraction` + `materialAlpha = moreMaterialAlpha.floatValue` 让材质随顶栏同步；不传 `offsetPx` 时默认 `Offset.Zero`。

### 11.3 并行动画、连续打断与 driven 形变

- 同一 `LocalMorphSourceExclusions` 下，多个不同源的 `rememberMorphTransition` 自动并行，不需要写协调逻辑。
- 背景自动聚合：`backgroundScale` 取更展开（min）；`backgroundBlur` / `bgAlpha` 取更强（max）。
- 上层覆盖会压下层的模糊/压暗：活跃过渡中的形变，以及 `contributesWhenInactive = true` 的常驻浮层（如课程展开）会持续贡献，直到真正退出；普通不透明路由页落定后不再压暗下层。
- 落定判断一律 `progress >= 1f` / 动画器停止；不要用 `0.999f`。
- 同源打断：退出中点击同 key 源卡自动 `reopen()` 从当前状态反向续开；拖拽超过 8dp 不拦截。
- 源卡地址/隐藏/续开由 `sourceIds` + `morphSourceExclusion(key)` 自动完成；`LazyColumn` / `Card` 缓存层库会自动失效重录。
- 并行时源卡终点由 `MorphTransition.sourceScale` 自动换算，不要手算。
- 多个业务 payload 共用一层时用 `rememberParallelMorphCoordinator<T>(onSessionRemoved)`：`open(sourceIds, payload)`，`session.attachMorph(morph)`，退出调 `onExitStart/onExitFinished`；同源自动续开，异源并行。
- 动画期间底层仍可滚动/滑动：覆盖层用
  ```kotlin
  ExitPassthrough(active = { closing }, live = true) { /* 浮层内容 */ }
  ```
  退出开始后内容移出命中测试，触摸落到下层；`live = true` 每帧重录，`live = false` 退出前录一帧。
- 协调器外层包装根挂 `Modifier.morphLayer(session)`，直接 morph 挂 `Modifier.morphLayer(morph)`。

自带时钟的多卡形变页用 `rememberDrivenMorphTransition`：

```kotlin
val driven = rememberDrivenMorphTransition(
    cardLeft = enterRect.left,
    cardTop = enterRect.top,
    cardWidth = enterRect.width,
    cardHeight = enterRect.height,
    screenHeight = screenH,
    screenCornerRadius = screenCornerRadii,
    startCornerRadiusDp = 20f,
    progress = { page.value },
    closing = { closing },
    sourceIds = setOf(MorphSourceKey("course-$id", scope)),
)

ExitPassthrough(
    active = { closing },
    modifier = Modifier
        .fillMaxSize()
        .morphAboveBackdrop(driven, dimLightMax = MORPH_BACKGROUND_DIM_LIGHT_CARD),
    live = true,
) { /* 浮层内容 */ }
```

- 调用方驱动卡片曲线、收起生命周期；根布局必须挂 `Modifier.morphAboveBackdrop(driven)` 接上层模糊/压暗，卡片类背景传 `dimLightMax = MORPH_BACKGROUND_DIM_LIGHT_CARD`；该修饰符放最外层，避免被宿主 zIndex 挡住。
- `rememberDrivenMorphTransition` 不自动执行退出末段淡出，生命周期由调用方管理；需要续开时传 `onReopen` 并在外层调 `morph.reopen()`（应用 `ExpandOverlay` 即如此），列表卡片位置变化传 `sourceBounds`。
- 自带进度页的 `progress` 是唯一时钟：`backgroundScaleProgress/backgroundBlurProgress/backgroundDimProgress` 默认都读它，不要另外重算。

### 11.4 源几何与排除

- 源标识：`MorphSourceKey(id, scope)` 区分不同页面/周页/日期页同名源；全局唯一可直接传 id。
- 源节点：

```kotlin
Modifier.morphSourceExclusion(key)                 // 单源
Modifier.morphSourceExclusion(id, scope)           // 按 id + scope
Modifier.morphSourceExclusions(ids)                // 一个节点对应多个源
```

- 自定义源节点：`rememberMorphSourceRegistration(key)` + `Modifier.morphSource(registration)`（或 `updateCoordinates` / `detach`），同一 key 传给 transition。`sourceBounds` 只用于把根坐标换算到页面/面板局部坐标。
- 手动隐藏：`rememberMorphSourceExclusions()` 的 `setHiddenSources(owner, ids)` / `clearHiddenSources(owner)`；`excludeSources` / `restoreSources` 仅用于快照录制，且必须在绘制期外调用。
- 页面根建议：

```kotlin
val exclusions = rememberMorphSourceExclusions()
CompositionLocalProvider(LocalMorphSourceExclusions provides exclusions) {
    /* 源卡 + 浮层 */
}
```

- 背景压暗换算：`Float.morphDimAlpha(isDark, lightMax = MORPH_BACKGROUND_DIM_LIGHT)`；浅色不要直接用 `0.5f`。

### 11.5 曲线续播 / ArcBend / 动态背景

```kotlin
resumeTween(from = progress.value, totalMillis = 320, easing = SecondaryPageExitEasing)
resumeTweenBack(from = p, totalMillis = 320, easing = SecondaryPageExitEasing)
resumeOnCurveRange(from, to, easing, totalDurationMillis, invertGlobal, minDurationMillis)

Modifier.arcBend(
    shape = ArcBendShape.InwardOutward,
    amplitude = { stretch * 0.3f },
    axis = ArcBendAxis.Horizontal,
    visible = { stretch > 0f },
)

BgEffectBackground(
    dynamicBackground = LocalPageVisible.current && !LocalContentFrozen.current,
    isDark = NexioTheme.isDark,
    isFullSize = true,
    modifier = Modifier.fillMaxSize(),
    bgModifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier,
    alpha = { 1f - scrollProgress },
) { /* 页面内容 */ }
```

- 手势打断动画用 `resumeTween*` / `resumeOnCurveRange` 接原曲线，不要另开固定时长动画。
- `ArcBendShape.InwardOutward` 的 amplitude 是比例（0.2–0.5）；`RightShrink` 是相对半径收缩量。
- `BgEffectBackground` 的 `dynamicBackground` 接 `LocalPageVisible.current && !LocalContentFrozen.current`；被遮挡的页面必须停动效，不能只看用户开关。背景采样在 `bgModifier` 传内容录制层 `Modifier.layerBackdrop(backdrop)`，无材质档可传 `Modifier`；自定义配色用 `BgEffectBackgroundWithPreset`。

## 12. 主题扩展与屏幕圆角

```kotlin
NexioTheme(
    isDark = true,
    colorScheme = NexioDarkColorScheme.copy(primary = brand, onPrimary = Color.White),
    textStyles = NexioTextStyles(title1 = TextStyle(fontSize = 30.sp)),
    isDynamicColor = true,
) { content }
```

主题改色只替换 token；控件个别语义色（危险红、成功绿、状态色）允许按设计稿传 `color` / `textColor`，不要在每个普通文本上逐个写颜色。

```kotlin
val radii: ScreenCornerRadiiPx = /* 平台实测；读不到才传 Zero */
Modifier.clip(radii.uniform(44f).toShape(density))
path.addScreenCornerRect(width, height, radii)
```

- `ScreenCornerRadiiPx.toShape` 已是 G2，不要再套 `RoundedCornerShape`。
- `TabletNavigation(screenCornerRadiusPx = radii.maxRadius)`、`NexioNavStack(screenCornerRadii = radii)`、`MorphTransition(screenCornerRadius = radii)` 都传实测值，不要传 0。

## 13. 组合配方

### 13.1 标准设置页（应用内首选 `DocumentPageScaffold`）

```kotlin
DocumentPageScaffold(
    title = "设置",
    onBack = { pop() },
    recordKey = "settings",
) { scrollBehavior, dialogBackdrop ->
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .scrollEdge(listState, scrollBehavior)
            .collapsibleTopInset(scrollBehavior)
            .scrollEndHaptic(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topBarContentTopPadding(scrollBehavior),
            bottom = 24.dp,
        ),
    ) {
        item { SmallTitle("外观") }
        item {
            SwitchPreference(
                checked = dark,
                onCheckedChange = { dark = it },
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
        item { SmallTitle("数据") }
        item { ArrowPreference(title = "备份与恢复", onClick = { nav.push(Backup) }) }
    }
}
```

`DocumentPageScaffold` 已内置内容采样层、`ProgressiveBlurTopBar` + `CollapsibleTopAppBar` 兄弟层、`rememberTopBarMaterialState` 与返回按钮；页面内 `dialogBackdrop` 就是 `overlayDialogBackdrop(liquidGlassBackdrop)`，直接交给 `OverlayDialog` / `OptionDropdownMenu`。独立写库示例见 §1。

### 13.2 底部弹层表单

```kotlin
var sheetBackdrop by remember { mutableStateOf<GlassBackdrop?>(null) }
BlurBottomSheet(
    show = sheet,
    title = "添加课程",
    dimBackground = true,
    onDismissRequest = { sheet = false },
    onSheetContentBackdropCreated = { sheetBackdrop = it },
    endAction = {
        val material = LocalSheetTopBarMaterial.current
        IconButton(
            onClick = ::save,
            enabled = valid,
            backdrop = LocalSheetContentBackdrop.current ?: pageBackdrop!!,
            icon = NexioIcons.Ok,
            contentDescription = "保存",
            modifier = Modifier.padding(end = 16.dp),
            iconSize = 25.dp,
            backdropAlpha = material.backdropAlpha,
            shadowAlpha = material.shadowAlpha,
        )
    },
    header = { /* 常驻输入区；分段控件等玻璃控件放这里 */ },
    liquidGlassBackdrop = pageBackdrop,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        ArrowPreference(
            title = "上课时间",
            onClick = { pickTime = true },
            endActions = { NexioText(timeText, style = NexioTheme.textStyles.footnote1) },
        )
        HorizontalDivider()
        OptionDropdownMenu(
            entry = weekEntry,
            title = "周次",
            liquidGlassBackdrop = sheetBackdrop ?: pageBackdrop,
        )
        HorizontalDivider()
        SwitchPreference(
            checked = remind,
            onCheckedChange = { remind = it },
            title = "上课提醒",
        )
    }
}
```

### 13.3 卡片 → 全屏详情

1. 点击时记录 `rect` 与卡片快照，设置 `target = MorphTarget(rect, key, snapshot)`。
2. 宿主常驻 `rememberMorphTransition(...)`，`autoStart = target != null`，`sourceIds` 仅在浮层存在时非空，源卡挂 `Modifier.morphSourceExclusion(key)`。
3. 底层用 `LiveMirroredMorphBackdrop(morph = morph)`；浮层用 `MorphOverlayPage(morph = morph, snapshot = ..., sourceShape = ..., backgroundColor = ...) { DetailPage() }`。
4. 返回按钮调 `morph.close()`；`onBack` 里清 `target` 并卸载浮层。

### 13.4 平板分栏

```kotlin
Row(Modifier.fillMaxSize()) {
    TabletNavigation(
        items = items,
        selectedIndex = selected,
        onSelect = { selected = it },
        backdrop = pageBackdrop,
        state = navState,
        screenCornerRadiusPx = radii.maxRadius,
    )
    Box(Modifier.weight(1f)) {
        when (selected) {
            0 -> CoursePane()
            1 -> TodayPane()
        }
    }
}
```

详情用 `BlurBottomSheetTablet` 或右侧内嵌 `MorphTransition(embedded = true)`。

## 14. 反模式（禁止）

1. 用 Material3 `Button` / `Switch` / `Slider` / `TextField` / `AlertDialog` / `DropdownMenu` 替代库内控件。
2. `NexioTheme` 之外写死颜色或用 `MaterialTheme.colorScheme.*`。
3. 业务页绕过应用层 `Text` 封装直接用 `NexioText`（库内示例除外），或另造一套全局文字样式。
4. 用 `RoundedCornerShape` / `CircleShape` / `drawRoundRect` / `Path.addRoundRect` 替代 G2 形状。
5. 玻璃组件不传 `backdrop`，或每层新建 `rememberLayerBackdrop()`。
6. 自写页面切换动画替代 `NexioNavStack`，或自写卡片放大替代 `MorphTransition`。
7. 自己接 `BackHandler` 与 `NexioNavStack` / `NavigationBackHandlerFor` 抢返回。
8. 弹层不挂 `Scaffold.popupHost`，或重复放 `NexioPopupHost`。
9. 玻璃叠玻璃导致糊团：卡片内优先 `FlatIconButton` / `FlatTextButton`，并确认采样层是整页层。
10. 硬编码模糊半径或半透明色，不读 `NexioMaterial` / 主题 token。
11. 在 `commonMain` 写平台判断。
12. 弹层/形变关闭时立刻删除数据节点，不等 `onDismissFinished` / `onBack`。
13. `NexioNavStack` 传 `screenCornerRadii = Zero`。
14. 用 `progress >= 0.999f` 提前撤销压暗、模糊、覆盖态或停止录制；必须真正落定。

## 15. 组件速查

| 包 | 入口 | 关键参数 |
| --- | --- | --- |
| `theme` | `NexioTheme` / `NexioTheme.colorScheme` / `NexioTheme.textStyles` | 根节点必须有 |
| `scaffold` | `Scaffold` | `content: (PaddingValues) -> Unit`，内置 `NexioPopupHost` |
| `surface` / `card` | `Surface` / `Card` / `CardDefaults` / `PressFeedbackType` | 点击用 `onClick` 重载 |
| `cardexpand` | `CardExpand` / `Modifier.cardContentSize()` | 卡片内展开 |
| `text` | `NexioText`（应用层 `material.Text` / `miuix.Text`） | 库入口 NexioText；业务页用应用封装 |
| `divider` / `smalltitle` | `HorizontalDivider` / `VerticalDivider` / `SmallTitle` | 默认不传参；弱分隔/胶囊竖线可覆盖 color/thickness |
| `button` | `Button` / `TextButton` / `FlatTextButton` / `FlatIconButton` / `ButtonDefaults` | `TextButton` 和 `IconButton` 必须 `backdrop` |
| `iconbutton` | `IconButton` | `backdrop` + `icon`/content + `contentDescription` |
| `switch` / `checkbox` | `Switch` / `Checkbox` / `*Defaults` | 颜色走 `colors` |
| `slider` | `Slider` / `SliderDefaults` | 离散档位用 `keyPoints` + `SliderHapticEffect.Step` |
| `segmentedcontrol` | `SegmentedControl` | `backdrop` + 短 options；顶栏透传 `surfaceAlpha` |
| `numberpicker` | `NumberPicker` | `range` + `label` |
| `daterangecalendar` | `DateRangeCalendar` / `DualDateCalendar` / `CalendarStrings` | 文案走 `strings` |
| `colorpalette` | `ColorPalette`（内置 `HsvAlphaSlider`） | 直接调用，不单独再放滑块 |
| `basiccomponent` | `BasicComponent` / `BasicComponentDefaults` | 偏好项底层 |
| `arrowpreference` / `switchpreference` / `checkboxpreference` | 同名 | 整行可点 |
| `dropdown` | `OptionDropdownMenu` / `DropdownEntry` / `DropdownItem` | `children` 建子菜单 |
| `searchbar` | `SearchBar` / `InputField` | 成对使用；`InputField` 传 `shadowAlpha` / `isLightTheme` |
| `textfield` / `nativetextfield` | `TextField` / `NativeTextField` | 带壳输入用 TextField；行内无边框用 NativeTextField |
| `progressbar` / `progressindicator` | `ProgressBar` / `LinearProgressIndicator` / `CircularProgressIndicator` / `InfiniteProgressIndicator` | 不确定进度传 `null` |
| `ripple` | `WaterRippleOverlay` / `supportsWaterRipple()` | Overlay 内部已判平台，直接调用 |
| `overlay` | `OverlayDialog` / `OverlayPopup` / `PopupColumn` / `overlayDialogBackdrop()` | 按钮由 content 提供 |
| `blurbottomsheet` | `BlurBottomSheet` / `BlurBottomSheetTablet` / `BlurBottomSheetDetentState` | 玻璃控件放 `header` |
| `dropdown`（浮层） | `MorphDropdownMenu` / `MorphDropdownMenuItem` / `OverlayDropdownPopup` / `OverlayDropdownDialog` | 形变菜单必须 `backdrop` |
| `bottombar` / `tabletnav` | `BottomBar` / `BottomBarItem` / `TabletNavigation` / `TabletNavState` / `TabletNavItem` | `backdrop` 必填；读 `samplingSignal()` |
| `navigationback` | `NavigationBackHandlerFor` / `rememberNavigationBack` | 不与 `NexioNavStack` 重复接 |
| `navstack` | `NexioNavStack` / `MainLayerTransition` / `NavTransitionConfig` / `resumeOnCurveRange` | 见 §10.4 |
| `navstack`（信号） | `LocalPageVisible` / `LocalContentFrozen` / `LocalMainLayerTranslation` / `LocalMainLayerRedrawSignal` / `Modifier.skipDrawWhen` | 页面与玻璃采样必须读 |
| `topappbar` | `CollapsibleTopAppBar` / `rememberSharedScrollBehavior` / `Modifier.scrollEdge` / `topBarContentTopPadding` / `rememberTopBarMaterialState` | 三件套 |
| `progressiveblurtopbar` | `ProgressiveBlurTopBar` | 包住 `CollapsibleTopAppBar`，放采样层外 |
| `motion` | `rememberMorphTransition` / `rememberDrivenMorphTransition` / `rememberParallelMorphCoordinator` / `MorphSourceKey` / `morphSourceExclusion` / `rememberMorphSourceRegistration` / `morphSource` / `morphPage` / `MorphOverlayPage` / `morphAboveBackdrop` / `morphClip` / `morphSnapshotBackground` / `LiveMirroredMorphBackdrop` / `rememberMorphSourceExclusions` / `TransitionLayerSnapshot` / `ExitPassthrough` / `morphLayer` / `resumeOnCurve*` / `arcBend` | 形变、并行、实时背景、源几何、快照与曲线 |
| `anim` | `folmeSpring(damping, response)` | 库内弹簧；业务优先复用 `*Spec` |
| `scrolledge` / `overscroll` / `scrollhaptic` | `Modifier.scrollEdge` / `overScroll*` / `scrollEndHaptic` | 挂滚动容器 |
| `background` | `BgEffectBackground` / `BgEffectBackgroundWithPreset` / `BgEffectConfig` | 接可见性 |
| `material` | `NexioMaterial` / `NexioMaterialLevel` / `NexioGlassStyle` | 全局材质档 |
| `window` | `ScreenCornerRadiiPx` / `toShape` / `addScreenCornerRect` | 逐层传实测圆角 |
| `softglass.shape` | `ContinuousRoundedRectangle` / `ContinuousCapsule` / `continuousClip` / `continuousSurface` / `continuousBackground` / `continuousBorder` | 唯一圆角来源 |
| `softglass.backdrop` | `rememberLayerBackdrop` / `Modifier.layerBackdrop` / `GlassBackdrop` | 玻璃采样层 |
| `pressfeedback` | `SinkFeedback` | 自定义 clickable 按压反馈 |
| `icon` | `NexioIcons.*` | 不自造矢量 |

## 16. 构建、平台与库维护

- 依赖：`com.github.HaoZai000.NexioUI:nexioui:<version>`（JitPack）；本地用 `includeBuild` 复合构建。SoftGlass 由本库 `api` 传递，不用单独声明。
- 平台：Android `compileSdk >= 37`、`minSdk 26`；Desktop JDK 17+；iOS 15+；`wasmJs` 默认开启（`-Pnexioui.wasm=false` 可关）；鸿蒙无独立制品，直接编译 `commonMain + skikoMain`。
- 新组件一律写 `commonMain`；平台差异只走 `expect/actual`（`actual` 放 `androidMain` / `skikoMain`）。
- `:gallery` 是 wasmJs 组件画廊，构建：`./gradlew :gallery:wasmJsBrowserDistribution`。
- 发版时再执行：
  1. 更新 `nexioui/build.gradle.kts` 版本、`CHANGELOG.md`、`README.md`；SoftGlass 有改动同步 `gradle/libs.versions.toml`、`.github/workflows/ci.yml` 的 `softglass.ref` 与 README。
  2. 两仓库提交 `chore(release): …`，打同名轻量 tag 并推送 main/tag；JitPack 产出 android/jvm，用 `https://jitpack.io/api/builds/com.github.HaoZai000.NexioUI/<tag>` 确认。
  3. iOS 变体：`export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`；临时把两仓库 `group` 改为 `com.github.HaoZai000.NexioUI` / `com.github.HaoZai000.SoftGlass`，分别 `publishToMavenLocal -Dmaven.repo.local=<临时目录> -Psoftglass.wasm=false` 与 `./gradlew :nexioui:publishToMavenLocal -Dmaven.repo.local=<临时目录> -Pnexioui.wasm=false`；还原 `group` 后把临时目录推到 NexioUI 的孤儿分支 `maven-repo`（保留根 README 和旧版本目录）。