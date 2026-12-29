import SwiftUI

private struct PanelSelection: EnvironmentKey {
    static let defaultValue: (@escaping () -> Void) -> Void = { action in action() }
}

private extension EnvironmentValues {
    var selectPanelAction: (@escaping () -> Void) -> Void {
        get { self[PanelSelection.self] }
        set { self[PanelSelection.self] = newValue }
    }
}

private struct ActionPanel<Rows: View>: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    @Binding var isPresented: Bool
    let title: String
    let rows: Rows
    @State private var handoff = PanelHandoff()

    func body(content: Content) -> some View {
        content.sheet(isPresented: $isPresented, onDismiss: runSelection) {
            let palette = env.theme.palette
            NavigationStack {
                List {
                    rows
                        .environment(\.selectPanelAction, select)
                        .listRowBackground(palette.card)
                }
                .listStyle(.insetGrouped)
                .scrollContentBackground(.hidden)
                .background(palette.background)
                .foregroundStyle(palette.text)
                .tint(palette.brand)
                .font(.body)
                .labelStyle(.titleAndIcon)
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("取消") { isPresented = false }
                            .accessibilityIdentifier("choice.cancel")
                    }
                }
            }
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
        }
        .onChange(of: env.session.sessionGeneration) { _, _ in
            handoff = PanelHandoff()
            isPresented = false
        }
    }

    private func select(_ action: @escaping () -> Void) {
        guard isPresented else { return }
        handoff.enqueue(generation: env.session.sessionGeneration, action)
        isPresented = false
    }

    private func runSelection() {
        let action = handoff.take(generation: env.session.sessionGeneration)
        action?()
    }
}

extension View {
    func ihomyActionSheet<Rows: View>(_ title: String, isPresented: Binding<Bool>,
                                     @ViewBuilder content: () -> Rows) -> some View {
        modifier(ActionPanel(isPresented: isPresented, title: title, rows: content()))
    }
}

/// 保留业务页的触发按钮和选项布局，选择动作统一交给面板关闭回调。
struct IhomyMenu<Rows: View, Trigger: View>: View {
    private let title: String
    private let rows: Rows
    private let trigger: Trigger
    @State private var showing = false

    init(_ title: String, @ViewBuilder content: () -> Rows, @ViewBuilder label: () -> Trigger) {
        self.title = title
        rows = content()
        trigger = label()
    }

    init(_ title: String, @ViewBuilder content: () -> Rows) where Trigger == Text {
        self.init(title, content: content) { Text(title) }
    }

    var body: some View {
        Button { showing = true } label: {
            trigger.contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .ihomyActionSheet(title, isPresented: $showing) { rows }
    }
}

struct IhomyMenuButton<Content: View>: View {
    @Environment(\.selectPanelAction) private var select
    @Environment(\.isEnabled) private var enabled
    @Environment(AppEnvironment.self) private var env
    private let role: ButtonRole?
    private let action: () -> Void
    private let content: Content

    init(role: ButtonRole? = nil, action: @escaping () -> Void, @ViewBuilder label: () -> Content) {
        self.role = role
        self.action = action
        content = label()
    }

    init(_ title: String, role: ButtonRole? = nil, action: @escaping () -> Void) where Content == Text {
        self.init(role: role, action: action) { Text(title) }
    }

    init(_ title: String, systemImage: String, role: ButtonRole? = nil,
         action: @escaping () -> Void) where Content == Label<Text, Image> {
        self.init(role: role, action: action) { Label(title, systemImage: systemImage) }
    }

    var body: some View {
        let palette = env.theme.palette
        Button(role: role) { select(action) } label: {
            content
                .foregroundStyle(role == .destructive ? palette.danger : palette.text)
                .multilineTextAlignment(.leading)
                .lineLimit(nil)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .opacity(enabled ? 1 : 0.45)
    }
}

struct IhomyChoiceField<Value: Hashable>: View {
    private let title: String
    @Binding private var selection: Value
    private let options: [(Value, String)]
    private let showsTitle: Bool

    init(_ title: String, selection: Binding<Value>, options: [(Value, String)], showsTitle: Bool = false) {
        self.title = title
        _selection = selection
        self.options = options
        self.showsTitle = showsTitle
    }

    var body: some View {
        let current = options.first { $0.0 == selection }?.1 ?? "请选择"
        IhomyMenu(title) {
            ForEach(options, id: \.0) { value, name in
                IhomyMenuButton {
                    if selection != value { selection = value }
                } label: {
                    HStack {
                        Text(name)
                        Spacer()
                        if selection == value { Image(systemName: "checkmark").foregroundStyle(.tint) }
                    }
                }
                .accessibilityAddTraits(selection == value ? .isSelected : [])
            }
        } label: {
            HStack(spacing: 6) {
                if showsTitle {
                    Text(title)
                    Spacer(minLength: 4)
                }
                Text(current).lineLimit(1)
                Image(systemName: "chevron.down").font(.caption.weight(.semibold))
            }
            .frame(minHeight: 44)
        }
        .disabled(options.isEmpty)
        .accessibilityLabel(title)
        .accessibilityValue(current)
    }
}

/// 多选时只改本地草稿，点确定才触发一次筛选请求。
struct IhomyMultiChoice<Trigger: View>: View {
    @Environment(AppEnvironment.self) private var env
    @Binding private var selection: Set<String>
    private let title: String
    private let options: [(label: String, value: String)]
    private let trigger: Trigger
    @State private var draft: Set<String> = []
    @State private var handoff = PanelHandoff()
    @State private var showing = false

    init(_ title: String, selection: Binding<Set<String>>, options: [(label: String, value: String)],
         @ViewBuilder label: () -> Trigger) {
        self.title = title.isEmpty ? "选择" : title
        _selection = selection
        self.options = options
        trigger = label()
    }

    var body: some View {
        Button {
            draft = selection
            showing = true
        } label: {
            trigger.contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .sheet(isPresented: $showing, onDismiss: runSelection) {
            NavigationStack {
                List {
                    if options.isEmpty { Text("暂无可选项") }
                    ForEach(options, id: \.value) { option in
                        Button {
                            if !draft.insert(option.value).inserted { draft.remove(option.value) }
                        } label: {
                            Label(option.label, systemImage: draft.contains(option.value) ? "checkmark.square.fill" : "square")
                                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                                .contentShape(Rectangle())
                        }
                        .accessibilityAddTraits(draft.contains(option.value) ? .isSelected : [])
                    }
                    Button("清空") { draft.removeAll() }.disabled(draft.isEmpty)
                }
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("取消") { showing = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("确定") {
                            let next = draft
                            handoff.enqueue(generation: env.session.sessionGeneration) { selection = next }
                            showing = false
                        }
                    }
                }
            }
            .tint(env.theme.palette.brand)
            .presentationDetents([.medium, .large])
        }
        .onChange(of: env.session.sessionGeneration) { _, _ in
            handoff = PanelHandoff()
            showing = false
        }
    }

    private func runSelection() {
        let action = handoff.take(generation: env.session.sessionGeneration)
        action?()
    }
}
