import SwiftUI
import PhotosUI
import UIKit

private struct DiaryWeatherPublic: Decodable {
    let text: String?
}

private enum DiaryPickerKind: String, Identifiable {
    case mood
    case weather
    var id: String { rawValue }
}

/// 日记编辑：横线纸正文、涂鸦画笔（签字笔/铅笔/蜡笔/荧光笔/画笔/像素橡皮/对象橡皮）、
/// 日期时间、心情天气、可见性与亲友圈分享、照片、草稿恢复与自动保存。
struct DiaryEditView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase

    let diaryId: String?
    var onSaved: () -> Void

    // 内容
    @State private var content = ""
    @State private var mood = ""
    @State private var weather = ""
    @State private var date = IhomyFormat.todayISO()
    @State private var time = Date().clockText
    @State private var visibility = "PRIVATE"
    @State private var images: [String] = []
    @State private var originalImages: [String] = []
    @State private var strokes: [DiaryDoodleStroke] = []
    @State private var authorId: Int64?
    @State private var readOnly = false

    // 涂鸦工具
    @State private var activeBrush: String?
    @State private var brushSize: Double = 4
    @State private var brushAlpha: Double = 100
    @State private var brushColor = DiaryCatalog.defaultInk(dusk: false)
    @State private var history: [[DiaryDoodleStroke]] = [[]]
    @State private var historyIndex = 0
    @State private var liveStroke: DiaryDoodleStroke?
    @State private var trayExpanded = false
    @State private var trayTouched = false

    // 弹窗 / 选择器
    @State private var pickerKind: DiaryPickerKind?
    @State private var showDatePicker = false
    @State private var showTimePicker = false
    @State private var pickerDate = Date()
    @State private var pickerTime = Date()
    @State private var showAudience = false
    @State private var photoItem: PhotosPickerItem?
    @State private var uploadingImage = false

    // 受众
    @State private var audience = BlogAudienceState()

    // 加载 / 保存
    @State private var loading = true
    @State private var loaded = false
    @State private var loadError: String?
    @State private var saving = false
    @State private var actionError: String?
    @State private var contentAlert = false
    @State private var draftReady = false
    @State private var editingUser: Int64?
    @State private var draftDirty = false
    @State private var draftTask: Task<Void, Never>?
    @State private var refreshToken = 0

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    init(diaryId: String?, onSaved: @escaping () -> Void = {}) {
        self.diaryId = diaryId
        self.onSaved = onSaved
    }

    private var pageCount: Int {
        DiaryLayout.paperCount(content: content, strokes: strokes)
    }

    private var bodyHeight: CGFloat {
        CGFloat(pageCount) * DiaryConstants.pageHeight
    }

    private var canUndo: Bool { historyIndex > 0 }
    private var canRedo: Bool { historyIndex < history.count - 1 }

    var body: some View {
        editorWithPickers
            .onChange(of: scenePhase) { _, phase in
                if phase != .active { saveDraftNow() }
            }
            .onDisappear {
                draftTask?.cancel()
                saveDraftNow()
            }
            .onChange(of: photoItem) { _, item in
                guard let item else { return }
                Task { await handlePhoto(item) }
            }
            .alert("请输入内容", isPresented: $contentAlert) {
                Button("好", role: .cancel) {}
            }
    }

    private func drawingTools(compact: Bool) -> some View {
        DiaryDoodleTray(
            expanded: $trayExpanded,
            activeBrush: $activeBrush,
            brushSize: $brushSize,
            brushAlpha: $brushAlpha,
            brushColor: $brushColor,
            brushColors: DiaryCatalog.inkColors,
            canUndo: canUndo,
            canRedo: canRedo,
            compact: compact,
            onUndo: undo,
            onRedo: redo,
            onBrushSelected: {
                trayTouched = true
                if compact { trayExpanded = false }
            }
        )
    }

    private var editorPage: some View {
        GeometryReader { geo in
            // 横排要同时容纳纸张、工具盘、间距和两侧留白。分屏时按实际可用宽度切换。
            let compactLayout = mobile || geo.size.width < DiaryConstants.paperWidth + 272 + 16 + 48
            let sheetScale = min(1, max(0.4, (geo.size.width - (compactLayout ? 24 : 48)) / DiaryConstants.paperWidth))
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let actionError {
                        ErrorBanner(message: actionError) { self.actionError = nil }
                    }
                    if loading && !loaded {
                        LoadingBlock().padding(.top, 60)
                    } else if let loadError, !loaded {
                        ErrorBanner(message: loadError) { refreshToken += 1 }
                            .padding(.top, 30)
                    } else {
                        if readOnly {
                            Text("这篇日记来自其他家庭的分享，当前为只读状态。")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.accent)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(palette.accent.opacity(0.10), in: RoundedRectangle(cornerRadius: 10))
                        }
                        if compactLayout {
                            drawingTools(compact: true)
                        }
                        HStack(alignment: .top, spacing: 16) {
                            if !compactLayout {
                                drawingTools(compact: false).frame(width: 272)
                            }
                            paperEditor(scale: compactLayout ? sheetScale : 1)
                        }
                        .frame(maxWidth: .infinity, alignment: .center)
                        .disabled(saving)
                    }
                }
                .padding(.horizontal, compactLayout ? 12 : 24)
                .padding(.top, 12)
                .padding(.bottom, mobile ? 96 : 32)
                .frame(maxWidth: 1100)
                .frame(maxWidth: .infinity)
            }
            .ihomyPageBackground(palette)
        }
        .navigationTitle(diaryId == nil ? "写日记" : "编辑日记")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: refreshToken) { await initialLoad() }
    }

    private var draftEditor: some View {
        editorPage
            .onChange(of: content) { _, _ in markDirty() }
            .onChange(of: mood) { _, _ in markDirty() }
            .onChange(of: weather) { _, _ in markDirty() }
            .onChange(of: date) { _, _ in markDirty() }
            .onChange(of: time) { _, _ in markDirty() }
            .onChange(of: visibility) { _, _ in markDirty() }
            .onChange(of: strokes) { _, _ in markDirty() }
            .onChange(of: images) { _, _ in markDirty() }
    }

    private var editorWithPickers: some View {
        draftEditor
        .sheet(item: $pickerKind) { kind in
            DiaryPickSheet(kind: kind, current: kind == .mood ? $mood : $weather)
                .presentationDetents([.height(kind == .mood ? 430 : 350)])
                .presentationBackground(palette.card)
        }
        .sheet(isPresented: $showDatePicker) {
            DiaryDateTimeSheet(title: "选择日期", selection: $pickerDate, mode: .date) {
                date = pickerDate.isoDay
                showDatePicker = false
            }
            .presentationDetents([.height(440)])
            .presentationBackground(palette.card)
        }
        .sheet(isPresented: $showTimePicker) {
            DiaryDateTimeSheet(title: "选择时间", selection: $pickerTime, mode: .hourAndMinute) {
                time = pickerTime.clockText
                showTimePicker = false
            }
            .presentationDetents([.height(360)])
            .presentationBackground(palette.card)
        }
        .sheet(isPresented: $showAudience) {
            VStack(alignment: .leading, spacing: 14) {
                Text("分享给哪些家庭")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                if audience.canShare {
                    BlogAudiencePicker(families: audience.families, selected: $audience.selected)
                } else {
                    Text("当前设置下，你不能再把这条内容分享到圈外。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 0)
                HStack {
                    Spacer()
                    BlogActionButton(title: "完成", primary: true) { showAudience = false }
                }
            }
            .padding(20)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background(palette.card)
            .presentationDetents([.medium, .large])
            .presentationBackground(palette.card)
        }
    }

    // MARK: - 纸张

    private func paperEditor(scale: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        return VStack(spacing: 0) {
            paperSheet(scale: scale)
            controlsRow
                .background(palette.card)
                .overlay(alignment: .top) { Rectangle().fill(palette.border).frame(height: 1) }
            if !images.isEmpty {
                imageStrip.padding(.horizontal, 12).padding(.bottom, 10)
            }
        }
        .frame(width: DiaryConstants.paperWidth * scale)
        .background(palette.card)
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .shadow(color: Color.black.opacity(palette.isWarmDusk ? 0.3 : 0.1), radius: 12, y: 5)
    }

    private func paperSheet(scale: CGFloat) -> some View {
        let sheetWidth = DiaryConstants.paperWidth
        let sheetHeight = 64 + bodyHeight
        return VStack(spacing: 0) {
            editorHeader.frame(width: sheetWidth, height: 64)
            editorBody
                .frame(width: sheetWidth, height: bodyHeight, alignment: .topLeading)
                .clipped()
        }
        .frame(width: sheetWidth, height: sheetHeight)
        .background(DiaryPaperBackground(palette: palette))
        .scaleEffect(scale, anchor: .topLeading)
        .frame(width: sheetWidth * scale, height: sheetHeight * scale, alignment: .topLeading)
    }

    private var inkColor: Color { palette.text }
    private var subtleInk: Color { palette.textSecondary }

    private var editorHeader: some View {
        HStack(alignment: .top, spacing: 8) {
            VStack(alignment: .leading, spacing: 0) {
                Button {
                    guard !readOnly else { return }
                    pickerDate = IhomyDate.date(date) ?? Date()
                    showDatePicker = true
                } label: {
                    Text(date)
                        .font(.system(size: 13, weight: .semibold, design: .monospaced))
                        .foregroundStyle(inkColor)
                        .frame(width: 100, height: 26, alignment: .leading)
                        .overlay(alignment: .bottom) {
                            Rectangle().fill(palette.brand.opacity(0.21)).frame(height: 1)
                        }
                }
                .buttonStyle(.plain)
                Button {
                    guard !readOnly else { return }
                    pickerTime = Date.fromClock(time)
                    showTimePicker = true
                } label: {
                    Text(time)
                        .font(.system(size: 12, design: .monospaced))
                        .foregroundStyle(subtleInk)
                        .frame(width: 70, height: 24, alignment: .leading)
                        .overlay(alignment: .bottom) {
                            Rectangle().fill(palette.brand.opacity(0.21)).frame(height: 1)
                        }
                }
                .buttonStyle(.plain)
            }
            Spacer(minLength: 0)
            VStack(alignment: .trailing, spacing: 2) {
                Button {
                    guard !readOnly else { return }
                    pickerKind = .mood
                } label: {
                    HStack(spacing: 4) {
                        let m = DiaryCatalog.mood(mood)
                        Text(m?.emoji ?? "😊").font(.system(size: 17))
                        Text(m?.label ?? "心情").font(.system(size: 12)).foregroundStyle(subtleInk)
                    }
                    .frame(height: 26)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(palette.brand.opacity(0.21)).frame(height: 1)
                    }
                }
                .buttonStyle(.plain)
                Button {
                    guard !readOnly else { return }
                    pickerKind = .weather
                } label: {
                    HStack(spacing: 4) {
                        let w = DiaryCatalog.weather(weather)
                        Text(w?.emoji ?? "☀️").font(.system(size: 17))
                        Text(w?.label ?? "天气").font(.system(size: 12)).foregroundStyle(subtleInk)
                    }
                    .frame(height: 26)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(palette.brand.opacity(0.21)).frame(height: 1)
                    }
                }
                .buttonStyle(.plain)
            }
            .frame(width: 92)
        }
        .padding(.horizontal, 24)
        .padding(.top, 8)
        .frame(maxHeight: .infinity, alignment: .top)
    }

    private var editorBody: some View {
        ZStack(alignment: .topLeading) {
            DiaryPaperLines(palette: palette, breaks: true)
            // 正文
            if activeBrush == nil && !readOnly {
                if content.isEmpty {
                    Text("请输入内容")
                        .font(.system(size: 16, design: .monospaced))
                        .foregroundStyle(palette.textTertiary)
                        .offset(x: 24, y: 4)
                        .allowsHitTesting(false)
                }
                TextEditor(text: $content)
                    .font(.system(size: 16, design: .monospaced))
                    .lineSpacing(DiaryConstants.lineHeight - 19)
                    .foregroundStyle(inkColor)
                    .scrollContentBackground(.hidden)
                    .scrollDisabled(true)
                    .frame(width: DiaryConstants.contentWidth + 10, height: bodyHeight + 8, alignment: .topLeading)
                    .offset(x: 19, y: -4)
            } else {
                Text(content.isEmpty ? "写下今天的故事…" : content)
                    .font(.system(size: 16, design: .monospaced))
                    .lineSpacing(DiaryConstants.lineHeight - 19)
                    .foregroundStyle(content.isEmpty ? subtleInk.opacity(0.7) : inkColor)
                    .frame(width: DiaryConstants.contentWidth, alignment: .topLeading)
                    .fixedSize(horizontal: false, vertical: true)
                    .offset(x: 24, y: 4)
                    .allowsHitTesting(false)
            }
            // 已落笔涂鸦
            if !strokes.isEmpty {
                DiaryDoodleCanvas(strokes: strokes, height: bodyHeight)
            }
            // 实时笔迹
            if let liveStroke {
                DiaryDoodleCanvas(strokes: [liveStroke], height: bodyHeight)
            }
            // 画笔手势层（仅画笔激活时覆盖，拦截触摸）
            if activeBrush != nil && !readOnly {
                DiaryTouchCaptureView(
                    onBegan: { point in beginStroke(at: point) },
                    onMoved: { point in moveStroke(to: point) },
                    onEnded: { endStroke() },
                    onCancelled: { cancelStroke() }
                )
                .frame(width: DiaryConstants.paperWidth, height: bodyHeight)
            }
        }
        .contentShape(Rectangle())
    }

    // 页脚位于缩放区域外，字号和点击区不随纸张变小。
    private var controlsRow: some View {
        VStack(alignment: .leading, spacing: 6) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) {
                    pageInfo
                    Spacer(minLength: 0)
                    saveOptions
                }
                .fixedSize(horizontal: true, vertical: false)
                VStack(alignment: .leading, spacing: 4) {
                    pageInfo
                    saveOptions.frame(maxWidth: .infinity, alignment: .trailing)
                }
            }
            HStack(spacing: 10) {
                if visibility == "CIRCLE" {
                    Button { showAudience = true } label: {
                        Text("选择家庭").frame(minHeight: 44).contentShape(Rectangle())
                    }
                        .disabled(!audience.canShare)
                        .foregroundStyle(palette.brand)
                }
                if !mobile { Spacer(minLength: 0) }
                PhotosPicker(selection: $photoItem, matching: .images, photoLibrary: .shared()) {
                    Group {
                        if uploadingImage {
                            ProgressView().controlSize(.small)
                        } else {
                            Label("添加照片", systemImage: "photo.badge.plus")
                        }
                    }
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
                }
                .disabled(uploadingImage || readOnly)
                .accessibilityIdentifier("diary.attach")
                Button { dismiss() } label: {
                    Text("取消").frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                }
                .accessibilityIdentifier("diary.cancel")
                // 手机的右下角留给全局聊天浮钮。照片及取消始终从左侧排起。
                if mobile { Spacer(minLength: 40) }
            }
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .frame(minHeight: 34)
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
    }

    private var pageInfo: some View {
        Text("\(pageCount + (images.count + 3) / 4) 页 · \(content.utf16.count) 字")
            .monospacedDigit()
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            .lineLimit(1)
    }

    private var saveOptions: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 8) {
                BlogVisibilityPicker(selection: $visibility)
                saveButton
            }
            .fixedSize(horizontal: true, vertical: false)
            HStack(spacing: 8) {
                BlogVisibilityPicker(selection: $visibility, compact: true)
                saveButton
            }
        }
        .disabled(readOnly)
    }

    private var saveButton: some View {
        Button {
            Task { await save() }
        } label: {
            HStack(spacing: 4) {
                if saving { ProgressView().controlSize(.small).tint(palette.brandText) }
                Text("保存").font(.system(size: 13, weight: .semibold))
            }
            .foregroundStyle(palette.brandText)
            .padding(.horizontal, 13)
            .frame(minHeight: mobile ? 44 : 34)
            .background(palette.brand, in: RoundedRectangle(cornerRadius: 9))
        }
        .buttonStyle(.plain)
        .disabled(saving || uploadingImage || photoItem != nil || readOnly)
        .opacity(readOnly || uploadingImage ? 0.5 : 1)
    }

    private var imageStrip: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(images.indices, id: \.self) { index in
                    let path = images[index]
                    ZStack(alignment: .topTrailing) {
                        RemoteImage(path: path, contentMode: .fill, thumbnail: true)
                            .frame(width: 72, height: 72)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                        Button {
                            guard !readOnly, !uploadingImage, images.indices.contains(index), images[index] == path else { return }
                            images.remove(at: index)
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.system(size: 16))
                                .foregroundStyle(.white, .black.opacity(0.5))
                                .padding(5)
                                .frame(width: 44, height: 44, alignment: .topTrailing)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(readOnly || uploadingImage)
                        .accessibilityLabel("移除第 \(index + 1) 张照片")
                    }
                }
            }
        }
    }

    // MARK: - 涂鸦绘制

    private func clampPoint(_ point: CGPoint) -> CGPoint {
        CGPoint(
            x: min(DiaryConstants.paperWidth, max(0, point.x)),
            y: max(0, point.y)
        )
    }

    private func eraseRadius() -> CGFloat {
        CGFloat(max(10, brushSize * 3))
    }

    private func beginStroke(at raw: CGPoint) {
        guard let brush = activeBrush, !readOnly else { return }
        let point = clampPoint(raw)
        let seed = Int.random(in: 0..<1_000_000_000)
        switch brush {
        case "eraserP":
            strokes = DiaryDoodleDrawing.eraserPixel(strokes: strokes, at: point, radius: eraseRadius())
            liveStroke = DiaryDoodleStroke(t: brush, c: brushColor, w: brushSize, a: brushAlpha / 100, s: seed, pts: [[Double(point.x), Double(point.y)]])
        case "eraserO":
            strokes = DiaryDoodleDrawing.eraserObject(strokes: strokes, at: point, radius: eraseRadius())
            liveStroke = DiaryDoodleStroke(t: brush, c: brushColor, w: brushSize, a: brushAlpha / 100, s: seed, pts: [[Double(point.x), Double(point.y)]])
        default:
            liveStroke = DiaryDoodleStroke(
                t: brush,
                c: brushColor,
                w: brushSize,
                a: brushAlpha / 100,
                s: seed,
                pts: [[Double(point.x), Double(point.y)]]
            )
        }
    }

    private func moveStroke(to raw: CGPoint) {
        guard let brush = activeBrush, var current = liveStroke else { return }
        let point = clampPoint(raw)
        switch brush {
        case "eraserP":
            strokes = DiaryDoodleDrawing.eraserPixel(strokes: strokes, at: point, radius: eraseRadius())
            current.pts.append([Double(point.x), Double(point.y)])
            liveStroke = current
        case "eraserO":
            strokes = DiaryDoodleDrawing.eraserObject(strokes: strokes, at: point, radius: eraseRadius())
            current.pts.append([Double(point.x), Double(point.y)])
            liveStroke = current
        default:
            if let last = current.pts.last, last.count >= 2 {
                let dx = point.x - CGFloat(last[0])
                let dy = point.y - CGFloat(last[1])
                if dx * dx + dy * dy < 0.5 { return }
            }
            current.pts.append([Double(point.x), Double(point.y)])
            liveStroke = current
        }
    }

    private func endStroke() {
        guard let brush = activeBrush else { return }
        defer { liveStroke = nil }
        if brush == "eraserP" || brush == "eraserO" {
            commitSnapshot(strokes)
            return
        }
        guard var current = liveStroke else { return }
        if current.pts.count == 1, let first = current.pts.first, first.count >= 2 {
            current.pts.append([first[0] + 0.05, first[1]])
        }
        var next = strokes
        next.append(current)
        commitSnapshot(next)
    }

    private func cancelStroke() {
        liveStroke = nil
    }

    private func commitSnapshot(_ snapshot: [DiaryDoodleStroke]) {
        if historyIndex < history.count - 1 {
            history = Array(history.prefix(historyIndex + 1))
        }
        history.append(snapshot)
        if history.count > 60 {
            history.removeFirst(history.count - 60)
        }
        historyIndex = history.count - 1
        strokes = snapshot
    }

    private func undo() {
        guard canUndo else { return }
        historyIndex -= 1
        strokes = history[historyIndex]
        liveStroke = nil
    }

    private func redo() {
        guard canRedo else { return }
        historyIndex += 1
        strokes = history[historyIndex]
        liveStroke = nil
    }

    // MARK: - 草稿

    private func markDirty() {
        guard draftReady else { return }
        draftDirty = true
        draftTask?.cancel()
        draftTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 400_000_000)
            guard !Task.isCancelled else { return }
            saveDraftNow()
        }
    }

    private func saveDraftNow() {
        guard draftReady, draftDirty, !readOnly, let editingUser, env.session.user?.id == editingUser else { return }
        let draft = DiaryDraft(c: content, m: mood, w: weather, d: date, t: time, v: visibility, s: strokes, images: images == originalImages ? nil : images)
        DiaryDraftStore.save(draft, id: diaryId, userId: editingUser)
        draftDirty = false
    }

    private func applyDraft(_ draft: DiaryDraft) {
        content = draft.c
        mood = draft.m
        weather = draft.w
        if !draft.d.isEmpty { date = draft.d }
        if !draft.t.isEmpty { time = draft.t }
        if !draft.v.isEmpty { visibility = draft.v }
        strokes = (draft.s ?? []).map(\.normalized)
        if let attachments = draft.images { images = DiaryPhotos.normalized(attachments) }
    }

    // MARK: - 加载 / 保存

    private func initialLoad() async {
        loading = true
        loadError = nil
        brushColor = DiaryCatalog.defaultInk(dusk: env.theme.mode == .dusk)
        let generation = env.session.sessionGeneration
        editingUser = env.session.user?.id
        let draft = DiaryDraftStore.load(id: diaryId, userId: editingUser)

        if let diaryId {
            do {
                let item: DiaryItem = try await env.api.get("/diary/\(diaryId)")
                guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
                guard String(item.id) == diaryId, DiaryFormat.canEdit(item, session: env.session) else {
                    throw DiaryEditLocalError.message("仅作者本人可以编辑这篇日记。")
                }
                content = item.content ?? ""
                mood = item.mood ?? ""
                weather = item.weather ?? ""
                strokes = DiaryDoodleData.parse(item.doodle).strokes
                images = item.imagePaths
                originalImages = images
                authorId = item.authorId
                readOnly = item.readOnly == true
                visibility = item.visibility ?? "FAMILY"
                let raw = item.createdAt ?? ""
                date = raw.count >= 10 ? String(raw.prefix(10)) : IhomyFormat.todayISO()
                let normalized = raw.replacingOccurrences(of: "T", with: " ")
                time = normalized.count >= 16 ? String(normalized.dropFirst(11).prefix(5)) : Date().clockText
                if let draft { applyDraft(draft) }
            } catch {
                loadError = apiMessage(error)
                loading = false
                return
            }
        } else {
            if let draft {
                applyDraft(draft)
            } else {
                await loadCurrentWeather()
            }
        }
        history = [strokes]
        historyIndex = 0
        audience = await BlogAudienceState.load(env: env, type: "diary", contentId: diaryId, applyDefaults: diaryId == nil)
        guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
        loaded = true
        loading = false
        draftReady = true
    }

    private func loadCurrentWeather() async {
        if let data: DiaryWeatherPublic = try? await env.api.get("/public/weather"), let text = data.text, !text.isEmpty {
            if let match = DiaryCatalog.weathers.first(where: { text.contains($0.label) || $0.label.contains(text) }) {
                weather = match.emoji
            }
        }
    }

    private func handlePhoto(_ item: PhotosPickerItem) async {
        guard !uploadingImage else { return }
        defer {
            photoItem = nil
            uploadingImage = false
        }
        guard !readOnly, !saving, editingUser == env.session.user?.id else { return }
        let generation = env.session.sessionGeneration
        uploadingImage = true
        actionError = nil
        do {
            guard let data = try await item.loadTransferable(type: Data.self),
                  let image = UIImage(data: data),
                  let jpeg = image.jpegData(compressionQuality: 0.85) else {
                throw DiaryEditLocalError.message("照片读取失败")
            }
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            let result: BlogUploadResult = try await env.api.upload(
                "/file/upload",
                fields: [:],
                files: [MultipartFile(field: "file", filename: "diary-\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg", data: jpeg)]
            )
            guard let raw = result.url, let url = DiaryPhotos.normalized([raw]).first else {
                throw DiaryEditLocalError.message("照片上传失败")
            }
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            images.append(url)
        } catch {
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            actionError = apiMessage(error)
        }
    }

    private func save() async {
        guard loaded, !saving, !uploadingImage, photoItem == nil, !readOnly,
              let editingUser, env.session.user?.id == editingUser else { return }
        let trimmed = content.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            contentAlert = true
            return
        }
        saving = true
        actionError = nil
        let generation = env.session.sessionGeneration
        let payload = DiaryRequest(
            content: content,
            mood: mood,
            weather: weather,
            visibility: visibility,
            images: DiaryPhotos.changes(images, from: originalImages),
            doodle: DiaryDoodleData.serialize(strokes),
            date: "\(date) \(time)"
        )
        do {
            let savedId: String
            if let diaryId {
                let _: DiaryItem = try await env.api.put("/diary/\(diaryId)", body: payload)
                savedId = diaryId
            } else {
                let created: DiaryItem = try await env.api.post("/diary", body: payload)
                savedId = String(created.id)
            }
            guard generation == env.session.sessionGeneration else { return }
            let heading = String(trimmed.prefix(while: { !$0.isNewline }).prefix(24))
            RecentDoingSync.record(env, generation: generation, kind: "DIARY", id: savedId,
                                   title: heading, authorId: authorId ?? env.session.user?.id)
            var shareFailed = false
            if audience.loaded && audience.canShare, let numericId = Int64(savedId) {
                let picked = visibility == "CIRCLE" ? audience.selected : []
                do {
                    let result = try await BlogAudienceState.save(env: env, type: "diary", contentId: numericId, familyIds: picked)
                    if !picked.isEmpty && (result.targetCount ?? 0) == 0 {
                        env.showMobileToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .normal)
                    }
                } catch {
                    shareFailed = true
                }
            }
            guard generation == env.session.sessionGeneration else { return }
            draftReady = false
            draftTask?.cancel()
            DiaryDraftStore.clear(id: diaryId, userId: editingUser)
            if shareFailed {
                env.showMobileToast("内容已保存，但分享没有设置成功", style: .warning)
            } else {
                env.showMobileToast("保存成功", style: .success)
            }
            saving = false
            onSaved()
            dismiss()
        } catch {
            actionError = apiMessage(error)
            saving = false
        }
    }
}

