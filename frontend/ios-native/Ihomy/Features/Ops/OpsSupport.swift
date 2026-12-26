import SwiftUI
import UIKit

// MARK: - 动态 JSON

/// 运维接口大量返回 Map / IPage / 聚合行,统一用动态 JSON 解码,避免字段缺失导致整页失败。
enum OpsJSON: Codable, Equatable {
    case null
    case bool(Bool)
    case number(Double)
    case string(String)
    case array([OpsJSON])
    case object([String: OpsJSON])

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let value = try? container.decode(Bool.self) {
            self = .bool(value)
        } else if let value = try? container.decode(Double.self) {
            self = .number(value)
        } else if let value = try? container.decode(String.self) {
            self = .string(value)
        } else if let value = try? container.decode([OpsJSON].self) {
            self = .array(value)
        } else if let value = try? container.decode([String: OpsJSON].self) {
            self = .object(value)
        } else {
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Unsupported JSON value")
        }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .null: try container.encodeNil()
        case let .bool(value): try container.encode(value)
        case let .number(value):
            if value.rounded() == value, abs(value) < 9_007_199_254_740_992 {
                try container.encode(Int64(value))
            } else {
                try container.encode(value)
            }
        case let .string(value): try container.encode(value)
        case let .array(value): try container.encode(value)
        case let .object(value): try container.encode(value)
        }
    }

    static func of(_ value: String?) -> OpsJSON { value.map { .string($0) } ?? .null }
    static func of(_ value: Int?) -> OpsJSON { value.map { .number(Double($0)) } ?? .null }
    static func of(_ value: Double?) -> OpsJSON { value.map { .number($0) } ?? .null }
    static func of(_ value: Bool?) -> OpsJSON { value.map { .bool($0) } ?? .null }
    static func strings(_ values: [String]) -> OpsJSON { .array(values.map { .string($0) }) }

    subscript(_ key: String) -> OpsJSON {
        if case let .object(object) = self { return object[key] ?? .null }
        return .null
    }

    var string: String? {
        switch self {
        case let .string(value): return value
        case let .number(value):
            if value.rounded() == value { return String(Int64(value)) }
            return String(value)
        case let .bool(value): return value ? "true" : "false"
        default: return nil
        }
    }

    var stringValue: String { string ?? "" }
    var int: Int? {
        switch self {
        case let .number(value): return Int(value)
        case let .string(value): return Int(value)
        case let .bool(value): return value ? 1 : 0
        default: return nil
        }
    }
    var intValue: Int { int ?? 0 }
    var double: Double? {
        switch self {
        case let .number(value): return value
        case let .string(value): return Double(value)
        default: return nil
        }
    }
    var doubleValue: Double { double ?? 0 }
    var bool: Bool? {
        switch self {
        case let .bool(value): return value
        case let .number(value): return value != 0
        case let .string(value):
            if value == "true" || value == "1" { return true }
            if value == "false" || value == "0" { return false }
            return nil
        default: return nil
        }
    }
    var array: [OpsJSON] {
        if case let .array(value) = self { return value }
        return []
    }
    var object: [String: OpsJSON] {
        if case let .object(value) = self { return value }
        return [:]
    }
    var isNull: Bool {
        if case .null = self { return true }
        return false
    }
    var exists: Bool { !isNull }

    func str(_ key: String) -> String? { self[key].string }
    func strOrEmpty(_ key: String) -> String { self[key].string ?? "" }
    func int(_ key: String) -> Int? { self[key].int }
    func intOrZero(_ key: String) -> Int { self[key].int ?? 0 }
    func double(_ key: String) -> Double? { self[key].double }
    func doubleOrZero(_ key: String) -> Double { self[key].double ?? 0 }
    func bool(_ key: String) -> Bool? { self[key].bool }
    func boolOrFalse(_ key: String) -> Bool { self[key].bool ?? false }
    func arr(_ key: String) -> [OpsJSON] { self[key].array }
    func obj(_ key: String) -> OpsJSON { self[key] }
    func has(_ key: String) -> Bool {
        if case let .object(object) = self { return object[key] != nil && !(object[key]?.isNull ?? true) }
        return false
    }
}

/// MyBatis-Plus IPage 兼容包装。
struct OpsPage {
    let records: [OpsJSON]
    let total: Int
    let current: Int
    let size: Int
    let pages: Int

