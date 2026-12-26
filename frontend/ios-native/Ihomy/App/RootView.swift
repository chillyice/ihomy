import SwiftUI

struct RootView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            if palette.isWarm {
                WarmPaperBackground(palette: palette)
            } else {
                palette.background.ignoresSafeArea()
            }
            switch env.session.state {
            case .booting:
                SplashView()
            case .loggedOut:
                if let share = env.router.publicShare {
                    NavigationStack {
                        RouteDestination(route: share)
                            .toolbar {
                                ToolbarItem(placement: .cancellationAction) {
                                    Button("关闭") { env.router.publicShare = nil }
                                }
                            }
                    }
                    .id(share)
                } else {
                    LoginView()
                }
            case .mustChangePassword:
                ForcePasswordChangeView()
            case .authenticated:
                if env.appLock.requiresLock(for: env.session.user?.id) {
                    DeviceLockView()
                } else {
                    MainTabView()
                        .modifier(AutomaticDisplayModifier())
                        .id("\(env.session.familyScopeKey):\(env.session.sessionGeneration)")
                }
            }
        }
        .background {
            GeometryReader { proxy in
                Color.clear
                    .onAppear { env.layout.update(size: proxy.size) }
                    .onChange(of: proxy.size) { _, size in
                        env.layout.update(size: size)
                    }
            }
            .ignoresSafeArea()
        }
        .tint(env.theme.palette.brand)
        .animation(.easeInOut(duration: 0.2), value: env.session.state)
        .onChange(of: env.session.isLoggedIn ? env.session.user?.id : nil, initial: true) { _, user in
            env.appLock.bind(user: user)
        }
        .task(id: env.session.state) {
            if env.session.state == .authenticated {
                env.activateAuthenticatedSession()
            } else if env.session.state == .loggedOut {
                env.activateLoggedOutSession()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .ihomyInternalDeepLink)) { note in
            if let url = note.object as? URL {
                env.handle(url: url)
            }
        }
    }
}

private struct SplashView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: "house.fill")
                .font(.system(size: 44, weight: .semibold))
                .foregroundStyle(env.theme.palette.brand)
            Text("ihomy")
                .font(.title2.weight(.semibold))
                .foregroundStyle(env.theme.palette.text)
            ProgressView()
                .tint(env.theme.palette.brand)
        }
    }
}
