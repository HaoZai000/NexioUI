package com.haooz.nexioui.gallery

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.arrowpreference.ArrowPreference
import com.haooz.nexioui.button.Button
import com.haooz.nexioui.button.ButtonDefaults
import com.haooz.nexioui.divider.HorizontalDivider
import com.haooz.nexioui.bottombar.BottomBar
import com.haooz.nexioui.tabletnav.TabletNavItem
import com.haooz.nexioui.tabletnav.TabletNavState
import com.haooz.nexioui.tabletnav.TabletNavigation
import com.haooz.nexioui.bottombar.BottomBarItem
import com.haooz.nexioui.blurbottomsheet.BlurBottomSheet
import com.haooz.nexioui.blurbottomsheet.BlurBottomSheetTablet
import com.haooz.nexioui.blurbottomsheet.LocalSheetContentBackdrop
import com.haooz.nexioui.button.FlatTextButton
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.card.CardDefaults
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.extended.Add
import com.haooz.nexioui.icon.extended.Album
import com.haooz.nexioui.icon.extended.GridView
import com.haooz.nexioui.icon.extended.Edit
import com.haooz.nexioui.icon.extended.Home
import com.haooz.nexioui.icon.extended.More
import com.haooz.nexioui.icon.extended.Close
import com.haooz.nexioui.icon.extended.Ok
import com.haooz.nexioui.iconbutton.IconButton
import com.haooz.nexioui.overlaydialog.OverlayDialog
import com.haooz.nexioui.smalltitle.SmallTitle
import com.haooz.nexioui.switchpreference.SwitchPreference
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.progressiveblurtopbar.ProgressiveBlurTopBar
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlin.math.roundToInt

/** 页首：一张普通 Card（标题 + 说明），下面一张分组卡放深色开关。 */
@Composable
internal fun HeroCard(dark: Boolean, onDarkChange: (Boolean) -> Unit) {
    val colorScheme = NexioTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
            NexioText(
                "NexioUI",
                style = NexioTheme.textStyles.title1.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(Modifier.height(6.dp))
            NexioText(
                "Compose Multiplatform 控件库 · 柔光玻璃 · G2 连续圆角",
                style = NexioTheme.textStyles.body1,
                color = colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            NexioText(
                "这一页没有一个控件是图片：每个都是 nexioui 的 wasmJs 制品，由 Compose 在浏览器里现场绘制。" +
                    "下面的摆法照抄 NexioSchedule：分组卡 + 行组件 + 弹层 + 底栏，尺寸与参数都用真实用法。",
                style = NexioTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }

        Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            Column(Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = "深色",
                    summary = "关掉它看浅色纸面：底是主题 surface，卡片是 surfaceContainer",
                    checked = dark,
                    onCheckedChange = onDarkChange,
                )
            }
        }
    }
}

/** 一个分组：SmallTitle 紧贴着卡，组内不放间距。 */
@Composable
internal fun GroupView(group: GalleryGroup) {
    val body = group.content
    Column(Modifier.fillMaxWidth()) {
        if (group.title != null) {
            SmallTitle(text = group.title)
        }
        Card(modifier = Modifier.fillMaxWidth(), insideMargin = group.insideMargin) {
            body()
        }
    }
}

/** 卡里再叠一张卡时的底色：浅色 6% 黑，深色 10% 白。 */
@Composable
internal fun nestedCardColors() = CardDefaults.defaultColors(
    color = if (NexioTheme.isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.06f),
)

/** 卡里的一行说明：左标题、右 API 名，下面可跟一句解释。 */
@Composable
internal fun CardHeader(
    title: String,
    hint: String? = null,
    modifier: Modifier = Modifier,
) {
    val colorScheme = NexioTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NexioText(
            title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (hint != null) {
            NexioText(
                hint,
                style = NexioTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.End,
            )
        }
    }
}

/**
 * 玻璃展位：这一条带单独录进采样层，玻璃控件挂在层外去采样它。
 * 采样层里放的是「页面内容」（几张示例卡），不是说明文字：玻璃透过去看到的是真像素。
 */