    init(_ json: OpsJSON) {
        records = json.arr("records")
        total = json.int("total") ?? records.count
        current = json.int("current") ?? 1
        size = json.int("size") ?? max(records.count, 1)
        pages = json.int("pages") ?? max(1, Int(ceil(Double(total) / Double(max(size, 1)))))
    }

    static let empty = OpsPage(.object(["records": .array([]), "total": .number(0), "current": .number(1), "size": .number(20), "pages": .number(0)]))
}

struct OpsListResult {
    let records: [OpsJSON]
    let total: Int
    let current: Int
    let size: Int
    let pages: Int
}

// MARK: - 接口层

@MainActor
struct OpsAPI {
    let env: AppEnvironment

    private func queryItems(_ query: [String: String]) -> [URLQueryItem] {
        query.compactMap { key, value in
            guard !value.isEmpty else { return nil }
            return URLQueryItem(name: key, value: value)
        }.sorted { $0.name < $1.name }
    }

    func get(_ path: String, query: [String: String] = [:]) async throws -> OpsJSON {
        try await env.api.get(path, query: queryItems(query))
    }

    func list(_ path: String, query: [String: String] = [:]) async throws -> [OpsJSON] {
        let value: OpsJSON = try await env.api.get(path, query: queryItems(query))
        return value.array
    }

    func page(_ path: String, query: [String: String] = [:]) async throws -> OpsPage {
        let value: OpsJSON = try await env.api.get(path, query: queryItems(query))
        return OpsPage(value)
    }

    func post(_ path: String, body: OpsJSON = .object([:]), query: [String: String] = [:]) async throws -> OpsJSON {
        try await env.api.post(path, query: queryItems(query), body: body)
    }

    func postVoid(_ path: String, body: OpsJSON = .object([:]), query: [String: String] = [:]) async throws {
        try await env.api.postVoid(path, query: queryItems(query), body: body)
    }

    func put(_ path: String, body: OpsJSON = .object([:]), query: [String: String] = [:]) async throws -> OpsJSON {
        try await env.api.put(path, query: queryItems(query), body: body)
    }

    func putVoid(_ path: String, body: OpsJSON = .object([:]), query: [String: String] = [:]) async throws {
        try await env.api.putVoid(path, query: queryItems(query), body: body)
    }

    func deleteVoid(_ path: String, query: [String: String] = [:]) async throws {
        try await env.api.deleteVoid(path, query: queryItems(query))
    }

    /// 下载备份 zip 等二进制 GET 响应,401 时续期重放一次。
    func rawGet(_ path: String, query: [String: String] = [:]) async throws -> Data {
        let trimmed = path.hasPrefix("/") ? String(path.dropFirst()) : path
        guard var components = URLComponents(url: env.http.baseURL.appendingPathComponent(trimmed), resolvingAgainstBaseURL: false) else {
            throw APIError.invalidURL
        }
        let items = queryItems(query)
        if !items.isEmpty { components.queryItems = items }
        guard let url = components.url else { throw APIError.invalidURL }

        guard let sentToken = await env.session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            return try await rawData(url: url, token: sentToken)
        } catch let error as APIError where error.isUnauthorized {
            guard let renewed = await env.session.refreshAfterUnauthorized(sentToken: sentToken) else { throw error }
            return try await rawData(url: url, token: renewed)
        }
    }

    private func rawData(url: URL, token: String) async throws -> Data {
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.timeoutInterval = 300
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        let (data, response): (Data, URLResponse)
        do {
            (data, response) = try await env.http.urlSession.data(for: request)
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }
        guard (200..<300).contains(http.statusCode) else {
            if let envelope = try? JSONDecoder().decode(APIEnvelope<EmptyData>.self, from: data), envelope.code != 0 {
                throw APIError.business(code: envelope.code, message: (envelope.message?.isEmpty == false) ? envelope.message! : "请求失败(\(envelope.code))")
            }
            throw APIError.http(status: http.statusCode, message: nil)
        }
        return data
    }
}

// MARK: - 格式化

