import SwiftUI
import PhotosUI
import UIKit
import UniformTypeIdentifiers

private struct AnnouncementItem: Decodable, Identifiable, Equatable {
    let id: Int64
    let title: String?
    let imageUrl: String?
    let linkUrl: String?
    let sortOrder: Int?
    let enabled: Int?
    let startDate: String?
    let endDate: String?
    let createdAt: String?

    var displayTitle: String {
        let value = (title ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return value.isEmpty ? "公告" : value
    }

    var hasLink: Bool {
        guard let linkUrl else { return false }
        return !linkUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var isOff: Bool { enabled == 0 }
}

private struct AnnouncementRequest: Encodable {
    let title: String
    let imageUrl: String?
    let linkUrl: String?
    let sortOrder: Int?
    let enabled: Int?
    let startDate: String?
    let endDate: String?
}

private struct AnnouncementUploadResponse: Decodable {
    let url: String?
}

private struct AnnouncementEditorContext: Identifiable {
    let id = UUID()
    let existing: AnnouncementItem?
}

private enum AnnouncementDate {
    static let formatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        formatter.timeZone = .current
        return formatter
    }()

    static func parse(_ raw: String?) -> Date? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        return formatter.date(from: trimmed)
    }

    static func string(_ date: Date?) -> String? {
        guard let date else { return nil }
        return formatter.string(from: date)
    }

    static func today() -> String {
        formatter.string(from: Date())
    }
}

