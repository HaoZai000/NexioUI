package com.haooz.nexioui.blurbottomsheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import com.haooz.softglass.shape.G2CornerField
import com.haooz.softglass.shape.G2CornerGeometry
import androidx.compose.ui.geometry.Size
import org.jetbrains.skia.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 描边必须贴在真实 G2 轮廓上。
 *
 * 离屏渲染后逐列找最外侧的高光像素，再与该列的角部距离场零等值线比对：
 * 用圆弧近似时肩部会漏出 1px 以上的缝，本测试就是那条缝的哨兵。
 */
class SheetRimRenderTest {

    private val canvasW = 400
    private val canvasH = 320
    private val inset = 40
    private val radius = 60f

    private fun render(): Pair<Bitmap, G2CornerGeometry> {
        val sheetW = (canvasW - 2 * inset).toFloat()
        val sheetH = (canvasH - 2 * inset).toFloat()
        val scene = ImageComposeScene(width = canvasW, height = canvasH, density = Density(1f)) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                Box(
                    modifier = Modifier
                        .offset(inset.dp, inset.dp)
                        .size(sheetW.dp, sheetH.dp)
                        .clip(ContinuousRoundedRectangle(radius.dp))
                        .background(Color.Black)
                        .sheetRimHighlight(isDark = true, cornerRadius = radius.dp),
                )
            }
        }
        val bitmap = Bitmap.makeFromImage(scene.render())
        scene.close()
        return bitmap to G2CornerField.of(radius, Size(sheetW, sheetH))
    }

    /** 白高光叠在纯黑上，亮度即描边的 alpha。 */
    private fun luminance(bitmap: Bitmap, x: Int, y: Int): Int =
        (bitmap.getColor(x, y) shr 16) and 0xFF

    /** 逐列取最外侧被点亮的像素，换算成角部局部系后应落在零等值线上。 */
    @Test
    fun ridgeSitsOnG2Outline() {
        val (bitmap, geometry) = render()
        val sheetRight = inset + (canvasW - 2 * inset)
        var worst = 0.0
        var sampled = 0
        for (x in inset + (canvasW - 2 * inset) / 2 until sheetRight - 1) {
            var ridgeY = -1
            for (y in inset until canvasH - inset) {
                if (luminance(bitmap, x, y) > 8) {
                    ridgeY = y
                    break
                }
            }
            if (ridgeY < 0) continue
            val a = (sheetRight - x).toDouble() + 0.5
            val b = (ridgeY - inset).toDouble() + 0.5
            if (b > geometry.extentV + 1.0) continue
            val d = geometry.distance(a, b)
            worst = max(worst, abs(d))
            sampled++
        }
        assertTrue(sampled > 20, "有效采样列太少：$sampled")
        assertTrue(worst < 1.5, "高光脊线偏离 G2 轮廓 ${worst}px（采样 $sampled 列）")
    }

    /** 角部不能出现「高光在、轮廓却在更外面」的空档：亮度必须一路顶到被裁掉的边界。 */
    @Test
    fun noTransparentGapInsideCorner() {
        val (bitmap, geometry) = render()
        val sheetRight = inset + (canvasW - 2 * inset)
        var worstGap = 0.0
        for (x in sheetRight - radius.toInt() downTo sheetRight - geometry.extentH.toInt()) {
            var ridgeY = -1
            for (y in inset until canvasH - inset) {
                if (luminance(bitmap, x, y) > 8) {
                    ridgeY = y
                    break
                }
            }
            if (ridgeY < 0) continue
            val a = (sheetRight - x).toDouble() + 0.5
            val b = (ridgeY - inset).toDouble() + 0.5
            // 该列轮廓上半部分的真实位置：区域内侧是 distance < 0，向外穿出即为轮廓。
            var lo = 0.0
            var hi = geometry.extentV
            repeat(40) {
                val mid = (lo + hi) * 0.5
                if (geometry.distance(a, mid) < 0.0) hi = mid else lo = mid
            }
            worstGap = max(worstGap, abs(b - hi))
        }
        // 1px 像素量化 + 掠射角：理论上限就在 1.5px 附近。
        assertTrue(worstGap < 1.5, "角部高光与轮廓之间漏光 ${worstGap}px")
    }
}
