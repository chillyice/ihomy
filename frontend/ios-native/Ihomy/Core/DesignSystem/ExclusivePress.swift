import SwiftUI

private struct PressedKey: EnvironmentKey {
    static let defaultValue = false
}

extension EnvironmentValues {
    var exclusivePressActive: Bool {
        get { self[PressedKey.self] }
        set { self[PressedKey.self] = newValue }
    }
}

/// 长按和轻点只竞争本次手势。抬手、滚动取消或弹层打断后，都不留下等待消费的点击。
struct ExclusivePress: ViewModifier {
    let canHold: Bool
    let duration: Double
    let holdLabel: Text
    let tap: () -> Void
    let hold: () -> Void

    @GestureState private var pressed = false
    @Environment(\.isEnabled) private var enabled

    init(canHold: Bool, duration: Double = 0.45, holdLabel: Text = Text("多选"),
         tap: @escaping () -> Void, hold: @escaping () -> Void) {
        self.canHold = canHold
        self.duration = duration
        self.holdLabel = holdLabel
        self.tap = tap
        self.hold = hold
    }

    func body(content: Content) -> some View {
        if canHold {
            content
                .environment(\.exclusivePressActive, pressed)
                .simultaneousGesture(
                    LongPressGesture(minimumDuration: duration, maximumDistance: 10)
                        .exclusively(before: TapGesture())
                        .updating($pressed) { _, flag, _ in flag = true }
                        .onEnded { outcome in
                            guard enabled else { return }
                            switch outcome {
                            case .first: hold()
                            case .second: tap()
                            }
                        }
                )
                .accessibilityAction { if enabled { tap() } }
                .accessibilityAction(named: holdLabel) { if enabled { hold() } }
        } else {
            content
                .onTapGesture { if enabled { tap() } }
                .accessibilityAction { if enabled { tap() } }
        }
    }
}

/// 在 Button 的标签上使用同一组互斥手势，保留按钮语义和默认辅助操作。
struct ExclusivePressButtonStyle: PrimitiveButtonStyle {
    var canHold = true
    var duration: Double = 0.45
    var holdLabel = Text("多选")
    let hold: () -> Void

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Rectangle())
            .modifier(ExclusivePress(canHold: canHold, duration: duration, holdLabel: holdLabel,
                                     tap: { configuration.trigger() }, hold: hold))
    }
}
