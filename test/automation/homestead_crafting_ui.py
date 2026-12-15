"""python test/automation/homestead_crafting_ui.py [--base http://127.0.0.1:5173]"""
import argparse
from pathlib import Path
from playwright.sync_api import expect
from homestead_ui import mounted_fixture


def verify(base=None):
    source = (Path(__file__).parent / "fixtures/homestead_crafting_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(source, base) as page:
        page.set_default_timeout(30_000)
        open_recipe = page.get_by_role("button", name="开锋刀", exact=False)
        open_recipe.first.click(timeout=300_000)
        dialog = page.get_by_role("dialog")
        structure = dialog.get_by_label("结构辅材")
        process = dialog.get_by_label("工艺辅材")
        structure.select_option("WOOD_A")
        process.select_option("STONE_C")
        expect(structure).to_have_value("")
        expect(process).to_have_value("STONE_C")
        assert page.evaluate("fixtureCalls.filter(x => x[0]==='quote').at(-1)[2]") == {"process": "STONE_C"}
        page.evaluate("fixture.tier=4")
        open_recipe.first.click()
        structure.select_option("WOOD_A")
        process.select_option("WOOD_A")
        expect(structure).to_have_value("WOOD_A")
        expect(process).to_have_value("WOOD_A")
        dialog.locator('input[type="number"]').fill("2")
        dialog.get_by_role("button", name="加入队列").click()
        assert page.evaluate("fixtureCalls.find(x => x[0]==='craft')") == [
            "craft", "OPEN", False, 2, True, {"structure": "WOOD_A", "process": "WOOD_A"},
        ]
        print("PASS CraftSelection and WorkshopPane: low/high tiers, quote and queued batch")

        page.evaluate("fixture.kind='book'")
        recipe = page.locator("select").filter(has=page.locator('option[value="BP_OPEN"]'))
        recipe.select_option("BP_LOCKED")
        start = page.locator("button.hs-card-go")
        expect(start).to_be_disabled()
        recipe.select_option("BP_OPEN")
        start.click()
        assert page.evaluate("fixtureCalls.find(x => x[0]==='navigate')") == ["navigate", "BP_OPEN"]
        page.get_by_label("图样类别").select_option("merge")
        first = page.get_by_label("OPEN", exact=False)
        second = page.get_by_label("GUARD", exact=False)
        expect(first.locator("option")).to_have_count(2)
        first.select_option("1")
        second.select_option("2")
        page.evaluate("fixture.qty=1")
        expect(start).to_be_disabled()
        page.evaluate("fixture.qty=2; fixture.coins=0")
        expect(start).to_be_disabled()
        page.evaluate("fixture.coins=10; fixture.queueFull=true")
        expect(start).to_be_enabled()
        queued = page.get_by_role("button", name="加入队列")
        expect(queued).to_be_disabled()
        page.evaluate("fixture.queueFull=false")
        queued.click()
        assert page.evaluate("fixtureCalls.find(x => x[0]==='merge')") == ["merge", "BP_FOLD", 1, 2, True]
        expect(start).to_be_disabled()
        print("PASS BlueprintBook: discovery, input reservations, stock, coins and queue capacity")

        page.evaluate("fixture.kind='gear'")
        page.get_by_role("button", name="武器格 · 折锋刀", exact=False).click()
        fast = page.get_by_role("button", name="快攻", exact=True)
        pierce = page.get_by_role("button", name="破甲", exact=True)
        expect(fast).to_be_disabled()
        pierce.click()
        expect(pierce).to_have_attribute("aria-pressed", "true")
        expect(fast).to_be_enabled()
        assert page.evaluate("fixtureCalls.find(x => x[0]==='stance')") == ["stance", 21, "PIERCE"]
        print("PASS GearPane: equipped instance stance changes and confirmed active state")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base")
    verify(parser.parse_args().base)
