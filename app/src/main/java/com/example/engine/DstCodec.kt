package com.example.engine

import com.example.model.PointMm
import com.example.model.StitchKind
import com.example.model.StitchPoint
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Authentic Tajima (.DST) and Melco (.EXP) binary embroidery machine file encoder/decoder.
 * DST coordinates are stored in 0.1 mm increments with a 512-byte ASCII header.
 */
object DstCodec {

    fun encodeDst(
        designName: String,
        stitches: List<StitchPoint>,
        colorStops: Int
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val normalStitches = stitches.filter { it.kind != StitchKind.END }

        var minX = 0
        var maxX = 0
        var minY = 0
        var maxY = 0
        var curX = 0
        var curY = 0

        val body = ByteArrayOutputStream()
        var lastColor = normalStitches.firstOrNull()?.colorIndex ?: 0
        var emittedCount = 0

        for (pt in normalStitches) {
            if (pt.colorIndex != lastColor) {
                // Color change command
                body.write(0x00)
                body.write(0x00)
                body.write(0xC3)
                lastColor = pt.colorIndex
                emittedCount++
            }
            // Note: DST Y+ is Up, Canvas Y+ is Down
            val targetX = (pt.x * 10f).roundToInt()
            val targetY = (-pt.y * 10f).roundToInt()
            var dx = targetX - curX
            var dy = targetY - curY

            // Split displacements larger than +/- 121 (12.1 mm) into jump steps
            while (abs(dx) > 121 || abs(dy) > 121) {
                val stepX = dx.coerceIn(-121, 121)
                val stepY = dy.coerceIn(-121, 121)
                writeDstTriplet(body, stepX, stepY, isJump = true)
                curX += stepX
                curY += stepY
                dx -= stepX
                dy -= stepY
                emittedCount++
            }

            writeDstTriplet(body, dx, dy, isJump = pt.kind == StitchKind.JUMP || pt.kind == StitchKind.TRIM)
            curX += dx
            curY += dy
            minX = min(minX, curX)
            maxX = max(maxX, curX)
            minY = min(minY, curY)
            maxY = max(maxY, curY)
            emittedCount++
        }

        // End of design marker
        body.write(0x00)
        body.write(0x00)
        body.write(0xF3)

        val safeName = designName.replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(16).padEnd(16, ' ')
        val headerText = buildString {
            append("LA:").append(safeName).append("\r")
            append("ST:").append(emittedCount.toString().padStart(7, ' ')).append("\r")
            append("CO:").append(colorStops.coerceAtLeast(1).toString().padStart(3, ' ')).append("\r")
            append("+X:").append(maxX.coerceAtLeast(0).toString().padStart(5, ' ')).append("\r")
            append("-X:").append(abs(minX).toString().padStart(5, ' ')).append("\r")
            append("+Y:").append(maxY.coerceAtLeast(0).toString().padStart(5, ' ')).append("\r")
            append("-Y:").append(abs(minY).toString().padStart(5, ' ')).append("\r")
            append("AX:+    0\r")
            append("AY:+    0\r")
            append("MX:+    0\r")
            append("MY:+    0\r")
            append("PD:******\r")
            append(0x1A.toChar())
        }
        val headerBytes = headerText.toByteArray(Charsets.US_ASCII)
        out.write(headerBytes, 0, min(headerBytes.size, 512))
        for (i in headerBytes.size until 512) {
            out.write(0x20)
        }
        out.write(body.toByteArray())
        return out.toByteArray()
    }

