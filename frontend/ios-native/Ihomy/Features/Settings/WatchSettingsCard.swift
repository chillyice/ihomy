#if IHOMY_WATCH
import SwiftUI

struct WatchSettingsCard: View {
    @Environment(AppEnvironment.self) private var env
    @State private var link = FamilyWatchLink.shared

    var body: some View {
        SettingsSectionCard(title: "Apple Watch") {
            VStack(alignment: .leading, spacing: 10) {
                Toggle("连接当前家庭", isOn: Binding(
                    get: { link.enabled },
                    set: { link.setEnabled($0, env: env) }
                ))
                SettingsTipText(text: link.status ?? "配对手表可同步今日安排、购物清单和厨房跟做。仅本次登录有效，切换家庭后需重新开启。")
                if link.enabled {
                    Toggle("表盘显示待办数量", isOn: Binding(
                        get: { link.showCount }, set: { link.choose(count: $0, next: link.showNext) }
                    ))
                    Toggle("表盘显示下一项时间", isOn: Binding(
                        get: { link.showNext }, set: { link.choose(count: link.showCount, next: $0) }
                    ))
                    SettingsTipText(text: "打开手表「今天」更新表盘，最长显示 15 分钟。手表离线时撤回可能延迟。")
                }
            }
        }
    }
}
#endif
