package com.haooz.nexioui.dropdown

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.divider.HorizontalDivider
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.basic.ArrowRight
import com.haooz.nexioui.icon.basic.Check
import com.haooz.nexioui.interaction.InteractiveHighlight
import com.haooz.nexioui.interaction.ProvideGlassPressLight
import com.haooz.nexioui.internal.drawBlurredPathShadow
import com.haooz.nexioui.material.NexioGlassStyle
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.GlassEnvironment
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.backdrop.effects.runtimeShaderEffect
import com.haooz.softglass.glass.BrightLargeTone
import com.haooz.softglass.glass.GlassFill
import com.haooz.softglass.glass.GlassTone
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.SoftGlassStyle
import com.haooz.softglass.glass.ThemeFill
import com.haooz.softglass.glass.applySoftGlass
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlin.math.roundToInt

/** 二级面板宽度：与一级面板一致，首行才能逐像素对齐。 */
private val PanelWidth = 200.dp

/** 面板圆角。 */
private val PanelCornerRadius = 25.dp

/** 二级内容区上下内边距；定位时补回顶部，首行才与被点行重合。 */
internal val SubmenuContentVerticalPadding = 8.dp

/** 菜单行左右内缩；二级补回此量以与一级行对齐。 */
internal val SubmenuRowInset = DropdownRowOuterInset

/** 二级分界线 */
private val SubmenuDividerHorizontalPadding = 20.dp

/** 与一级菜单行共用的尺寸，保证两级逐像素一致。 */
private val RowCornerRadius = 17.dp
private val RowContentHorizontalPadding = 14.dp
private val RowContentVerticalPadding = 10.5.dp

/** 图标槽，与一级 DropdownImpl 一致。 */
private val RowIconModifier = Modifier
    .sizeIn(minWidth = DropdownDefaults.IconMinSize, minHeight = DropdownDefaults.IconMinSize)
    .padding(end = DropdownDefaults.IconEndPadding)

/** 二级柔光 shader 缓存键：与一级尺寸不同，必须分开，否则 uniform 互相覆盖。 */
private const val LIVE_SUBMENU_GLASS_KEY = "NexioSoftGlassLiveSubmenu"

private val ShadowColorLight = Color(0x1A000000)
private val ShadowColorDark = Color(0x2E000000)
private const val ShadowBlur = 12f
private const val ShadowExtend = 2f
private const val ShadowAlphaGain = 3.2f

/**
 * 二级菜单面板：叠在一级之上的独立玻璃层。
 *
 * 从被展开行原位生长：宽度固定，高度从该行高度连续长到内容自然高度。
 * 不做缩放，内容始终按自然尺寸排版，由面板圆角裁剪。
 * 不持有自己的手势：一级与二级共用祖先节点上的唯一手势与唯一按压高光。
 *
 * @param menuFraction 外层容器展开进度，整块收起时二级随之缩回。
 * @param anchorTopPx 面板顶部在外层容器中的位置，用于换算缩放锚点。
 * @param anchorOffsetRemainderPx 锚点的亚像素余量，补回后首行才能像素对齐。
 * @param dragState 菜单共享滑选状态；非空时条目并入同一命中体系并绘制共享高光。
 * @param entriesEnabled 本层条目是否参与命中。
 * @param slideDown 是否随展开进度下移 8dp：0→8dp 展开，收起反向归位。
 */
