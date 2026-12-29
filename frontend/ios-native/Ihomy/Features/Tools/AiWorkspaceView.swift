import SwiftUI
import UIKit
import PhotosUI
import ImageIO
import UniformTypeIdentifiers

private struct AITurn: Decodable, Identifiable {
    let id, threadId, title, prompt, reply, status: String
    let sourceImage, outputImage: String?
}
private struct AIInbox: Decodable {
    let threads: [AITurn]
    let remaining: Int
    let provider: String
    let imageProvider: String?
    let imageRemaining: Int?
}
private struct AIRequest: Encodable {
    let id, prompt: String
    let threadId, retryOf, sourceImage: String?
    let draw: Bool
}
private struct AICsvResult: Decodable { let summary, png: String }
private struct AITranscript: Decodable { let text: String }

struct AiWorkspaceView: View {
    @Environment(AppEnvironment.self) private var env
    var body: some View {
        let user = env.session.user
        AIThreadView().id("\(user?.id ?? 0)/\(user?.familyId ?? 0)")
    }
}

private struct AIThreadView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var phase
    @State private var inbox = AIInbox(threads: [], remaining: 0, provider: "", imageProvider: nil, imageRemaining: nil)
    @State private var picked: Data?
    @State private var reference: String?
    @State private var draw = false
    @State private var confirmDraw = false
    @State private var camera = false
    @State private var office = false
    @State private var historyQuery = ""
    @State private var showMedia = false
    private var pictures: [String] {
        var seen = Set<String>()
        return rows.reversed().flatMap { row in
            [row.status == "DONE" ? row.outputImage : nil, row.sourceImage].compactMap { $0 }
        }.filter { seen.insert($0).inserted }
    }
    @State private var csvPicker = false
    @State private var csvOptions = false
    @State private var csvURL: URL?
    @State private var csvReadFailed = false
    @State private var includeRefunds = true
    @State private var lineChart = false
    @State private var showPhotos = false
    @State private var photoItem: PhotosPickerItem?
    private var destination: String { draw ? (inbox.imageProvider ?? "") : inbox.provider }
    private func attach(_ picture: String?, paint: Bool = false) {
        picked = nil
        reference = picture
        draw = paint
        pending = nil
    }
    private func prepare(_ data: Data?) {
        guard let data, let source = CGImageSourceCreateWithData(data as CFData, nil),
              let thumb = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: 1600
              ] as CFDictionary),
              let jpeg = UIImage(cgImage: thumb).jpegData(compressionQuality: 0.9)
        else { warning = "无法读取图片，请重新选择"; return }
        attach(nil, paint: draw)
        picked = jpeg
        editing = true
    }
    @State private var rows: [AITurn] = []
    @State private var selected: String?
    @State private var didLoadThreads = false
    @State private var draft = ""
    @State private var drafts: [String:String] = [:]
    @State private var followReply = true
    @FocusState private var editing: Bool
    @State private var warning = ""
    @State private var title = ""
    @State private var pending: AIRequest?
    @State private var busy = false
    @State private var showHistory = false
    @State private var rename = false
    @State private var deleting = false
    @State private var recording = false
    @State private var mic = AssistantVoiceRecorder()
    @State private var action: Task<Void, Never>?
    private let base = "/ai/workspace"
    private var running: Bool { rows.last?.status == "RUNNING" }
    private var currentTitle: String {
        inbox.threads.first(where: { $0.threadId == selected })?.title ?? "AI 聊天"
    }

    var body: some View {
        VStack(spacing: 8) {
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        if rows.isEmpty {
                            VStack(spacing: 14) {
                                Image(systemName: "sparkles").font(.largeTitle).foregroundStyle(.tint)
                                Text("今天想聊点什么？").font(.title2.bold())
                                Text("对话仅自己可见，请勿输入敏感资料。")
                                    .font(.footnote).foregroundStyle(.secondary)
                                if draft.isEmpty && picked == nil && !draw && !busy {
                                    VStack(spacing: 10) {
                                        Button("分析文件与查看成果", systemImage: "doc.text") { office = true }
                                        PhotosPicker(selection: $photoItem, matching: .images) { Label("选择图片提问", systemImage: "photo") }
                                        Button("生成图片", systemImage: "wand.and.stars") { draw = true; editing = true }
                                    }.buttonStyle(.bordered).buttonBorderShape(.capsule).controlSize(.large)
                                }
                            }.frame(maxWidth: .infinity).padding(.top, 44)
                        }
                        ForEach(rows) { row in
                            VStack(alignment: .leading, spacing: 12) {
                                if let source = row.sourceImage {
                                    AIChatPhoto(thread: row.threadId, picture: source, compact: true)
                                        .frame(maxWidth: .infinity, alignment: .trailing)
                                }
                                Text(row.prompt).padding(12)
                                    .background(Color.accentColor.opacity(0.1), in: RoundedRectangle(cornerRadius: 16))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                                if row.status == "RUNNING" {
                                    Text(row.reply.isEmpty ? "正在生成…" : row.reply)
                                } else {
                                    if !row.reply.isEmpty { AssistantMarkdownView(content: row.reply, palette: env.theme.palette) }
                                    if row.status == "DONE", let output = row.outputImage {
                                        AIChatPhoto(thread: row.threadId, picture: output)
                                    }
                                    if row.status == "DONE", let pic = row.outputImage ?? row.sourceImage {
                                        HStack {
                                            Button("看图追问") { attach(pic); editing = true }
                                            Button("修改图片") { attach(pic, paint: true); editing = true }
                                        }.buttonStyle(.bordered).disabled(busy || running)
                                    }
                                    if row.status != "DONE" {
                                        Text(row.status == "STOPPED" ? "已停止" : "回复中断").foregroundStyle(.secondary)
                                    }
                                    HStack {
                                        if !row.reply.isEmpty { Button("复制") { UIPasteboard.general.string = row.reply } }
                                        if row.outputImage == nil && picked == nil && draft.isEmpty && !running {
                                            Button("编辑") { attach(row.sourceImage); draft = row.prompt; editing = true }.disabled(busy || recording)
                                        }
                                        if row.outputImage == nil && !draw && picked == nil && row.id == rows.last?.id {
                                            Button("重新生成") { send(row) }
                                                .disabled(busy || recording || inbox.remaining < 1)
                                        }
                                    }.font(.footnote)
                                }
                            }.textSelection(.enabled).id(row.id)
                        }
                        Color.clear.frame(height: 1).id("tail")
                    }.padding()
                }
                .simultaneousGesture(DragGesture(minimumDistance: 12).onChanged { value in
                    if value.translation.height > 8 { followReply = false }
                })
                .onChange(of: rows.last?.reply) { _, _ in
                    if followReply { proxy.scrollTo("tail", anchor: .bottom) }
                }
                .overlay(alignment: .bottomTrailing) {
                    if !followReply && !rows.isEmpty {
                        Button {
                            followReply = true
                            proxy.scrollTo("tail", anchor: .bottom)
                        } label: {
                            Image(systemName: "arrow.down.circle.fill").font(.title).frame(width: 44, height: 44)
                        }.accessibilityLabel("回到最新消息")
                    }
                }
                .scrollDismissesKeyboard(.interactively)
                .onChange(of: rows.last?.id) { _, id in
                    followReply = true
                    if id != nil { proxy.scrollTo("tail", anchor: .bottom) }
                }
            }
            if !warning.isEmpty {
                Button(warning + " · 重新同步") { sync() }.font(.footnote)
            }
            pictureBar
            VStack(spacing: 0) {
            TextField(recording ? "正在录音…" : draw ? "描述想要的图片…" : (reference != nil || picked != nil) ? "想问这张图什么？" : "输入消息…", text: $draft, axis: .vertical)
                .lineLimit(1...5).textFieldStyle(.plain)
                .focused($editing).padding(.horizontal, 12).padding(.top, 12).padding(.bottom, 6)
                .disabled(busy)
            HStack(alignment: .bottom) {
                IhomyMenu("添加附件或生成图片") {
                    IhomyMenuButton("文件与报告 · Word / Excel / PDF", systemImage: "doc.text") { office = true }
                        .disabled(picked != nil || draw)
                    IhomyMenuButton("CSV 月度分析", systemImage: "chart.bar") { csvOptions = true }
                        .disabled(picked != nil || draw)
                    IhomyMenuButton("相册", systemImage: "photo") { showPhotos = true }
                    if UIImagePickerController.isSourceTypeAvailable(.camera) {
                        IhomyMenuButton("拍照", systemImage: "camera") { camera = true }
                    }
                    IhomyMenuButton(draw ? "切回聊天" : "生成图片", systemImage: "wand.and.stars") {
                        draw.toggle()
                        editing = true
                    }
                } label: { Image(systemName: "plus.circle").frame(width: 44, height: 44) }
                .accessibilityLabel("添加附件或生成图片").disabled(busy || recording || running)
                if picked == nil && !draw {
                    Button { office = true } label: { Image(systemName: "folder").frame(width: 44,height: 44) }
                        .accessibilityLabel("文件与成果").disabled(busy || recording || running)
                }
                Spacer()
                Button { voice() } label: {
                    Image(systemName: recording ? "stop.circle.fill" : "mic.fill")
                        .foregroundStyle(recording ? Color.red : Color.primary)
                        .frame(width: 44,height: 44)
                }.accessibilityLabel(recording ? "结束录音" : "语音输入").disabled(busy)
                if running, let last = rows.last {
                    Button("停止", role: .destructive) {
                        perform {
                            let stopped: AITurn = try await env.api.post(base + "/runs/\(last.id)/stop", body: [String:String]())
                            if rows.last?.id == stopped.id { rows[rows.count-1] = stopped }
                        }
                    }.disabled(busy)
                } else {
                    Button { if draw { confirmDraw = true } else { send(nil) } } label: {
                        Image(systemName: "arrow.up.circle.fill").font(.title).frame(width: 44,height: 44)
                    }.accessibilityLabel("发送")
                        .disabled(busy || recording || inbox.remaining < 1 || photoItem != nil || destination.isEmpty || (draw && (inbox.imageRemaining ?? 0) < 1) ||
                                  draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || draft.utf16.count > 8000)
                }
            }
            }.padding(5)
                .background(Color(uiColor: .secondarySystemBackground), in: RoundedRectangle(cornerRadius: 26))
                .padding(.horizontal,12)
            Text(destination.isEmpty ? "请先配置家庭模型" : draw ? "发送至 \(destination) · 今日剩余 \(inbox.imageRemaining ?? 0) 张" : "发送至 \(destination) · 今日剩余 \(inbox.remaining) 轮")
                .font(.caption).foregroundStyle(.secondary)
        }
        .navigationTitle(currentTitle).navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button { historyQuery = ""; perform { try await refresh(); showHistory = true } } label: {
                    Image(systemName: "line.3.horizontal")
                }.accessibilityLabel("历史对话").disabled(busy || recording)
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { perform { photoItem = nil; attach(nil); try await open(nil); draft = "" } } label: {
                    Image(systemName: "square.and.pencil")
                }.accessibilityLabel("新对话").disabled(busy || recording)
                IhomyMenu("对话操作") {
                    IhomyMenuButton("文件与成果", systemImage: "folder") { office = true }.disabled(picked != nil || draw || running)
                    IhomyMenuButton("刷新对话", systemImage: "arrow.clockwise") { sync() }
                    if !pictures.isEmpty { IhomyMenuButton("对话图片", systemImage: "photo.on.rectangle") { showMedia = true } }
                    if selected != nil {
                        IhomyMenuButton("重命名") { title = currentTitle; rename = true }
                        IhomyMenuButton("删除对话", role: .destructive) { deleting = true }
                    }
                } label: { Image(systemName: "ellipsis.circle") }
                .disabled(busy || recording)
            }
        }
        .sheet(isPresented: $showMedia) {
            NavigationStack {
                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 135))], spacing: 16) {
                        ForEach(pictures, id: \.self) { key in
                            if let selected {
                                VStack {
                                    AIChatPhoto(thread: selected, picture: key)
                                    HStack {
                                        Button("追问") { attach(key); showMedia = false; editing = true }
                                        Button("改图") { attach(key, paint: true); showMedia = false; editing = true }
                                    }.buttonStyle(.bordered).disabled(busy || running)
                                }
                            }
                        }
                    }.padding()
                }.navigationTitle("对话图片").toolbar { Button("关闭") { showMedia = false } }
            }
        }
        .sheet(isPresented: $showHistory) {
            NavigationStack {
                List(inbox.threads.filter { historyQuery.isEmpty || $0.title.localizedCaseInsensitiveContains(historyQuery) }) { item in
                    Button(item.title) { showHistory = false; perform { try await open(item.threadId) } }
                }.navigationTitle("历史对话").searchable(text: $historyQuery, prompt: "搜索对话标题")
                    .toolbar { Button("关闭") { showHistory = false } }
            }
        }
        .alert("重命名", isPresented: $rename) {
            TextField("标题", text: $title)
            Button("保存") {
                guard let selected else { return }
                perform {
                    let _: Bool = try await env.api.post(base + "/threads/\(selected)/title", body: ["title":title])
                    try await refresh()
                }
            }.disabled(title.isEmpty || title.utf16.count > 80)
            Button("取消", role: .cancel) {}
        }
        .alert("永久删除这段对话？", isPresented: $deleting) {
            Button("删除", role: .destructive) {
                guard let selected else { return }
                perform {
                    let _: Bool = try await env.api.delete(base + "/threads/\(selected)")
                    try await open(nil)
                    try await refresh()
                }
            }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("将向 \(destination) 发送描述和所选图片，生成 1 张图片，可能产生费用。今日剩余 \(inbox.imageRemaining ?? 0) 张。", isPresented: $confirmDraw, titleVisibility: .visible) {
            Button("确认生成") { send(nil) }
            Button("取消", role: .cancel) {}
        }
        .sheet(isPresented: $office) {
            NavigationStack {
                WebModuleView(path: "/tools/ai-playground", title: "文件工作台",
                              query: [URLQueryItem(name: "office", value: "1")],
                              onOfficeDraft: { text in
                    let next = [draft, text].filter { !$0.isEmpty }.joined(separator: "\n\n")
                    guard next.utf16.count <= 8000, !busy, !running else { return false }
                    attach(nil)
                    draft = next
                    office = false
                    return true
                })
            }
        }
        .sheet(isPresented: $csvOptions, onDismiss: {
            csvPicker = false
            csvURL = nil
            csvReadFailed = false
        }) { csvForm }
        .fullScreenCover(isPresented: $camera) {
            MobileCameraPicker { image in
                camera = false
                if let image { prepare(image.jpegData(compressionQuality: 0.95)) }
            }
        }
        .photosPicker(isPresented: $showPhotos, selection: $photoItem, matching: .images)
        .task(id: photoItem) {
            guard let item = photoItem else { return }
            defer { if photoItem == item { photoItem = nil } }
            let thread = selected
            let data = try? await item.loadTransferable(type: Data.self)
            guard !Task.isCancelled, thread == selected else { return }
            prepare(data)
        }
        .onAppear { sync() }
        .onDisappear { action?.cancel(); _ = mic.stop(); recording = false }
        .onChange(of: phase) { _, value in
            if value == .active && !recording { sync() }
        }
        .task(id: recording) {
            if recording {
                try? await Task.sleep(for: .seconds(55))
                if !Task.isCancelled && recording { voice() }
            }
        }
        .task(id: running ? rows.last?.id : nil) {
            guard running, let id = rows.last?.id else { return }
            while !Task.isCancelled {
                do {
                    try await Task.sleep(for: .milliseconds(700))
                    let turn: AITurn = try await env.api.get(base + "/runs/" + id)
                    guard !Task.isCancelled, running, rows.last?.id == id else { return }
                    if warning == "连接中断，正在重连" { warning = "" }
                    rows[rows.count-1] = turn
                    if turn.status == "DONE" { reference = turn.outputImage ?? turn.sourceImage }
                    if turn.status != "RUNNING" { return }
                } catch {
                    if Task.isCancelled { return }
                    warning = "连接中断，正在重连"
                    try? await Task.sleep(for: .seconds(3))
                }
            }
        }
    }

    private func perform(_ block: @escaping @MainActor () async throws -> Void) {
        guard !busy else { return }
        busy = true
        warning = ""
        action = Task { @MainActor in
            defer { busy = false }
            do { try await block() }
            catch { if !Task.isCancelled { warning = error.localizedDescription } }
        }
    }

    private var csvForm: some View {
        NavigationStack {
            Form {
                Section {
                    Button(csvURL == nil ? "选择 CSV 文件" : "重新选择 CSV 文件") { csvPicker = true }
                    if let csvURL { Text(csvURL.lastPathComponent) }
                    if csvReadFailed { Text("无法打开 CSV 文件，请重新选择。") }
                    Toggle("计入退款", isOn: $includeRefunds)
                    Toggle("使用折线图（默认柱形图）", isOn: $lineChart)
                } footer: {
                    Text("上传单一币种的 UTF-8 文件，包含日期、金额列，最多 2 MB。空金额排除，负数视为退款。只把汇总和图表放入草稿。")
                }
                Button("加入草稿") {
                    guard let url = csvURL else { return }
                    csvOptions = false
                    perform { try await analyzeCsv(url) }
                }.disabled(busy || csvURL == nil)
            }
            .navigationTitle("CSV 月度分析").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("取消") { csvOptions = false } }
            .fileImporter(isPresented: $csvPicker, allowedContentTypes: [.commaSeparatedText]) { result in
                csvURL = try? result.get()
                csvReadFailed = csvURL == nil
            }
        }
    }

    private func analyzeCsv(_ url: URL) async throws {
        let data = try await Task.detached {
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            let handle = try FileHandle(forReadingFrom: url)
            defer { try? handle.close() }
            return try handle.read(upToCount: 2097153) ?? Data()
        }.value
        guard !data.isEmpty, data.count <= 2097152 else { warning = "请选择不超过 2 MB 的非空 CSV"; return }
        let file = MultipartFile(field: "file", filename: "data.csv", mimeType: "text/csv", data: data)
        let fields = ["refunds": String(includeRefunds), "line": String(lineChart)]
        let result: AICsvResult = try await env.api.upload(base + "/csv", fields: fields, files: [file])
        try Task.checkCancellation()
        let next = [draft, result.summary].filter { !$0.isEmpty }.joined(separator: "\n\n")
        guard next.utf16.count <= 8000 else { warning = "请缩短草稿后重试"; return }
        guard let png = Data(base64Encoded: result.png) else { warning = "图表加载失败"; return }
        attach(nil)
        picked = png
        draft = next
    }

    @ViewBuilder private var pictureBar: some View {
        if draw || picked != nil || reference != nil {
            HStack {
                if let picked, let image = UIImage(data: picked) {
                    if picked.first == 0x89 {
                        ShareLink(item: Image(uiImage: image), preview: SharePreview("月度图表", image: Image(uiImage: image)))
                            .labelStyle(.iconOnly)
                    }
                    Image(uiImage: image).resizable().scaledToFill().frame(width: 52, height: 52).clipShape(RoundedRectangle(cornerRadius: 10))
                } else if let selected, let reference {
                    AIChatPhoto(thread: selected, picture: reference, compact: true)
                }
                Text(draw ? (picked == nil && reference == nil ? "生成图片" : "修改图片") : "看图追问")
                Spacer()
                Button("取消") { attach(nil) }.disabled(busy)
            }.font(.subheadline).padding(.horizontal)
        }
    }

    private func refresh() async throws { inbox = try await env.api.get(base + "/threads") }

    private func open(_ id: String?) async throws {
        if let id { rows = try await env.api.get(base + "/threads/" + id) }
        else { rows = [] }
        drafts[selected ?? "new"] = draft
        if selected != id {
            attach(rows.last?.status == "DONE" ? (rows.last?.outputImage ?? rows.last?.sourceImage) : nil)
        }
        selected = id
        draft = drafts[id ?? "new"] ?? ""
        editing = false
    }

    private func sync() {
        perform {
            try await refresh()
            let target = !didLoadThreads && selected == nil && draft.isEmpty ? inbox.threads.first?.threadId : selected
            try await open(target)
            didLoadThreads = true
        }
    }

    private func send(_ retry: AITurn?) {
        let prompt = retry?.prompt ?? draft.trimmingCharacters(in: .whitespacesAndNewlines)
        perform {
            let source = retry == nil ? reference : retry?.sourceImage
            let paint = draw && retry == nil
            if pending?.draw != paint || pending?.sourceImage != source || pending?.prompt != prompt || pending?.threadId != selected || pending?.retryOf != retry?.id {
                pending = AIRequest(id: UUID().uuidString.lowercased(), prompt: prompt, threadId: selected, retryOf: retry?.id, sourceImage: source, draw: paint)
            }
            guard let body = pending else { return }
            let turn: AITurn
            if retry == nil, let picked {
                var fields = ["id": body.id, "prompt": prompt, "draw": String(paint)]
                fields["threadId"] = selected
                let png = picked.first == 0x89
                let file = MultipartFile(field: "file", filename: png ? "chart.png" : "picture.jpg",
                                         mimeType: png ? "image/png" : "image/jpeg", data: picked)
                turn = try await env.api.upload(base + "/runs/picture", fields: fields, files: [file])
            } else {
                turn = try await env.api.post(base + "/runs", body: body)
            }
            if retry == nil { attach(turn.status == "DONE" ? (turn.outputImage ?? turn.sourceImage) : nil) }
            pending = nil
            selected = turn.threadId
            if !rows.contains(where: { $0.id == turn.id }) { rows.append(turn) }
            if retry == nil { drafts[body.threadId ?? "new"] = nil; draft = "" }
            try await refresh()
        }
    }

    private func voice() {
        perform {
            if recording {
                recording = false
                guard let data = mic.stop(), data.count > 44 else { warning = "没有录到声音"; return }
                let file = MultipartFile(field: "file", filename: "voice.wav", mimeType: "audio/wav", data: data)
                let result: AITranscript = try await env.api.upload("/ai/transcribe", files: [file])
                draft += result.text
            } else {
                try await mic.start()
                if Task.isCancelled { _ = mic.stop(); return }
                recording = true
            }
        }
    }
}

