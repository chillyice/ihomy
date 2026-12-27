import UIKit
import WebKit

/// WebKit 的绘制进程可能退出而文档仍能执行脚本。只观察首次进入脑图编辑器的返回图标，
/// 不读取标题、画布或节点内容。输入过、切过页面或无法确定时，保留原 WebView。
@MainActor
enum EditorFirstPaint {
    static func applies(to url: URL) -> Bool {
        let parts = url.pathComponents
        return AppConfig.isSameOrigin(url) && parts.count == 4 && parts[1] == "tools" &&
            parts[2] == "mindmap" && (Int64(parts[3]) ?? 0) > 0
    }

    // 隔离的脚本世界不与页面共享变量。早于应用加载监听，连第一次触摸和输入法组合也会停止恢复。
    static func interactionGuard() -> WKUserScript {
        WKUserScript(source: """
            window.ihomyEditorUntouched = true
            for (const name of ['pointerdown', 'touchstart', 'keydown', 'beforeinput', 'input', 'compositionstart', 'paste', 'drop', 'wheel']) {
                document.addEventListener(name, () => { window.ihomyEditorUntouched = false },
                    { capture: true, once: true, passive: true })
            }
            """, injectionTime: .atDocumentStart, forMainFrameOnly: true, in: .defaultClient)
    }

    enum Result { case loading, painted, blank, stop }

    // 仅在画布已经初始化、图标可见又没有用户操作时才采样。其他情况一律不以空帧判定。
    private static let indicator = """
        if (window.ihomyEditorUntouched !== true || navigator.userActivation?.hasBeenActive ||
            document.activeElement?.matches('input,textarea,[contenteditable=true]')) return null
        const button = document.querySelector('.mm-topbar button')
        if (!button || !document.querySelector('.mm-canvas:not([inert]) svg .smm-node')) return []
        const r = button.getBoundingClientRect()
        if (r.width < 18 || r.height < 18 || r.x < 0 || r.y < 0 || r.bottom > innerHeight ||
            !button.contains(document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2))) return []
        return [r.x, r.y, r.width, r.height, innerWidth]
        """

    static func toolbar(in view: WKWebView) async -> CGRect? {
        guard let data = try? await view.callAsyncJavaScript(indicator, arguments: [:], in: nil,
                                                              in: .defaultClient) as? [NSNumber] else { return nil }
        guard data.count == 5, data[4].doubleValue > 0 else { return .zero }
        let scale = view.bounds.width / CGFloat(truncating: data[4])
        let rect = CGRect(x: CGFloat(truncating: data[0]) * scale, y: CGFloat(truncating: data[1]) * scale,
                          width: CGFloat(truncating: data[2]) * scale, height: CGFloat(truncating: data[3]) * scale)
        guard rect.width <= 70, rect.height <= 70, view.bounds.contains(rect) else { return .zero }
        return rect
    }

    static func inspect(_ view: WKWebView) async -> Result {
        guard let rect = await toolbar(in: view) else { return .stop }
        guard !rect.isEmpty else { return .loading }
        let config = WKSnapshotConfiguration()
        config.afterScreenUpdates = true
        config.rect = rect
        config.snapshotWidth = 32
        guard let image = try? await view.takeSnapshot(configuration: config), let icon = image.cgImage else {
            return .loading
        }
        return isUniform(icon) ? .blank : .painted
    }

    static func isUniform(_ icon: CGImage) -> Bool {
        let side = 32
        var pixels = [UInt8](repeating: 0, count: side * side)
        let drew = pixels.withUnsafeMutableBytes { (bytes: UnsafeMutableRawBufferPointer) -> Bool in
            guard let context = CGContext(data: bytes.baseAddress, width: side, height: side, bitsPerComponent: 8,
                                          bytesPerRow: side, space: CGColorSpaceCreateDeviceGray(),
                                          bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return false }
            context.draw(icon, in: CGRect(x: 0, y: 0, width: CGFloat(side), height: CGFloat(side)))
            return true
        }
        guard drew, let high = pixels.max(), let low = pixels.min() else { return false }
        return Int(high) - Int(low) < 8
    }
}
