import SwiftUI

// MARK: - 新建/编辑分类弹窗

struct LibraryCategoryDialog: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let categories: [LibraryCategory]
    var editing: LibraryCategory? = nil
    var presetParentId: Int64? = nil
    var onSaved: (LibraryCategory) -> Void = { _ in }

    @State private var name = ""
    @State private var parentId: Int64?
    @State private var saving = false
    @State private var errorText: String?
    @State private var didInit = false

    private var palette: ThemePalette { env.theme.palette }

    private var parentNodes: [LibraryCategoryNode] {
        let excluded = libraryCategoryExclusion(categories: categories, editingId: editing?.id)
        return libraryCategoryNodes(categories, excluding: excluded)
    }

    private var parentLabel: String {
        guard let parentId else { return "根分类(无父级)" }
        let found = libraryCategoryName(parentId, categories: categories)
        return found.isEmpty ? "根分类(无父级)" : found
    }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack {
                Text(editing == nil ? "新建分类" : "编辑分类")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button { dismiss() } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)
            .padding(.bottom, 10)
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("父分类")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        IhomyMenu("上级分类") {
                            IhomyMenuButton("根分类(无父级)") { parentId = nil }
                            ForEach(parentNodes) { node in
                                IhomyMenuButton(String(repeating: "　", count: node.depth) + node.category.name) {
                                    parentId = node.category.id
                                }
                            }
                        } label: {
                            HStack {
                                Text(parentLabel)
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                Spacer(minLength: 6)
                                Image(systemName: "chevron.up.chevron.down")
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(palette.textSecondary)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                        }
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("分类名称")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                        TextField("输入分类名称", text: $name)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                            .submitLabel(.done)
                            .onSubmit { Task { await save() } }
                    }
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 14)
            }
            Rectangle().fill(palette.border).frame(height: 1)
            HStack(spacing: 10) {
                Spacer(minLength: 0)
                Button("取消") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button(saving ? "保存中…" : "确定") {
                    Task { await save() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || saving)
                .opacity(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || saving ? 0.5 : 1)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
        }
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.medium])
        .task {
            guard !didInit else { return }
            didInit = true
            if let editing {
                name = editing.name
                parentId = editing.parentId
                if parentId == 0 { parentId = nil }
            } else if let presetParentId {
                parentId = presetParentId
            }
        }
    }

    @MainActor
    private func save() async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !saving else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let body = LibraryCategorySaveRequest(name: trimmed, parentId: parentId)
            let saved: LibraryCategory
            if let editing {
                saved = try await env.api.put("/library/categories/\(editing.id)", body: body)
            } else {
                saved = try await env.api.post("/library/categories", body: body)
            }
            env.showMobileToast("保存成功", style: .success)
            onSaved(saved)
            dismiss()
        } catch {
            errorText = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 书签分类多选(编辑页)

struct LibraryCategoryMultiPickerSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let categories: [LibraryCategory]
    @Binding var selection: Set<Int64>

    private var palette: ThemePalette { env.theme.palette }
    private var nodes: [LibraryCategoryNode] { libraryCategoryNodes(categories) }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack {
                Text("选择分类(可多选)")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button("清除") { selection = [] }
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)
            .padding(.bottom, 10)
            Rectangle().fill(palette.border).frame(height: 1)
            if nodes.isEmpty {
                EmptyStateView(icon: "folder", title: "暂无分类", message: "点击添加按钮创建分类")
            } else {
                ScrollView {
                    VStack(spacing: 2) {
                        ForEach(nodes) { node in
                            let on = selection.contains(node.category.id)
                            Button {
                                if on {
                                    selection.remove(node.category.id)
                                } else {
                                    selection.insert(node.category.id)
                                }
                            } label: {
                                HStack(spacing: 8) {
                                    if node.depth > 0 {
                                        Spacer().frame(width: CGFloat(min(node.depth, 4)) * 14)
                                    }
                                    Image(systemName: on ? "checkmark.circle.fill" : "circle")
                                        .font(.system(size: 16))
                                        .foregroundStyle(on ? palette.brand : palette.textTertiary)
                                    Text(node.category.name)
                                        .font(.system(size: 14))
                                        .foregroundStyle(palette.text)
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 9)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(
                                    on ? palette.brand.opacity(0.07) : Color.clear,
                                    in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(10)
                }
            }
            Rectangle().fill(palette.border).frame(height: 1)
            HStack {
                Spacer(minLength: 0)
                Button("完成") { dismiss() }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
        }
        .background(palette.card.ignoresSafeArea())
    }
}

// MARK: - 移动分类弹窗

struct LibraryMoveCategorySheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let ids: [Int64]
    let categories: [LibraryCategory]
    var onSaved: () -> Void = {}

    @State private var categoryId: Int64?
    @State private var saving = false
    @State private var errorText: String?

    private var palette: ThemePalette { env.theme.palette }
    private var nodes: [LibraryCategoryNode] { libraryCategoryNodes(categories) }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack {
                Text("移动分类")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 8)
                Button { dismiss() } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)
            .padding(.bottom, 10)
            Rectangle().fill(palette.border).frame(height: 1)
            if let errorText {
                ErrorBanner(message: errorText)
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
            }
            ScrollView {
                VStack(spacing: 2) {
                    optionRow(id: nil, title: "移至全部分类", depth: 0, palette: palette)
                    ForEach(nodes) { node in
                        optionRow(id: node.category.id, title: node.category.name, depth: node.depth, palette: palette)
                    }
                }
                .padding(10)
            }
            Rectangle().fill(palette.border).frame(height: 1)
            HStack(spacing: 10) {
                Spacer(minLength: 0)
                Button("取消") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button(saving ? "保存中…" : "确定") {
                    Task { await confirm() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(saving)
                .opacity(saving ? 0.6 : 1)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 12)
        }
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }

    private func optionRow(id: Int64?, title: String, depth: Int, palette: ThemePalette) -> some View {
        let selected = categoryId == id
        return Button {
            categoryId = id
        } label: {
            HStack(spacing: 8) {
                if depth > 0 {
                    Spacer().frame(width: CGFloat(min(depth, 4)) * 14)
                }
                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 16))
                    .foregroundStyle(selected ? palette.brand : palette.textTertiary)
                Text(title)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(selected ? palette.brand.opacity(0.07) : Color.clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    @MainActor
    private func confirm() async {
        guard !saving else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let body = LibraryBatchMoveRequest(ids: ids, categoryId: categoryId)
            let _: EmptyData = try await env.api.put("/library/batch/move", body: body)
            env.showMobileToast("保存成功", style: .success)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }
}

// MARK: - 可见范围四档选择

struct LibraryVisibilityPicker: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var selection: String

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        VStack(alignment: .leading, spacing: 8) {
            CinemaAudienceFlowLayout(spacing: 8) {
                ForEach(LibraryVisibility.allCases) { option in
                    let on = selection == option.rawValue
                    Button {
                        selection = option.rawValue
                    } label: {
                        Text(option.label)
                            .font(.system(size: 13, weight: on ? .semibold : .medium))
                            .foregroundStyle(on ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(
                                on ? palette.brand : palette.backgroundSecondary.opacity(0.55),
                                in: RoundedRectangle(cornerRadius: palette.isWarm ? 9 : 12, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: palette.isWarm ? 9 : 12, style: .continuous)
                                    .strokeBorder(on ? palette.brand : palette.border, lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
            if let current = LibraryVisibility(rawValue: selection) {
                Text(current.hint)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
    }
}
