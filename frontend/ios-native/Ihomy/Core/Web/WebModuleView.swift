import SwiftUI
import WebKit

/// 站内 Web 内容容器(游戏 / 模拟器 / 瓦舍炊烟 / 家圃时光等本身就是 Web 运行时的模块)。
/// 以原生会话注入 Web 端登录态:
/// - `localStorage.token` / `refreshToken` / `userInfo`(与 `stores/user.js` 同键)
/// - Cookie `ihomy_at`(后端给私有照片、电子书、视频流鉴权)
/// Web 端 401 自动续期轮换后的令牌在页面完成 / 退到后台时回写 Keychain,避免两边 refresh token 分叉。
struct WebModuleView: View {
    @Environment(AppEnvironment.self) private var env
    let path: String
    let title: String
    var query: [URLQueryItem] = []

    @StateObject private var model = WebContainerModel()

    var body: some View {
        let palette = env.theme.palette
        ZStack(alignment: .top) {
            if let webView = model.webView {
                WebViewRepresentable(webView: webView)
                    .opacity(model.isLoading && model.hasNeverFinished ? 0 : 1)
            } else {
                ProgressView()
                    .tint(palette.brand)
            }

            if model.isLoading {
                ProgressView()
                    .progressViewStyle(.linear)
                    .tint(palette.brand)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 2)
            }

            if let errorMessage = model.errorMessage {
                VStack(spacing: 14) {
                    Image(systemName: "wifi.exclamationmark")
                        .font(.system(size: 34, weight: .medium))
                        .foregroundStyle(palette.brand)
                    Text(errorMessage)
                        .font(.subheadline)
                        .foregroundStyle(palette.textSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)
                    Button("重新加载") {
                        model.reload(session: env.session)
                    }
                    .buttonStyle(PrimaryActionButtonStyle(palette: palette))
                    .frame(width: 160)
                }
                .padding(24)
                .glassSurface(cornerRadius: 22, fill: palette.card)
                .padding(.horizontal, 24)
                .frame(maxHeight: .infinity)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    model.goBack()
                } label: {
                    Image(systemName: "chevron.left")
                }
                .disabled(!model.canGoBack)
                .accessibilityLabel("后退")
                Button {
                    model.goForward()
                } label: {
                    Image(systemName: "chevron.right")
                }
                .disabled(!model.canGoForward)
                .accessibilityLabel("前进")
                Button {
                    model.reload(session: env.session)
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel("刷新")
            }
        }
        .task(id: "\(path)|\(env.session.familyScopeKey)") {
            guard let url = AppConfig.webURL(path, query: query) else {
                model.errorMessage = "页面地址无效"
                return
            }
            await model.start(url: url, session: env.session)
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willResignActiveNotification)) { _ in
            Task { await model.syncTokensBack(session: env.session) }
        }
        .onDisappear {
            Task { await model.syncTokensBack(session: env.session) }
        }
    }
}

/// WKWebView 的 SwiftUI 包装;导航与令牌逻辑都在 `WebContainerModel`。
private struct WebViewRepresentable: UIViewRepresentable {
    let webView: WKWebView

