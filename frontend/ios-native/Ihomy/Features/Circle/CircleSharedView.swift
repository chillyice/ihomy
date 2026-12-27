import SwiftUI

/// 分享给我的:亲友圈接收侧只读聚合页，按类型分页浏览别家分享来的内容。
struct CircleSharedView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var summary: [CircleSharedSummaryItem] = []
    @State private var items: [CircleSharedItem] = []
    @State private var activeType = ""
    @State private var page = 1
    @State private var total = 0
    @State private var loading = true
    @State private var loadedOnce = false
    @State private var errorText: String?

    private let size = 20

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var pageCount: Int {
        max(1, Int(ceil(Double(total) / Double(max(1, size)))))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) {
                        Task { await reload(showLoading: true) }
                    }
                }
                CardBox(padding: mobile ? 14 : 16) {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("亲友圈里别的家庭分享给你家的内容。这里只读浏览，编辑与撤回都在内容所属家庭。")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)

                        if !summary.isEmpty {
                            typeChips
                        }

                        if loading && !loadedOnce {
                            LoadingBlock()
                        } else if items.isEmpty {
                            if !loading && errorText == nil {
                                EmptyStateView(icon: "tray", title: "还没有人分享内容给你家")
                            } else if loading {
                                LoadingBlock()
                            }
                        } else {
                            LazyVGrid(
                                columns: [GridItem(.adaptive(minimum: mobile ? 140 : 180), spacing: 12)],
                                alignment: .leading,
                                spacing: 12
                            ) {
                                ForEach(items) { item in
                                    sharedCard(item)
                                }
                            }
                            if loading {
                                HStack(spacing: 6) {
                                    ProgressView().controlSize(.small)
                                    Text("加载中…")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                            if total > size {
                                pager
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, mobile ? 12 : 16)
            .padding(.top, 12)
            .padding(.bottom, 32)
            .frame(maxWidth: 1040)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("分享给我的")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await reload(showLoading: true) }
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel("刷新")
            }
        }
        .task {
            await reload(showLoading: true)
        }
        .refreshable {
            await reload(showLoading: false)
        }
    }

    private var typeChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(summary) { item in
                    let active = item.type == activeType
                    Button {
                        selectType(item.type)
                    } label: {
                        HStack(spacing: 6) {
                            Text(CircleCatalog.sharedTypeLabel(item.type))
                                .font(.system(size: 13, weight: active ? .semibold : .regular))
                            Text("\(item.count)")
                                .font(.system(size: 11, weight: .medium))
                                .padding(.horizontal, 5)
                                .padding(.vertical, 1)
                                .background(
                                    (active ? palette.brandText.opacity(0.18) : palette.brand.opacity(0.10)),
                                    in: Capsule()
                                )
                        }
                        .foregroundStyle(active ? palette.brand : palette.text)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(
                            (active ? palette.brand.opacity(0.12) : palette.card),
                            in: Capsule()
                        )
                        .overlay(
                            Capsule().strokeBorder(active ? palette.brand.opacity(0.55) : palette.border, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)
                    .disabled(loading)
                }
            }
            .padding(.vertical, 1)
        }
    }

    private func sharedCard(_ item: CircleSharedItem) -> some View {
        Group {
            if let route = CircleFormat.sharedRoute(for: item) {
                NavigationLink(value: route) {
                    sharedCardBody(item)
                }
                .buttonStyle(.plain)
            } else {
                sharedCardBody(item)
            }
        }
    }

    private func sharedCardBody(_ item: CircleSharedItem) -> some View {
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        let base = VStack(alignment: .leading, spacing: 0) {
            sharedCover(item)
            VStack(alignment: .leading, spacing: 4) {
                Text((item.title?.isEmpty == false ? item.title : nil) ?? "未命名内容")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if let summary = item.summary, !summary.isEmpty {
                    Text(summary)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                Spacer(minLength: 2)
                HStack(spacing: 6) {
                    Text("来自 \(item.sharedFrom?.displayName ?? "亲友家庭")")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                    Text(CircleFormat.relativeTime(item.timeText))
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))

        return Group {
            if palette.isWarm {
                base.warmStandardShadow(palette)
            } else {
                base
            }
        }
    }

    @ViewBuilder
    private func sharedCover(_ item: CircleSharedItem) -> some View {
        let height: CGFloat = mobile ? 96 : 118
        if let cover = item.coverUrl, !cover.isEmpty {
            RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                .frame(maxWidth: .infinity)
                .frame(height: height)
                .clipped()
        } else {
            ZStack {
                palette.brand.opacity(0.10)
                VStack(spacing: 5) {
                    Image(systemName: sharedIcon(item.type))
                        .font(.system(size: 22))
                        .foregroundStyle(palette.brand.opacity(0.75))
                    Text(CircleCatalog.sharedTypeLabel(item.type))
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.brand.opacity(0.85))
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: height)
        }
    }

    private func sharedIcon(_ type: String) -> String {
        switch type.lowercased() {
        case "photo": return "photo"
        case "album": return "photo.on.rectangle"
        case "blog": return "doc.text"
        case "diary": return "book.closed"
        case "video": return "play.rectangle"
        case "wish": return "star"
        case "book": return "books.vertical"
        case "anniversary": return "heart"
        case "reminder": return "bell"
        case "game": return "gamecontroller"
        case "item": return "shippingbox"
        default: return "doc"
        }
    }

    private var pager: some View {
        HStack(spacing: 12) {
            Spacer(minLength: 0)
            Button {
                goPage(page - 1)
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 12, weight: .semibold))
                    .frame(width: 30, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(page <= 1 || loading)
            .foregroundStyle(page <= 1 ? palette.textTertiary : palette.brand)

            Text("第 \(page) / \(pageCount) 页")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)

            Button {
                goPage(page + 1)
            } label: {
                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .semibold))
                    .frame(width: 30, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(page >= pageCount || loading)
            .foregroundStyle(page >= pageCount ? palette.textTertiary : palette.brand)
            Spacer(minLength: 0)
        }
        .padding(.top, 2)
    }

    // MARK: - 数据

    private func selectType(_ type: String) {
        guard type != activeType, !loading else { return }
        activeType = type
        page = 1
        items = []
        total = 0
        loading = true
        Task { await loadList() }
    }

    private func goPage(_ next: Int) {
        let target = min(max(1, next), pageCount)
        guard target != page, !loading else { return }
        page = target
        items = []
        loading = true
        Task { await loadList() }
    }

    private func reload(showLoading: Bool) async {
        guard !loading || !loadedOnce else { return }
        loading = true
        errorText = nil
        do {
            let nextSummary: [CircleSharedSummaryItem] = try await env.api.get("/share/received/summary")
            summary = nextSummary
            if !summary.contains(where: { $0.type == activeType }) {
                activeType = summary.first?.type ?? ""
                page = 1
                items = []
                total = 0
            }
            await loadList()
        } catch {
            errorText = apiMessage(error)
            loading = false
            loadedOnce = true
        }
    }

    private func loadList() async {
        loading = true
        do {
            var query: [URLQueryItem] = [
                URLQueryItem(name: "page", value: String(page)),
                URLQueryItem(name: "size", value: String(size))
            ]
            if !activeType.isEmpty {
                query.append(URLQueryItem(name: "type", value: activeType))
            }
            let data: CircleSharedResponse = try await env.api.get("/share/received", query: query)
            if let type = data.type, !type.isEmpty {
                activeType = type
            }
            items = data.items ?? []
            total = data.total ?? 0
            if let current = data.page, current > 0 {
                page = current
            }
            errorText = nil
        } catch {
            errorText = apiMessage(error)
        }
        loading = false
        loadedOnce = true
    }
}
