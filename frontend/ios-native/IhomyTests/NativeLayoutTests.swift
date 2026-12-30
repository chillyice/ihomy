import SwiftUI
import UIKit
import XCTest
@testable import Ihomy

/// 模拟一次登录的协议状态。URLProtocol 回调可在不同队列并行触发。
private final class LayoutAgreementState: @unchecked Sendable {
    private let lock = NSLock()
    private var accepted = false
    private var listRequests = 0
    private var sunRequests = 0
    private var homeRequests = 0

    func recordHome() { lock.withLock { homeRequests += 1 } }
    var homeReads: Int { lock.withLock { homeRequests } }

    func recordSun() { lock.withLock { sunRequests += 1 } }
    var sunReads: Int { lock.withLock { sunRequests } }

    func recordList() { lock.withLock { listRequests += 1 } }
    var vaultReads: Int { lock.withLock { listRequests } }

    func setAccepted(_ value: Bool) {
        lock.withLock { accepted = value }
    }

    var isAccepted: Bool { lock.withLock { accepted } }
}

/// 用模拟器本身的窗口和安全区，分别渲染 iPhone 与 iPad。仅使用内存会话和固定测试数据。
final class NativeLayoutTests: XCTestCase {
    private static let swatches: [(String, Int, Int, Int)] = [
        ("public", 42, 132, 84), ("circle", 149, 77, 146),
        ("family", 49, 103, 169), ("private", 147, 91, 52), ("trash", 88, 88, 88)
    ]

    // 单位换算的 iPad 侧栏下半段是同一张纸，固定午后时隙下，窗格和窗外应有亮度差。
    // 直接比较最终截图，只有日表请求成功、计光数值正确仍然可能画出整页均匀的黑层。
    private func hasAfternoonWindow(_ image: UIImage, dark: Bool) -> Bool {
        guard let source = image.cgImage, let rgb = CGColorSpace(name: CGColorSpace.sRGB) else { return false }
        let side = 9
        func brightness(at row: CGFloat) -> Double? {
            let x = CGFloat(source.width) * 56 / 384, y = CGFloat(source.height) * row / 512
            let region = CGRect(x: floor(x) - 4, y: floor(y) - 4, width: CGFloat(side), height: CGFloat(side))
            guard let patch = source.cropping(to: region),
                  let context = CGContext(data: nil, width: side, height: side, bitsPerComponent: 8,
                                          bytesPerRow: side * 4, space: rgb,
                                          bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue |
                                              CGBitmapInfo.byteOrder32Big.rawValue),
                  let pixels = context.data?.assumingMemoryBound(to: UInt8.self) else { return nil }
            context.draw(patch, in: CGRect(origin: .zero, size: region.size))
            return withExtendedLifetime(context) {
                var sum = 0
                for i in stride(from: 0, to: side * side * 4, by: 4) {
                    sum += Int(pixels[i]) + Int(pixels[i + 1]) + Int(pixels[i + 2])
                }
                return Double(sum) / Double(side * side * 3)
            }
        }
        guard let light = brightness(at: 342), let shade = brightness(at: 455) else { return false }
        return light - shade >= (dark ? 3 : 8)
    }

    // 确认至少一张测试照片的两种棋盘颜色已真正绘入窗口，不接受纯标题、空封面或加载状态。
    private func hasTestPhoto(_ image: UIImage, inAlbumPanel: Bool) -> Bool {
        guard let source = image.cgImage, let rgb = CGColorSpace(name: CGColorSpace.sRGB) else { return false }
        let side = 160
        var bytes = [UInt8](repeating: 0, count: side * side * 4)
        let drew = bytes.withUnsafeMutableBytes { (buffer: UnsafeMutableRawBufferPointer) -> Bool in
            guard let context = CGContext(data: buffer.baseAddress, width: side, height: side, bitsPerComponent: 8,
                                          bytesPerRow: side * 4, space: rgb,
                                          bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue |
                                              CGBitmapInfo.byteOrder32Big.rawValue) else { return false }
            context.interpolationQuality = .none
            context.draw(source, in: CGRect(x: 0, y: 0, width: CGFloat(side), height: CGFloat(side)))
            return true
        }
        guard drew else { return false }
        for (scope, red, green, blue) in Self.swatches.prefix(4) {
            // iPad 右栏只认默认相册的大图，左侧相册封面不能掩盖详情加载失败。
            if inAlbumPanel && scope != "private" { continue }
            let tolerance = inAlbumPanel ? 22 : 12
            var low = 0, high = 0
            for offset in stride(from: side * 4 * 16, to: side * 4 * (side - 16), by: 4) {
                if inAlbumPanel && (offset / 4) % side < side / 2 { continue }
                let dr = Int(bytes[offset]) - red
                let dg = Int(bytes[offset + 1]) - green
                let db = Int(bytes[offset + 2]) - blue
                if max(abs(dr), abs(dg), abs(db)) <= tolerance { low += 1 }
                if max(abs(dr - 48), abs(dg - 48), abs(db - 48)) <= tolerance { high += 1 }
                if min(low, high) >= 10 { return true }
            }
        }
        return false
    }

    @MainActor
    func testSettingsIconSheetContainsBothAppearances() throws {
        XCTAssertEqual(SettingsPanelID.allCases.count, 14)
        func image(_ style: UIUserInterfaceStyle) throws -> Data {
            let traits = UITraitCollection(userInterfaceStyle: style)
            let sheet = try XCTUnwrap(UIImage(named: "SettingsSymbols", in: .main, compatibleWith: traits))
            XCTAssertEqual(sheet.size.width, sheet.size.height)
            return try XCTUnwrap(sheet.pngData())
        }
        let light = try image(.light)
        let dark = try image(.dark)
        XCTAssertNotEqual(light, dark)
    }

