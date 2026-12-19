// 派生自 compose-miuix-ui（Apache-2.0），已按 NexioUI 的 API 与包结构重写。

package com.haooz.nexioui.searchbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.basic.Search
import com.haooz.nexioui.icon.basic.SearchCleanup
import com.haooz.nexioui.interaction.InteractiveHighlight
import com.haooz.nexioui.interaction.ProvideGlassPressLight
import com.haooz.nexioui.internal.computeDragTransform
import com.haooz.nexioui.internal.drawBlurredPathShadow
import com.haooz.nexioui.internal.hasFocusReassignBug
import com.haooz.nexioui.material.LocalMaterialNoneEnabled
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.nativetextfield.NativeTextField
import com.haooz.nexioui.navigationback.NavigationBackHandlerFor
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.backdrop.effects.runtimeShaderEffect
import com.haooz.softglass.backdrop.shadow.glassShadow
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.ThemeFill
import com.haooz.softglass.glass.applySoftGlass
import com.haooz.softglass.melt.GlassBudState
import com.haooz.softglass.melt.glassBudRide
import com.haooz.softglass.melt.glassTransform
import com.haooz.softglass.melt.rememberGlassMeltBinding
import com.haooz.softglass.melt.rememberGlassBudState
import com.haooz.softglass.shape.ContinuousCapsule
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private const val SOFT_GLASS_SEARCH_KEY = "NexioSoftGlassSearch"
private const val GLASS_VISIBLE_ALPHA_THRESHOLD = 0.001f
private val SEARCH_SHADOW_PADDING = 96.dp

/**
 * 水滴链状态由 [SearchBar] 创建，输入框玻璃面板（水滴主体）在 [InputField] 内读取并接到
 * `drawBackdrop(bud = ...)`；水滴上的图标用 [glassBudRide] 跟着水滴走。
 */
private val LocalSearchBudState = compositionLocalOf<GlassBudState?> { null }

/**
 * 搜索框：输入框 + 展开时从输入框玻璃末端冒出的水滴操作按钮 + 下方可展开的结果区。
 *
 * 右侧操作按钮有两种互斥表现：材质实际可见时是搜索面板水滴链（[GlassBudState]）的第 0 颗
 * 水滴，由 [InputField] 的 `drawBackdrop(bud = ...)` 画出并从面板右端生长 / 回吸；材质未出现、
 * 无材质或滚动进度为零时退化为独立实色胶囊，不再挂水滴、融球或按压高光。
 *
 * @param inputField 输入框（通常传 [InputField]）。
 * @param expanded 是否展开。
 * @param actionIcon 展开时右侧显示的图标。
 * @param onActionClick 图标点击回调。
 * @param backdrop 保留以兼容调用方；动作按钮不再自画玻璃，采样源由 [InputField] 的 backdrop 决定。
 * @param backdropAlpha 当前材质可见进度；为零时右侧按钮走实色兜底。
 * @param content 展开时显示的内容。
 */
