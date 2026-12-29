import SwiftUI
import UIKit

/// 厨房计时卡片:对齐 Web `KitchenTimer.vue`(仅登录且账号带家庭时显示)。
/// 计时终点按账号+家庭持久化在 UserDefaults,最多恢复 6 小时内的计时;同时申请本地通知。
struct KitchenTimerView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var scenePhase

    /// 菜谱详情页传入"菜名 + 步骤"文本,计时菜单可分享。
    var recipe: String? = nil

    private var untilMs: Double { KitchenCountdown.shared.end(for: env.session) }
    @State private var nowMs: Double = Date().timeIntervalSince1970 * 1000
    @State private var showMenu = false
    @State private var minutes = 15
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var palette: ThemePalette { env.theme.palette }
    private var isMobile: Bool { env.layout.isMobileLayout }

    private var owner: String { KitchenCountdown.identity(env.session) }

    private var remainingText: String {
        let secs = max(0, Int(ceil((untilMs - nowMs) / 1000)))
        return "\(secs / 60):" + String(format: "%02d", secs % 60)
    }

    var body: some View {
        let palette = self.palette
        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 6))
        layout {
            HStack(spacing: 5) {
                Image(systemName: "timer")
                    .font(.system(size: 13, weight: .semibold))
                if !isMobile || typeSize.isAccessibilitySize {
                    Text("厨房计时").font(.subheadline.weight(.semibold))
                }
            }
            .foregroundStyle(palette.textSecondary)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("厨房计时")
            if !typeSize.isAccessibilitySize && (!isMobile || untilMs > 0) { Spacer(minLength: 0) }
            if untilMs > 0 {
                Text(remainingText)
                    .font(.title3.bold())
                    .accessibilityLabel("厨房计时剩余")
                    .accessibilityValue(remainingText.replacingOccurrences(of: ":", with: " 分 ") + " 秒")
                    .monospacedDigit()
                    .foregroundStyle(palette.brand)
                Button("取消计时") {
                    stopTimer()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            } else {
                ForEach([3, 5, 10], id: \.self) { m in
                    Button { startTimer(minutes: m) } label: {
                        Text(isMobile ? "\(m)分" : "\(m) 分钟")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .foregroundStyle(palette.text)
                            .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(m) 分钟")
                }
            }
            Button {
                minutes = 15
                showMenu = true
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 44, height: 44)
                    .background(palette.backgroundSecondary.opacity(0.55), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("设置厨房计时或分享菜谱")
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.black.opacity(0.05), radius: 10, x: 0, y: 6)
        .accessibilityElement(children: .contain)
        .transaction { if reduceMotion { $0.disablesAnimations = true } }
        .task(id: owner) {
            guard !owner.isEmpty else { return }
            KitchenCountdown.shared.restore(env.session)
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
                    .accessibilityLabel("减少一分钟")
                    .disabled(untilMs > 0 || minutes <= 1)
                    .opacity(untilMs > 0 || minutes <= 1 ? 0.4 : 1)
                    TextField("15", value: $minutes, format: .number)
                        .keyboardType(.numberPad)
                        .accessibilityLabel("计时时长，单位分钟")
                        .multilineTextAlignment(.center)
                        .font(.body.weight(.semibold))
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
                    .accessibilityLabel("增加一分钟")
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

    private func startTimer(minutes value: Int) {
        guard !owner.isEmpty else { return }
        nowMs = Date().timeIntervalSince1970 * 1000
        KitchenCountdown.shared.start(value, env: env)
        if !reduceMotion { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
    }

    private func stopTimer() {
        guard untilMs > 0 else { return }
        KitchenCountdown.shared.reset()
    }

    private func checkExpiry(announce: Bool) {
        nowMs = Date().timeIntervalSince1970 * 1000
        guard untilMs > 0, untilMs <= nowMs else { return }
        stopTimer()
        if announce {
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            env.showMobileToast("厨房计时已到", style: .success)
        }
    }
}
