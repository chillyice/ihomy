import SwiftUI
import Observation

// MARK: - 天气 → AI 生图背景(对应 Web composables/useWeatherBg.js + utils/weatherBackground.js)

@MainActor
@Observable
final class WeatherBackgroundStore {
    private var scope = ""
    private var generation = -1
    private var cacheKey: String { Self.cacheKey(scope: scope) }

    nonisolated static func cacheKey(scope: String, origin: URL = AppConfig.serverOrigin) -> String {
        "ihomy:weather-bg:v2:\(origin.absoluteString):\(scope)"
    }
    private let cacheMax = 12
    private let cacheMaxAge: TimeInterval = 30 * 86_400
    private let fallbackMaxAge: TimeInterval = 12 * 3_600
    private let albumName = WeatherAiStyles.albumName

    var imageURL: String = ""
    var generating = false
    var errorText: String?
    private var aiStatusChecked = false
    private var aiAvailable = false
    private var latestLoad = 0
    private var lastAlbumFetchedAt: TimeInterval = 0
    private var lastAlbumCover: String = ""
    private var pendingKey = ""

    // MARK: 配置

    func config() -> WeatherBgConfig { WeatherArtworkBuilder.loadConfig() }

    func save(config: WeatherBgConfig) {
        WeatherArtworkBuilder.saveConfig(config)
    }

    // MARK: 本机缓存

    private func readCache() -> [String: WeatherBgCacheEntry] {
        guard let data = UserDefaults.standard.data(forKey: cacheKey),
              let map = try? JSONDecoder().decode([String: WeatherBgCacheEntry].self, from: data) else { return [:] }
        return map
    }

    private func writeCache(_ map: [String: WeatherBgCacheEntry]) {
        if let data = try? JSONEncoder().encode(map) {
            UserDefaults.standard.set(data, forKey: cacheKey)
        }
    }

    private func persist(_ key: String, url: String) {
        guard !url.isEmpty, !url.lowercased().hasPrefix("data:") else { return }
        let now = Date().timeIntervalSince1970
        var map = readCache()
        map[key] = WeatherBgCacheEntry(url: url, ts: now)
        let kept = map.filter { now - $0.value.ts < cacheMaxAge }
            .sorted { $0.value.ts > $1.value.ts }
            .prefix(cacheMax)
        writeCache(Dictionary(uniqueKeysWithValues: kept.map { ($0.key, $0.value) }))
    }

    private func latestEntry(city: String) -> WeatherBgCacheEntry? {
        let map = readCache()
        let same = map.filter { !city.isEmpty && $0.key.hasPrefix(city + "|") }.max { $0.value.ts < $1.value.ts }
        let any = map.values.max { $0.ts < $1.ts }
        return same?.value ?? any
    }

    private func isFresh(_ entry: WeatherBgCacheEntry?) -> Bool {
        guard let entry else { return false }
        return Date().timeIntervalSince1970 - entry.ts < fallbackMaxAge
    }

    // MARK: 家庭「AI 生图」相册兜底

    private func current(_ env: AppEnvironment, _ seq: Int) -> Bool {
        !Task.isCancelled && seq == latestLoad && env.session.familyScopeKey == scope
            && env.session.sessionGeneration == generation
    }

    private func bind(_ env: AppEnvironment) {
        guard scope != env.session.familyScopeKey || generation != env.session.sessionGeneration else { return }
        scope = env.session.familyScopeKey
        generation = env.session.sessionGeneration
        latestLoad += 1
        pendingKey = ""
        imageURL = ""
        errorText = nil
        generating = false
        aiStatusChecked = false
        aiAvailable = false
        lastAlbumFetchedAt = 0
        lastAlbumCover = ""
    }

    private func albumLatest(env: AppEnvironment, seq: Int) async -> String {
        let now = Date().timeIntervalSince1970
        if now - lastAlbumFetchedAt < 300, !lastAlbumCover.isEmpty { return lastAlbumCover }
        guard let albums: [WeatherAlbumItem] = try? await env.api.get("/album/list"),
              current(env, seq) else { return "" }
        lastAlbumFetchedAt = now
        lastAlbumCover = albums.first(where: { $0.name == albumName })?.cover ?? ""
        return lastAlbumCover
    }

    private func ensureAlbum(env: AppEnvironment, seq: Int) async -> Int64? {
        // 列表查询失败时不盲目重复创建相册。
        guard let albums: [WeatherAlbumItem] = try? await env.api.get("/album/list"),
              current(env, seq) else { return nil }
        if let found = albums.first(where: { $0.name == albumName }) { return found.id }
        let created: WeatherAlbumCreated? = try? await env.api.post(
            "/album", body: WeatherAlbumCreateRequest(name: albumName, type: "private")
        )
        return created?.id
    }

