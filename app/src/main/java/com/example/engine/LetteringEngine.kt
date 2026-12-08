package com.example.engine

import com.example.model.LetteringCurve
import com.example.model.LetteringFontStyle
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.StitchKind
import com.example.model.StitchParams
import com.example.model.StitchPoint
import com.example.model.StitchType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

object LetteringEngine {

    // Normalized glyph strokes in [0..1] x [0..1] (x: 0 left -> 1 right, y: 0 top -> 1 bottom)
    private val glyphs: Map<Char, List<List<Pair<Float, Float>>>> = mapOf(
        'A' to listOf(listOf(0.05f to 1f, 0.5f to 0f, 0.95f to 1f), listOf(0.22f to 0.65f, 0.78f to 0.65f)),
        'B' to listOf(listOf(0.1f to 0f, 0.1f to 1f), listOf(0.1f to 0f, 0.75f to 0f, 0.9f to 0.15f, 0.9f to 0.35f, 0.75f to 0.48f, 0.1f to 0.48f), listOf(0.75f to 0.48f, 0.92f to 0.62f, 0.92f to 0.85f, 0.75f to 1f, 0.1f to 1f)),
        'C' to listOf(listOf(0.9f to 0.18f, 0.72f to 0f, 0.3f to 0f, 0.1f to 0.2f, 0.1f to 0.8f, 0.3f to 1f, 0.72f to 1f, 0.9f to 0.82f)),
        'D' to listOf(listOf(0.1f to 0f, 0.1f to 1f, 0.65f to 1f, 0.9f to 0.78f, 0.9f to 0.22f, 0.65f to 0f, 0.1f to 0f)),
        'E' to listOf(listOf(0.9f to 0f, 0.1f to 0f, 0.1f to 1f, 0.9f to 1f), listOf(0.1f to 0.48f, 0.75f to 0.48f)),
        'F' to listOf(listOf(0.9f to 0f, 0.1f to 0f, 0.1f to 1f), listOf(0.1f to 0.48f, 0.72f to 0.48f)),
        'G' to listOf(listOf(0.88f to 0.18f, 0.7f to 0f, 0.3f to 0f, 0.1f to 0.2f, 0.1f to 0.8f, 0.3f to 1f, 0.75f to 1f, 0.9f to 0.82f, 0.9f to 0.55f, 0.55f to 0.55f)),
        'H' to listOf(listOf(0.12f to 0f, 0.12f to 1f), listOf(0.88f to 0f, 0.88f to 1f), listOf(0.12f to 0.5f, 0.88f to 0.5f)),
        'I' to listOf(listOf(0.25f to 0f, 0.75f to 0f), listOf(0.5f to 0f, 0.5f to 1f), listOf(0.25f to 1f, 0.75f to 1f)),
        'J' to listOf(listOf(0.82f to 0f, 0.82f to 0.78f, 0.62f to 1f, 0.32f to 1f, 0.14f to 0.82f)),
        'K' to listOf(listOf(0.12f to 0f, 0.12f to 1f), listOf(0.88f to 0f, 0.12f to 0.55f), listOf(0.32f to 0.42f, 0.9f to 1f)),
        'L' to listOf(listOf(0.15f to 0f, 0.15f to 1f, 0.88f to 1f)),
        'M' to listOf(listOf(0.08f to 1f, 0.08f to 0f, 0.5f to 0.58f, 0.92f to 0f, 0.92f to 1f)),
        'N' to listOf(listOf(0.12f to 1f, 0.12f to 0f, 0.88f to 1f, 0.88f to 0f)),
        'O' to listOf(listOf(0.5f to 0f, 0.82f to 0.12f, 0.92f to 0.5f, 0.82f to 0.88f, 0.5f to 1f, 0.18f to 0.88f, 0.08f to 0.5f, 0.18f to 0.12f, 0.5f to 0f)),
        'P' to listOf(listOf(0.12f to 1f, 0.12f to 0f, 0.72f to 0f, 0.9f to 0.15f, 0.9f to 0.38f, 0.72f to 0.52f, 0.12f to 0.52f)),
        'Q' to listOf(listOf(0.5f to 0f, 0.84f to 0.15f, 0.92f to 0.5f, 0.84f to 0.85f, 0.5f to 1f, 0.16f to 0.85f, 0.08f to 0.5f, 0.16f to 0.15f, 0.5f to 0f), listOf(0.6f to 0.72f, 0.95f to 1.05f)),
        'R' to listOf(listOf(0.12f to 1f, 0.12f to 0f, 0.72f to 0f, 0.9f to 0.15f, 0.9f to 0.38f, 0.72f to 0.5f, 0.12f to 0.5f), listOf(0.55f to 0.5f, 0.9f to 1f)),
        'S' to listOf(listOf(0.88f to 0.16f, 0.7f to 0f, 0.28f to 0f, 0.12f to 0.16f, 0.12f to 0.36f, 0.3f to 0.48f, 0.7f to 0.54f, 0.88f to 0.68f, 0.88f to 0.86f, 0.7f to 1f, 0.28f to 1f, 0.1f to 0.84f)),
        'T' to listOf(listOf(0.05f to 0f, 0.95f to 0f), listOf(0.5f to 0f, 0.5f to 1f)),
        'U' to listOf(listOf(0.12f to 0f, 0.12f to 0.78f, 0.32f to 1f, 0.68f to 1f, 0.88f to 0.78f, 0.88f to 0f)),
        'V' to listOf(listOf(0.08f to 0f, 0.5f to 1f, 0.92f to 0f)),
        'W' to listOf(listOf(0.05f to 0f, 0.28f to 1f, 0.5f to 0.38f, 0.72f to 1f, 0.95f to 0f)),
        'X' to listOf(listOf(0.1f to 0f, 0.9f to 1f), listOf(0.9f to 0f, 0.1f to 1f)),
        'Y' to listOf(listOf(0.1f to 0f, 0.5f to 0.52f, 0.9f to 0f), listOf(0.5f to 0.52f, 0.5f to 1f)),
        'Z' to listOf(listOf(0.1f to 0f, 0.9f to 0f, 0.1f to 1f, 0.9f to 1f)),
        '0' to listOf(listOf(0.5f to 0f, 0.82f to 0.15f, 0.88f to 0.5f, 0.82f to 0.85f, 0.5f to 1f, 0.18f to 0.85f, 0.12f to 0.5f, 0.18f to 0.15f, 0.5f to 0f), listOf(0.2f to 0.8f, 0.8f to 0.2f)),
        '1' to listOf(listOf(0.28f to 0.2f, 0.52f to 0f, 0.52f to 1f), listOf(0.25f to 1f, 0.8f to 1f)),
        '2' to listOf(listOf(0.12f to 0.2f, 0.32f to 0f, 0.72f to 0f, 0.88f to 0.18f, 0.88f to 0.38f, 0.12f to 1f, 0.9f to 1f)),
        '3' to listOf(listOf(0.15f to 0.12f, 0.35f to 0f, 0.75f to 0f, 0.88f to 0.2f, 0.75f to 0.46f, 0.42f to 0.46f), listOf(0.75f to 0.46f, 0.9f to 0.65f, 0.75f to 1f, 0.32f to 1f, 0.12f to 0.84f)),
        '4' to listOf(listOf(0.75f to 1f, 0.75f to 0f, 0.1f to 0.68f, 0.92f to 0.68f)),
        '5' to listOf(listOf(0.86f to 0f, 0.18f to 0f, 0.15f to 0.45f, 0.68f to 0.45f, 0.88f to 0.62f, 0.88f to 0.84f, 0.68f to 1f, 0.22f to 1f, 0.1f to 0.86f)),
        '6' to listOf(listOf(0.82f to 0.12f, 0.62f to 0f, 0.3f to 0f, 0.12f to 0.25f, 0.12f to 0.82f, 0.32f to 1f, 0.72f to 1f, 0.88f to 0.82f, 0.88f to 0.62f, 0.7f to 0.48f, 0.12f to 0.48f)),
        '7' to listOf(listOf(0.1f to 0f, 0.9f to 0f, 0.36f to 1f)),
        '8' to listOf(listOf(0.5f to 0.48f, 0.2f to 0.35f, 0.2f to 0.12f, 0.5f to 0f, 0.8f to 0.12f, 0.8f to 0.35f, 0.5f to 0.48f, 0.15f to 0.65f, 0.15f to 0.86f, 0.5f to 1f, 0.85f to 0.86f, 0.85f to 0.65f, 0.5f to 0.48f)),
        '9' to listOf(listOf(0.88f to 0.52f, 0.28f to 0.52f, 0.12f to 0.35f, 0.12f to 0.16f, 0.3f to 0f, 0.72f to 0f, 0.88f to 0.18f, 0.88f to 0.78f, 0.68f to 1f, 0.25f to 1f)),
        '-' to listOf(listOf(0.2f to 0.5f, 0.8f to 0.5f)),
        '.' to listOf(listOf(0.45f to 0.9f, 0.55f to 0.9f, 0.55f to 1f, 0.45f to 1f)),
        '&' to listOf(listOf(0.85f to 0.95f, 0.2f to 0.28f, 0.32f to 0.05f, 0.6f to 0.05f, 0.65f to 0.25f, 0.12f to 0.72f, 0.28f to 1f, 0.65f to 0.95f, 0.88f to 0.62f))
    )

