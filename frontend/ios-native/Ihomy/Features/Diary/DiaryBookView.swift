import SwiftUI
import UIKit

/// 日记本：按作者聚合成册，支持单页/双页自适应缩放、翻页、目录、编辑/删除/分享。
struct DiaryBookView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let authorId: String
    var entryId: String? = nil
    var onChanged: () -> Void = {}

    @State private var entries: [DiaryItem] = []
    @State private var pages: [DiaryBookPage] = []
    @State private var pos = 0
    @State private var loadedTarget: String?
    @State private var loading = true
    @State private var errorText: String?
    @State private var refreshToken = 0
    @State private var editingId: String?
    @State private var deleteTarget: DiaryItem?
    @State private var shareText: DiaryShareText?
    @State private var flipDirection = 0

    init(authorId: String, entryId: String? = nil, onChanged: @escaping () -> Void = {}) {
        self.authorId = authorId
        self.entryId = entryId
        self.onChanged = onChanged
    }

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var loggedIn: Bool { env.session.isLoggedIn }
    private var numericAuthor: Int64? { Int64(authorId) }

    var body: some View {
        GeometryReader { geo in
            let available = max(1, geo.size.width - (mobile ? 40 : 64))
            let single = mobile || available < DiaryConstants.spreadWidth * 0.8
            let baseWidth = single ? DiaryConstants.paperWidth : DiaryConstants.spreadWidth
            let scale = min(1, available / baseWidth)
            VStack(spacing: 10) {
                if let errorText {
                    ErrorBanner(message: errorText) { refreshToken += 1 }
                        .padding(.horizontal, 16)
                }
                if loading && entries.isEmpty {
                    Spacer()
                    LoadingBlock()
                    Spacer()
                } else if entries.isEmpty && !loading {
                    Spacer()
                    VStack(spacing: 14) {
                        EmptyStateView(icon: "book.closed", title: "这个日记本还是空的")
                        BlogActionButton(title: "返回", icon: "chevron.left") { dismiss() }
                    }
                    Spacer()
                } else if !pages.isEmpty {
                    ScrollView {
                        VStack(spacing: 18) {
                            bookStage(single: single, scale: scale)
                            bookToolbar(single: single, frameWidth: baseWidth * scale)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.top, mobile ? 8 : 16)
                        .padding(.bottom, 24)
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(authorTitle)
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { refreshToken += 1 }
        .task(id: "\(targetKey)|\(refreshToken)") { await load() }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    refreshToken += 1
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel("刷新")
            }
        }
        .navigationDestination(item: $editingId) { id in
            DiaryEditView(diaryId: id, onSaved: {
                refreshToken += 1
                onChanged()
            })
        }
        .alert("确定删除这篇日记吗？", isPresented: Binding(
            get: { deleteTarget != nil },
            set: { if !$0 { deleteTarget = nil } }
        )) {
            Button("取消", role: .cancel) { deleteTarget = nil }
            Button("删除", role: .destructive) {
                if let target = deleteTarget {
                    deleteTarget = nil
                    Task { await deleteEntry(target) }
                }
            }
        }
        .sheet(item: $shareText) { item in
            DiaryActivityShareSheet(items: [item.text])
        }
    }

    private var targetKey: String {
        "\(env.session.sessionGeneration)|\(authorId)|\(entryId ?? "")"
    }

    private var authorTitle: String {
        if numericAuthor != nil, let name = entries.compactMap({ $0.authorName }).first(where: { !$0.isEmpty }) {
            return "\(name) 的日记本"
        }
        if let uid = env.session.user?.id, uid == numericAuthor {
            return "我的日记本"
        }
        return "日记本"
    }

    // MARK: - 工具栏

    private func bookToolbar(single: Bool, frameWidth: CGFloat) -> some View {
        let total = pages.count
        let (start, end) = pageRange(single: single, total: total)
        let indicator: String
        if start == end {
            indicator = "第 \(start + 1) 页 / 共 \(total) 页"
        } else {
            indicator = "第 \(start + 1)-\(end + 1) 页 / 共 \(total) 页"
        }
        return ViewThatFits(in: .horizontal) {
            HStack(spacing: mobile ? 6 : 14) {
                previousButton(single)
                contentsButton(single)
                pageIndicator(indicator)
                nextButton(single, total)
            }
            .fixedSize(horizontal: true, vertical: false)
            VStack(spacing: 6) {
                HStack(spacing: 6) {
                    previousButton(single)
                    contentsButton(single)
                    nextButton(single, total)
                }
                pageIndicator(indicator)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .frame(maxWidth: min(frameWidth, 620))
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            } else {
                RoundedRectangle(cornerRadius: 12).fill(palette.card)
            }
        }
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.border, lineWidth: 1))
    }

    private func previousButton(_ single: Bool) -> some View {
        Button { goPrev(single: single) } label: {
            HStack(spacing: 4) {
                Image(systemName: "chevron.left")
                Text("上一页")
            }
            .font(.system(size: 12))
            .padding(.horizontal, 9)
            .frame(minHeight: mobile ? 44 : 32)
        }
        .buttonStyle(DiaryPaperButtonStyle(palette: palette))
        .disabled(!canPrev(single: single))
        .opacity(canPrev(single: single) ? 1 : 0.4)
    }

    private func nextButton(_ single: Bool, _ total: Int) -> some View {
        Button { goNext(single: single, total: total) } label: {
            HStack(spacing: 4) {
                Text("下一页")
                Image(systemName: "chevron.right")
            }
            .font(.system(size: 12))
            .padding(.horizontal, 9)
            .frame(minHeight: mobile ? 44 : 32)
        }
        .buttonStyle(DiaryPaperButtonStyle(palette: palette))
        .disabled(!canNext(single: single, total: total))
        .opacity(canNext(single: single, total: total) ? 1 : 0.4)
    }

    private func contentsButton(_ single: Bool) -> some View {
        IhomyMenu("跳转到日记") {
            ForEach(entries.indices, id: \.self) { index in
                let entry = entries[index]
                IhomyMenuButton("\(DiaryFormat.dateLabel(entry)) · \(DiaryLayout.pageCount(for: entry)) 页") {
                    jump(to: DiaryLayout.startPage(of: index, in: entries), single: single)
                }
            }
        } label: {
            Label("目录", systemImage: "book")
                .font(.system(size: 12))
                .padding(.horizontal, 8)
                .frame(minHeight: mobile ? 44 : 32)
        }
        .buttonStyle(DiaryPaperButtonStyle(palette: palette))
    }

    private func pageIndicator(_ title: String) -> some View {
        Text(title)
            .font(.system(size: mobile ? 12 : 13))
            .monospacedDigit()
            .foregroundStyle(palette.textSecondary)
            .lineLimit(1)
    }

    // MARK: - 书页

    private func bookStage(single: Bool, scale: CGFloat) -> some View {
        Group {
            if single {
                singlePageView(scale: scale)
            } else {
                spreadView(scale: scale)
            }
        }
        .id(stageKey(single: single))
        .transition(.asymmetric(
            insertion: .offset(x: CGFloat(flipDirection >= 0 ? 28 : -28)).combined(with: .opacity),
            removal: .offset(x: CGFloat(flipDirection >= 0 ? -28 : 28)).combined(with: .opacity)
        ))
    }

    private func stageKey(single: Bool) -> String {
        single ? "single-\(pos)" : "spread-\(pos / 2)"
    }

    @ViewBuilder
    private func singlePageView(scale: CGFloat) -> some View {
        let page = pages[min(pos, pages.count - 1)]
        scaledPage(page, isLeft: false, scale: scale, single: true)
    }

    @ViewBuilder
    private func spreadView(scale: CGFloat) -> some View {
        let leftIndex = (pos / 2) * 2
        let rightIndex = leftIndex + 1
        HStack(spacing: 10 * scale) {
            if leftIndex < pages.count {
                scaledPage(pages[leftIndex], isLeft: true, scale: scale, single: false)
            } else {
                blankPage(isLeft: true, scale: scale)
            }
            if rightIndex < pages.count {
                scaledPage(pages[rightIndex], isLeft: false, scale: scale, single: false)
            } else {
                blankPage(isLeft: false, scale: scale)
            }
        }
    }

    @ViewBuilder
    private func scaledPage(_ page: DiaryBookPage, isLeft: Bool, scale: CGFloat, single: Bool) -> some View {
        if page.entryIndex >= 0 && page.entryIndex < entries.count {
            let entry = entries[page.entryIndex]
            let canEdit = DiaryFormat.canEdit(entry, session: env.session)
            DiaryPageView(
                entry: entry,
                pageNumber: single ? min(pos + 1, pages.count) : (pos / 2) * 2 + (isLeft ? 1 : 2),
                pageIndex: page.pageIndex,
                isLeft: isLeft && !single,
                single: single,
                canEdit: canEdit,
                canDelete: DiaryFormat.canDelete(entry, session: env.session),
                loggedIn: loggedIn,
                onEdit: { editingId = String(entry.id) },
                onDelete: { deleteTarget = entry },
                onShare: {
                    shareText = DiaryShareText(text: DiaryFormat.shareText(entry, authorId: entry.authorId ?? 0))
                },
                onChatShare: {
                    guard let author = entry.authorId else { return }
                    let text = (entry.content ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    ChatShareDraft.prepare(
                        ChatObjectItem(objType: "DIARY", objId: String(entry.id),
                                       title: text.isEmpty ? "日记" : String(text.prefix(40)),
                                       sub: entry.authorName ?? "", url: "/diary/book/\(author)?entry=\(entry.id)",
                                       cover: "", kindLabel: "日记"),
                        visibility: entry.visibility, env: env
                    )
                }
            )
            .scaleEffect(scale, anchor: .center)
            .frame(
                width: DiaryConstants.paperWidth * scale,
                height: (56 + DiaryConstants.pageHeight + 36) * scale
            )
        } else {
            blankPage(isLeft: isLeft && !single, scale: scale)
        }
    }

    private func blankPage(isLeft: Bool, scale: CGFloat) -> some View {
        let shape: UnevenRoundedRectangle = isLeft
            ? UnevenRoundedRectangle(topLeadingRadius: 14, bottomLeadingRadius: 14, bottomTrailingRadius: 3, topTrailingRadius: 3, style: .continuous)
            : UnevenRoundedRectangle(topLeadingRadius: 3, bottomLeadingRadius: 3, bottomTrailingRadius: 14, topTrailingRadius: 14, style: .continuous)
        return shape
            .fill(palette.card)
            .frame(width: DiaryConstants.paperWidth * scale, height: (56 + DiaryConstants.pageHeight + 36) * scale)
            .overlay(shape.strokeBorder(Color.black.opacity(0.06), lineWidth: 1))
    }

    // MARK: - 翻页

    private func pageRange(single: Bool, total: Int) -> (Int, Int) {
        if single {
            let p = min(pos, max(0, total - 1))
            return (p, p)
        }
        let start = min((pos / 2) * 2, max(0, total - 1))
        return (start, min(start + 1, total - 1))
    }

    private func canPrev(single: Bool) -> Bool {
        single ? pos > 0 : pos >= 2
    }

    private func canNext(single: Bool, total: Int) -> Bool {
        single ? pos < total - 1 : (pos / 2) * 2 + 2 < total
    }

    private func goPrev(single: Bool) {
        guard canPrev(single: single) else { return }
        flipDirection = -1
        withAnimation(.easeInOut(duration: 0.28)) {
            pos = single ? max(0, pos - 1) : max(0, pos - 2)
        }
    }

    private func goNext(single: Bool, total: Int) {
        guard canNext(single: single, total: total) else { return }
        flipDirection = 1
        withAnimation(.easeInOut(duration: 0.28)) {
            pos = single ? min(total - 1, pos + 1) : min(total - 1, (pos / 2) * 2 + 2)
        }
    }

    private func jump(to target: Int, single: Bool) {
        flipDirection = target >= pos ? 1 : -1
        withAnimation(.easeInOut(duration: 0.28)) {
            pos = max(0, min(pages.count - 1, single ? target : (target / 2) * 2))
        }
    }

    // MARK: - 数据

    private func load() async {
        let target = targetKey
        if loadedTarget != target {
            entries = []
            pages = []
            pos = 0
        }
        if entries.isEmpty { loading = true }
        errorText = nil
        do {
            let page: DiaryPage = try await env.api.get("/diary/list", query: [
                URLQueryItem(name: "current", value: "1"),
                URLQueryItem(name: "size", value: "200")
            ])
            let all = page.records ?? []
            var filtered: [DiaryItem]
            if let author = numericAuthor {
                filtered = all.filter { ($0.authorId ?? 0) == author }
            } else {
                filtered = []
            }
            if let entryId, let numericEntry = Int64(entryId), !filtered.contains(where: { $0.id == numericEntry }) {
                if let single: DiaryItem = try? await env.api.get("/diary/\(entryId)") {
                    if numericAuthor == nil || (single.authorId ?? 0) == numericAuthor {
                        filtered.append(single)
                    }
                }
            }
            guard !Task.isCancelled, target == targetKey else { return }
            // 服务端按最新优先返回，与 Web 一致。另查的旧日记按时间插回原位。
            filtered.sort { ($0.createdAt ?? "") > ($1.createdAt ?? "") }
            entries = filtered
            pages = DiaryLayout.bookPages(filtered)
            if loadedTarget != target, let entryId, let requested = Int64(entryId),
               let index = filtered.firstIndex(where: { $0.id == requested }) {
                pos = DiaryLayout.startPage(of: index, in: filtered)
            }
            loadedTarget = target
            if pos >= pages.count { pos = max(0, pages.count - 1) }
        } catch {
            guard !Task.isCancelled, target == targetKey else { return }
            entries = []
            pages = []
            errorText = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
        loading = false
    }

    private func deleteEntry(_ entry: DiaryItem) async {
        do {
            try await env.api.deleteVoid("/diary/\(entry.id)")
            env.showMobileToast("已删除", style: .success)
            onChanged()
            refreshToken += 1
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 私有辅助

private struct DiaryShareText: Identifiable {
    let id = UUID()
    let text: String
}

private struct DiaryPaperButtonStyle: ButtonStyle {
    let palette: ThemePalette
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(palette.textSecondary)
            .background(
                (configuration.isPressed ? palette.cardSecondary : palette.card.opacity(0.85)),
                in: RoundedRectangle(cornerRadius: 8)
            )
            .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
    }
}

private struct DiaryActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
