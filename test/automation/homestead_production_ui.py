"""python test/automation/homestead_production_ui.py"""
import json
from pathlib import Path

from playwright.sync_api import expect
from homestead_ui import mounted_fixture


def inspect_work_item(page, row, *, escape=False):
    # 可见性断言无法发现两层同时可见而图鉴实际被工作遮住的情况。
    work = page.locator(".hs-action-dialog")
    runs = work.locator(".work-runs input")
    before = runs.input_value()
    name = row.locator(".work-res-name").inner_text().removeprefix("技能精华 · ")
    row.click()
    guide = page.locator(".hs-guide-overlay .el-dialog")
    expect(guide.locator(".el-dialog__title")).to_have_text(name)
    expect(work).to_be_visible()
    guide.locator(".hs-guide-related button").click(timeout=5000)
    expect(guide.locator(".el-dialog__title")).to_have_text("松枝")
    assert guide.evaluate("""el => {
        const b = el.getBoundingClientRect()
        return el.contains(document.elementFromPoint(b.x + b.width / 2, b.y + b.height / 2))
    }"""), "图鉴被其他弹窗遮挡"
    if escape:
        page.keyboard.press("Escape")
    else:
        guide.locator(".el-dialog__headerbtn").click()
    expect(guide).to_be_hidden()
    expect(work).to_be_visible()
    expect(runs).to_have_value(before)


def verify_gathering(page, sample):
    scenes = page.locator(".gather-scene")
    expect(scenes).to_have_count(9, timeout=120_000)
    assert page.get_by_label("采集阶段").count() == 0
    assert page.get_by_label("辅材目标").count() == 0
    for skill in dict.fromkeys(zone["skill"] for zone in sample["zones"]):
        page.evaluate("skill => fixture.skill = skill", skill)
        names = [zone["name"] for zone in sample["zones"] if zone["skill"] == skill]
        expect(scenes.locator("h3")).to_have_text(names)
        for tier, place in enumerate(names, 1):
            cards = scenes.nth(tier - 1).locator(".work-cards button")
            materials = [row["name"] for row in sample["materials"] if row["skill"] == skill and row["tier"] == tier]
            expect(cards.locator("strong")).to_have_text([*materials, place])
            expect(cards.locator("b")).to_have_text(["×4–8", "×8–16", "×8–16", "各 33.3%"])
            expect(cards.locator(".gather-copy small")).to_have_text(["精华 0.0833%"] * 4)

    page.evaluate("fixture.skill='WOOD'")
    dialog = page.get_by_role("dialog")
    first = scenes.first.locator("button")
    last = scenes.last.locator("button")
    expect(scenes.first.locator("h3")).to_have_text("桑树坡")
    assert first.evaluate_all("cards => new Set(cards.map(c => c.offsetTop)).size") == 1
    page.set_viewport_size({"width": 320, "height": 720})
    for locale, name in (("en", "33.3% each"), ("zh-CN", "各 33.3%")):
        page.evaluate("locale => fixtureLocale.value = locale", locale)
        expect(first.last).to_contain_text(name)
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        assert first.evaluate_all("cards => new Set(cards.map(c => c.offsetTop)).size") == 2

    first.last.click()
    expect(dialog).to_have_accessible_name("桑树坡")
    expect(dialog).to_contain_text("随机获得一种材料")
    expect(dialog).to_contain_text("多收 +1% · 例如采到 8 件，有 8% 概率再得 1 件。")
    pool = ["×4–8 · 33.3%", "×8–16 · 33.3%", "×8–16 · 33.3%", "0.1249%"]
    expect(dialog.locator(".work-res-row b")).to_have_text(pool)
    runs = dialog.locator(".work-runs input")
    runs.fill("13")
    inspect_work_item(page, dialog.locator(".work-res-row").first)
    inspect_work_item(page, dialog.locator(".work-res-row").last, escape=True)
    runs.fill("")
    dialog.get_by_role("button", name="加入队列").click()
    assert page.evaluate("fixtureCalls.at(-1)") == ["queue", "G2_WOOD_T1_ALL", 0, None]
    page.evaluate("fixture.request='G2_WOOD_T9_ALL'; fixture.seq++")
    expect(dialog).to_be_visible()
    expect(last.last).to_be_in_viewport()
    expect(dialog.locator(".work-res-row b")).to_have_text(pool)
    dialog.locator(".hs-card-go").click()
    assert page.evaluate("fixtureCalls.at(-1)") == ["start", "G2_WOOD_T9_ALL", 7, None]

    page.evaluate("fixture.request='G2_WOOD_T1_B'; fixture.seq++")
    expect(dialog).to_be_visible()
    expect(first.nth(2)).to_be_in_viewport()
    assert page.evaluate("fixture.request") == ""
    dialog.get_by_role("button", name="加入队列").click()
    assert page.evaluate("fixtureCalls.at(-1)") == ["queue", "G2_WOOD_T1_B", 7, None]
    first.nth(2).click()
    expect(dialog.locator(".work-res-row b")).to_have_text(["×8–16", "0.1249%"])
    dialog.locator(".hs-card-go").click()
    assert page.evaluate("fixtureCalls.at(-1)") == ["start", "G2_WOOD_T1_B", 0, None]
    method = page.get_by_label("采集工法")
    for code in ("G2_WOOD_M120", "G2_WOOD_M140"):
        method.select_option(code)
        expect(last.first.locator("strong")).to_have_text("铁桦木")
        last.first.click()
        dialog.locator(".hs-card-go").click()
        assert page.evaluate("fixtureCalls.at(-1)") == ["start", code, 0, None]

    page.evaluate("fixture.page='explore'")
    expect(scenes).to_have_count(0)
    page.evaluate("fixture.page='gather'")
    expect(method).to_have_value("G2_WOOD_M140")
    page.evaluate("fixture.request='G2_WOOD_T1_AUX'; fixture.seq++")
    dialog.locator(".hs-card-go").click()
    assert page.evaluate("fixtureCalls.at(-1)") == ["start", "G2_WOOD_T1_B", 7, None]
    expect(method).to_have_value("G2_WOOD_M140")
    page.evaluate("fixture.account=8; fixture.level=1")
    expect(method).to_have_value("")
    last.last.click()
    expect(dialog.locator(".hs-card-go")).to_be_disabled()
    expect(dialog.get_by_role("button", name="加入队列")).to_be_disabled()


