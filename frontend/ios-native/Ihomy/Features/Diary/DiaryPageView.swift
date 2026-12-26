import SwiftUI

/// 日记本单页：496 宽的横线纸，正文 18 行/页（28 号等宽字），涂鸦按同一滚动偏移叠加；首页带日期/心情/天气与操作。
struct DiaryPageView: View {
    @Environment(AppEnvironment.self) private var env

    let entry: DiaryItem
    let entryIndex: Int
    let pageIndex: Int
    let isLeft: Bool
    var canEdit: Bool = false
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
    private var textPages: Int { DiaryLayout.textPageCount(for: entry) }
    private var isImagePage: Bool { pageIndex >= textPages && !entry.imagePaths.isEmpty }

    private var paperColor: Color {
        if palette.isWarmDusk { return Color(hex: 0x3A332B) }
        if palette.isWarm { return Color(hex: 0xF7F0DF) }
        return palette.card
    }

    private var inkColor: Color {
        if palette.isWarmDusk { return Color(hex: 0xEFE6D6) }
        if palette.isWarm { return Color(hex: 0x3A2E22) }
        return palette.text
    }

    private var subtleInk: Color {
        inkColor.opacity(0.62)
    }

    private var strokes: [DiaryDoodleStroke] {
        DiaryDoodleData.parse(entry.doodle).strokes
    }

    private var shape: UnevenRoundedRectangle {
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
                .frame(width: paperWidth, height: pageHeight)
                .clipped()
            footer
                .frame(height: footerHeight)
        }
        .frame(width: paperWidth, height: headerHeight + pageHeight + footerHeight)
        .background(paperBackground)
        .clipShape(shape)
        .overlay(shape.strokeBorder(Color.black.opacity(palette.isWarmDusk ? 0.35 : 0.08), lineWidth: 1))
        .overlay(alignment: isLeft ? .trailing : .leading) { spineShadow }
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
                if let mood = DiaryCatalog.mood(entry.mood) {
                    HStack(spacing: 3) {
                        Text(mood.emoji).font(.system(size: 14))
                        Text(mood.label).font(.system(size: 11)).foregroundStyle(subtleInk)
                    }
                }
                if let weather = DiaryCatalog.weather(entry.weather) {
                    HStack(spacing: 3) {
                        Text(weather.emoji).font(.system(size: 14))
                        Text(weather.label).font(.system(size: 11)).foregroundStyle(subtleInk)
                    }
                }
            }
            Spacer(minLength: 0)
            if isFirst {
                HStack(spacing: 4) {
                    if canEdit {
                        pageIconButton("pencil", label: "编辑", action: onEdit)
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
                paperColor
                rulingLines
                marginLine
                if !isBlankOverflow {
                    Text(entry.content ?? "")
                        .font(.system(size: 16, design: .monospaced))
                        .lineSpacing(lineHeight - 19)
                        .foregroundStyle(inkColor)
                        .frame(width: DiaryConstants.contentWidth, alignment: .topLeading)
                        .fixedSize(horizontal: false, vertical: true)
                        .offset(y: -CGFloat(pageIndex) * pageHeight)
                        .padding(.leading, 24)
                        .padding(.top, 8)
                }
                if !strokes.isEmpty && !isBlankOverflow {
                    DiaryDoodleCanvas(strokes: strokes, width: DiaryConstants.contentWidth)
                        .offset(
                            x: 24,
                            y: 8 - CGFloat(pageIndex) * pageHeight
                        )
                }
                if let shared = entry.sharedFrom {
                    Text(DiaryFormat.sharedFromText(shared))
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

    private var isBlankOverflow: Bool {
        // 该条目所有文本/涂鸦页用完后，doodle 页数超出的空白页
        let usedPages = max(DiaryLayout.textPageCount(for: entry), Int(ceil(DiaryDoodleDrawing.extent(strokes) / pageHeight)))
        return pageIndex >= usedPages
    }

    private var rulingLines: some View {
        Canvas { context, size in
            let color = inkColor.opacity(0.06)
            var y: CGFloat = 8 + lineHeight
            while y < size.height {
                var path = Path()
                path.move(to: CGPoint(x: 0, y: y))
                path.addLine(to: CGPoint(x: size.width, y: y))
                context.stroke(path, with: .color(color), lineWidth: 1)
                y += lineHeight
            }
        }
        .allowsHitTesting(false)
    }

    private var marginLine: some View {
        Rectangle()
            .fill(palette.isWarm ? Color(hex: 0xB5533C).opacity(palette.isWarmDusk ? 0.35 : 0.22) : palette.border)
            .frame(width: 1)
            .padding(.leading, 16)
            .frame(maxHeight: .infinity, alignment: .leading)
            .allowsHitTesting(false)
    }

    private var imagePageBody: some View {
        let images = entry.imagePaths
        let pageStart = (pageIndex - textPages) * 4
        let slice = Array(images.dropFirst(pageStart).prefix(4))
        return ZStack {
            paperColor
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
                        .foregroundStyle(palette.accent)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .overlay(RoundedRectangle(cornerRadius: 5).strokeBorder(palette.accent.opacity(0.45), lineWidth: 1))
                }
            }
            Spacer(minLength: 0)
            Text(isFirst ? "· \(entryIndex + 1) ·" : "· ·")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(subtleInk.opacity(0.8))
            Spacer(minLength: 0)
            if isFirst {
                Text("\((entry.content ?? "").count) 字")
                    .font(.system(size: 11))
                    .foregroundStyle(subtleInk.opacity(0.8))
            } else {
                Color.clear.frame(width: 1, height: 1)
            }
        }
        .padding(.horizontal, 24)
    }

    // MARK: - 纸面 / 书脊

    private var paperBackground: some View {
        ZStack {
            paperColor
            if palette.isWarm {
                Image("PaperGrain")
                    .resizable(resizingMode: .tile)
                    .opacity(palette.isWarmDusk ? 0.12 : 0.28)
                    .blendMode(palette.isWarmDusk ? .softLight : .multiply)
            }
        }
    }

    private var spineShadow: some View {
        LinearGradient(
            colors: [Color.black.opacity(0), Color.black.opacity(palette.isWarmDusk ? 0.28 : 0.12), Color.black.opacity(palette.isWarmDusk ? 0.4 : 0.18)],
            startPoint: isLeft ? .leading : .trailing,
            endPoint: isLeft ? .trailing : .leading
        )
        .frame(width: 42)
        .allowsHitTesting(false)
    }
}
