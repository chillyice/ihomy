import Foundation
import SwiftUI

/// 对齐 Web utils/voiceRecord.js。只生成草稿，确认保存沿用账目编辑器。
struct BookVoiceDraft: Equatable {
    let type: String
    let amount: Double
    let category: String
    let note: String

    private static let categories = [
        ("工资", "工资|薪水|发薪|奖金|报销"),
        ("红包", "红包|份子|礼金"),
        ("餐饮", "饭|早餐|午饭|中饭|晚餐|夜宵|外卖|咖啡|奶茶|饮料|水果|菜|吃|食堂"),
        ("交通", "打车|地铁|公交|加油|停车|高铁|火车|机票|过路费|洗车"),
        ("水电燃气", "水费|电费|燃气|话费|宽带|物业费|取暖"),
        ("医疗", "医院|看病|挂号|药|体检|牙医"),
        ("教育", "学费|培训|课|书本|文具|补习"),
        ("娱乐", "电影|游戏|唱歌|门票|旅游|健身|演出"),
        ("家居", "家具|家电|房租|装修|日用|清洁"),
        ("购物", "买|购|衣服|鞋|包|超市|淘宝|京东|拼多多")
    ]

    private static func chineseAmount(_ input: String) -> Double? {
        let digits: [Character: Int] = [
            "零": 0, "〇": 0, "一": 1, "二": 2, "两": 2, "三": 3,
            "四": 4, "五": 5, "六": 6, "七": 7, "八": 8, "九": 9
        ]
        let units: [Character: Int] = ["十": 10, "百": 100, "千": 1000]
        var total = 0
        var digit = 0
        for char in input {
            if let value = digits[char] {
                digit = value
            } else if let unit = units[char] {
                total += max(1, digit) * unit
                digit = 0
            } else {
                return nil
            }
        }
        let value = total + digit
        return (1...9999).contains(value) ? Double(value) : nil
    }

    static func parse(_ raw: String) -> BookVoiceDraft? {
        let text = raw.folding(options: .widthInsensitive, locale: Locale(identifier: "zh_CN"))
            .replacingOccurrences(of: #"[,，、；;\s]+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let range = NSRange(text.startIndex..., in: text)
        let patterns = [
            #"(\d+(?:\.\d{1,2})?)\s*(块钱|块|元|圆|钱)?"#,
            #"([零〇一二两三四五六七八九十百千]+)\s*(块钱|块|元|圆|钱)"#
        ]
        var best: (amount: Double, range: Range<String.Index>, currency: Bool)?
        for (index, pattern) in patterns.enumerated() {
            guard let regex = try? NSRegularExpression(pattern: pattern) else { continue }
            for match in regex.matches(in: text, range: range) {
                guard let number = Range(match.range(at: 1), in: text),
                      let span = Range(match.range, in: text) else { continue }
                let token = String(text[number])
                guard let value = index == 0 ? Double(token) : chineseAmount(token),
                      value.isFinite, value > 0 else { continue }
                let currency = match.range(at: 2).location != NSNotFound
                if best?.currency == true && (!currency || index == 1) { continue }
                best = (value, span, currency)
            }
        }
        guard let best else { return nil }
        let income = text.range(of: "收入|收到|赚|工资|奖金|报销|退款", options: .regularExpression) != nil
        let category = categories.first { text.range(of: $0.1, options: .regularExpression) != nil }?.0 ?? "其他"
        let note = text.replacingCharacters(in: best.range, with: " ")
            .replacingOccurrences(of: #"^(帮我|给我|请|麻烦)?\s*(记一笔|记一下|记账|记录一下|记上)"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: "一共|总共|花了|花掉|付了|支付|付|支出|消费|用了|买了|买", with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines.union(.punctuationCharacters))
        return BookVoiceDraft(type: income ? "INCOME" : "EXPENSE", amount: best.amount,
                              category: category, note: String(note.prefix(50)))
    }
}

struct BookVoiceEntry: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase
    @FocusState private var focused: Bool
    @State private var phrase = ""
    @State private var errorText: String?
    @State private var recorder = WarmVoiceRecorder()
    @State private var working = false
    @State private var operation: Task<Void, Never>?
    let onFill: (BookVoiceDraft) -> Void

    var body: some View {
        let palette = env.theme.palette
        BookFormField(label: "说一句") {
            VStack(alignment: .leading, spacing: 8) {
                TextField("例如，午饭花了 25 元", text: $phrase, axis: .vertical)
                    .focused($focused)
                    .textFieldStyle(.roundedBorder)
                    .lineLimit(1...3)
                    .disabled(recorder.recording || working)
                Text("可用键盘听写。点“同意发送并识别”后，本次录音将经本站发送给家庭配置的语音服务，识别失败时可能转交备用服务。取消录音不会发送。")
                    .font(.footnote)
                    .foregroundStyle(palette.textSecondary)
                HStack(spacing: 10) {
                    Button(recorder.recording ? "同意发送并识别" : "录音") {
                        if recorder.recording { finish() } else { start() }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(working)
                    if recorder.recording {
                        Button("取消录音") { cancel() }
                    } else if working {
                        ProgressView()
                    } else {
                        Button("填入账目") { apply() }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                            .disabled(phrase.isEmpty)
                    }
                }
                if let errorText {
                    Text(errorText).font(.footnote).foregroundStyle(palette.warning)
                }
            }
        }
        .onAppear { focused = true }
        .onDisappear { cancel() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background { cancel() }
        }
    }

    private func apply() {
        guard let draft = BookVoiceDraft.parse(phrase) else {
            errorText = "没有识别到金额，请修改文字或手动填写"
            return
        }
        errorText = nil
        focused = false
        onFill(draft)
    }

    private func start() {
        guard !working, !recorder.recording else { return }
        focused = false
        errorText = nil
        working = true
        operation = Task {
            do {
                try await recorder.start()
                guard !Task.isCancelled else {
                    _ = recorder.stop()
                    return
                }
                working = false
                try await Task.sleep(nanoseconds: 30_000_000_000)
                guard !Task.isCancelled, recorder.recording else { return }
                _ = recorder.stop()
                errorText = "录音已超时，本次录音未发送"
            } catch {
                guard !Task.isCancelled else { return }
                working = false
                errorText = "麦克风不可用，可以使用键盘听写"
            }
        }
    }

    private func finish() {
        operation?.cancel()
        guard let data = recorder.stop(), !data.isEmpty, env.session.isLoggedIn else { return }
        let account = env.session.familyScopeKey
        working = true
        operation = Task {
            defer { working = false }
            guard !Task.isCancelled, env.session.familyScopeKey == account else { return }
            do {
                let response: ItemTranscribeResponse = try await env.api.upload(
                    "/ai/transcribe", fields: ["language": "zh"],
                    files: [MultipartFile(field: "file", filename: "voice.wav", mimeType: "audio/wav", data: data)]
                )
                guard !Task.isCancelled, env.session.familyScopeKey == account else { return }
                phrase = response.text ?? ""
                apply()
            } catch {
                if !Task.isCancelled { errorText = "语音识别失败，请重试或用键盘听写" }
            }
        }
    }

    private func cancel() {
        operation?.cancel()
        working = false
        if recorder.recording { _ = recorder.stop() }
    }
}