def verify_workshops(page, sample):
    page.set_viewport_size({"width": 1140, "height": 780})
    for code in ("COOKING", "BREWING"):
        page.evaluate("skill => Object.assign(fixture, {page:'process',skill,request:'',level:150})", code)
        recipes = [row for row in sample["work"] if row["skill"] == code]
        cards = page.locator(".work-section .work-cards button")
        expect(cards).to_have_count(len(recipes))
        expect(page.locator(".work-section h3")).to_have_count(2)
        assert not page.locator(".el-pagination, .work-pages, .work-stages").count()
        assert len(set(cards.evaluate_all("buttons => buttons.map(b => b.offsetLeft)"))) >= 4
        page.set_viewport_size({"width": 360, "height": 740})
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        expect(cards).to_have_count(len(recipes))
        last = recipes[-1]
        page.evaluate("code => {fixture.request = code; fixture.seq++}", last["code"])
        dialog = page.get_by_role("dialog")
        expect(dialog).to_have_accessible_name(last["name"])
        page.set_viewport_size({"width": 1140, "height": 780})
        inspect_work_item(page, dialog.locator(".work-res-row").first, escape=True)
        inspect_work_item(page, dialog.locator(".work-res-row").last)
        dialog.get_by_role("button", name="加入队列").click()
        assert page.evaluate("fixtureCalls.at(-1)") == ["queue", last["code"], 0, None]
        expect(cards.last).to_be_in_viewport()
        page.set_viewport_size({"width": 1140, "height": 780})


def verify():
    here = Path(__file__).resolve().parent
    directory = here.parents[1] / "backend/src/main/resources/content/homestead"
    catalog = json.loads((directory / "production-v2.json").read_text(encoding="utf-8"))
    sample = dict(
        actions=[row for row in catalog["actions"] if row["code"].startswith("G2_")],
        materials=catalog["materials"], items=catalog["items"], gatheringJobs=catalog["gatheringJobs"],
        skills=json.loads((directory / "skills.json").read_text(encoding="utf-8"))["skills"],
        work=[row for row in catalog["actions"] if row["skill"] in ("COOKING", "BREWING")],
        zones=json.loads((directory / "zones.json").read_text(encoding="utf-8"))["zones"],
    )
    entry = (here / "fixtures/homestead_production_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(entry.replace("__PRODUCTION_FIXTURE__", json.dumps(sample, ensure_ascii=False)), real_scene=True) as page:
        page.set_default_timeout(30_000)
        verify_gathering(page, sample)
        verify_workshops(page, sample)
        page.evaluate("fixtureLocale.value='zh-CN'; fixture.page='bag'")
        estimate = page.locator(".hs-qty-panel [aria-live=polite]")
        expect(estimate).to_contain_text("预计到账 9 铜板")
        expect(estimate).to_contain_text("余数 0.92 → 0")
        page.evaluate("fixture.saleCount=7")
        expect(estimate).to_contain_text("余数 0.92 → 0.99")
        page.evaluate("fixture.saleMode='TRADE'")
        expect(page.locator(".hs-inspector")).to_contain_text("谈成按原价的 151%")
        page.evaluate("fixture.page='explore'")
        supply = page.locator("select")
        expect(supply).to_have_value("")
        page.locator(".hs-region-foot button").click()
        supply.select_option("P2_WOOD_T1_FIELD_ITEM")
        page.locator(".hs-region-foot button").click()
        assert page.evaluate("fixtureCalls.filter(c => c[0]==='dispatch')") == [
            ["dispatch", "HILL_PATH", ""], ["dispatch", "HILL_PATH", "P2_WOOD_T1_FIELD_ITEM"],
        ]
        print("PASS 54 scenes, 216 cards, yield ranges and essence odds, nested item guide, start/queue, jumps, T9 mastery, memory, locks, mobile, unpaged workshops and optional field supply")


if __name__ == "__main__":
    verify()
