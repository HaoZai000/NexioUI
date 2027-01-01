# Changelog

本项目的所有重要变更都会记录在这里。版本号遵循 [Semantic Versioning](https://semver.org/lang/zh-CN/)。

## [0.2.6] - 2027-01-01

### 导航与动效

- 连续返回时从当前画面接管手势，保持整卡缩放回弹。多层形变共用背景计算。
- 导航转场可连续打断。出栈时立即移交触摸和返回手势，复用尚未离屏的同一页面。

### 材质与融球

- 按钮、分段控件、底栏、收起的下拉菜单与搜索框接入 SoftGlass `0.1.16` 的实色融球。无材质时不读取背景，保留按压反馈和水滴动效。
- 隐藏按钮退出融球配对，搜索框自定义输入槽仍保留操作按钮底色。平板导航和二级菜单在无材质时跳过背景采样。
- 搜索框未滚动时保留实色融球和水滴，无材质下的阴影随顶栏滚动进度显隐。

## [0.2.5] - 2026-12-31

### 新增

- 点击 `CollapsibleTopAppBar` 空白区域默认让绑定到同一 `SharedScrollBehavior` 的列表、瀑布流或滚动容器回到顶部。传入 `barClickEnabled = false` 可关闭，`onBarClick` 可替换默认动作，标题和左右按钮保留各自的点击行为。
- `MorphDropdownMenu` 支持通过 `triggerTint` 和 `triggerBackground` 自定义收起时的图标颜色和按钮底色。

### 修复

- 修复二级菜单超出一级面板后点击偏移、末项无法选中的问题。向上和向下展开时都限制在可用高度内，过长的菜单支持滚动，滑动时不会误选条目。
- 修复 COUI 渐进模糊顶栏缺少表面色混色的问题。
- 移除分段控件按压时的放大和拉伸，保持选项尺寸稳定。

### 依赖

- SoftGlass 升级到 `0.1.15`。

## [0.2.4] - 2026-12-28

### 新增

- **日期与滚轮单项着色**：`DateRangeCalendar` 新增 `today` / `todayContent`，未选中的“今天”可用指定颜色标注；`NumberPicker` 新增 `itemColor` 单项文字颜色覆盖，返回 `null` 时沿用选中/未选中渐变配色。
- **日历顶栏按钮位置微调**：左右翻月按钮各向内缩 4dp，左按钮图标向左偏移 2dp、右按钮图标向右偏移 2dp，保持 40dp 点击区域不变。

### 修复

- **形变预测性返回下层背景空白**：`MorphAnimState` 新增 `coversScreenOpaque`，只有进度、内容透明度均满、手势尚未开始且缩放完成时才视为不透明盖屏；`MorphOverlayBackdrop` 与 `LiveMirroredMorphBackdrop` 据此判断，预测性返回跟手拖动期间继续绘制并镜像下层页面，松手前不再整块空白/纯色。
- **超高源卡形变与二级菜单按压锚点**：修复超高源卡形变过程中的裁切、回弹与缩放，并把 `tallSource` 逻辑覆盖 `progress = 1f` 收口分支；修正 `MorphDropdownMenu` 二级菜单收起时的压缩锚点，越往下不再偏下，`DropdownPanelDragSelect` 拖选同步修正。

### 构建

- SoftGlass 依赖升至 `0.1.13`：Offscreen 图层缓存、整体平移跳过重采样，以及任意连续圆角描边的抗锯齿修复；API 无破坏性变化。

## [0.2.3] - 2026-12-27

### 修复

- **常驻浮层落定后继续压暗模糊下层**：`aboveBlur` / `aboveDim` 改按 `contributesToBackdrop()` 判定（包含 `contributesWhenInactive` 的常驻浮层），常驻浮层落定后继续对下层叠加压暗与模糊；普通路由页落定后不再参与。`MorphSourceExclusionTest` 补充回归断言。
- **落定判断改为严格到 1**：`isActive`、`LiveMirroredMorphBackdrop` 录制条件与快照拉伸带烘焙等待等处的 `>= 0.999f` 改为 `>= 1f`，避免弹簧尾部尚未落定就提前退出活动态或提前烘焙。

### 性能

- **隔离形变生命周期状态读取**：`rememberMorphTransition` / `rememberDrivenMorphTransition` 的 `MorphTransition` 实例改由 `remember` 创建并只创建一次，入参经 `rememberUpdatedState` 实时读取；`LiveMirroredMorphBackdrop` 的录制开关改由协程 `snapshotFlow` 观察并抽出 `BackdropRecordingLayer`，`ExitPassthrough` 不在组合期读 `active()`，`MorphOverlayPage` 的 `opaqueCovered` 改为状态引用绑定（`bindOpaqueCovered` / `unbindOpaqueCovered`）。退出淡出、背景缩放归位等生命周期翻转不再把页面与宿主拖进重组。
- **实时快照拉伸带延后至背景落定后烘焙**：`morphSnapshotBackground` 等页面进度与背景缩放、模糊都落定（`backgroundSettled`）后再烘焙 1px 位图条，避开展开末尾帧上的主线程位图取样。
- **圆角裁剪路径复用**：`MorphClipShape` 缓存圆角矩形对应的 `Path`，`Modifier.morphClip` 的圆角轮廓裁剪复用同一路径，不再逐帧新建 `Path`。

### 文档

- `AGENT.md` 按 NexioSchedule 实际调用重写组件规范（组件用法、红线与速查表）。

## [0.2.2] - 2026-12-25

### 性能

- **快照底部像素拉伸重构为单张 1px 位图条**：`morphSnapshotBackground` 先把底部取样环烘焙成 1px 高的 `ImageBitmap`，绘制期每帧只做一次 `drawImage` 纵向拉伸；删除按分段数逐条 `drawRect` 的混合路径（设置按钮胶囊在圆角处逐列取样会产生上百段，逐帧绘制直接掉帧），同时去掉 `SnapshotEdgeBand` 分段数组、冻结快照的 `readPixels` 整图回读和后台软件位图重建。冻结快照改为直接用 `drawImage(frozen)` 进 1px 高 `GraphicsLayer` 取条，不再回读硬件位图；实时快照烘焙也省去 `toPixelMap`、分段合并与软件 Canvas 重建。G2 圆角轮廓沿法向内缩 2px 的取样方式保持不变。NexioSchedule 设置页 120Hz 打开形变真机实测由卡顿恢复流畅。
- **`morphContentAlpha` 改用图层 alpha**：由 `drawWithCache + saveLayer` 改为 `graphicsLayer { alpha = contentAlpha }`，淡入淡出期间交给 RenderNode 合成，不再每帧走 `saveLayer` 离屏合成。

## [0.2.1] - 2026-12-25

### 性能

- **不透明全屏形变页停稳后停画实时镜像背景**：`MorphOverlayPage` 在不透明满屏底、形变进度与内容透明度均到 1 时把 `opaqueCovered` 置位，`LiveMirroredMorphBackdrop` 随即跳过页面录制、九宫格镜像、`BlurEffect` 与压暗层；透明底面板（如设置页）不会触发，收起第一帧即恢复。本机整段基准 settle 帧 12.16ms → 0.42ms（p50 0.33ms），新增 `MorphCoveredBackdropTest` 锁定停画与首帧恢复。
- **实时镜像背景压暗层独占图层**：`LiveMirroredMorphBackdrop` 的压暗进度此前在无图层的 `Canvas` 绘制期读取，进度逐帧变化会失效根图层，把上面已录制的实时页面整棵带着重录一遍（本机实测一次形变约重录 60+ 帧）。压暗改为独立 `graphicsLayer` 的 alpha 属性更新，动画期间实时页面只在起始与内容真正变化时录制；`MorphSourceExclusionTest` 增加压暗同步变化的回归断言。
- **`morphContentAlpha` 淡入淡出复用画笔**：改用 `drawWithCache` 复用 `Paint` 与边界矩形，不再每帧分配。
- **展开起步帧避开拉伸带读回**：实时快照的底部拉伸带烘焙改为等展开进度基本落定（连续两帧 ≥0.999）后再执行，避免 `toImageBitmap` 读回与实时背景首次录层、创建模糊缓冲叠加在起步帧；展开阶段继续走轻量兜底重放，frozen 快照因兜底重放代价高仍立即烘焙。本机 `MorphRenderBenchTest` 实测展开首帧相对无快照稳态的额外开销约 2.2ms → 0.8ms（首帧 15.04ms → 13.64ms，同轮无快照 12.8ms）；停稳后烘焙一次（约 2.4ms，不再占用动画帧）。`motion.*` 17 项测试全过。
- **快照底部拉伸带预烘焙 + 混合绘制**：`morphSnapshotBackground` 在组合期把底部取样环录一次并取出每列颜色，同时保留整条 1px 位图（`SnapshotEdgeBand`）。绘制期按分段数选择路径：≤256 段（纯色 / 少量色块）直接画合并后的实色竖条；段数更多（渐变 / 逐列变化）用整条 1px 位图单次 `drawImage` 拉伸，避免每帧输出几十到上千条绘制指令。不再每帧重放裁切与源图层；烘焙完成前仍退回原图层重放。本机 1080×1500 面板 / 1000×170 源卡桌面软件渲染实测：渐变 / 条纹底逐列 `drawRect` 约 2.05–2.11ms，单次 `drawImage` 约 1.55–1.75ms，旧 `drawLayer` 逐帧缩放约 2.21–2.24ms；纯色底仍走单条 `drawRect`（约 0.8ms）。`SnapshotBackgroundTest` 覆盖纯色与渐变两条分支、活/冻结快照及 G2 圆角，并与整条位图拉伸参考逐像素对比（半透明像素预乘舍入差 ≤2/255）。

### 修复

- **首次形变背景变成纯色**：`LiveMirroredMorphBackdrop` 在空闲态不录制 `liveLayer`，形变首帧才首次录制，首帧可能录到空图层且之后不再重录。现在首帧继续直接绘制内容并完成录制，隔一帧再切到镜像层并触发一次重录；被不透明全屏页遮住期间不提前交出镜像层。

## [0.2.0] - 2026-12-24

### 变更

- **形变内容淡入淡出按展开/收起分档**：快照固定在底层（`snapshotAlpha` 恒为 1），页面内容整体淡入淡出；展开在 `progress 0.3` 附近（`0.1 ~ 0.5`）完成淡入，收起保持 `progress 0.4` 附近（`0.2 ~ 0.6`）淡出。标准形变与驱动形变共用同一组常量。

### 性能

- **快照拉伸带录制指令压缩**：沿 G2 底边轮廓取样的相邻列在偏移一致时合并成一段 `drawImage` / `clipRect + drawLayer`，直边整段只录一条指令，消除逐列绘制导致的形变掉帧。
- **轮廓与视口缓存**：`MorphClipShape.createOutline` 按 `MorphAnimState`、尺寸、方向与密度缓存 `Outline`，同帧多处与动画停稳后不再重复生成 G2 路径；`MorphSourceRegistration` 缓存根视口矩形，避免逐帧分配。
- **`morphContentAlpha` 改为按需图层**：完全显示时直接绘制、不常驻 `graphicsLayer`，仅在 0 到 1 之间用 `saveLayer` 叠加透明度。

## [0.1.18] - 2026-12-24

### 修复

- **并行动画退出淡出**：`MorphParticipant` 新增 `visibility`（对应 `exitFadeAlpha`），并行聚合的背景缩放、模糊、压暗以及上层 `aboveBlur` / `aboveDim` 按可见度折算。上层 morph 退出淡出时，下层不再保持满强度模糊/压暗并在卸载时突然跳变；`exitFade = false` 时行为与之前一致。
- **形变快照圆角白边与拉丝**：`morphSnapshotBackground` 改为快照固定在底层（`snapshotAlpha` 恒为 1），页面内容整体按进度淡入淡出，淡入淡出窗口为 `progress 0.2 ~ 0.6`（中心 0.4）。底部像素拉伸重写为沿 G2 底部轮廓（直边 + 圆角）精确求边界、沿法线内收 `2px` 取整圈像素环再纵向拉伸；快照与拉伸带改为拉伸带垫底、快照按 G2 路径覆盖，消除圆角重合裁剪的透底白边和左右边缘采到抗锯齿白底的竖丝。

### 变更

- **玻璃弹层表面**：`BlurBottomSheet` / `BlurBottomSheetTablet` 的 `sheetGlassLayer` 移除 SoftGlass live shader 与单独圆角参数，改为采样层模糊 + `surfaceColor` 磨砂底膜并铺不透明采样底，降低弹层玻璃绘制开销。
- `MorphAnimState` 保留 `contentAlpha` 并恢复整页淡入淡出；`AGENT.md` 同步说明。

## [0.1.17] - 2026-12-24

### 构建

- SoftGlass 依赖升至 `0.1.12`：采样层按节点外扩区域裁剪绘制、融球着色器按邻居数特化、G2 距离场与阴影裁剪加速，玻璃控件的绘制开销进一步降低；API 无变化，无需改调用代码。

## [0.1.16] - 2026-12-24

### 新增

- **`BottomBar` 横排页签**：新增 `horizontalItems: Boolean = false`，为 `true` 时页签内容改为「图标在左、文字在右」横排（手机横屏底栏用）；默认 `false` 保持图标在上、文字在下的竖排，原有动画与交互不变。

## [0.1.15] - 2026-12-24

### 新增

- **实时镜像形变背景**：新增 `LiveMirroredMorphBackdrop`，实时录制页面内容并按形变进度居中缩放、四周镜像平铺、半分辨率整屏模糊与独立压暗；提供直接接收 `MorphTransition` 的重载，自动跟随深浅主题与背景缩放/模糊/压暗聚合结果。形变期间内容只在进入/离开形变时切换录制状态，不随进度逐帧重录，也不逐帧收集源隐藏状态。
- **形变浮层与并行标准件**：新增 `MorphOverlayPage`、`Modifier.morphPage`、`Modifier.morphContentAlpha`、`Modifier.morphAboveBackdrop`；`MorphOverlayPage` 一次组合缩放/裁剪、快照贴底、内容淡入与退出命中隔离，`morphAboveBackdrop` 供上层并行形变按汇总进度模糊并压暗下层。新增 `ExitPassthrough` / `MorphExitFreeze` 处理退出期间触摸穿透与内容冻结。
- **外部进度驱动形变**：新增 `rememberDrivenMorphTransition`，由自带展开/收起时钟的页面直接传入进度与退出状态驱动形变，复用库内源隐藏、点击续开、源几何解析与并行背景聚合。
- **作用域源标识与源几何注册**：新增 `MorphSourceKey(id, scope)`、`MorphSourceRegistration`、`rememberMorphSourceRegistration`、`Modifier.morphSource`；`MorphSourceExclusions` 通过实时 `localToRoot` 查询源卡位置并维护 `sourceBounds(key, viewport, near)`，源卡滑出屏幕或节点回收时回退到最后可见位置。同名源可用 scope 隔离，无 scope 的原始 id 仍按全局匹配。
- **自动并行形变协调**：同一 `LocalMorphSourceExclusions` 组内的 `MorphTransition` 自动参与层序与背景聚合（背景缩放取最小、模糊与压暗取最大、上层效果逐层累加），支持连续打断、退出中点击源卡续开并提升层序。新增 `MorphTransition.exitFadeAlpha` 与 `rememberMorphTransition(exitFade = true)`：退出总进度（含弹簧回弹收敛）达到 86% 后恢复源卡绘制并淡出 `morphPage`，淡出时长跟随真实剩余动画，不额外拉长总时长；传 `exitFade = false` 可关闭。

### 变更

- **源排除与查找性能**：源排除切换与源几何查找按变化集合增量失效，只重绘发生变化的源节点；无作用域查询走 `sourcesById` 二级索引，源节点绘制判定避免每帧拆箱分配。
- **并行协调器重构**：`ParallelMorphCoordinator` / `ParallelMorphSession` 改由 `MorphSourceExclusions` 的参与者注册表驱动自动并行，移除旧快照背景与 `refreshBackdrop` 接口；`MorphOverlayBackdrop` 统一背景缩放/模糊/压暗的聚合逻辑。

### 破坏性变更

- `rememberDrivenMorphTransition` 移除 `screenWidth` 参数（源几何与屏幕宽度无关）。
- `MorphTransition` 移除 `cardBounds` 属性，需要源几何时改用 `MorphSourceExclusions.sourceBounds` / `MorphSourceRegistration.boundsInRoot`。
- `MorphSourceExclusions.isExcluded(id)` 改为内部绘制期判定。
- 移除 `MirroredSnapshotBackdrop` 与 `HalfResBlurBox`，分别由 `LiveMirroredMorphBackdrop` 与 `Modifier.morphAboveBackdrop` 替代。

### 构建

- `:gallery` 的 Morph 示例同步迁移至 `LiveMirroredMorphBackdrop` 与 `MorphOverlayPage`。
- `AGENT.md` 补充形变接入完整示例、源标识作用域、自动并行、退出交接淡出与时序说明。

## [0.1.14] - 2026-12-21

### 修复

- **形变快照背景白边与透底**：`Modifier.morphSnapshotBackground` 移除 `sourceBackground` 参数与垫底实色，避免浅色底混进快照抗锯齿轮廓产生白边；轮廓外纵向拉伸带由只填下半部改为覆盖整段可见区，淡出期间不再透出背面背景。`morphSnapshotPainter` 在 `clipBottom ≤ 0` 时跳过整笔绘制。

### 构建

- `:gallery` 的 Morph 示例同步适配移除 `sourceBackground`。

## [0.1.13] - 2026-12-20

### 修复

- **`BlurBottomSheet` 预测性返回跟手受 `LocalNexioPredictiveBackEnabled` 开关控制**：开关关闭时不再把系统返回手势进度写入 `backProgress`，普通退场仍走 `backState.handler`（平板版同步）。

### 新增

- **就地弹层向宿主上报可见期**：新增 `NexioInlineDialogPresence` / `LocalNexioInlineDialogPresence`；`DialogLayout` 回退路径在可见期（含退场动画）向宿主计数，供 `HostedOverlay` 据此保持子树放置。

### 变更

- **微调 Morph 展开与背景缩放时长**：页面展开 `580/520ms` 调为 `570/510ms`，背景缩放展开 `760ms` 调为 `750ms`。

### 构建

- SoftGlass 依赖升至 `0.1.11`。

## [0.1.12] - 2026-12-20

### 新增

- **控件接入融球与按压高光**：`IconButton` / `TextButton` / `SegmentedControl` / `BottomBar` / `TabletNavigation` / `MorphDropdownMenu` / `SearchBar` 等按材质档接入 `drawBackdrop(melt = ...)` 与 `rememberGlassMeltBinding()`；`InteractiveHighlight` 自动持有并同步 `GlassPressLightState`，`ProvideGlassPressLight` 把它注入 `LocalGlassPressLight`，柔光 shader 在融球并集场里连续绘制光斑（无材质档仍走独立 Overlay 高光层）。`NexioNavStack`、`NexioPopupHost` 与 `DialogLayout` 各自使用独立 `GlassMeltGroup`，路由页 / 弹层 / 弹窗不跨层融球。搜索框、底栏与形变菜单接入水滴链（`rememberGlassBudState` / `glassBudRide`）与融球适配。
- **统一控件投影**：`TextButton` / `IconButton` / `SegmentedControl` / `MorphDropdownMenu` / `SearchBar` / `ListPopupLayout` 改走 SoftGlass 公共 `glassShadow` / `glassMeltShadow` 入口，投影轮廓与 G2 玻璃同源并接入融球遮罩；`SearchBar` 按实际材质状态门控水滴与阴影。
- **`motion` 新增绘制期源排除**：`MorphSourceExclusions` / `LocalMorphSourceExclusions` / `rememberMorphSourceExclusions()` / `Modifier.morphSourceExclusion(id)`。录制背景快照前调用 `excludeSources(ids)`、冻结快照后调用 `restoreSources()`，被标记的源元素在排除期间整笔跳过自己（不是 alpha=0），源背后的页面内容照常入画。判定在绘制期求值：不用把「隐藏源」做成组合期状态，集合是普通字段、不写 Snapshot 状态，也没有 draw 期写状态的失效回环。新增多源重载 `Modifier.morphSourceExclusions(ids)`，供同名课程聚合卡这类「一个节点对应多个源 id」的场景使用。两个 API 必须在绘制期之外调用：切换时会失效登记节点的绘制图层，让 `LazyColumn` / `Card` 等缓存图层在下一帧根绘制开头重录，源才会真的从快照里消失。`:gallery` 的 Morph 示例已改为两帧捕获（第一帧录带源整页裁卡片快照，第二帧录排除源后的背景快照）。
- **`IconButton` 预留形变源接入点**：新增可选参数 `morphSourceExclusionId`，排除生效时只跳过按钮本体三层（玻璃 / 高光 / 图标），外层 `drawBehind` 画的外圈阴影照常入画；设置页圆钮这类「只藏按钮、不留阴影缺口」的形变源可直接接入统一排除集合。
- **`ParallelMorphCoordinator.refreshBackdrop()`**：宿主的页面内容或尺寸变化时按当前排除集合重新录制共享背景，旧快照保持到新快照冻结后才替换，不重播展开动画；校园服务首页的考试预览/窗口变化接入此入口。
- **`HalfResBlurBox`**：给整块内容叠降采样模糊的容器（`blurRadiusPx` 绘制期读取），半径 > 0 时录进全屏图层、经半分辨率画布降采样模糊再放回，GPU 成本约为全分辨率 1/4；半径为 0 时直接绘制内容、不记图层不占离屏缓冲。形变覆盖层退出时叠其他会话的共享模糊改用它，`ParallelMorphCoordinator` 背景快照就位后的放行等待同步由两帧降为一帧。
- **`motion` 新增并行动画协调器**：`rememberParallelMorphCoordinator<T>(captureBackdrop, onSessionRemoved)` 管理多个 `ParallelMorphSession<T>`：会话打开即以起点卡态上屏，所有覆盖层仍接管源卡的会话都排除出背景快照（A 退出 + B 展开时排除 `{A, B}`）；A 退出播完后先等只排除剩余会话的新快照冻结，再在同一帧切换快照并移除 A 覆盖层；全部播完直接清空。提供 `backdropScale()` / `backdropBlur()` 聚合及 `otherBackdropScale()` / `otherBackdropBlur()` 供各覆盖层对齐源卡几何与共享模糊；`MorphTransition` 相应新增 `sourceScale`（默认 1）与 `morphReopenOnCardTap(onMiss=...)`。`ParallelMorphCoordinatorTest` 锁住排除集合与交接顺序。

### 变更

- **统一控件跟手形变参数**：胶囊按钮、底栏、搜索栏、分段控件与形变菜单统一走 `computeDragTransform`（拉伸 `0.008`、位移阻尼 `0.028`、按压放大 `4%`、下沉 `0.94`），清理重复常量与本地 `DragTransform` 实现；`glassTransform(binding)` 收紧通知范围，只在几何变化时通知对应绑定或所在组。
- **搜索框 / 底栏 / 菜单调整**：按压高光与融球状态按实际材质档统一门控，不再在无材质档留下融球注册或高光。

### 性能

- **玻璃控件的融球 / 投影开销收紧**：`glassShadow` 复用融球遮罩避免重复 `saveLayer`，投影层按形状 / 邻居缓存；`glassTransform` 定向通知取代整组广播；`SearchBar` 水滴与阴影按实际材质状态门控。

### 修复

- **`MorphTransition` 背景压暗支持浅色减弱系数**：新增 `MORPH_BACKGROUND_DIM_LIGHT` / `MORPH_BACKGROUND_DIM_LIGHT_CARD` 与 `Float.morphDimAlpha(isDark, lightMax)`，浅色主题下按比例减弱背景压暗，深色保持原值。
- **`NativeTextField` 密码框失焦后保持掩码显示**（Skiko 后端）。
- **`MorphTransition` 全屏预测性返回松手提交时位置/圆角跳变**：背景跟手抬升折进缩放进度时连 `gestureProgress` 也一起清零，页面圆角与跟手纵向偏移在提交首帧直接跳到松手前的终点值；现在只折背景分量，页面手势进度继续按 140ms 松手补间回零。收起期间纵向偏移改为按「松手那一刻的手势进度 × 退出进度」收敛，跟手不满 1 就提交也不再先跳一截（新增 `MorphReleaseContinuityTest` 锁住松手首帧的外框位置与圆角轮廓连续）。
- **列表内的形变源排除不生效**：`LazyColumn` 的 `clipScrollableContainer`、懒加载项自带的放置图层与 `Card` 的 `continuousSurface` 都是缓存绘制指令的 `graphicsLayer`，未失效时直接重放旧画面、不会走到子节点的 `draw`。只把源排除做成普通字段时，录制整页快照仍会把源画进去（作息编辑页列表行即如此）。现在 `morphSourceExclusion` 改为 `Modifier.Node` 并向集合登记，集合切换时失效这些节点所在的图层，让缓存在下一帧重录；新增 `MorphSourceExclusionTest` 锁住「列表行的源被排除、录制结束能画回来」。
- **并行形变连续打断修复与起步响应**：`ParallelMorphCoordinator` 等待放行期间保留 `pendingStart`，旧会话这时退出播完触发取消重启后，新会话仍会被放行（此前等待开始就清掉 `pendingStart`，重启会丢掉待放行会话，导致后续并行链路停住）。新增 `hasSessions` 布尔状态（只在 0↔1 变化），配合宿主把会话列表抽出 `CourseEditSessionHost`；`rememberMorphTransition` 新增 `autoStartSignal` 一次性放行信号，在协程里收集并直接放行，`CourseEditScreen` 的会话放行不再触发整页重组也不再额外等一帧。`ParallelMorphCoordinatorTest` 增加等待期重启不丢失放行与 ABCDA 多轮打断循环用例。
- **连续打断场景的形变性能与响应延迟**：`MorphSourceExclusions` 切换排除集合时只失效排除状态真正变化的源节点（`{A}` → `{A,B}` 只失效 B，`{A,B}` → `{B}` 只恢复 A），不再每次无差别失效屏幕上全部源节点；登记集合改为哈希集合。`ParallelMorphCoordinator` 改为单工作协程串行复查，只在正在录制/等待的排除集合或待放行会话过期时取消重启，同集合录制中的重复请求只记版本号继续复用，并用 `CoroutineStart.UNDISPATCHED` 立即起跑、尽快请求下一帧录制。`morphReopenOnCardTap` 不再在组合期读取 `animating` 状态（非形变段不消费事件），避免退出/续开边界让宿主编辑页整页重组。`ParallelMorphCoordinatorTest` 增加过期录制取消与同集合请求不重启用例，`MorphSourceExclusionTest` 增加增量失效用例。
- **`MorphTransition` 全屏松手提交时纵向先上后下**：松手提交后跟手偏移仍按 140ms 的松手补间收，而退出进度是从静止起步的弹簧、头几帧几乎没动，纵向偏移先归零就是「先向上」，随后退出把人拉下去才有「再向下」（纵向拖得越远越明显，纵向 800px 时首帧先抬 33px）。收起期间改按退出进度一起收（与 `anchorX` 同一条时钟），起点仍是松手那帧的同一个值。

## [0.1.11] - 2026-12-14

### 新增

- **`wasmJs` 目标**：`nexioui` 现在带一个 Web 目标，`wasmJsMain` 继承 `skikoMain`，与 Desktop / iOS 共用同一份 Skiko 实现；只有 overscroll 的平台判断补了 `Platform.wasm.kt`（返回 false）。默认开启，`-Pnexioui.wasm=false` 可关（JitPack 发布就关了，省掉 Node / Binaryen 工具链）。
- **`:gallery` 组件画廊**：Compose for Web（Wasm）应用模块，把库里的真组件直接画在浏览器里——没有截图、没有 CSS 复刻。四个真页面（概览 / 组件 / 浮层 / 动画）横向平铺、共享弹簧曲线切换；宽屏走库里的 `TabletNavigation` 侧栏，窄屏走 `BottomBar`。组件页 27 组控件各状态 1:1 照 NexioSchedule 真实用法；动画页三张卡：页面切换（`NexioNavStack`）、Morph 形变（`MorphTransition` 覆盖层 + 快照背景）、材质与阴影渐显（`rememberTopBarMaterialState` + `CollapsibleTopAppBar` 真实接线）。深浅色默认跟随浏览器偏好，玻璃采样层带主题指纹、切深浅色即时重录。
- **`TabletNavigation.topInset`**：新增可空参数，宿主可自定义侧栏顶部留白（画廊传 16dp）。
- **`MorphTransition` hold 开关**：`rememberMorphTransition(hold = true)` 替代原先直接传 `openHold` / `exitHold` 的写法，两个默认值提为公开常量 `HoldOpenDefault` / `HoldExitDefault`，仍可单独自定义。
- **GitHub Pages 发布**：`.github/workflows/gallery.yml` 构建 `:gallery:wasmJsBrowserDistribution` 并发布到 Pages。

### 修复

- **`MorphTransition` 全屏态松手提交**：跟手期的纵向偏移在提交首帧被整段丢掉（全屏时 `normalY` 恒为 0），页面先归零再开始收；改为 `normalY + followY` 续接，偏移随手势那条 140ms 回零一起收掉，其余帧逐位不变。
- **`MorphTransition.playClose`**：收尾补复位 `animating` / `closing`。常驻实例（不像 App 那样按需挂载重建）关闭一次后状态卡在 animating，导致再也打不开。

### 构建

- `settings.gradle.kts`：`repositoriesMode` 从 `FAIL_ON_PROJECT_REPOS` 放宽为 `PREFER_SETTINGS`（Kotlin 的 Node 插件会往工程塞仓库），并补 Node.js / Yarn / Binaryen 三个 Ivy 仓库。
- `gradle.properties`：`kotlin.js.yarn=false`，Web 前端依赖改走 npm（yarn 路线在本机遇 `kotlinWasmStoreYarnLock inputFile 不存在`）。
- **依赖跟宿主同批升级**：Kotlin `2.5.0`、Compose Multiplatform `1.13.0`、kotlinx-coroutines `1.11.0`、kotlinx-datetime `0.8.0`；`compileSdk` 提到 `37.1`（1.13 的 AAR 元数据要求），`android { withHostTest {} }` 消掉「commonTest 存在但没开宿主测试」的告警。
- `compose.*` 访问器在 1.13 标废弃：catalog 增加 `compose-{runtime,foundation,ui,material3,ui-test}` 显式坐标，`nexioui` 与 `:gallery` 全部改走 `libs.compose.*`（`desktop.currentOs` 一并换掉，显式坐标同样带全平台 skiko 二进制）。
- 适配 1.13 / 2.5 的编译告警：`LocalDate.monthNumber` → `month.number`、`dayOfMonth` → `day`；`@JsFun` 补 `@file:OptIn(ExperimentalWasmJsInterop::class)`；`TextFieldCompat.android.kt` 的四处 `runCatching` 语句改成库内 `ignoreFailure`；`invalidateDrawOnSampleTrack` 显式抑制「返回值未使用」。
- **AGP `9.5.3` / Gradle `9.9.3`**：与宿主同一批。
- **测试 API 跟随 1.13**：`runComposeUiTest` 迁到 `androidx.compose.ui.test.v2`（v2 默认 `StandardTestDispatcher`，行为更接近生产）；`jvmTest` 加 `--enable-native-access=ALL-UNNAMED`，消掉 skiko 在 JDK 24+ 的 restricted-method 警告。

### 变更

- **两条 skiko 文本框迁到 `TextFieldState`**（`TextField.skiko.kt` / `NativeTextField.skiko.kt`）：公开签名一字未动（仍是 `value` + `onValueChange`，含 `TextFieldValue` 重载），内部换成 1.13 的 `BasicTextField(state = …)` + `TextFieldDecorator`，`maxLength` 走 `InputTransformation.maxLengthTrim`（语义等同 Android 的 `LengthFilter`，超长截断而非整次作废），`singleLine/maxLines` 换算成 `TextFieldLineLimits`。密码框改用 `BasicSecureTextField` + `TextObfuscationMode.System`（刚敲的字符先亮一下再变圆点，跟 iOS/macOS 原生一致），原先的 `PasswordVisualTransformation` 已随旧签名废弃。
  - 受控同步规则：外部改值才回灌进 `TextFieldState`（`setTextAndPlaceCursorAtEnd` / `edit`），由输入引起的变化不回灌，否则光标会被顶到末尾；`TextFieldValue` 重载额外记一份「自己刚发出去的值」，避免父层慢一帧时把光标拽回去。

### 文档

- `README.md`：平台表补 Web 行，新增「组件画廊」一节（构建命令、目录结构、分层前提），修正「没有 web 目标」的说法。
- `AGENT.md`：采样层包名更正为 `com.haooz.softglass.backdrop.backdrops`（`GlassBackdrop` 接口仍在 `com.haooz.softglass.backdrop`），§2.5.2 示例补 import，§16 补 wasm 与画廊说明。

## [0.1.10] - 2026-12-13

### 新增

- `motion` 包新增形变快照工具，从宿主应用上移：`TransitionLayerSnapshot`（图层快照 + `freezeSource()` 光栅化副本）、`Modifier.morphSnapshotBackground(...)`（按源轮廓贴快照当形变页底）、`TransitionLayerImage`（按比例布快照）、`MirroredSnapshotBackdrop`（转场背景：居中缩小 + 3×3 镜像补齐 + 可选模糊）。
- 新增 `navstack`：通用页面栈转场。`NexioNavStack` 接管任意栈的整栈常驻渲染、整宽横移 + 下层视差、黑幕压暗、转场中圆角裁剪、预测性返回跟手与打断续播、每层 `SaveableStateHolder` 状态；`NavTransitionConfig` 暴露时长 / 曲线 / 视差 / 压暗 / 手势最短时长；`screenCornerRadii` 由宿主传入，与 `rememberMorphTransition` 的入参惯例一致。
- 新增转场信号契约：`LocalPageVisible`（被覆盖时停画）、`LocalContentFrozen`（转场中冻结页内动效）、`LocalMainLayerTranslation`（按窗口坐标采背景时的位移补偿）、`LocalMainLayerRedrawSignal`（归位补一帧重采样）、`Modifier.skipDrawWhen`、`Modifier.clipDuringTransition`。
- 新增 `resumeOnCurveRange`：`resumeOnCurve` 的反向通道版，支持退场（`invertGlobal`）与最短时长，供派生转场对齐页面栈的续播节奏。

### 调整

- 分割线统一口径：`DividerDefaults.Thickness` 0.75dp → **0.8dp**，`dividerLine` 由实色改为 **浅色 6% 黑 / 深色 10% 白**；下拉菜单的条目分界线与二级分界线一并改走默认值，不再各自写 0.5dp 与色值。

### 调整（形变保持段）

- `MorphTransition` 的保持段由「保持圆形」改为「胶囊圆角」：`openCircleHold` / `exitCircleHold` 更名 `openHold` / `exitHold`，`MorphAnimState.circleHold` 改为 `hold`。保持段把圆角口径换成胶囊（半径 = 可见短边一半），宽度再夹一道「不超过高」：形状只可能是竖胶囊或圆，高小于宽时收成圆，高度长过屏宽后自然回落整宽，过 `hold` 后过渡到屏幕物理圆角。启用保持段时只关裁切的退出过冲：进度冲过 0 的那几帧，可见高度停在源卡片高，不再先缩成一条；缩放曲线与进度映射保持原样。
- `MorphFrameGoldenTest` 因保持段几何变化重签黄金值。

### 文档

- 新增 `AGENT.md`：给 AI 的组件使用手册。§2.5 讲清 SoftGlass 与 NexioUI 的分工并立下「圆角一律 G2」硬约束，§14 红线新增对应条目，§15 速查表补 `softglass.shape` / `softglass.backdrop`。
- `README.md` 校正：材质档模糊口径（Soft 6 / 12 / 16 / 24，Liquid 4 / 8 / 12 / 20）、组件表补 `navstack` 与 `resumeOnCurve*`、`couigradientblur` 的公开范围（仅方向枚举）、新增「圆角只有一个来源：G2」小节、说明鸿蒙由下游源码复用而非独立制品。

### 修复

- 预测性返回先左滑再取消、接着从右滑不再跟手：手势起点（`touchX` 与起始边缘）改为离开 `InProgress` 即复位，换边也以当前帧重算，不再拿上一次左缘的起点去算右缘位移（结果为负、进度夹成 0）。
- 形变展开被打断后提交：横向与纵向各按原曲线续接（250 / 200 两条弹簧，落回卡片后越过约 2% / 0.6% 行程再停住），纵向不再先往上弹，轨迹的拐弯与全屏直接返回同一量级。
- 底部弹层（手机 / 平板）展开末端没有回弹：展开通道由 tween + `resumeTween` 改为整段 spring（`dampingRatio = 0.74`、`stiffness = 340`、`visibilityThreshold = 0.002`）。原写法在 `resumeOnCurve` 里被 `coerceIn(0, 1)` 截断，任何贝塞尔超调都弹不出来；现在落定前越过约 3% 行程再回，打断后的续开也从当前值 / 速度接着跑。

## [0.1.8] - 2026-12-12

### 调整

- 预测性返回进度改由「手指水平位移 / 屏宽」自算，不再读系统归一进度；`NavigationBackState` 移除 `backSwipeOffsetX`，新增经一阶低通的 `backProgressSmoothed`（`SWIPE_SMOOTH_ALPHA = 0.24`），弹层、下拉、对话框与形变统一读它。
- 预测性返回的取消与提交改为接续原曲线：被手势打断的动画从打断处沿原曲线跑完剩余行程，取消按展开曲线续开、提交按收起曲线续回，不再有固定时长的回弹。
- 新增 `CurveResume`（`resumeOnCurve` / `resumeOnCurveBack` / `resumeTween` / `resumeTweenBack`）：按缓动反解已走出的比例并截取剩余段，起点为 0 / 1 时等价于原时长与原曲线。
- 形变收起改为整段 spring 驱动，缩放、进度、位移共用一条弹簧，落到卡片后自然越界再回，越界段的缩小与外冲分开控制：`MORPH_EXIT_MILLIS`、`MORPH_EXIT_TRANS_MILLIS` 移除，新增 `MORPH_EXIT_BLUR_MILLIS = 320`。
- 形变展开被打断后的续开：进度、位移、缩放接回原展开曲线的后半段，纵向按原速继续上顶，横向锚点保持在跟手最后一帧；续开时底部裁切与缩放取同一段进度，底边不再抢先展开。
- 形变展开途中被打断并提交返回：横向落位改由左缘驱动收回源卡片、锚点固定在中心，不再先反向窜动再缩回。
- 全屏态的预测性返回取消，归位并入同一条续开曲线；`MORPH_GESTURE_SETTLE_MILLIS` 移除，手势落定不再依赖固定时长。
- `Switch` 关闭态轨道改为中性灰实色，移除悬停与按下蒙层，`SwitchColors` 去掉 `hoverOverlay` / `pressOverlay`。

### 修复

- 形变收起松手瞬间，页面底面圆角跳成直角：裁切底边不再被推到内容高度以下。
- 换屏或旋转后裁切底边可能为负，求轮廓时抛 `IllegalArgumentException`。

## [0.1.7] - 2026-12-10

### 新增

- `NumberPicker` 支持横向滚轮（`NumberPickerOrientation`）：横向与竖向共用同一套惯性、吸附与中心淡出，默认竖向时行为不变。
- `DateRangeCalendar` 新增 `showHeader` 与 `contentPadding`：嵌在卡片里时可收起月份标题行与翻月箭头，四周留白交给调用方。
- `MorphTransition` 新增 `circleHold`：先按进度把圆角收成圆形再过渡到屏幕圆角，预测返回松手时角部不再瞬间变方。
- 对话框新增 `LocalNexioDialogContentBackdrop`：面板内容单独录一层采样，窗内玻璃控件可同时吃到背后页面与面板内容。
- 对话框新增窗内弹层宿主（`NexioDialogInnerHost` / `LocalNexioDialogInnerStates`）：窗内下拉画在面板之上，不再依赖宿主 Scaffold。

### 调整

- 对话框内容换档（例如切换参数选择器）导致面板高度变化时，改为按弹簧收敛，收敛期间按动画高度重测内容，圆角与玻璃跟着一起长缩，不再跳变。

### 修复

- 下拉弹层翻到锚点上方时，二级菜单里向上伸出的选项点不动：唯一手势从面板画布改挂到铺满窗口的弹层宿主，越界按下不再被判为未命中（补上翻 / 下翻两个方向的回归测试）。
- 对话框内的下拉菜单挂到了最外层 Scaffold 的弹层宿主，被子面板遮住或落点错位：改为优先挂当前对话框自己的弹层。

## [0.1.6] - 2026-12-08

### 修复

- 「打开即全屏」的底部弹层（`isAlwaysExpanded`）拖不下来，现在下拉就能关闭。
- 形变下拉菜单向上展开时，二级菜单落点偏移、甚至贴到面板顶部：改为在面板本地坐标里测量行位置，缩放动画不再影响落点。
- 下拉菜单收起后会挡住旁边按钮的点击（外壳多出的内边距把命中区撑大）：收起态只让按钮本身响应手势。

## [0.1.5] - 2026-12-07

### 新增

- `rememberMorphTransition` 新增 `speed` 时长倍率：小面板可用大于 1 的值加快形变，默认 1 时行为不变。
- 底部弹层支持柔光玻璃背景与渐进模糊顶栏（`liquidGlassBackdrop` / `sheetGlassLayer`）。

### 调整

- 底部弹层玻璃样式按材质档与深浅色缓存稳定实例，展开 / 滚动不再重录采样层；拖拽把手按压进度合并为单条动画，在测量期换算宽度。
- 开关未选中轨道对比度降低；顶栏标题点击区垂直内边距改为 2dp。
- 依赖 SoftGlass 升至 `0.1.6`：实时采样层外扩与面板矩形分开计算。

### 修复

- 原生输入框重新挂载后强制重排并同步样式。
- 二级菜单上翻对齐并统一分界线与降级底色；弹窗内分段控件透出玻璃并修正阴影外圈。
- 重写两套下拉菜单的重组与命中热点，补上滑选层级优先级与钳制行为的回归测试。
- 底部弹层快速开关时，延迟任务不再把采样层挂到已关闭的弹层上。

## [0.1.4] - 2026-12-06

### 新增

- `MorphDropdownMenu(expandUpward = true)`：触发器在屏幕底部时向上展开。锚点固定、单向生长，内容对齐 / 缩放锚点 / 展开位移 / 让开量全部按正向镜像，二级菜单同步支持。
- `CollapsibleTopAppBar` 新增 `onTitleClick` 与 `titleTrailing`：标题可整体点击，右侧可挂指示图标。

### 调整

- `MorphDropdownMenu` 收起态的点击与拖动改由共享命中节点处理：不再截断同位置的下层兄弟，按下不消费，位移超 8dp 才放弃点击；按压高光与拉伸由它驱动。

### 修复

- `TabletNavigation` 侧栏条目点不动：侧栏从未把命中区间登记给面板手势，`containsMenu()` 恒为 false。

## [0.1.3] - 2026-12-06

### 新增

- `MorphDropdownMenu`（按钮形变下拉菜单）：42dp 玻璃按钮形变为面板，内容为菜单项；支持可选二级菜单。
- `OptionDropdownMenu`（选项下拉菜单）：设置项行 + 弹层，`DropdownItem.children` 非空即可展开二级。
- 二级菜单统一行为：点可展开项在其上叠一层，首行为该项本身（箭头顺时针转 90°），分割线后为子项；返回键先收二级；菜单滑选可悬停展开二级并连续滑选。
- `MorphDropdownMenu(baseStyle = ...)` 可替换玻璃基准样式，默认 `NexioGlassStyle`。
- 滚动边缘 `scrollEdge` 修饰符与滚动边缘状态；越界状态收归 `SharedScrollBehavior.edge`，材质只读真实位移。
- COUI 两遍可变半径高斯（`couigradientblur`）。
- `IconButton` 内容槽重载，图标描述挂到点击节点；`TextButton` 支持 `fillColor` / `textColor`。
- `NativeTextField` 支持焦点 / 键盘 / 密码，面板描边与设计稿对齐。
- `scrollEndHaptic` 支持水平方向；形变时长对外导出，背景快照退场与之对齐。

### 调整

- 下拉条目 `summary` 字号 14sp、与标题间距 2dp。
- 列表下拉菜单的二级路径整体重做：与形变菜单共用二级行、面板和动画状态；锚点改为浮点窗口坐标，消除闪烁、文字叠印与 1dp 偏移。
- 二级交接改为单手势单高光，消除开合空帧与重影。
- 底部弹窗：高度变化动画、标题间距、弹窗材质判据修正；内容采样层支持录制指纹与补充录制条件。
- 顶栏渐进模糊收敛采样点数与最大半径。
- 依赖 SoftGlass 升至 `0.1.5`；构建升至 Gradle 9.9.2、AGP 9.4.0；适配 Compose Multiplatform 1.12 的 Skiko `nativeCanvas` 与 `containerSize`。

### 修复

- Switch 点击释放时消费事件，避免与外层 clickable 同帧双触发。

## [0.1.2] - 2026-11-24

### 新增

- Switch：移植 COUI 开关，反馈进度改用 COUI 弹簧，滑块阴影改为模糊绘制。
- 平板导航：侧栏滑选遮罩接管选中态，顶栏胶囊支持拖动与快甩；切换图标改回设计稿自定义图标。
- OverlayDialog：抽出 `overlayDialogBackdrop` 作为弹窗采样层的统一判定点。

### 修复 / 调整

- 液态玻璃档改用清透口径；弹窗圆角统一为 42dp。
- TextField 底色改 `secondaryContainer`，对话框内用半透明叠加；小标题固定灰蓝色。
- 底栏 / 下拉 / 平板侧栏点按高光统一默认 500px。
- 源码注释精简为技术契约短句。
- 依赖 SoftGlass 升至 `0.1.4`（清透口径 / `bodyDensity` 所需），CI 与 JitPack 统一走该版本。

## [0.1.1] - 2026-11-19

### 新增

- Slider：`settleToKeyPoints` 锚点吸附模式，抬手、甩动、点按都直接落到最近锚点；手势与键盘逻辑拆成独立 Modifier。
- 下拉菜单：重写弹层布局，接入预测性返回手势。

### 修复

- 下拉退场多留一帧，底部弹窗恢复非莫奈中性底色。
- ArrowPreference 恢复箭头右侧间距。
- Background 恢复调用方传入的 `presetOverride`。
- 仓库更名为 NexioUI，iOS CI 改为拉取 SoftGlass 源码。

## [0.1.0] - 2026-11-18

首个公开版本。

### 新增

- Compose Multiplatform 控件库骨架：`commonMain` 一套源码，支持 Android、Desktop(JVM)、iOS。
- 主题系统 `NexioTheme`：语义色板、文字样式、深色模式、动态取色。
- 按压反馈：全库统一的 AGSL 按压高光 `InteractiveHighlight` 与整块淡色指示器 `NexioIndication`，不使用水波纹。
- 液态玻璃：基于 softglass 的 backdrop 采样，提供按钮、底栏、对话框、底部弹窗等玻璃组件。
- 滚动：弹簧回弹 `NexioOverscrollFactory`、滚动触感、嵌套滚动适配。
- 控件：Card / Button / TextButton / IconButton / Checkbox / Switch / Slider / 分段控件 / 搜索栏 / 数字与日期选择 / 进度条等。
- 弹层：`OverlayDialog`、`OverlayPopup`、`BlurBottomSheet`、下拉菜单，支持预测性返回手势。
- 布局：`Scaffold`（含弹层宿主 `NexioPopupHost`）、顶栏、渐进模糊顶栏、底栏、平板导航。
- 动效：弹簧动画、共享元素形变、弧形弯折、水波纹、背景特效。
- 偏好设置项：Arrow / Checkbox / Switch Preference。