@Composable
internal fun GlassStage(
    height: Dp = 120.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    contentAlignment: Alignment = Alignment.Center,
    sampleScrollable: Boolean = false,
    content: @Composable BoxScope.(GlassBackdrop) -> Unit,
) {
    val colorScheme = NexioTheme.colorScheme
    val stage = rememberLayerBackdrop()
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(Modifier.matchParentSize().layerBackdrop(stage, recordKey = NexioTheme.isDark)) {
            Box(Modifier.matchParentSize().background(colorScheme.surfaceContainer))
            if (sampleScrollable) {
                // 拖动看内容动：只接拖拽、不接滚轮，避免和页面 LazyColumn 抢滚动
                var dragY by remember { mutableStateOf(0f) }
                val density = LocalDensity.current
                val maxOffset = with(density) { (height * 2).toPx() }
                Box(
                    Modifier
                        .matchParentSize()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                dragY = (dragY + delta).coerceIn(-maxOffset, 0f)
                            },
                        ),
                ) {
                    Box(Modifier.fillMaxWidth().offset { IntOffset(0, dragY.roundToInt()) }) {
                        Column(Modifier.fillMaxWidth()) {
                            repeat(6) { index ->
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .height(56.dp)
                                        .background(
                                            color = colorScheme.surface,
                                            shape = ContinuousRoundedRectangle(16.dp),
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(
            Modifier.matchParentSize().padding(contentPadding),
            contentAlignment = contentAlignment,
        ) {
            content(stage)
        }
    }
}


/**
 * 玻璃顶栏展位：一叠卡片自己在内层滚动，顶栏压在最上面。
 * 顶栏高度 56dp，滚动内容从它下面开始（顶部让 56 + 8）。
 */
@Composable
internal fun TopBarStage(height: Dp = 320.dp) {
    val stage = rememberLayerBackdrop()
    val scroll = rememberScrollState()
    val scheme = NexioTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(height)) {
        // 采样层：底色 + 可滚动的多张卡片
        Box(Modifier.matchParentSize().layerBackdrop(stage, recordKey = NexioTheme.isDark)) {
            Box(Modifier.matchParentSize().background(scheme.surfaceContainer))
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = 8.dp, end = 8.dp, top = 64.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SampleCards()
            }
        }
        // 顶栏：在采样层之外，采的就是上面那叠卡片
        ProgressiveBlurTopBar(
            backdrop = stage,
            height = 56.dp,
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
        ) {
        }
        // 标题行自己摆在 56dp 的带上，不受顶栏内部 inset 影响
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NexioText("组件示例", style = NexioTheme.textStyles.title3)
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = {},
                backdrop = stage,
                icon = NexioIcons.Add,
                contentDescription = "添加",
                iconSize = 24.dp,
            )
        }
    }
}

/** 顶栏 / 底栏下面那一叠示例卡。 */
@Composable
private fun SampleCards() {
    val scheme = NexioTheme.colorScheme
    val courses = listOf(
        Triple("示例条目一", "辅助说明文本", "标签"),
        Triple("示例条目二", "辅助说明文本", "标签"),
        Triple("示例条目三", "辅助说明文本", "标签"),
        Triple("示例条目四", "辅助说明文本", "标签"),
        Triple("示例条目五", "辅助说明文本", "标签"),
        Triple("示例条目六", "辅助说明文本", "标签"),
        Triple("示例条目七", "辅助说明文本", "标签"),
        Triple("示例条目八", "辅助说明文本", "标签"),
        Triple("示例条目九", "辅助说明文本", "标签"),
        Triple("示例条目十", "辅助说明文本", "标签"),
    )
    courses.forEach { (title, time, room) ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
            colors = nestedCardColors(),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    NexioText(title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    NexioText(
                        time,
                        style = NexioTheme.textStyles.footnote1,
                        color = scheme.onSurfaceVariantSummary,
                    )
                }
                NexioText(
                    room,
                    style = NexioTheme.textStyles.footnote1,
                    color = scheme.onSurfaceVariantActions,
                )
            }
        }
    }
}


