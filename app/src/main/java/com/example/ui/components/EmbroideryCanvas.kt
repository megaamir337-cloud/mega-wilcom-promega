package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.StitchEngine
import com.example.engine.ThreadCatalog
import com.example.model.CanvasFabric
import com.example.model.EmbroideryObject
import com.example.model.HoopSpec
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.RectMm
import com.example.model.StitchKind
import com.example.model.StitchPoint
import com.example.model.ToolMode
import com.example.ui.WilcomUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioAngleOrange
import com.example.ui.theme.StudioCobalt
import com.example.ui.theme.StudioHoopRed
import com.example.ui.theme.StudioReshapeYellow
import com.example.ui.theme.StudioSelectGreen
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class DragMode {
    NONE,
    MOVE,
    SCALE_BR,
    ROTATE,
    RESHAPE_NODE,
    RESHAPE_ANGLE,
    DRAW_PRIMITIVE,
    MEASURE
}

private data class StitchRenderPaths(
    val stitchPath: Path,
    val jumpPath: Path
)

private fun buildRenderPaths(stitches: List<StitchPoint>): StitchRenderPaths {
    val stitchPath = Path()
    val jumpPath = Path()
    if (stitches.size >= 2) {
        var inStitchChain = false
        for (i in 0 until stitches.size - 1) {
            val a = stitches[i]
            val b = stitches[i + 1]
            if (b.kind == StitchKind.JUMP || b.kind == StitchKind.TRIM) {
                jumpPath.moveTo(a.x, a.y)
                jumpPath.lineTo(b.x, b.y)
                inStitchChain = false
            } else {
                if (!inStitchChain) {
                    stitchPath.moveTo(a.x, a.y)
                    inStitchChain = true
                }
                stitchPath.lineTo(b.x, b.y)
            }
        }
    }
    return StitchRenderPaths(stitchPath, jumpPath)
}

