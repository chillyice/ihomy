import SwiftUI
import PhotosUI
import UIKit
import UniformTypeIdentifiers
import ImageIO

// MARK: - 数据模型

/// 系统分享扩展写入 App Group 的一条内容(文字 / 图片 / 文档),原生端按 Web `ShareInbox.vue` 的落点逐项保存。
private struct ShareInboxFile: Identifiable {
    let id = UUID()
    let index: Int
    let kind: String
    let name: String
    let mime: String
    let size: Int64?
    let path: String?
    let thumb: String?
    let localData: Data?

    var isImage: Bool {
        mime.lowercased().hasPrefix("image/")
    }
}

private struct ShareInboxPayload: Identifiable {
    let id = UUID()
    let receivedAt: Double
    let owner: String
    let mode: String
    let text: String
    let subject: String
    let files: [ShareInboxFile]
    let skippedImages: Int
    let skippedDocs: Int
    let local: Bool

    var images: [ShareInboxFile] { files.filter { $0.isImage } }
    var docs: [ShareInboxFile] { files.filter { !$0.isImage } }
    var supportedDocs: [ShareInboxFile] { docs.filter { shareDocTarget($0) != "unsupported" } }
}

/// 照片逐张上传的进度检查点(对应 Web `sessionStorage` 的 `ihomy:photo-progress`)。
struct SharePhotoBatchRecord: Codable {
    var owner: String
    var receivedAt: Double
    // 创建请求发出到拿到确切 ID 之间保留空值，不保存相册名或照片内容。
    var albumId: Int64?
    var strip: Bool
    var batch: String
    var done: Int

    var awaitingAlbum: Bool { albumId == nil }

    // 第一张回执丢失后，切换去定位选项也不能为同一目标生成新的防重编号。
    func batchForAlbum(_ target: Int64) -> String {
        albumId == nil || albumId == target ? batch : shareBatchId()
    }
}

func sharePhotoIsCurrent(_ receivedAt: Double, now: Double = Date().timeIntervalSince1970 * 1000) -> Bool {
    receivedAt > 0 && receivedAt <= now && now - receivedAt < 3_600_000
}

/// 提示仅保留批次及会话标识，不在主界面持有分享正文或缩略图。
struct DailyShareReceipt: Identifiable, Equatable {
    let id: Double
    let scope: String
    let generation: Int

    init?(payload: [String: Any], scope: String, generation: Int,
          now: Double = Date().timeIntervalSince1970 * 1000) {
        guard !scope.isEmpty, IhomyShareStore.belongs(payload, to: scope),
              let stamp = shareDouble(payload["receivedAt"]),
              sharePhotoIsCurrent(stamp, now: now) else { return nil }
        self.id = stamp
        self.scope = scope
        self.generation = generation
    }
}

private enum ShareInboxError: Error {
    case expired
    case format
    case limit
    case scope
    case offline
    case failed
    case tooLarge

    var message: String {
        switch self {
        case .expired:
            return "分享已过期，请重新选择照片。"
        case .format:
            return "去定位支持 48 MB、1600 万像素以内的静态 JPEG、PNG、WebP。请转换或缩小照片后重试。"
        case .limit:
            return "最多选择 10 张照片。"
        case .scope:
            return "账号或家庭已改变，请重新选择。"
        case .offline:
            return "网络已断开，恢复后可继续上传。"
        case .failed:
            return "上传未完成，请检查后继续。"
        case .tooLarge:
            return "这个文件超过 500MB，存不进来"
        }
    }
}

private struct SharePreparedFile: Sendable {
    let index: Int
    let name: String
    let mime: String
    let data: Data
}

// MARK: - 请求体

private struct ShareWishRequest: Encodable {
    let title: String
    let reason: String
    let category: String
}

private struct ShareDiaryRequest: Encodable {
    let content: String
    let mood: String
    let weather: String
    let date: String
    let visibility: String
    let doodle: String?
}

private struct ShareVideoRequest: Encodable {
    let title: String
    let videoUrl: String
    let mediaType: String
}

private struct ShareLibraryRequest: Encodable {
    let title: String
    let fileUrl: String
    let fileFormat: String?
    let fileSize: Int64?
    let visibility: String
}

private struct ShareUploadResponse: Decodable {
    let url: String?
    let fileFormat: String?
    let fileSize: Int64?
}

// MARK: - 分享到家庭

