import AVFoundation
import Foundation
import SwiftUI

// MARK: - 文案(逐条对齐 frontend/src/i18n/assistant/{zh-CN,en}.js)

enum AssistantLanguage: Equatable {
    case zh
    case en

    init(localeIdentifier: String) {
        self = localeIdentifier.lowercased().hasPrefix("en") ? .en : .zh
    }
}

enum AssistantCopy {
    private static let zh: [String: String] = [
        "title": "AI 助手",
        "ready": "已就绪",
        "unavailable": "暂不可用",
        "pending": "待确认操作",
        "thinking": "正在思考…",
        "loading": "正在读取对话…",
        "older": "查看更早的消息",
        "placeholder": "和助手说点什么…",
        "send": "发送",
        "confirm": "确认执行",
        "cancel": "取消",
        "clear": "清空对话",
        "clearPrompt": "清空你在本家庭的助手对话和待确认操作？已经保存的内容会保留。",
        "reload": "重新加载",
        "open": "打开",
        "private": "仅自己可见",
        "family": "本家庭可见",
        "audience": "谁可以看",
        "emptyResult": "没有找到相关内容",
        "noAsr": "家庭尚未配置语音识别，可以继续打字。",
        "micFailed": "无法使用麦克风，请检查话筒权限或继续打字。",
        "noSpeech": "没能识别这段语音，请重试或继续打字。",
        "holdHint": "点按打开聊天，长按对助手说话，松手即发送",
        "voice.idle": "语音输入",
        "voice.starting": "正在打开麦克风…",
        "voice.recording": "正在录音，点按结束",
        "voice.transcribing": "正在转写…",
        "states.PENDING": "待确认",
        "states.DONE": "已完成",
        "states.FAILED": "未完成",
        "states.CANCELLED": "已取消",
        "suggestions.schedule": "今天有什么安排？",
        "suggestions.plan": "这周有什么计划？",
        "suggestions.reminder": "明天早上九点提醒我交作业",
        "suggestions.item": "我的身份证放在哪里？",
        "suggestions.diary": "帮我找上周写的日记",
        "tools.get_schedule": "查看日程",
        "tools.find_item": "寻找物品",
        "tools.list_family_members": "查看家庭成员",
        "tools.search_content": "搜索家庭内容",
        "tools.get_page_context": "查看当前页面",
        "tools.open_page": "打开功能",
        "tools.create_reminder": "新建提醒",
        "tools.create_diary": "写日记",
        "tools.create_blog": "写博客草稿",
        "tools.create_book_record": "记一笔账",
        "tools.create_wish": "添加愿望",
        "tools.notify_family": "通知家人",
        "tools.put_item": "登记物品位置",
        "tools.get_plans": "查看计划",
        "tools.list_anniversaries": "查看纪念日",
        "tools.list_tasks": "查看家庭任务",
        "tools.get_book_summary": "查看账本概览",
        "tools.list_book_records": "查看账本明细",
        "tools.list_library": "查看电子书",
        "tools.list_videos": "查看影片",
        "tools.list_music": "查看音乐",
        "tools.list_announcements": "查看家庭公告",
        "tools.search_recipes": "查看菜谱",
        "tools.list_iot_devices": "查看智能设备",
        "tools.get_health_summary": "查看健康摘要",
        "tools.get_points": "查看积分",
        "tools.list_family_tree": "查看家谱",
        "tools.create_plan": "新建计划",
        "tools.add_plan_task": "添加计划子任务",
        "tools.create_task": "发布家庭任务",
        "tools.create_anniversary": "新建纪念日",
        "tools.create_recipe": "新建菜谱",
        "tools.task_action": "推进家庭任务",
        "tools.update_reading_status": "更新阅读状态",
        "tools.iot_control": "控制智能设备",
        "tools.redeem_points": "兑换积分商品",
        "tools.check_in": "每日签到",
        "tools.take_item": "取出库存物品",
    ]

