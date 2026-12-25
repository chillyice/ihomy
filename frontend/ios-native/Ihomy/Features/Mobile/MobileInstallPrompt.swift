import SwiftUI

// MARK: - 安装提示(对齐 Web InstallPrompt.vue 的 iOS 路径)

/// iOS 无 `beforeinstallprompt`,Web 在挂载 4 秒后给出「添加到主屏幕」提示;
/// 关闭过一次后写入 `ihomy-install-dismissed` 不再出现。
/// 原生 App 本身已安装,这里保留 Web iOS Safari 的兜底提示行为(无触发安装 API,按钮为「知道了」)。
struct MobileInstallPrompt: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    @State private var visible = false

    private static let dismissKey = "ihomy-install-dismissed"

    var body: some View {
        let palette = env.theme.palette
        Group {
            if visible {
                sheet(palette: palette)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .animation(.easeOut(duration: 0.2), value: visible)
        .task {
            // Web onMounted:setTimeout(show, 4000)
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            guard !Task.isCancelled else { return }
            showIfNeeded()
        }
    }

    private func showIfNeeded() {
        guard !UserDefaults.standard.bool(forKey: Self.dismissKey) else { return }
        withAnimation(.easeOut(duration: 0.2)) {
            visible = true
        }
    }

    private func dismiss() {
        // Web iosHint / dismiss 都写入 localStorage 的 '1',再次进入不再弹。
        UserDefaults.standard.set(true, forKey: Self.dismissKey)
        withAnimation(.easeOut(duration: 0.2)) {
            visible = false
        }
    }

    private func sheet(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(MobileLocale.t("安装 ihomy 到主屏幕", "Install ihomy to home screen", locale: locale))
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(MobileLocale.t("点击分享按钮 → 添加到主屏幕", "Tap Share button → Add to Home Screen", locale: locale))
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                        .padding(.top, 2)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Button(action: dismiss) {
                    Text(MobileLocale.t("知道了", "Got it", locale: locale))
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.text)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 5)
                        .background(Capsule().fill(palette.cardSecondary))
                        .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
                        .contentShape(Capsule())
                }
                .buttonStyle(MobileInstallPromptButtonStyle())
                .accessibilityLabel(MobileLocale.t("知道了", "Got it", locale: locale))

                Button(action: dismiss) {
                    ZStack {
                        Capsule()
                            .fill(palette.textSecondary)
                            .frame(width: 14, height: 1.5)
                            .rotationEffect(.degrees(45))
                        Capsule()
                            .fill(palette.textSecondary)
                            .frame(width: 14, height: 1.5)
                            .rotationEffect(.degrees(-45))
                    }
                    .frame(width: 20, height: 20)
                    .contentShape(Rectangle())
                }
                .buttonStyle(MobileInstallPromptButtonStyle())
                .accessibilityLabel(MobileLocale.t("关闭", "Close", locale: locale))
            }
            .frame(maxWidth: 640)
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 12)
            .frame(maxWidth: .infinity)
        }
        .background {
            Group {
                if palette.isWarm {
                    WarmPaperSurfaceBackground(palette: palette)
                } else {
                    palette.card
                }
            }
            .ignoresSafeArea(edges: .bottom)
        }
        .overlay(alignment: .top) {
            Rectangle()
                .fill(Color.black.opacity(0.08))
                .frame(height: 1)
        }
        .shadow(color: Color.black.opacity(0.08), radius: 8, x: 0, y: -4)
    }
}

private struct MobileInstallPromptButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(configuration.isPressed ? 0.68 : 1)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }
}
