import SwiftUI

/// 通知条目(字段对齐 Web `views/notification/Notification.vue` 与 `notificationApi.list`)。
struct NotificationItem: Decodable, Identifiable, Equatable {
    let id: Int64
    let type: String?
    let content: String?
    let contentType: String?
    let contentId: String?
    var isRead: Bool
    let createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id, type, content, contentType, contentId, isRead, createdAt
    }

    init(
        id: Int64,
        type: String?,
        content: String?,
        contentType: String?,
        contentId: String?,
        isRead: Bool,
        createdAt: String?
    ) {
        self.id = id
        self.type = type
        self.content = content
        self.contentType = contentType
        self.contentId = contentId
        self.isRead = isRead
        self.createdAt = createdAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        if let value = try? c.decode(Int64.self, forKey: .id) {
            id = value
        } else if let text = try? c.decode(String.self, forKey: .id), let value = Int64(text) {
            id = value
        } else {
            id = 0
        }
        type = try? c.decode(String.self, forKey: .type)
        content = try? c.decode(String.self, forKey: .content)
        contentType = try? c.decode(String.self, forKey: .contentType)
        if let text = try? c.decode(String.self, forKey: .contentId) {
            contentId = text
        } else if let number = try? c.decode(Int64.self, forKey: .contentId) {
            contentId = String(number)
        } else {
            contentId = nil
        }
        if let flag = try? c.decode(Bool.self, forKey: .isRead) {
            isRead = flag
        } else if let number = try? c.decode(Int.self, forKey: .isRead) {
            isRead = number != 0
        } else if let text = try? c.decode(String.self, forKey: .isRead) {
            isRead = text == "1" || text.lowercased() == "true"
        } else {
            isRead = false
        }
        createdAt = try? c.decode(String.self, forKey: .createdAt)
    }
}

