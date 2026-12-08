package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DesignEntity
import com.example.engine.StitchEngine
import com.example.engine.ThreadCatalog
import com.example.model.DesignDocument
import com.example.model.LeadInJumpDirection
import com.example.model.LetteringCurve
import com.example.model.LetteringFontStyle
import com.example.model.MachineStartDirection
import com.example.model.QuickStitchPreset
import com.example.model.RectMm
import com.example.model.StartEndMode
import com.example.model.StitchType
import com.example.model.ThreadColor
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCobalt
import com.example.ui.theme.StudioHoopRed
import com.example.ui.theme.StudioSelectGreen
import com.example.util.LocaleNumberUtils
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun LetteringDialog(
    arabicUi: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Float, Float, LetteringFontStyle, LetteringCurve, Float, StitchType) -> Unit
) {
    var text by remember { mutableStateOf("WILCOM") }
    var heightMm by remember { mutableFloatStateOf(12f) }
    var spacingMm by remember { mutableFloatStateOf(2.0f) }
    var fontStyle by remember { mutableStateOf(LetteringFontStyle.BLOCK) }
    var curve by remember { mutableStateOf(LetteringCurve.STRAIGHT) }
    var arcRadius by remember { mutableFloatStateOf(65f) }
    var stitchType by remember { mutableStateOf(StitchType.CHENILLE_CHAIN) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "أداة الكتابة بالتطريز" else "Embroidery Lettering") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(if (arabicUi) "النص (A-Z, 0-9)" else "Text (A-Z, 0-9)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(if (arabicUi) "نمط الخط" else "Font Style", style = MaterialTheme.typography.titleSmall)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LetteringFontStyle.entries.forEach { fs ->
                        ChoiceChip(label = if (arabicUi) fs.labelAr else fs.label, selected = fontStyle == fs) { fontStyle = fs }
                    }
                }
                Text(if (arabicUi) "مسار الخط" else "Baseline Curve", style = MaterialTheme.typography.titleSmall)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LetteringCurve.entries.forEach { c ->
                        ChoiceChip(label = if (arabicUi) c.labelAr else c.label, selected = curve == c) { curve = c }
                    }
                }
                Text("${if (arabicUi) "الارتفاع" else "Height"}: ${heightMm.roundToInt()} mm", style = MaterialTheme.typography.bodySmall)
                Slider(value = heightMm, onValueChange = { heightMm = it }, valueRange = 6f..40f)

                Text("${if (arabicUi) "تباعد الحروف" else "Letter Spacing"}: ${"%.1f".format(spacingMm)} mm", style = MaterialTheme.typography.bodySmall)
                Slider(value = spacingMm, onValueChange = { spacingMm = it }, valueRange = 0.5f..8f)

                if (curve != LetteringCurve.STRAIGHT) {
                    Text("${if (arabicUi) "نصف قطر القوس" else "Arc Radius"}: ${arcRadius.roundToInt()} mm", style = MaterialTheme.typography.bodySmall)
                    Slider(value = arcRadius, onValueChange = { arcRadius = it }, valueRange = 30f..140f)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(if (arabicUi) "سلسلة (شنيط)" else "Chain", stitchType == StitchType.CHENILLE_CHAIN) { stitchType = StitchType.CHENILLE_CHAIN }
                    ChoiceChip(if (arabicUi) "موس (شنيط)" else "Moss", stitchType == StitchType.CHENILLE_MOSS) { stitchType = StitchType.CHENILLE_MOSS }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(text, heightMm, spacingMm, fontStyle, curve, arcRadius, stitchType) }) {
                Text(if (arabicUi) "إنشاء الغرز" else "Generate")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun MonogramDialog(
    arabicUi: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Int, Float) -> Unit
) {
    var initials by remember { mutableStateOf("W E") }
    var frameStyle by remember { mutableIntStateOf(0) }
    var heightMm by remember { mutableFloatStateOf(18f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "تصميم مونوجرام" else "Monogramming") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = initials,
                    onValueChange = { initials = it.take(3) },
                    label = { Text(if (arabicUi) "الأحرف (1-3)" else "Initials (1–3)") },
                    singleLine = true
                )
                Text(if (arabicUi) "إطار المونوجرام" else "Ornamental Frame", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(if (arabicUi) "دائري" else "Circle", frameStyle == 0) { frameStyle = 0 }
                    ChoiceChip(if (arabicUi) "معين" else "Diamond", frameStyle == 1) { frameStyle = 1 }
                    ChoiceChip(if (arabicUi) "مستطيل" else "Crest", frameStyle == 2) { frameStyle = 2 }
                }
                Text("${if (arabicUi) "الحجم" else "Height"}: ${heightMm.roundToInt()} mm", style = MaterialTheme.typography.bodySmall)
                Slider(value = heightMm, onValueChange = { heightMm = it }, valueRange = 10f..35f)
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(initials.replace(" ", ""), frameStyle, heightMm) }) {
                Text(if (arabicUi) "إضافة" else "Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun ProductionWorksheetDialog(
    doc: DesignDocument,
    arabicUi: Boolean,
    onDismiss: () -> Unit,
    onExportDst: () -> Unit,
    onExportDsb: () -> Unit = {},
    onExportEmp: () -> Unit = {}
) {
    val hoop = ThreadCatalog.hoopById(doc.hoopId)
    val b = doc.bounds
    val fitsHoop = b.width <= hoop.widthMm && b.height <= hoop.heightMm
    val estMinutes = (doc.totalStitches / 750f).coerceAtLeast(0.1f)
    val threadMeters = (doc.totalStitches * 0.0045f)
    val colorMap = doc.palette.associateBy { it.index }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "ورقة الإنتاج والتشغيل" else "Wilcom Production Worksheet") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InfoLine(if (arabicUi) "اسم التصميم" else "Design Name", doc.name)
                InfoLine(if (arabicUi) "إجمالي الغرز" else "Stitches", "${doc.totalStitches}")
                InfoLine(if (arabicUi) "عدد الألوان" else "Color Stops", "${doc.colorStops}")
                InfoLine(if (arabicUi) "الأبعاد (مم)" else "Dimensions", "%.1f × %.1f ${if (arabicUi) "مم" else "mm"}".format(b.width, b.height))
                InfoLine(
                    if (arabicUi) "الطارة" else "Hoop",
                    "${if (arabicUi) hoop.nameAr else hoop.name} (${if (fitsHoop) (if (arabicUi) "مناسب" else "OK") else (if (arabicUi) "أكبر من الطارة" else "EXCEEDS")})"
                )
                InfoLine(
                    if (arabicUi) "الزمن التقديري" else "Est. Machine Time (750 SPM)",
                    "%.1f ${if (arabicUi) "دقيقة" else "min"}".format(estMinutes)
                )
                InfoLine(
                    if (arabicUi) "استهلاك الخيط" else "Est. Thread Usage",
                    "%.1f ${if (arabicUi) "متر" else "m"}".format(threadMeters)
                )

                HorizontalDivider()
                Text(if (arabicUi) "تسلسل الألوان:" else "Color Film Sequence:", style = MaterialTheme.typography.titleSmall)
                doc.objects.filter { it.visible }.forEachIndexed { idx, obj ->
                    val t = colorMap[obj.colorIndex]
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(t?.argb ?: 0xFF000000))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${idx + 1}. ${t?.code ?: ""} ${obj.name}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(if (arabicUi) "${obj.stitchCount} غرزة" else "${obj.stitchCount} st", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Button(onClick = { onDismiss(); onExportDst() }) {
                    Text(if (arabicUi) "تصدير .DST" else "Export .DST")
                }
                FilledTonalButton(onClick = { onDismiss(); onExportDsb() }) {
                    Text(if (arabicUi) "تصدير .DSB" else "Export .DSB")
                }
                FilledTonalButton(onClick = { onDismiss(); onExportEmp() }) {
                    Text(if (arabicUi) "تصدير .EMP" else "Export .EMP")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun HoopSelectionDialog(
    currentHoopId: String,
    arabicUi: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "اختيار طارة الماكينة" else "Select Embroidery Hoop") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(ThreadCatalog.hoops) { hoop ->
                    val active = hoop.id == currentHoopId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(hoop.id); onDismiss() },
                        color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (arabicUi) hoop.nameAr else hoop.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = hoop.brand,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "OK") } }
    )
}

@Composable
fun FabricAssistantDialog(
    currentFabricId: String,
    arabicUi: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "مساعد القماش التلقائي" else "Auto Fabric Assistant") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(ThreadCatalog.fabricPresets) { fab ->
                    val active = fab.id == currentFabricId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(fab.id); onDismiss() },
                        color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (arabicUi) fab.nameAr else fab.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (arabicUi) {
                                    "تعويض شد: ${fab.pullCompMm} مم • ${fab.underlay1.labelAr}"
                                } else {
                                    "Pull Comp: ${fab.pullCompMm}mm • ${fab.underlay1.label}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "OK") } }
    )
}

