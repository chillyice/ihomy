import SwiftUI
import UIKit
import PhotosUI
import UniformTypeIdentifiers

// MARK: - 本地偏好读写(与 Web localStorage 的 JSON / 字符串口径兼容)

enum SettingsLocalStore {
    static func string(_ key: String) -> String? {
        if let value = UserDefaults.standard.string(forKey: key) { return value }
        if let number = UserDefaults.standard.object(forKey: key) as? NSNumber { return number.stringValue }
        return nil
    }

    static func setString(_ value: String, key: String) {
        UserDefaults.standard.set(value, forKey: key)
    }

    static func bool(_ key: String, fallback: Bool) -> Bool {
        if let value = UserDefaults.standard.object(forKey: key) as? Bool { return value }
        if let number = UserDefaults.standard.object(forKey: key) as? NSNumber { return number.boolValue }
        if let text = UserDefaults.standard.string(forKey: key) {
            if ["1", "true", "yes", "on"].contains(text.lowercased()) { return true }
            if ["0", "false", "no", "off"].contains(text.lowercased()) { return false }
        }
        return fallback
    }

    static func setBool(_ value: Bool, key: String) {
        UserDefaults.standard.set(value, forKey: key)
    }

    static func dictionary(_ key: String) -> [String: Any] {
        if let data = UserDefaults.standard.data(forKey: key),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            return obj
        }
        if let raw = UserDefaults.standard.string(forKey: key), let data = raw.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            return obj
        }
        return [:]
    }

    static func saveDictionary(_ value: [String: Any], key: String) {
        guard JSONSerialization.isValidJSONObject(value),
              let data = try? JSONSerialization.data(withJSONObject: value),
              let text = String(data: data, encoding: .utf8) else { return }
        UserDefaults.standard.set(text, forKey: key)
    }

    static func remove(_ keys: [String]) {
        for key in keys { UserDefaults.standard.removeObject(forKey: key) }
    }
}

/// 服务端 `/user-pref` 的键值对象(只做不透明存取)。
struct SettingsUserPrefsResponse: Decodable {
    let prefs: [String: SettingsJSONValue]?
    let data: [String: SettingsJSONValue]?
}

enum SettingsJSONValue: Decodable, Hashable {
    case string(String)
    case number(Double)
    case bool(Bool)
    case array([SettingsJSONValue])
    case object([String: SettingsJSONValue])
    case null

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() { self = .null; return }
        if let value = try? container.decode(Bool.self) { self = .bool(value); return }
        if let value = try? container.decode(Double.self) { self = .number(value); return }
        if let value = try? container.decode(String.self) { self = .string(value); return }
        if let value = try? container.decode([SettingsJSONValue].self) { self = .array(value); return }
        if let value = try? container.decode([String: SettingsJSONValue].self) { self = .object(value); return }
        self = .null
    }

    var stringValue: String? {
        switch self {
        case .string(let value): return value
        case .number(let value): return value.truncatingRemainder(dividingBy: 1) == 0 ? String(Int64(value)) : String(value)
        case .bool(let value): return value ? "true" : "false"
        default: return nil
        }
    }

    var doubleValue: Double? {
        switch self {
        case .number(let value): return value
        case .string(let value): return Double(value)
        default: return nil
        }
    }
}

// MARK: - 通用响应模型

struct SettingsUploadResult: Decodable {
    let url: String?
}

struct SettingsMessageResponse: Decodable {
    let message: String?
    let connected: Bool?
    let ok: Bool?
    let usable: Bool?
    let configured: Bool?
    let enabled: Bool?
}

struct SettingsCreatedID: Decodable {
    let id: Int64?
}

/// 以原始 HTTP 方式调用需要 GET 二进制 / DELETE JSON body 的接口。
@MainActor
enum SettingsRawClient {
    static func data(
        env: AppEnvironment,
        path: String,
        query: [URLQueryItem] = [],
        method: String = "GET",
        body: Data? = nil,
        contentType: String = "application/json"
    ) async throws -> Data {
        guard let token = await env.session.validAccessToken() else {
            throw APIError.business(code: 401, message: "登录状态已失效，请重新登录")
        }
        do {
            return try await send(env: env, path: path, query: query, method: method, body: body, contentType: contentType, token: token)
        } catch let error as APIError where error.isUnauthorized {
            guard let renewed = await env.session.refreshAfterUnauthorized(sentToken: token) else { throw error }
            return try await send(env: env, path: path, query: query, method: method, body: body, contentType: contentType, token: renewed)
        }
    }

