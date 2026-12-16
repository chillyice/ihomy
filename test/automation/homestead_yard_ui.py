"""python test/automation/homestead_yard_ui.py [--base URL] · HOMESTEAD_YARD_SHOTS selects a screenshot directory."""
import argparse
import json
import os
from pathlib import Path

from playwright.sync_api import expect

from homestead_ui import mounted_fixture


HERE = Path(__file__).resolve().parent
DISTRICTS = {"grove": "LUMBER_YARD", "fields": "BARN", "quay": "FISH_POND", "forge": "ALCHEMY_LAB", "peaks": "QI"}


def check_landscape(page):
    images = page.locator(".scroll-sheet img.landscape")
    expect(images).to_have_count(len(DISTRICTS))
    sheet = page.locator(".scroll-sheet").bounding_box()
    panel_width = sheet["width"] / len(DISTRICTS)
    right = None
    for i, key in enumerate(DISTRICTS):
        image = images.nth(i)
        source = image.evaluate("""async img => {
            await img.decode()
            return img.className + ' ' + img.currentSrc
        }""")
        assert key in source.lower(), (key, source)
        expect(image).to_have_css("pointer-events", "none")
        box = image.bounding_box()
        assert abs(box["y"] - sheet["y"]) < 1 and abs(box["height"] - sheet["height"]) < 1
        center = box["x"] + box["width"] / 2
        assert abs(center - sheet["x"] - (i + 0.5) * panel_width) < 1, key
        # Images extend 4% past each side, leaving an 8% shared strip for the fade.
        if right is None:
            assert box["x"] <= sheet["x"]
        else:
            assert abs(right - box["x"] - 0.08 * panel_width) < 1, f"Overlap before {key}"
        right = box["x"] + box["width"]
    assert right >= sheet["x"] + sheet["width"]
    assert abs(page.locator(".atlas .pan").evaluate("el => el.scrollWidth") - sheet["width"]) < 1


def verify(base=None):
    catalog = HERE.parents[1] / "backend/src/main/resources/content/homestead/buildings.json"
    buildings = json.loads(catalog.read_text(encoding="utf-8"))["buildings"]
    source = "window.yardCatalog = " + json.dumps(buildings, ensure_ascii=False) + ";\n"
    source += (HERE / "fixtures/homestead_yard_ui.js").read_text(encoding="utf-8")
    shots = os.environ.get("HOMESTEAD_YARD_SHOTS")
    if shots:
        Path(shots).mkdir(parents=True, exist_ok=True)

    with mounted_fixture(source, base) as page:
        page.emulate_media(reduced_motion="reduce")
        page.set_viewport_size({"width": 1240, "height": 920})
        pan = page.locator(".atlas .pan")
        pan.wait_for(timeout=120_000)
        select = page.locator(".atlas-nav select")
        nav = page.locator(".atlas-nav nav button")
        selected = page.locator(".plot .site[aria-pressed=true]")
        expect(page.locator(".plot")).to_have_count(30)
        expect(page.locator(".plot .ornament")).to_have_count(19)
        expect(select).to_have_value("FISH_POND")
        expect(selected).to_be_in_viewport(ratio=0.95)
        check_landscape(page)
        for i, (key, code) in enumerate(DISTRICTS.items()):
            nav.nth(i).click()
            expect(nav.nth(i)).to_have_attribute("aria-pressed", "true")
            expect(select).to_have_value(code)
            expect(selected).to_be_in_viewport(ratio=0.95)
            if shots:
                page.locator(".atlas").screenshot(path=Path(shots) / f"desktop-{key}.png", animations="disabled")

        select.select_option("HERB_SHED")
        expect(selected).to_be_in_viewport(ratio=0.95)
        wood = page.locator(".plot").first
        wood.locator(".ornament").click()
        expect(select).to_have_value("DECOR_WOOD")
        wood.locator(".site").click()
        expect(select).to_have_value("LUMBER_YARD")
        anchor = wood.bounding_box()
        page.locator(".scale button").nth(10).click()
        expect(wood.locator(".sprite.size-4")).to_have_count(1)
        expect(wood.locator(".plaque em")).to_have_text("0")
        assert wood.bounding_box() == anchor
        page.locator(".budget .is-main").click()
        expect(wood.locator(".plaque em")).to_have_text("1")
        expect(wood.locator(".sprite.size-1")).to_have_count(1)
        assert wood.bounding_box() == anchor

        # Drag from an unselected house. Releasing must not select it.
        other = page.locator(".plot .site").nth(1).bounding_box()
        x, y = other["x"] + 50, other["y"] + 50
        page.mouse.move(x, y)
        page.mouse.down()
        page.mouse.move(x - 160, y, steps=8)
        page.mouse.up()
        assert pan.evaluate("el => el.scrollLeft") > 100
        expect(select).to_have_value("LUMBER_YARD")

        page.set_viewport_size({"width": 320, "height": 800})
        page.evaluate("document.documentElement.classList.add('dark')")
        nav.nth(2).click()
        expect(selected).to_be_in_viewport(ratio=0.95)
        check_landscape(page)
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        if shots:
            page.locator(".atlas").screenshot(path=Path(shots) / "mobile-quay.png", animations="disabled")

        # Chromium native touch scroll, not a synthetic scrollLeft assignment.
        cdp = page.context.new_cdp_session(page)
        cdp.send("Emulation.setTouchEmulationEnabled", {"enabled": True})
        left = pan.evaluate("el => el.scrollLeft")
        y = pan.bounding_box()["y"] + 160
        for x in range(260, 59, -25):
            cdp.send("Input.dispatchTouchEvent", {
                "type": "touchStart" if x == 260 else "touchMove", "touchPoints": [{"x": x, "y": y}],
            })
        cdp.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": []})
        page.wait_for_function("left => document.querySelector('.atlas .pan').scrollLeft > left + 80", arg=left)
        expect(select).to_have_value("FISH_POND")
        if shots:
            page.set_viewport_size({"width": 4980, "height": 920})
            page.locator(".scroll-sheet").screenshot(path=Path(shots) / "panorama.png", animations="disabled")
        print("PASS five landscape panels, navigation, décor, preview, upgrade, mouse and touch panning")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--base")
    verify(parser.parse_args().base)
