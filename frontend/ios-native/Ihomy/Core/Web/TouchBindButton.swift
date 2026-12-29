import SwiftUI

struct TouchBindButton: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    let kind: String
    let id: String

    var body: some View {
        if WarmFeatureGateVisibility.isVisible(featureId: "touch", userId: env.session.user?.id),
           let role = env.session.user?.role, role == "OWNER" || role == "MEMBER",
           id.range(of: #"^(?:[1-9][0-9]{0,18}|[a-fA-F0-9]{32}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12})$"#, options: .regularExpression) != nil {
            Button {
                env.router.open(.web(path: "/touch?kind=\(kind)&id=\(id)",
                                     title: MobileLocale.t("一碰即达", "Tap to open", locale: locale)))
            } label: {
                Label(MobileLocale.t("绑定 NFC 标签", "Link NFC tag", locale: locale),
                      systemImage: "wave.3.right.circle")
                    .font(.subheadline)
                    .frame(minHeight: 44)
            }
        }
    }
}
