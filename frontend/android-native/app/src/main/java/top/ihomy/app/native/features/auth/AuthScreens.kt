package top.ihomy.app.nativeclient.features.auth

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.IhomyTextField
import top.ihomy.app.nativeclient.core.design.IhomyWordmark
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PrimaryButton
import top.ihomy.app.nativeclient.core.design.WebField
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.findActivity

private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

private enum class AuthScreen { Login, Register, Forgot, ResetPassword }

private enum class RegMode { Create, Join }

private data class AuthLink(
    val register: Boolean = false,
    val invite: String = "",
    val privacy: Boolean = false,
    val forgot: Boolean = false,
    val resetToken: String = "",
)

/** 冷启动时只消费一次 Intent data，避免退出登录后重复进入旧的注册/重置链接。 */
private object AuthLinkGate {
    private var consumed: String? = null

    fun take(uri: Uri?): Uri? {
        val key = uri?.toString() ?: return null
        if (key == consumed) return null
        consumed = key
        return uri
    }
}

private fun parseAuthLink(uri: Uri?): AuthLink {
    if (uri == null) return AuthLink()
    return runCatching {
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val rawPath = (uri.path ?: "").lowercase().trimEnd('/')
        fun query(name: String): String = uri.getQueryParameter(name).orEmpty()
        val target = when (scheme) {
            "http", "https" -> rawPath.ifEmpty { "/" }
            "ihomy", "ihomy-app" -> when {
                host.isNotBlank() -> "/$host" + if (rawPath.isNotBlank()) rawPath else ""
                else -> rawPath.ifEmpty { "/" }
            }
            else -> return@runCatching AuthLink()
        }
        when (target) {
            "/reset-password" -> {
                val token = query("token").trim()
                AuthLink(resetToken = token, forgot = token.isEmpty())
            }
            "/login" -> {
                val invite = query("invite").trim()
                AuthLink(
                    register = query("register") == "1" || invite.isNotEmpty(),
                    invite = invite,
                    privacy = query("privacy") == "1",
                )
            }
            "/privacy" -> AuthLink(privacy = true)
            else -> AuthLink()
        }
    }.getOrDefault(AuthLink())
}

private fun normalizeResetToken(raw: String): String {
    val value = raw.trim()
    if (!value.contains("token=")) return value
    val token = value.substringAfter("token=", "").substringBefore('&').substringBefore('#').trim()
    return runCatching { Uri.decode(token) }.getOrDefault(token).trim()
}

