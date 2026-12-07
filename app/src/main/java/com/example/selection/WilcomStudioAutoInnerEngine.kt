package com.example.selection

import android.graphics.PointF
import android.graphics.RectF
import com.example.engine.StitchEngine
import com.example.model.EmbroideryObject
import com.example.model.PointMm
import com.example.model.RectMm
import com.example.model.StitchKind
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * نموذج غرزة متوافق مع محرك ويلكم استديو (إحداثيات بالمليمتر).
 */
data class StudioStitch(
    val xMm: Float,
    val yMm: Float,
    val isJump: Boolean = false,
    val isTrim: Boolean = false,
    val colorIndex: Int = 0
)

data class StudioInnerSelection(
    val outerBoundsMm: RectF,
    val innerBoundsMm: RectF,
    val innerPathMm: List<PointF>,
    val selectedIndices: Set<Int>,
    val insetMm: Float,
    val selectedStitchCount: Int
)

/**
 * تحديد الغرز الداخلية لكائن واحد باستخدام مصفوفة بدائية IntArray بدون نسخ قوائم ثقيلة.
 */
data class ObjectInnerStitchSelection(
    val objectId: String,
    val colorIndex: Int,
    val stitchIndices: IntArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ObjectInnerStitchSelection) return false
        return objectId == other.objectId &&
            colorIndex == other.colorIndex &&
            stitchIndices.contentEquals(other.stitchIndices)
    }

    override fun hashCode(): Int {
        var result = objectId.hashCode()
        result = 31 * result + colorIndex
        result = 31 * result + stitchIndices.contentHashCode()
        return result
    }
}

/**
 * نتيجة التحديد التلقائي للهيكل ومحيط الرسمة:
 * - [outerBoundsMm]: إطار التحديد الخارجي (بالمقبض والزوايا).
 * - [innerContoursMm]: مسارات التحديد الداخلي الملتف تلقائياً حول منحنيات وأجزاء الرسمة بدقة عالية.
 * - [innerBoundsMm] / [innerPathMm]: حدود المسار الداخلي ومصفوفة الغرز المحددة بسرعة فائقة.
 */
data class DesignAutoInnerSelection(
    val outerBoundsMm: RectMm,
    val innerBoundsMm: RectMm,
    val innerPathMm: List<PointMm>,
    val innerContoursMm: List<List<PointMm>> = emptyList(),
    val insetMm: Float,
    val customInsetMm: Float?,
    val outerStitchCount: Int,
    val selectedStitchCount: Int,
    val objectSelections: List<ObjectInnerStitchSelection>,
    val selectedPreviewPointsMm: FloatArray,
    val isManualContour: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DesignAutoInnerSelection) return false
        return outerBoundsMm == other.outerBoundsMm &&
            innerBoundsMm == other.innerBoundsMm &&
            innerPathMm == other.innerPathMm &&
            innerContoursMm == other.innerContoursMm &&
            insetMm == other.insetMm &&
            customInsetMm == other.customInsetMm &&
            outerStitchCount == other.outerStitchCount &&
            selectedStitchCount == other.selectedStitchCount &&
            objectSelections == other.objectSelections &&
            selectedPreviewPointsMm.contentEquals(other.selectedPreviewPointsMm) &&
            isManualContour == other.isManualContour
    }

    override fun hashCode(): Int {
        var result = outerBoundsMm.hashCode()
        result = 31 * result + innerBoundsMm.hashCode()
        result = 31 * result + innerPathMm.hashCode()
        result = 31 * result + innerContoursMm.hashCode()
        result = 31 * result + insetMm.hashCode()
        result = 31 * result + (customInsetMm?.hashCode() ?: 0)
        result = 31 * result + outerStitchCount
        result = 31 * result + selectedStitchCount
        result = 31 * result + objectSelections.hashCode()
        result = 31 * result + selectedPreviewPointsMm.contentHashCode()
        result = 31 * result + isManualContour.hashCode()
        return result
    }
}

/**
 * محرك التحديد التلقائي حول الرسمة لبرنامج "ويلكم استديو":
 * بمجرد تحديد الرسمة من الخارج (إطار خارجي)، يلتف تلقائياً حول محيط الغرز والمنحنيات
 * بدقة عالية (Marching Squares + Chaikin Smoothing) ويحدد الغرز في حلقة سريعة بدون أي تعليق.
 */
object WilcomStudioAutoInnerEngine {

    private const val MAX_PREVIEW_POINTS = 3600

