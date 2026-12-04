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
}