    // MARK: 加载

    func load(env: AppEnvironment, detail: WeatherDetail?, force: Bool = false) async {
        guard !Task.isCancelled else { return }
        bind(env)
        let cfg = config()
        let artwork = detail.map { WeatherArtworkBuilder.makeArtwork(detail: $0, config: cfg) }
        // 同一请求仍在运行时不要推进序号，否则原请求完成后无法复位「生成中」。
        if cfg.enabled, generating, pendingKey == artwork?.key { return }
        latestLoad += 1
        let seq = latestLoad
        generating = false
        pendingKey = ""
        errorText = nil
        guard cfg.enabled else { imageURL = ""; return }
        if let artwork, !force, let hit = readCache()[artwork.key], !hit.url.isEmpty,
           Date().timeIntervalSince1970 - hit.ts < TimeInterval(cfg.refreshDays * 86_400) {
            imageURL = hit.url
            return
        }
        if let artwork, env.session.isLoggedIn {
            pendingKey = artwork.key
            generating = true
        }
        defer {
            if seq == latestLoad {
                generating = false
                pendingKey = ""
            }
        }
        if imageURL.isEmpty, !force {
            let entry = latestEntry(city: detail?.now?.city ?? "")
            imageURL = entry?.url ?? ""
            if !isFresh(entry), env.session.isLoggedIn {
                let cover = await albumLatest(env: env, seq: seq)
                guard current(env, seq) else { return }
                if !cover.isEmpty { imageURL = cover }
            }
        }
        guard let detail, let artwork, env.session.isLoggedIn, current(env, seq) else { return }
        if force { aiStatusChecked = false }
        do {
            let url = try await generate(env: env, seq: seq, detail: detail, config: cfg, artwork: artwork)
            guard current(env, seq) else { return }
            if let url { imageURL = url }
            else if force { errorText = "AI 生图暂不可用，请先在设置中配置家庭图片模型" }
        } catch {
            if current(env, seq) { errorText = apiMessage(error) }
        }
    }

    private func generate(env: AppEnvironment, seq: Int, detail: WeatherDetail, config cfg: WeatherBgConfig, artwork: WeatherArtwork) async throws -> String? {
        if !aiStatusChecked {
            let status: WeatherAiStatus? = try? await env.api.get("/ai/status")
            guard current(env, seq) else { return nil }
            aiAvailable = status?.weatherImage?.available ?? false
            aiStatusChecked = aiAvailable
        }
        guard aiAvailable else { return nil }
        let request = WeatherAiImageRequest(prompt: artwork.prompt, size: cfg.size, watermark: cfg.watermark)
        let images = try await WeatherAiClient.generateImage(env: env, request: request)
        guard current(env, seq), let first = images.first else { return nil }
        var url = first.url ?? ""
        if url.isEmpty, let b64 = first.b64Json, !b64.isEmpty {
            url = "data:image/png;base64," + b64
        }
        guard !url.isEmpty else { return nil }
        // 冷却命中:服务端回的是家里最新一张(带 cached),直接展示,不入册、不写本机缓存
        if first.cached == true { return url }
        remember(artwork: artwork)
        if let albumId = await ensureAlbum(env: env, seq: seq) {
            guard current(env, seq) else { return nil }
            let city = detail.now?.city ?? "未知城市"
            let date = IhomyDate.string(Date())
            let hour = Calendar.current.component(.hour, from: Date())
            let minute = Calendar.current.component(.minute, from: Date())
            let name = String(format: "%@-%@-%@-%02d:%02d", city, date, hour < 12 ? "上午" : "下午", hour, minute)
            let description = [detail.now?.city, detail.now?.text, cfg.sceneTheme == "custom" ? cfg.scene : ""]
                .compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
            let desc = String(description.prefix(255))
            if let saved: [WeatherSavedPhoto] = try? await env.api.post(
                "/album/\(albumId)/photos/from-url",
                body: WeatherSavePhotoRequest(url: url, name: name, description: desc)
            ), let final = saved.first?.url, !final.isEmpty {
                url = final
            }
        }
        guard current(env, seq) else { return nil }
        persist(artwork.key, url: url)
        return url
    }

