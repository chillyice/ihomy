package top.ihomy.app.nativeclient.features.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import java.net.URLEncoder

/**
 * 健康报表分享快照(公开只读页 `/health/shared/:token`,对应 Web `HealthShared.vue`)。
 * 免登录:直接走无登录态 HttpClient 请求公开接口,只展示分享者生成那一刻冻结的报告。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun HealthSharedScreen(
    token: String,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    var loading by remember(token) { mutableStateOf(true) }
    var error by remember(token) { mutableStateOf(false) }
    var data by remember(token) { mutableStateOf<HealthSharedResponse?>(null) }

    LaunchedEffect(token) {
        loading = true
        error = false
        data = null
        try {
            val encodedToken = URLEncoder.encode(token, Charsets.UTF_8.name())
            val result = decodeEnvelopeData<HealthSharedResponse>(
                env.http.get("/public/health/share/$encodedToken"),
            )
            if (result.report == null) {
                error = true
            } else {
                data = result
            }
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }

    EpScaffold(
        title = "健康报表",
        onBack = onBack,
        showBreadcrumb = false,
    ) {
        when {
            loading -> EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 20.dp, vertical = 40.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HealthElementIconView(
                        icon = HealthElementIcon.Loading,
                        tint = palette.text2,
                        size = 18.dp,
                        spin = true,
                    )
                    Text(text = "正在打开…", color = palette.text2, fontSize = 13.sp)
                }
            }

            error -> EpCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 20.dp, vertical = 40.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "这份报告已过期或已被删除",
                        color = palette.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "健康报表分享链接只在生成后 7 天内有效，需要的话请让分享人重新分享一次。",
                        color = palette.text2,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 420.dp),
                    )
                    EpButton(
                        text = "回到首页",
                        onClick = onBack,
                        kind = EpButtonKind.Primary,
                    )
                }
            }

            data != null -> {
                val shared = data!!
                val report = shared.report
                if (report != null) {
                    val ownerName = shared.share?.ownerName?.takeIf { it.isNotBlank() } ?: "—"
                    val expireText = shared.share?.expireAt?.take(10)?.takeIf { it.isNotBlank() } ?: "—"
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                        Text(
                            text = "$ownerName 分享的健康报表",
                            color = palette.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "由 $ownerName 分享 · 有效期至 $expireText",
                            color = palette.text2,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            text = "这是一份只读快照，不含实时数据",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    HealthReportView(
                        report = report,
                        readOnly = true,
                    )
                }
            }
        }
    }
}
