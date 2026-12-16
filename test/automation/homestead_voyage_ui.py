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
        assert page.evaluate("calls.pop()") == ["chain", "PINE_TWIG"]
        page.evaluate("state.inventory.PINE_TWIG = 5")
        button("回声窑峡").click()
        expect(button("出航")).to_be_disabled()
        expect(page.get_by_text("再修缮河街 3 段即可通航")).to_be_visible()
        button("芦湾拾灯").click()
        page.get_by_label("同行者").select_option("WOOD")
        expect(page.get_by_text("多装两件货。")).to_be_visible()
        button("出航").click()
        assert page.evaluate("calls.pop()") == {"action": "VOY_SAIL", "target": "REEDS:WOOD", "quantity": 1}
        # 一次完整航行后才可接单，勾选时保留原路费并增加食物和饮品。
        page.set_viewport_size({"width": 320, "height": 640})
        order = page.get_by_role("checkbox", name="承运委托")
        expect(order).to_have_count(0)
        expect(page.get_by_text("完整到岸一次", exact=False)).to_be_visible()
        page.evaluate("state.voyage.routes[0].finished=1")
        order.check()
        expect(page.get_by_text("到岸交 6 件船货换 4 枚潮签", exact=False)).to_be_visible()
        expect(button("松枝")).to_contain_text("库存 5 / 需 5")
        expect(button("豆面饼")).to_contain_text("库存 0 / 需 2")
        expect(button("野莓饮")).to_contain_text("库存 0 / 需 1")
        expect(button("接单出航")).to_be_disabled()
        button("豆面饼").click()
        assert page.evaluate("calls.pop()") == ["chain", "P2_FOOD_T1_1"]
        order.uncheck()
        expect(button("豆面饼")).to_have_count(0)
        expect(button("出航")).to_be_enabled()
        page.evaluate("Object.assign(state.inventory,{P2_FOOD_T1_1:2, P2_DRINK_T1_1:1})")
        order.check()
        button("回声窑峡").click()
        button("芦湾拾灯").click()
        expect(order).not_to_be_checked()
        order.check()
        fits()
        button("接单出航").click()
        assert page.evaluate("calls.pop()") == {"action":"VOY_SAIL", "target":"REEDS:WOOD:ORDER", "quantity":1}
        page.evaluate("""state.voyage.routes[0].order.active=true
            state.voyage.trip={...trip,step:2,steps:5,capacity:9}""")
        expect(page.get_by_text("承运 2 / 6 件", exact=False)).to_be_visible()
        expect(page.get_by_text("还须相助一次", exact=False)).to_be_visible()
        page.evaluate("state.voyage.routes[0].order.provisioned=true")
        expect(page.get_by_text("已相助", exact=False)).to_be_visible()
        page.evaluate("""state.voyage.trip=null;state.voyage.last={...trip,finished:false}""")
        expect(page.get_by_text("未达成委托", exact=False)).to_be_visible()
        page.evaluate("""state.voyage.last.finished=true;state.voyage.routes[0].order.delivered=true""")
        expect(page.get_by_text("承运交付 6 件，获得 4 枚潮签。")).to_be_visible()
        page.evaluate("""state.voyage.last=null;state.voyage.routes[0].finished=0
            Object.assign(state.voyage.routes[0].order,{active:false,delivered:false,provisioned:false})""")
        print("PASS contract unlock, launch supplies, route changes, active quota, aid and both settlement results")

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

        page.evaluate("""changeLocale('zh-CN'); document.documentElement.classList.remove('dark', 'ht-mode')
            Object.assign(state, { guide: true, textMode: false, inventory: {} })""")
        trail = page.locator(".trail")
        go = trail.locator(".is-main")
        expect(trail).to_contain_text("修缮乌篷船坞")
        trail.locator(".toggle").click()
        expect(trail.locator("li")).to_have_count(10)
        fits()
        page.evaluate("river.quay.places[0].stages[0].cost = {SMALL_TIMBER:12,PINE_TWIG:4}")
        expect(trail.locator(".source")).to_have_count(2)
        expect(trail).to_contain_text("缺小径原木 ×12")
        expect(trail).to_contain_text("缺松枝 ×4")
        trail.locator(".source").last.click()
        assert page.evaluate("calls.pop()") == "PINE_TWIG"
        page.locator(".street button").last.click()
        page.locator(".stages button").last.click()
        page.locator(".site .bill").click()
        assert page.evaluate("calls.pop()") == "PINE_TWIG"
        page.evaluate("state.focus=state.remembered;state.key=1")
        expect(page.locator(".street button").last).to_have_attribute("aria-pressed", "true")
        expect(page.locator(".stages button").last).to_have_attribute("aria-pressed", "true")
        go.click()
        expect(page.locator(".street button").first).to_have_attribute("aria-pressed", "true")
        expect(trail.locator("li")).to_have_count(0)
        page.evaluate("""state.inventory.PINE_TWIG = 5; river.quay.total = 1; river.quay.places[0].level = 1
            river.voyage.stages = 1""")
        go.click()
        expect(button("出航")).to_be_enabled()
        button("回声窑峡").click()
        page.get_by_label("同行者").select_option("WOOD")
        button("去修河街").click()
        expect(page.locator(".street")).to_be_visible()
        page.evaluate("state.inventory.PINE_TWIG=0")
        page.locator(".tabs button").nth(1).click()
        page.locator(".voyage .shortage").click()
        assert page.evaluate("calls.pop()") == "PINE_TWIG"
        page.evaluate("state.focus=state.remembered;state.key=2")
        expect(button("回声窑峡")).to_have_attribute("aria-pressed", "true")
        expect(page.get_by_label("同行者")).to_have_value("WOOD")
        page.evaluate("river.voyage.trip = trip; river.voyage.remaining = 0")
        page.locator(".tabs button").first.click()
        expect(trail).to_contain_text("第 3/3 段")
        go.click()
        expect(button("驶向终点")).to_be_visible()
        page.locator(".choices .manifest button").click()
        assert page.evaluate("calls.pop()") == "PINE_TWIG"
        page.locator(".tabs button").first.click()
        page.evaluate("state.focus=state.remembered;state.key=3")
        expect(button("驶向终点")).to_be_visible()
        page.evaluate("river.voyage.trip = null; river.voyage.routes[0].finished = 1")
        expect(trail).to_contain_text("点亮 2 盏花灯")
        expect(trail).to_contain_text("7 枚潮签")
        go.click()
        expect(page.locator(".water")).to_be_visible()
        for cell in (5, 10, 11, 6, 7, 8, 9):
            page.locator(".water .grid button").nth(cell).click()
        page.locator(".water .is-main").click()
        assert page.evaluate("calls.pop()") == {"day": 1, "version": 1, "action": "WATER_SOLVE", "target": "AFKLGHIJ", "quantity": 1}
        page.evaluate("river.water.best = 2; river.tickets = 7")
        expect(trail).to_contain_text("风满篷")
        go.click()
        expect(page.locator(".stamps article")).to_be_focused()
        page.evaluate("""river.water.best = 3; river.tickets = 0; river.quay.places[0].level = 3
            river.wharves[0].limit = 8; river.quay.total = 3; state.inventory.MINT = 20""")
        go.click()
        expect(page.locator(".freight")).to_be_visible()
        page.evaluate("""changeLocale('en'); document.documentElement.classList.add('dark', 'ht-mode')
            state.textMode = true; river.collected = ['WOOD']; river.voyage.remaining = 1; river.voyage.stages = 3""")
        go.click()
        expect(page.locator(".routes button").nth(1)).to_have_attribute("aria-pressed", "true")
        trail.locator(".toggle").click()
        expect(trail).to_contain_text("River trail")
        fits()
        assert page.evaluate("calls.length") == 0
        print("PASS river guide milestones, source lookup, repair, resume, lights, seal, freight and direct route without purchases")


if __name__ == "__main__":
    verify()
