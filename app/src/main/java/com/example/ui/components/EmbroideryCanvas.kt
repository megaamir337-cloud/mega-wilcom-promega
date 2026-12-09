package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.StitchEngine
import com.example.engine.ThreadCatalog
import com.example.model.CanvasFabric
import com.example.model.DesignDocument
import com.example.model.EmbroideryObject
import com.example.model.HoopSpec
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.RectMm
import com.example.model.StartEndMode
import com.example.model.StitchKind
import com.example.model.StitchPoint
import com.example.model.StitchType
import com.example.model.ToolMode
import com.example.selection.DesignAutoInnerSelection
import com.example.ui.WilcomUiState
import com.example.util.LocaleNumberUtils
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioAmber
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
    ZOOM_BOX,
    SELECT_PART_BOX,
    SELECT_STRUCTURE_BOX,
    DRAW_MANUAL_CONTOUR,
    MEASURE
}

private enum class ScaleHandle {
    NONE,
    TL, TC, TR,
    MR,
    BR, BM, BL,
    ML
}

private data class StitchRenderPaths(
    val stitchPath: Path,
    val lodStitchPath: Path,
    val jumpPath: Path,
    val bounds: RectMm,
    val totalCount: Int
)

private fun buildRenderPaths(obj: EmbroideryObject): StitchRenderPaths {
    val stitches = obj.cachedStitches
    val stitchPath = Path()
    val lodStitchPath = Path()
    val jumpPath = Path()
    val useLod = stitches.size > 1200
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (s in stitches) {
        if (s.x < minX) minX = s.x
        if (s.y < minY) minY = s.y
        if (s.x > maxX) maxX = s.x
        if (s.y > maxY) maxY = s.y
    }
    val bounds = if (minX.isFinite() && minY.isFinite() && maxX.isFinite() && maxY.isFinite()) {
        RectMm(minX, minY, maxX, maxY)
    } else {
        StitchEngine.boundsOfObject(obj)
    }
    if (stitches.size >= 2) {
        var inStitchChain = false
        var lastLodX = stitches[0].x
        var lastLodY = stitches[0].y
        var inLodChain = false
        for (i in 0 until stitches.size - 1) {
            val a = stitches[i]
            val b = stitches[i + 1]
            val isExplicitJump = b.kind == StitchKind.JUMP || b.kind == StitchKind.TRIM
            val segDist = hypot(b.x - a.x, b.y - a.y)
            if (isExplicitJump || segDist > 8.0f) {
                jumpPath.moveTo(a.x, a.y)
                jumpPath.lineTo(b.x, b.y)
                inStitchChain = false
                inLodChain = false
            } else {
                if (!inStitchChain) {
                    stitchPath.moveTo(a.x, a.y)
                    inStitchChain = true
                }
                stitchPath.lineTo(b.x, b.y)
                if (useLod) {
                    if (!inLodChain) {
                        lodStitchPath.moveTo(a.x, a.y)
                        lastLodX = a.x
                        lastLodY = a.y
                        inLodChain = true
                    }
                    if (hypot(b.x - lastLodX, b.y - lastLodY) >= 0.85f || i == stitches.size - 2) {
                        lodStitchPath.lineTo(b.x, b.y)
                        lastLodX = b.x
                        lastLodY = b.y
                    }
                }
            }
        }
    }
    return StitchRenderPaths(
        stitchPath = stitchPath,
        lodStitchPath = if (useLod) lodStitchPath else stitchPath,
        jumpPath = jumpPath,
        bounds = bounds,
        totalCount = stitches.size
    )
}