enum OpsFormat {
    static func bytes(_ bytes: Double?) -> String {
        guard let bytes, bytes.isFinite, bytes > 0 else { return "0 B" }
        if bytes < 1024 { return "\(Int(bytes.rounded())) B" }
        let kb = bytes / 1024
        if kb < 1024 { return String(format: "%.1f KB", kb) }
        let mb = kb / 1024
        if mb < 1024 { return String(format: "%.1f MB", mb) }
        return String(format: "%.2f GB", mb / 1024)
    }

    static func bytes(_ bytes: Int?) -> String { self.bytes(bytes.map(Double.init)) }
    static func bytes(_ bytes: Double) -> String { self.bytes(Optional(bytes)) }

    static func mb(_ bytes: Double?) -> Int {
        guard let bytes, bytes.isFinite else { return 0 }
        return Int((bytes / 1024 / 1024).rounded())
    }
    static func mb(_ bytes: Int?) -> Int { mb(bytes.map(Double.init)) }

    static func duration(_ ms: Double?) -> String {
        guard let ms, ms.isFinite, ms > 0 else { return "—" }
        let sec = Int((ms / 1000).rounded())
        if sec < 60 { return "\(sec) 秒" }
        let minutes = sec / 60
        let seconds = sec % 60
        if minutes < 60 { return "\(minutes) 分 \(seconds) 秒" }
        return "\(minutes / 60) 小时 \(minutes % 60) 分"
    }
    static func duration(_ ms: Int?) -> String { duration(ms.map(Double.init)) }

    static func number(_ value: Double) -> String {
        if value.rounded() == value { return String(Int64(value)) }
        return String(format: "%.1f", value)
    }
    static func number(_ value: Double?) -> String {
        guard let value else { return "—" }
        return number(value)
    }

    static func pct(_ value: Double?) -> String {
        guard let value else { return "—" }
        return "\(number(value))%"
    }

    static func ms(_ value: Double?) -> String {
        guard let value else { return "—" }
        if value < 1000 { return "\(Int(value.rounded())) ms" }
        return String(format: "%.1f s", value / 1000)
    }
    static func ms(_ value: Int?) -> String { ms(value.map(Double.init)) }

    static func load(_ value: Double?) -> String {
        guard let value, value >= 0 else { return "N/A" }
        return String(format: "%.2f", value)
    }

    static func uptime(_ seconds: Double?) -> String {
        guard let seconds, seconds > 0 else { return "N/A" }
        let total = Int(seconds)
        let days = total / 86400
        let hours = (total % 86400) / 3600
        let minutes = (total % 3600) / 60
        return "\(days)天\(hours)小时\(minutes)分"
    }

    /// 归一化成 "yyyy-MM-dd HH:mm:ss",便于日志/明细展示。
    static func dateTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "—" }
        var text = raw.replacingOccurrences(of: "T", with: " ")
        if let dot = text.firstIndex(of: ".") { text = String(text[..<dot]) }
        if let plus = text.firstIndex(of: "+") { text = String(text[..<plus]) }
        if text.hasSuffix("Z") { text.removeLast() }
        if text.count >= 19 { return String(text.prefix(19)) }
        if text.count >= 16 { return text + ":00" }
        return text
    }

    static func shortDateTime(_ raw: String?) -> String {
        let full = dateTime(raw)
        return full == "—" ? full : String(full.prefix(16))
    }

    static func dateOnly(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        return String(raw.replacingOccurrences(of: "T", with: " ").prefix(10))
    }

    static func clock(_ raw: String?) -> String {
        let full = dateTime(raw)
        guard full.count >= 16 else { return full }
        return String(full.dropFirst(11).prefix(5))
    }

    static func jsonList(_ raw: String?) -> [String] {
        guard let raw, let data = raw.data(using: .utf8),
              let any = try? JSONSerialization.jsonObject(with: data) else { return [] }
        if let list = any as? [Any] {
            return list.map { item -> String in
                if let text = item as? String { return text }
                if JSONSerialization.isValidJSONObject(item), let d = try? JSONSerialization.data(withJSONObject: item),
                   let s = String(data: d, encoding: .utf8) { return s }
                return "\(item)"
            }
        }
        return []
    }
}

// MARK: - 通用 UI

struct OpsTagSpec {
    let text: String
    let color: Color
}

