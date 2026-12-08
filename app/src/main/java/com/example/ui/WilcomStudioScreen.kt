package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.SampleDesigns
import com.example.engine.StitchEngine
import com.example.model.CanvasFabric
import com.example.model.MachineFormat
import com.example.model.RectMm
import com.example.model.ToolMode
import com.example.ui.components.BackdropActionDialog
import com.example.ui.components.BottomPaletteAndStatusBar
import com.example.ui.components.CleanStitchesAndTrimsDialog
import com.example.ui.components.ColorManagerDialog
import com.example.ui.components.ColorObjectListDocker
import com.example.ui.components.DocumentTabsBar
import com.example.ui.components.EmbroideryCanvasViewport
import com.example.ui.components.FabricAssistantDialog
import com.example.ui.components.HoopSelectionDialog
import com.example.ui.components.LeadInJumpDialog
import com.example.ui.components.LeftDigitizingToolbox
import com.example.ui.components.LetteringDialog
import com.example.ui.components.MachineStartPathDialog
import com.example.ui.components.MergeDesignsDialog
import com.example.ui.components.MonogramDialog
import com.example.ui.components.ObjectPropertiesDocker
import com.example.ui.components.ProductionWorksheetDialog
import com.example.ui.components.RemoveShortJumpsDialog
import com.example.ui.components.ResizeDesignDialog
import com.example.ui.components.SavedDesignsDialog
import com.example.ui.components.SpeedOptimizeDialog
import com.example.ui.components.SplitDesignDialog
import com.example.ui.components.StandardAndViewToolbar
import com.example.ui.components.StartEndDialog
import com.example.ui.components.ThinDensityDialog
import com.example.ui.components.ThreadChartPickerDialog
import com.example.ui.components.TrimManagerDialog
import com.example.ui.components.WilcomMenuBar
import com.example.ui.components.WilcomProToolsDialog
import com.example.ui.components.ZoomPresetsDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WilcomStudioScreen(
    viewModel: WilcomViewModel,
    onDarkChromeChanged: (Boolean) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val savedDesigns by viewModel.savedDesigns.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showLetteringDialog by remember { mutableStateOf(false) }
    var showMonogramDialog by remember { mutableStateOf(false) }
    var showWorksheetDialog by remember { mutableStateOf(false) }
    var showHoopDialog by remember { mutableStateOf(false) }
    var showFabricDialog by remember { mutableStateOf(false) }
    var showSavedDialog by remember { mutableStateOf(false) }
    var showThreadChartDialog by remember { mutableStateOf(false) }
    var showThinDensityDialog by remember { mutableStateOf(false) }
    var showSplitDesignDialog by remember { mutableStateOf(false) }
    var showStartEndDialog by remember { mutableStateOf(false) }
    var showZoomDialog by remember { mutableStateOf(false) }
    var showResizeDialog by remember { mutableStateOf(false) }
    var showColorManagerDialog by remember { mutableStateOf(false) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var showMachineStartPathDialog by remember { mutableStateOf(false) }
    var showCleanStitchesDialog by remember { mutableStateOf(false) }
    var showRemoveShortJumpsDialog by remember { mutableStateOf(false) }
    var showLeadInJumpDialog by remember { mutableStateOf(false) }
    var showSpeedOptimizeDialog by remember { mutableStateOf(false) }
    var showTrimManagerDialog by remember { mutableStateOf(false) }
    var showWilcomProToolsDialog by remember { mutableStateOf(false) }
    var thinPreselectedColorIndex by remember { mutableStateOf<Int?>(null) }
    var pendingMergePlacement by remember { mutableStateOf(StitchEngine.MergePlacement.SIDE_BY_SIDE_HORIZONTAL) }
    var pendingMergeKeepColors by remember { mutableStateOf(true) }
    var pendingBackdropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingExportKind by rememberSaveable { mutableStateOf("dst") }

    LaunchedEffect(state.view.darkStudioChrome) {
        onDarkChromeChanged(state.view.darkStudioChrome)
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // BackHandler closes dockers or cancels active digitizing before exiting
    BackHandler(
        enabled = state.dockers.colorObjectList ||
            state.dockers.objectProperties ||
            state.draftPoints.isNotEmpty() ||
            state.draftColumnPairs.isNotEmpty() ||
            state.manualContourPoints.isNotEmpty() ||
            state.slowRedraw.active
    ) {
        when {
            state.slowRedraw.active -> viewModel.stopSlowRedraw()
            state.manualContourPoints.isNotEmpty() -> viewModel.clearManualContourDraft()
            state.draftPoints.isNotEmpty() || state.draftColumnPairs.isNotEmpty() -> viewModel.cancelDraft()
            state.dockers.objectProperties -> viewModel.updateDockers { it.copy(objectProperties = false) }
            state.dockers.colorObjectList -> viewModel.updateDockers { it.copy(colorObjectList = false) }
        }
    }

    // Export Document Launcher (.DST / .EXP / .EMB.JSON)
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = when (pendingExportKind) {
                "dsb" -> viewModel.buildExportBytes(MachineFormat.DSB)
                "emp" -> viewModel.buildExportBytes(MachineFormat.EMP)
                "exp" -> viewModel.buildExportBytes(MachineFormat.EXP)
                "emb" -> viewModel.buildEmbJsonBytes()
                else -> viewModel.buildExportBytes(MachineFormat.DST)
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    true
                }.getOrDefault(false)
            }
            snackbarHostState.showSnackbar(
                if (ok) {
                    if (state.arabicUi) "تم تصدير الملف .${pendingExportKind.uppercase()} (${bytes.size} بايت)"
                    else "Exported .${pendingExportKind.uppercase()} (${bytes.size} bytes)"
                } else {
                    if (state.arabicUi) "فشل التصدير" else "Export failed"
                }
            )
        }
    }

    // Import .DST / .EMB.JSON Launcher
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                var result = "Imported.dst"
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) result = c.getString(idx)
                }
                result
            }
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes != null) {
                viewModel.importFileBytes(name, bytes)
            }
        }
    }

    // Import & Merge .DST / .EMB.JSON Launcher
    val mergeImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                var result = "SecondDesign.dst"
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) result = c.getString(idx)
                }
                result
            }
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes != null) {
                viewModel.mergeWithImportedBytes(name, bytes, pendingMergePlacement, pendingMergeKeepColors)
            }
        }
    }

    // Zero-permission Photo Picker for Backdrop / Auto-Digitize
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
            if (bmp != null) {
                pendingBackdropBitmap = bmp
            }
        }
    }

    fun launchExport(kind: String) {
        pendingExportKind = kind
        val baseName = state.activeDoc.name.substringBeforeLast(".")
        val fileName = when (kind) {
            "dsb" -> "$baseName.dsb"
            "emp" -> "$baseName.emp"
            "exp" -> "$baseName.exp"
            "emb" -> "$baseName.emb.json"
            else -> "$baseName.dst"
        }
        exportLauncher.launch(fileName)
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (state.arabicUi) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            // 1. Wilcom Top Menu Bar
            WilcomMenuBar(
                state = state,
                onNewDesign = { viewModel.newBlankDesignTab() },
                onOpenSaved = { showSavedDialog = true },
                onImportFile = { importLauncher.launch(arrayOf("*/*")) },
                onSaveDesign = { viewModel.saveCurrentDesign() },
                onExportDst = { launchExport("dst") },
                onExportDsb = { launchExport("dsb") },
                onExportExp = { launchExport("exp") },
                onExportEmp = { launchExport("emp") },
                onExportEmb = { launchExport("emb") },
                onShowWorksheet = { showWorksheetDialog = true },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onCopy = { viewModel.copySelected() },
                onPaste = { viewModel.pasteClipboard() },
                onDuplicate = { viewModel.duplicateSelected() },
                onDelete = { viewModel.deleteSelected() },
                onSelectAll = { viewModel.selectAll() },
                onToggleTrueView = { viewModel.updateView { it.copy(trueView = !it.trueView, clearPathsMode = false) } },
                onToggleClearPaths = { viewModel.toggleClearPathsMode() },
                onToggleGrid = { viewModel.updateView { it.copy(showGrid = !it.showGrid) } },
                onToggleHoop = { viewModel.updateView { it.copy(showHoop = !it.showHoop) } },
                onToggleNeedlePoints = { viewModel.updateView { it.copy(showNeedlePoints = !it.showNeedlePoints) } },
                onToggleConnectors = { viewModel.updateView { it.copy(showConnectors = !it.showConnectors) } },
                onToggleRulers = { viewModel.updateView { it.copy(showRulers = !it.showRulers) } },
                onToggleStartEndMarkers = { viewModel.updateView { it.copy(showStartEndMarkers = !it.showStartEndMarkers) } },
                onCycleFabric = {
                    val values = CanvasFabric.entries
                    val next = values[(values.indexOf(state.view.canvasFabric) + 1) % values.size]
                    viewModel.updateView { it.copy(canvasFabric = next) }
                },
                onToggleSlowRedraw = { viewModel.toggleSlowRedraw() },
                onShowZoomDialog = { showZoomDialog = true },
                onSelectStructureTool = { viewModel.selectTool(ToolMode.SELECT_STRUCTURE) },
                onManualContourTool = { viewModel.selectTool(ToolMode.MANUAL_CONTOUR) },
                onExtractOutlineTool = { viewModel.selectTool(ToolMode.EXTRACT_OUTLINE) },
                onReversePath = { viewModel.reverseSelectedPath() },
                onMoveToDesignStart = { viewModel.moveObjectToDesignStart() },
                onMoveToDesignEnd = { viewModel.moveObjectToDesignEnd() },
                onSelectWholeStructureAutoInner = { viewModel.selectWholeStructureAutoInner() },
                onToggleAutoInnerSelection = { viewModel.toggleAutoInnerSelection() },
                onSelectPartTool = { viewModel.selectTool(ToolMode.SELECT_PART) },
                onBreakApartParts = { viewModel.breakApartIntoParts() },
                onConvertStitchType = { st -> viewModel.updateSelectedStitchParams { it.copy(stitchType = st) } },
                onShowThinDensityDialog = {
                    thinPreselectedColorIndex = null
                    showThinDensityDialog = true
                },
                onShowSplitDesignDialog = { showSplitDesignDialog = true },
                onShowResizeDialog = { showResizeDialog = true },
                onShowColorManagerDialog = { showColorManagerDialog = true },
                onShowMergeDialog = { showMergeDialog = true },
                onShowMachineStartPathDialog = { showMachineStartPathDialog = true },
                onShowCleanStitchesDialog = { showCleanStitchesDialog = true },
                onShowRemoveShortJumpsDialog = { showRemoveShortJumpsDialog = true },
                onShowLeadInJumpDialog = { showLeadInJumpDialog = true },
                onShowSpeedOptimizeDialog = { showSpeedOptimizeDialog = true },
                onShowTrimManagerDialog = { showTrimManagerDialog = true },
                onApplyTopChenilleChainContourStart = { viewModel.applyTopChenilleChainContourStart() },
                onRemoveAllExcessTrimsAndConnect = { viewModel.removeAllExcessTrimsAndConnect() },
                onShowWilcomProToolsDialog = { showWilcomProToolsDialog = true },
                onStartEndAtLastStitch = { viewModel.setStartEndAtLastStitch() },
                onShowStartEndDialog = { showStartEndDialog = true },
                onMirrorH = { viewModel.mirrorSelected(horizontal = true) },
                onMirrorV = { viewModel.mirrorSelected(horizontal = false) },
                onRotate90 = { viewModel.rotateSelected(90f) },
                onCenterToHoop = { viewModel.alignSelectedToHoop() },
                onShowHoopDialog = { showHoopDialog = true },
                onShowFabricDialog = { showFabricDialog = true },
                onToggleColorObjectList = {
                    viewModel.updateDockers { it.copy(colorObjectList = !it.colorObjectList) }
                },
                onToggleProperties = {
                    viewModel.updateDockers { it.copy(objectProperties = !it.objectProperties) }
                },
                onToggleThemeMode = {
                    viewModel.updateView { it.copy(darkStudioChrome = !it.darkStudioChrome) }
                },
                onToggleArabic = { viewModel.toggleArabicUi() },
                onToggleEditLock = { viewModel.toggleEditLock() }
            )

            // 2. Document Tabs Strip
            DocumentTabsBar(
                state = state,
                onSelectTab = { viewModel.switchTab(it) },
                onCloseTab = { viewModel.closeTab(it) },
                onNewTab = { viewModel.newBlankDesignTab() }
            )

            // 3. Standard & View Toolbar
            StandardAndViewToolbar(
                state = state,
                onNew = { viewModel.newBlankDesignTab() },
                onOpenSaved = { showSavedDialog = true },
                onSave = { viewModel.saveCurrentDesign() },
                onExportDst = { launchExport("dst") },
                onExportDsb = { launchExport("dsb") },
                onExportEmp = { launchExport("emp") },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onDuplicate = { viewModel.duplicateSelected() },
                onDelete = { viewModel.deleteSelected() },
                onToggleTrueView = { viewModel.updateView { it.copy(trueView = !it.trueView, clearPathsMode = false) } },
                onToggleClearPaths = { viewModel.toggleClearPathsMode() },
                onToggleGrid = { viewModel.updateView { it.copy(showGrid = !it.showGrid) } },
                onToggleHoop = { viewModel.updateView { it.copy(showHoop = !it.showHoop) } },
                onToggleSlowRedraw = { viewModel.toggleSlowRedraw() },
                onZoomIn = { viewModel.zoomIn() },
                onZoomOut = { viewModel.zoomOut() },
                onZoomFit = { viewModel.zoomToFit() },
                onShowZoomDialog = { showZoomDialog = true },
                onSelectStructureTool = { viewModel.selectTool(ToolMode.SELECT_STRUCTURE) },
                onManualContourTool = { viewModel.selectTool(ToolMode.MANUAL_CONTOUR) },
                onExtractOutlineTool = { viewModel.selectTool(ToolMode.EXTRACT_OUTLINE) },
                onReversePath = { viewModel.reverseSelectedPath() },
                onMoveToDesignStart = { viewModel.moveObjectToDesignStart() },
                onMoveToDesignEnd = { viewModel.moveObjectToDesignEnd() },
                onToggleAutoInnerSelection = { viewModel.toggleAutoInnerSelection() },
                onSelectPartTool = { viewModel.selectTool(ToolMode.SELECT_PART) },
                onBreakApartParts = { viewModel.breakApartIntoParts() },
                onShowThinDensityDialog = {
                    thinPreselectedColorIndex = null
                    showThinDensityDialog = true
                },
                onShowSplitDesignDialog = { showSplitDesignDialog = true },
                onShowResizeDialog = { showResizeDialog = true },
                onShowColorManagerDialog = { showColorManagerDialog = true },
                onShowMergeDialog = { showMergeDialog = true },
                onShowMachineStartPathDialog = { showMachineStartPathDialog = true },
                onShowCleanStitchesDialog = { showCleanStitchesDialog = true },
                onShowRemoveShortJumpsDialog = { showRemoveShortJumpsDialog = true },
                onShowLeadInJumpDialog = { showLeadInJumpDialog = true },
                onShowSpeedOptimizeDialog = { showSpeedOptimizeDialog = true },
                onShowTrimManagerDialog = { showTrimManagerDialog = true },
                onApplyTopChenilleChainContourStart = { viewModel.applyTopChenilleChainContourStart() },
                onRemoveAllExcessTrimsAndConnect = { viewModel.removeAllExcessTrimsAndConnect() },
                onShowWilcomProToolsDialog = { showWilcomProToolsDialog = true },
                onStartEndAtLastStitch = { viewModel.setStartEndAtLastStitch() },
                onToggleEditLock = { viewModel.toggleEditLock() }
            )
            HorizontalDivider()

            // 4. Main Workspace: Left Toolbox + Center CAD Viewport + Right Dockers
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWide = maxWidth >= 720.dp

                Row(modifier = Modifier.fillMaxSize()) {
                    // Left Digitizing Toolbox
                    LeftDigitizingToolbox(
                        state = state,
                        onSelectTool = { viewModel.selectTool(it) },
                        onOpenLettering = { showLetteringDialog = true },
                        onOpenMonogram = { showMonogramDialog = true },
                        onPickBackdropImage = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )

                    // Center CAD Canvas Viewport
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        EmbroideryCanvasViewport(
                            state = state,
                            onSelectObject = { viewModel.selectObject(it) },
                            onCursorMove = { viewModel.updateCursorMm(it) },
                            onZoomPan = { z, p -> viewModel.setZoomAndPan(z, p) },
                            onAddDraftPoint = { viewModel.addDraftPoint(it) },
                            onUndoDraftPoint = { viewModel.undoDraftPoint() },
                            onCancelDraft = { viewModel.cancelDraft() },
                            onFinishDraft = { viewModel.finishDraft() },
                            onCommitDragUndo = { viewModel.commitUndoSnapshotBeforeDrag() },
                            onTranslateSelected = { dx, dy -> viewModel.translateSelected(dx, dy) },
                            onScaleSelected = { sx, sy, piv -> viewModel.scaleSelected(sx, sy, piv) },
                            onRotateSelected = { deg, piv -> viewModel.rotateSelected(deg, piv, recordUndo = false) },
                            onUpdateStitchAngle = { deg ->
                                viewModel.updateSelectedStitchParams { it.copy(stitchAngleDeg = deg) }
                            },
                            onUpdateReshapeNode = { objId, isRailB, idx, pt ->
                                viewModel.updateReshapeNode(objId, isRailB, idx, pt)
                            },
                            onAddPrimitive = { tool, p1, p2 -> viewModel.addDrawnPrimitive(tool, p1, p2) },
                            onMeasureSegment = { a, b -> viewModel.setMeasureSegment(a, b) },
                            onZoomBox = { p1, p2, wPx, hPx, baseScale ->
                                viewModel.zoomToRect(p1, p2, wPx, hPx, baseScale)
                            },
                            onViewportMeasured = { wPx, hPx, baseScale ->
                                viewModel.onViewportMeasured(wPx, hPx, baseScale)
                            },
                            onSelectPartBox = { p1, p2 ->
                                viewModel.selectOrIsolatePartInRect(p1, p2)
                            },
                            onSelectStructureBox = { p1, p2 ->
                                viewModel.selectStructureInRect(p1, p2)
                            },
                            onSelectWholeStructureAutoInner = { viewModel.selectWholeStructureAutoInner() },
                            onSetAutoInnerInsetMm = { viewModel.setAutoInnerInsetMm(it) },
                            onIsolateInnerSelection = { viewModel.isolateInnerSelectionAsPart() },
                            onConvertContourToBorder = { asSatin -> viewModel.convertInnerContourToBorder(asSatin) },
                            onDeleteInnerStitches = { viewModel.deleteInnerSelectedStitches() },
                            onDismissInnerSelection = { viewModel.dismissInnerSelection() },
                            onDeleteSelected = { viewModel.deleteSelected() },
                            onBreakApartParts = { viewModel.breakApartIntoParts() },
                            onToggleKeepLastStitch = { viewModel.toggleKeepStartEndAtLastStitch() },
                            onPickCustomStartPoint = { pt -> viewModel.setMachineStartAtCanvasPoint(pt) },
                            onTrimCanvasTap = { pt, addMode -> viewModel.handleCanvasTrimTap(pt, addMode) },
                            onDeselectAll = { viewModel.deselectAll() },
                            onToggleEditLock = { viewModel.toggleEditLock() },
                            onAddManualContourPoint = { viewModel.addManualContourPoint(it) },
                            onUndoManualContourPoint = { viewModel.undoManualContourPoint() },
                            onClearManualContourDraft = { viewModel.clearManualContourDraft() },
                            onFinishManualContour = { pts, smooth -> viewModel.finishManualContourSelection(pts, smooth) },
                            onConvertContourToFill = { viewModel.convertManualContourToTatamiFill() },
                            onStartNewManualContour = { viewModel.startNewManualContour() },
                            onApplyTopChenilleChainContourStart = { viewModel.applyTopChenilleChainContourStart() },
                            onToggleContourConnectWithoutTrim = { viewModel.toggleContourConnectWithoutTrim() },
                            onRemoveAllExcessTrimsAndConnect = { viewModel.removeAllExcessTrimsAndConnect() },
                            onExtractOutlineTap = { pt -> viewModel.extractOutlineAtCanvasPoint(pt) },
                            onIsolateAsOutline = { viewModel.isolateManualSelectionAsExtractedOutline() },
                            onSetExtractedStartFromTop = { viewModel.setSelectedOutlineStartSide(fromTop = true) },
                            onSetExtractedStartFromBottom = { viewModel.setSelectedOutlineStartSide(fromTop = false) },
                            onReverseExtractedPath = { viewModel.reverseSelectedPath() },
                            onDeleteExtractedPermanently = {
                                val targetId = state.selectedObjectIds.firstOrNull()
                                if (targetId != null) viewModel.deleteObjectById(targetId)
                                else viewModel.deleteSelected()
                            },
                            onBeginScaleDrag = { viewModel.beginScaleDragSession() },
                            onScaleDragPreview = { sx, sy, piv -> viewModel.updateScaleDragPreview(sx, sy, piv) },
                            onCommitScaleDrag = { sx, sy, piv -> viewModel.commitScaleDragSession(sx, sy, piv) },
                            onCancelScaleDrag = { viewModel.cancelScaleDragSession() },
                            onSelectAll = { viewModel.selectAll() },
                            onOpenResizeDialog = { showResizeDialog = true }
                        )

                        // On compact portrait screens, dockers slide over right edge
                        if (!isWide) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                            ) {
                                AnimatedVisibility(visible = state.dockers.colorObjectList) {
                                    ColorObjectListDocker(
                                        state = state,
                                        onSelectObject = { viewModel.selectObject(it) },
                                        onToggleVisible = { viewModel.toggleObjectVisible(it) },
                                        onToggleLocked = { viewModel.toggleObjectLocked(it) },
                                        onMoveSequence = { id, d -> viewModel.moveObjectSequence(id, d) },
                                        onToggleByColor = {
                                            viewModel.updateDockers { it.copy(colorListByColor = !it.colorListByColor) }
                                        },
                                        onSplitColor = { ci -> viewModel.splitColorIntoSeparateColors(ci) },
                                        onThinColor = { ci ->
                                            thinPreselectedColorIndex = ci
                                            showThinDensityDialog = true
                                        },
                                        onDeleteColor = { ci -> viewModel.deleteColor(ci) },
                                        onOpenColorManager = { showColorManagerDialog = true },
                                        onReversePath = { id -> viewModel.reverseSelectedPath(id) },
                                        onStartFromTop = { id -> viewModel.setSelectedOutlineStartSide(fromTop = true, objectId = id) },
                                        onStartFromBottom = { id -> viewModel.setSelectedOutlineStartSide(fromTop = false, objectId = id) },
                                        onMoveToStart = { id -> viewModel.moveObjectToDesignStart(id) },
                                        onMoveToEnd = { id -> viewModel.moveObjectToDesignEnd(id) },
                                        onDeleteObject = { id -> viewModel.deleteObjectById(id) },
                                        onIsolateAsOutline = { viewModel.isolateManualSelectionAsExtractedOutline() },
                                        onClose = { viewModel.updateDockers { it.copy(colorObjectList = false) } }
                                    )
                                }
                                AnimatedVisibility(visible = state.dockers.objectProperties) {
                                    ObjectPropertiesDocker(
                                        state = state,
                                        onUpdateParams = { viewModel.updateSelectedStitchParams(it) },
                                        onUpdateExactSize = { w, h, cx, cy -> viewModel.updateSelectedExactSize(w, h, cx, cy) },
                                        onResizeWholeDesign = { sx, sy ->
                                            viewModel.resizeDesignOrSelection(sx, sy, wholeDesign = true, centerAtOrigin = true)
                                        },
                                        onMirrorH = { viewModel.mirrorSelected(true) },
                                        onMirrorV = { viewModel.mirrorSelected(false) },
                                        onRotate90 = { viewModel.rotateSelected(90f) },
                                        onCenterToHoop = { viewModel.alignSelectedToHoop() },
                                        onOpenThinDensityDialog = {
                                            thinPreselectedColorIndex = null
                                            showThinDensityDialog = true
                                        },
                                        onOpenResizeDialog = { showResizeDialog = true },
                                        onReversePath = { viewModel.reverseSelectedPath() },
                                        onMoveToStart = { viewModel.moveObjectToDesignStart() },
                                        onMoveToEnd = { viewModel.moveObjectToDesignEnd() },
                                        onDeleteSelected = { viewModel.deleteSelected() },
                                        onClose = { viewModel.updateDockers { it.copy(objectProperties = false) } }
                                    )
                                }
                            }
                        }
                    }

                    // On wide / tablet screens, dockers sit cleanly beside canvas
                    if (isWide) {
                        AnimatedVisibility(visible = state.dockers.colorObjectList) {
                            ColorObjectListDocker(
                                state = state,
                                onSelectObject = { viewModel.selectObject(it) },
                                onToggleVisible = { viewModel.toggleObjectVisible(it) },
                                onToggleLocked = { viewModel.toggleObjectLocked(it) },
                                onMoveSequence = { id, d -> viewModel.moveObjectSequence(id, d) },
                                onToggleByColor = {
                                    viewModel.updateDockers { it.copy(colorListByColor = !it.colorListByColor) }
                                },
                                onSplitColor = { ci -> viewModel.splitColorIntoSeparateColors(ci) },
                                onThinColor = { ci ->
                                    thinPreselectedColorIndex = ci
                                    showThinDensityDialog = true
                                },
                                onDeleteColor = { ci -> viewModel.deleteColor(ci) },
                                onOpenColorManager = { showColorManagerDialog = true },
                                onReversePath = { id -> viewModel.reverseSelectedPath(id) },
                                onStartFromTop = { id -> viewModel.setSelectedOutlineStartSide(fromTop = true, objectId = id) },
                                onStartFromBottom = { id -> viewModel.setSelectedOutlineStartSide(fromTop = false, objectId = id) },
                                onMoveToStart = { id -> viewModel.moveObjectToDesignStart(id) },
                                onMoveToEnd = { id -> viewModel.moveObjectToDesignEnd(id) },
                                onDeleteObject = { id -> viewModel.deleteObjectById(id) },
                                onIsolateAsOutline = { viewModel.isolateManualSelectionAsExtractedOutline() },
                                onClose = { viewModel.updateDockers { it.copy(colorObjectList = false) } }
                            )
                        }
                        AnimatedVisibility(visible = state.dockers.objectProperties) {
                            ObjectPropertiesDocker(
                                state = state,
                                onUpdateParams = { viewModel.updateSelectedStitchParams(it) },
                                onUpdateExactSize = { w, h, cx, cy -> viewModel.updateSelectedExactSize(w, h, cx, cy) },
                                onResizeWholeDesign = { sx, sy ->
                                    viewModel.resizeDesignOrSelection(sx, sy, wholeDesign = true, centerAtOrigin = true)
                                },
                                onMirrorH = { viewModel.mirrorSelected(true) },
                                onMirrorV = { viewModel.mirrorSelected(false) },
                                onRotate90 = { viewModel.rotateSelected(90f) },
                                onCenterToHoop = { viewModel.alignSelectedToHoop() },
                                onOpenThinDensityDialog = {
                                    thinPreselectedColorIndex = null
                                    showThinDensityDialog = true
                                },
                                onOpenResizeDialog = { showResizeDialog = true },
                                onReversePath = { viewModel.reverseSelectedPath() },
                                onMoveToStart = { viewModel.moveObjectToDesignStart() },
                                onMoveToEnd = { viewModel.moveObjectToDesignEnd() },
                                onDeleteSelected = { viewModel.deleteSelected() },
                                onClose = { viewModel.updateDockers { it.copy(objectProperties = false) } }
                            )
                        }
                    }
                }
            }

            // 5. Bottom My Threads Palette + Slow Redraw Player + Status Bar
            BottomPaletteAndStatusBar(
                state = state,
                onSelectColor = { viewModel.setActiveColor(it) },
                onOpenThreadChart = { showThreadChartDialog = true },
                onToggleColorObjectList = {
                    viewModel.updateDockers { it.copy(colorObjectList = !it.colorObjectList) }
                },
                onToggleProperties = {
                    viewModel.updateDockers { it.copy(objectProperties = !it.objectProperties) }
                },
                onTogglePlayPauseSlowRedraw = { viewModel.togglePlayPauseSlowRedraw() },
                onStopSlowRedraw = { viewModel.stopSlowRedraw() },
                onScrubSlowRedraw = { viewModel.scrubSlowRedraw(it) },
                onChangeSlowRedrawSpeed = { viewModel.setSlowRedrawSpeed(it) },
                onOpenZoomDialog = { showZoomDialog = true },
                onOpenStartEndDialog = { showStartEndDialog = true },
                onOpenColorManager = { showColorManagerDialog = true },
                onOpenResizeDialog = { showResizeDialog = true }
            )
        }
    }

    // --- Modals ---
    if (showLetteringDialog) {
        LetteringDialog(
            arabicUi = state.arabicUi,
            onDismiss = { showLetteringDialog = false },
            onConfirm = { text, h, sp, fs, curve, rad, st ->
                viewModel.addLetteringObject(text, h, sp, fs, curve, rad, st)
                showLetteringDialog = false
            }
        )
    }

    if (showMonogramDialog) {
        MonogramDialog(
            arabicUi = state.arabicUi,
            onDismiss = { showMonogramDialog = false },
            onConfirm = { initials, frameStyle, h ->
                viewModel.addMonogramObject(initials, frameStyle, h)
                showMonogramDialog = false
            }
        )
    }

    if (showWorksheetDialog) {
        ProductionWorksheetDialog(
            doc = state.activeDoc,
            arabicUi = state.arabicUi,
            onDismiss = { showWorksheetDialog = false },
            onExportDst = { launchExport("dst") },
            onExportDsb = { launchExport("dsb") },
            onExportEmp = { launchExport("emp") }
        )
    }

    if (showHoopDialog) {
        HoopSelectionDialog(
            currentHoopId = state.activeDoc.hoopId,
            arabicUi = state.arabicUi,
            onSelect = { viewModel.setHoop(it) },
            onDismiss = { showHoopDialog = false }
        )
    }

    if (showFabricDialog) {
        FabricAssistantDialog(
            currentFabricId = state.activeDoc.fabricId,
            arabicUi = state.arabicUi,
            onSelect = { viewModel.setFabricPreset(it) },
            onDismiss = { showFabricDialog = false }
        )
    }

    if (showSavedDialog) {
        SavedDesignsDialog(
            designs = savedDesigns,
            arabicUi = state.arabicUi,
            onOpenSaved = { viewModel.loadSavedDesign(it) },
            onDeleteSaved = { viewModel.deleteSavedDesign(it) },
            onOpenFloralTemplate = { viewModel.openFloralTemplateTab() },
            onImportExternalFile = { importLauncher.launch(arrayOf("*/*")) },
            onDismiss = { showSavedDialog = false }
        )
    }

    if (showThreadChartDialog) {
        ThreadChartPickerDialog(
            arabicUi = state.arabicUi,
            onAddThread = { viewModel.addThreadToPalette(it) },
            onDismiss = { showThreadChartDialog = false }
        )
    }

    if (showThinDensityDialog) {
        val selStitches = state.activeDoc.objects
            .filter { it.id in state.selectedObjectIds }
            .sumOf { it.stitchCount }
        ThinDensityDialog(
            doc = state.activeDoc,
            hasSelection = state.selectedObjectIds.isNotEmpty(),
            selectedStitchesCount = selStitches,
            arabicUi = state.arabicUi,
            preselectedColorIndex = thinPreselectedColorIndex,
            onConfirm = { pct, minMm, strip, whole, targetColor, targetChenille ->
                viewModel.thinDensity(
                    reductionPercent = pct,
                    minStitchMm = minMm,
                    stripUnderlay = strip,
                    wholeDesign = whole,
                    targetColorIndex = targetColor,
                    chenilleMode = true,
                    targetChenilleType = targetChenille
                )
            },
            onDismiss = {
                thinPreselectedColorIndex = null
                showThinDensityDialog = false
            }
        )
    }

    if (showResizeDialog) {
        val selectedObjs = state.activeDoc.objects.filter { it.id in state.selectedObjectIds }
        val selBounds = if (selectedObjs.isNotEmpty()) {
            StitchEngine.boundsOfObjects(selectedObjs).takeIf { it.width > 0f || it.height > 0f }
        } else null
        val selStitches = selectedObjs.sumOf { it.stitchCount }
        ResizeDesignDialog(
            doc = state.activeDoc,
            hasSelection = selectedObjs.isNotEmpty(),
            selectedBounds = selBounds,
            selectedStitchesCount = selStitches,
            preferWholeDesign = selectedObjs.isEmpty() || selectedObjs.size >= state.activeDoc.objects.size || state.activeTool != ToolMode.SELECT_PART,
            arabicUi = state.arabicUi,
            onConfirm = { sx, sy, wholeDesign, centerAtOrigin ->
                viewModel.resizeDesignOrSelection(sx, sy, wholeDesign, centerAtOrigin)
            },
            onDismiss = { showResizeDialog = false }
        )
    }

    if (showColorManagerDialog) {
        ColorManagerDialog(
            doc = state.activeDoc,
            arabicUi = state.arabicUi,
            onMergeColors = { srcSet, targetIdx, insertTrim ->
                viewModel.mergeColors(srcSet, targetIdx, insertTrim)
            },
            onSplitColor = { ci -> viewModel.splitColorIntoSeparateColors(ci) },
            onDeleteColor = { ci -> viewModel.deleteColor(ci) },
            onThinColor = { ci ->
                thinPreselectedColorIndex = ci
                showThinDensityDialog = true
            },
            onThinAllColors = {
                thinPreselectedColorIndex = null
                showThinDensityDialog = true
            },
            onAddThread = { thread -> viewModel.addNewThreadColor(thread, assignToSelection = false) },
            onDismiss = { showColorManagerDialog = false }
        )
    }

    if (showMergeDialog) {
        MergeDesignsDialog(
            tabs = state.tabs,
            activeTabIndex = state.activeTabIndex,
            savedDesigns = savedDesigns,
            arabicUi = state.arabicUi,
            onMergeTab = { tabIdx, placement, keepColors ->
                state.tabs.getOrNull(tabIdx)?.let { other ->
                    viewModel.mergeWithDocument(other, placement, keepColors)
                }
            },
            onMergeSaved = { savedId, placement, keepColors ->
                viewModel.mergeWithSavedDesign(savedId, placement, keepColors)
            },
            onMergeTemplate = { key, placement, keepColors ->
                val tmpl = when (key) {
                    "floral" -> SampleDesigns.createFloralMotifTemplate()
                    else -> SampleDesigns.createWilcomCrestDesign()
                }
                viewModel.mergeWithDocument(tmpl, placement, keepColors)
            },
            onPickFileToMerge = { placement, keepColors ->
                pendingMergePlacement = placement
                pendingMergeKeepColors = keepColors
                mergeImportLauncher.launch(arrayOf("*/*"))
            },
            onDismiss = { showMergeDialog = false }
        )
    }

    if (showSplitDesignDialog) {
        SplitDesignDialog(
            hasSelection = state.selectedObject != null,
            arabicUi = state.arabicUi,
            onConfirm = { vert, selOnly ->
                viewModel.splitDesignPreservingStartEnd(vert, selOnly)
            },
            onDismiss = { showSplitDesignDialog = false }
        )
    }

    if (showStartEndDialog) {
        StartEndDialog(
            doc = state.activeDoc,
            arabicUi = state.arabicUi,
            onSelectMode = { mode -> viewModel.setStartEndMode(mode) },
            onOpenMachineStartPath = { showMachineStartPathDialog = true },
            onDismiss = { showStartEndDialog = false }
        )
    }

    if (showMachineStartPathDialog) {
        MachineStartPathDialog(
            doc = state.activeDoc,
            arabicUi = state.arabicUi,
            onApplyDirection = { dir, keepColors ->
                viewModel.applyMachineStartDirection(dir, keepColors)
            },
            onPickPointOnCanvas = { keepColors ->
                viewModel.activateCustomStartPointTool(keepColors)
            },
            onDismiss = { showMachineStartPathDialog = false }
        )
    }

    if (showCleanStitchesDialog) {
        CleanStitchesAndTrimsDialog(
            doc = state.activeDoc,
            hasSelection = state.selectedObjectIds.isNotEmpty(),
            selectedObjectIds = state.selectedObjectIds,
            arabicUi = state.arabicUi,
            onConfirm = { wholeDesign, removeDead, minDeadMm, removeTrims, minJumpMm ->
                viewModel.cleanDeadStitchesAndTrims(
                    wholeDesign = wholeDesign,
                    removeDeadStitches = removeDead,
                    minDeadStitchMm = minDeadMm,
                    removePhantomTrims = removeTrims,
                    minJumpTrimMm = minJumpMm
                )
            },
            onDismiss = { showCleanStitchesDialog = false }
        )
    }

    if (showRemoveShortJumpsDialog) {
        RemoveShortJumpsDialog(
            doc = state.activeDoc,
            hasSelection = state.selectedObjectIds.isNotEmpty(),
            selectedObjectIds = state.selectedObjectIds,
            arabicUi = state.arabicUi,
            onConfirm = { wholeDesign, maxJumpDistanceMm ->
                viewModel.removeShortJumps(
                    wholeDesign = wholeDesign,
                    maxJumpDistanceMm = maxJumpDistanceMm
                )
            },
            onDismiss = { showRemoveShortJumpsDialog = false }
        )
    }

    if (showLeadInJumpDialog) {
        LeadInJumpDialog(
            doc = state.activeDoc,
            arabicUi = state.arabicUi,
            onApplyJump = { distanceCm, direction, fromHoopCenter ->
                viewModel.applyLeadInJump(distanceCm, direction, fromHoopCenter)
            },
            onDismiss = { showLeadInJumpDialog = false }
        )
    }

    if (showSpeedOptimizeDialog) {
        SpeedOptimizeDialog(
            doc = state.activeDoc,
            hasSelection = state.selectedObjectIds.isNotEmpty(),
            selectedObjectIds = state.selectedObjectIds,
            arabicUi = state.arabicUi,
            onConfirm = { wholeDesign, level, keepColorsSeparate ->
                viewModel.optimizeForMachineSpeed(wholeDesign, level, keepColorsSeparate)
            },
            onDismiss = { showSpeedOptimizeDialog = false }
        )
    }

    if (showTrimManagerDialog) {
        TrimManagerDialog(
            doc = state.activeDoc,
            hasSelection = state.selectedObjectIds.isNotEmpty(),
            arabicUi = state.arabicUi,
            onPickTapTrimPoint = { addMode -> viewModel.activateTrimTapTool(addMode) },
            onAddTrimManual = { whole, includeColors -> viewModel.addTrimManual(whole, includeColors) },
            onRemoveTrimManual = { whole, disableColors -> viewModel.removeTrimsManual(whole, disableColors) },
            onApplyAutoTrimSettings = { onColor, jumpMm, shortMm ->
                viewModel.applyAutoTrimSettings(onColor, jumpMm, shortMm)
            },
            onDismiss = { showTrimManagerDialog = false }
        )
    }

    if (showWilcomProToolsDialog) {
        WilcomProToolsDialog(
            doc = state.activeDoc,
            hasSelection = state.selectedObjectIds.isNotEmpty(),
            arabicUi = state.arabicUi,
            onObjectSelect = { viewModel.activateObjectSelectMode() },
            onAutoInnerStructure = { viewModel.selectWholeStructureAutoInner() },
            onClosestJoin = { whole, keepColors -> viewModel.applyClosestJoin(whole, keepColors) },
            onRemoveOverlaps = { whole -> viewModel.removeOverlaps(whole) },
            onTieInOut = { whole, enable -> viewModel.applyTieInOut(whole, enable) },
            onPullComp = { whole, compMm -> viewModel.applyPullCompensation(whole, compMm) },
            onAutoUnderlay = { whole, enable -> viewModel.applyAutoUnderlay(whole, enable) },
            onAutoFitHoop = { viewModel.autoFitDesignToHoop() },
            onConnectPathsNoTrim = { whole, diffColors -> viewModel.connectPathsWithoutTrim(whole, diffColors) },
            onRestorePathsWithTrim = { whole -> viewModel.restorePathsWithTrim(whole) },
            onOffsetChainOutline = { whole, offMm ->
                viewModel.addOffsetOutlineBorder(wholeDesign = whole, isSatinBorder = false, offsetMm = offMm)
            },
            onSatinBorder = { whole, offMm, widthMm ->
                viewModel.addOffsetOutlineBorder(wholeDesign = whole, isSatinBorder = true, offsetMm = offMm, borderWidthMm = widthMm)
            },
            onQuickConvertStitch = { whole, preset, addChain ->
                viewModel.quickConvertDesignStitch(wholeDesign = whole, preset = preset, addChainBorderOnMoss = addChain)
            },
            onDismiss = { showWilcomProToolsDialog = false }
        )
    }

    if (showZoomDialog) {
        ZoomPresetsDialog(
            currentZoom = state.zoom,
            arabicUi = state.arabicUi,
            autoPathDetailOnZoom = state.view.autoPathDetailOnZoom,
            clearPathsMode = state.view.clearPathsMode,
            onToggleAutoPathDetail = { viewModel.setAutoPathDetailOnZoom(it) },
            onToggleClearPaths = { viewModel.toggleClearPathsMode() },
            onSelectPercent = { pct -> viewModel.setZoomPercent(pct) },
            onZoomFit = { viewModel.zoomToFit() },
            onResetCenter = { viewModel.zoom100() },
            onDismiss = { showZoomDialog = false }
        )
    }

    val bmp = pendingBackdropBitmap
    if (bmp != null) {
        BackdropActionDialog(
            bitmap = bmp,
            arabicUi = state.arabicUi,
            onPlaceBackdropOnly = { viewModel.setBackdropBitmap(bmp, autoDigitizeNow = false) },
            onAutoDigitize = { viewModel.setBackdropBitmap(bmp, autoDigitizeNow = true) },
            onDismiss = { pendingBackdropBitmap = null }
        )
    }
    }
}