@Composable
fun EmbroideryCanvasViewport(
    state: WilcomUiState,
    onSelectObject: (String?) -> Unit,
    onCursorMove: (PointMm) -> Unit,
    onZoomPan: (Float, PointMm) -> Unit,
    onAddDraftPoint: (PointMm) -> Unit,
    onUndoDraftPoint: () -> Unit,
    onCancelDraft: () -> Unit,
    onFinishDraft: () -> Unit,
    onCommitDragUndo: () -> Unit,
    onTranslateSelected: (Float, Float) -> Unit,
    onScaleSelected: (Float, Float, PointMm) -> Unit,
    onRotateSelected: (Float, PointMm) -> Unit,
    onUpdateStitchAngle: (Float) -> Unit,
    onUpdateReshapeNode: (String, Boolean, Int, PointMm) -> Unit,
    onAddPrimitive: (ToolMode, PointMm, PointMm) -> Unit,
    onMeasureSegment: (PointMm?, PointMm?) -> Unit,
    modifier: Modifier = Modifier
) {
    val doc = state.activeDoc
    val hoop = remember(doc.hoopId) { ThreadCatalog.hoopById(doc.hoopId) }
    val textMeasurer = rememberTextMeasurer()

    var canvasSize by remember { mutableStateOf(IntSize(800, 800)) }
    // Base scale: 3.2 px per mm at zoom = 1.0 (auto-fits comfortably on phone & tablet)
    val basePxPerMm = remember(canvasSize) {
        (min(canvasSize.width, canvasSize.height).toFloat() / 165f).coerceIn(1.8f, 6.5f)
    }
    val pxPerMm = basePxPerMm * state.zoom

    fun mmToPx(p: PointMm): Offset {
        val cx = canvasSize.width * 0.5f + state.panMm.x * pxPerMm
        val cy = canvasSize.height * 0.5f + state.panMm.y * pxPerMm
        return Offset(cx + p.x * pxPerMm, cy + p.y * pxPerMm)
    }

    fun pxToMm(o: Offset): PointMm {
        val cx = canvasSize.width * 0.5f + state.panMm.x * pxPerMm
        val cy = canvasSize.height * 0.5f + state.panMm.y * pxPerMm
        return PointMm((o.x - cx) / pxPerMm, (o.y - cy) / pxPerMm)
    }

    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    var dragLastMm by remember { mutableStateOf(PointMm(0f, 0f)) }
    var primitiveStartMm by remember { mutableStateOf<PointMm?>(null) }
    var primitiveEndMm by remember { mutableStateOf<PointMm?>(null) }
    var activeReshapeObjId by remember { mutableStateOf<String?>(null) }
    var activeReshapeIsRailB by remember { mutableStateOf(false) }
    var activeReshapeNodeIdx by remember { mutableStateOf(-1) }
    var lastRotateAngle by remember { mutableStateOf(0f) }

    val colorMap = remember(doc.palette) {
        doc.palette.associate { it.index to Color(it.argb) }
    }
    val cachedPaths = remember(doc.objects) {
        doc.objects.associate { obj -> obj.id to buildRenderPaths(obj.cachedStitches) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Millimeter Ruler
        if (state.view.showRulers) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.arabicUi) "مم" else "mm",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TopRulerBar(
                    widthPx = canvasSize.width.toFloat(),
                    panXMm = state.panMm.x,
                    pxPerMm = pxPerMm,
                    cursorXMm = state.cursorMm.x,
                    textMeasurer = textMeasurer,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left Millimeter Ruler
            if (state.view.showRulers) {
                LeftRulerBar(
                    heightPx = canvasSize.height.toFloat(),
                    panYMm = state.panMm.y,
                    pxPerMm = pxPerMm,
                    cursorYMm = state.cursorMm.y,
                    textMeasurer = textMeasurer,
                    modifier = Modifier
                        .width(22.dp)
                        .fillMaxHeight()
                )
            }

            // Main Embroidery Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color(state.view.canvasFabric.colorHex))
                    .testTag("embroidery_canvas")
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer()
                        .onSizeChanged { canvasSize = it }
                        // Two-finger pinch zoom & pan always active
                        .pointerInput(state.zoom, state.panMm, pxPerMm) {
                            detectTransformGestures { _, pan, zoomChange, _ ->
                                if (zoomChange != 1f || state.activeTool == ToolMode.PAN_MEASURE) {
                                    val newZoom = (state.zoom * zoomChange).coerceIn(0.35f, 8.0f)
                                    val newPan = PointMm(
                                        state.panMm.x + pan.x / pxPerMm,
                                        state.panMm.y + pan.y / pxPerMm
                                    )
                                    onZoomPan(newZoom, newPan)
                                }
                            }
                        }
                        .pointerInput(state.activeTool, doc.objects, state.selectedObjectIds, pxPerMm, state.panMm) {
                            detectTapGestures(
                                onTap = { offset ->
                                    val mm = pxToMm(offset)
                                    onCursorMove(mm)
                                    when (state.activeTool) {
                                        ToolMode.SELECT, ToolMode.RESHAPE -> {
                                            val hit = doc.objects.asReversed().firstOrNull {
                                                StitchEngine.hitTest(it, mm, toleranceMm = (14f / pxPerMm).coerceAtLeast(2.5f))
                                            }
                                            onSelectObject(hit?.id)
                                        }
                                        ToolMode.COMPLEX_FILL,
                                        ToolMode.INPUT_A,
                                        ToolMode.RUN_LINE,
                                        ToolMode.TRIPLE_RUN_LINE,
                                        ToolMode.SATIN_BORDER -> {
                                            onAddDraftPoint(mm)
                                        }
                                        else -> Unit
                                    }
                                },
                                onDoubleTap = {
                                    if (state.activeTool in listOf(
                                            ToolMode.COMPLEX_FILL,
                                            ToolMode.INPUT_A,
                                            ToolMode.RUN_LINE,
                                            ToolMode.TRIPLE_RUN_LINE,
                                            ToolMode.SATIN_BORDER
                                        )
                                    ) {
                                        onFinishDraft()
                                    }
                                }
                            )
                        }
                        .pointerInput(state.activeTool, doc.objects, state.selectedObjectIds, pxPerMm, state.panMm) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    val mm = pxToMm(startOffset)
                                    onCursorMove(mm)
                                    dragLastMm = mm

                                    when (state.activeTool) {
                                        ToolMode.PAN_MEASURE -> {
                                            dragMode = DragMode.MEASURE
                                            onMeasureSegment(mm, mm)
                                        }
                                        ToolMode.RECTANGLE, ToolMode.ELLIPSE, ToolMode.STAR, ToolMode.HEART -> {
                                            dragMode = DragMode.DRAW_PRIMITIVE
                                            primitiveStartMm = mm
                                            primitiveEndMm = mm
                                        }
                                        ToolMode.RESHAPE -> {
                                            val sel = state.selectedObject
                                            if (sel != null && !sel.locked) {
                                                val b = StitchEngine.boundsOfObject(sel)
                                                val rad = sel.params.stitchAngleDeg * PI.toFloat() / 180f
                                                val angleHandle = PointMm(
                                                    b.centerX + cos(rad) * 16f,
                                                    b.centerY + sin(rad) * 16f
                                                )
                                                val handleTol = (20f / pxPerMm).coerceAtLeast(4f)
                                                if (hypot(mm.x - angleHandle.x, mm.y - angleHandle.y) <= handleTol) {
                                                    dragMode = DragMode.RESHAPE_ANGLE
                                                    onCommitDragUndo()
                                                    return@detectDragGestures
                                                }
                                                val hitNode = findReshapeNode(sel, mm, handleTol)
                                                if (hitNode != null) {
                                                    dragMode = DragMode.RESHAPE_NODE
                                                    activeReshapeObjId = sel.id
                                                    activeReshapeIsRailB = hitNode.first
                                                    activeReshapeNodeIdx = hitNode.second
                                                    onCommitDragUndo()
                                                    return@detectDragGestures
                                                }
                                            }
                                            dragMode = DragMode.NONE
                                        }
                                        ToolMode.SELECT -> {
                                            val sel = state.selectedObject
                                            if (sel != null && !sel.locked) {
                                                val b = StitchEngine.boundsOfObject(sel)
                                                val handleTol = (22f / pxPerMm).coerceAtLeast(4.5f)
                                                val rotHandle = PointMm(b.centerX, b.top - (26f / pxPerMm).coerceAtLeast(6f))
                                                val brHandle = PointMm(b.right, b.bottom)
                                                when {
                                                    hypot(mm.x - rotHandle.x, mm.y - rotHandle.y) <= handleTol -> {
                                                        dragMode = DragMode.ROTATE
                                                        lastRotateAngle = atan2(mm.y - b.centerY, mm.x - b.centerX) * 180f / PI.toFloat()
                                                        onCommitDragUndo()
                                                    }
                                                    hypot(mm.x - brHandle.x, mm.y - brHandle.y) <= handleTol -> {
                                                        dragMode = DragMode.SCALE_BR
                                                        onCommitDragUndo()
                                                    }
                                                    StitchEngine.hitTest(sel, mm, toleranceMm = 4f) -> {
                                                        dragMode = DragMode.MOVE
                                                        onCommitDragUndo()
                                                    }
                                                    else -> {
                                                        val hit = doc.objects.asReversed().firstOrNull {
                                                            StitchEngine.hitTest(it, mm, toleranceMm = 4f)
                                                        }
                                                        if (hit != null && !hit.locked) {
                                                            onSelectObject(hit.id)
                                                            dragMode = DragMode.MOVE
                                                            onCommitDragUndo()
                                                        } else {
                                                            dragMode = DragMode.NONE
                                                        }
                                                    }
                                                }
                                            } else {
                                                val hit = doc.objects.asReversed().firstOrNull {
                                                    StitchEngine.hitTest(it, mm, toleranceMm = 4f)
                                                }
                                                if (hit != null && !hit.locked) {
                                                    onSelectObject(hit.id)
                                                    dragMode = DragMode.MOVE
                                                    onCommitDragUndo()
                                                } else {
                                                    dragMode = DragMode.NONE
                                                }
                                            }
                                        }
                                        else -> dragMode = DragMode.NONE
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val mm = pxToMm(change.position)
                                    onCursorMove(mm)
                                    val dx = mm.x - dragLastMm.x
                                    val dy = mm.y - dragLastMm.y
                                    dragLastMm = mm

                                    when (dragMode) {
                                        DragMode.MOVE -> onTranslateSelected(dx, dy)
                                        DragMode.SCALE_BR -> {
                                            val sel = state.selectedObject ?: return@detectDragGestures
                                            val b = StitchEngine.boundsOfObject(sel)
                                            val pivot = PointMm(b.left, b.top)
                                            val curW = (mm.x - pivot.x).coerceAtLeast(4f)
                                            val curH = (mm.y - pivot.y).coerceAtLeast(4f)
                                            val sx = (curW / b.width.coerceAtLeast(1f)).coerceIn(0.5f, 2.0f)
                                            val sy = (curH / b.height.coerceAtLeast(1f)).coerceIn(0.5f, 2.0f)
                                            onScaleSelected(sx, sy, pivot)
                                        }
                                        DragMode.ROTATE -> {
                                            val sel = state.selectedObject ?: return@detectDragGestures
                                            val b = StitchEngine.boundsOfObject(sel)
                                            val newAngle = atan2(mm.y - b.centerY, mm.x - b.centerX) * 180f / PI.toFloat()
                                            onRotateSelected(newAngle - lastRotateAngle, b.center)
                                            lastRotateAngle = newAngle
                                        }
                                        DragMode.RESHAPE_NODE -> {
                                            val id = activeReshapeObjId ?: return@detectDragGestures
                                            onUpdateReshapeNode(id, activeReshapeIsRailB, activeReshapeNodeIdx, mm)
                                        }
                                        DragMode.RESHAPE_ANGLE -> {
                                            val sel = state.selectedObject ?: return@detectDragGestures
                                            val b = StitchEngine.boundsOfObject(sel)
                                            var deg = atan2(mm.y - b.centerY, mm.x - b.centerX) * 180f / PI.toFloat()
                                            if (deg < 0f) deg += 180f
                                            onUpdateStitchAngle(deg % 180f)
                                        }
                                        DragMode.DRAW_PRIMITIVE -> {
                                            primitiveEndMm = mm
                                        }
                                        DragMode.MEASURE -> {
                                            onMeasureSegment(state.measureStart, mm)
                                        }
                                        DragMode.NONE -> Unit
                                    }
                                },
                                onDragEnd = {
                                    if (dragMode == DragMode.DRAW_PRIMITIVE) {
                                        val s = primitiveStartMm
                                        val e = primitiveEndMm
                                        if (s != null && e != null) {
                                            onAddPrimitive(state.activeTool, s, e)
                                        }
                                        primitiveStartMm = null
                                        primitiveEndMm = null
                                    }
                                    dragMode = DragMode.NONE
                                },
                                onDragCancel = {
                                    primitiveStartMm = null
                                    primitiveEndMm = null
                                    dragMode = DragMode.NONE
                                }
                            )
                        }
                ) {
                    // 1. Subtle woven fabric background + Grid
                    drawFabricAndGrid(
                        fabric = state.view.canvasFabric,
                        showGrid = state.view.showGrid,
                        pxPerMm = pxPerMm,
                        mmToPx = ::mmToPx
                    )

                    // 2. Backdrop image (if uploaded)
                    val bmp = state.backdropBitmap
                    if (bmp != null && state.showBackdrop) {
                        drawBackdrop(bmp, state.backdropOpacity, hoop, ::mmToPx)
                    }

                    // 3. Hoop Frame
                    if (state.view.showHoop) {
                        drawHoop(hoop, ::mmToPx, pxPerMm)
                    }

                    // 4. Embroidery Objects / Stitches (or Slow Redraw Slice)
                    if (state.slowRedraw.active) {
                        drawSlowRedrawStitches(
                            objects = doc.objects,
                            colorMap = colorMap,
                            limitIndex = state.slowRedraw.currentStitchIndex,
                            trueView = state.view.trueView,
                            pxPerMm = pxPerMm,
                            mmToPx = ::mmToPx
                        )
                    } else {
                        val cx = canvasSize.width * 0.5f + state.panMm.x * pxPerMm
                        val cy = canvasSize.height * 0.5f + state.panMm.y * pxPerMm
                        for (obj in doc.objects) {
                            if (!obj.visible) continue
                            val threadColor = colorMap[obj.colorIndex] ?: Color(0xFF1D4ED8)
                            drawEmbroideryObjectCached(
                                obj = obj,
                                paths = cachedPaths[obj.id],
                                color = threadColor,
                                trueView = state.view.trueView,
                                showNeedlePoints = state.view.showNeedlePoints,
                                showConnectors = state.view.showConnectors,
                                showOutlines = state.view.showOutlines,
                                pxPerMm = pxPerMm,
                                originX = cx,
                                originY = cy,
                                mmToPx = ::mmToPx
                            )
                        }
                    }

                    // 5. Selection Bounding Box & Handles OR Reshape Nodes
                    val sel = state.selectedObject
                    if (sel != null && !state.slowRedraw.active) {
                        if (state.activeTool == ToolMode.RESHAPE) {
                            drawReshapeOverlay(sel, ::mmToPx, pxPerMm)
                        } else {
                            drawSelectionOverlay(sel, ::mmToPx)
                        }
                    }

                    // 6. Active Digitizing Draft Preview
                    if (state.draftPoints.isNotEmpty() || state.draftColumnPairs.isNotEmpty() || state.pendingLeftPoint != null) {
                        drawDraftOverlay(state, ::mmToPx)
                    }

                    // 7. Live Primitive Drag Preview
                    val ps = primitiveStartMm
                    val pe = primitiveEndMm
                    if (ps != null && pe != null) {
                        drawPrimitivePreview(state.activeTool, ps, pe, ::mmToPx)
                    }

                    // 8. Measure Ruler Overlay
                    val ms = state.measureStart
                    val me = state.measureEnd
                    if (ms != null && me != null) {
                        drawMeasureOverlay(ms, me, ::mmToPx, textMeasurer)
                    }
                }

                // Floating Digitizing Action Pill (Finish / Undo Point / Cancel)
                val isDigitizing = state.activeTool in listOf(
                    ToolMode.COMPLEX_FILL,
                    ToolMode.INPUT_A,
                    ToolMode.RUN_LINE,
                    ToolMode.TRIPLE_RUN_LINE,
                    ToolMode.SATIN_BORDER
                )
                if (isDigitizing) {
                    val hasEnoughPoints = when (state.activeTool) {
                        ToolMode.COMPLEX_FILL -> state.draftPoints.size >= 3
                        ToolMode.INPUT_A -> state.draftColumnPairs.size >= 2
                        else -> state.draftPoints.size >= 2
                    }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val ar = state.arabicUi
                            val hint = if (state.activeTool == ToolMode.INPUT_A) {
                                if (state.pendingLeftPoint == null) {
                                    if (ar) "اضغط نقطة الضلع الأيمن" else "Tap Rail A point"
                                } else {
                                    if (ar) "اضغط نقطة الضلع المقابل" else "Tap Rail B point"
                                }
                            } else {
                                if (ar) "${state.draftPoints.size} نقاط • اضغط للرسم" else "${state.draftPoints.size} pts • Tap canvas"
                            }
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            FilledTonalButton(
                                onClick = onUndoDraftPoint,
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(Icons.Default.Undo, contentDescription = if (ar) "تراجع نقطة" else "Undo point", modifier = Modifier.width(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            FilledTonalButton(
                                onClick = onCancelDraft,
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = if (ar) "إلغاء" else "Cancel shape", modifier = Modifier.width(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Button(
                                onClick = onFinishDraft,
                                enabled = hasEnoughPoints,
                                colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("finish_digitize_button")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = if (ar) "توليد الغرز" else "Generate Stitches", modifier = Modifier.width(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "تطبيق" else "Enter", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawFabricAndGrid(
    fabric: CanvasFabric,
    showGrid: Boolean,
    pxPerMm: Float,
    mmToPx: (PointMm) -> Offset
) {
    val isDark = fabric == CanvasFabric.NAVY_DENIM || fabric == CanvasFabric.BLACK_TWILL
    val gridColor = if (isDark) Color.White else Color(0xFF64748B)

    if (showGrid) {
        val majorPath = Path()
        val axisPath = Path()
        val range = 180
        for (mm in -range..range step 10) {
            val vStart = mmToPx(PointMm(mm.toFloat(), -range.toFloat()))
            val vEnd = mmToPx(PointMm(mm.toFloat(), range.toFloat()))
            val hStart = mmToPx(PointMm(-range.toFloat(), mm.toFloat()))
            val hEnd = mmToPx(PointMm(range.toFloat(), mm.toFloat()))
            val target = if (mm == 0) axisPath else majorPath
            target.moveTo(vStart.x, vStart.y)
            target.lineTo(vEnd.x, vEnd.y)
            target.moveTo(hStart.x, hStart.y)
            target.lineTo(hEnd.x, hEnd.y)
        }
        drawPath(majorPath, gridColor.copy(alpha = fabric.gridAlpha * 0.45f), style = Stroke(width = 0.8f))
        drawPath(axisPath, gridColor.copy(alpha = fabric.gridAlpha * 1.3f), style = Stroke(width = 1.5f))
    }
}

private fun DrawScope.drawBackdrop(
    bitmap: Bitmap,
    opacity: Float,
    hoop: HoopSpec,
    mmToPx: (PointMm) -> Offset
) {
    val tl = mmToPx(PointMm(-hoop.widthMm * 0.42f, -hoop.heightMm * 0.42f))
    val br = mmToPx(PointMm(hoop.widthMm * 0.42f, hoop.heightMm * 0.42f))
    drawImage(
        image = bitmap.asImageBitmap(),
        dstOffset = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()),
        dstSize = IntSize((br.x - tl.x).roundToInt().coerceAtLeast(1), (br.y - tl.y).roundToInt().coerceAtLeast(1)),
        alpha = opacity
    )
}

private fun DrawScope.drawHoop(
    hoop: HoopSpec,
    mmToPx: (PointMm) -> Offset,
    pxPerMm: Float
) {
    val halfW = hoop.widthMm * 0.5f
    val halfH = hoop.heightMm * 0.5f
    val tl = mmToPx(PointMm(-halfW, -halfH))
    val br = mmToPx(PointMm(halfW, halfH))
    val w = br.x - tl.x
    val h = br.y - tl.y
    val rimPad = 5f * pxPerMm

    if (hoop.isRound) {
        drawOval(
            color = Color(0xFF475569).copy(alpha = 0.7f),
            topLeft = Offset(tl.x - rimPad, tl.y - rimPad),
            size = Size(w + rimPad * 2, h + rimPad * 2),
            style = Stroke(width = 3.5f)
        )
        drawOval(
            color = StudioHoopRed.copy(alpha = 0.75f),
            topLeft = tl,
            size = Size(w, h),
            style = Stroke(width = 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
        )
    } else {
        drawRoundRect(
            color = Color(0xFF475569).copy(alpha = 0.7f),
            topLeft = Offset(tl.x - rimPad, tl.y - rimPad),
            size = Size(w + rimPad * 2, h + rimPad * 2),
            cornerRadius = CornerRadius(14f * pxPerMm, 14f * pxPerMm),
            style = Stroke(width = 4f)
        )
        drawRoundRect(
            color = StudioHoopRed.copy(alpha = 0.75f),
            topLeft = tl,
            size = Size(w, h),
            cornerRadius = CornerRadius(10f * pxPerMm, 10f * pxPerMm),
            style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
        )
    }
}

private fun DrawScope.drawEmbroideryObjectCached(
    obj: EmbroideryObject,
    paths: StitchRenderPaths?,
    color: Color,
    trueView: Boolean,
    showNeedlePoints: Boolean,
    showConnectors: Boolean,
    showOutlines: Boolean,
    pxPerMm: Float,
    originX: Float,
    originY: Float,
    mmToPx: (PointMm) -> Offset
) {
    if (paths != null && obj.cachedStitches.size >= 2) {
        val threadMm = (0.36f).coerceIn(1.2f / pxPerMm, 5.5f / pxPerMm)
        if (showConnectors) {
            withTransform({
                translate(originX, originY)
                scale(pxPerMm, pxPerMm, Offset.Zero)
            }) {
                drawPath(
                    path = paths.jumpPath,
                    color = Color(0xFF06B6D4).copy(alpha = 0.65f),
                    style = Stroke(
                        width = 1.1f / pxPerMm,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f / pxPerMm, 5f / pxPerMm))
                    )
                )
            }
        }

        if (trueView) {
            val shadowColor = Color.Black.copy(alpha = 0.28f)
            val highlightColor = lerp(color, Color.White, 0.42f).copy(alpha = 0.52f)
            withTransform({
                translate(originX + 0.8f, originY + 1.0f)
                scale(pxPerMm, pxPerMm, Offset.Zero)
            }) {
                drawPath(
                    path = paths.stitchPath,
                    color = shadowColor,
                    style = Stroke(width = threadMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            withTransform({
                translate(originX, originY)
                scale(pxPerMm, pxPerMm, Offset.Zero)
            }) {
                drawPath(
                    path = paths.stitchPath,
                    color = color,
                    style = Stroke(width = threadMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                if (threadMm * pxPerMm >= 2.0f) {
                    drawPath(
                        path = paths.stitchPath,
                        color = highlightColor,
                        style = Stroke(
                            width = (threadMm * 0.34f).coerceAtLeast(0.7f / pxPerMm),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        } else {
            withTransform({
                translate(originX, originY)
                scale(pxPerMm, pxPerMm, Offset.Zero)
            }) {
                drawPath(
                    path = paths.stitchPath,
                    color = color,
                    style = Stroke(width = 1.25f / pxPerMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        if (showNeedlePoints) {
            for (s in obj.cachedStitches) {
                val p = mmToPx(PointMm(s.x, s.y))
                drawCircle(color = Color.Black, radius = 1.8f, center = p)
                drawCircle(color = Color.White, radius = 1.0f, center = p)
            }
        }
    }

    if (showOutlines || !trueView) {
        val outlineColor = color.copy(alpha = 0.75f)
        when (val g = obj.geometry) {
            is ObjectGeometry.ClosedShape -> {
                if (g.points.size >= 2) {
                    val path = Path().apply {
                        val p0 = mmToPx(g.points.first())
                        moveTo(p0.x, p0.y)
                        g.points.drop(1).forEach { val p = mmToPx(it); lineTo(p.x, p.y) }
                        close()
                    }
                    drawPath(path, outlineColor, style = Stroke(width = 1.2f))
                }
            }
            is ObjectGeometry.OpenShape -> {
                if (g.points.size >= 2) {
                    val path = Path().apply {
                        val p0 = mmToPx(g.points.first())
                        moveTo(p0.x, p0.y)
                        g.points.drop(1).forEach { val p = mmToPx(it); lineTo(p.x, p.y) }
                    }
                    drawPath(path, outlineColor, style = Stroke(width = 1.2f))
                }
            }
            else -> Unit
        }
    }
}

private fun DrawScope.drawStitchList(
    stitches: List<StitchPoint>,
    color: Color,
    trueView: Boolean,
    showNeedlePoints: Boolean,
    showConnectors: Boolean,
    pxPerMm: Float,
    mmToPx: (PointMm) -> Offset
) {
    if (stitches.size < 2) return
    val threadThickness = (0.36f * pxPerMm).coerceIn(1.2f, 5.5f)
    val shadowColor = Color.Black.copy(alpha = 0.28f)
    val highlightColor = lerp(color, Color.White, 0.42f)

    for (i in 0 until stitches.size - 1) {
        val a = stitches[i]
        val b = stitches[i + 1]
        val pa = mmToPx(PointMm(a.x, a.y))
        val pb = mmToPx(PointMm(b.x, b.y))

        if (b.kind == StitchKind.JUMP || b.kind == StitchKind.TRIM) {
            if (showConnectors) {
                drawLine(
                    color = Color(0xFF06B6D4).copy(alpha = 0.65f),
                    start = pa,
                    end = pb,
                    strokeWidth = 1.1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
                )
            }
            continue
        }

        if (trueView) {
            // 1. Thread drop shadow on fabric
            drawLine(
                color = shadowColor,
                start = Offset(pa.x + 0.8f, pa.y + 1.0f),
                end = Offset(pb.x + 0.8f, pb.y + 1.0f),
                strokeWidth = threadThickness,
                cap = StrokeCap.Round
            )
            // 2. Main twisted thread body
            drawLine(
                color = color,
                start = pa,
                end = pb,
                strokeWidth = threadThickness,
                cap = StrokeCap.Round
            )
            // 3. Specular rayon sheen along thread center
            if (threadThickness >= 2.0f) {
                drawLine(
                    color = highlightColor.copy(alpha = 0.55f),
                    start = Offset(pa.x - 0.2f, pa.y - 0.3f),
                    end = Offset(pb.x - 0.2f, pb.y - 0.3f),
                    strokeWidth = (threadThickness * 0.35f).coerceAtLeast(0.7f),
                    cap = StrokeCap.Round
                )
            }
        } else {
            drawLine(
                color = color,
                start = pa,
                end = pb,
                strokeWidth = 1.25f,
                cap = StrokeCap.Round
            )
        }

        if (showNeedlePoints) {
            drawCircle(color = Color.Black, radius = 1.8f, center = pa)
            drawCircle(color = Color.White, radius = 1.0f, center = pa)
        }
    }
}

private fun DrawScope.drawSlowRedrawStitches(
    objects: List<EmbroideryObject>,
    colorMap: Map<Int, Color>,
    limitIndex: Int,
    trueView: Boolean,
    pxPerMm: Float,
    mmToPx: (PointMm) -> Offset
) {
    var consumed = 0
    var activeNeedleMm: PointMm? = null

    for (obj in objects) {
        if (!obj.visible) continue
        val stitches = obj.cachedStitches
        if (stitches.isEmpty()) continue
        val color = colorMap[obj.colorIndex] ?: Color(0xFF1D4ED8)
        if (consumed >= limitIndex) break
        val sliceCount = min(stitches.size, limitIndex - consumed)
        val sub = stitches.subList(0, sliceCount)
        drawStitchList(sub, color, trueView, showNeedlePoints = false, showConnectors = true, pxPerMm = pxPerMm, mmToPx = mmToPx)
        activeNeedleMm = PointMm(sub.last().x, sub.last().y)
        consumed += stitches.size
    }

    if (activeNeedleMm != null) {
        val np = mmToPx(activeNeedleMm)
        drawCircle(color = StudioHoopRed.copy(alpha = 0.25f), radius = 18f, center = np)
        drawCircle(color = StudioHoopRed, radius = 10f, center = np, style = Stroke(width = 2.2f))
        drawLine(StudioHoopRed, Offset(np.x - 16f, np.y), Offset(np.x + 16f, np.y), strokeWidth = 1.5f)
        drawLine(StudioHoopRed, Offset(np.x, np.y - 16f), Offset(np.x, np.y + 16f), strokeWidth = 1.5f)
    }
}

private fun DrawScope.drawSelectionOverlay(
    obj: EmbroideryObject,
    mmToPx: (PointMm) -> Offset
) {
    val b = StitchEngine.boundsOfObject(obj)
    val tl = mmToPx(PointMm(b.left, b.top))
    val br = mmToPx(PointMm(b.right, b.bottom))
    val w = br.x - tl.x
    val h = br.y - tl.y

    drawRect(
        color = StudioCobalt,
        topLeft = tl,
        size = Size(w, h),
        style = Stroke(width = 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)))
    )

    // 8 Resize Handles
    val handles = listOf(
        tl,
        Offset(tl.x + w * 0.5f, tl.y),
        Offset(br.x, tl.y),
        Offset(br.x, tl.y + h * 0.5f),
        br,
        Offset(tl.x + w * 0.5f, br.y),
        Offset(tl.x, br.y),
        Offset(tl.x, tl.y + h * 0.5f)
    )
    for (hp in handles) {
        drawRect(
            color = Color.Black,
            topLeft = Offset(hp.x - 5.5f, hp.y - 5.5f),
            size = Size(11f, 11f)
        )
        drawRect(
            color = Color.White,
            topLeft = Offset(hp.x - 4f, hp.y - 4f),
            size = Size(8f, 8f)
        )
    }

    // Rotation Lollipop Handle
    val topCenter = Offset(tl.x + w * 0.5f, tl.y)
    val rotHandle = Offset(topCenter.x, topCenter.y - 26f)
    drawLine(StudioCobalt, topCenter, rotHandle, strokeWidth = 1.6f)
    drawCircle(StudioCobalt, radius = 6.5f, center = rotHandle)
    drawCircle(Color.White, radius = 3.2f, center = rotHandle)
}

private fun DrawScope.drawReshapeOverlay(
    obj: EmbroideryObject,
    mmToPx: (PointMm) -> Offset,
    pxPerMm: Float
) {
    val nodes = when (val g = obj.geometry) {
        is ObjectGeometry.ClosedShape -> g.points
        is ObjectGeometry.OpenShape -> g.points
        is ObjectGeometry.ColumnPairs -> g.railA + g.railB
        else -> emptyList()
    }
    if (nodes.size >= 2) {
        for (i in 0 until nodes.size - 1) {
            drawLine(StudioCobalt, mmToPx(nodes[i]), mmToPx(nodes[i + 1]), strokeWidth = 1.4f)
        }
    }
    for ((idx, n) in nodes.withIndex()) {
        val p = mmToPx(n)
        drawRect(
            color = if (idx == 0) StudioSelectGreen else StudioReshapeYellow,
            topLeft = Offset(p.x - 6f, p.y - 6f),
            size = Size(12f, 12f)
        )
        drawRect(
            color = Color.Black,
            topLeft = Offset(p.x - 6f, p.y - 6f),
            size = Size(12f, 12f),
            style = Stroke(1.3f)
        )
    }

    // Orange Stitch Angle Handle
    val b = StitchEngine.boundsOfObject(obj)
    val cPx = mmToPx(b.center)
    val rad = obj.params.stitchAngleDeg * PI.toFloat() / 180f
    val endMm = PointMm(b.centerX + cos(rad) * 16f, b.centerY + sin(rad) * 16f)
    val endPx = mmToPx(endMm)
    val oppPx = mmToPx(PointMm(b.centerX - cos(rad) * 16f, b.centerY - sin(rad) * 16f))
    drawLine(StudioAngleOrange, oppPx, endPx, strokeWidth = 2.6f)
    drawCircle(StudioAngleOrange, radius = 7f, center = endPx)
    drawCircle(Color.White, radius = 3f, center = endPx)
    drawCircle(StudioAngleOrange, radius = 4f, center = cPx)
}

private fun DrawScope.drawDraftOverlay(state: WilcomUiState, mmToPx: (PointMm) -> Offset) {
    if (state.activeTool == ToolMode.INPUT_A) {
        val pairs = state.draftColumnPairs
        for ((idx, pair) in pairs.withIndex()) {
            val pa = mmToPx(pair.first)
            val pb = mmToPx(pair.second)
            drawLine(StudioAngleOrange, pa, pb, strokeWidth = 1.6f)
            drawCircle(StudioCobalt, 6f, pa)
            drawCircle(StudioSelectGreen, 6f, pb)
            if (idx > 0) {
                drawLine(StudioCobalt, mmToPx(pairs[idx - 1].first), pa, strokeWidth = 1.6f)
                drawLine(StudioSelectGreen, mmToPx(pairs[idx - 1].second), pb, strokeWidth = 1.6f)
            }
        }
        state.pendingLeftPoint?.let {
            drawCircle(StudioAngleOrange, 7f, mmToPx(it))
        }
    } else if (state.draftPoints.isNotEmpty()) {
        val pts = state.draftPoints.map(mmToPx)
        for (i in 0 until pts.size - 1) {
            drawLine(StudioCobalt, pts[i], pts[i + 1], strokeWidth = 2.0f)
        }
        if (state.activeTool == ToolMode.COMPLEX_FILL && pts.size >= 3) {
            drawLine(
                StudioCobalt.copy(alpha = 0.65f),
                pts.last(),
                pts.first(),
                strokeWidth = 1.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )
        }
        pts.forEachIndexed { idx, p ->
            drawCircle(if (idx == 0) StudioSelectGreen else StudioReshapeYellow, 6f, p)
        }
    }
}

private fun DrawScope.drawPrimitivePreview(
    tool: ToolMode,
    p1: PointMm,
    p2: PointMm,
    mmToPx: (PointMm) -> Offset
) {
    val tl = mmToPx(PointMm(min(p1.x, p2.x), min(p1.y, p2.y)))
    val br = mmToPx(PointMm(max(p1.x, p2.x), max(p1.y, p2.y)))
    val s = Size(br.x - tl.x, br.y - tl.y)
    when (tool) {
        ToolMode.RECTANGLE -> drawRect(StudioCobalt, topLeft = tl, size = s, style = Stroke(2f))
        ToolMode.ELLIPSE -> drawOval(StudioCobalt, topLeft = tl, size = s, style = Stroke(2f))
        else -> {
            val cx = (p1.x + p2.x) * 0.5f
            val cy = (p1.y + p2.y) * 0.5f
            val r = max(abs(p2.x - p1.x), abs(p2.y - p1.y)) * 0.5f
            val pts = if (tool == ToolMode.STAR) {
                StitchEngine.createStar(PointMm(cx, cy), r, r * 0.44f, 5)
            } else {
                StitchEngine.createHeart(PointMm(cx, cy), r * 2f)
            }
            if (pts.size >= 3) {
                val path = Path().apply {
                    val f = mmToPx(pts.first())
                    moveTo(f.x, f.y)
                    pts.drop(1).forEach { val q = mmToPx(it); lineTo(q.x, q.y) }
                    close()
                }
                drawPath(path, StudioCobalt, style = Stroke(2f))
            }
        }
    }
}

private fun DrawScope.drawMeasureOverlay(
    a: PointMm,
    b: PointMm,
    mmToPx: (PointMm) -> Offset,
    textMeasurer: TextMeasurer
) {
    val pa = mmToPx(a)
    val pb = mmToPx(b)
    drawLine(StudioAngleOrange, pa, pb, strokeWidth = 2.2f)
    drawCircle(StudioAngleOrange, 5f, pa)
    drawCircle(StudioAngleOrange, 5f, pb)
    val dist = hypot(b.x - a.x, b.y - a.y)
    val angle = atan2(b.y - a.y, b.x - a.x) * 180f / PI.toFloat()
    val label = "%.1f mm (%.0f°)".format(dist, angle)
    val mid = Offset((pa.x + pb.x) * 0.5f, (pa.y + pb.y) * 0.5f - 18f)
    drawText(
        textMeasurer = textMeasurer,
        text = label,
        topLeft = mid,
        style = TextStyle(color = StudioAngleOrange, fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily)
    )
}

@Composable
private fun TopRulerBar(
    widthPx: Float,
    panXMm: Float,
    pxPerMm: Float,
    cursorXMm: Float,
    textMeasurer: TextMeasurer,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.surface
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier.background(bg)) {
        val cx = size.width * 0.5f + panXMm * pxPerMm
        val minMm = floor((-cx / pxPerMm) / 10f).toInt() * 10
        val maxMm = ceil(((size.width - cx) / pxPerMm) / 10f).toInt() * 10
        for (mm in minMm..maxMm step 5) {
            val x = cx + mm * pxPerMm
            if (x < 0f || x > size.width) continue
            val isMajor = mm % 20 == 0 || mm == 0
            val tickH = if (isMajor) 10f else 5f
            drawLine(tickColor.copy(alpha = 0.7f), Offset(x, size.height - tickH), Offset(x, size.height), strokeWidth = 1f)
            if (mm % 20 == 0) {
                drawText(
                    textMeasurer = textMeasurer,
                    text = "$mm",
                    topLeft = Offset(x + 2f, 2f),
                    style = TextStyle(color = tickColor, fontSize = 8.sp, fontFamily = JetBrainsMonoFontFamily)
                )
            }
        }
        val curX = cx + cursorXMm * pxPerMm
        if (curX in 0f..size.width) {
            drawLine(StudioCobalt, Offset(curX, 0f), Offset(curX, size.height), strokeWidth = 1.5f)
        }
    }
}

@Composable
private fun LeftRulerBar(
    heightPx: Float,
    panYMm: Float,
    pxPerMm: Float,
    cursorYMm: Float,
    textMeasurer: TextMeasurer,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.surface
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier.background(bg)) {
        val cy = size.height * 0.5f + panYMm * pxPerMm
        val minMm = floor((-cy / pxPerMm) / 10f).toInt() * 10
        val maxMm = ceil(((size.height - cy) / pxPerMm) / 10f).toInt() * 10
        for (mm in minMm..maxMm step 5) {
            val y = cy + mm * pxPerMm
            if (y < 0f || y > size.height) continue
            val isMajor = mm % 20 == 0 || mm == 0
            val tickW = if (isMajor) 10f else 5f
            drawLine(tickColor.copy(alpha = 0.7f), Offset(size.width - tickW, y), Offset(size.width, y), strokeWidth = 1f)
            if (mm % 20 == 0) {
                drawText(
                    textMeasurer = textMeasurer,
                    text = "$mm",
                    topLeft = Offset(2f, y + 1f),
                    style = TextStyle(color = tickColor, fontSize = 7.5.sp, fontFamily = JetBrainsMonoFontFamily)
                )
            }
        }
        val curY = cy + cursorYMm * pxPerMm
        if (curY in 0f..size.height) {
            drawLine(StudioCobalt, Offset(0f, curY), Offset(size.width, curY), strokeWidth = 1.5f)
        }
    }
}

private fun findReshapeNode(obj: EmbroideryObject, mm: PointMm, tol: Float): Pair<Boolean, Int>? {
    return when (val g = obj.geometry) {
        is ObjectGeometry.ClosedShape -> g.points.indexOfFirst { hypot(it.x - mm.x, it.y - mm.y) <= tol }
            .takeIf { it >= 0 }?.let { false to it }
        is ObjectGeometry.OpenShape -> g.points.indexOfFirst { hypot(it.x - mm.x, it.y - mm.y) <= tol }
            .takeIf { it >= 0 }?.let { false to it }
        is ObjectGeometry.ColumnPairs -> {
            val aIdx = g.railA.indexOfFirst { hypot(it.x - mm.x, it.y - mm.y) <= tol }
            if (aIdx >= 0) return false to aIdx
            val bIdx = g.railB.indexOfFirst { hypot(it.x - mm.x, it.y - mm.y) <= tol }
            if (bIdx >= 0) return true to bIdx
            null
        }
        else -> null
    }
}
