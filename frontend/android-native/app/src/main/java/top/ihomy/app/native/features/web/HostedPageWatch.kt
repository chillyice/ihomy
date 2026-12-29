package top.ihomy.app.nativeclient.features.web

import kotlinx.coroutines.delay

internal fun canReturnFromHostedPage(path: String): Boolean =
    path == "/tools/light-lab" || path.startsWith("/games/") && path.length > "/games/".length

/**
 * 从本次 WebView 绑定或一次主文档导航开始计时。Cookie、页面提交、JS 回调中的任意
 * 一个都可能缺席。重试只由用户触发，不能自动重放表单、跳过会话或展示上一页。
 */
internal suspend fun watchHostedPage(
    active: () -> Boolean,
    onSlow: () -> Unit,
    onTimeout: () -> Unit,
) {
    delay(12_000)
    if (!active()) return
    onSlow()
    delay(63_000)
    if (active()) onTimeout()
}