    private func remember(artwork: WeatherArtwork) {
        if let autoTheme = artwork.autoTheme {
            UserDefaults.standard.set(autoTheme, forKey: "ihomy:weather-bg:last-auto-scene")
        }
        if let framing = artwork.framing {
            UserDefaults.standard.set(framing, forKey: "ihomy:weather-bg:framing:v1")
        }
    }
}

// MARK: - AI 生图请求(Web 端超时为 180s,默认 20s 会过早中断生图)

private enum WeatherAiClient {
    @MainActor
    static func generateImage(env: AppEnvironment, request: WeatherAiImageRequest) async throws -> [WeatherAiImageItem] {
        let scope = env.session.familyScopeKey
        let generation = env.session.sessionGeneration
        func checkScope() throws {
            guard !Task.isCancelled, env.session.isLoggedIn, scope == env.session.familyScopeKey,
                  generation == env.session.sessionGeneration else { throw CancellationError() }
        }
        guard let token = await env.session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            try checkScope()
            return try await send(env: env, request: request, token: token)
        } catch let error as APIError where error.isUnauthorized {
            try checkScope()
            guard let renewed = await env.session.refreshAfterUnauthorized(sentToken: token) else { throw error }
            try checkScope()
            return try await send(env: env, request: request, token: renewed)
        }
    }

    private static func send(env: AppEnvironment, request: WeatherAiImageRequest, token: String) async throws -> [WeatherAiImageItem] {
        guard var components = URLComponents(
            url: AppConfig.apiBaseURL.appendingPathComponent("ai/image"),
            resolvingAgainstBaseURL: false
        ) else { throw APIError.invalidURL }
        components.queryItems = [URLQueryItem(name: "featureCode", value: WeatherAiStyles.featureCode)]
        guard let url = components.url else { throw APIError.invalidURL }

        var urlRequest = URLRequest(url: url)
        urlRequest.httpMethod = "POST"
        urlRequest.timeoutInterval = 180
        urlRequest.setValue("application/json", forHTTPHeaderField: "Content-Type")
        urlRequest.setValue("application/json", forHTTPHeaderField: "Accept")
        urlRequest.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        urlRequest.httpBody = try JSONEncoder().encode(request)

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await env.http.urlSession.data(for: urlRequest)
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }

        if let envelope = try? JSONDecoder().decode(APIEnvelope<[WeatherAiImageItem]>.self, from: data) {
            if envelope.code != 0 {
                let message = (envelope.message?.isEmpty == false) ? envelope.message! : "请求失败(\(envelope.code))"
                throw APIError.business(code: envelope.code, message: message)
            }
            if (200..<300).contains(http.statusCode) {
                return envelope.data ?? []
            }
        }
        if http.statusCode == 401 {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        throw APIError.http(status: http.statusCode, message: nil)
    }
}

// MARK: - 背景图加载(兼容外链 / 站内 /files / data: 内联图)

struct WeatherBgImageView: View {
    @Environment(AppEnvironment.self) private var env
    let urlString: String
    var contentMode: ContentMode = .fill

    @State private var image: UIImage?
    @State private var failed = false

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else {
                Rectangle().fill(Color.clear)
            }
        }
        .task(id: [env.session.familyScopeKey, urlString]) { await load() }
    }

    @MainActor
    private func load() async {
        image = nil
        failed = false
        let scope = env.session.familyScopeKey
        let text = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        if text.lowercased().hasPrefix("data:"), let comma = text.firstIndex(of: ",") {
            let b64 = String(text[text.index(after: comma)...])
            if let data = Data(base64Encoded: b64), let decoded = UIImage(data: data) {
                image = decoded
            } else {
                failed = true
            }
            return
        }
        let url: URL?
        if let absolute = URL(string: text), absolute.scheme?.hasPrefix("http") == true {
            url = absolute
        } else {
            url = AppConfig.fileURL(text) ?? URL(string: text, relativeTo: AppConfig.serverOrigin)
        }
        guard let target = url?.absoluteURL,
              AppConfig.isSameOrigin(target) || (target.scheme?.lowercased() == "https" && target.user == nil && target.password == nil) else {
            failed = true
            return
        }
        do {
            let data: Data
            if AppConfig.isSameOrigin(target), env.session.isLoggedIn {
                data = try await env.api.rawFileData(url: target)
            } else {
                data = try await env.http.rawData(target)
            }
            guard !Task.isCancelled, env.session.familyScopeKey == scope else { return }
            if let decoded = UIImage(data: data) { image = decoded } else { failed = true }
        } catch is CancellationError {
        } catch {
            failed = true
        }
    }
}
