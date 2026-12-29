import LocalAuthentication
import SwiftUI
import UIKit

// MARK: - 保险箱条目编辑/解锁弹层目标

private struct VaultEditorTarget: Identifiable {
    let id = UUID()
    let existing: VaultItem?
    let defaultKind: String
}

private struct VaultUnlockTarget: Identifiable {
    let id = UUID()
    let item: VaultItem
    let action: VaultRevealAction
}

// MARK: - 家庭保险箱入口(对应 Web views/vault/Vault.vue)

struct VaultView: View {
    @Environment(AppEnvironment.self) private var env
    var body: some View {
        VaultContentView()
            .id(env.session.familyScopeKey)
            .privacySensitive()
    }
}

private struct VaultContentView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase
    @State private var loadRequest = UUID()
    @State private var suspended = false

    @State private var items: [VaultItem] = []
    @State private var loading = false
    @State private var loadError = false
    @State private var keyword = ""
    @State private var kindFilter = ""
    @State private var category = ""
    @State private var revealed: [Int64: String] = [:]
    @State private var editorTarget: VaultEditorTarget?
    @State private var unlockTarget: VaultUnlockTarget?
    @State private var deleteTarget: VaultItem?
    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .success
    @State private var toastTask: Task<Void, Never>?
    @State private var locked = VaultBiometric.isLockEnabled
    @State private var verifying = false
    @State private var bioContext: LAContext?
    @State private var revealTasks: [Int64: Task<Void, Never>] = [:]
    @State private var clipboardTasks: [String: Task<Void, Never>] = [:]
    @State private var clipboardMarks: [String: Int] = [:]

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    private var canManage: Bool {
        if env.session.isOwner { return true }
        return env.session.user?.permissions?.contains("vault:manage") ?? false
    }

    /// 密码/保密内容不参与搜索:列表接口从不返回明文,只匹配名称/账号/地址/标签/备注。
    private var filtered: [VaultItem] {
        let kw = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return items.filter { item in
            let kind = item.normalizedKind
            if !kindFilter.isEmpty && kind != kindFilter { return false }
            if !category.isEmpty && (kind == "SECRET" || item.category != category) { return false }
            if kw.isEmpty { return true }
            let fields: [String?] = [item.name, item.username, item.tags, item.note, item.url]
            return fields.compactMap { $0 }.contains { $0.lowercased().contains(kw) }
        }
    }

    private var deletePresented: Binding<Bool> {
        Binding(
            get: { deleteTarget != nil },
            set: { shown in
                if !shown { deleteTarget = nil }
            }
        )
    }

    var body: some View {
        ZStack {
            if palette.isWarm {
                WarmPaperBackground(palette: palette)
            } else {
                palette.background.ignoresSafeArea()
            }
            if locked {
                lockGate
            } else {
                content
            }
        }
        .overlay(alignment: .top) {
            if let text = toastText {
                Text(text)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.isWarm ? palette.brandText : palette.background)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background(toastColor(toastStyle), in: Capsule())
                    .shadow(color: Color.black.opacity(0.16), radius: 12, y: 5)
                    .padding(.top, 8)
            }
        }
        .navigationTitle("家庭保险箱")
        .navigationBarTitleDisplayMode(.inline)
        .opacity(scenePhase == .active ? 1 : 0)
        .task { await boot() }
        .sheet(item: $editorTarget) { target in
            VaultEditorSheet(existing: target.existing, defaultKind: target.defaultKind) {
                notify("操作成功", style: .success)
                Task { await load() }
            }
            .privacySensitive()
            .opacity(scenePhase == .active ? 1 : 0)
            .presentationDetents([.large])
        }
        .sheet(item: $unlockTarget) { target in
            VaultUnlockSheet(item: target.item, action: target.action) { plain in
                guard !locked, !suspended, scenePhase == .active else { return }
                if target.action == .copy {
                    _ = copyPlain(target.item, plain)
                } else {
                    showReveal(target.item, plain)
                }
            }
            .privacySensitive()
            .opacity(scenePhase == .active ? 1 : 0)
            .presentationDetents([.large])
        }
        .alert("删除确认", isPresented: deletePresented, presenting: deleteTarget) { target in
            Button("取消", role: .cancel) {
                deleteTarget = nil
            }
            Button("删除", role: .destructive) {
                Task { await remove(target) }
            }
        } message: { target in
            Text("确定删除「\(target.displayName)」吗？删除后无法恢复")
        }
        .onChange(of: kindFilter) { _, next in
            // 保密文本没有分类,切到该筛选时清掉旧分类,避免把结果过滤空
            if next == "SECRET" { category = "" }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background {
                suspended = true
                unlockTarget = nil
                cleanup()
            } else if phase == .active, suspended {
                suspended = false
                if VaultBiometric.isLockEnabled && !VaultBiometric.isFresh(scope: env.session.familyScopeKey) {
                    editorTarget = nil
                    deleteTarget = nil
                    locked = true
                    items = []
                }
            }
        }
        .onDisappear { cleanup() }
    }

    // MARK: - 内容区

    private var content: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                toolbar
                if loadError && filtered.isEmpty {
                    loadFailedBox
                } else {
                    if loadError {
                        ErrorBanner(message: "加载失败") {
                            Task { await load() }
                        }
                    }
                    if !filtered.isEmpty {
                        grid
                    } else if loading {
                        LoadingBlock()
                    } else if items.isEmpty {
                        EmptyStateView(
                            icon: "lock",
                            title: "保险箱是空的",
                            message: "把全家共用的账号密码存进来，需要时随手就能查"
                        )
                    } else {
                        EmptyStateView(icon: "magnifyingglass", title: "没有匹配的条目")
                    }
                }
            }
            .padding(.horizontal, mobile ? 10 : 24)
            .padding(.top, 12)
            .padding(.bottom, 28)
            .frame(maxWidth: 1180)
            .frame(maxWidth: .infinity)
        }
        .refreshable {
            await load()
        }
    }

    private var loadFailedBox: some View {
        VStack(spacing: 8) {
            Text("加载失败")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Button("重试") {
                Task { await load() }
            }
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(palette.brand)
            .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 20)
    }

    private var columns: [GridItem] {
        if mobile {
            return [GridItem(.flexible(), spacing: 14, alignment: .top)]
        }
        return [GridItem(.adaptive(minimum: 280), spacing: 14, alignment: .top)]
    }

    private var grid: some View {
        LazyVGrid(columns: columns, alignment: .leading, spacing: 14) {
            ForEach(filtered) { item in
                VaultCardView(
                    item: item,
                    revealed: revealed[item.id],
                    canManage: canManage,
                    onToggleReveal: { toggleReveal(item) },
                    onCopyValue: { copyValue(item) },
                    onCopyUsername: { copyUsername(item) },
                    onEdit: { openEditor(item) },
                    onDelete: { deleteTarget = item }
                )
            }
        }
    }

    // MARK: - 工具栏

    private var toolbar: some View {
        Group {
            if mobile {
                VStack(spacing: 8) {
                    searchField
                    kindSegmented
                        .frame(maxWidth: .infinity)
                    HStack(spacing: 8) {
                        if kindFilter != "SECRET" {
                            categoryMenu
                                .frame(width: 110)
                        }
                        Spacer(minLength: 0)
                        if !filtered.isEmpty { countLabel }
                        if canManage { addButton }
                    }
                }
            } else {
                HStack(spacing: 8) {
                    searchField
                        .frame(width: 260)
                    kindSegmented
                    if kindFilter != "SECRET" {
                        categoryMenu
                            .frame(width: 130)
                    }
                    Spacer(minLength: 8)
                    if !filtered.isEmpty { countLabel }
                    if canManage { addButton }
                }
            }
        }
        .padding(.horizontal, mobile ? 10 : 14)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperHeaderBackground(palette: palette)
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(palette.card)
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 5 : 16, style: .continuous)
                .strokeBorder(palette.border.opacity(0.6), lineWidth: 1)
        )
    }

    private var searchField: some View {
        HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 12))
                .foregroundStyle(palette.textTertiary)
            TextField("搜索名称、账号、标签或备注", text: $keyword)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .submitLabel(.search)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !keyword.isEmpty {
                Button {
                    keyword = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清空")
            }
        }
        .padding(.horizontal, 9)
        .frame(height: 34)
        .frame(maxWidth: mobile ? .infinity : nil)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 9, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private var kindSegmented: some View {
        HStack(spacing: 0) {
            kindButton("", "全部")
            kindButton("CREDENTIAL", "账号密码")
            kindButton("SECRET", "保密文本")
        }
        .padding(2)
        .frame(maxWidth: mobile ? .infinity : nil)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 9, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func kindButton(_ value: String, _ label: String) -> some View {
        let active = kindFilter == value
        return Button {
            kindFilter = value
        } label: {
            Text(label)
                .font(.system(size: 12, weight: active ? .semibold : .regular))
                .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                .padding(.horizontal, mobile ? 0 : 10)
                .frame(maxWidth: mobile ? .infinity : nil)
                .frame(height: 30)
                .background(
                    active ? palette.brand : Color.clear,
                    in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                )
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var categoryMenu: some View {
        IhomyMenu("分类筛选") {
            IhomyMenuButton {
                category = ""
            } label: {
                if category.isEmpty {
                    Label("全部", systemImage: "checkmark")
                } else {
                    Text("全部")
                }
            }
            ForEach(VaultDict.categories, id: \.self) { value in
                IhomyMenuButton {
                    category = value
                } label: {
                    if category == value {
                        Label(VaultDict.category(value), systemImage: "checkmark")
                    } else {
                        Text(VaultDict.category(value))
                    }
                }
            }
        } label: {
            HStack(spacing: 4) {
                Text(category.isEmpty ? "全部" : VaultDict.category(category))
                    .font(.system(size: 13))
                    .foregroundStyle(category.isEmpty ? palette.textSecondary : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 2)
                Image(systemName: "chevron.down")
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.horizontal, 9)
            .frame(height: 34)
            .frame(maxWidth: .infinity)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
        }
    }

    private var countLabel: some View {
        Text("共 \(filtered.count) 条")
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .lineLimit(1)
            .fixedSize(horizontal: true, vertical: false)
    }

    private var addButton: some View {
        Button {
            openEditor(nil)
        } label: {
            Text(kindFilter == "SECRET" ? "新增保密文本" : "新增条目")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.brandText)
                .padding(.horizontal, 12)
                .frame(height: 34)
                .background(palette.brand, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    // MARK: - 指纹门

    private var lockGate: some View {
        ScrollView {
            lockCard
                .padding(.horizontal, 16)
                .padding(.top, lockTopPadding)
                .padding(.bottom, 24)
        }
    }

    private var lockTopPadding: CGFloat {
        let height = env.layout.size.height
        return max(32, height * 0.08)
    }

    private var lockCard: some View {
        let radius: CGFloat = palette.isWarm ? 16 : 20
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let card = VStack(spacing: 10) {
            ZStack {
                Circle()
                    .fill(palette.brand.opacity(0.14))
                    .frame(width: 56, height: 56)
                Image(systemName: "lock.fill")
                    .font(.system(size: 26))
                    .foregroundStyle(palette.accent)
            }
            Text("解锁保险箱")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .padding(.top, 4)
            Text("确认是你本人在使用这台设备")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.bottom, 8)
            Button {
                Task { await unlockVaultNow() }
            } label: {
                HStack(spacing: 6) {
                    if verifying {
                        ProgressView()
                            .controlSize(.small)
                            .tint(palette.brandText)
                    }
                    Text("验证指纹 / 人脸")
                }
                .frame(minWidth: 120)
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: false))
            .disabled(verifying)
            Button("先离开") {
                leaveVault()
            }
            .font(.system(size: 13))
            .foregroundStyle(palette.brand)
            .buttonStyle(.plain)
            .padding(.top, 4)
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 32)
        .frame(maxWidth: 420)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        return Group {
            if palette.isWarm {
                card.warmShadow(palette)
            } else {
                card
            }
        }
        .frame(maxWidth: 420)
        .frame(maxWidth: .infinity)
    }

    private func leaveVault() {
        if mobile {
            if env.router.mobilePath.last == .vault {
                env.router.popMobile()
            } else {
                env.router.goHome()
            }
        } else {
            if env.router.desktopPath.last == .vault {
                env.router.desktopPath.removeLast()
            } else {
                env.router.goHome()
            }
        }
    }

    private func boot() async {
        // 指纹门:开了且不在免验窗口内,先挡住内容(列表也不拉,避免开口就泄露条目名)
        if VaultBiometric.isLockEnabled && !VaultBiometric.isFresh(scope: env.session.familyScopeKey) {
            locked = true
            await unlockVaultNow()
            return
        }
        locked = false
        await load()
    }

    private func unlockVaultNow() async {
        guard !verifying else { return }
        let account = env.session.familyScopeKey
        verifying = true
        let context = LAContext()
        bioContext = context
        let ok = await VaultBiometric.verify(context: context)
        bioContext = nil
        verifying = false
        guard ok, !Task.isCancelled, !suspended, env.session.familyScopeKey == account else { return }
        VaultBiometric.markUnlocked(scope: account)
        locked = false
        await load()
    }

    // MARK: - 数据

    private func load() async {
        guard !locked, env.session.isLoggedIn else { return }
        let request = UUID()
        loadRequest = request
        loading = true
        loadError = false
        defer { if loadRequest == request { loading = false } }
        do {
            let list: [VaultItem] = try await env.api.get("/vault/list")
            guard !locked, !Task.isCancelled, loadRequest == request else { return }
            items = list
        } catch {
            guard !Task.isCancelled, loadRequest == request else { return }
            items = []
            loadError = true
        }
    }

    private func remove(_ item: VaultItem) async {
        do {
            try await env.api.deleteVoid("/vault/\(item.id)")
            hideReveal(item.id)
            notify("已删除", style: .success)
            await load()
        } catch {
            if error is CancellationError { return }
            notify("删除失败：\(apiMessage(error))", style: .error)
        }
    }

    // MARK: - 编辑

    private func openEditor(_ item: VaultItem?) {
        let defaultKind = kindFilter == "SECRET" ? "SECRET" : "CREDENTIAL"
        editorTarget = VaultEditorTarget(existing: item, defaultKind: defaultKind)
    }

    // MARK: - 查看/复制密码与保密内容

    private func openUnlock(_ item: VaultItem, _ action: VaultRevealAction) {
        unlockTarget = VaultUnlockTarget(item: item, action: action)
    }

    private func toggleReveal(_ item: VaultItem) {
        if revealed[item.id] != nil {
            hideReveal(item.id)
        } else {
            openUnlock(item, .reveal)
        }
    }

    private func showReveal(_ item: VaultItem, _ plain: String) {
        revealed[item.id] = plain
        revealTasks[item.id]?.cancel()
        revealTasks[item.id] = Task {
            try? await Task.sleep(nanoseconds: 30_000_000_000)
            guard !Task.isCancelled else { return }
            hideReveal(item.id)
        }
    }

    private func hideReveal(_ id: Int64) {
        revealTasks[id]?.cancel()
        revealTasks[id] = nil
        revealed[id] = nil
    }

    private func copyValue(_ item: VaultItem) {
        // 已在卡片上揭示过的明文直接复用,不再要求重复验证
        if let plain = revealed[item.id] {
            _ = copyPlain(item, plain)
        } else {
            openUnlock(item, .copy)
        }
    }

    private func copyUsername(_ item: VaultItem) {
        guard let username = item.username, !username.isEmpty else { return }
        UIPasteboard.general.setItems([["public.utf8-plain-text": username]], options: [.localOnly: true])
        if UIPasteboard.general.string == username {
            notify("已复制", style: .success)
        } else {
            notify("复制失败，请手动选择", style: .error)
        }
    }

    @discardableResult
    private func copyPlain(_ item: VaultItem, _ plain: String) -> Bool {
        let secret = item.isSecret
        guard !plain.isEmpty else {
            notify(secret ? "未保存保密内容" : "未设置密码", style: .warning)
            return false
        }
        UIPasteboard.general.setItems(
            [["public.utf8-plain-text": plain]],
            options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(10)]
        )
        if UIPasteboard.general.string != plain {
            notify("复制失败，请重试或选择查看", style: .warning)
            return false
        }
        scheduleClear(key: "\(secret ? "sec" : "pw")-\(item.id)")
        notify(
            secret ? "保密内容已复制，将在 10 秒后自动清空剪贴板" : "密码已复制，将在 10 秒后自动清空剪贴板",
            style: .success
        )
        return true
    }

    /// 复制后 10 秒自动清空:用 changeCount 判断剪贴板是否仍为本次写入,避免误清用户后来复制的内容。
    private func scheduleClear(key: String) {
        clipboardTasks[key]?.cancel()
        let mark = UIPasteboard.general.changeCount
        clipboardMarks[key] = mark
        clipboardTasks[key] = Task {
            try? await Task.sleep(nanoseconds: 10_000_000_000)
            guard !Task.isCancelled else { return }
            clipboardTasks[key] = nil
            clipboardMarks[key] = nil
            if UIPasteboard.general.changeCount == mark {
                UIPasteboard.general.string = ""
                notify("剪贴板已清空", style: .normal)
            }
        }
    }

    // MARK: - 响应清理

    private func cleanup() {
        toastTask?.cancel()
        toastTask = nil
        for task in revealTasks.values { task.cancel() }
        revealTasks.removeAll()
        revealed.removeAll()
        // 离开页面:剪贴板里还留着本次复制的内容就立刻尽力清空,已被别的内容覆盖则不动
        let current = UIPasteboard.general.changeCount
        if clipboardMarks.values.contains(where: { $0 == current }) {
            UIPasteboard.general.string = ""
        }
        for task in clipboardTasks.values { task.cancel() }
        clipboardTasks.removeAll()
        clipboardMarks.removeAll()
        VaultBiometric.cancel(bioContext)
        bioContext = nil
    }

    // MARK: - 提示

    private func toastColor(_ style: MobileToastStyle) -> Color {
        switch style {
        case .error: return palette.danger
        case .warning: return palette.warning
        case .success: return palette.isWarm ? palette.brand : palette.green
        default: return palette.isWarm ? palette.brand : palette.text
        }
    }

    private func notify(_ text: String, style: MobileToastStyle = .success) {
        if mobile {
            env.showMobileToast(text, style: style)
            return
        }
        toastTask?.cancel()
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        toastTask = Task {
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            if toastText == text {
                withAnimation(.easeIn(duration: 0.2)) { toastText = nil }
            }
        }
    }
}

// MARK: - 条目卡片(对应 Web .vault-card)

private struct VaultSecretHeightKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

private struct VaultCardView: View {
    @Environment(AppEnvironment.self) private var env

    let item: VaultItem
    let revealed: String?
    let canManage: Bool
    let onToggleReveal: () -> Void
    let onCopyValue: () -> Void
    let onCopyUsername: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void

    @State private var secretPlainHeight: CGFloat = 0

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var maskColor: Color {
        palette.isWarm ? palette.textSecondary : Color(hex: 0x777777)
    }

    private var uniqueTags: [String] {
        var seen = Set<String>()
        var result: [String] = []
        for tag in item.tagList where !seen.contains(tag) {
            seen.insert(tag)
            result.append(tag)
        }
        return result
    }

    var body: some View {
        if palette.isWarm {
            cardBody.warmShadow(palette)
        } else {
            cardBody
        }
    }

    private var cardBody: some View {
        VStack(alignment: .leading, spacing: 8) {
            head
            if item.isSecret {
                secretSection
            } else {
                credentialSection
            }
            if item.hasNote {
                Text(item.note ?? "")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            if !uniqueTags.isEmpty {
                VaultFlowLayout(spacing: 6) {
                    ForEach(uniqueTags, id: \.self) { tag in
                        TagChip(text: tag, tint: palette.textSecondary, wash: palette.backgroundSecondary)
                    }
                }
            }
            Spacer(minLength: 0)
            foot
            if canManage {
                actions
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private var head: some View {
        HStack(alignment: .center, spacing: 8) {
            Text(item.displayName)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .truncationMode(.tail)
            Spacer(minLength: 4)
            HStack(spacing: 6) {
                if item.isSecret {
                    TagChip(text: item.kindLabel, tint: palette.green, wash: palette.green.opacity(0.12))
                } else if !item.categoryLabel.isEmpty {
                    TagChip(text: item.categoryLabel)
                }
                if item.visibility == "PRIVATE" {
                    TagChip(text: "仅自己", tint: palette.warning, wash: palette.warning.opacity(0.12))
                }
            }
            .fixedSize(horizontal: true, vertical: false)
        }
    }

    private var credentialSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            usernameRow
            passwordRow
            urlRow
        }
    }

    private var usernameRow: some View {
        HStack(spacing: 8) {
            rowLabel("账号")
            if let username = item.username, !username.isEmpty {
                Text(username)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                rowIcon("doc.on.doc", label: "复制账号") {
                    onCopyUsername()
                }
            } else {
                Text("未填账号")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
    }

    private var passwordRow: some View {
        HStack(spacing: 8) {
            rowLabel("密码")
            if let plain = revealed {
                Text(plain.isEmpty ? "—" : plain)
                    .font(.system(size: 13, design: .monospaced))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
            } else if let masked = item.passwordMasked, !masked.isEmpty {
                Text(masked)
                    .font(.system(size: 13))
                    .tracking(2)
                    .foregroundStyle(maskColor)
                    .lineLimit(1)
                    .truncationMode(.tail)
            } else {
                Text("未设置密码")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            if item.hasPassword {
                rowIcon(revealed != nil ? "eye.slash" : "eye", label: revealed != nil ? "隐藏密码" : "查看密码") {
                    onToggleReveal()
                }
                rowIcon("doc.on.doc", label: "复制密码") {
                    onCopyValue()
                }
            }
        }
    }

    @ViewBuilder
    private var urlRow: some View {
        if let raw = item.url, !raw.isEmpty {
            HStack(spacing: 8) {
                rowLabel("登录地址")
                if let url = vaultLinkURL(raw) {
                    Link(destination: url) {
                        Text(raw)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.brand)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                    .buttonStyle(.plain)
                } else {
                    Text(raw)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.brand)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
            }
        }
    }

    private var secretSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                rowLabel("保密内容")
                if let masked = item.secretMasked, !masked.isEmpty {
                    Text(masked)
                        .font(.system(size: 13))
                        .tracking(2)
                        .foregroundStyle(maskColor)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    rowIcon(revealed != nil ? "eye.slash" : "eye", label: revealed != nil ? "隐藏密码" : "查看保密内容") {
                        onToggleReveal()
                    }
                    rowIcon("doc.on.doc", label: "复制保密内容") {
                        onCopyValue()
                    }
                } else {
                    Text("未保存保密内容")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            }
            if let plain = revealed {
                secretPlain(plain.isEmpty ? "—" : plain)
            }
        }
    }

    private func secretPlain(_ text: String) -> some View {
        ScrollView(.vertical, showsIndicators: secretPlainHeight > 220) {
            Text(text)
                .font(.system(size: 12.5, design: .monospaced))
                .foregroundStyle(palette.text)
                .lineSpacing(3)
                .textSelection(.enabled)
                .frame(maxWidth: .infinity, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(
                    GeometryReader { proxy in
                        Color.clear.preference(key: VaultSecretHeightKey.self, value: proxy.size.height)
                    }
                )
        }
        .frame(height: min(max(secretPlainHeight, 1), 220))
        .background(Color.gray.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        .onPreferenceChange(VaultSecretHeightKey.self) { height in
            if height > 0, abs(height - secretPlainHeight) > 0.5 {
                secretPlainHeight = height
            }
        }
    }

    private var foot: some View {
        HStack(spacing: 8) {
            Text("由 \(item.ownerDisplayName) 录入")
                .lineLimit(1)
                .truncationMode(.tail)
            Spacer(minLength: 8)
            if !item.updatedDateText.isEmpty {
                Text(item.updatedDateText)
                    .fixedSize(horizontal: true, vertical: false)
            }
        }
        .font(.system(size: 12))
        .foregroundStyle(palette.textSecondary)
    }

    private var actions: some View {
        HStack(spacing: 8) {
            Button(action: onEdit) {
                Image(systemName: "pencil")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(maxWidth: mobile ? .infinity : nil)
                    .frame(width: mobile ? nil : 30, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑")
            Button(action: onDelete) {
                Image(systemName: "trash")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .frame(maxWidth: mobile ? .infinity : nil)
                    .frame(width: mobile ? nil : 30, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除")
        }
        .padding(.top, 2)
    }

    private func rowLabel(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .fixedSize(horizontal: true, vertical: false)
            .frame(minWidth: 40, alignment: .leading)
    }

    private func rowIcon(_ icon: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 24, height: 24)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

func vaultLinkURL(_ raw: String) -> URL? {
    let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !trimmed.isEmpty else { return nil }
    let address = trimmed.contains("://") ? trimmed : "https://\(trimmed)"
    guard let url = URL(string: address), let scheme = url.scheme?.lowercased(),
          ["http", "https"].contains(scheme), url.host?.isEmpty == false,
          url.user == nil, url.password == nil else { return nil }
    return url
}
