import SwiftUI

/// 新增 / 编辑积分商品(对应 Web `Points.vue` 的商品编辑对话框)。
struct PointsProductEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let product: PointsProduct?
    let onSaved: () -> Void

    @State private var name: String
    @State private var icon: String
    @State private var points: Int
    @State private var stock: Int
    @State private var perLimit: Int
    @State private var enabled: Int
    @State private var saving = false
    @State private var errorText: String?

    init(product: PointsProduct?, onSaved: @escaping () -> Void) {
        self.product = product
        self.onSaved = onSaved
        _name = State(initialValue: product?.name ?? "")
        _icon = State(initialValue: product?.icon ?? "")
        _points = State(initialValue: product?.points ?? 10)
        _stock = State(initialValue: product?.stock ?? -1)
        _perLimit = State(initialValue: product?.perLimit ?? 1)
        _enabled = State(initialValue: product?.enabled ?? 1)
    }

    private var isEditing: Bool { product != nil }

    private var title: String {
        isEditing ? "编辑商品" : "上架商品"
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText, !errorText.isEmpty {
                        ErrorBanner(message: errorText)
                    }
                    fieldBlock(label: "商品名") {
                        textField("如：洗碗券、陪伴券", text: $name)
                            .onChange(of: name) { _, newValue in
                                if newValue.count > 50 {
                                    name = String(newValue.prefix(50))
                                }
                            }
                    }
                    fieldBlock(label: "图标（emoji）") {
                        textField("如 🍽️ 或留空", text: $icon)
                            .onChange(of: icon) { _, newValue in
                                if newValue.count > 4 {
                                    icon = String(newValue.prefix(4))
                                }
                            }
                    }
                    fieldBlock(label: "积分") {
                        PointsNumberField(value: $points, minimum: 1, palette: palette)
                    }
                    if env.layout.isMobileLayout {
                        fieldBlock(label: "库存（-1 不限量）") {
                            PointsNumberField(value: $stock, minimum: -1, palette: palette)
                        }
                        fieldBlock(label: "每人限兑（0 不限）") {
                            PointsNumberField(value: $perLimit, minimum: 0, palette: palette)
                        }
                    } else {
                        HStack(alignment: .top, spacing: 12) {
                            fieldBlock(label: "库存（-1 不限量）") {
                                PointsNumberField(value: $stock, minimum: -1, palette: palette)
                            }
                            fieldBlock(label: "每人限兑（0 不限）") {
                                PointsNumberField(value: $perLimit, minimum: 0, palette: palette)
                            }
                        }
                    }
                    fieldBlock(label: "上架状态") {
                        Toggle(isOn: Binding(
                            get: { enabled == 1 },
                            set: { enabled = $0 ? 1 : 0 }
                        )) {
                            Text(enabled == 1 ? "上架" : "下架")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.text)
                        }
                        .tint(palette.brand)
                    }
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 16 : 20)
                .padding(.vertical, 16)
                .frame(maxWidth: 420, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
            .background {
                if palette.isWarm {
                    if env.layout.isMobileLayout {
                        WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
                    } else {
                        WarmPaperBackground(palette: palette)
                    }
                } else {
                    palette.background.ignoresSafeArea()
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .safeAreaInset(edge: .bottom) {
                footer(palette: palette)
            }
            .interactiveDismissDisabled(saving)
        }
    }

    @ViewBuilder
    private func fieldBlock<Content: View>(label: String, @ViewBuilder content: () -> Content) -> some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func textField(_ placeholder: String, text: Binding<String>) -> some View {
        let palette = env.theme.palette
        return TextField(placeholder, text: text)
            .font(.system(size: 14))
            .foregroundStyle(palette.text)
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .background(
                palette.backgroundSecondary.opacity(0.45),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .disabled(saving)
    }

    private func footer(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Spacer(minLength: 0)
            Button("取消") {
                dismiss()
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: false))
            .disabled(saving)

            Button {
                Task { await save() }
            } label: {
                ZStack {
                    Text("保存")
                        .opacity(saving ? 0 : 1)
                    if saving {
                        ProgressView()
                            .controlSize(.small)
                            .tint(palette.brandText)
                    }
                }
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: false))
            .disabled(saving)
            .accessibilityLabel("保存")
        }
        .padding(.horizontal, env.layout.isMobileLayout ? 16 : 20)
        .padding(.vertical, 10)
        .background(palette.card.opacity(0.96))
        .overlay(alignment: .top) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
    }

    @MainActor
    private func save() async {
        guard !saving else { return }
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty else {
            errorText = "请填写商品名"
            return
        }
        saving = true
        errorText = nil
        defer { saving = false }
        let payload = PointsProductPayload(
            name: trimmedName,
            icon: icon,
            points: max(1, points),
            stock: max(-1, stock),
            perLimit: max(0, perLimit),
            enabled: enabled == 1 ? 1 : 0
        )
        do {
            if let product {
                try await env.api.putVoid("/points/products/\(product.id)", body: payload)
            } else {
                try await env.api.postVoid("/points/products", body: payload)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 整数输入 + 步进按钮(替代 Web `el-input-number`,支持负数下限如库存 -1)。
struct PointsNumberField: View {
    @Binding var value: Int
    let minimum: Int
    let palette: ThemePalette

    @State private var text: String = ""

    var body: some View {
        HStack(spacing: 0) {
            stepButton(systemName: "minus") {
                value = max(minimum, value - 1)
            }
            TextField("", text: $text)
                .keyboardType(.numbersAndPunctuation)
                .multilineTextAlignment(.center)
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity)
                .frame(height: 36)
                .onChange(of: text) { _, newValue in
                    let trimmed = newValue.trimmingCharacters(in: .whitespaces)
                    if trimmed.isEmpty || trimmed == "-" {
                        return
                    }
                    if let parsed = Int(trimmed) {
                        let clamped = max(minimum, parsed)
                        value = clamped
                        if clamped != parsed {
                            text = String(clamped)
                        }
                    } else {
                        text = String(value)
                    }
                }
                .onChange(of: value) { _, newValue in
                    if Int(text.trimmingCharacters(in: .whitespaces)) != newValue {
                        text = String(newValue)
                    }
                }
                .onAppear {
                    text = String(value)
                }
            stepButton(systemName: "plus") {
                value = max(minimum, value + 1)
            }
        }
        .background(
            palette.backgroundSecondary.opacity(0.45),
            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func stepButton(systemName: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 36, height: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
