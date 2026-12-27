import UIKit
@preconcurrency import WebKit
import XCTest
@testable import Ihomy

/// 仅用于模拟器。页面和图片来自同次构建的隔离家庭快照，不连接生产服务。
struct HostedLayoutPage: Decodable {
    let name: String
    let path: String
    let finalPath: String

    static let replay = "http://127.0.0.1:19492"

    static func manifest() async throws -> [HostedLayoutPage] {
        let url = try XCTUnwrap(URL(string: replay + "/_layout/pages"))
        let (data, response) = try await URLSession.shared.data(from: url)
        guard response.url == url else { throw URLError(.badServerResponse) }
        let pages = try JSONDecoder().decode([HostedLayoutPage].self, from: data)
        guard pages.count == 61, Set(pages.map(\.name)).count == pages.count,
              pages.allSatisfy({ page in
                  page.name.range(of: "^[a-z0-9-]+$", options: .regularExpression) != nil &&
                      [page.path, page.finalPath].allSatisfy { path in
                          let valid = path == "/games" || path.hasPrefix("/games/") ||
                              path.hasPrefix("/bit-pouch/tools/") || path.hasPrefix("/tools/")
                          return valid && !path.contains("..") && !path.contains("?")
                      }
              }) else { throw URLError(.badServerResponse) }
        return pages
    }

    // WKWebView 的 DOM 可以早于 WindowServer 画面就绪。忽略顶栏、底边和返回按钮，
    // 对有棋盘、插画或控件的场景额外判断成图是否仍是纯色。只计算差值，不上传像素统计。
    @MainActor func hasPaintedBody(_ image: UIImage) -> Bool {
        guard name == "games" || name.hasPrefix("games-") || name == "tools-light-lab" ||
              name == "mindmap-edit" || name == "health-import" else { return true }
        guard let source = image.cgImage else { return false }
        let width = CGFloat(source.width)
        let height = CGFloat(source.height)
        let area: CGRect
        switch name {
        case "health-import":
            area = CGRect(x: width * 0.05, y: height * 0.09, width: width * 0.9, height: height * 0.38)
        case "games-embed-trex":
            // 跑道有效内容在最左侧，排除顶部按钮和底部提示。
            area = CGRect(x: 0, y: height * 0.23, width: width * 0.20, height: height * 0.54)
        case "tools-light-lab":
            // 先确认 HUD 已合成，再从右侧独立检查窗和书桌，避免只画出其中一层也通过。
            guard hasLightControls(source) else { return false }
            area = CGRect(x: width * 0.48, y: height * 0.33, width: width * 0.48, height: height * 0.47)
        default:
            area = CGRect(x: width * 0.05, y: height * 0.17, width: width * 0.90, height: height * 0.70)
        }
        guard let region = source.cropping(to: area.integral) else { return false }
        // media._swf 是 128×72 的单色样片，主体填满画面时不能使用灰度对比度判定。
        if name == "games-flash" { return hasSampleFrame(region) }
        let side = 64
        var pixels = [UInt8](repeating: 0, count: side * side)
        let drew = pixels.withUnsafeMutableBytes { (buffer: UnsafeMutableRawBufferPointer) -> Bool in
            guard let context = CGContext(data: buffer.baseAddress, width: side, height: side, bitsPerComponent: 8,
                                          bytesPerRow: side, space: CGColorSpaceCreateDeviceGray(),
                                          bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return false }
            context.draw(region, in: CGRect(x: 0, y: 0, width: CGFloat(side), height: CGFloat(side)))
            return true
        }
        let sorted = pixels.sorted()
        return drew && Int(sorted[sorted.count - 9]) - Int(sorted[8]) >= 24
    }

