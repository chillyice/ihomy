package top.ihomy.app.nativeclient.features.me

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SettingsIcon
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.design.webPageInset
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.settings.settingsPrefs

/**
 * 我的页:逐条对齐 web MobileMePage.vue
 * - `.mobile-me` padding 16 16 80(手机);FamilyCover 16:9 封面只在有图时占位
 * - `.me-header` 56 头像 + 昵称 18/600 + 家庭名 13 + 登录按钮(未登录)
 * - 家庭切换卡(登录且家庭数 > 1,可展开 + 44 封面 + Check)
 * - 设置卡:晨暮(整行切换 + 小开关)、语言、底部导航
 * - 功能卡:设置 / 成员管理 / 个人资料;退出卡:居中 #b04a3a 文本行(无二次确认,与 Web 一致)
 */
@Composable
fun MeScreen(
    user: AuthUser?,
    onOpenMembers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenTabEditor: (() -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val theme by env.themeStore.theme.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val isWarm = theme == ThemePalettes.WARM
    val isDusk = mode == ThemePalettes.DUSK

    var families by remember { mutableStateOf<List<FamilySummary>>(emptyList()) }
    var showFamilySwitch by remember { mutableStateOf(false) }
    var switchingFamilyId by remember { mutableStateOf<Long?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var locale by remember { mutableStateOf(settingsPrefs(context).getString("locale", "zh-CN") ?: "zh-CN") }

    LaunchedEffect(Unit) {
        env.themeStore.refreshAutoMode()
    }

    LaunchedEffect(refreshKey) {
        if (user == null) return@LaunchedEffect
        runCatching { env.api.get<List<FamilySummary>>("/auth/families") }
            .onSuccess { families = it }
            .onFailure { families = emptyList() }
    }

    fun switchFamily(family: FamilySummary) {
        if (switchingFamilyId != null || family.isCurrent) return
        switchingFamilyId = family.familyId
        scope.launch {
            try {
                env.session.switchFamily(family.familyId, setDefault = true)
                Toast.makeText(context, "切换家庭 ✓", Toast.LENGTH_SHORT).show()
                refreshKey++
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    (e as? ApiError)?.userMessage ?: "切换家庭失败",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                switchingFamilyId = null
            }
        }
    }

    val currentFamily = families.firstOrNull { it.isCurrent }
    val familyName = currentFamily?.name?.takeIf { it.isNotBlank() } ?: "ihomy"
    val coverUrl = AppConfig.fileUrl(currentFamily?.coverImage)

    val dividerColor = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.03f)
    val rowTextColor = if (palette.isDark) Color(0xFFE8DCC8) else palette.text
    val familySubColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.5f) else palette.text2
    val activeColor = if (palette.isDark) palette.brand else palette.primary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (device.isPhone) {
                    Modifier
                        .statusBarsPadding()
                        .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 80.dp)
                } else {
                    Modifier.webPageInset()
                },
            )
            .verticalScroll(rememberScrollState()),
    ) {
        // 家庭封面(仅在有封面时占位;无封面不留空框)
        if (coverUrl != null) {
            AsyncImage(
                model = coverUrl,
                contentDescription = familyName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.04f)),
            )
            Spacer(Modifier.height(12.dp))
        }

        // 用户信息卡
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .paperSurface(palette, 16)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MeAvatar(
                name = user?.displayName ?: "U",
                avatarUrl = user?.avatar,
                size = 56.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = user?.displayName ?: "登录查看更多",
                    color = rowTextColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight(600),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = familyName,
                    color = familySubColor,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (user == null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.brand)
                        .clickable { onOpenWeb("/login", "登录") }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "登录", color = palette.brandText, fontSize = 13.sp, fontWeight = FontWeight(600))
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // 家庭切换卡
        if (user != null && families.size > 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .paperSurface(palette, 14),
            ) {
                MeRow(
                    text = "切换家庭",
                    onClick = { showFamilySwitch = !showFamilySwitch },
                    divider = true,
                    dividerColor = dividerColor,
                    textColor = rowTextColor,
                    icon = {
                        if (isWarm) {
                            SettingsIcon(name = "family", size = 28.dp)
                        } else {
                            EmojiIcon("🔄")
                        }
                    },
                    trailing = {
                        RowArrow(open = showFamilySwitch, color = palette.text2)
                    },
                )
                AnimatedVisibility(
                    visible = showFamilySwitch,
                    enter = expandVertically(tween(250)),
                    exit = shrinkVertically(tween(250)),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        families.forEachIndexed { index, family ->
                            val active = family.isCurrent
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { switchFamily(family) }
                                    .padding(start = 52.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FamilyCoverThumb(
                                    coverImage = family.coverImage,
                                    name = family.name,
                                    modifier = Modifier.size(44.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = family.name,
                                    color = if (active) activeColor else rowTextColor,
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (active) {
                                    EpGlyphIcon(
                                        glyph = EpGlyph.Check,
                                        tint = palette.text2,
                                        size = 14.dp,
                                    )
                                }
                            }
                            if (index < families.lastIndex) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(dividerColor),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // 设置卡:晨暮 / 语言 / 底部导航
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .paperSurface(palette, 14),
        ) {
            MeRow(
                text = if (isDusk) "暮" else "晨",
                onClick = {
                    env.themeStore.setMode(if (isDusk) ThemePalettes.DAWN else ThemePalettes.DUSK)
                },
                divider = true,
                dividerColor = dividerColor,
                textColor = rowTextColor,
                icon = {
                    if (isWarm) {
                        SettingsIcon(name = if (isDusk) "dusk" else "dawn", size = 28.dp)
                    } else {
                        EmojiIcon(if (isDusk) "🌙" else "☀️")
                    }
                },
                trailing = {
                    MiniSwitch(checked = isDusk)
                },
            )
            MeRow(
                text = "语言",
                onClick = {
                    val next = if (locale == "en") "zh-CN" else "en"
                    locale = next
                    settingsPrefs(context).edit().putString("locale", next).apply()
                },
                divider = true,
                dividerColor = dividerColor,
                textColor = rowTextColor,
                icon = {
                    if (isWarm) {
                        SettingsIcon(name = "language", size = 28.dp)
                    } else {
                        EmojiIcon("🌐")
                    }
                },
                trailing = {
                    Text(text = if (locale == "en") "EN" else "中", color = palette.text2, fontSize = 14.sp)
                },
            )
            MeRow(
                text = "底部导航",
                onClick = { onOpenTabEditor?.invoke() },
                divider = false,
                dividerColor = dividerColor,
                textColor = rowTextColor,
                icon = {
                    if (isWarm) {
                        SettingsIcon(name = "client", size = 28.dp)
                    } else {
                        EmojiIcon("📱")
                    }
                },
                trailing = {
                    RowArrow(open = false, color = palette.text2)
                },
            )
        }
        Spacer(Modifier.height(12.dp))

        // 功能入口卡
        if (user != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .paperSurface(palette, 14),
            ) {
                MeRow(
                    text = "设置",
                    onClick = onOpenSettings,
                    divider = true,
                    dividerColor = dividerColor,
                    textColor = rowTextColor,
                    icon = {
                        if (isWarm) SettingsIcon(name = "settings", size = 28.dp) else EmojiIcon("⚙️")
                    },
                    trailing = { RowArrow(open = false, color = palette.text2) },
                )
                MeRow(
                    text = "成员管理",
                    onClick = onOpenMembers,
                    divider = true,
                    dividerColor = dividerColor,
                    textColor = rowTextColor,
                    icon = {
                        if (isWarm) SettingsIcon(name = "members", size = 28.dp) else EmojiIcon("👥")
                    },
                    trailing = { RowArrow(open = false, color = palette.text2) },
                )
                MeRow(
                    text = "个人资料",
                    onClick = { onOpenWeb("/settings?tab=profile", "个人资料") },
                    divider = false,
                    dividerColor = dividerColor,
                    textColor = rowTextColor,
                    icon = {
                        if (isWarm) SettingsIcon(name = "profile", size = 28.dp) else EmojiIcon("👤")
                    },
                    trailing = { RowArrow(open = false, color = palette.text2) },
                )
            }
            Spacer(Modifier.height(12.dp))

            // 退出卡:居中危险文本行(与 Web 一致,无二次确认)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .paperSurface(palette, 14),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            scope.launch { env.session.logout() }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "退出登录",
                        color = if (palette.isDark) palette.danger else Color(0xFFB04A3A),
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MeRow(
    text: String,
    onClick: () -> Unit,
    divider: Boolean,
    dividerColor: Color,
    textColor: Color,
    icon: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Spacer(Modifier.width(12.dp))
            Text(
                text = text,
                color = textColor,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailing()
        }
        if (divider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor),
            )
        }
    }
}

@Composable
private fun EmojiIcon(emoji: String) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.size(width = 24.dp, height = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = emoji,
            color = palette.text2,
            fontSize = 18.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun RowArrow(open: Boolean, color: Color) {
    Box(
        modifier = Modifier.graphicsLayer { rotationZ = if (open) 90f else 0f },
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(glyph = EpGlyph.ArrowRight, tint = color, size = 14.dp)
    }
}

/** Element Plus 小号开关:30×16 轨道、12 圆点、开=品牌色、关=边框色 */
@Composable
private fun MiniSwitch(checked: Boolean) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val track = if (checked) palette.brand else palette.border
    Box(
        modifier = Modifier
            .size(width = 30.dp, height = 16.dp)
            .clip(shape)
            .background(track)
            .border(1.dp, track, shape)
            .padding(1.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** el-avatar:品牌底 + 品牌文字,图存在时裁圆显示 */
@Composable
private fun MeAvatar(
    name: String,
    avatarUrl: String?,
    size: Dp,
) {
    val palette = LocalPalette.current
    val url = AppConfig.fileUrl(avatarUrl)
    val shape = CircleShape
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(shape),
        )
    } else {
        Box(
            modifier = Modifier.size(size).clip(shape).background(palette.brand),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.take(1).ifBlank { "U" },
                color = palette.brandText,
                fontSize = (size.value * 0.36f).sp,
            )
        }
    }
}

/** 家庭成员缩略封面:44 圆角 11 方头像,有图裁切,无图品牌底首字 */
@Composable
private fun FamilyCoverThumb(
    coverImage: String?,
    name: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val url = AppConfig.fileUrl(coverImage)
    val shape = RoundedCornerShape(11.dp)
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
        )
    } else {
        Box(
            modifier = modifier.clip(shape).background(palette.brand),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = (name.ifBlank { "i" }).take(1),
                color = palette.brandText,
                fontSize = 15.sp,
            )
        }
    }
}

internal fun roleLabel(role: String?): String = when (role?.uppercase()) {
    "OWNER" -> "家长"
    "MEMBER" -> "成员"
    "CHILD" -> "孩子"
    "GUEST" -> "访客"
    else -> "成员"
}
