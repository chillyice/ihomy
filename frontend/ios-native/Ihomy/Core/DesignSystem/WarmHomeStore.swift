import SwiftUI
import UIKit
import Observation

/// 暖居桌面壳与首页共享的编辑态(对应 Web `appStore.homeEditMode` + `addedCodes`):
/// 侧栏在编辑模式下标记「可拖入 / 已在首页 / 不可拖入」,并把模块拖进首页网格。
@MainActor
@Observable
final class WarmHomeStore {
    /// 首页编辑模式;仅 OWNER 且在 `/home` 根页时可拖入侧栏模块。
    var editMode: Bool = false
    /// 当前布局里已添加组件所属模块(对应 Web `addedCodes`),侧栏据此显示「已添加」。
    var addedCodes: Set<String> = []
    /// 由 `WarmHomeView` 注册:侧栏拖入模块时创建对应默认组件并返回是否成功。
    @ObservationIgnored var onAddModule: ((String) -> Bool)?
    /// 侧栏正在拖入的模块 code(对应 Web `useWarmWidgetDrag` 的 dragCode);首页据此渲染落点预览。
    var draggingCode: String? = nil
    /// 桌面壳与首页共用的轻提示文案。
    var toastText: String?
    @ObservationIgnored private var toastTask: Task<Void, Never>?

    func showToast(_ text: String) {
        toastTask?.cancel()
        withAnimation(UIAccessibility.isReduceMotionEnabled ? nil : .easeOut(duration: 0.18)) { toastText = text }
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 1_600_000_000)
            guard !Task.isCancelled else { return }
            guard let self, self.toastText == text else { return }
            withAnimation(UIAccessibility.isReduceMotionEnabled ? nil : .easeIn(duration: 0.2)) { self.toastText = nil }
        }
    }

    func clearToast() {
        toastTask?.cancel()
        withAnimation(UIAccessibility.isReduceMotionEnabled ? nil : .easeIn(duration: 0.2)) { toastText = nil }
    }

    func addModule(_ code: String) -> Bool {
        onAddModule?(code) ?? false
    }
}
