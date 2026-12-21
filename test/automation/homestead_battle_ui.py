"""python test/automation/homestead_battle_ui.py"""
from pathlib import Path

from playwright.sync_api import expect
from homestead_ui import mounted_fixture


def verify():
    source = (Path(__file__).parent / "fixtures/homestead_battle_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(source, real_scene=True) as page:
        def close():
            page.keyboard.press("Escape")
            expect(page.locator(".el-dialog:visible")).to_have_count(0)

        def calls():
            return page.evaluate("calls.splice(0)")

        guide = page.locator(".arena-start button")
        expect(guide).to_contain_text("野兔", timeout=120_000)
        page.locator(".prof-trigger").click()
        expect(page.locator(".prof-picker select")).to_have_value("MAGIC")
        page.get_by_role("button", name="战斗特性").click()
        expect(page.locator(".prof-stats")).to_contain_text("1.25%")
        close()

        guide.click()
        preview = page.locator(".drop-list.compact")
        expect(preview).to_contain_text("BOOK_COMMON_STRIKE")
        page.evaluate("state.campaign.learnedBooks=['BOOK_COMMON_STRIKE']; state.campaign.masteredBooks=[]")
        expect(preview.locator(".book.inactive")).to_have_count(0)
        page.evaluate("state.campaign.masteredBooks=['BOOK_COMMON_STRIKE']")
        expect(preview.locator(".book.inactive")).to_have_count(1)
        page.evaluate("state.campaign.learnedBooks=[]; state.campaign.masteredBooks=[]")
        expect(preview).to_contain_text("0.5%")
        expect(preview).to_contain_text("0.0083%")
        expect(preview.locator(".hs-material-icon")).to_have_count(3)
        expect(page.locator(".el-dialog:visible")).not_to_contain_text("免费单挑")
        page.locator(".prep-lineup button").first.click()
        expect(page.locator(".drop-list:not(.compact)")).to_contain_text("BOOK_COMMON_STRIKE")
        expect(page.locator(".el-dialog:visible")).not_to_contain_text("保底")
        page.evaluate("state.inventory.BOOK_COMMON_STRIKE=1")
        expect(page.locator(".drop-list")).to_contain_text("已持有")
        page.evaluate("state.inventory.BOOK_COMMON_STRIKE=0")
        page.locator(".arena-views button").first.click()
        count = page.locator(".arena-fields input").first
        expect(count).to_have_value("1")
        expect(page.locator(".prep-stock")).to_contain_text("未带急救品")
        start = page.locator(".arena-prep-actions .hs-card-go")
        expect(start).to_be_enabled()
        count.fill("0")
        expect(start).to_be_disabled()
        expect(page.locator(".arena-note.is-invalid")).to_contain_text("1–999，")
        count.fill("999")
        expect(start).to_be_enabled()
        expect(page.locator(".arena-prep-actions .hs-mini")).to_be_enabled()
        count.fill("1000")
        expect(start).to_be_disabled()
        expect(page.locator(".arena-prep-actions .hs-mini")).to_be_disabled()
        count.fill("1")
        assert calls() == []
        start.click()
        expect(page.locator(".arena-results")).to_be_visible(timeout=12_000)
        assert calls() == [["HUNT_1", "HUNT_RABBIT", "NORMAL"]]
        page.locator(".arena-ready button").click()
        assert calls() == ["SKILLS"]
        page.get_by_role("button", name="换对手").click()
        expect(guide).to_have_count(0)

        region = page.locator(".arena-targets button").last
        expect(region).to_have_text("青篱猎径")
        region.click()
        expect(page.locator(".arena-cost")).to_contain_text("消耗")
        expect(page.locator(".arena-cost")).to_contain_text("15 铜板/轮")
        expect(page.locator(".prep-lineup .is-boss small")).to_have_text("第 10 波")
        expect(start).to_have_text("开打")
        expect(page.locator(".el-dialog:visible")).to_contain_text("入场还缺 15 铜板")
        expect(start).to_be_disabled()
        close()
        page.locator(".arena-path button").click()
        expect(page.locator(".arena-path")).to_contain_text("图样")
        page.evaluate("state.coins=240; state.carryBags=[{bag:'FOOD', cap:2, slots:[{kind:'HEAL',name:'急救饼',qty:3}]}]")
        expect(region).to_have_text("断崖虎涧")
        region.click()
        expect(page.locator(".prep-stock")).to_contain_text("回血 ×3")
        expect(start).to_be_enabled()
        start.click()
        page.get_by_role("button", name="查看新图样").click(timeout=12_000)
        assert calls() == [["HUNT_4", None, "NORMAL"], "BP_TEST"]
        page.get_by_role("button", name="换对手").click()
        page.get_by_role("button", name="战斗收益").click()
        earnings = page.locator(".earnings")
        expect(earnings).to_contain_text("首轮结算")
        page.evaluate("""state.campaign.earnings={
          entryId:'one',region:'HUNT_4',rounds:25,wins:23,waves:238,durationMs:3661000,coins:530,lostFees:30,
          loot:{RABBIT_FUR:1200,BOOK_COMMON_STRIKE:2},consumed:{RABBIT_FUR:3},blueprints:['BP_TEST'],
          xp:3030,professionXp:{QI:3030},skillXp:{COMMON_STRIKE:12}
        }""")
        for text in ("25 轮", "01:01:01", "+500", "技能书", "+1,200", "补给消耗", "-3", "+3,030", "+12", "试作图"):
            expect(earnings).to_contain_text(text)
        page.evaluate("state.campaign.earnings.loot.RABBIT_FUR++")
        expect(earnings).to_contain_text("+1,201")
        page.set_viewport_size({"width":320,"height":720})
        page.evaluate("english();document.documentElement.classList.add('dark')")
        expect(earnings).to_contain_text("Manuals")
        assert earnings.evaluate("(el) => el.scrollWidth <= el.clientWidth + 1")
        earnings.get_by_role("button", name="Back to battle").click()
        page.locator(".arena-targets button").last.click()
        expect(page.locator(".el-dialog:visible")).to_contain_text("240 coins")
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        assert calls() == []


if __name__ == "__main__":
    verify()
    print("Homestead battle onboarding verified")