    @MainActor
    func testFlashRequiresTheMovieFrameInsteadOfTheLoader() {
        let sample = HostedLayoutPage(name: "games-flash", path: "/games/play/73002", finalPath: "/games/play/73002")
        let bounds = CGRect(x: 0, y: 0, width: 200, height: 360)
        func frame(_ color: UIColor) -> UIImage {
            UIGraphicsImageRenderer(bounds: bounds).image { renderer in
                color.setFill()
                renderer.fill(bounds)
            }
        }
        XCTAssertFalse(sample.hasPaintedBody(frame(.black)))
        XCTAssertFalse(sample.hasPaintedBody(frame(UIColor(red: 56/255, green: 81/255, blue: 135/255, alpha: 1))))
        XCTAssertTrue(sample.hasPaintedBody(frame(UIColor(red: 32/255, green: 132/255, blue: 160/255, alpha: 1))))
    }

    @MainActor
    func testLeftEdgeCanvasNeedsBodyPixels() {
        let sample = HostedLayoutPage(name: "games-embed-trex", path: "/games/embed/trex", finalPath: "/games/embed/trex")
        let bounds = CGRect(x: 0, y: 0, width: 400, height: 600)
        func frame(leftEdge: Bool) -> UIImage {
            UIGraphicsImageRenderer(bounds: bounds).image { renderer in
                UIColor.white.setFill()
                renderer.fill(bounds)
                UIColor.black.setFill()
                renderer.fill(CGRect(x: 5, y: 8, width: 50, height: 30))
                if leftEdge { renderer.fill(CGRect(x: 5, y: 305, width: 14, height: 22)) }
            }
        }
        XCTAssertFalse(sample.hasPaintedBody(frame(leftEdge: false)))
        XCTAssertTrue(sample.hasPaintedBody(frame(leftEdge: true)))
    }

    @MainActor
    func testLightLabNeedsControlsAndRoomInOneFrame() {
        let page = HostedLayoutPage(name: "tools-light-lab", path: "/tools/light-lab", finalPath: "/tools/light-lab")
        let bounds = CGRect(x: 0, y: 0, width: 360, height: 640)
        func frame(_ controls: Bool, _ room: Bool) -> UIImage {
            UIGraphicsImageRenderer(bounds: bounds).image { renderer in
                UIColor.black.setFill()
                renderer.fill(bounds)
                if controls {
                    UIColor(red: 20/255, green: 28/255, blue: 45/255, alpha: 1).setFill()
                    renderer.fill(CGRect(x: 16, y: 44, width: 140, height: 260))
                }
                if room {
                    UIColor.white.setFill()
                    renderer.fill(CGRect(x: 188, y: 280, width: 88, height: 90))
                }
            }
        }
        XCTAssertFalse(page.hasPaintedBody(frame(true, false)))
        XCTAssertFalse(page.hasPaintedBody(frame(false, true)))
        XCTAssertTrue(page.hasPaintedBody(frame(true, true)))
    }

