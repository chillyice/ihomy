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
        let resource = try XCTUnwrap(Bundle(for: NativeLayoutTests.self)
            .url(forResource: "NativeLayoutFixtures", withExtension: "json"))
        let today = ScheduleLogic.todayString()
        let input = try String(contentsOf: resource, encoding: .utf8)
            .replacingOccurrences(of: "__QA_TODAY__", with: today)
        let fixtures = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(input.utf8)) as? [String: Any])
        // 在主线程预先生成不可变的响应，URLProtocol 可以在不同线程处理并发请求。
        var samples = fixtures
        samples["/store/agreement"] = ["userId": 73001, "accepted": false,
                                        "policy": try XCTUnwrap(fixtures["/public/store/policy"])]
        let replies = try samples.mapValues { object in
            let bytes = try JSONSerialization.data(withJSONObject: object, options: [.fragmentsAllowed])
            return String(decoding: bytes, as: UTF8.self)
        }
        StubURLProtocol.handler = { request in
            guard let url = request.url, url.host == "stub.invalid", url.path.hasPrefix("/api/") else {
                throw URLError(.unsupportedURL)
            }
            let data: String
            if url.path == "/api/auth/login" {
                data = """
                {"accessToken":"\(access)","refreshToken":"\(refresh)","expiresIn":3600,
                 "user":{"id":73001,"username":"owner","nickname":"QA owner","role":"OWNER","familyId":73001,"bookLevel":"MANAGE"}}
                """
            } else {
                data = replies[String(url.path.dropFirst(4))] ?? "[]"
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

        let pages = [
            ("weather", "/weather"),
            ("book", "/book"),
            ("plan", "/plan"),
            ("task", "/task"),
            ("wish", "/wish"),
            ("points", "/points"),
            ("achievements", "/achievements"),
            ("announcement", "/announcement"),
            ("member", "/member"),
            ("tree", "/tree"),
            ("shared", "/shared"),
            ("notification", "/notification"),
            ("recycle", "/recycle"),
            ("health", "/health"),
            ("iot", "/iot"),
            ("item", "/item"),
            ("storage-files", "/storage/files"),
            ("kitchen", "/kitchen"),
            ("kitchen-ingredients", "/kitchen/ingredients"),
            ("album", "/album"),
            ("cascade", "/cascade"),
            ("blog", "/blog"),
            ("diary", "/diary"),
            ("library", "/library"),
            ("music", "/music"),
            ("cinema", "/cinema"),
            ("tools", "/tools"),
            ("tools-unit", "/tools/unit"),
            ("tools-world-time", "/tools/world-time"),
            ("tools-almanac", "/tools/almanac"),
            ("tools-markdown", "/tools/markdown"),
            ("loan", "/tools/loan"),
            ("tools-file", "/tools/file"),
            ("tools-color", "/tools/color"),
            ("tools-image", "/tools/image"),
            ("settings", "/settings"),
            ("help", "/help"),
            ("agenda", "/plan?tab=plan"),
            ("reminder", "/reminder"),
            ("anniversary", "/anniversary"),
            ("recipe-new", "/kitchen/recipe/new"),
            ("recipe-view", "/kitchen/recipe/73001"),
            ("recipe-edit", "/kitchen/recipe/73001/edit"),
            ("album-view", "/album/73001"),
            ("blog-view", "/blog/73001"),
            ("blog-new", "/blog/edit"),
            ("blog-edit", "/blog/edit/73004"),
            ("diary-book", "/diary/book/73001"),
            ("diary-new", "/diary/edit"),
            ("diary-edit", "/diary/edit/73004"),
            ("library-new", "/library/edit"),
            ("library-edit", "/library/edit/73001"),
            ("settings-profile", "/settings?tab=profile"),
            ("settings-health", "/settings?tab=health"),
            ("settings-privacy", "/settings?tab=privacy"),
            ("settings-family", "/settings?tab=family"),
            ("settings-pointsRule", "/settings?tab=pointsRule"),
            ("settings-ai", "/settings?tab=ai"),
            ("settings-backup", "/settings?tab=backup"),
            ("settings-content", "/settings?tab=content"),
            ("settings-media", "/settings?tab=media"),
            ("settings-storage", "/settings?tab=storage"),
            ("settings-appearance", "/settings?tab=appearance"),
            ("settings-features", "/settings?tab=features"),
            ("settings-capabilities", "/settings?tab=capabilities"),
            ("settings-client", "/settings?tab=client"),
            ("settings-daily", "/settings?tab=daily"),
            ("settings-weather", "/settings?tab=weather"),
            ("settings-theme", "/settings?tab=theme"),
            ("settings-light", "/settings?tab=light"),
            ("settings-display", "/settings?tab=display")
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
            for (name, query) in [("login", [String: String]()), ("register", ["register": "1"]), ("join", ["invite": "ABC234"])] {
                env.router.pendingLoginQuery = query
                try await render(LoginView(), env: env, in: window, to: directory, name: "\(prefix)-\(name)")
            }
            try await render(LoginPrivacyView(), env: env, in: window, to: directory, name: prefix + "-privacy")
            try await render(ResetPasswordView(), env: env, in: window, to: directory, name: prefix + "-forgot")
            try await render(ResetPasswordView(token: "qa-ui-test"), env: env, in: window, to: directory, name: prefix + "-reset")
            _ = try await env.session.login(email: "owner@example.invalid", password: "fixture",
                                            captchaId: "layout", captchaCode: "1234")
            XCTAssertTrue(env.session.isLoggedIn)
            await env.session.accountGate.reload(in: env)
            XCTAssertEqual(env.session.accountGate.phase, .review)
            try await render(AccountBoundaryView(), env: env, in: window, to: directory, name: prefix + "-agreement")
            // 其余页面直接挂载外壳，测试不代表任何真实用户确认协议。
            try await render(MainTabView(), env: env, in: window, to: directory, name: prefix + "-home")
            // 通过真实路由解析和手机/平板外壳验证导航、底栏、安全区，避免单独渲染子视图漏掉这些差异。
            for (name, path) in pages {
                let route = try XCTUnwrap(WebRouteResolver.route(for: path), path)
                if case .web = route { XCTFail("原生入口退回网页 " + path); continue }
                if tablet { env.router.desktopPath = [route] } else { env.router.mobilePath = [route] }
                try await render(MainTabView(), env: env, in: window, to: directory, name: "\(prefix)-\(name)")
                XCTAssertEqual(tablet ? env.router.desktopPath : env.router.mobilePath, [route], path)
            }
        }
    }

    @MainActor
    private func render<Content: View>(_ content: Content, env: AppEnvironment, in window: UIWindow,
                                       to folder: URL, name: String) async throws {
        let host = UIHostingController(rootView: content.environment(env).tint(env.theme.palette.brand)
            .preferredColorScheme(env.theme.preferredColorScheme))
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
        host.dismiss(animated: false)
        window.rootViewController = nil
    }
}
