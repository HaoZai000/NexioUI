package com.haooz.nexioui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.arrowpreference.ArrowPreference
import com.haooz.nexioui.button.Button
import com.haooz.nexioui.button.ButtonDefaults
import com.haooz.nexioui.button.FlatIconButton
import com.haooz.nexioui.button.FlatTextButton
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.card.PressFeedbackType
import com.haooz.nexioui.cardexpand.CardExpand
import com.haooz.nexioui.checkbox.Checkbox
import com.haooz.nexioui.checkboxpreference.CheckboxLocation
import com.haooz.nexioui.checkboxpreference.CheckboxPreference
import com.haooz.nexioui.bottombar.BottomBar
import com.haooz.nexioui.bottombar.BottomBarItem
import com.haooz.nexioui.colorpalette.ColorPalette
import com.haooz.nexioui.daterangecalendar.DateRangeCalendar
import com.haooz.nexioui.dropdown.DropdownEntry
import com.haooz.nexioui.dropdown.DropdownItem
import com.haooz.nexioui.dropdown.MorphDropdownMenu
import com.haooz.nexioui.dropdown.MorphDropdownMenuItem
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.nexioui.dropdown.OptionDropdownMenu
import com.haooz.nexioui.divider.HorizontalDivider
import com.haooz.nexioui.icon.NexioIcons
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import com.haooz.nexioui.icon.extended.Add
import com.haooz.nexioui.icon.extended.Close
import com.haooz.nexioui.icon.extended.Delete
import com.haooz.nexioui.icon.extended.GridView
import com.haooz.nexioui.icon.extended.More
import com.haooz.nexioui.icon.extended.Ok
import com.haooz.nexioui.icon.extended.Search
import com.haooz.nexioui.iconbutton.IconButton
import com.haooz.nexioui.numberpicker.NumberPicker
import com.haooz.nexioui.numberpicker.NumberPickerOrientation
import com.haooz.nexioui.progressbar.ProgressBar
import com.haooz.nexioui.progressiveblurtopbar.ProgressiveBlurTopBar
import com.haooz.nexioui.progressindicator.CircularProgressIndicator
import com.haooz.nexioui.progressindicator.InfiniteProgressIndicator
import com.haooz.nexioui.progressindicator.LinearProgressIndicator
import com.haooz.nexioui.searchbar.InputField
import com.haooz.nexioui.searchbar.SearchBar
import com.haooz.nexioui.segmentedcontrol.SegmentedControl
import com.haooz.nexioui.slider.Slider
import com.haooz.nexioui.slider.SliderHapticEffect
import com.haooz.nexioui.switch.Switch
import com.haooz.nexioui.switchpreference.SwitchPreference
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.textfield.TextField
import com.haooz.nexioui.textbutton.TextButton
import com.haooz.nexioui.theme.NexioTheme
import kotlinx.datetime.LocalDate

/**
 * 一个分组 = 一条 SmallTitle + 紧贴着它的一张卡，整体是 LazyColumn 里的一个 item：
 * 组内不带间距，组与组之间由列表的 spacedBy(12.dp) 给。
 */
internal class GalleryGroup(
    val title: String? = null,
    val insideMargin: PaddingValues = PaddingValues(16.dp),
    val content: @Composable ColumnScope.() -> Unit,
)

/** 浮层状态走 CompositionLocal，组的内容不用带参数。 */
internal val LocalGalleryUi = staticCompositionLocalOf { GalleryUiState() }

