import SwiftUI

/// 日记本单页：496 宽的横线纸，正文 18 行/页（28 号等宽字），涂鸦按同一滚动偏移叠加；首页带日期/心情/天气与操作。
struct DiaryPageView: View {
    @Environment(AppEnvironment.self) private var env

    let entry: DiaryItem
    let pageNumber: Int
    let pageIndex: Int
    let isLeft: Bool
    var single: Bool = false
    var canEdit: Bool = false
    var canDelete: Bool = false
    var loggedIn: Bool = false
    var onEdit: () -> Void = {}
    var onDelete: () -> Void = {}
    var onShare: () -> Void = {}
    var onChatShare: () -> Void = {}

    private let paperWidth: CGFloat = DiaryConstants.paperWidth
    private let pageHeight: CGFloat = DiaryConstants.pageHeight
    private let lineHeight: CGFloat = DiaryConstants.lineHeight
    private let headerHeight: CGFloat = 56
    private let footerHeight: CGFloat = 36

    private var palette: ThemePalette { env.theme.palette }
    private var isFirst: Bool { pageIndex == 0 }
    private var textPages: Int { DiaryLayout.paperCount(for: entry) }
    private var isImagePage: Bool { pageIndex >= textPages && !entry.imagePaths.isEmpty }

    private var inkColor: Color { palette.text }
    private var subtleInk: Color { palette.textSecondary }

    private var strokes: [DiaryDoodleStroke] {
        DiaryDoodleData.parse(entry.doodle).strokes
    }

    private var shape: UnevenRoundedRectangle {
        if single {
            return UnevenRoundedRectangle(topLeadingRadius: 14, bottomLeadingRadius: 14, bottomTrailingRadius: 14, topTrailingRadius: 14)
        }
        if isLeft {
            return UnevenRoundedRectangle(topLeadingRadius: 14, bottomLeadingRadius: 14, bottomTrailingRadius: 3, topTrailingRadius: 3, style: .continuous)
        }
        return UnevenRoundedRectangle(topLeadingRadius: 3, bottomLeadingRadius: 3, bottomTrailingRadius: 14, topTrailingRadius: 14, style: .continuous)
    }

    var body: some View {
        VStack(spacing: 0) {
            header
                .frame(height: headerHeight)
            bodyArea
                .frame(width: paperWidth, height: pageHeight, alignment: .topLeading)
                .clipped()
            footer
                .frame(height: footerHeight)
        }
        .frame(width: paperWidth, height: headerHeight + pageHeight + footerHeight)
        .background(DiaryPaperBackground(palette: palette))
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .overlay(alignment: isLeft ? .trailing : .leading) { if !single { spineShadow } }
        .shadow(color: Color.black.opacity(palette.isWarmDusk ? 0.45 : 0.16), radius: 18, x: 0, y: 8)
    }

    // MARK: - 页眉

    private var header: some View {
        HStack(spacing: 10) {
            if isFirst {
                VStack(alignment: .leading, spacing: 1) {
                    Text(DiaryFormat.dateLabel(entry))
                        .font(.system(size: 13, weight: .semibold, design: .monospaced))
                        .foregroundStyle(inkColor)
                    Text(entry.timeKey.isEmpty ? "—" : entry.timeKey)
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundStyle(subtleInk)
                }
                Spacer(minLength: 4)
                VStack(alignment: .leading, spacing: 2) {
                    let mood = DiaryCatalog.mood(entry.mood)
                    let weather = DiaryCatalog.weather(entry.weather)
                    detailLine(mood?.emoji ?? "😊", mood?.label ?? "心情")
                    detailLine(weather?.emoji ?? "☀️", weather?.label ?? "天气")
                }
            }
            Spacer(minLength: 0)
            if isFirst {
                HStack(spacing: 4) {
                    if canEdit {
                        pageIconButton("pencil", label: "编辑", action: onEdit)
                    }
                    if canDelete {
                        pageIconButton("trash", label: "删除", tint: palette.danger, action: onDelete)
                    }
                    if loggedIn {
                        if ChatShareDraft.canShare(entry.visibility), entry.authorId != nil {
                            pageIconButton("bubble.left.and.bubble.right", label: "分享到聊天", action: onChatShare)
                        }
                        pageIconButton("square.and.arrow.up", label: "分享", action: onShare)
                    }
                }
            }
        }
        .padding(.horizontal, 24)
        .padding(.top, 8)
        .frame(maxHeight: .infinity, alignment: .center)
    }

