import SwiftUI
import UIKit

// MARK: - 头像 / 家庭封面 / 图片

func chatPresenceColor(_ status: String, palette: ThemePalette) -> Color {
    switch status {
    case "ONLINE": return palette.green
    case "BUSY": return palette.danger
    case "AWAY": return palette.warning
    default: return palette.textTertiary
    }
}

/// 聊天头像:站内图片 / 首字兜底,右下角可带在线状态点。
struct ChatAvatarView: View {
    @Environment(AppEnvironment.self) private var env
    let path: String?
    let name: String
    let size: CGFloat
    var status: String? = nil

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            if let path, !path.isEmpty {
                ChatRemoteImage(
                    path: path,
                    contentMode: .fill,
                    placeholder: { avatarFallback(palette) },
                    failure: { avatarFallback(palette) }
                )
            } else {
                avatarFallback(palette)
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .overlay(alignment: .bottomTrailing) {
            if let status {
                let dot = max(7, size * 0.3)
                Circle()
                    .fill(chatPresenceColor(status, palette: palette))
                    .frame(width: dot, height: dot)
                    .overlay(Circle().strokeBorder(palette.card, lineWidth: 1.5))
                    .offset(x: 1, y: 1)
            }
        }
    }

    @ViewBuilder
    private func avatarFallback(_ palette: ThemePalette) -> some View {
        if let path, !path.isEmpty {
            ZStack {
                palette.backgroundSecondary
                Image(systemName: "person.fill")
                    .font(.system(size: size * 0.45))
                    .foregroundStyle(palette.textTertiary)
            }
        } else {
            ZStack {
                palette.brand.opacity(0.15)
                Text(String(name.prefix(1)).uppercased())
                    .font(.system(size: max(10, size * 0.42), weight: .semibold))
                    .foregroundStyle(palette.brand)
            }
        }
    }
}

/// 家庭封面:封面图 / 小屋图标兜底,圆角方形。
struct ChatFamilyCoverView: View {
    @Environment(AppEnvironment.self) private var env
    let path: String?
    let size: CGFloat

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            if let path, !path.isEmpty {
                ChatRemoteImage(
                    path: path,
                    contentMode: .fill,
                    placeholder: { fallback(palette) },
                    failure: { fallback(palette) }
                )
            } else {
                fallback(palette)
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: max(5, size * 0.26), style: .continuous))
    }

    @ViewBuilder
    private func fallback(_ palette: ThemePalette) -> some View {
        ZStack {
            palette.brand.opacity(0.14)
            Image(systemName: "house.fill")
                .font(.system(size: size * 0.44))
                .foregroundStyle(palette.brand)
        }
    }
}

private let chatRemoteImageCache: NSCache<NSString, UIImage> = {
    let cache = NSCache<NSString, UIImage>()
    cache.countLimit = 160
    return cache
}()

/// 聊天模块内带鉴权的远程图片(站内图片走 Bearer,外部图片不带令牌)。
private struct ChatRemoteImage<Placeholder: View, Failure: View>: View {
    @Environment(AppEnvironment.self) private var env
    let path: String
    let contentMode: ContentMode
    let onFailure: (() -> Void)?
    let placeholder: () -> Placeholder
    let failure: () -> Failure

    @State private var image: UIImage?
    @State private var failed = false