    fun applyAutoInner(
        stitches: List<StudioStitch>,
        outerSelectionIndices: Set<Int> = emptySet(),
        customInsetMm: Float? = null,
        minInnerSpanMm: Float = 4.0f
    ): StudioInnerSelection? {
        if (stitches.isEmpty()) return null

        val useAll = outerSelectionIndices.isEmpty()

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        if (useAll) {
            for (i in 0 until stitches.size) {
                val s = stitches[i]
                if (s.xMm < minX) minX = s.xMm
                if (s.xMm > maxX) maxX = s.xMm
                if (s.yMm < minY) minY = s.yMm
                if (s.yMm > maxY) maxY = s.yMm
            }
        } else {
            val size = stitches.size
            for (idx in outerSelectionIndices) {
                if (idx !in 0 until size) continue
                val s = stitches[idx]
                if (s.xMm < minX) minX = s.xMm
                if (s.xMm > maxX) maxX = s.xMm
                if (s.yMm < minY) minY = s.yMm
                if (s.yMm > maxY) maxY = s.yMm
            }
        }

        if (!minX.isFinite() || !maxX.isFinite() || !minY.isFinite() || !maxY.isFinite()) {
            return null
        }

        val outerRect = RectF(minX, minY, maxX, maxY)
        val (innerLeft, innerTop, innerRight, innerBottom, finalInset) = computeClampedInnerRect(
            minX = minX,
            minY = minY,
            maxX = maxX,
            maxY = maxY,
            customInsetMm = customInsetMm,
            minInnerSpanMm = minInnerSpanMm
        )

        val innerRect = RectF(innerLeft, innerTop, innerRight, innerBottom)
        val innerPath = listOf(
            PointF(innerLeft, innerTop),
            PointF(innerRight, innerTop),
            PointF(innerRight, innerBottom),
            PointF(innerLeft, innerBottom),
            PointF(innerLeft, innerTop)
        )

        val approxCap = if (useAll) stitches.size / 2 + 16 else outerSelectionIndices.size / 2 + 16
        val innerIndices = LinkedHashSet<Int>(approxCap)
        if (useAll) {
            for (i in 0 until stitches.size) {
                val s = stitches[i]
                if (s.xMm >= innerLeft && s.xMm <= innerRight &&
                    s.yMm >= innerTop && s.yMm <= innerBottom
                ) {
                    innerIndices.add(i)
                }
            }
        } else {
            val size = stitches.size
            for (idx in outerSelectionIndices) {
                if (idx !in 0 until size) continue
                val s = stitches[idx]
                if (s.xMm >= innerLeft && s.xMm <= innerRight &&
                    s.yMm >= innerTop && s.yMm <= innerBottom
                ) {
                    innerIndices.add(idx)
                }
            }
        }

        return StudioInnerSelection(
            outerBoundsMm = outerRect,
            innerBoundsMm = innerRect,
            innerPathMm = innerPath,
            selectedIndices = innerIndices,
            insetMm = finalInset,
            selectedStitchCount = innerIndices.size
        )
    }

