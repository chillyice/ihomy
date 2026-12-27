import SwiftUI

/// 在当前设备显示已安装的 iOS 版本，按需展开安卓安装说明和分享链接。
/// 版本与安装包地址来自公开接口 `/public/app/latest`,下载走计数接口 `/public/product/download`。
struct AppDownloadView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var info: ToolsAppLatest?
    @State private var sizeBytes: Int64 = 0
    @State private var showAndroid = false
    @State private var loading = false
    @State private var didLoad = false
    @State private var loadFailed = false
    @State private var recorded = false
    @State private var retry = 0

    private var version: String { info?.version ?? "" }
    private var notes: String { info?.notes ?? "" }
    private var apkName: String {
        guard let url = info?.url else { return "" }
        return url.split(separator: "/").last.map(String.init) ?? ""
    }
    private var downloadURL: URL? {
        guard !apkName.isEmpty else { return nil }
        return AppConfig.productDownloadURL(page: "app", file: apkName)
    }
    private var sizeText: String {
        guard sizeBytes > 0 else { return "" }
        return String(format: "%.1f MB", Double(sizeBytes) / 1024 / 1024)
    }

    private let installSteps = [
        "将下载链接发到安卓设备，在那台设备上下载安装包（APK）。",
        "下载完成后打开，如果系统提示「未知来源」，允许这一次安装。",
        "装好打开应用，用家里的账号登录。",
        "第一次进入时允许通知，提醒才能到点响起。"
    ]
    private let permissions = [
        "通知：允许 ihomy 发通知。",
        "闹钟和提醒：允许精确闹钟，到点才不会被系统往后挪。",
        "电池：把 ihomy 设为「不限制」，别让系统把它休眠。",
        "自启动：在手机管家这类应用里允许 ihomy 自启动（部分品牌需要）。"
    ]
    private let faqs: [(String, String)] = [
        ("为什么不从应用商店装？", "目前是安装包直接分发，没有上架应用商店。安装包只从本页下载，别用来路不明的包。"),
        ("提醒没响怎么办？", "先确认通知和精确闹钟都允许了，再把电池设为不限制；还是不响，就打开一次应用，让它重新排一遍提醒。"),
        ("换手机要重新登录吗？", "要。登录状态只保存在当前这台手机上，换机后重新登录就行。"),
        ("以后怎么更新？", "应用启动时会检查新版本并提示，直接覆盖安装即可，内容都保存在服务器上。")
    ]

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                toolbar(palette: palette)
                installedCard(palette: palette)
                androidToggle(palette: palette)
                    .task(id: retry) {
                        if retry > 0 { await loadAndroid() }
                    }
                if showAndroid {
                    androidCards(palette: palette)
                }
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.vertical, 14)
            .frame(maxWidth: 1220, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .background { pageBackground(palette) }
        .navigationTitle("获取 App")
        .navigationBarTitleDisplayMode(.inline)
        .task { await recordVisit() }
    }

    private func installedCard(palette: ThemePalette) -> some View {
        sectionCard(title: "已安装 ihomy", palette: palette) {
            Text("iOS 版 · \(AppConfig.appVersion) · 构建号 \(AppConfig.buildNumber)")
                .font(.system(size: 13.5))
                .foregroundStyle(palette.textSecondary)
                .accessibilityIdentifier("app.installed")
            if let url = AppConfig.webURL("/app") {
                Text("将安装指南发给家人，他们可以在自己的设备上查看。")
                    .font(.system(size: 13.5))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                ShareLink(item: url) {
                    Label("分享安装指南", systemImage: "square.and.arrow.up")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.brandText)
                        .padding(.horizontal, 18)
                        .frame(minHeight: 44)
                        .background(palette.brand, in: RoundedRectangle(cornerRadius: palette.isWarm ? 8 : 10))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func androidToggle(palette: ThemePalette) -> some View {
        Button {
            showAndroid.toggle()
            if showAndroid && retry == 0 { retry = 1 }
        } label: {
            HStack(spacing: 10) {
                Image(systemName: showAndroid ? "chevron.down" : "chevron.right")
                    .font(.system(size: 12, weight: .medium))
                Text("获取安卓版安装包")
                    .font(.system(size: 14))
                Spacer(minLength: 0)
            }
            .foregroundStyle(palette.text)
            .padding(.horizontal, env.layout.isMobileLayout ? 16 : 20)
            .frame(minHeight: 48)
            .background(cardBackground(palette))
            .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(showAndroid ? "已展开" : "已收起")
        .accessibilityIdentifier("app.android")
    }

    private func androidCards(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            heroCard(palette: palette)
            sectionCard(title: "怎么装", palette: palette) {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(installSteps.enumerated()), id: \.offset) { index, step in
                        HStack(alignment: .top, spacing: 6) {
                            Text("\(index + 1).")
                                .font(.system(size: 13.5))
                                .foregroundStyle(palette.textSecondary)
                            Text(step)
                                .font(.system(size: 13.5))
                                .lineSpacing(5)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
            }
            sectionCard(title: "让提醒准时响", palette: palette) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("各品牌手机对后台的限制不一样，下面几项建议都打开，否则提醒可能晚到或者不响。")
                        .font(.system(size: 13.5))
                        .lineSpacing(6)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    bulletList(permissions, palette: palette)
                }
            }
            sectionCard(title: "桌面卡片", palette: palette) {
                Text("长按桌面空白处进入「小部件」，找到 ihomy，可以添加三张卡片：今日概览、今日提醒、纪念日倒计时。卡片会跟着家里的数据自己更新。")
                    .font(.system(size: 13.5))
                    .lineSpacing(6)
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            sectionCard(title: "常见问题", palette: palette) {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(faqs.enumerated()), id: \.offset) { index, item in
                        Text(item.0)
                            .font(.system(size: 13.5, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .padding(.top, index == 0 ? 0 : 10)
                            .fixedSize(horizontal: false, vertical: true)
                        Text(item.1)
                            .font(.system(size: 13.5))
                            .lineSpacing(6)
                            .foregroundStyle(palette.textSecondary)
                            .padding(.top, 2)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func pageBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    private func toolbar(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Text("获取 App")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 14)
        .frame(height: 42)
        .background(palette.isWarm ? AnyView(WarmClothBackground(palette: palette)) : AnyView(palette.card))
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 10 : 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func heroCard(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("ihomy 安卓版")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(palette.text)
                .padding(.bottom, 6)
            Text("把家里的内容随身带着：看动态、记账、聊天，提醒到点会响，桌面还能放三张卡片。")
                .font(.system(size: 13.5))
                .lineSpacing(6)
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)

            if loading || !didLoad && !loadFailed {
                ProgressView("加载中…")
                    .padding(.top, 12)
            } else if loadFailed {
                Text("暂时无法获取安装包信息").foregroundStyle(palette.textSecondary).padding(.top, 12)
                Button("重试") { retry += 1 }
                    .frame(minHeight: 44)
                    .accessibilityIdentifier("app.retry")
            } else {
                ToolsFlowLayout(spacing: 6, lineSpacing: 6) {
                    metaItem("当前版本", version.isEmpty ? "尚未发布" : version, palette: palette)
                    metaItem("系统要求", "Android 10 及以上", palette: palette)
                    if !sizeText.isEmpty {
                        metaItem("安装包", sizeText, palette: palette)
                    }
                }
                .padding(.top, 12)

                Group {
                    if let downloadURL {
                        ShareLink(item: downloadURL) {
                            Label("分享安卓下载链接", systemImage: "square.and.arrow.up")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.brandText)
                                .padding(.horizontal, 18)
                                .frame(minHeight: 44)
                                .background(palette.brand, in: RoundedRectangle(cornerRadius: palette.isWarm ? 8 : 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    } else {
                        Text("安装包还在准备中，稍后再来看看。")
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
                .padding(.top, 14)

                if !notes.isEmpty {
                    Text("这一版：\(notes)")
                        .font(.system(size: 12.5))
                        .lineSpacing(4)
                        .foregroundStyle(palette.textSecondary)
                        .padding(.top, 10)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 24)
        .padding(.vertical, env.layout.isMobileLayout ? 18 : 22)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(cardBackground(palette))
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func metaItem(_ label: String, _ value: String, palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            Text(label)
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textSecondary)
            Text(value)
                .font(.system(size: 12.5, weight: .semibold))
                .foregroundStyle(palette.text)
        }
    }

    private func sectionCard<Content: View>(title: String, palette: ThemePalette, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.text)
            content()
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 20)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(cardBackground(palette))
        .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func cardBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmPaperSurfaceBackground(palette: palette)
        } else {
            palette.card
        }
    }

    private func bulletList(_ items: [String], palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                HStack(alignment: .top, spacing: 6) {
                    Text("•")
                        .font(.system(size: 13.5))
                        .foregroundStyle(palette.textSecondary)
                    Text(item)
                        .font(.system(size: 13.5))
                        .lineSpacing(5)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    // MARK: - 数据

    private func recordVisit() async {
        guard !recorded else { return }
        recorded = true
        try? await env.http.postVoid(
            "/public/page-view",
            query: [URLQueryItem(name: "page", value: "app")],
            body: EmptyBody()
        )
    }

    private func loadAndroid() async {
        guard !didLoad, !loading else { return }
        loading = true
        loadFailed = false
        do {
            let data: ToolsAppLatest = try await env.http.get("/public/app/latest")
            info = data
            didLoad = true
        } catch {
            loading = false
            loadFailed = true
            return
        }
        loading = false
        await loadSize()
    }

    private func loadSize() async {
        guard let path = info?.url, let url = AppConfig.fileURL(path) else { return }
        var request = URLRequest(url: url)
        request.httpMethod = "HEAD"
        request.cachePolicy = .reloadIgnoringLocalCacheData
        do {
            let (_, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse else { return }
            let length = http.value(forHTTPHeaderField: "Content-Length").flatMap { Int64($0) } ?? 0
            if length > 0 { sizeBytes = length }
        } catch {
            // 体积只是锦上添花,失败静默
        }
    }
}

private struct ToolsAppLatest: Decodable {
    let version: String?
    let url: String?
    let notes: String?
}
