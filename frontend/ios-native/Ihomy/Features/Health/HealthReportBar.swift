import SwiftUI

/// 选日时只记录本次选择。日历完全收起后再更新报表，避免弹层还在处理触摸时重排原页面。
struct HealthDateButton: View {
    let title: String
    let date: Date
    var latest: Date = Date()
    let onPick: (Date) -> Void

    @State private var showing = false
    @State private var pending: Date?

    var body: some View {
        Button {
            showing = true
        } label: {
            Text(date.isoDay)
                .font(.subheadline.monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .padding(.horizontal, 8)
                .padding(.vertical, 6)
                .background(.quaternary, in: RoundedRectangle(cornerRadius: 8))
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
        .accessibilityValue(date.isoDay)
        .sheet(isPresented: $showing, onDismiss: commitSelection) {
            NavigationStack {
                ScrollView {
                    DatePicker(title, selection: Binding(
                        get: { min(pending ?? date, latest) },
                        set: { value in
                            pending = value
                            showing = false
                        }
                    ), in: ...latest, displayedComponents: .date)
                    .datePickerStyle(.graphical)
                    .environment(\.locale, Locale(identifier: "zh_CN"))
                    .padding(.horizontal)
                }
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("取消") { showing = false }
                    }
                }
            }
            .presentationDetents([.height(460), .large])
        }
    }

    private func commitSelection() {
        guard let value = pending else { return }
        pending = nil
        if value.isoDay != date.isoDay { onPick(value) }
    }
}

struct HealthReportBar: View {
    @Environment(AppEnvironment.self) private var env
    let day: String
    let latest: String
    let onPick: (String?) -> Void
    let onCustomize: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 4) {
            stepButton(-1)
            HealthDateButton(title: "报表日期", date: HealthCatalog.parseDay(day) ?? Date(),
                             latest: HealthCatalog.parseDay(latest) ?? Date()) { value in
                onPick(value.isoDay)
            }
            .disabled(day.isEmpty)
            stepButton(1)
            Button { onPick(nil) } label: {
                Text("最新")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.brand)
                    .frame(minWidth: 36, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .disabled(day.isEmpty || day >= latest)
            Spacer(minLength: 0)
            Button(action: onCustomize) {
                ViewThatFits(in: .horizontal) {
                    Label("自定义卡片", systemImage: "slider.horizontal.3").fixedSize()
                    Image(systemName: "slider.horizontal.3")
                }
                .font(.system(size: 12))
                .foregroundStyle(palette.brand)
                .frame(minWidth: 36, minHeight: 44)
                .contentShape(Rectangle())
            }
            .accessibilityLabel("自定义卡片")
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 8)
        .padding(.vertical, 2)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
                .allowsHitTesting(false)
        }
    }

    private func stepButton(_ delta: Int) -> some View {
        Button {
            onPick(HealthRangeUtil.shiftDay(day, delta))
        } label: {
            Image(systemName: delta < 0 ? "chevron.left" : "chevron.right")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(env.theme.palette.textSecondary)
                .frame(width: 36, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel(delta < 0 ? "前一天" : "后一天")
        .disabled(day.isEmpty || (delta > 0 && day >= latest))
    }
}