/// 家庭公告页:家长维护图片横幅 + 链接;成员只读,访客展示公开家庭公告。
/// 暖居沿用纸面卡片与手绘按钮,非暖居回落到主题色;桌面自适应多列,手机单列,编辑表单在窄屏折为单列。
struct AnnouncementListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [AnnouncementItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var actionError: String?
    @State private var notice: String?
    @State private var deleteTarget: AnnouncementItem?
    @State private var deletingId: Int64?
    @State private var editorContext: AnnouncementEditorContext?
    @State private var refreshToken = 0

    private var isOwner: Bool { env.session.isOwner }
    private var isGuest: Bool { !env.session.isLoggedIn }

    private var gridColumns: [GridItem] {
        if env.layout.isMobileLayout {
            return [GridItem(.flexible(), spacing: 16, alignment: .top)]
        }
        return [GridItem(.adaptive(minimum: 300), spacing: 16, alignment: .top)]
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                toolbar(palette: palette)
                if let notice, !env.layout.isMobileLayout {
                    noticeBanner(notice, palette: palette)
                }
                if let errorText {
                    ErrorBanner(message: errorText) { refreshToken += 1 }
                }
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                content(palette: palette)
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 12 : 16)
            .padding(.top, 10)
            .padding(.bottom, 28)
            .frame(maxWidth: 1100)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("家庭公告")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await load() }
        .task(id: refreshToken) { await load() }
        .task(id: notice) {
            guard notice != nil else { return }
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            notice = nil
        }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    refreshToken += 1
                } label: {
                    if loading && !items.isEmpty {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                .accessibilityLabel("刷新")
            }
        }
        .sheet(item: $editorContext) { context in
            AnnouncementEditorView(existing: context.existing) {
                showNotice("保存成功")
                Task { await load() }
            }
        }
        .alert("提示", isPresented: Binding(
            get: { deleteTarget != nil },
            set: { if !$0 { deleteTarget = nil } }
        )) {
            Button("取消", role: .cancel) { deleteTarget = nil }
            Button("删除", role: .destructive) {
                guard let target = deleteTarget else { return }
                deleteTarget = nil
                Task { await deleteItem(target) }
            }
        } message: {
            if let target = deleteTarget {
                Text("确认删除「\(target.displayTitle)」？")
            }
        }
    }

    // MARK: - 工具栏与提示

    private func toolbar(palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            if !isOwner {
                Text("仅家长可发布与维护")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            Spacer(minLength: 0)
            if isOwner {
                Button {
                    editorContext = AnnouncementEditorContext(existing: nil)
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "plus")
                            .font(.system(size: 12, weight: .semibold))
                        Text("发布公告")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: env.layout.isMobileLayout))
                .accessibilityLabel("发布公告")
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .warmStandardShadow(palette)
    }

    private func noticeBanner(_ text: String, palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.green)
            Text(text)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.green.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.green.opacity(0.25), lineWidth: 1)
        )
        .transition(.opacity)
    }

    // MARK: - 列表内容

    @ViewBuilder
    private func content(palette: ThemePalette) -> some View {
        if loading && items.isEmpty {
            LoadingBlock()
        } else if items.isEmpty {
            if errorText == nil {
                EmptyStateView(
                    icon: "megaphone",
                    title: isGuest ? "暂无公告" : "还没有公告"
                )
            }
        } else {
            LazyVGrid(columns: gridColumns, spacing: 16) {
                ForEach(items) { item in
                    announcementCard(item, palette: palette)
                }
            }
        }
    }

    private func announcementCard(_ item: AnnouncementItem, palette: ThemePalette) -> some View {
        let radius: CGFloat = palette.isWarm ? 14 : 20
        return VStack(alignment: .leading, spacing: 0) {
            if item.hasLink {
                Button {
                    openLink(item.linkUrl ?? "")
                } label: {
                    bannerContent(item, palette: palette)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("打开链接：\(item.linkUrl ?? "")")
            } else {
                bannerContent(item, palette: palette)
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(item.displayTitle)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .multilineTextAlignment(.leading)
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)
                    if item.hasLink {
                        Image(systemName: "link")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.accent)
                            .accessibilityHidden(true)
                    }
                    Spacer(minLength: 0)
                }
                if item.hasLink, let link = item.linkUrl?.trimmingCharacters(in: .whitespacesAndNewlines), !link.isEmpty {
                    Text(link)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(2)
                        .truncationMode(.middle)
                        .multilineTextAlignment(.leading)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)

            if isOwner {
                HStack(spacing: 4) {
                    Spacer(minLength: 0)
                    Button {
                        editorContext = AnnouncementEditorContext(existing: item)
                    } label: {
                        Image(systemName: "pencil")
                            .font(.system(size: 14, weight: .medium))
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(palette.textSecondary)
                    .accessibilityLabel("编辑")
                    .disabled(deletingId == item.id)

                    Button {
                        deleteTarget = item
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 14, weight: .medium))
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(palette.danger)
                    .accessibilityLabel("删除")
                    .disabled(deletingId == item.id)
                }
                .padding(.horizontal, 12)
                .padding(.top, 4)
                .padding(.bottom, 10)
            }
        }
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: radius, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .warmStandardShadow(palette)
        .opacity(item.isOff ? 0.55 : 1)
    }

    @ViewBuilder
    private func bannerContent(_ item: AnnouncementItem, palette: ThemePalette) -> some View {
        ZStack(alignment: .topTrailing) {
            Group {
                if let imageUrl = trimmed(item.imageUrl), !imageUrl.isEmpty {
                    RemoteImage(path: imageUrl, contentMode: .fill, thumbnail: true)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    Color.clear.overlay {
                        Text(item.displayTitle)
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(palette.brand)
                            .multilineTextAlignment(.center)
                            .lineLimit(3)
                            .padding(16)
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            if isOwner, let status = statusInfo(item) {
                Text(status.text)
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                    .background(status.color, in: Capsule())
                    .padding(8)
            }
        }
        .aspectRatio(16.0 / 7.0, contentMode: .fit)
        .background(palette.brand.opacity(0.06))
        .clipped()
        .contentShape(Rectangle())
    }

    private func statusInfo(_ item: AnnouncementItem) -> (text: String, color: Color)? {
        guard isOwner else { return nil }
        if item.isOff {
            return ("已停用", Color.black.opacity(0.55))
        }
        let today = AnnouncementDate.today()
        if let start = trimmed(item.startDate), !start.isEmpty, start > today {
            return ("待生效", Color(hex: 0xE6A23C).opacity(0.9))
        }
        if let end = trimmed(item.endDate), !end.isEmpty, end < today {
            return ("已过期", Color(hex: 0x787878).opacity(0.85))
        }
        return nil
    }

    private func trimmed(_ value: String?) -> String? {
        guard let value else { return nil }
        let result = value.trimmingCharacters(in: .whitespacesAndNewlines)
        return result.isEmpty ? nil : result
    }

    private func openLink(_ raw: String) {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        if let url = URL(string: value), let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https" {
            UIApplication.shared.open(url)
            return
        }
        if let relative = URL(string: value, relativeTo: AppConfig.serverOrigin)?.absoluteURL {
            UIApplication.shared.open(relative)
        }
    }

    // MARK: - 数据

    @MainActor
    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let result: [AnnouncementItem] = try await env.api.get("/announcement/list")
            items = result
        } catch is CancellationError {
            // 页面离开或刷新被取消时保留旧数据
        } catch {
            errorText = apiMessage(error)
        }
    }

    @MainActor
    private func deleteItem(_ item: AnnouncementItem) async {
        guard deletingId == nil else { return }
        deletingId = item.id
        actionError = nil
        defer { deletingId = nil }
        do {
            try await env.api.deleteVoid("/announcement/\(item.id)")
            items.removeAll { $0.id == item.id }
            showNotice("已删除")
            await load()
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func showNotice(_ text: String) {
        if env.layout.isMobileLayout {
            env.showMobileToast(text, style: .success)
        } else {
            notice = text
        }
    }
}

// MARK: - 发布 / 编辑公告

private struct AnnouncementEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let existing: AnnouncementItem?
    let onSaved: () -> Void

    @State private var title: String
    @State private var imageUrl: String
    @State private var linkUrl: String
    @State private var sortOrderText: String
    @State private var enabled: Bool
    @State private var startDate: Date?
    @State private var endDate: Date?
    @State private var pickerItem: PhotosPickerItem?
    @State private var uploadingImage = false
    @State private var saving = false
    @State private var titleError: String?
    @State private var errorText: String?

    init(existing: AnnouncementItem?, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
        _title = State(initialValue: existing?.title ?? "")
        _imageUrl = State(initialValue: existing?.imageUrl ?? "")
        _linkUrl = State(initialValue: existing?.linkUrl ?? "")
        _sortOrderText = State(initialValue: String(existing?.sortOrder ?? 0))
        _enabled = State(initialValue: (existing?.enabled ?? 1) != 0)
        _startDate = State(initialValue: AnnouncementDate.parse(existing?.startDate))
        _endDate = State(initialValue: AnnouncementDate.parse(existing?.endDate))
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    if !env.layout.isMobileLayout {
                        formContent(palette: palette)
                            .frame(maxWidth: 520)
                            .frame(maxWidth: .infinity)
                    } else {
                        formContent(palette: palette)
                    }
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 16 : 20)
                .padding(.top, 16)
                .padding(.bottom, 28)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(existing == nil ? "发布公告" : "编辑公告")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await save() }
                    } label: {
                        HStack(spacing: 6) {
                            if saving {
                                ProgressView().controlSize(.small)
                            }
                            Text("保存").fontWeight(.semibold)
                        }
                    }
                    .disabled(saving || uploadingImage)
                }
            }
        }
        .presentationDetents([.large])
        .onChange(of: pickerItem) { _, item in
            guard let item else { return }
            Task { await uploadImage(item) }
        }
    }

    @ViewBuilder
    private func formContent(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            labeledField("标题", palette: palette) {
                VStack(alignment: .leading, spacing: 6) {
                    TextField(
                        "",
                        text: Binding(
                            get: { title },
                            set: { newValue in
                                let clipped = String(newValue.prefix(100))
                                title = clipped
                                if titleError != nil, !clipped.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                    titleError = nil
                                }
                            }
                        ),
                        prompt: Text("如：周末家庭聚餐通知").foregroundStyle(palette.textTertiary)
                    )
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .announcementInputBox(palette, hasError: titleError != nil)

                    if let titleError {
                        Text(titleError)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.danger)
                    }
                }
            }

            labeledField("横幅图片", palette: palette) {
                imageUploader(palette: palette)
            }

            labeledField("跳转链接", palette: palette) {
                TextField(
                    "",
                    text: Binding(
                        get: { linkUrl },
                        set: { newValue in
                            linkUrl = String(newValue.prefix(500))
                        }
                    ),
                    prompt: Text("https://...（可留空）").foregroundStyle(palette.textTertiary)
                )
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.URL)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .announcementInputBox(palette)
            }

            scheduleFields(palette: palette)
            settingsFields(palette: palette)
        }
    }

    private func labeledField<Content: View>(
        _ label: String,
        palette: ThemePalette,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func imageUploader(palette: ThemePalette) -> some View {
        let hasImage = !imageUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        return HStack(alignment: .top, spacing: 12) {
            PhotosPicker(selection: $pickerItem, matching: .images, photoLibrary: .shared()) {
                ZStack {
                    if hasImage {
                        RemoteImage(path: imageUrl, contentMode: .fill, thumbnail: true)
                            .frame(width: 200, height: 88)
                            .clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                    } else {
                        ZStack {
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .strokeBorder(
                                    palette.border,
                                    style: StrokeStyle(lineWidth: 1, dash: [5, 4])
                                )
                            Text("上传图片")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                        }
                        .frame(width: 200, height: 88)
                    }
                    if uploadingImage {
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(Color.black.opacity(0.28))
                            .frame(width: 200, height: 88)
                        ProgressView()
                            .tint(.white)
                    }
                }
                .frame(width: 200, height: 88)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(uploadingImage)
            .accessibilityLabel(hasImage ? "更换横幅图片" : "上传图片")

            VStack(alignment: .leading, spacing: 6) {
                Text("建议使用宽幅图片，展示更完整")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                if uploadingImage {
                    Text("上传中…")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                } else if hasImage {
                    Button("删除") {
                        imageUrl = ""
                        pickerItem = nil
                    }
                    .buttonStyle(.plain)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.danger)
                }
            }
            .padding(.top, 2)
            Spacer(minLength: 0)
        }
    }

    @ViewBuilder
    private func scheduleFields(palette: ThemePalette) -> some View {
        if env.layout.isMobileLayout {
            VStack(alignment: .leading, spacing: 16) {
                AnnouncementDateField(title: "生效开始", placeholder: "留空表示长期有效", date: $startDate)
                AnnouncementDateField(title: "生效结束", placeholder: "留空表示长期有效", date: $endDate)
            }
        } else {
            HStack(alignment: .top, spacing: 12) {
                AnnouncementDateField(title: "生效开始", placeholder: "留空表示长期有效", date: $startDate)
                    .frame(maxWidth: .infinity, alignment: .leading)
                AnnouncementDateField(title: "生效结束", placeholder: "留空表示长期有效", date: $endDate)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    @ViewBuilder
    private func settingsFields(palette: ThemePalette) -> some View {
        if env.layout.isMobileLayout {
            VStack(alignment: .leading, spacing: 16) {
                sortOrderField(palette: palette)
                enabledField(palette: palette)
            }
        } else {
            HStack(alignment: .top, spacing: 12) {
                sortOrderField(palette: palette)
                    .frame(maxWidth: .infinity, alignment: .leading)
                enabledField(palette: palette)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    private func sortOrderField(palette: ThemePalette) -> some View {
        labeledField("排序", palette: palette) {
            TextField(
                "",
                text: Binding(
                    get: { sortOrderText },
                    set: { newValue in
                        let digits = String(newValue.filter { $0.isNumber }.prefix(4))
                        sortOrderText = digits
                    }
                ),
                prompt: Text("0").foregroundStyle(palette.textTertiary)
            )
            .keyboardType(.numberPad)
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .announcementInputBox(palette)
        }
    }

    private func enabledField(palette: ThemePalette) -> some View {
        labeledField("启用", palette: palette) {
            HStack {
                Toggle("", isOn: $enabled)
                    .labelsHidden()
                    .tint(palette.brand)
                Spacer(minLength: 0)
            }
            .announcementInputBox(palette)
        }
    }

    // MARK: - 上传与保存

    @MainActor
    private func uploadImage(_ item: PhotosPickerItem) async {
        uploadingImage = true
        errorText = nil
        defer {
            uploadingImage = false
            pickerItem = nil
        }

        let data: Data?
        do {
            data = try await item.loadTransferable(type: Data.self)
        } catch {
            errorText = "读取图片失败"
            return
        }
        guard let data, UIImage(data: data) != nil else {
            errorText = "读取图片失败"
            return
        }

        let contentType = item.supportedContentTypes.first(where: { $0.conforms(to: .image) })
        let mimeType = contentType?.preferredMIMEType ?? "image/jpeg"
        let fileExtension = contentType?.preferredFilenameExtension ?? "jpg"
        let file = MultipartFile(
            field: "file",
            filename: "announcement-\(UUID().uuidString).\(fileExtension)",
            mimeType: mimeType,
            data: data
        )
        do {
            let response: AnnouncementUploadResponse = try await env.api.upload("/file/upload", files: [file])
            guard let uploaded = response.url?.trimmingCharacters(in: .whitespacesAndNewlines), !uploaded.isEmpty else {
                errorText = "图片上传失败"
                return
            }
            imageUrl = uploaded
        } catch is CancellationError {
            // 编辑器已关闭或任务取消
        } catch {
            errorText = apiMessage(error)
        }
    }

    @MainActor
    private func save() async {
        guard !saving, !uploadingImage else { return }
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedTitle.isEmpty else {
            titleError = "请输入公告标题"
            return
        }
        titleError = nil
        if let startDate, let endDate, endDate < startDate {
            errorText = "生效结束不能早于生效开始"
            return
        }
        errorText = nil
        saving = true
        defer { saving = false }

        let order = min(9999, max(0, Int(sortOrderText) ?? 0))
        let request = AnnouncementRequest(
            title: trimmedTitle,
            imageUrl: optionalText(imageUrl),
            linkUrl: optionalText(linkUrl),
            sortOrder: order,
            enabled: enabled ? 1 : 0,
            startDate: AnnouncementDate.string(startDate),
            endDate: AnnouncementDate.string(endDate)
        )
        do {
            if let existing {
                let _: AnnouncementItem = try await env.api.put("/announcement/\(existing.id)", body: request)
            } else {
                let _: AnnouncementItem = try await env.api.post("/announcement", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func optionalText(_ value: String) -> String? {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }
}

// MARK: - 日期选择字段

private struct AnnouncementDateField: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let placeholder: String
    @Binding var date: Date?

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.textSecondary)

            if date != nil {
                HStack(spacing: 8) {
                    DatePicker(
                        "",
                        selection: Binding(
                            get: { date ?? Date() },
                            set: { date = $0 }
                        ),
                        displayedComponents: .date
                    )
                    .labelsHidden()
                    .datePickerStyle(.compact)
                    .environment(\.locale, Locale(identifier: "zh_CN"))
                    .tint(palette.brand)

                    Button {
                        date = nil
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 15))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("清除\(title)")

                    Spacer(minLength: 0)
                }
                .announcementInputBox(palette)
            } else {
                Button {
                    date = Date()
                } label: {
                    HStack(spacing: 6) {
                        Text(placeholder)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textTertiary)
                        Spacer(minLength: 0)
                        Image(systemName: "calendar")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .announcementInputBox(palette)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(title)：\(placeholder)")
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private extension View {
    func announcementInputBox(_ palette: ThemePalette, hasError: Bool = false) -> some View {
        self
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(
                palette.backgroundSecondary,
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(hasError ? palette.danger : palette.border, lineWidth: 1)
            )
    }
}
