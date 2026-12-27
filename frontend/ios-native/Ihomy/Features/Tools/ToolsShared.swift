import SwiftUI
import UIKit

// 工具箱共用的小组件。全部以 Tools 前缀命名，仅服务 Tools / Standalone 页面。

enum ToolsUI {
    static func mono(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font {
        .system(size: size, weight: weight, design: .monospaced)
    }

    static func adaptiveColumns(minWidth: CGFloat, spacing: CGFloat = 12) -> [GridItem] {
        [GridItem(.adaptive(minimum: minWidth), spacing: spacing, alignment: .top)]
    }

    @MainActor
    static func copy(_ text: String, env: AppEnvironment) {
        UIPasteboard.general.string = text
        env.showMobileToast("已复制", style: .success)
    }

    @MainActor
    static func writeTempFile(name: String, data: Data) -> URL? {
        let safe = name.replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: ":", with: "_")
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-tools", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let url = dir.appendingPathComponent(safe)
        do {
            try data.write(to: url, options: .atomic)
            return url
        } catch {
            return nil
        }
    }

    static func decodeDataURLImage(_ dataURL: String) -> UIImage? {
        let base64: String
        if let comma = dataURL.firstIndex(of: ",") {
            base64 = String(dataURL[dataURL.index(after: comma)...])
        } else {
            base64 = dataURL
        }
        guard let data = Data(base64Encoded: base64) else { return nil }
        return UIImage(data: data)
    }

    static func formatBytes(_ bytes: Int) -> String {
        if bytes < 1024 { return "\(bytes) B" }
        if bytes < 1024 * 1024 { return String(format: "%.1f KB", Double(bytes) / 1024) }
        return String(format: "%.2f MB", Double(bytes) / 1024 / 1024)
    }
}

/// 分段切换(对齐 Element Plus radio-button / 筛选 pill)。
struct ToolsSegmented<Value: Hashable>: View {
    @Environment(AppEnvironment.self) private var env
    let options: [(value: Value, title: String)]
    @Binding var selection: Value
    var compact: Bool = true

    var body: some View {
        let palette = env.theme.palette
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 4) {
                ForEach(Array(options.enumerated()), id: \.offset) { _, item in
                    let active = item.value == selection
                    Button {
                        selection = item.value
                    } label: {
                        Text(item.title)
                            .font(.system(size: compact ? 12 : 13, weight: active ? .semibold : .regular))
                            .foregroundStyle(active ? palette.brandText : palette.textSecondary)
                            .padding(.horizontal, compact ? 10 : 12)
                            .padding(.vertical, compact ? 6 : 7)
                            .background(
                                active ? palette.brand : Color.clear,
                                in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(3)
            .background(palette.cardSecondary.opacity(palette.isWarm ? 0.72 : 0.9), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
    }
}

struct ToolsHintText: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var body: some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(env.theme.palette.textTertiary)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
    }
}

struct ToolsFieldLabel: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var unit: String?
    var body: some View {
        HStack(spacing: 4) {
            Text(title)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(env.theme.palette.textSecondary)
            if let unit {
                Text(unit)
                    .font(.system(size: 11.5))
                    .foregroundStyle(env.theme.palette.textTertiary)
            }
        }
    }
}

struct ToolsTile: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    let value: String
    var note: String?
    var emphasis: Bool = false

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Text(value)
                .font(.system(size: 19, weight: .bold))
                .foregroundStyle(emphasis ? (palette.isWarm ? palette.accent : palette.brand) : palette.text)
                .lineLimit(2)
                .minimumScaleFactor(0.65)
            if let note, !note.isEmpty {
                Text(note)
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
                    .lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(
            emphasis ? palette.brand.opacity(palette.isWarm ? 0.12 : 0.16) : palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 0.45),
            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(emphasis ? palette.brand.opacity(0.28) : palette.border, lineWidth: 1)
        )
    }
}

/// 原生分享/存储面板:用于把工具生成的文件交给系统「存储到文件」或分享。
struct ToolsShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

struct ToolsShareFile: Identifiable {
    let id = UUID()
    let url: URL
}

/// 工具顶部横向标签栏(对齐 PageToolbar 的左侧分段 + 右侧操作)。
struct ToolsToolbarBar<Leading: View, Trailing: View>: View {
    @Environment(AppEnvironment.self) private var env
    @ViewBuilder let leading: () -> Leading
    @ViewBuilder let trailing: () -> Trailing

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .center, spacing: 10) {
            leading()
            Spacer(minLength: 8)
            trailing()
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background {
            if palette.isWarm {
                WarmPaperHeaderBackground(palette: palette)
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous).fill(palette.card)
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: palette.isWarm ? 5 : 16, style: .continuous)
                .strokeBorder(palette.border.opacity(0.6), lineWidth: 1)
        )
    }
}

/// 页面标题(工具栏左侧的 `.section-label`)。
struct ToolsPageTitle: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var body: some View {
        Text(title)
            .font(.system(size: 16, weight: .semibold))
            .foregroundStyle(env.theme.palette.text)
            .lineLimit(1)
    }
}

/// 结果/错误提示条。
struct ToolsNotice: View {
    @Environment(AppEnvironment.self) private var env
    let message: String
    var danger: Bool = true
    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: danger ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                .font(.system(size: 13))
                .foregroundStyle(danger ? palette.danger : palette.green)
            Text(message)
                .font(.footnote)
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(10)
        .background((danger ? palette.danger : palette.green).opacity(0.09), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

/// 小数输入框:数字键盘,保留字符串输入以复现 Web 输入框的行为与校验。
struct ToolsNumberField: View {
    @Environment(AppEnvironment.self) private var env
    let placeholder: String
    @Binding var text: String
    var body: some View {
        TextField(placeholder, text: $text)
            .keyboardType(.decimalPad)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .font(.system(size: 14, weight: .medium))
            .foregroundStyle(env.theme.palette.text)
            .ihomyField(palette: env.theme.palette)
    }
}

/// 展示可滚动文本的等宽代码块。
struct ToolsCodeBlock: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var body: some View {
        let palette = env.theme.palette
        ScrollView(.horizontal, showsIndicators: true) {
            Text(text)
                .font(ToolsUI.mono(12))
                .foregroundStyle(palette.text)
                .textSelection(.enabled)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}
