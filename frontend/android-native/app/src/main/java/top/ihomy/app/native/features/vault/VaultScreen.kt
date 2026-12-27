@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.vault

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.VaultItem
import top.ihomy.app.nativeclient.core.models.VaultPasswordResponse
import top.ihomy.app.nativeclient.core.models.VaultPayload
import top.ihomy.app.nativeclient.core.models.VaultRevealPayload
import top.ihomy.app.nativeclient.core.models.VaultSecretResponse
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.findActivity
import top.ihomy.app.nativeclient.platform.BiometricPromptManager
import top.ihomy.app.nativeclient.platform.LocalPrefs
import top.ihomy.app.nativeclient.platform.ScreenFlags

private val CATEGORIES = listOf("SITE", "APP", "BANK", "SOCIAL", "DEVICE", "WIFI", "OTHER")
private val TAG_SUGGEST = listOf("家庭共用", "常用", "重要", "会员", "工作")
private val STRENGTH_COLORS = listOf(
    Color(0xFFC0453C),
    Color(0xFFD9772F),
    Color(0xFFC9A227),
    Color(0xFF6B9B6B),
    Color(0xFF4A7F5F),
)
private const val CLIPBOARD_CLEAR_MS = 10000L
private const val REVEAL_HIDE_MS = 30000L

private fun vaultCategoryLabel(c: String?): String = when (c) {
    "SITE" -> "网站"
    "APP" -> "应用"
    "BANK" -> "银行卡"
    "SOCIAL" -> "社交"
    "DEVICE" -> "设备"
    "WIFI" -> "无线网络"
    "OTHER" -> "其他"
    else -> c ?: "其他"
}

private fun isSecret(item: VaultItem): Boolean = item.kind == "SECRET"

private fun tagList(item: VaultItem?): List<String> =
    item?.tags?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

private fun strengthLabel(key: String): String = when (key) {
    "veryWeak" -> "很弱"
    "weak" -> "偏弱"
    "fair" -> "一般"
    "good" -> "较强"
    "strong" -> "很强"
    else -> "未设置"
}

private fun strengthHint(hint: String): String = when (hint) {
    "common" -> "这是常见弱密码，请务必更换"
    "longer" -> "长度至少 12 位更稳妥"
    "mix" -> "混合大小写、数字与符号更稳妥"
    else -> ""
}

private data class VaultFormState(
    val id: Long? = null,
    val kind: String = "CREDENTIAL",
    val name: String = "",
    val category: String = "SITE",
    val username: String = "",
    val password: String = "",
    val secret: String = "",
    val url: String = "",
    val note: String = "",
    val visibility: String = "FAMILY",
)

private data class ClipboardEntry(val value: String, val job: Job)

internal fun vaultWebAddress(input: String): String? {
    val value = input.trim().takeIf { it.isNotEmpty() } ?: return null
    val target = if ("://" in value) value else "https://$value"
    val uri = runCatching { java.net.URI(target) }.getOrNull() ?: return null
    return target.takeIf {
        uri.scheme?.lowercase() in setOf("https", "http") &&
            !uri.rawAuthority.isNullOrBlank() && '@' !in uri.rawAuthority
    }
}

/** 家庭保险箱原生页:1:1 移植 vault/Vault.vue。 */
@Composable
fun VaultScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialCreate: Boolean = false,
    initialName: String? = null,
    initialUrl: String? = null,
    initialCategory: String? = null,
) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val activity = context.findActivity()
        activity?.let { ScreenFlags.setSecure(it, true) }
        onDispose { activity?.let { ScreenFlags.setSecure(it, false) } }
    }
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.permissions, session.isOwner) {
        VaultContent(onBack, initialCreate, initialName, initialUrl, initialCategory)
    }
}

