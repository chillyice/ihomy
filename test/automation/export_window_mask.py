"""Export the Web window silhouette for native clients using the existing Playwright setup.

Run python test/automation/export_window_mask.py after changes to the Web casement,
frame, or foliage artwork. Both apps project this untransformed mask at runtime.
"""
from base64 import b64decode
from pathlib import Path
import re

from playwright.sync_api import sync_playwright


SOURCE = Path(__file__).resolve().parents[2] / "frontend" / "src"
MASK = SOURCE / "assets" / "lighting" / "window-aperture.png"


def export_mask():
    # Keep these pure drawing helpers together. No app boot, network, mocks, or
    # credentials. The unused desk/weather imports do not run in this pass.
    code = []
    for module in ("windowFoliage", "windowSash", "windowProjection"):
        js = (SOURCE / "utils" / f"{module}.js").read_text(encoding="utf-8-sig")
        code.append(re.sub(r"^import .*?$|^export ", "", js, flags=re.MULTILINE))
    code.append("""
        const plane = document.createElement('canvas')
        plane.width = 768
        plane.height = Math.round(frameHeight * plane.width)
        if (!paintWindowPlane(plane, CASEMENTS, [], 0)) throw new Error('mask unavailable')
        const ctx = plane.getContext('2d')
        const alpha = (x, y) => ctx.getImageData(x * plane.width, y * plane.height, 1, 1).data[3]
        if (alpha(.5,.2) || alpha(.2,.48) || !alpha(.2,.2) || !alpha(.62,.67)) {
          throw new Error('window frame geometry changed')
        }
        return plane.toDataURL('image/png').split(',')[1]
    """)
    with sync_playwright() as pw:
        browser = pw.chromium.launch(headless=True, args=["--disable-background-networking"])
        try:
            page = browser.new_page()
            page.context.set_offline(True)
            data = page.evaluate("() => {\n" + "\n".join(code) + "\n}")
        finally:
            browser.close()
    MASK.parent.mkdir(parents=True, exist_ok=True)
    MASK.write_bytes(b64decode(data, validate=True))
    print(MASK.name, MASK.stat().st_size)


if __name__ == "__main__":
    export_mask()