    @MainActor
    func testKitchenExpiryMovesBelowTheNameOnNarrowCards() {
        let expiry = KitchenWarnInfo(level: "green", text: "剩余8天 · 到期 2027-01-04")
        @MainActor func height(_ width: CGFloat, _ warning: KitchenWarnInfo?) -> CGFloat {
            let heading = KitchenIngredientHeading(name: "燕麦", warning: warning, mobile: true, palette: ThemePalettes.warmDawn)
                .frame(width: width, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
            let host = UIHostingController(rootView: heading)
            return host.sizeThatFits(in: CGSize(width: width, height: 300)).height
        }
        let single = height(360, expiry)
        XCTAssertGreaterThan(single, 10)
        XCTAssertGreaterThan(height(163, expiry), single + 12)
        XCTAssertGreaterThanOrEqual(height(112, expiry), height(163, expiry))
        XCTAssertEqual(height(163, nil), height(360, nil), accuracy: 1)
    }

    @MainActor
    func testNativePagesInBothModes() async throws {
        try await comparePages(hosted: [])
    }

    @MainActor
    func testHostedPagesInBothModes() async throws {
        try XCTSkipUnless(AppConfig.apiBaseURL.absoluteString == HostedLayoutPage.replay + "/api",
                          "只在本机回环模拟器任务中验证网页")
        let pages = try await HostedLayoutPage.manifest()
        try await comparePages(hosted: pages)
    }

    @MainActor
    private func comparePages(hosted: [HostedLayoutPage]) async throws {
        let suite = "ihomy.layout.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let oldLocale = UserDefaults.standard.object(forKey: MobileLocale.storageKey)
        let oldLight = UserDefaults.standard.object(forKey: SettingsLightPrefs.storageKey)
        let oldWallpaper = UserDefaults.standard.object(forKey: wpThemeKey)
        let oldKadaTheme = UserDefaults.standard.object(forKey: "kada.page.crt")
        // 回环测试与 Android、Web 采用相同状态，手机不叠加光照，平板开启。
        var lighting = SettingsLightPrefs()
        lighting.effectsEnabled = UIDevice.current.userInterfaceIdiom == .pad
        lighting.save()
        UserDefaults.standard.set("zh-CN", forKey: MobileLocale.storageKey)
        defer {
            UserDefaults.standard.set(oldLocale, forKey: MobileLocale.storageKey)
            UserDefaults.standard.set(oldLight, forKey: SettingsLightPrefs.storageKey)
            UserDefaults.standard.set(oldWallpaper, forKey: wpThemeKey)
            UserDefaults.standard.set(oldKadaTheme, forKey: "kada.page.crt")
            defaults.removePersistentDomain(forName: suite)
            StubURLProtocol.handler = nil
        }
        let resource = try XCTUnwrap(Bundle(for: NativeLayoutTests.self)
            .url(forResource: "NativeLayoutFixtures", withExtension: "json"))
        let today = ScheduleLogic.todayString()
        var input = try String(contentsOf: resource, encoding: .utf8)
            .replacingOccurrences(of: "__QA_TODAY__", with: today)
            .replacingOccurrences(of: "__QA_MONTH__", with: String(today.prefix(7)))
        for delta in -7...7 {
            input = input.replacingOccurrences(of: "__QA_DAY_\(delta)__", with: ScheduleLogic.addDays(today, delta))
        }
        XCTAssertFalse(input.contains("__QA_"))
        let fixtures = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(input.utf8)) as? [String: Any])
        // 在主线程预先生成不可变的响应，URLProtocol 可以在不同线程处理并发请求。
        var samples = fixtures
        // 未配置模型的测试家庭。会话列表接口返回 Inbox，默认的空数组不能用于这里。
        samples["/ai/workspace/threads"] = [
            "threads": [], "remaining": 0, "provider": "", "imageRemaining": 0, "imageProvider": ""
        ] as [String: Any]
        // 固定测试家庭的午后场景。时间锚定本次运行，避免日期变化后整张日表过期。
        let clock = Date().timeIntervalSince1970 * 1000
        let peak: [String: Any] = ["time": "12:00", "epochMillis": clock - 8_400_000,
                                  "altitude": 30.0, "azimuth": 180.0]
        let current: [String: Any] = ["time": "14:20", "epochMillis": clock - 30_000,
                                     "altitude": 22.8, "azimuth": 212.0]
        samples["/public/sun-info"] = ["date": today, "timezone": "Asia/Shanghai",
                                       "current": current, "timeline": [peak, current]] as [String: Any]
        // 瀑布接口只返回轻量照片，标题和描述可能不存在。
        let albums = try XCTUnwrap(samples["/album/list"] as? [[String: Any]])
        samples["/photo/cascade"] = try albums.map { album -> [String: Any] in
            ["id": try XCTUnwrap(album["id"]), "url": try XCTUnwrap(album["coverPhotoUrl"]),
             "uploaderName": "QA owner", "takenAt": "2026-03-01T10:00:00"]
        }
        // 日历接口按日期展开周期，分类清单只列一次，二者的返回口径不同。
        let taskList = try XCTUnwrap(samples["/schedule/category-events?type=TASK"] as? [String: Any])
        XCTAssertEqual((taskList["days"] as? [String: Any])?.count, 1)
        let loanData = try JSONSerialization.data(withJSONObject: XCTUnwrap(samples["/loan/list"]))
        let loan = try XCTUnwrap(JSONDecoder().decode([LoanView].self, from: loanData).first)
        XCTAssertEqual(loan.ledger?.rows.count, loan.months)
        XCTAssertEqual(loan.ledger?.rows.first?.accountId, 73001)
        XCTAssertEqual(loan.ledger?.summary.totalPrincipal, loan.amount)
        do {
            let key = "/schedule/events"
            var month = try XCTUnwrap(samples[key] as? [String: Any])
            var days = try XCTUnwrap(month["days"] as? [String: [[String: Any]]])
            let reading = try XCTUnwrap(days[today]?.first { $0["repeat"] as? String == "DAILY" })
            let first = String(today.prefix(7)) + "-01"
            for offset in 0..<31 {
                let date = ScheduleLogic.addDays(first, offset)
                guard date.prefix(7) == today.prefix(7) else { break }
                if days[date] == nil {
                    var item = reading
                    item["date"] = date
                    days[date] = [item]
                }
            }
            month["days"] = days
            samples[key] = month
        }
        samples["/store/agreement"] = ["userId": 73001, "accepted": false,
                                        "policy": try XCTUnwrap(fixtures["/public/store/policy"])]
        samples["/accepted-agreement"] = ["userId": 73001, "accepted": true,
                                           "policy": try XCTUnwrap(fixtures["/public/store/policy"])]
        var visitor = try XCTUnwrap(samples["/public/home"] as? [String: Any])
        visitor["modules"] = fixtures["/home/modules"]
        var household = visitor
        household["family"] = fixtures["/family"]
        household["isMember"] = true
        household["isDemo"] = false
        var homeStats = household["stats"] as? [String: Any] ?? [:]
        homeStats["upcomingEvents"] = [
            ["id": 73001, "type": "ANNIVERSARY", "label": "家庭日", "date": "2026-12-29", "days": 2] as [String: Any]
        ]
        household["stats"] = homeStats
        samples["/ops/ai/timeline"] = (0..<24).map {
            ["time_bucket": String(format: "%02d:00", $0), "total": 0, "failed": 0] as [String: Any]
        }
        samples["/visitor-home"] = visitor
        samples["/member-home"] = household

