import SwiftUI
import WebKit

enum ItemSceneEvent: Equatable {
    case ready, fault
    case pick(String, Int64)

    init?(_ value: String) {
        let parts = value.split(separator: "/", omittingEmptySubsequences: false)
        guard parts.count == 2, let id = Int64(parts[1]), String(id) == parts[1] else { return nil }
        switch (parts[0], id) {
        case ("ready", 0): self = .ready
        case ("fault", 0): self = .fault
        case ("room", 1...), ("device", 1...): self = .pick(String(parts[0]), id)
        default: return nil
        }
    }
}

/// 仅加载应用内渲染资源。页面无法访问账号、网络、文件系统或原生消息桥。
struct ItemSceneCanvas: UIViewRepresentable {
    let model: String
    let frameData: String
    let sequence: Int
    let action: String
    let pick: (String, Int64) -> Void
    let firstFrame: () -> Void
    let failure: () -> Void

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate {
        var input: ItemSceneCanvas
        private var loaded = false
        private var lastModel = ""
        private var lastData = ""
        private var lastAction: Int
        private var active = true
        private weak var canvas: WKWebView?
        private var titleObserver: NSKeyValueObservation?

        init(_ value: ItemSceneCanvas) {
            input = value
            lastAction = value.sequence
        }

        func page() throws -> String {
            func resource(_ name: String, _ ext: String = "js", _ dir: String? = "scene") throws -> String {
                guard let url = Bundle.main.url(forResource: name, withExtension: ext, subdirectory: dir)
                else { throw CocoaError(.fileNoSuchFile) }
                return try String(contentsOf: url, encoding: .utf8)
            }
            let modules = try ["roomDesign", "shaders", "snapshot", "geometry", "renderer"].map { name in
                try resource(name, "js", name == "roomDesign" ? nil : "scene")
                    .components(separatedBy: .newlines)
                    .filter { !$0.trimmingCharacters(in: .whitespaces).hasPrefix("import ") }
                    .joined(separator: "\n")
            }
            return try resource("native", "html")
                .replacingOccurrences(of: "// IHOMY_MODULES", with: modules.joined(separator: "\n"))
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            let url = navigationAction.request.url
            decisionHandler(!loaded && (url == nil || url?.absoluteString == "about:blank") ? .allow : .cancel)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            loaded = true
            update(webView)
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { fail() }
        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { fail() }
        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { fail() }
        func fail() {
            if active {
                active = false
                DispatchQueue.main.async { [weak self] in self?.input.failure() }
            }
        }
        func observe(_ view: WKWebView) {
            canvas = view
            titleObserver = view.observe(\.title, options: [.new]) { [weak self] _, _ in
                DispatchQueue.main.async { [weak self] in self?.takeEvents() }
            }
        }

        // 页面标题须可朗读，事件只由本地页面交给原生端，网页不能调用原生方法。
        private func takeEvents() {
            guard active else { return }
            canvas?.evaluateJavaScript("window.takePlanEvents?.() || []") { [weak self] result, _ in
                guard let self, self.active, let values = result as? [String] else { return }
                for event in values.compactMap(ItemSceneEvent.init) {
                    switch event {
                    case .fault: self.fail(); return
                    case .ready: self.input.firstFrame()
                    case let .pick(kind, id): self.input.pick(kind, id)
                    }
                }
            }
        }

        func stop() {
            active = false
            titleObserver?.invalidate()
            titleObserver = nil
            canvas = nil
        }

        private func send(_ method: String, _ value: String, _ view: WKWebView) {
            let encoded = Data(value.utf8).base64EncodedString()
            view.evaluateJavaScript("window.planFrame && window.planFrame('\(method)','\(encoded)')") { [weak self] result, error in
                if error != nil || result as? Bool != true { self?.fail() }
            }
        }

        func update(_ view: WKWebView) {
            guard active && loaded else { return }
            if input.model != lastModel {
                send("load", input.model, view)
                lastModel = input.model
                lastData = ""
            }
            if input.frameData != lastData {
                send("state", input.frameData, view)
                lastData = input.frameData
            }
            if lastAction != input.sequence {
                lastAction = input.sequence
                if ["flat","reset","left","right","in","out","lock"].contains(input.action) {
                    send(input.action, "", view)
                }
            }
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        let view = WKWebView(frame: .zero, configuration: config)
        view.scrollView.isScrollEnabled = false
        view.scrollView.bounces = false
        view.scrollView.contentInsetAdjustmentBehavior = .never
        view.navigationDelegate = context.coordinator
        context.coordinator.observe(view)
        #if DEBUG && targetEnvironment(simulator)
        let flags = ProcessInfo.processInfo.arguments
        if flags.contains("--test-item-map"), flags.contains("--sample-item-scene"), flags.contains("--test-scene-fault") {
            context.coordinator.fail()
            return view
        }
        #endif
        view.accessibilityLabel = "立体户型图，单指旋转，双指缩放"
        do { view.loadHTMLString(try context.coordinator.page(), baseURL: nil) }
        catch { context.coordinator.fail() }
        return view
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        context.coordinator.input = self
        context.coordinator.update(uiView)
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        coordinator.stop()
        uiView.navigationDelegate = nil
        uiView.stopLoading()
        uiView.evaluateJavaScript("window.planFrame?.('dispose')")
    }
}
