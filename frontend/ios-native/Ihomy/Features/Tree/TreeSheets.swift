import SwiftUI

// MARK: - 从家庭成员导入

struct TreeImportSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let members: [TreeMemberRow]
    let initialAccounts: [TreeAccount]?
    let onImported: (Int) -> Void

    @State private var accounts: [TreeAccount] = []
    @State private var selected: Set<Int64> = []
    @State private var loading = true
    @State private var importing = false
    @State private var errorText: String?
    @State private var actionError: String?

    private var palette: ThemePalette { env.theme.palette }
    private var available: [TreeAccount] { TreeSupport.unlinkedAccounts(accounts, in: members) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("勾选尚未进入家谱的家庭成员，导入后可在图谱里继续补全父/母/配偶关系。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                if loading {
                    LoadingBlock()
                } else if available.isEmpty {
                    EmptyStateView(icon: "person.2", title: "家庭成员都已在家谱中")
                } else {
                    HStack {
                        Button(selected.count == available.count ? "取消全选" : "全选") {
                            if selected.count == available.count {
                                selected = []
                            } else {
                                selected = Set(available.map { $0.id })
                            }
                        }
                        .font(.system(size: 13))
                        .foregroundStyle(palette.brand)
                        Spacer()
                        Text("已选 \(selected.count) 位")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    VStack(spacing: 8) {
                        ForEach(available) { account in
                            let isOn = selected.contains(account.id)
                            Button {
                                if isOn { selected.remove(account.id) } else { selected.insert(account.id) }
                            } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: isOn ? "checkmark.square.fill" : "square")
                                        .font(.system(size: 16))
                                        .foregroundStyle(isOn ? palette.brand : palette.textTertiary)
                                    if let avatar = account.avatar, !avatar.isEmpty {
                                        RemoteImage(path: avatar, contentMode: .fill, thumbnail: true)
                                            .frame(width: 34, height: 34)
                                            .clipShape(Circle())
                                    } else {
                                        Circle()
                                            .fill(palette.brand.opacity(0.12))
                                            .frame(width: 34, height: 34)
                                            .overlay {
                                                Image(systemName: "person.fill")
                                                    .font(.system(size: 14))
                                                    .foregroundStyle(palette.brand)
                                            }
                                    }
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(account.displayName)
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(palette.text)
                                        if let username = account.username, !username.isEmpty {
                                            Text("@\(username)")
                                                .font(.system(size: 11))
                                                .foregroundStyle(palette.textTertiary)
                                        }
                                    }
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 9)
                                .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10)
                                        .strokeBorder(isOn ? palette.brand.opacity(0.55) : palette.border, lineWidth: 1)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 30)
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("导入家庭成员")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button("取消") { dismiss() }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await importMembers() }
                } label: {
                    if importing {
                        ProgressView().controlSize(.small)
                    } else {
                        Text("导入").fontWeight(.semibold)
                    }
                }
                .disabled(selected.isEmpty || importing || available.isEmpty)
            }
        }
        .task {
            if let initialAccounts {
                accounts = initialAccounts
                loading = false
            } else {
                await load()
            }
        }
    }

    private func load() async {
        let generation = env.session.sessionGeneration
        loading = true
        errorText = nil
        do {
            let list: [TreeAccount] = try await env.api.get("/member/list")
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            accounts = list
        } catch {
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            errorText = apiMessage(error)
        }
        loading = false
    }

    private func importMembers() async {
        guard !importing, !selected.isEmpty else { return }
        importing = true
        actionError = nil
        do {
            let result: TreeImportResult = try await env.api.post(
                "/tree/import-members",
                body: TreeImportRequest(userIds: Array(selected))
            )
            let count = result.count ?? selected.count
            importing = false
            onImported(count)
            dismiss()
        } catch {
            actionError = apiMessage(error)
            importing = false
        }
    }
}

// MARK: - 解除关系

