import SwiftUI

struct RootView: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        let palette = env.theme.palette
        let gate = env.session.accountGate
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
                } else if gate.phase == .checking {
                    SplashView()
                } else if gate.phase == .ready || gate.phase == .offline {
                    NativeMemberShell()
                        .modifier(AutomaticDisplayModifier())
                        .modifier(ReminderConfirmationModifier())
                        .modifier(FamilyToolPresenter())
                        .id("\(env.session.familyScopeKey):\(env.session.sessionGeneration)")
                } else {
                    AccountBoundaryView()
                        .id(env.session.sessionGeneration)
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
        .onChange(of: env.session.sessionGeneration) { _, _ in
            env.quickTool = nil
            env.shortcutBookDraft = nil
            env.reminderConfirmation = nil
        }
        .task(id: "\(env.session.state):\(env.session.sessionGeneration):\(gate.requestID)") {
            if env.session.state == .authenticated {
                if gate.phase == .checking {
                    await gate.reload(in: env, allowOffline: !gate.requested)
                }
                while gate.phase == .offline && !Task.isCancelled {
                    do { try await Task.sleep(for: .seconds(30)) } catch { break }
                    guard gate.phase == .offline else { break }
                    await gate.reload(in: env, allowOffline: true)
                }
            } else if env.session.state == .loggedOut {
                env.activateLoggedOutSession()
            }
        }
        .task(id: "\(env.session.sessionGeneration):\(gate.phase):\(env.session.familyScopeKey)") {
            await DailyPush.shared.synchronize(env)
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
            Task { await DailyPush.shared.synchronize(env) }
        }
        .onChange(of: gate.phase) { _, phase in
            if phase == .review || phase == .restricted {
                PhotoBackupManager.shared.detach()
                LocalSchedules.shared.reset()
                WidgetCredentials.clear()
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
            IhomyLogo(size: 56)
            Text("ihomy")
                .font(.title2.weight(.semibold))
                .foregroundStyle(env.theme.palette.text)
            ProgressView()
                .tint(env.theme.palette.brand)
        }
    }
}
