import SwiftUI

/// 手机壳全部功能宫格(暖居 Web `MobileMoreGrid.vue` 的原生复刻)。
struct MobileMoreGridView: View {
    @Environment(AppEnvironment.self) private var env

    private let columns = Array(repeating: GridItem(.flexible(), spacing: 8), count: 4)

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                ForEach(ModuleCatalog.groups) { group in
                    VStack(alignment: .leading, spacing: 12) {
                        Text(group.title)
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.leading, 4)
                        LazyVGrid(columns: columns, spacing: 8) {
                            ForEach(group.modules) { module in
                                Button {
                                    env.router.open(module.route)
                                } label: {
                                    VStack(spacing: 6) {
                                        ZStack {
                                            RoundedRectangle(cornerRadius: 14, style: .continuous)
                                                .fill(palette.brand.opacity(0.08))
                                            Image(systemName: module.icon)
                                                .font(.system(size: 22, weight: .medium))
                                                .foregroundStyle(palette.brand)
                                        }
                                        .frame(width: 52, height: 52)
                                        Text(module.title)
                                            .font(.system(size: 12))
                                            .foregroundStyle(palette.text)
                                            .lineLimit(1)
                                            .minimumScaleFactor(0.8)
                                    }
                                    .frame(maxWidth: .infinity)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(.horizontal, 10)
                    .padding(.top, 14)
                    .padding(.bottom, 16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 16)
            .padding(.bottom, 80)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("全部功能")
        .navigationBarTitleDisplayMode(.inline)
        .ihomyWarmNavigationChrome()
    }
}