    private func hasLightControls(_ source: CGImage) -> Bool {
        let area = CGRect(x: 0, y: 0, width: CGFloat(source.width) * 0.62, height: CGFloat(source.height) * 0.62)
        guard let panel = source.cropping(to: area.integral), let rgb = CGColorSpace(name: CGColorSpace.sRGB) else { return false }
        let side = 96
        var bytes = [UInt8](repeating: 0, count: side * side * 4)
        let drew = bytes.withUnsafeMutableBytes { (buffer: UnsafeMutableRawBufferPointer) -> Bool in
            guard let context = CGContext(data: buffer.baseAddress, width: side, height: side, bitsPerComponent: 8,
                                          bytesPerRow: side * 4, space: rgb,
                                          bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue |
                                              CGBitmapInfo.byteOrder32Big.rawValue) else { return false }
            context.interpolationQuality = .none
            context.draw(panel, in: CGRect(x: 0, y: 0, width: CGFloat(side), height: CGFloat(side)))
            return true
        }
        guard drew else { return false }
        // LightLab.vue 在触屏上使用 rgba(20, 28, 45, 0.94)，小范围容忍窗口色彩空间的差别。
        var matched = 0
        for offset in stride(from: 0, to: bytes.count, by: 4) {
            let red = Int(bytes[offset]), green = Int(bytes[offset + 1]), blue = Int(bytes[offset + 2])
            if (12...50).contains(red), green >= red + 3, blue >= green + 10, blue <= 80 { matched += 1 }
        }
        return matched * 30 >= side * side
    }

