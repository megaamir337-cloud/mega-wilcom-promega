package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.EmbroideryObject
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.StitchParams
import com.example.model.StitchType
import com.example.model.TatamiPattern
import com.example.model.ThreadColor
import com.example.model.UnderlayType
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Wilcom Auto-Digitize / Smart Design engine:
 * Quantizes an uploaded raster image into nearest thread palette colors,
 * extracts stitched horizontal contour bands, and emits Tatami EmbroideryObjects.
 */
object AutoDigitizer {

    fun autoDigitizeBitmap(
        bitmap: Bitmap,
        palette: List<ThreadColor>,
        targetWidthMm: Float = 90f,
        maxColors: Int = 5
    ): List<EmbroideryObject> {
        val gridW = 56
        val aspect = bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)
        val gridH = (gridW * aspect).toInt().coerceIn(20, 64)
        val scaled = Bitmap.createScaledBitmap(bitmap, gridW, gridH, true)

        val cellMmX = targetWidthMm / gridW
        val cellMmY = (targetWidthMm * aspect) / gridH
        val halfW = targetWidthMm * 0.5f
        val halfH = (targetWidthMm * aspect) * 0.5f

        val assigned = Array(gridH) { IntArray(gridW) { -1 } }
        val colorCounts = mutableMapOf<Int, Int>()

        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                val px = scaled.getPixel(x, y)
                val alpha = Color.alpha(px)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                // Skip transparent or near-pure-white background
                if (alpha < 100 || (r > 240 && g > 240 && b > 240)) continue
                val nearest = nearestPaletteIndex(r, g, b, palette)
                assigned[y][x] = nearest
                colorCounts[nearest] = (colorCounts[nearest] ?: 0) + 1
            }
        }

        val topColors = colorCounts.entries
            .sortedByDescending { it.value }
            .take(maxColors)
            .map { it.key }
            .toSet()

        val objects = mutableListOf<EmbroideryObject>()
        var objIdx = 1

        for (colorIdx in topColors) {
            // Merge adjacent horizontal runs per row into clean stitched bands
            val visited = Array(gridH) { BooleanArray(gridW) }
            for (y in 0 until gridH) {
                var x = 0
                while (x < gridW) {
                    if (assigned[y][x] == colorIdx && !visited[y][x]) {
                        var xEnd = x
                        while (xEnd + 1 < gridW && assigned[y][xEnd + 1] == colorIdx && !visited[y][xEnd + 1]) {
                            xEnd++
                        }
                        // Extend vertically if matching span exists
                        var yEnd = y
                        while (yEnd + 1 < gridH) {
                            var matchAll = true
                            for (cx in x..xEnd) {
                                if (assigned[yEnd + 1][cx] != colorIdx || visited[yEnd + 1][cx]) {
                                    matchAll = false
                                    break
                                }
                            }
                            if (matchAll) yEnd++ else break
                        }
                        for (cy in y..yEnd) {
                            for (cx in x..xEnd) visited[cy][cx] = true
                        }
                        val area = (xEnd - x + 1) * (yEnd - y + 1)
                        if (area >= 2) {
                            val left = x * cellMmX - halfW
                            val right = (xEnd + 1) * cellMmX - halfW
                            val top = y * cellMmY - halfH
                            val bottom = (yEnd + 1) * cellMmY - halfH
                            val rect = StitchEngine.createRectangle(left, top, right, bottom)
                            val obj = StitchEngine.regenerate(
                                EmbroideryObject(
                                    id = UUID.randomUUID().toString(),
                                    name = "Auto Region ${objIdx++}",
                                    toolLabel = "Auto-Digitize",
                                    colorIndex = colorIdx,
                                    geometry = ObjectGeometry.ClosedShape(rect),
                                    params = StitchParams(
                                        stitchType = StitchType.CHENILLE_MOSS,
                                        stitchSpacingMm = 1.05f,
                                        stitchLengthMm = 2.4f,
                                        stitchAngleDeg = 45f,
                                        tatamiPattern = TatamiPattern.STANDARD,
                                        underlay1 = UnderlayType.EDGE_RUN
                                    )
                                )
                            )
                            objects.add(obj)
                        }
                        x = xEnd + 1
                    } else {
                        x++
                    }
                }
            }
        }
        return objects
    }

    private fun nearestPaletteIndex(r: Int, g: Int, b: Int, palette: List<ThreadColor>): Int {
        var bestIdx = 0
        var bestDist = Int.MAX_VALUE
        for (t in palette) {
            val tr = ((t.argb shr 16) and 0xFF).toInt()
            val tg = ((t.argb shr 8) and 0xFF).toInt()
            val tb = (t.argb and 0xFF).toInt()
            val dist = (r - tr) * (r - tr) + (g - tg) * (g - tg) + (b - tb) * (b - tb)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = t.index
            }
        }
        return bestIdx
    }
}
