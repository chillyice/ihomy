import SwiftUI

/// Web 的 /reminder 指向 /plan?tab=today，先显示今日日历。分类清单由 /plan?tab=plan&type=REMINDER 进入。
struct ReminderListView: View {
    var body: some View {
        ScheduleHubView()
    }
}
