import AppKit
import WebKit

/// 在 macOS 系统 WebKit 中打开同一份公开页面。只在临时数据仓库使用本机外观和回放身份，保留真实 UA 和输入环境。
@main
struct MacWebKit {
    struct Failure: Error, CustomStringConvertible {
        let description: String
        init(_ value: String) { description = value }
    }

    @MainActor
    static func main() {
        let application = NSApplication.shared
        application.setActivationPolicy(.accessory)
        Task { @MainActor in
            do {
                guard CommandLine.arguments.count == 2 else { throw Failure("Expected an output directory") }
                let output = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
                let script = try String(contentsOfFile: "test/ui-automation/mac_webkit.js", encoding: .utf8)
                let board = try String(contentsOfFile: "test/ui-automation/probes/board-ready.js", encoding: .utf8)
                let tests = "const boardReady = (\n\(board)\n);\n" + script
                for mode in ["dawn", "dusk"] {
                    try await check(mode, tests: tests, output: output)
                }
                exit(0)
            } catch {
                print("Mac WebKit failed", error)
                exit(1)
            }
        }
        application.run()
    }

    // 纸张或木纹本身就足以生成大 PNG。只取中间正文区，忽略最亮与最暗的少量噪点。
    static func hasBodyContrast(_ rep: NSBitmapImageRep) -> Bool {
        let w = rep.pixelsWide, h = rep.pixelsHigh
        var levels: [CGFloat] = []
        for y in stride(from: h * 115 / 1000, to: h * 885 / 1000, by: max(1, h / 112)) {
            for x in stride(from: w * 297 / 1000, to: w * 62 / 100, by: max(1, w / 180)) {
                guard let c = rep.colorAt(x: x, y: y)?.usingColorSpace(.sRGB) else { continue }
                levels.append(0.299 * c.redComponent + 0.587 * c.greenComponent + 0.114 * c.blueComponent)
            }
        }
        levels.sort()
        return levels.count > 40 && levels[levels.count - 21] - levels[20] > 0.25
    }

