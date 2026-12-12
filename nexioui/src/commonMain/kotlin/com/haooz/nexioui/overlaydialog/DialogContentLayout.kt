package com.haooz.nexioui.overlaydialog

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.haooz.nexioui.motion.resumeTweenBack
import com.haooz.nexioui.motion.resumeTween
import com.haooz.nexioui.material.NexioGlassStyle
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.navigationback.NavigationBackState
import com.haooz.nexioui.navigationback.rememberNavigationBack
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.textfield.LocalNexioTextFieldInDialog
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCombinedBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.backdrop.effects.runtimeShaderEffect
import com.haooz.softglass.glass.BarFill
import com.haooz.softglass.glass.BrightLargeTone
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.applySoftGlass
import com.haooz.softglass.platform.isRenderEffectSupported
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** 进场弹簧：大屏更弹一点；遮罩统一减速曲线。取消回位复用同一组曲线。 */
private val DialogEnterLargeSpec =
    spring<Float>(dampingRatio = 0.9f, stiffness = 380f, visibilityThreshold = 0.0001f)
private val DialogEnterCompactSpec =
    spring<Float>(dampingRatio = 0.88f, stiffness = 450f, visibilityThreshold = 0.0001f)
private val DialogDimEasing = DecelerateEasing(1.5f)

/** 对话框面板的柔光 shader 缓存键。 */
private const val DIALOG_GLASS_KEY = "NexioSoftGlassLiveDialog"

/** 减速曲线：factor 越大，起步越快、收尾越缓。 */
private class DecelerateEasing(private val factor: Float = 1f) : Easing {
    override fun transform(fraction: Float): Float =
        if (factor == 1f) {
            1f - (1f - fraction) * (1f - fraction)
        } else {
            1f - (1f - fraction).pow(2f * factor)
        }
}

/** 返回手势状态；宿主未提供返回分发器时为 null，此时只保留点击外部关闭。 */
private class DialogBackState(
    private val state: NavigationBackState?,
) {
    /** 手势进度 0f→1f（手指水平位移 / 屏宽）；非手势期间为 null。 */
    fun backProgress(): Float? = state?.backProgressSmoothed()

    @Composable
    fun handler(
        enabled: Boolean,
        onBackCompleted: () -> Unit,
        onBackCancelled: () -> Unit,
    ) {
        state?.handler(
            enabled = enabled,
            onBackCompleted = onBackCompleted,
            onBackCancelled = onBackCancelled,
        )
    }
}

@Composable
private fun rememberDialogBackState(): DialogBackState {
    // 弹窗跑在没有返回分发器的窗口（独立窗口 / 预览）时只保留点击外部关闭。
    if (LocalNavigationEventDispatcherOwner.current == null) {
        return remember { DialogBackState(null) }
    }
    val state = rememberNavigationBack()
    return remember(state) { DialogBackState(state) }
}

/**
 * 对话框的面板布局与进出场状态机。
 *
 * 手机贴底、宽屏居中；负责蒙层、圆角、玻璃背景、预测性返回跟手和内容排版。
 */
