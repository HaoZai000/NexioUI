package com.haooz.nexioui.blurbottomsheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.haooz.nexioui.navigationback.LocalNexioPredictiveBackEnabled
import com.haooz.nexioui.textfield.LocalNexioTextFieldInDialog
import com.haooz.nexioui.segmentedcontrol.LocalNexioSegmentedInDialog
import com.haooz.nexioui.overlaydialog.DialogLayout
import com.haooz.nexioui.overlaydialog.LocalOverlayDialogBackdrop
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
 * 顶栏材质动画值载体：由 [BlurBottomSheet] 下发，供标题栏动作按钮读取，
 * 让玻璃背景与阴影随内容滚动渐变。
 *
 * 持有 [Animatable] 而非快照值，使 provider 下发稳定实例，动画期间不会逐帧重组整个弹窗。
 */
@Stable
class SheetTopBarMaterial internal constructor(
    internal val backdropAlphaAnimatable: Animatable<Float, AnimationVector1D>,
    internal val shadowAlphaAnimatable: Animatable<Float, AnimationVector1D>,
) {
    val backdropAlpha: Float get() = backdropAlphaAnimatable.value
    val shadowAlpha: Float get() = shadowAlphaAnimatable.value
}

/** 顶栏材质入口，标题栏动作按钮从这里读取动画值。 */
val LocalSheetTopBarMaterial = compositionLocalOf {
    SheetTopBarMaterial(Animatable(1f), Animatable(1f))
}

/** 弹窗内容自身的采样层，玻璃组件应从这里读取。 */
val LocalSheetContentBackdrop = compositionLocalOf<GlassBackdrop?> { null }

/**
 * 非快照的采样层持有者，配合 `onSheetContentBackdropCreated` 使用。
 *
 * 供弹窗外部、读不到 [LocalSheetContentBackdrop] 的二级弹层采样弹窗内容。
 */
class BackdropHolder {
    var value: GlassBackdrop? = null
}

/**
 * 底部弹层：打开时高度贴合内容，拖动顶部把手可拉满全屏，下拉关闭。
 *
 * @param show 是否显示
 * @param title 标题文字
 * @param dimBackground 是否压暗背景
 * @param sheetBackgroundColor 弹窗背景颜色，null 则使用主题色
 * @param sheetMaxWidth 弹窗最大宽度，未指定时铺满窗口
 * @param onDismissRequest 关闭回调
 * @param startAction 标题栏左侧操作按钮
 * @param endAction 标题栏右侧操作按钮
 * @param onSheetContentBackdropCreated 内容采样层创建回调
 * @param liquidGlassBackdrop 背景采样层；非 null 时弹层底色走玻璃（模糊 + SheetFill），null 走实色
 * @param contentRecordKey 内容采样层指纹：不变时跳过重录，null 每帧重录；必须覆盖所有改内容的因素
 * @param contentMustRecord 内容采样层的补充录制条件（如内容滚动、流式输出进行中）
 * @param headerTopPadding 标题栏与 [header] 之间的竖向间距（0 = 紧贴），调它不影响内容让位
 * @param isAlwaysExpanded 打开即满高：高度不再随内容变化，只能下拉关闭
 * @param content 内容区域
 */
