package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HighlightAlt
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pentagon
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.model.CanvasFabric
import com.example.model.StartEndMode
import com.example.model.StitchType
import com.example.model.ToolMode
import com.example.ui.WilcomUiState
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCobalt
import kotlin.math.roundToInt

@Composable
fun WilcomMenuBar(
    state: WilcomUiState,
    onNewDesign: () -> Unit,
    onOpenSaved: () -> Unit,
    onImportFile: () -> Unit,
    onSaveDesign: () -> Unit,
    onExportDst: () -> Unit,
    onExportDsb: () -> Unit,
    onExportExp: () -> Unit,
    onExportEmp: () -> Unit,
    onExportEmb: () -> Unit,
    onShowWorksheet: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onSelectAll: () -> Unit,
    onToggleTrueView: () -> Unit,
    onToggleClearPaths: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleHoop: () -> Unit,
    onToggleNeedlePoints: () -> Unit,
    onToggleConnectors: () -> Unit,
    onToggleRulers: () -> Unit,
    onToggleStartEndMarkers: () -> Unit,
    onCycleFabric: () -> Unit,
    onToggleSlowRedraw: () -> Unit,
    onShowZoomDialog: () -> Unit,
    onSelectStructureTool: () -> Unit = {},
    onManualContourTool: () -> Unit = {},
    onExtractOutlineTool: () -> Unit = {},
    onReversePath: () -> Unit = {},
    onMoveToDesignStart: () -> Unit = {},
    onMoveToDesignEnd: () -> Unit = {},
    onSelectWholeStructureAutoInner: () -> Unit = {},
    onToggleAutoInnerSelection: () -> Unit = {},
    onSelectPartTool: () -> Unit,
    onBreakApartParts: () -> Unit,
    onConvertStitchType: (StitchType) -> Unit,
    onShowThinDensityDialog: () -> Unit,
    onShowSplitDesignDialog: () -> Unit,
    onShowResizeDialog: () -> Unit,
    onShowColorManagerDialog: () -> Unit,
    onShowMergeDialog: () -> Unit,
    onShowMachineStartPathDialog: () -> Unit,
    onShowCleanStitchesDialog: () -> Unit,
    onShowRemoveShortJumpsDialog: () -> Unit = {},
    onShowLeadInJumpDialog: () -> Unit,
    onShowSpeedOptimizeDialog: () -> Unit,
    onShowTrimManagerDialog: () -> Unit,
    onApplyTopChenilleChainContourStart: () -> Unit = {},
    onRemoveAllExcessTrimsAndConnect: () -> Unit = {},
    onShowWilcomProToolsDialog: () -> Unit,
    onStartEndAtLastStitch: () -> Unit,
    onShowStartEndDialog: () -> Unit,
    onMirrorH: () -> Unit,
    onMirrorV: () -> Unit,
    onRotate90: () -> Unit,
    onCenterToHoop: () -> Unit,
    onShowHoopDialog: () -> Unit,
    onShowFabricDialog: () -> Unit,
    onToggleColorObjectList: () -> Unit,
    onToggleProperties: () -> Unit,
    onToggleThemeMode: () -> Unit,
    onToggleArabic: () -> Unit,
    onToggleEditLock: () -> Unit = {}
) {
    val ar = state.arabicUi
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (ar) "ويلكم e4" else "WILCOM e4",
            style = MaterialTheme.typography.titleSmall.copy(
                color = StudioAmber,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            ),
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        MenuButton(label = if (ar) "ملف" else "File", tag = "menu_file") { closeAndRun ->
            DropdownMenuItem(text = { Text(if (ar) "تصميم جديد" else "New Design") }, onClick = { closeAndRun(onNewDesign) })
            DropdownMenuItem(text = { Text(if (ar) "التصاميم المحفوظة" else "Open Saved Designs") }, onClick = { closeAndRun(onOpenSaved) })
            DropdownMenuItem(text = { Text(if (ar) "استيراد DST / DSB / EMP / EMB" else "Import .DST / .DSB / .EMP / .EMB") }, onClick = { closeAndRun(onImportFile) })
            DropdownMenuItem(text = { Text(if (ar) "دمج تصميمين معاً بسلاسة..." else "Merge Two Designs...") }, onClick = { closeAndRun(onShowMergeDialog) })
            DropdownMenuItem(text = { Text(if (ar) "حفظ التصميم" else "Save Design (.EMB)") }, onClick = { closeAndRun(onSaveDesign) })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (ar) "تصدير ماكينة Tajima (.DST)" else "Export Machine File (.DST)") }, onClick = { closeAndRun(onExportDst) })
            DropdownMenuItem(text = { Text(if (ar) "تصدير ماكينة Barudan (.DSB)" else "Export Barudan (.DSB)") }, onClick = { closeAndRun(onExportDsb) })
            DropdownMenuItem(text = { Text(if (ar) "تصدير صيغة ويلكم الكاملة (.EMP)" else "Export Wilcom Package (.EMP)") }, onClick = { closeAndRun(onExportEmp) })
            DropdownMenuItem(text = { Text(if (ar) "تصدير Melco (.EXP)" else "Export Melco (.EXP)") }, onClick = { closeAndRun(onExportExp) })
            DropdownMenuItem(text = { Text(if (ar) "حفظ نسخة (.EMB.JSON)" else "Export Project (.EMB.JSON)") }, onClick = { closeAndRun(onExportEmb) })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (ar) "ورقة الإنتاج والتشغيل" else "Production Worksheet") }, onClick = { closeAndRun(onShowWorksheet) })
        }

        MenuButton(label = if (ar) "تحرير" else "Edit", tag = "menu_edit") { closeAndRun ->
            DropdownMenuItem(text = { Text(if (ar) "تراجع" else "Undo") }, enabled = state.canUndo, onClick = { closeAndRun(onUndo) })
            DropdownMenuItem(text = { Text(if (ar) "إعادة" else "Redo") }, enabled = state.canRedo, onClick = { closeAndRun(onRedo) })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (ar) "نسخ" else "Copy") }, onClick = { closeAndRun(onCopy) })
            DropdownMenuItem(text = { Text(if (ar) "لصق" else "Paste") }, onClick = { closeAndRun(onPaste) })
            DropdownMenuItem(text = { Text(if (ar) "تكرار" else "Duplicate") }, onClick = { closeAndRun(onDuplicate) })
            DropdownMenuItem(
                text = { Text("${if (state.editLocked) "✓ " else ""}${if (ar) "🔒 قفل التعديل (تحريك وزوم بأمان)" else "🔒 Lock Edit (Pan & Zoom Only)"}") },
                onClick = { closeAndRun(onToggleEditLock) }
            )
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (ar) "تحديد الكل" else "Select All") }, onClick = { closeAndRun(onSelectAll) })
            DropdownMenuItem(text = { Text(if (ar) "تحديد الهيكل ← داخلي تلقائي" else "Structure Select -> Auto Inner") }, onClick = { closeAndRun(onSelectStructureTool) })
            DropdownMenuItem(text = { Text(if (ar) "تحديد كونتور يدوي (باليد / نقاط)" else "Manual Contour (Freehand / Polygon)") }, onClick = { closeAndRun(onManualContourTool) })
            DropdownMenuItem(text = { Text(if (ar) "نزع تحديد من الرسمة (بالضغط)" else "Extract Outline from Design") }, onClick = { closeAndRun(onExtractOutlineTool) })
            DropdownMenuItem(text = { Text(if (ar) "تحديد داخلي تلقائي لكامل التصميم" else "Auto Inner Select Full Design") }, onClick = { closeAndRun(onSelectWholeStructureAutoInner) })
            DropdownMenuItem(
                text = { Text("${if (state.autoInnerSelectionEnabled) "✓ " else ""}${if (ar) "تفعيل التحديد الداخلي التلقائي" else "Auto Inner Selection Mode"}") },
                onClick = { closeAndRun(onToggleAutoInnerSelection) }
            )
            DropdownMenuItem(text = { Text(if (ar) "تحديد جزء منفرد (صندوق/ضغط)" else "Select Individual Part") }, onClick = { closeAndRun(onSelectPartTool) })
            DropdownMenuItem(text = { Text(if (ar) "فك الأجزاء المنفصلة" else "Break Apart Jump Parts") }, onClick = { closeAndRun(onBreakApartParts) })
            DropdownMenuItem(text = { Text(if (ar) "حذف المحدد" else "Delete Selected") }, onClick = { closeAndRun(onDelete) })
        }

        MenuButton(label = if (ar) "عرض" else "View", tag = "menu_view") { closeAndRun ->
            DropdownMenuItem(
                text = { Text("${if (state.view.trueView) "✓ " else ""}${if (ar) "العرض الحقيقي TrueView" else "TrueView (T)"}") },
                onClick = { closeAndRun(onToggleTrueView) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.view.clearPathsMode) "✓ " else ""}${if (ar) "مسارات وشكل واضح (فحص)" else "Clear Paths & Shape"}") },
                onClick = { closeAndRun(onToggleClearPaths) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.view.showGrid) "✓ " else ""}${if (ar) "الشبكة" else "Show Grid"}") },
                onClick = { closeAndRun(onToggleGrid) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.view.showHoop) "✓ " else ""}${if (ar) "الطارة" else "Show Hoop"}") },
                onClick = { closeAndRun(onToggleHoop) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.view.showNeedlePoints) "✓ " else ""}${if (ar) "نقاط الإبرة" else "Needle Points"}") },
                onClick = { closeAndRun(onToggleNeedlePoints) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.view.showConnectors) "✓ " else ""}${if (ar) "خطوط النط" else "Connectors / Jumps"}") },
                onClick = { closeAndRun(onToggleConnectors) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.view.showRulers) "✓ " else ""}${if (ar) "المسطرة" else "Rulers (mm)"}") },
                onClick = { closeAndRun(onToggleRulers) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.view.showStartEndMarkers) "✓ " else ""}${if (ar) "علامات البداية والنهاية" else "Start / End Markers"}") },
                onClick = { closeAndRun(onToggleStartEndMarkers) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إعدادات الزوم والتقريب..." else "Zoom Presets...") },
                onClick = { closeAndRun(onShowZoomDialog) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (ar) "لون القماش: ${state.view.canvasFabric.labelAr}" else "Fabric Color: ${state.view.canvasFabric.label}") },
                onClick = { closeAndRun(onCycleFabric) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "مشغل الغرز Slow Redraw" else "Slow Redraw Player") },
                onClick = { closeAndRun(onToggleSlowRedraw) }
            )
        }

        MenuButton(label = if (ar) "الغرز" else "Stitch", tag = "menu_stitch") { closeAndRun ->
            DropdownMenuItem(text = { Text(if (ar) "تحويل إلى تاتامي" else "Convert to Tatami") }, onClick = { closeAndRun { onConvertStitchType(StitchType.TATAMI) } })
            DropdownMenuItem(text = { Text(if (ar) "تحويل إلى ساتان" else "Convert to Satin") }, onClick = { closeAndRun { onConvertStitchType(StitchType.SATIN) } })
            DropdownMenuItem(text = { Text(if (ar) "تحويل إلى رن" else "Convert to Run") }, onClick = { closeAndRun { onConvertStitchType(StitchType.RUN) } })
            DropdownMenuItem(text = { Text(if (ar) "تحويل إلى موس (شنيط)" else "Convert to Chenille Moss") }, onClick = { closeAndRun { onConvertStitchType(StitchType.CHENILLE_MOSS) } })
            DropdownMenuItem(text = { Text(if (ar) "تحويل إلى سلسلة (شنيط)" else "Convert to Chenille Chain") }, onClick = { closeAndRun { onConvertStitchType(StitchType.CHENILLE_CHAIN) } })
            DropdownMenuItem(text = { Text(if (ar) "تحويل إلى أبليكية" else "Convert to Appliqué") }, onClick = { closeAndRun { onConvertStitchType(StitchType.APPLIQUE) } })
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (ar) "أدوات ويلكم الاحترافية (جودة وتجهيز الماكينة)..." else "Wilcom Pro Tools (Quality & Machine Prep)...") },
                onClick = { closeAndRun(onShowWilcomProToolsDialog) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (ar) "خف كثافة لون أو كل الألوان..." else "Thin Color / All Colors Density...") },
                onClick = { closeAndRun(onShowThinDensityDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إدارة الألوان (دمج / فصل / حذف / إضافة)..." else "Color Manager (Merge / Split / Delete)...") },
                onClick = { closeAndRun(onShowColorManagerDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "فصل التصميم (مع حفظ البداية والنهاية)..." else "Split Design (Keep Start & End)...") },
                onClick = { closeAndRun(onShowSplitDesignDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "تحديد جزء منفرد وحذفه أو تحريكه" else "Select & Isolate Part Tool") },
                onClick = { closeAndRun(onSelectPartTool) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "فك التصميم إلى أجزاء منفصلة" else "Break Into Separate Parts") },
                onClick = { closeAndRun(onBreakApartParts) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (ar) "تحديد بداية ومسار الماكينة (من فوق / أسفل / نقطة)..." else "Machine Start Position & Path...") },
                onClick = { closeAndRun(onShowMachineStartPathDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "تسريع التصميم للماكينة الحقيقية..." else "Machine Speed Optimizer...") },
                onClick = { closeAndRun(onShowSpeedOptimizeDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إدارة المقص (إضافة / إزالة / تلقائي)..." else "Trim Manager (Add / Remove / Auto)...") },
                onClick = { closeAndRun(onShowTrimManagerDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إزالة الغرز الميتة والمقصات الوهمية..." else "Clean Dead Stitches & Phantom Trims...") },
                onClick = { closeAndRun(onShowCleanStitchesDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "نزع تحديد من الرسمة وعزله للتعديل" else "Extract & Isolate Outline from Design") },
                onClick = { closeAndRun(onExtractOutlineTool) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "عكس مسار البداية والنهاية للمحدد" else "Reverse Start / End Path") },
                onClick = { closeAndRun(onReversePath) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "نقل المحدد لأول التصميم (البداية)" else "Move Selected to Design Start") },
                onClick = { closeAndRun(onMoveToDesignStart) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "نقل المحدد لآخر التصميم (النهاية)" else "Move Selected to Design End") },
                onClick = { closeAndRun(onMoveToDesignEnd) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (ar) "تشغيل كونتور شنيط من فوق (سلسلة 3مم)" else "Top 3mm Chenille Chain Contour Start") },
                onClick = { closeAndRun(onApplyTopChenilleChainContourStart) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إلغاء كل المقصات الزائدة وتوصيل الرسمة" else "Strip All Excess Trims & Connect") },
                onClick = { closeAndRun(onRemoveAllExcessTrimsAndConnect) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إزالة الجامب القصير (أقل من مسافة)..." else "Remove Short Jumps (< mm)...") },
                onClick = { closeAndRun(onShowRemoveShortJumpsDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إضافة جامب قبل بدء التطريز (5 سم / 10 سم)..." else "Pre-Stitch Lead-In Jump (5 cm / 10 cm)...") },
                onClick = { closeAndRun(onShowLeadInJumpDialog) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "البداية والنهاية عند آخر غرزة" else "Start & End at Last Stitch") },
                onClick = { closeAndRun(onStartEndAtLastStitch) }
            )
            DropdownMenuItem(
                text = { Text(if (ar) "إعدادات نقطة البداية والنهاية..." else "Start & End Settings...") },
                onClick = { closeAndRun(onShowStartEndDialog) }
            )
        }

        MenuButton(label = if (ar) "ترتيب" else "Arrange", tag = "menu_arrange") { closeAndRun ->
            DropdownMenuItem(text = { Text(if (ar) "تصغير أو تكبير الطول والعرض..." else "Resize Width & Height...") }, onClick = { closeAndRun(onShowResizeDialog) })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (ar) "قلب أفقي" else "Mirror Horizontal") }, onClick = { closeAndRun(onMirrorH) })
            DropdownMenuItem(text = { Text(if (ar) "قلب رأسي" else "Mirror Vertical") }, onClick = { closeAndRun(onMirrorV) })
            DropdownMenuItem(text = { Text(if (ar) "تدوير 90°" else "Rotate 90° CW") }, onClick = { closeAndRun(onRotate90) })
            DropdownMenuItem(text = { Text(if (ar) "توسيط في الطارة" else "Center to Hoop") }, onClick = { closeAndRun(onCenterToHoop) })
        }

        MenuButton(label = if (ar) "الماكينة" else "Machine", tag = "menu_machine") { closeAndRun ->
            DropdownMenuItem(text = { Text(if (ar) "اختيار الطارة Hoop" else "Select Hoop...") }, onClick = { closeAndRun(onShowHoopDialog) })
            DropdownMenuItem(text = { Text(if (ar) "إعدادات القماش Auto Fabric" else "Auto Fabric Assistant...") }, onClick = { closeAndRun(onShowFabricDialog) })
        }

        MenuButton(label = if (ar) "النوافذ" else "Window", tag = "menu_window") { closeAndRun ->
            DropdownMenuItem(
                text = { Text("${if (state.dockers.colorObjectList) "✓ " else ""}${if (ar) "قائمة الألوان والكائنات" else "Color-Object List"}") },
                onClick = { closeAndRun(onToggleColorObjectList) }
            )
            DropdownMenuItem(
                text = { Text("${if (state.dockers.objectProperties) "✓ " else ""}${if (ar) "خصائص الكائن" else "Object Properties"}") },
                onClick = { closeAndRun(onToggleProperties) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (ar) "تغيير مظهر الواجهة (فاتح/داكن)" else "Toggle Light / Dark Studio") },
                onClick = { closeAndRun(onToggleThemeMode) }
            )
        }

        Spacer(Modifier.width(6.dp))
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onToggleArabic)
                .testTag("language_toggle"),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = if (ar) "EN" else "عربي",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun MenuButton(
    label: String,
    tag: String,
    content: @Composable (closeAndRun: (() -> Unit) -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .clickable { expanded = true }
                .padding(horizontal = 8.dp, vertical = 7.dp)
                .testTag(tag)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (expanded) {
            DropdownMenu(expanded = true, onDismissRequest = { expanded = false }) {
                content { action ->
                    expanded = false
                    scope.launch {
                        delay(70L)
                        action()
                    }
                }
            }
        }
    }
}