@Composable
internal fun DropdownSubmenuPanel(
    progress: () -> Float,
    materialAlpha: () -> Float,
    contentAlpha: () -> Float,
    /** 阴影强度；默认与材质同步，调用方可传更快的退场曲线。 */
    shadowAlpha: () -> Float = materialAlpha,
    dragState: DropdownPanelDragSelectState? = null,
    menuFraction: () -> Float = { 1f },
    anchorTopPx: Float = 0f,
    anchorOffsetRemainderPx: Float = 0f,
    pressedScale: Float = GlassDragPressScale,
    pressProgress: (() -> Float)? = null,
    pressOrigin: ((width: Float, height: Float) -> TransformOrigin)? = null,
    collapsedHeightPx: Float,
    panelWidth: Dp = PanelWidth,
    contentVerticalPadding: Dp = SubmenuContentVerticalPadding,
    contentTopPadding: Dp = contentVerticalPadding,
    contentBottomPadding: Dp = contentVerticalPadding,
    onHeight: (Float) -> Unit,
    backdrop: GlassBackdrop?,
    fill: GlassFill = ThemeFill,
    tone: GlassTone = BrightLargeTone,
    entriesEnabled: Boolean = true,
    slideDown: Boolean = false,
    /** 向上展开：底边贴住锚点，高度向上涨。 */
    expandUpward: Boolean = false,
    header: (@Composable () -> Unit)?,
    content: (@Composable () -> Unit)?,
    baseStyle: SoftGlassStyle = NexioGlassStyle,
    @Suppress("ModifierParameter") modifier: Modifier = Modifier,
) {
    val isLightTheme = !NexioTheme.isDark
    val containerColor = if (NexioTheme.isDynamicColor) {
        NexioTheme.colorScheme.surfaceContainer
            .copy(alpha = NexioMaterial.glassSurfaceAlpha(if (isLightTheme) 0.76f else 0.84f, isLightTheme))
    } else if (isLightTheme) {
        Color(0xFFFAFAFA).copy(NexioMaterial.glassSurfaceAlpha(0.76f, isLight = true))
    } else {
        Color(0xFF242424).copy(NexioMaterial.glassSurfaceAlpha(0.84f, isLight = false))
    }
    val glassStyle = NexioMaterial.chromeGlassStyle(
        base = baseStyle,
        isDark = !isLightTheme,
        fill = fill,
        tone = tone,
    )
    val useSoftGlass = NexioMaterial.glassEffectsEnabled()
    val blurDp = NexioMaterial.glassBlurDp() + 6f
    val cornerRadiusPx = with(LocalDensity.current) { PanelCornerRadius.toPx() }
    // shape / shapeBlock 必须是稳定引用：drawBackdrop 按引用比较，换了会重录采样层。
    val panelShape: Shape = remember { ContinuousRoundedRectangle(PanelCornerRadius) }
    val panelShapeBlock: () -> Shape = remember(panelShape) { { panelShape } }
    val glassEffects: GlassEffectScope.() -> Unit = remember(blurDp, glassStyle, useSoftGlass) {
        {
            if (useSoftGlass) {
                blur(blurDp.dp.toPx())
                runtimeShaderEffect(
                    key = LIVE_SUBMENU_GLASS_KEY,
                    shaderString = SOFT_GLASS_LIVE_SHADER,
                    uniformShaderName = "content",
                ) {
                    applySoftGlass(
                        style = glassStyle,
                        width = size.width,
                        height = size.height,
                        radiusPx = cornerRadiusPx,
                    )
                }
            }
        }
    }
    val solidSurface: (DrawScope.() -> Unit)? = remember(containerColor, useSoftGlass) {
        if (useSoftGlass) null else {
            { drawRect(containerColor) }
        }
    }

    // 二级不持有手势：命中、高光与形变全部读共享状态，由祖先节点的唯一手势驱动。
    val interactionScope = rememberCoroutineScope()
    // 高光绘制节点坐标只在绘制期被读，不需要 snapshot 状态：布局回调写普通容器，避免逐次失效重组。
    val highlightCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val highlight = remember(interactionScope, dragState, highlightCoordinates) {
        InteractiveHighlight(
            animationScope = interactionScope,
            // 指针在本层时才画：层级在绘制期读取，指针移动不触发重组。
            pressProgressOverride = {
                if (dragState != null && dragState.pressLayer == 1) dragState.press else 0f
            },
            positionOverride = {
                val coordinates = highlightCoordinates[0]
                if (dragState != null && coordinates != null) dragState.pointerIn(coordinates) else Offset.Zero
            },
            isDark = { GlassEnvironment.isDark },
            useGlassLight = { NexioMaterial.glassEffectsEnabled() && backdrop != null },
        )
    }
    // 二级展开即接管按压/命中；收起一开始就交还一级，指针不用动。
    val scroll = rememberScrollState()
    SideEffect {
        dragState?.submenuScroll = scroll
        dragState?.setSubmenuActive(entriesEnabled)
    }
    // 卸载时清掉占位与接管标记，避免下次展开读到上一轮的残留。
    DisposableEffect(dragState) {
        onDispose {
            dragState?.submenuScroll = null
            dragState?.submenuBoundsInRoot = null
            dragState?.setSubmenuActive(false)
        }
    }
    // 交还/接管时形变平滑过渡，避免两级拉伸硬跳。
    val activeGate = animateFloatAsState(
        targetValue = if (dragState?.submenuActive == true) 1f else 0f,
        animationSpec = tween(140),
        label = "submenuActiveGate",
    )
    val localDensity = LocalDensity.current
    // 面板高度每次测量都会算，但只有变化时才写回调用方的 snapshot 状态。
    val reportedHeight = remember { floatArrayOf(-1f) }
    // 展开时整体再下移 8dp：随 progress 从 0 到 8dp，收起反向归位。
    val openSlidePx = with(localDensity) { 8.dp.toPx() }
    val topInsetPx = with(localDensity) { contentTopPadding.toPx() }
    val bottomInsetPx = with(localDensity) { contentBottomPadding.toPx() }
    // 展开起点 = 被点行高度 + 面板上下内边距，此时面板正好盖住该行。
    val startHeightPx = (if (collapsedHeightPx > 0f) collapsedHeightPx else topInsetPx + bottomInsetPx) +
        topInsetPx + bottomInsetPx

    // 同一次测量里先量内容自然高度，再算面板当前高度：内容不被压缩，只决定裁剪范围。
    Layout(
        modifier = modifier
            .requiredWidth(panelWidth)
            .pointerInput(Unit) { }
            // 整块菜单收起时随之缩放，锚在外层菜单右上角（本节点局部坐标 (width, -(anchorTop - inset))）。
            .graphicsLayer {
                // 补回亚像素余量；展开时下移 8dp 让开，上翻取负改上移
                val openProgress = progress().coerceIn(0f, 1f)
                val slideTargetPx = if (expandUpward) -openSlidePx else openSlidePx
                val openSlide = if (slideDown) slideTargetPx * openProgress else 0f
                translationY = anchorOffsetRemainderPx + openSlide
                val f = menuFraction().coerceIn(0f, 1f)
                if (f < 0.999f) {
                    scaleX = f
                    scaleY = f
                    val inset = contentTopPadding.toPx()
                    transformOrigin = if (size.height > 0f) {
                        if (expandUpward) {
                            TransformOrigin(1f, 1f)
                        } else {
                            TransformOrigin(1f, -(anchorTopPx - inset) / size.height)
                        }
                    } else {
                        TransformOrigin(1f, 0f)
                    }
                }
            }
            // 形变必须在 clip 之外，否则拉伸会被裁掉。
            .dropdownPanelDragTransform(
                fraction = progress,
                pressProgress = pressProgress ?: {
                    (dragState?.press ?: 0f) * activeGate.value
                },
                dragOffset = { (dragState?.submenuOffset ?: Offset.Zero) * activeGate.value },
                pressScale = pressedScale,
                pressOrigin = pressOrigin,
            )
            // 阴影画在 clip 之外，强度跟材质同一条时间线。
            .drawBehind {
                val spread = shadowAlpha()
                if (spread > 0.01f) {
                    val shadowColor = if (isLightTheme) ShadowColorLight else ShadowColorDark
                    val blurRadius = ShadowBlur * density * spread
                    val shadowSpread = ShadowExtend * density * spread
                    val r = PanelCornerRadius.toPx()
                    val ringPath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(
                                    -shadowSpread, -shadowSpread,
                                    size.width + shadowSpread, size.height + shadowSpread,
                                ),
                                cornerRadius = CornerRadius(r + shadowSpread, r + shadowSpread),
                            ),
                            Path.Direction.Clockwise,
                        )
                        addRoundRect(
                            RoundRect(
                                rect = Rect(0f, 0f, size.width, size.height),
                                cornerRadius = CornerRadius(r, r),
                            ),
                            Path.Direction.CounterClockwise,
                        )
                    }
                    drawBlurredPathShadow(
                        path = ringPath,
                        color = shadowColor.copy(
                            alpha = (shadowColor.alpha * ShadowAlphaGain).coerceAtMost(1f),
                        ),
                        blurRadius = blurRadius.coerceAtLeast(0.1f),
                    )
                }
            }
            .clip(panelShape)
            .onGloballyPositioned { coordinates ->
                dragState?.submenuBoundsInRoot = coordinates.boundsInRoot()
            },
        content = {
            ProvideGlassPressLight(highlight) {
            // [0] 材质层：首尾帧淡入淡出，避免玻璃硬闪。
            Box(
                modifier = Modifier
                    .graphicsLayer { alpha = materialAlpha() }
                    .then(
                        if (backdrop != null) {
                            Modifier.drawBackdrop(
                                backdrop = backdrop,
                                shadow = null,
                                shape = panelShapeBlock,
                                effects = glassEffects,
                                onDrawSurface = solidSurface,
                            )
                        } else {
                            Modifier
                        }
                    ),
            )
            // [1] 按压高光，夹在材质与内容之间；指针在本层时绘制，离开即交还一级。
            Box(
                modifier = Modifier
                    .onGloballyPositioned { highlightCoordinates[0] = it }
                    .then(highlight.modifier),
            )
            // [2] 内容层。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 正常收发时内容不随材质淡出，仅整块菜单关闭时用 contentAlpha 快速淡出。
                    .graphicsLayer { alpha = contentAlpha() }
                    .verticalScroll(scroll, reverseScrolling = expandUpward)
                    // 滑选遮罩与条目同容器，父层形变一起带。
                    .then(
                        if (dragState != null) {
                            Modifier.dropdownPanelSlidingMask(dragState, layerFilter = 1)
                        } else {
                            Modifier
                        },
                    )
                    .padding(
                        top = contentTopPadding,
                        bottom = contentBottomPadding,
                    ),
            ) {
                CompositionLocalProvider(
                    LocalDropdownPanelDragSelect provides dragState,
                    LocalDropdownDragLayer provides 1,
                    LocalDropdownEntriesEnabled provides entriesEnabled,
                ) {
                    if (expandUpward) {
                        content?.invoke()
                        DropdownSubmenuDivider()
                        header?.invoke()
                    } else {
                        header?.invoke()
                        DropdownSubmenuDivider()
                        content?.invoke()
                    }
                }
            }
            }
        },
    ) { measurables, constraints ->
        val width = panelWidth.roundToPx()
        // 按完整视口测量，不用动画中的裁切高度限制滚动内容。
        val contentPlaceable = measurables[2].measure(
            Constraints(minWidth = width, maxWidth = width, minHeight = 0, maxHeight = constraints.maxHeight),
        )
        val naturalHeight = contentPlaceable.height
        val p = progress().coerceIn(0f, 1f)
        val currentHeight = (startHeightPx + (naturalHeight - startHeightPx) * p)
            .roundToInt()
            .coerceIn(0, constraints.maxHeight)
        val heightFloat = currentHeight.toFloat()
        if (reportedHeight[0] != heightFloat) {
            reportedHeight[0] = heightFloat
            onHeight(heightFloat)
        }
        val fill = Constraints.fixed(width, currentHeight)
        val materialPlaceable = measurables[0].measure(fill)
        val highlightPlaceable = measurables[1].measure(fill)
        layout(width, currentHeight) {
            materialPlaceable.place(0, 0)
            highlightPlaceable.place(0, 0)
            // 正向内容顶对齐，向上展开镜像成底对齐
            contentPlaceable.place(0, if (expandUpward) currentHeight - naturalHeight else 0)
        }
    }
}

