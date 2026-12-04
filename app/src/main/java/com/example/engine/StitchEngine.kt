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
                val w = (g.text.length.coerceAtLeast(1) * g.heightMm * 0.72f)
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
            is ObjectGeometry.LetteringShape -> geometry.copy(
                center = scalePt(geometry.center),
                heightMm = (geometry.heightMm * abs(sy)).coerceIn(4f, 80f)
            )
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
}
