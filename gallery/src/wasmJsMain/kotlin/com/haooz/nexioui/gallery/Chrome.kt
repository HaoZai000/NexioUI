package com.haooz.nexioui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.nexioui.button.FlatTextButton
import com.haooz.nexioui.material.NexioMaterialLevel
import com.haooz.nexioui.segmentedcontrol.SegmentedControl
import com.haooz.nexioui.switch.Switch
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.shape.continuousSurface

@Composable
internal fun Hero(
    dark: Boolean,
    onDarkChange: (Boolean) -> Unit,
    level: NexioMaterialLevel,
    onLevelChange: (NexioMaterialLevel) -> Unit,
    backdrop: GlassBackdrop,
) {
    val cs = NexioTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NexioText(
                "NexioUI",
                style = NexioTheme.textStyles.title1.copy(
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(Modifier.width(12.dp))
            Pill("0.1.10", cs.primary, cs.primary.copy(alpha = 0.14f))
        }
        Spacer(Modifier.height(10.dp))
        NexioText(
            "Compose Multiplatform 控件库 · 柔光玻璃 · G2 连续圆角",
            style = NexioTheme.textStyles.paragraph,
            color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        NexioText(
            "这一页没有一张截图，也不是 CSS 复刻：每个控件都是 nexioui 的 wasmJs 制品，" +
                "由 Compose 在浏览器里现场绘制。改库、重新构建，刷新这一页就是新样子。",
            style = NexioTheme.textStyles.footnote1,
            color = cs.onSurfaceVariantSummary,
        )

        Spacer(Modifier.height(16.dp))
        Chips(
            listOf(
                "Android / Desktop / iOS / Web 同一套 API",
                "圆角一律 SoftGlass G2",
                "统一 COUI 按压光照",
                "采样层驱动玻璃",
            ),
        )

        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            NexioText("材质", style = NexioTheme.textStyles.footnote1, modifier = Modifier.width(40.dp))
            SegmentedControl(
                options = remember { listOf("柔光", "液态", "磨砂", "无") },
                selectedIndex = level.ordinal,
                onSelect = { onLevelChange(NexioMaterialLevel.entries[it]) },
                backdrop = backdrop,
                modifier = Modifier.width(268.dp),
            )
            Spacer(Modifier.width(20.dp))
            NexioText("深色", style = NexioTheme.textStyles.footnote1)
            Spacer(Modifier.width(8.dp))
            Switch(checked = dark, onCheckedChange = onDarkChange)
        }

        Spacer(Modifier.height(20.dp))
        CodeBlock(
            """
            NexioTheme(isDark = true) {
                val backdrop = rememberLayerBackdrop()
                Scaffold(modifier = Modifier.layerBackdrop(backdrop)) { padding ->
                    TextButton("开始导入", onClick = {}, backdrop = backdrop)
                }
            }
            """.trimIndent(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(items: List<String>) {
    val cs = NexioTheme.colorScheme
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { text ->
            Pill(text, cs.onSurfaceVariant, cs.surfaceVariant.copy(alpha = 0.5f))
        }
    }
}

@Composable
internal fun Pill(text: String, color: Color, background: Color) {
    Box(
        Modifier
            .continuousSurface(background, 9.dp)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        NexioText(text, style = NexioTheme.textStyles.footnote2, color = color)
    }
}

@Composable
internal fun CodeBlock(code: String) {
    val cs = NexioTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .continuousSurface(
                color = cs.surfaceVariant.copy(alpha = if (NexioTheme.isDark) 0.4f else 0.55f),
                cornerRadius = 16.dp,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        NexioText(
            "Kotlin",
            style = NexioTheme.textStyles.footnote2,
            color = cs.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = code,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = cs.onSurfaceVariant,
            ),
        )
    }
}

@Composable
internal fun SectionBlock(index: Int, section: GallerySection, backdrop: GlassBackdrop) {
    val cs = NexioTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = if (index == 1) 26.dp else 42.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .continuousSurface(cs.primary.copy(alpha = 0.14f), 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                NexioText(
                    index.toString().padStart(2, '0'),
                    style = NexioTheme.textStyles.footnote2,
                    color = cs.primary,
                )
            }
            Spacer(Modifier.width(10.dp))
            NexioText(
                section.title,
                style = NexioTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        Spacer(Modifier.height(8.dp))
        NexioText(
            section.subtitle,
            style = NexioTheme.textStyles.footnote1,
            color = cs.onSurfaceVariantSummary,
            modifier = Modifier.padding(start = 38.dp),
        )
        Spacer(Modifier.height(18.dp))
        section.content(backdrop)
    }
}

/** 深色下用 surfaceVariant、浅色下用 surface，作为展位 / 面板的底色。 */
@Composable
internal fun panelColor(alpha: Float = 1f): Color {
    val cs = NexioTheme.colorScheme
    return if (NexioTheme.isDark) {
        cs.surfaceVariant.copy(alpha = alpha)
    } else {
        cs.surface.copy(alpha = alpha)
    }
}

/** 展位里的卡片底色：深色比面板再亮一档，浅色仍是白。 */
@Composable
internal fun cardColor(): Color {
    val cs = NexioTheme.colorScheme
    return if (NexioTheme.isDark) cs.surfaceContainer else Color.White
}

/** 一个组件展位：标题 + 包名 + 演示 + 一句用法说明。 */
@Composable
internal fun Specimen(
    title: String,
    api: String,
    desc: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = NexioTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .continuousSurface(
                color = panelColor(if (NexioTheme.isDark) 0.55f else 0.85f),
                cornerRadius = 18.dp,
            )
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NexioText(
                title,
                style = NexioTheme.textStyles.headline2.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.weight(1f),
            )
            NexioText(
                api,
                style = NexioTheme.textStyles.footnote2,
                color = cs.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(16.dp))
        content()
        if (desc != null) {
            Spacer(Modifier.height(14.dp))
            NexioText(
                desc,
                style = NexioTheme.textStyles.footnote1,
                color = cs.onSurfaceVariantSummary,
            )
        }
    }
}

/** 宽屏两列、窄屏一列。 */
@Composable
internal fun SpecimenRow(
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 620.dp) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(Modifier.weight(1f)) { left() }
                Box(Modifier.weight(1f)) { right() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                left()
                right()
            }
        }
    }
}

@Composable
internal fun Footer() {
    val cs = NexioTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(top = 44.dp)) {
        NexioText(
            "由 nexioui + softglass 的 wasmJs 目标直接绘制 · Apache-2.0",
            style = NexioTheme.textStyles.footnote1,
            color = cs.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkPill("GitHub", "https://github.com/HaoZai000/NexioUI", uriHandler)
            LinkPill("README", "https://github.com/HaoZai000/NexioUI/blob/main/README.md", uriHandler)
            LinkPill("AGENT.md", "https://github.com/HaoZai000/NexioUI/blob/main/AGENT.md", uriHandler)
        }
    }
}

@Composable
private fun LinkPill(label: String, url: String, uriHandler: androidx.compose.ui.platform.UriHandler) {
    FlatTextButton(
        text = label,
        onClick = { runCatching { uriHandler.openUri(url) } },
        colors = com.haooz.nexioui.button.ButtonDefaults.textButtonColors(),
    )
}
