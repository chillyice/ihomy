import SwiftUI

// MARK: - 记账本页（四页签外壳，对应 Web views/book/Book.vue）

enum BookShellTab: String, CaseIterable, Identifiable {
    case book
    case ledger
    case loan
    case finance

    static func start(_ tab: String?, intent: String?) -> BookShellTab {
        if intent == "new" || intent == "voice" || intent?.hasPrefix("shortcut-") == true { return .book }
        return BookShellTab(rawValue: tab ?? "") ?? .book
    }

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
    private let initialTab: String?
    private let initialIntent: String?

    init(initialTab: String? = nil, initialIntent: String? = nil) {
        self.initialTab = initialTab
        self.initialIntent = initialIntent
    }

    var body: some View {
        ProtectedPage(section: .book) {
            BookShellView(initialTab: initialTab, initialIntent: initialIntent)
                .id(env.session.familyScopeKey + (initialIntent ?? ""))
        }
    }
}

private struct BookShellView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tab: BookShellTab
    @State private var pendingIntent: String?
    @State private var permissionError = false

    init(initialTab: String?, initialIntent: String?) {
        _tab = State(initialValue: BookShellTab.start(initialTab, intent: initialIntent))
        _pendingIntent = State(initialValue: initialIntent == "new" || initialIntent == "voice" || initialIntent?.hasPrefix("shortcut-") == true ? initialIntent : nil)
    }
    @State private var month = IhomyFormat.monthKey()
    @State private var ready = false
    @State private var syncedLevel: String?
    @State private var permVisible = false
    @State private var bootSequence = 0

    /// 与 Web userStore.bookLevel 同口径：登录/续期返回的档位，本地同步后可立即生效。
    private var access: BookAccess {
        let fallback = env.session.isOwner ? "MANAGE" : "NONE"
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

            if permissionError {
                ErrorBanner(message: "账本权限加载失败") { Task { await boot() } }
                    .padding()
                Spacer()
            } else if ready && env.session.isLoggedIn && !access.canRead {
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
                        BookDailyView(month: $month, access: access, pendingIntent: $pendingIntent)
                    case .ledger:
                        BookLedgerView { picked in
                            month = picked
                            tab = .book
                        }
                    case .loan:
                        LoanListView(embeddedLevel: access.level)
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

    /// 确认当前家庭的最新档位后，才允许补记到期月供与执行快捷入口。
    private func boot() async {
        let sequence = bootSequence + 1
        bootSequence = sequence
        permissionError = false
        guard env.session.isLoggedIn else {
            syncedLevel = nil
            ready = true
            return
        }
        ready = false
        syncedLevel = nil
        await syncLevel()
        guard sequence == bootSequence, !Task.isCancelled, !permissionError else { return }
        if access.canWrite {
            await syncDueRepays()
        }
        guard sequence == bootSequence else { return }
        ready = true
    }

    /// 每次进入向 /book/permission 取一次最新档位，家长改档后无需重新登录。
    private func syncLevel() async {
        guard env.session.isLoggedIn else { return }
        let account = env.session.familyScopeKey
        let sequence = bootSequence
        do {
            let data: BookPermissionOverview = try await env.api.get("/book/permission")
            guard !Task.isCancelled, account == env.session.familyScopeKey, sequence == bootSequence else { return }
            guard let level = data.level, !level.isEmpty else {
                permissionError = !env.session.isOwner
                return
            }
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
            guard !Task.isCancelled, account == env.session.familyScopeKey, sequence == bootSequence else { return }
            permissionError = !env.session.isOwner
        }
    }

    /// 打开账本时请求服务端按保存的贷款对账，失败留待下次重试。
    private func syncDueRepays() async {
        guard env.session.isLoggedIn, access.canWrite,
              env.session.isOwner || (env.session.user?.permissions?.contains("loan:view") ?? false) else { return }
        _ = try? await env.api.syncLoanRepays()
    }
}
