import SwiftUI
import UIKit

struct CircleFamily: Decodable, Identifiable {
    let familyId: Int64
    let familyName: String?
    let familyCoverImage: String?
    let alias: String?
    let joinedAt: String?
    let selfFamily: Bool?
    let owner: Bool?

    var id: Int64 { familyId }

    enum CodingKeys: String, CodingKey {
        case familyId, familyName, familyCoverImage, alias, joinedAt, owner
        case selfFamily = "self"
    }
}

struct CircleItem: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let coverImage: String?
    let ownerFamilyId: Int64?
    let mine: Bool?
    let maxFamilies: Int?
    let status: String?
    let families: [CircleFamily]?
    let myAlias: String?
    let inviteCode: String?
    let inviteExpiresAt: String?
}

struct CircleInviteResult: Decodable {
    let code: String?
    let expiresAt: String?
    let circleId: Int64?
}

struct CircleRequest: Encodable {
    let name: String
    let coverImage: String?
}

struct CircleJoinRequest: Encodable {
    let code: String
}

struct CircleAliasRequest: Encodable {
    let alias: String
}

/// 亲友圈:当前家庭所在的圈、加入/创建、邀请码、称呼与退出解散。
struct CircleListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var circles: [CircleItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var showCreate = false
    @State private var editingCircle: CircleItem?
    @State private var showJoin = false
    @State private var joinCode = ""
    @State private var aliasCircle: CircleItem?
    @State private var aliasText = ""
    @State private var confirmLeaveId: Int64?
    @State private var confirmDisbandId: Int64?
    @State private var removeTarget: (circleId: Int64, familyId: Int64, familyName: String)?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    Button {
                        showCreate = true
                    } label: {
                        Label("新建亲友圈", systemImage: "plus")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brandText)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(palette.brand, in: Capsule())
                    }
                    Button {
                        joinCode = ""
                        showJoin = true
                    } label: {
                        Label("邀请码加入", systemImage: "key")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                    Spacer()
                }
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && circles.isEmpty {
                    LoadingBlock()
                } else if circles.isEmpty {
                    EmptyStateView(icon: "circle.hexagongrid", title: "还没有亲友圈", message: "新建一个亲友圈,或用邀请码加入亲友的家庭圈。")
                } else {
                    ForEach(circles) { circle in
                        circleCard(circle, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("亲友圈")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
        .sheet(isPresented: $showCreate) {
            CircleEditorView(existing: editingCircle) {
                Task { await load() }
            }
        }
        .sheet(isPresented: Binding(get: { aliasCircle != nil }, set: { if !$0 { aliasCircle = nil } })) {
            aliasSheet(palette: palette)
        }
        .alert("加入亲友圈", isPresented: $showJoin) {
            TextField("邀请码", text: $joinCode)
                .textInputAutocapitalization(.characters)
                .autocorrectionDisabled()
            Button("取消", role: .cancel) {}
            Button("加入") { Task { await join() } }
        } message: {
            Text("填写对方亲友圈里生成的 6 位邀请码。")
        }
        .confirmationDialog("退出这个亲友圈?", isPresented: Binding(get: { confirmLeaveId != nil }, set: { if !$0 { confirmLeaveId = nil } }), titleVisibility: .visible) {
            Button("退出", role: .destructive) {
                if let id = confirmLeaveId { Task { await leave(id) } }
                confirmLeaveId = nil
            }
            Button("取消", role: .cancel) { confirmLeaveId = nil }
        }
        .confirmationDialog("解散亲友圈?", isPresented: Binding(get: { confirmDisbandId != nil }, set: { if !$0 { confirmDisbandId = nil } }), titleVisibility: .visible) {
            Button("解散", role: .destructive) {
                if let id = confirmDisbandId { Task { await disband(id) } }
                confirmDisbandId = nil
            }
            Button("取消", role: .cancel) { confirmDisbandId = nil }
        }
        .confirmationDialog("移除这个家庭?", isPresented: Binding(get: { removeTarget != nil }, set: { if !$0 { removeTarget = nil } }), titleVisibility: .visible) {
            Button("移除", role: .destructive) {
                if let target = removeTarget {
                    Task { await removeFamily(circleId: target.circleId, familyId: target.familyId) }
                }
                removeTarget = nil
            }
            Button("取消", role: .cancel) { removeTarget = nil }
        } message: {
            Text("将把「\(removeTarget?.familyName ?? "")」移出亲友圈,并收回该圈分享给它的内容。")
        }
    }

    private func circleCard(_ circle: CircleItem, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    if let cover = circle.coverImage, !cover.isEmpty {
                        RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                            .frame(width: 48, height: 48)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    } else {
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(palette.brand.opacity(0.12))
                            .frame(width: 48, height: 48)
                            .overlay(
                                Image(systemName: "person.3.fill")
                                    .foregroundStyle(palette.brand)
                            )
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(circle.name ?? "亲友圈")
                                .font(.headline)
                                .foregroundStyle(palette.text)
                            if circle.mine == true {
                                TagChip(text: "发起", tint: palette.brand)
                            }
                        }
                        Text("\(circle.families?.count ?? 0)/\(circle.maxFamilies ?? 6) 个家庭" + (circle.myAlias.map { " · 称呼:\($0)" } ?? ""))
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }
                    Spacer()
                }
                if let code = circle.inviteCode, !code.isEmpty, circle.mine == true {
                    HStack(spacing: 8) {
                        Text("邀请码 \(code)")
                            .font(.footnote.monospaced().weight(.semibold))
                            .foregroundStyle(palette.text)
                        if let expires = circle.inviteExpiresAt {
                            Text("至 \(expires.prefix(10))")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        }
                        Spacer()
                        Button("复制") {
                            UIPasteboard.general.string = code
                            infoMessage = "邀请码已复制"
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        Button("重置") { Task { await invite(circle.id) } }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                    .padding(10)
                    .background(palette.background, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                if let families = circle.families, !families.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(families) { family in
                            HStack(spacing: 8) {
                                Text(family.familyName ?? "家庭")
                                    .font(.footnote.weight(family.selfFamily == true ? .semibold : .regular))
                                    .foregroundStyle(palette.text)
                                if family.selfFamily == true {
                                    TagChip(text: "我们", tint: palette.brand)
                                }
                                if family.owner == true {
                                    TagChip(text: "发起家庭", tint: palette.warning)
                                }
                                if let alias = family.alias, !alias.isEmpty {
                                    Text("称呼:\(alias)")
                                        .font(.caption2)
                                        .foregroundStyle(palette.textSecondary)
                                }
                                Spacer()
                                if circle.mine == true, family.selfFamily != true {
                                    Button("移除") {
                                        removeTarget = (circle.id, family.familyId, family.familyName ?? "该家庭")
                                    }
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(palette.danger)
                                }
                            }
                            if family.id != families.last?.id {
                                Divider().overlay(palette.border)
                            }
                        }
                    }
                }
                Menu {
                    if circle.mine == true {
                        Button("生成/重置邀请码") { Task { await invite(circle.id) } }
                        Button("修改圈名/封面") {
                            editingCircle = circle
                            showCreate = true
                        }
                        Button("移除某个家庭", role: .destructive) {
                            removeTarget = (circle.id, circle.families?.first(where: { $0.selfFamily != true })?.familyId ?? 0, circle.families?.first(where: { $0.selfFamily != true })?.familyName ?? "")
                        }
                        .disabled(circle.families?.contains(where: { $0.selfFamily != true }) != true)
                        Button("解散亲友圈", role: .destructive) { confirmDisbandId = circle.id }
                    } else {
                        Button("退出亲友圈", role: .destructive) { confirmLeaveId = circle.id }
                    }
                    Button("设置本家庭在圈内称呼") {
                        aliasText = circle.myAlias ?? ""
                        aliasCircle = circle
                    }
                } label: {
                    Text("管理")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                }
            }
        }
    }

    private func aliasSheet(palette: ThemePalette) -> some View {
        NavigationStack {
            Form {
                Section("圈内称呼") {
                    TextField("例如:小姨家", text: $aliasText)
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(aliasCircle?.name ?? "圈内称呼")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { aliasCircle = nil }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await saveAlias() } }
                        .disabled(aliasCircle == nil)
                }
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            circles = try await env.api.get("/circle/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func join() async {
        let code = joinCode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard !code.isEmpty else { return }
        do {
            let joined: CircleItem = try await env.api.post("/circle/join", body: CircleJoinRequest(code: code))
            infoMessage = "已加入亲友圈「\(joined.name ?? "")」"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func invite(_ id: Int64) async {
        do {
            let result: CircleInviteResult = try await env.api.post("/circle/\(id)/invite", body: EmptyBody())
            if let code = result.code {
                UIPasteboard.general.string = code
                infoMessage = "邀请码 \(code) 已生成并复制(7 天有效)"
            }
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveAlias() async {
        guard let circle = aliasCircle else { return }
        let trimmed = aliasText.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            try await env.api.putVoid("/circle/\(circle.id)/alias", body: CircleAliasRequest(alias: trimmed))
            aliasCircle = nil
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func leave(_ id: Int64) async {
        do {
            try await env.api.postVoid("/circle/\(id)/leave", body: EmptyBody())
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func disband(_ id: Int64) async {
        do {
            try await env.api.deleteVoid("/circle/\(id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func removeFamily(circleId: Int64, familyId: Int64) async {
        do {
            try await env.api.deleteVoid("/circle/\(circleId)/family/\(familyId)")
            removeTarget = nil
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 新建/编辑亲友圈。
struct CircleEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: CircleItem?
    var onSaved: () -> Void

    @State private var name = ""
    @State private var coverImage = ""
    @State private var saving = false
    @State private var errorText: String?
    @State private var loaded = false

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("基本信息") {
                    TextField("亲友圈名称", text: $name)
                    TextField("封面图片地址(可选)", text: $coverImage)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
                .listRowBackground(palette.card)
                if let errorText {
                    Section {
                        Text(errorText).font(.footnote).foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新建亲友圈" : "编辑亲友圈")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                guard !loaded else { return }
                loaded = true
                if let existing {
                    name = existing.name ?? ""
                    coverImage = existing.coverImage ?? ""
                }
            }
        }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        let request = CircleRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            coverImage: coverImage.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : coverImage
        )
        do {
            if let existing {
                try await env.api.putVoid("/circle/\(existing.id)", body: request)
            } else {
                let _: CircleItem = try await env.api.post("/circle", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
