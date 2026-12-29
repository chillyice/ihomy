import SwiftUI

/// 对齐 Web 弹窗的标题、底栏和输入层，保留原生 sheet、键盘与日期选择。
struct EditorSheetStyle: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var typeSize
    let title: String
    let saving: Bool
    var canSave = true
    var cancelTitle = "取消"
    var saveTitle = "保存"
    let save: () -> Void

    func body(content: Content) -> some View {
        let palette = env.theme.palette
        return content
            .disabled(saving)
            .scrollDismissesKeyboard(.interactively)
            .safeAreaInset(edge: .top, spacing: 0) {
                HStack(spacing: 8) {
                    Text(title)
                        .font(.headline)
                        .foregroundStyle(palette.text)
                        .accessibilityAddTraits(.isHeader)
                    Spacer(minLength: 0)
                    Button { dismiss() } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("关闭")
                    .disabled(saving)
                }
                .padding(.leading, 18)
                .padding(.trailing, 6)
                .padding(.top, 6)
                .background(palette.card)
                .overlay(alignment: .bottom) { palette.border.frame(height: 1) }
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                let stacked = typeSize.isAccessibilitySize
                let layout = stacked ? AnyLayout(VStackLayout(alignment: .trailing, spacing: 8))
                                     : AnyLayout(HStackLayout(spacing: 12))
                layout {
                    if !stacked { Spacer(minLength: 0) }
                    Button(cancelTitle) { dismiss() }
                        .modifier(EditorActionStyle(palette: palette, prominent: false))
                        .keyboardShortcut(.cancelAction)
                        .disabled(saving)
                    Button(action: save) {
                        if saving {
                            ProgressView().tint(palette.brandText)
                        } else {
                            Text(saveTitle)
                        }
                    }
                    .modifier(EditorActionStyle(palette: palette, prominent: true))
                    .accessibilityLabel(saving ? "正在保存" : saveTitle)
                    .keyboardShortcut("s", modifiers: .command)
                    .disabled(saving || !canSave)
                    .opacity(canSave || saving ? 1 : 0.6)
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
                .liquidControlGroup(palette.isLiquid)
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .background(palette.isLiquid ? Color.clear : palette.card)
            }
            .background(palette.card.ignoresSafeArea())
            .tint(palette.brand)
            .toolbar(.hidden, for: .navigationBar)
            .interactiveDismissDisabled(saving)
    }
}

private struct EditorActionStyle: ViewModifier {
    let palette: ThemePalette
    let prominent: Bool
    @Environment(\.ihomyGlassEnabled) private var glassEnabled
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *), palette.isLiquid && glassEnabled && !reduceTransparency {
            if prominent {
                content.buttonStyle(.glassProminent).controlSize(.large)
            } else {
                content.buttonStyle(.glass).controlSize(.large)
            }
        } else if prominent {
            content.buttonStyle(WarmPrimaryButtonStyle(palette: palette))
        } else {
            content.buttonStyle(WarmGhostButtonStyle(palette: palette))
        }
    }
}

private struct EditorInputStyle: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let palette: ThemePalette
    let filled: Bool

    func body(content: Content) -> some View {
        let dark = env.theme.mode == .dusk
        let paper = !palette.isLiquid
        let fill = dark ? Color.white.opacity(0.04) : Color(hex: 0xFFFDF8)
        let stroke = dark ? Color(hex: 0xE8DCC8, opacity: 0.12) : Color(hex: 0xE4DDD0)
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        return content
            .padding(.horizontal, 10)
            .padding(.vertical, filled ? 8 : 5)
            .frame(minHeight: 40)
            .background(filled && paper ? fill : palette.card, in: shape)
            .overlay(shape.strokeBorder(filled && paper ? stroke : palette.border, lineWidth: 1))
    }
}

extension View {
    func editorInput(_ palette: ThemePalette, filled: Bool = true) -> some View {
        modifier(EditorInputStyle(palette: palette, filled: filled))
    }
}

/// 让单选项按可用宽度自动换行，选中状态也供 VoiceOver 读取。
struct EditorRadioGroup: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var selection: String
    let options: [(value: String, label: String)]
    var hint: (String) -> String = { _ in "" }

    var body: some View {
        let palette = env.theme.palette
        let dark = env.theme.mode == .dusk
        let stroke = dark ? Color(hex: 0xE8DCC8, opacity: 0.35) : Color(hex: 0xDCDFE6)
        WarmFlowLayout(spacing: 16) {
            ForEach(options.indices, id: \.self) { index in
                let option = options[index]
                let selected = selection == option.value
                Button {
                    selection = option.value
                } label: {
                    HStack(spacing: 8) {
                        Circle()
                            .fill(selected ? palette.brand : Color.clear)
                            .overlay(Circle().strokeBorder(selected ? palette.brand : stroke, lineWidth: 1))
                            .overlay { if selected { Circle().fill(Color.white).frame(width: 4, height: 4) } }
                            .frame(width: 14, height: 14)
                            .accessibilityHidden(true)
                        Text(option.label)
                            .font(.subheadline)
                            .foregroundStyle(selected ? palette.brand : palette.text)
                    }
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selected ? .isSelected : [])
                .accessibilityHint(Text(hint(option.value)))
            }
        }
        .accessibilityElement(children: .contain)
    }
}
