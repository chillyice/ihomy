import SwiftUI
import WebKit
import UniformTypeIdentifiers
import Combine

/// 站内 Web 内容容器(游戏 / 模拟器 / 瓦舍炊烟 / 家圃时光等本身就是 Web 运行时的模块)。
/// 普通续期凭证由宿主持有。只向站内主框架响应短期访问状态。
struct WebModuleView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let path: String
    let title: String
    var query: [URLQueryItem] = []
    var onCloseCall: (() -> Void)? = nil
    var onOfficeDraft: ((String) -> Bool)? = nil

    @StateObject private var model = WebContainerModel()
    @State private var confirmingImportClose = false
    private var isHealthImport: Bool { path == HealthImportPage.path }
    @AppStorage(MobileLocale.storageKey) private var storedLocale = ""

    var body: some View {
        let palette = env.theme.palette
        ZStack(alignment: .top) {
            if let webView = model.webView {
                WebViewRepresentable(webView: webView)
                    .id(ObjectIdentifier(webView))
                    .allowsHitTesting(!model.awaitingGameSession)
                    .accessibilityHidden(model.awaitingGameSession)
                    .onReceive(webView.publisher(for: \.url)) { url in
                        guard let url, HostSessionHandler.trusted(url), model.webView === webView else { return }
                        if url.path != "/touch" { model.touchReader.cancel() }
                        if url.path != "/chat" { model.finishCall() }
                        env.registerHost(ObjectIdentifier(webView), path: url.path) { [weak webView] in
                            guard let webView, webView.canGoBack else { return false }
                            webView.goBack()
                            return true
                        }
                    }
                    .onDisappear {
                        model.touchReader.cancel()
                        env.clearHost(ObjectIdentifier(webView))
                    }
            } else {
                ProgressView()
                    .tint(palette.brand)
            }

            // 保持 WKWebView 挂载，成功取到当前账号的快照前只显示原生加载状态。
            if model.awaitingGameSession {
                palette.background.overlay { ProgressView().tint(palette.brand) }
            }

            if model.isLoading {
                ProgressView()
                    .progressViewStyle(.linear)
                    .tint(palette.brand)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 2)
            }

            if model.isPreparingSlowly && model.errorMessage == nil {
                VStack(spacing: 12) {
                    ProgressView().tint(palette.brand)
                    Text("正在启动网页…")
                        .font(.subheadline)
                        .foregroundStyle(palette.textSecondary)
                    Button("重新加载") {
                        model.reload(session: env.session)
                    }
                    .buttonStyle(PrimaryActionButtonStyle(palette: palette))
                    .frame(width: 160)
                }
                .padding(24)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                .frame(maxHeight: .infinity)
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
                    if WebRouteResolver.isStandalone(path) {
                        Button("返回") { dismiss() }
                    }
                }
                .padding(24)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                .padding(.horizontal, 24)
                .frame(maxHeight: .infinity)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let onCloseCall {
                ToolbarItem(placement: .cancellationAction) {
                    Button("结束并返回") {
                        Task { @MainActor in
                            if let view = model.webView, let url = view.url, HostSessionHandler.trusted(url) {
                                _ = try? await view.evaluateJavaScript("window.dispatchEvent(new Event('ihomy-close-call'))")
                            }
                            onCloseCall()
                        }
                    }
                }
            }
            if isHealthImport {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") {
                        guard let view = model.webView, HealthImportPage.matches(view.url) else {
                            dismiss()
                            return
                        }
                        view.evaluateJavaScript("document.querySelector('.health-import')?.dataset.importPhase === 'send'") { busy, _ in
                            guard model.webView === view else { return }
                            if busy as? Bool == true { confirmingImportClose = true }
                            else { closeImport() }
                        }
                    }
                    .confirmationDialog("停止后续导入？", isPresented: $confirmingImportClose, titleVisibility: .visible) {
                        Button("停止并关闭", role: .destructive) { closeImport() }
                        Button("继续导入", role: .cancel) {}
                    } message: {
                        Text("已提交的批次会保留。关闭后需重新选择文件才能再次导入。")
                    }
                }
            } else if env.layout.isMobileLayout {
                ToolbarItem(placement: .topBarTrailing) {
                    IhomyMenu("网页操作") {
                        if onCloseCall != nil || !env.session.isLoggedIn {
                            IhomyMenuButton("后退", systemImage: "chevron.left") { model.goBack() }
                                .disabled(!model.canGoBack)
                        }
                        IhomyMenuButton("前进", systemImage: "chevron.right") { model.goForward() }
                            .disabled(!model.canGoForward)
                        IhomyMenuButton("刷新", systemImage: "arrow.clockwise") { model.reload(session: env.session) }
                    } label: {
                        Image(systemName: "ellipsis")
                            .frame(width: 44, height: 44)
                    }
                    .accessibilityLabel("网页操作")
                }
                .ihomyToolbarBackground(hidden: palette.isWarm)
            } else {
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
                .ihomyToolbarBackground(hidden: palette.isWarm)
            }
        }
        .onReceive(model.taggedRecipe) { id in
            guard model.webView?.window != nil else { return }
            env.router.open(.kitchenRecipeDetail(id))
            env.router.pendingTaggedRecipe = id
        }
        .onReceive(model.returnToHost) { _ in
            if model.webView?.window != nil { dismiss() }
        }
        .onDisappear {
            model.callPage = false
            model.finishCall()
            model.cancelPreparation()
        }
        .task(id: "\(AppConfig.webURL(path, query: query)?.absoluteString ?? path)|\(env.session.familyScopeKey)|\(env.session.sessionGeneration)|\(env.theme.theme.rawValue)|\(env.theme.mode.rawValue)|\(env.theme.autoMode)|\(storedLocale)") {
            guard let url = AppConfig.webURL(path, query: query) else {
                model.errorMessage = "页面地址无效"
                return
            }
            model.officeDraft = onOfficeDraft
            model.callPage = onCloseCall != nil && path == "/chat" && !env.session.isReview
            await model.start(url: url, session: env.session, theme: env.theme)
        }
    }

    private func closeImport() {
        if let view = model.webView, HealthImportPage.matches(view.url) {
            view.evaluateJavaScript("window.dispatchEvent(new Event('ihomy-close-health-import'))", completionHandler: nil)
        }
        dismiss()
    }
}

