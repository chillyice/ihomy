import SwiftUI

struct TreeMemberRow: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let gender: Int?
    let birthDate: String?
    let photo: String?
    let userId: Int64?
    let userName: String?
    let fatherId: Int64?
    let fatherName: String?
    let motherId: Int64?
    let motherName: String?
    let spouseId: Int64?
    let spouseName: String?
    let generation: Int?
    let note: String?

    var genderLabel: String {
        switch gender {
        case 1: return "男"
        case 2: return "女"
        default: return "未填"
        }
    }
}

struct TreeMemberRequest: Encodable {
    let name: String
    let gender: Int?
    let birthDate: String?
    let photo: String?
    let userId: Int64?
    let fatherId: Int64?
    let motherId: Int64?
    let spouseId: Int64?
    let generation: Int?
    let note: String?
}

struct TreeImportRequest: Encodable {
    let userIds: [Int64]?
}

struct TreeImportResult: Decodable {
    let count: Int?
}

struct TreeRelationRequest: Encodable {
    let fromId: Int64
    let toId: Int64
    let kind: String
}

/// 亲友圈(家谱):成员列表按代际分组,支持新增/编辑/删除、从家庭成员导入与建立亲属关系。
struct TreeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var members: [TreeMemberRow] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var showEditor = false
    @State private var editingMember: TreeMemberRow?
    @State private var showRelation = false
    @State private var relationFrom: Int64?
    @State private var relationTo: Int64?
    @State private var relationKind = "FATHER"
    @State private var confirmDeleteId: Int64?
    @State private var importing = false

    private var grouped: [(generation: Int, members: [TreeMemberRow])] {
        let dict = Dictionary(grouping: members) { $0.generation ?? 0 }
        return dict.keys.sorted().map { key in
            (key, dict[key] ?? [])
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    Button {
                        Task { await importMembers() }
                    } label: {
                        Label(importing ? "导入中…" : "从家庭成员导入", systemImage: "person.2.badge.plus")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brandText)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(palette.brand, in: Capsule())
                    }
                    .disabled(importing)
                    Spacer()
                    Button {
                        editingMember = nil
                        showEditor = true
                    } label: {
                        Label("新增成员", systemImage: "plus")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.brand)
                    }
                }
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && members.isEmpty {
                    LoadingBlock()
                } else if members.isEmpty {
                    EmptyStateView(icon: "tree", title: "家谱还是空的", message: "先新增成员,或从家庭成员一键导入。")
                } else {
                    ForEach(grouped, id: \.generation) { group in
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 10) {
                                SectionTitle(title: "第 \(group.generation) 代", trailing: "\(group.members.count) 人")
                                ForEach(group.members) { member in
                                    memberRow(member, palette: palette)
                                    if member.id != group.members.last?.id {
                                        Divider().overlay(palette.border)
                                    }
                                }
                            }
                        }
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
        .sheet(isPresented: $showEditor) {
            TreeMemberEditorView(existing: editingMember, members: members) {
                Task { await load() }
            }
        }
        .sheet(isPresented: $showRelation) {
            relationSheet(palette: palette)
        }
        .confirmationDialog("删除这名家谱成员?", isPresented: Binding(get: { confirmDeleteId != nil }, set: { if !$0 { confirmDeleteId = nil } }), titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                if let id = confirmDeleteId { Task { await deleteMember(id) } }
                confirmDeleteId = nil
            }
            Button("取消", role: .cancel) { confirmDeleteId = nil }
        }
    }

    private func memberRow(_ member: TreeMemberRow, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                if let photo = member.photo, !photo.isEmpty {
                    RemoteImage(path: photo, contentMode: .fill, thumbnail: true)
                        .frame(width: 40, height: 40)
                        .clipShape(Circle())
                } else {
                    Circle()
                        .fill(palette.brand.opacity(0.12))
                        .frame(width: 40, height: 40)
                        .overlay(
                            Text(String((member.name ?? "?").prefix(1)))
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        )
                }
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(member.name ?? "未命名")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.text)
                        TagChip(text: member.genderLabel, tint: palette.textSecondary)
                        if let userName = member.userName, !userName.isEmpty {
                            TagChip(text: "账号:\(userName)", tint: palette.brand)
                        }
                    }
                    if let birth = member.birthDate, !birth.isEmpty {
                        Text("生日 \(birth)")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Spacer()
                Menu {
                    Button("编辑") {
                        editingMember = member
                        showEditor = true
                    }
                    Button("建立关系") {
                        relationFrom = member.id
                        relationTo = nil
                        relationKind = "FATHER"
                        showRelation = true
                    }
                    Button("删除", role: .destructive) { confirmDeleteId = member.id }
                } label: {
                    Image(systemName: "ellipsis.circle")
                        .foregroundStyle(palette.textSecondary)
                }
            }
            VStack(alignment: .leading, spacing: 2) {
                if let father = member.fatherName, !father.isEmpty {
                    Text("父亲:\(father)").font(.caption2).foregroundStyle(palette.textSecondary)
                }
                if let mother = member.motherName, !mother.isEmpty {
                    Text("母亲:\(mother)").font(.caption2).foregroundStyle(palette.textSecondary)
                }
                if let spouse = member.spouseName, !spouse.isEmpty {
                    Text("配偶:\(spouse)").font(.caption2).foregroundStyle(palette.textSecondary)
                }
                if let note = member.note, !note.isEmpty {
                    Text(note).font(.caption2).foregroundStyle(palette.textTertiary)
                }
            }
        }
        .padding(.vertical, 4)
    }

    private func relationSheet(palette: ThemePalette) -> some View {
        NavigationStack {
            Form {
                Section("关系") {
                    Picker("由谁", selection: $relationFrom) {
                        ForEach(members) { member in
                            Text(member.name ?? "未命名").tag(Optional(member.id))
                        }
                    }
                    Picker("关系类型", selection: $relationKind) {
                        Text("父亲").tag("FATHER")
                        Text("母亲").tag("MOTHER")
                        Text("配偶").tag("SPOUSE")
                    }
                    Picker("指向谁", selection: $relationTo) {
                        Text("请选择").tag(nil as Int64?)
                        ForEach(members) { member in
                            if member.id != relationFrom {
                                Text(member.name ?? "未命名").tag(Optional(member.id))
                            }
                        }
                    }
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("建立关系")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { showRelation = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await linkRelation() } }
                        .disabled(relationFrom == nil || relationTo == nil || relationFrom == relationTo)
                }
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            members = try await env.api.get("/tree/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func importMembers() async {
        importing = true
        defer { importing = false }
        do {
            let result: TreeImportResult = try await env.api.post("/tree/import-members", body: TreeImportRequest(userIds: nil))
            infoMessage = "已导入 \(result.count ?? 0) 位家庭成员"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func linkRelation() async {
        guard let from = relationFrom, let to = relationTo else { return }
        do {
            try await env.api.postVoid("/tree/relation", body: TreeRelationRequest(fromId: from, toId: to, kind: relationKind))
            showRelation = false
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteMember(_ id: Int64) async {
        do {
            try await env.api.deleteVoid("/tree/\(id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 家谱成员编辑。
struct TreeMemberEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: TreeMemberRow?
    let members: [TreeMemberRow]
    var onSaved: () -> Void

    @State private var name = ""
    @State private var gender = 0
    @State private var birthDate = ""
    @State private var photo = ""
    @State private var fatherId: Int64?
    @State private var motherId: Int64?
    @State private var spouseId: Int64?
    @State private var generation = 1
    @State private var note = ""
    @State private var saving = false
    @State private var errorText: String?
    @State private var loaded = false

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("基本信息") {
                    TextField("姓名", text: $name)
                    Picker("性别", selection: $gender) {
                        Text("未填").tag(0)
                        Text("男").tag(1)
                        Text("女").tag(2)
                    }
                    TextField("生日(yyyy-MM-dd)", text: $birthDate)
                        .keyboardType(.numbersAndPunctuation)
                    TextField("照片地址(可选)", text: $photo)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Stepper("代际:第 \(generation) 代", value: $generation, in: 1...20)
                }
                .listRowBackground(palette.card)
                Section("亲属关系") {
                    Picker("父亲", selection: $fatherId) {
                        Text("未设置").tag(nil as Int64?)
                        ForEach(others) { member in
                            Text(member.name ?? "未命名").tag(Optional(member.id))
                        }
                    }
                    Picker("母亲", selection: $motherId) {
                        Text("未设置").tag(nil as Int64?)
                        ForEach(others) { member in
                            Text(member.name ?? "未命名").tag(Optional(member.id))
                        }
                    }
                    Picker("配偶", selection: $spouseId) {
                        Text("未设置").tag(nil as Int64?)
                        ForEach(others) { member in
                            Text(member.name ?? "未命名").tag(Optional(member.id))
                        }
                    }
                }
                .listRowBackground(palette.card)
                Section("备注") {
                    TextField("备注", text: $note, axis: .vertical)
                        .lineLimit(2...4)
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
            .navigationTitle(existing == nil ? "新增家谱成员" : "编辑家谱成员")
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
                    gender = existing.gender ?? 0
                    birthDate = existing.birthDate ?? ""
                    photo = existing.photo ?? ""
                    fatherId = existing.fatherId
                    motherId = existing.motherId
                    spouseId = existing.spouseId
                    generation = existing.generation ?? 1
                    note = existing.note ?? ""
                }
            }
        }
    }

    private var others: [TreeMemberRow] {
        members.filter { $0.id != existing?.id }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        let request = TreeMemberRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            gender: gender == 0 ? nil : gender,
            birthDate: birthDate.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : birthDate,
            photo: photo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : photo,
            userId: existing?.userId,
            fatherId: fatherId,
            motherId: motherId,
            spouseId: spouseId,
            generation: generation,
            note: note.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : note
        )
        do {
            if let existing {
                try await env.api.putVoid("/tree/\(existing.id)", body: request)
            } else {
                let _: TreeMemberRow = try await env.api.post("/tree", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
