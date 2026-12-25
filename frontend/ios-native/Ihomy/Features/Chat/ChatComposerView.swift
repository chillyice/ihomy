import SwiftUI
import PhotosUI
import UIKit

// MARK: - 聊天输入区(对齐 Web `components/chat/ChatComposer.vue`)

struct ChatComposerView: View {
    @Environment(AppEnvironment.self) private var env
    let store: ChatStore

    @State private var draft = ""
    @State private var pendingCard: ChatPendingCard?
    @State private var uploading = false
    @State private var showTextStyle = false
    @State private var showEmoji = false
    @State private var showPicker = false
    @State private var showGame = false
    @State private var showCall = false
    @State private var showLink = false
    @State private var showImagePicker = false
    @State private var imageSelection: PhotosPickerItem?
    @FocusState private var inputFocused: Bool

    private var connected: Bool { store.socketStatus == .open }
    private var trimmedDraft: String { draft.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var canSend: Bool {
        connected && !uploading && (!trimmedDraft.isEmpty || pendingCard != nil)
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            toolbar(palette)
            if let pendingCard {
                pendingRow(pendingCard, palette: palette)
            }
            inputRow(palette)
            HStack {
                Spacer()
                Text("\(draft.count)/\(ChatRules.draftMax)")
                    .font(.system(size: 10))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.trailing, 4)
            .padding(.top, -4)
        }
        .padding(.horizontal, 10)
        .padding(.top, 8)
        .padding(.bottom, 8)
        .background(palette.card.opacity(palette.isWarm ? 0.72 : 1))
        .overlay(alignment: .top) {
            Rectangle().fill(palette.line).frame(height: 1)
        }
        .photosPicker(isPresented: $showImagePicker, selection: $imageSelection, matching: .images, photoLibrary: .shared())
        .onChange(of: imageSelection) { _, item in
            guard let item else { return }
            Task { await sendImage(item) }
        }
        .onChange(of: draft) { _, value in
            if value.count > ChatRules.draftMax {
                draft = String(value.prefix(ChatRules.draftMax))
            }
        }
        .sheet(isPresented: $showTextStyle) {
            ChatTextStylePanel(store: store)
        }
        .sheet(isPresented: $showEmoji) {
            ChatEmojiPanel { emoji in
                if draft.count + emoji.count <= ChatRules.draftMax { draft += emoji }
            }
        }
        .sheet(isPresented: $showPicker) {
            ChatObjectPickerView { item in
                guard let payload = chatBuildCardPayload(item) else { return }
                pendingCard = ChatPendingCard(msgType: ChatMsgType.card, content: item.title, payload: payload)
            }
        }
        .sheet(isPresented: $showGame) {
            ChatGamePickerView { game in
                guard let payload = chatBuildGamePayload(game.code) else { return }
                pendingCard = ChatPendingCard(msgType: ChatMsgType.gameInvite, content: game.title, payload: payload)
            }
        }
        .sheet(isPresented: $showLink) {
            ChatLinkDialogView(store: store) {
                pendingCard = nil
            }
        }
        .sheet(isPresented: $showCall) {
            ChatCallPickerView()
        }
    }

    // MARK: 工具条

    private func toolbar(_ palette: ThemePalette) -> some View {
        HStack(spacing: 2) {
            toolButton("paintbrush", "字体设置", enabled: true) { showTextStyle = true }
            Button {
                showEmoji = true
            } label: {
                Text("🙂")
                    .font(.system(size: 17))
                    .frame(width: 34, height: 32)
                    .opacity(connected ? 1 : 0.4)
            }
            .buttonStyle(.plain)
            .disabled(!connected)
            .accessibilityLabel("表情")
            toolButton("photo", "发图片", enabled: connected && !uploading) { showImagePicker = true }
            toolButton("folder", "分享站内内容", enabled: connected) { showPicker = true }
            toolButton("trophy", "游戏邀请", enabled: connected) { showGame = true }
            toolButton("phone", "通话", enabled: connected) { showCall = true }
            toolButton("link", "站外链接", enabled: connected) { showLink = true }
            Spacer(minLength: 0)
            if uploading {
                ProgressView()
                    .controlSize(.small)
                    .tint(palette.brand)
            }
        }
    }