internal fun galleryGroups(
    levelLabels: List<String>,
    levelIndex: Int,
    onLevel: (Int) -> Unit,
): List<GalleryGroup> = listOf(
    GalleryGroup(title = "01　SegmentedControl") {
        CardHeader(
            title = "材质档",
            hint = "SegmentedControl",
        )
        GlassStage(height = 104.dp) { stage ->
            SegmentedControl(
                options = levelLabels,
                selectedIndex = levelIndex,
                onSelect = onLevel,
                backdrop = stage,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
        }
    },
    GalleryGroup(title = "02　Card") {
        var taps by remember { mutableStateOf(0) }
        Card(
            onClick = { taps++ },
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
            pressFeedbackType = PressFeedbackType.Sink,
            colors = nestedCardColors(),
        ) {
            CardHeader(title = "示例标题", hint = "Card · 点击")
            NexioText(
                "辅助说明文本 · 点击 $taps 次",
                style = NexioTheme.textStyles.footnote1,
                color = NexioTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(10.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
            colors = nestedCardColors(),
        ) {
            CardHeader(title = "仅展示", hint = "Card · 无 onClick")
            NexioText(
                "没有 onClick 时不接按压，只画底色与 G2 圆角",
                style = NexioTheme.textStyles.footnote1,
                color = NexioTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    },
    GalleryGroup(title = "03　SmallTitle + Card + CardExpand", insideMargin = PaddingValues(0.dp)) {
        var expanded by remember { mutableStateOf(true) }
        var smartWeekend by remember { mutableStateOf(true) }
        ArrowPreference(
            title = "智能周末",
            summary = "辅助说明文本",
            onClick = { expanded = !expanded },
        )
        CardExpand(visible = expanded) {
            SwitchPreference(
                title = "带 summary 的开关",
                summary = "辅助说明文本",
                checked = smartWeekend,
                onCheckedChange = { smartWeekend = it },
            )
            SwitchPreference(
                title = "显示非本周",
                checked = smartWeekend,
                onCheckedChange = { smartWeekend = it },
            )
        }
    },
    GalleryGroup(title = "04　HorizontalDivider", insideMargin = PaddingValues(horizontal = 16.dp)) {
        NexioText(
            "外观",
            style = NexioTheme.textStyles.subtitle,
            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(vertical = 12.dp),
        )
        HorizontalDivider()
        NexioText(
            "固定 0.8dp、浅色 6% 黑 / 深色 10% 白，不要自己传 thickness 与 color",
            style = NexioTheme.textStyles.footnote2,
            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(vertical = 12.dp),
        )
    },
    GalleryGroup(title = "05　NexioText · NexioTextStyles") {
        val colorScheme = NexioTheme.colorScheme
        val styles = NexioTheme.textStyles
        CardHeader(title = "字号档位", hint = "NexioText · NexioTextStyles")
        listOf(
            "title1 · 32" to styles.title1,
            "title2 · 24" to styles.title2,
            "title3 · 20" to styles.title3,
            "headline1 · 17" to styles.headline1,
            "body1 · 16" to styles.body1,
            "footnote1 · 13" to styles.footnote1,
        ).forEach { (label, style) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NexioText(
                    label,
                    style = styles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.width(96.dp),
                )
                NexioText("档位示例文本", style = style)
            }
        }
    },
    GalleryGroup(title = "06　TextField") {
        var name by remember { mutableStateOf("示例文本") }
        var note by remember { mutableStateOf("") }
        CardHeader(
            title = "输入框",
            hint = "TextField",
        )
        TextField(
            value = name,
            onValueChange = { name = it },
            label = "单行输入",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        TextField(
            value = note,
            onValueChange = { note = it },
            label = "备注（多行）",
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        TextField(
            value = "教学楼 A302",
            onValueChange = {},
            label = "禁用",
            enabled = false,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        TextField(
            value = "只读文本",
            onValueChange = {},
            label = "只读",
            readOnly = true,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    },
    GalleryGroup(title = "07　SearchBar · InputField") {
        var query by remember { mutableStateOf("") }
        var searchExpanded by remember { mutableStateOf(false) }
        CardHeader(
            title = "搜索栏",
            hint = "SearchBar + InputField",
        )
        GlassStage(height = 104.dp, contentAlignment = Alignment.TopCenter) { stage ->
            SearchBar(
                inputField = {
                    InputField(
                        query = query,
                        onQueryChange = { query = it },
                        onSearch = { searchExpanded = false },
                        expanded = searchExpanded,
                        onExpandedChange = { searchExpanded = it },
                        label = "搜索内容",
                        backdrop = stage,
                        backdropAlpha = 0.8f,
                    )
                },
                onExpandedChange = { searchExpanded = it },
                expanded = searchExpanded,
                actionIcon = NexioIcons.Close,
                onActionClick = {
                    searchExpanded = false
                    query = ""
                },
                backdrop = stage,
                modifier = Modifier.fillMaxWidth(),
            ) {
            }
        }
    },
    GalleryGroup(title = "08　OptionDropdownMenu · MorphDropdownMenu", insideMargin = PaddingValues(0.dp)) {
        val options = listOf("选项一", "选项二", "选项三")
        var selectedIndex by remember { mutableStateOf(0) }
        var morphOpen by remember { mutableStateOf(false) }
        val scheme = NexioTheme.colorScheme
        // 这一组自己的一条采样层：只有卡片底色，面板和按钮都采它，绝不采自己
        val band = rememberLayerBackdrop()
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.matchParentSize().layerBackdrop(band, recordKey = NexioTheme.isDark)) {
                Box(Modifier.matchParentSize().background(scheme.surfaceContainer))
            }
            Column(Modifier.fillMaxWidth()) {
                CardHeader(
                    title = "下拉菜单",
                    hint = "OptionDropdownMenu / MorphDropdownMenu",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                )
                HorizontalDivider()
                OptionDropdownMenu(
                    title = "选择项",
                    entry = DropdownEntry(
                        items = options.mapIndexed { index, text ->
                            DropdownItem(
                                text = text,
                                selected = index == selectedIndex,
                                onClick = { selectedIndex = index },
                            )
                        },
                    ),
                    liquidGlassBackdrop = band,
                    modifier = Modifier.fillMaxWidth(),
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NexioText(
                        "更多操作",
                        fontSize = 17.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    MorphDropdownMenu(
                        show = morphOpen,
                        backdrop = band,
                        onExpand = { morphOpen = true },
                        onDismiss = { morphOpen = false },
                        triggerIcon = NexioIcons.More,
                    ) {
                        MorphDropdownMenuItem("菜单项一", onClick = { morphOpen = false })
                        MorphDropdownMenuItem(
                            text = "更多选项",
                            summary = "展开二级菜单",
                            submenuKey = "more-submenu",
                        ) {
                            MorphDropdownMenuItem("子选项一", onClick = { morphOpen = false })
                            MorphDropdownMenuItem("子选项二", onClick = { morphOpen = false })
                        }
                        MorphDropdownMenuItem("菜单项二", summary = "辅助说明文本", onClick = { morphOpen = false })
                        MorphDropdownMenuItem("菜单项三", selected = true, onClick = { morphOpen = false })
                    }
                }
            }
        }
    },
    GalleryGroup(title = "09　SwitchPreference", insideMargin = PaddingValues(0.dp)) {
        var a by remember { mutableStateOf(true) }
        var b by remember { mutableStateOf(false) }
        SwitchPreference(
            title = "智能周末",
            summary = "辅助说明文本",
            checked = a,
            onCheckedChange = { a = it },
        )
        SwitchPreference(
            title = "显示非本周",
            checked = b,
            onCheckedChange = { b = it },
        )
        SwitchPreference(
            title = "只读（禁用）",
            summary = "已禁用",
            checked = true,
            onCheckedChange = {},
            enabled = false,
        )
    },
    GalleryGroup(title = "10　CheckboxPreference", insideMargin = PaddingValues(0.dp)) {
        var a by remember { mutableStateOf(true) }
        var b by remember { mutableStateOf(false) }
        CheckboxPreference(
            title = "示例条目一",
            summary = "辅助说明文本",
            checked = a,
            onCheckedChange = { a = it; if (it) b = false },
            checkboxLocation = CheckboxLocation.End,
        )
        CheckboxPreference(
            title = "示例条目二",
            summary = "辅助说明文本",
            checked = b,
            onCheckedChange = { b = it; if (it) a = false },
        )
    },
    GalleryGroup(title = "11　ArrowPreference", insideMargin = PaddingValues(0.dp)) {
        ArrowPreference(
            title = "选择字段",
            summary = "取值 14.5sp",
            endActions = {
                NexioText(
                    "标准作息",
                    fontSize = 14.5.sp,
                    color = NexioTheme.colorScheme.onSurfaceVariantActions,
                    textAlign = TextAlign.End,
                )
            },
            onClick = {},
        )
        ArrowPreference(title = "节假日与调休", onClick = {})
        ArrowPreference(title = "不可点（禁用）", onClick = {}, enabled = false)
    },
    GalleryGroup(title = "12　Button") {
        Button(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            NexioText(
                "保存",
                fontSize = 17.sp,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(50.dp),
            enabled = false,
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            NexioText(
                "不可用",
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = {}, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            NexioText(
                "默认色 secondaryVariant",
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    },
    GalleryGroup(title = "13　Button（并排）") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FlatTextButton(text = "取消", onClick = {}, modifier = Modifier.weight(1f))
            FlatTextButton(
                text = "删除",
                onClick = {},
                modifier = Modifier.weight(1f),
                textColor = Color(0xFFF44336),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FlatTextButton(text = "不可用", onClick = {}, modifier = Modifier.weight(1f), enabled = false)
            FlatTextButton(text = "保存", onClick = {}, modifier = Modifier.weight(1f))
        }
    },
    GalleryGroup(title = "14　IconButton") {
        GlassStage(height = 112.dp) { stage ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconButton(onClick = {}, backdrop = stage, icon = NexioIcons.Add, contentDescription = "添加", iconSize = 24.dp)
                IconButton(onClick = {}, backdrop = stage, icon = NexioIcons.Search, contentDescription = "搜索", iconSize = 24.dp)
                IconButton(onClick = {}, backdrop = stage, icon = NexioIcons.Close, contentDescription = "关闭", iconSize = 25.dp)
                IconButton(onClick = {}, backdrop = stage, icon = NexioIcons.Delete, contentDescription = "删除", iconSize = 24.dp)
                IconButton(onClick = {}, backdrop = stage, icon = NexioIcons.Delete, contentDescription = "禁用", iconSize = 24.dp, enabled = false)
            }
        }
    },
    GalleryGroup(title = "15　TextButton") {
        GlassStage(height = 216.dp) { stage ->
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TextButton(text = "开始导入", onClick = {}, backdrop = stage, modifier = Modifier.width(240.dp))
                TextButton(text = "取消", onClick = {}, backdrop = stage, primary = false, modifier = Modifier.width(240.dp))
                TextButton(text = "禁用态", onClick = {}, backdrop = stage, enabled = false, modifier = Modifier.width(240.dp))
            }
        }
    },
    GalleryGroup(title = "16　FlatIconButton", insideMargin = PaddingValues(0.dp)) {
        val scheme = NexioTheme.colorScheme
        val pillColor = if (NexioTheme.isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.06f)
        ArrowPreference(
            title = "缩写预览",
            summary = "36dp",
            endActions = {
                FlatIconButton(
                    onClick = {},
                    backgroundColor = pillColor,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = NexioIcons.Ok,
                        contentDescription = "AI 缩写",
                        modifier = Modifier.size(18.dp),
                        tint = scheme.onSurface,
                    )
                }
            },
        )
        HorizontalDivider()
        ArrowPreference(
            title = "网页工具栏",
            summary = "桌面版",
            endActions = {
                FlatIconButton(
                    onClick = {},
                    backgroundColor = pillColor,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = NexioIcons.Search,
                        contentDescription = "搜索",
                        modifier = Modifier.size(20.dp),
                        tint = scheme.onSurface,
                    )
                }
            },
        )
    },
    GalleryGroup(title = "17　Slider") {
        var fontSize by remember { mutableStateOf(16f) }
        var continuous by remember { mutableStateOf(0.4f) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NexioText("正文字号", fontSize = 17.sp, color = NexioTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                NexioText(
                    "${fontSize.toInt()}sp（吸附 14 / 16 / 20 / 24）",
                    fontSize = 17.sp,
                    color = NexioTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                )
            }
            Slider(
                value = fontSize,
                onValueChange = { fontSize = it },
                valueRange = 14f..24f,
                showKeyPoints = true,
                keyPoints = listOf(14f, 16f, 20f, 24f),
                magnetThreshold = 0.05f,
                hapticEffect = SliderHapticEffect.Step,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            NexioText("连续值（无关键点）", fontSize = 15.sp, color = NexioTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = continuous,
                onValueChange = { continuous = it },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            NexioText("禁用", fontSize = 15.sp, color = NexioTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = 0.5f,
                onValueChange = {},
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    },
    GalleryGroup(title = "18　NumberPicker") {
        var week by remember { mutableStateOf(12) }
        var unit by remember { mutableStateOf(0) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NumberPicker(
                value = week,
                onValueChange = { week = it },
                range = 0..30,
                visibleItemCount = 3,
                itemHeight = 60.dp,
                wrapAround = true,
                label = { it.toString() },
                textStyle = NexioTheme.textStyles.title2,
                modifier = Modifier.weight(1f),
            )
            NumberPicker(
                value = unit,
                onValueChange = { unit = it },
                range = 0..2,
                visibleItemCount = 3,
                itemHeight = 60.dp,
                wrapAround = true,
                label = { listOf("周", "天", "小时")[it] },
                textStyle = NexioTheme.textStyles.title2,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        NumberPicker(
            value = week,
            onValueChange = { week = it },
            range = 0..30,
            visibleItemCount = 3,
            orientation = NumberPickerOrientation.Horizontal,
            label = { it.toString() },
            textStyle = NexioTheme.textStyles.title2,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        NumberPicker(
            value = week,
            onValueChange = {},
            range = 0..30,
            visibleItemCount = 3,
            enabled = false,
            label = { it.toString() },
            textStyle = NexioTheme.textStyles.title2,
            modifier = Modifier.fillMaxWidth(),
        )
    },
    GalleryGroup(title = "19　SegmentedControl（多档）") {
        var two by remember { mutableStateOf(0) }
        var four by remember { mutableStateOf(2) }
        GlassStage(height = 168.dp) { stage ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SegmentedControl(
                    options = listOf("周视图", "时间轴"),
                    selectedIndex = two,
                    onSelect = { two = it },
                    backdrop = stage,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
                SegmentedControl(
                    options = listOf("柔光", "液态", "磨砂", "无"),
                    selectedIndex = four,
                    onSelect = { four = it },
                    backdrop = stage,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
        }
    },
    GalleryGroup(title = "20　Switch · Checkbox") {
        var on by remember { mutableStateOf(true) }
        var off by remember { mutableStateOf(false) }
        var boxA by remember { mutableStateOf(ToggleableState.On) }
        var boxB by remember { mutableStateOf(ToggleableState.Off) }
        var boxC by remember { mutableStateOf(ToggleableState.Indeterminate) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Switch(checked = on, onCheckedChange = { on = it })
            Switch(checked = off, onCheckedChange = { off = it })
            Switch(checked = true, onCheckedChange = null, enabled = false)
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Checkbox(state = boxA, onClick = { boxA = nextToggle(boxA) })
            Checkbox(state = boxB, onClick = { boxB = nextToggle(boxB) })
            Checkbox(state = boxC, onClick = { boxC = nextToggle(boxC) })
            Checkbox(state = ToggleableState.On, onClick = {}, enabled = false)
        }
    },
    GalleryGroup(title = "21　ProgressBar") {
        var progress by remember { mutableStateOf(0.65f) }
        ProgressBar(
            progress = progress,
            color = NexioTheme.colorScheme.primary,
            foreground = NexioTheme.colorScheme.onSurfaceVariantActions,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Slider(
            value = progress,
            onValueChange = { progress = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        ProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(progress = 0.4f, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(progress = null, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            CircularProgressIndicator(progress = 0.6f, size = 32.dp)
            CircularProgressIndicator(progress = null, size = 32.dp)
            InfiniteProgressIndicator(color = NexioTheme.colorScheme.primary, size = 26.dp)
            Spacer(Modifier.weight(1f))
        }
    },
    GalleryGroup(title = "22　OverlayDialog") {
        val ui = LocalGalleryUi.current
        Button(
            onClick = { ui.showDialog = true },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            NexioText("打开对话框（带摘要）", fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { ui.showPlainDialog = true },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            NexioText("打开对话框（无摘要）", fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    },
    GalleryGroup(title = "23　BlurBottomSheet · BlurBottomSheetTablet") {
        val ui = LocalGalleryUi.current
        Button(
            onClick = { ui.showSheet = true },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            NexioText("打开底部弹层", fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { ui.showTabletSheet = true },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            NexioText("打开平板弹层", fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    },
    GalleryGroup(title = "24　ColorPalette") {
        var picked by remember { mutableStateOf(Color(0xFF2F6BFF)) }
        CardHeader(
            title = "色板",
            hint = "ColorPalette",
        )
        ColorPalette(
            color = picked,
            onColorChanged = { picked = it },
            cornerRadius = 20.dp,
            indicatorRadius = 12.dp,
        )
    },
    GalleryGroup(title = "25　DateRangeCalendar") {
        var start by remember { mutableStateOf(LocalDate(2026, 3, 9)) }
        var end by remember { mutableStateOf<LocalDate?>(LocalDate(2026, 3, 15)) }
        CardHeader(
            title = "日历",
            hint = "DateRangeCalendar",
        )
        DateRangeCalendar(
            selectedStart = start,
            selectedEnd = end,
            onRangeSelected = { newStart, newEnd ->
                start = newStart
                end = newEnd
            },
            contentPadding = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    },
    GalleryGroup(title = "26　ProgressiveBlurTopBar", insideMargin = PaddingValues(0.dp)) {
        CardHeader(
            title = "玻璃顶栏",
            hint = "ProgressiveBlurTopBar",
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
        )
        TopBarStage()
    },
    GalleryGroup(title = "27　BottomBar · TabletNavigation", insideMargin = PaddingValues(0.dp)) {
        var barIndex by remember { mutableStateOf(0) }
        var mode by remember { mutableStateOf(0) }
        CardHeader(
            title = "底栏 / 侧栏",
            hint = "BottomBar / TabletNavigation",
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
        )
        GlassStage(height = 62.dp, contentAlignment = Alignment.Center) { stage ->
            SegmentedControl(
                options = listOf("底栏", "侧栏"),
                selectedIndex = mode,
                onSelect = { mode = it },
                backdrop = stage,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        if (mode == 0) {
            BottomBarStage(selectedIndex = barIndex, onSelect = { barIndex = it })
        } else {
            SidebarStage(selectedIndex = barIndex, onSelect = { barIndex = it })
        }
    }
)

/** 搜索结果行：标题 + 副标题，左右贴齐搜索栏内缩。 */
@Composable
private fun SearchResultRow(title: String, summary: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        NexioText(title, style = NexioTheme.textStyles.headline1)
        NexioText(
            summary,
            style = NexioTheme.textStyles.footnote2,
            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 复选框三态循环：On → Off → Indeterminate → On。 */
private fun nextToggle(state: ToggleableState): ToggleableState = when (state) {
    ToggleableState.On -> ToggleableState.Off
    ToggleableState.Off -> ToggleableState.Indeterminate
    ToggleableState.Indeterminate -> ToggleableState.On
}

/** 搜索结果行：固定行高，标题 + 副标题，绝不叠字。 */
@Composable
private fun SearchRow(title: String, summary: String) {
    Row(
        modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            NexioText(title, style = NexioTheme.textStyles.headline1)
            NexioText(
                summary,
                style = NexioTheme.textStyles.footnote2,
                color = NexioTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
