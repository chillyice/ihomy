import SwiftUI
import UIKit

@MainActor
@Observable
final class MobileMorePull {
    enum Phase { case idle, tracking, open, closing }
    var phase = Phase.idle
    var lift: CGFloat = 0

    static func opens(_ drag: CGSize, elapsed: TimeInterval) -> Bool {
        let up = -drag.height
        return up > abs(drag.width) * 1.25 && (up >= 56 || (up >= 28 && elapsed > 0 && elapsed <= 0.18))
    }

    func finish(_ open: Bool) {
        let animation: Animation? = UIAccessibility.isReduceMotionEnabled
            ? nil : .spring(response: 0.34, dampingFraction: 0.92)
        withAnimation(animation) {
            lift = 0
            phase = open ? .open : .closing
        } completion: {
            if self.phase == .closing { self.phase = .idle }
        }
    }

    func close() { finish(false) }
}

/// 单独观察拖动位移，避免带动导航栈和整个首页刷新。
struct MobileMorePanel: View {
    let pull: MobileMorePull
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var scroll = MobileScrollCoordinator()
    @GestureState private var down: CGFloat = 0

    var body: some View {
        if pull.phase != .idle {
            GeometryReader { proxy in
                let h = proxy.size.height * 0.88
                let shown = pull.phase == .open
                let visible = shown ? max(0, h - down) : (reduceMotion ? 0 : min(h, pull.lift))
                ZStack(alignment: .bottom) {
                    Color.black.opacity(0.32 * Double(visible / max(h, 1)))
                        .ignoresSafeArea()
                        .onTapGesture { pull.close() }
                    VStack(spacing: 0) {
                        ZStack {
                            Capsule().fill(env.theme.palette.textSecondary.opacity(0.35))
                                .frame(width: 36, height: 4)
                            HStack {
                                Text(MobileLocale.t("更多", "More", locale: locale)).font(.headline)
                                Spacer()
                                Button(MobileLocale.t("关闭", "Close", locale: locale)) { pull.close() }
                                    .frame(minWidth: 44, minHeight: 44)
                            }
                        }
                        .padding(.horizontal, 16)
                        .contentShape(Rectangle())
                        .simultaneousGesture(DragGesture(minimumDistance: 8, coordinateSpace: .global)
                            .updating($down) { value, state, _ in
                                state = max(0, value.translation.height)
                            }
                            .onEnded { value in
                                if value.translation.height >= 64 { pull.close() }
                            })
                        MobileMoreGridView(onSelection: pull.close)
                            .environment(scroll)
                    }
                    .frame(height: h)
                    .background(env.theme.palette.background)
                    .clipShape(UnevenRoundedRectangle(topLeadingRadius: 22, topTrailingRadius: 22))
                    .offset(y: h - visible)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                .clipped()
                .allowsHitTesting(shown)
                .accessibilityAddTraits(.isModal)
                .accessibilityAction(.escape) { pull.close() }
            }
            .background(alignment: .bottom) {
                if pull.phase == .open {
                    env.theme.palette.background.frame(height: 1).ignoresSafeArea(edges: .bottom)
                }
            }
        }
    }
}

/// 统一处理首页的点击、长按、上拉，避免手指抬起再触发一次点击。
struct TabPressTarget<Label: View>: View {
    let allowsPull: Bool
    let pull: MobileMorePull
    let pick: () -> Void
    let edit: () -> Void
    @ViewBuilder let label: () -> Label
    @Environment(\.locale) private var locale
    @GestureState private var touching = false
    @State private var start: Date?
    @State private var ignored = false
    @State private var hold: Task<Void, Never>?

    var body: some View {
        label()
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0, coordinateSpace: .global)
                .updating($touching) { _, flag, _ in flag = true }
                .onChanged { value in
                    if start == nil {
                        start = value.time
                        ignored = false
                        hold = Task { @MainActor in
                            try? await Task.sleep(for: .milliseconds(550))
                            guard !Task.isCancelled else { return }
                            ignored = true
                            edit()
                        }
                    }
                    guard !ignored else { return }
                    let delta = value.translation
                    if pull.phase != .tracking {
                        guard hypot(delta.width, delta.height) >= 9 else { return }
                        hold?.cancel()
                        guard allowsPull, -delta.height > abs(delta.width) * 1.25 else {
                            ignored = true
                            return
                        }
                        pull.phase = .tracking
                    }
                    pull.lift = max(0, -delta.height)
                }
                .onEnded { value in
                    defer { reset() }
                    guard !ignored, let start else { return }
                    if allowsPull && pull.phase == .tracking {
                        pull.finish(MobileMorePull.opens(value.translation, elapsed: value.time.timeIntervalSince(start)))
                    } else if hypot(value.translation.width, value.translation.height) < 9 {
                        pick()
                    }
                })
            .onChange(of: touching) { _, down in if !down { reset() } }
            .onDisappear { reset() }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { pick() }
            .accessibilityActions {
                if allowsPull {
                    Button(MobileLocale.t("更多", "More", locale: locale)) { pull.finish(true) }
                }
            }
            .accessibilityAction(named: Text(MobileLocale.t("编辑底栏", "Edit tabs", locale: locale))) { edit() }
    }

    private func reset() {
        hold?.cancel()
        start = nil
        if allowsPull && pull.phase == .tracking { pull.close() }
    }
}
