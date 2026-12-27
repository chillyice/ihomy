"""验证已接管页面的 Service Worker、静态 iframe 和离线深链恢复，独立于默认禁用 SW 的截图矩阵。"""
import argparse
import json
from pathlib import Path
from urllib.parse import urlsplit

from matrix_fixture import DEFAULT_INSTANCE, instance_origin, owner_session
from web_matrix import CONTENT_PROBES


def run(instance):
    from playwright.sync_api import sync_playwright
    base = instance_origin(json.loads((instance / "accounts.json").read_text(encoding="utf-8")))
    with sync_playwright() as pw:
        browser = pw.chromium.launch(args=[
            "--mute-audio", "--disable-background-networking", "--disable-sync",
            "--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1",
        ])
        context = browser.new_context(accept_downloads=False, locale="zh-CN")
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

            # 新缓存里只有首屏依赖，第一次断网直达登录页不能出现空白页。
            # 只切换本次浏览器上下文，不更改系统网络。重试必须保留原始查询参数。
            target = base + "/login?redirect=%2Fweather"
            # 在已被 SW 接管的同一标签内断网、跳转和恢复。新开标签可能在网络模拟生效前先启动首个请求。
            recovery = page
            recovery.set_default_timeout(35000)
            session = context.new_cdp_session(recovery)
            session.send("Network.enable")

            def set_network(offline):
                # Chromium 的请求层和 navigator 的网络状态分别控制。换文档后核实二者仍一致。
                context.set_offline(offline)
                session.send("Network.overrideNetworkState", {
                    "offline": offline, "latency": 0, "downloadThroughput": -1, "uploadThroughput": -1,
                })

            def confirm_offline():
                set_network(True)
                recovery.wait_for_function("() => !navigator.onLine", polling=100)

            confirm_offline()
            response = recovery.goto(target, wait_until="domcontentloaded")
            assert response and response.from_service_worker
            confirm_offline()
            notice = recovery.locator(".route-unavailable")
            notice.locator("a[href='/']").wait_for(state="visible")
            assert notice.get_by_role("button", name="重试").is_visible()
            assert "此页面尚未离线保存" in notice.inner_text()
            assert recovery.evaluate("() => !navigator.onLine && !sessionStorage.getItem('ihomy:chunk-heal')")
            assert recovery.url == target
            # 手动重试仍处于离线状态，首页应继续使用已缓存的访客外壳。
            recovery.evaluate("window.beforeManualRetry = true")
            with recovery.expect_response(lambda r: r.url == target and r.request.is_navigation_request()
                                          and r.request.frame == recovery.main_frame) as reload:
                notice.get_by_role("button", name="重试").click()
            assert reload.value.from_service_worker
            recovery.wait_for_function("""() => !window.beforeManualRetry && document.readyState === 'complete' &&
                performance.getEntriesByType('navigation')[0]?.type === 'reload'""")
            confirm_offline()
            notice.wait_for(state="visible")
            assert recovery.url == target
            assert recovery.evaluate("() => !navigator.onLine")
            recovery.evaluate("window.beforeCachedHome = true")
            notice.locator("a[href='/']").click()
            # 暖居桌面有两种容器标签。必须出现首页内容，不能只靠 main 或导航栏判通过。
            recovery.wait_for_function("""() => {
                const home = document.querySelector('#app .gc-home .gc-h2, #app .home-page, #app .wh .wh-head');
                return location.pathname === '/home' && !document.querySelector('.route-unavailable') &&
                    home?.offsetWidth > 0 && home.offsetHeight > 0;
            }""", polling=100)
            assert recovery.evaluate("() => window.beforeCachedHome && !navigator.onLine")
            recovery.goto(target, wait_until="domcontentloaded")
            confirm_offline()
            notice.wait_for(state="visible")
            assert "此页面尚未离线保存" in notice.inner_text()
            assert recovery.url == target
            set_network(False)
            # 热切换布局时两个表单可能短暂共存，最终只能保留一个可操作的登录页。
            recovery.wait_for_function("""() => {
                const controls = document.querySelectorAll('input[name=password]');
                return navigator.onLine && !document.querySelector('.route-unavailable') &&
                    controls.length === 1 && controls[0].offsetWidth > 0;
            }""", polling=100)
            assert recovery.url == target
            print("PWA offline notice and automatic deep-link retry: ok")
        finally:
            context.close()
            browser.close()