/// 通知中心(对应 Web `views/notification/Notification.vue`):
/// 全部通知列表、单条/全部已读、按 contentType / type 深链跳转;Web 无删除入口。
struct NotificationListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [NotificationItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var actionError: String?
    @State private var actionTarget: NotificationItem?

    private var hasUnread: Bool { items.contains { !$0.isRead } }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if hasUnread {
                    HStack(spacing: 8) {
                        Spacer(minLength: 0)
                        Button {
                            Task { await markAllRead() }
                        } label: {
                            Text("全部已读")
                        }
                        .modifier(NotificationActionButtonStyle(palette: palette))
                    }
                    .padding(.horizontal, 2)
                }

                if let actionError {
                    inlineError(actionError, palette: palette)
                }

                if loading && items.isEmpty {
                    LoadingBlock()
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 30)
                } else if items.isEmpty {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load() } }
                        .padding(.top, 4)
                    } else {
                        notificationSurface(palette: palette) {
                            EmptyStateView(icon: "bell.slash", title: "暂无通知")
                        }
                    }
                } else {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load() } }
                    }
                    notificationSurface(palette: palette) {
                        VStack(spacing: 0) {
                            ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                                notificationRow(item, isLast: index == items.count - 1, palette: palette)
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 12 : 16)
            .padding(.top, 8)
            .padding(.bottom, 28)
            .frame(maxWidth: 1100)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("通知")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await load() }
        .task { await load() }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await load() }
                } label: {
                    if loading && !items.isEmpty {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                .accessibilityLabel("刷新")
            }
        }
        .confirmationDialog(
            "操作",
            isPresented: Binding(
                get: { actionTarget != nil },
                set: { if !$0 { actionTarget = nil } }
            ),
            titleVisibility: .hidden
        ) {
            if let target = actionTarget {
                Button("标为已读") {
                    actionTarget = nil
                    Task { await markRead(target) }
                }
            }
            Button("取消", role: .cancel) { actionTarget = nil }
        }
    }

    // MARK: 列表外观

    @ViewBuilder
    private func notificationSurface<Content: View>(
        palette: ThemePalette,
        @ViewBuilder content: () -> Content
    ) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 12 : 20, style: .continuous)
        let base = content()
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                if palette.isWarm {
                    WarmPaperSurfaceBackground(palette: palette)
                } else {
                    palette.card
                }
            }
            .clipShape(shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        if palette.isWarm {
            base.warmStandardShadow(palette)
        } else {
            base
        }
    }

    @ViewBuilder
    private func notificationRow(_ item: NotificationItem, isLast: Bool, palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        HStack(alignment: .top, spacing: 8) {
            Button {
                Task { await handleTap(item) }
            } label: {
                VStack(alignment: .leading, spacing: 4) {
                    Text(typeLabel(item.type))
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    Text(item.content ?? "")
                        .font(.system(size: 15, weight: item.isRead ? .regular : .semibold))
                        .foregroundStyle(palette.text)
                        .lineSpacing(3)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(notificationRelativeTime(item.createdAt))
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if !item.isRead {
                Button {
                    actionTarget = item
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: shape)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("更多")
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
        .contextMenu {
            if !item.isRead {
                Button {
                    Task { await markRead(item) }
                } label: {
                    Label("标为已读", systemImage: "checkmark.circle")
                }
            }
        }
        .overlay(alignment: .bottom) {
            if !isLast {
                Rectangle()
                    .fill(palette.border)
                    .frame(height: 1)
                    .padding(.horizontal, 16)
            }
        }
    }

    @ViewBuilder
    private func inlineError(_ message: String, palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 12))
                .foregroundStyle(palette.danger)
            Text(message)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button("关闭") { actionError = nil }
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.brand)
                .buttonStyle(.plain)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    // MARK: 数据与交互

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let list: [NotificationItem] = try await env.api.get("/notification/list")
            items = list
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func markRead(_ item: NotificationItem) async {
        guard !item.isRead else { return }
        do {
            try await env.api.putVoid("/notification/\(item.id)/read", body: EmptyBody())
            markLocalRead(item.id)
            actionError = nil
        } catch {
            actionError = "操作失败"
            env.showMobileToast("操作失败", style: .error)
        }
    }

    private func markAllRead() async {
        do {
            try await env.api.putVoid("/notification/read-all", body: EmptyBody())
            for index in items.indices {
                items[index].isRead = true
            }
            actionError = nil
        } catch {
            actionError = "操作失败"
            env.showMobileToast("操作失败", style: .error)
        }
    }

    private func markLocalRead(_ id: Int64) {
        if let index = items.firstIndex(where: { $0.id == id }) {
            items[index].isRead = true
        }
    }

    private func handleTap(_ item: NotificationItem) async {
        if !item.isRead {
            do {
                try await env.api.putVoid("/notification/\(item.id)/read", body: EmptyBody())
                markLocalRead(item.id)
            } catch {
                // 已读失败不挡跳转(对齐 Web onClick)
            }
        }
        openDeepLink(for: item)
    }

    private func openDeepLink(for item: NotificationItem) {
        let contentType = (item.contentType ?? "").lowercased()
        let type = (item.type ?? "").lowercased()
        let contentId = item.contentId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""

        if contentType == "blog" {
            if !contentId.isEmpty {
                env.router.open(.blogDetail(contentId))
            } else {
                env.router.open(.blog)
            }
            return
        }
        if contentType == "diary" {
            env.router.open(.diary)
            return
        }
        if contentType == "photo" && !contentId.isEmpty {
            env.router.open(.album)
            return
        }
        if contentType == "item" {
            env.router.open(.kitchenIngredients)
            return
        }
        if type == "bless" && !contentId.isEmpty {
            env.router.pendingScheduleDetailKind = "ANNIVERSARY"
            env.router.pendingScheduleDetailId = contentId
            env.router.open(.schedule)
            return
        }
        if contentType == "reminder" || contentType == "anniversary" {
            let raw = String((item.createdAt ?? "").prefix(10))
            let day = raw.count == 10 ? raw : IhomyFormat.todayISO()
            env.router.pendingScheduleDate = day
            env.router.open(.schedule)
        }
    }

    private func typeLabel(_ raw: String?) -> String {
        switch (raw ?? "").lowercased() {
        case "reply": return "回复"
        case "system": return "系统"
        case "family_notice": return "家庭通知"
        case "item_expiry": return "食材预警"
        case "reminder": return "提醒"
        case "anniversary": return "纪念日"
        case "bless": return "祝福"
        default: return "评论"
        }
    }
}

private struct NotificationActionButtonStyle: ViewModifier {
    let palette: ThemePalette

    func body(content: Content) -> some View {
        if palette.isWarm {
            content.buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
        } else {
            content
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(palette.card, in: Capsule())
                .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
                .buttonStyle(.plain)
        }
    }
}

/// Web `formatRelativeTime`:刚才 / N 分钟前 / N 小时前 / N 天前。
func notificationRelativeTime(_ raw: String?, now: Date = Date()) -> String {
    guard let date = notificationParseDate(raw) else { return raw ?? "" }
    let diff = now.timeIntervalSince(date)
    if diff < 60 { return "刚才" }
    if diff < 3600 { return "\(Int(diff / 60)) 分钟前" }
    if diff < 86400 { return "\(Int(diff / 3600)) 小时前" }
    return "\(Int(diff / 86400)) 天前"
}

func notificationParseDate(_ raw: String?) -> Date? {
    guard let raw else { return nil }
    let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !text.isEmpty else { return nil }
    let iso = ISO8601DateFormatter()
    iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    if let date = iso.date(from: text) { return date }
    iso.formatOptions = [.withInternetDateTime]
    if let date = iso.date(from: text) { return date }
    let formatter = DateFormatter()
    formatter.locale = Locale(identifier: "zh_CN")
    formatter.timeZone = .current
    for pattern in [
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSS",
        "yyyy-MM-dd'T'HH:mm:ss.SSS",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss.SSS",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd"
    ] {
        formatter.dateFormat = pattern
        if let date = formatter.date(from: text) { return date }
    }
    return nil
}
