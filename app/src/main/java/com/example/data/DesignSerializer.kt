package com.example.data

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
import com.example.model.StitchParams
import com.example.model.StitchType
import com.example.model.TatamiPattern
import com.example.model.ThreadColor
import com.example.model.UnderlayType
import org.json.JSONArray
import org.json.JSONObject

object DesignSerializer {

    fun toJson(doc: DesignDocument): String {
        val root = JSONObject()
        root.put("id", doc.id)
        root.put("name", doc.name)
        root.put("hoopId", doc.hoopId)
        root.put("fabricId", doc.fabricId)
        root.put("startEndMode", doc.startEndMode.name)
        doc.startAnchor?.let {
            root.put("startX", it.x.toDouble())
            root.put("startY", it.y.toDouble())
        }
        doc.endAnchor?.let {
            root.put("endX", it.x.toDouble())
            root.put("endY", it.y.toDouble())
        }
        doc.leadInJumpOffsetMm?.let {
            root.put("leadJumpX", it.x.toDouble())
            root.put("leadJumpY", it.y.toDouble())
        }
        doc.lockedStartDirection?.let {
            root.put("lockedStartDirection", it.name)
        }
        root.put("trimOnColorChange", doc.trimOnColorChange)
        root.put("updatedAt", doc.updatedAt)

        val paletteArr = JSONArray()
        for (c in doc.palette) {
            paletteArr.put(
                JSONObject().apply {
                    put("index", c.index)
                    put("code", c.code)
                    put("brand", c.brand)
                    put("name", c.name)
                    put("argb", c.argb)
                }
            )
        }
        root.put("palette", paletteArr)

        val objsArr = JSONArray()
        for (obj in doc.objects) {
            val jo = JSONObject()
            jo.put("id", obj.id)
            jo.put("name", obj.name)
            jo.put("toolLabel", obj.toolLabel)
            jo.put("colorIndex", obj.colorIndex)
            jo.put("visible", obj.visible)
            jo.put("locked", obj.locked)
            jo.put("groupId", obj.groupId ?: "")
            jo.put("trimBeforeEntry", obj.trimBeforeEntry)
            obj.entryPoint?.let {
                jo.put("entryX", it.x.toDouble())
                jo.put("entryY", it.y.toDouble())
            }
            obj.exitPoint?.let {
                jo.put("exitX", it.x.toDouble())
                jo.put("exitY", it.y.toDouble())
            }

            jo.put("params", JSONObject().apply {
                put("stitchType", obj.params.stitchType.name)
                put("stitchSpacingMm", obj.params.stitchSpacingMm.toDouble())
                put("stitchLengthMm", obj.params.stitchLengthMm.toDouble())
                put("stitchAngleDeg", obj.params.stitchAngleDeg.toDouble())
                put("pullCompMm", obj.params.pullCompMm.toDouble())
                put("tatamiPattern", obj.params.tatamiPattern.name)
                put("underlay1", obj.params.underlay1.name)
                put("underlay2", obj.params.underlay2.name)
                put("underlayInsetMm", obj.params.underlayInsetMm.toDouble())
                put("satinAutoSplit", obj.params.satinAutoSplit)
                put("satinMaxWidthMm", obj.params.satinMaxWidthMm.toDouble())
                put("borderWidthMm", obj.params.borderWidthMm.toDouble())
                put("reverseStitchPath", obj.params.reverseStitchPath)
                put("minDeadStitchMm", obj.params.minDeadStitchMm.toDouble())
                put("tieInOut", obj.params.tieInOut)
            })

            val geomObj = JSONObject()
            when (val g = obj.geometry) {
                is ObjectGeometry.ClosedShape -> {
                    geomObj.put("type", "closed")
                    geomObj.put("points", encodePoints(g.points))
                }
                is ObjectGeometry.OpenShape -> {
                    geomObj.put("type", "open")
                    geomObj.put("points", encodePoints(g.points))
                }
                is ObjectGeometry.ColumnPairs -> {
                    geomObj.put("type", "column")
                    geomObj.put("railA", encodePoints(g.railA))
                    geomObj.put("railB", encodePoints(g.railB))
                }
                is ObjectGeometry.LetteringShape -> {
                    geomObj.put("type", "lettering")
                    geomObj.put("text", g.text)
                    geomObj.put("cx", g.center.x.toDouble())
                    geomObj.put("cy", g.center.y.toDouble())
                    geomObj.put("heightMm", g.heightMm.toDouble())
                    geomObj.put("spacingMm", g.spacingMm.toDouble())
                    geomObj.put("fontStyle", g.fontStyle.name)
                    geomObj.put("curve", g.curve.name)
                    geomObj.put("arcRadiusMm", g.arcRadiusMm.toDouble())
                    geomObj.put("rotationDeg", g.rotationDeg.toDouble())
                    geomObj.put("widthScale", g.widthScale.toDouble())
                }
                is ObjectGeometry.RawStitchBlock -> {
                    geomObj.put("type", "raw")
                    geomObj.put("stitches", encodePoints(g.stitches))
                }
            }
            jo.put("geometry", geomObj)
            objsArr.put(jo)
        }
        root.put("objects", objsArr)
        return root.toString()
    }