/// 分享收件箱:承接系统分享扩展写入的文字、图片与文件,由用户选择落入愿望 / 日记 / 相册 / 放映厅 / 图书馆 / 家庭文件。
/// 页面结构与落点判定对齐 Web `ShareInbox.vue`,包括照片批次进度、去定位重编码和文档逐个保存。
struct ShareInboxView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase

    @State private var payload: ShareInboxPayload?
    @State private var isVisible = false
    @State private var noticeText: String?
    @State private var noticeStyle: MobileToastStyle = .normal

    // 文案
    @State private var text = ""
    @State private var textTarget = "wish"
    @State private var wishTitle = ""
    @State private var savingText = false

    // 图片
    @State private var albums: [AlbumSummary] = []
    @State private var albumLoadError: String?
    @State private var albumId: Int64?
    @State private var pickedAlbumName: String = ""
    @State private var newAlbumName = ""
    @State private var strip = false
    @State private var savingFiles = false
    @State private var uploaded = 0
    @State private var attempted = false
    @State private var pauseRequested = false
    @State private var photoBatch: SharePhotoBatchRecord?
    @State private var localPicked: [PhotosPickerItem] = []
    @State private var loadingLocalPick = false
    @State private var dropTarget = false

    // 文档
    @State private var savingDocIndex: Int?
    @State private var savingAllDocs = false
    @State private var savedDocs: [Int] = []
    @State private var savingFamilyIndex: Int?
    @State private var savedToFamily: [Int] = []

    private static let photoBatchKey = "ihomy:share:photoBatch.v1"

    private var currentOwner: String {
        guard !env.session.isReview, env.session.isLoggedIn, let user = env.session.user, let id = user.id else { return "" }
        return "\(id):\(user.familyId ?? 0)"
    }

    private var docsBusy: Bool {
        savingAllDocs || savingDocIndex != nil || savingFamilyIndex != nil
    }

    private var anyBusy: Bool {
        savingText || savingFiles || docsBusy
    }

    var body: some View {
        if env.session.isReview {
            Text("演示家庭不使用本机分享收件。")
        } else {
            dailyInbox
        }
    }

    private var dailyInbox: some View {
        let palette = env.theme.palette
        return ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if !env.layout.isMobileLayout, let noticeText {
                    noticeBanner(noticeText, palette: palette)
                        .padding(.bottom, 10)
                }
                if let payload {
                    inboxContent(payload, palette: palette)
                } else {
                    emptyCard(palette)
                }
            }
            .frame(maxWidth: 1100, alignment: .leading)
            .frame(maxWidth: .infinity, alignment: .center)
            .padding(.horizontal, env.layout.isMobileLayout ? 12 : 16)
            .padding(.top, 10)
            .padding(.bottom, 28)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("分享到家庭")
        .navigationBarTitleDisplayMode(.inline)
        .task { if !env.session.isReview { await loadInbox() } }
        .refreshable { await refresh() }
        .onAppear { isVisible = true }
        .onDisappear { isVisible = false }
        .onChange(of: currentOwner) { oldValue, newValue in
            handleOwnerChange(old: oldValue, new: newValue)
        }
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            guard !anyBusy, !loadingLocalPick else { return }
            reloadPendingIfNeeded()
        }
        .onChange(of: localPicked) { _, items in
            guard !items.isEmpty else { return }
            let owner = currentOwner
            Task {
                await pickLocal(count: items.count, owner: owner) { index in
                    try? await items[index].loadTransferable(type: Data.self)
                }
                localPicked = []
            }
        }
        .task(id: noticeText) {
            guard noticeText != nil else { return }
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            noticeText = nil
        }
    }

    // MARK: 空态

    private func emptyCard(_ palette: ThemePalette) -> some View {
        shareCard(palette: palette, padding: 18) {
            VStack(alignment: .leading, spacing: 0) {
                shareSectionLabel("分享到家庭", palette: palette)
                Text("现在没有待保存的内容。在别的应用里点「分享」选 ihomy，就会到这里。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 12)
                PhotosPicker(selection: $localPicked, maxSelectionCount: 10, matching: .images, photoLibrary: .shared()) {
                    VStack(spacing: 8) {
                        if loadingLocalPick {
                            ProgressView().tint(palette.brand).frame(height: 26)
                        } else {
                            Image(systemName: "photo")
                                .font(.system(size: 24))
                                .foregroundStyle(palette.brand)
                                .frame(height: 26)
                                .accessibilityHidden(true)
                        }
                        Text("选择照片，或拖放照片到这里")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textSecondary)
                            .multilineTextAlignment(.center)
                        Text("最多选择 10 张照片。")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 24)
                    .padding(.horizontal, 12)
                    .background(dropTarget ? palette.brand.opacity(0.15) : palette.line, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(palette.brand.opacity(dropTarget ? 1 : 0.52), style: StrokeStyle(lineWidth: 1, dash: [6, 4]))
                    )
                    .contentShape(Rectangle())
                }
                .onDrop(of: [UTType.image], isTargeted: $dropTarget) { providers in
                    let owner = currentOwner
                    guard !providers.isEmpty, !owner.isEmpty, !loadingLocalPick, payload == nil else { return false }
                    Task {
                        await pickLocal(count: providers.count, owner: owner) { index in
                            let provider = providers[index]
                            guard let identifier = provider.registeredTypeIdentifiers.first(where: {
                                UTType($0)?.conforms(to: .image) == true
                            }) else { return nil }
                            return await withCheckedContinuation { continuation in
                                _ = provider.loadDataRepresentation(forTypeIdentifier: identifier) { data, _ in
                                    continuation.resume(returning: data)
                                }
                            }
                        }
                    }
                    return true
                }
                .disabled(loadingLocalPick || currentOwner.isEmpty)
                .opacity((loadingLocalPick || currentOwner.isEmpty) ? 0.55 : 1)
                .padding(.top, 16)
                Button {
                    env.router.goHome()
                } label: {
                    Text("回到首页")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: env.layout.isMobileLayout))
                .padding(.top, 16)
            }
        }
    }

    // MARK: 待保存内容

    @ViewBuilder
    private func inboxContent(_ payload: ShareInboxPayload, palette: ThemePalette) -> some View {
        let images = payload.images
        let docs = payload.docs
        Text(payload.mode == "open" ? "这个文件是用 ihomy 打开的，挑一个地方存起来吧。" : "这些内容是从别的应用分享过来的，挑一个地方存起来吧。")
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.bottom, 12)
        if !text.isEmpty {
            textCard(palette)
                .padding(.bottom, 14)
        }
        if !images.isEmpty {
            photoCard(payload, images: images, palette: palette)
                .padding(.bottom, 14)
        }
        if !docs.isEmpty {
            docsCard(payload, docs: docs, palette: palette)
                .padding(.bottom, 14)
        }
        HStack(spacing: 0) {
            Spacer(minLength: 0)
            Button {
                Task { await discard() }
            } label: {
                Text("不保存了")
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: env.layout.isMobileLayout))
            .disabled(anyBusy)
            .opacity(anyBusy ? 0.5 : 1)
        }
        .padding(.top, 4)
    }

    // MARK: 文字卡片

    private func textCard(_ palette: ThemePalette) -> some View {
        shareCard(palette: palette) {
            VStack(alignment: .leading, spacing: 0) {
                shareSectionLabel("分享的文字", palette: palette)
                TextEditor(text: textBinding)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .scrollContentBackground(.hidden)
                    .frame(minHeight: 118)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 4)
                    .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                    .padding(.top, 10)
                HStack(spacing: 0) {
                    Spacer(minLength: 0)
                    Text("\(text.count) / 20000")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(.top, 4)
                HStack(spacing: 18) {
                    radioButton("存为愿望", selected: textTarget == "wish", palette: palette) {
                        textTarget = "wish"
                    }
                    radioButton("存为日记", selected: textTarget == "diary", palette: palette) {
                        textTarget = "diary"
                    }
                }
                .padding(.top, 12)
                if textTarget == "wish" {
                    TextField("给这个愿望起个名字", text: wishTitleBinding)
                        .textFieldStyle(.plain)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                        .padding(.leading, 12)
                        .padding(.trailing, 60)
                        .padding(.vertical, 10)
                        .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                        .overlay(alignment: .trailing) {
                            Text("\(wishTitle.count)/120")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textTertiary)
                                .padding(.trailing, 12)
                        }
                        .padding(.top, 10)
                }
                HStack(spacing: 10) {
                    Button {
                        Task { await saveText() }
                    } label: {
                        HStack(spacing: 6) {
                            if savingText {
                                ProgressView().controlSize(.small).tint(palette.brandText)
                            }
                            Text("保存")
                        }
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: env.layout.isMobileLayout))
                    .disabled(savingText || savingFiles)
                    .opacity(savingFiles ? 0.55 : 1)
                    Spacer(minLength: 0)
                }
                .padding(.top, 12)
            }
        }
    }

    private var textBinding: Binding<String> {
        Binding(
            get: { text },
            set: { text = String($0.prefix(20000)) }
        )
    }

    private var wishTitleBinding: Binding<String> {
        Binding(
            get: { wishTitle },
            set: { wishTitle = String($0.prefix(120)) }
        )
    }

    private func radioButton(_ title: String, selected: Bool, palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                ZStack {
                    Circle()
                        .strokeBorder(selected ? palette.brand : palette.textTertiary.opacity(0.65), lineWidth: 1.5)
                        .frame(width: 16, height: 16)
                    if selected {
                        Circle()
                            .fill(palette.brand)
                            .frame(width: 8, height: 8)
                    }
                }
                Text(title)
                    .font(.system(size: 13))
                    .foregroundStyle(selected ? palette.brand : palette.text)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func saveText() async {
        guard let draft = payload, !savingText, !savingFiles else { return }
        let content = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !content.isEmpty else {
            showToast("文字是空的", style: .warning)
            return
        }
        savingText = true
        defer { savingText = false }
        do {
            if textTarget == "wish" {
                let title = wishTitle.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !title.isEmpty else {
                    showToast("请填写愿望标题", style: .warning)
                    return
                }
                let request = ShareWishRequest(title: title, reason: String(content.prefix(500)), category: "")
                try await env.api.postVoid("/wish", body: request)
                await finish(.wish, draft: draft)
            } else {
                let request = ShareDiaryRequest(
                    content: content,
                    mood: "",
                    weather: "",
                    date: shareNowText(),
                    visibility: "PRIVATE",
                    doodle: nil
                )
                try await env.api.postVoid("/diary", body: request)
                await finish(.diary, draft: draft)
            }
        } catch {
            showToast("保存没有成功，请稍后再试", style: .error)
        }
    }

    // MARK: 图片卡片

    private func photoCard(_ payload: ShareInboxPayload, images: [ShareInboxFile], palette: ThemePalette) -> some View {
        let wide = env.layout.size.width >= 820 && env.layout.isLandscape
        return shareCard(palette: palette) {
            if wide {
                HStack(alignment: .top, spacing: 28) {
                    VStack(alignment: .leading, spacing: 0) {
                        shareSectionLabel("分享的图片（\(images.count) 张）", palette: palette)
                        shareThumbs(images, palette: palette)
                            .padding(.top, 10)
                        if payload.skippedImages > 0 {
                            hint("有 \(payload.skippedImages) 张图片太大或超出数量上限（单张最多 10MB、一次最多 9 张），没有带过来", palette: palette)
                                .padding(.top, 10)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    photoControls(images, wide: true, palette: palette)
                        .frame(width: 320, alignment: .leading)
                }
            } else {
                VStack(alignment: .leading, spacing: 0) {
                    shareSectionLabel("分享的图片（\(images.count) 张）", palette: palette)
                    shareThumbs(images, palette: palette)
                        .padding(.top, 10)
                    if payload.skippedImages > 0 {
                        hint("有 \(payload.skippedImages) 张图片太大或超出数量上限（单张最多 10MB、一次最多 9 张），没有带过来", palette: palette)
                            .padding(.top, 10)
                    }
                    photoControls(images, wide: false, palette: palette)
                }
            }
        }
    }

    private func shareThumbs(_ images: [ShareInboxFile], palette: ThemePalette) -> some View {
        AlbumFlowLayout(spacing: 10) {
            ForEach(images) { file in
                ShareInboxThumb(file: file, palette: palette)
            }
        }
        .accessibilityElement(children: .contain)
    }

    private var needsAlbumCheck: Bool { albumId == nil && photoBatch?.awaitingAlbum == true }

    private func photoControls(_ images: [ShareInboxFile], wide: Bool, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            albumMenu(palette)
                .padding(.top, wide ? 0 : 12)
            if let albumLoadError {
                HStack(spacing: 6) {
                    Text("相册列表加载失败")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                    Button("重试") {
                        Task { await loadAlbums() }
                    }
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .buttonStyle(.plain)
                }
                .padding(.top, 4)
                .accessibilityLabel("相册列表加载失败，重试")
                .accessibilityValue(albumLoadError)
            }
            if needsAlbumCheck && !savingFiles {
                hint("上次新建相册的结果未确认。请先刷新列表，如已创建，直接选择该相册。", palette: palette)
                HStack(spacing: 12) {
                    Button("刷新相册") { Task { await loadAlbums() } }
                    Button("已核对，继续新建") {
                        guard let draft = payload, sharePayloadValid(draft), needsAlbumCheck else { return }
                        clearPhotoBatch(owner: draft.owner, receivedAt: draft.receivedAt)
                        photoBatch = nil
                    }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .padding(.top, 6)
            }
            TextField("或新建一个相册", text: newAlbumBinding)
                .textFieldStyle(.plain)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .frame(maxWidth: 320, alignment: .leading)
                .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
                .disabled(savingFiles || albumId != nil || needsAlbumCheck)
                .opacity((savingFiles || albumId != nil || needsAlbumCheck) ? 0.6 : 1)
                .padding(.top, 10)
            stripToggle(palette)
                .padding(.top, 10)
            if attempted {
                Text("已保存 \(uploaded) / \(images.count) 张")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.top, 8)
                    .accessibilityLabel("已保存 \(uploaded) 张，共 \(images.count) 张")
            }
            HStack(spacing: 10) {
                Button {
                    Task { await saveImages() }
                } label: {
                    HStack(spacing: 6) {
                        if savingFiles {
                            ProgressView().controlSize(.small).tint(palette.brandText)
                        }
                        Text(saveImagesLabel(images.count))
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: env.layout.isMobileLayout))
                .disabled(savingText || savingFiles || needsAlbumCheck)
                .opacity(savingText ? 0.55 : 1)
                if savingFiles && attempted && uploaded + 1 < images.count {
                    Button(pauseRequested ? "暂停中…" : "暂停") { pauseRequested = true }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .accessibilityHint("当前照片保存后暂停，可在收件有效期内继续。")
                        .disabled(pauseRequested)
                }
                Spacer(minLength: 0)
            }
            .padding(.top, 12)
        }
    }

    private func albumMenu(_ palette: ThemePalette) -> some View {
        let disabled = savingFiles || uploaded > 0
        return IhomyMenu("选择相册") {
            if albums.isEmpty {
                IhomyMenuButton("暂无相册") {}
                    .disabled(true)
            } else {
                ForEach(albums) { album in
                    IhomyMenuButton {
                        albumId = album.id
                        pickedAlbumName = album.name
                    } label: {
                        if albumId == album.id {
                            Label(album.name, systemImage: "checkmark")
                        } else {
                            Text(album.name)
                        }
                    }
                }
            }
        } label: {
            HStack(spacing: 8) {
                Text(albumMenuLabel)
                    .font(.system(size: 13))
                    .foregroundStyle(albumId == nil ? palette.textTertiary : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 4)
                Image(systemName: "chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(maxWidth: 320, alignment: .leading)
            .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .disabled(disabled)
        .opacity(disabled ? 0.6 : 1)
        .accessibilityLabel(albumMenuLabel)
    }

    private var albumMenuLabel: String {
        guard let albumId else { return "保存到哪个相册" }
        if let album = albums.first(where: { $0.id == albumId }) { return album.name }
        if !pickedAlbumName.isEmpty { return pickedAlbumName }
        return "已选相册"
    }

    private var newAlbumBinding: Binding<String> {
        Binding(
            get: { newAlbumName },
            set: { newAlbumName = String($0.prefix(40)) }
        )
    }

    private func stripToggle(_ palette: ThemePalette) -> some View {
        let disabled = savingFiles || uploaded > 0
        return Button {
            strip.toggle()
        } label: {
            HStack(alignment: .top, spacing: 8) {
                ZStack {
                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                        .strokeBorder(strip ? palette.brand : palette.textTertiary.opacity(0.65), lineWidth: 1.5)
                        .frame(width: 16, height: 16)
                    if strip {
                        Image(systemName: "checkmark")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(palette.brand)
                    }
                }
                .padding(.top, 1)
                Text("移除定位等元数据（静态照片将重新编码）")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .multilineTextAlignment(.leading)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.55 : 1)
        .accessibilityValue(strip ? "已勾选" : "未勾选")
    }

    private func saveImagesLabel(_ count: Int) -> String {
        if savingFiles { return "正在上传 \(uploaded)/\(count)" }
        if attempted { return uploaded == count ? "完成保存" : "继续上传剩余 \(max(0, count - uploaded)) 张" }
        return "保存图片"
    }

    private func saveImages() async {
        guard let draft = payload, !savingFiles, !savingText, !savingAllDocs, savingDocIndex == nil, savingFamilyIndex == nil else { return }
        let images = draft.images
        guard !needsAlbumCheck, !images.isEmpty, sharePayloadValid(draft) else { return }
        guard sharePhotoIsCurrent(draft.receivedAt) else {
            showToast("分享已过期，请重新选择照片。", style: .warning)
            return
        }
        let generation = env.session.sessionGeneration
        guard images.count <= 10 else {
            showToast("最多选择 10 张照片。", style: .warning)
            return
        }
        savingFiles = true
        pauseRequested = false
        defer { savingFiles = false; pauseRequested = false }
        do {
            var targetId = albumId
            if targetId == nil {
                let name = newAlbumName.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !name.isEmpty else {
                    showToast("请选择相册，或填一个新相册名称", style: .warning)
                    return
                }
                let pending = SharePhotoBatchRecord(owner: draft.owner, receivedAt: draft.receivedAt,
                                                    albumId: nil, strip: strip, batch: shareBatchId(), done: 0)
                photoBatch = pending
                savePhotoBatch(pending)
                let created: AlbumEntity = try await env.api.post("/album", body: AlbumRequest(name: name, type: "public"))
                guard generation == env.session.sessionGeneration, sharePayloadValid(draft) else { return }
                guard created.id > 0 else { throw ShareInboxError.failed }
                targetId = created.id
                albumId = created.id
                pickedAlbumName = name
                newAlbumName = name
            }
            guard generation == env.session.sessionGeneration else { throw ShareInboxError.scope }
            guard let target = targetId else { throw ShareInboxError.failed }
            guard sharePayloadValid(draft) else { return }
            if photoBatch == nil || photoBatch?.albumId != target || photoBatch?.strip != strip {
                let record = SharePhotoBatchRecord(
                    owner: draft.owner,
                    receivedAt: draft.receivedAt,
                    albumId: target,
                    strip: strip,
                    batch: photoBatch?.batchForAlbum(target) ?? shareBatchId(),
                    done: 0
                )
                photoBatch = record
                savePhotoBatch(record)
            }
            guard var batch = photoBatch else { throw ShareInboxError.failed }
            // 本地检查点可能来自被外部改写的旧记录,先夹到当前照片数量内,避免无效区间崩溃。
            batch.done = min(max(0, batch.done), images.count)
            photoBatch = batch
            attempted = true
            for i in batch.done..<images.count {
                guard !Task.isCancelled, generation == env.session.sessionGeneration else { throw ShareInboxError.scope }
                guard sharePayloadValid(draft) else { throw ShareInboxError.scope }
                guard sharePhotoIsCurrent(draft.receivedAt) else { throw ShareInboxError.expired }
                let original = try await readShareFile(images[i], position: i)
                var prepared = original
                if batch.strip {
                    prepared = try await SharePhotoStripper.strip(original)
                }
                guard sharePayloadValid(draft) else { throw ShareInboxError.scope }
                guard !Task.isCancelled, generation == env.session.sessionGeneration else { throw ShareInboxError.scope }
                guard sharePhotoIsCurrent(draft.receivedAt) else { throw ShareInboxError.expired }
                let uploadFile = MultipartFile(
                    field: "files",
                    filename: prepared.name,
                    mimeType: prepared.mime,
                    data: prepared.data
                )
                try await env.api.uploadVoid(
                    "/album/\(target)/photos",
                    fields: ["shareId": "\(batch.batch)-\(i)"],
                    files: [uploadFile]
                )
                guard sharePayloadValid(draft) else { throw ShareInboxError.scope }
                guard generation == env.session.sessionGeneration else { throw ShareInboxError.scope }
                batch.done = i + 1
                photoBatch = batch
                savePhotoBatch(batch)
                uploaded = batch.done
                if pauseRequested && batch.done < images.count {
                    showToast("已暂停，请在收到分享后一小时内继续。", style: .success)
                    return
                }
            }
            if sharePayloadValid(draft) {
                await finish(.albumDetail(target), draft: draft)
            }
        } catch let error as ShareInboxError {
            if sharePayloadValid(draft) {
                showToast(error.message, style: .error)
            }
        } catch {
            if sharePayloadValid(draft) {
                showToast(photoErrorMessage(error), style: .error)
            }
        }
    }

    // MARK: 文档卡片

    private func docsCard(_ payload: ShareInboxPayload, docs: [ShareInboxFile], palette: ThemePalette) -> some View {
        let supported = docs.filter { shareDocTarget($0) != "unsupported" }
        return shareCard(palette: palette) {
            VStack(alignment: .leading, spacing: 0) {
                shareSectionLabel("分享的文件（\(docs.count) 个）", palette: palette)
                VStack(spacing: 0) {
                    ForEach(docs) { doc in
                        docRow(doc, isLast: doc.id == docs.last?.id, palette: palette)
                    }
                }
                .padding(.top, 10)
                if payload.skippedDocs > 0 {
                    hint("有 \(payload.skippedDocs) 个文件超过 500MB，没有带过来", palette: palette)
                        .padding(.top, 8)
                }
                if supported.count > 1 {
                    let disabled = savingText || savingFiles || docsBusy
                    HStack(spacing: 10) {
                        Button {
                            Task { await saveAllDocs() }
                        } label: {
                            HStack(spacing: 6) {
                                if savingAllDocs {
                                    ProgressView().controlSize(.small).tint(palette.brandText)
                                }
                                Text(savingAllDocs ? "正在保存…" : "全部保存")
                            }
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: env.layout.isMobileLayout))
                        .disabled(disabled)
                        .opacity(disabled ? 0.55 : 1)
                        Spacer(minLength: 0)
                    }
                    .padding(.top, 12)
                }
            }
        }
    }

    private func docRow(_ doc: ShareInboxFile, isLast: Bool, palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(doc.name)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.middle)
                Text(shareHumanSize(doc.size))
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: 6) {
                docPrimaryAction(doc, palette: palette)
                docFamilyAction(doc, palette: palette)
            }
            .fixedSize(horizontal: true, vertical: false)
        }
        .padding(.vertical, 8)
        .overlay(alignment: .bottom) {
            if !isLast {
                Rectangle()
                    .fill(palette.border)
                    .frame(height: 1)
            }
        }
    }

    @ViewBuilder
    private func docPrimaryAction(_ doc: ShareInboxFile, palette: ThemePalette) -> some View {
        let target = shareDocTarget(doc)
        if target == "unsupported" {
            Text("这个类型还存不进家庭")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: true, vertical: false)
        } else if savedDocs.contains(doc.index) {
            Text(target == "video" ? "已存到放映厅" : "已存到图书馆")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: true, vertical: false)
        } else {
            let disabled = savingText || savingFiles || docsBusy
            Button {
                Task { await saveDoc(doc) }
            } label: {
                HStack(spacing: 4) {
                    if savingDocIndex == doc.index {
                        ProgressView().controlSize(.mini)
                    }
                    Text(target == "video" ? "存到放映厅" : "存到图书馆")
                }
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            .disabled(disabled)
            .opacity(disabled ? 0.5 : 1)
        }
    }

    @ViewBuilder
    private func docFamilyAction(_ doc: ShareInboxFile, palette: ThemePalette) -> some View {
        if savedToFamily.contains(doc.index) {
            Text("已存到家庭文件")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: true, vertical: false)
        } else {
            let disabled = savingText || savingFiles || docsBusy
            Button {
                Task { await saveDocToFamily(doc) }
            } label: {
                HStack(spacing: 4) {
                    if savingFamilyIndex == doc.index {
                        ProgressView().controlSize(.mini)
                    }
                    Text("存到文件")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(disabled ? palette.textTertiary : palette.brand)
                }
                .padding(.vertical, 6)
                .padding(.horizontal, 4)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(disabled)
        }
    }

    private func saveDoc(_ doc: ShareInboxFile) async {
        guard let draft = payload, !savingText, !savingFiles, !savingAllDocs, savingDocIndex == nil, savingFamilyIndex == nil else { return }
        let target = shareDocTarget(doc)
        guard target != "unsupported", !savedDocs.contains(doc.index) else { return }
        savingDocIndex = doc.index
        let ok = await saveOneDoc(doc, target: target, draft: draft)
        savingDocIndex = nil
        guard ok, sharePayloadValid(draft) else { return }
        if draft.supportedDocs.allSatisfy({ savedDocs.contains($0.index) }) {
            await finish(target == "video" ? .cinema : .library, draft: draft)
        }
    }

    private func saveAllDocs() async {
        guard let draft = payload, !savingText, !savingFiles, !savingAllDocs, savingDocIndex == nil, savingFamilyIndex == nil else { return }
        savingAllDocs = true
        var lastTarget: String?
        for doc in draft.supportedDocs {
            guard sharePayloadValid(draft) else { break }
            if savedDocs.contains(doc.index) { continue }
            let target = shareDocTarget(doc)
            guard target != "unsupported" else { continue }
            savingDocIndex = doc.index
            let ok = await saveOneDoc(doc, target: target, draft: draft)
            if ok { lastTarget = target }
        }
        savingDocIndex = nil
        savingAllDocs = false
        guard let lastTarget, sharePayloadValid(draft) else { return }
        if draft.supportedDocs.allSatisfy({ savedDocs.contains($0.index) }) {
            await finish(lastTarget == "video" ? .cinema : .library, draft: draft)
        }
    }

    private func saveOneDoc(_ doc: ShareInboxFile, target: String, draft: ShareInboxPayload) async -> Bool {
        do {
            guard sharePayloadValid(draft) else { throw ShareInboxError.scope }
            let original = try await readShareFile(doc, position: doc.index)
            guard sharePayloadValid(draft) else { throw ShareInboxError.scope }
            let file = MultipartFile(
                field: "file",
                filename: original.name,
                mimeType: original.mime,
                data: original.data
            )
            if target == "video" {
                let uploaded: ShareUploadResponse = try await env.api.upload("/video/upload", files: [file])
                guard let url = uploaded.url, !url.isEmpty else { throw ShareInboxError.failed }
                let request = ShareVideoRequest(title: shareDocTitle(doc.name), videoUrl: url, mediaType: "movie")
                try await env.api.postVoid("/video", body: request)
            } else {
                let uploaded: ShareUploadResponse = try await env.api.upload("/library/upload", files: [file])
                guard let url = uploaded.url, !url.isEmpty else { throw ShareInboxError.failed }
                let request = ShareLibraryRequest(
                    title: shareDocTitle(doc.name),
                    fileUrl: url,
                    fileFormat: uploaded.fileFormat,
                    fileSize: uploaded.fileSize,
                    visibility: "FAMILY"
                )
                try await env.api.postVoid("/library", body: request)
            }
            guard sharePayloadValid(draft) else { return false }
            if !savedDocs.contains(doc.index) { savedDocs.append(doc.index) }
            showToast(target == "video" ? "已存到放映厅" : "已存到图书馆", style: .success)
            return true
        } catch {
            guard sharePayloadValid(draft) else { return false }
            if shareIsTooLarge(error) {
                showToast("这个文件超过 500MB，存不进来", style: .error)
            } else {
                showToast("保存没有成功，请稍后再试", style: .error)
            }
            return false
        }
    }

    private func saveDocToFamily(_ doc: ShareInboxFile) async {
        guard let draft = payload, !savingText, !savingFiles, !savingAllDocs, savingDocIndex == nil, savingFamilyIndex == nil, !savedToFamily.contains(doc.index) else { return }
        savingFamilyIndex = doc.index
        defer { savingFamilyIndex = nil }
        do {
            guard sharePayloadValid(draft) else { return }
            let original = try await readShareFile(doc, position: doc.index)
            guard sharePayloadValid(draft) else { return }
            let file = MultipartFile(
                field: "file",
                filename: original.name,
                mimeType: original.mime,
                data: original.data
            )
            try await env.api.uploadVoid("/file/family/upload", files: [file])
            guard sharePayloadValid(draft) else { return }
            if !savedToFamily.contains(doc.index) { savedToFamily.append(doc.index) }
            showToast("已存到家庭文件", style: .success)
        } catch {
            guard sharePayloadValid(draft) else { return }
            if shareIsTooLarge(error) {
                showToast("这个文件超过 500MB，存不进来", style: .error)
            } else {
                showToast("保存没有成功，请稍后再试", style: .error)
            }
        }
    }

    // MARK: 收尾

    private func finish(_ route: NativeRoute, draft: ShareInboxPayload) async {
        guard let current = payload, current.id == draft.id else { return }
        guard !currentOwner.isEmpty, currentOwner == draft.owner else { return }
        clearPhotoBatch(owner: draft.owner, receivedAt: draft.receivedAt)
        if !draft.local {
            if let disk = IhomyShareStore.read(), let diskTime = shareDouble(disk["receivedAt"]), diskTime != draft.receivedAt {
                return
            }
            IhomyShareStore.clear()
        }
        guard payload?.id == draft.id, currentOwner == draft.owner else { return }
        payload = nil
        resetDraftState()
        showToast("已保存", style: .success)
        env.router.open(route)
    }

    private func discard() async {
        guard let current = payload, !anyBusy else { return }
        clearPhotoBatch(owner: current.owner, receivedAt: current.receivedAt)
        if !current.local {
            if let disk = IhomyShareStore.read(), let diskTime = shareDouble(disk["receivedAt"]), diskTime != current.receivedAt {
                return
            }
            IhomyShareStore.clear()
        }
        guard payload?.id == current.id else { return }
        payload = nil
        resetDraftState()
        env.router.goHome()
    }

    // MARK: 加载与状态切换

    private func loadInbox() async {
        guard !currentOwner.isEmpty else { return }
        if payload == nil || payload?.local != true {
            if let raw = IhomyShareStore.read(), let next = shareMakePayload(raw, owner: currentOwner) {
                applyPayload(next)
            }
        }
        await loadAlbums()
    }

    private func refresh() async {
        guard !currentOwner.isEmpty, !anyBusy, !loadingLocalPick else { return }
        if payload?.local != true {
            reloadPendingIfNeeded()
        }
        await loadAlbums()
    }

    private func reloadPendingIfNeeded() {
        guard payload?.local != true, !currentOwner.isEmpty else { return }
        guard let raw = IhomyShareStore.read(), let next = shareMakePayload(raw, owner: currentOwner) else { return }
        if let current = payload, current.receivedAt == next.receivedAt, current.owner == next.owner {
            return
        }
        applyPayload(next)
    }

    private func applyPayload(_ next: ShareInboxPayload) {
        payload = next
        albumId = nil
        pickedAlbumName = ""
        newAlbumName = ""
        let batch = loadPhotoBatch(owner: next.owner, receivedAt: next.receivedAt)
        photoBatch = batch
        attempted = batch?.albumId != nil
        strip = batch?.strip ?? false
        if let batch {
            albumId = batch.albumId
            uploaded = batch.done
        } else {
            uploaded = 0
        }
        text = next.text
        wishTitle = shareDefaultWishTitle(next.text)
        textTarget = next.text.count > 500 ? "diary" : "wish"
        savedDocs = []
        savedToFamily = []
        savingDocIndex = nil
        savingFamilyIndex = nil
        savingAllDocs = false
    }

    private func resetDraftState() {
        text = ""
        textTarget = "wish"
        wishTitle = ""
        savingText = false
        savingFiles = false
        uploaded = 0
        attempted = false
        photoBatch = nil
        albumId = nil
        pickedAlbumName = ""
        newAlbumName = ""
        strip = false
        savingDocIndex = nil
        savingAllDocs = false
        savedDocs = []
        savingFamilyIndex = nil
        savedToFamily = []
        loadingLocalPick = false
        localPicked = []
    }

    private func handleOwnerChange(old: String, new: String) {
        if old == new { return }
        if old.isEmpty && !new.isEmpty {
            Task { await loadInbox() }
            return
        }
        // 退出登录或切换账号 / 家庭:清掉旧账号的待保存内容与照片进度,回到首页,防止内容落到新家庭。
        let current = payload
        if let current {
            clearPhotoBatch(owner: current.owner, receivedAt: current.receivedAt)
            if !current.local {
                IhomyShareStore.clear()
            }
        } else {
            clearStoredPhotoBatch()
        }
        payload = nil
        albums = []
        albumLoadError = nil
        resetDraftState()
        noticeText = nil
        env.router.goHome()
    }

    private func loadAlbums() async {
        guard !currentOwner.isEmpty else {
            albums = []
            return
        }
        let owner = currentOwner
        albumLoadError = nil
        do {
            let list: [AlbumSummary] = try await env.api.get("/album/list")
            guard currentOwner == owner else { return }
            albums = list
        } catch is CancellationError {
        } catch {
            guard currentOwner == owner else { return }
            albumLoadError = apiMessage(error)
        }
    }

    private func pickLocal(count: Int, owner: String, load: (Int) async -> Data?) async {
        guard payload == nil, !loadingLocalPick, !savingFiles, !savingText, !owner.isEmpty, currentOwner == owner else { return }
        guard count > 0 else { return }
        guard count <= 10 else {
            showToast("最多选择 10 张照片。", style: .warning)
            return
        }
        loadingLocalPick = true
        defer { loadingLocalPick = false }
        var files: [ShareInboxFile] = []
        for offset in 0..<count {
            let bytes = await load(offset)
            guard !Task.isCancelled, currentOwner == owner, payload == nil else { return }
            guard let data = bytes, !data.isEmpty,
                  let source = CGImageSourceCreateWithData(data as CFData, nil), CGImageSourceGetCount(source) > 0,
                  let identifier = CGImageSourceGetType(source),
                  let type = UTType(identifier as String), type.conforms(to: .image) else {
                showToast("读取图片失败", style: .error)
                return
            }
            // 按实际编码识别照片，避免系统转换后的 JPEG 仍带原 HEIC 类型。
            let mime = (type.preferredMIMEType ?? "image/jpeg").lowercased()
            let ext = type.preferredFilenameExtension ?? "jpg"
            files.append(
                ShareInboxFile(
                    index: offset,
                    kind: "image",
                    name: "photo-\(offset + 1).\(ext)",
                    mime: mime,
                    size: Int64(data.count),
                    path: nil,
                    thumb: nil,
                    localData: data
                )
            )
        }
        guard isVisible, payload == nil, currentOwner == owner else { return }
        let now = Date().timeIntervalSince1970 * 1000
        let next = ShareInboxPayload(
            receivedAt: now,
            owner: currentOwner,
            mode: "share",
            text: "",
            subject: "",
            files: files,
            skippedImages: 0,
            skippedDocs: 0,
            local: true
        )
        applyPayload(next)
        if albums.isEmpty, albumLoadError == nil {
            await loadAlbums()
        }
    }

    // MARK: 文件读取与上传辅助

    private func sharePayloadValid(_ draft: ShareInboxPayload) -> Bool {
        guard isVisible else { return false }
        guard let current = payload, current.id == draft.id else { return false }
        return !currentOwner.isEmpty && currentOwner == draft.owner
    }

    private func readShareFile(_ file: ShareInboxFile, position: Int) async throws -> SharePreparedFile {
        let mime = shareUploadMime(file.mime, filename: file.name)
        if let data = file.localData {
            guard !data.isEmpty else { throw ShareInboxError.failed }
            return SharePreparedFile(index: position, name: file.name, mime: mime, data: data)
        }
        guard let path = file.path, !path.isEmpty else { throw ShareInboxError.failed }
        do {
            let data = try await Task.detached(priority: .userInitiated) {
                try Data(contentsOf: URL(fileURLWithPath: path), options: [.mappedIfSafe])
            }.value
            guard !data.isEmpty else { throw ShareInboxError.failed }
            return SharePreparedFile(index: position, name: file.name, mime: mime, data: data)
        } catch let error as ShareInboxError {
            throw error
        } catch {
            throw ShareInboxError.failed
        }
    }

    private func showToast(_ message: String, style: MobileToastStyle) {
        if env.layout.isMobileLayout {
            env.showMobileToast(message, style: style)
        } else {
            noticeStyle = style
            noticeText = message
        }
    }

    private func noticeBanner(_ message: String, palette: ThemePalette) -> some View {
        let tint: Color = {
            switch noticeStyle {
            case .success: return palette.green
            case .warning: return palette.warning
            case .error: return palette.danger
            case .normal: return palette.textSecondary
            }
        }()
        let icon: String = {
            switch noticeStyle {
            case .success: return "checkmark.circle.fill"
            case .warning: return "exclamationmark.triangle.fill"
            case .error: return "xmark.octagon.fill"
            case .normal: return "info.circle.fill"
            }
        }()
        return HStack(spacing: 8) {
            Image(systemName: icon)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(tint)
            Text(message)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(tint)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(tint.opacity(0.10), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(tint.opacity(0.25), lineWidth: 1)
        )
    }

    // MARK: 卡片与文字样式

    private func shareCard<Content: View>(
        palette: ThemePalette,
        padding: CGFloat = 16,
        @ViewBuilder content: () -> Content
    ) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 14 : 20, style: .continuous)
        return content()
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                if palette.isWarm {
                    WarmPaperSurfaceBackground(palette: palette)
                } else {
                    shape.fill(palette.card)
                }
            }
            .clipShape(shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
            .shadow(
                color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.06),
                radius: palette.isWarm ? 16 : 12,
                x: 0,
                y: palette.isWarm ? 8 : 4
            )
    }

    private func shareSectionLabel(_ title: String, palette: ThemePalette) -> some View {
        HStack(spacing: 0) {
            Rectangle()
                .fill(palette.brand)
                .frame(width: 3, height: 16)
            Text(title)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .padding(.leading, 8)
        }
    }

    private func hint(_ message: String, palette: ThemePalette) -> some View {
        Text(message)
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
    }

    // MARK: 照片批次进度(本地 UserDefaults 保存,不写文件名 / 路径 / 照片内容)

    private func loadPhotoBatch(owner: String, receivedAt: Double) -> SharePhotoBatchRecord? {
        guard let data = UserDefaults.standard.data(forKey: Self.photoBatchKey),
              let record = try? JSONDecoder().decode(SharePhotoBatchRecord.self, from: data) else { return nil }
        let now = Date().timeIntervalSince1970 * 1000
        guard record.owner == owner,
              abs(record.receivedAt - receivedAt) < 1,
              sharePhotoIsCurrent(record.receivedAt, now: now) else { return nil }
        return record
    }

    private func savePhotoBatch(_ record: SharePhotoBatchRecord) {
        guard let data = try? JSONEncoder().encode(record) else { return }
        UserDefaults.standard.set(data, forKey: Self.photoBatchKey)
    }

    private func clearPhotoBatch(owner: String, receivedAt: Double) {
        guard let data = UserDefaults.standard.data(forKey: Self.photoBatchKey),
              let record = try? JSONDecoder().decode(SharePhotoBatchRecord.self, from: data),
              record.owner == owner,
              abs(record.receivedAt - receivedAt) < 1 else { return }
        UserDefaults.standard.removeObject(forKey: Self.photoBatchKey)
    }

    private func clearStoredPhotoBatch() {
        UserDefaults.standard.removeObject(forKey: Self.photoBatchKey)
    }

    private func photoErrorMessage(_ error: Error) -> String {
        if let share = error as? ShareInboxError { return share.message }
        if let api = error as? APIError, case .transport(let message) = api,
           message.range(of: "offline|internet|network|未连接|网络", options: [.regularExpression, .caseInsensitive]) != nil {
            return ShareInboxError.offline.message
        }
        return ShareInboxError.failed.message
    }

    private func shareIsTooLarge(_ error: Error) -> Bool {
        if case APIError.http(let status, let message) = error {
            if status == 413 { return true }
            if let message, shareMatchesTooLarge(message) { return true }
        }
        return shareMatchesTooLarge(apiMessage(error))
    }

    private func shareMatchesTooLarge(_ text: String) -> Bool {
        let lower = text.lowercased()
        if lower.contains("too_large") || lower.contains("too large") || lower.contains("500mb") || lower.contains("500 mb") {
            return true
        }
        return text.contains("超过") || text.contains("大小上限") || text.contains("文件过大") || text.contains("过大")
    }
}

