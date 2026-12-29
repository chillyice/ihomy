import SwiftUI

// MARK: - 表单基础件(对应 Web el-form label-position="top" / el-input / el-dialog 头部)

private struct VaultSheetHeader: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var cancelTitle: String = "取消"
    var confirmTitle: String = "保存"
    var confirmDisabled: Bool = false
    let onCancel: () -> Void
    let onConfirm: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 10) {
            Button(cancelTitle, action: onCancel)
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.textSecondary)
                .padding(.vertical, 6)
            Spacer(minLength: 4)
            Text(title)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
            Spacer(minLength: 4)
            Button(confirmTitle, action: onConfirm)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(confirmDisabled ? palette.textTertiary : palette.brand)
                .disabled(confirmDisabled)
                .padding(.vertical, 6)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.card)
        .overlay(alignment: .bottom) { Rectangle().fill(palette.line).frame(height: 1) }
    }
}

private struct VaultFormField<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            content()
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

private struct VaultInputBox<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    var minHeight: CGFloat = 38
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        content()
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .frame(minHeight: minHeight, alignment: .leading)
            .background(
                palette.backgroundSecondary.opacity(0.7),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }
}

/// 多行输入(对应 el-input type="textarea"):保密内容用等宽字体并展示字数上限,备注用普通字体。
private struct VaultTextArea: View {
    @Environment(AppEnvironment.self) private var env
    let placeholder: String
    @Binding var text: String
    var minHeight: CGFloat = 84
    var maxLength: Int = 1000
    var monospaced: Bool = false
    var showCount: Bool = false

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .trailing, spacing: 2) {
            ZStack(alignment: .topLeading) {
                if text.isEmpty {
                    Text(placeholder)
                        .font(monospaced ? .system(size: 13, design: .monospaced) : .system(size: 14))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.horizontal, 5)
                        .padding(.vertical, 8)
                        .allowsHitTesting(false)
                }
                TextEditor(text: $text)
                    .font(monospaced ? .system(size: 13, design: .monospaced) : .system(size: 14))
                    .foregroundStyle(palette.text)
                    .scrollContentBackground(.hidden)
                    .frame(minHeight: minHeight, maxHeight: monospaced ? 220 : nil)
            }
            .padding(.horizontal, 5)
            .padding(.vertical, 4)
            .background(
                palette.backgroundSecondary.opacity(0.7),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            if showCount {
                Text("\(text.count)/\(maxLength)")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.trailing, 2)
            }
        }
    }
}

// MARK: - 密码强度条 + 生成器(对应 Web .vault-strength / .vault-gen)

private struct VaultStrengthBar: View {
    let strength: VaultStrength

