import SwiftUI

/// 工具箱首页:对齐 Web `views/tools/Tools.vue`。
/// 纯前端工具进入原生页;脑图、AI 测试台、PDF、Flash、GBA 保留 Web 运行时容器入口。
struct ToolsHomeView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var grouped: Bool = UserDefaults.standard.bool(forKey: "ihomy:tools:grouped:v1")
    @State private var sorting = false
    @State private var order: [String] = ToolsToolCatalog.defaultIds

    private let columns = [GridItem(.adaptive(minimum: 240), spacing: 16, alignment: .top)]

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(spacing: 14) {
                toolbar(palette: palette)
                LazyVGrid(columns: columns, spacing: 16, alignment: .leading) {
                    if grouped {
                        ForEach(ToolsToolCatalog.categories, id: \.id) { category in
                            let tools = toolsIn(category.id)
                            if !tools.isEmpty {
                                groupHeading(category.title, count: tools.count, palette: palette)
                                    .gridCellColumns(columnsCount)
                                ForEach(tools) { tool in
                                    toolCard(tool)
                                }
                            }
                        }
                        ForEach(ToolsToolCatalog.entries) { entry in
                            entryCard(entry)
                        }
                    } else {
                        ForEach(orderedTools) { tool in
                            toolCard(tool)
                        }
                        ForEach(ToolsToolCatalog.entries) { entry in
                            entryCard(entry)
                        }
                    }
                    moreCard(palette: palette)
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
                .padding(.bottom, 30)
            }
            .frame(maxWidth: 1220)
            .frame(maxWidth: .infinity)
        }
        .background { pageBackground(palette) }
        .scrollDismissesKeyboard(.interactively)
        .onAppear { order = ToolsToolCatalog.loadOrder() }
        .navigationTitle("工具箱")
    }

    private var columnsCount: Int {
        if env.layout.isMobileLayout { return 1 }
        let width = max(320, UIScreen.main.bounds.width - 420)
        return max(1, Int(width / 256))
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
        ToolsToolbarBar {
            HStack(spacing: 10) {
                Button {
                    grouped.toggle()
                    UserDefaults.standard.set(grouped, forKey: "ihomy:tools:grouped:v1")
                } label: {
                    HStack(spacing: 6) {
                        Text("工具箱")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                            .rotationEffect(.degrees(grouped ? 180 : 0))
                    }
                }
                .buttonStyle(.plain)
                .accessibilityLabel("切换平铺或按分类展示")
                if grouped {
                    Text("按分类展示")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                } else if sorting {
                    Text("拖动卡片调整顺序")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
        } trailing: {
            HStack(spacing: 8) {
                if sorting {
                    Button("恢复默认") {
                        order = ToolsToolCatalog.defaultIds
                        ToolsToolCatalog.saveOrder(order)
                        env.showMobileToast("已恢复默认顺序", style: .success)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    Button {
                        sorting = false
                        ToolsToolCatalog.saveOrder(order)
                    } label: {
                        Label("完成", systemImage: "checkmark")
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                } else {
                    Button {
                        sorting = true
                        grouped = false
                        UserDefaults.standard.set(false, forKey: "ihomy:tools:grouped:v1")
                    } label: {
                        Label("排序", systemImage: "arrow.up.arrow.down")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
        .padding(.top, 10)
    }

    private func groupHeading(_ title: String, count: Int, palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Text(title)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            Text("\(count)")
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(palette.textTertiary)
                .padding(.horizontal, 7)
                .padding(.vertical, 2)
                .background(palette.cardSecondary.opacity(0.8), in: Capsule())
            Spacer(minLength: 0)
        }
        .padding(.top, 8)
    }

    private var orderedTools: [ToolsHomeTool] {
        let map = Dictionary(uniqueKeysWithValues: ToolsToolCatalog.tools.map { ($0.id, $0) })
        return order.compactMap { map[$0] }
    }

    private func toolsIn(_ category: String) -> [ToolsHomeTool] {
        orderedTools.filter { $0.category == category }
    }

    private func toolCard(_ tool: ToolsHomeTool) -> some View {
        ToolHomeCardLink(tool: tool, sorting: sorting, order: $order, palette: env.theme.palette) {
            destination(for: tool.id)
        }
    }

    @ViewBuilder
    private func destination(for id: String) -> some View {
        switch id {
        case "image": ImageToolView()
        case "file": FileToolView()
        case "color": ColorToolView()
        case "unit": UnitToolView()
        case "world-time": WorldTimeToolView()
        case "almanac": AlmanacToolView()
        case "markdown": MarkdownReaderToolView()
        case "loan": LoanCalculatorToolView()
        default:
            WebModuleView(path: "/tools/\(id)", title: ToolsToolCatalog.title(for: id))
        }
    }

    private func entryCard(_ entry: ToolsHomeEntry) -> some View {
        ToolHomeEntryCard(entry: entry, palette: env.theme.palette) {
            switch entry.id {
            case "bit-pouch": BitPouchToolsView()
            case "kada": KadaView()
            default: EmptyView()
            }
        }
    }

    private func moreCard(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(palette.brand.opacity(palette.isWarm ? 0.12 : 0.14))
                Image(systemName: "wand.and.stars")
                    .font(.system(size: 25, weight: .medium))
                    .foregroundStyle(palette.brand)
            }
            .frame(width: 56, height: 56)
            Text("更多工具，敬请期待")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
        }
        .padding(18)
        .frame(maxWidth: .infinity, minHeight: 158, alignment: .topLeading)
        .background(palette.card.opacity(0.55), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(palette.border, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
        )
        .opacity(0.55)
    }
}

// MARK: - 卡片

private struct ToolHomeCardLink<Destination: View>: View {
    let tool: ToolsHomeTool
    let sorting: Bool
    @Binding var order: [String]
    let palette: ThemePalette
    @ViewBuilder let destination: () -> Destination

    var body: some View {
        if sorting {
            cardBody
                .overlay(alignment: .topTrailing) { sortControls }
        } else {
            NavigationLink {
                destination()
            } label: {
                cardBody
            }
            .buttonStyle(.plain)
        }
    }

    private var cardBody: some View {
        VStack(alignment: .leading, spacing: 0) {
            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(palette.brand.opacity(palette.isWarm ? 0.12 : 0.14))
                Image(systemName: tool.icon)
                    .font(.system(size: 26, weight: .medium))
                    .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
            }
            .frame(width: 56, height: 56)
            .padding(.bottom, 14)

            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(tool.title)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.leading)
                Text(tool.tag)
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background((palette.isWarm ? palette.accent : palette.brand).opacity(0.10), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 5, style: .continuous)
                            .strokeBorder((palette.isWarm ? palette.accent : palette.brand).opacity(0.18), lineWidth: 1)
                    )
            }
            Text(tool.desc)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .lineSpacing(4)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
                .frame(maxWidth: .infinity, alignment: .leading)
            Spacer(minLength: 12)
            HStack(spacing: 4) {
                Text("进入")
                Image(systemName: "arrow.right")
                    .font(.system(size: 11, weight: .semibold))
            }
            .font(.system(size: 13, weight: .medium))
            .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
        }
        .padding(18)
        .frame(maxWidth: .infinity, minHeight: 190, alignment: .topLeading)
        .background(cardBackground)
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    @ViewBuilder
    private var cardBackground: some View {
        if palette.isWarm {
            WarmPaintedCardBackground(palette: palette, surface: .normal)
        } else {
            RoundedRectangle(cornerRadius: 16, style: .continuous).fill(palette.card)
        }
    }

    private var sortControls: some View {
        HStack(spacing: 4) {
            Button {
                move(-1)
            } label: {
                Image(systemName: "arrow.up")
                    .font(.system(size: 11, weight: .semibold))
                    .frame(width: 28, height: 28)
            }
            .buttonStyle(.plain)
            .disabled(index <= 0)
            Button {
                move(1)
            } label: {
                Image(systemName: "arrow.down")
                    .font(.system(size: 11, weight: .semibold))
                    .frame(width: 28, height: 28)
            }
            .buttonStyle(.plain)
            .disabled(index >= order.count - 1)
        }
        .foregroundStyle(palette.textSecondary)
        .background(palette.card.opacity(0.92), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        .padding(8)
    }

    private var index: Int { order.firstIndex(of: tool.id) ?? 0 }

    private func move(_ delta: Int) {
        let from = order.firstIndex(of: tool.id) ?? 0
        let to = max(0, min(order.count - 1, from + delta))
        guard from != to else { return }
        order.swapAt(from, to)
        ToolsToolCatalog.saveOrder(order)
    }
}

private struct ToolHomeEntryCard<Destination: View>: View {
    let entry: ToolsHomeEntry
    let palette: ThemePalette
    @ViewBuilder let destination: () -> Destination

    var body: some View {
        NavigationLink {
            destination()
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                ZStack {
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .fill((entry.id == "kada" ? Color(hex: 0xE06040) : Color(hex: 0x3F6B00)).opacity(0.13))
                    Image(systemName: entry.icon)
                        .font(.system(size: 25, weight: .medium))
                        .foregroundStyle(entry.id == "kada" ? Color(hex: 0xE06040) : Color(hex: 0x4E7A12))
                }
                .frame(width: 56, height: 56)
                .padding(.bottom, 14)
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(entry.title)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Text(entry.tag)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background((palette.isWarm ? palette.accent : palette.brand).opacity(0.10), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                }
                Text(entry.desc)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Spacer(minLength: 12)
                HStack(spacing: 4) {
                    Text("进入")
                    Image(systemName: "arrow.right").font(.system(size: 11, weight: .semibold))
                }
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
            }
            .padding(18)
            .frame(maxWidth: .infinity, minHeight: 190, alignment: .topLeading)
            .background {
                if palette.isWarm {
                    WarmPaintedCardBackground(palette: palette, surface: .normal)
                } else {
                    RoundedRectangle(cornerRadius: 16, style: .continuous).fill(palette.card)
                }
            }
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 目录数据

struct ToolsHomeTool: Identifiable, Hashable {
    let id: String
    let title: String
    let desc: String
    let tag: String
    let category: String
    let icon: String
}

struct ToolsHomeEntry: Identifiable, Hashable {
    let id: String
    let title: String
    let desc: String
    let tag: String
    let icon: String
}

enum ToolsToolCatalog {
    static let orderKey = "ihomy:tools:order:v1"

    static let categories: [(id: String, title: String)] = [
        ("design", "设计与实验"),
        ("document", "文档处理"),
        ("dev", "开发调试"),
        ("life", "生活计算"),
        ("fun", "怀旧娱乐"),
    ]

    static let tools: [ToolsHomeTool] = [
        ToolsHomeTool(id: "mindmap", title: "脑图设计", desc: "与家人共同创作思维导图", tag: "家庭共享", category: "design", icon: "point.3.connected.trianglepath.dotted"),
        ToolsHomeTool(id: "ai-playground", title: "AI 测试台", desc: "对话 / 图片 / 语音模型输入输出调试", tag: "AI", category: "dev", icon: "wand.and.stars"),
        ToolsHomeTool(id: "pdf", title: "PDF 转换", desc: "PDF 转图片 / 图片合成 PDF / 提取文字", tag: "本地处理", category: "document", icon: "doc.richtext"),
        ToolsHomeTool(id: "image", title: "图片工具", desc: "压缩 / ICO 图标 / EXIF 查看", tag: "本地处理", category: "document", icon: "photo"),
        ToolsHomeTool(id: "file", title: "文件工具", desc: "类型识别 / ZIP 打包与解压", tag: "本地处理", category: "document", icon: "folder"),
        ToolsHomeTool(id: "color", title: "颜色与前端设计", desc: "格式互转 / 对比度 / 配色 / CSS", tag: "本地处理", category: "design", icon: "paintpalette"),
        ToolsHomeTool(id: "unit", title: "单位换算", desc: "长度 / 重量 / 温度 / 数据量等", tag: "纯前端", category: "life", icon: "arrow.left.arrow.right.square"),
        ToolsHomeTool(id: "world-time", title: "世界时间", desc: "全球主要城市与地区的当前时间、日期与 UTC 偏移", tag: "纯前端", category: "life", icon: "clock"),
        ToolsHomeTool(id: "almanac", title: "老黄历", desc: "农历、干支、宜忌、冲煞与时辰吉凶，离线可查的传统黄历", tag: "纯前端", category: "life", icon: "calendar"),
        ToolsHomeTool(id: "markdown", title: "Markdown 阅读器", desc: "本地阅读 .md 文件，支持标题 / 代码块 / 列表 / 链接等语法", tag: "本地处理", category: "document", icon: "doc.text"),
        ToolsHomeTool(id: "flash", title: "Flash 播放器", desc: "本地加载 .swf 怀旧小游戏（Ruffle 模拟器）", tag: "本地播放", category: "fun", icon: "play.rectangle"),
        ToolsHomeTool(id: "loan", title: "贷款计算器", desc: "房贷试算 / 组合贷 / 提前还款对比 / 利率反推", tag: "纯前端", category: "life", icon: "yensign.circle"),
        ToolsHomeTool(id: "gba", title: "模拟器", desc: "本地打开 GBA / GB / NES / SNES / MD / 街机 / NDS 的 ROM（EmulatorJS）", tag: "本地播放", category: "fun", icon: "gamecontroller"),
    ]

    static let defaultIds: [String] = tools.map(\.id)

    static let entries: [ToolsHomeEntry] = [
        ToolsHomeEntry(id: "bit-pouch", title: "比特口袋 · 在线工具", desc: "24 个工具：开发调试、格式化（JSON / XML / HTML）、格式与协议、配色、PDF、图片、文件、单位换算", tag: "在线工具", icon: "shippingbox"),
        ToolsHomeEntry(id: "kada", title: "咔哒", desc: "跨平台快捷键工具，查看下载与更新", tag: "独立产品", icon: "keyboard"),
    ]

    static func title(for id: String) -> String {
        tools.first(where: { $0.id == id })?.title ?? "工具"
    }

    static func loadOrder() -> [String] {
        let saved = (UserDefaults.standard.array(forKey: orderKey) as? [String]) ?? []
        var merged: [String] = []
        for id in saved where defaultIds.contains(id) && !merged.contains(id) {
            merged.append(id)
        }
        for id in defaultIds where !merged.contains(id) {
            merged.append(id)
        }
        return merged
    }

    static func saveOrder(_ order: [String]) {
        UserDefaults.standard.set(order, forKey: orderKey)
    }
}
