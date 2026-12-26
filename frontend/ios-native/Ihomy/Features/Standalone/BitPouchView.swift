import SwiftUI

// MARK: - 共享令牌与外壳(发布页 / 在线工具页共用)

struct StandaloneBpPalette {
    let bg: Color
    let panel: Color
    let line: Color
    let lineSoft: Color
    let grid: Color
    let text: Color
    let muted: Color
    let dim: Color
    let accent: Color
    let accentInk: Color
    let accentSoft: Color
    let tan: Color
    let termBg: Color
    let termLine: Color
    let termText: Color
    let termDim: Color
    let danger: Color

    static func make(_ scheme: ColorScheme) -> StandaloneBpPalette {
        if scheme == .light {
            return StandaloneBpPalette(
                bg: Color(hex: "#f2f1e7"),
                panel: Color(hex: "#fbfaf2"),
                line: Color(hex: "#ccd0bd"),
                lineSoft: Color(hex: "#1e2814").opacity(0.10),
                grid: Color(hex: "#233214").opacity(0.06),
                text: Color(hex: "#161a12"),
                muted: Color(hex: "#5f6b58"),
                dim: Color(hex: "#64705d"),
                accent: Color(hex: "#3f6b00"),
                accentInk: Color(hex: "#ffffff"),
                accentSoft: Color(hex: "#3f6b00").opacity(0.07),
                tan: Color(hex: "#8a6434"),
                termBg: Color(hex: "#050805"),
                termLine: Color(hex: "#1f2c1c"),
                termText: Color(hex: "#c9d8bf"),
                termDim: Color(hex: "#6b7f66"),
                danger: Color(hex: "#b3261e")
            )
        }
        return StandaloneBpPalette(
            bg: Color(hex: "#070a07"),
            panel: Color(hex: "#0c110c"),
            line: Color(hex: "#253126"),
            lineSoft: Color(hex: "#b8ff3d").opacity(0.07),
            grid: Color(hex: "#b8ff3d").opacity(0.045),
            text: Color(hex: "#e6efdf"),
            muted: Color(hex: "#8b9a8d"),
            dim: Color(hex: "#7d8c78"),
            accent: Color(hex: "#b8ff3d"),
            accentInk: Color(hex: "#0a0d0b"),
            accentSoft: Color(hex: "#b8ff3d").opacity(0.07),
            tan: Color(hex: "#d9b98a"),
            termBg: Color(hex: "#050805"),
            termLine: Color(hex: "#1f2c1c"),
            termText: Color(hex: "#c9d8bf"),
            termDim: Color(hex: "#6b7f66"),
            danger: Color(hex: "#ff8a7a")
        )
    }
}

enum StandaloneBpBrand {
    static let version = "0.7.0"
    static let desktopToolCount = 24
    static let repo = "https://github.com/chillyice/bit_pouch"
    static let releases = "https://github.com/chillyice/bit_pouch/releases"

    static func downloadURL(_ asset: String) -> URL? {
        var components = URLComponents(url: AppConfig.apiBaseURL, resolvingAgainstBaseURL: false)
        components?.path = (components?.path ?? "") + "/public/product/download"
        components?.queryItems = [
            URLQueryItem(name: "page", value: "bit_pouch"),
            URLQueryItem(name: "file", value: asset)
        ]
        return components?.url
    }
}

/// 绿底圆角方块 + 深色 b_ 像素字标(对应 Web `pouchMark`)。
struct StandaloneBpMark: View {
    var size: CGFloat = 30

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 32.0 / 32.0 * 0.21875, style: .continuous)
                .fill(Color(hex: "#b8ff3d"))
            Canvas { context, canvasSize in
                let scale = canvasSize.width / 32
                func rect(_ x: CGFloat, _ y: CGFloat, _ w: CGFloat, _ h: CGFloat) -> CGRect {
                    CGRect(x: x * scale, y: y * scale, width: w * scale, height: h * scale)
                }
                let ink = Color(hex: "#142000")
                var path = Path()
                // b 字外轮廓:左竖、上横、右竖、底横
                path.addRect(rect(5, 9, 2, 12))
                path.addRect(rect(7, 13, 8, 2))
                path.addRect(rect(13, 15, 2, 6))
                path.addRect(rect(7, 19, 6, 2))
                // 下划线 _
                path.addRect(rect(16, 21, 10, 1))
                context.fill(path, with: .color(ink))
            }
            .frame(width: size, height: size)
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: size * 0.22, style: .continuous))
    }
}

struct StandaloneBpBackground: View {
    let palette: StandaloneBpPalette

    var body: some View {
        ZStack {
            palette.bg
            Canvas { context, size in
                var path = Path()
                var x: CGFloat = 0
                while x <= size.width {
                    path.move(to: CGPoint(x: x, y: 0))
                    path.addLine(to: CGPoint(x: x, y: size.height))
                    x += 40
                }
                var y: CGFloat = 0
                while y <= size.height {
                    path.move(to: CGPoint(x: 0, y: y))
                    path.addLine(to: CGPoint(x: size.width, y: y))
                    y += 40
                }
                context.stroke(path, with: .color(palette.grid), lineWidth: 1)
            }
            .mask(
                LinearGradient(
                    colors: [Color.black, Color.black.opacity(0.42), Color.clear],
                    startPoint: .top,
                    endPoint: UnitPoint(x: 0.5, y: 0.86)
                )
            )
        }
        .ignoresSafeArea()
    }
}

