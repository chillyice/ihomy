import ActivityKit
import SwiftUI
import WidgetKit

@available(iOSApplicationExtension 18.0, *)
struct AdaptiveTimerFace<Standard: View>: View {
    @Environment(\.activityFamily) private var family
    let context: ActivityViewContext<IhomyTimerAttributes>
    let standard: Standard

    var body: some View {
        if family == .small {
            let meal = context.attributes.mealTitle != nil
            HStack(spacing: 6) {
                Image(systemName: meal ? "fork.knife" : "timer")
                VStack(alignment: .leading, spacing: 1) {
                    Text(meal ? IhomyL10n.t("用餐提醒", "Mealtime") : IhomyL10n.t("厨房计时", "Timer"))
                        .font(.caption).lineLimit(1)
                    if context.isStale || context.attributes.end <= context.attributes.start {
                        Text(IhomyL10n.t("已到时", "Time’s up"))
                    } else {
                        Text(timerInterval: context.attributes.start...context.attributes.end, countsDown: true)
                            .monospacedDigit().font(.headline)
                    }
                }
            }
            .privacySensitive()
            .accessibilityElement(children: .combine)
            .widgetURL(URL(string: "ihomy://kitchen"))
        } else {
            standard
        }
    }
}
