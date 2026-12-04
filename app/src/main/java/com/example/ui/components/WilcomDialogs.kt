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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DesignEntity
import com.example.engine.ThreadCatalog
import com.example.model.DesignDocument
import com.example.model.LetteringCurve
import com.example.model.LetteringFontStyle
import com.example.model.StartEndMode
import com.example.model.StitchType
import com.example.model.ThreadColor
import com.example.ui.theme.StudioCobalt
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
    var stitchType by remember { mutableStateOf(StitchType.SATIN) }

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
                    ChoiceChip(if (arabicUi) "ساتان" else "Satin", stitchType == StitchType.SATIN) { stitchType = StitchType.SATIN }
                    ChoiceChip(if (arabicUi) "رن" else "Run", stitchType == StitchType.RUN) { stitchType = StitchType.RUN }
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
    onExportDst: () -> Unit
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
            Button(onClick = { onDismiss(); onExportDst() }) {
                Text(if (arabicUi) "تصدير .DST" else "Export .DST")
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
                        Text(if (arabicUi) "فتح .DST" else "Import .DST")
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
                    "تم اختيار صورة (${bitmap.width}×${bitmap.height}). هل تريد وضعها كخلفية للشف والرسم فوقها، أم تحويلها تلقائياً إلى غرز تاتامي؟"
                } else {
                    "Image loaded (${bitmap.width}×${bitmap.height}). Place it as a tracing backdrop behind the grid, or run Auto-Digitize to convert color regions into Tatami stitches?"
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
    onConfirm: (reductionPercent: Float, minStitchMm: Float, stripUnderlay: Boolean, wholeDesign: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var reductionPercent by remember { mutableFloatStateOf(20f) }
    var minStitchMm by remember { mutableFloatStateOf(0.55f) }
    var stripUnderlay by remember { mutableStateOf(true) }
    var wholeDesign by remember { mutableStateOf(!hasSelection) }

    val targetStitches = if (wholeDesign || !hasSelection) doc.totalStitches else selectedStitchesCount
    val estAfter = (targetStitches * (1f - reductionPercent / 100f)).roundToInt().coerceAtLeast(1)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "خف كثافة الغرز" else "Reduce Stitch Density") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (arabicUi) {
                        "تخفيف الغرز المتقاربة وزيادة المسافة بين السطور لتخفيف شد القماش وسرعة التشغيل."
                    } else {
                        "Increases stitch spacing and removes tiny micro-stitches to make embroidery lighter and faster."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasSelection) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChoiceChip(if (arabicUi) "كامل التصميم" else "Whole Design", wholeDesign) { wholeDesign = true }
                        ChoiceChip(if (arabicUi) "الكائن المحدد" else "Selected Only", !wholeDesign) { wholeDesign = false }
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
                    androidx.compose.material3.Switch(checked = stripUnderlay, onCheckedChange = { stripUnderlay = it })
                }

                InfoLine(
                    if (arabicUi) "الغرز المتوقعة" else "Est. Stitches",
                    "$targetStitches -> ~$estAfter"
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(reductionPercent, minStitchMm, stripUnderlay, wholeDesign); onDismiss() }) {
                Text(if (arabicUi) "تطبيق الخف" else "Apply Reduction")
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
    onSelectPercent: (Int) -> Unit,
    onZoomFit: () -> Unit,
    onResetCenter: () -> Unit,
    onDismiss: () -> Unit
) {
    var draftPercent by remember { mutableFloatStateOf((currentZoom * 100f).coerceIn(35f, 800f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (arabicUi) "التحكم في الزوم والتقريب" else "Zoom Level & View") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${if (arabicUi) "نسبة الزوم" else "Zoom"}: ${draftPercent.roundToInt()}%",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = draftPercent,
                    onValueChange = { draftPercent = it },
                    valueRange = 35f..600f
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(50, 75, 100, 150, 200, 300, 400).forEach { pct ->
                        ChoiceChip("$pct%", draftPercent.roundToInt() == pct) {
                            draftPercent = pct.toFloat()
                            onSelectPercent(pct)
                            onDismiss()
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { onZoomFit(); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (arabicUi) "ملاءمة الشاشة" else "Zoom Fit")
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
