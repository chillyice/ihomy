package top.ihomy.app.nativeclient.features.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error as describeError
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.LocalPalette

@Composable
internal fun RequiredLabel(label: String) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("* ", color = palette.danger, fontSize = 14.sp, lineHeight = 22.sp)
        Text(label, color = if (palette.isWarm) palette.text else palette.text2, fontSize = 14.sp, lineHeight = 22.sp)
    }
    Spacer(Modifier.height(8.dp))
}

/** 账号字段显式提供系统填充语义。验证码与一次性链接不参与密码管理器的凭证保存。 */
@Composable
internal fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    kind: AuthInput,
    error: String?,
    modifier: Modifier = Modifier,
    matchingPassword: String? = null,
    onSubmit: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(10.dp)
    var visible by remember(kind) { mutableStateOf(false) }
    var focused by remember(kind) { mutableStateOf(false) }
    var blurred by remember(kind) { mutableStateOf(false) }
    val message = error ?: if (blurred && !focused) authInputError(kind, value, matchingPassword) else null
    val credential = when (kind) {
        AuthInput.Email -> ContentType.Username
        AuthInput.NewEmail -> ContentType.NewUsername
        AuthInput.Password -> ContentType.Password
        AuthInput.NewPassword, AuthInput.Confirm -> ContentType.NewPassword
        else -> null
    }
    val keyboard = when (kind) {
        AuthInput.Password, AuthInput.NewPassword, AuthInput.Confirm, AuthInput.Token -> KeyboardType.Password
        AuthInput.Email, AuthInput.NewEmail -> KeyboardType.Email
        AuthInput.Captcha -> KeyboardType.Ascii
        else -> KeyboardType.Text
    }
    val secret = keyboard == KeyboardType.Password
    Column(modifier = modifier.fillMaxWidth()) {
        if (kind != AuthInput.Captcha) RequiredLabel(label)
        BasicTextField(
            value = value,
            onValueChange = {
                if (it.isEmpty()) visible = false
                onValueChange(it)
            },
            singleLine = true,
            textStyle = TextStyle(color = palette.text, fontSize = 14.sp, lineHeight = 20.sp),
            cursorBrush = SolidColor(palette.brand),
            visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboard,
                autoCorrectEnabled = false,
                imeAction = if (onSubmit == null) ImeAction.Next else ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = {
                focus.clearFocus()
                onSubmit?.invoke()
            }),
            modifier = Modifier.fillMaxWidth()
                .semantics {
                    contentDescription = "$label，必填"
                    if (credential != null) contentType = credential
                    if (message != null) describeError(message)
                }
                .onFocusChanged {
                    if (focused && !it.isFocused) {
                        blurred = true
                        visible = false
                    }
                    focused = it.isFocused
                },
            decorationBox = { field ->
                val rim = when {
                    message != null -> palette.danger
                    focused -> palette.brand
                    else -> palette.border
                }
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp)
                        .clip(shape).background(palette.card).border(1.dp, rim, shape)
                        .padding(horizontal = 11.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                color = if (palette.isWarm) palette.text2 else palette.text3,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                letterSpacing = 0.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                            )
                        }
                        field()
                    }
                    if (secret && value.isNotEmpty() && kind != AuthInput.Token) {
                        val action = if (visible) "隐藏" else "显示"
                        Text(
                            action,
                            color = palette.brand,
                            fontSize = 12.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.clickable(role = Role.Button, onClickLabel = action + label) {
                                visible = !visible
                            }.padding(start = 8.dp),
                        )
                    }
                }
            },
        )
        if (message != null) {
            Spacer(Modifier.height(3.dp))
            Text(text = message, color = palette.danger, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}
