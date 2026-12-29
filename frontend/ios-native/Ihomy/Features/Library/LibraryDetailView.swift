import SwiftUI
import UIKit

/// 图书详情面板:宽屏右栏与手机弹窗共用同一份内容与按钮逻辑。
/// 对应 Web `LibraryDetail.vue` + `LibraryDetailBody.vue`。
struct LibraryBookDetailPanel: View {
    @Environment(AppEnvironment.self) private var env

    let bookId: Int64
    let categories: [LibraryCategory]
    var onChanged: () -> Void = {}
    var onEdit: ((Int64) -> Void)?

    @State private var book: LibraryBook?
    @State private var borrow: LibraryBorrow?
    @State private var loading = true
    @State private var updating = false
    @State private var downloadBusy = false
    @State private var shareItem: LibraryShareItem?
    @State private var readerBook: LibraryBook?
    @State private var didLoad = false
    @State private var reloadTick = 0

    private var palette: ThemePalette { env.theme.palette }

    private var canEditBook: Bool {
        book?.canEdit(env: env) == true
    }

    private var nextStatus: (value: String, label: String)? {
        guard env.session.isLoggedIn else { return nil }
        switch borrow?.status {
        case "WANT_READ": return ("READING", "开始阅读")
        case "READING": return ("FINISHED", "标为已读")
        case "FINISHED": return ("READING", "重读")
        default: return ("WANT_READ", "想读")
        }
    }

