package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DesignEntity
import com.example.data.DesignRepository
import com.example.data.DesignSerializer
import com.example.data.WilcomDatabase
import com.example.engine.AutoDigitizer
import com.example.engine.DstCodec
import com.example.engine.SampleDesigns
import com.example.engine.StitchEngine
import com.example.engine.ThreadCatalog
import com.example.model.CanvasFabric
import com.example.model.DesignDocument
import com.example.model.EmbroideryObject
import com.example.model.LetteringCurve
import com.example.model.LetteringFontStyle
import com.example.model.LeadInJumpDirection
import com.example.model.MachineFormat
import com.example.model.MachineStartDirection
import com.example.model.ObjectGeometry
import com.example.model.PointMm
import com.example.model.QuickStitchPreset
import com.example.model.RectMm
import com.example.model.StartEndMode
import com.example.model.StitchKind
import com.example.model.StitchParams
import com.example.model.StitchPoint
import com.example.model.StitchType
import com.example.model.TatamiPattern
import com.example.model.ThreadColor
import com.example.model.ToolMode
import com.example.model.UnderlayType
import com.example.selection.DesignAutoInnerSelection
import com.example.selection.WilcomStudioAutoInnerEngine
import com.example.util.LocaleNumberUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class ViewSettings(
    val trueView: Boolean = true,
    val clearPathsMode: Boolean = false,
    val autoPathDetailOnZoom: Boolean = true,
    val showGrid: Boolean = true,
    val showHoop: Boolean = true,
    val showRulers: Boolean = true,
    val showNeedlePoints: Boolean = false,
    val showConnectors: Boolean = false,
    val showOutlines: Boolean = false,
    val showStartEndMarkers: Boolean = true,
    val canvasFabric: CanvasFabric = CanvasFabric.WHITE_COTTON,
    val darkStudioChrome: Boolean = true
)

data class SlowRedrawState(
    val active: Boolean = false,
    val isPlaying: Boolean = false,
    val currentStitchIndex: Int = 0,
    val speedSpm: Int = 600
)

data class DockerVisibility(
    val colorObjectList: Boolean = false,
    val objectProperties: Boolean = false,
    val colorListByColor: Boolean = false
)

private fun safeDefaultDesignDocument(): DesignDocument =
    runCatching { SampleDesigns.createWilcomCrestDesign() }
        .getOrElse { SampleDesigns.createBlankDesign(1) }

data class WilcomUiState(
    val tabs: List<DesignDocument> = listOf(safeDefaultDesignDocument()),
    val activeTabIndex: Int = 0,
    val activeTool: ToolMode = ToolMode.SELECT,
    val activeColorIndex: Int = 4,
    val selectedObjectIds: Set<String> = emptySet(),
    val clipboard: List<EmbroideryObject> = emptyList(),
    val zoom: Float = 1.0f,
    val panMm: PointMm = PointMm(0f, 0f),
    val cursorMm: PointMm = PointMm(0f, 0f),
    val view: ViewSettings = ViewSettings(),
    val dockers: DockerVisibility = DockerVisibility(),
    val slowRedraw: SlowRedrawState = SlowRedrawState(),
    val draftPoints: List<PointMm> = emptyList(),
    val draftColumnPairs: List<Pair<PointMm, PointMm>> = emptyList(),
    val pendingLeftPoint: PointMm? = null,
    val measureStart: PointMm? = null,
    val measureEnd: PointMm? = null,
    val backdropBitmap: Bitmap? = null,
    val backdropOpacity: Float = 0.35f,
    val showBackdrop: Boolean = true,
    val machineFormat: MachineFormat = MachineFormat.DST,
    val arabicUi: Boolean = true,
    val editLocked: Boolean = false,
    val autoInnerSelectionEnabled: Boolean = true,
    val autoInnerInsetMm: Float? = null,
    val activeOuterClipBoundsMm: RectMm? = null,
    val activeInnerSelection: DesignAutoInnerSelection? = null,
    val manualContourPoints: List<PointMm> = emptyList(),
    val contourConnectWithoutTrim: Boolean = true,
    val statusMessage: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
) {
    val activeDoc: DesignDocument
        get() = tabs.getOrElse(activeTabIndex) { tabs.firstOrNull() ?: SampleDesigns.createBlankDesign(1) }

    val selectedObject: EmbroideryObject?
        get() = activeDoc.objects.firstOrNull { it.id in selectedObjectIds }
}

class WilcomViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DesignRepository(WilcomDatabase.getInstance(application).designDao())

    val savedDesigns: StateFlow<List<DesignEntity>> = repository.savedDesigns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(WilcomUiState())
    val uiState: StateFlow<WilcomUiState> = _uiState.asStateFlow()

    private val undoStacks = mutableMapOf<String, ArrayDeque<DesignDocument>>()
    private val redoStacks = mutableMapOf<String, ArrayDeque<DesignDocument>>()
    private var playbackJob: Job? = null
    private var autoInnerJob: Job? = null
    private var splitColorJob: Job? = null
    private var extractOutlineJob: Job? = null
    private var isolatePartJob: Job? = null
    private var scaleDragJob: Job? = null
    private var scaleDragBaselineDoc: DesignDocument? = null
    private var scaleDragTargetIds: Set<String> = emptySet()
    private var nextDesignCounter = 2
    private var viewportWidthPx: Float = 800f
    private var viewportHeightPx: Float = 800f
    private var lastBasePxPerMm: Float = 3.2f
    private var hasAutoFittedFirstViewport = false
    private var customStartKeepColorGrouping: Boolean = true

    private fun guardEditUnlocked(): Boolean {
        if (!_uiState.value.editLocked) return true
        _uiState.update {
            it.copy(
                statusMessage = if (it.arabicUi) {
                    "التعديل مقفول — حرّك وكبّر براحتك أو اضغط فك القفل"
                } else {
                    "Edit Lock ON — pan/zoom safely or tap Unlock to edit"
                }
            )
        }
        return false
    }

    fun toggleEditLock() {
        _uiState.update { state ->
            val next = !state.editLocked
            val ar = state.arabicUi
            state.copy(
                editLocked = next,
                draftPoints = emptyList(),
                draftColumnPairs = emptyList(),
                pendingLeftPoint = null,
                manualContourPoints = emptyList(),
                statusMessage = if (next) {
                    if (ar) "🔒 تم قفل التعديل — حرّك وكبّر الرسمة براحتك بدون تغيير الغرز"
                    else "🔒 Edit Lock ON — pan & zoom freely without altering stitches"
                } else {
                    if (ar) "🔓 تم فك قفل التعديل — يمكنك التعديل الآن"
                    else "🔓 Edit Lock OFF — editing unlocked"
                }
            )
        }
    }

    private fun pushUndo(doc: DesignDocument) {
        val stack = undoStacks.getOrPut(doc.id) { ArrayDeque() }
        stack.addLast(doc)
        val maxEntries = when {
            doc.totalStitches > 80_000 -> 8
            doc.totalStitches > 30_000 -> 15
            doc.totalStitches > 10_000 -> 25
            else -> 40
        }
        while (stack.size > maxEntries) {
            stack.removeFirst()
        }
        redoStacks[doc.id]?.clear()
    }

    private fun updateActiveDoc(recordUndo: Boolean = true, transform: (DesignDocument) -> DesignDocument) {
        _uiState.update { state ->
            val current = state.activeDoc
            if (recordUndo) pushUndo(current)
            val updated = StitchEngine.syncStartEndAnchors(
                transform(current).copy(updatedAt = System.currentTimeMillis(), isDirty = true)
            )
            val newTabs = state.tabs.toMutableList()
            newTabs[state.activeTabIndex] = updated
            state.copy(
                tabs = newTabs,
                canUndo = (undoStacks[updated.id]?.isNotEmpty() == true),
                canRedo = (redoStacks[updated.id]?.isNotEmpty() == true)
            )
        }
    }

    fun undo() {
        val doc = _uiState.value.activeDoc
        val stack = undoStacks[doc.id] ?: return
        if (stack.isEmpty()) return
        val prev = StitchEngine.syncStartEndAnchors(stack.removeLast())
        redoStacks.getOrPut(doc.id) { ArrayDeque() }.addLast(doc)
        _uiState.update { state ->
            val newTabs = state.tabs.toMutableList()
            newTabs[state.activeTabIndex] = prev
            state.copy(
                tabs = newTabs,
                selectedObjectIds = state.selectedObjectIds.filter { id -> prev.objects.any { it.id == id } }.toSet(),
                canUndo = stack.isNotEmpty(),
                canRedo = true
            )
        }
        if (_uiState.value.activeInnerSelection != null) {
            refreshAutoInnerSelection(clearClip = true)
        }
    }

    fun redo() {
        val doc = _uiState.value.activeDoc
        val rStack = redoStacks[doc.id] ?: return
        if (rStack.isEmpty()) return
        val next = StitchEngine.syncStartEndAnchors(rStack.removeLast())
        undoStacks.getOrPut(doc.id) { ArrayDeque() }.addLast(doc)
        _uiState.update { state ->
            val newTabs = state.tabs.toMutableList()
            newTabs[state.activeTabIndex] = next
            state.copy(
                tabs = newTabs,
                canUndo = true,
                canRedo = rStack.isNotEmpty()
            )
        }
        if (_uiState.value.activeInnerSelection != null) {
            refreshAutoInnerSelection(clearClip = true)
        }
    }

    fun selectTool(tool: ToolMode) {
        val stopSlowRedraw = (tool == ToolMode.EXTRACT_OUTLINE || tool == ToolMode.MANUAL_CONTOUR) &&
            _uiState.value.slowRedraw.active
        if (stopSlowRedraw) {
            playbackJob?.cancel()
        }
        _uiState.update {
            val ar = it.arabicUi
            it.copy(
                activeTool = tool,
                draftPoints = emptyList(),
                draftColumnPairs = emptyList(),
                pendingLeftPoint = null,
                manualContourPoints = emptyList(),
                measureStart = null,
                measureEnd = null,
                slowRedraw = if (stopSlowRedraw) {
                    SlowRedrawState(active = false, isPlaying = false, currentStitchIndex = 0)
                } else it.slowRedraw,
                statusMessage = when (tool) {
                    ToolMode.EXTRACT_OUTLINE -> if (ar) {
                        "اضغط مباشرة على التحديد أو البرواز في الرسمة لنزعه وعزله"
                    } else {
                        "Tap directly on an outline or border stitch to extract it"
                    }
                    else -> it.statusMessage
                }
            )
        }
    }

    fun setActiveColor(colorIndex: Int) {
        val state = _uiState.value
        _uiState.update { it.copy(activeColorIndex = colorIndex) }
        if (state.selectedObjectIds.isNotEmpty() && !state.editLocked) {
            updateActiveDoc { doc ->
                doc.copy(
                    objects = doc.objects.map { obj ->
                        if (obj.id in state.selectedObjectIds && !obj.locked) {
                            if (obj.geometry is ObjectGeometry.RawStitchBlock && obj.cachedStitches.isNotEmpty()) {
                                obj.copy(
                                    colorIndex = colorIndex,
                                    cachedStitches = obj.cachedStitches.map { st -> st.copy(colorIndex = colorIndex) }
                                )
                            } else {
                                StitchEngine.regenerate(obj.copy(colorIndex = colorIndex))
                            }
                        } else obj
                    }
                )
            }
        }
    }

    fun addThreadToPalette(thread: ThreadColor) {
        updateActiveDoc(recordUndo = false) { doc ->
            val nextIdx = (doc.palette.maxOfOrNull { it.index } ?: -1) + 1
            val updated = thread.copy(index = nextIdx)
            doc.copy(palette = doc.palette + updated)
        }
        _uiState.update { it.copy(activeColorIndex = _uiState.value.activeDoc.palette.last().index) }
    }

    fun selectObject(id: String?, additive: Boolean = false) {
        _uiState.update { state ->
            val next = when {
                id == null -> emptySet()
                additive -> if (id in state.selectedObjectIds) state.selectedObjectIds - id else state.selectedObjectIds + id
                else -> setOf(id)
            }
            state.copy(
                selectedObjectIds = next,
                activeOuterClipBoundsMm = null,
                activeInnerSelection = if (next.isEmpty()) null else state.activeInnerSelection
            )
        }
        refreshAutoInnerSelection(clearClip = true)
    }

    fun selectAll() {
        _uiState.update { state ->
            state.copy(
                selectedObjectIds = state.activeDoc.objects.filter { it.visible }.map { it.id }.toSet(),
                activeOuterClipBoundsMm = null
            )
        }
        refreshAutoInnerSelection(clearClip = true)
    }

    fun deselectAll() {
        autoInnerJob?.cancel()
        _uiState.update {
            it.copy(
                selectedObjectIds = emptySet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = null,
                manualContourPoints = emptyList()
            )
        }
    }

    fun updateCursorMm(pt: PointMm) {
        val cur = _uiState.value.cursorMm
        if (abs(pt.x - cur.x) < 0.35f && abs(pt.y - cur.y) < 0.35f) return
        _uiState.update { it.copy(cursorMm = pt) }
    }

    fun onViewportMeasured(widthPx: Float, heightPx: Float, basePxPerMm: Float) {
        if (!widthPx.isFinite() || !heightPx.isFinite() || !basePxPerMm.isFinite()) return
        if (widthPx <= 1f || heightPx <= 1f || basePxPerMm <= 0.01f) return
        viewportWidthPx = widthPx
        viewportHeightPx = heightPx
        lastBasePxPerMm = basePxPerMm
        if (!hasAutoFittedFirstViewport) {
            hasAutoFittedFirstViewport = true
            zoomToFit()
        }
    }

    fun setZoomAndPan(zoom: Float, panMm: PointMm) {
        val safeZoom = if (zoom.isFinite()) zoom.coerceIn(0.05f, 20.0f) else 1.0f
        val safePan = if (panMm.x.isFinite() && panMm.y.isFinite()) panMm else PointMm(0f, 0f)
        _uiState.update {
            it.copy(
                zoom = safeZoom,
                panMm = safePan
            )
        }
    }

    fun zoomIn() = setZoomAndPan(_uiState.value.zoom * 1.35f, _uiState.value.panMm)
    fun zoomOut() = setZoomAndPan(_uiState.value.zoom / 1.35f, _uiState.value.panMm)
    fun zoom100() = setZoomAndPan(1.0f, PointMm(0f, 0f))
    fun setZoomPercent(percent: Int) = setZoomAndPan(percent.coerceIn(5, 2000) / 100f, _uiState.value.panMm)

    fun zoomToRect(
        p1Mm: PointMm,
        p2Mm: PointMm,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        basePxPerMm: Float
    ) {
        if (viewportWidthPx > 0f && viewportHeightPx > 0f && basePxPerMm > 0f) {
            this.viewportWidthPx = viewportWidthPx
            this.viewportHeightPx = viewportHeightPx
            this.lastBasePxPerMm = basePxPerMm
        }
        val boxW = abs(p2Mm.x - p1Mm.x)
        val boxH = abs(p2Mm.y - p1Mm.y)
        if (boxW < 2f || boxH < 2f || viewportWidthPx <= 0f || viewportHeightPx <= 0f || basePxPerMm <= 0f) {
            val z = (_uiState.value.zoom * 1.55f).coerceIn(0.05f, 20.0f)
            setZoomAndPan(z, PointMm(-p1Mm.x, -p1Mm.y))
            return
        }
        val fitScalePx = min(viewportWidthPx * 0.85f / boxW, viewportHeightPx * 0.85f / boxH)
        val targetZoom = (fitScalePx / basePxPerMm).coerceIn(0.05f, 20.0f)
        val cx = (p1Mm.x + p2Mm.x) * 0.5f
        val cy = (p1Mm.y + p2Mm.y) * 0.5f
        setZoomAndPan(targetZoom, PointMm(-cx, -cy))
    }

    fun zoomToFit(docOverride: DesignDocument? = null) {
        val doc = docOverride ?: _uiState.value.activeDoc
        val hoop = ThreadCatalog.hoopById(doc.hoopId)
        val b = doc.bounds
        val hasObjs = doc.objects.any { it.visible && it.cachedStitches.isNotEmpty() } &&
            b.width.isFinite() && b.height.isFinite() &&
            b.centerX.isFinite() && b.centerY.isFinite()
        val vw = if (viewportWidthPx.isFinite() && viewportWidthPx > 1f) viewportWidthPx else 800f
        val vh = if (viewportHeightPx.isFinite() && viewportHeightPx > 1f) viewportHeightPx else 800f
        val basePx = if (lastBasePxPerMm.isFinite() && lastBasePxPerMm > 0.01f) lastBasePxPerMm else 3.2f
        val targetW = if (hasObjs) max(b.width * 1.15f, 24f) else max(hoop.widthMm, 60f)
        val targetH = if (hasObjs) max(b.height * 1.15f, 24f) else max(hoop.heightMm, 60f)
        val fitScalePx = min(
            (vw * 0.84f) / targetW,
            (vh * 0.82f) / targetH
        )
        val rawFitZoom = fitScalePx / basePx
        val fitZoom = if (rawFitZoom.isFinite()) rawFitZoom.coerceIn(0.05f, 20.0f) else 1.0f
        val cx = if (!hasObjs) 0f else b.centerX
        val cy = if (!hasObjs) 0f else b.centerY
        setZoomAndPan(fitZoom, PointMm(-cx, -cy))
    }

    // --- Digitizing Draft Points ---
    fun addDraftPoint(pt: PointMm) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        if (state.activeTool == ToolMode.INPUT_A) {
            val pending = state.pendingLeftPoint
            if (pending == null) {
                _uiState.update { it.copy(pendingLeftPoint = pt) }
            } else {
                _uiState.update {
                    it.copy(
                        draftColumnPairs = it.draftColumnPairs + (pending to pt),
                        pendingLeftPoint = null
                    )
                }
            }
        } else {
            _uiState.update { it.copy(draftPoints = it.draftPoints + pt) }
        }
    }

    fun undoDraftPoint() {
        _uiState.update { state ->
            when {
                state.activeTool == ToolMode.INPUT_A && state.pendingLeftPoint != null ->
                    state.copy(pendingLeftPoint = null)
                state.activeTool == ToolMode.INPUT_A && state.draftColumnPairs.isNotEmpty() ->
                    state.copy(draftColumnPairs = state.draftColumnPairs.dropLast(1))
                state.draftPoints.isNotEmpty() ->
                    state.copy(draftPoints = state.draftPoints.dropLast(1))
                else -> state
            }
        }
    }

    fun cancelDraft() {
        _uiState.update {
            it.copy(
                activeTool = if (it.activeTool in listOf(
                        ToolMode.SET_MACHINE_START,
                        ToolMode.ADD_TRIM,
                        ToolMode.REMOVE_TRIM,
                        ToolMode.EXTRACT_OUTLINE
                    )
                ) ToolMode.SELECT else it.activeTool,
                draftPoints = emptyList(),
                draftColumnPairs = emptyList(),
                pendingLeftPoint = null,
                manualContourPoints = emptyList()
            )
        }
    }

    fun finishDraft() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val fabric = ThreadCatalog.fabricById(state.activeDoc.fabricId)
        val colorIdx = state.activeColorIndex
        val objCount = state.activeDoc.objects.size + 1

        val newObj: EmbroideryObject? = when (state.activeTool) {
            ToolMode.COMPLEX_FILL -> {
                if (state.draftPoints.size < 3) return
                StitchEngine.regenerate(
                    EmbroideryObject(
                        id = UUID.randomUUID().toString(),
                        name = if (state.arabicUi) "موس شنيط $objCount" else "Moss Fill $objCount",
                        toolLabel = if (state.arabicUi) "موس شنيط" else "Moss Fill",
                        colorIndex = colorIdx,
                        geometry = ObjectGeometry.ClosedShape(state.draftPoints),
                        params = StitchParams(
                            stitchType = StitchType.CHENILLE_MOSS,
                            stitchSpacingMm = fabric.defaultSpacingMm.coerceAtLeast(0.95f),
                            stitchLengthMm = 2.4f,
                            pullCompMm = fabric.pullCompMm,
                            underlay1 = fabric.underlay1,
                            underlay2 = fabric.underlay2
                        )
                    )
                )
            }
            ToolMode.INPUT_A -> {
                if (state.draftColumnPairs.size < 2) return
                StitchEngine.regenerate(
                    EmbroideryObject(
                        id = UUID.randomUUID().toString(),
                        name = if (state.arabicUi) "عمود شنيط $objCount" else "Moss Column $objCount",
                        toolLabel = if (state.arabicUi) "عمود شنيط" else "Moss Column",
                        colorIndex = colorIdx,
                        geometry = ObjectGeometry.ColumnPairs(
                            railA = state.draftColumnPairs.map { it.first },
                            railB = state.draftColumnPairs.map { it.second }
                        ),
                        params = StitchParams(
                            stitchType = StitchType.CHENILLE_MOSS,
                            stitchSpacingMm = fabric.defaultSpacingMm.coerceAtLeast(0.95f),
                            stitchLengthMm = 2.4f,
                            pullCompMm = fabric.pullCompMm,
                            underlay1 = UnderlayType.EDGE_RUN
                        )
                    )
                )
            }
            ToolMode.RUN_LINE, ToolMode.TRIPLE_RUN_LINE, ToolMode.SATIN_BORDER -> {
                if (state.draftPoints.size < 2) return
                val isMossBorder = state.activeTool == ToolMode.SATIN_BORDER
                val sType = if (isMossBorder) StitchType.CHENILLE_MOSS else StitchType.CHENILLE_CHAIN
                StitchEngine.regenerate(
                    EmbroideryObject(
                        id = UUID.randomUUID().toString(),
                        name = "${if (state.arabicUi) state.activeTool.labelAr else state.activeTool.label} $objCount",
                        toolLabel = if (state.arabicUi) state.activeTool.labelAr else state.activeTool.label,
                        colorIndex = colorIdx,
                        geometry = ObjectGeometry.OpenShape(state.draftPoints),
                        params = StitchParams(
                            stitchType = sType,
                            stitchSpacingMm = 1.0f,
                            stitchLengthMm = if (state.activeTool == ToolMode.TRIPLE_RUN_LINE) 1.8f else 2.4f,
                            borderWidthMm = when (state.activeTool) {
                                ToolMode.SATIN_BORDER -> 3.0f
                                ToolMode.TRIPLE_RUN_LINE -> 2.3f
                                else -> 2.0f
                            },
                            underlay1 = if (isMossBorder) UnderlayType.EDGE_RUN else UnderlayType.NONE
                        )
                    )
                )
            }
            else -> null
        }

        if (newObj != null) {
            updateActiveDoc { doc -> doc.copy(objects = doc.objects + newObj) }
            _uiState.update {
                it.copy(
                    draftPoints = emptyList(),
                    draftColumnPairs = emptyList(),
                    pendingLeftPoint = null,
                    selectedObjectIds = setOf(newObj.id)
                )
            }
        }
    }

    fun addDrawnPrimitive(tool: ToolMode, p1: PointMm, p2: PointMm) {
        if (!guardEditUnlocked()) return
        val w = abs(p2.x - p1.x)
        val h = abs(p2.y - p1.y)
        if (w < 2f && h < 2f) return
        val state = _uiState.value
        val fabric = ThreadCatalog.fabricById(state.activeDoc.fabricId)
        val cx = (p1.x + p2.x) * 0.5f
        val cy = (p1.y + p2.y) * 0.5f
        val objCount = state.activeDoc.objects.size + 1

        val points = when (tool) {
            ToolMode.RECTANGLE -> StitchEngine.createRectangle(p1.x, p1.y, p2.x, p2.y)
            ToolMode.ELLIPSE -> StitchEngine.createEllipse(PointMm(cx, cy), w * 0.5f, h * 0.5f, 36)
            ToolMode.STAR -> {
                val r = max(w, h) * 0.5f
                StitchEngine.createStar(PointMm(cx, cy), outerR = r, innerR = r * 0.44f, points = 5)
            }
            ToolMode.HEART -> StitchEngine.createHeart(PointMm(cx, cy), max(w, h))
            else -> return
        }

        val obj = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "${if (state.arabicUi) tool.labelAr else tool.label} $objCount",
                toolLabel = if (state.arabicUi) tool.labelAr else tool.label,
                colorIndex = state.activeColorIndex,
                geometry = ObjectGeometry.ClosedShape(points),
                params = StitchParams(
                    stitchType = StitchType.CHENILLE_MOSS,
                    stitchSpacingMm = fabric.defaultSpacingMm.coerceAtLeast(0.95f),
                    stitchLengthMm = 2.4f,
                    pullCompMm = fabric.pullCompMm,
                    underlay1 = fabric.underlay1
                )
            )
        )

        updateActiveDoc { doc -> doc.copy(objects = doc.objects + obj) }
        _uiState.update { it.copy(selectedObjectIds = setOf(obj.id), activeTool = ToolMode.SELECT) }
    }

    fun addLetteringObject(
        text: String,
        heightMm: Float,
        spacingMm: Float,
        fontStyle: LetteringFontStyle,
        curve: LetteringCurve,
        arcRadiusMm: Float,
        stitchType: StitchType
    ) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val objCount = state.activeDoc.objects.size + 1
        val obj = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = "\"${text.take(12)}\"",
                toolLabel = "Lettering",
                colorIndex = state.activeColorIndex,
                geometry = ObjectGeometry.LetteringShape(
                    text = text.ifBlank { "WILCOM" },
                    center = PointMm(0f, 0f),
                    heightMm = heightMm,
                    spacingMm = spacingMm,
                    fontStyle = fontStyle,
                    curve = curve,
                    arcRadiusMm = arcRadiusMm
                ),
                params = StitchParams(
                    stitchType = if (stitchType.isChenille) stitchType else StitchType.CHENILLE_CHAIN,
                    stitchSpacingMm = 1.05f,
                    stitchLengthMm = 2.4f
                )
            )
        )
        updateActiveDoc { doc -> doc.copy(objects = doc.objects + obj) }
        _uiState.update { it.copy(selectedObjectIds = setOf(obj.id), activeTool = ToolMode.SELECT) }
    }

    fun addMonogramObject(initials: String, frameStyle: Int, heightMm: Float) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val fabric = ThreadCatalog.fabricById(state.activeDoc.fabricId)
        val clean = initials.uppercase().take(3).ifBlank { "W" }

        val framePts = when (frameStyle) {
            0 -> StitchEngine.createEllipse(PointMm(0f, 0f), heightMm * 1.15f, heightMm * 1.15f, 40)
            1 -> listOf(
                PointMm(0f, -heightMm * 1.3f),
                PointMm(heightMm * 1.3f, 0f),
                PointMm(0f, heightMm * 1.3f),
                PointMm(-heightMm * 1.3f, 0f)
            )
            else -> StitchEngine.createRectangle(-heightMm * 1.25f, -heightMm * 0.9f, heightMm * 1.25f, heightMm * 0.9f)
        }

        val frameObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = if (state.arabicUi) "إطار المونوجرام" else "Monogram Frame",
                toolLabel = if (state.arabicUi) "مونوجرام" else "Monogram",
                colorIndex = 3,
                geometry = ObjectGeometry.OpenShape(framePts + framePts.first()),
                params = StitchParams(
                    stitchType = StitchType.CHENILLE_CHAIN,
                    stitchSpacingMm = 1.05f,
                    stitchLengthMm = 2.2f,
                    borderWidthMm = 2.1f,
                    underlay1 = UnderlayType.NONE
                )
            )
        )

        val textObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = if (state.arabicUi) "مونوجرام $clean" else "Monogram $clean",
                toolLabel = if (state.arabicUi) "مونوجرام" else "Monogram",
                colorIndex = state.activeColorIndex,
                geometry = ObjectGeometry.LetteringShape(
                    text = clean,
                    center = PointMm(0f, 0f),
                    heightMm = heightMm,
                    spacingMm = 2.2f,
                    fontStyle = LetteringFontStyle.SERIF,
                    curve = LetteringCurve.STRAIGHT,
                    arcRadiusMm = 60f
                ),
                params = StitchParams(
                    stitchType = StitchType.CHENILLE_MOSS,
                    stitchSpacingMm = 1.05f,
                    stitchLengthMm = 2.4f,
                    pullCompMm = fabric.pullCompMm
                )
            )
        )

        updateActiveDoc { doc -> doc.copy(objects = doc.objects + frameObj + textObj) }
        _uiState.update { it.copy(selectedObjectIds = setOf(textObj.id), activeTool = ToolMode.SELECT) }
    }

    // --- Interactive Transform & Reshape ---
    fun translateSelected(dx: Float, dy: Float, recordUndo: Boolean = false) {
        if (!guardEditUnlocked()) return
        val ids = _uiState.value.selectedObjectIds
        if (ids.isEmpty()) return
        updateActiveDoc(recordUndo = recordUndo) { doc ->
            val coversAll = doc.objects.none { !it.locked && it.visible && it.id !in ids }
            val shiftAutoAnchors = coversAll && doc.startEndMode == StartEndMode.AUTO_FIRST_LAST
            doc.copy(
                objects = doc.objects.map { obj ->
                    if (obj.id in ids && !obj.locked) {
                        StitchEngine.translateObjectFast(obj, dx, dy)
                    } else obj
                },
                startAnchor = if (shiftAutoAnchors) doc.startAnchor?.let { PointMm(it.x + dx, it.y + dy) } else doc.startAnchor,
                endAnchor = if (shiftAutoAnchors) doc.endAnchor?.let { PointMm(it.x + dx, it.y + dy) } else doc.endAnchor
            )
        }
        _uiState.update { st ->
            val curInner = st.activeInnerSelection ?: return@update st
            val shiftedPreview = curInner.selectedPreviewPointsMm.copyOf().apply {
                var idx = 0
                while (idx + 1 < size) {
                    this[idx] += dx
                    this[idx + 1] += dy
                    idx += 2
                }
            }
            val shiftedClip = st.activeOuterClipBoundsMm?.let {
                RectMm(it.left + dx, it.top + dy, it.right + dx, it.bottom + dy)
            }
            st.copy(
                activeOuterClipBoundsMm = shiftedClip,
                activeInnerSelection = curInner.copy(
                    outerBoundsMm = RectMm(
                        curInner.outerBoundsMm.left + dx,
                        curInner.outerBoundsMm.top + dy,
                        curInner.outerBoundsMm.right + dx,
                        curInner.outerBoundsMm.bottom + dy
                    ),
                    innerBoundsMm = RectMm(
                        curInner.innerBoundsMm.left + dx,
                        curInner.innerBoundsMm.top + dy,
                        curInner.innerBoundsMm.right + dx,
                        curInner.innerBoundsMm.bottom + dy
                    ),
                    innerPathMm = curInner.innerPathMm.map { pt -> PointMm(pt.x + dx, pt.y + dy) },
                    innerContoursMm = curInner.innerContoursMm.map { loop ->
                        loop.map { pt -> PointMm(pt.x + dx, pt.y + dy) }
                    },
                    selectedPreviewPointsMm = shiftedPreview
                )
            )
        }
    }

    fun commitUndoSnapshotBeforeDrag() {
        if (_uiState.value.editLocked) return
        pushUndo(_uiState.value.activeDoc)
        _uiState.update { it.copy(canUndo = true, canRedo = false) }
    }

    fun beginScaleDragSession() {
        if (!guardEditUnlocked()) return
        if (scaleDragBaselineDoc != null) return
        val state = _uiState.value
        val doc = state.activeDoc
        pushUndo(doc)
        scaleDragBaselineDoc = doc
        scaleDragTargetIds = state.selectedObjectIds
        _uiState.update { it.copy(canUndo = true, canRedo = false) }
    }

    fun updateScaleDragPreview(sx: Float, sy: Float, pivot: PointMm) {
        if (_uiState.value.editLocked) return
        val baseDoc = scaleDragBaselineDoc ?: _uiState.value.activeDoc
        val targetIds = if (scaleDragTargetIds.isNotEmpty()) scaleDragTargetIds else _uiState.value.selectedObjectIds
        if (targetIds.isEmpty()) return
        val safeSx = sx.coerceIn(0.08f, 12f)
        val safeSy = sy.coerceIn(0.08f, 12f)
        val coversAll = baseDoc.objects.none { !it.locked && it.visible && it.id !in targetIds }
        fun scaleAnchor(pt: PointMm?): PointMm? = when {
            pt == null -> null
            baseDoc.startEndMode == StartEndMode.CENTER_HOOP -> PointMm(0f, 0f)
            coversAll -> PointMm(
                pivot.x + (pt.x - pivot.x) * safeSx,
                pivot.y + (pt.y - pivot.y) * safeSy
            )
            else -> pt
        }
        updateActiveDoc(recordUndo = false) {
            baseDoc.copy(
                objects = baseDoc.objects.map { obj ->
                    if (obj.id in targetIds && !obj.locked) {
                        StitchEngine.scaleObjectGeometryFast(obj, safeSx, safeSy, pivot)
                    } else obj
                },
                startAnchor = scaleAnchor(baseDoc.startAnchor),
                endAnchor = scaleAnchor(baseDoc.endAnchor)
            )
        }
    }

    fun commitScaleDragSession(sx: Float, sy: Float, pivot: PointMm) {
        if (!guardEditUnlocked()) return
        val baseDoc = scaleDragBaselineDoc
        val targetIds = if (scaleDragTargetIds.isNotEmpty()) scaleDragTargetIds else _uiState.value.selectedObjectIds
        scaleDragBaselineDoc = null
        scaleDragTargetIds = emptySet()
        if (baseDoc == null || targetIds.isEmpty()) return

        val prevStitches = baseDoc.totalStitches
        val safeSx = sx.coerceIn(0.08f, 12f)
        val safeSy = sy.coerceIn(0.08f, 12f)
        val coversAll = baseDoc.objects.none { !it.locked && it.visible && it.id !in targetIds }
        fun scaleAnchor(pt: PointMm?): PointMm? = when {
            pt == null -> null
            baseDoc.startEndMode == StartEndMode.CENTER_HOOP -> PointMm(0f, 0f)
            coversAll -> PointMm(
                pivot.x + (pt.x - pivot.x) * safeSx,
                pivot.y + (pt.y - pivot.y) * safeSy
            )
            else -> pt
        }

        val targetStitchLoad = baseDoc.objects
            .filter { it.id in targetIds && !it.locked }
            .sumOf { it.cachedStitches.size }

        fun applyScaledDoc(scaledDoc: DesignDocument) {
            updateActiveDoc(recordUndo = false) { scaledDoc }
            val updatedDoc = _uiState.value.activeDoc
            val newBounds = updatedDoc.bounds
            val newStitches = updatedDoc.totalStitches
            if (coversAll) {
                keepResizedBoundsInView(newBounds, centerInHoop = false)
            }
            if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) {
                refreshAutoInnerSelection(clearClip = true)
            }
            val ar = _uiState.value.arabicUi
            val wStr = LocaleNumberUtils.formatDecimal(newBounds.width, 1)
            val hStr = LocaleNumberUtils.formatDecimal(newBounds.height, 1)
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) {
                        "تم تعديل الأبعاد: $wStr × $hStr مم • الغرز: $prevStitches ← $newStitches"
                    } else {
                        "Resized: $wStr × $hStr mm • Stitches: $prevStitches -> $newStitches"
                    }
                )
            }
        }

        fun buildScaled(): DesignDocument = StitchEngine.syncStartEndAnchors(
            baseDoc.copy(
                objects = baseDoc.objects.map { obj ->
                    if (obj.id in targetIds && !obj.locked) {
                        StitchEngine.scaleObjectWithDensity(obj, safeSx, safeSy, pivot)
                    } else obj
                },
                startAnchor = scaleAnchor(baseDoc.startAnchor),
                endAnchor = scaleAnchor(baseDoc.endAnchor),
                leadInJumpOffsetMm = if (coversAll) {
                    baseDoc.leadInJumpOffsetMm?.let { PointMm(it.x * safeSx, it.y * safeSy) }
                } else baseDoc.leadInJumpOffsetMm
            )
        )

        if (targetStitchLoad <= 5_000) {
            applyScaledDoc(buildScaled())
        } else {
            scaleDragJob?.cancel()
            scaleDragJob = viewModelScope.launch(Dispatchers.Default) {
                val scaledDoc = buildScaled()
                withContext(Dispatchers.Main) {
                    applyScaledDoc(scaledDoc)
                }
            }
        }
    }

    fun cancelScaleDragSession() {
        val baseDoc = scaleDragBaselineDoc ?: return
        scaleDragBaselineDoc = null
        scaleDragTargetIds = emptySet()
        updateActiveDoc(recordUndo = false) { baseDoc }
        val stack = undoStacks[baseDoc.id]
        if (stack != null && stack.isNotEmpty()) {
            stack.removeLast()
            _uiState.update { it.copy(canUndo = stack.isNotEmpty()) }
        }
    }

    fun scaleSelected(sx: Float, sy: Float, pivot: PointMm, recordUndo: Boolean = false) {
        if (!guardEditUnlocked()) return
        val ids = _uiState.value.selectedObjectIds
        if (ids.isEmpty()) return
        val safeSx = sx.coerceIn(0.08f, 12f)
        val safeSy = sy.coerceIn(0.08f, 12f)
        updateActiveDoc(recordUndo = recordUndo) { doc ->
            val coversAll = doc.objects.none { !it.locked && it.visible && it.id !in ids }
            fun scaleAnchor(pt: PointMm?): PointMm? = when {
                pt == null -> null
                doc.startEndMode == StartEndMode.CENTER_HOOP -> PointMm(0f, 0f)
                coversAll -> PointMm(
                    pivot.x + (pt.x - pivot.x) * safeSx,
                    pivot.y + (pt.y - pivot.y) * safeSy
                )
                else -> pt
            }
            doc.copy(
                objects = doc.objects.map { obj ->
                    if (obj.id in ids && !obj.locked) {
                        StitchEngine.scaleObjectWithDensity(obj, safeSx, safeSy, pivot)
                    } else obj
                },
                startAnchor = scaleAnchor(doc.startAnchor),
                endAnchor = scaleAnchor(doc.endAnchor),
                leadInJumpOffsetMm = if (coversAll) {
                    doc.leadInJumpOffsetMm?.let { PointMm(it.x * safeSx, it.y * safeSy) }
                } else doc.leadInJumpOffsetMm
            )
        }
        if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) refreshAutoInnerSelection(clearClip = true)
    }

    fun rotateSelected(deltaDeg: Float, pivot: PointMm? = null, recordUndo: Boolean = true) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val doc = state.activeDoc
        val ids = state.selectedObjectIds
        val targets = if (ids.isNotEmpty()) {
            doc.objects.filter { it.id in ids && !it.locked }
        } else {
            doc.objects.filter { it.visible && !it.locked }
        }
        if (targets.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "لا توجد عناصر قابلة للتدوير" else "No unlocked objects to rotate")
            }
            return
        }
        fun rotateDoc(curDoc: DesignDocument, sharedPivot: PointMm, targetIds: Set<String>): DesignDocument {
            val coversAll = curDoc.objects.none { !it.locked && it.visible && it.id !in targetIds }
            val rad = deltaDeg * kotlin.math.PI.toFloat() / 180f
            val c = kotlin.math.cos(rad)
            val s = kotlin.math.sin(rad)
            fun rotPt(pt: PointMm, piv: PointMm): PointMm {
                val vx = pt.x - piv.x
                val vy = pt.y - piv.y
                return PointMm(piv.x + vx * c - vy * s, piv.y + vx * s + vy * c)
            }
            val shiftAuto = coversAll && curDoc.startEndMode == StartEndMode.AUTO_FIRST_LAST
            return curDoc.copy(
                objects = curDoc.objects.map { obj ->
                    if (obj.id in targetIds) {
                        StitchEngine.rotateObjectPreservingStitches(obj, deltaDeg, sharedPivot)
                    } else obj
                },
                startAnchor = if (shiftAuto) curDoc.startAnchor?.let { rotPt(it, sharedPivot) } else curDoc.startAnchor,
                endAnchor = if (shiftAuto) curDoc.endAnchor?.let { rotPt(it, sharedPivot) } else curDoc.endAnchor,
                leadInJumpOffsetMm = if (coversAll) {
                    curDoc.leadInJumpOffsetMm?.let { rotPt(it, PointMm(0f, 0f)) }
                } else curDoc.leadInJumpOffsetMm
            )
        }
        val stitchLoad = targets.sumOf { it.cachedStitches.size }
        if (!recordUndo || stitchLoad <= 15_000) {
            updateActiveDoc(recordUndo = recordUndo) { curDoc ->
                val curTargets = if (ids.isNotEmpty()) {
                    curDoc.objects.filter { it.id in ids && !it.locked }
                } else {
                    curDoc.objects.filter { it.visible && !it.locked }
                }
                if (curTargets.isEmpty()) return@updateActiveDoc curDoc
                val sharedPivot = pivot ?: StitchEngine.boundsOfObjects(curTargets).center
                val targetIds = curTargets.mapTo(HashSet(curTargets.size)) { it.id }
                rotateDoc(curDoc, sharedPivot, targetIds)
            }
            if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) refreshAutoInnerSelection(clearClip = true)
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val sharedPivot = pivot ?: StitchEngine.boundsOfObjects(targets).center
                val targetIds = targets.mapTo(HashSet(targets.size)) { it.id }
                val rotated = rotateDoc(doc, sharedPivot, targetIds)
                withContext(Dispatchers.Main) {
                    updateActiveDoc(recordUndo = true) { rotated }
                    if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) refreshAutoInnerSelection(clearClip = true)
                }
            }
        }
    }

    fun mirrorSelected(horizontal: Boolean) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val doc = state.activeDoc
        val ids = state.selectedObjectIds
        val targets = if (ids.isNotEmpty()) {
            doc.objects.filter { it.id in ids && !it.locked }
        } else {
            doc.objects.filter { it.visible && !it.locked }
        }
        if (targets.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "لا توجد عناصر قابلة للقلب" else "No unlocked objects to mirror")
            }
            return
        }
        fun mirrorDoc(curDoc: DesignDocument, sharedPivot: PointMm, targetIds: Set<String>): DesignDocument {
            val coversAll = curDoc.objects.none { !it.locked && it.visible && it.id !in targetIds }
            fun mirPt(pt: PointMm): PointMm = if (horizontal) {
                PointMm(sharedPivot.x - (pt.x - sharedPivot.x), pt.y)
            } else {
                PointMm(pt.x, sharedPivot.y - (pt.y - sharedPivot.y))
            }
            val shiftAuto = coversAll && curDoc.startEndMode == StartEndMode.AUTO_FIRST_LAST
            return curDoc.copy(
                objects = curDoc.objects.map { obj ->
                    if (obj.id in targetIds) {
                        StitchEngine.mirrorObjectPreservingStitches(obj, horizontal, sharedPivot)
                    } else obj
                },
                startAnchor = if (shiftAuto) curDoc.startAnchor?.let(::mirPt) else curDoc.startAnchor,
                endAnchor = if (shiftAuto) curDoc.endAnchor?.let(::mirPt) else curDoc.endAnchor,
                leadInJumpOffsetMm = if (coversAll) {
                    curDoc.leadInJumpOffsetMm?.let {
                        if (horizontal) PointMm(-it.x, it.y) else PointMm(it.x, -it.y)
                    }
                } else curDoc.leadInJumpOffsetMm
            )
        }
        val stitchLoad = targets.sumOf { it.cachedStitches.size }
        if (stitchLoad <= 15_000) {
            updateActiveDoc { curDoc ->
                val sharedPivot = StitchEngine.boundsOfObjects(targets).center
                val targetIds = targets.mapTo(HashSet(targets.size)) { it.id }
                mirrorDoc(curDoc, sharedPivot, targetIds)
            }
            if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) refreshAutoInnerSelection(clearClip = true)
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val sharedPivot = StitchEngine.boundsOfObjects(targets).center
                val targetIds = targets.mapTo(HashSet(targets.size)) { it.id }
                val mirrored = mirrorDoc(doc, sharedPivot, targetIds)
                withContext(Dispatchers.Main) {
                    updateActiveDoc { mirrored }
                    if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) refreshAutoInnerSelection(clearClip = true)
                }
            }
        }
    }

    fun alignSelectedToHoop() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val ids = state.selectedObjectIds
        val selected = if (ids.isNotEmpty()) {
            state.activeDoc.objects.filter { it.id in ids && !it.locked }
        } else {
            state.activeDoc.objects.filter { it.visible && !it.locked }
        }
        if (selected.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "لا توجد عناصر قابلة للتوسيط" else "No unlocked objects to center")
            }
            return
        }
        val b = StitchEngine.boundsOfObjects(selected)
        if (b.width <= 0f && b.height <= 0f && selected.all { it.cachedStitches.isEmpty() }) return
        if (ids.isEmpty()) {
            updateActiveDoc(recordUndo = true) { doc ->
                val shiftAuto = doc.startEndMode == StartEndMode.AUTO_FIRST_LAST
                doc.copy(
                    objects = doc.objects.map { obj ->
                        if (obj.visible && !obj.locked) StitchEngine.translateObjectFast(obj, -b.centerX, -b.centerY) else obj
                    },
                    startAnchor = if (shiftAuto) doc.startAnchor?.let { PointMm(it.x - b.centerX, it.y - b.centerY) } else doc.startAnchor,
                    endAnchor = if (shiftAuto) doc.endAnchor?.let { PointMm(it.x - b.centerX, it.y - b.centerY) } else doc.endAnchor
                )
            }
            _uiState.update {
                it.copy(statusMessage = if (ar) "تم توسيط التصميم في مركز الطارة (0,0)" else "Centered design to hoop (0,0)")
            }
        } else {
            translateSelected(-b.centerX, -b.centerY, recordUndo = true)
        }
    }

    fun updateReshapeNode(objId: String, isRailB: Boolean, nodeIndex: Int, newPoint: PointMm) {
        if (!guardEditUnlocked()) return
        updateActiveDoc(recordUndo = false) { doc ->
            doc.copy(
                objects = doc.objects.map { obj ->
                    if (obj.id != objId || obj.locked) return@map obj
                    val newGeom = when (val g = obj.geometry) {
                        is ObjectGeometry.ClosedShape -> {
                            val list = g.points.toMutableList()
                            if (nodeIndex in list.indices) list[nodeIndex] = newPoint
                            g.copy(points = list)
                        }
                        is ObjectGeometry.OpenShape -> {
                            val list = g.points.toMutableList()
                            if (nodeIndex in list.indices) list[nodeIndex] = newPoint
                            g.copy(points = list)
                        }
                        is ObjectGeometry.ColumnPairs -> {
                            if (!isRailB) {
                                val a = g.railA.toMutableList()
                                if (nodeIndex in a.indices) a[nodeIndex] = newPoint
                                g.copy(railA = a)
                            } else {
                                val b = g.railB.toMutableList()
                                if (nodeIndex in b.indices) b[nodeIndex] = newPoint
                                g.copy(railB = b)
                            }
                        }
                        else -> g
                    }
                    StitchEngine.regenerate(obj.copy(geometry = newGeom))
                }
            )
        }
    }

    fun updateSelectedStitchParams(transform: (StitchParams) -> StitchParams) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val ids = state.selectedObjectIds
        if (ids.isEmpty()) {
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) {
                        "حدد جزءاً أو كائناً أولاً لتعديل غرزته — أو استخدم «أدوات ويلكم» للتحويل السريع لكامل التصميم"
                    } else {
                        "Select an object first to edit stitch parameters, or use Wilcom Pro Quick Convert"
                    }
                )
            }
            return
        }
        updateActiveDoc { doc ->
            doc.copy(
                objects = doc.objects.map { obj ->
                    if (obj.id in ids && !obj.locked) {
                        StitchEngine.updateObjectParamsRealistically(obj, transform(obj.params))
                    } else obj
                }
            )
        }
        if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) refreshAutoInnerSelection(clearClip = true)
    }

    fun updateSelectedExactSize(targetW: Float, targetH: Float, targetCx: Float, targetCy: Float) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val obj = state.selectedObject ?: return
        if (obj.locked) return
        val docSnapshot = state.activeDoc
        val prevStitches = obj.stitchCount
        val b = StitchEngine.boundsOfObject(obj)
        val curW = b.width.coerceAtLeast(1f)
        val curH = b.height.coerceAtLeast(1f)
        val sx = (targetW / curW).coerceIn(0.08f, 12f)
        val sy = (targetH / curH).coerceIn(0.08f, 12f)
        val dx = targetCx - b.centerX
        val dy = targetCy - b.centerY

        fun applyExactToDoc(curDoc: DesignDocument, transformedObj: EmbroideryObject): DesignDocument {
            val coversAll = curDoc.objects.none { !it.locked && it.visible && it.id != obj.id }
            fun transformAnchor(pt: PointMm?): PointMm? = when {
                pt == null -> null
                curDoc.startEndMode == StartEndMode.CENTER_HOOP -> PointMm(0f, 0f)
                coversAll -> PointMm(
                    b.centerX + (pt.x - b.centerX) * sx + dx,
                    b.centerY + (pt.y - b.centerY) * sy + dy
                )
                else -> pt
            }
            return StitchEngine.syncStartEndAnchors(
                curDoc.copy(
                    objects = curDoc.objects.map { o -> if (o.id == obj.id) transformedObj else o },
                    startAnchor = transformAnchor(curDoc.startAnchor),
                    endAnchor = transformAnchor(curDoc.endAnchor),
                    leadInJumpOffsetMm = if (coversAll) {
                        curDoc.leadInJumpOffsetMm?.let { PointMm(it.x * sx, it.y * sy) }
                    } else curDoc.leadInJumpOffsetMm
                )
            )
        }

        fun finishUiUpdate(transformedObj: EmbroideryObject) {
            if (_uiState.value.activeInnerSelection?.let { !it.isManualContour } == true) {
                refreshAutoInnerSelection(clearClip = true)
            }
            val newB = StitchEngine.boundsOfObject(transformedObj)
            val afterStitches = transformedObj.stitchCount
            val ar = _uiState.value.arabicUi
            val wStr = LocaleNumberUtils.formatDecimal(newB.width, 1)
            val hStr = LocaleNumberUtils.formatDecimal(newB.height, 1)
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) {
                        "تم تعديل حجم الجزء: $wStr × $hStr مم • الغرز: $prevStitches ← $afterStitches"
                    } else {
                        "Object resized: $wStr × $hStr mm • Stitches: $prevStitches -> $afterStitches"
                    }
                )
            }
        }

        if (obj.cachedStitches.size <= 5_000) {
            val scaled = StitchEngine.scaleObjectWithDensity(obj, sx, sy, b.center)
            val moved = StitchEngine.translateObjectFast(scaled, dx, dy)
            updateActiveDoc { curDoc -> applyExactToDoc(curDoc, moved) }
            finishUiUpdate(moved)
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val scaled = StitchEngine.scaleObjectWithDensity(obj, sx, sy, b.center)
                val moved = StitchEngine.translateObjectFast(scaled, dx, dy)
                withContext(Dispatchers.Main) {
                    if (_uiState.value.activeDoc.objects.any { it.id == obj.id }) {
                        updateActiveDoc { curDoc -> applyExactToDoc(curDoc, moved) }
                        finishUiUpdate(moved)
                    }
                }
            }
        }
    }

    // --- Sequence / Color-Object List Operations ---
    fun toggleObjectVisible(id: String) {
        updateActiveDoc { doc ->
            doc.copy(objects = doc.objects.map { if (it.id == id) it.copy(visible = !it.visible) else it })
        }
    }

    fun toggleObjectLocked(id: String) {
        updateActiveDoc(recordUndo = false) { doc ->
            doc.copy(objects = doc.objects.map { if (it.id == id) it.copy(locked = !it.locked) else it })
        }
    }

    fun moveObjectSequence(id: String, delta: Int) {
        updateActiveDoc { doc ->
            val list = doc.objects.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            val newIdx = (idx + delta).coerceIn(0, list.lastIndex)
            if (idx >= 0 && idx != newIdx) {
                val item = list.removeAt(idx)
                list.add(newIdx, item)
            }
            doc.copy(objects = list)
        }
    }

    fun duplicateSelected() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val ids = state.selectedObjectIds
        if (ids.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "حدد كائناً أولاً لتكراره" else "Select an object first to duplicate")
            }
            return
        }
        val dupes = state.activeDoc.objects.filter { it.id in ids }.map { obj ->
            if (obj.geometry is ObjectGeometry.RawStitchBlock && obj.cachedStitches.isNotEmpty()) {
                StitchEngine.translateObjectFast(
                    obj.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${obj.name} Copy",
                        locked = false
                    ),
                    8f,
                    8f
                )
            } else {
                StitchEngine.regenerate(
                    obj.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${obj.name} Copy",
                        locked = false,
                        geometry = StitchEngine.translateGeometry(obj.geometry, 8f, 8f)
                    )
                )
            }
        }
        updateActiveDoc { doc -> doc.copy(objects = doc.objects + dupes) }
        _uiState.update { it.copy(selectedObjectIds = dupes.map { d -> d.id }.toSet()) }
    }

    fun copySelected() {
        val state = _uiState.value
        val ar = state.arabicUi
        val ids = state.selectedObjectIds
        val items = state.activeDoc.objects.filter { it.id in ids }
        if (items.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    clipboard = items,
                    statusMessage = if (ar) "تم نسخ ${items.size} عنصر" else "Copied ${items.size} object(s)"
                )
            }
        } else {
            _uiState.update {
                it.copy(statusMessage = if (ar) "حدد كائناً أولاً للنسخ" else "Select an object first to copy")
            }
        }
    }

    fun pasteClipboard() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val clip = state.clipboard
        if (clip.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "الحافظة فارغة — انسخ كائناً أولاً" else "Clipboard is empty — copy an object first")
            }
            return
        }
        val pasted = clip.map { obj ->
            if (obj.geometry is ObjectGeometry.RawStitchBlock && obj.cachedStitches.isNotEmpty()) {
                StitchEngine.translateObjectFast(
                    obj.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${obj.name} Pasted",
                        locked = false
                    ),
                    10f,
                    10f
                )
            } else {
                StitchEngine.regenerate(
                    obj.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${obj.name} Pasted",
                        locked = false,
                        geometry = StitchEngine.translateGeometry(obj.geometry, 10f, 10f)
                    )
                )
            }
        }
        updateActiveDoc { doc -> doc.copy(objects = doc.objects + pasted) }
        _uiState.update { it.copy(selectedObjectIds = pasted.map { p -> p.id }.toSet()) }
    }

    fun deleteSelected() {
        if (!guardEditUnlocked()) return
        val ids = _uiState.value.selectedObjectIds
        val ar = _uiState.value.arabicUi
        if (ids.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "حدد جزءاً أو كائناً أولاً للحذف" else "Select an object first to delete")
            }
            return
        }
        updateActiveDoc { doc ->
            doc.copy(objects = doc.objects.filterNot { it.id in ids && !it.locked })
        }
        val state = _uiState.value
        val atLast = state.activeDoc.startEndMode == StartEndMode.AT_LAST_STITCH
        _uiState.update {
            it.copy(
                selectedObjectIds = emptySet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = null,
                statusMessage = when {
                    atLast && ar -> "تم حذف الجزء • البداية والنهاية على آخر غرزة"
                    atLast -> "Deleted part • Start & End kept at last stitch"
                    ar -> "تم حذف الجزء المحدد"
                    else -> "Deleted selected part"
                }
            )
        }
    }

    fun selectOrIsolatePartInRect(p1: PointMm, p2: PointMm) {
        if (!guardEditUnlocked()) return
        val doc = _uiState.value.activeDoc
        val ar = _uiState.value.arabicUi
        val rect = RectMm(
            left = min(p1.x, p2.x),
            top = min(p1.y, p2.y),
            right = max(p1.x, p2.x),
            bottom = max(p1.y, p2.y)
        )
        val isSingleTap = rect.width < 2.2f && rect.height < 2.2f
        if (isSingleTap) {
            val tapPt = PointMm((rect.left + rect.right) * 0.5f, (rect.top + rect.bottom) * 0.5f)
            val hit = doc.objects.asReversed().firstOrNull {
                StitchEngine.hitTest(it, tapPt, toleranceMm = 4.5f)
            }
            if (hit == null) {
                deselectAll()
                return
            }
            val subParts = if (!hit.locked) {
                StitchEngine.splitObjectIntoJumpParts(hit, jumpGapMm = 4.5f, arabicUi = ar)
            } else {
                listOf(hit)
            }
            if (subParts.size > 1) {
                val chosen = subParts.firstOrNull { StitchEngine.hitTest(it, tapPt, toleranceMm = 4.5f) }
                    ?: subParts.minByOrNull { part ->
                        val b = StitchEngine.boundsOfObject(part)
                        hypot(b.centerX - tapPt.x, b.centerY - tapPt.y)
                    }
                    ?: subParts.first()
                updateActiveDoc { cur ->
                    cur.copy(objects = cur.objects.flatMap { obj -> if (obj.id == hit.id) subParts else listOf(obj) })
                }
                _uiState.update {
                    it.copy(
                        selectedObjectIds = setOf(chosen.id),
                        statusMessage = if (ar) "تم تحديد الجزء المنفرد (${chosen.stitchCount} غرزة)" else "Selected sub-part (${chosen.stitchCount} st)"
                    )
                }
            } else {
                selectObject(hit.id)
            }
            return
        }

        // Box selection: isolate overlapping stitches or select fully-contained objects
        val selectedIds = mutableSetOf<String>()
        var partCounter = doc.objects.size + 1
        val newObjects = mutableListOf<EmbroideryObject>()

        for (obj in doc.objects) {
            if (!obj.visible || obj.locked || obj.cachedStitches.isEmpty()) {
                newObjects.add(obj)
                continue
            }
            val normal = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
            if (normal.isEmpty()) {
                newObjects.add(obj)
                continue
            }
            val insideCount = normal.count { s ->
                s.x in rect.left..rect.right && s.y in rect.top..rect.bottom
            }
            when {
                insideCount == 0 -> newObjects.add(obj)
                insideCount == normal.size -> {
                    newObjects.add(obj)
                    selectedIds.add(obj.id)
                }
                else -> {
                    val partName = if (ar) "جزء منفرد ${partCounter++}" else "Part ${partCounter++}"
                    val extracted = StitchEngine.extractPartInRect(obj, rect, partName)
                    if (extracted != null) {
                        newObjects.addAll(extracted.remainingObjects)
                        newObjects.add(extracted.isolatedPart)
                        selectedIds.add(extracted.isolatedPart.id)
                    } else {
                        newObjects.add(obj)
                    }
                }
            }
        }

        if (selectedIds.isEmpty()) {
            _uiState.update {
                it.copy(
                    selectedObjectIds = emptySet(),
                    statusMessage = if (ar) "لا توجد غرز داخل نطاق التحديد" else "No stitches inside selection box"
                )
            }
            return
        }

        if (newObjects != doc.objects) {
            updateActiveDoc { cur -> cur.copy(objects = newObjects) }
        }
        val selStitches = newObjects.filter { it.id in selectedIds }.sumOf { it.stitchCount }
        _uiState.update {
            it.copy(
                selectedObjectIds = selectedIds,
                statusMessage = if (ar) {
                    "تم تحديد الجزء المنفرد ($selStitches غرزة) — اسحبه للتحريك أو اضغط حذف"
                } else {
                    "Selected part ($selStitches st) — drag to move or tap Delete"
                }
            )
        }
    }

    fun breakApartIntoParts() {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = snapshot.selectedObjectIds
        val stitchLoad = doc.objects.filter { !it.locked && (targetIds.isEmpty() || it.id in targetIds) }
            .sumOf { it.cachedStitches.size }
        fun applyResult(broken: List<EmbroideryObject>, splitCount: Int) {
            if (splitCount > 0) {
                updateActiveDoc { cur -> cur.copy(objects = broken) }
                _uiState.update {
                    it.copy(
                        selectedObjectIds = emptySet(),
                        statusMessage = if (ar) "تم فك الأجزاء المنفصلة إلى $splitCount جزءاً" else "Separated into $splitCount independent parts"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) "اسحب مربعاً بأداة «تحديد جزء» لفصل أي منطقة يدوياً" else "Drag a box with Select Part tool to isolate any region"
                    )
                }
            }
        }
        if (stitchLoad <= 15_000) {
            var splitCount = 0
            val broken = doc.objects.flatMap { obj ->
                if (!obj.locked && (targetIds.isEmpty() || obj.id in targetIds)) {
                    val parts = StitchEngine.splitObjectIntoJumpParts(obj, jumpGapMm = 4.5f, arabicUi = ar)
                    if (parts.size > 1) splitCount += parts.size
                    parts
                } else listOf(obj)
            }
            applyResult(broken, splitCount)
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                var splitCount = 0
                val broken = doc.objects.flatMap { obj ->
                    if (!obj.locked && (targetIds.isEmpty() || obj.id in targetIds)) {
                        val parts = StitchEngine.splitObjectIntoJumpParts(obj, jumpGapMm = 4.5f, arabicUi = ar)
                        if (parts.size > 1) splitCount += parts.size
                        parts
                    } else listOf(obj)
                }
                withContext(Dispatchers.Main) {
                    applyResult(broken, splitCount)
                }
            }
        }
    }

    // --- View & Docker Controls ---
    fun updateView(transform: (ViewSettings) -> ViewSettings) {
        _uiState.update { it.copy(view = transform(it.view)) }
    }

    fun toggleClearPathsMode() {
        val ar = _uiState.value.arabicUi
        _uiState.update { state ->
            val next = !state.view.clearPathsMode
            state.copy(
                view = state.view.copy(clearPathsMode = next),
                statusMessage = if (next) {
                    if (ar) "تم تفعيل وضع المسارات والشكل الواضح (الخطوط، الاتجاه، ونقاط الإبرة)"
                    else "Clear Paths & Shape Inspection mode ON"
                } else {
                    if (ar) "تم العودة للعرض العادي" else "Standard view restored"
                }
            )
        }
    }

    fun setAutoPathDetailOnZoom(enabled: Boolean) {
        val ar = _uiState.value.arabicUi
        _uiState.update { state ->
            state.copy(
                view = state.view.copy(autoPathDetailOnZoom = enabled),
                statusMessage = if (enabled) {
                    if (ar) "توضيح المسارات ونقاط الإبرة تلقائياً عند الزوم: مفعّل"
                    else "Auto Zoom Path Detail: ON"
                } else {
                    if (ar) "توضيح المسارات تلقائياً عند الزوم: متوقف"
                    else "Auto Zoom Path Detail: OFF"
                }
            )
        }
    }

    fun updateDockers(transform: (DockerVisibility) -> DockerVisibility) {
        _uiState.update { it.copy(dockers = transform(it.dockers)) }
    }

    fun toggleArabicUi() {
        _uiState.update { it.copy(arabicUi = !it.arabicUi) }
    }

    fun setHoop(hoopId: String) {
        updateActiveDoc(recordUndo = false) { it.copy(hoopId = hoopId) }
    }

    fun setFabricPreset(fabricId: String) {
        val preset = ThreadCatalog.fabricById(fabricId)
        val snapshot = _uiState.value.activeDoc
        val stitchLoad = snapshot.objects.filter { !it.locked }.sumOf { it.cachedStitches.size }
        if (stitchLoad <= 15_000) {
            updateActiveDoc { doc ->
                doc.copy(
                    fabricId = fabricId,
                    objects = doc.objects.map { obj ->
                        if (!obj.locked) {
                            StitchEngine.regenerate(
                                obj.copy(
                                    params = obj.params.copy(
                                        pullCompMm = preset.pullCompMm,
                                        underlay1 = preset.underlay1,
                                        underlay2 = preset.underlay2
                                    )
                                )
                            )
                        } else obj
                    }
                )
            }
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val updated = snapshot.copy(
                    fabricId = fabricId,
                    objects = snapshot.objects.map { obj ->
                        if (!obj.locked) {
                            StitchEngine.regenerate(
                                obj.copy(
                                    params = obj.params.copy(
                                        pullCompMm = preset.pullCompMm,
                                        underlay1 = preset.underlay1,
                                        underlay2 = preset.underlay2
                                    )
                                )
                            )
                        } else obj
                    }
                )
                withContext(Dispatchers.Main) {
                    updateActiveDoc { updated }
                }
            }
        }
    }

    fun setMachineFormat(format: MachineFormat) {
        _uiState.update { it.copy(machineFormat = format) }
    }

    // --- Tabs / Document Management ---
    fun newBlankDesignTab() {
        val blank = SampleDesigns.createBlankDesign(nextDesignCounter++)
        autoInnerJob?.cancel()
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + blank,
                activeTabIndex = state.tabs.size,
                selectedObjectIds = emptySet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = null,
                manualContourPoints = emptyList(),
                canUndo = false,
                canRedo = false
            )
        }
    }

    fun openFloralTemplateTab() {
        val floral = SampleDesigns.createFloralMotifTemplate()
        autoInnerJob?.cancel()
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + floral,
                activeTabIndex = state.tabs.size,
                selectedObjectIds = emptySet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = null,
                manualContourPoints = emptyList(),
                canUndo = false,
                canRedo = false
            )
        }
        zoomToFit(floral)
    }

    @androidx.annotation.VisibleForTesting
    internal fun loadDocumentForTest(doc: DesignDocument) {
        autoInnerJob?.cancel()
        undoStacks.remove(doc.id)
        redoStacks.remove(doc.id)
        val synced = StitchEngine.syncStartEndAnchors(doc)
        _uiState.update { state ->
            val newTabs = state.tabs.toMutableList()
            newTabs[state.activeTabIndex] = synced
            state.copy(
                tabs = newTabs,
                selectedObjectIds = emptySet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = null,
                manualContourPoints = emptyList(),
                canUndo = false,
                canRedo = false
            )
        }
    }

    fun switchTab(index: Int) {
        if (index in _uiState.value.tabs.indices) {
            val doc = _uiState.value.tabs[index]
            autoInnerJob?.cancel()
            _uiState.update {
                it.copy(
                    activeTabIndex = index,
                    selectedObjectIds = emptySet(),
                    activeOuterClipBoundsMm = null,
                    activeInnerSelection = null,
                    manualContourPoints = emptyList(),
                    canUndo = undoStacks[doc.id]?.isNotEmpty() == true,
                    canRedo = redoStacks[doc.id]?.isNotEmpty() == true
                )
            }
            zoomToFit(doc)
        }
    }

    fun closeTab(index: Int) {
        autoInnerJob?.cancel()
        _uiState.update { state ->
            if (state.tabs.size <= 1) return@update state
            val newTabs = state.tabs.toMutableList().apply { removeAt(index) }
            val nextIdx = state.activeTabIndex.coerceAtMost(newTabs.lastIndex)
            state.copy(
                tabs = newTabs,
                activeTabIndex = nextIdx,
                selectedObjectIds = emptySet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = null,
                manualContourPoints = emptyList()
            )
        }
    }

    // --- Persistence & Machine File I/O ---
    fun saveCurrentDesign(newName: String? = null) {
        viewModelScope.launch {
            val doc = _uiState.value.activeDoc.let {
                if (!newName.isNullOrBlank()) it.copy(name = newName) else it
            }
            repository.saveDesign(doc)
            _uiState.update { state ->
                val tabs = state.tabs.toMutableList()
                tabs[state.activeTabIndex] = doc.copy(isDirty = false)
                state.copy(
                    tabs = tabs,
                    statusMessage = if (state.arabicUi) "تم حفظ ${doc.name}" else "Saved ${doc.name}"
                )
            }
        }
    }

    fun loadSavedDesign(id: String) {
        viewModelScope.launch {
            val loaded = repository.loadDesign(id) ?: return@launch
            autoInnerJob?.cancel()
            _uiState.update { state ->
                val existing = state.tabs.indexOfFirst { it.id == loaded.id }
                if (existing >= 0) {
                    state.copy(
                        activeTabIndex = existing,
                        selectedObjectIds = emptySet(),
                        activeOuterClipBoundsMm = null,
                        activeInnerSelection = null,
                        manualContourPoints = emptyList()
                    )
                } else {
                    state.copy(
                        tabs = state.tabs + loaded,
                        activeTabIndex = state.tabs.size,
                        selectedObjectIds = emptySet(),
                        activeOuterClipBoundsMm = null,
                        activeInnerSelection = null,
                        manualContourPoints = emptyList()
                    )
                }
            }
            zoomToFit(loaded)
        }
    }

    fun deleteSavedDesign(id: String) {
        viewModelScope.launch { repository.deleteDesign(id) }
    }

    fun thinDensity(
        reductionPercent: Float,
        minStitchMm: Float,
        stripUnderlay: Boolean,
        wholeDesign: Boolean,
        targetColorIndex: Int? = null,
        chenilleMode: Boolean = true,
        targetChenilleType: StitchType? = null
    ) {
        if (!guardEditUnlocked()) return
        val stateSnapshot = _uiState.value
        val doc = stateSnapshot.activeDoc
        val targetIds = when {
            targetColorIndex != null ->
                doc.objects.filter { !it.locked && it.colorIndex == targetColorIndex }.map { it.id }.toSet()
            wholeDesign || stateSnapshot.selectedObjectIds.isEmpty() ->
                doc.objects.filter { !it.locked }.map { it.id }.toSet()
            else -> stateSnapshot.selectedObjectIds
        }
        if (targetIds.isEmpty()) return

        viewModelScope.launch(Dispatchers.Default) {
            val beforeStitches = doc.totalStitches
            val updatedObjs = doc.objects.map { obj ->
                if (obj.id in targetIds && !obj.locked) {
                    StitchEngine.thinObjectDensity(
                        obj = obj,
                        reductionPercent = reductionPercent,
                        minStitchMm = minStitchMm,
                        stripUnderlayIfAggressive = stripUnderlay,
                        chenilleMode = chenilleMode,
                        targetChenilleType = targetChenilleType
                    )
                } else obj
            }
            withContext(Dispatchers.Main) {
                updateActiveDoc { cur -> cur.copy(objects = updatedObjs) }
                val afterStitches = _uiState.value.activeDoc.totalStitches
                val savedCount = (beforeStitches - afterStitches).coerceAtLeast(0)
                val ar = _uiState.value.arabicUi
                val colorName = targetColorIndex?.let { ci ->
                    doc.palette.firstOrNull { it.index == ci }?.let { if (ar) it.nameAr else it.name }
                }
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            val prefix = if (colorName != null) "خف الشنيط ($colorName): " else "خف الشنيط: "
                            "${prefix}من $beforeStitches إلى $afterStitches غرزة شنيط (وفر $savedCount)"
                        } else {
                            val prefix = if (colorName != null) "Chenille Thinned $colorName: " else "Chenille Thinned: "
                            "${prefix}$beforeStitches -> $afterStitches st (saved $savedCount)"
                        }
                    )
                }
            }
        }
    }

    private fun keepResizedBoundsInView(newBounds: RectMm, centerInHoop: Boolean) {
        val vw = viewportWidthPx.coerceAtLeast(100f)
        val vh = viewportHeightPx.coerceAtLeast(100f)
        val basePx = lastBasePxPerMm.coerceAtLeast(1f)
        val curZoom = _uiState.value.zoom
        val curPan = _uiState.value.panMm
        val pxPerMm = basePx * curZoom
        val wPx = newBounds.width * pxPerMm
        val hPx = newBounds.height * pxPerMm
        val targetZoom = when {
            wPx > vw * 0.96f || hPx > vh * 0.96f -> {
                val fitScalePx = min(
                    (vw * 0.84f) / max(newBounds.width * 1.08f, 12f),
                    (vh * 0.82f) / max(newBounds.height * 1.08f, 12f)
                )
                (fitScalePx / basePx).coerceIn(0.05f, 20.0f)
            }
            max(wPx, hPx) < 28f && max(newBounds.width, newBounds.height) >= 4f -> {
                val minVisibleScalePx = 56f / max(newBounds.width, newBounds.height)
                max(curZoom, (minVisibleScalePx / basePx).coerceIn(0.05f, 20.0f))
            }
            else -> curZoom
        }
        val nextPan = if (centerInHoop) PointMm(-newBounds.centerX, -newBounds.centerY) else curPan
        if (targetZoom != curZoom || nextPan != curPan) {
            setZoomAndPan(targetZoom, nextPan)
        }
    }

    fun resizeDesignOrSelection(
        scaleX: Float,
        scaleY: Float,
        wholeDesign: Boolean,
        centerAtOrigin: Boolean = true
    ) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val prevStitches = doc.totalStitches
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        val hasUnlockedTargets = doc.objects.any { !it.locked && (targetIds.isEmpty() || it.id in targetIds) }
        if (!hasUnlockedTargets) {
            val ar = snapshot.arabicUi
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) "العناصر المحددة مقفولة — فك القفل أو اختر كامل التصميم" else "Selected objects are locked"
                )
            }
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val resized = StitchEngine.resizeDesignObjects(
                doc = doc,
                targetIds = targetIds,
                sx = scaleX,
                sy = scaleY,
                centerAtOrigin = centerAtOrigin
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { resized }
                val updatedDoc = _uiState.value.activeDoc
                val newBounds = updatedDoc.bounds
                val newStitches = updatedDoc.totalStitches
                if (wholeDesign) {
                    keepResizedBoundsInView(newBounds, centerInHoop = centerAtOrigin)
                }
                if (_uiState.value.activeInnerSelection != null) {
                    refreshAutoInnerSelection(clearClip = true)
                }
                val ar = _uiState.value.arabicUi
                val wStr = LocaleNumberUtils.formatDecimal(newBounds.width, 1)
                val hStr = LocaleNumberUtils.formatDecimal(newBounds.height, 1)
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            "تم تعديل الأبعاد: $wStr × $hStr مم • الغرز: $prevStitches ← $newStitches"
                        } else {
                            "Resized: $wStr × $hStr mm • Stitches: $prevStitches -> $newStitches"
                        }
                    )
                }
            }
        }
    }

    fun mergeColors(
        sourceColorIndices: Set<Int>,
        targetColorIndex: Int,
        insertTrimBetweenParts: Boolean = true
    ) {
        if (!guardEditUnlocked()) return
        val doc = _uiState.value.activeDoc
        val ar = _uiState.value.arabicUi
        updateActiveDoc {
            StitchEngine.mergeColorsInDoc(
                doc = it,
                sourceColorIndices = sourceColorIndices,
                targetColorIndex = targetColorIndex,
                insertTrimBetweenParts = insertTrimBetweenParts
            )
        }
        val targetThread = doc.palette.firstOrNull { it.index == targetColorIndex }
        val label = targetThread?.let { if (ar) it.nameAr else it.name } ?: "#${targetColorIndex + 1}"
        _uiState.update {
            it.copy(
                activeColorIndex = targetColorIndex,
                view = it.view.copy(showConnectors = if (insertTrimBetweenParts) true else it.view.showConnectors),
                statusMessage = if (insertTrimBetweenParts) {
                    if (ar) "تم دمج الألوان في ($label) مع تفعيل أخذ مقص (✂) عند الانتقال" else "Merged colors into $label with Trim (✂) between parts"
                } else {
                    if (ar) "تم دمج الألوان المحددة في اللون ($label)" else "Merged colors into $label"
                }
            )
        }
    }

    fun splitColorIntoSeparateColors(colorIndex: Int) {
        if (!guardEditUnlocked()) return
        if (splitColorJob?.isActive == true) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        val docSnapshot = snapshot.activeDoc
        val beforeStops = docSnapshot.colorStops
        _uiState.update {
            it.copy(statusMessage = if (ar) "جاري فصل اللون وتنظيم الأجزاء..." else "Splitting color motifs...")
        }
        splitColorJob = viewModelScope.launch {
            val splitDoc = withContext(Dispatchers.Default) {
                StitchEngine.splitColorInDoc(docSnapshot, colorIndex, ar)
            }
            val afterStops = splitDoc.colorStops
            if (afterStops > beforeStops || splitDoc.objects.size != docSnapshot.objects.size) {
                updateActiveDoc { splitDoc }
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (afterStops > beforeStops) {
                        if (ar) "تم فصل اللون إلى ألوان مستقلة ($afterStops لون)" else "Split into $afterStops distinct colors"
                    } else {
                        if (ar) "اسحب مربعاً بأداة «تحديد جزء» لفصل قطعة معينة ثم غيّر لونها" else "Use Select Part to isolate a piece first, then change its color"
                    }
                )
            }
        }
    }

    fun deleteColor(colorIndex: Int) {
        if (!guardEditUnlocked()) return
        val doc = _uiState.value.activeDoc
        val ar = _uiState.value.arabicUi
        val deletedStitches = doc.objects.filter { it.colorIndex == colorIndex && !it.locked }.sumOf { it.stitchCount }
        updateActiveDoc { StitchEngine.deleteColorInDoc(it, colorIndex) }
        val remainingIds = _uiState.value.activeDoc.objects.map { it.id }.toSet()
        _uiState.update {
            it.copy(
                selectedObjectIds = it.selectedObjectIds.filter { id -> id in remainingIds }.toSet(),
                statusMessage = if (ar) "تم حذف اللون ($deletedStitches غرزة)" else "Deleted color ($deletedStitches st)"
            )
        }
    }

    fun changeColorGroup(oldColorIndex: Int, newColorIndex: Int) {
        if (!guardEditUnlocked()) return
        if (oldColorIndex == newColorIndex) return
        val ar = _uiState.value.arabicUi
        updateActiveDoc { doc ->
            doc.copy(
                objects = doc.objects.map { obj ->
                    if (obj.colorIndex == oldColorIndex && !obj.locked) {
                        obj.copy(
                            colorIndex = newColorIndex,
                            cachedStitches = obj.cachedStitches.map { it.copy(colorIndex = newColorIndex) }
                        )
                    } else obj
                }
            )
        }
        _uiState.update {
            it.copy(
                activeColorIndex = newColorIndex,
                statusMessage = if (ar) "تم تغيير لون المجموعة" else "Updated group color"
            )
        }
    }

    fun addNewThreadColor(thread: ThreadColor, assignToSelection: Boolean = true) {
        val currentDoc = _uiState.value.activeDoc
        val existingMatch = currentDoc.palette.firstOrNull { it.argb == thread.argb && it.code == thread.code }
        val targetIdx = if (existingMatch != null) {
            existingMatch.index
        } else {
            val nextIdx = (currentDoc.palette.maxOfOrNull { it.index } ?: -1) + 1
            updateActiveDoc(recordUndo = false) { doc ->
                doc.copy(palette = doc.palette + thread.copy(index = nextIdx))
            }
            nextIdx
        }
        if (assignToSelection && _uiState.value.selectedObjectIds.isNotEmpty()) {
            setActiveColor(targetIdx)
        } else {
            _uiState.update { it.copy(activeColorIndex = targetIdx) }
        }
        val ar = _uiState.value.arabicUi
        _uiState.update {
            it.copy(
                statusMessage = if (ar) "تمت إضافة اللون (${thread.nameAr})" else "Added thread color (${thread.name})"
            )
        }
    }

    fun mergeWithDocument(
        otherDoc: DesignDocument,
        placement: StitchEngine.MergePlacement,
        keepSeparateColors: Boolean
    ) {
        val baseDoc = _uiState.value.activeDoc
        val ar = _uiState.value.arabicUi
        viewModelScope.launch(Dispatchers.Default) {
            val merged = StitchEngine.mergeDesigns(
                baseDoc = baseDoc,
                otherDoc = otherDoc,
                placement = placement,
                keepSeparateColors = keepSeparateColors
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { merged }
                val updated = _uiState.value.activeDoc
                zoomToFit(updated)
                _uiState.update {
                    it.copy(
                        selectedObjectIds = emptySet(),
                        statusMessage = if (ar) {
                            "تم دمج «${otherDoc.name}» بنجاح (${updated.totalStitches} غرزة • ${updated.colorStops} ألوان)"
                        } else {
                            "Merged ${otherDoc.name} (${updated.totalStitches} st • ${updated.colorStops} colors)"
                        }
                    )
                }
            }
        }
    }

    fun mergeWithSavedDesign(
        savedId: String,
        placement: StitchEngine.MergePlacement,
        keepSeparateColors: Boolean
    ) {
        viewModelScope.launch {
            val loaded = repository.loadDesign(savedId) ?: return@launch
            mergeWithDocument(loaded, placement, keepSeparateColors)
        }
    }

    fun mergeWithImportedBytes(
        fileName: String,
        bytes: ByteArray,
        placement: StitchEngine.MergePlacement,
        keepSeparateColors: Boolean
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            val otherDoc = parseDesignBytes(fileName, bytes)
            withContext(Dispatchers.Main) {
                if (otherDoc != null) {
                    mergeWithDocument(otherDoc, placement, keepSeparateColors)
                } else {
                    val ar = _uiState.value.arabicUi
                    _uiState.update {
                        it.copy(statusMessage = if (ar) "تعذر قراءة الملف $fileName للدمج" else "Could not parse $fileName")
                    }
                }
            }
        }
    }

    fun splitDesignPreservingStartEnd(verticalSplit: Boolean, splitSelectedOnly: Boolean = false) {
        if (!guardEditUnlocked()) return
        val stateSnapshot = _uiState.value
        val doc = stateSnapshot.activeDoc
        val ar = stateSnapshot.arabicUi

        if (splitSelectedOnly && stateSnapshot.selectedObject != null) {
            val sel = stateSnapshot.selectedObject!!
            if (sel.locked) return
            viewModelScope.launch(Dispatchers.Default) {
                val b = StitchEngine.boundsOfObject(sel)
                val splitCoord = if (verticalSplit) b.centerX else b.centerY
                val suf1 = if (ar) "(جزء ١)" else "(Part 1)"
                val suf2 = if (ar) "(جزء ٢)" else "(Part 2)"
                val (p1, p2) = StitchEngine.splitObjectPreservingStartEnd(sel, verticalSplit, splitCoord, suf1, suf2)
                withContext(Dispatchers.Main) {
                    if (p1 != null && p2 != null) {
                        updateActiveDoc { cur ->
                            val newList = cur.objects.flatMap { obj ->
                                if (obj.id == sel.id) listOf(p1, p2) else listOf(obj)
                            }
                            cur.copy(objects = newList)
                        }
                        _uiState.update {
                            it.copy(
                                selectedObjectIds = setOf(p1.id, p2.id),
                                statusMessage = if (ar) "تم فصل الكائن مع الحفاظ على البداية والنهاية" else "Split object preserving Start & End"
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(statusMessage = if (ar) "الكائن صغير جداً للفصل" else "Object is too small to split")
                        }
                    }
                }
            }
            return
        }

        if (doc.objects.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            val (part1, part2) = StitchEngine.splitDesignPreservingStartEnd(
                doc = doc,
                verticalSplit = verticalSplit,
                splitAtCenter = true,
                arabicUi = ar
            )
            withContext(Dispatchers.Main) {
                if (part1.objects.isEmpty() || part2.objects.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            statusMessage = if (ar) {
                                "تعذر فصل التصميم على هذا المحور؛ جرّب الاتجاه الآخر."
                            } else {
                                "Could not split design along this axis; try the other orientation."
                            }
                        )
                    }
                    return@withContext
                }
                _uiState.update { state ->
                    val newTabs = state.tabs + part1 + part2
                    state.copy(
                        tabs = newTabs,
                        activeTabIndex = state.tabs.size,
                        selectedObjectIds = emptySet(),
                        canUndo = false,
                        canRedo = false,
                        statusMessage = if (ar) {
                            "تم فصل التصميم إلى جزأين مع الحفاظ على البداية والنهاية"
                        } else {
                            "Split design into 2 tabs preserving Start & End"
                        }
                    )
                }
            }
        }
    }

    fun setStartEndMode(mode: StartEndMode) {
        updateActiveDoc { doc -> StitchEngine.applyStartEndMode(doc, mode) }
        val ar = _uiState.value.arabicUi
        val endPt = _uiState.value.activeDoc.effectiveEndPoint
        val coordText = if (endPt != null) {
            "${LocaleNumberUtils.formatDecimal(endPt.x, 1)}, ${LocaleNumberUtils.formatDecimal(endPt.y, 1)}"
        } else "0.0, 0.0"
        _uiState.update {
            it.copy(
                statusMessage = when (mode) {
                    StartEndMode.AT_LAST_STITCH ->
                        if (ar) "تم ضبط البداية والنهاية عند آخر غرزة ($coordText)" else "Start & End set at last stitch ($coordText)"
                    StartEndMode.CENTER_HOOP ->
                        if (ar) "تم ضبط البداية والنهاية في مركز الطارة (0, 0)" else "Start & End set to Hoop Center (0, 0)"
                    StartEndMode.AUTO_FIRST_LAST ->
                        if (ar) "تم تفعيل البداية والنهاية التلقائية" else "Auto Start & End enabled"
                }
            )
        }
    }

    fun setStartEndAtLastStitch() = setStartEndMode(StartEndMode.AT_LAST_STITCH)

    fun toggleKeepStartEndAtLastStitch() {
        val currentMode = _uiState.value.activeDoc.startEndMode
        val next = if (currentMode == StartEndMode.AT_LAST_STITCH) {
            StartEndMode.AUTO_FIRST_LAST
        } else {
            StartEndMode.AT_LAST_STITCH
        }
        setStartEndMode(next)
    }

    fun applyMachineStartDirection(
        direction: MachineStartDirection,
        keepColorGrouping: Boolean = true
    ) {
        val snapshot = _uiState.value.activeDoc
        val ar = _uiState.value.arabicUi
        if (snapshot.objects.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            val reordered = StitchEngine.reorderMachinePath(
                doc = snapshot,
                direction = direction,
                customStartPoint = null,
                keepColorGrouping = keepColorGrouping,
                arabicUi = ar
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { reordered }
                val firstPt = _uiState.value.activeDoc.effectiveStartPoint
                val coordText = if (firstPt != null) {
                    "${LocaleNumberUtils.formatDecimal(firstPt.x, 1)}, ${LocaleNumberUtils.formatDecimal(firstPt.y, 1)}"
                } else "0.0, 0.0"
                _uiState.update {
                    it.copy(
                        selectedObjectIds = emptySet(),
                        view = it.view.copy(showStartEndMarkers = true),
                        statusMessage = if (ar) {
                            "تم ضبط مسار الماكينة (${direction.labelAr}) • البداية ($coordText)"
                        } else {
                            "Machine path: ${direction.label} • Start ($coordText)"
                        }
                    )
                }
            }
        }
    }

    fun activateCustomStartPointTool(keepColorGrouping: Boolean = true) {
        customStartKeepColorGrouping = keepColorGrouping
        val ar = _uiState.value.arabicUi
        _uiState.update {
            it.copy(
                activeTool = ToolMode.SET_MACHINE_START,
                view = it.view.copy(showStartEndMarkers = true),
                statusMessage = if (ar) {
                    "اضغط على الموضع المطلوب في الرسمة لبدء شغل الماكينة منه"
                } else {
                    "Tap anywhere on the design to set where the machine starts"
                }
            )
        }
    }

    fun setMachineStartAtCanvasPoint(pointMm: PointMm) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value.activeDoc
        val ar = _uiState.value.arabicUi
        if (snapshot.objects.isEmpty()) {
            selectTool(ToolMode.SELECT)
            return
        }
        val keepColors = customStartKeepColorGrouping
        viewModelScope.launch(Dispatchers.Default) {
            val reordered = StitchEngine.reorderMachinePath(
                doc = snapshot,
                direction = null,
                customStartPoint = pointMm,
                keepColorGrouping = keepColors,
                arabicUi = ar
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { reordered }
                val firstObj = _uiState.value.activeDoc.objects.firstOrNull()
                val firstPt = _uiState.value.activeDoc.effectiveStartPoint
                val coordText = if (firstPt != null) {
                    "${LocaleNumberUtils.formatDecimal(firstPt.x, 1)}, ${LocaleNumberUtils.formatDecimal(firstPt.y, 1)}"
                } else {
                    "${LocaleNumberUtils.formatDecimal(pointMm.x, 1)}, ${LocaleNumberUtils.formatDecimal(pointMm.y, 1)}"
                }
                _uiState.update {
                    it.copy(
                        activeTool = ToolMode.SELECT,
                        selectedObjectIds = firstObj?.let { o -> setOf(o.id) } ?: emptySet(),
                        view = it.view.copy(showStartEndMarkers = true),
                        statusMessage = if (ar) {
                            "ستبدأ الماكينة الشغل من النقطة ($coordText)"
                        } else {
                            "Machine will start stitching near ($coordText)"
                        }
                    )
                }
            }
        }
    }

    fun cleanDeadStitchesAndTrims(
        wholeDesign: Boolean,
        removeDeadStitches: Boolean,
        minDeadStitchMm: Float,
        removePhantomTrims: Boolean,
        minJumpTrimMm: Float
    ) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val stats = StitchEngine.cleanDeadStitchesAndPhantomTrims(
                doc = snapshot.activeDoc,
                targetIds = targetIds,
                removeDeadStitches = removeDeadStitches,
                minDeadStitchMm = minDeadStitchMm,
                removePhantomTrims = removePhantomTrims,
                minJumpTrimMm = minJumpTrimMm
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { stats.doc }
                val totalTrimsRemoved = stats.removedPhantomTrims + stats.removedMicroJumps
                _uiState.update {
                    it.copy(
                        statusMessage = if (stats.totalRemoved > 0) {
                            if (ar) {
                                "تم التنظيف: إزالة ${stats.removedDeadStitches} غرزة ميتة • $totalTrimsRemoved مقص ونطة وهمية"
                            } else {
                                "Cleaned: removed ${stats.removedDeadStitches} dead stitches • $totalTrimsRemoved phantom trims/jumps"
                            }
                        } else {
                            if (ar) {
                                "التصميم نظيف بالفعل ولا توجد غرز ميتة أو مقصات وهمية"
                            } else {
                                "Design is already clean — no dead stitches or phantom trims found"
                            }
                        }
                    )
                }
            }
        }
    }

    fun applyLeadInJump(
        distanceCm: Float,
        direction: LeadInJumpDirection = LeadInJumpDirection.FROM_TOP,
        fromHoopCenter: Boolean = false
    ) {
        if (!guardEditUnlocked()) return
        val ar = _uiState.value.arabicUi
        updateActiveDoc { doc ->
            StitchEngine.applyLeadInJump(
                doc = doc,
                distanceCm = distanceCm,
                direction = direction,
                fromHoopCenter = fromHoopCenter
            )
        }
        val activeOffset = _uiState.value.activeDoc.leadInJumpOffsetMm
        _uiState.update {
            it.copy(
                view = it.view.copy(
                    showStartEndMarkers = true,
                    showConnectors = if (activeOffset != null) true else it.view.showConnectors
                ),
                statusMessage = when {
                    activeOffset == null -> if (ar) {
                        "تم إلغاء جامب البداية — يبدأ التطريز مباشرة"
                    } else {
                        "Lead-in jump cleared"
                    }
                    fromHoopCenter -> {
                        val distMm = kotlin.math.hypot(activeOffset.x, activeOffset.y)
                        val cmStr = LocaleNumberUtils.formatDecimal(distMm / 10f, 1)
                        if (ar) {
                            "جامب بداية من مركز الطارة ($cmStr سم / ${distMm.toInt()} مم) ثم يبدأ التطريز"
                        } else {
                            "Lead-in jump from hoop center ($cmStr cm / ${distMm.toInt()} mm) before stitching"
                        }
                    }
                    else -> {
                        val cmStr = LocaleNumberUtils.formatDecimal(distanceCm, 1)
                        val mmInt = (distanceCm * 10f).toInt()
                        if (ar) {
                            "تم إضافة جامب بداية $cmStr سم ($mmInt مم) قبل بدء التطريز"
                        } else {
                            "Added $cmStr cm ($mmInt mm) lead-in jump before stitching starts"
                        }
                    }
                }
            )
        }
    }

    fun optimizeForMachineSpeed(
        wholeDesign: Boolean,
        level: StitchEngine.SpeedOptimizeLevel,
        keepColorsSeparate: Boolean
    ) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val stats = StitchEngine.optimizeDesignForMachineSpeed(
                doc = snapshot.activeDoc,
                level = level,
                targetIds = targetIds,
                keepColorsSeparate = keepColorsSeparate
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { stats.doc }
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            "تسريع الماكينة (${stats.timeSavedPercent}% أسرع): وفرّت ${stats.stitchesSaved} غرزة • الزمن ${stats.after.estimatedSeconds}ث بدلاً من ${stats.before.estimatedSeconds}ث"
                        } else {
                            "Machine speed optimized (${stats.timeSavedPercent}% faster): saved ${stats.stitchesSaved} st • ${stats.after.estimatedSeconds}s vs ${stats.before.estimatedSeconds}s"
                        }
                    )
                }
            }
        }
    }

    fun activateTrimTapTool(addMode: Boolean) {
        val ar = _uiState.value.arabicUi
        val tool = if (addMode) ToolMode.ADD_TRIM else ToolMode.REMOVE_TRIM
        _uiState.update {
            it.copy(
                activeTool = tool,
                view = it.view.copy(showConnectors = true),
                statusMessage = if (addMode) {
                    if (ar) "اضغط على أي غرزة أو نقطة انتقال بالرسمة لإضافة مقص (✂)"
                    else "Tap anywhere on the design to insert a TRIM cut (✂)"
                } else {
                    if (ar) "اضغط على أي علامة مقص (✂) على الرسمة لحذفها"
                    else "Tap any TRIM marker (✂) on the canvas to remove it"
                }
            )
        }
    }

    fun handleCanvasTrimTap(pointMm: PointMm, addMode: Boolean) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        if (snapshot.activeDoc.objects.isEmpty()) {
            selectTool(ToolMode.SELECT)
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val res = StitchEngine.applyTrimAtCanvasPoint(
                doc = snapshot.activeDoc,
                pointMm = pointMm,
                addMode = addMode,
                snapRadiusMm = 14f,
                arabicUi = ar
            )
            withContext(Dispatchers.Main) {
                if (res.foundAndChanged) {
                    updateActiveDoc { res.stats.doc }
                    val ptStr = res.snappedPoint?.let {
                        "${LocaleNumberUtils.formatDecimal(it.x, 1)}, ${LocaleNumberUtils.formatDecimal(it.y, 1)}"
                    } ?: ""
                    _uiState.update {
                        it.copy(
                            view = it.view.copy(showConnectors = true),
                            statusMessage = if (addMode) {
                                if (ar) "✂ تم إضافة مقص عند ($ptStr) • إجمالي المقصات: ${res.stats.trimsAfter}"
                                else "✂ Added TRIM near ($ptStr) • Total trims: ${res.stats.trimsAfter}"
                            } else {
                                if (ar) "تم إزالة المقص عند ($ptStr) • إجمالي المقصات: ${res.stats.trimsAfter}"
                                else "Removed TRIM near ($ptStr) • Total trims: ${res.stats.trimsAfter}"
                            }
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            statusMessage = if (addMode) {
                                if (ar) "اقترب أكثر من غرزة أو خط لتثبيت المقص عندها"
                                else "Tap closer to a stitch or contour to insert a TRIM"
                            } else {
                                if (ar) "لا توجد علامة مقص قريبة من موضع الضغط"
                                else "No active TRIM found near that tap point"
                            }
                        )
                    }
                }
            }
        }
    }

    fun addTrimManual(wholeDesign: Boolean, includeColorChanges: Boolean = true) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val stats = StitchEngine.addTrimToObjects(
                doc = snapshot.activeDoc,
                targetIds = targetIds,
                includeColorChanges = includeColorChanges
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { stats.doc }
                _uiState.update {
                    it.copy(
                        view = it.view.copy(showConnectors = true),
                        statusMessage = if (ar) {
                            "✂ تم إضافة المقص (${stats.trimsBefore} ← ${stats.trimsAfter} مقص)"
                        } else {
                            "✂ Trims updated (${stats.trimsBefore} -> ${stats.trimsAfter})"
                        }
                    )
                }
            }
        }
    }

    fun removeTrimsManual(wholeDesign: Boolean, disableColorChangeTrims: Boolean = false) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val stats = StitchEngine.removeTrimsFromDoc(
                doc = snapshot.activeDoc,
                targetIds = targetIds,
                disableColorChangeTrims = disableColorChangeTrims
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { stats.doc }
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            "تم حذف/تعطيل المقص (${stats.trimsBefore} ← ${stats.trimsAfter} مقص)"
                        } else {
                            "Removed/disabled trims (${stats.trimsBefore} -> ${stats.trimsAfter})"
                        }
                    )
                }
            }
        }
    }

    fun applyAutoTrimSettings(
        trimOnColorChange: Boolean,
        addJumpThresholdMm: Float?,
        removeShortThresholdMm: Float?
    ) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        viewModelScope.launch(Dispatchers.Default) {
            val stats = StitchEngine.applyAutoTrimRules(
                doc = snapshot.activeDoc,
                trimOnColorChange = trimOnColorChange,
                addTrimOnJumpsOverMm = addJumpThresholdMm,
                removeShortTrimsUnderMm = removeShortThresholdMm,
                arabicUi = ar
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { stats.doc }
                _uiState.update {
                    it.copy(
                        view = it.view.copy(showConnectors = true),
                        statusMessage = if (ar) {
                            "✂ تم تطبيق التحكم التلقائي بالمقص: ${stats.trimsBefore} ← ${stats.trimsAfter} مقص"
                        } else {
                            "✂ Auto trim rules applied: ${stats.trimsBefore} -> ${stats.trimsAfter} trims"
                        }
                    )
                }
            }
        }
    }

    fun buildExportBytes(format: MachineFormat): ByteArray {
        val doc = _uiState.value.activeDoc
        val stitches = doc.buildMachineStitches()
        val startAtFirstStitchOrigin = doc.startEndMode != StartEndMode.CENTER_HOOP
        return when (format) {
            MachineFormat.DST -> DstCodec.encodeDst(
                designName = doc.name,
                stitches = stitches,
                colorStops = doc.colorStops,
                startAtFirstPoint = startAtFirstStitchOrigin
            )
            MachineFormat.DSB -> DstCodec.encodeDsb(
                designName = doc.name,
                stitches = stitches,
                colorStops = doc.colorStops,
                startAtFirstPoint = startAtFirstStitchOrigin,
                trimBeforeColorChange = doc.trimOnColorChange
            )
            MachineFormat.EXP -> DstCodec.encodeExp(
                stitches = stitches,
                startAtFirstPoint = startAtFirstStitchOrigin
            )
            MachineFormat.EMP -> DstCodec.encodeEmp(
                designName = doc.name,
                stitches = stitches,
                colorStops = doc.colorStops,
                widthMm = doc.bounds.width,
                heightMm = doc.bounds.height,
                designJson = DesignSerializer.toJson(doc),
                startAtFirstPoint = startAtFirstStitchOrigin
            )
        }
    }

    fun buildEmbJsonBytes(): ByteArray {
        return DesignSerializer.toJson(_uiState.value.activeDoc).toByteArray(Charsets.UTF_8)
    }

    private fun buildDocumentFromDecodedParts(
        fileName: String,
        decoded: DstCodec.DstDecodedDesign,
        formatTag: String
    ): DesignDocument? {
        val parts = decoded.parts
        if (parts.isEmpty()) return null
        var prevColor = parts.first().colorBlockIndex
        val rawObjs = parts.mapIndexed { idx, part ->
            val trimEntry = idx > 0 && part.colorBlockIndex != prevColor
            prevColor = part.colorBlockIndex
            StitchEngine.regenerate(
                EmbroideryObject(
                    id = UUID.randomUUID().toString(),
                    name = "$formatTag جزء ${idx + 1}",
                    toolLabel = "Imported $formatTag",
                    colorIndex = ThreadCatalog.importColorIndex(part.colorBlockIndex),
                    geometry = ObjectGeometry.RawStitchBlock(part.stitches),
                    params = StitchParams(stitchType = StitchType.CHENILLE_MOSS),
                    trimBeforeEntry = trimEntry
                )
            )
        }
        val rawDoc = DesignDocument(
            id = UUID.randomUUID().toString(),
            name = fileName,
            objects = rawObjs,
            palette = ThreadCatalog.defaultPalette
        )
        val b = rawDoc.bounds
        val needCenter = rawObjs.isNotEmpty() && hypot(b.centerX, b.centerY) > 10f
        val shiftX = if (needCenter) -b.centerX else 0f
        val shiftY = if (needCenter) -b.centerY else 0f

        val firstNormal = decoded.firstNormalStitch
        val leadJumpDist = if (firstNormal != null) hypot(firstNormal.x, firstNormal.y) else 0f
        val leadInOffset = if (
            firstNormal != null &&
            (decoded.hadInitialJump || leadJumpDist > 3.5f) &&
            leadJumpDist > 1.0f
        ) {
            PointMm(-firstNormal.x, -firstNormal.y)
        } else {
            null
        }

        val lastNormal = decoded.lastNormalStitch
        val trailingDist = if (lastNormal != null) {
            hypot(decoded.finalPoint.x - lastNormal.x, decoded.finalPoint.y - lastNormal.y)
        } else {
            0f
        }
        val endAnchor = if (decoded.hadTrailingJump && lastNormal != null && trailingDist > 1.0f) {
            PointMm(decoded.finalPoint.x + shiftX, decoded.finalPoint.y + shiftY)
        } else {
            null
        }

        val shiftedObjs = if (needCenter) {
            rawObjs.map { StitchEngine.translateObjectFast(it, shiftX, shiftY) }
        } else {
            rawObjs
        }
        return rawDoc.copy(
            objects = shiftedObjs,
            leadInJumpOffsetMm = leadInOffset,
            endAnchor = endAnchor
        )
    }

    private fun buildDocumentFromDecodedParts(
        fileName: String,
        parts: List<DstCodec.DstDecodedPart>,
        formatTag: String
    ): DesignDocument? = buildDocumentFromDecodedParts(
        fileName = fileName,
        decoded = DstCodec.DstDecodedDesign(parts = parts),
        formatTag = formatTag
    )

    private fun parseDesignBytes(fileName: String, bytes: ByteArray): DesignDocument? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".dsb") -> {
                val decoded = DstCodec.decodeDsbPartsWithOrigins(bytes)
                buildDocumentFromDecodedParts(fileName, decoded, "DSB")
            }
            lower.endsWith(".emp") || lower.endsWith(".emb") -> {
                when (val decoded = DstCodec.decodeEmp(bytes)) {
                    is DstCodec.EmpDecodeResult.ParametricJson ->
                        runCatching { DesignSerializer.fromJson(decoded.json) }.getOrNull()?.copy(name = fileName)
                    is DstCodec.EmpDecodeResult.MachineParts ->
                        buildDocumentFromDecodedParts(
                            fileName = fileName,
                            decoded = decoded.decodedDesign ?: DstCodec.DstDecodedDesign(decoded.parts),
                            formatTag = decoded.sourceKind
                        )
                    null -> null
                }
            }
            lower.endsWith(".dst") -> {
                val decoded = if (DstCodec.looksLikeDsbBody(bytes, 512)) {
                    DstCodec.decodeDsbPartsWithOrigins(bytes)
                } else {
                    DstCodec.decodeDstPartsWithOrigins(bytes)
                }
                if (decoded.parts.isNotEmpty()) {
                    buildDocumentFromDecodedParts(fileName, decoded, "DST")
                } else {
                    val fallbackParts = DstCodec.decodeDst(bytes).mapIndexed { idx, pts ->
                        DstCodec.DstDecodedPart(idx, pts)
                    }
                    buildDocumentFromDecodedParts(fileName, fallbackParts, "DST")
                }
            }
            else -> {
                runCatching { DesignSerializer.fromJson(bytes.toString(Charsets.UTF_8)) }.getOrNull()
                    ?: when (val decoded = DstCodec.decodeEmp(bytes)) {
                        is DstCodec.EmpDecodeResult.ParametricJson ->
                            runCatching { DesignSerializer.fromJson(decoded.json) }.getOrNull()
                        is DstCodec.EmpDecodeResult.MachineParts ->
                            buildDocumentFromDecodedParts(
                                fileName = fileName,
                                decoded = decoded.decodedDesign ?: DstCodec.DstDecodedDesign(decoded.parts),
                                formatTag = decoded.sourceKind
                            )
                        null -> null
                    }
            }
        }
    }

    fun importFileBytes(fileName: String, bytes: ByteArray) {
        viewModelScope.launch(Dispatchers.Default) {
            val importedDoc = parseDesignBytes(fileName, bytes)
            withContext(Dispatchers.Main) {
                if (importedDoc != null) {
                    _uiState.update { state ->
                        state.copy(
                            tabs = state.tabs + importedDoc,
                            activeTabIndex = state.tabs.size,
                            selectedObjectIds = emptySet(),
                            statusMessage = if (state.arabicUi) {
                                "تم استيراد $fileName (${importedDoc.totalStitches} غرزة • ${importedDoc.colorStops} ألوان)"
                            } else {
                                "Imported $fileName (${importedDoc.totalStitches} st • ${importedDoc.colorStops} colors)"
                            }
                        )
                    }
                    zoomToFit(importedDoc)
                } else {
                    _uiState.update {
                        it.copy(
                            statusMessage = if (it.arabicUi) "تعذر قراءة الملف $fileName" else "Could not parse $fileName"
                        )
                    }
                }
            }
        }
    }

    fun setBackdropBitmap(bitmap: Bitmap?, autoDigitizeNow: Boolean) {
        _uiState.update { it.copy(backdropBitmap = bitmap, showBackdrop = bitmap != null) }
        if (bitmap != null && autoDigitizeNow) {
            viewModelScope.launch(Dispatchers.Default) {
                val palette = _uiState.value.activeDoc.palette
                val generated = AutoDigitizer.autoDigitizeBitmap(bitmap, palette)
                withContext(Dispatchers.Main) {
                    if (generated.isNotEmpty()) {
                        updateActiveDoc { doc -> doc.copy(objects = doc.objects + generated) }
                        _uiState.update {
                            it.copy(
                                showBackdrop = false,
                                statusMessage = if (it.arabicUi) {
                                    "تم تحويل الصورة إلى ${generated.size} منطقة موس شنيط"
                                } else {
                                    "Auto-Digitized ${generated.size} Chenille Moss regions"
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    fun setBackdropOpacity(opacity: Float) {
        _uiState.update { it.copy(backdropOpacity = opacity.coerceIn(0.1f, 0.9f)) }
    }

    fun toggleBackdropVisible() {
        _uiState.update { it.copy(showBackdrop = !it.showBackdrop) }
    }

    // --- Measure Tool ---
    fun setMeasureSegment(start: PointMm?, end: PointMm?) {
        _uiState.update { it.copy(measureStart = start, measureEnd = end) }
    }

    // --- Slow Redraw / Stitch Player ---
    fun toggleSlowRedraw() {
        val wasActive = _uiState.value.slowRedraw.active
        if (wasActive) {
            stopSlowRedraw()
        } else {
            val total = _uiState.value.activeDoc.objects.filter { it.visible }.sumOf { it.cachedStitches.size }
            _uiState.update {
                it.copy(
                    slowRedraw = it.slowRedraw.copy(active = true, isPlaying = true, currentStitchIndex = 0)
                )
            }
            if (total > 0) startPlaybackLoop()
        }
    }

    fun stopSlowRedraw() {
        playbackJob?.cancel()
        _uiState.update { it.copy(slowRedraw = SlowRedrawState(active = false, isPlaying = false, currentStitchIndex = 0)) }
    }

    fun togglePlayPauseSlowRedraw() {
        val sr = _uiState.value.slowRedraw
        if (sr.isPlaying) {
            playbackJob?.cancel()
            _uiState.update { it.copy(slowRedraw = sr.copy(isPlaying = false)) }
        } else {
            _uiState.update { it.copy(slowRedraw = sr.copy(isPlaying = true)) }
            startPlaybackLoop()
        }
    }

    fun scrubSlowRedraw(index: Int) {
        var total = 0
        for (obj in _uiState.value.activeDoc.objects) {
            if (obj.visible) total += obj.cachedStitches.size
        }
        _uiState.update {
            it.copy(slowRedraw = it.slowRedraw.copy(currentStitchIndex = index.coerceIn(0, total)))
        }
    }

    fun setSlowRedrawSpeed(spm: Int) {
        _uiState.update { it.copy(slowRedraw = it.slowRedraw.copy(speedSpm = spm.coerceIn(120, 2400))) }
    }

    private fun computeVisibleStitchCount(doc: DesignDocument): Int {
        var sum = 0
        for (obj in doc.objects) {
            if (obj.visible) sum += obj.cachedStitches.size
        }
        return sum
    }

    private fun slowRedrawTransitionIndices(doc: DesignDocument): List<Int> {
        val visible = doc.objects.filter { it.visible && it.cachedStitches.isNotEmpty() }
        if (visible.isEmpty()) return emptyList()
        val boundaries = ArrayList<Int>()
        var offset = 0
        var prevObj: EmbroideryObject? = null
        for (curObj in visible) {
            if (prevObj != null) {
                val prevPt = prevObj.cachedStitches.lastOrNull()
                val curPt = curObj.cachedStitches.firstOrNull()
                val jumpDist = if (prevPt != null && curPt != null) {
                    hypot(curPt.x - prevPt.x, curPt.y - prevPt.y)
                } else 0f
                val isColorSwitch = curObj.colorIndex != prevObj.colorIndex
                val hasTrim = curObj.trimBeforeEntry || (isColorSwitch && doc.trimOnColorChange)
                if (hasTrim || isColorSwitch || jumpDist >= 2.0f) {
                    boundaries.add(offset + 1)
                }
            }
            for ((sIdx, s) in curObj.cachedStitches.withIndex()) {
                if (s.kind == StitchKind.TRIM) {
                    boundaries.add(offset + sIdx + 1)
                }
            }
            offset += curObj.cachedStitches.size
            prevObj = curObj
        }
        return boundaries
    }

    private fun startPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            var lastPausingBoundary = -1
            var cachedObjectsRef: List<EmbroideryObject>? = null
            var cachedTrimFlag: Boolean? = null
            var cachedTotal = 0
            var cachedTransitions: List<Int> = emptyList()
            while (true) {
                val state = _uiState.value
                val sr = state.slowRedraw
                if (!sr.active || !sr.isPlaying) break
                val doc = state.activeDoc
                if (cachedObjectsRef !== doc.objects || cachedTrimFlag != doc.trimOnColorChange) {
                    cachedObjectsRef = doc.objects
                    cachedTrimFlag = doc.trimOnColorChange
                    cachedTotal = computeVisibleStitchCount(doc)
                    cachedTransitions = slowRedrawTransitionIndices(doc)
                }
                val total = cachedTotal
                if (total == 0 || sr.currentStitchIndex >= total) {
                    _uiState.update {
                        it.copy(slowRedraw = it.slowRedraw.copy(isPlaying = false, currentStitchIndex = total))
                    }
                    break
                }
                val step = max(1, sr.speedSpm / 60)
                val curIdx = sr.currentStitchIndex
                val rawNext = (curIdx + step).coerceAtMost(total)
                var crossedBoundary: Int? = null
                for (b in cachedTransitions) {
                    if (b > curIdx && b <= rawNext && b != lastPausingBoundary) {
                        crossedBoundary = b
                        break
                    }
                    if (b > rawNext) break
                }
                val nextIndex = crossedBoundary ?: rawNext
                _uiState.update {
                    it.copy(
                        slowRedraw = it.slowRedraw.copy(
                            currentStitchIndex = nextIndex
                        )
                    )
                }
                if (crossedBoundary != null) {
                    lastPausingBoundary = crossedBoundary
                    delay(480L)
                } else {
                    delay(33L)
                }
            }
        }
    }

    // --- Wilcom Pro Quality & Machine Prep Tools ---
    fun activateObjectSelectMode() {
        val ar = _uiState.value.arabicUi
        _uiState.update {
            it.copy(
                activeTool = ToolMode.SELECT,
                statusMessage = if (ar) {
                    "تحديد كائن بلمسة: اضغط مباشرة على أي كائن أو غرزة لتحديده"
                } else {
                    "Object Select active: tap any object or stitch"
                }
            )
        }
    }

    fun inspectShortJumps(wholeDesign: Boolean, thresholdMm: Float): StitchEngine.JumpInspectionStats {
        val snapshot = _uiState.value
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        return StitchEngine.inspectShortJumps(
            doc = snapshot.activeDoc,
            targetIds = targetIds,
            maxJumpDistanceMm = thresholdMm
        )
    }

    fun removeShortJumps(wholeDesign: Boolean, maxJumpDistanceMm: Float) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds

        fun applyStats(stats: StitchEngine.ShortJumpRemovalStats) {
            if (stats.totalRemoved > 0) {
                updateActiveDoc { stats.doc }
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (stats.totalRemoved > 0) {
                        val maxJ = LocaleNumberUtils.formatDecimal(maxJumpDistanceMm, 1)
                        if (ar) {
                            "تم حذف ${stats.totalRemoved} جامب قصير (< $maxJ مم) • الإبقاء على ${stats.preservedLongJumps} جامب طويل و ${stats.preservedColorTrims} قص"
                        } else {
                            "Removed ${stats.totalRemoved} short jumps (< $maxJ mm) • Kept ${stats.preservedLongJumps} long jumps & ${stats.preservedColorTrims} trims"
                        }
                    } else {
                        val maxJ = LocaleNumberUtils.formatDecimal(maxJumpDistanceMm, 1)
                        if (ar) {
                            "لا توجد أوامر جامب قصيرة أقل من $maxJ مم (تم الحفاظ على الجامب الطويل والقصات)"
                        } else {
                            "No short jumps under $maxJ mm found (long jumps & trims preserved)"
                        }
                    }
                )
            }
        }

        val stitchLoad = computeVisibleStitchCount(doc)
        if (stitchLoad <= 15_000) {
            val stats = StitchEngine.removeShortJumps(
                doc = doc,
                maxJumpDistanceMm = maxJumpDistanceMm,
                targetIds = targetIds
            )
            applyStats(stats)
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val stats = StitchEngine.removeShortJumps(
                    doc = doc,
                    maxJumpDistanceMm = maxJumpDistanceMm,
                    targetIds = targetIds
                )
                withContext(Dispatchers.Main) {
                    applyStats(stats)
                }
            }
        }
    }

    fun applyClosestJoin(wholeDesign: Boolean, keepColorGrouping: Boolean = true) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        fun finishJoin(nextDoc: DesignDocument) {
            updateActiveDoc { nextDoc }
            _uiState.update {
                it.copy(
                    view = it.view.copy(showConnectors = true, showStartEndMarkers = true),
                    statusMessage = if (ar) {
                        "تم تطبيق أقرب نقطة توصيل (Closest Join) لتقليل القفزات بين الأجزاء"
                    } else {
                        "Applied Closest Join across objects"
                    }
                )
            }
        }
        if (computeVisibleStitchCount(doc) <= 15_000) {
            finishJoin(StitchEngine.applyClosestJoin(doc, targetIds = targetIds, keepColorGrouping = keepColorGrouping))
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val joined = StitchEngine.applyClosestJoin(doc, targetIds = targetIds, keepColorGrouping = keepColorGrouping)
                withContext(Dispatchers.Main) { finishJoin(joined) }
            }
        }
    }

    fun removeOverlaps(wholeDesign: Boolean, overlapMarginMm: Float = 0.65f) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val stats = StitchEngine.removeOverlapsInDoc(doc, overlapMarginMm = overlapMarginMm, targetIds = targetIds)
            withContext(Dispatchers.Main) {
                updateActiveDoc { stats.doc }
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            if (stats.removedStitches > 0) {
                                "إزالة التداخل: تم حذف ${stats.removedStitches} غرزة متداخلة من ${stats.affectedObjects} جزء"
                            } else {
                                "لا توجد غرز متداخلة زائدة تحتاج إزالة"
                            }
                        } else {
                            if (stats.removedStitches > 0) {
                                "Removed ${stats.removedStitches} overlapping stitches across ${stats.affectedObjects} objects"
                            } else {
                                "No overlapping buried stitches found"
                            }
                        }
                    )
                }
            }
        }
    }

    fun applyTieInOut(wholeDesign: Boolean, enable: Boolean) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        updateActiveDoc { doc ->
            StitchEngine.applyTieInOutToDoc(doc, targetIds = targetIds, enable = enable)
        }
        _uiState.update {
            it.copy(
                statusMessage = if (ar) {
                    if (enable) "تم تفعيل غرز الأمان (Tie-In / Tie-Off) لمنع فك الخيط" else "تم إيقاف غرز الأمان"
                } else {
                    if (enable) "Tie-In / Tie-Off lock stitches enabled" else "Tie-In / Tie-Off lock stitches disabled"
                }
            )
        }
    }

    fun applyPullCompensation(wholeDesign: Boolean, pullCompMm: Float = 0.35f) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val nextDoc = StitchEngine.applyPullCompensationToDoc(doc, targetIds = targetIds, pullCompMm = pullCompMm)
            withContext(Dispatchers.Main) {
                updateActiveDoc { nextDoc }
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            "تم تطبيق تعويض شد القماش (+${LocaleNumberUtils.formatDecimal(pullCompMm, 2)} مم)"
                        } else {
                            "Applied Pull Comp (+${LocaleNumberUtils.formatDecimal(pullCompMm, 2)} mm)"
                        }
                    )
                }
            }
        }
    }

    fun applyAutoUnderlay(wholeDesign: Boolean, enable: Boolean = true) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val nextDoc = StitchEngine.applyAutoUnderlayToDoc(doc, targetIds = targetIds, enable = enable)
            withContext(Dispatchers.Main) {
                updateActiveDoc { nextDoc }
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            if (enable) "تم تطبيق بطانة التثبيت الأوتوماتيك حسب نوع وعرض كل جزء" else "تمت إزالة البطانة"
                        } else {
                            if (enable) "Applied Auto Underlay based on stitch type and width" else "Underlay cleared"
                        }
                    )
                }
            }
        }
    }

    fun autoFitDesignToHoop() {
        if (!guardEditUnlocked()) return
        val doc = _uiState.value.activeDoc
        val ar = _uiState.value.arabicUi
        fun finishFit(fitted: DesignDocument) {
            updateActiveDoc { fitted }
            val updated = _uiState.value.activeDoc
            zoomToFit(updated)
            val b = updated.bounds
            _uiState.update {
                it.copy(
                    view = it.view.copy(showHoop = true),
                    statusMessage = if (ar) {
                        "ملاءمة داخل الطارة: ${LocaleNumberUtils.formatDecimal(b.width, 1)} × ${LocaleNumberUtils.formatDecimal(b.height, 1)} مم في المركز"
                    } else {
                        "Auto Fit to Hoop: ${LocaleNumberUtils.formatDecimal(b.width, 1)} × ${LocaleNumberUtils.formatDecimal(b.height, 1)} mm"
                    }
                )
            }
        }
        if (computeVisibleStitchCount(doc) <= 15_000) {
            finishFit(StitchEngine.autoFitToHoop(doc))
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val fitted = StitchEngine.autoFitToHoop(doc)
                withContext(Dispatchers.Main) { finishFit(fitted) }
            }
        }
    }

    fun connectPathsWithoutTrim(wholeDesign: Boolean, connectDifferentColors: Boolean = false) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        fun finishConnect(stats: StitchEngine.PathConnectStats) {
            updateActiveDoc { stats.doc }
            _uiState.update {
                it.copy(
                    view = it.view.copy(showConnectors = true),
                    statusMessage = if (ar) {
                        "تم ربط المسارات بدون قص (إزالة ${stats.trimsChanged} مقص • ${stats.bridgesCount} جسر توصيل)"
                    } else {
                        "Connected paths without trim (cleared ${stats.trimsChanged} trims, ${stats.bridgesCount} bridges)"
                    }
                )
            }
        }
        if (computeVisibleStitchCount(doc) <= 15_000) {
            finishConnect(
                StitchEngine.connectPathsWithoutTrim(
                    doc = doc,
                    targetIds = targetIds,
                    connectDifferentColors = connectDifferentColors,
                    arabicUi = ar
                )
            )
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val stats = StitchEngine.connectPathsWithoutTrim(
                    doc = doc,
                    targetIds = targetIds,
                    connectDifferentColors = connectDifferentColors,
                    arabicUi = ar
                )
                withContext(Dispatchers.Main) { finishConnect(stats) }
            }
        }
    }

    fun restorePathsWithTrim(wholeDesign: Boolean) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        fun finishRestore(stats: StitchEngine.PathConnectStats) {
            updateActiveDoc { stats.doc }
            _uiState.update {
                it.copy(
                    view = it.view.copy(showConnectors = true),
                    statusMessage = if (ar) {
                        "تم إرجاع المسارات بالقص ✂ (تفعيل ${stats.trimsChanged} مقص • إزالة ${stats.bridgesCount} جسر توصيل)"
                    } else {
                        "Restored trimmed paths ✂ (${stats.trimsChanged} trims enabled, ${stats.bridgesCount} bridges removed)"
                    }
                )
            }
        }
        if (computeVisibleStitchCount(doc) <= 15_000) {
            finishRestore(StitchEngine.restorePathsWithTrim(doc = doc, targetIds = targetIds))
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val stats = StitchEngine.restorePathsWithTrim(doc = doc, targetIds = targetIds)
                withContext(Dispatchers.Main) { finishRestore(stats) }
            }
        }
    }

    fun addOffsetOutlineBorder(
        wholeDesign: Boolean,
        isSatinBorder: Boolean,
        offsetMm: Float = 1.8f,
        borderWidthMm: Float = 2.8f
    ) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        fun finishBorder(nextDoc: DesignDocument) {
            updateActiveDoc { nextDoc }
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) {
                        if (isSatinBorder) "تم إنشاء برواز شنيط موس حول التصميم" else "تم إنشاء برواز شنيط سلسلة (Offset Outline)"
                    } else {
                        if (isSatinBorder) "Created Chenille Moss Border around selection/design" else "Created Chain Offset Outline"
                    }
                )
            }
        }
        if (computeVisibleStitchCount(doc) <= 15_000) {
            finishBorder(
                StitchEngine.createOffsetOutlineBorder(
                    doc = doc,
                    targetIds = targetIds,
                    offsetMm = offsetMm,
                    isSatinBorder = isSatinBorder,
                    borderWidthMm = borderWidthMm,
                    colorIndex = snapshot.activeColorIndex,
                    arabicUi = ar
                )
            )
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val nextDoc = StitchEngine.createOffsetOutlineBorder(
                    doc = doc,
                    targetIds = targetIds,
                    offsetMm = offsetMm,
                    isSatinBorder = isSatinBorder,
                    borderWidthMm = borderWidthMm,
                    colorIndex = snapshot.activeColorIndex,
                    arabicUi = ar
                )
                withContext(Dispatchers.Main) { finishBorder(nextDoc) }
            }
        }
    }

    fun quickConvertDesignStitch(
        wholeDesign: Boolean,
        preset: QuickStitchPreset,
        addChainBorderOnMoss: Boolean = true
    ) {
        if (!guardEditUnlocked()) return
        val snapshot = _uiState.value
        val doc = snapshot.activeDoc
        val ar = snapshot.arabicUi
        val targetIds = if (wholeDesign || snapshot.selectedObjectIds.isEmpty()) emptySet() else snapshot.selectedObjectIds
        viewModelScope.launch(Dispatchers.Default) {
            val nextDoc = StitchEngine.quickConvertDesignStitchType(
                doc = doc,
                targetIds = targetIds,
                preset = preset,
                addChainOutlineOnMoss = addChainBorderOnMoss,
                arabicUi = ar
            )
            withContext(Dispatchers.Main) {
                updateActiveDoc { nextDoc }
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            "تم تحويل غرزة التصميم بسرعة إلى: ${preset.labelAr}"
                        } else {
                            "Quick converted stitch type to: ${preset.label}"
                        }
                    )
                }
            }
        }
    }

    // --- Auto Inner Selection ("تحديد الهيكل ← تحديد داخلي تلقائي") ---
    fun selectStructureInRect(p1: PointMm, p2: PointMm) {
        val state = _uiState.value
        val doc = state.activeDoc
        val ar = state.arabicUi
        val rect = RectMm(
            left = min(p1.x, p2.x),
            top = min(p1.y, p2.y),
            right = max(p1.x, p2.x),
            bottom = max(p1.y, p2.y)
        )
        val isSingleTap = rect.width < 2.2f && rect.height < 2.2f
        if (isSingleTap) {
            val tapPt = PointMm((rect.left + rect.right) * 0.5f, (rect.top + rect.bottom) * 0.5f)
            val hit = doc.objects.asReversed().firstOrNull {
                StitchEngine.hitTest(it, tapPt, toleranceMm = 4.5f)
            }
            if (hit == null) {
                deselectAll()
                return
            }
            _uiState.update {
                it.copy(
                    selectedObjectIds = setOf(hit.id),
                    activeOuterClipBoundsMm = null,
                    autoInnerSelectionEnabled = true
                )
            }
            refreshAutoInnerSelection(clearClip = true, announceStatus = true)
            return
        }

        val matchingIds = LinkedHashSet<String>()
        for (obj in doc.objects) {
            if (!obj.visible || obj.cachedStitches.isEmpty()) continue
            val b = StitchEngine.boundsOfObject(obj)
            val overlaps = b.left <= rect.right && b.right >= rect.left &&
                b.top <= rect.bottom && b.bottom >= rect.top
            if (!overlaps) continue
            val hasStitchInside = obj.cachedStitches.any { st ->
                st.kind == StitchKind.NORMAL &&
                    st.x >= rect.left && st.x <= rect.right &&
                    st.y >= rect.top && st.y <= rect.bottom
            }
            if (hasStitchInside) {
                matchingIds.add(obj.id)
            }
        }

        if (matchingIds.isEmpty()) {
            autoInnerJob?.cancel()
            _uiState.update {
                it.copy(
                    selectedObjectIds = emptySet(),
                    activeOuterClipBoundsMm = null,
                    activeInnerSelection = null,
                    statusMessage = if (ar) "لا توجد غرز داخل إطار الهيكل المحدد" else "No stitches inside outer structure box"
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                selectedObjectIds = matchingIds,
                activeOuterClipBoundsMm = rect,
                autoInnerSelectionEnabled = true
            )
        }
        refreshAutoInnerSelection(outerClipOverride = rect, announceStatus = true)
    }

    fun selectWholeStructureAutoInner() {
        val state = _uiState.value
        val doc = state.activeDoc
        val ar = state.arabicUi
        val visibleIds = doc.objects.filter { it.visible && it.cachedStitches.isNotEmpty() }.map { it.id }.toSet()
        if (visibleIds.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "لا توجد غرز في التصميم" else "No visible stitches in design")
            }
            return
        }
        _uiState.update {
            it.copy(
                activeTool = ToolMode.SELECT_STRUCTURE,
                selectedObjectIds = visibleIds,
                activeOuterClipBoundsMm = null,
                autoInnerSelectionEnabled = true
            )
        }
        refreshAutoInnerSelection(clearClip = true, announceStatus = true)
    }

    fun toggleAutoInnerSelection(enabled: Boolean? = null) {
        val current = _uiState.value
        val next = enabled ?: !current.autoInnerSelectionEnabled
        _uiState.update {
            it.copy(
                autoInnerSelectionEnabled = next,
                activeInnerSelection = if (!next) null else it.activeInnerSelection,
                activeOuterClipBoundsMm = if (!next) null else it.activeOuterClipBoundsMm,
                statusMessage = if (current.arabicUi) {
                    if (next) "تحديد داخلي تلقائي: مفعّل" else "تم إيقاف التحديد الداخلي التلقائي"
                } else {
                    if (next) "Auto Inner Selection: ON" else "Auto Inner Selection: OFF"
                }
            )
        }
        if (next && _uiState.value.selectedObjectIds.isNotEmpty()) {
            refreshAutoInnerSelection(announceStatus = true)
        } else if (!next) {
            autoInnerJob?.cancel()
        }
    }

    fun setAutoInnerInsetMm(insetMm: Float?) {
        val clamped = insetMm?.coerceIn(0.5f, 40f)
        _uiState.update {
            it.copy(
                autoInnerInsetMm = clamped,
                autoInnerSelectionEnabled = true
            )
        }
        if (_uiState.value.selectedObjectIds.isEmpty()) {
            val allIds = _uiState.value.activeDoc.objects.filter { it.visible }.map { it.id }.toSet()
            if (allIds.isNotEmpty()) {
                _uiState.update { it.copy(selectedObjectIds = allIds) }
            }
        }
        refreshAutoInnerSelection(announceStatus = false)
    }

    fun dismissInnerSelection() {
        autoInnerJob?.cancel()
        _uiState.update {
            it.copy(
                activeInnerSelection = null,
                activeOuterClipBoundsMm = null,
                manualContourPoints = emptyList()
            )
        }
    }

    // --- Manual Contour Selection ("تحديد كونتور يدوي بإيدي مثل ويلكم") ---
    fun addManualContourPoint(pt: PointMm) {
        _uiState.update { st ->
            st.copy(
                activeInnerSelection = null,
                manualContourPoints = st.manualContourPoints + pt
            )
        }
    }

    fun undoManualContourPoint() {
        _uiState.update { st ->
            if (st.manualContourPoints.isEmpty()) st
            else st.copy(manualContourPoints = st.manualContourPoints.dropLast(1))
        }
    }

    fun clearManualContourDraft() {
        _uiState.update { st ->
            st.copy(
                manualContourPoints = emptyList(),
                activeInnerSelection = null
            )
        }
    }

    fun startNewManualContour() {
        autoInnerJob?.cancel()
        _uiState.update { st ->
            st.copy(
                activeTool = ToolMode.MANUAL_CONTOUR,
                activeInnerSelection = null,
                activeOuterClipBoundsMm = null,
                manualContourPoints = emptyList(),
                statusMessage = if (st.arabicUi) {
                    "ارسم الكونتور بإصبعك حول الشكل أو اضغط نقاطاً ثم تطبيق"
                } else {
                    "Trace contour with your finger or tap polygon points"
                }
            )
        }
    }

    fun finishManualContourSelection(
        pointsOverride: List<PointMm>? = null,
        smoothFreehand: Boolean = false
    ) {
        val state = _uiState.value
        val rawPoints = pointsOverride ?: state.manualContourPoints
        val ar = state.arabicUi
        if (rawPoints.size < 3) {
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) "ارسم 3 نقاط على الأقل أو مرّر إصبعك حول الجزء" else "Draw at least 3 contour points"
                )
            }
            return
        }

        val doc = state.activeDoc
        val totalVisibleStitches = doc.objects.filter { it.visible }.sumOf { it.cachedStitches.size }
        autoInnerJob?.cancel()

        val applyResult: (com.example.selection.DesignAutoInnerSelection?) -> Unit = { res ->
            if (res == null) {
                _uiState.update {
                    it.copy(
                        manualContourPoints = emptyList(),
                        statusMessage = if (ar) "المسار صغير جداً — ارسم كونتور أوسع" else "Contour too small — trace a larger area"
                    )
                }
            } else {
                val matchedIds = res.objectSelections.map { s -> s.objectId }.toSet()
                _uiState.update {
                    it.copy(
                        selectedObjectIds = matchedIds,
                        activeOuterClipBoundsMm = null,
                        activeInnerSelection = res,
                        manualContourPoints = emptyList(),
                        statusMessage = if (ar) {
                            "كونتور يدوي: تم تحديد ${res.selectedStitchCount} غرزة بدقة"
                        } else {
                            "Manual Contour: ${res.selectedStitchCount} stitches selected"
                        }
                    )
                }
            }
        }

        if (totalVisibleStitches <= 25_000) {
            val res = WilcomStudioAutoInnerEngine.applyManualContourForObjects(
                objects = doc.objects,
                rawContourMm = rawPoints,
                selectedObjectIds = emptySet(),
                smoothFreehand = smoothFreehand
            )
            applyResult(res)
        } else {
            autoInnerJob = viewModelScope.launch(Dispatchers.Default) {
                val res = WilcomStudioAutoInnerEngine.applyManualContourForObjects(
                    objects = doc.objects,
                    rawContourMm = rawPoints,
                    selectedObjectIds = emptySet(),
                    smoothFreehand = smoothFreehand
                )
                withContext(Dispatchers.Main) {
                    applyResult(res)
                }
            }
        }
    }

    fun convertManualContourToTatamiFill() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val inner = state.activeInnerSelection ?: return
        val contour = inner.innerContoursMm.firstOrNull() ?: inner.innerPathMm
        val openPoly = if (contour.size > 1 && contour.first() == contour.last()) contour.dropLast(1) else contour
        if (openPoly.size < 3) return
        val ar = state.arabicUi
        val fabric = ThreadCatalog.fabricById(state.activeDoc.fabricId)
        val newObj = StitchEngine.regenerate(
            EmbroideryObject(
                id = UUID.randomUUID().toString(),
                name = if (ar) "تعبئة كونتور يدوي" else "Manual Contour Fill",
                toolLabel = if (ar) "كونتور يدوي" else "Manual Contour",
                colorIndex = state.activeColorIndex,
                geometry = ObjectGeometry.ClosedShape(openPoly),
                params = StitchParams(
                    stitchType = StitchType.CHENILLE_MOSS,
                    stitchSpacingMm = fabric.defaultSpacingMm.coerceAtLeast(0.95f),
                    stitchLengthMm = 2.4f,
                    pullCompMm = fabric.pullCompMm,
                    underlay1 = fabric.underlay1,
                    underlay2 = fabric.underlay2,
                    tieInOut = true
                ),
                trimBeforeEntry = true
            )
        )
        updateActiveDoc { cur -> cur.copy(objects = cur.objects + newObj) }
        _uiState.update {
            it.copy(
                activeTool = ToolMode.SELECT,
                selectedObjectIds = setOf(newObj.id),
                activeInnerSelection = null,
                activeOuterClipBoundsMm = null,
                statusMessage = if (ar) {
                    "تم تحويل الكونتور اليدوي إلى تعبئة موس شنيط (${newObj.stitchCount} غرزة)"
                } else {
                    "Converted manual contour to Chenille Moss fill (${newObj.stitchCount} st)"
                }
            )
        }
    }

    fun isolateInnerSelectionAsPart(asExtractedOutline: Boolean = false) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val inner = state.activeInnerSelection ?: return
        val doc = state.activeDoc
        val ar = state.arabicUi
        val targetIds = if (state.selectedObjectIds.isEmpty()) {
            doc.objects.filter { it.visible }.map { it.id }.toSet()
        } else {
            state.selectedObjectIds
        }
        val innerRect = inner.innerBoundsMm
        val manualContour = if (inner.isManualContour) {
            inner.innerContoursMm.firstOrNull() ?: inner.innerPathMm
        } else {
            null
        }
        val openManualPoly = manualContour?.let {
            if (it.size > 1 && it.first() == it.last()) it.dropLast(1) else it
        }

        fun computeIsolated(): Pair<List<EmbroideryObject>, LinkedHashSet<String>> {
            var partCounter = doc.objects.size + 1
            var extractNum = doc.objects.count { it.groupId == "extracted_outline" } + 1
            val newObjects = ArrayList<EmbroideryObject>(doc.objects.size + 4)
            val isolatedIds = LinkedHashSet<String>()

            for (obj in doc.objects) {
                if (!obj.visible || obj.locked || obj.id !in targetIds || obj.cachedStitches.isEmpty()) {
                    newObjects.add(obj)
                    continue
                }
                val normalStitches = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
                val allInside = if (openManualPoly != null && openManualPoly.size >= 3) {
                    normalStitches.isNotEmpty() && normalStitches.all { st ->
                        WilcomStudioAutoInnerEngine.isPointInPolygon(st.x, st.y, openManualPoly)
                    }
                } else {
                    normalStitches.isNotEmpty() && normalStitches.all { st ->
                        st.x in innerRect.left..innerRect.right && st.y in innerRect.top..innerRect.bottom
                    }
                }
                if (allInside) {
                    val prepared = if (asExtractedOutline) {
                        obj.copy(
                            name = if (ar) "تحديد منزوع ${extractNum++}" else "Extracted Outline ${extractNum++}",
                            groupId = "extracted_outline",
                            trimBeforeEntry = false
                        )
                    } else obj
                    newObjects.add(prepared)
                    isolatedIds.add(prepared.id)
                    continue
                }

                val partName = if (asExtractedOutline) {
                    if (ar) "تحديد منزوع ${extractNum++}" else "Extracted Outline ${extractNum++}"
                } else if (ar) {
                    if (inner.isManualContour) "كونتور يدوي ${partCounter++}" else "تحديد داخلي ${partCounter++}"
                } else {
                    if (inner.isManualContour) "Contour Part ${partCounter++}" else "Inner Part ${partCounter++}"
                }
                val extracted = if (openManualPoly != null && openManualPoly.size >= 3) {
                    StitchEngine.extractPartInContour(obj, openManualPoly, partName)
                } else {
                    StitchEngine.extractPartInRect(obj, innerRect, partName)
                }
                if (extracted != null) {
                    newObjects.addAll(extracted.remainingObjects)
                    val partObj = if (asExtractedOutline) {
                        extracted.isolatedPart.copy(groupId = "extracted_outline", trimBeforeEntry = false)
                    } else extracted.isolatedPart
                    newObjects.add(partObj)
                    isolatedIds.add(partObj.id)
                } else {
                    newObjects.add(obj)
                }
            }
            return newObjects to isolatedIds
        }

        fun applyIsolated(newObjects: List<EmbroideryObject>, isolatedIds: LinkedHashSet<String>) {
            if (isolatedIds.isEmpty()) {
                _uiState.update {
                    it.copy(statusMessage = if (ar) "تعذر فصل الغرز الداخلية" else "Could not isolate inner stitches")
                }
                return
            }
            updateActiveDoc { cur -> cur.copy(objects = newObjects) }
            val isolatedCount = newObjects.filter { it.id in isolatedIds }.sumOf { it.stitchCount }
            _uiState.update {
                it.copy(
                    activeTool = if (asExtractedOutline || inner.isManualContour) ToolMode.SELECT else it.activeTool,
                    selectedObjectIds = isolatedIds,
                    activeOuterClipBoundsMm = null,
                    activeInnerSelection = null,
                    view = if (asExtractedOutline) it.view.copy(showStartEndMarkers = true) else it.view,
                    dockers = if (asExtractedOutline) it.dockers.copy(colorObjectList = true) else it.dockers,
                    statusMessage = if (asExtractedOutline) {
                        if (ar) "تم نزع التحديد وعزله كعنصر مستقل في قائمة الكائنات ($isolatedCount غرزة)"
                        else "Isolated outline into Color-Object List ($isolatedCount st)"
                    } else if (ar) {
                        "تم فصل الجزء المحدد ($isolatedCount غرزة) — جاهز للتحريك والتعديل"
                    } else {
                        "Isolated selected contour ($isolatedCount st) — ready to move/edit"
                    }
                )
            }
        }

        val totalStitches = computeVisibleStitchCount(doc)
        if (totalStitches <= 25_000) {
            val (newObjects, isolatedIds) = computeIsolated()
            applyIsolated(newObjects, isolatedIds)
        } else {
            isolatePartJob?.cancel()
            isolatePartJob = viewModelScope.launch(Dispatchers.Default) {
                val (newObjects, isolatedIds) = computeIsolated()
                withContext(Dispatchers.Main) {
                    if (_uiState.value.activeDoc.id == doc.id && !_uiState.value.editLocked) {
                        applyIsolated(newObjects, isolatedIds)
                    }
                }
            }
        }
    }

    fun deleteInnerSelectedStitches() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val inner = state.activeInnerSelection ?: return
        val doc = state.activeDoc
        val ar = state.arabicUi
        val targetIds = if (state.selectedObjectIds.isEmpty()) {
            doc.objects.filter { it.visible }.map { it.id }.toSet()
        } else {
            state.selectedObjectIds
        }
        val innerRect = inner.innerBoundsMm
        val manualContour = if (inner.isManualContour) {
            inner.innerContoursMm.firstOrNull() ?: inner.innerPathMm
        } else {
            null
        }
        val openManualPoly = manualContour?.let {
            if (it.size > 1 && it.first() == it.last()) it.dropLast(1) else it
        }
        val newObjects = ArrayList<EmbroideryObject>(doc.objects.size)
        var removedCount = 0

        for (obj in doc.objects) {
            if (!obj.visible || obj.locked || obj.id !in targetIds || obj.cachedStitches.isEmpty()) {
                newObjects.add(obj)
                continue
            }
            val normalStitches = obj.cachedStitches.filter { it.kind == StitchKind.NORMAL }
            val allInside = if (openManualPoly != null && openManualPoly.size >= 3) {
                normalStitches.isNotEmpty() && normalStitches.all { st ->
                    WilcomStudioAutoInnerEngine.isPointInPolygon(st.x, st.y, openManualPoly)
                }
            } else {
                normalStitches.isNotEmpty() && normalStitches.all { st ->
                    st.x in innerRect.left..innerRect.right && st.y in innerRect.top..innerRect.bottom
                }
            }
            if (allInside) {
                removedCount += obj.stitchCount
                continue
            }

            val extracted = if (openManualPoly != null && openManualPoly.size >= 3) {
                StitchEngine.extractPartInContour(obj, openManualPoly, "RemovedContour")
            } else {
                StitchEngine.extractPartInRect(obj, innerRect, "RemovedInner")
            }
            if (extracted != null) {
                removedCount += extracted.isolatedPart.stitchCount
                newObjects.addAll(extracted.remainingObjects)
            } else {
                newObjects.add(obj)
            }
        }

        if (removedCount == 0) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "لا توجد غرز قابلة للحذف داخل التحديد" else "No editable stitches inside contour")
            }
            return
        }

        updateActiveDoc { cur -> cur.copy(objects = newObjects) }
        _uiState.update {
            it.copy(
                selectedObjectIds = emptySet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = null,
                statusMessage = if (ar) {
                    "تم حذف $removedCount غرزة داخل الكونتور"
                } else {
                    "Deleted $removedCount stitches inside contour"
                }
            )
        }
    }

    fun toggleContourConnectWithoutTrim() {
        _uiState.update { st ->
            val next = !st.contourConnectWithoutTrim
            val ar = st.arabicUi
            st.copy(
                contourConnectWithoutTrim = next,
                statusMessage = if (ar) {
                    if (next) "توصيل الكونتور بالرسمة بدون مقص: مفعّل"
                    else "قص خيط تلقائي بين لون الكونتور وبداية الرسمة: مفعّل"
                } else {
                    if (next) "Connect contour to design without trim: ON"
                    else "Trim on color switch after contour: ON"
                }
            )
        }
    }

    fun applyTopChenilleChainContourStart(
        pointsOverride: List<PointMm>? = null,
        connectWithoutTrim: Boolean = _uiState.value.contourConnectWithoutTrim,
        stripExcessTrims: Boolean = true
    ) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val doc = state.activeDoc
        val ar = state.arabicUi

        val candidateLoops: List<List<PointMm>> = when {
            pointsOverride != null && pointsOverride.size >= 3 -> listOf(pointsOverride)
            state.manualContourPoints.size >= 3 -> listOf(state.manualContourPoints)
            state.activeInnerSelection != null -> {
                val inner = state.activeInnerSelection
                if (inner.isManualContour) {
                    listOf(inner.innerContoursMm.firstOrNull() ?: inner.innerPathMm)
                } else {
                    WilcomStudioAutoInnerEngine.extractOuterBoundaryLoops(
                        inner.innerContoursMm.ifEmpty { listOf(inner.innerPathMm) }
                    )
                }
            }
            else -> {
                val targetIds = if (state.selectedObjectIds.isNotEmpty()) state.selectedObjectIds else emptySet()
                val auto = WilcomStudioAutoInnerEngine.applyAutoInnerForObjects(
                    objects = doc.objects,
                    selectedObjectIds = targetIds,
                    customInsetMm = null,
                    outerClipBoundsMm = state.activeOuterClipBoundsMm
                )
                if (auto != null) {
                    WilcomStudioAutoInnerEngine.extractOuterBoundaryLoops(
                        auto.innerContoursMm.ifEmpty { listOf(auto.innerPathMm) }
                    )
                } else emptyList()
            }
        }

        if (candidateLoops.isEmpty()) {
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) {
                        "ارسم كونتور حول الرسمة أو حدد التصميم أولاً لتشغيل غرز السلسلة"
                    } else {
                        "Draw a contour around the design or select shapes first"
                    }
                )
            }
            return
        }

        fun applyResult(res: StitchEngine.ChenilleContourStartResult?) {
            if (res == null) {
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) "مسار الكونتور صغير جداً — ارسم محيطاً أوسع" else "Contour too small for Chenille Chain"
                    )
                }
                return
            }
            updateActiveDoc { res.doc }
            _uiState.update {
                it.copy(
                    activeTool = ToolMode.SELECT,
                    selectedObjectIds = res.chainObjectIds.toSet(),
                    activeInnerSelection = null,
                    activeOuterClipBoundsMm = null,
                    manualContourPoints = emptyList(),
                    view = it.view.copy(showStartEndMarkers = true),
                    statusMessage = if (ar) {
                        val trimMsg = if (connectWithoutTrim) "بدون مقص" else "مع قص عند اللون"
                        "بدء شنيط سلسلة 3مم من فوق (${res.chainStitchCount} غرزة) بلون مستقل • $trimMsg • إزالة ${res.removedTrimsCount} مقص"
                    } else {
                        "Top 3mm Chenille Chain Start (${res.chainStitchCount} st, independent color) • Removed ${res.removedTrimsCount} trims"
                    }
                )
            }
        }

        val visibleStitches = computeVisibleStitchCount(doc)
        if (visibleStitches <= 15_000) {
            val res = StitchEngine.applyTopChenilleChainContourStart(
                doc = doc,
                contourLoops = candidateLoops,
                chainStepMm = 3.0f,
                connectWithoutTrim = connectWithoutTrim,
                stripExcessTrimsInDesign = stripExcessTrims,
                arabicUi = ar
            )
            applyResult(res)
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val res = StitchEngine.applyTopChenilleChainContourStart(
                    doc = doc,
                    contourLoops = candidateLoops,
                    chainStepMm = 3.0f,
                    connectWithoutTrim = connectWithoutTrim,
                    stripExcessTrimsInDesign = stripExcessTrims,
                    arabicUi = ar
                )
                withContext(Dispatchers.Main) {
                    applyResult(res)
                }
            }
        }
    }

    fun removeAllExcessTrimsAndConnect() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val doc = state.activeDoc
        val ar = state.arabicUi
        if (doc.objects.isEmpty()) return

        fun applyCleanup(stats: StitchEngine.TrimCleanupStats) {
            updateActiveDoc { stats.doc }
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) {
                        "تم إلغاء ${stats.removedTrimsCount} مقص زائد وتوصيل الرسمة طبيعياً (${stats.bridgesAddedCount} وصلة)"
                    } else {
                        "Removed ${stats.removedTrimsCount} excess trims & connected naturally (${stats.bridgesAddedCount} bridges)"
                    }
                )
            }
        }

        val visibleStitches = computeVisibleStitchCount(doc)
        if (visibleStitches <= 15_000) {
            applyCleanup(
                StitchEngine.removeAllExcessTrimsAndConnect(
                    doc = doc,
                    connectWithoutColorTrim = state.contourConnectWithoutTrim,
                    bridgeSameColorGaps = true,
                    arabicUi = ar
                )
            )
        } else {
            viewModelScope.launch(Dispatchers.Default) {
                val stats = StitchEngine.removeAllExcessTrimsAndConnect(
                    doc = doc,
                    connectWithoutColorTrim = state.contourConnectWithoutTrim,
                    bridgeSameColorGaps = true,
                    arabicUi = ar
                )
                withContext(Dispatchers.Main) {
                    applyCleanup(stats)
                }
            }
        }
    }

    fun convertInnerContourToBorder(asSatinBorder: Boolean = false) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val inner = state.activeInnerSelection ?: return
        val rawLoops = if (inner.isManualContour) {
            listOf(inner.innerContoursMm.firstOrNull() ?: inner.innerPathMm)
        } else {
            WilcomStudioAutoInnerEngine.extractOuterBoundaryLoops(
                inner.innerContoursMm.ifEmpty { listOf(inner.innerPathMm) }
            )
        }
        if (rawLoops.isEmpty()) return
        val ar = state.arabicUi
        val colorIdx = state.activeColorIndex
        val newBorders = rawLoops.mapIndexedNotNull { idx, rawLoop ->
            val topRotated = StitchEngine.rotateContourToTopStart(rawLoop)
            if (topRotated.size < 3) return@mapIndexedNotNull null
            val openClosed = topRotated + topRotated.first()
            val params = if (asSatinBorder) {
                StitchParams(
                    stitchType = StitchType.CHENILLE_MOSS,
                    borderWidthMm = 2.8f,
                    stitchSpacingMm = 1.0f,
                    tieInOut = false
                )
            } else {
                StitchParams(
                    stitchType = StitchType.CHENILLE_CHAIN,
                    stitchLengthMm = 2.4f,
                    borderWidthMm = 1.9f,
                    tieInOut = false
                )
            }
            StitchEngine.regenerate(
                EmbroideryObject(
                    id = UUID.randomUUID().toString(),
                    name = if (ar) {
                        if (asSatinBorder) "برواز موس كونتور ${idx + 1}" else "برواز سلسلة كونتور ${idx + 1}"
                    } else {
                        if (asSatinBorder) "Moss Contour ${idx + 1}" else "Chain Contour ${idx + 1}"
                    },
                    toolLabel = if (asSatinBorder) "Moss Contour" else "Chain Contour",
                    colorIndex = colorIdx,
                    geometry = ObjectGeometry.OpenShape(openClosed),
                    params = params,
                    trimBeforeEntry = false
                )
            )
        }
        if (newBorders.isEmpty()) return
        updateActiveDoc { cur -> cur.copy(objects = newBorders + cur.objects) }
        val borderStitches = newBorders.sumOf { it.stitchCount }
        _uiState.update {
            it.copy(
                activeTool = ToolMode.SELECT,
                selectedObjectIds = newBorders.map { b -> b.id }.toSet(),
                activeOuterClipBoundsMm = null,
                activeInnerSelection = if (inner.isManualContour) null else it.activeInnerSelection,
                statusMessage = if (ar) {
                    "تم تحويل الكونتور إلى برواز يبدأ من فوق بدون مقص ($borderStitches غرزة)"
                } else {
                    "Converted contour to top-start border without trims ($borderStitches st)"
                }
            )
        }
        if (!inner.isManualContour) {
            refreshAutoInnerSelection(clearClip = true)
        }
    }

    private fun refreshAutoInnerSelection(
        outerClipOverride: RectMm? = null,
        clearClip: Boolean = false,
        announceStatus: Boolean = false
    ) {
        autoInnerJob?.cancel()
        val state = _uiState.value
        val forceForStructureTool = state.activeTool == ToolMode.SELECT_STRUCTURE
        if (!state.autoInnerSelectionEnabled && !forceForStructureTool) {
            _uiState.update { it.copy(activeInnerSelection = null) }
            return
        }
        val selIds = state.selectedObjectIds
        if (selIds.isEmpty()) {
            _uiState.update { it.copy(activeInnerSelection = null, activeOuterClipBoundsMm = null) }
            return
        }
        val clip = if (clearClip) null else (outerClipOverride ?: state.activeOuterClipBoundsMm)
        val docObjects = state.activeDoc.objects
        val customInset = state.autoInnerInsetMm
        val ar = state.arabicUi

        var totalCandidateStitches = 0
        for (o in docObjects) {
            if (o.visible && o.id in selIds) {
                totalCandidateStitches += o.cachedStitches.size
            }
        }

        val buildMessage: (com.example.selection.DesignAutoInnerSelection) -> String = { res ->
            if (ar) {
                if (res.customInsetMm == null) {
                    "محيط تلقائي حول الرسمة (${res.innerContoursMm.size} مسار • ${res.selectedStitchCount} غرزة)"
                } else {
                    "تحديد داخلي -${LocaleNumberUtils.formatDecimal(res.insetMm, 1)} مم • ${res.selectedStitchCount} غرزة"
                }
            } else {
                if (res.customInsetMm == null) {
                    "Auto Silhouette Contour (${res.innerContoursMm.size} paths • ${res.selectedStitchCount} st)"
                } else {
                    "Auto Inner -${LocaleNumberUtils.formatDecimal(res.insetMm, 1)} mm • ${res.selectedStitchCount} st"
                }
            }
        }

        if (totalCandidateStitches <= 25_000) {
            val result = WilcomStudioAutoInnerEngine.applyAutoInnerForObjects(
                objects = docObjects,
                selectedObjectIds = selIds,
                customInsetMm = customInset,
                outerClipBoundsMm = clip
            )
            _uiState.update { st ->
                st.copy(
                    activeInnerSelection = result,
                    statusMessage = if (announceStatus && result != null) buildMessage(result) else st.statusMessage
                )
            }
        } else {
            autoInnerJob = viewModelScope.launch(Dispatchers.Default) {
                val result = WilcomStudioAutoInnerEngine.applyAutoInnerForObjects(
                    objects = docObjects,
                    selectedObjectIds = selIds,
                    customInsetMm = customInset,
                    outerClipBoundsMm = clip
                )
                withContext(Dispatchers.Main) {
                    _uiState.update { st ->
                        if (st.selectedObjectIds != selIds) st
                        else st.copy(
                            activeInnerSelection = result,
                            statusMessage = if (announceStatus && result != null) buildMessage(result) else st.statusMessage
                        )
                    }
                }
            }
        }
    }

    fun extractOutlineAtCanvasPoint(pointMm: PointMm) {
        if (!guardEditUnlocked()) return
        if (_uiState.value.slowRedraw.active) {
            playbackJob?.cancel()
            _uiState.update {
                it.copy(slowRedraw = SlowRedrawState(active = false, isPlaying = false, currentStitchIndex = 0))
            }
        }
        val state = _uiState.value
        val doc = state.activeDoc
        val ar = state.arabicUi
        val currentScale = (lastBasePxPerMm * state.zoom).coerceAtLeast(0.5f)
        val hitTolerance = (18f / currentScale).coerceIn(6.5f, 14f)

        fun applyExtraction(res: StitchEngine.OutlineExtractionResult?) {
            if (res == null) {
                _uiState.update {
                    it.copy(
                        statusMessage = if (ar) {
                            "اضغط مباشرة على التحديد أو البرواز داخل الرسمة لنزعه"
                        } else {
                            "Tap directly on an outline or border stitch to extract it"
                        }
                    )
                }
                return
            }
            updateActiveDoc { res.doc }
            _uiState.update {
                it.copy(
                    activeTool = ToolMode.SELECT,
                    selectedObjectIds = setOf(res.extractedObject.id),
                    activeOuterClipBoundsMm = null,
                    activeInnerSelection = null,
                    manualContourPoints = emptyList(),
                    view = it.view.copy(showStartEndMarkers = true),
                    dockers = it.dockers.copy(colorObjectList = true),
                    statusMessage = if (ar) {
                        "تم نزع التحديد وعزله (${res.extractedStitchesCount} غرزة) — يمكنك عكس البداية أو نقله أو حذفه"
                    } else {
                        "Extracted outline (${res.extractedStitchesCount} st) — ready to reverse path, reorder, or delete"
                    }
                )
            }
        }

        val totalStitches = computeVisibleStitchCount(doc)
        if (totalStitches <= 2_000) {
            applyExtraction(
                StitchEngine.extractOutlineAtPoint(
                    doc = doc,
                    pointMm = pointMm,
                    maxToleranceMm = hitTolerance,
                    arabicUi = ar
                )
            )
        } else {
            extractOutlineJob?.cancel()
            extractOutlineJob = viewModelScope.launch(Dispatchers.Default) {
                val res = StitchEngine.extractOutlineAtPoint(
                    doc = doc,
                    pointMm = pointMm,
                    maxToleranceMm = hitTolerance,
                    arabicUi = ar
                )
                withContext(Dispatchers.Main) {
                    if (_uiState.value.activeDoc.id == doc.id && !_uiState.value.editLocked) {
                        applyExtraction(res)
                    }
                }
            }
        }
    }

    fun isolateManualSelectionAsExtractedOutline() {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        if (state.activeInnerSelection != null) {
            isolateInnerSelectionAsPart(asExtractedOutline = true)
            return
        }

        val selIds = state.selectedObjectIds
        if (selIds.isEmpty()) {
            selectTool(ToolMode.EXTRACT_OUTLINE)
            _uiState.update {
                it.copy(
                    statusMessage = if (ar) {
                        "اضغط على التحديد الموجود بالرسمة لنزعه وعزله"
                    } else {
                        "Tap an outline in the design to extract and isolate it"
                    }
                )
            }
            return
        }

        var nextNum = state.activeDoc.objects.count { it.groupId == "extracted_outline" } + 1
        updateActiveDoc { doc ->
            doc.copy(
                objects = doc.objects.map { obj ->
                    if (obj.id in selIds && !obj.locked) {
                        val newName = if (obj.groupId == "extracted_outline") obj.name
                        else if (ar) "تحديد منزوع ${nextNum++}" else "Extracted Outline ${nextNum++}"
                        obj.copy(
                            name = newName,
                            groupId = "extracted_outline",
                            trimBeforeEntry = false
                        )
                    } else obj
                }
            )
        }
        _uiState.update {
            it.copy(
                activeTool = ToolMode.SELECT,
                view = it.view.copy(showStartEndMarkers = true),
                dockers = it.dockers.copy(colorObjectList = true),
                statusMessage = if (ar) {
                    "تم عزل التحديد كعنصر مستقل — جاهز لعكس المسار أو نقله أو حذفه"
                } else {
                    "Isolated outline in Object List — ready to reverse, reorder, or delete"
                }
            )
        }
    }

    fun reverseSelectedPath(objectId: String? = null) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val targetIds = if (objectId != null) setOf(objectId) else state.selectedObjectIds
        if (targetIds.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "حدد التحديد أو الكائن أولاً لعكس مساره" else "Select an object first to reverse path")
            }
            return
        }
        var reversedCount = 0
        updateActiveDoc { doc ->
            val firstVisibleId = doc.objects.firstOrNull { it.visible && it.cachedStitches.isNotEmpty() }?.id
            StitchEngine.syncStartEndAnchors(
                doc.copy(
                    objects = doc.objects.map { obj ->
                        if (obj.id in targetIds && !obj.locked) {
                            reversedCount++
                            StitchEngine.reverseObjectStitchDirection(obj)
                        } else obj
                    },
                    leadInJumpOffsetMm = if (firstVisibleId != null && firstVisibleId in targetIds) {
                        null
                    } else doc.leadInJumpOffsetMm
                )
            )
        }
        _uiState.update {
            it.copy(
                selectedObjectIds = targetIds,
                view = it.view.copy(showStartEndMarkers = true),
                statusMessage = if (ar) {
                    if (reversedCount > 0) "تم عكس مسار البداية والنهاية بدون مقصات"
                    else "العنصر مقفول — فك القفل أولاً"
                } else {
                    if (reversedCount > 0) "Reversed start/end stitch path (no trims added)"
                    else "Object is locked — unlock first"
                }
            )
        }
    }

    fun setSelectedOutlineStartSide(fromTop: Boolean, objectId: String? = null) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val targetIds = if (objectId != null) setOf(objectId) else state.selectedObjectIds
        if (targetIds.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "حدد التحديد المنزوع أولاً" else "Select an outline first")
            }
            return
        }
        var updatedCount = 0
        updateActiveDoc { doc ->
            val firstVisibleId = doc.objects.firstOrNull { it.visible && it.cachedStitches.isNotEmpty() }?.id
            StitchEngine.syncStartEndAnchors(
                doc.copy(
                    objects = doc.objects.map { obj ->
                        if (obj.id in targetIds && !obj.locked) {
                            updatedCount++
                            StitchEngine.setOutlineStartFromTopOrBottom(obj, fromTop)
                        } else obj
                    },
                    leadInJumpOffsetMm = if (firstVisibleId != null && firstVisibleId in targetIds) {
                        null
                    } else doc.leadInJumpOffsetMm
                )
            )
        }
        _uiState.update {
            it.copy(
                selectedObjectIds = targetIds,
                view = it.view.copy(showStartEndMarkers = true),
                statusMessage = if (updatedCount == 0) {
                    if (ar) "العنصر مقفول — فك القفل أولاً" else "Object is locked — unlock first"
                } else if (fromTop) {
                    if (ar) "تم تحديد بداية مسار التحديد من الأعلى بدون مقصات" else "Outline start set from Top (no trims)"
                } else {
                    if (ar) "تم تحديد بداية مسار التحديد من الأسفل بدون مقصات" else "Outline start set from Bottom (no trims)"
                }
            )
        }
    }

    fun moveObjectToDesignStart(objectId: String? = null) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val targetId = objectId ?: state.selectedObjectIds.firstOrNull()
        if (targetId == null) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "حدد الكائن أولاً لنقله لأول التصميم" else "Select an object first")
            }
            return
        }
        updateActiveDoc { doc -> StitchEngine.moveObjectToIndex(doc, targetId, 0) }
        _uiState.update {
            it.copy(
                selectedObjectIds = setOf(targetId),
                view = it.view.copy(showStartEndMarkers = true),
                statusMessage = if (ar) "تم نقل التحديد إلى أول التصميم (البداية)" else "Moved outline to start of design"
            )
        }
    }

    fun moveObjectToDesignEnd(objectId: String? = null) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val targetId = objectId ?: state.selectedObjectIds.firstOrNull()
        if (targetId == null) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "حدد الكائن أولاً لنقله لآخر التصميم" else "Select an object first")
            }
            return
        }
        updateActiveDoc { doc ->
            StitchEngine.moveObjectToIndex(doc, targetId, doc.objects.lastIndex)
        }
        _uiState.update {
            it.copy(
                selectedObjectIds = setOf(targetId),
                view = it.view.copy(showStartEndMarkers = true),
                statusMessage = if (ar) "تم نقل التحديد إلى آخر التصميم (النهاية)" else "Moved outline to end of design"
            )
        }
    }

    fun deleteObjectById(objectId: String) {
        if (!guardEditUnlocked()) return
        val state = _uiState.value
        val ar = state.arabicUi
        val target = state.activeDoc.objects.firstOrNull { it.id == objectId } ?: return
        if (target.locked) {
            _uiState.update {
                it.copy(statusMessage = if (ar) "العنصر مقفول — افتح القفل أولاً قبل الحذف" else "Object is locked — unlock before deleting")
            }
            return
        }
        updateActiveDoc { doc ->
            doc.copy(objects = doc.objects.filterNot { it.id == objectId })
        }
        _uiState.update {
            val remainingSelection = it.selectedObjectIds - objectId
            it.copy(
                selectedObjectIds = remainingSelection,
                activeInnerSelection = if (remainingSelection.isEmpty()) null else it.activeInnerSelection,
                statusMessage = if (ar) "تم حذف «${target.name}» من التصميم" else "Deleted \"${target.name}\""
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
