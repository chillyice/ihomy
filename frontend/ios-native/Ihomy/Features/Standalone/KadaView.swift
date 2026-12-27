import SwiftUI
import UIKit

/// 咔哒 Kada 独立发布页(对应 Web `views/Kada.vue`)。
/// 自带像素 CRT 深/浅主题(偏好 `kada.page.crt`)、方角硬影、扫描线,不套站内暖居外壳。
struct KadaView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var light: Bool = UserDefaults.standard.string(forKey: "kada.page.crt") == "light"
    @State private var didReportView = false

    private let version = "1.2.5"
    private let fileSize = "20.9 MB"
    private let androidVersion = "0.2.0-s8"
    private let repoURL = URL(string: "https://github.com/chillyice/Kada")!
    private let releasesURL = URL(string: "https://github.com/chillyice/Kada/releases")!

    private var palette: ToolsKadaPalette { ToolsKadaPalette(light: light) }

    var body: some View {
        let p = palette
        ScrollViewReader { proxy in
            ZStack {
                background(p)
                ScrollView {
                    VStack(spacing: 0) {
                        header(p, proxy: proxy)
                        hero(p, proxy: proxy)
                        stats(p)
                        features(p).id("kada-features")
                        shots(p).id("kada-shots")
                        downloads(p).id("kada-download")
                        notes(p).id("kada-notes")
                        footer(p)
                    }
                    .frame(maxWidth: 1080)
                    .frame(maxWidth: .infinity)
                    .padding(.bottom, 36)
                }
                .scrollIndicators(.hidden)
                crtOverlay(p)
                    .allowsHitTesting(false)
            }
        }
        .background(p.bg.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .preferredColorScheme(light ? .light : .dark)
        .task {
            guard !didReportView else { return }
            didReportView = true
            try? await env.http.postVoid(
                "/public/page-view",
                query: [URLQueryItem(name: "page", value: "kada")],
                body: EmptyBody()
            )
        }
    }

    // MARK: - 背景 / CRT

    private func background(_ p: ToolsKadaPalette) -> some View {
        ZStack {
            p.bg
            RadialGradient(
                colors: [p.accent.opacity(light ? 0.07 : 0.13), .clear],
                center: UnitPoint(x: 0.5, y: -0.02),
                startRadius: 0,
                endRadius: 640
            )
            RadialGradient(
                colors: [p.cyan.opacity(light ? 0.05 : 0.07), .clear],
                center: UnitPoint(x: 0.92, y: 0.04),
                startRadius: 0,
                endRadius: 520
            )
            RadialGradient(
                colors: [p.screenTop, p.bg],
                center: UnitPoint(x: 0.5, y: 0.32),
                startRadius: 0,
                endRadius: 900
            )
        }
        .ignoresSafeArea()
    }

    private func crtOverlay(_ p: ToolsKadaPalette) -> some View {
        ZStack {
            Canvas { context, size in
                let color = light ? Color(hex: 0x737373, opacity: 0.16) : Color(hex: 0x232323, opacity: 0.5)
                var y: CGFloat = 0
                while y < size.height {
                    context.fill(Path(CGRect(x: 0, y: y, width: size.width, height: 1)), with: .color(color))
                    y += 4
                }
            }
            .blendMode(light ? .lighten : .colorDodge)
            .opacity(0.55)
            RadialGradient(
                colors: [.clear, Color.black.opacity(light ? 0.04 : 0.16)],
                center: .center,
                startRadius: 260,
                endRadius: 720
            )
        }
        .ignoresSafeArea()
    }

    // MARK: - 顶栏

    private func header(_ p: ToolsKadaPalette, proxy: ScrollViewProxy) -> some View {
        HStack(spacing: env.layout.size.width < 375 ? 6 : 12) {
            Button { dismiss() } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(p.muted)
                    .frame(width: 34, height: 34)
                    .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
                    .padding(5)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("返回")

            Button {
                withAnimation(.easeInOut(duration: 0.2)) { proxy.scrollTo("top", anchor: .top) }
            } label: {
                HStack(spacing: 8) {
                    ToolsKadaWordmark(fontSize: 20, palette: p)
                    if env.layout.size.width > 460 {
                        Text("咔哒")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(p.text)
                    }
                }
            }
            .buttonStyle(.plain)
            .id("top")

            if !env.layout.isMobileLayout {
                Spacer(minLength: 10)
                HStack(spacing: 18) {
                    navButton("功能", target: "kada-features", p: p, proxy: proxy)
                    navButton("界面", target: "kada-shots", p: p, proxy: proxy)
                    navButton("下载", target: "kada-download", p: p, proxy: proxy)
                }
            }
            Spacer(minLength: 8)
            Button { toggleTheme() } label: {
                Image(systemName: light ? "moon.fill" : "sun.max.fill")
                    .font(.system(size: 14))
                    .foregroundStyle(p.muted)
                    .frame(width: 34, height: 34)
                    .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
                    .padding(5)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(light ? "切换到像素 CRT 深色" : "切换到像素 CRT 浅色")

            Link(destination: repoURL) {
                HStack(spacing: 6) {
                    Image(systemName: "chevron.left.forwardslash.chevron.right")
                        .font(.system(size: 12, weight: .semibold))
                    Text("GitHub").font(.system(size: 13, weight: .semibold))
                }
                .foregroundStyle(p.text)
                .padding(.horizontal, env.layout.isMobileLayout ? 10 : 12)
                .frame(height: 34)
                .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
                .padding(.vertical, 5)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("在 GitHub 上查看咔哒的源代码与全部版本")
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 14 : 24)
        .padding(.top, 14)
        .padding(.bottom, 8)
    }

    private func navButton(_ title: String, target: String, p: ToolsKadaPalette, proxy: ScrollViewProxy) -> some View {
        Button {
            withAnimation(.easeInOut(duration: 0.2)) { proxy.scrollTo(target, anchor: .top) }
        } label: {
            Text(title)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(p.muted)
        }
        .buttonStyle(.plain)
    }

    private func toggleTheme() {
        light.toggle()
        UserDefaults.standard.set(light ? "light" : "dark", forKey: "kada.page.crt")
    }

    // MARK: - Hero

    private func hero(_ p: ToolsKadaPalette, proxy: ScrollViewProxy) -> some View {
        VStack(spacing: 16) {
            HStack(spacing: 8) {
                Text("C:\\Users\\you>")
                    .foregroundStyle(p.muted)
                Text("kada --theme crt")
                    .foregroundStyle(p.accent)
                Rectangle()
                    .fill(p.accent)
                    .frame(width: 8, height: 16)
            }
            .font(.system(size: 13, design: .monospaced))
            .padding(.horizontal, 14)
            .padding(.vertical, 7)
            .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
            .background(p.panel.opacity(0.65))

            ToolsKadaWordmark(fontSize: min(104, max(60, env.layout.size.width * 0.094)), palette: p)
                .padding(.top, 2)

            Text("咔哒 · 轻快跨平台快捷键工具")
                .font(.system(size: env.layout.size.width <= 720 ? 18 : 21, weight: .bold))
                .tracking(1)
                .foregroundStyle(p.text)
                .multilineTextAlignment(.center)

            Text("全局快捷键 · 改键 · 键盘层 · 文本扩展 · 鼠标手势 · 宏 —— 纯本地运行，关窗常驻托盘")
                .font(.system(size: 14))
                .lineSpacing(6)
                .foregroundStyle(p.muted)
                .multilineTextAlignment(.center)
                .frame(maxWidth: 640)
                .fixedSize(horizontal: false, vertical: true)

            flowCard(p)

            HStack(spacing: 12) {
                Link(destination: downloadURL(file: "kada.exe") ?? repoURL) {
                    HStack(spacing: 8) {
                        Image(systemName: "arrow.down.to.line")
                        Text("下载 Windows 版").fontWeight(.semibold)
                    }
                    .font(.system(size: 14))
                    .foregroundStyle(Color(hex: 0xffffff))
                    .padding(.horizontal, 18)
                    .frame(height: 44)
                    .background(p.accent)
                    .overlay(alignment: .bottomTrailing) { Rectangle().fill(Color.black.opacity(0.35)).frame(width: 4, height: 4).offset(x: 4, y: 4) }
                }
                .buttonStyle(.plain)

                Button {
                    withAnimation(.easeInOut(duration: 0.2)) { proxy.scrollTo("kada-download", anchor: .top) }
                } label: {
                    Text("查看全部平台")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(p.text)
                        .padding(.horizontal, 18)
                        .frame(height: 44)
                        .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
            .padding(.top, 2)

            ToolsFlowLayout(spacing: 8, lineSpacing: 8) {
                chip("v\(version)", p)
                chip("Windows / Linux / macOS", p)
                chip(fileSize, p)
                chip("MIT", p)
            }
            .frame(maxWidth: 640)
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 24)
        .padding(.top, env.layout.size.width <= 720 ? 38 : 46)
        .padding(.bottom, env.layout.size.width <= 720 ? 26 : 22)
        .frame(maxWidth: .infinity)
    }

    private func chip(_ text: String, _ p: ToolsKadaPalette) -> some View {
        Text(text)
            .font(.system(size: 12, design: .monospaced))
            .foregroundStyle(p.muted)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
            .background(p.panel.opacity(0.6))
    }

    private func flowCard(_ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text("一次触发，跑完一整条链")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(p.text)
                Spacer()
                Text("CHAIN 01")
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundStyle(p.accent)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .background(p.panel)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    HStack(spacing: 5) {
                        keyCap("Ctrl", p)
                        keyCap("Alt", p)
                        keyCap("B", p)
                    }
                    Text("->").foregroundStyle(p.muted).font(.system(size: 12, design: .monospaced))
                    flowStep("取盘符", color: p.accent, p: p)
                    Text("->").foregroundStyle(p.muted).font(.system(size: 12, design: .monospaced))
                    flowStep("条件判断", color: p.cyan, p: p)
                    Text("->").foregroundStyle(p.muted).font(.system(size: 12, design: .monospaced))
                    flowStep("复制文件", color: p.yellow, p: p)
                    Text("->").foregroundStyle(p.muted).font(.system(size: 12, design: .monospaced))
                    flowStep("发送按键", color: p.indigo, p: p)
                    Text("OK")
                        .font(.system(size: 11, weight: .bold, design: .monospaced))
                        .foregroundStyle(Color(hex: 0x142000))
                        .padding(.horizontal, 7)
                        .padding(.vertical, 4)
                        .background(Color(hex: 0xb8ff3d))
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 13)
            }
        }
        .frame(maxWidth: 760)
        .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
        .background(p.panel.opacity(0.55))
    }

    private func keyCap(_ text: String, _ p: ToolsKadaPalette) -> some View {
        Text(text)
            .font(.system(size: 11, weight: .semibold, design: .monospaced))
            .foregroundStyle(p.text)
            .padding(.horizontal, 7)
            .padding(.vertical, 4)
            .background(p.keyBg)
            .overlay(Rectangle().strokeBorder(p.keyLine, lineWidth: 1))
    }

    private func flowStep(_ text: String, color: Color, p: ToolsKadaPalette) -> some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 7, height: 7)
            Text(text).font(.system(size: 12, weight: .medium)).foregroundStyle(p.text)
        }
    }

    // MARK: - 数据带

    private func stats(_ p: ToolsKadaPalette) -> some View {
        let compact = env.layout.size.width <= 720
        let columns = Array(repeating: GridItem(.flexible(), spacing: 10), count: compact ? 2 : 4)
        return LazyVGrid(columns: columns, spacing: 10) {
            statCell("17", "类动作", p)
            statCell("3", "种触发形态", p)
            statCell("3", "平台输入层", p)
            statCell("0", "云端上传", p)
        }
        .padding(.horizontal, compact ? 16 : 24)
        .padding(.top, 34)
        .padding(.bottom, 26)
    }

    private func statCell(_ number: String, _ label: String, _ p: ToolsKadaPalette) -> some View {
        VStack(spacing: 4) {
            Text(number)
                .font(.system(size: 27, weight: .bold, design: .monospaced))
                .foregroundStyle(p.accent)
                .shadow(color: p.accent.opacity(0.3), radius: 7)
            Text(label)
                .font(.system(size: 11.5))
                .tracking(0.45)
                .foregroundStyle(p.muted)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 15)
        .padding(.horizontal, 12)
        .background(p.panel)
        .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
        .shadow(color: Color.black.opacity(light ? 0.16 : 0.6), radius: 0, x: 4, y: 4)
    }

    // MARK: - 通用分区标题

    private func sectionLabel(_ no: String, _ title: String, _ p: ToolsKadaPalette) -> some View {
        HStack(spacing: 10) {
            Text(no)
                .font(.system(size: 12, weight: .bold, design: .monospaced))
                .foregroundStyle(p.accent)
            Text(title)
                .font(.system(size: 20, weight: .bold))
                .foregroundStyle(p.text)
            Rectangle()
                .fill(p.line)
                .frame(height: 1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func sectionHint(_ text: String, _ p: ToolsKadaPalette) -> some View {
        Text(text)
            .font(.system(size: 13.5))
            .lineSpacing(6)
            .foregroundStyle(p.muted)
            .fixedSize(horizontal: false, vertical: true)
    }

    // MARK: - 功能

    private func features(_ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionLabel("01", "功能", p)
            sectionHint("从怎么触发、到执行什么、再到配置与界面 —— 咔哒现在能做什么。", p)

            featureGroup("触发", items: [
                ("三种触发形态", "组合键、按键序列、和弦三种形态，任一命中就跑动作链；序列首键即引导键，和弦成员还能各自要求修饰键。", "keyboard", false),
                ("改键全形态", "任意键改发另一键，短按 / 双击 / 三击 / 长按阈值可调；单次键、粘滞键、长按进层与长按锁层可以自由组合。", "arrow.left.arrow.right", false),
                ("键盘层", "同一按键在层内与基础层做不同的事，层内优先、基础层兜底；每层可用颜色或 emoji 标记，列表里一眼看出归属。", "square.stack.3d.up", false),
                ("文本扩展", "输入触发词即刻展开成一段文本，支持日期、时间、剪贴板等动态片段；触发词与展开文本都可随时改。", "text.badge.plus", false),
                ("条件与让路", "按前台程序、窗口标题、路径、变量、时间、设备（Linux）分流；全局排除程序与全屏自动暂停，打游戏时不抢键。", "arrow.triangle.branch", false),
                ("鼠标手势与滚轮", "按住右键画一条轨迹触发动作，按方向串精确匹配；滚轮也能当离散键用。两者目前限 Windows，且默认关闭，在「设置 → 实验功能」里打开。", "cursorarrow.motionlines", true)
            ], p)

            featureGroup("执行", items: [
                ("17 类动作随意串联", "文本、命令、脚本、应用、网址、文件、系统、窗口、剪贴板、按键、后台发送、鼠标、延迟、条件、并行、轮巡、分组 —— 串成一张流程图。", "list.bullet.indent", false),
                ("当前窗口与后台发送", "对触发那一刻的前台窗口最大化、置顶、居中或关闭，全程不抢焦点；也能把按键直接发给非前台的程序（窗口与后台发送目前限 Windows）。", "macwindow.on.rectangle", false),
                ("剪贴板三步", "写入剪贴板、读进变量、临时文本（粘贴后自动还原原剪贴板）——完整复用系统剪贴板，不打断手上的复制粘贴。", "doc.on.clipboard", false),
                ("执行有界", "命令与脚本都有超时和中止，超时即收掉整棵进程树；并行动作共用一把注入锁，按键不会交错。", "timer", false),
                ("变量 · 录制 · 记录", "命令输出存成变量，后续步骤用 {'{变量名}'} 引用；宏录制自动折叠重复，每次触发都留下时间线与流水线。", "curlybraces.square", false)
            ], p)

            featureGroup("配置与界面", items: [
                ("像素 CRT 主题", "默认像素 CRT 深色：像素字、扫描线、荧光与暗角；另有 CRT 浅色与两档简约主题，设置里即时切换。", "display", false),
                ("两块浮层", "按键回显、可拖动的快捷键速查框（滚轮缩放、光标进框自动让位），都能单独开关。", "rectangle.on.rectangle", false),
                ("配置丢不了", "原子写 + 上次良好副本 + 损坏自愈，绝不静默清空；外部工具改过的配置会被监听并提示，而不是被覆盖。", "externaldrive.badge.checkmark", false),
                ("导入导出与卡带", "合并或替换导入、把选中条目导出成分享卡带、内置示例配置一键载入；卡带在导入前可以逐条预览。", "square.and.arrow.up.on.square", false),
                ("常驻与更新", "自绘标题栏、关窗进托盘、快速唤醒；更新包 Ed25519 签名校验，检查 / 下载 / 安装三步可控，空闲时自动装。", "arrow.triangle.2.circlepath", false)
            ], p)
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 24)
        .padding(.top, 28)
        .padding(.bottom, 10)
    }

    private func featureGroup(_ title: String, items: [(String, String, String, Bool)], _ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Text(title)
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(p.accent)
                Rectangle().fill(p.line).frame(height: 1)
            }
            .padding(.top, 8)

            LazyVGrid(columns: [GridItem(.adaptive(minimum: env.layout.isMobileLayout ? 280 : 300), spacing: 14, alignment: .top)], alignment: .leading, spacing: 14) {
                ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(alignment: .top) {
                            Image(systemName: item.2)
                                .font(.system(size: 18, weight: .medium))
                                .foregroundStyle(p.accent)
                                .frame(width: 38, height: 38)
                                .background(p.accent.opacity(0.14))
                                .overlay(Rectangle().strokeBorder(p.accent.opacity(0.3), lineWidth: 1))
                            Spacer(minLength: 0)
                            if item.3 {
                                Text("实验")
                                    .font(.system(size: 10, weight: .bold, design: .monospaced))
                                    .foregroundStyle(p.yellow)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 3)
                                    .overlay(Rectangle().strokeBorder(p.yellow.opacity(0.55), lineWidth: 1))
                            }
                        }
                        Text(item.0)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(p.text)
                            .fixedSize(horizontal: false, vertical: true)
                        Text(item.1)
                            .font(.system(size: 13))
                            .lineSpacing(6)
                            .foregroundStyle(p.muted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(p.panel)
                    .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
                    .shadow(color: light ? Color.black.opacity(0.14) : Color.black.opacity(0.55), radius: 0, x: 3, y: 3)
                }
            }
        }
    }

    // MARK: - 截图

    private func shots(_ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionLabel("02", "界面", p)
            sectionHint("软件本体的像素 CRT 深色界面，截图取自当前开发版。", p)

            VStack(spacing: 18) {
                shotCard("kada-list", no: "01", title: "快捷键列表", desc: "合并列表、目录与层标记、冲突提示一处看全。", p)
                shotCard("kada-flow", no: "02", title: "动作流程图", desc: "条件分支、并行与变量在一条链上展开。", p)
                shotCard("kada-settings", no: "03", title: "设置", desc: "主题、执行边界、实验功能与输入层诊断集中管理。", p)
            }
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 24)
        .padding(.top, 28)
    }

    private func shotCard(_ asset: String, no: String, title: String, desc: String, _ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            ZStack {
                Color(hex: 0x1a1e26)
                // 与 Web 共用三张静态截图，离线查看时也能展示完整产品界面。
                if let url = Bundle.main.url(forResource: asset, withExtension: "webp", subdirectory: "kada-media"),
                   let image = UIImage(contentsOfFile: url.path) {
                    Image(uiImage: image).resizable().scaledToFit()
                } else {
                    VStack(spacing: 8) {
                        Image(systemName: "photo").font(.system(size: 28)).foregroundStyle(Color(hex: 0x8b93a3))
                        Text("截图暂时无法加载").font(.system(size: 12)).foregroundStyle(Color(hex: 0x8b93a3))
                    }
                }
            }
            .aspectRatio(16.0 / 10.0, contentMode: .fit)
            .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
            .shadow(color: Color.black.opacity(light ? 0.18 : 0.6), radius: 0, x: 4, y: 4)

            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text(no)
                    .font(.system(size: 12, weight: .bold, design: .monospaced))
                    .foregroundStyle(p.accent)
                VStack(alignment: .leading, spacing: 3) {
                    Text(title)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(p.text)
                    Text(desc)
                        .font(.system(size: 12.5))
                        .lineSpacing(4)
                        .foregroundStyle(p.muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    // MARK: - 下载

    private func downloads(_ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionLabel("03", "下载", p)
            sectionHint("选你系统对应的包；Windows 绿色版解压即用，Linux 需要 input 组权限，macOS 首次请右键打开；安卓为测试版，需外接键盘并在系统设置里开启无障碍服务。", p)

            VStack(spacing: 14) {
                platformCard(p, icon: "rectangle.split.2x1", name: "Windows", arch: "Windows 10 21H2+ / 11 · x64", downloads: [
                    ("绿色免安装版", fileSize, downloadURL(file: "kada.exe"), true),
                    ("安装版 (NSIS)", "5.5 MB", downloadURL(file: "Kada_\(version)_x64-setup.exe"), false)
                ])
                platformCard(p, icon: "terminal", name: "Linux", arch: "amd64 · X11 与 Wayland 通用", downloads: [
                    ("AppImage 免安装", "85.8 MB", downloadURL(file: "Kada_\(version)_amd64.AppImage"), true),
                    ("deb 安装包", "7.6 MB", downloadURL(file: "Kada_\(version)_amd64.deb"), false)
                ])
                platformCard(p, icon: "apple.logo", name: "macOS", arch: "universal · Apple 芯片与 Intel 通用", downloads: [
                    ("dmg 安装包", "universal", URL(string: "https://github.com/chillyice/Kada/releases/download/v\(version)/Kada_\(version)_universal.dmg"), true)
                ])
                platformCard(p, icon: "iphone.gen3", name: "安卓（测试版）", arch: "arm64-v8a / armeabi-v7a / x86_64 · 需外接键盘", downloads: [
                    ("APK · 调试签名", "8.1 MB", downloadURL(file: "kada-android-\(androidVersion)-debug.apk"), true)
                ])
            }

            Link(destination: releasesURL) {
                HStack(spacing: 6) {
                    Text("全部版本与更新日志：")
                        .foregroundStyle(p.muted)
                    Text("GitHub Releases").foregroundStyle(p.accent).underline()
                }
                .font(.system(size: 13))
            }
            .buttonStyle(.plain)
            .padding(.top, 4)
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 24)
        .padding(.top, 28)
    }

    private func platformCard(_ p: ToolsKadaPalette, icon: String, name: String, arch: String, downloads: [(String, String, URL?, Bool)]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 10) {
                Image(systemName: icon)
                    .font(.system(size: 18))
                    .foregroundStyle(p.accent)
                    .frame(width: 38, height: 38)
                    .background(p.accent.opacity(0.14))
                    .overlay(Rectangle().strokeBorder(p.accent.opacity(0.3), lineWidth: 1))
                VStack(alignment: .leading, spacing: 2) {
                    Text(name)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(p.text)
                    Text(arch)
                        .font(.system(size: 12))
                        .foregroundStyle(p.muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            VStack(spacing: 8) {
                ForEach(Array(downloads.enumerated()), id: \.offset) { _, item in
                    if let url = item.2 {
                        Link(destination: url) {
                            downloadRow(label: item.0, meta: item.1, primary: item.3, p)
                        }
                        .buttonStyle(.plain)
                    } else {
                        downloadRow(label: item.0, meta: item.1, primary: item.3, p)
                    }
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(p.panel)
        .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
        .shadow(color: Color.black.opacity(light ? 0.12 : 0.5), radius: 0, x: 4, y: 4)
    }

    private func downloadRow(label: String, meta: String, primary: Bool, _ p: ToolsKadaPalette) -> some View {
        HStack(spacing: 9) {
            Image(systemName: "arrow.down.to.line")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(primary ? Color(hex: 0xffffff) : p.accent)
            Text(label)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(primary ? Color(hex: 0xffffff) : p.text)
            Spacer(minLength: 8)
            Text(meta)
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(primary ? Color.white.opacity(0.82) : p.muted)
        }
        .padding(.horizontal, 12)
        .frame(height: 42)
        .background(primary ? p.accent : p.keyBg)
        .overlay(Rectangle().strokeBorder(primary ? p.accent : p.line, lineWidth: 1))
    }

    // MARK: - 首次运行与页脚

    private func notes(_ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionLabel("04", "首次运行与权限", p)

            LazyVGrid(columns: [GridItem(.adaptive(minimum: env.layout.isMobileLayout ? 280 : 320), spacing: 14, alignment: .top)], alignment: .leading, spacing: 14) {
                noteCard("Windows 首次运行", "未做代码签名，可能弹出「Windows 已保护你的电脑」——点「更多信息」→「仍要运行」；绿色版解压即用。", p)
                noteCard("Linux 权限", "全局监听需要键盘与鼠标设备权限：把当前用户加入 input 组后重新登录；AppImage 先给可执行权限。", p)
                noteCard("macOS 首次打开", "安装包未签名也未公证：首次右键选「打开」，并在「系统设置 → 隐私与安全性 → 辅助功能」里授权。", p)
                noteCard("安卓测试版", "需在「设置 → 无障碍」里启用咔哒的服务才会接管硬件按键；当前只做按键过滤与快捷键判定，改键 / 键盘层 / 文本扩展仅报告不生效，纯触屏只有音量键能触发。安装包为调试签名，仅供测试。", p)
                noteCard("更新与校验", "Windows / Linux 可在应用内检查更新，包先验 Ed25519 签名再装；检查、下载、安装三步分开，自动更新默认关。", p)
                noteCard("实验功能", "鼠标手势与滚轮快捷键默认关闭，需在「设置 → 实验功能」里打开；正式完成前不作为默认能力。", p)
            }
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 24)
        .padding(.top, 28)
    }

    private func noteCard(_ title: String, _ body: String, _ p: ToolsKadaPalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.system(size: 13.5, weight: .bold))
                .foregroundStyle(p.text)
            Text(body)
                .font(.system(size: 12.5))
                .lineSpacing(6)
                .foregroundStyle(p.muted)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(p.panel.opacity(0.7))
        .overlay(Rectangle().strokeBorder(p.line, lineWidth: 1))
    }

    private func footer(_ p: ToolsKadaPalette) -> some View {
        ToolsFlowLayout(spacing: 8, lineSpacing: 8) {
            Text("咔哒 Kada v\(version)").foregroundStyle(p.muted)
            Text("/").foregroundStyle(p.line)
            Text("MIT License").foregroundStyle(p.muted)
            Text("/").foregroundStyle(p.line)
            Link(destination: repoURL) {
                Text("源代码").foregroundStyle(p.accent).underline()
            }
            Text("/").foregroundStyle(p.line)
            Text("由 ihomy 托管").foregroundStyle(p.muted)
        }
        .font(.system(size: 12, design: .monospaced))
        .frame(maxWidth: 920, alignment: .leading)
        .frame(maxWidth: .infinity, alignment: .center)
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 24)
        .padding(.top, 30)
    }

    // MARK: - URL

    private func downloadURL(file: String) -> URL? {
        return AppConfig.productDownloadURL(page: "kada", file: file)
    }
}

// MARK: - Kada 调色板与字标

private struct ToolsKadaPalette {
    let light: Bool
    let bg: Color
    let panel: Color
    let line: Color
    let text: Color
    let muted: Color
    let accent: Color
    let keyBg: Color
    let keyLine: Color
    let cyan: Color
    let yellow: Color
    let red: Color
    let indigo: Color
    let screenTop: Color

    init(light: Bool) {
        self.light = light
        if light {
            bg = Color(hex: 0xF2F3F5)
            panel = Color(hex: 0xFFFFFF)
            line = Color(hex: 0xD9DCE2)
            text = Color(hex: 0x1C1F26)
            muted = Color(hex: 0x626B7A)
            accent = Color(hex: 0xD1553A)
            keyBg = Color(hex: 0xE6E9EE)
            keyLine = Color(hex: 0xC3C9D3)
            cyan = Color(hex: 0x0A7F96)
            yellow = Color(hex: 0x8A6400)
            red = Color(hex: 0xB23A2E)
            indigo = Color(hex: 0x4B57B8)
            screenTop = Color(hex: 0xFFFFFF)
        } else {
            bg = Color(hex: 0x111318)
            panel = Color(hex: 0x191D24)
            line = Color(hex: 0x2A2F3A)
            text = Color(hex: 0xE8EAF0)
            muted = Color(hex: 0x8B93A3)
            accent = Color(hex: 0xE06040)
            keyBg = Color(hex: 0x262B35)
            keyLine = Color(hex: 0x3A4150)
            cyan = Color(hex: 0x63E8FF)
            yellow = Color(hex: 0xFFD75E)
            red = Color(hex: 0xFF6B6B)
            indigo = Color(hex: 0x8B9DFF)
            screenTop = Color(hex: 0x1A1E26)
        }
    }
}

private struct ToolsKadaWordmark: View {
    let fontSize: CGFloat
    let palette: ToolsKadaPalette

    private let colors: [Color] = [Color(hex: 0x63E8FF), Color(hex: 0xFFD75E), Color(hex: 0xFF6B6B), Color(hex: 0x8B9DFF)]
    private let letters: [Character] = ["K", "a", "d", "a"]

    var body: some View {
        let lightColors: [Color] = [Color(hex: 0x0A7F96), Color(hex: 0x8A6400), Color(hex: 0xB23A2E), Color(hex: 0x4B57B8)]
        let active = palette.light ? lightColors : colors
        HStack(spacing: fontSize * 0.06) {
            ForEach(Array(letters.enumerated()), id: \.offset) { index, letter in
                Text(String(letter))
                    .font(.system(size: fontSize, weight: .black, design: .monospaced))
                    .foregroundStyle(active[index])
                    .shadow(color: active[index].opacity(palette.light ? 0.25 : 0.55), radius: 8)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Kada")
    }
}
