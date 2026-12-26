import SwiftUI

// MARK: - 类型筛选 chip 的换行布局(对应 Web `.shared-chips` flex-wrap)

struct SharedThingsFlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = max(proposal.width ?? 320, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxX: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            maxX = max(maxX, x + size.width)
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(width: maxX, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let width = max(bounds.width, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: bounds.minX + x, y: bounds.minY + y),
                anchor: .topLeading,
                proposal: ProposedViewSize(width: size.width, height: size.height)
            )
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

// MARK: - 类型 chip

/// 对应 Web `.shared-chip`:胶囊描边、激活用主色底 + 卡片色文字,计数 12px 透明度 0.7。
struct SharedThingsTypeChip: View {
    @Environment(AppEnvironment.self) private var env
    let type: String
    let count: Int
    let active: Bool
    let action: () -> Void

    @State private var hovering = false

    var body: some View {
        let palette = env.theme.palette
        let shape = Capsule()
        let label = SharedThingsCatalog.typeLabel(type)
        Button(action: action) {
            HStack(spacing: 6) {
                Text(label)
                    .font(.system(size: 13))
                Text("\(count)")
                    .font(.system(size: 12))
                    .opacity(0.7)
            }
            .foregroundStyle(active ? palette.brandText : palette.text)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(active ? palette.brand : palette.card, in: shape)
            .overlay(
                shape.strokeBorder(
                    active ? palette.brand : (hovering ? palette.brand : palette.border),
                    lineWidth: 1
                )
            )
            .contentShape(shape)
        }
        .buttonStyle(.plain)
        .onHover { inside in
            hovering = inside
        }
        .animation(.easeOut(duration: 0.15), value: hovering)
        .accessibilityLabel("\(label)，\(count)")
        .accessibilityAddTraits(active ? [.isSelected] : [])
    }
}

// MARK: - 内容卡片

/// 对应 Web `.shared-card`:上方封面(118 / 窄屏 96)、下方标题 + 两行摘要 + 来源/时间。
/// 指针悬停时按 Web hover 上移 2px 并出现 0 8px 18px 阴影。
struct SharedThingsCard: View {
    @Environment(AppEnvironment.self) private var env
    let item: SharedThingsItem
    let coverHeight: CGFloat

    @State private var hovering = false

    var body: some View {
        let palette = env.theme.palette
        let radius: CGFloat = env.theme.theme == .liquid ? 18 : 10
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        VStack(alignment: .leading, spacing: 0) {
            cover(palette: palette)
            info(palette: palette)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .contentShape(shape)
        .offset(y: hovering ? -2 : 0)
        .shadow(color: hovering ? Color.black.opacity(0.08) : Color.clear, radius: 9, x: 0, y: 8)
        .animation(.easeOut(duration: 0.15), value: hovering)
        .onHover { inside in
            hovering = inside
        }
        .zIndex(hovering ? 1 : 0)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func cover(palette: ThemePalette) -> some View {
        if let coverUrl = item.coverUrl, !coverUrl.isEmpty {
            RemoteImage(path: coverUrl, contentMode: .fill, thumbnail: true)
                .frame(maxWidth: .infinity)
                .frame(height: coverHeight)
                .clipped()
                .accessibilityHidden(true)
        } else {
            ZStack {
                palette.cardSecondary
                Text(SharedThingsCatalog.typeLabel(item.type))
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
            .frame(maxWidth: .infinity)
            .frame(height: coverHeight)
            .accessibilityHidden(true)
        }
    }

    private func info(palette: ThemePalette) -> some View {
        let timeText = SharedThingsFormat.relativeTime(item.displayTimeRaw)
        return VStack(alignment: .leading, spacing: 0) {
            Text(item.displayTitle)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .truncationMode(.tail)
                .frame(maxWidth: .infinity, alignment: .leading)

            if let summary = item.displaySummary {
                Text(summary)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(2)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, 4)
            }

            HStack(alignment: .center, spacing: 8) {
                Text("来自 \(item.sourceName)")
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if !timeText.isEmpty {
                    Text(timeText)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
            }
            .font(.system(size: 11))
            .foregroundStyle(palette.textSecondary)
            .padding(.top, 8)
        }
        .padding(.top, 10)
        .padding(.horizontal, 12)
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - 分页条

/// 对应 Web `el-pagination small layout="prev, pager, next"`:仅上一页 / 页码 / 下一页,不展示总数。
struct SharedThingsPagerView: View {
    @Environment(AppEnvironment.self) private var env
    let page: Int
    let total: Int
    let size: Int
    let onSelect: (Int) -> Void

    private var pageCount: Int {
        let pageSize = max(1, size)
        return max(1, (total + pageSize - 1) / pageSize)
    }

    var body: some View {
        let palette = env.theme.palette
        let slots = SharedThingsPager.slots(current: page, pageCount: pageCount)
        let itemWidth: CGFloat = 26
        HStack(spacing: 2) {
            arrow(
                systemName: "chevron.left",
                label: "上一页",
                enabled: page > 1,
                width: itemWidth,
                palette: palette
            ) {
                onSelect(page - 1)
            }
            ForEach(slots) { slot in
                slotView(slot, width: itemWidth, palette: palette)
            }
            arrow(
                systemName: "chevron.right",
                label: "下一页",
                enabled: page < pageCount,
                width: itemWidth,
                palette: palette
            ) {
                onSelect(page + 1)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func arrow(
        systemName: String,
        label: String,
        enabled: Bool,
        width: CGFloat,
        palette: ThemePalette,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(enabled ? palette.textSecondary : palette.textTertiary.opacity(0.55))
                .frame(width: width, height: 28)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .accessibilityLabel(label)
    }

    @ViewBuilder
    private func slotView(_ slot: SharedThingsPagerSlot, width: CGFloat, palette: ThemePalette) -> some View {
        switch slot {
        case .page(let target):
            Button {
                guard target != page else { return }
                onSelect(target)
            } label: {
                Text("\(target)")
                    .font(.system(size: 13, weight: target == page ? .semibold : .regular))
                    .foregroundStyle(target == page ? palette.brand : palette.text)
                    .frame(width: width, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("第 \(target) 页")
            .accessibilityAddTraits(target == page ? [.isSelected] : [])

        case .morePrev, .moreNext:
            let target = SharedThingsPager.quickTarget(slot, current: page, pageCount: pageCount) ?? page
            Button {
                guard target != page else { return }
                onSelect(target)
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: width, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(slot == .morePrev ? "向前翻页" : "向后翻页")
        }
    }
}
