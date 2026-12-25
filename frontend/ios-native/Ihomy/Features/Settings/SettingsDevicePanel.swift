import SwiftUI
import AVFoundation
import Photos
import LocalAuthentication
import UserNotifications
import ActivityKit
import Combine
import UIKit

/// 设置 → 权限与设备:真实系统权限状态、原生能力检测与阅读开关。
struct SettingsDevicePanel: View {
    @Environment(AppEnvironment.self) private var env
    var onOpenHealth: () -> Void = {}

    @State private var status: [String: SettingsDeviceAccessStatus] = [:]
    @State private var widgetStatus: SettingsDeviceAccessStatus = .unknown
    @State private var widgetReason: String?
    @State private var liveStatus: SettingsDeviceAccessStatus = .unknown
    @State private var busy = false

    @State private var reduceMotion = SettingsLocalStore.string("ihomy:motion") == "1"
    @State private var largerText = SettingsLocalStore.string("ihomy:larger") == "1"

    private let permissionNames = ["camera", "microphone", "photos", "notifications", "calendar", "health", "biometric"]

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 16) {
            SettingsSectionCard(title: "系统权限") {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .center, spacing: 10) {
                        SettingsTipText(text: "仅查看状态。使用具体功能时才会请求相应权限。")
                        Spacer(minLength: 6)
                        SettingsInlineButton(title: busy ? "检测中…" : "重新检测", icon: "arrow.clockwise") {
                            Task { await refresh() }
                        }
                        .disabled(busy)
                        .opacity(busy ? 0.55 : 1)
                    }
                    ForEach(permissionNames, id: \.self) { name in
                        permissionRow(name: name, palette: palette)
                    }
                    SettingsTipText(text: "可在健康设置中查看和调整授权范围。")
                        .padding(.top, 2)
                }
            }

            SettingsSectionCard(title: "原生能力") {
                VStack(alignment: .leading, spacing: 8) {
                    Text("iOS · ihomy \(AppConfig.appVersion) (\(AppConfig.buildNumber))")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                    capabilityRow(title: "桌面小组件与分享扩展", status: widgetStatus, palette: palette)
                    capabilityRow(title: "实时活动", status: liveStatus, palette: palette)
                    if let widgetReason {
                        SettingsTipText(text: widgetReason)
                            .padding(.top, 2)
                    }
                }
            }

            SettingsSectionCard(title: "阅读与操作") {
                VStack(alignment: .leading, spacing: 4) {
                    readingRow(title: "减少动态效果", isOn: $reduceMotion, key: "ihomy:motion", palette: palette)
                    Rectangle().fill(palette.border.opacity(0.6)).frame(height: 1)
                    readingRow(title: "放大文字", isOn: $largerText, key: "ihomy:larger", palette: palette)
                    SettingsTipText(text: "开关会保存在本机；系统级动态效果与文字大小仍由系统设置控制。")
                        .padding(.top, 4)
                }
            }
        }
        .task { await refresh() }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
            Task { await refresh() }
        }
    }

    @ViewBuilder
    private func permissionRow(name: String, palette: ThemePalette) -> some View {
        let current = status[name] ?? .unknown
        let actionTitle = actionLabel(name: name, current: current)
        HStack(alignment: .center, spacing: 10) {
            Text(permissionTitle(name))
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity, alignment: .leading)
            statusPill(current, palette: palette)
            Button {
                manage(name)
            } label: {
                Text(actionTitle)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .padding(.vertical, 8)
                    .padding(.horizontal, 4)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("\(permissionTitle(name)) · \(actionTitle)")
        }
        .padding(.vertical, 8)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border.opacity(0.55)).frame(height: 1)
        }
    }

    @ViewBuilder
    private func capabilityRow(title: String, status current: SettingsDeviceAccessStatus, palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            Text(title)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity, alignment: .leading)
            statusPill(current, palette: palette)
        }
        .padding(.vertical, 8)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border.opacity(0.55)).frame(height: 1)
        }
    }

    private func readingRow(title: String, isOn: Binding<Bool>, key: String, palette: ThemePalette) -> some View {
        HStack(alignment: .center, spacing: 12) {
            Text(title)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
            Toggle("", isOn: Binding(
                get: { isOn.wrappedValue },
                set: { value in
                    isOn.wrappedValue = value
                    SettingsLocalStore.setString(value ? "1" : "0", key: key)
                }
            ))
            .labelsHidden()
            .tint(palette.brand)
            .accessibilityLabel(title)
        }
        .frame(minHeight: 44)
    }

    private func statusPill(_ value: SettingsDeviceAccessStatus, palette: ThemePalette) -> some View {
        let tint = value.tint(palette: palette)
        return Text(value.label)
            .font(.system(size: 11, weight: .semibold))
            .foregroundStyle(tint)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(tint.opacity(0.12), in: Capsule())
            .lineLimit(1)
    }

    private func permissionTitle(_ name: String) -> String {
        switch name {
        case "camera": return "相机"
        case "microphone": return "麦克风"
        case "photos": return "照片"
        case "calendar": return "日历"
        case "notifications": return "通知"
        case "health": return "健康数据"
        case "biometric": return "生物识别"
        default: return name
        }
    }

    private func actionLabel(name: String, current: SettingsDeviceAccessStatus) -> String {
        if name == "health" { return "管理" }
        if name == "notifications" && current == .prompt { return "开启通知" }
        return "系统设置"
    }

    private func manage(_ name: String) {
        if name == "health" {
            onOpenHealth()
            return
        }
        if name == "notifications", (status["notifications"] ?? .unknown) == .prompt {
            Task {
                _ = await env.requestNotificationPermission()
                await refresh()
            }
            return
        }
        env.openSystemSettings()
    }

    private func refresh() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }

        let camera = Self.cameraStatus()
        let microphone = Self.microphoneStatus()
        let photos = Self.photosStatus()
        let notifications = await Self.notificationStatus()
        let calendar = Self.calendarStatus()
        let health = Self.healthStatus()
        let biometric = Self.biometricStatus()

        let widget = Self.widgetStatus()
        let live: SettingsDeviceAccessStatus = ActivityAuthorizationInfo().areActivitiesEnabled ? .available : .disabled

        await MainActor.run {
            status = [
                "camera": camera,
                "microphone": microphone,
                "photos": photos,
                "notifications": notifications,
                "calendar": calendar,
                "health": health,
                "biometric": biometric
            ]
            widgetStatus = widget.status
            widgetReason = widget.reason
            liveStatus = live
        }
    }

    private static func cameraStatus() -> SettingsDeviceAccessStatus {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: return .granted
        case .denied, .restricted: return .denied
        case .notDetermined: return .prompt
        @unknown default: return .unknown
        }
    }

    private static func microphoneStatus() -> SettingsDeviceAccessStatus {
        switch AVCaptureDevice.authorizationStatus(for: .audio) {
        case .authorized: return .granted
        case .denied, .restricted: return .denied
        case .notDetermined: return .prompt
        @unknown default: return .unknown
        }
    }

    private static func photosStatus() -> SettingsDeviceAccessStatus {
        switch PHPhotoLibrary.authorizationStatus(for: .readWrite) {
        case .authorized: return .granted
        case .limited: return .limited
        case .denied, .restricted: return .denied
        case .notDetermined: return .prompt
        @unknown default: return .unknown
        }
    }

    private static func notificationStatus() async -> SettingsDeviceAccessStatus {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        switch settings.authorizationStatus {
        case .authorized, .provisional, .ephemeral: return .granted
        case .denied: return .denied
        case .notDetermined: return .prompt
        @unknown default: return .unknown
        }
    }

    private static func calendarStatus() -> SettingsDeviceAccessStatus {
        let hasFull = Bundle.main.object(forInfoDictionaryKey: "NSCalendarsFullAccessUsageDescription") != nil
        let hasLegacy = Bundle.main.object(forInfoDictionaryKey: "NSCalendarsUsageDescription") != nil
        return (hasFull || hasLegacy) ? .unknown : .unsupported
    }

    private static func healthStatus() -> SettingsDeviceAccessStatus {
        let hasRead = Bundle.main.object(forInfoDictionaryKey: "NSHealthShareUsageDescription") != nil
        return hasRead ? .unknown : .unsupported
    }

    private static func biometricStatus() -> SettingsDeviceAccessStatus {
        let context = LAContext()
        var error: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &error) else {
            if let error, error.code == LAError.biometryNotEnrolled.rawValue { return .disabled }
            return .unsupported
        }
        return context.biometryType == .none ? .unsupported : .available
    }

    private static func widgetStatus() -> (status: SettingsDeviceAccessStatus, reason: String?) {
        let groupAvailable = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AppConfig.appGroupID) != nil
        if !groupAvailable {
            return (.unsupported, "共享容器不可用，请检查签名和 App Group。")
        }
        let widgetPresent = hasExtension(point: "com.apple.widgetkit-extension")
        let sharePresent = hasExtension(point: "com.apple.share-services")
        if widgetPresent || sharePresent {
            return (.available, nil)
        }
        return (.unsupported, "个人试装版未包含扩展，厨房计时使用本地通知。")
    }

    private static func hasExtension(point: String) -> Bool {
        guard let pluginsURL = Bundle.main.builtInPlugInsURL,
              let urls = try? FileManager.default.contentsOfDirectory(at: pluginsURL, includingPropertiesForKeys: nil) else {
            return false
        }
        for url in urls where url.pathExtension == "appex" {
            guard let bundle = Bundle(url: url),
                  let extensionInfo = bundle.object(forInfoDictionaryKey: "NSExtension") as? [String: Any],
                  let pointID = extensionInfo["NSExtensionPointIdentifier"] as? String else { continue }
            if pointID == point { return true }
        }
        return false
    }
}

private enum SettingsDeviceAccessStatus: String {
    case granted
    case limited
    case denied
    case prompt
    case unknown
    case unsupported
    case available
    case disabled

    var label: String {
        switch self {
        case .granted: return "已允许"
        case .limited: return "部分允许"
        case .denied: return "未允许"
        case .prompt: return "未请求"
        case .unknown: return "未检测到"
        case .unsupported: return "不可用"
        case .available: return "可用"
        case .disabled: return "未启用"
        }
    }

    func tint(palette: ThemePalette) -> Color {
        switch self {
        case .granted, .available: return palette.leafInk
        case .limited: return palette.warning
        default: return palette.textSecondary
        }
    }
}