// MARK: - 解析与纯函数

private func shareDouble(_ value: Any?) -> Double? {
    if let number = value as? NSNumber { return number.doubleValue }
    if let double = value as? Double { return double }
    if let string = value as? String { return Double(string) }
    return nil
}

private func shareInt(_ value: Any?) -> Int? {
    if let number = value as? NSNumber { return number.intValue }
    if let int = value as? Int { return int }
    if let string = value as? String { return Int(string) }
    return nil
}

private func shareInt64(_ value: Any?) -> Int64? {
    if let number = value as? NSNumber { return number.int64Value }
    if let int = value as? Int64 { return int }
    if let string = value as? String { return Int64(string) }
    return nil
}

private func shareMakePayload(_ raw: [String: Any], owner: String) -> ShareInboxPayload? {
    guard let received = shareDouble(raw["receivedAt"]), received > 0 else { return nil }
    let text = raw["text"] as? String ?? ""
    let subject = raw["subject"] as? String ?? ""
    let mode = raw["mode"] as? String ?? "share"
    var files: [ShareInboxFile] = []
    for (offset, item) in (raw["files"] as? [[String: Any]] ?? []).enumerated() {
        let index = shareInt(item["index"]) ?? offset
        let rawName = (item["name"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let name = rawName.isEmpty ? "share-\(index)" : rawName
        files.append(
            ShareInboxFile(
                index: index,
                kind: item["kind"] as? String ?? "",
                name: name,
                mime: item["mime"] as? String ?? "",
                size: shareInt64(item["size"]),
                path: item["path"] as? String,
                thumb: item["thumb"] as? String,
                localData: nil
            )
        )
    }
    guard !text.isEmpty || !files.isEmpty else { return nil }
    return ShareInboxPayload(
        receivedAt: received,
        owner: owner,
        mode: mode,
        text: text,
        subject: subject,
        files: files,
        skippedImages: max(0, shareInt(raw["skippedImages"]) ?? 0),
        skippedDocs: max(0, shareInt(raw["skippedDocs"]) ?? 0),
        local: false
    )
}

private func shareDefaultWishTitle(_ raw: String) -> String {
    let firstLine = raw.components(separatedBy: "\n").first ?? ""
    let trimmed = firstLine.trimmingCharacters(in: .whitespacesAndNewlines)
    return String(trimmed.prefix(60))
}

private func shareNowText() -> String {
    let formatter = DateFormatter()
    formatter.locale = Locale(identifier: "en_US_POSIX")
    formatter.calendar = Calendar(identifier: .gregorian)
    formatter.dateFormat = "yyyy-MM-dd HH:mm"
    return formatter.string(from: Date())
}

private func shareBatchId() -> String {
    UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
}

private func shareDocTarget(_ file: ShareInboxFile) -> String {
    let mime = file.mime.lowercased()
    let name = file.name.lowercased()
    if mime.hasPrefix("video/") { return "video" }
    if mime == "application/pdf"
        || mime == "application/epub+zip"
        || mime == "text/plain"
        || mime == "application/x-mobipocket-ebook"
        || mime == "application/vnd.amazon.ebook"
        || name.range(of: "\\.(pdf|epub|txt|mobi)$", options: .regularExpression) != nil {
        return "library"
    }
    return "unsupported"
}

private func shareHumanSize(_ size: Int64?) -> String {
    guard let size, size >= 0 else { return "—" }
    let value = Double(size)
    if value < 1024 { return "\(size) B" }
    let units = ["KB", "MB", "GB"]
    var scaled = value / 1024
    var index = 0
    while scaled >= 1024, index < units.count - 1 {
        scaled /= 1024
        index += 1
    }
    let formatted = scaled >= 10
        ? String(format: "%.0f", scaled)
        : String(format: "%.1f", scaled)
    return "\(formatted) \(units[index])"
}

private func shareDocTitle(_ name: String) -> String {
    var base = name.trimmingCharacters(in: .whitespacesAndNewlines)
    if let range = base.range(of: "\\.[^.]+$", options: .regularExpression) {
        base.removeSubrange(range)
    }
    base = base.trimmingCharacters(in: .whitespacesAndNewlines)
    let clipped = String(base.prefix(120))
    return clipped.isEmpty ? "分享的文件" : clipped
}

private func shareUploadMime(_ mime: String, filename: String) -> String {
    let normalized = mime.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    if !normalized.isEmpty, normalized != "application/octet-stream" {
        if normalized == "image/jpg" { return "image/jpeg" }
        return normalized
    }
    let ext = (filename as NSString).pathExtension.lowercased()
    switch ext {
    case "jpg", "jpeg": return "image/jpeg"
    case "png": return "image/png"
    case "webp": return "image/webp"
    case "heic": return "image/heic"
    case "heif": return "image/heif"
    case "gif": return "image/gif"
    case "pdf": return "application/pdf"
    case "epub": return "application/epub+zip"
    case "txt": return "text/plain"
    case "mobi": return "application/x-mobipocket-ebook"
    case "mp4", "m4v": return "video/mp4"
    case "mov": return "video/quicktime"
    default: return "application/octet-stream"
    }
}

// MARK: - 缩略图

private struct ShareInboxThumb: View {
    let file: ShareInboxFile
    let palette: ThemePalette
    @State private var image: UIImage?

    var body: some View {
        ZStack {
            palette.backgroundSecondary
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
            } else {
                Text(file.name)
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
                    .lineLimit(4)
                    .padding(6)
            }
        }
        .frame(width: 96, height: 96)
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .accessibilityLabel(file.name)
        .task(id: file.id) {
            let loaded = await Task.detached(priority: .utility) {
                ShareInboxThumb.loadImage(file)
            }.value
            guard !Task.isCancelled else { return }
            image = loaded
        }
    }

    private static func loadImage(_ file: ShareInboxFile) -> UIImage? {
        if let thumb = file.thumb, thumb.hasPrefix("data:"),
           let comma = thumb.firstIndex(of: ",") {
            let encoded = String(thumb[thumb.index(after: comma)...])
            if let data = Data(base64Encoded: encoded), let image = UIImage(data: data) {
                return image
            }
        }
        if let data = file.localData {
            return downsample(data)
        }
        if let path = file.path, !path.isEmpty {
            let url = URL(fileURLWithPath: path)
            guard FileManager.default.fileExists(atPath: path),
                  let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
            return thumbnail(source)
        }
        return nil
    }

    private static func downsample(_ data: Data) -> UIImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        return thumbnail(source)
    }

    private static func thumbnail(_ source: CGImageSource) -> UIImage? {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 240
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

// MARK: - 去定位重编码

/// 对应 Web `withoutLocation`:只解码像素并写回新图,不复制 EXIF / XMP / 定位 / 原文件名。
/// 原生补充支持 HEIC / HEIF(iPhone 相册常见)转 JPEG;WebP 无法编码时退为 PNG,避免保存失败。
private enum SharePhotoStripper {
    static func strip(_ file: SharePreparedFile) async throws -> SharePreparedFile {
        try await Task.detached(priority: .userInitiated) {
            try stripSync(file)
        }.value
    }

    private static func stripSync(_ file: SharePreparedFile) throws -> SharePreparedFile {
        let mime = normalizedMime(file.mime, filename: file.name)
        guard ["image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"].contains(mime) else {
            throw ShareInboxError.format
        }
        guard file.data.count <= 48 * 1024 * 1024 else { throw ShareInboxError.format }
        guard let source = CGImageSourceCreateWithData(file.data as CFData, nil) else { throw ShareInboxError.format }
        if CGImageSourceGetCount(source) > 1 { throw ShareInboxError.format }
        if mime == "image/png" || mime == "image/webp" {
            if hasAnimationChunks(file.data, mime: mime) { throw ShareInboxError.format }
        }
        guard let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any] else {
            throw ShareInboxError.format
        }
        let width = (properties[kCGImagePropertyPixelWidth] as? NSNumber)?.doubleValue ?? 0
        let height = (properties[kCGImagePropertyPixelHeight] as? NSNumber)?.doubleValue ?? 0
        guard width > 0, height > 0, width * height <= 16_000_000 else { throw ShareInboxError.format }
        let maxSide = Int(max(width, height).rounded(.up))
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxSide
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            throw ShareInboxError.format
        }
        let outMime: String
        let outData: Data
        if mime == "image/jpeg" || mime == "image/heic" || mime == "image/heif" {
            guard let data = encode(image, type: UTType.jpeg.identifier, quality: 0.94) else { throw ShareInboxError.format }
            outMime = "image/jpeg"
            outData = data
        } else if mime == "image/png" {
            guard let data = encode(image, type: UTType.png.identifier, quality: nil) else { throw ShareInboxError.format }
            outMime = "image/png"
            outData = data
        } else {
            if let data = encode(image, type: UTType.webP.identifier, quality: 0.94) {
                outMime = "image/webp"
                outData = data
            } else {
                guard let data = encode(image, type: UTType.png.identifier, quality: nil) else { throw ShareInboxError.format }
                outMime = "image/png"
                outData = data
            }
        }
        let ext: String
        if outMime == "image/png" {
            ext = "png"
        } else if outMime == "image/webp" {
            ext = "webp"
        } else {
            ext = "jpeg"
        }
        return SharePreparedFile(
            index: file.index,
            name: "ihomy-\(file.index + 1).\(ext)",
            mime: outMime,
            data: outData
        )
    }

    private static func normalizedMime(_ mime: String, filename: String) -> String {
        var value = mime.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if value == "image/jpg" { value = "image/jpeg" }
        if value.isEmpty || value == "application/octet-stream" {
            switch (filename as NSString).pathExtension.lowercased() {
            case "jpg", "jpeg": value = "image/jpeg"
            case "png": value = "image/png"
            case "webp": value = "image/webp"
            case "heic": value = "image/heic"
            case "heif": value = "image/heif"
            default: break
            }
        }
        return value
    }

    private static func encode(_ image: CGImage, type: String, quality: Double?) -> Data? {
        let data = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(data, type as CFString, 1, nil) else { return nil }
        var properties: [CFString: Any] = [:]
        if let quality {
            properties[kCGImageDestinationLossyCompressionQuality] = quality
        }
        CGImageDestinationAddImage(destination, image, properties as CFDictionary)
        guard CGImageDestinationFinalize(destination) else { return nil }
        return data as Data
    }

    private static func hasAnimationChunks(_ data: Data, mime: String) -> Bool {
        data.withUnsafeBytes { (raw: UnsafeRawBufferPointer) -> Bool in
            let bytes = raw.bindMemory(to: UInt8.self)
            let count = bytes.count
            if mime == "image/png" {
                guard count >= 8 else { return false }
                var offset = 8
                while offset + 12 <= count {
                    let length = (UInt32(bytes[offset]) << 24)
                        | (UInt32(bytes[offset + 1]) << 16)
                        | (UInt32(bytes[offset + 2]) << 8)
                        | UInt32(bytes[offset + 3])
                    if bytes[offset + 4] == 0x61, bytes[offset + 5] == 0x63,
                       bytes[offset + 6] == 0x54, bytes[offset + 7] == 0x4C {
                        return true
                    }
                    let advance = Int(length) + 12
                    guard advance > 0, offset + advance > offset else { return false }
                    offset += advance
                }
                return false
            }
            if mime == "image/webp" {
                guard count >= 12 else { return false }
                var offset = 12
                while offset + 8 <= count {
                    let isAnim = bytes[offset] == 0x41 && bytes[offset + 1] == 0x4E
                        && bytes[offset + 2] == 0x49 && bytes[offset + 3] == 0x4D
                    let isAcTL = bytes[offset] == 0x61 && bytes[offset + 1] == 0x63
                        && bytes[offset + 2] == 0x54 && bytes[offset + 3] == 0x4C
                    if isAnim || isAcTL { return true }
                    let size = UInt32(bytes[offset + 4])
                        | (UInt32(bytes[offset + 5]) << 8)
                        | (UInt32(bytes[offset + 6]) << 16)
                        | (UInt32(bytes[offset + 7]) << 24)
                    let advance = 8 + Int(size) + Int(size % 2)
                    guard advance > 0, offset + advance > offset else { return false }
                    offset += advance
                }
                return false
            }
            return false
        }
    }
}