/// bit_pouch 独立页顶栏:品牌 + 分区索引 + GitHub 入口。
struct StandaloneBpTop: View {
    let palette: StandaloneBpPalette
    let compact: Bool
    var onBack: (() -> Void)? = nil
    var onOnline: (() -> Void)? = nil
    var onDownload: (() -> Void)? = nil
    var onFeatures: (() -> Void)? = nil
    var onNotes: (() -> Void)? = nil

    var body: some View {
        HStack(spacing: compact ? 14 : 24) {
            if let onBack {
                Button(action: onBack) {
                    Text("←")
                        .font(.system(size: 16, weight: .medium, design: .monospaced))
                        .foregroundStyle(palette.muted)
                        .frame(width: 30, height: 30)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("返回")
            }
            HStack(spacing: 10) {
                StandaloneBpMark(size: 30)
                    .overlay(
                        RoundedRectangle(cornerRadius: 7, style: .continuous)
                            .strokeBorder(palette.line, lineWidth: 1)
                    )
                Text("bit_pouch")
                    .font(.system(size: compact ? 14 : 15, weight: .bold, design: .monospaced))
                    .tracking(-0.3)
                    .foregroundStyle(palette.text)
                if !compact {
                    Text("v\(StandaloneBpBrand.version)")
                        .font(.system(size: 10.5, design: .monospaced))
                        .foregroundStyle(palette.muted)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 1)
                        .overlay(
                            RoundedRectangle(cornerRadius: 2, style: .continuous)
                                .strokeBorder(palette.line, lineWidth: 1)
                        )
                }
            }
            if !compact {
                Spacer(minLength: 8)
                HStack(spacing: 22) {
                    navButton("01", "在线使用", active: false, action: onOnline)
                    navButton("02", "下载", active: false, action: onDownload)
                    navButton("03", "功能", active: false, action: onFeatures)
                    navButton("04", "首次运行与更新", active: false, action: onNotes)
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
            } else {
                Spacer(minLength: 0)
            }
            Link(destination: URL(string: StandaloneBpBrand.repo)!) {
                HStack(spacing: 7) {
                    Text("GitHub")
                        .font(.system(size: compact ? 11 : 11.5, design: .monospaced))
                        .foregroundStyle(palette.muted)
                    Image(systemName: "arrow.up.right")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.muted)
                }
                .padding(.horizontal, compact ? 8 : 10)
                .frame(height: 30)
                .overlay(
                    RoundedRectangle(cornerRadius: 2, style: .continuous)
                        .strokeBorder(palette.line, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("在 GitHub 上查看 bit_pouch 的源代码与全部版本")
        }
        .padding(.horizontal, compact ? 18 : 28)
        .frame(height: compact ? 58 : 66)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.line).frame(height: 1)
        }
    }

    private func navButton(_ no: String, _ title: String, active: Bool, action: (() -> Void)?) -> some View {
        Button {
            action?()
        } label: {
            HStack(alignment: .firstTextBaseline, spacing: 7) {
                Text(no)
                    .font(.system(size: 9.5, design: .monospaced))
                    .foregroundStyle(active ? palette.accent : palette.dim)
                Text(title)
                    .font(.system(size: 12.5))
                    .foregroundStyle(active ? palette.text : palette.muted)
            }
            .padding(.vertical, 8)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 发布页

/// bit_pouch 独立产品发布页(对应 Web `views/BitPouch.vue` + `styles/bit-pouch.css`)。
struct BitPouchView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    @State private var didReportView = false
    @State private var showTools = false

    private let platforms: [BpPlatform] = [
        BpPlatform(
            key: "win", icon: "desktopcomputer", name: "Windows", arch: "Windows 10 / 11 · x64",
            downloads: [
                BpDownload(label: "安装版", meta: "x64", asset: "bit_pouch_0.7.0_x64-setup.exe", primary: true),
                BpDownload(label: "免安装版（zip）", meta: "zip", asset: "bit_pouch_0.7.0_x64-portable.zip", primary: false)
            ]
        ),
        BpPlatform(
            key: "linux", icon: "terminal", name: "Linux", arch: "amd64 · deb / AppImage",
            downloads: [
                BpDownload(label: "AppImage 免安装", meta: "amd64", asset: "bit_pouch_0.7.0_amd64.AppImage", primary: true),
                BpDownload(label: "deb 安装包", meta: "amd64", asset: "bit_pouch_0.7.0_amd64.deb", primary: false)
            ]
        ),
        BpPlatform(
            key: "mac", icon: "apple.logo", name: "macOS", arch: "universal · Apple 芯片与 Intel",
            downloads: [
                BpDownload(label: "dmg 安装包", meta: "universal", asset: "bit_pouch_0.7.0_universal.dmg", primary: true)
            ]
        ),
        BpPlatform(
            key: "web", icon: "globe", name: "Web / PWA", arch: "静态站点 · 可安装到桌面或主屏",
            downloads: [
                BpDownload(label: "静态站点压缩包", meta: "static", asset: "bit_pouch_0.7.0_web.zip", primary: true)
            ]
        )
    ]

    private let featureGroups: [BpFeatureGroup] = [
        BpFeatureGroup(no: "01", title: "工具", items: [
            BpFeature(no: "01", title: "24 个内置工具", desc: "JSON / XML / HTML 格式化、数据格式转换（YAML / TOML / INI / .env / Properties）、HTTP 报文、cURL 转换、IP 段计算、MQTT 主题、字符编码、进制转换、报文解析、子网计算、JWT 与密钥、哈希与校验、时间工具箱、随机生成器、UUID、URL 解析、正则测试；另有文本清洗与 Diff、颜色、单位、图片、文件、PDF 与运维速查。"),
            BpFeature(no: "02", title: "大输入不卡输入框", desc: "JSON 等重活进 Worker，1MB 格式化目标 300ms 内完成；输入与计算分线程，按键不阻塞。"),
            BpFeature(no: "03", title: "精确到边界", desc: "BigInt 进制转换不丢精度，JSON 保留长整数、重复键与原始转义，CRC / 校验值按字节逐位计算。"),
            BpFeature(no: "04", title: "命令面板", desc: "Ctrl/Cmd+K 随时唤起，按名称或标签搜索工具；回车直达，Esc 关闭。"),
            BpFeature(no: "05", title: "收藏与最近使用", desc: "常用工具一键收藏，最近打开自动记录；只保存工具选项与偏好，不保存输入内容。")
        ]),
        BpFeatureGroup(no: "02", title: "内核", items: [
            BpFeature(no: "06", title: "插件即目录", desc: "一个工具 = 清单、纯函数、视图、测试四件套；放进目录即自动注册，不改路由与首页。"),
            BpFeature(no: "07", title: "纯函数契约", desc: "run.ts 不碰 DOM、window、localStorage 与网络，不修改入参；返回值可结构化克隆。"),
            BpFeature(no: "08", title: "统一执行模型", desc: "main / worker 两种运行时由同一入口调度，30 秒超时、AbortSignal 取消，Worker 不可用时自动回退。"),
            BpFeature(no: "09", title: "错误可读", desc: "统一返回错误码与可读消息，视图不接裸异常；提示按当前语言本地化。"),
            BpFeature(no: "10", title: "零注册改动", desc: "构建期校验清单与目录约定；新增插件不需要改 router、首页或构建配置。"),
            BpFeature(no: "11", title: "本地用户插件", desc: "设置页导入单文件 JavaScript 即可注册成工具；源码只存本机，不上传、不自动下载；与内置工具共用首页、搜索、收藏和命令面板。")
        ]),
        BpFeatureGroup(no: "03", title: "跨端与隐私", items: [
            BpFeature(no: "12", title: "同源跨端", desc: "Web/PWA、Tauri 桌面与移动共用一套 Vue 内核；hash 路由在 file:// 与静态托管下都不会 404。"),
            BpFeature(no: "13", title: "本地优先", desc: "默认零网络请求，输入不落盘、不上传；只持久化选项、收藏、最近使用、主题与语言。"),
            BpFeature(no: "14", title: "深浅主题与双语", desc: "深色 / 浅色跟随系统，中英文案同步；界面全部走设计令牌，没有重型 UI 框架。"),
            BpFeature(no: "15", title: "PWA 可离线", desc: "构建产物自带 manifest 与 Service Worker，安装到桌面或主屏后可离线打开。"),
            BpFeature(no: "16", title: "应用内更新", desc: "桌面端在「设置 → 软件更新」检查、下载、安装；默认走 ihomy 镜像，更新包经 Ed25519 签名校验，安装版与免安装版严格分流。")
        ])
    ]

    private let notes: [(String, String)] = [
        ("Windows 首次运行", "当前未做代码签名，可能弹出「Windows 已保护你的电脑」——点「更多信息」→「仍要运行」即可。"),
        ("Linux 运行", "AppImage 下载后需要 chmod +x 才能运行；deb 用系统包管理器安装。全局快捷键在 X11 下可用。"),
        ("macOS 首次打开", "安装包未签名也未公证：首次请右键选「打开」，或到「系统设置 → 隐私与安全性」里允许。应用内更新需要正式签名后才会生效。"),
        ("更新方式", "V0.4 起桌面端支持应用内更新：设置 → 软件更新检查；默认从 ihomy 镜像获取，更新包经 Ed25519 签名校验。自动更新默认关闭，可手动下载后安装；安装版与免安装版分别更新，不会互相覆盖。")
    ]

    private var compact: Bool { env.layout.isMobileLayout }

    var body: some View {
        let p = StandaloneBpPalette.make(colorScheme)
        ScrollViewReader { proxy in
            ZStack {
                StandaloneBpBackground(palette: p)
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        topBar(p: p, proxy: proxy)
                        hero(p: p, proxy: proxy)
                        statsStrip(p: p)
                        downloadSection(p: p)
                            .id("bp-download")
                        featuresSection(p: p)
                            .id("bp-features")
                        notesSection(p: p)
                            .id("bp-notes")
                        footer(p: p)
                    }
                    .frame(maxWidth: 1140, alignment: .leading)
                    .frame(maxWidth: .infinity)
                }
                .scrollIndicators(.hidden)
            }
        }
        .background(p.bg.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .navigationDestination(isPresented: $showTools) {
            BitPouchToolsView()
        }
        .task {
            guard !didReportView else { return }
            didReportView = true
            Task {
                try? await env.http.postVoid(
                    "/public/page-view",
                    query: [URLQueryItem(name: "page", value: "bit_pouch")],
                    body: EmptyBody()
                )
            }
        }
    }

    private func topBar(p: StandaloneBpPalette, proxy: ScrollViewProxy) -> some View {
        StandaloneBpTop(
            palette: p,
            compact: compact,
            onBack: { dismiss() },
            onOnline: { showTools = true },
            onDownload: { withAnimation(.easeInOut(duration: 0.25)) { proxy.scrollTo("bp-download", anchor: .top) } },
            onFeatures: { withAnimation(.easeInOut(duration: 0.25)) { proxy.scrollTo("bp-features", anchor: .top) } },
            onNotes: { withAnimation(.easeInOut(duration: 0.25)) { proxy.scrollTo("bp-notes", anchor: .top) } }
        )
    }

    // MARK: Hero

    @ViewBuilder
    private func hero(p: StandaloneBpPalette, proxy: ScrollViewProxy) -> some View {
        let copy = VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 9) {
                Rectangle()
                    .fill(p.accent)
                    .frame(width: 7, height: 7)
                    .overlay(
                        Rectangle().stroke(p.accent.opacity(0.07), lineWidth: 3).padding(-3)
                    )
                Text("口袋工具袋 · 24 个内置工具 · 本地优先")
                    .font(.system(size: 10.5, design: .monospaced))
                    .tracking(1.6)
                    .foregroundStyle(p.muted)
                    .textCase(.uppercase)
            }
            .padding(.bottom, 18)

            HStack(alignment: .baseline, spacing: 0) {
                Text("bit_pouch")
                    .font(.system(size: compact ? 46 : 72, weight: .bold, design: .monospaced))
                    .tracking(-3.5)
                    .foregroundStyle(p.text)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                Rectangle()
                    .fill(p.accent)
                    .frame(width: compact ? 16 : 24, height: compact ? 32 : 48)
                    .padding(.leading, compact ? 2 : 3)
            }

            Text("开发者的随身工具袋")
                .font(.system(size: compact ? 19 : 24, weight: .bold))
                .foregroundStyle(p.text)
                .padding(.top, 18)

            Text("本地优先 · 插件化 · 桌面与移动同源 —— 24 个内置工具，24 个可直接在线使用；输入即算，数据不离开设备")
                .font(.system(size: 14.5))
                .lineSpacing(7)
                .foregroundStyle(p.muted)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 10)

            ctaRow(p: p, proxy: proxy)
                .padding(.top, 28)

            kvRow(p: p)
                .padding(.top, 32)
        }

