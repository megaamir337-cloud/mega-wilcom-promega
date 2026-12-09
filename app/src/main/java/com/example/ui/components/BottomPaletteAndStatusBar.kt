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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.StartEndMode
import com.example.ui.WilcomUiState
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCobalt
import com.example.ui.theme.StudioSelectGreen
import com.example.util.LocaleNumberUtils
import kotlin.math.roundToInt

@Composable
fun BottomPaletteAndStatusBar(
    state: WilcomUiState,
    onSelectColor: (Int) -> Unit,
    onOpenThreadChart: () -> Unit,
    onToggleColorObjectList: () -> Unit,
    onToggleProperties: () -> Unit,
    onTogglePlayPauseSlowRedraw: () -> Unit,
    onStopSlowRedraw: () -> Unit,
    onScrubSlowRedraw: (Int) -> Unit,
    onChangeSlowRedrawSpeed: (Int) -> Unit,
    onOpenZoomDialog: () -> Unit = {},
    onOpenStartEndDialog: () -> Unit = {},
    onOpenColorManager: () -> Unit = {},
    onOpenResizeDialog: () -> Unit = {}
) {
    val doc = state.activeDoc
    val ar = state.arabicUi
    val bounds = remember(doc.objects) { doc.bounds }
    val totalRawStitches = remember(doc.objects) {
        doc.objects.filter { it.visible }.sumOf { it.cachedStitches.size }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
    ) {
        // Slow Redraw Stitch Player Bar (visible when active)
        if (state.slowRedraw.active) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("slow_redraw_bar")
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onTogglePlayPauseSlowRedraw, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = if (state.slowRedraw.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = StudioAmber
                            )
                        }
                        IconButton(onClick = onStopSlowRedraw, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        Text(
                            text = "${state.slowRedraw.currentStitchIndex} / $totalRawStitches",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Slider(
                            value = state.slowRedraw.currentStitchIndex.toFloat(),
                            onValueChange = { onScrubSlowRedraw(it.roundToInt()) },
                            valueRange = 0f..totalRawStitches.coerceAtLeast(1).toFloat(),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (ar) "${state.slowRedraw.speedSpm} غ/د" else "${state.slowRedraw.speedSpm} SPM",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioAmber,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    val next = when (state.slowRedraw.speedSpm) {
                                        300 -> 600
                                        600 -> 1000
                                        1000 -> 1600
                                        else -> 300
                                    }
                                    onChangeSlowRedrawSpeed(next)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // My Threads Color Palette Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (ar) "الخيوط" else "Threads",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 2.dp)
            )
            doc.palette.forEach { thread ->
                val isActive = thread.index == state.activeColorIndex
                Box(
                    modifier = Modifier
                        .size(width = 30.dp, height = 26.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(thread.argb))
                        .border(
                            width = if (isActive) 2.5.dp else 1.dp,
                            color = if (isActive) StudioAmber else Color.Black.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .clickable { onSelectColor(thread.index) }
                        .testTag("thread_swatch_${thread.index}"),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = "${thread.index + 1}",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isColorLight(thread.argb)) Color.Black else Color.White
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable(onClick = onOpenThreadChart),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Thread Color", modifier = Modifier.size(16.dp))
            }
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .clickable(onClick = onOpenColorManager)
                    .testTag("palette_color_manager_pill"),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text(
                    text = if (ar) "إدارة الألوان" else "Colors",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCobalt,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
        }

        // Wilcom Status Bar + Docker Quick Toggles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusCell(
                    if (ar) {
                        "س:${com.example.util.LocaleNumberUtils.formatDecimal(state.cursorMm.x, 1)} ص:${com.example.util.LocaleNumberUtils.formatDecimal(state.cursorMm.y, 1)}"
                    } else {
                        "X:${com.example.util.LocaleNumberUtils.formatDecimal(state.cursorMm.x, 1)} Y:${com.example.util.LocaleNumberUtils.formatDecimal(state.cursorMm.y, 1)}"
                    }
                )
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenResizeDialog)
                        .testTag("status_size_pill"),
                    shape = RoundedCornerShape(4.dp),
                    color = StudioCobalt.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioCobalt.copy(alpha = 0.55f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AspectRatio,
                            contentDescription = if (ar) "تغيير الحجم" else "Resize",
                            tint = StudioCobalt,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (ar) {
                                "ع:${com.example.util.LocaleNumberUtils.formatDecimal(bounds.width, 1)}×ط:${com.example.util.LocaleNumberUtils.formatDecimal(bounds.height, 1)} مم"
                            } else {
                                "W:${com.example.util.LocaleNumberUtils.formatDecimal(bounds.width, 1)}×H:${com.example.util.LocaleNumberUtils.formatDecimal(bounds.height, 1)} mm"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                StatusCell(if (ar) "غرز: ${doc.totalStitches}" else "Stitches: ${doc.totalStitches}")
                val activeInner = state.activeInnerSelection
                if (activeInner != null) {
                    Surface(
                        modifier = Modifier.testTag("status_selected_stitches_pill"),
                        shape = RoundedCornerShape(4.dp),
                        color = StudioSelectGreen.copy(alpha = 0.18f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, StudioSelectGreen.copy(alpha = 0.65f))
                    ) {
                        val badgeText = if (activeInner.customInsetMm == null) {
                            if (ar) {
                                "محيط محدد: ${activeInner.selectedStitchCount} غرزة"
                            } else {
                                "Contour Sel: ${activeInner.selectedStitchCount} st"
                            }
                        } else {
                            val insetStr = LocaleNumberUtils.formatDecimal(activeInner.insetMm, 1)
                            if (ar) {
                                "محدد داخلي: ${activeInner.selectedStitchCount} غرزة (-$insetStr مم)"
                            } else {
                                "Inner Sel: ${activeInner.selectedStitchCount} st (-$insetStr mm)"
                            }
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = StudioSelectGreen,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else if (state.selectedObjectIds.isNotEmpty()) {
                    val selectedCount = remember(doc.objects, state.selectedObjectIds) {
                        doc.objects.filter { it.id in state.selectedObjectIds && it.visible }.sumOf { it.stitchCount }
                    }
                    Surface(
                        modifier = Modifier.testTag("status_selected_stitches_pill"),
                        shape = RoundedCornerShape(4.dp),
                        color = StudioCobalt.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (ar) "محدد: $selectedCount غرزة" else "Selected: $selectedCount st",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = StudioCobalt,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                StatusCell(if (ar) "ألوان: ${doc.colorStops}" else "Colors: ${doc.colorStops}")
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenZoomDialog)
                        .testTag("status_zoom_pill"),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "${(state.zoom * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioCobalt,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenStartEndDialog)
                        .testTag("status_start_end_pill"),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    val seText = when (doc.startEndMode) {
                        StartEndMode.AT_LAST_STITCH -> if (ar) "بداية=آخر غرزة" else "S=E Last"
                        StartEndMode.CENTER_HOOP -> if (ar) "المركز (0,0)" else "S=E (0,0)"
                        StartEndMode.AUTO_FIRST_LAST -> if (ar) "بداية←نهاية" else "Auto S/E"
                    }
                    Text(
                        text = seText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.width(6.dp))
            DockerToggleBadge(
                icon = Icons.Default.Layers,
                label = if (ar) "الكائنات" else "Objects",
                active = state.dockers.colorObjectList,
                tag = "toggle_color_object_list",
                onClick = onToggleColorObjectList
            )
            Spacer(Modifier.width(6.dp))
            DockerToggleBadge(
                icon = Icons.Default.Tune,
                label = if (ar) "الخصائص" else "Props",
                active = state.dockers.objectProperties,
                tag = "toggle_object_properties",
                onClick = onToggleProperties
            )
        }
    }
}

@Composable
private fun StatusCell(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DockerToggleBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        color = if (active) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun isColorLight(argb: Long): Boolean {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val luma = 0.299f * r + 0.587f * g + 0.114f * b
    return luma > 0.62f
}
