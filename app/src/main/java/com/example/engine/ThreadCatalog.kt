package com.example.engine

import com.example.model.FabricPreset
import com.example.model.HoopSpec
import com.example.model.ThreadColor
import com.example.model.UnderlayType

object ThreadCatalog {

    val defaultPalette: List<ThreadColor> = listOf(
        ThreadColor(0, "1800", "Madeira", "Emerald Black", "أسود فاحم", 0xFF141619),
        ThreadColor(1, "1801", "Madeira", "Super White", "أبيض ناصع", 0xFFFAFBFD),
        ThreadColor(2, "1839", "Madeira", "Christmas Red", "أحمر قرمزي", 0xFFD91E2A),
        ThreadColor(3, "1980", "Madeira", "Imperial Gold", "ذهبي ملكي", 0xFFF2A900),
        ThreadColor(4, "1842", "Madeira", "Royal Blue", "أزرق ملكي", 0xFF1D4ED8),
        ThreadColor(5, "1951", "Madeira", "Emerald Green", "أخضر زمردي", 0xFF059669),
        ThreadColor(6, "1878", "Madeira", "Sunset Orange", "برتقالي غروب", 0xFFF97316),
        ThreadColor(7, "1831", "Madeira", "Deep Violet", "بنفسجي داكن", 0xFF7C3AED),
        ThreadColor(8, "1921", "Madeira", "Turquoise Cyan", "تركواز سماوي", 0xFF06B6D4),
        ThreadColor(9, "1818", "Madeira", "Rose Pink", "وردي زهري", 0xFFEC4899),
        ThreadColor(10, "1860", "Madeira", "Chestnut Brown", "بني كستنائي", 0xFF78350F),
        ThreadColor(11, "1810", "Madeira", "Silver Slate", "فضي رمادي", 0xFF94A3B8)
    )

    val extendedChart: List<ThreadColor> = defaultPalette + listOf(
        ThreadColor(12, "1843", "Isacord", "Navy Blue", "كحلي داكن", 0xFF1E3A8A),
        ThreadColor(13, "1902", "Isacord", "Lemon Yellow", "أصفر ليموني", 0xFFFACC15),
        ThreadColor(14, "1850", "Isacord", "Forest Green", "أخضر غابات", 0xFF14532D),
        ThreadColor(15, "1911", "Isacord", "Burgundy Wine", "نبيتي عنابي", 0xFF881337),
        ThreadColor(16, "1874", "Madeira", "Coral Peach", "مرجاني خوخي", 0xFFFB7185),
        ThreadColor(17, "1940", "Madeira", "Sky Blue", "أزرق سماوي", 0xFF38BDF8),
        ThreadColor(18, "1889", "Madeira", "Lime Neon", "أخضر فسفوري", 0xFF84CC16),
        ThreadColor(19, "1965", "Isacord", "Warm Beige", "بيج دافئ", 0xFFD6B88D),
        ThreadColor(20, "1812", "Isacord", "Charcoal Gray", "رمادي فحمي", 0xFF374151),
        ThreadColor(21, "1972", "Madeira", "Copper Bronze", "نحاسي برونزي", 0xFFB45309),
        ThreadColor(22, "1833", "Madeira", "Magenta", "فوشيا أرجواني", 0xFFC026D3),
        ThreadColor(23, "1899", "Madeira", "Mint Teal", "أخضر نعناعي", 0xFF14B8A6)
    )

    val hoops: List<HoopSpec> = listOf(
        HoopSpec("brother_100x100", "Brother 100×100 mm", "طارة براذر ١٠٠×١٠٠ مم", "Brother", 100f, 100f),
        HoopSpec("tajima_120_round", "Tajima Ø120 mm Round", "طارة تاجيما دائرية ١٢٠ مم", "Tajima", 120f, 120f, isRound = true),
        HoopSpec("brother_130x180", "Brother 130×180 mm", "طارة براذر ١٣٠×١٨٠ مم", "Brother", 130f, 180f),
        HoopSpec("tajima_150x150", "Tajima 150×150 mm", "طارة تاجيما ١٥٠×١٥٠ مم", "Tajima", 150f, 150f),
        HoopSpec("brother_200x200", "Square 200×200 mm", "طارة مربعة ٢٠٠×٢٠٠ مم", "Universal", 200f, 200f),
        HoopSpec("commercial_240x360", "Commercial 240×360 mm", "طارة ماكينة تجارية ٢٤٠×٣٦٠ مم", "Tajima/Barudan", 240f, 360f),
        HoopSpec("cap_130x60", "Cap Frame 130×60 mm", "إطار كاب ١٣٠×٦٠ مم", "Tajima Cap", 130f, 60f)
    )

    val fabricPresets: List<FabricPreset> = listOf(
        FabricPreset(
            id = "cotton",
            name = "Pure Cotton",
            nameAr = "قطن صافي",
            pullCompMm = 0.20f,
            defaultSpacingMm = 0.40f,
            underlay1 = UnderlayType.EDGE_RUN,
            underlay2 = UnderlayType.NONE
        ),
        FabricPreset(
            id = "pique",
            name = "Piqué Polo",
            nameAr = "بيكيه بولو",
            pullCompMm = 0.35f,
            defaultSpacingMm = 0.38f,
            underlay1 = UnderlayType.EDGE_RUN,
            underlay2 = UnderlayType.TATAMI
        ),
        FabricPreset(
            id = "fleece",
            name = "Heavy Fleece",
            nameAr = "ميلتون / صوف",
            pullCompMm = 0.45f,
            defaultSpacingMm = 0.36f,
            underlay1 = UnderlayType.TATAMI,
            underlay2 = UnderlayType.ZIGZAG
        ),
        FabricPreset(
            id = "denim",
            name = "Denim / Canvas",
            nameAr = "جينز / كانفاس",
            pullCompMm = 0.15f,
            defaultSpacingMm = 0.42f,
            underlay1 = UnderlayType.CENTER_RUN,
            underlay2 = UnderlayType.NONE
        ),
        FabricPreset(
            id = "silk",
            name = "Silk / Delicate",
            nameAr = "حرير / ناعم",
            pullCompMm = 0.10f,
            defaultSpacingMm = 0.45f,
            underlay1 = UnderlayType.CENTER_RUN,
            underlay2 = UnderlayType.NONE
        ),
        FabricPreset(
            id = "cap",
            name = "Cap / Buckram",
            nameAr = "كاب صلب",
            pullCompMm = 0.25f,
            defaultSpacingMm = 0.38f,
            underlay1 = UnderlayType.CENTER_RUN,
            underlay2 = UnderlayType.DOUBLE_ZIGZAG
        )
    )

    fun hoopById(id: String): HoopSpec = hoops.find { it.id == id } ?: hoops[2]

    fun fabricById(id: String): FabricPreset = fabricPresets.find { it.id == id } ?: fabricPresets[0]

    /**
     * Distinct, high-contrast thread color indices (avoiding white-on-white default index 1 for 2-color imports)
     * so imported 2-color, 3-color, and multi-color DST files render clearly on any canvas.
     */
    val highContrastImportIndices: List<Int> = listOf(4, 2, 5, 3, 7, 6, 0, 8, 9, 10, 11, 1)

    fun importColorIndex(colorBlockIndex: Int): Int {
        return highContrastImportIndices[colorBlockIndex.coerceAtLeast(0) % highContrastImportIndices.size]
    }
}
