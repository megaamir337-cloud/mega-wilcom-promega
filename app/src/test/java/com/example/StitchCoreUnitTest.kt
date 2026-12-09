package com.example

import com.example.engine.DstCodec
import com.example.engine.SampleDesigns
import com.example.engine.StitchEngine
import com.example.engine.ThreadCatalog
import com.example.model.DesignDocument
import com.example.model.EmbroideryObject
import com.example.model.LetteringCurve
import com.example.model.LetteringFontStyle
import com.example.model.MachineStartDirection
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.StartEndMode
import com.example.model.StitchKind
import com.example.model.StitchParams
import com.example.model.StitchPoint
import com.example.model.StitchType
import com.example.util.LocaleNumberUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.hypot

class StitchCoreUnitTest {

    @Test
    fun localeNumberUtilsParsesArabicDigitsAndFormatsUsDecimalsUnderArabicLocale() {
        val prevLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("645.3", LocaleNumberUtils.formatDecimal(645.34f, 1))
            assertEquals(780.5f, LocaleNumberUtils.parseLocalizedFloat("٧٨٠٫٥")!!, 0.01f)
            assertEquals(125.75f, LocaleNumberUtils.parseLocalizedFloat("125,75")!!, 0.01f)
            assertEquals(-42.5f, LocaleNumberUtils.parseLocalizedFloat("−٤٢.٥")!!, 0.01f)
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun dstOriginDecodingPreservesTopRightStartAndLargeResizeScalesBeyond600Mm() {
        val stitches = mutableListOf<StitchPoint>()
        stitches.add(StitchPoint(0f, 0f, StitchKind.JUMP, 0))
        stitches.add(StitchPoint(-95f, 35f, StitchKind.JUMP, 0))

        for (row in 0 until 24) {
            val y = 35f + row * 1.4f
            val xs = if (row % 2 == 0) (-95..-45 step 2) else (-45 downTo -95 step 2)
            for (x in xs) {
                stitches.add(StitchPoint(x.toFloat(), y, StitchKind.NORMAL, 0))
            }
        }
        stitches.add(StitchPoint(-120f, 640f, StitchKind.JUMP, 1))
        for (row in 0 until 20) {
            val y = 640f + row * 1.8f
            val xs = if (row % 2 == 0) (-120..-60 step 3) else (-60 downTo -120 step 3)
            for (x in xs) {
                stitches.add(StitchPoint(x.toFloat(), y, StitchKind.NORMAL, 1))
            }
        }

        val dstBytes = DstCodec.encodeDst("Tall1024", stitches, colorStops = 2, startAtFirstPoint = false)
        val decoded = DstCodec.decodeDstPartsWithOrigins(dstBytes)
        assertTrue(decoded.hadInitialJump)
        val firstNormal = decoded.firstNormalStitch!!
        assertEquals(-95f, firstNormal.x, 0.5f)
        assertEquals(35f, firstNormal.y, 0.5f)

        val objs = decoded.parts.mapIndexed { idx, part ->
            StitchEngine.regenerate(
                EmbroideryObject(
                    id = "part_$idx",
                    name = "Part ${idx + 1}",
                    toolLabel = "DST",
                    colorIndex = ThreadCatalog.importColorIndex(part.colorBlockIndex),
                    geometry = ObjectGeometry.RawStitchBlock(part.stitches),
                    params = StitchParams(stitchType = StitchType.RUN),
                    trimBeforeEntry = idx > 0 && part.colorBlockIndex != decoded.parts[idx - 1].colorBlockIndex
                )
            )
        }
        val rawDoc = DesignDocument(
            id = "tall_dst",
            name = "10-24.dst",
            objects = objs,
            palette = ThreadCatalog.defaultPalette
        )
        val b = rawDoc.bounds
        val leadDist = hypot(firstNormal.x, firstNormal.y)
        assertTrue(leadDist > 50f)
        val centeredDoc = rawDoc.copy(
            objects = objs.map { StitchEngine.translateObjectFast(it, -b.centerX, -b.centerY) },
            leadInJumpOffsetMm = PointMm(-firstNormal.x, -firstNormal.y)
        )

        val centeredFirst = centeredDoc.currentFirstStitch!!
        val startPt = centeredDoc.effectiveStartPoint!!
        assertTrue(startPt.x > centeredFirst.x + 50f && startPt.y < centeredFirst.y - 20f)
        assertTrue("Expected > 620mm height, got ${centeredDoc.bounds.height}", centeredDoc.bounds.height > 620f)

        val enlarged = StitchEngine.resizeDesignObjects(
            doc = centeredDoc,
            targetIds = emptySet(),
            sx = 1.35f,
            sy = 1.35f,
            centerAtOrigin = true
        )
        assertTrue("Enlarged height must exceed 800mm (got ${enlarged.bounds.height})", enlarged.bounds.height > 800f)
        assertTrue("Enlarged stitches must increase (${enlarged.totalStitches} vs ${centeredDoc.totalStitches})", enlarged.totalStitches > centeredDoc.totalStitches + 40)
        val enlargedFirst = enlarged.currentFirstStitch!!
        val enlargedStart = enlarged.effectiveStartPoint!!
        assertTrue(enlargedStart.x > enlargedFirst.x + 70f && enlargedStart.y < enlargedFirst.y - 30f)

        val shrunk = StitchEngine.resizeDesignObjects(
            doc = enlarged,
            targetIds = emptySet(),
            sx = 0.5f,
            sy = 0.5f,
            centerAtOrigin = true
        )
        assertTrue("Shrunk height must halve (${shrunk.bounds.height})", shrunk.bounds.height < 500f)
        assertTrue("Shrunk stitches must decrease (${shrunk.totalStitches} vs ${enlarged.totalStitches})", shrunk.totalStitches < enlarged.totalStitches - 100)
        val shrunkFirst = shrunk.currentFirstStitch!!
        val shrunkStart = shrunk.effectiveStartPoint!!
        assertTrue(shrunkStart.x > shrunkFirst.x + 30f && shrunkStart.y < shrunkFirst.y - 10f)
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

    @Test
    fun wholeSampleDesignScalesUniformlyAndAsymmetricallyWithRealStitchCountChanges() {
        val base = SampleDesigns.createWilcomCrestDesign()
        val baseBounds = base.bounds
        assertTrue(base.totalStitches > 500)

        val enlarged = StitchEngine.resizeDesignObjects(
            doc = base,
            targetIds = emptySet(),
            sx = 1.5f,
            sy = 1.5f,
            centerAtOrigin = true
        )
        assertEquals(baseBounds.width * 1.5f, enlarged.bounds.width, 6f)
        assertEquals(baseBounds.height * 1.5f, enlarged.bounds.height, 6f)
        assertTrue("Enlarging sample design 1.5x must increase stitch count (${enlarged.totalStitches} vs ${base.totalStitches})", enlarged.totalStitches > (base.totalStitches * 1.4f).toInt())

        val shrunk = StitchEngine.resizeDesignObjects(
            doc = base,
            targetIds = emptySet(),
            sx = 0.55f,
            sy = 0.55f,
            centerAtOrigin = true
        )
        assertEquals(baseBounds.width * 0.55f, shrunk.bounds.width, 6f)
        assertEquals(baseBounds.height * 0.55f, shrunk.bounds.height, 6f)
        assertTrue("Shrinking sample design 0.55x must reduce stitch count (${shrunk.totalStitches} vs ${base.totalStitches})", shrunk.totalStitches < (base.totalStitches * 0.7f).toInt())

        val asymmetric = StitchEngine.resizeDesignObjects(
            doc = base,
            targetIds = emptySet(),
            sx = 1.4f,
            sy = 0.75f,
            centerAtOrigin = true
        )
        assertEquals(baseBounds.width * 1.4f, asymmetric.bounds.width, 6f)
        assertEquals(baseBounds.height * 0.75f, asymmetric.bounds.height, 6f)
    }

    @Test
    fun parametricGeometriesShrinkAndEnlargeWithProportionalStitchDensity() {
        val tatamiPoly = StitchEngine.regenerate(
            EmbroideryObject(
                id = "poly_tatami",
                name = "Tatami",
                toolLabel = "Tatami",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-20f, -15f), PointMm(20f, -15f), PointMm(20f, 15f), PointMm(-20f, 15f))
                ),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 0.45f)
            )
        )
        val tatamiUp = StitchEngine.scaleObjectWithDensity(tatamiPoly, 1.5f, 1.5f, PointMm(0f, 0f))
        val tatamiDown = StitchEngine.scaleObjectWithDensity(tatamiPoly, 0.5f, 0.5f, PointMm(0f, 0f))
        assertTrue(StitchEngine.boundsOfObject(tatamiUp).width > StitchEngine.boundsOfObject(tatamiPoly).width * 1.4f)
        assertTrue(tatamiUp.stitchCount > (tatamiPoly.stitchCount * 1.5f).toInt())
        assertTrue(StitchEngine.boundsOfObject(tatamiDown).width < StitchEngine.boundsOfObject(tatamiPoly).width * 0.6f)
        assertTrue(tatamiDown.stitchCount < (tatamiPoly.stitchCount * 0.5f).toInt())

        val closedSatin = StitchEngine.regenerate(
            EmbroideryObject(
                id = "poly_satin",
                name = "ClosedSatin",
                toolLabel = "Satin",
                colorIndex = 1,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-18f, -6f), PointMm(18f, -6f), PointMm(18f, 6f), PointMm(-18f, 6f))
                ),
                params = StitchParams(stitchType = StitchType.SATIN, stitchSpacingMm = 0.4f)
            )
        )
        val closedSatinUp = StitchEngine.scaleObjectWithDensity(closedSatin, 1.5f, 1.5f, PointMm(0f, 0f))
        val closedSatinDown = StitchEngine.scaleObjectWithDensity(closedSatin, 0.5f, 0.5f, PointMm(0f, 0f))
        assertTrue(closedSatinUp.stitchCount > closedSatin.stitchCount)
        assertTrue(closedSatinDown.stitchCount < closedSatin.stitchCount)

        val openRun = StitchEngine.regenerate(
            EmbroideryObject(
                id = "open_run",
                name = "Run",
                toolLabel = "Run",
                colorIndex = 2,
                geometry = ObjectGeometry.OpenShape(
                    listOf(PointMm(-25f, 0f), PointMm(0f, -12f), PointMm(25f, 0f))
                ),
                params = StitchParams(stitchType = StitchType.RUN, stitchLengthMm = 2.5f)
            )
        )
        val openRunUp = StitchEngine.scaleObjectWithDensity(openRun, 1.8f, 1.8f, PointMm(0f, 0f))
        val openRunDown = StitchEngine.scaleObjectWithDensity(openRun, 0.5f, 0.5f, PointMm(0f, 0f))
        assertTrue(openRunUp.stitchCount > openRun.stitchCount)
        assertTrue(openRunDown.stitchCount < openRun.stitchCount)

        val openChenille = StitchEngine.regenerate(
            EmbroideryObject(
                id = "open_chenille",
                name = "Chenille",
                toolLabel = "Chenille",
                colorIndex = 3,
                geometry = ObjectGeometry.OpenShape(
                    listOf(PointMm(-25f, -5f), PointMm(0f, 10f), PointMm(25f, -5f))
                ),
                params = StitchParams(stitchType = StitchType.CHENILLE_MOSS, borderWidthMm = 4.0f)
            )
        )
        val chenilleUp = StitchEngine.scaleObjectWithDensity(openChenille, 1.5f, 1.5f, PointMm(0f, 0f))
        val chenilleDown = StitchEngine.scaleObjectWithDensity(openChenille, 0.5f, 0.5f, PointMm(0f, 0f))
        assertTrue(chenilleUp.params.borderWidthMm > openChenille.params.borderWidthMm)
        assertTrue(chenilleDown.params.borderWidthMm < openChenille.params.borderWidthMm)
        assertTrue(chenilleUp.stitchCount > openChenille.stitchCount)
        assertTrue(chenilleDown.stitchCount < openChenille.stitchCount)

        val column = StitchEngine.regenerate(
            EmbroideryObject(
                id = "col_satin",
                name = "Column",
                toolLabel = "Column",
                colorIndex = 4,
                geometry = ObjectGeometry.ColumnPairs(
                    railA = listOf(PointMm(-20f, -5f), PointMm(0f, -8f), PointMm(20f, -5f)),
                    railB = listOf(PointMm(-20f, 5f), PointMm(0f, 8f), PointMm(20f, 5f))
                ),
                params = StitchParams(stitchType = StitchType.SATIN, stitchSpacingMm = 0.4f)
            )
        )
        val colUp = StitchEngine.scaleObjectWithDensity(column, 1.6f, 1.4f, PointMm(0f, 0f))
        val colDown = StitchEngine.scaleObjectWithDensity(column, 0.5f, 0.5f, PointMm(0f, 0f))
        assertTrue(colUp.stitchCount > column.stitchCount)
        assertTrue(colDown.stitchCount < column.stitchCount)

        val lettering = StitchEngine.regenerate(
            EmbroideryObject(
                id = "letter_abc",
                name = "Text",
                toolLabel = "Lettering",
                colorIndex = 5,
                geometry = ObjectGeometry.LetteringShape(
                    text = "WILCOM",
                    center = PointMm(0f, 0f),
                    heightMm = 14f,
                    spacingMm = 2.0f,
                    fontStyle = LetteringFontStyle.BLOCK,
                    curve = LetteringCurve.STRAIGHT,
                    arcRadiusMm = 40f
                ),
                params = StitchParams(stitchType = StitchType.SATIN, stitchSpacingMm = 0.4f)
            )
        )
        val letterUp = StitchEngine.scaleObjectWithDensity(lettering, 1.6f, 1.6f, PointMm(0f, 0f))
        val letterDown = StitchEngine.scaleObjectWithDensity(lettering, 0.5f, 0.5f, PointMm(0f, 0f))
        assertTrue(StitchEngine.boundsOfObject(letterUp).height > StitchEngine.boundsOfObject(lettering).height * 1.4f)
        assertTrue(letterUp.stitchCount > lettering.stitchCount)
        assertTrue(StitchEngine.boundsOfObject(letterDown).height < StitchEngine.boundsOfObject(lettering).height * 0.65f)
        assertTrue(letterDown.stitchCount < lettering.stitchCount)
    }

    @Test
    fun exportingCenteredTopStartDesignToDstAndDsbStartsAtTopWithoutCenterUpwardJump() {
        val topFlower = StitchEngine.regenerate(
            EmbroideryObject(
                id = "top_flower",
                name = "TopFlower",
                toolLabel = "Open",
                colorIndex = 0,
                geometry = ObjectGeometry.OpenShape(
                    listOf(PointMm(-15f, -260f), PointMm(0f, -250f), PointMm(15f, -240f))
                ),
                params = StitchParams(stitchType = StitchType.RUN, stitchLengthMm = 2.5f)
            )
        )
        val bottomFlower = StitchEngine.regenerate(
            EmbroideryObject(
                id = "bottom_flower",
                name = "BottomFlower",
                toolLabel = "Open",
                colorIndex = 1,
                geometry = ObjectGeometry.OpenShape(
                    listOf(PointMm(-15f, 240f), PointMm(0f, 250f), PointMm(15f, 260f))
                ),
                params = StitchParams(stitchType = StitchType.RUN, stitchLengthMm = 2.5f)
            )
        )
        val doc = DesignDocument(
            id = "top_to_bottom_export",
            name = "TopStart.dst",
            objects = listOf(topFlower, bottomFlower),
            palette = ThreadCatalog.defaultPalette,
            startEndMode = StartEndMode.AUTO_FIRST_LAST,
            leadInJumpOffsetMm = null,
            lockedStartDirection = null
        )

        val stitches = doc.buildMachineStitches()
        val startAtFirstOrigin = doc.startEndMode != StartEndMode.CENTER_HOOP
        assertTrue(startAtFirstOrigin)

        val dstBytes = DstCodec.encodeDst(doc.name, stitches, doc.colorStops, startAtFirstPoint = startAtFirstOrigin)
        val decodedDst = DstCodec.decodeDstPartsWithOrigins(dstBytes)
        assertEquals(0f, decodedDst.firstNormalStitch!!.x, 0.2f)
        assertEquals(0f, decodedDst.firstNormalStitch!!.y, 0.2f)
        assertTrue("DST export must not emit a fake upward jump from (0,0) center", !decodedDst.hadInitialJump)
        assertTrue("First stitch must sit above last stitch (top->bottom)", decodedDst.firstNormalStitch!!.y < decodedDst.lastNormalStitch!!.y)

        val dsbBytes = DstCodec.encodeDsb(doc.name, stitches, doc.colorStops, startAtFirstPoint = startAtFirstOrigin)
        val decodedDsb = DstCodec.decodeDsbPartsWithOrigins(dsbBytes)
        assertEquals(0f, decodedDsb.firstNormalStitch!!.x, 0.2f)
        assertEquals(0f, decodedDsb.firstNormalStitch!!.y, 0.2f)
        assertTrue("DSB export must not emit a fake upward jump from (0,0) center", !decodedDsb.hadInitialJump)
        assertTrue("First stitch must sit above last stitch (top->bottom)", decodedDsb.firstNormalStitch!!.y < decodedDsb.lastNormalStitch!!.y)
    }

    @Test
    fun reorderingStartOrSwitchingModeClearsStaleLeadInJumpOffset() {
        val topObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "t1",
                name = "Top",
                toolLabel = "Open",
                colorIndex = 0,
                geometry = ObjectGeometry.OpenShape(listOf(PointMm(0f, -80f), PointMm(20f, -70f))),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val bottomObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = "b1",
                name = "Bottom",
                toolLabel = "Open",
                colorIndex = 0,
                geometry = ObjectGeometry.OpenShape(listOf(PointMm(0f, 70f), PointMm(20f, 80f))),
                params = StitchParams(stitchType = StitchType.RUN)
            )
        )
        val withOldLeadIn = DesignDocument(
            id = "stale_lead",
            name = "Stale.dst",
            objects = listOf(bottomObj, topObj),
            palette = ThreadCatalog.defaultPalette,
            leadInJumpOffsetMm = PointMm(40f, 90f)
        )

        val reorderedTop = StitchEngine.reorderMachinePath(
            doc = withOldLeadIn,
            direction = MachineStartDirection.TOP_TO_BOTTOM,
            keepColorGrouping = true
        )
        assertEquals(null, reorderedTop.leadInJumpOffsetMm)
        assertTrue(reorderedTop.effectiveStartPoint!!.y < 0f)

        val centerMode = StitchEngine.applyStartEndMode(withOldLeadIn, StartEndMode.CENTER_HOOP)
        assertEquals(null, centerMode.leadInJumpOffsetMm)
        assertEquals(0f, centerMode.effectiveStartPoint!!.x, 0.01f)
        assertEquals(0f, centerMode.effectiveStartPoint!!.y, 0.01f)

        val atLastMode = StitchEngine.applyStartEndMode(withOldLeadIn, StartEndMode.AT_LAST_STITCH)
        assertEquals(null, atLastMode.leadInJumpOffsetMm)
        assertEquals(atLastMode.currentLastStitch!!.x, atLastMode.effectiveStartPoint!!.x, 0.01f)
        assertEquals(atLastMode.currentLastStitch!!.y, atLastMode.effectiveStartPoint!!.y, 0.01f)
    }

    @Test
    fun thinDensityProducesChenilleStitchesAndReducesCountsOnRawAndParametricObjects() {
        val rawPts = mutableListOf<StitchPoint>()
        for (i in 0 until 80) {
            rawPts.add(StitchPoint(x = -30f + i * 0.7f, y = -20f + (i % 5) * 1.2f, kind = StitchKind.NORMAL, colorIndex = 0))
        }
        rawPts.add(StitchPoint(x = -25f, y = 25f, kind = StitchKind.JUMP, colorIndex = 0))
        for (i in 0 until 60) {
            rawPts.add(StitchPoint(x = -25f + i * 0.8f, y = 25f + (i % 4) * 1.2f, kind = StitchKind.NORMAL, colorIndex = 0))
        }
        val rawObj = EmbroideryObject(
            id = "raw_two_islands",
            name = "Raw",
            toolLabel = "DST",
            colorIndex = 0,
            geometry = ObjectGeometry.RawStitchBlock(rawPts.filter { it.kind == StitchKind.NORMAL }.map { PointMm(it.x, it.y) }),
            params = StitchParams(stitchType = StitchType.RUN),
            entryPoint = PointMm(rawPts.first().x, rawPts.first().y),
            exitPoint = PointMm(rawPts.last().x, rawPts.last().y),
            cachedStitches = rawPts
        )

        val thinnedMoss = StitchEngine.thinObjectDensity(
            obj = rawObj,
            reductionPercent = 30f,
            minStitchMm = 0.6f,
            stripUnderlayIfAggressive = true,
            chenilleMode = true,
            targetChenilleType = StitchType.CHENILLE_MOSS
        )
        assertEquals(StitchType.CHENILLE_MOSS, thinnedMoss.params.stitchType)
        assertTrue("Expected reduced moss stitches (${thinnedMoss.stitchCount} vs ${rawObj.stitchCount})", thinnedMoss.stitchCount < rawObj.stitchCount)
        assertTrue("Expected preserved JUMP island separator", thinnedMoss.cachedStitches.any { it.kind == StitchKind.JUMP })
        assertTrue("Expected top-to-bottom order preserved", thinnedMoss.cachedStitches.first().y < thinnedMoss.cachedStitches.last().y)

        val thinnedChain = StitchEngine.thinObjectDensity(
            obj = rawObj,
            reductionPercent = 35f,
            minStitchMm = 0.6f,
            stripUnderlayIfAggressive = true,
            chenilleMode = true,
            targetChenilleType = StitchType.CHENILLE_CHAIN
        )
        assertEquals(StitchType.CHENILLE_CHAIN, thinnedChain.params.stitchType)
        assertTrue("Expected reduced chain stitches (${thinnedChain.stitchCount} vs ${rawObj.stitchCount})", thinnedChain.stitchCount < rawObj.stitchCount)
        assertTrue("Expected preserved JUMP island separator", thinnedChain.cachedStitches.any { it.kind == StitchKind.JUMP })

        val tatamiPoly = StitchEngine.regenerate(
            EmbroideryObject(
                id = "poly_tatami_thin",
                name = "Poly",
                toolLabel = "Fill",
                colorIndex = 0,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-18f, -14f), PointMm(18f, -14f), PointMm(18f, 14f), PointMm(-18f, 14f))
                ),
                params = StitchParams(stitchType = StitchType.TATAMI, stitchSpacingMm = 0.45f)
            )
        )
        val polyThinnedToChenille = StitchEngine.thinObjectDensity(
            obj = tatamiPoly,
            reductionPercent = 30f,
            minStitchMm = 0.55f,
            stripUnderlayIfAggressive = true,
            chenilleMode = true
        )
        assertTrue("Parametric fill thinned must convert to Chenille", polyThinnedToChenille.params.stitchType.isChenille)
        assertTrue(
            "Parametric fill thinned count must drop (${polyThinnedToChenille.stitchCount} vs ${tatamiPoly.stitchCount})",
            polyThinnedToChenille.stitchCount < tatamiPoly.stitchCount
        )
    }

    @Test
    fun sampleDesignsLetteringAndDefaultParamsUseChenilleOnly() {
        assertTrue(StitchParams().stitchType.isChenille)
        assertEquals(listOf(StitchType.CHENILLE_MOSS, StitchType.CHENILLE_CHAIN), StitchType.chenilleEntries)

        val crest = SampleDesigns.createWilcomCrestDesign()
        assertTrue(crest.objects.isNotEmpty())
        assertTrue("All crest objects must use Chenille stitch types", crest.objects.all { it.params.stitchType.isChenille })

        val floral = SampleDesigns.createFloralMotifTemplate()
        assertTrue(floral.objects.isNotEmpty())
        assertTrue("All floral objects must use Chenille stitch types", floral.objects.all { it.params.stitchType.isChenille })

        val letteringChain = StitchEngine.regenerate(
            EmbroideryObject(
                id = "let_chain",
                name = "LetChain",
                toolLabel = "Lettering",
                colorIndex = 0,
                geometry = ObjectGeometry.LetteringShape(
                    text = "AB",
                    center = PointMm(0f, 0f),
                    heightMm = 14f,
                    spacingMm = 2.0f,
                    fontStyle = LetteringFontStyle.BLOCK,
                    curve = LetteringCurve.STRAIGHT,
                    arcRadiusMm = 40f
                ),
                params = StitchParams(stitchType = StitchType.CHENILLE_CHAIN, stitchLengthMm = 2.2f)
            )
        )
        assertTrue("Chenille chain lettering should generate stitches", letteringChain.stitchCount > 20)

        val letteringMoss = StitchEngine.regenerate(
            letteringChain.copy(
                id = "let_moss",
                params = StitchParams(stitchType = StitchType.CHENILLE_MOSS, stitchSpacingMm = 1.05f)
            )
        )
        assertTrue("Chenille moss lettering should generate dense moss stitches", letteringMoss.stitchCount > letteringChain.stitchCount)
    }

    @Test
    fun startupDefaultCrestAndFloralProduceFiniteBoundsAndMachineStitches() {
        val crest = SampleDesigns.createWilcomCrestDesign()
        assertTrue(crest.totalStitches > 50)
        assertTrue(crest.bounds.width.isFinite() && crest.bounds.height.isFinite())
        assertTrue(crest.bounds.centerX.isFinite() && crest.bounds.centerY.isFinite())
        assertTrue(
            crest.objects.all { obj ->
                obj.cachedStitches.all { s -> s.x.isFinite() && s.y.isFinite() }
            }
        )
        val dstBytes = DstCodec.encodeDst(crest.name, crest.buildMachineStitches(), crest.colorStops)
        assertTrue("DST encoding for startup design must produce valid output", dstBytes.size > 512)

        val floral = SampleDesigns.createFloralMotifTemplate()
        assertTrue(floral.totalStitches > 50)
        assertTrue(floral.bounds.width.isFinite() && floral.bounds.height.isFinite())
        assertTrue(
            floral.objects.all { obj ->
                obj.cachedStitches.all { s -> s.x.isFinite() && s.y.isFinite() }
            }
        )
    }
}
