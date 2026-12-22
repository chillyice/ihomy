"""python test/automation/homestead_voyage_ui.py"""
from pathlib import Path
import re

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
        expect(page.locator(".routes button")).to_have_count(6)
        expect(page.locator(".routes button").nth(1)).to_be_disabled()
        expect(page.locator(".routes button").first).to_contain_text("手记 0/3")
        expect(page.locator(".routes button").first).to_contain_text("物品 0/3")
        button("奖励与委托").click()
        expect(page.locator(".reward-group strong")).to_have_text(["宝箱奖励", "探索奖励", "完成奖励", "额外奖励"])
        expect(page.locator(".reward-tile")).to_have_count(13)
        expect(page.locator(".reward-tile .tile-tag.chance")).to_have_count(3)
        expect(page.locator(".prizes")).to_contain_text("25%")
        expect(page.locator(".prizes")).to_contain_text("35%")
        expect(page.locator(".prizes")).to_contain_text("75%")
        button("玩法说明").click()
        expect(page.locator(".rule-card")).to_have_count(6)
        expect(page.locator(".pay-row")).to_have_count(4)
        expect(page.locator(".rules")).to_contain_text("每格结算舟钱")
        expect(page.locator(".rules")).to_contain_text("点亮的六边形")
        button("手记 ＋").click()
        expect(page.locator(".journal")).to_contain_text("沿着灯影行舟。")
        expect(page.get_by_text("灯下有封信。")).to_have_count(0)
        button("手记 −").click()
        button("松枝").click()
        assert page.evaluate("calls.pop()") == ["supply", "PINE_TWIG"]
        page.evaluate("state.inventory.PINE_TWIG=5;state.voyage.routes[0].finished=1")
        expect(page.locator(".routes button").nth(1)).to_be_disabled()
        page.evaluate("state.voyage.stages=3")
        page.locator(".routes button").nth(1).click()
        page.evaluate("""Object.assign(state.voyage.routes[1], {startLevel:25,endLevel:50,commission:{gather:'STONE',process:'SMITH'}})
            state.skillRows=[{code:'STONE',level:12},{code:'SMITH',level:13}]""")
        expect(page.locator(".opening-warning")).to_contain_text("25")
        page.evaluate("state.skillRows[0].level=25")
        expect(page.locator(".opening-warning")).to_have_count(0)
        expect(button("出航")).to_be_enabled()
        page.locator(".routes button").first.click()
        page.locator("input[type=checkbox]").check()
        expect(button("出航")).to_be_disabled()
        page.evaluate("Object.assign(state.inventory,{P2_FOOD_T1_1:2,P2_DRINK_T1_1:1})")
        expect(button("出航")).to_be_enabled()
        page.get_by_label("备货").select_option("3")
        expect(button("出航")).to_be_disabled()
        expect(page.locator(".detail")).to_contain_text("40%")
        page.evaluate("state.inventory.PINE_TWIG=15")
        button("出航").click()
        assert page.evaluate("calls.pop()") == {"action":"VOY_SAIL", "target":"REEDS:WOOD:ORDER", "quantity":3}
        page.get_by_label("备货").select_option("1")
        page.evaluate("state.voyage.trip=trip;state.voyage.remaining=0")
        cells=page.locator(".hex")
        expect(cells).to_have_count(81)
        def diagonal():
            coords = cells.evaluate_all("els=>els.map(el=>el.getBoundingClientRect().x)")
            assert coords[0] < min(coords[1:]) and coords[80] > max(coords[:-1])
            assert cells.first.bounding_box()["y"] < cells.last.bounding_box()["y"]
        diagonal()
        expect(cells.first).to_have_class(re.compile("origin"))
        expect(cells.last).to_have_class(re.compile("goal"))
        expect(cells.nth(80)).to_be_disabled()
        expect(cells.nth(44)).to_be_disabled()
        expect(cells.nth(44)).to_have_attribute("title",re.compile("迷雾"))
        cells.nth(18).click()
        expect(page.locator(".decide")).to_contain_text("25%")
        button("打开宝箱").click()
        assert page.evaluate("calls.pop()") == {"action":"VOY_CELL","target":"18:OPEN","quantity":1}
        cells.nth(3).click()
        expect(page.locator(".challenge")).to_contain_text("小径原木")
        expect(page.locator(".challenge")).to_contain_text("接力生效")
        button("开工").click()
        assert page.evaluate("calls.pop().target") == "3:WORK"
        page.evaluate("""state.voyage.trip.work={id:3,elapsedMs:0,nextMs:3000,rounds:[],pushCost:2}""")
        expect(page.locator(".odds")).to_contain_text("84.8%")
        expect(page.locator(".work-progress")).to_be_visible()
        expect(button("跳过回放")).to_have_count(0)
        expect(cells.nth(11)).to_be_disabled()
        expect(page.get_by_role("progressbar",name="交付目标")).to_have_attribute("aria-valuenow","0")
        page.evaluate("""state.voyage.trip.work={id:3,elapsedMs:3000,nextMs:6000,pushCost:2,
            rounds:[{atMs:3000,total:0,success:false,drawBp:9020}]}""")
        expect(page.locator(".record")).to_contain_text("失手 +0")
        button("抢工一次").click()
        assert page.evaluate("calls.pop()") == {"action":"VOY_PUSH","target":"3","quantity":1}
        page.evaluate("""state.voyage.trip.work=null
            state.report = {id:3,brief:trip.cells.find(c=>c.id===3).challenge,won:true,xp:18,loot:{SMALL_TIMBER:1},
            rounds:[{atMs:3000,total:0,success:false,drawBp:9020},{atMs:6000,total:6,success:true,drawBp:6000},
            {atMs:9000,total:12,success:true,drawBp:3400}]}""")
        expect(page.get_by_role("progressbar")).to_have_attribute("aria-valuenow","12")
        expect(page.locator(".result")).to_contain_text("拾柴经验 +18")
        page.locator(".rolls button").first.click()
        expect(page.locator(".record")).to_contain_text("90.2% > 84.8%")
        cells.nth(11).click()
        expect(button("开工")).to_be_enabled()
        expect(page.locator(".odds")).to_contain_text("70.4%")
        button("火雷开路").click()
        assert page.evaluate("calls.pop().target") == "11:BOMB"
        cells.nth(10).click()
        expect(page.locator(".foe")).to_contain_text("弱点")
        for label, pane in [("换装", "GEAR"), ("编排战技", "SKILLS")]:
            button(label).click()
            origin = page.evaluate("calls.pop()")
            assert origin["pane"] == pane and origin["origin"]["focus"]["cell"] == 10
            assert origin["origin"]["focus"]["tab"] == "voyage"
        page.evaluate("(focus)=>{state.resume=focus;state.key='back-from-gear'}",origin["origin"]["focus"])
        expect(page.locator(".challenge header")).to_contain_text("灶灰灵")
        page.locator(".move").first.click()
        assert page.evaluate("calls.pop()") == {"action":"VOY_CELL","target":"10:FIGHT","quantity":1}
        page.evaluate("state.voyage.trip.pack.life=8")
        page.locator(".move").first.click()
        expect(button("确认冒险")).to_be_visible()
        assert page.evaluate("calls.length")==0
        page.evaluate("""state.report = {id:10,brief:trip.cells.find(c=>c.id===10).challenge,won:false,loss:13,loot:{},rounds:[],
            wave:{code:'CLEAN_HOUSE',name:'灶灰灵',won:false,hp0:150,hpMax:150,mp0:60,mpMax:60,ehp0:90,ehpMax:90,
            emp0:20,empMax:20,events:[{actor:1,kind:0,value:150,hp:90,mp:20,atMs:3500},{actor:0,kind:7,value:0,hp:0,mp:60,atMs:3500}]}}""")
        expect(page.locator(".bs-arena")).to_be_visible()
        button("跳过回放").click()
        expect(page.locator(".result")).to_contain_text("未通过")
        button("重新整备").click()
        expect(button("迎战")).to_be_visible()
        button("回驿站").click()
        button("疗伤").click()
        assert page.evaluate("calls.pop().target")=="9:REST"
        button("伤药").click()
        assert page.evaluate("calls.pop().action")=="VOY_DRINK"
        button("提前返航").click()
        button("确认返航").click()
        assert page.evaluate("calls.pop().action")=="VOY_LAND"
        page.set_viewport_size({"width": 360, "height": 780})
        page.evaluate("changeLocale('en');document.documentElement.classList.add('dark','ht-mode')")
        cells.nth(11).click()
        expect(page.locator(".challenge")).to_contain_text("CRAFT Lv. 13")
        fits()
        cells.nth(10).click()
        expect(page.locator(".challenge")).to_contain_text("Hearth ash sprite")
        fits()
        diagonal()
        page.evaluate("""Object.assign(state.voyage, {trip:null,last:{route:'REEDS',finished:true,explored:80,found:3,tickets:6,loot:{MINT:1}}})
            state.voyage.pages[0].unlocked=true""")
        expect(page.locator(".summary")).to_contain_text("Arrived")
        page.locator(".tools button").nth(1).click()
        expect(page.locator(".journal")).to_contain_text("A letter was tucked inside.")
        fits()
        print("PASS routes, fog, skill odds, cycle progress, recovery, production, bombs, gear return, combat replay, retry, inn, potions, landing, journal and English")
        page.evaluate("""changeLocale('zh-CN'); document.documentElement.classList.remove('dark', 'ht-mode')
            Object.assign(state, { guide: true, textMode: false, inventory: {} })""")
        trail = page.locator(".trail")
        go = trail.locator(".is-main")
        expect(trail).to_contain_text("建设乌篷船坞")
        trail.locator(".toggle").click()
        expect(trail.locator("li")).to_have_count(12)
        fits()
        page.evaluate("river.quay.places[0].stages[0].cost = {SMALL_TIMBER:72,PINE_TWIG:24}")
        expect(trail.locator(".source")).to_have_count(2)
        expect(trail).to_contain_text("缺小径原木 ×72")
        expect(trail).to_contain_text("缺松枝 ×24")
        trail.locator(".source").last.click()
        supply = ["PINE_TWIG", {"tab": "quay", "skill": "WOOD", "step": 1}]
        assert page.evaluate("calls.pop()") == supply
        sites = page.locator(".site")
        wood, stoneworks = sites.nth(0), sites.nth(1)
        expect(sites).to_have_count(6)
        expect(stoneworks).to_contain_text("走完「芦湾拾灯」")
        expect(page.locator(".locked .bill")).to_have_count(0)
        expect(wood.locator(".is-main")).to_be_disabled()
        wood.locator(".bill").last.click()
        assert page.evaluate("calls.pop()") == supply
        page.set_viewport_size({"width": 1220, "height": 900})
        page.emulate_media(reduced_motion="reduce")
        for i in range(6):
            art = sites.nth(i).locator(".painting")
            entry = sites.nth(i).locator(".entry")
            assert (art.bounding_box()["x"] < entry.bounding_box()["x"]) == (i % 2 == 0)
        stoneworks.locator(".painting").hover()
        expect(stoneworks.locator(".painting img")).to_have_css("filter", re.compile(r"brightness\(1[.]"))
        def brightness():
            return page.locator(".painting img").evaluate_all(
                "imgs => imgs.map(img=>parseFloat(getComputedStyle(img).filter.split('(')[1]))")
        values = brightness()
        assert values[1] > 1 and all(v < 0.8 for i, v in enumerate(values) if i != 1), values
        page.mouse.move(0, 0)
        wood.locator(".painting").focus()
        assert brightness()[0] > 1
        page.evaluate("state.inventory = {SMALL_TIMBER:72, PINE_TWIG:24}")
        go.click()
        expect(wood).to_be_focused()
        expect(trail.locator("li")).to_have_count(0)
        wood.locator(".is-main").click()
        assert page.evaluate("calls.pop()") == {"day": 1, "version": 1, "action": "QUAY_RESTORE", "target": "WOOD", "quantity": 1}
        expect(wood).to_contain_text("建设成功")
        expect(wood.locator(".stages button").nth(1)).to_be_disabled()
        expect(wood.locator("img")).to_have_attribute("src", re.compile(r"WOOD-1[.]webp"))
        wood.locator(".is-main").click()
        expect(button("出航")).to_be_enabled()
        expect(page.locator(".routes button").nth(1)).to_be_disabled()
        page.locator(".tabs button").nth(2).click()
        expect(page.locator(".tabs button").nth(2)).to_contain_text("商行")
        expect(page.locator(".shop nav")).to_contain_text("升级")
        expect(page.locator(".shop nav")).not_to_contain_text("永久本领")
        button("强身").click()
        assert page.evaluate("calls.pop()") == {"day":1, "version":1, "action":"FERRY_TRAIN", "target":"HEALTH", "quantity":1}
        expect(button("强身")).to_be_disabled()
        expect(page.locator(".shop")).to_contain_text("持有 0 枚渡贝")
        button("补给与素材").click()
        expect(button("2 渡贝兑换")).to_be_disabled()
        page.evaluate("river.voyageShop.shells=2;river.voyageShop.trades[0].remaining=1")
        button("2 渡贝兑换").click()
        assert page.evaluate("calls.pop()") == {"day":1, "version":1, "action":"FERRY_EXCHANGE", "target":"TONICS", "quantity":1}
        expect(button("2 渡贝兑换")).to_be_disabled()
        button("去行舟").click()
        print("PASS load costs, opposite corners on desktop/mobile, permanent ranks, balance and provision limits")
        page.evaluate("river.voyage.routes[0].finished=1;river.voyage.stages=3")
        page.locator(".routes button").nth(1).click()
        page.get_by_label("同行者").select_option("WOOD")
        page.locator(".tabs button").first.click()
        expect(page.locator(".street")).to_be_visible()
        page.evaluate("state.inventory.PINE_TWIG=0")
        page.locator(".tabs button").nth(1).click()
        page.locator(".voyage .shortage").click()
        assert page.evaluate("calls.pop()[0]") == "PINE_TWIG"
        page.evaluate("state.focus=state.remembered;state.key=2")
        expect(page.locator(".routes button").nth(1)).to_have_attribute("aria-pressed", "true")
        expect(page.get_by_label("同行者")).to_have_value("WOOD")
        page.evaluate("river.voyage.trip = trip; river.voyage.remaining = 0")
        page.locator(".tabs button").first.click()
        expect(trail).to_contain_text("已探 3/80 格")
        go.click()
        expect(cells).to_have_count(81)
        page.evaluate("river.voyage.stop=true; river.water.best=-1")
        page.locator(".stops summary").click()
        expect(page.locator(".water")).to_be_visible()
        for cell in (5, 10, 11, 6, 7, 8, 9):
            page.locator(".water .grid button").nth(cell).click()
        page.locator(".water .is-main").click()
        assert page.evaluate("calls.pop()") == {"day": 1, "version": 1, "action": "WATER_SOLVE", "target": "AFKLGHIJ", "quantity": 1}
        page.evaluate("river.water.best = 2; river.tickets = 7; river.voyage.trip=null;river.voyage.stop=false")
        page.locator(".tabs button").first.click()
        expect(trail).to_contain_text("风满篷")
        go.click()
        expect(page.locator(".shop nav button[aria-pressed=true]")).to_contain_text("印记")
        expect(page.locator(".stamps article")).to_be_focused()
        button("收藏并启用 · 潮签 6").click()
        assert page.evaluate("calls.pop()") == {"day": 1, "version": 1, "action": "FERRY_STAMP", "target": "WOOD", "quantity": 1}
        page.locator(".tabs button").first.click()
        page.evaluate("""river.water.best = 3; river.tickets = 0; river.quay.places[0].level = 3
            river.wharves[0].limit = 8; river.quay.total = 3; state.inventory.MINT = 20""")
        go.click()
        expect(page.locator(".freight")).to_be_visible()
        page.evaluate("""changeLocale('en'); document.documentElement.classList.add('dark', 'ht-mode')
            state.textMode = true; river.collected = ['WOOD']; river.voyage.remaining = 1; river.voyage.stages = 3""")
        go.click()
        expect(page.locator(".routes button").nth(1)).to_have_attribute("aria-pressed", "true")
        page.locator(".tabs button").first.click()
        trail.locator(".toggle").click()
        expect(trail).to_contain_text("River trail")
        fits()
        assert page.evaluate("calls.length") == 0
        page.locator(".tabs button").first.click()
        expect(page.locator(".painting")).to_have_count(0)
        fits()
        page.evaluate("state.textMode=false")
        page.set_viewport_size({"width": 320, "height": 640})
        bank = page.locator(".banks")
        status = page.locator(".quay-progress")
        expect(bank).to_have_count(1)
        page.evaluate("""river.quay.places.forEach((s,i)=>s.level=i===5?0:i===0?4:1)
            river.quay.total=8
            state.inventory.PINE_TWIG=12""")
        expect(bank).to_have_attribute("src", re.compile(r"bank-0[.]webp"))
        expect(status).to_contain_text("5/6")
        sites.last.locator(".sign").click()
        sites.last.locator(".is-main").click()
        assert page.evaluate("calls.pop().target") == "FARM"
        expect(sites.last.get_by_role("status")).to_contain_text("Wooden walks")
        expect(bank).to_have_attribute("src", re.compile(r"bank-1[.]webp"))
        frames = set()
        for level in range(5):
            page.evaluate("""n => {river.quay.places.forEach(s=>s.level=n); river.quay.total=n*6
                river.wharves.forEach(w=>w.limit=n>=3?8:0)}""", level)
            urls = page.locator(".painting img").evaluate_all("""async imgs=>Promise.all(imgs.map(async img=>{
                img.loading='eager'
                await img.decode()
                return img.src
            }))""")
            assert all(f"-{level}.webp" in url for url in urls)
            expect(bank).to_have_attribute("src", re.compile(f"bank-{level}[.]webp"))
            bank.evaluate("img => img.decode()")
            frames.update(urls)
            fits()
        assert len(frames) == 30
        stoneworks.locator(".sign").click()
        stoneworks.locator(".stages button").first.click()
        expect(stoneworks.locator(".painting img")).to_have_attribute("src", re.compile(r"STONE-4[.]webp"))
        page.evaluate("state.focus=state.remembered;state.key=4")
        expect(stoneworks).to_be_focused()
        expect(stoneworks.locator(".stages button").first).to_have_attribute("aria-pressed", "true")
        print("PASS alternating street, focus, construction, five riverbanks, 30 art frames, mobile, text mode and stage recall")
        print("PASS river guide milestones, source lookup, repair, resume, lights, seal, freight and direct route without purchases")

        # Mount RiverPane so its real timer, reload path and settlement run through the request callbacks.
        page.evaluate("""changeLocale('zh-CN'); calls.length=0; river.voyage.trip=trip
            state.focus={tab:'voyage'};state.key='timed-work'""")
        cells.nth(3).click()
        button("开工").click()
        expect(page.locator(".work-progress")).to_be_visible()
        expect(page.locator(".quota")).to_contain_text("0 / 12")
        expect(page.locator(".result")).to_have_count(0)
        expect(page.locator(".quota")).to_contain_text("6 / 12",timeout=8000)
        expect(page.locator(".rolls button")).to_have_count(1)
        assert page.evaluate("calls.map(row=>row.target)") == ["3:WORK"]
        page.evaluate("state.key='resume-timed-work'")
        expect(page.locator(".result")).to_contain_text("水路已通",timeout=8000)
        expect(page.locator(".rolls button")).to_have_count(2)
        assert page.evaluate("calls.map(row=>row.target)") == ["3:WORK","3:SETTLE"]
        print("PASS timed work, intermediate GET, reload and settlement exactly once")


if __name__ == "__main__":
    verify()
