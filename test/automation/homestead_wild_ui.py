"""python test/automation/homestead_wild_ui.py [--screenshots <directory>]"""
from argparse import ArgumentParser
from pathlib import Path

from playwright.sync_api import expect

from homestead_ui import mounted_fixture


def verify(screenshots=None):
    source = (Path(__file__).parent / "fixtures/homestead_wild_ui.js").read_text(encoding="utf-8")
    with mounted_fixture(source) as page:
        panel = page.locator(".wild")
        start = page.locator(".enter")

        def click(name):
            page.get_by_role("button", name=name).click(timeout=5000)

        def last():
            return page.evaluate("demo.events.at(-1)")

        def tab(index):
            page.locator(".tabs button").nth(index).click(timeout=5000)

        def check(name):
            assert panel.evaluate("el=>el.scrollWidth <= el.clientWidth+1"), name
            assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth"), name
            if screenshots:
                screenshots.mkdir(exist_ok=True, parents=True)
                panel.evaluate("""s=>Promise.all([...s.querySelectorAll('[style]')].filter(e=>e.style.backgroundImage).map(el=>{
                  const img=new Image()
                  img.src=el.style.backgroundImage.slice(5,-2)
                  return img.decode()
                }))""")
                panel.screenshot(path=screenshots / (name + ".png"))

        page.set_viewport_size({"width": 840, "height": 1250})
        expect(start).to_be_enabled(timeout=120_000)
        page.add_style_tag(content="#app {display:block;width:100%;padding:10px;height:auto}.hs-shell{display:block;height:auto;overflow:auto}")
        check("wild-start")
        trek = panel.locator(".trek")
        toggle = trek.locator(".row button")
        legs = trek.locator(".routes-two button")
        expect(toggle).to_be_disabled()
        expect(toggle).to_contain_text("先走通本地")
        expect(legs).to_have_count(0)
        expect(panel.locator(".predictions")).to_contain_text("精英 · 搭配 3/4")
        expect(panel.locator(".predictions")).to_contain_text("首领 · 搭配 2/4")
        click("瓷火窑")
        expect(start).to_be_disabled()
        expect(panel).to_contain_text("还缺 140 铜板")
        click("风铃竹海")
        page.evaluate("demo.resting=true")
        expect(start).to_be_disabled()
        page.evaluate("demo.resting=false")
        click("背笋獾")
        click("千叶鹿君")
        expect(panel.locator(".loot")).to_contain_text("鹿角 ×2")
        expect(panel.locator(".drop-list")).to_contain_text("疗伤秘籍")
        expect(panel.locator(".drop-list")).to_contain_text("2%")
        click("疗伤秘籍")
        assert last() == ["Chain", "BOOK_COMMON_HEAL"]
        click("山间小径")
        assert last() == ["Explore", "HILL_PATH"]
        click("调整搭配")
        click("磐阵回锋")
        expect(panel).to_contain_text("未计入此流派")
        click("追风连击")
        click("竹海装备")
        assert last()[0] == "Gear"
        click("远程招式")
        assert last()[0] == "Skills"
        click("垂钓")
        assert last() == ["Trail", "FISHING"]
        click("野莓饮")
        assert last() == ["Supply", "P2_DRINK_T1_1"]
        click("备好 3 份")
        assert last() == {"action":"COOK","target":"GALE","style":"GALE","meal":False,"sequence":7,"branch":"B","version":3}
        expect(page.get_by_role("button",name="备好")).to_be_disabled()
        page.get_by_role("checkbox").check()
        expect(panel.locator(".predictions")).to_contain_text("首战 · 搭配 4/4")
        check("wild-style")
        click("返回路线")
        start.click()
        assert last() == {"action":"FIGHT","target":"0","style":"GALE","meal":True,"sequence":7,"branch":"B","version":4}
        expect(panel).to_contain_text("孩子第一次听见自己的风铃")
        expect(toggle).to_be_enabled()
        expect(toggle).to_contain_text("前往第 1 站")
        click("重看战报")
        assert last()==["Report", {"id":5}]
        click("查看炼成")
        page.locator(".bestiary button").first.click()
        click("铃纹护腕")
        assert last()==["Blueprint","BP_WILD_GEAR_0"]
        click("木作")
        assert last()==["Work","CRAFT"]
        page.get_by_role("button",name="炼成 ×1",exact=True).click()
        assert last()=={"action":"REFINE","target":"0","style":"GALE","meal":True,"sequence":8,"branch":"B","version":5}, last()
        check("wild-refine")
        page.evaluate("demo.stale=true")
        tab(0)
        start.click()
        expect(panel).to_contain_text("奇境进度有变")
        page.evaluate("demo.fail=true")
        start.click()
        expect(start).to_be_disabled()
        click("刷新")
        expect(start).to_be_enabled()
        page.evaluate("demo.wild.supply.bossOnly=true;demo.wild.version++")
        expect(panel.locator(".predictions")).to_contain_text("首战 · 搭配 3/4")
        expect(panel.locator(".predictions")).to_contain_text("首领 · 搭配 4/4")
        # A local clear unlocks just this region. Cooking spent our final meal, so the safe path is blocked.
        page.evaluate("demo.stale=false;demo.fail=false;demo.focus={key:'trek',initialMap:0}")
        page.set_viewport_size({"width": 320, "height": 1250})
        toggle.click()
        expect(trek.locator("li")).to_have_count(5)
        expect(trek.locator("li[aria-current=step]")).to_contain_text("探路")
        expect(legs.first).to_contain_text("稳路 · 盗铃貂")
        expect(legs.first).to_contain_text("110%")
        expect(start).to_be_disabled()
        expect(panel.locator(".depart")).to_contain_text("本段补给不足")
        trek.locator("button:not([aria-pressed])").filter(has_text="葱花饼").click(timeout=5000)
        assert last() == ["Supply", "P2_FOOD_T1_1"]
        legs.last.click()
        expect(legs.last).to_contain_text("险路 · 背笋獾")
        expect(legs.last).to_contain_text("145%")
        expect(panel.locator(".intel")).to_contain_text("背笋獾")
        expect(panel.locator(".loot")).to_contain_text("笋壳 ×2")
        expect(panel.locator(".predictions")).to_contain_text("本站")
        expect(start).to_contain_text("第 1 站")
        page.evaluate("demo.coins=1")
        expect(start).to_be_disabled()
        expect(panel.locator(".depart")).to_contain_text("还缺 1 铜板")
        page.evaluate("demo.coins=2")
        expect(start).to_be_enabled()
        check("wild-trek-ready")
        state = page.evaluate("[demo.wild.version, demo.seq, demo.inventory.P2_DRINK_T1_1]")
        start.click()
        assert last() == {"action":"TREK","target":"0","style":"GALE","meal":False,"sequence":state[1],"branch":"B","version":state[0]}
        expect(trek.locator("li[aria-current=step]")).to_contain_text("扎营")
        expect(trek).to_contain_text("险路 1 次 · 满 3 次通关")
        expect(legs.first).to_contain_text("引火炊具包")
        expect(legs.last).to_contain_text("营地护石包")
        assert page.evaluate("[demo.coins, demo.inventory.P2_DRINK_T1_1, demo.seq]") == [0, state[2]-1, state[1]+1]
        expect(start).to_be_disabled()
        expect(start).to_contain_text("第 2 站")
        click("重看战报")
        assert last() == ["Report", {"id": 6, "region": "WILD_0_B_TREK"}]
        check("wild-trek-step")
        toggle.click()
        expect(legs).to_have_count(0)
        click("瓷火窑")
        expect(toggle).to_be_disabled()
        click("风铃竹海")
        expect(trek.locator("li[aria-current=step]")).to_contain_text("扎营")
        page.evaluate("demo.focus={key:'menu',initialStyle:'TIDE'}")
        expect(panel.locator(".lineup h3")).to_have_text("听潮回春")
        expect(panel.locator(".tabs button").nth(1)).to_have_attribute("aria-pressed", "true")
        page.evaluate("demo.focus={key:'target',initialMap:1,initialEnemy:13,initialStyle:'MISSING'}")
        expect(panel.locator(".intel")).to_contain_text("衔星鸦")
        page.set_viewport_size({"width":340,"height":1350})
        check("wild-mobile")
        page.evaluate("document.documentElement.classList.add('dark'); english()")
        page.evaluate("Promise.all(document.getAnimations().filter(a=>a instanceof CSSTransition).map(a=>a.finished.catch(()=>{})))")
        for i in [0,2,1]:
            tab(i)
            check("wild-dark-"+str(i))
        page.evaluate("demo.textMode=true")
        tab(0)
        expect(panel.locator(".sprite")).to_have_count(0)
        check("wild-text")
        print("PASS five-stop trek, realm paths, loot, meals, match forecast, gates, report, stale state, retry, narrow layouts and text mode")


if __name__ == "__main__":
    parser = ArgumentParser()
    parser.add_argument("--screenshots", type=Path)
    verify(parser.parse_args().screenshots)