    @MainActor
    static func check(_ mode: String, tests: String, output: URL) async throws {
        let initScript = #"""
        if (location.origin === 'http://127.0.0.1:19492' && location.pathname === '/mini-games/space-cadet/index.html') {
          const state = window.qaGraphics = { contexts: [], error: '', count: 0 }
          const get = HTMLCanvasElement.prototype.getContext
          HTMLCanvasElement.prototype.getContext = function(type, ...rest) {
            const result = get.call(this, type, ...rest)
            if (/webgl/i.test(type) && state.contexts.length < 6) state.contexts.push(type + '=' + Boolean(result))
            return result
          }
          window.addEventListener('webglcontextlost', () => { state.count++ }, true)
          const report = (error) => {
            state.error = /audio/i.test(error) ? 'audio' : /webgl|context/i.test(error) ? 'graphics'
              : /wasm|memory/i.test(error) ? 'wasm' : /fetch|network/i.test(error) ? 'network' : 'other'
          }
          window.addEventListener('error', event => report(event.message))
          window.addEventListener('unhandledrejection', event => report(String(event.reason)))
        }
        if (window === window.top && location.origin === 'http://127.0.0.1:19492') {
          localStorage.setItem('ihomy-lang', 'zh-CN')
          localStorage.setItem('ihomy:morning:v1', '{"enabled":false}')
          const theme = JSON.stringify({ theme: 'warm', mode: '\#(mode)', autoMode: false })
          localStorage.setItem('ihomy-theme', theme)
          localStorage.setItem('ihomy:wallpaper:theme:v1', theme)
          if (['/games/huarong', '/games/2048', '/games/embed/space-cadet'].includes(location.pathname)) {
            // 仅本机静态回放使用的占位符，不能登录任何服务器。
            localStorage.setItem('token', 'mac-layout-offline')
            localStorage.setItem('userInfo', JSON.stringify({
              id: 73001, familyId: 73001, role: 'OWNER', nickname: 'QA', permissions: []
            }))
            if (location.pathname === '/games/2048') {
              // 固定可合并的中局，同时检查亮色数字块和深色数字块。
              const values = [2, 2, 16, 8, 64, 32, 4, 8, 16, 64, 128, 32]
              const tiles = values.map((value, i) => ({ id: i + 1, row: Math.floor(i / 4), col: i % 4, value }))
              localStorage.setItem('ihomy:games:2048:state:v1', JSON.stringify({ tiles, score: 1600, achieved: false }))
            }
          }
        }
        """#
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        let scripts = config.userContentController
        scripts.addUserScript(WKUserScript(source: initScript, injectionTime: .atDocumentStart, forMainFrameOnly: false))
        let rules = #"""
        [
          {"trigger":{"url-filter":"^https?://"},"action":{"type":"block"}},
          {"trigger":{"url-filter":"^http://127\\.0\\.0\\.1:19492/"},"action":{"type":"ignore-previous-rules"}}
        ]
        """#
        let filter: WKContentRuleList = try await withCheckedThrowingContinuation { continuation in
            WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "ihomy-mac-local", encodedContentRuleList: rules) { result, _ in
                guard let result else {
                    continuation.resume(throwing: Failure("Cannot isolate network"))
                    return
                }
                continuation.resume(returning: result)
            }
        }
        scripts.add(filter)
        let frame = NSRect(x: 0, y: 0, width: 1440, height: 900)
        let view = WKWebView(frame: frame, configuration: config)
        let window = NSWindow(contentRect: frame, styleMask: [.titled], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.contentView = view
        window.appearance = NSAppearance(named: mode == "dusk" ? .darkAqua : .aqua)
        if #available(macOS 14.0, *) { NSApp.activate() }
        window.makeKeyAndOrderFront(nil)
        window.makeFirstResponder(view)
        defer { window.close() }

        let pages = [
            ("login", "/login"), ("app", ""), ("commands", ""), ("help", "/help"),
            ("wallpaper", "/wallpaper"), ("games-huarong", "/games/huarong"),
            ("games-2048", "/games/2048"), ("graphics", "/games/embed/space-cadet")
        ]
        for (step, path) in pages {
            print("Mac WebKit", mode, step)
            if !path.isEmpty {
                guard let url = URL(string: "http://127.0.0.1:19492" + path) else { throw Failure(path) }
                view.load(URLRequest(url: url))
                for _ in 0..<300 {
                    try await Task.sleep(nanoseconds: 100_000_000)
                    if view.url == url && !view.isLoading { break }
                }
                guard view.url == url, !view.isLoading else { throw Failure("Could not load " + path) }
            }
            // 显式等待回调。部分 SDK 在省略回调时选择返回 Void 的重载。
            let completed: String = try await withCheckedThrowingContinuation { continuation in
                view.callAsyncJavaScript(
                    tests + "\nreturn await checkMacPage(step, mode)",
                    arguments: ["mode": mode, "step": step], in: nil, in: .page
                ) { result in
                    switch result {
                    case let .success(value):
                        guard let name = value as? String else {
                            continuation.resume(throwing: Failure("Unexpected result for " + step))
                            return
                        }
                        continuation.resume(returning: name)
                    case let .failure(error):
                        continuation.resume(throwing: error)
                    }
                }
            }
            guard completed == step else { throw Failure(step) }
            if step == "commands" || step == "graphics" { continue }
            var capture: Data?
            for attempt in 0..<4 {
                if attempt > 0 { try await Task.sleep(nanoseconds: 600_000_000) }
                let image = try await view.takeSnapshot(configuration: nil)
                guard image.size.width >= 960, image.size.height >= 600,
                      let tiff = image.tiffRepresentation, let rep = NSBitmapImageRep(data: tiff),
                      hasBodyContrast(rep),
                      let png = rep.representation(using: .png, properties: [:]), png.count > 16_384 else { continue }
                capture = png
                break
            }
            guard let data = capture else { throw Failure("Missing page content " + step) }
            let destination = output.appendingPathComponent("mac-\(mode)-\(step).png")
            try data.write(to: destination, options: .atomic)
        }
    }
}