    private static let en: [String: String] = [
        "title": "AI assistant",
        "ready": "Ready",
        "unavailable": "Unavailable",
        "pending": "Actions awaiting confirmation",
        "thinking": "Thinking…",
        "loading": "Loading conversation…",
        "older": "Earlier messages",
        "placeholder": "Message your assistant…",
        "send": "Send",
        "confirm": "Confirm",
        "cancel": "Cancel",
        "clear": "Clear conversation",
        "clearPrompt": "Clear your assistant conversation and pending actions in this family? Items you have already saved will be kept.",
        "reload": "Reload",
        "open": "Open",
        "private": "Only me",
        "family": "My family",
        "audience": "Who can see this",
        "emptyResult": "No matching items",
        "noAsr": "Voice recognition has not been configured for this family. You can still type.",
        "micFailed": "Cannot access your microphone. Check its permissions or type your message.",
        "noSpeech": "Could not transcribe that recording. Try again or type your message.",
        "holdHint": "Tap to open chat. Hold to speak to your assistant, and it sends when you let go.",
        "voice.idle": "Voice input",
        "voice.starting": "Opening microphone…",
        "voice.recording": "Recording, tap to finish",
        "voice.transcribing": "Transcribing…",
        "states.PENDING": "Pending",
        "states.DONE": "Completed",
        "states.FAILED": "Failed",
        "states.CANCELLED": "Cancelled",
        "suggestions.schedule": "What’s on today?",
        "suggestions.plan": "What plans are there this week?",
        "suggestions.reminder": "Remind me to hand in my homework at nine tomorrow morning",
        "suggestions.item": "Where did I put my ID?",
        "suggestions.diary": "Find my diary entries from last week",
        "tools.get_schedule": "View schedule",
        "tools.find_item": "Find an item",
        "tools.list_family_members": "View family members",
        "tools.search_content": "Search family content",
        "tools.get_page_context": "View current page",
        "tools.open_page": "Open page",
        "tools.create_reminder": "Create reminder",
        "tools.create_diary": "Write diary entry",
        "tools.create_blog": "Draft blog post",
        "tools.create_book_record": "Add ledger entry",
        "tools.create_wish": "Add wish",
        "tools.notify_family": "Notify family",
        "tools.put_item": "Save item location",
        "tools.get_plans": "View plans",
        "tools.list_anniversaries": "View anniversaries",
        "tools.list_tasks": "View family tasks",
        "tools.get_book_summary": "View ledger summary",
        "tools.list_book_records": "View ledger entries",
        "tools.list_library": "View books",
        "tools.list_videos": "View videos",
        "tools.list_music": "View music",
        "tools.list_announcements": "View announcements",
        "tools.search_recipes": "View recipes",
        "tools.list_iot_devices": "View smart devices",
        "tools.get_health_summary": "View health summary",
        "tools.get_points": "View points",
        "tools.list_family_tree": "View family tree",
        "tools.create_plan": "Create plan",
        "tools.add_plan_task": "Add plan task",
        "tools.create_task": "Post family task",
        "tools.create_anniversary": "Create anniversary",
        "tools.create_recipe": "Create recipe",
        "tools.task_action": "Update task",
        "tools.update_reading_status": "Update reading status",
        "tools.iot_control": "Control device",
        "tools.redeem_points": "Redeem points",
        "tools.check_in": "Daily check-in",
        "tools.take_item": "Take from stock",
    ]

    static func t(_ key: String, _ language: AssistantLanguage) -> String {
        (language == .en ? en : zh)[key] ?? key
    }

    static func tool(_ name: String, _ language: AssistantLanguage) -> String {
        let key = "tools." + name
        let value = t(key, language)
        return value == key ? name : value
    }

    static func state(_ status: String?, _ language: AssistantLanguage) -> String {
        guard let status, !status.isEmpty else { return status ?? "" }
        let key = "states." + status
        let value = t(key, language)
        return value == key ? status : value
    }

    static func voice(_ state: AssistantVoiceState, _ language: AssistantLanguage) -> String {
        t("voice." + state.rawValue, language)
    }

    static func suggestionKeys(role: String?) -> [String] {
        role == "GUEST" ? ["schedule", "item", "diary"] : ["schedule", "plan", "reminder", "item", "diary"]
    }

    static func suggestion(_ key: String, _ language: AssistantLanguage) -> String {
        t("suggestions." + key, language)
    }