enum HealthImportPage {
    static let path = "/settings/health/import"

    static func matches(_ url: URL?) -> Bool {
        guard let url else { return false }
        return url.path == path && AppConfig.isSameOrigin(url)
    }
}

/// WKWebView 的 SwiftUI 包装;导航与令牌逻辑都在 `WebContainerModel`。
private struct WebViewRepresentable: UIViewRepresentable {
    let webView: WKWebView

    func makeUIView(context: Context) -> WKWebView { webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

// WKUserContentController 持有处理器，处理器只弱引用主应用会话。
@MainActor
private final class HostSessionHandler: NSObject, WKScriptMessageHandlerWithReply {
    weak var session: SessionStore?
    weak var theme: ThemeStore?
    weak var owner: WebContainerModel?

    static func appearance(_ theme: ThemeStore, defaults: UserDefaults = .standard) -> [String: Any] {
        let locale = MobileLocale.resolve(defaults.string(forKey: MobileLocale.storageKey) ?? "")
        return ["theme": theme.theme.webTheme.rawValue, "mode": theme.mode.rawValue,
                "autoMode": theme.autoMode, "locale": locale]
    }
    let scope: String
    let generation: Int

    init(session: SessionStore, theme: ThemeStore, owner: WebContainerModel) {
        self.owner = owner
        self.session = session
        self.theme = theme
        self.scope = session.familyScopeKey
        self.generation = session.sessionGeneration
    }

    static func trusted(_ url: URL) -> Bool {
        AppConfig.isSameOrigin(url)
    }

    func userContentController(_ userContentController: WKUserContentController,
                               didReceive message: WKScriptMessage,
                               replyHandler: @escaping (Any?, String?) -> Void) {
        guard message.frameInfo.isMainFrame,
              let source = message.webView, let owner, owner.webView === source,
              let url = message.frameInfo.request.url, Self.trusted(url),
              let request = message.body as? [String: Any],
              let action = request["action"] as? String,
              let session, let theme, session.isLoggedIn, session.sessionGeneration == generation, session.familyScopeKey == scope else {
            replyHandler(nil, "Session unavailable")
            return
        }
        if action == "callDisplay" {
            guard owner.callPage, !session.isReview, session.accountGate.phase == .ready,
                  source.window != nil, let current = source.url, Self.trusted(current),
                  current.path == "/chat", url.path == "/chat",
                  let signal = HostedCallSignal(request) else {
                replyHandler(nil, "Inactive call")
                return
            }
            LiveActivityController.receive(signal, from: owner.callOwner)
            replyHandler(["handled": true], nil)
            return
        }
        if action == "touchCook" {
            guard source.window != nil, let current = source.url, Self.trusted(current),
                  let code = request["code"] as? String, TouchLink.validCode(code),
                  current.path == "/n/" + code,
                  let id = request["recipeId"] as? String, let number = Int64(id),
                  number > 0, String(number) == id else {
                replyHandler(["status": "fallback"], nil); return
            }
            guard WarmFeatureGateVisibility.isVisible(featureId: "kitchen", userId: session.user?.id) else {
                replyHandler(["status": "hidden"], nil); return
            }
            replyHandler(["status": "ok"], nil)
            owner.taggedRecipe.send(id)
            return
        }
        if action.hasPrefix("touch") {
            let language = MobileLocale.resolve(UserDefaults.standard.string(forKey: MobileLocale.storageKey) ?? "")
            owner.touchReader.request(request, view: source, locale: language, valid: { [weak owner, weak session, weak source] in
                guard let owner, let session, let source, owner.webView === source,
                      source.window != nil, let current = source.url,
                      Self.trusted(current), current.path == "/touch",
                      session.isLoggedIn, session.sessionGeneration == self.generation,
                      session.familyScopeKey == self.scope else { return false }
                return true
            }, reply: replyHandler)
            return
        }
        if action == "officeDraft" || action == "officeExport" {
            guard source.window != nil, let current = source.url, Self.trusted(current),
                  current.path == "/tools/ai-playground", let deliver = owner.officeDraft,
                  URLComponents(url: current, resolvingAgainstBaseURL: false)?.queryItems?.contains(URLQueryItem(name: "office", value: "1")) == true else {
                replyHandler(["handled": false], nil)
                return
            }
            if action == "officeDraft", let text = request["text"] as? String, (1...8000).contains(text.utf16.count) {
                replyHandler(["handled": deliver(text)], nil)
            } else if action == "officeExport", let ext = request["ext"] as? String,
                      ["docx","xlsx","png","txt","md","csv","pdf"].contains(ext),
                      let payload = request["data"] as? String, payload.utf8.count <= 12_000_000,
                      let file = Data(base64Encoded: payload), !file.isEmpty {
                replyHandler(["handled": owner.exportOffice(file, ext: ext)], nil)
            } else { replyHandler(["handled": false], nil) }
            return
        }
        if action == "mealDevice" || action == "mealAlerts" {
            guard let current = source.url, Self.trusted(current), current.path == "/kitchen/meal" else {
                replyHandler(nil, "Kitchen page unavailable")
                return
            }
            if action == "mealDevice" {
                replyHandler(["device": KitchenMealAlerts.device],nil)
                return
            }
            guard let raw = request["plan"] as? String, raw.utf8.count <= 64000,
                  let plan = try? JSONDecoder().decode(MealBellPlan.self,from: Data(raw.utf8)) else {
                replyHandler(nil,"Invalid timer plan")
                return
            }
            Task { @MainActor [self] in
                guard owner.webView === source, session.sessionGeneration == generation, session.isLoggedIn,
                      session.familyScopeKey == scope else { replyHandler(nil, "Session changed"); return }
                let scheduled = await KitchenMealAlerts.apply(plan)
                replyHandler(["scheduled": scheduled],nil)
            }
            return
        }
        // 只允许当前主框架退出自身，脚本不能指定下一个页面。
        if action == "back" {
            guard source.window != nil, let current = source.url, WebStartupPolicy.canReturnToHost(current) else {
                replyHandler(["handled": false], nil)
                return
            }
            replyHandler(["handled": true], nil)
            owner.returnToHost.send()
            return
        }
        if action == "open" { owner.didOpenHostSession(source) }
        let sentToken = request["sentToken"] as? String ?? ""
        Task { @MainActor [self] in
            guard owner.webView === source, session.sessionGeneration == generation else {
                replyHandler(nil, "Session changed")
                return
            }
            let token: String?
            switch action {
            case "open":
                token = await session.validAccessToken()
            case "refresh" where !sentToken.isEmpty:
                token = await session.refreshAfterUnauthorized(sentToken: sentToken)
            case "logout" where sentToken == session.accessToken:
                await session.logout()
                replyHandler(true, nil)
                return
            default:
                replyHandler(nil, "Unsupported session request")
                return
            }
            guard let token, session.sessionGeneration == generation, session.familyScopeKey == scope, session.isLoggedIn,
                  let user = session.user, let data = try? JSONEncoder().encode(user),
                  let profile = try? JSONSerialization.jsonObject(with: data) else {
                replyHandler(nil, "Session changed")
                return
            }
            guard owner.webView === source else {
                replyHandler(nil, "Session changed")
                return
            }
            await WebContainerModel.setAuthCookie(token: token, webView: source)
            guard owner.webView === source, session.sessionGeneration == generation,
                  session.familyScopeKey == scope, token == session.accessToken else {
                replyHandler(nil, "Session changed")
                return
            }
            if action == "open" { owner.confirmGameSession(source) }
            let appearance = Self.appearance(theme)
            replyHandler(["accessToken": token, "user": profile, "appearance": appearance], nil)
        }
    }
}

/// 仅重新创建尚未建立会话的首个站内页面。浏览历史、已打开的编辑器和用户手动刷新都不重放。
enum WebStartupPolicy {
    static func canReturnToHost(_ url: URL) -> Bool {
        guard AppConfig.isSameOrigin(url) else { return false }
        let path = WebRouteResolver.cleanPath(url.path)
        return path == "/tools/light-lab" || path.hasPrefix("/games/")
    }

    static func canRecover(requested: URL, current: URL?, canGoBack: Bool, loggedIn: Bool, retried: Bool) -> Bool {
        guard loggedIn, !retried, !canGoBack, AppConfig.isSameOrigin(requested),
              current == nil || current == requested else { return false }
        let path = requested.path
        return path == "/games" || path.hasPrefix("/games/") || path.hasPrefix("/tools/") || path == HealthImportPage.path
    }
}

@MainActor
final class WebContainerModel: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
    var callPage = false
    private(set) var callOwner = UUID()

    func finishCall() {
        LiveActivityController.endCall(from: callOwner)
        callOwner = UUID()
    }

    let touchReader = TouchTagReader()
    let taggedRecipe = PassthroughSubject<String, Never>()
    let returnToHost = PassthroughSubject<Void, Never>()
    @Published var isLoading = false
    @Published private(set) var awaitingGameSession = false
    private var gameSessionTimeout: Task<Void, Never>?
    @Published private(set) var isPreparingSlowly = false
    @Published var canGoBack = false
    @Published var canGoForward = false
    @Published var errorMessage: String?
    @Published private(set) var webView: WKWebView?

    private var initialURL: URL?
    private var currentScope: String?
    private var currentGeneration: Int?
    private var preparation: Task<Void, Never>?
    private var watchdog: Task<Void, Never>?
    private var editorPaint: Task<Void, Never>?
    private var opening: (navigation: WKNavigation, session: SessionStore, retryTheme: ThemeStore?)?
    private var sessionCheck: Task<Void, Never>?
    private var firstNavigation: WKNavigation?

    func cancelPreparation() {
        gameSessionTimeout?.cancel()
        gameSessionTimeout = nil
        firstNavigation = nil
        opening = nil
        sessionCheck?.cancel()
        sessionCheck = nil
        editorPaint?.cancel()
        editorPaint = nil
        isPreparingSlowly = false
        preparation?.cancel()
        preparation = nil
        watchdog?.cancel()
        watchdog = nil
    }
    private var pickerDelegate: DocumentPickerDelegate?
    var officeDraft: ((String) -> Bool)?
    func exportOffice(_ data: Data, ext: String) -> Bool {
        guard let presenter = topViewController() else { return false }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-" + UUID().uuidString).appendingPathExtension(ext)
        do {
            try data.write(to: url, options: [.atomic, .completeFileProtection])
            let sheet = UIActivityViewController(activityItems: [url], applicationActivities: nil)
            sheet.completionWithItemsHandler = { _, _, _, _ in try? FileManager.default.removeItem(at: url) }
            sheet.popoverPresentationController?.sourceView = presenter.view
            sheet.popoverPresentationController?.sourceRect = CGRect(x: presenter.view.bounds.midX, y: presenter.view.bounds.midY, width: 1, height: 1)
            presenter.present(sheet, animated: true)
            return true
        } catch { return false }
    }

    func start(url: URL, session: SessionStore, theme: ThemeStore, recovering: Bool = false) async {
        guard HostSessionHandler.trusted(url) else {
            errorMessage = "页面地址无效"
            return
        }
        if !recovering, currentScope == session.familyScopeKey, currentGeneration == session.sessionGeneration, url == initialURL, let webView,
           webView.url != nil || webView.isLoading {
            if awaitingGameSession && gameSessionTimeout == nil { waitForGameSession(webView) }
            if let current = webView.url, HostSessionHandler.trusted(current) {
                webView.overrideUserInterfaceStyle = theme.mode == .dusk ? .dark : .light
                let preference = HostSessionHandler.appearance(theme)
                _ = try? await webView.callAsyncJavaScript(
                    "window.dispatchEvent(new CustomEvent('ihomy-appearance', { detail: preference }))",
                    arguments: ["preference": preference], in: nil, contentWorld: .page
                )
            }
            return
        }
        cancelPreparation()
        webView?.navigationDelegate = nil
        webView?.uiDelegate = nil
        webView?.stopLoading()
        webView = nil
        errorMessage = nil
        isLoading = false
        canGoBack = false
        canGoForward = false
        currentScope = session.familyScopeKey
        currentGeneration = session.sessionGeneration
        initialURL = url
        awaitingGameSession = url.path == "/games" || url.path.hasPrefix("/games/")
        let configuration = WKWebViewConfiguration()
        // 只标识需要宿主会话，凭证仍通过同源主框架消息通道传递。
        configuration.applicationNameForUserAgent = [configuration.applicationNameForUserAgent, "IhomyHost/1"]
            .compactMap { $0 }.joined(separator: " ")
        if officeDraft != nil && url.path == "/tools/ai-playground" {
            let key = "ihomy.office.webstore." + session.familyScopeKey
            let identifier = UserDefaults.standard.string(forKey: key).flatMap { UUID(uuidString: $0) } ?? UUID()
            UserDefaults.standard.set(identifier.uuidString, forKey: key)
            configuration.websiteDataStore = WKWebsiteDataStore(forIdentifier: identifier)
        } else {
            configuration.websiteDataStore = .nonPersistent()
        }
        configuration.defaultWebpagePreferences.allowsContentJavaScript = true
        configuration.allowsInlineMediaPlayback = true
        configuration.mediaTypesRequiringUserActionForPlayback = []
        configuration.userContentController.addScriptMessageHandler(
            HostSessionHandler(session: session, theme: theme, owner: self), contentWorld: .page, name: "ihomyHost"
        )
        if WebStartupPolicy.canRecover(requested: url, current: nil, canGoBack: false,
                                       loggedIn: session.isLoggedIn, retried: recovering) {
            configuration.userContentController.addUserScript(HostedSessionStart.interactionGuard())
        }
        let view = WKWebView(frame: .zero, configuration: configuration)
        view.overrideUserInterfaceStyle = theme.mode == .dusk ? .dark : .light
        view.navigationDelegate = self
        view.uiDelegate = self
        view.allowsBackForwardNavigationGestures = true
        view.allowsLinkPreview = true
        view.backgroundColor = .clear
        view.isOpaque = false
        // 先把 WKWebView 挂到窗口。SwiftUI 重排可能取消外层 task，导航由本实例持有并在离场时取消。
        webView = view
        load(view, session: session, reload: false, initialTheme: theme, recovering: recovering)
    }

    private func load(_ view: WKWebView, session: SessionStore, reload: Bool,
                      initialTheme: ThemeStore? = nil, recovering: Bool = false) {
        cancelPreparation()
        errorMessage = nil
        isLoading = true
        watchdog = Task { [weak self, weak view] in
            // 首个 WebKit 网络进程可能在 30 秒之后才回调 setCookie。提示用户后仍等待同一次准备，
            // 不能跳过会话校验，也不能让迟到的回调覆盖重试后的页面。
            do { try await Task.sleep(for: .seconds(12)) } catch { return }
            guard let view, self?.webView === view, self?.preparation != nil, !Task.isCancelled else { return }
            self?.isPreparingSlowly = true
            do { try await Task.sleep(for: .seconds(63)) } catch { return }
            guard let self, self.webView === view, self.preparation != nil, !Task.isCancelled else { return }
            self.cancelPreparation()
            self.isLoading = false
            self.errorMessage = "页面加载失败，请检查网络后重试。"
        }
        preparation = Task { [weak self, weak view] in
            guard let view else { return }
            let token = session.isLoggedIn ? await session.validAccessToken() : nil
            if let token, !Task.isCancelled { await Self.setAuthCookie(token: token, webView: view) }
            guard !Task.isCancelled, let self, self.webView === view else { return }
            self.watchdog?.cancel()
            self.watchdog = nil
            self.isPreparingSlowly = false
            self.preparation = nil
            guard self.currentScope == session.familyScopeKey, self.currentGeneration == session.sessionGeneration,
                  !session.isLoggedIn || (token != nil && token == session.accessToken), let url = self.initialURL else {
                self.isLoading = false
                self.errorMessage = "页面加载失败，请检查网络后重试。"
                return
            }
            self.waitForGameSession(view)
            let navigation = reload && view.url != nil ? view.reload() : view.load(URLRequest(url: url))
            guard let navigation, session.isLoggedIn else { return }
            self.opening = (navigation, session, recovering || reload ? nil : initialTheme)
            guard let initialTheme else { return }
            self.watchFirstNavigation(navigation, in: view, url: url, session: session,
                                      theme: initialTheme, recovering: recovering)
            if !recovering, EditorFirstPaint.applies(to: url) {
                self.watchEditorPaint(view, url: url, session: session, theme: initialTheme)
            }
        }
    }

    // 写入 Cookie 后，WebKit 仍可能在读到第一个文档前停住。桥接一旦启动就撤下保护，
    // 不要求图片等次要资源全部加载结束，更不会在有用户输入后自动重放页面。
    private func watchFirstNavigation(_ navigation: WKNavigation, in view: WKWebView, url: URL,
                                      session: SessionStore, theme: ThemeStore, recovering: Bool) {
        firstNavigation = navigation
        watchdog = Task { [weak self, weak view] in
            do { try await Task.sleep(for: .seconds(12)) } catch { return }
            guard self?.firstNavigation === navigation, self?.webView === view, !Task.isCancelled else { return }
            self?.isPreparingSlowly = true
            do { try await Task.sleep(for: .seconds(14)) } catch { return }
            guard let self, let view, self.firstNavigation === navigation, self.webView === view,
                  !Task.isCancelled, view.window != nil, self.currentScope == session.familyScopeKey,
                  self.currentGeneration == session.sessionGeneration,
                  WebStartupPolicy.canRecover(requested: url, current: view.url, canGoBack: view.canGoBack,
                                              loggedIn: session.isLoggedIn, retried: recovering) else { return }
            self.watchdog = nil
            await self.start(url: url, session: session, theme: theme, recovering: true)
        }
    }

    // 首帧之后不再监控。旧实例、地址、会话或可编辑状态变化，均不能重放这次导航。
    private func watchEditorPaint(_ view: WKWebView, url: URL, session: SessionStore, theme: ThemeStore) {
        editorPaint = Task { [weak self, weak view] in
            var blanks = 0
            for _ in 0..<12 {
                do { try await Task.sleep(for: .seconds(3)) } catch { return }
                guard let self, let view, self.webView === view, !Task.isCancelled,
                      self.currentScope == session.familyScopeKey,
                      self.currentGeneration == session.sessionGeneration else { return }
                guard self.firstNavigation == nil, !view.isLoading, view.window != nil,
                      view.window?.windowScene?.activationState == .foregroundActive,
                      !view.bounds.isEmpty, view.url == url else { continue }
                switch await EditorFirstPaint.inspect(view) {
                case .painted, .stop: return
                case .loading: blanks = 0
                case .blank:
                    blanks += 1
                    if blanks < 3 {
                        view.setNeedsDisplay()
                        view.scrollView.setNeedsDisplay()
                        continue
                    }
                    guard let icon = await EditorFirstPaint.toolbar(in: view), !icon.isEmpty,
                          !Task.isCancelled, self.webView === view, view.window?.isKeyWindow == true,
                          self.currentScope == session.familyScopeKey,
                          self.currentGeneration == session.sessionGeneration,
                          WebStartupPolicy.canRecover(requested: url, current: view.url, canGoBack: view.canGoBack,
                                                      loggedIn: session.isLoggedIn, retried: false) else { return }
                    self.editorPaint = nil
                    await self.start(url: url, session: session, theme: theme, recovering: true)
                    return
                }
            }
        }
    }

    // 当文档已加载但 Web 等待原生会话失败时，保留原有来源、登录和家庭约束。
    // 自动恢复与首次导航、首帧检查共享一次重建机会；手动刷新或触摸后只给重试入口。
    private func checkSessionStart(_ view: WKWebView, navigation: WKNavigation?) {
        guard let opening, opening.navigation === navigation else { return }
        self.opening = nil
        let session = opening.session
        guard let url = initialURL, view.url == url,
              WebStartupPolicy.canRecover(requested: url, current: view.url, canGoBack: view.canGoBack,
                                          loggedIn: session.isLoggedIn, retried: false) else { return }
        sessionCheck = Task { [weak self, weak view] in
            guard let view else { return }
            let result = await HostedSessionStart.inspect(view)
            guard !Task.isCancelled, result != .stop, let self, self.webView === view, view.window != nil,
                  self.currentScope == session.familyScopeKey, self.currentGeneration == session.sessionGeneration,
                  session.isLoggedIn, view.url == url, !view.canGoBack, !view.isLoading else { return }
            self.sessionCheck = nil
            if result == .retry, let theme = opening.retryTheme {
                await self.start(url: url, session: session, theme: theme, recovering: true)
            } else {
                self.errorMessage = "页面加载失败，请检查网络后重试。"
            }
        }
    }

    // didFinish 与收到 open 消息都不代表会话已确认。老站点未回调时保留原生重试。
    func confirmGameSession(_ view: WKWebView) {
        guard webView === view, awaitingGameSession else { return }
        gameSessionTimeout?.cancel()
        gameSessionTimeout = nil
        awaitingGameSession = false
    }

    private func waitForGameSession(_ view: WKWebView) {
        guard let path = initialURL?.path, path == "/games" || path.hasPrefix("/games/") else { return }
        gameSessionTimeout?.cancel()
        awaitingGameSession = true
        gameSessionTimeout = Task { [weak self, weak view] in
            do { try await Task.sleep(for: .seconds(32)) } catch { return }
            guard let self, let view, self.webView === view, self.awaitingGameSession,
                  !Task.isCancelled, self.errorMessage == nil else { return }
            self.errorMessage = "无法连接应用登录状态，请重新加载。"
        }
    }

    func didOpenHostSession(_ view: WKWebView) {
        guard firstNavigation != nil, webView === view else { return }
        firstNavigation = nil
        watchdog?.cancel()
        watchdog = nil
        isPreparingSlowly = false
    }

    func reload(session: SessionStore) {
        guard let webView else { return }
        load(webView, session: session, reload: true)
    }

    func goBack() {
        webView?.goBack()
    }

    func goForward() {
        webView?.goForward()
    }

    fileprivate static func setAuthCookie(token: String, webView: WKWebView) async {
        guard let host = AppConfig.serverOrigin.host, !token.isEmpty else { return }
        let store = webView.configuration.websiteDataStore.httpCookieStore
        let properties: [HTTPCookiePropertyKey: Any] = [
            .name: "ihomy_at",
            .value: token,
            .domain: host,
            .path: "/",
            .secure: "TRUE",
            HTTPCookiePropertyKey(rawValue: "HttpOnly"): "TRUE"
        ]
        guard let cookie = HTTPCookie(properties: properties) else { return }
        await withCheckedContinuation { continuation in
            store.setCookie(cookie) { continuation.resume() }
        }
    }

    // MARK: - WKNavigationDelegate

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = navigationAction.request.url else {
            decisionHandler(.allow)
            return
        }
        let scheme = url.scheme?.lowercased() ?? ""
        if scheme == "about" || scheme == "data" || scheme == "blob" || scheme == "javascript" {
            decisionHandler(navigationAction.targetFrame?.isMainFrame == false ? .allow : .cancel)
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
            guard IhomyRedirectPolicy.allows(from: AppConfig.serverOrigin, to: url) else {
                decisionHandler(.cancel)
                return
            }
            if HostSessionHandler.trusted(url) || navigationAction.targetFrame?.isMainFrame == false {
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
        guard self.webView === webView else { return }
        finishCall()
        sessionCheck?.cancel()
        sessionCheck = nil
        if opening?.navigation !== navigation { opening = nil }
        isLoading = true
        errorMessage = nil
        refreshNavigationState(webView)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        guard self.webView === webView else { return }
        if firstNavigation === navigation { didOpenHostSession(webView) }
        isLoading = false
        refreshNavigationState(webView)
        checkSessionStart(webView, navigation: navigation)
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        guard self.webView === webView else { return }
        finishCall()
        if firstNavigation === navigation { didOpenHostSession(webView) }
        if opening?.navigation === navigation { opening = nil }
        handle(error)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        guard self.webView === webView else { return }
        finishCall()
        if firstNavigation === navigation { didOpenHostSession(webView) }
        if opening?.navigation === navigation { opening = nil }
        handle(error)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        guard self.webView === webView else { return }
        finishCall()
        cancelPreparation()
        if let initialURL {
            waitForGameSession(webView)
            webView.load(URLRequest(url: initialURL))
        }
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
            if HostSessionHandler.trusted(url) {
                webView.load(URLRequest(url: url))
            } else {
                UIApplication.shared.open(url)
            }
        }
        return nil
    }

    /// 网页 `<input type="file">` 走系统文件选择器(音乐/图书/厨房图片上传等)。
    @available(iOS 18.4, *)
    func webView(_ webView: WKWebView, runOpenPanelWith parameters: WKOpenPanelParameters, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping ([URL]?) -> Void) {
        guard let presenter = topViewController() else {
            completionHandler(nil)
            return
        }
        let healthFile = frame.isMainFrame && HealthImportPage.matches(webView.url)
        let picker = UIDocumentPickerViewController(
            forOpeningContentTypes: healthFile ? [.zip, .xml] : [.image, .movie, .audio, .data],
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
        presentAlert(title: nil, message: message, buttons: ["好"]) { _ in completionHandler() }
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
