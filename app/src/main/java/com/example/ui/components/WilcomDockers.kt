package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.StitchEngine
import com.example.model.EmbroideryObject
import com.example.model.StitchParams
import com.example.model.StitchType
import com.example.model.TatamiPattern
import com.example.model.UnderlayType
import com.example.ui.WilcomUiState
import com.example.ui.theme.StudioCobalt
import com.example.util.LocaleNumberUtils
import kotlin.math.roundToInt

@Composable
fun ColorObjectListDocker(
    state: WilcomUiState,
    onSelectObject: (String) -> Unit,
    onToggleVisible: (String) -> Unit,
    onToggleLocked: (String) -> Unit,
    onMoveSequence: (String, Int) -> Unit,
    onToggleByColor: () -> Unit,
    onSplitColor: (Int) -> Unit = {},
    onThinColor: (Int) -> Unit = {},
    onDeleteColor: (Int) -> Unit = {},
    onOpenColorManager: () -> Unit = {},
    onReversePath: (String) -> Unit = {},
    onStartFromTop: (String) -> Unit = {},
    onStartFromBottom: (String) -> Unit = {},
    onMoveToStart: (String) -> Unit = {},
    onMoveToEnd: (String) -> Unit = {},
    onDeleteObject: (String) -> Unit = {},
    onIsolateAsOutline: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ar = state.arabicUi
    val doc = state.activeDoc
    val colorMap = remember(doc.palette) { doc.palette.associateBy { it.index } }

    Surface(
        modifier = modifier
            .width(276.dp)
            .fillMaxHeight()
            .testTag("docker_color_object_list"),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (ar) "قائمة الألوان والكائنات" else "Color-Object List",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onToggleByColor),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = if (state.dockers.colorListByColor) {
                            if (ar) "باللون" else "By Color"
                        } else {
                            if (ar) "بالكائن" else "By Object"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioCobalt,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider()

            if (doc.objects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (ar) "لا توجد كائنات بعد.\nاستخدم أدوات الرسم على اليسار." else "No objects yet.\nUse digitizing tools on the left.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (state.dockers.colorListByColor) {
                val grouped = doc.objects.groupBy { it.colorIndex }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenColorManager)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = StudioCobalt.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (ar) "فتح مدير الألوان (دمج / إضافة / خف)" else "Open Color Manager (Merge / Add / Thin)",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioCobalt,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                HorizontalDivider()
                LazyColumn(modifier = Modifier.weight(1f)) {
                    grouped.forEach { (colorIdx, objs) ->
                        val thread = colorMap[colorIdx]
                        item(key = "color_$colorIdx") {
                            val totalStitches = objs.sumOf { it.stitchCount }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectObject(objs.first().id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(thread?.argb ?: 0xFF1D4ED8))
                                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${thread?.code ?: ""} ${if (ar) (thread?.nameAr ?: "لون ${colorIdx + 1}") else (thread?.name ?: "Color ${colorIdx + 1}")}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = if (ar) "${objs.size} كائن • $totalStitches غرزة" else "${objs.size} objects • $totalStitches st",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { onSplitColor(colorIdx) },
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = if (ar) "فصل" else "Split",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { onThinColor(colorIdx) },
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = if (ar) "خف اللون" else "Thin",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { onDeleteColor(colorIdx) },
                                        color = Color(0xFFDC2626).copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = if (ar) "حذف" else "Delete",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFDC2626),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            } else {
                val selectedObj = state.selectedObject
                if (selectedObj != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(StudioCobalt.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = if (ar) "تعديل المحدد: ${selectedObj.name}" else "Selected: ${selectedObj.name}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = StudioCobalt,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { onStartFromTop(selectedObj.id) },
                                enabled = !selectedObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("obj_list_start_top_btn")
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(if (ar) "بداية أعلى" else "Top Start", fontSize = 11.sp)
                            }
                            FilledTonalButton(
                                onClick = { onStartFromBottom(selectedObj.id) },
                                enabled = !selectedObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("obj_list_start_bottom_btn")
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(if (ar) "بداية أسفل" else "Bottom Start", fontSize = 11.sp)
                            }
                            FilledTonalButton(
                                onClick = { onReversePath(selectedObj.id) },
                                enabled = !selectedObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("obj_list_reverse_path_btn")
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "عكس البداية" else "Reverse", fontSize = 11.sp)
                            }
                            FilledTonalButton(
                                onClick = { onMoveToStart(selectedObj.id) },
                                enabled = !state.editLocked && doc.objects.size > 1,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("obj_list_move_start_btn")
                            ) {
                                Icon(Icons.Default.VerticalAlignTop, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(if (ar) "أول التصميم" else "First", fontSize = 11.sp)
                            }
                            FilledTonalButton(
                                onClick = { onMoveToEnd(selectedObj.id) },
                                enabled = !state.editLocked && doc.objects.size > 1,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("obj_list_move_end_btn")
                            ) {
                                Icon(Icons.Default.VerticalAlignBottom, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(if (ar) "آخر التصميم" else "Last", fontSize = 11.sp)
                            }
                            if (selectedObj.groupId != "extracted_outline") {
                                FilledTonalButton(
                                    onClick = onIsolateAsOutline,
                                    enabled = !selectedObj.locked && !state.editLocked,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("obj_list_isolate_btn")
                                ) {
                                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(if (ar) "عزل" else "Isolate", fontSize = 11.sp)
                                }
                            }
                            Button(
                                onClick = { onDeleteObject(selectedObj.id) },
                                enabled = !selectedObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("obj_list_delete_btn")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(if (ar) "حذف" else "Delete", fontSize = 11.sp)
                            }
                        }
                    }
                    HorizontalDivider()
                }
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(doc.objects, key = { it.id }) { obj ->
                        val selected = obj.id in state.selectedObjectIds
                        val thread = colorMap[obj.colorIndex]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (selected) StudioCobalt.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onSelectObject(obj.id) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(thread?.argb ?: 0xFF1D4ED8))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = obj.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (obj.groupId == "extracted_outline") {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF0891B2).copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = if (ar) "منزوع" else "Isolated",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                color = Color(0xFF0891B2),
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (ar) "${obj.params.stitchType.labelAr} • ${obj.stitchCount} غرزة" else "${obj.params.stitchType.label} • ${obj.stitchCount} st",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onMoveSequence(obj.id, -1) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Move earlier", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onMoveSequence(obj.id, 1) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Move later", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onToggleVisible(obj.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = if (obj.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = "Toggle visibility",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(onClick = { onToggleLocked(obj.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = if (obj.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = "Toggle lock",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun ObjectPropertiesDocker(
    state: WilcomUiState,
    onUpdateParams: ((StitchParams) -> StitchParams) -> Unit,
    onUpdateExactSize: (Float, Float, Float, Float) -> Unit,
    onResizeWholeDesign: (Float, Float) -> Unit = { _, _ -> },
    onMirrorH: () -> Unit,
    onMirrorV: () -> Unit,
    onRotate90: () -> Unit,
    onCenterToHoop: () -> Unit,
    onOpenThinDensityDialog: () -> Unit = {},
    onOpenResizeDialog: () -> Unit = {},
    onReversePath: () -> Unit = {},
    onMoveToStart: () -> Unit = {},
    onMoveToEnd: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ar = state.arabicUi
    val obj = state.selectedObject
    var tabIndex by remember { mutableIntStateOf(0) }

    Surface(
        modifier = modifier
            .width(288.dp)
            .fillMaxHeight()
            .testTag("docker_object_properties"),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (ar) "خصائص الكائن" else "Object Properties",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                }
            }

            if (obj == null) {
                if (state.activeDoc.objects.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (ar) "التصميم فارغ حالياً — أضف أو استورد تصميماً لتعديل خصائصه وحجمه." else "Design is empty — add or import a design to edit size and properties.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    WholeDesignTransformSection(
                        state = state,
                        ar = ar,
                        onResizeWholeDesign = onResizeWholeDesign,
                        onMirrorH = onMirrorH,
                        onMirrorV = onMirrorV,
                        onRotate90 = onRotate90,
                        onCenterToHoop = onCenterToHoop,
                        onOpenThinDensityDialog = onOpenThinDensityDialog,
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    )
                }
            } else {
                TabRow(selectedTabIndex = tabIndex) {
                    Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text(if (ar) "الغرز" else "Stitch", fontSize = 11.sp) })
                    Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text(if (ar) "البطانة" else "Underlay", fontSize = 11.sp) })
                    Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text(if (ar) "الأبعاد" else "Transform", fontSize = 11.sp) })
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (tabIndex) {
                        0 -> StitchPropertiesTab(obj, ar, onUpdateParams, onOpenThinDensityDialog)
                        1 -> UnderlayPropertiesTab(obj, ar, onUpdateParams)
                        else -> TransformPropertiesTab(
                            obj = obj,
                            ar = ar,
                            onUpdateExactSize = onUpdateExactSize,
                            onOpenResizeDialog = onOpenResizeDialog,
                            onMirrorH = onMirrorH,
                            onMirrorV = onMirrorV,
                            onRotate90 = onRotate90,
                            onCenterToHoop = onCenterToHoop,
                            onReversePath = onReversePath,
                            onMoveToStart = onMoveToStart,
                            onMoveToEnd = onMoveToEnd,
                            onDeleteSelected = onDeleteSelected
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StitchPropertiesTab(
    obj: EmbroideryObject,
    ar: Boolean,
    onUpdateParams: ((StitchParams) -> StitchParams) -> Unit,
    onOpenThinDensityDialog: () -> Unit
) {
    val p = obj.params
    Text(
        text = if (ar) "نوع الغرزة" else "Stitch Type",
        style = MaterialTheme.typography.titleSmall
    )
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StitchType.entries.forEach { st ->
            val active = p.stitchType == st
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onUpdateParams { it.copy(stitchType = st) } },
                color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = if (ar) st.labelAr else st.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }

    val unitMm = if (ar) "مم" else "mm"
    LabeledSlider(
        title = if (ar) "الكثافة (المسافة مم)" else "Stitch Spacing (Density)",
        valueFormatter = { "${LocaleNumberUtils.formatDecimal(it, 2)} $unitMm" },
        value = p.stitchSpacingMm,
        range = 0.28f..2.00f,
        onValueChange = { v -> onUpdateParams { it.copy(stitchSpacingMm = v) } }
    )

    FilledTonalButton(
        onClick = onOpenThinDensityDialog,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (ar) "خف كثافة الغرز %..." else "Reduce Stitch Density %...")
    }

    LabeledSlider(
        title = if (ar) "طول الغرزة" else "Stitch Length",
        valueFormatter = { "${LocaleNumberUtils.formatDecimal(it, 1)} $unitMm" },
        value = p.stitchLengthMm,
        range = 1.5f..8.5f,
        onValueChange = { v -> onUpdateParams { it.copy(stitchLengthMm = v) } }
    )

    LabeledSlider(
        title = if (ar) "زاوية الغرزة" else "Stitch Angle",
        valueFormatter = { "${it.roundToInt()}°" },
        value = p.stitchAngleDeg,
        range = 0f..180f,
        onValueChange = { v -> onUpdateParams { it.copy(stitchAngleDeg = v) } }
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0f, 45f, 90f, 135f).forEach { deg ->
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onUpdateParams { it.copy(stitchAngleDeg = deg) } },
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text("${deg.toInt()}°", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }

    if (p.stitchType == StitchType.TATAMI) {
        Text(text = if (ar) "نمط التاتامي" else "Tatami Partition Pattern", style = MaterialTheme.typography.titleSmall)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TatamiPattern.entries.forEach { pat ->
                val active = p.tatamiPattern == pat
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onUpdateParams { it.copy(tatamiPattern = pat) } },
                    color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (ar) pat.labelAr else pat.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }

    LabeledSlider(
        title = if (ar) "تعويض الشد (Pull Comp)" else "Pull Compensation",
        valueFormatter = { "%.2f $unitMm".format(it) },
        value = p.pullCompMm,
        range = 0f..0.80f,
        onValueChange = { v -> onUpdateParams { it.copy(pullCompMm = v) } }
    )

    if (p.stitchType == StitchType.SATIN) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (ar) "تقسيم تلقائي Auto Split" else "Satin Auto Split",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = p.satinAutoSplit,
                onCheckedChange = { checked -> onUpdateParams { it.copy(satinAutoSplit = checked) } }
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (ar) "تثبيت غرز الأمان (Tie-In / Tie-Off)" else "Lock Stitches (Tie-In / Tie-Off)",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = p.tieInOut,
            onCheckedChange = { checked -> onUpdateParams { it.copy(tieInOut = checked) } }
        )
    }
}

@Composable
private fun UnderlayPropertiesTab(
    obj: EmbroideryObject,
    ar: Boolean,
    onUpdateParams: ((StitchParams) -> StitchParams) -> Unit
) {
    val p = obj.params
    Text(text = if (ar) "البطانة الأولى (Underlay 1)" else "Underlay 1", style = MaterialTheme.typography.titleSmall)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        UnderlayType.entries.forEach { u ->
            val active = p.underlay1 == u
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onUpdateParams { it.copy(underlay1 = u) } },
                color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = if (ar) u.labelAr else u.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
    }

    Text(text = if (ar) "البطانة الثانية (Underlay 2)" else "Underlay 2", style = MaterialTheme.typography.titleSmall)
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        UnderlayType.entries.forEach { u ->
            val active = p.underlay2 == u
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onUpdateParams { it.copy(underlay2 = u) } },
                color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = if (ar) u.labelAr else u.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }

    LabeledSlider(
        title = if (ar) "هامش البطانة الداخلي" else "Underlay Inset",
        valueFormatter = { "${LocaleNumberUtils.formatDecimal(it, 1)} ${if (ar) "مم" else "mm"}" },
        value = p.underlayInsetMm,
        range = 0.2f..2.5f,
        onValueChange = { v -> onUpdateParams { it.copy(underlayInsetMm = v) } }
    )
}