struct OpsNotice: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var style: Style = .info

    enum Style { case info, success, warning, danger }

    private var appearance: (Color, String) {
        let palette = env.theme.palette
        switch style {
        case .info: return (palette.brand, "info.circle")
        case .success: return (palette.green, "checkmark.circle")
        case .warning: return (palette.warning, "exclamationmark.triangle")
        case .danger: return (palette.danger, "xmark.octagon")
        }
    }

    var body: some View {
        let palette = env.theme.palette
        let (color, icon) = appearance
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: icon)
                .font(.footnote)
                .foregroundStyle(color)
            Text(text)
                .font(.footnote)
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(10)
        .background(color.opacity(0.09), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

struct OpsKeyValueRow: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    let value: String
    var valueColor: Color?

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .top, spacing: 12) {
            Text(label)
                .font(.caption)
                .foregroundStyle(palette.textTertiary)
                .frame(width: 92, alignment: .leading)
            Text(value.isEmpty ? "—" : value)
                .font(.footnote)
                .foregroundStyle(valueColor ?? palette.text)
                .textSelection(.enabled)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

struct OpsMetricCard: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    let value: String
    var tint: Color?
    var fraction: Double?
    var detail: String?

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.caption)
                .foregroundStyle(palette.textTertiary)
            Text(value)
                .font(.title3.weight(.semibold))
                .foregroundStyle(tint ?? palette.text)
                .lineLimit(1)
                .minimumScaleFactor(0.65)
            if let fraction {
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(palette.line.opacity(palette.isWarm ? 0.9 : 0.4))
                        Capsule().fill(tint ?? palette.brand)
                            .frame(width: max(0, min(1, fraction)) * geo.size.width)
                    }
                }
                .frame(height: 5)
            }
            if let detail, !detail.isEmpty {
                Text(detail)
                    .font(.caption2)
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.38 : 0.55), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border.opacity(0.65), lineWidth: 1))
    }
}

struct OpsActionButton: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var systemImage: String?
    var primary: Bool = false
    var destructive: Bool = false
    var disabled: Bool = false
    let action: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            HStack(spacing: 5) {
                if let systemImage {
                    Image(systemName: systemImage).font(.caption.weight(.semibold))
                }
                Text(title).font(.footnote.weight(.semibold))
            }
            .foregroundStyle(primary ? palette.brandText : (destructive ? palette.danger : palette.text))
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(
                primary ? palette.brand : (destructive ? palette.danger.opacity(0.10) : palette.card),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(primary ? Color.clear : (destructive ? palette.danger.opacity(0.35) : palette.border), lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.45 : 1)
    }
}

struct OpsIconButton: View {
    @Environment(AppEnvironment.self) private var env
    let systemImage: String
    let label: String
    var tint: Color?
    var disabled: Bool = false
    let action: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(tint ?? palette.brand)
                .frame(width: 30, height: 30)
                .background((tint ?? palette.brand).opacity(0.10), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.4 : 1)
        .accessibilityLabel(label)
    }
}

struct OpsFilterField: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    @Binding var text: String
    var placeholder: String = ""

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 4) {
            if !label.isEmpty {
                Text(label).font(.caption2).foregroundStyle(palette.textTertiary)
            }
            TextField(placeholder, text: $text)
                .textFieldStyle(.plain)
                .font(.footnote)
                .foregroundStyle(palette.text)
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
                .background(palette.cardSecondary.opacity(palette.isWarm ? 0.5 : 0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
        }
    }
}

