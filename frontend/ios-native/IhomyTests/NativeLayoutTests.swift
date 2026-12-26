import SwiftUI
import UIKit
import XCTest
@testable import Ihomy

/// 用模拟器本身的窗口和安全区，分别渲染 iPhone 与 iPad。仅使用内存会话和固定测试数据。
final class NativeLayoutTests: XCTestCase {
    @MainActor
    func testNativePagesInBothModes() async throws {
        let suite = "ihomy.layout.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer {
            defaults.removePersistentDomain(forName: suite)
            StubURLProtocol.handler = nil
        }
        let access = makeTestToken(expOffset: 3600)
        let refresh = makeTestToken(expOffset: 7200)
        StubURLProtocol.handler = { request in
            guard request.url?.host == "stub.invalid" else { throw URLError(.unsupportedURL) }
            let data: String
            switch request.url?.path {
            case "/api/auth/captcha":
                data = #"{"captchaId":"layout","image":""}"#
            case "/api/auth/login":
                data = """
                {"accessToken":"\(access)","refreshToken":"\(refresh)","expiresIn":3600,
                 "user":{"id":73001,"username":"owner","nickname":"QA owner","role":"OWNER","familyId":73001}}
                """
            case "/api/diary/list":
                data = """
                {"records":[
                    {"id":73004,"authorId":73001,"authorName":"QA owner","createdAt":"2026-12-26 10:00:00","content":"家庭日记"},
                    {"id":73002,"authorId":73001,"authorName":"QA owner","createdAt":"2026-12-22 07:30:00","content":"周末散步"},
                    {"id":73003,"authorId":73002,"authorName":"QA member","createdAt":"2026-12-25 12:00:00","content":"一起做饭"}
                ],"total":3}
                """
            case "/api/blog/list":
                data = """
                {"records":[
                    {"id":73001,"authorId":73001,"authorName":"QA owner","title":"早餐计划","summary":"周末家庭早餐安排","visibility":"FAMILY","createdAt":"2026-12-26 07:30:00"},
                    {"id":73002,"authorId":73002,"authorName":"QA member","title":"周末出行","summary":"带上水杯，记得出门之前关窗。","visibility":"PUBLIC","createdAt":"2026-12-25 08:15:00"}
                ],"total":2}
                """
            case "/api/public/weather":
                data = #"{"text":"晴","condition":"clear","temp":18}"#
            default:
                data = "[]"
            }
            return stubJSON("{\"code\":0,\"message\":\"ok\",\"data\":\(data)}")
        }

        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let savedWindow = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        let tablet = UIDevice.current.userInterfaceIdiom == .pad
        let device = tablet ? "tablet" : "phone"
        let directory = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("ihomy-layout-check", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer {
            window.isHidden = true
            window.rootViewController = nil
            savedWindow?.makeKeyAndVisible()
        }

        let pages: [(String, NativeRoute)] = [
            ("diary", .diary), ("diary-new", .diaryEdit(nil)), ("blog", .blog),
            ("tools", .tools), ("loan", .tool("loan")), ("tools-unit", .tool("unit")),
            ("tools-color", .tool("color")), ("tools-image", .tool("image")),
            ("tools-file", .tool("file")), ("tools-markdown", .tool("markdown")),
            ("tools-almanac", .tool("almanac")), ("tools-world-time", .tool("world-time"))
        ]
        for mode in [IhomyMode.dawn, .dusk] {
            let theme = ThemeStore(defaults: defaults)
            theme.setTheme(.warm)
            theme.setMode(mode)
            let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage(), theme: theme)
            env.session.bootstrap()
            env.layout.update(size: window.bounds.size, idiom: tablet ? .pad : .phone)
            XCTAssertEqual(env.layout.isMobileLayout, !tablet)
            window.overrideUserInterfaceStyle = mode == .dusk ? .dark : .light
            let prefix = "\(device)-\(mode == .dawn ? "dawn" : "dusk")"
            try await render(LoginView(), env: env, in: window, to: directory, name: prefix + "-login")
            _ = try await env.session.login(email: "owner@example.invalid", password: "fixture",
                                            captchaId: "layout", captchaCode: "1234")
            XCTAssertTrue(env.session.isLoggedIn)
            for (name, route) in pages {
                let content = NavigationStack { RouteDestination(route: route) }
                try await render(content, env: env, in: window, to: directory, name: "\(prefix)-\(name)")
            }
        }
    }

    @MainActor
    private func render<Content: View>(_ content: Content, env: AppEnvironment, in window: UIWindow,
                                       to folder: URL, name: String) async throws {
        let host = UIHostingController(rootView: content.environment(env).preferredColorScheme(env.theme.preferredColorScheme))
        window.rootViewController = host
        window.makeKeyAndVisible()
        // 让已拦截的 URLProtocol 请求、SwiftUI 布局和入场动画完成。
        try await Task.sleep(for: .milliseconds(700))
        host.view.layoutIfNeeded()
        XCTAssertGreaterThan(host.view.bounds.width, 300, name)
        XCTAssertGreaterThan(host.view.bounds.height, 500, name)
        XCTAssertEqual(window.overrideUserInterfaceStyle, env.theme.mode == .dusk ? .dark : .light)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let image = UIGraphicsImageRenderer(bounds: window.bounds, format: format).image { _ in
            XCTAssertTrue(window.drawHierarchy(in: window.bounds, afterScreenUpdates: true), name)
        }
        let bytes = try XCTUnwrap(image.pngData())
        try bytes.write(to: folder.appendingPathComponent(name + ".png"), options: .atomic)
        window.rootViewController = nil
    }
}