private enum DiaryEditLocalError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self {
        case .message(let text): return text
        }
    }
}

// MARK: - 涂鸦工具栏

private struct DiaryDoodleTray: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var expanded: Bool
    @Binding var activeBrush: String?
    @Binding var brushSize: Double
    @Binding var brushAlpha: Double
    @Binding var brushColor: String
    let brushColors: [String]
    let canUndo: Bool
    let canRedo: Bool
    let compact: Bool
    let onUndo: () -> Void
    let onRedo: () -> Void
    let onBrushSelected: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    private var activeLabel: String {
        guard let activeBrush else { return "画笔" }
        return DiaryCatalog.brushLabels.first(where: { $0.id == activeBrush })?.label ?? "涂鸦"
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        VStack(alignment: .leading, spacing: 10) {
            Button {
                expanded.toggle()
            } label: {
                HStack(spacing: 8) {
                    if activeBrush != nil {
                        Circle()
                            .fill(DiaryCatalog.color(from: brushColor))
                            .frame(width: 16, height: 16)
                            .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
                    }
                    Text(activeLabel)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 4)
                    if compact {
                        Image(systemName: expanded ? "chevron.up" : "chevron.down")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
            }
            .buttonStyle(.plain)

            if expanded || !compact {
                brushGrid
                sizeRow
                alphaRow
                colorRow
                HStack(spacing: 8) {
                    Button(action: onUndo) {
                        HStack(spacing: 4) {
                            Image(systemName: "arrow.uturn.backward").font(.system(size: 11))
                            Text("撤销").font(.system(size: 12))
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(DiaryToolButtonStyle(palette: palette, disabled: !canUndo))
                    .disabled(!canUndo)
                    Button(action: onRedo) {
                        HStack(spacing: 4) {
                            Image(systemName: "arrow.uturn.forward").font(.system(size: 11))
                            Text("重做").font(.system(size: 12))
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(DiaryToolButtonStyle(palette: palette, disabled: !canRedo))
                    .disabled(!canRedo)
                }
                Text(activeBrush == nil ? "选一支画笔即可在纸上涂鸦；再点一次当前画笔可切回文字。" : (activeBrush == "eraserP" || activeBrush == "eraserO" ? "橡皮会直接修改纸上笔迹，松开后可用撤销恢复。" : "在纸面上拖动书写；支持 Apple Pencil，手掌会被忽略。"))
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
                    .clipShape(shape)
            } else {
                shape.fill(palette.card)
            }
        }
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    private var brushGrid: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 74), spacing: 6)], spacing: 6) {
            ForEach(DiaryCatalog.brushLabels, id: \.id) { brush in
                let active = activeBrush == brush.id
                Button {
                    activeBrush = active ? nil : brush.id
                    onBrushSelected()
                } label: {
                    Text(brush.label)
                        .font(.system(size: 12, weight: active ? .semibold : .regular))
                        .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                        .background(
                            active ? palette.brand : palette.cardSecondary.opacity(0.55),
                            in: RoundedRectangle(cornerRadius: 8)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var sizeRow: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text("粗细").font(.system(size: 11)).foregroundStyle(palette.textSecondary)
                Spacer()
                Text("\(Int(brushSize))").font(.system(size: 11, design: .monospaced)).foregroundStyle(palette.textSecondary)
            }
            Slider(value: $brushSize, in: 1...12, step: 1)
                .tint(palette.brand)
        }
    }

    private var alphaRow: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text("透明度").font(.system(size: 11)).foregroundStyle(palette.textSecondary)
                Spacer()
                Text("\(Int(brushAlpha))").font(.system(size: 11, design: .monospaced)).foregroundStyle(palette.textSecondary)
            }
            Slider(value: $brushAlpha, in: 10...100, step: 5)
                .tint(palette.brand)
        }
    }

    private var colorRow: some View {
        VStack(alignment: .leading, spacing: 5) {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: 7), spacing: 4) {
                ForEach(brushColors, id: \.self) { hex in
                    let active = brushColor.caseInsensitiveCompare(hex) == .orderedSame
                    Button {
                        brushColor = hex
                    } label: {
                        Circle()
                            .fill(DiaryCatalog.color(from: hex))
                            .frame(width: 20, height: 20)
                            .overlay(Circle().strokeBorder(active ? palette.brand : palette.border.opacity(0.6), lineWidth: active ? 2 : 1))
                            .padding(2)
                            .overlay(Circle().strokeBorder(palette.brand.opacity(active ? 0.5 : 0), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("颜色 \(hex)")
                }
            }
            ColorPicker("自定义颜色", selection: Binding(
                get: { DiaryCatalog.color(from: brushColor) },
                set: { newValue in
                    if let hex = diaryHex(from: newValue) { brushColor = hex }
                }
            ), supportsOpacity: false)
            .font(.system(size: 11))
            .foregroundStyle(palette.textSecondary)
        }
    }
}

