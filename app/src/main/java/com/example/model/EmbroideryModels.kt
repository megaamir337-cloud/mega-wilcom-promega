package com.example.model

import kotlin.math.max
import kotlin.math.min

data class PointMm(val x: Float, val y: Float)

enum class StitchKind {
    NORMAL,
    JUMP,
    TRIM,
    COLOR_CHANGE,
    END
}

data class StitchPoint(
    val x: Float,
    val y: Float,
    val kind: StitchKind = StitchKind.NORMAL,
    val colorIndex: Int = 0
)

enum class StitchType(val label: String, val labelAr: String) {
    TATAMI("Tatami", "تاتامي"),
    SATIN("Satin", "ساتان"),
    RUN("Run", "رن مفرد"),
    TRIPLE_RUN("Triple Run", "رن ثلاثي"),
    ZIGZAG("Zigzag", "زجزاج"),
    MOTIF_RUN("Motif Run", "موتيف"),
    APPLIQUE("Appliqué", "أبليكية")
}

enum class UnderlayType(val label: String, val labelAr: String) {
    NONE("None", "بدون"),
    CENTER_RUN("Center Run", "وسطي"),
    EDGE_RUN("Edge Run", "حواف"),
    ZIGZAG("Zigzag", "زجزاج"),
    DOUBLE_ZIGZAG("Double Zigzag", "زجزاج مزدوج"),
    TATAMI("Tatami", "تاتامي")
}

enum class TatamiPattern(val label: String, val labelAr: String) {
    STANDARD("Standard 1", "قياسي ١"),
    BRICK("Brick 2", "طوب ٢"),
    WAVE("Wave 3", "موجي ٣"),
    BASKETWEAVE("Weave 4", "نسيج ٤")
}

enum class LetteringCurve(val label: String, val labelAr: String) {
    STRAIGHT("Straight", "مستقيم"),
    ARC_UP("Arc Up", "قوس لأعلى"),
    ARC_DOWN("Arc Down", "قوس لأسفل"),
    CIRCLE("Circle", "دائري")
}

enum class LetteringFontStyle(val label: String, val labelAr: String) {
    BLOCK("Block", "بلوك"),
    SERIF("Serif", "سيريف"),
    SCRIPT("Script", "سكريبت"),
    BOLD_BLOCK("Bold Block", "عريض")
}

enum class ToolMode(val label: String, val labelAr: String, val shortcut: String) {
    SELECT("Select", "تحديد", "O"),
    SELECT_PART("Select Part", "تحديد جزء", "K"),
    RESHAPE("Reshape", "تشكيل النقاط", "H"),
    COMPLEX_FILL("Complex Fill", "تعبئة معقدة", "F"),
    INPUT_A("Input A", "عمود A", "A"),
    RUN_LINE("Run", "خط رن", "R"),
    TRIPLE_RUN_LINE("Triple Run", "رن ثلاثي", "T"),
    SATIN_BORDER("Satin Line", "حد ساتان", "S"),
    RECTANGLE("Rectangle", "مستطيل", "U"),
    ELLIPSE("Ellipse", "بيضاوي", "E"),
    STAR("Star", "نجمة", "★"),
    HEART("Heart", "قلب", "♥"),
    LETTERING("Lettering", "كتابة", "L"),
    MONOGRAM("Monogram", "مونوجرام", "M"),
    ZOOM("Zoom", "زوم", "Z"),
    PAN_MEASURE("Pan / Ruler", "تحريك / قياس", "P")
}

enum class CanvasFabric(val label: String, val labelAr: String, val colorHex: Long, val gridAlpha: Float) {
    WHITE_COTTON("White Cotton", "قطن أبيض", 0xFFF8F9FA, 0.45f),
    CREAM_LINEN("Cream Linen", "كتان كريمي", 0xFFF3EFE4, 0.45f),
    HEATHER_GRAY("Heather Gray", "رمادي", 0xFFD9DFE6, 0.50f),
    NAVY_DENIM("Navy Denim", "جينز كحلي", 0xFF1A2840, 0.25f),
    BLACK_TWILL("Black Twill", "قطن أسود", 0xFF14181F, 0.22f)
}

enum class MachineFormat(val ext: String, val label: String, val labelAr: String) {
    DST("dst", "Tajima (.DST)", "تاجيما (.DST)"),
    EXP("exp", "Melco (.EXP)", "ميلكو (.EXP)")
}

enum class StartEndMode(val label: String, val labelAr: String) {
    AUTO_FIRST_LAST("Auto (First -> Last)", "تلقائي (أول ← آخر غرزة)"),
    CENTER_HOOP("Hoop Center (0, 0)", "مركز الطارة (0, 0)"),
    AT_LAST_STITCH("Start & End at Last Stitch", "البداية والنهاية عند آخر غرزة")
}

data class HoopSpec(
    val id: String,
    val name: String,
    val nameAr: String,
    val brand: String,
    val widthMm: Float,
    val heightMm: Float,
    val isRound: Boolean = false
)

data class FabricPreset(
    val id: String,
    val name: String,
    val nameAr: String,
    val pullCompMm: Float,
    val defaultSpacingMm: Float,
    val underlay1: UnderlayType,
    val underlay2: UnderlayType
)

data class ThreadColor(
    val index: Int,
    val code: String,
    val brand: String,
    val name: String,
    val nameAr: String = name,
    val argb: Long
)

