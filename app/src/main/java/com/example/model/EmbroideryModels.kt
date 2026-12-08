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
    APPLIQUE("Appliqué", "أبليكية"),
    CHENILLE_MOSS("Chenille Moss", "موس (شنيط)"),
    CHENILLE_CHAIN("Chenille Chain", "سلسلة (شنيط)");

    val isChenille: Boolean
        get() = this == CHENILLE_MOSS || this == CHENILLE_CHAIN

    companion object {
        val chenilleEntries: List<StitchType> = listOf(CHENILLE_MOSS, CHENILLE_CHAIN)
    }
}

enum class QuickStitchPreset(val label: String, val labelAr: String) {
    CHENILLE_MOSS("Moss", "موس"),
    CHENILLE_CHAIN("Chain", "سلسلة"),
    MOSS_AND_CHAIN("Moss + Chain", "موس + سلسلة"),
    TATAMI("Tatami", "تاتامي"),
    SATIN("Satin", "ساتان"),
    RUN("Run", "رن مفرد")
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
    SELECT_STRUCTURE("Structure Select", "تحديد الهيكل", "G"),
    MANUAL_CONTOUR("Manual Contour", "كونتور يدوي", "C"),
    EXTRACT_OUTLINE("Extract Outline", "نزع التحديد", "N"),
    SELECT_PART("Select Part", "تحديد جزء", "K"),
    RESHAPE("Reshape", "تشكيل النقاط", "H"),
    COMPLEX_FILL("Moss Fill", "موس شنيط", "F"),
    INPUT_A("Moss Column", "عمود شنيط", "A"),
    RUN_LINE("Chain Line", "سلسلة شنيط", "R"),
    TRIPLE_RUN_LINE("Dense Chain", "سلسلة كثيفة", "T"),
    SATIN_BORDER("Moss Border", "برواز موس", "S"),
    RECTANGLE("Rectangle", "مستطيل", "U"),
    ELLIPSE("Ellipse", "بيضاوي", "E"),
    STAR("Star", "نجمة", "★"),
    HEART("Heart", "قلب", "♥"),
    LETTERING("Lettering", "كتابة", "L"),
    MONOGRAM("Monogram", "مونوجرام", "M"),
    ZOOM("Zoom", "زوم", "Z"),
    PAN_MEASURE("Pan / Ruler", "تحريك / قياس", "P"),
    SET_MACHINE_START("Start Path", "بداية الماكينة", "B"),
    ADD_TRIM("Add Trim", "إضافة مقص ✂", "X"),
    REMOVE_TRIM("Remove Trim", "إزالة مقص", "Q")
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
    DSB("dsb", "Barudan (.DSB)", "بارودان (.DSB)"),
    EXP("exp", "Melco (.EXP)", "ميلكو (.EXP)"),
    EMP("emp", "Wilcom Package (.EMP)", "صيغة ويلكم (.EMP)")
}

enum class StartEndMode(val label: String, val labelAr: String) {
    AUTO_FIRST_LAST("Auto (First -> Last)", "تلقائي (أول ← آخر غرزة)"),
    CENTER_HOOP("Hoop Center (0, 0)", "مركز الطارة (0, 0)"),
    AT_LAST_STITCH("Start & End at Last Stitch", "البداية والنهاية عند آخر غرزة")
}

enum class MachineStartDirection(val label: String, val labelAr: String) {
    TOP_TO_BOTTOM("From Top -> Down", "من فوق ← لأسفل (أعلى الرسمة)"),
    BOTTOM_TO_TOP("From Bottom -> Up", "من أسفل ← لفوق (أسفل الرسمة)"),
    RIGHT_TO_LEFT("From Right -> Left", "من اليمين ← لليسار"),
    LEFT_TO_RIGHT("From Left -> Right", "من اليسار ← لليمين"),
    CENTER_OUT("From Center Outward", "من المنتصف ← للخارج"),
    REVERSE_SEQUENCE("Reverse Path (End -> Start)", "عكس المسار الحالي (من النهاية للبداية)")
}

