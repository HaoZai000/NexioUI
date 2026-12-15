package com.haooz.nexioui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.arrowpreference.ArrowPreference
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.extended.Add
import com.haooz.nexioui.icon.extended.ChevronBackward
import com.haooz.nexioui.iconbutton.IconButton
import com.haooz.nexioui.motion.LocalMorphSourceExclusions
import com.haooz.nexioui.motion.MirroredSnapshotBackdrop
import com.haooz.nexioui.motion.freezeSource
import com.haooz.nexioui.motion.TransitionLayerSnapshot
import com.haooz.nexioui.motion.morphClip
import com.haooz.nexioui.motion.morphSnapshotBackground
import com.haooz.nexioui.motion.morphSourceExclusion
import com.haooz.nexioui.motion.recordShaped
import com.haooz.nexioui.motion.rememberMorphSourceExclusions
import com.haooz.nexioui.motion.rememberMorphTransition
import com.haooz.nexioui.navstack.MainLayerTransition
import com.haooz.nexioui.navstack.NavStackDirection
import com.haooz.nexioui.navstack.NexioNavStack
import com.haooz.nexioui.navstack.rememberNavTransitionState
import com.haooz.nexioui.progressiveblurtopbar.ProgressiveBlurTopBar
import com.haooz.nexioui.scrolledge.scrollEdge
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.topappbar.CollapsibleTopAppBar
import com.haooz.nexioui.topappbar.rememberSharedScrollBehavior
import com.haooz.nexioui.topbarmaterial.rememberTopBarMaterialState
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCanvasBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.shape.ContinuousCapsule
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlinx.coroutines.launch

private const val phoneAspect = 1.94f
private val phoneWidth = 296.dp
private val phoneCorner = 34.dp
private val tileCorner = 14.dp

/** 圆钮作为形变源时的排除 id（卡片源用 tile.id）。 */
private const val FAB_SOURCE_ID = "morph-fab"

/** 一次整页快照捕获请求：源矩形、是否胶囊起手、要排除的源 id。 */
private class MorphCaptureRequest(val rect: Rect, val capsule: Boolean, val sourceId: Any)

/** 手机里那张错落卡：标题、高度、属于哪一列。 */
private data class DemoTile(val id: Int, val title: String, val height: Dp, val column: Int)

private val demoTiles = listOf(
    DemoTile(0, "卡片一", 112.dp, 0),
    DemoTile(1, "卡片二", 84.dp, 1),
    DemoTile(2, "卡片三", 84.dp, 0),
    DemoTile(3, "卡片四", 112.dp, 1),
)

/**
 * 动画页：两部手机，一部演页面栈，一部演 Morph 形变。
 *
 * 手机尺寸是固定 dp，不随容器宽度伸缩，各设备看起来一致；宽屏并排、窄屏一上一下。
 */
@Composable
internal fun AnimationPage(startInset: Dp, topInset: Dp, wide: Boolean) {
    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = startInset, end = 16.dp, top = topInset, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimationCard("页面切换", "NexioNavStack", Modifier.weight(1f)) { w, h ->
                        NavStackPhone(width = w, height = h)
                    }
                    AnimationCard("Morph 形变", "MorphTransition", Modifier.weight(1f)) { w, h ->
                        MorphPhone(width = w, height = h)
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimationCard("页面切换", "NexioNavStack", Modifier.fillMaxWidth()) { w, h ->
                        NavStackPhone(width = w, height = h)
                    }
                    AnimationCard("Morph 形变", "MorphTransition", Modifier.fillMaxWidth()) { w, h ->
                        MorphPhone(width = w, height = h)
                    }
                }
            }
        }
        item {
            AnimationCard(
                title = "材质与阴影渐显",
                hint = "TopBarMaterialState",
                modifier = Modifier.fillMaxWidth(),
            ) { w, _ -> MaterialPhone(width = w) }
        }
    }
}

