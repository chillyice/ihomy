import SwiftUI
import UIKit

// MARK: - 根 Tab 左右滑动(对齐 Web MobileLayout.vue 手势契约)

/// 挂在窗口上的手势宿主:只接管根 Tab 区域,不阻塞按钮/滚动。
/// Web 参数:起点避开左右 24pt;忽略输入框/弹层/横向滚动区/底栏;纵向位移 >12 提前取消;
/// 结束要求时长 ≤650ms、|dx| ≥ 48 且 |dx| ≥ |dy| × 1.2。
struct MobileRootSwipeView: UIViewRepresentable {
    let isEnabled: Bool
    let activeRoot: String
    let tabOrder: [String]
    let tabBarVisible: Bool
    let onSwitch: (String) -> Void
    var onEdgeBack: (() -> Void)? = nil

    func makeCoordinator() -> Coordinator {
        Coordinator()
    }

    func makeUIView(context: Context) -> MobileRootSwipeHostView {
        let host = MobileRootSwipeHostView()
        host.isUserInteractionEnabled = false
        host.backgroundColor = .clear
        host.isOpaque = false
        host.onWindowChange = { [weak coordinator = context.coordinator] in
            coordinator?.attachIfNeeded()
        }
        context.coordinator.host = host
        return host
    }

    func updateUIView(_ uiView: MobileRootSwipeHostView, context: Context) {
        context.coordinator.update(with: self)
        context.coordinator.attachIfNeeded()
    }

    static func dismantleUIView(_ uiView: MobileRootSwipeHostView, coordinator: Coordinator) {
        coordinator.detach()
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        weak var host: MobileRootSwipeHostView?
        private weak var attachedWindow: UIWindow?
        private var recognizer: MobileRootSwipeGestureRecognizer?

        private var isEnabled = false
        private var activeRoot = "home"
        private var tabOrder: [String] = []
        private var tabBarVisible = false
        private var onSwitch: ((String) -> Void)?
        private var onEdgeBack: (() -> Void)?

        func update(with config: MobileRootSwipeView) {
            isEnabled = config.isEnabled
            activeRoot = config.activeRoot
            tabOrder = config.tabOrder
            tabBarVisible = config.tabBarVisible
            onSwitch = config.onSwitch
            onEdgeBack = config.onEdgeBack
            recognizer?.edgeOnly = onEdgeBack != nil
            recognizer?.isSwipeEnabled = config.isEnabled
            recognizer?.tabBarVisible = config.tabBarVisible
        }

        func attachIfNeeded() {
            guard let window = host?.window else { return }
            if attachedWindow === window {
                recognizer?.isSwipeEnabled = isEnabled
                recognizer?.tabBarVisible = tabBarVisible
                return
            }
            detach()
            let gesture = MobileRootSwipeGestureRecognizer()
            gesture.cancelsTouchesInView = false
            gesture.delaysTouchesBegan = false
            gesture.delaysTouchesEnded = false
            gesture.delegate = self
            gesture.edgeOnly = onEdgeBack != nil
            gesture.isSwipeEnabled = isEnabled
            gesture.tabBarVisible = tabBarVisible
            gesture.onSwipe = { [weak self] dx in
                self?.handleSwipe(dx: dx)
            }
            window.addGestureRecognizer(gesture)
            recognizer = gesture
            attachedWindow = window
        }

        func detach() {
            if let recognizer {
                recognizer.onSwipe = nil
                recognizer.view?.removeGestureRecognizer(recognizer)
            }
            recognizer = nil
            attachedWindow = nil
        }

        private func handleSwipe(dx: CGFloat) {
            guard isEnabled else { return }
            if let onEdgeBack {
                if dx >= 64 { onEdgeBack() }
                return
            }
            guard let index = tabOrder.firstIndex(of: activeRoot) else { return }
            let nextIndex = dx < 0 ? index + 1 : index - 1
            guard nextIndex >= 0, nextIndex < tabOrder.count else { return }
            let next = tabOrder[nextIndex]
            guard next != activeRoot else { return }
            onSwitch?(next)
        }

        func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            guard gestureRecognizer === recognizer else { return true }
            return isEnabled
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            true
        }
    }
}

final class MobileRootSwipeHostView: UIView {
    var onWindowChange: (() -> Void)?

