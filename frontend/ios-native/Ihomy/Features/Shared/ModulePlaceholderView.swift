import SwiftUI

/// 尚未原生实现的模块占位页(随阶段推进逐个替换)。
struct PlaceholderModuleView: View {
    @Environment(AppEnvironment.self) private var env

    let title: String
    let icon: String
    let note: String

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            VStack(spacing: 16) {
                ZStack {
                    RoundedRectangle(cornerRadius: 22, style: .continuous)
                        .fill(palette.brand.opacity(0.12))
                    Image(systemName: icon)
                        .font(.system(size: 38, weight: .medium))
                        .foregroundStyle(palette.brand)
                }
                .frame(width: 84, height: 84)
                Text(title)
                    .font(.title2.weight(.semibold))
                    .foregroundStyle(palette.text)
                Text(note)
                    .font(.subheadline)
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 32)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}