@Composable
private fun AnimationCard(
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    content: @Composable (width: Dp, height: Dp) -> Unit,
) {
    Card(modifier = modifier, cornerRadius = 38.dp) {
        CardHeader(
            title = title,
            hint = hint,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp),
        )
        Box(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            // 固定尺寸：跟容器宽度无关，换设备比例不会变
            content(phoneWidth, phoneWidth * phoneAspect)
        }
    }
}

/** 手机外框：应用底色 + 一圈描边，G2 圆角裁切。 */
@Composable
private fun PhoneFrame(
    width: Dp,
    height: Dp,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val scheme = NexioTheme.colorScheme
    val shape = ContinuousRoundedRectangle(phoneCorner)
    Box(
        Modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(scheme.surface)
            .border(1.dp, scheme.onSurface.copy(alpha = 0.16f), shape),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) { content() }
    }
}

/** 手机里的普通页：小标题 + 一张默认色分组卡；二级页左上多一个返回。 */
@Composable
private fun NavPage(
    title: String,
    rows: List<String>,
    onRow: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val scheme = NexioTheme.colorScheme
    val backBackdrop = rememberCanvasBackdrop { drawRect(scheme.surface) }
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                backdrop = backBackdrop,
                icon = NexioIcons.ChevronBackward,
                contentDescription = "返回",
                iconSize = 22.dp,
                buttonHeight = 40.dp,
                // 视觉中心得往左挪 2dp，和 App 里那颗返回一致
                iconOffset = DpOffset(x = (-2).dp, y = 0.dp),
            )
        }
        NexioText(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            Column(Modifier.fillMaxWidth()) {
                rows.forEach { label ->
                    ArrowPreference(title = label, summary = "辅助说明文本", onClick = onRow)
                }
            }
        }
    }
}

/** 页面栈：一级页被推走 24%，二级页带圆角滑入并压暗下层。 */
@Composable
private fun NavStackPhone(width: Dp, height: Dp) {
    var routes by remember { mutableStateOf<List<String>>(emptyList()) }
    var direction by remember { mutableStateOf(NavStackDirection.Push) }
    var lastPopped by remember { mutableStateOf<String?>(null) }
    val mainTransition = rememberNavTransitionState(0f)
    val cornerPx = with(LocalDensity.current) { phoneCorner.toPx() }

    PhoneFrame(width = width, height = height) {
        Box(Modifier.fillMaxSize()) {
            val push: () -> Unit = {
                direction = NavStackDirection.Push
                routes = listOf("detail")
            }
            val pop: () -> Unit = {
                lastPopped = routes.lastOrNull()
                direction = NavStackDirection.Pop
                routes = emptyList()
            }
            MainLayerTransition(state = mainTransition) {
                NavPage(
                    title = "一级页面",
                    rows = listOf("示例条目一", "示例条目二", "示例条目三"),
                    onRow = push,
                )
            }
            NexioNavStack(
                routes = routes,
                current = routes.lastOrNull(),
                direction = direction,
                lastPopped = lastPopped,
                routeKey = { it },
                mainTransition = mainTransition,
                screenCornerRadii = ScreenCornerRadiiPx(cornerPx, cornerPx, cornerPx, cornerPx),
                predictiveBackEnabled = { false },
                onBack = pop,
            ) { _, _ ->
                NavPage(
                    title = "二级页面",
                    rows = listOf("示例条目四", "示例条目五"),
                    onRow = {},
                    onBack = pop,
                )
            }
        }
    }
}

/** 把任意节点的 bounds 换算到手机内容区坐标，morph 需要的正是这套原点。 */
private fun LayoutCoordinates.toRootRect(root: () -> LayoutCoordinates?): Rect {
    val rootCoords = root() ?: return Rect.Zero
    if (!rootCoords.isAttached || !isAttached) return Rect.Zero
    val r = boundsInRoot()
    val origin = rootCoords.positionInRoot()
    return Rect(r.left - origin.x, r.top - origin.y, r.right - origin.x, r.bottom - origin.y)
}