@Composable
internal fun DialogContentLayout(
    show: Boolean,
    titleColor: Color,
    summaryColor: Color,
    backgroundColor: Color,
    outsideMargin: DpSize,
    insideMargin: DpSize,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    liquidGlassBackdrop: GlassBackdrop? = null,
    enableWindowDim: Boolean = true,
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    enablePredictiveBackGesture: Boolean = true,
    defaultWindowInsetsPadding: Boolean = true,
    renderInRootScaffold: Boolean = true,
    content: @Composable () -> Unit,
) {
    val animationProgress = remember { Animatable(0f, visibilityThreshold = 0.0001f) }
    val dimProgress = remember { Animatable(0f) }
    val currentOnDismissFinished by rememberUpdatedState(onDismissFinished)
    val internalVisible = remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val keyboardController = LocalSoftwareKeyboardController.current
    val isLargeScreen = DialogDefaults.isLargeScreen()

    LaunchedEffect(show) {
        // 动画规格按进场瞬间的窗口宽度取定，窗口在动画中途跨断点也不会换曲线。
        val largeAtStart = isLargeScreen
        if (show) {
            internalVisible.value = true
            if (enableWindowDim) {
                launch {
                    dimProgress.animateTo(
                        1f,
                        resumeTween(dimProgress.value, 300, DialogDimEasing),
                    )
                }
            }
            animationProgress.animateTo(
                targetValue = 1f,
                animationSpec = if (largeAtStart) DialogEnterLargeSpec else DialogEnterCompactSpec,
            )
        } else {
            if (!internalVisible.value) return@LaunchedEffect
            if (imeInsets.getBottom(density) > 0) {
                keyboardController?.hide()
            }
            if (enableWindowDim) {
                launch {
                    dimProgress.animateTo(
                        0f,
                        resumeTweenBack(dimProgress.value, 250, DialogDimEasing),
                    )
                }
            }
            animationProgress.animateTo(
                targetValue = 0f,
                animationSpec = resumeTweenBack(animationProgress.value, 260, DialogDimEasing),
            )
            dimProgress.snapTo(0f)
            internalVisible.value = false
            currentOnDismissFinished?.invoke()
        }
    }

    if (!show && !internalVisible.value) return

    val coroutineScope = rememberCoroutineScope()
    val dimAlpha = remember { mutableFloatStateOf(1f) }
    val dialogHeightPx = remember { mutableIntStateOf(0) }
    val backProgress = remember { Animatable(0f) }
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val windowInfo = LocalWindowInfo.current
    val backState = rememberDialogBackState()

    val requestDismiss: () -> Unit = remember {
        { currentOnDismissRequest?.invoke() }
    }

    // 取消：面板按进场那一条弹簧长回展开态，遮罩按它自己的进场曲线补齐剩余段。
    val resetGesture: suspend () -> Unit = remember(isLargeScreen) {
        {
            coroutineScope.launch {
                backProgress.animateTo(
                    0f,
                    if (isLargeScreen) DialogEnterLargeSpec else DialogEnterCompactSpec,
                )
            }
            animate(
                dimAlpha.floatValue,
                1f,
                animationSpec = resumeTween(dimAlpha.floatValue, 300, DialogDimEasing),
            ) { value, _ -> dimAlpha.floatValue = value }
        }
    }

    DialogLayout(
        visible = internalVisible.value,
        renderInRootScaffold = renderInRootScaffold,
    ) {
        // 对话框自己的弹层列表：窗内下拉挂这里，画在面板之上
        val innerPopupStates = remember { mutableStateListOf<NexioDialogEntry>() }
        CompositionLocalProvider(LocalNexioDialogInnerStates provides innerPopupStates) {
            backState.handler(
                enabled = show,
                onBackCancelled = {
                    // 松手当帧就挂上动画，少等一帧派发
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { resetGesture() }
                },
                onBackCompleted = { requestDismiss() },
            )

            LaunchedEffect(Unit) {
                // 不响应跟手时连进度都不订阅，避免弹窗被拖动；返回键仍由上面的 handler 消费。
                if (!enablePredictiveBackGesture) return@LaunchedEffect
                snapshotFlow { backState.backProgress() }
                    .collect { progress ->
                        if (progress != null) {
                            backProgress.snapTo(progress)
                            dimAlpha.floatValue = 1f - progress
                        }
                    }
            }

            if (enableWindowDim) {
                val baseColor = DialogDefaults.windowDimmingColor()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            drawRect(
                                baseColor.copy(
                                    alpha = baseColor.alpha * dimAlpha.floatValue * dimProgress.value * 0.6f,
                                ),
                            )
                        },
                )
            }

            val contentModifier = modifier.graphicsLayer {
                val progress = animationProgress.value
                if (isLargeScreen) {
                    val scale = 0.8f + 0.2f * progress
                    scaleX = scale
                    scaleY = scale
                    alpha = progress
                } else {
                    translationY = (1f - progress) * windowInfo.containerSize.height.toFloat()
                    alpha = 1f
                }
            }

            DialogContent(
                title = title,
                titleColor = titleColor,
                summary = summary,
                summaryColor = summaryColor,
                backgroundColor = backgroundColor,
                outsideMargin = outsideMargin,
                insideMargin = insideMargin,
                defaultWindowInsetsPadding = defaultWindowInsetsPadding,
                backProgress = backProgress,
                dialogHeightPx = dialogHeightPx,
                onDismissRequest = requestDismiss,
                modifier = contentModifier,
                liquidGlassBackdrop = liquidGlassBackdrop,
                content = content,
            )
        }
        NexioDialogInnerHost(innerPopupStates)
    }
}