    /// Web 顶部 `nav.*` 仅这些键存在;其余页面名回落 `tools.open_page`("打开功能")。
    static func openPage(_ page: String, _ language: AssistantLanguage) -> String {
        let nav: [String: (zh: String, en: String)] = [
            "home": ("首页", "Home"),
            "logout": ("退出登录", "Log out"),
            "settings": ("设置", "Settings"),
            "notifications": ("通知", "Notifications"),
            "allRead": ("全部已读", "Mark all read"),
            "noNotification": ("暂无通知", "No notifications"),
            "switchFamily": ("切换家庭", "Switch family"),
        ]
        if let label = nav[page] {
            return language == .en ? label.en : label.zh
        }
        return tool("open_page", language)
    }
}

// MARK: - 宽松 JSON 读取(复用 OpsJSON)

enum AssistantJSON {
    static func numberText(_ value: Double) -> String {
        if value.rounded() == value, abs(value) < 9_007_199_254_740_992 {
            return String(Int64(value))
        }
        return String(value)
    }

    /// 标量转字符串;对象/数组/null 返回 nil。
    static func scalarText(_ value: OpsJSON?) -> String? {
        guard let value else { return nil }
        switch value {
        case .null:
            return nil
        case let .string(text):
            return text
        case let .number(number):
            return numberText(number)
        case let .bool(flag):
            return flag ? "true" : "false"
        case .array, .object:
            return nil
        }
    }

    /// 对应 JS 真值判断,字符串化后用于展示/过滤。
    static func truthy(_ value: OpsJSON?) -> String? {
        guard let value else { return nil }
        switch value {
        case .null:
            return nil
        case let .string(text):
            return text.isEmpty ? nil : text
        case let .number(number):
            return number == 0 ? nil : numberText(number)
        case let .bool(flag):
            return flag ? "true" : nil
        case let .array(items):
            return items.isEmpty ? nil : ""
        case .object:
            return nil
        }
    }

    static func isTruthy(_ value: OpsJSON?) -> Bool {
        switch value {
        case .none, .null?:
            return false
        case let .bool(flag)?:
            return flag
        case let .number(number)?:
            return number != 0
        case let .string(text)?:
            return !text.isEmpty
        case .array?, .object?:
            return true
        }
    }

    static func string(_ value: OpsJSON?) -> String? {
        scalarText(value)
    }

    /// 稳定 key,用于工具调用列表 identity。
    static func key(_ value: OpsJSON?) -> String {
        guard let value else { return "" }
        switch value {
        case .null:
            return "null"
        case let .bool(flag):
            return flag ? "true" : "false"
        case let .number(number):
            return numberText(number)
        case let .string(text):
            return text
        case let .array(items):
            return "[" + items.map { key($0) }.joined(separator: ",") + "]"
        case let .object(object):
            return "{" + object.keys.sorted().map { "\($0):\(key(object[$0]))" }.joined(separator: ",") + "}"
        }
    }
}

// MARK: - 工具轨迹内容(对应 Web `runLists` / `runFields` / `itemLabel`)

struct AssistantRunListSection: Identifiable {
    let section: String
    let rows: [OpsJSON]
    var id: String { section }
}

struct AssistantRunContent {
    let reply: String?
    let summary: String?
    let lists: [AssistantRunListSection]
    let fields: [(key: String, value: String)]

    static let listKeys = [
        "items", "matches", "plans", "reminders", "undated", "events",
        "tracks", "playlists", "albums", "products", "accounts", "todayRecommend",
    ]
    static let hiddenFieldKeys: Set<String> = ["reply", "summary", "error", "path", "page"]

    init(result: OpsJSON?) {
        let reply = AssistantJSON.truthy(result?["reply"])
        let summary = AssistantJSON.truthy(result?["summary"])
        var lists: [AssistantRunListSection] = []
        if case let .object(object)? = result {
            for keyword in Self.listKeys {
                if let value = object[keyword], case let .array(rows) = value, !rows.isEmpty {
                    lists.append(AssistantRunListSection(section: keyword, rows: rows))
                }
            }
        }
        var fields: [(key: String, value: String)] = []
        if case let .object(object)? = result {
            for keyword in object.keys.sorted() {
                guard fields.count < 12 else { break }
                guard !Self.hiddenFieldKeys.contains(keyword), let value = object[keyword] else { continue }
                if let text = AssistantJSON.scalarText(value) {
                    fields.append((key: keyword, value: text))
                }
            }
        }
        self.reply = reply
        self.summary = summary
        self.lists = lists
        self.fields = fields
    }

    var isEmpty: Bool {
        reply == nil && summary == nil && lists.isEmpty && fields.isEmpty
    }
}