@Composable
fun BlurBottomSheet(
    show: Boolean,
    title: String,
    dimBackground: Boolean = false,
    sheetBackgroundColor: Color? = null,
    sheetMaxWidth: Dp = Dp.Unspecified,
    onDismissRequest: () -> Unit,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    /** 标题栏下方的常驻内容，不随内容滚动；玻璃组件在这里采样才不会采到自己。 */
    header: (@Composable () -> Unit)? = null,
    /** 标题栏与 [header] 的竖向间距：调它会改变 header 的位置，调用方算内容让位时要一并加上 */
    headerTopPadding: Dp = 0.dp,
    /** 打开即满高：高度不再随内容多少变化（内容切换时不会改高度），只能下拉关闭 */
    isAlwaysExpanded: Boolean = false,
    onSheetContentBackdropCreated: ((GlassBackdrop?) -> Unit)? = null,
    liquidGlassBackdrop: GlassBackdrop? = LocalOverlayDialogBackdrop.current,
    contentRecordKey: Any? = null,
    contentMustRecord: (() -> Boolean)? = null,
    content: @Composable () -> Unit,
) {
    val visibleState = remember { mutableStateOf(show) }
    // 显示时立即可见，隐藏时等退出动画播完再移除。
    LaunchedEffect(show) {
        if (show) {
            visibleState.value = true
        }
    }

    DialogLayout(
        visible = visibleState.value,
        renderInRootScaffold = true,
    ) {
        BlurBottomSheetContent(
            show = show,
            visibleState = visibleState,
            title = title,
            dimBackground = dimBackground,
            sheetBackgroundColor = sheetBackgroundColor,
            onDismissRequest = onDismissRequest,
            startAction = startAction,
            endAction = endAction,
            header = header,
            headerTopPadding = headerTopPadding,
            isAlwaysExpanded = isAlwaysExpanded,
            onSheetContentBackdropCreated = onSheetContentBackdropCreated,
            liquidGlassBackdrop = liquidGlassBackdrop,
            sheetMaxWidth = sheetMaxWidth,
            contentRecordKey = contentRecordKey,
            contentMustRecord = contentMustRecord,
            content = content,
        )
    }
}

