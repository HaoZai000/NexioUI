package com.haooz.nexioui.blurbottomsheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.motion.resumeTweenBack
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.textfield.LocalNexioTextFieldInDialog
import com.haooz.nexioui.segmentedcontrol.LocalNexioSegmentedInDialog
import com.haooz.nexioui.overlaydialog.DialogLayout
import com.haooz.nexioui.overlaydialog.LocalOverlayDialogBackdrop
import com.haooz.nexioui.navigationback.LocalNexioPredictiveBackEnabled
import com.haooz.nexioui.scrolledge.LocalScrollEdgeState
import com.haooz.nexioui.scrolledge.ScrollEdgeState
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCanvasBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 展开曲线 / 关闭曲线 */
private val SheetOpenSpec = spring(dampingRatio = 0.82f, stiffness = 220f, visibilityThreshold = 0.001f)
private val SheetCloseEasing = CubicBezierEasing(0.34f, 1f, 0.3f, 1f)

/**
 * 平板版底部弹层：居中悬浮矩形，从底部滑入。
 *
 * @param show 是否显示
 * @param title 标题文字
 * @param dimBackground 是否压暗背景
 * @param sheetMaxWidth 弹窗最大宽度
 * @param sheetMaxHeight 弹窗最大高度，未指定时取窗口高度的 80%
 * @param sheetBackgroundColor 弹窗背景颜色，null 则使用主题色
 * @param isBottomAligned 是否贴底对齐，false 时垂直居中
 * @param onDismissRequest 关闭回调
 * @param startAction 标题栏左侧操作按钮
 * @param endAction 标题栏右侧操作按钮
 * @param onSheetContentBackdropCreated 内容采样层创建回调
 * @param contentRecordKey 内容采样层指纹：不变时跳过重录，null 每帧重录；必须覆盖所有改内容的因素
 * @param contentMustRecord 内容采样层的补充录制条件（如内容滚动、流式输出进行中）
 * @param headerTopPadding 标题栏与 [header] 之间的竖向间距（0 = 紧贴）
 * @param content 内容区域
 */
@Composable
fun BlurBottomSheetTablet(
    show: Boolean,
    title: String,
    dimBackground: Boolean = false,
    sheetMaxWidth: Dp = 560.dp,
    sheetMaxHeight: Dp = Dp.Unspecified,
    sheetBackgroundColor: Color? = null,
    isBottomAligned: Boolean = false,
    onDismissRequest: () -> Unit,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    /** 标题栏下方的常驻内容，不随内容滚动；玻璃组件在这里采样才不会采到自己。 */
    header: (@Composable () -> Unit)? = null,
    /** 标题栏与 [header] 的竖向间距：调它会改变 header 的位置，调用方算内容让位时要一并加上 */
    headerTopPadding: Dp = 0.dp,
    onSheetContentBackdropCreated: ((GlassBackdrop?) -> Unit)? = null,
    liquidGlassBackdrop: GlassBackdrop? = LocalOverlayDialogBackdrop.current,
    contentRecordKey: Any? = null,
    contentMustRecord: (() -> Boolean)? = null,
    content: @Composable () -> Unit,
) {
    val visibleState = remember { mutableStateOf(show) }

    LaunchedEffect(show) {
        if (show) {
            visibleState.value = true
        }
    }

    DialogLayout(
        visible = visibleState.value,
        renderInRootScaffold = true,
    ) {
        BlurBottomSheetTabletContent(
            show = show,
            visibleState = visibleState,
            title = title,
            dimBackground = dimBackground,
            sheetMaxWidth = sheetMaxWidth,
            sheetMaxHeight = sheetMaxHeight,
            sheetBackgroundColor = sheetBackgroundColor,
            isBottomAligned = isBottomAligned,
            onDismissRequest = onDismissRequest,
            startAction = startAction,
            endAction = endAction,
            header = header,
            headerTopPadding = headerTopPadding,
            onSheetContentBackdropCreated = onSheetContentBackdropCreated,
            liquidGlassBackdrop = liquidGlassBackdrop,
            contentRecordKey = contentRecordKey,
            contentMustRecord = contentMustRecord,
            content = content,
        )
    }
}