enum AssistantRun {
    static func itemLabel(_ item: OpsJSON) -> String {
        switch item {
        case .null:
            return ""
        case let .object(object):
            let parts: [String?] = [
                AssistantJSON.truthy(object["date"]),
                AssistantJSON.truthy(object["next"]),
                AssistantJSON.truthy(object["time"]),
                AssistantJSON.truthy(object["remindTime"]),
                AssistantJSON.truthy(object["title"]) ?? AssistantJSON.truthy(object["name"]),
                AssistantJSON.truthy(object["author"]) ?? AssistantJSON.truthy(object["artist"]),
                AssistantJSON.truthy(object["room"]),
                AssistantJSON.truthy(object["year"]),
                AssistantJSON.truthy(object["location"]),
            ]
            return parts.compactMap { $0 }.joined(separator: " · ")
        default:
            return AssistantJSON.scalarText(item) ?? ""
        }
    }
}

// MARK: - 安全路径与原生跳转(对齐 assistantNavigation.js + featureGates.js)

enum AssistantPathGuard {
    private static let pathPattern = #"^/[a-z\d/-]+(?:\?[a-zA-Z0-9_=&-]+)?$"#
    private static let detailPattern = #"^/(?:blog/\d+|album/\d+|blog/edit/\d+|diary/(?:book|edit)/\d+)$"#

    /// `NAV_PATHS` 去掉 ops / health / vault。
    private static let modules: Set<String> = [
        "/blog", "/diary", "/album", "/anniversary", "/cinema", "/music", "/member",
        "/points", "/achievements", "/task", "/reminder", "/plan", "/wish", "/book",
        "/chat", "/tree", "/item", "/kitchen", "/library", "/settings", "/storage/files", "/tools",
        "/games", "/iot", "/help", "/announcement", "/recycle",
    ]

    private static let childAllowed: [String] = [
        "/", "/home", "/blog", "/diary", "/album", "/library", "/cinema", "/music",
        "/games", "/weather", "/help", "/points", "/achievements", "/login",
        "/reset-password", "/app",
    ]

    /// 功能开关 id 与路径前缀(对应 Web `pathIndex`,按路径长度倒序匹配)。
    /// `achievement` 的 id 是模块 code,路径是 `/achievements`。
    private static let gateRows: [(id: String, path: String)] = [
        ("blog", "/blog"),
        ("diary", "/diary"),
        ("album", "/album"),
        ("anniversary", "/anniversary"),
        ("cinema", "/cinema"),
        ("music", "/music"),
        ("member", "/member"),
        ("points", "/points"),
        ("achievement", "/achievements"),
        ("task", "/task"),
        ("reminder", "/reminder"),
        ("plan", "/plan"),
        ("wish", "/wish"),
        ("book", "/book"),
        ("chat", "/chat"),
        ("tree", "/tree"),
        ("item", "/item"),
        ("kitchen", "/kitchen"),
        ("library", "/library"),
        ("storage", "/storage/files"),
        ("tools", "/tools"),
        ("games", "/games"),
        ("vault", "/vault"),
        ("health", "/health"),
        ("iot", "/iot"),
        ("help", "/help"),
        ("weather", "/weather"),
        ("announcement", "/announcement"),
        ("recycle", "/recycle"),
    ].sorted { $0.path.count > $1.path.count }

    @MainActor
    static func safePath(_ raw: String?, env: AppEnvironment) -> String {
        let userId = env.session.user?.id
        return safePath(raw, userId: userId, mode: WarmFeatureGateVisibility.displayMode(userId: userId))
    }

    static func safePath(_ raw: String?, userId: Int64?, mode: String? = nil) -> String {
        guard let raw, !raw.isEmpty, raw.range(of: pathPattern, options: .regularExpression) != nil else {
            return ""
        }
        let base = raw.components(separatedBy: "?").first ?? raw
        guard modules.contains(base) || base.range(of: detailPattern, options: .regularExpression) != nil else {
            return ""
        }
        if isHidden(base: base, userId: userId) {
            return ""
        }
        let displayMode = mode ?? WarmFeatureGateVisibility.displayMode(userId: userId)
        if displayMode == "child" {
            let allowed = childAllowed.contains { base == $0 || base.hasPrefix($0 + "/") }
            if !allowed { return "" }
        }
        return raw
    }

