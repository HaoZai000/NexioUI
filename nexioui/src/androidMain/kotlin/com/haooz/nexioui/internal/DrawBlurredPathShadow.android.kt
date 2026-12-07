package com.haooz.nexioui.internal

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

actual fun DrawScope.drawBlurredPathShadow(
    path: Path,
    color: Color,
    blurRadius: Float,
    outer: Boolean,
) {
    val paint = Paint().apply {
        this.color = color.toArgb()
        maskFilter = BlurMaskFilter(
            blurRadius,
            if (outer) BlurMaskFilter.Blur.OUTER else BlurMaskFilter.Blur.NORMAL,
        )
    }
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawPath(path.asAndroidPath(), paint)
    }
}
