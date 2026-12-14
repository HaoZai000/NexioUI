package com.haooz.nexioui.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.material.NexioMaterialLevel
import com.haooz.nexioui.scaffold.Scaffold
import com.haooz.nexioui.segmentedcontrol.SegmentedControl
import com.haooz.nexioui.switch.Switch
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import com.haooz.softglass.shape.continuousSurface
import kotlinx.coroutines.launch

/** 侧栏与正文的分段标题。 */
internal data class GallerySection(
    val navLabel: String,
    val title: String,
    val subtitle: String,
    val content: @Composable (GlassBackdrop) -> Unit,
)

@Composable
fun GalleryApp() {
    var dark by remember { mutableStateOf(true) }
    var level by remember { mutableStateOf(NexioMaterialLevel.Soft) }

    NexioTheme(isDark = dark) {
        SideEffect { NexioMaterial.level = level }

        val backdrop = rememberLayerBackdrop()
        val sections = gallerySections()
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val activeIndex by remember(listState, sections) {
            derivedStateOf {
                (listState.firstVisibleItemIndex - 1).coerceIn(0, sections.lastIndex.coerceAtLeast(0))
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 980.dp
            val sheetWidth = if (wide) minOf(maxWidth - 72.dp, 1280.dp) else maxWidth
            val hInset = (maxWidth - sheetWidth) / 2
            val vInset = if (wide) 28.dp else 0.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    // 录制层：墙纸 + 纸张都在这一层。玻璃控件必须画在它之外，
                    // 否则会采到自己（§2.5.2 的铁律）。
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .layerBackdrop(backdrop)
                    ) {
                        drawPaper(
                            dark = dark,
                            sheetWidth = sheetWidth,
                            hInset = hInset,
                            vInset = vInset,
                            cornerRadius = if (wide) 30.dp else 0.dp,
                        )
                    }

                    Row(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = hInset, vertical = vInset),
                    ) {
                        if (wide) {
                            Rail(
                                navLabels = sections.map { it.navLabel },
                                activeIndex = activeIndex,
                                onJump = { index -> scope.launch { listState.animateScrollToItem(index + 1) } },
                                backdrop = backdrop,
                            )
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(horizontal = if (wide) 8.dp else 16.dp),
                            contentPadding = PaddingValues(
                                top = if (wide) 28.dp else 20.dp,
                                bottom = 56.dp,
                            ),
                        ) {
                            item {
                                Hero(
                                    dark = dark,
                                    onDarkChange = { dark = it },
                                    level = level,
                                    onLevelChange = { level = it },
                                    backdrop = backdrop,
                                )
                            }
                            itemsIndexed(sections) { index, section ->
                                SectionBlock(index + 1, section, backdrop)
                            }
                            item { Footer() }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 墙纸 + 居中的纸张。都画在录制层里，玻璃采样才有东西可采。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPaper(
    dark: Boolean,
    sheetWidth: Dp,
    hInset: Dp,
    vInset: Dp,
    cornerRadius: Dp,
) {
    val w = sheetWidth.toPx()
    val left = hInset.toPx()
    val top = vInset.toPx()
    val h = (size.height - top * 2).coerceAtLeast(1f)

    // 墙纸：深色是夜蓝底 + 三团光，浅色是雾白底 + 淡彩。
    val base = if (dark) {
        listOf(Color(0xFF0A0C12), Color(0xFF10131C), Color(0xFF0B0E15))
    } else {
        listOf(Color(0xFFEDF1F7), Color(0xFFF7F4FB), Color(0xFFEDF1F7))
    }
    drawRect(
        Brush.linearGradient(base, start = Offset.Zero, end = Offset(size.width, size.height)),
    )

    val blobs = if (dark) {
        listOf(
            Triple(Offset(size.width * 0.18f, size.height * 0.15f), size.width * 0.42f, Color(0x5C7C6BFF)),
            Triple(Offset(size.width * 0.86f, size.height * 0.28f), size.width * 0.34f, Color(0x4A38BDF8)),
            Triple(Offset(size.width * 0.52f, size.height * 0.88f), size.width * 0.46f, Color(0x3DC084FC)),
        )
    } else {
        listOf(
            Triple(Offset(size.width * 0.18f, size.height * 0.15f), size.width * 0.42f, Color(0x4A8B7BFF)),
            Triple(Offset(size.width * 0.86f, size.height * 0.28f), size.width * 0.34f, Color(0x4028B0F0)),
            Triple(Offset(size.width * 0.52f, size.height * 0.88f), size.width * 0.46f, Color(0x33B07BF5)),
        )
    }
    blobs.forEach { (center, radius, color) ->
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color, color.copy(alpha = 0f)),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }

    // 点阵：给玻璃一点高频纹理，折射才看得出来。
    val dot = if (dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.05f)
    val step = 26f
    var y = 0f
    while (y < size.height) {
        var x = 0f
        while (x < size.width) {
            drawCircle(dot, radius = 1.1f, center = Offset(x, y))
            x += step
        }
        y += step
    }

    // 纸张：G2 连续圆角，不用 drawRoundRect。
    val outline = ContinuousRoundedRectangle(cornerRadius).createOutline(
        size = Size(w, h),
        layoutDirection = layoutDirection,
        density = this,
    )
    // 半径传 0 时 ContinuousRoundedRectangle 给的是 Outline.Rectangle，不能无脑转 Generic。
    val path = when (outline) {
        is Outline.Generic -> outline.path
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
    }
    drawPath(
        path = path,
        color = Color.Black.copy(alpha = if (dark) 0.38f else 0.14f),
        style = Stroke(width = 18.dp.toPx()),
    )
    val paper = if (dark) Color(0xFF1A1D28).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.9f)
    drawPath(path, paper)
    drawPath(
        path,
        color = if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f),
        style = Stroke(width = 1.dp.toPx()),
    )
    // 纸张里再压一层顶部光，避免整块死黑。
    drawPath(
        path,
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = if (dark) 0.06f else 0.0f), Color.Transparent),
            startY = top,
            endY = top + h * 0.4f,
        ),
    )
}

@Composable
private fun Rail(
    navLabels: List<String>,
    activeIndex: Int,
    onJump: (Int) -> Unit,
    backdrop: GlassBackdrop,
) {
    Column(
        Modifier
            .width(222.dp)
            .fillMaxHeight()
            .padding(start = 28.dp, end = 10.dp, top = 30.dp, bottom = 24.dp),
    ) {
        NexioText(
            "NexioUI",
            style = NexioTheme.textStyles.title4.copy(fontWeight = FontWeight.SemiBold),
        )
        NexioText(
            "组件画廊 · v0.1.10",
            style = NexioTheme.textStyles.footnote2,
            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
        )

        Spacer(Modifier.height(22.dp))
        navLabels.forEachIndexed { index, label ->
            RailItem(
                label = label,
                active = index == activeIndex,
                onClick = { onJump(index) },
            )
            Spacer(Modifier.height(2.dp))
        }

        Spacer(Modifier.height(18.dp))
        NexioText(
            "材质档与深浅色在页首切换，" +
                "切换后这一页的玻璃、圆角、文字色会立刻跟着变。",
            style = NexioTheme.textStyles.footnote2,
            color = NexioTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun RailItem(label: String, active: Boolean, onClick: () -> Unit) {
    val colorScheme = NexioTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .continuousSurface(
                color = if (active) colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                cornerRadius = 11.dp,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        NexioText(
            label,
            style = NexioTheme.textStyles.footnote1.copy(
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            ),
            color = if (active) colorScheme.primary else colorScheme.onSurfaceVariant,
        )
    }
}