    private static func isHidden(base: String, userId: Int64?) -> Bool {
        guard let row = gateRows.first(where: { base == $0.path || base.hasPrefix($0.path + "/") }) else {
            return false
        }
        return !WarmFeatureGateVisibility.isVisible(featureId: row.id, userId: userId)
    }
}

@MainActor
enum AssistantNavigation {
    static func open(_ rawPath: String, env: AppEnvironment) {
        let path = AssistantPathGuard.safePath(rawPath, env: env)
        guard !path.isEmpty else { return }
        let base = path.components(separatedBy: "?").first ?? path

        // Web `/plan?tab=anniversary` 与 `/member?tab=tree` 在原生是独立页面。
        if base == "/plan" || base == "/schedule" || base == "/calendar" {
            if path.contains("tab=anniversary") {
                env.router.open(.anniversary)
                return
            }
        }
        if base == "/member" || base == "/members" || base == "/tree" {
            if base == "/tree" || path.contains("tab=tree") {
                env.router.open(.tree)
                return
            }
        }
        env.handle(link: path)
    }
}

// MARK: - 语音录制(16k/16bit/mono WAV,与暖居浮球一致)

@MainActor
final class AssistantVoiceRecorder {
    private var recorder: AVAudioRecorder?
    private var url: URL?

    func start() async throws {
        let granted: Bool = await withCheckedContinuation { continuation in
            AVAudioSession.sharedInstance().requestRecordPermission { allowed in
                continuation.resume(returning: allowed)
            }
        }
        guard granted else {
            throw NSError(
                domain: "ihomy.assistant.voice",
                code: 1,
                userInfo: [NSLocalizedDescriptionKey: "麦克风权限未开启"]
            )
        }
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker])
        try session.setActive(true)
        let target = FileManager.default.temporaryDirectory
            .appendingPathComponent("ihomy-assistant-voice-\(UUID().uuidString).wav")
        let settings: [String: Any] = [
            AVFormatIDKey: Int(kAudioFormatLinearPCM),
            AVSampleRateKey: 16000.0,
            AVNumberOfChannelsKey: 1,
            AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false,
        ]
        let next: AVAudioRecorder
        do {
            next = try AVAudioRecorder(url: target, settings: settings)
        } catch {
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
            throw error
        }
        _ = next.prepareToRecord()
        guard next.record() else {
            next.stop()
            try? FileManager.default.removeItem(at: target)
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
            throw NSError(
                domain: "ihomy.assistant.voice",
                code: 2,
                userInfo: [NSLocalizedDescriptionKey: "录音启动失败"]
            )
        }
        recorder = next
        url = target
    }

    @discardableResult
    func stop() -> Data? {
        guard let recorder else { return nil }
        recorder.stop()
        let target = url
        self.recorder = nil
        url = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        guard let target else { return nil }
        let data = try? Data(contentsOf: target)
        try? FileManager.default.removeItem(at: target)
        return data
    }
}

// MARK: - 紧凑 Markdown(复用博客解析/消毒/内联渲染;proseOnly 忽略图片与分隔线)

/// Web `proseOnly` 清洗会移除 `<a>` 标签,这里同步去掉链接属性,避免助手回复里出现可点外链;
/// 非暖居主题的 `accent` 为 `.clear`,内联代码与链接文字改用品牌色,防止文字不可见。
private func assistantMarkdownInline(
    _ text: String,
    fontSize: CGFloat,
    palette: ThemePalette,
    bold: Bool = false,
    tint: Color? = nil
) -> AttributedString {
    let rendered = BlogMarkdownInline.render(text, fontSize: fontSize, palette: palette, bold: bold)
    var cleaned = rendered
    for run in cleaned.runs where run.link != nil {
        cleaned[run.range].link = nil
        cleaned[run.range].underlineStyle = nil
        cleaned[run.range].foregroundColor = palette.text
    }
    if let tint {
        for run in cleaned.runs {
            cleaned[run.range].foregroundColor = tint
        }
    }
    return cleaned
}

struct AssistantMarkdownView: View {
    let content: String
    let palette: ThemePalette

    private var markdownPalette: ThemePalette {
        var adjusted = palette
        if !adjusted.isWarm { adjusted.accent = adjusted.brand }
        return adjusted
    }

