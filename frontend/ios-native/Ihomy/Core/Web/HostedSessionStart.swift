import WebKit

/// 宿主页面在 Vue 挂载前先请求会话。文档加载完成不代表该请求成功。
/// 只辨认 main.js 在此处留下的唯一重试按钮，不检查网页文案、凭据或表单值。
@MainActor
enum HostedSessionStart {
    enum Result: String { case stop, retry, manual }

    // 隔离的脚本世界不与页面共享变量，编辑器首帧和登录态检查共用同一份交互记录。
    // WebKit 可把宿主执行的脚本当作激活手势。用文档启动时注册的实际交互与焦点判断。
    static func interactionGuard() -> WKUserScript {
        WKUserScript(source: """
            (() => {
                let untouched = true
                const stop = () => { untouched = false }
                const events = ['pointerdown', 'pointerup', 'touchstart', 'touchend', 'click', 'keydown', 'keyup',
                                'beforeinput', 'input', 'compositionstart', 'paste', 'drop', 'wheel']
                for (const name of events) document.addEventListener(name, stop,
                    { capture: true, once: true, passive: true })
                window.ihomyStartupUntouched = () => {
                    const focused = document.activeElement
                    return untouched && !focused?.isContentEditable && !focused?.matches('input,textarea,select,iframe')
                }
            })()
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
        return window.ihomyStartupUntouched?.() === true ? 'retry' : 'manual'
        """

    static func inspect(_ view: WKWebView) async -> Result {
        // contentWorld: 选择带返回值的异步重载。省略回调的 in:in: 重载只返回 Void。
        let result = try? await view.callAsyncJavaScript(check, arguments: [:], in: nil, contentWorld: .defaultClient)
        guard let value = result as? String else { return .stop }
        return Result(rawValue: value) ?? .stop
    }
}
