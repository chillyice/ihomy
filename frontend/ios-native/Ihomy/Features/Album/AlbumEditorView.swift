import SwiftUI

/// 新建 / 编辑相册弹窗:对应 Web `Album.vue` 的相册编辑对话框(宽 420)。
/// - 相册名 + 可见范围四档;新建默认「公开」,编辑回填当前相册;
/// - 仅「亲友圈」展示分享家庭选择器;其余档位保存时清空受众;
/// - 分享设置失败不影响相册本身已保存。
struct AlbumEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: AlbumSummary?
    let toastState: AlbumToastState
    let onSaved: () -> Void

    @State private var name: String
    @State private var visibility: String
    @State private var saving = false
    @State private var audience = AlbumAudienceStore()
    @FocusState private var nameFocused: Bool

    init(existing: AlbumSummary? = nil, toastState: AlbumToastState, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.toastState = toastState
        self.onSaved = onSaved
        _name = State(initialValue: existing?.name ?? "")
        _visibility = State(initialValue: existing?.normalizedVisibility ?? "PUBLIC")
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("相册名")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.text)
                        TextField("如：宝宝成长、旅行回忆", text: $name)
                            .textFieldStyle(.plain)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(nameFocused ? palette.brand.opacity(0.65) : palette.border, lineWidth: 1)
                            )
                            .focused($nameFocused)
                            .submitLabel(.done)
                            .onSubmit { Task { await onSave() } }
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        Text("可见范围")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.text)
                        AlbumVisibilityOptionsView(selection: $visibility)
                    }

                    if AlbumVisibility.needsAudience(visibility) {
                        VStack(alignment: .leading, spacing: 0) {
                            if audience.loading && !audience.loaded {
                                HStack(spacing: 8) {
                                    ProgressView()
                                        .controlSize(.small)
                                        .tint(palette.brand)
                                    Text("加载中…")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.vertical, 8)
                            } else if audience.canShare {
                                AlbumAudiencePickerView(store: audience, disabled: saving)
                            } else {
                                Text("当前设置下，你不能再把这条内容分享到圈外。")
                                    .font(.system(size: 12))
                                    .lineSpacing(3)
                                    .foregroundStyle(palette.textSecondary)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }
                        .padding(.top, 2)
                    }
                }
                .padding(20)
                .frame(maxWidth: 420, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
            .background {
                if palette.isWarm {
                    WarmPaperBackground(palette: palette, washOpacity: 0.88)
                        .ignoresSafeArea()
                } else {
                    palette.background.ignoresSafeArea()
                }
            }
            .navigationTitle(existing == nil ? "新建相册" : "编辑相册")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .disabled(saving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await onSave() }
                    } label: {
                        if saving {
                            ProgressView()
                                .controlSize(.small)
                        } else {
                            Text("保存")
                        }
                    }
                    .disabled(saving)
                }
            }
            .tint(palette.brand)
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(saving)
        .task {
            nameFocused = existing == nil
            await audience.load(
                env: env,
                contentId: existing?.id,
                type: "album",
                applyDefaults: existing == nil
            )
        }
    }

    @MainActor
    private func onSave() async {
        guard !saving else { return }
        // 与 Web 一致:仅校验非空,不自动 trim。
        guard !name.isEmpty else {
            toastState.show("请输入相册名称", style: .warning)
            return
        }
        saving = true
        defer { saving = false }

        let payload = AlbumRequest(
            name: name,
            type: visibility == "PUBLIC" ? "public" : "private",
            visibility: visibility
        )

        var albumId = existing?.id
        do {
            if let id = albumId {
                try await env.api.putVoid("/album/\(id)", body: payload)
            } else {
                let created: AlbumEntity = try await env.api.post("/album", body: payload)
                albumId = created.id
            }
        } catch {
            toastState.show(apiMessage(error), style: .error)
            return
        }

        var delayedNotice: (text: String, style: MobileToastStyle)?
        let picked: [Int64]?
        if audience.loaded && audience.canShare {
            picked = AlbumVisibility.needsAudience(visibility) ? Array(audience.selected).sorted() : []
        } else {
            picked = nil
        }
        if let albumId, let picked {
            do {
                let result: AlbumAudienceSaveResult = try await env.api.put(
                    "/album/\(albumId)/audience",
                    body: AlbumAudienceRequest(targetFamilyIds: picked)
                )
                if !picked.isEmpty, result.targetCount == 0 {
                    delayedNotice = ("还没有勾选具体家庭，保存后仍然只有自家人能看到。", .normal)
                }
            } catch {
                delayedNotice = ("内容已保存，但分享没有设置成功", .warning)
            }
        }

        toastState.show("保存成功", style: .success)
        if let delayedNotice {
            let state = toastState
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: 1_200_000_000)
                state.show(delayedNotice.text, style: delayedNotice.style)
            }
        }
        onSaved()
        dismiss()
    }
}
