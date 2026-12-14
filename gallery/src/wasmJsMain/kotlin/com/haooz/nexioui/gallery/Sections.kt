package com.haooz.nexioui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.arrowpreference.ArrowPreference
import com.haooz.nexioui.basiccomponent.BasicComponent
import com.haooz.nexioui.blurbottomsheet.BlurBottomSheet
import com.haooz.nexioui.bottombar.BottomBar
import com.haooz.nexioui.bottombar.BottomBarItem
import com.haooz.nexioui.button.Button
import com.haooz.nexioui.button.ButtonDefaults
import com.haooz.nexioui.button.FlatIconButton
import com.haooz.nexioui.button.FlatTextButton
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.card.CardDefaults
import com.haooz.nexioui.card.PressFeedbackType
import com.haooz.nexioui.cardexpand.CardExpand
import com.haooz.nexioui.cardexpand.cardContentSize
import com.haooz.nexioui.checkbox.Checkbox
import com.haooz.nexioui.checkboxpreference.CheckboxPreference
import com.haooz.nexioui.divider.HorizontalDivider
import com.haooz.nexioui.dropdown.DropdownEntry
import com.haooz.nexioui.dropdown.DropdownItem
import com.haooz.nexioui.dropdown.OptionDropdownMenu
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.extended.Add
import com.haooz.nexioui.icon.extended.Alarm
import com.haooz.nexioui.icon.extended.Delete
import com.haooz.nexioui.icon.extended.Edit
import com.haooz.nexioui.icon.extended.GridView
import com.haooz.nexioui.icon.extended.Home
import com.haooz.nexioui.icon.extended.More
import com.haooz.nexioui.icon.extended.Search
import com.haooz.nexioui.iconbutton.IconButton
import com.haooz.nexioui.overlaydialog.OverlayDialog
import com.haooz.nexioui.overlaydialog.overlayDialogBackdrop
import com.haooz.nexioui.progressbar.ProgressBar
import com.haooz.nexioui.progressindicator.CircularProgressIndicator
import com.haooz.nexioui.progressindicator.InfiniteProgressIndicator
import com.haooz.nexioui.progressindicator.LinearProgressIndicator
import com.haooz.nexioui.scaffold.Scaffold
import com.haooz.nexioui.segmentedcontrol.SegmentedControl
import com.haooz.nexioui.slider.Slider
import com.haooz.nexioui.smalltitle.SmallTitle
import com.haooz.nexioui.surface.Surface
import com.haooz.nexioui.switch.Switch
import com.haooz.nexioui.switchpreference.SwitchPreference
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.textbutton.TextButton
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.shape.continuousSurface

internal fun gallerySections(): List<GallerySection> = listOf(
    GallerySection(
        navLabel = "材质",
        title = "材质与玻璃",
        subtitle = "四档材质由 NexioMaterial.level 统一切换；玻璃像素来自 SoftGlass 的采样层。",
    ) { backdrop -> MaterialSection(backdrop) },
    GallerySection(
        navLabel = "容器",
        title = "容器与骨架",
        subtitle = "Card / Surface / Divider / SmallTitle / CardExpand —— 页面里所有「块」的基础。",
    ) { ContainerSection() },
    GallerySection(
        navLabel = "文本",
        title = "文本",
        subtitle = "唯一文本入口 NexioText，字号只从 NexioTextStyles 的档位里取。",
    ) { TextSection() },
    GallerySection(
        navLabel = "按钮",
        title = "按钮",
        subtitle = "玻璃胶囊 → Button，底部主操作 → TextButton，行内动作 → Flat*。",
    ) { backdrop -> ButtonSection(backdrop) },
    GallerySection(
        navLabel = "选择",
        title = "选择与输入",
        subtitle = "开关、复选、滑块、分段、数字选择器：状态全由调用方持有。",
    ) { backdrop -> InputSection(backdrop) },
    GallerySection(
        navLabel = "表单",
        title = "表单与偏好",
        subtitle = "设置页的统一组装：SmallTitle 分组 + 偏好项 + HorizontalDivider。",
    ) { backdrop -> PreferenceSection(backdrop) },
    GallerySection(
        navLabel = "进度",
        title = "反馈与进度",
        subtitle = "细线进度、线性 / 环形指示器，以及无进度的轨道绕行点。",
    ) { ProgressSection() },
    GallerySection(
        navLabel = "浮层",
        title = "浮层与弹层",
        subtitle = "对话框、底部弹层都挂到 Scaffold 内置的 NexioPopupHost，不再另起一套宿主。",
    ) { backdrop -> OverlaySection(backdrop) },
    GallerySection(
        navLabel = "导航",
        title = "导航",
        subtitle = "玻璃底栏：胶囊滑块 + 拖动跟手，选中态由 CapsuleSelector 内部驱动。",
    ) { backdrop -> NavigationSection(backdrop) },
)