    /**
     * تنفيذ التحديد التلقائي حول محيط الرسمة مباشرة على كائنات التصميم بدون نسخ قوائم ثقيلة.
     * - عند [customInsetMm] == null: يولد تحديداً كفافياً يلتف بدقة حول كل منحنيات وفروع الرسمة داخل الإطار الخارجي.
     * - عند تمرير [customInsetMm] > 0: يقلص التحديد للداخل بمقدار [customInsetMm] مليمتر.
     */
    fun applyAutoInnerForObjects(
        objects: List<EmbroideryObject>,
        selectedObjectIds: Set<String> = emptySet(),
        customInsetMm: Float? = null,
        minInnerSpanMm: Float = 4.0f,
        outerClipBoundsMm: RectMm? = null
    ): DesignAutoInnerSelection? {
        if (objects.isEmpty()) return null

        val useAllVisible = selectedObjectIds.isEmpty()
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var outerCount = 0

        val hasClip = outerClipBoundsMm != null
        val clipL = outerClipBoundsMm?.left ?: Float.NEGATIVE_INFINITY
        val clipR = outerClipBoundsMm?.right ?: Float.POSITIVE_INFINITY
        val clipT = outerClipBoundsMm?.top ?: Float.NEGATIVE_INFINITY
        val clipB = outerClipBoundsMm?.bottom ?: Float.POSITIVE_INFINITY

        // Pass 1: حساب حدود الهيكل الخارجي بدقة بدون نسخ القوائم
        for (oIdx in 0 until objects.size) {
            val obj = objects[oIdx]
            if (!obj.visible) continue
            if (!useAllVisible && obj.id !in selectedObjectIds) continue

            val stitches = obj.cachedStitches
            if (stitches.isEmpty()) continue

            var objHasNormal = false
            for (i in 0 until stitches.size) {
                val st = stitches[i]
                if (st.kind != StitchKind.NORMAL) continue
                if (hasClip && (st.x < clipL || st.x > clipR || st.y < clipT || st.y > clipB)) continue
                objHasNormal = true
                outerCount++
                if (st.x < minX) minX = st.x
                if (st.x > maxX) maxX = st.x
                if (st.y < minY) minY = st.y
                if (st.y > maxY) maxY = st.y
            }

            if (!objHasNormal && !hasClip) {
                val b = StitchEngine.boundsOfObject(obj)
                if (b.left < minX) minX = b.left
                if (b.right > maxX) maxX = b.right
                if (b.top < minY) minY = b.top
                if (b.bottom > maxY) maxY = b.bottom
            }
        }

        if (!minX.isFinite() || !maxX.isFinite() || !minY.isFinite() || !maxY.isFinite()) {
            return null
        }

        // عند سحب إطار من الخارج، يكون الإطار الخارجي هو الإطار المسحوب (أو حدود التصميم على الأقل)
        val outerRectMm = if (outerClipBoundsMm != null) {
            RectMm(
                left = min(minX, outerClipBoundsMm.left),
                top = min(minY, outerClipBoundsMm.top),
                right = max(maxX, outerClipBoundsMm.right),
                bottom = max(maxY, outerClipBoundsMm.bottom)
            )
        } else {
            RectMm(minX, minY, maxX, maxY)
        }

        val isContourHugMode = customInsetMm == null
        val (innerLeft, innerTop, innerRight, innerBottom, finalInset) = if (isContourHugMode) {
            // في وضع الالتفاف حول محيط الرسمة: الحدود هي حدود الرسمة الفعلية داخل الإطار الخارجي
            ClampedInnerBox(minX, minY, maxX, maxY, insetMm = 0.8f)
        } else {
            computeClampedInnerRect(
                minX = minX,
                minY = minY,
                maxX = maxX,
                maxY = maxY,
                customInsetMm = customInsetMm,
                minInnerSpanMm = minInnerSpanMm
            )
        }

        // استخراج مسارات الالتفاف الحقيقية حول شكل ومنحنيات الرسمة (Marching Squares + Chaikin)
        val silhouette = extractSilhouetteContours(
            objects = objects,
            selectedObjectIds = selectedObjectIds,
            useAllVisible = useAllVisible,
            minX = minX,
            minY = minY,
            maxX = maxX,
            maxY = maxY,
            hasClip = hasClip,
            clipL = clipL,
            clipT = clipT,
            clipR = clipR,
            clipB = clipB,
            inwardInsetMm = if (isContourHugMode) 0f else finalInset
        )

        val innerRectMm = RectMm(innerLeft, innerTop, innerRight, innerBottom)
        val primaryPath = silhouette.contours.firstOrNull() ?: listOf(
            PointMm(innerLeft, innerTop),
            PointMm(innerRight, innerTop),
            PointMm(innerRight, innerBottom),
            PointMm(innerLeft, innerBottom),
            PointMm(innerLeft, innerTop)
        )

        // Pass 2: تحديد الغرز الواقعة داخل التحديد الداخلي بسرعة فائقة
        val objSelections = ArrayList<ObjectInnerStitchSelection>(objects.size.coerceAtMost(32))
        var totalSelectedStitches = 0

        for (oIdx in 0 until objects.size) {
            val obj = objects[oIdx]
            if (!obj.visible) continue
            if (!useAllVisible && obj.id !in selectedObjectIds) continue

            val stitches = obj.cachedStitches
            if (stitches.isEmpty()) continue

            var buf = IntArray(min(stitches.size, 256))
            var count = 0

            for (i in 0 until stitches.size) {
                val st = stitches[i]
                if (st.kind != StitchKind.NORMAL) continue
                if (hasClip && (st.x < clipL || st.x > clipR || st.y < clipT || st.y > clipB)) continue
                val inBounds = if (isContourHugMode) {
                    true
                } else {
                    st.x >= innerLeft && st.x <= innerRight &&
                        st.y >= innerTop && st.y <= innerBottom
                }
                if (inBounds) {
                    if (count == buf.size) {
                        buf = buf.copyOf(buf.size * 2)
                    }
                    buf[count++] = i
                }
            }

            if (count > 0) {
                val exact = if (count == buf.size) buf else buf.copyOf(count)
                objSelections.add(
                    ObjectInnerStitchSelection(
                        objectId = obj.id,
                        colorIndex = obj.colorIndex,
                        stitchIndices = exact
                    )
                )
                totalSelectedStitches += count
            }
        }

        // بناء مصفوفة نقاط خفيفة للمعاينة المباشرة على اللوحة بسرعة 60fps
        val previewStep = max(1, totalSelectedStitches / MAX_PREVIEW_POINTS)
        val previewCapacity = ((totalSelectedStitches + previewStep - 1) / previewStep) * 2
        val previewCoords = FloatArray(previewCapacity)
        var outCoordIdx = 0
        var seenCount = 0

        if (totalSelectedStitches > 0 && objSelections.isNotEmpty()) {
            val byId = objects.associateBy { it.id }
            for (sel in objSelections) {
                val stitches = byId[sel.objectId]?.cachedStitches ?: continue
                val indices = sel.stitchIndices
                for (k in 0 until indices.size) {
                    if (seenCount % previewStep == 0 && outCoordIdx + 1 < previewCoords.size) {
                        val st = stitches[indices[k]]
                        previewCoords[outCoordIdx++] = st.x
                        previewCoords[outCoordIdx++] = st.y
                    }
                    seenCount++
                }
            }
        }

        val finalPreview = if (outCoordIdx == previewCoords.size) {
            previewCoords
        } else {
            previewCoords.copyOf(outCoordIdx)
        }

        return DesignAutoInnerSelection(
            outerBoundsMm = outerRectMm,
            innerBoundsMm = innerRectMm,
            innerPathMm = primaryPath,
            innerContoursMm = silhouette.contours,
            insetMm = finalInset,
            customInsetMm = customInsetMm,
            outerStitchCount = outerCount,
            selectedStitchCount = totalSelectedStitches,
            objectSelections = objSelections,
            selectedPreviewPointsMm = finalPreview,
            isManualContour = false
        )
    }

