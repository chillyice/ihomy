import SwiftUI

enum IhomyAppIcon: String, CaseIterable {
    case windowDark = "window-dark"
    case windowLight = "window-light"
    case leafDark = "leaf-dark"
    case leafLight = "leaf-light"

    static let storageKey = "ihomy:app-icon"
    var imageName: String { "preview-\(rawValue)" }
    var alternateName: String? { self == .windowDark ? nil : rawValue }

    init(alternateName: String?) {
        self = alternateName.flatMap(Self.init(rawValue:)) ?? .windowDark
    }
}

/// 使用安装包里的应用图标，冷启动和离线时也能直接显示。
struct IhomyLogo: View {
    @AppStorage(IhomyAppIcon.storageKey) private var icon: IhomyAppIcon = .windowDark
    let size: CGFloat
    var cornerRadius: CGFloat? = nil

    var body: some View {
        Image(icon.imageName)
            .resizable()
            .interpolation(.high)
            .scaledToFit()
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius ?? size * 0.22, style: .continuous))
            .accessibilityHidden(true)
    }
}
