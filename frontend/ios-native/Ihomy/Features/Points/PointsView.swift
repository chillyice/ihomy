import SwiftUI

enum PointsTab: Hashable {
    case shop
    case orders
}

/// 积分商城(对应 Web `views/points/Points.vue`):
/// 签到卡 + 积分商城(家长可上架/编辑/下架) + 我的/家庭兑换记录(家长可核销)。
struct PointsView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab: PointsTab = .shop
    @State private var stats = PointsStats.empty
    @State private var statsFailed = false
    @State private var ordersFailed = false
    @State private var checkingIn = false
    @State private var products: [PointsProduct] = []
    @State private var loadingProducts = false
    @State private var loadError = false
    @State private var orders: [PointsOrder] = []
    @State private var loadingOrders = false
    @State private var busyRedeemIds: Set<Int64> = []
    @State private var busyTakenIds: Set<Int64> = []
    @State private var editorTarget: PointsEditorTarget?
    @State private var confirmation: PointsConfirmation?

    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .normal
    @State private var toastTask: Task<Void, Never>?
    @State private var toastQueue: [PointsToastItem] = []

    private var isLoggedIn: Bool { env.session.isLoggedIn }
    private var isOwner: Bool { env.session.isOwner }

    private var tabs: [PointsTabEntry] {
        [
            PointsTabEntry(id: .shop, title: "积分商城"),
            PointsTabEntry(id: .orders, title: isOwner ? "家庭兑换记录" : "我的兑换")
        ]
    }

    init() {}

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if isLoggedIn && statsFailed {
                    ErrorBanner(message: "积分余额加载失败") { Task { await loadStats() } }
                        .padding(.bottom, 12)
                } else if isLoggedIn && stats.balance == nil {
                    LoadingBlock()
                } else if isLoggedIn {
                    PointsCheckinCard(
                        stats: stats,
                        checkingIn: checkingIn,
                        onCheckin: { Task { await onCheckin() } }
                    )
                    .padding(.bottom, 20)
                }

                PointsTabBar(tabs: tabs, selection: $tab)
                    .padding(.bottom, 12)

                switch tab {
                case .shop:
                    shopContent(palette: palette)
                case .orders:
                    ordersContent(palette: palette)
                }
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.vertical, 14)
            .frame(maxWidth: 1100, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("积分商城")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable {
            if tab == .orders {
                await loadStats()
                await loadOrders()
            } else {
                await initialLoad()
            }
        }
        .task {
            await initialLoad()
        }
        .onChange(of: tab) { _, newValue in
            guard newValue == .orders, isLoggedIn else { return }
            Task { await loadOrders() }
        }
        .onChange(of: isLoggedIn) { _, loggedIn in
            if loggedIn {
                Task { await initialLoad() }
            } else {
                stats = .empty
                products = []
                orders = []
                loadError = false
            }
        }
        .sheet(item: $editorTarget) { target in
            PointsProductEditorView(product: target.product) {
                Task {
                    enqueueToasts([("保存成功", .success)])
                    await loadProducts()
                }
            }
            .environment(env)
            .presentationDetents([.large])
        }
        .alert(
            confirmation?.title ?? "",
            isPresented: Binding(
                get: { confirmation != nil },
                set: { if !$0 { confirmation = nil } }
            ),
            presenting: confirmation
        ) { item in
            Button("取消", role: .cancel) {
                confirmation = nil
            }
            Button(item.confirmLabel, role: item.isDestructive ? .destructive : nil) {
                confirmation = nil
                Task { await confirm(item) }
            }
        } message: { item in
            Text(item.message)
        }
        .pointsToast(toastText, style: toastStyle)
        .onDisappear {
            toastTask?.cancel()
            toastTask = nil
            toastQueue.removeAll()
            toastText = nil
        }
    }

    // MARK: - 商城

    @ViewBuilder
    private func shopContent(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if isOwner {
                HStack {
                    Spacer(minLength: 0)
                    Button {
                        openEditor(nil)
                    } label: {
                        Text("上架商品")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(palette.brand.opacity(0.08), in: RoundedRectangle(cornerRadius: palette.isWarm ? 9 : 8, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: palette.isWarm ? 9 : 8, style: .continuous)
                                    .strokeBorder(palette.brand.opacity(0.7), lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("上架商品")
                }
            }

            if loadingProducts && products.isEmpty {
                LoadingBlock()
            } else if !products.isEmpty {
                PointsProductGrid(
                    products: products,
                    isOwner: isOwner,
                    balance: statsFailed ? nil : stats.balance,
                    busyRedeemIds: busyRedeemIds,
                    onRedeem: { product in
                        confirmation = .redeem(product)
                    },
                    onEdit: { product in
                        openEditor(product)
                    },
                    onOffShelf: { product in
                        confirmation = .offShelf(product)
                    }
                )
                .overlay(alignment: .topTrailing) {
                    if loadingProducts {
                        ProgressView()
                            .controlSize(.small)
                            .tint(palette.brand)
                            .padding(8)
                    }
                }
            } else if loadError {
                PointsLoadErrorBlock {
                    Task { await loadProducts() }
                }
                .background {
                    if palette.isWarm {
                        WarmPaperSurfaceBackground(palette: palette)
                    } else {
                        palette.card
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            } else {
                PointsEmptyBlock(
                    icon: "gift",
                    message: isLoggedIn ? "还没有商品，家长快去上架吧" : "登录后即可使用积分商城"
                )
            }
        }
    }

    // MARK: - 兑换记录

    @ViewBuilder
    private func ordersContent(palette: ThemePalette) -> some View {
        if ordersFailed {
            ErrorBanner(message: "兑换记录加载失败") { Task { await loadOrders() } }
        } else if loadingOrders && orders.isEmpty {
            LoadingBlock()
        } else if orders.isEmpty {
            PointsEmptyBlock(
                icon: "list.bullet.rectangle",
                message: isLoggedIn ? "还没有兑换记录" : "登录后即可使用积分商城"
            )
        } else {
            PointsOrdersTable(
                orders: orders,
                isOwner: isOwner,
                busyIds: busyTakenIds,
                onTaken: { order in Task { await onTaken(order) } }
            )
            .overlay(alignment: .topTrailing) {
                if loadingOrders {
                    ProgressView()
                        .controlSize(.small)
                        .tint(palette.brand)
                        .padding(8)
                }
            }
        }
    }

    // MARK: - 数据加载

    private func initialLoad() async {
        guard isLoggedIn else { return }
        loadingProducts = true
        loadError = false
        async let statsRequest: PointsStats? = try? env.api.get("/points/stats")
        async let productsRequest: [PointsProduct]? = try? env.api.get("/points/products")
        let (statsValue, productsValue) = await (statsRequest, productsRequest)
        loadingProducts = false
        statsFailed = statsValue?.balance == nil
        if let statsValue {
            stats = statsValue
        }
        if let productsValue {
            products = productsValue
        } else {
            loadError = true
        }
    }

    private func loadStats() async {
        guard isLoggedIn else { return }
        do {
            let value: PointsStats = try await env.api.get("/points/stats")
            stats = value
            statsFailed = value.balance == nil
        } catch {
            statsFailed = true
        }
    }

    private func loadProducts() async {
        guard isLoggedIn else { return }
        loadingProducts = true
        loadError = false
        defer { loadingProducts = false }
        do {
            let value: [PointsProduct] = try await env.api.get("/points/products")
            products = value
        } catch {
            loadError = true
            products = []
        }
    }

    private func loadOrders() async {
        guard isLoggedIn, !loadingOrders else { return }
        ordersFailed = false
        loadingOrders = true
        defer { loadingOrders = false }
        do {
            if isOwner {
                let value: [PointsOrder] = try await env.api.get("/points/orders/all")
                orders = value
            } else {
                let value: [PointsOrder] = try await env.api.get("/points/orders")
                orders = value
            }
        } catch {
            ordersFailed = true
        }
    }

    // MARK: - 操作

    private func onCheckin() async {
        guard !checkingIn else { return }
        checkingIn = true
        defer { checkingIn = false }
        do {
            let result: PointsCheckinResult = try await env.api.post("/points/checkin", body: EmptyBody())
            let points = result.points ?? 0
            let streak = result.streak ?? 0
            var toasts: [(String, MobileToastStyle)] = [
                ("签到成功，获得 \(points) 积分（连续 \(streak) 天）", .success)
            ]
            for achievement in result.achievements ?? [] {
                toasts.append(("解锁成就「\(AchievementCatalog.name(for: achievement.code))」", .success))
            }
            enqueueToasts(toasts)
            await loadStats()
        } catch {
            enqueueToasts([(apiMessage(error), .error)])
        }
    }

    private func openEditor(_ product: PointsProduct?) {
        editorTarget = PointsEditorTarget(product: product)
    }

    private func confirm(_ item: PointsConfirmation) async {
        switch item {
        case .redeem(let product):
            await redeem(product)
        case .offShelf(let product):
            await offShelf(product)
        }
    }

    private func redeem(_ product: PointsProduct) async {
        guard isLoggedIn, !statsFailed, busyRedeemIds.isEmpty,
              let current = products.first(where: { $0.id == product.id }),
              current.points == product.points, current.canRedeem(balance: stats.balance) else { return }
        busyRedeemIds.insert(product.id)
        defer { busyRedeemIds.remove(product.id) }
        do {
            try await env.api.postVoid("/points/products/\(product.id)/redeem", body: EmptyBody())
            enqueueToasts([("兑换成功，快去使用吧", .success)])
            loadingProducts = true
            loadError = false
            let orderPath = isOwner ? "/points/orders/all" : "/points/orders"
            async let statsRequest: PointsStats? = try? env.api.get("/points/stats")
            async let productsRequest: [PointsProduct]? = try? env.api.get("/points/products")
            async let ordersRequest: [PointsOrder]? = try? env.api.get(orderPath)
            let (statsValue, productsValue, ordersValue) = await (statsRequest, productsRequest, ordersRequest)
            loadingProducts = false
            statsFailed = statsValue?.balance == nil
            ordersFailed = ordersValue == nil
            if let statsValue {
                stats = statsValue
            }
            if let productsValue {
                products = productsValue
            } else {
                products = []
                loadError = true
            }
            if let ordersValue {
                orders = ordersValue
            }
        } catch {
            enqueueToasts([(apiMessage(error), .error)])
        }
    }

    private func offShelf(_ product: PointsProduct) async {
        do {
            try await env.api.deleteVoid("/points/products/\(product.id)")
            enqueueToasts([("已下架", .success)])
            await loadProducts()
        } catch {
            enqueueToasts([(apiMessage(error), .error)])
        }
    }

    private func onTaken(_ order: PointsOrder) async {
        guard !busyTakenIds.contains(order.id) else { return }
        busyTakenIds.insert(order.id)
        defer { busyTakenIds.remove(order.id) }
        do {
            try await env.api.putVoid("/points/orders/\(order.id)/taken", body: EmptyBody())
            enqueueToasts([("已核销", .success)])
            await loadOrders()
        } catch {
            enqueueToasts([(apiMessage(error), .error)])
        }
    }

    // MARK: - Toast

    private func enqueueToasts(_ items: [(String, MobileToastStyle)]) {
        guard !items.isEmpty else { return }
        toastQueue.append(contentsOf: items.map { PointsToastItem(text: $0.0, style: $0.1) })
        guard toastTask == nil else { return }
        toastTask = Task { @MainActor in
            while !toastQueue.isEmpty {
                if Task.isCancelled { break }
                let next = toastQueue.removeFirst()
                if env.layout.isMobileLayout {
                    env.showMobileToast(next.text, style: next.style)
                    try? await Task.sleep(nanoseconds: 2_200_000_000)
                } else {
                    toastStyle = next.style
                    withAnimation(.easeOut(duration: 0.18)) { toastText = next.text }
                    try? await Task.sleep(nanoseconds: 2_200_000_000)
                    if !Task.isCancelled {
                        if toastText == next.text {
                            withAnimation(.easeIn(duration: 0.2)) { toastText = nil }
                        }
                    }
                    try? await Task.sleep(nanoseconds: 150_000_000)
                }
            }
            toastTask = nil
        }
    }
}

// MARK: - 文件私有辅助

private struct PointsToastItem {
    let text: String
    let style: MobileToastStyle
}

private struct PointsEditorTarget: Identifiable {
    let id = UUID()
    let product: PointsProduct?
}

private enum PointsConfirmation: Identifiable {
    case redeem(PointsProduct)
    case offShelf(PointsProduct)

    var id: String {
        switch self {
        case .redeem(let product): return "redeem-\(product.id)"
        case .offShelf(let product): return "off-\(product.id)"
        }
    }

    var title: String {
        switch self {
        case .redeem: return "兑换确认"
        case .offShelf: return "下架确认"
        }
    }

    var message: String {
        switch self {
        case .redeem(let product):
            return "确定用 \(product.points) 积分兑换「\(product.name)」吗？"
        case .offShelf(let product):
            return "确定下架「\(product.name)」吗？"
        }
    }

    var confirmLabel: String {
        switch self {
        case .redeem: return "确定"
        case .offShelf: return "下架"
        }
    }

    var isDestructive: Bool {
        switch self {
        case .redeem: return false
        case .offShelf: return true
        }
    }
}
