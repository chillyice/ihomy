import SwiftUI

/// 业务页只挂按钮。日期弹层退出后再写回，避免加载报表或替换表单时干扰正在结束的触摸。
struct IhomyDateField: View {
    enum Mode { case date, time, dateTime }
    enum Style { case value, labeled, icon, placeholder(String) }

    private let title: String
    @Binding private var selection: Date
    private let mode: Mode
    private let earliest: Date?
    private let latest: Date?
    private let style: Style
    @State private var draft = IhomyDateDraft(Date())
    @State private var showing = false

    init(_ title: String, selection: Binding<Date>, mode: Mode = .date,
         earliest: Date? = nil, latest: Date? = nil, style: Style = .value) {
        self.title = title
        _selection = selection
        self.mode = mode
        self.earliest = earliest
        self.latest = latest
        self.style = style
    }

    private var valueText: String {
        if case .placeholder(let prompt) = style { return prompt }
        switch mode {
        case .date: return selection.isoDay
        case .time: return selection.clockText
        case .dateTime: return "\(selection.isoDay) \(selection.clockText)"
        }
    }

    var body: some View {
        Button {
            draft = IhomyDateDraft(selection, earliest: earliest, latest: latest)
            showing = true
        } label: {
            HStack(spacing: 8) {
                if case .labeled = style {
                    Text(title)
                    Spacer(minLength: 0)
                }
                switch style {
                case .icon:
                    Image(systemName: mode == .time ? "clock" : "calendar")
                        .frame(width: 44)
                case .placeholder(let prompt):
                    Label(prompt, systemImage: "calendar")
                        .font(.subheadline)
                        .frame(maxWidth: .infinity, alignment: .leading)
                case .value, .labeled:
                    Text(valueText)
                        .font(.subheadline.monospacedDigit())
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 6)
                        .background(.quaternary, in: RoundedRectangle(cornerRadius: 8))
                }
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
        .accessibilityValue(valueText)
        .sheet(isPresented: $showing, onDismiss: commitSelection) {
            NavigationStack {
                ScrollView {
                    if mode != .time {
                        DatePicker(title, selection: Binding(
                            get: { draft.value },
                            set: { day in
                                draft.selectDay(day)
                                if mode == .date { confirm() }
                            }
                        ), in: draft.bounds, displayedComponents: .date)
                        .datePickerStyle(.graphical)
                        .padding(.horizontal)
                    }
                    if mode != .date {
                        DatePicker("时间", selection: Binding(
                            get: { draft.value },
                            set: { draft.selectTime($0) }
                        ), in: draft.timeBounds, displayedComponents: .hourAndMinute)
                        .datePickerStyle(.wheel)
                        .labelsHidden()
                        .frame(maxWidth: .infinity)
                    }
                }
                .environment(\.locale, Locale(identifier: "zh_CN"))
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("取消") { showing = false }
                            .accessibilityIdentifier("calendar.cancel")
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        // 空字段也可以直接接受日历预选的当天。
                        Button("确定", action: confirm)
                            .accessibilityIdentifier("calendar.confirm")
                    }
                }
            }
            .presentationDetents(mode == .dateTime ? [.large] : [.height(mode == .time ? 320 : 460), .large])
        }
    }

    private func confirm() {
        draft.confirm()
        showing = false
    }

    private func commitSelection() {
        if let value = draft.takeSelection() { selection = value }
    }
}
