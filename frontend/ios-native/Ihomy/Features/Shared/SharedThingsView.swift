import SwiftUI

/// 分享给我的:亲友圈接收侧聚合入口,只读浏览别的家庭分享给你家的内容。
/// 逐条翻译 Web `views/shared/Shared.vue`:类型计数 chip、按类型分页卡片、只读跳转原模块。
struct SharedThingsView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var summary: [SharedThingsSummaryItem] = []
    @State private var items: [SharedThingsItem] = []
    @State private var activeType = ""
    @State private var page = 1
    @State private var total = 0
    @State private var loading = true
    @State private var listLoading = false
    @State private var loadError = false

    private let size = 20

    init() {}

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        GeometryReader { proxy in
            let compact = proxy.size.width <= 640
            let narrow = proxy.size.width <= 768
            let cardRadius: CGFloat = env.theme.theme == .liquid ? 18 : 10
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    CardBox(padding: 16, cornerRadius: cardRadius) {
                        VStack(alignment: .leading, spacing: 0) {
                            Text("亲友圈里别的家庭分享给你家的内容。这里只读浏览，编辑与撤回都在内容所属家庭。")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                                .padding(.bottom, 12)

                            if !summary.isEmpty {
                                SharedThingsFlowLayout(spacing: 8) {
                                    ForEach(summary) { entry in
                                        SharedThingsTypeChip(
                                            type: entry.type,
                                            count: entry.count,
                                            active: entry.type == activeType
                                        ) {
                                            selectType(entry.type)
                                        }
                                    }
                                }
                                .padding(.bottom, 14)
                            }

                            if loadError {
                                ErrorBanner(message: "加载失败", retry: {
                                    Task { await reload() }
                                })
                                .padding(.bottom, 12)
                            }

                            bodySection(compact: compact)

                            if total > size {
                                SharedThingsPagerView(
                                    page: page,
                                    total: total,
                                    size: size,
                                    onSelect: changePage
                                )
                                .padding(.top, 16)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(.horizontal, narrow ? 12 : 16)
                .padding(.top, narrow ? 8 : 16)
                .padding(.bottom, 32)
                .frame(maxWidth: 1100)
                .frame(maxWidth: .infinity)
            }
            .refreshable {
                await reload()
            }
        }
        .ihomyPageBackground(palette)
        .navigationTitle("分享给我的")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await reload() }
                } label: {
                    if loading || listLoading {
                        ProgressView()
                            .controlSize(.small)
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                .disabled(loading || listLoading)
                .accessibilityLabel("刷新")
            }
        }
        .task {
            await reload()
        }
    }

    // MARK: - 主体与卡片

    @ViewBuilder
    private func bodySection(compact: Bool) -> some View {
        ZStack(alignment: .top) {
            if items.isEmpty {
                if !loading && !listLoading && !loadError {
                    EmptyStateView(icon: "tray", title: "还没有人分享内容给你家")
                }
            } else {
                LazyVGrid(
                    columns: [
                        GridItem(.adaptive(minimum: compact ? 140 : 180), spacing: 12, alignment: .top)
                    ],
                    alignment: .leading,
                    spacing: 12
                ) {
                    ForEach(items) { item in
                        card(item, coverHeight: compact ? 96 : 118)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .frame(maxWidth: .infinity, minHeight: 120, alignment: .top)
        .overlay {
            if loading || listLoading {
                ZStack {
                    palette.card.opacity(0.55)
                    ProgressView()
                        .tint(palette.brand)
                }
            }
        }
    }

    @ViewBuilder
    private func card(_ item: SharedThingsItem, coverHeight: CGFloat) -> some View {
        if let route = SharedThingsFormat.route(for: item) {
            NavigationLink(value: route) {
                SharedThingsCard(item: item, coverHeight: coverHeight)
            }
            .buttonStyle(.plain)
        } else {
            SharedThingsCard(item: item, coverHeight: coverHeight)
        }
    }

    // MARK: - 数据(与 Web Shared.vue 逐条对齐)

    private func selectType(_ type: String) {
        guard !type.isEmpty, type != activeType, !loading, !listLoading else { return }
        activeType = type
        page = 1
        requestList()
    }

    private func changePage(_ next: Int) {
        guard next != page, next > 0, !loading, !listLoading else { return }
        page = next
        requestList()
    }

    private func requestList() {
        loadError = false
        items = []
        listLoading = true
        Task {
            defer { listLoading = false }
            do {
                try await loadList()
            } catch {
                if !Task.isCancelled { loadError = true }
            }
        }
    }

    private func loadSummary() async throws {
        let next: [SharedThingsSummaryItem] = try await env.api.get("/share/received/summary")
        summary = next
    }

    private func loadList() async throws {
        var query: [URLQueryItem] = []
        if !activeType.isEmpty {
            query.append(URLQueryItem(name: "type", value: activeType))
        }
        query.append(URLQueryItem(name: "page", value: String(page)))
        query.append(URLQueryItem(name: "size", value: String(size)))

        let data: SharedThingsResponse = try await env.api.get("/share/received", query: query)
        if let type = data.type, !type.isEmpty {
            activeType = type
        }
        items = data.items ?? []
        total = data.total ?? 0
    }

    private func reload() async {
        guard !listLoading else { return }
        loading = true
        loadError = false
        defer { loading = false }
        do {
            try await loadSummary()
            if !summary.contains(where: { $0.type == activeType }) {
                activeType = summary.first?.type ?? ""
                page = 1
                items = []
                total = 0
            }
            try await loadList()
        } catch {
            // 刷新失败保留已有列表与计数,并把错误显式交给页面上的重试入口。
            if !Task.isCancelled { loadError = true }
        }
    }
}