@Composable
fun SavedDesignsDialog(
    designs: List<DesignEntity>,
    arabicUi: Boolean,
    onOpenSaved: (String) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onOpenFloralTemplate: () -> Unit,
    onImportExternalFile: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "التصاميم المحفوظة والقوالب" else "Saved Designs & Templates") },
        text = {
            Column(modifier = Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = { onDismiss(); onOpenFloralTemplate() }, modifier = Modifier.weight(1f)) {
                        Text(if (arabicUi) "قالب وردة" else "Floral Sample")
                    }
                    FilledTonalButton(onClick = { onDismiss(); onImportExternalFile() }, modifier = Modifier.weight(1f)) {
                        Text(if (arabicUi) "فتح .DST/.DSB/.EMP" else "Import Machine File")
                    }
                }
                HorizontalDivider()
                if (designs.isEmpty()) {
                    Text(
                        text = if (arabicUi) "لا توجد تصاميم محفوظة بعد." else "No saved designs in library yet. Use File -> Save Design.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(designs, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSaved(item.id); onDismiss() }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                                    Text(
                                        if (arabicUi) {
                                            "${item.totalStitches} غرزة • %.0f×%.0f مم".format(item.widthMm, item.heightMm)
                                        } else {
                                            "${item.totalStitches} st • %.0f×%.0f mm".format(item.widthMm, item.heightMm)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteSaved(item.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = if (arabicUi) "حذف" else "Delete")
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") } }
    )
}

@Composable
fun ThreadChartPickerDialog(
    arabicUi: Boolean,
    onAddThread: (ThreadColor) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "كتالوج خيوط Madeira & Isacord" else "Thread Chart (Madeira / Isacord)") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(ThreadCatalog.extendedChart) { thread ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAddThread(thread); onDismiss() }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(thread.argb))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "${thread.brand} ${thread.code} — ${if (arabicUi) thread.nameAr else thread.name}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") } }
    )
}

@Composable
fun BackdropActionDialog(
    bitmap: Bitmap,
    arabicUi: Boolean,
    onPlaceBackdropOnly: () -> Unit,
    onAutoDigitize: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "تحويل الصورة إلى تطريز" else "Image Backdrop & Auto-Digitize") },
        text = {
            Text(
                text = if (arabicUi) {
                    "تم اختيار صورة (${bitmap.width}×${bitmap.height}). هل تريد وضعها كخلفية للشف والرسم فوقها، أم تحويلها تلقائياً إلى غرز موس شنيط؟"
                } else {
                    "Image loaded (${bitmap.width}×${bitmap.height}). Place it as a tracing backdrop behind the grid, or run Auto-Digitize to convert color regions into Chenille Moss stitches?"
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(onClick = { onAutoDigitize(); onDismiss() }) {
                Text(if (arabicUi) "تحويل تلقائي لغرز" else "Auto-Digitize")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPlaceBackdropOnly(); onDismiss() }) {
                    Text(if (arabicUi) "خلفية للرسم" else "Trace Backdrop")
                }
                TextButton(onClick = onDismiss) {
                    Text(if (arabicUi) "إلغاء" else "Cancel")
                }
            }
        }
    )
}