private fun buildRenderPaths(stitches: List<StitchPoint>): StitchRenderPaths {
    val stitchPath = Path()
    val lodStitchPath = Path()
    val jumpPath = Path()
    val useLod = stitches.size > 1200
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (s in stitches) {
        if (s.x < minX) minX = s.x
        if (s.y < minY) minY = s.y
        if (s.x > maxX) maxX = s.x
        if (s.y > maxY) maxY = s.y
    }
    val bounds = if (minX.isFinite() && minY.isFinite() && maxX.isFinite() && maxY.isFinite()) {
        RectMm(minX, minY, maxX, maxY)
    } else {
        RectMm(0f, 0f, 0f, 0f)
    }
    if (stitches.size >= 2) {
        var inStitchChain = false
        var lastLodX = stitches[0].x
        var lastLodY = stitches[0].y
        var inLodChain = false
        for (i in 0 until stitches.size - 1) {
            val a = stitches[i]
            val b = stitches[i + 1]
            val isExplicitJump = b.kind == StitchKind.JUMP || b.kind == StitchKind.TRIM
            val segDist = hypot(b.x - a.x, b.y - a.y)
            if (isExplicitJump || segDist > 8.0f) {
                jumpPath.moveTo(a.x, a.y)
                jumpPath.lineTo(b.x, b.y)
                inStitchChain = false
                inLodChain = false
            } else {
                if (!inStitchChain) {
                    stitchPath.moveTo(a.x, a.y)
                    inStitchChain = true
                }
                stitchPath.lineTo(b.x, b.y)
                if (useLod) {
                    if (!inLodChain) {
                        lodStitchPath.moveTo(a.x, a.y)
                        lastLodX = a.x
                        lastLodY = a.y
                        inLodChain = true
                    }
                    if (hypot(b.x - lastLodX, b.y - lastLodY) >= 0.85f || i == stitches.size - 2) {
                        lodStitchPath.lineTo(b.x, b.y)
                        lastLodX = b.x
                        lastLodY = b.y
                    }
                }
            }
        }
    }
    return StitchRenderPaths(
        stitchPath = stitchPath,
        lodStitchPath = if (useLod) lodStitchPath else stitchPath,
        jumpPath = jumpPath,
        bounds = bounds,
        totalCount = stitches.size
    )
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
    onZoomBox: (PointMm, PointMm, Float, Float, Float) -> Unit = { _, _, _, _, _ -> },
    onViewportMeasured: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onSelectPartBox: (PointMm, PointMm) -> Unit = { _, _ -> },
    onSelectStructureBox: (PointMm, PointMm) -> Unit = { _, _ -> },
    onSelectWholeStructureAutoInner: () -> Unit = {},
    onSetAutoInnerInsetMm: (Float?) -> Unit = {},
    onIsolateInnerSelection: () -> Unit = {},
    onConvertContourToBorder: (Boolean) -> Unit = {},
    onDeleteInnerStitches: () -> Unit = {},
    onDismissInnerSelection: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onBreakApartParts: () -> Unit = {},
    onToggleKeepLastStitch: () -> Unit = {},
    onPickCustomStartPoint: (PointMm) -> Unit = {},
    onTrimCanvasTap: (PointMm, Boolean) -> Unit = { _, _ -> },
    onDeselectAll: () -> Unit = {},
    onToggleEditLock: () -> Unit = {},
    onAddManualContourPoint: (PointMm) -> Unit = {},
    onUndoManualContourPoint: () -> Unit = {},
    onClearManualContourDraft: () -> Unit = {},
    onFinishManualContour: (List<PointMm>?, Boolean) -> Unit = { _, _ -> },
    onConvertContourToFill: () -> Unit = {},
    onStartNewManualContour: () -> Unit = {},
    onApplyTopChenilleChainContourStart: () -> Unit = {},
    onToggleContourConnectWithoutTrim: () -> Unit = {},
    onRemoveAllExcessTrimsAndConnect: () -> Unit = {},
    onExtractOutlineTap: (PointMm) -> Unit = {},
    onIsolateAsOutline: () -> Unit = {},
    onSetExtractedStartFromTop: () -> Unit = {},
    onSetExtractedStartFromBottom: () -> Unit = {},
    onReverseExtractedPath: () -> Unit = {},
    onDeleteExtractedPermanently: () -> Unit = {},
    onBeginScaleDrag: () -> Unit = onCommitDragUndo,
    onScaleDragPreview: (Float, Float, PointMm) -> Unit = onScaleSelected,
    onCommitScaleDrag: (Float, Float, PointMm) -> Unit = { _, _, _ -> },
    onCancelScaleDrag: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onOpenResizeDialog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val doc = state.activeDoc
    val hoop = remember(doc.hoopId) { ThreadCatalog.hoopById(doc.hoopId) }
    val textMeasurer = rememberTextMeasurer()

    var canvasSize by remember { mutableStateOf(IntSize(800, 800)) }
    val basePxPerMm = remember(canvasSize) {
        (min(canvasSize.width, canvasSize.height).toFloat() / 165f).coerceIn(1.8f, 6.5f)
    }

    // Local high-frequency zoom/pan & cursor state avoids full-screen ViewModel recomposition during pinch/pan/drag
    var liveZoom by remember { mutableFloatStateOf(state.zoom) }
    var livePanMm by remember { mutableStateOf(state.panMm) }
    var liveCursorMm by remember { mutableStateOf(state.cursorMm) }
    var lastCursorEmitMs by remember { mutableLongStateOf(0L) }
    var isGestureStreaming by remember { mutableStateOf(false) }
    var panToolMeasureMode by remember { mutableStateOf(false) }

    LaunchedEffect(state.zoom, state.panMm) {
        if (!isGestureStreaming) {
            liveZoom = state.zoom
            livePanMm = state.panMm
        }
    }

    LaunchedEffect(state.cursorMm) {
        liveCursorMm = state.cursorMm
    }

    LaunchedEffect(liveZoom, livePanMm) {
        if (isGestureStreaming) {
            kotlinx.coroutines.delay(90L)
            isGestureStreaming = false
            onZoomPan(liveZoom, livePanMm)
        }
    }

    val pxPerMm = basePxPerMm * liveZoom

    val latestState by rememberUpdatedState(state)
    val latestDoc by rememberUpdatedState(doc)
    val latestCanvasSize by rememberUpdatedState(canvasSize)
    val latestBasePxPerMm by rememberUpdatedState(basePxPerMm)
    val latestPxPerMm by rememberUpdatedState(pxPerMm)
    val latestLiveZoom by rememberUpdatedState(liveZoom)
    val latestLivePanMm by rememberUpdatedState(livePanMm)

    fun emitCursorThrottled(mm: PointMm, force: Boolean = false) {
        liveCursorMm = mm
        val now = System.currentTimeMillis()
        if (force || now - lastCursorEmitMs >= 65L) {
            lastCursorEmitMs = now
            onCursorMove(mm)
        }
    }

    fun mmToPx(p: PointMm): Offset {
        val sz = latestCanvasSize
        val pan = latestLivePanMm
        val scale = latestPxPerMm
        val cx = sz.width * 0.5f + pan.x * scale
        val cy = sz.height * 0.5f + pan.y * scale
        return Offset(cx + p.x * scale, cy + p.y * scale)
    }

    fun pxToMm(o: Offset): PointMm {
        val sz = latestCanvasSize
        val pan = latestLivePanMm
        val scale = latestPxPerMm
        val cx = sz.width * 0.5f + pan.x * scale
        val cy = sz.height * 0.5f + pan.y * scale
        return PointMm((o.x - cx) / scale, (o.y - cy) / scale)
    }

    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    var dragLastMm by remember { mutableStateOf(PointMm(0f, 0f)) }
    var primitiveStartMm by remember { mutableStateOf<PointMm?>(null) }
    var primitiveEndMm by remember { mutableStateOf<PointMm?>(null) }
    var zoomBoxStartMm by remember { mutableStateOf<PointMm?>(null) }
    var zoomBoxEndMm by remember { mutableStateOf<PointMm?>(null) }
    var partBoxStartMm by remember { mutableStateOf<PointMm?>(null) }
    var partBoxEndMm by remember { mutableStateOf<PointMm?>(null) }
    var structBoxStartMm by remember { mutableStateOf<PointMm?>(null) }
    var structBoxEndMm by remember { mutableStateOf<PointMm?>(null) }
    var freehandContourPts by remember { mutableStateOf<List<PointMm>>(emptyList()) }
    var activeReshapeObjId by remember { mutableStateOf<String?>(null) }
    var activeReshapeIsRailB by remember { mutableStateOf(false) }
    var activeReshapeNodeIdx by remember { mutableStateOf(-1) }
    var lastRotateAngle by remember { mutableStateOf(0f) }
    var scaleStartPivot by remember { mutableStateOf(PointMm(0f, 0f)) }
    var scaleStartWidth by remember { mutableFloatStateOf(10f) }
    var scaleStartHeight by remember { mutableFloatStateOf(10f) }
    var scaleStartBounds by remember { mutableStateOf(RectMm(0f, 0f, 10f, 10f)) }
    var activeScaleHandle by remember { mutableStateOf(ScaleHandle.NONE) }
    var scaleLastSx by remember { mutableFloatStateOf(1f) }
    var scaleLastSy by remember { mutableFloatStateOf(1f) }
    var liveScaleActive by remember { mutableStateOf(false) }
    var liveScaleBaselineDoc by remember { mutableStateOf<DesignDocument?>(null) }
    var liveScaleTargetIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(doc) {
        if (liveScaleActive && liveScaleBaselineDoc != null && doc !== liveScaleBaselineDoc) {
            liveScaleActive = false
            liveScaleBaselineDoc = null
            liveScaleTargetIds = emptySet()
            activeScaleHandle = ScaleHandle.NONE
            scaleLastSx = 1f
            scaleLastSy = 1f
        }
    }

    val colorMap = remember(doc.palette) {
        doc.palette.associate { it.index to Color(it.argb) }
    }
    val threadMap = remember(doc.palette) {
        doc.palette.associateBy { it.index }
    }
    val slowFrameInfo = remember(doc.objects, doc.trimOnColorChange, state.slowRedraw.active, state.slowRedraw.currentStitchIndex) {
        if (!state.slowRedraw.active) null
        else computeSlowRedrawFrameInfo(doc.objects, state.slowRedraw.currentStitchIndex, doc.trimOnColorChange)
    }
    val pathCache = remember { HashMap<String, Pair<EmbroideryObject, StitchRenderPaths>>() }
    val cachedPaths = remember(doc.objects) {
        val currentIds = HashSet<String>(doc.objects.size * 2)
        val out = HashMap<String, StitchRenderPaths>(doc.objects.size * 2)
        for (obj in doc.objects) {
            currentIds.add(obj.id)
            val prev = pathCache[obj.id]
            val built = if (prev != null && prev.first === obj) {
                prev.second
            } else {
                buildRenderPaths(obj).also { pathCache[obj.id] = obj to it }
            }
            out[obj.id] = built
        }
        pathCache.keys.retainAll(currentIds)
        out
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
                    panXMm = livePanMm.x,
                    pxPerMm = pxPerMm,
                    cursorXMm = liveCursorMm.x,
                    textMeasurer = textMeasurer,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clipToBounds()
                )
            }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left Millimeter Ruler
            if (state.view.showRulers) {
                LeftRulerBar(
                    heightPx = canvasSize.height.toFloat(),
                    panYMm = livePanMm.y,
                    pxPerMm = pxPerMm,
                    cursorYMm = liveCursorMm.y,
                    textMeasurer = textMeasurer,
                    modifier = Modifier
                        .width(22.dp)
                        .fillMaxHeight()
                        .clipToBounds()
                )
            }

            // Main Embroidery Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clipToBounds()
                    .background(Color(state.view.canvasFabric.colorHex))
                    .testTag("embroidery_canvas")
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer()
                        .onSizeChanged { newSize ->
                            canvasSize = newSize
                            val base = (min(newSize.width, newSize.height).toFloat() / 165f).coerceIn(1.8f, 6.5f)
                            onViewportMeasured(newSize.width.toFloat(), newSize.height.toFloat(), base)
                        }
                        // Two-finger focal-point pinch zoom & pan (or 1-finger pan in PAN / Edit-Lock mode)
                        // Leaves 1-finger gestures UNCONSUMED in SELECT/DRAW/RESHAPE so handles & tools work reliably.
                        .pointerInput(Unit) {
                            detectSmartZoomPan(
                                canSingleFingerPan = {
                                    val s = latestState
                                    s.editLocked || (s.activeTool == ToolMode.PAN_MEASURE && !panToolMeasureMode)
                                },
                                onTransform = { centroid, pan, zoomChange ->
                                    val oldZoom = latestLiveZoom
                                    val oldPan = latestLivePanMm
                                    val sz = latestCanvasSize
                                    val base = latestBasePxPerMm
                                    if (!oldZoom.isFinite() || !base.isFinite() || base <= 0.01f || sz.width <= 0 || sz.height <= 0) {
                                        return@detectSmartZoomPan
                                    }
                                    val oldScale = (base * oldZoom).coerceAtLeast(0.05f)
                                    val safeZoomFactor = if (zoomChange.isFinite() && zoomChange > 0f) zoomChange else 1f
                                    val newZoom = (oldZoom * safeZoomFactor).coerceIn(0.05f, 20.0f)
                                    val newScale = (base * newZoom).coerceAtLeast(0.05f)
                                    val oldCx = sz.width * 0.5f + oldPan.x * oldScale
                                    val oldCy = sz.height * 0.5f + oldPan.y * oldScale
                                    val focalMmX = (centroid.x - oldCx) / oldScale
                                    val focalMmY = (centroid.y - oldCy) / oldScale
                                    val targetScreenX = centroid.x + pan.x
                                    val targetScreenY = centroid.y + pan.y
                                    val newPanX = (targetScreenX - sz.width * 0.5f) / newScale - focalMmX
                                    val newPanY = (targetScreenY - sz.height * 0.5f) / newScale - focalMmY
                                    if (newPanX.isFinite() && newPanY.isFinite()) {
                                        isGestureStreaming = true
                                        liveZoom = newZoom
                                        livePanMm = PointMm(newPanX, newPanY)
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { offset ->
                                    val s = latestState
                                    val curDoc = latestDoc
                                    val scale = latestPxPerMm.coerceAtLeast(0.05f)
                                    val mm = pxToMm(offset)
                                    emitCursorThrottled(mm, force = true)
                                    if (s.editLocked) {
                                        if (s.activeTool == ToolMode.ZOOM) {
                                            onZoomBox(
                                                mm,
                                                mm,
                                                latestCanvasSize.width.toFloat(),
                                                latestCanvasSize.height.toFloat(),
                                                latestBasePxPerMm
                                            )
                                        } else if (s.activeTool == ToolMode.SELECT || s.activeTool == ToolMode.RESHAPE) {
                                            val hit = curDoc.objects.asReversed().firstOrNull {
                                                StitchEngine.hitTest(it, mm, toleranceMm = (14f / scale).coerceAtLeast(2.5f))
                                            }
                                            onSelectObject(hit?.id)
                                        }
                                        return@detectTapGestures
                                    }
                                    when (s.activeTool) {
                                        ToolMode.ZOOM -> {
                                            onZoomBox(
                                                mm,
                                                mm,
                                                latestCanvasSize.width.toFloat(),
                                                latestCanvasSize.height.toFloat(),
                                                latestBasePxPerMm
                                            )
                                        }
                                        ToolMode.SELECT_STRUCTURE -> {
                                            onSelectStructureBox(mm, mm)
                                        }
                                        ToolMode.SELECT_PART -> {
                                            onSelectPartBox(mm, mm)
                                        }
                                        ToolMode.SELECT, ToolMode.RESHAPE -> {
                                            val hit = curDoc.objects.asReversed().firstOrNull {
                                                StitchEngine.hitTest(it, mm, toleranceMm = (14f / scale).coerceAtLeast(2.5f))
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
                                        ToolMode.SET_MACHINE_START -> {
                                            onPickCustomStartPoint(mm)
                                        }
                                        ToolMode.ADD_TRIM -> {
                                            onTrimCanvasTap(mm, true)
                                        }
                                        ToolMode.REMOVE_TRIM -> {
                                            onTrimCanvasTap(mm, false)
                                        }
                                        ToolMode.MANUAL_CONTOUR -> {
                                            val pts = s.manualContourPoints
                                            val startSnapTol = (18f / scale).coerceAtLeast(3.5f)
                                            if (pts.size >= 3 && hypot(mm.x - pts.first().x, mm.y - pts.first().y) <= startSnapTol) {
                                                onFinishManualContour(null, false)
                                            } else {
                                                onAddManualContourPoint(mm)
                                            }
                                        }
                                        ToolMode.EXTRACT_OUTLINE -> {
                                            onExtractOutlineTap(mm)
                                        }
                                        else -> Unit
                                    }
                                },
                                onDoubleTap = {
                                    val s = latestState
                                    if (!s.editLocked && s.activeTool == ToolMode.MANUAL_CONTOUR) {
                                        if (s.manualContourPoints.size >= 3) {
                                            onFinishManualContour(null, false)
                                        }
                                    } else if (!s.editLocked && s.activeTool in listOf(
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
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    val s = latestState
                                    val curDoc = latestDoc
                                    val scale = latestPxPerMm.coerceAtLeast(0.05f)
                                    val mm = pxToMm(startOffset)
                                    emitCursorThrottled(mm, force = true)
                                    dragLastMm = mm
                                    if (s.editLocked) {
                                        dragMode = when {
                                            s.activeTool == ToolMode.ZOOM -> {
                                                zoomBoxStartMm = mm
                                                zoomBoxEndMm = mm
                                                DragMode.ZOOM_BOX
                                            }
                                            s.activeTool == ToolMode.PAN_MEASURE && panToolMeasureMode -> {
                                                onMeasureSegment(mm, mm)
                                                DragMode.MEASURE
                                            }
                                            else -> DragMode.NONE
                                        }
                                        return@detectDragGestures
                                    }

                                    when (s.activeTool) {
                                        ToolMode.ZOOM -> {
                                            dragMode = DragMode.ZOOM_BOX
                                            zoomBoxStartMm = mm
                                            zoomBoxEndMm = mm
                                        }
                                        ToolMode.SELECT_STRUCTURE -> {
                                            dragMode = DragMode.SELECT_STRUCTURE_BOX
                                            structBoxStartMm = mm
                                            structBoxEndMm = mm
                                        }
                                        ToolMode.MANUAL_CONTOUR -> {
                                            dragMode = DragMode.DRAW_MANUAL_CONTOUR
                                            freehandContourPts = listOf(mm)
                                        }
                                        ToolMode.SELECT_PART -> {
                                            val sel = s.selectedObject
                                            if (sel != null && !sel.locked && StitchEngine.hitTest(sel, mm, toleranceMm = 4.5f)) {
                                                dragMode = DragMode.MOVE
                                                onCommitDragUndo()
                                            } else {
                                                dragMode = DragMode.SELECT_PART_BOX
                                                partBoxStartMm = mm
                                                partBoxEndMm = mm
                                            }
                                        }
                                        ToolMode.PAN_MEASURE -> {
                                            if (panToolMeasureMode) {
                                                dragMode = DragMode.MEASURE
                                                onMeasureSegment(mm, mm)
                                            } else {
                                                dragMode = DragMode.NONE
                                            }
                                        }
                                        ToolMode.RECTANGLE, ToolMode.ELLIPSE, ToolMode.STAR, ToolMode.HEART -> {
                                            dragMode = DragMode.DRAW_PRIMITIVE
                                            primitiveStartMm = mm
                                            primitiveEndMm = mm
                                        }
                                        ToolMode.RESHAPE -> {
                                            val sel = s.selectedObject
                                            if (sel != null && !sel.locked) {
                                                val b = StitchEngine.boundsOfObject(sel)
                                                val rad = sel.params.stitchAngleDeg * PI.toFloat() / 180f
                                                val angleHandle = PointMm(
                                                    b.centerX + cos(rad) * 16f,
                                                    b.centerY + sin(rad) * 16f
                                                )
                                                val handleTol = (20f / scale).coerceAtLeast(4f)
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
                                            val sel = s.selectedObject
                                            if (sel != null && !sel.locked) {
                                                val selObjs = curDoc.objects.filter { it.id in s.selectedObjectIds && !it.locked }
                                                val b = if (selObjs.isNotEmpty()) StitchEngine.boundsOfObjects(selObjs) else StitchEngine.boundsOfObject(sel)
                                                val tlPx = mmToPx(PointMm(b.left, b.top))
                                                val brPx = mmToPx(PointMm(b.right, b.bottom))
                                                val boxMinPx = min(abs(brPx.x - tlPx.x), abs(brPx.y - tlPx.y))
                                                val handlePxTol = if (boxMinPx < 76f) 30f else 54f
                                                val rotPx = Offset((tlPx.x + brPx.x) * 0.5f, tlPx.y - 26f)
                                                val candidateHandles = listOf(
                                                    ScaleHandle.TL to PointMm(b.left, b.top),
                                                    ScaleHandle.TC to PointMm(b.centerX, b.top),
                                                    ScaleHandle.TR to PointMm(b.right, b.top),
                                                    ScaleHandle.MR to PointMm(b.right, b.centerY),
                                                    ScaleHandle.BR to PointMm(b.right, b.bottom),
                                                    ScaleHandle.BM to PointMm(b.centerX, b.bottom),
                                                    ScaleHandle.BL to PointMm(b.left, b.bottom),
                                                    ScaleHandle.ML to PointMm(b.left, b.centerY)
                                                )
                                                val nearestScale = candidateHandles
                                                    .map { (h, ptMm) ->
                                                        val hpPx = mmToPx(ptMm)
                                                        h to hypot(startOffset.x - hpPx.x, startOffset.y - hpPx.y)
                                                    }
                                                    .minByOrNull { it.second }
                                                when {
                                                    hypot(startOffset.x - rotPx.x, startOffset.y - rotPx.y) <= handlePxTol -> {
                                                        dragMode = DragMode.ROTATE
                                                        lastRotateAngle = atan2(mm.y - b.centerY, mm.x - b.centerX) * 180f / PI.toFloat()
                                                        onCommitDragUndo()
                                                    }
                                                    nearestScale != null && nearestScale.second <= handlePxTol -> {
                                                        activeScaleHandle = nearestScale.first
                                                        scaleStartBounds = b
                                                        scaleStartPivot = when (nearestScale.first) {
                                                            ScaleHandle.BR -> PointMm(b.left, b.top)
                                                            ScaleHandle.TL -> PointMm(b.right, b.bottom)
                                                            ScaleHandle.TR -> PointMm(b.left, b.bottom)
                                                            ScaleHandle.BL -> PointMm(b.right, b.top)
                                                            ScaleHandle.TC -> PointMm(b.centerX, b.bottom)
                                                            ScaleHandle.BM -> PointMm(b.centerX, b.top)
                                                            ScaleHandle.ML -> PointMm(b.right, b.centerY)
                                                            ScaleHandle.MR -> PointMm(b.left, b.centerY)
                                                            ScaleHandle.NONE -> PointMm(b.left, b.top)
                                                        }
                                                        scaleStartWidth = b.width.coerceAtLeast(1f)
                                                        scaleStartHeight = b.height.coerceAtLeast(1f)
                                                        scaleLastSx = 1f
                                                        scaleLastSy = 1f
                                                        liveScaleBaselineDoc = curDoc
                                                        liveScaleTargetIds = selObjs.ifEmpty { listOf(sel) }.mapTo(HashSet()) { it.id }
                                                        liveScaleActive = true
                                                        dragMode = DragMode.SCALE_BR
                                                        onBeginScaleDrag()
                                                    }
                                                    StitchEngine.hitTest(sel, mm, toleranceMm = 4f) ||
                                                        selObjs.any { StitchEngine.hitTest(it, mm, toleranceMm = 4f) } -> {
                                                        dragMode = DragMode.MOVE
                                                        onCommitDragUndo()
                                                    }
                                                    else -> {
                                                        val hit = curDoc.objects.asReversed().firstOrNull {
                                                            StitchEngine.hitTest(it, mm, toleranceMm = 4f)
                                                        }
                                                        if (hit != null && !hit.locked) {
                                                            onSelectObject(hit.id)
                                                            dragMode = DragMode.MOVE
                                                            onCommitDragUndo()
                                                        } else {
                                                            dragMode = DragMode.SELECT_STRUCTURE_BOX
                                                            structBoxStartMm = mm
                                                            structBoxEndMm = mm
                                                        }
                                                    }
                                                }
                                            } else {
                                                val hit = curDoc.objects.asReversed().firstOrNull {
                                                    StitchEngine.hitTest(it, mm, toleranceMm = 4f)
                                                }
                                                if (hit != null && !hit.locked) {
                                                    onSelectObject(hit.id)
                                                    dragMode = DragMode.MOVE
                                                    onCommitDragUndo()
                                                } else {
                                                    dragMode = DragMode.SELECT_STRUCTURE_BOX
                                                    structBoxStartMm = mm
                                                    structBoxEndMm = mm
                                                }
                                            }
                                        }
                                        else -> dragMode = DragMode.NONE
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val s = latestState
                                    val mm = pxToMm(change.position)
                                    emitCursorThrottled(mm, force = false)
                                    val dx = mm.x - dragLastMm.x
                                    val dy = mm.y - dragLastMm.y
                                    dragLastMm = mm

                                    when (dragMode) {
                                        DragMode.MOVE -> onTranslateSelected(dx, dy)
                                        DragMode.SCALE_BR -> {
                                            val sb = scaleStartBounds
                                            val (rawSx, rawSy) = when (activeScaleHandle) {
                                                ScaleHandle.BR -> ((mm.x - sb.left).coerceAtLeast(2f) / scaleStartWidth) to ((mm.y - sb.top).coerceAtLeast(2f) / scaleStartHeight)
                                                ScaleHandle.TL -> ((sb.right - mm.x).coerceAtLeast(2f) / scaleStartWidth) to ((sb.bottom - mm.y).coerceAtLeast(2f) / scaleStartHeight)
                                                ScaleHandle.TR -> ((mm.x - sb.left).coerceAtLeast(2f) / scaleStartWidth) to ((sb.bottom - mm.y).coerceAtLeast(2f) / scaleStartHeight)
                                                ScaleHandle.BL -> ((sb.right - mm.x).coerceAtLeast(2f) / scaleStartWidth) to ((mm.y - sb.top).coerceAtLeast(2f) / scaleStartHeight)
                                                ScaleHandle.TC -> 1f to ((sb.bottom - mm.y).coerceAtLeast(2f) / scaleStartHeight)
                                                ScaleHandle.BM -> 1f to ((mm.y - sb.top).coerceAtLeast(2f) / scaleStartHeight)
                                                ScaleHandle.ML -> ((sb.right - mm.x).coerceAtLeast(2f) / scaleStartWidth) to 1f
                                                ScaleHandle.MR -> ((mm.x - sb.left).coerceAtLeast(2f) / scaleStartWidth) to 1f
                                                ScaleHandle.NONE -> ((mm.x - scaleStartPivot.x).coerceAtLeast(2f) / scaleStartWidth) to ((mm.y - scaleStartPivot.y).coerceAtLeast(2f) / scaleStartHeight)
                                            }
                                            val sx = rawSx.coerceIn(0.08f, 12.0f)
                                            val sy = rawSy.coerceIn(0.08f, 12.0f)
                                            scaleLastSx = sx
                                            scaleLastSy = sy
                                        }
                                        DragMode.ROTATE -> {
                                            val selObjs = s.activeDoc.objects.filter { it.id in s.selectedObjectIds && !it.locked }
                                            if (selObjs.isEmpty()) return@detectDragGestures
                                            val b = StitchEngine.boundsOfObjects(selObjs)
                                            val newAngle = atan2(mm.y - b.centerY, mm.x - b.centerX) * 180f / PI.toFloat()
                                            onRotateSelected(newAngle - lastRotateAngle, b.center)
                                            lastRotateAngle = newAngle
                                        }
                                        DragMode.RESHAPE_NODE -> {
                                            val id = activeReshapeObjId ?: return@detectDragGestures
                                            onUpdateReshapeNode(id, activeReshapeIsRailB, activeReshapeNodeIdx, mm)
                                        }
                                        DragMode.RESHAPE_ANGLE -> {
                                            val sel = s.selectedObject ?: return@detectDragGestures
                                            val b = StitchEngine.boundsOfObject(sel)
                                            var deg = atan2(mm.y - b.centerY, mm.x - b.centerX) * 180f / PI.toFloat()
                                            if (deg < 0f) deg += 180f
                                            onUpdateStitchAngle(deg % 180f)
                                        }
                                        DragMode.DRAW_PRIMITIVE -> {
                                            primitiveEndMm = mm
                                        }
                                        DragMode.ZOOM_BOX -> {
                                            zoomBoxEndMm = mm
                                        }
                                        DragMode.SELECT_PART_BOX -> {
                                            partBoxEndMm = mm
                                        }
                                        DragMode.SELECT_STRUCTURE_BOX -> {
                                            structBoxEndMm = mm
                                        }
                                        DragMode.DRAW_MANUAL_CONTOUR -> {
                                            val last = freehandContourPts.lastOrNull()
                                            val scale = latestPxPerMm.coerceAtLeast(0.05f)
                                            val minStepMm = (2.8f / scale).coerceIn(0.6f, 2.2f)
                                            if (last == null || (freehandContourPts.size < 800 && hypot(mm.x - last.x, mm.y - last.y) >= minStepMm)) {
                                                freehandContourPts = freehandContourPts + mm
                                            }
                                        }
                                        DragMode.MEASURE -> {
                                            onMeasureSegment(s.measureStart, mm)
                                        }
                                        DragMode.NONE -> Unit
                                    }
                                },
                                onDragEnd = {
                                    emitCursorThrottled(dragLastMm, force = true)
                                    val s = latestState
                                    if (dragMode == DragMode.DRAW_PRIMITIVE) {
                                        val st = primitiveStartMm
                                        val en = primitiveEndMm
                                        if (st != null && en != null) {
                                            onAddPrimitive(s.activeTool, st, en)
                                        }
                                        primitiveStartMm = null
                                        primitiveEndMm = null
                                    } else if (dragMode == DragMode.ZOOM_BOX) {
                                        val zs = zoomBoxStartMm
                                        val ze = zoomBoxEndMm
                                        if (zs != null && ze != null) {
                                            onZoomBox(
                                                zs,
                                                ze,
                                                latestCanvasSize.width.toFloat(),
                                                latestCanvasSize.height.toFloat(),
                                                latestBasePxPerMm
                                            )
                                        }
                                        zoomBoxStartMm = null
                                        zoomBoxEndMm = null
                                    } else if (dragMode == DragMode.SELECT_PART_BOX) {
                                        val ps = partBoxStartMm
                                        val pe = partBoxEndMm
                                        if (ps != null && pe != null) {
                                            onSelectPartBox(ps, pe)
                                        }
                                        partBoxStartMm = null
                                        partBoxEndMm = null
                                    } else if (dragMode == DragMode.SELECT_STRUCTURE_BOX) {
                                        val ss = structBoxStartMm
                                        val se = structBoxEndMm
                                        if (ss != null && se != null) {
                                            onSelectStructureBox(ss, se)
                                        }
                                        structBoxStartMm = null
                                        structBoxEndMm = null
                                    } else if (dragMode == DragMode.DRAW_MANUAL_CONTOUR) {
                                        val pts = freehandContourPts
                                        freehandContourPts = emptyList()
                                        if (pts.size >= 3) {
                                            onFinishManualContour(pts, true)
                                        }
                                    } else if (dragMode == DragMode.SCALE_BR) {
                                        if (abs(scaleLastSx - 1f) < 0.004f && abs(scaleLastSy - 1f) < 0.004f) {
                                            onCancelScaleDrag()
                                            liveScaleActive = false
                                            liveScaleBaselineDoc = null
                                            liveScaleTargetIds = emptySet()
                                            scaleLastSx = 1f
                                            scaleLastSy = 1f
                                        } else {
                                            onCommitScaleDrag(scaleLastSx, scaleLastSy, scaleStartPivot)
                                        }
                                        activeScaleHandle = ScaleHandle.NONE
                                    }
                                    dragMode = DragMode.NONE
                                },
                                onDragCancel = {
                                    if (dragMode == DragMode.SCALE_BR) {
                                        onCancelScaleDrag()
                                        liveScaleActive = false
                                        liveScaleBaselineDoc = null
                                        liveScaleTargetIds = emptySet()
                                        scaleLastSx = 1f
                                        scaleLastSy = 1f
                                        activeScaleHandle = ScaleHandle.NONE
                                    }
                                    primitiveStartMm = null
                                    primitiveEndMm = null
                                    zoomBoxStartMm = null
                                    zoomBoxEndMm = null
                                    partBoxStartMm = null
                                    partBoxEndMm = null
                                    structBoxStartMm = null
                                    structBoxEndMm = null
                                    freehandContourPts = emptyList()
                                    dragMode = DragMode.NONE
                                }
                            )
                        }
                ) {
                    if (!pxPerMm.isFinite() || pxPerMm <= 0.01f || size.width <= 1f || size.height <= 1f) {
                        return@Canvas
                    }

                    // 1. Subtle woven fabric background + Grid
                    drawFabricAndGrid(
                        fabric = state.view.canvasFabric,
                        showGrid = state.view.showGrid,
                        pxPerMm = pxPerMm,
                        originX = canvasSize.width * 0.5f + livePanMm.x * pxPerMm,
                        originY = canvasSize.height * 0.5f + livePanMm.y * pxPerMm,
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
                    val cx = canvasSize.width * 0.5f + livePanMm.x * pxPerMm
                    val cy = canvasSize.height * 0.5f + livePanMm.y * pxPerMm
                    val fabricIsDark = state.view.canvasFabric == CanvasFabric.NAVY_DENIM || state.view.canvasFabric == CanvasFabric.BLACK_TWILL
                    val clearPathsActive = state.view.clearPathsMode
                    val autoZoomClarity = !isGestureStreaming && state.view.autoPathDetailOnZoom && liveZoom >= 2.2f
                    val zoomClarity = clearPathsActive || autoZoomClarity
                    val effectiveTrueView = state.view.trueView && !clearPathsActive
                    val effectiveNeedlePoints = !isGestureStreaming && (
                        state.view.showNeedlePoints ||
                            (clearPathsActive && pxPerMm >= 1.4f) ||
                            (autoZoomClarity && liveZoom >= 3.0f)
                        )
                    val effectiveConnectors = state.view.showConnectors || clearPathsActive || autoZoomClarity
                    val effectiveOutlines = state.view.showOutlines || clearPathsActive || autoZoomClarity
                    val showDirectionArrows = !isGestureStreaming && (clearPathsActive || (autoZoomClarity && liveZoom >= 2.5f))
                    val showSeqBadges = clearPathsActive && !isGestureStreaming && doc.objects.size <= 40

                    val isFastCanvasAction = isGestureStreaming ||
                        dragMode == DragMode.MOVE ||
                        dragMode == DragMode.SCALE_BR ||
                        dragMode == DragMode.ROTATE

                    if (state.slowRedraw.active) {
                        drawSlowRedrawStitches(
                            objects = doc.objects,
                            cachedPaths = cachedPaths,
                            colorMap = colorMap,
                            limitIndex = state.slowRedraw.currentStitchIndex,
                            trueView = effectiveTrueView,
                            arabicUi = state.arabicUi,
                            trimOnColorChange = doc.trimOnColorChange,
                            liveZoom = liveZoom,
                            textMeasurer = textMeasurer,
                            pxPerMm = pxPerMm,
                            originX = cx,
                            originY = cy,
                            fabricIsDark = fabricIsDark,
                            mmToPx = ::mmToPx
                        )
                    } else {
                        var seqCounter = 0
                        var prevVisibleObj: EmbroideryObject? = null
                        var trimBadgesDrawn = 0
                        val showTrimMarkers = effectiveConnectors ||
                            state.activeTool == ToolMode.ADD_TRIM ||
                            state.activeTool == ToolMode.REMOVE_TRIM
                        for (obj in doc.objects) {
                            if (!obj.visible) continue
                            seqCounter++
                            val threadColor = colorMap[obj.colorIndex] ?: Color(0xFF1D4ED8)
                            val isLiveScaled = liveScaleActive && obj.id in liveScaleTargetIds
                            if (isLiveScaled) {
                                val pvPx = mmToPx(scaleStartPivot)
                                withTransform({
                                    scale(scaleX = scaleLastSx, scaleY = scaleLastSy, pivot = pvPx)
                                }) {
                                    drawEmbroideryObjectCached(
                                        obj = obj,
                                        paths = cachedPaths[obj.id],
                                        color = threadColor,
                                        trueView = effectiveTrueView,
                                        fastGesture = true,
                                        bypassScreenClipping = true,
                                        fabricIsDark = fabricIsDark,
                                        showNeedlePoints = false,
                                        showConnectors = effectiveConnectors,
                                        showOutlines = effectiveOutlines,
                                        zoomClarity = zoomClarity,
                                        liveZoom = liveZoom,
                                        showDirectionArrows = false,
                                        objectOrderNumber = null,
                                        textMeasurer = textMeasurer,
                                        pxPerMm = pxPerMm,
                                        originX = cx,
                                        originY = cy,
                                        mmToPx = ::mmToPx
                                    )
                                }
                            } else {
                                drawEmbroideryObjectCached(
                                    obj = obj,
                                    paths = cachedPaths[obj.id],
                                    color = threadColor,
                                    trueView = effectiveTrueView,
                                    fastGesture = isFastCanvasAction,
                                    bypassScreenClipping = false,
                                    fabricIsDark = fabricIsDark,
                                    showNeedlePoints = effectiveNeedlePoints,
                                    showConnectors = effectiveConnectors,
                                    showOutlines = effectiveOutlines,
                                    zoomClarity = zoomClarity,
                                    liveZoom = liveZoom,
                                    showDirectionArrows = showDirectionArrows,
                                    objectOrderNumber = if (showSeqBadges) seqCounter else null,
                                    textMeasurer = textMeasurer,
                                    pxPerMm = pxPerMm,
                                    originX = cx,
                                    originY = cy,
                                    mmToPx = ::mmToPx
                                )
                            }
                            if (showTrimMarkers && !isGestureStreaming && trimBadgesDrawn < 100) {
                                val prevPt = prevVisibleObj?.cachedStitches?.lastOrNull()
                                val curEntry = obj.cachedStitches.firstOrNull()
                                val isColorSwitch = prevVisibleObj != null && prevVisibleObj!!.colorIndex != obj.colorIndex
                                val hasBoundaryTrim = prevPt != null && curEntry != null &&
                                    (obj.trimBeforeEntry || (isColorSwitch && doc.trimOnColorChange))
                                if (hasBoundaryTrim) {
                                    val pos = mmToPx(PointMm(prevPt!!.x, prevPt.y))
                                    if (pos.x in -32f..(size.width + 32f) && pos.y in -32f..(size.height + 32f)) {
                                        drawTrimScissorsBadge(
                                            pos = pos,
                                            label = null,
                                            highlighted = state.activeTool == ToolMode.REMOVE_TRIM,
                                            textMeasurer = textMeasurer
                                        )
                                        trimBadgesDrawn++
                                    }
                                }
                                for (st in obj.cachedStitches) {
                                    if (trimBadgesDrawn >= 100) break
                                    if (st.kind == StitchKind.TRIM) {
                                        val pos = mmToPx(PointMm(st.x, st.y))
                                        if (pos.x in -32f..(size.width + 32f) && pos.y in -32f..(size.height + 32f)) {
                                            drawTrimScissorsBadge(
                                                pos = pos,
                                                label = null,
                                                highlighted = state.activeTool == ToolMode.REMOVE_TRIM,
                                                textMeasurer = textMeasurer
                                            )
                                            trimBadgesDrawn++
                                        }
                                    }
                                }
                            }
                            if (obj.cachedStitches.isNotEmpty()) {
                                prevVisibleObj = obj
                            }
                        }
                    }

                    // 4b. Design Lead-In Jump Path + Start / End Markers
                    val leadOffset = doc.leadInJumpOffsetMm
                    val firstStitchPt = doc.currentFirstStitch
                    val leadStartPt = doc.effectiveLeadInStartPoint
                    if (leadOffset != null && firstStitchPt != null && leadStartPt != null) {
                        drawLeadInJumpConnector(
                            leadStartPt = leadStartPt,
                            firstStitchPt = firstStitchPt,
                            arabicUi = state.arabicUi,
                            mmToPx = ::mmToPx,
                            textMeasurer = textMeasurer
                        )
                    }

                    if ((state.view.showStartEndMarkers || clearPathsActive) && doc.objects.any { it.visible && it.cachedStitches.isNotEmpty() }) {
                        drawStartEndMarkers(
                            startPt = doc.effectiveStartPoint,
                            endPt = doc.effectiveEndPoint,
                            arabicUi = state.arabicUi,
                            mmToPx = ::mmToPx,
                            textMeasurer = textMeasurer
                        )
                    }

                    // 5. Selection Bounding Box & Handles OR Reshape Nodes
                    val selectedObjs = doc.objects.filter { it.id in state.selectedObjectIds }
                    val sel = state.selectedObject
                    val activeInner = state.activeInnerSelection
                    if (activeInner != null && !liveScaleActive && !state.slowRedraw.active && state.activeTool != ToolMode.RESHAPE) {
                        drawAutoInnerSelectionOverlay(
                            inner = activeInner,
                            arabicUi = state.arabicUi,
                            mmToPx = ::mmToPx,
                            textMeasurer = textMeasurer
                        )
                    }
                    if (sel != null && !state.slowRedraw.active) {
                        if (state.activeTool == ToolMode.RESHAPE && !state.editLocked) {
                            drawReshapeOverlay(sel, ::mmToPx, pxPerMm)
                        } else if (state.activeTool != ToolMode.MANUAL_CONTOUR && state.activeTool != ToolMode.EXTRACT_OUTLINE) {
                            val activeSelObjs = selectedObjs.ifEmpty { listOf(sel) }
                            val rawBounds = StitchEngine.boundsOfObjects(activeSelObjs)
                            val previewBounds = if (liveScaleActive) {
                                fun sxPt(x: Float) = scaleStartPivot.x + (x - scaleStartPivot.x) * scaleLastSx
                                fun syPt(y: Float) = scaleStartPivot.y + (y - scaleStartPivot.y) * scaleLastSy
                                val nx1 = sxPt(scaleStartBounds.left)
                                val nx2 = sxPt(scaleStartBounds.right)
                                val ny1 = syPt(scaleStartBounds.top)
                                val ny2 = syPt(scaleStartBounds.bottom)
                                RectMm(min(nx1, nx2), min(ny1, ny2), max(nx1, nx2), max(ny1, ny2))
                            } else {
                                rawBounds
                            }
                            drawSelectionOverlayBounds(
                                b = previewBounds,
                                showHandles = !state.editLocked && state.activeTool == ToolMode.SELECT,
                                drawDashedBox = activeInner == null || liveScaleActive,
                                scalePreviewPercent = if (liveScaleActive) {
                                    (scaleLastSx * 100f).roundToInt() to (scaleLastSy * 100f).roundToInt()
                                } else null,
                                arabicUi = state.arabicUi,
                                mmToPx = ::mmToPx,
                                textMeasurer = textMeasurer
                            )
                        }
                    }

                    // 5c. Active Manual Contour Tracing Overlay (freehand finger drag OR polygon tap nodes)
                    val activeManualDraft = if (freehandContourPts.isNotEmpty()) freehandContourPts else state.manualContourPoints
                    if (activeManualDraft.isNotEmpty() && !state.slowRedraw.active) {
                        drawManualContourDraftOverlay(
                            points = activeManualDraft,
                            isFreehand = freehandContourPts.isNotEmpty(),
                            mmToPx = ::mmToPx
                        )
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

                    // 7b. Zoom Marquee Box Preview
                    val zs = zoomBoxStartMm
                    val ze = zoomBoxEndMm
                    if (zs != null && ze != null) {
                        val ztl = mmToPx(PointMm(min(zs.x, ze.x), min(zs.y, ze.y)))
                        val zbr = mmToPx(PointMm(max(zs.x, ze.x), max(zs.y, ze.y)))
                        drawClippedMarqueeRect(
                            tl = ztl,
                            br = zbr,
                            fillColor = Color(0xFF06B6D4).copy(alpha = 0.14f),
                            strokeColor = Color(0xFF06B6D4),
                            strokeWidth = 2.0f,
                            dash = floatArrayOf(8f, 5f)
                        )
                    }

                    // 7c. Select-Part Isolation Box Preview
                    val pbs = partBoxStartMm
                    val pbe = partBoxEndMm
                    if (pbs != null && pbe != null) {
                        val ptl = mmToPx(PointMm(min(pbs.x, pbe.x), min(pbs.y, pbe.y)))
                        val pbr = mmToPx(PointMm(max(pbs.x, pbe.x), max(pbs.y, pbe.y)))
                        drawClippedMarqueeRect(
                            tl = ptl,
                            br = pbr,
                            fillColor = StudioAmber.copy(alpha = 0.18f),
                            strokeColor = StudioAmber,
                            strokeWidth = 2.4f,
                            dash = floatArrayOf(10f, 5f)
                        )
                    }

                    // 7d. Structure Marquee Box Preview ("تحديد الهيكل")
                    val sbs = structBoxStartMm
                    val sbe = structBoxEndMm
                    if (sbs != null && sbe != null) {
                        val stl = mmToPx(PointMm(min(sbs.x, sbe.x), min(sbs.y, sbe.y)))
                        val sbr = mmToPx(PointMm(max(sbs.x, sbe.x), max(sbs.y, sbe.y)))
                        drawClippedMarqueeRect(
                            tl = stl,
                            br = sbr,
                            fillColor = StudioCobalt.copy(alpha = 0.14f),
                            strokeColor = StudioCobalt,
                            strokeWidth = 2.6f,
                            dash = floatArrayOf(10f, 5f)
                        )
                    }

                    // 8. Measure Ruler Overlay
                    val ms = state.measureStart
                    val me = state.measureEnd
                    if (ms != null && me != null) {
                        drawMeasureOverlay(ms, me, state.arabicUi, ::mmToPx, textMeasurer)
                    }
                }

                // Live Slow Redraw Machine Status & Trim Transition HUD
                if (state.slowRedraw.active && slowFrameInfo != null) {
                    val ar = state.arabicUi
                    val activeThread = threadMap[slowFrameInfo.activeColorIndex]
                    val activeColorName = activeThread?.let { if (ar) it.nameAr else it.name }
                        ?: (if (ar) "لون ${slowFrameInfo.activeColorIndex + 1}" else "Color ${slowFrameInfo.activeColorIndex + 1}")
                    val swatchColor = Color(activeThread?.argb ?: 0xFF1D4ED8)
                    val prevThread = slowFrameInfo.prevColorIndex?.let { threadMap[it] }
                    val prevColorName = prevThread?.let { if (ar) it.nameAr else it.name }
                        ?: slowFrameInfo.prevColorIndex?.let { if (ar) "لون ${it + 1}" else "Color ${it + 1}" }

                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp, start = 12.dp, end = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            modifier = Modifier.testTag("slow_redraw_status_pill"),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            tonalElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .background(swatchColor, CircleShape)
                                )
                                Text(
                                    text = if (ar) {
                                        "الماكينة تشتغل: $activeColorName • ${slowFrameInfo.trimsExecuted} مقص"
                                    } else {
                                        "Stitching: $activeColorName • ${slowFrameInfo.trimsExecuted} trims"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (slowFrameInfo.isAtTrimTransition) {
                            val bannerText = when {
                                slowFrameInfo.isColorChange && prevColorName != null -> if (ar) {
                                    "✂ انتهاء ($prevColorName) ← أخذ مقص والانتقال إلى ($activeColorName)"
                                } else {
                                    "✂ Finished ($prevColorName) -> Trim & Switch to ($activeColorName)"
                                }
                                else -> if (ar) {
                                    "✂ الماكينة تأخذ مقص وتنتقل للجزء التالي ($activeColorName)"
                                } else {
                                    "✂ Machine Trimming Thread & Moving to Next Part ($activeColorName)"
                                }
                            }
                            Surface(
                                modifier = Modifier.testTag("slow_redraw_trim_banner"),
                                shape = RoundedCornerShape(14.dp),
                                color = StudioAmber,
                                tonalElevation = 8.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCut,
                                        contentDescription = "Trim",
                                        tint = Color(0xFF1F1600),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = bannerText,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color(0xFF1F1600)
                                    )
                                }
                            }
                        }
                    }
                } else if (state.editLocked) {
                    val ar = state.arabicUi
                    val zoomPct = (liveZoom * 100f).roundToInt()
                    Surface(
                        onClick = onToggleEditLock,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .testTag("canvas_edit_lock_pill"),
                        shape = RoundedCornerShape(20.dp),
                        color = StudioAmber.copy(alpha = 0.95f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = if (ar) "التعديل مقفول" else "Edit Locked",
                                tint = Color(0xFF1F1600),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (ar) {
                                    "قفل التعديل مفعّل • تحريك وزوم ($zoomPct%) • اضغط لفك القفل"
                                } else {
                                    "Edit Lock ON • Pan & Zoom ($zoomPct%) • Tap to Unlock"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFF1F1600)
                            )
                        }
                    }
                } else if (state.view.clearPathsMode || (state.view.autoPathDetailOnZoom && liveZoom >= 2.2f)) {
                    // Subtle zoom-clarity HUD badge when Clear Paths or Auto Deep-Zoom inspection is active
                    val ar = state.arabicUi
                    val zoomPct = (liveZoom * 100f).roundToInt()
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .testTag("zoom_clarity_badge"),
                        shape = RoundedCornerShape(20.dp),
                        color = if (state.view.clearPathsMode) {
                            StudioCobalt.copy(alpha = 0.90f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                        },
                        tonalElevation = 4.dp
                    ) {
                        Text(
                            text = if (state.view.clearPathsMode) {
                                if (ar) "مسارات وشكل واضح • $zoomPct%" else "Clear Paths Mode • $zoomPct%"
                            } else {
                                if (ar) "توضيح المسارات تلقائياً • $zoomPct%" else "Zoom Path Clarity • $zoomPct%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.view.clearPathsMode) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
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
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = if (ar) "تراجع نقطة" else "Undo point", modifier = Modifier.width(16.dp))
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
                } else if (state.activeTool == ToolMode.SELECT_PART) {
                    val ar = state.arabicUi
                    val selObj = state.selectedObject
                    val atLast = doc.startEndMode == StartEndMode.AT_LAST_STITCH
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("select_part_floating_bar"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selObj != null) {
                                Text(
                                    text = if (ar) "${selObj.stitchCount} غرزة • اسحبه للتحريك" else "${selObj.stitchCount} st • Drag to move",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                Button(
                                    onClick = onDeleteSelected,
                                    colors = ButtonDefaults.buttonColors(containerColor = StudioHoopRed),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("delete_isolated_part_btn")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.width(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (ar) "حذف الجزء" else "Delete Part", style = MaterialTheme.typography.labelMedium)
                                }
                                Spacer(Modifier.width(6.dp))
                                FilledTonalButton(
                                    onClick = onToggleKeepLastStitch,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = if (atLast) StudioSelectGreen else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (atLast) Color.White else MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("keep_last_stitch_toggle")
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.width(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (ar) "بداية=آخر غرزة" else "S=E Last", style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(Modifier.width(4.dp))
                                FilledTonalButton(
                                    onClick = onDeselectAll,
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = if (ar) "إلغاء التحديد" else "Clear", modifier = Modifier.width(16.dp))
                                }
                            } else {
                                Text(
                                    text = if (ar) "اسحب مربعاً أو اضغط على أي جزء لتحديده" else "Drag a box or tap any part to isolate",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                FilledTonalButton(
                                    onClick = onBreakApartParts,
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("break_apart_parts_btn")
                                ) {
                                    Text(if (ar) "فك الأجزاء" else "Break Parts", style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(Modifier.width(6.dp))
                                FilledTonalButton(
                                    onClick = onToggleKeepLastStitch,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = if (atLast) StudioSelectGreen else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (atLast) Color.White else MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Text(if (ar) "بداية=آخر غرزة" else "S=E Last", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                } else if (state.activeTool == ToolMode.PAN_MEASURE) {
                    val ar = state.arabicUi
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    panToolMeasureMode = false
                                    onMeasureSegment(null, null)
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (!panToolMeasureMode) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (!panToolMeasureMode) Color.White else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(if (ar) "تحريك سريع" else "Pan", style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.width(6.dp))
                            FilledTonalButton(
                                onClick = { panToolMeasureMode = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (panToolMeasureMode) StudioCobalt else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (panToolMeasureMode) Color.White else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(if (ar) "مسطرة القياس" else "Measure", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else if (state.activeTool == ToolMode.SET_MACHINE_START) {
                    val ar = state.arabicUi
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("set_machine_start_floating_bar"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (ar) "اضغط على الموضع في الرسمة لبدء الماكينة منه" else "Tap design location where machine should start",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioSelectGreen,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                            FilledTonalButton(
                                onClick = onCancelDraft,
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(if (ar) "إلغاء" else "Cancel", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else if (state.activeTool == ToolMode.ADD_TRIM || state.activeTool == ToolMode.REMOVE_TRIM) {
                    val ar = state.arabicUi
                    val isAdd = state.activeTool == ToolMode.ADD_TRIM
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("trim_tool_floating_bar"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isAdd) Icons.Default.ContentCut else Icons.Default.Delete,
                                contentDescription = null,
                                tint = if (isAdd) StudioAmber else StudioHoopRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAdd) {
                                    if (ar) "اضغط على أي مكان بالرسمة لإضافة مقص (✂)" else "Tap design location to add TRIM (✂)"
                                } else {
                                    if (ar) "اضغط على أي علامة مقص (✂) لحذفها" else "Tap any TRIM marker (✂) to remove it"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isAdd) StudioAmber else StudioHoopRed,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                            FilledTonalButton(
                                onClick = onCancelDraft,
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(if (ar) "إنهاء" else "Done", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else if (state.activeTool == ToolMode.MANUAL_CONTOUR && state.manualContourPoints.isNotEmpty() && !state.slowRedraw.active) {
                    val ar = state.arabicUi
                    val ptsCount = state.manualContourPoints.size
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .widthIn(max = 520.dp)
                            .testTag("manual_contour_draft_bar"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (ar) {
                                    "$ptsCount نقاط • اسحب بإصبعك أو اضغط لإغلاق الكونتور"
                                } else {
                                    "$ptsCount pts • Tap start or Close Contour"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF38BDF8)
                            )
                            FilledTonalButton(
                                onClick = onUndoManualContourPoint,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("manual_contour_undo_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = if (ar) "تراجع نقطة" else "Undo point",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            FilledTonalButton(
                                onClick = onClearManualContourDraft,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("manual_contour_clear_btn")
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = if (ar) "مسح المسار" else "Clear contour",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Button(
                                onClick = { onFinishManualContour(null, false) },
                                enabled = ptsCount >= 3,
                                colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("finish_manual_contour_btn")
                            ) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = if (ar) "تطبيق الكونتور" else "Close Contour",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "تحديد فقط" else "Select Contour", style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = onApplyTopChenilleChainContourStart,
                                enabled = ptsCount >= 3,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("draft_contour_chain_start_btn")
                            ) {
                                Text(if (ar) "شنيط من فوق 3مم" else "Top 3mm Chain", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else if (state.activeInnerSelection != null && !state.slowRedraw.active) {
                    val ar = state.arabicUi
                    val inner = state.activeInnerSelection
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .widthIn(max = 560.dp)
                            .testTag("auto_inner_floating_bar"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 8.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CropFree,
                                    contentDescription = null,
                                    tint = Color(0xFF22D3EE),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (inner.isManualContour) {
                                        if (ar) "كونتور يدوي: ${inner.selectedStitchCount} غرزة"
                                        else "Manual Contour: ${inner.selectedStitchCount} st"
                                    } else if (ar) {
                                        if (inner.customInsetMm == null) {
                                            "محيط حواف الرسمة: ${inner.selectedStitchCount} غرزة"
                                        } else {
                                            "تحديد داخلي: ${inner.selectedStitchCount} غرزة (-${LocaleNumberUtils.formatDecimal(inner.insetMm, 1)} مم)"
                                        }
                                    } else {
                                        if (inner.customInsetMm == null) {
                                            "Edge Contour: ${inner.selectedStitchCount} st"
                                        } else {
                                            "Auto Inner: ${inner.selectedStitchCount} st (-${LocaleNumberUtils.formatDecimal(inner.insetMm, 1)} mm)"
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF38BDF8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = onDismissInnerSelection,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(28.dp)
                                        .testTag("dismiss_inner_selection_btn")
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = if (ar) "إغلاق التحديد" else "Dismiss selection",
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = onApplyTopChenilleChainContourStart,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("contour_top_chain_start_btn")
                                ) {
                                    Text(
                                        if (ar) "شنيط من فوق (3مم)" else "Top Chain (3mm)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                }

                                FilledTonalButton(
                                    onClick = onToggleContourConnectWithoutTrim,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = if (state.contourConnectWithoutTrim) Color(0xFF0F766E) else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (state.contourConnectWithoutTrim) Color.White else MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("contour_connect_no_trim_btn")
                                ) {
                                    Text(
                                        text = if (ar) {
                                            if (state.contourConnectWithoutTrim) "✓ توصيل بدون مقص" else "مقص عند التبديل"
                                        } else {
                                            if (state.contourConnectWithoutTrim) "✓ No-Trim Link" else "Color Trim"
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }

                                FilledTonalButton(
                                    onClick = onRemoveAllExcessTrimsAndConnect,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .testTag("contour_remove_all_trims_btn")
                                ) {
                                    Text(if (ar) "إلغاء كل المقصات" else "Strip All Trims", style = MaterialTheme.typography.labelSmall)
                                }

                                if (inner.isManualContour) {
                                    FilledTonalButton(
                                        onClick = onStartNewManualContour,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("redraw_manual_contour_btn")
                                    ) {
                                        Text(if (ar) "رسم جديد" else "Redraw", style = MaterialTheme.typography.labelSmall)
                                    }

                                    Button(
                                        onClick = onIsolateAsOutline,
                                        enabled = inner.selectedStitchCount > 0,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioCobalt),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("isolate_inner_part_btn")
                                    ) {
                                        Text(if (ar) "نزع وعزل للتعديل" else "Extract & Isolate", style = MaterialTheme.typography.labelSmall)
                                    }

                                    Button(
                                        onClick = { onConvertContourToBorder(false) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("contour_to_border_btn")
                                    ) {
                                        Text(if (ar) "برواز سلسلة" else "Chain Border", style = MaterialTheme.typography.labelSmall)
                                    }

                                    Button(
                                        onClick = { onConvertContourToBorder(true) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7490)),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("contour_to_satin_border_btn")
                                    ) {
                                        Text(if (ar) "برواز موس" else "Moss Border", style = MaterialTheme.typography.labelSmall)
                                    }

                                    Button(
                                        onClick = onConvertContourToFill,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("contour_to_fill_btn")
                                    ) {
                                        Text(if (ar) "تعبئة موس" else "Moss Fill", style = MaterialTheme.typography.labelSmall)
                                    }

                                    Button(
                                        onClick = onDeleteInnerStitches,
                                        enabled = inner.selectedStitchCount > 0,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioHoopRed),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("delete_inner_stitches_btn")
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (ar) "حذف" else "Delete", style = MaterialTheme.typography.labelSmall)
                                    }
                                } else {
                                    val insetPresets: List<Pair<String, Float?>> = listOf(
                                        (if (ar) "محيط الحواف" else "Edge Contour") to null,
                                        "2mm" to 2.0f,
                                        "4mm" to 4.0f,
                                        "6mm" to 6.0f,
                                        "10mm" to 10.0f
                                    )
                                    for ((label, valMm) in insetPresets) {
                                        val selectedChip = state.autoInnerInsetMm == valMm
                                        FilledTonalButton(
                                            onClick = { onSetAutoInnerInsetMm(valMm) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = if (selectedChip) Color(0xFF0891B2) else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = if (selectedChip) Color.White else MaterialTheme.colorScheme.onSurface
                                            ),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Text(label, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }

                                    Button(
                                        onClick = { onConvertContourToBorder(false) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("contour_to_border_btn")
                                    ) {
                                        Text(if (ar) "برواز شنيط" else "Chenille Border", style = MaterialTheme.typography.labelSmall)
                                    }

                                    Button(
                                        onClick = onIsolateAsOutline,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioCobalt),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("isolate_inner_part_btn")
                                    ) {
                                        Text(if (ar) "نزع وعزل التحديد" else "Extract Outline", style = MaterialTheme.typography.labelSmall)
                                    }

                                    Button(
                                        onClick = onDeleteInnerStitches,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = StudioHoopRed),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("delete_inner_stitches_btn")
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (ar) "حذف" else "Delete", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                } else if (state.activeTool == ToolMode.EXTRACT_OUTLINE && !state.slowRedraw.active) {
                    val ar = state.arabicUi
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("extract_outline_hint_bar"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (ar) {
                                    "اضغط على التحديد أو البرواز في الرسمة لنزعه وعزله كعنصر مستقل"
                                } else {
                                    "Tap an outline or border in the design to extract and isolate it"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF38BDF8)
                            )
                            FilledTonalButton(
                                onClick = onCancelDraft,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text(if (ar) "إلغاء" else "Cancel", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else if (state.activeTool == ToolMode.MANUAL_CONTOUR && !state.slowRedraw.active) {
                    val ar = state.arabicUi
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("manual_contour_hint_bar"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 6.dp
                    ) {
                        Text(
                            text = if (ar) {
                                "مرّر إصبعك أو اضغط نقاطاً لرسم الكونتور يدوياً"
                            } else {
                                "Trace with finger or tap points to draw manual contour"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF38BDF8),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                } else if (state.activeTool == ToolMode.SELECT_STRUCTURE) {
                    val ar = state.arabicUi
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("select_structure_floating_bar"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (ar) "حدد الهيكل الخارجي (ضغط أو سحب إطار) للتحديد الداخلي التلقائي" else "Tap or drag outer structure frame for auto inner selection",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onSelectWholeStructureAutoInner,
                                colors = ButtonDefaults.buttonColors(containerColor = StudioSelectGreen),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("select_whole_structure_btn")
                            ) {
                                Text(if (ar) "تحديد كامل الهيكل" else "Select Full Structure", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else if (
                    state.activeTool == ToolMode.SELECT &&
                    !state.slowRedraw.active &&
                    state.draftPoints.isEmpty() &&
                    state.draftColumnPairs.isEmpty() &&
                    state.selectedObject?.groupId == "extracted_outline"
                ) {
                    val ar = state.arabicUi
                    val extObj = state.selectedObject!!
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("extracted_outline_floating_bar"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                        tonalElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(modifier = Modifier.padding(end = 4.dp)) {
                                Text(
                                    text = if (ar) "تحديد منزوع • ${extObj.stitchCount} غرزة" else "Extracted • ${extObj.stitchCount} st",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF38BDF8)
                                )
                                Text(
                                    text = if (ar) "اختر نقطة البداية أو احذف التحديد" else "Set path start or delete outline",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = onSetExtractedStartFromTop,
                                enabled = !extObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = StudioCobalt),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("extracted_start_top_btn")
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "بداية من الأعلى" else "Start Top", style = MaterialTheme.typography.labelSmall)
                            }

                            Button(
                                onClick = onSetExtractedStartFromBottom,
                                enabled = !extObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0891B2)),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("extracted_start_bottom_btn")
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "بداية من الأسفل" else "Start Bottom", style = MaterialTheme.typography.labelSmall)
                            }

                            FilledTonalButton(
                                onClick = onReverseExtractedPath,
                                enabled = !extObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("extracted_reverse_path_btn")
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "عكس المسار" else "Reverse", style = MaterialTheme.typography.labelSmall)
                            }

                            Button(
                                onClick = onDeleteExtractedPermanently,
                                enabled = !extObj.locked && !state.editLocked,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = StudioHoopRed),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("extracted_delete_permanent_btn")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "حذف نهائي" else "Delete", style = MaterialTheme.typography.labelSmall)
                            }

                            IconButton(
                                onClick = onDeselectAll,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("extracted_bar_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (ar) "إغلاق" else "Close",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else if (
                    state.activeTool == ToolMode.SELECT &&
                    !state.editLocked &&
                    !state.slowRedraw.active &&
                    state.selectedObject == null &&
                    state.activeInnerSelection == null &&
                    state.draftPoints.isEmpty() &&
                    state.draftColumnPairs.isEmpty() &&
                    doc.objects.isNotEmpty()
                ) {
                    val ar = state.arabicUi
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .testTag("select_quick_resize_floating_bar"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onSelectAll,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("canvas_select_all_handles_btn")
                            ) {
                                Icon(Icons.Default.SelectAll, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "تحديد الكل للتحجيم" else "Select All Handles", style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = onOpenResizeDialog,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = StudioCobalt),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("canvas_open_resize_btn")
                            ) {
                                Icon(Icons.Default.AspectRatio, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (ar) "تصغير / تكبير الحجم" else "Resize Design", style = MaterialTheme.typography.labelSmall)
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
    originX: Float,
    originY: Float,
    mmToPx: (PointMm) -> Offset
) {
    val isDark = fabric == CanvasFabric.NAVY_DENIM || fabric == CanvasFabric.BLACK_TWILL
    val gridColor = if (isDark) Color.White else Color(0xFF64748B)

    if (showGrid && pxPerMm.isFinite() && pxPerMm > 0.01f && size.width > 1f && size.height > 1f) {
        val majorPath = Path()
        val axisPath = Path()
        var stepMm = when {
            pxPerMm < 0.25f -> 100
            pxPerMm < 0.7f -> 50
            pxPerMm < 1.5f -> 20
            pxPerMm > 14f -> 5
            else -> 10
        }
        val minVisX = floor((-originX / pxPerMm) / stepMm.toFloat()).toInt() * stepMm
        val maxVisX = ceil(((size.width - originX) / pxPerMm) / stepMm.toFloat()).toInt() * stepMm
        val minVisY = floor((-originY / pxPerMm) / stepMm.toFloat()).toInt() * stepMm
        val maxVisY = ceil(((size.height - originY) / pxPerMm) / stepMm.toFloat()).toInt() * stepMm
        val maxSpan = max(maxVisX - minVisX, maxVisY - minVisY)
        while (maxSpan / stepMm > 60) {
            stepMm *= 2
        }

        val yTopPx = 0f
        val yBotPx = size.height
        val xLeftPx = 0f
        val xRightPx = size.width

        var xCount = 0
        var mmX = (minVisX / stepMm) * stepMm
        while (mmX <= maxVisX && xCount < 65) {
            val sx = originX + mmX * pxPerMm
            if (sx in -2f..(size.width + 2f)) {
                val target = if (mmX == 0) axisPath else majorPath
                target.moveTo(sx, yTopPx)
                target.lineTo(sx, yBotPx)
            }
            mmX += stepMm
            xCount++
        }
        var yCount = 0
        var mmY = (minVisY / stepMm) * stepMm
        while (mmY <= maxVisY && yCount < 65) {
            val sy = originY + mmY * pxPerMm
            if (sy in -2f..(size.height + 2f)) {
                val target = if (mmY == 0) axisPath else majorPath
                target.moveTo(xLeftPx, sy)
                target.lineTo(xRightPx, sy)
            }
            mmY += stepMm
            yCount++
        }

        drawPath(majorPath, gridColor.copy(alpha = fabric.gridAlpha * 0.45f), style = Stroke(width = 0.8f))
        drawPath(axisPath, gridColor.copy(alpha = fabric.gridAlpha * 1.3f), style = Stroke(width = 1.5f))
    }
}

private fun DrawScope.drawClippedMarqueeRect(
    tl: Offset,
    br: Offset,
    fillColor: Color,
    strokeColor: Color,
    strokeWidth: Float,
    dash: FloatArray
) {
    val left = max(tl.x, -24f)
    val top = max(tl.y, -24f)
    val right = min(br.x, size.width + 24f)
    val bottom = min(br.y, size.height + 24f)
    if (right <= left || bottom <= top) return
    val rectSize = Size(right - left, bottom - top)
    drawRect(
        color = fillColor,
        topLeft = Offset(left, top),
        size = rectSize
    )
    drawRect(
        color = strokeColor,
        topLeft = Offset(left, top),
        size = rectSize,
        style = Stroke(width = strokeWidth, pathEffect = PathEffect.dashPathEffect(dash))
    )
}

private fun DrawScope.drawBackdrop(
    bitmap: Bitmap,
    opacity: Float,
    hoop: HoopSpec,
    mmToPx: (PointMm) -> Offset
) {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
    val tl = mmToPx(PointMm(-hoop.widthMm * 0.42f, -hoop.heightMm * 0.42f))
    val br = mmToPx(PointMm(hoop.widthMm * 0.42f, hoop.heightMm * 0.42f))
    val totalW = br.x - tl.x
    val totalH = br.y - tl.y
    if (!totalW.isFinite() || !totalH.isFinite() || totalW < 1f || totalH < 1f) return

    val visLeft = max(tl.x, 0f)
    val visTop = max(tl.y, 0f)
    val visRight = min(br.x, size.width)
    val visBottom = min(br.y, size.height)
    if (visRight <= visLeft || visBottom <= visTop) return

    val u0 = ((visLeft - tl.x) / totalW).coerceIn(0f, 1f)
    val v0 = ((visTop - tl.y) / totalH).coerceIn(0f, 1f)
    val u1 = ((visRight - tl.x) / totalW).coerceIn(0f, 1f)
    val v1 = ((visBottom - tl.y) / totalH).coerceIn(0f, 1f)

    val srcX = floor(u0 * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
    val srcY = floor(v0 * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
    val srcRight = ceil(u1 * bitmap.width).toInt().coerceIn(srcX + 1, bitmap.width)
    val srcBottom = ceil(v1 * bitmap.height).toInt().coerceIn(srcY + 1, bitmap.height)

    val dstLeft = tl.x + (srcX.toFloat() / bitmap.width) * totalW
    val dstTop = tl.y + (srcY.toFloat() / bitmap.height) * totalH
    val dstRight = tl.x + (srcRight.toFloat() / bitmap.width) * totalW
    val dstBottom = tl.y + (srcBottom.toFloat() / bitmap.height) * totalH

    drawImage(
        image = bitmap.asImageBitmap(),
        srcOffset = IntOffset(srcX, srcY),
        srcSize = IntSize((srcRight - srcX).coerceAtLeast(1), (srcBottom - srcY).coerceAtLeast(1)),
        dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
        dstSize = IntSize((dstRight - dstLeft).roundToInt().coerceAtLeast(1), (dstBottom - dstTop).roundToInt().coerceAtLeast(1)),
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
    val rimPad = (5f * pxPerMm).coerceAtMost(40f)

    // Skip off-screen or completely zoomed-inside hoops so Skia never tessellates huge dashed hoops
    if (br.x + rimPad < -24f || tl.x - rimPad > size.width + 24f ||
        br.y + rimPad < -24f || tl.y - rimPad > size.height + 24f
    ) return
    if (tl.x < -24f && br.x > size.width + 24f && tl.y < -24f && br.y > size.height + 24f) return

    val useDash = w <= 2800f && h <= 2800f
    val innerStroke = if (useDash) {
        Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
    } else {
        Stroke(width = 1.5f)
    }

    if (hoop.isRound) {
        if (w <= 3200f && h <= 3200f) {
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
                style = innerStroke
            )
        }
    } else {
        if (w <= 3200f && h <= 3200f) {
            val outerCorner = (14f * pxPerMm).coerceAtMost(min(w, h) * 0.25f)
            val innerCorner = (10f * pxPerMm).coerceAtMost(min(w, h) * 0.22f)
            drawRoundRect(
                color = Color(0xFF475569).copy(alpha = 0.7f),
                topLeft = Offset(tl.x - rimPad, tl.y - rimPad),
                size = Size(w + rimPad * 2, h + rimPad * 2),
                cornerRadius = CornerRadius(outerCorner, outerCorner),
                style = Stroke(width = 4f)
            )
            drawRoundRect(
                color = StudioHoopRed.copy(alpha = 0.75f),
                topLeft = tl,
                size = Size(w, h),
                cornerRadius = CornerRadius(innerCorner, innerCorner),
                style = innerStroke
            )
        }
    }
}

private fun clipSegmentToRectMm(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    minX: Float,
    maxX: Float,
    minY: Float,
    maxY: Float
): FloatArray? {
    var t0 = 0f
    var t1 = 1f
    val dx = x1 - x0
    val dy = y1 - y0
    val p = floatArrayOf(-dx, dx, -dy, dy)
    val q = floatArrayOf(x0 - minX, maxX - x0, y0 - minY, maxY - y0)
    for (i in 0..3) {
        if (abs(p[i]) < 1e-6f) {
            if (q[i] < 0f) return null
        } else {
            val t = q[i] / p[i]
            if (p[i] < 0f) {
                if (t > t1) return null
                if (t > t0) t0 = t
            } else {
                if (t < t0) return null
                if (t < t1) t1 = t
            }
        }
    }
    return floatArrayOf(x0 + t0 * dx, y0 + t0 * dy, x0 + t1 * dx, y0 + t1 * dy)
}

private fun DrawScope.drawEmbroideryObjectCached(
    obj: EmbroideryObject,
    paths: StitchRenderPaths?,
    color: Color,
    trueView: Boolean,
    fastGesture: Boolean,
    bypassScreenClipping: Boolean = false,
    fabricIsDark: Boolean,
    showNeedlePoints: Boolean,
    showConnectors: Boolean,
    showOutlines: Boolean,
    zoomClarity: Boolean = false,
    liveZoom: Float = 1.0f,
    showDirectionArrows: Boolean = false,
    objectOrderNumber: Int? = null,
    textMeasurer: TextMeasurer? = null,
    pxPerMm: Float,
    originX: Float,
    originY: Float,
    mmToPx: (PointMm) -> Offset,
    maxStitchCount: Int = Int.MAX_VALUE
) {
    if (!pxPerMm.isFinite() || pxPerMm <= 0.01f) return
    val padPx = 32f
    val minVisMmX = (-padPx - originX) / pxPerMm
    val maxVisMmX = (size.width + padPx - originX) / pxPerMm
    val minVisMmY = (-padPx - originY) / pxPerMm
    val maxVisMmY = (size.height + padPx - originY) / pxPerMm

    // Object-level viewport frustum culling: skip off-screen objects in O(1)
    val objBounds = paths?.bounds ?: StitchEngine.boundsOfObject(obj)
    val padBoundMm = (12f / pxPerMm).coerceAtLeast(1.5f)
    if (!bypassScreenClipping && (
            objBounds.right + padBoundMm < minVisMmX ||
            objBounds.left - padBoundMm > maxVisMmX ||
            objBounds.bottom + padBoundMm < minVisMmY ||
            objBounds.top - padBoundMm > maxVisMmY
        )
    ) {
        return
    }

    val stitches = obj.cachedStitches
    val stitchLimit = min(stitches.size, maxStitchCount)
    if (stitchLimit >= 2) {
        val isChenille = obj.params.stitchType == StitchType.CHENILLE_MOSS || obj.params.stitchType == StitchType.CHENILLE_CHAIN
        val baseThreadMm = when (obj.params.stitchType) {
            StitchType.CHENILLE_MOSS -> 0.68f
            StitchType.CHENILLE_CHAIN -> 0.56f
            else -> 0.38f
        }
        val threadMm = if (zoomClarity) {
            (if (isChenille) 0.34f else 0.22f).coerceIn(1.25f / pxPerMm, 4.5f / pxPerMm)
        } else {
            baseThreadMm.coerceIn(1.35f / pxPerMm, 7.5f / pxPerMm)
        }
        val threadLuma = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
        val needsContrastHalo = (!fabricIsDark && threadLuma > 0.78f) || (fabricIsDark && threadLuma < 0.22f)

        // When zoomed in deeply or pxPerMm >= 6.5f, build strictly viewport-clipped screen-space Paths
        // so Skia/HWUI never receives unclipped 20,000-vertex scaled paths or sub-pixel DashPathEffects.
        val useScreenClippedZoom = !bypassScreenClipping && (liveZoom >= 2.0f || pxPerMm >= 6.5f)
        if (useScreenClippedZoom || paths == null) {
            val clippedStitchPath = Path()
            val clippedJumps = if (showConnectors) ArrayList<Pair<Offset, Offset>>(64) else null
            var lastEndX = Float.NaN
            var lastEndY = Float.NaN
            for (i in 0 until stitchLimit - 1) {
                val a = stitches[i]
                val b = stitches[i + 1]
                val segMinX = min(a.x, b.x)
                val segMaxX = max(a.x, b.x)
                val segMinY = min(a.y, b.y)
                val segMaxY = max(a.y, b.y)
                if (segMaxX < minVisMmX || segMinX > maxVisMmX || segMaxY < minVisMmY || segMinY > maxVisMmY) {
                    lastEndX = Float.NaN
                    continue
                }
                val clipped = clipSegmentToRectMm(a.x, a.y, b.x, b.y, minVisMmX, maxVisMmX, minVisMmY, maxVisMmY)
                    ?: continue
                val sx0 = originX + clipped[0] * pxPerMm
                val sy0 = originY + clipped[1] * pxPerMm
                val sx1 = originX + clipped[2] * pxPerMm
                val sy1 = originY + clipped[3] * pxPerMm

                val isExplicitJump = b.kind == StitchKind.JUMP || b.kind == StitchKind.TRIM
                val segDist = hypot(b.x - a.x, b.y - a.y)
                if (isExplicitJump || segDist > 8.0f) {
                    if (clippedJumps != null && clippedJumps.size < 250) {
                        clippedJumps.add(Offset(sx0, sy0) to Offset(sx1, sy1))
                    }
                    lastEndX = Float.NaN
                } else {
                    if (!lastEndX.isFinite() || abs(sx0 - lastEndX) > 0.25f || abs(sy0 - lastEndY) > 0.25f) {
                        clippedStitchPath.moveTo(sx0, sy0)
                    }
                    clippedStitchPath.lineTo(sx1, sy1)
                    lastEndX = sx1
                    lastEndY = sy1
                }
            }

            if (clippedJumps != null && clippedJumps.isNotEmpty()) {
                val jumpDash = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
                val jumpColor = Color(0xFF06B6D4).copy(alpha = if (zoomClarity) 0.85f else 0.65f)
                val jumpWidth = if (zoomClarity) 1.6f else 1.2f
                for ((p0, p1) in clippedJumps) {
                    drawLine(
                        color = jumpColor,
                        start = p0,
                        end = p1,
                        strokeWidth = jumpWidth,
                        pathEffect = jumpDash
                    )
                }
            }

            val threadPx = (threadMm * pxPerMm).coerceIn(1.3f, 8.0f)
            if (trueView) {
                val shadowColor = Color.Black.copy(alpha = 0.26f)
                val highlightColor = lerp(color, Color.White, 0.40f).copy(alpha = 0.50f)
                if (!fastGesture && !(zoomClarity && liveZoom >= 3.2f)) {
                    withTransform({ translate(0.8f, 1.0f) }) {
                        drawPath(
                            path = clippedStitchPath,
                            color = shadowColor,
                            style = Stroke(width = threadPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
                if (needsContrastHalo) {
                    drawPath(
                        path = clippedStitchPath,
                        color = if (fabricIsDark) Color.White.copy(alpha = 0.45f) else Color(0xFF475569).copy(alpha = 0.55f),
                        style = Stroke(width = threadPx + 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                drawPath(
                    path = clippedStitchPath,
                    color = color,
                    style = Stroke(width = threadPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                if (!fastGesture && threadPx >= 2.1f && !needsContrastHalo && !(zoomClarity && liveZoom >= 3.2f)) {
                    drawPath(
                        path = clippedStitchPath,
                        color = highlightColor,
                        style = Stroke(width = (threadPx * 0.34f).coerceAtLeast(0.75f), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            } else {
                if (needsContrastHalo || zoomClarity) {
                    val haloColor = if (fabricIsDark) {
                        Color.Black.copy(alpha = 0.50f)
                    } else if (needsContrastHalo) {
                        Color(0xFF475569).copy(alpha = 0.60f)
                    } else {
                        Color.White.copy(alpha = 0.55f)
                    }
                    drawPath(
                        path = clippedStitchPath,
                        color = haloColor,
                        style = Stroke(width = if (zoomClarity) 3.0f else 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                drawPath(
                    path = clippedStitchPath,
                    color = color,
                    style = Stroke(width = if (zoomClarity) 1.75f else 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        } else {
            val activePath = if ((fastGesture || (pxPerMm < 1.9f && !zoomClarity)) && paths.totalCount > 1200) {
                paths.lodStitchPath
            } else {
                paths.stitchPath
            }

            if (showConnectors) {
                val jumpDashPx = (6f / pxPerMm).coerceAtLeast(1.6f)
                val jumpGapPx = (5f / pxPerMm).coerceAtLeast(1.3f)
                withTransform({
                    translate(originX, originY)
                    scale(pxPerMm, pxPerMm, Offset.Zero)
                }) {
                    drawPath(
                        path = paths.jumpPath,
                        color = Color(0xFF06B6D4).copy(alpha = if (zoomClarity) 0.85f else 0.65f),
                        style = Stroke(
                            width = (if (zoomClarity) 1.5f else 1.1f) / pxPerMm,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(jumpDashPx, jumpGapPx))
                        )
                    )
                }
            }

            if (trueView) {
                val shadowColor = Color.Black.copy(alpha = 0.26f)
                val highlightColor = lerp(color, Color.White, 0.40f).copy(alpha = 0.50f)
                if (!fastGesture) {
                    withTransform({
                        translate(originX + 0.8f, originY + 1.0f)
                        scale(pxPerMm, pxPerMm, Offset.Zero)
                    }) {
                        drawPath(
                            path = activePath,
                            color = shadowColor,
                            style = Stroke(width = threadMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
                withTransform({
                    translate(originX, originY)
                    scale(pxPerMm, pxPerMm, Offset.Zero)
                }) {
                    if (needsContrastHalo) {
                        drawPath(
                            path = activePath,
                            color = if (fabricIsDark) Color.White.copy(alpha = 0.45f) else Color(0xFF475569).copy(alpha = 0.55f),
                            style = Stroke(width = threadMm + 1.3f / pxPerMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    drawPath(
                        path = activePath,
                        color = color,
                        style = Stroke(width = threadMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    if (!fastGesture && threadMm * pxPerMm >= 2.1f && !needsContrastHalo) {
                        drawPath(
                            path = activePath,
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
                    if (needsContrastHalo || zoomClarity) {
                        val haloColor = if (fabricIsDark) {
                            Color.Black.copy(alpha = 0.50f)
                        } else if (needsContrastHalo) {
                            Color(0xFF475569).copy(alpha = 0.60f)
                        } else {
                            Color.White.copy(alpha = 0.55f)
                        }
                        drawPath(
                            path = activePath,
                            color = haloColor,
                            style = Stroke(width = (if (zoomClarity) 3.0f else 2.4f) / pxPerMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    drawPath(
                        path = activePath,
                        color = color,
                        style = Stroke(width = (if (zoomClarity) 1.75f else 1.4f) / pxPerMm, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }

        if (showDirectionArrows) {
            drawPathDirectionArrows(
                stitches = stitches,
                maxCount = stitchLimit,
                color = color,
                fabricIsDark = fabricIsDark,
                minVisMmX = minVisMmX,
                maxVisMmX = maxVisMmX,
                minVisMmY = minVisMmY,
                maxVisMmY = maxVisMmY,
                mmToPx = mmToPx
            )
        }

        if (showNeedlePoints) {
            val outerDia = if (liveZoom >= 5f) 4.8f else 3.6f
            val innerDia = if (liveZoom >= 5f) 2.5f else 1.9f
            val visiblePts = ArrayList<Offset>(256)
            for (idx in 0 until stitchLimit) {
                val s = stitches[idx]
                if (s.x < minVisMmX || s.x > maxVisMmX || s.y < minVisMmY || s.y > maxVisMmY) continue
                visiblePts.add(Offset(originX + s.x * pxPerMm, originY + s.y * pxPerMm))
            }
            if (visiblePts.isNotEmpty()) {
                val maxDots = 700
                val ptsToDraw = if (visiblePts.size > maxDots) {
                    val step = (visiblePts.size / maxDots).coerceAtLeast(2)
                    visiblePts.filterIndexed { i, _ -> i % step == 0 }
                } else {
                    visiblePts
                }
                drawPoints(
                    points = ptsToDraw,
                    pointMode = PointMode.Points,
                    color = Color.Black,
                    strokeWidth = outerDia,
                    cap = StrokeCap.Round
                )
                drawPoints(
                    points = ptsToDraw,
                    pointMode = PointMode.Points,
                    color = Color.White,
                    strokeWidth = innerDia,
                    cap = StrokeCap.Round
                )
            }
        }

        if (objectOrderNumber != null && textMeasurer != null) {
            val firstNormal = stitches.firstOrNull { it.kind == StitchKind.NORMAL }
            if (firstNormal != null &&
                firstNormal.x in minVisMmX..maxVisMmX &&
                firstNormal.y in minVisMmY..maxVisMmY
            ) {
                val p = mmToPx(PointMm(firstNormal.x, firstNormal.y))
                drawRoundRect(
                    color = Color(0xFF0F172A).copy(alpha = 0.85f),
                    topLeft = Offset(p.x + 4f, p.y - 16f),
                    size = Size(24f, 14f),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                drawTextSafe(
                    textMeasurer = textMeasurer,
                    text = "#$objectOrderNumber",
                    topLeft = Offset(p.x + 6f, p.y - 15f),
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 8.5.sp,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                )
            }
        }
    }

    if (showOutlines || !trueView) {
        val outlineColor = if (zoomClarity) {
            lerp(color, if (fabricIsDark) Color.White else Color.Black, 0.32f).copy(alpha = 0.92f)
        } else {
            color.copy(alpha = 0.75f)
        }
        val outlineWidth = if (zoomClarity) 1.7f else 1.2f
        fun drawClippedOutlinePts(pts: List<PointMm>, closed: Boolean) {
            if (pts.size < 2) return
            val path = Path()
            val count = if (closed) pts.size else pts.size - 1
            for (i in 0 until count) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                val clipped = clipSegmentToRectMm(a.x, a.y, b.x, b.y, minVisMmX, maxVisMmX, minVisMmY, maxVisMmY)
                    ?: continue
                path.moveTo(originX + clipped[0] * pxPerMm, originY + clipped[1] * pxPerMm)
                path.lineTo(originX + clipped[2] * pxPerMm, originY + clipped[3] * pxPerMm)
            }
            drawPath(path, outlineColor, style = Stroke(width = outlineWidth))
        }
        when (val g = obj.geometry) {
            is ObjectGeometry.ClosedShape -> drawClippedOutlinePts(g.points, closed = true)
            is ObjectGeometry.OpenShape -> drawClippedOutlinePts(g.points, closed = false)
            is ObjectGeometry.ColumnPairs -> {
                drawClippedOutlinePts(g.railA, closed = false)
                drawClippedOutlinePts(g.railB, closed = false)
            }
            else -> Unit
        }
    }
}

private fun DrawScope.drawPathDirectionArrows(
    stitches: List<StitchPoint>,
    maxCount: Int,
    color: Color,
    fabricIsDark: Boolean,
    minVisMmX: Float,
    maxVisMmX: Float,
    minVisMmY: Float,
    maxVisMmY: Float,
    mmToPx: (PointMm) -> Offset
) {
    val limit = min(stitches.size, maxCount)
    if (limit < 4) return
    val visibleIndices = ArrayList<Int>(24)
    for (i in 0 until limit - 1) {
        val a = stitches[i]
        val b = stitches[i + 1]
        if (b.kind == StitchKind.JUMP || b.kind == StitchKind.TRIM) continue
        if (a.x !in minVisMmX..maxVisMmX || a.y !in minVisMmY..maxVisMmY) continue
        if (hypot(b.x - a.x, b.y - a.y) < 1.1f) continue
        visibleIndices.add(i)
    }
    if (visibleIndices.isEmpty()) return

    val maxArrows = 14
    val step = max(1, visibleIndices.size / maxArrows)
    val arrowBg = if (fabricIsDark) Color.Black.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.88f)
    val arrowTip = lerp(color, if (fabricIsDark) Color.White else Color.Black, 0.38f)

    var k = 0
    while (k < visibleIndices.size) {
        val idx = visibleIndices[k]
        val a = stitches[idx]
        val b = stitches[idx + 1]
        val pa = mmToPx(PointMm(a.x, a.y))
        val pb = mmToPx(PointMm(b.x, b.y))
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val lenPx = hypot(dx, dy)
        if (lenPx >= 10f) {
            val ux = dx / lenPx
            val uy = dy / lenPx
            val nx = -uy
            val ny = ux
            val mx = (pa.x + pb.x) * 0.5f
            val my = (pa.y + pb.y) * 0.5f
            val tip = Offset(mx + ux * 5.0f, my + uy * 5.0f)
            val leftWing = Offset(mx - ux * 3.5f + nx * 4.0f, my - uy * 3.5f + ny * 4.0f)
            val rightWing = Offset(mx - ux * 3.5f - nx * 4.0f, my - uy * 3.5f - ny * 4.0f)
            drawLine(arrowBg, leftWing, tip, strokeWidth = 3.2f, cap = StrokeCap.Round)
            drawLine(arrowBg, rightWing, tip, strokeWidth = 3.2f, cap = StrokeCap.Round)
            drawLine(arrowTip, leftWing, tip, strokeWidth = 1.7f, cap = StrokeCap.Round)
            drawLine(arrowTip, rightWing, tip, strokeWidth = 1.7f, cap = StrokeCap.Round)
        }
        k += step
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
    val visMinX = -40f
    val visMaxX = size.width + 40f
    val visMinY = -40f
    val visMaxY = size.height + 40f
    val jumpDash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))

    for (i in 0 until stitches.size - 1) {
        val a = stitches[i]
        val b = stitches[i + 1]
        val rawPa = mmToPx(PointMm(a.x, a.y))
        val rawPb = mmToPx(PointMm(b.x, b.y))
        val clipped = clipSegmentToRectMm(rawPa.x, rawPa.y, rawPb.x, rawPb.y, visMinX, visMaxX, visMinY, visMaxY)
            ?: continue
        val pa = Offset(clipped[0], clipped[1])
        val pb = Offset(clipped[2], clipped[3])

        if (b.kind == StitchKind.JUMP || b.kind == StitchKind.TRIM) {
            if (showConnectors) {
                drawLine(
                    color = Color(0xFF06B6D4).copy(alpha = 0.65f),
                    start = pa,
                    end = pb,
                    strokeWidth = 1.1f,
                    pathEffect = jumpDash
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

        if (showNeedlePoints && rawPa.x in visMinX..visMaxX && rawPa.y in visMinY..visMaxY) {
            drawCircle(color = Color.Black, radius = 1.8f, center = rawPa)
            drawCircle(color = Color.White, radius = 1.0f, center = rawPa)
        }
    }
}

private data class SlowRedrawFrameInfo(
    val activeColorIndex: Int,
    val prevColorIndex: Int?,
    val isAtTrimTransition: Boolean,
    val isColorChange: Boolean,
    val trimsExecuted: Int
)

private fun computeSlowRedrawFrameInfo(
    objects: List<EmbroideryObject>,
    limitIndex: Int,
    trimOnColorChange: Boolean = true
): SlowRedrawFrameInfo? {
    val visible = objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
    if (visible.isEmpty()) return null

    var consumed = 0
    var trimsCount = 0
    var prevObj: EmbroideryObject? = null
    var prevExit: PointMm? = null

    for (obj in visible) {
        val stitches = obj.cachedStitches
        val firstPt = stitches.firstOrNull()?.let { PointMm(it.x, it.y) }
        val isColorChange = prevObj != null && prevObj.colorIndex != obj.colorIndex
        val hasEntryTrim = prevObj != null && (obj.trimBeforeEntry || (isColorChange && trimOnColorChange))

        val nextConsumed = consumed + stitches.size
        if (limitIndex <= nextConsumed || obj === visible.last()) {
            val sliceCount = (limitIndex - consumed).coerceIn(0, stitches.size)
            if (hasEntryTrim && sliceCount >= 1) trimsCount++
            trimsCount += stitches.take(sliceCount).count { it.kind == StitchKind.TRIM }
            val recentTrimInside = sliceCount > 0 && stitches
                .subList((sliceCount - 4).coerceAtLeast(0), sliceCount)
                .any { it.kind == StitchKind.TRIM }
            val isAtTransition = (hasEntryTrim && sliceCount in 1..6) || recentTrimInside
            return SlowRedrawFrameInfo(
                activeColorIndex = obj.colorIndex,
                prevColorIndex = prevObj?.colorIndex,
                isAtTrimTransition = isAtTransition,
                isColorChange = isColorChange,
                trimsExecuted = trimsCount
            )
        }
        if (hasEntryTrim) trimsCount++
        trimsCount += stitches.count { it.kind == StitchKind.TRIM }
        consumed = nextConsumed
        prevObj = obj
        prevExit = stitches.lastOrNull()?.let { PointMm(it.x, it.y) }
    }
    return null
}

private fun DrawScope.drawTrimScissorsBadge(
    pos: Offset,
    label: String?,
    highlighted: Boolean,
    textMeasurer: TextMeasurer
) {
    val radius = if (highlighted) 14f else 9f
    if (highlighted) {
        drawCircle(color = StudioAmber.copy(alpha = 0.28f), radius = 24f, center = pos)
    }
    drawCircle(color = StudioAmber, radius = radius, center = pos)
    drawCircle(color = Color(0xFF1F1600), radius = radius, center = pos, style = Stroke(width = 2f))
    // Minimal crisp X scissor blades inside badge
    val r = radius * 0.48f
    drawLine(Color(0xFF1F1600), Offset(pos.x - r, pos.y - r), Offset(pos.x + r, pos.y + r), strokeWidth = 2f)
    drawLine(Color(0xFF1F1600), Offset(pos.x - r, pos.y + r), Offset(pos.x + r, pos.y - r), strokeWidth = 2f)

    if (label != null && size.width > 0f && size.height > 0f) {
        val measured = textMeasurer.measure(
            text = label,
            style = TextStyle(color = Color(0xFF1F1600), fontSize = 10.sp, fontWeight = FontWeight.Bold),
            softWrap = false,
            maxLines = 1,
            overflow = TextOverflow.Visible
        )
        val padH = 6f
        val padV = 3f
        val bx = pos.x - measured.size.width * 0.5f - padH
        val by = pos.y - radius - measured.size.height - 8f - padV * 2f
        val bw = measured.size.width + padH * 2f
        val bh = measured.size.height + padV * 2f
        if (bx.isFinite() && by.isFinite() && bx + bw >= 0f && bx <= size.width && by + bh >= 0f && by <= size.height) {
            clipRect {
                drawRoundRect(
                    color = StudioAmber.copy(alpha = 0.96f),
                    topLeft = Offset(bx, by),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFF1F1600).copy(alpha = 0.65f),
                    topLeft = Offset(bx, by),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 1.2f)
                )
                drawText(measured, topLeft = Offset(bx + padH, by + padV))
            }
        }
    }
}

private fun DrawScope.drawSlowRedrawStitches(
    objects: List<EmbroideryObject>,
    cachedPaths: Map<String, StitchRenderPaths>,
    colorMap: Map<Int, Color>,
    limitIndex: Int,
    trueView: Boolean,
    arabicUi: Boolean,
    trimOnColorChange: Boolean = true,
    liveZoom: Float = 1.0f,
    textMeasurer: TextMeasurer,
    pxPerMm: Float,
    originX: Float,
    originY: Float,
    fabricIsDark: Boolean,
    mmToPx: (PointMm) -> Offset
) {
    var consumed = 0
    var activeNeedleMm: PointMm? = null
    var prevObj: EmbroideryObject? = null
    var prevExitMm: PointMm? = null
    val visMinX = -48f
    val visMaxX = size.width + 48f
    val visMinY = -48f
    val visMaxY = size.height + 48f
    val deepClipMode = liveZoom >= 2.0f || pxPerMm >= 6.5f

    for (obj in objects) {
        if (!obj.visible) continue
        val stitches = obj.cachedStitches
        if (stitches.isEmpty()) continue
        if (consumed >= limitIndex) break

        val color = colorMap[obj.colorIndex] ?: Color(0xFF1D4ED8)
        val sliceCount = min(stitches.size, limitIndex - consumed)

        // Show Scissors Trim & Jump Transfer arrow whenever switching colors with trim or crossing a trimmed boundary
        val pExit = prevExitMm
        val pPrev = prevObj
        val firstPt = stitches.firstOrNull()?.let { PointMm(it.x, it.y) }
        if (pPrev != null && pExit != null && firstPt != null) {
            val isColorSwitch = pPrev.colorIndex != obj.colorIndex
            val jumpDist = hypot(firstPt.x - pExit.x, firstPt.y - pExit.y)
            val hasTrim = obj.trimBeforeEntry || (isColorSwitch && trimOnColorChange)
            val hasTravel = hasTrim || isColorSwitch || jumpDist >= 2.0f
            if (hasTravel) {
                val pStart = mmToPx(pExit)
                val pEnd = mmToPx(firstPt)
                val justCrossed = sliceCount in 1..6
                if (jumpDist >= 0.4f) {
                    val clippedJump = clipSegmentToRectMm(pStart.x, pStart.y, pEnd.x, pEnd.y, visMinX, visMaxX, visMinY, visMaxY)
                    if (clippedJump != null) {
                        drawLine(
                            color = if (justCrossed) StudioAmber else Color(0xFF06B6D4).copy(alpha = 0.85f),
                            start = Offset(clippedJump[0], clippedJump[1]),
                            end = Offset(clippedJump[2], clippedJump[3]),
                            strokeWidth = if (justCrossed) 3.0f else 1.8f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                        )
                    }
                    // Destination arrow (only when endpoint is inside viewport)
                    if (pEnd.x in visMinX..visMaxX && pEnd.y in visMinY..visMaxY) {
                        val ang = atan2(pEnd.y - pStart.y, pEnd.x - pStart.x)
                        val arrowLen = if (justCrossed) 12f else 8f
                        drawLine(
                            color = if (justCrossed) StudioAmber else Color(0xFF06B6D4),
                            start = pEnd,
                            end = Offset(pEnd.x - arrowLen * cos(ang - 0.5f), pEnd.y - arrowLen * sin(ang - 0.5f)),
                            strokeWidth = 2.2f
                        )
                        drawLine(
                            color = if (justCrossed) StudioAmber else Color(0xFF06B6D4),
                            start = pEnd,
                            end = Offset(pEnd.x - arrowLen * cos(ang + 0.5f), pEnd.y - arrowLen * sin(ang + 0.5f)),
                            strokeWidth = 2.2f
                        )
                    }
                }
                if (hasTrim && pStart.x in visMinX..visMaxX && pStart.y in visMinY..visMaxY) {
                    val label = when {
                        justCrossed && isColorSwitch -> if (arabicUi) "✂ مقص وتغيير لون" else "✂ Trim & Color"
                        justCrossed -> if (arabicUi) "✂ أخذ مقص وانتقال" else "✂ Trim & Move"
                        else -> null
                    }
                    drawTrimScissorsBadge(pStart, label = label, highlighted = justCrossed, textMeasurer = textMeasurer)
                }
            }
        }

        val pathsForSlice = when {
            sliceCount == stitches.size -> cachedPaths[obj.id]
            deepClipMode -> null
            else -> buildRenderPaths(stitches.subList(0, sliceCount))
        }
        drawEmbroideryObjectCached(
            obj = obj,
            paths = pathsForSlice,
            color = color,
            trueView = trueView,
            fastGesture = false,
            fabricIsDark = fabricIsDark,
            showNeedlePoints = false,
            showConnectors = true,
            showOutlines = false,
            liveZoom = liveZoom,
            pxPerMm = pxPerMm,
            originX = originX,
            originY = originY,
            mmToPx = mmToPx,
            maxStitchCount = sliceCount
        )

        // Internal explicit TRIM commands inside an object
        var trimBadges = 0
        for (i in 0 until sliceCount) {
            if (stitches[i].kind == StitchKind.TRIM) {
                val trimPos = mmToPx(PointMm(stitches[i].x, stitches[i].y))
                if (trimPos.x in visMinX..visMaxX && trimPos.y in visMinY..visMaxY) {
                    val nearHead = (sliceCount - i) <= 4
                    drawTrimScissorsBadge(
                        pos = trimPos,
                        label = if (nearHead) (if (arabicUi) "✂ مقص" else "✂ Trim") else null,
                        highlighted = nearHead,
                        textMeasurer = textMeasurer
                    )
                    trimBadges++
                    if (trimBadges >= 60) break
                }
            }
        }

        val lastPt = stitches[sliceCount - 1]
        activeNeedleMm = PointMm(lastPt.x, lastPt.y)
        prevExitMm = activeNeedleMm
        prevObj = obj
        consumed += stitches.size
    }

    if (activeNeedleMm != null) {
        val np = mmToPx(activeNeedleMm)
        if (np.x in visMinX..visMaxX && np.y in visMinY..visMaxY) {
            drawCircle(color = StudioHoopRed.copy(alpha = 0.25f), radius = 18f, center = np)
            drawCircle(color = StudioHoopRed, radius = 10f, center = np, style = Stroke(width = 2.2f))
            drawLine(StudioHoopRed, Offset(np.x - 16f, np.y), Offset(np.x + 16f, np.y), strokeWidth = 1.5f)
            drawLine(StudioHoopRed, Offset(np.x, np.y - 16f), Offset(np.x, np.y + 16f), strokeWidth = 1.5f)
        }
    }
}

private fun DrawScope.drawLeadInJumpConnector(
    leadStartPt: PointMm,
    firstStitchPt: PointMm,
    arabicUi: Boolean,
    mmToPx: (PointMm) -> Offset,
    textMeasurer: TextMeasurer
) {
    val distMm = hypot(firstStitchPt.x - leadStartPt.x, firstStitchPt.y - leadStartPt.y)
    if (distMm < 0.5f) return

    val pStart = mmToPx(leadStartPt)
    val pEnd = mmToPx(firstStitchPt)
    val dx = pEnd.x - pStart.x
    val dy = pEnd.y - pStart.y
    val lenPx = hypot(dx, dy)
    if (lenPx < 2f) return

    val jumpColor = Color(0xFF06B6D4)
    val clippedLead = clipSegmentToRectMm(
        pStart.x,
        pStart.y,
        pEnd.x,
        pEnd.y,
        -40f,
        size.width + 40f,
        -40f,
        size.height + 40f
    )
    if (clippedLead != null) {
        val cStart = Offset(clippedLead[0], clippedLead[1])
        val cEnd = Offset(clippedLead[2], clippedLead[3])
        drawLine(
            color = Color.White.copy(alpha = 0.72f),
            start = cStart,
            end = cEnd,
            strokeWidth = 4.2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 7f))
        )
        drawLine(
            color = jumpColor,
            start = cStart,
            end = cEnd,
            strokeWidth = 2.4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 7f))
        )
    }

    // Entry arrowhead entering the first stitch (only when endpoint is inside viewport)
    if (pEnd.x in -48f..(size.width + 48f) && pEnd.y in -48f..(size.height + 48f)) {
        val ux = dx / lenPx
        val uy = dy / lenPx
        val nx = -uy
        val ny = ux
        val tip = Offset(pEnd.x - ux * 2f, pEnd.y - uy * 2f)
        val w1 = Offset(tip.x - ux * 11f + nx * 6.5f, tip.y - uy * 11f + ny * 6.5f)
        val w2 = Offset(tip.x - ux * 11f - nx * 6.5f, tip.y - uy * 11f - ny * 6.5f)
        drawLine(jumpColor, w1, tip, strokeWidth = 2.6f, cap = StrokeCap.Round)
        drawLine(jumpColor, w2, tip, strokeWidth = 2.6f, cap = StrokeCap.Round)
        drawCircle(color = jumpColor, radius = 4.5f, center = pEnd)
    }

    // Distance pill label in cm & mm (positioned inside clipped segment if visible)
    val cmVal = distMm / 10f
    val cmStr = LocaleNumberUtils.formatDecimal(cmVal, 1)
    val label = if (arabicUi) {
        "جامب بداية $cmStr سم (${distMm.roundToInt()} مم)"
    } else {
        "Lead Jump $cmStr cm (${distMm.roundToInt()} mm)"
    }
    val rawMidX = if (clippedLead != null) (clippedLead[0] + clippedLead[2]) * 0.5f + 8f else (pStart.x + pEnd.x) * 0.5f + 8f
    val rawMidY = if (clippedLead != null) (clippedLead[1] + clippedLead[3]) * 0.5f - 10f else (pStart.y + pEnd.y) * 0.5f - 10f
    val pillW = if (arabicUi) 136f else 128f
    val pillH = 19f
    if (rawMidX.isFinite() && rawMidY.isFinite() &&
        rawMidX in -160f..(size.width + 40f) &&
        rawMidY in -40f..(size.height + 40f)
    ) {
        val midX = rawMidX.coerceIn(4f, max(4f, size.width - pillW - 4f))
        val midY = rawMidY.coerceIn(4f, max(4f, size.height - pillH - 4f))
        drawRoundRect(
            color = Color(0xFF0F172A).copy(alpha = 0.88f),
            topLeft = Offset(midX - 4f, midY - 3f),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(5f, 5f)
        )
        drawTextSafe(
            textMeasurer = textMeasurer,
            text = label,
            topLeft = Offset(midX, midY - 1f),
            style = TextStyle(color = Color(0xFF67E8F9), fontSize = 9.sp, fontFamily = JetBrainsMonoFontFamily)
        )
    }
}

private fun DrawScope.drawStartEndMarkers(
    startPt: PointMm?,
    endPt: PointMm?,
    arabicUi: Boolean,
    mmToPx: (PointMm) -> Offset,
    textMeasurer: TextMeasurer
) {
    val visMinX = -48f
    val visMaxX = size.width + 48f
    val visMinY = -48f
    val visMaxY = size.height + 48f
    val samePoint = startPt != null && endPt != null && hypot(startPt.x - endPt.x, startPt.y - endPt.y) < 0.25f
    if (samePoint) {
        val p = mmToPx(startPt)
        if (p.x !in visMinX..visMaxX || p.y !in visMinY..visMaxY) return
        val r = 9f
        val diamond = Path().apply {
            moveTo(p.x, p.y - r)
            lineTo(p.x + r, p.y)
            lineTo(p.x, p.y + r)
            lineTo(p.x - r, p.y)
            close()
        }
        drawPath(diamond, StudioSelectGreen.copy(alpha = 0.28f))
        drawPath(diamond, StudioSelectGreen, style = Stroke(width = 2.2f))
        drawLine(StudioHoopRed, Offset(p.x - 7f, p.y), Offset(p.x + 7f, p.y), strokeWidth = 2.2f)
        drawLine(StudioHoopRed, Offset(p.x, p.y - 7f), Offset(p.x, p.y + 7f), strokeWidth = 2.2f)
        drawTextSafe(
            textMeasurer = textMeasurer,
            text = if (arabicUi) "بداية=نهاية" else "S=E",
            topLeft = Offset(p.x + 10f, p.y - 16f),
            style = TextStyle(color = StudioSelectGreen, fontSize = 9.sp, fontFamily = JetBrainsMonoFontFamily)
        )
        return
    }

    if (startPt != null) {
        val p = mmToPx(startPt)
        if (p.x in visMinX..visMaxX && p.y in visMinY..visMaxY) {
            val r = 7.5f
            val diamond = Path().apply {
                moveTo(p.x, p.y - r)
                lineTo(p.x + r, p.y)
                lineTo(p.x, p.y + r)
                lineTo(p.x - r, p.y)
                close()
            }
            drawPath(diamond, StudioSelectGreen.copy(alpha = 0.25f))
            drawPath(diamond, StudioSelectGreen, style = Stroke(width = 2.0f))
        }
    }

    if (endPt != null) {
        val p = mmToPx(endPt)
        if (p.x in visMinX..visMaxX && p.y in visMinY..visMaxY) {
            drawLine(StudioHoopRed, Offset(p.x - 7f, p.y), Offset(p.x + 7f, p.y), strokeWidth = 2.2f)
            drawLine(StudioHoopRed, Offset(p.x, p.y - 7f), Offset(p.x, p.y + 7f), strokeWidth = 2.2f)
            drawCircle(StudioHoopRed, radius = 4.5f, center = p, style = Stroke(width = 1.6f))
        }
    }
}

private fun DrawScope.drawSelectionOverlayBounds(
    b: RectMm,
    showHandles: Boolean,
    drawDashedBox: Boolean = true,
    scalePreviewPercent: Pair<Int, Int>? = null,
    arabicUi: Boolean = true,
    mmToPx: (PointMm) -> Offset,
    textMeasurer: TextMeasurer? = null
) {
    val tl = mmToPx(PointMm(b.left, b.top))
    val br = mmToPx(PointMm(b.right, b.bottom))
    val w = (br.x - tl.x).coerceAtLeast(1f)
    val h = (br.y - tl.y).coerceAtLeast(1f)
    val boxOutside = br.x < -30f || tl.x > size.width + 30f || br.y < -30f || tl.y > size.height + 30f
    val boxEnclosesScreen = tl.x < -30f && br.x > size.width + 30f && tl.y < -30f && br.y > size.height + 30f

    if (drawDashedBox && !boxOutside && !boxEnclosesScreen) {
        val strokeStyle = if (w <= 4200f && h <= 4200f) {
            Stroke(width = 1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)))
        } else {
            Stroke(width = 1.8f)
        }
        drawRect(
            color = if (showHandles) StudioCobalt else StudioAmber,
            topLeft = tl,
            size = Size(w, h),
            style = strokeStyle
        )
    }

    if (scalePreviewPercent != null && textMeasurer != null) {
        val wStr = LocaleNumberUtils.formatDecimal(b.width, 1)
        val hStr = LocaleNumberUtils.formatDecimal(b.height, 1)
        val label = if (arabicUi) {
            "$wStr × $hStr مم (${scalePreviewPercent.first}% × ${scalePreviewPercent.second}%)"
        } else {
            "$wStr × $hStr mm (${scalePreviewPercent.first}% × ${scalePreviewPercent.second}%)"
        }
        val measured = textMeasurer.measure(
            text = label,
            style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold),
            softWrap = false,
            maxLines = 1,
            overflow = TextOverflow.Visible
        )
        val bw = measured.size.width + 14f
        val bh = measured.size.height + 8f
        val left = (tl.x + w * 0.5f - bw * 0.5f).coerceIn(6f, max(6f, size.width - bw - 6f))
        val top = (tl.y - bh - 12f).coerceIn(6f, max(6f, size.height - bh - 6f))
        clipRect {
            drawRoundRect(
                color = StudioCobalt.copy(alpha = 0.94f),
                topLeft = Offset(left, top),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(8f, 8f)
            )
            drawText(measured, topLeft = Offset(left + 7f, top + 4f))
        }
    }

    if (!showHandles) return

    val corners = listOf(
        tl,
        Offset(br.x, tl.y),
        br,
        Offset(tl.x, br.y)
    )
    for (hp in corners) {
        if (hp.x !in -24f..(size.width + 24f) || hp.y !in -24f..(size.height + 24f)) continue
        drawRect(
            color = Color(0xFF0F172A),
            topLeft = Offset(hp.x - 6.8f, hp.y - 6.8f),
            size = Size(13.6f, 13.6f)
        )
        drawRect(
            color = Color.White,
            topLeft = Offset(hp.x - 5.0f, hp.y - 5.0f),
            size = Size(10.0f, 10.0f)
        )
    }

    val mids = listOf(
        Offset(tl.x + w * 0.5f, tl.y),
        Offset(br.x, tl.y + h * 0.5f),
        Offset(tl.x + w * 0.5f, br.y),
        Offset(tl.x, tl.y + h * 0.5f)
    )
    for (hp in mids) {
        if (hp.x !in -24f..(size.width + 24f) || hp.y !in -24f..(size.height + 24f)) continue
        drawRect(
            color = Color(0xFF0F172A),
            topLeft = Offset(hp.x - 5.8f, hp.y - 5.8f),
            size = Size(11.6f, 11.6f)
        )
        drawRect(
            color = StudioCobalt,
            topLeft = Offset(hp.x - 4.2f, hp.y - 4.2f),
            size = Size(8.4f, 8.4f)
        )
    }

    // Rotation Lollipop Handle
    val topCenter = Offset(tl.x + w * 0.5f, tl.y)
    val rotHandle = Offset(topCenter.x, topCenter.y - 26f)
    if (rotHandle.x in -40f..(size.width + 40f) && rotHandle.y in -40f..(size.height + 40f)) {
        drawLine(StudioCobalt, topCenter, rotHandle, strokeWidth = 1.6f)
        drawCircle(StudioCobalt, radius = 6.5f, center = rotHandle)
        drawCircle(Color.White, radius = 3.2f, center = rotHandle)
    }
}

private suspend fun PointerInputScope.detectSmartZoomPan(
    canSingleFingerPan: () -> Boolean,
    onTransform: (centroid: Offset, pan: Offset, zoom: Float) -> Unit
) {
    awaitEachGesture {
        var zoom = 1f
        var pan = Offset.Zero
        var pastTouchSlop = false
        val touchSlop = viewConfiguration.touchSlop
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            val pressedCount = event.changes.count { it.pressed }
            val allowGesture = pressedCount >= 2 || canSingleFingerPan()
            if (!allowGesture) {
                continue
            }
            val canceled = event.changes.any { it.isConsumed }
            if (!canceled) {
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                if (!pastTouchSlop) {
                    zoom *= zoomChange
                    pan += panChange
                    val centroidSize = event.calculateCentroidSize(useCurrent = false)
                    val zoomMotion = abs(1f - zoom) * centroidSize
                    val panMotion = pan.getDistance()
                    if (zoomMotion > touchSlop || panMotion > touchSlop || pressedCount >= 2) {
                        pastTouchSlop = true
                    }
                }
                if (pastTouchSlop) {
                    val centroid = event.calculateCentroid(useCurrent = false)
                    if (zoomChange != 1f || panChange != Offset.Zero) {
                        onTransform(centroid, panChange, zoomChange)
                    }
                    event.changes.forEach {
                        if (it.positionChanged()) it.consume()
                    }
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

private fun DrawScope.drawAutoInnerSelectionOverlay(
    inner: DesignAutoInnerSelection,
    arabicUi: Boolean,
    mmToPx: (PointMm) -> Offset,
    textMeasurer: TextMeasurer
) {
    val outer = inner.outerBoundsMm
    val oTl = mmToPx(PointMm(outer.left, outer.top))
    val oBr = mmToPx(PointMm(outer.right, outer.bottom))
    val oW = (oBr.x - oTl.x).coerceAtLeast(1f)
    val oH = (oBr.y - oTl.y).coerceAtLeast(1f)

    val outerCyan = Color(0xFF67E8F9)
    val glowCyan = Color(0xFF22D3EE)
    val coreIce = Color(0xFFE0F7FA)

    val outerOutside = oBr.x < -30f || oTl.x > size.width + 30f || oBr.y < -30f || oTl.y > size.height + 30f
    val outerEncloses = oTl.x < -30f && oBr.x > size.width + 30f && oTl.y < -30f && oBr.y > size.height + 30f

    // 1. الإطار الخارجي المضيء (مقابض ذهبية على الزوايا ونقاط سماوية على المنتصفات)
    if (!outerOutside && !outerEncloses && oW <= 4200f && oH <= 4200f) {
        drawRect(
            color = glowCyan.copy(alpha = 0.28f),
            topLeft = oTl,
            size = Size(oW, oH),
            style = Stroke(width = 5.0f)
        )
        drawRect(
            color = outerCyan,
            topLeft = oTl,
            size = Size(oW, oH),
            style = Stroke(width = 1.9f)
        )
    }
    val cornerDots = listOf(
        oTl,
        Offset(oBr.x, oTl.y),
        oBr,
        Offset(oTl.x, oBr.y)
    )
    for (cp in cornerDots) {
        if (cp.x !in -24f..(size.width + 24f) || cp.y !in -24f..(size.height + 24f)) continue
        drawCircle(Color.Black.copy(alpha = 0.45f), radius = 6.5f, center = cp)
        drawCircle(StudioAmber, radius = 4.6f, center = cp)
    }
    val midDots = listOf(
        Offset(oTl.x + oW * 0.5f, oTl.y),
        Offset(oBr.x, oTl.y + oH * 0.5f),
        Offset(oTl.x + oW * 0.5f, oBr.y),
        Offset(oTl.x, oTl.y + oH * 0.5f)
    )
    for (mp in midDots) {
        if (mp.x !in -24f..(size.width + 24f) || mp.y !in -24f..(size.height + 24f)) continue
        drawCircle(Color.Black.copy(alpha = 0.40f), radius = 5.0f, center = mp)
        drawCircle(outerCyan, radius = 3.5f, center = mp)
    }

    // 2. تمييز الغرز المحددة داخل الإزاحة أو الكونتور اليدوي
    if (inner.customInsetMm != null || inner.isManualContour) {
        val coords = inner.selectedPreviewPointsMm
        if (coords.size >= 2) {
            val pts = ArrayList<Offset>(min(coords.size / 2, 700))
            var i = 0
            while (i + 1 < coords.size && pts.size < 700) {
                val ptPx = mmToPx(PointMm(coords[i], coords[i + 1]))
                if (ptPx.x in -16f..(size.width + 16f) && ptPx.y in -16f..(size.height + 16f)) {
                    pts.add(ptPx)
                }
                i += 2
            }
            if (pts.isNotEmpty()) {
                drawPoints(
                    points = pts,
                    pointMode = PointMode.Points,
                    color = StudioSelectGreen.copy(alpha = 0.72f),
                    strokeWidth = 4.5f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    // 3. مسارات التحديد الداخلي الملتفة بدقة حول منحنيات وأطراف الرسمة (Silhouette Contours)
    val contours = inner.innerContoursMm
    if (contours.isNotEmpty()) {
        val silhouettePath = Path()
        val visMinX = -48f
        val visMaxX = size.width + 48f
        val visMinY = -48f
        val visMaxY = size.height + 48f
        for (loop in contours) {
            if (loop.size < 3) continue
            for (idx in loop.indices) {
                val aPx = mmToPx(loop[idx])
                val bPx = mmToPx(loop[(idx + 1) % loop.size])
                val clipped = clipSegmentToRectMm(aPx.x, aPx.y, bPx.x, bPx.y, visMinX, visMaxX, visMinY, visMaxY)
                    ?: continue
                silhouettePath.moveTo(clipped[0], clipped[1])
                silhouettePath.lineTo(clipped[2], clipped[3])
            }
        }

        // هالة مضيئة ثلاثية الطبقات تلتف حول الرسمة تماماً مثل الصورة
        drawPath(
            path = silhouettePath,
            color = Color(0xFF06B6D4).copy(alpha = 0.24f),
            style = Stroke(width = 9.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = silhouettePath,
            color = Color(0xFF38BDF8).copy(alpha = 0.62f),
            style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = silhouettePath,
            color = coreIce,
            style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // علامة نقطة البداية التلقائية من أعلى الكونتور (Top Start)
        val primaryLoop = contours.firstOrNull { it.size >= 3 }
        if (primaryLoop != null) {
            val rotated = StitchEngine.rotateContourToTopStart(primaryLoop)
            val topMm = rotated.firstOrNull()
            if (topMm != null) {
                val topPx = mmToPx(topMm)
                if (topPx.x in -30f..(size.width + 30f) && topPx.y in -30f..(size.height + 30f)) {
                    drawCircle(Color(0xFFD97706), radius = 8.5f, center = topPx)
                    drawCircle(Color.White, radius = 4.5f, center = topPx)
                }
            }
        }
    }

    // في حالة تحديد إزاحة داخلية محددة بالمليمتر، ارسم أيضاً إطار الإزاحة الداخلي
    val innerRect = inner.innerBoundsMm
    val iTl = mmToPx(PointMm(innerRect.left, innerRect.top))
    val iBr = mmToPx(PointMm(innerRect.right, innerRect.bottom))
    val iW = (iBr.x - iTl.x).coerceAtLeast(1f)
    val iH = (iBr.y - iTl.y).coerceAtLeast(1f)
    val innerOutside = iBr.x < -30f || iTl.x > size.width + 30f || iBr.y < -30f || iTl.y > size.height + 30f
    val innerEncloses = iTl.x < -30f && iBr.x > size.width + 30f && iTl.y < -30f && iBr.y > size.height + 30f
    if (inner.customInsetMm != null && !innerOutside && !innerEncloses) {
        if (iW <= 4200f && iH <= 4200f) {
            drawRect(
                color = StudioSelectGreen.copy(alpha = 0.08f),
                topLeft = iTl,
                size = Size(iW, iH)
            )
            drawRect(
                color = StudioSelectGreen,
                topLeft = iTl,
                size = Size(iW, iH),
                style = Stroke(width = 2.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 4f)))
            )
        }
        if (inner.insetMm > 0.2f && iTl.x - oTl.x >= 4f && oTl.x in -30f..(size.width + 30f)) {
            val midY = iTl.y + iH * 0.5f
            if (midY in -30f..(size.height + 30f)) {
                drawLine(StudioAmber, Offset(oTl.x, midY), Offset(iTl.x, midY), strokeWidth = 2.0f)
                drawCircle(StudioAmber, radius = 3.0f, center = Offset(oTl.x, midY))
                drawCircle(StudioSelectGreen, radius = 3.0f, center = Offset(iTl.x, midY))
            }
        }
    }

    // شارة الإطار الخارجي + عدد الغرز والمقاس (مقيدة بنطاق الشاشة)
    if (!outerOutside) {
        val owStr = LocaleNumberUtils.formatDecimal(outer.width, 1)
        val ohStr = LocaleNumberUtils.formatDecimal(outer.height, 1)
        val outerBadge = if (arabicUi) {
            "الهيكل: $owStr×$ohStr مم • ${inner.selectedStitchCount} غرزة"
        } else {
            "Outer: $owStr×$ohStr mm • ${inner.selectedStitchCount} st"
        }
        val outerLayout = textMeasurer.measure(
            text = outerBadge,
            style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            softWrap = false,
            maxLines = 1,
            overflow = TextOverflow.Visible
        )
        val oBadgeW = outerLayout.size.width + 12f
        val oBadgeH = outerLayout.size.height + 6f
        val oBadgeTop = (oTl.y - oBadgeH - 6f).coerceIn(4f, max(4f, size.height - oBadgeH - 4f))
        val oBadgeLeft = oTl.x.coerceIn(4f, max(4f, size.width - oBadgeW - 4f))
        clipRect {
            drawRoundRect(
                color = Color(0xFF0F172A).copy(alpha = 0.90f),
                topLeft = Offset(oBadgeLeft, oBadgeTop),
                size = Size(oBadgeW, oBadgeH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawText(outerLayout, topLeft = Offset(oBadgeLeft + 6f, oBadgeTop + 3f))

            val innerBadge = if (inner.isManualContour) {
                if (arabicUi) "كونتور يدوي" else "Manual Contour"
            } else if (inner.customInsetMm == null) {
                if (arabicUi) "محيط الرسمة تلقائي (${contours.size})" else "Auto Contour (${contours.size})"
            } else {
                val insetStr = LocaleNumberUtils.formatDecimal(inner.insetMm, 1)
                if (arabicUi) "داخلي -$insetStr مم" else "Inner -$insetStr mm"
            }
            val innerLayout = textMeasurer.measure(
                text = innerBadge,
                style = TextStyle(color = Color(0xFF0F172A), fontSize = 10.sp, fontWeight = FontWeight.Bold),
                softWrap = false,
                maxLines = 1,
                overflow = TextOverflow.Visible
            )
            val iBadgeW = innerLayout.size.width + 12f
            val iBadgeH = innerLayout.size.height + 6f
            val iBadgeLeft = (oBr.x - iBadgeW).coerceIn(4f, max(4f, size.width - iBadgeW - 4f))
            if (iBadgeLeft >= oBadgeLeft + oBadgeW + 4f) {
                drawRoundRect(
                    color = outerCyan.copy(alpha = 0.94f),
                    topLeft = Offset(iBadgeLeft, oBadgeTop),
                    size = Size(iBadgeW, iBadgeH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawText(innerLayout, topLeft = Offset(iBadgeLeft + 6f, oBadgeTop + 3f))
            }
        }
    }
}

private fun DrawScope.drawManualContourDraftOverlay(
    points: List<PointMm>,
    isFreehand: Boolean,
    mmToPx: (PointMm) -> Offset
) {
    if (points.isEmpty()) return
    val visMinX = -48f
    val visMaxX = size.width + 48f
    val visMinY = -48f
    val visMaxY = size.height + 48f
    val tracePath = Path()
    for (i in 0 until points.size - 1) {
        val aPx = mmToPx(points[i])
        val bPx = mmToPx(points[i + 1])
        val clipped = clipSegmentToRectMm(aPx.x, aPx.y, bPx.x, bPx.y, visMinX, visMaxX, visMinY, visMaxY) ?: continue
        tracePath.moveTo(clipped[0], clipped[1])
        tracePath.lineTo(clipped[2], clipped[3])
    }

    drawPath(
        path = tracePath,
        color = Color(0xFF06B6D4).copy(alpha = 0.28f),
        style = Stroke(width = 9.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = tracePath,
        color = Color(0xFF38BDF8),
        style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = tracePath,
        color = Color(0xFFE0F7FA),
        style = Stroke(width = 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    if (points.size >= 3) {
        val firstPx = mmToPx(points.first())
        val lastPx = mmToPx(points.last())
        val clippedClose = clipSegmentToRectMm(lastPx.x, lastPx.y, firstPx.x, firstPx.y, visMinX, visMaxX, visMinY, visMaxY)
        if (clippedClose != null) {
            drawLine(
                color = StudioAmber.copy(alpha = 0.90f),
                start = Offset(clippedClose[0], clippedClose[1]),
                end = Offset(clippedClose[2], clippedClose[3]),
                strokeWidth = 2.0f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            )
        }
    }

    val startPx = mmToPx(points.first())
    if (startPx.x in -32f..(size.width + 32f) && startPx.y in -32f..(size.height + 32f)) {
        if (points.size >= 3) {
            drawCircle(StudioSelectGreen.copy(alpha = 0.28f), radius = 13f, center = startPx)
            drawCircle(StudioSelectGreen, radius = 9.5f, center = startPx, style = Stroke(width = 2.2f))
        }
        drawCircle(StudioSelectGreen, radius = 5.5f, center = startPx)
        drawCircle(Color.White, radius = 2.4f, center = startPx)
    }

    if (!isFreehand) {
        for (i in 1 until points.size) {
            val ptPx = mmToPx(points[i])
            if (ptPx.x !in -24f..(size.width + 24f) || ptPx.y !in -24f..(size.height + 24f)) continue
            drawRect(
                color = Color.Black,
                topLeft = Offset(ptPx.x - 5.5f, ptPx.y - 5.5f),
                size = Size(11f, 11f)
            )
            drawRect(
                color = StudioAmber,
                topLeft = Offset(ptPx.x - 4f, ptPx.y - 4f),
                size = Size(8f, 8f)
            )
        }
    }
}

private fun DrawScope.drawReshapeOverlay(
    obj: EmbroideryObject,
    mmToPx: (PointMm) -> Offset,
    pxPerMm: Float
) {
    val visMinX = -48f
    val visMaxX = size.width + 48f
    val visMinY = -48f
    val visMaxY = size.height + 48f
    val nodes = when (val g = obj.geometry) {
        is ObjectGeometry.ClosedShape -> g.points
        is ObjectGeometry.OpenShape -> g.points
        is ObjectGeometry.ColumnPairs -> g.railA + g.railB
        else -> emptyList()
    }
    if (nodes.size >= 2) {
        val edgePath = Path()
        for (i in 0 until nodes.size - 1) {
            val pa = mmToPx(nodes[i])
            val pb = mmToPx(nodes[i + 1])
            val clipped = clipSegmentToRectMm(pa.x, pa.y, pb.x, pb.y, visMinX, visMaxX, visMinY, visMaxY)
                ?: continue
            edgePath.moveTo(clipped[0], clipped[1])
            edgePath.lineTo(clipped[2], clipped[3])
        }
        drawPath(edgePath, StudioCobalt, style = Stroke(width = 1.4f))
    }
    for ((idx, n) in nodes.withIndex()) {
        val p = mmToPx(n)
        if (p.x !in -24f..(size.width + 24f) || p.y !in -24f..(size.height + 24f)) continue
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
    val clippedAngle = clipSegmentToRectMm(oppPx.x, oppPx.y, endPx.x, endPx.y, visMinX, visMaxX, visMinY, visMaxY)
    if (clippedAngle != null) {
        drawLine(StudioAngleOrange, Offset(clippedAngle[0], clippedAngle[1]), Offset(clippedAngle[2], clippedAngle[3]), strokeWidth = 2.6f)
    }
    if (endPx.x in visMinX..visMaxX && endPx.y in visMinY..visMaxY) {
        drawCircle(StudioAngleOrange, radius = 7f, center = endPx)
        drawCircle(Color.White, radius = 3f, center = endPx)
    }
    if (cPx.x in visMinX..visMaxX && cPx.y in visMinY..visMaxY) {
        drawCircle(StudioAngleOrange, radius = 4f, center = cPx)
    }
}

private fun DrawScope.drawDraftOverlay(state: WilcomUiState, mmToPx: (PointMm) -> Offset) {
    val visMinX = -48f
    val visMaxX = size.width + 48f
    val visMinY = -48f
    val visMaxY = size.height + 48f
    if (state.activeTool == ToolMode.INPUT_A) {
        val pairs = state.draftColumnPairs
        for ((idx, pair) in pairs.withIndex()) {
            val pa = mmToPx(pair.first)
            val pb = mmToPx(pair.second)
            clipSegmentToRectMm(pa.x, pa.y, pb.x, pb.y, visMinX, visMaxX, visMinY, visMaxY)?.let {
                drawLine(StudioAngleOrange, Offset(it[0], it[1]), Offset(it[2], it[3]), strokeWidth = 1.6f)
            }
            if (pa.x in visMinX..visMaxX && pa.y in visMinY..visMaxY) drawCircle(StudioCobalt, 6f, pa)
            if (pb.x in visMinX..visMaxX && pb.y in visMinY..visMaxY) drawCircle(StudioSelectGreen, 6f, pb)
            if (idx > 0) {
                val prevA = mmToPx(pairs[idx - 1].first)
                val prevB = mmToPx(pairs[idx - 1].second)
                clipSegmentToRectMm(prevA.x, prevA.y, pa.x, pa.y, visMinX, visMaxX, visMinY, visMaxY)?.let {
                    drawLine(StudioCobalt, Offset(it[0], it[1]), Offset(it[2], it[3]), strokeWidth = 1.6f)
                }
                clipSegmentToRectMm(prevB.x, prevB.y, pb.x, pb.y, visMinX, visMaxX, visMinY, visMaxY)?.let {
                    drawLine(StudioSelectGreen, Offset(it[0], it[1]), Offset(it[2], it[3]), strokeWidth = 1.6f)
                }
            }
        }
        state.pendingLeftPoint?.let {
            val p = mmToPx(it)
            if (p.x in visMinX..visMaxX && p.y in visMinY..visMaxY) drawCircle(StudioAngleOrange, 7f, p)
        }
    } else if (state.draftPoints.isNotEmpty()) {
        val pts = state.draftPoints.map(mmToPx)
        for (i in 0 until pts.size - 1) {
            clipSegmentToRectMm(pts[i].x, pts[i].y, pts[i + 1].x, pts[i + 1].y, visMinX, visMaxX, visMinY, visMaxY)?.let {
                drawLine(StudioCobalt, Offset(it[0], it[1]), Offset(it[2], it[3]), strokeWidth = 2.0f)
            }
        }
        if (state.activeTool == ToolMode.COMPLEX_FILL && pts.size >= 3) {
            clipSegmentToRectMm(pts.last().x, pts.last().y, pts.first().x, pts.first().y, visMinX, visMaxX, visMinY, visMaxY)?.let {
                drawLine(
                    StudioCobalt.copy(alpha = 0.65f),
                    Offset(it[0], it[1]),
                    Offset(it[2], it[3]),
                    strokeWidth = 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
            }
        }
        pts.forEachIndexed { idx, p ->
            if (p.x in visMinX..visMaxX && p.y in visMinY..visMaxY) {
                drawCircle(if (idx == 0) StudioSelectGreen else StudioReshapeYellow, 6f, p)
            }
        }
    }
}

private fun DrawScope.drawPrimitivePreview(
    tool: ToolMode,
    p1: PointMm,
    p2: PointMm,
    mmToPx: (PointMm) -> Offset
) {
    val visMinX = -48f
    val visMaxX = size.width + 48f
    val visMinY = -48f
    val visMaxY = size.height + 48f
    val tl = mmToPx(PointMm(min(p1.x, p2.x), min(p1.y, p2.y)))
    val br = mmToPx(PointMm(max(p1.x, p2.x), max(p1.y, p2.y)))
    val w = br.x - tl.x
    val h = br.y - tl.y
    val outside = br.x < visMinX || tl.x > visMaxX || br.y < visMinY || tl.y > visMaxY
    if (outside) return
    when (tool) {
        ToolMode.RECTANGLE -> {
            val left = max(tl.x, -24f)
            val top = max(tl.y, -24f)
            val right = min(br.x, size.width + 24f)
            val bottom = min(br.y, size.height + 24f)
            if (right > left && bottom > top) {
                drawRect(StudioCobalt, topLeft = Offset(left, top), size = Size(right - left, bottom - top), style = Stroke(2f))
            }
        }
        ToolMode.ELLIPSE -> {
            if (w <= 3600f && h <= 3600f) {
                drawOval(StudioCobalt, topLeft = tl, size = Size(w, h), style = Stroke(2f))
            }
        }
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
                val path = Path()
                for (i in pts.indices) {
                    val pa = mmToPx(pts[i])
                    val pb = mmToPx(pts[(i + 1) % pts.size])
                    val clipped = clipSegmentToRectMm(pa.x, pa.y, pb.x, pb.y, visMinX, visMaxX, visMinY, visMaxY) ?: continue
                    path.moveTo(clipped[0], clipped[1])
                    path.lineTo(clipped[2], clipped[3])
                }
                drawPath(path, StudioCobalt, style = Stroke(2f))
            }
        }
    }
}

private fun DrawScope.drawTextSafe(
    textMeasurer: TextMeasurer,
    text: String,
    topLeft: Offset,
    style: TextStyle,
    clipToViewport: Boolean = true,
    maxLines: Int = 1
) {
    if (!size.width.isFinite() || !size.height.isFinite() || size.width <= 0f || size.height <= 0f) return
    if (!topLeft.x.isFinite() || !topLeft.y.isFinite() || text.isEmpty()) return
    val measured = textMeasurer.measure(
        text = text,
        style = style,
        softWrap = false,
        maxLines = maxLines,
        overflow = TextOverflow.Visible
    )
    if (topLeft.x + measured.size.width < 0f ||
        topLeft.x > size.width ||
        topLeft.y + measured.size.height < 0f ||
        topLeft.y > size.height
    ) {
        return
    }
    if (clipToViewport) {
        clipRect {
            drawText(measured, topLeft = topLeft)
        }
    } else {
        drawText(measured, topLeft = topLeft)
    }
}

private fun DrawScope.drawMeasureOverlay(
    a: PointMm,
    b: PointMm,
    arabicUi: Boolean,
    mmToPx: (PointMm) -> Offset,
    textMeasurer: TextMeasurer
) {
    val visMinX = -48f
    val visMaxX = size.width + 48f
    val visMinY = -48f
    val visMaxY = size.height + 48f
    val pa = mmToPx(a)
    val pb = mmToPx(b)
    val clipped = clipSegmentToRectMm(pa.x, pa.y, pb.x, pb.y, visMinX, visMaxX, visMinY, visMaxY)
    if (clipped != null) {
        drawLine(StudioAngleOrange, Offset(clipped[0], clipped[1]), Offset(clipped[2], clipped[3]), strokeWidth = 2.2f)
    }
    if (pa.x in visMinX..visMaxX && pa.y in visMinY..visMaxY) drawCircle(StudioAngleOrange, 5f, pa)
    if (pb.x in visMinX..visMaxX && pb.y in visMinY..visMaxY) drawCircle(StudioAngleOrange, 5f, pb)
    val dist = hypot(b.x - a.x, b.y - a.y)
    val angle = atan2(b.y - a.y, b.x - a.x) * 180f / PI.toFloat()
    val unit = if (arabicUi) "مم" else "mm"
    val distStr = LocaleNumberUtils.formatDecimal(dist, 1)
    val angStr = LocaleNumberUtils.formatDecimal(angle, 0)
    val label = "$distStr $unit ($angStr°)"
    val rawMidX = if (clipped != null) (clipped[0] + clipped[2]) * 0.5f else (pa.x + pb.x) * 0.5f
    val rawMidY = (if (clipped != null) (clipped[1] + clipped[3]) * 0.5f else (pa.y + pb.y) * 0.5f) - 18f
    if (rawMidX.isFinite() && rawMidY.isFinite() &&
        rawMidX in -80f..(size.width + 40f) &&
        rawMidY in -40f..(size.height + 40f)
    ) {
        val mid = Offset(rawMidX.coerceIn(4f, max(4f, size.width - 110f)), rawMidY.coerceIn(4f, max(4f, size.height - 24f)))
        drawTextSafe(
            textMeasurer = textMeasurer,
            text = label,
            topLeft = mid,
            style = TextStyle(color = StudioAngleOrange, fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily)
        )
    }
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
    Canvas(modifier = modifier.clipToBounds().background(bg)) {
        if (!pxPerMm.isFinite() || pxPerMm <= 0.01f || !panXMm.isFinite() || size.width <= 1f || size.height <= 1f) return@Canvas
        val cx = size.width * 0.5f + panXMm * pxPerMm
        if (!cx.isFinite()) return@Canvas
        var labelStep = when {
            pxPerMm < 0.25f -> 200
            pxPerMm < 0.5f -> 100
            pxPerMm < 1.2f -> 50
            pxPerMm < 3.0f -> 20
            pxPerMm > 24f -> 2
            pxPerMm > 14f -> 5
            else -> 10
        }
        var tickStep = max(1, labelStep / 2)
        val minMm = floor((-cx / pxPerMm) / labelStep.toFloat()).toInt() * labelStep
        val maxMm = ceil(((size.width - cx) / pxPerMm) / labelStep.toFloat()).toInt() * labelStep
        while ((maxMm - minMm) / tickStep > 80) {
            labelStep *= 2
            tickStep = max(1, labelStep / 2)
        }
        var count = 0
        var mm = minMm
        while (mm <= maxMm && count < 85) {
            val x = cx + mm * pxPerMm
            if (x.isFinite() && x in 0f..size.width) {
                val isMajor = mm % labelStep == 0 || mm == 0
                val tickH = if (isMajor) 10f else 5f
                drawLine(tickColor.copy(alpha = 0.7f), Offset(x, size.height - tickH), Offset(x, size.height), strokeWidth = 1f)
                if (isMajor && x <= size.width - 2f) {
                    drawTextSafe(
                        textMeasurer = textMeasurer,
                        text = "$mm",
                        topLeft = Offset(x + 2f, 2f),
                        style = TextStyle(color = tickColor, fontSize = 8.sp, fontFamily = JetBrainsMonoFontFamily)
                    )
                }
            }
            mm += tickStep
            count++
        }
        if (cursorXMm.isFinite()) {
            val curX = cx + cursorXMm * pxPerMm
            if (curX.isFinite() && curX in 0f..size.width) {
                drawLine(StudioCobalt, Offset(curX, 0f), Offset(curX, size.height), strokeWidth = 1.5f)
            }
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
    Canvas(modifier = modifier.clipToBounds().background(bg)) {
        if (!pxPerMm.isFinite() || pxPerMm <= 0.01f || !panYMm.isFinite() || size.width <= 1f || size.height <= 1f) return@Canvas
        val cy = size.height * 0.5f + panYMm * pxPerMm
        if (!cy.isFinite()) return@Canvas
        var labelStep = when {
            pxPerMm < 0.25f -> 200
            pxPerMm < 0.5f -> 100
            pxPerMm < 1.2f -> 50
            pxPerMm < 3.0f -> 20
            pxPerMm > 24f -> 2
            pxPerMm > 14f -> 5
            else -> 10
        }
        var tickStep = max(1, labelStep / 2)
        val minMm = floor((-cy / pxPerMm) / labelStep.toFloat()).toInt() * labelStep
        val maxMm = ceil(((size.height - cy) / pxPerMm) / labelStep.toFloat()).toInt() * labelStep
        while ((maxMm - minMm) / tickStep > 80) {
            labelStep *= 2
            tickStep = max(1, labelStep / 2)
        }
        var count = 0
        var mm = minMm
        while (mm <= maxMm && count < 85) {
            val y = cy + mm * pxPerMm
            if (y.isFinite() && y in 0f..size.height) {
                val isMajor = mm % labelStep == 0 || mm == 0
                val tickW = if (isMajor) 10f else 5f
                drawLine(tickColor.copy(alpha = 0.7f), Offset(size.width - tickW, y), Offset(size.width, y), strokeWidth = 1f)
                if (isMajor && y <= size.height - 2f) {
                    drawTextSafe(
                        textMeasurer = textMeasurer,
                        text = "$mm",
                        topLeft = Offset(2f, y + 1f),
                        style = TextStyle(color = tickColor, fontSize = 7.5.sp, fontFamily = JetBrainsMonoFontFamily)
                    )
                }
            }
            mm += tickStep
            count++
        }
        if (cursorYMm.isFinite()) {
            val curY = cy + cursorYMm * pxPerMm
            if (curY.isFinite() && curY in 0f..size.height) {
                drawLine(StudioCobalt, Offset(0f, curY), Offset(size.width, curY), strokeWidth = 1.5f)
            }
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
