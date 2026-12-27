import SwiftUI

// MARK: - 纸面卡片(对应 Web `.card.paper-surface`)

struct PointsPaperCard<Content: View>: View {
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

// MARK: - 标签页切换(对应 Web `el-tabs`,沿用原生页下划线风格)

struct PointsTabEntry: Identifiable {
    let id: PointsTab
    let title: String
}

struct PointsTabBar: View {
    @Environment(AppEnvironment.self) private var env
    let tabs: [PointsTabEntry]
    @Binding var selection: PointsTab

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

// MARK: - 签到卡片

struct PointsCheckinCard: View {
    @Environment(AppEnvironment.self) private var env
    let stats: PointsStats
    let checkingIn: Bool
    let onCheckin: () -> Void

    private var balanceText: String {
        "\(stats.balance ?? 0)"
    }

    private var streakText: String {
        "连续签到 \(stats.streak ?? 0) 天"
    }

    private var buttonTitle: String {
        if stats.checkedToday == true { return "今日已签到" }
        return "签到 +\(stats.todayPoints ?? 0)"
    }

    var body: some View {
        let palette = env.theme.palette
        if palette.isWarm {
            warmCard(palette: palette)
        } else {
            gradientCard(palette: palette)
        }
    }

    private func warmCard(palette: ThemePalette) -> some View {
        PointsPaperCard(padding: 0, cornerRadius: 12) {
            HStack(alignment: .center, spacing: 16) {
                infoBlock(palette: palette, onGradient: false)
                Spacer(minLength: 8)
                checkinButton(palette: palette, onGradient: false)
            }
            .padding(.horizontal, 22)
            .padding(.vertical, 18)
        }
    }

    private func gradientCard(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        return HStack(alignment: .center, spacing: 16) {
            infoBlock(palette: palette, onGradient: true)
            Spacer(minLength: 8)
            checkinButton(palette: palette, onGradient: true)
        }
        .padding(.horizontal, 22)
        .padding(.vertical, 18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            LinearGradient(
                colors: [Color(hex: 0xFFB74D), Color(hex: 0xFF8A65)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            ),
            in: shape
        )
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    @ViewBuilder
    private func infoBlock(palette: ThemePalette, onGradient: Bool) -> some View {
        let primary: Color = onGradient ? .white : palette.text
        let secondary: Color = onGradient ? Color.white.opacity(0.9) : palette.textSecondary
        if env.layout.isMobileLayout {
            VStack(alignment: .leading, spacing: 4) {
                balanceRow(primary: primary, secondary: secondary)
                streakLabel(secondary: secondary)
            }
        } else {
            HStack(alignment: .firstTextBaseline, spacing: 28) {
                balanceRow(primary: primary, secondary: secondary)
                streakLabel(secondary: secondary)
            }
        }
    }

    private func balanceRow(primary: Color, secondary: Color) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Text(balanceText)
                .font(.system(size: 32, weight: .bold))
                .foregroundStyle(primary)
            Text("我的积分")
                .font(.system(size: 13))
                .foregroundStyle(secondary)
        }
    }

    private func streakLabel(secondary: Color) -> some View {
        Text(streakText)
            .font(.system(size: 13))
            .foregroundStyle(secondary)
            .lineLimit(1)
            .minimumScaleFactor(0.8)
    }

    private func checkinButton(palette: ThemePalette, onGradient: Bool) -> some View {
        let disabled = stats.checkedToday == true || checkingIn
        let shape = Capsule()
        return Button(action: onCheckin) {
            ZStack {
                Text(buttonTitle)
                    .font(.system(size: 14, weight: .semibold))
                    .opacity(checkingIn ? 0 : 1)
                if checkingIn {
                    ProgressView()
                        .tint(onGradient ? Color(hex: 0xFF8A65) : palette.brandText)
                }
            }
            .foregroundStyle(onGradient ? Color(hex: 0xFF7A45) : palette.brandText)
            .padding(.horizontal, 24)
            .padding(.vertical, 12)
            .frame(minWidth: 112)
            .background(onGradient ? Color.white : palette.brand, in: shape)
            .opacity(disabled ? (stats.checkedToday == true ? 0.55 : 0.75) : 1)
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .accessibilityLabel(buttonTitle)
    }
}

// MARK: - 商品网格与卡片

struct PointsProductGrid: View {
    @Environment(AppEnvironment.self) private var env
    let products: [PointsProduct]
    let isOwner: Bool
    let balance: Int?
    let busyRedeemIds: Set<Int64>
    let onRedeem: (PointsProduct) -> Void
    let onEdit: (PointsProduct) -> Void
    let onOffShelf: (PointsProduct) -> Void