private fun decodeCaptchaImage(image: String): ImageBitmap? {
    if (image.isBlank()) return null
    val raw = image.substringAfter(',', image).trim()
    return try {
        val bytes = Base64.decode(raw, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

private data class LoginBlob(val color: Color, val topPct: Float, val leftPct: Float, val sizeDp: Int)

private val LOGIN_BLOBS = listOf(
    LoginBlob(Color(0xFF9CD0B5), 0.08f, 0.06f, 340),
    LoginBlob(Color(0xFFEDDB8C), 0.55f, 0.62f, 300),
    LoginBlob(Color(0xFFECC0AC), 0.70f, 0.12f, 260),
    LoginBlob(Color(0xFFA8C9DE), 0.15f, 0.70f, 280),
)

@Composable
private fun LoginBlobs(palette: Palette) {
    val opacity = if (palette.isDark) 0.1f else 0.4f
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        LOGIN_BLOBS.forEach { blob ->
            val diameter = blob.sizeDp.dp.toPx()
            val center = Offset(w * blob.leftPct + diameter / 2f, h * blob.topPct + diameter / 2f)
            val radius = diameter / 2f + 60.dp.toPx()
            val c = blob.color.copy(alpha = opacity)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to c,
                        0.58f to c,
                        1f to Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}

/**
 * 登录 / 注册 / 忘记密码 / 设置新密码共用的原生卡片外壳，沿用 Login.vue 的暖米渐变与主题适配。
 */
@Composable
private fun AuthPage(
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current

    // .login-page 背景:浅色固定暖米渐变(135deg 三段),深色 bg→bg2→card,流动玻璃贴近极光底
    val pageBrush = when {
        palette.isLiquid -> Brush.linearGradient(listOf(palette.bg, palette.bg2, palette.card))
        palette.isDark -> Brush.linearGradient(listOf(palette.bg, palette.bg2, palette.card))
        else -> Brush.linearGradient(
            listOf(Color(0xFFEDE4D3), Color(0xFFE2D8C4), Color(0xFFD6CBB4)),
        )
    }
    val cardShape = RoundedCornerShape(if (palette.isLiquid) 30.dp else 16.dp)
    val cardBg = when {
        palette.isWarm -> palette.card
        palette.isDark -> palette.card.copy(alpha = 0.55f)
        palette.isLiquid -> palette.card.copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.7f)
    }
    val cardBorder = when {
        palette.isWarm -> palette.border
        palette.isDark -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.5f)
    }
    val cardShadow = if (palette.isDark) Color(0x66000000) else Color(0x263A2E22)
    val cardPadH = if (device.isPhone) 20.dp else 28.dp
    val cardPadV = if (device.isPhone) 24.dp else 32.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // html.theme-warm .bg-blobs { display: none }
        if (!palette.isWarm && !palette.isLiquid) {
            LoginBlobs(palette)
        }
        val cardWidth = if (device.isPhone) {
            minOf(maxWidth * 0.92f, 400.dp)
        } else {
            minOf(maxWidth - 32.dp, 400.dp)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(cardWidth)
                    .shadow(18.dp, cardShape, ambientColor = cardShadow, spotColor = cardShadow)
                    .clip(cardShape)
                    .background(cardBg, cardShape)
                    .border(1.dp, cardBorder, cardShape)
                    .padding(horizontal = cardPadH, vertical = cardPadV),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    IhomyWordmark(fontSize = if (device.isPhone) 22 else 26)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    color = palette.text2,
                    fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(24.dp))
                content()
            }
        }
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String? = null,
    error: String? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        WebField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            placeholder = placeholder,
            password = password,
            keyboardType = keyboardType,
            imeAction = imeAction,
        )
        if (error != null) {
            Spacer(Modifier.height(3.dp))
            Text(text = error, color = palette.danger, fontSize = 12.sp)
        }
    }
}

@Composable
private fun AuthCaptchaField(
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    bitmap: ImageBitmap?,
    loading: Boolean,
    failed: Boolean,
    onRefresh: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "验证码",
            color = if (palette.isWarm) palette.text else palette.text2,
            fontSize = 14.sp,
            lineHeight = 22.sp,
        )
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WebField(
                value = value,
                onValueChange = onValueChange,
                label = "",
                modifier = Modifier.weight(1f),
                placeholder = "输入右侧验证码（测试环境固定 qwer）",
                imeAction = ImeAction.Done,
            )
            Spacer(Modifier.width(10.dp))
            val captchaShape = RoundedCornerShape(4.dp)
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .widthIn(min = 96.dp)
                    .clip(captchaShape)
                    .border(1.dp, palette.border, captchaShape)
                    .clickable(enabled = !loading) { onRefresh() },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "图形验证码",
                        contentScale = ContentScale.FillHeight,
                        modifier = Modifier.height(32.dp).widthIn(min = 96.dp),
                    )
                } else {
                    Text(
                        text = when {
                            loading -> "加载中…"
                            failed -> "加载失败，点击重试"
                            else -> "点击刷新"
                        },
                        color = palette.text2,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(3.dp))
            Text(text = error, color = palette.danger, fontSize = 12.sp)
        }
    }
}

@Composable
private fun AuthSubmitButton(
    text: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val submitShape = RoundedCornerShape(12.dp)
    val canSubmit = enabled && !loading
    val bg = if (enabled) palette.brand else palette.card2
    val fg = if (enabled) palette.brandText else palette.text3
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (device.isPhone) 44.dp else 32.dp)
            .clip(submitShape)
            .background(bg, submitShape)
            .clickable(enabled = canSubmit) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = fg,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = fg,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun RegisterModeSelector(
    mode: RegMode,
    enabled: Boolean,
    onSelect: (RegMode) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val options = listOf(
        RegMode.Create to "创建新家庭",
        RegMode.Join to "用邀请码加入",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(shape)
            .border(1.dp, palette.border, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, (item, label) ->
            if (index > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(palette.border),
                )
            }
            val active = item == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (active) palette.brand else Color.Transparent)
                    .clickable(enabled = enabled && !active) { onSelect(item) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) palette.brandText else palette.text2,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun AuthToggle(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.leafInk.copy(alpha = if (enabled) 1f else 0.5f),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoginLinks(
    onForgot: () -> Unit,
    onPrivacy: () -> Unit,
    onAndroidApp: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LoginLink("忘记密码？", onClick = onForgot)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(1.dp).height(14.dp).background(palette.border))
                LoginLink("隐私协议与注销进度", onClick = onPrivacy)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(1.dp).height(14.dp).background(palette.border))
                LoginLink("安卓客户端下载", onClick = onAndroidApp)
            }
        }
    }
}

