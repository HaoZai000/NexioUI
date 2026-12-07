package com.haooz.nexioui.internal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toArgb
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint as SkiaPaint

actual fun DrawScope.drawBlurredPathShadow(
    path: Path,
    color: Color,
    blurRadius: Float,
    outer: Boolean,
) {
    val paint = SkiaPaint().apply {
        this.color = color.toArgb()
        maskFilter = MaskFilter.makeBlur(
            if (outer) FilterBlurMode.OUTER else FilterBlurMode.NORMAL,
            blurRadius,
        )
    }
    drawContext.canvas.skiaCanvas.drawPath(path.asSkiaPath(), paint)
}
