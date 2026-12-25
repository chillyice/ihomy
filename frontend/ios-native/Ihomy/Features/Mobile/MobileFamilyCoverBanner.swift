import SwiftUI

/// 家庭封面门脸:逐条翻译 Web `FamilyCoverBanner.vue`。
/// 16:9 圆角 14,底部黑色渐暗(透明→黑 55%)压家庭名与简介;纯展示不挂点击。
struct MobileFamilyCoverBanner: View {
    let name: String
    let coverImage: String
    let description: String

    var body: some View {
        Color.clear
            .aspectRatio(16.0 / 9.0, contentMode: .fit)
            .background(Color.black.opacity(0.06))
            .overlay(
                RemoteImage(path: coverImage, thumbnail: false)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .accessibilityLabel(name)
            )
            .overlay(alignment: .bottom) {
                if !name.isEmpty || !description.isEmpty {
                    VStack(alignment: .leading, spacing: 0) {
                        if !name.isEmpty {
                            Text(name)
                                .font(.system(size: 18, weight: .semibold))
                                .tracking(0.36)
                                .lineLimit(1)
                                .truncationMode(.tail)
                                .shadow(color: Color.black.opacity(0.35), radius: 3, x: 0, y: 1)
                        }
                        if !description.isEmpty {
                            Text(description)
                                .font(.system(size: 12))
                                .opacity(0.86)
                                .lineLimit(1)
                                .truncationMode(.tail)
                                .padding(.top, 3)
                        }
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, 28)
                    .padding(.horizontal, 18)
                    .padding(.bottom, 14)
                    .background(
                        LinearGradient(
                            colors: [Color.black.opacity(0.55), Color.black.opacity(0)],
                            startPoint: .bottom,
                            endPoint: .top
                        )
                    )
                    .allowsHitTesting(false)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}
