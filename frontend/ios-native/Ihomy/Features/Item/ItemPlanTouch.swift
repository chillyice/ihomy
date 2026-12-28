import SwiftUI
import UIKit

struct ItemPlanPointer {
    let startLocation: CGPoint
    let location: CGPoint
    var translation: CGSize {
        CGSize(width: location.x - startLocation.x, height: location.y - startLocation.y)
    }
}

/// 第二指落下即取消单指预览，无须先产生缩放。余指抬起不会被解释为点击。
struct ItemPlanTouch: UIViewRepresentable {
    let changed: (ItemPlanPointer) -> Void
    let ended: (ItemPlanPointer) -> Void
    let cancel: () -> Void
    let pinch: (CGPoint, CGPoint, CGFloat) -> Void
    let finishPinch: () -> Void

    func makeUIView(context: Context) -> Surface {
        let v = Surface()
        v.isMultipleTouchEnabled = true
        v.isAccessibilityElement = false
        v.events = self
        return v
    }

    func updateUIView(_ uiView: Surface, context: Context) { uiView.events = self }

    final class Surface: UIView {
        var events: ItemPlanTouch?
        private var active: [UITouch: CGPoint] = [:]
        private var start: CGPoint?
        private var pair: (CGPoint, CGFloat)?
        private var ignoreSingle = false
        private var dragged = false

        private func pairState() -> (CGPoint, CGFloat)? {
            guard active.count == 2, let a = active.values.first, let b = active.values.dropFirst().first else { return nil }
            return (CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2), max(1, hypot(a.x - b.x, a.y - b.y)))
        }

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
            for t in touches { active[t] = t.location(in: self) }
            if active.count == 1 && !ignoreSingle {
                start = active.values.first
            } else if active.count >= 2 {
                ignoreSingle = true
                events?.cancel()
                if pair != nil { events?.finishPinch() }
                pair = pairState()
            }
        }

        override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
            for t in touches where active[t] != nil { active[t] = t.location(in: self) }
            if ignoreSingle {
                if let before = pair, let now = pairState() { events?.pinch(before.0, now.0, now.1 / before.1) }
                return
            }
            guard let start, let p = active.values.first else { return }
            if dragged || hypot(start.x - p.x, start.y - p.y) > 5 {
                dragged = true
                events?.changed(ItemPlanPointer(startLocation: start, location: p))
            }
        }

        override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
            if !ignoreSingle, let start, let p = touches.first?.location(in: self) {
                events?.ended(ItemPlanPointer(startLocation: start, location: p))
            }
            for t in touches { active[t] = nil }
            if active.isEmpty { reset() }
        }

        override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
            events?.cancel()
            reset()
        }

        private func reset() {
            if ignoreSingle { events?.finishPinch() }
            start = nil
            active.removeAll()
            pair = nil
            ignoreSingle = false
            dragged = false
        }
    }
}