@Composable
internal fun DialogContent(
    title: String?,
    titleColor: Color,
    summary: String?,
    summaryColor: Color,
    backgroundColor: Color,
    outsideMargin: DpSize,
    insideMargin: DpSize,
    defaultWindowInsetsPadding: Boolean,
    backProgress: Animatable<Float, *>,
    dialogHeightPx: MutableIntState,
    onDismissRequest: (() -> Unit)?,
    modifier: Modifier = Modifier,
    liquidGlassBackdrop: GlassBackdrop? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val windowHeight = with(density) { windowInfo.containerSize.height.toDp() }
    val isLargeScreen = DialogDefaults.isLargeScreen()
    val isDark = NexioTheme.isDark
    val contentAlignment = remember(isLargeScreen) {
        if (isLargeScreen) Alignment.Center else Alignment.BottomCenter
    }
    val dialogCornerRadius = DialogDefaults.CornerRadius
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)

    val safeDrawingInsets = WindowInsets.safeDrawing
    // 底部 inset 不在这里吃，贴底弹窗的底部间距统一交给 bottomOutsideMargin。
    val dialogInsets = safeDrawingInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    // 贴底弹窗的底部间距，与底部浮动导航栏同一套算法。
    val bottomOutsideMargin = if (isLargeScreen) {
        outsideMargin.height
    } else {
        maxOf(
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 2.dp,
            22.dp,
        )
    }
    // 预测返回时推出屏幕的额外位移 = 它到屏幕底的距离；预转 px，避免每帧 toPx()。
    val extraBottomPaddingPx = remember(density, bottomOutsideMargin, isLargeScreen) {
        if (isLargeScreen) 0f else with(density) { bottomOutsideMargin.toPx() }
    }

    // 玻璃背景：backdrop 存在、渲染能力可用且材质未关闭时才启用，否则退回实色底。
    val glassActive = liquidGlassBackdrop != null &&
        isRenderEffectSupported() &&
        NexioMaterial.glassEffectsEnabled()
    val dialogBlur = NexioMaterial.glassDialogBlurDp()
    val glassStyle = NexioMaterial.chromeGlassStyle(
        base = NexioGlassStyle,
        isDark = isDark,
        fill = BarFill,
        tone = BrightLargeTone,
    )
    val cornerRadiusPx = with(density) { dialogCornerRadius.toPx() }
    // drawBackdrop 按引用比较 effects，lambda 每帧新建会让节点重新录制采样层。
    val dialogEffects: GlassEffectScope.() -> Unit = remember(glassActive, dialogBlur, glassStyle, cornerRadiusPx) {
        {
            if (glassActive) {
                blur(dialogBlur.dp.toPx())
                runtimeShaderEffect(
                    key = DIALOG_GLASS_KEY,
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
    // 面板内容的采样层：窗内下拉（OptionDropdownMenu）的玻璃采样它，才真正吃到「弹窗内容」。
    // 无玻璃时把面板底色也画进层里，避免采到一片透明。
    val dialogContentBackdrop = rememberLayerBackdrop(
        recordScale = 0.5f,
        onDraw = {
            if (!glassActive) drawRect(backgroundColor)
            drawContent()
        },
    )
    val dialogShapeBlock: () -> Shape = remember(dialogCornerRadius) {
        { ContinuousRoundedRectangle(dialogCornerRadius) }
    }
    // 高度动画状态机：内容自然高度由布局阶段汇报，显示高度向它收敛（参考底部弹窗的 detent 高度）
    val heightAnimator = remember { DialogHeightAnimator() }
    LaunchedEffect(heightAnimator) { heightAnimator.observeNaturalHeight() }

    val contentModifier = modifier
        .widthIn(max = DialogDefaults.MaxWidth)
        .heightIn(max = if (isLargeScreen) windowHeight * (2f / 3f) else Dp.Unspecified)
        // 内容换档（如换一个参数选择器）会改面板高度：与底部弹窗同一套 —— 量出自然高度，
        // 按弹簧收敛，收敛期间按「动画高度」重测内容，圆角与玻璃才跟着一起长/缩
        .dialogAnimatedHeight(heightAnimator)
        .onGloballyPositioned { coordinates ->
            dialogHeightPx.intValue = coordinates.size.height
        }
        .graphicsLayer {
            // 返回跟手：宽屏缩放，手机整体下移。
            if (isLargeScreen) {
                val scale = 1f - (backProgress.value * 0.2f)
                scaleX = scale
                scaleY = scale
            } else {
                val maxOffset = if (dialogHeightPx.intValue > 0) {
                    dialogHeightPx.intValue.toFloat() + extraBottomPaddingPx
                } else {
                    500f
                }
                translationY = backProgress.value * maxOffset
            }
        }
        .pointerInput(Unit) {
            detectTapGestures { /* 消费面板内的点击 */ }
        }
        .clip(ContinuousRoundedRectangle(dialogCornerRadius))
        .then(
            if (glassActive) {
                Modifier.drawBackdrop(
                    backdrop = liquidGlassBackdrop,
                    shape = dialogShapeBlock,
                    effects = dialogEffects,
                )
            } else {
                Modifier
            },
        )
        .background(
            // 玻璃自己画底色与折射；无玻璃时用实色保证文字对比度。
            color = if (glassActive) Color.Transparent else backgroundColor,
            shape = ContinuousRoundedRectangle(dialogCornerRadius),
        )
        .padding(horizontal = insideMargin.width, vertical = insideMargin.height)
        .layerBackdrop(dialogContentBackdrop, recordKey = Unit)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnDismiss?.invoke() },
                )
            }
            .semantics {
                onClick(label = "Dismiss") {
                    currentOnDismiss?.invoke()
                    true
                }
            }
            .then(
                if (defaultWindowInsetsPadding) {
                    Modifier.windowInsetsPadding(dialogInsets).imePadding()
                } else {
                    Modifier.padding(top = safeDrawingInsets.asPaddingValues().calculateTopPadding())
                },
            )
            .padding(horizontal = outsideMargin.width)
            .padding(bottom = bottomOutsideMargin),
    ) {
        Column(
            modifier = contentModifier.align(contentAlignment),
        ) {
            title?.let {
                NexioText(
                    text = it,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    color = titleColor,
                    fontSize = NexioTheme.textStyles.title4.fontSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
            summary?.let {
                NexioText(
                    text = it,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    color = summaryColor,
                    fontSize = NexioTheme.textStyles.body1.fontSize,
                    textAlign = TextAlign.Center,
                )
            }
            // 对话框内的输入框底色改用半透明叠加色（见 LocalNexioTextFieldInDialog）。
            CompositionLocalProvider(
                LocalNexioTextFieldInDialog provides true,
                // 窗内玻璃采样：背后那一层（页面 / 底部弹窗）与面板内容层叠加，两者都吃到
                LocalNexioDialogContentBackdrop provides
                    if (liquidGlassBackdrop != null) {
                        rememberCombinedBackdrop(liquidGlassBackdrop, dialogContentBackdrop)
                    } else {
                        dialogContentBackdrop
                    },
            ) {
                content()
            }
        }
    }
}

/**
 * 面板高度变化的状态机：内容自然高度 → 显示高度弹簧收敛。
 *
 * 与底部弹窗的 `blurBottomSheetDetentHeight` 同一思路：布局阶段量出自然高度并汇报，
 * 显示高度用 [Animatable] 追它；收敛期间内容按「当前显示高度」重测，
 * 面板尺寸、圆角、玻璃底色因此始终同步，不会出现圆角被旧尺寸裁掉。
 */
private class DialogHeightAnimator {
    val naturalHeightPx = mutableIntStateOf(0)
    private val displayHeight = Animatable(0f)

    val displayHeightPx: Float get() = displayHeight.value

    fun reportNaturalHeight(heightPx: Int) {
        if (heightPx > 0 && naturalHeightPx.intValue != heightPx) {
            naturalHeightPx.intValue = heightPx
        }
    }

    suspend fun observeNaturalHeight() {
        snapshotFlow { naturalHeightPx.intValue }
            .distinctUntilChanged()
            .collectLatest { target ->
                if (target <= 0) return@collectLatest
                val current = displayHeight.value
                if (current <= 0.5f) {
                    // 首次（打开或首帧）直接就位，不从 0 长起
                    displayHeight.snapTo(target.toFloat())
                } else if (current.roundToInt() != target) {
                    displayHeight.animateTo(
                        targetValue = target.toFloat(),
                        animationSpec = spring(
                            dampingRatio = 0.9f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            }
    }

    suspend fun reset() {
        displayHeight.stop()
        displayHeight.snapTo(0f)
        naturalHeightPx.intValue = 0
    }
}

/** 按动画高度重测内容：内容自己先量自然高度，再由本修饰符给出当前显示高度。 */
private fun Modifier.dialogAnimatedHeight(state: DialogHeightAnimator): Modifier = layout { measurable, constraints ->
    val maxHeight = constraints.maxHeight
    val naturalPlaceable = measurable.measure(constraints.copy(minHeight = 0))
    val natural = naturalPlaceable.height
    state.reportNaturalHeight(natural)

    val raw = state.displayHeightPx
    // 还没收敛出显示高度时用自然高度，避免第一帧把内容压扁
    val target = (if (raw <= 0.5f) natural.toFloat() else raw)
        .roundToInt()
        .coerceIn(0, if (maxHeight == Constraints.Infinity) natural else maxHeight)

    if (target == natural) {
        layout(naturalPlaceable.width, natural) { naturalPlaceable.place(0, 0) }
    } else {
        val placeable = measurable.measure(constraints.copy(minHeight = target, maxHeight = target))
        layout(placeable.width, target) { placeable.place(0, 0) }
    }
}
