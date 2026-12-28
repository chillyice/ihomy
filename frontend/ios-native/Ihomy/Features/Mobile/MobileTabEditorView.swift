import SwiftUI

/// 底部导航配置抽屉:对应 Web `MobileTabEditor.vue`。
/// - 5 格预览,点击选中后从下方功能池里选一个放入;
/// - 该功能已在别的格 → 两格互换;选完自动后移一格(不自动关闭);
/// - 恢复默认重置为 `home / more / capture / album / me` 且选中中间格。
struct MobileTabEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    @State private var selected = 2

    private let slotColumns = Array(repeating: GridItem(.flexible(), spacing: 6), count: 5)
    private let candidateColumns = Array(repeating: GridItem(.flexible(), spacing: 6), count: 4)

    private var tabs: [ResolvedMobileTab] {
        env.mobileTabs.tabs(env: env)
    }

    private var candidates: [MobileTabCandidate] {
        let layout = codes
        return env.mobileTabs.candidates(env: env).filter { candidate in
            guard let index = layout.firstIndex(of: candidate.code) else { return true }
            return MobileNavigation.editableSlots.contains(index)
        }
    }

    private var codes: [String] {
        env.mobileTabs.codes(env: env)
    }

    var body: some View {
        let palette = env.theme.palette
        ZStack(alignment: .top) {
            palette.card.ignoresSafeArea()

            // 抽屉抓手:36×5,顶 7pt,文字次要色 35%。
            Capsule()
                .fill(palette.textSecondary.opacity(0.35))
                .frame(width: 36, height: 5)
                .padding(.top, 7)

            VStack(spacing: 0) {
                HStack {
                    Text(MobileLocale.t("底部导航", "Bottom bar", locale: locale))
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer()
                    Button(MobileLocale.t("完成", "Done", locale: locale)) {
                        env.mobileTabs.editorOpen = false
                    }
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.brand)
                    .buttonStyle(.plain)
                }
                .background {
                    if palette.isWarm {
                        // Web `.editor-head.paper-heading`:纸纹在下,86% 卡片薄雾渐变在上。
                        ZStack {
                            Image("PaperGrain")
                                .resizable(resizingMode: .tile)
                            LinearGradient(
                                colors: [palette.card.opacity(0.86), palette.card],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        }
                    }
                }
                .padding(.top, 22)

                Text(MobileLocale.t("选中第 3 或第 4 格，再选择功能。", "Choose slot 3 or 4, then pick a feature.", locale: locale))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, 4)

                slotRow(palette: palette)
                    .padding(.top, 14)

                Text(MobileLocale.t("选择第 \(selected + 1) 格的功能", "Pick a feature for slot \(selected + 1)", locale: locale))
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, 18)

                ScrollView {
                    LazyVGrid(columns: candidateColumns, spacing: 14) {
                        ForEach(candidates) { candidate in
                            candidateCell(candidate, palette: palette)
                        }
                    }
                    .padding(.vertical, 12)
                }

                Button(MobileLocale.t("恢复默认", "Reset", locale: locale)) {
                    env.mobileTabs.reset(env: env)
                    selected = 2
                }
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.text)
                .buttonStyle(.plain)
                .padding(.top, 4)
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 16)
        }
        .onAppear { selected = 2 }
        .onChange(of: env.mobileTabs.editorOpen) { _, open in
            if open { selected = 2 }
        }
    }

    // MARK: - 五格预览

    private func slotRow(palette: ThemePalette) -> some View {
        LazyVGrid(columns: slotColumns, spacing: 6) {
            ForEach(Array(tabs.enumerated()), id: \.offset) { index, tab in
                let picked = index == selected
                Button {
                    selected = index
                } label: {
                    VStack(spacing: 4) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .fill(tab.capture ? palette.brand : palette.brand.opacity(0.10))
                            Image(systemName: symbol(for: tab.code))
                                .font(.system(size: 19, weight: .medium))
                                .foregroundStyle(tab.capture ? Color.white : env.theme.primaryColor)
                        }
                        .frame(width: 34, height: 34)

                        Text(tab.displayTitle)
                            .font(.system(size: 11))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                            .truncationMode(.tail)
                            .frame(maxWidth: .infinity)
                    }
                    .padding(.vertical, 6)
                    .padding(.horizontal, 2)
                    .frame(maxWidth: .infinity)
                    .background(
                        picked ? palette.brand.opacity(0.10) : Color.clear,
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(picked ? palette.brand : Color.clear, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
                .disabled(!MobileNavigation.editableSlots.contains(index))
                .opacity(MobileNavigation.editableSlots.contains(index) ? 1 : 0.55)
                .accessibilityLabel(MobileLocale.t("第 \(index + 1) 格", "Slot \(index + 1)", locale: locale))
            }
        }
        .padding(.vertical, 10)
        .padding(.horizontal, 6)
        .background {
            // Web `.slot-row` 先铺 3%/5% 黑白色，再叠 `.paper-surface` 的 86% 卡片薄雾 + 纸纹。
            if palette.isWarm {
                ZStack {
                    env.theme.mode == .dusk ? Color.white.opacity(0.05) : Color.black.opacity(0.03)
                    Image("PaperGrain")
                        .resizable(resizingMode: .tile)
                    palette.card.opacity(0.86)
                }
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            } else {
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(env.theme.mode == .dusk ? Color.white.opacity(0.05) : Color.black.opacity(0.03))
            }
        }
    }

    // MARK: - 候选功能

    private func candidateCell(_ candidate: MobileTabCandidate, palette: ThemePalette) -> some View {
        let usedIndex = codes.firstIndex(of: candidate.code)
        let title = candidate.title.flatMap { $0.isEmpty ? nil : $0 }
            ?? candidate.titleKey.flatMap { ResolvedMobileTab.title(forKey: $0) }
            ?? candidate.code
        return Button {
            assign(candidate.code)
        } label: {
            VStack(spacing: 5) {
                ZStack(alignment: .topTrailing) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 13, style: .continuous)
                            .fill(palette.brand.opacity(0.08))
                        Image(systemName: symbol(for: candidate.code))
                            .font(.system(size: 22, weight: .medium))
                            .foregroundStyle(env.theme.primaryColor)
                    }
                    .frame(width: 46, height: 46)
                    .overlay(
                        RoundedRectangle(cornerRadius: 13, style: .continuous)
                            .strokeBorder(usedIndex != nil ? palette.brand : Color.clear, lineWidth: 2)
                    )

                    if let usedIndex {
                        Text("\(usedIndex + 1)")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 16, height: 16)
                            .background(palette.brand, in: Circle())
                            .offset(x: 4, y: -4)
                    }
                }
                .frame(width: 46, height: 46)

                Text(title)
                    .font(.system(size: 11))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(maxWidth: .infinity)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(MobileCandidateButtonStyle())
        .accessibilityLabel(title)
    }

    private func symbol(for code: String) -> String {
        switch code {
        case "home": return "house.fill"
        case "more": return "square.grid.2x2"
        case "me": return "person"
        case "capture": return "camera"
        default: return MobileNavigation.iconSymbol(for: code)
        }
    }

    private func assign(_ code: String) {
        var next = codes
        if let existing = next.firstIndex(of: code), existing != selected {
            next[existing] = next[selected]
        }
        if selected < next.count {
            next[selected] = code
        }
        _ = env.mobileTabs.save(next, env: env)
        if selected < MobileNavigation.editableSlots.upperBound {
            selected += 1
        }
    }
}

private struct MobileCandidateButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.opacity(configuration.isPressed ? 0.7 : 1)
    }
}