    func makeUIView(context: Context) -> WKWebView { webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

@MainActor
final class WebContainerModel: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
    @Published var isLoading = false
    @Published var canGoBack = false
    @Published var canGoForward = false
    @Published var errorMessage: String?
    @Published var hasNeverFinished = true
    @Published private(set) var webView: WKWebView?

    private weak var session: SessionStore?
    private var initialURL: URL?
    private var didStart = false
    private var pickerDelegate: DocumentPickerDelegate?

    private struct WebTokenSnapshot: Decodable {
        let token: String
        let refreshToken: String
        let userInfo: String
    }

    func start(url: URL, session: SessionStore) async {
        self.session = session
        self.initialURL = url
        if let webView {
            await injectFreshState(webView: webView, session: session)
            if webView.url == nil || !didStart { webView.load(URLRequest(url: url)) }
            didStart = true
            return
        }
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .default()
        configuration.defaultWebpagePreferences.allowsContentJavaScript = true
        configuration.allowsInlineMediaPlayback = true
        configuration.mediaTypesRequiringUserActionForPlayback = []
        let contentController = WKUserContentController()
        contentController.addUserScript(
            WKUserScript(
                source: Self.bootstrapScript(session: session),
                injectionTime: .atDocumentStart,
                forMainFrameOnly: true
            )
        )
        configuration.userContentController = contentController
        let view = WKWebView(frame: .zero, configuration: configuration)
        view.navigationDelegate = self
        view.uiDelegate = self
        view.allowsBackForwardNavigationGestures = true
        view.allowsLinkPreview = true
        view.backgroundColor = .clear
        view.isOpaque = false
        webView = view
        await setAuthCookie(token: session.accessToken, webView: view)
        view.load(URLRequest(url: url))
        didStart = true
    }

    func reload(session: SessionStore) {
        errorMessage = nil
        guard let webView else { return }
        Task {
            await injectFreshState(webView: webView, session: session)
            if webView.url != nil {
                webView.reload()
            } else if let initialURL {
                webView.load(URLRequest(url: initialURL))
            }
        }
    }

    func goBack() {
        webView?.goBack()
    }

    func goForward() {
        webView?.goForward()
    }

    private func injectFreshState(webView: WKWebView, session: SessionStore) async {
        await setAuthCookie(token: session.accessToken, webView: webView)
        _ = try? await webView.evaluateJavaScript(Self.tokenScript(session: session))
    }

    private func setAuthCookie(token: String, webView: WKWebView) async {
        guard let host = AppConfig.serverOrigin.host, !token.isEmpty else { return }
        let store = webView.configuration.websiteDataStore.httpCookieStore
        let properties: [HTTPCookiePropertyKey: Any] = [
            .name: "ihomy_at",
            .value: token,
            .domain: host,
            .path: "/",
            .secure: "TRUE"
        ]
        guard let cookie = HTTPCookie(properties: properties) else { return }
        await withCheckedContinuation { continuation in
            store.setCookie(cookie) { continuation.resume() }
        }
    }

    /// 把 Web 端 localStorage 里的最新令牌回写原生会话(Web 内 401 续期会轮换 refresh token)。
    func syncTokensBack(session: SessionStore) async {
        guard let webView else { return }
        let script = "JSON.stringify({token: localStorage.getItem('token') || '', refreshToken: localStorage.getItem('refreshToken') || '', userInfo: localStorage.getItem('userInfo') || 'null'})"
        guard let raw = try? await webView.evaluateJavaScript(script) as? String,
              let data = raw.data(using: .utf8),
              let snapshot = try? JSONDecoder().decode(WebTokenSnapshot.self, from: data) else {
            return
        }
        let userJSON = snapshot.userInfo == "null" ? nil : snapshot.userInfo
        session.adoptWebTokens(accessToken: snapshot.token, refreshToken: snapshot.refreshToken, userInfoJSON: userJSON)
        if let token = await session.validAccessToken() {
            await setAuthCookie(token: token, webView: webView)
        }
    }

    // MARK: - 注入脚本

    private static func jsString(_ value: String) -> String {
        guard let data = try? JSONSerialization.data(withJSONObject: [value]),
              let array = String(data: data, encoding: .utf8),
              array.count >= 2 else {
            return "\"\""
        }
        return String(array.dropFirst().dropLast())
    }

    private static func tokenScript(session: SessionStore) -> String {
        let userJSON = (try? JSONEncoder().encode(session.user))?.flatMap { String(data: $0, encoding: .utf8) } ?? "null"
        return """
        (function() {
          try {
            localStorage.setItem('token', \(jsString(session.accessToken)));
            localStorage.setItem('refreshToken', \(jsString(session.refreshToken)));
            var current = localStorage.getItem('userInfo');
            if (!current || current === 'null') {
              localStorage.setItem('userInfo', \(jsString(userJSON)));
            }
          } catch (e) {}
        })();
        """
    }

    private static func bootstrapScript(session: SessionStore) -> String {
        tokenScript(session: session)
    }

    // MARK: - WKNavigationDelegate

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = navigationAction.request.url else {
            decisionHandler(.allow)
            return
        }
        let scheme = url.scheme?.lowercased() ?? ""
        if scheme == "about" || scheme == "data" || scheme == "blob" || scheme == "javascript" {
            decisionHandler(.allow)
            return
        }
        if scheme == "ihomy" {
            decisionHandler(.cancel)
            Task { @MainActor in
                NotificationCenter.default.post(name: .ihomyInternalDeepLink, object: url)
            }
            return
        }
        if scheme == "http" || scheme == "https" {
            let host = url.host?.lowercased() ?? ""
            let serverHost = AppConfig.serverOrigin.host?.lowercased() ?? ""
            if host == serverHost || host.hasSuffix(".\(serverHost)") || serverHost.isEmpty {
                decisionHandler(.allow)
            } else {
                decisionHandler(.cancel)
                UIApplication.shared.open(url)
            }
            return
        }
        decisionHandler(.cancel)
        UIApplication.shared.open(url)
    }

    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        isLoading = true
        errorMessage = nil
        refreshNavigationState(webView)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        isLoading = false
        hasNeverFinished = false
        refreshNavigationState(webView)
        if let session {
            Task { await syncTokensBack(session: session) }
        }
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        handle(error)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        handle(error)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        if let initialURL { webView.load(URLRequest(url: initialURL)) }
    }

    private func handle(_ error: Error) {
        isLoading = false
        let nsError = error as NSError
        if nsError.domain == NSURLErrorDomain && nsError.code == NSURLErrorCancelled { return }
        errorMessage = "页面加载失败，请检查网络后重试。"
    }

    private func refreshNavigationState(_ webView: WKWebView) {
        canGoBack = webView.canGoBack
        canGoForward = webView.canGoForward
    }

    // MARK: - WKUIDelegate

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if navigationAction.targetFrame == nil, let url = navigationAction.request.url {
            if url.host == AppConfig.serverOrigin.host {
                webView.load(URLRequest(url: url))
            } else {
                UIApplication.shared.open(url)
            }
        }
        return nil
    }

    /// 网页 `<input type="file">` 走系统文件选择器(音乐/图书/厨房图片上传等)。
    func webView(_ webView: WKWebView, runOpenPanelWith parameters: WKOpenPanelParameters, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping ([URL]?) -> Void) {
        guard let presenter = topViewController() else {
            completionHandler(nil)
            return
        }
        let picker = UIDocumentPickerViewController(
            forOpeningContentTypes: [.image, .movie, .audio, .data],
            asCopy: true
        )
        picker.allowsMultipleSelection = parameters.allowsMultipleSelection
        let delegate = DocumentPickerDelegate { [weak self] urls in
            self?.pickerDelegate = nil
            completionHandler(urls)
        }
        pickerDelegate = delegate
        picker.delegate = delegate
        presenter.present(picker, animated: true)
    }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        presentAlert(title: nil, message: message, buttons: ["好"], completion: completionHandler)
    }

    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        presentAlert(title: nil, message: message, buttons: ["取消", "确定"]) { index in
            completionHandler(index == 1)
        }
    }

    private func presentAlert(title: String?, message: String, buttons: [String], completion: @escaping (Int) -> Void) {
        guard let presenter = topViewController() else {
            completion(0)
            return
        }
        let alert = UIAlertController(title: title, message: message, preferredStyle: .alert)
        for (index, title) in buttons.enumerated() {
            alert.addAction(UIAlertAction(title: title, style: index == 0 && buttons.count > 1 ? .cancel : .default) { _ in
                completion(index)
            })
        }
        presenter.present(alert, animated: true)
    }

    private func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap { $0.windows }.first(where: { $0.isKeyWindow }) ?? scenes.first?.windows.first
        var controller = window?.rootViewController
        while let presented = controller?.presentedViewController {
            controller = presented
        }
        return controller
    }
}

extension Notification.Name {
    static let ihomyInternalDeepLink = Notification.Name("ihomy.internal.deepLink")
}

/// 保留到系统文件选择器回调完成,避免 delegate 被提前释放。
private final class DocumentPickerDelegate: NSObject, UIDocumentPickerDelegate {
    private let completion: ([URL]?) -> Void

    init(completion: @escaping ([URL]?) -> Void) {
        self.completion = completion
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        completion(urls)
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        completion(nil)
    }
}
