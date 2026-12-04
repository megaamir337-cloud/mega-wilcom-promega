package com.example.engine

import com.example.model.DesignDocument
import com.example.model.EmbroideryObject
import com.example.model.LetteringCurve
import com.example.model.LetteringFontStyle
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.StitchParams
import com.example.model.StitchType
import com.example.model.TatamiPattern
import com.example.model.UnderlayType
import java.util.UUID

object SampleDesigns {

    fun createWilcomCrestDesign(): DesignDocument {
        val shield = listOf(
            PointMm(-36f, -38f),
            PointMm(36f, -38f),
            PointMm(36f, 6f),
            PointMm(24f, 28f),
            PointMm(0f, 44f),
            PointMm(-24f, 28f),
            PointMm(-36f, 6f)
        )

        val shieldFill = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "قاعدة الدرع",
                toolLabel = "تعبئة معقدة",
                colorIndex = 4,
                geometry = ObjectGeometry.ClosedShape(shield),
                params = StitchParams(
                    stitchType = StitchType.TATAMI,
                    stitchSpacingMm = 0.45f,
                    stitchLengthMm = 4.2f,
                    stitchAngleDeg = 45f,
                    pullCompMm = 0.20f,
                    tatamiPattern = TatamiPattern.BRICK,
                    underlay1 = UnderlayType.EDGE_RUN
                )
            )
        )

        val shieldBorder = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "إطار ساتان ذهبي",
                toolLabel = "حد ساتان",
                colorIndex = 3,
                geometry = ObjectGeometry.OpenShape(shield + shield.first()),
                params = StitchParams(
                    stitchType = StitchType.SATIN,
                    stitchSpacingMm = 0.36f,
                    borderWidthMm = 3.2f,
                    underlay1 = UnderlayType.CENTER_RUN
                )
            )
        )

        val centerStar = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "نجمة الشعار",
                toolLabel = "نجمة",
                colorIndex = 1,
                geometry = ObjectGeometry.ClosedShape(
                    StitchEngine.createStar(PointMm(0f, -6f), outerR = 20f, innerR = 8.5f, points = 5)
                ),
                params = StitchParams(
                    stitchType = StitchType.SATIN,
                    stitchSpacingMm = 0.36f,
                    stitchAngleDeg = 90f,
                    satinAutoSplit = true,
                    satinMaxWidthMm = 7.5f,
                    underlay1 = UnderlayType.ZIGZAG
                )
            )
        )

        val innerCrown = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "القلب القرمزي",
                toolLabel = "بيضاوي",
                colorIndex = 2,
                geometry = ObjectGeometry.ClosedShape(
                    StitchEngine.createEllipse(PointMm(0f, -6f), 6.5f, 6.5f, 24)
                ),
                params = StitchParams(
                    stitchType = StitchType.SATIN,
                    stitchSpacingMm = 0.35f,
                    stitchAngleDeg = 0f,
                    underlay1 = UnderlayType.CENTER_RUN
                )
            )
        )

        val bannerText = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "كتابة WILCOM",
                toolLabel = "كتابة",
                colorIndex = 3,
                geometry = ObjectGeometry.LetteringShape(
                    text = "WILCOM",
                    center = PointMm(0f, -54f),
                    heightMm = 11f,
                    spacingMm = 2.0f,
                    fontStyle = LetteringFontStyle.BOLD_BLOCK,
                    curve = LetteringCurve.ARC_UP,
                    arcRadiusMm = 68f
                ),
                params = StitchParams(
                    stitchType = StitchType.SATIN,
                    stitchSpacingMm = 0.36f
                )
            )
        )

        return DesignDocument(
            id = "design_crest_default",
            name = "تصميم١.EMB",
            hoopId = "brother_130x180",
            fabricId = "cotton",
            objects = listOf(shieldFill, shieldBorder, centerStar, innerCrown, bannerText),
            palette = ThreadCatalog.defaultPalette
        )
    }

    fun createBlankDesign(index: Int = 1): DesignDocument = DesignDocument(
        id = UUID.randomUUID().toString(),
        name = "تصميم$index.EMB",
        hoopId = "brother_130x180",
        fabricId = "cotton",
        objects = emptyList(),
        palette = ThreadCatalog.defaultPalette
    )

    fun createFloralMotifTemplate(): DesignDocument {
        val objects = mutableListOf<EmbroideryObject>()
        val petalOffsets = listOf(
            PointMm(0f, -22f) to 90f,
            PointMm(22f, 0f) to 0f,
            PointMm(0f, 22f) to 90f,
            PointMm(-22f, 0f) to 0f
        )
        petalOffsets.forEachIndexed { idx, (pos, angle) ->
            val rx = if (idx % 2 == 0) 11f else 15f
            val ry = if (idx % 2 == 0) 15f else 11f
            objects += StitchEngine.regenerate(
                EmbroideryObject(
                    id = UUID.randomUUID().toString(),
                    name = "بتلة ${idx + 1}",
                    toolLabel = "بيضاوي",
                    colorIndex = 9,
                    geometry = ObjectGeometry.ClosedShape(StitchEngine.createEllipse(pos, rx, ry, 24)),
                    params = StitchParams(
                        stitchType = StitchType.TATAMI,
                        stitchSpacingMm = 0.42f,
                        stitchAngleDeg = angle,
                        tatamiPattern = TatamiPattern.WAVE,
                        underlay1 = UnderlayType.EDGE_RUN
                    )
                )
            )
        }
        objects += StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "ورقة شجر يسرى",
                toolLabel = "تعبئة معقدة",
                colorIndex = 5,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(-10f, 26f), PointMm(-34f, 36f), PointMm(-24f, 48f), PointMm(-8f, 38f))
                ),
                params = StitchParams(stitchType = StitchType.SATIN, stitchAngleDeg = 45f, stitchSpacingMm = 0.38f)
            )
        )
        objects += StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "ورقة شجر يمنى",
                toolLabel = "تعبئة معقدة",
                colorIndex = 5,
                geometry = ObjectGeometry.ClosedShape(
                    listOf(PointMm(10f, 26f), PointMm(34f, 36f), PointMm(24f, 48f), PointMm(8f, 38f))
                ),
                params = StitchParams(stitchType = StitchType.SATIN, stitchAngleDeg = 135f, stitchSpacingMm = 0.38f)
            )
        )
        objects += StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "قلب الزهرة",
                toolLabel = "بيضاوي",
                colorIndex = 3,
                geometry = ObjectGeometry.ClosedShape(StitchEngine.createEllipse(PointMm(0f, 0f), 9f, 9f, 24)),
                params = StitchParams(stitchType = StitchType.SATIN, stitchSpacingMm = 0.35f, stitchAngleDeg = 0f)
            )
        )
        return DesignDocument(
            id = UUID.randomUUID().toString(),
            name = "زهرة.EMB",
            hoopId = "tajima_120_round",
            fabricId = "cotton",
            objects = objects,
            palette = ThreadCatalog.defaultPalette
        )
    }
}
