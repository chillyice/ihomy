package top.ihomy.app.nativeclient.features.members

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.OnlineDot
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.me.roleLabel

@Composable
fun MembersScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    var members by remember { mutableStateOf<List<MemberItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            members = env.api.get<List<MemberItem>>("/member/list")
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "成员列表加载失败"
        } finally {
            loading = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "家庭成员",
            subtitle = if (members.isNotEmpty()) "共 ${members.size} 位成员" else null,
            onBack = onBack,
            actions = {
                TextButton(onClick = { onOpenWeb("/member", "成员管理") }) {
                    Text("管理", color = palette.brand, fontSize = 13.sp)
                }
                IconButton(onClick = { refreshKey++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = palette.text2)
                }
            },
        )
        when {
            loading && members.isEmpty() -> LoadingState()
            error != null && members.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            members.isEmpty() -> EmptyState("还没有家庭成员")
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = device.pagePadding, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                members.forEach { member ->
                    MemberCard(member)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun MemberCard(member: MemberItem) {
    val palette = LocalPalette.current
    IhomyCard(padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = member.displayName, avatarUrl = member.avatar, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = member.displayName,
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!member.nickname.isNullOrBlank() && member.nickname != member.username) {
                        Text("@${member.username}", color = palette.text3, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OnlineDot(online = member.online)
                    Text(
                        text = presenceLabel(member.presenceStatus, member.online),
                        color = if (member.online) palette.green else palette.text3,
                        fontSize = 11.sp,
                    )
                    Text("·", color = palette.text3, fontSize = 11.sp)
                    Text(roleLabel(member.roleCode), color = palette.text2, fontSize = 11.sp)
                }
            }
            val label = member.label
            if (!label.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                TagChip(label)
            } else {
                TagChip(roleLabel(member.roleCode), color = if (member.roleCode == "OWNER") palette.brand else palette.text2)
            }
        }
    }
}

private fun presenceLabel(status: String?, online: Boolean): String = when (status?.uppercase()) {
    "ONLINE" -> "在线"
    "BUSY" -> "忙碌"
    "AWAY" -> "离开"
    "OFFLINE" -> "离线"
    else -> if (online) "在线" else "离线"
}
