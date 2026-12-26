package top.ihomy.app.nativeclient.features.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

@Composable
internal fun SettingsFamilyPanel(onOpenWeb: (String, String) -> Unit) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val user = env.session.currentUserSnapshot()
    val canManage = user?.permissions?.contains("family:manage") == true

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var coverImage by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(true) }
    var musicUrl by remember { mutableStateOf("") }
    var musicTitle by remember { mutableStateOf("") }
    var circleEnabled by remember { mutableStateOf(true) }
    var sharePolicy by remember { mutableStateOf("SELF_ONLY") }
    var shareToken by remember { mutableStateOf("") }
    var savingFamily by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }

    var circles by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var showCreateCircle by remember { mutableStateOf(false) }
    var newCircleName by remember { mutableStateOf("") }
    var creatingCircle by remember { mutableStateOf(false) }
    var showJoinCircle by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }
    var joiningCircle by remember { mutableStateOf(false) }
    var inviteVisible by remember { mutableStateOf(false) }
    var inviteCode by remember { mutableStateOf("") }
    var inviteExpiresAt by remember { mutableStateOf("") }
    var aliasTarget by remember { mutableStateOf<JsonObject?>(null) }
    var aliasValue by remember { mutableStateOf("") }
    var pendingConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var auditItems by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var auditTotal by remember { mutableStateOf(0) }
    var auditPage by remember { mutableStateOf(1) }
    val auditSize = 10

    var defaultFamilies by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var defaultSelected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var savingDefaults by remember { mutableStateOf(false) }
    var audited by remember { mutableStateOf(false) }

    var families by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var showJoinFamily by remember { mutableStateOf(false) }
    var joinInviteCode by remember { mutableStateOf("") }
    var joiningFamily by remember { mutableStateOf(false) }
    var showCreateFamily by remember { mutableStateOf(false) }
    var newFamilyName by remember { mutableStateOf("") }
    var creatingFamily by remember { mutableStateOf(false) }

    fun askConfirm(title: String, message: String, action: () -> Unit) {
        pendingConfirm = title to message
        pendingAction = action
    }

    fun loadCircles() {
        if (!env.session.isLoggedIn) return
        scope.launch {
            circles = runCatching { env.api.get<JsonElement>("/circle/list").asArray }.getOrDefault(emptyList()).mapNotNull { it as? JsonObject }
        }
    }

    fun loadShareDefaults() {
        if (!env.session.isLoggedIn || !canManage) return
        scope.launch {
            val data = runCatching { env.api.get<JsonElement>("/family/share-default").asObject }.getOrNull()
            defaultFamilies = data?.objects("families") ?: emptyList()
            defaultSelected = (data?.array("targetFamilyIds") ?: emptyList())
                .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() }
                .toSet()
        }
    }

    fun loadAudit(page: Int = 1) {
        if (!env.session.isLoggedIn) return
        scope.launch {
            val data = runCatching {
                env.api.get<JsonElement>("/family/share-audit", mapOf("page" to page.toString(), "size" to auditSize.toString())).asObject
            }.getOrNull()
            if (data != null) {
                auditItems = data.objects("items")
                auditTotal = data.int("total")
                auditPage = data.int("page", page).takeIf { it > 0 } ?: page
            } else {
                auditItems = emptyList()
                auditTotal = 0
            }
        }
    }

    fun loadFamilies() {
        if (!env.session.isLoggedIn) return
        scope.launch {
            families = runCatching { env.api.get<JsonElement>("/auth/families").asArray }.getOrDefault(emptyList()).mapNotNull { it as? JsonObject }
        }
    }

    fun saveFamily() {
        if (savingFamily) return
        savingFamily = true
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>(
                    "/family",
                    buildJsonObject {
                        put("name", name)
                        put("description", description)
                        put("coverImage", coverImage)
                        put("isPublic", if (isPublic) 1 else 0)
                        put("musicUrl", musicUrl)
                        put("musicTitle", musicTitle)
                        put("circleEnabled", if (circleEnabled) 1 else 0)
                        put("sharePolicy", sharePolicy)
                    },
                )
                context.toast("家庭设置已保存")
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingFamily = false
            }
        }
    }

    fun saveCirclePolicy(nextEnabled: Boolean, nextPolicy: String) {
        val previousEnabled = circleEnabled
        val previousPolicy = sharePolicy
        circleEnabled = nextEnabled
        sharePolicy = nextPolicy
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>(
                    "/family",
                    buildJsonObject {
                        put("circleEnabled", if (nextEnabled) 1 else 0)
                        put("sharePolicy", nextPolicy)
                    },
                )
                context.toast("设置已保存")
            } catch (e: Exception) {
                if (circleEnabled == nextEnabled && sharePolicy == nextPolicy) {
                    circleEnabled = previousEnabled
                    sharePolicy = previousPolicy
                }
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            }
        }
    }

    fun refreshCircles() {
        loadCircles()
        loadShareDefaults()
        loadAudit(1)
    }

    LaunchedEffect(user?.familyId) {
        loading = true
        val f = runCatching { env.api.get<JsonElement>("/family").asObject }.getOrNull()
        if (f != null) {
            name = f.string("name") ?: ""
            description = f.string("description") ?: ""
            coverImage = f.string("coverImage") ?: ""
            isPublic = f.intOrNull("isPublic")?.let { it != 0 } ?: true
            musicUrl = f.string("musicUrl") ?: ""
            musicTitle = f.string("musicTitle") ?: ""
            circleEnabled = f.intOrNull("circleEnabled")?.let { it != 0 } ?: true
            sharePolicy = f.string("sharePolicy") ?: "SELF_ONLY"
            shareToken = f.string("shareToken") ?: ""
        }
        loading = false
        loadFamilies()
        loadCircles()
        loadAudit(1)
        loadShareDefaults()
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val data = uploadUriToApi(context, env, "/file/upload", uri)?.asObject
                val url = data?.string("url") ?: data?.string("path")
                if (url.isNullOrBlank()) error("上传失败")
                coverImage = url
                context.toast("封面已上传，点击保存家庭设置生效")
            } catch (_: Exception) {
                context.toast("上传失败")
            }
        }
    }

    val shareUrl = if (shareToken.isBlank()) "" else AppConfig.webUrl("/?hid=$shareToken")

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsCard(title = "家庭设置") {
            EpField(label = "家庭名称") {
                EpInput(value = name, onValueChange = { name = it.take(50) }, maxLength = 50)
            }
            EpField(label = "简介") {
                EpInput(value = description, onValueChange = { description = it.take(200) }, singleLine = false, maxLines = 2, maxLength = 200)
            }
            EpField(label = "封面图片") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        EpButton(text = "上传封面", onClick = { coverPicker.launch("image/*") })
                        Box(
                            modifier = Modifier
                                .width(128.dp)
                                .height(72.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bg2)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (coverImage.isNotBlank()) {
                                AsyncImage(
                                    model = AppConfig.fileUrl(coverImage),
                                    contentDescription = "封面图片",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.width(128.dp).height(72.dp),
                                )
                            }
                        }
                        if (coverImage.isNotBlank()) {
                            EpButton(text = "移除", onClick = { coverImage = "" }, kind = EpButtonKind.DangerText, small = true)
                        }
                    }
                    HintText("建议上传横图，展示时会按位置自动裁切；会出现在顶栏、侧栏、家庭切换与搜索列表")
                }
            }
            EpField(label = "对访客公开") {
                IhomySwitch(checked = isPublic, onCheckedChange = { isPublic = it })
            }
            EpField(label = "家庭分享链接") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EpInput(value = shareUrl, onValueChange = {}, readOnly = true, modifier = Modifier.weight(1f), singleLine = true)
                        EpButton(
                            text = "复制链接",
                            onClick = {
                                if (context.copyPlainText("家庭分享链接", shareUrl)) context.toast("链接已复制") else context.toast("复制失败")
                            },
                            enabled = shareUrl.isNotBlank(),
                        )
                    }
                    HintText("访客需家庭开启「对访客公开」才能浏览公开内容")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                EpButton(text = "保存家庭设置", onClick = { saveFamily() }, kind = EpButtonKind.Primary, loading = savingFamily, enabled = !loading)
            }
        }

        if (env.session.isLoggedIn) {
            SettingsCard(title = "亲友圈") {
                HintText("亲友圈只决定「可以和谁互相分享」，入圈本身不会共享任何内容。")
                if (canManage) {
                    Spacer(Modifier.height(10.dp))
                    SettingsSwitchRow(
                        title = "允许使用亲友圈",
                        checked = circleEnabled,
                        onCheckedChange = { saveCirclePolicy(it, sharePolicy) },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("谁能把内容分享到圈外", color = palette.text, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    SettingsSelect(
                        value = sharePolicy,
                        options = listOf(
                            "SELF_ONLY" to "每位家人都能分享自己的内容",
                            "OWNER_ONLY" to "只有家长能分享家庭内容",
                            "OFF" to "关闭对外分享",
                        ),
                        onSelect = { saveCirclePolicy(circleEnabled, it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    HintText("关闭只影响之后能不能分享；已经分享出去的内容可以在下面收回。")
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canManage) {
                        EpButton(text = "新建亲友圈", onClick = { newCircleName = ""; showCreateCircle = true }, small = true)
                        EpButton(text = "用邀请码加入", onClick = { joinCode = ""; showJoinCircle = true }, small = true)
                    } else {
                        HintText("只有家长可以管理亲友圈", modifier = Modifier.weight(1f))
                    }
                    EpButton(text = "分享给我的", onClick = { onOpenWeb("/shared", "分享给我的") }, small = true)
                }

                Spacer(Modifier.height(8.dp))
                if (circles.isEmpty()) {
                    SettingsEmpty("还没有亲友圈，可以新建一个，或用邀请码加入。")
                } else {
                    circles.forEach { c ->
                        val id = c.long("id")
                        val mine = c.bool("mine")
                        val list = c.objects("families")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bg2.copy(alpha = 0.55f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(c.string("name") ?: "", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (mine) EpTag("我发起的", EpTagKind.Success)
                                Text("${list.size} 个家庭", color = palette.text2, fontSize = 12.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                list.forEach { fam ->
                                    val label = if (fam.bool("self")) "我家" else (fam.string("alias")?.takeIf { it.isNotBlank() } ?: fam.string("familyName") ?: "亲友家庭")
                                    Box(
                                        Modifier.clip(RoundedCornerShape(6.dp)).background(if (fam.bool("self")) palette.leafWash else palette.card)
                                            .padding(horizontal = 7.dp, vertical = 3.dp),
                                    ) {
                                        Text(label, color = if (fam.bool("self")) palette.leafInk else palette.text2, fontSize = 11.sp)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (mine && canManage) {
                                    EpButton(
                                        text = "邀请家庭",
                                        onClick = {
                                            scope.launch {
                                                try {
                                                    val data = env.api.post<JsonElement, JsonElement>("/circle/$id/invite", buildJsonObject {})
                                                    val obj = data.asObject
                                                    inviteCode = obj?.string("code") ?: data.toString().trim('"')
                                                    inviteExpiresAt = obj?.string("expiresAt") ?: ""
                                                    inviteVisible = true
                                                } catch (e: Exception) {
                                                    context.toast((e as? ApiError)?.userMessage ?: "邀请失败")
                                                }
                                            }
                                        },
                                        small = true,
                                    )
                                }
                                if (canManage) {
                                    EpButton(
                                        text = "圈内称呼",
                                        onClick = {
                                            aliasTarget = c
                                            aliasValue = c.string("myAlias") ?: ""
                                        },
                                        small = true,
                                    )
                                }
                                if (mine && canManage) {
                                    EpButton(
                                        text = "解散",
                                        onClick = {
                                            askConfirm("解散", "确认解散「${c.string("name") ?: ""}」？圈内家庭都会被移出，通过它分享出去的内容会全部收回。") {
                                                scope.launch {
                                                    try {
                                                        env.api.delete<Unit>("/circle/$id")
                                                        context.toast("亲友圈已解散")
                                                        refreshCircles()
                                                    } catch (e: Exception) {
                                                        context.toast((e as? ApiError)?.userMessage ?: "操作失败")
                                                    }
                                                }
                                            }
                                        },
                                        kind = EpButtonKind.Danger, plain = true, small = true,
                                    )
                                } else if (canManage) {
                                    EpButton(
                                        text = "退出",
                                        onClick = {
                                            askConfirm("退出", "确认退出「${c.string("name") ?: ""}」？之后不再收到这个圈的新分享，已分享的内容会收回。") {
                                                scope.launch {
                                                    try {
                                                        env.api.post<Unit, JsonElement>("/circle/$id/leave", buildJsonObject {})
                                                        context.toast("已退出亲友圈")
                                                        refreshCircles()
                                                    } catch (e: Exception) {
                                                        context.toast((e as? ApiError)?.userMessage ?: "操作失败")
                                                    }
                                                }
                                            }
                                        },
                                        kind = EpButtonKind.Danger, plain = true, small = true,
                                    )
                                }
                            }
                            if (mine && canManage) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    list.filter { !it.bool("self") }.forEach { fam ->
                                        val famName = fam.string("alias")?.takeIf { it.isNotBlank() } ?: fam.string("familyName") ?: ""
                                        EpButton(
                                            text = "移出 $famName",
                                            onClick = {
                                                askConfirm("移出", "确认把「$famName」移出这个圈？之后它看不到这个圈分享的内容。") {
                                                    scope.launch {
                                                        try {
                                                            env.api.delete<Unit>("/circle/$id/family/${fam.long("familyId")}")
                                                            context.toast("已移出")
                                                            refreshCircles()
                                                        } catch (e: Exception) {
                                                            context.toast((e as? ApiError)?.userMessage ?: "操作失败")
                                                        }
                                                    }
                                                }
                                            },
                                            kind = EpButtonKind.DangerText, small = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (canManage) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("默认分享", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (defaultFamilies.isNotEmpty()) {
                            EpButton(
                                text = "保存",
                                onClick = {
                                    if (savingDefaults) return@EpButton
                                    savingDefaults = true
                                    scope.launch {
                                        try {
                                            val ids = defaultSelected.toList()
                                            val body = buildJsonObject {
                                                put("targetFamilyIds", kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                                            }
                                            val data = env.api.put<JsonElement, JsonElement>("/family/share-default", body).asObject
                                            if (data != null) {
                                                defaultFamilies = data.objects("families")
                                                defaultSelected = data.array("targetFamilyIds").mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() }.toSet()
                                            }
                                            context.toast("默认分享家庭已保存")
                                        } catch (e: Exception) {
                                            context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                                        } finally {
                                            savingDefaults = false
                                        }
                                    }
                                },
                                kind = EpButtonKind.Primary, plain = true, small = true, loading = savingDefaults,
                            )
                        }
                    }
                    HintText("发内容选「亲友圈」时，默认勾选这些家庭；每次发布都可以临时改。")
                    if (defaultFamilies.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        HintText("还没有可选的圈内家庭，先创建或加入亲友圈。")
                    } else {
                        Spacer(Modifier.height(4.dp))
                        defaultFamilies.forEach { fam ->
                            val fid = fam.long("familyId")
                            val selected = defaultSelected.contains(fid)
                            Row(
                                modifier = Modifier.fillMaxWidth().epClickable {
                                    defaultSelected = if (selected) defaultSelected - fid else defaultSelected + fid
                                }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    Modifier.size(16.dp).clip(RoundedCornerShape(4.dp))
                                        .background(if (selected) palette.brand else Color.Transparent)
                                        .border(1.dp, if (selected) palette.brand else palette.border, RoundedCornerShape(4.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) Text("✓", color = palette.brandText, fontSize = 11.sp)
                                }
                                Text(
                                    (fam.string("alias")?.takeIf { it.isNotBlank() } ?: fam.string("familyName") ?: "") +
                                        (fam.string("circleName")?.let { if (it.isNotBlank()) " · $it" else "" } ?: ""),
                                    color = palette.text, fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            }

            SettingsCard(title = "分享记录") {
                HintText("本家庭分享给其他家庭的内容都记在这里，随时可以收回。")
                if (auditItems.isEmpty()) {
                    SettingsEmpty("还没有分享给其他家庭的内容")
                } else {
                    Spacer(Modifier.height(6.dp))
                    auditItems.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(auditKind(row.string("contentType")), color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "分享给 ${row.string("targetFamilyName")?.takeIf { it.isNotBlank() } ?: "—"}",
                                color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(1f),
                            )
                            row.string("circleName")?.takeIf { it.isNotBlank() }?.let {
                                Text(it, color = palette.text3, fontSize = 11.sp)
                            }
                            Text(formatDateTime(row.string("createdAt")), color = palette.text3, fontSize = 11.sp)
                        }
                    }
                    if (auditTotal > auditSize) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EpButton(
                                text = "上一页",
                                onClick = { loadAudit((auditPage - 1).coerceAtLeast(1)) },
                                enabled = auditPage > 1, small = true,
                            )
                            Text("第 $auditPage / ${(auditTotal + auditSize - 1) / auditSize} 页", color = palette.text2, fontSize = 12.sp)
                            EpButton(
                                text = "下一页",
                                onClick = { loadAudit(auditPage + 1) },
                                enabled = auditPage * auditSize < auditTotal, small = true,
                            )
                        }
                    }
                    if (canManage) {
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            EpButton(
                                text = "全部收回",
                                onClick = {
                                    askConfirm("全部收回", "确认收回本家庭分享出去的全部内容？其他家庭会立即看不到。") {
                                        scope.launch {
                                            try {
                                                val data = env.api.post<JsonElement, JsonElement>("/family/share-audit/revoke-all", buildJsonObject {}).asObject
                                                context.toast("已收回 ${data?.int("revoked") ?: 0} 条分享")
                                                loadAudit(1)
                                            } catch (e: Exception) {
                                                context.toast((e as? ApiError)?.userMessage ?: "操作失败")
                                            }
                                        }
                                    }
                                },
                                kind = EpButtonKind.Danger, plain = true,
                            )
                        }
                    }
                }
            }
        }

        SettingsBgmSection(onOpenWeb)

        SettingsCard(title = "当前家庭") {
            if (families.isEmpty()) {
                SettingsEmpty("暂无数据")
            } else {
                families.forEach { fam ->
                    val fid = fam.long("familyId")
                    val current = fam.bool("isCurrent")
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(palette.bg2),
                            contentAlignment = Alignment.Center,
                        ) {
                            val cover = fam.string("coverImage")
                            if (!cover.isNullOrBlank()) {
                                AsyncImage(
                                    model = AppConfig.fileUrl(cover),
                                    contentDescription = fam.string("name") ?: "家庭",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(56.dp),
                                )
                            } else {
                                Text((fam.string("name") ?: "i").take(1), color = palette.text2, fontSize = 18.sp)
                            }
                        }
                        Text(fam.string("name") ?: "", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (current) {
                            EpTag("当前家庭", EpTagKind.Success)
                        } else {
                            EpButton(
                                text = "切换",
                                onClick = {
                                    scope.launch {
                                        try {
                                            env.session.switchFamily(fid, true)
                                            context.toast("切换家庭 ✓")
                                            loadFamilies()
                                        } catch (e: Exception) {
                                            context.toast((e as? ApiError)?.userMessage ?: "操作失败")
                                        }
                                    }
                                },
                                kind = EpButtonKind.Primary, plain = true, small = true,
                            )
                        }
                    }
                }
            }
        }

        SettingsCard(title = "加入新家庭") {
            EpButton(text = "加入新家庭", onClick = { joinInviteCode = ""; showJoinFamily = true })
            Spacer(Modifier.height(8.dp))
            HintText("有邀请码就直接加入另一个家庭;当前家庭不变,加入后可回到上方切换。")
            Spacer(Modifier.height(4.dp))
            HintText("没有邀请码?到「家庭成员」页搜索公开家庭并申请加入。")
        }

        SettingsCard(title = "创建新家庭") {
            EpButton(text = "创建新家庭", onClick = { newFamilyName = ""; showCreateFamily = true })
            Spacer(Modifier.height(8.dp))
            HintText("你将成为新家庭的家长，创建后自动切换过去，可随时切回原家庭。")
        }
    }

    if (showCreateCircle) {
        EpDialog(
            title = "新建亲友圈",
            onDismiss = { if (!creatingCircle) showCreateCircle = false },
            width = 380.dp,
            footer = {
                EpButton(text = "取消", onClick = { showCreateCircle = false }, enabled = !creatingCircle, dialog = true)
                EpButton(
                    text = "创建",
                    onClick = {
                        val n = newCircleName.trim()
                        if (n.isEmpty() || creatingCircle) return@EpButton
                        creatingCircle = true
                        scope.launch {
                            try {
                                val created = env.api.post<JsonElement, JsonElement>("/circle", buildJsonObject { put("name", n) }).asObject
                                showCreateCircle = false
                                context.toast("亲友圈已创建")
                                loadCircles()
                                val code = created?.string("inviteCode")
                                if (!code.isNullOrBlank()) {
                                    inviteCode = code
                                    inviteExpiresAt = created?.string("inviteExpiresAt") ?: ""
                                    inviteVisible = true
                                }
                            } catch (e: Exception) {
                                context.toast((e as? ApiError)?.userMessage ?: "创建失败")
                            } finally {
                                creatingCircle = false
                            }
                        }
                    },
                    kind = EpButtonKind.Primary, enabled = newCircleName.trim().isNotEmpty() && !creatingCircle, loading = creatingCircle, dialog = true,
                )
            },
        ) {
            HintText("给圈子起个名字，例如「姥姥家」「周末搭子」。")
            Spacer(Modifier.height(8.dp))
            EpInput(value = newCircleName, onValueChange = { newCircleName = it.take(30) }, placeholder = "亲友圈名称", maxLength = 30)
        }
    }

    if (showJoinCircle) {
        EpDialog(
            title = "用邀请码加入",
            onDismiss = { if (!joiningCircle) showJoinCircle = false },
            width = 380.dp,
            footer = {
                EpButton(text = "取消", onClick = { showJoinCircle = false }, enabled = !joiningCircle, dialog = true)
                EpButton(
                    text = "确定",
                    onClick = {
                        val c = joinCode.trim()
                        if (c.isEmpty() || joiningCircle) return@EpButton
                        joiningCircle = true
                        scope.launch {
                            try {
                                env.api.post<JsonElement, JsonElement>("/circle/join", buildJsonObject { put("code", c) })
                                showJoinCircle = false
                                joinCode = ""
                                context.toast("已加入亲友圈")
                                refreshCircles()
                            } catch (e: Exception) {
                                context.toast((e as? ApiError)?.userMessage ?: "加入失败")
                            } finally {
                                joiningCircle = false
                            }
                        }
                    },
                    kind = EpButtonKind.Primary, enabled = joinCode.trim().isNotEmpty() && !joiningCircle, loading = joiningCircle, dialog = true,
                )
            },
        ) {
            HintText("向对方要 8 位邀请码，填进来就能入圈。")
            Spacer(Modifier.height(8.dp))
            EpInput(value = joinCode, onValueChange = { joinCode = it.take(8) }, placeholder = "邀请码", maxLength = 8)
        }
    }

    if (inviteVisible) {
        EpDialog(
            title = "邀请家庭",
            onDismiss = { inviteVisible = false },
            width = 380.dp,
            footer = { EpButton(text = "关闭", onClick = { inviteVisible = false }, kind = EpButtonKind.Primary, dialog = true) },
        ) {
            HintText("把邀请码发给对方，7 天内有效；对方入圈后也看不到以前的分享。")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpInput(value = inviteCode, onValueChange = {}, readOnly = true, modifier = Modifier.weight(1f), singleLine = true)
                EpButton(
                    text = "复制",
                    onClick = {
                        if (context.copyPlainText("邀请码", inviteCode)) context.toast("邀请码已复制") else context.toast("复制失败，请手动记下邀请码")
                    },
                    small = true,
                )
            }
            if (inviteExpiresAt.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                HintText("有效期至 ${formatDateTime(inviteExpiresAt)}")
            }
        }
    }

    aliasTarget?.let { c ->
        EpDialog(
            title = "圈内称呼",
            onDismiss = { aliasTarget = null },
            width = 380.dp,
            footer = {
                EpButton(text = "取消", onClick = { aliasTarget = null }, dialog = true)
                EpButton(
                    text = "保存",
                    onClick = {
                        val v = aliasValue.trim()
                        scope.launch {
                            try {
                                env.api.put<Unit, JsonElement>("/circle/${c.long("id")}/alias", buildJsonObject { put("alias", v) })
                                context.toast("称呼已保存")
                                aliasTarget = null
                                refreshCircles()
                            } catch (e: Exception) {
                                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                            }
                        }
                    },
                    kind = EpButtonKind.Primary, dialog = true,
                )
            },
        ) {
            HintText("其他家庭会看到这个称呼，留空就用家庭名。")
            Spacer(Modifier.height(8.dp))
            EpInput(value = aliasValue, onValueChange = { aliasValue = it }, placeholder = "圈内称呼")
        }
    }

    if (showJoinFamily) {
        EpDialog(
            title = "加入新家庭",
            onDismiss = { if (!joiningFamily) showJoinFamily = false },
            width = 380.dp,
            footer = {
                EpButton(text = "取消", onClick = { showJoinFamily = false }, enabled = !joiningFamily, dialog = true)
                EpButton(
                    text = if (joiningFamily) "加入中..." else "加入",
                    onClick = {
                        val code = joinInviteCode.trim()
                        if (code.isEmpty() || joiningFamily) return@EpButton
                        joiningFamily = true
                        scope.launch {
                            try {
                                env.api.post<Unit, JsonElement>("/auth/join", buildJsonObject { put("inviteCode", code) })
                                showJoinFamily = false
                                context.toast("已加入该家庭,可在上方切换到新家庭")
                                loadFamilies()
                            } catch (e: Exception) {
                                context.toast((e as? ApiError)?.userMessage ?: "操作失败")
                            } finally {
                                joiningFamily = false
                            }
                        }
                    },
                    kind = EpButtonKind.Primary, enabled = joinInviteCode.trim().isNotEmpty() && !joiningFamily, loading = joiningFamily, dialog = true,
                )
            },
        ) {
            EpInput(value = joinInviteCode, onValueChange = { joinInviteCode = it.take(64) }, placeholder = "请输入邀请码", maxLength = 64)
        }
    }

    if (showCreateFamily) {
        EpDialog(
            title = "创建新家庭",
            onDismiss = { if (!creatingFamily) showCreateFamily = false },
            width = 380.dp,
            footer = {
                EpButton(text = "取消", onClick = { showCreateFamily = false }, enabled = !creatingFamily, dialog = true)
                EpButton(
                    text = if (creatingFamily) "创建中..." else "创建",
                    onClick = {
                        val n = newFamilyName.trim()
                        if (n.isEmpty() || creatingFamily) return@EpButton
                        creatingFamily = true
                        scope.launch {
                            try {
                                val created = env.api.post<JsonElement, JsonElement>("/family", buildJsonObject { put("name", n) }).asObject
                                val id = created?.longOrNull("id")
                                if (id != null) {
                                    env.session.switchFamily(id, true)
                                    context.toast("家庭创建成功，已切换到新家庭")
                                    loadFamilies()
                                    val f = runCatching { env.api.get<JsonElement>("/family").asObject }.getOrNull()
                                    if (f != null) {
                                        name = f.string("name") ?: ""
                                        description = f.string("description") ?: ""
                                        coverImage = f.string("coverImage") ?: ""
                                        shareToken = f.string("shareToken") ?: ""
                                    }
                                } else {
                                    context.toast("家庭已创建，请在列表中选择家庭")
                                    loadFamilies()
                                }
                                showCreateFamily = false
                            } catch (e: Exception) {
                                context.toast((e as? ApiError)?.userMessage ?: "创建失败")
                            } finally {
                                creatingFamily = false
                            }
                        }
                    },
                    kind = EpButtonKind.Primary, enabled = newFamilyName.trim().isNotEmpty() && !creatingFamily, loading = creatingFamily, dialog = true,
                )
            },
        ) {
            HintText("你将成为新家庭的家长,创建后自动切换到新家庭。")
            Spacer(Modifier.height(8.dp))
            EpInput(value = newFamilyName, onValueChange = { newFamilyName = it }, placeholder = "如:张家的小院")
        }
    }

    pendingConfirm?.let { (title, message) ->
        EpConfirmDialog(
            title = title,
            message = message,
            onDismiss = { pendingConfirm = null; pendingAction = null },
            onConfirm = {
                val action = pendingAction
                pendingConfirm = null
                pendingAction = null
                action?.invoke()
            },
        )
    }
}

private fun auditKind(code: String?): String = when (code) {
    "photo" -> "照片"
    "album" -> "相册"
    "video" -> "视频"
    "blog" -> "博客"
    "diary" -> "日记"
    "wish" -> "愿望"
    "book" -> "图书"
    "anniversary" -> "纪念日"
    "reminder" -> "提醒"
    else -> code.orEmpty()
}