struct TreeUnlinkSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let member: TreeMemberRow
    let onDone: () -> Void

    @State private var pending: TreeRelationLink?
    @State private var removing = false
    @State private var actionError: String?

    private var palette: ThemePalette { env.theme.palette }
    private var links: [TreeRelationLink] { TreeSupport.existingLinks(member) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("\(member.displayName) 当前的关系")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                if links.isEmpty {
                    EmptyStateView(icon: "link.badge.minus", title: "没有可解除的关系")
                } else {
                    VStack(spacing: 8) {
                        ForEach(links) { link in
                            Button {
                                pending = link
                            } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: "link")
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.textSecondary)
                                    Text(link.label)
                                        .font(.system(size: 14))
                                        .foregroundStyle(palette.text)
                                    Spacer(minLength: 0)
                                    Image(systemName: "chevron.right")
                                        .font(.system(size: 11, weight: .semibold))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 12)
                                .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                            .disabled(removing)
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 30)
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("解除关系")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button("关闭") { dismiss() }
            }
        }
        .alert(
            pending.map { "确定解除「\($0.label)」的关系吗？" } ?? "",
            isPresented: Binding(
                get: { pending != nil },
                set: { if !$0 { pending = nil } }
            )
        ) {
            Button("取消", role: .cancel) { pending = nil }
            Button("解除", role: .destructive) {
                if let link = pending {
                    Task { await remove(link) }
                }
            }
        }
    }

    private func remove(_ link: TreeRelationLink) async {
        pending = nil
        guard !removing else { return }
        removing = true
        actionError = nil
        do {
            try await env.api.deleteVoid("/tree/relation", query: [
                URLQueryItem(name: "fromId", value: String(link.fromId)),
                URLQueryItem(name: "toId", value: String(link.toId)),
                URLQueryItem(name: "kind", value: link.kind)
            ])
            env.showMobileToast("关系已解除", style: .success)
            removing = false
            onDone()
            dismiss()
        } catch {
            actionError = apiMessage(error)
            removing = false
        }
    }
}

// MARK: - 建立关系