    init(
        path: String,
        contentMode: ContentMode = .fill,
        onFailure: (() -> Void)? = nil,
        @ViewBuilder placeholder: @escaping () -> Placeholder,
        @ViewBuilder failure: @escaping () -> Failure
    ) {
        self.path = path
        self.contentMode = contentMode
        self.onFailure = onFailure
        self.placeholder = placeholder
        self.failure = failure
    }

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else if failed {
                failure()
            } else {
                placeholder()
            }
        }
        .task(id: "\(env.session.sessionGeneration)|\(path)") { await load() }
    }

    @MainActor
    private func load() async {
        guard !path.isEmpty else {
            failed = true
            onFailure?()
            return
        }
        let generation = env.session.sessionGeneration
        let cacheKey = "\(env.session.familyScopeKey)|\(generation)|\(path)" as NSString
        if let cached = chatRemoteImageCache.object(forKey: cacheKey) {
            image = cached
            failed = false
            return
        }
        image = nil
        failed = false
        guard let base = AppConfig.fileURL(path) else {
            failed = true
            onFailure?()
            return
        }
        let isExternal = !AppConfig.isSameOrigin(base)
        do {
            let data: Data
            if isExternal || !env.session.isLoggedIn {
                data = try await env.http.rawData(base)
            } else {
                data = try await env.api.rawFileData(url: base)
            }
            guard !Task.isCancelled, env.session.sessionGeneration == generation else { return }
            if let decoded = UIImage(data: data) {
                chatRemoteImageCache.setObject(decoded, forKey: cacheKey)
                image = decoded
                failed = false
            } else {
                failed = true
                onFailure?()
            }
        } catch is CancellationError {
            // 视图离开取消加载,保留占位
        } catch {
            failed = true
            onFailure?()
        }
    }
}

// MARK: - 消息列表

private struct ChatBottomMaxYKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = nextValue()
    }
}

/// 暖居消息区横线信纸底(Web `repeating-linear-gradient(transparent 0 27px, line 27px 28px)`)。
private struct ChatRuledLinesBackground: View {
    let palette: ThemePalette

    var body: some View {
        Canvas { context, size in
            var y: CGFloat = 27
            while y < size.height {
                context.fill(
                    Path(CGRect(x: 0, y: y, width: size.width, height: 1)),
                    with: .color(palette.line)
                )
                y += 28
            }
        }
        .allowsHitTesting(false)
    }
}

/// 对应 Web `components/chat/ChatMessages.vue`。
struct ChatMessageListView: View {
    @Environment(AppEnvironment.self) private var env
    let store: ChatStore

    @State private var atBottom = true
    @State private var liveNewCount = 0
    @State private var liveNewFirstId: Int64?
    @State private var flashId: Int64?

    private let nearBottomPx: CGFloat = 80

    private var messages: [ChatMessage] { store.activeMessages }

    private var conversationKey: String {
        "\(store.activePeer.map(String.init) ?? "home")|\(store.activeRoomId.map(String.init) ?? "home")"
    }

    private var jumpTarget: (count: Int, firstId: Int64)? {
        if liveNewCount > 0, let first = liveNewFirstId {
            return (liveNewCount, first)
        }
        if let anchor = store.unreadAnchor,
           anchor.peerId == store.activePeer,
           anchor.roomId == store.activeRoomId {
            return (anchor.count, anchor.firstId)
        }
        return nil
    }

    private var jumpCount: Int { jumpTarget?.count ?? 0 }