private func diaryHex(from color: Color) -> String? {
    var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
    if UIColor(color).getRed(&r, green: &g, blue: &b, alpha: &a) {
        return String(format: "#%02X%02X%02X", Int(round(r * 255)), Int(round(g * 255)), Int(round(b * 255)))
    }
    return nil
}

private struct DiaryToolButtonStyle: ButtonStyle {
    let palette: ThemePalette
    let disabled: Bool
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(disabled ? palette.textTertiary : palette.textSecondary)
            .padding(.vertical, 6)
            .padding(.horizontal, 8)
            .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
            .opacity(disabled ? 0.5 : 1)
    }
}

// MARK: - 心情 / 天气选择弹窗

private struct DiaryPickSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let kind: DiaryPickerKind
    @Binding var current: String

    private var palette: ThemePalette { env.theme.palette }

    private var items: [(emoji: String, label: String)] {
        switch kind {
        case .mood: return DiaryCatalog.moods.map { (emoji: $0.emoji, label: $0.label) }
        case .weather: return DiaryCatalog.weathers.map { (emoji: $0.emoji, label: $0.label) }
        }
    }

    private var title: String { kind == .mood ? "心情" : "天气" }

    private var selectedValue: String {
        switch kind {
        case .mood: return DiaryCatalog.mood(current)?.emoji ?? ""
        case .weather: return DiaryCatalog.weather(current)?.emoji ?? ""
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(title)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                ForEach(items.indices, id: \.self) { index in
                    let item = items[index]
                    let active = selectedValue == item.emoji
                    Button {
                        if active {
                            current = ""
                        } else {
                            current = item.emoji
                        }
                        dismiss()
                    } label: {
                        VStack(spacing: 3) {
                            Text(item.emoji).font(.system(size: 24))
                            Text(item.label).font(.system(size: 12)).foregroundStyle(palette.textSecondary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(active ? palette.brand.opacity(0.12) : palette.cardSecondary.opacity(0.4), in: RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(active ? palette.brand : palette.border, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            if !current.isEmpty {
                Button {
                    current = ""
                    dismiss()
                } label: {
                    Text("清除选择")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .background(palette.cardSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 9))
                }
                .buttonStyle(.plain)
            }
            Spacer(minLength: 0)
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card)
    }
}

// MARK: - 日期 / 时间选择弹窗

private struct DiaryDateTimeSheet: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    @Binding var selection: Date
    let mode: DatePickerComponents
    let onConfirm: () -> Void

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(title)
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                Button("完成", action: onConfirm)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.brand)
            }
            DatePicker("", selection: $selection, displayedComponents: mode)
                .datePickerStyle(.wheel)
                .labelsHidden()
                .frame(maxWidth: .infinity)
            Spacer(minLength: 0)
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card)
    }
}