@Composable
private fun BlurBottomSheetTabletContent(
    show: Boolean,
    visibleState: MutableState<Boolean>,
    title: String,
    dimBackground: Boolean = false,
    sheetMaxWidth: Dp = 560.dp,
    sheetMaxHeight: Dp = Dp.Unspecified,
    sheetBackgroundColor: Color? = null,
    isBottomAligned: Boolean = false,
    onDismissRequest: () -> Unit,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    headerTopPadding: Dp = 0.dp,
    onSheetContentBackdropCreated: ((GlassBackdrop?) -> Unit)? = null,
    liquidGlassBackdrop: GlassBackdrop? = null,
    contentRecordKey: Any? = null,
    contentMustRecord: (() -> Boolean)? = null,
    content: @Composable () -> Unit,
) {
    val animationProgress = remember { Animatable(0f) }
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    // 滑入动画用的窗口高度在组合期读取一次，避免动画期间逐帧换算。
    val windowHeightPx = with(density) { windowInfo.containerSize.height.toFloat() }
    val backState = rememberBlurBottomSheetBackState()
    val backProgress = remember { Animatable(0f) }
    val detentState = remember { BlurBottomSheetDetentState() }
    // 内容高度变了就把显示高度弹簧过渡过去。用常驻观察而不是 LaunchedEffect(高度)：
    // 后者依赖一次重组把 layout 阶段的写入传导出来，漏掉就再也不会启动动画。
    LaunchedEffect(detentState) {
        detentState.observeNaturalHeightAndSync()
    }
    val isDetentExpanded by remember(detentState) {
        derivedStateOf { detentState.expansionFraction > 0.001f }
    }

    val isDark = NexioTheme.isDark
    // 与手机端一致：莫奈取色跟随 surfaceContainer，非莫奈保持硬编码中性色。
    val sheetBgColor = sheetBackgroundColor ?: if (NexioTheme.isDynamicColor) {
        NexioTheme.colorScheme.surfaceContainer
    } else if (isDark) {
        Color(0xFF1E1E1E)
    } else {
        Color(0xFFF2F2F2)
    }
    // 显式给了底色就当调用方要覆盖材质，不再上玻璃。
    val sheetSurfaceBackdrop = if (sheetBackgroundColor != null) null else liquidGlassBackdrop
    val glassSheet = sheetGlassActive(sheetSurfaceBackdrop)

    /** 把返回手势已经拉下的距离并回展开进度：可见位置不变，后续动画从并入后的进度接着走。 */
    suspend fun foldBackProgress() {
        // 平板态位移与手势都是整屏高，并回去就是直接相减。
        val dragged = backProgress.value
        if (dragged > 0f) {
            animationProgress.snapTo((animationProgress.value - dragged).coerceIn(0f, 1f))
            backProgress.snapTo(0f)
        }
    }

    LaunchedEffect(show) {
        if (show) {
            detentState.reset()
            animationProgress.animateTo(
                targetValue = 1f,
                animationSpec = SheetOpenSpec,
            )
        } else {
            animationProgress.animateTo(
                targetValue = 0f,
                animationSpec = resumeTweenBack(animationProgress.value, 380, SheetCloseEasing),
            )
            visibleState.value = false
        }
    }

    val dimModifier = if (dimBackground) {
        Modifier.drawBehind {
            drawRect(Color.Black.copy(alpha = 0.2f * animationProgress.value * (1f - backProgress.value)))
        }
    } else {
        Modifier
    }

    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val coroutineScope = rememberCoroutineScope()

    backState.handler(
        enabled = show,
        onBackCancelled = {
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                foldBackProgress()
                animationProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = SheetOpenSpec,
                )
            }
        },
        onBackCompleted = {
            // 拉下来的这一段并回进度，收起动画从并入后的位置接着走原曲线。
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                foldBackProgress()
                currentOnDismissRequest()
            }
        },
    )

    val predictiveBackEnabled by rememberUpdatedState(LocalNexioPredictiveBackEnabled.current)
    LaunchedEffect(Unit) {
        snapshotFlow { backState.backProgress() }
            .collect { progress ->
                if (progress != null && predictiveBackEnabled) {
                    backProgress.snapTo(progress)
                }
            }
    }

    // 形状固定引用，避免采样层重编译；平板弹窗居中悬浮，圆角不跟随屏幕。
    val sheetShape = remember { ContinuousRoundedRectangle(38.dp) }
    val windowWidth = with(density) { windowInfo.containerSize.width.toDp() }
    val horizontalGap = ((windowWidth - minOf(sheetMaxWidth, windowWidth)) / 2).coerceAtLeast(0.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(dimModifier)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnDismissRequest() })
            },
        contentAlignment = if (isBottomAligned) Alignment.BottomCenter else Alignment.Center,
    ) {
        val sheetModifier = Modifier
            .graphicsLayer {
                val progress = animationProgress.value
                // 从屏幕底部滑入；返回手势把弹窗向下推出屏幕。
                translationY = windowHeightPx * (1f - progress) +
                    backProgress.value * windowHeightPx +
                    detentState.dismissOffsetPx
            }

        Box(
            modifier = sheetModifier
                .width(sheetMaxWidth)
                .fillMaxWidth()
                .heightIn(
                    max = if (sheetMaxHeight != Dp.Unspecified) {
                        sheetMaxHeight
                    } else {
                        with(density) { windowInfo.containerSize.height.toDp() } * 0.8f
                    },
                )
                .blurBottomSheetDetentHeight(detentState)
                .then(if (isBottomAligned) Modifier.padding(bottom = 20.dp) else Modifier)
                .clip(sheetShape)
                .then(if (glassSheet) Modifier else Modifier.background(sheetBgColor))
                .sheetRimHighlight(isDark, 38.dp)
                // 居中窄条已与窗口边缘留有水平间距。
                .consumeWindowInsets(PaddingValues(horizontal = horizontalGap))
                .pointerInput(Unit) {
                    // 消费弹窗空白处的点击，防止穿透到背景层触发关闭。
                    detectTapGestures(onTap = {})
                }
                .semantics {
                    onClick(label = "关闭") {
                        onDismissRequest()
                        true
                    }
                },
            content = {
                val edge = remember { ScrollEdgeState() }
                val topBarMaterial = rememberSheetTopBarMaterial(edge)
                val sheetContentBackdrop = rememberLayerBackdrop(
                    onDraw = remember(sheetBgColor, glassSheet) {
                        {
                            if (!glassSheet) drawRect(sheetBgColor)
                            drawContent()
                        }
                    },
                )
                LaunchedEffect(sheetContentBackdrop) {
                    onSheetContentBackdropCreated?.invoke(sheetContentBackdrop)
                }
                val mustRecordContent = remember(contentMustRecord, edge) {
                    { contentMustRecord?.invoke() == true || edge.overScrollPx != 0f }
                }

                val materialNone = NexioMaterial.isNone()
                var sheetBackdropMounted by remember { mutableStateOf(false) }
                LaunchedEffect(show, materialNone) {
                    if (show && !materialNone) {
                        delay(80.milliseconds)
                        // show 变化时本次 effect 会被取消：没等到就关掉时不要再挂采样层。
                        if (show) sheetBackdropMounted = true
                    }
                }

                val placeholderOnDraw: DrawScope.() -> Unit = remember(sheetBgColor, glassSheet) {
                    {
                        if (!glassSheet) {
                            drawRect(
                                color = sheetBgColor,
                                topLeft = Offset(-size.width, -size.height),
                                size = Size(size.width * 3f, size.height * 3f),
                            )
                        }
                    }
                }
                val placeholderBackdrop = rememberCanvasBackdrop(placeholderOnDraw)

                CompositionLocalProvider(
                    LocalSheetTopBarMaterial provides topBarMaterial,
                    LocalScrollEdgeState provides edge,
                    LocalSheetContentBackdrop provides
                        if (sheetBackdropMounted) sheetContentBackdrop else placeholderBackdrop,
                    LocalBlurBottomSheetContentExpanded provides isDetentExpanded,
                    LocalNexioTextFieldInDialog provides true,
                    LocalNexioSegmentedInDialog provides true,
                ) {
                    BlurBottomSheetDragHandle(
                        onDrag = detentState::dragBy,
                        onDragStarted = { detentState.beginDrag() },
                        onDragStopped = { velocity ->
                            detentState.settle(
                                velocityY = velocity,
                                velocityThresholdPx = with(density) { 800.dp.toPx() },
                                dismissThresholdPx = with(density) { 150.dp.toPx() },
                                onDismiss = currentOnDismissRequest,
                            )
                        },
                    )

                    // 内容区域：采样层捕获「背景（玻璃）+ 内容」，顶栏按钮、渐进模糊与空白处都读这份。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isDetentExpanded) {
                                    Modifier.fillMaxHeight()
                                } else {
                                    Modifier.wrapContentHeight()
                                },
                            )
                            .then(
                                if (sheetBackdropMounted) {
                                    Modifier.layerBackdrop(
                                        sheetContentBackdrop,
                                        recordKey = contentRecordKey,
                                        mustRecord = mustRecordContent,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            // 必须放在采样层内侧：录制时把玻璃背景一起录进采样层。
                            .then(
                                if (glassSheet) {
                                    Modifier.sheetGlassLayer(
                                        shape = sheetShape,
                                        backdrop = sheetSurfaceBackdrop,
                                        surfaceColor = sheetBgColor,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                    ) {
                        content()
                    }

                    BlurBottomSheetHeader(
                        title = title,
                        sheetBgColor = sheetBgColor,
                        titleBarHeight = 74.dp,
                        titleBarModifier = Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                        ),
                        startAction = startAction,
                        endAction = endAction,
                        headerTopPadding = headerTopPadding,
                        header = header,
                    )
                }
            },
        )
    }
}
