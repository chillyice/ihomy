import SwiftUI

struct NotificationItem: Decodable, Identifiable {
    let id: Int64
    let type: String?
    let content: String?
    let contentType: String?
    let contentId: Int64?
    let isRead: Bool?
    let createdAt: String?
}

/// 通知列表:置顶未读,支持单条/全部已读,点击后按内容类型跳转。
struct NotificationListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [NotificationItem] = []
    @State private var unread = 0
    @State private var loading = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("未读 \(unread) 条")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                    Spacer()
                    Button("全部已读") { Task { await markAllRead() } }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        .disabled(unread == 0)
                }
                .padding(.horizontal, 2)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if items.isEmpty {
                    EmptyStateView(icon: "bell.slash", title: "暂时没有通知", message: "新的批注、提醒与点赞会出现在这里。")
                } else {
                    ForEach(items) { item in
                        notificationRow(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("通知")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
    }

    private func notificationRow(_ item: NotificationItem, palette: ThemePalette) -> some View {
        Button {
            Task { await handleTap(item) }
        } label: {
            CardBox(padding: 12) {
                HStack(alignment: .top, spacing: 10) {
                    Circle()
                        .fill(item.isRead == true ? palette.border : palette.brand)
                        .frame(width: 8, height: 8)
                        .padding(.top, 6)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(item.content ?? "新通知")
                            .font(.subheadline.weight(item.isRead == true ? .regular : .semibold))
                            .foregroundStyle(palette.text)
                            .multilineTextAlignment(.leading)
                            .fixedSize(horizontal: false, vertical: true)
                        HStack(spacing: 6) {
                            if let type = item.type, !type.isEmpty {
                                TagChip(text: typeLabel(type), tint: palette.textSecondary)
                            }
                            if let createdAt = item.createdAt {
                                Text(createdAt)
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                            }
                        }
                    }
                    Spacer(minLength: 0)
                    if item.isRead != true {
                        Image(systemName: "chevron.right")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(palette.textTertiary)
                            .padding(.top, 4)
                    }
                }
            }
        }
        .buttonStyle(.plain)
    }

    private func typeLabel(_ raw: String) -> String {
        switch raw {
        case "COMMENT": return "批注"
        case "LIKE": return "喜欢"
        case "REMINDER": return "提醒"
        case "SYSTEM": return "系统"
        case "WISH": return "心愿"
        case "BLESS": return "祝福"
        default: return raw
        }
    }

    private func destination(for item: NotificationItem) -> NativeRoute? {
        let contentType = (item.contentType ?? "").lowercased()
        let contentId = item.contentId
        switch contentType {
        case "blog":
            if let id = contentId {
                return .web(path: "/blog/\(id)", title: "博客")
            }
            return .blog
        case "diary":
            return .diary
        case "photo", "album":
            return .album
        case "item":
            return .item
        case "bless", "reminder", "anniversary":
            return .plan
        case "health":
            return .health
        default:
            return nil
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            items = try await env.api.get("/notification/list")
            unread = (try? await env.api.get("/notification/unread-count")) ?? 0
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func handleTap(_ item: NotificationItem) async {
        if item.isRead != true {
            do {
                try await env.api.putVoid("/notification/\(item.id)/read", body: EmptyBody())
                if let index = items.firstIndex(where: { $0.id == item.id }) {
                    let old = items[index]
                    items[index] = NotificationItem(
                        id: old.id,
                        type: old.type,
                        content: old.content,
                        contentType: old.contentType,
                        contentId: old.contentId,
                        isRead: true,
                        createdAt: old.createdAt
                    )
                }
                unread = max(unread - 1, 0)
            } catch {
                errorText = apiMessage(error)
            }
        }
        if let route = destination(for: item) {
            env.router.open(route)
        }
    }

    private func markAllRead() async {
        do {
            try await env.api.putVoid("/notification/read-all", body: EmptyBody())
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
