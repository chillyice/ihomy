package top.ihomy.app.nativeclient.features.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.features.book.BookLoanTab
import top.ihomy.app.nativeclient.features.book.BookPermissionData

/**
 * 贷款记录独立原生页,复用记账本贷款页签的卡片、事件弹窗与编辑弹窗。
 * 对齐 Web `LoanCalculator.vue` 的「贷款记录」页签(`LoanRecords.vue`)。
 */
@Composable
fun LoanRecordsScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
    onGoLogin: (() -> Unit)? = null,
) {
    EpScaffold(
        title = "贷款记录",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/loan",
    ) {
        LoanRecordsPanel(onGoLogin = onGoLogin ?: onBack)
    }
}

/**
 * 贷款记录页签主体:未登录时展示登录提示(由调用方决定「去登录」跳转),
 * 登录后先同步 `/book/permission` 判定账本读取/写入权限,再交给 [BookLoanTab]。
 */
@Composable
internal fun LoanRecordsPanel(
    onGoLogin: () -> Unit = {},
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val loggedIn = env.session.isLoggedIn
    if (!loggedIn) {
        EpCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
            radius = 12.dp,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().height(260.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "贷款记录是家庭共享数据，登录后即可登记与全家人一起跟踪",
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(2.dp))
                    EpButton(
                        text = "去登录",
                        onClick = onGoLogin,
                        kind = EpButtonKind.Primary,
                    )
                }
            }
        }
        return
    }

    val isOwner = env.session.isOwner
    val user = env.session.currentUserSnapshot()
    val canManage = isOwner || user?.permissions?.contains("loan:manage") == true

    var bookLevel by remember { mutableStateOf<String?>(null) }
    var booted by remember { mutableStateOf(false) }
    var bootTick by remember { mutableStateOf(0) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(bootTick, loggedIn, user?.familyId) {
        if (!loggedIn) {
            booted = true
            return@LaunchedEffect
        }
        try {
            val data = env.api.get<BookPermissionData>("/book/permission")
            bookLevel = if (env.session.isOwner) "MANAGE" else data.level
        } catch (_: Throwable) {
            if (bookLevel == null) {
                bookLevel = if (env.session.isOwner) {
                    "MANAGE"
                } else {
                    user?.bookLevel?.takeIf { it.isNotBlank() } ?: "WRITE"
                }
            }
        } finally {
            booted = true
        }
    }

    if (!booted) {
        Box(
            modifier = Modifier.fillMaxWidth().height(220.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "加载中…", color = palette.text2, fontSize = 13.sp)
        }
        return
    }

    val level = if (isOwner) "MANAGE" else bookLevel ?: user?.bookLevel ?: "WRITE"
    val canReadBook = level != "NONE"
    val canWriteBook = level == "WRITE" || level == "MANAGE"

    BookLoanTab(
        reloadKey = reloadKey,
        canReadBook = canReadBook,
        canWriteBook = canWriteBook,
        canManage = canManage,
    )
}
