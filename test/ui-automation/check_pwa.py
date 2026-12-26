"""用已经接管页面的 Service Worker 验证静态 iframe 导航，独立于默认禁用 SW 的截图矩阵。"""
import argparse
import json
from pathlib import Path

from matrix_fixture import DEFAULT_INSTANCE, instance_origin
from web_matrix import CONTENT_PROBES


def run(instance):
    from playwright.sync_api import sync_playwright
    base = instance_origin(json.loads((instance / "accounts.json").read_text(encoding="utf-8")))
    with sync_playwright() as pw:
        browser = pw.chromium.launch(args=[
            "--mute-audio", "--disable-background-networking", "--disable-sync",
            "--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1",
        ])
        context = browser.new_context(accept_downloads=False)
        try:
            page = context.new_page()
            page.set_default_timeout(60000)
            # 空白同源父页面，无登录身份，不向后端发送表单。
            context.route("**/*", lambda route: route.continue_()
                          if route.request.url.startswith(base + "/") else route.abort())
            page.route(base + "/qa-pwa", lambda route: route.fulfill(content_type="text/html", body="<!doctype html><body>"))
            page.goto(base + "/qa-pwa")
            page.evaluate("() => { navigator.serviceWorker.register('/sw.js') }")
            page.wait_for_function("() => !!navigator.serviceWorker.controller")
            for suffix in ("?v=qa", ""):
                page.evaluate("""suffix => {
                    const frame = Object.assign(document.createElement('iframe'), {
                        src: '/runway-52.html' + suffix, className: 'runway-table', width: 380, height: 640
                    })
                    document.body.replaceChildren(frame)
                }""", suffix)
                page.wait_for_function(CONTENT_PROBES["games-ludo"], timeout=20000)
                assert page.evaluate("() => !!navigator.serviceWorker.controller")
            print("PWA static iframe with and without a version query: ok")
        finally:
            context.close()
            browser.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--instance", type=Path, default=DEFAULT_INSTANCE)
    run(parser.parse_args().instance)
