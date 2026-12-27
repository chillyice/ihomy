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
            window.ihomyStartupUntouched = () => true
            root.innerHTML = '<button>重试</button>'
            """, expect: .manual)
    }

    func testEditorAndHostKeepInputWhenScriptsRunOrPageOverridesGuard() async throws {
        let view = try await document()
        // 从真实脚本读到空数组，表示尚在等待画布。无返回值和交互后的停止判据都是 nil。
        let before = await EditorFirstPaint.toolbar(in: view)
        XCTAssertEqual(before, CGRect.zero)
        try await check(view, "root.innerHTML = '<button>重试</button>'", expect: .retry)
        try await check(view, """
            const input = document.createElement('input')
            document.body.append(input)
            input.dispatchEvent(new Event('beforeinput', { bubbles: true }))
            input.remove()
            window.ihomyStartupUntouched = () => true
            """, expect: .manual)
        let after = await EditorFirstPaint.toolbar(in: view)
        XCTAssertNil(after)
    }

    func testInteractionWhileWaitingForHostPreventsAutomaticReload() async throws {
        let view = try await document()
        try await check(view, """
            setTimeout(() => {
                document.dispatchEvent(new Event('keydown'))
                root.append(document.createElement('button'))
            }, 100)
            """, expect: .manual)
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