    var body: some View {
        let palette = self.palette
        VStack(alignment: .leading, spacing: 0) {
            if loading && book == nil {
                LoadingBlock()
            } else if let book {
                ScrollView {
                    VStack(alignment: .leading, spacing: 12) {
                        header(book, palette: palette)
                        if let description = book.description, !description.isEmpty {
                            VStack(alignment: .leading, spacing: 6) {
                                sectionLabel("简介", palette: palette)
                                Text(description)
                                    .font(.system(size: 13))
                                    .lineSpacing(5)
                                    .foregroundStyle(palette.text)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            .padding(.top, 12)
                            .overlay(alignment: .top) {
                                Rectangle().fill(palette.border).frame(height: 1)
                            }
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            sectionLabel("所属分类", palette: palette)
                            categoryChips(book, palette: palette)
                        }
                        .padding(.top, 4)
                        footer(book, palette: palette)
                            .padding(.top, 12)
                            .overlay(alignment: .top) {
                                Rectangle().fill(palette.border).frame(height: 1)
                            }
                    }
                    .padding(.bottom, 6)
                }
            } else if !loading {
                VStack(spacing: 10) {
                    EmptyStateView(icon: "book.closed", title: "加载失败")
                    Button("重试") {
                        reloadTick += 1
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 20)
            }
        }
        .task(id: reloadTick) {
            await loadAll()
        }
        .sheet(item: $shareItem) { item in
            LibraryShareSheet(items: [item.url])
        }
        .fullScreenCover(item: $readerBook) { book in
            LibraryReaderView(book: book, categories: categories) {
                reloadTick += 1
                onChanged()
            }
        }
    }

    private func header(_ book: LibraryBook, palette: ThemePalette) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Group {
                if let coverUrl = book.coverUrl, !coverUrl.isEmpty {
                    RemoteImage(path: coverUrl, contentMode: .fit, thumbnail: true)
                } else {
                    ZStack {
                        LinearGradient(
                            colors: [palette.brand.opacity(0.14), palette.brand.opacity(0.04)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                        Image(systemName: "book.closed")
                            .font(.system(size: 34))
                            .foregroundStyle(palette.textSecondary.opacity(0.45))
                    }
                }
            }
            .frame(width: 96, height: 128)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .shadow(color: Color.black.opacity(0.10), radius: 8, x: 0, y: 4)

            VStack(alignment: .leading, spacing: 5) {
                Text(book.title)
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(palette.text)
                    .lineLimit(3)
                    .fixedSize(horizontal: false, vertical: true)
                if let author = book.author, !author.isEmpty {
                    Text(author)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textSecondary)
                }
                HStack(spacing: 8) {
                    if !book.formatUpper.isEmpty {
                        Text(book.formatUpper)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 2)
                            .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                    if !book.sizeText.isEmpty {
                        Text(book.sizeText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary.opacity(0.65))
                    }
                    Text("\(book.viewCount ?? 0) 次浏览")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary.opacity(0.65))
                }
                if !book.tagList.isEmpty {
                    CinemaAudienceFlowLayout(spacing: 6) {
                        ForEach(book.tagList, id: \.self) { tag in
                            Text("#\(tag)")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.brand)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 1)
                                .background(palette.brand.opacity(0.06), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                }
                if !book.dateText.isEmpty {
                    Text(book.dateText)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary.opacity(0.7))
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func sectionLabel(_ text: String, palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(palette.brand)
                .frame(width: 3, height: 14)
            Text(text)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
        }
    }

    private func categoryChips(_ book: LibraryBook, palette: ThemePalette) -> some View {
        var names: [String] = []
        if !book.categoryIds.isEmpty {
            names = book.categoryIds.map { libraryCategoryName($0, categories: categories) }.filter { !$0.isEmpty }
        }
        return Group {
            if names.isEmpty {
                Text("未分类")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary.opacity(0.55))
            } else {
                CinemaAudienceFlowLayout(spacing: 6) {
                    ForEach(names, id: \.self) { name in
                        Text(name)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2)
                            .background(palette.brand.opacity(0.10), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .strokeBorder(palette.brand.opacity(0.16), lineWidth: 1)
                            )
                    }
                }
            }
        }
    }

    private func footer(_ book: LibraryBook, palette: ThemePalette) -> some View {
        CinemaAudienceFlowLayout(spacing: 8) {
            if book.canReadOnline {
                Button("在线阅读") {
                    readerBook = book
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
            if book.canDownload {
                Button(downloadBusy ? "下载中…" : "下载") {
                    download(book)
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(downloadBusy)
            }
            if let nextStatus {
                Button(nextStatus.label) {
                    Task { await setBorrowStatus(nextStatus.value) }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(updating)
            }
            if !book.readOnly { TouchBindButton(kind: "BOOK", id: String(bookId)) }
            if canEditBook {
                Button("编辑") {
                    if let onEdit {
                        onEdit(book.id)
                    }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
        }
    }

    @MainActor
    private func loadAll() async {
        loading = true
        book = nil
        borrow = nil
        if let fetched: LibraryBook = try? await env.api.get("/library/\(bookId)") {
            book = fetched
        }
        if env.session.isLoggedIn, book != nil, let fetchedBorrow: LibraryBorrow = try? await env.api.get("/library/\(bookId)/borrow") {
            borrow = fetchedBorrow
        }
        loading = false
    }

    private func setBorrowStatus(_ status: String) async {
        guard !updating else { return }
        updating = true
        defer { updating = false }
        do {
            let updated: LibraryBorrow = try await env.api.put("/library/\(bookId)/borrow", body: LibraryBorrowRequest(status: status))
            borrow = updated
            let message: String
            switch status {
            case "READING": message = "已记录阅读状态"
            case "FINISHED": message = "已标记为已读完"
            default: message = "保存成功"
            }
            env.showMobileToast(message, style: .success)
            onChanged()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func download(_ book: LibraryBook) {
        guard !downloadBusy else { return }
        downloadBusy = true
        Task {
            do {
                let url = try await libraryDownloadTemporaryFile(env: env, book: book)
                shareItem = LibraryShareItem(url: url)
            } catch {
                env.showMobileToast(apiMessage(error), style: .error)
            }
            downloadBusy = false
        }
    }
}

/// 手机端详情弹窗(640px 宽度风格的底部/全屏弹层)。
struct LibraryBookDetailSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let bookId: Int64
    let categories: [LibraryCategory]
    var onChanged: () -> Void = {}
    var onEdit: ((Int64) -> Void)?

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack {
                Text("详情")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)
            .padding(.bottom, 10)
            Rectangle().fill(palette.border).frame(height: 1)
            LibraryBookDetailPanel(
                bookId: bookId,
                categories: categories,
                onChanged: onChanged,
                onEdit: onEdit
            )
            .padding(.horizontal, 18)
            .padding(.top, 12)
        }
        .background(palette.card.ignoresSafeArea())
    }
}