    override func didMoveToWindow() {
        super.didMoveToWindow()
        onWindowChange?()
    }
}

final class MobileRootSwipeGestureRecognizer: UIGestureRecognizer {
    var edgeOnly = false
    var isSwipeEnabled = false
    var tabBarVisible = false
    var onSwipe: ((CGFloat) -> Void)?

    private weak var activeWindow: UIWindow?
    private var startX: CGFloat = 0
    private var startY: CGFloat = 0
    private var startTime: TimeInterval = 0
    private var tracking = false
    private var cancelled = false

    private let edgeInset: CGFloat = 24
    private let verticalCancelDistance: CGFloat = 12
    private let maxDuration: TimeInterval = 0.65
    private let minHorizontalDistance: CGFloat = 48
    private let directionRatio: CGFloat = 1.2
    private let tabBarHeight = MobileChromeMetrics.tabBarHeight

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        let activeCount = event.allTouches?.filter {
            $0.phase != .ended && $0.phase != .cancelled
        }.count ?? touches.count
        guard isSwipeEnabled, activeCount == 1, touches.count == 1, let touch = touches.first,
              let window = view as? UIWindow else {
            resetTracking()
            return
        }

        let point = touch.location(in: window)
        let bounds = window.bounds
        let allowedStart = edgeOnly ? point.x <= 32 : point.x >= edgeInset && point.x <= bounds.width - edgeInset
        guard bounds.width > 0, allowedStart else {
            resetTracking()
            return
        }
        if tabBarVisible {
            let tabBarTop = bounds.height - window.safeAreaInsets.bottom - tabBarHeight
            if point.y >= tabBarTop {
                resetTracking()
                return
            }
        }
        guard !shouldIgnore(touch: touch, in: window) else {
            resetTracking()
            return
        }

        activeWindow = window
        startX = point.x
        startY = point.y
        startTime = touch.timestamp
        tracking = true
        cancelled = false
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        guard tracking, !cancelled, let window = activeWindow, let touch = touches.first else {
            resetTracking()
            return
        }
        let activeCount = event.allTouches?.filter {
            $0.phase != .ended && $0.phase != .cancelled
        }.count ?? touches.count
        guard activeCount == 1 else {
            resetTracking()
            return
        }
        let point = touch.location(in: window)
        let dx = point.x - startX
        let dy = point.y - startY
        // Web:touchmove 时 |dy| > 12 且纵向分量大于横向分量,直接放弃本次横滑(交给纵向滚动)。
        if abs(dy) > verticalCancelDistance && abs(dy) > abs(dx) {
            resetTracking()
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        guard tracking, !cancelled, let window = activeWindow, touches.count == 1,
              let touch = touches.first else {
            resetTracking()
            return
        }
        let remainingCount = event.allTouches?.filter {
            $0.phase != .ended && $0.phase != .cancelled
        }.count ?? 0
        guard remainingCount == 0 else {
            resetTracking()
            return
        }

        let point = touch.location(in: window)
        let dx = point.x - startX
        let dy = point.y - startY
        let elapsed = touch.timestamp - startTime
        let shouldFire = elapsed <= maxDuration
            && abs(dx) >= minHorizontalDistance
            && abs(dx) >= abs(dy) * (edgeOnly ? 1.6 : directionRatio)
        resetTracking()
        if shouldFire {
            onSwipe?(dx)
        }
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        resetTracking()
    }

    override func reset() {
        super.reset()
        resetTracking()
    }

    private func resetTracking() {
        tracking = false
        cancelled = false
        activeWindow = nil
        startX = 0
        startY = 0
        startTime = 0
    }

    /// 弹层 / 输入 / 横向滚动容器内不触发根 Tab 横滑(对应 Web SWIPE_IGNORE_SELECTOR 与横向 overflow 判断)。
    private func shouldIgnore(touch: UITouch, in window: UIWindow) -> Bool {
        if window.rootViewController?.presentedViewController != nil { return true }

        var current: UIView? = touch.view
        while let view = current {
            if view is UITextField || view is UITextView || view is UISearchBar { return true }
            if view is UISwitch || view is UISlider || view is UIPickerView || view is UIDatePicker {
                return true
            }
            if let scrollView = view as? UIScrollView,
               scrollView.contentSize.width > scrollView.bounds.width + 4 {
                return true
            }
            current = view.superview
        }
        return false
    }
}