@Composable
private fun VaultContent(
    onBack: () -> Unit,
    initialCreate: Boolean,
    initialName: String?,
    initialUrl: String?,
    initialCategory: String?,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet

    var locked by remember {
        mutableStateOf(LocalPrefs.vaultLockEnabled(context) && !LocalPrefs.vaultLockFresh(context))
    }
    var verifying by remember { mutableStateOf(false) }

    val authUser = env.session.currentUserSnapshot()
    val canManage = env.session.isOwner || authUser?.permissions.orEmpty().contains("vault:manage")

    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var keyword by remember { mutableStateOf("") }
    var kindFilter by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }

    var editorVisible by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(VaultFormState()) }
    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    var tagInput by remember { mutableStateOf("") }
    var genOpen by remember { mutableStateOf(false) }
    var genPreview by remember { mutableStateOf("") }
    var genOpts by remember { mutableStateOf(PasswordGeneratorOptions()) }

    var unlockVisible by remember { mutableStateOf(false) }
    var unlockPassword by remember { mutableStateOf("") }
    var unlockLoading by remember { mutableStateOf(false) }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var unlockItem by remember { mutableStateOf<VaultItem?>(null) }
    var unlockAction by remember { mutableStateOf("reveal") }
    val unlockFocus = remember { FocusRequester() }

    var deleteTarget by remember { mutableStateOf<VaultItem?>(null) }
    var deleting by remember { mutableStateOf(false) }

    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    val clipboardTimers = remember { mutableMapOf<String, ClipboardEntry>() }
    val revealTimers = remember { mutableMapOf<Long, Job>() }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun writeClipboard(text: String): Boolean {
        val cm = clipboard ?: return false
        return try {
            val clip = ClipData.newPlainText("ihomy-vault", text)
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
            cm.setPrimaryClip(clip)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun readClipboard(): String? {
        val cm = clipboard ?: return null
        return try {
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            if (clip.description.label?.toString() != "ihomy-vault") return null
            clip.getItemAt(0).text?.toString()
        } catch (_: Exception) {
            null
        }
    }

    /** 剪贴板仍是 value 才清空:读不到(权限/非安全上下文)或已被别的内容覆盖都不动 */
    fun clearIfUnchanged(value: String): Boolean {
        val cm = clipboard ?: return false
        return try {
            val current = readClipboard() ?: return false
            if (current != value) return false
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                cm.clearPrimaryClip()
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun hideReveal(id: Long) {
        revealTimers.remove(id)?.cancel()
        revealed = revealed - id
    }

    fun showReveal(item: VaultItem, plain: String) {
        revealTimers.remove(item.id)?.cancel()
        revealed = revealed + (item.id to plain)
        val job = scope.launch {
            delay(REVEAL_HIDE_MS)
            revealTimers.remove(item.id)
            revealed = revealed - item.id
        }
        revealTimers[item.id] = job
    }

    fun scheduleClear(key: String, value: String) {
        clipboardTimers.remove(key)?.job?.cancel()
        val job = scope.launch {
            delay(CLIPBOARD_CLEAR_MS)
            clipboardTimers.remove(key)
            if (clearIfUnchanged(value)) toast("剪贴板已清空")
        }
        clipboardTimers[key] = ClipboardEntry(value, job)
    }

    fun copyUsername(item: VaultItem) {
        val ok = writeClipboard(item.username.orEmpty())
        if (ok) toast("已复制") else toast("复制失败，请手动选择")
    }

    fun copyPlain(item: VaultItem, plain: String): Boolean {
        val secret = isSecret(item)
        if (plain.isEmpty()) {
            toast(if (secret) "未保存保密内容" else "未设置密码")
            return false
        }
        val ok = writeClipboard(plain)
        if (!ok) {
            toast("复制失败，请重试或选择查看")
            return false
        }
        scheduleClear("${if (secret) "sec" else "pw"}-${item.id}", plain)
        toast(
            if (secret) "保密内容已复制，将在 10 秒后自动清空剪贴板"
            else "密码已复制，将在 10 秒后自动清空剪贴板",
        )
        return true
    }

    suspend fun fetchPlain(item: VaultItem, password: String): String {
        return if (isSecret(item)) {
            env.api.post<VaultSecretResponse, VaultRevealPayload>(
                "/vault/${item.id}/secret",
                VaultRevealPayload(password),
            )?.secret ?: ""
        } else {
            env.api.post<VaultPasswordResponse, VaultRevealPayload>(
                "/vault/${item.id}/password",
                VaultRevealPayload(password),
            )?.password ?: ""
        }
    }

    fun openUnlock(item: VaultItem, action: String) {
        unlockItem = item
        unlockAction = action
        unlockPassword = ""
        unlockError = null
        unlockVisible = true
    }

    fun submitUnlock() {
        val item = unlockItem ?: return
        val action = unlockAction
        if (unlockPassword.isEmpty() || unlockLoading) return
        unlockLoading = true
        unlockError = null
        scope.launch {
            try {
                val plain = fetchPlain(item, unlockPassword)
                unlockVisible = false
                unlockPassword = ""
                unlockItem = null
                if (action == "copy") copyPlain(item, plain) else showReveal(item, plain)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                unlockPassword = ""
                val biz = e as? ApiError.Business
                unlockError = when {
                    biz?.code == 1003 -> "登录密码错误，请重新输入"
                    biz?.code == 429 -> "密码验证失败次数过多，请稍后再试"
                    else -> (e as? ApiError)?.userMessage?.takeIf { it.isNotBlank() }
                        ?: if (isSecret(item)) "查看保密内容失败" else "查看密码失败"
                }
            } finally {
                unlockLoading = false
            }
        }
    }

    fun toggleReveal(item: VaultItem) {
        if (revealed.containsKey(item.id)) hideReveal(item.id) else openUnlock(item, "reveal")
    }

    fun copyValue(item: VaultItem) {
        if (revealed.containsKey(item.id)) {
            copyPlain(item, revealed[item.id] ?: "")
        } else {
            openUnlock(item, "copy")
        }
    }

    var pendingLoad by remember { mutableStateOf<Job?>(null) }
    fun load() {
        if (locked) return
        pendingLoad?.cancel()
        loading = true
        loadError = false
        revealed.keys.forEach { hideReveal(it) }
        pendingLoad = scope.launch {
            try {
                list = env.api.get<List<VaultItem>>("/vault/list")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                list = emptyList()
                loadError = true
            }
            loading = false
        }
    }

    /** 指纹通过后才真正加载内容;失败留在锁屏,可重试 */
    fun unlockVaultNow() {
        if (verifying) return
        val activity = context.findActivity()
        if (activity == null) {
            toast("当前无法验证，请返回后重试")
            return
        }
        verifying = true
        BiometricPromptManager.verify(
            activity = activity,
            title = "解锁保险箱",
            subtitle = "确认是你本人在使用这台设备",
            cancelText = "取消",
        ) { result ->
            verifying = false
            if (result.isSuccess) {
                LocalPrefs.markVaultUnlocked(context)
                locked = false
            }
        }
    }

    fun resetGenerator() {
        genOpen = false
        genPreview = ""
        genOpts = PasswordGeneratorOptions()
    }

    fun rollPassword(opts: PasswordGeneratorOptions = genOpts) {
        val pw = generatePassword(opts)
        genPreview = pw
        if (pw.isEmpty()) toast("请至少选择一类字符")
    }

    fun openEditor(
        item: VaultItem? = null,
        prefillName: String? = null,
        prefillUrl: String? = null,
        prefillCategory: String? = null,
    ) {
        resetGenerator()
        tagInput = ""
        if (item != null) {
            form = VaultFormState(
                id = item.id,
                kind = item.kind ?: "CREDENTIAL",
                name = item.name,
                category = item.category ?: "SITE",
                username = item.username ?: "",
                password = "",
                secret = "",
                url = item.url ?: "",
                note = item.note ?: "",
                visibility = item.visibility ?: "FAMILY",
            )
            tags = tagList(item)
        } else {
            form = VaultFormState(
                id = null,
                kind = if (kindFilter == "SECRET") "SECRET" else "CREDENTIAL",
                name = prefillName ?: "",
                category = prefillCategory?.takeIf { it in CATEGORIES } ?: "SITE",
                visibility = "FAMILY",
                url = prefillUrl ?: "",
            )
            tags = emptyList()
        }
        editorVisible = true
    }

    fun closeEditor() {
        editorVisible = false
        form = VaultFormState()
        tags = emptyList()
        tagInput = ""
        resetGenerator()
    }

    fun onSave() {
        if (saving || !canManage) return
        val f = form
        if (f.name.trim().isEmpty()) {
            toast("请填写名称")
            return
        }
        val allTags = (tags + tagInput.trim()).filter { it.isNotBlank() }.distinct().joinToString(",")
        if (allTags.length > 200) {
            toast("标签总长度不能超过 200 个字符")
            return
        }
        val secretKind = f.kind == "SECRET"
        val payload = VaultPayload(
            kind = f.kind,
            name = f.name,
            category = if (secretKind) null else f.category,
            username = if (secretKind) null else f.username,
            password = if (secretKind) null else f.password,
            secret = if (secretKind) f.secret else null,
            url = if (secretKind) null else f.url,
            tags = allTags,
            note = f.note,
            visibility = f.visibility,
        )
        saving = true
        scope.launch {
            try {
                if (f.id != null) {
                    env.api.put<Unit, VaultPayload>("/vault/${f.id}", payload)
                } else {
                    env.api.post<Long, VaultPayload>("/vault", payload)
                }
                toast("操作成功")
                closeEditor()
                load()
            } catch (_: Exception) {
                toast("保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun confirmDelete() {
        val item = deleteTarget ?: return
        if (deleting) return
        deleting = true
        scope.launch {
            try {
                env.api.delete<Unit>("/vault/${item.id}")
                hideReveal(item.id)
                toast("已删除")
                deleteTarget = null
                load()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                deleting = false
            }
        }
    }

    fun openUrl(raw: String) {
        val target = vaultWebAddress(raw) ?: return toast("请填写有效的网页地址")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
        } catch (_: Exception) {
            toast("链接打不开")
        }
    }

    var queryHandled by remember { mutableStateOf(false) }

    LaunchedEffect(locked) {
        if (locked) return@LaunchedEffect
        load()
        if (!queryHandled) {
            queryHandled = true
            if (initialCreate && canManage) {
                openEditor(
                    item = null,
                    prefillName = initialName,
                    prefillUrl = initialUrl,
                    prefillCategory = initialCategory,
                )
            }
        }
    }

    LaunchedEffect(unlockVisible) {
        if (unlockVisible) {
            delay(120)
            runCatching { unlockFocus.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (locked) BiometricPromptManager.cancel()
            revealTimers.values.forEach { it.cancel() }
            revealTimers.clear()
            clipboardTimers.values.forEach { entry ->
                entry.job.cancel()
                clearIfUnchanged(entry.value)
            }
            clipboardTimers.clear()
        }
    }

    val filtered = remember(list, keyword, kindFilter, category) {
        val kw = keyword.trim().lowercase()
        list.filter { i ->
            val kind = i.kind ?: "CREDENTIAL"
            if (kindFilter.isNotEmpty() && kind != kindFilter) return@filter false
            if (category.isNotEmpty() && (kind == "SECRET" || i.category != category)) return@filter false
            if (kw.isEmpty()) return@filter true
            listOf(i.name, i.username, i.tags, i.note, i.url)
                .filterNotNull()
                .any { it.lowercase().contains(kw) }
        }
    }

    val strength = remember(form.password) { passwordStrength(form.password) }
    val strengthColor = STRENGTH_COLORS[strength.score.coerceIn(0, 4)]
    val strengthHintText = strength.hints.joinToString("；") { strengthHint(it) }

    val categoryOptions = remember { listOf("" to "全部") + CATEGORIES.map { it to vaultCategoryLabel(it) } }

    if (locked) {
        Box(
            modifier = Modifier.fillMaxSize().background(palette.bg).padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.card)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(palette.leafWash),
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(EpGlyph.Lock, palette.leafInk, size = 26.dp)
                }
                Text("解锁保险箱", color = palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("确认是你本人在使用这台设备", color = palette.text2, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                EpButton(
                    text = if (verifying) "正在验证…" else "验证指纹 / 人脸",
                    onClick = { unlockVaultNow() },
                    kind = EpButtonKind.Primary,
                    enabled = !verifying,
                    loading = verifying,
                )
                Text(
                    text = "先离开",
                    color = palette.text2,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .epClickable { onBack() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        return
    }

    EpScaffold(
        title = "家庭保险箱",
        onBack = onBack,
        onRefresh = { load() },
    ) {
        WebToolbar {
            ToolbarLeft {
                val kindOptions = listOf("" to "全部", "CREDENTIAL" to "账号密码", "SECRET" to "保密文本")
                if (isTablet) {
                    EpInput(
                        value = keyword,
                        onValueChange = { keyword = it },
                        modifier = Modifier.width(260.dp),
                        placeholder = "搜索名称、账号、标签或备注",
                        minHeight = 28.dp,
                        clearable = true,
                        leading = { EpGlyphIcon(EpGlyph.Search, palette.text3, size = 14.dp) },
                    )
                    VaultKindTabs(
                        options = kindOptions,
                        value = kindFilter,
                        fillWidth = false,
                        onChange = {
                            kindFilter = it
                            if (it == "SECRET") category = ""
                        },
                    )
                    if (kindFilter != "SECRET") {
                        VaultDropdown(
                            options = categoryOptions,
                            value = category,
                            modifier = Modifier.width(130.dp),
                            compact = true,
                            menuWidth = 130.dp,
                            onChange = { category = it },
                        )
                    }
                } else {
                    EpInput(
                        value = keyword,
                        onValueChange = { keyword = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "搜索名称、账号、标签或备注",
                        minHeight = 28.dp,
                        clearable = true,
                        leading = { EpGlyphIcon(EpGlyph.Search, palette.text3, size = 14.dp) },
                    )
                    VaultKindTabs(
                        options = kindOptions,
                        value = kindFilter,
                        fillWidth = true,
                        modifier = Modifier.fillMaxWidth(),
                        onChange = {
                            kindFilter = it
                            if (it == "SECRET") category = ""
                        },
                    )
                    if (kindFilter != "SECRET") {
                        VaultDropdown(
                            options = categoryOptions,
                            value = category,
                            modifier = Modifier.width(110.dp),
                            compact = true,
                            menuWidth = 130.dp,
                            onChange = { category = it },
                        )
                    }
                }
            }
            ToolbarRight {
                EpTabletToolbarActions(
                    title = "家庭保险箱",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = { load() },
                )
                if (filtered.isNotEmpty()) {
                    Text(
                        text = "共 ${filtered.size} 条",
                        color = palette.text2,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
                if (canManage) {
                    EpButton(
                        text = if (kindFilter == "SECRET") "新增保密文本" else "新增条目",
                        onClick = { openEditor() },
                        kind = EpButtonKind.Primary,
                    )
                }
            }
        }

        when {
            loading && list.isEmpty() -> LoadingState()
            filtered.isNotEmpty() -> {
                EpAdaptiveGrid(
                    items = filtered,
                    minCellWidth = 280.dp,
                    spacing = 14.dp,
                ) { item ->
                    VaultCard(
                        item = item,
                        revealed = revealed[item.id],
                        canManage = canManage,
                        onToggleReveal = { toggleReveal(item) },
                        onCopyValue = { copyValue(item) },
                        onCopyUsername = { copyUsername(item) },
                        onOpenUrl = { openUrl(it) },
                        onEdit = { openEditor(item) },
                        onDelete = { deleteTarget = item },
                    )
                }
            }
            loadError -> ErrorState(message = "保险箱加载失败", onRetry = { load() })
            !loading && list.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "保险箱是空的",
                        color = palette.text2,
                        fontSize = 16.sp,
                    )
                    Text(
                        text = "把全家共用的账号密码存进来，需要时随手就能查",
                        color = palette.text2,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            !loading -> EmptyState("没有匹配的条目")
        }
    }

    if (editorVisible) {
        val isSecretKind = form.kind == "SECRET"
        val title = when {
            form.id != null -> "编辑条目"
            isSecretKind -> "新增保密文本"
            else -> "新增条目"
        }
        EpDialog(
            title = title,
            onDismiss = { if (!saving) closeEditor() },
            width = 480.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { closeEditor() },
                    enabled = !saving,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { onSave() },
                    kind = EpButtonKind.Primary,
                    enabled = !saving,
                    loading = saving,
                    dialog = true,
                )
            },
        ) {
            EpField("条目类型") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlowRow {
                        EpRadio(
                            label = "账号密码",
                            selected = form.kind == "CREDENTIAL",
                            enabled = form.id == null,
                            onClick = { form = form.copy(kind = "CREDENTIAL") },
                        )
                        EpRadio(
                            label = "保密文本",
                            selected = form.kind == "SECRET",
                            enabled = form.id == null,
                            onClick = { form = form.copy(kind = "SECRET") },
                        )
                    }
                    if (form.id == null) {
                        Text(
                            text = "账号密码存登录凭证；保密文本存 SecretKey、密文等需要加密保存的长内容",
                            color = palette.text2,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            EpField("名称") {
                EpInput(
                    value = form.name,
                    onValueChange = { form = form.copy(name = it) },
                    placeholder = if (isSecretKind) "如：服务器 SSH 密钥、API Secret" else "如：家庭网盘、宽带账号",
                    maxLength = 100,
                )
            }
            if (!isSecretKind) {
                EpField("分类") {
                    VaultDropdown(
                        options = CATEGORIES.map { it to vaultCategoryLabel(it) },
                        value = form.category,
                        modifier = Modifier.fillMaxWidth(),
                        compact = false,
                        menuWidth = 240.dp,
                        onChange = { form = form.copy(category = it) },
                    )
                }
            }
            EpField("谁能看到") {
                FlowRow {
                    EpRadio(
                        label = "家庭成员都能看到",
                        selected = form.visibility == "FAMILY",
                        onClick = { form = form.copy(visibility = "FAMILY") },
                    )
                    EpRadio(
                        label = "仅自己",
                        selected = form.visibility == "PRIVATE",
                        onClick = { form = form.copy(visibility = "PRIVATE") },
                    )
                }
            }
            if (!isSecretKind) {
                EpField("账号") {
                    EpInput(
                        value = form.username,
                        onValueChange = { form = form.copy(username = it) },
                        placeholder = "用户名 / 手机号 / 卡号",
                        maxLength = 200,
                    )
                }
                EpField("密码") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpInput(
                                value = form.password,
                                onValueChange = { form = form.copy(password = it) },
                                modifier = Modifier.weight(1f),
                                placeholder = if (form.id != null) "留空则保留原密码" else "留空表示不修改",
                                maxLength = 128,
                            )
                            EpButton(
                                text = "生成",
                                onClick = {
                                    if (genOpen) {
                                        genOpen = false
                                    } else {
                                        genOpen = true
                                        rollPassword()
                                    }
                                },
                                dialog = true,
                            )
                        }
                        if (genOpen) {
                            Spacer(modifier = Modifier.height(8.dp))
                            VaultGeneratorPanel(
                                opts = genOpts,
                                preview = genPreview,
                                onOptsChange = { next ->
                                    genOpts = next
                                    rollPassword(next)
                                },
                                onRoll = { rollPassword() },
                                onUse = {
                                    if (genPreview.isNotEmpty()) {
                                        form = form.copy(password = genPreview)
                                        genOpen = false
                                    }
                                },
                            )
                        }
                        if (form.password.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).height(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    repeat(4) { index ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(
                                                    if (index < strength.score) strengthColor
                                                    else Color(0x40808080),
                                                ),
                                        )
                                    }
                                }
                                Text(
                                    text = "强度·${strengthLabel(strength.labelKey)}",
                                    color = strengthColor,
                                    fontSize = 12.sp,
                                )
                            }
                            if (strength.hints.isNotEmpty()) {
                                Text(
                                    text = strengthHintText,
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
                EpField("登录地址") {
                    EpInput(
                        value = form.url,
                        onValueChange = { form = form.copy(url = it) },
                        placeholder = "如：https://example.com",
                        maxLength = 500,
                    )
                }
            } else {
                EpField("保密内容") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        EpInput(
                            value = form.secret,
                            onValueChange = { form = form.copy(secret = it) },
                            placeholder = if (form.id != null) "留空则保留原有保密内容" else "粘贴 SecretKey、密文或其他需要保密的长文本",
                            singleLine = false,
                            minHeight = 154.dp,
                            maxLines = 7,
                            maxLength = 20000,
                            monospace = true,
                        )
                        Text(
                            text = "${form.secret.length}/20000",
                            color = palette.text3,
                            fontSize = 12.sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                    }
                }
            }
            EpField("标签") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val extra = tags.filter { it !in TAG_SUGGEST }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        (TAG_SUGGEST + extra).forEach { tg ->
                            val selected = tg in tags
                            ChoiceChip(
                                text = tg,
                                selected = selected,
                                onClick = {
                                    tags = if (selected) tags - tg else tags + tg
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    EpInput(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        placeholder = "输入后回车，便于搜索",
                        maxLength = 200,
                        onSubmit = {
                            val t = tagInput.trim()
                            if (t.isNotEmpty() && t !in tags) tags = tags + t
                            tagInput = ""
                        },
                    )
                }
            }
            EpField("备注") {
                EpInput(
                    value = form.note,
                    onValueChange = { form = form.copy(note = it) },
                    placeholder = "补充说明（可选）",
                    singleLine = false,
                    minHeight = 76.dp,
                    maxLines = 3,
                    maxLength = 1000,
                )
            }
        }
    }

    if (unlockVisible) {
        val item = unlockItem
        val secret = item != null && isSecret(item)
        val hint = if (secret) {
            "查看或复制「${item?.name ?: ""}」的保密内容，需要输入当前账号的登录密码。"
        } else {
            "查看或复制「${item?.name ?: ""}」的密码，需要输入当前账号的登录密码。"
        }
        EpDialog(
            title = "验证登录密码",
            onDismiss = {
                if (!unlockLoading) {
                    unlockVisible = false
                    unlockPassword = ""
                    unlockError = null
                    unlockItem = null
                }
            },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = {
                        if (!unlockLoading) {
                            unlockVisible = false
                            unlockPassword = ""
                            unlockError = null
                            unlockItem = null
                        }
                    },
                    enabled = !unlockLoading,
                    dialog = true,
                )
                EpButton(
                    text = if (unlockAction == "copy") "验证并复制" else "验证并查看",
                    onClick = { submitUnlock() },
                    kind = EpButtonKind.Primary,
                    enabled = unlockPassword.isNotEmpty() && !unlockLoading,
                    loading = unlockLoading,
                    dialog = true,
                )
            },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = hint,
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                )
                EpInput(
                    value = unlockPassword,
                    onValueChange = {
                        unlockPassword = it
                        if (unlockError != null) unlockError = null
                    },
                    modifier = Modifier.focusRequester(unlockFocus),
                    placeholder = "请输入登录密码",
                    enabled = !unlockLoading,
                    maxLength = 128,
                    password = true,
                    onSubmit = { submitUnlock() },
                )
                if (unlockError != null) {
                    Text(
                        text = unlockError.orEmpty(),
                        color = palette.danger,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }

    deleteTarget?.let { item ->
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除「${item.name}」吗？删除后无法恢复",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = { confirmDelete() },
            busy = deleting,
        )
    }
}

@Composable
private fun VaultCard(
    item: VaultItem,
    revealed: String?,
    canManage: Boolean,
    onToggleReveal: () -> Unit,
    onCopyValue: () -> Unit,
    onCopyUsername: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val secret = isSecret(item)
    val grayFill = if (palette.isDark) Color.White.copy(alpha = 0.10f) else Color(0x1F808080)
    val maskColor = if (palette.isDark) palette.text2 else Color(0xFF777777)

    EpCard(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.name,
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (secret) {
                        EpTag(text = "保密文本", kind = EpTagKind.Success, plain = true)
                    } else {
                        EpTag(text = vaultCategoryLabel(item.category), plain = true)
                    }
                    if (item.visibility == "PRIVATE") {
                        EpTag(text = "仅自己", kind = EpTagKind.Warning, plain = true)
                    }
                }
            }

            if (secret) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "保密内容",
                        color = palette.text2,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.width(52.dp),
                    )
                    if (!item.secretMasked.isNullOrEmpty()) {
                        Text(
                            text = item.secretMasked.orEmpty(),
                            color = maskColor,
                            fontSize = 13.sp,
                            letterSpacing = 2.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        VaultIconButton(
                            glyph = if (revealed != null) EpGlyph.Hide else EpGlyph.View,
                            tint = palette.text2,
                            onClick = onToggleReveal,
                        )
                        VaultIconButton(
                            glyph = EpGlyph.DocumentCopy,
                            tint = palette.text2,
                            onClick = onCopyValue,
                        )
                    } else {
                        Text(
                            text = "未保存保密内容",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (revealed != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(grayFill)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        SelectionContainer {
                            Text(
                                text = revealed.takeIf { it.isNotEmpty() } ?: "—",
                                color = palette.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 19.5.sp,
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "账号",
                        color = palette.text2,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.width(52.dp),
                    )
                    if (!item.username.isNullOrEmpty()) {
                        Text(
                            text = item.username.orEmpty(),
                            color = palette.text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        VaultIconButton(
                            glyph = EpGlyph.DocumentCopy,
                            tint = palette.text2,
                            onClick = onCopyUsername,
                        )
                    } else {
                        Text(
                            text = "未填账号",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "密码",
                        color = palette.text2,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.width(52.dp),
                    )
                    when {
                        revealed != null -> Text(
                            text = revealed.takeIf { it.isNotEmpty() } ?: "—",
                            color = palette.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        !item.passwordMasked.isNullOrEmpty() -> Text(
                            text = item.passwordMasked.orEmpty(),
                            color = maskColor,
                            fontSize = 13.sp,
                            letterSpacing = 2.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        else -> Text(
                            text = "未设置密码",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!item.passwordMasked.isNullOrEmpty()) {
                        VaultIconButton(
                            glyph = if (revealed != null) EpGlyph.Hide else EpGlyph.View,
                            tint = palette.text2,
                            onClick = onToggleReveal,
                        )
                        VaultIconButton(
                            glyph = EpGlyph.DocumentCopy,
                            tint = palette.text2,
                            onClick = onCopyValue,
                        )
                    }
                }
                if (!item.url.isNullOrEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "登录地址",
                            color = palette.text2,
                            fontSize = 13.sp,
                            maxLines = 1,
                            modifier = Modifier.width(52.dp),
                        )
                        Text(
                            text = item.url.orEmpty(),
                            color = palette.primary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .epClickable { onOpenUrl(item.url.orEmpty()) },
                        )
                    }
                }
            }

            if (!item.note.isNullOrEmpty()) {
                Text(
                    text = item.note.orEmpty(),
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )
            }

            val tgs = tagList(item)
            if (tgs.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tgs.forEach { tg ->
                        EpTag(text = tg, kind = EpTagKind.Info, plain = true)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "由 ${item.ownerName.orEmpty()} 录入",
                    color = palette.text2,
                    fontSize = 12.sp,
                )
                if (!item.updatedAt.isNullOrEmpty()) {
                    Text(
                        text = item.updatedAt.orEmpty().take(10),
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }
            }

            if (canManage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VaultIconButton(
                        glyph = EpGlyph.Edit,
                        tint = palette.text2,
                        onClick = onEdit,
                    )
                    VaultIconButton(
                        glyph = EpGlyph.Delete,
                        tint = palette.danger,
                        onClick = onDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultIconButton(
    glyph: EpGlyph,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(glyph = glyph, tint = tint, size = 15.dp)
    }
}

@Composable
private fun VaultKindTabs(
    options: List<Pair<String, String>>,
    value: String,
    fillWidth: Boolean,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(shape)
            .border(1.dp, palette.border, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (v, label) ->
            val selected = value == v
            val cellModifier = if (fillWidth) {
                Modifier.weight(1f)
            } else {
                Modifier.padding(horizontal = 2.dp)
            }
            Box(
                modifier = cellModifier
                    .fillMaxHeight()
                    .background(if (selected) palette.brand else Color.Transparent)
                    .epClickable { onChange(v) }
                    .padding(horizontal = if (fillWidth) 0.dp else 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) palette.brandText else palette.text2,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun VaultDropdown(
    options: List<Pair<String, String>>,
    value: String,
    modifier: Modifier = Modifier,
    compact: Boolean,
    menuWidth: Dp,
    onChange: (String) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (compact) 10.dp else 10.dp)
    val height = if (compact) 28.dp else 38.dp
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    val bg = palette.card
    val label = options.firstOrNull { it.first == value }?.second ?: value
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(bg, shape)
                .border(1.dp, borderColor, shape)
                .epClickable { open = true }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = palette.text,
                fontSize = if (compact) 12.sp else 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            EpGlyphIcon(EpGlyph.ArrowDown, palette.text2, size = 12.dp)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.width(menuWidth),
        ) {
            options.forEach { (v, text) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            color = if (v == value) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (v == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onChange(v)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun VaultCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = Modifier
            .size(14.dp)
            .clip(shape)
            .background(if (checked) palette.brand else Color.Transparent, shape)
            .border(1.dp, if (checked) palette.brand else palette.border, shape)
            .epClickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            EpGlyphIcon(EpGlyph.Check, palette.brandText, size = 10.dp)
        }
    }
}

@Composable
private fun VaultSlider(
    value: Int,
    min: Int,
    max: Int,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    val currentOnChange by rememberUpdatedState(onChange)
    val fraction = ((value - min).toFloat() / (max - min).toFloat()).coerceIn(0f, 1f)
    val thumbRadius = 6.dp
    val trackColor = if (palette.isDark) Color.White.copy(alpha = 0.22f) else Color(0xFFDCDCDC)
    fun valueAt(x: Float, width: Float, pad: Float): Int {
        val usable = (width - pad * 2f).coerceAtLeast(1f)
        val f = ((x - pad) / usable).coerceIn(0f, 1f)
        return (min + kotlin.math.round(f * (max - min))).toInt()
    }
    Canvas(
        modifier = modifier
            .height(24.dp)
            .pointerInput(min, max) {
                detectTapGestures { offset ->
                    currentOnChange(valueAt(offset.x, size.width.toFloat(), thumbRadius.toPx()))
                }
            }
            .pointerInput(min, max) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    currentOnChange(valueAt(change.position.x, size.width.toFloat(), thumbRadius.toPx()))
                }
            },
    ) {
        val cy = size.height / 2f
        val pad = thumbRadius.toPx()
        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
        val trackH = 4.dp.toPx()
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(pad, cy - trackH / 2f),
            size = Size(usable, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
        )
        drawRoundRect(
            color = palette.brand,
            topLeft = Offset(pad, cy - trackH / 2f),
            size = Size(usable * fraction, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
        )
        drawCircle(
            color = palette.brand,
            radius = thumbRadius.toPx(),
            center = Offset(pad + usable * fraction, cy),
        )
    }
}

@Composable
private fun GenCheckRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .height(26.dp)
            .epClickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VaultCheckbox(checked = checked, onCheckedChange = onChange)
        Text(text = label, color = palette.text, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun VaultGeneratorPanel(
    opts: PasswordGeneratorOptions,
    preview: String,
    onOptsChange: (PasswordGeneratorOptions) -> Unit,
    onRoll: () -> Unit,
    onUse: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val panelBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFBF8F2)
    val grayFill = if (palette.isDark) Color.White.copy(alpha = 0.10f) else Color(0x1F808080)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelBg, shape)
            .border(1.dp, palette.border, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(grayFill)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = preview.ifEmpty { "—" },
                color = palette.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("长度", color = palette.text, fontSize = 13.sp, maxLines = 1)
            VaultSlider(
                value = opts.length,
                min = 8,
                max = 64,
                modifier = Modifier.weight(1f),
                onChange = { onOptsChange(opts.copy(length = it)) },
            )
            Text(
                text = opts.length.toString(),
                color = palette.text,
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(20.dp),
            )
        }
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            GenCheckRow("大写字母", opts.upper) { onOptsChange(opts.copy(upper = it)) }
            GenCheckRow("小写字母", opts.lower) { onOptsChange(opts.copy(lower = it)) }
            GenCheckRow("数字", opts.digit) { onOptsChange(opts.copy(digit = it)) }
            GenCheckRow("符号", opts.symbol) { onOptsChange(opts.copy(symbol = it)) }
            GenCheckRow("不含易混淆字符（0 O 1 l I）", opts.noAmbiguous) { onOptsChange(opts.copy(noAmbiguous = it)) }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EpButton(text = "生成", onClick = onRoll, small = true)
            EpButton(
                text = "使用这个密码",
                onClick = onUse,
                kind = EpButtonKind.Primary,
                small = true,
                enabled = preview.isNotEmpty(),
            )
        }
    }
}