    private func detailLine(_ icon: String, _ label: String) -> some View {
        HStack(spacing: 4) {
            Text(icon).font(.system(size: 16))
            Text(label).font(.system(size: 12)).foregroundStyle(inkColor)
        }
        .frame(width: 80, height: 23, alignment: .leading)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.brand.opacity(0.21)).frame(height: 1)
        }
    }

    private func pageIconButton(_ icon: String, label: String, tint: Color? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(tint ?? subtleInk)
                .frame(width: 28, height: 28)
                .background(inkColor.opacity(0.06), in: RoundedRectangle(cornerRadius: 7))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    // MARK: - 正文区

    @ViewBuilder
    private var bodyArea: some View {
        if isImagePage {
            imagePageBody
        } else {
            ZStack(alignment: .topLeading) {
                DiaryPaperLines(palette: palette)
                if pageIndex < DiaryLayout.textPageCount(for: entry) {
                    Text(entry.content ?? "")
                        .font(.system(size: 16, design: .monospaced))
                        .lineSpacing(lineHeight - 19)
                        .foregroundStyle(inkColor)
                        .frame(width: DiaryConstants.contentWidth, alignment: .topLeading)
                        .fixedSize(horizontal: false, vertical: true)
                        .offset(y: -CGFloat(pageIndex) * pageHeight)
                        .padding(.leading, 24)
                        .padding(.top, 4)
                }
                if !strokes.isEmpty {
                    DiaryDoodleCanvas(strokes: strokes, width: paperWidth)
                        .offset(y: -CGFloat(pageIndex) * pageHeight)
                }
                if entry.sharedFrom != nil {
                    Text(DiaryFormat.sharedFromText(entry))
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(palette.accent)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(palette.accent.opacity(0.12), in: RoundedRectangle(cornerRadius: 5))
                        .padding(8)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                }
                if entry.readOnly == true {
                    Text("只读")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(palette.accent)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(palette.accent.opacity(0.12), in: RoundedRectangle(cornerRadius: 5))
                        .padding(8)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                }
            }
        }
    }

    private var imagePageBody: some View {
        let images = entry.imagePaths
        let pageStart = (pageIndex - textPages) * 4
        let slice = Array(images.dropFirst(pageStart).prefix(4))
        return ZStack {
            if slice.isEmpty {
                EmptyView()
            } else {
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                    ForEach(slice.indices, id: \.self) { index in
                        RemoteImage(path: slice[index], contentMode: .fill, thumbnail: true)
                            .frame(width: 214, height: 220)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                }
                .padding(20)
            }
        }
    }

    // MARK: - 页脚

    private var footer: some View {
        HStack(spacing: 8) {
            if isFirst {
                if entry.visibility == "PRIVATE" {
                    Text("仅自己")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(subtleInk)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .overlay(RoundedRectangle(cornerRadius: 5).strokeBorder(subtleInk.opacity(0.35), lineWidth: 1))
                } else if entry.visibility == "PUBLIC" {
                    Text("公开")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(publicInk)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(publicInk.opacity(0.1), in: RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(publicInk.opacity(0.15), lineWidth: 1))
                }
            }
            Spacer(minLength: 0)
            Text("· \(pageNumber) ·")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(subtleInk.opacity(0.8))
            Spacer(minLength: 0)
            if isFirst {
                Text("\((entry.content ?? "").utf16.count) 字")
                    .font(.system(size: 11))
                    .foregroundStyle(subtleInk.opacity(0.8))
            } else {
                Color.clear.frame(width: 1, height: 1)
            }
        }
        .padding(.horizontal, 24)
    }

    // MARK: - 纸面 / 书脊

    private var publicInk: Color {
        env.theme.mode == .dusk ? Color(hex: 0x7DBA7D) : Color(hex: 0x6B9B6B)
    }

    private var spineShadow: some View {
        LinearGradient(
            colors: [.clear, env.theme.mode == .dusk ? Color.black.opacity(0.2) : Color(hex: 0x3A2E22).opacity(0.08)],
            startPoint: isLeft ? .leading : .trailing,
            endPoint: isLeft ? .trailing : .leading
        )
        .frame(width: 42)
        .allowsHitTesting(false)
    }
}
