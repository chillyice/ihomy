import SwiftUI
import UIKit

/// 站点自带的公开 SVG 由 Xcode 编译为矢量资源。外站同名 URL 与用户上传文件仍走原有图片管道。
enum DemoArtwork {
    static func image(_ url: URL) -> UIImage? {
        guard AppConfig.isSameOrigin(url),
              url.path.range(of: #"^/demo/[a-z0-9-]+\.svg$"#, options: .regularExpression) != nil else { return nil }
        return UIImage(named: "Demo-" + url.deletingPathExtension().lastPathComponent)
    }
}

/// 带登录令牌的站内图片(数据库存 `/files/...`,后端认 Bearer 或 Cookie)。
/// 缩略图在图片路径后追加 `thumb=1`(相册列表统一走该口径),结果进内存缓存。
struct RemoteImage: View {
    @Environment(AppEnvironment.self) private var env
    let path: String
    var contentMode: ContentMode = .fill
    var thumbnail: Bool = true

    @State private var image: UIImage?
    @State private var failed = false

    private static let cache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 240
        cache.totalCostLimit = 80 * 1024 * 1024
        return cache
    }()

    private var cacheKey: String {
        "\(env.session.familyScopeKey):\(env.session.sessionGeneration):\(thumbnail):\(path)"
    }

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else if failed {
                ZStack {
                    env.theme.palette.backgroundSecondary
                    Image(systemName: "photo")
                        .font(.title3)
                        .foregroundStyle(env.theme.palette.textTertiary)
                }
            } else {
                ZStack {
                    env.theme.palette.backgroundSecondary
                    ProgressView()
                        .tint(env.theme.palette.brand)
                }
            }
        }
        .task(id: cacheKey) { await load() }
    }

    @MainActor
    private func load() async {
        let expected = cacheKey
        image = nil
        failed = false
        if let cached = Self.cache.object(forKey: expected as NSString) {
            image = cached
            failed = false
            return
        }
        guard let base = AppConfig.fileURL(path) else {
            failed = true
            return
        }
        if let example = DemoArtwork.image(base) {
            image = example
            return
        }
        var target = base
        if thumbnail,
           var components = URLComponents(url: base, resolvingAgainstBaseURL: false) {
            var items = components.queryItems ?? []
            if !items.contains(where: { $0.name == "thumb" }) {
                items.append(URLQueryItem(name: "thumb", value: "1"))
                components.queryItems = items
                if let updated = components.url { target = updated }
            }
        }
        do {
            // 外部图片(如每日一图 Bing)不带站内 Bearer,避免令牌外泄;
            // 未登录的游客页(公开家庭封面等)也走公开通道,避免被要求登录。
            let isExternal = !AppConfig.isSameOrigin(target)
            let data: Data
            if isExternal || !env.session.isLoggedIn {
                data = try await env.http.rawData(target)
            } else {
                data = try await env.api.rawFileData(url: target)
            }
            guard !Task.isCancelled, expected == cacheKey else { return }
            if let decoded = UIImage(data: data) {
                let cost = decoded.cgImage.map { $0.height * $0.bytesPerRow } ?? data.count
                Self.cache.setObject(decoded, forKey: expected as NSString, cost: cost)
                image = decoded
                failed = false
            } else {
                failed = true
            }
        } catch is CancellationError {
            // 视图离开取消加载,保留占位态
        } catch {
            if !Task.isCancelled && expected == cacheKey { failed = true }
        }
    }
}