struct OpsDateField: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    @Binding var value: String
    var placeholder: String = "yyyy-MM-dd"

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption2).foregroundStyle(palette.textTertiary)
            HStack(spacing: 6) {
                TextField(placeholder, text: $value)
                    .textFieldStyle(.plain)
                    .font(.footnote)
                    .keyboardType(.numbersAndPunctuation)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                DatePicker("", selection: Binding(
                    get: {
                        let formatter = DateFormatter()
                        formatter.locale = Locale(identifier: "en_US_POSIX")
                        formatter.dateFormat = "yyyy-MM-dd"
                        return formatter.date(from: value) ?? Date()
                    },
                    set: { date in
                        let formatter = DateFormatter()
                        formatter.locale = Locale(identifier: "en_US_POSIX")
                        formatter.dateFormat = "yyyy-MM-dd"
                        value = formatter.string(from: date)
                    }
                ), displayedComponents: .date)
                .labelsHidden()
                .datePickerStyle(.compact)
                .scaleEffect(0.82)
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
            .background(palette.cardSecondary.opacity(palette.isWarm ? 0.5 : 0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
    }
}

struct OpsSegmentedOptions: View {
    @Environment(AppEnvironment.self) private var env
    let options: [(label: String, value: String)]
    @Binding var selection: String
    var scrollable: Bool = true

    var body: some View {
        let palette = env.theme.palette
        Group {
            if scrollable {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) { items(palette) }
                }
            } else {
                HStack(spacing: 6) { items(palette) }
            }
        }
    }

    @ViewBuilder
    private func items(_ palette: ThemePalette) -> some View {
        ForEach(Array(options.enumerated()), id: \.offset) { _, option in
            let active = option.value == selection
            Button {
                selection = option.value
            } label: {
                Text(option.label)
                    .font(.caption.weight(active ? .semibold : .regular))
                    .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(active ? palette.brand : palette.cardSecondary.opacity(palette.isWarm ? 0.55 : 0.8), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(active ? Color.clear : palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
        }
    }
}

struct OpsMultiSelect: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    let options: [(label: String, value: String)]
    @Binding var selection: Set<String>
    var placeholder: String = "全部"

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 4) {
            if !label.isEmpty {
                Text(label).font(.caption2).foregroundStyle(palette.textTertiary)
            }
            Menu {
                if !options.isEmpty {
                    Button("清空") { selection.removeAll() }
                    ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                        Button {
                            if selection.contains(option.value) { selection.remove(option.value) } else { selection.insert(option.value) }
                        } label: {
                            Label(option.label, systemImage: selection.contains(option.value) ? "checkmark.square.fill" : "square")
                        }
                    }
                } else {
                    Text("暂无可选项")
                }
            } label: {
                HStack(spacing: 6) {
                    Text(summary).font(.footnote).foregroundStyle(selection.isEmpty ? palette.textTertiary : palette.text).lineLimit(1)
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.down").font(.caption2).foregroundStyle(palette.textTertiary)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
                .background(palette.cardSecondary.opacity(palette.isWarm ? 0.5 : 0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            }
        }
    }

    private var summary: String {
        if selection.isEmpty { return placeholder }
        let labels = options.filter { selection.contains($0.value) }.map(\.label)
        if labels.isEmpty { return selection.sorted().joined(separator: "、") }
        return labels.joined(separator: "、")
    }
}

/// 单选下拉(筛选 / 表单共用),空值项用于表示「全部 / 不选」。
struct OpsChoiceField: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    @Binding var value: String
    let options: [(label: String, value: String)]
    var placeholder: String = "全部"

    private var selectedLabel: String {
        options.first(where: { $0.value == value })?.label ?? placeholder
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 4) {
            if !label.isEmpty {
                Text(label).font(.caption2).foregroundStyle(palette.textTertiary)
            }
            Menu {
                ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                    Button {
                        value = option.value
                    } label: {
                        if option.value == value {
                            Label(option.label, systemImage: "checkmark")
                        } else {
                            Text(option.label)
                        }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Text(selectedLabel)
                        .font(.footnote)
                        .foregroundStyle(value.isEmpty ? palette.textTertiary : palette.text)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.down").font(.caption2).foregroundStyle(palette.textTertiary)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
                .background(palette.cardSecondary.opacity(palette.isWarm ? 0.5 : 0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            }
        }
    }
}

struct OpsPaginationBar: View {
    @Environment(AppEnvironment.self) private var env
    let current: Int
    let size: Int
    let total: Int
    var sizes: [Int] = [20, 50, 100]
    let onChange: (_ current: Int, _ size: Int) -> Void

    var body: some View {
        let palette = env.theme.palette
        let pages = max(1, Int(ceil(Double(total) / Double(max(size, 1)))))
        HStack(spacing: 8) {
            Text("共 \(total) 条")
                .font(.caption)
                .foregroundStyle(palette.textTertiary)
            Spacer(minLength: 4)
            Menu {
                ForEach(sizes, id: \.self) { item in
                    Button("\(item) 条/页") { onChange(1, item) }
                }
            } label: {
                Text("\(size) 条/页")
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 5)
                    .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
            }
            OpsIconButton(systemImage: "chevron.left", label: "上一页", disabled: current <= 1) {
                onChange(max(1, current - 1), size)
            }
            Text("\(current) / \(pages)")
                .font(.caption.monospacedDigit())
                .foregroundStyle(palette.textSecondary)
            OpsIconButton(systemImage: "chevron.right", label: "下一页", disabled: current >= pages) {
                onChange(min(pages, current + 1), size)
            }
        }
        .padding(.top, 4)
    }
}

struct OpsToast {
    @MainActor
    static func show(_ env: AppEnvironment, _ text: String, style: MobileToastStyle = .normal) {
        env.showMobileToast(text, style: style)
    }
    @MainActor
    static func success(_ env: AppEnvironment, _ text: String) { env.showMobileToast(text, style: .success) }
    @MainActor
    static func warning(_ env: AppEnvironment, _ text: String) { env.showMobileToast(text, style: .warning) }
    @MainActor
    static func error(_ env: AppEnvironment, _ text: String) { env.showMobileToast(text, style: .error) }
}

struct OpsConfirm: Identifiable {
    let id = UUID()
    let title: String
    let message: String
    var actionTitle: String = "确定"
    var destructive: Bool = true
    let onConfirm: () -> Void
}

extension View {
    func opsConfirmAlert(_ item: Binding<OpsConfirm?>) -> some View {
        alert(item: item) { confirm in
            if confirm.destructive {
                return Alert(
                    title: Text(confirm.title),
                    message: confirm.message.isEmpty ? nil : Text(confirm.message),
                    primaryButton: .destructive(Text(confirm.actionTitle)) { confirm.onConfirm() },
                    secondaryButton: .cancel(Text("取消"))
                )
            }
            return Alert(
                title: Text(confirm.title),
                message: confirm.message.isEmpty ? nil : Text(confirm.message),
                primaryButton: .default(Text(confirm.actionTitle)) { confirm.onConfirm() },
                secondaryButton: .cancel(Text("取消"))
            )
        }
    }
}

struct OpsDetailSheet<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let title: String
    var closeDisabled: Bool = false
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    content()
                }
                .padding(16)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("关闭") { dismiss() }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        .disabled(closeDisabled)
                        .opacity(closeDisabled ? 0.45 : 1)
                }
            }
        }
    }
}

