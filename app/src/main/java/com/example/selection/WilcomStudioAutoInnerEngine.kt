package com.example.selection

import android.graphics.PointF
import android.graphics.RectF
import com.example.engine.StitchEngine
import com.example.model.EmbroideryObject
import com.example.model.PointMm
import com.example.model.RectMm
import com.example.model.StitchKind
import kotlin.math.max
import kotlin.math.min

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
 * نتيجة التحديد الداخلي التلقائي لبيانات التصميم الكاملة مع معاينة سريعة للرسم.
 */
data class DesignAutoInnerSelection(
    val outerBoundsMm: RectMm,
    val innerBoundsMm: RectMm,
    val innerPathMm: List<PointMm>,
    val insetMm: Float,
    val customInsetMm: Float?,
    val outerStitchCount: Int,
    val selectedStitchCount: Int,
    val objectSelections: List<ObjectInnerStitchSelection>,
    val selectedPreviewPointsMm: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DesignAutoInnerSelection) return false
        return outerBoundsMm == other.outerBoundsMm &&
            innerBoundsMm == other.innerBoundsMm &&
            innerPathMm == other.innerPathMm &&
            insetMm == other.insetMm &&
            customInsetMm == other.customInsetMm &&
            outerStitchCount == other.outerStitchCount &&
            selectedStitchCount == other.selectedStitchCount &&
            objectSelections == other.objectSelections &&
            selectedPreviewPointsMm.contentEquals(other.selectedPreviewPointsMm)
    }

    override fun hashCode(): Int {
        var result = outerBoundsMm.hashCode()
        result = 31 * result + innerBoundsMm.hashCode()
        result = 31 * result + innerPathMm.hashCode()
        result = 31 * result + insetMm.hashCode()
        result = 31 * result + (customInsetMm?.hashCode() ?: 0)
        result = 31 * result + outerStitchCount
        result = 31 * result + selectedStitchCount
        result = 31 * result + objectSelections.hashCode()
        result = 31 * result + selectedPreviewPointsMm.contentHashCode()
        return result
    }
}

/**
 * محرك التحديد الداخلي التلقائي لبرنامج "ويلكم استديو":
 * بمجرد تحديد الهيكل أو الجزء، يولّد تلقائياً تحديداً داخلياً دقيقاً بالمليمتر
 * ويحدد الغرز الداخلية بسرعة عالية بدون أي نسخ ثقيل أو تعليق على الملفات الكبيرة.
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
     * تنفيذ التحديد الداخلي مباشرة على كائنات التصميم بدون إنشاء قوائم وسطية ثقيلة.
     * يعمل في حلقة سريعة واحدة لحساب الحدود وأخرى لاختيار الغرز الداخلية.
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

        val outerRectMm = RectMm(minX, minY, maxX, maxY)
        val (innerLeft, innerTop, innerRight, innerBottom, finalInset) = computeClampedInnerRect(
            minX = minX,
            minY = minY,
            maxX = maxX,
            maxY = maxY,
            customInsetMm = customInsetMm,
            minInnerSpanMm = minInnerSpanMm
        )
        val innerRectMm = RectMm(innerLeft, innerTop, innerRight, innerBottom)
        val innerPathMm = listOf(
            PointMm(innerLeft, innerTop),
            PointMm(innerRight, innerTop),
            PointMm(innerRight, innerBottom),
            PointMm(innerLeft, innerBottom),
            PointMm(innerLeft, innerTop)
        )

        // Pass 2: تحديد جميع الغرز الداخلية في حلقة واحدة سريعة بمخزن IntArray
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
                if (st.x >= innerLeft && st.x <= innerRight &&
                    st.y >= innerTop && st.y <= innerBottom
                ) {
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
            innerPathMm = innerPathMm,
            insetMm = finalInset,
            customInsetMm = customInsetMm,
            outerStitchCount = outerCount,
            selectedStitchCount = totalSelectedStitches,
            objectSelections = objSelections,
            selectedPreviewPointsMm = finalPreview
        )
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
}
