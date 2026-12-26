#if DEBUG && targetEnvironment(simulator)
import SwiftUI

/// 只渲染真实的目录和返回栏，不初始化登录状态，也不访问业务接口。
struct SettingsDirectoryProbe: View {
    @State private var selected: SettingsPanelID?

    var body: some View {
        if let selected {
            VStack {
                SettingsPanelBar(panel: selected) { self.selected = nil }
                Text(selected.rawValue).accessibilityIdentifier("settings.selection")
            }
        } else {
            ScrollView {
                SettingsDirectoryView(
                    family: nil, loading: false, panels: SettingsPanelID.allCases, isMobile: true,
                    onOpen: { selected = $0 }, onOpenFamilySettings: { selected = .family }
                )
                .padding(12)
            }
        }
    }
}
#endif
