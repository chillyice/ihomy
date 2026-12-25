import SwiftUI

/// 提醒入口。Web `/reminder` 重定向到日程页;这里复用同一套日程页与数据口径,
/// 默认落在清单「提醒」筛选,仍可切换日历/清单与其它分类。
struct ReminderListView: View {
    var body: some View {
        ScheduleHubView(initialFilter: "REMINDER", initialViewMode: "list", pageTitle: "提醒")
    }
}