/** 玻璃底栏展位：一叠卡片在内层滚动，底栏悬浮在最下面。 */
@Composable
internal fun BottomBarStage(
    height: Dp = 320.dp,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val stage = rememberLayerBackdrop()
    val scroll = rememberScrollState()
    val scheme = NexioTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(Modifier.matchParentSize().layerBackdrop(stage, recordKey = NexioTheme.isDark)) {
            Box(Modifier.matchParentSize().background(scheme.surfaceContainer))
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SampleCards()
            }
        }
        BottomBar(
            items = listOf(
                BottomBarItem(icon = NexioIcons.Home, label = "概览"),
                BottomBarItem(icon = NexioIcons.GridView, label = "组件"),
                BottomBarItem(icon = NexioIcons.Album, label = "浮层"),
                BottomBarItem(icon = NexioIcons.Edit, label = "动画"),
            ),
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            backdrop = stage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        )
    }
}


/** 玻璃侧栏展位：同一叠卡片，侧栏用库里的 TabletNavigation。 */
@Composable
internal fun SidebarStage(
    height: Dp = 300.dp,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val stage = rememberLayerBackdrop()
    val scroll = rememberScrollState()
    val scheme = NexioTheme.colorScheme
    val navState = remember { TabletNavState() }
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(Modifier.matchParentSize().layerBackdrop(stage, recordKey = NexioTheme.isDark)) {
            Box(Modifier.matchParentSize().background(scheme.surfaceContainer))
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = 96.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SampleCards()
            }
        }
        TabletNavigation(
            items = listOf(
                TabletNavItem(icon = NexioIcons.Home, label = "概览", inTopBar = true),
                TabletNavItem(icon = NexioIcons.GridView, label = "组件", inTopBar = true),
                TabletNavItem(icon = NexioIcons.Album, label = "浮层", inTopBar = true),
                TabletNavItem(icon = NexioIcons.Edit, label = "动画", inTopBar = true),
            ),
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            backdrop = stage,
            state = navState,
            navigationLabel = "导航",
            topInset = 12.dp,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** 页脚：一张卡 + 三个 FlatTextButton（和设置页里的行按钮同一套）。 */
@Composable
internal fun FooterCard() {
    val colorScheme = NexioTheme.colorScheme
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        NexioText(
            "由 nexioui + softglass 的 wasmJs 目标直接绘制 · Apache-2.0",
            style = NexioTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlatTextButton("GitHub", onClick = {
                openUriQuietly(uriHandler, "https://github.com/HaoZai000/NexioUI")
            })
            FlatTextButton("README", onClick = {
                openUriQuietly(uriHandler, "https://github.com/HaoZai000/NexioUI/blob/main/README.md")
            })
            FlatTextButton("AGENT.md", onClick = {
                openUriQuietly(uriHandler, "https://github.com/HaoZai000/NexioUI/blob/main/AGENT.md")
            })
        }
    }
}

/** 删除确认对话框：照抄 AddCourseDialog 里的写法——Row + 两个 FlatTextButton。 */
@Composable
internal fun OverlayDialogDemo(show: Boolean, onDismiss: () -> Unit, backdrop: GlassBackdrop) {
    OverlayDialog(
        show = show,
        title = "删除这一项？",
        summary = "「示例条目一」将被移除，其他内容不受影响。",
        onDismissRequest = onDismiss,
        liquidGlassBackdrop = backdrop,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlatTextButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
            FlatTextButton(
                text = "删除",
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                textColor = Color(0xFFF44336),
            )
        }
    }
}

/** 无摘要的对话框：只有标题 + 内容槽。 */
@Composable
internal fun PlainDialogDemo(show: Boolean, onDismiss: () -> Unit, backdrop: GlassBackdrop) {
    OverlayDialog(
        show = show,
        title = "选择选项",
        onDismissRequest = onDismiss,
        liquidGlassBackdrop = backdrop,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlatTextButton(text = "取消", onClick = onDismiss, modifier = Modifier.weight(1f))
            FlatTextButton(text = "确定", onClick = onDismiss, modifier = Modifier.weight(1f))
        }
    }
}

