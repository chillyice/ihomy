import SwiftUI

@main
struct IhomyApp: App {
    @State private var env = AppEnvironment()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(env)
                .preferredColorScheme(env.theme.preferredColorScheme)
                .task {
                    env.session.bootstrap()
                    env.theme.refreshAutoMode()
                }
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active {
                        env.theme.refreshAutoMode()
                    }
                }
        }
    }
}