    private func hasSampleFrame(_ image: CGImage) -> Bool {
        let side = 32
        var bytes = [UInt8](repeating: 0, count: side * side * 4)
        let drew = bytes.withUnsafeMutableBytes { (buffer: UnsafeMutableRawBufferPointer) -> Bool in
            guard let rgb = CGColorSpace(name: CGColorSpace.sRGB),
                  let context = CGContext(data: buffer.baseAddress, width: side, height: side, bitsPerComponent: 8,
                                          bytesPerRow: side * 4, space: rgb,
                                          bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue |
                                              CGBitmapInfo.byteOrder32Big.rawValue) else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: CGFloat(side), height: CGFloat(side)))
            return true
        }
        guard drew else { return false }
        var matched = 0
        for offset in stride(from: 0, to: bytes.count, by: 4) {
            if abs(Int(bytes[offset]) - 32) <= 12, abs(Int(bytes[offset + 1]) - 132) <= 12,
               abs(Int(bytes[offset + 2]) - 160) <= 12 { matched += 1 }
        }
        return matched >= side * side / 10
    }

    @MainActor func pressLightLabBack(in window: UIWindow) async throws {
        let view = try XCTUnwrap(visibleWebView(in: window))
        let result = try await view.evaluateJavaScript("""
        (() => {
            const button = document.querySelector('.light-lab .hud button.hud-back');
            if (!button || location.pathname !== '/tools/light-lab') return false;
            button.click();
            return true;
        })()
        """)
        XCTAssertTrue(result as? Bool == true)
    }

    @MainActor private func visibleWebView(in view: UIView) -> WKWebView? {
        guard !view.isHidden, view.alpha > 0.01 else { return nil }
        if let page = view as? WKWebView, page.bounds.width > 200, page.bounds.height > 120 { return page }
        for child in view.subviews {
            if let page = visibleWebView(in: child) { return page }
        }
        return nil
    }

    @MainActor func waitForContent(in window: UIWindow, dark: Bool, label: String) async throws {
        // 屏幕内容和系统明暗均在真正的 WKWebView 内检查。只输出固定原因，不输出页面文字或参数。
        var boardCheck = ""
        if finalPath == "/games/2048" || finalPath == "/games/huarong" {
            let resource = try XCTUnwrap(Bundle(for: NativeLayoutTests.self).url(forResource: "board-ready", withExtension: "js"))
            let check = try String(contentsOf: resource, encoding: .utf8)
            boardCheck = "if (!(\n\(check)\n)()) return 'board';"
        }
        let probe = """
        (() => {
          const app = document.getElementById('app'), doc = document.documentElement;
          if (!app) return 'no-app-root';
          if (document.readyState !== 'complete') return 'document-' + document.readyState;
          if (location.pathname === '/settings/health/import') {
            const card = app.querySelector('.health-import[data-import-phase="idle"]');
            const button = card?.querySelector('button.el-button--primary');
            const input = card?.querySelector('input[type="file"]');
            if (!button?.offsetWidth || button.disabled || input?.accept !== '.zip,.xml' ||
                !card.innerText.includes('ZIP') || card.scrollWidth > card.clientWidth + 1 ||
                localStorage.token || localStorage.refreshToken) return 'health-import';
          }
          if (app.querySelector('.route-unavailable, :scope > button:only-child')) return 'unavailable';
          \(boardCheck)
          if (location.pathname === '/games/eight-ball' && !(() => {
            const canvas = document.querySelector('.pool-table canvas.pool-surface');
            return canvas?.width >= 120 && canvas.height >= 120 && canvas.offsetWidth >= 120 && canvas.offsetHeight >= 120 &&
              document.querySelector('.pool-table canvas.pool-cloth')?.width >= 120;
          })()) return 'board';
          if (location.pathname === '/games/chinese-checkers' && !(() => {
            const board = document.querySelector('.cc-board');
            return board?.offsetWidth >= 120 && board.offsetHeight >= 120 && board.querySelector('svg.cc-drawing') &&
              board.querySelectorAll('button.cc-cell').length === 121 && board.querySelector('.cc-cell')?.offsetWidth > 0;
          })()) return 'board';
          if (location.pathname === '/games/gomoku' && !(() => {
            const board = document.querySelector('.gm-board');
            return board?.offsetWidth >= 120 && board.offsetHeight >= 120 &&
              board.querySelectorAll('button.gm-point').length === 225 && board.querySelector('.gm-point')?.offsetWidth > 0;
          })()) return 'board';
          if (location.pathname === '/games/mahjong3d' && !(() => {
            const cover = document.querySelector('.m3-shell .m3-cover');
            const start = cover?.querySelector('button.m3-start');
            return !document.querySelector('.m3-stage canvas') && start?.offsetWidth > 40 && !start.disabled &&
              cover.querySelector('button.rules-option[aria-checked="true"]')?.offsetWidth > 0;
          })()) return 'board';
          if (location.pathname === '/games/mahjong' && !(() => {
            const cover = document.querySelector('.mj-shell .cover');
            const start = cover?.querySelector('button.start-btn');
            return start?.offsetWidth > 0 && !start.disabled &&
              cover.querySelector('button.rules-option[aria-checked="true"]')?.offsetWidth > 0;
          })()) return 'board';
          if (!app.innerText.trim() && !app.querySelector('canvas, iframe, video')) return 'empty';
          if (innerHeight < 120 || innerWidth < 200) return 'viewport';
          if (doc.scrollWidth > innerWidth + 2) return 'overflow';
          if (location.pathname === '/games/sudoku') {
            const dialog = document.querySelector('.el-dialog.gs-setup');
            const body = dialog?.querySelector('.el-dialog__body');
            if (!body || body.offsetHeight < 60 || !dialog.querySelector('button.el-button--primary')?.offsetWidth) return 'dialog';
            for (let el = dialog; el; el = el.parentElement) {
              const style = getComputedStyle(el);
              if (style.visibility !== 'visible' || Number(style.opacity) < 0.99) return 'dialog';
            }
          }
          const stage = app.querySelector('.mobile-sub-content.is-game-stage');
          if (stage && (!stage.firstElementChild || stage.clientHeight < innerHeight * 0.9)) return 'stage';
          if ([...document.querySelectorAll('.el-loading-mask,[aria-busy="true"]')].some(e => e.offsetHeight))
            return 'busy';
          if (!location.pathname.startsWith('/bit-pouch/') && doc.classList.contains('dark') !== \(dark)) return 'theme';
          if (location.pathname === '/bit-pouch/tools/format' && !app.querySelector('textarea')) return 'editor';
          if (app.querySelector(':scope > button')) return 'boot-retry';
          const table = {
            '/games/guandan': ['gu-shell', '掼蛋', 'Guandan'],
            '/games/baohuang': ['bh-shell', '保皇', 'Bao Huang'],
            '/games/gouji': ['gj-shell', '够级', 'Gou Ji']
          }[location.pathname];
          if (table) {
            const title = document.querySelector('.gs-head .gs-title');
            const start = document.querySelector('.' + table[0] + ' .fight-overlay-actions button.el-button--primary');
            if (!title?.offsetWidth || !table.slice(1).includes(title.textContent.trim()) ||
                !start?.offsetWidth || start.disabled) return 'card-start';
          }
          if (location.pathname === '/tools/mindmap') {
            const title = app.querySelector('.mm-card .mm-card-title');
            if (!title?.offsetWidth || !title.textContent.trim()) return 'mindmap-list';
          }
          if (location.pathname === '/tools/mindmap/73001') {
            const canvas = app.querySelector('.mm-canvas:not([inert]) svg');
            const box = canvas?.getBoundingClientRect();
            const nodes = [...(canvas?.querySelectorAll('.smm-node') ?? [])];
            if (!app.querySelector('.mm-title-text')?.offsetWidth || !box || box.height < 80 ||
                nodes.length < 2 || !nodes.every(n => {
                    const b = n.getBoundingClientRect();
                    return b.width > 0 && b.height > 0 && b.left >= box.left - 1 && b.right <= box.right + 1 &&
                        b.top >= box.top - 1 && b.bottom <= box.bottom + 1;
                })) return 'mindmap-editor';
          }
          if (location.pathname === '/tools/light-lab') {
              const canvas = app.querySelector('.light-lab-canvas canvas');
              const loading = app.querySelector('.light-lab .hud[data-scene-state]');
              if (loading) return loading.dataset.sceneState === 'failed' ? 'scene-failed' : 'scene-loading';
              for (const selector of ['.hud-back', '.hud-seg button:last-child']) {
                  const control = app.querySelector('.light-lab .hud ' + selector);
                  const box = control?.getBoundingClientRect();
                  if (!box?.width || !control.contains(document.elementFromPoint(box.x + box.width/2, box.y + box.height/2))) return 'hud-covered';
              }
              if (!canvas || canvas.width < 120 || canvas.height < 120 || canvas.clientHeight < 120 ||
                  canvas.getContext('webgl2')?.isContextLost() !== false ||
                  !app.querySelector('.light-lab .hud-title')?.offsetWidth) return 'light-lab';
          }
          if (location.pathname === '/games/ludo' && !(() => {
              const doc = document.querySelector('.runway-table')?.contentDocument;
              return doc?.location.pathname === '/runway-52.html' && doc.getElementById('chart')?.offsetWidth > 100 &&
                  doc.getElementById('roll')?.offsetWidth > 0 && doc.querySelectorAll('#chart svg > *').length > 0;
          })()) return 'games-ludo';
          if (location.pathname === '/games/embed/space-cadet') {
              const doc = document.querySelector('.wg-frame')?.contentDocument;
              if (!doc || doc.URL === 'about:blank') return 'embed-document';
              const canvas = doc.getElementById('canvas'), status = doc.getElementById('status');
              if (!canvas || !status) return 'embed-elements';
              if (!status.hidden) return 'embed-starting';
              if (doc.defaultView?.Module?.calledRun !== true) return 'embed-engine';
              if (!canvas.hasAttribute('width') || !canvas.hasAttribute('height') || canvas.offsetWidth <= 40)
                  return 'embed-size';
              if (document.querySelector('.wg-cover')) return 'embed-cover';
              const sample = doc.createElement('canvas');
              sample.width = 16;
              sample.height = 12;
              const ctx = sample.getContext('2d');
              if (!ctx) return 'embed-context';
              ctx.drawImage(canvas, 0, 0, 16, 12);
              const rgba = ctx.getImageData(0, 0, 16, 12).data;
              let bright = 0, dark = 0;
              for (let i = 0; i < rgba.length; i += 4) {
                  const value = Math.max(rgba[i], rgba[i + 1], rgba[i + 2]);
                  if (value >= 70) bright++;
                  if (value <= 45) dark++;
              }
              if (bright < 4 || dark < 4) return 'embed-pixels';
          }
          if (location.pathname === '/games/embed/trex' && !(() => {
              const canvas = document.querySelector('.tx-stage .runner-canvas');
              return canvas?.width > 0 && canvas.height > 0 && canvas.getBoundingClientRect().width > 120 &&
                  document.querySelector('.tx-hint')?.offsetWidth > 0;
          })()) return 'games-embed-trex';
          if (location.pathname === '/games/embed/bubble' && !(() => {
              return document.querySelector('.bb-home .bb-main')?.offsetWidth > 40;
          })()) return 'games-embed-bubble';
          if (location.pathname === '/games/petlink' && !(() => {
              return document.querySelector('.pl-layout .start-btn')?.offsetWidth > 40;
          })()) return 'games-petlink';
          if (location.pathname === '/games/cards/spider' && !(() => {
              return document.querySelectorAll('.sol-card:not(.sol-no-anim) .sol-tableau .sol-pile').length === 10;
          })()) return 'games-spider';
          if (location.pathname === '/games/homestead') {
            if (app.querySelector('.hs-state .el-button')) return 'scene-error';
            const scene = app.querySelector('.hs-wrap.atlas-ready .atlas .land > img');
            if (!scene?.complete || !scene.naturalWidth || scene.offsetWidth < 40 || scene.offsetHeight < 40 ||
                app.querySelector('.hs-state .el-skeleton')) return 'scene';
          }
          if (location.pathname === '/games/play/73001') {
            const canvas = app.querySelector('#gba-stage-inner canvas');
            if (!window.EJS_emulator?.started || !canvas || canvas.width < 1 || canvas.height < 1 ||
                canvas.offsetWidth < 40 || canvas.offsetHeight < 40) return 'emulator';
          }
          if (location.pathname === '/games/play/73002') {
              const player = app.querySelector('.flash-stage-inner > *');
              const bar = app.querySelector('.flash-name')?.getBoundingClientRect();
              const back = document.querySelector('.mobile-game-chrome')?.getBoundingClientRect();
              if (!player?.offsetWidth || player.readyState !== 2 ||
                  player.metadata?.width !== 128 || player.metadata?.height !== 72 ||
                  app.querySelector('.flash-status') || !bar?.width ||
                  (back?.width && bar.left < back.right && bar.top < back.bottom)) return 'flash';
          }
          if (location.pathname === '/games/web/73004') {
            const frame = app.querySelector('.wg-frame');
            const inner = frame?.contentDocument;
            if (inner?.location.pathname !== '/bit-pouch/tools/format' ||
                !inner.querySelector('#app textarea')?.offsetWidth || app.querySelector('.wg-cover')) return 'frame';
          }
          if (document.querySelector('.el-message--error') ||
              /页面加载失败|请求失败|服务异常|加载中…|网络错误|Request failed with status code/.test(app.innerText)) return 'message';
          return 'ready';
        })()
        """
        var reason = "window"
        var consecutive = 0
        var observed = Set<ObjectIdentifier>()
        var attempts: [String: Int] = [:]
        let deadline = ContinuousClock.now.advanced(by: .seconds(95))
        for _ in 0..<265 {
            if ContinuousClock.now >= deadline { break }
            attempts[reason, default: 0] += 1
            try await Task.sleep(for: .milliseconds(350))
            guard let view = visibleWebView(in: window) else {
                reason = "view"
                consecutive = 0
                continue
            }
            observed.insert(ObjectIdentifier(view))
            guard let url = view.url, AppConfig.isSameOrigin(url), url.path == finalPath else {
                reason = view.url == nil ? "unstarted" : (view.isLoading ? "navigation" : "destination")
                consecutive = 0
                continue
            }
            do {
                reason = (try await view.evaluateJavaScript(probe)) as? String ?? "javascript"
            } catch {
                reason = "javascript"
            }
            consecutive = reason == "ready" ? consecutive + 1 : 0
            if consecutive == 3 {
                // 模拟器的 WKWebView 在后台会暂停 rAF。等待 WebKit 实际绘制，并再次核对当前地址。
                let configuration = WKSnapshotConfiguration()
                configuration.afterScreenUpdates = true
                configuration.snapshotWidth = NSNumber(value: min(320, Int(view.bounds.width)))
                if let frame = try? await view.takeSnapshot(configuration: configuration),
                   view.window === window, view.url == url, frame.size.width >= 200, frame.size.height > 60,
                   hasPaintedBody(frame) {
                    return
                }
                reason = "paint"
                consecutive = 0
            }
        }
        XCTFail("\(label) WKWebView \(reason) instances=\(observed.count) states=\(attempts)")
    }
}
