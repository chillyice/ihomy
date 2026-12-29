import SwiftUI
import UIKit

enum PrivateSection: String, CaseIterable {
    case book, health

    var title: String { self == .book ? "记账本" : "个人健康" }
    func key(for user: Int64) -> String { "ihomy:protectedPage:\(user):\(rawValue)" }
}

/// Authorization lives only in this page instance, never in the shared group.
struct PageIdentity: Equatable {
    let section: PrivateSection
    let scope: String
    let generation: Int
    let configuration: Int
}

struct ProtectedPage<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    @State private var granted: PageIdentity?
    @State private var failed = false
    let section: PrivateSection
    @ViewBuilder let content: () -> Content

    private var identity: PageIdentity {
        PageIdentity(section: section, scope: env.session.familyScopeKey, generation: env.session.sessionGeneration,
                     configuration: env.appLock.pageRevision)
    }

    var body: some View {
        let session = env.session
        if session.isReview {
            Text("演示家庭不使用本机私人页面。")
        } else if !env.appLock.protects(section, user: session.user?.id) {
            content()
        } else if granted == identity && session.isLoggedIn &&
                    !env.appLock.requiresLock(for: session.user?.id) {
            content().privacySensitive()
        } else {
            VStack(spacing: 16) {
                Image(systemName: "lock.fill").font(.title).accessibilityHidden(true)
                Text("\(section.title)已锁定").font(.headline)
                if failed {
                    Text("验证未完成，请重试。").font(.callout).foregroundStyle(env.theme.palette.textSecondary)
                }
                Button("验证身份") {
                    let request = identity
                    Task { @MainActor in
                        let ok = await env.appLock.confirmPage(section, session: session)
                        guard request == identity else { return }
                        failed = !ok
                        if ok { granted = request }
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: env.theme.palette, compact: true))
                .disabled(env.appLock.authenticating)
            }
            .padding()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .foregroundStyle(env.theme.palette.brand)
        }
    }
}

/// A root SwiftUI overlay sits below presented sheets. Cover only this host window
/// as its own scene leaves the foreground. Never enumerate other scenes or system windows.
struct PreviewShield: UIViewRepresentable {
    func makeUIView(context: Context) -> Anchor { Anchor() }
    func updateUIView(_ uiView: Anchor, context: Context) {}
    static func dismantleUIView(_ uiView: Anchor, coordinator: ()) { uiView.detach() }

    final class Anchor: UIView {
        private let cover = UIView()

        override func didMoveToWindow() {
            super.didMoveToWindow()
            detach()
            guard let scene = window?.windowScene else { return }
            isUserInteractionEnabled = false
            let center = NotificationCenter.default
            center.addObserver(self, selector: #selector(hideContent), name: UIScene.willDeactivateNotification, object: scene)
            center.addObserver(self, selector: #selector(hideContent), name: UIScene.didEnterBackgroundNotification, object: scene)
            center.addObserver(self, selector: #selector(revealContent), name: UIScene.didActivateNotification, object: scene)
            if scene.activationState != .foregroundActive { conceal() }
        }

        func detach() {
            NotificationCenter.default.removeObserver(self)
            cover.removeFromSuperview()
        }

        @objc private func hideContent(_ note: Notification) { conceal() }
        @objc private func revealContent(_ note: Notification) { cover.removeFromSuperview() }

        private func conceal() {
            guard let window else { return }
            cover.frame = window.bounds
            cover.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            cover.backgroundColor = .systemBackground
            cover.accessibilityViewIsModal = true
            if cover.superview !== window { window.addSubview(cover) }
            window.bringSubviewToFront(cover)
        }
    }
}