    private var columns: [GridItem] {
        if env.layout.isMobileLayout {
            return [
                GridItem(.flexible(minimum: 0), spacing: 12, alignment: .top),
                GridItem(.flexible(minimum: 0), spacing: 12, alignment: .top)
            ]
        }
        return [
            GridItem(.adaptive(minimum: 180), spacing: 16, alignment: .top)
        ]
    }

    var body: some View {
        LazyVGrid(columns: columns, alignment: .leading, spacing: env.layout.isMobileLayout ? 12 : 16) {
            ForEach(products) { product in
                PointsProductCard(
                    product: product,
                    isOwner: isOwner,
                    canRedeem: busyRedeemIds.isEmpty && product.canRedeem(balance: balance),
                    busy: busyRedeemIds.contains(product.id),
                    onRedeem: { onRedeem(product) },
                    onEdit: { onEdit(product) },
                    onOffShelf: { onOffShelf(product) }
                )
            }
        }
    }
}

struct PointsProductCard: View {
    @Environment(AppEnvironment.self) private var env
    let product: PointsProduct
    let isOwner: Bool
    let canRedeem: Bool
    let busy: Bool
    let onRedeem: () -> Void
    let onEdit: () -> Void
    let onOffShelf: () -> Void

    var body: some View {
        let palette = env.theme.palette
        PointsPaperCard(padding: 0, cornerRadius: 14) {
            VStack(spacing: 0) {
                Text(product.displayIcon)
                    .font(.system(size: 36))
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                Text(product.name)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .padding(.top, 8)
                    .padding(.bottom, 4)
                Text("\(product.points) 积分")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.warning)
                if product.perLimitValue > 0 {
                    Text("已兑 \(product.redeemedValue)/\(product.perLimitValue) 次")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.top, 2)
                }
                if !product.isEnabled {
                    Text("已下架")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.top, 2)
                }
                Spacer(minLength: 0)
                HStack(spacing: 8) {
                    Button(action: onRedeem) {
                        ZStack {
                            Text("兑换")
                                .opacity(busy ? 0 : 1)
                            if busy {
                                ProgressView()
                                    .controlSize(.mini)
                                    .tint(palette.brandText)
                            }
                        }
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    .disabled(!canRedeem || busy)
                    .opacity(canRedeem || busy ? 1 : 0.55)
                    .accessibilityLabel("兑换")

                    if isOwner {
                        Button(action: onEdit) {
                            Image(systemName: "pencil")
                                .font(.system(size: 13, weight: .medium))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 28, height: 28)
                                .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("编辑")
                        .help("编辑")

                        Button(action: onOffShelf) {
                            Text("下架")
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(palette.danger)
                                .padding(.vertical, 6)
                                .padding(.horizontal, 4)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("下架")
                    }
                }
                .padding(.top, 12)
            }
            .padding(18)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
    }
}

// MARK: - 兑换记录表

struct PointsOrdersTable: View {
    @Environment(AppEnvironment.self) private var env
    let orders: [PointsOrder]
    let isOwner: Bool
    let busyIds: Set<Int64>
    let onTaken: (PointsOrder) -> Void