def hosted_updates(instance):
    """原生容器从旧 SW 迁移，以及换版期间懒加载脚本一次返回 HTML 后的恢复。"""
    from playwright.sync_api import sync_playwright
    credentials = json.loads((instance / "accounts.json").read_text(encoding="utf-8"))
    base = instance_origin(credentials)
    profile = owner_session(base, credentials, {})
    identity = {"accessToken": profile["token"], "user": json.loads(profile["userInfo"])}
    with sync_playwright() as pw:
        browser = pw.chromium.launch(args=[
            "--mute-audio", "--disable-background-networking", "--disable-sync",
            "--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1",
        ])
        try:
            for case in ("upgrade", "fresh", "stale"):
                context = browser.new_context(accept_downloads=False, locale="zh-CN")
                scripts = []

                def serve(route):
                    if not route.request.url.startswith(base + "/"):
                        return route.abort()
                    path = urlsplit(route.request.url).path
                    if path.startswith("/assets/EightBall-") and path.endswith(".js"):
                        scripts.append(path)
                        if case == "stale" and len(scripts) == 1:
                            return route.fulfill(status=200, content_type="text/html", body="<!doctype html>")
                    return route.continue_()

                context.route("**/*", serve)
                page = context.new_page()
                page.set_default_timeout(60000)
                if case == "upgrade":
                    # 普通浏览器仍应自动注册，之后让同一个标签切换成旧版内嵌访问。
                    page.goto(base + "/home", wait_until="domcontentloaded")
                    page.wait_for_function("() => !!navigator.serviceWorker.controller")
                page.add_init_script("""(() => {
                    if (window.top !== window || location.origin !== """ + json.dumps(base) + """) return;
                    const snapshot = """ + json.dumps(identity) + """;
                    window.backRequests = 0;
                    window.ihomyHost = {postMessage: s => queueMicrotask(() => {
                        const {id, action, sentToken} = JSON.parse(s);
                        if (action === 'back' && !sentToken) window.backRequests++;
                        const result = action === 'back' ? {handled: true} : snapshot;
                        window.ihomyHost.onmessage({data: JSON.stringify({...result, id})});
                    })};
                })()""")
                page.goto(base + "/games/pool?via=qa", wait_until="commit")
                page.wait_for_function(CONTENT_PROBES["games-pool"])
                page.wait_for_function("""async () => !navigator.serviceWorker.controller &&
                    (await navigator.serviceWorker.getRegistrations()).length === 0""", polling=150)
                assert page.evaluate("""() => !!window.ihomyHost && location.pathname === '/games/eight-ball' &&
                    location.search === '?via=qa' && !document.querySelector('.route-unavailable')""")
                if case == "stale":
                    assert len(scripts) == 2, "旧脚本应仅自动重试一次"
                if case == "fresh":
                    page.goto(base + "/tools/light-lab", wait_until="domcontentloaded")
                    page.wait_for_function(CONTENT_PROBES["tools-light-lab"], timeout=80000)
                    page.locator(".hud button.hud-back").click()
                    page.wait_for_function("() => window.backRequests === 1")
                    assert urlsplit(page.url).path == "/tools/light-lab"
                print("Hosted page", case, "ok", flush=True)
                context.close()
        finally:
            browser.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--instance", type=Path, default=DEFAULT_INSTANCE)
    location = parser.parse_args().instance
    run(location)
    hosted_updates(location)