    var body: some View {
        let rendered = BlogMarkdownParser.parse(content).blocks
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(rendered.enumerated()), id: \.offset) { pair in
                blockView(pair.element)
            }
        }
    }

    @ViewBuilder
    private func blockView(_ block: BlogMarkdownBlock) -> some View {
        switch block {
        case let .heading(_, level, text):
            let size: CGFloat = level <= 2 ? 16 : (level == 3 ? 14 : 13)
            Text(assistantMarkdownInline(text, fontSize: size, palette: markdownPalette, bold: true))
                .font(.system(size: size, weight: level <= 3 ? .semibold : .medium))
                .foregroundStyle(palette.text)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
        case let .paragraph(text):
            Text(assistantMarkdownInline(text, fontSize: 13, palette: markdownPalette))
                .lineSpacing(4)
                .fixedSize(horizontal: false, vertical: true)
        case let .list(_, items):
            VStack(alignment: .leading, spacing: 2) {
                ForEach(Array(items.enumerated()), id: \.offset) { pair in
                    AssistantMarkdownListRow(item: pair.element, palette: markdownPalette)
                }
            }
        case let .quote(text):
            HStack(alignment: .top, spacing: 8) {
                RoundedRectangle(cornerRadius: 1.5, style: .continuous)
                    .fill(palette.brand.opacity(0.72))
                    .frame(width: 3)
                Text(
                    assistantMarkdownInline(
                        text,
                        fontSize: 13,
                        palette: markdownPalette,
                        tint: palette.textSecondary
                    )
                )
                .lineSpacing(4)
                .fixedSize(horizontal: false, vertical: true)
            }
            .fixedSize(horizontal: false, vertical: true)
        case let .code(_, code):
            Text(code)
                .font(.system(size: 12, design: .monospaced))
                .foregroundStyle(palette.text)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
                .padding(8)
                .background(
                    palette.backgroundSecondary.opacity(palette.isWarm ? 0.9 : 0.55),
                    in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                )
        case let .table(headers, rows):
            AssistantMarkdownTable(headers: headers, rows: rows, palette: markdownPalette)
        case .image, .rule:
            EmptyView()
        }
    }
}

private struct AssistantMarkdownListRow: View {
    let item: BlogListItem
    let palette: ThemePalette

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Text(item.ordered ? "\(item.index)." : "•")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .frame(minWidth: 14, alignment: .trailing)
            Text(assistantMarkdownInline(item.text, fontSize: 13, palette: palette))
                .lineSpacing(4)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.leading, CGFloat(max(0, item.level)) * 12)
    }
}

private struct AssistantMarkdownTable: View {
    let headers: [String]
    let rows: [[String]]
    let palette: ThemePalette

    private var columnCount: Int {
        max(headers.count, rows.map { $0.count }.max() ?? 0)
    }

    private var widths: [CGFloat] {
        guard columnCount > 0 else { return [] }
        return (0..<columnCount).map { column in
            var maxLength = headers.indices.contains(column) ? headers[column].count : 0
            for row in rows where row.indices.contains(column) {
                maxLength = max(maxLength, row[column].count)
            }
            return min(180, max(64, CGFloat(maxLength) * 11 + 24))
        }
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: true) {
            VStack(alignment: .leading, spacing: 0) {
                if !headers.isEmpty {
                    rowView(headers, header: true)
                }
                ForEach(rows.indices, id: \.self) { index in
                    rowView(rows[index], header: false)
                }
            }
            .overlay(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
    }

    private func rowView(_ cells: [String], header: Bool) -> some View {
        HStack(alignment: .top, spacing: 0) {
            ForEach(widths.indices, id: \.self) { column in
                Text(
                    assistantMarkdownInline(
                        column < cells.count ? cells[column] : "",
                        fontSize: 12,
                        palette: palette,
                        bold: header
                    )
                )
                .lineSpacing(2)
                .fixedSize(horizontal: false, vertical: true)
                .frame(width: max(40, widths[column] - 16), alignment: .leading)
                .padding(.vertical, 5)
                .padding(.horizontal, 8)
                .overlay(alignment: .trailing) {
                    if column < widths.count - 1 {
                        Rectangle()
                            .fill(palette.border)
                            .frame(width: 1)
                    }
                }
            }
        }
        .background(header ? palette.backgroundSecondary.opacity(0.55) : Color.clear)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
    }
}