@Composable
fun ThinDensityDialog(
    doc: DesignDocument,
    hasSelection: Boolean,
    selectedStitchesCount: Int,
    arabicUi: Boolean,
    preselectedColorIndex: Int? = null,
    onConfirm: (reductionPercent: Float, minStitchMm: Float, stripUnderlay: Boolean, wholeDesign: Boolean, targetColorIndex: Int?, targetChenilleType: StitchType?) -> Unit,
    onDismiss: () -> Unit
) {
    val activeColors = remember(doc.objects, doc.palette) {
        val colorMap = doc.palette.associateBy { it.index }
        doc.objects.groupBy { it.colorIndex }.map { (idx, objs) ->
            Triple(idx, colorMap[idx], objs.sumOf { it.stitchCount })
        }
    }
    var reductionPercent by remember { mutableFloatStateOf(20f) }
    var minStitchMm by remember { mutableFloatStateOf(0.55f) }
    var stripUnderlay by remember { mutableStateOf(true) }
    var targetChenilleType by remember { mutableStateOf<StitchType?>(null) }
    // 0 = All Colors, 1 = Specific Color, 2 = Selected Object Only
    var scopeMode by remember {
        mutableIntStateOf(
            when {
                preselectedColorIndex != null -> 1
                hasSelection -> 2
                else -> 0
            }
        )
    }
    var chosenColorIndex by remember {
        mutableIntStateOf(preselectedColorIndex ?: (activeColors.firstOrNull()?.first ?: 0))
    }

    val targetStitches = when (scopeMode) {
        1 -> activeColors.firstOrNull { it.first == chosenColorIndex }?.third ?: 0
        2 -> selectedStitchesCount
        else -> doc.totalStitches
    }
    val estAfter = (targetStitches * (1f - reductionPercent / 100f)).roundToInt().coerceAtLeast(1)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "خف الغرز بغرز شنيط (لون أو كل الألوان)" else "Thin Density as Chenille") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (arabicUi) {
                        "يخفف الغرز المتقاربة ويبني النتيجة بغرز شنيط (موس أو سلسلة) للون محدد أو لكل الألوان معاً."
                    } else {
                        "Reduces dense stitches and rebuilds output as Chenille stitches (Moss / Chain) per color or design-wide."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (arabicUi) "نوع غرزة الشنيط بعد الخف:" else "Target Chenille Stitch:",
                    style = MaterialTheme.typography.labelMedium
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChoiceChip(
                        if (arabicUi) "شنيط تلقائي (موس+سلسلة)" else "Auto Chenille",
                        targetChenilleType == null
                    ) { targetChenilleType = null }
                    ChoiceChip(
                        if (arabicUi) "موس (شنيط)" else "Chenille Moss",
                        targetChenilleType == StitchType.CHENILLE_MOSS
                    ) { targetChenilleType = StitchType.CHENILLE_MOSS }
                    ChoiceChip(
                        if (arabicUi) "سلسلة (شنيط)" else "Chenille Chain",
                        targetChenilleType == StitchType.CHENILLE_CHAIN
                    ) { targetChenilleType = StitchType.CHENILLE_CHAIN }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChoiceChip(if (arabicUi) "كل الألوان" else "All Colors", scopeMode == 0) { scopeMode = 0 }
                    if (activeColors.isNotEmpty()) {
                        ChoiceChip(if (arabicUi) "لون محدد" else "One Color", scopeMode == 1) { scopeMode = 1 }
                    }
                    if (hasSelection) {
                        ChoiceChip(if (arabicUi) "المحدد فقط" else "Selected", scopeMode == 2) { scopeMode = 2 }
                    }
                }
                if (scopeMode == 1 && activeColors.isNotEmpty()) {
                    Text(
                        text = if (arabicUi) "اختر اللون المراد خفه:" else "Pick Color to Thin:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activeColors.forEach { (idx, thread, stCount) ->
                            val selected = chosenColorIndex == idx
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) StudioCobalt else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { chosenColorIndex = idx },
                                color = if (selected) StudioCobalt.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color(thread?.argb ?: 0xFF1D4ED8))
                                            .border(1.dp, Color.Black.copy(alpha = 0.4f), RoundedCornerShape(3.dp))
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "${if (arabicUi) (thread?.nameAr ?: "لون ${idx + 1}") else (thread?.name ?: "Color ${idx + 1}")} ($stCount)",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = "${if (arabicUi) "نسبة التخفيف" else "Reduction"}: ${reductionPercent.roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(value = reductionPercent, onValueChange = { reductionPercent = it }, valueRange = 10f..60f)

                Text(
                    text = "${if (arabicUi) "حذف الغرز الأصغر من" else "Filter Stitches <"}: ${"%.2f".format(minStitchMm)} ${if (arabicUi) "مم" else "mm"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(value = minStitchMm, onValueChange = { minStitchMm = it }, valueRange = 0.30f..1.50f)

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "تخفيف البطانة في النسب العالية" else "Trim underlay at high reduction",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = stripUnderlay, onCheckedChange = { stripUnderlay = it })
                }

                InfoLine(
                    if (arabicUi) "غرز الشنيط المتوقعة" else "Est. Chenille Stitches",
                    "$targetStitches -> ~$estAfter"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        reductionPercent,
                        minStitchMm,
                        stripUnderlay,
                        scopeMode == 0,
                        if (scopeMode == 1) chosenColorIndex else null,
                        targetChenilleType
                    )
                    onDismiss()
                }
            ) {
                Text(if (arabicUi) "تطبيق خف الشنيط" else "Apply Chenille Thin")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun SplitDesignDialog(
    hasSelection: Boolean,
    arabicUi: Boolean,
    onConfirm: (verticalSplit: Boolean, splitSelectedOnly: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var verticalSplit by remember { mutableStateOf(true) }
    var splitSelectedOnly by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "فصل التصميم مع الحفاظ على البداية والنهاية" else "Split Design (Keep Start & End)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (arabicUi) {
                        "يقسم التصميم إلى جزأين متطابقين في المسار مع الحفاظ التام على نقطة البداية الأصلية في الجزء الأول ونقطة النهاية الأصلية في الجزء الثاني."
                    } else {
                        "Splits the design into 2 parts while strictly preserving the original Start Point on Part 1 and original End Point on Part 2."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(if (arabicUi) "اتجاه الفصل" else "Split Axis", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(if (arabicUi) "فصل عمودي (يمين/يسار)" else "Vertical (Left/Right)", verticalSplit) { verticalSplit = true }
                    ChoiceChip(if (arabicUi) "فصل أفقي (أعلى/أسفل)" else "Horizontal (Top/Bottom)", !verticalSplit) { verticalSplit = false }
                }
                if (hasSelection) {
                    Text(if (arabicUi) "نطاق الفصل" else "Scope", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChoiceChip(if (arabicUi) "كامل التصميم (تبويبان)" else "Whole Design (2 Tabs)", !splitSelectedOnly) { splitSelectedOnly = false }
                        ChoiceChip(if (arabicUi) "الكائن المحدد فقط" else "Selected Object Only", splitSelectedOnly) { splitSelectedOnly = true }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(verticalSplit, splitSelectedOnly); onDismiss() }) {
                Text(if (arabicUi) "فصل التصميم" else "Split Now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun StartEndDialog(
    doc: DesignDocument,
    arabicUi: Boolean,
    onSelectMode: (StartEndMode) -> Unit,
    onOpenMachineStartPath: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val lastPt = doc.objects.lastOrNull { it.visible && it.cachedStitches.isNotEmpty() }
        ?.cachedStitches?.lastOrNull()
    val lastCoord = if (lastPt != null) "%.1f, %.1f ${if (arabicUi) "مم" else "mm"}".format(lastPt.x, lastPt.y) else "—"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "نقطة البداية والنهاية (Start / End)" else "Auto Start & End Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (arabicUi) "حدد موضع بداية ونهاية الماكينة للتصميم:" else "Choose machine Start and End anchor coordinates:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StartEndMode.entries.forEach { mode ->
                    val active = doc.startEndMode == mode
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectMode(mode); onDismiss() },
                        color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (arabicUi) mode.labelAr else mode.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            if (mode == StartEndMode.AT_LAST_STITCH) {
                                Text(
                                    text = if (arabicUi) "الإحداثيات عند آخر غرزة: ($lastCoord)" else "Coordinate at last stitch: ($lastCoord)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                Button(
                    onClick = { onDismiss(); onOpenMachineStartPath() },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (arabicUi) "تغيير مكان بداية شغل الماكينة (من فوق / أسفل / نقطة)" else "Reorder Start Path (Top / Bottom / Tap)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun MachineStartPathDialog(
    doc: DesignDocument,
    arabicUi: Boolean,
    onApplyDirection: (direction: MachineStartDirection, keepColorGrouping: Boolean) -> Unit,
    onPickPointOnCanvas: (keepColorGrouping: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var keepColorGrouping by remember { mutableStateOf(true) }
    val curStart = doc.effectiveStartPoint
    val curEnd = doc.effectiveEndPoint
    val startCoord = if (curStart != null) "%.1f, %.1f".format(curStart.x, curStart.y) else "—"
    val endCoord = if (curEnd != null) "%.1f, %.1f".format(curEnd.x, curEnd.y) else "—"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "تحديد بداية ومسار شغل الماكينة" else "Machine Start Position & Path Order") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (arabicUi) {
                        "اختر من أين تبدأ الماكينة التحديد والتطريز (مثلاً اجعل الشغل يبدأ من فوق بدلاً من النهاية أو اضغط على أي مكان بالرسمة):"
                    } else {
                        "Choose where the machine begins sewing and reorder all stitches cleanly:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (arabicUi) "البداية الحالية: ($startCoord)" else "Start: ($startCoord)",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioSelectGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (arabicUi) "النهاية: ($endCoord)" else "End: ($endCoord)",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioHoopRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "تجميع كل لون معاً (تقليل تغيير الخيط)" else "Keep colors grouped together",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = keepColorGrouping, onCheckedChange = { keepColorGrouping = it })
                }

                Button(
                    onClick = {
                        onPickPointOnCanvas(keepColorGrouping)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCobalt),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pick_machine_start_point_btn")
                ) {
                    Text(if (arabicUi) "اختيار مكان البداية بالضغط على الرسمة" else "Tap Start Location on Canvas")
                }

                HorizontalDivider()

                val lockedDir = doc.lockedStartDirection
                if (lockedDir != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = StudioSelectGreen.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = StudioSelectGreen, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (arabicUi) "مثبت حالياً: ${lockedDir.labelAr}" else "Locked Start: ${lockedDir.label}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = StudioSelectGreen
                            )
                        }
                    }
                }

                MachineStartDirection.entries.forEach { dir ->
                    val isTop = dir == MachineStartDirection.TOP_TO_BOTTOM
                    val isSelected = doc.lockedStartDirection == dir
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onApplyDirection(dir, keepColorGrouping)
                                onDismiss()
                            }
                            .testTag("machine_dir_${dir.name.lowercase()}"),
                        color = when {
                            isSelected -> StudioSelectGreen.copy(alpha = 0.24f)
                            isTop -> StudioSelectGreen.copy(alpha = 0.14f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = if (isSelected) {
                            androidx.compose.foundation.BorderStroke(1.2.dp, StudioSelectGreen)
                        } else null
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (arabicUi) dir.labelAr else dir.label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isTop || isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isTop || isSelected) StudioSelectGreen else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = StudioSelectGreen, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun ZoomPresetsDialog(
    currentZoom: Float,
    arabicUi: Boolean,
    autoPathDetailOnZoom: Boolean = true,
    clearPathsMode: Boolean = false,
    onToggleAutoPathDetail: (Boolean) -> Unit = {},
    onToggleClearPaths: () -> Unit = {},
    onSelectPercent: (Int) -> Unit,
    onZoomFit: () -> Unit,
    onResetCenter: () -> Unit,
    onDismiss: () -> Unit
) {
    var draftPercent by remember { mutableFloatStateOf((currentZoom * 100f).coerceIn(5f, 2000f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "التحكم السلس في الزوم (5% - 2000%)" else "Smooth Deep Zoom (5% – 2000%)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${if (arabicUi) "نسبة التكبير / التصغير" else "Zoom"}: ${draftPercent.roundToInt()}%",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = draftPercent,
                    onValueChange = { draftPercent = it },
                    valueRange = 5f..2000f
                )
                Text(
                    text = if (arabicUi) "تصغير جداً ↔ تكبير جداً:" else "Zoom Out ↔ Deep Zoom In:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 25, 50, 100, 150, 250, 500, 1000, 1500, 2000).forEach { pct ->
                        ChoiceChip("$pct%", draftPercent.roundToInt() == pct) {
                            draftPercent = pct.toFloat()
                            onSelectPercent(pct)
                            onDismiss()
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (arabicUi) {
                            "توضيح المسارات ونقاط الإبرة تلقائياً عند التكبير"
                        } else {
                            "Auto-clarify paths & needle points on zoom"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = autoPathDetailOnZoom,
                        onCheckedChange = onToggleAutoPathDetail
                    )
                }
                ChoiceChip(
                    label = if (arabicUi) {
                        if (clearPathsMode) "✓ وضع المسارات والشكل الواضح (مفعّل)" else "تشغيل وضع المسارات والشكل الواضح (خطوط + أسهم)"
                    } else {
                        if (clearPathsMode) "✓ Clear Paths Mode (ON)" else "Enable Clear Paths & Shape Inspection"
                    },
                    selected = clearPathsMode,
                    onClick = { onToggleClearPaths() }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { onZoomFit(); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (arabicUi) "توسيط وملاءمة الشاشة" else "Fit & Center")
                    }
                    FilledTonalButton(
                        onClick = { onResetCenter(); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (arabicUi) "توسيط 100%" else "Center 100%")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelectPercent(draftPercent.roundToInt()); onDismiss() }) {
                Text(if (arabicUi) "تطبيق" else "Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun ResizeDesignDialog(
    doc: DesignDocument,
    hasSelection: Boolean,
    selectedBounds: RectMm?,
    selectedStitchesCount: Int = 0,
    preferWholeDesign: Boolean = true,
    arabicUi: Boolean,
    onConfirm: (sx: Float, sy: Float, wholeDesign: Boolean, centerAtOrigin: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var wholeDesign by remember(doc.id, hasSelection, preferWholeDesign) {
        mutableStateOf(preferWholeDesign || !hasSelection)
    }
    var lockAspect by remember { mutableStateOf(false) }
    var centerAtOrigin by remember { mutableStateOf(true) }

    val baseBounds = remember(doc.objects, selectedBounds, wholeDesign) {
        if (!wholeDesign && selectedBounds != null && (selectedBounds.width > 0f || selectedBounds.height > 0f)) {
            selectedBounds
        } else {
            doc.bounds
        }
    }
    val origW = baseBounds.width.coerceAtLeast(0.5f)
    val origH = baseBounds.height.coerceAtLeast(0.5f)

    var widthText by remember(doc.id, wholeDesign, origW) {
        mutableStateOf(LocaleNumberUtils.formatDecimal(origW, 1))
    }
    var heightText by remember(doc.id, wholeDesign, origH) {
        mutableStateOf(LocaleNumberUtils.formatDecimal(origH, 1))
    }

    val parsedW = (LocaleNumberUtils.parseLocalizedFloat(widthText) ?: origW).coerceIn(0.5f, 3000f)
    val parsedH = (LocaleNumberUtils.parseLocalizedFloat(heightText) ?: origH).coerceIn(0.5f, 3000f)
    val sxRatio = (parsedW / origW).coerceIn(0.08f, 12f)
    val syRatio = (parsedH / origH).coerceIn(0.08f, 12f)
    val pctW = (sxRatio * 100f).roundToInt()
    val pctH = (syRatio * 100f).roundToInt()
    val currentStitches = if (!wholeDesign && selectedStitchesCount > 0) selectedStitchesCount else doc.totalStitches
    val estimatedStitches = remember(currentStitches, sxRatio, syRatio) {
        if (currentStitches <= 0) 0 else (currentStitches * (sxRatio * syRatio)).roundToInt().coerceAtLeast(1)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "تصغير أو تكبير الطول والعرض" else "Resize Width & Height") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasSelection && selectedBounds != null) {
                    val docB = doc.bounds
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ChoiceChip(
                            label = if (arabicUi) {
                                "كامل التصميم (${LocaleNumberUtils.formatDecimal(docB.width, 0)}×${LocaleNumberUtils.formatDecimal(docB.height, 0)})"
                            } else {
                                "Whole (${LocaleNumberUtils.formatDecimal(docB.width, 0)}×${LocaleNumberUtils.formatDecimal(docB.height, 0)})"
                            },
                            selected = wholeDesign
                        ) { wholeDesign = true }
                        ChoiceChip(
                            label = if (arabicUi) {
                                "المحدد فقط (${LocaleNumberUtils.formatDecimal(selectedBounds.width, 0)}×${LocaleNumberUtils.formatDecimal(selectedBounds.height, 0)})"
                            } else {
                                "Selected (${LocaleNumberUtils.formatDecimal(selectedBounds.width, 0)}×${LocaleNumberUtils.formatDecimal(selectedBounds.height, 0)})"
                            },
                            selected = !wholeDesign
                        ) { wholeDesign = false }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "قفل التناسب (معاً) أو حر (كل واحد لوحده)" else "Lock Aspect Ratio",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = lockAspect, onCheckedChange = { lockAspect = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { v ->
                            widthText = v
                            if (lockAspect) {
                                val nw = LocaleNumberUtils.parseLocalizedFloat(v)
                                if (nw != null && nw > 0f) {
                                    heightText = LocaleNumberUtils.formatDecimal(origH * (nw / origW), 1)
                                }
                            }
                        },
                        label = { Text(if (arabicUi) "العرض (مم) $pctW%" else "Width mm ($pctW%)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("resize_width_input")
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { v ->
                            heightText = v
                            if (lockAspect) {
                                val nh = LocaleNumberUtils.parseLocalizedFloat(v)
                                if (nh != null && nh > 0f) {
                                    widthText = LocaleNumberUtils.formatDecimal(origW * (nh / origH), 1)
                                }
                            }
                        },
                        label = { Text(if (arabicUi) "الطول (مم) $pctH%" else "Height mm ($pctH%)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("resize_height_input")
                    )
                }

                Text(
                    text = if (arabicUi) "تعديل سريع للطول أو العرض أو الكل:" else "Quick Width / Height / Uniform Presets:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(if (arabicUi) "عرض -20%" else "W -20%", false) {
                        widthText = LocaleNumberUtils.formatDecimal(parsedW * 0.8f, 1)
                        if (lockAspect) heightText = LocaleNumberUtils.formatDecimal(parsedH * 0.8f, 1)
                    }
                    ChoiceChip(if (arabicUi) "عرض +25%" else "W +25%", false) {
                        widthText = LocaleNumberUtils.formatDecimal(parsedW * 1.25f, 1)
                        if (lockAspect) heightText = LocaleNumberUtils.formatDecimal(parsedH * 1.25f, 1)
                    }
                    ChoiceChip(if (arabicUi) "طول -20%" else "H -20%", false) {
                        heightText = LocaleNumberUtils.formatDecimal(parsedH * 0.8f, 1)
                        if (lockAspect) widthText = LocaleNumberUtils.formatDecimal(parsedW * 0.8f, 1)
                    }
                    ChoiceChip(if (arabicUi) "طول +25%" else "H +25%", false) {
                        heightText = LocaleNumberUtils.formatDecimal(parsedH * 1.25f, 1)
                        if (lockAspect) widthText = LocaleNumberUtils.formatDecimal(parsedW * 1.25f, 1)
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(50, 75, 90, 115, 135, 150, 200).forEach { pct ->
                        ChoiceChip("$pct%", pctW == pct && pctH == pct) {
                            widthText = LocaleNumberUtils.formatDecimal(origW * pct / 100f, 1)
                            heightText = LocaleNumberUtils.formatDecimal(origH * pct / 100f, 1)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "توسيط في منتصف الشاشة" else "Center in Hoop",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = centerAtOrigin, onCheckedChange = { centerAtOrigin = it })
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = StudioCobalt.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (arabicUi) {
                                "الأبعاد الجديدة: ${LocaleNumberUtils.formatDecimal(parsedW, 1)} × ${LocaleNumberUtils.formatDecimal(parsedH, 1)} مم ($pctW% × $pctH%)"
                            } else {
                                "Target Size: ${LocaleNumberUtils.formatDecimal(parsedW, 1)} × ${LocaleNumberUtils.formatDecimal(parsedH, 1)} mm ($pctW% × $pctH%)"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = StudioCobalt
                        )
                        if (currentStitches > 0) {
                            Text(
                                text = if (arabicUi) {
                                    "تعديل حقيقي للغرز والصفوف: ~$currentStitches ← ~$estimatedStitches غرزة (مع ثبات البداية الأصلية)"
                                } else {
                                    "Real stitch/row scaling: ~$currentStitches -> ~$estimatedStitches st (start preserved)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sx = (parsedW / origW).coerceIn(0.08f, 12f)
                    val sy = (parsedH / origH).coerceIn(0.08f, 12f)
                    onConfirm(sx, sy, wholeDesign, centerAtOrigin)
                    onDismiss()
                },
                modifier = Modifier.testTag("confirm_resize_button")
            ) {
                Text(if (arabicUi) "تطبيق الحجم" else "Apply Resize")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun ColorManagerDialog(
    doc: DesignDocument,
    arabicUi: Boolean,
    onMergeColors: (Set<Int>, Int, Boolean) -> Unit,
    onSplitColor: (Int) -> Unit,
    onDeleteColor: (Int) -> Unit,
    onThinColor: (Int) -> Unit,
    onThinAllColors: () -> Unit,
    onAddThread: (ThreadColor) -> Unit,
    onDismiss: () -> Unit
) {
    val colorMap = remember(doc.palette) { doc.palette.associateBy { it.index } }
    val groups = remember(doc.objects) {
        doc.objects.groupBy { it.colorIndex }.map { (idx, objs) ->
            Triple(idx, objs.size, objs.sumOf { it.stitchCount })
        }
    }
    var checkedForMerge by remember(doc.objects) { mutableStateOf(setOf<Int>()) }
    var insertTrimBetweenMerged by remember { mutableStateOf(true) }
    var showAddSwatchRow by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "إدارة الألوان (دمج / فصل / حذف / خف)" else "Color Manager") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 450.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { showAddSwatchRow = !showAddSwatchRow },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (arabicUi) "إضافة لون" else "Add Color", fontSize = 11.sp)
                    }
                    FilledTonalButton(
                        onClick = { onDismiss(); onThinAllColors() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (arabicUi) "خف كل الألوان" else "Thin All Colors", fontSize = 11.sp)
                    }
                }

                if (showAddSwatchRow) {
                    Text(
                        text = if (arabicUi) "اختر خيطاً لإضافته للتصميم:" else "Tap a thread color to add:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ThreadCatalog.extendedChart.forEach { t ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(t.argb))
                                    .border(1.dp, Color.Black.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                    .clickable {
                                        onAddThread(t)
                                        showAddSwatchRow = false
                                    }
                            )
                        }
                    }
                }

                HorizontalDivider()

                if (groups.isEmpty()) {
                    Text(
                        text = if (arabicUi) "لا توجد ألوان غرز في التصميم حالياً." else "No active colors in design yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = if (arabicUi) "الألوان الظاهرة (${groups.size}) — حدد لونين للدمج أو تحكم بكل لون:" else "Active Colors (${groups.size}):",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    groups.forEach { (idx, objCount, stitchCount) ->
                        val thread = colorMap[idx]
                        val isChecked = idx in checkedForMerge
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isChecked) StudioCobalt.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { c ->
                                            checkedForMerge = if (c) checkedForMerge + idx else checkedForMerge - idx
                                        }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(thread?.argb ?: 0xFF1D4ED8))
                                            .border(1.dp, Color.Black.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (arabicUi) (thread?.nameAr ?: "لون ${idx + 1}") else (thread?.name ?: "Color ${idx + 1}"),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = if (arabicUi) "$objCount جزء • $stitchCount غرزة" else "$objCount parts • $stitchCount st",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    FilledTonalButton(
                                        onClick = { onSplitColor(idx) },
                                        modifier = Modifier.weight(1f).height(32.dp)
                                    ) {
                                        Text(if (arabicUi) "فصل" else "Split", fontSize = 11.sp)
                                    }
                                    FilledTonalButton(
                                        onClick = { onDismiss(); onThinColor(idx) },
                                        modifier = Modifier.weight(1f).height(32.dp)
                                    ) {
                                        Text(if (arabicUi) "خف" else "Thin", fontSize = 11.sp)
                                    }
                                    Button(
                                        onClick = { onDeleteColor(idx) },
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioHoopRed),
                                        modifier = Modifier.weight(1f).height(32.dp)
                                    ) {
                                        Text(if (arabicUi) "حذف" else "Delete", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    if (checkedForMerge.size >= 2) {
                        val targetIdx = checkedForMerge.first()
                        val targetName = colorMap[targetIdx]?.let { if (arabicUi) it.nameAr else it.name } ?: "#${targetIdx + 1}"
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (arabicUi) "أخذ مقص (✂) عند الانتقال للجزء الثاني" else "Keep Trim Cut (✂) Between Merged Parts",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = if (arabicUi) "تظهر في المحاكاة والماكينة أن الإبرة تقص الخيط وتنتقل" else "Shows scissors trim & travel in simulator and machine",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = insertTrimBetweenMerged,
                                    onCheckedChange = { insertTrimBetweenMerged = it },
                                    modifier = Modifier.testTag("merge_trim_switch")
                                )
                            }
                        }
                        Button(
                            onClick = {
                                onMergeColors(checkedForMerge, targetIdx, insertTrimBetweenMerged)
                                checkedForMerge = emptySet()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("merge_selected_colors_btn")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (arabicUi) "دمج (${checkedForMerge.size}) ألوان في $targetName" else "Merge ${checkedForMerge.size} Colors into $targetName"
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun MergeDesignsDialog(
    tabs: List<DesignDocument>,
    activeTabIndex: Int,
    savedDesigns: List<DesignEntity>,
    arabicUi: Boolean,
    onMergeTab: (tabIndex: Int, placement: StitchEngine.MergePlacement, keepSeparateColors: Boolean) -> Unit,
    onMergeSaved: (savedId: String, placement: StitchEngine.MergePlacement, keepSeparateColors: Boolean) -> Unit,
    onMergeTemplate: (templateKey: String, placement: StitchEngine.MergePlacement, keepSeparateColors: Boolean) -> Unit,
    onPickFileToMerge: (placement: StitchEngine.MergePlacement, keepSeparateColors: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var placement by remember { mutableStateOf(StitchEngine.MergePlacement.SIDE_BY_SIDE_HORIZONTAL) }
    var keepSeparateColors by remember { mutableStateOf(true) }
    val otherTabs = remember(tabs, activeTabIndex) {
        tabs.mapIndexedNotNull { idx, d -> if (idx != activeTabIndex && d.objects.isNotEmpty()) idx to d else null }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "دمج تصميمين بسلاسة" else "Merge Two Designs Smoothly") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (arabicUi) "موضع التصميم الثاني بالنسبة للحالي:" else "Placement relative to current design:",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChoiceChip(
                        if (arabicUi) "بجوار بعض (أفقي)" else "Side by Side",
                        placement == StitchEngine.MergePlacement.SIDE_BY_SIDE_HORIZONTAL
                    ) { placement = StitchEngine.MergePlacement.SIDE_BY_SIDE_HORIZONTAL }
                    ChoiceChip(
                        if (arabicUi) "فوق وتحت (عمودي)" else "Stacked",
                        placement == StitchEngine.MergePlacement.STACKED_VERTICAL
                    ) { placement = StitchEngine.MergePlacement.STACKED_VERTICAL }
                    ChoiceChip(
                        if (arabicUi) "في المنتصف (تراكب)" else "Center Overlay",
                        placement == StitchEngine.MergePlacement.CENTER_OVERLAY
                    ) { placement = StitchEngine.MergePlacement.CENTER_OVERLAY }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "الحفاظ على ألوان كل تصميم منفصلة" else "Keep both designs' colors distinct",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = keepSeparateColors, onCheckedChange = { keepSeparateColors = it })
                }

                HorizontalDivider()

                Button(
                    onClick = { onPickFileToMerge(placement, keepSeparateColors); onDismiss() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (arabicUi) "اختيار ملف (.DST / .DSB / .EMP / .EMB) ودمجه فوراً" else "Pick .DST / .DSB / .EMP / .EMB File & Merge")
                }

                if (otherTabs.isNotEmpty()) {
                    Text(if (arabicUi) "دمج مع تبويب مفتوح:" else "Merge an Open Tab:", style = MaterialTheme.typography.labelMedium)
                    otherTabs.forEach { (idx, doc) ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onMergeTab(idx, placement, keepSeparateColors); onDismiss() },
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(doc.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (arabicUi) "${doc.totalStitches} غرزة • ${doc.colorStops} ألوان" else "${doc.totalStitches} st",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCobalt
                                )
                            }
                        }
                    }
                }

                Text(if (arabicUi) "دمج مع قالب جاهز:" else "Merge Built-in Design:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { onMergeTemplate("floral", placement, keepSeparateColors); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (arabicUi) "قالب الوردة" else "Floral Motif")
                    }
                    FilledTonalButton(
                        onClick = { onMergeTemplate("crest", placement, keepSeparateColors); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (arabicUi) "شعار ويلكم" else "Wilcom Crest")
                    }
                }

                if (savedDesigns.isNotEmpty()) {
                    Text(if (arabicUi) "دمج من التصاميم المحفوظة:" else "Merge Saved Design:", style = MaterialTheme.typography.labelMedium)
                    savedDesigns.forEach { item ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onMergeSaved(item.id, placement, keepSeparateColors); onDismiss() },
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(item.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (arabicUi) "${item.totalStitches} غرزة" else "${item.totalStitches} st",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun CleanStitchesAndTrimsDialog(
    doc: DesignDocument,
    hasSelection: Boolean,
    selectedObjectIds: Set<String>,
    arabicUi: Boolean,
    onConfirm: (
        wholeDesign: Boolean,
        removeDeadStitches: Boolean,
        minDeadStitchMm: Float,
        removePhantomTrims: Boolean,
        minJumpTrimMm: Float
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var wholeDesign by remember { mutableStateOf(!hasSelection) }
    var removeDead by remember { mutableStateOf(true) }
    var minDeadMm by remember { mutableFloatStateOf(0.40f) }
    var removeTrims by remember { mutableStateOf(true) }
    var minJumpMm by remember { mutableFloatStateOf(1.50f) }

    val previewStats = remember(doc, wholeDesign, selectedObjectIds, removeDead, minDeadMm, removeTrims, minJumpMm) {
        StitchEngine.cleanDeadStitchesAndPhantomTrims(
            doc = doc,
            targetIds = if (wholeDesign) emptySet() else selectedObjectIds,
            removeDeadStitches = removeDead,
            minDeadStitchMm = minDeadMm,
            removePhantomTrims = removeTrims,
            minJumpTrimMm = minJumpMm
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "إزالة الغرز الميتة والمقصات الوهمية" else "Remove Dead Stitches & Phantom Trims") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasSelection) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChoiceChip(if (arabicUi) "كامل التصميم" else "Whole Design", wholeDesign) { wholeDesign = true }
                        ChoiceChip(if (arabicUi) "المحدد فقط" else "Selected Only", !wholeDesign) { wholeDesign = false }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "إزالة الغرز الميتة والصفرية (المكدّسة)" else "Remove dead / zero-length stitches",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = removeDead, onCheckedChange = { removeDead = it })
                }

                if (removeDead) {
                    Text(
                        text = if (arabicUi) {
                            "أقل طول غرزة مسموح: ${"%.2f".format(minDeadMm)} مم"
                        } else {
                            "Min Stitch Length: ${"%.2f".format(minDeadMm)} mm"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.30f, 0.40f, 0.55f, 0.75f).forEach { v ->
                            ChoiceChip("${"%.2f".format(v)} مم", minDeadMm == v) { minDeadMm = v }
                        }
                    }
                }

                HorizontalDivider()

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "إزالة المقصات الوهمية والنطات المكررة" else "Remove phantom trims & micro jumps",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = removeTrims, onCheckedChange = { removeTrims = it })
                }

                if (removeTrims) {
                    Text(
                        text = if (arabicUi) {
                            "تجاهل المقص/النط الأقصر من: ${"%.1f".format(minJumpMm)} مم"
                        } else {
                            "Strip trims/jumps shorter than: ${"%.1f".format(minJumpMm)} mm"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1.0f, 1.5f, 2.5f, 4.0f).forEach { v ->
                            ChoiceChip("${"%.1f".format(v)} مم", minJumpMm == v) { minJumpMm = v }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (previewStats.totalRemoved > 0) {
                        StudioSelectGreen.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val phantomTotal = previewStats.removedPhantomTrims + previewStats.removedMicroJumps
                        Text(
                            text = if (arabicUi) {
                                "فحص فوري: ${previewStats.removedDeadStitches} غرزة ميتة • $phantomTotal مقص/نطة وهمية"
                            } else {
                                "Scan: ${previewStats.removedDeadStitches} dead stitches • $phantomTotal phantom trims/jumps"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (previewStats.totalRemoved > 0) StudioSelectGreen else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(wholeDesign, removeDead, minDeadMm, removeTrims, minJumpMm)
                    onDismiss()
                },
                modifier = Modifier.testTag("confirm_clean_stitches_btn")
            ) {
                Text(if (arabicUi) "تنظيف الآن" else "Clean Now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun LeadInJumpDialog(
    doc: DesignDocument,
    arabicUi: Boolean,
    onApplyJump: (distanceCm: Float, direction: LeadInJumpDirection, fromHoopCenter: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val existingOffset = doc.leadInJumpOffsetMm
    val initialDistCm = remember(existingOffset) {
        if (existingOffset != null) {
            (hypot(existingOffset.x, existingOffset.y) / 10f).coerceIn(1f, 30f)
        } else 5.0f
    }
    var distanceCmText by remember { mutableStateOf(LocaleNumberUtils.formatDecimal(initialDistCm, 1)) }
    var selectedDir by remember {
        mutableStateOf(
            when {
                existingOffset == null -> LeadInJumpDirection.FROM_TOP
                kotlin.math.abs(existingOffset.y) >= kotlin.math.abs(existingOffset.x) && existingOffset.y < 0f -> LeadInJumpDirection.FROM_TOP
                kotlin.math.abs(existingOffset.y) >= kotlin.math.abs(existingOffset.x) && existingOffset.y >= 0f -> LeadInJumpDirection.FROM_BOTTOM
                existingOffset.x < 0f -> LeadInJumpDirection.FROM_LEFT
                else -> LeadInJumpDirection.FROM_RIGHT
            }
        )
    }
    var fromHoopCenter by remember { mutableStateOf(false) }

    val parsedCm = (LocaleNumberUtils.parseLocalizedFloat(distanceCmText) ?: 5.0f).coerceIn(0f, 30f)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "إضافة جامب قبل بدء التطريز" else "Pre-Stitch Lead-In Jump") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (arabicUi) {
                        "تبدأ الماكينة بعمل جامب (بدون غرز) بالمسافة المطلوبة مثل 5 سم أو 10 سم ثم يبدأ التطريز مباشرة:"
                    } else {
                        "Machine executes a non-stitching jump (e.g., 5 cm or 10 cm) before starting embroidery:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = if (arabicUi) "اختر مسافة الجامب بالسنتي (سم):" else "Jump Distance (cm):",
                    style = MaterialTheme.typography.labelMedium
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3f, 5f, 8f, 10f, 15f).forEach { cm ->
                        val active = !fromHoopCenter && kotlin.math.abs(parsedCm - cm) < 0.05f
                        ChoiceChip(
                            label = if (arabicUi) "${cm.toInt()} سم (${(cm * 10).toInt()} مم)" else "${cm.toInt()} cm",
                            selected = active
                        ) {
                            fromHoopCenter = false
                            distanceCmText = LocaleNumberUtils.formatDecimal(cm, 1)
                        }
                    }
                }

                if (!fromHoopCenter) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = distanceCmText,
                            onValueChange = { distanceCmText = it },
                            label = { Text(if (arabicUi) "مسافة الجامب (سم)" else "Jump (cm)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "= ${(parsedCm * 10f).roundToInt()} ${if (arabicUi) "مم" else "mm"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = StudioCobalt
                        )
                    }
                    Slider(
                        value = parsedCm.coerceIn(1f, 25f),
                        onValueChange = { distanceCmText = LocaleNumberUtils.formatDecimal(it, 1) },
                        valueRange = 1f..25f
                    )

                    Text(
                        text = if (arabicUi) "اتجاه حركة الجامب قبل التطريز:" else "Jump Approach Direction:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    LeadInJumpDirection.entries.forEach { dir ->
                        val active = selectedDir == dir
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedDir = dir },
                            color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (arabicUi) dir.labelAr else dir.label,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "أو جامب مباشرة من مركز الطارة (0, 0) لأول غرزة" else "Or jump from Hoop Center (0, 0) to first stitch",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = fromHoopCenter, onCheckedChange = { fromHoopCenter = it })
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (existingOffset != null) {
                    TextButton(
                        onClick = {
                            onApplyJump(0f, selectedDir, false)
                            onDismiss()
                        }
                    ) {
                        Text(if (arabicUi) "إلغاء الجامب" else "Clear Jump", color = StudioHoopRed)
                    }
                }
                Button(
                    onClick = {
                        onApplyJump(parsedCm, selectedDir, fromHoopCenter)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("confirm_lead_jump_btn")
                ) {
                    Text(if (arabicUi) "تطبيق الجامب" else "Apply Jump")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun SpeedOptimizeDialog(
    doc: DesignDocument,
    hasSelection: Boolean,
    selectedObjectIds: Set<String>,
    arabicUi: Boolean,
    onConfirm: (wholeDesign: Boolean, level: StitchEngine.SpeedOptimizeLevel, keepColorsSeparate: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedLevel by remember { mutableStateOf(StitchEngine.SpeedOptimizeLevel.BALANCED_PROD) }
    var wholeDesign by remember(hasSelection) { mutableStateOf(!hasSelection) }
    var keepColorsSeparate by remember { mutableStateOf(true) }

    var previewStats by remember { mutableStateOf<StitchEngine.SpeedOptimizeStats?>(null) }
    val targetIds = if (wholeDesign) emptySet() else selectedObjectIds

    androidx.compose.runtime.LaunchedEffect(doc, selectedLevel, wholeDesign, keepColorsSeparate, selectedObjectIds) {
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            StitchEngine.optimizeDesignForMachineSpeed(
                doc = doc,
                level = selectedLevel,
                targetIds = targetIds,
                keepColorsSeparate = keepColorsSeparate
            )
        }
        previewStats = result
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "تسريع التصميم للماكينة الحقيقية" else "Machine Speed Optimizer") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (arabicUi) {
                        "يسرّع التصميم على ماكينة التطريز عبر إزالة الغرز الدقيقة البطيئة، تقليل المقصات غير الضرورية، وتنعيم المسافات وأقصر مسار للانتقال:"
                    } else {
                        "Accelerates production stitching by cleaning micro-stitches, reducing unnecessary trims, optimizing step lengths, and minimizing travel jumps:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val stats = previewStats
                if (stats != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioCobalt.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (arabicUi) {
                                    "تحسن متوقع: أسرع بنسبة ${stats.timeSavedPercent}%!"
                                } else {
                                    "Projected Gain: ${stats.timeSavedPercent}% Faster!"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = StudioSelectGreen
                            )
                            InfoLine(
                                label = if (arabicUi) "الزمن التقديري على الماكينة" else "Est. Machine Runtime",
                                value = if (arabicUi) {
                                    "${stats.before.estimatedSeconds}ث ← ${stats.after.estimatedSeconds}ث"
                                } else {
                                    "${stats.before.estimatedSeconds}s -> ${stats.after.estimatedSeconds}s"
                                }
                            )
                            InfoLine(
                                label = if (arabicUi) "عدد الغرز" else "Stitch Count",
                                value = "${stats.before.stitches} ← ${stats.after.stitches} (-${stats.stitchesSaved})"
                            )
                            InfoLine(
                                label = if (arabicUi) "المقصات والنطات" else "Trims & Jumps",
                                value = "${stats.before.trimsAndJumps} ← ${stats.after.trimsAndJumps}"
                            )
                        }
                    }
                }

                if (hasSelection) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ChoiceChip(if (arabicUi) "التصميم بالكامل" else "Whole Design", wholeDesign) { wholeDesign = true }
                        ChoiceChip(if (arabicUi) "المحدد فقط" else "Selected Only", !wholeDesign) { wholeDesign = false }
                    }
                }

                Text(
                    text = if (arabicUi) "درجة تسريع الماكينة:" else "Optimization Level:",
                    style = MaterialTheme.typography.labelMedium
                )
                StitchEngine.SpeedOptimizeLevel.entries.forEach { lvl ->
                    val active = selectedLevel == lvl
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedLevel = lvl },
                        color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                text = if (arabicUi) lvl.labelAr else lvl.label,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (arabicUi) {
                                    "الحد الأدنى للغرزة ${lvl.minMicroMm} مم • طول الغرزة ${lvl.targetStitchLenMm} مم"
                                } else {
                                    "Min micro stitch ${lvl.minMicroMm}mm • Step len ${lvl.targetStitchLenMm}mm"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "الحفاظ على تسلسل الألوان منفصلة" else "Keep color stops grouped together",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = keepColorsSeparate, onCheckedChange = { keepColorsSeparate = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(wholeDesign, selectedLevel, keepColorsSeparate)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                modifier = Modifier.testTag("confirm_speed_optimize_btn")
            ) {
                Text(if (arabicUi) "تطبيق التسريع" else "Optimize Speed")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
fun TrimManagerDialog(
    doc: DesignDocument,
    hasSelection: Boolean,
    arabicUi: Boolean,
    onPickTapTrimPoint: (addMode: Boolean) -> Unit,
    onAddTrimManual: (wholeDesign: Boolean, includeColorChanges: Boolean) -> Unit,
    onRemoveTrimManual: (wholeDesign: Boolean, disableColorChangeTrims: Boolean) -> Unit,
    onApplyAutoTrimSettings: (trimOnColorChange: Boolean, addJumpThresholdMm: Float?, removeShortThresholdMm: Float?) -> Unit,
    onDismiss: () -> Unit
) {
    val currentTrimCount = remember(doc) { StitchEngine.countDocumentTrims(doc) }
    var trimOnColorChange by remember(doc.trimOnColorChange) { mutableStateOf(doc.trimOnColorChange) }
    var addOnLongJump by remember { mutableStateOf(true) }
    var jumpThresholdMm by remember { mutableFloatStateOf(3.0f) }
    var removeShortTrims by remember { mutableStateOf(false) }
    var shortThresholdMm by remember { mutableFloatStateOf(1.5f) }
    var disableColorTrimsOnClear by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "إدارة المقص (إضافة / إزالة / تلقائي)" else "Trim Manager (Add / Remove / Auto)") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioAmber.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ContentCut, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (arabicUi) "عدد أوامر القص (✂) الحالية: $currentTrimCount" else "Active TRIM Commands: $currentTrimCount",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = if (arabicUi) {
                                    "قص تغيير اللون: ${if (doc.trimOnColorChange) "مفعّل" else "معطّل"}"
                                } else {
                                    "Auto Trim on Color Change: ${if (doc.trimOnColorChange) "ON" else "OFF"}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 1. Manual Add / Remove on Canvas or Objects
                Text(
                    text = if (arabicUi) "١. إضافة أو حذف مقص يدوياً:" else "1. Manual TRIM Insert / Remove:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )

                Button(
                    onClick = {
                        onPickTapTrimPoint(true)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCobalt),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tap_add_trim_btn")
                ) {
                    Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (arabicUi) "إضافة مقص عند نقطة/غرزة بالضغط على الرسمة" else "Tap Stitch / Point on Canvas to Add TRIM")
                }

                FilledTonalButton(
                    onClick = {
                        onPickTapTrimPoint(false)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tap_remove_trim_btn")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (arabicUi) "حذف مقص معين بالضغط على علامة المقص بالرسمة" else "Tap TRIM Marker on Canvas to Remove")
                }

                if (hasSelection) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = { onAddTrimManual(false, true); onDismiss() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_trim_selected_btn")
                        ) {
                            Text(if (arabicUi) "إضافة للمحدد" else "Trim Selected", fontSize = 11.sp)
                        }
                        FilledTonalButton(
                            onClick = { onRemoveTrimManual(false, false); onDismiss() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("remove_trim_selected_btn")
                        ) {
                            Text(if (arabicUi) "إزالة من المحدد" else "Untrim Selected", fontSize = 11.sp)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { onAddTrimManual(true, true); onDismiss() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_trim_all_btn")
                    ) {
                        Text(if (arabicUi) "إضافة بين كل الأجزاء" else "Trim All Parts", fontSize = 11.sp)
                    }
                    Button(
                        onClick = { onRemoveTrimManual(true, disableColorTrimsOnClear); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioHoopRed),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("remove_trim_all_btn")
                    ) {
                        Text(if (arabicUi) "حذف كل المقصات" else "Clear All Trims", fontSize = 11.sp)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "تعطيل القص عند تغيير اللون عند حذف الكل" else "Also disable color-change trims on Clear All",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = disableColorTrimsOnClear, onCheckedChange = { disableColorTrimsOnClear = it })
                }

                HorizontalDivider()

                // 2. Auto Trim Control Rules
                Text(
                    text = if (arabicUi) "٢. التحكم التلقائي بالمقص:" else "2. Automatic TRIM Control:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "إضافة مقص تلقائياً عند تغيير اللون" else "Auto TRIM on color change",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = trimOnColorChange,
                        onCheckedChange = { trimOnColorChange = it },
                        modifier = Modifier.testTag("auto_trim_color_switch")
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "إضافة مقص عند الانتقال لمسافة أطول من:" else "Add TRIM when jump distance exceeds:",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = addOnLongJump, onCheckedChange = { addOnLongJump = it })
                }
                if (addOnLongJump) {
                    Text(
                        text = if (arabicUi) "مسافة الانتقال: ${"%.1f".format(jumpThresholdMm)} مم" else "Jump threshold: ${"%.1f".format(jumpThresholdMm)} mm",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioCobalt
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2.0f, 3.0f, 5.0f, 8.0f, 10.0f).forEach { v ->
                            ChoiceChip("${"%.1f".format(v)} مم", jumpThresholdMm == v) { jumpThresholdMm = v }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (arabicUi) "إزالة القص القصير الأقصر من:" else "Remove short TRIMs shorter than:",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = removeShortTrims, onCheckedChange = { removeShortTrims = it })
                }
                if (removeShortTrims) {
                    Text(
                        text = if (arabicUi) "القص الأقصر من: ${"%.1f".format(shortThresholdMm)} مم" else "Strip short TRIM < ${"%.1f".format(shortThresholdMm)} mm",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioHoopRed
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1.0f, 1.5f, 2.5f, 4.0f).forEach { v ->
                            ChoiceChip("${"%.1f".format(v)} مم", shortThresholdMm == v) { shortThresholdMm = v }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApplyAutoTrimSettings(
                        trimOnColorChange,
                        if (addOnLongJump) jumpThresholdMm else null,
                        if (removeShortTrims) shortThresholdMm else null
                    )
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                modifier = Modifier.testTag("confirm_auto_trim_btn")
            ) {
                Text(if (arabicUi) "تطبيق التلقائي" else "Apply Auto Trims")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun WilcomProToolsDialog(
    doc: DesignDocument,
    hasSelection: Boolean,
    arabicUi: Boolean,
    onObjectSelect: () -> Unit,
    onAutoInnerStructure: () -> Unit = {},
    onClosestJoin: (wholeDesign: Boolean, keepColors: Boolean) -> Unit,
    onRemoveOverlaps: (wholeDesign: Boolean) -> Unit,
    onTieInOut: (wholeDesign: Boolean, enable: Boolean) -> Unit,
    onPullComp: (wholeDesign: Boolean, pullCompMm: Float) -> Unit,
    onAutoUnderlay: (wholeDesign: Boolean, enable: Boolean) -> Unit,
    onAutoFitHoop: () -> Unit,
    onConnectPathsNoTrim: (wholeDesign: Boolean, connectDiffColors: Boolean) -> Unit,
    onRestorePathsWithTrim: (wholeDesign: Boolean) -> Unit,
    onOffsetChainOutline: (wholeDesign: Boolean, offsetMm: Float) -> Unit,
    onSatinBorder: (wholeDesign: Boolean, offsetMm: Float, widthMm: Float) -> Unit,
    onQuickConvertStitch: (wholeDesign: Boolean, preset: QuickStitchPreset, addChainBorder: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var wholeDesign by remember { mutableStateOf(!hasSelection) }
    var keepColorGrouping by remember { mutableStateOf(true) }
    var pullCompValue by remember { mutableFloatStateOf(0.35f) }
    var borderOffsetMm by remember { mutableFloatStateOf(1.8f) }
    var satinBorderWidthMm by remember { mutableFloatStateOf(2.8f) }
    var connectAllColors by remember { mutableStateOf(false) }
    var addChainBorderOnMoss by remember { mutableStateOf(true) }

    val activeTieCount = remember(doc) { doc.objects.count { it.params.tieInOut } }
    val bridgeCount = remember(doc) { doc.objects.count { it.groupId == "auto_connect_bridge" } }
    val activeTrimCount = remember(doc) { StitchEngine.countDocumentTrims(doc) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ContentCut, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(20.dp))
                Text(
                    text = if (arabicUi) "أدوات ويلكم الاحترافية (جودة وتجهيز الماكينة)" else "Wilcom Pro Tools (Quality & Machine Prep)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Scope toggle
                if (hasSelection) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(if (arabicUi) "كل التصميم" else "Whole Design", wholeDesign) { wholeDesign = true }
                        ChoiceChip(if (arabicUi) "المحدد فقط" else "Selected Only", !wholeDesign) { wholeDesign = false }
                    }
                }

                // Live Machine Prep Summary Card
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioCobalt.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (arabicUi) {
                                "غرز الأمان: $activeTieCount/${doc.objects.size} • المقصات: $activeTrimCount • جسور الربط: $bridgeCount"
                            } else {
                                "Tie-In/Out: $activeTieCount/${doc.objects.size} • Trims: $activeTrimCount • Bridges: $bridgeCount"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = StudioCobalt
                        )
                    }
                }

                // 1. Quality & Machine Prep Actions
                Text(
                    text = if (arabicUi) "١. جودة الغرز وتجهيز الماكينة:" else "1. Stitch Quality & Machine Prep:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = { onObjectSelect(); onDismiss() },
                        modifier = Modifier.weight(1f).testTag("pro_object_select")
                    ) {
                        Text(if (arabicUi) "تحديد كائن بلمسة" else "Object Select", fontSize = 11.sp)
                    }
                    FilledTonalButton(
                        onClick = { onAutoInnerStructure(); onDismiss() },
                        modifier = Modifier.weight(1f).testTag("pro_auto_inner_structure")
                    ) {
                        Text(if (arabicUi) "تحديد الهيكل ← داخلي" else "Auto Inner Select", fontSize = 11.sp)
                    }
                }
                FilledTonalButton(
                    onClick = { onAutoFitHoop(); onDismiss() },
                    modifier = Modifier.fillMaxWidth().testTag("pro_auto_fit_hoop")
                ) {
                    Text(if (arabicUi) "ملاءمة داخل الطارة (Auto Fit to Hoop)" else "Auto Fit Hoop", fontSize = 11.sp)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onClosestJoin(wholeDesign, keepColorGrouping); onDismiss() },
                        modifier = Modifier.weight(1f).testTag("pro_closest_join")
                    ) {
                        Text(if (arabicUi) "أقرب نقطة توصيل (Closest Join)" else "Closest Join", fontSize = 11.sp)
                    }
                    Button(
                        onClick = { onRemoveOverlaps(wholeDesign); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioHoopRed),
                        modifier = Modifier.weight(1f).testTag("pro_remove_overlaps")
                    ) {
                        Text(if (arabicUi) "إزالة التداخل (Remove)" else "Remove Overlaps", fontSize = 11.sp)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(checked = keepColorGrouping, onCheckedChange = { keepColorGrouping = it })
                    Text(
                        text = if (arabicUi) "حفظ ترتيب الألوان عند أقرب نقطة توصيل" else "Keep color grouping in Closest Join",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                // Tie-In / Tie-Off + Auto Underlay
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = { onTieInOut(wholeDesign, true); onDismiss() },
                        modifier = Modifier.weight(1f).testTag("pro_tie_in_enable")
                    ) {
                        Text(if (arabicUi) "تثبيت غرز الأمان (Tie-In/Off)" else "Enable Tie-In/Off", fontSize = 11.sp)
                    }
                    FilledTonalButton(
                        onClick = { onTieInOut(wholeDesign, false); onDismiss() },
                        modifier = Modifier.weight(1f).testTag("pro_tie_in_disable")
                    ) {
                        Text(if (arabicUi) "إيقاف غرز الأمان" else "Disable Tie-In/Off", fontSize = 11.sp)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onAutoUnderlay(wholeDesign, true); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                        modifier = Modifier.weight(1f).testTag("pro_auto_underlay")
                    ) {
                        Text(if (arabicUi) "بطانة تثبيت أوتوماتيك" else "Auto Underlay", fontSize = 11.sp)
                    }
                    FilledTonalButton(
                        onClick = { onAutoUnderlay(wholeDesign, false); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (arabicUi) "إزالة البطانة" else "Clear Underlay", fontSize = 11.sp)
                    }
                }

                // Pull Compensation (+0.35 mm default)
                Text(
                    text = if (arabicUi) "تعويض شد القماش (Pull Comp): +${"%.2f".format(pullCompValue)} مم" else "Pull Comp: +${"%.2f".format(pullCompValue)} mm",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCobalt
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.20f, 0.35f, 0.50f, 0.65f).forEach { v ->
                        ChoiceChip("+${"%.2f".format(v)}", pullCompValue == v) { pullCompValue = v }
                    }
                }
                Button(
                    onClick = { onPullComp(wholeDesign, pullCompValue); onDismiss() },
                    modifier = Modifier.fillMaxWidth().testTag("pro_pull_comp")
                ) {
                    Text(if (arabicUi) "تطبيق تعويض شد القماش (Pull Comp +${"%.2f".format(pullCompValue)})" else "Apply Pull Comp +${"%.2f".format(pullCompValue)} mm")
                }

                HorizontalDivider()

                // 2. Connect Paths Without Trim / Restore Paths With Trim
                Text(
                    text = if (arabicUi) "٢. ربط وإرجاع المسارات والمقص:" else "2. Path Linking & Trims:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(checked = connectAllColors, onCheckedChange = { connectAllColors = it })
                    Text(
                        text = if (arabicUi) "ربط حتى بين الألوان المختلفة (دمج للون واحد بدون قص)" else "Also connect across different colors",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onConnectPathsNoTrim(wholeDesign, connectAllColors); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioCobalt),
                        modifier = Modifier.weight(1f).testTag("pro_connect_no_trim")
                    ) {
                        Text(if (arabicUi) "ربط المسارات بدون قص" else "Connect No Trim", fontSize = 11.sp)
                    }
                    Button(
                        onClick = { onRestorePathsWithTrim(wholeDesign); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioAmber),
                        modifier = Modifier.weight(1f).testTag("pro_restore_with_trim")
                    ) {
                        Text(if (arabicUi) "إرجاع المسارات بالقص ✂" else "Restore With Trim ✂", color = Color.Black, fontSize = 11.sp)
                    }
                }

                HorizontalDivider()

                // 3. Borders: Offset Chain Outline & Satin Border
                Text(
                    text = if (arabicUi) "٣. إضافة برواز خارجي حول التصميم:" else "3. Outer Offset Borders:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5f, 1.5f, 2.5f, 4.0f).forEach { off ->
                        ChoiceChip(
                            if (arabicUi) "بُعد ${"%.1f".format(off)} مم" else "Offset ${"%.1f".format(off)}mm",
                            borderOffsetMm == off
                        ) { borderOffsetMm = off }
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2.0f, 2.8f, 3.6f, 4.5f).forEach { w ->
                        ChoiceChip(
                            if (arabicUi) "سمك ${"%.1f".format(w)} مم" else "Width ${"%.1f".format(w)}mm",
                            satinBorderWidthMm == w
                        ) { satinBorderWidthMm = w }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = { onOffsetChainOutline(wholeDesign, borderOffsetMm); onDismiss() },
                        modifier = Modifier.weight(1f).testTag("pro_offset_chain_outline")
                    ) {
                        Text(if (arabicUi) "برواز شنيط سلسلة (Offset Outline)" else "Offset Chain Outline", fontSize = 11.sp)
                    }
                    FilledTonalButton(
                        onClick = { onSatinBorder(wholeDesign, borderOffsetMm, satinBorderWidthMm); onDismiss() },
                        modifier = Modifier.weight(1f).testTag("pro_satin_border")
                    ) {
                        Text(if (arabicUi) "برواز شنيط موس (Moss Border)" else "Chenille Moss Border", fontSize = 11.sp)
                    }
                }

                HorizontalDivider()

                // 4. Quick Design Chenille Stitch Converter (موس / سلسلة / موس + سلسلة)
                Text(
                    text = if (arabicUi) "٤. تحويل سريع لغرز الشنيط:" else "4. Quick Chenille Stitch Converter:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(checked = addChainBorderOnMoss, onCheckedChange = { addChainBorderOnMoss = it })
                    Text(
                        text = if (arabicUi) "إضافة برواز سلسلة تلقائي حول الموس في وضع (موس + سلسلة)" else "Auto-wrap Moss fills with Chain outline in Moss+Chain",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onQuickConvertStitch(wholeDesign, QuickStitchPreset.CHENILLE_MOSS, false); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                        modifier = Modifier.weight(1f).testTag("quick_stitch_moss")
                    ) {
                        Text(if (arabicUi) "موس شنيط" else "Moss", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onQuickConvertStitch(wholeDesign, QuickStitchPreset.CHENILLE_CHAIN, false); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                        modifier = Modifier.weight(1f).testTag("quick_stitch_chain")
                    ) {
                        Text(if (arabicUi) "سلسلة شنيط" else "Chain", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onQuickConvertStitch(wholeDesign, QuickStitchPreset.MOSS_AND_CHAIN, addChainBorderOnMoss); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioAmber),
                        modifier = Modifier.weight(1.3f).testTag("quick_stitch_moss_chain")
                    ) {
                        Text(if (arabicUi) "موس + سلسلة" else "Moss + Chain", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إغلاق" else "Close") }
        }
    )
}

@Composable
fun RemoveShortJumpsDialog(
    doc: DesignDocument,
    hasSelection: Boolean,
    selectedObjectIds: Set<String>,
    arabicUi: Boolean,
    onConfirm: (wholeDesign: Boolean, maxJumpDistanceMm: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var wholeDesign by remember { mutableStateOf(!hasSelection) }
    var thresholdMm by remember { mutableFloatStateOf(5.0f) }

    val stats = remember(doc, wholeDesign, selectedObjectIds, thresholdMm) {
        StitchEngine.inspectShortJumps(
            doc = doc,
            targetIds = if (wholeDesign) emptySet() else selectedObjectIds,
            maxJumpDistanceMm = thresholdMm
        )
    }

    AlertDialog(
        modifier = Modifier.testTag("remove_short_jumps_dialog"),
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "إزالة الجامب القصير" else "Remove Short Jumps") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (arabicUi) {
                        "يحذف أوامر الجامب القصيرة والأقل من المسافة المحددة فقط مع الحفاظ التام على الجامب الطويل والمقصات وتغيير الألوان."
                    } else {
                        "Removes only short jump commands shorter than the selected threshold while keeping long jumps, trims, and color changes intact."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (hasSelection) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(if (arabicUi) "كل التصميم" else "Whole Design", wholeDesign) { wholeDesign = true }
                        ChoiceChip(if (arabicUi) "المحدد فقط" else "Selected Only", !wholeDesign) { wholeDesign = false }
                    }
                }

                Text(
                    text = if (arabicUi) {
                        "أقصى مسافة للجامب القصير المحذوف: ${"%.1f".format(thresholdMm)} مم"
                    } else {
                        "Max short jump threshold: ${"%.1f".format(thresholdMm)} mm"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(2.0f, 3.0f, 5.0f, 8.0f, 10.0f).forEach { preset ->
                        ChoiceChip("${preset.toInt()} ${if (arabicUi) "مم" else "mm"}", kotlin.math.abs(thresholdMm - preset) < 0.1f) {
                            thresholdMm = preset
                        }
                    }
                }

                Slider(
                    value = thresholdMm,
                    onValueChange = { thresholdMm = (it * 2f).roundToInt() / 2f },
                    valueRange = 1.0f..15.0f,
                    steps = 27
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        InfoLine(
                            label = if (arabicUi) "جامب قصير سيُزال (< ${"%.1f".format(thresholdMm)} مم):" else "Short jumps to remove (< ${"%.1f".format(thresholdMm)} mm):",
                            value = "${stats.shortJumpCommands}"
                        )
                        InfoLine(
                            label = if (arabicUi) "فجوات كتل قصيرة ستُوصل:" else "Short block gaps to merge:",
                            value = "${stats.sameColorShortGaps}"
                        )
                        InfoLine(
                            label = if (arabicUi) "جامب طويل سيُحفظ (≥ ${"%.1f".format(thresholdMm)} مم):" else "Long jumps preserved (≥ ${"%.1f".format(thresholdMm)} mm):",
                            value = "${stats.longJumpCommands}"
                        )
                        InfoLine(
                            label = if (arabicUi) "مقصات وتغيير ألوان محفوظة:" else "Trims & color cuts preserved:",
                            value = "${stats.preservedTrims}"
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(wholeDesign, thresholdMm)
                    onDismiss()
                },
                modifier = Modifier.testTag("remove_short_jumps_confirm_btn")
            ) {
                Text(if (arabicUi) "تطبيق إزالة الجامب" else "Remove Short Jumps")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (arabicUi) "إلغاء" else "Cancel") }
        }
    )
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        color = if (selected) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}
