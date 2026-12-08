package com.example

import com.example.data.DesignSerializer
import com.example.engine.DstCodec
import com.example.engine.SampleDesigns
import com.example.engine.StitchEngine
import com.example.model.EmbroideryObject
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.StitchKind
import com.example.model.StitchParams
import com.example.model.StitchPoint
import com.example.model.StitchType
import com.example.model.ToolMode
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.selection.StudioStitch
import com.example.selection.WilcomStudioAutoInnerEngine
import com.example.ui.WilcomViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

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

    @Test
    fun reorderMachinePathStartsFromTopBottomReverseAndCustomPoint() {
        // Build a bottom-to-top RawStitchBlock + a second bottom piece so initially machine starts at bottom (+40mm)
        val bottomToTopPts = listOf(
            PointMm(0f, 40f),
            PointMm(0f, 20f),
            PointMm(0f, 0f),
            PointMm(0f, -25f),
            PointMm(0f, -45f)
        )
        val bottomObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "bot_line",
                name = "Bottom Island",
                toolLabel = "DST",
                colorIndex = 2,
                geometry = ObjectGeometry.RawStitchBlock(listOf(PointMm(20f, 45f), PointMm(20f, 30f))),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val verticalObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "vert_line",
                name = "Main Line",
                toolLabel = "DST",
                colorIndex = 4,
                geometry = ObjectGeometry.RawStitchBlock(bottomToTopPts),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val doc = SampleDesigns.createBlankDesign(9).copy(objects = listOf(bottomObj, verticalObj))
        assertTrue("Initially starts near bottom (y > 35)", doc.effectiveStartPoint!!.y > 35f)

        // 1. Reorder to start from TOP (minY = -45f)
        val fromTop = StitchEngine.reorderMachinePath(
            doc = doc,
            direction = com.example.model.MachineStartDirection.TOP_TO_BOTTOM,
            keepColorGrouping = false
        )
        val topStart = fromTop.effectiveStartPoint!!
        assertEquals(-45f, topStart.y, 0.5f)
        assertEquals(fromTop.buildMachineStitches().first().y, -45f, 0.5f)

        // 2. Reorder to start from BOTTOM (maxY = +45f)
        val fromBottom = StitchEngine.reorderMachinePath(
            doc = fromTop,
            direction = com.example.model.MachineStartDirection.BOTTOM_TO_TOP,
            keepColorGrouping = false
        )
        assertTrue("Starting from bottom should begin at y >= 40", fromBottom.effectiveStartPoint!!.y >= 40f)

        // 3. Reverse full sequence
        val reversed = StitchEngine.reorderMachinePath(
            doc = fromTop,
            direction = com.example.model.MachineStartDirection.REVERSE_SEQUENCE
        )
        assertEquals(fromTop.effectiveEndPoint!!.x, reversed.effectiveStartPoint!!.x, 0.5f)
        assertEquals(fromTop.effectiveEndPoint!!.y, reversed.effectiveStartPoint!!.y, 0.5f)

        // 4. Custom start point near (20f, 45f) selects bottomObj first
        val custom = StitchEngine.reorderMachinePath(
            doc = fromTop,
            customStartPoint = PointMm(20f, 45f),
            keepColorGrouping = false
        )
        assertEquals(20f, custom.effectiveStartPoint!!.x, 0.5f)
        assertEquals(45f, custom.effectiveStartPoint!!.y, 0.5f)
    }

    @Test
    fun cleanDeadStitchesAndPhantomTrimsRemovesMicroAndStackedArtifacts() {
        val noisyStitches = listOf(
            com.example.model.StitchPoint(0f, 0f, com.example.model.StitchKind.TRIM, 0), // leading phantom trim
            com.example.model.StitchPoint(0f, 0f, com.example.model.StitchKind.NORMAL, 0),
            com.example.model.StitchPoint(0f, 0f, com.example.model.StitchKind.NORMAL, 0), // zero-length duplicate
            com.example.model.StitchPoint(0.15f, 0.10f, com.example.model.StitchKind.NORMAL, 0), // dead micro stitch (<0.4mm)
            com.example.model.StitchPoint(4f, 0f, com.example.model.StitchKind.NORMAL, 0),
            com.example.model.StitchPoint(4.2f, 0.1f, com.example.model.StitchKind.TRIM, 0), // stacked phantom trim #1
            com.example.model.StitchPoint(4.3f, 0.1f, com.example.model.StitchKind.JUMP, 0), // phantom short jump (<1.5mm)
            com.example.model.StitchPoint(4.5f, 0.1f, com.example.model.StitchKind.NORMAL, 0),
            com.example.model.StitchPoint(14.5f, 0.1f, com.example.model.StitchKind.JUMP, 0), // real jump (10mm)
            com.example.model.StitchPoint(14.5f, 0.1f, com.example.model.StitchKind.NORMAL, 0),
            com.example.model.StitchPoint(18.5f, 0.1f, com.example.model.StitchKind.NORMAL, 0),
            com.example.model.StitchPoint(18.5f, 0.1f, com.example.model.StitchKind.TRIM, 0) // trailing phantom trim
        )
        val obj = EmbroideryObject(
            id = "noisy_obj",
            name = "Noisy",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(noisyStitches.map { PointMm(it.x, it.y) }),
            params = StitchParams(stitchType = StitchType.RUN),
            cachedStitches = noisyStitches
        )
        val doc = SampleDesigns.createBlankDesign(12).copy(objects = listOf(obj))

        val stats = StitchEngine.cleanDeadStitchesAndPhantomTrims(
            doc = doc,
            removeDeadStitches = true,
            minDeadStitchMm = 0.40f,
            removePhantomTrims = true,
            minJumpTrimMm = 1.50f
        )

        assertTrue("Should remove dead stitches (${stats.removedDeadStitches})", stats.removedDeadStitches >= 2)
        assertTrue("Should remove phantom trims (${stats.removedPhantomTrims})", stats.removedPhantomTrims >= 3)
        val cleaned = stats.doc.objects.first().cachedStitches
        assertEquals(com.example.model.StitchKind.NORMAL, cleaned.first().kind)
        assertEquals(com.example.model.StitchKind.NORMAL, cleaned.last().kind)
        assertTrue(
            "Legitimate 10mm jump should be preserved",
            cleaned.any { it.kind == com.example.model.StitchKind.JUMP }
        )
    }

    @Test
    fun leadInJumpOffsetsStartBy5CmAnd10CmBeforeStitching() {
        val lineObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "lead_line",
                name = "Line",
                toolLabel = "Run",
                colorIndex = 2,
                geometry = ObjectGeometry.OpenShape(listOf(PointMm(0f, 0f), PointMm(10f, 0f))),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val doc = SampleDesigns.createBlankDesign(15).copy(objects = listOf(lineObj))

        // Apply 5 cm (50 mm) from top -> starts at (0, -50) and jumps down 50 mm before stitching
        val with5Cm = StitchEngine.applyLeadInJump(
            doc = doc,
            distanceCm = 5f,
            direction = com.example.model.LeadInJumpDirection.FROM_TOP
        )
        assertEquals(0f, with5Cm.effectiveStartPoint!!.x, 0.01f)
        assertEquals(-50f, with5Cm.effectiveStartPoint!!.y, 0.01f)
        val leadJumps5 = with5Cm.buildLeadInJumpPoints()
        assertTrue("50mm lead-in jump should segment into >= 5 JUMP steps for DST", leadJumps5.size >= 5)
        assertTrue(leadJumps5.all { it.kind == com.example.model.StitchKind.JUMP })

        val machine5 = with5Cm.buildMachineStitches()
        assertEquals(-50f, machine5.first().y, 0.01f)
        assertEquals(0f, machine5.first { it.kind == com.example.model.StitchKind.NORMAL }.y, 0.01f)

        // JSON serialization preserves lead-in jump offset
        val restored = DesignSerializer.fromJson(DesignSerializer.toJson(with5Cm))
        assertEquals(-50f, restored.leadInJumpOffsetMm!!.y, 0.01f)

        // Apply 10 cm (100 mm) from left -> starts at (-100, 0) and jumps right 100 mm before DST stitches
        val with10Cm = StitchEngine.applyLeadInJump(
            doc = doc,
            distanceCm = 10f,
            direction = com.example.model.LeadInJumpDirection.FROM_LEFT
        )
        assertEquals(-100f, with10Cm.effectiveStartPoint!!.x, 0.01f)
        val dstBytes = DstCodec.encodeDst(
            designName = "Lead10Cm",
            stitches = with10Cm.buildMachineStitches(),
            colorStops = with10Cm.colorStops,
            startAtFirstPoint = true
        )
        val decodedParts = DstCodec.decodeDstParts(dstBytes, jumpSplitThresholdMm = 4.5f)
        assertTrue("Decoded DST should contain stitch motif after 10cm lead jump", decodedParts.isNotEmpty())
        assertEquals(100f, decodedParts.first().stitches.first().x, 1.0f)
    }

    @Test
    fun dsbAndEmpEncodeDecodeRoundTripPreservesStitchesAndColors() {
        val doc = SampleDesigns.createWilcomCrestDesign()
        val machineStitches = doc.buildMachineStitches()

        // 1. Barudan (.DSB) 512-byte header + 3-byte sign-magnitude records
        val dsbBytes = DstCodec.encodeDsb(
            designName = doc.name,
            stitches = machineStitches,
            colorStops = doc.colorStops
        )
        assertTrue("DSB should exceed 512-byte header", dsbBytes.size > 515)
        assertTrue("DSB body bit7 marker should match Barudan spec", DstCodec.looksLikeDsbBody(dsbBytes, 512))
        val dsbParts = DstCodec.decodeDsbParts(dsbBytes)
        assertTrue("Decoded DSB should contain multiple parts/colors", dsbParts.size >= 2)
        assertTrue("Decoded DSB should recover stitches", dsbParts.sumOf { it.stitches.size } > 50)

        // 2. Wilcom Studio Package (.EMP) binary container with embedded DST + parametric JSON
        val json = DesignSerializer.toJson(doc)
        val empBytes = DstCodec.encodeEmp(
            designName = doc.name,
            stitches = machineStitches,
            colorStops = doc.colorStops,
            widthMm = doc.bounds.width,
            heightMm = doc.bounds.height,
            designJson = json
        )
        val decodedEmp = DstCodec.decodeEmp(empBytes)
        assertTrue("EMP decode should return ParametricJson", decodedEmp is DstCodec.EmpDecodeResult.ParametricJson)
        val restoredDoc = DesignSerializer.fromJson((decodedEmp as DstCodec.EmpDecodeResult.ParametricJson).json)
        assertEquals(doc.objects.size, restoredDoc.objects.size)
        assertEquals(doc.totalStitches, restoredDoc.totalStitches)
        assertEquals(doc.colorStops, restoredDoc.colorStops)
    }

    @Test
    fun speedOptimizerReducesMachineTimeAndShortStitches() {
        val heavyFill = StitchEngine.regenerate(
            EmbroideryObject(
                id = "heavy_fill",
                name = "Heavy Fill",
                toolLabel = "Complex Fill",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-25f, -20f), PointMm(25f, -20f), PointMm(25f, 20f), PointMm(-25f, 20f))
                ),
                params = StitchParams(
                    stitchType = StitchType.TATAMI,
                    stitchSpacingMm = 0.34f,
                    stitchLengthMm = 3.2f,
                    underlay1 = com.example.model.UnderlayType.TATAMI,
                    underlay2 = com.example.model.UnderlayType.EDGE_RUN
                )
            )
        )
        val doc = SampleDesigns.createBlankDesign(12).copy(objects = listOf(heavyFill))
        val stats = StitchEngine.optimizeDesignForMachineSpeed(
            doc = doc,
            level = StitchEngine.SpeedOptimizeLevel.BALANCED_PROD,
            keepColorsSeparate = true
        )

        assertTrue(
            "Optimizer should reduce estimated machine runtime (${stats.before.estimatedSeconds}s -> ${stats.after.estimatedSeconds}s)",
            stats.after.estimatedSeconds < stats.before.estimatedSeconds
        )
        assertTrue(
            "Optimizer should reduce total stitches (${stats.before.stitches} -> ${stats.after.stitches})",
            stats.after.stitches < stats.before.stitches
        )
        assertTrue("Time saved percentage should be positive", stats.timeSavedPercent > 0)
    }

    @Test
    fun mergeColorsWithTrimPreservesTrimCommandBetweenMergedParts() {
        val part1 = StitchEngine.regenerate(
            EmbroideryObject(
                id = "p1",
                name = "Color 1 Part",
                toolLabel = "Complex Fill",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-30f, -10f), PointMm(-10f, -10f), PointMm(-10f, 10f), PointMm(-30f, 10f))
                ),
                params = StitchParams(stitchType = StitchType.TATAMI)
            )
        )
        val part2 = StitchEngine.regenerate(
            EmbroideryObject(
                id = "p2",
                name = "Color 2 Part",
                toolLabel = "Complex Fill",
                colorIndex = 2,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(10f, -10f), PointMm(30f, -10f), PointMm(30f, 10f), PointMm(10f, 10f))
                ),
                params = StitchParams(stitchType = StitchType.TATAMI)
            )
        )
        val doc = SampleDesigns.createBlankDesign(12).copy(objects = listOf(part1, part2))

        val merged = StitchEngine.mergeColorsInDoc(
            doc = doc,
            sourceColorIndices = setOf(0, 2),
            targetColorIndex = 0,
            insertTrimBetweenParts = true
        )

        assertEquals(1, merged.colorStops)
        assertTrue("Second part must retain trimBeforeEntry after merge", merged.objects[1].trimBeforeEntry)
        val machineStitches = merged.buildMachineStitches()
        assertTrue(
            "Machine stitches must include TRIM command at transition between merged parts",
            machineStitches.any { it.kind == com.example.model.StitchKind.TRIM }
        )

        val dsbBytes = DstCodec.encodeDsb(merged.name, machineStitches, merged.colorStops)
        var hasTrimOpcode = false
        var idx = 512
        while (idx + 2 < dsbBytes.size) {
            val ctrl = dsbBytes[idx].toInt() and 0xFF
            if ((ctrl and 0x1F) == 0x07) {
                hasTrimOpcode = true
                break
            }
            idx += 3
        }
        assertTrue("DSB export should encode Barudan trim opcode 0x07 for merged part boundary", hasTrimOpcode)
    }

    @Test
    fun lockedTopStartOrdersClosedLoopsAndExportsDstDsbFromTop() {
        // Closed RawStitchBlock starting at bottom (+30) going around to top (-30)
        val closedLoopPts = listOf(
            PointMm(0f, 30f),
            PointMm(12f, 15f),
            PointMm(12f, -15f),
            PointMm(0f, -30f),
            PointMm(-12f, -15f),
            PointMm(-12f, 15f),
            PointMm(0f, 30f)
        )
        val loopObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "closed_loop",
                name = "Closed Loop",
                toolLabel = "DST",
                colorIndex = 0,
                geometry = ObjectGeometry.RawStitchBlock(closedLoopPts),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        // ClosedShape Tatami with 180-deg fill angle placed lower
        val rect = StitchEngine.createRectangle(-10f, 10f, 10f, 40f)
        val tatamiObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "tatami_180",
                name = "Tatami",
                toolLabel = "Complex Fill",
                colorIndex = 2,
                geometry = ObjectGeometry.ClosedShape(rect),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchAngleDeg = 180f)
            )
        )
        val initialDoc = SampleDesigns.createBlankDesign(12).copy(objects = listOf(tatamiObj, loopObj))

        val lockedTop = StitchEngine.reorderMachinePath(
            doc = initialDoc,
            direction = com.example.model.MachineStartDirection.TOP_TO_BOTTOM,
            keepColorGrouping = false
        )
        assertEquals(com.example.model.MachineStartDirection.TOP_TO_BOTTOM, lockedTop.lockedStartDirection)
        val minY = lockedTop.bounds.top
        assertEquals(minY, lockedTop.effectiveStartPoint!!.y, 1.0f)

        // Speed optimizer must preserve lockedStartDirection and top starting point
        val optimized = StitchEngine.optimizeDesignForMachineSpeed(
            doc = lockedTop,
            level = StitchEngine.SpeedOptimizeLevel.BALANCED_PROD,
            keepColorsSeparate = true
        ).doc
        assertEquals(com.example.model.MachineStartDirection.TOP_TO_BOTTOM, optimized.lockedStartDirection)
        assertEquals(optimized.bounds.top, optimized.effectiveStartPoint!!.y, 1.5f)

        // JSON round-trip preserves lockedStartDirection and trimOnColorChange
        val restored = DesignSerializer.fromJson(DesignSerializer.toJson(optimized))
        assertEquals(com.example.model.MachineStartDirection.TOP_TO_BOTTOM, restored.lockedStartDirection)
        assertEquals(optimized.trimOnColorChange, restored.trimOnColorChange)

        // DST export with startAtFirstPoint=true must place origin (0,0) at top stitch so +Y extent is 0
        val dstBytes = DstCodec.encodeDst(
            designName = "TopLocked",
            stitches = restored.buildMachineStitches(),
            colorStops = restored.colorStops,
            startAtFirstPoint = true
        )
        val header = String(dstBytes, 0, 512, Charsets.US_ASCII)
        val plusYMatch = Regex("\\+Y:\\s*(\\d+)").find(header)
        assertTrue("DST header must contain +Y field", plusYMatch != null)
        val plusYVal = plusYMatch!!.groupValues[1].toInt()
        assertTrue("Relative +Y above top start must be <= 5 (0.5mm), was $plusYVal", plusYVal <= 5)

        val decodedParts = DstCodec.decodeDstParts(dstBytes, jumpSplitThresholdMm = 5f)
        assertTrue("Decoded DST should contain motif parts", decodedParts.isNotEmpty())
        val firstDecodedStitch = decodedParts.first().stitches.first()
        assertEquals(0f, firstDecodedStitch.x, 0.5f)
        assertEquals(0f, firstDecodedStitch.y, 0.5f)
        assertTrue(
            "Subsequent decoded stitches must progress downward (canvas y >= -0.5)",
            decodedParts.flatMap { it.stitches }.all { it.y >= -0.5f }
        )
    }

    @Test
    fun manualAutoAndCanvasTapTrimManagementWorksAndEncodesDsb() {
        val runPts = (0..12).map { i -> PointMm(i * 2.5f, 0f) }
        val obj1 = StitchEngine.regenerate(
            EmbroideryObject(
                id = "run1",
                name = "Run 1",
                toolLabel = "Run",
                colorIndex = 0,
                geometry = ObjectGeometry.RawStitchBlock(runPts),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val obj2 = StitchEngine.regenerate(
            EmbroideryObject(
                id = "run2",
                name = "Run 2",
                toolLabel = "Run",
                colorIndex = 2,
                geometry = ObjectGeometry.RawStitchBlock(
                    listOf(PointMm(40f, 0f), PointMm(43f, 0f), PointMm(46f, 0f))
                ),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val doc = SampleDesigns.createBlankDesign(12).copy(objects = listOf(obj1, obj2))
        // Default trimOnColorChange=true yields 1 trim at the color change
        assertEquals(1, StitchEngine.countDocumentTrims(doc))

        // 1. Canvas tap ADD_TRIM near middle of obj1 splits it and adds a TRIM cut
        val tapAdd = StitchEngine.applyTrimAtCanvasPoint(
            doc = doc,
            pointMm = PointMm(15f, 0f),
            addMode = true,
            snapRadiusMm = 8f,
            arabicUi = true
        )
        assertTrue("Canvas tap add should split & add trim", tapAdd.foundAndChanged)
        assertTrue("Trim count should increase", tapAdd.stats.trimsAfter > tapAdd.stats.trimsBefore)
        assertEquals(3, tapAdd.stats.doc.objects.size)

        // 2. Canvas tap REMOVE_TRIM at that snapped location removes that trim cleanly
        val tapRemove = StitchEngine.applyTrimAtCanvasPoint(
            doc = tapAdd.stats.doc,
            pointMm = tapAdd.snappedPoint!!,
            addMode = false,
            snapRadiusMm = 8f,
            arabicUi = true
        )
        assertTrue("Canvas tap remove should clear nearby trim", tapRemove.foundAndChanged)
        assertTrue("Trim count should decrease", tapRemove.stats.trimsAfter < tapRemove.stats.trimsBefore)

        // 3. Manual addTrimToObjects across all parts adds TRIM between same-color split segments too
        val allTrimmed = StitchEngine.addTrimToObjects(tapRemove.stats.doc, targetIds = emptySet()).doc
        assertEquals(2, StitchEngine.countDocumentTrims(allTrimmed))

        // 4. Remove all trims & disable color-change trims -> 0 trims and DSB has no 0x07 opcode
        val noTrims = StitchEngine.removeTrimsFromDoc(
            doc = allTrimmed,
            targetIds = emptySet(),
            disableColorChangeTrims = true
        ).doc
        assertEquals(0, StitchEngine.countDocumentTrims(noTrims))
        assertEquals(false, noTrims.trimOnColorChange)
        assertTrue(noTrims.buildMachineStitches().none { it.kind == com.example.model.StitchKind.TRIM })

        val dsbNoTrim = DstCodec.encodeDsb(
            designName = noTrims.name,
            stitches = noTrims.buildMachineStitches(),
            colorStops = noTrims.colorStops,
            trimBeforeColorChange = noTrims.trimOnColorChange
        )
        var found07 = false
        var idx = 512
        while (idx + 2 < dsbNoTrim.size) {
            val ctrl = dsbNoTrim[idx].toInt() and 0xFF
            if ((ctrl and 0x1F) == 0x07) {
                found07 = true
                break
            }
            idx += 3
        }
        assertTrue("DSB should not emit trim opcode 0x07 when color-change trims are disabled", !found07)

        // 5. Auto Trim rules: re-enable color change trims, add trims on jumps > 5mm, remove short trims < 2mm
        val jumpPts = listOf(
            PointMm(0f, 10f), PointMm(2f, 10f), PointMm(4f, 10f),
            PointMm(16f, 10f), PointMm(18f, 10f), PointMm(20f, 10f)
        )
        val jumpObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "jump_obj",
                name = "Jump Object",
                toolLabel = "DST",
                colorIndex = 0,
                geometry = ObjectGeometry.RawStitchBlock(jumpPts),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val shortTrimObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "short_trim_obj",
                name = "Short",
                toolLabel = "DST",
                colorIndex = 0,
                geometry = ObjectGeometry.RawStitchBlock(
                    listOf(PointMm(20.5f, 10f), PointMm(23f, 10f), PointMm(26f, 10f))
                ),
                params = StitchParams(stitchType = StitchType.RUN),
                trimBeforeEntry = true
            )
        )
        val autoInput = noTrims.copy(objects = listOf(jumpObj, shortTrimObj, obj2))
        val autoResult = StitchEngine.applyAutoTrimRules(
            doc = autoInput,
            trimOnColorChange = true,
            addTrimOnJumpsOverMm = 5.0f,
            removeShortTrimsUnderMm = 2.0f,
            arabicUi = true
        )
        assertTrue(autoResult.doc.trimOnColorChange)
        // Jump object (12mm jump > 5mm) got split with trimBeforeEntry=true, while short 0.5mm trimBeforeEntry was removed
        assertTrue(
            "Long >5mm jump should receive TRIM cut",
            autoResult.doc.objects.any { it.trimBeforeEntry }
        )
        assertTrue(
            "Short 0.5mm entry trim should be removed",
            autoResult.doc.objects.firstOrNull { it.id == "short_trim_obj" }?.trimBeforeEntry == false
        )
    }

    @Test
    fun wilcomProQualityPrepToolsWorkEndToEnd() {
        val baseTatami = StitchEngine.regenerate(
            EmbroideryObject(
                id = "base_tatami",
                name = "Base Fill",
                toolLabel = "Fill",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(StitchEngine.createRectangle(-20f, -20f, 20f, 20f)),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 0.45f, pullCompMm = 0.0f)
            )
        )
        val topPatch = StitchEngine.regenerate(
            EmbroideryObject(
                id = "top_patch",
                name = "Top Patch",
                toolLabel = "Fill",
                colorIndex = 2,
                geometry = ObjectGeometry.ClosedShape(StitchEngine.createRectangle(-9f, -9f, 9f, 9f)),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 0.45f, pullCompMm = 0.0f)
            )
        )
        val farRun = StitchEngine.regenerate(
            EmbroideryObject(
                id = "far_run",
                name = "Far Run",
                toolLabel = "Run",
                colorIndex = 0,
                geometry = ObjectGeometry.OpenShape(listOf(PointMm(55f, 0f), PointMm(75f, 0f))),
                params = StitchParams(stitchType = StitchType.RUN, underlay1 = com.example.model.UnderlayType.EDGE_RUN)
            )
        )
        val doc = SampleDesigns.createBlankDesign(12).copy(
            hoopId = "brother_130x180",
            objects = listOf(baseTatami, farRun, topPatch)
        )

        // 1. Closest Join keeps color grouping & reorders smoothly
        val joined = StitchEngine.applyClosestJoin(doc, keepColorGrouping = false)
        assertEquals(3, joined.objects.size)

        // 2. Remove Overlaps trims underlying buried stitches under topPatch
        val overlapStats = StitchEngine.removeOverlapsInDoc(doc, overlapMarginMm = 0.5f)
        assertTrue("Should remove overlapping buried stitches (${overlapStats.removedStitches})", overlapStats.removedStitches > 20)
        assertTrue(overlapStats.doc.objects[0].stitchCount < baseTatami.stitchCount)

        // 3. Tie-In / Tie-Off lock stitches + JSON serialization roundtrip
        val withTie = StitchEngine.applyTieInOutToDoc(doc, enable = true)
        assertEquals(baseTatami.stitchCount + 7, withTie.objects.first().stitchCount)
        val restoredTie = DesignSerializer.fromJson(DesignSerializer.toJson(withTie))
        assertTrue(restoredTie.objects.all { it.params.tieInOut })
        val withoutTie = StitchEngine.applyTieInOutToDoc(restoredTie, enable = false)
        assertEquals(baseTatami.stitchCount, withoutTie.objects.first().stitchCount)

        // 4. Pull Comp +0.35 mm widens fill bounds
        val compDoc = StitchEngine.applyPullCompensationToDoc(doc, pullCompMm = 0.35f)
        assertEquals(0.35f, compDoc.objects.first().params.pullCompMm, 0.001f)
        assertTrue(
            "Pull Comp +0.35mm should widen fill horizontally",
            StitchEngine.boundsOfObject(compDoc.objects.first()).width > StitchEngine.boundsOfObject(baseTatami).width
        )

        // 5. Auto Underlay assigns EDGE_RUN+TATAMI to wide Tatami and NONE to Run
        val autoUnder = StitchEngine.applyAutoUnderlayToDoc(doc, enable = true)
        assertEquals(com.example.model.UnderlayType.EDGE_RUN, autoUnder.objects[0].params.underlay1)
        assertEquals(com.example.model.UnderlayType.TATAMI, autoUnder.objects[0].params.underlay2)
        assertEquals(com.example.model.UnderlayType.NONE, autoUnder.objects[1].params.underlay1)

        // 6. Auto Fit to Hoop scales oversized design cleanly inside active hoop (130x180)
        val bigObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "oversized",
                name = "Big",
                toolLabel = "Fill",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(StitchEngine.createRectangle(-110f, -110f, 110f, 110f)),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 1.0f)
            )
        )
        val oversizedDoc = doc.copy(hoopId = "brother_130x180", objects = listOf(bigObj))
        val fitted = StitchEngine.autoFitToHoop(oversizedDoc, marginRatio = 0.90f)
        assertTrue("Fitted width must fit inside 130mm hoop (${fitted.bounds.width})", fitted.bounds.width <= 130f * 0.92f)
        assertTrue("Fitted height must fit inside 180mm hoop (${fitted.bounds.height})", fitted.bounds.height <= 180f * 0.92f)
        assertEquals(0f, fitted.bounds.centerX, 0.5f)
        assertEquals(0f, fitted.bounds.centerY, 0.5f)
    }

    @Test
    fun connectAndRestorePathsBordersAndChenilleMossChainWork() {
        val partA = StitchEngine.regenerate(
            EmbroideryObject(
                id = "pa",
                name = "Part A",
                toolLabel = "Rect",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(StitchEngine.createRectangle(-25f, -10f, -5f, 10f)),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 0.8f)
            )
        )
        val partB = StitchEngine.regenerate(
            EmbroideryObject(
                id = "pb",
                name = "Part B",
                toolLabel = "Rect",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(StitchEngine.createRectangle(5f, -10f, 25f, 10f)),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 0.8f),
                trimBeforeEntry = true
            )
        )
        val doc = SampleDesigns.createBlankDesign(12).copy(objects = listOf(partA, partB))
        assertEquals(1, StitchEngine.countDocumentTrims(doc))

        // 1. Connect paths without trim removes trims & inserts reversible bridge
        val connected = StitchEngine.connectPathsWithoutTrim(doc, arabicUi = true)
        assertEquals(0, StitchEngine.countDocumentTrims(connected.doc))
        assertTrue("Should insert reversible travel bridge", connected.bridgesCount >= 1)
        assertTrue(connected.doc.objects.any { it.groupId == "auto_connect_bridge" })

        // 2. Restore paths with trim strips travel bridges and restores TRIM cuts
        val restored = StitchEngine.restorePathsWithTrim(connected.doc)
        assertTrue(restored.doc.objects.none { it.groupId == "auto_connect_bridge" })
        assertTrue("Should restore TRIM cut between separated parts", StitchEngine.countDocumentTrims(restored.doc) >= 1)

        // 3. Offset Chain Outline & Satin Border
        val withChainOffset = StitchEngine.createOffsetOutlineBorder(
            doc = doc,
            targetIds = setOf("pa"),
            offsetMm = 2.0f,
            isSatinBorder = false,
            arabicUi = true
        )
        assertEquals(3, withChainOffset.objects.size)
        assertEquals(StitchType.CHENILLE_CHAIN, withChainOffset.objects.last().params.stitchType)
        assertTrue(withChainOffset.objects.last().stitchCount > 10)

        val withSatinBorder = StitchEngine.createOffsetOutlineBorder(
            doc = doc,
            targetIds = setOf("pa"),
            offsetMm = 2.0f,
            isSatinBorder = true,
            borderWidthMm = 3.0f,
            arabicUi = true
        )
        assertEquals(StitchType.SATIN, withSatinBorder.objects.last().params.stitchType)
        assertTrue(withSatinBorder.objects.last().geometry is ObjectGeometry.OpenShape)

        // 4. Quick Convert: Moss, Chain, and Moss + Chain
        val mossDoc = StitchEngine.quickConvertDesignStitchType(
            doc = doc,
            preset = com.example.model.QuickStitchPreset.CHENILLE_MOSS,
            arabicUi = true
        )
        assertTrue(mossDoc.objects.all { it.params.stitchType == StitchType.CHENILLE_MOSS && it.stitchCount > 20 })

        val chainDoc = StitchEngine.quickConvertDesignStitchType(
            doc = doc,
            preset = com.example.model.QuickStitchPreset.CHENILLE_CHAIN,
            arabicUi = true
        )
        assertTrue(chainDoc.objects.all { it.params.stitchType == StitchType.CHENILLE_CHAIN && it.stitchCount > 20 })

        val mossAndChainDoc = StitchEngine.quickConvertDesignStitchType(
            doc = doc,
            preset = com.example.model.QuickStitchPreset.MOSS_AND_CHAIN,
            addChainOutlineOnMoss = true,
            arabicUi = true
        )
        assertEquals(4, mossAndChainDoc.objects.size)
        assertTrue(mossAndChainDoc.objects.any { it.params.stitchType == StitchType.CHENILLE_MOSS })
        assertTrue(mossAndChainDoc.objects.any { it.params.stitchType == StitchType.CHENILLE_CHAIN })
    }

    @Test
    fun autoInnerEngineComputesAccurateClampedBoundsAndFastLargeStitchSelection() {
        // 1. Standard 60x40mm structure with auto inset (0.08 * 40 = 3.2mm)
        val gridStitches = ArrayList<StudioStitch>(2500)
        for (y in -20..20) {
            for (x in -30..30) {
                gridStitches.add(StudioStitch(xMm = x.toFloat(), yMm = y.toFloat()))
            }
        }
        val autoSel = WilcomStudioAutoInnerEngine.applyAutoInner(gridStitches)
        assertNotNull(autoSel)
        autoSel!!
        assertEquals(-30f, autoSel.outerBoundsMm.left, 0.01f)
        assertEquals(30f, autoSel.outerBoundsMm.right, 0.01f)
        assertEquals(-20f, autoSel.outerBoundsMm.top, 0.01f)
        assertEquals(20f, autoSel.outerBoundsMm.bottom, 0.01f)
        assertEquals(3.2f, autoSel.insetMm, 0.01f)
        assertEquals(-26.8f, autoSel.innerBoundsMm.left, 0.01f)
        assertEquals(26.8f, autoSel.innerBoundsMm.right, 0.01f)
        assertEquals(5, autoSel.innerPathMm.size)
        assertTrue(autoSel.selectedStitchCount in 1 until gridStitches.size)
        assertEquals(autoSel.selectedStitchCount, autoSel.selectedIndices.size)

        // Every selected stitch must lie strictly inside innerBoundsMm
        for (idx in autoSel.selectedIndices) {
            val st = gridStitches[idx]
            assertTrue(st.xMm in autoSel.innerBoundsMm.left..autoSel.innerBoundsMm.right)
            assertTrue(st.yMm in autoSel.innerBoundsMm.top..autoSel.innerBoundsMm.bottom)
        }

        // 2. Clamping on tiny 6x5mm shape with oversized customInset=12mm -> never collapses below minInnerSpanMm (4.0mm)
        val tinyStitches = listOf(
            StudioStitch(0f, 0f),
            StudioStitch(6f, 0f),
            StudioStitch(6f, 5f),
            StudioStitch(0f, 5f),
            StudioStitch(3f, 2.5f)
        )
        val clamped = WilcomStudioAutoInnerEngine.applyAutoInner(
            stitches = tinyStitches,
            customInsetMm = 12f,
            minInnerSpanMm = 4.0f
        )!!
        assertTrue(clamped.innerBoundsMm.width() >= 4.0f - 0.01f)
        assertTrue(clamped.innerBoundsMm.height() >= 4.0f - 0.01f)
        assertTrue(clamped.innerBoundsMm.left >= clamped.outerBoundsMm.left - 0.01f)
        assertTrue(clamped.innerBoundsMm.right <= clamped.outerBoundsMm.right + 0.01f)

        // 3. Large stitch count (80,000 stitches) executes rapidly without heavy copying
        val large = ArrayList<StudioStitch>(80_000)
        for (i in 0 until 80_000) {
            val x = -40f + (i % 400) * 0.2f
            val y = -30f + (i / 400) * 0.3f
            large.add(StudioStitch(x, y))
        }
        val t0 = System.nanoTime()
        val largeResult = WilcomStudioAutoInnerEngine.applyAutoInner(large, customInsetMm = 5.0f)!!
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertTrue("Expected sub-second auto inner pass, took ${elapsedMs}ms", elapsedMs < 1000L)
        assertTrue(largeResult.selectedStitchCount in 50_000 until 80_000)
    }

    @Test
    fun viewModelStructureSelectionGeneratesInnerSelectionAndUpdatesStitchCount() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)

        // Initially nothing is selected
        assertNull(vm.uiState.value.activeInnerSelection)

        // Selecting an object/structure triggers auto silhouette contour selection immediately
        val firstObj = vm.uiState.value.activeDoc.objects.first()
        vm.selectObject(firstObj.id)
        val afterTap = vm.uiState.value.activeInnerSelection
        assertNotNull("Selecting structure should auto-compute inner selection", afterTap)
        assertTrue(afterTap!!.selectedStitchCount > 0)
        assertTrue(
            "Auto silhouette mode should extract closed curved contour(s) around the shape",
            afterTap.innerContoursMm.isNotEmpty() && afterTap.innerContoursMm.any { it.size >= 8 }
        )

        // Adjusting custom inset switches to millimeter inward inset and updates inner bounds & stitch count
        vm.setAutoInnerInsetMm(1.5f)
        val afterSmallInset = vm.uiState.value.activeInnerSelection!!
        assertTrue(afterSmallInset.innerBoundsMm.width < afterSmallInset.outerBoundsMm.width)
        vm.setAutoInnerInsetMm(8.0f)
        val afterLargeInset = vm.uiState.value.activeInnerSelection!!
        assertTrue(
            "Smaller inset (${afterSmallInset.selectedStitchCount}) should capture >= stitches than larger inset (${afterLargeInset.selectedStitchCount})",
            afterSmallInset.selectedStitchCount >= afterLargeInset.selectedStitchCount
        )

        // Switching back to Auto Silhouette mode restores tight contour around the full design
        vm.setAutoInnerInsetMm(null)
        vm.selectStructureInRect(PointMm(-60f, -60f), PointMm(60f, 60f))
        val afterBox = vm.uiState.value.activeInnerSelection
        assertNotNull(afterBox)
        assertTrue(vm.uiState.value.selectedObjectIds.isNotEmpty())
        assertTrue(afterBox!!.selectedStitchCount > 0)
        assertTrue(afterBox.innerContoursMm.isNotEmpty())

        // Converting extracted silhouette contour to a border object adds stitchable border(s)
        val countBeforeBorder = vm.uiState.value.activeDoc.objects.size
        val stitchesBeforeBorder = vm.uiState.value.activeDoc.totalStitches
        vm.convertInnerContourToBorder(asSatinBorder = false)
        assertTrue(vm.uiState.value.activeDoc.objects.size > countBeforeBorder)
        assertTrue(vm.uiState.value.activeDoc.totalStitches > stitchesBeforeBorder)

        // Re-select structure & isolate inner selection into editable part
        vm.selectStructureInRect(PointMm(-60f, -60f), PointMm(60f, 60f))
        vm.setAutoInnerInsetMm(2.0f)
        val countBeforeIsolate = vm.uiState.value.activeDoc.objects.size
        vm.isolateInnerSelectionAsPart()
        assertTrue(vm.uiState.value.activeDoc.objects.size >= countBeforeIsolate)
        assertTrue(vm.uiState.value.selectedObjectIds.isNotEmpty())
        assertNull(vm.uiState.value.activeInnerSelection)

        // Deselecting clears inner selection
        vm.deselectAll()
        assertNull(vm.uiState.value.activeInnerSelection)
    }

    @Test
    fun largeDesignFullBoundsContourWithoutClippingOrNoise() {
        // Simulates a large 222x268mm floral DST design with an outer star-like silhouette + small stitch gaps
        val stitches = ArrayList<StitchPoint>(4000)
        // Center stem spanning the full height [-134mm .. +134mm]
        for (i in 0..268) {
            val y = -134f + i.toFloat()
            stitches.add(StitchPoint(x = -4f, y = y, kind = StitchKind.NORMAL))
            stitches.add(StitchPoint(x = 4f, y = y, kind = StitchKind.NORMAL))
        }
        // Wide petals spanning [-111mm .. +111mm] at bottom-right & bottom-left
        for (i in 0..222) {
            val x = -111f + i.toFloat()
            val yWave = 55f + kotlin.math.sin(x * 0.08f) * 28f
            stitches.add(StitchPoint(x = x, y = yWave - 5f, kind = StitchKind.NORMAL))
            stitches.add(StitchPoint(x = x, y = yWave + 5f, kind = StitchKind.NORMAL))
        }
        // Bottom finial ring near y=+130mm and right wing tip near x=+111mm
        for (a in 0 until 72) {
            val rad = (a * 5.0 * Math.PI / 180.0).toFloat()
            stitches.add(
                StitchPoint(
                    x = 95f + kotlin.math.cos(rad) * 16f,
                    y = 116f + kotlin.math.sin(rad) * 18f,
                    kind = StitchKind.NORMAL
                )
            )
        }
        val obj = EmbroideryObject(
            id = "large_dst_test",
            name = "Large Floral DST",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(stitches.map { PointMm(it.x, it.y) }),
            params = StitchParams(),
            cachedStitches = stitches
        )

        val result = WilcomStudioAutoInnerEngine.applyAutoInnerForObjects(
            objects = listOf(obj),
            selectedObjectIds = setOf(obj.id),
            customInsetMm = null
        )
        assertNotNull(result)
        result!!
        val mainContour = result.innerContoursMm.firstOrNull()
        assertNotNull("Expected extracted contour", mainContour)
        val cMinX = result.innerContoursMm.flatten().minOf { it.x }
        val cMaxX = result.innerContoursMm.flatten().maxOf { it.x }
        val cMinY = result.innerContoursMm.flatten().minOf { it.y }
        val cMaxY = result.innerContoursMm.flatten().maxOf { it.y }

        // Must wrap the full right (+111mm) and bottom (+134mm) edges with zero truncation!
        assertTrue("Contour left ($cMinX) must wrap -111mm tightly", cMinX <= -110f && cMinX >= -114f)
        assertTrue("Contour right ($cMaxX) must wrap +111mm without clipping", cMaxX >= 110f && cMaxX <= 114f)
        assertTrue("Contour top ($cMinY) must wrap -134mm tightly", cMinY <= -133f && cMinY >= -137f)
        assertTrue("Contour bottom ($cMaxY) must wrap +134mm without clipping", cMaxY >= 133f && cMaxY <= 137f)
    }

    @Test
    fun resizeAdjustsStitchCountRealisticallyForParametricAndRawBlocks() {
        // 1. Parametric document (sample crest)
        val crest = SampleDesigns.createWilcomCrestDesign()
        val origCrestStitches = crest.totalStitches
        val shrunkCrest = StitchEngine.resizeDesignObjects(crest, emptySet(), 0.55f, 0.55f, centerAtOrigin = true)
        val enlargedCrest = StitchEngine.resizeDesignObjects(crest, emptySet(), 1.65f, 1.65f, centerAtOrigin = true)
        assertTrue(
            "Shrunk parametric stitch count (${shrunkCrest.totalStitches}) must be realistically smaller than $origCrestStitches",
            shrunkCrest.totalStitches < (origCrestStitches * 0.72f).toInt()
        )
        assertTrue(
            "Enlarged parametric stitch count (${enlargedCrest.totalStitches}) must be realistically larger than $origCrestStitches",
            enlargedCrest.totalStitches > (origCrestStitches * 1.45f).toInt()
        )

        // 2. Imported DST / RawStitchBlock (back-and-forth Tatami fill + Satin zigzag + TRIM marker)
        val rawStitches = ArrayList<StitchPoint>(500)
        // 30 Tatami rows at 0.40mm row spacing (24mm wide with 3.0mm stitches)
        for (row in 0 until 30) {
            val y = row * 0.40f
            val xs = if (row % 2 == 0) (0..8).map { it * 3.0f } else (8 downTo 0).map { it * 3.0f }
            for (x in xs) {
                rawStitches.add(StitchPoint(x = x, y = y, kind = StitchKind.NORMAL, colorIndex = 0))
            }
        }
        // TRIM + Satin zigzag column (16 pairs at 0.40mm advance, 3.0mm width)
        rawStitches.add(StitchPoint(x = 30f, y = 0f, kind = StitchKind.TRIM, colorIndex = 0))
        for (k in 0 until 16) {
            val y = k * 0.40f
            rawStitches.add(StitchPoint(x = 30f, y = y, kind = StitchKind.NORMAL, colorIndex = 0))
            rawStitches.add(StitchPoint(x = 33f, y = y, kind = StitchKind.NORMAL, colorIndex = 0))
        }

        val rawObj = EmbroideryObject(
            id = "dst_fill_satin",
            name = "Imported Fill+Satin",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(rawStitches.map { PointMm(it.x, it.y) }),
            params = StitchParams(),
            cachedStitches = rawStitches
        )
        val origCount = rawObj.stitchCount
        val origBounds = StitchEngine.boundsOfObject(rawObj)

        val shrunkRaw = StitchEngine.scaleObjectWithDensity(rawObj, 0.5f, 0.5f, origBounds.center)
        val enlargedRaw = StitchEngine.scaleObjectWithDensity(rawObj, 1.8f, 1.8f, origBounds.center)

        assertTrue(
            "Shrunk DST raw block (${shrunkRaw.stitchCount}) must decrease stitches realistically vs $origCount",
            shrunkRaw.stitchCount < (origCount * 0.70f).toInt()
        )
        assertTrue(
            "Enlarged DST raw block (${enlargedRaw.stitchCount}) must increase stitches realistically vs $origCount",
            enlargedRaw.stitchCount > (origCount * 1.45f).toInt()
        )

        // Verify TRIM marker is preserved across both shrink and enlarge!
        assertTrue(shrunkRaw.cachedStitches.any { it.kind == StitchKind.TRIM })
        assertTrue(enlargedRaw.cachedStitches.any { it.kind == StitchKind.TRIM })

        // Verify exact scaled dimensions
        val sb = StitchEngine.boundsOfObject(shrunkRaw)
        val eb = StitchEngine.boundsOfObject(enlargedRaw)
        assertEquals(origBounds.width * 0.5f, sb.width, 0.8f)
        assertEquals(origBounds.height * 0.5f, sb.height, 0.8f)
        assertEquals(origBounds.width * 1.8f, eb.width, 0.8f)
        assertEquals(origBounds.height * 1.8f, eb.height, 0.8f)

        // 3. RawStitchBlock rotation preserves TRIM and params update realistically converts / tunes density
        val rotatedRaw = StitchEngine.rotateObjectPreservingStitches(rawObj, 90f, origBounds.center)
        assertTrue(rotatedRaw.cachedStitches.any { it.kind == StitchKind.TRIM })

        val sparserRaw = StitchEngine.updateObjectParamsRealistically(
            rawObj,
            rawObj.params.copy(stitchSpacingMm = 0.80f)
        )
        assertTrue(
            "Increasing stitchSpacingMm on RawStitchBlock should thin stitches (${sparserRaw.stitchCount} < $origCount)",
            sparserRaw.stitchCount < origCount
        )

        val convertedSatin = StitchEngine.updateObjectParamsRealistically(
            rawObj,
            rawObj.params.copy(stitchType = StitchType.CHENILLE_MOSS)
        )
        assertEquals(StitchType.CHENILLE_MOSS, convertedSatin.params.stitchType)
        assertTrue(convertedSatin.stitchCount > 20)
    }

    @Test
    fun multiObjectMirrorAndRotatePreserveRegistrationAroundSharedPivot() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)

        // Select multiple objects across the default crest design via outer structure box
        vm.selectStructureInRect(PointMm(-100f, -100f), PointMm(100f, 100f))
        val selectedIds = vm.uiState.value.selectedObjectIds
        assertTrue("Expected multi-object selection", selectedIds.size >= 2)

        val beforeObjs = vm.uiState.value.activeDoc.objects.filter { it.id in selectedIds }
        val beforeBounds = StitchEngine.boundsOfObjects(beforeObjs)
        val a0 = beforeObjs[0]
        val b0 = beforeObjs[1]
        val ba0 = StitchEngine.boundsOfObject(a0)
        val bb0 = StitchEngine.boundsOfObject(b0)
        val origRelDx = bb0.centerX - ba0.centerX
        val origRelDy = bb0.centerY - ba0.centerY

        // 1. Horizontal mirror preserves inverted relative X offset and identical relative Y offset (zero scramble)
        vm.mirrorSelected(horizontal = true)
        val afterH = vm.uiState.value.activeDoc.objects.filter { it.id in selectedIds }
        val baH = StitchEngine.boundsOfObject(afterH.first { it.id == a0.id })
        val bbH = StitchEngine.boundsOfObject(afterH.first { it.id == b0.id })
        assertEquals(-origRelDx, bbH.centerX - baH.centerX, 0.35f)
        assertEquals(origRelDy, bbH.centerY - baH.centerY, 0.35f)
        val afterHBounds = StitchEngine.boundsOfObjects(afterH)
        assertEquals(beforeBounds.centerX, afterHBounds.centerX, 0.35f)
        assertEquals(beforeBounds.centerY, afterHBounds.centerY, 0.35f)

        // 2. Vertical mirror restores/flips Y registration cleanly across both objects
        vm.mirrorSelected(horizontal = false)
        val afterHV = vm.uiState.value.activeDoc.objects.filter { it.id in selectedIds }
        val baHV = StitchEngine.boundsOfObject(afterHV.first { it.id == a0.id })
        val bbHV = StitchEngine.boundsOfObject(afterHV.first { it.id == b0.id })
        assertEquals(-origRelDx, bbHV.centerX - baHV.centerX, 0.35f)
        assertEquals(-origRelDy, bbHV.centerY - baHV.centerY, 0.35f)

        // 3. Double H+V mirror again restores original relative geometry & bounds
        vm.mirrorSelected(horizontal = true)
        vm.mirrorSelected(horizontal = false)
        val restoredObjs = vm.uiState.value.activeDoc.objects.filter { it.id in selectedIds }
        val baR = StitchEngine.boundsOfObject(restoredObjs.first { it.id == a0.id })
        val bbR = StitchEngine.boundsOfObject(restoredObjs.first { it.id == b0.id })
        assertEquals(origRelDx, bbR.centerX - baR.centerX, 0.4f)
        assertEquals(origRelDy, bbR.centerY - baR.centerY, 0.4f)

        // 4. Rotate 90 deg rotates relative offset (dx, dy) -> (-dy, dx) around shared pivot
        val distBeforeRot = kotlin.math.hypot(origRelDx, origRelDy)
        vm.rotateSelected(deltaDeg = 90f)
        val afterRot = vm.uiState.value.activeDoc.objects.filter { it.id in selectedIds }
        val baRot = StitchEngine.boundsOfObject(afterRot.first { it.id == a0.id })
        val bbRot = StitchEngine.boundsOfObject(afterRot.first { it.id == b0.id })
        val distAfterRot = kotlin.math.hypot(bbRot.centerX - baRot.centerX, bbRot.centerY - baRot.centerY)
        assertEquals(distBeforeRot, distAfterRot, 0.5f)
        assertEquals(-origRelDy, bbRot.centerX - baRot.centerX, 0.5f)
        assertEquals(origRelDx, bbRot.centerY - baRot.centerY, 0.5f)
    }

    @Test
    fun splitColorClustersDenseFragmentedMotifsQuicklyAndCapsColors() {
        // Construct a single color RawStitchBlock containing 4 distinct motifs, each broken into
        // 15 tiny jump/trim micro-fragments (60 fragments total!) to verify clustering prevents
        // palette explosion / ANR / crash.
        val motifCenters = listOf(
            PointMm(-120f, -120f),
            PointMm(120f, -120f),
            PointMm(-120f, 120f),
            PointMm(120f, 120f)
        )
        val allStitches = ArrayList<StitchPoint>(2400)
        for ((mIdx, c) in motifCenters.withIndex()) {
            for (frag in 0 until 15) {
                val baseX = c.x + (frag % 5) * 4.5f - 9f
                val baseY = c.y + (frag / 5) * 4.5f - 4.5f
                if (allStitches.isNotEmpty()) {
                    // Add jump / trim separator between fragments and motifs
                    allStitches.add(
                        StitchPoint(
                            x = baseX,
                            y = baseY,
                            kind = if (frag == 0 && mIdx > 0) StitchKind.TRIM else StitchKind.JUMP,
                            colorIndex = 0
                        )
                    )
                }
                for (step in 0 until 18) {
                    allStitches.add(
                        StitchPoint(
                            x = baseX + (step % 3) * 1.1f,
                            y = baseY + (step / 3) * 0.6f,
                            kind = StitchKind.NORMAL,
                            colorIndex = 0
                        )
                    )
                }
            }
        }
        val rawObj = EmbroideryObject(
            id = "dense_fragmented",
            name = "Dense DST Block",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(allStitches.map { PointMm(it.x, it.y) }),
            params = StitchParams(),
            cachedStitches = allStitches
        )
        val baseDoc = SampleDesigns.createBlankDesign(1).copy(objects = listOf(rawObj))
        val origNormalCount = allStitches.count { it.kind == StitchKind.NORMAL }

        val t0 = System.nanoTime()
        val splitDoc = StitchEngine.splitColorInDoc(baseDoc, colorIndex = 0, arabicUi = true)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L

        assertTrue("splitColorInDoc should finish quickly (<1000ms), took ${elapsedMs}ms", elapsedMs < 1000L)
        assertTrue(
            "Should split into distinct motif colors <= 16 (got ${splitDoc.objects.size})",
            splitDoc.objects.size in 4..16
        )
        assertTrue(splitDoc.colorStops in 4..16)
        assertTrue(splitDoc.palette.size <= 32)
        val afterNormalCount = splitDoc.objects.sumOf { obj ->
            obj.cachedStitches.count { it.kind == StitchKind.NORMAL }
        }
        assertEquals("No normal stitches should be dropped during split", origNormalCount, afterNormalCount)
    }

    @Test
    fun editLockBlocksMutationsWhileAllowingClampedZoomAndPan() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)

        val firstObj = vm.uiState.value.activeDoc.objects.first()
        vm.selectObject(firstObj.id)
        val origBounds = StitchEngine.boundsOfObject(firstObj)
        val origObjCount = vm.uiState.value.activeDoc.objects.size
        val origStitches = vm.uiState.value.activeDoc.totalStitches

        // Enable Edit Lock
        vm.toggleEditLock()
        assertTrue(vm.uiState.value.editLocked)

        // All destructive / editing operations must be blocked safely
        vm.translateSelected(dx = 25f, dy = -15f, recordUndo = true)
        vm.rotateSelected(deltaDeg = 45f)
        vm.mirrorSelected(horizontal = true)
        vm.scaleSelected(sx = 1.5f, sy = 1.5f, pivot = origBounds.center)
        vm.deleteSelected()

        val afterLockedEdits = vm.uiState.value.activeDoc
        assertEquals(origObjCount, afterLockedEdits.objects.size)
        assertEquals(origStitches, afterLockedEdits.totalStitches)
        val lockedBounds = StitchEngine.boundsOfObject(afterLockedEdits.objects.first { it.id == firstObj.id })
        assertEquals(origBounds.centerX, lockedBounds.centerX, 0.01f)
        assertEquals(origBounds.centerY, lockedBounds.centerY, 0.01f)

        // Navigation (Pan & Zoom) remains active and safely clamped at deep zoom (2000% = 20.0f)
        vm.setZoomAndPan(zoom = 999f, panMm = PointMm(40f, -20f))
        assertEquals(20.0f, vm.uiState.value.zoom, 0.001f)
        assertEquals(40f, vm.uiState.value.panMm.x, 0.001f)
        assertEquals(-20f, vm.uiState.value.panMm.y, 0.001f)

        vm.setZoomAndPan(zoom = Float.NaN, panMm = PointMm(Float.POSITIVE_INFINITY, 10f))
        assertTrue(vm.uiState.value.zoom.isFinite())
        assertTrue(vm.uiState.value.panMm.x.isFinite())
        assertTrue(vm.uiState.value.panMm.y.isFinite())

        // Unlocking Edit Lock re-enables translation
        vm.toggleEditLock()
        assertTrue(!vm.uiState.value.editLocked)
        vm.translateSelected(dx = 10f, dy = 5f, recordUndo = true)
        val movedBounds = StitchEngine.boundsOfObject(vm.uiState.value.activeDoc.objects.first { it.id == firstObj.id })
        assertEquals(origBounds.centerX + 10f, movedBounds.centerX, 0.05f)
        assertEquals(origBounds.centerY + 5f, movedBounds.centerY, 0.05f)
    }

    @Test
    fun manualContourPolygonSelectionAndActionsWorkLikeWilcom() {
        // 1. Engine polygon accuracy: L-shaped contour excludes stitches inside bounding box's upper-right notch
        val insidePts = listOf(
            PointMm(-15f, -15f), PointMm(-5f, -15f), PointMm(-15f, 15f), PointMm(15f, 15f)
        )
        val notchOutsidePts = listOf(
            PointMm(10f, -12f), PointMm(15f, -12f), PointMm(12f, -6f)
        )
        val allPts = insidePts + notchOutsidePts
        val stitchBlockObj = EmbroideryObject(
            id = "poly_test_obj",
            name = "Poly Grid",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(allPts),
            params = StitchParams(),
            cachedStitches = allPts.map { StitchPoint(it.x, it.y, kind = StitchKind.NORMAL) }
        )
        // L-shaped polygon covering bottom half + left arm, leaving top-right [0..20, -20..0] outside
        val lPolygon = listOf(
            PointMm(-20f, -20f),
            PointMm(0f, -20f),
            PointMm(0f, 0f),
            PointMm(20f, 0f),
            PointMm(20f, 20f),
            PointMm(-20f, 20f)
        )
        val engineRes = WilcomStudioAutoInnerEngine.applyManualContourForObjects(
            objects = listOf(stitchBlockObj),
            rawContourMm = lPolygon,
            smoothFreehand = false
        )
        assertNotNull(engineRes)
        engineRes!!
        assertTrue(engineRes.isManualContour)
        assertEquals("Only the 4 stitches inside the L-polygon should be selected", 4, engineRes.selectedStitchCount)
        assertEquals(setOf(0, 1, 2, 3), engineRes.objectSelections.first().stitchIndices.toSet())

        // 2. ViewModel workflow: polygon tap + undo point + finish, freehand smooth finish, isolate, border, fill, delete
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)
        vm.selectTool(ToolMode.MANUAL_CONTOUR)
        assertEquals(ToolMode.MANUAL_CONTOUR, vm.uiState.value.activeTool)

        val b = vm.uiState.value.activeDoc.bounds
        val cx = b.centerX
        val cy = b.centerY
        val rx = (b.width * 0.28f).coerceAtLeast(8f)
        val ry = (b.height * 0.28f).coerceAtLeast(8f)

        // Tap 4 vertices + 1 accidental point -> undo -> finish polygon
        vm.addManualContourPoint(PointMm(cx - rx, cy - ry))
        vm.addManualContourPoint(PointMm(cx + rx, cy - ry))
        vm.addManualContourPoint(PointMm(cx + rx, cy + ry))
        vm.addManualContourPoint(PointMm(cx - rx, cy + ry))
        vm.addManualContourPoint(PointMm(cx, cy))
        assertEquals(5, vm.uiState.value.manualContourPoints.size)
        vm.undoManualContourPoint()
        assertEquals(4, vm.uiState.value.manualContourPoints.size)

        vm.finishManualContourSelection(smoothFreehand = false)
        val tapInner = vm.uiState.value.activeInnerSelection
        assertNotNull(tapInner)
        assertTrue(tapInner!!.isManualContour)
        assertTrue(tapInner.selectedStitchCount > 0)
        assertTrue(vm.uiState.value.manualContourPoints.isEmpty())

        // Convert manual contour to Satin Border
        val objCountBeforeBorder = vm.uiState.value.activeDoc.objects.size
        vm.convertInnerContourToBorder(asSatinBorder = true)
        assertEquals(objCountBeforeBorder + 1, vm.uiState.value.activeDoc.objects.size)
        val createdSatin = vm.uiState.value.activeDoc.objects.last()
        assertEquals(StitchType.SATIN, createdSatin.params.stitchType)
        assertTrue(createdSatin.stitchCount > 10)

        // Freehand finger trace contour -> convert to Tatami Fill
        val freehandCircle = (0 until 24).map { i ->
            val a = (i * 15.0 * Math.PI / 180.0).toFloat()
            PointMm(cx + kotlin.math.cos(a) * rx, cy + kotlin.math.sin(a) * ry)
        }
        vm.selectTool(ToolMode.MANUAL_CONTOUR)
        vm.finishManualContourSelection(pointsOverride = freehandCircle, smoothFreehand = true)
        val freehandInner = vm.uiState.value.activeInnerSelection
        assertNotNull(freehandInner)
        assertTrue(freehandInner!!.isManualContour)
        assertTrue(freehandInner.innerContoursMm.first().size >= 10)

        val objCountBeforeFill = vm.uiState.value.activeDoc.objects.size
        vm.convertManualContourToTatamiFill()
        assertEquals(objCountBeforeFill + 1, vm.uiState.value.activeDoc.objects.size)
        assertEquals(StitchType.TATAMI, vm.uiState.value.activeDoc.objects.last().params.stitchType)

        // Isolate stitches inside a smaller manual contour & verify isolated part exists cleanly
        val smallPoly = listOf(
            PointMm(cx - rx * 0.6f, cy - ry * 0.6f),
            PointMm(cx + rx * 0.6f, cy - ry * 0.6f),
            PointMm(cx + rx * 0.6f, cy + ry * 0.6f),
            PointMm(cx - rx * 0.6f, cy + ry * 0.6f)
        )
        vm.selectTool(ToolMode.MANUAL_CONTOUR)
        vm.finishManualContourSelection(pointsOverride = smallPoly, smoothFreehand = false)
        val capturedBeforeIsolate = vm.uiState.value.activeInnerSelection!!.selectedStitchCount
        assertTrue(capturedBeforeIsolate > 0)
        vm.isolateInnerSelectionAsPart()
        assertNull(vm.uiState.value.activeInnerSelection)
        assertTrue(vm.uiState.value.selectedObjectIds.isNotEmpty())
        val isolatedTotal = vm.uiState.value.activeDoc.objects
            .filter { it.id in vm.uiState.value.selectedObjectIds }
            .sumOf { it.stitchCount }
        assertTrue("Isolated total ($isolatedTotal) should cover captured ($capturedBeforeIsolate)", isolatedTotal >= capturedBeforeIsolate)

        // Delete inside manual contour removes stitches inside the polygon
        val totalBeforeDelete = vm.uiState.value.activeDoc.totalStitches
        vm.selectTool(ToolMode.MANUAL_CONTOUR)
        vm.finishManualContourSelection(pointsOverride = smallPoly, smoothFreehand = false)
        assertTrue(vm.uiState.value.activeInnerSelection!!.selectedStitchCount > 0)
        vm.deleteInnerSelectedStitches()
        assertTrue(
            "Deleting stitches inside manual contour should reduce total stitches ($totalBeforeDelete -> ${vm.uiState.value.activeDoc.totalStitches})",
            vm.uiState.value.activeDoc.totalStitches < totalBeforeDelete
        )
    }

    @Test
    fun removeShortJumpsOnlyStripsShortJumpsAndPreservesLongJumpsAndTrims() {
        val stitchesObj1 = listOf(
            StitchPoint(0f, 0f, StitchKind.NORMAL, 0),
            StitchPoint(2f, 0f, StitchKind.NORMAL, 0),
            // Short 2.5mm JUMP span (2 -> 3.5 -> 4.5mm < 5.0mm) -> MUST be removed
            StitchPoint(3.5f, 0f, StitchKind.JUMP, 0),
            StitchPoint(4.5f, 0f, StitchKind.NORMAL, 0),
            // Long 12.0mm JUMP span (4.5 -> 14.5 -> 16.5mm >= 5.0mm) -> MUST be preserved
            StitchPoint(14.5f, 0f, StitchKind.JUMP, 0),
            StitchPoint(16.5f, 0f, StitchKind.NORMAL, 0),
            // Explicit TRIM -> MUST be preserved regardless of distance
            StitchPoint(18.0f, 0f, StitchKind.TRIM, 0),
            StitchPoint(20.0f, 0f, StitchKind.NORMAL, 0)
        )
        val obj1 = EmbroideryObject(
            id = "jump_obj_1",
            name = "Part 1",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(stitchesObj1.map { PointMm(it.x, it.y) }),
            params = StitchParams(),
            cachedStitches = stitchesObj1
        )
        // Same-color RawStitchBlock starting 3.5mm away (20.0 -> 23.5) without TRIM -> short block gap merged into obj1
        val stitchesObj2 = listOf(
            StitchPoint(23.5f, 0f, StitchKind.NORMAL, 0),
            StitchPoint(25.5f, 0f, StitchKind.NORMAL, 0)
        )
        val obj2 = EmbroideryObject(
            id = "jump_obj_2",
            name = "Part 2",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(stitchesObj2.map { PointMm(it.x, it.y) }),
            params = StitchParams(),
            cachedStitches = stitchesObj2,
            trimBeforeEntry = false
        )
        // Different-color object -> MUST remain separate and preserve color transition trim
        val stitchesObj3 = listOf(
            StitchPoint(27.0f, 0f, StitchKind.NORMAL, 1),
            StitchPoint(29.0f, 0f, StitchKind.NORMAL, 1)
        )
        val obj3 = EmbroideryObject(
            id = "jump_obj_3",
            name = "Part 3",
            toolLabel = "DST",
            colorIndex = 1,
            geometry = ObjectGeometry.RawStitchBlock(stitchesObj3.map { PointMm(it.x, it.y) }),
            params = StitchParams(),
            cachedStitches = stitchesObj3,
            trimBeforeEntry = false
        )

        val doc = SampleDesigns.createBlankDesign(2).copy(
            objects = listOf(obj1, obj2, obj3),
            trimOnColorChange = true
        )

        val preview = StitchEngine.inspectShortJumps(doc, targetIds = emptySet(), maxJumpDistanceMm = 5.0f)
        assertEquals(1, preview.shortJumpCommands)
        assertEquals(1, preview.sameColorShortGaps)
        assertEquals(1, preview.longJumpCommands)
        assertTrue(preview.preservedTrims >= 2)

        val res = StitchEngine.removeShortJumps(doc, targetIds = emptySet(), maxJumpDistanceMm = 5.0f)
        val cleanedDoc = res.doc
        assertEquals(1, res.removedShortJumps)
        assertEquals(1, res.mergedSameColorGaps)
        assertEquals(1, res.preservedLongJumps)
        assertEquals(2, cleanedDoc.objects.size)

        val mergedColor0 = cleanedDoc.objects[0]
        assertEquals(0, mergedColor0.colorIndex)
        // Short JUMP was removed (so x=3.5f coordinate is gone), long JUMP at 14.5f and TRIM at 18.0f remain
        assertTrue(mergedColor0.cachedStitches.none { it.kind == StitchKind.JUMP && kotlin.math.abs(it.x - 3.5f) < 0.05f })
        assertTrue(mergedColor0.cachedStitches.any { it.kind == StitchKind.JUMP && kotlin.math.abs(it.x - 14.5f) < 0.05f })
        assertTrue(mergedColor0.cachedStitches.any { it.kind == StitchKind.TRIM && kotlin.math.abs(it.x - 18.0f) < 0.05f })
        assertTrue(mergedColor0.cachedStitches.any { kotlin.math.abs(it.x - 25.5f) < 0.05f })
        assertEquals(1, cleanedDoc.objects[1].colorIndex)
    }

    @Test
    fun viewModelShortJumpRemovalSupportsUndoZoom2000AndLargeFileSpeed() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)

        // 1. 2000% Zoom Presets & Clamping
        vm.setZoomPercent(2000)
        assertEquals(20.0f, vm.uiState.value.zoom, 0.001f)
        vm.setZoomPercent(5000)
        assertEquals(20.0f, vm.uiState.value.zoom, 0.001f)
        vm.setZoomPercent(1)
        assertEquals(0.05f, vm.uiState.value.zoom, 0.001f)

        // 2. Large 12,000-stitch RawStitchBlock with embedded short & long jumps
        val largeStitches = ArrayList<StitchPoint>(12_000)
        var x = -40f
        var y = -30f
        for (i in 0 until 11_990) {
            if (i % 20 == 0) {
                x = -40f
                y += 0.45f
            } else {
                x += 1.5f
            }
            val kind = when {
                i % 500 == 103 -> StitchKind.JUMP // short 3.0mm jump span inside row
                i == 2505 -> {
                    x += 10.0f
                    StitchKind.JUMP // long >= 11.5mm jump
                }
                else -> StitchKind.NORMAL
            }
            largeStitches.add(StitchPoint(x, y, kind, 0))
        }
        val hugeObj = EmbroideryObject(
            id = "huge_12k",
            name = "Huge 12K",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(largeStitches.map { PointMm(it.x, it.y) }),
            params = StitchParams(),
            cachedStitches = largeStitches
        )
        val largeDoc = SampleDesigns.createBlankDesign(1).copy(objects = listOf(hugeObj))
        val shortJumpCountBefore = largeStitches.count { it.kind == StitchKind.JUMP } - 1
        assertTrue(shortJumpCountBefore >= 10)

        vm.newBlankDesignTab()
        vm.loadDocumentForTest(largeDoc)
        val initialNormalCount = largeDoc.totalStitches
        assertEquals(largeStitches.count { it.kind == StitchKind.NORMAL }, initialNormalCount)
        assertEquals(initialNormalCount, vm.uiState.value.activeDoc.totalStitches)
        assertEquals(largeStitches.size, vm.uiState.value.activeDoc.objects.first().cachedStitches.size)
        assertEquals(1, vm.uiState.value.activeDoc.colorStops)

        val tStart = System.nanoTime()
        vm.removeShortJumps(wholeDesign = true, maxJumpDistanceMm = 5.0f)
        val elapsedMs = (System.nanoTime() - tStart) / 1_000_000L
        assertTrue("Short jump removal on 12k stitches should be fast (<1500ms), took ${elapsedMs}ms", elapsedMs < 1500L)

        val afterRawCount = vm.uiState.value.activeDoc.objects.first().cachedStitches.size
        assertTrue("Short jumps should be removed ($afterRawCount < ${largeStitches.size})", afterRawCount < largeStitches.size)
        assertEquals(initialNormalCount, vm.uiState.value.activeDoc.totalStitches)
        // Only the 1 long jump remains
        assertEquals(1, vm.uiState.value.activeDoc.objects.first().cachedStitches.count { it.kind == StitchKind.JUMP })

        // Undo restores all original stitches and short jumps
        vm.undo()
        assertEquals(largeStitches.size, vm.uiState.value.activeDoc.objects.first().cachedStitches.size)
        assertEquals(initialNormalCount, vm.uiState.value.activeDoc.totalStitches)
    }

    @Test
    fun applyTopChenilleChainContourStartStartsAtTopWith3mmChainIndependentColorAndZeroTrims() {
        val objA = StitchEngine.regenerate(
            EmbroideryObject(
                id = "design_a",
                name = "Leaf A",
                toolLabel = "Tatami",
                colorIndex = 1,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-10f, -5f), PointMm(10f, -5f), PointMm(10f, 15f), PointMm(-10f, 15f))
                ),
                params = StitchParams(stitchType = StitchType.TATAMI),
                trimBeforeEntry = true
            )
        )
        val rawWithTrim = EmbroideryObject(
            id = "design_b",
            name = "Part B",
            toolLabel = "DST",
            colorIndex = 2,
            geometry = ObjectGeometry.RawStitchBlock(
                listOf(PointMm(12f, 0f), PointMm(16f, 0f), PointMm(16f, 6f), PointMm(12f, 6f))
            ),
            params = StitchParams(stitchType = StitchType.RUN),
            trimBeforeEntry = true,
            cachedStitches = listOf(
                StitchPoint(12f, 0f, StitchKind.NORMAL, 2),
                StitchPoint(16f, 0f, StitchKind.NORMAL, 2),
                StitchPoint(16f, 0f, StitchKind.TRIM, 2),
                StitchPoint(16f, 6f, StitchKind.NORMAL, 2),
                StitchPoint(12f, 6f, StitchKind.NORMAL, 2)
            )
        )
        val doc = SampleDesigns.createBlankDesign(1).copy(
            objects = listOf(objA, rawWithTrim),
            trimOnColorChange = true
        )

        // Contour passed starting at bottom-left, top vertex is (0f, -24f)
        val contourStartAtBottom = listOf(
            PointMm(-20f, 24f),
            PointMm(20f, 24f),
            PointMm(22f, 0f),
            PointMm(0f, -24f),
            PointMm(-22f, 0f)
        )

        val result = StitchEngine.applyTopChenilleChainContourStart(
            doc = doc,
            contourLoops = listOf(contourStartAtBottom),
            chainStepMm = 3.0f,
            connectWithoutTrim = true,
            stripExcessTrimsInDesign = true,
            arabicUi = true
        )!!

        val chainObj = result.doc.objects.first()
        assertEquals("chenille_chain_contour_start", chainObj.groupId)
        assertEquals(StitchType.CHENILLE_CHAIN, chainObj.params.stitchType)
        assertEquals(3.0f, chainObj.params.stitchLengthMm, 0.01f)
        assertTrue(!chainObj.trimBeforeEntry)

        // Independent starting color different from both main design colors (1 and 2)
        assertTrue(chainObj.colorIndex != 1 && chainObj.colorIndex != 2)

        // Starts automatically at top-most point (y == -24f) with zero JUMP or TRIM stitches in chain
        assertEquals(-24f, result.topStartPoint.y, 0.1f)
        assertEquals(0f, result.topStartPoint.x, 0.1f)
        assertEquals(0, chainObj.cachedStitches.count { it.kind == StitchKind.JUMP || it.kind == StitchKind.TRIM })
        assertEquals(-24f, chainObj.cachedStitches.first().y, 0.1f)

        // Entire machine stitch stream has ZERO TRIMs and starts cleanly at top with NORMAL stitch
        val machine = result.doc.buildMachineStitches()
        assertEquals(0, machine.count { it.kind == StitchKind.TRIM })
        assertEquals(StitchKind.NORMAL, machine.first().kind)
        assertEquals(-24f, machine.first().y, 0.1f)
        assertEquals(chainObj.colorIndex, machine.first().colorIndex)
        assertTrue("All main design stitches remain present", result.doc.objects.any { it.id == "design_a" })

        // Verify optional trim on color switch works while still stripping internal trims
        val withColorTrim = StitchEngine.applyTopChenilleChainContourStart(
            doc = doc,
            contourLoops = listOf(contourStartAtBottom),
            chainStepMm = 3.0f,
            connectWithoutTrim = false,
            stripExcessTrimsInDesign = true
        )!!
        assertEquals(0, withColorTrim.doc.objects.sumOf { o -> o.cachedStitches.count { it.kind == StitchKind.TRIM } })
        assertEquals(2, withColorTrim.doc.buildMachineStitches().count { it.kind == StitchKind.TRIM })
    }

    @Test
    fun removeAllExcessTrimsAndConnectEliminatesAllTrimsAndViewModelContourStartWorks() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)
        vm.newBlankDesignTab()

        val o1 = StitchEngine.regenerate(
            EmbroideryObject(
                id = "o1",
                name = "Shape 1",
                toolLabel = "Tatami",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-15f, -15f), PointMm(15f, -15f), PointMm(15f, 15f), PointMm(-15f, 15f))
                ),
                params = StitchParams(stitchType = StitchType.TATAMI),
                trimBeforeEntry = true
            )
        )
        val o2 = EmbroideryObject(
            id = "o2",
            name = "Shape 2",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(
                listOf(PointMm(20f, 0f), PointMm(25f, 0f), PointMm(25f, 5f))
            ),
            params = StitchParams(stitchType = StitchType.RUN),
            trimBeforeEntry = true,
            cachedStitches = listOf(
                StitchPoint(20f, 0f, StitchKind.NORMAL, 0),
                StitchPoint(23f, 0f, StitchKind.TRIM, 0),
                StitchPoint(25f, 0f, StitchKind.NORMAL, 0),
                StitchPoint(25f, 5f, StitchKind.NORMAL, 0)
            )
        )
        val dirtyDoc = SampleDesigns.createBlankDesign(1).copy(
            objects = listOf(o1, o2),
            trimOnColorChange = true
        )
        vm.loadDocumentForTest(dirtyDoc)

        // Manual contour draft starting from bottom-right -> rotated automatically to top (0, -25)
        vm.startNewManualContour()
        vm.addManualContourPoint(PointMm(25f, 25f))
        vm.addManualContourPoint(PointMm(-25f, 25f))
        vm.addManualContourPoint(PointMm(0f, -25f))
        vm.applyTopChenilleChainContourStart()

        val afterChainDoc = vm.uiState.value.activeDoc
        val firstObj = afterChainDoc.objects.first()
        assertEquals("chenille_chain_contour_start", firstObj.groupId)
        assertEquals(StitchType.CHENILLE_CHAIN, firstObj.params.stitchType)
        assertEquals(-25f, firstObj.cachedStitches.first().y, 0.1f)
        assertEquals(0, afterChainDoc.buildMachineStitches().count { it.kind == StitchKind.TRIM })
        assertTrue(firstObj.colorIndex != 0)

        // Undo restores original dirty document cleanly
        vm.undo()
        assertEquals(2, vm.uiState.value.activeDoc.objects.size)

        // Standalone excess trim cleanup strips all internal trims + trimOnColorChange & bridges same-color gap
        vm.removeAllExcessTrimsAndConnect()
        val cleaned = vm.uiState.value.activeDoc
        assertEquals(0, cleaned.buildMachineStitches().count { it.kind == StitchKind.TRIM })
        assertTrue(cleaned.objects.any { it.groupId == "auto_connect_bridge" })
    }

    @Test
    fun extractOutlineAndStartPathManipulationWorksEndToEnd() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)
        vm.newBlankDesignTab()

        // Create a merged RawStitchBlock (like an imported DST color block) containing:
        // 1) A fill block near (-10..10, -10..10)
        // 2) A JUMP followed by an outer border outline along y = -28..28, x = -28..28
        val mergedStitches = mutableListOf<StitchPoint>()
        for (row in 0 until 12) {
            val y = -10f + row * 1.6f
            val xs = if (row % 2 == 0) listOf(-10f, -5f, 0f, 5f, 10f) else listOf(10f, 5f, 0f, -5f, -10f)
            for (x in xs) {
                mergedStitches.add(StitchPoint(x, y, StitchKind.NORMAL, 0))
            }
        }
        // Realistic 3.5mm-step outer perimeter border around [-28..28]
        val outlinePts = buildList {
            for (x in -28..28 step 4) add(PointMm(x.toFloat(), -28f))
            for (y in -24..28 step 4) add(PointMm(28f, y.toFloat()))
            for (x in 24 downTo -28 step 4) add(PointMm(x.toFloat(), 28f))
            for (y in 24 downTo -24 step 4) add(PointMm(-28f, y.toFloat()))
        }
        mergedStitches.add(StitchPoint(outlinePts.first().x, outlinePts.first().y, StitchKind.JUMP, 0))
        for (p in outlinePts) {
            mergedStitches.add(StitchPoint(p.x, p.y, StitchKind.NORMAL, 0))
        }

        val mergedObj = EmbroideryObject(
            id = "merged_dst_block",
            name = "Merged Block",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(mergedStitches.filter { it.kind == StitchKind.NORMAL }.map { PointMm(it.x, it.y) }),
            params = StitchParams(stitchType = StitchType.RUN),
            cachedStitches = mergedStitches
        )
        val fillerTail = StitchEngine.regenerate(
            EmbroideryObject(
                id = "tail_fill",
                name = "Tail Fill",
                toolLabel = "Tatami",
                colorIndex = 1,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(40f, -10f), PointMm(55f, -10f), PointMm(55f, 10f), PointMm(40f, 10f))
                ),
                params = StitchParams(stitchType = StitchType.TATAMI)
            )
        )
        val doc = SampleDesigns.createBlankDesign(1).copy(objects = listOf(mergedObj, fillerTail))
        vm.loadDocumentForTest(doc)

        // 1. Activate Extract Outline tool and tap directly on top-right outline point (28, -28)
        vm.selectTool(ToolMode.EXTRACT_OUTLINE)
        vm.extractOutlineAtCanvasPoint(PointMm(27.5f, -27.5f))

        val afterExtract = vm.uiState.value
        assertEquals(ToolMode.SELECT, afterExtract.activeTool)
        assertTrue(afterExtract.dockers.colorObjectList)
        assertTrue(afterExtract.view.showStartEndMarkers)
        assertEquals(3, afterExtract.activeDoc.objects.size)

        val extracted = afterExtract.selectedObject!!
        assertEquals("extracted_outline", extracted.groupId)
        assertEquals(outlinePts.size, extracted.stitchCount)
        assertTrue(!extracted.trimBeforeEntry)
        assertEquals(-28f, extracted.cachedStitches.first().x, 0.1f)
        assertEquals(-28f, extracted.cachedStitches.first().y, 0.1f)
        assertEquals(-28f, extracted.cachedStitches.last().x, 0.1f)
        assertEquals(-24f, extracted.cachedStitches.last().y, 0.1f)

        // Remaining inner fill stays completely intact
        val remainingMerged = afterExtract.activeDoc.objects.first { it.id == "merged_dst_block" }
        assertEquals(60, remainingMerged.stitchCount)

        // 2. Reverse start path -> flips start and end points 1:1 with zero trims added
        vm.reverseSelectedPath(extracted.id)
        val reversed = vm.uiState.value.selectedObject!!
        assertEquals(-28f, reversed.cachedStitches.first().x, 0.1f)
        assertEquals(-24f, reversed.cachedStitches.first().y, 0.1f)
        assertEquals(-28f, reversed.cachedStitches.last().x, 0.1f)
        assertEquals(-28f, reversed.cachedStitches.last().y, 0.1f)
        assertEquals(0, reversed.cachedStitches.count { it.kind == StitchKind.TRIM })
        assertEquals(reversed.cachedStitches.first().y, reversed.entryPoint!!.y, 0.1f)

        // 3. Move to start (index 0) and then move to end (lastIndex)
        vm.moveObjectToDesignStart(reversed.id)
        assertEquals(reversed.id, vm.uiState.value.activeDoc.objects.first().id)
        assertTrue(!vm.uiState.value.activeDoc.objects.first().trimBeforeEntry)

        vm.moveObjectToDesignEnd(reversed.id)
        assertEquals(reversed.id, vm.uiState.value.activeDoc.objects.last().id)

        // 4. Delete extracted outline cleanly, then undo back to restored merged block
        vm.deleteObjectById(reversed.id)
        assertEquals(2, vm.uiState.value.activeDoc.objects.size)
        assertTrue(vm.uiState.value.activeDoc.objects.none { it.id == reversed.id })

        // Undo delete -> moveEnd -> moveStart -> reverse -> extract
        repeat(5) { vm.undo() }
        val restored = vm.uiState.value.activeDoc
        assertEquals(2, restored.objects.size)
        assertEquals(60 + outlinePts.size, restored.objects.first().stitchCount)
    }

    @Test
    fun largeContinuousDstExtractOutlineIsFastAndStopsSlowRedraw() {
        // Simulates a continuous 25,000-stitch imported DST block (dense alternating fill fused into an outer outline)
        val stitches = ArrayList<StitchPoint>(25_000)
        // Dense alternating zigzag rows (24,500 stitches) inside [-25..25, -40..40] with zero jumps
        val fillCount = 24_500
        for (i in 0 until fillCount) {
            val row = i / 100
            val col = i % 100
            val x = if (row % 2 == 0) -25f + col * 0.5f else 25f - col * 0.5f
            val y = -36f + row * (72f / 245f) + (if (i % 2 == 0) -3.0f else 3.0f)
            stitches.add(StitchPoint(x, y, StitchKind.NORMAL, 0))
        }
        // Seamless 500-stitch smooth perimeter border around [-70..70, -70..70]
        // Starting near the end of the fill (70f, 0f)? Keep a <=4mm bridge or start near (-40, 40) -> no, step from last fill (~40, 40) to (44, 40)... Wait: distance from (40,40) to (70,0) is 50mm (>=12.5mm jump)!
        // Connect smoothly at (70f, 0f)? No, let the last fill row end at (40,40), or connect cleanly via short 3mm steps from (40,40) or keep jumpGap < 12.5mm?
        // Actually either a continuous bridge or a seamless start near the fill edge exercises the O(N) prefix-sum split! Let's end fill near (40, 40) and loop a continuous border starting at (44, 40):
        val outlineCount = 500
        for (i in 0 until outlineCount) {
            val angle = Math.PI * 0.75 + (i.toDouble() / outlineCount) * Math.PI * 2.0
            val x = (50.0 * kotlin.math.cos(angle)).toFloat()
            val y = (50.0 * kotlin.math.sin(angle)).toFloat()
            stitches.add(StitchPoint(x, y, StitchKind.NORMAL, 0))
        }

        val blockObj = EmbroideryObject(
            id = "heavy_dst_6a3",
            name = "6A-3 Blue Block",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(stitches.map { PointMm(it.x, it.y) }),
            params = StitchParams(stitchType = StitchType.RUN),
            cachedStitches = stitches
        )
        val doc = SampleDesigns.createBlankDesign(1).copy(objects = listOf(blockObj))

        // 1. Engine O(N) partition & extraction must complete in well under 500ms on 25,000 continuous stitches
        val t0 = System.nanoTime()
        val res = StitchEngine.extractOutlineAtPoint(
            doc = doc,
            pointMm = PointMm(50f, 0f),
            maxToleranceMm = 9.0f,
            arabicUi = true
        )
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertNotNull("Outline extraction must succeed on 25k continuous DST block", res)
        res!!
        assertTrue("Expected fast O(N) extraction under 500ms, took ${elapsedMs}ms", elapsedMs < 500L)
        assertEquals(2, res.doc.objects.size)
        assertTrue(res.extractedStitchesCount in (outlineCount - 8)..(outlineCount + 8))
        assertEquals(fillCount + outlineCount, res.extractedStitchesCount + res.remainingStitchesCount)
        assertEquals(
            "Split object IDs must remain strictly unique",
            res.doc.objects.size,
            res.doc.objects.map { it.id }.distinct().size
        )

        // 2. ViewModel stops Slow Redraw on selectTool(EXTRACT_OUTLINE) & offloads extraction cleanly
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)
        vm.loadDocumentForTest(doc)

        vm.toggleSlowRedraw()
        assertTrue(vm.uiState.value.slowRedraw.active)

        vm.selectTool(ToolMode.EXTRACT_OUTLINE)
        assertTrue("Activating Extract Outline must auto-stop Slow Redraw", !vm.uiState.value.slowRedraw.active)
        assertEquals(ToolMode.EXTRACT_OUTLINE, vm.uiState.value.activeTool)

        vm.toggleSlowRedraw()
        assertTrue(vm.uiState.value.slowRedraw.active)

        vm.extractOutlineAtCanvasPoint(PointMm(50f, 0f))
        assertTrue("Extracting outline must auto-stop Slow Redraw", !vm.uiState.value.slowRedraw.active)
        val deadline = System.currentTimeMillis() + 4_000L
        while (vm.uiState.value.activeDoc.objects.size < 2 && System.currentTimeMillis() < deadline) {
            ShadowLooper.shadowMainLooper().idle()
            Thread.sleep(20)
        }
        ShadowLooper.shadowMainLooper().idle()

        val afterVm = vm.uiState.value
        assertEquals(
            "Expected 2 objects after async extraction (status=${afterVm.statusMessage}, tool=${afterVm.activeTool})",
            2,
            afterVm.activeDoc.objects.size
        )
        assertEquals("extracted_outline", afterVm.selectedObject?.groupId)
        assertEquals(res.extractedStitchesCount, afterVm.selectedObject?.stitchCount)
    }

    @Test
    fun extractedOutlineStartSideTopBottomAndPermanentDeleteWithUndoWorkCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)
        vm.newBlankDesignTab()

        // Closed extracted outline loop starting from the right side (x=30, y=0)
        val circlePts = (0..36).map { idx ->
            val a = (idx.toDouble() / 36.0) * Math.PI * 2.0
            PointMm((30.0 * kotlin.math.cos(a)).toFloat(), (30.0 * kotlin.math.sin(a)).toFloat())
        }
        val closedOutline = EmbroideryObject(
            id = "ext_circle",
            name = "تحديد منزوع 1",
            toolLabel = "Extracted Outline",
            colorIndex = 2,
            geometry = ObjectGeometry.RawStitchBlock(circlePts),
            params = StitchParams(stitchType = StitchType.RUN),
            entryPoint = circlePts.first(),
            exitPoint = circlePts.last(),
            groupId = "extracted_outline",
            cachedStitches = circlePts.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, 2) }
        )
        // Open outline running from top (0, -25) to bottom (0, 25)
        val openPts = listOf(PointMm(0f, -25f), PointMm(8f, 0f), PointMm(0f, 25f))
        val openOutline = EmbroideryObject(
            id = "ext_open",
            name = "تحديد منزوع 2",
            toolLabel = "Extracted Outline",
            colorIndex = 3,
            geometry = ObjectGeometry.OpenShape(openPts),
            params = StitchParams(stitchType = StitchType.RUN),
            entryPoint = openPts.first(),
            exitPoint = openPts.last(),
            groupId = "extracted_outline",
            cachedStitches = openPts.map { StitchPoint(it.x, it.y, StitchKind.NORMAL, 3) }
        )
        val bodyFill = StitchEngine.regenerate(
            EmbroideryObject(
                id = "body_fill",
                name = "Fill",
                toolLabel = "Tatami",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(StitchEngine.createRectangle(-15f, -15f, 15f, 15f)),
                params = StitchParams(stitchType = StitchType.TATAMI)
            )
        )
        val doc = SampleDesigns.createBlankDesign(1).copy(objects = listOf(bodyFill, closedOutline, openOutline))
        vm.loadDocumentForTest(doc)

        // 1. Select closed extracted outline -> Start from Top -> min Y (-30) becomes start & end
        vm.selectObject("ext_circle")
        vm.setSelectedOutlineStartSide(fromTop = true)
        val topStarted = vm.uiState.value.selectedObject!!
        assertEquals(circlePts.size, topStarted.stitchCount)
        assertEquals(-30f, topStarted.cachedStitches.first().y, 0.25f)
        assertEquals(-30f, topStarted.cachedStitches.last().y, 0.25f)
        assertEquals(0, topStarted.cachedStitches.count { it.kind == StitchKind.TRIM })

        // 2. Start from Bottom -> max Y (+30) becomes start & end
        vm.setSelectedOutlineStartSide(fromTop = false)
        val bottomStarted = vm.uiState.value.selectedObject!!
        assertEquals(circlePts.size, bottomStarted.stitchCount)
        assertEquals(30f, bottomStarted.cachedStitches.first().y, 0.25f)
        assertEquals(30f, bottomStarted.cachedStitches.last().y, 0.25f)
        assertEquals(0, bottomStarted.cachedStitches.count { it.kind == StitchKind.TRIM })

        // 3. Open outline: Start Bottom flips entry to y=25; Start Top flips back to y=-25
        vm.selectObject("ext_open")
        vm.setSelectedOutlineStartSide(fromTop = false)
        assertEquals(25f, vm.uiState.value.selectedObject!!.entryPoint!!.y, 0.2f)
        vm.setSelectedOutlineStartSide(fromTop = true)
        assertEquals(-25f, vm.uiState.value.selectedObject!!.entryPoint!!.y, 0.2f)

        // 4. Permanent delete removes extracted outline immediately, and Undo restores it
        vm.deleteObjectById("ext_open")
        assertTrue(vm.uiState.value.activeDoc.objects.none { it.id == "ext_open" })
        assertEquals(2, vm.uiState.value.activeDoc.objects.size)

        vm.undo()
        assertTrue(vm.uiState.value.activeDoc.objects.any { it.id == "ext_open" })
        assertEquals(3, vm.uiState.value.activeDoc.objects.size)
    }

    @Test
    fun localeNumberUtilsParsesArabicDigitsAndFormatsUsDecimalsUnderArabicLocale() {
        val prevLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale("ar", "EG"))
            assertEquals("645.3", com.example.util.LocaleNumberUtils.formatDecimal(645.34f, 1))
            assertEquals(780.5f, com.example.util.LocaleNumberUtils.parseLocalizedFloat("٧٨٠٫٥")!!, 0.01f)
            assertEquals(125.75f, com.example.util.LocaleNumberUtils.parseLocalizedFloat("125,75")!!, 0.01f)
            assertEquals(-42.5f, com.example.util.LocaleNumberUtils.parseLocalizedFloat("−٤٢.٥")!!, 0.01f)
        } finally {
            java.util.Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun dstImportPreservesTopRightStartOriginAndLargeResizePreservesZoomAndAddsStitches() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WilcomViewModel(app)

        // Build a large multi-row Tatami flower design positioned down-left from machine origin (0,0),
        // mimicking a DST file whose machine start point is top-right (0,0) with a lead-in jump to the first flower
        // and ~650mm tall span (exceeding the old 600mm cap).
        val stitches = mutableListOf<StitchPoint>()
        stitches.add(StitchPoint(0f, 0f, StitchKind.JUMP, 0))
        stitches.add(StitchPoint(-95f, 35f, StitchKind.JUMP, 0))

        // Top flower / multi-row alternating Tatami block near (-95..-45, 35..80)
        for (row in 0 until 24) {
            val y = 35f + row * 1.4f
            val xs = if (row % 2 == 0) (-95..-45 step 2) else (-45 downTo -95 step 2)
            for (x in xs) {
                stitches.add(StitchPoint(x.toFloat(), y, StitchKind.NORMAL, 0))
            }
        }
        // Bottom flower in same/next color spanning down to y = +685mm (total height = 650mm)
        stitches.add(StitchPoint(-120f, 640f, StitchKind.JUMP, 1))
        for (row in 0 until 20) {
            val y = 640f + row * 1.8f
            val xs = if (row % 2 == 0) (-120..-60 step 3) else (-60 downTo -120 step 3)
            for (x in xs) {
                stitches.add(StitchPoint(x.toFloat(), y, StitchKind.NORMAL, 1))
            }
        }

        val dstBytes = DstCodec.encodeDst("Tall1024", stitches, colorStops = 2, startAtFirstPoint = false)
        vm.importFileBytes("10-24.dst", dstBytes)
        val importDeadline = System.currentTimeMillis() + 4_000L
        while (vm.uiState.value.activeDoc.name != "10-24.dst" && System.currentTimeMillis() < importDeadline) {
            ShadowLooper.shadowMainLooper().idle()
            Thread.sleep(20)
        }
        ShadowLooper.shadowMainLooper().idle()

        val imported = vm.uiState.value.activeDoc
        assertEquals("10-24.dst", imported.name)
        assertNotNull("Lead-in jump from DST top-right origin (0,0) must be preserved", imported.leadInJumpOffsetMm)

        val firstStitch = imported.currentFirstStitch!!
        val startMarker = imported.effectiveStartPoint!!
        assertTrue(
            "Start marker ($startMarker) should stay top-right of first stitch ($firstStitch)",
            startMarker.x > firstStitch.x + 50f && startMarker.y < firstStitch.y - 20f
        )

        val origBounds = imported.bounds
        assertTrue("Initial height should be > 620mm (actual=${origBounds.height})", origBounds.height > 620f)
        val origStitches = imported.totalStitches
        vm.setZoomAndPan(0.55f, PointMm(0f, 0f))
        val zoomBeforeResize = vm.uiState.value.zoom

        // 1. Enlarge by 1.35x -> height must exceed 800mm (no 600mm cap), stitches increase, zoom unchanged
        vm.resizeDesignOrSelection(scaleX = 1.35f, scaleY = 1.35f, wholeDesign = true, centerAtOrigin = true)
        val growDeadline = System.currentTimeMillis() + 4_000L
        while (vm.uiState.value.activeDoc.bounds.height < 750f && System.currentTimeMillis() < growDeadline) {
            ShadowLooper.shadowMainLooper().idle()
            Thread.sleep(20)
        }
        ShadowLooper.shadowMainLooper().idle()

        val enlarged = vm.uiState.value.activeDoc
        assertEquals(zoomBeforeResize, vm.uiState.value.zoom, 0.001f)
        assertTrue("Enlarged height (${enlarged.bounds.height}) must scale past 600mm", enlarged.bounds.height > 800f)
        assertTrue("Enlarged stitch count (${enlarged.totalStitches}) must exceed original ($origStitches)", enlarged.totalStitches > origStitches + 40)
        val enlargedFirst = enlarged.currentFirstStitch!!
        val enlargedStart = enlarged.effectiveStartPoint!!
        assertTrue(
            "Top-right start origin must remain top-right after enlarge ($enlargedStart vs $enlargedFirst)",
            enlargedStart.x > enlargedFirst.x + 70f && enlargedStart.y < enlargedFirst.y - 30f
        )

        // 2. Shrink by 0.5x -> dimensions halve and stitch count drops realistically while start stays top-right
        vm.resizeDesignOrSelection(scaleX = 0.5f, scaleY = 0.5f, wholeDesign = true, centerAtOrigin = true)
        val shrinkDeadline = System.currentTimeMillis() + 4_000L
        while (vm.uiState.value.activeDoc.bounds.height > 550f && System.currentTimeMillis() < shrinkDeadline) {
            ShadowLooper.shadowMainLooper().idle()
            Thread.sleep(20)
        }
        ShadowLooper.shadowMainLooper().idle()

        val shrunk = vm.uiState.value.activeDoc
        assertEquals(zoomBeforeResize, vm.uiState.value.zoom, 0.001f)
        assertTrue("Shrunk height (${shrunk.bounds.height}) should be roughly half of enlarged (${enlarged.bounds.height})", shrunk.bounds.height < 500f)
        assertTrue("Shrunk stitch count (${shrunk.totalStitches}) must be much less than enlarged (${enlarged.totalStitches})", shrunk.totalStitches < enlarged.totalStitches - 100)
        val shrunkFirst = shrunk.currentFirstStitch!!
        val shrunkStart = shrunk.effectiveStartPoint!!
        assertTrue(
            "Top-right start origin must remain top-right after shrink ($shrunkStart vs $shrunkFirst)",
            shrunkStart.x > shrunkFirst.x + 30f && shrunkStart.y < shrunkFirst.y - 10f
        )
    }

    @Test
    fun rawFillScalingAddsAndRemovesRealRowsAndStitchesWhilePreservingTraversalOrder() {
        val fillStitches = mutableListOf<StitchPoint>()
        for (row in 0 until 20) {
            val y = -10f + row * 0.55f
            val xs = if (row % 2 == 0) (-15..15 step 2) else (15 downTo -15 step 2)
            for (x in xs) {
                fillStitches.add(StitchPoint(x.toFloat(), y, StitchKind.NORMAL, 0))
            }
        }
        val obj = EmbroideryObject(
            id = "raw_tatami_scale",
            name = "Raw Tatami",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(fillStitches.map { PointMm(it.x, it.y) }),
            params = StitchParams(stitchType = StitchType.RUN),
            entryPoint = PointMm(fillStitches.first().x, fillStitches.first().y),
            exitPoint = PointMm(fillStitches.last().x, fillStitches.last().y),
            cachedStitches = fillStitches
        )

        val scaledUp = StitchEngine.scaleObjectWithDensity(obj, sx = 1.4f, sy = 1.6f, pivot = PointMm(0f, 0f))
        assertTrue("Scaling up 1.4x1.6 must add real stitches (${scaledUp.stitchCount} vs ${obj.stitchCount})", scaledUp.stitchCount > (obj.stitchCount * 1.25f).toInt())
        assertTrue("Start point must remain at top edge after scaling up", scaledUp.cachedStitches.first().y < scaledUp.cachedStitches.last().y)

        val scaledDown = StitchEngine.scaleObjectWithDensity(obj, sx = 0.5f, sy = 0.5f, pivot = PointMm(0f, 0f))
        assertTrue("Scaling down 0.5x0.5 must reduce stitches (${scaledDown.stitchCount} vs ${obj.stitchCount})", scaledDown.stitchCount < (obj.stitchCount * 0.85f).toInt())
        assertTrue("Start point must remain at top edge after scaling down", scaledDown.cachedStitches.first().y < scaledDown.cachedStitches.last().y)
    }
}