    private let colProduct: CGFloat = 160
    private let colRedeemer: CGFloat = 100
    private let colSpent: CGFloat = 100
    private let colTime: CGFloat = 170
    private let colStatus: CGFloat = 120
    private let colActions: CGFloat = 80
    private let horizontalPadding: CGFloat = 12

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        Group {
            if env.layout.isMobileLayout {
                ScrollView(.horizontal, showsIndicators: true) {
                    VStack(spacing: 0) {
                        headerRow(palette: palette, flexibleProduct: false)
                        ForEach(Array(orders.enumerated()), id: \.element.id) { index, order in
                            row(order, index: index, palette: palette, flexibleProduct: false)
                        }
                    }
                    .frame(width: tableWidth, alignment: .leading)
                }
            } else {
                VStack(spacing: 0) {
                    headerRow(palette: palette, flexibleProduct: true)
                    ForEach(Array(orders.enumerated()), id: \.element.id) { index, order in
                        row(order, index: index, palette: palette, flexibleProduct: true)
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
        .modifier(PointsConditionalShadow(palette: palette))
    }

    private var tableWidth: CGFloat {
        let fixed = colProduct + colTime + colStatus
        let ownerCols = isOwner ? (colRedeemer + colSpent + colActions) : colSpent
        return fixed + ownerCols + horizontalPadding * 2
    }

    private func headerRow(palette: ThemePalette, flexibleProduct: Bool) -> some View {
        HStack(spacing: 0) {
            headerCell("商品名", width: flexibleProduct ? nil : colProduct, minWidth: 120, palette: palette)
            if isOwner {
                headerCell("兑换人", width: colRedeemer, palette: palette)
            }
            headerCell("消耗积分", width: colSpent, palette: palette)
            headerCell("时间", width: colTime, palette: palette)
            headerCell("状态", width: colStatus, palette: palette)
            if isOwner {
                headerCell("操作", width: colActions, palette: palette)
            }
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

    private func row(_ order: PointsOrder, index: Int, palette: ThemePalette, flexibleProduct: Bool) -> some View {
        let stripe = index % 2 == 1
        return HStack(spacing: 0) {
            cell(Text(order.productName ?? ""), palette: palette)
                .frame(width: flexibleProduct ? nil : colProduct, alignment: .leading)
                .frame(minWidth: flexibleProduct ? 120 : nil, maxWidth: flexibleProduct ? .infinity : nil, alignment: .leading)
            if isOwner {
                cell(Text(order.nickname ?? "未知成员"), palette: palette)
                    .frame(width: colRedeemer, alignment: .leading)
            }
            cell(Text("\(order.pointsSpent ?? 0)"), palette: palette)
                .frame(width: colSpent, alignment: .leading)
            cell(Text(PointsFormat.orderTime(order.createdAt)), palette: palette)
                .frame(width: colTime, alignment: .leading)
            statusCell(order, palette: palette)
                .frame(width: colStatus, alignment: .leading)
            if isOwner {
                actionCell(order, palette: palette)
                    .frame(width: colActions, alignment: .leading)
            }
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

    private func cell(_ text: Text, palette: ThemePalette) -> some View {
        text
            .font(.system(size: 13))
            .foregroundStyle(palette.text)
            .lineLimit(1)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
    }

    @ViewBuilder
    private func statusCell(_ order: PointsOrder, palette: ThemePalette) -> some View {
        let label = order.isRedeemed ? "已核销" : "待核销"
        let tint = order.isRedeemed ? palette.green : palette.warning
        TagChip(text: label, tint: tint, wash: tint.opacity(0.12))
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
    }

    @ViewBuilder
    private func actionCell(_ order: PointsOrder, palette: ThemePalette) -> some View {
        if !order.isRedeemed {
            let busy = busyIds.contains(order.id)
            Button {
                onTaken(order)
            } label: {
                if busy {
                    ProgressView()
                        .controlSize(.mini)
                        .tint(palette.brand)
                        .frame(width: 28, height: 28)
                } else {
                    Image(systemName: "checkmark.circle")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .frame(width: 28, height: 28)
                }
            }
            .buttonStyle(.plain)
            .disabled(busy)
            .accessibilityLabel("核销")
            .help("核销")
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
        } else {
            Text("")
                .frame(width: 0, height: 0)
                .padding(.horizontal, 6)
        }
    }
}

private struct PointsConditionalShadow: ViewModifier {
    let palette: ThemePalette

    func body(content: Content) -> some View {
        if palette.isWarm {
            content.warmStandardShadow(palette)
        } else {
            content
        }
    }
}

// MARK: - 空态与加载失败

struct PointsEmptyBlock: View {
    @Environment(AppEnvironment.self) private var env
    let icon: String
    let message: String

    var body: some View {
        EmptyStateView(icon: icon, title: message)
            .background {
                if env.theme.palette.isWarm {
                    WarmPaperSurfaceBackground(palette: env.theme.palette)
                } else {
                    env.theme.palette.card
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: env.theme.palette.isWarm ? 16 : 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: env.theme.palette.isWarm ? 16 : 14, style: .continuous)
                    .strokeBorder(env.theme.palette.border, lineWidth: 1)
            )
    }
}

struct PointsLoadErrorBlock: View {
    @Environment(AppEnvironment.self) private var env
    let onRetry: () -> Void

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 8) {
            Text("加载失败")
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            Button("重试", action: onRetry)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.brand)
                .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 36)
        .padding(.horizontal, 20)
    }
}

// MARK: - 桌面端轻提示(手机端走全局 toast)

struct PointsToastOverlay: ViewModifier {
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
    func pointsToast(_ text: String?, style: MobileToastStyle = .normal) -> some View {
        modifier(PointsToastOverlay(text: text, style: style))
    }
}
