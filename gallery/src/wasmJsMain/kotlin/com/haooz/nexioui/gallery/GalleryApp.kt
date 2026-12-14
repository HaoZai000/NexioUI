// @JsFun 在 Kotlin 2.5 起标 ExperimentalWasmJsInterop。
@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.haooz.nexioui.gallery

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.bottombar.BottomBar
import com.haooz.nexioui.bottombar.BottomBarItem
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.extended.Album
import com.haooz.nexioui.icon.extended.Edit
import com.haooz.nexioui.icon.extended.GridView
import com.haooz.nexioui.icon.extended.Home
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.material.NexioMaterialLevel
import com.haooz.nexioui.scaffold.Scaffold
import com.haooz.nexioui.tabletnav.TabletNavDefaults
import com.haooz.nexioui.tabletnav.TabletNavItem
import com.haooz.nexioui.tabletnav.TabletNavState
import com.haooz.nexioui.tabletnav.TabletNavigation
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt

/** 画廊里能被浮层 / 底部弹层引用的交互状态。 */
internal class GalleryUiState {
    var showDialog by mutableStateOf(false)
    var showSheet by mutableStateOf(false)
    var showTabletSheet by mutableStateOf(false)
    var showPlainDialog by mutableStateOf(false)
}

/** 页面级采样层：下拉面板、弹层这类浮层都采它。 */
internal val LocalGalleryBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** 切页统一曲线：页面位移、侧栏胶囊、底栏选中都用它。 */
internal val pageSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    // 默认阈值 0.01 页≈8px，会表现成「差一点突然跳到位」；收到亚像素级。
    visibilityThreshold = 0.0005f,
)

/** 底栏的四个页签。 */
private val galleryBarItems = listOf(
    BottomBarItem(icon = NexioIcons.Home, label = "概览"),
    BottomBarItem(icon = NexioIcons.GridView, label = "组件"),
    BottomBarItem(icon = NexioIcons.Album, label = "浮层"),
    BottomBarItem(icon = NexioIcons.Edit, label = "动画"),
)

/** 侧栏与底栏同一套四项。 */
private val galleryNavItems = listOf(
    TabletNavItem(icon = NexioIcons.Home, label = "概览", inTopBar = true),
    TabletNavItem(icon = NexioIcons.GridView, label = "组件", inTopBar = true),
    TabletNavItem(icon = NexioIcons.Album, label = "浮层", inTopBar = true),
    TabletNavItem(icon = NexioIcons.Edit, label = "动画", inTopBar = true),
)

