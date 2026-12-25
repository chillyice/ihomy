import SwiftUI

// MARK: - 记账本页（四页签外壳，对应 Web views/book/Book.vue）

private enum BookShellTab: String, CaseIterable, Identifiable {
    case book
    case ledger
    case loan
    case finance

    var id: String { rawValue }

    var title: String {
        switch self {
        case .book: return "记账本"
        case .ledger: return "总账"
        case .loan: return "贷款记录"
        case .finance: return "理财"
        }
    }
}

private struct BookShellTabsBar: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var selection: BookShellTab
    let onPermission: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let isMobile = env.layout.isMobileLayout
        HStack(alignment: .center, spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 0) {
                    ForEach(BookShellTab.allCases) { item in
                        let active = item == selection
                        Button {
                            selection = item
                        } label: {
                            Text(item.title)
                                .font(.system(size: 13, weight: active ? .semibold : .regular))
                                .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                                .lineLimit(1)
                                .fixedSize()
                                .padding(.horizontal, 13)
                                .padding(.vertical, 7)
                                .background(active ? palette.brand : Color.clear)
                                .overlay(alignment: .leading) {
                                    if item != .book {
                                        Rectangle()
                                            .fill(palette.border)
                                            .frame(width: 1, height: 16)
                                            .opacity(active ? 0 : 1)
                                    }
                                }
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(active ? [.isSelected] : [])
                    }
                }
                .background(palette.cardSecondary.opacity(palette.isWarm ? 0.72 : 0.9))
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
            }
            .fixedSize(horizontal: false, vertical: true)

            if env.session.isOwner {
                Button("账本权限", action: onPermission)
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                    .fixedSize()
            }
        }
        .frame(maxWidth: 1152)
        .frame(maxWidth: .infinity)
        .padding(.horizontal, isMobile ? 14 : 20)
        .padding(.top, isMobile ? 8 : 10)
        .padding(.bottom, 2)
    }
}

struct BookListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab: BookShellTab = .book
    @State private var month = IhomyFormat.monthKey()
    @State private var ready = false
    @State private var syncedLevel: String?
    @State private var permVisible = false
    @State private var bootSequence = 0

    /// 与 Web userStore.bookLevel 同口径：登录/续期返回的档位，本地同步后可立即生效。
    private var access: BookAccess {
        let fallback = env.session.isOwner ? "MANAGE" : "WRITE"
        let stored = env.session.user?.bookLevel
        let level: String
        if let syncedLevel, !syncedLevel.isEmpty {
            level = syncedLevel
        } else if let stored, !stored.isEmpty {
            level = stored
        } else {
            level = fallback
        }
        return BookAccess(level: level, isOwner: env.session.isOwner, userId: env.session.user?.id)
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 0) {
            BookShellTabsBar(selection: $tab) {
                permVisible = true
            }

            if env.session.isLoggedIn && !access.canRead {
                ScrollView {
                    VStack(spacing: 0) {
                        EmptyStateView(
                            icon: "lock",
                            title: "家长还没有向你开放家庭账本，需要查看请联系家长"
                        )
                    }
                    .bookPageContent(isMobile: env.layout.isMobileLayout)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if !ready {
                ScrollView {
                    LoadingBlock()
                        .frame(maxWidth: 1152)
                        .frame(maxWidth: .infinity)
                        .padding(.horizontal, env.layout.isMobileLayout ? 14 : 20)
                        .padding(.top, 40)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                Group {
                    switch tab {
                    case .book:
                        BookDailyView(month: $month, access: access)
                    case .ledger:
                        BookLedgerView { picked in
                            month = picked
                            tab = .book
                        }
                    case .loan:
                        LoanListView()
                    case .finance:
                        BookFinanceView(access: access)
                    }
                }
                .id("\(tab.rawValue)|\(access.level)|\(env.session.familyScopeKey)")
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .ihomyPageBackground(palette)
        .navigationTitle("记账本")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: "\(env.session.isLoggedIn)|\(env.session.familyScopeKey)") {
            await boot()
        }
        .sheet(isPresented: $permVisible) {
            BookPermissionSheet {
                Task { await syncLevel() }
            }
        }
    }

    // MARK: - 启动同步

    /// 进页面先补记到期贷款月供、同步最新账本档位，再让各页签取数（对应 Web boot）。
    private func boot() async {
        let sequence = bootSequence + 1
        bootSequence = sequence
        guard env.session.isLoggedIn else {
            syncedLevel = nil
            ready = true
            return
        }
        ready = false
        syncedLevel = nil
        await syncLevel()
        guard sequence == bootSequence else { return }
        if access.canWrite {
            await syncDueRepays()
        }
        guard sequence == bootSequence else { return }
        ready = true
    }

    /// 每次进入向 /book/permission 取一次最新档位，家长改档后无需重新登录。
    private func syncLevel() async {
        guard env.session.isLoggedIn else { return }
        do {
            let data: BookPermissionOverview = try await env.api.get("/book/permission")
            guard let level = data.level, !level.isEmpty else { return }
            syncedLevel = level
            if let current = env.session.user, current.bookLevel != level {
                env.session.updateUser(
                    AuthUser(
                        id: current.id,
                        username: current.username,
                        nickname: current.nickname,
                        avatar: current.avatar,
                        role: current.role,
                        familyId: current.familyId,
                        presenceStatus: current.presenceStatus,
                        mustChangePassword: current.mustChangePassword,
                        isOps: current.isOps,
                        permissions: current.permissions,
                        bookLevel: level
                    )
                )
            }
        } catch {
            // 档位同步失败沿用登录时下发的档位，不阻塞账本打开
        }
    }

    /// 贷款绑定还款账户后，已到期月供由前端按流水补记（后端按贷款+期次幂等）；只读档位不写。
    private func syncDueRepays() async {
        guard env.session.isLoggedIn, access.canWrite else { return }
        do {
            let loans: [LoanView] = try await env.api.get("/loan/list")
            let items = LoanEngine.loanRepayItems(loans)
            guard !items.isEmpty else { return }
            let chunkSize = 200
            var index = 0
            while index < items.count {
                let end = min(index + chunkSize, items.count)
                let chunk = Array(items[index..<end])
                let _: LoanRepaySyncResponse = try await env.api.post(
                    "/loan/repay/sync",
                    body: LoanRepaySyncRequest(items: chunk)
                )
                index = end
            }
        } catch {
            // 补记失败不阻塞账本打开，下次进入或打开贷款记录页时会再同步
        }
    }
}