    private static func send(
        env: AppEnvironment,
        path: String,
        query: [URLQueryItem],
        method: String,
        body: Data?,
        contentType: String,
        token: String
    ) async throws -> Data {
        let trimmed = path.hasPrefix("/") ? String(path.dropFirst()) : path
        guard var components = URLComponents(url: AppConfig.apiBaseURL.appendingPathComponent(trimmed), resolvingAgainstBaseURL: false) else {
            throw APIError.invalidURL
        }
        if !query.isEmpty { components.queryItems = query }
        guard let url = components.url else { throw APIError.invalidURL }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = 120
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            request.httpBody = body
            request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        }
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await env.http.urlSession.data(for: request)
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw APIError.transport(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.invalidURL }
        guard (200..<300).contains(http.statusCode) else {
            if let envelope = try? JSONDecoder().decode(SettingsEnvelopeMessage.self, from: data), let message = envelope.message, !message.isEmpty {
                throw APIError.business(code: envelope.code ?? http.statusCode, message: message)
            }
            let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines)
            throw APIError.http(status: http.statusCode, message: (text?.isEmpty == false) ? text : nil)
        }
        return data
    }

    static func decoded<T: Decodable>(
        env: AppEnvironment,
        path: String,
        query: [URLQueryItem] = [],
        method: String = "GET",
        body: Data? = nil
    ) async throws -> T {
        let data = try await data(env: env, path: path, query: query, method: method, body: body)
        if let envelope = try? JSONDecoder().decode(SettingsEnvelope<T>.self, from: data) {
            if let code = envelope.code, code != 0 {
                throw APIError.business(code: code, message: envelope.message ?? "请求失败")
            }
            if let payload = envelope.data { return payload }
            if T.self == EmptyData.self { return EmptyData() as! T }
            throw APIError.emptyData
        }
        return try JSONDecoder().decode(T.self, from: data)
    }
}

private struct SettingsEnvelope<T: Decodable>: Decodable {
    let code: Int?
    let message: String?
    let data: T?
}

private struct SettingsEnvelopeMessage: Decodable {
    let code: Int?
    let message: String?
}

// MARK: - 共享 UI

struct SettingsFormLabel: View {
    @Environment(AppEnvironment.self) private var env
    let text: String

    var body: some View {
        Text(text)
            .font(.caption)
            .foregroundStyle(env.theme.palette.textTertiary)
    }
}

struct SettingsTipText: View {
    @Environment(AppEnvironment.self) private var env
    let text: String

    var body: some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(env.theme.palette.textTertiary)
            .fixedSize(horizontal: false, vertical: true)
    }
}

struct SettingsSectionCard<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var trailing: String?
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        CardBox(padding: 20) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .center, spacing: 8) {
                    Capsule()
                        .fill(palette.leaf)
                        .frame(width: 3, height: 18)
                        .accessibilityHidden(true)
                    Text(title)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 6)
                    if let trailing, !trailing.isEmpty {
                        Text(trailing)
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                content()
            }
        }
    }
}

struct SettingsPanelBar: View {
    @Environment(AppEnvironment.self) private var env
    let panel: SettingsPanelID
    let onBack: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 10) {
            SettingsGlyph(panel: panel, size: 32)
            Text(panel.title)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(2)
                .layoutPriority(1)
            Spacer(minLength: 4)
            Button(action: onBack) {
                HStack(spacing: 4) {
                    Image(systemName: "chevron.left")
                    Text("全部设置")
                }
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.brand)
                .frame(minHeight: 44)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("settings.back")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 4)
        .background(WarmPaperSurfaceBackground(palette: palette).clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }
}

struct SettingsActionButton: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var busy: Bool = false
    var destructive: Bool = false
    var disabled: Bool = false
    let action: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            if busy {
                ProgressView().tint(destructive ? palette.danger : palette.brandText)
                    .frame(maxWidth: .infinity)
            } else {
                Text(title)
                    .font(.system(size: 14, weight: .semibold))
                    .frame(maxWidth: .infinity)
            }
        }
        .buttonStyle(SettingsActionButtonStyle(palette: palette, destructive: destructive))
        .disabled(busy || disabled)
        .opacity(disabled ? 0.5 : 1)
    }
}

private struct SettingsActionButtonStyle: ButtonStyle {
    let palette: ThemePalette
    var destructive: Bool = false
    var compact: Bool = false

    func makeBody(configuration: Configuration) -> some View {
        let fill = destructive ? palette.danger.opacity(0.12) : palette.brand
        let foreground = destructive ? palette.danger : palette.brandText
        return configuration.label
            .font(.system(size: compact ? 12 : 14, weight: .semibold))
            .foregroundStyle(foreground)
            .padding(.vertical, compact ? 7 : 11)
            .padding(.horizontal, compact ? 12 : 14)
            .background(fill.opacity(configuration.isPressed ? 0.78 : 1), in: RoundedRectangle(cornerRadius: palette.isWarm ? 11 : 13, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: palette.isWarm ? 11 : 13, style: .continuous)
                    .strokeBorder(destructive ? palette.danger.opacity(0.35) : Color.clear, lineWidth: 1)
            )
    }
}

