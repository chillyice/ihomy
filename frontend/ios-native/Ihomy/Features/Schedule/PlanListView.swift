import SwiftUI

/// 家庭计划入口。Web `/plan` 与日程页共用 `Schedule.vue`,通过清单筛选「计划」展示计划日期、
/// 子任务与提示;这里复用同一套日程页与数据口径,默认落在清单「计划」筛选,仍可切换日历/清单与其它分类。
struct PlanListView: View {
    var body: some View {
        ScheduleHubView(initialFilter: "PLAN", initialViewMode: "list", pageTitle: "家庭计划")
    }
}
