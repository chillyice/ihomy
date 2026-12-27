package top.ihomy.app.nativeclient.features.tree

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.UUID

private data class TreeFormState(
    val id: Long? = null,
    val name: String = "",
    val gender: Int = 0,
    val birthDate: String = "",
    val photo: String = "",
    val userId: Long? = null,
    val spouseId: Long? = null,
    val fatherId: Long? = null,
    val motherId: Long? = null,
    val note: String = "",
)

private data class RelationState(
    val fromId: Long? = null,
    val toId: Long? = null,
    val option: String = "FATHER",
    val gender: Int = 0,
)

private data class UnlinkTarget(
    val fromId: Long,
    val toId: Long,
    val kind: String,
    val label: String,
)

private data class DeleteTarget(val id: Long, val name: String)

private data class TreeMenuState(val member: TreeMember? = null, val canvas: Boolean = false)

private enum class TreePickerField { ACCOUNT, SPOUSE, FATHER, MOTHER }

private data class PickerOption(val id: Long, val label: String)

private data class TreePickerState(
    val field: TreePickerField,
    val title: String,
    val options: List<PickerOption>,
    val clearLabel: String,
    val selectedId: Long?,
)

private fun relationTypeLabel(type: String): String = when (type) {
    "blood" -> "血亲"
    "affinity" -> "姻亲"
    "spouse" -> "配偶"
    else -> "无关联"
}

private fun relationTagKind(type: String): EpTagKind = when (type) {
    "blood" -> EpTagKind.Success
    "affinity", "spouse" -> EpTagKind.Warning
    else -> EpTagKind.Info
}

private fun kinshipPathLabel(result: Kinship): String {
    if (result.chain.size < 2) return ""
    return result.chain.joinToString("的") { kinshipLabel(it) }
}

