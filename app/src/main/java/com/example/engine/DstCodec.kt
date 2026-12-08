package com.example.engine

import com.example.model.PointMm
import com.example.model.StitchKind
import com.example.model.StitchPoint
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.hypot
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
        colorStops: Int,
        startAtFirstPoint: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val normalStitches = stitches.filter { it.kind != StitchKind.END }

        val originX = if (startAtFirstPoint && normalStitches.isNotEmpty()) {
            (normalStitches.first().x * 10f).roundToInt()
        } else 0
        val originY = if (startAtFirstPoint && normalStitches.isNotEmpty()) {
            (-normalStitches.first().y * 10f).roundToInt()
        } else 0
        var minX = 0
        var maxX = 0
        var minY = 0
        var maxY = 0
        var curX = originX
        var curY = originY

        val body = ByteArrayOutputStream()
        var lastColor = normalStitches.firstOrNull()?.colorIndex ?: 0
        var emittedCount = 0
        var lastEmittedKind: StitchKind? = null

        for ((idx, pt) in normalStitches.withIndex()) {
            if (pt.colorIndex != lastColor) {
                // Color change command
                body.write(0x00)
                body.write(0x00)
                body.write(0xC3)
                lastColor = pt.colorIndex
                emittedCount++
                lastEmittedKind = StitchKind.COLOR_CHANGE
            }
            // Note: DST Y+ is Up, Canvas Y+ is Down
            val targetX = (pt.x * 10f).roundToInt()
            val targetY = (-pt.y * 10f).roundToInt()
            var dx = targetX - curX
            var dy = targetY - curY

            // Skip redundant zero-delta duplicate normal stitches (only after another NORMAL)
            // or zero-delta consecutive jumps/trims
            if (idx > 0 && dx == 0 && dy == 0) {
                val isDupNormal = pt.kind == StitchKind.NORMAL && lastEmittedKind == StitchKind.NORMAL
                val isDupTravel = (pt.kind == StitchKind.TRIM || pt.kind == StitchKind.JUMP) &&
                    (lastEmittedKind == StitchKind.TRIM || lastEmittedKind == StitchKind.JUMP)
                if (isDupNormal || isDupTravel) {
                    continue
                }
            }

            // Split displacements larger than +/- 121 (12.1 mm) into jump steps
            while (abs(dx) > 121 || abs(dy) > 121) {
                val stepX = dx.coerceIn(-121, 121)
                val stepY = dy.coerceIn(-121, 121)
                writeDstTriplet(body, stepX, stepY, isJump = true)
                curX += stepX
                curY += stepY
                dx -= stepX
                dy -= stepY
                val relStepX = curX - originX
                val relStepY = curY - originY
                minX = min(minX, relStepX)
                maxX = max(maxX, relStepX)
                minY = min(minY, relStepY)
                maxY = max(maxY, relStepY)
                emittedCount++
                lastEmittedKind = StitchKind.JUMP
            }

            writeDstTriplet(body, dx, dy, isJump = pt.kind == StitchKind.JUMP || pt.kind == StitchKind.TRIM)
            curX += dx
            curY += dy
            val relX = curX - originX
            val relY = curY - originY
            minX = min(minX, relX)
            maxX = max(maxX, relX)
            minY = min(minY, relY)
            maxY = max(maxY, relY)
            emittedCount++
            lastEmittedKind = pt.kind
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

    data class DstDecodedDesign(
        val parts: List<DstDecodedPart>,
        val firstNormalStitch: PointMm? = null,
        val lastNormalStitch: PointMm? = null,
        val finalPoint: PointMm = PointMm(0f, 0f),
        val hadInitialJump: Boolean = false,
        val hadTrailingJump: Boolean = false
    )

    fun decodeDstParts(bytes: ByteArray, jumpSplitThresholdMm: Float = 4.5f): List<DstDecodedPart> {
        return decodeDstPartsWithOrigins(bytes, jumpSplitThresholdMm).parts
    }

    /**
     * Decodes a DST file into separate jump-delimited sub-parts grouped by color stop,
     * while preserving exact machine origin (0,0) lead-in jump and trailing stop point metadata.
     */
    fun decodeDstPartsWithOrigins(bytes: ByteArray, jumpSplitThresholdMm: Float = 4.5f): DstDecodedDesign {
        if (bytes.size <= 512) return DstDecodedDesign(emptyList())
        val parts = mutableListOf<DstDecodedPart>()
        var currentStitches = mutableListOf<PointMm>()
        var colorIndex = 0
        var x = 0f
        var y = 0f
        var inJumpChain = false
        var jumpStartX = 0f
        var jumpStartY = 0f
        var firstNormal: PointMm? = null
        var lastNormal: PointMm? = null
        var hadInitialJump = false
        var hadTrailingJump = false

        var i = 512
        while (i + 2 < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            val b2 = bytes[i + 2].toInt() and 0xFF
            i += 3

            if (b0 == 0x00 && b1 == 0x00 && b2 == 0xF3) break
            if ((b2 and 0xC3) == 0xC3) {
                if (currentStitches.isNotEmpty()) {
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
                if (firstNormal == null && (dx != 0 || dy != 0)) {
                    hadInitialJump = true
                } else if (lastNormal != null && (dx != 0 || dy != 0)) {
                    hadTrailingJump = true
                }
                if (!inJumpChain) {
                    inJumpChain = true
                    jumpStartX = x
                    jumpStartY = y
                }
                x = nextX
                y = nextY
            } else {
                if (inJumpChain) {
                    val jumpDist = hypot(x - jumpStartX, y - jumpStartY)
                    if (jumpDist >= jumpSplitThresholdMm && currentStitches.isNotEmpty()) {
                        parts.add(DstDecodedPart(colorIndex, currentStitches))
                        currentStitches = mutableListOf()
                    }
                    inJumpChain = false
                }
                x = nextX
                y = nextY
                val pt = PointMm(x, y)
                if (firstNormal == null) {
                    firstNormal = pt
                }
                lastNormal = pt
                hadTrailingJump = false
                currentStitches.add(pt)
            }
        }
        if (currentStitches.isNotEmpty()) {
            parts.add(DstDecodedPart(colorIndex, currentStitches))
        }
        return DstDecodedDesign(
            parts = parts,
            firstNormalStitch = firstNormal,
            lastNormalStitch = lastNormal,
            finalPoint = PointMm(x, y),
            hadInitialJump = hadInitialJump,
            hadTrailingJump = hadTrailingJump
        )
    }

    fun encodeExp(stitches: List<StitchPoint>, startAtFirstPoint: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        var curX = if (startAtFirstPoint && stitches.isNotEmpty()) {
            (stitches.first().x * 10f).roundToInt()
        } else 0
        var curY = if (startAtFirstPoint && stitches.isNotEmpty()) {
            (-stitches.first().y * 10f).roundToInt()
        } else 0
        var lastColor = stitches.firstOrNull()?.colorIndex ?: 0
        var lastEmittedKind: StitchKind? = null

        for ((idx, pt) in stitches.withIndex()) {
            if (pt.kind == StitchKind.END) break
            if (pt.colorIndex != lastColor) {
                out.write(0x80)
                out.write(0x01)
                out.write(0x00)
                out.write(0x00)
                lastColor = pt.colorIndex
                lastEmittedKind = StitchKind.COLOR_CHANGE
            }
            val tx = (pt.x * 10f).roundToInt()
            val ty = (-pt.y * 10f).roundToInt()
            var dx = tx - curX
            var dy = ty - curY
            if (idx > 0 && dx == 0 && dy == 0) {
                val isDupNormal = pt.kind == StitchKind.NORMAL && lastEmittedKind == StitchKind.NORMAL
                val isDupTravel = (pt.kind == StitchKind.TRIM || pt.kind == StitchKind.JUMP) &&
                    (lastEmittedKind == StitchKind.TRIM || lastEmittedKind == StitchKind.JUMP)
                if (isDupNormal || isDupTravel) {
                    continue
                }
            }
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
                lastEmittedKind = StitchKind.JUMP
            }
            if (pt.kind == StitchKind.JUMP || pt.kind == StitchKind.TRIM) {
                out.write(0x80)
                out.write(0x04)
            }
            out.write(dx and 0xFF)
            out.write(dy and 0xFF)
            curX += dx
            curY += dy
            lastEmittedKind = pt.kind
        }
        out.write(0x80)
        out.write(0x02)
        return out.toByteArray()
    }

    /**
     * Authentic Barudan (.DSB) 512-byte header + 3-byte sign-magnitude encoder.
     * Supports normal stitches (0x80), jumps (0x81), trims (0x87), color/needle stops (0x89..0x97), and end (0xF8).
     */
    fun encodeDsb(
        designName: String,
        stitches: List<StitchPoint>,
        colorStops: Int,
        startAtFirstPoint: Boolean = false,
        trimBeforeColorChange: Boolean = true
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val normalStitches = stitches.filter { it.kind != StitchKind.END }

        val originX = if (startAtFirstPoint && normalStitches.isNotEmpty()) {
            (normalStitches.first().x * 10f).roundToInt()
        } else 0
        val originY = if (startAtFirstPoint && normalStitches.isNotEmpty()) {
            (-normalStitches.first().y * 10f).roundToInt()
        } else 0
        var minX = 0
        var maxX = 0
        var minY = 0
        var maxY = 0
        var curX = originX
        var curY = originY

        val body = ByteArrayOutputStream()
        var lastColor = normalStitches.firstOrNull()?.colorIndex ?: 0
        var needleNumber = 1
        var emittedCount = 0
        var lastEmittedKind: StitchKind? = null

        fun writeDsbRecord(dx: Int, dy: Int, cmdLowBits: Int) {
            var ctrl = 0x80 or (cmdLowBits and 0x1F)
            if (dy < 0) ctrl = ctrl or 0x40
            if (dx < 0) ctrl = ctrl or 0x20
            body.write(ctrl)
            body.write(abs(dy).coerceIn(0, 127))
            body.write(abs(dx).coerceIn(0, 127))
        }

        for ((idx, pt) in normalStitches.withIndex()) {
            val isColorSwitch = pt.colorIndex != lastColor
            if (isColorSwitch) {
                needleNumber = (needleNumber % 15) + 1
                // Barudan optional trim (if not already emitted) + needle/color change
                if (trimBeforeColorChange && lastEmittedKind != StitchKind.TRIM) {
                    writeDsbRecord(0, 0, 0x07)
                    emittedCount++
                }
                writeDsbRecord(0, 0, 0x08 + needleNumber)
                lastColor = pt.colorIndex
                emittedCount++
                lastEmittedKind = StitchKind.COLOR_CHANGE
            }

            // DSB Y+ is Up, Canvas Y+ is Down
            val targetX = (pt.x * 10f).roundToInt()
            val targetY = (-pt.y * 10f).roundToInt()
            var dx = targetX - curX
            var dy = targetY - curY

            if (idx > 0 && dx == 0 && dy == 0) {
                val isDupNormal = pt.kind == StitchKind.NORMAL && lastEmittedKind == StitchKind.NORMAL
                val isDupTravel = (pt.kind == StitchKind.TRIM || pt.kind == StitchKind.JUMP) &&
                    (lastEmittedKind == StitchKind.TRIM || lastEmittedKind == StitchKind.JUMP || lastEmittedKind == StitchKind.COLOR_CHANGE)
                if (isDupNormal || isDupTravel) continue
            }

            if (pt.kind == StitchKind.TRIM) {
                writeDsbRecord(0, 0, 0x07)
                emittedCount++
                if (dx == 0 && dy == 0) {
                    lastEmittedKind = StitchKind.TRIM
                    continue
                }
            }

            // Split displacements larger than +/- 127 (12.7 mm) into jump steps
            while (abs(dx) > 127 || abs(dy) > 127) {
                val stepX = dx.coerceIn(-127, 127)
                val stepY = dy.coerceIn(-127, 127)
                writeDsbRecord(stepX, stepY, 0x01) // JUMP
                curX += stepX
                curY += stepY
                dx -= stepX
                dy -= stepY
                val relStepX = curX - originX
                val relStepY = curY - originY
                minX = min(minX, relStepX)
                maxX = max(maxX, relStepX)
                minY = min(minY, relStepY)
                maxY = max(maxY, relStepY)
                emittedCount++
                lastEmittedKind = StitchKind.JUMP
            }

            val cmd = when (pt.kind) {
                StitchKind.JUMP, StitchKind.TRIM -> 0x01
                else -> 0x00
            }
            writeDsbRecord(dx, dy, cmd)
            curX += dx
            curY += dy
            val relX = curX - originX
            val relY = curY - originY
            minX = min(minX, relX)
            maxX = max(maxX, relX)
            minY = min(minY, relY)
            maxY = max(maxY, relY)
            emittedCount++
            lastEmittedKind = pt.kind
        }

        // Barudan End of Design (0xF8 0x00 0x00)
        body.write(0xF8)
        body.write(0x00)
        body.write(0x00)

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

    fun decodeDsbParts(bytes: ByteArray, jumpSplitThresholdMm: Float = 4.5f): List<DstDecodedPart> {
        return decodeDsbPartsWithOrigins(bytes, jumpSplitThresholdMm).parts
    }

    /**
     * Decodes a Barudan (.DSB) file (with or without a 512-byte ASCII header) into color-grouped,
     * jump-separated parts preserving full stitch fidelity and original machine origin metadata.
     */
    fun decodeDsbPartsWithOrigins(bytes: ByteArray, jumpSplitThresholdMm: Float = 4.5f): DstDecodedDesign {
        if (bytes.size < 6) return DstDecodedDesign(emptyList())
        val hasHeader512 = bytes.size > 512 && (
            (bytes[0] == 'L'.code.toByte() && bytes[1] == 'A'.code.toByte()) ||
                (bytes[512].toInt() and 0x80) != 0
            )
        val startOffset = if (hasHeader512) 512 else 0

        val parts = mutableListOf<DstDecodedPart>()
        var currentStitches = mutableListOf<PointMm>()
        var colorIndex = 0
        var x = 0f
        var y = 0f
        var inJumpChain = false
        var jumpStartX = 0f
        var jumpStartY = 0f
        var firstNormal: PointMm? = null
        var lastNormal: PointMm? = null
        var hadInitialJump = false
        var hadTrailingJump = false

        var i = startOffset
        while (i + 2 < bytes.size) {
            val ctrl = bytes[i].toInt() and 0xFF
            val yMag = bytes[i + 1].toInt() and 0xFF
            val xMag = bytes[i + 2].toInt() and 0xFF
            i += 3

            if ((ctrl and 0x80) == 0) continue
            val cmd = ctrl and 0x1F
            // 0xF8 or cmd == 24 (0x18) marks END
            if (ctrl == 0xF8 || cmd == 0x18) break

            val dySigned = if ((ctrl and 0x40) != 0) -yMag else yMag
            val dxSigned = if ((ctrl and 0x20) != 0) -xMag else xMag
            val nextX = x + dxSigned / 10f
            val nextY = y - dySigned / 10f // invert back to canvas Y-down

            when {
                cmd in 9..23 -> {
                    // Color / needle change
                    if (currentStitches.isNotEmpty()) {
                        parts.add(DstDecodedPart(colorIndex, currentStitches))
                    }
                    currentStitches = mutableListOf()
                    colorIndex++
                    inJumpChain = false
                    x = nextX
                    y = nextY
                }
                cmd == 1 || cmd == 6 || cmd == 7 || cmd == 8 -> {
                    // JUMP / TRIM / STOP
                    if (firstNormal == null && (dxSigned != 0 || dySigned != 0)) {
                        hadInitialJump = true
                    } else if (lastNormal != null && (dxSigned != 0 || dySigned != 0)) {
                        hadTrailingJump = true
                    }
                    if (!inJumpChain) {
                        inJumpChain = true
                        jumpStartX = x
                        jumpStartY = y
                    }
                    x = nextX
                    y = nextY
                }
                else -> {
                    // NORMAL Stitch (cmd == 0)
                    if (inJumpChain) {
                        val jumpDist = hypot(x - jumpStartX, y - jumpStartY)
                        if (jumpDist >= jumpSplitThresholdMm && currentStitches.isNotEmpty()) {
                            parts.add(DstDecodedPart(colorIndex, currentStitches))
                            currentStitches = mutableListOf()
                        }
                        inJumpChain = false
                    }
                    x = nextX
                    y = nextY
                    val pt = PointMm(x, y)
                    if (firstNormal == null) {
                        firstNormal = pt
                    }
                    lastNormal = pt
                    hadTrailingJump = false
                    currentStitches.add(pt)
                }
            }
        }
        if (currentStitches.isNotEmpty()) {
            parts.add(DstDecodedPart(colorIndex, currentStitches))
        }
        return DstDecodedDesign(
            parts = parts,
            firstNormalStitch = firstNormal,
            lastNormalStitch = lastNormal,
            finalPoint = PointMm(x, y),
            hadInitialJump = hadInitialJump,
            hadTrailingJump = hadTrailingJump
        )
    }

    /**
     * Heuristic check to distinguish Barudan .DSB records (bit7=0x80 high across body)
     * from Tajima .DST records after a 512-byte header.
     */
    fun looksLikeDsbBody(bytes: ByteArray, offset: Int = 512): Boolean {
        if (bytes.size <= offset + 9) return false
        var bit7Count = 0
        var checked = 0
        var i = offset
        while (i + 2 < bytes.size && checked < 24) {
            val b0 = bytes[i].toInt() and 0xFF
            if ((b0 and 0x80) != 0) bit7Count++
            checked++
            i += 3
        }
        return checked > 0 && bit7Count == checked
    }

    private const val EMP_MAGIC = "WILCOM_EMP_V1\u0000"

    private fun writeInt32LE(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
        out.write((v shr 16) and 0xFF)
        out.write((v shr 24) and 0xFF)
    }

    private fun readInt32LE(bytes: ByteArray, offset: Int): Int {
        if (offset + 3 >= bytes.size) return 0
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    /**
     * Encodes an authentic Wilcom Studio .EMP binary package containing:
     * - 32-byte binary header (Magic, version, stitch count, color count, width/height x10, payload lengths)
     * - Embedded machine DST stitch stream (compatible with stitch extractors)
     * - Full UTF-8 parametric design JSON (vectors, lettering, thread palette, start/end, lead jumps)
     */
    fun encodeEmp(
        designName: String,
        stitches: List<StitchPoint>,
        colorStops: Int,
        widthMm: Float,
        heightMm: Float,
        designJson: String,
        startAtFirstPoint: Boolean = false
    ): ByteArray {
        val dstBlock = encodeDst(designName, stitches, colorStops, startAtFirstPoint)
        val jsonBytes = designJson.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(EMP_MAGIC.toByteArray(Charsets.US_ASCII)) // 14 bytes
        out.write(0x01) // minor ver
        out.write(0x00) // flags
        writeInt32LE(out, stitches.count { it.kind == StitchKind.NORMAL })
        writeInt32LE(out, colorStops.coerceAtLeast(1))
        writeInt32LE(out, (widthMm * 10f).roundToInt())
        writeInt32LE(out, (heightMm * 10f).roundToInt())
        writeInt32LE(out, dstBlock.size)
        writeInt32LE(out, jsonBytes.size)
        out.write(dstBlock)
        out.write(jsonBytes)
        return out.toByteArray()
    }

    sealed class EmpDecodeResult {
        data class ParametricJson(val json: String) : EmpDecodeResult()
        data class MachineParts(
            val parts: List<DstDecodedPart>,
            val sourceKind: String,
            val decodedDesign: DstDecodedDesign? = null
        ) : EmpDecodeResult()
    }

    /**
     * Decodes .EMP / .EMB files across WILCOM_EMP_V1 containers, UTF-8 JSON packages,
     * 512-byte DSB/DST machine streams, or scans embedded LA: stitch blocks inside third-party binary containers.
     */
    fun decodeEmp(bytes: ByteArray): EmpDecodeResult? {
        if (bytes.size < 8) return null
        val magicPrefix = EMP_MAGIC.toByteArray(Charsets.US_ASCII)
        if (bytes.size > 40 && bytes.copyOfRange(0, magicPrefix.size).contentEquals(magicPrefix)) {
            val dstLen = readInt32LE(bytes, 32)
            val jsonLen = readInt32LE(bytes, 36)
            val dstStart = 40
            val jsonStart = dstStart + dstLen
            if (jsonLen > 0 && jsonStart >= dstStart && jsonStart + jsonLen <= bytes.size) {
                return EmpDecodeResult.ParametricJson(String(bytes, jsonStart, jsonLen, Charsets.UTF_8))
            }
            if (dstLen > 512 && dstStart + dstLen <= bytes.size) {
                val decoded = decodeDstPartsWithOrigins(bytes.copyOfRange(dstStart, dstStart + dstLen))
                if (decoded.parts.isNotEmpty()) {
                    return EmpDecodeResult.MachineParts(decoded.parts, "EMP", decoded)
                }
            }
        }

        // Plain UTF-8 JSON (.emb.json / json .emp)
        val trimmedStart = bytes.firstOrNull { it != ' '.code.toByte() && it != '\n'.code.toByte() && it != '\r'.code.toByte() && it != '\t'.code.toByte() }
        if (trimmedStart == '{'.code.toByte()) {
            return EmpDecodeResult.ParametricJson(bytes.toString(Charsets.UTF_8))
        }

        // Standard 512-byte LA: header (either DSB or DST)
        if (bytes.size > 515 && bytes[0] == 'L'.code.toByte() && bytes[1] == 'A'.code.toByte() && bytes[2] == ':'.code.toByte()) {
            return if (looksLikeDsbBody(bytes, 512)) {
                val decoded = decodeDsbPartsWithOrigins(bytes)
                if (decoded.parts.isNotEmpty()) EmpDecodeResult.MachineParts(decoded.parts, "DSB", decoded) else null
            } else {
                val decoded = decodeDstPartsWithOrigins(bytes)
                if (decoded.parts.isNotEmpty()) EmpDecodeResult.MachineParts(decoded.parts, "DST", decoded) else null
            }
        }

        // Raw Barudan DSB stream without header
        if (looksLikeDsbBody(bytes, 0)) {
            val decoded = decodeDsbPartsWithOrigins(bytes)
            if (decoded.parts.isNotEmpty()) return EmpDecodeResult.MachineParts(decoded.parts, "DSB", decoded)
        }

        // Embedded LA: machine header inside binary container
        for (i in 0 until (bytes.size - 520)) {
            if (bytes[i] == 'L'.code.toByte() && bytes[i + 1] == 'A'.code.toByte() && bytes[i + 2] == ':'.code.toByte()) {
                val slice = bytes.copyOfRange(i, bytes.size)
                val decoded = if (looksLikeDsbBody(slice, 512)) decodeDsbPartsWithOrigins(slice) else decodeDstPartsWithOrigins(slice)
                if (decoded.parts.isNotEmpty()) return EmpDecodeResult.MachineParts(decoded.parts, "EMP", decoded)
            }
        }
        return null
    }
}
