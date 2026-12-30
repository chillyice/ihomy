import SwiftUI
import WebKit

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
            titleObserver = view.observe(\.title, options: [.new]) { [weak self] _, change in
                guard let maybe = change.newValue, let title = maybe else { return }
                let fields = title.split(separator: "/")
                guard fields.count == 4, fields[0] == "plan", let id = Int64(fields[2]), Int64(fields[3]) != nil else { return }
                let kind = String(fields[1])
                DispatchQueue.main.async { [weak self] in
                    guard let self, self.active else { return }
                    if kind == "fault" { self.fail() }
                    else if kind == "ready" && id == 0 { self.input.firstFrame() }
                    else if id > 0 && (kind == "device" || kind == "room") { self.input.pick(kind, id) }
                }
            }
        }

        func stop() {
            active = false
            titleObserver?.invalidate()
            titleObserver = nil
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
