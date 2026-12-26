import SwiftUI

// MARK: - 纸面卡片(对应 Web `.card.paper-surface`)

struct AchievementsPaperCard<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    var padding: CGFloat = 16
    var cornerRadius: CGFloat = 14
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        let radius = palette.isWarm ? 16 : cornerRadius
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let base = VStack(alignment: .leading, spacing: 0) {
            content()
        }
        .padding(padding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        if palette.isWarm {
            base.warmStandardShadow(palette)
        } else {
            base
        }
    }
}

// MARK: - 进度条(对应 Web `el-progress :show-text="false"`)

struct AchievementsProgressBar: View {
    let percent: Int
    let height: CGFloat
    let palette: ThemePalette

    var body: some View {
        let clamped = min(100, max(0, percent))
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(palette.backgroundSecondary.opacity(0.85))
                Capsule()
                    .fill(palette.brand)
                    .frame(width: geo.size.width * CGFloat(clamped) / 100)
            }
        }
        .frame(height: height)
        .accessibilityValue("\(clamped)%")
    }
}

// MARK: - 等级卡

struct AchievementsLevelCard: View {
    @Environment(AppEnvironment.self) private var env
    let summary: AchievementSummary
    let loading: Bool

    private var level: Int { summary.level ?? 1 }
    private var score: Int { summary.score ?? 0 }
    private var unlocked: Int { summary.unlocked ?? 0 }
    private var total: Int { summary.total ?? 0 }

    private var levelPct: Int {
        AchievementMath.levelProgress(score: score, level: level)
    }

    private var nextHint: String {
        guard let next = summary.nextLevelScore, next >= 0 else {
            return "已到最高等级，继续保持"
        }
        return "距 Lv.\(level + 1) 还需 \(max(0, next - score)) 分"
    }

    var body: some View {
        let palette = env.theme.palette
        let mobile = env.layout.isMobileLayout
        let radius: CGFloat = palette.isWarm ? 16 : 14
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        ZStack {
            AchievementsPaperCard(padding: 0, cornerRadius: 14) {
                HStack(alignment: .center, spacing: mobile ? 14 : 24) {
                    levelBadge(palette: palette)
                    levelBody(palette: palette)
                }
                .padding(.horizontal, mobile ? 16 : 24)
                .padding(.vertical, mobile ? 16 : 20)
            }
            if loading {
                shape
                    .fill(palette.card.opacity(0.55))
                ProgressView()
                    .tint(palette.brand)
            }
        }
    }

    private func levelBadge(palette: ThemePalette) -> some View {
        VStack(spacing: 4) {
            Text("Lv.\(level)")
                .font(.system(size: 24, weight: .bold))
                .foregroundStyle(palette.brand)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            Text(AchievementCatalog.levelName(level))
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 12)
        .frame(minWidth: 96)
        .background(
            palette.brand.opacity(0.12),
            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
        )
    }