        if compact {
            VStack(alignment: .leading, spacing: 52) {
                copy
                heroVisual(p: p)
                    .frame(maxWidth: 660)
                    .frame(maxWidth: .infinity)
            }
            .padding(.top, 56)
            .padding(.bottom, 52)
            .padding(.horizontal, 18)
        } else {
            HStack(alignment: .center, spacing: 60) {
                copy.frame(maxWidth: .infinity, alignment: .leading)
                heroVisual(p: p)
                    .frame(maxWidth: .infinity)
            }
            .padding(.top, 80)
            .padding(.bottom, 64)
            .padding(.horizontal, 28)
        }
    }

    private func ctaRow(p: StandaloneBpPalette, proxy: ScrollViewProxy) -> some View {
        let layout = compact
            ? AnyLayout(VStackLayout(spacing: 12))
            : AnyLayout(HStackLayout(spacing: 12))
        return layout {
            if let url = StandaloneBpBrand.downloadURL("bit_pouch_\(StandaloneBpBrand.version)_x64-setup.exe") {
                Link(destination: url) {
                    HStack(spacing: 9) {
                        Image(systemName: "arrow.down.to.line")
                            .font(.system(size: 13, weight: .semibold))
                        Text("下载 Windows 版")
                            .font(.system(size: 12.5, weight: .bold, design: .monospaced))
                    }
                    .foregroundStyle(p.accentInk)
                    .frame(maxWidth: compact ? .infinity : nil)
                    .frame(height: 46)
                    .padding(.horizontal, 20)
                    .background(p.accent)
                    .clipShape(RoundedRectangle(cornerRadius: 2, style: .continuous))
                }
                .buttonStyle(.plain)
            }
            Button {
                showTools = true
            } label: {
                HStack(spacing: 9) {
                    Image(systemName: "globe")
                        .font(.system(size: 13, weight: .semibold))
                    Text("在线使用工具")
                        .font(.system(size: 12.5, weight: .bold, design: .monospaced))
                }
                .foregroundStyle(p.accent)
                .frame(maxWidth: compact ? .infinity : nil)
                .frame(height: 46)
                .padding(.horizontal, 20)
                .overlay(
                    RoundedRectangle(cornerRadius: 2, style: .continuous)
                        .strokeBorder(p.accent.opacity(0.4), lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
            Button {
                withAnimation(.easeInOut(duration: 0.25)) { proxy.scrollTo("bp-download", anchor: .top) }
            } label: {
                Text("查看其他平台")
                    .font(.system(size: 12.5, weight: .bold, design: .monospaced))
                    .foregroundStyle(p.text)
                    .frame(maxWidth: compact ? .infinity : nil)
                    .frame(height: 46)
                    .padding(.horizontal, 20)
                    .overlay(
                        RoundedRectangle(cornerRadius: 2, style: .continuous)
                            .strokeBorder(p.line, lineWidth: 1)
                    )
            }
            .buttonStyle(.plain)
        }
    }

    @ViewBuilder
    private func kvRow(p: StandaloneBpPalette) -> some View {
        let items: [(String, String)] = [("版本", "v\(StandaloneBpBrand.version)"), ("执行", "main / worker"), ("网络", "0 uploads")]
        if compact {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(Array(items.enumerated()), id: \.offset) { index, item in
                    VStack(alignment: .leading, spacing: 3) {
                        Text(item.0)
                            .font(.system(size: 9.5, design: .monospaced))
                            .tracking(1.4)
                            .foregroundStyle(p.dim)
                        Text(item.1)
                            .font(.system(size: 11.5, design: .monospaced))
                            .foregroundStyle(p.text)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, 10)
                    .overlay(alignment: .bottom) {
                        if index < items.count - 1 {
                            Rectangle().fill(p.line.opacity(0.5)).frame(height: 1)
                        }
                    }
                }
            }
            .padding(.top, 4)
            .overlay(alignment: .top) {
                Rectangle().fill(p.line).frame(height: 1)
            }
        } else {
            HStack(spacing: 0) {
                ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                    VStack(alignment: .leading, spacing: 3) {
                        Text(item.0)
                            .font(.system(size: 9.5, design: .monospaced))
                            .tracking(1.4)
                            .foregroundStyle(p.dim)
                        Text(item.1)
                            .font(.system(size: 11.5, design: .monospaced))
                            .foregroundStyle(p.text)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, 12)
                }
            }
            .frame(maxWidth: 520)
            .overlay(alignment: .top) {
                Rectangle().fill(p.line).frame(height: 1)
            }
        }
    }

    private func heroVisual(p: StandaloneBpPalette) -> some View {
        ZStack(alignment: .topTrailing) {
            terminal(p: p)
            StandaloneBpMark(size: compact ? 48 : 62)
                .rotationEffect(.degrees(5))
                .overlay(
                    RoundedRectangle(cornerRadius: 11, style: .continuous)
                        .strokeBorder(p.line, lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.32), radius: 12, x: 0, y: 10)
                .offset(x: compact ? 4 : -14, y: compact ? -16 : -22)
        }
    }

    private func terminal(p: StandaloneBpPalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                HStack(spacing: 5) {
                    Rectangle().fill(p.accent.opacity(0.8)).frame(width: 7, height: 7)
                    Rectangle().fill(Color(hex: "#2b3a26")).frame(width: 7, height: 7)
                    Rectangle().fill(Color(hex: "#2b3a26")).frame(width: 7, height: 7)
                }
                Text("bit_pouch — shell")
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundStyle(p.termDim)
            }
            .padding(.horizontal, 14)
            .frame(height: 38)
            .frame(maxWidth: .infinity, alignment: .leading)
            .overlay(alignment: .bottom) {
                Rectangle().fill(p.termLine).frame(height: 1)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                VStack(alignment: .leading, spacing: 0) {
                    terminalLine([("$", p.accent), (" bit_pouch", p.termText)], size: compact ? 11 : 12.5)
                    terminalLine([("# open a tool by name", p.termDim)], size: compact ? 11 : 12.5)
                    terminalLine([(">", p.accent), (" json.format", p.termText)], size: compact ? 11 : 12.5)
                    terminalLine([("✓", p.accent), (" plugin loaded ", p.termText), ("· worker", p.termDim)], size: compact ? 11 : 12.5)
                    terminalLine([(">", p.accent), (" {\"id\":1,\"tags\":[\"a\",\"b\"]}", p.termText)], size: compact ? 11 : 12.5)
                    Text("{")
                        .foregroundStyle(p.tan)
                    Text("\"id\": 1,")
                        .foregroundStyle(p.tan)
                    Text("\"tags\": [\"a\", \"b\"]")
                        .foregroundStyle(p.tan)
                    Text("}")
                        .foregroundStyle(p.tan)
                    HStack(spacing: 0) {
                        Text("✓ ").foregroundStyle(p.accent)
                        Text("0.8 ms ").foregroundStyle(p.termText)
                        Text("· 0 B uploaded").foregroundStyle(p.termDim)
                        Rectangle().fill(p.accent).frame(width: 7, height: 13).padding(.leading, 7)
                    }
                    .font(.system(size: compact ? 11 : 12.5, design: .monospaced))
                }
                .padding(.horizontal, compact ? 14 : 20)
                .padding(.vertical, compact ? 14 : 18)
                .frame(maxWidth: .infinity, alignment: .leading)
            }

            HStack(spacing: compact ? 10 : 16) {
                Text("24 TOOLS")
                Text("LOCAL-FIRST")
                Spacer(minLength: 0)
                Text("NO CLOUD").foregroundStyle(p.accent)
            }
            .font(.system(size: 9.5, design: .monospaced))
            .tracking(compact ? 0.8 : 1.4)
            .foregroundStyle(p.termDim)
            .padding(.horizontal, compact ? 14 : 20)
            .padding(.vertical, 10)
            .overlay(alignment: .top) {
                Rectangle().fill(p.termLine).frame(height: 1)
            }
        }
        .background(p.termBg)
        .overlay(
            Rectangle().strokeBorder(p.termLine, lineWidth: 1)
        )
        .overlay(alignment: .topLeading) {
            CornerBracket().stroke(p.accent, lineWidth: 1).frame(width: 16, height: 16)
        }
        .overlay(alignment: .bottomTrailing) {
            CornerBracket(flip: true).stroke(p.accent, lineWidth: 1).frame(width: 16, height: 16)
        }
        .shadow(color: p.accent.opacity(colorScheme == .light ? 0.15 : 0.08), radius: 0, x: 10, y: 10)
        .shadow(color: .black.opacity(0.35), radius: 24, x: 0, y: 22)
    }

    private func terminalLine(_ parts: [(String, Color)], size: CGFloat) -> some View {
        let text = parts.reduce(Text("")) { result, part in
            result + Text(part.0).foregroundStyle(part.1)
        }
        return text
            .font(.system(size: size, design: .monospaced))
            .lineSpacing(5)
            .fixedSize(horizontal: true, vertical: false)
    }

    // MARK: Stats

    private func statsStrip(p: StandaloneBpPalette) -> some View {
        let stats: [(String, String)] = [
            ("24", "个内置工具"), ("2", "种运行时"), ("0", "次云端上传"), ("4", "端同源")
        ]
        return Group {
            if compact {
                VStack(spacing: 0) {
                    HStack(spacing: 0) {
                        statCell(stats[0], p: p)
                        Rectangle().fill(p.line).frame(width: 1)
                        statCell(stats[1], p: p)
                    }
                    Rectangle().fill(p.line).frame(height: 1)
                    HStack(spacing: 0) {
                        statCell(stats[2], p: p)
                        Rectangle().fill(p.line).frame(width: 1)
                        statCell(stats[3], p: p)
                    }
                }
                .padding(.horizontal, 18)
            } else {
                HStack(spacing: 0) {
                    ForEach(Array(stats.enumerated()), id: \.offset) { index, item in
                        statCell(item, p: p)
                        if index < stats.count - 1 {
                            Rectangle().fill(p.line).frame(width: 1)
                        }
                    }
                }
                .padding(.horizontal, 28)
            }
        }
        .overlay(alignment: .top) { Rectangle().fill(p.line).frame(height: 1) }
        .overlay(alignment: .bottom) { Rectangle().fill(p.line).frame(height: 1) }
    }

    private func statCell(_ item: (String, String), p: StandaloneBpPalette) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            Text(item.0)
                .font(.system(size: 28, weight: .bold, design: .monospaced))
                .tracking(-1.2)
                .foregroundStyle(p.accent)
            Text(item.1)
                .font(.system(size: 11.5))
                .foregroundStyle(p.muted)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, compact ? 12 : 20)
        .padding(.vertical, 18)
    }

    // MARK: 下载

    private func downloadSection(p: StandaloneBpPalette) -> some View {
        Group {
            if compact {
                VStack(alignment: .leading, spacing: 6) {
                    sectionIndex("01", p: p)
                    sectionHead("下载", hint: "安装包由 GitHub Actions 构建；下载优先走 ihomy 直链，GitHub Releases 作为备用。", p: p)
                    VStack(spacing: 0) {
                        Rectangle().fill(p.line).frame(height: 1)
                        ForEach(platforms) { platform in
                            compactPlatformRow(platform, p: p)
                            Rectangle().fill(p.lineSoft).frame(height: 1)
                        }
                    }
                    releaseHint(p: p)
                }
                .padding(.horizontal, 18)
                .padding(.top, 56)
            } else {
                HStack(alignment: .top, spacing: 28) {
                    sectionIndex("01", p: p).frame(width: 96, alignment: .leading)
                    VStack(alignment: .leading, spacing: 0) {
                        sectionHead("下载", hint: "安装包由 GitHub Actions 构建；下载优先走 ihomy 直链，GitHub Releases 作为备用。", p: p)
                        VStack(spacing: 0) {
                            HStack(spacing: 18) {
                                Text("目标平台").frame(maxWidth: .infinity, alignment: .leading)
                                Text("构建产物").frame(maxWidth: .infinity, alignment: .leading, )
                                Text("获取").frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .font(.system(size: 9.5, design: .monospaced))
                            .tracking(1.5)
                            .foregroundStyle(p.dim)
                            .padding(.vertical, 9)
                            Rectangle().fill(p.line).frame(height: 1)
                            ForEach(platforms) { platform in
                                desktopPlatformRow(platform, p: p)
                            }
                        }
                        releaseHint(p: p)
                    }
                }
                .padding(.horizontal, 28)
                .padding(.top, 72)
            }
        }
    }

    private func sectionIndex(_ no: String, p: StandaloneBpPalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(no)
                .font(.system(size: 11, design: .monospaced))
                .tracking(1.7)
                .foregroundStyle(p.accent)
            if !compact {
                Rectangle().fill(p.line).frame(width: 24, height: 1)
            }
        }
        .padding(.top, compact ? 0 : 9)
    }

    private func sectionHead(_ title: String, hint: String?, p: StandaloneBpPalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.system(size: compact ? 24 : 29, weight: .heavy))
                .tracking(-0.6)
                .foregroundStyle(p.text)
            if let hint {
                Text(hint)
                    .font(.system(size: 13.5))
                    .lineSpacing(5)
                    .foregroundStyle(p.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.bottom, 22)
    }

    private func desktopPlatformRow(_ platform: BpPlatform, p: StandaloneBpPalette) -> some View {
        HStack(alignment: .center, spacing: 18) {
            HStack(spacing: 12) {
                Image(systemName: platform.icon)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(p.accent)
                    .frame(width: 36, height: 36)
                    .overlay(
                        RoundedRectangle(cornerRadius: 2, style: .continuous)
                            .strokeBorder(p.line, lineWidth: 1)
                    )
                VStack(alignment: .leading, spacing: 2) {
                    Text(platform.name)
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundStyle(p.text)
                    Text(platform.arch)
                        .font(.system(size: 10.5, design: .monospaced))
                        .foregroundStyle(p.muted)
                }
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            VStack(alignment: .leading, spacing: 4) {
                ForEach(platform.downloads) { d in
                    Text(d.asset)
                        .font(.system(size: 10.5, design: .monospaced))
                        .foregroundStyle(p.muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            ToolsFlowLayout(spacing: 8, lineSpacing: 8) {
                ForEach(platform.downloads) { d in
                    downloadLink(d, p: p)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 18)
        .overlay(alignment: .top) {
            Rectangle().fill(p.lineSoft).frame(height: 1)
        }
    }

    private func compactPlatformRow(_ platform: BpPlatform, p: StandaloneBpPalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                Image(systemName: platform.icon)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(p.accent)
                    .frame(width: 36, height: 36)
                    .overlay(
                        RoundedRectangle(cornerRadius: 2, style: .continuous)
                            .strokeBorder(p.line, lineWidth: 1)
                    )
                VStack(alignment: .leading, spacing: 2) {
                    Text(platform.name)
                        .font(.system(size: 14.5, weight: .bold))
                        .foregroundStyle(p.text)
                    Text(platform.arch)
                        .font(.system(size: 10.5, design: .monospaced))
                        .foregroundStyle(p.muted)
                }
                Spacer(minLength: 0)
            }
            ToolsFlowLayout(spacing: 8, lineSpacing: 8) {
                ForEach(platform.downloads) { d in
                    downloadLink(d, p: p)
                }
            }
        }
        .padding(.vertical, 18)
    }

    @ViewBuilder
    private func downloadLink(_ d: BpDownload, p: StandaloneBpPalette) -> some View {
        if let url = StandaloneBpBrand.downloadURL(d.asset) {
            Link(destination: url) {
                HStack(spacing: 7) {
                    Text(d.label)
                        .font(.system(size: 11.5, weight: .semibold, design: .monospaced))
                    Text(d.meta)
                        .font(.system(size: 9.5, design: .monospaced))
                        .opacity(d.primary ? 0.65 : 1)
                }
                .foregroundStyle(d.primary ? p.accentInk : p.text)
                .padding(.horizontal, 11)
                .frame(height: 34)
                .background(d.primary ? p.accent : Color.clear)
                .overlay(
                    RoundedRectangle(cornerRadius: 2, style: .continuous)
                        .strokeBorder(d.primary ? p.accent : p.line, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 2, style: .continuous))
            }
            .buttonStyle(.plain)
        }
    }

    private func releaseHint(p: StandaloneBpPalette) -> some View {
        HStack(spacing: 5) {
            Text("全部版本与更新日志：")
                .font(.system(size: 12, design: .monospaced))
                .foregroundStyle(p.dim)
            Link(destination: URL(string: StandaloneBpBrand.releases)!) {
                Text("GitHub Releases ↗")
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundStyle(p.muted)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(p.line).frame(height: 1)
                    }
            }
            .buttonStyle(.plain)
        }
        .padding(.top, 16)
    }

    // MARK: 功能

    private func featuresSection(p: StandaloneBpPalette) -> some View {
        Group {
            if compact {
                VStack(alignment: .leading, spacing: 6) {
                    sectionIndex("02", p: p)
                    sectionHead("功能", hint: "从打开工具、计算到复制，全部在本机完成。", p: p)
                    VStack(alignment: .leading, spacing: 0) {
                        Rectangle().fill(p.line).frame(height: 1)
                        ForEach(featureGroups) { group in
                            VStack(alignment: .leading, spacing: 8) {
                                HStack(spacing: 9) {
                                    Text(group.no).foregroundStyle(p.dim)
                                    Text(group.title).foregroundStyle(p.tan)
                                }
                                .font(.system(size: 11, design: .monospaced))
                                .tracking(1)
                                .padding(.bottom, 6)
                                ForEach(Array(group.items.enumerated()), id: \.element.id) { index, item in
                                    specItem(item, p: p, first: index == 0)
                                }
                            }
                            .padding(.vertical, 24)
                            .overlay(alignment: .bottom) {
                                Rectangle().fill(p.line).frame(height: 1)
                            }
                        }
                    }
                }
                .padding(.horizontal, 18)
                .padding(.top, 56)
            } else {
                HStack(alignment: .top, spacing: 28) {
                    sectionIndex("02", p: p).frame(width: 96, alignment: .leading)
                    VStack(alignment: .leading, spacing: 0) {
                        sectionHead("功能", hint: "从打开工具、计算到复制，全部在本机完成。", p: p)
                        VStack(alignment: .leading, spacing: 0) {
                            Rectangle().fill(p.line).frame(height: 1)
                            ForEach(featureGroups) { group in
                                HStack(alignment: .top, spacing: 28) {
                                    HStack(spacing: 9) {
                                        Text(group.no).foregroundStyle(p.dim)
                                        Text(group.title).foregroundStyle(p.tan)
                                    }
                                    .font(.system(size: 11, design: .monospaced))
                                    .tracking(1)
                                    .padding(.top, 14)
                                    .frame(width: 150, alignment: .leading)

                                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 32), GridItem(.flexible(), spacing: 32)], alignment: .leading, spacing: 0) {
                                        ForEach(Array(group.items.enumerated()), id: \.element.id) { index, item in
                                            specItem(item, p: p, first: index < 2)
                                        }
                                    }
                                }
                                .padding(.vertical, 24)
                                .overlay(alignment: .bottom) {
                                    Rectangle().fill(p.line).frame(height: 1)
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 28)
                .padding(.top, 72)
            }
        }
    }

    private func specItem(_ item: BpFeature, p: StandaloneBpPalette, first: Bool) -> some View {
        HStack(alignment: .top, spacing: 0) {
            Text(item.no)
                .font(.system(size: 10, design: .monospaced))
                .foregroundStyle(p.accent)
                .frame(width: 32, alignment: .leading)
                .padding(.top, 3)
            VStack(alignment: .leading, spacing: 4) {
                Text(item.title)
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundStyle(p.text)
                Text(item.desc)
                    .font(.system(size: 12.3))
                    .lineSpacing(5)
                    .foregroundStyle(p.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.vertical, 13)
        .overlay(alignment: .top) {
            if !first {
                Rectangle().fill(p.lineSoft).frame(height: 1)
            }
        }
    }

    // MARK: 说明

    private func notesSection(p: StandaloneBpPalette) -> some View {
        let grid = compact
            ? [GridItem(.flexible(), spacing: 0)]
            : [GridItem(.flexible(), spacing: 40), GridItem(.flexible(), spacing: 40)]
        return Group {
            if compact {
                VStack(alignment: .leading, spacing: 6) {
                    sectionIndex("03", p: p)
                    sectionHead("首次运行与更新", hint: nil, p: p)
                    notesGrid(grid: grid, p: p)
                }
                .padding(.horizontal, 18)
                .padding(.top, 56)
            } else {
                HStack(alignment: .top, spacing: 28) {
                    sectionIndex("03", p: p).frame(width: 96, alignment: .leading)
                    VStack(alignment: .leading, spacing: 0) {
                        sectionHead("首次运行与更新", hint: nil, p: p)
                        notesGrid(grid: grid, p: p)
                    }
                }
                .padding(.horizontal, 28)
                .padding(.top, 72)
            }
        }
    }

    private func notesGrid(grid: [GridItem], p: StandaloneBpPalette) -> some View {
        LazyVGrid(columns: grid, alignment: .leading, spacing: 0) {
            ForEach(Array(notes.enumerated()), id: \.offset) { _, note in
                HStack(alignment: .top, spacing: 10) {
                    Text("!")
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundStyle(p.tan)
                        .frame(width: 20, height: 20)
                        .overlay(
                            Rectangle().strokeBorder(p.tan, lineWidth: 1)
                        )
                        .padding(.top, 1)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(note.0)
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(p.text)
                        Text(note.1)
                            .font(.system(size: 12.3))
                            .lineSpacing(5)
                            .foregroundStyle(p.muted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(.vertical, 18)
                .frame(maxWidth: .infinity, alignment: .leading)
                .overlay(alignment: .bottom) {
                    Rectangle().fill(p.lineSoft).frame(height: 1)
                }
            }
        }
        .overlay(alignment: .top) {
            Rectangle().fill(p.line).frame(height: 1)
        }
    }

    // MARK: 页脚

    private func footer(p: StandaloneBpPalette) -> some View {
        Group {
            if compact {
                VStack(alignment: .leading, spacing: 10) {
                    Text("bit_pouch v\(StandaloneBpBrand.version) · 许可证待定")
                        .font(.system(size: 10.5, design: .monospaced))
                        .foregroundStyle(p.dim)
                    HStack(spacing: 8) {
                        Link(destination: URL(string: StandaloneBpBrand.repo)!) {
                            Text("源代码")
                                .font(.system(size: 10.5, design: .monospaced))
                                .foregroundStyle(p.muted)
                        }
                        .buttonStyle(.plain)
                        Text("/").font(.system(size: 10.5, design: .monospaced)).foregroundStyle(p.dim.opacity(0.4))
                        Text("由 ihomy 托管")
                            .font(.system(size: 10.5, design: .monospaced))
                            .foregroundStyle(p.dim)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 18)
                .padding(.top, 56)
                .padding(.bottom, 40)
                .overlay(alignment: .top) {
                    Rectangle().fill(p.line).frame(height: 1).padding(.horizontal, 18)
                }
            } else {
                HStack(spacing: 20) {
                    Text("bit_pouch v\(StandaloneBpBrand.version) · 许可证待定")
                        .font(.system(size: 10.5, design: .monospaced))
                        .foregroundStyle(p.dim)
                    Spacer(minLength: 0)
                    HStack(spacing: 18) {
                        Link(destination: URL(string: StandaloneBpBrand.repo)!) {
                            Text("源代码")
                                .font(.system(size: 10.5, design: .monospaced))
                                .foregroundStyle(p.muted)
                        }
                        .buttonStyle(.plain)
                        Text("/").font(.system(size: 10.5, design: .monospaced)).foregroundStyle(p.dim.opacity(0.4))
                        Text("由 ihomy 托管")
                            .font(.system(size: 10.5, design: .monospaced))
                            .foregroundStyle(p.dim)
                    }
                }
                .padding(.horizontal, 28)
                .padding(.top, 72)
                .padding(.bottom, 40)
                .overlay(alignment: .top) {
                    Rectangle().fill(p.line).frame(height: 1).padding(.horizontal, 28)
                }
            }
        }
    }
}

private struct CornerBracket: Shape {
    var flip: Bool = false

    func path(in rect: CGRect) -> Path {
        var path = Path()
        if flip {
            path.move(to: CGPoint(x: rect.maxX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
            path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        } else {
            path.move(to: CGPoint(x: rect.minX, y: rect.maxY))
            path.addLine(to: CGPoint(x: rect.minX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
        }
        return path
    }
}

private struct BpDownload: Identifiable {
    let label: String
    let meta: String
    let asset: String
    let primary: Bool
    var id: String { asset }
}

private struct BpPlatform: Identifiable {
    let key: String
    let icon: String
    let name: String
    let arch: String
    let downloads: [BpDownload]
    var id: String { key }
}

private struct BpFeature: Identifiable {
    let no: String
    let title: String
    let desc: String
    var id: String { no }
}

private struct BpFeatureGroup: Identifiable {
    let no: String
    let title: String
    let items: [BpFeature]
    var id: String { no }
}