    private fun writeDstTriplet(out: ByteArrayOutputStream, dxIn: Int, dyIn: Int, isJump: Boolean) {
        var dx = dxIn
        var dy = dyIn
        var b0 = 0
        var b1 = 0
        var b2 = 0x03 // set bits 0 & 1

        if (dx >= 41) { b2 = b2 or 0x04; dx -= 81 }
        if (dx <= -41) { b2 = b2 or 0x08; dx += 81 }
        if (dx >= 14) { b1 = b1 or 0x04; dx -= 27 }
        if (dx <= -14) { b1 = b1 or 0x08; dx += 27 }
        if (dx >= 5) { b0 = b0 or 0x04; dx -= 9 }
        if (dx <= -5) { b0 = b0 or 0x08; dx += 9 }
        if (dx >= 2) { b1 = b1 or 0x01; dx -= 3 }
        if (dx <= -2) { b1 = b1 or 0x02; dx += 3 }
        if (dx >= 1) { b0 = b0 or 0x01; dx -= 1 }
        if (dx <= -1) { b0 = b0 or 0x02; dx += 1 }

        if (dy >= 41) { b2 = b2 or 0x20; dy -= 81 }
        if (dy <= -41) { b2 = b2 or 0x10; dy += 81 }
        if (dy >= 14) { b1 = b1 or 0x20; dy -= 27 }
        if (dy <= -14) { b1 = b1 or 0x10; dy += 27 }
        if (dy >= 5) { b0 = b0 or 0x20; dy -= 9 }
        if (dy <= -5) { b0 = b0 or 0x10; dy += 9 }
        if (dy >= 2) { b1 = b1 or 0x80; dy -= 3 }
        if (dy <= -2) { b1 = b1 or 0x40; dy += 3 }
        if (dy >= 1) { b0 = b0 or 0x80; dy -= 1 }
        if (dy <= -1) { b0 = b0 or 0x40; dy += 1 }

        if (isJump) {
            b2 = b2 or 0x80
        }
        out.write(b0)
        out.write(b1)
        out.write(b2)
    }

    fun decodeDst(bytes: ByteArray): List<List<PointMm>> {
        if (bytes.size <= 512) return emptyList()
        val blocks = mutableListOf<MutableList<PointMm>>()
        var currentBlock = mutableListOf<PointMm>()
        var x = 0f
        var y = 0f

        var i = 512
        while (i + 2 < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            val b2 = bytes[i + 2].toInt() and 0xFF
            i += 3

            if (b0 == 0x00 && b1 == 0x00 && b2 == 0xF3) break
            if ((b2 and 0xC3) == 0xC3) {
                if (currentBlock.isNotEmpty()) {
                    blocks.add(currentBlock)
                    currentBlock = mutableListOf()
                }
                continue
            }

            var dx = 0
            var dy = 0
            if ((b0 and 0x01) != 0) dx += 1
            if ((b0 and 0x02) != 0) dx -= 1
            if ((b0 and 0x04) != 0) dx += 9
            if ((b0 and 0x08) != 0) dx -= 9
            if ((b1 and 0x01) != 0) dx += 3
            if ((b1 and 0x02) != 0) dx -= 3
            if ((b1 and 0x04) != 0) dx += 27
            if ((b1 and 0x08) != 0) dx -= 27
            if ((b2 and 0x04) != 0) dx += 81
            if ((b2 and 0x08) != 0) dx -= 81

            if ((b0 and 0x80) != 0) dy += 1
            if ((b0 and 0x40) != 0) dy -= 1
            if ((b0 and 0x20) != 0) dy += 9
            if ((b0 and 0x10) != 0) dy -= 9
            if ((b1 and 0x80) != 0) dy += 3
            if ((b1 and 0x40) != 0) dy -= 3
            if ((b1 and 0x20) != 0) dy += 27
            if ((b1 and 0x10) != 0) dy -= 27
            if ((b2 and 0x20) != 0) dy += 81
            if ((b2 and 0x10) != 0) dy -= 81

            x += dx / 10f
            y -= dy / 10f // invert back to canvas Y down
            currentBlock.add(PointMm(x, y))
        }
        if (currentBlock.isNotEmpty()) blocks.add(currentBlock)
        return blocks
    }

    data class DstDecodedPart(
        val colorBlockIndex: Int,
        val stitches: List<PointMm>
    )