struct OpsCardBox<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var subtitle: String?
    var trailing: String?
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        CardBox(padding: 14) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.text)
                if let subtitle, !subtitle.isEmpty {
                    Text(subtitle)
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
                Spacer(minLength: 6)
                if let trailing, !trailing.isEmpty {
                    Text(trailing)
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                }
            }
            .padding(.bottom, 10)
            content()
        }
    }
}

struct OpsTableHeader: View {
    @Environment(AppEnvironment.self) private var env
    let columns: [String]

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 8) {
            ForEach(columns.indices, id: \.self) { index in
                Text(columns[index])
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(palette.textTertiary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(.vertical, 6)
    }
}

/// 日志 / 表格里的可复制 TID。
struct OpsTraceLink: View {
    @Environment(AppEnvironment.self) private var env
    let tid: String
    let onTap: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: onTap) {
            Text(tid)
                .font(.caption2.monospaced())
                .foregroundStyle(palette.brand)
                .lineLimit(1)
                .truncationMode(.middle)
                .underline()
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 分享 / 文件

struct OpsShareFile: Identifiable {
    let id = UUID()
    let url: URL
}

struct OpsShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

enum OpsFileExport {
    static func writeTemp(name: String, data: Data) throws -> URL {
        let safe = name.replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "\\", with: "_")
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-ops-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let url = dir.appendingPathComponent(safe)
        try data.write(to: url, options: .atomic)
        return url
    }

    static func clean(_ url: URL) {
        try? FileManager.default.removeItem(at: url.deletingLastPathComponent())
    }
}

@MainActor
func opsOpenURL(_ raw: String?) {
    guard let raw, let url = URL(string: raw) else { return }
    UIApplication.shared.open(url)
}

func opsParseDouble(_ raw: String) -> Double? {
    Double(raw.trimmingCharacters(in: .whitespacesAndNewlines))
}

func opsParseInt(_ raw: String) -> Int? {
    Int(raw.trimmingCharacters(in: .whitespacesAndNewlines))
}