sealed class ObjectGeometry {
    data class ClosedShape(val points: List<PointMm>) : ObjectGeometry()
    data class OpenShape(val points: List<PointMm>) : ObjectGeometry()
    data class ColumnPairs(val railA: List<PointMm>, val railB: List<PointMm>) : ObjectGeometry()
    data class LetteringShape(
        val text: String,
        val center: PointMm,
        val heightMm: Float,
        val spacingMm: Float,
        val fontStyle: LetteringFontStyle,
        val curve: LetteringCurve,
        val arcRadiusMm: Float,
        val rotationDeg: Float = 0f,
        val widthScale: Float = 1.0f
    ) : ObjectGeometry()

    data class RawStitchBlock(val stitches: List<PointMm>) : ObjectGeometry()
}

data class StitchParams(
    val stitchType: StitchType = StitchType.TATAMI,
    val stitchSpacingMm: Float = 0.40f,
    val stitchLengthMm: Float = 4.0f,
    val stitchAngleDeg: Float = 45f,
    val pullCompMm: Float = 0.20f,
    val tatamiPattern: TatamiPattern = TatamiPattern.STANDARD,
    val underlay1: UnderlayType = UnderlayType.EDGE_RUN,
    val underlay2: UnderlayType = UnderlayType.NONE,
    val underlayInsetMm: Float = 0.8f,
    val satinAutoSplit: Boolean = true,
    val satinMaxWidthMm: Float = 7.0f,
    val borderWidthMm: Float = 2.6f
)

data class RectMm(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = max(0f, right - left)
    val height: Float get() = max(0f, bottom - top)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val center: PointMm get() = PointMm(centerX, centerY)
}

data class EmbroideryObject(
    val id: String,
    val name: String,
    val toolLabel: String,
    val colorIndex: Int,
    val geometry: ObjectGeometry,
    val params: StitchParams,
    val entryPoint: PointMm? = null,
    val exitPoint: PointMm? = null,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val groupId: String? = null,
    val cachedStitches: List<StitchPoint> = emptyList()
) {
    val stitchCount: Int get() = cachedStitches.count { it.kind == StitchKind.NORMAL }
}

data class DesignDocument(
    val id: String,
    val name: String,
    val hoopId: String = "brother_130x180",
    val fabricId: String = "cotton",
    val objects: List<EmbroideryObject> = emptyList(),
    val palette: List<ThreadColor> = emptyList(),
    val startEndMode: StartEndMode = StartEndMode.AUTO_FIRST_LAST,
    val startAnchor: PointMm? = null,
    val endAnchor: PointMm? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDirty: Boolean = false
) {
    val totalStitches: Int
        get() = objects.filter { it.visible }.sumOf { it.stitchCount }

    val colorStops: Int
        get() {
            var lastColor = -1
            var stops = 0
            for (obj in objects) {
                if (!obj.visible || obj.stitchCount == 0) continue
                if (obj.colorIndex != lastColor) {
                    stops++
                    lastColor = obj.colorIndex
                }
            }
            return stops
        }

    val currentLastStitch: PointMm?
        get() {
            val lastObj = objects.lastOrNull { it.visible && it.cachedStitches.isNotEmpty() } ?: return null
            val lastPt = lastObj.cachedStitches.lastOrNull { it.kind == StitchKind.NORMAL }
                ?: lastObj.cachedStitches.last()
            return PointMm(lastPt.x, lastPt.y)
        }

    val effectiveStartPoint: PointMm?
        get() = when (startEndMode) {
            StartEndMode.AT_LAST_STITCH -> currentLastStitch ?: startAnchor
            else -> startAnchor
                ?: objects.firstOrNull { it.visible && it.cachedStitches.isNotEmpty() }?.let {
                    it.entryPoint ?: it.cachedStitches.first().let { s -> PointMm(s.x, s.y) }
                }
        }

    val effectiveEndPoint: PointMm?
        get() = when (startEndMode) {
            StartEndMode.AT_LAST_STITCH -> currentLastStitch ?: endAnchor
            else -> endAnchor
                ?: objects.lastOrNull { it.visible && it.cachedStitches.isNotEmpty() }?.let {
                    it.exitPoint ?: it.cachedStitches.last().let { s -> PointMm(s.x, s.y) }
                }
        }

    fun buildMachineStitches(): List<StitchPoint> {
        val visibleObjs = objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
        if (visibleObjs.isEmpty()) return emptyList()
        val body = visibleObjs.flatMap { it.cachedStitches }
        val start = if (startEndMode == StartEndMode.AT_LAST_STITCH) currentLastStitch ?: startAnchor else startAnchor
        val end = if (startEndMode == StartEndMode.AT_LAST_STITCH) currentLastStitch ?: endAnchor else endAnchor
        if (start == null && end == null) return body

        val out = mutableListOf<StitchPoint>()
        val firstColor = body.first().colorIndex
        if (start != null) {
            out.add(StitchPoint(start.x, start.y, StitchKind.JUMP, firstColor))
            val firstBody = body.first()
            if (firstBody.x != start.x || firstBody.y != start.y) {
                out.add(StitchPoint(firstBody.x, firstBody.y, StitchKind.JUMP, firstColor))
            }
        }
        out.addAll(body)
        if (end != null) {
            val lastBody = body.last()
            if (lastBody.x != end.x || lastBody.y != end.y) {
                out.add(StitchPoint(end.x, end.y, StitchKind.JUMP, lastBody.colorIndex))
            }
        }
        return out
    }

    val bounds: RectMm
        get() {
            val allPts = objects.filter { it.visible }.flatMap { it.cachedStitches }
            if (allPts.isEmpty()) return RectMm(0f, 0f, 0f, 0f)
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (p in allPts) {
                minX = min(minX, p.x)
                minY = min(minY, p.y)
                maxX = max(maxX, p.x)
                maxY = max(maxY, p.y)
            }
            return RectMm(minX, minY, maxX, maxY)
        }
}