    /**
     * Decodes a DST file into separate jump-delimited sub-parts grouped by color stop,
     * allowing users to select, move, or delete individual motifs inside a single color layer.
     */
    fun decodeDstParts(bytes: ByteArray, jumpSplitThresholdMm: Float = 4.5f): List<DstDecodedPart> {
        if (bytes.size <= 512) return emptyList()
        val parts = mutableListOf<DstDecodedPart>()
        var currentStitches = mutableListOf<PointMm>()
        var colorIndex = 0
        var x = 0f
        var y = 0f
        var inJumpChain = false
        var jumpStartX = 0f
        var jumpStartY = 0f

        var i = 512
        while (i + 2 < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            val b2 = bytes[i + 2].toInt() and 0xFF
            i += 3

            if (b0 == 0x00 && b1 == 0x00 && b2 == 0xF3) break
            if ((b2 and 0xC3) == 0xC3) {
                if (currentStitches.size >= 2) {
                    parts.add(DstDecodedPart(colorIndex, currentStitches))
                }
                currentStitches = mutableListOf()
                colorIndex++
                inJumpChain = false
                continue
            }

            var dx = 0
            var dy = 0
            if ((b0 and 0x01) != 0) dx += 1
            if ((b0 and 0x02) != 0) dx -= 1
            if ((b0 and 0x04) != 0) dx += 9
            if ((b0 and 0x08) != 0) dx -= 9
            if ((b1 and 0x01) != 0) dx += 3
            if ((b1 and 0x02) != 0) dx -= 3
            if ((b1 and 0x04) != 0) dx += 27
            if ((b1 and 0x08) != 0) dx -= 27
            if ((b2 and 0x04) != 0) dx += 81
            if ((b2 and 0x08) != 0) dx -= 81

            if ((b0 and 0x80) != 0) dy += 1
            if ((b0 and 0x40) != 0) dy -= 1
            if ((b0 and 0x20) != 0) dy += 9
            if ((b0 and 0x10) != 0) dy -= 9
            if ((b1 and 0x80) != 0) dy += 3
            if ((b1 and 0x40) != 0) dy -= 3
            if ((b1 and 0x20) != 0) dy += 27
            if ((b1 and 0x10) != 0) dy -= 27
            if ((b2 and 0x20) != 0) dy += 81
            if ((b2 and 0x10) != 0) dy -= 81

            val isJump = (b2 and 0x80) != 0
            val nextX = x + dx / 10f
            val nextY = y - dy / 10f

            if (isJump) {
                if (!inJumpChain) {
                    inJumpChain = true
                    jumpStartX = x
                    jumpStartY = y
                }
                x = nextX
                y = nextY
            } else {
                if (inJumpChain) {
                    val jumpDist = kotlin.math.hypot(x - jumpStartX, y - jumpStartY)
                    if (jumpDist >= jumpSplitThresholdMm && currentStitches.size >= 2) {
                        parts.add(DstDecodedPart(colorIndex, currentStitches))
                        currentStitches = mutableListOf()
                    }
                    inJumpChain = false
                }
                x = nextX
                y = nextY
                currentStitches.add(PointMm(x, y))
            }
        }
        if (currentStitches.size >= 2) {
            parts.add(DstDecodedPart(colorIndex, currentStitches))
        }
        return parts
    }

    fun encodeExp(stitches: List<StitchPoint>): ByteArray {
        val out = ByteArrayOutputStream()
        var curX = 0
        var curY = 0
        var lastColor = stitches.firstOrNull()?.colorIndex ?: 0

        for (pt in stitches) {
            if (pt.kind == StitchKind.END) break
            if (pt.colorIndex != lastColor) {
                out.write(0x80)
                out.write(0x01)
                out.write(0x00)
                out.write(0x00)
                lastColor = pt.colorIndex
            }
            val tx = (pt.x * 10f).roundToInt()
            val ty = (-pt.y * 10f).roundToInt()
            var dx = tx - curX
            var dy = ty - curY
            while (abs(dx) > 127 || abs(dy) > 127) {
                val sx = dx.coerceIn(-127, 127)
                val sy = dy.coerceIn(-127, 127)
                out.write(0x80)
                out.write(0x04)
                out.write(sx and 0xFF)
                out.write(sy and 0xFF)
                curX += sx
                curY += sy
                dx -= sx
                dy -= sy
            }
            if (pt.kind == StitchKind.JUMP || pt.kind == StitchKind.TRIM) {
                out.write(0x80)
                out.write(0x04)
            }
            out.write(dx and 0xFF)
            out.write(dy and 0xFF)
            curX += dx
            curY += dy
        }
        out.write(0x80)
        out.write(0x02)
        return out.toByteArray()
    }
}