struct SettingsInlineButton: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var icon: String?
    var destructive: Bool = false
    let action: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            HStack(spacing: 5) {
                if let icon { Image(systemName: icon).font(.caption) }
                Text(title).font(.system(size: 12, weight: .semibold))
            }
            .foregroundStyle(destructive ? palette.danger : palette.brand)
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .background((destructive ? palette.danger : palette.brand).opacity(0.09), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

struct SettingsSegmentedPicker<T: Hashable>: View {
    @Environment(AppEnvironment.self) private var env
    let options: [(label: String, value: T)]
    @Binding var selection: T

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 0) {
            ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                let active = option.value == selection
                Button {
                    selection = option.value
                } label: {
                    Text(option.label)
                        .font(.system(size: 13, weight: active ? .semibold : .regular))
                        .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .background(active ? palette.brand : Color.clear, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(3)
        .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
    }
}

struct SettingsToggleCard: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var hint: String?
    @Binding var isOn: Bool
    var onChange: ((Bool) -> Void)?

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                if let hint, !hint.isEmpty {
                    SettingsTipText(text: hint)
                }
            }
            Spacer(minLength: 8)
            Toggle("", isOn: Binding(get: { isOn }, set: { value in
                isOn = value
                onChange?(value)
            }))
            .labelsHidden()
            .tint(palette.brand)
        }
    }
}

struct SettingsErrorText: View {
    @Environment(AppEnvironment.self) private var env
    let text: String?

    var body: some View {
        if let text, !text.isEmpty {
            Text(text)
                .font(.footnote)
                .foregroundStyle(env.theme.palette.danger)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

struct SettingsInfoBanner: View {
    @Environment(AppEnvironment.self) private var env
    let text: String

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: "info.circle")
                .foregroundStyle(palette.brand)
            Text(text)
                .font(.footnote)
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(11)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.brand.opacity(0.07), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

// MARK: - 图片选择与上传

enum SettingsUpload {
    @MainActor
    static func image(env: AppEnvironment, data: Data, filename: String = "upload.jpg", mimeType: String = "image/jpeg") async throws -> String {
        let file = MultipartFile(field: "file", filename: filename, mimeType: mimeType, data: data)
        let result: SettingsUploadResult = try await env.api.upload("/file/upload", files: [file])
        return result.url ?? ""
    }

    @MainActor
    static func imageFromPickerItem(_ item: PhotosPickerItem) async -> (Data, String)? {
        guard let data = try? await item.loadTransferable(type: Data.self) else { return nil }
        let type = item.supportedContentTypes.first
        let ext = type?.preferredFilenameExtension ?? "jpg"
        return (data, "upload.\(ext)")
    }
}

/// 统一选择图片(相册),供头像/封面使用。
struct SettingsPhotoPickerButton: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    let onPicked: (Data, String) -> Void

    @State private var selection: PhotosPickerItem?
    @State private var loadError: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            PhotosPicker(selection: $selection, matching: .images) {
                HStack(spacing: 6) {
                    Image(systemName: "photo.on.rectangle")
                    Text(title)
                }
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(env.theme.palette.brand)
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(env.theme.palette.brand.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            .buttonStyle(.plain)
            .onChange(of: selection) { _, newValue in
                guard let newValue else { return }
                Task {
                    if let picked = await SettingsUpload.imageFromPickerItem(newValue) {
                        await MainActor.run { onPicked(picked.0, picked.1) }
                    } else {
                        await MainActor.run { loadError = "无法读取所选图片" }
                    }
                    await MainActor.run { selection = nil }
                }
            }
            SettingsErrorText(text: loadError)
        }
    }
}

// MARK: - 复制

enum SettingsPasteboard {
    /// 仅在用户操作后复制敏感口令，避免经通用剪贴板发往其他设备。
    @MainActor
    static func copySecret(_ text: String) -> Bool {
        guard !text.isEmpty else { return false }
        UIPasteboard.general.setItems(
            [["public.utf8-plain-text": text]],
            options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(120)]
        )
        return true
    }

    @MainActor
    static func copy(_ text: String) -> Bool {
        guard !text.isEmpty else { return false }
        UIPasteboard.general.string = text
        return true
    }
}

// MARK: - 日期格式化

enum SettingsFormat {
    static func bytes(_ value: Double?) -> String {
        guard let value, value > 0 else { return "—" }
        let units = ["B", "KB", "MB", "GB", "TB"]
        var size = value
        var index = 0
        while size >= 1024, index < units.count - 1 {
            size /= 1024
            index += 1
        }
        return String(format: index == 0 ? "%.0f %@" : "%.1f %@", size, units[index])
    }

    static func shortDate(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "—" }
        return IhomyFormat.dateTime(raw)
    }

    static func minutes(_ raw: Int?) -> String {
        guard let raw else { return "—" }
        return String(format: "%02d:%02d", raw / 60, raw % 60)
    }
}
