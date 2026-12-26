import SwiftUI

private struct DiaryShelf {
    let authorId: Int64
    let authorName: String
    let items: [DiaryItem]
    let latest: DiaryItem?
}

/// 日记列表（书架）：按作者聚合，每位家人一本手账，按最近记录排序。
struct DiaryListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [DiaryItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var refreshToken = 0
    @State private var route: DiaryListRoute?

    private var mobile: Bool { env.layout.isMobileLayout }

    private var shelves: [DiaryShelf] {
        var grouped: [Int64: [DiaryItem]] = [:]
        for item in items {
            grouped[item.authorId ?? 0, default: []].append(item)
        }
        return grouped.map { authorId, list in
            let sorted = list.sorted { ($0.createdAt ?? "") > ($1.createdAt ?? "") }
            let latest = sorted.first
            var name = sorted.compactMap { $0.authorName }.first(where: { !$0.isEmpty }) ?? ""
            if name.isEmpty {
                if let uid = env.session.user?.id, uid == authorId {
                    name = env.session.user?.displayName ?? "我"
                } else {
                    name = authorId == 0 ? "家人" : "家人 \(authorId)"
                }
            }
            return DiaryShelf(authorId: authorId, authorName: name, items: sorted, latest: latest)
        }
        .sorted { ($0.latest?.createdAt ?? "") > ($1.latest?.createdAt ?? "") }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { refreshToken += 1 }
                }
                if loading && items.isEmpty {
                    LoadingBlock().padding(.top, 60)
                } else if items.isEmpty {
                    VStack(spacing: 12) {
                        EmptyStateView(icon: "book.closed", title: "还没有日记")
                        if env.session.isLoggedIn {
                            BlogActionButton(title: "写日记", icon: "square.and.pencil", primary: true) {
                                route = .edit(nil)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 50)
                } else {
                    LazyVGrid(
                        columns: mobile
                            ? Array(repeating: GridItem(.flexible(), spacing: 18, alignment: .top), count: 2)
                            : [GridItem(.adaptive(minimum: 180), spacing: 26, alignment: .top)],
                        alignment: .leading,
                        spacing: mobile ? 14 : 22
                    ) {
                        ForEach(shelves, id: \.authorId) { shelf in
                            Button {
                                route = .book(String(shelf.authorId))
                            } label: {
                                DiaryShelfBook(shelf: shelf, mobile: mobile)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("\(shelf.authorName) 的日记本，\(shelf.items.count) 篇日记")
                        }
                    }
                }
            }
            .padding(.horizontal, mobile ? 14 : 24)
            .padding(.top, 14)
            .padding(.bottom, 30)
            .frame(maxWidth: 1180)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("日记本")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { refreshToken += 1 }
        .task(id: refreshToken) { await load() }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                HStack(spacing: 12) {
                    if env.session.isLoggedIn {
                        Button {
                            route = .edit(nil)
                        } label: {
                            if mobile {
                                Image(systemName: "square.and.pencil")
                            } else {
                                Label("写日记", systemImage: "square.and.pencil")
                            }
                        }
                        .accessibilityLabel("写日记")
                    }
                    Button {
                        refreshToken += 1
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                    .accessibilityLabel("刷新")
                }
            }
        }
        .navigationDestination(item: $route) { target in
            switch target {
            case .book(let authorId):
                DiaryBookView(authorId: authorId, onChanged: { refreshToken += 1 })
            case .edit(let id):
                DiaryEditView(diaryId: id, onSaved: { refreshToken += 1 })
            }
        }
    }

    private func load() async {
        if items.isEmpty { loading = true }
        errorText = nil
        do {
            let page: DiaryPage = try await env.api.get("/diary/list", query: [
                URLQueryItem(name: "current", value: "1"),
                URLQueryItem(name: "size", value: "200")
            ])
            items = page.records ?? []
        } catch {
            errorText = apiMessage(error)
        }
        loading = false
    }
}

// MARK: - 手账封面

private struct DiaryShelfBook: View {
    @Environment(AppEnvironment.self) private var env
    let shelf: DiaryShelf
    let mobile: Bool

