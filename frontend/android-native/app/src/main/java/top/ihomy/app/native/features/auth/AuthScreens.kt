package top.ihomy.app.nativeclient.features.auth

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PrimaryButton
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

@Composable
fun LoginScreen() {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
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
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
        Spacer(Modifier.height(52.dp))
        Text("ihomy", color = palette.primary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("家庭内容共享空间", color = palette.text2, fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))

        IhomyCard(padding = PaddingValues(20.dp)) {
            SectionLabelSmall("登录账号")
            Spacer(Modifier.height(10.dp))
            IhomyTextField(
                value = email,
                onValueChange = { email = it },
                label = "邮箱",
                placeholder = "name@example.com",
                keyboardType = KeyboardType.Email,
            )
            Spacer(Modifier.height(12.dp))
            IhomyTextField(
                value = password,
                onValueChange = { password = it },
                label = "密码",
                password = true,
                imeAction = ImeAction.Next,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IhomyTextField(
                    value = captchaCode,
                    onValueChange = { captchaCode = it },
                    label = "图形验证码",
                    modifier = Modifier.weight(1f),
                    imeAction = ImeAction.Done,
                )
                val shape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .size(width = 108.dp, height = 56.dp)
                        .clip(shape)
                        .background(palette.card2)
                        .border(1.dp, palette.border, shape)
                        .clickable { refreshCaptcha() },
                    contentAlignment = Alignment.Center,
                ) {
                    val bitmap = captchaBitmap
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "图形验证码",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(4.dp),
                        )
                    } else {
                        Text(
                            text = if (captchaLoading) "加载中…" else "点击刷新",
                            color = palette.text2,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error.orEmpty(), color = palette.danger, fontSize = 13.sp)
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(text = "登录", onClick = { submit() }, loading = loading)
        }

        Spacer(Modifier.height(24.dp))
        Text(
            text = "轻触验证码可刷新 · ${AppConfig.appVersion}",
            color = palette.text3,
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionLabelSmall(text: String) {
    Text(
        text = text,
        color = LocalPalette.current.text2,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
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
