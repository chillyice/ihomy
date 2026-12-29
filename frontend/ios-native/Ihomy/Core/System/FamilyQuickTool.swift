import SwiftUI

enum FamilyQuickTool: String, Identifiable {
    case timer, scan
    var id: String { rawValue }
}

struct FamilyToolPresenter: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    func body(content: Content) -> some View {
        @Bindable var model = env
        content.sheet(item: $model.quickTool) { tool in
            if !env.session.isReview, env.session.accountGate.phase == .ready {
                NavigationStack {
                    ScrollView {
                        switch tool {
                        case .timer: KitchenTimerView().padding()
                        case .scan: FamilyScanView().padding()
                        }
                    }
                    .ihomyPageBackground(env.theme.palette)
                    .navigationTitle(tool == .timer ? "厨房计时" : "扫一扫")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { env.quickTool = nil }
                        }
                    }
                }
                .presentationDetents(tool == .timer ? [.medium, .large] : [.large])
            }
        }
        .onDisappear { env.quickTool = nil }
    }
}
