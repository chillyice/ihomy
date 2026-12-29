import SwiftUI

/// 聊天页「AI 助手」会话。逐条对齐 Web `AssistantConversation.vue` + `AssistantActionCard.vue`。
/// 根视图透明,由聊天外壳（`ChatRootView`）提供面板背景、会话头与标题;本视图负责消息流与输入区。
struct AssistantConversationView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    @AppStorage(MobileLocale.storageKey) private var storedLocale = ""

    @State private var ownedStore = AssistantStore()
    private let sharedStore: AssistantStore?
    private let pageContext: AssistantPageContext?

    @State private var micOwner = UUID()
    @State private var voicePressStart: Date?
    @State private var voicePressStartedTake = false
    @State private var showClearConfirm = false
    @State private var clearIdentity = ""
    @State private var restoreAnchorID: Int64?
    @FocusState private var inputFocused: Bool

    private let bottomAnchor = "assistant-bottom"

    init() {
        sharedStore = nil
        pageContext = AssistantPageContext(path: "/chat", name: "Chat")
    }

    init(pageContext: AssistantPageContext?) {
        sharedStore = nil
        self.pageContext = pageContext
    }

    init(
        store: AssistantStore,
        pageContext: AssistantPageContext? = AssistantPageContext(path: "/chat", name: "Chat")
    ) {
        sharedStore = store
        self.pageContext = pageContext
    }

    private var store: AssistantStore { sharedStore ?? ownedStore }

    private var language: AssistantLanguage {
        let resolved: String
        if storedLocale.isEmpty {
            resolved = MobileLocale.isEnglish(locale) ? "en" : "zh-CN"
        } else {
            resolved = MobileLocale.resolve(storedLocale)
        }
        return AssistantLanguage(localeIdentifier: resolved)
    }

    private var identityKey: String {
        let user = env.session.user
        return "\(env.session.isLoggedIn)/\(user?.id ?? 0)/\(user?.familyId ?? 0)/\(user?.role ?? "")"
    }

    private var scrollKey: String {
        "\(store.messages.last?.id ?? 0):\(store.sending)"
    }

    var body: some View {
        GeometryReader { geo in
            let palette = env.theme.palette
            let insetH: CGFloat = palette.isWarm
                ? (env.layout.isMobileLayout ? 10 : max(8, min(18, geo.size.width * 0.014)))
                : 4
            VStack(spacing: 0) {
                stream(palette: palette, insetH: insetH)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                errorBar(palette: palette, insetH: insetH)
                Rectangle()
                    .fill(palette.isWarm ? palette.line : palette.border)
                    .frame(height: 1)
                compose(palette: palette, insetH: insetH)
            }
            .frame(width: geo.size.width, height: geo.size.height, alignment: .top)
        }
        .task {
            store.configure(env: env)
            await store.open()
        }
        .onChange(of: identityKey) { _, _ in
            store.configure(env: env)
            Task { await store.open() }
        }
        .onDisappear {
            voicePressStart = nil
            voicePressStartedTake = false
            store.discardVoice(owner: micOwner)
        }
        .alert(AssistantCopy.t("clear", language), isPresented: $showClearConfirm) {
            Button(AssistantCopy.t("clear", language), role: .destructive) {
                Task { await confirmClear() }
            }
            Button(AssistantCopy.t("cancel", language), role: .cancel) {}
        } message: {
            Text(AssistantCopy.t("clearPrompt", language))
        }
    }

    // MARK: - 消息流

    private func stream(palette: ThemePalette, insetH: CGFloat) -> some View {
        let streamH: CGFloat = palette.isWarm ? insetH : 4
        let streamV: CGFloat = palette.isWarm ? 12 : 10
        return ScrollViewReader { proxy in
            ScrollView(.vertical, showsIndicators: true) {
                VStack(alignment: .leading, spacing: 8) {
                    if store.hasOlder {
                        Button {
                            loadOlder()
                        } label: {
                            Text(AssistantCopy.t("older", language))
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                        .disabled(store.busy)
                        .opacity(store.busy ? 0.5 : 1)
                    }
                    if let status = store.status, !status.isAvailable {
                        Text((status.reason?.isEmpty == false) ? status.reason! : AssistantCopy.t("unavailable", language))
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if store.messages.isEmpty && store.status?.isAvailable == true && !store.loading && store.sending.isEmpty {
                        suggestions(palette: palette)
                    }
                    ForEach(store.messages) { message in
                        AssistantMessageBubble(
                            store: store,
                            message: message,
                            palette: palette,
                            language: language
                        )
                        .frame(maxWidth: .infinity, alignment: message.isUser ? .trailing : .leading)
                        .id(message.id)
                    }
                    if !store.sending.isEmpty {
                        AssistantTextBubble(text: store.sending, palette: palette, isUser: true)
                            .frame(maxWidth: .infinity, alignment: .trailing)
                    }
                    if !store.sending.isEmpty || store.loading {
                        Text(AssistantCopy.t(store.sending.isEmpty ? "loading" : "thinking", language))
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Color.clear
                        .frame(height: 1)
                        .id(bottomAnchor)
                }
                .padding(.horizontal, streamH)
                .padding(.vertical, streamV)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background {
                if palette.isWarm {
                    AssistantRuledLinesBackground(palette: palette)
                }
            }
            .onAppear {
                scrollToBottom(proxy)
            }
            .onChange(of: scrollKey) { _, _ in
                scrollToBottom(proxy)
            }
            .onChange(of: restoreAnchorID) { _, anchor in
                guard let anchor else { return }
                proxy.scrollTo(anchor, anchor: .top)
                restoreAnchorID = nil
            }
        }
    }

    private func suggestions(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(AssistantCopy.suggestionKeys(role: env.session.user?.role), id: \.self) { key in
                Button {
                    suggest(key)
                } label: {
                    Text(AssistantCopy.suggestion(key, language))
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                        .multilineTextAlignment(.leading)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func scrollToBottom(_ proxy: ScrollViewProxy) {
        proxy.scrollTo(bottomAnchor, anchor: .bottom)
    }

    private func loadOlder() {
        let anchor = store.messages.first?.id
        Task {
            await store.load(older: true)
            if let anchor, store.messages.first?.id != anchor {
                restoreAnchorID = anchor
            }
        }
    }

    private func suggest(_ key: String) {
        store.draft = AssistantCopy.suggestion(key, language)
        inputFocused = true
    }

    private func send() {
        let trimmed = store.draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !store.busy, store.voice == .idle, store.status?.isAvailable == true else { return }
        let context = pageContext
        Task {
            await store.send(pageContext: context)
        }
    }

    private func askClear() {
        clearIdentity = identityKey
        showClearConfirm = true
    }

    private func confirmClear() async {
        guard store.active, identityKey == clearIdentity else { return }
        await store.clear()
    }

    // MARK: - 错误提示

    @ViewBuilder
    private func errorBar(palette: ThemePalette, insetH: CGFloat) -> some View {
        if !store.error.isEmpty {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(store.error)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                Button {
                    Task { await store.open() }
                } label: {
                    Text(AssistantCopy.t("reload", language))
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true, ghost: true))
                .disabled(store.busy)
                .opacity(store.busy ? 0.5 : 1)
                .fixedSize()
            }
            .padding(.horizontal, palette.isWarm ? insetH : 8)
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    // MARK: - 输入区

    private func compose(palette: ThemePalette, insetH: CGFloat) -> some View {
        let available = store.status?.isAvailable == true
        let inputDisabled = !available || !store.sending.isEmpty
        let voiceHint = AssistantCopy.voice(store.voice, language)
        let trimmed = store.draft.trimmingCharacters(in: .whitespacesAndNewlines)
        let sendDisabled = store.busy || store.voice != .idle || !available || trimmed.isEmpty
        let clearVisible = !store.messages.isEmpty
        let clearDisabled = store.busy || store.voice != .idle
        let draft: Binding<String> = Binding(
            get: { store.draft },
            set: { value in store.draft = value }
        )
        return VStack(alignment: .leading, spacing: 6) {
            TextField(AssistantCopy.t("placeholder", language), text: draft, axis: .vertical)
                .textFieldStyle(.plain)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .lineLimit(2...5)
                .padding(6)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
                .disabled(inputDisabled)
                .focused($inputFocused)
                .onChange(of: store.draft) { _, value in
                    if value.count > 4000 {
                        store.draft = String(value.prefix(4000))
                    }
                }
                .onKeyPress(keys: [.return], phases: .down) { press in
                    if press.modifiers.contains(.shift) {
                        return .ignored
                    }
                    send()
                    return .handled
                }
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    voiceButton(palette: palette, available: available, voiceHint: voiceHint)
                    if clearVisible {
                        clearButton(palette: palette, disabled: clearDisabled)
                    }
                    Spacer(minLength: 4)
                    Button {
                        send()
                    } label: {
                        Text(AssistantCopy.t("send", language))
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    .disabled(sendDisabled)
                    .opacity(sendDisabled ? 0.5 : 1)
                }
                if store.voice != .idle {
                    Text(voiceHint)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .padding(.horizontal, palette.isWarm ? insetH : 0)
        .padding(.vertical, palette.isWarm ? 8 : 6)
    }

    /// 按住说话、松手转写并发送;短按(对齐 Web 点按切换)开始/结束录音并将文字填入输入框。
    private func voiceButton(palette: ThemePalette, available: Bool, voiceHint: String) -> some View {
        let recording = store.voice == .recording
        let disabled = store.busy || !available || store.voice == .transcribing
        return Image(systemName: recording ? "mic.fill" : "mic")
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(recording ? palette.brandText : palette.textSecondary)
            .frame(width: 32, height: 32)
            .background(recording ? palette.danger : palette.card, in: Circle())
            .overlay(Circle().strokeBorder(recording ? palette.danger : palette.border, lineWidth: 1))
            .contentShape(Circle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { _ in
                        guard !disabled, voicePressStart == nil else { return }
                        voicePressStart = Date()
                        if store.voice == .idle {
                            voicePressStartedTake = true
                            Task { await store.startVoice(language: language, owner: micOwner) }
                        } else {
                            voicePressStartedTake = false
                        }
                    }
                    .onEnded { _ in
                        guard !disabled else {
                            voicePressStart = nil
                            voicePressStartedTake = false
                            return
                        }
                        let start = voicePressStart
                        let startedNow = voicePressStartedTake
                        voicePressStart = nil
                        voicePressStartedTake = false
                        let held = start.map { Date().timeIntervalSince($0) >= 0.3 } ?? false
                        if store.voice == .idle {
                            return
                        }
                        if held {
                            let context = pageContext
                            Task {
                                await store.finishVoice(owner: micOwner, autoSend: true, pageContext: context)
                            }
                        } else if store.voice == .starting && startedNow {
                            // 首次短按:让麦克风权限与能力检查完成并保持录音(Web 点按切换)。
                            return
                        } else if store.voice == .recording || store.voice == .starting {
                            // 短按切换:结束录音或取消启动,Web 入口只填入草稿,由用户决定发送。
                            Task { await store.finishVoice(owner: micOwner) }
                        }
                    }
            )
            .opacity(disabled ? 0.45 : 1)
            .accessibilityLabel(voiceHint)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction {
                guard !disabled else { return }
                if store.voice == .idle {
                    Task { await store.startVoice(language: language, owner: micOwner) }
                } else {
                    Task { await store.finishVoice(owner: micOwner) }
                }
            }
    }

    private func clearButton(palette: ThemePalette, disabled: Bool) -> some View {
        Button {
            askClear()
        } label: {
            Image(systemName: "trash")
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 32, height: 32)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.45 : 1)
        .accessibilityLabel(AssistantCopy.t("clear", language))
    }
}

// MARK: - 气泡

private func assistantBubbleShape(isUser: Bool, warm: Bool) -> UnevenRoundedRectangle {
    if warm {
        if isUser {
            return UnevenRoundedRectangle(
                topLeadingRadius: 12,
                bottomLeadingRadius: 12,
                bottomTrailingRadius: 12,
                topTrailingRadius: 2,
                style: .continuous
            )
        }
        return UnevenRoundedRectangle(
            topLeadingRadius: 2,
            bottomLeadingRadius: 12,
            bottomTrailingRadius: 12,
            topTrailingRadius: 12,
            style: .continuous
        )
    }
    return UnevenRoundedRectangle(
        topLeadingRadius: 14,
        bottomLeadingRadius: 14,
        bottomTrailingRadius: 14,
        topTrailingRadius: 14,
        style: .continuous
    )
}

private struct AssistantTextBubble: View {
    let text: String
    let palette: ThemePalette
    let isUser: Bool

    var body: some View {
        let shape = assistantBubbleShape(isUser: isUser, warm: palette.isWarm)
        Text(text)
            .font(.system(size: 13))
            .foregroundStyle(palette.text)
            .multilineTextAlignment(.leading)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(background, in: shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    private var background: Color {
        if palette.isWarm {
            return isUser ? palette.cardSecondary : palette.card
        }
        return isUser ? palette.brand.opacity(0.12) : palette.card
    }
}

private struct AssistantMessageBubble: View {
    let store: AssistantStore
    let message: AssistantMessage
    let palette: ThemePalette
    let language: AssistantLanguage

    var body: some View {
        if message.isUser {
            AssistantTextBubble(text: message.content ?? "", palette: palette, isUser: true)
        } else {
            let shape = assistantBubbleShape(isUser: false, warm: palette.isWarm)
            VStack(alignment: .leading, spacing: 6) {
                if let content = message.content, !content.isEmpty {
                    AssistantMarkdownView(content: content, palette: palette)
                }
                if let runs = message.toolRuns, !runs.isEmpty {
                    ForEach(Array(runs.enumerated()), id: \.offset) { pair in
                        AssistantToolRunView(run: pair.element, palette: palette, language: language)
                    }
                }
                if let actions = message.pendingActions, !actions.isEmpty {
                    ForEach(actions) { action in
                        AssistantActionCardView(store: store, action: action, language: language)
                            .padding(.top, 2)
                    }
                }
                if let notices = message.notices, !notices.isEmpty {
                    ForEach(Array(notices.enumerated()), id: \.offset) { pair in
                        Text(pair.element)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(palette.card, in: shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        }
    }
}

// MARK: - 工具轨迹

private struct AssistantToolRunView: View {
    @Environment(AppEnvironment.self) private var env
    let run: AssistantToolRun
    let palette: ThemePalette
    let language: AssistantLanguage

    private var openPath: String {
        AssistantPathGuard.safePath(AssistantJSON.string(run.result?["path"]), env: env)
    }

    private var pageName: String {
        AssistantJSON.string(run.result?["page"]) ?? ""
    }

    var body: some View {
        if (run.name ?? "") == "open_page", !openPath.isEmpty {
            Button {
                AssistantNavigation.open(openPath, env: env)
            } label: {
                Text("\(AssistantCopy.t("open", language)) · \(AssistantCopy.openPage(pageName, language))")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.brand)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .buttonStyle(.plain)
        } else if let result = run.result, AssistantJSON.isTruthy(result), AssistantJSON.truthy(result["error"]) == nil {
            AssistantToolRunDetails(run: run, result: result, palette: palette, language: language)
        }
    }
}

private struct AssistantToolRunDetails: View {
    let title: String
    let content: AssistantRunContent
    let palette: ThemePalette
    let language: AssistantLanguage
    @State private var expanded = false

    init(run: AssistantToolRun, result: OpsJSON, palette: ThemePalette, language: AssistantLanguage) {
        self.title = AssistantCopy.tool(run.name ?? "", language)
        self.content = AssistantRunContent(result: result)
        self.palette = palette
        self.language = language
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button {
                expanded.toggle()
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: expanded ? "chevron.down" : "chevron.right")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 12, alignment: .leading)
                    Text(title)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if expanded {
                VStack(alignment: .leading, spacing: 4) {
                    if let reply = content.reply {
                        Text(reply)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                            .fixedSize(horizontal: false, vertical: true)
                    } else if let summary = content.summary {
                        Text(summary)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    ForEach(content.lists) { section in
                        VStack(alignment: .leading, spacing: 2) {
                            ForEach(Array(section.rows.prefix(20).enumerated()), id: \.offset) { pair in
                                AssistantRunRow(item: pair.element, palette: palette)
                            }
                        }
                    }
                    if !content.fields.isEmpty {
                        VStack(alignment: .leading, spacing: 2) {
                            ForEach(content.fields.indices, id: \.self) { index in
                                HStack(alignment: .firstTextBaseline, spacing: 6) {
                                    Text("•")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                        .frame(width: 8, alignment: .leading)
                                    Text("\(content.fields[index].key)：\(content.fields[index].value)")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.text)
                                        .fixedSize(horizontal: false, vertical: true)
                                }
                            }
                        }
                    }
                    if content.isEmpty {
                        Text(AssistantCopy.t("emptyResult", language))
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
                .padding(.leading, 16)
            }
        }
    }
}

private struct AssistantRunRow: View {
    @Environment(AppEnvironment.self) private var env
    let item: OpsJSON
    let palette: ThemePalette

    private var path: String {
        AssistantPathGuard.safePath(AssistantJSON.string(item["path"]), env: env)
    }

    var body: some View {
        let label = AssistantRun.itemLabel(item)
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Text("•")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 8, alignment: .leading)
            if !path.isEmpty {
                Button {
                    AssistantNavigation.open(path, env: env)
                } label: {
                    Text(label)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .buttonStyle(.plain)
            } else {
                Text(label)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

// MARK: - 动作卡

private struct AssistantActionCardView: View {
    @Environment(AppEnvironment.self) private var env
    let store: AssistantStore
    let action: AssistantAction
    let language: AssistantLanguage
    @State private var visibility: String

    init(store: AssistantStore, action: AssistantAction, language: AssistantLanguage) {
        self.store = store
        self.action = action
        self.language = language
        _visibility = State(initialValue: action.visibility == "FAMILY" ? "FAMILY" : "PRIVATE")
    }

    private var palette: ThemePalette { env.theme.palette }
    private var diary: Bool { action.toolName == "create_diary" }
    private var statusUpper: String { (action.status ?? "").uppercased() }
    private var disabled: Bool { store.busy || store.status?.isEnabled != true }

    private var path: String {
        AssistantPathGuard.safePath(AssistantJSON.string(action.result?["path"]), env: env)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(AssistantCopy.tool(action.toolName ?? "", language))
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 4)
                Text(AssistantCopy.state(action.status, language))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            if let preview = action.preview, !preview.isEmpty {
                Text(preview)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 8)
            }
            if diary && statusUpper == "PENDING" {
                audiencePicker
                    .padding(.top, 8)
            } else if diary && statusUpper == "DONE" {
                Text("\(AssistantCopy.t("audience", language)) · \(AssistantCopy.t(action.visibility == "FAMILY" ? "family" : "private", language))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 8)
            }
            if let errorText = action.error, !errorText.isEmpty {
                Text(errorText)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.danger)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 8)
            }
            if statusUpper == "PENDING" {
                HStack(spacing: 6) {
                    Button {
                        Task { await store.decide(action, confirm: false) }
                    } label: {
                        Text(AssistantCopy.t("cancel", language))
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(store.busy)
                    .opacity(store.busy ? 0.5 : 1)

                    Button {
                        Task { await store.decide(action, confirm: true, visibility: visibility) }
                    } label: {
                        Text(AssistantCopy.t("confirm", language))
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    .disabled(disabled)
                    .opacity(disabled ? 0.5 : 1)
                }
                .padding(.top, 10)
            } else if statusUpper == "DONE" && !path.isEmpty {
                Button {
                    AssistantNavigation.open(path, env: env)
                } label: {
                    Text(AssistantCopy.t("open", language))
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.brand)
                }
                .buttonStyle(.plain)
                .padding(.top, 8)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private var audiencePicker: some View {
        let label = Text(AssistantCopy.t("audience", language))
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
        let picker = IhomyChoiceField(AssistantCopy.t("audience", language), selection: $visibility, options: [
                         ("PRIVATE", AssistantCopy.t("private", language)), ("FAMILY", AssistantCopy.t("family", language))
                     ])
        .disabled(disabled)
        .tint(palette.brand)
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 6) {
                label
                picker
                Spacer(minLength: 0)
            }
            VStack(alignment: .leading, spacing: 4) {
                label
                picker
            }
        }
    }
}

// MARK: - 暖居横线纸底

private struct AssistantRuledLinesBackground: View {
    let palette: ThemePalette

    var body: some View {
        Canvas { context, size in
            guard size.width > 0, size.height > 0 else { return }
            var path = Path()
            var y: CGFloat = 27
            while y < size.height {
                path.move(to: CGPoint(x: 0, y: y))
                path.addLine(to: CGPoint(x: size.width, y: y))
                y += 28
            }
            context.stroke(path, with: .color(palette.line), lineWidth: 1)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
