"""Mount a Vue fixture against the project's real Vite dev server in Chromium."""
from contextlib import contextmanager
from pathlib import Path
import os
import json
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.request

from playwright.sync_api import sync_playwright


FRONTEND = Path(__file__).resolve().parents[2] / "frontend"


@contextmanager
def mounted_fixture(source, base=None, *, real_scene=False):
    """Source is an ES module that mounts into #app. Pass base to reuse running Vite."""
    with tempfile.TemporaryDirectory(prefix="homestead-ui-", dir=FRONTEND) as folder:
        if hasattr(sys.stdout, "reconfigure"):
            sys.stdout.reconfigure(errors="backslashreplace")
        fixture = Path(folder)
        (fixture / "entry.js").write_text(source, encoding="utf-8")
        (fixture / "index.html").write_text(
            '<meta charset="UTF-8"><link rel="icon" href="data:,"><div class="hs-shell"><div id="app"></div>'
            '<div id="homestead-action-layer"></div></div><script type="module" src="./entry.js"></script>',
            encoding="utf-8",
        )
        process = None
        try:
            if not base:
                # The app API imports the whole site router. Fixture callbacks supply the service
                # responses here; Vue, Element Plus and the SFCs use their real implementations.
                folder_url = json.dumps(fixture.as_posix())
                src_url = json.dumps((FRONTEND / "src").as_posix())
                (fixture / "api.js").write_text("export const homesteadApi = {}, userPrefApi = {}", encoding="utf-8")
                (fixture / "vite.config.mjs").write_text("""
import vue from '@vitejs/plugin-vue'
const dir = """ + folder_url + r"""
const realScene = """ + json.dumps(real_scene) + r"""
const elementPlus = """ + json.dumps(real_scene or "element-plus" in source) + r"""
export default {
  plugins: [{
    name: 'homestead-fixture-art', enforce: 'pre',
    load(id) {
      if (realScene) return
      if (/\/(gearArt|materialArt)\.js$/.test(id)) return 'export const gearArt = new Map(), gearArtwork = code => gearArt.get(code), materialArt = {}, fieldArt = {}, observationArt = {}, starLensArt = {}'
      if (/\/(HomesteadCharacter|CharacterEditor)\.vue$/.test(id)) return '<template><span /></template>'
    },
  }, vue()],
  resolve: { alias: [{ find: /^@[/]api$/, replacement: dir + '/api.js' }, { find: '@', replacement: """ + src_url + """ }] },
  cacheDir: dir + '/cache',
  server: { hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true, include: elementPlus ? ['vue', 'vue-i18n', 'element-plus'] : ['vue', 'vue-i18n'] },
}
""", encoding="utf-8")
                with socket.socket() as sock:
                    sock.bind(("127.0.0.1", 0))
                    port = sock.getsockname()[1]
                base = f"http://127.0.0.1:{port}"
                with (fixture / "server.log").open("w", encoding="utf-8") as log:
                    process = subprocess.Popen(
                        [shutil.which("node"), "node_modules/vite/bin/vite.js", "--host", "127.0.0.1",
                         "--port", str(port), "--strictPort", "--config", str(fixture / "vite.config.mjs")],
                        cwd=FRONTEND, stdout=log, stderr=subprocess.STDOUT,
                        creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
                    )
            url = f"{base.rstrip('/')}/{fixture.name}/index.html"
            deadline = time.monotonic() + 120
            while True:
                try:
                    with urllib.request.urlopen(url, timeout=2):
                        break
                except OSError:
                    if time.monotonic() >= deadline or (process and process.poll() is not None):
                        raise RuntimeError(f"Vite did not serve {url}")
                    time.sleep(0.25)
            with sync_playwright() as pw:
                exe = os.environ.get("CHROMIUM_PATH")
                if not exe and os.name == "nt":
                    exe = next((str(path) for name, file in [
                        ("PROGRAMFILES(X86)", "Microsoft/Edge/Application/msedge.exe"),
                        ("PROGRAMFILES", "Google/Chrome/Application/chrome.exe"),
                    ] if (path := Path(os.environ.get(name, "")) / file).is_file()), None)
                browser = pw.chromium.launch(executable_path=exe)
                try:
                    page = browser.new_page()
                    errors, pending = [], set()
                    page.on("request", lambda req: pending.add(req.url))
                    page.on("requestfinished", lambda req: pending.discard(req.url))
                    page.on("requestfailed", lambda req: pending.discard(req.url))
                    page.on("pageerror", lambda error: errors.append(str(error)))
                    page.on("console", lambda message: errors.append(message.text) if message.type == "error" else None)
                    page.goto(url, wait_until="commit", timeout=120_000)
                    try:
                        yield page
                    except Exception:
                        if errors:
                            print("Browser errors:", errors, flush=True)
                        if pending:
                            print("Pending modules:", list(pending)[:10], flush=True)
                        print("Visible browser text:", page.locator("body").inner_text()[:1000], flush=True)
                        raise
                    assert not errors, errors
                finally:
                    browser.close()
        finally:
            if process:
                process.terminate()
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()
