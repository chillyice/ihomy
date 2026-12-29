package top.ihomy.app.nativeclient.features.touch

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.LocalOpenWebVersion
import top.ihomy.app.nativeclient.features.settings.rememberSettingsLanguage
import top.ihomy.app.nativeclient.features.settings.rememberFeatureGates
import top.ihomy.app.nativeclient.features.settings.isModuleEnabled

@Composable
fun TouchBind(kind: String, id: String, modifier: Modifier = Modifier) {
    val session = LocalEnvironment.current.session
    val user = session.currentUserSnapshot()
    val role = user?.role
    if (!isModuleEnabled(rememberFeatureGates(user?.id), "touch")) return
    val open = LocalOpenWebVersion.current ?: return
    val allowedId = if (kind == "MEDIA") {
        id.matches(Regex("[a-fA-F0-9]{32}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}"))
    } else id.toLongOrNull()?.let { it > 0 } == true
    if (!session.isLoggedIn || (role != "OWNER" && role != "MEMBER") || !allowedId) return
    val en = rememberSettingsLanguage().locale == "en"
    EpButton(
        modifier = modifier,
        text = if (en) "Link NFC tag" else "绑定 NFC 标签",
        onClick = { open("/touch?kind=$kind&id=$id", if (en) "Tap to open" else "一碰即达") },
    )
}
