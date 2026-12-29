import SwiftUI
import PhotosUI
import UIKit

/// 家谱成员编辑弹窗：姓名、性别、出生日期、照片、关联账号、配偶/父亲/母亲、备注与删除。
struct TreeMemberEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: TreeMemberRow?
    let members: [TreeMemberRow]
    var onSaved: () -> Void
    var onDeleted: () -> Void

    @State private var name = ""
    @State private var gender = 0
    @State private var birthDateOn = false
    @State private var birthDate = Date()
    @State private var photo = ""
    @State private var userId: Int64?
    @State private var spouseId: Int64?
    @State private var fatherId: Int64?
    @State private var motherId: Int64?
    @State private var note = ""

    @State private var accounts: [TreeAccount] = []
    @State private var loadingAccounts = false
    @State private var photoItem: PhotosPickerItem?
    @State private var uploadingPhoto = false
    @State private var saving = false
    @State private var errorText: String?
    @State private var actionError: String?
    @State private var validationText: String?
    @State private var showDeleteConfirm = false
    @State private var deleting = false

    init(existing: TreeMemberRow?, members: [TreeMemberRow], onSaved: @escaping () -> Void = {}, onDeleted: @escaping () -> Void = {}) {
        self.existing = existing
        self.members = members
        self.onSaved = onSaved
        self.onDeleted = onDeleted
        self._name = State(initialValue: existing?.name ?? "")
        self._gender = State(initialValue: existing?.gender ?? 0)
        let hasBirth = !(existing?.birthDate ?? "").isEmpty
        self._birthDateOn = State(initialValue: hasBirth)
        if let birth = existing?.birthDate, let parsed = IhomyDate.date(String(birth.prefix(10))) {
            self._birthDate = State(initialValue: parsed)
        }
        self._photo = State(initialValue: existing?.photo ?? "")
        self._userId = State(initialValue: existing?.userId)
        self._spouseId = State(initialValue: existing?.spouseId)
        self._fatherId = State(initialValue: existing?.fatherId)
        self._motherId = State(initialValue: existing?.motherId)
        self._note = State(initialValue: existing?.note ?? "")
    }

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }
    private var options: [TreeMemberRow] { TreeSupport.candidates(for: existing, in: members) }

    private var linkableAccounts: [TreeAccount] {
        let linked = Set(members.compactMap { $0.userId })
        return accounts.filter { account in
            if account.id == existing?.userId { return true }
            return !linked.contains(account.id)
        }
    }

    private var selectedAccount: TreeAccount? {
        guard let userId else { return nil }
        return accounts.first(where: { $0.id == userId })
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 12, style: .continuous)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await loadAccounts() } }
                }
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                VStack(alignment: .leading, spacing: 12) {
                    fieldLabel("姓名")
                    TextField("输入姓名", text: $name)
                        .font(.system(size: 15))
                        .ihomyField(palette: palette)
                    if let validationText {
                        Text(validationText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                    }

                    fieldLabel("性别")
                    Picker("性别", selection: $gender) {
                        Text("未知").tag(0)
                        Text("男").tag(1)
                        Text("女").tag(2)
                    }
                    .pickerStyle(.segmented)

                    fieldLabel("出生日期")
                    Toggle("填写出生日期", isOn: $birthDateOn)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .tint(palette.brand)
                    if birthDateOn {
                        IhomyDateField("出生日期", selection: $birthDate)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                    }

                    fieldLabel("照片")
                    HStack(spacing: 12) {
                        if !photo.isEmpty {
                            RemoteImage(path: photo, contentMode: .fill, thumbnail: true)
                                .frame(width: 64, height: 64)
                                .clipShape(Circle())
                                .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
                        } else {
                            Circle()
                                .fill(palette.backgroundSecondary.opacity(0.6))
                                .frame(width: 64, height: 64)
                                .overlay {
                                    Image(systemName: "person.fill")
                                        .font(.system(size: 24))
                                        .foregroundStyle(palette.textTertiary)
                                }
                        }
                        VStack(alignment: .leading, spacing: 8) {
                            PhotosPicker(selection: $photoItem, matching: .images, photoLibrary: .shared()) {
                                HStack(spacing: 5) {
                                    if uploadingPhoto {
                                        ProgressView().controlSize(.small)
                                    } else {
                                        Image(systemName: "photo.badge.plus").font(.system(size: 12))
                                    }
                                    Text(uploadingPhoto ? "上传中…" : "上传照片").font(.system(size: 13))
                                }
                                .foregroundStyle(palette.text)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9))
                                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                            }
                            .disabled(uploadingPhoto)
                            if !photo.isEmpty {
                                Button("移除照片") {
                                    photo = ""
                                }
                                .font(.system(size: 12))
                                .foregroundStyle(palette.danger)
                            }
                        }
                    }

                    fieldLabel("关联账号")
                    IhomyMenu("关联账号") {
                        IhomyMenuButton("不关联（仅家谱记录）") { userId = nil }
                        let list = linkableAccounts
                        if !list.isEmpty {
                            Divider()
                            ForEach(list) { account in
                                IhomyMenuButton(account.displayName) { selectAccount(account) }
                            }
                        }
                    } label: {
                        HStack {
                            Text(selectedAccount?.displayName ?? "不关联（仅家谱记录）")
                                .font(.system(size: 14))
                                .foregroundStyle(palette.text)
                                .lineLimit(1)
                            Spacer()
                            Image(systemName: "chevron.down")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textTertiary)
                        }
                        .padding(.horizontal, 11)
                        .padding(.vertical, 9)
                        .background(palette.backgroundSecondary.opacity(0.4), in: RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
                    }

                    fieldLabel("配偶")
                    memberMenu(selection: $spouseId, placeholder: "无")

                    fieldLabel("父亲")
                    memberMenu(selection: $fatherId, placeholder: "无")

                    fieldLabel("母亲")
                    memberMenu(selection: $motherId, placeholder: "无")

                    fieldLabel("备注")
                    ZStack(alignment: .topLeading) {
                        if note.isEmpty {
                            Text("生平、职业、趣事…")
                                .font(.system(size: 14))
                                .foregroundStyle(palette.textTertiary)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 12)
                                .allowsHitTesting(false)
                        }
                        TextEditor(text: $note)
                            .font(.system(size: 14))
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 96)
                            .padding(6)
                    }
                    .background(palette.backgroundSecondary.opacity(0.4), in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))

                    if existing != nil {
                        Divider().overlay(palette.line).padding(.top, 4)
                        Button(role: .destructive) {
                            showDeleteConfirm = true
                        } label: {
                            HStack {
                                Spacer()
                                if deleting {
                                    ProgressView().controlSize(.small)
                                } else {
                                    Image(systemName: "trash").font(.system(size: 13))
                                }
                                Text("删除成员").font(.system(size: 14, weight: .medium))
                                Spacer()
                            }
                            .foregroundStyle(palette.danger)
                            .padding(.vertical, 10)
                        }
                        .buttonStyle(.plain)
                        .disabled(deleting)
                    }
                }
                .padding(mobile ? 14 : 18)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.card, in: shape)
                .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
            }
            .padding(.horizontal, mobile ? 12 : 20)
            .padding(.top, 12)
            .padding(.bottom, 30)
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle(existing == nil ? "添加成员" : "编辑成员")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button("取消") { dismiss() }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await save() }
                } label: {
                    if saving {
                        ProgressView().controlSize(.small)
                    } else {
                        Text("保存").fontWeight(.semibold)
                    }
                }
                .disabled(saving)
            }
        }
        .task { await loadAccounts() }
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            Task { await handlePhoto(item) }
        }
        .alert("确定删除该成员吗？其父/母/配偶关联也会被清除", isPresented: $showDeleteConfirm) {
            Button("取消", role: .cancel) {}
            Button("删除", role: .destructive) { Task { await deleteMember() } }
        }
    }

    private func fieldLabel(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 12.5))
            .foregroundStyle(palette.textSecondary)
    }

    private func memberMenu(selection: Binding<Int64?>, placeholder: String) -> some View {
        let current = options.first(where: { $0.id == selection.wrappedValue })
        return IhomyMenu(placeholder) {
            IhomyMenuButton(placeholder) { selection.wrappedValue = nil }
            if !options.isEmpty {
                Divider()
                ForEach(options) { option in
                    IhomyMenuButton(option.displayName) { selection.wrappedValue = option.id }
                }
            }
        } label: {
            HStack {
                Text(current?.displayName ?? placeholder)
                    .font(.system(size: 14))
                    .foregroundStyle(current == nil ? palette.textSecondary : palette.text)
                    .lineLimit(1)
                Spacer()
                Image(systemName: "chevron.down")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.horizontal, 11)
            .padding(.vertical, 9)
            .background(palette.backgroundSecondary.opacity(0.4), in: RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
        }
    }

    // MARK: - 数据

    private func loadAccounts() async {
        guard env.session.isLoggedIn else { return }
        loadingAccounts = true
        if let list: [TreeAccount] = try? await env.api.get("/member/list") {
            accounts = list
        }
        loadingAccounts = false
    }

    private func selectAccount(_ account: TreeAccount) {
        userId = account.id
        if name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            name = account.displayName
        }
        if photo.isEmpty, let avatar = account.avatar, !avatar.isEmpty {
            photo = avatar
        }
        if gender == 0, let g = account.gender, g == 1 || g == 2 {
            gender = g
        }
        if !birthDateOn, let birth = account.birthDate, let parsed = IhomyDate.date(String(birth.prefix(10))) {
            birthDateOn = true
            birthDate = parsed
        }
    }

    private func handlePhoto(_ item: PhotosPickerItem) async {
        defer { photoItem = nil }
        uploadingPhoto = true
        actionError = nil
        do {
            guard let data = try await item.loadTransferable(type: Data.self),
                  let image = UIImage(data: data),
                  let jpeg = image.jpegData(compressionQuality: 0.85) else {
                throw TreeEditorError.message("照片读取失败")
            }
            let result: TreeUploadResult = try await env.api.upload(
                "/file/upload",
                fields: [:],
                files: [MultipartFile(field: "file", filename: "tree-\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg", data: jpeg)]
            )
            guard let url = result.url, !url.isEmpty else {
                throw TreeEditorError.message("照片上传失败")
            }
            photo = url
        } catch {
            actionError = apiMessage(error)
        }
        uploadingPhoto = false
    }

    private func save() async {
        guard !saving else { return }
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            validationText = "请填写姓名"
            env.showMobileToast("请填写姓名", style: .warning)
            return
        }
        validationText = nil
        saving = true
        actionError = nil
        let payload = TreeMemberRequest(
            name: trimmed,
            gender: gender,
            birthDate: birthDateOn ? birthDate.isoDay : nil,
            photo: photo.isEmpty ? nil : photo,
            userId: userId,
            fatherId: fatherId,
            motherId: motherId,
            spouseId: spouseId,
            generation: nil,
            note: note.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : note
        )
        do {
            if let existing {
                try await env.api.putVoid("/tree/\(existing.id)", body: payload)
            } else {
                try await env.api.postVoid("/tree", body: payload)
            }
            env.showMobileToast("已保存", style: .success)
            saving = false
            onSaved()
            dismiss()
        } catch {
            actionError = apiMessage(error)
            saving = false
        }
    }

    private func deleteMember() async {
        guard let existing, !deleting else { return }
        deleting = true
        actionError = nil
        do {
            try await env.api.deleteVoid("/tree/\(existing.id)")
            env.showMobileToast("已删除", style: .success)
            deleting = false
            onDeleted()
            dismiss()
        } catch {
            actionError = apiMessage(error)
            deleting = false
        }
    }
}

private enum TreeEditorError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self {
        case .message(let text): return text
        }
    }
}
