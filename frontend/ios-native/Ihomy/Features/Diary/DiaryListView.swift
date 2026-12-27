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
                        columns: [GridItem(.adaptive(minimum: mobile ? 140 : 180), spacing: mobile ? 14 : 22, alignment: .top)],
                        alignment: .leading,
                        spacing: mobile ? 18 : 26
                    ) {
                        ForEach(shelves, id: \.authorId) { shelf in
                            Button {
                                route = .book(String(shelf.authorId))
                            } label: {
                                DiaryShelfBook(shelf: shelf)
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

    private var variant: Int { palette.isWarm ? DiaryCatalog.coverVariant(shelf.authorId) : 0 }
    private var palette: ThemePalette { env.theme.palette }
    private var dark: Bool { env.theme.mode == .dusk }
    private var labelInk: Color { Color(hex: dark ? 0xE8DCC8 : 0x3A2E22) }

    var body: some View {
        let shape = UnevenRoundedRectangle(topLeadingRadius: 5, bottomLeadingRadius: 5,
                                           bottomTrailingRadius: 12, topTrailingRadius: 12, style: .continuous)
        Color.clear
            .aspectRatio(3.0 / 4.0, contentMode: .fit)
            .overlay {
                GeometryReader { proxy in
                    let width = proxy.size.width
                    let height = proxy.size.height
                    let band: CGFloat = variant == 2 ? 7 : 5
                    ZStack(alignment: .topLeading) {
                        cover
                        if variant == 2 {
                            RoundedRectangle(cornerRadius: 5)
                                .strokeBorder(Color(hex: 0xCDA878), lineWidth: 1)
                                .overlay(RoundedRectangle(cornerRadius: 3).strokeBorder(Color(hex: 0xCDA878)).padding(2))
                                .padding(EdgeInsets(top: 9, leading: 19, bottom: 9, trailing: 10))
                        }
                        spine.frame(width: variant == 1 ? width * 0.1 : 16)
                        strap
                            .frame(width: band, height: height * 0.92)
                            .clipShape(UnevenRoundedRectangle(bottomLeadingRadius: 3, bottomTrailingRadius: 3))
                            .shadow(color: .black.opacity(0.25), radius: 2, y: 1)
                            .offset(x: width - band - (variant == 2 ? width * 0.09 : 12))
                        paperLabel
                            .frame(width: width * 0.73)
                            .rotationEffect(.degrees(-1.2))
                            .offset(x: width * 0.13, y: height * 0.16)
                    }
                    .frame(width: width, height: height, alignment: .topLeading)
                }
            }
            .clipShape(shape)
            .shadow(color: Color.black.opacity(dark ? 0.4 : 0.2), radius: 10, y: 7)
            .contentShape(Rectangle())
    }

    private var paperLabel: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(shelf.authorName)
                .font(.system(size: 16, weight: .semibold))
                .lineLimit(1)
                .foregroundStyle(labelInk)
            if let shared = shelf.items.first(where: { $0.sharedFrom != nil }) {
                Text(DiaryFormat.sharedFromText(shared))
                    .font(.system(size: 11))
                    .lineLimit(1)
                    .foregroundStyle(dark ? palette.textSecondary : Color(hex: 0x7A4B32))
            }
            Text("\(shelf.items.count) 篇日记")
                .font(.system(size: 12))
                .foregroundStyle(dark ? labelInk.opacity(0.6) : Color(hex: 0x6B5C4A))
                .padding(.top, 2)
            if let latest = shelf.latest {
                VStack(alignment: .leading, spacing: 2) {
                    if shelf.items.count > 1, let first = shelf.items.last {
                        Text("起 \(first.dateKey)")
                    }
                    Text(shelf.items.count > 1 ? "迄 \(latest.dateKey)" : latest.dateKey)
                }
                .font(.system(size: 11).monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .foregroundStyle(dark ? palette.textSecondary : Color(hex: 0x8A7A64))
            }
        }
        .padding(EdgeInsets(top: 14, leading: 12, bottom: 12, trailing: 12))
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(dark ? palette.card.opacity(0.92) : Color(hex: 0xFFFDF8).opacity(0.94), in: RoundedRectangle(cornerRadius: 4))
        .overlay {
            RoundedRectangle(cornerRadius: 3)
                .strokeBorder(labelInk.opacity(0.22), style: StrokeStyle(lineWidth: 1, dash: [3, 2]))
                .padding(4)
        }
        .shadow(color: .black.opacity(dark ? 0.4 : 0.22), radius: 4, y: 2)
    }

    @ViewBuilder private var cover: some View {
        if variant != 0 {
            palette.background
                .overlay(Color(hex: variant == 1 ? 0xAA976F : 0xA05240).opacity(variant == 1 ? 0.68 : 0.72))
                .overlay(Image("AlbumBookcloth").resizable(resizingMode: .tile).blendMode(.softLight))
        } else {
            LinearGradient(colors: dark
                           ? [Color(hex: 0x5A4630), Color(hex: 0x463622), Color(hex: 0x322616)]
                           : [Color(hex: 0xA8845C), Color(hex: 0x8B6F47), Color(hex: 0x6B5435)],
                           startPoint: .topLeading, endPoint: .bottomTrailing)
        }
    }

    @ViewBuilder private var spine: some View {
        if variant == 1 {
            palette.background.overlay(Color(hex: 0x536977).opacity(0.78))
        } else {
            LinearGradient(colors: [.black.opacity(0.32), .black.opacity(0.08), .white.opacity(0.12)],
                           startPoint: .leading, endPoint: .trailing)
        }
    }

    @ViewBuilder private var strap: some View {
        switch variant {
        case 1: Color(hex: 0x536977)
        case 2: Color(hex: 0x694438)
        default:
            LinearGradient(colors: [Color(hex: 0xA8483A).opacity(0.75), Color(hex: 0x7A3228).opacity(0.75)],
                           startPoint: .top, endPoint: .bottom)
        }
    }
}