        // 与 test/automation/fixtures/media.py 的测试小图一致，专属 URL 不会访问真实站点。
        let photoFormat = UIGraphicsImageRendererFormat()
        photoFormat.scale = 1
        photoFormat.opaque = true
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: 64, height: 40), format: photoFormat)
        var images = [String: Data]()
        for (name, red, green, blue) in Self.swatches {
            images["/files/automation/\(name).png"] = renderer.pngData { context in
                for y in 0..<5 {
                    for x in 0..<8 {
                        let shift = (x + y).isMultiple(of: 2) ? 0 : 48
                        func channel(_ v: Int) -> CGFloat { CGFloat(min(255, v + shift)) / 255 }
                        UIColor(red: channel(red), green: channel(green), blue: channel(blue), alpha: 1).setFill()
                        context.fill(CGRect(x: CGFloat(x * 8), y: CGFloat(y * 8), width: 8, height: 8))
                    }
                }
            }
        }
        let captcha = UIGraphicsImageRenderer(size: CGSize(width: 100, height: 32), format: photoFormat).pngData { drawing in
            UIColor(white: 0.96, alpha: 1).setFill()
            drawing.fill(CGRect(x: 0, y: 0, width: 100, height: 32))
            ("Q W E R" as NSString).draw(at: CGPoint(x: 9, y: 4), withAttributes: [
                .font: UIFont.monospacedSystemFont(ofSize: 19, weight: .bold), .foregroundColor: UIColor.systemBlue
            ])
        }
        samples["/auth/captcha"] = ["captchaId": "layout", "image": "data:image/png;base64," + captcha.base64EncodedString()]
        // 仅提供固定掩码，禁止测试请求任何条目的明文。
        samples["/vault/list"] = [["id": 73001, "kind": "CREDENTIAL", "name": "QA",
                                    "passwordMasked": "********", "visibility": "PRIVATE", "ownerId": 73001]]
        let photoSamples = images
        let replies = try samples.mapValues { object in
            let bytes = try JSONSerialization.data(withJSONObject: object, options: [.fragmentsAllowed])
            return String(decoding: bytes, as: UTF8.self)
        }
        // 防止用错误响应形状把邀请、房间等入口测成空页面。
        let decoder = JSONDecoder()
        func decode<T: Decodable>(_ path: String, _ type: T.Type) throws -> T {
            let value = try XCTUnwrap(replies[path], path)
            return try decoder.decode(type, from: Data(value.utf8))
        }
        let solar = try decode("/public/sun-info", WeatherSunInfo.self)
        XCTAssertEqual(solar.lightingSlot(at: Date())?.altitude, 22.8)
        XCTAssertEqual(try decode("/vault/list", [VaultItem].self).first?.passwordMasked, "********")
        XCTAssertEqual(try decode("/diary/73004", DiaryItem.self).imagePaths.count, 4)
        XCTAssertFalse(try decode("/member/invite", [InviteCodeItem].self).isEmpty)
        XCTAssertFalse(try decode("/family/apply/list", [FamilyApplyItem].self).isEmpty)
        XCTAssertEqual(try decode("/tree/list", [TreeMemberRow].self).count, 2)
        XCTAssertEqual(try decode("/chat/rooms", [ChatRoomSummary].self).count, 2)
        XCTAssertFalse(try decode("/file/family/list", [StorageFamilyFile].self).isEmpty)
        let plan = try decode("/item/floor-plan", ItemFloorPlanResponse.self)
        XCTAssertEqual(plan.safeRooms.count, 1)
        let policyResponse = try decode("/store/agreement", AgreementResponse.self)
        let policy = try XCTUnwrap(policyResponse.policy)
        let profile = try decode("/store/profile", StoreProfile.self)
        XCTAssertTrue(StoreAccountContent.matchesScope(policy: policy, profile: profile, userID: 73001, familyID: 73001))
        XCTAssertFalse(StoreAccountContent.matchesScope(policy: policy, profile: profile, userID: 73001, familyID: 73002))
        XCTAssertEqual(try decode("/points/rules", [SettingsPointsRule].self).count, 22)
        XCTAssertFalse(try decode("/ai/models", [SettingsAiModel].self).isEmpty)
        XCTAssertFalse(try decode("/ai/features", [SettingsAiFeature].self).isEmpty)
        XCTAssertTrue(try decode("/weather/credentials", [SettingsWeatherCredential].self).contains { $0.status == 1 })
        let library = try decode("/library/list", LibraryPage.self)
        XCTAssertEqual(library.records?.map(\.formatUpper), ["EPUB", "PDF", "TXT", "MOBI"])
        let guide = try decode("/library/73001", LibraryBook.self)
        XCTAssertEqual(guide.fileUrl, "/files/automation/guide.epub")
        let epubURL = try XCTUnwrap(Bundle(for: NativeLayoutTests.self)
            .url(forResource: "home-kitchen", withExtension: "epub"))
        let epub = try Data(contentsOf: epubURL)
        let parsed = try LibraryEpubParser.parse(data: epub)
        XCTAssertEqual(parsed.chapters.count, 3)
        XCTAssertTrue(parsed.chapters.allSatisfy { $0.text.hasPrefix($0.title) && $0.text.count > $0.title.count })
        let cascade = try decode("/photo/cascade", [PhotoItem].self)
        XCTAssertEqual(cascade.count, 4)
        for photo in cascade { XCTAssertNotNil(photoSamples[photo.url]) }
        let albumList = try decode("/album/list", [AlbumSummary].self)
        XCTAssertEqual(albumList.count, 4)
        XCTAssertEqual(AlbumMemory.preferredAlbum(albums: albumList, roots: albumList, saved: nil), 73004)
        for album in albumList {
            let response = try decode("/album/\(album.id)", AlbumDetailResponse.self)
            XCTAssertEqual(response.album.id, album.id)
            XCTAssertEqual(response.photos.count, album.photoCount)
            let photo = try XCTUnwrap(response.photos.first)
            XCTAssertEqual(photo.albumId, album.id)
            XCTAssertEqual(photo.url, album.coverPhotoUrl)
            XCTAssertNotNil(photoSamples[photo.url])
        }
        let sharedAlbum = try decode("/album/shared/d3m0seasons2026v", AlbumDetailResponse.self)
        XCTAssertEqual(sharedAlbum.photos.count, 4)
        for photo in sharedAlbum.photos {
            let url = try XCTUnwrap(AlbumImageResolver.originalURL(photo.url))
            let artwork = try XCTUnwrap(DemoArtwork.image(url), photo.url)
            XCTAssertGreaterThan(artwork.size.width, 0)
            XCTAssertGreaterThan(artwork.size.height, 0)
            let other = try XCTUnwrap(URL(string: "https://external.invalid" + photo.url))
            XCTAssertNil(DemoArtwork.image(other))
        }
        let consent = LayoutAgreementState()
        StubURLProtocol.handler = { request in
            if request.url?.path == "/files/automation/guide.epub" {
                return .init(status: 200, body: epub)
            }
            if request.url?.path == "/files/automation/reading.txt" {
                return .init(status: 200, body: Data("第一章 早餐\n牛奶与燕麦。\n第二章 散步\n公园见。".utf8))
            }
            if let url = request.url, let image = photoSamples[url.path] {
                return .init(status: 200, body: image)
            }
            guard let url = request.url, url.host == "stub.invalid", url.path.hasPrefix("/api/") else {
                throw URLError(.unsupportedURL)
            }
            let data: String
            if url.path == "/api/auth/login" {
                consent.setAccepted(false)
                // 每次登录签发一组新测试令牌。慢速模拟器的两轮布局可跨越一小时。
                let access = makeTestToken(expOffset: 7200)
                let refresh = makeTestToken(expOffset: 7 * 86400)
                data = """
                {"accessToken":"\(access)","refreshToken":"\(refresh)","expiresIn":7200,
                 "user":{"id":73001,"username":"owner","nickname":"QA owner","role":"OWNER","familyId":73001,"bookLevel":"MANAGE"}}
                """
            } else {
                var key = String(url.path.dropFirst(4))
                if key == "/public/sun-info" { consent.recordSun() }
                if key.hasPrefix("/vault/") {
                    guard key == "/vault/list", request.httpMethod == "GET" else {
                        XCTFail("保险箱入口只能读取脱敏列表")
                        throw URLError(.unsupportedURL)
                    }
                    consent.recordList()
                }
                if key.hasPrefix("/album/"), replies[key] == nil {
                    XCTFail("缺少相册测试响应 " + key)
                    throw URLError(.resourceUnavailable)
                }
                if key == "/store/agreement" {
                    if request.httpMethod == "POST" { consent.setAccepted(true) }
                    if consent.isAccepted { key = "/accepted-agreement" }
                }
                if key == "/public/home" {
                    consent.recordHome()
                    key = request.value(forHTTPHeaderField: "Authorization") == nil ? "/visitor-home" : "/member-home"
                }
                if key == "/schedule/category-events",
                   let kind = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "type" })?.value,
                   replies[key + "?type=" + kind] != nil {
                    key += "?type=" + kind
                }
                data = replies[key] ?? "[]"
            }
            return stubJSON("{\"code\":0,\"message\":\"ok\",\"data\":\(data)}")
        }

        let sharedHealth = try await HealthSharedResponse.fetch(token: "qa_layout_share", http: makeStubHTTPClient())
        XCTAssertEqual(sharedHealth.report?.cards?.first?.total, 8200)
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = try XCTUnwrap(scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first)
        let savedWindow = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        let tablet = UIDevice.current.userInterfaceIdiom == .pad
        let device = tablet ? "tablet" : "phone"
        let directory = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("ihomy-layout-check", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let previousIdle = UIApplication.shared.isIdleTimerDisabled
        UIApplication.shared.isIdleTimerDisabled = true
        defer {
            UIApplication.shared.isIdleTimerDisabled = previousIdle
            window.isHidden = true
            window.rootViewController = nil
            savedWindow?.makeKeyAndVisible()
        }

        // 先完成测试窗的激活，避免第一张深链与系统启动时恢复主窗的导航并发。
        window.rootViewController = UIViewController()
        window.makeKeyAndVisible()
        window.layoutIfNeeded()
        CATransaction.flush()
        for _ in 0..<30 where scene.activationState != .foregroundActive || !window.isKeyWindow {
            try await Task.sleep(for: .milliseconds(100))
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
            ("vault", "/vault"),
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
            ("games", "/games"),
            ("tools", "/tools"),
            ("tools-ai-playground", "/tools/ai-playground"),
            ("tools-unit", "/tools/unit"),
            ("tools-world-time", "/tools/world-time"),
            ("tools-almanac", "/tools/almanac"),
            ("tools-markdown", "/tools/markdown"),
            ("loan", "/tools/loan"),
            ("tools-file", "/tools/file"),
            ("tools-color", "/tools/color"),
            ("tools-image", "/tools/image"),
            ("chat", "/chat"),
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
            ("settings-display", "/settings?tab=display"),
            ("wish-shopping", "/wish?shopping=1"),
            ("item-map", "/item?view=map"),
            ("health-detail", "/health?tab=activity&metric=STEPS"),
            ("schedule-task", "/plan?tab=plan&type=TASK"),
            ("schedule-new", "/plan?new=1"),
            ("schedule-record", "/plan?tab=plan&type=RECORD"),
            ("book-new", "/book?new=1"),
            ("book-loan", "/book?tab=loan"),
            ("share", "/share"),
            ("library-reader", "/library?book=73001"),
            ("cinema-item", "/cinema/73001"),
            ("member-tree", "/member?tab=tree"),
            ("schedule-date", "/plan?date=\(today)"),
            ("ops", "/ops"),
            ("album-shared", "/album/shared/d3m0seasons2026v"),
            ("health-shared", "/health/shared/qa_layout_share"),
            ("storage-callback", "/storage/baidu/callback?error=access_denied"),
            ("app", "/app"),
            ("kada", "/kada"),
            ("wallpaper", "/wallpaper"),
            ("bit-pouch", "/bit-pouch"),
            ("bit-pouch-tools", "/bit-pouch/tools"),
            ("bit-pouch-tools-markdown", "/bit-pouch/tools/markdown"),
            ("tools-bit-pouch", "/tools/bit-pouch")
        ]
        XCTAssertEqual(Set(pages.map { $0.0 }).count, pages.count)
        for asset in ["kada-list", "kada-flow", "kada-settings"] {
            let url = try XCTUnwrap(Bundle.main.url(forResource: asset, withExtension: "webp", subdirectory: "kada-media"))
            XCTAssertNotNil(UIImage(contentsOfFile: url.path), asset)
        }
        for mode in [IhomyMode.dawn, .dusk] {
            let theme = ThemeStore(defaults: defaults)
            theme.setTheme(.warm)
            theme.setMode(mode)
            // 独立壁纸页有自己的偏好。固定晨暮，结束时还原，避免自动模式让两轮都使用同一配色。
            let wallpaper = try JSONSerialization.data(withJSONObject: [
                "theme": "warm", "mode": mode.rawValue, "autoMode": false
            ] as [String: Any])
            UserDefaults.standard.set(String(decoding: wallpaper, as: UTF8.self), forKey: wpThemeKey)
            UserDefaults.standard.set(mode == .dawn ? "light" : "dark", forKey: "kada.page.crt")
            let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage(), theme: theme)
            env.session.bootstrap()
            env.layout.update(size: window.bounds.size, idiom: tablet ? .pad : .phone)
            XCTAssertEqual(env.layout.isMobileLayout, !tablet)
            window.overrideUserInterfaceStyle = mode == .dusk ? .dark : .light
            let prefix = "\(device)-\(mode == .dawn ? "dawn" : "dusk")"
            if !hosted.isEmpty {
                _ = try await env.session.login(email: "owner@example.invalid", password: "fixture",
                                                captchaId: "layout", captchaCode: "1234")
                await env.session.accountGate.reload(in: env)
                let version = try XCTUnwrap(env.session.accountGate.policy?.agreement?.version)
                await env.session.accountGate.accept(in: env, checked: true, version: version)
                XCTAssertEqual(env.session.accountGate.phase, .ready)
                XCTAssertFalse(env.api.usesSiteOrigin)
                for page in hosted {
                    let resolved = try XCTUnwrap(WebRouteResolver.route(for: page.path), page.name)
                    // 两个正式入口走下方原生回归。此处另验对应网页，以独立文件名保留两套画面。
                    let route: NativeRoute
                    let name: String
                    if page.path == "/games" || page.path == "/tools/ai-playground" {
                        XCTAssertEqual(resolved, page.path == "/games" ? .games : .tool("ai-playground"))
                        route = .web(path: page.path, title: resolved.title)
                        name = prefix + "-" + page.name + "-web-preview"
                    } else {
                        route = resolved
                        name = prefix + "-" + page.name
                    }
                    if tablet { env.router.desktopPath = [route] } else { env.router.mobilePath = [route] }
                    try await render(NativeMemberShell(), env: env, in: window, to: directory,
                                     name: name, hosted: page)
                    let expected: [NativeRoute] = page.name == "tools-light-lab" ? [] : [route]
                    XCTAssertEqual(tablet ? env.router.desktopPath : env.router.mobilePath, expected, name)
                }
                // 独立导入页只暴露给健康设置的 sheet，不进入全站普通导航。
                let importer = HostedLayoutPage(name: "health-import", path: HealthImportPage.path,
                                                 finalPath: HealthImportPage.path)
                try await render(NavigationStack {
                    WebModuleView(path: importer.path, title: "导入健康数据")
                }, env: env, in: window, to: directory, name: prefix + "-" + importer.name, hosted: importer)
                continue
            }
            // 登录页会消费并清空查询参数。每个未登录深链独立开一个会话，防止前一张图的控制器抢先消费。
            for (name, query) in [("login", [String: String]()), ("register", ["register": "1"]),
                                  ("join", ["invite": "ABC234"]), ("privacy", ["privacy": "1"])] {
                let visitorEnv = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage(), theme: theme)
                visitorEnv.session.bootstrap()
                visitorEnv.layout.update(size: window.bounds.size, idiom: tablet ? .pad : .phone)
                visitorEnv.router.pendingLoginQuery = query
                try await render(LoginView(), env: visitorEnv, in: window, to: directory, name: "\(prefix)-\(name)")
                XCTAssertTrue(visitorEnv.router.pendingLoginQuery.isEmpty, name)
            }
            try await render(ResetPasswordView(), env: env, in: window, to: directory, name: prefix + "-forgot")
            try await render(ResetPasswordView(token: "qa-ui-test"), env: env, in: window, to: directory, name: prefix + "-reset")
            _ = try await env.session.login(email: "owner@example.invalid", password: "fixture",
                                            captchaId: "layout", captchaCode: "1234")
            XCTAssertTrue(env.session.isLoggedIn)
            await env.session.accountGate.reload(in: env)
            XCTAssertEqual(env.session.accountGate.phase, .review)
            try await render(AccountBoundaryView(), env: env, in: window, to: directory, name: prefix + "-agreement")
            // 只在 stub.invalid 这份内存响应上验证确认后的已登录外壳。
            let version = try XCTUnwrap(env.session.accountGate.policy?.agreement?.version)
            await env.session.accountGate.accept(in: env, checked: true, version: version)
            XCTAssertEqual(env.session.accountGate.phase, .ready)
            XCTAssertFalse(env.api.usesSiteOrigin)
            XCTAssertTrue(consent.isAccepted)
            // 与 RootView 一样挂载全局光影。仅在该测试家庭跳过早安，离开时还原。
            let dayKey = "ihomy:morning:last:\(env.session.familyScopeKey)"
            // 两种明暗模式从同一默认相册进入。详情页会记录最近访问，结束后恢复。
            let albumUser = env.session.user
            let lastAlbum = AlbumMemory.readActive(user: albumUser)
            AlbumMemory.writeActive(nil, user: albumUser)
            defer { AlbumMemory.writeActive(lastAlbum, user: albumUser) }
            let lastDay = UserDefaults.standard.object(forKey: dayKey)
            SettingsLocalStore.setString(IhomyFormat.todayISO(), key: dayKey)
            defer { UserDefaults.standard.set(lastDay, forKey: dayKey) }
            try await render(NativeMemberShell().modifier(AutomaticDisplayModifier()),
                             env: env, in: window, to: directory, name: prefix + "-home")
            // 通过真实路由解析和手机/平板外壳验证导航、底栏、安全区，避免单独渲染子视图漏掉这些差异。
            for (name, path) in pages {
                let before = consent.vaultReads
                if name == "vault" && VaultBiometric.isLockEnabled {
                    XCTFail("保险箱布局仅在空白模拟器上验证，保留已有的生物识别设置")
                    continue
                }
                let route = try XCTUnwrap(WebRouteResolver.route(for: path), path)
                if case .web = route { XCTFail("原生入口退回网页 " + path); continue }
                if path == "/games" { XCTAssertEqual(route, .games) }
                if path == "/tools/ai-playground" { XCTAssertEqual(route, .tool("ai-playground")) }
                env.router.pendingBaiduCallbackURL = route == .baiduCallback ? URL(string: "https://stub.invalid" + path) : nil
                if tablet { env.router.desktopPath = [route] } else { env.router.mobilePath = [route] }
                let sunBefore = consent.sunReads
                let homeBefore = consent.homeReads
                try await render(NativeMemberShell().modifier(AutomaticDisplayModifier()),
                                 env: env, in: window, to: directory, name: "\(prefix)-\(name)")
                if name == "tools-color" || name == "tools-unit" {
                    // iPad 导航栈的暖居首页加载天气时也请求日表。只计算光影层额外发出的请求。
                    let weatherReads = tablet ? consent.homeReads - homeBefore : 0
                    let lightReads = consent.sunReads - sunBefore - weatherReads
                    XCTAssertEqual(lightReads, tablet && name == "tools-unit" ? 1 : 0, name)
                    XCTAssertEqual(NativeLighting.visible(on: route.mobileWebPath), name == "tools-unit", path)
                }
                let actual = tablet ? env.router.desktopPath : env.router.mobilePath
                XCTAssertEqual(actual, [route], "\(prefix)-\(name) \(path)")
                if name == "vault" {
                    guard actual == [.vault], consent.vaultReads > before else {
                        XCTFail("保险箱未进入或未请求脱敏列表")
                        continue
                    }
                    let file = directory.appendingPathComponent(prefix + "-vault.json")
                    try Data(#"{"protected":true,"checked":true}"#.utf8).write(to: file, options: .atomic)
                }
            }

            // 跟做是菜谱详情打开的全屏界面，不经过路由。仅展示入口，不申请真实语音权限。
            let oats = KitchenRecipeIngredient(name: "燕麦", quantity: "30", unit: "克")
            let milk = KitchenRecipeIngredient(name: "牛奶", quantity: "200", unit: "毫升")
            let guide = KitchenRecipeFollow(
                recipeId: 1, scope: "layout-\(prefix)", name: "牛奶燕麦粥",
                steps: [
                    .init(content: "倒入牛奶和燕麦，小火加热，轻轻搅拌。", heat: "LOW", timer_seconds: 90, ingredients: [milk, oats]),
                    .init(content: "关火后盛入碗中。")
                ],
                ingredients: [milk, oats], equipment: [.init(name: "奶锅")], start: .init(index: 0),
                onSave: { _ in }
            )
            try await render(guide, env: env, in: window, to: directory, name: prefix + "-recipe-follow")
        }
    }

    @MainActor
    private func hasVisibleLoader(_ view: UIView, in window: UIWindow) -> Bool {
        guard !view.isHidden, view.alpha > 0.01 else { return false }
        if let spinner = view as? UIActivityIndicatorView, spinner.isAnimating,
           window.bounds.intersects(spinner.convert(spinner.bounds, to: window)) { return true }
        return view.subviews.contains { hasVisibleLoader($0, in: window) }
    }

    @MainActor
    private func checkHealthReportEnd(in window: UIWindow) async throws {
        // 从屏幕中央向上找，避开导航栈中的旧页面和页内横向标签。
        let center = CGPoint(x: window.bounds.midX, y: window.bounds.midY)
        var view = window.hitTest(center, with: nil)
        while let current = view {
            if let scroll = current as? UIScrollView, scroll.contentSize.height > scroll.bounds.height {
                let barTop = window.safeAreaLayoutGuide.layoutFrame.maxY - MobileChromeMetrics.tabBarHeight
                let bottom = scroll.contentSize.height + scroll.adjustedContentInset.bottom - scroll.bounds.height
                scroll.setContentOffset(CGPoint(x: scroll.contentOffset.x, y: bottom), animated: false)
                try await Task.sleep(for: .milliseconds(150))
                window.layoutIfNeeded()

                let viewport = scroll.convert(scroll.bounds, to: window)
                let end = scroll.convert(CGPoint(x: 0, y: scroll.contentSize.height), to: window)
                XCTAssertEqual(viewport.maxY, barTop, accuracy: 1, "健康页滚动区域应止于底栏上沿")
                XCTAssertLessThanOrEqual(end.y, barTop + 1, "滚到底后异常提醒卡和页尾应完整可见")
                return
            }
            view = current.superview
        }
        XCTFail("未找到可滚动的健康报表")
    }

    @MainActor
    private func render<Content: View>(_ content: Content, env: AppEnvironment, in window: UIWindow,
                                       to folder: URL, name: String, hosted: HostedLayoutPage? = nil) async throws {
        // 仅记录固定的页面代号，便于区分进程中断与页面本身的失败。
        print("Layout begin", name)
        var appeared = false
        let host = UIHostingController(rootView: content.environment(env).tint(env.theme.palette.brand)
            .environment(\.locale, Locale(identifier: "zh_CN"))
            .environment(\.scenePhase, .active)
            .preferredColorScheme(env.theme.preferredColorScheme)
            .onAppear { appeared = true })
        window.rootViewController = host
        window.makeKeyAndVisible()
        // 模拟器的第一次布局有时比固定延时更久。先触发视图生命周期，再等待数据和动画。
        host.loadViewIfNeeded()
        window.layoutIfNeeded()
        host.view.layoutIfNeeded()
        CATransaction.flush()
        for _ in 0..<24 where !appeared {
            try await Task.sleep(for: .milliseconds(150))
        }
        XCTAssertTrue(appeared, name)
        try await Task.sleep(for: .milliseconds(900))
        if let hosted {
            try await hosted.waitForContent(in: window, dark: env.theme.mode == .dusk, label: name)
        }
        var settled = 0
        for _ in 0..<26 {
            try await Task.sleep(for: .milliseconds(220))
            host.view.layoutIfNeeded()
            window.layoutIfNeeded()
            CATransaction.flush()
            settled = hasVisibleLoader(window, in: window) ? 0 : settled + 1
            if settled >= 3 { break }
        }
        XCTAssertGreaterThanOrEqual(settled, 3, "仍在加载 " + name)
        XCTAssertGreaterThan(host.view.bounds.width, 300, name)
        XCTAssertGreaterThan(host.view.bounds.height, 500, name)
        XCTAssertEqual(window.overrideUserInterfaceStyle, env.theme.mode == .dusk ? .dark : .light, name)
        // 受保护页面在创建截图器前结束，连内存中的截图都不生成。
        if name.hasSuffix("-vault") {
            let ready = appeared && settled >= 3 && host.view.bounds.width > 300 && host.view.bounds.height > 500 &&
                window.overrideUserInterfaceStyle == (env.theme.mode == .dusk ? .dark : .light)
            host.dismiss(animated: false)
            window.rootViewController = nil
            await Task.yield()
            _ = try XCTUnwrap(ready ? true : nil, "保险箱布局未就绪")
            return
        }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(bounds: window.bounds, format: format)
        @MainActor func snapshot() -> UIImage {
            renderer.image { _ in
                XCTAssertTrue(window.drawHierarchy(in: window.bounds, afterScreenUpdates: true), name)
            }
        }
        var image = snapshot()
        if let hosted {
            for _ in 0..<(hosted.name == "tools-light-lab" ? 45 : 12) {
                if hosted.hasPaintedBody(image) { break }
                try await Task.sleep(for: .milliseconds(350))
                window.layoutIfNeeded()
                CATransaction.flush()
                image = snapshot()
            }
            XCTAssertTrue(hosted.hasPaintedBody(image), "页面主体仍为空白 " + name)
        }
        if name.hasPrefix("tablet-") && name.hasSuffix("-tools-unit") {
            let dark = env.theme.mode == .dusk
            for _ in 0..<12 {
                if hasAfternoonWindow(image, dark: dark) { break }
                try await Task.sleep(for: .milliseconds(260))
                window.layoutIfNeeded()
                CATransaction.flush()
                image = snapshot()
            }
            XCTAssertTrue(hasAfternoonWindow(image, dark: dark), "午后窗光没有投到侧栏 " + name)
        }
        let albumPanel = name.hasPrefix("tablet-") && name.hasSuffix("-album")
        if albumPanel || name.hasSuffix("-cascade") || name.hasSuffix("-album-view") {
            for _ in 0..<18 {
                if hasTestPhoto(image, inAlbumPanel: albumPanel) { break }
                try await Task.sleep(for: .milliseconds(260))
                window.layoutIfNeeded()
                CATransaction.flush()
                image = snapshot()
            }
            XCTAssertTrue(hasTestPhoto(image, inAlbumPanel: albumPanel), "照片未绘制 " + name)
        }
        try autoreleasepool {
            let bytes = try XCTUnwrap(image.pngData())
            try bytes.write(to: folder.appendingPathComponent(name + ".png"), options: .atomic)
        }
        if name == "phone-\(env.theme.mode.rawValue)-health" {
            try await checkHealthReportEnd(in: window)
            add(XCTAttachment(image: snapshot()))
        }
        if let hosted, hosted.name == "tools-light-lab" {
            let mobile = env.layout.isMobileLayout
            XCTAssertEqual((mobile ? env.router.mobilePath : env.router.desktopPath).count, 1, name)
            try await hosted.pressLightLabBack(in: window)
            for _ in 0..<50 {
                if (mobile ? env.router.mobilePath : env.router.desktopPath).isEmpty { break }
                try await Task.sleep(for: .milliseconds(200))
            }
        }
        host.dismiss(animated: false)
        window.rootViewController = nil
        await Task.yield()
    }
}
