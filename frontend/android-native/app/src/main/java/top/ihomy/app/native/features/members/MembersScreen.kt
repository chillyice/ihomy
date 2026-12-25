package top.ihomy.app.nativeclient.features.members

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.net.ApiError
import java.net.URLEncoder

/**
 * 成员管理原生页:1:1 移植 Member.vue。
 * 成员列表 / 角色调整 / 移出 + OWNER 专属的邀请码、入家申请审核、搜索与凭码加入新家庭。
 */
@Composable
fun MembersScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val goHome = LocalGoHome.current
    val isOwner = env.session.isOwner
    val myId = env.session.currentUserSnapshot()?.id

    var activeTab by remember { mutableStateOf("members") }
    var members by remember { mutableStateOf<List<MemberItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var inviteCodes by remember { mutableStateOf<List<InviteCode>>(emptyList()) }
    var inviteRole by remember { mutableStateOf("MEMBER") }
    var inviteGenerating by remember { mutableStateOf(false) }
    var applies by remember { mutableStateOf<List<ApplyItem>>(emptyList()) }
    var changingRoleId by remember { mutableStateOf<Long?>(null) }
    var handlingApplyId by remember { mutableStateOf<Long?>(null) }
    var removeTarget by remember { mutableStateOf<MemberItem?>(null) }

    var searchVisible by remember { mutableStateOf(false) }
    var keyword by remember { mutableStateOf("") }
    var searchLoading by remember { mutableStateOf(false) }
    var searchResult by remember { mutableStateOf<List<FamilySearchItem>>(emptyList()) }
    var applyingIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var joinCode by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun loadMembers() {
        loading = true
        loadError = false
        try {
            if (isOwner) {
                coroutineScope {
                    val membersDeferred = async { env.api.get<List<MemberItem>>("/member/list") }
                    val invitesDeferred = async { env.api.get<List<InviteCode>>("/member/invite") }
                    val appliesDeferred = async { env.api.get<List<ApplyItem>>("/family/apply/list") }
                    members = membersDeferred.await()
                    inviteCodes = invitesDeferred.await()
                    applies = appliesDeferred.await()
                }
            } else {
                members = env.api.get<List<MemberItem>>("/member/list")
                inviteCodes = emptyList()
                applies = emptyList()
            }
        } catch (e: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(refreshKey, isOwner) {
        loadMembers()
    }

    fun genInvite() {
        if (inviteGenerating) return
        inviteGenerating = true
        scope.launch {
            try {
                val data = env.api.post<InviteCreated, RoleRequest>(
                    "/member/invite",
                    RoleRequest(roleCode = inviteRole.ifBlank { "MEMBER" }),
                )
                toast("邀请码已生成：${data.code}")
                inviteCodes = env.api.get<List<InviteCode>>("/member/invite")
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "生成邀请码失败")
            } finally {
                inviteGenerating = false
            }
        }
    }

    fun copyInviteLink(code: String) {
        val encoded = try {
            URLEncoder.encode(code, "UTF-8")
        } catch (e: Exception) {
            code
        }
        val url = "${AppConfig.webOrigin}/login?invite=$encoded"
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("invite", url))
                toast("已复制注册链接，发给家人打开即可注册加入")
            }
        } catch (e: Exception) {
            toast("复制失败")
        }
    }

    fun changeRole(member: MemberItem, roleCode: String) {
        if (member.roleCode == roleCode || changingRoleId != null) return
        changingRoleId = member.id
        scope.launch {
            try {
                env.api.put<Unit, RoleRequest>("/member/${member.id}/role", RoleRequest(roleCode = roleCode))
                members = members.map { if (it.id == member.id) it.copy(roleCode = roleCode) else it }
                toast("角色已更新")
            } catch (e: Exception) {
                toast("角色更新失败")
            } finally {
                changingRoleId = null
            }
        }
    }

    fun removeMember(member: MemberItem) {
        scope.launch {
            try {
                env.api.delete<Unit>("/member/${member.id}")
                toast("已移出")
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "移出失败")
            }
        }
    }

    fun handleApply(apply: ApplyItem, action: String) {
        if (handlingApplyId != null) return
        handlingApplyId = apply.id
        scope.launch {
            try {
                env.api.put<Unit>("/family/apply/${apply.id}?action=$action")
                toast(if (action == "approve") "已通过，对方已加入家庭" else "已拒绝")
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作失败，请稍后重试")
            } finally {
                handlingApplyId = null
            }
        }
    }

    fun openSearch() {
        keyword = ""
        searchResult = emptyList()
        searchVisible = true
    }

    fun doSearch() {
        val kw = keyword.trim()
        if (kw.isEmpty() || searchLoading) return
        searchLoading = true
        scope.launch {
            try {
                searchResult = env.api.get<List<FamilySearchItem>>("/family/search", mapOf("keyword" to kw))
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "搜索失败")
            } finally {
                searchLoading = false
            }
        }
    }

    fun applyFamily(family: FamilySearchItem) {
        if (family.joined || family.pending || applyingIds.contains(family.id)) return
        applyingIds = applyingIds + family.id
        scope.launch {
            try {
                env.api.post<Unit, ApplyBody>("/family/apply", ApplyBody(familyId = family.id, message = ""))
                toast("申请已提交，等待家长审核")
                searchResult = searchResult.map { if (it.id == family.id) it.copy(pending = true) else it }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "申请失败")
            } finally {
                applyingIds = applyingIds - family.id
            }
        }
    }

    fun joinByCode() {
        val code = joinCode.trim()
        if (code.isEmpty() || joining) return
        joining = true
        scope.launch {
            try {
                env.api.post<Unit, JoinBody>("/auth/join", JoinBody(inviteCode = code))
                toast("已加入家庭，可在页眉「切换家庭」里切换到新家庭")
                joinCode = ""
                searchVisible = false
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "加入失败")
            } finally {
                joining = false
            }
        }
    }

    val isTablet = device.isTablet

    Column(
        modifier = if (isTablet) Modifier.fillMaxSize() else Modifier.fillMaxSize().paperGround(palette),
    ) {
        if (!isTablet) {
            PageHeader(
                title = "家庭成员",
                subtitle = if (members.isNotEmpty()) "共 ${members.size} 位成员" else null,
                onBack = onBack,
                actions = {
                    HeaderTextAction("管理", palette.text2) { onOpenWeb("/member", "成员管理") }
                    HeaderIconAction { refreshKey++ }
                },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .then(
                        if (isTablet) {
                            Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
                        } else {
                            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                        },
                    ),
                horizontalAlignment = if (isTablet) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                Column(
                    modifier = Modifier.then(
                        if (isTablet) Modifier.widthIn(max = 1100.dp).fillMaxWidth() else Modifier.fillMaxWidth(),
                    ),
                ) {
                    if (isTablet && !palette.isWarm) {
                        WebBreadcrumb(
                            label = "家庭成员",
                            onHome = { (goHome ?: onBack)() },
                        )
                    }

                    if (activeTab == "members") {
                        WebToolbar {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isTablet) {
                                    HeaderTextAction("管理", palette.text2) { onOpenWeb("/member", "成员管理") }
                                    Spacer(Modifier.width(4.dp))
                                    HeaderIconAction { refreshKey++ }
                                }
                                Spacer(Modifier.weight(1f))
                                ToolbarRight {
                                    WebButton(
                                        text = "加入新家庭",
                                        onClick = { openSearch() },
                                        kind = WebButtonKind.Primary,
                                    )
                                }
                            }
                        }
                    }

                    WebTabs(
                        tabs = listOf("members" to "成员列表", "tree" to "家谱"),
                        selected = activeTab,
                        onSelect = { activeTab = it },
                    )

                    if (activeTab == "tree") {
                        WebCard {
                            Text(
                                text = "家谱",
                                color = palette.text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "家谱图谱请在网页版中查看与编辑。",
                                color = palette.text2,
                                fontSize = 14.sp,
                                lineHeight = 22.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            WebButton(
                                text = "在网页版打开家谱",
                                onClick = { onOpenWeb("/member?tab=tree", "家谱") },
                                kind = WebButtonKind.Primary,
                            )
                        }
                    } else {
                        if (isOwner) {
                            InviteCard(
                                codes = inviteCodes,
                                role = inviteRole,
                                generating = inviteGenerating,
                                onRoleChange = { inviteRole = it },
                                onGenerate = { genInvite() },
                                onCopy = { code -> copyInviteLink(code) },
                            )
                        }
                        if (isOwner && applies.isNotEmpty()) {
                            AppliesCard(
                                applies = applies,
                                busyId = handlingApplyId,
                                onApprove = { apply -> handleApply(apply, "approve") },
                                onReject = { apply -> handleApply(apply, "reject") },
                            )
                        }
                        if (loadError) {
                            InlineLoadError(onRetry = { refreshKey++ })
                        }
                        when {
                            loading && members.isEmpty() -> LoadingState()
                            members.isEmpty() && !loadError -> EmptyState("还没有家庭成员")
                            else -> Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                members.forEach { member ->
                                    MemberRow(
                                        member = member,
                                        canManage = isOwner && member.id != myId,
                                        changing = changingRoleId == member.id,
                                        onRoleChange = { role -> changeRole(member, role) },
                                        onRemove = { removeTarget = member },
                                    )
                                }
                                if (members.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = removeTarget
    if (target != null) {
        WebConfirmDialog(
            title = "提示",
            message = "确认将 ${target.displayName} 移出家庭？",
            onDismiss = { removeTarget = null },
            onConfirm = {
                removeTarget = null
                removeMember(target)
            },
        )
    }

    if (searchVisible) {
        MemberSearchDialog(
            keyword = keyword,
            onKeywordChange = { keyword = it },
            searchLoading = searchLoading,
            searchResult = searchResult,
            onSearch = { doSearch() },
            joinCode = joinCode,
            onJoinCodeChange = { joinCode = it },
            joining = joining,
            onJoinByCode = { joinByCode() },
            applyingIds = applyingIds,
            onApply = { family -> applyFamily(family) },
            onDismiss = { if (!joining) searchVisible = false },
        )
    }
}

// ---------- 数据 ----------

@Serializable
private data class InviteCode(
    val id: Long = 0,
    val code: String = "",
    val maxUses: Int = 0,
    val usedCount: Int = 0,
    val expiresAt: String? = null,
)

@Serializable
private data class InviteCreated(
    val code: String = "",
    val expiresAt: String? = null,
)

@Serializable
private data class ApplyItem(
    val id: Long = 0,
    val message: String? = null,
    val status: String? = null,
    val createdAt: String? = null,
    val applicantId: Long? = null,
    val applicantName: String? = null,
)

@Serializable
private data class FamilySearchItem(
    val id: Long = 0,
    val name: String = "",
    val coverImage: String? = null,
    val coverText: String? = null,
    val description: String? = null,
    val isDemo: JsonElement? = null,
    val memberCount: Int = 0,
    val joined: Boolean = false,
    val pending: Boolean = false,
) {
    val demo: Boolean
        get() {
            val primitive = isDemo as? JsonPrimitive ?: return false
            return primitive.content == "1" || primitive.content.equals("true", ignoreCase = true)
        }
}

@Serializable
private data class RoleRequest(val roleCode: String)

@Serializable
private data class ApplyBody(val familyId: Long, val message: String = "")

@Serializable
private data class JoinBody(val inviteCode: String)

private val memberRoleOptions = listOf(
    "OWNER" to "家长",
    "MEMBER" to "成员",
    "CHILD" to "孩童",
)

// ---------- 页面内容 ----------

@Composable
private fun InviteCard(
    codes: List<InviteCode>,
    role: String,
    generating: Boolean,
    onRoleChange: (String) -> Unit,
    onGenerate: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val palette = LocalPalette.current
    WebCard(modifier = Modifier.padding(bottom = 16.dp)) {
        Text(
            text = "邀请新成员",
            color = palette.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WebSelect(
                value = role,
                options = listOf("MEMBER" to "成员", "CHILD" to "孩童"),
                onSelect = onRoleChange,
                modifier = Modifier.width(140.dp),
                menuWidth = 140.dp,
            )
            WebButton(
                text = "生成邀请码",
                onClick = onGenerate,
                kind = WebButtonKind.Primary,
                loading = generating,
            )
        }
        if (codes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                codes.forEach { code ->
                    InviteCodeRow(code = code, onCopy = onCopy)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InviteCodeRow(code: InviteCode, onCopy: (String) -> Unit) {
    val palette = LocalPalette.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = code.code,
            color = palette.text,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            text = "${code.usedCount}/${code.maxUses} 次",
            color = palette.text,
            fontSize = 13.sp,
        )
        Text(
            text = "到期 ${formatDateSlash(code.expiresAt)}",
            color = palette.text2,
            fontSize = 12.sp,
        )
        WebButton(
            text = "复制注册链接",
            onClick = { onCopy(code.code) },
            kind = WebButtonKind.Primary,
            small = true,
        )
    }
}

@Composable
private fun AppliesCard(
    applies: List<ApplyItem>,
    busyId: Long?,
    onApprove: (ApplyItem) -> Unit,
    onReject: (ApplyItem) -> Unit,
) {
    val palette = LocalPalette.current
    WebCard(modifier = Modifier.padding(bottom = 16.dp)) {
        Text(
            text = "入家申请（${applies.size}）",
            color = palette.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        applies.forEach { apply ->
            ApplyRow(
                apply = apply,
                busy = busyId == apply.id,
                onApprove = { onApprove(apply) },
                onReject = { onReject(apply) },
            )
        }
    }
}

@Composable
private fun ApplyRow(
    apply: ApplyItem,
    busy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val device = LocalDeviceLayout.current
    if (device.isTablet) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ApplyAvatar(apply.applicantName)
                ApplyInfo(apply, modifier = Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ApplyActions(busy = busy, onApprove = onApprove, onReject = onReject)
                }
            }
            DashedDivider(color = LocalPalette.current.border)
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ApplyAvatar(apply.applicantName)
                    ApplyInfo(apply, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ApplyActions(busy = busy, onApprove = onApprove, onReject = onReject)
                }
            }
            DashedDivider(color = LocalPalette.current.border)
        }
    }
}

@Composable
private fun ApplyAvatar(name: String?) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.size(36.dp).clip(CircleShape).background(palette.brand),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name?.trim()?.take(1)?.ifBlank { "U" } ?: "U",
            color = palette.brandText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ApplyInfo(apply: ApplyItem, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Column(modifier = modifier) {
        Text(
            text = apply.applicantName.orEmpty(),
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val message = apply.message
        if (!message.isNullOrBlank()) {
            Text(
                text = message,
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatDateTimeSlash(apply.createdAt),
            color = palette.text2,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun ApplyActions(busy: Boolean, onApprove: () -> Unit, onReject: () -> Unit) {
    WebButton(
        text = "通过",
        onClick = onApprove,
        kind = WebButtonKind.Default,
        small = true,
        enabled = !busy,
    )
    WebButton(
        text = "拒绝",
        onClick = onReject,
        kind = WebButtonKind.Danger,
        small = true,
        enabled = !busy,
    )
}

@Composable
private fun MemberRow(
    member: MemberItem,
    canManage: Boolean,
    changing: Boolean,
    onRoleChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val device = LocalDeviceLayout.current
    WebCard(padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        if (device.isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MemberIdentity(
                    member = member,
                    spacing = 14.dp,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MemberControls(
                        member = member,
                        canManage = canManage,
                        changing = changing,
                        onRoleChange = onRoleChange,
                        onRemove = onRemove,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MemberIdentity(
                    member = member,
                    spacing = 8.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MemberControls(
                        member = member,
                        canManage = canManage,
                        changing = changing,
                        onRoleChange = onRoleChange,
                        onRemove = onRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberIdentity(
    member: MemberItem,
    spacing: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        MemberPresenceAvatar(member)
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = member.displayName,
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                val label = member.label
                if (!label.isNullOrBlank()) {
                    WebTag(
                        text = label,
                        kind = WebTagKind.Label,
                        color = parseHexColor(member.labelColor),
                    )
                }
            }
            Text(
                text = "@${member.username}",
                color = palette.text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MemberPresenceAvatar(member: MemberItem) {
    val palette = LocalPalette.current
    Box(modifier = Modifier.size(40.dp)) {
        Avatar(name = member.displayName, avatarUrl = member.avatar, size = 40.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 3.dp, y = 3.dp)
                .size(14.dp)
                .clip(CircleShape)
                .background(palette.card),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(presenceColor(resolvePresence(member), palette.isDark)),
            )
        }
    }
}

@Composable
private fun MemberControls(
    member: MemberItem,
    canManage: Boolean,
    changing: Boolean,
    onRoleChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    if (canManage) {
        WebSelect(
            value = member.roleCode ?: "MEMBER",
            options = memberRoleOptions,
            onSelect = onRoleChange,
            modifier = Modifier.width(100.dp),
            small = true,
            enabled = !changing,
            menuWidth = 100.dp,
        )
        WebButton(
            text = "移出",
            onClick = onRemove,
            kind = WebButtonKind.DangerText,
            small = true,
            enabled = !changing,
        )
    } else {
        WebTag(text = roleName(member.roleCode), kind = WebTagKind.Default)
    }
}

@Composable
private fun InlineLoadError(onRetry: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "加载失败", color = palette.text2, fontSize = 14.sp)
        Spacer(Modifier.width(4.dp))
        WebButton(
            text = "重试",
            onClick = onRetry,
            kind = WebButtonKind.Text,
            small = true,
        )
    }
}

@Composable
private fun MemberSearchDialog(
    keyword: String,
    onKeywordChange: (String) -> Unit,
    searchLoading: Boolean,
    searchResult: List<FamilySearchItem>,
    onSearch: () -> Unit,
    joinCode: String,
    onJoinCodeChange: (String) -> Unit,
    joining: Boolean,
    onJoinByCode: () -> Unit,
    applyingIds: Set<Long>,
    onApply: (FamilySearchItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    WebDialog(
        title = "加入新家庭",
        onDismiss = onDismiss,
        width = 440.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (device.isPhone) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DialogInput(
                            value = joinCode,
                            onValueChange = onJoinCodeChange,
                            placeholder = "输入家人给你的邀请码",
                            maxLength = 40,
                            clearable = true,
                            imeAction = ImeAction.Done,
                            onSubmit = onJoinByCode,
                        )
                        WebButton(
                            text = "凭码加入",
                            onClick = onJoinByCode,
                            kind = WebButtonKind.Primary,
                            enabled = joinCode.trim().isNotEmpty(),
                            loading = joining,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DialogInput(
                            value = joinCode,
                            onValueChange = onJoinCodeChange,
                            placeholder = "输入家人给你的邀请码",
                            modifier = Modifier.weight(1f),
                            maxLength = 40,
                            clearable = true,
                            imeAction = ImeAction.Done,
                            onSubmit = onJoinByCode,
                        )
                        WebButton(
                            text = "凭码加入",
                            onClick = onJoinByCode,
                            kind = WebButtonKind.Primary,
                            enabled = joinCode.trim().isNotEmpty(),
                            loading = joining,
                        )
                    }
                }
                Text(
                    text = "私密家庭搜索不到，凭邀请码可直接加入；加入后回到页眉的「切换家庭」换过去。",
                    color = if (palette.isDark) Color(0xFF9A9088) else Color(0xFF776E62),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Spacer(Modifier.height(12.dp))
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DialogInput(
                    value = keyword,
                    onValueChange = onKeywordChange,
                    placeholder = "输入家庭 ID 或名称搜索",
                    modifier = Modifier.weight(1f),
                    clearable = true,
                    imeAction = ImeAction.Search,
                    onSubmit = onSearch,
                )
                WebButton(
                    text = "搜索",
                    onClick = onSearch,
                    kind = WebButtonKind.Default,
                )
            }

            if (searchLoading || searchResult.isNotEmpty() || keyword.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                when {
                    searchLoading -> Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = palette.brand,
                            strokeWidth = 2.dp,
                        )
                    }
                    searchResult.isNotEmpty() -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        searchResult.forEach { family ->
                            SearchResultItem(
                                family = family,
                                applying = applyingIds.contains(family.id),
                                onApply = { onApply(family) },
                            )
                        }
                    }
                    else -> EmptyState("未找到家庭")
                }
            }
        }
    }
}

@Composable
private fun SearchResultItem(
    family: FamilySearchItem,
    applying: Boolean,
    onApply: () -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val shape = RoundedCornerShape(8.dp)
    val buttonEnabled = !(family.joined || family.pending || applying)
    val buttonText = when {
        family.joined -> "已加入"
        family.pending -> "已申请"
        else -> "申请加入"
    }
    val itemModifier = Modifier
        .fillMaxWidth()
        .border(1.dp, palette.border, shape)
        .padding(horizontal = 12.dp, vertical = 10.dp)

    if (device.isPhone) {
        Column(
            modifier = itemModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FamilyCoverBox(family)
                SearchResultInfo(family, modifier = Modifier.weight(1f))
            }
            WebButton(
                text = buttonText,
                onClick = onApply,
                kind = WebButtonKind.Primary,
                small = true,
                enabled = buttonEnabled,
            )
        }
    } else {
        Row(
            modifier = itemModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FamilyCoverBox(family)
            SearchResultInfo(family, modifier = Modifier.weight(1f))
            WebButton(
                text = buttonText,
                onClick = onApply,
                kind = WebButtonKind.Primary,
                small = true,
                enabled = buttonEnabled,
            )
        }
    }
}

@Composable
private fun SearchResultInfo(family: FamilySearchItem, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val description = family.description?.takeIf { it.isNotBlank() }
        ?: family.coverText?.takeIf { it.isNotBlank() }
        ?: "暂无简介"
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = family.name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (family.demo) {
                WebTag(text = "演示家庭", kind = WebTagKind.Warning)
            }
        }
        Text(
            text = description,
            color = palette.text2,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${family.memberCount} 位成员",
            color = palette.text2,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun FamilyCoverBox(family: FamilySearchItem) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val url = AppConfig.fileUrl(family.coverImage)
    Box(
        modifier = Modifier.size(56.dp).clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = family.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        palette.brand.copy(alpha = if (palette.isDark) 0.22f else 0.12f),
                        shape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = family.name.trim().take(1).ifBlank { "F" },
                    color = palette.brand,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

// ---------- 通用 Web 风格控件(本页私有) ----------

private enum class WebButtonKind { Primary, Default, Text, Danger, DangerText }

@Composable
private fun WebButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: WebButtonKind = WebButtonKind.Default,
    small: Boolean = false,
    enabled: Boolean = true,
    dialog: Boolean = false,
    loading: Boolean = false,
) {
    val palette = LocalPalette.current
    val active = enabled && !loading
    val height = if (small) 28.dp else 34.dp
    val shape = RoundedCornerShape(if (small || dialog) 10.dp else 12.dp)
    val hPad = if (small) 12.dp else if (dialog) 18.dp else 16.dp
    val fontSize = if (small) 12 else if (dialog) 13 else 14
    var bg = Color.Transparent
    var fg = palette.text
    if (!active) {
        if (kind == WebButtonKind.Text || kind == WebButtonKind.DangerText) {
            bg = Color.Transparent
            fg = if (palette.isWarm) {
                palette.text3
            } else if (palette.isDark) {
                Color(0xFFE8DCC8).copy(alpha = 0.30f)
            } else {
                Color(0xFFB0A898)
            }
        } else if (palette.isWarm) {
            bg = palette.line
            fg = palette.text3
        } else if (palette.isDark) {
            bg = Color(0xFFE8DCC8).copy(alpha = 0.06f)
            fg = Color(0xFFE8DCC8).copy(alpha = 0.30f)
        } else {
            bg = Color(0xFFE4DDD0)
            fg = Color(0xFFB0A898)
        }
    } else {
        when (kind) {
            WebButtonKind.Primary -> {
                bg = palette.brand
                fg = palette.brandText
            }
            WebButtonKind.Danger -> {
                if (palette.isDark) {
                    bg = Color(0xFFC97474).copy(alpha = 0.15f)
                    fg = palette.danger
                } else {
                    bg = Color(0xFFF9ECEA)
                    fg = Color(0xFFB96058)
                }
            }
            WebButtonKind.DangerText -> {
                bg = Color.Transparent
                fg = if (palette.isDark) palette.danger else Color(0xFFB96058)
            }
            WebButtonKind.Text -> {
                bg = Color.Transparent
                fg = if (palette.isWarm) palette.text else if (palette.isDark) Color(0xFFE8DCC8) else Color(0xFF5C4C3D)
            }
            WebButtonKind.Default -> {
                if (palette.isWarm) {
                    bg = palette.line
                    fg = palette.text
                } else if (palette.isDark) {
                    bg = Color.White.copy(alpha = 0.12f)
                    fg = Color(0xFFE8DCC8)
                } else {
                    bg = Color(0xFFF3EEE6)
                    fg = if (dialog) Color(0xFF3A2E22) else Color(0xFF5C4C3D)
                }
            }
        }
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bg, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                onClick = onClick,
            )
            .padding(horizontal = hPad),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (small) 11.dp else 13.dp),
                    color = fg,
                    strokeWidth = 1.6.dp,
                )
            }
            Text(
                text = text,
                color = fg,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

private enum class WebTagKind { Default, Info, Success, Warning, Danger, Label }

@Composable
private fun WebTag(
    text: String,
    kind: WebTagKind = WebTagKind.Default,
    color: Color? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    var bg = Color.Transparent
    var fg = palette.text
    var borderColor = Color.Transparent
    if (kind == WebTagKind.Label) {
        val base = color ?: Color(0xFFC9807A)
        bg = base
        fg = Color.White
        borderColor = Color.Transparent
    } else if (palette.isDark) {
        when (kind) {
            WebTagKind.Success -> {
                bg = Color(0xFF7DBA7D).copy(alpha = 0.15f)
                borderColor = Color(0xFF7DBA7D).copy(alpha = 0.20f)
                fg = Color(0xFF7DBA7D)
            }
            WebTagKind.Warning -> {
                bg = palette.brand.copy(alpha = 0.15f)
                borderColor = palette.brand.copy(alpha = 0.20f)
                fg = palette.brand
            }
            WebTagKind.Danger -> {
                bg = Color(0xFFC97474).copy(alpha = 0.15f)
                borderColor = Color(0xFFC97474).copy(alpha = 0.20f)
                fg = palette.danger
            }
            WebTagKind.Info -> {
                bg = Color.White.copy(alpha = 0.08f)
                borderColor = Color.White.copy(alpha = 0.10f)
                fg = Color(0xFFE8DCC8).copy(alpha = 0.60f)
            }
            else -> {
                bg = palette.brand.copy(alpha = 0.25f)
                borderColor = palette.brand.copy(alpha = 0.20f)
                fg = palette.brand
            }
        }
    } else {
        when (kind) {
            WebTagKind.Success -> {
                bg = Color(0xFF6B9B6B).copy(alpha = 0.10f)
                borderColor = Color(0xFF6B9B6B).copy(alpha = 0.20f)
                fg = Color(0xFF4A7A4A)
            }
            WebTagKind.Warning -> {
                bg = Color(0xFF8A6D3B).copy(alpha = 0.10f)
                borderColor = Color(0xFF8A6D3B).copy(alpha = 0.20f)
                fg = Color(0xFF8A6D3B)
            }
            WebTagKind.Danger -> {
                bg = Color(0xFFB96058).copy(alpha = 0.10f)
                borderColor = Color(0xFFB96058).copy(alpha = 0.20f)
                fg = Color(0xFFB96058)
            }
            WebTagKind.Info -> {
                bg = Color(0xFF3A2E22).copy(alpha = 0.06f)
                borderColor = Color(0xFF3A2E22).copy(alpha = 0.12f)
                fg = Color(0xFF5C4C3D)
            }
            else -> {
                bg = palette.brand.copy(alpha = 0.08f)
                borderColor = palette.brand.copy(alpha = 0.20f)
                fg = Color(0xFF5C4C3D)
            }
        }
    }
    Box(
        modifier = modifier
            .height(20.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun WebCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val shadowColor = when {
        palette.isWarm -> Color(0x247A5A3C)
        palette.isDark -> Color(0x66000000)
        else -> Color(0x143A2E22)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (palette.isWarm) 6.dp else 3.dp,
                shape = shape,
                clip = false,
                ambientColor = shadowColor,
                spotColor = shadowColor,
            )
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape)
            .padding(padding),
        content = content,
    )
}

@Composable
private fun WebTabs(
    tabs: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 15.dp)) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(palette.border),
            )
            Row {
                tabs.forEachIndexed { index, (key, label) ->
                    val active = key == selected
                    Column(modifier = Modifier.webClickable { onSelect(key) }) {
                        Box(
                            modifier = Modifier
                                .height(40.dp)
                                .padding(
                                    start = if (index == 0) 0.dp else 20.dp,
                                    end = if (index == tabs.lastIndex) 0.dp else 20.dp,
                                ),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = label,
                                color = if (active) palette.brand else palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (active) palette.leaf else Color.Transparent),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebBreadcrumb(label: String, onHome: () -> Unit) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).webClickable(onClick = onHome),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EpGlyphIcon(glyph = EpGlyph.HomeFilled, tint = palette.text2, size = 14.dp)
                Text(text = "首页", color = palette.text2, fontSize = 13.sp)
            }
            Text(
                text = "/",
                color = palette.text3,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Text(
                text = label,
                color = palette.leafInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
    }
}

@Composable
private fun HeaderTextAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text = text,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .webClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun HeaderIconAction(onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .webClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        WebGlyphIcon(glyph = WebGlyph.Refresh, tint = palette.text2, size = 18.dp)
    }
}

@Composable
private fun WebDialog(
    title: String,
    onDismiss: () -> Unit,
    width: Dp,
    footer: (@Composable RowScope.() -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            val top = maxHeight * 0.14f
            Box(
                modifier = Modifier.fillMaxSize().padding(top = top),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = width)
                        .fillMaxWidth()
                        .heightIn(max = this@BoxWithConstraints.maxHeight - top - 8.dp)
                        .shadow(
                            elevation = 20.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x553A2E22),
                            spotColor = Color(0x553A2E22),
                        )
                        .clip(shape)
                        .background(bg, shape)
                        .border(1.dp, palette.border, shape)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            color = palette.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .webClickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = "✕", color = palette.text3, fontSize = 14.sp)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
                        content = body,
                    )
                    if (footer != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                            content = footer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebConfirmDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    busy: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)
    val amber = if (palette.isDark) Color(0xFFFFC107) else Color(0xFFE09800)
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            val top = maxHeight * 0.18f
            Box(
                modifier = Modifier.fillMaxSize().padding(top = top),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .shadow(
                            elevation = 16.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x553A2E22),
                            spotColor = Color(0x553A2E22),
                        )
                        .clip(shape)
                        .background(bg, shape)
                        .border(1.dp, palette.border, shape),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(amber.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "!",
                                color = amber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = title,
                            color = palette.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = message,
                        color = palette.text,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WebButton(
                            text = "取消",
                            onClick = onDismiss,
                            kind = WebButtonKind.Default,
                            enabled = !busy,
                            dialog = true,
                        )
                        WebButton(
                            text = "确定",
                            onClick = onConfirm,
                            kind = WebButtonKind.Primary,
                            enabled = !busy,
                            loading = busy,
                            dialog = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minHeight: Dp = 38.dp,
    maxLength: Int? = null,
    clearable: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
    onSubmit: (() -> Unit)? = null,
    isError: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        isError -> palette.danger
        focused -> palette.leaf
        palette.isDark -> Color(0xFFE8DCC8).copy(alpha = 0.12f)
        else -> Color(0xFFE4DDD0)
    }
    val borderWidth = if (focused || isError) 2.dp else 1.dp
    val inputBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    val placeholderColor = if (palette.isDark) {
        Color(0xFFE8DCC8).copy(alpha = 0.35f)
    } else {
        Color(0xFFC4B8A8).copy(alpha = 0.70f)
    }
    BasicTextField(
        value = value,
        onValueChange = { next ->
            onValueChange(if (maxLength != null) next.take(maxLength) else next)
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(inputBg, shape)
            .border(borderWidth, borderColor, shape)
            .onFocusChanged { focused = it.isFocused },
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 5,
        textStyle = TextStyle(color = palette.text, fontSize = 14.sp, lineHeight = 22.sp),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onDone = { onSubmit?.invoke() },
            onSearch = { onSubmit?.invoke() },
        ),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .padding(horizontal = 12.dp, vertical = if (singleLine) 0.dp else 8.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = placeholderColor,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            maxLines = if (singleLine) 1 else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (clearable && value.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = palette.text3,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .webClickable { onValueChange("") },
                    )
                }
            }
        },
    )
}

@Composable
private fun WebSelect(
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    enabled: Boolean = true,
    menuWidth: Dp? = null,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val height = if (small) 24.dp else 32.dp
    val hPad = if (small) 8.dp else 12.dp
    val fontSize = if (small) 12 else 14
    val label = options.firstOrNull { it.first == value }?.second ?: value
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(palette.card, shape)
                .border(1.dp, palette.border, shape)
                .webClickable(enabled = enabled) { open = true }
                .padding(horizontal = hPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                color = palette.text,
                fontSize = fontSize.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            WebGlyphIcon(
                glyph = WebGlyph.ChevronDown,
                tint = palette.text3,
                size = if (small) 10.dp else 12.dp,
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = if (menuWidth != null) Modifier.width(menuWidth) else Modifier,
        ) {
            options.forEach { (optionValue, optionLabel) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = optionLabel,
                            color = if (optionValue == value) palette.brand else palette.text,
                            fontSize = 14.sp,
                            fontWeight = if (optionValue == value) FontWeight.Medium else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        open = false
                        if (optionValue != value) onSelect(optionValue)
                    },
                )
            }
        }
    }
}

@Composable
private fun DashedDivider(color: Color) {
    Canvas(modifier = Modifier.fillMaxWidth().height(1.dp)) {
        val effect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f)
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = effect,
        )
    }
}

