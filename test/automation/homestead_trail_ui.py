"""python test/automation/homestead_trail_ui.py [--screenshots <directory>]"""
from argparse import ArgumentParser
from pathlib import Path

from playwright.sync_api import expect

from homestead_ui import mounted_fixture


def verify(screenshots=None):
    source = (Path(__file__).parent / "fixtures/homestead_trail_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(source) as page:
        panel = page.locator(".trail")
        submit = page.locator(".submit")

        def click(name):
            page.get_by_role("button", name=name).click(timeout=5000)

        def last():
            return page.evaluate("demo.events.at(-1)")

        def check(name):
            assert panel.evaluate("el=>el.scrollWidth <= el.clientWidth+1"), name
            assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth"), name
            if screenshots:
                screenshots.mkdir(exist_ok=True, parents=True)
                panel.screenshot(path=screenshots / (name + ".png"))

        page.set_viewport_size({"width": 840, "height": 1000})
        expect(submit).to_be_enabled(timeout=120_000)
        page.add_style_tag(content="#app {display:block;width:100%;padding:10px;height:auto}.hs-shell{display:block;height:auto;overflow:auto}")
        page.locator(".cover img").evaluate("img=>img.decode()")
        check("trail-book")
        page.set_viewport_size({"width": 390, "height": 850})
        guide = page.locator(".next-step button")
        page.evaluate("""const first=demo.view.lines[0].stages[0]
              first.workHave=0; first.battleHave=0; demo.inventory.SMALL_TIMBER=0; demo.view.version++""")
        expect(guide).to_contain_text("再完成 6 次拾柴")
        check("trail-start")
        guide.click()
        assert last() == ["work", "WOOD"]
        page.evaluate("demo.view.lines[0].stages[0].workHave=6;demo.view.version++")
        expect(guide).to_contain_text("还差 3 点战功")
        guide.click()
        assert last() == ["hunt", "HUNT_RABBIT"]
        page.evaluate("demo.view.lines[0].stages[0].battleHave=3;demo.view.version++")
        expect(guide).to_contain_text("还缺小径原木 ×4")
        guide.click()
        assert last() == ["chain", "SMALL_TIMBER"]
        page.evaluate("demo.inventory.SMALL_TIMBER=4;demo.view.version=1")
        expect(guide).to_contain_text("核对交料")
        guide.click()
        expect(submit).to_be_focused()
        assert last() == ["chain", "SMALL_TIMBER"]
        page.evaluate("demo.focus={key:'fresh'}")
        expect(submit).to_be_enabled()
        page.set_viewport_size({"width": 840, "height": 1000})
        click("营地工事")
        sites = panel.locator(".camp article")
        expect(sites).to_have_count(4)
        expect(sites.first.locator(".build")).to_be_disabled()
        click("交易")
        assert last() == ["work", "TRADE"]
        sites.first.get_by_role("button", name="小径原木").click()
        assert last() == ["chain", "SMALL_TIMBER"]
        sites.nth(2).get_by_role("button", name="小径原木").click()
        assert page.evaluate("demo.remembered.skill") == "STARGAZING"
        page.evaluate("""const f=demo.remembered;demo.focus={key:'site',initialSkill:f.skill,initialTab:f.tab}""")
        expect(sites.first).to_contain_text("观星台")
        page.evaluate("demo.focus={key:'first',initialTab:'camp'}")
        expect(sites.first).to_contain_text("驿路货架")
        click("还缺 1 张")
        click("劳作 · 拾柴")
        assert last() == ["work", "WOOD"]
        click("战功 · 草窠野兔")
        assert last() == ["hunt", "HUNT_RABBIT"]
        click("小径原木")
        assert last() == ["chain", "SMALL_TIMBER"]
        click("引火炊具包")
        assert last() == ["inspect", "P2_WOOD_T1_FIELD_ITEM"]
        click("第 3 章")
        expect(submit).to_be_disabled()
        expect(panel.locator(".unlock-note")).to_contain_text("交付第 2 章")
        expect(panel.locator(".targets button:disabled")).to_have_count(2)
        expect(panel.locator(".next-step b")).to_contain_text("预览")
        click("逐风双环")
        assert last() == ["blueprint", "BP_TRAIL_WOOD_PAIR"]
        expect(guide).to_contain_text("接着读第 1 章")
        guide.click()
        page.evaluate("demo.inventory.SMALL_TIMBER=3")
        expect(submit).to_be_disabled()
        page.evaluate("demo.inventory.SMALL_TIMBER=4")
        submit.click()
        assert last() == {"action": "TRAIL_CLAIM", "target": "WOOD", "quantity": 1, "version": 1}
        expect(panel).to_contain_text("邮差把腕箍")
        expect(panel).to_contain_text("已交付，收到回礼")
        click("已得图样")
        assert last() == ["blueprint", "BP_TRAIL_WOOD_A"]
        click("读下一章")
        expect(submit).to_be_disabled()
        expect(panel.locator(".unlock-note")).to_have_count(0)
        expect(panel.locator(".targets button:enabled")).to_have_count(2)
        expect(guide).to_contain_text("再完成 12 次")
        click("二阶引火炊具包")
        assert last() == ["chain", "P2_WOOD_T2_FIELD_ITEM"]

        click("战前备物")
        expect(panel.locator(".tactic")).to_contain_text("第一次落空的普通攻击改为命中")
        expect(page.get_by_role("button", name="每波携带")).to_be_disabled()
        click("去穿戴")
        assert last()[0] == "gear"
        page.locator("select").select_option("9")
        page.locator("input").fill("1.5")
        expect(submit).to_be_disabled()
        click("最多")
        expect(submit).to_contain_text("108")
        submit.click()
        assert last() == {"action": "TRAIL_PACK", "target": "WOOD_9", "quantity": 3, "version": 2}
        click("战后研习")
        expect(panel.locator(".study-prepare")).to_contain_text("先携带")
        panel.locator(".study-prepare").click()
        click("仅首领波")
        assert last() == {"action": "TRAIL_EQUIP", "target": "WOOD", "quantity": 2, "version": 3}
        expect(page.locator(".status")).to_contain_text("仅首领波")
        check("trail-pack")
        click("战后研习")
        expect(panel.locator(".study-prepare")).to_contain_text("仅首领波生效")
        panel.locator(".study-prepare").click()
        click("每波携带")
        expect(page.locator(".status")).to_contain_text("每波携带")
        click("战后研习")
        click("寻找草窠野兔")
        assert last() == ["hunt", "HUNT_RABBIT"]
        page.locator(".tabs button").nth(1).click()
        click("卸下")
        assert last()["target"] == "NONE"
        click("战后研习")
        expect(panel).to_contain_text("命中 +0% → +1.5%")
        expect(submit).to_be_disabled()
        page.evaluate("demo.view.kits[0].wins=6;demo.view.version++")
        expect(submit).to_be_enabled()
        check("trail-study")
        submit.click()
        assert last() == {"action": "TRAIL_STUDY", "target": "WOOD", "quantity": 3, "version": 7}
        click("挖矿")
        expect(panel).to_contain_text("研习圆满")
        expect(submit).to_have_count(0)
        click("战前备物")
        expect(panel).to_contain_text("已共鸣")
        expect(submit).to_be_disabled()
        click("拾柴")
        page.evaluate("demo.stale=true")
        submit.click()
        expect(panel).to_contain_text("营地进度已更新")
        page.evaluate("demo.fail=true")
        submit.click()
        expect(submit).to_be_disabled()
        click("重新加载")
        expect(submit).to_be_enabled()
        page.evaluate("demo.fail=false;demo.stale=false;demo.inventory.SMALL_TIMBER=1")
        click("营地工事")
        expect(sites.first.locator(".build")).to_be_disabled()
        page.evaluate("demo.inventory.SMALL_TIMBER=2")
        sites.first.locator(".build").click()
        assert last() == {"action": "TRAIL_BUILD", "target": "TRADE", "quantity": 1, "version": 9}
        expect(sites.first.locator(".build")).to_have_count(0)
        expect(sites.first).to_contain_text("已建成")
        expect(sites.nth(1).locator(".build")).to_be_disabled()
        check("trail-camp")
        page.evaluate("demo.view.facilities.forEach(s=>s.built=true);demo.view.version++")
        expect(sites.last).to_contain_text("已建成")
        sites.first.get_by_role("button", name="战前备物").click()
        expect(submit).to_contain_text("调制 6 份")
        expect(panel).to_contain_text("已计入驿路货架加成")
        expect(panel).to_contain_text("已计入映彩匣加成")
        expect(panel).to_contain_text("每胜五波返还一份")

        page.set_viewport_size({"width": 340, "height": 1100})
        page.locator(".tabs button").first.click()
        expect(panel).to_contain_text("额外得 1 点战功")
        check("trail-phone")
        page.evaluate("document.documentElement.classList.add('dark'); english()")
        page.evaluate("Promise.all(document.getAnimations().filter(a=>a instanceof CSSTransition).map(a=>a.finished.catch(()=>{})))")
        for index in range(4):
            page.locator(".tabs button").nth(index).click()
            check("trail-dark-" + str(index))
        page.evaluate("demo.textMode=true")
        page.locator(".tabs button").first.click()
        expect(page.locator(".cover img")).to_have_count(0)
        check("trail-text")
        page.locator(".tabs button").nth(1).click()
        page.locator(".lines button").last.click()
        page.locator("select").select_option("7")
        page.evaluate("""const f=demo.remembered;demo.focus={key:'pack',initialSkill:f.skill,initialTab:f.tab,initialTier:f.step}""")
        expect(page.locator("select")).to_have_value("7")
        expect(page.locator(".lines button[aria-pressed=true]")).to_contain_text("Farming")
        page.evaluate("demo.focus={key:'book',initialSkill:'WOOD',initialChapter:3}")
        expect(page.locator(".chapters button[aria-pressed=true]")).to_contain_text("Chapter 3")
        expect(panel.locator(".unlock-note")).to_contain_text("chapter 2")
        expect(panel.locator(".targets button:disabled")).to_have_count(2)
        check("trail-preview")
        page.evaluate("delete demo.view.facilities;demo.focus={key:'legacy',initialTab:'camp'}")
        expect(page.locator(".tabs button[aria-pressed=true]")).to_contain_text("Trail journal")
        expect(panel.locator(".camp")).to_have_count(0)
        print("PASS trail journal, blueprints, kit batches and modes, study, facilities, sync, retry, narrow layouts and text mode")


if __name__ == "__main__":
    parser = ArgumentParser()
    parser.add_argument("--screenshots", type=Path)
    verify(parser.parse_args().screenshots)