/**
 * 家谱面板(对应 Web /tree,实际挂在「家庭成员」的 tree 页签):
 * 关系图谱 + 点选两位成员算称谓 + 成员编辑 + 从家庭成员导入 + 长按建立/解除关系。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TreeScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenMembers: () -> Unit = onBack,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var members by remember { mutableStateOf<List<TreeMember>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<TreeAccount>>(emptyList()) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var selectedIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var connectFrom by remember { mutableStateOf<Long?>(null) }
    var menuState by remember { mutableStateOf<TreeMenuState?>(null) }

    var editorVisible by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(TreeFormState()) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }

    var relDialogVisible by remember { mutableStateOf(false) }
    var rel by remember { mutableStateOf(RelationState()) }
    var relSaving by remember { mutableStateOf(false) }
    var pendingLink by remember { mutableStateOf<RelationPayload?>(null) }
    var replaceMessage by remember { mutableStateOf("") }

    var unlinkTarget by remember { mutableStateOf<UnlinkTarget?>(null) }
    var unlinking by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }
    var deleting by remember { mutableStateOf(false) }

    var importVisible by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importIds by remember { mutableStateOf<List<Long>>(emptyList()) }

    var picker by remember { mutableStateOf<TreePickerState?>(null) }
    var pickerKeyword by remember { mutableStateOf("") }

    val graph = remember(members) { buildFamilyGraph(members) }
    val linkedUserIds = remember(members) {
        members.mapNotNull { it.userId }.filter { it != 0L }.toSet()
    }
    val unlinkedAccounts = remember(accounts, linkedUserIds) {
        accounts.filter { it.id !in linkedUserIds }
    }
    val otherMembers = remember(members, form.id) {
        members.filter { it.id != form.id }
    }
    val linkableAccounts = remember(accounts, linkedUserIds, form.userId) {
        accounts.filter { it.id !in linkedUserIds || it.id == form.userId }
    }
    val mutual = remember(members, selectedIds) {
        if (selectedIds.size == 2) {
            computeMutualKinship(members, selectedIds[0], selectedIds[1])
        } else {
            null
        }
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun nameOf(id: Long?): String {
        if (id == null) return ""
        return members.firstOrNull { it.id == id }?.name.orEmpty()
    }

    fun openEditor(member: TreeMember?) {
        form = if (member == null) {
            TreeFormState()
        } else {
            TreeFormState(
                id = member.id,
                name = member.name,
                gender = member.gender,
                birthDate = member.birthDate.orEmpty(),
                photo = member.photo.orEmpty(),
                userId = member.userId?.takeIf { it != 0L },
                spouseId = member.spouseId?.takeIf { it != 0L },
                fatherId = member.fatherId?.takeIf { it != 0L },
                motherId = member.motherId?.takeIf { it != 0L },
                note = member.note.orEmpty(),
            )
        }
        editorVisible = true
    }

    // 选家庭成员账号时,空着的姓名/照片/性别/生日自动带出,减少重复录入
    fun applyAccount(accountId: Long) {
        val account = accounts.firstOrNull { it.id == accountId } ?: return
        var next = form.copy(userId = account.id)
        if (next.name.trim().isEmpty()) next = next.copy(name = account.displayName)
        if (next.photo.isBlank()) next = next.copy(photo = account.avatar.orEmpty())
        val gender = account.gender
        if (next.gender == 0 && gender != null && gender != 0) next = next.copy(gender = gender)
        if (next.birthDate.isBlank() && !account.birthday.isNullOrBlank()) {
            next = next.copy(birthDate = account.birthday.orEmpty().take(10))
        }
        form = next
    }

    fun openPicker(field: TreePickerField) {
        pickerKeyword = ""
        picker = when (field) {
            TreePickerField.ACCOUNT -> TreePickerState(
                field = field,
                title = "关联账号",
                options = linkableAccounts.map { PickerOption(it.id, it.displayName) },
                clearLabel = "清除选择",
                selectedId = form.userId,
            )
            TreePickerField.SPOUSE -> TreePickerState(
                field = field,
                title = "配偶",
                options = otherMembers.map { PickerOption(it.id, it.name) },
                clearLabel = "清除选择",
                selectedId = form.spouseId,
            )
            TreePickerField.FATHER -> TreePickerState(
                field = field,
                title = "父亲",
                options = otherMembers.map { PickerOption(it.id, it.name) },
                clearLabel = "清除选择",
                selectedId = form.fatherId,
            )
            TreePickerField.MOTHER -> TreePickerState(
                field = field,
                title = "母亲",
                options = otherMembers.map { PickerOption(it.id, it.name) },
                clearLabel = "清除选择",
                selectedId = form.motherId,
            )
        }
    }

    fun applyPickedField(field: TreePickerField, id: Long?) {
        when (field) {
            TreePickerField.ACCOUNT -> if (id == null) {
                form = form.copy(userId = null)
            } else {
                applyAccount(id)
            }
            TreePickerField.SPOUSE -> form = form.copy(spouseId = id)
            TreePickerField.FATHER -> form = form.copy(fatherId = id)
            TreePickerField.MOTHER -> form = form.copy(motherId = id)
        }
    }

    fun save() {
        val cleanName = form.name.trim()
        if (cleanName.isEmpty()) {
            toast("请填写姓名")
            return
        }
        if (saving) return
        saving = true
        val editingId = form.id
        val payload = TreeMemberPayload(
            name = cleanName,
            gender = form.gender,
            birthDate = form.birthDate.trim().takeIf { it.isNotEmpty() },
            photo = form.photo.trim().takeIf { it.isNotEmpty() },
            userId = form.userId,
            spouseId = form.spouseId,
            fatherId = form.fatherId,
            motherId = form.motherId,
            note = form.note.takeIf { it.isNotEmpty() },
        )
        scope.launch {
            try {
                if (editingId != null) {
                    env.api.put<Unit, TreeMemberPayload>("/tree/$editingId", payload)
                } else {
                    env.api.post<Unit, TreeMemberPayload>("/tree", payload)
                }
                toast("已保存")
                editorVisible = false
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun unlinkItemsOf(member: TreeMember): List<UnlinkTarget> {
        val list = mutableListOf<UnlinkTarget>()
        val fatherId = member.fatherId
        if (fatherId != null && fatherId != 0L) {
            list.add(UnlinkTarget(fatherId, member.id, "FATHER", "父亲 · ${nameOf(fatherId)}"))
        }
        val motherId = member.motherId
        if (motherId != null && motherId != 0L) {
            list.add(UnlinkTarget(motherId, member.id, "MOTHER", "母亲 · ${nameOf(motherId)}"))
        }
        val spouseId = member.spouseId
        if (spouseId != null && spouseId != 0L) {
            list.add(UnlinkTarget(member.id, spouseId, "SPOUSE", "配偶 · ${nameOf(spouseId)}"))
        }
        return list
    }

    fun confirmDelete() {
        val target = deleteTarget ?: return
        if (deleting) return
        deleting = true
        scope.launch {
            try {
                env.api.delete<Unit>("/tree/${target.id}")
                toast("已删除")
                editorVisible = false
                selectedIds = selectedIds.filter { it != target.id }
                if (connectFrom == target.id) connectFrom = null
                deleteTarget = null
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                deleting = false
            }
        }
    }

    fun confirmUnlink() {
        val target = unlinkTarget ?: return
        if (unlinking) return
        unlinking = true
        scope.launch {
            try {
                env.api.delete<Unit>(
                    "/tree/relation",
                    mapOf(
                        "fromId" to target.fromId.toString(),
                        "toId" to target.toId.toString(),
                        "kind" to target.kind,
                    ),
                )
                toast("关系已解除")
                unlinkTarget = null
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "解除关系失败")
            } finally {
                unlinking = false
            }
        }
    }

    fun doLink(payload: RelationPayload) {
        if (relSaving) return
        relSaving = true
        scope.launch {
            try {
                env.api.post<Unit, TreeRelationRequest>(
                    "/tree/relation",
                    TreeRelationRequest(fromId = payload.fromId, toId = payload.toId, kind = payload.kind),
                )
                toast("关系已保存")
                relDialogVisible = false
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存关系失败")
            } finally {
                relSaving = false
            }
        }
    }

    fun openRelation(fromId: Long, toId: Long) {
        connectFrom = null
        if (fromId == toId) return
        val target = members.firstOrNull { it.id == toId }
        val source = members.firstOrNull { it.id == fromId }
        val option = when {
            target?.fatherId == fromId -> "FATHER"
            target?.motherId == fromId -> "MOTHER"
            source?.spouseId == toId || target?.spouseId == fromId -> "SPOUSE"
            else -> "FATHER"
        }
        rel = RelationState(fromId = fromId, toId = toId, option = option, gender = 0)
        relDialogVisible = true
    }

    // 目标已有父亲/母亲时先确认再覆盖(另一侧不动)
    fun trySubmitRelation() {
        if (relSaving) return
        val fromId = rel.fromId ?: return
        val toId = rel.toId ?: return
        if (fromId == toId) return
        val target = members.firstOrNull { it.id == toId } ?: return
        val needGender = rel.option == "CHILD" && target.gender != 1 && target.gender != 2
        val payload = if (rel.option == "CHILD" && needGender) {
            RelationPayload(
                fromId = toId,
                toId = fromId,
                kind = if (rel.gender == 2) "MOTHER" else "FATHER",
            )
        } else {
            relationPayload(fromId, toId, rel.option, members)?.payload
        } ?: return
        if (payload.kind == "FATHER" || payload.kind == "MOTHER") {
            val child = members.firstOrNull { it.id == payload.toId }
            if (child != null) {
                val currentId = if (payload.kind == "FATHER") child.fatherId else child.motherId
                if (currentId != null && currentId != 0L && currentId != payload.fromId) {
                    val role = if (payload.kind == "FATHER") "父亲" else "母亲"
                    replaceMessage =
                        "${child.name} 已有${role}「${nameOf(currentId)}」，是否替换为「${nameOf(payload.fromId)}」？"
                    pendingLink = payload
                    return
                }
            }
        }
        doLink(payload)
    }

    fun doImport() {
        if (importIds.isEmpty() || importing) return
        val ids = importIds.toList()
        importing = true
        scope.launch {
            try {
                val data = env.api.post<TreeImportResult, TreeImportRequest>(
                    "/tree/import-members",
                    TreeImportRequest(userIds = ids),
                )
                toast("已导入 ${data.count} 位成员")
                importVisible = false
                importIds = emptyList()
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "导入失败")
            } finally {
                importing = false
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || uploading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            var temp: File? = null
            try {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val ext = when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val part = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "tree_${UUID.randomUUID()}.$ext")
                    temp = file
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        "photo.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val uploaded = env.api.postMultipart<UploadResult>("/file/upload", listOf(part))
                form = form.copy(photo = uploaded.url)
            } catch (_: Exception) {
                toast("照片上传失败")
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                uploading = false
            }
        }
    }

    LaunchedEffect(refreshKey) {
        if (!env.session.isLoggedIn) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            members = env.api.get<List<TreeMember>>("/tree/list")
        } catch (e: Exception) {
            val message = (e as? ApiError)?.userMessage ?: "加载失败"
            error = message
            if (members.isNotEmpty()) toast(message)
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        if (!env.session.isLoggedIn) return@LaunchedEffect
        try {
            accounts = env.api.get<List<TreeAccount>>("/member/list")
        } catch (_: Exception) {
            accounts = emptyList()
        }
    }

    LaunchedEffect(members) {
        val existing = members.map { it.id }.toSet()
        if (selectedIds.any { it !in existing }) {
            selectedIds = selectedIds.filter { it in existing }
        }
        val cf = connectFrom
        if (cf != null && cf !in existing) connectFrom = null
    }

    EpScaffold(
        title = "家庭成员",
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        EpTabs(
            tabs = listOf("members" to "成员列表", "tree" to "家谱"),
            selected = "tree",
            onSelect = { if (it == "members") onOpenMembers() },
        )
        when {
            !env.session.isLoggedIn -> EmptyState("登录后即可查看家庭家谱")
            loading && members.isEmpty() && error == null -> LoadingState()
            error != null && members.isEmpty() -> ErrorState(
                message = error ?: "加载失败",
                onRetry = { refreshKey++ },
            )
            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 页头:提示 + 从家庭成员导入 / 添加成员
                    if (isTablet) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                TreeHeadText(graph.stats.orphanLinks)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                EpTabletToolbarActions(
                                    title = "家谱",
                                    webPath = null,
                                    onOpenWeb = null,
                                    onRefresh = { refreshKey++ },
                                )
                                if (unlinkedAccounts.isNotEmpty()) {
                                    EpButton(
                                        text = "从家庭成员导入",
                                        onClick = {
                                            importIds = emptyList()
                                            importVisible = true
                                        },
                                    )
                                }
                                EpButton(
                                    text = "添加成员",
                                    onClick = { openEditor(null) },
                                    kind = EpButtonKind.Primary,
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            TreeHeadText(graph.stats.orphanLinks)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (unlinkedAccounts.isNotEmpty()) {
                                    EpButton(
                                        text = "从家庭成员导入",
                                        onClick = {
                                            importIds = emptyList()
                                            importVisible = true
                                        },
                                    )
                                }
                                EpButton(
                                    text = "添加成员",
                                    onClick = { openEditor(null) },
                                    kind = EpButtonKind.Primary,
                                )
                            }
                        }
                    }

                    // 图例
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(26.dp)
                                    .height(3.dp)
                                    .background(Color(0xFFE85D75)),
                            )
                            Text("夫妻", color = palette.text2, fontSize = 12.sp)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(26.dp)
                                    .height(2.dp)
                                    .background(palette.primary),
                            )
                            Text("亲子", color = palette.text2, fontSize = 12.sp)
                        }
                        Text(
                            text = "悬停或选中成员时，只高亮与 TA 相关的关系线",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.alpha(0.75f),
                        )
                    }

                    FamilyTreeGraph(
                        members = members,
                        graph = graph,
                        selected = selectedIds,
                        connectFrom = connectFrom,
                        onToggle = { id ->
                            if (connectFrom == null) {
                                selectedIds = if (selectedIds.contains(id)) {
                                    selectedIds.filter { it != id }
                                } else {
                                    (selectedIds + id).takeLast(2)
                                }
                            }
                        },
                        onEdit = { openEditor(it) },
                        onNodeMenu = { member ->
                            connectFrom = null
                            menuState = TreeMenuState(member = member)
                        },
                        onCanvasMenu = {
                            connectFrom = null
                            menuState = TreeMenuState(canvas = true)
                        },
                        onCanvasTap = {
                            if (connectFrom != null) connectFrom = null
                        },
                        onLinkRequest = { from, to -> openRelation(from, to) },
                        onStartConnect = { id -> connectFrom = id },
                    )

                    // 称谓卡:点选两人后计算双向称谓与推导路径
                    val cardShape = RoundedCornerShape(12.dp)
                    val cardActive = selectedIds.size == 2
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(palette.card, cardShape)
                            .then(
                                if (cardActive) {
                                    Modifier.border(1.dp, lerp(palette.border, palette.brand, 0.45f), cardShape)
                                } else {
                                    Modifier.dashedBorder(palette.border, 12.dp)
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            selectedIds.isEmpty() -> Text(
                                text = "点击任意两位成员，查看彼此的称谓",
                                color = palette.text2,
                                fontSize = 13.sp,
                            )
                            selectedIds.size == 1 -> Text(
                                text = "已选中「${nameOf(selectedIds[0])}」，再点一位成员查看称谓",
                                color = palette.text2,
                                fontSize = 13.sp,
                            )
                            else -> {
                                val m = mutual
                                if (m != null) {
                                    val aName = nameOf(selectedIds[0])
                                    val bName = nameOf(selectedIds[1])
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = aName,
                                            color = palette.text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(text = "→", color = palette.text2, fontSize = 13.sp)
                                        Text(
                                            text = bName,
                                            color = palette.text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        EpTag(
                                            text = relationTypeLabel(m.aToB.type),
                                            kind = relationTagKind(m.aToB.type),
                                            plain = true,
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        KinTermBlock(a = aName, b = bName, result = m.aToB)
                                        KinTermBlock(a = bName, b = aName, result = m.bToA)
                                    }
                                    if (m.aToB.code == "none") {
                                        Text(
                                            text = "两人在图谱中还没有可连通的关系，可编辑成员补上父/母/配偶。",
                                            color = palette.warning,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = if (isTablet) Alignment.CenterEnd else Alignment.CenterStart,
                                    ) {
                                        EpButton(
                                            text = "清除选择",
                                            onClick = { selectedIds = emptyList() },
                                            kind = EpButtonKind.Text,
                                            small = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 长按画布/节点的菜单(移动端用弹窗代替定位右键菜单)
    val menu = menuState
    if (menu != null) {
        EpDialog(
            title = menu.member?.name ?: "家谱",
            onDismiss = { menuState = null },
            width = 340.dp,
        ) {
            val member = menu.member
            if (member == null) {
                TreeMenuRow(
                    text = "新增成员",
                    onClick = {
                        menuState = null
                        openEditor(null)
                    },
                )
            } else {
                TreeMenuRow(
                    text = "编辑资料",
                    onClick = {
                        menuState = null
                        openEditor(member)
                    },
                )
                TreeMenuRow(
                    text = "连接到…",
                    onClick = {
                        menuState = null
                        connectFrom = member.id
                    },
                )
                val unlinks = unlinkItemsOf(member)
                if (unlinks.isNotEmpty()) {
                    Text(
                        text = "解除关系",
                        color = palette.text3,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                    for (item in unlinks) {
                        TreeMenuRow(
                            text = item.label,
                            onClick = {
                                menuState = null
                                unlinkTarget = item
                            },
                        )
                    }
                }
                TreeMenuRow(
                    text = "删除成员",
                    danger = true,
                    onClick = {
                        menuState = null
                        deleteTarget = DeleteTarget(id = member.id, name = member.name)
                    },
                )
            }
        }
    }

    // 关系选择:A 是 B 的什么;子女按 B 的性别展开
    if (relDialogVisible) {
        val aName = nameOf(rel.fromId)
        val bName = nameOf(rel.toId)
        val relTarget = members.firstOrNull { it.id == rel.toId }
        val needGender = rel.option == "CHILD" && relTarget?.gender != 1 && relTarget?.gender != 2
        EpDialog(
            title = "选择关系",
            onDismiss = { if (!relSaving) relDialogVisible = false },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "交换方向",
                    onClick = {
                        if (!relSaving) {
                            rel = rel.copy(fromId = rel.toId, toId = rel.fromId, gender = 0)
                        }
                    },
                    kind = EpButtonKind.Default,
                    enabled = !relSaving,
                    dialog = true,
                )
                Spacer(Modifier.weight(1f))
                EpButton(
                    text = "取消",
                    onClick = { if (!relSaving) relDialogVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !relSaving,
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = { trySubmitRelation() },
                    kind = EpButtonKind.Primary,
                    enabled = !relSaving && !(needGender && rel.gender == 0),
                    loading = relSaving,
                    dialog = true,
                )
            },
        ) {
            Text(
                text = "$aName 与 $bName 的关系",
                color = palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EpRadio(
                    label = "$aName 是 $bName 的父亲",
                    selected = rel.option == "FATHER",
                    onClick = { if (!relSaving) rel = rel.copy(option = "FATHER") },
                    enabled = !relSaving,
                )
                EpRadio(
                    label = "$aName 是 $bName 的母亲",
                    selected = rel.option == "MOTHER",
                    onClick = { if (!relSaving) rel = rel.copy(option = "MOTHER") },
                    enabled = !relSaving,
                )
                EpRadio(
                    label = "$aName 与 $bName 是配偶",
                    selected = rel.option == "SPOUSE",
                    onClick = { if (!relSaving) rel = rel.copy(option = "SPOUSE") },
                    enabled = !relSaving,
                )
                EpRadio(
                    label = "$aName 是 $bName 的子女",
                    selected = rel.option == "CHILD",
                    onClick = { if (!relSaving) rel = rel.copy(option = "CHILD") },
                    enabled = !relSaving,
                )
            }
            if (needGender) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .dashedBorder(palette.border, 10.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "请选择「$bName」的性别",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EpRadio(
                            label = "男",
                            selected = rel.gender == 1,
                            onClick = { if (!relSaving) rel = rel.copy(gender = 1) },
                            enabled = !relSaving,
                        )
                        EpRadio(
                            label = "女",
                            selected = rel.gender == 2,
                            onClick = { if (!relSaving) rel = rel.copy(gender = 2) },
                            enabled = !relSaving,
                        )
                    }
                }
            }
        }
    }

    // 成员编辑:新增/编辑共用;配偶/父亲/母亲从本家庭已有成员中选择
    if (editorVisible) {
        val accountName = accounts.firstOrNull { it.id == form.userId }?.displayName.orEmpty()
        EpDialog(
            title = if (form.id != null) "编辑成员" else "添加成员",
            onDismiss = { if (!saving && !uploading) editorVisible = false },
            width = 480.dp,
            footer = {
                if (form.id != null) {
                    EpButton(
                        text = "删除",
                        onClick = {
                            form.id?.let { id ->
                                deleteTarget = DeleteTarget(id = id, name = form.name)
                            }
                        },
                        kind = EpButtonKind.Danger,
                        plain = true,
                        enabled = !saving && !uploading,
                        dialog = true,
                    )
                }
                EpButton(
                    text = "取消",
                    onClick = { editorVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !saving && !uploading,
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = { save() },
                    kind = EpButtonKind.Primary,
                    enabled = !saving && !uploading,
                    loading = saving,
                    dialog = true,
                )
            },
        ) {
            EpField("姓名") {
                EpInput(
                    value = form.name,
                    onValueChange = { form = form.copy(name = it) },
                    placeholder = "输入姓名",
                )
            }
            EpField("性别") {
                FlowRow {
                    EpRadio(
                        label = "未知",
                        selected = form.gender == 0,
                        onClick = { form = form.copy(gender = 0) },
                    )
                    EpRadio(
                        label = "男",
                        selected = form.gender == 1,
                        onClick = { form = form.copy(gender = 1) },
                    )
                    EpRadio(
                        label = "女",
                        selected = form.gender == 2,
                        onClick = { form = form.copy(gender = 2) },
                    )
                }
            }
            EpField("出生日期") {
                EpInput(
                    value = form.birthDate,
                    onValueChange = { form = form.copy(birthDate = it) },
                    placeholder = "YYYY-MM-DD",
                )
            }
            EpField("照片") {
                PhotoUploadControls(
                    isTablet = isTablet,
                    photo = form.photo,
                    uploading = uploading,
                    onUpload = { if (!uploading) photoPicker.launch("image/*") },
                    onRemove = { form = form.copy(photo = "") },
                )
            }
            EpField("关联账号") {
                TreeSelectField(
                    value = accountName,
                    placeholder = "不关联（仅家谱记录）",
                    onClick = { openPicker(TreePickerField.ACCOUNT) },
                    onClear = { form = form.copy(userId = null) },
                )
            }
            EpField("配偶") {
                TreeSelectField(
                    value = nameOf(form.spouseId),
                    placeholder = "",
                    onClick = { openPicker(TreePickerField.SPOUSE) },
                    onClear = { form = form.copy(spouseId = null) },
                )
            }
            EpField("父亲") {
                TreeSelectField(
                    value = nameOf(form.fatherId),
                    placeholder = "",
                    onClick = { openPicker(TreePickerField.FATHER) },
                    onClear = { form = form.copy(fatherId = null) },
                )
            }
            EpField("母亲") {
                TreeSelectField(
                    value = nameOf(form.motherId),
                    placeholder = "",
                    onClick = { openPicker(TreePickerField.MOTHER) },
                    onClear = { form = form.copy(motherId = null) },
                )
            }
            EpField("备注") {
                EpInput(
                    value = form.note,
                    onValueChange = { form = form.copy(note = it) },
                    placeholder = "生平、职业、趣事…",
                    singleLine = false,
                    maxLines = 2,
                )
            }
        }
    }

    // 从家庭成员导入:把未进入家谱的账号一键建成家谱人物
    if (importVisible) {
        val allSelected = unlinkedAccounts.isNotEmpty() && unlinkedAccounts.all { it.id in importIds }
        EpDialog(
            title = "导入家庭成员",
            onDismiss = { if (!importing) importVisible = false },
            width = 440.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { if (!importing) importVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !importing,
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = { doImport() },
                    kind = EpButtonKind.Primary,
                    enabled = !importing && importIds.isNotEmpty(),
                    loading = importing,
                    dialog = true,
                )
            },
        ) {
            Text(
                text = "勾选尚未进入家谱的家庭成员，导入后可在图谱里继续补全父/母/配偶关系。",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            if (unlinkedAccounts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .epClickable(enabled = !importing) {
                            importIds = if (allSelected) emptyList() else unlinkedAccounts.map { it.id }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TreeCheckbox(checked = allSelected)
                    Text(
                        text = "全选",
                        color = palette.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (u in unlinkedAccounts) {
                        val checked = importIds.contains(u.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .epClickable(enabled = !importing) {
                                    importIds = if (checked) {
                                        importIds.filter { it != u.id }
                                    } else {
                                        importIds + u.id
                                    }
                                }
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TreeCheckbox(checked = checked)
                            Avatar(name = u.displayName, avatarUrl = u.avatar, size = 26.dp)
                            Text(
                                text = u.displayName,
                                color = palette.text,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            } else {
                EmptyState("家庭成员都已在家谱中")
            }
        }
    }

    // 选择器弹窗:关联账号 / 配偶 / 父亲 / 母亲共用
    val currentPicker = picker
    if (currentPicker != null) {
        val keyword = pickerKeyword.trim()
        val options = if (keyword.isEmpty()) {
            currentPicker.options
        } else {
            currentPicker.options.filter { it.label.contains(keyword, ignoreCase = true) }
        }
        EpDialog(
            title = currentPicker.title,
            onDismiss = { picker = null },
            width = 420.dp,
        ) {
            EpInput(
                value = pickerKeyword,
                onValueChange = { pickerKeyword = it },
                placeholder = "搜索",
                clearable = true,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            PickerRow(
                label = currentPicker.clearLabel,
                selected = currentPicker.selectedId == null,
                onClick = {
                    applyPickedField(currentPicker.field, null)
                    picker = null
                },
            )
            for (option in options) {
                PickerRow(
                    label = option.label,
                    selected = currentPicker.selectedId == option.id,
                    onClick = {
                        applyPickedField(currentPicker.field, option.id)
                        picker = null
                    },
                )
            }
            if (options.isEmpty()) {
                Text(
                    text = "没有匹配的选项",
                    color = palette.text3,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }

    // 覆盖已有父亲/母亲的确认
    val pending = pendingLink
    if (pending != null) {
        EpConfirmDialog(
            title = "提示",
            message = replaceMessage,
            onDismiss = { if (!relSaving) pendingLink = null },
            onConfirm = {
                pendingLink = null
                doLink(pending)
            },
            busy = relSaving,
        )
    }

    val unlinkingTarget = unlinkTarget
    if (unlinkingTarget != null) {
        EpConfirmDialog(
            title = "提示",
            message = "确定解除「${unlinkingTarget.label}」的关系吗？",
            onDismiss = { if (!unlinking) unlinkTarget = null },
            onConfirm = { confirmUnlink() },
            busy = unlinking,
        )
    }

    val deletingTarget = deleteTarget
    if (deletingTarget != null) {
        EpConfirmDialog(
            title = "提示",
            message = "确定删除该成员吗？其父/母/配偶关联也会被清除",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = { confirmDelete() },
            busy = deleting,
        )
    }
}

@Composable
private fun TreeHeadText(orphanLinks: Int) {
    val palette = LocalPalette.current
    Column {
        Text(
            text = "点击任意两位成员，可查看彼此的称谓；点卡片右上角铅笔编辑资料与关系。",
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 19.sp,
        )
        if (orphanLinks > 0) {
            Text(
                text = "有 $orphanLinks 条关系指向已不存在的人，请编辑相关成员修正。",
                color = palette.warning,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun KinTermBlock(a: String, b: String, result: Kinship) {
    val palette = LocalPalette.current
    val path = kinshipPathLabel(result)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "$a 称呼 $b",
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = kinshipLabel(result.code),
                color = palette.primary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
        }
        if (path.isNotEmpty()) {
            Text(
                text = path,
                color = palette.text2.copy(alpha = 0.8f),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun TreeMenuRow(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
    ) {
        Text(
            text = text,
            color = if (danger) palette.danger else palette.text,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun TreeSelectField(
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    onClear: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val bg = palette.card
    val borderColor = palette.border
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = value.ifBlank { placeholder },
            color = if (value.isBlank()) palette.text3 else palette.text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value.isNotBlank()) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .epClickable { onClear() },
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "✕", color = palette.text3, fontSize = 11.sp)
            }
        } else {
            EpGlyphIcon(glyph = EpGlyph.ArrowDown, tint = palette.text3, size = 12.dp)
        }
    }
}

@Composable
private fun PickerRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) palette.brand.copy(alpha = 0.08f) else Color.Transparent, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = if (selected) palette.brand else palette.text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            EpGlyphIcon(glyph = EpGlyph.Check, tint = palette.brand, size = 13.dp)
        }
    }
}

@Composable
private fun TreeCheckbox(checked: Boolean) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(shape)
            .background(if (checked) palette.brand else Color.Transparent, shape)
            .border(1.dp, if (checked) palette.brand else palette.text3.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            EpGlyphIcon(glyph = EpGlyph.Check, tint = Color.White, size = 11.dp)
        }
    }
}

@Composable
private fun PhotoUploadControls(
    isTablet: Boolean,
    photo: String,
    uploading: Boolean,
    onUpload: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalPalette.current
    val previewUrl = AppConfig.fileUrl(photo)
    if (isTablet) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EpButton(
                text = "上传照片",
                onClick = onUpload,
                loading = uploading,
                enabled = !uploading,
            )
            if (previewUrl != null) {
                AsyncImage(
                    model = previewUrl,
                    contentDescription = "照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .border(1.dp, palette.border, CircleShape),
                )
            }
            if (photo.isNotBlank()) {
                EpButton(
                    text = "移除",
                    onClick = onRemove,
                    kind = EpButtonKind.DangerText,
                    small = true,
                )
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EpButton(
                text = "上传照片",
                onClick = onUpload,
                loading = uploading,
                enabled = !uploading,
            )
            if (previewUrl != null) {
                AsyncImage(
                    model = previewUrl,
                    contentDescription = "照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .border(1.dp, palette.border, CircleShape),
                )
            }
            if (photo.isNotBlank()) {
                EpButton(
                    text = "移除",
                    onClick = onRemove,
                    kind = EpButtonKind.DangerText,
                    small = true,
                )
            }
        }
    }
}
