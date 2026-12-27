import WebKit

/// 宿主页面在 Vue 挂载前先请求会话。文档加载完成不代表该请求成功。
/// 只辨认 main.js 在此处留下的唯一重试按钮，不检查网页文案、凭据或表单值。
@MainActor
enum HostedSessionStart {
    enum Result: String { case stop, retry, manual }

    // 隔离的脚本世界不与页面共享变量，编辑器首帧和登录态检查共用同一份交互记录。
    static func interactionGuard() -> WKUserScript {
        WKUserScript(source: """
            window.ihomyStartupUntouched = true
            for (const name of ['pointerdown', 'touchstart', 'keydown', 'beforeinput', 'input', 'compositionstart', 'paste', 'drop', 'wheel']) {
                document.addEventListener(name, () => { window.ihomyStartupUntouched = false },
                    { capture: true, once: true, passive: true })
            }
            """, injectionTime: .atDocumentStart, forMainFrameOnly: true, in: .defaultClient)
    }

    // didFinish 可能早于也可能晚于主框架的 open 回调。只在首次挂载前观察根节点，
    // 正常进入立即撤下。等待结束本身不是页面失败的证据。
    private static let check = """
        const root = document.getElementById('app')
        const pending = () => root?.isConnected && !root.hasAttribute('data-v-app')
        if (!pending()) return 'stop'
        if (!root.childElementCount) {
            await new Promise(resolve => {
                const done = () => { observer.disconnect(); clearTimeout(timer); resolve() }
                const observer = new MutationObserver(() => {
                    if (!pending() || root.childElementCount) done()
                })
                const timer = setTimeout(done, 30000)
                observer.observe(root, {childList:true, attributes:true, attributeFilter:['data-v-app']})
            })
        }
        if (!pending() || !root.querySelector(':scope > button:only-child')) return 'stop'
        return window.ihomyStartupUntouched === true && !navigator.userActivation?.hasBeenActive &&
            !document.activeElement?.matches('input,textarea,[contenteditable=true]') ? 'retry' : 'manual'
        """

    static func inspect(_ view: WKWebView) async -> Result {
        guard let value = try? await view.callAsyncJavaScript(check, arguments: [:], in: nil,
                                                               in: .defaultClient) as? String else { return .stop }
        return Result(rawValue: value) ?? .stop
    }
}