@Composable
fun DocumentTabsBar(
    state: WilcomUiState,
    onSelectTab: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onNewTab: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        state.tabs.forEachIndexed { idx, doc ->
            val selected = idx == state.activeTabIndex
            Surface(
                modifier = Modifier
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                    .clickable { onSelectTab(idx) },
                color = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, StudioCobalt.copy(alpha = 0.6f)) else null
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = doc.name + if (doc.isDirty) " *" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.tabs.size > 1) {
                        Spacer(Modifier.width(2.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onCloseTab(idx) }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close tab",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        IconButton(onClick = onNewTab, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Default.Add, contentDescription = "New tab", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun StandardAndViewToolbar(
    state: WilcomUiState,
    onNew: () -> Unit,
    onOpenSaved: () -> Unit,
    onSave: () -> Unit,
    onExportDst: () -> Unit,
    onExportDsb: () -> Unit,
    onExportEmp: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onToggleTrueView: () -> Unit,
    onToggleClearPaths: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleHoop: () -> Unit,
    onToggleSlowRedraw: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomFit: () -> Unit,
    onShowZoomDialog: () -> Unit,
    onSelectStructureTool: () -> Unit = {},
    onManualContourTool: () -> Unit = {},
    onExtractOutlineTool: () -> Unit = {},
    onReversePath: () -> Unit = {},
    onMoveToDesignStart: () -> Unit = {},
    onMoveToDesignEnd: () -> Unit = {},
    onToggleAutoInnerSelection: () -> Unit = {},
    onSelectPartTool: () -> Unit,
    onBreakApartParts: () -> Unit,
    onShowThinDensityDialog: () -> Unit,
    onShowSplitDesignDialog: () -> Unit,
    onShowResizeDialog: () -> Unit,
    onShowColorManagerDialog: () -> Unit,
    onShowMergeDialog: () -> Unit,
    onShowMachineStartPathDialog: () -> Unit,
    onShowCleanStitchesDialog: () -> Unit,
    onShowRemoveShortJumpsDialog: () -> Unit = {},
    onShowLeadInJumpDialog: () -> Unit,
    onShowSpeedOptimizeDialog: () -> Unit,
    onShowTrimManagerDialog: () -> Unit,
    onApplyTopChenilleChainContourStart: () -> Unit = {},
    onRemoveAllExcessTrimsAndConnect: () -> Unit = {},
    onShowWilcomProToolsDialog: () -> Unit,
    onStartEndAtLastStitch: () -> Unit,
    onToggleEditLock: () -> Unit = {}
) {
    val ar = state.arabicUi
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolbarIconBtn(Icons.Default.NoteAdd, if (ar) "جديد" else "New", onNew)
        ToolbarIconBtn(Icons.Default.FolderOpen, if (ar) "فتح" else "Open", onOpenSaved)
        ToolbarIconBtn(Icons.Default.Save, if (ar) "حفظ" else "Save", onSave)
        ToolbarChipBtn(label = if (ar) "تصدير DST" else "DST", active = false, tag = "toolbar_export_dst", onClick = onExportDst)
        ToolbarChipBtn(label = if (ar) "DSB" else "DSB", active = false, tag = "toolbar_export_dsb", onClick = onExportDsb)
        ToolbarChipBtn(label = if (ar) "EMP" else "EMP", active = false, tag = "toolbar_export_emp", onClick = onExportEmp)
        ToolbarDivider()
        ToolbarIconBtn(Icons.AutoMirrored.Filled.Undo, if (ar) "تراجع" else "Undo", onUndo, enabled = state.canUndo)
        ToolbarIconBtn(Icons.AutoMirrored.Filled.Redo, if (ar) "إعادة" else "Redo", onRedo, enabled = state.canRedo)
        ToolbarIconBtn(Icons.Default.ContentCopy, if (ar) "تكرار" else "Duplicate", onDuplicate, enabled = !state.editLocked && state.selectedObjectIds.isNotEmpty())
        ToolbarIconBtn(Icons.Default.Delete, if (ar) "حذف" else "Delete", onDelete, enabled = !state.editLocked && state.selectedObjectIds.isNotEmpty())
        ToolbarChipBtn(
            label = if (ar) (if (state.editLocked) "🔒 مقفول (فك)" else "🔓 قفل التعديل") else (if (state.editLocked) "🔒 Locked" else "🔓 Lock Edit"),
            active = state.editLocked,
            tag = "toolbar_edit_lock",
            onClick = onToggleEditLock
        )
        ToolbarChipBtn(
            label = if (ar) "تغيير الحجم" else "Resize",
            active = false,
            tag = "toolbar_resize_design",
            onClick = onShowResizeDialog
        )
        ToolbarDivider()
        ToolbarChipBtn(
            label = if (ar) "عرض ثلاثي 3D" else "TrueView",
            active = state.view.trueView && !state.view.clearPathsMode,
            tag = "toggle_trueview",
            onClick = onToggleTrueView
        )
        ToolbarChipBtn(
            label = if (ar) "مسارات واضحة" else "Clear Paths",
            active = state.view.clearPathsMode,
            tag = "toolbar_clear_paths",
            onClick = onToggleClearPaths
        )
        ToolbarIconBtn(
            icon = Icons.Default.GridOn,
            desc = if (ar) "الشبكة" else "Grid",
            active = state.view.showGrid,
            onClick = onToggleGrid
        )
        ToolbarIconBtn(
            icon = Icons.Default.CenterFocusStrong,
            desc = if (ar) "الطارة" else "Hoop",
            active = state.view.showHoop,
            onClick = onToggleHoop
        )
        ToolbarChipBtn(
            label = if (ar) "تشغيل الغرز" else "Slow Redraw",
            active = state.slowRedraw.active,
            tag = "toggle_slow_redraw",
            onClick = onToggleSlowRedraw
        )
        ToolbarDivider()
        ToolbarChipBtn(
            label = if (ar) "تحديد الهيكل" else "Structure",
            active = state.activeTool == ToolMode.SELECT_STRUCTURE,
            tag = "toolbar_select_structure",
            onClick = onSelectStructureTool
        )
        ToolbarChipBtn(
            label = if (ar) "كونتور يدوي" else "Contour",
            active = state.activeTool == ToolMode.MANUAL_CONTOUR,
            tag = "toolbar_manual_contour",
            onClick = onManualContourTool
        )
        ToolbarChipBtn(
            label = if (ar) "نزع التحديد" else "Extract",
            active = state.activeTool == ToolMode.EXTRACT_OUTLINE,
            tag = "toolbar_extract_outline",
            onClick = onExtractOutlineTool
        )
        ToolbarChipBtn(
            label = if (ar) "عكس البداية" else "Reverse",
            active = false,
            tag = "toolbar_reverse_path",
            onClick = onReversePath
        )
        ToolbarChipBtn(
            label = if (ar) "أول التصميم" else "First",
            active = false,
            tag = "toolbar_move_to_start",
            onClick = onMoveToDesignStart
        )
        ToolbarChipBtn(
            label = if (ar) "آخر التصميم" else "Last",
            active = false,
            tag = "toolbar_move_to_end",
            onClick = onMoveToDesignEnd
        )
        ToolbarChipBtn(
            label = if (ar) "داخلي تلقائي" else "Auto Inner",
            active = state.autoInnerSelectionEnabled,
            tag = "toolbar_auto_inner_toggle",
            onClick = onToggleAutoInnerSelection
        )
        ToolbarChipBtn(
            label = if (ar) "تحديد جزء" else "Part",
            active = state.activeTool == ToolMode.SELECT_PART,
            tag = "toolbar_select_part",
            onClick = onSelectPartTool
        )
        ToolbarChipBtn(
            label = if (ar) "فك الأجزاء" else "Break",
            active = false,
            tag = "toolbar_break_parts",
            onClick = onBreakApartParts
        )
        ToolbarChipBtn(
            label = if (ar) "إدارة الألوان" else "Colors",
            active = false,
            tag = "toolbar_color_manager",
            onClick = onShowColorManagerDialog
        )
        ToolbarChipBtn(
            label = if (ar) "دمج تصميمين" else "Merge",
            active = false,
            tag = "toolbar_merge_designs",
            onClick = onShowMergeDialog
        )
        ToolbarChipBtn(
            label = if (ar) "خف الغرز" else "Thin",
            active = false,
            tag = "toolbar_thin_density",
            onClick = onShowThinDensityDialog
        )
        ToolbarChipBtn(
            label = if (ar) "فصل التصميم" else "Split",
            active = false,
            tag = "toolbar_split_design",
            onClick = onShowSplitDesignDialog
        )
        ToolbarChipBtn(
            label = if (ar) "مسار البداية" else "Start Path",
            active = state.activeTool == ToolMode.SET_MACHINE_START,
            tag = "toolbar_machine_start_path",
            onClick = onShowMachineStartPathDialog
        )
        ToolbarChipBtn(
            label = if (ar) "تسريع الماكينة" else "Speed Boost",
            active = false,
            tag = "toolbar_speed_optimize",
            onClick = onShowSpeedOptimizeDialog
        )
        ToolbarChipBtn(
            label = if (ar) "أدوات ويلكم" else "Wilcom Pro",
            active = false,
            tag = "toolbar_wilcom_pro_tools",
            onClick = onShowWilcomProToolsDialog
        )
        ToolbarChipBtn(
            label = if (ar) "إدارة المقص ✂" else "Trims ✂",
            active = state.activeTool == ToolMode.ADD_TRIM || state.activeTool == ToolMode.REMOVE_TRIM,
            tag = "toolbar_trim_manager",
            onClick = onShowTrimManagerDialog
        )
        ToolbarChipBtn(
            label = if (ar) "تنظيف الغرز" else "Clean Stitches",
            active = false,
            tag = "toolbar_clean_stitches",
            onClick = onShowCleanStitchesDialog
        )
        ToolbarChipBtn(
            label = if (ar) "إزالة الجامب" else "Remove Jumps",
            active = false,
            tag = "toolbar_remove_jumps",
            onClick = onShowRemoveShortJumpsDialog
        )
        ToolbarChipBtn(
            label = if (ar) "شنيط من فوق 3مم" else "Top Chain 3mm",
            active = state.activeDoc.objects.any { it.groupId == "chenille_chain_contour_start" },
            tag = "toolbar_top_chain_contour",
            onClick = onApplyTopChenilleChainContourStart
        )
        ToolbarChipBtn(
            label = if (ar) "إزالة كل المقصات" else "No Trims",
            active = !state.activeDoc.trimOnColorChange,
            tag = "toolbar_strip_all_trims",
            onClick = onRemoveAllExcessTrimsAndConnect
        )
        ToolbarChipBtn(
            label = if (ar) "جامب بداية" else "Lead Jump",
            active = state.activeDoc.leadInJumpOffsetMm != null,
            tag = "toolbar_lead_jump",
            onClick = onShowLeadInJumpDialog
        )
        ToolbarChipBtn(
            label = if (ar) "بداية=آخر غرزة" else "S=E Last",
            active = state.activeDoc.startEndMode == StartEndMode.AT_LAST_STITCH,
            tag = "toolbar_start_end_last",
            onClick = onStartEndAtLastStitch
        )
        ToolbarDivider()
        ToolbarIconBtn(Icons.Default.ZoomIn, if (ar) "تكبير" else "Zoom In", onZoomIn)
        ToolbarIconBtn(Icons.Default.ZoomOut, if (ar) "تصغير" else "Zoom Out", onZoomOut)
        ToolbarIconBtn(Icons.Default.FitScreen, if (ar) "ملاءمة الشاشة" else "Zoom Fit", onZoomFit)
        ToolbarChipBtn(
            label = "${(state.zoom * 100).roundToInt()}%",
            active = false,
            tag = "toolbar_zoom_dialog",
            onClick = onShowZoomDialog
        )
    }
}

@Composable
fun LeftDigitizingToolbox(
    state: WilcomUiState,
    onSelectTool: (ToolMode) -> Unit,
    onOpenLettering: () -> Unit,
    onOpenMonogram: () -> Unit,
    onPickBackdropImage: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(52.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        val tools: List<Pair<ToolMode, ImageVector>> = listOf(
            ToolMode.SELECT to Icons.Default.NearMe,
            ToolMode.SELECT_STRUCTURE to Icons.Default.HighlightAlt,
            ToolMode.MANUAL_CONTOUR to Icons.Default.Draw,
            ToolMode.EXTRACT_OUTLINE to Icons.Default.Layers,
            ToolMode.SELECT_PART to Icons.Default.CropFree,
            ToolMode.RESHAPE to Icons.Default.Edit,
            ToolMode.COMPLEX_FILL to Icons.Default.Pentagon,
            ToolMode.INPUT_A to Icons.Default.Gesture,
            ToolMode.RUN_LINE to Icons.Default.Timeline,
            ToolMode.TRIPLE_RUN_LINE to Icons.Default.ShowChart,
            ToolMode.SATIN_BORDER to Icons.Default.BorderOuter,
            ToolMode.RECTANGLE to Icons.Default.CropSquare,
            ToolMode.ELLIPSE to Icons.Default.RadioButtonUnchecked,
            ToolMode.STAR to Icons.Default.Star,
            ToolMode.HEART to Icons.Default.Favorite,
            ToolMode.LETTERING to Icons.Default.TextFields,
            ToolMode.MONOGRAM to Icons.Default.Texture,
            ToolMode.ZOOM to Icons.Default.ZoomIn,
            ToolMode.PAN_MEASURE to Icons.Default.OpenWith,
            ToolMode.ADD_TRIM to Icons.Default.ContentCut,
            ToolMode.REMOVE_TRIM to Icons.Default.Clear
        )

        val ar = state.arabicUi
        for ((tool, icon) in tools) {
            val active = state.activeTool == tool
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) StudioCobalt else Color.Transparent)
                    .border(
                        width = if (active) 1.dp else 0.dp,
                        color = if (active) Color.White.copy(alpha = 0.4f) else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable {
                        when (tool) {
                            ToolMode.LETTERING -> onOpenLettering()
                            ToolMode.MONOGRAM -> onOpenMonogram()
                            else -> onSelectTool(tool)
                        }
                    }
                    .testTag("tool_${tool.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (ar) tool.labelAr else tool.label,
                        tint = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (ar) {
                            when (tool) {
                                ToolMode.SELECT_STRUCTURE -> "الهيكل"
                                ToolMode.MANUAL_CONTOUR -> "كونتور"
                                ToolMode.EXTRACT_OUTLINE -> "نزع"
                                ToolMode.SELECT_PART -> "جزء"
                                ToolMode.ADD_TRIM -> "مقص+"
                                ToolMode.REMOVE_TRIM -> "مقص-"
                                else -> tool.labelAr.substringBefore(" ")
                            }
                        } else tool.shortcut,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (active) Color.White.copy(alpha = 0.95f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))

        // Auto-Digitize / Photo Backdrop button
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(StudioAmber.copy(alpha = 0.16f))
                .clickable(onClick = onPickBackdropImage)
                .testTag("tool_auto_digitize"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = if (ar) "تحويل صورة تلقائياً" else "Auto-Digitize Photo",
                    tint = StudioAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (ar) "صورة" else "IMG",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    color = StudioAmber
                )
            }
        }
    }
}

@Composable
private fun ToolbarIconBtn(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) StudioCobalt.copy(alpha = 0.25f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                active -> StudioCobalt
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun ToolbarChipBtn(
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .padding(horizontal = 3.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        color = if (active) StudioCobalt else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (active) StudioCobalt else MaterialTheme.colorScheme.outline
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun ToolbarDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(20.dp)
            .background(MaterialTheme.colorScheme.outline)
    )
}