// ---------------------------------------------------------------- 材质

@Composable
private fun MaterialSection(backdrop: GlassBackdrop) {
    Specimen(
        title = "玻璃控件",
        api = "IconButton / TextButton / SegmentedControl",
        desc = "页首切「材质档」：柔光带折射与方向光，液态换位移场，磨砂只留模糊，无材质退成纯色。",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconButton(
                onClick = {},
                backdrop = backdrop,
                icon = NexioIcons.Add,
                contentDescription = "添加",
            )
            IconButton(
                onClick = {},
                backdrop = backdrop,
                icon = NexioIcons.Search,
                contentDescription = "搜索",
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(text = "开始导入", onClick = {}, backdrop = backdrop)
            TextButton(text = "取消", onClick = {}, backdrop = backdrop, primary = false)
        }
    }

    Spacer(Modifier.height(14.dp))

    Specimen(
        title = "语义色 token",
        api = "NexioTheme.colorScheme",
        desc = "控件里不写十六进制，只用语义 token；换主题只换 token，不动组件。",
    ) {
        val cs = NexioTheme.colorScheme
        val tokens = listOf(
            "primary" to cs.primary,
            "primaryContainer" to cs.primaryContainer,
            "surface" to cs.surface,
            "surfaceVariant" to cs.surfaceVariant,
            "outline" to cs.outline,
            "onSurfaceVariant" to cs.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            tokens.chunked(2).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    rowItems.forEach { (name, color) ->
                        Row(
                            modifier = Modifier.width(200.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .continuousSurface(color, 10.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            NexioText(
                                name,
                                style = NexioTheme.textStyles.footnote1,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(14.dp))

    Specimen(
        title = "采样层",
        api = "rememberLayerBackdrop + Modifier.layerBackdrop",
        desc = "本页所有玻璃都采自同一层：墙纸 + 纸张。玻璃节点不能画在自己采样的子树里，" +
            "所以要把它放在录制层之外（见 AGENT.md §2.5.2）。",
    ) {
        NexioText(
            "backdrop 一旦被滚动改变，靠 contentVersion 通知采样节点重新采样；" +
                "需要固定画面时用 recordKey，key 不变就跳过重录。",
            style = NexioTheme.textStyles.footnote1,
            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

// ---------------------------------------------------------------- 容器

@Composable
private fun ContainerSection() {
    SpecimenRow(
        left = {
            Specimen(title = "Card · 纯展示", api = "Card") {
                Card(
                    colors = CardDefaults.defaultColors(color = cardColor()),
                    insideMargin = PaddingValues(16.dp),
                ) {
                    NexioText("高等数学", style = NexioTheme.textStyles.headline1)
                    Spacer(Modifier.height(4.dp))
                    NexioText(
                        "周一 1-2 节 · 教学楼 A302",
                        style = NexioTheme.textStyles.footnote1,
                        color = NexioTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        right = {
            var count by remember { mutableStateOf(0) }
            Specimen(title = "Card · 可点击", api = "onClick + PressFeedbackType.Sink") {
                Card(
                    onClick = { count++ },
                    pressFeedbackType = PressFeedbackType.Sink,
                    colors = CardDefaults.defaultColors(
                        color = NexioTheme.colorScheme.primary.copy(alpha = 0.22f),
                    ),
                    insideMargin = PaddingValues(16.dp),
                ) {
                    NexioText("点击 $count 次", style = NexioTheme.textStyles.headline1)
                    Spacer(Modifier.height(4.dp))
                    NexioText(
                        "按压时整块缩到 0.97，不是水波纹",
                        style = NexioTheme.textStyles.footnote1,
                        color = NexioTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )

    Spacer(Modifier.height(14.dp))

    SpecimenRow(
        left = {
            Specimen(title = "Surface", api = "Surface") {
                Surface(
                    color = panelColor(0.75f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        NexioText("一整块面板", style = NexioTheme.textStyles.headline2)
                        Spacer(Modifier.height(4.dp))
                        NexioText(
                            "不是列表项，就不该用 Card",
                            style = NexioTheme.textStyles.footnote1,
                            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        },
        right = {
            Specimen(title = "分组标题 + 分割线", api = "SmallTitle / HorizontalDivider") {
                Column {
                    SmallTitle("外观")
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    Spacer(Modifier.height(8.dp))
                    NexioText(
                        "分割线固定 0.8dp、浅色 6% 黑 / 深色 10% 白，不要传 thickness 与 color。",
                        style = NexioTheme.textStyles.footnote1,
                        color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        },
    )

    Spacer(Modifier.height(14.dp))

    Specimen(
        title = "CardExpand",
        api = "CardExpand + Modifier.cardContentSize()",
        desc = "展开区自己不做动画，由 CardExpand 负责显隐、外层卡片负责高度补间。",
    ) {
        var expanded by remember { mutableStateOf(false) }
        Card(
            modifier = Modifier.cardContentSize(),
            colors = CardDefaults.defaultColors(color = cardColor()),
            insideMargin = PaddingValues(0.dp),
        ) {
            ArrowPreference(
                title = "课程颜色",
                summary = if (expanded) "收起" else "展开",
                endActions = {},
                onClick = { expanded = !expanded },
            )
            CardExpand(visible = expanded, expandFrom = Alignment.Top) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    NexioText(
                        "展开区里可以放取色器、滑块或一段说明，卡片高度跟着 spring 长。",
                        style = NexioTheme.textStyles.footnote1,
                        color = NexioTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 文本

@Composable
private fun TextSection() {
    val styles: List<Pair<String, TextStyle>> = with(NexioTheme.textStyles) {
        listOf(
            "title1 · 32sp" to title1,
            "title2 · 24sp" to title2,
            "title3 · 20sp" to title3,
            "title4 · 18sp" to title4,
            "headline1 · 17sp" to headline1,
            "headline2 · 16sp" to headline2,
            "main · 17sp" to main,
            "paragraph · 17sp" to paragraph,
            "body1 · 16sp" to body1,
            "body2 · 14sp" to body2,
            "subtitle · 14sp 粗" to subtitle,
            "footnote1 · 13sp" to footnote1,
            "footnote2 · 11sp" to footnote2,
            "button · 17sp" to button,
        )
    }
    Specimen(
        title = "字号档位",
        api = "NexioText(style = NexioTheme.textStyles.*)",
        desc = "同一页最多用到三档；说明文字用 footnote1，不要用 body2 再手动调色。",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            styles.forEach { (label, style) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NexioText(
                        label,
                        style = NexioTheme.textStyles.footnote2,
                        color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.width(150.dp),
                    )
                    NexioText("春季学期 · 第 12 周", style = style)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 按钮

@Composable
private fun ButtonSection(backdrop: GlassBackdrop) {
    SpecimenRow(
        left = {
            Specimen(title = "Button · 内容槽", api = "Button / ButtonDefaults") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {}) {
                        NexioText("保存", style = NexioTheme.textStyles.button)
                    }
                    Button(onClick = {}, colors = ButtonDefaults.buttonColorsPrimary()) {
                        NexioText("开始导入", style = NexioTheme.textStyles.button)
                    }
                    Button(onClick = {}, enabled = false) {
                        NexioText("不可用", style = NexioTheme.textStyles.button)
                    }
                }
            }
        },
        right = {
            Specimen(title = "TextButton · 玻璃", api = "backdrop 必填") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(text = "开始导入", onClick = {}, backdrop = backdrop)
                    TextButton(text = "取消", onClick = {}, backdrop = backdrop, primary = false)
                    TextButton(text = "禁用态", onClick = {}, backdrop = backdrop, enabled = false)
                }
            }
        },
    )

    Spacer(Modifier.height(14.dp))

    SpecimenRow(
        left = {
            Specimen(title = "Flat 系列 · 无玻璃", api = "FlatTextButton / FlatIconButton") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlatTextButton(text = "全部", onClick = {})
                        FlatTextButton(text = "未完成", onClick = {})
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlatIconButton(onClick = {}, backgroundColor = NexioTheme.colorScheme.surfaceVariant) {
                            NexioText("Aa", style = NexioTheme.textStyles.footnote1)
                        }
                        FlatIconButton(onClick = {}, backgroundColor = NexioTheme.colorScheme.surfaceVariant) {
                            NexioText("B", style = NexioTheme.textStyles.footnote1)
                        }
                    }
                }
            }
        },
        right = {
            Specimen(title = "IconButton · 玻璃圆钮", api = "IconButton") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton(onClick = {}, backdrop = backdrop, icon = NexioIcons.Add, contentDescription = "添加")
                    IconButton(onClick = {}, backdrop = backdrop, icon = NexioIcons.Edit, contentDescription = "编辑")
                    IconButton(onClick = {}, backdrop = backdrop, icon = NexioIcons.More, contentDescription = "更多")
                    IconButton(onClick = {}, backdrop = backdrop, icon = NexioIcons.Delete, contentDescription = "删除")
                }
            }
        },
    )
}

// ---------------------------------------------------------------- 选择

@Composable
private fun InputSection(backdrop: GlassBackdrop) {
    SpecimenRow(
        left = {
            var on by remember { mutableStateOf(true) }
            var another by remember { mutableStateOf(false) }
            Specimen(title = "Switch", api = "onCheckedChange 可空") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NexioText("动态背景", style = NexioTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                        Switch(checked = on, onCheckedChange = { on = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NexioText("仅 Wi-Fi 同步", style = NexioTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                        Switch(checked = another, onCheckedChange = { another = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NexioText("只读（禁用）", style = NexioTheme.textStyles.footnote1, modifier = Modifier.weight(1f))
                        Switch(checked = true, onCheckedChange = null, enabled = false)
                    }
                }
            }
        },
        right = {
            var checked by remember { mutableStateOf(true) }
            Specimen(title = "Checkbox", api = "state: ToggleableState") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            state = if (checked) ToggleableState.On else ToggleableState.Off,
                            onClick = { checked = !checked },
                        )
                        Spacer(Modifier.width(8.dp))
                        NexioText("显示周末", style = NexioTheme.textStyles.footnote1)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(state = ToggleableState.Indeterminate, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        NexioText(
                            "半选（不可点）",
                            style = NexioTheme.textStyles.footnote1,
                            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        },
    )

    Spacer(Modifier.height(14.dp))

    SpecimenRow(
        left = {
            var ratio by remember { mutableStateOf(0.42f) }
            var step by remember { mutableStateOf(16f) }
            Specimen(title = "Slider", api = "连续 / 关键点吸附") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NexioText(
                        "壁纸亮度 ${(ratio * 100).toInt()}%",
                        style = NexioTheme.textStyles.footnote1,
                    )
                    Slider(value = ratio, onValueChange = { ratio = it })
                    Spacer(Modifier.height(10.dp))
                    NexioText("字号 ${step.toInt()}sp（吸附 14 / 16 / 20 / 24）", style = NexioTheme.textStyles.footnote1)
                    Slider(
                        value = step,
                        onValueChange = { step = it },
                        valueRange = 12f..24f,
                        showKeyPoints = true,
                        keyPoints = listOf(14f, 16f, 20f, 24f),
                        settleToKeyPoints = true,
                    )
                }
            }
        },
        right = {
            var tab by remember { mutableStateOf(0) }
            var week by remember { mutableStateOf(12) }
            Specimen(title = "SegmentedControl + NumberPicker", api = "backdrop / range") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SegmentedControl(
                        options = remember { listOf("周视图", "时间轴") },
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        backdrop = backdrop,
                    )
                    Box(Modifier.height(150.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        NumberPickerInline(week) { week = it }
                    }
                    NexioText(
                        "第 $week 周",
                        style = NexioTheme.textStyles.footnote1,
                        color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        },
    )
}

@Composable
private fun NumberPickerInline(value: Int, onChange: (Int) -> Unit) {
    com.haooz.nexioui.numberpicker.NumberPicker(
        value = value,
        onValueChange = onChange,
        range = 1..30,
        label = { "第 $it 周" },
        visibleItemCount = 3,
    )
}

// ---------------------------------------------------------------- 表单

@Composable
private fun PreferenceSection(backdrop: GlassBackdrop) {
    Specimen(
        title = "设置页配方",
        api = "SmallTitle + 偏好项 + HorizontalDivider",
        desc = "整行可点由组件内部处理，外层不要再套 Modifier.clickable。",
    ) {
        var remind by remember { mutableStateOf(true) }
        var weekend by remember { mutableStateOf(false) }
        var repeat by remember { mutableStateOf("每周") }
        Card(
            colors = CardDefaults.defaultColors(color = cardColor()),
            insideMargin = PaddingValues(0.dp),
        ) {
            SmallTitle("课程提醒")
            SwitchPreference(
                checked = remind,
                onCheckedChange = { remind = it },
                title = "下节课提醒",
                summary = "提前 10 分钟，附上课地点",
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            ArrowPreference(
                title = "提醒提前量",
                summary = "默认 10 分钟",
                endActions = {
                    NexioText("10 分钟", style = NexioTheme.textStyles.footnote1)
                },
                onClick = {},
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            CheckboxPreference(
                title = "智能显示周末",
                checked = weekend,
                onCheckedChange = { weekend = it },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            OptionDropdownMenu(
                entry = DropdownEntry(
                    items = listOf("每天", "每周", "自定义…").map { text ->
                        DropdownItem(
                            text = text,
                            selected = text == repeat,
                            onClick = { repeat = text },
                        )
                    },
                ),
                title = "重复",
                summary = "按天还是按周",
            )
        }
    }

    Spacer(Modifier.height(14.dp))

    Specimen(
        title = "BasicComponent · 自定义行",
        api = "BasicComponent（无 title 重载）",
        desc = "整行自由排版走内容重载；有 title 的重载只能往 startAction / endActions / bottomAction 里填槽。",
    ) {
        BasicComponent(onClick = {}) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .continuousSurface(NexioTheme.colorScheme.primary.copy(alpha = 0.18f), 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    NexioText("12", style = NexioTheme.textStyles.footnote1, color = NexioTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    NexioText("第 12 周", style = NexioTheme.textStyles.headline2)
                    NexioText(
                        "本周共 9 节课，周三下午空",
                        style = NexioTheme.textStyles.footnote1,
                        color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                NexioText("查看", style = NexioTheme.textStyles.footnote1, color = NexioTheme.colorScheme.primary)
            }
        }
    }
}

// ---------------------------------------------------------------- 进度

@Composable
private fun ProgressSection() {
    var progress by remember { mutableStateOf(0.42f) }
    Specimen(
        title = "细线进度",
        api = "ProgressBar(progress) / progress = null",
        desc = "HyperOS 口径的细线条：高度固定 BarHeight，不要自己改。",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            NexioText("导入进度 ${(progress * 100).toInt()}%", style = NexioTheme.textStyles.footnote1)
            ProgressBar(progress = progress)
            Slider(value = progress, onValueChange = { progress = it })
            NexioText("不确定态（progress = null）", style = NexioTheme.textStyles.footnote1)
            ProgressBar(progress = null)
        }
    }

    Spacer(Modifier.height(14.dp))

    SpecimenRow(
        left = {
            Specimen(title = "线性 / 环形", api = "Linear / CircularProgressIndicator") {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LinearProgressIndicator(progress = 0.65f)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(progress = 0.75f, size = 28.dp)
                        CircularProgressIndicator(progress = null, size = 28.dp)
                    }
                }
            }
        },
        right = {
            Specimen(title = "无进度任务", api = "InfiniteProgressIndicator") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfiniteProgressIndicator(size = 24.dp, color = NexioTheme.colorScheme.primary)
                    NexioText(
                        "AI 正在生成课表…",
                        style = NexioTheme.textStyles.footnote1,
                        color = NexioTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

// ---------------------------------------------------------------- 浮层

@Composable
private fun OverlaySection(backdrop: GlassBackdrop) {
    var showDialog by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var remind by remember { mutableStateOf(true) }

    Specimen(
        title = "对话框 / 底部弹层",
        api = "OverlayDialog / BlurBottomSheet",
        desc = "两个都注册在根 Scaffold 的 popupHost 上；按钮由调用方放进 content，库不预设确定/取消。",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { showDialog = true }) {
                NexioText("打开对话框", style = NexioTheme.textStyles.button)
            }
            Button(onClick = { showSheet = true }) {
                NexioText("打开底部弹层", style = NexioTheme.textStyles.button)
            }
        }
    }

    OverlayDialog(
        show = showDialog,
        title = "删除这节课？",
        summary = "删除后不可恢复，课程颜色与备注会一起清掉。",
        liquidGlassBackdrop = overlayDialogBackdrop(backdrop),
        onDismissRequest = { showDialog = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = "取消",
                onClick = { showDialog = false },
                backdrop = overlayDialogBackdrop(backdrop),
                primary = false,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "删除",
                onClick = { showDialog = false },
                backdrop = overlayDialogBackdrop(backdrop),
                modifier = Modifier.weight(1f),
            )
        }
    }

    BlurBottomSheet(
        show = showSheet,
        title = "添加课程",
        onDismissRequest = { showSheet = false },
        endAction = {
            Box(Modifier.width(92.dp)) {
                TextButton(
                    text = "保存",
                    onClick = { showSheet = false },
                    backdrop = overlayDialogBackdrop(backdrop),
                )
            }
        },
        liquidGlassBackdrop = overlayDialogBackdrop(backdrop),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            ArrowPreference(
                title = "上课时间",
                endActions = {
                    NexioText("周一 08:00", style = NexioTheme.textStyles.footnote1)
                },
                onClick = {},
            )
            HorizontalDivider()
            SwitchPreference(
                checked = remind,
                onCheckedChange = { remind = it },
                title = "上课提醒",
                summary = "提前 10 分钟",
            )
            HorizontalDivider()
            OptionDropdownMenu(
                entry = DropdownEntry(
                    items = listOf(
                        DropdownItem("单周", selected = true),
                        DropdownItem("双周"),
                    ),
                ),
                title = "周次",
            )
        }
    }
}

// ---------------------------------------------------------------- 导航

@Composable
private fun NavigationSection(backdrop: GlassBackdrop) {
    var tab by remember { mutableStateOf(0) }
    val items = remember {
        listOf(
            BottomBarItem(icon = NexioIcons.Home, label = "课表"),
            BottomBarItem(icon = NexioIcons.Alarm, label = "今日"),
            BottomBarItem(icon = NexioIcons.GridView, label = "统计"),
        )
    }
    Specimen(
        title = "BottomBar",
        api = "BottomBar / BottomBarItem",
        desc = "3–5 项；点按切换、拖动跟手、松手吸最近页签。右侧圆钮由调用方单独叠 IconButton。",
    ) {
        Box(Modifier.fillMaxWidth().height(78.dp), contentAlignment = Alignment.Center) {
            BottomBar(
                items = items,
                selectedIndex = tab,
                onSelect = { tab = it },
                backdrop = backdrop,
            )
        }
    }

    Spacer(Modifier.height(14.dp))

    Specimen(
        title = "页面骨架",
        api = "Scaffold（内置 NexioPopupHost）",
        desc = "这一页本身就是 Scaffold + 录制层 + LazyColumn 的组合；顶栏三件套在完整应用里换成 CollapsibleTopAppBar。",
    ) {
        val code = """
            Scaffold(
                modifier = Modifier.layerBackdrop(backdrop),
                topBar = { CollapsibleTopAppBar(title = "设置", scrollBehavior = behavior) },
            ) { padding ->
                LazyColumn(
                    modifier = Modifier.scrollEdge(listState, behavior),
                    contentPadding = PaddingValues(top = topBarContentTopPadding(behavior)),
                ) { items { ... } }
            }
        """.trimIndent()
        CodeBlock(code)
    }
}
