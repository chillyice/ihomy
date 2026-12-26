import SwiftUI
import UserNotifications
import UIKit

/// 厨房计时卡片:对齐 Web `KitchenTimer.vue`(仅登录且账号带家庭时显示)。
/// 计时终点按账号+家庭持久化在 UserDefaults,最多恢复 6 小时内的计时;同时申请本地通知。
struct KitchenTimerView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase

    /// 菜谱详情页传入"菜名 + 步骤"文本,计时菜单可分享。
    var recipe: String? = nil

    @State private var untilMs: Double = 0
    @State private var nowMs: Double = Date().timeIntervalSince1970 * 1000
    @State private var showMenu = false
    @State private var minutes = 15
    @State private var didRestore = false

    private let storageKey = "ihomy:kitchenTimer"
    private let notificationID = "ihomy-kitchen-timer"
    private let maxRestoreMs: Double = 6 * 60 * 60 * 1000

    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }

    private var owner: String {
        guard env.session.isLoggedIn, let id = env.session.user?.id, let familyId = env.session.user?.familyId else { return "" }
        return "\(id):\(familyId)"
    }

    private var remainingText: String {
        let secs = max(0, Int(ceil((untilMs - nowMs) / 1000)))
        return "\(secs / 60):" + String(format: "%02d", secs % 60)
    }

    var body: some View {
        let palette = self.palette
        HStack(spacing: 10) {
            HStack(spacing: 5) {
                Image(systemName: "timer")
                    .font(.system(size: 13, weight: .semibold))
                Text("厨房计时")
                    .font(.system(size: 13, weight: .semibold))
            }
            .foregroundStyle(palette.textSecondary)
            if isMobile {
                Spacer(minLength: 0)
            } else {
                Spacer(minLength: 10)
            }
            if untilMs > 0 {
                Text(remainingText)
                    .font(.system(size: 20, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(palette.brand)
                Button("取消计时") {
                    stopTimer()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            } else {
                ForEach([3, 5, 10], id: \.self) { m in
                    Button("\(m) 分钟") {
                        startTimer(minutes: m)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
            Button {
                minutes = 15
                showMenu = true
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 32, height: 32)
                    .background(palette.backgroundSecondary.opacity(0.55), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("更多操作")
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 10, x: 0, y: 6)
        .accessibilityElement(children: .contain)
        .task {
            restoreIfNeeded()
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                if Task.isCancelled { break }
                checkExpiry(announce: true)
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                checkExpiry(announce: true)
            }
        }
        .sheet(isPresented: $showMenu) {
            timerMenuSheet(palette)
        }
    }

    private func timerMenuSheet(_ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("厨房计时")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            VStack(alignment: .leading, spacing: 6) {
                Text("计时时长（分钟）")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                HStack(spacing: 8) {
                    Button {
                        minutes = max(1, minutes - 1)
                    } label: {
                        Image(systemName: "minus")
                            .frame(width: 38, height: 38)
                            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(untilMs > 0 || minutes <= 1)
                    .opacity(untilMs > 0 || minutes <= 1 ? 0.4 : 1)
                    TextField("15", value: $minutes, format: .number)
                        .keyboardType(.numberPad)
                        .multilineTextAlignment(.center)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .frame(maxWidth: .infinity, minHeight: 38)
                        .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 9, style: .continuous)
                                .strokeBorder(palette.border, lineWidth: 1)
                        )
                        .disabled(untilMs > 0)
                        .onChange(of: minutes) { _, value in
                            if value > 360 { minutes = 360 }
                            if value < 1 { minutes = 1 }
                        }
                    Button {
                        minutes = min(360, minutes + 1)
                    } label: {
                        Image(systemName: "plus")
                            .frame(width: 38, height: 38)
                            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(untilMs > 0 || minutes >= 360)
                    .opacity(untilMs > 0 || minutes >= 360 ? 0.4 : 1)
                }
            }
            HStack(spacing: 8) {
                Button(untilMs > 0 ? "取消计时" : "开始计时") {
                    if untilMs > 0 {
                        stopTimer()
                    } else {
                        startTimer(minutes: minutes)
                    }
                    showMenu = false
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(untilMs == 0 && minutes <= 0)
                if let recipe, !recipe.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    ShareLink(item: recipe) {
                        Text("分享菜谱文字")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
                Spacer(minLength: 0)
            }
            Spacer(minLength: 0)
        }
        .padding(18)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card.ignoresSafeArea())
        .presentationDetents([.height(230)])
    }

    // MARK: - 计时逻辑

    private func restoreIfNeeded() {
        guard !didRestore else { return }
        didRestore = true
        guard !owner.isEmpty else { return }
        guard let state = UserDefaults.standard.dictionary(forKey: storageKey),
              let storedOwner = state["owner"] as? String,
              storedOwner == owner,
              let end = (state["end"] as? NSNumber)?.doubleValue else {
            return
        }
        let now = Date().timeIntervalSince1970 * 1000
        if end > now && end <= now + maxRestoreMs {
            untilMs = end
            nowMs = now
        } else {
            UserDefaults.standard.removeObject(forKey: storageKey)
        }
    }

    private func persist() {
        if untilMs > 0 {
            UserDefaults.standard.set(["owner": owner, "end": untilMs], forKey: storageKey)
        } else {
            UserDefaults.standard.removeObject(forKey: storageKey)
        }
    }

    private func startTimer(minutes value: Int) {
        guard !owner.isEmpty, value >= 1, value <= 360 else { return }
        let now = Date().timeIntervalSince1970 * 1000
        nowMs = now
        untilMs = now + Double(value) * 60_000
        persist()
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        scheduleNotification()
    }

    private func stopTimer() {
        untilMs = 0
        nowMs = Date().timeIntervalSince1970 * 1000
        persist()
        cancelNotification()
    }

    private func checkExpiry(announce: Bool) {
        let now = Date().timeIntervalSince1970 * 1000
        nowMs = now
        guard untilMs > 0, untilMs <= now else { return }
        untilMs = 0
        persist()
        cancelNotification()
        if announce {
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            env.showMobileToast("厨房计时已到", style: .success)
        }
    }

    private func scheduleNotification() {
        let remaining = max(1, (untilMs - Date().timeIntervalSince1970 * 1000) / 1000)
        let center = UNUserNotificationCenter.current()
        Task {
            let granted = (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
            guard granted else {
                await MainActor.run {
                    env.showMobileToast("后台通知不可用，请保持应用在前台。", style: .warning)
                }
                return
            }
            center.removePendingNotificationRequests(withIdentifiers: [notificationID])
            let content = UNMutableNotificationContent()
            content.title = "ihomy"
            content.body = "厨房计时已到"
            content.sound = .default
            content.userInfo = ["link": "/kitchen"]
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: remaining, repeats: false)
            let request = UNNotificationRequest(identifier: notificationID, content: content, trigger: trigger)
            try? await center.add(request)
        }
    }

    private func cancelNotification() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [notificationID])
    }
}
