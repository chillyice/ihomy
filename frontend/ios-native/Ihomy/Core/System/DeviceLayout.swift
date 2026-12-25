import SwiftUI
import UIKit
import Observation

/// 设备形态与窗口断点:口径对齐 Web `frontend/src/composables/useDevice.js`。
/// - 手机(含大屏手机横屏)固定走手机壳;
/// - 平板 / PC 在窗口宽度 ≤ 768 时也退回手机壳,否则走桌面壳。
@MainActor
@Observable
final class DeviceLayoutStore {
    private(set) var size: CGSize = .zero
    private(set) var idiom: UIUserInterfaceIdiom = UIDevice.current.userInterfaceIdiom

    var isPhone: Bool { idiom == .phone }
    var isMobileLayout: Bool { isPhone || size.width <= 768 }
    var isDesktopLayout: Bool { !isMobileLayout }
    var isLandscape: Bool { size.width > size.height }
    /// Web `isWide`:宽 ≥ 900 且屏幕短边 ≥ 600(平板 / PC);手机短边不足 600。
    var isWide: Bool { size.width >= 900 && min(size.width, size.height) >= 600 }

    func update(size: CGSize, idiom: UIUserInterfaceIdiom? = nil) {
        if let idiom { self.idiom = idiom }
        guard size.width > 0, size.height > 0 else { return }
        if self.size != size { self.size = size }
    }
}