struct TreeRelationSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let source: TreeMemberRow
    let target: TreeMemberRow
    let members: [TreeMemberRow]
    let onSaved: () -> Void

    @State private var swapped = false
    @State private var kind = "FATHER"
    @State private var childGender = 0
    @State private var saving = false
    @State private var actionError: String?
    @State private var pendingReplace: TreeReplaceInfo?
    @State private var initialized = false

    private struct TreeReplaceInfo: Identifiable {
        let id = UUID()
        let message: String
        let payload: TreeRelationRequest
    }

    private struct TreeRelationOption: Identifiable {
        let kind: String
        let label: String
        var id: String { kind }
    }

    private var palette: ThemePalette { env.theme.palette }

    private var a: TreeMemberRow { swapped ? target : source }
    private var b: TreeMemberRow { swapped ? source : target }

    private var options: [TreeRelationOption] {
        [
            TreeRelationOption(kind: "FATHER", label: "\(a.displayName) 是 \(b.displayName) 的父亲"),
            TreeRelationOption(kind: "MOTHER", label: "\(a.displayName) 是 \(b.displayName) 的母亲"),
            TreeRelationOption(kind: "SPOUSE", label: "\(a.displayName) 与 \(b.displayName) 是配偶"),
            TreeRelationOption(kind: "CHILD", label: "\(a.displayName) 是 \(b.displayName) 的子女")
        ]
    }

    private var needsChildGender: Bool {
        kind == "CHILD" && (b.gender ?? 0) != 1 && (b.gender ?? 0) != 2
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                Text("\(a.displayName) 与 \(b.displayName) 的关系")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                VStack(spacing: 8) {
                    ForEach(options) { option in
                        let active = kind == option.kind
                        Button {
                            kind = option.kind
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: active ? "largecircle.fill.circle" : "circle")
                                    .font(.system(size: 16))
                                    .foregroundStyle(active ? palette.brand : palette.textTertiary)
                                Text(option.label)
                                    .font(.system(size: 14, weight: active ? .semibold : .regular))
                                    .foregroundStyle(palette.text)
                                    .multilineTextAlignment(.leading)
                                Spacer(minLength: 0)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 11)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .strokeBorder(active ? palette.brand.opacity(0.6) : palette.border, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }

                Button {
                    swapped.toggle()
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "arrow.left.arrow.right").font(.system(size: 12))
                        Text("交换方向").font(.system(size: 13))
                    }
                    .foregroundStyle(palette.brand)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(palette.brand.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)

                if needsChildGender {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("请选择「\(b.displayName)」的性别")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        Picker("性别", selection: $childGender) {
                            Text("男").tag(1)
                            Text("女").tag(2)
                        }
                        .pickerStyle(.segmented)
                    }
                    .padding(12)
                    .background(palette.cardSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10))
                }

                Button {
                    Task { await prepareSave() }
                } label: {
                    HStack(spacing: 6) {
                        if saving {
                            ProgressView().controlSize(.small).tint(palette.brandText)
                        }
                        Text("保存").font(.system(size: 14, weight: .semibold))
                    }
                    .foregroundStyle(palette.brandText)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 11)
                    .background(palette.brand, in: RoundedRectangle(cornerRadius: 10))
                }
                .buttonStyle(.plain)
                .disabled(saving)
                .padding(.top, 6)
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 30)
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("选择关系")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button("取消") { dismiss() }
            }
        }
        .onAppear {
            guard !initialized else { return }
            initialized = true
            kind = TreeSupport.initialKind(from: source, to: target)
        }
        .alert(
            pendingReplace?.message ?? "",
            isPresented: Binding(
                get: { pendingReplace != nil },
                set: { if !$0 { pendingReplace = nil } }
            )
        ) {
            Button("取消", role: .cancel) { pendingReplace = nil }
            Button("替换", role: .destructive) {
                if let info = pendingReplace {
                    pendingReplace = nil
                    Task { await submit(info.payload) }
                }
            }
        }
    }

    private func buildPayload() -> TreeRelationRequest? {
        switch kind {
        case "FATHER":
            return TreeRelationRequest(fromId: a.id, toId: b.id, kind: "FATHER")
        case "MOTHER":
            return TreeRelationRequest(fromId: a.id, toId: b.id, kind: "MOTHER")
        case "SPOUSE":
            return TreeRelationRequest(fromId: a.id, toId: b.id, kind: "SPOUSE")
        case "CHILD":
            let g = (b.gender == 1 || b.gender == 2) ? (b.gender ?? 0) : childGender
            guard g == 1 || g == 2 else { return nil }
            return TreeRelationRequest(fromId: b.id, toId: a.id, kind: g == 2 ? "MOTHER" : "FATHER")
        default:
            return nil
        }
    }

    private func prepareSave() async {
        guard !saving else { return }
        actionError = nil
        guard let payload = buildPayload() else {
            env.showMobileToast("请选择「\(b.displayName)」的性别", style: .warning)
            return
        }
        // 检查是否替换已有父亲/母亲
        let child: TreeMemberRow?
        let parentId: Int64
        let roleKind: String
        if payload.kind == "FATHER" || payload.kind == "MOTHER" {
            child = members.first(where: { $0.id == payload.toId })
            parentId = payload.fromId
            roleKind = payload.kind
        } else if payload.kind == "SPOUSE" {
            child = nil
            parentId = 0
            roleKind = ""
        } else {
            child = members.first(where: { $0.id == payload.toId })
            parentId = payload.fromId
            roleKind = payload.kind
        }
        if let child, !roleKind.isEmpty {
            let existingParentId = roleKind == "FATHER" ? child.fatherId : child.motherId
            if let existingParentId, existingParentId != parentId {
                let role = roleKind == "FATHER" ? "父亲" : "母亲"
                let currentName = members.first(where: { $0.id == existingParentId })?.displayName ?? child.fatherName ?? child.motherName ?? "未知"
                let nextName = members.first(where: { $0.id == parentId })?.displayName ?? "未知"
                let message = "\(child.displayName) 已有\(role)「\(currentName)」，是否替换为「\(nextName)」？"
                pendingReplace = TreeReplaceInfo(message: message, payload: payload)
                return
            }
        }
        await submit(payload)
    }

    private func submit(_ payload: TreeRelationRequest) async {
        guard !saving else { return }
        saving = true
        actionError = nil
        do {
            try await env.api.postVoid("/tree/relation", body: payload)
            saving = false
            onSaved()
            dismiss()
        } catch {
            actionError = apiMessage(error)
            saving = false
        }
    }
}
