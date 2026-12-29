import SwiftUI
import WebKit

/// The regular AppEnvironment and its host bridge are intentionally absent from this session.
struct DemoWorkspaceView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var entered = false
    @State private var native = false
    @State private var failed = false
    private let origin = DemoWorkspaceSite.configured()

    var body: some View {
        NavigationStack {
            Group {
                if failed {
                    Text("演示服务不可用，已停止加载。请退出后重试。").padding()
                } else if let origin {
                    if native {
                        NativeReviewView(origin: origin)
                    } else if entered {
                        DemoWorkspaceBrowser(origin: origin) { failed = true }
                    } else {
                        VStack(spacing: 18) {
                            Image(systemName: "house.and.flag").font(.largeTitle).foregroundStyle(.secondary)
                            Text("只使用演示账号和虚构内容。原生演示支持家庭成员与计划，退到后台后需重新登录。网页演示使用另一份独立会话。")
                            Text(origin.absoluteString).font(.footnote).foregroundStyle(.secondary)
                            Button("进入原生演示") { native = true }.buttonStyle(.borderedProminent)
                            Button("进入网页演示") { entered = true }.buttonStyle(.bordered)
                        }
                        .padding(24)
                        .frame(maxWidth: 420)
                    }
                } else {
                    Text("演示环境尚未配置，请稍后再试。").padding()
                }
            }
            .navigationTitle("演示工作区")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("退出演示") { dismiss() }
                }
            }
        }
    }
}

enum DemoWorkspaceSite {
    private struct Policy: Decodable { let demoOrigin: String? }

    static func configured() -> URL? {
        guard let file = Bundle.main.url(forResource: "WorkspacePolicy", withExtension: "json"),
              let data = try? Data(contentsOf: file),
              let policy = try? JSONDecoder().decode(Policy.self, from: data) else { return nil }
        return validated(policy.demoOrigin)
    }

    static func validated(_ value: String?) -> URL? {
        guard let value, value.utf8.count <= 261, !value.contains("\n"), !value.contains("\r"),
              value.range(of: #"^https://review(?:-[a-z0-9]{1,20})?\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$"#,
                          options: .regularExpression) != nil,
              let url = URL(string: value), url.host.map({ "https://" + $0 == value }) == true else { return nil }
        return url
    }

    static func accepts(_ url: URL?, origin: URL) -> Bool {
        guard let url else { return false }
        return url.scheme == "https" && url.host == origin.host && url.port == nil
            && url.user == nil && url.password == nil
    }
}

private struct DemoWorkspaceBrowser: UIViewRepresentable {
    let origin: URL
    let fail: () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(origin: origin, fail: fail) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.userContentController = WKUserContentController()
        config.preferences.javaScriptCanOpenWindowsAutomatically = false
        let browser = WKWebView(frame: .zero, configuration: config)
        browser.navigationDelegate = context.coordinator
        context.coordinator.start(browser)
        return browser
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static func dismantleUIView(_ browser: WKWebView, coordinator: Coordinator) {
        coordinator.closed = true
        browser.navigationDelegate = nil
        browser.stopLoading()
        browser.loadHTMLString("", baseURL: nil)
    }

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate {
        let origin: URL
        let fail: () -> Void
        var closed = false

        init(origin: URL, fail: @escaping () -> Void) {
            self.origin = origin
            self.fail = fail
        }

        func start(_ browser: WKWebView) {
            guard let host = origin.host else { return }
            let escaped = host.replacingOccurrences(of: ".", with: "\\.")
            let rules = [".*", "^https://" + escaped + "/", "^wss://" + escaped + "/", "^data:", "^blob:"]
                .enumerated().map { index, pattern in
                    ["trigger": ["url-filter": pattern], "action": ["type": index == 0 ? "block" : "ignore-previous-rules"]]
                }
            guard let data = try? JSONSerialization.data(withJSONObject: rules),
                  let encoded = String(data: data, encoding: .utf8) else { return }
            WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "ihomy-demo-" + host,
                                                                   encodedContentRuleList: encoded) { [weak self, weak browser] list, _ in
                guard let self, !self.closed, let browser else { return }
                guard let list else { self.fail(); return }
                browser.configuration.userContentController.add(list)
                browser.load(URLRequest(url: self.origin.appendingPathComponent("login"), cachePolicy: .reloadIgnoringLocalCacheData))
            }
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            let allowed = !closed && navigationAction.targetFrame != nil
                && DemoWorkspaceSite.accepts(navigationAction.request.url, origin: origin)
            decisionHandler(allowed ? .allow : .cancel)
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationResponse: WKNavigationResponse,
                     decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
            let allowed = !closed && DemoWorkspaceSite.accepts(navigationResponse.response.url, origin: origin)
                && ((navigationResponse.response as? HTTPURLResponse)?.statusCode ?? 500) < 400
            decisionHandler(allowed ? .allow : .cancel)
            if !allowed && !closed && navigationResponse.isForMainFrame { fail() }
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            if !closed && (error as NSError).code != NSURLErrorCancelled { fail() }
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            if !closed && (error as NSError).code != NSURLErrorCancelled { fail() }
        }

        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
            if !closed { fail() }
        }
    }
}