enum class LeadInJumpDirection(
    val label: String,
    val labelAr: String,
    val offsetXSign: Float,
    val offsetYSign: Float
) {
    FROM_TOP("Start Above -> Jump Down", "من أعلى التصميم ← ينزل ويبدأ التطريز", 0f, -1f),
    FROM_BOTTOM("Start Below -> Jump Up", "من أسفل التصميم ← يصعد ويبدأ التطريز", 0f, 1f),
    FROM_LEFT("Start Left -> Jump Right", "من يسار التصميم ← يتجه لليمين ويبدأ", -1f, 0f),
    FROM_RIGHT("Start Right -> Jump Left", "من يمين التصميم ← يتجه لليسار ويبدأ", 1f, 0f)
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
    val stitchType: StitchType = StitchType.CHENILLE_MOSS,
    val stitchSpacingMm: Float = 1.10f,
    val stitchLengthMm: Float = 2.4f,
    val stitchAngleDeg: Float = 45f,
    val pullCompMm: Float = 0.20f,
    val tatamiPattern: TatamiPattern = TatamiPattern.STANDARD,
    val underlay1: UnderlayType = UnderlayType.EDGE_RUN,
    val underlay2: UnderlayType = UnderlayType.NONE,
    val underlayInsetMm: Float = 0.8f,
    val satinAutoSplit: Boolean = true,
    val satinMaxWidthMm: Float = 7.0f,
    val borderWidthMm: Float = 2.6f,
    val reverseStitchPath: Boolean = false,
    val minDeadStitchMm: Float = 0.0f,
    val tieInOut: Boolean = false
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
    val trimBeforeEntry: Boolean = false,
    val cachedStitches: List<StitchPoint> = emptyList()
) {
    val stitchCount: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var count = 0
        for (s in cachedStitches) {
            if (s.kind == StitchKind.NORMAL) count++
        }
        count
    }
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
    val leadInJumpOffsetMm: PointMm? = null,
    val lockedStartDirection: MachineStartDirection? = null,
    val trimOnColorChange: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDirty: Boolean = false
) {
    val totalStitches: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var sum = 0
        for (obj in objects) {
            if (obj.visible) sum += obj.stitchCount
        }
        sum
    }

    val colorStops: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var lastColor = -1
        var stops = 0
        for (obj in objects) {
            if (!obj.visible || obj.stitchCount == 0) continue
            if (obj.colorIndex != lastColor) {
                stops++
                lastColor = obj.colorIndex
            }
        }
        stops
    }

    val currentFirstStitch: PointMm? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val firstObj = objects.firstOrNull { it.visible && it.cachedStitches.isNotEmpty() } ?: return@lazy null
        val firstPt = firstObj.cachedStitches.firstOrNull { it.kind == StitchKind.NORMAL }
            ?: firstObj.cachedStitches.first()
        PointMm(firstPt.x, firstPt.y)
    }

    val currentLastStitch: PointMm? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val lastObj = objects.lastOrNull { it.visible && it.cachedStitches.isNotEmpty() } ?: return@lazy null
        val lastPt = lastObj.cachedStitches.lastOrNull { it.kind == StitchKind.NORMAL }
            ?: lastObj.cachedStitches.last()
        PointMm(lastPt.x, lastPt.y)
    }

    val effectiveLeadInStartPoint: PointMm?
        get() {
            val offset = leadInJumpOffsetMm ?: return null
            val entry = currentFirstStitch ?: return null
            return PointMm(entry.x + offset.x, entry.y + offset.y)
        }

    val effectiveStartPoint: PointMm?
        get() = when {
            startEndMode == StartEndMode.CENTER_HOOP -> startAnchor ?: PointMm(0f, 0f)
            startEndMode == StartEndMode.AT_LAST_STITCH -> currentLastStitch ?: startAnchor
            leadInJumpOffsetMm != null -> effectiveLeadInStartPoint
            else -> startAnchor
                ?: objects.firstOrNull { it.visible && it.cachedStitches.isNotEmpty() }?.let {
                    it.entryPoint ?: currentFirstStitch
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

    fun buildLeadInJumpPoints(): List<StitchPoint> {
        val offset = leadInJumpOffsetMm ?: return emptyList()
        val firstObj = objects.firstOrNull { it.visible && it.cachedStitches.isNotEmpty() } ?: return emptyList()
        val firstBody = firstObj.cachedStitches.firstOrNull { it.kind == StitchKind.NORMAL }
            ?: firstObj.cachedStitches.first()
        val dist = kotlin.math.hypot(offset.x.toDouble(), offset.y.toDouble()).toFloat()
        if (dist < 0.5f) return emptyList()

        val leadStart = PointMm(firstBody.x + offset.x, firstBody.y + offset.y)
        val firstColor = firstBody.colorIndex
        val stepMm = 10.0f
        val steps = kotlin.math.ceil((dist / stepMm).toDouble()).toInt().coerceAtLeast(1)
        val jumpList = mutableListOf<StitchPoint>()
        jumpList.add(StitchPoint(leadStart.x, leadStart.y, StitchKind.JUMP, firstColor))
        for (i in 1..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = leadStart.x + (firstBody.x - leadStart.x) * t
            val y = leadStart.y + (firstBody.y - leadStart.y) * t
            jumpList.add(StitchPoint(x, y, StitchKind.JUMP, firstColor))
        }
        return jumpList
    }

    fun buildMachineStitches(): List<StitchPoint> {
        val visibleObjs = objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
        if (visibleObjs.isEmpty()) return emptyList()
        val body = mutableListOf<StitchPoint>()
        var prevObj: EmbroideryObject? = null
        for ((idx, obj) in visibleObjs.withIndex()) {
            val isColorSwitch = prevObj != null && prevObj.colorIndex != obj.colorIndex
            val emitTrim = idx > 0 && (
                obj.trimBeforeEntry || (isColorSwitch && trimOnColorChange)
                )
            if (emitTrim) {
                val prevExit = body.lastOrNull()
                if (prevExit != null) {
                    body.add(StitchPoint(prevExit.x, prevExit.y, StitchKind.TRIM, prevExit.colorIndex))
                }
            }
            body.addAll(obj.cachedStitches)
            prevObj = obj
        }
        val leadInJumps = if (startEndMode == StartEndMode.AUTO_FIRST_LAST) {
            buildLeadInJumpPoints()
        } else {
            emptyList()
        }
        if (leadInJumps.isNotEmpty()) {
            val out = mutableListOf<StitchPoint>()
            out.addAll(leadInJumps)
            out.addAll(body)
            val end = endAnchor
            if (end != null) {
                val lastBody = body.last()
                if (lastBody.x != end.x || lastBody.y != end.y) {
                    out.add(StitchPoint(end.x, end.y, StitchKind.JUMP, lastBody.colorIndex))
                }
            }
            return out
        }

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

    val bounds: RectMm by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var any = false
        for (obj in objects) {
            if (!obj.visible || obj.cachedStitches.isEmpty()) continue
            for (p in obj.cachedStitches) {
                any = true
                minX = min(minX, p.x)
                minY = min(minY, p.y)
                maxX = max(maxX, p.x)
                maxY = max(maxY, p.y)
            }
        }
        if (!any) RectMm(0f, 0f, 0f, 0f) else RectMm(minX, minY, maxX, maxY)
    }
}
