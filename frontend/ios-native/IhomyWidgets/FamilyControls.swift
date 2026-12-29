import SwiftUI
import WidgetKit
import AppIntents

@available(iOSApplicationExtension 18.0, *)
struct FamilyBookControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "top.ihomy.app.control.book") {
            ControlWidgetButton(action: FamilyOpenIntent(.book)) { Label("记一笔", systemImage: "wallet.pass") }
        }.displayName("记一笔").description("打开账本，核对后保存")
    }
}

@available(iOSApplicationExtension 18.0, *)
struct FamilyScanControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "top.ihomy.app.control.scan") {
            ControlWidgetButton(action: FamilyOpenIntent(.scan)) { Label("扫一扫", systemImage: "viewfinder") }
        }.displayName("扫一扫").description("识别家庭标签和物品文字")
    }
}

@available(iOSApplicationExtension 18.0, *)
struct FamilyTimerControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "top.ihomy.app.control.timer") {
            ControlWidgetButton(action: FamilyOpenIntent(.timer)) { Label("厨房计时", systemImage: "timer") }
        }.displayName("厨房计时").description("查看或设置厨房倒计时")
    }
}