    private func toolButton(_ symbol: String, _ label: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(env.theme.palette.textSecondary)
                .frame(width: 34, height: 32)
                .contentShape(Rectangle())
                .opacity(enabled ? 1 : 0.4)
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .accessibilityLabel(label)
    }

    private func pendingRow(_ card: ChatPendingCard, palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "paperclip")
                .font(.system(size: 12))
                .foregroundStyle(palette.brand)
            Text(card.content)
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
            Spacer(minLength: 4)
            Button {
                pendingCard = nil
            } label: {
                Image(systemName: "xmark.circle.fill")
                    .foregroundStyle(palette.textTertiary)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("移除待发送内容")
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(palette.brand.opacity(0.08), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    // MARK: 输入行

    private func inputRow(_ palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 8) {
            TextField("输入消息，回车发送", text: $draft)
                .textFieldStyle(.plain)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .padding(.horizontal, 10)
                .padding(.vertical, 9)
                .background(palette.background.opacity(palette.isWarm ? 0.55 : 0.8), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
                .disabled(uploading)
                .focused($inputFocused)
                .submitLabel(.send)
                .onSubmit { send() }
            Button {
                send()
            } label: {
                Text(uploading ? "上传中" : "发送")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brandText)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(
                        palette.brand.opacity(canSend ? 1 : 0.38),
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
            }
            .buttonStyle(.plain)
            .disabled(!canSend)
        }
    }

    private func send() {
        guard connected, !uploading else { return }
        let text = trimmedDraft
        if !text.isEmpty {
            guard store.sendText(text) else {
                env.showMobileToast("发送失败，连接可能已断开", style: .warning)
                return
            }
            draft = ""
        }
        if let card = pendingCard {
            if store.sendContent(msgType: card.msgType, content: card.content, payload: card.payload) {
                pendingCard = nil
            } else {
                env.showMobileToast("发送失败，连接可能已断开", style: .warning)
            }
        }
    }

    // MARK: 图片消息

    private func sendImage(_ item: PhotosPickerItem) async {
        uploading = true
        defer {
            uploading = false
            imageSelection = nil
        }
        do {
            guard let data = try await item.loadTransferable(type: Data.self) else {
                env.showMobileToast("图片发送失败，请重试", style: .error)
                return
            }
            if data.count > ChatRules.imageMaxBytes {
                env.showMobileToast("图片不能超过 20MB", style: .warning)
                return
            }
            guard let image = UIImage(data: data) else {
                env.showMobileToast("图片发送失败，请重试", style: .error)
                return
            }
            let encoded = chatPrepareImage(data: data, image: image)
            let result: ChatUploadResult = try await env.api.upload(
                "/file/upload",
                files: [MultipartFile(
                    field: "file",
                    filename: "chat-\(Int(Date().timeIntervalSince1970)).\(encoded.ext)",
                    mimeType: encoded.mime,
                    data: encoded.data
                )]
            )
            guard let url = result.url, !url.isEmpty else {
                env.showMobileToast("图片发送失败，请重试", style: .error)
                return
            }
            let width = Int(image.size.width * image.scale)
            let height = Int(image.size.height * image.scale)
            let caption = trimmedDraft
            let payload: [String: Any] = ["url": url, "width": width, "height": height]
            guard store.sendContent(msgType: ChatMsgType.image, content: caption, payload: payload) else {
                env.showMobileToast("发送失败，连接可能已断开", style: .warning)
                return
            }
            if !caption.isEmpty, draft.trimmingCharacters(in: .whitespacesAndNewlines) == caption {
                draft = ""
            }
        } catch {
            env.showMobileToast("图片发送失败，请重试", style: .error)
        }
    }

    private func chatPrepareImage(data: Data, image: UIImage) -> (data: Data, ext: String, mime: String) {
        let bytes = [UInt8](data.prefix(4))
        if bytes.count >= 2, bytes[0] == 0xFF, bytes[1] == 0xD8 {
            return (data, "jpg", "image/jpeg")
        }
        if bytes.count >= 4, bytes[0] == 0x89, bytes[1] == 0x50, bytes[2] == 0x4E, bytes[3] == 0x47 {
            return (data, "png", "image/png")
        }
        if let jpg = image.jpegData(compressionQuality: 0.9) {
            return (jpg, "jpg", "image/jpeg")
        }
        return (data, "jpg", "image/jpeg")
    }
}

// MARK: - 字体设置

private struct ChatTextStylePanel: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ChatStore

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("聊天字体")
                    .font(.headline)
                    .foregroundStyle(palette.text)
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .foregroundStyle(palette.textSecondary)
                }
                .buttonStyle(.plain)
            }
            HStack {
                Text("字号")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Spacer()
                Text("\(store.textSize)px")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
            }
            Slider(
                value: Binding(
                    get: { Double(store.textSize) },
                    set: { store.setTextSize(Int($0.rounded())) }
                ),
                in: Double(ChatStyleOptions.fontMin)...Double(ChatStyleOptions.fontMax),
                step: 1
            )
            .tint(palette.brand)
            Text("我的气泡颜色")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            HStack(spacing: 12) {
                ForEach(ChatStyleOptions.colors, id: \.self) { value in
                    Button {
                        store.setTextColor(value)
                    } label: {
                        ZStack {
                            if value.isEmpty {
                                Circle()
                                    .fill(palette.card)
                                    .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
                            } else {
                                Circle().fill(chatColorFromHex(value, fallback: palette.brand))
                            }
                            if store.textColor == value {
                                Image(systemName: "checkmark")
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundStyle(value.isEmpty ? palette.text : Color.white)
                            }
                        }
                        .frame(width: 28, height: 28)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(value.isEmpty ? "跟随主题" : value)
                }
            }
            Text("字号作用于全部消息，颜色只作用于自己发出的消息")
                .font(.system(size: 11.5))
                .foregroundStyle(palette.textTertiary)
            Button("恢复默认") {
                store.resetTextStyle()
            }
            .font(.system(size: 13, weight: .medium))
            .foregroundStyle(palette.brand)
            .buttonStyle(.plain)
            Spacer(minLength: 0)
        }
        .padding(20)
        .presentationDetents([.height(360)])
        .presentationDragIndicator(.visible)
        .background(palette.card)
    }
}