    private func levelBody(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text("\(score)")
                    .font(.system(size: 28, weight: .bold))
                    .foregroundStyle(palette.text)
                Text("成就分")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
            Text("已解锁 \(unlocked)/\(total)")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .padding(.top, 2)
                .padding(.bottom, 8)
            AchievementsProgressBar(percent: levelPct, height: 8, palette: palette)
                .frame(maxWidth: 420, alignment: .leading)
            Text(nextHint)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .padding(.top, 6)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - 分类筛选

struct AchievementsCategoryChips: View {
    @Environment(AppEnvironment.self) private var env
    let options: [AchievementFilterOption]
    @Binding var selection: String

    var body: some View {
        let palette = env.theme.palette
        AchievementsFlowLayout(spacing: 8) {
            ForEach(options) { option in
                let active = selection == option.value
                Button {
                    selection = option.value
                } label: {
                    Text(option.label)
                        .font(.system(size: 12, weight: active ? .semibold : .medium))
                        .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(
                            active ? palette.brand : palette.card,
                            in: Capsule()
                        )
                        .overlay(
                            Capsule()
                                .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct AchievementsFlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxX: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            x += size.width + spacing
            maxX = max(maxX, x - spacing)
            rowHeight = max(rowHeight, size.height)
        }
        let width = maxWidth.isFinite ? min(maxX, maxWidth) : maxX
        return CGSize(width: width, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let maxWidth = bounds.width
        var x: CGFloat = bounds.minX
        var y: CGFloat = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.minX + maxWidth {
                x = bounds.minX
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

// MARK: - 成就图鉴网格与卡片

struct AchievementsWallGrid: View {
    @Environment(AppEnvironment.self) private var env
    let items: [AchievementItem]

    private var columns: [GridItem] {
        if env.layout.isMobileLayout {
            return [
                GridItem(.flexible(minimum: 0), spacing: 12, alignment: .top),
                GridItem(.flexible(minimum: 0), spacing: 12, alignment: .top)
            ]
        }
        return [
            GridItem(.adaptive(minimum: 180), spacing: 14, alignment: .top)
        ]
    }

    var body: some View {
        LazyVGrid(columns: columns, alignment: .leading, spacing: 14) {
            ForEach(items) { item in
                AchievementsWallCard(item: item)
            }
        }
    }
}

struct AchievementsWallCard: View {
    @Environment(AppEnvironment.self) private var env
    let item: AchievementItem

    var body: some View {
        let palette = env.theme.palette
        let unlocked = item.isUnlocked
        let radius: CGFloat = palette.isWarm ? 16 : 12
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        AchievementsPaperCard(padding: 16, cornerRadius: 12) {
            VStack(alignment: .leading, spacing: 0) {
                Text(item.icon ?? "")
                    .font(.system(size: 30))
                    .lineLimit(1)
                Text(AchievementCatalog.name(for: item.code))
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .padding(.top, 8)
                    .padding(.bottom, 4)
                Text(AchievementCatalog.desc(for: item.code))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(3)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Spacer(minLength: 10)
                if unlocked {
                    HStack(alignment: .center, spacing: 8) {
                        TagChip(
                            text: "+\(item.score ?? 0)",
                            tint: palette.green,
                            wash: palette.green.opacity(0.08)
                        )
                        Spacer(minLength: 0)
                        Text("\(AchievementMath.unlockDate(item.unlockedAt)) 解锁")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                } else {
                    AchievementsProgressBar(
                        percent: AchievementMath.progressPercent(item),
                        height: 4,
                        palette: palette
                    )
                    .padding(.top, 0)
                    Text("\(item.progress ?? 0)/\(item.threshold ?? 0)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .trailing)
                        .padding(.top, 4)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 126, alignment: .topLeading)
        }
        .overlay {
            if unlocked {
                shape.strokeBorder(palette.brand.opacity(0.28), lineWidth: 1)
            }
        }
            .opacity(unlocked ? 1 : 0.65)
        .saturation(unlocked ? 1 : 0.15)
    }
}

// MARK: - 家庭成就榜

struct AchievementsRankingTable: View {
    @Environment(AppEnvironment.self) private var env
    let ranking: [AchievementRankingRow]

    private let colRank: CGFloat = 64
    private let colMember: CGFloat = 160
    private let colUnlocked: CGFloat = 110
    private let colScore: CGFloat = 110
    private let horizontalPadding: CGFloat = 12

    private var myUserId: Int64? { env.session.user?.id }

    private func isMe(_ row: AchievementRankingRow) -> Bool {
        guard let myUserId, let rowId = row.userId else { return false }
        return rowId == myUserId
    }

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        Group {
            if env.layout.isMobileLayout {
                ScrollView(.horizontal, showsIndicators: true) {
                    VStack(spacing: 0) {
                        headerRow(palette: palette, flexibleMember: false)
                        ForEach(Array(ranking.enumerated()), id: \.offset) { index, row in
                            dataRow(row, index: index, palette: palette, flexibleMember: false)
                        }
                    }
                    .frame(width: tableWidth, alignment: .leading)
                }
            } else {
                VStack(spacing: 0) {
                    headerRow(palette: palette, flexibleMember: true)
                    ForEach(Array(ranking.enumerated()), id: \.offset) { index, row in
                        dataRow(row, index: index, palette: palette, flexibleMember: true)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .modifier(AchievementsConditionalShadow(palette: palette))
    }

    private var tableWidth: CGFloat {
        colRank + colMember + colUnlocked + colScore + horizontalPadding * 2
    }

    private func headerRow(palette: ThemePalette, flexibleMember: Bool) -> some View {
        HStack(spacing: 0) {
            headerCell("名次", width: colRank, palette: palette)
            headerCell("成员", width: flexibleMember ? nil : colMember, minWidth: 160, palette: palette)
            headerCell("解锁数", width: colUnlocked, palette: palette)
            headerCell("成就分", width: colScore, palette: palette)
        }
        .padding(.horizontal, horizontalPadding)
        .padding(.vertical, 10)
        .background(palette.cardSecondary.opacity(0.55))
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
    }

    @ViewBuilder
    private func headerCell(_ text: String, width: CGFloat?, minWidth: CGFloat? = nil, palette: ThemePalette) -> some View {
        let label = Text(text)
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(palette.textSecondary)
            .lineLimit(1)
        if let width {
            label
                .padding(.vertical, 2)
                .padding(.horizontal, 6)
                .frame(width: width, alignment: .leading)
        } else {
            label
                .padding(.vertical, 2)
                .padding(.horizontal, 6)
                .frame(minWidth: minWidth ?? 0, maxWidth: .infinity, alignment: .leading)
        }
    }

    private func dataRow(_ row: AchievementRankingRow, index: Int, palette: ThemePalette, flexibleMember: Bool) -> some View {
        let stripe = index % 2 == 1
        let me = isMe(row)
        let weight: Font.Weight = me ? .semibold : .regular
        return HStack(spacing: 0) {
            Text("\(index + 1)")
                .font(.system(size: 13, weight: weight))
                .foregroundStyle(palette.text)
                .padding(.horizontal, 6)
                .padding(.vertical, 2)
                .frame(width: colRank, alignment: .leading)

            HStack(spacing: 6) {
                Text(row.name ?? "")
                    .font(.system(size: 13, weight: weight))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                if me {
                    TagChip(text: "我", tint: palette.brand, wash: palette.brand.opacity(0.08))
                        .opacity(0.8)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .frame(width: flexibleMember ? nil : colMember, alignment: .leading)
            .frame(minWidth: flexibleMember ? 160 : nil, maxWidth: flexibleMember ? .infinity : nil, alignment: .leading)

            Text("\(row.unlocked ?? 0)")
                .font(.system(size: 13, weight: weight))
                .foregroundStyle(palette.text)
                .padding(.horizontal, 6)
                .padding(.vertical, 2)
                .frame(width: colUnlocked, alignment: .leading)

            Text("\(row.score ?? 0)")
                .font(.system(size: 13, weight: weight))
                .foregroundStyle(palette.text)
                .padding(.horizontal, 6)
                .padding(.vertical, 2)
                .frame(width: colScore, alignment: .leading)
        }
        .padding(.horizontal, horizontalPadding)
        .padding(.vertical, 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(stripe ? palette.cardSecondary.opacity(0.42) : Color.clear)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.line == .clear ? palette.border : palette.line)
                .frame(height: 1)
        }
    }
}

private struct AchievementsConditionalShadow: ViewModifier {
    let palette: ThemePalette

    func body(content: Content) -> some View {
        if palette.isWarm {
            content.warmStandardShadow(palette)
        } else {
            content
        }
    }
}

// MARK: - 标签页(对应 Web `el-tabs`)

struct AchievementsTabEntry: Identifiable {
    let id: AchievementsTab
    let title: String
}

struct AchievementsTabBar: View {
    @Environment(AppEnvironment.self) private var env
    let tabs: [AchievementsTabEntry]
    @Binding var selection: AchievementsTab

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach(tabs) { tab in
                    let active = selection == tab.id
                    Button {
                        withAnimation(.easeInOut(duration: 0.16)) {
                            selection = tab.id
                        }
                    } label: {
                        Text(tab.title)
                            .font(.system(size: 14, weight: active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brand : palette.textSecondary)
                            .padding(.horizontal, 4)
                            .padding(.vertical, 10)
                            .overlay(alignment: .bottom) {
                                Rectangle()
                                    .fill(active ? palette.brand : Color.clear)
                                    .frame(height: 2)
                            }
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(active ? .isSelected : [])
                }
                Spacer(minLength: 0)
            }
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
        .padding(.horizontal, 4)
    }
}

// MARK: - 提示与空态

struct AchievementsHintText: View {
    @Environment(AppEnvironment.self) private var env
    let text: String

    var body: some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(env.theme.palette.textSecondary)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct AchievementsEmptyBlock: View {
    @Environment(AppEnvironment.self) private var env
    let icon: String
    let message: String

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        EmptyStateView(icon: icon, title: message)
            .frame(maxWidth: .infinity)
            .background {
                if palette.isWarm {
                    WarmPaperSurfaceBackground(palette: palette)
                } else {
                    palette.card
                }
            }
            .clipShape(shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }
}

// MARK: - 桌面端轻提示(手机端走全局 toast)

struct AchievementsToastOverlay: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let text: String?
    let style: MobileToastStyle

    func body(content: Content) -> some View {
        content.overlay(alignment: .top) {
            if let text, !env.layout.isMobileLayout {
                let palette = env.theme.palette
                let tint: Color = {
                    switch style {
                    case .success: return palette.green
                    case .warning: return palette.warning
                    case .error: return palette.danger
                    default: return palette.textSecondary
                    }
                }()
                Text(text)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(palette.card, in: Capsule())
                    .overlay(Capsule().strokeBorder(tint.opacity(0.5), lineWidth: 1))
                    .shadow(color: Color.black.opacity(0.12), radius: 12, y: 4)
                    .padding(.top, 8)
                    .padding(.horizontal, 16)
                    .transition(.opacity)
            }
        }
    }
}

extension View {
    func achievementsToast(_ text: String?, style: MobileToastStyle = .normal) -> some View {
        modifier(AchievementsToastOverlay(text: text, style: style))
    }
}