    fun generateLetteringStitches(
        shape: ObjectGeometry.LetteringShape,
        params: StitchParams,
        colorIndex: Int
    ): List<StitchPoint> {
        val text = shape.text.uppercase().ifBlank { "WILCOM" }
        val h = shape.heightMm.coerceIn(2.5f, 120f)
        val wScale = shape.widthScale.coerceIn(0.15f, 6.0f)
        val charW = h * 0.68f * wScale
        val gap = shape.spacingMm.coerceIn(0.25f, 16f)
        val stepX = charW + gap
        val totalW = text.length * charW + (text.length - 1).coerceAtLeast(0) * gap

        val strokeWidth = when (shape.fontStyle) {
            LetteringFontStyle.BLOCK -> (h * 0.15f).coerceIn(1.2f, 4.5f)
            LetteringFontStyle.BOLD_BLOCK -> (h * 0.22f).coerceIn(1.8f, 6.0f)
            LetteringFontStyle.SERIF -> (h * 0.14f).coerceIn(1.1f, 4.0f)
            LetteringFontStyle.SCRIPT -> (h * 0.12f).coerceIn(1.0f, 3.6f)
        }
        val spacing = params.stitchSpacingMm.coerceIn(0.28f, 3.6f)
        val isRunOnly = params.stitchType == StitchType.RUN || params.stitchType == StitchType.TRIPLE_RUN

        val allStitches = mutableListOf<StitchPoint>()
        val baseRotRad = shape.rotationDeg * PI.toFloat() / 180f

        for (i in text.indices) {
            val ch = text[i]
            val strokes = glyphs[ch] ?: continue
            val offsetFromCenter = -totalW * 0.5f + i * stepX + charW * 0.5f

            val (charOrigin, charAngleRad) = when (shape.curve) {
                LetteringCurve.STRAIGHT -> {
                    val ox = shape.center.x + offsetFromCenter * cos(baseRotRad)
                    val oy = shape.center.y + offsetFromCenter * sin(baseRotRad)
                    PointMm(ox, oy) to baseRotRad
                }
                LetteringCurve.ARC_UP -> {
                    val r = shape.arcRadiusMm.coerceAtLeast(25f)
                    val theta = offsetFromCenter / r
                    val ox = shape.center.x + sin(theta) * r
                    val oy = shape.center.y + r - cos(theta) * r
                    PointMm(ox, oy) to (theta + baseRotRad)
                }
                LetteringCurve.ARC_DOWN -> {
                    val r = shape.arcRadiusMm.coerceAtLeast(25f)
                    val theta = offsetFromCenter / r
                    val ox = shape.center.x + sin(theta) * r
                    val oy = shape.center.y - r + cos(theta) * r
                    PointMm(ox, oy) to (-theta + baseRotRad)
                }
                LetteringCurve.CIRCLE -> {
                    val r = shape.arcRadiusMm.coerceAtLeast(25f)
                    val theta = (i.toFloat() / text.length.coerceAtLeast(1)) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    val ox = shape.center.x + cos(theta) * r
                    val oy = shape.center.y + sin(theta) * r
                    PointMm(ox, oy) to (theta + PI.toFloat() / 2f + baseRotRad)
                }
            }

            val cosC = cos(charAngleRad)
            val sinC = sin(charAngleRad)

            for ((sIdx, stroke) in strokes.withIndex()) {
                val worldPts = stroke.map { (nx, ny) ->
                    val lx = (nx - 0.5f) * charW
                    val ly = (ny - 0.5f) * h
                    PointMm(
                        x = charOrigin.x + lx * cosC - ly * sinC,
                        y = charOrigin.y + lx * sinC + ly * cosC
                    )
                }

                if (allStitches.isNotEmpty() && sIdx == 0) {
                    allStitches.add(StitchPoint(worldPts.first().x, worldPts.first().y, StitchKind.JUMP, colorIndex))
                }

                when {
                    params.stitchType == StitchType.CHENILLE_CHAIN -> {
                        allStitches += StitchEngine.generateChenilleChain(
                            points = worldPts,
                            stepMm = params.stitchLengthMm.coerceIn(1.5f, 6.5f),
                            loopWidthMm = (strokeWidth * 0.34f).coerceIn(0.48f, 1.35f),
                            colorIndex = colorIndex
                        )
                    }
                    params.stitchType == StitchType.CHENILLE_MOSS -> {
                        allStitches += StitchEngine.generateChenilleMossOpen(
                            points = worldPts,
                            widthMm = strokeWidth.coerceIn(2.0f, 8.0f),
                            spacingMm = params.stitchSpacingMm.coerceIn(0.85f, 3.6f),
                            colorIndex = colorIndex
                        )
                    }
                    isRunOnly -> {
                        allStitches += StitchEngine.subdividePolyline(worldPts, params.stitchLengthMm, colorIndex)
                    }
                    else -> {
                        allStitches += satinStroke(worldPts, strokeWidth, spacing.coerceAtMost(1.5f), colorIndex)
                    }
                }
            }
        }
        return allStitches
    }

    private fun satinStroke(
        pts: List<PointMm>,
        widthMm: Float,
        spacingMm: Float,
        colorIndex: Int
    ): List<StitchPoint> {
        if (pts.size < 2) return emptyList()
        val out = mutableListOf<StitchPoint>()
        val half = widthMm * 0.5f
        // Underlay run
        out += StitchEngine.subdividePolyline(pts, 2.5f, colorIndex)
        var side = 1f
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy)
            if (len < 0.05f) continue
            val nx = -dy / len
            val ny = dx / len
            val steps = max(1, (len / spacingMm).roundToInt())
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val cx = a.x + dx * t
                val cy = a.y + dy * t
                out.add(StitchPoint(cx + nx * half * side, cy + ny * half * side, StitchKind.NORMAL, colorIndex))
                side = -side
            }
        }
        return out
    }
}