private struct AIChatPhoto: View {
    private struct Payload: Decodable { let dataUrl: String }
    @Environment(AppEnvironment.self) private var env
    let thread: String
    let picture: String
    var compact = false
    @State private var thumb: UIImage?
    @State private var large: UIImage?
    @State private var open = false
    @State private var failed = false

    var body: some View {
        Button {
            if thumb == nil { Task { await load(true) } }
            else { open = true }
        } label: {
            if let thumb {
                Image(uiImage: thumb).resizable().scaledToFit()
                    .frame(maxWidth: compact ? 64 : 280, maxHeight: compact ? 64 : 280)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            } else if failed { Text("重试加载图片") }
            else { ProgressView() }
        }
        .accessibilityLabel("查看图片")
        .task(id: picture) { thumb = nil; await load(true) }
        .sheet(isPresented: $open, onDismiss: { large = nil }) {
            NavigationStack {
                VStack {
                    if let image = large ?? thumb { Image(uiImage: image).resizable().scaledToFit() }
                    if let large {
                        let image = Image(uiImage: large)
                        ShareLink(item: image, preview: SharePreview("对话图片", image: image))
                    } else if failed { Button("重新加载大图") { Task { await load(false) } } }
                    else { ProgressView() }
                }.toolbar { Button("完成") { open = false } }
            }.task { await load(false) }
        }
    }

    private func load(_ preview: Bool) async {
        failed = false
        do {
            let response: Payload = try await env.api.get("/ai/workspace/threads/\(thread)/pictures/\(picture)",
                query: [URLQueryItem(name: "preview", value: String(preview))])
            guard !Task.isCancelled else { return }
            guard let raw = response.dataUrl.split(separator: ",").last,
                  let data = Data(base64Encoded: String(raw)), let image = UIImage(data: data)
            else { failed = true; return }
            if preview { thumb = image } else { large = image }
        } catch { if !Task.isCancelled { failed = true } }
    }
}