// MARK: - 触摸捕获（含 Apple Pencil / 手掌拒绝）

private struct DiaryTouchCaptureView: UIViewRepresentable {
    let onBegan: (CGPoint) -> Void
    let onMoved: (CGPoint) -> Void
    let onEnded: () -> Void
    let onCancelled: () -> Void

    func makeUIView(context: Context) -> DiaryTouchCaptureUIView {
        let view = DiaryTouchCaptureUIView()
        view.backgroundColor = .clear
        view.isOpaque = false
        view.isMultipleTouchEnabled = false
        view.onBegan = onBegan
        view.onMoved = onMoved
        view.onEnded = onEnded
        view.onCancelled = onCancelled
        return view
    }

    func updateUIView(_ uiView: DiaryTouchCaptureUIView, context: Context) {
        uiView.onBegan = onBegan
        uiView.onMoved = onMoved
        uiView.onEnded = onEnded
        uiView.onCancelled = onCancelled
    }
}

private final class DiaryTouchCaptureUIView: UIView {
    var onBegan: ((CGPoint) -> Void)?
    var onMoved: ((CGPoint) -> Void)?
    var onEnded: (() -> Void)?
    var onCancelled: (() -> Void)?

    private var lastPenAt = Date.distantPast
    private var tracking: UITouch?
    private var rejected = false

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let touch = touches.first else { return }
        let now = Date()
        if touch.type == .pencil {
            lastPenAt = now
        } else if now.timeIntervalSince(lastPenAt) < 1.5 {
            // 最近 1.5 秒内有 Apple Pencil，忽略手掌/手指触摸
            rejected = true
            return
        }
        rejected = false
        tracking = touch
        onBegan?(touch.location(in: self))
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard !rejected, let touch = tracking, touches.contains(touch) else { return }
        if touch.type == .pencil { lastPenAt = Date() }
        onMoved?(touch.location(in: self))
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard !rejected, let touch = tracking, touches.contains(touch) else {
            rejected = false
            tracking = nil
            return
        }
        if touch.type == .pencil { lastPenAt = Date() }
        tracking = nil
        onEnded?()
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard !rejected else {
            rejected = false
            tracking = nil
            return
        }
        if let touch = tracking, touches.contains(touch) {
            tracking = nil
            onCancelled?()
        }
    }
}
