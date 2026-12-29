import SwiftUI

/// 健康只看历史日期，同一天不重复加载报表。
struct HealthDateButton: View {
    let title: String
    let date: Date
    var latest: Date = Date()
    let onPick: (Date) -> Void

    var body: some View {
        IhomyDateField(title, selection: Binding(
            get: { date },
            set: { if $0.isoDay != date.isoDay { onPick($0) } }
        ), latest: latest)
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