    var body: some View {
        let color = Color(hex: VaultPasswordStrength.colorHex(strength.score))
        HStack(spacing: 8) {
            HStack(spacing: 4) {
                ForEach(1...4, id: \.self) { index in
                    RoundedRectangle(cornerRadius: 2, style: .continuous)
                        .fill(index <= strength.score ? color : Color.gray.opacity(0.25))
                        .frame(maxWidth: .infinity)
                        .frame(height: 4)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Text("强度·\(strength.label)")
                .font(.system(size: 12))
                .foregroundStyle(color)
                .fixedSize()
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 8)
    }
}

private struct VaultCheckRow: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    @Binding var isOn: Bool

    var body: some View {
        let palette = env.theme.palette
        Button {
            isOn.toggle()
        } label: {
            HStack(spacing: 8) {
                Image(systemName: isOn ? "checkmark.square.fill" : "square")
                    .font(.system(size: 15))
                    .foregroundStyle(isOn ? palette.brand : palette.textTertiary)
                Text(label)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
            }
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// 生成器面板:打开即先摇一个密码;改任意选项即重摇(对应 Web watch(generator.visible) + @input/@change rollPassword)。
private struct VaultGeneratorPanel: View {
    @Environment(AppEnvironment.self) private var env
    let onUse: (String) -> Void

    @State private var options = VaultPasswordOptions()
    @State private var preview = ""
    @State private var emptyHint = false

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(preview.isEmpty ? "—" : preview)
                .font(.system(size: 13, design: .monospaced))
                .foregroundStyle(preview.isEmpty ? palette.textTertiary : palette.text)
                .textSelection(.enabled)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
                .background(Color.gray.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

            HStack(spacing: 10) {
                Text("长度")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Slider(
                    value: Binding(
                        get: { Double(options.length) },
                        set: { options.length = Int($0.rounded()) }
                    ),
                    in: 8...64,
                    step: 1
                )
                .tint(palette.brand)
                Text("\(options.length)")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .frame(width: 20, alignment: .trailing)
            }

            VStack(alignment: .leading, spacing: 2) {
                VaultCheckRow(label: "大写字母", isOn: Binding(get: { options.upper }, set: { options.upper = $0 }))
                VaultCheckRow(label: "小写字母", isOn: Binding(get: { options.lower }, set: { options.lower = $0 }))
                VaultCheckRow(label: "数字", isOn: Binding(get: { options.digit }, set: { options.digit = $0 }))
                VaultCheckRow(label: "符号", isOn: Binding(get: { options.symbol }, set: { options.symbol = $0 }))
                VaultCheckRow(label: "不含易混淆字符（0 O 1 l I）", isOn: Binding(get: { options.noAmbiguous }, set: { options.noAmbiguous = $0 }))
            }

            if emptyHint {
                Text("请至少选择一类字符")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.warning)
            }

            HStack(spacing: 8) {
                Spacer(minLength: 0)
                Button("生成") { roll() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button("使用这个密码") {
                    guard !preview.isEmpty else { return }
                    onUse(preview)
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(preview.isEmpty)
                .opacity(preview.isEmpty ? 0.55 : 1)
            }
        }
        .padding(14)
        .frame(width: 300)
        .background(palette.card)
        .onAppear { roll() }
        .onChange(of: options) { _, _ in roll() }
    }

    private func roll() {
        let value = VaultPasswordGenerator.generate(options)
        preview = value
        emptyHint = value.isEmpty
    }
}

// MARK: - 标签编辑器(对应 Web el-select multiple filterable allow-create default-first-option)

private struct VaultTagEditor: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var tags: [String]

    @State private var draft = ""
    @State private var errorText: String?
    @FocusState private var focused: Bool

    private var palette: ThemePalette { env.theme.palette }

    private var suggestions: [String] {
        let query = draft.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return VaultDict.tagSuggestions.filter { item in
            !tags.contains(item) && (query.isEmpty || item.lowercased().contains(query))
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            VStack(alignment: .leading, spacing: 6) {
                if !tags.isEmpty {
                    VaultFlowLayout(spacing: 6) {
                        ForEach(tags, id: \.self) { tag in
                            Button {
                                remove(tag)
                            } label: {
                                HStack(spacing: 4) {
                                    Text(tag)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(palette.textSecondary)
                                        .lineLimit(1)
                                    Image(systemName: "xmark")
                                        .font(.system(size: 8, weight: .semibold))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(
                                    palette.backgroundSecondary,
                                    in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                                )
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("移除标签 \(tag)")
                        }
                    }
                }
                TextField("输入后回车，便于搜索", text: $draft)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .focused($focused)
                    .submitLabel(.done)
                    .onSubmit { commitDraft() }
                    .onChange(of: draft) { _, newValue in
                        if newValue.contains(",") || newValue.contains("，") {
                            let parts = newValue.split(whereSeparator: { $0 == "," || $0 == "，" })
                            for part in parts { add(String(part)) }
                            draft = ""
                        }
                    }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                palette.backgroundSecondary.opacity(0.7),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .contentShape(Rectangle())
            .onTapGesture { focused = true }

            if !suggestions.isEmpty {
                VaultFlowLayout(spacing: 6) {
                    ForEach(suggestions, id: \.self) { suggestion in
                        Button {
                            add(suggestion)
                            draft = ""
                        } label: {
                            Text("+ \(suggestion)")
                                .font(.caption)
                                .foregroundStyle(palette.brand)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(
                                    palette.brand.opacity(0.08),
                                    in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            if let errorText {
                Text(errorText)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.danger)
            }
        }
    }

    private func commitDraft() {
        let value = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        let lowered = value.lowercased()
        let picked = VaultDict.tagSuggestions.first(where: { $0.lowercased().contains(lowered) }) ?? value
        add(picked)
        draft = ""
    }

    private func add(_ raw: String) {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        if tags.contains(value) {
            errorText = nil
            return
        }
        let next = tags + [value]
        guard next.joined(separator: ",").count <= 200 else {
            errorText = "标签过长"
            return
        }
        tags = next
        errorText = nil
    }

    private func remove(_ tag: String) {
        tags.removeAll { $0 == tag }
        errorText = nil
    }
}

// MARK: - 条目编辑(对应 Web el-dialog Vault 编辑表单)

private struct VaultEditorForm {
    var id: Int64?
    var kind: String
    var name: String
    var category: String
    var username: String
    var password: String
    var secret: String
    var url: String
    var note: String
    var visibility: String
}

struct VaultEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: VaultItem?
    let onSaved: () -> Void

    @State private var form: VaultEditorForm
    @State private var tags: [String]
    @State private var generatorVisible = false
    @State private var errorText: String?
    @State private var warningText: String?
    @State private var saving = false

    init(existing: VaultItem?, defaultKind: String, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
        let initial: VaultEditorForm
        if let existing {
            initial = VaultEditorForm(
                id: existing.id,
                kind: existing.normalizedKind,
                name: existing.name ?? "",
                category: existing.category ?? "OTHER",
                username: existing.username ?? "",
                password: "",
                secret: "",
                url: existing.url ?? "",
                note: existing.note ?? "",
                visibility: existing.visibility ?? "FAMILY"
            )
        } else {
            initial = VaultEditorForm(
                id: nil,
                kind: defaultKind == "SECRET" ? "SECRET" : "CREDENTIAL",
                name: "",
                category: "SITE",
                username: "",
                password: "",
                secret: "",
                url: "",
                note: "",
                visibility: "FAMILY"
            )
        }
        _form = State(initialValue: initial)
        var initialTags: [String] = []
        for tag in existing?.tagList ?? [] where !initialTags.contains(tag) {
            initialTags.append(tag)
        }
        _tags = State(initialValue: initialTags)
    }

    private var palette: ThemePalette { env.theme.palette }
    private var isEditing: Bool { form.id != nil }
    private var isSecret: Bool { form.kind == "SECRET" }
    private var sheetTitle: String {
        if isEditing { return "编辑条目" }
        return isSecret ? "新增保密文本" : "新增条目"
    }
    private var strength: VaultStrength { VaultPasswordStrength.evaluate(form.password) }

    var body: some View {
        VStack(spacing: 0) {
            VaultSheetHeader(
                title: sheetTitle,
                cancelTitle: "取消",
                confirmTitle: saving ? "保存中…" : "保存",
                confirmDisabled: saving,
                onCancel: { dismiss() },
                onConfirm: { Task { await save() } }
            )
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText) { self.errorText = nil }
                    }
                    if let warningText {
                        warningBanner(warningText)
                    }
                    kindField
                    VaultFormField(label: "名称") {
                        VaultInputBox {
                            TextField(
                                isSecret ? "如：服务器 SSH 密钥、API Secret" : "如：家庭网盘、宽带账号",
                                text: limited($form.name, 100)
                            )
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        }
                    }
                    if !isSecret {
                        categoryField
                    }
                    visibilityField
                    if !isSecret {
                        VaultFormField(label: "账号") {
                            VaultInputBox {
                                TextField("用户名 / 手机号 / 卡号", text: limited($form.username, 200))
                                    .textInputAutocapitalization(.never)
                                    .autocorrectionDisabled()
                            }
                        }
                        passwordField
                        VaultFormField(label: "登录地址") {
                            VaultInputBox {
                                TextField("如：https://example.com", text: limited($form.url, 500))
                                    .textInputAutocapitalization(.never)
                                    .autocorrectionDisabled()
                                    .keyboardType(.URL)
                            }
                        }
                    } else {
                        VaultFormField(label: "保密内容") {
                            VaultTextArea(
                                placeholder: isEditing ? "留空则保留原有保密内容" : "粘贴 SecretKey、密文或其他需要保密的长文本",
                                text: limited($form.secret, 20000),
                                minHeight: 158,
                                maxLength: 20000,
                                monospaced: true,
                                showCount: true
                            )
                        }
                    }
                    VaultFormField(label: "标签") {
                        VaultTagEditor(tags: $tags)
                    }
                    VaultFormField(label: "备注") {
                        VaultTextArea(
                            placeholder: "补充说明（可选）",
                            text: limited($form.note, 1000),
                            minHeight: 84,
                            maxLength: 1000,
                            monospaced: false,
                            showCount: false
                        )
                    }
                }
                .padding(16)
            }
        }
        .background(palette.background.ignoresSafeArea())
    }

    // MARK: 字段

    private var kindField: some View {
        VaultFormField(label: "条目类型") {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 18) {
                    kindOption(value: "CREDENTIAL", label: "账号密码")
                    kindOption(value: "SECRET", label: "保密文本")
                }
                if !isEditing {
                    Text("账号密码存登录凭证；保密文本存 SecretKey、密文等需要加密保存的长内容")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(2)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    private func kindOption(value: String, label: String) -> some View {
        let active = form.kind == value
        return Button {
            if !isEditing { form.kind = value }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: active ? "largecircle.fill.circle" : "circle")
                    .font(.system(size: 15))
                    .foregroundStyle(active ? palette.brand : palette.textTertiary)
                Text(label)
                    .font(.system(size: 14))
                    .foregroundStyle(isEditing && !active ? palette.textTertiary : palette.text)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(isEditing)
        .opacity(isEditing && !active ? 0.75 : 1)
    }

    private var categoryField: some View {
        VaultFormField(label: "分类") {
            IhomyMenu("分类") {
                ForEach(VaultDict.categories, id: \.self) { value in
                    IhomyMenuButton {
                        form.category = value
                    } label: {
                        if form.category == value {
                            Label(VaultDict.category(value), systemImage: "checkmark")
                        } else {
                            Text(VaultDict.category(value))
                        }
                    }
                }
            } label: {
                VaultInputBox {
                    HStack(spacing: 6) {
                        Text(VaultDict.category(form.category))
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
            }
        }
    }

    private var visibilityField: some View {
        VaultFormField(label: "谁能看到") {
            HStack(spacing: 18) {
                visibilityOption(value: "FAMILY", label: "家庭成员都能看到")
                visibilityOption(value: "PRIVATE", label: "仅自己")
            }
        }
    }

    private func visibilityOption(value: String, label: String) -> some View {
        let active = form.visibility == value
        return Button {
            form.visibility = value
        } label: {
            HStack(spacing: 6) {
                Image(systemName: active ? "largecircle.fill.circle" : "circle")
                    .font(.system(size: 15))
                    .foregroundStyle(active ? palette.brand : palette.textTertiary)
                Text(label)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var passwordField: some View {
        VaultFormField(label: "密码") {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 8) {
                    VaultInputBox {
                        TextField(
                            isEditing ? "留空则保留原密码" : "留空表示不修改",
                            text: limited($form.password, 128)
                        )
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .textContentType(.newPassword)
                    }
                    Button("生成") { generatorVisible = true }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: false))
                        .popover(isPresented: $generatorVisible, arrowEdge: .bottom) {
                            VaultGeneratorPanel { generated in
                                form.password = generated
                                generatorVisible = false
                            }
                            .presentationCompactAdaptation(.popover)
                        }
                }
                if !form.password.isEmpty {
                    VaultStrengthBar(strength: strength)
                    if !strength.hints.isEmpty {
                        Text(strength.hintText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.top, 4)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
        }
    }

    private func warningBanner(_ text: String) -> some View {
        HStack(spacing: 6) {
            Image(systemName: "exclamationmark.circle")
                .font(.system(size: 13))
            Text(text)
                .font(.system(size: 13))
            Spacer(minLength: 0)
        }
        .foregroundStyle(palette.warning)
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(palette.warning.opacity(0.1), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    /// 对齐 Web maxlength:输入时按字段上限截断。
    private func limited(_ binding: Binding<String>, _ maxLength: Int) -> Binding<String> {
        Binding(
            get: { binding.wrappedValue },
            set: { newValue in
                binding.wrappedValue = String(newValue.prefix(maxLength))
            }
        )
    }

    // MARK: 保存

    private func save() async {
        guard !saving else { return }
        let trimmedName = form.name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty else {
            warningText = "请填写名称"
            return
        }
        let tagJoined = tags.joined(separator: ",")
        guard tagJoined.count <= 200 else {
            warningText = "标签过长"
            return
        }
        warningText = nil
        errorText = nil
        saving = true
        defer { saving = false }

        let request = VaultItemRequest(
            kind: form.kind,
            name: trimmedName,
            category: form.category,
            username: isSecret ? "" : form.username.trimmingCharacters(in: .whitespacesAndNewlines),
            password: isSecret ? "" : form.password,
            secret: isSecret ? form.secret : "",
            url: isSecret ? "" : form.url.trimmingCharacters(in: .whitespacesAndNewlines),
            tags: tagJoined,
            note: form.note,
            visibility: form.visibility
        )
        do {
            if let id = form.id {
                try await env.api.putVoid("/vault/\(id)", body: request)
            } else {
                try await env.api.postVoid("/vault", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            if error is CancellationError { return }
            let message = apiMessage(error)
            errorText = message.isEmpty ? "保存失败" : "保存失败：\(message)"
        }
    }
}

// MARK: - 查看/复制前二次校验(对应 Web unlock 弹窗)

struct VaultUnlockSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let item: VaultItem
    let action: VaultRevealAction
    let onResolved: (String) -> Void

    @State private var password = ""
    @State private var verification = UUID()
    @State private var showPassword = false
    @State private var errorText = ""
    @State private var loading = false
    @FocusState private var inputFocused: Bool

    private var palette: ThemePalette { env.theme.palette }

    private var hintText: String {
        let name = item.displayName
        if item.isSecret {
            return "查看或复制「\(name)」的保密内容，需要输入当前账号的登录密码。"
        }
        return "查看或复制「\(name)」的密码，需要输入当前账号的登录密码。"
    }

    private var confirmTitle: String {
        if loading { return "验证中…" }
        return action == .copy ? "验证并复制" : "验证并查看"
    }

    private var limitedPassword: Binding<String> {
        Binding(
            get: { password },
            set: { password = String($0.prefix(128)) }
        )
    }

    var body: some View {
        VStack(spacing: 0) {
            VaultSheetHeader(
                title: "验证登录密码",
                cancelTitle: "取消",
                confirmTitle: confirmTitle,
                confirmDisabled: loading || password.isEmpty,
                onCancel: { dismiss() },
                onConfirm: { Task { await submit() } }
            )
            VStack(alignment: .leading, spacing: 10) {
                Text(hintText)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
                HStack(spacing: 6) {
                    Group {
                        if showPassword {
                            TextField("请输入登录密码", text: limitedPassword)
                                .textContentType(.password)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .focused($inputFocused)
                                .onSubmit { Task { await submit() } }
                        } else {
                            SecureField("请输入登录密码", text: limitedPassword)
                                .textContentType(.password)
                                .focused($inputFocused)
                                .onSubmit { Task { await submit() } }
                        }
                    }
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)

                    Button {
                        showPassword.toggle()
                        inputFocused = true
                    } label: {
                        Image(systemName: showPassword ? "eye.slash" : "eye")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(showPassword ? "隐藏密码" : "显示密码")
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .frame(minHeight: 38)
                .background(
                    palette.backgroundSecondary.opacity(0.7),
                    in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
                if !errorText.isEmpty {
                    Text(errorText)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.danger)
                }
            }
            .padding(16)
            Spacer(minLength: 0)
        }
        .background(palette.background.ignoresSafeArea())
        .task {
            try? await Task.sleep(nanoseconds: 250_000_000)
            guard !Task.isCancelled else { return }
            inputFocused = true
        }
        .onDisappear {
            verification = UUID()
            password = ""
            showPassword = false
        }
    }

    private func submit() async {
        guard !loading, !password.isEmpty else { return }
        let request = UUID()
        verification = request
        let account = env.session.familyScopeKey
        loading = true
        errorText = ""
        defer { loading = false }
        do {
            let plain: String
            if item.isSecret {
                let response: VaultRevealResponse = try await env.api.post(
                    "/vault/\(item.id)/secret",
                    body: VaultRevealRequest(password: password)
                )
                plain = response.secret ?? ""
            } else {
                let response: VaultRevealResponse = try await env.api.post(
                    "/vault/\(item.id)/password",
                    body: VaultRevealRequest(password: password)
                )
                plain = response.password ?? ""
            }
            guard !Task.isCancelled, request == verification, account == env.session.familyScopeKey else { return }
            password = ""
            showPassword = false
            dismiss()
            onResolved(plain)
        } catch {
            guard !Task.isCancelled, request == verification else { return }
            password = ""
            showPassword = false
            if let apiError = error as? APIError {
                switch apiError {
                case .business(let code, _):
                    if code == 1003 {
                        errorText = "登录密码错误，请重新输入"
                        password = ""
                        return
                    }
                    if code == 429 {
                        errorText = "密码验证失败次数过多，请稍后再试"
                        return
                    }
                case .http(let status, _):
                    if status == 429 {
                        errorText = "密码验证失败次数过多，请稍后再试"
                        return
                    }
                default:
                    break
                }
            }
            let message = apiMessage(error)
            if message.isEmpty {
                errorText = item.isSecret ? "查看保密内容失败" : "查看密码失败"
            } else {
                errorText = message
            }
        }
    }
}