    fun fromJson(json: String): DesignDocument {
        val root = JSONObject(json)
        val paletteArr = root.optJSONArray("palette")
        val palette = if (paletteArr != null && paletteArr.length() > 0) {
            (0 until paletteArr.length()).map { i ->
                val c = paletteArr.getJSONObject(i)
                ThreadColor(
                    index = c.getInt("index"),
                    code = c.getString("code"),
                    brand = c.getString("brand"),
                    name = c.getString("name"),
                    argb = c.getLong("argb")
                )
            }
        } else {
            ThreadCatalog.defaultPalette
        }

        val objsArr = root.optJSONArray("objects") ?: JSONArray()
        val objects = (0 until objsArr.length()).mapNotNull { i ->
            val jo = objsArr.getJSONObject(i)
            val pObj = jo.getJSONObject("params")
            val params = StitchParams(
                stitchType = enumValueOrDefault(pObj.optString("stitchType"), StitchType.TATAMI),
                stitchSpacingMm = pObj.optDouble("stitchSpacingMm", 0.40).toFloat(),
                stitchLengthMm = pObj.optDouble("stitchLengthMm", 4.0).toFloat(),
                stitchAngleDeg = pObj.optDouble("stitchAngleDeg", 45.0).toFloat(),
                pullCompMm = pObj.optDouble("pullCompMm", 0.20).toFloat(),
                tatamiPattern = enumValueOrDefault(pObj.optString("tatamiPattern"), TatamiPattern.STANDARD),
                underlay1 = enumValueOrDefault(pObj.optString("underlay1"), UnderlayType.EDGE_RUN),
                underlay2 = enumValueOrDefault(pObj.optString("underlay2"), UnderlayType.NONE),
                underlayInsetMm = pObj.optDouble("underlayInsetMm", 0.8).toFloat(),
                satinAutoSplit = pObj.optBoolean("satinAutoSplit", true),
                satinMaxWidthMm = pObj.optDouble("satinMaxWidthMm", 7.0).toFloat(),
                borderWidthMm = pObj.optDouble("borderWidthMm", 2.6).toFloat(),
                reverseStitchPath = pObj.optBoolean("reverseStitchPath", false),
                minDeadStitchMm = pObj.optDouble("minDeadStitchMm", 0.0).toFloat(),
                tieInOut = pObj.optBoolean("tieInOut", false)
            )
            val gObj = jo.getJSONObject("geometry")
            val geometry: ObjectGeometry = when (gObj.getString("type")) {
                "closed" -> ObjectGeometry.ClosedShape(decodePoints(gObj.getJSONArray("points")))
                "open" -> ObjectGeometry.OpenShape(decodePoints(gObj.getJSONArray("points")))
                "column" -> ObjectGeometry.ColumnPairs(
                    decodePoints(gObj.getJSONArray("railA")),
                    decodePoints(gObj.getJSONArray("railB"))
                )
                "lettering" -> ObjectGeometry.LetteringShape(
                    text = gObj.getString("text"),
                    center = PointMm(gObj.getDouble("cx").toFloat(), gObj.getDouble("cy").toFloat()),
                    heightMm = gObj.getDouble("heightMm").toFloat(),
                    spacingMm = gObj.getDouble("spacingMm").toFloat(),
                    fontStyle = enumValueOrDefault(gObj.optString("fontStyle"), LetteringFontStyle.BLOCK),
                    curve = enumValueOrDefault(gObj.optString("curve"), LetteringCurve.STRAIGHT),
                    arcRadiusMm = gObj.optDouble("arcRadiusMm", 60.0).toFloat(),
                    rotationDeg = gObj.optDouble("rotationDeg", 0.0).toFloat(),
                    widthScale = gObj.optDouble("widthScale", 1.0).toFloat()
                )
                "raw" -> ObjectGeometry.RawStitchBlock(decodePoints(gObj.getJSONArray("stitches")))
                else -> return@mapNotNull null
            }

            val entryPt = if (jo.has("entryX") && jo.has("entryY")) {
                PointMm(jo.getDouble("entryX").toFloat(), jo.getDouble("entryY").toFloat())
            } else null
            val exitPt = if (jo.has("exitX") && jo.has("exitY")) {
                PointMm(jo.getDouble("exitX").toFloat(), jo.getDouble("exitY").toFloat())
            } else null

            StitchEngine.regenerate(
                EmbroideryObject(
                    id = jo.getString("id"),
                    name = jo.getString("name"),
                    toolLabel = jo.optString("toolLabel", "Shape"),
                    colorIndex = jo.getInt("colorIndex"),
                    geometry = geometry,
                    params = params,
                    entryPoint = entryPt,
                    exitPoint = exitPt,
                    visible = jo.optBoolean("visible", true),
                    locked = jo.optBoolean("locked", false),
                    groupId = jo.optString("groupId").takeIf { it.isNotBlank() },
                    trimBeforeEntry = jo.optBoolean("trimBeforeEntry", false)
                )
            )
        }

        val sAnchor = if (root.has("startX") && root.has("startY")) {
            PointMm(root.getDouble("startX").toFloat(), root.getDouble("startY").toFloat())
        } else null
        val eAnchor = if (root.has("endX") && root.has("endY")) {
            PointMm(root.getDouble("endX").toFloat(), root.getDouble("endY").toFloat())
        } else null

        val leadJumpOffset = if (root.has("leadJumpX") && root.has("leadJumpY")) {
            PointMm(root.getDouble("leadJumpX").toFloat(), root.getDouble("leadJumpY").toFloat())
        } else null
        val lockedDirName = root.optString("lockedStartDirection", "")
        val lockedDir = if (lockedDirName.isNotBlank()) {
            runCatching { MachineStartDirection.valueOf(lockedDirName) }.getOrNull()
        } else null

        return DesignDocument(
            id = root.getString("id"),
            name = root.getString("name"),
            hoopId = root.optString("hoopId", "brother_130x180"),
            fabricId = root.optString("fabricId", "cotton"),
            objects = objects,
            palette = palette,
            startEndMode = enumValueOrDefault(root.optString("startEndMode"), StartEndMode.AUTO_FIRST_LAST),
            startAnchor = sAnchor,
            endAnchor = eAnchor,
            leadInJumpOffsetMm = leadJumpOffset,
            lockedStartDirection = lockedDir,
            trimOnColorChange = root.optBoolean("trimOnColorChange", true),
            updatedAt = root.optLong("updatedAt", System.currentTimeMillis()),
            isDirty = false
        )
    }

    private fun encodePoints(pts: List<PointMm>): JSONArray {
        val arr = JSONArray()
        for (p in pts) {
            arr.put(JSONArray().apply {
                put(p.x.toDouble())
                put(p.y.toDouble())
            })
        }
        return arr
    }

    private fun decodePoints(arr: JSONArray): List<PointMm> {
        return (0 until arr.length()).map { i ->
            val pair = arr.getJSONArray(i)
            PointMm(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat())
        }
    }

    private inline fun <reified T : Enum<T>> enumValueOrDefault(name: String, default: T): T {
        return try {
            enumValueOf<T>(name)
        } catch (_: Exception) {
            default
        }
    }
}