@Composable
fun GalleryApp() {
    // 默认跟随浏览器（prefers-color-scheme）
    var dark by remember { mutableStateOf(browserPrefersDark()) }
    var levelIndex by remember { mutableStateOf(0) }
    val levels = remember {
        listOf(
            NexioMaterialLevel.Soft,
            NexioMaterialLevel.Liquid,
            NexioMaterialLevel.Frosted,
            NexioMaterialLevel.None,
        )
    }
    val levelLabels = remember { listOf("柔光", "液态", "磨砂", "无") }
    val ui = remember { GalleryUiState() }
    val navState = remember { TabletNavState() }
    // 当前页 + 页面平移量（px 由页面宽度换算）。
    var page by remember { mutableStateOf(0) }
    val shift = remember { Animatable(0f) }

    NexioTheme(isDark = dark) {
        SideEffect { NexioMaterial.level = levels[levelIndex] }

        // 整页只有这一层底色：主题的 surface；不再叠墙纸、纸张或任何装饰层。
        val surface = NexioTheme.colorScheme.surface
        // 页面内容录进这一层，玻璃控件（底栏、弹层、展位里的按钮）都挂在录制层外面采它。
        val pageBackdrop = rememberLayerBackdrop()
        val groups = galleryGroups(levelLabels, levelIndex, { levelIndex = it })
        val overviewGroup = remember(groups) {
            groups.firstOrNull { g -> g.title?.startsWith("01") == true }
        }
        val componentGroups = remember(groups) {
            groups.filterNot { g ->
                g.title?.let {
                    it.startsWith("01") || it.startsWith("22") || it.startsWith("23")
                } == true
            }
        }
        val overlayGroups = remember(groups) {
            groups.filter { g -> g.title?.let { it.startsWith("22") || it.startsWith("23") } == true }
        }

        CompositionLocalProvider(LocalGalleryUi provides ui, LocalGalleryBackdrop provides pageBackdrop) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = surface,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
            ) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    val wide = maxWidth >= 840.dp
                    // 侧栏几何跟着形态走：展开 = 宽面板，折叠 = 图标轨，收成顶栏胶囊 = 不占左侧。
                    val expandedInset = maxOf(
                        maxWidth * 0.22f,
                        TabletNavDefaults.ExpandedMinWidth + TabletNavDefaults.SideInset,
                    )
                    val collapsedInset = TabletNavDefaults.RailWidth + TabletNavDefaults.SideInset
                    val pageStartInset = when {
                        !wide -> 16.dp
                        navState.topBarMode -> 16.dp
                        navState.expanded -> expandedInset + 16.dp
                        else -> collapsedInset + 16.dp
                    }
                    // 顶栏胶囊在 36dp 处、高 48dp；收成顶栏时页面顶部要让出它。
                    val pageTopInset = when {
                        !wide -> 24.dp
                        navState.topBarMode -> 16.dp + TabletNavDefaults.TopBarHeight + 16.dp
                        else -> 24.dp
                    }
                    Box(Modifier.fillMaxSize()) {
                        // 录制层里同时画页面底色和内容：玻璃采样到的才是真实像素，
                        // 而不是一层透明（透明采出来就是空采样）。
                        // 录制层里同时画页面底色和内容：玻璃采样到的才是真实像素，
                        // 而不是一层透明（透明采出来就是空采样）。
                        Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop, alwaysRecord = true)) {
                            Box(Modifier.fillMaxSize().background(surface))
                            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
                                    val pageWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                                    // 四页横向平铺，切页只做位移，不做淡入淡出。
                                    LaunchedEffect(page) {
                                        shift.animateTo(
                                            targetValue = page.toFloat(),
                                            animationSpec = pageSpring,
                                        )
                                    }
                                    Box(Modifier.fillMaxSize()) {
                                        for (index in 0 until 4) {
                                            key(index) {
                                                Box(
                                                    Modifier
                                                        .fillMaxSize()
                                                        .offset { IntOffset(((index - shift.value) * pageWidthPx).roundToInt(), 0) },
                                                ) {
                                                    when (index) {
                                                        0 -> OverviewPage(
                                                            wide = wide,
                                                            startInset = pageStartInset,
                                                            topInset = pageTopInset,
                                                            materialGroup = overviewGroup,
                                                            dark = dark,
                                                            onDarkChange = { dark = it },
                                                        )
                                                        1 -> ComponentsPage(wide = wide, startInset = pageStartInset, topInset = pageTopInset, groups = componentGroups)
                                                        2 -> OverlayPage(wide = wide, startInset = pageStartInset, topInset = pageTopInset, groups = overlayGroups)
                                                        else -> AnimationPage(startInset = pageStartInset, topInset = pageTopInset, wide = wide)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                        }

                        // 宽屏用库里的 TabletNavigation（玻璃侧栏，采同一份页面内容）。
                        if (wide) {
                            TabletNavigation(
                                items = galleryNavItems,
                                selectedIndex = page,
                                onSelect = { page = it },
                                backdrop = pageBackdrop,
                                state = navState,
                                navigationLabel = "导航",
                                topInset = 16.dp,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            BottomBar(
                                items = galleryBarItems,
                                selectedIndex = page,
                                onSelect = { page = it },
                                backdrop = pageBackdrop,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                            )
                        }

                        OverlayDialogDemo(
                            show = ui.showDialog,
                            onDismiss = { ui.showDialog = false },
                            backdrop = pageBackdrop,
                        )
                        PlainDialogDemo(
                            show = ui.showPlainDialog,
                            onDismiss = { ui.showPlainDialog = false },
                            backdrop = pageBackdrop,
                        )
                        SheetDemo(
                            show = ui.showSheet,
                            onDismiss = { ui.showSheet = false },
                            backdrop = pageBackdrop,
                        )
                        TabletSheetDemo(
                            show = ui.showTabletSheet,
                            onDismiss = { ui.showTabletSheet = false },
                            backdrop = pageBackdrop,
                        )
                    }
                }
            }
        }
    }
}

@JsFun("() => window.matchMedia('(prefers-color-scheme: dark)').matches")
private external fun browserPrefersDark(): Boolean

@JsFun(
    """
    (cb) => {
        const mq = window.matchMedia('(prefers-color-scheme: dark)');
        const handler = (e) => cb(e.matches);
        mq.addEventListener('change', handler);
        return () => mq.removeEventListener('change', handler);
    }
    """
)
private external fun observePrefersDark(cb: (Boolean) -> Unit): () -> Unit
