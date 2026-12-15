"""python test/automation/homestead_production_ui.py"""
import json
from pathlib import Path

from playwright.sync_api import expect
from homestead_ui import mounted_fixture


def verify():
    here = Path(__file__).resolve().parent
    directory = here.parents[1] / "backend/src/main/resources/content/homestead"
    catalog = json.loads((directory / "production-v2.json").read_text(encoding="utf-8"))
    chain = next(row for row in catalog["foodChains"] if row["skill"] == "COOKING" and row["tier"] == 9)
    actions = [row for row in catalog["actions"] if row["skill"] == "WOOD" or row["code"] in chain["actions"]]
    legacy = json.loads((directory / "items.json").read_text(encoding="utf-8"))
    items = {row["code"]: row for row in [*legacy["items"], *catalog["items"]]}
    sample = dict(
        items=list(items.values()), actions=actions, foodChains=[chain], materials=catalog["materials"],
        gatheringJobs=[job for job in catalog["gatheringJobs"] if job["skill"] == "WOOD"],
    )
    entry = (here / "fixtures/homestead_production_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(entry.replace("__PRODUCTION_FIXTURE__", json.dumps(sample, ensure_ascii=False))) as page:
        page.set_default_timeout(30_000)
        tier = page.get_by_label("采集阶段")
        focus = page.get_by_label("辅材目标")
        expect(tier).to_have_value("9", timeout=120_000)
        for code in ("G2_WOOD_M120", "G2_WOOD_M140"):
            label = next(row["name"] for row in actions if row["code"] == code)
            page.get_by_label("主材工法").select_option(code)
            expect(page.locator(".work-cards button")).to_have_count(2)
            expect(page.locator(".work-cards").get_by_text(label, exact=True)).to_be_visible()
        page.evaluate("fixture.request='G2_WOOD_T1_B'; fixture.seq++")
        dialog = page.get_by_role("dialog")
        expect(dialog).to_be_visible()
        assert page.evaluate("fixture.request") == ""
        expect(focus).to_have_value("G2_WOOD_T1_B")
        dialog.get_by_role("button", name="加入队列").click()
        assert page.evaluate("fixtureCalls.find(c => c[0]==='queue')") == ["queue", "G2_WOOD_T1_B", 7, None]
        tier.select_option("9")
        focus.select_option("G2_WOOD_T9_B")
        page.evaluate("fixture.page='food'")
        page.get_by_role("spinbutton").fill("3")
        page.get_by_role("button", name="加入队列").click()
        assert page.evaluate("fixtureCalls.find(c => c[0]==='batch')") == ["batch", chain["item"], 3]
        expect(page.locator("ol li")).to_have_count(4)
        page.locator("article button").first.click()
        missing = next(row for row in actions if row["code"] == chain["actions"][0])["inputs"][0]["item"]
        expect(page.locator(".hs-chain-self-name")).to_have_text(items[missing]["name"])
        page.evaluate("fixture.page='gather'")
        expect(tier).to_have_value("9")
        expect(focus).to_have_value("G2_WOOD_T9_B")
        page.evaluate("fixture.account=8")
        expect(focus).to_have_value("G2_WOOD_T9_A")
        page.evaluate("fixture.page='explore'")
        supply = page.locator("select")
        expect(supply).to_have_value("")
        page.locator(".hs-region-foot button").click()
        supply.select_option("P2_WOOD_T1_FIELD_ITEM")
        page.locator(".hs-region-foot button").click()
        assert page.evaluate("fixtureCalls.filter(c => c[0]==='dispatch')") == [
            ["dispatch", "HILL_PATH", ""], ["dispatch", "HILL_PATH", "P2_WOOD_T1_FIELD_ITEM"],
        ]
        print("PASS prepared quest focus, concrete queue, T9 mastery, account-specific memory, batch shortage to codex and optional field supply")


if __name__ == "__main__":
    verify()
