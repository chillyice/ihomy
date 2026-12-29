import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import UIKit

/// 放映厅视频新建 / 编辑弹窗，对应 Cinema.vue 的编辑表单。
/// 支持海报与视频上传、题材自定义、可见范围与亲友圈家庭、后端校验与受众保存。
struct CinemaEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let editing: CinemaVideo?
    var onSaved: () -> Void = {}

    @State private var title = ""
    @State private var originalTitle = ""
    @State private var mediaType = "movie"
    @State private var genres: [String] = []
    @State private var genreInput = ""
    @State private var region = ""
    @State private var yearText = ""
    @State private var language = ""
    @State private var durationText = ""
    @State private var director = ""
    @State private var actors = ""
    @State private var ratingText = ""
    @State private var intro = ""
    @State private var poster = ""
    @State private var videoUrl = ""
    @State private var sourceDeviceId: Int64?
    @State private var visibility = "FAMILY"
    @State private var audience = CinemaAudienceStore()

    @State private var posterPickerItem: PhotosPickerItem?
    @State private var showVideoImporter = false
    @State private var uploadingPoster = false
    @State private var uploadingVideo = false
    @State private var saving = false
    @State private var errorText: String?
    @State private var didLoad = false

    private var palette: ThemePalette { env.theme.palette }

    private let genreOptions: [String] = [
        "剧情", "喜剧", "动作", "爱情", "科幻", "动画", "悬疑", "惊悚", "恐怖", "纪录片",
        "音乐", "犯罪", "冒险", "奇幻", "家庭", "历史", "战争", "武侠", "灾难", "运动",
        "歌舞", "西部", "儿童", "短片", "经典", "文艺", "枪战", "写实", "实验", "戏曲"
    ]

    private let regionOptions: [String] = [
        "中国大陆", "香港", "台湾", "美国", "英国", "日本", "韩国", "法国", "德国", "意大利",
        "西班牙", "印度", "泰国", "俄罗斯", "加拿大", "澳大利亚", "巴西", "瑞典", "丹麦", "其他"
    ]

    private var durationLabel: String {
        mediaType == "series" ? "总集数" : "片长（分钟）"
    }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            header
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    field("片名", required: true) {
                        TextField("必填", text: $title)
                            .cinemaInputStyle(palette)
                    }
                    field("原名") {
                        TextField("外语片原名", text: $originalTitle)
                            .cinemaInputStyle(palette)
                    }
                    HStack(alignment: .top, spacing: 12) {
                        field("类型") {
                            IhomyMenu("视频类型") {
                                ForEach([("movie", "电影"), ("series", "剧集"), ("other", "视频")], id: \.0) { option in
                                    IhomyMenuButton {
                                        mediaType = option.0
                                    } label: {
                                        if mediaType == option.0 {
                                            Label(option.1, systemImage: "checkmark")
                                        } else {
                                            Text(option.1)
                                        }
                                    }
                                }
                            } label: {
                                HStack {
                                    Text(mediaTypeLabel)
                                        .foregroundStyle(palette.text)
                                    Spacer()
                                    Image(systemName: "chevron.up.chevron.down")
                                        .font(.system(size: 10))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .cinemaInputStyle(palette)
                            }
                        }
                        field("年份") {
                            TextField("如 2024", text: $yearText)
                                .keyboardType(.numberPad)
                                .cinemaInputStyle(palette)
                        }
                    }
                    field("题材分类（豆瓣）") {
                        genrePicker
                    }
                    field("地区") {
                        VStack(alignment: .leading, spacing: 8) {
                            IhomyMenu("地区") {
                                IhomyMenuButton("不指定") { region = "" }
                                ForEach(regionOptions, id: \.self) { option in
                                    IhomyMenuButton {
                                        region = option
                                    } label: {
                                        if region == option {
                                            Label(option, systemImage: "checkmark")
                                        } else {
                                            Text(option)
                                        }
                                    }
                                }
                            } label: {
                                HStack {
                                    Text(region.isEmpty ? "选择或输入" : region)
                                        .foregroundStyle(region.isEmpty ? palette.textTertiary : palette.text)
                                    Spacer()
                                    Image(systemName: "chevron.up.chevron.down")
                                        .font(.system(size: 10))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .cinemaInputStyle(palette)
                            }
                            TextField("或直接输入地区", text: $region)
                                .cinemaInputStyle(palette)
                        }
                    }
                    HStack(alignment: .top, spacing: 12) {
                        field("语言") {
                            TextField("如：国语、粤语、英语", text: $language)
                                .cinemaInputStyle(palette)
                        }
                        field(durationLabel) {
                            TextField(mediaType == "series" ? "总集数" : "分钟", text: $durationText)
                                .keyboardType(.numberPad)
                                .cinemaInputStyle(palette)
                        }
                    }
                    HStack(alignment: .top, spacing: 12) {
                        field("导演") {
                            TextField("", text: $director)
                                .cinemaInputStyle(palette)
                        }
                        field("豆瓣评分") {
                            TextField("0 - 10", text: $ratingText)
                                .keyboardType(.decimalPad)
                                .cinemaInputStyle(palette)
                        }
                    }
                    field("主演") {
                        TextField("多个主演用逗号分隔", text: $actors)
                            .cinemaInputStyle(palette)
                    }
                    field("剧情简介") {
                        TextEditor(text: $intro)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .scrollContentBackground(.hidden)
                            .frame(minHeight: 84)
                            .padding(8)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                    }

                    field("可见范围") {
                        CinemaVisibilityPicker(selection: $visibility)
                    }
                    if CinemaVisibility.needsAudience(visibility) {
                        CinemaAudiencePicker(store: audience)
                    }

                    field("海报") {
                        VStack(alignment: .leading, spacing: 8) {
                            if let url = AppConfig.fileURL(poster), !poster.isEmpty {
                                RemoteImage(path: poster, contentMode: .fill, thumbnail: true)
                                    .frame(width: 120, height: 168)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                                            .strokeBorder(palette.border, lineWidth: 1)
                                    )
                            }
                            HStack(spacing: 10) {
                                PhotosPicker(selection: $posterPickerItem, matching: .images) {
                                    Text(uploadingPoster ? "上传中…" : (poster.isEmpty ? "上传海报图片" : "更换海报"))
                                        .font(.system(size: 13, weight: .medium))
                                        .foregroundStyle(palette.text)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 8)
                                        .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                                .strokeBorder(palette.border, lineWidth: 1)
                                        )
                                }
                                .disabled(uploadingPoster)
                                if !poster.isEmpty {
                                    Button("移除") {
                                        poster = ""
                                    }
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.danger)
                                }
                            }
                        }
                    }

                    field("视频文件") {
                        VStack(alignment: .leading, spacing: 8) {
                            if sourceDeviceId != nil {
                                Text("设备映射视频，文件保存在设备上")
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.textSecondary)
                            } else {
                                Button {
                                    showVideoImporter = true
                                } label: {
                                    Text(uploadingVideo ? "上传中…" : (videoUrl.isEmpty ? "上传视频文件" : "重新上传"))
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(palette.brand)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 8)
                                        .background(palette.brand.opacity(0.10), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                                .strokeBorder(palette.brand.opacity(0.5), lineWidth: 1)
                                        )
                                }
                                .disabled(uploadingVideo)
                                if !videoUrl.isEmpty {
                                    Text("已上传:\(videoUrl)")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                        .lineLimit(2)
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 14)
            }
            footer
        }
        .background(palette.card.ignoresSafeArea())
        .task {
            guard !didLoad else { return }
            didLoad = true
            hydrate()
            await audience.load(env: env, type: "video", contentId: editing?.id, applyDefaults: editing == nil)
        }
        .onChange(of: posterPickerItem) { _, newValue in
            guard let newValue else { return }
            Task { await handlePosterPick(newValue) }
        }
        .fileImporter(isPresented: $showVideoImporter, allowedContentTypes: [.movie, .video, .mpeg4Movie, .quickTimeMovie], allowsMultipleSelection: false) { result in
            handleVideoPick(result)
        }
    }

    // MARK: - 头部 / 底部

    private var header: some View {
        let palette = self.palette
        return HStack(spacing: 8) {
            Text(editing == nil ? "上传视频" : "编辑影片")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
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
        .padding(.horizontal, 20)
        .padding(.top, 16)
        .padding(.bottom, 12)
    }

    private var footer: some View {
        let palette = self.palette
        return VStack(spacing: 0) {
            Rectangle().fill(palette.border).frame(height: 1)
            HStack(spacing: 10) {
                Spacer(minLength: 0)
                Button("取消") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button(saving ? "保存中…" : "保存") {
                    Task { await save() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(saving || uploadingPoster || uploadingVideo)
                .opacity(saving || uploadingPoster || uploadingVideo ? 0.6 : 1)
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 14)
        }
    }

    // MARK: - 表单控件

    private var mediaTypeLabel: String {
        switch mediaType {
        case "series": return "剧集"
        case "other": return "视频"
        default: return "电影"
        }
    }

    @ViewBuilder
    private func field<Content: View>(_ label: String, required: Bool = false, @ViewBuilder content: () -> Content) -> some View {
        let palette = self.palette
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 4) {
                Text(label)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                if required {
                    Text("*")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                }
            }
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var genrePicker: some View {
        let palette = self.palette
        return VStack(alignment: .leading, spacing: 8) {
            if !genres.isEmpty {
                CinemaAudienceFlowLayout(spacing: 6) {
                    ForEach(genres, id: \.self) { genre in
                        Button {
                            genres.removeAll { $0 == genre }
                        } label: {
                            HStack(spacing: 4) {
                                Text("#\(genre)")
                                Image(systemName: "xmark")
                                    .font(.system(size: 8, weight: .bold))
                            }
                            .font(.system(size: 12))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(palette.brand.opacity(0.12), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            CinemaAudienceFlowLayout(spacing: 6) {
                ForEach(genreOptions, id: \.self) { option in
                    let on = genres.contains(option)
                    Button {
                        if on {
                            genres.removeAll { $0 == option }
                        } else {
                            genres.append(option)
                        }
                    } label: {
                        Text(option)
                            .font(.system(size: 12))
                            .foregroundStyle(on ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 5)
                            .background(
                                (on ? palette.brand : palette.backgroundSecondary.opacity(0.6)),
                                in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .strokeBorder(on ? palette.brand : palette.border, lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
            HStack(spacing: 8) {
                TextField("选择或输入题材", text: $genreInput)
                    .cinemaInputStyle(palette)
                Button("添加") {
                    let value = genreInput.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard !value.isEmpty else { return }
                    if !genres.contains(value) { genres.append(value) }
                    genreInput = ""
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
        }
    }

    // MARK: - 数据

    private func hydrate() {
        guard let editing else { return }
        title = editing.title ?? ""
        originalTitle = editing.originalTitle ?? ""
        mediaType = editing.mediaType ?? "movie"
        genres = editing.genreList
        region = editing.region ?? ""
        yearText = editing.year.map(String.init) ?? ""
        language = editing.language ?? ""
        if mediaType == "series" {
            durationText = editing.episodes.map(String.init) ?? ""
        } else {
            durationText = editing.duration.map(String.init) ?? ""
        }
        director = editing.director ?? ""
        actors = editing.actors ?? ""
        ratingText = editing.rating.map { formattedRating($0) } ?? ""
        intro = editing.intro ?? ""
        poster = editing.poster ?? ""
        videoUrl = editing.videoUrl ?? ""
        sourceDeviceId = editing.sourceDeviceId
        visibility = editing.visibility ?? "FAMILY"
    }

    private func formattedRating(_ value: Double) -> String {
        if value == value.rounded() { return String(format: "%.0f", value) }
        return String(format: "%.1f", value)
    }

    @MainActor
    private func handlePosterPick(_ item: PhotosPickerItem) async {
        defer { posterPickerItem = nil }
        uploadingPoster = true
        errorText = nil
        defer { uploadingPoster = false }
        do {
            let data = try await item.loadTransferable(type: Data.self)
            guard let data, let image = UIImage(data: data) else {
                errorText = "读取图片失败"
                return
            }
            guard let compressed = image.jpegData(compressionQuality: 0.86) else {
                errorText = "图片处理失败"
                return
            }
            let file = MultipartFile(field: "file", filename: "poster-\(UUID().uuidString).jpg", mimeType: "image/jpeg", data: compressed)
            let response: CinemaUploadResponse = try await env.api.upload("/video/upload", files: [file])
            guard let url = response.url, !url.isEmpty else {
                errorText = "海报上传失败"
                return
            }
            poster = url
            env.showMobileToast("海报上传成功", style: .success)
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func handleVideoPick(_ result: Result<[URL], Error>) {
        switch result {
        case .failure(let error):
            errorText = error.localizedDescription
        case .success(let urls):
            guard let url = urls.first else { return }
            uploadingVideo = true
            errorText = nil
            let ext = url.pathExtension.lowercased()
            let mime: String
            switch ext {
            case "mp4", "m4v": mime = "video/mp4"
            case "mov": mime = "video/quicktime"
            case "mkv": mime = "video/x-matroska"
            case "webm": mime = "video/webm"
            case "avi": mime = "video/x-msvideo"
            default: mime = "application/octet-stream"
            }
            Task.detached(priority: .userInitiated) {
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                do {
                    let data = try Data(contentsOf: url)
                    await MainActor.run {
                        Task { @MainActor in
                            await uploadVideoFile(data: data, filename: url.lastPathComponent, mime: mime)
                        }
                    }
                } catch {
                    await MainActor.run {
                        uploadingVideo = false
                        errorText = "读取视频文件失败：\(error.localizedDescription)"
                    }
                }
            }
        }
    }

    @MainActor
    private func uploadVideoFile(data: Data, filename: String, mime: String) async {
        defer { uploadingVideo = false }
        do {
            let file = MultipartFile(field: "file", filename: filename, mimeType: mime, data: data)
            let response: CinemaUploadResponse = try await env.api.upload("/video/upload", files: [file])
            guard let url = response.url, !url.isEmpty else {
                errorText = "视频上传失败"
                return
            }
            videoUrl = url
            env.showMobileToast("视频上传成功", style: .success)
        } catch {
            errorText = apiMessage(error)
        }
    }

    @MainActor
    private func save() async {
        errorText = nil
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedTitle.isEmpty else {
            errorText = "请输入片名"
            env.showMobileToast("请输入片名", style: .warning)
            return
        }
        guard !videoUrl.isEmpty || sourceDeviceId != nil else {
            errorText = "请上传视频文件"
            env.showMobileToast("请上传视频文件", style: .warning)
            return
        }
        var year: Int?
        if !yearText.trimmingCharacters(in: .whitespaces).isEmpty {
            guard let parsed = Int(yearText.trimmingCharacters(in: .whitespaces)), (1900...2100).contains(parsed) else {
                errorText = "年份需在 1900 到 2100 之间"
                return
            }
            year = parsed
        }
        var durationValue: Int?
        if !durationText.trimmingCharacters(in: .whitespaces).isEmpty {
            guard let parsed = Int(durationText.trimmingCharacters(in: .whitespaces)), parsed >= 0, parsed <= 99999 else {
                errorText = mediaType == "series" ? "总集数需为 0 到 99999 的整数" : "片长需为 0 到 99999 的整数"
                return
            }
            durationValue = parsed
        }
        var rating: Double?
        if !ratingText.trimmingCharacters(in: .whitespaces).isEmpty {
            let normalized = ratingText.replacingOccurrences(of: ",", with: ".").trimmingCharacters(in: .whitespaces)
            guard let parsed = Double(normalized), parsed >= 0, parsed <= 10 else {
                errorText = "评分需在 0 到 10 之间"
                return
            }
            rating = (parsed * 10).rounded() / 10
        }

        let payload = CinemaVideoSaveRequest(
            title: trimmedTitle,
            originalTitle: originalTitle.nilIfBlank,
            mediaType: mediaType,
            genres: genres.isEmpty ? nil : genres.joined(separator: ","),
            region: region.nilIfBlank,
            year: year,
            language: language.nilIfBlank,
            duration: mediaType == "series" ? nil : durationValue,
            episodes: mediaType == "series" ? durationValue : nil,
            director: director.nilIfBlank,
            actors: actors.nilIfBlank,
            rating: rating,
            intro: intro.nilIfBlank,
            poster: poster.nilIfBlank,
            videoUrl: sourceDeviceId != nil ? nil : videoUrl.nilIfBlank,
            visibility: visibility
        )

        saving = true
        defer { saving = false }
        do {
            var videoId: Int64? = editing?.id
            if let editing {
                let _: EmptyData = try await env.api.put("/video/\(editing.id)", body: payload)
                videoId = editing.id
            } else {
                let created: CinemaVideoCreatedResponse = try await env.api.post("/video", body: payload)
                videoId = created.id
            }
            // 亲友圈：保存勾选的家庭；其余档位清空受众（取消分享）。
            if let videoId, audience.loaded, audience.canShare {
                let selected = CinemaVisibility.needsAudience(visibility) ? audience.selectedIDs : []
                do {
                    let targetCount = try await audience.save(env: env, type: "video", contentId: videoId)
                    if !selected.isEmpty, targetCount == 0 {
                        env.showMobileToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .normal)
                    }
                } catch {
                    env.showMobileToast("内容已保存，但分享没有设置成功", style: .warning)
                }
            }
            env.showMobileToast("保存成功", style: .success)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 可见范围四档选择

/// 四档可见范围（公开 > 亲友圈 > 家庭 > 私密），编辑弹窗共用。
struct CinemaVisibilityPicker: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var selection: String

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        return CinemaAudienceFlowLayout(spacing: 8) {
            ForEach(CinemaVisibility.all, id: \.value) { option in
                let on = selection == option.value
                Button {
                    selection = option.value
                } label: {
                    Text(option.label)
                        .font(.system(size: 13, weight: on ? .semibold : .regular))
                        .foregroundStyle(on ? palette.brandText : palette.text)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 7)
                        .background(
                            (on ? palette.brand : palette.backgroundSecondary.opacity(0.6)),
                            in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 9, style: .continuous)
                                .strokeBorder(on ? palette.brand : palette.border, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(on ? [.isSelected] : [])
            }
        }
    }
}

extension View {
    func cinemaInputStyle(_ palette: ThemePalette) -> some View {
        self
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
    }
}