// MARK: - 表情

private struct ChatEmojiPanel: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onPick: (String) -> Void

    private let columns = Array(repeating: GridItem(.flexible(), spacing: 4), count: 8)

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("常用表情")
                    .font(.headline)
                    .foregroundStyle(palette.text)
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .foregroundStyle(palette.textSecondary)
                }
                .buttonStyle(.plain)
            }
            ScrollView {
                LazyVGrid(columns: columns, spacing: 8) {
                    ForEach(ChatEmojiCatalog.values, id: \.self) { emoji in
                        Button {
                            onPick(emoji)
                        } label: {
                            Text(emoji)
                                .font(.system(size: 22))
                                .frame(width: 36, height: 36)
                                .background(palette.background.opacity(0.55), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(emoji)
                    }
                }
            }
        }
        .padding(20)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .background(palette.card)
    }
}

// MARK: - 站内对象选择器

private struct ChatObjectPickerView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onPick: (ChatObjectItem) -> Void

    enum Tab: String, CaseIterable {
        case album, video, book, diary, wish

        var title: String {
            switch self {
            case .album: return "相册"
            case .video: return "视频"
            case .book: return "图书"
            case .diary: return "日记"
            case .wish: return "愿望"
            }
        }

        var symbol: String {
            switch self {
            case .album: return "photo.on.rectangle"
            case .video: return "film"
            case .book: return "book"
            case .diary: return "book.closed"
            case .wish: return "star"
            }
        }
    }

    @State private var tab: Tab = .album
    @State private var keyword = ""
    @State private var loading = true
    @State private var loadError: String?
    @State private var items: [Tab: [ChatObjectItem]] = [:]

    private var filtered: [ChatObjectItem] {
        let list = items[tab] ?? []
        let kw = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !kw.isEmpty else { return list }
        return list.filter {
            $0.title.lowercased().contains(kw) || $0.sub.lowercased().contains(kw)
        }
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("分享站内内容")
                    .font(.headline)
                    .foregroundStyle(palette.text)
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .foregroundStyle(palette.textSecondary)
                }
                .buttonStyle(.plain)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Tab.allCases, id: \.rawValue) { item in
                        let active = tab == item
                        Button {
                            tab = item
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: item.symbol)
                                    .font(.system(size: 11))
                                Text(item.title)
                                    .font(.system(size: 12.5, weight: active ? .semibold : .regular))
                            }
                            .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 6)
                            .background(active ? palette.brand : palette.line, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            HStack(spacing: 6) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(palette.textTertiary)
                TextField("搜索标题", text: $keyword)
                    .textFieldStyle(.plain)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                if !keyword.isEmpty {
                    Button {
                        keyword = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(palette.background.opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))

            if loading {
                LoadingBlock()
            } else if let loadError {
                ErrorBanner(message: loadError) { Task { await load(force: true) } }
            } else if filtered.isEmpty {
                EmptyStateView(icon: "tray", title: "这里还没有可分享的内容")
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 6) {
                        ForEach(filtered) { item in
                            Button {
                                onPick(item)
                                dismiss()
                            } label: {
                                HStack(spacing: 10) {
                                    if !item.cover.isEmpty {
                                        RemoteImage(path: item.cover)
                                            .frame(width: 40, height: 40)
                                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    } else {
                                        Image(systemName: tab.symbol)
                                            .font(.system(size: 16))
                                            .foregroundStyle(palette.brand)
                                            .frame(width: 40, height: 40)
                                            .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    }
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.title)
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(palette.text)
                                            .lineLimit(1)
                                        if !item.sub.isEmpty {
                                            Text(item.sub)
                                                .font(.system(size: 12))
                                                .foregroundStyle(palette.textSecondary)
                                                .lineLimit(1)
                                        }
                                    }
                                    Spacer(minLength: 0)
                                }
                                .padding(8)
                                .background(palette.card.opacity(0.6), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
        .padding(20)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .background(palette.card)
        .task { await load(force: false) }
    }

    private func load(force: Bool) async {
        if !force, !loading, items.isEmpty == false { return }
        loading = true
        loadError = nil
        var next: [Tab: [ChatObjectItem]] = [:]
        var failures = 0

        do {
            let albums: [ChatAlbumDTO] = try await env.api.get("/album/list")
            next[.album] = albums
                .filter { ($0.type ?? "").uppercased() != "PRIVATE" }
                .map {
                    ChatObjectItem(
                        objType: "ALBUM",
                        objId: String($0.id),
                        title: $0.name ?? "未命名相册",
                        sub: "",
                        url: "/album/\($0.id)",
                        cover: $0.coverUrl ?? $0.coverPhotoUrl ?? "",
                        kindLabel: "相册"
                    )
                }
        } catch {
            failures += 1
        }

        do {
            let videos: [ChatVideoDTO] = try await env.api.get("/video/list")
            next[.video] = videos
                .filter { ($0.visibility ?? "").uppercased() != "PRIVATE" }
                .map {
                    ChatObjectItem(
                        objType: "VIDEO",
                        objId: String($0.id),
                        title: $0.title ?? "未命名视频",
                        sub: $0.year.map(String.init) ?? "",
                        url: "/cinema/\($0.id)",
                        cover: $0.poster ?? "",
                        kindLabel: "视频"
                    )
                }
        } catch {
            failures += 1
        }

        do {
            let page: ChatPageDTO<ChatBookDTO> = try await env.api.get(
                "/library/list",
                query: [URLQueryItem(name: "current", value: "1"), URLQueryItem(name: "size", value: "200")]
            )
            next[.book] = (page.records ?? [])
                .filter { ($0.visibility ?? "").uppercased() != "PRIVATE" }
                .map {
                    ChatObjectItem(
                        objType: "BOOK",
                        objId: String($0.id),
                        title: $0.title ?? "未命名图书",
                        sub: $0.author ?? "",
                        url: "/library?book=\($0.id)",
                        cover: $0.coverUrl ?? "",
                        kindLabel: "图书"
                    )
                }
        } catch {
            failures += 1
        }

        do {
            let page: ChatPageDTO<ChatDiaryDTO> = try await env.api.get(
                "/diary/list",
                query: [URLQueryItem(name: "current", value: "1"), URLQueryItem(name: "size", value: "200")]
            )
            next[.diary] = (page.records ?? [])
                .filter { ($0.visibility ?? "").uppercased() != "PRIVATE" }
                .map {
                    ChatObjectItem(
                        objType: "DIARY",
                        objId: String($0.id),
                        title: chatClip($0.content ?? "未命名日记", 40),
                        sub: "",
                        url: "/diary/book/\($0.authorId ?? 0)",
                        cover: "",
                        kindLabel: "日记"
                    )
                }
        } catch {
            failures += 1
        }

        do {
            let wishes: [ChatWishDTO] = try await env.api.get("/wish/list")
            next[.wish] = wishes
                .filter { ($0.visibility ?? "").uppercased() != "PRIVATE" }
                .map {
                    ChatObjectItem(
                        objType: "WISH",
                        objId: String($0.id),
                        title: $0.title ?? "未命名愿望",
                        sub: $0.reason ?? "",
                        url: "/wish",
                        cover: "",
                        kindLabel: "愿望"
                    )
                }
        } catch {
            failures += 1
        }

        items = next
        loading = false
        if failures == Tab.allCases.count {
            loadError = "站内内容加载失败，请稍后再试"
        } else if next.values.allSatisfy({ $0.isEmpty }) {
            loadError = nil
        }
    }
}

// MARK: - 游戏邀请

private struct ChatGamePickerView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onPick: (ChatGameOption) -> Void

    private let columns = Array(repeating: GridItem(.flexible(), spacing: 10), count: 3)

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("邀请一起玩")
                    .font(.headline)
                    .foregroundStyle(palette.text)
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .foregroundStyle(palette.textSecondary)
                }
                .buttonStyle(.plain)
            }
            ScrollView {
                LazyVGrid(columns: columns, spacing: 10) {
                    ForEach(ChatGameOption.all) { game in
                        Button {
                            onPick(game)
                            dismiss()
                        } label: {
                            VStack(spacing: 8) {
                                Image(systemName: game.symbol)
                                    .font(.system(size: 24))
                                    .foregroundStyle(palette.brand)
                                Text(game.title)
                                    .font(.system(size: 12.5, weight: .medium))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(palette.background.opacity(0.55), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .padding(20)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .background(palette.card)
    }
}

// MARK: - 站外链接

private struct ChatLinkDialogView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: ChatStore
    let onSent: () -> Void

    @State private var linkUrl = ""
    @State private var preview: ChatLinkPreview?
    @State private var loading = false
    @State private var notice: String?

    private var trimmed: String { linkUrl.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var urlOK: Bool {
        trimmed.range(of: "^https?://", options: .regularExpression) != nil && trimmed.count <= 2000
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 14) {
            Text("分享站外链接")
                .font(.headline)
                .foregroundStyle(palette.text)
            TextField("粘贴 https:// 链接", text: $linkUrl)
                .textFieldStyle(.plain)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.URL)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .padding(.horizontal, 10)
                .padding(.vertical, 9)
                .background(palette.background.opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                .onChange(of: linkUrl) { _, _ in
                    preview = nil
                    notice = nil
                }
            if let preview {
                VStack(alignment: .leading, spacing: 4) {
                    Text(preview.title?.isEmpty == false ? preview.title! : trimmed)
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                    if let desc = preview.description, !desc.isEmpty {
                        Text(desc)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(2)
                    }
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.brand.opacity(0.07), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            }
            if let notice {
                Text(notice)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.warning)
            }
            HStack(spacing: 10) {
                Spacer()
                Button("取消") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button {
                    Task { await fetchPreview() }
                } label: {
                    if loading {
                        ProgressView().controlSize(.small)
                    } else {
                        Text("获取预览")
                    }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette))
                .disabled(!urlOK || loading)
                Button("发送") { sendLink() }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                    .disabled(!urlOK)
            }
        }
        .padding(20)
        .presentationDetents([.height(320)])
        .presentationDragIndicator(.visible)
        .background(palette.card)
    }

    private func fetchPreview() async {
        guard urlOK else { return }
        loading = true
        defer { loading = false }
        do {
            let result = try await store.unfurl(url: trimmed)
            preview = result
            if result == nil { notice = "拿不到预览，将发送纯链接" }
        } catch {
            preview = nil
            notice = "拿不到预览，将发送纯链接"
        }
    }

    private func sendLink() {
        guard urlOK else { return }
        let payload = chatBuildLinkPayload(preview)
        if store.sendContent(msgType: ChatMsgType.link, content: trimmed, payload: payload) {
            onSent()
            dismiss()
        } else {
            notice = "发送失败，连接可能已断开"
        }
    }
}

// MARK: - 发起通话(成员选择;原生媒体通道限制见告警)

private struct ChatCallPickerView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var members: [MemberItem] = []
    @State private var selected: Set<Int64> = []
    @State private var loading = true
    @State private var loadError: String?
    @State private var limitationShown = false

    private let maxPick = ChatRules.callMaxParticipants - 1

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("发起通话")
                    .font(.headline)
                    .foregroundStyle(palette.text)
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .foregroundStyle(palette.textSecondary)
                }
                .buttonStyle(.plain)
            }
            if loading {
                LoadingBlock()
            } else if let loadError {
                ErrorBanner(message: loadError) { Task { await load() } }
            } else if members.isEmpty {
                EmptyStateView(icon: "person.2", title: "家里还没有其他成员")
            } else {
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(members) { member in
                            Button {
                                toggle(member.id)
                            } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: selected.contains(member.id) ? "checkmark.square.fill" : "square")
                                        .foregroundStyle(selected.contains(member.id) ? palette.brand : palette.textTertiary)
                                    ChatAvatarView(path: member.avatar, name: member.displayName, size: 34)
                                    Text(member.displayName)
                                        .font(.system(size: 13.5))
                                        .foregroundStyle(palette.text)
                                    Spacer(minLength: 0)
                                }
                                .padding(.vertical, 8)
                            }
                            .buttonStyle(.plain)
                            .disabled(!selected.contains(member.id) && selected.count >= maxPick)
                            .opacity(!selected.contains(member.id) && selected.count >= maxPick ? 0.45 : 1)
                        }
                    }
                }
            }
            HStack {
                Text("可多选，最多 \(maxPick) 人")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                Spacer()
                Button("语音通话") { startCall("AUDIO") }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(selected.isEmpty)
                Button("视频通话") { startCall("VIDEO") }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    .disabled(selected.isEmpty)
            }
        }
        .padding(20)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .background(palette.card)
        .task { await load() }
        .alert("原生端暂不支持通话", isPresented: $limitationShown) {
            Button("知道了", role: .cancel) {}
        } message: {
            Text("语音/视频通话依赖 WebRTC 信令与系统媒体通道，当前 iOS 原生端尚未接入；请在 Web 端发起通话。")
        }
    }

    private func toggle(_ id: Int64) {
        if selected.contains(id) {
            selected.remove(id)
        } else if selected.count < maxPick {
            selected.insert(id)
        }
    }

    private func load() async {
        loading = true
        loadError = nil
        do {
            let list: [MemberItem] = try await env.api.get("/member/list")
            let myId = env.session.user?.id
            members = list.filter { $0.id != myId }
        } catch {
            loadError = apiMessage(error)
        }
        loading = false
    }

    private func startCall(_ media: String) {
        guard !selected.isEmpty else { return }
        limitationShown = true
    }
}

// MARK: - 颜色工具

func chatColorFromHex(_ hex: String, fallback: Color) -> Color {
    var raw = hex.trimmingCharacters(in: .whitespacesAndNewlines)
    if raw.hasPrefix("#") { raw.removeFirst() }
    guard raw.count == 6, let value = UInt32(raw, radix: 16) else { return fallback }
    return Color(hex: value)
}
