import SwiftUI

struct AccountBoundaryView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var checked = false

    var body: some View {
        let gate = env.session.accountGate
        let palette = env.theme.palette
        if gate.phase == .restricted {
            NavigationStack {
                StoreAccountView()
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("退出登录") { Task { await env.signOut() } }
                        }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("重新检查") { Task { await gate.reload(in: env) } }
                        }
                    }
            }
        } else {
            let frame = RoundedRectangle(cornerRadius: 18, style: .continuous)
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    AuthAppIcon(size: 38, palette: palette, cornerRadius: 10)
                    VStack(alignment: .leading, spacing: 4) {
                        Text("隐私协议")
                            .font(.system(size: 20, weight: .semibold))
                            .foregroundStyle(palette.text)
                        if gate.policy != nil {
                            Text("请阅读新版协议，同意后即可继续使用 ihomy。")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
                if let policy = gate.policy {
                    let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
                    ScrollView {
                        AuthAgreementTextView(policy: policy)
                            .padding(14)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .id(gate.revision)
                    .frame(minHeight: 84)
                    .background(palette.background, in: shape)
                    .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
                    Button { checked.toggle() } label: {
                        HStack(spacing: 8) {
                            Image(systemName: checked ? "checkmark.square.fill" : "square")
                                .foregroundStyle(checked ? palette.leafInk : palette.textSecondary)
                            Text("我已阅读并同意《隐私协议》")
                                .font(.system(size: 14))
                                .foregroundStyle(palette.text)
                        }
                        .frame(maxWidth: .infinity, minHeight: 36, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(checked ? .isSelected : [])
                    .disabled(gate.saving)
                } else {
                    Text("暂时无法确认协议版本，请检查网络后重试。")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textSecondary)
                }
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 10) { actions }.fixedSize(horizontal: true, vertical: false)
                    VStack(spacing: 8) { actions }
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
                .disabled(gate.saving)
                .buttonStyle(.plain)
                .font(.system(size: 14, weight: .medium))
            }
            .padding(18)
            .frame(maxWidth: 540, maxHeight: gate.policy == nil ? nil : 680, alignment: .leading)
            .background(palette.card, in: frame)
            .overlay(frame.strokeBorder(palette.border, lineWidth: 1))
            .padding(14)
            .onChange(of: gate.revision) { _, _ in checked = false }
        }
    }

    @ViewBuilder private var actions: some View {
        let gate = env.session.accountGate
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        Button { Task { await env.signOut() } } label: {
            Text(gate.policy == nil ? "退出登录" : "不同意，退出登录")
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .foregroundStyle(palette.text)
                .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        }
        let version = gate.policy?.agreement?.version
        let enabled = version == nil || checked
        Button {
            Task {
                if let version {
                    await gate.accept(in: env, checked: checked, version: version)
                } else {
                    await gate.reload(in: env)
                }
            }
        } label: {
            Text(version == nil ? "重新加载" : "同意并继续")
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .foregroundStyle(palette.card)
                .background(palette.leafInk, in: shape)
                .opacity(enabled && !gate.saving ? 1 : 0.5)
        }
        .disabled(!enabled)
    }
}
