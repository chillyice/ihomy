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
        let lines = DiaryLayout.wrappedLineCount(content)
        let textHeight = CGFloat(lines) * DiaryConstants.lineHeight + 16
        let doodleHeight = DiaryDoodleDrawing.extent(strokes)
        let needed = max(DiaryConstants.pageHeight, max(textHeight, doodleHeight))
        return max(1, Int(ceil(needed / DiaryConstants.pageHeight)))
    }

    private var bodyHeight: CGFloat {
        CGFloat(pageCount) * DiaryConstants.pageHeight
    }

    private var compact: Bool {
        mobile || env.layout.size.width < 784
    }

    private var canUndo: Bool { historyIndex > 0 }
    private var canRedo: Bool { historyIndex < history.count - 1 }

    var body: some View {
        GeometryReader { geo in
            let compactLayout = mobile || geo.size.width < 784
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
                            DiaryDoodleTray(
                                expanded: $trayExpanded,
                                activeBrush: $activeBrush,
                                brushSize: $brushSize,
                                brushAlpha: $brushAlpha,
                                brushColor: $brushColor,
                                brushColors: DiaryCatalog.inkColors,
                                canUndo: canUndo,
                                canRedo: canRedo,
                                compact: true,
                                onUndo: undo,
                                onRedo: redo,
                                onBrushSelected: {
                                    trayTouched = true
                                    if compactLayout { trayExpanded = false }
                                }
                            )
                        }
                        HStack(alignment: .top, spacing: 16) {
                            if !compactLayout {
                                DiaryDoodleTray(
                                    expanded: $trayExpanded,
                                    activeBrush: $activeBrush,
                                    brushSize: $brushSize,
                                    brushAlpha: $brushAlpha,
                                    brushColor: $brushColor,
                                    brushColors: DiaryCatalog.inkColors,
                                    canUndo: canUndo,
                                    canRedo: canRedo,
                                    compact: false,
                                    onUndo: undo,
                                    onRedo: redo,
                                    onBrushSelected: { trayTouched = true }
                                )
                                .frame(width: 272)
                            }
                            VStack(alignment: .leading, spacing: 10) {
                                paperSheet(scale: compactLayout ? sheetScale : 1)
                                controlsRow(sheetWidth: compactLayout ? DiaryConstants.paperWidth * sheetScale : DiaryConstants.paperWidth)
                                if !images.isEmpty {
                                    imageStrip
                                }
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(.horizontal, compactLayout ? 12 : 24)
                .padding(.top, 12)
                .padding(.bottom, 32)
                .frame(maxWidth: 1100)
                .frame(maxWidth: .infinity)
            }
            .ihomyPageBackground(palette)
        }
        .navigationTitle(diaryId == nil ? "写日记" : "编辑日记")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: refreshToken) { await initialLoad() }
        .onChange(of: content) { _, _ in markDirty() }
        .onChange(of: mood) { _, _ in markDirty() }
        .onChange(of: weather) { _, _ in markDirty() }
        .onChange(of: date) { _, _ in markDirty() }
        .onChange(of: time) { _, _ in markDirty() }
        .onChange(of: visibility) { _, _ in markDirty() }
        .onChange(of: strokes) { _, _ in markDirty() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .inactive || phase == .background {
                saveDraftNow()
            }
        }
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            Task { await handlePhoto(item) }
        }
        .sheet(item: $pickerKind) { kind in
            DiaryPickSheet(kind: kind, current: kind == .mood ? $mood : $weather)
                .presentationDetents([.height(kind == .mood ? 430 : 350)])
                .presentationBackground(palette.card)
        }
        .sheet(isPresented: $showDatePicker) {
            DiaryDateTimeSheet(title: "选择日期", selection: $pickerDate, mode: .dateOnly) {
                date = pickerDate.isoDay
                showDatePicker = false
            }
            .presentationDetents([.height(440)])
            .presentationBackground(palette.card)
        }
        .sheet(isPresented: $showTimePicker) {
            DiaryDateTimeSheet(title: "选择时间", selection: $pickerTime, mode: .timeOnly) {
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
        .alert("请输入内容", isPresented: $contentAlert) {
            Button("好", role: .cancel) {}
        }
    }

    // MARK: - 纸张

    private func paperSheet(scale: CGFloat) -> some View {
        let sheetWidth = DiaryConstants.paperWidth
        let sheetHeight = 56 + bodyHeight + 40
        let radius: CGFloat = 14
        return VStack(spacing: 0) {
            editorHeader
                .frame(width: sheetWidth, height: 56)
            editorBody
                .frame(width: DiaryConstants.paperWidth, height: bodyHeight)
                .clipped()
            editorFooterInfo
                .frame(width: sheetWidth, height: 40)
        }
        .frame(width: sheetWidth, height: sheetHeight)
        .background(paperBackground)
        .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: radius, style: .continuous).strokeBorder(Color.black.opacity(0.10), lineWidth: 1))
        .shadow(color: Color(hex: 0x5B4636).opacity(palette.isWarmDusk ? 0.5 : 0.16), radius: 16, x: 0, y: 8)
        .scaleEffect(scale, anchor: .topLeading)
        .frame(width: sheetWidth * scale, height: sheetHeight * scale, alignment: .topLeading)
    }

    private var paperColor: Color {
        if palette.isWarmDusk { return Color(hex: 0x3A332B) }
        if palette.isWarm { return Color(hex: 0xF7F0DF) }
        return palette.card
    }

    private var inkColor: Color {
        if palette.isWarmDusk { return Color(hex: 0xEFE6D6) }
        if palette.isWarm { return Color(hex: 0x3A2E22) }
        return palette.text
    }

    private var subtleInk: Color { inkColor.opacity(0.6) }

    private var paperBackground: some View {
        ZStack {
            paperColor
            if palette.isWarm {
                Image("PaperGrain")
                    .resizable(resizingMode: .tile)
                    .opacity(palette.isWarmDusk ? 0.12 : 0.28)
                    .blendMode(palette.isWarmDusk ? .softLight : .multiply)
            }
        }
    }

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
                            Rectangle().fill(inkColor.opacity(0.35)).frame(height: 1)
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
                            Rectangle().fill(inkColor.opacity(0.25)).frame(height: 1)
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
                        Text(m?.emoji ?? "🙂").font(.system(size: 17))
                        Text(m?.label ?? "心情").font(.system(size: 12)).foregroundStyle(subtleInk)
                    }
                    .frame(height: 26)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(inkColor.opacity(0.25)).frame(height: 1)
                    }
                }
                .buttonStyle(.plain)
                Button {
                    guard !readOnly else { return }
                    pickerKind = .weather
                } label: {
                    HStack(spacing: 4) {
                        let w = DiaryCatalog.weather(weather)
                        Text(w?.emoji ?? "☁️").font(.system(size: 17))
                        Text(w?.label ?? "天气").font(.system(size: 12)).foregroundStyle(subtleInk)
                    }
                    .frame(height: 26)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(inkColor.opacity(0.25)).frame(height: 1)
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
            paperColor
            rulingCanvas
            marginLine
            // 正文
            if activeBrush == nil && !readOnly {
                TextEditor(text: $content)
                    .font(.system(size: 16, design: .monospaced))
                    .lineSpacing(DiaryConstants.lineHeight - 19)
                    .foregroundStyle(inkColor)
                    .scrollContentBackground(.hidden)
                    .scrollDisabled(true)
                    .frame(width: DiaryConstants.contentWidth, height: max(60, bodyHeight - 8), alignment: .topLeading)
                    .offset(x: 24, y: 4)
            } else {
                Text(content.isEmpty ? "写下今天的故事…" : content)
                    .font(.system(size: 16, design: .monospaced))
                    .lineSpacing(DiaryConstants.lineHeight - 19)
                    .foregroundStyle(content.isEmpty ? subtleInk.opacity(0.7) : inkColor)
                    .frame(width: DiaryConstants.contentWidth, alignment: .topLeading)
                    .fixedSize(horizontal: false, vertical: true)
                    .offset(x: 24, y: 8)
                    .allowsHitTesting(false)
            }
            // 已落笔涂鸦
            if !strokes.isEmpty {
                DiaryDoodleCanvas(strokes: strokes, width: DiaryConstants.contentWidth)
                    .offset(x: 24, y: 8)
            }
            // 实时笔迹
            if let liveStroke {
                DiaryDoodleCanvas(strokes: [liveStroke], width: DiaryConstants.contentWidth)
                    .offset(x: 24, y: 8)
            }
            // 画笔手势层（仅画笔激活时覆盖，拦截触摸）
            if activeBrush != nil && !readOnly {
                DiaryTouchCaptureView(
                    onBegan: { point in beginStroke(at: point) },
                    onMoved: { point in moveStroke(to: point) },
                    onEnded: { endStroke() },
                    onCancelled: { cancelStroke() }
                )
                .frame(width: DiaryConstants.contentWidth, height: max(1, bodyHeight - 8))
                .offset(x: 24, y: 8)
            }
        }
        .contentShape(Rectangle())
    }

    private var rulingCanvas: some View {
        Canvas { context, size in
            let color = inkColor.opacity(0.07)
            var y: CGFloat = 8 + DiaryConstants.lineHeight
            while y < size.height {
                var path = Path()
                path.move(to: CGPoint(x: 0, y: y))
                path.addLine(to: CGPoint(x: size.width, y: y))
                context.stroke(path, with: .color(color), lineWidth: 1)
                y += DiaryConstants.lineHeight
            }
            // 每页分界线
            let breakColor = palette.isWarm ? Color(hex: 0xB5533C).opacity(palette.isWarmDusk ? 0.35 : 0.2) : palette.border
            var pageY = DiaryConstants.pageHeight
            while pageY < size.height {
                var path = Path()
                path.move(to: CGPoint(x: 0, y: pageY))
                path.addLine(to: CGPoint(x: size.width, y: pageY))
                context.stroke(path, with: .color(breakColor), style: StrokeStyle(lineWidth: 1, dash: [5, 5]))
                pageY += DiaryConstants.pageHeight
            }
        }
        .allowsHitTesting(false)
    }

    private var marginLine: some View {
        Rectangle()
            .fill(palette.isWarm ? Color(hex: 0xB5533C).opacity(palette.isWarmDusk ? 0.35 : 0.22) : palette.border)
            .frame(width: 1)
            .padding(.leading, 16)
            .frame(maxHeight: .infinity, alignment: .leading)
            .allowsHitTesting(false)
    }

    private var editorFooterInfo: some View {
        HStack(spacing: 8) {
            Text("共 \(pageCount) 页")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(subtleInk)
            Spacer()
            Text("· \(pageCount) ·")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(subtleInk.opacity(0.8))
            Spacer()
            Text("\(content.count) 字")
                .font(.system(size: 11))
                .foregroundStyle(subtleInk)
        }
        .padding(.horizontal, 24)
    }

    // MARK: - 页脚控件（不随纸张缩放）

    private func controlsRow(sheetWidth: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                BlogVisibilityPicker(selection: $visibility, compact: true)
                if visibility == "CIRCLE" {
                    Button {
                        showAudience = true
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "person.2").font(.system(size: 11))
                            Text("分享给哪些家庭").font(.system(size: 12))
                        }
                        .foregroundStyle(palette.accent)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 6)
                        .background(palette.accent.opacity(0.10), in: RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.accent.opacity(0.3), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
                Spacer(minLength: 4)
                PhotosPicker(selection: $photoItem, matching: .images, photoLibrary: .shared()) {
                    HStack(spacing: 4) {
                        if uploadingImage {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: "photo.badge.plus").font(.system(size: 12))
                        }
                        Text("照片").font(.system(size: 12))
                    }
                    .foregroundStyle(palette.textSecondary)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 6)
                    .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
                }
                .disabled(uploadingImage || readOnly)
                Button {
                    dismiss()
                } label: {
                    Text("取消")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.plain)
                Button {
                    Task { await save() }
                } label: {
                    HStack(spacing: 5) {
                        if saving {
                            ProgressView().controlSize(.small).tint(palette.brandText)
                        } else {
                            Image(systemName: "checkmark").font(.system(size: 11, weight: .semibold))
                        }
                        Text("保存").font(.system(size: 12, weight: .semibold))
                    }
                    .foregroundStyle(palette.brandText)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 7)
                    .background(palette.brand, in: RoundedRectangle(cornerRadius: 9))
                }
                .buttonStyle(.plain)
                .disabled(saving || readOnly)
                .opacity(readOnly ? 0.5 : 1)
            }
            if visibility == "CIRCLE" {
                Text("不勾选家庭时，只有本家庭成员能看到。")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
            }
        }
        .padding(.horizontal, 2)
        .frame(maxWidth: sheetWidth, alignment: .leading)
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
                            guard !readOnly else { return }
                            images.remove(at: index)
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.system(size: 16))
                                .foregroundStyle(.white, .black.opacity(0.5))
                                .padding(3)
                        }
                        .buttonStyle(.plain)
                        .disabled(readOnly)
                    }
                }
            }
        }
    }

    // MARK: - 涂鸦绘制

    private func clampPoint(_ point: CGPoint) -> CGPoint {
        CGPoint(
            x: min(DiaryConstants.contentWidth, max(0, point.x)),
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
            liveStroke = DiaryDoodleStroke(t: brush, c: brushColor, w: brushSize, a: brushAlpha, s: seed, pts: [[Double(point.x), Double(point.y)]])
        case "eraserO":
            strokes = DiaryDoodleDrawing.eraserObject(strokes: strokes, at: point, radius: eraseRadius())
            liveStroke = DiaryDoodleStroke(t: brush, c: brushColor, w: brushSize, a: brushAlpha, s: seed, pts: [[Double(point.x), Double(point.y)]])
        default:
            liveStroke = DiaryDoodleStroke(
                t: brush,
                c: brushColor,
                w: brushSize,
                a: brushAlpha,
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
        guard draftReady, draftDirty else { return }
        let draft = DiaryDraft(c: content, m: mood, w: weather, d: date, t: time, v: visibility, s: strokes)
        DiaryDraftStore.save(draft, id: diaryId, userId: env.session.user?.id)
        draftDirty = false
    }

    private func applyDraft(_ draft: DiaryDraft) {
        content = draft.c
        mood = draft.m
        weather = draft.w
        if !draft.d.isEmpty { date = draft.d }
        if !draft.t.isEmpty { time = draft.t }
        if !draft.v.isEmpty { visibility = draft.v }
        strokes = draft.s ?? []
    }

    // MARK: - 加载 / 保存

    private func initialLoad() async {
        loading = true
        loadError = nil
        brushColor = DiaryCatalog.defaultInk(dusk: env.theme.mode == .dusk)
        let draft = DiaryDraftStore.load(id: diaryId, userId: env.session.user?.id)

        if let diaryId {
            do {
                let item: DiaryItem = try await env.api.get("/diary/\(diaryId)")
                content = item.content ?? ""
                mood = item.mood ?? ""
                weather = item.weather ?? ""
                strokes = DiaryDoodleData.parse(item.doodle).strokes
                images = item.imagePaths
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
        defer { photoItem = nil }
        guard !readOnly else { return }
        uploadingImage = true
        actionError = nil
        do {
            guard let data = try await item.loadTransferable(type: Data.self),
                  let image = UIImage(data: data),
                  let jpeg = image.jpegData(compressionQuality: 0.85) else {
                throw DiaryEditLocalError.message("照片读取失败")
            }
            let result: BlogUploadResult = try await env.api.upload(
                "/file/upload",
                fields: [:],
                files: [MultipartFile(field: "file", filename: "diary-\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg", data: jpeg)]
            )
            guard let url = result.url, !url.isEmpty else {
                throw DiaryEditLocalError.message("照片上传失败")
            }
            images.append(url)
        } catch {
            actionError = apiMessage(error)
        }
        uploadingImage = false
    }

    private func encodeImages() -> String? {
        guard !images.isEmpty else { return nil }
        if let data = try? JSONEncoder().encode(images), let text = String(data: data, encoding: .utf8) {
            return text
        }
        return images.joined(separator: ",")
    }

    private func save() async {
        guard !saving, !readOnly else { return }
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
            images: encodeImages(),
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
            draftReady = false
            DiaryDraftStore.clear(id: diaryId, userId: env.session.user?.id)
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
        guard let activeBrush else { return "文字 / 涂鸦" }
        return DiaryCatalog.brushLabels.first(where: { $0.id == activeBrush })?.label ?? "涂鸦"
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        VStack(alignment: .leading, spacing: 10) {
            Button {
                expanded.toggle()
            } label: {
                HStack(spacing: 8) {
                    Circle()
                        .fill(DiaryCatalog.color(from: brushColor))
                        .frame(width: 16, height: 16)
                        .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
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