    /**
     * اختبار سريع لوقوع نقطة داخل مضلع مغلق باستخدام خوارزمية Ray Casting (Even-Odd).
     */
    fun isPointInPolygon(x: Float, y: Float, polygon: List<PointMm>): Boolean {
        val n = polygon.size
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val pi = polygon[i]
            val pj = polygon[j]
            val intersects = ((pi.y > y) != (pj.y > y)) &&
                (x < (pj.x - pi.x) * (y - pi.y) / ((pj.y - pi.y).let { if (abs(it) < 1e-6f) 1e-6f else it }) + pi.x)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * تحديد كونتور يدوي مرسوم بالإصبع أو بالنقاط مثل ويلكم تماماً:
     * يغلق المسار اليدوي ويحدد بدقة كل الغرز الواقعة داخله بدون افتراضات مربعة.
     */
    fun applyManualContourForObjects(
        objects: List<EmbroideryObject>,
        rawContourMm: List<PointMm>,
        selectedObjectIds: Set<String> = emptySet(),
        smoothFreehand: Boolean = false
    ): DesignAutoInnerSelection? {
        if (rawContourMm.size < 3) return null

        val dedup = ArrayList<PointMm>(rawContourMm.size)
        for (pt in rawContourMm) {
            if (!pt.x.isFinite() || !pt.y.isFinite()) continue
            if (dedup.isEmpty() || hypot(pt.x - dedup.last().x, pt.y - dedup.last().y) >= 0.35f) {
                dedup.add(pt)
            }
        }
        if (dedup.size > 1 && hypot(dedup.first().x - dedup.last().x, dedup.first().y - dedup.last().y) < 0.35f) {
            dedup.removeAt(dedup.lastIndex)
        }
        if (dedup.size < 3) return null

        val openLoop = if (smoothFreehand && dedup.size >= 8) {
            val closedRaw = dedup + dedup.first()
            val simplified = simplifyClosedLoop(closedRaw, epsilonMm = 0.38f)
            val smoothed = chaikinSmoothClosedLoop(simplified, passes = 1)
            if (smoothed.size >= 4) smoothed.dropLast(1) else dedup
        } else {
            dedup
        }
        if (openLoop.size < 3) return null

        var cMinX = Float.POSITIVE_INFINITY
        var cMaxX = Float.NEGATIVE_INFINITY
        var cMinY = Float.POSITIVE_INFINITY
        var cMaxY = Float.NEGATIVE_INFINITY
        for (p in openLoop) {
            if (p.x < cMinX) cMinX = p.x
            if (p.x > cMaxX) cMaxX = p.x
            if (p.y < cMinY) cMinY = p.y
            if (p.y > cMaxY) cMaxY = p.y
        }
        if (!cMinX.isFinite() || !cMaxX.isFinite() || !cMinY.isFinite() || !cMaxY.isFinite()) return null
        if ((cMaxX - cMinX) < 0.8f && (cMaxY - cMinY) < 0.8f) return null

        val contourRectMm = RectMm(cMinX, cMinY, cMaxX, cMaxY)
        val closedContour = openLoop + openLoop.first()

        val useAllVisible = selectedObjectIds.isEmpty()
        val objSelections = ArrayList<ObjectInnerStitchSelection>(objects.size.coerceAtMost(32))
        var totalVisibleStitches = 0
        var totalSelectedStitches = 0

        for (oIdx in 0 until objects.size) {
            val obj = objects[oIdx]
            if (!obj.visible) continue
            if (!useAllVisible && obj.id !in selectedObjectIds) continue

            val stitches = obj.cachedStitches
            if (stitches.isEmpty()) continue
            totalVisibleStitches += stitches.count { it.kind == StitchKind.NORMAL }

            val ob = StitchEngine.boundsOfObject(obj)
            val overlaps = ob.left <= cMaxX && ob.right >= cMinX && ob.top <= cMaxY && ob.bottom >= cMinY
            if (!overlaps) continue

            var buf = IntArray(min(stitches.size, 256))
            var count = 0
            for (i in 0 until stitches.size) {
                val st = stitches[i]
                if (st.kind != StitchKind.NORMAL) continue
                if (st.x < cMinX || st.x > cMaxX || st.y < cMinY || st.y > cMaxY) continue
                if (isPointInPolygon(st.x, st.y, openLoop)) {
                    if (count == buf.size) {
                        buf = buf.copyOf(buf.size * 2)
                    }
                    buf[count++] = i
                }
            }

            if (count > 0) {
                val exact = if (count == buf.size) buf else buf.copyOf(count)
                objSelections.add(
                    ObjectInnerStitchSelection(
                        objectId = obj.id,
                        colorIndex = obj.colorIndex,
                        stitchIndices = exact
                    )
                )
                totalSelectedStitches += count
            }
        }

        val previewStep = max(1, totalSelectedStitches / MAX_PREVIEW_POINTS)
        val previewCapacity = ((totalSelectedStitches + previewStep - 1) / previewStep) * 2
        val previewCoords = FloatArray(previewCapacity)
        var outCoordIdx = 0
        var seenCount = 0

        if (totalSelectedStitches > 0 && objSelections.isNotEmpty()) {
            val byId = objects.associateBy { it.id }
            for (sel in objSelections) {
                val stitches = byId[sel.objectId]?.cachedStitches ?: continue
                val indices = sel.stitchIndices
                for (k in 0 until indices.size) {
                    if (seenCount % previewStep == 0 && outCoordIdx + 1 < previewCoords.size) {
                        val st = stitches[indices[k]]
                        previewCoords[outCoordIdx++] = st.x
                        previewCoords[outCoordIdx++] = st.y
                    }
                    seenCount++
                }
            }
        }

        val finalPreview = if (outCoordIdx == previewCoords.size) {
            previewCoords
        } else {
            previewCoords.copyOf(outCoordIdx)
        }

        return DesignAutoInnerSelection(
            outerBoundsMm = contourRectMm,
            innerBoundsMm = contourRectMm,
            innerPathMm = closedContour,
            innerContoursMm = listOf(closedContour),
            insetMm = 0f,
            customInsetMm = null,
            outerStitchCount = totalVisibleStitches,
            selectedStitchCount = totalSelectedStitches,
            objectSelections = objSelections,
            selectedPreviewPointsMm = finalPreview,
            isManualContour = true
        )
    }

    private data class SilhouetteResult(
        val contours: List<List<PointMm>>
    )

    private fun extractSilhouetteContours(
        objects: List<EmbroideryObject>,
        selectedObjectIds: Set<String>,
        useAllVisible: Boolean,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        hasClip: Boolean,
        clipL: Float,
        clipT: Float,
        clipR: Float,
        clipB: Float,
        inwardInsetMm: Float
    ): SilhouetteResult {
        val widthMm = (maxX - minX).coerceAtLeast(1.0f)
        val heightMm = (maxY - minY).coerceAtLeast(1.0f)
        val maxDim = max(widthMm, heightMm)
        val padCells = 6
        val maxGridDim = 240
        val usableCells = maxGridDim - padCells * 2 - 2
        // نحسب حجم الخلية بناءً على كامل أبعاد التصميم بدون اقتصاص أي جزء مهما كبر مقاس التصميم
        val cellMm = max(0.25f, maxDim / usableCells.toFloat())
        val originX = minX - padCells * cellMm
        val originY = minY - padCells * cellMm
        val cols = (ceil(widthMm / cellMm).toInt() + padCells * 2 + 2).coerceIn(18, maxGridDim)
        val rows = (ceil(heightMm / cellMm).toInt() + padCells * 2 + 2).coerceIn(18, maxGridDim)

        val mask = ByteArray(cols * rows)

        fun stampMm(x: Float, y: Float) {
            val gx = ((x - originX) / cellMm).roundToInt()
            val gy = ((y - originY) / cellMm).roundToInt()
            if (gx in 2 until (cols - 2) && gy in 2 until (rows - 2)) {
                mask[gy * cols + gx] = 1
            }
        }

        for (oIdx in 0 until objects.size) {
            val obj = objects[oIdx]
            if (!obj.visible) continue
            if (!useAllVisible && obj.id !in selectedObjectIds) continue
            val stitches = obj.cachedStitches
            if (stitches.isEmpty()) continue

            var prevX = 0f
            var prevY = 0f
            var hasPrev = false

            for (i in 0 until stitches.size) {
                val st = stitches[i]
                if (st.kind != StitchKind.NORMAL) {
                    hasPrev = false
                    continue
                }
                if (hasClip && (st.x < clipL || st.x > clipR || st.y < clipT || st.y > clipB)) {
                    hasPrev = false
                    continue
                }
                stampMm(st.x, st.y)
                if (hasPrev) {
                    val dx = st.x - prevX
                    val dy = st.y - prevY
                    val dist = hypot(dx, dy)
                    if (dist > cellMm * 0.40f && dist <= 10.0f) {
                        val steps = ceil(dist / (cellMm * 0.40f)).toInt().coerceIn(1, 48)
                        for (s in 1 until steps) {
                            val t = s.toFloat() / steps.toFloat()
                            stampMm(prevX + dx * t, prevY + dy * t)
                        }
                    }
                }
                prevX = st.x
                prevY = st.y
                hasPrev = true
            }
        }

        // إغلاق الفجوات الدقيقة داخل الغرز بدون نفخ الحواف الخارجية (Closing: dilate ثم erode)
        var cur = erodeMask(dilateMask(mask, cols, rows, 1), cols, rows, 1)
        // ملء الثقوب الداخلية الصغيرة الناتجة عن تباعد الغرز حتى لا تظهر حلقات عشوائية
        cur = fillSmallInteriorHoles(cur, cols, rows, cellMm, minOpenHoleAreaMm2 = 42.0f)

        if (inwardInsetMm > 0.25f) {
            val erodeCells = (inwardInsetMm / cellMm).roundToInt().coerceIn(1, 14)
            val eroded = erodeMask(cur, cols, rows, erodeCells)
            if (eroded.any { it.toInt() != 0 }) {
                cur = eroded
            }
        }

        // تفريغ حلقتين على الحدود لضمان إغلاق كل مسار بشكل رياضي سليم
        for (x in 0 until cols) {
            cur[x] = 0
            cur[cols + x] = 0
            cur[(rows - 1) * cols + x] = 0
            cur[(rows - 2) * cols + x] = 0
        }
        for (y in 0 until rows) {
            cur[y * cols] = 0
            cur[y * cols + 1] = 0
            cur[y * cols + (cols - 1)] = 0
            cur[y * cols + (cols - 2)] = 0
        }

        // حقل جاوسي 3x3 متوازن لتنعيم حواف المحيط مع إبقائها ملاصقة تماماً لحواف الرسمة
        val field = FloatArray(cols * rows)
        for (y in 1 until rows - 1) {
            val rowOff = y * cols
            val rUp = (y - 1) * cols
            val rDn = (y + 1) * cols
            for (x in 1 until cols - 1) {
                val sum =
                    cur[rUp + x - 1].toInt() + 2 * cur[rUp + x].toInt() + cur[rUp + x + 1].toInt() +
                        2 * cur[rowOff + x - 1].toInt() + 4 * cur[rowOff + x].toInt() + 2 * cur[rowOff + x + 1].toInt() +
                        cur[rDn + x - 1].toInt() + 2 * cur[rDn + x].toInt() + cur[rDn + x + 1].toInt()
                field[rowOff + x] = sum / 16.0f
            }
        }

        // مستوى 0.32 يحافظ على اتصال الفروع الرقيقة المائلة ويلتف ملاصقاً لحافة الرسمة (~0.7 مم)
        val iso = if (inwardInsetMm > 0.25f) 0.48f else 0.32f
        val loops = traceMarchingSquaresLoops(field, cols, rows, originX, originY, cellMm, iso = iso)
        if (loops.isEmpty()) {
            return SilhouetteResult(emptyList())
        }

        val simpEps = (cellMm * 0.25f).coerceIn(0.15f, 0.45f)
        val smoothed = ArrayList<List<PointMm>>(loops.size)
        for (rawLoop in loops) {
            val perim = closedLoopPerimeter(rawLoop)
            if (rawLoop.size < 5 || perim < 6.0f) continue
            val simp = simplifyClosedLoop(rawLoop, epsilonMm = simpEps)
            val smooth = chaikinSmoothClosedLoop(simp, passes = 2)
            if (smooth.size >= 4) {
                smoothed.add(smooth)
            }
        }
        smoothed.sortByDescending { closedLoopPerimeter(it) }
        val capped = if (smoothed.size > 32) smoothed.subList(0, 32) else smoothed
        return SilhouetteResult(capped)
    }

    private fun fillSmallInteriorHoles(
        src: ByteArray,
        cols: Int,
        rows: Int,
        cellMm: Float,
        minOpenHoleAreaMm2: Float
    ): ByteArray {
        val out = src.copyOf()
        val total = cols * rows
        val visited = BooleanArray(total)
        val queue = IntArray(total)

        // 1. غمر الخلفية الخارجية من الحواف (4-connected)
        var head = 0
        var tail = 0
        if (out[0].toInt() == 0) {
            visited[0] = true
            queue[tail++] = 0
        }
        while (head < tail) {
            val idx = queue[head++]
            val x = idx % cols
            val y = idx / cols
            if (x > 0) {
                val n = idx - 1
                if (!visited[n] && out[n].toInt() == 0) {
                    visited[n] = true
                    queue[tail++] = n
                }
            }
            if (x + 1 < cols) {
                val n = idx + 1
                if (!visited[n] && out[n].toInt() == 0) {
                    visited[n] = true
                    queue[tail++] = n
                }
            }
            if (y > 0) {
                val n = idx - cols
                if (!visited[n] && out[n].toInt() == 0) {
                    visited[n] = true
                    queue[tail++] = n
                }
            }
            if (y + 1 < rows) {
                val n = idx + cols
                if (!visited[n] && out[n].toInt() == 0) {
                    visited[n] = true
                    queue[tail++] = n
                }
            }
        }

        // 2. أي فجوة داخلية مساحتها صغيرة أو شق ضيق تُملأ لتجنب الخطوط العشوائية داخل الزخرفة
        val cellAreaMm2 = cellMm * cellMm
        val comp = IntArray(total)
        for (start in 0 until total) {
            if (visited[start] || out[start].toInt() != 0) continue
            var cHead = 0
            var cTail = 0
            visited[start] = true
            comp[cTail++] = start
            var hasCoreCell = false

            while (cHead < cTail) {
                val idx = comp[cHead++]
                val x = idx % cols
                val y = idx / cols
                if (x in 1 until cols - 1 && y in 1 until rows - 1) {
                    if (out[idx - 1].toInt() == 0 && out[idx + 1].toInt() == 0 &&
                        out[idx - cols].toInt() == 0 && out[idx + cols].toInt() == 0
                    ) {
                        hasCoreCell = true
                    }
                }
                if (x > 0) {
                    val n = idx - 1
                    if (!visited[n] && out[n].toInt() == 0) {
                        visited[n] = true
                        comp[cTail++] = n
                    }
                }
                if (x + 1 < cols) {
                    val n = idx + 1
                    if (!visited[n] && out[n].toInt() == 0) {
                        visited[n] = true
                        comp[cTail++] = n
                    }
                }
                if (y > 0) {
                    val n = idx - cols
                    if (!visited[n] && out[n].toInt() == 0) {
                        visited[n] = true
                        comp[cTail++] = n
                    }
                }
                if (y + 1 < rows) {
                    val n = idx + cols
                    if (!visited[n] && out[n].toInt() == 0) {
                        visited[n] = true
                        comp[cTail++] = n
                    }
                }
            }

            val areaMm2 = cTail * cellAreaMm2
            if (!hasCoreCell || areaMm2 < minOpenHoleAreaMm2) {
                for (k in 0 until cTail) {
                    out[comp[k]] = 1
                }
            }
        }
        return out
    }

    private fun dilateMask(src: ByteArray, cols: Int, rows: Int, radiusCells: Int): ByteArray {
        val out = ByteArray(src.size)
        val r2 = radiusCells * radiusCells + 1
        for (y in 1 until rows - 1) {
            for (x in 1 until cols - 1) {
                if (src[y * cols + x].toInt() == 0) continue
                val y0 = (y - radiusCells).coerceAtLeast(1)
                val y1 = (y + radiusCells).coerceAtMost(rows - 2)
                val x0 = (x - radiusCells).coerceAtLeast(1)
                val x1 = (x + radiusCells).coerceAtMost(cols - 2)
                for (ny in y0..y1) {
                    val dy = ny - y
                    val nOff = ny * cols
                    for (nx in x0..x1) {
                        val dx = nx - x
                        if (dx * dx + dy * dy <= r2) {
                            out[nOff + nx] = 1
                        }
                    }
                }
            }
        }
        return out
    }

    private fun erodeMask(src: ByteArray, cols: Int, rows: Int, radiusCells: Int): ByteArray {
        val out = ByteArray(src.size)
        val r2 = radiusCells * radiusCells + 1
        for (y in radiusCells until rows - radiusCells) {
            for (x in radiusCells until cols - radiusCells) {
                if (src[y * cols + x].toInt() == 0) continue
                var keep = true
                loop@ for (dy in -radiusCells..radiusCells) {
                    val nOff = (y + dy) * cols
                    for (dx in -radiusCells..radiusCells) {
                        if (dx * dx + dy * dy <= r2 && src[nOff + x + dx].toInt() == 0) {
                            keep = false
                            break@loop
                        }
                    }
                }
                if (keep) out[y * cols + x] = 1
            }
        }
        return out
    }

    private fun traceMarchingSquaresLoops(
        field: FloatArray,
        cols: Int,
        rows: Int,
        originX: Float,
        originY: Float,
        cellMm: Float,
        iso: Float
    ): List<List<PointMm>> {
        val adj = HashMap<Int, IntArray>(512)
        val edgePts = HashMap<Int, PointMm>(512)

        fun hKey(gx: Int, gy: Int): Int = (gy * cols + gx) * 2
        fun vKey(gx: Int, gy: Int): Int = (gy * cols + gx) * 2 + 1

        fun interp(vA: Float, vB: Float): Float {
            val denom = vB - vA
            return if (abs(denom) < 1e-5f) 0.5f else ((iso - vA) / denom).coerceIn(0.02f, 0.98f)
        }

        fun ensureHPoint(gx: Int, gy: Int, vL: Float, vR: Float): Int {
            val key = hKey(gx, gy)
            if (!edgePts.containsKey(key)) {
                val t = interp(vL, vR)
                edgePts[key] = PointMm(originX + (gx + t) * cellMm, originY + gy * cellMm)
            }
            return key
        }

        fun ensureVPoint(gx: Int, gy: Int, vT: Float, vB: Float): Int {
            val key = vKey(gx, gy)
            if (!edgePts.containsKey(key)) {
                val t = interp(vT, vB)
                edgePts[key] = PointMm(originX + gx * cellMm, originY + (gy + t) * cellMm)
            }
            return key
        }

        fun linkEdge(k1: Int, k2: Int) {
            if (k1 == k2) return
            fun addAdj(u: Int, v: Int) {
                val existing = adj[u]
                if (existing == null) {
                    adj[u] = intArrayOf(v, -1)
                } else if (existing[1] == -1 && existing[0] != v) {
                    existing[1] = v
                }
            }
            addAdj(k1, k2)
            addAdj(k2, k1)
        }

        for (y in 0 until rows - 1) {
            val row0 = y * cols
            val row1 = (y + 1) * cols
            for (x in 0 until cols - 1) {
                val v0 = field[row0 + x]       // TL
                val v1 = field[row0 + x + 1]   // TR
                val v2 = field[row1 + x + 1]   // BR
                val v3 = field[row1 + x]       // BL

                val mask = (if (v0 >= iso) 8 else 0) or
                    (if (v1 >= iso) 4 else 0) or
                    (if (v2 >= iso) 2 else 0) or
                    (if (v3 >= iso) 1 else 0)

                if (mask == 0 || mask == 15) continue

                val top by lazy(LazyThreadSafetyMode.NONE) { ensureHPoint(x, y, v0, v1) }
                val right by lazy(LazyThreadSafetyMode.NONE) { ensureVPoint(x + 1, y, v1, v2) }
                val bottom by lazy(LazyThreadSafetyMode.NONE) { ensureHPoint(x, y + 1, v3, v2) }
                val left by lazy(LazyThreadSafetyMode.NONE) { ensureVPoint(x, y, v0, v3) }

                when (mask) {
                    1, 14 -> linkEdge(left, bottom)
                    2, 13 -> linkEdge(bottom, right)
                    3, 12 -> linkEdge(left, right)
                    4, 11 -> linkEdge(top, right)
                    5 -> {
                        val center = (v0 + v1 + v2 + v3) * 0.25f
                        if (center >= iso) {
                            linkEdge(top, left)
                            linkEdge(bottom, right)
                        } else {
                            linkEdge(top, right)
                            linkEdge(left, bottom)
                        }
                    }
                    6, 9 -> linkEdge(top, bottom)
                    7, 8 -> linkEdge(top, left)
                    10 -> {
                        val center = (v0 + v1 + v2 + v3) * 0.25f
                        if (center >= iso) {
                            linkEdge(top, right)
                            linkEdge(left, bottom)
                        } else {
                            linkEdge(top, left)
                            linkEdge(bottom, right)
                        }
                    }
                }
            }
        }

        val visited = HashSet<Int>(edgePts.size)
        val loops = ArrayList<List<PointMm>>()

        for (startKey in adj.keys) {
            if (!visited.add(startKey)) continue
            val loop = ArrayList<PointMm>(64)
            edgePts[startKey]?.let { loop.add(it) }

            var prev = -1
            var curr = startKey
            var guard = 0
            val maxSteps = edgePts.size + 4

            while (guard++ < maxSteps) {
                val nbrs = adj[curr] ?: break
                val next = when {
                    nbrs[0] != -1 && nbrs[0] != prev -> nbrs[0]
                    nbrs[1] != -1 && nbrs[1] != prev -> nbrs[1]
                    else -> -1
                }
                if (next == -1 || next == startKey) break
                if (!visited.add(next)) break
                edgePts[next]?.let { loop.add(it) }
                prev = curr
                curr = next
            }

            if (loop.size >= 4) {
                loop.add(loop.first())
                loops.add(loop)
            }
        }
        return loops
    }

    private fun closedLoopPerimeter(loop: List<PointMm>): Float {
        if (loop.size < 2) return 0f
        var p = 0f
        for (i in 0 until loop.size - 1) {
            p += hypot(loop[i + 1].x - loop[i].x, loop[i + 1].y - loop[i].y)
        }
        return p
    }

    private fun simplifyClosedLoop(loop: List<PointMm>, epsilonMm: Float): List<PointMm> {
        if (loop.size <= 6) return loop
        val open = if (loop.first() == loop.last()) loop.dropLast(1) else loop
        if (open.size <= 5) return loop
        val mid = open.size / 2
        val part1 = rdpOpen(open.subList(0, mid + 1), epsilonMm)
        val part2 = rdpOpen(open.subList(mid, open.size) + open.first(), epsilonMm)
        val merged = ArrayList<PointMm>(part1.size + part2.size)
        merged.addAll(part1.dropLast(1))
        merged.addAll(part2)
        if (merged.isNotEmpty() && merged.first() != merged.last()) {
            merged.add(merged.first())
        }
        return merged
    }

    private fun rdpOpen(pts: List<PointMm>, eps: Float): List<PointMm> {
        if (pts.size <= 2) return pts
        val a = pts.first()
        val b = pts.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        var maxDist = -1f
        var maxIdx = -1
        for (i in 1 until pts.size - 1) {
            val p = pts[i]
            val d = if (len < 1e-5f) {
                hypot(p.x - a.x, p.y - a.y)
            } else {
                abs(dx * (p.y - a.y) - dy * (p.x - a.x)) / len
            }
            if (d > maxDist) {
                maxDist = d
                maxIdx = i
            }
        }
        return if (maxDist > eps && maxIdx > 0) {
            val left = rdpOpen(pts.subList(0, maxIdx + 1), eps)
            val right = rdpOpen(pts.subList(maxIdx, pts.size), eps)
            left.dropLast(1) + right
        } else {
            listOf(a, b)
        }
    }

    private fun chaikinSmoothClosedLoop(loop: List<PointMm>, passes: Int): List<PointMm> {
        var open = if (loop.size > 1 && loop.first() == loop.last()) loop.dropLast(1) else loop
        if (open.size < 3) return loop
        repeat(passes) {
            val next = ArrayList<PointMm>(open.size * 2)
            for (i in open.indices) {
                val p0 = open[i]
                val p1 = open[(i + 1) % open.size]
                next.add(PointMm(p0.x * 0.75f + p1.x * 0.25f, p0.y * 0.75f + p1.y * 0.25f))
                next.add(PointMm(p0.x * 0.25f + p1.x * 0.75f, p0.y * 0.25f + p1.y * 0.75f))
            }
            open = next
        }
        return open + open.first()
    }

    private data class ClampedInnerBox(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val insetMm: Float
    )

    private fun computeClampedInnerRect(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        customInsetMm: Float?,
        minInnerSpanMm: Float
    ): ClampedInnerBox {
        val widthMm = (maxX - minX).coerceAtLeast(0f)
        val heightMm = (maxY - minY).coerceAtLeast(0f)
        val shortestSide = min(widthMm, heightMm)

        // إزاحة تلقائية للداخل لو لم يتم تمرير قيمة محددة بالمليمتر
        val desiredInset = if (customInsetMm != null && customInsetMm > 0f) {
            customInsetMm
        } else {
            (shortestSide * 0.08f).coerceIn(2.0f, 25.0f)
        }

        val maxInsetX = ((widthMm - minInnerSpanMm) * 0.5f).coerceAtLeast(0f)
        val maxInsetY = ((heightMm - minInnerSpanMm) * 0.5f).coerceAtLeast(0f)
        val finalInset = min(desiredInset, min(maxInsetX, maxInsetY)).coerceAtLeast(0f)

        return if (minX + finalInset <= maxX - finalInset &&
            minY + finalInset <= maxY - finalInset
        ) {
            ClampedInnerBox(
                left = minX + finalInset,
                top = minY + finalInset,
                right = maxX - finalInset,
                bottom = maxY - finalInset,
                insetMm = finalInset
            )
        } else {
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val halfX = min(minInnerSpanMm * 0.5f, widthMm * 0.5f)
            val halfY = min(minInnerSpanMm * 0.5f, heightMm * 0.5f)
            ClampedInnerBox(
                left = cx - halfX,
                top = cy - halfY,
                right = cx + halfX,
                bottom = cy + halfY,
                insetMm = finalInset
            )
        }
    }

    /**
     * Filters out interior nested hole loops that lie inside a larger outer contour loop,
     * returning clean outer perimeter boundaries only.
     */
    fun extractOuterBoundaryLoops(loops: List<List<PointMm>>): List<List<PointMm>> {
        val valid = loops.map { loop ->
            if (loop.size > 1 && loop.first() == loop.last()) loop.dropLast(1) else loop
        }.filter { it.size >= 3 }
        if (valid.size <= 1) return valid

        val sorted = valid.sortedByDescending { closedLoopPerimeter(it) }
        val outerOnly = ArrayList<List<PointMm>>(sorted.size)
        for (candidate in sorted) {
            val probe = candidate[candidate.size / 2]
            val isInteriorHole = outerOnly.any { larger ->
                isPointInPolygon(probe.x, probe.y, larger)
            }
            if (!isInteriorHole) {
                outerOnly.add(candidate)
            }
        }
        return if (outerOnly.isNotEmpty()) outerOnly else listOf(sorted.first())
    }
}
