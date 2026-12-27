package top.ihomy.app.nativeclient.features.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import top.ihomy.app.nativeclient.core.design.parseComposeHexColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 脑图编辑器（移植 frontend/src/views/tools/MindMapEditor.vue 与 simple-mind-map 核心交互）。
 * 路由 /tools/mindmap/:id。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MindMapEditorScreen(
    id: Long,
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val prefs = remember { context.getSharedPreferences("ihomy_mindmap", Context.MODE_PRIVATE) }
    val focusRequester = remember { FocusRequester() }

    var darkEdit by remember {
        mutableStateOf(
            (prefs.getString("ihomy:mindmap:dark", null) ?: if (palette.isDark) "1" else "0") == "1",
        )
    }

    // ---------- 文档与画布状态 ----------
    var root by remember { mutableStateOf<MmNode?>(null) }
    var title by remember { mutableStateOf("") }
    var layoutType by remember { mutableStateOf(MmLayouts.LOGICAL) }
    var themeTemplate by remember { mutableStateOf("default") }
    var userThemeConfig by remember { mutableStateOf(JsonObject(emptyMap())) }
    var remoteUpdatedAt by remember { mutableStateOf("") }
    var saveState by remember { mutableStateOf("saved") }
    var saving by remember { mutableStateOf(false) }
    var savedAt by remember { mutableStateOf("") }
    var inited by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var activeUid by remember { mutableStateOf<String?>(null) }
    var treeVersion by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableStateOf(1f) }
    var panX by remember { mutableStateOf(0f) }
    var panY by remember { mutableStateOf(0f) }
    var viewW by remember { mutableIntStateOf(0) }
    var viewH by remember { mutableIntStateOf(0) }
    var pendingCenterUid by remember { mutableStateOf<String?>(null) }
    var centerTick by remember { mutableIntStateOf(0) }
    var fitOnOpen by remember { mutableStateOf(false) }
    var autoSnapAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var saveJob by remember { mutableStateOf<Job?>(null) }
    val undoStack = remember { ArrayDeque<String>() }
    val redoStack = remember { ArrayDeque<String>() }
    var clipboardJson by remember { mutableStateOf<String?>(null) }

    // ---------- 面板 / 弹窗状态 ----------
    var styleVisible by remember { mutableStateOf(false) }
    var styleColor by remember { mutableStateOf("") }
    var styleFontSize by remember { mutableStateOf("16") }
    var styleBold by remember { mutableStateOf(false) }
    var styleItalic by remember { mutableStateOf(false) }
    var styleUnderline by remember { mutableStateOf(false) }
    var styleFillColor by remember { mutableStateOf("") }
    var styleBorderColor by remember { mutableStateOf("") }
    var styleBorderWidth by remember { mutableStateOf("0") }
    var styleRadius by remember { mutableStateOf("5") }
    var styleDash by remember { mutableStateOf("none") }
    var styleLineColor by remember { mutableStateOf("") }

    var ctxVisible by remember { mutableStateOf(false) }
    var ctxPos by remember { mutableStateOf(Offset.Zero) }
    var ctxIsRoot by remember { mutableStateOf(false) }
    var ctxIconOpen by remember { mutableStateOf(false) }
    var noteBubbleUid by remember { mutableStateOf<String?>(null) }
    var noteBubblePos by remember { mutableStateOf(Offset.Zero) }
    var assocSourceUid by remember { mutableStateOf<String?>(null) }

    var renameVisible by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }

    var conflictVisible by remember { mutableStateOf(false) }
    var loadingRemote by remember { mutableStateOf(false) }

    var editUid by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var editBold by remember { mutableStateOf(false) }
    var editItalic by remember { mutableStateOf(false) }
    var editUnderline by remember { mutableStateOf(false) }
    var editStrike by remember { mutableStateOf(false) }
    var editColor by remember { mutableStateOf<String?>(null) }
    var editBgOn by remember { mutableStateOf(false) }
    var editBgHex by remember { mutableStateOf("#ffe58f") }

    var noteDialogVisible by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    var linkDialogVisible by remember { mutableStateOf(false) }
    var linkUrl by remember { mutableStateOf("") }
    var linkText by remember { mutableStateOf("") }
    var tagsDialogVisible by remember { mutableStateOf(false) }
    var tagsList by remember { mutableStateOf(listOf<String>()) }
    var tagsInput by remember { mutableStateOf("") }

    var colorPick by remember { mutableStateOf<MmColorPick?>(null) }

    var searchVisible by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchMatches by remember { mutableStateOf(listOf<String>()) }
    var searchIndex by remember { mutableIntStateOf(-1) }

    var historyVisible by remember { mutableStateOf(false) }
    var historyLoading by remember { mutableStateOf(false) }
    var historyCreating by remember { mutableStateOf(false) }
    var historyList by remember { mutableStateOf(listOf<MmSnapshotItem>()) }
    var rollbackTarget by remember { mutableStateOf<MmSnapshotItem?>(null) }
    var restoring by remember { mutableStateOf(false) }

    var pendingImportType by remember { mutableStateOf<String?>(null) }
    var pendingExportType by remember { mutableStateOf<String?>(null) }

    // ---------- 演示模式 ----------
    var demoActive by remember { mutableStateOf(false) }
    var demoSteps by remember { mutableStateOf(listOf<MmDemoStep>()) }
    var demoIndex by remember { mutableIntStateOf(0) }
    var demoSavedJson by remember { mutableStateOf("") }
    var demoSavedZoom by remember { mutableStateOf(1f) }
    var demoSavedPanX by remember { mutableStateOf(0f) }
    var demoSavedPanY by remember { mutableStateOf(0f) }
    var demoReveal by remember { mutableIntStateOf(0) }
    var demoUnderlineTotal by remember { mutableIntStateOf(0) }
    var demoHighlight by remember { mutableStateOf(Rect(0f, 0f, 0f, 0f)) }

    val effectiveTheme = remember(themeTemplate, userThemeConfig, darkEdit, palette.isWarm) {
        MmThemes.resolve(themeTemplate, userThemeConfig, darkEdit, palette.isWarm)
    }
    val laid = remember(root, treeVersion, layoutType, effectiveTheme, measurer, density) {
        val r = root
        if (r == null) null else computeMindMapLayout(r, layoutType, effectiveTheme, measurer, density)
    }
    val activeNode = activeUid?.let { uid -> root?.let { MmModel.findByUid(it, uid) } }

    // ---------- 通用工具函数 ----------
    fun pushUndo() {
        val r = root ?: return
        undoStack.addLast(MmModel.nodeToJson(r).toString())
        while (undoStack.size > 100) undoStack.removeFirst()
        redoStack.clear()
    }

    fun resetSearchState() {
        searchQuery = ""
        searchMatches = emptyList()
        searchIndex = -1
    }

    fun centerOn(uid: String?, resetZoom: Boolean = false) {
        if (uid == null) return
        if (resetZoom) zoom = 1f
        fitOnOpen = false
        pendingCenterUid = uid
        centerTick += 1
    }

    fun ensureVisible(r: MmNode, uid: String): Boolean {
        fun contains(n: MmNode, target: String): Boolean {
            if (n.uid == target) return true
            for (c in n.children) if (contains(c, target)) return true
            return false
        }
        if (r.uid == uid) return false
        var changed = false
        fun walk(n: MmNode) {
            for (c in n.children) {
                if (contains(c, uid)) {
                    if (!n.expand) {
                        n.setExpand(true)
                        changed = true
                    }
                    walk(c)
                    break
                }
            }
        }
        walk(r)
        return changed
    }

    // ---------- 保存 ----------
    val writes = remember(id) { MindMapSaveQueue() }
    val sessionGeneration = remember(id) { env.session.sessionGeneration }
    var leaving by remember { mutableStateOf(false) }
    var discardVisible by remember { mutableStateOf(false) }

    suspend fun performSave(force: Boolean = false): Boolean {
        if (!inited || demoActive || loadingRemote || conflictVisible) return false
        if (env.session.sessionGeneration != sessionGeneration) return false
        saveJob?.cancel()
        saveJob = null
        return try {
            val complete = writes.flush(force) { overwrite ->
                val r = checkNotNull(root)
                saving = true
                saveState = "saving"
                val exportTheme = MmThemes.resolve(themeTemplate, userThemeConfig, false, palette.isWarm)
                val exportLaid = computeMindMapLayout(r, layoutType, exportTheme, measurer, density)
                val thumb = mmBuildThumbDataUrl(exportLaid, layoutType, exportTheme, title.ifBlank { "mindmap" })
                val data = MmModel.encodeData(r, layoutType, themeTemplate, userThemeConfig)
                val payload = MmPayload(
                    title = title,
                    data = data,
                    thumbUrl = thumb,
                    baseUpdatedAt = if (overwrite || remoteUpdatedAt.isBlank()) null else remoteUpdatedAt,
                )
                if (sessionGeneration != env.session.sessionGeneration) throw CancellationException()
                val saved = env.api.put<MmDetail, MmPayload>("/mindmap/$id", payload)
                if (sessionGeneration != env.session.sessionGeneration) throw CancellationException()
                if (!saved.updatedAt.isNullOrBlank()) remoteUpdatedAt = saved.updatedAt
                savedAt = formatLocalClock(LocalDateTime.now())
                if (System.currentTimeMillis() - autoSnapAt >= 300_000L) {
                    autoSnapAt = System.currentTimeMillis()
                    scope.launch {
                        if (sessionGeneration == env.session.sessionGeneration) {
                            runCatching { env.api.post<Unit>("/mindmap/$id/snapshot", mapOf<String, String?>("source" to "AUTO")) }
                        }
                    }
                }
            }
            if (complete) saveState = "saved"
            complete
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            saveState = "failed"
            val conflict = (e is ApiError.Business && e.code == 409) || (e is ApiError.Http && e.status == 409)
            if (conflict) conflictVisible = true
            false
        } finally {
            saving = false
        }
    }

    fun scheduleSave(preserveSearch: Boolean = false) {
        if (!inited || demoActive) return
        if (!preserveSearch) resetSearchState()
        writes.edit()
        saveState = "dirty"
        if (saving) return
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1500)
            saveJob = null
            performSave()
        }
    }

    fun triggerSave(force: Boolean = false) {
        if (saving || demoActive) return
        scope.launch { performSave(force) }
    }

    fun requestBack() {
        if (leaving || loadingRemote || restoring || conflictVisible) return
        if (!writes.dirty && !saving) {
            onBack()
            return
        }
        leaving = true
        scope.launch {
            try {
                if (performSave()) onBack()
                else if (!conflictVisible && sessionGeneration == env.session.sessionGeneration) discardVisible = true
            } finally {
                leaving = false
            }
        }
    }

    // ---------- 远端记录应用 ----------
    fun applyRemoteRecord(record: MmDetail) {
        check(sessionGeneration == env.session.sessionGeneration && !saving)
        val raw = checkNotNull(record.data)
        val obj = Json.parseToJsonElement(raw) as JsonObject
        val rootEl = obj["root"] as JsonObject
        val newRoot = MmModel.parseNode(rootEl)
        if (record.title.isNotBlank()) title = record.title
        obj.primitiveString("layout")?.takeIf { MmLayouts.isValid(it) }?.let { l ->
            if (l != layoutType) layoutType = l
        }
        val themeObj = obj["theme"] as? JsonObject
        if (themeObj != null) {
            themeObj.primitiveString("template")?.takeIf { MmThemes.isValid(it) }?.let { themeTemplate = it }
            userThemeConfig = (themeObj["config"] as? JsonObject)?.let { JsonObject(it.toMap()) } ?: JsonObject(emptyMap())
        }
        saveJob?.cancel()
        writes.acceptRemote()
        saveState = "saved"
        undoStack.clear()
        redoStack.clear()
        root = newRoot
        activeUid = null
        treeVersion += 1
        remoteUpdatedAt = record.updatedAt ?: ""
    }

    fun loadRemoteVersion() {
        if (loadingRemote) return
        conflictVisible = false
        loadingRemote = true
        scope.launch {
            try {
                val before = writes.revision
                val fresh = env.api.get<MmDetail>("/mindmap/$id")
                if (before != writes.revision) return@launch
                applyRemoteRecord(fresh)
                showToolToast(context, "已加载家人的最新版本")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                saveState = "failed"
            } finally {
                loadingRemote = false
            }
        }
    }

    // ---------- 节点操作 ----------
    fun refresh() {
        treeVersion += 1
    }

    fun addChild() {
        val r = root ?: return
        val parent = activeUid?.let { MmModel.findByUid(r, it) } ?: r
        pushUndo()
        parent.setExpand(true)
        val child = MmNode(mapOf("text" to JsonPrimitive(if (parent.uid == r.uid) "二级节点" else "分支主题"), "expand" to JsonPrimitive(true)))
        parent.children.add(child)
        activeUid = child.uid
        refresh()
        scheduleSave()
    }

    fun addSibling() {
        val r = root ?: return
        val pair = MmModel.findWithParent(r, activeUid) ?: return
        val parent = pair.first ?: return
        val node = pair.second
        val idx = parent.children.indexOfFirst { it.uid == node.uid }
        if (idx < 0) return
        pushUndo()
        val depth = MmModel.depthOf(r, node.uid)
        val text = if (depth == 1) "二级节点" else "分支主题"
        val sibling = MmNode(mapOf("text" to JsonPrimitive(text), "expand" to JsonPrimitive(true)))
        parent.children.add(idx + 1, sibling)
        parent.setExpand(true)
        activeUid = sibling.uid
        refresh()
        scheduleSave()
    }

    fun removeActive() {
        val r = root ?: return
        val pair = MmModel.findWithParent(r, activeUid) ?: return
        val parent = pair.first ?: return
        val node = pair.second
        val idx = parent.children.indexOfFirst { it.uid == node.uid }
        if (idx < 0) return
        val nextUid = parent.children.getOrNull(idx + 1)?.uid
            ?: parent.children.getOrNull(idx - 1)?.uid
            ?: parent.uid
        pushUndo()
        parent.children.removeAt(idx)
        parent.children.addAll(idx, node.children)
        parent.setExpand(true)
        activeUid = nextUid
        refresh()
        scheduleSave()
    }

    fun copyActive(): Boolean {
        val r = root ?: return false
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return false
        val json = mmNodeToCopyJson(node).toString()
        clipboardJson = json
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("mindmap-node", json))
        }
        return true
    }

    fun cutActive() {
        val r = root ?: return
        val pair = MmModel.findWithParent(r, activeUid) ?: return
        val parent = pair.first ?: return
        val node = pair.second
        if (!copyActive()) return
        pushUndo()
        parent.children.removeAll { it.uid == node.uid }
        activeUid = null
        refresh()
        scheduleSave()
    }

    fun pasteActive() {
        val r = root ?: return
        val raw = clipboardJson ?: run {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            }.getOrNull()
        } ?: return
        val pasted = MmModel.parseNodeOnly(raw) ?: return
        val parent = activeUid?.let { MmModel.findByUid(r, it) } ?: r
        pushUndo()
        parent.setExpand(true)
        parent.children.add(pasted)
        activeUid = pasted.uid
        refresh()
        scheduleSave()
    }

    fun expandAllNodes() {
        val r = root ?: return
        pushUndo()
        MmModel.expandAll(r, true)
        refresh()
        scheduleSave()
    }

    fun collapseAllNodes() {
        val r = root ?: return
        pushUndo()
        fun walk(n: MmNode) {
            n.children.forEach { c ->
                c.setExpand(false)
                walk(c)
            }
        }
        walk(r)
        refresh()
        scheduleSave()
    }

    fun attachAssocTarget(srcUid: String, targetUid: String) {
        val r = root ?: return
        val src = MmModel.findByUid(r, srcUid) ?: return
        val existing = src.associativeTargets
        if (existing.contains(targetUid)) return
        pushUndo()
        src.data["associativeLineTargets"] = buildJsonArray {
            existing.forEach { add(JsonPrimitive(it)) }
            add(JsonPrimitive(targetUid))
        }
        refresh()
        scheduleSave()
    }

    fun addOuterFrame() {
        val r = root ?: return
        val uid = activeUid ?: return
        if (uid == r.uid) return
        val node = MmModel.findByUid(r, uid) ?: return
        pushUndo()
        node.data["outerFrame"] = buildJsonObject { put("groupId", JsonPrimitive(mmNewUid())) }
        refresh()
        scheduleSave()
    }

    fun removeOuterFrame() {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: run {
            showToolToast(context, "请先点击选中要删除的外框")
            return
        }
        val targets = if (node.hasOuterFrame) listOf(node) else listOf(node) + node.children
        val withFrame = targets.filter { it.hasOuterFrame }
        if (withFrame.isEmpty()) {
            showToolToast(context, "请先点击选中要删除的外框")
            return
        }
        pushUndo()
        withFrame.forEach { it.data.remove("outerFrame") }
        refresh()
        scheduleSave()
    }

    fun toggleIcon(type: String, iconId: String) {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        pushUndo()
        val current = node.icons
        val wasSelected = current.contains(iconId)
        val next = current.filter { it != iconId && !it.startsWith("${type}_") }.toMutableList()
        if (!wasSelected) next.add(iconId)
        node.setIconList(next)
        refresh()
        scheduleSave()
    }

    fun undo() {
        val raw = undoStack.removeLastOrNull() ?: return
        val r = root
        if (r != null) {
            redoStack.addLast(MmModel.nodeToJson(r).toString())
            while (redoStack.size > 100) redoStack.removeFirst()
        }
        val parsed = MmModel.parseNodeOnly(raw) ?: return
        root = parsed
        if (MmModel.findByUid(parsed, activeUid) == null) activeUid = parsed.uid
        refresh()
        scheduleSave()
    }

    fun redo() {
        val raw = redoStack.removeLastOrNull() ?: return
        val r = root
        if (r != null) {
            undoStack.addLast(MmModel.nodeToJson(r).toString())
            while (undoStack.size > 100) undoStack.removeFirst()
        }
        val parsed = MmModel.parseNodeOnly(raw) ?: return
        root = parsed
        if (MmModel.findByUid(parsed, activeUid) == null) activeUid = parsed.uid
        refresh()
        scheduleSave()
    }

    val dashOptions = listOf(
        "none" to "实线",
        "5,5" to "5,5",
        "10,5" to "10,5",
        "15,5" to "15,5",
        "5,5,5" to "5,5,5",
        "20,10,5,10" to "20,10,5,10",
    )

    // ---------- 样式面板 ----------
    fun loadStyleForm() {
        val r = root ?: return
        val uid = activeUid ?: return
        val n = MmModel.findByUid(r, uid) ?: return
        val depth = MmModel.depthOf(r, uid)
        val base = when {
            depth <= 0 -> effectiveTheme.root
            depth == 1 -> effectiveTheme.second
            else -> effectiveTheme.node
        }
        styleColor = n.data.primitiveString("color") ?: base.color ?: ""
        styleFontSize = mmFormatNumber(n.fontSize ?: base.fontSize)
        styleBold = (n.data.primitiveString("fontWeight") ?: base.fontWeight) == "bold"
        styleItalic = (n.data.primitiveString("fontStyle") ?: base.fontStyle) == "italic"
        styleUnderline = (n.data.primitiveString("textDecoration") ?: base.textDecoration).contains("underline")
        styleFillColor = n.data.primitiveString("fillColor") ?: base.fillColor ?: ""
        styleBorderColor = n.data.primitiveString("borderColor") ?: base.borderColor ?: ""
        styleBorderWidth = mmFormatNumber(n.borderWidth ?: base.borderWidth)
        styleRadius = mmFormatNumber(n.borderRadius ?: base.borderRadius)
        val dashRaw = n.borderDashRaw ?: base.borderDasharray ?: "none"
        styleDash = if (dashOptions.any { it.first == dashRaw }) dashRaw else "none"
        styleLineColor = n.data.primitiveString("lineColor") ?: base.lineColor ?: ""
    }

    fun applyStyleString(prop: String, value: String) {
        if (value.isEmpty()) return
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        pushUndo()
        node.data[prop] = JsonPrimitive(value)
        refresh()
        scheduleSave()
    }

    fun applyStyleNumber(prop: String, value: Float) {
        if (value.isNaN() || value.isInfinite()) return
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        pushUndo()
        node.data[prop] = mmJsonNumber(value)
        refresh()
        scheduleSave()
    }

    fun applyStyleDash(raw: String) {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        pushUndo()
        if (raw == "none") {
            node.data["borderDasharray"] = JsonPrimitive("none")
        } else {
            node.data["borderDasharray"] = buildJsonArray {
                raw.split(',').forEach { part -> part.trim().toFloatOrNull()?.let { add(mmJsonNumber(it)) } }
            }
        }
        refresh()
        scheduleSave()
    }

    // ---------- 节点编辑 / 富文本 ----------
    fun openEditDialog(node: MmNode) {
        val fmt = mmInferEditFormat(node.text)
        editUid = node.uid
        editText = node.plainText
        editBold = fmt.bold
        editItalic = fmt.italic
        editUnderline = fmt.underline
        editStrike = fmt.strike
        editColor = fmt.color
        editBgOn = fmt.background != null
        editBgHex = fmt.background ?: "#ffe58f"
    }

    fun saveEditDialog() {
        val r = root ?: return
        val node = editUid?.let { MmModel.findByUid(r, it) } ?: return
        pushUndo()
        val color = editColor?.takeIf { it.isNotBlank() }
        val bg = if (editBgOn) editBgHex.ifBlank { "#ffe58f" } else null
        val formatted = editBold || editItalic || editUnderline || editStrike || color != null || bg != null
        if (formatted) {
            node.setText(
                mmWrapHtml(editText, editBold, editItalic, editUnderline, editStrike, color, bg),
                rich = true,
            )
        } else {
            node.setText(editText, rich = false)
        }
        editUid = null
        refresh()
        scheduleSave()
    }

    // ---------- 备注 / 超链接 / 标签 ----------
    fun openNoteDialog() {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        noteText = node.note ?: ""
        noteDialogVisible = true
    }

    fun saveNoteDialog() {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        pushUndo()
        val text = noteText.trim()
        node.setDataString("note", text.ifEmpty { null })
        noteDialogVisible = false
        refresh()
        scheduleSave()
    }

    fun openLinkDialog() {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        linkUrl = node.hyperlink ?: ""
        linkText = node.hyperlinkTitle ?: ""
        linkDialogVisible = true
    }

    fun saveLinkDialog() {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        val url = linkUrl.trim()
        if (url.isNotEmpty() && !Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)) {
            showToolToast(context, "链接需以 http:// 或 https:// 开头")
            return
        }
        pushUndo()
        node.setDataString("hyperlink", url.ifEmpty { null })
        node.setDataString("hyperlinkTitle", linkText.trim())
        linkDialogVisible = false
        refresh()
        scheduleSave()
    }

    fun openTagsDialog() {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        tagsList = node.tags
        tagsInput = ""
        tagsDialogVisible = true
    }

    fun addTagFromInput() {
        val parts = tagsInput.split(Regex("[,，]")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return
        val next = LinkedHashSet<String>()
        next.addAll(tagsList)
        next.addAll(parts)
        tagsList = next.toList()
        tagsInput = ""
    }

    fun saveTagsDialog() {
        val r = root ?: return
        val node = activeUid?.let { MmModel.findByUid(r, it) } ?: return
        pushUndo()
        node.setTagList(tagsList)
        tagsDialogVisible = false
        refresh()
        scheduleSave()
    }

    // ---------- 搜索 ----------
    fun bfsMatches(r: MmNode, q: String): List<String> {
        val out = ArrayList<String>()
        val queue = ArrayDeque<MmNode>()
        queue.add(r)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n.plainText.contains(q)) out.add(n.uid)
            n.children.forEach { queue.add(it) }
        }
        return out
    }

    fun jumpToMatch(index: Int) {
        val uid = searchMatches.getOrNull(index) ?: return
        searchIndex = index
        activeUid = uid
        noteBubbleUid = null
        val r = root
        if (r != null && ensureVisible(r, uid)) {
            refresh()
            scheduleSave(preserveSearch = true)
        }
        centerOn(uid, resetZoom = false)
    }

    fun searchNext() {
        if (searchMatches.isEmpty()) return
        val next = if (searchIndex < searchMatches.size - 1) searchIndex + 1 else 0
        jumpToMatch(next)
    }

    fun searchPrev() {
        if (searchMatches.isEmpty()) return
        val prev = if (searchIndex > 0) searchIndex - 1 else searchMatches.size - 1
        jumpToMatch(prev)
    }

    fun doSearch() {
        val q = searchText.trim()
        if (q.isEmpty()) return
        val r = root ?: return
        if (q == searchQuery) {
            searchNext()
            return
        }
        searchQuery = q
        searchMatches = bfsMatches(r, q)
        searchIndex = -1
        if (searchMatches.isNotEmpty()) searchNext()
    }

    fun openSearch() {
        if (!inited) return
        ctxVisible = false
        noteBubbleUid = null
        searchVisible = true
    }

    fun closeSearch() {
        searchVisible = false
        searchText = ""
        replaceText = ""
        resetSearchState()
    }

    fun replaceCurrent() {
        val q = searchQuery
        if (q.isEmpty() || searchMatches.isEmpty()) return
        val idx = searchIndex
        if (idx < 0 || idx >= searchMatches.size) return
        val uid = searchMatches[idx]
        val r = root ?: return
        val node = MmModel.findByUid(r, uid) ?: return
        pushUndo()
        val rich = node.data.primitiveBoolean("richText") == true || mmLooksLikeHtml(node.text)
        val nextText = if (rich) mmReplaceHtmlText(node.text, q, replaceText) else node.text.replace(q, replaceText)
        node.setText(nextText, rich = rich)
        refresh()
        if (replaceText.contains(q)) {
            scheduleSave(preserveSearch = true)
        } else {
            val newMatches = searchMatches.filter { it != uid }
            searchMatches = newMatches
            searchIndex = if (idx > newMatches.size - 1) -1 else idx - 1
            scheduleSave(preserveSearch = true)
        }
    }

    fun replaceAll() {
        val q = searchQuery
        if (q.isEmpty() || searchMatches.isEmpty()) return
        val r = root ?: return
        pushUndo()
        for (uid in searchMatches) {
            val node = MmModel.findByUid(r, uid) ?: continue
            val rich = node.data.primitiveBoolean("richText") == true || mmLooksLikeHtml(node.text)
            val nextText = if (rich) mmReplaceHtmlText(node.text, q, replaceText) else node.text.replace(q, replaceText)
            node.setText(nextText, rich = rich)
        }
        refresh()
        if (!replaceText.contains(q)) {
            resetSearchState()
            searchText = ""
        }
        scheduleSave(preserveSearch = true)
    }

    // ---------- 历史版本 ----------
    suspend fun reloadHistoryList() {
        historyLoading = true
        try {
            historyList = env.api.get<List<MmSnapshotItem>>("/mindmap/$id/snapshot/list")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            historyLoading = false
        }
    }

    fun openHistory() {
        if (!inited) return
        historyVisible = true
        scope.launch { reloadHistoryList() }
    }

    fun createSnapshot() {
        if (historyCreating) return
        historyCreating = true
        scope.launch {
            try {
                if (!performSave()) return@launch
                env.api.post<Unit>("/mindmap/$id/snapshot")
                autoSnapAt = System.currentTimeMillis()
                showToolToast(context, "快照已创建")
                reloadHistoryList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToolToast(context, (e as? ApiError)?.userMessage ?: "快照创建失败")
            } finally {
                historyCreating = false
            }
        }
    }

    fun restoreSnapshot(snap: MmSnapshotItem) {
        if (restoring) return
        restoring = true
        scope.launch {
            try {
                if (!performSave()) return@launch
                val before = writes.revision
                val restored = env.api.put<MmDetail>("/mindmap/$id/snapshot/${snap.id}/restore")
                if (before != writes.revision) return@launch
                autoSnapAt = System.currentTimeMillis()
                applyRemoteRecord(restored)
                showToolToast(context, "已回滚")
                reloadHistoryList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToolToast(context, (e as? ApiError)?.userMessage ?: "回滚失败")
            } finally {
                restoring = false
                rollbackTarget = null
            }
        }
    }

    fun deleteSnapshot(snap: MmSnapshotItem) {
        scope.launch {
            try {
                env.api.delete<Unit>("/mindmap/$id/snapshot/${snap.id}")
                historyList = historyList.filter { it.id != snap.id }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToolToast(context, (e as? ApiError)?.userMessage ?: "删除失败")
            }
        }
    }

    // ---------- 导入 / 导出 ----------
    fun resetAfterImport(tree: MmNode) {
        undoStack.clear()
        redoStack.clear()
        root = tree
        activeUid = tree.uid
        resetSearchState()
        refresh()
        centerOn(tree.uid, resetZoom = true)
        scheduleSave()
    }

    fun applyImportedJson(text: String) {
        val cleaned = text.removePrefix("\uFEFF").trim()
        val obj = Json.parseToJsonElement(cleaned) as? JsonObject ?: throw IllegalStateException("json")
        val rootEl = obj["root"] as? JsonObject ?: obj["data"] as? JsonObject ?: throw IllegalStateException("tree")
        val tree = MmModel.parseNode(rootEl)
        if (obj["root"] is JsonObject) {
            obj.primitiveString("layout")?.takeIf { MmLayouts.isValid(it) }?.let { layoutType = it }
            (obj["theme"] as? JsonObject)?.let { themeObj ->
                themeObj.primitiveString("template")?.takeIf { MmThemes.isValid(it) }?.let { themeTemplate = it }
                userThemeConfig = (themeObj["config"] as? JsonObject)?.let { JsonObject(it.toMap()) } ?: JsonObject(emptyMap())
            }
        }
        resetAfterImport(tree)
    }

    fun applyImportedXmind(bytes: ByteArray) {
        val tree = mmImportXmind(bytes) ?: throw IllegalStateException("xmind")
        resetAfterImport(tree)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val type = pendingImportType
        pendingImportType = null
        if (uri == null || type == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val bytes = mmReadUriBytes(context, uri, 20 * 1024 * 1024) ?: throw IllegalStateException("read")
                if (type == "xmind") applyImportedXmind(bytes) else applyImportedJson(String(bytes, Charsets.UTF_8))
                showToolToast(context, "导入成功")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showToolToast(context, "导入失败，仅支持 .xmind / .json 文件")
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val type = pendingExportType
        pendingExportType = null
        if (uri == null || type == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val r = root ?: throw IllegalStateException("empty")
                val exportTheme = MmThemes.resolve(themeTemplate, userThemeConfig, false, palette.isWarm)
                val exportLaid = computeMindMapLayout(r, layoutType, exportTheme, measurer, density)
                val bytes: ByteArray = when (type) {
                    "png" -> {
                        val bmp = mmRenderBitmap(exportLaid, layoutType, exportTheme) ?: throw IllegalStateException("png")
                        try {
                            mmEncodePng(bmp)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    "svg" -> mmBuildSvg(exportLaid, layoutType, exportTheme).toByteArray(Charsets.UTF_8)
                    "json" -> MmModel.encodeData(r, layoutType, themeTemplate, userThemeConfig).toByteArray(Charsets.UTF_8)
                    "pdf" -> mmBuildPdf(exportLaid, layoutType, exportTheme) ?: throw IllegalStateException("pdf")
                    "xmind" -> mmBuildXmind(r, title.ifBlank { "mindmap" }) ?: throw IllegalStateException("xmind")
                    else -> throw IllegalStateException("type")
                }
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri) ?: throw IllegalStateException("out")
                    out.use { it.write(bytes) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showToolToast(context, "导出失败，请重试")
            }
        }
    }

    fun startImport(type: String) {
        if (!inited) return
        pendingImportType = type
        runCatching { importLauncher.launch(arrayOf("*/*")) }.onFailure {
            pendingImportType = null
            showToolToast(context, "导入失败，仅支持 .xmind / .json 文件")
        }
    }

    fun startExport(type: String) {
        if (!inited) return
        val ext = when (type) {
            "png" -> "png"
            "svg" -> "svg"
            "json" -> "json"
            "pdf" -> "pdf"
            else -> "xmind"
        }
        pendingExportType = type
        runCatching { exportLauncher.launch(mmExportFileName(title, ext)) }.onFailure {
            pendingExportType = null
            showToolToast(context, "导出失败，请重试")
        }
    }

    // ---------- 演示模式 ----------
    fun applyDemoStep(index: Int) {
        val step = demoSteps.getOrNull(index) ?: return
        val r = root ?: return
        val target = MmModel.findByUid(r, step.uid) ?: return
        demoIndex = index
        ensureVisible(r, step.uid)
        if (step.children) {
            target.setExpand(true)
            target.children.forEach { it.setExpand(false) }
        }
        demoUnderlineTotal = if (step.children) 0 else mmCountUnderlines(target.text)
        demoReveal = 0
        refresh()
    }

    fun enterDemo() {
        val r = root ?: return
        if (!inited || demoActive || saving || writes.dirty || loadingRemote || restoring) return
        demoSavedJson = MmModel.nodeToJson(r).toString()
        demoSavedZoom = zoom
        demoSavedPanX = panX
        demoSavedPanY = panY
        saveJob?.cancel()
        ctxVisible = false
        noteBubbleUid = null
        styleVisible = false
        searchVisible = false
        fun collapse(n: MmNode) {
            n.children.forEach { c ->
                c.setExpand(false)
                collapse(c)
            }
        }
        collapse(r)
        demoSteps = mmBuildDemoSteps(r)
        demoIndex = 0
        demoActive = true
        refresh()
        applyDemoStep(0)
    }

    fun exitDemo() {
        if (!demoActive) return
        val parsed = MmModel.parseNodeOnly(demoSavedJson)
        demoActive = false
        demoSteps = emptyList()
        demoIndex = 0
        demoReveal = 0
        demoUnderlineTotal = 0
        if (parsed != null) {
            root = parsed
            activeUid = null
            refresh()
        }
        zoom = demoSavedZoom
        panX = demoSavedPanX
        panY = demoSavedPanY
    }

    // ---------- 手势命中 ----------
    fun worldPoint(pos: Offset): Offset {
        val z = zoom
        val d = density.density
        return Offset((pos.x - panX) / (z * d), (pos.y - panY) / (z * d))
    }

    fun hitNode(l: MmLayoutResult, wx: Float, wy: Float): MmLaidNode? {
        for (i in l.nodes.indices.reversed()) {
            val n = l.nodes[i]
            if (wx >= n.x && wx <= n.right && wy >= n.y && wy <= n.bottom) return n
        }
        return null
    }

    fun handleTap(pos: Offset) {
        if (demoActive || !inited) return
        val l = laid ?: return
        if (zoom <= 0f) return
        ctxVisible = false
        val wp = worldPoint(pos)
        for (i in l.nodes.indices.reversed()) {
            val n = l.nodes[i]
            if (!n.hasChildren) continue
            val dx = wp.x - n.toggleX
            val dy = wp.y - n.toggleY
            if (dx * dx + dy * dy <= 196f) {
                pushUndo()
                n.node.setExpand(!n.node.expand)
                activeUid = n.uid
                noteBubbleUid = null
                refresh()
                scheduleSave()
                return
            }
        }
        val hit = hitNode(l, wp.x, wp.y)
        val src = assocSourceUid
        if (src != null) {
            assocSourceUid = null
            if (hit != null && hit.uid != src) attachAssocTarget(src, hit.uid)
            return
        }
        if (hit == null) {
            activeUid = null
            noteBubbleUid = null
            return
        }
        val marker = mmNodeMarkerRegion(hit, wp.x, wp.y, effectiveTheme)
        if (marker == "note") {
            activeUid = hit.uid
            val d = density.density
            noteBubblePos = Offset(pos.x + 8f * d, pos.y + 8f * d)
            noteBubbleUid = hit.uid
            return
        }
        if (marker == "link") {
            activeUid = hit.uid
            noteBubbleUid = null
            val url = hit.node.hyperlink
            if (!url.isNullOrBlank()) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { showToolToast(context, "无法打开链接") }
            }
            return
        }
        activeUid = hit.uid
        noteBubbleUid = null
    }

    fun handleDoubleTap(pos: Offset) {
        if (demoActive || !inited) return
        val l = laid ?: return
        val wp = worldPoint(pos)
        val hit = hitNode(l, wp.x, wp.y) ?: return
        activeUid = hit.uid
        openEditDialog(hit.node)
    }

    fun handleLongPress(pos: Offset) {
        if (demoActive || !inited) return
        val l = laid ?: return
        val wp = worldPoint(pos)
        val hit = hitNode(l, wp.x, wp.y)
        noteBubbleUid = null
        if (hit == null) {
            ctxVisible = false
            return
        }
        activeUid = hit.uid
        ctxPos = pos
        ctxIsRoot = hit.uid == l.rootUid
        ctxIconOpen = false
        ctxVisible = true
    }

    // ---------- 生命周期 / 同步 ----------
    LaunchedEffect(id) {
        loading = true
        try {
            val record = env.api.get<MmDetail>("/mindmap/$id")
            val parsed = MmModel.parseData(record.data)
            title = record.title
            remoteUpdatedAt = record.updatedAt ?: ""
            layoutType = parsed?.layout ?: MmLayouts.LOGICAL
            themeTemplate = parsed?.themeTemplate ?: "default"
            userThemeConfig = parsed?.themeConfig ?: JsonObject(emptyMap())
            val newRoot = parsed?.root ?: MmModel.defaultRoot(record.title)
            root = newRoot
            activeUid = newRoot.uid
            refresh()
            zoom = 1f
            fitOnOpen = true
            pendingCenterUid = newRoot.uid
            centerTick += 1
            inited = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            showToolToast(context, "脑图不存在或已被删除")
            onBack()
        } finally {
            loading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { saveJob?.cancel() }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(pendingCenterUid, centerTick, laid, viewW, viewH, zoom, demoActive) {
        val uid = pendingCenterUid ?: return@LaunchedEffect
        if (demoActive) return@LaunchedEffect
        val l = laid ?: return@LaunchedEffect
        if (viewW <= 0 || viewH <= 0) return@LaunchedEffect
        val n = l.byUid[uid] ?: l.byUid[l.rootUid] ?: return@LaunchedEffect
        val d = density.density
        val frame = if (fitOnOpen) l.initialViewport(viewW / d, viewH / d, n.centerX, n.centerY)
            else MmViewport(n.centerX, n.centerY, zoom)
        zoom = frame.zoom
        panX = viewW / 2f - frame.centerX * d * zoom
        panY = viewH / 2f - frame.centerY * d * zoom
        fitOnOpen = false
        pendingCenterUid = null
    }

    LaunchedEffect(id, inited) {
        if (!inited) return@LaunchedEffect
        while (isActive) {
            delay(20_000L)
            if (sessionGeneration != env.session.sessionGeneration) return@LaunchedEffect
            if (saving || writes.dirty || loadingRemote || restoring || conflictVisible || demoActive) continue
            try {
                val before = writes.revision
                val rec = env.api.get<MmDetail>("/mindmap/$id")
                if (before != writes.revision || saving || writes.dirty || loadingRemote || restoring ||
                    conflictVisible || demoActive || sessionGeneration != env.session.sessionGeneration
                ) continue
                val remote = rec.updatedAt
                if (!remote.isNullOrBlank() && remote != remoteUpdatedAt) {
                    if (remoteUpdatedAt.isBlank()) {
                        remoteUpdatedAt = remote
                    } else {
                        applyRemoteRecord(rec)
                        showToolToast(context, "家人更新了脑图，已自动同步")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(styleVisible, activeUid, effectiveTheme) {
        if (styleVisible && activeUid != null) loadStyleForm()
    }

    LaunchedEffect(demoActive, demoIndex, laid, viewW, viewH) {
        if (!demoActive) return@LaunchedEffect
        val l = laid ?: return@LaunchedEffect
        if (viewW <= 0 || viewH <= 0) return@LaunchedEffect
        val step = demoSteps.getOrNull(demoIndex) ?: return@LaunchedEffect
        val node = l.byUid[step.uid]
        if (node == null) {
            val r = root
            if (r != null && ensureVisible(r, step.uid)) refresh()
            return@LaunchedEffect
        }
        val targets = if (step.children) {
            listOf(node) + node.node.children.mapNotNull { l.byUid[it.uid] }
        } else {
            listOf(node)
        }
        val minX = targets.minOf { it.x }
        val minY = targets.minOf { it.y }
        val maxX = targets.maxOf { it.right }
        val maxY = targets.maxOf { it.bottom }
        val pad = 30f
        val boxW = max(40f, maxX - minX + pad * 2f)
        val boxH = max(40f, maxY - minY + pad * 2f)
        val d = density.density
        val fitZoom = min(viewW / (boxW * d), viewH / (boxH * d)).coerceIn(0.3f, 2.2f)
        zoom = fitZoom
        panX = viewW / 2f - (minX + maxX) / 2f * d * fitZoom
        panY = viewH / 2f - (minY + maxY) / 2f * d * fitZoom
        val margin = 8f
        demoHighlight = Rect(minX - margin, minY - margin, maxX + margin, maxY + margin)
    }

    val saveStateText = when (saveState) {
        "dirty" -> "有未保存修改"
        "saving" -> "保存中…"
        "failed" -> "保存失败，请重试"
        else -> if (savedAt.isBlank()) "已保存" else "已保存 $savedAt"
    }
    val saveStateColor = when (saveState) {
        "failed" -> palette.danger
        "dirty" -> palette.warning
        else -> palette.text2
    }
    val panelBg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)

    BackHandler(enabled = !loading && (demoActive || saving || saveState != "saved")) {
        if (demoActive) exitDemo() else requestBack()
    }

    if (loading) {
        Box(Modifier.fillMaxSize().background(palette.bg), contentAlignment = Alignment.Center) {
            LoadingState()
        }
        return
    }

    Box(Modifier.fillMaxSize().background(palette.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (demoActive) {
                        when (e.key) {
                            Key.DirectionLeft -> {
                                if (demoIndex > 0) applyDemoStep(demoIndex - 1)
                                true
                            }
                            Key.DirectionRight -> {
                                if (demoIndex < demoSteps.size - 1) applyDemoStep(demoIndex + 1)
                                true
                            }
                            Key.Enter -> {
                                if (demoReveal < demoUnderlineTotal) demoReveal += 1
                                true
                            }
                            Key.Escape -> {
                                exitDemo()
                                true
                            }
                            else -> false
                        }
                    } else if (e.isCtrlPressed && e.key == Key.F) {
                        openSearch()
                        true
                    } else if (e.key == Key.Escape) {
                        when {
                            ctxVisible -> {
                                ctxVisible = false
                                true
                            }
                            noteBubbleUid != null -> {
                                noteBubbleUid = null
                                true
                            }
                            searchVisible -> {
                                closeSearch()
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                },
        ) {
            // ---------- 顶栏 ----------
            if (!demoActive) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                    // 十个工具和布局、主题、导入导出需同时可达，只有横屏矮窗才横滚。
                    val wide = maxWidth >= 1120.dp
                    val short = maxHeight < 420.dp
                    val titleBlock: @Composable (Modifier) -> Unit = { mod ->
                        MmTitleBlock(
                            title = title.ifBlank { "未命名脑图" },
                            modifier = mod,
                            onClick = {
                                if (inited) {
                                    renameText = title
                                    renameVisible = true
                                }
                            },
                        )
                    }
                    val toolsBar: @Composable () -> Unit = {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MmIconButton("撤销", enabled = inited, onClick = { undo() }) { tint ->
                                ToolGlyphIcon(ToolGlyph.RefreshLeft, tint, size = 15.dp)
                            }
                            MmIconButton("重做", enabled = inited, onClick = { redo() }) { tint ->
                                ToolGlyphIcon(ToolGlyph.RefreshRight, tint, size = 15.dp)
                            }
                            MmIconButton("添加子节点", enabled = inited, onClick = { addChild() }) { tint ->
                                ToolGlyphIcon(ToolGlyph.CirclePlus, tint, size = 16.dp)
                            }
                            MmIconButton("添加同级节点", enabled = inited, onClick = { addSibling() }) { tint ->
                                EpGlyphIcon(EpGlyph.Plus, tint, size = 15.dp)
                            }
                            MmIconButton("删除节点", enabled = inited, onClick = { removeActive() }) { tint ->
                                EpGlyphIcon(EpGlyph.Delete, tint, size = 15.dp)
                            }
                            MmIconButton(
                                label = "定位根节点",
                                enabled = inited,
                                onClick = {
                                    val r = root
                                    if (r != null) centerOn(r.uid, resetZoom = true)
                                },
                            ) { tint ->
                                ToolGlyphIcon(ToolGlyph.Aim, tint, size = 16.dp)
                            }
                            MmIconButton(
                                label = "节点样式",
                                enabled = inited && activeNode != null,
                                active = styleVisible,
                                onClick = { styleVisible = !styleVisible },
                            ) { tint ->
                                ToolGlyphIcon(ToolGlyph.Brush, tint, size = 15.dp)
                            }
                            MmIconButton("搜索", enabled = inited, active = searchVisible, onClick = { openSearch() }) { tint ->
                                EpGlyphIcon(EpGlyph.Search, tint, size = 15.dp)
                            }
                            MmIconButton("演示", enabled = inited, onClick = {
                                scope.launch { if (performSave()) enterDemo() }
                            }) { tint ->
                                ToolGlyphIcon(ToolGlyph.CaretRight, tint, size = 15.dp)
                            }
                            MmIconButton("历史版本", enabled = inited, onClick = { openHistory() }) { tint ->
                                ToolGlyphIcon(ToolGlyph.Clock, tint, size = 15.dp)
                            }
                        }
                    }
                    val rightControls: @Composable () -> Unit = {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ToolSelect(
                                value = layoutType,
                                options = MmLayouts.options,
                                onSelect = { next ->
                                    if (next != layoutType) {
                                        layoutType = next
                                        val r = root
                                        if (r != null) centerOn(r.uid, resetZoom = true)
                                        scheduleSave()
                                    }
                                },
                                modifier = Modifier.width(116.dp),
                                enabled = inited,
                                height = 30.dp,
                                fontSize = 12,
                            )
                            ToolSelect(
                                value = themeTemplate,
                                options = MmThemes.options,
                                onSelect = { next ->
                                    if (next != themeTemplate) {
                                        themeTemplate = next
                                        scheduleSave()
                                    }
                                },
                                modifier = Modifier.width(116.dp),
                                enabled = inited,
                                height = 30.dp,
                                fontSize = 12,
                            )
                            MmIconButton(
                                label = if (darkEdit) "浅色编辑" else "深色编辑",
                                enabled = inited,
                                onClick = {
                                    darkEdit = !darkEdit
                                    runCatching { prefs.edit().putString("ihomy:mindmap:dark", if (darkEdit) "1" else "0").apply() }
                                },
                            ) { tint ->
                                ToolGlyphIcon(if (darkEdit) ToolGlyph.Sunny else ToolGlyph.Moon, tint, size = 15.dp)
                            }
                            MmMenuButton(
                                text = "导入",
                                items = listOf(
                                    "xmind" to "XMind 文件 (.xmind)",
                                    "json" to "JSON 文件 (.json)",
                                ),
                                enabled = inited,
                                onSelect = { startImport(it) },
                            )
                            MmMenuButton(
                                text = "导出",
                                items = listOf(
                                    "png" to "导出图片 PNG",
                                    "svg" to "导出矢量 SVG",
                                    "json" to "导出数据 JSON",
                                    "pdf" to "导出 PDF",
                                    "xmind" to "导出 XMind",
                                ),
                                enabled = inited,
                                dividerBefore = "pdf",
                                onSelect = { startExport(it) },
                            )
                        }
                    }
                    val saveIndicator: @Composable () -> Unit = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = saveStateText,
                                color = saveStateColor,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            EpButton(
                                text = "保存",
                                onClick = { triggerSave(false) },
                                kind = EpButtonKind.Primary,
                                small = true,
                                enabled = inited && !loadingRemote,
                                loading = saving,
                            )
                        }
                    }
                    if (wide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MmIconButton("返回", onClick = {
                                if (demoActive) exitDemo() else requestBack()
                            }) { tint ->
                                EpGlyphIcon(EpGlyph.ArrowLeft, tint, size = 17.dp)
                            }
                            titleBlock(Modifier.weight(1f))
                            toolsBar()
                            rightControls()
                            saveIndicator()
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MmIconButton("返回", onClick = { requestBack() }) { tint ->
                                    EpGlyphIcon(EpGlyph.ArrowLeft, tint, size = 17.dp)
                                }
                                titleBlock(Modifier.weight(1f))
                                saveIndicator()
                            }
                            if (short) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    toolsBar()
                                    rightControls()
                                }
                            } else {
                                toolsBar()
                                rightControls()
                            }
                        }
                    }
                }
            }

            // ---------- 画布区 ----------
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = if (demoActive) 0.dp else 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(effectiveTheme.backgroundColor.let { mmParseColor(it) ?: palette.card })
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .onSizeChanged {
                        viewW = it.width
                        viewH = it.height
                    },
            ) {
                val description = remember(laid, inited, viewW, viewH) {
                    if (!inited || laid == null || viewW <= 0 || viewH <= 0) null
                    else laid.byUid[laid.rootUid]?.let { center ->
                        "思维导图，根节点 ${center.node.plainText.take(60)}，节点 ${laid.nodes.size}"
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics {
                            if (description != null && pendingCenterUid == null && laid != null) {
                                val allVisible = laid.allNodesVisible(viewW, viewH, density.density * zoom, panX, panY)
                                contentDescription = if (allVisible) "$description，全部节点可见" else description
                            }
                        }
                        .pointerInput(laid, effectiveTheme, demoActive, inited) {
                            detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                if (demoActive) return@detectTransformGestures
                                val old = zoom
                                if (old <= 0f) return@detectTransformGestures
                                val nz = (old * gestureZoom).coerceIn(0.2f, 3f)
                                val ratio = nz / old
                                panX = centroid.x - (centroid.x - panX) * ratio + pan.x
                                panY = centroid.y - (centroid.y - panY) * ratio + pan.y
                                zoom = nz
                                noteBubbleUid = null
                                ctxVisible = false
                            }
                        }
                        .pointerInput(laid, effectiveTheme, demoActive, inited) {
                            detectTapGestures(
                                onTap = { handleTap(it) },
                                onDoubleTap = { handleDoubleTap(it) },
                                onLongPress = { handleLongPress(it) },
                            )
                        },
                ) {
                    val l = laid ?: return@Canvas
                    drawRect(mmParseColor(effectiveTheme.backgroundColor) ?: palette.bg)
                    withTransform({
                        translate(panX, panY)
                        scale(zoom, zoom, pivot = Offset.Zero)
                    }) {
                        mmDrawMindMap(
                            laid = l,
                            layoutType = layoutType,
                            theme = effectiveTheme,
                            measurer = measurer,
                            activeUid = activeUid,
                            searchMatches = searchMatches.toSet(),
                            demoFocusUid = if (demoActive) demoSteps.getOrNull(demoIndex)?.uid else null,
                            demoChildren = demoActive && (demoSteps.getOrNull(demoIndex)?.children == true),
                            demoReveal = demoReveal,
                        )
                    }
                }

                // 关联线模式提示
                if (assocSourceUid != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(panelBg)
                            .border(1.dp, palette.primary.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("请选择要关联的目标节点", color = palette.primary, fontSize = 12.sp)
                    }
                }

                // 搜索栏
                if (searchVisible && !demoActive) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, start = 10.dp, end = 10.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        FlowRow(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(panelBg)
                                .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            EpInput(
                                value = searchText,
                                onValueChange = { searchText = it },
                                modifier = Modifier.width(150.dp),
                                placeholder = "搜索节点",
                                minHeight = 32.dp,
                                clearable = true,
                                onSubmit = { doSearch() },
                            )
                            Box(
                                modifier = Modifier.height(32.dp).widthIn(min = 34.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (searchMatches.isNotEmpty()) "${searchIndex + 1}/${searchMatches.size}" else "0/0",
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            MmIconButton("上一个搜索结果", enabled = searchMatches.isNotEmpty(), onClick = { searchPrev() }) { tint ->
                                ToolGlyphIcon(ToolGlyph.ArrowUp, tint, size = 15.dp)
                            }
                            MmIconButton("下一个搜索结果", enabled = searchMatches.isNotEmpty(), onClick = { searchNext() }) { tint ->
                                WebGlyphIcon(WebGlyph.ChevronDown, tint, size = 15.dp, strokeWidth = 1.8f)
                            }
                            EpInput(
                                value = replaceText,
                                onValueChange = { replaceText = it },
                                modifier = Modifier.width(150.dp),
                                placeholder = "替换为",
                                minHeight = 32.dp,
                                onSubmit = { replaceCurrent() },
                            )
                            EpButton("替换", { replaceCurrent() }, small = true)
                            EpButton("全部替换", { replaceAll() }, small = true)
                            MmFlatIconButton(onClick = { closeSearch() }) { tint ->
                                ToolGlyphIcon(ToolGlyph.Close, tint, size = 15.dp)
                            }
                        }
                    }
                }

                // 样式面板
                if (styleVisible && !demoActive && activeNode != null) {
                    val vwDp = viewW / density.density
                    val vhDp = viewH / density.density
                    val panelW = min(268f, (vwDp - 24f).coerceAtLeast(160f)).dp
                    val panelMaxH = (vhDp - 24f).coerceAtLeast(140f).dp
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .width(panelW)
                            .heightIn(max = panelMaxH)
                            .clip(RoundedCornerShape(12.dp))
                            .background(panelBg)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("节点样式", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            MmFlatIconButton(onClick = { styleVisible = false }) { tint ->
                                ToolGlyphIcon(ToolGlyph.Close, tint, size = 14.dp)
                            }
                        }
                        MmStyleSection("文字")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                MmStyleLabel("颜色")
                                MmSwatch(styleColor) {
                                    colorPick = MmColorPick(
                                        target = "styleColor",
                                        title = "文字颜色",
                                        initialHex = styleColor.ifBlank { "#333333" },
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                MmStyleLabel("字号")
                                ToolDecimalInput(
                                    value = styleFontSize,
                                    onValueChange = { raw ->
                                        styleFontSize = raw
                                        raw.toFloatOrNull()?.let { f ->
                                            if (f >= 10f && f <= 100f) applyStyleNumber("fontSize", f)
                                        }
                                    },
                                    modifier = Modifier.width(90.dp),
                                    min = 10.0,
                                    max = 100.0,
                                    step = 1.0,
                                    digits = 0,
                                    decimals = false,
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            MmCheckToggle("加粗", styleBold) {
                                val next = !styleBold
                                styleBold = next
                                applyStyleString("fontWeight", if (next) "bold" else "normal")
                            }
                            MmCheckToggle("斜体", styleItalic) {
                                val next = !styleItalic
                                styleItalic = next
                                applyStyleString("fontStyle", if (next) "italic" else "normal")
                            }
                            MmCheckToggle("下划线", styleUnderline) {
                                val next = !styleUnderline
                                styleUnderline = next
                                applyStyleString("textDecoration", if (next) "underline" else "none")
                            }
                        }
                        MmStyleSection("节点")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                MmStyleLabel("填充")
                                MmSwatch(styleFillColor) {
                                    colorPick = MmColorPick("styleFillColor", "填充颜色", styleFillColor.ifBlank { "#ffffff" })
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                MmStyleLabel("边框")
                                MmSwatch(styleBorderColor) {
                                    colorPick = MmColorPick("styleBorderColor", "边框颜色", styleBorderColor.ifBlank { "#549688" })
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                MmStyleLabel("宽度")
                                ToolDecimalInput(
                                    value = styleBorderWidth,
                                    onValueChange = { raw ->
                                        styleBorderWidth = raw
                                        raw.toFloatOrNull()?.let { f ->
                                            if (f >= 0f && f <= 20f) applyStyleNumber("borderWidth", f)
                                        }
                                    },
                                    modifier = Modifier.width(86.dp),
                                    min = 0.0,
                                    max = 20.0,
                                    step = 1.0,
                                    digits = 0,
                                    decimals = false,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                MmStyleLabel("圆角")
                                ToolDecimalInput(
                                    value = styleRadius,
                                    onValueChange = { raw ->
                                        styleRadius = raw
                                        raw.toFloatOrNull()?.let { f ->
                                            if (f >= 0f && f <= 50f) applyStyleNumber("borderRadius", f)
                                        }
                                    },
                                    modifier = Modifier.width(86.dp),
                                    min = 0.0,
                                    max = 50.0,
                                    step = 1.0,
                                    digits = 0,
                                    decimals = false,
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MmStyleLabel("虚线")
                            ToolSelect(
                                value = styleDash,
                                options = dashOptions,
                                onSelect = { next ->
                                    styleDash = next
                                    applyStyleDash(next)
                                },
                                modifier = Modifier.width(120.dp),
                                height = 30.dp,
                                fontSize = 12,
                            )
                        }
                        MmStyleSection("连线")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            MmStyleLabel("颜色")
                            MmSwatch(styleLineColor) {
                                colorPick = MmColorPick("styleLineColor", "连线颜色", styleLineColor.ifBlank { "#549688" })
                            }
                        }
                    }
                }

                // 右键菜单(移动端为长按菜单)
                if (ctxVisible && !demoActive) {
                    Box(
                        modifier = Modifier.fillMaxSize().epClickable { ctxVisible = false },
                    )
                    val menuD = density.density
                    val cwDp = viewW / menuD
                    val chDp = viewH / menuD
                    val menuW = 200f
                    val menuMaxH = 560f
                    val mx = min(ctxPos.x / menuD, (cwDp - menuW - 8f)).coerceAtLeast(8f)
                    val my = min(ctxPos.y / menuD, (chDp - menuMaxH - 8f)).coerceAtLeast(8f)
                    val menuPx = IntOffset((mx * menuD).roundToInt(), (my * menuD).roundToInt())
                    Column(
                        modifier = Modifier
                            .offset { menuPx }
                            .width(menuW.dp)
                            .heightIn(max = menuMaxH.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(panelBg)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(6.dp)
                            .epClickable { },
                    ) {
                        MmCtxItem("添加子节点") {
                            ctxVisible = false
                            addChild()
                        }
                        MmCtxItem("添加同级节点", disabled = ctxIsRoot || activeNode == null) {
                            ctxVisible = false
                            addSibling()
                        }
                        MmCtxDivider()
                        MmCtxItem("复制", disabled = activeNode == null) {
                            ctxVisible = false
                            copyActive()
                        }
                        MmCtxItem("剪切", disabled = activeNode == null) {
                            ctxVisible = false
                            cutActive()
                        }
                        MmCtxItem("粘贴", disabled = activeNode == null) {
                            ctxVisible = false
                            pasteActive()
                        }
                        MmCtxItem("删除节点", disabled = ctxIsRoot || activeNode == null) {
                            ctxVisible = false
                            removeActive()
                        }
                        MmCtxDivider()
                        MmCtxItem("全部展开", disabled = activeNode == null) {
                            ctxVisible = false
                            expandAllNodes()
                        }
                        MmCtxItem("全部收起", disabled = activeNode == null) {
                            ctxVisible = false
                            collapseAllNodes()
                        }
                        MmCtxDivider()
                        MmCtxItem("添加关联线", disabled = ctxIsRoot || activeNode == null) {
                            ctxVisible = false
                            assocSourceUid = activeUid
                        }
                        MmCtxItem("添加外框", disabled = ctxIsRoot || activeNode == null) {
                            ctxVisible = false
                            addOuterFrame()
                        }
                        MmCtxItem("删除外框", disabled = activeNode == null) {
                            ctxVisible = false
                            removeOuterFrame()
                        }
                        MmCtxDivider()
                        MmCtxItem("备注", disabled = activeNode == null) {
                            ctxVisible = false
                            openNoteDialog()
                        }
                        MmCtxItem("超链接", disabled = activeNode == null) {
                            ctxVisible = false
                            openLinkDialog()
                        }
                        MmCtxItem("标签", disabled = activeNode == null) {
                            ctxVisible = false
                            openTagsDialog()
                        }
                        MmCtxItem("节点样式", disabled = activeNode == null) {
                            ctxVisible = false
                            styleVisible = true
                        }
                        MmCtxItem(
                            "图标",
                            disabled = activeNode == null,
                            arrowOpen = ctxIconOpen,
                            onClick = { ctxIconOpen = !ctxIconOpen },
                        )
                        if (ctxIconOpen && activeNode != null) {
                            val node = activeNode
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (group in MM_ICON_GROUPS) {
                                    Text(group.name, color = palette.text2, fontSize = 11.sp)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        for (i in 1..group.count) {
                                            val iconId = mmIconId(group.type, i)
                                            val selected = node.icons.contains(iconId)
                                            val shape = RoundedCornerShape(6.dp)
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(shape)
                                                    .background(if (selected) palette.primary.copy(alpha = 0.14f) else Color.Transparent)
                                                    .border(1.dp, if (selected) palette.primary else Color.Transparent, shape)
                                                    .epClickable { toggleIcon(group.type, iconId) },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Canvas(Modifier.size(18.dp)) {
                                                    mmDrawAndroidIcon(drawContext.canvas.nativeCanvas, iconId, size.width / 2f, size.height / 2f, size.width)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 备注气泡
                val bubbleNode = noteBubbleUid?.let { uid -> root?.let { MmModel.findByUid(it, uid) } }
                if (bubbleNode != null && !bubbleNode.note.isNullOrBlank() && !demoActive) {
                    Box(Modifier.fillMaxSize().epClickable { noteBubbleUid = null })
                    val cwDp = viewW / density.density
                    val chDp = viewH / density.density
                    val d = density.density
                    val bx = min(noteBubblePos.x / d, (cwDp - 320f - 8f)).coerceAtLeast(8f)
                    val by = min(noteBubblePos.y / d, (chDp - 160f - 8f)).coerceAtLeast(8f)
                    Column(
                        modifier = Modifier
                            .offset { IntOffset((bx * d).roundToInt(), (by * d).roundToInt()) }
                            .width(320.dp)
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(panelBg)
                            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                            .verticalScroll(rememberScrollState())
                            .epClickable { }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = bubbleNode.note ?: "",
                            color = palette.text,
                            fontSize = 13.sp,
                            lineHeight = 20.8.sp,
                        )
                    }
                }

                // 演示模式遮罩与控制条
                if (demoActive) {
                    val d = density.density
                    val z = zoom
                    val hlLeft = demoHighlight.left * d * z + panX
                    val hlTop = demoHighlight.top * d * z + panY
                    val hlRight = demoHighlight.right * d * z + panX
                    val hlBottom = demoHighlight.bottom * d * z + panY
                    Canvas(Modifier.fillMaxSize()) {
                        val scrim = Color.Black.copy(alpha = 0.8f)
                        val l = hlLeft.coerceIn(0f, size.width)
                        val t = hlTop.coerceIn(0f, size.height)
                        val r = hlRight.coerceIn(0f, size.width)
                        val b = hlBottom.coerceIn(0f, size.height)
                        if (t > 0f) drawRect(scrim, Offset.Zero, Size(size.width, t))
                        if (b < size.height) drawRect(scrim, Offset(0f, b), Size(size.width, size.height - b))
                        if (l > 0f) drawRect(scrim, Offset(0f, t), Size(l, (b - t).coerceAtLeast(0f)))
                        if (r < size.width) drawRect(scrim, Offset(r, t), Size(size.width - r, (b - t).coerceAtLeast(0f)))
                        drawRoundRect(
                            color = palette.primary,
                            topLeft = Offset(l, t),
                            size = Size((r - l).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                    Text(
                        text = "演示模式  ${demoIndex + 1}/${demoSteps.size}   ← / → 切换 · Esc 退出" +
                            if (demoUnderlineTotal > 0 && demoReveal < demoUnderlineTotal) " · 回车显示填空" else "",
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(panelBg)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpButton("上一个", { if (demoIndex > 0) applyDemoStep(demoIndex - 1) }, small = true, enabled = demoIndex > 0)
                        Text("${demoIndex + 1}/${demoSteps.size}", color = palette.text, fontSize = 12.sp)
                        EpButton(
                            "下一个",
                            { if (demoIndex < demoSteps.size - 1) applyDemoStep(demoIndex + 1) },
                            small = true,
                            enabled = demoIndex < demoSteps.size - 1,
                        )
                        EpButton("退出演示", { exitDemo() }, small = true, kind = EpButtonKind.Primary)
                    }
                }
            }
        }

        // ---------- 历史版本抽屉 ----------
        if (historyVisible) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).epClickable { historyVisible = false })
                val panelWidth = if (maxWidth < 360.dp) maxWidth else 360.dp
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(panelWidth)
                        .fillMaxHeight()
                        .background(panelBg)
                        .border(1.dp, palette.border)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .epClickable { }
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("历史版本", color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        MmFlatIconButton(onClick = { historyVisible = false }) { tint ->
                            ToolGlyphIcon(ToolGlyph.Close, tint, size = 15.dp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EpButton(
                            text = "立即快照",
                            onClick = { createSnapshot() },
                            kind = EpButtonKind.Primary,
                            small = true,
                            loading = historyCreating,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            historyLoading && historyList.isEmpty() -> LoadingState(Modifier.align(Alignment.Center))
                            historyList.isEmpty() -> EmptyState("暂无历史版本", Modifier.align(Alignment.Center))
                            else -> Column(
                                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (snap in historyList) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = snap.title.ifBlank { "未命名脑图" },
                                                color = palette.text,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${if (snap.source == "MANUAL") "手动" else "自动"} · ${snap.creatorName ?: "-"} · ${mmFormatListTime(snap.createdAt)}",
                                                color = palette.text2,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            EpButton(
                                                text = "回滚",
                                                onClick = { rollbackTarget = snap },
                                                kind = EpButtonKind.Primary,
                                                small = true,
                                                plain = true,
                                                enabled = !restoring,
                                            )
                                            MmFlatIconButton(onClick = { deleteSnapshot(snap) }) { tint ->
                                                EpGlyphIcon(EpGlyph.Delete, palette.danger, size = 15.dp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (historyLoading && historyList.isNotEmpty()) {
                            Box(
                                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("加载中…", color = palette.text2, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // ---------- 弹窗 ----------
        if (renameVisible) {
            EpDialog(
                title = "重命名",
                onDismiss = { renameVisible = false },
                width = 420.dp,
                footer = {
                    EpButton("取消", { renameVisible = false }, kind = EpButtonKind.Default, dialog = true)
                    EpButton(
                        "确定",
                        {
                            val next = renameText.trim()
                            if (next.isEmpty()) {
                                showToolToast(context, "请输入脑图标题")
                            } else {
                                renameVisible = false
                                if (next != title) {
                                    title = next
                                    scheduleSave()
                                    triggerSave()
                                }
                            }
                        },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                    )
                },
            ) {
                Text("请输入脑图标题", color = palette.text2, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                EpInput(
                    value = renameText,
                    onValueChange = { renameText = it },
                    placeholder = "请输入脑图标题",
                    maxLength = 100,
                )
            }
        }

        if (discardVisible) {
            EpDialog(
                title = "保存失败",
                onDismiss = { discardVisible = false },
                width = 400.dp,
                footer = {
                    EpButton("继续编辑", { discardVisible = false }, kind = EpButtonKind.Default, dialog = true)
                    EpButton("放弃并离开", { onBack() }, kind = EpButtonKind.Danger, dialog = true)
                },
            ) {
                Text("仍有修改未保存，离开后将丢失这些修改。", color = palette.text2, fontSize = 14.sp)
            }
        }

        if (conflictVisible) {
            EpDialog(
                title = "保存冲突",
                onDismiss = { conflictVisible = false },
                width = 460.dp,
                footer = {
                    EpButton(
                        "加载家人的版本",
                        { loadRemoteVersion() },
                        kind = EpButtonKind.Default,
                        dialog = true,
                        enabled = !loadingRemote,
                        loading = loadingRemote,
                    )
                    EpButton(
                        "用我的版本覆盖",
                        {
                            conflictVisible = false
                            scope.launch {
                                if (!saving) performSave(true)
                            }
                        },
                        kind = EpButtonKind.Danger,
                        dialog = true,
                    )
                },
            ) {
                Text(
                    "家人刚更新了脑图，直接保存会覆盖 TA 的修改。要用我的版本覆盖，还是加载家人的版本？",
                    color = palette.text2,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                )
            }
        }

        if (editUid != null) {
            EpDialog(
                title = "编辑节点",
                onDismiss = { editUid = null },
                width = 520.dp,
                footer = {
                    EpButton("取消", { editUid = null }, kind = EpButtonKind.Default, dialog = true)
                    EpButton("确定", { saveEditDialog() }, kind = EpButtonKind.Primary, dialog = true)
                },
            ) {
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MmFormatToggle("B", editBold, bold = true, onClick = { editBold = !editBold })
                    MmFormatToggle("I", editItalic, italic = true, onClick = { editItalic = !editItalic })
                    MmFormatToggle("U", editUnderline, underline = true, onClick = { editUnderline = !editUnderline })
                    MmFormatToggle("S", editStrike, strike = true, onClick = { editStrike = !editStrike })
                    Box(Modifier.width(1.dp).height(24.dp).background(palette.border))
                    MmSwatch(editColor ?: "#333333") {
                        colorPick = MmColorPick("editColor", "文字颜色", editColor ?: "#333333")
                    }
                    MmFormatToggle("A", editBgOn, onClick = {
                        editBgOn = !editBgOn
                        if (editBgOn) editBgHex = editBgHex.ifBlank { "#ffe58f" }
                    })
                    Box(Modifier.width(1.dp).height(24.dp).background(palette.border))
                    Box(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .epClickable {
                                editBold = false
                                editItalic = false
                                editUnderline = false
                                editStrike = false
                                editColor = null
                                editBgOn = false
                            }
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("清除", color = palette.text2, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                EpInput(
                    value = editText,
                    onValueChange = { editText = it },
                    singleLine = false,
                    minHeight = 100.dp,
                    maxLines = 6,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "支持加粗、斜体、下划线、删除线、文字颜色与背景高亮（整节点格式）。",
                    color = palette.text3,
                    fontSize = 11.sp,
                )
            }
        }

        if (noteDialogVisible) {
            EpDialog(
                title = "编辑备注",
                onDismiss = { noteDialogVisible = false },
                width = 480.dp,
                footer = {
                    EpButton("取消", { noteDialogVisible = false }, kind = EpButtonKind.Default, dialog = true)
                    EpButton("保存", { saveNoteDialog() }, kind = EpButtonKind.Primary, dialog = true)
                },
            ) {
                EpInput(
                    value = noteText,
                    onValueChange = { noteText = it },
                    placeholder = "输入备注内容…",
                    singleLine = false,
                    minHeight = 132.dp,
                    maxLines = 6,
                    maxLength = 2000,
                )
            }
        }

        if (linkDialogVisible) {
            EpDialog(
                title = "编辑超链接",
                onDismiss = { linkDialogVisible = false },
                width = 480.dp,
                footer = {
                    EpButton("取消", { linkDialogVisible = false }, kind = EpButtonKind.Default, dialog = true)
                    EpButton("保存", { saveLinkDialog() }, kind = EpButtonKind.Primary, dialog = true)
                },
            ) {
                Text("链接地址（http(s):// 开头）", color = palette.text2, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                EpInput(
                    value = linkUrl,
                    onValueChange = { linkUrl = it },
                    placeholder = "链接地址（http(s):// 开头）",
                )
                Spacer(Modifier.height(10.dp))
                Text("标题（可选）", color = palette.text2, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                EpInput(
                    value = linkText,
                    onValueChange = { linkText = it },
                    placeholder = "标题（可选）",
                )
            }
        }

        if (tagsDialogVisible) {
            EpDialog(
                title = "编辑标签",
                onDismiss = { tagsDialogVisible = false },
                width = 480.dp,
                footer = {
                    EpButton("取消", { tagsDialogVisible = false }, kind = EpButtonKind.Default, dialog = true)
                    EpButton("保存", { saveTagsDialog() }, kind = EpButtonKind.Primary, dialog = true)
                },
            ) {
                if (tagsList.isEmpty()) {
                    Text("暂无标签", color = palette.text3, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tagsList.forEach { tag ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.brand.copy(alpha = 0.12f))
                                    .border(1.dp, palette.brand.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                                    .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(tag, color = palette.text, fontSize = 12.sp)
                                Box(
                                    modifier = Modifier.size(18.dp).clip(CircleShape).epClickable {
                                        tagsList = tagsList.filter { it != tag }
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("×", color = palette.text2, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpInput(
                        value = tagsInput,
                        onValueChange = { tagsInput = it },
                        modifier = Modifier.weight(1f),
                        placeholder = "输入标签，回车添加",
                        onSubmit = { addTagFromInput() },
                    )
                    EpButton("添加", { addTagFromInput() }, small = true)
                }
            }
        }

        if (rollbackTarget != null) {
            EpConfirmDialog(
                title = "提示",
                message = "回滚会用该版本覆盖当前内容（当前内容会自动备份为快照），确定继续吗？",
                onDismiss = { if (!restoring) rollbackTarget = null },
                onConfirm = { rollbackTarget?.let { restoreSnapshot(it) } },
                busy = restoring,
            )
        }

        colorPick?.let { pick ->
            ToolColorPickerDialog(
                title = pick.title,
                initialHex = pick.initialHex,
                onDismiss = { colorPick = null },
                onConfirm = { hex ->
                    when (pick.target) {
                        "styleColor" -> {
                            styleColor = hex
                            applyStyleString("color", hex)
                        }
                        "styleFillColor" -> {
                            styleFillColor = hex
                            applyStyleString("fillColor", hex)
                        }
                        "styleBorderColor" -> {
                            styleBorderColor = hex
                            applyStyleString("borderColor", hex)
                        }
                        "styleLineColor" -> {
                            styleLineColor = hex
                            applyStyleString("lineColor", hex)
                        }
                        "editColor" -> editColor = hex
                    }
                    colorPick = null
                },
            )
        }
    }
}

// ---------- 编辑器局部组件 ----------

@Composable
private fun MmIconButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    content: @Composable (Color) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = CircleShape
    val tint = if (!enabled) palette.text3.copy(alpha = 0.45f) else if (active) palette.primary else palette.text
    Box(
        modifier = modifier
            .size(30.dp)
            .semantics { contentDescription = label }
            .clip(shape)
            .background(if (active) palette.primary.copy(alpha = 0.12f) else if (palette.isDark) palette.card2 else palette.card)
            .border(1.dp, if (active) palette.primary.copy(alpha = 0.5f) else palette.border, shape)
            .epClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(tint)
    }
}

@Composable
private fun MmFlatIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable (Color) -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .epClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content(if (enabled) palette.text2 else palette.text3.copy(alpha = 0.4f))
    }
}

@Composable
private fun MmMenuButton(
    text: String,
    items: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dividerBefore: String? = null,
) {
    val palette = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(shape)
                .background(palette.card)
                .border(1.dp, if (expanded) palette.leaf else palette.border, shape)
                .epClickable(enabled = enabled) { expanded = true }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text, color = if (enabled) palette.text else palette.text3, fontSize = 12.sp, maxLines = 1)
            WebGlyphIcon(WebGlyph.ChevronDown, palette.text3, size = 11.dp, strokeWidth = 1.8f)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(palette.card),
        ) {
            items.forEach { (key, label) ->
                if (dividerBefore == key) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(palette.border))
                }
                DropdownMenuItem(
                    text = { Text(label, color = palette.text, fontSize = 13.sp) },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}

@Composable
private fun MmTitleBlock(
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier.clip(RoundedCornerShape(8.dp)).epClickable(onClick = onClick).padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = title,
            color = palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        ToolGlyphIcon(ToolGlyph.EditPen, palette.text3, size = 14.dp)
    }
}

@Composable
private fun MmSwatch(
    hex: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(6.dp)
    val color = parseComposeHexColor(hex) ?: if (hex.trim().lowercase(Locale.US) == "transparent") Color.Transparent else null
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(shape)
            .background(color ?: palette.card2)
            .border(1.dp, palette.border, shape)
            .epClickable(onClick = onClick),
    )
}

@Composable
private fun MmCheckToggle(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val shape = RoundedCornerShape(4.dp)
        Box(
            modifier = Modifier
                .size(15.dp)
                .clip(shape)
                .background(if (checked) palette.primary else Color.Transparent)
                .border(1.dp, if (checked) palette.primary else palette.border, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) EpGlyphIcon(EpGlyph.Check, Color.White, size = 10.dp)
        }
        Text(label, color = palette.text, fontSize = 12.sp)
    }
}

@Composable
private fun MmFormatToggle(
    label: String,
    active: Boolean,
    bold: Boolean = false,
    italic: Boolean = false,
    underline: Boolean = false,
    strike: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(shape)
            .background(if (active) palette.brand.copy(alpha = 0.14f) else Color.Transparent)
            .border(1.dp, if (active) palette.primary else palette.border, shape)
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val decoration = when {
            underline && strike -> androidx.compose.ui.text.style.TextDecoration.combine(
                listOf(androidx.compose.ui.text.style.TextDecoration.Underline, androidx.compose.ui.text.style.TextDecoration.LineThrough),
            )
            underline -> androidx.compose.ui.text.style.TextDecoration.Underline
            strike -> androidx.compose.ui.text.style.TextDecoration.LineThrough
            else -> null
        }
        Text(
            text = label,
            color = if (active) palette.primary else palette.text,
            fontSize = 13.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            style = androidx.compose.ui.text.TextStyle(textDecoration = decoration),
        )
    }
}

@Composable
private fun MmCtxItem(
    label: String,
    disabled: Boolean = false,
    arrowOpen: Boolean? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .epClickable(enabled = !disabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (disabled) palette.text3.copy(alpha = 0.55f) else palette.text,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        if (arrowOpen != null) {
            Box(Modifier.rotate(if (arrowOpen) 180f else 0f)) {
                WebGlyphIcon(WebGlyph.ChevronDown, if (disabled) palette.text3.copy(alpha = 0.55f) else palette.text2, size = 13.dp, strokeWidth = 1.8f)
            }
        }
    }
}

@Composable
private fun MmCtxDivider() {
    val palette = LocalPalette.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp).height(1.dp).background(palette.border))
}

@Composable
private fun MmStyleSection(text: String) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.width(3.dp).height(12.dp).clip(RoundedCornerShape(2.dp)).background(palette.brand))
        Text(text, color = palette.text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MmStyleLabel(text: String) {
    val palette = LocalPalette.current
    Text(text, color = palette.text2, fontSize = 12.sp)
}
