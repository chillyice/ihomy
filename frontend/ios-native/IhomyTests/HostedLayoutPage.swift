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
        let probe = """
        (() => {
          const app = document.getElementById('app'), doc = document.documentElement;
          if (!app || document.readyState !== 'complete') return 'document';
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
          if (location.pathname === '/games/homestead') {
            const scene = app.querySelector('.hs-wrap.atlas-ready .atlas .land > img');
            if (!scene?.complete || !scene.naturalWidth || scene.offsetWidth < 40 || scene.offsetHeight < 40 ||
                app.querySelector('.hs-state .el-skeleton')) return 'scene';
          }
          if (location.pathname === '/games/play/73001') {
            const canvas = app.querySelector('#gba-stage-inner canvas');
            if (!window.EJS_emulator?.started || !canvas || canvas.width < 1 || canvas.height < 1 ||
                canvas.offsetWidth < 40 || canvas.offsetHeight < 40) return 'emulator';
          }
          if (location.pathname === '/games/play/73002' &&
              (!app.querySelector('.flash-stage-inner > *')?.offsetWidth || app.querySelector('.flash-status'))) return 'flash';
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
        for _ in 0..<146 {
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
            if consecutive == 3 { return }
        }
        XCTFail("\(label) WKWebView \(reason) instances=\(observed.count) states=\(attempts)")
    }
}