@Composable
fun SearchBar(
    inputField: @Composable () -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    insideMargin: DpSize = SearchBarDefaults.InsideMargin,
    expanded: Boolean = false,
    actionIcon: ImageVector? = null,
    actionIconSize: Dp = 23.dp,
    onActionClick: (() -> Unit)? = null,
    backdrop: GlassBackdrop? = null,
    backdropAlpha: Float = 0f,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)
    val density = LocalDensity.current
    val isDarkTheme = NexioTheme.isDark
    val currentIsDarkTheme by rememberUpdatedState(isDarkTheme)
    val materialNone = LocalMaterialNoneEnabled.current
    val glassEffectsOn = NexioMaterial.glassEffectsEnabled()
    val glassAlpha = backdropAlpha.coerceIn(0f, 1f)
    // 材质档开启不等于这一帧真的有玻璃：滚动不足时 alpha 仍为 0。
    // 玻璃、融球、水滴、阴影和高光都必须共用这一份“当前实际可见”判据。
    val glassActive = glassEffectsOn &&
        !materialNone &&
        backdrop != null &&
        glassAlpha > GLASS_VISIBLE_ALPHA_THRESHOLD
    val currentGlassActive by rememberUpdatedState(glassActive)
    val containerColor = if (!isDarkTheme) {
        Color(0xFFFAFAFA).copy(if (materialNone) 1f else 0.76f)
    } else {
        Color(0xFF242424).copy(if (materialNone) 1f else 0.84f)
    }
    // 实色兜底只在玻璃不渲染时出现；玻璃可见时水滴负责整个按钮表面，不能再叠一层实色。
    val actionSolidColor = if (materialNone) {
        containerColor
    } else {
        NexioTheme.colorScheme.surfaceContainerHigh
    }
    // 水滴与主体面板的间隙 = 输入框右侧内边距：停靠后水滴左缘正好与面板右缘隔这一个间距。
    val gapPx = with(density) { insideMargin.width.toPx() }

    // 主体面板（输入框胶囊）的实测尺寸：水滴链按它定位水滴停靠位和直径。
    val bodySize = remember { mutableStateOf(IntSize.Zero) }
    val bodyWpx = bodySize.value.width.toFloat()
    val bodyHpx = bodySize.value.height.toFloat()
    val fallbackH = with(density) { SearchBarDefaults.InputFieldMinHeight.toPx() }
    val dropDiameterPx = if (bodyHpx > 0f) bodyHpx else fallbackH
    val slotDp = with(density) { dropDiameterPx.toDp() }
    val slotTargetPx = dropDiameterPx + with(density) { 12.dp.toPx() }
    // 宽度动画直接复用 GlassBud 水滴的弹簧参数：
    // 冒出 ω=10.8 / ζ=0.75（轻微回弹），回吸 ω=18 / ζ=0.92（轻微收尾回弹）。
    val expandWidthSpec = remember {
        spring(
            dampingRatio = 0.75f,
            stiffness = 10.8f * 10.8f,
            visibilityThreshold = 0.5f,
        )
    }
    val collapseWidthSpec = remember {
        spring(
            dampingRatio = 0.92f,
            stiffness = 18f * 18f,
            visibilityThreshold = 0.5f,
        )
    }
    val actionEnabled = actionIcon != null && onActionClick != null
    // 右侧水滴槽位宽度：与水滴冒出/收回同时连续变化，输入框跟着平滑缩短 / 伸长。
    val slotWidth = remember { Animatable(0f) }
    var budExpanded by remember { mutableStateOf(false) }

    // 收起开始时把水滴的屏幕位置冻结在那一刻：输入框向右恢复全宽时原地缩小，
    // 不由面板右缘带着漂移；缩到最小安全尺寸后由扩张的面板盖住。
    // 面板宽度直接按槽位动画同步推算，不用测量回写（会慢一帧，表现为缩小时向右抖）。
    var collapseAnchorWidth by remember { mutableStateOf(0f) }
    var collapseAnchorSlotWidth by remember { mutableStateOf(0f) }
    val collapsing = !expanded && collapseAnchorWidth > 0f
    val collapsePanelWidthPx = collapseAnchorWidth + (collapseAnchorSlotWidth - slotWidth.value)
    val restOffsetX = if (collapsing) slotWidth.value - collapseAnchorSlotWidth else 0f
    val budState = rememberGlassBudState(
        // 实色兜底也复用同一套水滴弹簧 / 轨道；glassActive 只门控真正挂到 shader 的融球。
        expanded = budExpanded && actionEnabled,
        count = 1,
        panelWidthPx = if (collapsing) collapsePanelWidthPx else bodyWpx,
        panelHeightPx = dropDiameterPx,
        gapPx = gapPx,
        collapseInPlace = true,
        restOffsetX = restOffsetX,
    )
    val buttonScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    val buttonHighlight = remember(buttonScope) {
        InteractiveHighlight(
            animationScope = buttonScope,
            isDark = { currentIsDarkTheme },
            // 收起一开始就立即熄灭高光：水滴缩回时不能再叠着一层按压光效。
            // 实色兜底没有玻璃高光，材质不可见时也不残留 Overlay 光斑。
            pressFrozen = { !budExpanded || !currentGlassActive },
        )
    }
    val buttonInteractionSource = remember { MutableInteractionSource() }

    // 右侧按钮的按压放大 / 拖拽位移同步给水滴 shader，让水珠玻璃和图标一起形变。
    LaunchedEffect(budState, buttonHighlight, dropDiameterPx, density) {
        snapshotFlow {
            computeDragTransform(
                width = dropDiameterPx,
                height = dropDiameterPx,
                fraction = 0f,
                pressProgress = buttonHighlight.pressProgress,
                offset = buttonHighlight.offset,
            )
        }.collect { drag ->
            budState.updateInteraction(
                scaleX = drag.scaleX,
                scaleY = drag.scaleY,
                translationX = drag.translationX,
                translationY = drag.translationY,
            )
        }
    }

    // 按钮在水滴缩回时会被禁用并撤掉手势：这里强制松开按压高光，
    // 否则松开动画不会播放，收起瞬间按钮会突然发亮。
    LaunchedEffect(budExpanded, glassActive, buttonHighlight) {
        if (!budExpanded || !glassActive) buttonHighlight.release()
    }
    LaunchedEffect(actionEnabled, expanded) {
        if (!actionEnabled) {
            budExpanded = false
            collapseAnchorWidth = 0f
            collapseAnchorSlotWidth = 0f
            slotWidth.snapTo(0f)
            return@LaunchedEffect
        }
        if (expanded) {
            // 输入框变短与水滴冒出同时开始；面板几何逐帧同步，水滴状态不会重置。
            collapseAnchorWidth = 0f
            collapseAnchorSlotWidth = 0f
            budExpanded = true
            slotWidth.animateTo(slotTargetPx, expandWidthSpec)
        } else {
            if (budExpanded && collapseAnchorWidth <= 0f) {
                collapseAnchorWidth = bodyWpx
                collapseAnchorSlotWidth = slotWidth.value
            }
            budExpanded = false
            slotWidth.animateTo(0f, collapseWidthSpec)
        }
    }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = insideMargin.height, horizontal = insideMargin.width),
            ) {
                Box(
                    modifier = Modifier.onGloballyPositioned { bodySize.value = it.size },
                ) {
                    CompositionLocalProvider(LocalSearchBudState provides budState) {
                        inputField()
                    }
                }
            }
            if (actionEnabled) {
                Box(
                    modifier = Modifier.width(with(density) { slotWidth.value.coerceAtLeast(0f).toDp() }),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val slotVisible = expanded || slotWidth.value > 0.5f || budExpanded
                    if (slotVisible) {
                        Box(
                            modifier = Modifier
                                // requiredSize：槽宽动画期间图标仍按完整水滴直径布局，圆心始终对齐面板右端 + gap + 半径
                                .requiredSize(slotDp)
                                .glassBudRide(budState, 0)
                                .then(
                                    if (glassActive) {
                                        Modifier
                                    } else {
                                        Modifier.background(color = actionSolidColor, shape = ContinuousCapsule())
                                    },
                                )
                                .clip(ContinuousCapsule())
                                .then(if (glassActive) buttonHighlight.modifier else Modifier)
                                .then(
                                    if (glassActive && budExpanded) {
                                        buttonHighlight.gestureModifier
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable(
                                    interactionSource = buttonInteractionSource,
                                    indication = null,
                                    role = Role.Button,
                                    enabled = expanded,
                                ) {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onActionClick()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            SearchActionIcon(
                                budState = budState,
                                icon = actionIcon,
                                iconSize = actionIconSize,
                                tint = if (isDarkTheme) {
                                    Color.White.copy(alpha = 0.55f)
                                } else {
                                    Color.Black.copy(alpha = 0.55f)
                                },
                            )
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            modifier = Modifier
                .fillMaxWidth()
                .background(color = NexioTheme.colorScheme.surface)
                .clip(ContinuousRoundedRectangle(20.dp)),
        ) {
            content()
        }
    }
    NavigationBackHandlerFor(
        enabled = expanded,
        onBackCompleted = { currentOnExpandedChange(false) },
        onBackCancelled = {},
    )
}

/**
 * 搜索输入框。
 *
 * @param label 未聚焦且无内容时的提示文本。
 * @param isLightTheme 当前是否浅色主题；`null` 时读 [NexioTheme.isDark]。
 */
@Composable
fun InputField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    enabled: Boolean = true,
    textStyle: TextStyle? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    backdrop: GlassBackdrop? = null,
    backdropAlpha: Float = 1f,
    shadowAlpha: Float = 0f,
    /**
     * 浅色主题判定。传 lambda 而不是 Boolean：装饰层每帧现读，
     * 组合期快照会在主题切换瞬间留一帧旧色。
     */
    isLightTheme: (() -> Boolean)? = null,
) {
    val systemIsLightTheme = !NexioTheme.isDark
    val resolveIsLightTheme: () -> Boolean = isLightTheme ?: { systemIsLightTheme }
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    val currentOnSearch by rememberUpdatedState(onSearch)
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)
    val capsuleShape = ContinuousCapsule()
    val glassBlur = NexioMaterial.glassBlurDp()
    val materialNone = LocalMaterialNoneEnabled.current
    val glassEffectsOn = NexioMaterial.glassEffectsEnabled()
    val glassAlpha = backdropAlpha.coerceIn(0f, 1f)
    val glassActive = glassEffectsOn &&
        !materialNone &&
        backdrop != null &&
        glassAlpha > GLASS_VISIBLE_ALPHA_THRESHOLD
    val currentGlassActive by rememberUpdatedState(glassActive)
    val meltBinding = rememberGlassMeltBinding(enabled = glassActive)
    // 水滴链主体是输入框这块玻璃；状态由 SearchBar 经 LocalSearchBudState 注入
    val budState = LocalSearchBudState.current
    val actualLeadingIcon = leadingIcon ?: {
        Box(
            modifier = Modifier.padding(
                start = SearchBarDefaults.LeadingIconStartPadding,
                end = SearchBarDefaults.LeadingIconEndPadding,
            ),
        ) {
            Icon(
                modifier = Modifier.size(24.dp),
                imageVector = NexioIcons.Basic.Search,
                tint = NexioTheme.colorScheme.onSurfaceContainerHigh,
                contentDescription = "搜索",
            )
        }
    }
    val actualTrailingIcon = trailingIcon ?: {
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier.padding(
                    start = SearchBarDefaults.TrailingIconStartPadding,
                    end = SearchBarDefaults.TrailingIconEndPadding,
                ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    modifier = Modifier
                        .clip(capsuleShape)
                        .clickable { currentOnQueryChange("") },
                    imageVector = NexioIcons.Basic.SearchCleanup,
                    tint = NexioTheme.colorScheme.onSurfaceContainerHighest,
                    contentDescription = "清除",
                )
            }
        }
    }
    val textAlpha = remember { Animatable(1f) }
    val inputTextStyle = NexioTheme.textStyles.main
        .copy(fontWeight = FontWeight.Medium)
        .merge(textStyle)
    val labelText by remember(query, expanded, label) {
        derivedStateOf { if (!(query.isNotEmpty() || expanded)) label else "" }
    }

    // API 26–27：收起时禁用输入框，避开焦点错误重分配
    val workaroundEnabled = !hasFocusReassignBug || expanded
    val expandOnTapModifier = if (workaroundEnabled || !enabled) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) { detectTapGestures { currentOnExpandedChange(true) } }
    }
    val isLightTheme = resolveIsLightTheme()
    val containerColor = if (isLightTheme) {
        Color(0xFFFAFAFA).copy(if (materialNone) 1f else 0.76f)
    } else {
        Color(0xFF242424).copy(if (materialNone) 1f else 0.84f)
    }
    val containerGlassStyle = remember(glassBlur, glassActive, isLightTheme) {
        NexioMaterial.chromeGlassStyle(
            isDark = !isLightTheme,
            fill = ThemeFill,
        )
    }
    // drawBackdrop 按引用比较 effects：每帧新建会重新录制采样层
    val containerEffects: GlassEffectScope.() -> Unit =
        remember(glassBlur, glassActive, containerGlassStyle) {
            {
                if (glassActive) {
                    blur(glassBlur.dp.toPx())
                    runtimeShaderEffect(
                        key = SOFT_GLASS_SEARCH_KEY,
                        shaderString = SOFT_GLASS_LIVE_SHADER,
                        uniformShaderName = "content",
                    ) {
                        applySoftGlass(
                            style = containerGlassStyle,
                            width = size.width,
                            height = size.height,
                        )
                    }
                }
            }
        }
    val inputScope = rememberCoroutineScope()
    val inputHighlight = remember(inputScope) {
        InteractiveHighlight(
            animationScope = inputScope,
            isDark = { !resolveIsLightTheme() },
            pressFrozen = { !currentGlassActive },
            useGlassLight = { currentGlassActive },
        )
    }
    val inputSize = remember { mutableStateOf(IntSize.Zero) }

    // 主体按压 / 拖拽形变会带着整块玻璃一起缩放平移，水滴必须反向抵消，
    // 否则搜索框一动，右侧按钮的水珠就会跟着漂。
    if (budState != null && glassActive) {
        LaunchedEffect(budState, glassActive, inputHighlight) {
            snapshotFlow {
                val size = inputSize.value
                computeDragTransform(
                    width = size.width.toFloat(),
                    height = size.height.toFloat(),
                    fraction = 1f,
                    pressProgress = inputHighlight.pressProgress,
                    offset = inputHighlight.offset,
                    shapeAspectRatio = 1f,
                )
            }.collect { drag ->
                budState.updatePanelTransform(
                    scaleX = drag.scaleX,
                    scaleY = drag.scaleY,
                    tx = drag.translationX,
                    ty = drag.translationY,
                )
            }
        }
    }
    ProvideGlassPressLight(inputHighlight) {
        Box(
            modifier = modifier
                .onSizeChanged { inputSize.value = it }
                .glassTransform(meltBinding) {
                    clip = false
                    val drag = computeDragTransform(
                        width = size.width,
                        height = size.height,
                        fraction = 1f,
                        pressProgress = inputHighlight.pressProgress,
                        offset = inputHighlight.offset,
                        shapeAspectRatio = 1f,
                    )
                    scaleX = drag.scaleX
                    scaleY = drag.scaleY
                    translationX = drag.translationX
                    translationY = drag.translationY
                }
                .then(expandOnTapModifier)
                .then(inputHighlight.gestureModifier)
                .then(
                    if (glassActive && shadowAlpha > 0.01f) {
                        Modifier.glassShadow(
                            binding = meltBinding,
                            glassShape = { capsuleShape },
                            radius = 24.dp * shadowAlpha.coerceIn(0f, 1f),
                            color = Color.Black.copy(alpha = 0.1f),
                            offset = androidx.compose.ui.unit.DpOffset.Zero,
                            bud = budState,
                            padding = SEARCH_SHADOW_PADDING,
                            additionalShadow = {
                                // 水滴按钮的投影：与水滴同一圆心 / 缩放 / 位移，绘制在玻璃层之下。
                                val bud = budState
                                if (bud != null) {
                                    val ride = bud.ride(0)
                                    val appear = ride.out.coerceIn(0f, 1f)
                                    val dropRadius = bud.panelHeightPx * 0.5f * ride.scale
                                    if (appear > 0.005f && dropRadius > 0.5f) {
                                        val cx = size.width + bud.gapPx + bud.radius + ride.dx
                                        val cy = size.height * 0.5f + ride.dy
                                        val dropPath = Path().apply {
                                            addOval(Rect(cx - dropRadius, cy - dropRadius, cx + dropRadius, cy + dropRadius))
                                        }
                                        drawBlurredPathShadow(
                                            path = dropPath,
                                            color = Color.Black.copy(alpha = 0.1f * appear),
                                            blurRadius = (24f * density * shadowAlpha * appear).coerceAtLeast(0.1f),
                                        )
                                    }
                                }
                            },
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (glassActive && backdrop != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shadow = null,
                            shape = { capsuleShape },
                            effects = containerEffects,
                            // 主体与水滴一起跟随同一份材质透明度，滚动不足时不再绕过淡出。
                            layerBlock = { alpha = glassAlpha },
                            onDrawSurface = {},
                            melt = glassActive,
                            bud = budState,
                            meltBinding = meltBinding,
                        ),
                )
            }
            Row(
                modifier = Modifier
                    .background(
                        color = when {
                            materialNone -> containerColor
                            glassEffectsOn -> NexioTheme.colorScheme.surfaceContainerHigh
                                .copy(alpha = 1f - backdropAlpha.coerceIn(0f, 1f))
                            backdrop != null -> lerp(
                                NexioTheme.colorScheme.surfaceContainerHigh,
                                containerColor,
                                glassAlpha,
                            )
                            else -> NexioTheme.colorScheme.surfaceContainerHigh
                        },
                        shape = capsuleShape,
                    )
                    .clip(capsuleShape)
                    .then(inputHighlight.modifier)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actualLeadingIcon()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = SearchBarDefaults.InputFieldMinHeight),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val mergedLabelStyle = remember(textStyle) {
                        TextStyle(
                            fontSize = SearchBarDefaults.InputFieldFontSize,
                            fontWeight = FontWeight.Medium,
                        ).merge(textStyle)
                    }
                    NexioText(
                        text = labelText,
                        style = mergedLabelStyle,
                        color = NexioTheme.colorScheme.onSurfaceContainerHigh,
                    )
                    Box(modifier = Modifier.graphicsLayer { alpha = textAlpha.value }) {

                        // 胶囊外壳自己画玻璃，输入区只负责文字

                        NativeTextField(
                            value = query,
                            onValueChange = currentOnQueryChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    onClick {
                                        currentOnExpandedChange(true)
                                        true
                                    }
                                },
                            hint = "",
                            textStyle = inputTextStyle,
                            singleLine = true,
                            enabled = enabled && workaroundEnabled,
                            requestFocus = expanded,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onDone = { currentOnSearch(query) },
                            onFocusChanged = { if (it) currentOnExpandedChange(true) },
                        )
                    }
                }
                actualTrailingIcon()
            }
        }
    }
    LaunchedEffect(expanded) {
        if (!expanded && query.isNotEmpty()) {
            delay(100.milliseconds)
            textAlpha.animateTo(0f)
            currentOnQueryChange("")
            textAlpha.snapTo(1f)
        }
    }
}

/** 搜索框右侧水滴上的图标：始终显示，出场 / 收回用模糊揭示和模糊消失。 */
@Composable
private fun SearchActionIcon(
    budState: GlassBudState,
    icon: ImageVector,
    iconSize: Dp,
    tint: Color,
) {
    val out = budState.ride(0).out.coerceIn(0f, 1f)
    val blurDp = ActionIconMaxBlur * (1f - out)
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier
            .size(iconSize)
            .then(
                if (blurDp > 0.05.dp) {
                    Modifier.blur(blurDp, BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                },
            ),
        tint = tint,
    )
}

private val ActionIconMaxBlur = 8.dp

/** 搜索框默认尺寸。 */
object SearchBarDefaults {
    val InsideMargin = DpSize(10.dp, 0.dp)
    val InputFieldMinHeight = 45.dp
    val InputFieldFontSize = 16.sp
    val LeadingIconStartPadding = 12.dp
    val LeadingIconEndPadding = 8.dp
    val TrailingIconStartPadding = 8.dp
    val TrailingIconEndPadding = 16.dp
}
