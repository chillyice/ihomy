import PhotosUI
import SwiftUI
import UIKit

struct AlbumDetailView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let albumId: Int64

    @State private var detail: AlbumDetailResponse?
    @State private var loading = false
    @State private var errorText: String?
    @State private var picked: [PhotosPickerItem] = []
    @State private var uploading = false
    @State private var viewingPhoto: PhotoItem?
    @State private var showEditAlbum = false
    @State private var confirmDeleteAlbum = false

    private let columns = [
        GridItem(.flexible(), spacing: 6),
        GridItem(.flexible(), spacing: 6),
        GridItem(.flexible(), spacing: 6)
    ]

    private var readOnly: Bool { detail?.readOnly == true }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && detail == nil {
                    LoadingBlock()
                } else if let detail {
                    header(detail, palette: palette)
                    if let parents = detail.parents, !parents.isEmpty {
                        parentsRow(parents, palette: palette)
                    }
                    if let children = detail.children, !children.isEmpty {
                        childrenSection(children, palette: palette)
                    }
                    if uploading {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small)
                            Text("正在上传照片…")
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                        }
                        .padding(.vertical, 4)
                    }
                    if detail.photos.isEmpty {
                        EmptyStateView(icon: "photo", title: "相册里还没有照片", message: readOnly ? nil : "点右上角相册图标,从系统相册选择照片上传。")
                    } else {
                        LazyVGrid(columns: columns, spacing: 6) {
                            ForEach(detail.photos) { photo in
                                Button {
                                    viewingPhoto = photo
                                } label: {
                                    RemoteImage(path: photo.url, thumbnail: true)
                                        .frame(maxWidth: .infinity)
                                        .aspectRatio(1, contentMode: .fill)
                                        .clipped()
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle(detail?.album.name ?? "相册")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if !readOnly {
                    PhotosPicker(selection: $picked, maxSelectionCount: 9, matching: .images, photoLibrary: .shared()) {
                        Image(systemName: "photo.badge.plus")
                    }
                    .disabled(uploading)
                    .accessibilityLabel("上传照片")
                    Menu {
                        Button {
                            showEditAlbum = true
                        } label: {
                            Label("编辑相册", systemImage: "pencil")
                        }
                        Button(role: .destructive) {
                            confirmDeleteAlbum = true
                        } label: {
                            Label("删除相册", systemImage: "trash")
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                    .accessibilityLabel("更多")
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .onChange(of: picked) { _, items in
            guard !items.isEmpty else { return }
            Task { await upload(items) }
        }
        .sheet(isPresented: $showEditAlbum) {
            if let detail {
                AlbumEditorView(existing: AlbumSummary(
                    id: detail.album.id,
                    name: detail.album.name ?? "",
                    type: detail.album.type,
                    visibility: detail.album.visibility,
                    coverPhotoUrl: detail.album.coverPhotoUrl,
                    cover: nil,
                    photoCount: detail.photos.count,
                    totalPhotoCount: nil,
                    childCount: detail.children?.count,
                    parentId: detail.album.parentId,
                    createdBy: detail.album.createdBy,
                    createdAt: detail.album.createdAt,
                    sharedFrom: nil,
                    readOnly: nil
                )) { Task { await load() } }
            }
        }
        .fullScreenCover(item: $viewingPhoto) { photo in
            PhotoViewerScreen(photo: photo, readOnly: readOnly) {
                Task { await load() }
            }
        }
        .confirmationDialog("确认删除这个相册？相册与其中的照片会进入回收站。", isPresented: $confirmDeleteAlbum, titleVisibility: .visible) {
            Button("删除到回收站", role: .destructive) {
                Task { await deleteAlbum() }
            }
            Button("取消", role: .cancel) {}
        }
    }

    private func header(_ detail: AlbumDetailResponse, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    Text(detail.album.name ?? "相册")
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 4)
                    TagChip(text: AlbumVisibility.label(detail.album.visibility))
                    if readOnly {
                        TagChip(text: "只读", tint: palette.warning)
                    }
                }
                HStack(spacing: 10) {
                    Label("\(detail.photos.count) 张照片", systemImage: "photo")
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                    if let createdAt = detail.album.createdAt {
                        Text(IhomyFormat.dateTime(createdAt))
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                if let shared = detail.sharedFrom,
                   let name = shared.familyName ?? shared.alias, !name.isEmpty {
                    Text("来自家庭:\(name)")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
            }
        }
    }

    private func parentsRow(_ parents: [AlbumParent], palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(parents) { parent in
                    NavigationLink(value: NativeRoute.albumDetail(parent.id)) {
                        Text(parent.name)
                            .font(.caption.weight(.medium))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(palette.brand.opacity(0.12), in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func childrenSection(_ children: [AlbumChild], palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionTitle(title: "子相册", trailing: "\(children.count) 个")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(children) { child in
                        NavigationLink(value: NativeRoute.albumDetail(child.id)) {
                            VStack(alignment: .leading, spacing: 6) {
                                if let cover = child.cover, !cover.isEmpty {
                                    RemoteImage(path: cover, thumbnail: true)
                                        .frame(width: 108, height: 108)
                                        .clipped()
                                } else {
                                    Rectangle()
                                        .fill(palette.brand.opacity(0.1))
                                        .frame(width: 108, height: 108)
                                        .overlay(Image(systemName: "photo").foregroundStyle(palette.brand.opacity(0.6)))
                                }
                                Text(child.name)
                                    .font(.footnote.weight(.medium))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                    .frame(width: 108, alignment: .leading)
                                Text("\(child.photoCount ?? 0) 张")
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .padding(8)
                            .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            detail = try await env.api.get("/album/\(albumId)")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func upload(_ items: [PhotosPickerItem]) async {
        uploading = true
        errorText = nil
        defer {
            uploading = false
            picked = []
        }
        var files: [MultipartFile] = []
        for item in items {
            guard let raw = try? await item.loadTransferable(type: Data.self) else { continue }
            if let image = UIImage(data: raw), let jpeg = image.jpegData(compressionQuality: 0.85) {
                files.append(MultipartFile(field: "files", filename: "photo-\(UUID().uuidString).jpg", mimeType: "image/jpeg", data: jpeg))
            } else {
                files.append(MultipartFile(field: "files", filename: "photo-\(UUID().uuidString).jpg", mimeType: "image/jpeg", data: raw))
            }
        }
        guard !files.isEmpty else {
            errorText = "没有读取到可上传的照片"
            return
        }
        do {
            try await env.api.uploadVoid("/album/\(albumId)/photos", files: files)
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteAlbum() async {
        do {
            try await env.api.deleteVoid("/album/\(albumId)")
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 全屏照片查看

struct PhotoViewerScreen: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let photo: PhotoItem
    let readOnly: Bool
    let onChanged: () -> Void

    @State private var showEdit = false
    @State private var confirmDelete = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            Color.black.ignoresSafeArea()
            VStack(spacing: 0) {
                HStack {
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.headline)
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.35), in: Circle())
                    }
                    .accessibilityLabel("关闭")
                    Spacer()
                    if !readOnly {
                        Menu {
                            Button {
                                showEdit = true
                            } label: {
                                Label("编辑说明", systemImage: "pencil")
                            }
                            Button(role: .destructive) {
                                confirmDelete = true
                            } label: {
                                Label("删除照片", systemImage: "trash")
                            }
                        } label: {
                            Image(systemName: "ellipsis")
                                .font(.headline)
                                .foregroundStyle(.white)
                                .frame(width: 44, height: 44)
                                .background(Color.black.opacity(0.35), in: Circle())
                        }
                        .accessibilityLabel("更多")
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)

                Spacer(minLength: 0)
                RemoteImage(path: photo.url, contentMode: .fit, thumbnail: false)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                Spacer(minLength: 0)

                VStack(alignment: .leading, spacing: 6) {
                    if let title = photo.title, !title.isEmpty {
                        Text(title)
                            .font(.headline)
                            .foregroundStyle(.white)
                    }
                    if let description = photo.description, !description.isEmpty {
                        Text(description)
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.85))
                    }
                    HStack(spacing: 10) {
                        if let takenAt = photo.takenAt, !takenAt.isEmpty {
                            Text(IhomyFormat.dateTime(takenAt))
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.7))
                        }
                        if let location = photo.location, !location.isEmpty {
                            Label(location, systemImage: "mappin")
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.7))
                        }
                    }
                    if let errorText {
                        Text(errorText)
                            .font(.caption)
                            .foregroundStyle(.red)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(Color.black.opacity(0.45))
            }
        }
        .sheet(isPresented: $showEdit) {
            PhotoEditView(photo: photo) {
                onChanged()
            }
        }
        .confirmationDialog("确认删除这张照片？会进入回收站。", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除到回收站", role: .destructive) {
                Task { await deletePhoto() }
            }
            Button("取消", role: .cancel) {}
        }
    }

    private func deletePhoto() async {
        do {
            try await env.api.deleteVoid("/photo/\(photo.id)")
            onChanged()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct PhotoEditView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let photo: PhotoItem
    let onSaved: () -> Void

    @State private var title: String
    @State private var description: String
    @State private var saving = false
    @State private var errorText: String?

    init(photo: PhotoItem, onSaved: @escaping () -> Void) {
        self.photo = photo
        self.onSaved = onSaved
        _title = State(initialValue: photo.title ?? "")
        _description = State(initialValue: photo.description ?? "")
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("照片信息") {
                    TextField("标题", text: $title)
                    TextField("描述", text: $description, axis: .vertical)
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("编辑照片")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving)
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
        let request = PhotoUpdateRequest(title: title, description: description)
        do {
            try await env.api.putVoid("/photo/\(photo.id)", body: request)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
