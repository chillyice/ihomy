package top.ihomy.app.nativeclient.features.auth

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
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
private fun LoginBlobs(palette: top.ihomy.app.nativeclient.core.theme.Palette) {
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

@Composable
fun LoginScreen() {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var captchaCode by remember { mutableStateOf("") }
    var captchaId by remember { mutableStateOf("") }
    var captchaBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var captchaLoading by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refreshCaptcha() {
        if (captchaLoading) return
        captchaLoading = true
        scope.launch {
            try {
                val captcha = env.session.fetchCaptcha()
                captchaId = captcha.captchaId
                captchaBitmap = decodeCaptchaImage(captcha.image)
                captchaCode = ""
            } catch (e: Exception) {
                error = (e as? ApiError)?.userMessage ?: "获取验证码失败"
            } finally {
                captchaLoading = false
            }
        }
    }

    LaunchedEffect(Unit) { refreshCaptcha() }

    fun submit() {
        if (loading) return
        val trimmedEmail = email.trim()
        val trimmedCode = captchaCode.trim()
        if (trimmedEmail.isEmpty()) {
            error = "请输入邮箱"
            return
        }
        if (password.isEmpty()) {
            error = "请输入密码"
            return
        }
        if (trimmedCode.isEmpty()) {
            error = "请输入图形验证码"
            return
        }
        loading = true
        error = null
        scope.launch {
            try {
                env.session.login(trimmedEmail, password, captchaId, trimmedCode)
            } catch (e: Exception) {
                error = (e as? ApiError)?.userMessage ?: "登录失败，请稍后重试"
                // 验证码一次性,失败后立即刷新
                refreshCaptcha()
            } finally {
                loading = false
            }
        }
    }

    val openWeb: (String) -> Unit = { route ->
        runCatching { uriHandler.openUri(AppConfig.webUrl(route)) }
    }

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
                    text = "欢迎回家",
                    color = palette.text2,
                    fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(24.dp))

                WebField(
                    value = email,
                    onValueChange = { email = it },
                    label = "邮箱",
                    placeholder = "邮箱即登录账号",
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                )
                Spacer(Modifier.height(18.dp))
                WebField(
                    value = password,
                    onValueChange = { password = it },
                    label = "密码",
                    placeholder = "请输入密码",
                    password = true,
                    imeAction = ImeAction.Next,
                )
                Spacer(Modifier.height(18.dp))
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
                        value = captchaCode,
                        onValueChange = { captchaCode = it },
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
                            .clickable { refreshCaptcha() },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bitmap = captchaBitmap
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "图形验证码",
                                contentScale = ContentScale.FillHeight,
                                modifier = Modifier.height(32.dp).widthIn(min = 96.dp),
                            )
                        } else {
                            Text(
                                text = if (captchaLoading) "加载中…" else "点击刷新",
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error.orEmpty(), color = palette.danger, fontSize = 12.sp)
                }
                Spacer(Modifier.height(18.dp))
                val submitShape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (device.isPhone) 44.dp else 32.dp)
                        .clip(submitShape)
                        .background(palette.brand, submitShape)
                        .clickable(enabled = !loading) { submit() },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = palette.brandText,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = "登录",
                            color = palette.brandText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoginLink("忘记密码？") { openWeb("/reset-password") }
                    Box(Modifier.width(1.dp).height(14.dp).background(palette.border))
                    LoginLink("隐私政策") { openWeb("/privacy") }
                    Box(Modifier.width(1.dp).height(14.dp).background(palette.border))
                    LoginLink("安卓客户端下载") { openWeb("/app") }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "没有账号？立即注册",
                    color = palette.leafInk,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clickable { openWeb("/login?register=1") },
                )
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