@Composable
private fun Modifier.webClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
}

// ---------- 文本与颜色辅助 ----------

private fun roleName(role: String?): String = when (role) {
    "OWNER" -> "家长"
    "MEMBER" -> "成员"
    "CHILD" -> "孩童"
    else -> role.orEmpty()
}

private fun resolvePresence(member: MemberItem): String {
    if (!member.online) return "OFFLINE"
    return when (member.presenceStatus?.uppercase()) {
        "BUSY" -> "BUSY"
        "AWAY" -> "AWAY"
        else -> "ONLINE"
    }
}

private fun presenceColor(status: String, dark: Boolean): Color = when (status) {
    "ONLINE" -> if (dark) Color(0xFF5FCA77) else Color(0xFF3F8F4F)
    "BUSY" -> if (dark) Color(0xFFFF7B6E) else Color(0xFFCF4B3F)
    "AWAY" -> if (dark) Color(0xFFF0C05A) else Color(0xFFD09A2A)
    else -> if (dark) Color(0xFF8D8A86) else Color(0xFF9A9088)
}

private fun parseHexColor(hex: String?): Color? {
    val raw = hex?.trim().orEmpty()
    if (raw.isEmpty()) return null
    return try {
        Color(android.graphics.Color.parseColor(if (raw.startsWith("#")) raw else "#$raw"))
    } catch (e: Exception) {
        null
    }
}

private fun formatDateSlash(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return value.take(10).replace('-', '/')
}

private fun formatDateTimeSlash(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return value.replace("T", " ").replace('-', '/').take(19)
}
