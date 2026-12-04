package com.example

import com.example.data.DesignSerializer
import com.example.engine.DstCodec
import com.example.engine.SampleDesigns
import com.example.engine.StitchEngine
import com.example.model.EmbroideryObject
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.StitchParams
import com.example.model.StitchType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StitchEngineAndDstTest {

    @Test
    fun sampleCrestGeneratesStitchesAndRoundTripsJson() {
        val doc = SampleDesigns.createWilcomCrestDesign()
        assertTrue("Sample crest should have stitches", doc.totalStitches > 500)
        assertTrue("Sample crest should have color stops", doc.colorStops >= 3)

        val json = DesignSerializer.toJson(doc)
        val restored = DesignSerializer.fromJson(json)
        assertEquals(doc.name, restored.name)
        assertEquals(doc.objects.size, restored.objects.size)
        assertEquals(doc.totalStitches, restored.totalStitches)
    }

    @Test
    fun dstEncodeDecodePreservesHeaderAndCoordinates() {
        val rect = StitchEngine.createRectangle(-15f, -10f, 15f, 10f)
        val obj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "test_rect",
                name = "Test Tatami",
                toolLabel = "Rectangle",
                colorIndex = 2,
                geometry = ObjectGeometry.ClosedShape(rect),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 0.5f)
            )
        )
        assertTrue(obj.cachedStitches.isNotEmpty())

        val dstBytes = DstCodec.encodeDst("TestDesign", obj.cachedStitches, colorStops = 1)
        assertTrue("DST must include 512-byte header + stitch records", dstBytes.size > 515)
        assertEquals("Header LA prefix", "LA:", String(dstBytes, 0, 3, Charsets.US_ASCII))
        assertEquals(0xF3, dstBytes.last().toInt() and 0xFF)

        val decodedBlocks = DstCodec.decodeDst(dstBytes)
        assertTrue("Decoded DST should contain stitch block", decodedBlocks.isNotEmpty())
        assertTrue("Decoded DST block should contain stitches", decodedBlocks.first().size > 20)
    }

    @Test
    fun inputAColumnGeneratesZigzagStitches() {
        val railA = listOf(PointMm(-10f, -10f), PointMm(10f, -10f))
        val railB = listOf(PointMm(-10f, -4f), PointMm(10f, -4f))
        val obj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "col_a",
                name = "Column A",
                toolLabel = "Input A",
                colorIndex = 0,
                geometry = ObjectGeometry.ColumnPairs(railA, railB),
                params = StitchParams(stitchType = StitchType.SATIN, stitchSpacingMm = 0.4f)
            )
        )
        assertTrue("Input A should generate > 40 stitches", obj.cachedStitches.size > 40)
    }

    @Test
    fun thinDensityReducesStitchCountSignificantly() {
        val doc = SampleDesigns.createWilcomCrestDesign()
        val before = doc.totalStitches
        val thinnedObjs = doc.objects.map {
            StitchEngine.thinObjectDensity(it, reductionPercent = 35f, minStitchMm = 0.6f, stripUnderlayIfAggressive = true)
        }
        val after = thinnedObjs.sumOf { it.stitchCount }
        assertTrue("Thinned stitch count ($after) should be strictly less than before ($before)", after < before)
    }

    @Test
    fun splitDesignPreservesOriginalStartAndEndPoints() {
        val doc = SampleDesigns.createWilcomCrestDesign()
        val originalStart = doc.effectiveStartPoint!!
        val originalEnd = doc.effectiveEndPoint!!

        val (part1, part2) = StitchEngine.splitDesignPreservingStartEnd(
            doc = doc,
            verticalSplit = true,
            splitAtCenter = true,
            arabicUi = true
        )
        assertTrue("Part 1 should have objects", part1.objects.isNotEmpty())
        assertTrue("Part 2 should have objects", part2.objects.isNotEmpty())
        assertEquals(originalStart.x, part1.effectiveStartPoint!!.x, 0.01f)
        assertEquals(originalStart.y, part1.effectiveStartPoint!!.y, 0.01f)
        assertEquals(originalEnd.x, part2.effectiveEndPoint!!.x, 0.01f)
        assertEquals(originalEnd.y, part2.effectiveEndPoint!!.y, 0.01f)
    }

    @Test
    fun applyStartEndAtLastStitchAnchorsBothToLastStitch() {
        val doc = SampleDesigns.createWilcomCrestDesign()
        val last = doc.objects.last().cachedStitches.last()
        val updated = StitchEngine.applyStartEndAtLastStitch(doc)
        assertEquals(com.example.model.StartEndMode.AT_LAST_STITCH, updated.startEndMode)
        assertEquals(last.x, updated.startAnchor!!.x, 0.01f)
        assertEquals(last.y, updated.startAnchor!!.y, 0.01f)
        assertEquals(last.x, updated.endAnchor!!.x, 0.01f)
        assertEquals(last.y, updated.endAnchor!!.y, 0.01f)

        val machineStitches = updated.buildMachineStitches()
        assertEquals(last.x, machineStitches.first().x, 0.01f)
        assertEquals(last.y, machineStitches.first().y, 0.01f)
        assertEquals(last.x, machineStitches.last().x, 0.01f)
        assertEquals(last.y, machineStitches.last().y, 0.01f)
    }

    @Test
    fun fastTranslationShiftsGeometryAndStitchesEqually() {
        val rect = StitchEngine.createRectangle(-10f, -10f, 10f, 10f)
        val obj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "fast_move",
                name = "Move Test",
                toolLabel = "Rect",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(rect),
                params = StitchParams(stitchType = StitchType.TATAMI)
            )
        )
        val moved = StitchEngine.translateObjectFast(obj, 12.5f, -7.5f)
        assertEquals(obj.cachedStitches.size, moved.cachedStitches.size)
        assertEquals(obj.cachedStitches.first().x + 12.5f, moved.cachedStitches.first().x, 0.001f)
        assertEquals(obj.cachedStitches.first().y - 7.5f, moved.cachedStitches.first().y, 0.001f)
    }

    @Test
    fun extractPartInRectIsolatesInteriorPartAndKeepsRemainingClean() {
        val pts = (0..20).map { i -> PointMm(i * 2f, 0f) }
        val obj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "line_obj",
                name = "Long Run",
                toolLabel = "Run",
                colorIndex = 0,
                geometry = ObjectGeometry.RawStitchBlock(pts),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val rect = com.example.model.RectMm(10f, -5f, 22f, 5f)
        val result = StitchEngine.extractPartInRect(obj, rect, "Isolated")
        assertTrue("extractPartInRect should isolate middle stitches", result != null)
        assertTrue("Isolated part should have stitches inside rect", result!!.isolatedPart.stitchCount >= 5)
        assertEquals("Should preserve left and right remaining segments cleanly", 2, result.remainingObjects.size)
    }

    @Test
    fun decodeDstPartsAndBreakApartSeparateJumpMotifs() {
        val leftPts = listOf(PointMm(-20f, 0f), PointMm(-18f, 0f), PointMm(-16f, 0f))
        val rightPts = listOf(PointMm(20f, 0f), PointMm(22f, 0f), PointMm(24f, 0f))
        val stitches = leftPts.map { com.example.model.StitchPoint(it.x, it.y, com.example.model.StitchKind.NORMAL, 0) } +
            listOf(com.example.model.StitchPoint(20f, 0f, com.example.model.StitchKind.JUMP, 0)) +
            rightPts.map { com.example.model.StitchPoint(it.x, it.y, com.example.model.StitchKind.NORMAL, 0) }

        val obj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "two_islands",
                name = "Islands",
                toolLabel = "DST",
                colorIndex = 0,
                geometry = ObjectGeometry.RawStitchBlock(leftPts + rightPts),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val broken = StitchEngine.splitObjectIntoJumpParts(obj, jumpGapMm = 10f, arabicUi = true)
        assertEquals("Should split across 36mm gap into 2 selectable parts", 2, broken.size)

        val dstBytes = DstCodec.encodeDst("TwoParts", stitches, colorStops = 1)
        val dstParts = DstCodec.decodeDstParts(dstBytes, jumpSplitThresholdMm = 5f)
        assertEquals("DST decoder should detect 2 jump-separated motifs", 2, dstParts.size)
    }

    @Test
    fun deletingOrMovingLastObjectKeepsStartAndEndAtNewLastStitch() {
        val initial = StitchEngine.applyStartEndAtLastStitch(SampleDesigns.createWilcomCrestDesign())
        assertEquals(com.example.model.StartEndMode.AT_LAST_STITCH, initial.startEndMode)

        // Delete the final object and sync anchors
        val afterDelete = StitchEngine.syncStartEndAnchors(
            initial.copy(objects = initial.objects.dropLast(1))
        )
        val newLastAfterDelete = afterDelete.objects.last().cachedStitches.last()
        assertEquals(newLastAfterDelete.x, afterDelete.effectiveStartPoint!!.x, 0.01f)
        assertEquals(newLastAfterDelete.y, afterDelete.effectiveStartPoint!!.y, 0.01f)
        assertEquals(newLastAfterDelete.x, afterDelete.effectiveEndPoint!!.x, 0.01f)
        assertEquals(newLastAfterDelete.y, afterDelete.effectiveEndPoint!!.y, 0.01f)

        val machineAfterDelete = afterDelete.buildMachineStitches()
        assertEquals(newLastAfterDelete.x, machineAfterDelete.first().x, 0.01f)
        assertEquals(newLastAfterDelete.y, machineAfterDelete.first().y, 0.01f)
        assertEquals(newLastAfterDelete.x, machineAfterDelete.last().x, 0.01f)
        assertEquals(newLastAfterDelete.y, machineAfterDelete.last().y, 0.01f)

        // Move the final object and sync anchors
        val lastIdx = afterDelete.objects.lastIndex
        val movedLastObj = StitchEngine.translateObjectFast(afterDelete.objects[lastIdx], 15f, -8f)
        val afterMove = StitchEngine.syncStartEndAnchors(
            afterDelete.copy(objects = afterDelete.objects.toMutableList().apply { set(lastIdx, movedLastObj) })
        )
        val newLastAfterMove = afterMove.objects.last().cachedStitches.last()
        assertEquals(newLastAfterMove.x, afterMove.effectiveStartPoint!!.x, 0.01f)
        assertEquals(newLastAfterMove.y, afterMove.effectiveStartPoint!!.y, 0.01f)
        assertEquals(newLastAfterMove.x, afterMove.effectiveEndPoint!!.x, 0.01f)
        assertEquals(newLastAfterMove.y, afterMove.effectiveEndPoint!!.y, 0.01f)
    }

    @Test
    fun resizeDesignScalesWidthAndHeightIndependentlyAndCenters() {
        val doc = SampleDesigns.createWilcomCrestDesign()
        val before = doc.bounds
        val resized = StitchEngine.resizeDesignObjects(
            doc = doc,
            targetIds = emptySet(),
            sx = 0.5f,
            sy = 1.5f,
            centerAtOrigin = true
        )
        val after = resized.bounds
        assertEquals(before.width * 0.5f, after.width, 3.0f)
        assertEquals(before.height * 1.5f, after.height, 3.0f)
        assertEquals(0f, after.centerX, 0.5f)
        assertEquals(0f, after.centerY, 0.5f)
    }

    @Test
    fun colorMergeSplitDeleteAndSingleColorThinWorkCleanly() {
        val doc = SampleDesigns.createWilcomCrestDesign()
        val distinctColors = doc.objects.map { it.colorIndex }.distinct()
        assertTrue("Sample crest needs >= 2 distinct colors", distinctColors.size >= 2)
        val c1 = distinctColors[0]
        val c2 = distinctColors[1]

        // Thin only color c1 and verify c2 stitch count stays identical
        val c2Before = doc.objects.filter { it.colorIndex == c2 }.sumOf { it.stitchCount }
        val c1Before = doc.objects.filter { it.colorIndex == c1 }.sumOf { it.stitchCount }
        val thinnedOnlyC1 = doc.copy(
            objects = doc.objects.map { obj ->
                if (obj.colorIndex == c1) {
                    StitchEngine.thinObjectDensity(obj, reductionPercent = 40f, minStitchMm = 0.6f, stripUnderlayIfAggressive = true)
                } else obj
            }
        )
        val c2After = thinnedOnlyC1.objects.filter { it.colorIndex == c2 }.sumOf { it.stitchCount }
        val c1After = thinnedOnlyC1.objects.filter { it.colorIndex == c1 }.sumOf { it.stitchCount }
        assertEquals(c2Before, c2After)
        assertTrue("Target color $c1 should have fewer stitches ($c1After < $c1Before)", c1After < c1Before)

        // Merge c1 and c2 into c1
        val merged = StitchEngine.mergeColorsInDoc(doc, setOf(c1, c2), targetColorIndex = c1)
        assertTrue("Color $c2 should be merged into $c1", merged.objects.none { it.colorIndex == c2 })

        // Delete color c1 while keeping Start/End synced
        val anchored = StitchEngine.applyStartEndAtLastStitch(doc)
        val deleted = StitchEngine.deleteColorInDoc(anchored, c1)
        assertTrue("Deleted color $c1 should have 0 objects left", deleted.objects.none { it.colorIndex == c1 })
        val expectedLast = deleted.objects.last().cachedStitches.last()
        assertEquals(expectedLast.x, deleted.effectiveEndPoint!!.x, 0.01f)
        assertEquals(expectedLast.y, deleted.effectiveEndPoint!!.y, 0.01f)

        // Split a multi-island object of one color into distinct colors
        val p1 = listOf(PointMm(-15f, 0f), PointMm(-12f, 0f), PointMm(-10f, 0f))
        val p2 = listOf(PointMm(15f, 0f), PointMm(18f, 0f), PointMm(20f, 0f))
        val twoIslandObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "split_col_test",
                name = "Two Islands",
                toolLabel = "DST",
                colorIndex = 4,
                geometry = ObjectGeometry.RawStitchBlock(p1 + p2),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val singleColorDoc = doc.copy(objects = listOf(twoIslandObj))
        val splitColorsDoc = StitchEngine.splitColorInDoc(singleColorDoc, colorIndex = 4, arabicUi = true)
        assertTrue("Splitting multi-island color should create >= 2 color stops", splitColorsDoc.colorStops >= 2)
    }

    @Test
    fun mergeTwoDesignsCombinesStitchesKeepsDistinctColorsAndCenters() {
        val d1 = SampleDesigns.createWilcomCrestDesign()
        val d2 = SampleDesigns.createFloralMotifTemplate()
        val combined = StitchEngine.mergeDesigns(
            baseDoc = d1,
            otherDoc = d2,
            placement = StitchEngine.MergePlacement.SIDE_BY_SIDE_HORIZONTAL,
            keepSeparateColors = true
        )
        assertEquals(d1.totalStitches + d2.totalStitches, combined.totalStitches)
        assertTrue(
            "Combined distinct colors (${combined.colorStops}) should be >= base (${d1.colorStops})",
            combined.colorStops >= d1.colorStops
        )
        val b = combined.bounds
        assertEquals(0f, b.centerX, 0.5f)
        assertEquals(0f, b.centerY, 0.5f)
    }
}