@Composable
private fun BlurBottomSheetContent(
    show: Boolean,
    visibleState: MutableState<Boolean>,
    title: String,
    dimBackground: Boolean = false,
    sheetBackgroundColor: Color? = null,
    sheetMaxWidth: Dp = Dp.Unspecified,
    onDismissRequest: () -> Unit,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    headerTopPadding: Dp = 0.dp,
    isAlwaysExpanded: Boolean = false,
    onSheetContentBackdropCreated: ((GlassBackdrop?) -> Unit)? = null,
    liquidGlassBackdrop: GlassBackdrop? = null,
    contentRecordKey: Any? = null,
    contentMustRecord: (() -> Boolean)? = null,
    content: @Composable () -> Unit,
) {
    val animationProgress = remember { Animatable(0f) }
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val sheetHeightPx = remember { mutableIntStateOf(0) }
    val imeInsets = WindowInsets.ime
    val backState = rememberBlurBottomSheetBackState()
    val backProgress = remember { Animatable(0f) }
    val detentState = remember { BlurBottomSheetDetentState() }
    detentState.alwaysExpanded = isAlwaysExpanded
    val isDetentExpanded by remember(detentState) {
        derivedStateOf { detentState.expansionFraction > 0.001f }
    }
    LaunchedEffect(detentState) {
        detentState.observeNaturalHeightAndSync()
    }

    val isDark = NexioTheme.isDark
    val sheetBgColor = sheetBackgroundColor ?: if (NexioTheme.isDynamicColor) {
        NexioTheme.colorScheme.surfaceContainer
    } else if (isDark) {
        Color(0xFF1E1E1E)
    } else {
        Color(0xFFF2F2F2)
    }
    val sheetSurfaceBackdrop = if (sheetBackgroundColor != null) null else liquidGlassBackdrop
    val glassSheet = sheetGlassActive(sheetSurfaceBackdrop)
    val dismissThresholdPx = with(density) { 150.dp.toPx() }
    val velocityThresholdPx = with(density) { 800.dp.toPx() }

    // 圆角固定，不跟随屏幕物理圆角。
    val sheetShape = remember { ContinuousRoundedRectangle(36.dp) }
    val windowWidth = with(density) { windowInfo.containerSize.width.toDp() }
    val horizontalGap = if (sheetMaxWidth != Dp.Unspecified) {
        ((windowWidth - minOf(sheetMaxWidth, windowWidth)) / 2).coerceAtLeast(0.dp)
    } else {
        0.dp
    }

    /** 把返回手势已经拉下的距离并回展开进度：可见位置不变，后续动画从并入后的进度接着走。 */
    suspend fun foldBackProgress() {
        val height = sheetHeightPx.intValue.toFloat()
        val base = if (height > 0f) height else with(density) {
            windowInfo.containerSize.height.toFloat()
        }
        val dragged = backProgress.value
        if (dragged > 0f && base > 0f) {
            animationProgress.snapTo(
                (animationProgress.value - dragged * height / base).coerceIn(0f, 1f)
            )
            backProgress.snapTo(0f)
        }
    }

    // 显示 / 隐藏动画同时驱动位移与遮罩透明度。
    LaunchedEffect(show) {
        if (show) {
            detentState.reset()
            if (isAlwaysExpanded) detentState.setInitialExpansion(1f)
            animationProgress.animateTo(
                targetValue = 1f,
                animationSpec = SheetOpenSpec,
            )
        } else {
            animationProgress.animateTo(
                targetValue = 0f,
                animationSpec = resumeTweenBack(animationProgress.value, 320, SheetCloseEasing),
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

    // 回调身份不稳定，不能作为手势协程的 key。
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(dimModifier)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnDismissRequest() })
            },
    ) {
        val windowHeightPx = with(density) { windowInfo.containerSize.height.toFloat() }
        val sheetModifier = Modifier
            .graphicsLayer {
                val progress = animationProgress.value
                val currentHeight = sheetHeightPx.intValue.toFloat()
                val baseOffset = if (currentHeight > 0) currentHeight else windowHeightPx
                translationY = baseOffset * (1f - progress) +
                    backProgress.value * currentHeight +
                    detentState.dismissOffsetPx
            }
            // 水平系统栏避让加在外壳上，让整张卡片一起内缩。
            .then(
                if (sheetMaxWidth == Dp.Unspecified) {
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                } else {
                    Modifier
                },
            )

        // 卡片整体下移：全屏态时上沿落在状态栏下方，半屏态靠这段位移把底边溢出屏幕。
        val sheetOffsetDpValue = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 5.dp

        Box(
            modifier = sheetModifier
                .offset(y = sheetOffsetDpValue)
                .align(Alignment.BottomCenter)
                .then(
                    if (sheetMaxWidth != Dp.Unspecified) {
                        Modifier.width(sheetMaxWidth).fillMaxWidth()
                    } else {
                        Modifier.fillMaxWidth()
                    },
                )
                .heightIn(max = with(density) { windowInfo.containerSize.height.toDp() })
                .blurBottomSheetDetentHeight(detentState)
                .onGloballyPositioned { coordinates ->
                    if (imeInsets.getBottom(density) == 0) {
                        val newHeight = coordinates.size.height
                        if (sheetHeightPx.intValue != newHeight) {
                            sheetHeightPx.intValue = newHeight
                        }
                    }
                }
                .imePadding()
                .clip(sheetShape)
                .then(if (glassSheet) Modifier else Modifier.background(sheetBgColor))
                //.sheetRimHighlight(isDark, 36.dp)
                .consumeWindowInsets(PaddingValues(horizontal = horizontalGap))
                .pointerInput(Unit) {
                    // 消费空白处点击，防止穿透到背景层触发关闭。
                    detectTapGestures(onTap = {})
                }
                .semantics {
                    onClick(label = "关闭") {
                        onDismissRequest()
                        true
                    }
                },
            content = {
                // 弹窗自己的边缘状态：内容真滚到标题栏下面才亮材质，回弹也算。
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

                // 进入动画早期挂载采样层，避开动画结束后才编译带来的卡顿。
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
                                velocityThresholdPx = velocityThresholdPx,
                                dismissThresholdPx = dismissThresholdPx,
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
                            ),
                    ) {
                        content()
                    }

                    BlurBottomSheetHeader(
                        title = title,
                        sheetBgColor = sheetBgColor,
                        titleBarHeight = 76.dp,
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
