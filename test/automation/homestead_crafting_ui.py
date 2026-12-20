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
        wood = dialog.get_by_role("button", name="白蜡木")
        stone = dialog.get_by_role("button", name="石英")
        wood.click()
        expect(wood).to_have_attribute("aria-pressed", "true")
        stone.click()
        expect(wood).to_have_attribute("aria-pressed", "false")
        expect(stone).to_have_attribute("aria-pressed", "true")
        assert page.evaluate("fixtureCalls.filter(x => x[0]==='quote').at(-1)[2]") == {"process": "STONE_C"}
        dialog.get_by_role("button", name="基础做法").click()
        expect(stone).to_have_attribute("aria-pressed", "false")
        page.evaluate("fixture.tier=4")
        open_recipe.first.click()
        stone.click()
        wood.click()
        expect(wood).to_have_attribute("aria-pressed", "true")
        expect(stone).to_have_attribute("aria-pressed", "false")
        dialog.locator('input[type="number"]').fill("2")
        costs = dialog.locator(".materials button")
        expect(costs).to_contain_text(["×6 LOG 已有 10", "×2 WOOD_A 已有 3"], use_inner_text=True)
        expect(dialog.get_by_text("开锋刀 ×2", exact=True)).to_be_visible()
        expect(dialog.get_by_text("同阶换料")).to_have_count(0)
        dialog.get_by_role("button", name="加入队列").click()
        assert page.evaluate("fixtureCalls.find(x => x[0]==='craft')") == [
            "craft", "OPEN", False, 2, True, {"structure": "WOOD_A"},
        ]
        print("PASS CraftSelection and WorkshopPane: single additive, main material and queued batch totals")

        page.set_viewport_size({"width": 360, "height": 800})
        open_tool = page.get_by_role("button", name="拾柴斧", exact=False)
        open_tool.first.click()
        dialog.get_by_role("button", name="同阶换料").click()
        expect(dialog.get_by_text("这件工具已经用了这种辅材", exact=False)).to_be_visible()
        expect(dialog.locator("button.hs-card-go")).to_be_disabled()
        jade = dialog.get_by_role("button", name="青玉")
        jade.click()
        expect(jade).to_have_attribute("aria-pressed", "true")
        expect(costs).to_contain_text(["×4 STONE_C4 已有 5"], use_inner_text=True)
        dialog.get_by_label("辅材阶位").select_option("STONE_C")
        expect(stone).to_have_attribute("aria-pressed", "true")
        dialog.locator("button.hs-card-go").click()
        dialog.get_by_role("button", name="取消", exact=True).click()
        assert not page.evaluate("fixtureCalls.some(x=>x[0]==='tool')")
        dialog.get_by_role("button", name="加入队列").click()
        dialog.get_by_role("button", name="确认换料并排队", exact=True).click()
        assert page.evaluate("fixtureCalls.filter(x=>x[0]==='tool').at(-1)") == [
            "tool", "T_WOOD", False, True, {"process":"STONE_C"}, True,
        ]

        page.evaluate("fixture.tier=9")
        open_tool.first.click()
        expect(dialog.get_by_text("保留 T9", exact=False)).to_be_visible()
        jade.click()
        dialog.locator("button.hs-card-go").click()
        dialog.get_by_role("button", name="确认换料", exact=True).click()
        assert page.evaluate("fixtureCalls.filter(x=>x[0]==='tool').at(-1)") == [
            "tool", "T_WOOD", False, False, {"process":"STONE_C4"}, True,
        ]
        page.evaluate("fixture.legacy=true")
        open_tool.first.click()
        expect(wood).to_have_attribute("aria-pressed", "true")
        dialog.locator("button.hs-card-go").click()
        dialog.get_by_role("button", name="确认换料", exact=True).click()
        assert page.evaluate("fixtureCalls.filter(x=>x[0]==='tool').at(-1)") == [
            "tool", "T_WOOD", False, False, {"structure":"WOOD_A"}, True,
        ]
        print("PASS Tools: reject same material, choose lower tier, cancel, queue and replace at max tier")

        page.evaluate("fixture.kind='book'")
        recipe = page.get_by_role("combobox", name="查找图样")
        recipe.click()
        page.get_by_role("option", name="护手刀").click()
        start = page.locator("button.hs-card-go")
        expect(page.locator(".book-name")).to_contain_text("尚待发现")
        expect(start).to_have_count(0)
        recipe.click()
        page.get_by_role("option", name="开锋刀").click()
        start.click()
        assert page.evaluate("fixtureCalls.find(x => x[0]==='navigate')") == ["navigate", "BP_OPEN"]
        page.get_by_label("图样类别").select_option("merge")
        first = page.get_by_role("combobox", name="OPEN", exact=True)
        second = page.get_by_role("combobox", name="GUARD", exact=True)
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