/** 二级菜单分界线；形变菜单与列表菜单共用此实现，跟随全局口径 */
@Composable
private fun DropdownSubmenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(
            horizontal = SubmenuDividerHorizontalPadding,
            // 与面板最上/最下的内边距一致，分界线上下留白不再是半个值。
            vertical = SubmenuContentVerticalPadding,
        ),
    )
}

/**
 * 一级/二级菜单共用的行内容：图标 + 标题(summary) + 右侧箭头/勾选。
 *
 * 两级必须共用这段渲染，否则字号、内边距或箭头动画有差异时，
 * 二级首行盖上一级行会出现错位和文字叠印。
 *
 * @param colors 非空时沿用一级的配色（列表下拉）；为空时用内置色（Morph 自用）。
 */
@Composable
internal fun DropdownMenuRowContent(
    text: String,
    summary: String?,
    icon: (@Composable (Modifier) -> Unit)?,
    hasSubmenu: Boolean,
    expanded: Boolean,
    arrowStartDegrees: Float,
    selected: Boolean,
    enabled: Boolean = true,
    colors: DropdownColors? = null,
) {
    val isLightTheme = !NexioTheme.isDark
    val titleColor: Color
    val summaryColor: Color
    val arrowColor: Color
    val checkTint: Color
    if (colors != null) {
        // 与一级 DropdownImpl 完全一致的取色。
        titleColor = when {
            !enabled -> NexioTheme.colorScheme.disabledOnSurface
            selected -> colors.selectedContentColor
            else -> colors.contentColor
        }
        summaryColor = when {
            !enabled -> NexioTheme.colorScheme.disabledOnSurface
            selected -> colors.selectedSummaryColor
            else -> colors.summaryColor
        }
        arrowColor = when {
            !enabled -> NexioTheme.colorScheme.disabledOnSurface
            selected -> colors.selectedContentColor
            else -> colors.summaryColor
        }
        checkTint = if (!enabled) NexioTheme.colorScheme.disabledOnSurface else colors.selectedIndicatorColor
    } else {
        val base = if (!enabled) {
            NexioTheme.colorScheme.disabledOnSurface
        } else if (isLightTheme) {
            Color(0xFF1A1A1A)
        } else {
            Color(0xFFE8E4DE)
        }
        titleColor = base
        summaryColor = base.copy(alpha = if (enabled) 0.55f else 0.4f)
        arrowColor = summaryColor
        checkTint = NexioTheme.colorScheme.primary
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (icon != null) {
            icon(RowIconModifier)
            Spacer(modifier = Modifier.size(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            NexioText(
                text = text,
                fontSize = 15.6.sp,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
            if (summary != null) {
                NexioText(
                    text = summary,
                    fontSize = NexioTheme.textStyles.body2.fontSize,
                    color = summaryColor,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        when {
            hasSubmenu -> {
                Spacer(modifier = Modifier.size(8.dp))
                val rotation = remember { Animatable(arrowStartDegrees) }
                LaunchedEffect(expanded) {
                    rotation.animateTo(
                        targetValue = if (expanded) 90f else 0f,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 620f),
                    )
                }
                ImageCompatArrow(rotation, arrowColor)
            }
            selected -> {
                Spacer(modifier = Modifier.size(8.dp))
                Image(
                    imageVector = NexioIcons.Basic.Check,
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(checkTint),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ImageCompatArrow(rotation: Animatable<Float, *>, color: Color) {
    Image(
        imageVector = NexioIcons.Basic.ArrowRight,
        contentDescription = null,
        colorFilter = ColorFilter.tint(color),
        // 逐帧读动画值放在绘制期：箭头旋转不再触发整行重组。
        modifier = Modifier
            .size(width = 10.dp, height = 16.dp)
            .graphicsLayer { rotationZ = rotation.value },
    )
}

/** 二级菜单行：与一级行同尺寸、同字体、同箭头动画，通过面板手势登记命中区间。 */
@Composable
internal fun DropdownSubmenuRow(
    text: String,
    summary: String?,
    icon: (@Composable (Modifier) -> Unit)?,
    hasSubmenu: Boolean,
    expanded: Boolean,
    arrowStartDegrees: Float,
    selected: Boolean,
    enabled: Boolean = true,
    colors: DropdownColors? = null,
    onClick: () -> Unit,
    onHoverSettled: (() -> Unit)? = null,
    @Suppress("ModifierParameter") modifier: Modifier = Modifier,
) {
    val dragSelect = LocalDropdownPanelDragSelect.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SubmenuRowInset)
            .clip(ContinuousRoundedRectangle(RowCornerRadius))
            .then(
                if (dragSelect == null) {
                    Modifier.clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier.dropdownPanelEntry(
                        enabled = enabled,
                        layer = 1,
                        action = onClick,
                        onHoverSettled = onHoverSettled,
                    )
                }
            )
            .semantics {
                role = Role.Button
                if (enabled) {
                    onClick {
                        onClick()
                        true
                    }
                }
            }
            .padding(
                horizontal = RowContentHorizontalPadding,
                vertical = RowContentVerticalPadding,
            ),
    ) {
        DropdownMenuRowContent(
            text = text,
            summary = summary,
            icon = icon,
            hasSubmenu = hasSubmenu,
            expanded = expanded,
            arrowStartDegrees = arrowStartDegrees,
            selected = selected,
            enabled = enabled,
            colors = colors,
        )
    }
}
