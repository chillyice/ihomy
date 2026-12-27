import WebKit
import XCTest
@testable import Ihomy

@MainActor
final class HostedSessionStartTests: XCTestCase {
    private enum FixtureError: Error { case documentLoadTimedOut }

    // 与生产容器相同的隔离脚本世界，不依赖网络、账号或外部页面。
    private func document() async throws -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.userContentController.addUserScript(HostedSessionStart.interactionGuard())
        let view = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 844), configuration: config)
        _ = try XCTUnwrap(view.loadHTMLString("<!doctype html><div id='app'></div>", baseURL: nil))
        let deadline = ContinuousClock.now.advanced(by: .seconds(45))
        while ContinuousClock.now < deadline {
            if !view.isLoading,
               let ready = try? await view.evaluateJavaScript("document.getElementById('app') !== null") as? Bool,
               ready { return view }
            try await Task.sleep(for: .milliseconds(100))
        }
        throw FixtureError.documentLoadTimedOut
    }

    private func check(_ view: WKWebView, _ script: String, expect expected: HostedSessionStart.Result,
                       line: UInt = #line) async throws {
        _ = try await view.evaluateJavaScript("(() => { const root = document.getElementById('app'); " + script + "; return true })()")
        let result = await HostedSessionStart.inspect(view)
        XCTAssertEqual(result, expected, line: line)
    }

    func testSessionFailureBeforeAndAfterDocumentCompletion() async throws {
        let view = try await document()
        try await check(view, "root.innerHTML = '<button>重试</button>'", expect: .retry)
        try await check(view, """
            root.replaceChildren()
            setTimeout(() => root.append(document.createElement('button')), 100)
            """, expect: .retry)
        try await check(view, "root.innerHTML = '<main><button>重试</button></main>'", expect: .stop)
        try await check(view, "root.innerHTML = '<button></button><button></button>'", expect: .stop)
        try await check(view, "root.setAttribute('data-v-app',''); root.innerHTML = '<button></button>'", expect: .stop)
    }

    func testInteractionInMainDocumentDisablesAutomaticRecovery() async throws {
        let view = try await document()
        try await check(view, """
            document.dispatchEvent(new Event('touchstart'))
            window.ihomyStartupUntouched = true
            root.innerHTML = '<button>重试</button>'
            """, expect: .manual)
    }


    // Verification branch only. Each view is a synthetic about:blank document.
    func testReadSyntheticDocumentState() async throws {
        let view = try await document()
        let rootJS = "document.getElementById('app').innerHTML = '<button>retry</button>'; true"
        _ = try await view.evaluateJavaScript(rootJS)
        let state = """
            (() => {
                const r = document.getElementById('app')
                return JSON.stringify([document.readyState,!!r, r?.isConnected, r?.hasAttribute('data-v-app'),
                    r?.childElementCount, r?.firstElementChild?.localName, r?.matches('#app'),
                    !!r?.querySelector(':scope > button:only-child'), window.ihomyStartupUntouched,
                    navigator.userActivation?.hasBeenActive, document.activeElement?.tagName])
            })()
            """
        for world in [WKContentWorld.defaultClient, WKContentWorld.page] {
            let name = world === WKContentWorld.page ? "page" : "client"
            let kind = "SyntheticDOM " + name
            do {
                let v = try await view.evaluateJavaScript(state, in: nil, in: world)
                print(kind, "eval", String(describing: v))
            } catch { print(kind, "eval-error", error as NSError) }
            for (index, script) in ["return 'retry'", "return " + state, """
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
                """].enumerated() {
                do {
                    let result = try await view.callAsyncJavaScript(script, arguments: [:], in: nil, in: world)
                    print(kind, index, "async", String(describing: result), String(describing: result as? String))
                } catch { print(kind, index, "async-error", error as NSError) }
            }
        }
        let result = await HostedSessionStart.inspect(view)
        print("SyntheticDOM Swift result", result.rawValue)
    }

    func testGameCanRetryOnlyOnItsOriginalFirstNavigation() throws {
        let url = try XCTUnwrap(AppConfig.webURL("/games/petlink"))
        func allowed(_ current: URL?, back: Bool = false, login: Bool = true, retried: Bool = false) -> Bool {
            WebStartupPolicy.canRecover(requested: url, current: current, canGoBack: back, loggedIn: login, retried: retried)
        }
        XCTAssertTrue(allowed(url))
        XCTAssertFalse(allowed(url, retried: true))
        XCTAssertFalse(allowed(url, back: true))
        XCTAssertFalse(allowed(url, login: false))
        XCTAssertFalse(allowed(AppConfig.webURL("/games/2048")))
    }
}
