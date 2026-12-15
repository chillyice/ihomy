"""python test/automation/homestead_voyage_ui.py"""
from pathlib import Path

from playwright.sync_api import expect
from homestead_ui import mounted_fixture


def verify():
    source = (Path(__file__).parent / "fixtures/homestead_voyage_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(source) as page:
        def button(name):
            return page.get_by_role("button", name=name)

        def fits():
            assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth")

        expect(button("出航")).to_be_disabled(timeout=120_000)
        page.get_by_text("行舟手记").click()
        expect(page.get_by_text("线索 · 沿着灯影行舟。")).to_be_visible()
        expect(page.get_by_text("灯下有封信。")).to_have_count(0)
        page.get_by_text("行舟手记").click()
        button("松枝").click()
        assert page.evaluate("calls.pop()") == "PINE_TWIG"
        page.evaluate("state.inventory.PINE_TWIG = 5")
        button("回声窑峡").click()
        expect(button("出航")).to_be_disabled()
        expect(page.get_by_text("再修缮河街 3 段即可通航")).to_be_visible()
        button("芦湾拾灯").click()
        page.get_by_label("同行者").select_option("WOOD")
        expect(page.get_by_text("多装两件货。")).to_be_visible()
        button("出航").click()
        assert page.evaluate("calls.pop()") == {"action": "VOY_SAIL", "target": "REEDS:WOOD", "quantity": 1}
        page.evaluate("state.inventory.PINE_TWIG = 0; state.voyage.trip = {...trip, step: 2}")
        expect(button("借桨捞灯")).to_be_disabled()
        page.evaluate("state.inventory.PINE_TWIG = 3")
        button("借桨捞灯").click()
        expect(button("继续行舟")).to_be_enabled()
        page.evaluate("state.inventory.PINE_TWIG = 0")
        expect(button("继续行舟")).to_be_disabled()
        button("追逐河灯").click()
        expect(button("追逐河灯")).to_contain_text("得 3 件")
        expect(button("追逐河灯")).to_contain_text("失手掉 2 件")
        button("继续行舟").click()
        assert page.evaluate("calls.pop()") == {"action": "VOY_CHOOSE", "target": "3:2:1", "quantity": 1}
        page.evaluate("state.voyage.trip = trip")
        expect(button("驶向终点")).to_be_disabled()
        page.set_viewport_size({"width": 320, "height": 640})
        page.evaluate("document.documentElement.classList.add('dark'); changeLocale('en')")
        button("Hug the bank").click()
        page.evaluate("state.busy = true")
        expect(button("Finish the voyage")).to_be_disabled()
        page.evaluate("state.busy = false")
        fits()
        button("Dock early").click()
        expect(page.get_by_text("Cargo if you dock now")).to_be_visible()
        button("Stay aboard").click()
        assert page.evaluate("calls.length") == 0
        button("Dock early").click()
        button("Confirm docking").click()
        assert page.evaluate("calls.pop()") == {"action": "VOY_LAND", "target": "REEDS", "quantity": 1}
        page.evaluate("""Object.assign(state.voyage, {trip:null, remaining:0, last:{...trip, finished:false}})
            document.documentElement.classList.add('ht-mode')""")
        expect(page.get_by_text("Reed Bay · Docked early")).to_be_visible()
        expect(button("Cast off")).to_be_disabled()
        page.evaluate("""Object.assign(state.voyage, {
            last:{...trip, finished:true, page:'LAMP'}, pages:[{...state.voyage.pages[0], unlocked:true}]
        })""")
        expect(page.get_by_text("Recorded “River lights”")).to_be_visible()
        page.get_by_text("River journal").click()
        expect(page.locator("details").get_by_text("A letter was tucked inside.")).to_be_visible()
        fits()
        print("PASS route gates, costs and crew, choice reset, cargo limits, docking, journal and narrow English text mode")


if __name__ == "__main__":
    verify()
