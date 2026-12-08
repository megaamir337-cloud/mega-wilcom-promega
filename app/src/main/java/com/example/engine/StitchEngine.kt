package com.example.engine

import com.example.model.EmbroideryObject
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.RectMm
import com.example.model.StitchKind
import com.example.model.StitchParams
import com.example.model.StitchPoint
import com.example.model.StitchType
import com.example.model.TatamiPattern
import com.example.model.UnderlayType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object StitchEngine {

    fun regenerate(obj: EmbroideryObject): EmbroideryObject {
        val stitches = generateStitches(obj)
        return obj.copy(cachedStitches = stitches)
    }

    fun generateStitches(obj: EmbroideryObject): List<StitchPoint> {
        val c = obj.colorIndex
        val p = obj.params
        val base = when (val g = obj.geometry) {
            is ObjectGeometry.RawStitchBlock -> {
                g.stitches.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, c) }
            }
            is ObjectGeometry.LetteringShape -> {
                LetteringEngine.generateLetteringStitches(g, p, c)
            }
            is ObjectGeometry.ColumnPairs -> {
                generateInputAColumn(g.railA, g.railB, p, c)
            }
            is ObjectGeometry.OpenShape -> {
                generateOpenShapeStitches(g.points, p, c)
            }
            is ObjectGeometry.ClosedShape -> {
                generateClosedShapeStitches(g.points, p, c)
            }
        }
        val ordered = if (p.reverseStitchPath && base.size >= 2) base.reversed() else base
        val withLocks = if (p.tieInOut && ordered.count { it.kind == StitchKind.NORMAL } >= 3) {
            applyTieInOutLockStitches(ordered, c)
        } else {
            ordered
        }
        return if (p.minDeadStitchMm > 0.01f && withLocks.size >= 3) {
            cleanStitchList(
                stitches = withLocks,
                removeDeadStitches = true,
                minDeadStitchMm = p.minDeadStitchMm,
                removePhantomTrims = true,
                minJumpTrimMm = 1.2f
            ).stitches
        } else {
            withLocks
        }
    }

    private fun generateOpenShapeStitches(
        points: List<PointMm>,
        params: StitchParams,
        colorIndex: Int
    ): List<StitchPoint> {
        if (points.size < 2) return emptyList()
        return when (params.stitchType) {
            StitchType.RUN -> subdividePolyline(points, params.stitchLengthMm.coerceIn(0.8f, 12f), colorIndex)
            StitchType.TRIPLE_RUN -> generateTripleRun(points, params.stitchLengthMm.coerceIn(0.8f, 10f), colorIndex)
            StitchType.MOTIF_RUN -> generateMotifRun(points, params.stitchLengthMm.coerceIn(2.0f, 12f), colorIndex)
            StitchType.ZIGZAG, StitchType.SATIN -> generateBorderColumn(
                points = points,
                closed = false,
                widthMm = params.borderWidthMm.coerceIn(0.8f, 10f),
                spacingMm = params.stitchSpacingMm.coerceIn(0.25f, 3.0f),
                colorIndex = colorIndex,
                includeCenterUnderlay = params.underlay1 != UnderlayType.NONE
            )
            StitchType.TATAMI -> generateBorderColumn(
                points = points,
                closed = false,
                widthMm = params.borderWidthMm.coerceIn(1.2f, 10f),
                spacingMm = params.stitchSpacingMm.coerceIn(0.3f, 2.0f),
                colorIndex = colorIndex,
                includeCenterUnderlay = true
            )
            StitchType.APPLIQUE -> generateBorderColumn(
                points = points,
                closed = false,
                widthMm = params.borderWidthMm.coerceIn(2.0f, 8f),
                spacingMm = params.stitchSpacingMm.coerceIn(0.3f, 1.0f),
                colorIndex = colorIndex,
                includeCenterUnderlay = true
            )
            StitchType.CHENILLE_CHAIN -> generateChenilleChain(
                points = points,
                stepMm = params.stitchLengthMm.coerceIn(1.5f, 6.5f),
                loopWidthMm = (params.borderWidthMm * 0.28f).coerceIn(0.45f, 1.4f),
                colorIndex = colorIndex
            )
            StitchType.CHENILLE_MOSS -> generateChenilleMossOpen(
                points = points,
                widthMm = params.borderWidthMm.coerceIn(2.0f, 10f),
                spacingMm = params.stitchSpacingMm.coerceIn(0.85f, 3.6f),
                colorIndex = colorIndex
            )
        }
    }

    private fun generateClosedShapeStitches(
        points: List<PointMm>,
        params: StitchParams,
        colorIndex: Int
    ): List<StitchPoint> {
        if (points.size < 3) return emptyList()
        val closedLoop = points + points.first()
        return when (params.stitchType) {
            StitchType.RUN -> subdividePolyline(closedLoop, params.stitchLengthMm.coerceIn(0.8f, 12f), colorIndex)
            StitchType.TRIPLE_RUN -> generateTripleRun(closedLoop, params.stitchLengthMm.coerceIn(0.8f, 10f), colorIndex)
            StitchType.MOTIF_RUN -> generateMotifRun(closedLoop, params.stitchLengthMm.coerceIn(2.0f, 12f), colorIndex)
            StitchType.ZIGZAG -> generateBorderColumn(
                points = points,
                closed = true,
                widthMm = params.borderWidthMm.coerceIn(1.0f, 10f),
                spacingMm = params.stitchSpacingMm.coerceIn(0.8f, 3.5f),
                colorIndex = colorIndex,
                includeCenterUnderlay = params.underlay1 != UnderlayType.NONE
            )
            StitchType.APPLIQUE -> {
                val out = mutableListOf<StitchPoint>()
                // 1. Placement run
                out += subdividePolyline(closedLoop, 3.5f, colorIndex)
                // 2. Tack-down zigzag
                out += generateBorderColumn(points, true, params.borderWidthMm * 0.7f, 1.8f, colorIndex, false)
                // 3. Cover satin border
                out += generateBorderColumn(points, true, params.borderWidthMm.coerceIn(2.2f, 6.0f), params.stitchSpacingMm.coerceIn(0.30f, 0.55f), colorIndex, true)
                out
            }
            StitchType.SATIN -> {
                val out = mutableListOf<StitchPoint>()
                out += generateUnderlay(points, params, colorIndex)
                out += generatePolygonScanlineFill(
                    polygon = points,
                    angleDeg = params.stitchAngleDeg,
                    spacingMm = params.stitchSpacingMm.coerceIn(0.28f, 2.0f),
                    maxStitchLenMm = if (params.satinAutoSplit) params.satinMaxWidthMm else 50f,
                    pullCompMm = params.pullCompMm,
                    isSatin = true,
                    pattern = TatamiPattern.STANDARD,
                    colorIndex = colorIndex
                )
                out
            }
            StitchType.TATAMI -> {
                val out = mutableListOf<StitchPoint>()
                out += generateUnderlay(points, params, colorIndex)
                out += generatePolygonScanlineFill(
                    polygon = points,
                    angleDeg = params.stitchAngleDeg,
                    spacingMm = params.stitchSpacingMm.coerceIn(0.28f, 2.5f),
                    maxStitchLenMm = params.stitchLengthMm.coerceIn(1.5f, 9.0f),
                    pullCompMm = params.pullCompMm,
                    isSatin = false,
                    pattern = params.tatamiPattern,
                    colorIndex = colorIndex
                )
                out
            }
            StitchType.CHENILLE_CHAIN -> generateChenilleChain(
                points = closedLoop,
                stepMm = params.stitchLengthMm.coerceIn(1.5f, 6.5f),
                loopWidthMm = (params.borderWidthMm * 0.28f).coerceIn(0.45f, 1.4f),
                colorIndex = colorIndex
            )
            StitchType.CHENILLE_MOSS -> generateChenilleMossFill(
                polygon = points,
                spacingMm = params.stitchSpacingMm.coerceIn(0.85f, 3.6f),
                pullCompMm = params.pullCompMm,
                includeUnderlay = params.underlay1 != UnderlayType.NONE,
                colorIndex = colorIndex
            )
        }
    }

    private fun generateUnderlay(
        polygon: List<PointMm>,
        params: StitchParams,
        colorIndex: Int
    ): List<StitchPoint> {
        val out = mutableListOf<StitchPoint>()
        val insetPoly = insetPolygon(polygon, params.underlayInsetMm.coerceIn(0.2f, 2.5f))
        fun addSingle(type: UnderlayType) {
            when (type) {
                UnderlayType.NONE -> Unit
                UnderlayType.CENTER_RUN -> {
                    val b = boundsOfPoints(insetPoly)
                    val cx = b.centerX
                    val cy = b.centerY
                    val rad = params.stitchAngleDeg * PI.toFloat() / 180f
                    val halfSpan = max(b.width, b.height) * 0.42f
                    val p1 = PointMm(cx - cos(rad) * halfSpan, cy - sin(rad) * halfSpan)
                    val p2 = PointMm(cx + cos(rad) * halfSpan, cy + sin(rad) * halfSpan)
                    out += subdividePolyline(listOf(p1, p2), 3.0f, colorIndex)
                }
                UnderlayType.EDGE_RUN -> {
                    if (insetPoly.size >= 3) {
                        out += subdividePolyline(insetPoly + insetPoly.first(), 2.8f, colorIndex)
                    }
                }
                UnderlayType.ZIGZAG -> {
                    out += generatePolygonScanlineFill(
                        polygon = insetPoly,
                        angleDeg = params.stitchAngleDeg,
                        spacingMm = 2.2f,
                        maxStitchLenMm = 20f,
                        pullCompMm = 0f,
                        isSatin = true,
                        pattern = TatamiPattern.STANDARD,
                        colorIndex = colorIndex
                    )
                }
                UnderlayType.DOUBLE_ZIGZAG -> {
                    out += generatePolygonScanlineFill(
                        polygon = insetPoly,
                        angleDeg = params.stitchAngleDeg,
                        spacingMm = 2.0f,
                        maxStitchLenMm = 20f,
                        pullCompMm = 0f,
                        isSatin = true,
                        pattern = TatamiPattern.STANDARD,
                        colorIndex = colorIndex
                    )
                    out += generatePolygonScanlineFill(
                        polygon = insetPoly,
                        angleDeg = (params.stitchAngleDeg + 90f) % 180f,
                        spacingMm = 2.4f,
                        maxStitchLenMm = 20f,
                        pullCompMm = 0f,
                        isSatin = true,
                        pattern = TatamiPattern.STANDARD,
                        colorIndex = colorIndex
                    )
                }
                UnderlayType.TATAMI -> {
                    out += generatePolygonScanlineFill(
                        polygon = insetPoly,
                        angleDeg = (params.stitchAngleDeg + 90f) % 180f,
                        spacingMm = 2.0f,
                        maxStitchLenMm = 5.0f,
                        pullCompMm = 0f,
                        isSatin = false,
                        pattern = TatamiPattern.STANDARD,
                        colorIndex = colorIndex
                    )
                }
            }
        }
        addSingle(params.underlay1)
        if (params.underlay2 != params.underlay1) {
            addSingle(params.underlay2)
        }
        return out
    }

    private fun generatePolygonScanlineFill(
        polygon: List<PointMm>,
        angleDeg: Float,
        spacingMm: Float,
        maxStitchLenMm: Float,
        pullCompMm: Float,
        isSatin: Boolean,
        pattern: TatamiPattern,
        colorIndex: Int
    ): List<StitchPoint> {
        if (polygon.size < 3) return emptyList()
        val angleRad = angleDeg * PI.toFloat() / 180f
        val cosA = cos(-angleRad)
        val sinA = sin(-angleRad)
        val cosInv = cos(angleRad)
        val sinInv = sin(angleRad)

        val rotated = polygon.map { p ->
            PointMm(p.x * cosA - p.y * sinA, p.x * sinA + p.y * cosA)
        }

        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in rotated) {
            minY = min(minY, p.y)
            maxY = max(maxY, p.y)
        }
        if (maxY - minY < 0.2f) return emptyList()

        val result = mutableListOf<StitchPoint>()
        var y = minY + spacingMm * 0.5f
        var rowIndex = 0
        var reverse = false
        val maxRows = 1800

        while (y <= maxY - spacingMm * 0.1f && rowIndex < maxRows) {
            val intersections = mutableListOf<Float>()
            for (i in rotated.indices) {
                val p1 = rotated[i]
                val p2 = rotated[(i + 1) % rotated.size]
                val crosses = (p1.y <= y && p2.y > y) || (p2.y <= y && p1.y > y)
                if (crosses) {
                    val t = (y - p1.y) / (p2.y - p1.y)
                    intersections.add(p1.x + t * (p2.x - p1.x))
                }
            }
            intersections.sort()

            val pairs = mutableListOf<Pair<Float, Float>>()
            var idx = 0
            while (idx + 1 < intersections.size) {
                val x1 = intersections[idx] - pullCompMm
                val x2 = intersections[idx + 1] + pullCompMm
                if (x2 - x1 > 0.15f) {
                    pairs.add(x1 to x2)
                }
                idx += 2
            }

            if (pairs.isNotEmpty()) {
                val orderedPairs = if (reverse) pairs.asReversed() else pairs
                for ((segIndex, pair) in orderedPairs.withIndex()) {
                    val xStart = if (reverse) pair.second else pair.first
                    val xEnd = if (reverse) pair.first else pair.second
                    val dist = abs(xEnd - xStart)

                    if (segIndex > 0 && dist > 1.5f) {
                        val jx = xStart * cosInv - y * sinInv
                        val jy = xStart * sinInv + y * cosInv
                        result.add(StitchPoint(jx, jy, StitchKind.JUMP, colorIndex))
                    }

                    val rowPts = mutableListOf<Float>()
                    rowPts.add(xStart)
                    if (!isSatin && dist > maxStitchLenMm) {
                        val phase = when (pattern) {
                            TatamiPattern.STANDARD -> (rowIndex % 4) * 0.25f
                            TatamiPattern.BRICK -> (rowIndex % 2) * 0.50f
                            TatamiPattern.WAVE -> ((sin(rowIndex * 0.45f) + 1f) * 0.45f)
                            TatamiPattern.BASKETWEAVE -> ((rowIndex / 2) % 3) * 0.33f
                        }
                        val dir = if (xEnd > xStart) 1f else -1f
                        var pos = maxStitchLenMm * (1f - phase).coerceIn(0.2f, 0.95f)
                        while (pos < dist - 0.5f) {
                            rowPts.add(xStart + dir * pos)
                            pos += maxStitchLenMm
                        }
                    } else if (isSatin && dist > maxStitchLenMm) {
                        val steps = (dist / maxStitchLenMm).toInt() + 1
                        val step = (xEnd - xStart) / steps
                        for (s in 1 until steps) {
                            rowPts.add(xStart + step * s)
                        }
                    }
                    rowPts.add(xEnd)

                    for (rx in rowPts) {
                        val wx = rx * cosInv - y * sinInv
                        val wy = rx * sinInv + y * cosInv
                        result.add(StitchPoint(wx, wy, StitchKind.NORMAL, colorIndex))
                    }
                }
            }

            y += spacingMm
            rowIndex++
            reverse = !reverse
        }
        return result
    }

    fun generateInputAColumn(
        railA: List<PointMm>,
        railB: List<PointMm>,
        params: StitchParams,
        colorIndex: Int
    ): List<StitchPoint> {
        if (railA.size < 2 || railB.size < 2) return emptyList()
        val lenA = polylineLength(railA)
        val lenB = polylineLength(railB)
        val avgLen = max(lenA, lenB)
        val spacing = params.stitchSpacingMm.coerceIn(0.28f, 2.5f)
        val steps = (avgLen / spacing).roundToInt().coerceIn(4, 1500)

        val resA = resamplePolyline(railA, steps)
        val resB = resamplePolyline(railB, steps)
        val out = mutableListOf<StitchPoint>()

        // Optional center run underlay
        if (params.underlay1 != UnderlayType.NONE) {
            val centerLine = (0..steps step max(1, steps / 30)).map { i ->
                PointMm((resA[i].x + resB[i].x) * 0.5f, (resA[i].y + resB[i].y) * 0.5f)
            }
            out += subdividePolyline(centerLine, 2.8f, colorIndex)
        }

        if (params.stitchType == StitchType.CHENILLE_CHAIN) {
            val centerLine = (0..steps).map { i ->
                PointMm((resA[i].x + resB[i].x) * 0.5f, (resA[i].y + resB[i].y) * 0.5f)
            }
            return generateChenilleChain(
                points = centerLine,
                stepMm = params.stitchLengthMm.coerceIn(1.5f, 6.5f),
                loopWidthMm = 0.7f,
                colorIndex = colorIndex
            )
        }

        val pull = params.pullCompMm
        for (i in 0..steps) {
            val a = resA[i]
            val b = resB[i]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy).coerceAtLeast(0.01f)
            val ux = dx / len
            val uy = dy / len
            val pa = PointMm(a.x - ux * pull, a.y - uy * pull)
            val pb = PointMm(b.x + ux * pull, b.y + uy * pull)

            if (params.stitchType == StitchType.CHENILLE_MOSS) {
                val mx = (pa.x + pb.x) * 0.5f
                val my = (pa.y + pb.y) * 0.5f
                val r = (len * 0.35f).coerceIn(0.6f, 2.2f)
                out.add(StitchPoint(pa.x, pa.y, StitchKind.NORMAL, colorIndex))
                out.add(StitchPoint(mx + uy * r, my - ux * r, StitchKind.NORMAL, colorIndex))
                out.add(StitchPoint(pb.x, pb.y, StitchKind.NORMAL, colorIndex))
                out.add(StitchPoint(mx - uy * r, my + ux * r, StitchKind.NORMAL, colorIndex))
            } else if (i % 2 == 0) {
                out.add(StitchPoint(pa.x, pa.y, StitchKind.NORMAL, colorIndex))
                out.add(StitchPoint(pb.x, pb.y, StitchKind.NORMAL, colorIndex))
            } else {
                out.add(StitchPoint(pb.x, pb.y, StitchKind.NORMAL, colorIndex))
                out.add(StitchPoint(pa.x, pa.y, StitchKind.NORMAL, colorIndex))
            }
        }
        return out
    }

    private fun generateBorderColumn(
        points: List<PointMm>,
        closed: Boolean,
        widthMm: Float,
        spacingMm: Float,
        colorIndex: Int,
        includeCenterUnderlay: Boolean
    ): List<StitchPoint> {
        if (points.size < 2) return emptyList()
        val path = if (closed) points + points.first() else points
        val out = mutableListOf<StitchPoint>()
        if (includeCenterUnderlay) {
            out += subdividePolyline(path, 2.8f, colorIndex)
        }

        val half = widthMm * 0.5f
        var side = 1f
        for (i in 0 until path.size - 1) {
            val p0 = path[i]
            val p1 = path[i + 1]
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y
            val segLen = hypot(dx, dy)
            if (segLen < 0.05f) continue
            val nx = -dy / segLen
            val ny = dx / segLen
            val steps = max(1, (segLen / spacingMm).roundToInt())
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val cx = p0.x + dx * t
                val cy = p0.y + dy * t
                out.add(
                    StitchPoint(
                        x = cx + nx * half * side,
                        y = cy + ny * half * side,
                        kind = StitchKind.NORMAL,
                        colorIndex = colorIndex
                    )
                )
                side = -side
            }
        }
        return out
    }

    fun subdividePolyline(
        points: List<PointMm>,
        stitchLengthMm: Float,
        colorIndex: Int
    ): List<StitchPoint> {
        if (points.isEmpty()) return emptyList()
        if (points.size == 1) return listOf(StitchPoint(points[0].x, points[0].y, StitchKind.NORMAL, colorIndex))
        val step = stitchLengthMm.coerceIn(0.6f, 12f)
        val out = mutableListOf<StitchPoint>()
        out.add(StitchPoint(points[0].x, points[0].y, StitchKind.NORMAL, colorIndex))
        for (i in 0 until points.size - 1) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val dist = hypot(p1.x - p0.x, p1.y - p0.y)
            if (dist < 0.05f) continue
            val segments = max(1, (dist / step).roundToInt())
            for (s in 1..segments) {
                val t = s.toFloat() / segments
                out.add(
                    StitchPoint(
                        p0.x + (p1.x - p0.x) * t,
                        p0.y + (p1.y - p0.y) * t,
                        StitchKind.NORMAL,
                        colorIndex
                    )
                )
            }
        }
        return out
    }

    private fun generateTripleRun(
        points: List<PointMm>,
        stitchLengthMm: Float,
        colorIndex: Int
    ): List<StitchPoint> {
        val base = subdividePolyline(points, stitchLengthMm, colorIndex)
        if (base.size < 2) return base
        val out = mutableListOf<StitchPoint>()
        out.add(base[0])
        for (i in 0 until base.size - 1) {
            val a = base[i]
            val b = base[i + 1]
            out.add(b)
            out.add(a)
            out.add(b)
        }
        return out
    }

    private fun generateMotifRun(
        points: List<PointMm>,
        motifLengthMm: Float,
        colorIndex: Int
    ): List<StitchPoint> {
        val base = subdividePolyline(points, motifLengthMm, colorIndex)
        if (base.size < 2) return base
        val out = mutableListOf<StitchPoint>()
        out.add(base[0])
        val wing = motifLengthMm * 0.42f
        for (i in 0 until base.size - 1) {
            val a = base[i]
            val b = base[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d = hypot(dx, dy).coerceAtLeast(0.01f)
            val nx = -dy / d
            val ny = dx / d
            val mx = (a.x + b.x) * 0.5f
            val my = (a.y + b.y) * 0.5f
            out.add(StitchPoint(mx + nx * wing, my + ny * wing, StitchKind.NORMAL, colorIndex))
            out.add(b)
            out.add(StitchPoint(mx - nx * wing, my - ny * wing, StitchKind.NORMAL, colorIndex))
            out.add(b)
        }
        return out
    }

    /**
     * Braided Chenille Chain stitch (سلسلة شنيط): creates dense overlapping chain-loop links along a path.
     */
    fun generateChenilleChain(
        points: List<PointMm>,
        stepMm: Float,
        loopWidthMm: Float,
        colorIndex: Int
    ): List<StitchPoint> {
        if (points.size < 2) {
            return points.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, colorIndex) }
        }
        val pitch = stepMm.coerceIn(1.5f, 6.5f)
        val totalLen = polylineLength(points)
        val basePts = if (totalLen >= pitch * 1.2f) {
            val segments = max(2, (totalLen / pitch).roundToInt().coerceAtMost(4000))
            resamplePolyline(points, segments)
        } else {
            points
        }
        if (basePts.size < 2) {
            return basePts.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, colorIndex) }
        }

        val out = ArrayList<StitchPoint>(basePts.size * 5)
        out.add(StitchPoint(basePts.first().x, basePts.first().y, StitchKind.NORMAL, colorIndex))
        val w = loopWidthMm.coerceIn(0.42f, 1.45f)
        for (i in 0 until basePts.size - 1) {
            val a = basePts[i]
            val b = basePts[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy)
            if (len < 0.05f) continue
            val ux = dx / len
            val uy = dy / len
            val nx = -uy
            val ny = ux
            val mx = (a.x + b.x) * 0.5f
            val my = (a.y + b.y) * 0.5f
            // Chain loop crest + tuck back + forward advance (continuous StitchKind.NORMAL, zero trims/jumps)
            out.add(StitchPoint(mx + nx * w, my + ny * w, StitchKind.NORMAL, colorIndex))
            out.add(StitchPoint(b.x + ux * (len * 0.12f), b.y + uy * (len * 0.12f), StitchKind.NORMAL, colorIndex))
            out.add(StitchPoint(mx - nx * w, my - ny * w, StitchKind.NORMAL, colorIndex))
            out.add(StitchPoint(a.x + ux * (len * 0.24f), a.y + uy * (len * 0.24f), StitchKind.NORMAL, colorIndex))
            out.add(StitchPoint(b.x, b.y, StitchKind.NORMAL, colorIndex))
        }
        return out
    }

    /**
     * Chenille Moss tufted fill (موس شنيط): dense concentric/meandering loop tufts inside a closed polygon.
     */
    private fun generateChenilleMossFill(
        polygon: List<PointMm>,
        spacingMm: Float,
        pullCompMm: Float,
        includeUnderlay: Boolean,
        colorIndex: Int
    ): List<StitchPoint> {
        if (polygon.size < 3) return emptyList()
        val out = mutableListOf<StitchPoint>()
        val ringStep = spacingMm.coerceIn(0.85f, 3.6f)
        val b = boundsOfPoints(polygon)
        val maxHalf = max(b.width, b.height) * 0.5f

        if (includeUnderlay) {
            val inset = insetPolygon(polygon, 0.7f)
            if (inset.size >= 3) {
                out += subdividePolyline(inset + inset.first(), (ringStep * 2.2f).coerceIn(2.2f, 4.5f), colorIndex)
            }
        }

        // Tufted moss spiral meander scanlines with loop curls scaled smoothly with spacing
        val angleDeg = 35f
        val maxScanStep = (ringStep * 2.0f).coerceIn(1.9f, 4.4f)
        val baseScan = generatePolygonScanlineFill(
            polygon = polygon,
            angleDeg = angleDeg,
            spacingMm = ringStep,
            maxStitchLenMm = maxScanStep,
            pullCompMm = pullCompMm,
            isSatin = false,
            pattern = TatamiPattern.WAVE,
            colorIndex = colorIndex
        )
        val tuftR = (ringStep * 0.44f).coerceIn(0.45f, 1.15f)
        val tuftStride = when {
            ringStep >= 1.90f -> 4
            ringStep >= 1.38f -> 3
            else -> 2
        }
        val singleLoopOnly = ringStep >= 2.35f
        for (i in baseScan.indices) {
            val pt = baseScan[i]
            out.add(pt)
            if (pt.kind == StitchKind.NORMAL && i % tuftStride == 0 && i + 1 < baseScan.size) {
                val phase = (i * 1.15f)
                out.add(
                    StitchPoint(
                        pt.x + cos(phase) * tuftR,
                        pt.y + sin(phase) * tuftR,
                        StitchKind.NORMAL,
                        colorIndex
                    )
                )
                if (!singleLoopOnly) {
                    out.add(pt)
                }
            }
        }
        // Concentric moss contour pass for perimeter loft (fewer rings when density is thinned)
        val maxRings = when {
            ringStep < 1.25f -> 2
            ringStep < 1.65f -> 1
            else -> 0
        }
        var insetDist = ringStep * 0.6f
        var ringCount = 0
        while (insetDist < min(maxHalf * 0.45f, 4.0f) && ringCount < maxRings) {
            val ringPoly = insetPolygon(polygon, insetDist)
            if (ringPoly.size >= 3) {
                out += generateChenilleChain(ringPoly + ringPoly.first(), (ringStep * 2.0f).coerceIn(2.2f, 4.8f), 0.55f, colorIndex)
            }
            insetDist += ringStep
            ringCount++
        }
        return out
    }

    fun generateChenilleMossOpen(
        points: List<PointMm>,
        widthMm: Float,
        spacingMm: Float,
        colorIndex: Int
    ): List<StitchPoint> {
        if (points.size < 2) return emptyList()
        val base = subdividePolyline(points, spacingMm.coerceIn(0.85f, 3.6f), colorIndex)
        val r = (widthMm * 0.35f).coerceIn(0.6f, 2.6f)
        val out = mutableListOf<StitchPoint>()
        for ((idx, pt) in base.withIndex()) {
            out.add(pt)
            val a = idx * 1.3f
            out.add(StitchPoint(pt.x + cos(a) * r, pt.y + sin(a) * r, StitchKind.NORMAL, colorIndex))
            out.add(StitchPoint(pt.x - cos(a + 1.0f) * r * 0.7f, pt.y - sin(a + 1.0f) * r * 0.7f, StitchKind.NORMAL, colorIndex))
        }
        return out
    }

    /**
     * Adds 3 micro Tie-In anchor stitches at entry and 3 micro Tie-Off anchor stitches at exit
     * so machine trims/color stops never unravel.
     */
    private fun applyTieInOutLockStitches(
        stitches: List<StitchPoint>,
        colorIndex: Int
    ): List<StitchPoint> {
        val normals = stitches.filter { it.kind == StitchKind.NORMAL }
        if (normals.size < 3) return stitches
        val first = normals.first()
        val second = normals[1]
        val dx1 = second.x - first.x
        val dy1 = second.y - first.y
        val d1 = hypot(dx1, dy1).coerceAtLeast(0.05f)
        val ux1 = dx1 / d1
        val uy1 = dy1 / d1
        val tieIn = listOf(
            StitchPoint(first.x, first.y, StitchKind.NORMAL, colorIndex),
            StitchPoint(first.x + ux1 * 0.55f, first.y + uy1 * 0.55f, StitchKind.NORMAL, colorIndex),
            StitchPoint(first.x - uy1 * 0.35f, first.y + ux1 * 0.35f, StitchKind.NORMAL, colorIndex),
            StitchPoint(first.x, first.y, StitchKind.NORMAL, colorIndex)
        )

        val last = normals.last()
        val prev = normals[normals.size - 2]
        val dx2 = last.x - prev.x
        val dy2 = last.y - prev.y
        val d2 = hypot(dx2, dy2).coerceAtLeast(0.05f)
        val ux2 = dx2 / d2
        val uy2 = dy2 / d2
        val tieOff = listOf(
            StitchPoint(last.x - ux2 * 0.55f, last.y - uy2 * 0.55f, StitchKind.NORMAL, colorIndex),
            StitchPoint(last.x + uy2 * 0.35f, last.y - ux2 * 0.35f, StitchKind.NORMAL, colorIndex),
            StitchPoint(last.x, last.y, StitchKind.NORMAL, colorIndex)
        )
        return tieIn + stitches + tieOff
    }

    fun insetPolygon(polygon: List<PointMm>, insetMm: Float): List<PointMm> {
        if (polygon.size < 3) return polygon
        val bounds = boundsOfPoints(polygon)
        val cx = bounds.centerX
        val cy = bounds.centerY
        val rx = (bounds.width * 0.5f).coerceAtLeast(1f)
        val ry = (bounds.height * 0.5f).coerceAtLeast(1f)
        val sx = ((rx - insetMm) / rx).coerceIn(0.35f, 1f)
        val sy = ((ry - insetMm) / ry).coerceIn(0.35f, 1f)
        return polygon.map { p ->
            PointMm(cx + (p.x - cx) * sx, cy + (p.y - cy) * sy)
        }
    }

    fun polylineLength(points: List<PointMm>): Float {
        var len = 0f
        for (i in 0 until points.size - 1) {
            len += hypot(points[i + 1].x - points[i].x, points[i + 1].y - points[i].y)
        }
        return len
    }

    fun resamplePolyline(points: List<PointMm>, segments: Int): List<PointMm> {
        if (points.size < 2 || segments <= 0) return points
        val total = polylineLength(points).coerceAtLeast(0.001f)
        val result = mutableListOf<PointMm>()
        for (s in 0..segments) {
            val target = total * s / segments
            var acc = 0f
            var added = false
            for (i in 0 until points.size - 1) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val seg = hypot(p1.x - p0.x, p1.y - p0.y)
                if (acc + seg >= target || i == points.size - 2) {
                    val localT = if (seg > 0.0001f) ((target - acc) / seg).coerceIn(0f, 1f) else 0f
                    result.add(PointMm(p0.x + (p1.x - p0.x) * localT, p0.y + (p1.y - p0.y) * localT))
                    added = true
                    break
                }
                acc += seg
            }
            if (!added) result.add(points.last())
        }
        return result
    }

    fun boundsOfPoints(points: List<PointMm>): RectMm {
        if (points.isEmpty()) return RectMm(0f, 0f, 0f, 0f)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in points) {
            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x)
            maxY = max(maxY, p.y)
        }
        return RectMm(minX, minY, maxX, maxY)
    }

    fun boundsOfObject(obj: EmbroideryObject): RectMm {
        val cached = obj.cachedStitches
        if (cached.isNotEmpty()) {
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (p in cached) {
                if (p.x < minX) minX = p.x
                if (p.y < minY) minY = p.y
                if (p.x > maxX) maxX = p.x
                if (p.y > maxY) maxY = p.y
            }
            return RectMm(minX, minY, maxX, maxY)
        }
        return when (val g = obj.geometry) {
            is ObjectGeometry.ClosedShape -> boundsOfPoints(g.points)
            is ObjectGeometry.OpenShape -> boundsOfPoints(g.points)
            is ObjectGeometry.ColumnPairs -> boundsOfPoints(g.railA + g.railB)
            is ObjectGeometry.LetteringShape -> {
                val w = (g.text.length.coerceAtLeast(1) * g.heightMm * 0.72f * g.widthScale)
                RectMm(g.center.x - w * 0.5f, g.center.y - g.heightMm * 0.5f, g.center.x + w * 0.5f, g.center.y + g.heightMm * 0.5f)
            }
            is ObjectGeometry.RawStitchBlock -> boundsOfPoints(g.stitches)
        }
    }

    fun boundsOfObjects(objects: List<EmbroideryObject>): RectMm {
        if (objects.isEmpty()) return RectMm(0f, 0f, 0f, 0f)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (obj in objects) {
            val b = boundsOfObject(obj)
            if (b.left < minX) minX = b.left
            if (b.top < minY) minY = b.top
            if (b.right > maxX) maxX = b.right
            if (b.bottom > maxY) maxY = b.bottom
        }
        return if (minX.isFinite() && minY.isFinite() && maxX.isFinite() && maxY.isFinite()) {
            RectMm(minX, minY, maxX, maxY)
        } else {
            RectMm(0f, 0f, 0f, 0f)
        }
    }

    fun translateGeometry(geometry: ObjectGeometry, dx: Float, dy: Float): ObjectGeometry {
        return when (geometry) {
            is ObjectGeometry.ClosedShape -> geometry.copy(points = geometry.points.map { PointMm(it.x + dx, it.y + dy) })
            is ObjectGeometry.OpenShape -> geometry.copy(points = geometry.points.map { PointMm(it.x + dx, it.y + dy) })
            is ObjectGeometry.ColumnPairs -> geometry.copy(
                railA = geometry.railA.map { PointMm(it.x + dx, it.y + dy) },
                railB = geometry.railB.map { PointMm(it.x + dx, it.y + dy) }
            )
            is ObjectGeometry.LetteringShape -> geometry.copy(center = PointMm(geometry.center.x + dx, geometry.center.y + dy))
            is ObjectGeometry.RawStitchBlock -> geometry.copy(stitches = geometry.stitches.map { PointMm(it.x + dx, it.y + dy) })
        }
    }

    fun scaleGeometry(geometry: ObjectGeometry, sx: Float, sy: Float, pivot: PointMm): ObjectGeometry {
        fun scalePt(p: PointMm) = PointMm(pivot.x + (p.x - pivot.x) * sx, pivot.y + (p.y - pivot.y) * sy)
        return when (geometry) {
            is ObjectGeometry.ClosedShape -> geometry.copy(points = geometry.points.map(::scalePt))
            is ObjectGeometry.OpenShape -> geometry.copy(points = geometry.points.map(::scalePt))
            is ObjectGeometry.ColumnPairs -> geometry.copy(
                railA = geometry.railA.map(::scalePt),
                railB = geometry.railB.map(::scalePt)
            )
            is ObjectGeometry.LetteringShape -> {
                val safeSx = abs(sx).coerceAtLeast(0.08f)
                val safeSy = abs(sy).coerceAtLeast(0.08f)
                geometry.copy(
                    center = scalePt(geometry.center),
                    heightMm = (geometry.heightMm * safeSy).coerceIn(2.5f, 120f),
                    spacingMm = (geometry.spacingMm * safeSx).coerceIn(0.25f, 20f),
                    arcRadiusMm = (geometry.arcRadiusMm * ((safeSx + safeSy) * 0.5f)).coerceIn(15f, 300f),
                    widthScale = (geometry.widthScale * (safeSx / safeSy)).coerceIn(0.15f, 6.0f)
                )
            }
            is ObjectGeometry.RawStitchBlock -> geometry.copy(stitches = geometry.stitches.map(::scalePt))
        }
    }

    /**
     * O(N) fast geometric scaling for live drag previews without recomputing scanlines or resampling.
     */
    fun scaleObjectGeometryFast(
        obj: EmbroideryObject,
        sx: Float,
        sy: Float,
        pivot: PointMm
    ): EmbroideryObject {
        val safeSx = sx.coerceIn(0.08f, 12f)
        val safeSy = sy.coerceIn(0.08f, 12f)
        fun scalePt(p: PointMm) = PointMm(
            pivot.x + (p.x - pivot.x) * safeSx,
            pivot.y + (p.y - pivot.y) * safeSy
        )
        return obj.copy(
            geometry = scaleGeometry(obj.geometry, safeSx, safeSy, pivot),
            entryPoint = obj.entryPoint?.let(::scalePt),
            exitPoint = obj.exitPoint?.let(::scalePt),
            cachedStitches = obj.cachedStitches.map { st ->
                st.copy(
                    x = pivot.x + (st.x - pivot.x) * safeSx,
                    y = pivot.y + (st.y - pivot.y) * safeSy
                )
            }
        )
    }

    fun rotateGeometry(geometry: ObjectGeometry, deltaDeg: Float, pivot: PointMm): ObjectGeometry {
        val rad = deltaDeg * PI.toFloat() / 180f
        val c = cos(rad)
        val s = sin(rad)
        fun rotPt(p: PointMm): PointMm {
            val vx = p.x - pivot.x
            val vy = p.y - pivot.y
            return PointMm(pivot.x + vx * c - vy * s, pivot.y + vx * s + vy * c)
        }
        return when (geometry) {
            is ObjectGeometry.ClosedShape -> geometry.copy(points = geometry.points.map(::rotPt))
            is ObjectGeometry.OpenShape -> geometry.copy(points = geometry.points.map(::rotPt))
            is ObjectGeometry.ColumnPairs -> geometry.copy(
                railA = geometry.railA.map(::rotPt),
                railB = geometry.railB.map(::rotPt)
            )
            is ObjectGeometry.LetteringShape -> geometry.copy(
                center = rotPt(geometry.center),
                rotationDeg = (geometry.rotationDeg + deltaDeg) % 360f
            )
            is ObjectGeometry.RawStitchBlock -> geometry.copy(stitches = geometry.stitches.map(::rotPt))
        }
    }

    fun mirrorGeometry(geometry: ObjectGeometry, horizontal: Boolean, pivot: PointMm): ObjectGeometry {
        fun mir(p: PointMm) = if (horizontal) {
            PointMm(pivot.x - (p.x - pivot.x), p.y)
        } else {
            PointMm(p.x, pivot.y - (p.y - pivot.y))
        }
        return when (geometry) {
            is ObjectGeometry.ClosedShape -> geometry.copy(points = geometry.points.map(::mir))
            is ObjectGeometry.OpenShape -> geometry.copy(points = geometry.points.map(::mir))
            is ObjectGeometry.ColumnPairs -> geometry.copy(
                railA = geometry.railA.map(::mir),
                railB = geometry.railB.map(::mir)
            )
            is ObjectGeometry.LetteringShape -> geometry.copy(
                center = mir(geometry.center),
                rotationDeg = ((-geometry.rotationDeg) % 360f + 360f) % 360f
            )
            is ObjectGeometry.RawStitchBlock -> geometry.copy(stitches = geometry.stitches.map(::mir))
        }
    }

    fun rotateObjectPreservingStitches(obj: EmbroideryObject, deltaDeg: Float, pivot: PointMm): EmbroideryObject {
        val rad = deltaDeg * PI.toFloat() / 180f
        val c = cos(rad)
        val s = sin(rad)
        fun rotPt(p: PointMm): PointMm {
            val vx = p.x - pivot.x
            val vy = p.y - pivot.y
            return PointMm(pivot.x + vx * c - vy * s, pivot.y + vx * s + vy * c)
        }
        val rotEntry = obj.entryPoint?.let(::rotPt)
        val rotExit = obj.exitPoint?.let(::rotPt)
        val rotGeom = rotateGeometry(obj.geometry, deltaDeg, pivot)
        return if (obj.geometry is ObjectGeometry.RawStitchBlock && obj.cachedStitches.isNotEmpty()) {
            obj.copy(
                geometry = rotGeom,
                entryPoint = rotEntry,
                exitPoint = rotExit,
                cachedStitches = obj.cachedStitches.map { st ->
                    val rp = rotPt(PointMm(st.x, st.y))
                    st.copy(x = rp.x, y = rp.y)
                }
            )
        } else {
            val nextAngle = (((obj.params.stitchAngleDeg + deltaDeg) % 180f) + 180f) % 180f
            regenerate(
                obj.copy(
                    geometry = rotGeom,
                    params = obj.params.copy(stitchAngleDeg = nextAngle),
                    entryPoint = rotEntry,
                    exitPoint = rotExit
                )
            )
        }
    }

    fun mirrorObjectPreservingStitches(obj: EmbroideryObject, horizontal: Boolean, pivot: PointMm): EmbroideryObject {
        fun mir(p: PointMm) = if (horizontal) {
            PointMm(pivot.x - (p.x - pivot.x), p.y)
        } else {
            PointMm(p.x, pivot.y - (p.y - pivot.y))
        }
        val mirEntry = obj.entryPoint?.let(::mir)
        val mirExit = obj.exitPoint?.let(::mir)
        val mirGeom = mirrorGeometry(obj.geometry, horizontal, pivot)
        return if (obj.geometry is ObjectGeometry.RawStitchBlock && obj.cachedStitches.isNotEmpty()) {
            obj.copy(
                geometry = mirGeom,
                entryPoint = mirEntry,
                exitPoint = mirExit,
                cachedStitches = obj.cachedStitches.map { st ->
                    val mp = mir(PointMm(st.x, st.y))
                    st.copy(x = mp.x, y = mp.y)
                }
            )
        } else {
            val mirroredAngle = ((180f - obj.params.stitchAngleDeg) % 180f + 180f) % 180f
            regenerate(
                obj.copy(
                    geometry = mirGeom,
                    params = obj.params.copy(stitchAngleDeg = mirroredAngle),
                    entryPoint = mirEntry,
                    exitPoint = mirExit
                )
            )
        }
    }

    fun updateObjectParamsRealistically(obj: EmbroideryObject, newParams: StitchParams): EmbroideryObject {
        if (obj.geometry !is ObjectGeometry.RawStitchBlock) {
            return regenerate(obj.copy(params = newParams))
        }

        val oldParams = obj.params
        // 1. إذا تغير نوع الغرزة على بلوك غرز مستورد (DST/DSB/EMP)، نحوله إلى كائن فعلي قابل للتوليد بالنوع المطلوب
        if (newParams.stitchType != oldParams.stitchType) {
            val pts = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }.map { PointMm(it.x, it.y) }
                .ifEmpty { obj.geometry.stitches }
            if (pts.size >= 3) {
                val hull = convexHullPoints(pts)
                val targetGeom = when (newParams.stitchType) {
                    StitchType.TATAMI, StitchType.SATIN, StitchType.CHENILLE_MOSS, StitchType.APPLIQUE, StitchType.ZIGZAG -> {
                        if (hull.size >= 3) ObjectGeometry.ClosedShape(hull) else ObjectGeometry.OpenShape(pts)
                    }
                    StitchType.CHENILLE_CHAIN -> {
                        if (hull.size >= 3) ObjectGeometry.ClosedShape(hull) else ObjectGeometry.OpenShape(pts)
                    }
                    StitchType.RUN, StitchType.TRIPLE_RUN, StitchType.MOTIF_RUN -> {
                        val stride = max(1, pts.size / 64)
                        val sampled = pts.filterIndexed { idx, _ -> idx % stride == 0 || idx == pts.lastIndex }
                        ObjectGeometry.OpenShape(if (sampled.size >= 2) sampled else pts)
                    }
                }
                return regenerate(obj.copy(geometry = targetGeom, params = newParams))
            }
        }

        // 2. تعديل الكثافة (stitchSpacingMm) أو طول الغرزة (stitchLengthMm) على الغرز المستوردة بواقعية
        var workingStitches = obj.cachedStitches.ifEmpty {
            obj.geometry.stitches.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, obj.colorIndex) }
        }
        val spacingDelta = newParams.stitchSpacingMm - oldParams.stitchSpacingMm
        if (abs(spacingDelta) >= 0.03f && workingStitches.size >= 4) {
            workingStitches = if (spacingDelta > 0f) {
                // زيادة المسافة => خف الغرز بنسبة واقعية
                val ratio = (oldParams.stitchSpacingMm / newParams.stitchSpacingMm.coerceAtLeast(0.25f)).coerceIn(0.25f, 0.96f)
                val stride = (1f / ratio).roundToInt().coerceIn(2, 5)
                val thinned = ArrayList<StitchPoint>(workingStitches.size)
                var normRun = 0
                for (i in workingStitches.indices) {
                    val s = workingStitches[i]
                    if (s.kind != StitchKind.NORMAL || i == 0 || i == workingStitches.lastIndex) {
                        thinned.add(s)
                        normRun = 0
                    } else {
                        if (normRun % stride == 0) thinned.add(s)
                        normRun++
                    }
                }
                thinned
            } else {
                // تقليل المسافة => زيادة نعومة وكثافة الغرز
                val maxSeg = (newParams.stitchSpacingMm * 4.5f).coerceIn(1.4f, 3.6f)
                val dense = ArrayList<StitchPoint>(workingStitches.size * 2)
                for (i in workingStitches.indices) {
                    val cur = workingStitches[i]
                    if (i == 0 || cur.kind != StitchKind.NORMAL || workingStitches[i - 1].kind != StitchKind.NORMAL) {
                        dense.add(cur)
                    } else {
                        val prev = dense.last()
                        val d = hypot(cur.x - prev.x, cur.y - prev.y)
                        if (d > maxSeg && d <= 20f) {
                            val steps = ceil(d / maxSeg).toInt().coerceIn(2, 6)
                            for (s in 1..steps) {
                                val t = s.toFloat() / steps.toFloat()
                                dense.add(cur.copy(x = prev.x + (cur.x - prev.x) * t, y = prev.y + (cur.y - prev.y) * t))
                            }
                        } else {
                            dense.add(cur)
                        }
                    }
                }
                dense
            }
        }

        val lengthDelta = newParams.stitchLengthMm - oldParams.stitchLengthMm
        if (abs(lengthDelta) >= 0.25f && workingStitches.size >= 4) {
            val targetLen = newParams.stitchLengthMm.coerceIn(1.2f, 9.0f)
            workingStitches = if (lengthDelta < 0f) {
                val subdivided = ArrayList<StitchPoint>(workingStitches.size)
                for (i in workingStitches.indices) {
                    val cur = workingStitches[i]
                    if (i == 0 || cur.kind != StitchKind.NORMAL || workingStitches[i - 1].kind != StitchKind.NORMAL) {
                        subdivided.add(cur)
                    } else {
                        val prev = subdivided.last()
                        val d = hypot(cur.x - prev.x, cur.y - prev.y)
                        if (d > targetLen && d <= 18f) {
                            val steps = ceil(d / targetLen).toInt().coerceIn(2, 6)
                            for (s in 1..steps) {
                                val t = s.toFloat() / steps.toFloat()
                                subdivided.add(cur.copy(x = prev.x + (cur.x - prev.x) * t, y = prev.y + (cur.y - prev.y) * t))
                            }
                        } else {
                            subdivided.add(cur)
                        }
                    }
                }
                subdivided
            } else {
                thinPointsAlongRun(workingStitches, minStepMm = (targetLen * 0.45f).coerceIn(0.6f, 2.5f), mergeCollinearMaxMm = targetLen)
            }
        }

        // 3. بطانة إضافية عند تفعيلها على بلوك مستورد
        if (newParams.underlay1 != oldParams.underlay1 && newParams.underlay1 != UnderlayType.NONE) {
            val hull = coveragePolygonOfObject(obj)
            if (hull.size >= 3) {
                val uStitches = generateUnderlay(hull, newParams, obj.colorIndex)
                if (uStitches.isNotEmpty()) {
                    workingStitches = uStitches + workingStitches
                }
            }
        }

        // 4. تثبيت غرز الأمان (Tie-In / Tie-Off) عند تفعيله
        if (newParams.tieInOut && !oldParams.tieInOut && workingStitches.count { it.kind == StitchKind.NORMAL } >= 3) {
            workingStitches = applyTieInOutLockStitches(workingStitches, obj.colorIndex)
        }

        return obj.copy(
            geometry = ObjectGeometry.RawStitchBlock(workingStitches.map { PointMm(it.x, it.y) }),
            params = newParams,
            cachedStitches = workingStitches
        )
    }

    fun hitTest(obj: EmbroideryObject, pointMm: PointMm, toleranceMm: Float = 3.5f): Boolean {
        if (!obj.visible) return false
        val b = boundsOfObject(obj)
        val inBox = pointMm.x >= b.left - toleranceMm &&
            pointMm.x <= b.right + toleranceMm &&
            pointMm.y >= b.top - toleranceMm &&
            pointMm.y <= b.bottom + toleranceMm
        if (!inBox) return false

        return when (val g = obj.geometry) {
            is ObjectGeometry.ClosedShape -> pointInPolygon(pointMm, g.points) || nearPolyline(pointMm, g.points + g.points.first(), toleranceMm)
            is ObjectGeometry.OpenShape -> nearPolyline(pointMm, g.points, toleranceMm)
            is ObjectGeometry.ColumnPairs -> nearPolyline(pointMm, g.railA, toleranceMm + 3f) || nearPolyline(pointMm, g.railB, toleranceMm + 3f)
            is ObjectGeometry.LetteringShape -> inBox
            is ObjectGeometry.RawStitchBlock -> inBox
        }
    }

    private fun pointInPolygon(p: PointMm, poly: List<PointMm>): Boolean {
        if (poly.size < 3) return false
        var inside = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            if (((pi.y > p.y) != (pj.y > p.y)) &&
                (p.x < (pj.x - pi.x) * (p.y - pi.y) / ((pj.y - pi.y).takeIf { abs(it) > 1e-5f } ?: 1e-5f) + pi.x)
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    private fun nearPolyline(p: PointMm, pts: List<PointMm>, tol: Float): Boolean {
        for (i in 0 until pts.size - 1) {
            if (distPointToSegment(p, pts[i], pts[i + 1]) <= tol) return true
        }
        return false
    }

    fun distPointToSegment(p: PointMm, a: PointMm, b: PointMm): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-5f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    fun createRectangle(left: Float, top: Float, right: Float, bottom: Float): List<PointMm> {
        val l = min(left, right)
        val r = max(left, right)
        val t = min(top, bottom)
        val b = max(top, bottom)
        return listOf(PointMm(l, t), PointMm(r, t), PointMm(r, b), PointMm(l, b))
    }

    fun createEllipse(center: PointMm, rx: Float, ry: Float, segments: Int = 36): List<PointMm> {
        return (0 until segments).map { i ->
            val a = (i.toFloat() / segments) * 2f * PI.toFloat()
            PointMm(center.x + cos(a) * rx, center.y + sin(a) * ry)
        }
    }

    fun createStar(center: PointMm, outerR: Float, innerR: Float, points: Int = 5): List<PointMm> {
        val total = points * 2
        return (0 until total).map { i ->
            val r = if (i % 2 == 0) outerR else innerR
            val a = (i.toFloat() / total) * 2f * PI.toFloat() - (PI.toFloat() / 2f)
            PointMm(center.x + cos(a) * r, center.y + sin(a) * r)
        }
    }

    fun createHeart(center: PointMm, sizeMm: Float, segments: Int = 36): List<PointMm> {
        val scale = sizeMm / 32f
        return (0 until segments).map { i ->
            val t = (i.toFloat() / segments) * 2f * PI.toFloat()
            val x = 16f * sin(t) * sin(t) * sin(t)
            val y = -(13f * cos(t) - 5f * cos(2 * t) - 2f * cos(3 * t) - cos(4 * t))
            PointMm(center.x + x * scale, center.y + y * scale)
        }
    }

    /**
     * O(N) fast translation during drag gestures without recomputing polygon scanlines.
     */
    fun translateObjectFast(obj: EmbroideryObject, dx: Float, dy: Float): EmbroideryObject {
        return obj.copy(
            geometry = translateGeometry(obj.geometry, dx, dy),
            entryPoint = obj.entryPoint?.let { PointMm(it.x + dx, it.y + dy) },
            exitPoint = obj.exitPoint?.let { PointMm(it.x + dx, it.y + dy) },
            cachedStitches = obj.cachedStitches.map { s -> s.copy(x = s.x + dx, y = s.y + dy) }
        )
    }

    /**
     * Reduces stitch density by [reductionPercent] (e.g. 10..60%) and filters micro-stitches shorter than [minStitchMm].
     * When [chenilleMode] is true (default), converts and thins stitches into authentic Chenille stitches
     * (`CHENILLE_MOSS` / `CHENILLE_CHAIN` or explicit [targetChenilleType]) while preserving islands and start/end order.
     */
    fun thinObjectDensity(
        obj: EmbroideryObject,
        reductionPercent: Float,
        minStitchMm: Float = 0.55f,
        stripUnderlayIfAggressive: Boolean = true,
        chenilleMode: Boolean = true,
        targetChenilleType: StitchType? = null
    ): EmbroideryObject {
        val pct = reductionPercent.coerceIn(5f, 70f)
        val resolvedType: StitchType = if (chenilleMode) {
            targetChenilleType ?: when {
                obj.params.stitchType == StitchType.CHENILLE_CHAIN ||
                    obj.params.stitchType == StitchType.RUN ||
                    obj.params.stitchType == StitchType.TRIPLE_RUN ||
                    obj.params.stitchType == StitchType.MOTIF_RUN -> StitchType.CHENILLE_CHAIN
                obj.geometry is ObjectGeometry.OpenShape &&
                    obj.params.stitchType != StitchType.CHENILLE_MOSS -> StitchType.CHENILLE_CHAIN
                else -> StitchType.CHENILLE_MOSS
            }
        } else {
            obj.params.stitchType
        }

        if (obj.geometry is ObjectGeometry.RawStitchBlock) {
            val srcStitches = obj.cachedStitches.ifEmpty {
                obj.geometry.stitches.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, obj.colorIndex) }
            }
            val origNormalCount = srcStitches.count { it.kind == StitchKind.NORMAL }
            if (origNormalCount <= 3) {
                return if (chenilleMode && obj.params.stitchType != resolvedType) {
                    obj.copy(params = obj.params.copy(stitchType = resolvedType))
                } else obj
            }

            if (!chenilleMode) {
                val raw = obj.geometry.stitches
                val kept = mutableListOf<PointMm>()
                kept.add(raw.first())
                val effectiveMinMm = max(minStitchMm, 0.35f + (pct / 100f) * 1.45f)
                val skipStride = if (pct >= 45f) 3 else if (pct >= 25f) 2 else 1
                var sinceKept = 0
                for (i in 1 until raw.size - 1) {
                    val prev = kept.last()
                    val cur = raw[i]
                    val dist = hypot(cur.x - prev.x, cur.y - prev.y)
                    sinceKept++
                    if (dist >= effectiveMinMm && (skipStride == 1 || sinceKept >= skipStride || dist >= 3.0f)) {
                        kept.add(cur)
                        sinceKept = 0
                    }
                }
                kept.add(raw.last())
                return regenerate(obj.copy(geometry = ObjectGeometry.RawStitchBlock(kept)))
            }

            // Partition into contiguous islands on explicit JUMP/TRIM or >5mm spatial breaks
            data class RawIsland(val pts: List<PointMm>, val sepKind: StitchKind?)
            val islands = mutableListOf<RawIsland>()
            var curPts = mutableListOf<PointMm>()
            var pendingSep: StitchKind? = null
            var prevNormalPt: PointMm? = null
            for (s in srcStitches) {
                when (s.kind) {
                    StitchKind.JUMP, StitchKind.TRIM -> {
                        if (curPts.isNotEmpty()) {
                            islands.add(RawIsland(curPts, pendingSep))
                            curPts = mutableListOf()
                            prevNormalPt = null
                        }
                        if (s.kind == StitchKind.TRIM || pendingSep == null) {
                            pendingSep = s.kind
                        }
                    }
                    StitchKind.END, StitchKind.COLOR_CHANGE -> Unit
                    StitchKind.NORMAL -> {
                        val pt = PointMm(s.x, s.y)
                        val prev = prevNormalPt
                        if (prev != null && hypot(pt.x - prev.x, pt.y - prev.y) >= 5.5f && curPts.size >= 2) {
                            islands.add(RawIsland(curPts, pendingSep))
                            curPts = mutableListOf()
                            pendingSep = StitchKind.JUMP
                        }
                        curPts.add(pt)
                        prevNormalPt = pt
                    }
                }
            }
            if (curPts.isNotEmpty()) {
                islands.add(RawIsland(curPts, pendingSep))
            }
            if (islands.isEmpty()) return obj

            val targetTotal = (origNormalCount * (1f - pct / 100f)).roundToInt()
                .coerceAtLeast(min(origNormalCount, 3))
                .let { desired -> if (origNormalCount >= 6) min(desired, origNormalCount - 1) else desired }
            val totalIslandNormals = islands.sumOf { it.pts.size }.coerceAtLeast(1)

            val rebuiltStitches = ArrayList<StitchPoint>(targetTotal + islands.size)
            val rebuiltNormals = ArrayList<PointMm>(targetTotal)

            for ((idx, island) in islands.withIndex()) {
                val pts = island.pts
                if (pts.isEmpty()) continue
                if (idx > 0 && rebuiltStitches.isNotEmpty()) {
                    val sep = island.sepKind ?: StitchKind.JUMP
                    rebuiltStitches.add(StitchPoint(pts.first().x, pts.first().y, sep, obj.colorIndex))
                }

                val proportionalBudget = ((pts.size.toFloat() / totalIslandNormals) * targetTotal).roundToInt()
                val islandBudget = proportionalBudget.coerceIn(min(pts.size, 2), max(2, pts.size - (if (pts.size >= 6) 1 else 0)))

                val islandStitches: List<StitchPoint> = when {
                    pts.size == 1 -> listOf(StitchPoint(pts[0].x, pts[0].y, StitchKind.NORMAL, obj.colorIndex))
                    islandBudget < 6 -> {
                        val takeCount = min(pts.size, islandBudget).coerceAtLeast(2)
                        val out = ArrayList<StitchPoint>(takeCount)
                        for (k in 0 until takeCount) {
                            val srcIdx = if (takeCount == 1) 0 else ((k.toFloat() / (takeCount - 1)) * (pts.size - 1)).roundToInt()
                            val p = pts[srcIdx]
                            out.add(StitchPoint(p.x, p.y, StitchKind.NORMAL, obj.colorIndex))
                        }
                        out
                    }
                    resolvedType == StitchType.CHENILLE_CHAIN -> {
                        val effectiveMin = max(minStitchMm, 0.40f + (pct / 100f) * 1.25f)
                        val simplified = mutableListOf(pts.first())
                        for (i in 1 until pts.lastIndex) {
                            val p = pts[i]
                            if (hypot(p.x - simplified.last().x, p.y - simplified.last().y) >= effectiveMin) {
                                simplified.add(p)
                            }
                        }
                        simplified.add(pts.last())
                        val maxSegsByBudget = ((islandBudget - 1) / 5).coerceAtLeast(1)
                        val len = polylineLength(simplified)
                        val desiredPitch = max(1.7f, 2.0f + (pct / 100f) * 3.0f).coerceIn(1.7f, 6.5f)
                        val segsByPitch = max(1, (len / desiredPitch).roundToInt())
                        val segs = min(maxSegsByBudget, segsByPitch).coerceAtLeast(1)
                        val backbone = if (segs == 1) {
                            listOf(simplified.first(), simplified.last())
                        } else {
                            resamplePolyline(simplified, segs)
                        }
                        val loopW = (0.55f + (pct / 100f) * 0.25f).coerceIn(0.48f, 0.90f)
                        val chain = ArrayList<StitchPoint>(backbone.size * 5)
                        chain.add(StitchPoint(pts.first().x, pts.first().y, StitchKind.NORMAL, obj.colorIndex))
                        for (bi in 0 until backbone.size - 1) {
                            val a = backbone[bi]
                            val b = backbone[bi + 1]
                            val dx = b.x - a.x
                            val dy = b.y - a.y
                            val segLen = hypot(dx, dy)
                            if (segLen < 0.05f) continue
                            val ux = dx / segLen
                            val uy = dy / segLen
                            val nx = -uy
                            val ny = ux
                            val mx = (a.x + b.x) * 0.5f
                            val my = (a.y + b.y) * 0.5f
                            chain.add(StitchPoint(mx + nx * loopW, my + ny * loopW, StitchKind.NORMAL, obj.colorIndex))
                            chain.add(StitchPoint(b.x + ux * (segLen * 0.12f), b.y + uy * (segLen * 0.12f), StitchKind.NORMAL, obj.colorIndex))
                            chain.add(StitchPoint(mx - nx * loopW, my - ny * loopW, StitchKind.NORMAL, obj.colorIndex))
                            chain.add(StitchPoint(a.x + ux * (segLen * 0.24f), a.y + uy * (segLen * 0.24f), StitchKind.NORMAL, obj.colorIndex))
                            val endX = if (bi == backbone.lastIndex - 1) pts.last().x else b.x
                            val endY = if (bi == backbone.lastIndex - 1) pts.last().y else b.y
                            chain.add(StitchPoint(endX, endY, StitchKind.NORMAL, obj.colorIndex))
                        }
                        if (chain.size == 1) {
                            chain.add(StitchPoint(pts.last().x, pts.last().y, StitchKind.NORMAL, obj.colorIndex))
                        }
                        chain
                    }
                    else -> {
                        // CHENILLE_MOSS tufts distributed across preserved traversal path
                        val centers = (islandBudget / 3).coerceIn(2, pts.size)
                        val kept = ArrayList<PointMm>(centers)
                        var lastAddedIdx = -1
                        for (k in 0 until centers) {
                            val targetIdx = if (centers == 1) 0 else ((k.toFloat() / (centers - 1)) * (pts.size - 1)).roundToInt()
                            val safeIdx = targetIdx.coerceIn(lastAddedIdx + 1, pts.lastIndex - (centers - 1 - k))
                            kept.add(pts[safeIdx])
                            lastAddedIdx = safeIdx
                        }
                        kept[0] = pts.first()
                        kept[kept.lastIndex] = pts.last()

                        val tuftR = (1.10f + (pct / 100f) * 0.90f).coerceIn(0.90f, 2.2f)
                        val mossOut = ArrayList<StitchPoint>(kept.size * 3)
                        for ((kIdx, pt) in kept.withIndex()) {
                            val a = kIdx * 1.35f
                            val l1 = StitchPoint(pt.x + cos(a) * tuftR, pt.y + sin(a) * tuftR, StitchKind.NORMAL, obj.colorIndex)
                            val l2 = StitchPoint(pt.x - cos(a + 1.0f) * tuftR * 0.7f, pt.y - sin(a + 1.0f) * tuftR * 0.7f, StitchKind.NORMAL, obj.colorIndex)
                            val anchor = StitchPoint(pt.x, pt.y, StitchKind.NORMAL, obj.colorIndex)
                            if (kIdx == kept.lastIndex) {
                                mossOut.add(l1)
                                mossOut.add(l2)
                                mossOut.add(anchor)
                            } else {
                                mossOut.add(anchor)
                                mossOut.add(l1)
                                mossOut.add(l2)
                            }
                        }
                        mossOut
                    }
                }

                for (st in islandStitches) {
                    rebuiltStitches.add(st)
                    if (st.kind == StitchKind.NORMAL) {
                        rebuiltNormals.add(PointMm(st.x, st.y))
                    }
                }
            }

            if (rebuiltNormals.size < 2) return obj
            val nextSpacing = (max(obj.params.stitchSpacingMm, 1.05f) / (1f - pct / 100f)).coerceIn(0.95f, 3.60f)
            val nextLength = (max(obj.params.stitchLengthMm, 2.2f) * (1f + pct / 120f)).coerceIn(1.8f, 6.50f)
            return obj.copy(
                geometry = ObjectGeometry.RawStitchBlock(rebuiltNormals),
                params = obj.params.copy(
                    stitchType = resolvedType,
                    stitchSpacingMm = nextSpacing,
                    stitchLengthMm = nextLength,
                    underlay1 = if (stripUnderlayIfAggressive && pct >= 35f) UnderlayType.NONE else obj.params.underlay1,
                    underlay2 = if (stripUnderlayIfAggressive && pct >= 20f) UnderlayType.NONE else obj.params.underlay2,
                    reverseStitchPath = false
                ),
                entryPoint = rebuiltNormals.first(),
                exitPoint = rebuiltNormals.last(),
                cachedStitches = rebuiltStitches
            )
        }

        val beforeCount = obj.stitchCount
        val targetMax = (beforeCount * (1f - pct / 100f)).roundToInt()
            .coerceAtLeast(3)
            .let { desired -> if (beforeCount >= 12) min(desired, beforeCount - 1) else desired }
        val scaleFactor = 1f / (1f - pct / 100f)

        var newSpacing = if (chenilleMode && resolvedType == StitchType.CHENILLE_MOSS) {
            (max(obj.params.stitchSpacingMm, 1.05f) * scaleFactor).coerceIn(0.90f, 3.60f)
        } else if (chenilleMode && resolvedType == StitchType.CHENILLE_CHAIN) {
            obj.params.stitchSpacingMm.coerceIn(0.85f, 3.60f)
        } else {
            (obj.params.stitchSpacingMm * scaleFactor).coerceIn(0.30f, 2.50f)
        }

        var newLength = if (chenilleMode && resolvedType == StitchType.CHENILLE_CHAIN) {
            (max(obj.params.stitchLengthMm, 2.2f) * (1f + pct / 110f)).coerceIn(1.6f, 6.5f)
        } else if (!chenilleMode && (resolvedType == StitchType.RUN || resolvedType == StitchType.TRIPLE_RUN)) {
            (obj.params.stitchLengthMm * (1f + pct / 180f)).coerceIn(1.5f, 9.0f)
        } else {
            obj.params.stitchLengthMm
        }

        var newUnderlay1 = if (stripUnderlayIfAggressive && pct >= 35f) {
            UnderlayType.NONE
        } else {
            obj.params.underlay1
        }
        val newUnderlay2 = if ((stripUnderlayIfAggressive && pct >= 20f) || chenilleMode) {
            UnderlayType.NONE
        } else {
            obj.params.underlay2
        }

        var regen = regenerate(
            obj.copy(
                params = obj.params.copy(
                    stitchType = resolvedType,
                    stitchSpacingMm = newSpacing,
                    stitchLengthMm = newLength,
                    underlay1 = newUnderlay1,
                    underlay2 = newUnderlay2
                )
            )
        )

        if (beforeCount >= 12) {
            var guard = 0
            while (regen.stitchCount > targetMax && guard < 6) {
                guard++
                if (resolvedType == StitchType.CHENILLE_CHAIN) {
                    newLength = (newLength * 1.22f).coerceAtMost(6.5f)
                } else {
                    newSpacing = (newSpacing * 1.24f).coerceAtMost(if (chenilleMode) 3.6f else 2.5f)
                }
                if (guard >= 2 && stripUnderlayIfAggressive) {
                    newUnderlay1 = UnderlayType.NONE
                }
                regen = regenerate(
                    obj.copy(
                        params = obj.params.copy(
                            stitchType = resolvedType,
                            stitchSpacingMm = newSpacing,
                            stitchLengthMm = newLength,
                            underlay1 = newUnderlay1,
                            underlay2 = newUnderlay2
                        )
                    )
                )
            }
        }
        return regen
    }

    /**
     * Splits an EmbroideryObject or RawStitchBlock into two halves along [verticalSplit] axis
     * while preserving the exact original entryPoint on Part 1 and exitPoint on Part 2.
     */
    fun splitObjectPreservingStartEnd(
        obj: EmbroideryObject,
        verticalSplit: Boolean,
        splitCoordMm: Float,
        part1Suffix: String,
        part2Suffix: String
    ): Pair<EmbroideryObject?, EmbroideryObject?> {
        val stitches = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
        if (stitches.size < 4) return obj to null

        val originalStart = obj.entryPoint ?: PointMm(stitches.first().x, stitches.first().y)
        val originalEnd = obj.exitPoint ?: PointMm(stitches.last().x, stitches.last().y)

        val part1Pts = mutableListOf<PointMm>()
        val part2Pts = mutableListOf<PointMm>()
        for (s in stitches) {
            val v = if (verticalSplit) s.x else s.y
            if (v <= splitCoordMm) {
                part1Pts.add(PointMm(s.x, s.y))
            } else {
                part2Pts.add(PointMm(s.x, s.y))
            }
        }

        if (part1Pts.size < 2) return null to obj
        if (part2Pts.size < 2) return obj to null

        val preservedType = if (obj.params.stitchType.isChenille) obj.params.stitchType else StitchType.CHENILLE_MOSS

        // Preserve original start on Part 1 and original end on Part 2
        val p1 = regenerate(
            EmbroideryObject(
                id = "${obj.id}_p1",
                name = "${obj.name} $part1Suffix",
                toolLabel = obj.toolLabel,
                colorIndex = obj.colorIndex,
                geometry = ObjectGeometry.RawStitchBlock(part1Pts),
                params = obj.params.copy(stitchType = preservedType),
                entryPoint = originalStart,
                exitPoint = part1Pts.last(),
                visible = obj.visible,
                locked = obj.locked
            )
        )
        val p2 = regenerate(
            EmbroideryObject(
                id = "${obj.id}_p2",
                name = "${obj.name} $part2Suffix",
                toolLabel = obj.toolLabel,
                colorIndex = obj.colorIndex,
                geometry = ObjectGeometry.RawStitchBlock(part2Pts),
                params = obj.params.copy(stitchType = preservedType),
                entryPoint = part2Pts.first(),
                exitPoint = originalEnd,
                visible = obj.visible,
                locked = obj.locked
            )
        )
        return p1 to p2
    }

    /**
     * Splits an entire DesignDocument into Part 1 & Part 2 (e.g. for multi-hoop or separate sections),
     * preserving the original Start Point on Part 1 and End Point on Part 2.
     */
    fun splitDesignPreservingStartEnd(
        doc: com.example.model.DesignDocument,
        verticalSplit: Boolean,
        splitAtCenter: Boolean = true,
        arabicUi: Boolean = true
    ): Pair<com.example.model.DesignDocument, com.example.model.DesignDocument> {
        val bounds = doc.bounds
        val splitCoord = if (splitAtCenter) {
            if (verticalSplit) bounds.centerX else bounds.centerY
        } else 0f

        val originalStart = doc.effectiveStartPoint
        val originalEnd = doc.effectiveEndPoint

        val part1Objs = mutableListOf<EmbroideryObject>()
        val part2Objs = mutableListOf<EmbroideryObject>()

        val suf1 = if (arabicUi) "(جزء ١)" else "(Part 1)"
        val suf2 = if (arabicUi) "(جزء ٢)" else "(Part 2)"

        for (obj in doc.objects) {
            val b = boundsOfObject(obj)
            val minV = if (verticalSplit) b.left else b.top
            val maxV = if (verticalSplit) b.right else b.bottom
            when {
                maxV <= splitCoord -> part1Objs.add(obj)
                minV >= splitCoord -> part2Objs.add(obj)
                else -> {
                    val (o1, o2) = splitObjectPreservingStartEnd(obj, verticalSplit, splitCoord, suf1, suf2)
                    if (o1 != null) part1Objs.add(o1)
                    if (o2 != null) part2Objs.add(o2)
                }
            }
        }

        val doc1Name = doc.name.substringBeforeLast(".") + (if (arabicUi) "_جزء1.EMB" else "_Part1.EMB")
        val doc2Name = doc.name.substringBeforeLast(".") + (if (arabicUi) "_جزء2.EMB" else "_Part2.EMB")

        val part1End = part1Objs.lastOrNull()?.cachedStitches?.lastOrNull()?.let { PointMm(it.x, it.y) }
            ?: originalStart
        val part2Start = part2Objs.firstOrNull()?.cachedStitches?.firstOrNull()?.let { PointMm(it.x, it.y) }
            ?: originalEnd

        val doc1 = doc.copy(
            id = "${doc.id}_part1_${System.currentTimeMillis()}",
            name = doc1Name,
            objects = part1Objs,
            startEndMode = com.example.model.StartEndMode.AUTO_FIRST_LAST,
            startAnchor = originalStart,
            endAnchor = part1End,
            isDirty = true
        )
        val doc2 = doc.copy(
            id = "${doc.id}_part2_${System.currentTimeMillis()}",
            name = doc2Name,
            objects = part2Objs,
            startEndMode = com.example.model.StartEndMode.AUTO_FIRST_LAST,
            startAnchor = part2Start,
            endAnchor = originalEnd,
            isDirty = true
        )
        return doc1 to doc2
    }

    /**
     * Sets both Start (Entry) and End (Exit) points of the design to the exact coordinate of the last stitch.
     */
    fun applyStartEndAtLastStitch(doc: com.example.model.DesignDocument): com.example.model.DesignDocument {
        val visibleObjs = doc.objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
        if (visibleObjs.isEmpty()) return doc
        val lastStitch = visibleObjs.last().cachedStitches.lastOrNull { it.kind == StitchKind.NORMAL }
            ?: visibleObjs.last().cachedStitches.last()
        val lastPt = PointMm(lastStitch.x, lastStitch.y)

        val updatedObjects = doc.objects.mapIndexed { idx, obj ->
            when {
                obj.id == visibleObjs.first().id && obj.id == visibleObjs.last().id ->
                    obj.copy(entryPoint = lastPt, exitPoint = lastPt)
                obj.id == visibleObjs.first().id ->
                    obj.copy(entryPoint = lastPt)
                obj.id == visibleObjs.last().id ->
                    obj.copy(exitPoint = lastPt)
                else -> obj
            }
        }

        return doc.copy(
            objects = updatedObjects,
            startEndMode = com.example.model.StartEndMode.AT_LAST_STITCH,
            startAnchor = lastPt,
            endAnchor = lastPt,
            isDirty = true
        )
    }

    fun applyStartEndMode(
        doc: com.example.model.DesignDocument,
        mode: com.example.model.StartEndMode
    ): com.example.model.DesignDocument {
        return when (mode) {
            com.example.model.StartEndMode.AT_LAST_STITCH ->
                applyStartEndAtLastStitch(doc).copy(
                    lockedStartDirection = null,
                    leadInJumpOffsetMm = null
                )
            com.example.model.StartEndMode.CENTER_HOOP -> {
                val center = PointMm(0f, 0f)
                doc.copy(
                    startEndMode = mode,
                    startAnchor = center,
                    endAnchor = center,
                    leadInJumpOffsetMm = null,
                    lockedStartDirection = null,
                    isDirty = true
                )
            }
            com.example.model.StartEndMode.AUTO_FIRST_LAST -> {
                doc.copy(
                    startEndMode = mode,
                    startAnchor = null,
                    endAnchor = null,
                    objects = doc.objects.map { it.copy(entryPoint = null, exitPoint = null) },
                    isDirty = true
                )
            }
        }
    }

    /**
     * Synchronizes startAnchor and endAnchor whenever objects change.
     * When startEndMode == AT_LAST_STITCH, guarantees both Start and End remain pinned
     * to the actual current last stitch of the remaining/moved drawing.
     */
    fun syncStartEndAnchors(doc: com.example.model.DesignDocument): com.example.model.DesignDocument {
        if (doc.startEndMode != com.example.model.StartEndMode.AT_LAST_STITCH) return doc
        val lastPt = doc.currentLastStitch
        return doc.copy(
            startAnchor = lastPt,
            endAnchor = lastPt
        )
    }

    /**
     * Splits an object into separate sub-objects wherever stitches jump by >= [jumpGapMm]
     * or contain explicit JUMP/TRIM commands.
     */
    fun splitObjectIntoJumpParts(
        obj: EmbroideryObject,
        jumpGapMm: Float = 5.0f,
        arabicUi: Boolean = true
    ): List<EmbroideryObject> {
        val stitches = obj.cachedStitches
        if (stitches.size < 4) return listOf(obj)

        val clusters = mutableListOf<MutableList<PointMm>>()
        val clusterTrimBefore = mutableListOf<Boolean>()
        var current = mutableListOf<PointMm>()
        var nextClusterTrim = obj.trimBeforeEntry

        for (i in stitches.indices) {
            val s = stitches[i]
            val p = PointMm(s.x, s.y)
            if (s.kind == StitchKind.JUMP || s.kind == StitchKind.TRIM) {
                if (s.kind == StitchKind.TRIM) {
                    nextClusterTrim = true
                }
                if (current.size >= 2) {
                    clusters.add(current)
                    clusterTrimBefore.add(nextClusterTrim)
                    current = mutableListOf()
                    nextClusterTrim = (s.kind == StitchKind.TRIM)
                }
                continue
            }
            if (current.isNotEmpty()) {
                val prev = current.last()
                val d = hypot(p.x - prev.x, p.y - prev.y)
                if (d >= jumpGapMm) {
                    if (current.size >= 2) {
                        clusters.add(current)
                        clusterTrimBefore.add(nextClusterTrim)
                        nextClusterTrim = false
                    }
                    current = mutableListOf()
                }
            }
            current.add(p)
        }
        if (current.size >= 2) {
            clusters.add(current)
            clusterTrimBefore.add(nextClusterTrim)
        }

        if (clusters.size <= 1) return listOf(obj)

        val labelPrefix = if (arabicUi) "جزء" else "Part"
        val preservedType = if (obj.params.stitchType.isChenille) obj.params.stitchType else StitchType.CHENILLE_MOSS
        return clusters.mapIndexed { idx, pts ->
            regenerate(
                EmbroideryObject(
                    id = "${obj.id}_sub_${idx + 1}_${System.nanoTime()}",
                    name = "${obj.name} ($labelPrefix ${idx + 1})",
                    toolLabel = obj.toolLabel,
                    colorIndex = obj.colorIndex,
                    geometry = ObjectGeometry.RawStitchBlock(pts),
                    params = obj.params.copy(stitchType = preservedType),
                    visible = obj.visible,
                    locked = obj.locked,
                    trimBeforeEntry = clusterTrimBefore.getOrElse(idx) { false }
                )
            )
        }
    }

    data class PartExtractionResult(
        val remainingObjects: List<EmbroideryObject>,
        val isolatedPart: EmbroideryObject
    )

    /**
     * Extracts stitches inside [rect] from [obj] into an independent [isolatedPart] object,
     * keeping all outside contiguous segments clean without bridging lines across the removed region.
     */
    fun extractPartInRect(
        obj: EmbroideryObject,
        rect: RectMm,
        partName: String
    ): PartExtractionResult? = extractPartByPredicate(obj, partName) { x, y ->
        x in rect.left..rect.right && y in rect.top..rect.bottom
    }

    /**
     * Extracts stitches strictly inside the closed manual [contour] polygon from [obj]
     * using exact point-in-polygon testing, keeping outside segments clean.
     */
    fun extractPartInContour(
        obj: EmbroideryObject,
        contour: List<PointMm>,
        partName: String
    ): PartExtractionResult? {
        val openPoly = if (contour.size > 1 && contour.first() == contour.last()) contour.dropLast(1) else contour
        if (openPoly.size < 3) return null
        val polyBounds = boundsOfPoints(openPoly)
        return extractPartByPredicate(obj, partName) { x, y ->
            x >= polyBounds.left && x <= polyBounds.right &&
                y >= polyBounds.top && y <= polyBounds.bottom &&
                com.example.selection.WilcomStudioAutoInnerEngine.isPointInPolygon(x, y, openPoly)
        }
    }

    private fun extractPartByPredicate(
        obj: EmbroideryObject,
        partName: String,
        insidePredicate: (Float, Float) -> Boolean
    ): PartExtractionResult? {
        val stitches = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
        if (stitches.size < 2) return null

        val insideFlags = BooleanArray(stitches.size) { idx ->
            val s = stitches[idx]
            insidePredicate(s.x, s.y)
        }
        var insideCount = 0
        for (f in insideFlags) if (f) insideCount++
        if (insideCount == 0 || insideCount == stitches.size) return null

        val insideSegments = mutableListOf<List<PointMm>>()
        val outsideSegments = mutableListOf<List<PointMm>>()

        var curPts = mutableListOf<PointMm>()
        var curInside = insideFlags[0]

        for (i in stitches.indices) {
            val s = stitches[i]
            val p = PointMm(s.x, s.y)
            val isIn = insideFlags[i]
            if (isIn == curInside) {
                curPts.add(p)
            } else {
                if (curInside) {
                    if (curPts.isNotEmpty()) insideSegments.add(curPts)
                } else if (curPts.size >= 2) {
                    outsideSegments.add(curPts)
                }
                curPts = mutableListOf(p)
                curInside = isIn
            }
        }
        if (curInside) {
            if (curPts.isNotEmpty()) insideSegments.add(curPts)
        } else if (curPts.size >= 2) {
            outsideSegments.add(curPts)
        }

        if (insideSegments.isEmpty()) return null

        // Build isolated stitches while inserting JUMP markers between disconnected inside segments > 6mm apart
        val isolatedCached = ArrayList<StitchPoint>(insideCount + insideSegments.size)
        val isolatedRaw = ArrayList<PointMm>(insideCount)
        for ((segIdx, seg) in insideSegments.withIndex()) {
            if (segIdx > 0 && isolatedCached.isNotEmpty()) {
                val prevEnd = isolatedCached.last()
                val nextStart = seg.first()
                if (hypot(nextStart.x - prevEnd.x, nextStart.y - prevEnd.y) > 6.0f) {
                    isolatedCached.add(StitchPoint(nextStart.x, nextStart.y, StitchKind.JUMP, obj.colorIndex))
                }
            }
            for (pt in seg) {
                isolatedRaw.add(pt)
                isolatedCached.add(StitchPoint(pt.x, pt.y, StitchKind.NORMAL, obj.colorIndex))
            }
        }
        if (isolatedRaw.size < 2) return null

        val preservedType = if (obj.params.stitchType.isChenille) obj.params.stitchType else StitchType.CHENILLE_MOSS
        val isolatedObj = EmbroideryObject(
            id = "${obj.id}_part_${System.nanoTime()}",
            name = partName,
            toolLabel = obj.toolLabel,
            colorIndex = obj.colorIndex,
            geometry = ObjectGeometry.RawStitchBlock(isolatedRaw),
            params = obj.params.copy(stitchType = preservedType),
            entryPoint = isolatedRaw.first(),
            exitPoint = isolatedRaw.last(),
            visible = obj.visible,
            locked = false,
            trimBeforeEntry = false,
            cachedStitches = isolatedCached
        )

        val remainingObjs = outsideSegments.mapIndexed { idx, seg ->
            regenerate(
                EmbroideryObject(
                    id = if (idx == 0) obj.id else "${obj.id}_rem_${idx}_${System.nanoTime()}",
                    name = obj.name,
                    toolLabel = obj.toolLabel,
                    colorIndex = obj.colorIndex,
                    geometry = ObjectGeometry.RawStitchBlock(seg),
                    params = obj.params.copy(stitchType = preservedType),
                    visible = obj.visible,
                    locked = obj.locked,
                    trimBeforeEntry = false
                )
            )
        }

        return PartExtractionResult(
            remainingObjects = remainingObjs,
            isolatedPart = isolatedObj
        )
    }

    enum class MergePlacement {
        CENTER_OVERLAY,
        SIDE_BY_SIDE_HORIZONTAL,
        STACKED_VERTICAL
    }

    /**
     * Scales target objects (or entire design if [targetIds] is empty) by independent [sx] and [sy] factors
     * around the combined bounding center, optionally centering the result at (0, 0).
     */
    fun resizeDesignObjects(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String>,
        sx: Float,
        sy: Float,
        centerAtOrigin: Boolean = false
    ): com.example.model.DesignDocument {
        val safeSx = sx.coerceIn(0.08f, 12f)
        val safeSy = sy.coerceIn(0.08f, 12f)
        val resizeAll = targetIds.isEmpty()
        val affected = doc.objects.filter { !it.locked && (resizeAll || it.id in targetIds) }
        if (affected.isEmpty()) return doc

        val affectedPts = affected.flatMap { it.cachedStitches.map { s -> PointMm(s.x, s.y) } }
        val pivot = if (affectedPts.isNotEmpty()) {
            boundsOfPoints(affectedPts).center
        } else {
            doc.bounds.center
        }

        val scaledObjs = doc.objects.map { obj ->
            if (!obj.locked && (resizeAll || obj.id in targetIds)) {
                scaleObjectWithDensity(obj, safeSx, safeSy, pivot)
            } else {
                obj
            }
        }

        val updatedDoc = doc.copy(objects = scaledObjs)
        val centerShift = if (centerAtOrigin && updatedDoc.objects.isNotEmpty()) {
            val b = updatedDoc.bounds
            PointMm(-b.centerX, -b.centerY)
        } else {
            PointMm(0f, 0f)
        }

        val shiftedObjs = if (centerShift.x != 0f || centerShift.y != 0f) {
            updatedDoc.objects.map { translateObjectFast(it, centerShift.x, centerShift.y) }
        } else {
            updatedDoc.objects
        }

        fun transformAnchor(pt: PointMm?): PointMm? {
            if (pt == null) return null
            if (doc.startEndMode == com.example.model.StartEndMode.CENTER_HOOP) return PointMm(0f, 0f)
            val sxPt = if (resizeAll) pivot.x + (pt.x - pivot.x) * safeSx else pt.x
            val syPt = if (resizeAll) pivot.y + (pt.y - pivot.y) * safeSy else pt.y
            return PointMm(sxPt + centerShift.x, syPt + centerShift.y)
        }

        val scaledLeadOffset = if (resizeAll) {
            doc.leadInJumpOffsetMm?.let { PointMm(it.x * safeSx, it.y * safeSy) }
        } else {
            doc.leadInJumpOffsetMm
        }

        val finalDoc = updatedDoc.copy(
            objects = shiftedObjs,
            startAnchor = transformAnchor(doc.startAnchor),
            endAnchor = transformAnchor(doc.endAnchor),
            leadInJumpOffsetMm = scaledLeadOffset
        )
        return syncStartEndAnchors(finalDoc)
    }

    /**
     * Scales a single [EmbroideryObject] around [pivot] by ([sx], [sy]) while maintaining realistic
     * embroidery stitch density (shrinking reduces stitch count & rows; enlarging adds stitches & intermediate rows)
     * and preserving the original stitch start-to-end traversal order.
     */
    fun scaleObjectWithDensity(
        obj: EmbroideryObject,
        sx: Float,
        sy: Float,
        pivot: PointMm
    ): EmbroideryObject {
        val safeSx = sx.coerceIn(0.08f, 12f)
        val safeSy = sy.coerceIn(0.08f, 12f)
        val hadEntry = obj.entryPoint != null
        val hadExit = obj.exitPoint != null
        val scaledEntry = obj.entryPoint?.let {
            PointMm(pivot.x + (it.x - pivot.x) * safeSx, pivot.y + (it.y - pivot.y) * safeSy)
        }
        val scaledExit = obj.exitPoint?.let {
            PointMm(pivot.x + (it.x - pivot.x) * safeSx, pivot.y + (it.y - pivot.y) * safeSy)
        }

        if (obj.geometry is ObjectGeometry.RawStitchBlock) {
            val baseStitches = if (obj.cachedStitches.isNotEmpty()) {
                obj.cachedStitches
            } else {
                val raw = obj.geometry.stitches.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, obj.colorIndex) }
                if (obj.params.reverseStitchPath && raw.size >= 2) raw.reversed() else raw
            }
            val resampled = resampleScaledRawStitches(
                stitches = baseStitches,
                sx = safeSx,
                sy = safeSy,
                pivot = pivot,
                colorIndex = obj.colorIndex
            )
            val result = obj.copy(
                geometry = ObjectGeometry.RawStitchBlock(resampled.map { PointMm(it.x, it.y) }),
                params = obj.params.copy(reverseStitchPath = false),
                entryPoint = scaledEntry,
                exitPoint = scaledExit,
                cachedStitches = resampled
            )
            val (actualStart, actualEnd) = normalEndpointsOf(result)
            return result.copy(
                entryPoint = if (hadEntry && resampled.isNotEmpty()) actualStart else scaledEntry,
                exitPoint = if (hadExit && resampled.isNotEmpty()) actualEnd else scaledExit
            )
        }

        val scaledGeom = scaleGeometry(obj.geometry, safeSx, safeSy, pivot)
        val avgScale = ((abs(safeSx) + abs(safeSy)) * 0.5f).coerceIn(0.25f, 4.0f)
        val hasBorderWidth = (obj.geometry is ObjectGeometry.OpenShape &&
            obj.params.stitchType in listOf(
                StitchType.SATIN, StitchType.ZIGZAG, StitchType.TATAMI,
                StitchType.APPLIQUE, StitchType.CHENILLE_MOSS, StitchType.CHENILLE_CHAIN
            )) ||
            (obj.geometry is ObjectGeometry.ClosedShape &&
                obj.params.stitchType in listOf(
                    StitchType.ZIGZAG, StitchType.APPLIQUE, StitchType.CHENILLE_CHAIN
                ))
        val updatedParams = if (hasBorderWidth) {
            obj.params.copy(borderWidthMm = (obj.params.borderWidthMm * avgScale).coerceIn(0.6f, 12.0f))
        } else {
            obj.params
        }
        val regen = regenerate(
            obj.copy(
                geometry = scaledGeom,
                params = updatedParams,
                entryPoint = scaledEntry,
                exitPoint = scaledExit
            )
        )
        val (actualStart, actualEnd) = normalEndpointsOf(regen)
        return regen.copy(
            entryPoint = if (hadEntry) actualStart else null,
            exitPoint = if (hadExit) actualEnd else null
        )
    }

    private fun resampleScaledRawStitches(
        stitches: List<StitchPoint>,
        sx: Float,
        sy: Float,
        pivot: PointMm,
        colorIndex: Int
    ): List<StitchPoint> {
        if (stitches.isEmpty()) return emptyList()
        val scaled = stitches.map { st ->
            st.copy(
                x = pivot.x + (st.x - pivot.x) * sx,
                y = pivot.y + (st.y - pivot.y) * sy
            )
        }
        val absSx = abs(sx).coerceAtLeast(0.05f)
        val absSy = abs(sy).coerceAtLeast(0.05f)
        if (abs(absSx - 1f) <= 0.005f && abs(absSy - 1f) <= 0.005f) return scaled

        val out = ArrayList<StitchPoint>((scaled.size * (absSx * absSy).coerceIn(0.5f, 2.5f)).toInt().coerceAtLeast(16))
        val runBuf = ArrayList<StitchPoint>(128)

        fun appendSubdividedSegment(
            a: StitchPoint,
            b: StitchPoint,
            isSatinSwing: Boolean,
            targetOut: MutableList<StitchPoint>
        ) {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d = hypot(dx, dy)
            val origD = hypot(dx / absSx, dy / absSy)
            val localScale = if (origD > 0.05f) d / origD else 1f
            val targetStep = origD.coerceIn(1.30f, 3.2f)
            val maxAllowed = if (isSatinSwing) 7.5f else max(1.75f, targetStep * 1.16f)
            if (localScale > 1.02f && d > maxAllowed && d <= 28.0f) {
                val divisor = if (isSatinSwing) 6.0f else targetStep
                val steps = ceil(d / divisor).toInt().coerceIn(2, 12)
                for (s in 1..steps) {
                    val t = s.toFloat() / steps.toFloat()
                    targetOut.add(
                        StitchPoint(
                            x = a.x + dx * t,
                            y = a.y + dy * t,
                            kind = StitchKind.NORMAL,
                            colorIndex = b.colorIndex
                        )
                    )
                }
            } else {
                targetOut.add(b)
            }
        }

        fun runPolylineLength(pts: List<StitchPoint>, invScale: Boolean = false): Float {
            var total = 0f
            for (i in 1 until pts.size) {
                val dx = pts[i].x - pts[i - 1].x
                val dy = pts[i].y - pts[i - 1].y
                total += if (invScale) hypot(dx / absSx, dy / absSy) else hypot(dx, dy)
            }
            return total
        }

        fun flushNormalRun() {
            if (runBuf.isEmpty()) return
            if (runBuf.size == 1) {
                out.add(runBuf[0])
                runBuf.clear()
                return
            }
            if (runBuf.size == 2) {
                out.add(runBuf[0])
                appendSubdividedSegment(runBuf[0], runBuf[1], isSatinSwing = false, targetOut = out)
                runBuf.clear()
                return
            }

            val dirRuns = splitIntoDirectionalRuns(runBuf)
            val processed = processAlternatingFillChains(dirRuns, absSx, absSy)

            val flattened = ArrayList<StitchPoint>(runBuf.size)
            for (entry in processed) {
                val run = entry.points
                val (eDx, eDy, scaledThird) = runEndToEnd(run)
                val origThird = hypot(eDx / absSx, eDy / absSy)
                val isSatinSwing = entry.isChainRun && run.size == 2 && (scaledThird <= 9.0f || origThird <= 7.5f)
                val scaledLen = runPolylineLength(run, invScale = false)
                val origLen = runPolylineLength(run, invScale = true)
                val runScale = if (origLen > 0.08f) scaledLen / origLen else 1f

                val adjustedRun = if (!isSatinSwing && runScale < 0.96f && run.size >= 3) {
                    val adaptiveMinStep = (0.70f + (1f - runScale).coerceIn(0f, 0.7f) * 1.05f).coerceIn(0.68f, 1.55f)
                    thinPointsAlongRun(run, minStepMm = adaptiveMinStep, mergeCollinearMaxMm = 3.0f)
                } else {
                    run
                }

                for (pIdx in adjustedRun.indices) {
                    val pt = adjustedRun[pIdx]
                    if (flattened.isEmpty()) {
                        flattened.add(pt)
                    } else {
                        val last = flattened.last()
                        val d = hypot(pt.x - last.x, pt.y - last.y)
                        if (d > 0.08f) {
                            appendSubdividedSegment(last, pt, isSatinSwing = isSatinSwing, targetOut = flattened)
                        }
                    }
                }
            }

            if (flattened.isEmpty()) {
                out.add(runBuf.first())
            } else {
                // Keep exact original scaled start and end anchors for this stitch run
                flattened[0] = runBuf.first()
                if (flattened.size >= 2) {
                    val lastScaled = runBuf.last()
                    if (hypot(lastScaled.x - flattened.last().x, lastScaled.y - flattened.last().y) <= 0.35f) {
                        flattened[flattened.lastIndex] = lastScaled
                    }
                }
                out.addAll(flattened)
            }
            runBuf.clear()
        }

        for (st in scaled) {
            if (st.kind == StitchKind.NORMAL) {
                runBuf.add(st)
            } else {
                flushNormalRun()
                out.add(st)
            }
        }
        flushNormalRun()
        return out
    }

    private data class ChainProcessedRun(
        val points: List<StitchPoint>,
        val isChainRun: Boolean
    )

    private fun splitIntoDirectionalRuns(pts: List<StitchPoint>): List<List<StitchPoint>> {
        if (pts.size <= 2) return listOf(pts)
        val runs = ArrayList<List<StitchPoint>>(16)
        var current = ArrayList<StitchPoint>(16)
        current.add(pts[0])
        current.add(pts[1])

        var prevDx = pts[1].x - pts[0].x
        var prevDy = pts[1].y - pts[0].y
        var prevLen = hypot(prevDx, prevDy)

        var axisDx = if (prevLen >= 0.40f) prevDx else 0f
        var axisDy = if (prevLen >= 0.40f) prevDy else 0f
        var axisLen = hypot(axisDx, axisDy)

        var i = 2
        while (i < pts.size) {
            val curPt = pts[i]
            val prevPt = pts[i - 1]
            val dx = curPt.x - prevPt.x
            val dy = curPt.y - prevPt.y
            val len = hypot(dx, dy)

            // 1. Direct sharp reversal (e.g., satin zigzag or sharp turnback)
            if (prevLen > 0.16f && len > 0.16f) {
                val cosA = (prevDx * dx + prevDy * dy) / (prevLen * len)
                if (cosA < -0.45f) {
                    runs.add(current)
                    current = ArrayList(16)
                    current.add(prevPt)
                    current.add(curPt)
                    prevDx = dx
                    prevDy = dy
                    prevLen = len
                    axisDx = if (len >= 0.40f) dx else 0f
                    axisDy = if (len >= 0.40f) dy else 0f
                    axisLen = hypot(axisDx, axisDy)
                    i++
                    continue
                }
            }

            // 2. Tatami fill perpendicular row-turn step (short step <= 2.4mm followed by opposite row)
            if (axisLen > 0.40f && len in 0.10f..2.40f && i + 1 < pts.size) {
                val nextPt = pts[i + 1]
                val ndx = nextPt.x - curPt.x
                val ndy = nextPt.y - curPt.y
                val nlen = hypot(ndx, ndy)
                if (nlen >= 0.40f) {
                    val cosStep = (dx * axisDx + dy * axisDy) / (len * axisLen)
                    val cosNext = (ndx * axisDx + ndy * axisDy) / (nlen * axisLen)
                    if (abs(cosStep) < 0.68f && cosNext < -0.48f) {
                        runs.add(current)
                        current = ArrayList(16)
                        current.add(curPt)
                        current.add(nextPt)
                        prevDx = ndx
                        prevDy = ndy
                        prevLen = nlen
                        axisDx = ndx
                        axisDy = ndy
                        axisLen = nlen
                        i += 2
                        continue
                    }
                }
            }

            current.add(curPt)
            if (len > 0.10f) {
                prevDx = dx
                prevDy = dy
                prevLen = len
                if (axisLen < 0.40f && len >= 0.40f) {
                    axisDx = dx
                    axisDy = dy
                    axisLen = len
                }
            }
            i++
        }
        if (current.isNotEmpty()) runs.add(current)
        return runs
    }

    private fun runEndToEnd(run: List<StitchPoint>): Triple<Float, Float, Float> {
        val a = run.first()
        val b = run.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        return Triple(dx, dy, hypot(dx, dy))
    }

    private fun isCyclePair(
        fwd: List<StitchPoint>,
        back: List<StitchPoint>,
        nextFwd: List<StitchPoint>
    ): Boolean {
        val (fx, fy, fl) = runEndToEnd(fwd)
        val (bx, by, bl) = runEndToEnd(back)
        val (nx, ny, nl) = runEndToEnd(nextFwd)
        if (fl < 0.55f || bl < 0.55f || nl < 0.55f) return false
        val ratio1 = fl / bl
        val ratio2 = fl / nl
        if (ratio1 !in 0.40f..2.50f || ratio2 !in 0.40f..2.50f) return false
        val cosOpp = (fx * bx + fy * by) / (fl * bl)
        val cosPar = (fx * nx + fy * ny) / (fl * nl)
        return cosOpp <= -0.35f && cosPar >= 0.35f
    }

    private fun processAlternatingFillChains(
        runs: List<List<StitchPoint>>,
        absSx: Float,
        absSy: Float
    ): List<ChainProcessedRun> {
        if (runs.size < 4) {
            return runs.map { ChainProcessedRun(it, isChainRun = false) }
        }
        val out = ArrayList<ChainProcessedRun>(runs.size * 2)
        var i = 0
        while (i < runs.size) {
            if (i + 3 < runs.size && isCyclePair(runs[i], runs[i + 1], runs[i + 2])) {
                val chain = ArrayList<Pair<List<StitchPoint>, List<StitchPoint>>>(32)
                var j = i
                var totalScaledSpan = 0f
                var totalOrigSpan = 0f
                var spanSteps = 0

                while (j + 3 < runs.size && isCyclePair(runs[j], runs[j + 1], runs[j + 2])) {
                    val cdx = runs[j + 2].first().x - runs[j].first().x
                    val cdy = runs[j + 2].first().y - runs[j].first().y
                    val scaledPitch = hypot(cdx, cdy)
                    val origPitch = hypot(cdx / absSx, cdy / absSy)
                    if (origPitch > 3.4f && scaledPitch > 5.0f) break
                    totalScaledSpan += scaledPitch
                    totalOrigSpan += origPitch
                    spanSteps++
                    chain.add(runs[j] to runs[j + 1])
                    j += 2
                }
                if (j + 1 < runs.size && chain.isNotEmpty()) {
                    val prevF = chain.last().first
                    val cdx = runs[j].first().x - prevF.first().x
                    val cdy = runs[j].first().y - prevF.first().y
                    val scaledLast = hypot(cdx, cdy)
                    val origLast = hypot(cdx / absSx, cdy / absSy)
                    val (fx, fy, fl) = runEndToEnd(prevF)
                    val (lx, ly, ll) = runEndToEnd(runs[j])
                    val (bx, by, bl) = runEndToEnd(runs[j + 1])
                    if (origLast <= 3.4f && fl > 0.55f && ll > 0.55f && bl > 0.55f &&
                        (fx * lx + fy * ly) / (fl * ll) >= 0.35f &&
                        (lx * bx + ly * by) / (ll * bl) <= -0.35f
                    ) {
                        totalScaledSpan += scaledLast
                        totalOrigSpan += origLast
                        spanSteps++
                        chain.add(runs[j] to runs[j + 1])
                        j += 2
                    }
                }

                if (chain.size >= 2 && spanSteps >= 1 && totalOrigSpan > 0.05f) {
                    val avgScaledPitch = totalScaledSpan / spanSteps
                    val avgOrigPitch = totalOrigSpan / spanSteps
                    val perpScale = avgScaledPitch / avgOrigPitch.coerceAtLeast(0.05f)
                    val targetPitch = avgOrigPitch.coerceIn(0.45f, 1.15f)

                    if (perpScale > 1.02f && avgScaledPitch > targetPitch * 1.04f) {
                        // Add proportional intermediate fill/satin cycles across the whole chain
                        val n = chain.size
                        val totalSpanAll = totalScaledSpan + avgScaledPitch
                        val targetCycles = kotlin.math.round(totalSpanAll / targetPitch).toInt().coerceIn(n, n * 8)
                        if (targetCycles > n) {
                            val halfRuns = ArrayList<List<StitchPoint>>(n * 2)
                            for ((fwd, back) in chain) {
                                halfRuns.add(fwd)
                                halfRuns.add(back.reversed())
                            }
                            val spanHalfSteps = (halfRuns.size - 2).toFloat().coerceAtLeast(1f)
                            val halfCycleInc = spanHalfSteps / (targetCycles - 1).toFloat().coerceAtLeast(1f) * 0.5f

                            fun sampleAtHalfIdx(hIdx: Float, forward: Boolean): List<StitchPoint> {
                                val clamped = hIdx.coerceIn(0f, (halfRuns.size - 1).toFloat())
                                val i0 = floor(clamped).toInt().coerceIn(0, halfRuns.lastIndex)
                                val i1 = (i0 + 1).coerceAtMost(halfRuns.lastIndex)
                                val u = clamped - i0
                                val raw = if (u <= 0.001f || i0 == i1) {
                                    halfRuns[i0]
                                } else {
                                    interpolateRunByParam(halfRuns[i0], halfRuns[i1], u)
                                }
                                return if (forward) raw else raw.reversed()
                            }

                            for (m in 0 until targetCycles) {
                                val hFwd = if (targetCycles <= 1) 0f else (m.toFloat() / (targetCycles - 1)) * spanHalfSteps
                                val hBack = if (m == targetCycles - 1) {
                                    (halfRuns.size - 1).toFloat()
                                } else {
                                    (hFwd + halfCycleInc).coerceAtMost((halfRuns.size - 1).toFloat())
                                }
                                out.add(ChainProcessedRun(sampleAtHalfIdx(hFwd, forward = true), isChainRun = true))
                                out.add(ChainProcessedRun(sampleAtHalfIdx(hBack, forward = false), isChainRun = true))
                            }
                            i = j
                            continue
                        }
                    } else if (perpScale < 0.98f && chain.size >= 3) {
                        val minSafePitch = max(0.55f, avgOrigPitch * 0.88f).coerceAtMost(0.95f)
                        if (avgScaledPitch < minSafePitch) {
                            out.add(ChainProcessedRun(chain.first().first, isChainRun = true))
                            out.add(ChainProcessedRun(chain.first().second, isChainRun = true))
                            var lastKeptAnchor = chain.first().first.first()
                            for (k in 1 until chain.lastIndex) {
                                val candidate = chain[k]
                                val anchor = candidate.first.first()
                                val pitchFromKept = hypot(anchor.x - lastKeptAnchor.x, anchor.y - lastKeptAnchor.y)
                                val distToEnd = hypot(
                                    chain.last().first.first().x - anchor.x,
                                    chain.last().first.first().y - anchor.y
                                )
                                if (pitchFromKept >= minSafePitch && distToEnd >= minSafePitch * 0.55f) {
                                    out.add(ChainProcessedRun(candidate.first, isChainRun = true))
                                    out.add(ChainProcessedRun(candidate.second, isChainRun = true))
                                    lastKeptAnchor = anchor
                                }
                            }
                            out.add(ChainProcessedRun(chain.last().first, isChainRun = true))
                            out.add(ChainProcessedRun(chain.last().second, isChainRun = true))
                            i = j
                            continue
                        }
                    }

                    for ((fwd, back) in chain) {
                        out.add(ChainProcessedRun(fwd, isChainRun = true))
                        out.add(ChainProcessedRun(back, isChainRun = true))
                    }
                    i = j
                    continue
                }
            }
            out.add(ChainProcessedRun(runs[i], isChainRun = false))
            i++
        }
        return out
    }

    private fun interpolateRunByParam(
        a: List<StitchPoint>,
        b: List<StitchPoint>,
        u: Float
    ): List<StitchPoint> {
        if (a.size == b.size) {
            return a.indices.map { idx ->
                val p0 = a[idx]
                val p1 = b[idx]
                StitchPoint(
                    x = p0.x + (p1.x - p0.x) * u,
                    y = p0.y + (p1.y - p0.y) * u,
                    kind = StitchKind.NORMAL,
                    colorIndex = p0.colorIndex
                )
            }
        }
        val count = max(a.size, b.size).coerceIn(2, 64)
        val out = ArrayList<StitchPoint>(count)
        for (i in 0 until count) {
            val s = i.toFloat() / (count - 1).toFloat()
            val p0 = samplePolylineAtFrac(a, s)
            val p1 = samplePolylineAtFrac(b, s)
            out.add(
                StitchPoint(
                    x = p0.x + (p1.x - p0.x) * u,
                    y = p0.y + (p1.y - p0.y) * u,
                    kind = StitchKind.NORMAL,
                    colorIndex = p0.colorIndex
                )
            )
        }
        return out
    }

    private fun samplePolylineAtFrac(pts: List<StitchPoint>, frac: Float): StitchPoint {
        if (pts.size == 1) return pts[0]
        val f = frac.coerceIn(0f, 1f)
        val exactIdx = f * (pts.size - 1)
        val i0 = floor(exactIdx).toInt().coerceIn(0, pts.size - 2)
        val localT = exactIdx - i0
        val p0 = pts[i0]
        val p1 = pts[i0 + 1]
        return StitchPoint(
            x = p0.x + (p1.x - p0.x) * localT,
            y = p0.y + (p1.y - p0.y) * localT,
            kind = StitchKind.NORMAL,
            colorIndex = p0.colorIndex
        )
    }

    private fun thinPointsAlongRun(
        pts: List<StitchPoint>,
        minStepMm: Float,
        mergeCollinearMaxMm: Float
    ): List<StitchPoint> {
        if (pts.size <= 2) return pts
        val out = ArrayList<StitchPoint>(pts.size)
        var lastKept = pts.first()
        out.add(lastKept)

        for (i in 1 until pts.lastIndex) {
            val cur = pts[i]
            val next = pts[i + 1]
            val d = hypot(cur.x - lastKept.x, cur.y - lastKept.y)
            val v1x = cur.x - lastKept.x
            val v1y = cur.y - lastKept.y
            val v2x = next.x - cur.x
            val v2y = next.y - cur.y
            val l1 = hypot(v1x, v1y)
            val l2 = hypot(v2x, v2y)
            val cosTurn = if (l1 > 1e-4f && l2 > 1e-4f) (v1x * v2x + v1y * v2y) / (l1 * l2) else 1f
            val perpErr = ptToSegmentDist(cur.x, cur.y, lastKept.x, lastKept.y, next.x, next.y)

            val skipShort = d < minStepMm && cosTurn > -0.35f
            val skipCollinear = d < mergeCollinearMaxMm && cosTurn > 0.92f && perpErr < 0.22f
            if (!skipShort && !skipCollinear) {
                out.add(cur)
                lastKept = cur
            }
        }
        val tail = pts.last()
        if (hypot(tail.x - lastKept.x, tail.y - lastKept.y) > 0.15f || out.size == 1) {
            out.add(tail)
        } else {
            out[out.lastIndex] = tail
        }
        return out
    }

    private fun ptToSegmentDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val abx = bx - ax
        val aby = by - ay
        val ab2 = abx * abx + aby * aby
        if (ab2 < 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * abx + (py - ay) * aby) / ab2).coerceIn(0f, 1f)
        val qx = ax + abx * t
        val qy = ay + aby * t
        return hypot(px - qx, py - qy)
    }

    /**
     * Merges all objects with color in [sourceColorIndices] into [targetColorIndex].
     * When [insertTrimBetweenParts] is true, marks object boundaries where original colors differed
     * with `trimBeforeEntry = true` so the machine/simulator visibly takes a trim cut before moving to the next part.
     */
    fun mergeColorsInDoc(
        doc: com.example.model.DesignDocument,
        sourceColorIndices: Set<Int>,
        targetColorIndex: Int,
        insertTrimBetweenParts: Boolean = true
    ): com.example.model.DesignDocument {
        if (sourceColorIndices.isEmpty()) return doc
        val origColors = doc.objects.map { it.colorIndex }
        val updatedObjs = doc.objects.mapIndexed { idx, obj ->
            val wasDifferentGroupBoundary = idx > 0 &&
                origColors[idx] != origColors[idx - 1] &&
                (origColors[idx] in sourceColorIndices || origColors[idx - 1] in sourceColorIndices)
            val nextTrimBeforeEntry = if (wasDifferentGroupBoundary) {
                insertTrimBetweenParts
            } else {
                obj.trimBeforeEntry
            }
            if (obj.colorIndex in sourceColorIndices && obj.colorIndex != targetColorIndex) {
                obj.copy(
                    colorIndex = targetColorIndex,
                    trimBeforeEntry = nextTrimBeforeEntry,
                    cachedStitches = obj.cachedStitches.map { it.copy(colorIndex = targetColorIndex) }
                )
            } else if (nextTrimBeforeEntry != obj.trimBeforeEntry) {
                obj.copy(trimBeforeEntry = nextTrimBeforeEntry)
            } else {
                obj
            }
        }
        return syncStartEndAnchors(doc.copy(objects = updatedObjs, isDirty = true))
    }

    private fun clusterObjectMotifsForColorSplit(
        obj: EmbroideryObject,
        jumpGapMm: Float = 5.0f,
        maxClusters: Int = 16,
        arabicUi: Boolean = true
    ): List<EmbroideryObject> {
        val stitches = obj.cachedStitches
        if (stitches.size < 4) return listOf(obj)

        data class RawRun(
            val stitches: MutableList<StitchPoint>,
            val trimBefore: Boolean,
            var minX: Float,
            var minY: Float,
            var maxX: Float,
            var maxY: Float
        ) {
            val width: Float get() = maxX - minX
            val height: Float get() = maxY - minY
            val cx: Float get() = (minX + maxX) * 0.5f
            val cy: Float get() = (minY + maxY) * 0.5f
        }

        val runs = ArrayList<RawRun>()
        var currentPts = ArrayList<StitchPoint>(64)
        var currentTrimBefore = obj.trimBeforeEntry
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var prevNormal: StitchPoint? = null

        fun flushRun(nextTrim: Boolean) {
            if (currentPts.isNotEmpty()) {
                runs.add(RawRun(currentPts, currentTrimBefore, minX, minY, maxX, maxY))
                currentPts = ArrayList(64)
            }
            currentTrimBefore = nextTrim
            minX = Float.POSITIVE_INFINITY
            minY = Float.POSITIVE_INFINITY
            maxX = Float.NEGATIVE_INFINITY
            maxY = Float.NEGATIVE_INFINITY
            prevNormal = null
        }

        for (s in stitches) {
            if (s.kind == StitchKind.JUMP || s.kind == StitchKind.TRIM) {
                val isTrim = s.kind == StitchKind.TRIM
                if (currentPts.size >= 2) {
                    flushRun(isTrim)
                } else if (isTrim) {
                    currentTrimBefore = true
                }
                continue
            }
            val pn = prevNormal
            if (pn != null && hypot(s.x - pn.x, s.y - pn.y) >= jumpGapMm && currentPts.size >= 2) {
                flushRun(false)
            }
            currentPts.add(s)
            prevNormal = s
            if (s.x < minX) minX = s.x
            if (s.y < minY) minY = s.y
            if (s.x > maxX) maxX = s.x
            if (s.y > maxY) maxY = s.y
        }
        flushRun(false)

        if (runs.size <= 1) return listOf(obj)

        fun boxGap(a: RawRun, b: RawRun): Float {
            val dx = max(0f, max(a.minX - b.maxX, b.minX - a.maxX))
            val dy = max(0f, max(a.minY - b.maxY, b.minY - a.maxY))
            return hypot(dx, dy) + hypot(a.cx - b.cx, a.cy - b.cy) * 0.08f
        }

        fun mergeInto(target: RawRun, other: RawRun) {
            val lastTarget = target.stitches.lastOrNull()
            val firstOther = other.stitches.firstOrNull()
            if (lastTarget != null && firstOther != null) {
                val bridgeKind = if (other.trimBefore) StitchKind.TRIM else StitchKind.JUMP
                target.stitches.add(firstOther.copy(kind = bridgeKind))
            }
            target.stitches.addAll(other.stitches)
            target.minX = min(target.minX, other.minX)
            target.minY = min(target.minY, other.minY)
            target.maxX = max(target.maxX, other.maxX)
            target.maxY = max(target.maxY, other.maxY)
        }

        // 1. Merge tiny fragments (< 14 stitches or < 3.0mm span) into their nearest major cluster
        val majors = ArrayList<RawRun>(runs.size)
        val tinies = ArrayList<RawRun>()
        for (r in runs) {
            if (r.stitches.size >= 14 || max(r.width, r.height) >= 3.0f) {
                majors.add(r)
            } else {
                tinies.add(r)
            }
        }
        val clusters: MutableList<RawRun> = if (majors.isNotEmpty()) {
            for (tiny in tinies) {
                val nearest = majors.minByOrNull { boxGap(it, tiny) }
                if (nearest != null) mergeInto(nearest, tiny)
            }
            majors
        } else {
            runs
        }

        if (clusters.size <= 1) return listOf(obj)

        // 2. Cap cluster count cleanly by merging closest spatial pairs so large DST files never explode
        while (clusters.size > maxClusters) {
            var bestI = 0
            var bestJ = 1
            var bestScore = Float.POSITIVE_INFINITY
            for (i in 0 until clusters.size - 1) {
                for (j in i + 1 until clusters.size) {
                    val gap = boxGap(clusters[i], clusters[j])
                    if (gap < bestScore) {
                        bestScore = gap
                        bestI = i
                        bestJ = j
                    }
                }
            }
            val removed = clusters.removeAt(bestJ)
            mergeInto(clusters[bestI], removed)
        }

        if (clusters.size <= 1) return listOf(obj)

        val labelPrefix = if (arabicUi) "جزء" else "Part"
        val baseTime = System.nanoTime()
        val preservedType = if (obj.params.stitchType.isChenille) obj.params.stitchType else StitchType.CHENILLE_MOSS
        return clusters.mapIndexed { idx, cluster ->
            val normalPts = cluster.stitches
                .filter { it.kind == StitchKind.NORMAL }
                .map { PointMm(it.x, it.y) }
            val safeStitches = cluster.stitches.toList()
            EmbroideryObject(
                id = "${obj.id}_csplit_${idx + 1}_$baseTime",
                name = "${obj.name} ($labelPrefix ${idx + 1})",
                toolLabel = obj.toolLabel,
                colorIndex = obj.colorIndex,
                geometry = ObjectGeometry.RawStitchBlock(normalPts),
                params = obj.params.copy(stitchType = preservedType, minDeadStitchMm = 0f),
                visible = obj.visible,
                locked = obj.locked,
                trimBeforeEntry = cluster.trimBefore,
                cachedStitches = safeStitches
            )
        }
    }

    /**
     * Splits objects matching [colorIndex] into distinct, high-contrast color stops.
     * Groups jump-separated sub-runs into cohesive spatial motifs capped safely so large DST files
     * split smoothly without freezing or exploding into hundreds of fragments.
     */
    fun splitColorInDoc(
        doc: com.example.model.DesignDocument,
        colorIndex: Int,
        arabicUi: Boolean = true
    ): com.example.model.DesignDocument {
        val matching = doc.objects.filter { it.colorIndex == colorIndex && !it.locked }
        if (matching.isEmpty()) return doc

        val expanded = ArrayList<EmbroideryObject>(doc.objects.size + 16)
        for (obj in doc.objects) {
            if (obj.colorIndex == colorIndex && !obj.locked) {
                val parts = clusterObjectMotifsForColorSplit(
                    obj = obj,
                    jumpGapMm = 5.0f,
                    maxClusters = 16,
                    arabicUi = arabicUi
                )
                expanded.addAll(parts)
            } else {
                expanded.add(obj)
            }
        }

        val usedIndices = doc.objects.map { it.colorIndex }.toHashSet()
        var nextCandidateOffset = 0
        val palette = (doc.palette.ifEmpty { ThreadCatalog.defaultPalette }).toMutableList()
        var maxPaletteIdx = palette.maxOfOrNull { it.index } ?: -1

        fun nextDistinctColorIndex(keepFirst: Boolean): Int {
            if (keepFirst) return colorIndex
            val unusedExisting = palette.firstOrNull { it.index !in usedIndices && it.index != 1 }
                ?: palette.firstOrNull { it.index !in usedIndices }
            if (unusedExisting != null) {
                usedIndices.add(unusedExisting.index)
                return unusedExisting.index
            }
            maxPaletteIdx++
            val chartColor = ThreadCatalog.extendedChart[nextCandidateOffset % ThreadCatalog.extendedChart.size]
            nextCandidateOffset++
            palette.add(chartColor.copy(index = maxPaletteIdx))
            usedIndices.add(maxPaletteIdx)
            return maxPaletteIdx
        }

        var firstSeen = true
        val recolored = expanded.map { obj ->
            if (obj.colorIndex == colorIndex && !obj.locked) {
                val targetColor = nextDistinctColorIndex(firstSeen)
                firstSeen = false
                obj.copy(
                    colorIndex = targetColor,
                    cachedStitches = obj.cachedStitches.map { it.copy(colorIndex = targetColor) }
                )
            } else obj
        }
        return syncStartEndAnchors(doc.copy(objects = recolored, palette = palette))
    }

    /**
     * Deletes all unlocked objects assigned to [colorIndex] and keeps Start/End synced.
     */
    fun deleteColorInDoc(
        doc: com.example.model.DesignDocument,
        colorIndex: Int
    ): com.example.model.DesignDocument {
        val remaining = doc.objects.filterNot { it.colorIndex == colorIndex && !it.locked }
        return syncStartEndAnchors(doc.copy(objects = remaining))
    }

    /**
     * Smoothly merges [otherDoc] into [baseDoc] with optional side-by-side or overlay layout,
     * preserving colors without collisions and recentering the combined artwork.
     */
    fun mergeDesigns(
        baseDoc: com.example.model.DesignDocument,
        otherDoc: com.example.model.DesignDocument,
        placement: MergePlacement = MergePlacement.SIDE_BY_SIDE_HORIZONTAL,
        keepSeparateColors: Boolean = true,
        gapMm: Float = 8f
    ): com.example.model.DesignDocument {
        if (otherDoc.objects.isEmpty()) return baseDoc
        val basePalette = baseDoc.palette.ifEmpty { ThreadCatalog.defaultPalette }.toMutableList()
        val otherPaletteMap = otherDoc.palette.associateBy { it.index }
        val baseUsedColors = baseDoc.objects.map { it.colorIndex }.toMutableSet()

        val colorRemap = mutableMapOf<Int, Int>()
        for (obj in otherDoc.objects) {
            val origIdx = obj.colorIndex
            if (origIdx in colorRemap) continue
            val srcThread = otherPaletteMap[origIdx]
            val targetIdx = if (!keepSeparateColors && origIdx !in baseUsedColors) {
                baseUsedColors.add(origIdx)
                origIdx
            } else if (!keepSeparateColors && srcThread != null) {
                val match = basePalette.firstOrNull { it.argb == srcThread.argb }
                if (match != null) {
                    baseUsedColors.add(match.index)
                    match.index
                } else {
                    val unused = basePalette.firstOrNull { it.index !in baseUsedColors && it.index != 1 }
                        ?: basePalette.firstOrNull { it.index !in baseUsedColors }
                    if (unused != null) {
                        baseUsedColors.add(unused.index)
                        unused.index
                    } else {
                        val nextIdx = (basePalette.maxOfOrNull { it.index } ?: -1) + 1
                        basePalette.add(srcThread.copy(index = nextIdx))
                        baseUsedColors.add(nextIdx)
                        nextIdx
                    }
                }
            } else {
                // Keep colors separate from base design's active colors where possible
                val matchingUnused = if (srcThread != null) {
                    basePalette.firstOrNull { it.argb == srcThread.argb && it.index !in baseUsedColors }
                } else null
                if (matchingUnused != null) {
                    baseUsedColors.add(matchingUnused.index)
                    matchingUnused.index
                } else if (origIdx !in baseUsedColors && basePalette.any { it.index == origIdx }) {
                    baseUsedColors.add(origIdx)
                    origIdx
                } else {
                    val nextUnused = basePalette.firstOrNull { it.index !in baseUsedColors && it.index != 1 }
                    if (nextUnused != null && srcThread == null) {
                        baseUsedColors.add(nextUnused.index)
                        nextUnused.index
                    } else {
                        val nextIdx = (basePalette.maxOfOrNull { it.index } ?: -1) + 1
                        val fallback = ThreadCatalog.defaultPalette[origIdx % ThreadCatalog.defaultPalette.size]
                        basePalette.add((srcThread ?: fallback).copy(index = nextIdx))
                        baseUsedColors.add(nextIdx)
                        nextIdx
                    }
                }
            }
            colorRemap[origIdx] = targetIdx
        }

        val b1 = baseDoc.bounds
        val b2 = otherDoc.bounds
        val (dxOther, dyOther) = if (baseDoc.objects.isEmpty()) {
            -b2.centerX to -b2.centerY
        } else {
            when (placement) {
                MergePlacement.CENTER_OVERLAY -> (b1.centerX - b2.centerX) to (b1.centerY - b2.centerY)
                MergePlacement.SIDE_BY_SIDE_HORIZONTAL -> ((b1.right + gapMm - b2.left)) to (b1.centerY - b2.centerY)
                MergePlacement.STACKED_VERTICAL -> (b1.centerX - b2.centerX) to ((b1.bottom + gapMm - b2.top))
            }
        }

        val mergedOtherObjs = otherDoc.objects.mapIndexed { idx, obj ->
            val newColor = colorRemap[obj.colorIndex] ?: obj.colorIndex
            val shifted = translateObjectFast(obj, dxOther, dyOther)
            shifted.copy(
                id = "${obj.id}_m_${idx}_${System.nanoTime()}",
                colorIndex = newColor,
                cachedStitches = shifted.cachedStitches.map { it.copy(colorIndex = newColor) }
            )
        }

        val wasBaseEmpty = baseDoc.objects.isEmpty()
        val combined = if (wasBaseEmpty) {
            baseDoc.copy(
                objects = mergedOtherObjs,
                palette = basePalette,
                startEndMode = otherDoc.startEndMode,
                startAnchor = otherDoc.startAnchor?.let { PointMm(it.x + dxOther, it.y + dyOther) },
                endAnchor = otherDoc.endAnchor?.let { PointMm(it.x + dxOther, it.y + dyOther) },
                leadInJumpOffsetMm = otherDoc.leadInJumpOffsetMm,
                lockedStartDirection = otherDoc.lockedStartDirection,
                isDirty = true
            )
        } else {
            baseDoc.copy(
                objects = baseDoc.objects + mergedOtherObjs,
                palette = basePalette,
                lockedStartDirection = null,
                isDirty = true
            )
        }
        // Recenter the whole merged composition nicely around (0, 0) while preserving exact start/end anchors
        val combinedBounds = combined.bounds
        val centered = if (combined.objects.isNotEmpty()) {
            val sxOff = -combinedBounds.centerX
            val syOff = -combinedBounds.centerY
            fun shiftAnchor(pt: PointMm?): PointMm? = when {
                pt == null -> null
                combined.startEndMode == com.example.model.StartEndMode.CENTER_HOOP -> PointMm(0f, 0f)
                else -> PointMm(pt.x + sxOff, pt.y + syOff)
            }
            combined.copy(
                objects = combined.objects.map { translateObjectFast(it, sxOff, syOff) },
                startAnchor = shiftAnchor(combined.startAnchor),
                endAnchor = shiftAnchor(combined.endAnchor)
            )
        } else combined

        return syncStartEndAnchors(centered)
    }

    /**
     * Reverses an object's sewing order (entry <-> exit and stitch traversal direction).
     */
    fun reverseObjectStitchDirection(obj: EmbroideryObject): EmbroideryObject {
        if (obj.locked) return obj
        return when (val g = obj.geometry) {
            is ObjectGeometry.RawStitchBlock -> {
                val baseStitches = if (obj.cachedStitches.isNotEmpty()) {
                    obj.cachedStitches
                } else {
                    g.stitches.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, obj.colorIndex) }
                }
                val filteredReversed = baseStitches
                    .filter { it.kind != StitchKind.END && it.kind != StitchKind.COLOR_CHANGE }
                    .asReversed()
                    .dropWhile { it.kind != StitchKind.NORMAL }
                    .dropLastWhile { it.kind != StitchKind.NORMAL }
                val rawPts = filteredReversed
                    .filter { it.kind == StitchKind.NORMAL }
                    .map { PointMm(it.x, it.y) }
                if (rawPts.isEmpty()) return obj
                val updated = obj.copy(
                    geometry = ObjectGeometry.RawStitchBlock(rawPts),
                    params = obj.params.copy(reverseStitchPath = false),
                    trimBeforeEntry = false,
                    cachedStitches = filteredReversed
                )
                val (startPt, endPt) = normalEndpointsOf(updated)
                updated.copy(entryPoint = startPt, exitPoint = endPt)
            }
            is ObjectGeometry.OpenShape -> {
                val regen = regenerate(
                    obj.copy(
                        geometry = ObjectGeometry.OpenShape(g.points.reversed()),
                        trimBeforeEntry = false
                    )
                )
                val (startPt, endPt) = normalEndpointsOf(regen)
                regen.copy(entryPoint = startPt, exitPoint = endPt)
            }
            is ObjectGeometry.ColumnPairs -> {
                val regen = regenerate(
                    obj.copy(
                        geometry = ObjectGeometry.ColumnPairs(g.railA.reversed(), g.railB.reversed()),
                        trimBeforeEntry = false
                    )
                )
                val (startPt, endPt) = normalEndpointsOf(regen)
                regen.copy(entryPoint = startPt, exitPoint = endPt)
            }
            else -> {
                val regen = regenerate(
                    obj.copy(
                        params = obj.params.copy(reverseStitchPath = !obj.params.reverseStitchPath),
                        trimBeforeEntry = false
                    )
                )
                val (startPt, endPt) = normalEndpointsOf(regen)
                regen.copy(entryPoint = startPt, exitPoint = endPt)
            }
        }
    }

    /**
     * Reorders machine execution sequence, closed loops, scanline angles, and individual stitch directions
     * so stitching reliably starts from the requested edge, center, reverse sequence, or custom canvas tap coordinate.
     */
    fun reorderMachinePath(
        doc: com.example.model.DesignDocument,
        direction: com.example.model.MachineStartDirection? = null,
        customStartPoint: PointMm? = null,
        keepColorGrouping: Boolean = true,
        arabicUi: Boolean = true
    ): com.example.model.DesignDocument {
        if (doc.objects.isEmpty()) return doc

        if (direction == com.example.model.MachineStartDirection.REVERSE_SEQUENCE && customStartPoint == null) {
            val reversedObjs = doc.objects.reversed().map { obj ->
                reverseObjectStitchDirection(obj).copy(entryPoint = null, exitPoint = null)
            }
            return doc.copy(
                objects = reversedObjs,
                startEndMode = com.example.model.StartEndMode.AUTO_FIRST_LAST,
                startAnchor = null,
                endAnchor = null,
                leadInJumpOffsetMm = null,
                lockedStartDirection = null,
                isDirty = true
            )
        }

        // Break jump-separated RawStitchBlock islands (>= 4.0mm jump / TRIM / JUMP) so each motif routes cleanly
        val expanded = doc.objects.flatMap { obj ->
            if (!obj.locked && obj.visible && obj.geometry is ObjectGeometry.RawStitchBlock) {
                splitObjectIntoJumpParts(obj, jumpGapMm = 4.0f, arabicUi = arabicUi)
            } else {
                listOf(obj)
            }
        }

        val visibleBounds = boundsOfPoints(
            expanded.filter { it.visible }.flatMap { it.cachedStitches.map { s -> PointMm(s.x, s.y) } }
        )

        fun startScore(pt: PointMm): Float = when {
            customStartPoint != null -> hypot(pt.x - customStartPoint.x, pt.y - customStartPoint.y)
            direction == com.example.model.MachineStartDirection.TOP_TO_BOTTOM -> pt.y
            direction == com.example.model.MachineStartDirection.BOTTOM_TO_TOP -> -pt.y
            direction == com.example.model.MachineStartDirection.LEFT_TO_RIGHT -> pt.x
            direction == com.example.model.MachineStartDirection.RIGHT_TO_LEFT -> -pt.x
            direction == com.example.model.MachineStartDirection.CENTER_OUT ->
                hypot(pt.x - visibleBounds.centerX, pt.y - visibleBounds.centerY)
            else -> pt.y
        }

        fun pointMetric(pt: PointMm, referenceStart: PointMm?): Float {
            return if (customStartPoint != null && referenceStart != null) {
                hypot(pt.x - referenceStart.x, pt.y - referenceStart.y)
            } else {
                startScore(pt)
            }
        }

        fun normalEndpoints(obj: EmbroideryObject): Pair<PointMm, PointMm> {
            val pts = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
            val list = pts.ifEmpty { obj.cachedStitches }
            return if (list.isNotEmpty()) {
                PointMm(list.first().x, list.first().y) to PointMm(list.last().x, list.last().y)
            } else {
                val c = boundsOfObject(obj).center
                c to c
            }
        }

        fun bestObjectScore(obj: EmbroideryObject): Float {
            if (!obj.visible || obj.cachedStitches.isEmpty()) return Float.MAX_VALUE
            return obj.cachedStitches.minOf { s -> startScore(PointMm(s.x, s.y)) }
        }

        fun orientObjectAlongDirection(obj: EmbroideryObject, referenceStart: PointMm? = null): EmbroideryObject {
            if (obj.locked || obj.cachedStitches.size < 2) return obj.copy(entryPoint = null, exitPoint = null)

            var current = obj
            val g = current.geometry

            // 1. Rotate closed RawStitchBlock rings so stitch[0] genuinely sits at the requested start edge/point
            if (g is ObjectGeometry.RawStitchBlock && g.stitches.size >= 4) {
                val ringGap = hypot(g.stitches.last().x - g.stitches.first().x, g.stitches.last().y - g.stitches.first().y)
                if (ringGap <= 6.0f) {
                    val baseRing = if (ringGap <= 1.2f) g.stitches.dropLast(1) else g.stitches
                    if (baseRing.size >= 3) {
                        val bestIdx = baseRing.indices.minByOrNull { idx -> pointMetric(baseRing[idx], referenceStart) } ?: 0
                        if (bestIdx != 0) {
                            val rotated = baseRing.drop(bestIdx) + baseRing.take(bestIdx) +
                                if (ringGap <= 1.2f) listOf(baseRing[bestIdx]) else emptyList()
                            current = regenerate(current.copy(geometry = ObjectGeometry.RawStitchBlock(rotated)))
                        }
                    }
                }
            } else if (g is ObjectGeometry.ClosedShape && g.points.size >= 3) {
                // Rotate polygon vertex order so underlay / run border begins at the optimal vertex
                val bestVtxIdx = g.points.indices.minByOrNull { idx -> pointMetric(g.points[idx], referenceStart) } ?: 0
                val rotatedPts = if (bestVtxIdx != 0) {
                    g.points.drop(bestVtxIdx) + g.points.take(bestVtxIdx)
                } else g.points

                val cleanBase = current.copy(
                    geometry = ObjectGeometry.ClosedShape(rotatedPts),
                    params = current.params.copy(reverseStitchPath = false)
                )
                current = regenerate(cleanBase)

                // For Tatami / Satin fills, choose between angleDeg and (angleDeg + 180) so scanlines
                // progress in the desired direction WITHOUT reversing underlay after fill!
                if (current.params.stitchType == StitchType.TATAMI || current.params.stitchType == StitchType.SATIN) {
                    val flippedAngle = (current.params.stitchAngleDeg + 180f) % 360f
                    val altCandidate = regenerate(
                        cleanBase.copy(params = cleanBase.params.copy(stitchAngleDeg = flippedAngle))
                    )
                    val curFirst = normalEndpoints(current).first
                    val altFirst = normalEndpoints(altCandidate).first
                    if (pointMetric(altFirst, referenceStart) + 0.15f < pointMetric(curFirst, referenceStart)) {
                        current = altCandidate
                    }
                }
            }

            // 2. For non-fill or linear shapes (or if exit is closer than entry), orient entry vs exit
            val isParametricFill = current.geometry is ObjectGeometry.ClosedShape &&
                (current.params.stitchType == StitchType.TATAMI || current.params.stitchType == StitchType.SATIN)
            if (!isParametricFill) {
                val (firstPt, lastPt) = normalEndpoints(current)
                val firstMetric = pointMetric(firstPt, referenceStart)
                val lastMetric = pointMetric(lastPt, referenceStart)
                if (lastMetric + 0.15f < firstMetric) {
                    current = reverseObjectStitchDirection(current)
                }
            }

            return current.copy(entryPoint = null, exitPoint = null)
        }

        val isDirectionalEdge = customStartPoint == null &&
            direction != null &&
            direction != com.example.model.MachineStartDirection.CENTER_OUT

        fun orderSubset(items: List<EmbroideryObject>, initialRef: PointMm?): List<EmbroideryObject> {
            if (items.size <= 1) {
                return items.map { orientObjectAlongDirection(it, initialRef) }
            }
            val remaining = items.toMutableList()
            val result = mutableListOf<EmbroideryObject>()

            // Pick the object closest to start direction / custom point
            val firstIdx = remaining.indices.minByOrNull { idx ->
                val obj = remaining[idx]
                if (initialRef != null && !isDirectionalEdge && customStartPoint == null) {
                    val (f, l) = normalEndpoints(obj)
                    min(hypot(f.x - initialRef.x, f.y - initialRef.y), hypot(l.x - initialRef.x, l.y - initialRef.y)) * 0.35f +
                        bestObjectScore(obj)
                } else {
                    bestObjectScore(obj)
                }
            } ?: 0
            var current = orientObjectAlongDirection(
                remaining.removeAt(firstIdx),
                if (isDirectionalEdge) null else (customStartPoint ?: initialRef)
            )
            result.add(current)

            while (remaining.isNotEmpty()) {
                val (_, curExit) = normalEndpoints(current)
                val nextIdx = remaining.indices.minByOrNull { idx ->
                    val cand = remaining[idx]
                    val (f, l) = normalEndpoints(cand)
                    val travelDist = min(hypot(f.x - curExit.x, f.y - curExit.y), hypot(l.x - curExit.x, l.y - curExit.y))
                    val dirScore = bestObjectScore(cand)
                    if (customStartPoint != null || direction == com.example.model.MachineStartDirection.CENTER_OUT) {
                        travelDist * 0.7f + dirScore * 0.3f
                    } else {
                        dirScore * 1.35f + travelDist * 0.15f
                    }
                } ?: 0
                val chosen = remaining.removeAt(nextIdx)
                current = orientObjectAlongDirection(
                    chosen,
                    if (customStartPoint != null) curExit else null
                )
                result.add(current)
            }
            return result
        }

        val orderedObjects = if (keepColorGrouping) {
            val grouped = expanded.groupBy { it.colorIndex }
            val orderedGroups = grouped.entries.sortedBy { (_, objs) ->
                objs.minOfOrNull { bestObjectScore(it) } ?: Float.MAX_VALUE
            }
            val out = mutableListOf<EmbroideryObject>()
            var prevExit: PointMm? = null
            for ((_, groupObjs) in orderedGroups) {
                val orderedGroup = orderSubset(groupObjs, prevExit)
                out.addAll(orderedGroup)
                prevExit = orderedGroup.lastOrNull()?.let { normalEndpoints(it).second } ?: prevExit
            }
            out
        } else {
            orderSubset(expanded, null)
        }

        return doc.copy(
            objects = orderedObjects,
            startEndMode = com.example.model.StartEndMode.AUTO_FIRST_LAST,
            startAnchor = null,
            endAnchor = null,
            leadInJumpOffsetMm = null,
            lockedStartDirection = if (customStartPoint == null) direction else null,
            isDirty = true
        )
    }

    data class CleanStitchListResult(
        val stitches: List<StitchPoint>,
        val removedDeadStitches: Int,
        val removedPhantomTrims: Int,
        val removedMicroJumps: Int
    )

    data class CleanDesignStats(
        val doc: com.example.model.DesignDocument,
        val removedDeadStitches: Int,
        val removedPhantomTrims: Int,
        val removedMicroJumps: Int
    ) {
        val totalRemoved: Int get() = removedDeadStitches + removedPhantomTrims + removedMicroJumps
    }

    /**
     * Filters zero-length / micro dead stitches (< [minDeadStitchMm]) and phantom trims / duplicate jumps
     * (< [minJumpTrimMm] or stacked without intervening normal stitches) while preserving contour anchors.
     */
    fun cleanStitchList(
        stitches: List<StitchPoint>,
        removeDeadStitches: Boolean = true,
        minDeadStitchMm: Float = 0.40f,
        removePhantomTrims: Boolean = true,
        minJumpTrimMm: Float = 1.50f
    ): CleanStitchListResult {
        if (stitches.isEmpty()) {
            return CleanStitchListResult(stitches, 0, 0, 0)
        }
        var removedDead = 0
        var removedTrims = 0
        var removedJumps = 0

        val pass1 = mutableListOf<StitchPoint>()
        var pendingTravel: StitchPoint? = null
        var seenNormal = false

        for (i in stitches.indices) {
            val s = stitches[i]
            if (s.kind == StitchKind.TRIM || s.kind == StitchKind.JUMP) {
                if (removePhantomTrims) {
                    if (!seenNormal) {
                        // Leading trim/jump inside an object before any stitch is phantom
                        if (s.kind == StitchKind.TRIM) removedTrims++ else removedJumps++
                        continue
                    }
                    if (pendingTravel != null) {
                        // Collapse stacked consecutive trims/jumps into a single travel command
                        if (pendingTravel.kind == StitchKind.TRIM) removedTrims++ else removedJumps++
                    }
                    pendingTravel = s
                } else {
                    pass1.add(s)
                }
                continue
            }

            if (s.kind == StitchKind.NORMAL) {
                if (pendingTravel != null) {
                    val prev = pass1.lastOrNull()
                    val jumpDist = if (prev != null) hypot(s.x - prev.x, s.y - prev.y) else 0f
                    if (prev != null && jumpDist < minJumpTrimMm) {
                        // Phantom trim / micro-jump under threshold
                        if (pendingTravel.kind == StitchKind.TRIM) removedTrims++ else removedJumps++
                    } else {
                        pass1.add(pendingTravel)
                    }
                    pendingTravel = null
                }

                if (removeDeadStitches && pass1.isNotEmpty() && pass1.last().kind == StitchKind.NORMAL) {
                    val prev = pass1.last()
                    val dist = hypot(s.x - prev.x, s.y - prev.y)
                    val isSegmentEnd = (i == stitches.lastIndex) ||
                        (stitches[i + 1].kind == StitchKind.JUMP || stitches[i + 1].kind == StitchKind.TRIM)
                    if (dist < 0.05f || (dist < minDeadStitchMm && !isSegmentEnd)) {
                        removedDead++
                        continue
                    }
                }
                pass1.add(s)
                seenNormal = true
            } else {
                pass1.add(s)
            }
        }

        // Trailing trims/jumps after the final normal stitch inside an object are phantom
        if (pendingTravel != null) {
            if (pendingTravel.kind == StitchKind.TRIM) removedTrims++ else removedJumps++
        }
        while (removePhantomTrims && pass1.isNotEmpty() &&
            (pass1.last().kind == StitchKind.TRIM || pass1.last().kind == StitchKind.JUMP)
        ) {
            val popped = pass1.removeAt(pass1.lastIndex)
            if (popped.kind == StitchKind.TRIM) removedTrims++ else removedJumps++
        }

        return CleanStitchListResult(
            stitches = pass1,
            removedDeadStitches = removedDead,
            removedPhantomTrims = removedTrims,
            removedMicroJumps = removedJumps
        )
    }

    /**
     * Removes dead / micro stitches and phantom trims/jumps across [targetIds] (or the whole design if empty).
     */
    fun cleanDeadStitchesAndPhantomTrims(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        removeDeadStitches: Boolean = true,
        minDeadStitchMm: Float = 0.40f,
        removePhantomTrims: Boolean = true,
        minJumpTrimMm: Float = 1.50f
    ): CleanDesignStats {
        val cleanAll = targetIds.isEmpty()
        var totalDead = 0
        var totalTrims = 0
        var totalJumps = 0

        val cleanedObjs = doc.objects.map { obj ->
            if (obj.locked || (!cleanAll && obj.id !in targetIds)) {
                obj
            } else {
                val res = cleanStitchList(
                    stitches = obj.cachedStitches,
                    removeDeadStitches = removeDeadStitches,
                    minDeadStitchMm = minDeadStitchMm,
                    removePhantomTrims = removePhantomTrims,
                    minJumpTrimMm = minJumpTrimMm
                )
                totalDead += res.removedDeadStitches
                totalTrims += res.removedPhantomTrims
                totalJumps += res.removedMicroJumps

                val newParams = if (removeDeadStitches) {
                    obj.params.copy(minDeadStitchMm = minDeadStitchMm)
                } else {
                    obj.params.copy(minDeadStitchMm = 0f)
                }
                val newGeom = when (val g = obj.geometry) {
                    is ObjectGeometry.RawStitchBlock -> {
                        val cleanedRawPts = res.stitches.map { PointMm(it.x, it.y) }
                        ObjectGeometry.RawStitchBlock(if (cleanedRawPts.size >= 2) cleanedRawPts else g.stitches)
                    }
                    else -> g
                }
                obj.copy(
                    geometry = newGeom,
                    params = newParams,
                    cachedStitches = res.stitches
                )
            }
        }

        val updatedDoc = syncStartEndAnchors(
            doc.copy(
                objects = cleanedObjs,
                isDirty = doc.isDirty || (totalDead + totalTrims + totalJumps) > 0
            )
        )
        return CleanDesignStats(
            doc = updatedDoc,
            removedDeadStitches = totalDead,
            removedPhantomTrims = totalTrims,
            removedMicroJumps = totalJumps
        )
    }

    data class JumpInspectionStats(
        val totalJumpCommands: Int,
        val shortJumpCommands: Int,
        val longJumpCommands: Int,
        val sameColorShortGaps: Int,
        val totalRemovableShortJumps: Int,
        val preservedTrims: Int
    )

    data class ShortJumpRemovalStats(
        val doc: com.example.model.DesignDocument,
        val removedShortJumps: Int,
        val mergedSameColorGaps: Int,
        val preservedLongJumps: Int,
        val preservedColorTrims: Int
    ) {
        val totalRemoved: Int get() = removedShortJumps + mergedSameColorGaps
    }

    private fun processObjectJumpChains(
        stitches: List<StitchPoint>,
        thresholdMm: Float,
        buildFiltered: Boolean
    ): Pair<List<StitchPoint>, Triple<Int, Int, Int>> {
        // Triple(shortRemoved, longPreserved, trimsCount)
        if (stitches.isEmpty()) return stitches to Triple(0, 0, 0)
        val safeThresh = thresholdMm.coerceIn(0.2f, 25.0f)
        val out = if (buildFiltered) ArrayList<StitchPoint>(stitches.size) else emptyList<StitchPoint>().toMutableList()
        var shortRemoved = 0
        var longPreserved = 0
        var trimsCount = 0

        var i = 0
        val n = stitches.size
        var lastAnchor: StitchPoint? = null
        while (i < n) {
            val s = stitches[i]
            if (s.kind != StitchKind.JUMP) {
                if (s.kind == StitchKind.TRIM) trimsCount++
                if (buildFiltered) out.add(s)
                lastAnchor = s
                i++
                continue
            }

            // Collect contiguous JUMP chain [runStart..runEnd]
            val runStart = i
            var runEnd = i
            while (runEnd + 1 < n && stitches[runEnd + 1].kind == StitchKind.JUMP) {
                runEnd++
            }
            val nextAnchor: StitchPoint? = if (runEnd + 1 < n) stitches[runEnd + 1] else null

            // Measure path length and end-to-end displacement across the jump run
            var polyLen = 0f
            var prevPt = lastAnchor ?: stitches[runStart]
            for (k in runStart..runEnd) {
                val curPt = stitches[k]
                polyLen += hypot(curPt.x - prevPt.x, curPt.y - prevPt.y)
                prevPt = curPt
            }
            if (nextAnchor != null) {
                polyLen += hypot(nextAnchor.x - prevPt.x, nextAnchor.y - prevPt.y)
            }
            val directSpan = when {
                lastAnchor != null && nextAnchor != null ->
                    hypot(nextAnchor.x - lastAnchor.x, nextAnchor.y - lastAnchor.y)
                lastAnchor != null ->
                    hypot(stitches[runEnd].x - lastAnchor.x, stitches[runEnd].y - lastAnchor.y)
                nextAnchor != null ->
                    hypot(nextAnchor.x - stitches[runStart].x, nextAnchor.y - stitches[runStart].y)
                else -> 0f
            }
            val effectiveJumpMm = max(directSpan, polyLen)
            val hasTrimBoundary = (lastAnchor?.kind == StitchKind.TRIM) || (nextAnchor?.kind == StitchKind.TRIM)
            val runLen = runEnd - runStart + 1

            // Keep long jumps (>= thresholdMm) intact; also keep explicit jumps tied directly to a TRIM boundary unless shorter than 1.5mm
            val isShortJump = !hasTrimBoundary && effectiveJumpMm < safeThresh
            if (isShortJump) {
                shortRemoved += runLen
            } else {
                longPreserved += runLen
                if (buildFiltered) {
                    for (k in runStart..runEnd) {
                        out.add(stitches[k])
                    }
                }
            }
            i = runEnd + 1
        }
        return out to Triple(shortRemoved, longPreserved, trimsCount)
    }

    /**
     * Scans target objects (or full design when [targetIds] is empty) and counts short jumps strictly < [maxJumpDistanceMm],
     * distinguishing them from long jumps (>= [maxJumpDistanceMm]) and trims.
     */
    fun inspectShortJumps(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        maxJumpDistanceMm: Float = 5.0f
    ): JumpInspectionStats {
        val safeThresh = maxJumpDistanceMm.coerceIn(0.2f, 25.0f)
        val applyAll = targetIds.isEmpty()
        var shortJumps = 0
        var longJumps = 0
        var preservedTrims = 0
        var sameColorShortGaps = 0

        var prevEligible: EmbroideryObject? = null
        var prevVisibleAny: EmbroideryObject? = null

        for (obj in doc.objects) {
            if (!obj.visible || obj.cachedStitches.isEmpty()) continue
            val eligible = !obj.locked && (applyAll || obj.id in targetIds)
            val isColorSwitch = prevVisibleAny != null && prevVisibleAny.colorIndex != obj.colorIndex
            val hasBoundaryTrim = prevVisibleAny != null && (obj.trimBeforeEntry || (isColorSwitch && doc.trimOnColorChange))
            if (hasBoundaryTrim) preservedTrims++

            if (eligible) {
                val (_, counts) = processObjectJumpChains(obj.cachedStitches, safeThresh, buildFiltered = false)
                shortJumps += counts.first
                longJumps += counts.second
                preservedTrims += counts.third

                if (prevEligible != null &&
                    prevEligible === prevVisibleAny &&
                    prevEligible.colorIndex == obj.colorIndex &&
                    !obj.trimBeforeEntry &&
                    prevEligible.geometry is ObjectGeometry.RawStitchBlock &&
                    obj.geometry is ObjectGeometry.RawStitchBlock
                ) {
                    val exitPt = prevEligible.cachedStitches.lastOrNull { it.kind == StitchKind.NORMAL }
                        ?: prevEligible.cachedStitches.last()
                    val entryPt = obj.cachedStitches.firstOrNull { it.kind == StitchKind.NORMAL }
                        ?: obj.cachedStitches.first()
                    val gap = hypot(entryPt.x - exitPt.x, entryPt.y - exitPt.y)
                    if (gap in 0.8f..safeThresh && gap < safeThresh) {
                        sameColorShortGaps++
                    }
                }
                prevEligible = obj
            } else {
                prevEligible = null
            }
            prevVisibleAny = obj
        }

        return JumpInspectionStats(
            totalJumpCommands = shortJumps + longJumps,
            shortJumpCommands = shortJumps,
            longJumpCommands = longJumps,
            sameColorShortGaps = sameColorShortGaps,
            totalRemovableShortJumps = shortJumps + sameColorShortGaps,
            preservedTrims = preservedTrims
        )
    }

    /**
     * Removes ONLY short jump commands strictly < [maxJumpDistanceMm] and merges short same-color unlocked gaps (< [maxJumpDistanceMm] with no TRIM),
     * while strictly preserving long jumps (>= [maxJumpDistanceMm]), TRIM markers, and color changes.
     */
    fun removeShortJumps(
        doc: com.example.model.DesignDocument,
        maxJumpDistanceMm: Float = 5.0f,
        targetIds: Set<String> = emptySet()
    ): ShortJumpRemovalStats {
        val safeThresh = maxJumpDistanceMm.coerceIn(0.2f, 25.0f)
        val applyAll = targetIds.isEmpty()
        var removedShortJumps = 0
        var mergedGaps = 0
        var preservedLongJumps = 0
        var preservedColorTrims = 0

        // Step 1: Strip only short JUMP chains inside each eligible object
        val step1Objects = ArrayList<EmbroideryObject>(doc.objects.size)
        for (obj in doc.objects) {
            if (obj.locked || !obj.visible || (!applyAll && obj.id !in targetIds) || obj.cachedStitches.isEmpty()) {
                step1Objects.add(obj)
                continue
            }
            val (filteredStitches, counts) = processObjectJumpChains(obj.cachedStitches, safeThresh, buildFiltered = true)
            removedShortJumps += counts.first
            preservedLongJumps += counts.second
            if (counts.first > 0) {
                val newGeom = when (val g = obj.geometry) {
                    is ObjectGeometry.RawStitchBlock -> {
                        val pts = filteredStitches.map { PointMm(it.x, it.y) }
                        ObjectGeometry.RawStitchBlock(if (pts.size >= 2) pts else g.stitches)
                    }
                    else -> g
                }
                step1Objects.add(obj.copy(geometry = newGeom, cachedStitches = filteredStitches))
            } else {
                step1Objects.add(obj)
            }
        }

        // Step 2: Merge adjacent unlocked same-color RawStitchBlock fragments separated by a short gap (< maxJumpDistanceMm) without TRIM
        val outObjects = ArrayList<EmbroideryObject>(step1Objects.size)
        var prevWasEligibleRaw = false
        for (obj in step1Objects) {
            val prevOut = outObjects.lastOrNull()
            if (prevOut != null && prevOut.visible && obj.visible) {
                val isColorSwitch = prevOut.colorIndex != obj.colorIndex
                if (obj.trimBeforeEntry || (isColorSwitch && doc.trimOnColorChange)) {
                    preservedColorTrims++
                }
            }

            val isEligibleRaw = !obj.locked &&
                obj.visible &&
                (applyAll || obj.id in targetIds) &&
                obj.geometry is ObjectGeometry.RawStitchBlock &&
                obj.cachedStitches.isNotEmpty()

            if (isEligibleRaw &&
                prevWasEligibleRaw &&
                prevOut != null &&
                prevOut.colorIndex == obj.colorIndex &&
                !obj.trimBeforeEntry
            ) {
                val exitPt = prevOut.cachedStitches.lastOrNull { it.kind == StitchKind.NORMAL } ?: prevOut.cachedStitches.last()
                val entryPt = obj.cachedStitches.firstOrNull { it.kind == StitchKind.NORMAL } ?: obj.cachedStitches.first()
                val gap = hypot(entryPt.x - exitPt.x, entryPt.y - exitPt.y)
                if (gap in 0.8f..safeThresh && gap < safeThresh) {
                    val combinedStitches = ArrayList<StitchPoint>(prevOut.cachedStitches.size + obj.cachedStitches.size)
                    combinedStitches.addAll(prevOut.cachedStitches)
                    combinedStitches.addAll(obj.cachedStitches)
                    val combinedRaw = combinedStitches.map { PointMm(it.x, it.y) }
                    outObjects[outObjects.lastIndex] = prevOut.copy(
                        geometry = ObjectGeometry.RawStitchBlock(combinedRaw),
                        cachedStitches = combinedStitches
                    )
                    mergedGaps++
                    prevWasEligibleRaw = true
                    continue
                }
            }

            outObjects.add(obj)
            prevWasEligibleRaw = isEligibleRaw
        }

        val totalRemoved = removedShortJumps + mergedGaps
        val updatedDoc = if (totalRemoved > 0) {
            syncStartEndAnchors(
                doc.copy(
                    objects = outObjects,
                    isDirty = true
                )
            )
        } else {
            doc
        }
        return ShortJumpRemovalStats(
            doc = updatedDoc,
            removedShortJumps = removedShortJumps,
            mergedSameColorGaps = mergedGaps,
            preservedLongJumps = preservedLongJumps,
            preservedColorTrims = preservedColorTrims
        )
    }

    /**
     * Adds a pre-embroidery machine Jump offset (e.g. 5 cm = 50 mm, 10 cm = 100 mm) before stitching begins,
     * or clears it when [distanceCm] <= 0.
     */
    fun applyLeadInJump(
        doc: com.example.model.DesignDocument,
        distanceCm: Float,
        direction: com.example.model.LeadInJumpDirection = com.example.model.LeadInJumpDirection.FROM_TOP,
        fromHoopCenter: Boolean = false
    ): com.example.model.DesignDocument {
        if (fromHoopCenter) {
            val firstPt = doc.currentFirstStitch ?: return doc
            val offset = PointMm(-firstPt.x, -firstPt.y)
            val dist = hypot(offset.x, offset.y)
            return doc.copy(
                leadInJumpOffsetMm = if (dist >= 0.5f) offset else null,
                startEndMode = com.example.model.StartEndMode.AUTO_FIRST_LAST,
                startAnchor = null,
                isDirty = true
            )
        }
        if (distanceCm <= 0.05f) {
            return doc.copy(
                leadInJumpOffsetMm = null,
                isDirty = true
            )
        }
        val distMm = (distanceCm * 10f).coerceIn(5f, 300f)
        val offset = PointMm(direction.offsetXSign * distMm, direction.offsetYSign * distMm)
        return doc.copy(
            leadInJumpOffsetMm = offset,
            startEndMode = com.example.model.StartEndMode.AUTO_FIRST_LAST,
            startAnchor = null,
            isDirty = true
        )
    }

    enum class SpeedOptimizeLevel(
        val label: String,
        val labelAr: String,
        val spacingMultiplier: Float,
        val minMicroMm: Float,
        val targetStitchLenMm: Float,
        val minJumpTrimMm: Float,
        val simplifyHeavyUnderlay: Boolean
    ) {
        SAFE_FAST(
            label = "Gentle Speed Boost",
            labelAr = "تسريع خفيف وآمن (حفاظ على الشكل)",
            spacingMultiplier = 1.12f,
            minMicroMm = 0.55f,
            targetStitchLenMm = 4.6f,
            minJumpTrimMm = 2.4f,
            simplifyHeavyUnderlay = false
        ),
        BALANCED_PROD(
            label = "Balanced Production",
            labelAr = "تسريع إنتاجي متوازن (موصى به)",
            spacingMultiplier = 1.22f,
            minMicroMm = 0.72f,
            targetStitchLenMm = 5.0f,
            minJumpTrimMm = 3.0f,
            simplifyHeavyUnderlay = true
        ),
        TURBO_MAX(
            label = "Maximum Machine Speed",
            labelAr = "أقصى سرعة للماكينة الحقيقية",
            spacingMultiplier = 1.32f,
            minMicroMm = 0.90f,
            targetStitchLenMm = 5.5f,
            minJumpTrimMm = 3.6f,
            simplifyHeavyUnderlay = true
        )
    }

    data class MachineTimeEstimate(
        val stitches: Int,
        val trimsAndJumps: Int,
        val colorStops: Int,
        val estimatedSeconds: Int
    )

    data class SpeedOptimizeStats(
        val doc: com.example.model.DesignDocument,
        val before: MachineTimeEstimate,
        val after: MachineTimeEstimate,
        val removedMicroStitches: Int,
        val removedTrimsAndJumps: Int
    ) {
        val stitchesSaved: Int get() = (before.stitches - after.stitches).coerceAtLeast(0)
        val secondsSaved: Int get() = (before.estimatedSeconds - after.estimatedSeconds).coerceAtLeast(0)
        val timeSavedPercent: Int
            get() = if (before.estimatedSeconds > 0) {
                ((secondsSaved * 100f) / before.estimatedSeconds).roundToInt().coerceIn(0, 99)
            } else 0
    }

    /**
     * Estimates real industrial embroidery machine runtime in seconds:
     * - Micro stitches (< 0.9 mm) force head deceleration (~380 SPM)
     * - Normal balanced stitches (0.9..4.5 mm) run at ~900 SPM
     * - Trims/Jumps add deceleration + tie-in overhead; Color Stops add needle change overhead
     */
    fun estimateMachineTime(doc: com.example.model.DesignDocument): MachineTimeEstimate {
        val visibleObjs = doc.objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
        if (visibleObjs.isEmpty()) return MachineTimeEstimate(0, 0, 0, 0)

        var normalCount = 0
        var trimsAndJumps = 0
        var colorStops = 1
        var totalSec = 2.0f

        var prevColor = visibleObjs.first().colorIndex
        var prevExit: PointMm? = null

        for ((objIdx, obj) in visibleObjs.withIndex()) {
            if (objIdx > 0) {
                if (obj.colorIndex != prevColor) {
                    colorStops++
                    if (doc.trimOnColorChange || obj.trimBeforeEntry) {
                        trimsAndJumps++
                    }
                    totalSec += 12.0f
                } else {
                    val entry = obj.cachedStitches.firstOrNull()
                    val jumpDist = if (prevExit != null && entry != null) {
                        hypot(entry.x - prevExit.x, entry.y - prevExit.y)
                    } else 0f
                    if (obj.trimBeforeEntry || jumpDist >= 3.5f) {
                        trimsAndJumps++
                        totalSec += 4.8f
                    }
                }
            }
            prevColor = obj.colorIndex

            var lastNormal: PointMm? = null
            for (s in obj.cachedStitches) {
                when (s.kind) {
                    StitchKind.TRIM -> {
                        trimsAndJumps++
                        totalSec += 4.8f
                    }
                    StitchKind.JUMP -> {
                        trimsAndJumps++
                        totalSec += 1.6f
                    }
                    StitchKind.NORMAL -> {
                        normalCount++
                        val cur = PointMm(s.x, s.y)
                        if (lastNormal != null) {
                            val d = hypot(cur.x - lastNormal.x, cur.y - lastNormal.y)
                            totalSec += when {
                                d < 0.90f -> 1f / 6.33f
                                d > 4.80f -> 1f / 11.3f
                                else -> 1f / 15.0f
                            }
                        } else {
                            totalSec += 1f / 12.0f
                        }
                        lastNormal = cur
                    }
                    else -> Unit
                }
            }
            val exitPt = obj.cachedStitches.lastOrNull()
            if (exitPt != null) prevExit = PointMm(exitPt.x, exitPt.y)
        }
        return MachineTimeEstimate(
            stitches = normalCount,
            trimsAndJumps = trimsAndJumps,
            colorStops = colorStops,
            estimatedSeconds = totalSec.roundToInt().coerceAtLeast(1)
        )
    }

    private fun decimateSlowRawStitches(
        stitches: List<StitchPoint>,
        minStepMm: Float,
        maxCombinedLenMm: Float
    ): Pair<List<StitchPoint>, Int> {
        if (stitches.size < 4) return stitches to 0
        val out = mutableListOf<StitchPoint>()
        var removed = 0
        var i = 0
        while (i < stitches.size) {
            val cur = stitches[i]
            if (cur.kind != StitchKind.NORMAL || out.isEmpty() || out.last().kind != StitchKind.NORMAL) {
                out.add(cur)
                i++
                continue
            }
            val prev = out.last()
            val d1 = hypot(cur.x - prev.x, cur.y - prev.y)
            val next = stitches.getOrNull(i + 1)
            if (next != null && next.kind == StitchKind.NORMAL && d1 < minStepMm) {
                val combined = hypot(next.x - prev.x, next.y - prev.y)
                if (combined <= maxCombinedLenMm) {
                    val v1x = cur.x - prev.x
                    val v1y = cur.y - prev.y
                    val v2x = next.x - cur.x
                    val v2y = next.y - cur.y
                    val d2 = hypot(v2x, v2y)
                    val dot = if (d1 > 0.001f && d2 > 0.001f) {
                        (v1x * v2x + v1y * v2y) / (d1 * d2)
                    } else 1f
                    if (dot > 0.55f || d1 < 0.45f) {
                        removed++
                        i++
                        continue
                    }
                }
            }
            out.add(cur)
            i++
        }
        return out to removed
    }

    /**
     * Optimizes the design for faster, smoother stitching on physical embroidery machines:
     * - Cleans slow micro-stitches (< [level.minMicroMm]) & unnecessary phantom trims
     * - Increases stitch step length & loosens over-dense spacing safely
     * - Simplifies heavy double/tatami underlays that double needle count
     * - Reorders objects within color blocks via nearest-neighbor to minimize jump distance
     */
    fun optimizeDesignForMachineSpeed(
        doc: com.example.model.DesignDocument,
        level: SpeedOptimizeLevel = SpeedOptimizeLevel.BALANCED_PROD,
        targetIds: Set<String> = emptySet(),
        keepColorsSeparate: Boolean = true
    ): SpeedOptimizeStats {
        val before = estimateMachineTime(doc)
        val optimizeAll = targetIds.isEmpty()
        var removedMicro = 0
        var removedTrims = 0

        val optimizedObjs = doc.objects.map { obj ->
            if (obj.locked || (!optimizeAll && obj.id !in targetIds)) {
                obj
            } else {
                val cleanRes = cleanStitchList(
                    stitches = obj.cachedStitches,
                    removeDeadStitches = true,
                    minDeadStitchMm = level.minMicroMm,
                    removePhantomTrims = true,
                    minJumpTrimMm = level.minJumpTrimMm
                )
                removedMicro += cleanRes.removedDeadStitches
                removedTrims += cleanRes.removedPhantomTrims + cleanRes.removedMicroJumps

                val newParams = obj.params.copy(
                    stitchSpacingMm = (obj.params.stitchSpacingMm * level.spacingMultiplier).coerceIn(0.32f, 0.78f),
                    stitchLengthMm = max(obj.params.stitchLengthMm, level.targetStitchLenMm).coerceIn(2.0f, 6.0f),
                    minDeadStitchMm = max(obj.params.minDeadStitchMm, level.minMicroMm),
                    underlay1 = if (level.simplifyHeavyUnderlay &&
                        (obj.params.underlay1 == UnderlayType.TATAMI || obj.params.underlay1 == UnderlayType.DOUBLE_ZIGZAG)
                    ) UnderlayType.CENTER_RUN else obj.params.underlay1,
                    underlay2 = if (level == SpeedOptimizeLevel.TURBO_MAX ||
                        (level.simplifyHeavyUnderlay && obj.params.underlay2 != UnderlayType.NONE)
                    ) UnderlayType.NONE else obj.params.underlay2
                )

                when (val g = obj.geometry) {
                    is ObjectGeometry.RawStitchBlock -> {
                        val (decimated, decRemoved) = decimateSlowRawStitches(
                            stitches = cleanRes.stitches,
                            minStepMm = level.minMicroMm,
                            maxCombinedLenMm = level.targetStitchLenMm
                        )
                        removedMicro += decRemoved
                        val rawPts = decimated.map { PointMm(it.x, it.y) }
                        obj.copy(
                            geometry = ObjectGeometry.RawStitchBlock(if (rawPts.size >= 2) rawPts else g.stitches),
                            params = newParams,
                            cachedStitches = decimated
                        )
                    }
                    else -> regenerate(obj.copy(params = newParams))
                }
            }
        }

        fun objEndpoints(obj: EmbroideryObject): Pair<PointMm, PointMm> {
            val pts = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
            val list = pts.ifEmpty { obj.cachedStitches }
            return if (list.isNotEmpty()) {
                PointMm(list.first().x, list.first().y) to PointMm(list.last().x, list.last().y)
            } else {
                val c = boundsOfObject(obj).center
                c to c
            }
        }

        fun reorderNearest(items: List<EmbroideryObject>, startRef: PointMm?): List<EmbroideryObject> {
            if (items.size <= 1) return items
            val remaining = items.toMutableList()
            val out = mutableListOf<EmbroideryObject>()
            val firstIdx = if (startRef != null) {
                remaining.indices.minByOrNull { idx ->
                    val (f, l) = objEndpoints(remaining[idx])
                    min(hypot(f.x - startRef.x, f.y - startRef.y), hypot(l.x - startRef.x, l.y - startRef.y))
                } ?: 0
            } else 0
            var cur = remaining.removeAt(firstIdx)
            if (startRef != null && !cur.locked) {
                val (f, l) = objEndpoints(cur)
                if (hypot(l.x - startRef.x, l.y - startRef.y) + 0.5f < hypot(f.x - startRef.x, f.y - startRef.y)) {
                    cur = reverseObjectStitchDirection(cur)
                }
            }
            out.add(cur)
            while (remaining.isNotEmpty()) {
                val (_, curExit) = objEndpoints(cur)
                val nextIdx = remaining.indices.minByOrNull { idx ->
                    val (f, l) = objEndpoints(remaining[idx])
                    min(hypot(f.x - curExit.x, f.y - curExit.y), hypot(l.x - curExit.x, l.y - curExit.y))
                } ?: 0
                var cand = remaining.removeAt(nextIdx)
                if (!cand.locked) {
                    val (f, l) = objEndpoints(cand)
                    if (hypot(l.x - curExit.x, l.y - curExit.y) + 0.5f < hypot(f.x - curExit.x, f.y - curExit.y)) {
                        cand = reverseObjectStitchDirection(cand)
                    }
                }
                out.add(cand)
                cur = cand
            }
            return out
        }

        val routedObjs = if (!optimizeAll) {
            optimizedObjs
        } else if (keepColorsSeparate) {
            val out = mutableListOf<EmbroideryObject>()
            var block = mutableListOf<EmbroideryObject>()
            var refExit: PointMm? = null
            for (obj in optimizedObjs) {
                if (block.isEmpty() || block.first().colorIndex == obj.colorIndex) {
                    block.add(obj)
                } else {
                    val sortedBlock = reorderNearest(block, refExit)
                    out.addAll(sortedBlock)
                    refExit = sortedBlock.lastOrNull()?.let { objEndpoints(it).second } ?: refExit
                    block = mutableListOf(obj)
                }
            }
            if (block.isNotEmpty()) {
                out.addAll(reorderNearest(block, refExit))
            }
            out
        } else {
            reorderNearest(optimizedObjs, null)
        }

        val lockedDir = doc.lockedStartDirection
        val finalDoc = if (lockedDir != null && optimizeAll) {
            reorderMachinePath(
                doc = doc.copy(objects = routedObjs, isDirty = true),
                direction = lockedDir,
                customStartPoint = null,
                keepColorGrouping = keepColorsSeparate
            )
        } else {
            syncStartEndAnchors(
                doc.copy(
                    objects = routedObjs,
                    isDirty = true
                )
            )
        }
        val after = estimateMachineTime(finalDoc)
        return SpeedOptimizeStats(
            doc = finalDoc,
            before = before,
            after = after,
            removedMicroStitches = removedMicro,
            removedTrimsAndJumps = removedTrims
        )
    }

    // --- Full Trim Management (Manual Add / Remove & Auto Trim Control) ---

    data class TrimManagementStats(
        val doc: com.example.model.DesignDocument,
        val trimsBefore: Int,
        val trimsAfter: Int,
        val modifiedCount: Int
    )

    data class TrimTapResult(
        val stats: TrimManagementStats,
        val foundAndChanged: Boolean,
        val snappedPoint: PointMm?
    )

    fun countDocumentTrims(doc: com.example.model.DesignDocument): Int {
        val visible = doc.objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
        if (visible.isEmpty()) return 0
        var count = 0
        var prevObj: EmbroideryObject? = null
        for ((idx, obj) in visible.withIndex()) {
            val isColorSwitch = prevObj != null && prevObj.colorIndex != obj.colorIndex
            if (idx > 0 && (obj.trimBeforeEntry || (isColorSwitch && doc.trimOnColorChange))) {
                count++
            }
            count += obj.cachedStitches.count { it.kind == StitchKind.TRIM }
            prevObj = obj
        }
        return count
    }

    fun addTrimToObjects(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        includeColorChanges: Boolean = true
    ): TrimManagementStats {
        val beforeCount = countDocumentTrims(doc)
        val applyAll = targetIds.isEmpty()
        var modified = 0

        val updated = doc.objects.mapIndexed { idx, obj ->
            val shouldAdd = when {
                idx == 0 -> false
                applyAll -> !obj.locked
                obj.id in targetIds -> !obj.locked
                idx == 1 && doc.objects.first().id in targetIds -> !obj.locked
                else -> false
            }
            if (shouldAdd && !obj.trimBeforeEntry) {
                modified++
                obj.copy(trimBeforeEntry = true)
            } else {
                obj
            }
        }

        val nextTrimOnColor = if (includeColorChanges) true else doc.trimOnColorChange
        val nextDoc = doc.copy(
            objects = updated,
            trimOnColorChange = nextTrimOnColor,
            isDirty = doc.isDirty || modified > 0 || nextTrimOnColor != doc.trimOnColorChange
        )
        return TrimManagementStats(
            doc = nextDoc,
            trimsBefore = beforeCount,
            trimsAfter = countDocumentTrims(nextDoc),
            modifiedCount = modified
        )
    }

    fun removeTrimsFromDoc(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        disableColorChangeTrims: Boolean = false
    ): TrimManagementStats {
        val beforeCount = countDocumentTrims(doc)
        val applyAll = targetIds.isEmpty()
        var modified = 0

        val updated = doc.objects.map { obj ->
            if (obj.locked || (!applyAll && obj.id !in targetIds)) {
                obj
            } else {
                val hadEntryTrim = obj.trimBeforeEntry
                val internalTrimCount = obj.cachedStitches.count { it.kind == StitchKind.TRIM }
                if (!hadEntryTrim && internalTrimCount == 0) {
                    obj
                } else {
                    modified += (if (hadEntryTrim) 1 else 0) + internalTrimCount
                    val stripped = if (internalTrimCount > 0) {
                        obj.cachedStitches.filter { it.kind != StitchKind.TRIM }
                    } else obj.cachedStitches
                    val newGeom = if (internalTrimCount > 0 && obj.geometry is ObjectGeometry.RawStitchBlock) {
                        val pts = stripped.map { PointMm(it.x, it.y) }
                        ObjectGeometry.RawStitchBlock(if (pts.size >= 2) pts else obj.geometry.stitches)
                    } else obj.geometry
                    obj.copy(
                        geometry = newGeom,
                        trimBeforeEntry = false,
                        cachedStitches = stripped
                    )
                }
            }
        }

        val nextTrimOnColor = if (applyAll && disableColorChangeTrims) false else doc.trimOnColorChange
        val nextDoc = doc.copy(
            objects = updated,
            trimOnColorChange = nextTrimOnColor,
            isDirty = doc.isDirty || modified > 0 || nextTrimOnColor != doc.trimOnColorChange
        )
        return TrimManagementStats(
            doc = nextDoc,
            trimsBefore = beforeCount,
            trimsAfter = countDocumentTrims(nextDoc),
            modifiedCount = modified
        )
    }

    /**
     * Applies automatic TRIM control rules:
     * - Enable/disable automatic trims on color changes
     * - Split & add TRIM before any jump longer than [addTrimOnJumpsOverMm]
     * - Remove short/unnecessary trims shorter than [removeShortTrimsUnderMm]
     */
    fun applyAutoTrimRules(
        doc: com.example.model.DesignDocument,
        trimOnColorChange: Boolean = true,
        addTrimOnJumpsOverMm: Float? = null,
        removeShortTrimsUnderMm: Float? = null,
        arabicUi: Boolean = true
    ): TrimManagementStats {
        val beforeCount = countDocumentTrims(doc)
        var workingObjs = doc.objects

        // 1. Remove short/phantom internal & entry trims below threshold
        if (removeShortTrimsUnderMm != null && removeShortTrimsUnderMm > 0.1f) {
            val shortLimit = removeShortTrimsUnderMm.coerceIn(0.4f, 15.0f)
            workingObjs = workingObjs.mapIndexed { idx, obj ->
                if (obj.locked) {
                    obj
                } else {
                    val prevObj = workingObjs.getOrNull(idx - 1)
                    val prevExit = prevObj?.cachedStitches?.lastOrNull()
                    val curEntry = obj.cachedStitches.firstOrNull()
                    val entryDist = if (prevExit != null && curEntry != null) {
                        hypot(curEntry.x - prevExit.x, curEntry.y - prevExit.y)
                    } else Float.MAX_VALUE
                    val isColorSwitch = prevObj != null && prevObj.colorIndex != obj.colorIndex
                    val dropEntryTrim = obj.trimBeforeEntry && entryDist < shortLimit && !(isColorSwitch && trimOnColorChange)

                    val cleanRes = cleanStitchList(
                        stitches = obj.cachedStitches,
                        removeDeadStitches = false,
                        removePhantomTrims = true,
                        minJumpTrimMm = shortLimit
                    )
                    val newGeom = if (cleanRes.removedPhantomTrims > 0 && obj.geometry is ObjectGeometry.RawStitchBlock) {
                        val pts = cleanRes.stitches.map { PointMm(it.x, it.y) }
                        ObjectGeometry.RawStitchBlock(if (pts.size >= 2) pts else obj.geometry.stitches)
                    } else obj.geometry

                    obj.copy(
                        geometry = newGeom,
                        trimBeforeEntry = if (dropEntryTrim) false else obj.trimBeforeEntry,
                        cachedStitches = cleanRes.stitches
                    )
                }
            }
        }

        // 2. Split internal long jumps inside single objects & add TRIM on long jumps >= addTrimOnJumpsOverMm
        if (addTrimOnJumpsOverMm != null && addTrimOnJumpsOverMm > 0.5f) {
            val jumpLimit = addTrimOnJumpsOverMm.coerceIn(1.0f, 50.0f)
            workingObjs = workingObjs.flatMap { obj ->
                if (obj.locked || !obj.visible || obj.cachedStitches.size < 4) {
                    listOf(obj)
                } else {
                    val parts = splitObjectIntoJumpParts(obj, jumpGapMm = jumpLimit, arabicUi = arabicUi)
                    if (parts.size > 1) {
                        parts.mapIndexed { partIdx, pObj ->
                            if (partIdx == 0) pObj else pObj.copy(trimBeforeEntry = true)
                        }
                    } else {
                        parts
                    }
                }
            }

            var prevExit: StitchPoint? = null
            workingObjs = workingObjs.mapIndexed { idx, obj ->
                val entry = obj.cachedStitches.firstOrNull()
                val dist = if (idx > 0 && prevExit != null && entry != null) {
                    hypot(entry.x - prevExit!!.x, entry.y - prevExit!!.y)
                } else 0f
                val updated = if (idx > 0 && !obj.locked && dist >= jumpLimit && !obj.trimBeforeEntry) {
                    obj.copy(trimBeforeEntry = true)
                } else obj
                obj.cachedStitches.lastOrNull()?.let { prevExit = it }
                updated
            }
        }

        val nextDoc = syncStartEndAnchors(
            doc.copy(
                objects = workingObjs,
                trimOnColorChange = trimOnColorChange,
                isDirty = true
            )
        )
        val afterCount = countDocumentTrims(nextDoc)
        return TrimManagementStats(
            doc = nextDoc,
            trimsBefore = beforeCount,
            trimsAfter = afterCount,
            modifiedCount = abs(afterCount - beforeCount)
        )
    }

    /**
     * Inserts or removes a TRIM cut near the user's tapped coordinate [pointMm] on the canvas:
     * - When [addMode] is true: either enables `trimBeforeEntry` on a nearby object boundary,
     *   or cleanly splits an object at the tapped stitch and adds a TRIM cut right at that point.
     * - When [addMode] is false: finds the nearest active TRIM (entry trim, color-change trim, or internal TRIM)
     *   within [snapRadiusMm] and removes/disables it cleanly.
     */
    fun applyTrimAtCanvasPoint(
        doc: com.example.model.DesignDocument,
        pointMm: PointMm,
        addMode: Boolean,
        snapRadiusMm: Float = 12f,
        arabicUi: Boolean = true
    ): TrimTapResult {
        val beforeCount = countDocumentTrims(doc)
        if (doc.objects.isEmpty()) {
            return TrimTapResult(TrimManagementStats(doc, beforeCount, beforeCount, 0), false, null)
        }

        if (addMode) {
            // 1. Check if tap is near an existing object entry/transition boundary (<= 5.5mm)
            var bestBoundaryIdx = -1
            var bestBoundaryDist = 5.5f
            var bestBoundaryPt: PointMm? = null

            for (i in 1 until doc.objects.size) {
                val prev = doc.objects[i - 1]
                val cur = doc.objects[i]
                if (!cur.visible || cur.locked || cur.cachedStitches.isEmpty()) continue
                val entry = cur.cachedStitches.first()
                val exit = prev.cachedStitches.lastOrNull()
                val dEntry = hypot(entry.x - pointMm.x, entry.y - pointMm.y)
                val dExit = if (exit != null) hypot(exit.x - pointMm.x, exit.y - pointMm.y) else Float.MAX_VALUE
                val minD = min(dEntry, dExit)
                if (minD <= bestBoundaryDist && !cur.trimBeforeEntry) {
                    bestBoundaryDist = minD
                    bestBoundaryIdx = i
                    bestBoundaryPt = if (dExit < dEntry && exit != null) PointMm(exit.x, exit.y) else PointMm(entry.x, entry.y)
                }
            }

            if (bestBoundaryIdx > 0) {
                val updated = doc.objects.toMutableList()
                updated[bestBoundaryIdx] = updated[bestBoundaryIdx].copy(trimBeforeEntry = true)
                val nextDoc = syncStartEndAnchors(doc.copy(objects = updated, isDirty = true))
                return TrimTapResult(
                    stats = TrimManagementStats(nextDoc, beforeCount, countDocumentTrims(nextDoc), 1),
                    foundAndChanged = true,
                    snappedPoint = bestBoundaryPt
                )
            }

            // 2. Otherwise find the nearest interior stitch in any unlocked visible object and split + add TRIM
            var bestObjIdx = -1
            var bestStitchIdx = -1
            var bestDist = snapRadiusMm
            var bestPt: PointMm? = null

            for ((oIdx, obj) in doc.objects.withIndex()) {
                if (!obj.visible || obj.locked) continue
                val normals = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
                if (normals.size < 4) continue
                for (sIdx in 1 until (normals.size - 2)) {
                    val s = normals[sIdx]
                    val d = hypot(s.x - pointMm.x, s.y - pointMm.y)
                    if (d < bestDist) {
                        bestDist = d
                        bestObjIdx = oIdx
                        bestStitchIdx = sIdx
                        bestPt = PointMm(s.x, s.y)
                    }
                }
            }

            if (bestObjIdx >= 0 && bestStitchIdx >= 1) {
                val target = doc.objects[bestObjIdx]
                val normals = target.cachedStitches.filter { it.kind == StitchKind.NORMAL }.map { PointMm(it.x, it.y) }
                val leftPts = normals.subList(0, bestStitchIdx + 1)
                val rightPts = normals.subList(bestStitchIdx + 1, normals.size)
                if (leftPts.size >= 2 && rightPts.size >= 2) {
                    val pLabel = if (arabicUi) "قسم" else "Seg"
                    val preservedType = if (target.params.stitchType.isChenille) target.params.stitchType else StitchType.CHENILLE_MOSS
                    val leftObj = regenerate(
                        EmbroideryObject(
                            id = target.id,
                            name = "${target.name} ($pLabel 1)",
                            toolLabel = target.toolLabel,
                            colorIndex = target.colorIndex,
                            geometry = ObjectGeometry.RawStitchBlock(leftPts),
                            params = target.params.copy(stitchType = preservedType),
                            visible = target.visible,
                            locked = target.locked,
                            trimBeforeEntry = target.trimBeforeEntry
                        )
                    )
                    val rightObj = regenerate(
                        EmbroideryObject(
                            id = "${target.id}_trim_${System.nanoTime()}",
                            name = "${target.name} ($pLabel 2)",
                            toolLabel = target.toolLabel,
                            colorIndex = target.colorIndex,
                            geometry = ObjectGeometry.RawStitchBlock(rightPts),
                            params = target.params.copy(stitchType = preservedType),
                            visible = target.visible,
                            locked = target.locked,
                            trimBeforeEntry = true
                        )
                    )
                    val updated = doc.objects.toMutableList()
                    updated.removeAt(bestObjIdx)
                    updated.addAll(bestObjIdx, listOf(leftObj, rightObj))
                    val nextDoc = syncStartEndAnchors(doc.copy(objects = updated, isDirty = true))
                    return TrimTapResult(
                        stats = TrimManagementStats(nextDoc, beforeCount, countDocumentTrims(nextDoc), 1),
                        foundAndChanged = true,
                        snappedPoint = bestPt
                    )
                }
            }

            return TrimTapResult(TrimManagementStats(doc, beforeCount, beforeCount, 0), false, null)
        } else {
            // Remove mode: find closest active trim marker (entry trim, color-change trim, or internal TRIM)
            var bestType = 0 // 1 = entry boundary, 2 = internal trim
            var bestObjIdx = -1
            var bestInternalIdx = -1
            var bestDist = snapRadiusMm
            var bestPt: PointMm? = null

            var prevVisible: EmbroideryObject? = null
            for ((oIdx, obj) in doc.objects.withIndex()) {
                if (!obj.visible || obj.cachedStitches.isEmpty()) continue
                val isColorSwitch = prevVisible != null && prevVisible.colorIndex != obj.colorIndex
                val hasActiveBoundaryTrim = prevVisible != null && (obj.trimBeforeEntry || (isColorSwitch && doc.trimOnColorChange))
                if (hasActiveBoundaryTrim && !obj.locked) {
                    val prevExit = prevVisible!!.cachedStitches.last()
                    val curEntry = obj.cachedStitches.first()
                    val dExit = hypot(prevExit.x - pointMm.x, prevExit.y - pointMm.y)
                    val dEntry = hypot(curEntry.x - pointMm.x, curEntry.y - pointMm.y)
                    val d = min(dExit, dEntry)
                    if (d <= bestDist) {
                        bestDist = d
                        bestType = 1
                        bestObjIdx = oIdx
                        bestPt = PointMm(prevExit.x, prevExit.y)
                    }
                }
                if (!obj.locked) {
                    for ((sIdx, st) in obj.cachedStitches.withIndex()) {
                        if (st.kind == StitchKind.TRIM) {
                            val d = hypot(st.x - pointMm.x, st.y - pointMm.y)
                            if (d <= bestDist) {
                                bestDist = d
                                bestType = 2
                                bestObjIdx = oIdx
                                bestInternalIdx = sIdx
                                bestPt = PointMm(st.x, st.y)
                            }
                        }
                    }
                }
                prevVisible = obj
            }

            if (bestType == 1 && bestObjIdx > 0) {
                val updated = doc.objects.toMutableList()
                val target = updated[bestObjIdx]
                val prevObj = updated.take(bestObjIdx).lastOrNull { it.visible && it.cachedStitches.isNotEmpty() }
                val wasColorSwitch = prevObj != null && prevObj.colorIndex != target.colorIndex
                updated[bestObjIdx] = target.copy(trimBeforeEntry = false)
                val nextTrimOnColor = if (wasColorSwitch && doc.trimOnColorChange) false else doc.trimOnColorChange
                val nextDoc = syncStartEndAnchors(
                    doc.copy(objects = updated, trimOnColorChange = nextTrimOnColor, isDirty = true)
                )
                return TrimTapResult(
                    stats = TrimManagementStats(nextDoc, beforeCount, countDocumentTrims(nextDoc), 1),
                    foundAndChanged = true,
                    snappedPoint = bestPt
                )
            } else if (bestType == 2 && bestObjIdx >= 0 && bestInternalIdx >= 0) {
                val updated = doc.objects.toMutableList()
                val target = updated[bestObjIdx]
                val stripped = target.cachedStitches.filterIndexed { idx, _ -> idx != bestInternalIdx }
                val newGeom = if (target.geometry is ObjectGeometry.RawStitchBlock) {
                    val pts = stripped.map { PointMm(it.x, it.y) }
                    ObjectGeometry.RawStitchBlock(if (pts.size >= 2) pts else target.geometry.stitches)
                } else target.geometry
                updated[bestObjIdx] = target.copy(geometry = newGeom, cachedStitches = stripped)
                val nextDoc = syncStartEndAnchors(doc.copy(objects = updated, isDirty = true))
                return TrimTapResult(
                    stats = TrimManagementStats(nextDoc, beforeCount, countDocumentTrims(nextDoc), 1),
                    foundAndChanged = true,
                    snappedPoint = bestPt
                )
            }

            return TrimTapResult(TrimManagementStats(doc, beforeCount, beforeCount, 0), false, null)
        }
    }

    // -------------------------------------------------------------------------
    // Wilcom Pro Quality & Machine Prep Tools
    // -------------------------------------------------------------------------

    data class OverlapRemovalStats(
        val doc: com.example.model.DesignDocument,
        val removedStitches: Int,
        val affectedObjects: Int
    )

    data class PathConnectStats(
        val doc: com.example.model.DesignDocument,
        val trimsChanged: Int,
        val bridgesCount: Int
    )

    private fun normalEndpointsOf(obj: EmbroideryObject): Pair<PointMm, PointMm> {
        val normals = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
        val list = normals.ifEmpty { obj.cachedStitches }
        return if (list.isNotEmpty()) {
            PointMm(list.first().x, list.first().y) to PointMm(list.last().x, list.last().y)
        } else {
            val c = boundsOfObject(obj).center
            c to c
        }
    }

    private fun orientObjectTowardPoint(obj: EmbroideryObject, targetEntry: PointMm): EmbroideryObject {
        if (obj.locked || obj.cachedStitches.size < 2) return obj
        val distToTarget = { p: PointMm -> hypot(p.x - targetEntry.x, p.y - targetEntry.y) }
        var current = obj
        when (val g = current.geometry) {
            is ObjectGeometry.RawStitchBlock -> {
                if (g.stitches.size >= 4) {
                    val ringGap = hypot(g.stitches.last().x - g.stitches.first().x, g.stitches.last().y - g.stitches.first().y)
                    if (ringGap <= 6.0f) {
                        val baseRing = if (ringGap <= 1.2f) g.stitches.dropLast(1) else g.stitches
                        if (baseRing.size >= 3) {
                            val bestIdx = baseRing.indices.minByOrNull { idx -> distToTarget(baseRing[idx]) } ?: 0
                            if (bestIdx != 0) {
                                val rotated = baseRing.drop(bestIdx) + baseRing.take(bestIdx) +
                                    if (ringGap <= 1.2f) listOf(baseRing[bestIdx]) else emptyList()
                                current = regenerate(current.copy(geometry = ObjectGeometry.RawStitchBlock(rotated)))
                            }
                        }
                    } else {
                        val dStart = distToTarget(g.stitches.first())
                        val dEnd = distToTarget(g.stitches.last())
                        if (dEnd + 0.5f < dStart) {
                            current = reverseObjectStitchDirection(current)
                        }
                    }
                }
            }
            is ObjectGeometry.OpenShape -> {
                val (curStart, curEnd) = normalEndpointsOf(current)
                if (distToTarget(curEnd) + 0.5f < distToTarget(curStart)) {
                    current = reverseObjectStitchDirection(current)
                }
            }
            is ObjectGeometry.ColumnPairs -> {
                val (curStart, curEnd) = normalEndpointsOf(current)
                if (distToTarget(curEnd) + 0.5f < distToTarget(curStart)) {
                    current = reverseObjectStitchDirection(current)
                }
            }
            is ObjectGeometry.ClosedShape -> {
                if (g.points.size >= 3) {
                    val bestVtx = g.points.indices.minByOrNull { idx -> distToTarget(g.points[idx]) } ?: 0
                    val rotatedPts = if (bestVtx != 0) g.points.drop(bestVtx) + g.points.take(bestVtx) else g.points
                    val base = regenerate(
                        current.copy(
                            geometry = ObjectGeometry.ClosedShape(rotatedPts),
                            params = current.params.copy(reverseStitchPath = false)
                        )
                    )
                    if (base.params.stitchType == StitchType.TATAMI || base.params.stitchType == StitchType.SATIN) {
                        val altAngle = (base.params.stitchAngleDeg + 180f) % 360f
                        val alt = regenerate(base.copy(params = base.params.copy(stitchAngleDeg = altAngle)))
                        val dBase = distToTarget(normalEndpointsOf(base).first)
                        val dAlt = distToTarget(normalEndpointsOf(alt).first)
                        val bestDirObj = if (dAlt + 0.25f < dBase) alt else base
                        val rev = regenerate(bestDirObj.copy(params = bestDirObj.params.copy(reverseStitchPath = true)))
                        val dDir = distToTarget(normalEndpointsOf(bestDirObj).first)
                        val dRev = distToTarget(normalEndpointsOf(rev).first)
                        current = if (dRev + 0.5f < dDir) rev else bestDirObj
                    } else {
                        val rev = regenerate(base.copy(params = base.params.copy(reverseStitchPath = true)))
                        current = if (distToTarget(normalEndpointsOf(rev).first) + 0.5f < distToTarget(normalEndpointsOf(base).first)) rev else base
                    }
                }
            }
            is ObjectGeometry.LetteringShape -> Unit
        }
        val (e, x) = normalEndpointsOf(current)
        return current.copy(entryPoint = e, exitPoint = x)
    }

    /**
     * Wilcom Closest Join (أقرب نقطة توصيل):
     * Reorders objects and rotates/reverses entry/exit points so each object starts
     * as close as possible to the previous object's exit point.
     */
    fun applyClosestJoin(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        keepColorGrouping: Boolean = true
    ): com.example.model.DesignDocument {
        if (doc.objects.size < 2) return doc
        val applyAll = targetIds.isEmpty() || targetIds.size == doc.objects.size

        fun chainObjects(objs: List<EmbroideryObject>, initialRef: PointMm?): List<EmbroideryObject> {
            if (objs.isEmpty()) return emptyList()
            val remaining = objs.toMutableList()
            val out = mutableListOf<EmbroideryObject>()

            val firstIdx = if (initialRef != null) {
                remaining.indices.minByOrNull { i ->
                    val (s, e) = normalEndpointsOf(remaining[i])
                    min(
                        hypot(s.x - initialRef.x, s.y - initialRef.y),
                        hypot(e.x - initialRef.x, e.y - initialRef.y)
                    )
                } ?: 0
            } else 0
            val firstRaw = remaining.removeAt(firstIdx)
            val firstOriented = if (initialRef != null) orientObjectTowardPoint(firstRaw, initialRef) else firstRaw
            out.add(firstOriented)
            var curExit = normalEndpointsOf(firstOriented).second

            while (remaining.isNotEmpty()) {
                val nextIdx = remaining.indices.minByOrNull { i ->
                    val o = remaining[i]
                    if (o.cachedStitches.isEmpty()) Float.MAX_VALUE
                    else o.cachedStitches.minOf { pt -> hypot(pt.x - curExit.x, pt.y - curExit.y) }
                } ?: 0
                val rawNext = remaining.removeAt(nextIdx)
                val oriented = orientObjectTowardPoint(rawNext, curExit)
                out.add(oriented)
                curExit = normalEndpointsOf(oriented).second
            }
            return out
        }

        val updatedObjects = if (applyAll) {
            if (keepColorGrouping) {
                val colorOrder = mutableListOf<Int>()
                val grouped = linkedMapOf<Int, MutableList<EmbroideryObject>>()
                for (o in doc.objects) {
                    if (o.colorIndex !in grouped) {
                        colorOrder.add(o.colorIndex)
                        grouped[o.colorIndex] = mutableListOf()
                    }
                    grouped[o.colorIndex]!!.add(o)
                }
                val result = mutableListOf<EmbroideryObject>()
                var prevExit: PointMm? = null
                for (c in colorOrder) {
                    val chained = chainObjects(grouped[c] ?: emptyList(), prevExit)
                    result.addAll(chained)
                    if (chained.isNotEmpty()) prevExit = normalEndpointsOf(chained.last()).second
                }
                result
            } else {
                chainObjects(doc.objects, null)
            }
        } else {
            // Re-orient selected subset relative to preceding stitch exit, keeping selection order compact
            val selectedIndices = doc.objects.mapIndexedNotNull { idx, o -> if (o.id in targetIds) idx else null }
            if (selectedIndices.isEmpty()) return doc
            val anchorIdx = (selectedIndices.first() - 1).coerceAtLeast(0)
            val initRef = if (selectedIndices.first() > 0) normalEndpointsOf(doc.objects[anchorIdx]).second else null
            val selectedObjs = selectedIndices.map { doc.objects[it] }
            val chainedSel = chainObjects(selectedObjs, initRef)
            val out = doc.objects.toMutableList()
            selectedIndices.forEachIndexed { pos, origIdx ->
                out[origIdx] = chainedSel[pos]
            }
            out
        }

        return syncStartEndAnchors(
            doc.copy(
                objects = updatedObjects,
                leadInJumpOffsetMm = if (applyAll) null else doc.leadInJumpOffsetMm,
                isDirty = true
            )
        )
    }

    private fun convexHullPoints(points: List<PointMm>): List<PointMm> {
        if (points.size <= 3) return points
        val sorted = points.distinctBy { (it.x * 10f).roundToInt() to (it.y * 10f).roundToInt() }
            .sortedWith(compareBy<PointMm> { it.x }.thenBy { it.y })
        if (sorted.size <= 3) return sorted

        fun cross(o: PointMm, a: PointMm, b: PointMm): Float =
            (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

        val lower = mutableListOf<PointMm>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }
        val upper = mutableListOf<PointMm>()
        for (p in sorted.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }
        return (lower.dropLast(1) + upper.dropLast(1))
    }

    private fun coveragePolygonOfObject(obj: EmbroideryObject): List<PointMm> {
        return when (val g = obj.geometry) {
            is ObjectGeometry.ClosedShape -> g.points
            is ObjectGeometry.ColumnPairs -> {
                if (g.railA.size >= 2 && g.railB.size >= 2) g.railA + g.railB.asReversed()
                else emptyList()
            }
            else -> {
                val normals = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }.map { PointMm(it.x, it.y) }
                if (normals.size >= 6) convexHullPoints(normals) else emptyList()
            }
        }
    }

    /**
     * Wilcom Remove Overlaps (إزالة التداخل):
     * Trims away underlying fill stitches strictly buried under later overlapping objects,
     * tucked cleanly by [overlapMarginMm] inward so borders never gap.
     */
    fun removeOverlapsInDoc(
        doc: com.example.model.DesignDocument,
        overlapMarginMm: Float = 0.65f,
        targetIds: Set<String> = emptySet()
    ): OverlapRemovalStats {
        if (doc.objects.size < 2) return OverlapRemovalStats(doc, 0, 0)
        val applyAll = targetIds.isEmpty()
        var removedTotal = 0
        var affectedCount = 0

        val erodedUpperPolys = doc.objects.map { obj ->
            if (!obj.visible || obj.cachedStitches.size < 6) {
                emptyList()
            } else {
                val isOverlayArea = obj.params.stitchType != StitchType.RUN &&
                    obj.params.stitchType != StitchType.TRIPLE_RUN &&
                    obj.params.stitchType != StitchType.CHENILLE_CHAIN
                if (!isOverlayArea) emptyList()
                else {
                    val poly = coveragePolygonOfObject(obj)
                    if (poly.size >= 3) insetPolygon(poly, overlapMarginMm.coerceIn(0.2f, 2.0f)) else emptyList()
                }
            }
        }

        val updatedObjects = doc.objects.mapIndexed { idx, obj ->
            if (!obj.visible || obj.locked || (!applyAll && obj.id !in targetIds)) {
                obj
            } else {
                val isFillCandidate = obj.params.stitchType == StitchType.TATAMI ||
                    obj.params.stitchType == StitchType.SATIN ||
                    obj.params.stitchType == StitchType.CHENILLE_MOSS ||
                    obj.params.stitchType == StitchType.APPLIQUE ||
                    obj.geometry is ObjectGeometry.RawStitchBlock
                if (!isFillCandidate || obj.cachedStitches.size < 6) {
                    obj
                } else {
                    val bUnder = boundsOfObject(obj)
                    val upperMasks = mutableListOf<List<PointMm>>()
                    for (j in (idx + 1) until doc.objects.size) {
                        val mask = erodedUpperPolys[j]
                        if (mask.size < 3) continue
                        val bUpper = boundsOfObject(doc.objects[j])
                        val boxesOverlap = bUnder.left <= bUpper.right && bUnder.right >= bUpper.left &&
                            bUnder.top <= bUpper.bottom && bUnder.bottom >= bUpper.top
                        if (boxesOverlap) upperMasks.add(mask)
                    }
                    if (upperMasks.isEmpty()) {
                        obj
                    } else {
                        val filtered = mutableListOf<StitchPoint>()
                        var removedHere = 0
                        var skippedGap = false
                        for (st in obj.cachedStitches) {
                            val pt = PointMm(st.x, st.y)
                            val buried = st.kind == StitchKind.NORMAL && upperMasks.any { pointInPolygon(pt, it) }
                            if (buried) {
                                removedHere++
                                skippedGap = true
                            } else {
                                if (skippedGap && filtered.isNotEmpty() && st.kind == StitchKind.NORMAL) {
                                    filtered.add(StitchPoint(st.x, st.y, StitchKind.JUMP, obj.colorIndex))
                                }
                                filtered.add(st)
                                skippedGap = false
                            }
                        }
                        if (removedHere > 0 && filtered.count { it.kind == StitchKind.NORMAL } >= 2) {
                            removedTotal += removedHere
                            affectedCount++
                            val rawPts = filtered.filter { it.kind == StitchKind.NORMAL }.map { PointMm(it.x, it.y) }
                            val newGeom = if (obj.geometry is ObjectGeometry.RawStitchBlock && rawPts.size >= 2) {
                                ObjectGeometry.RawStitchBlock(rawPts)
                            } else {
                                ObjectGeometry.RawStitchBlock(rawPts.ifEmpty { listOf(bUnder.center) })
                            }
                            obj.copy(
                                geometry = newGeom,
                                cachedStitches = filtered
                            )
                        } else {
                            obj
                        }
                    }
                }
            }
        }

        val nextDoc = syncStartEndAnchors(
            doc.copy(
                objects = updatedObjects,
                isDirty = doc.isDirty || removedTotal > 0
            )
        )
        return OverlapRemovalStats(nextDoc, removedTotal, affectedCount)
    }

    /**
     * Enables or disables Tie-In / Tie-Off lock stitches (تثبيت غرز الأمان) across selected or all objects.
     */
    fun applyTieInOutToDoc(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        enable: Boolean = true
    ): com.example.model.DesignDocument {
        val applyAll = targetIds.isEmpty()
        val updated = doc.objects.map { obj ->
            if (obj.locked || (!applyAll && obj.id !in targetIds)) obj
            else regenerate(obj.copy(params = obj.params.copy(tieInOut = enable)))
        }
        return syncStartEndAnchors(doc.copy(objects = updated, isDirty = true))
    }

    /**
     * Applies fabric Pull Compensation (تعويض شد القماش, e.g. +0.35 mm) across selected or all objects.
     */
    fun applyPullCompensationToDoc(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        pullCompMm: Float = 0.35f
    ): com.example.model.DesignDocument {
        val applyAll = targetIds.isEmpty()
        val targetComp = pullCompMm.coerceIn(0f, 1.0f)
        val updated = doc.objects.map { obj ->
            if (obj.locked || (!applyAll && obj.id !in targetIds)) {
                obj
            } else if (obj.geometry is ObjectGeometry.RawStitchBlock) {
                val delta = targetComp - obj.params.pullCompMm
                if (abs(delta) < 0.01f) {
                    obj.copy(params = obj.params.copy(pullCompMm = targetComp))
                } else {
                    val b = boundsOfObject(obj)
                    val cx = b.centerX
                    val cy = b.centerY
                    val rx = (b.width * 0.5f).coerceAtLeast(1f)
                    val ry = (b.height * 0.5f).coerceAtLeast(1f)
                    val sx = ((rx + delta) / rx).coerceIn(0.85f, 1.25f)
                    val sy = ((ry + delta) / ry).coerceIn(0.85f, 1.25f)
                    val widened = obj.geometry.stitches.map { p ->
                        PointMm(cx + (p.x - cx) * sx, cy + (p.y - cy) * sy)
                    }
                    regenerate(
                        obj.copy(
                            geometry = ObjectGeometry.RawStitchBlock(widened),
                            params = obj.params.copy(pullCompMm = targetComp)
                        )
                    )
                }
            } else {
                regenerate(obj.copy(params = obj.params.copy(pullCompMm = targetComp)))
            }
        }
        return syncStartEndAnchors(doc.copy(objects = updated, isDirty = true))
    }

    /**
     * Wilcom Auto Underlay (بطانة تثبيت أوتوماتيك):
     * Picks the optimal underlay combination per object stitch type and width/size.
     */
    fun applyAutoUnderlayToDoc(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        enable: Boolean = true
    ): com.example.model.DesignDocument {
        val applyAll = targetIds.isEmpty()
        val updated = doc.objects.map { obj ->
            if (obj.locked || (!applyAll && obj.id !in targetIds)) {
                obj
            } else if (!enable) {
                regenerate(obj.copy(params = obj.params.copy(underlay1 = UnderlayType.NONE, underlay2 = UnderlayType.NONE)))
            } else {
                val b = boundsOfObject(obj)
                val minDim = min(b.width, b.height)
                val (u1, u2) = when (obj.params.stitchType) {
                    StitchType.RUN, StitchType.TRIPLE_RUN, StitchType.MOTIF_RUN, StitchType.CHENILLE_CHAIN ->
                        UnderlayType.NONE to UnderlayType.NONE
                    StitchType.TATAMI, StitchType.CHENILLE_MOSS -> {
                        if (minDim >= 8.0f) UnderlayType.EDGE_RUN to UnderlayType.TATAMI
                        else UnderlayType.EDGE_RUN to UnderlayType.CENTER_RUN
                    }
                    StitchType.SATIN, StitchType.APPLIQUE, StitchType.ZIGZAG -> {
                        when {
                            obj.geometry is ObjectGeometry.ColumnPairs -> {
                                if (obj.params.borderWidthMm >= 4.0f) UnderlayType.EDGE_RUN to UnderlayType.ZIGZAG
                                else UnderlayType.CENTER_RUN to UnderlayType.NONE
                            }
                            obj.geometry is ObjectGeometry.OpenShape -> UnderlayType.CENTER_RUN to UnderlayType.NONE
                            minDim >= 4.5f -> UnderlayType.EDGE_RUN to UnderlayType.ZIGZAG
                            else -> UnderlayType.CENTER_RUN to UnderlayType.NONE
                        }
                    }
                }
                regenerate(obj.copy(params = obj.params.copy(underlay1 = u1, underlay2 = u2)))
            }
        }
        return syncStartEndAnchors(doc.copy(objects = updated, isDirty = true))
    }

    /**
     * Auto Fit to Hoop (ملاءمة داخل الطارة):
     * Proportionally scales & centers the entire design inside the active hoop's safe inner area.
     */
    fun autoFitToHoop(
        doc: com.example.model.DesignDocument,
        marginRatio: Float = 0.90f
    ): com.example.model.DesignDocument {
        if (doc.objects.isEmpty()) return doc
        val hoop = ThreadCatalog.hoopById(doc.hoopId)
        val b = doc.bounds
        if (b.width < 0.2f || b.height < 0.2f) return doc

        val ratio = marginRatio.coerceIn(0.65f, 0.96f)
        val safeW: Float
        val safeH: Float
        if (hoop.isRound) {
            val diag = hypot(b.width, b.height).coerceAtLeast(0.5f)
            val maxDiag = min(hoop.widthMm, hoop.heightMm) * ratio
            val s = (maxDiag / diag).coerceIn(0.15f, 4.0f)
            return resizeDesignObjects(doc, targetIds = emptySet(), sx = s, sy = s, centerAtOrigin = true)
        } else {
            safeW = hoop.widthMm * ratio
            safeH = hoop.heightMm * ratio
            val s = min(safeW / b.width, safeH / b.height).coerceIn(0.15f, 4.0f)
            return resizeDesignObjects(doc, targetIds = emptySet(), sx = s, sy = s, centerAtOrigin = true)
        }
    }

    /**
     * Connect Paths Without Trim (ربط المسارات بدون قص):
     * Disables trims across transitions and inserts reversible running travel stitches
     * tagged with groupId="auto_connect_bridge" across same-color (or all) gaps > 1.5mm.
     */
    fun connectPathsWithoutTrim(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        connectDifferentColors: Boolean = false,
        maxBridgeGapMm: Float = 55f,
        arabicUi: Boolean = true
    ): PathConnectStats {
        if (doc.objects.isEmpty()) return PathConnectStats(doc, 0, 0)
        // Strip old bridges before rebuilding cleanly
        val baseObjs = doc.objects.filter { it.groupId != "auto_connect_bridge" }
        val applyAll = targetIds.isEmpty()
        var trimsDisabled = 0
        var bridgesAdded = 0
        val out = mutableListOf<EmbroideryObject>()

        var prevVisible: EmbroideryObject? = null
        for ((idx, rawObj) in baseObjs.withIndex()) {
            val isTarget = applyAll || rawObj.id in targetIds
            val internalTrims = rawObj.cachedStitches.count { it.kind == StitchKind.TRIM }
            var cleanedObj = if (isTarget && !rawObj.locked) {
                if (rawObj.trimBeforeEntry) trimsDisabled++
                if (internalTrims > 0) trimsDisabled += internalTrims
                val noTrimStitches = if (internalTrims > 0) {
                    rawObj.cachedStitches.filter { it.kind != StitchKind.TRIM }
                } else rawObj.cachedStitches
                val newGeom = if (internalTrims > 0 && rawObj.geometry is ObjectGeometry.RawStitchBlock) {
                    val pts = noTrimStitches.map { PointMm(it.x, it.y) }
                    ObjectGeometry.RawStitchBlock(if (pts.size >= 2) pts else rawObj.geometry.stitches)
                } else rawObj.geometry
                rawObj.copy(geometry = newGeom, trimBeforeEntry = false, cachedStitches = noTrimStitches)
            } else {
                rawObj
            }

            if (cleanedObj.visible && cleanedObj.cachedStitches.isNotEmpty() && prevVisible != null) {
                val sameColor = prevVisible!!.colorIndex == cleanedObj.colorIndex
                if (sameColor || connectDifferentColors) {
                    if (connectDifferentColors && !sameColor && !cleanedObj.locked) {
                        cleanedObj = cleanedObj.copy(
                            colorIndex = prevVisible!!.colorIndex,
                            cachedStitches = cleanedObj.cachedStitches.map { it.copy(colorIndex = prevVisible!!.colorIndex) }
                        )
                    }
                    val prevExit = normalEndpointsOf(prevVisible!!).second
                    val curEntry = normalEndpointsOf(cleanedObj).first
                    val gap = hypot(curEntry.x - prevExit.x, curEntry.y - prevExit.y)
                    if (gap in 1.5f..maxBridgeGapMm && isTarget) {
                        bridgesAdded++
                        val bridgeLabel = if (arabicUi) "جسر ربط مسار" else "Travel Bridge"
                        val bridgeObj = regenerate(
                            EmbroideryObject(
                                id = "bridge_${idx}_${System.nanoTime()}",
                                name = bridgeLabel,
                                toolLabel = "Connect Bridge",
                                colorIndex = prevVisible!!.colorIndex,
                                geometry = ObjectGeometry.OpenShape(listOf(prevExit, curEntry)),
                                params = StitchParams(
                                    stitchType = StitchType.RUN,
                                    stitchLengthMm = 3.2f,
                                    underlay1 = UnderlayType.NONE,
                                    underlay2 = UnderlayType.NONE
                                ),
                                groupId = "auto_connect_bridge",
                                trimBeforeEntry = false
                            )
                        )
                        out.add(bridgeObj)
                    }
                }
            }
            out.add(cleanedObj)
            if (cleanedObj.visible && cleanedObj.cachedStitches.isNotEmpty()) {
                prevVisible = cleanedObj
            }
        }

        val nextTrimOnColor = if (connectDifferentColors) false else doc.trimOnColorChange
        val nextDoc = syncStartEndAnchors(
            doc.copy(
                objects = out,
                trimOnColorChange = nextTrimOnColor,
                isDirty = true
            )
        )
        return PathConnectStats(nextDoc, trimsDisabled, bridgesAdded)
    }

    /**
     * Restore Paths With Trim (إرجاع المسارات بالقص):
     * Removes auto-generated running bridge connectors and restores TRIM cuts on object boundaries
     * with jump >= [minGapForTrimMm] or color changes, re-enabling automatic color-change trims.
     */
    fun restorePathsWithTrim(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        minGapForTrimMm: Float = 2.0f
    ): PathConnectStats {
        if (doc.objects.isEmpty()) return PathConnectStats(doc, 0, 0)
        val removedBridges = doc.objects.count { it.groupId == "auto_connect_bridge" }
        val baseObjs = doc.objects.filter { it.groupId != "auto_connect_bridge" }
        val applyAll = targetIds.isEmpty()
        var trimsEnabled = 0

        var prevVisible: EmbroideryObject? = null
        val restoredObjs = baseObjs.mapIndexed { idx, obj ->
            val isTarget = applyAll || obj.id in targetIds
            val updated = if (idx > 0 && isTarget && !obj.locked && obj.visible && obj.cachedStitches.isNotEmpty() && prevVisible != null) {
                val prevExit = normalEndpointsOf(prevVisible!!).second
                val curEntry = normalEndpointsOf(obj).first
                val gap = hypot(curEntry.x - prevExit.x, curEntry.y - prevExit.y)
                val colorSwitch = prevVisible!!.colorIndex != obj.colorIndex
                if ((gap >= minGapForTrimMm || colorSwitch) && !obj.trimBeforeEntry) {
                    trimsEnabled++
                    obj.copy(trimBeforeEntry = true)
                } else obj
            } else obj
            if (updated.visible && updated.cachedStitches.isNotEmpty()) {
                prevVisible = updated
            }
            updated
        }

        val nextDoc = syncStartEndAnchors(
            doc.copy(
                objects = restoredObjs,
                trimOnColorChange = true,
                isDirty = true
            )
        )
        return PathConnectStats(nextDoc, trimsEnabled, removedBridges)
    }

    private fun expandPolygonOutward(polygon: List<PointMm>, offsetMm: Float): List<PointMm> {
        if (polygon.size < 3 || abs(offsetMm) < 0.05f) return polygon
        val b = boundsOfPoints(polygon)
        val cx = b.centerX
        val cy = b.centerY
        // Signed area to ensure consistent outward normal regardless of CW/CCW winding
        var signedArea = 0f
        for (i in polygon.indices) {
            val a = polygon[i]
            val c = polygon[(i + 1) % polygon.size]
            signedArea += (a.x * c.y - c.x * a.y)
        }
        val sign = if (signedArea >= 0f) 1f else -1f
        return polygon.indices.map { i ->
            val prev = polygon[(i - 1 + polygon.size) % polygon.size]
            val cur = polygon[i]
            val next = polygon[(i + 1) % polygon.size]
            val e1x = cur.x - prev.x
            val e1y = cur.y - prev.y
            val l1 = hypot(e1x, e1y).coerceAtLeast(0.01f)
            val n1x = (e1y / l1) * sign
            val n1y = (-e1x / l1) * sign

            val e2x = next.x - cur.x
            val e2y = next.y - cur.y
            val l2 = hypot(e2x, e2y).coerceAtLeast(0.01f)
            val n2x = (e2y / l2) * sign
            val n2y = (-e2x / l2) * sign

            var nx = n1x + n2x
            var ny = n1y + n2y
            val nLen = hypot(nx, ny)
            if (nLen < 0.1f) {
                val vx = cur.x - cx
                val vy = cur.y - cy
                val vl = hypot(vx, vy).coerceAtLeast(0.01f)
                nx = vx / vl
                ny = vy / vl
            } else {
                nx /= nLen
                ny /= nLen
            }
            PointMm(cur.x + nx * offsetMm, cur.y + ny * offsetMm)
        }
    }

    /**
     * Creates either:
     * - برواز شنيط سلسلة (Offset Outline, [isSatinBorder] = false) -> CHENILLE_CHAIN outline
     * - برواز تطريز ساتان (Satin Border, [isSatinBorder] = true) -> hollow SATIN border column
     */
    fun createOffsetOutlineBorder(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        offsetMm: Float = 1.8f,
        isSatinBorder: Boolean,
        borderWidthMm: Float = 2.8f,
        colorIndex: Int? = null,
        arabicUi: Boolean = true
    ): com.example.model.DesignDocument {
        val sources = if (targetIds.isNotEmpty()) {
            doc.objects.filter { it.id in targetIds && it.visible && it.cachedStitches.isNotEmpty() }
        } else {
            doc.objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
        }
        if (sources.isEmpty()) return doc

        val baseContour: List<PointMm> = if (sources.size == 1 && sources.first().geometry is ObjectGeometry.ClosedShape) {
            (sources.first().geometry as ObjectGeometry.ClosedShape).points
        } else {
            val pts = sources.flatMap { o ->
                o.cachedStitches.filter { it.kind == StitchKind.NORMAL }.map { PointMm(it.x, it.y) }
            }
            val hull = convexHullPoints(pts)
            if (hull.size >= 3) hull
            else {
                val b = boundsOfPoints(pts)
                createRectangle(b.left, b.top, b.right, b.bottom)
            }
        }
        if (baseContour.size < 3) return doc

        val expanded = expandPolygonOutward(baseContour, offsetMm.coerceIn(0f, 15f))
        val targetColor = colorIndex ?: sources.last().colorIndex

        val borderObj = if (isSatinBorder) {
            val closedLoop = expanded + expanded.first()
            regenerate(
                EmbroideryObject(
                    id = "moss_border_${System.nanoTime()}",
                    name = if (arabicUi) "برواز شنيط موس" else "Chenille Moss Border",
                    toolLabel = "Moss Border",
                    colorIndex = targetColor,
                    geometry = ObjectGeometry.OpenShape(closedLoop),
                    params = StitchParams(
                        stitchType = StitchType.CHENILLE_MOSS,
                        borderWidthMm = borderWidthMm.coerceIn(2.0f, 8.0f),
                        stitchSpacingMm = 1.05f,
                        underlay1 = UnderlayType.EDGE_RUN,
                        underlay2 = UnderlayType.NONE,
                        tieInOut = true
                    ),
                    trimBeforeEntry = sources.last().colorIndex != targetColor
                )
            )
        } else {
            regenerate(
                EmbroideryObject(
                    id = "offset_chain_${System.nanoTime()}",
                    name = if (arabicUi) "برواز شنيط سلسلة" else "Chain Offset Outline",
                    toolLabel = "Offset Outline",
                    colorIndex = targetColor,
                    geometry = ObjectGeometry.ClosedShape(expanded),
                    params = StitchParams(
                        stitchType = StitchType.CHENILLE_CHAIN,
                        stitchLengthMm = 2.2f,
                        borderWidthMm = 1.9f,
                        underlay1 = UnderlayType.NONE,
                        tieInOut = true
                    ),
                    trimBeforeEntry = sources.last().colorIndex != targetColor
                )
            )
        }

        return syncStartEndAnchors(
            doc.copy(
                objects = doc.objects + borderObj,
                isDirty = true
            )
        )
    }

    /**
     * Quick Design Stitch Type Converter (تحويل سريع لنوع غرزة التصميم):
     * Supports TATAMI, SATIN, RUN, CHENILLE_MOSS (موس), CHENILLE_CHAIN (سلسلة),
     * and MOSS_AND_CHAIN (موس + سلسلة: converts areas to Moss and outlines to Chain, optionally wrapping Moss shapes with Chain outlines).
     */
    fun quickConvertDesignStitchType(
        doc: com.example.model.DesignDocument,
        targetIds: Set<String> = emptySet(),
        preset: com.example.model.QuickStitchPreset,
        addChainOutlineOnMoss: Boolean = true,
        arabicUi: Boolean = true
    ): com.example.model.DesignDocument {
        if (doc.objects.isEmpty()) return doc
        val applyAll = targetIds.isEmpty()

        fun convertSingle(obj: EmbroideryObject, newType: StitchType): EmbroideryObject {
            val baseParams = when (newType) {
                StitchType.CHENILLE_MOSS -> obj.params.copy(
                    stitchType = StitchType.CHENILLE_MOSS,
                    stitchSpacingMm = obj.params.stitchSpacingMm.coerceIn(0.95f, 2.2f),
                    underlay1 = UnderlayType.EDGE_RUN,
                    underlay2 = UnderlayType.NONE
                )
                StitchType.CHENILLE_CHAIN -> obj.params.copy(
                    stitchType = StitchType.CHENILLE_CHAIN,
                    stitchLengthMm = 2.2f,
                    borderWidthMm = 1.9f,
                    underlay1 = UnderlayType.NONE,
                    underlay2 = UnderlayType.NONE
                )
                StitchType.SATIN -> obj.params.copy(
                    stitchType = StitchType.SATIN,
                    stitchSpacingMm = 0.38f,
                    underlay1 = UnderlayType.CENTER_RUN
                )
                StitchType.TATAMI -> obj.params.copy(
                    stitchType = StitchType.TATAMI,
                    stitchSpacingMm = 0.42f,
                    underlay1 = UnderlayType.EDGE_RUN
                )
                StitchType.RUN -> obj.params.copy(
                    stitchType = StitchType.RUN,
                    stitchLengthMm = 2.8f,
                    underlay1 = UnderlayType.NONE,
                    underlay2 = UnderlayType.NONE
                )
                else -> obj.params.copy(stitchType = newType)
            }

            if (obj.geometry is ObjectGeometry.RawStitchBlock) {
                val pts = obj.geometry.stitches
                val b = boundsOfPoints(pts)
                val ringGap = if (pts.size >= 4) hypot(pts.last().x - pts.first().x, pts.last().y - pts.first().y) else Float.MAX_VALUE
                val isAreaLike = ringGap <= 6.0f || (min(b.width, b.height) >= 4.0f && pts.size >= 12)
                return when (newType) {
                    StitchType.CHENILLE_CHAIN -> {
                        val contour = if (isAreaLike) convexHullPoints(pts).let { if (it.size >= 3) it else pts } else pts
                        regenerate(
                            obj.copy(
                                geometry = if (isAreaLike && contour.size >= 3) ObjectGeometry.ClosedShape(contour) else obj.geometry,
                                params = baseParams
                            )
                        )
                    }
                    StitchType.CHENILLE_MOSS, StitchType.TATAMI, StitchType.SATIN -> {
                        val poly = if (pts.size >= 6) convexHullPoints(pts) else emptyList()
                        if (poly.size >= 3) {
                            regenerate(obj.copy(geometry = ObjectGeometry.ClosedShape(poly), params = baseParams))
                        } else {
                            regenerate(obj.copy(params = baseParams))
                        }
                    }
                    else -> {
                        val simplified = if (pts.size > 40) {
                            val stride = max(2, pts.size / 40)
                            pts.filterIndexed { i, _ -> i % stride == 0 || i == pts.lastIndex }
                        } else pts
                        regenerate(obj.copy(geometry = ObjectGeometry.RawStitchBlock(simplified), params = baseParams))
                    }
                }
            }
            return regenerate(obj.copy(params = baseParams))
        }

        val resultObjs = mutableListOf<EmbroideryObject>()
        for (obj in doc.objects) {
            val isTarget = applyAll || obj.id in targetIds
            if (!isTarget || obj.locked) {
                resultObjs.add(obj)
                continue
            }
            when (preset) {
                com.example.model.QuickStitchPreset.TATAMI -> resultObjs.add(convertSingle(obj, StitchType.TATAMI))
                com.example.model.QuickStitchPreset.SATIN -> resultObjs.add(convertSingle(obj, StitchType.SATIN))
                com.example.model.QuickStitchPreset.RUN -> resultObjs.add(convertSingle(obj, StitchType.RUN))
                com.example.model.QuickStitchPreset.CHENILLE_MOSS -> resultObjs.add(convertSingle(obj, StitchType.CHENILLE_MOSS))
                com.example.model.QuickStitchPreset.CHENILLE_CHAIN -> resultObjs.add(convertSingle(obj, StitchType.CHENILLE_CHAIN))
                com.example.model.QuickStitchPreset.MOSS_AND_CHAIN -> {
                    val isOutlineLike = obj.geometry is ObjectGeometry.OpenShape ||
                        obj.params.stitchType == StitchType.RUN ||
                        obj.params.stitchType == StitchType.TRIPLE_RUN ||
                        obj.params.stitchType == StitchType.MOTIF_RUN ||
                        obj.params.stitchType == StitchType.ZIGZAG ||
                        obj.params.stitchType == StitchType.CHENILLE_CHAIN
                    if (isOutlineLike) {
                        resultObjs.add(convertSingle(obj, StitchType.CHENILLE_CHAIN))
                    } else {
                        val mossObj = convertSingle(obj, StitchType.CHENILLE_MOSS)
                        resultObjs.add(mossObj)
                        if (addChainOutlineOnMoss) {
                            val poly = when (val mg = mossObj.geometry) {
                                is ObjectGeometry.ClosedShape -> mg.points
                                else -> coveragePolygonOfObject(mossObj)
                            }
                            if (poly.size >= 3) {
                                val chainOutline = regenerate(
                                    EmbroideryObject(
                                        id = "${mossObj.id}_chain_edge",
                                        name = if (arabicUi) "${mossObj.name} (سلسلة)" else "${mossObj.name} (Chain)",
                                        toolLabel = "Chain Outline",
                                        colorIndex = mossObj.colorIndex,
                                        geometry = ObjectGeometry.ClosedShape(poly),
                                        params = StitchParams(
                                            stitchType = StitchType.CHENILLE_CHAIN,
                                            stitchLengthMm = 2.2f,
                                            borderWidthMm = 1.9f,
                                            underlay1 = UnderlayType.NONE,
                                            tieInOut = mossObj.params.tieInOut
                                        ),
                                        visible = mossObj.visible,
                                        trimBeforeEntry = false
                                    )
                                )
                                resultObjs.add(chainOutline)
                            }
                        }
                    }
                }
            }
        }

        return syncStartEndAnchors(
            doc.copy(
                objects = resultObjs,
                isDirty = true
            )
        )
    }

    data class ChenilleContourStartResult(
        val doc: com.example.model.DesignDocument,
        val chainObjectIds: List<String>,
        val chainStitchCount: Int,
        val removedTrimsCount: Int,
        val independentColor: com.example.model.ThreadColor,
        val topStartPoint: PointMm
    )

    data class TrimCleanupStats(
        val doc: com.example.model.DesignDocument,
        val removedTrimsCount: Int,
        val bridgesAddedCount: Int
    )

    /**
     * Rotates a contour polygon so index 0 is its geometric top-most point (minimum Y on canvas),
     * preferring horizontal-center vertices on near-flat tops so embroidery always starts from the top.
     */
    fun rotateContourToTopStart(loop: List<PointMm>): List<PointMm> {
        if (loop.isEmpty()) return emptyList()
        val open = ArrayList<PointMm>(loop.size)
        for (pt in loop) {
            if (!pt.x.isFinite() || !pt.y.isFinite()) continue
            if (open.isEmpty() || hypot(pt.x - open.last().x, pt.y - open.last().y) >= 0.20f) {
                open.add(pt)
            }
        }
        if (open.size > 1 && hypot(open.first().x - open.last().x, open.first().y - open.last().y) < 0.25f) {
            open.removeAt(open.lastIndex)
        }
        if (open.size < 3) return emptyList()

        val bounds = boundsOfPoints(open)
        val minY = bounds.top
        val midX = bounds.centerX
        var topIdx = 0
        var bestScore = Float.POSITIVE_INFINITY
        for (i in open.indices) {
            val p = open[i]
            val verticalPenalty = p.y - minY
            // Primarily pick lowest Y (top-most); within 0.6mm vertically prefer closer to top-center
            val score = verticalPenalty * 100f + abs(p.x - midX) * 0.08f
            if (score < bestScore) {
                bestScore = score
                topIdx = i
            }
        }
        val rotated = ArrayList<PointMm>(open.size)
        for (k in open.indices) {
            rotated.add(open[(topIdx + k) % open.size])
        }
        return rotated
    }

    private fun stripExcessTrimsFromObject(obj: EmbroideryObject): Pair<EmbroideryObject, Int> {
        if (obj.locked) return obj to 0
        var removed = 0
        if (obj.trimBeforeEntry) removed++
        val internalTrims = obj.cachedStitches.count { it.kind == StitchKind.TRIM }
        if (internalTrims > 0) removed += internalTrims
        if (removed == 0) return obj to 0

        val cleanedStitches = if (internalTrims > 0) {
            obj.cachedStitches.filter { it.kind != StitchKind.TRIM }
        } else {
            obj.cachedStitches
        }
        val nextGeom = if (internalTrims > 0 && obj.geometry is ObjectGeometry.RawStitchBlock) {
            val pts = cleanedStitches.map { PointMm(it.x, it.y) }
            ObjectGeometry.RawStitchBlock(if (pts.size >= 2) pts else obj.geometry.stitches)
        } else {
            obj.geometry
        }
        return obj.copy(
            geometry = nextGeom,
            trimBeforeEntry = false,
            cachedStitches = cleanedStitches
        ) to removed
    }

    /**
     * Strips all excess TRIM commands and trimBeforeEntry flags across the design,
     * optionally bridging disconnected same-color segments cleanly with natural running stitches.
     */
    fun removeAllExcessTrimsAndConnect(
        doc: com.example.model.DesignDocument,
        connectWithoutColorTrim: Boolean = true,
        bridgeSameColorGaps: Boolean = true,
        maxBridgeGapMm: Float = 85f,
        arabicUi: Boolean = true
    ): TrimCleanupStats {
        if (doc.objects.isEmpty()) return TrimCleanupStats(doc, 0, 0)
        var removedCount = 0
        val cleanedList = ArrayList<EmbroideryObject>(doc.objects.size)
        for (obj in doc.objects) {
            val (cleaned, count) = stripExcessTrimsFromObject(obj)
            removedCount += count
            cleanedList.add(cleaned)
        }
        if (connectWithoutColorTrim && doc.trimOnColorChange) {
            removedCount++
        }

        val cleanedDoc = doc.copy(
            objects = cleanedList,
            trimOnColorChange = if (connectWithoutColorTrim) false else doc.trimOnColorChange
        )
        return if (bridgeSameColorGaps) {
            val conn = connectPathsWithoutTrim(
                doc = cleanedDoc,
                targetIds = emptySet(),
                connectDifferentColors = false,
                maxBridgeGapMm = maxBridgeGapMm,
                arabicUi = arabicUi
            )
            TrimCleanupStats(
                doc = conn.doc,
                removedTrimsCount = removedCount + conn.trimsChanged,
                bridgesAddedCount = conn.bridgesCount
            )
        } else {
            TrimCleanupStats(
                doc = syncStartEndAnchors(cleanedDoc.copy(isDirty = true)),
                removedTrimsCount = removedCount,
                bridgesAddedCount = 0
            )
        }
    }

    /**
     * Converts outer/manual contour loops into real 3.0mm Chenille Chain Stitch paths starting
     * automatically from the top-most point, placed FIRST at index 0 with an independent thread color,
     * and smoothly transitions into the design without unwanted trims or jumps.
     */
    fun applyTopChenilleChainContourStart(
        doc: com.example.model.DesignDocument,
        contourLoops: List<List<PointMm>>,
        chainStepMm: Float = 3.0f,
        connectWithoutTrim: Boolean = true,
        stripExcessTrimsInDesign: Boolean = true,
        preferredColorIndex: Int? = null,
        arabicUi: Boolean = true
    ): ChenilleContourStartResult? {
        val topRotatedLoops = contourLoops
            .map { rotateContourToTopStart(it) }
            .filter { it.size >= 3 }
            .sortedBy { boundsOfPoints(it).top }
        if (topRotatedLoops.isEmpty()) return null

        // Remove previous contour start objects & old travel bridges so re-applying is clean and idempotent
        val baseDesignObjs = doc.objects.filter {
            it.groupId != "chenille_chain_contour_start" && it.groupId != "auto_connect_bridge"
        }

        val usedDesignColors = baseDesignObjs.filter { it.visible }.map { it.colorIndex }.toSet()
        var nextPalette = doc.palette.toMutableList()
        val existingPreferred = preferredColorIndex?.let { idx ->
            nextPalette.firstOrNull { it.index == idx && idx !in usedDesignColors }
        }
        val independentColor: com.example.model.ThreadColor = existingPreferred
            ?: nextPalette.firstOrNull { it.index !in usedDesignColors && it.code == "CHN-01" }
            ?: nextPalette.firstOrNull { it.index !in usedDesignColors }
            ?: run {
                val nextIdx = (nextPalette.maxOfOrNull { it.index } ?: -1) + 1
                val created = com.example.model.ThreadColor(
                    index = nextIdx,
                    code = "CHN-01",
                    brand = "Chenille",
                    name = "Chain Start",
                    nameAr = "شنيط البداية",
                    argb = 0xFFFFB703L
                )
                nextPalette.add(created)
                created
            }

        val step = chainStepMm.coerceIn(1.5f, 4.5f)
        val chainObjs = topRotatedLoops.mapIndexed { idx, poly ->
            regenerate(
                EmbroideryObject(
                    id = "chain_contour_start_${idx}_${System.nanoTime()}",
                    name = if (arabicUi) {
                        if (topRotatedLoops.size == 1) "كونتور شنيط البداية (3 مم)" else "كونتور شنيط البداية ${idx + 1}"
                    } else {
                        if (topRotatedLoops.size == 1) "Top Chain Start (3mm)" else "Top Chain Start ${idx + 1}"
                    },
                    toolLabel = "Chenille Chain",
                    colorIndex = independentColor.index,
                    geometry = ObjectGeometry.ClosedShape(poly),
                    params = StitchParams(
                        stitchType = StitchType.CHENILLE_CHAIN,
                        stitchLengthMm = step,
                        borderWidthMm = 2.3f,
                        underlay1 = UnderlayType.NONE,
                        underlay2 = UnderlayType.NONE,
                        tieInOut = false
                    ),
                    groupId = "chenille_chain_contour_start",
                    trimBeforeEntry = false
                )
            )
        }.filter { it.cachedStitches.isNotEmpty() }

        if (chainObjs.isEmpty()) return null

        var removedTrims = 0
        val cleanedDesignObjs = if (stripExcessTrimsInDesign) {
            baseDesignObjs.map { obj ->
                val (cleaned, r) = stripExcessTrimsFromObject(obj)
                removedTrims += r
                cleaned
            }
        } else {
            baseDesignObjs.mapIndexed { idx, obj ->
                if (idx == 0 && connectWithoutTrim && !obj.locked && obj.trimBeforeEntry) {
                    removedTrims++
                    obj.copy(trimBeforeEntry = false)
                } else obj
            }
        }

        val finalList = ArrayList<EmbroideryObject>(chainObjs.size + cleanedDesignObjs.size + 4)
        finalList.addAll(chainObjs)

        val firstVisibleDesign = cleanedDesignObjs.firstOrNull { it.visible && it.cachedStitches.isNotEmpty() }
        if (connectWithoutTrim && firstVisibleDesign != null) {
            val contourEnd = normalEndpointsOf(chainObjs.last()).second
            val designStart = normalEndpointsOf(firstVisibleDesign).first
            val entryGap = hypot(designStart.x - contourEnd.x, designStart.y - contourEnd.y)
            if (entryGap in 2.5f..120f) {
                finalList.add(
                    regenerate(
                        EmbroideryObject(
                            id = "bridge_contour_entry_${System.nanoTime()}",
                            name = if (arabicUi) "توصيل البداية للرسمة" else "Contour Entry Bridge",
                            toolLabel = "Connect Bridge",
                            colorIndex = firstVisibleDesign.colorIndex,
                            geometry = ObjectGeometry.OpenShape(listOf(contourEnd, designStart)),
                            params = StitchParams(
                                stitchType = StitchType.RUN,
                                stitchLengthMm = 3.2f,
                                underlay1 = UnderlayType.NONE,
                                underlay2 = UnderlayType.NONE
                            ),
                            groupId = "auto_connect_bridge",
                            trimBeforeEntry = false
                        )
                    )
                )
            }
        }
        finalList.addAll(cleanedDesignObjs)

        if (connectWithoutTrim && doc.trimOnColorChange) {
            removedTrims++
        }

        val preppedDoc = doc.copy(
            objects = finalList,
            palette = nextPalette,
            startEndMode = com.example.model.StartEndMode.AUTO_FIRST_LAST,
            startAnchor = null,
            endAnchor = null,
            leadInJumpOffsetMm = null,
            trimOnColorChange = if (connectWithoutTrim) false else doc.trimOnColorChange,
            isDirty = true
        )

        val finalDoc = if (stripExcessTrimsInDesign && cleanedDesignObjs.size > 1) {
            // Also bridge disconnected same-color segments inside the design cleanly without trims
            val bridged = connectPathsWithoutTrim(
                doc = preppedDoc,
                targetIds = cleanedDesignObjs.map { it.id }.toSet(),
                connectDifferentColors = false,
                maxBridgeGapMm = 80f,
                arabicUi = arabicUi
            )
            // Keep our contour entry bridge intact if created
            val entryBridge = finalList.firstOrNull { it.id.startsWith("bridge_contour_entry_") }
            if (entryBridge != null && bridged.doc.objects.none { it.id == entryBridge.id }) {
                val rebuilt = ArrayList<EmbroideryObject>(bridged.doc.objects.size + 1)
                var inserted = false
                for (o in bridged.doc.objects) {
                    if (!inserted && o.groupId != "chenille_chain_contour_start") {
                        rebuilt.add(entryBridge)
                        inserted = true
                    }
                    rebuilt.add(o)
                }
                bridged.doc.copy(objects = rebuilt)
            } else {
                bridged.doc
            }
        } else {
            preppedDoc
        }

        val chainCount = chainObjs.sumOf { it.stitchCount }
        val topStartPt = normalEndpointsOf(chainObjs.first()).first
        return ChenilleContourStartResult(
            doc = finalDoc,
            chainObjectIds = chainObjs.map { it.id },
            chainStitchCount = chainCount,
            removedTrimsCount = removedTrims,
            independentColor = independentColor,
            topStartPoint = topStartPt
        )
    }

    data class OutlineExtractionResult(
        val doc: com.example.model.DesignDocument,
        val extractedObject: EmbroideryObject,
        val extractedStitchesCount: Int,
        val remainingStitchesCount: Int
    )

    private fun isOutlineCandidateObject(obj: EmbroideryObject): Boolean {
        if (obj.geometry is ObjectGeometry.OpenShape) return true
        if (obj.groupId == "extracted_outline" || obj.groupId == "chenille_chain_contour_start") return true
        return obj.params.stitchType == StitchType.RUN ||
            obj.params.stitchType == StitchType.TRIPLE_RUN ||
            obj.params.stitchType == StitchType.MOTIF_RUN ||
            obj.params.stitchType == StitchType.CHENILLE_CHAIN ||
            (obj.params.stitchType == StitchType.SATIN && obj.geometry !is ObjectGeometry.ClosedShape)
    }

    private fun inferOutlineStitchType(pts: List<PointMm>, baseParams: StitchParams): StitchType {
        if (baseParams.stitchType.isChenille) {
            return baseParams.stitchType
        }
        return StitchType.CHENILLE_CHAIN
    }

    /**
     * Partitions a RawStitchBlock's stitches into contiguous tracks broken at JUMP/TRIM commands,
     * distance jumps >= [jumpGapMm], or a clear structural boundary between smooth perimeter running
     * and dense alternating fill scanlines.
     */
    private fun partitionRawOutlineSegments(
        stitches: List<StitchPoint>,
        jumpGapMm: Float = 12.5f
    ): List<List<PointMm>> {
        val primary = mutableListOf<MutableList<PointMm>>()
        var cur = mutableListOf<PointMm>()
        val jumpGapSq = jumpGapMm * jumpGapMm
        for (s in stitches) {
            if (s.kind == StitchKind.END || s.kind == StitchKind.COLOR_CHANGE) continue
            if (s.kind == StitchKind.JUMP || s.kind == StitchKind.TRIM) {
                if (cur.size >= 2) {
                    primary.add(cur)
                    cur = mutableListOf()
                } else {
                    cur.clear()
                }
                continue
            }
            val p = PointMm(s.x, s.y)
            if (cur.isNotEmpty()) {
                val prev = cur.last()
                val dx = p.x - prev.x
                val dy = p.y - prev.y
                if (dx * dx + dy * dy >= jumpGapSq) {
                    if (cur.size >= 2) {
                        primary.add(cur)
                    }
                    cur = mutableListOf()
                }
            }
            cur.add(p)
        }
        if (cur.size >= 2) primary.add(cur)

        // If a single continuous run fuses a perimeter outline directly into an interior fill (no jump),
        // look for a clear boundary between a smooth outer run (low reversals) and dense alternating scanlines
        // in strictly O(N) time and O(N) memory using a prefix sum.
        if (primary.size == 1 && primary[0].size >= 26) {
            val pts = primary[0]
            val window = 8
            val prefixRev = DoubleArray(pts.size + 1)
            for (i in 1 until pts.lastIndex) {
                val startW = max(1, i - window / 2)
                val endW = min(pts.lastIndex - 1, i + window / 2)
                var rev = 0
                var cnt = 0
                for (k in startW..endW) {
                    val dx1 = pts[k].x - pts[k - 1].x
                    val dy1 = pts[k].y - pts[k - 1].y
                    val dx2 = pts[k + 1].x - pts[k].x
                    val dy2 = pts[k + 1].y - pts[k].y
                    val l1Sq = dx1 * dx1 + dy1 * dy1
                    val l2Sq = dx2 * dx2 + dy2 * dy2
                    if (l1Sq > 0.0625f && l2Sq > 0.0625f) {
                        val dot = dx1 * dx2 + dy1 * dy2
                        if (dot < 0f && dot * dot > 0.36f * l1Sq * l2Sq) rev++
                        cnt++
                    }
                }
                val rate = if (cnt > 0) rev.toDouble() / cnt else 0.0
                prefixRev[i + 1] = prefixRev[i] + rate
            }
            prefixRev[pts.size] = prefixRev[pts.lastIndex]

            fun rangeAvg(fromInclusive: Int, toExclusive: Int): Double {
                val len = toExclusive - fromInclusive
                return if (len <= 0) 0.0 else (prefixRev[toExclusive] - prefixRev[fromInclusive]) / len
            }

            // Check prefix smooth run -> fill OR fill -> suffix smooth run
            var splitIdx = -1
            // Case 1: smooth run first (indices 0..split), then dense fill
            for (i in 8..(pts.size - 12)) {
                val prefixAvg = rangeAvg(2, i)
                val suffixEnd = min(pts.size - 1, i + 12)
                val suffixAvg = rangeAvg(i, suffixEnd)
                if (prefixAvg < 0.18 && suffixAvg >= 0.55) {
                    splitIdx = i
                    break
                }
            }
            // Case 2: dense fill first, then smooth outline suffix
            if (splitIdx < 0) {
                for (i in (pts.size - 10) downTo 12) {
                    val suffixAvg = rangeAvg(i, pts.lastIndex)
                    val prefixStart = max(2, i - 12)
                    val prefixAvg = rangeAvg(prefixStart, i)
                    if (suffixAvg < 0.18 && prefixAvg >= 0.55) {
                        splitIdx = i
                        break
                    }
                }
            }
            if (splitIdx in 6..(pts.size - 6)) {
                return listOf(
                    pts.subList(0, splitIdx).toList(),
                    pts.subList(splitIdx, pts.size).toList()
                )
            }
        }
        return primary
    }

    /**
     * Extracts/peels an existing outline or border tapped at [pointMm] into an independent editable
     * [EmbroideryObject] inside [doc.objects] without modifying unrelated fills or adding trims.
     */
    fun extractOutlineAtPoint(
        doc: com.example.model.DesignDocument,
        pointMm: PointMm,
        maxToleranceMm: Float = 9.0f,
        arabicUi: Boolean = true
    ): OutlineExtractionResult? {
        val candidates = doc.objects.filter { it.visible && !it.locked && it.cachedStitches.isNotEmpty() }
        if (candidates.isEmpty()) return null

        data class HitInfo(
            val obj: EmbroideryObject,
            val distMm: Float,
            val isOutline: Boolean
        )

        val maxTolSq = maxToleranceMm * maxToleranceMm
        val hits = candidates.mapNotNull { obj ->
            var bestD2 = Float.MAX_VALUE
            for (s in obj.cachedStitches) {
                if (s.kind != StitchKind.NORMAL) continue
                val dx = s.x - pointMm.x
                val dy = s.y - pointMm.y
                val d2 = dx * dx + dy * dy
                if (d2 < bestD2) bestD2 = d2
            }
            if (bestD2 <= maxTolSq) HitInfo(obj, kotlin.math.sqrt(bestD2), isOutlineCandidateObject(obj)) else null
        }
        if (hits.isEmpty()) return null

        val minDist = hits.minOf { it.distMm }
        // If an outline runs right along a fill edge (within 1.8mm of closest stitch), prefer the outline
        val chosenHit = hits
            .filter { it.distMm <= minDist + 1.8f }
            .sortedWith(compareByDescending<HitInfo> { it.isOutline }.thenBy { it.distMm })
            .first()
        val hitObj = chosenHit.obj

        val extractNum = doc.objects.count { it.groupId == "extracted_outline" } + 1
        val extractedLabel = if (arabicUi) "تحديد منزوع $extractNum" else "Extracted Outline $extractNum"

        if (hitObj.geometry is ObjectGeometry.RawStitchBlock) {
            val segments = partitionRawOutlineSegments(hitObj.cachedStitches, jumpGapMm = 12.5f)
            if (segments.size >= 2) {
                var bestSegIdx = 0
                var bestSegDistSq = Float.MAX_VALUE
                segments.forEachIndexed { idx, seg ->
                    for (pt in seg) {
                        val dx = pt.x - pointMm.x
                        val dy = pt.y - pointMm.y
                        val d2 = dx * dx + dy * dy
                        if (d2 < bestSegDistSq) {
                            bestSegDistSq = d2
                            bestSegIdx = idx
                        }
                    }
                }
                val segPts = segments[bestSegIdx]
                val outlineType = inferOutlineStitchType(segPts, hitObj.params)
                val cachedSeg = segPts.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, hitObj.colorIndex) }
                val opNano = System.nanoTime()
                val rawExtracted = EmbroideryObject(
                    id = "extracted_outline_${opNano}_$bestSegIdx",
                    name = extractedLabel,
                    toolLabel = if (arabicUi) "تحديد منزوع" else "Extracted Outline",
                    colorIndex = hitObj.colorIndex,
                    geometry = ObjectGeometry.RawStitchBlock(segPts),
                    params = hitObj.params.copy(stitchType = outlineType, underlay1 = UnderlayType.NONE, underlay2 = UnderlayType.NONE),
                    entryPoint = segPts.first(),
                    exitPoint = segPts.last(),
                    visible = hitObj.visible,
                    locked = false,
                    groupId = "extracted_outline",
                    trimBeforeEntry = false,
                    cachedStitches = cachedSeg
                )

                var reusedOrigId = false
                val remainingSegObjs = segments.mapIndexedNotNull { idx, seg ->
                    if (idx == bestSegIdx || seg.size < 2) null
                    else {
                        val remId = if (!reusedOrigId) {
                            reusedOrigId = true
                            hitObj.id
                        } else {
                            "${hitObj.id}_rem_${idx}_$opNano"
                        }
                        val remCached = seg.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, hitObj.colorIndex) }
                        EmbroideryObject(
                            id = remId,
                            name = hitObj.name,
                            toolLabel = hitObj.toolLabel,
                            colorIndex = hitObj.colorIndex,
                            geometry = ObjectGeometry.RawStitchBlock(seg),
                            params = hitObj.params,
                            entryPoint = seg.first(),
                            exitPoint = seg.last(),
                            visible = hitObj.visible,
                            locked = hitObj.locked,
                            groupId = hitObj.groupId,
                            trimBeforeEntry = false,
                            cachedStitches = remCached
                        )
                    }
                }

                val rebuilt = doc.objects.flatMap { cur ->
                    if (cur.id == hitObj.id) remainingSegObjs + rawExtracted else listOf(cur)
                }
                val nextDoc = syncStartEndAnchors(doc.copy(objects = rebuilt, isDirty = true))
                val remStitches = remainingSegObjs.sumOf { it.stitchCount }
                return OutlineExtractionResult(
                    doc = nextDoc,
                    extractedObject = rawExtracted,
                    extractedStitchesCount = rawExtracted.stitchCount,
                    remainingStitchesCount = remStitches
                )
            }
        }

        // Single-segment or vector outline object: isolate cleanly in place as an editable extracted outline
        val (sPt, ePt) = normalEndpointsOf(hitObj)
        val isolatedObj = hitObj.copy(
            name = if (hitObj.groupId == "extracted_outline") hitObj.name else extractedLabel,
            groupId = "extracted_outline",
            trimBeforeEntry = false,
            locked = false,
            entryPoint = sPt,
            exitPoint = ePt
        )
        val rebuilt = doc.objects.map { if (it.id == hitObj.id) isolatedObj else it }
        val nextDoc = syncStartEndAnchors(doc.copy(objects = rebuilt, isDirty = true))
        val remStitches = rebuilt.filter { it.id != isolatedObj.id && it.visible }.sumOf { it.stitchCount }
        return OutlineExtractionResult(
            doc = nextDoc,
            extractedObject = isolatedObj,
            extractedStitchesCount = isolatedObj.stitchCount,
            remainingStitchesCount = remStitches
        )
    }

    /**
     * Moves an object cleanly to [targetIndex] (e.g. 0 for design start or lastIndex for design end)
     * without introducing trims.
     */
    fun moveObjectToIndex(
        doc: com.example.model.DesignDocument,
        objectId: String,
        targetIndex: Int
    ): com.example.model.DesignDocument {
        val curIdx = doc.objects.indexOfFirst { it.id == objectId }
        if (curIdx < 0 || doc.objects.size <= 1) return doc
        val clampedTarget = targetIndex.coerceIn(0, doc.objects.lastIndex)
        if (curIdx == clampedTarget && !doc.objects[curIdx].trimBeforeEntry) return doc
        val list = doc.objects.toMutableList()
        val moved = list.removeAt(curIdx).copy(trimBeforeEntry = false)
        list.add(clampedTarget, moved)
        val affectsStart = curIdx == 0 || clampedTarget == 0
        return syncStartEndAnchors(
            doc.copy(
                objects = list,
                leadInJumpOffsetMm = if (affectsStart) null else doc.leadInJumpOffsetMm,
                isDirty = true
            )
        )
    }

    /**
     * Rotates a closed outline loop or orients an open outline so stitching starts cleanly from
     * the topmost (min Y if [fromTop] = true) or bottommost (max Y if [fromTop] = false) point
     * without introducing trims.
     */
    fun setOutlineStartFromTopOrBottom(
        obj: EmbroideryObject,
        fromTop: Boolean
    ): EmbroideryObject {
        if (obj.locked) return obj
        return when (val g = obj.geometry) {
            is ObjectGeometry.RawStitchBlock -> {
                val baseStitches = if (obj.cachedStitches.isNotEmpty()) {
                    obj.cachedStitches
                } else {
                    g.stitches.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, obj.colorIndex) }
                }
                val rawPts = baseStitches
                    .filter { it.kind == StitchKind.NORMAL }
                    .map { PointMm(it.x, it.y) }
                if (rawPts.size < 2) return obj

                val dx = rawPts.first().x - rawPts.last().x
                val dy = rawPts.first().y - rawPts.last().y
                val endDistSq = dx * dx + dy * dy
                val isClosedLoop = endDistSq <= 14.0f * 14.0f && rawPts.size >= 4
                if (isClosedLoop) {
                    val hasDupClose = endDistSq < 0.35f * 0.35f
                    val openLoop = if (hasDupClose) rawPts.dropLast(1) else rawPts
                    if (openLoop.isEmpty()) return obj
                    val targetIdx = if (fromTop) {
                        openLoop.indices.minBy { openLoop[it].y }
                    } else {
                        openLoop.indices.maxBy { openLoop[it].y }
                    }
                    val rotated = ArrayList<PointMm>(openLoop.size + 1)
                    for (i in targetIdx until openLoop.size) rotated.add(openLoop[i])
                    for (i in 0 until targetIdx) rotated.add(openLoop[i])
                    if (hasDupClose) rotated.add(rotated.first())

                    val rebuiltStitches = rotated.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, obj.colorIndex) }
                    return obj.copy(
                        geometry = ObjectGeometry.RawStitchBlock(rotated),
                        params = obj.params.copy(reverseStitchPath = false),
                        trimBeforeEntry = false,
                        entryPoint = rotated.first(),
                        exitPoint = rotated.last(),
                        cachedStitches = rebuiltStitches
                    )
                } else {
                    val needFlip = if (fromTop) rawPts.first().y > rawPts.last().y else rawPts.first().y < rawPts.last().y
                    if (needFlip) {
                        reverseObjectStitchDirection(obj)
                    } else {
                        obj.copy(
                            params = obj.params.copy(reverseStitchPath = false),
                            trimBeforeEntry = false,
                            entryPoint = rawPts.first(),
                            exitPoint = rawPts.last()
                        )
                    }
                }
            }
            is ObjectGeometry.OpenShape -> {
                val pts = g.points
                if (pts.size < 2) return obj
                val dx = pts.first().x - pts.last().x
                val dy = pts.first().y - pts.last().y
                val endDistSq = dx * dx + dy * dy
                val nextPts = if (endDistSq <= 14.0f * 14.0f && pts.size >= 4) {
                    val hasDupClose = endDistSq < 0.35f * 0.35f
                    val openLoop = if (hasDupClose) pts.dropLast(1) else pts
                    val targetIdx = if (fromTop) {
                        openLoop.indices.minBy { openLoop[it].y }
                    } else {
                        openLoop.indices.maxBy { openLoop[it].y }
                    }
                    val rot = ArrayList<PointMm>(openLoop.size + 1)
                    for (i in targetIdx until openLoop.size) rot.add(openLoop[i])
                    for (i in 0 until targetIdx) rot.add(openLoop[i])
                    if (hasDupClose) rot.add(rot.first())
                    rot
                } else {
                    val needFlip = if (fromTop) pts.first().y > pts.last().y else pts.first().y < pts.last().y
                    if (needFlip) pts.reversed() else pts
                }
                val regen = regenerate(
                    obj.copy(
                        geometry = ObjectGeometry.OpenShape(nextPts),
                        params = obj.params.copy(reverseStitchPath = false),
                        trimBeforeEntry = false
                    )
                )
                val (sPt, ePt) = normalEndpointsOf(regen)
                regen.copy(entryPoint = sPt, exitPoint = ePt)
            }
            is ObjectGeometry.ClosedShape -> {
                val pts = g.points
                if (pts.size < 3) return obj
                val targetIdx = if (fromTop) {
                    pts.indices.minBy { pts[it].y }
                } else {
                    pts.indices.maxBy { pts[it].y }
                }
                val rot = ArrayList<PointMm>(pts.size)
                for (i in targetIdx until pts.size) rot.add(pts[i])
                for (i in 0 until targetIdx) rot.add(pts[i])
                val regen = regenerate(
                    obj.copy(
                        geometry = ObjectGeometry.ClosedShape(rot),
                        params = obj.params.copy(reverseStitchPath = false),
                        trimBeforeEntry = false
                    )
                )
                val (sPt, ePt) = normalEndpointsOf(regen)
                regen.copy(entryPoint = sPt, exitPoint = ePt)
            }
            else -> {
                val (sPt, ePt) = normalEndpointsOf(obj)
                val needFlip = if (fromTop) sPt.y > ePt.y else sPt.y < ePt.y
                if (needFlip) reverseObjectStitchDirection(obj) else obj.copy(trimBeforeEntry = false)
            }
        }
    }
}