/** 手机底部弹层：标题栏两端 IconButton，正文是 SmallTitle + 分组卡。 */
@Composable
internal fun SheetDemo(show: Boolean, onDismiss: () -> Unit, backdrop: GlassBackdrop) {
    BlurBottomSheet(
        show = show,
        title = "示例弹层",
        dimBackground = true,
        onDismissRequest = onDismiss,
        liquidGlassBackdrop = backdrop,
        contentRecordKey = true,
        startAction = {
            IconButton(
                onClick = onDismiss,
                backdrop = LocalSheetContentBackdrop.current ?: backdrop,
                icon = NexioIcons.Close,
                contentDescription = "关闭",
                modifier = Modifier.padding(start = 16.dp),
                iconSize = 24.dp,
            )
        },
        endAction = {
            IconButton(
                onClick = onDismiss,
                backdrop = LocalSheetContentBackdrop.current ?: backdrop,
                icon = NexioIcons.Ok,
                contentDescription = "确认",
                modifier = Modifier.padding(end = 16.dp),
                iconSize = 25.dp,
            )
        },
    ) {
        SheetBody(topInset = 66.dp)
    }
}

/** 平板弹层：同一份正文，壳子换成居中浮层、宽 560dp。 */
@Composable
internal fun TabletSheetDemo(show: Boolean, onDismiss: () -> Unit, backdrop: GlassBackdrop) {
    BlurBottomSheetTablet(
        show = show,
        title = "示例弹层",
        dimBackground = true,
        sheetMaxWidth = 560.dp,
        onDismissRequest = onDismiss,
        liquidGlassBackdrop = backdrop,
        contentRecordKey = true,
        startAction = {
            IconButton(
                onClick = onDismiss,
                backdrop = LocalSheetContentBackdrop.current ?: backdrop,
                icon = NexioIcons.Close,
                contentDescription = "关闭",
                modifier = Modifier.padding(start = 16.dp),
                iconSize = 24.dp,
            )
        },
        endAction = {
            IconButton(
                onClick = onDismiss,
                backdrop = LocalSheetContentBackdrop.current ?: backdrop,
                icon = NexioIcons.Ok,
                contentDescription = "确认",
                modifier = Modifier.padding(end = 16.dp),
                iconSize = 25.dp,
            )
        },
    ) {
        SheetBody(topInset = 64.dp)
    }
}

/** 两种弹层共用的一份正文：照 AddCourseDialogContent 的摆法，正文列 + 浮层卡 + 主按钮。 */
@Composable
private fun SheetBody(topInset: Dp) {
    val colorScheme = NexioTheme.colorScheme
    val contentScroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(contentScroll)
            // 和 App 的 sheetContentBottomInset 一致：状态栏高度 + 65dp；浏览器里状态栏为 0
            .padding(start = 16.dp, end = 16.dp, bottom = 65.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 标题栏是画在正文上的一层：正文先让出标题栏高度 + 8dp 间隙
        Spacer(Modifier.height(topInset))
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(0.dp),
            colors = nestedCardColors(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "文本字段",
                    endActions = {
                        NexioText(
                            "示例文本",
                            fontSize = 14.5.sp,
                            color = colorScheme.onSurfaceVariantActions,
                            textAlign = TextAlign.End,
                        )
                    },
                    onClick = {},
                )
                ArrowPreference(title = "说明字段", summary = "补充说明文本", onClick = {})
                ArrowPreference(title = "选择字段", summary = "选项一", onClick = {})
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(0.dp),
            colors = nestedCardColors(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                ArrowPreference(title = "开关字段", summary = "已开启", onClick = {})
                ArrowPreference(title = "颜色字段", summary = "强调色", onClick = {})
            }
        }
    }
}

/** 浏览器里没有可用 handler 时 openUri 会抛；画廊点不动就算了。 */
private fun openUriQuietly(handler: androidx.compose.ui.platform.UriHandler, uri: String) {
    try {
        handler.openUri(uri)
    } catch (_: Throwable) {
    }
}