    private var variant: Int { DiaryCatalog.coverVariant(shelf.authorId) }

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let shape = UnevenRoundedRectangle(topLeadingRadius: 5, bottomLeadingRadius: 5, bottomTrailingRadius: 12, topTrailingRadius: 12, style: .continuous)
        VStack(alignment: .leading, spacing: 2) {
            Text(shelf.authorName)
                .font(.system(size: mobile ? 14 : 16, weight: .semibold))
                .lineLimit(1)
                .foregroundStyle(labelInk)
            Text(shelf.items.count == 1 ? "1 篇日记" : "\(shelf.items.count) 篇日记")
                .font(.system(size: 12))
                .foregroundStyle(labelInk.opacity(0.75))
            if shelf.items.contains(where: { $0.sharedFrom != nil }) {
                Text("有亲友分享")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(labelInk.opacity(0.8))
                    .padding(.horizontal, 5)
                    .padding(.vertical, 1)
                    .overlay(RoundedRectangle(cornerRadius: 4).strokeBorder(labelInk.opacity(0.4), lineWidth: 0.8))
            }
            Spacer(minLength: 2)
            if let latest = shelf.latest {
                Text(DiaryFormat.excerpt(latest, length: 24))
                    .font(.system(size: 11))
                    .lineLimit(1)
                    .foregroundStyle(labelInk.opacity(0.72))
                Text(DiaryFormat.dateLabel(latest))
                    .font(.system(size: 10))
                    .foregroundStyle(labelInk.opacity(0.55))
            }
        }
        .padding(.leading, 24)
        .padding(.trailing, 16)
        .padding(.top, 20)
        .padding(.bottom, 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .aspectRatio(3.0 / 4.0, contentMode: .fit)
        .background(coverBackground(shape: shape))
        .clipShape(shape)
        .overlay(shape.strokeBorder(Color.black.opacity(0.10), lineWidth: 1))
        .overlay(alignment: .trailing) {
            // 右侧红色松紧带
            if variant != 1 {
                Rectangle()
                    .fill(variant == 2 ? Color(hex: 0x694438) : Color(hex: 0xA0442F))
                    .frame(width: 5)
                    .padding(.vertical, 0)
            }
        }
        .overlay(alignment: .leading) {
            // 书脊：16px 亮暗过渡
            LinearGradient(
                colors: [Color.black.opacity(0.32), Color.black.opacity(0.12), Color.white.opacity(0.08), Color.black.opacity(0.04)],
                startPoint: .leading,
                endPoint: .trailing
            )
            .frame(width: 16)
            .overlay(alignment: .trailing) {
                Rectangle().fill(Color.black.opacity(0.18)).frame(width: 1)
            }
        }
        .overlay(alignment: .topLeading) {
            // 纸标签
            Text(shelf.authorName)
                .font(.system(size: mobile ? 13 : 15, weight: .semibold))
                .foregroundStyle(Color(hex: 0x4B3826))
                .lineLimit(1)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .frame(minWidth: 70, maxWidth: .infinity, alignment: .leading)
                .background(Color(hex: 0xF3E7CD).opacity(0.94), in: RoundedRectangle(cornerRadius: 2))
                .overlay(RoundedRectangle(cornerRadius: 2).strokeBorder(Color(hex: 0x8B6F47).opacity(0.25), lineWidth: 1))
                .rotationEffect(.degrees(-1.2))
                .padding(.leading, 24)
                .padding(.trailing, 22)
                .padding(.top, 34)
        }
        .shadow(color: Color(hex: 0x4A3421).opacity(palette.isWarmDusk ? 0.5 : 0.22), radius: palette.isWarmDusk ? 12 : 10, x: 0, y: 7)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(shelf.authorName) 的日记本，\(shelf.items.count) 篇")
    }

    private var labelInk: Color {
        Color(hex: 0xF6E8CF).opacity(0.92)
    }

    @ViewBuilder
    private func coverBackground(shape: UnevenRoundedRectangle) -> some View {
        let base: LinearGradient
        switch variant {
        case 1:
            // 亚麻布
            base = LinearGradient(
                colors: [Color(hex: 0xBCA982), Color(hex: 0xAA976F), Color(hex: 0x8F7C58)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        case 2:
            // 花纹红皮
            base = LinearGradient(
                colors: [Color(hex: 0xB5634E), Color(hex: 0xA05240), Color(hex: 0x7E3B2E)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        default:
            // 暖棕皮面
            base = LinearGradient(
                colors: [Color(hex: 0xA8845C), Color(hex: 0x8B6F47), Color(hex: 0x6B5435)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        }
        return ZStack {
            base
            if palette.isWarm {
                Image("PaperGrain")
                    .resizable(resizingMode: .tile)
                    .blendMode(.softLight)
                    .opacity(0.5)
            }
            if variant == 1 {
                LinearGradient(colors: [Color(hex: 0x536977), Color(hex: 0x445866)], startPoint: .leading, endPoint: .trailing)
                    .frame(width: 16)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            if variant == 2 {
                shape
                    .strokeBorder(Color(hex: 0xCDA878).opacity(0.55), lineWidth: 3)
                    .padding(10)
                shape
                    .strokeBorder(Color(hex: 0xCDA878).opacity(0.32), lineWidth: 1)
                    .padding(16)
            }
        }
    }
}