    var body: some View {
        let palette = env.theme.palette
        Group {
            if messages.isEmpty {
                emptyOrError(palette: palette)
            } else {
                GeometryReader { outer in
                    let insetH: CGFloat = palette.isWarm
                        ? (env.layout.isMobileLayout ? 10 : max(8, min(18, outer.size.width * 0.014)))
                        : 4
                    let insetV: CGFloat = palette.isWarm ? 12 : 10
                    let bodyMaxWidth = max(120, (outer.size.width - insetH * 2) * 0.78)
                    let avatarSize: CGFloat = env.layout.isMobileLayout ? 28 : 30

                    ScrollViewReader { proxy in
                        ScrollView(showsIndicators: false) {
                            LazyVStack(alignment: .leading, spacing: 14) {
                                ForEach(messages) { message in
                                    ChatMessageRow(
                                        message: message,
                                        myId: store.myId,
                                        myName: myName,
                                        myAvatar: env.session.user?.avatar,
                                        myFamilyId: store.myFamilyId,
                                        fontSize: store.textSize,
                                        textColor: store.textColor,
                                        bodyMaxWidth: bodyMaxWidth,
                                        avatarSize: avatarSize,
                                        flash: flashId == message.id
                                    )
                                    .id(message.id)
                                }
                                Color.clear
                                    .frame(height: 1)
                                    .background(
                                        GeometryReader { geo in
                                            Color.clear.preference(
                                                key: ChatBottomMaxYKey.self,
                                                value: geo.frame(in: .named("chatScroll")).maxY
                                            )
                                        }
                                    )
                                    .id("chat-bottom")
                            }
                            .padding(.horizontal, insetH)
                            .padding(.vertical, insetV)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .coordinateSpace(name: "chatScroll")
                        .background {
                            if palette.isWarm {
                                ChatRuledLinesBackground(palette: palette)
                            }
                        }
                        .onPreferenceChange(ChatBottomMaxYKey.self) { bottom in
                            let near = bottom - outer.size.height <= nearBottomPx
                            if near {
                                atBottom = true
                                if liveNewCount > 0 {
                                    liveNewCount = 0
                                    liveNewFirstId = nil
                                }
                            } else {
                                atBottom = false
                            }
                        }
                        .task(id: conversationKey) {
                            liveNewCount = 0
                            liveNewFirstId = nil
                            atBottom = true
                            do { try await Task.sleep(nanoseconds: 60_000_000) } catch { return }
                            withAnimation(.easeOut(duration: 0.18)) {
                                proxy.scrollTo("chat-bottom", anchor: .bottom)
                            }
                            do { try await Task.sleep(nanoseconds: 260_000_000) } catch { return }
                            if atBottom {
                                proxy.scrollTo("chat-bottom", anchor: .bottom)
                            }
                        }
                        .onChange(of: store.lastIncoming?.id) { _, _ in
                            guard let incoming = store.lastIncoming, belongsHere(incoming) else { return }
                            let mine = incoming.senderId == store.myId
                            if mine {
                                atBottom = true
                                liveNewCount = 0
                                liveNewFirstId = nil
                                scrollToBottom(proxy, animated: true)
                                pinIfSticky(proxy)
                            } else if atBottom {
                                scrollToBottom(proxy, animated: true)
                                pinIfSticky(proxy)
                            } else {
                                if liveNewFirstId == nil { liveNewFirstId = incoming.id }
                                liveNewCount += 1
                            }
                        }
                        .onChange(of: messages.count) { _, _ in
                            if atBottom {
                                scrollToBottom(proxy, animated: false)
                                pinIfSticky(proxy)
                            }
                        }
                        .overlay(alignment: .topTrailing) {
                            if jumpCount > 0 {
                                Button {
                                    jumpToFirstUnread(proxy, palette: palette)
                                } label: {
                                    Text("\(jumpCount) 条新消息")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundStyle(palette.brandText)
                                        .lineLimit(1)
                                        .padding(.vertical, 4)
                                        .padding(.horizontal, 12)
                                        .background(palette.brand.opacity(0.92), in: Capsule())
                                        .overlay(Capsule().strokeBorder(palette.brand.opacity(0.4), lineWidth: 1))
                                        .shadow(color: Color.black.opacity(0.16), radius: 8, x: 0, y: 4)
                                }
                                .buttonStyle(.plain)
                                .padding(.top, 6)
                                .padding(.trailing, 6)
                                .accessibilityLabel("跳到第一条未读")
                            }
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var myName: String {
        if let nickname = env.session.user?.nickname, !nickname.isEmpty { return nickname }
        if let username = env.session.user?.username, !username.isEmpty { return username }
        return "我"
    }

    @ViewBuilder
    private func emptyOrError(palette: ThemePalette) -> some View {
        if let error = store.historyError {
            VStack {
                Spacer(minLength: 0)
                ErrorBanner(message: error) { retryHistory() }
                    .padding(.horizontal, 18)
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if !store.activeLoaded {
            LoadingBlock()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            VStack {
                Spacer(minLength: 0)
                Text("还没有消息，说点什么吧")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textTertiary)
                    .multilineTextAlignment(.center)
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func retryHistory() {
        Task {
            if let peer = store.activePeer {
                await store.loadDmHistory(peer, force: true)
            } else if let room = store.activeRoomId {
                await store.loadRoomHistory(room, force: true)
            } else {
                await store.loadHistory(force: true, markRead: store.isViewingHome)
            }
        }
    }

    private func belongsHere(_ message: ChatMessage) -> Bool {
        if let peer = message.dm?.userId {
            return store.activePeer == peer
        }
        let room = message.roomId(ownFamilyId: store.myFamilyId)
        if let own = store.myFamilyId {
            let active = store.activeRoomId ?? own
            return room == active
        }
        return store.activeRoomId == nil
    }

    private func scrollToBottom(_ proxy: ScrollViewProxy, animated: Bool) {
        if animated {
            withAnimation(.easeOut(duration: 0.18)) {
                proxy.scrollTo("chat-bottom", anchor: .bottom)
            }
        } else {
            proxy.scrollTo("chat-bottom", anchor: .bottom)
        }
    }

    private func pinIfSticky(_ proxy: ScrollViewProxy) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.32) {
            if atBottom {
                proxy.scrollTo("chat-bottom", anchor: .bottom)
            }
        }
    }

    private func jumpToFirstUnread(_ proxy: ScrollViewProxy, palette: ThemePalette) {
        guard let target = jumpTarget else { return }
        let resolved = messages.first(where: { $0.id >= target.firstId })?.id
        if let resolved {
            withAnimation(.easeInOut(duration: 0.24)) {
                proxy.scrollTo(resolved, anchor: .top)
            }
            flashId = resolved
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: 1_600_000_000)
                if flashId == resolved { flashId = nil }
            }
        } else {
            withAnimation(.easeInOut(duration: 0.24)) {
                proxy.scrollTo("chat-bottom", anchor: .bottom)
            }
        }
        liveNewCount = 0
        liveNewFirstId = nil
        store.clearUnreadAnchor()
    }
}

// MARK: - 单条消息

private struct ChatMessageRow: View {
    @Environment(AppEnvironment.self) private var env
    let message: ChatMessage
    let myId: Int64?
    let myName: String
    let myAvatar: String?
    let myFamilyId: Int64?
    let fontSize: Int
    let textColor: String
    let bodyMaxWidth: CGFloat
    let avatarSize: CGFloat
    let flash: Bool
    @State private var protecting = false
    @State private var choosingReport = false
    @State private var reporting = false
    @State private var reportStatus: String?

    private func reportMessage(_ reason: String) {
        guard !reporting, let actor = myId, let family = myFamilyId,
              let sender = message.senderId, actor != sender, message.id > 0 else { return }
        let channel = message.recipientId != nil || message.dm != nil ? "DM" : "ROOM"
        let note = "\(reason):\(channel):\(message.id):\(actor):\(family)"
        let generation = env.session.sessionGeneration
        reporting = true
        Task { @MainActor in
            defer { reporting = false }
            guard env.session.user?.id == actor, env.session.user?.familyId == family,
                  env.session.sessionGeneration == generation else { return }
            do {
                try await env.api.postVoid("/store/actions", body: StoreActionRequest(
                    action: "REPORT_MESSAGE", target: sender, note: note, password: nil))
                if generation == env.session.sessionGeneration { reportStatus = "已提交举报，可在账号管理中查看进度" }
            } catch {
                if generation == env.session.sessionGeneration {
                    reportStatus = "未能确认提交，请在账号管理中检查安全守护和待处理举报"
                }
            }
        }
    }

    var body: some View {
        let palette = env.theme.palette
        let mine = message.senderId == myId
        HStack(alignment: .top, spacing: 10) {
            if mine {
                Spacer(minLength: 0)
                bodyColumn(mine: true, palette: palette)
                avatarView(mine: true)
            } else {
                avatarView(mine: false)
                bodyColumn(mine: false, palette: palette)
                Spacer(minLength: 0)
            }
        }
        .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
    }

    @ViewBuilder
    private func avatarView(mine: Bool) -> some View {
        if mine {
            ChatAvatarView(path: myAvatar, name: myName, size: avatarSize)
        } else {
            ChatAvatarView(
                path: message.senderAvatar,
                name: message.senderName ?? "家人",
                size: avatarSize
            )
        }
    }

    @ViewBuilder
    private func bodyColumn(mine: Bool, palette: ThemePalette) -> some View {
        VStack(alignment: mine ? .trailing : .leading, spacing: 4) {
            HStack(spacing: 8) {
                Text(metaText)
                    .font(.system(size: env.layout.isMobileLayout ? 11 : 12))
                    .multilineTextAlignment(mine ? .trailing : .leading)
                    .lineLimit(2)
                if !mine, myId != nil, myFamilyId != nil, message.id > 0, (message.senderId ?? 0) > 0 {
                    Button { choosingReport = true } label: {
                        Image(systemName: "flag").font(.caption).padding(5).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("举报这条消息")
                    .disabled(reporting)
                    .confirmationDialog("举报这条消息", isPresented: $choosingReport, titleVisibility: .visible) {
                        Button("通信保护") { protecting = true }
                        Button("骚扰") { reportMessage("ABUSE") }
                        Button("垃圾信息") { reportMessage("SPAM") }
                        Button("泄露隐私") { reportMessage("PRIVACY") }
                        Button("危险内容") { reportMessage("HARM") }
                        Button("取消", role: .cancel) {}
                    } message: {
                        Text("选择原因后提交给系统审核人。仅附消息编号、会话类型和相关账号信息，不附正文，不会自动屏蔽。")
                    }
                    .sheet(isPresented: $protecting) {
                        if let peer = message.senderId {
                            ChatProtectionSheet(peer: peer, actor: myId, family: myFamilyId)
                        }
                    }
                    .alert("消息举报", isPresented: Binding(get: { reportStatus != nil }, set: { if !$0 { reportStatus = nil } })) {
                        Button("知道了") { reportStatus = nil }
                    } message: { Text(reportStatus ?? "") }
                }
            }
            .foregroundStyle(palette.textSecondary)
            if message.isText {
                textBubble(mine: mine, palette: palette)
            } else {
                ChatMessageCardView(message: message, titleFallback: "内容")
                    .padding(4)
            }
        }
        .frame(maxWidth: bodyMaxWidth, alignment: mine ? .trailing : .leading)
    }

    private var metaText: String {
        var parts: [String] = []
        if let name = message.senderName, !name.isEmpty { parts.append(name) }
        if let family = message.senderFamilyName, !family.isEmpty {
            parts.append("来自 \(family)")
        }
        let time = chatMessageTime(message.createdAt)
        if !time.isEmpty { parts.append(time) }
        return parts.joined(separator: " · ")
    }

    @ViewBuilder
    private func textBubble(mine: Bool, palette: ThemePalette) -> some View {
        let tl: CGFloat = palette.isWarm ? (mine ? 12 : 2) : 8
        let tr: CGFloat = palette.isWarm ? (mine ? 2 : 12) : 8
        let shape = UnevenRoundedRectangle(
            topLeadingRadius: tl,
            bottomLeadingRadius: 12,
            bottomTrailingRadius: 12,
            topTrailingRadius: tr,
            style: .continuous
        )
        let bg = palette.isWarm
            ? (mine ? palette.cardSecondary : palette.card)
            : (mine ? palette.brand.opacity(0.16) : palette.cardSecondary)
        let fg = mine && !textColor.isEmpty
            ? chatColorFromHex(textColor, fallback: palette.text)
            : palette.text
        Text(message.content ?? "")
            .font(.system(size: CGFloat(fontSize)))
            .lineSpacing(max(2, CGFloat(fontSize) * 0.45))
            .foregroundStyle(fg)
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.vertical, 8)
            .padding(.horizontal, env.layout.isMobileLayout ? 10 : 12)
            .background(bg, in: shape)
            .overlay {
                if palette.isWarm {
                    shape.strokeBorder(palette.border, lineWidth: 1)
                }
            }
            .overlay {
                if flash {
                    shape.strokeBorder(palette.brand.opacity(0.55), lineWidth: 2)
                }
            }
            .transition(.opacity.combined(with: .move(edge: .bottom)))
    }
}

// MARK: - 卡片消息

private struct ChatMessageCardView: View {
    @Environment(AppEnvironment.self) private var env
    let message: ChatMessage
    let titleFallback: String

    var body: some View {
        switch message.type {
        case ChatMsgType.image:
            ChatImageMessageView(message: message)
        case ChatMsgType.link:
            ChatLinkCardView(message: message)
        case ChatMsgType.card:
            ChatObjectCardView(message: message)
        case ChatMsgType.gameInvite:
            ChatGameInviteCardView(message: message)
        case ChatMsgType.call:
            ChatCallCardView(message: message)
        default:
            Text(fallbackText)
                .font(.system(size: 14))
                .foregroundStyle(env.theme.palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var fallbackText: String {
        if let content = message.content, !content.isEmpty { return content }
        return "[内容无法显示]"
    }
}

/// 图片消息卡(对齐 `cards/MsgImageCard.vue`)。
private struct ChatImageMessageView: View {
    @Environment(AppEnvironment.self) private var env
    let message: ChatMessage

    var body: some View {
        let palette = env.theme.palette
        let payload = chatParsePayload(message.payload)
        let url = chatString(payload["url"])
        VStack(alignment: .leading, spacing: 4) {
            if url.isEmpty {
                broken(palette)
            } else {
                ChatRemoteImage(
                    path: url,
                    contentMode: .fit,
                    placeholder: {
                        ZStack {
                            palette.backgroundSecondary
                            ProgressView()
                                .tint(palette.brand)
                        }
                        .frame(width: 180, height: 120)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    },
                    failure: {
                        broken(palette)
                    }
                )
                .frame(maxWidth: 280, maxHeight: 320, alignment: .leading)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            if let caption = message.content, !caption.isEmpty {
                Text(caption)
                    .font(.system(size: 14))
                    .lineSpacing(4)
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: 280, alignment: .leading)
    }

    @ViewBuilder
    private func broken(_ palette: ThemePalette) -> some View {
        Text("图片加载失败")
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .multilineTextAlignment(.center)
            .padding(.vertical, 18)
            .padding(.horizontal, 22)
            .frame(maxWidth: .infinity)
            .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

/// 站外链接卡(对齐 `cards/MsgLinkCard.vue`)。
private struct ChatLinkCardView: View {
    @Environment(AppEnvironment.self) private var env
    let message: ChatMessage
    @State private var thumbFailed = false

    var body: some View {
        let palette = env.theme.palette
        let payload = chatParsePayload(message.payload)
        let url = message.content ?? ""
        let title = chatString(payload["title"])
        let desc = chatString(payload["description"])
        let image = chatString(payload["image"])
        let siteName = chatString(payload["siteName"])
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)

        Button {
            if let target = URL(string: url),
               let scheme = target.scheme?.lowercased(),
               scheme == "http" || scheme == "https" {
                UIApplication.shared.open(target)
            }
        } label: {
            HStack(alignment: .center, spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(title.isEmpty ? url : title)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    if !desc.isEmpty {
                        Text(desc)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                    }
                    Text(hostText(siteName: siteName, url: url))
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                        .padding(.top, 2)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                if !image.isEmpty && !thumbFailed {
                    ChatRemoteImage(
                        path: image,
                        contentMode: .fill,
                        onFailure: { thumbFailed = true },
                        placeholder: { palette.backgroundSecondary },
                        failure: { palette.backgroundSecondary }
                    )
                    .frame(width: 72, height: 72)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                }
            }
            .padding(.vertical, 10)
            .padding(.horizontal, 12)
            .frame(maxWidth: 320, alignment: .leading)
            .background(palette.backgroundSecondary, in: shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
            .contentShape(shape)
        }
        .buttonStyle(.plain)
    }

    private func hostText(siteName: String, url: String) -> String {
        if !siteName.isEmpty { return siteName }
        if let host = URL(string: url)?.host, !host.isEmpty { return host }
        return url
    }
}

/// 站内对象卡(对齐 `cards/MsgObjectCard.vue`)。
private struct ChatObjectCardView: View {
    @Environment(AppEnvironment.self) private var env
    let message: ChatMessage
    @State private var coverFailed = false

    var body: some View {
        let palette = env.theme.palette
        let payload = chatParsePayload(message.payload)
        let objType = chatString(payload["objType"]).uppercased()
        let url = chatString(payload["url"])
        let sub = chatString(payload["sub"])
        let cover = chatString(payload["cover"])
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)

        Button {
            openInternal(url)
        } label: {
            HStack(alignment: .center, spacing: 10) {
                if !cover.isEmpty && !coverFailed {
                    ChatRemoteImage(
                        path: cover,
                        contentMode: .fill,
                        onFailure: { coverFailed = true },
                        placeholder: { palette.backgroundSecondary },
                        failure: { iconView(objType: objType, palette: palette) }
                    )
                    .frame(width: 46, height: 46)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                } else {
                    iconView(objType: objType, palette: palette)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(message.content ?? "")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    if !sub.isEmpty {
                        Text(sub)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                    Text(kindText(objType))
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.top, 1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.vertical, 10)
            .padding(.horizontal, 12)
            .frame(maxWidth: 300, alignment: .leading)
            .background(palette.backgroundSecondary, in: shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
            .contentShape(shape)
        }
        .buttonStyle(.plain)
        .disabled(chatCardURL(url) == nil)
    }

    @ViewBuilder
    private func iconView(objType: String, palette: ThemePalette) -> some View {
        ZStack {
            palette.brand.opacity(0.12)
            Image(systemName: iconName(objType))
                .font(.system(size: 20, weight: .medium))
                .foregroundStyle(palette.brand)
        }
        .frame(width: 46, height: 46)
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private func iconName(_ type: String) -> String {
        switch type {
        case "ALBUM": return "photo.on.rectangle.angled"
        case "PHOTO": return "camera"
        case "VIDEO": return "film"
        case "BLOG": return "doc.text"
        case "DIARY": return "book.closed"
        case "BOOK": return "book"
        case "WISH": return "star"
        default: return "doc.text"
        }
    }

    private func kindText(_ type: String) -> String {
        switch type {
        case "ALBUM": return "相册"
        case "PHOTO": return "照片"
        case "VIDEO": return "视频"
        case "BLOG": return "博客"
        case "DIARY": return "日记"
        case "BOOK": return "图书"
        case "WISH": return "愿望"
        default: return type
        }
    }

    private func openInternal(_ raw: String) {
        guard let url = chatCardURL(raw) else { return }
        let clean = WebRouteResolver.cleanPath(raw)
        let comps = clean.split(separator: "/").map(String.init)
        if comps.first == "video" {
            env.router.open(.cinema)
            return
        }
        if WebRouteResolver.route(for: url.path) != nil {
            env.handle(url: url)
            return
        }
        let title = message.content ?? "内容"
        env.router.open(.web(path: raw, title: title))
    }
}

/// 游戏邀请卡(对齐 `cards/MsgGameInviteCard.vue`)。
private struct ChatGameInviteCardView: View {
    @Environment(AppEnvironment.self) private var env
    let message: ChatMessage

    var body: some View {
        let palette = env.theme.palette
        let payload = chatParsePayload(message.payload)
        let gameCode = chatString(payload["gameCode"])
        let game = ChatGameOption.find(gameCode)
        let roomId = chatInt64(payload["roomId"]) ?? 0
        let matchId = chatInt64(payload["matchId"]) ?? 0
        let gameName: String = {
            if let game { return game.title }
            if let content = message.content, !content.isEmpty { return content }
            return gameCode
        }()
        let sender = message.senderName ?? ""
        let hint = roomId > 0
            ? "\(sender) 开了一间游戏房,点进来一起玩"
            : "\(sender) 邀请你一起玩"
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)

        HStack(alignment: .center, spacing: 10) {
            ZStack {
                palette.brand.opacity(0.14)
                Image(systemName: game?.symbol ?? "gamecontroller")
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(palette.brand)
            }
            .frame(width: 40, height: 40)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

            VStack(alignment: .leading, spacing: 2) {
                Text(gameName)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Text(hint)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if roomId > 0 {
                actionButton(title: "进入房间") {
                    env.router.open(.web(path: "/games/room/\(roomId)", title: gameName))
                }
            } else if matchId > 0 {
                actionButton(title: "进入对战") {
                    env.router.open(.web(path: "/games/match/\(matchId)", title: gameName))
                }
            } else if let game {
                actionButton(title: "一起玩") {
                    env.router.open(.web(path: game.route, title: game.title))
                }
            }
        }
        .padding(.vertical, 10)
        .padding(.horizontal, 12)
        .frame(maxWidth: 300, alignment: .leading)
        .background(palette.brand.opacity(0.08), in: shape)
        .overlay(shape.strokeBorder(palette.brand.opacity(0.22), lineWidth: 1))
    }

    @ViewBuilder
    private func actionButton(title: String, action: @escaping () -> Void) -> some View {
        let palette = env.theme.palette
        Button(action: action) {
            Text(title)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(palette.brandText)
                .padding(.vertical, 5)
                .padding(.horizontal, 10)
                .background(palette.brand, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// 通话记录卡(对齐 `cards/MsgCallCard.vue`)。
private struct ChatCallCardView: View {
    @Environment(AppEnvironment.self) private var env
    let message: ChatMessage

    var body: some View {
        let palette = env.theme.palette
        let payload = chatParsePayload(message.payload)
        let media = chatString(payload["media"]).uppercased() == "VIDEO" ? "VIDEO" : "AUDIO"
        let result = chatString(payload["result"]).uppercased()
        let seconds = chatDouble(payload["duration"]) ?? 0
        let isMissed = result == "MISSED" || result == "REJECTED"
        let title: String = switch result {
        case "ANSWERED": "通话已接通"
        case "REJECTED": "对方拒绝了通话"
        case "CANCELLED": "已取消"
        default: "未接听"
        }
        let mediaText = media == "VIDEO" ? "视频通话" : "语音通话"
        let durationText = formatDuration(seconds)

        HStack(alignment: .center, spacing: 9) {
            Image(systemName: media == "VIDEO" ? "video" : "phone")
                .font(.system(size: 17, weight: .medium))
                .foregroundStyle(isMissed ? palette.danger : palette.brand)
            VStack(alignment: .leading, spacing: 1) {
                Text(title)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                Text(durationText.isEmpty ? mediaText : "\(mediaText) · \(durationText)")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .padding(.vertical, 2)
    }

    private func formatDuration(_ raw: Double) -> String {
        guard raw.isFinite, raw > 0 else { return "" }
        let total = Int(raw.rounded())
        let m = total / 60
        let s = total % 60
        return String(format: "%d:%02d", m, s)
    }
}