/** 4 张错落并排的卡：两列都从顶部起排，靠卡高差形成错落。 */
@Composable
private fun StaggeredTiles(
    root: () -> LayoutCoordinates?,
    onTile: (LayoutCoordinates, Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (column in 0..1) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                demoTiles.filter { it.column == column }.forEach { tile ->
                    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
                    Card(
                        onClick = { coords[0]?.let { c -> onTile(c, tile.id) } },
                        modifier = morphSourceExclusion(tile.id)
                            .onGloballyPositioned { coordinates -> coords[0] = coordinates },
                        cornerRadius = tileCorner,
                        insideMargin = PaddingValues(10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            // 和页面切换一级页的条目同档字号（main 17sp），不再压到 12sp
                            NexioText(tile.title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            NexioText(
                                "辅助说明文本",
                                fontSize = 13.sp,
                                color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Morph 形变：点卡片或右下圆钮，从命中的矩形长成整页。
 *
 * 打开流程：两帧捕获——第一帧录带源整页并裁出卡片快照；接着排除源（失效缓存图层），
 * 第二帧图层重录时源在绘制期整笔跳过、录出背景快照（1 → 0.9 缩放 + 模糊）——再放行形变；
 * 卡片起手不锁胶囊，圆钮起手才锁。
 */
@Composable
private fun MorphPhone(width: Dp, height: Dp) {
    var started by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    // 圆钮起手才锁胶囊；从卡片起手要让圆角跟卡片自己的一致
    var holdCapsule by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(Rect.Zero) }
    var cardSnapshot by remember { mutableStateOf<TransitionLayerSnapshot?>(null) }
    var pageSnapshot by remember { mutableStateOf<TransitionLayerSnapshot?>(null) }
    // 源排除集合 + 两阶段捕获：① 录带源整页裁卡片快照；② 排除源后录背景快照
    val exclusions = rememberMorphSourceExclusions()
    var captureRequest by remember { mutableStateOf<MorphCaptureRequest?>(null) }
    // 0 = 空闲；1 = 待录带源整页；2 = 待录排除源后的背景
    var captureStage by remember { mutableIntStateOf(0) }
    val captureDone = remember { booleanArrayOf(false) }
    val pageLayer = rememberGraphicsLayer()
    // 背景快照专用：排除源后的整页
    val bgLayer = rememberGraphicsLayer()
    // 卡片快照专用：整页里只裁命中卡那一块，并按卡的 G2 圆角裁掉卡外底色
    val cardLayer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val scheme = NexioTheme.colorScheme
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val rootCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val dimColor = if (NexioTheme.isDark) Color(0xFF2C2C2C) else Color.Black

    PhoneFrame(width = width, height = height) {
        val panColor = scheme.surface
        val cornerPx = with(density) { phoneCorner.toPx() }
        val morph = rememberMorphTransition(
            cardLeft = source.left,
            cardTop = source.top,
            cardWidth = source.width,
            cardHeight = source.height,
            screenWidth = constraints.maxWidth.toFloat(),
            screenHeight = constraints.maxHeight.toFloat(),
            screenCornerRadius = ScreenCornerRadiiPx(cornerPx, cornerPx, cornerPx, cornerPx),
            startCornerRadiusDp = tileCorner.value,
            onBackStart = {},
            onBack = {
                started = false
                expanded = false
                closing = false
                pageSnapshot = null
                cardSnapshot = null
            },
            // 收起途中点回：宿主撤回退出意图，背景缩放/模糊由 morph 自己接回
            onReopen = { closing = false },
            autoStart = started,
            predictiveBackEnabled = { false },
            hold = holdCapsule,
        )

        Box(Modifier.fillMaxSize().onGloballyPositioned { rootCoords[0] = it }) {
            val root: () -> LayoutCoordinates? = { rootCoords[0] }
            val fabBackdrop = rememberCanvasBackdrop { drawRect(panColor) }
            val fabCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }

            // 打开：两帧捕获。① 下一帧录带源整页、裁出卡片快照；② 排除源并失效缓存图层，
            // 再下一帧图层重录时源已被跳过，录出背景快照——两个快照都冻结后放行形变
            val openFrom: (LayoutCoordinates, Int?, Boolean) -> Unit = { coords, tileId, capsule ->
                val rect = coords.toRootRect(root)
                // captureRequest 非空 = 上一次捕获还在路上，连点不重复投递
                if (!rect.isEmpty && !started && captureRequest == null) {
                    val request = MorphCaptureRequest(rect, capsule, tileId ?: FAB_SOURCE_ID)
                    captureRequest = request
                    captureStage = 1
                    scope.launch {
                        // ① 带源整页（裁卡片快照）
                        while (!captureDone[0]) withFrameNanos { }
                        captureDone[0] = false
                        val cardSnap = TransitionLayerSnapshot(cardLayer)
                        cardSnap.freezeSource()
                        // ② 排除源：失效缓存图层后，下一帧开头图层重录时源整笔跳过
                        exclusions.excludeSources(setOf(request.sourceId))
                        captureStage = 2
                        while (!captureDone[0]) withFrameNanos { }
                        captureDone[0] = false
                        val bgSnap = TransitionLayerSnapshot(bgLayer)
                        bgSnap.freezeSource()
                        exclusions.restoreSources()
                        captureStage = 0
                        captureRequest = null
                        holdCapsule = capsule
                        source = rect
                        cardSnapshot = cardSnap
                        pageSnapshot = bgSnap
                        started = true
                        expanded = true
                    }
                }
            }
            val openFromCard: (LayoutCoordinates, Int) -> Unit = { coords, id -> openFrom(coords, id, false) }
            val openFromFab: (LayoutCoordinates) -> Unit = { coords -> openFrom(coords, null, true) }

            CompositionLocalProvider(LocalMorphSourceExclusions provides exclusions) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(scheme.surface)
                        .drawWithContent {
                            val request = captureRequest
                            when {
                                request != null && captureStage == 1 && !captureDone[0] -> {
                                    // ① 带源整页：整页录一遍，按源矩形与 G2 轮廓裁出卡片快照
                                    pageLayer.record { this@drawWithContent.drawContent() }
                                    cardLayer.recordShaped(
                                        density,
                                        layoutDirection,
                                        IntSize(request.rect.width.toInt(), request.rect.height.toInt()),
                                        if (request.capsule) ContinuousCapsule() else ContinuousRoundedRectangle(tileCorner),
                                    ) {
                                        translate(-request.rect.left, -request.rect.top) { drawLayer(pageLayer) }
                                    }
                                    captureDone[0] = true
                                    drawContent()
                                }
                                request != null && captureStage == 2 && !captureDone[0] -> {
                                    // ② 源已被排除（图层在帧首重录时跳过源），录背景快照；
                                    // 本帧实时页不画（源缺一块），改画带源整页快照避免闪一帧
                                    bgLayer.record { this@drawWithContent.drawContent() }
                                    captureDone[0] = true
                                    drawLayer(pageLayer)
                                }
                                // 快照上屏期间实时页整块不画（与 App 一致）
                                pageSnapshot == null -> drawContent()
                            }
                        },
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NexioText("一级页面", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        StaggeredTiles(root = root, onTile = openFromCard)
                    }
                    IconButton(
                        onClick = { fabCoords[0]?.let(openFromFab) },
                        backdrop = fabBackdrop,
                        icon = NexioIcons.Add,
                        contentDescription = "打开二级页",
                        modifier = morphSourceExclusion(FAB_SOURCE_ID)
                            .onGloballyPositioned { coordinates -> fabCoords[0] = coordinates },
                        iconSize = 26.dp,
                        buttonHeight = 56.dp,
                        pressFrozen = { started },
                    )
                }
            }

            if (expanded) {
                val closeBackdrop = rememberCanvasBackdrop { drawRect(panColor) }
                // 背景快照：先于形变铺在下层，跟着压暗一起被盖住
                pageSnapshot?.let { bg ->
                    MirroredSnapshotBackdrop(
                        snapshot = bg,
                        shrink = { morph.backgroundScale.value },
                        backgroundColor = panColor,
                        blurRadiusPx = { morph.backgroundBlur.value * 12f * density.density },
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val alpha = morph.state.value.bgAlpha
                            if (alpha > 0.001f) drawRect(dimColor.copy(alpha = alpha))
                        },
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val s = morph.state.value
                                clip = false
                                transformOrigin = TransformOrigin(s.anchorX, 0.5f)
                                scaleX = s.scale
                                scaleY = s.scale
                                translationX = s.translationX
                                translationY = s.translationY
                            }
                            .morphClip(morph)
                            .morphSnapshotBackground(
                                morph = morph,
                                snapshot = cardSnapshot,
                                background = panColor,
                                // 与抓取同一份轮廓：圆钮起手是胶囊，卡片起手是卡圆角
                                sourceShape = if (holdCapsule) {
                                    ContinuousCapsule()
                                } else {
                                    ContinuousRoundedRectangle(tileCorner)
                                },
                                sourceBackground = panColor,
                            ),
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = morph.state.value.contentAlpha },
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                IconButton(
                                    onClick = {
                                        closing = true
                                        morph.close()
                                    },
                                    backdrop = closeBackdrop,
                                    icon = NexioIcons.ChevronBackward,
                                    contentDescription = "返回",
                                    iconSize = 22.dp,
                                    buttonHeight = 40.dp,
                                    iconOffset = DpOffset(x = (-2).dp, y = 0.dp),
                                )
                                NexioText("二级页面", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                                    listOf("示例条目一", "示例条目二", "示例条目三").forEach { label ->
                                        ArrowPreference(title = label, summary = "辅助说明文本", onClick = {})
                                    }
                                }
                                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
                                    NexioText(
                                        "辅助说明文本",
                                        fontSize = 13.sp,
                                        color = NexioTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 滚动材质渐显：半屏手机，内容滚进顶栏下方后，顶栏的玻璃材质与投影一起渐显。
 *
 * 接线和 App 的 `DocumentPageScaffold` 一致：滚动容器 `scrollEdge` 上报位移 →
 * `rememberTopBarMaterialState` 出判据 → `CollapsibleTopAppBar(materialState = ...)`
 * 把 `backdropAlpha` / `shadowAlpha` 交给按钮，玻璃和阴影共用同一份 alpha。
 */
@Composable
private fun MaterialPhone(width: Dp) {
    val scheme = NexioTheme.colorScheme
    val halfHeight = 300.dp
    val stage = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val behavior = rememberSharedScrollBehavior()
    val material = rememberTopBarMaterialState(behavior)

    PhoneFrame(width = width, height = halfHeight) {
        Box(Modifier.fillMaxSize()) {
            // 采样层只包内容：顶栏与其按钮在层外，避免玻璃采到自己
            Box(Modifier.fillMaxSize().layerBackdrop(stage, recordKey = NexioTheme.isDark)) {
                Box(Modifier.fillMaxSize().background(scheme.surface))
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().scrollEdge(listState, behavior),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 56.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(8) { index ->
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = tileCorner,
                                insideMargin = PaddingValues(12.dp),
                            ) {
                                NexioText("示例条目${index + 1}", fontSize = 16.sp)
                                NexioText(
                                    "辅助说明文本",
                                    fontSize = 13.sp,
                                    color = scheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }

            ProgressiveBlurTopBar(
                backdrop = stage,
                height = 56.dp,
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            ) {
                CollapsibleTopAppBar(
                    title = "一级页面",
                    largeTitle = "一级页面",
                    showLargeTitle = false,
                    scrollBehavior = behavior,
                    materialState = material,
                    contentPadding = {},
                    startAction = { backdropAlpha, shadowAlpha ->
                        IconButton(
                            onClick = {},
                            backdrop = stage,
                            icon = NexioIcons.ChevronBackward,
                            contentDescription = "返回",
                            iconSize = 19.dp,
                            buttonHeight = 38.dp,
                            iconOffset = DpOffset(x = (-2).dp, y = 0.dp),
                            backdropAlpha = backdropAlpha,
                            shadowAlpha = shadowAlpha,
                        )
                    },
                )
            }
        }
    }
}
