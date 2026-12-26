package top.ihomy.app.nativeclient.features.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.EpSegmented
import top.ihomy.app.nativeclient.core.design.LocalPalette

private val BOOK_TABS = mapOf("book" to "记账本", "ledger" to "总账", "loan" to "贷款记录", "finance" to "理财")

internal fun bookStartTab(initialTab: String?, intent: String?): String =
    if (intent == "new" || intent == "voice") "book" else initialTab?.takeIf { it in BOOK_TABS } ?: "book"

/**
 * 记账本原生页:四页签外壳(记账本 / 总账 / 贷款记录 / 理财),对齐 Web `Book.vue`。
 * 档位先按 `/book/permission` 同步(家长恒可管理),不可见时不发其他请求。
 * 记账本页签内含明细、账户、预算、周期账目与 CSV 导入入口;理财含持仓、到期日历与赎回。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialTab: String? = null,
    initialIntent: String? = null,
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.role, user?.permissions, user?.bookLevel) {
        BookContent(onBack, initialTab, initialIntent)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookContent(onBack: () -> Unit, initialTab: String?, initialIntent: String?) {
    val env = LocalEnvironment.current
    val startTab = bookStartTab(initialTab, initialIntent)
    var tab by rememberSaveable(startTab, initialIntent) { mutableStateOf(startTab) }
    var month by rememberSaveable { mutableStateOf(todayMonth()) }
    var intent by rememberSaveable(initialIntent) {
        mutableStateOf(initialIntent?.takeIf { it == "new" || it == "voice" })
    }

    val loggedIn = env.session.isLoggedIn
    val isOwner = loggedIn && env.session.isOwner
    val user = env.session.currentUserSnapshot()
    val currentUserId = user?.id?.takeIf { it > 0 }

    var bookLevel by remember { mutableStateOf<String?>(null) }
    var permissionFailed by remember { mutableStateOf(false) }
    var booted by remember { mutableStateOf(false) }
    var bootTick by remember { mutableStateOf(0) }
    var reloadKey by remember { mutableStateOf(0) }
    var permVisible by remember { mutableStateOf(false) }

    LaunchedEffect(bootTick, loggedIn, user?.familyId, initialIntent) {
        if (!loggedIn) {
            intent = null
            booted = true
            return@LaunchedEffect
        }
        try {
            val data = env.api.get<BookPermissionData>("/book/permission")
            bookLevel = if (isOwner) "MANAGE" else data.level
            permissionFailed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (!isOwner) {
                bookLevel = null
                permissionFailed = true
                booted = true
                return@LaunchedEffect
            }
        }
        val resolved = if (isOwner) "MANAGE" else bookLevel ?: "NONE"
        if (resolved != "WRITE" && resolved != "MANAGE") intent = null
        // 对应 Web Book.vue syncDueRepays:贷款绑定还款账户后，已到期月供在进入记账本时补记(后端幂等)。
        // 只读档位不写;无贷款权限或接口失败静默跳过,不阻塞页签展示。
        val canView = isOwner || "loan:view" in user?.permissions.orEmpty()
        if (canView && tab != "loan" && (resolved == "WRITE" || resolved == "MANAGE")) {
            try {
                syncLoanRepays(env.api)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 月供同步失败不阻塞账本读取。
            }
        }
        if (booted) reloadKey++
        booted = true
    }

    val level = if (isOwner) "MANAGE" else bookLevel
    val canRead = level == "READ" || level == "WRITE" || level == "MANAGE"
    val canWrite = level == "WRITE" || level == "MANAGE"
    val canManage = level == "MANAGE"
    val permissions = user?.permissions.orEmpty()
    // 贷款记录与净资产沿用 Web 的权限口径:isOwner || hasPerm('loan:manage' / 'loan:view')
    val canManageLoan = isOwner || "loan:manage" in permissions
    val canSeeNetWorth = isOwner || "loan:view" in permissions

    val refreshAll: () -> Unit = {
        bootTick++
    }

    EpScaffold(
        title = "记账本",
        onBack = onBack,
        onRefresh = refreshAll,
    ) {
        WebToolbar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpSegmented(
                    options = BOOK_TABS.toList(),
                    selected = tab,
                    onSelect = { key ->
                        intent = null
                        tab = key
                    },
                    modifier = Modifier.weight(1f),
                    toolbar = true,
                )
                if (isOwner) {
                    EpButton("账本权限", onClick = { permVisible = true }, small = true)
                }
                EpTabletToolbarActions(
                    title = "记账本",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = refreshAll,
                )
            }
        }

        if (!loggedIn) {
            BookCenteredHint(
                title = "登录后即可记录家庭收支",
                subtitle = "登录后可与家人一起记账、看总账与理财；游客可先使用贷款计算器。",
            )
            return@EpScaffold
        }

        if (!booted) {
            LoadingState()
            return@EpScaffold
        }

        if (permissionFailed) {
            ErrorState(message = "账本权限加载失败", onRetry = refreshAll)
            return@EpScaffold
        }

        if (!canRead) {
            BookCenteredHint(title = "家长还没有向你开放家庭账本，需要查看请联系家长")
            return@EpScaffold
        }

        when (tab) {
            "book" -> BookDailyTab(
                initialIntent = intent,
                onIntentConsumed = { intent = null },
                month = month,
                onMonthChange = { month = it },
                canWrite = canWrite,
                canManage = canManage,
                currentUserId = currentUserId,
                reloadKey = reloadKey,
            )
            "ledger" -> BookLedgerTab(
                reloadKey = reloadKey,
                canSeeNetWorth = canSeeNetWorth,
                onPickMonth = { picked ->
                    month = picked
                    tab = "book"
                },
            )
            "loan" -> if (!canSeeNetWorth) {
                BookCenteredHint(title = "暂时没有查看家庭贷款的权限")
            } else BookLoanTab(
                reloadKey = reloadKey,
                canReadBook = canRead,
                canWriteBook = canWrite,
                canManage = canManageLoan,
            )
            "finance" -> BookFinanceTab(
                canWrite = canWrite,
                canManage = canManage,
                currentUserId = currentUserId,
                reloadKey = reloadKey,
                onChanged = { reloadKey++ },
            )
        }
    }

    if (permVisible && isOwner) {
        BookPermissionDialog(
            onDismiss = { permVisible = false },
            onSaved = {
                permVisible = false
                bootTick++
            },
        )
    }
}

@Composable
private fun BookCenteredHint(title: String, subtitle: String? = null) {
    val palette = LocalPalette.current
    EpCard(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        padding = PaddingValues(horizontal = 24.dp, vertical = 48.dp),
        radius = 12.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    color = palette.text3,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