@Composable
private fun LoginLink(text: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 12.sp,
        lineHeight = 16.2.sp,
        maxLines = 1,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
    )
}

/**
 * 原生登录入口。注册 / 忘记密码 / 设置新密码 / 隐私政策都在同一状态机内切换，不跳外部浏览器。
 * 默认参数保持 App.kt 现有 `LoginScreen()` 调用兼容，并支持 URL query / Intent data 等价直达。
 */
@Composable
fun LoginScreen(
    initialRegister: Boolean = false,
    initialInviteCode: String = "",
    initialPrivacy: Boolean = false,
    initialResetToken: String = "",
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    val launchLink = remember {
        parseAuthLink(AuthLinkGate.take(context.findActivity()?.intent?.data))
    }
    val startInvite = initialInviteCode.trim().ifBlank { launchLink.invite }.trim()
    val startRegister = initialRegister || launchLink.register || startInvite.isNotBlank()
    val startResetToken = initialResetToken.trim().ifBlank { launchLink.resetToken }.trim()

    var screen by remember {
        mutableStateOf(
            when {
                startResetToken.isNotBlank() -> AuthScreen.ResetPassword
                launchLink.forgot -> AuthScreen.Forgot
                startRegister -> AuthScreen.Register
                else -> AuthScreen.Login
            },
        )
    }
    var regMode by remember { mutableStateOf(if (startInvite.isNotBlank()) RegMode.Join else RegMode.Create) }
    var showPrivacy by remember { mutableStateOf(initialPrivacy || launchLink.privacy) }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var familyName by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf(startInvite) }

    var forgotEmail by remember { mutableStateOf("") }
    var resetToken by remember { mutableStateOf(startResetToken) }
    var resetPassword by remember { mutableStateOf("") }
    var resetConfirm by remember { mutableStateOf("") }

    var captchaId by remember { mutableStateOf("") }
    var captchaCode by remember { mutableStateOf("") }
    var captchaBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var captchaLoading by remember { mutableStateOf(false) }
    var captchaFailed by remember { mutableStateOf(false) }
    var captchaRequest by remember { mutableStateOf(0) }

    var loading by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var formError by remember { mutableStateOf<String?>(null) }

    var policy by remember { mutableStateOf<PrivacyPolicy?>(null) }
    var policyLoading by remember { mutableStateOf(false) }
    var policyFailed by remember { mutableStateOf(false) }
    var privacyVersion by remember { mutableStateOf("") }
    var policyRequest by remember { mutableStateOf(0) }

    fun clearFieldError(key: String) {
        if (errors.containsKey(key)) errors = errors - key
        if (formError != null) formError = null
    }

    fun clearErrors() {
        errors = emptyMap()
        formError = null
    }

    fun refreshCaptcha() {
        val request = ++captchaRequest
        captchaLoading = true
        captchaFailed = false
        captchaBitmap = null
        captchaCode = ""
        scope.launch {
            try {
                val captcha = env.session.fetchCaptcha()
                if (request != captchaRequest) return@launch
                captchaId = captcha.captchaId
                val bitmap = decodeCaptchaImage(captcha.image)
                captchaBitmap = bitmap
                captchaFailed = bitmap == null
            } catch (_: Exception) {
                if (request == captchaRequest) {
                    captchaId = ""
                    captchaBitmap = null
                    captchaFailed = true
                }
            } finally {
                if (request == captchaRequest) captchaLoading = false
            }
        }
    }

    fun loadPolicy() {
        val request = ++policyRequest
        privacyVersion = ""
        policy = null
        policyLoading = true
        policyFailed = false
        scope.launch {
            try {
                val loaded = fetchPolicy(env.http)
                if (request != policyRequest) return@launch
                policy = loaded
            } catch (_: Exception) {
                if (request == policyRequest) policyFailed = true
            } finally {
                if (request == policyRequest) policyLoading = false
            }
        }
    }

    fun switchToLogin(clearEmail: Boolean) {
        if (loading) return
        clearErrors()
        password = ""
        confirmPassword = ""
        captchaCode = ""
        privacyVersion = ""
        policyRequest += 1
        policy = null
        policyFailed = false
        policyLoading = false
        if (clearEmail) email = ""
        screen = AuthScreen.Login
    }

    fun openRegister() {
        if (loading) return
        clearErrors()
        email = ""
        password = ""
        confirmPassword = ""
        captchaCode = ""
        privacyVersion = ""
        policy = null
        policyFailed = false
        screen = AuthScreen.Register
    }

    fun openForgot() {
        if (loading) return
        clearErrors()
        forgotEmail = ""
        captchaCode = ""
        screen = AuthScreen.Forgot
    }

    fun openResetPassword(token: String) {
        if (loading) return
        clearErrors()
        resetToken = token
        resetPassword = ""
        resetConfirm = ""
        screen = AuthScreen.ResetPassword
    }

    fun backToLogin() {
        if (loading) return
        clearErrors()
        resetToken = ""
        resetPassword = ""
        resetConfirm = ""
        screen = AuthScreen.Login
    }

    fun submitLogin() {
        if (loading) return
        val trimmedEmail = email.trim()
        val trimmedCode = captchaCode.trim()
        val next = mutableMapOf<String, String>()
        if (trimmedEmail.isEmpty()) {
            next["email"] = "请输入注册邮箱"
        } else if (!EMAIL_REGEX.matches(trimmedEmail)) {
            next["email"] = "邮箱格式不正确"
        }
        if (password.isEmpty()) next["password"] = "请输入密码"
        if (trimmedCode.isEmpty()) next["captcha"] = "请输入验证码"
        errors = next
        formError = null
        if (next.isNotEmpty()) return
        loading = true
        scope.launch {
            try {
                env.session.login(trimmedEmail, password, captchaId, trimmedCode)
                Toast.makeText(context, "登录成功", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                formError = (e as? ApiError)?.userMessage ?: "登录失败，请稍后重试"
                // 验证码一次性，失败后立即刷新
                refreshCaptcha()
            } finally {
                loading = false
            }
        }
    }

    fun submitRegister() {
        if (loading || privacyVersion.isBlank()) return
        val trimmedEmail = email.trim()
        val trimmedCode = captchaCode.trim()
        val trimmedInvite = inviteCode.trim()
        val joining = regMode == RegMode.Join
        val next = mutableMapOf<String, String>()
        if (joining) {
            if (trimmedInvite.isEmpty()) next["inviteCode"] = "请输入邀请码"
        } else if (familyName.trim().isEmpty()) {
            next["familyName"] = "请输入家庭名称"
        }
        if (trimmedEmail.isEmpty()) {
            next["email"] = "请输入注册邮箱"
        } else if (!EMAIL_REGEX.matches(trimmedEmail)) {
            next["email"] = "邮箱格式不正确"
        }
        if (password.isEmpty()) next["password"] = "请输入密码"
        if (confirmPassword.isEmpty()) {
            next["confirmPassword"] = "请再次输入密码"
        } else if (confirmPassword != password) {
            next["confirmPassword"] = "两次输入的密码不一致"
        }
        if (trimmedCode.isEmpty()) next["captcha"] = "请输入验证码"
        errors = next
        formError = null
        if (next.isNotEmpty()) return
        loading = true
        scope.launch {
            try {
                val body = buildJsonObject {
                    put("privacyAccepted", true)
                    put("privacyVersion", privacyVersion)
                    put("email", trimmedEmail)
                    put("password", password)
                    put("confirmPassword", confirmPassword)
                    put("captchaId", captchaId)
                    put("captchaCode", trimmedCode)
                    put("familyName", if (joining) "" else familyName)
                    put("inviteCode", if (joining) trimmedInvite else "")
                }.toString()
                decodeEnvelopeData<Unit>(env.http.postJson("/auth/register", body))
                Toast.makeText(
                    context,
                    if (joining) "已加入家庭，请登录" else "家庭创建成功，请登录",
                    Toast.LENGTH_SHORT,
                ).show()
                // 注册成功后不自动登录：回到登录页并保留邮箱。
                screen = AuthScreen.Login
                password = ""
                confirmPassword = ""
                captchaCode = ""
                privacyVersion = ""
                policy = null
                policyFailed = false
                policyLoading = false
            } catch (e: Exception) {
                formError = (e as? ApiError)?.userMessage ?: "注册失败，请稍后重试"
                loadPolicy()
                refreshCaptcha()
            } finally {
                loading = false
            }
        }
    }

    fun submitForgot() {
        if (loading) return
        val trimmedEmail = forgotEmail.trim()
        val trimmedCode = captchaCode.trim()
        val next = mutableMapOf<String, String>()
        if (trimmedEmail.isEmpty()) {
            next["forgotEmail"] = "请输入注册邮箱"
        } else if (!EMAIL_REGEX.matches(trimmedEmail)) {
            next["forgotEmail"] = "邮箱格式不正确"
        }
        if (trimmedCode.isEmpty()) next["captcha"] = "请输入验证码"
        errors = next
        formError = null
        if (next.isNotEmpty()) return
        loading = true
        scope.launch {
            try {
                val body = buildJsonObject {
                    put("email", trimmedEmail)
                    put("captchaId", captchaId)
                    put("captchaCode", trimmedCode)
                }.toString()
                decodeEnvelopeData<Unit>(env.http.postJson("/auth/forgot-password", body))
                Toast.makeText(context, "若该邮箱已注册，重置邮件已发送，请查收（30 分钟内有效）", Toast.LENGTH_SHORT).show()
                refreshCaptcha()
            } catch (e: Exception) {
                formError = (e as? ApiError)?.userMessage ?: "发送失败，请稍后重试"
                refreshCaptcha()
            } finally {
                loading = false
            }
        }
    }

    fun submitReset() {
        if (loading) return
        val token = normalizeResetToken(resetToken)
        val next = mutableMapOf<String, String>()
        if (token.isEmpty()) next["token"] = "请输入重置令牌"
        if (resetPassword.length !in 6..30) next["resetPassword"] = "密码长度 6-30 位"
        if (resetConfirm.isEmpty() || resetConfirm != resetPassword) {
            next["resetConfirm"] = "两次输入的密码不一致"
        }
        errors = next
        formError = null
        if (next.isNotEmpty()) return
        loading = true
        scope.launch {
            try {
                val body = buildJsonObject {
                    put("token", token)
                    put("password", resetPassword)
                }.toString()
                decodeEnvelopeData<Unit>(env.http.postJson("/auth/reset-password", body))
                Toast.makeText(context, "密码已重置，请用新密码登录", Toast.LENGTH_SHORT).show()
                resetToken = ""
                resetPassword = ""
                resetConfirm = ""
                email = ""
                password = ""
                confirmPassword = ""
                captchaCode = ""
                screen = AuthScreen.Login
            } catch (e: Exception) {
                formError = (e as? ApiError)?.userMessage ?: "重置失败，请稍后重试"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(screen) {
        if (screen == AuthScreen.Login || screen == AuthScreen.Register || screen == AuthScreen.Forgot) {
            refreshCaptcha()
        }
        if (screen == AuthScreen.Register) {
            loadPolicy()
        }
    }

    BackHandler(enabled = screen != AuthScreen.Login && !loading) {
        clearErrors()
        when (screen) {
            AuthScreen.Register -> switchToLogin(clearEmail = true)
            AuthScreen.Forgot, AuthScreen.ResetPassword -> backToLogin()
            AuthScreen.Login -> Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (screen) {
            AuthScreen.Login -> {
                AuthPage(subtitle = "欢迎回家") {
                    AuthField(
                        value = email,
                        onValueChange = {
                            email = it
                            clearFieldError("email")
                        },
                        label = "邮箱",
                        placeholder = "邮箱即登录账号",
                        error = errors["email"],
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthField(
                        value = password,
                        onValueChange = {
                            password = it
                            clearFieldError("password")
                        },
                        label = "密码",
                        placeholder = "请输入密码",
                        error = errors["password"],
                        password = true,
                        imeAction = ImeAction.Next,
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthCaptchaField(
                        value = captchaCode,
                        onValueChange = {
                            captchaCode = it
                            clearFieldError("captcha")
                        },
                        error = errors["captcha"],
                        bitmap = captchaBitmap,
                        loading = captchaLoading,
                        failed = captchaFailed,
                        onRefresh = { refreshCaptcha() },
                    )
                    if (formError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = formError.orEmpty(),
                            color = palette.danger,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    AuthSubmitButton(
                        text = "登录",
                        loading = loading,
                        enabled = true,
                        onClick = { submitLogin() },
                    )
                    Spacer(Modifier.height(12.dp))
                    LoginLinks(
                        onForgot = { openForgot() },
                        onPrivacy = { showPrivacy = true },
                        onAndroidApp = {
                            runCatching { uriHandler.openUri(AppConfig.webUrl("/app")) }
                        },
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthToggle("没有账号？立即注册", enabled = !loading) { openRegister() }
                }
            }

            AuthScreen.Register -> {
                val currentPolicy = policy
                AuthPage(subtitle = "注册 ihomy 账号") {
                    RegisterModeSelector(
                        mode = regMode,
                        enabled = !loading,
                        onSelect = { next ->
                            if (next != regMode) {
                                regMode = next
                                clearFieldError("familyName")
                                clearFieldError("inviteCode")
                            }
                        },
                    )
                    Spacer(Modifier.height(18.dp))
                    if (regMode == RegMode.Create) {
                        AuthField(
                            value = familyName,
                            onValueChange = {
                                familyName = it
                                clearFieldError("familyName")
                            },
                            label = "家庭名称",
                            placeholder = "如：张家的小院",
                            error = errors["familyName"],
                            imeAction = ImeAction.Next,
                        )
                    } else {
                        AuthField(
                            value = inviteCode,
                            onValueChange = {
                                inviteCode = it
                                clearFieldError("inviteCode")
                            },
                            label = "邀请码",
                            placeholder = "输入家人分享给你的邀请码",
                            error = errors["inviteCode"],
                            imeAction = ImeAction.Next,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    AuthField(
                        value = email,
                        onValueChange = {
                            email = it
                            clearFieldError("email")
                        },
                        label = "邮箱",
                        placeholder = "邮箱即登录账号",
                        error = errors["email"],
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthField(
                        value = password,
                        onValueChange = {
                            password = it
                            clearFieldError("password")
                        },
                        label = "密码",
                        placeholder = "请输入密码",
                        error = errors["password"],
                        password = true,
                        imeAction = ImeAction.Next,
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            clearFieldError("confirmPassword")
                        },
                        label = "确认密码",
                        placeholder = "请再次输入密码",
                        error = errors["confirmPassword"],
                        password = true,
                        imeAction = ImeAction.Next,
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthCaptchaField(
                        value = captchaCode,
                        onValueChange = {
                            captchaCode = it
                            clearFieldError("captcha")
                        },
                        error = errors["captcha"],
                        bitmap = captchaBitmap,
                        loading = captchaLoading,
                        failed = captchaFailed,
                        onRefresh = { refreshCaptcha() },
                    )
                    if (formError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = formError.orEmpty(),
                            color = palette.danger,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    RegistrationAgreementSection(
                        policy = currentPolicy,
                        loading = policyLoading,
                        failed = policyFailed,
                        checked = currentPolicy != null &&
                            privacyVersion.isNotEmpty() &&
                            privacyVersion == currentPolicy.agreement.version,
                        enabled = !loading,
                        onCheckedChange = { accepted ->
                            val loaded = policy
                            privacyVersion = if (accepted && loaded != null) loaded.agreement.version else ""
                        },
                        onRetry = { loadPolicy() },
                    )
                    Spacer(Modifier.height(14.dp))
                    AuthSubmitButton(
                        text = "注册",
                        loading = loading,
                        enabled = !loading && privacyVersion.isNotEmpty(),
                        onClick = { submitRegister() },
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthToggle("已有账号？去登录", enabled = !loading) {
                        switchToLogin(clearEmail = true)
                    }
                }
            }

            AuthScreen.Forgot -> {
                AuthPage(subtitle = "找回密码") {
                    Text(
                        text = "输入注册邮箱，我们会发送一封含重置链接的邮件。",
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    AuthField(
                        value = forgotEmail,
                        onValueChange = {
                            forgotEmail = it
                            clearFieldError("forgotEmail")
                        },
                        label = "邮箱",
                        placeholder = "邮箱即登录账号",
                        error = errors["forgotEmail"],
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthCaptchaField(
                        value = captchaCode,
                        onValueChange = {
                            captchaCode = it
                            clearFieldError("captcha")
                        },
                        error = errors["captcha"],
                        bitmap = captchaBitmap,
                        loading = captchaLoading,
                        failed = captchaFailed,
                        onRefresh = { refreshCaptcha() },
                    )
                    if (formError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = formError.orEmpty(),
                            color = palette.danger,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    AuthSubmitButton(
                        text = "发送重置邮件",
                        loading = loading,
                        enabled = true,
                        onClick = { submitForgot() },
                    )
                    Spacer(Modifier.height(12.dp))
                    AuthToggle("已有重置令牌？设置新密码", enabled = !loading) {
                        openResetPassword("")
                    }
                    Spacer(Modifier.height(6.dp))
                    AuthToggle("返回登录", enabled = !loading) { backToLogin() }
                }
            }

            AuthScreen.ResetPassword -> {
                AuthPage(subtitle = "设置新密码") {
                    AuthField(
                        value = resetToken,
                        onValueChange = {
                            resetToken = it
                            clearFieldError("token")
                        },
                        label = "重置令牌",
                        placeholder = "粘贴邮件中的重置令牌或完整重置链接",
                        error = errors["token"],
                        imeAction = ImeAction.Next,
                    )
                    if (resetToken.isBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "请从重置邮件中复制重置链接或令牌；通过链接打开时会自动填入。",
                            color = palette.text2,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    AuthField(
                        value = resetPassword,
                        onValueChange = {
                            resetPassword = it
                            clearFieldError("resetPassword")
                        },
                        label = "新密码",
                        placeholder = "设置 6-30 位新密码",
                        error = errors["resetPassword"],
                        password = true,
                        imeAction = ImeAction.Next,
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthField(
                        value = resetConfirm,
                        onValueChange = {
                            resetConfirm = it
                            clearFieldError("resetConfirm")
                        },
                        label = "确认新密码",
                        placeholder = "请再次输入新密码",
                        error = errors["resetConfirm"],
                        password = true,
                        imeAction = ImeAction.Done,
                    )
                    if (formError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = formError.orEmpty(),
                            color = palette.danger,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    AuthSubmitButton(
                        text = "确定重置",
                        loading = loading,
                        enabled = true,
                        onClick = { submitReset() },
                    )
                    Spacer(Modifier.height(18.dp))
                    AuthToggle("返回登录", enabled = !loading) { backToLogin() }
                }
            }
        }

        if (showPrivacy) {
            LoginPrivacyDialog(onDismiss = { showPrivacy = false })
        }
    }
}

@Composable
fun ForcePasswordChangeScreen(user: AuthUser?) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (loading) return
        when {
            oldPassword.isEmpty() -> {
                error = "请输入原密码"
                return
            }
            newPassword.length !in 6..30 -> {
                error = "新密码长度 6-30 位"
                return
            }
            newPassword == oldPassword -> {
                error = "新密码不能与原密码相同"
                return
            }
            confirmPassword != newPassword -> {
                error = "两次输入的新密码不一致"
                return
            }
        }
        loading = true
        error = null
        scope.launch {
            try {
                env.session.changePassword(oldPassword, newPassword)
            } catch (e: Exception) {
                error = (e as? ApiError)?.userMessage ?: "修改密码失败，请稍后重试"
            } finally {
                loading = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .paperGround(palette)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(48.dp))
            Text("修改初始密码", color = palette.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${user?.displayName?.let { "$it，" }.orEmpty()}为了账号安全，首次登录需要先修改初始密码。",
                color = palette.text2,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(24.dp))
            IhomyCard(padding = PaddingValues(20.dp)) {
                IhomyTextField(
                    value = oldPassword,
                    onValueChange = { oldPassword = it },
                    label = "原密码",
                    password = true,
                )
                Spacer(Modifier.height(12.dp))
                IhomyTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = "新密码（6-30 位）",
                    password = true,
                )
                Spacer(Modifier.height(12.dp))
                IhomyTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = "确认新密码",
                    password = true,
                    imeAction = ImeAction.Done,
                )
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error.orEmpty(), color = palette.danger, fontSize = 13.sp)
                }
                Spacer(Modifier.height(18.dp))
                PrimaryButton(text = "确认修改", onClick = { submit() }, loading = loading)
            }
            Spacer(Modifier.height(12.dp))
            TextButton(
                onClick = { scope.launch { env.session.logout() } },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("退出登录", color = palette.text2, fontSize = 14.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