@Composable
private fun WholeDesignTransformSection(
    state: WilcomUiState,
    ar: Boolean,
    onResizeWholeDesign: (Float, Float) -> Unit,
    onMirrorH: () -> Unit,
    onMirrorV: () -> Unit,
    onRotate90: () -> Unit,
    onCenterToHoop: () -> Unit,
    onOpenThinDensityDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val doc = state.activeDoc
    val b = doc.bounds
    val origW = b.width.coerceAtLeast(1f)
    val origH = b.height.coerceAtLeast(1f)
    var lockAspect by remember { mutableStateOf(true) }
    var wText by remember(doc.id, origW) { mutableStateOf(LocaleNumberUtils.formatDecimal(origW, 1)) }
    var hText by remember(doc.id, origH) { mutableStateOf(LocaleNumberUtils.formatDecimal(origH, 1)) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = if (ar) "تغيير حجم كامل التصميم (${doc.totalStitches} غرزة)" else "Whole Design Resize (${doc.totalStitches} st)",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = if (ar) {
                "الحجم الحالي: ${LocaleNumberUtils.formatDecimal(origW, 1)} × ${LocaleNumberUtils.formatDecimal(origH, 1)} مم — يزيد أو ينقص الغرز والصفوف بنسب حقيقية."
            } else {
                "Current: ${LocaleNumberUtils.formatDecimal(origW, 1)} × ${LocaleNumberUtils.formatDecimal(origH, 1)} mm — scales stitches & rows proportionally."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (ar) "قفل التناسب (معاً)" else "Lock Aspect",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = lockAspect, onCheckedChange = { lockAspect = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = wText,
                onValueChange = { v ->
                    wText = v
                    if (lockAspect) {
                        val nw = LocaleNumberUtils.parseLocalizedFloat(v)
                        if (nw != null && nw > 0f) {
                            hText = LocaleNumberUtils.formatDecimal(origH * (nw / origW), 1)
                        }
                    }
                },
                label = { Text(if (ar) "العرض (مم)" else "W (mm)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag("props_whole_w_input")
            )
            OutlinedTextField(
                value = hText,
                onValueChange = { v ->
                    hText = v
                    if (lockAspect) {
                        val nh = LocaleNumberUtils.parseLocalizedFloat(v)
                        if (nh != null && nh > 0f) {
                            wText = LocaleNumberUtils.formatDecimal(origW * (nh / origH), 1)
                        }
                    }
                },
                label = { Text(if (ar) "الطول (مم)" else "H (mm)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag("props_whole_h_input")
            )
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(50, 80, 125, 150, 200).forEach { pct ->
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            wText = LocaleNumberUtils.formatDecimal(origW * pct / 100f, 1)
                            hText = LocaleNumberUtils.formatDecimal(origH * pct / 100f, 1)
                        },
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        "$pct%",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Button(
            onClick = {
                val tw = (LocaleNumberUtils.parseLocalizedFloat(wText) ?: origW).coerceIn(1f, 3000f)
                val th = (LocaleNumberUtils.parseLocalizedFloat(hText) ?: origH).coerceIn(1f, 3000f)
                onResizeWholeDesign((tw / origW).coerceIn(0.08f, 12f), (th / origH).coerceIn(0.08f, 12f))
            },
            modifier = Modifier.fillMaxWidth().testTag("props_whole_apply_resize_btn")
        ) {
            Text(if (ar) "تطبيق الحجم الجديد" else "Apply New Size")
        }

        HorizontalDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = onMirrorH, modifier = Modifier.weight(1f)) {
                Text(if (ar) "أفقي" else "Flip H", fontSize = 11.sp)
            }
            FilledTonalButton(onClick = onMirrorV, modifier = Modifier.weight(1f)) {
                Text(if (ar) "رأسي" else "Flip V", fontSize = 11.sp)
            }
            FilledTonalButton(onClick = onRotate90, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = if (ar) "تدوير 90" else "Rotate 90", modifier = Modifier.size(16.dp))
            }
        }
        FilledTonalButton(onClick = onCenterToHoop, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (ar) "توسيط في الطارة" else "Center in Hoop")
        }
        FilledTonalButton(onClick = onOpenThinDensityDialog, modifier = Modifier.fillMaxWidth()) {
            Text(if (ar) "خف كثافة الغرز %..." else "Reduce Stitch Density %...")
        }
    }
}

@Composable
private fun TransformPropertiesTab(
    obj: EmbroideryObject,
    ar: Boolean,
    onUpdateExactSize: (Float, Float, Float, Float) -> Unit,
    onOpenResizeDialog: () -> Unit = {},
    onMirrorH: () -> Unit,
    onMirrorV: () -> Unit,
    onRotate90: () -> Unit,
    onCenterToHoop: () -> Unit,
    onReversePath: () -> Unit = {},
    onMoveToStart: () -> Unit = {},
    onMoveToEnd: () -> Unit = {},
    onDeleteSelected: () -> Unit = {}
) {
    val bounds = remember(obj) { StitchEngine.boundsOfObject(obj) }
    val origW = bounds.width.coerceAtLeast(0.5f)
    val origH = bounds.height.coerceAtLeast(0.5f)
    var lockAspect by remember { mutableStateOf(true) }
    var wText by remember(obj.id, origW) { mutableStateOf(LocaleNumberUtils.formatDecimal(origW, 1)) }
    var hText by remember(obj.id, origH) { mutableStateOf(LocaleNumberUtils.formatDecimal(origH, 1)) }
    var xText by remember(obj.id, bounds.centerX) { mutableStateOf(LocaleNumberUtils.formatDecimal(bounds.centerX, 1)) }
    var yText by remember(obj.id, bounds.centerY) { mutableStateOf(LocaleNumberUtils.formatDecimal(bounds.centerY, 1)) }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (ar) "قفل التناسب (معاً)" else "Lock Aspect",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = lockAspect, onCheckedChange = { lockAspect = it })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = wText,
            onValueChange = { v ->
                wText = v
                if (lockAspect) {
                    val nw = LocaleNumberUtils.parseLocalizedFloat(v)
                    if (nw != null && nw > 0f) {
                        hText = LocaleNumberUtils.formatDecimal(origH * (nw / origW), 1)
                    }
                }
            },
            label = { Text(if (ar) "العرض (مم)" else "W (mm)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = hText,
            onValueChange = { v ->
                hText = v
                if (lockAspect) {
                    val nh = LocaleNumberUtils.parseLocalizedFloat(v)
                    if (nh != null && nh > 0f) {
                        wText = LocaleNumberUtils.formatDecimal(origW * (nh / origH), 1)
                    }
                }
            },
            label = { Text(if (ar) "الارتفاع (مم)" else "H (mm)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
    }
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(50, 75, 125, 150, 200).forEach { pct ->
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        wText = LocaleNumberUtils.formatDecimal(origW * pct / 100f, 1)
                        hText = LocaleNumberUtils.formatDecimal(origH * pct / 100f, 1)
                    },
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    "$pct%",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = xText,
            onValueChange = { xText = it },
            label = { Text(if (ar) "س (مم)" else "X (mm)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = yText,
            onValueChange = { yText = it },
            label = { Text(if (ar) "ص (مم)" else "Y (mm)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
    }
    Button(
        onClick = {
            val w = (LocaleNumberUtils.parseLocalizedFloat(wText) ?: bounds.width).coerceIn(0.5f, 3000f)
            val h = (LocaleNumberUtils.parseLocalizedFloat(hText) ?: bounds.height).coerceIn(0.5f, 3000f)
            val cx = LocaleNumberUtils.parseLocalizedFloat(xText) ?: bounds.centerX
            val cy = LocaleNumberUtils.parseLocalizedFloat(yText) ?: bounds.centerY
            onUpdateExactSize(w, h, cx, cy)
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("props_apply_transform_btn")
    ) {
        Text(if (ar) "تطبيق الأبعاد" else "Apply Transform")
    }
    FilledTonalButton(
        onClick = onOpenResizeDialog,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("props_open_whole_resize_btn")
    ) {
        Text(if (ar) "تكبير / تصغير كامل التصميم..." else "Resize Whole Design...")
    }

    HorizontalDivider()
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        FilledTonalButton(onClick = onMirrorH, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Flip, contentDescription = if (ar) "قلب أفقي" else "Mirror H", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (ar) "أفقي" else "H", fontSize = 11.sp)
        }
        FilledTonalButton(onClick = onMirrorV, modifier = Modifier.weight(1f)) {
            Text(if (ar) "رأسي" else "Flip V", fontSize = 11.sp)
        }
        FilledTonalButton(onClick = onRotate90, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = if (ar) "تدوير 90" else "Rotate 90", modifier = Modifier.size(16.dp))
        }
    }
    FilledTonalButton(onClick = onCenterToHoop, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.CenterFocusStrong, contentDescription = "Center to Hoop", modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (ar) "توسيط داخل الطارة" else "Center to Hoop")
    }

    HorizontalDivider()
    Text(
        text = if (ar) "مسار البداية والترتيب" else "Start Path & Sequence",
        style = MaterialTheme.typography.titleSmall
    )
    FilledTonalButton(
        onClick = onReversePath,
        enabled = !obj.locked,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("props_reverse_path_btn")
    ) {
        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (ar) "عكس مسار البداية والنهاية" else "Reverse Start / End Path")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        FilledTonalButton(
            onClick = onMoveToStart,
            modifier = Modifier
                .weight(1f)
                .testTag("props_move_to_start_btn")
        ) {
            Text(if (ar) "أول التصميم" else "Move First", fontSize = 11.sp)
        }
        FilledTonalButton(
            onClick = onMoveToEnd,
            modifier = Modifier
                .weight(1f)
                .testTag("props_move_to_end_btn")
        ) {
            Text(if (ar) "آخر التصميم" else "Move Last", fontSize = 11.sp)
        }
    }
    Button(
        onClick = onDeleteSelected,
        enabled = !obj.locked,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("props_delete_object_btn")
    ) {
        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (ar) "حذف هذا العنصر" else "Delete Object")
    }
}

@Composable
private fun LabeledSlider(
    title: String,
    valueFormatter: (Float) -> String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    var draftValue by remember(value) { mutableFloatStateOf(value.coerceIn(range.start, range.endInclusive)) }
    Column {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(valueFormatter(draftValue), style = MaterialTheme.typography.labelMedium, color = StudioCobalt)
        }
        Slider(
            value = draftValue,
            onValueChange = { draftValue = it },
            onValueChangeFinished = { onValueChange(draftValue) },
            valueRange = range
        )
    }
}
