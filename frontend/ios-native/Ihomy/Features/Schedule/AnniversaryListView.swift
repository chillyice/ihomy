import SwiftUI

/// 纪念日入口。Web `/anniversary` 重定向到 `/plan?tab=anniversary`,即日程页清单的「纪念日」筛选;
/// 这里复用同一套日程页与数据口径,包含农历/公历展示、提前提醒、祝福与许愿入口。
struct AnniversaryListView: View {
    var body: some View {
        ScheduleHubView(initialFilter: "ANNIVERSARY", initialViewMode: "list", pageTitle: "纪念日")
    }
}
