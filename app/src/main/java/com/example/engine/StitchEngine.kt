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
import kotlin.math.cos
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
        return when (val g = obj.geometry) {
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

            if (i % 2 == 0) {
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
        if (obj.cachedStitches.isNotEmpty()) {
            return boundsOfPoints(obj.cachedStitches.map { PointMm(it.x, it.y) })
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
            is ObjectGeometry.LetteringShape -> geometry.copy(center = mir(geometry.center))
            is ObjectGeometry.RawStitchBlock -> geometry.copy(stitches = geometry.stitches.map(::mir))
        }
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
     * Works on both parametric vector objects and raw imported DST stitch blocks.
     */
    fun thinObjectDensity(
        obj: EmbroideryObject,
        reductionPercent: Float,
        minStitchMm: Float = 0.55f,
        stripUnderlayIfAggressive: Boolean = true
    ): EmbroideryObject {
        val pct = reductionPercent.coerceIn(5f, 70f)
        if (obj.geometry is ObjectGeometry.RawStitchBlock) {
            val raw = obj.geometry.stitches
            if (raw.size <= 3) return obj
            val kept = mutableListOf<PointMm>()
            kept.add(raw.first())
            // Keep vertices separated by at least effectiveMinMm and decimate dense passes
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
            val newGeom = ObjectGeometry.RawStitchBlock(kept)
            return regenerate(obj.copy(geometry = newGeom))
        }

        val scaleFactor = 1f / (1f - pct / 100f)
        val newSpacing = (obj.params.stitchSpacingMm * scaleFactor).coerceIn(0.30f, 2.50f)
        val newLength = if (obj.params.stitchType == StitchType.RUN || obj.params.stitchType == StitchType.TRIPLE_RUN) {
            (obj.params.stitchLengthMm * (1f + pct / 180f)).coerceIn(1.5f, 9.0f)
        } else {
            obj.params.stitchLengthMm
        }
        val newUnderlay1 = if (stripUnderlayIfAggressive && pct >= 40f) {
            UnderlayType.NONE
        } else {
            obj.params.underlay1
        }
        val newUnderlay2 = if (stripUnderlayIfAggressive && pct >= 25f) {
            UnderlayType.NONE
        } else {
            obj.params.underlay2
        }
        return regenerate(
            obj.copy(
                params = obj.params.copy(
                    stitchSpacingMm = newSpacing,
                    stitchLengthMm = newLength,
                    underlay1 = newUnderlay1,
                    underlay2 = newUnderlay2
                )
            )
        )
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

        // Preserve original start on Part 1 and original end on Part 2
        val p1 = regenerate(
            EmbroideryObject(
                id = "${obj.id}_p1",
                name = "${obj.name} $part1Suffix",
                toolLabel = obj.toolLabel,
                colorIndex = obj.colorIndex,
                geometry = ObjectGeometry.RawStitchBlock(part1Pts),
                params = obj.params.copy(stitchType = StitchType.RUN),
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
                params = obj.params.copy(stitchType = StitchType.RUN),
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
            com.example.model.StartEndMode.AT_LAST_STITCH -> applyStartEndAtLastStitch(doc)
            com.example.model.StartEndMode.CENTER_HOOP -> {
                val center = PointMm(0f, 0f)
                doc.copy(
                    startEndMode = mode,
                    startAnchor = center,
                    endAnchor = center,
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
        var current = mutableListOf<PointMm>()

        for (i in stitches.indices) {
            val s = stitches[i]
            val p = PointMm(s.x, s.y)
            if (s.kind == StitchKind.JUMP || s.kind == StitchKind.TRIM) {
                if (current.size >= 2) {
                    clusters.add(current)
                    current = mutableListOf()
                }
                continue
            }
            if (current.isNotEmpty()) {
                val prev = current.last()
                val d = hypot(p.x - prev.x, p.y - prev.y)
                if (d >= jumpGapMm && current.size >= 2) {
                    clusters.add(current)
                    current = mutableListOf()
                }
            }
            current.add(p)
        }
        if (current.size >= 2) {
            clusters.add(current)
        }

        if (clusters.size <= 1) return listOf(obj)

        val labelPrefix = if (arabicUi) "جزء" else "Part"
        return clusters.mapIndexed { idx, pts ->
            regenerate(
                EmbroideryObject(
                    id = "${obj.id}_sub_${idx + 1}_${System.nanoTime()}",
                    name = "${obj.name} ($labelPrefix ${idx + 1})",
                    toolLabel = obj.toolLabel,
                    colorIndex = obj.colorIndex,
                    geometry = ObjectGeometry.RawStitchBlock(pts),
                    params = obj.params.copy(stitchType = StitchType.RUN),
                    visible = obj.visible,
                    locked = obj.locked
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
     * Returns null if [obj] has no stitches inside [rect] or if the entire object is already inside [rect].
     */
    fun extractPartInRect(
        obj: EmbroideryObject,
        rect: RectMm,
        partName: String
    ): PartExtractionResult? {
        val stitches = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
        if (stitches.size < 2) return null

        val insideFlags = stitches.map { s ->
            s.x in rect.left..rect.right && s.y in rect.top..rect.bottom
        }
        val insideCount = insideFlags.count { it }
        if (insideCount == 0 || insideCount == stitches.size) return null

        val insideSegments = mutableListOf<List<PointMm>>()
        val outsideSegments = mutableListOf<List<PointMm>>()

        var curPts = mutableListOf<PointMm>()
        var curInside = insideFlags.first()

        for (i in stitches.indices) {
            val s = stitches[i]
            val p = PointMm(s.x, s.y)
            val isIn = insideFlags[i]
            if (isIn == curInside) {
                curPts.add(p)
            } else {
                if (curPts.size >= 2) {
                    if (curInside) insideSegments.add(curPts) else outsideSegments.add(curPts)
                }
                curPts = mutableListOf(p)
                curInside = isIn
            }
        }
        if (curPts.size >= 2) {
            if (curInside) insideSegments.add(curPts) else outsideSegments.add(curPts)
        }

        if (insideSegments.isEmpty()) return null

        // Build isolated part stitches: flatten inside segments, or stitch them sequentially
        val isolatedStitches = insideSegments.flatten()
        if (isolatedStitches.size < 2) return null

        val isolatedObj = regenerate(
            EmbroideryObject(
                id = "${obj.id}_part_${System.nanoTime()}",
                name = partName,
                toolLabel = obj.toolLabel,
                colorIndex = obj.colorIndex,
                geometry = ObjectGeometry.RawStitchBlock(isolatedStitches),
                params = obj.params.copy(stitchType = StitchType.RUN),
                visible = obj.visible,
                locked = false
            )
        )

        val remainingObjs = outsideSegments.mapIndexed { idx, seg ->
            regenerate(
                EmbroideryObject(
                    id = if (idx == 0) obj.id else "${obj.id}_rem_${idx}_${System.nanoTime()}",
                    name = obj.name,
                    toolLabel = obj.toolLabel,
                    colorIndex = obj.colorIndex,
                    geometry = ObjectGeometry.RawStitchBlock(seg),
                    params = obj.params.copy(stitchType = StitchType.RUN),
                    visible = obj.visible,
                    locked = obj.locked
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
                val scaledGeom = scaleGeometry(obj.geometry, safeSx, safeSy, pivot)
                val scaledEntry = obj.entryPoint?.let {
                    PointMm(pivot.x + (it.x - pivot.x) * safeSx, pivot.y + (it.y - pivot.y) * safeSy)
                }
                val scaledExit = obj.exitPoint?.let {
                    PointMm(pivot.x + (it.x - pivot.x) * safeSx, pivot.y + (it.y - pivot.y) * safeSy)
                }
                if (obj.geometry is ObjectGeometry.RawStitchBlock) {
                    val shiftedStitches = obj.cachedStitches.map { st ->
                        st.copy(
                            x = pivot.x + (st.x - pivot.x) * safeSx,
                            y = pivot.y + (st.y - pivot.y) * safeSy
                        )
                    }
                    obj.copy(
                        geometry = scaledGeom,
                        entryPoint = scaledEntry,
                        exitPoint = scaledExit,
                        cachedStitches = shiftedStitches
                    )
                } else {
                    regenerate(obj.copy(geometry = scaledGeom, entryPoint = scaledEntry, exitPoint = scaledExit))
                }
            } else {
                obj
            }
        }

        val updatedDoc = doc.copy(objects = scaledObjs)
        val finalDoc = if (centerAtOrigin && updatedDoc.objects.isNotEmpty()) {
            val b = updatedDoc.bounds
            updatedDoc.copy(objects = updatedDoc.objects.map { translateObjectFast(it, -b.centerX, -b.centerY) })
        } else {
            updatedDoc
        }
        return syncStartEndAnchors(finalDoc)
    }

    /**
     * Merges all objects with color in [sourceColorIndices] into [targetColorIndex].
     */
    fun mergeColorsInDoc(
        doc: com.example.model.DesignDocument,
        sourceColorIndices: Set<Int>,
        targetColorIndex: Int
    ): com.example.model.DesignDocument {
        if (sourceColorIndices.isEmpty()) return doc
        val updatedObjs = doc.objects.map { obj ->
            if (obj.colorIndex in sourceColorIndices && obj.colorIndex != targetColorIndex) {
                obj.copy(
                    colorIndex = targetColorIndex,
                    cachedStitches = obj.cachedStitches.map { it.copy(colorIndex = targetColorIndex) }
                )
            } else obj
        }
        return syncStartEndAnchors(doc.copy(objects = updatedObjs))
    }

    /**
     * Splits objects matching [colorIndex] into distinct, high-contrast color stops.
     * If a single object has jump-separated motifs, breaks it apart first so each motif gets its own color.
     */
    fun splitColorInDoc(
        doc: com.example.model.DesignDocument,
        colorIndex: Int,
        arabicUi: Boolean = true
    ): com.example.model.DesignDocument {
        val matching = doc.objects.filter { it.colorIndex == colorIndex && !it.locked }
        if (matching.isEmpty()) return doc

        val expanded = mutableListOf<EmbroideryObject>()
        for (obj in doc.objects) {
            if (obj.colorIndex == colorIndex && !obj.locked) {
                val parts = splitObjectIntoJumpParts(obj, jumpGapMm = 4.5f, arabicUi = arabicUi)
                expanded.addAll(parts)
            } else {
                expanded.add(obj)
            }
        }

        val usedIndices = doc.objects.map { it.colorIndex }.toMutableSet()
        var nextCandidateOffset = 0
        var palette = doc.palette.ifEmpty { ThreadCatalog.defaultPalette }

        fun nextDistinctColorIndex(keepFirst: Boolean): Int {
            if (keepFirst) return colorIndex
            val unusedExisting = palette.firstOrNull { it.index !in usedIndices && it.index != 1 }
                ?: palette.firstOrNull { it.index !in usedIndices }
            if (unusedExisting != null) {
                usedIndices.add(unusedExisting.index)
                return unusedExisting.index
            }
            val nextIdx = (palette.maxOfOrNull { it.index } ?: -1) + 1
            val chartColor = ThreadCatalog.extendedChart[nextCandidateOffset % ThreadCatalog.extendedChart.size]
            nextCandidateOffset++
            palette = palette + chartColor.copy(index = nextIdx)
            usedIndices.add(nextIdx)
            return nextIdx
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

        val combined = baseDoc.copy(
            objects = baseDoc.objects + mergedOtherObjs,
            palette = basePalette,
            isDirty = true
        )
        // Recenter the whole merged composition nicely around (0, 0)
        val combinedBounds = combined.bounds
        val centered = if (combined.objects.isNotEmpty()) {
            combined.copy(
                objects = combined.objects.map { translateObjectFast(it, -combinedBounds.centerX, -combinedBounds.centerY) }
            )
        } else combined

        return syncStartEndAnchors(centered)
    }
}
