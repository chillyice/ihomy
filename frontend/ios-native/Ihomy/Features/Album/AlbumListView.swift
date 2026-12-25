import SwiftUI

struct AlbumListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var albums: [AlbumSummary] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var showCreate = false
    @State private var editing: AlbumSummary?
    @State private var pendingDelete: AlbumSummary?

    private let columns = [
        GridItem(.flexible(), spacing: 12),
        GridItem(.flexible(), spacing: 12)
    ]

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && albums.isEmpty {
                    LoadingBlock()
                } else if albums.isEmpty && errorText == nil {
                    EmptyStateView(icon: "photo.on.rectangle", title: "还没有相册", message: "点右上角「+」新建相册,进入相册后可以从相册选择照片上传。")
                } else {
                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(albums) { album in
                            albumCell(album, palette: palette)
                        }
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("相册")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                NavigationLink(value: NativeRoute.recycle) {
                    Image(systemName: "trash")
                }
                .accessibilityLabel("回收站")
                Button {
                    showCreate = true
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel("新建相册")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            AlbumEditorView { Task { await load() } }
        }
        .sheet(item: $editing) { album in
            AlbumEditorView(existing: album) { Task { await load() } }
        }
        .confirmationDialog("确认删除这个相册？相册及其中的照片会进入回收站。", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { album in
            Button("删除到回收站", role: .destructive) { Task { await delete(album) } }
            Button("取消", role: .cancel) {}
        }
    }

    private func albumCell(_ album: AlbumSummary, palette: ThemePalette) -> some View {
        NavigationLink(value: NativeRoute.albumDetail(album.id)) {
            VStack(alignment: .leading, spacing: 8) {
                ZStack {
                    if let path = album.coverPath {
                        RemoteImage(path: path, thumbnail: true)
                            .frame(maxWidth: .infinity)
                            .aspectRatio(1, contentMode: .fill)
                            .clipped()
                    } else {
                        Rectangle()
                            .fill(palette.brand.opacity(0.1))
                            .aspectRatio(1, contentMode: .fit)
                            .overlay(
                                Image(systemName: "photo.on.rectangle")
                                    .font(.title2)
                                    .foregroundStyle(palette.brand.opacity(0.7))
                            )
                    }
                }
                .frame(maxWidth: .infinity)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))

                Text(album.name)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)

                HStack(spacing: 6) {
                    Text("\(album.photoCount ?? 0) 张")
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                    if let childCount = album.childCount, childCount > 0 {
                        Text("· \(childCount) 个子相册")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Spacer(minLength: 0)
                }

                HStack(spacing: 4) {
                    TagChip(text: AlbumVisibility.label(album.visibility))
                    if album.readOnly == true {
                        TagChip(text: "只读", tint: palette.warning)
                    }
                }
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .contextMenu {
            if album.readOnly != true {
                Button {
                    editing = album
                } label: {
                    Label("编辑相册", systemImage: "pencil")
                }
                Button(role: .destructive) {
                    pendingDelete = album
                } label: {
                    Label("删除到回收站", systemImage: "trash")
                }
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            albums = try await env.api.get("/album/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func delete(_ album: AlbumSummary) async {
        do {
            try await env.api.deleteVoid("/album/\(album.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 新建 / 编辑相册

struct AlbumEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let existing: AlbumSummary?
    let onSaved: () -> Void

    @State private var name: String
    @State private var visibility: String
    @State private var saving = false
    @State private var errorText: String?

    init(existing: AlbumSummary? = nil, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
        _name = State(initialValue: existing?.name ?? "")
        _visibility = State(initialValue: existing?.visibility ?? "FAMILY")
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("相册") {
                    TextField("相册名称", text: $name)
                    Picker("可见范围", selection: $visibility) {
                        ForEach(AlbumVisibility.options, id: \.self) { code in
                            Text(AlbumVisibility.label(code)).tag(code)
                        }
                    }
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新建相册" : "编辑相册")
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
            .alert("保存失败", isPresented: Binding(get: { errorText != nil }, set: { if !$0 { errorText = nil } })) {
                Button("好", role: .cancel) {}
            } message: {
                Text(errorText ?? "")
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        let request = AlbumRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            type: visibility == "PRIVATE" ? "private" : "public",
            visibility: visibility
        )
        do {
            if let existing {
                try await env.api.putVoid("/album/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/album", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
