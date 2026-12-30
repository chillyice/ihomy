"""Desktop and touch regression for the real Vue item view with an offline test transport.

No Home Assistant credentials, public network, or database are required. Results from
this runner cover browser behavior only. Run hardware and API checks separately.
"""
from argparse import ArgumentParser
import base64
import re
import json
from pathlib import Path
from tempfile import TemporaryDirectory

from playwright.sync_api import sync_playwright, expect
import floor_plan_ui as ui


SAMPLE = Path(__file__).parent / "fixtures" / "item_scene.json"
SIZES = [(320, 640), (375, 812), (390, 844), (430, 932), (568, 320), (844, 390),
         (768, 1024), (1024, 768), (1280, 800), (1440, 900), (960, 600)]

SETUP = """({plan,devices})=>{
  window.qaSetup = qa=>{
    qa.houses[0]={name:plan.houseName,id:plan.houseId,familyId:3,planVersion:plan.planVersion,
      floorPlans:JSON.stringify(plan.levels||{1:{scale:100},2:{scale:100}})}
    qa.rooms.splice(0,qa.rooms.length,...plan.rooms)
    qa.furnitures.splice(0,qa.furnitures.length,...plan.furnitures)
    qa.capabilities=plan.capabilities;qa.items=plan.items;qa.devices=devices;qa.gets=[]
    qa.list=term=>plan.items.filter(i=>!term||i.name.includes(term)).map(i=>{
      const f=qa.furnitures.find(v=>v.id===i.furnitureId), r=qa.rooms.find(v=>v.id===(f?.roomId??i.roomId))
      return {...i,mark_source:i.markSource,rel_x:i.relX,rel_y:i.relY,
        house_id:plan.houseId,house_name:plan.houseName,floor:1,room_id:r?.id,room_name:r?.name,
        furniture_id:f?.id,furniture_name:f?.name,can_map:1,
        location_level:i.markSource==='MANUAL'?'point':f?'furniture':'room'}
    })
  }
}"""


def mount(browser, dist, width, height, errors, dark=False, lang="zh", dpr=1, sample=None):
    mobile = width < 900
    page = browser.new_page(viewport={"width": width, "height": height}, has_touch=mobile, is_mobile=mobile,
                            device_scale_factor=dpr, reduced_motion="reduce")
    page.set_default_timeout(45000)
    page.on("pageerror", lambda e: errors.append(str(e)))
    mode = "mobile-sub-content" if width < 769 else "gc-main"
    ui.offline_page(page, f'<!doctype html><html class="theme-warm {"dark" if dark else ""}">'
                     f'<head><meta name="viewport" content="width=device-width, initial-scale=1"/></head>'
                     f'<body style="margin:0"><main class="{mode}" id="app" style="height:{height}px"></main></body></html>')
    page.evaluate("lang=>{window.qaLang=lang;window.process={env:{NODE_ENV:'production'}}}", lang)
    page.evaluate(SETUP, sample or json.loads(SAMPLE.read_text(encoding="utf-8")))
    ui.load_assets(page, dist)
    page.locator(".fp-edit-btn").first.wait_for()
    page.locator(".fp-room").first.wait_for()
    return page


def capture(p, folder, name):
    if folder:
        folder.mkdir(parents=True, exist_ok=True)
        p.screenshot(path=folder / f"{name}.png", timeout=120000)


def assert_width(p):
    actual, width = p.evaluate("()=>[document.documentElement.scrollWidth,innerWidth]")
    assert actual <= width + 1, (actual, width)


def enter_edit(p):
    p.locator(".fp-edit-btn").first.click()
    p.locator(".fp-edit-strip").wait_for()
    p.locator('[data-room-layer="4"] .fp-room').first.click(force=True)
    p.locator("#room-width").wait_for()


def dimensions(p, folder, width):
    field = p.locator("#room-width")
    panel = p.locator(".room-dims")
    field.fill("4.20")
    expect(panel).to_contain_text("14.70")
    expect(panel).to_contain_text("18.20")
    expect(p.locator(".room-area")).to_contain_text("14.00 → 14.70")
    if width <= 430:
        bounds = p.locator(".inspector-scroll").bounding_box()
        button = panel.locator('[type="submit"]').bounding_box()
        rect = field.bounding_box()
        assert bounds["y"] <= rect["y"] and rect["y"] + rect["height"] <= button["y"]
        assert button["y"] + button["height"] <= bounds["y"] + bounds["height"] + 1
    assert not p.evaluate("qa.log.length")
    capture(p, folder, f"dimensions-{width}")
    panel.locator('[type="submit"]').click()
    p.wait_for_function("() => qa.log.length === 1 && qa.houses[0].planVersion > 0")
    assert len(p.evaluate("qa.log[0].body.rooms")) == 2
    p.wait_for_function("() => !document.querySelector('.room-dims [type=submit]')")
    field.fill("4.50")
    expect(panel.locator('[type="submit"]')).to_be_disabled()
    capture(p, folder, f"blocked-{width}")
    assert p.evaluate("qa.log.length") == 1
    panel.locator(".prop-buttons button").first.click()
    for redo, value in [(False, 4), (True, 4.2)]:
        p.locator(".edit-actions button").nth(-1 if redo else -2).click()
        p.wait_for_function("v => Number(document.querySelector('#room-width')?.value)===v",arg=value)
    assert p.evaluate("qa.log.length") == 3


def matrix(browser, dist, folder):
    for w, h in SIZES:
        errors = []
        lang = "en" if w in (320, 568, 1024) else "zh"
        p = mount(browser, dist, w, h, errors, dark=w in (375, 844, 1024), lang=lang, dpr=1.5 if w == 960 else 1)
        try:
            assert_width(p)
            p.locator(".plan-layer-button").click()
            p.locator(".layer-styles button").nth(1).click()
            p.locator(".plan-layer-button").click()
            p.locator(".sheet-sketch").first.wait_for()
            if w in (375,1024):
                capture(p,folder,f"sketch-{w}")
                assert p.locator(".fp-room-label").first.evaluate('e=>getComputedStyle(e).fill')=="rgb(251, 250, 234)"
            p.locator(".plan-layer-button").click()
            p.locator(".layer-styles button").first.click()
            p.locator(".plan-layer-button").click()
            assert not p.evaluate("qa.log.length || qa.gets.some(s=>s.startsWith('/iot/'))")
            p.locator(".plan-layers .fp-fit").click()
            assert p.evaluate("""() => [...document.querySelectorAll(
              '.fp-topbar .el-select__wrapper, .fp-topbar .el-input__wrapper, .fp-voice, .plan-layers button'
            )].filter(e => e.offsetWidth).every(e=>{
              const r=e.getBoundingClientRect()
              return r.height>=43.5 && e.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2))
            })"""),(w,"touch targets")
            if w in (320,375,390,430,1440):
                expect(p.locator('.fp-room-label')).to_have_count(4)
                assert p.evaluate("""() => {
                  const floor=document.querySelector('[data-furn="20"]')
                  const label=document.querySelector('[data-room-layer="3"] .fp-room-label')
                  return floor && label && (floor.compareDocumentPosition(label)&Node.DOCUMENT_POSITION_FOLLOWING)
                }"""),(w,"rug covering living room label")
            if w in (375,1024):
                plank=p.locator('pattern[id$="-wood"] rect').first
                assert plank.evaluate("e=>getComputedStyle(e).fill")=="rgb(120, 96, 75)"
            capture(p,folder,f"view-{w}")
            enter_edit(p)
            assert_width(p)
            tools=p.locator(".edit-actions")
            assert tools.evaluate("e => e.scrollWidth <= e.clientWidth+1"),(w,"clipped tools")
            assert p.evaluate("""() => {
              const rs=[...document.querySelectorAll('.fp-edit-strip button')].map(e=>e.getBoundingClientRect()).filter(r=>r.width)
              return rs.every((r,i)=>rs.slice(i+1).every(b=>b.left>=r.right-1 || r.left>=b.right-1 || r.top>=b.bottom-1 || b.top>=r.bottom-1))
            }"""),(w,"tools overlap")
            capture(p,folder,f"edit-{w}")
            if w in (390,1440):
                dimensions(p,folder,w)
            assert not errors,errors
            print("2D",w,h,"ok",flush=True)
        except Exception:
            capture(p,folder,f"failed-{w}")
            raise
        finally:
            p.close()


def scene(browser, dist, folder, w, h, fallback=False):
    errors=[]
    p=mount(browser,dist,w,h,errors)
    try:
        if fallback:
            p.evaluate("""()=>{const ctx=HTMLCanvasElement.prototype.getContext
                HTMLCanvasElement.prototype.getContext=function(k,...args){
                  return k==='webgl2'?null:ctx.call(this,k,...args)
                }}""")
        p.evaluate("""() => {
          qa.scenes=[{id:901,name:'QA Evening',ids:qa.devices.slice(0,2).map(d=>d.id)}]
        }""")
        p.locator(".scene-entry").first.click()
        p.locator(".device-toggle").first.wait_for()
        p.locator(".building").wait_for(state="hidden",timeout=120000)
        assert_width(p)
        actions=p.locator('.quick-actions')
        expect(actions.locator("button")).to_have_count(3)
        assert actions.evaluate("""x=>x.scrollWidth<=x.clientWidth+1 &&
            [...x.querySelectorAll('button')].every(b=>b.scrollWidth<=b.clientWidth+1&&b.clientHeight>=44)""")
        if fallback:
            p.locator(".space-error").wait_for()
            p.locator(".space .fp-room").first.wait_for()
            assert not p.evaluate("qa.log.length")
            capture(p,folder,"fallback")
            # After a very fast LAN acknowledgement a second tap must not reverse the first.
            calls = p.locator(".device-toggle").first.evaluate("""async el=>{
              const switches = document.querySelectorAll('.device-toggle')
              qa.ackDelay=0
              const settle = async node=>{
                for(let i=0;i<100 && (node.disabled || node.getAttribute("aria-checked")==="true");i++)
                  await new Promise(resolve=>setTimeout(resolve,5))
              }
              switches[0].click()
              await settle(switches[0])
              const first = switches[0].getAttribute('aria-checked')
              switches[0].click()
              switches[1].click()
              await settle(switches[1])
              const rapid=qa.log.map(({path,body})=>[path.split('/')[3],body.service])
              await new Promise(resolve=>setTimeout(resolve,520))
              switches[0].click()
              return {first,rapid,again:qa.log.at(-1).body.service}
            }""")
            assert calls["first"] == "false" and len(calls["rapid"]) == 2, calls
            assert len(set(k for k,op in calls["rapid"] if op == "turn_off")) == 2, calls
            assert calls["again"] == "turn_on" and not errors, (calls,errors)
            (folder/"rapid-tap.json").write_bytes(json.dumps(calls).encode())
            print("fast acknowledgement, independent device, deliberate second press",calls,flush=True)
            return
        canvas=p.locator(".space-canvas")
        canvas.wait_for()
        capture(p,folder,f"3d-{w}")
        box=canvas.bounding_box()
        x,y=box["x"]+box["width"]*.42,box["y"]+box["height"]*.58
        if w<900:
            session=p.context.new_cdp_session(p)
            def touch(method,points):
                session.send("Input.dispatchTouchEvent",dict(type=method,touchPoints=[
                    {"id":i+1,"x":ax,"y":ay} for i,(ax,ay) in enumerate(points)]))
            touch("touchStart",[(x,y)])
            touch("touchMove",[(x+68,y-23)])
            touch("touchEnd",[])
            touch("touchStart",[(x-28,y),(x+28,y)])
            touch("touchMove",[(x-62,y),(x+62,y)])
            touch("touchEnd",[])
            p.wait_for_function("()=>Number.parseInt(document.querySelector('.orbit output').textContent)>115")
        else:
            p.mouse.move(x,y)
            p.mouse.down()
            p.mouse.move(x+90,y-33,steps=6)
            p.mouse.up()
        expected = [-30,62] if w<900 else [-40,59]
        p.wait_for_function("""v=>document.querySelector('.space-canvas')?.getAttribute('aria-description')?.includes(v)""",
                            arg=str(expected[0])+"°")
        angles=list(map(int,re.findall(r"-?\d+(?=°)",canvas.get_attribute("aria-description"))))
        assert angles == expected,(angles,expected)
        capture(p,folder,f"rotated-{w}")
        canvas.focus()
        canvas.press("Home")
        p.wait_for_function("""()=>document.querySelector('.space-canvas').getAttribute('aria-description').includes('100%') &&
          !document.querySelector('.space-canvas').getAttribute('aria-description').includes('-')""")
        assert p.evaluate("qa.log.length") == 0
        p.locator(".scene-actions button").first.click()
        p.locator(".space-stage.night").wait_for()
        capture(p,folder,f"night-{w}")
        p.locator(".device-toggle").first.evaluate("button=>{button.click();button.click()}")
        p.wait_for_function("() => qa.log.length===1 && qa.devices[0].state==='off'")
        assert p.evaluate("qa.log[0].body.service") == "turn_off"
        p.locator(".space-find input").fill("备用钥匙")
        p.locator(".space-find input").press("Enter")
        p.locator(".space-match").first.wait_for()
        p.locator(".found-pin").wait_for()
        assert not p.locator(".device-toggle,.device-marker,.device-panel").count()
        capture(p,folder,f"found-{w}")
        p.locator(".space-back").click()
        p.locator(".fp-canvas").first.wait_for()
        assert p.evaluate("qa.log.length") == 1
        assert not errors,errors
        print("3D",w,h,"ok",flush=True)
    except Exception:
        capture(p,folder,f"failed-3d-{w}")
        raise
    finally:
        p.close()


def drawing(browser,dist,folder,width=390):
    errors=[]
    p=ui.mount(browser,dist,width,False,'zh')
    p.on('pageerror',lambda e: errors.append(str(e)))
    p.set_default_timeout(50000)
    expect.set_options(timeout=30000)
    try:
        # Draw two rectangles in succession with opposite corner taps and with a drag.
        p.locator('.draw-action:visible').nth(1).click()
        box=p.locator('.fp-svg').bounding_box()
        def pt(x,y):return (box['x']+box['width']*x,box['y']+box['height']*y)
        tap=p.touchscreen.tap if width < 800 else p.mouse.click
        tap(*pt(.19,.28))
        expect(p.locator('.draft-dot.first')).to_be_visible()
        tap(*pt(.47,.52))
        dialog=p.locator('.el-dialog:visible')
        entry=dialog.locator('.el-form-item .el-input__inner:not([readonly])').first
        confirm=dialog.locator('.el-dialog__footer .el-button--primary')
        entry.fill('甲室')
        view=p.locator(".fp-svg g[transform]").first.get_attribute("transform")
        entry.evaluate("""e=>e.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',bubbles:true,isComposing:true}))""")
        p.wait_for_timeout(175)
        assert not p.evaluate('qa.log.length')
        dialog.locator('.continue-room').click()
        expect(dialog).to_have_count(0)
        expect(p.locator('.draw-action:visible').nth(1)).to_have_attribute("aria-pressed","true")
        assert p.evaluate("qa.log.length===1 && qa.rooms.at(-1).name==='甲室'")
        box=p.locator('.fp-svg').bounding_box()
        p.mouse.move(*pt(.60,.33))
        p.mouse.down()
        p.mouse.move(*pt(.81,.55),steps=7)
        p.mouse.up()
        # A changed viewport would place the second room inside the first.
        p.locator('.el-message-box:visible,.el-dialog:visible').first.wait_for()
        assert not p.locator('.el-message-box:visible').count(),view
        entry.fill('乙室')
        note=dialog.locator('.el-form-item .el-input__inner:not([readonly])').last
        note.fill("保留备注")
        dialog.locator(".room-summary button" if width>=800 else ".el-dialog__headerbtn").click()
        expect(p.locator('.draft-dot.first')).to_be_visible()
        p.locator('.finish-shape').click()
        expect(entry).to_have_value('乙室')
        expect(note).to_have_value("保留备注")
        confirm.dblclick()
        expect(dialog).to_have_count(0)
        assert p.evaluate("qa.rooms.length===4 && qa.rooms.at(-1).name==='乙室' && qa.log.length===2")
        assert all(len(json.loads(x['body']['geometry']))==4 for x in p.evaluate("qa.log"))
        # The inspector and the focus animation may resize the canvas in the same frame.
        # Check both centering and the clearance needed to drag all four handles.
        target=p.locator('.fp-room[aria-label*="乙室"]')
        expect(target).to_have_count(1)
        p.wait_for_function("""() => {
            const c=document.querySelector('.fp-svg').getBoundingClientRect()
            const r=document.querySelector('.fp-room[aria-label*="乙室"]').getBoundingClientRect()
            return Math.abs(r.x+r.width/2-c.x-c.width/2)<2 && Math.abs(r.y+r.height/2-c.y-c.height/2)<2
        }""")
        p.wait_for_timeout(560)
        frame=p.locator(".fp-svg").bounding_box()
        r=target.bounding_box()
        for axis,size in (("x","width"),("y","height")):
            gap=r[axis]-frame[axis]
            assert gap>=14 and abs(2*gap+r[size]-frame[size])<4,(r,frame)
        capture(p,folder,f"draw-two-{width}")
        print("D14",width,"two requests for two rooms, IME and name retained",flush=True)
        assert not errors, errors
    except Exception:
        capture(p,folder,f"failed-draw-{width}")
        print(p.locator("body").inner_text()[:350],errors,flush=True)
        raise
    finally:
        p.close()


def notch(browser,dist,folder):
    errors=[]
    p=ui.mount(browser,dist,390,True,'zh')
    p.on('pageerror',lambda e: errors.append(str(e)))
    p.set_default_timeout(50000)
    expect.set_options(timeout=30000)
    try:
        p.locator('.size-entry:visible').click()
        dlg=p.locator('.el-dialog:visible')
        dlg.locator('.type-unit .el-radio-group').first.locator('label').nth(1).click()
        fields=dlg.locator('.size-fields input')
        for i,v in enumerate(['4','3','1','1.5']):
            fields.nth(i).fill(v)
            fields.nth(i).press('Tab')
        chooser=dlg.locator('.notch-choose button')
        shapes=set()
        for i in range(4):
            chooser.nth(i).click()
            expect(chooser.nth(i)).to_have_attribute("aria-pressed","true")
            expect(dlg.locator('.shape-preview b')).to_contain_text("10.50")
            shape=dlg.locator('.shape-preview polygon').get_attribute('points')
            assert len(shape.split())==6,shape
            shapes.add(shape)
        assert len(shapes)==4
        dlg.locator('.type-unit .el-radio-group').last.locator('label').last.click()
        for w,h in [(390,844),(844,390),(390,844)]:
            p.set_viewport_size(dict(width=w,height=h))
            p.wait_for_timeout(300)
            expect(chooser.last).to_have_attribute("aria-pressed","true")
            expect(dlg.locator('.shape-preview b')).to_contain_text("10.50")
            assert fields.evaluate_all("ns=>ns.map(n=>Number(n.value))")==[400,300,100,150]
            assert_width(p)
            capture(p,folder,f"notch-{w}")
        dlg.locator('.el-dialog__footer .el-button--primary').click()
        expect(dlg).to_have_count(0)
        s=p.locator('.fp-svg').bounding_box()
        p.touchscreen.tap(s['x']+s['width']*.45,s['y']+s['height']*.5)
        entry=dlg.locator('.el-form-item .el-input__inner:not([readonly])').first
        entry.fill('衣帽间')
        dlg.locator('.el-dialog__footer .el-button--primary').click()
        expect(dlg).to_have_count(0)
        poly=json.loads(p.evaluate("qa.log[0].body.geometry"))
        area=abs(sum(a['x']*b['y']-a['y']*b['x'] for a,b in zip(poly,poly[1:]+poly[:1])))/20000
        assert abs(area-10.5)<.00001
        print("D15",len(shapes),area,"m²; rotation and 4 corners",flush=True)
        assert not errors,errors
    except Exception:
        capture(p,folder,"failed-notch")
        print(p.locator("body").inner_text()[:350],errors,flush=True)
        raise
    finally:
        p.close()


def polygon(browser,dist,folder):
    errors=[]
    p=ui.mount(browser,dist,390,False,"zh")
    p.on("pageerror",lambda e: errors.append(str(e)))
    p.set_default_timeout(50000)
    expect.set_options(timeout=30000)
    try:
        box=p.locator(".fp-svg")
        box.focus()
        p.keyboard.press("p")
        expect(p.locator(".finish-shape")).to_be_visible()
        bounds=box.bounding_box()
        def pt(x,y):return (bounds['x']+bounds['width']*x,bounds['y']+bounds['height']*y)
        def tap(x,y):p.touchscreen.tap(*pt(x,y))
        tap(.20,.24)
        tap(.77,.74)
        points=p.locator('.draft-dot')
        expect(points).to_have_count(2)
        original=points.evaluate_all("ns=>ns.map(n=>[n.getAttribute('cx'),n.getAttribute('cy')])")
        session=p.context.new_cdp_session(p)
        def touch(kind,*points):
            session.send("Input.dispatchTouchEvent",dict(type='touch'+kind,touchPoints=[
                {"id":i+1,"x":ax,"y":ay} for i,(ax,ay) in enumerate(points)]))
        touch("Start",pt(.7,.44))
        touch("Move",pt(.61,.33))
        expect(p.locator(".plan-lens")).to_be_visible()
        capture(p,folder,"magnify")
        touch("Start",pt(.61,.33),pt(.40,.53))
        touch("Move",pt(.62,.32),pt(.39,.54))
        touch("End")
        expect(p.locator(".plan-lens")).to_have_count(0)
        expect(points).to_have_count(2)
        assert original==points.evaluate_all("ns=>ns.map(n=>[n.getAttribute('cx'),n.getAttribute('cy')])")
        assert p.evaluate("""()=>!window.dispatchEvent(new CustomEvent("ihomy:app-back",{cancelable:true,detail:{}}))""")
        warning=p.locator('.el-message-box:visible')
        warning.locator('.el-message-box__btns button').first.click()
        expect(warning).to_have_count(0)
        expect(points).to_have_count(2)
        tap(.84,.21)
        tap(.19,.79)
        issue=p.locator(".invalid-line.rejected")
        expect(issue).to_be_visible()
        expect(p.locator(".invalid-line")).to_have_count(2)
        expect(p.locator(".finish-shape")).to_be_disabled()
        capture(p,folder,"crossed")
        assert p.evaluate("!qa.log.length")
        box.focus()
        p.keyboard.press("Control+z")
        expect(issue).to_have_count(0)
        p.keyboard.press("Control+y")
        expect(issue).to_be_visible()
        p.keyboard.press("Control+z")
        p.keyboard.press("Control+z")
        expect(points).to_have_count(2)
        tap(.21,.76)
        expect(points).to_have_count(3)
        p.locator(".finish-shape").click()
        dlg=p.locator('.el-dialog:visible')
        dlg.locator(".el-form-item .el-input__inner:not([readonly])").first.fill("玄关")
        dlg.locator('.el-dialog__footer .el-button--primary').click()
        expect(dlg).to_have_count(0)
        calls=p.evaluate('qa.log')
        assert len(calls)==1 and len(json.loads(calls[0]['body']['geometry']))==3
        assert not errors,errors
        print("D18 D19 loupe, interruption, app back, crossing, undo, redo, close",flush=True)
    except Exception:
        capture(p,folder,"failed-polygon")
        print(p.locator("body").inner_text()[:350],errors,flush=True)
        raise
    finally:
        p.close()


def junction(browser,dist,folder,width=390):
    errors=[]
    p=browser.new_page(viewport=dict(width=width,height=844),is_mobile=width<769,has_touch=width<769,reduced_motion="reduce")
    p.on("pageerror",lambda e: errors.append(str(e)))
    p.set_default_timeout(50000)
    expect.set_options(timeout=30000)
    try:
        ui.offline_page(p, f'<html class="theme-warm"><meta name="viewport" content="width=device-width, initial-scale=1"><body>'
            f'<main id="app" class="{"mobile-sub-content" if width<769 else "gc-main"}" style="height:844px"></main></body></html>')
        p.evaluate("""()=>{
          window.qaLang="zh";window.process={env:{NODE_ENV:"production"}}
          window.qaSetup=qa=>{
            const box=(id,name,x,y,w,h)=>({id,name,houseId:1,floor:1,geometry:JSON.stringify([{x,y},{x:x+w,y},{x:x+w,y:y+h},{x,y:y+h}])})
            qa.rooms.splice(0,qa.rooms.length,box(1,'起居室',0,0,400,300),box(2,'衣帽间',400,0,350,120),box(3,'书房',400,120,350,180))
            qa.furnitures.length=0
          }
        }""")
        ui.load_assets(p,dist)
        p.locator('.fp-edit-btn').click()
        target=p.locator('[data-room-layer="1"] .fp-room').first
        target.wait_for()
        p.wait_for_timeout(450)
        before=p.evaluate("JSON.stringify(qa.rooms)")
        box=target.bounding_box()
        x,y=box["x"]+box["width"]*.54,box["y"]+box["height"]*.6
        dx=box["width"]*.18
        if width<769:
            cdp=p.context.new_cdp_session(p)
            def touch(kind,position=None):
                points=[] if position is None else [{"x":position,"y":y,"id":2}]
                cdp.send('Input.dispatchTouchEvent',{"type":kind,"touchPoints":points})
            touch("touchStart",x)
            touch("touchMove",x-dx)
        else:
            p.mouse.move(x,y)
            p.mouse.down()
            p.mouse.move(x-dx,y,steps=6)
        gap=p.locator('.fp-move-hint')
        expect(gap).to_be_visible(timeout=5000)
        expect(gap).to_contain_text('衣帽间')
        expect(gap).to_contain_text('书房')
        assert p.locator('[data-move-gaps]').get_attribute('d').count("M")==2
        capture(p,folder,f"move-gap-{width}")
        if width<769:
            touch("touchCancel")
        else:
            p.mouse.move(x+dx,y,steps=3)
            expect(gap).to_contain_text('重叠')
            p.keyboard.press('Escape')
            p.mouse.up()
        expect(gap).to_be_hidden()
        assert p.locator('[data-move-trace]').get_attribute('visibility')=='hidden'
        assert p.evaluate("s=>!qa.log.length && JSON.stringify(qa.rooms)===s",before)
        expect(p.locator('.el-message-box:visible')).to_have_count(0)
        target.click(force=True)
        field=p.locator('#room-width')
        before=p.evaluate("JSON.stringify(qa.rooms)")
        field.fill('4.20')
        apply=p.locator('.room-dims [type="submit"]')
        apply.click()
        dlg=p.locator('.junction-dialog:visible')
        confirm=dlg.locator('.el-dialog__footer .el-button--primary')
        expect(confirm).to_be_disabled()
        options=dlg.locator('.options button')
        options.first.click()
        expect(dlg.locator('.outcome')).to_have_count(1)
        options.last.click()
        expect(dlg.locator('.outcome')).to_have_count(3)
        for value in ['12.60','3.96','5.94']:expect(dlg).to_contain_text(value)
        capture(p,folder,f"junction-{width}")
        assert p.evaluate("s=>!qa.log.length && JSON.stringify(qa.rooms)===s",before)
        dlg.locator('.el-dialog__footer .el-button').first.click()
        expect(dlg).to_have_count(0)
        assert before==p.evaluate("JSON.stringify(qa.rooms)")
        apply.click()
        options.last.click()
        confirm.dblclick()
        p.wait_for_function("()=>qa.log.length===1 && qa.houses[0].planVersion===1")
        expect(dlg).to_have_count(0)
        assert len(p.evaluate("qa.log[0].body.rooms"))==3
        assert p.evaluate("qa.rooms.every(r=>JSON.parse(r.geometry).filter(p=>p.x===420).length===2)")
        p.wait_for_function("()=>!document.querySelector('.fp-main[inert]')")
        expect(p.locator('.el-message-box:visible')).to_have_count(0)
        assert p.evaluate("qa.log.length===1")
        p.locator(".edit-actions button").nth(-2).click()
        p.wait_for_function("s=>JSON.stringify(qa.rooms)===s",arg=before)
        assert p.evaluate("qa.log.length===2")
        print("D17",width,"affected 3, cancelled 0, confirmed as one, undone as one",flush=True)
        assert not errors,errors
    except Exception:
        capture(p,folder,f"failed-junction-{width}")
        print(p.locator("body").inner_text()[:460],errors,flush=True)
        raise
    finally:
        p.close()


def many_levels(browser, dist, folder, width=390):
    errors=[]
    sample=json.loads(SAMPLE.read_text(encoding="utf-8"))
    order=[1, 0, -2, -1, 3, 5, 6]
    sample['plan']['levels']={**{str(f):{'scale':100} for f in order},'floorOrder':order}
    p=mount(browser,dist,width,844,errors,sample=sample)
    try:
        floors=p.locator('.fp-floors')
        choice=floors.get_by_role('combobox')
        expect(choice).to_have_value('1')
        expect(choice.locator('option')).to_have_text([str(f)+'F' for f in order])
        assert 44<=floors.bounding_box()['height']<=48
        assert_width(p)
        capture(p,folder,f"floors-{width}")
        for level in [0,-2,6,1]:
            choice.select_option(str(level))
            expect(choice).to_have_value(str(level))
            expect(p.locator('.fp-room')).to_have_count(4 if level==1 else 0)
            if level!=1:
                expect(p.locator('.fp-guide')).to_be_visible()
                guide=p.locator('.fp-guide').bounding_box()
                assert guide['y']+guide['height']<=floors.bounding_box()['y']+1
        assert not errors and not p.evaluate('qa.log.length')
        print("V04",width,"seven floors, native selector, preserved order",flush=True)
    finally:
        p.close()


def resilience(browser, dist, folder):
    """Repeated navigation should not leak document listeners or watches."""
    errors=[]
    p=mount(browser,dist,390,844,errors)
    cdp=p.context.new_cdp_session(p)
    def listeners():
        result=cdp.send("Runtime.evaluate",dict(expression="""(()=>{
          const out={}
          for (const [k,target] of [['doc',document],['win',window]]) {
            for(const [name,ls] of Object.entries(getEventListeners(target))) {
              if(/^(pointer|mouse|touch|keydown|keyup|online|offline|pageshow|beforeunload|visibilitychange|blur|resize|wheel)/.test(name))
                out[k+'-'+name]=ls.length
            }
          }
          return out
        })()""",includeCommandLineAPI=True,returnByValue=True))
        return result['result']['value']
    def floor(value):
        p.locator('.fp-floors .fp-floor:not(.on)').evaluate('el=>el.click()')
        p.wait_for_function("""v=>document.querySelector('.fp-floors .fp-floor.on')?.textContent.trim()===v+'F'
          && document.querySelectorAll('.fp-room').length===(v===1?4:0)""",arg=value)
    def edit():
        p.locator(".fp-edit-btn").evaluate('el=>el.click()')
        p.wait_for_function("() => document.documentElement.classList.contains('fp-edit-focus') && document.querySelector('.edit-actions')")
        p.locator(".fp-edit-btn").evaluate('el=>el.click()')
        p.wait_for_function("() => !document.documentElement.classList.contains('fp-edit-focus') && !document.querySelector('.edit-actions')")
    try:
        # Warm up one complete cycle before measuring event listeners.
        floor(2)
        floor(1)
        edit()
        p.wait_for_timeout(650)
        samples=[listeners()]
        p.evaluate("qa.gets=[]")
        for i in range(5):
            for _ in range(5):
                floor(2)
                floor(1)
            for _ in range(4): edit()
            p.wait_for_timeout(350)
            samples.append(listeners())
            print("round",i+1,sum(samples[-1].values()),flush=True)
        assert all(sample==samples[0] for sample in samples[1:]),samples
        floor_calls=p.evaluate("qa.gets.filter(s=>s==='/item/floor-plan').length")
        assert floor_calls==50,floor_calls
        assert p.evaluate("!qa.gets.some(s=>s.startsWith('/iot/')) && !qa.log.length")
        p.locator(".scene-entry").first.click()
        p.wait_for_function("()=>qa.activeWatch===1")
        for cycle in range(5):
            p.context.set_offline(True)
            p.wait_for_function("()=>qa.activeWatch===0 && !document.querySelector('.device-toggle')")
            if cycle==4:
                # A browser can report no internet while the household LAN still serves the API.
                # A failed read keeps controls hidden, a fresh LAN read recovers without an online event.
                retry=p.locator(".device-panel .console-button").first
                p.evaluate("qa.unreachable=true")
                n=p.evaluate("qa.gets.length")
                retry.click()
                p.wait_for_function("n=>qa.gets.length>n",arg=n)
                assert not p.locator(".device-toggle").count()
                p.evaluate("qa.unreachable=false")
                retry.click()
                p.wait_for_function("()=>qa.activeWatch===1 && !!document.querySelector('.device-toggle')")
                assert not p.evaluate("navigator.onLine")
            p.context.set_offline(False)
            p.wait_for_function("()=>qa.activeWatch===1 && !!document.querySelector('.device-toggle')")
        p.locator(".space-back").click()
        p.wait_for_function("()=>qa.activeWatch===0 && !document.querySelector('.space')")
        p.wait_for_timeout(650)
        last=listeners()
        assert last==samples[0],(last,samples[0])
        assert p.evaluate("qa.maxWatch===1 && !qa.log.length")
        assert not errors,errors
        stats={"samples":samples+[last],"floorReads":floor_calls,"edits":20,"offline":5,
               "lanReadWhileOffline":True,"watchPeak":p.evaluate("qa.maxWatch"),"writes":p.evaluate("qa.log.length")}
        if folder:
            folder.mkdir(parents=True,exist_ok=True)
            (folder/"resilience.json").write_text(json.dumps(stats,indent=2),encoding="utf-8")
        print("resilience",floor_calls,"floor reads, 20 edits, 5 offline cycles",flush=True)
    except Exception:
        capture(p,folder,"failed-resilience")
        print("errors",errors,"snapshot",p.locator("body").inner_text()[:180],flush=True)
        raise
    finally:
        p.close()


def switching(browser,dist,folder,width=390):
    errors=[]
    p=browser.new_page(viewport=dict(width=width,height=820),is_mobile=width<769,has_touch=width<769,reduced_motion="reduce")
    p.on("pageerror",lambda e: errors.append(str(e)))
    p.set_default_timeout(45000)
    expect.set_options(timeout=30000)
    try:
        ui.offline_page(p, f'<html class="theme-warm"><meta name="viewport" content="width=device-width, initial-scale=1"><body>'
            f'<main id="app" class="{"mobile-sub-content" if width<769 else "gc-main"}" style="height:820px"></main></body></html>')
        p.evaluate("""()=>{
          window.qaLang="zh";window.qaPath="/item?focus=search";window.process={env:{NODE_ENV:"production"}}
          window.qaSetup=qa=>{
            const house=(id,name,floor)=>({id,name,planVersion:1,familyId:3,floorPlans:JSON.stringify({[floor]:{scale:100}})})
            const box=(id,name,floor)=>({id:id+100,name,houseId:id,floor,geometry:JSON.stringify([{x:0,y:0},{x:500,y:0},{x:500,y:350},{x:0,y:350}])})
            qa.houses.splice(0,qa.houses.length,house(1,"北宅",0),house(2,"南宅",-1))
            qa.rooms.splice(0,qa.rooms.length,box(1,"玄关",0),box(2,"玄关",-1))
            qa.furnitures.length=0
            qa.gets=[]
            qa.items=Array.from({length:34},(_,i)=>{
              const house=i%2+1,placed=i<32,mark=i===4?"LEGACY":"MANUAL"
              return {id:700+i,position:'第'+i+'格',name:'车钥匙',can_map:placed?1:0,mark_source:mark,rel_x:i===0?0:.5,rel_y:i===0?0:.5,
                room_id:placed?house+100:null,floor:placed?(house===1?0:-1):null,house_id:placed?house:null,room_name:placed?'玄关':'',
                house_name:placed?(house===1?'北宅':'南宅'):'',location_level:!placed?'text':i===4?'room':'point'}
            })
            qa.readPlan=async ({houseId,floor})=>{
              const response={houseId,floor,planVersion:1,capabilities:['ITEM_REQUEST_V1'],scale:100,furnitures:[],
                rooms:qa.rooms.filter(r=>r.houseId==houseId && r.floor===floor),items:qa.items.filter(i=>i.house_id==houseId).map(i=>({
                  id:i.id,roomId:i.room_id,name:i.name,position:i.position,relX:i.rel_x,relY:i.rel_y,markSource:i.mark_source
                }))}
              if(qa.pause&&houseId===1){qa.pause=false;await new Promise(r=>qa.late=r)}
              return response
            }
          }
        }""")
        ui.load_assets(p,dist)
        field=p.locator('.fp-search input')
        field.fill('车钥匙')
        field.press('Enter')
        cards=p.locator('article[data-result]')
        expect(cards).to_have_count(34)
        assert not p.locator('article.selected,.map-current,.fp-item-ping').count()
        expect(p.locator('[data-result="700"]')).to_contain_text("0F")
        expect(p.locator('[data-result="701"]')).to_contain_text("-1F")
        assert "1F" not in p.locator('[data-result="732"]').inner_text()
        p.locator('[data-result="732"] button').click()
        dlg=p.locator('.el-dialog:visible')
        expect(dlg).to_contain_text("第32格")
        dlg.locator('.el-dialog__headerbtn').click()
        expect(dlg).to_have_count(0)
        scope=p.locator('.search-scopes button').nth(1)
        scope.click()
        expect(cards).to_have_count(16)
        p.locator('[data-result="724"] button').scroll_into_view_if_needed()
        p.wait_for_timeout(300)
        old=p.locator('.search-summary').evaluate('e=>e.scrollTop')
        assert old>0,old
        p.locator('[data-result="724"] button').click()
        current=p.locator('.map-current')
        expect(current).to_contain_text('第24格')
        if width>=900:
            expect(p.locator('article.selected')).to_have_attribute('data-result','724')
            expect(p.locator('article.selected')).to_be_in_viewport()
        else:
            expect(current).to_be_in_viewport()
        p.locator('.fp-top-actions button').first.click()
        expect(current).to_have_count(0)
        p.wait_for_timeout(350)
        new=p.locator('.search-summary').evaluate('e=>e.scrollTop')
        assert abs(new-old)<=2,(new,old)
        expect(scope).to_have_attribute("aria-pressed","true")
        p.locator('.search-scopes button').first.click()
        p.evaluate('qa.pause=true')
        p.locator('[data-result="700"] button').click()
        p.wait_for_function("()=>typeof qa.late==='function'")
        # Another result can be chosen from the expanded list or after back on a phone.
        if not p.locator('[data-result="701"] button').is_visible():
            p.locator('.fp-top-actions button').first.click()
            p.locator('[data-result="701"] button').wait_for()
        p.locator('[data-result="701"] button').click()
        expect(current).to_contain_text('第1格')
        expect(current).to_contain_text("南宅")
        p.evaluate('qa.late()')
        p.wait_for_timeout(450)
        expect(current).to_contain_text('-1F')
        expect(p.locator('.fp-item-ping')).to_have_count(1)
        assert p.locator('[data-room-layer="102"]').count()>0
        assert p.locator('[data-room-layer="101"]').count()==0
        capture(p,folder,f"late-house-{width}")
        p.locator('.fp-top-actions button').first.click()
        p.locator('[data-result="704"] button').click()
        expect(current).to_contain_text('第4格')
        expect(p.locator('.fp-item-ping')).to_have_count(0)
        p.locator('.fp-top-actions button').first.click()
        p.locator('[data-result="700"] button').click()
        expect(current).to_contain_text("北宅")
        expect(p.locator('.fp-item-ping')).to_have_count(1)
        assert p.locator('.location-point').evaluate_all("""a=>a.flatMap(g=>Array.from(g.querySelectorAll('circle')))
            .every(e=>getComputedStyle(e).animationName==='none')""")
        capture(p,folder,f"origin-{width}")
        p.locator('.scene-entry:visible').first.click()
        p.locator('.found-pin').wait_for(timeout=90000)
        expect(p.locator('.space-panel')).to_have_count(0)
        expect(p.locator('article.selected' if width >= 900 else '.map-current')).to_be_visible()
        assert p.locator('.space-layout').evaluate(
            'e=>Math.abs(e.clientHeight-e.firstElementChild.clientHeight)<3 && Math.abs(e.clientWidth-e.firstElementChild.clientWidth)<3')
        if width<430:
            assert field.input_value()=='车钥匙'
            assert field.bounding_box()['width']>=65,field.bounding_box()
            assert p.locator('.fp-map-action').count()==2
        capture(p,folder,f"origin-scene-{width}")
        p.locator('.space-back').first.click()
        expect(p.locator('.fp-item-ping')).to_have_count(1)
        assert p.evaluate("!qa.log.length && !qa.gets.some(s=>s.startsWith('/iot/'))")
        assert not errors,errors
        print("S05 S14 S15",width,"scroll",old,new,"delayed floor, point at origin, legacy center",flush=True)
    except Exception:
        capture(p,folder,f"failed-switch-{width}")
        print(p.locator("body").inner_text()[:250],errors,flush=True)
        raise
    finally:
        p.close()



def states(browser,dist,folder,width=390):
    errors=[]
    p=browser.new_page(viewport=dict(width=width,height=814),is_mobile=width<900,has_touch=width<900,reduced_motion="reduce")
    p.on("pageerror",lambda e: errors.append(str(e)))
    p.set_default_timeout(60000)
    expect.set_options(timeout=30000)
    try:
        lang="en" if width<390 else "zh"
        ui.offline_page(p, f'<!doctype html><html class="theme-warm {"dark" if width<390 else ""}"><meta name="viewport" content="width=device-width, initial-scale=1"><body>'
            f'<main id="app" class="{"mobile-sub-content" if width<900 else "gc-main"}" style="height:814px"></main></body></html>')
        p.evaluate("""lang=>{
          window.qaLang=lang;window.process={env:{NODE_ENV:"production"}}
          window.qaSetup=qa=>{
            window.qaUser=Vue.reactive({isLoggedIn:true,isGuest:false,userId:2,familyId:3,userInfo:{id:2,familyId:3,role:'OWNER'},hasPerm:()=>true})
            qa.gets=[]
            qa.failRead=true
            qa.houses[0].name='一楼是架空花园的湖边公寓北楼西单元'.repeat(4)
            qa.houses[0].floorPlans=JSON.stringify({'0':{scale:100},'-2':{scale:100},'-1':{scale:100},'1e3':{},'2147483648':{},'1.2':{},floorOrder:[0,-2,'abc',-1]})
            qa.rooms[0].floor=-2
            qa.rooms[1].floor=0
            qa.rooms[1].name='南边的卧室'.repeat(8)
            qa.rooms.push({...qa.rooms[0],id:33,floor:null},{...qa.rooms[0],id:34,floor:''})
          }
        }""",lang)
        ui.load_assets(p,dist)
        status=p.locator('.fp-empty[role=alert]')
        expect(status).to_be_visible()
        expect(p.locator('.fp-edit-btn')).to_be_disabled()
        assert not p.locator('.fp-guide,.fp-empty-text,.fp-svg').count()
        capture(p,folder,f"error-{width}")
        p.evaluate("qa.failRead=false")
        status.locator('button').click()
        expect(p.locator('.fp-room')).to_have_count(1)
        assert_width(p)
        expect(p.locator('.fp-floor')).to_have_text(['0F','-2F','-1F'])
        expect(p.locator('.fp-floor.on')).to_have_text("0F")
        expect(p.locator('.fp-room-label')).to_contain_text('…')
        expect(p.locator('.fp-room')).to_have_attribute('aria-label',re.compile('南边的卧室'*8))
        capture(p,folder,f"long-{width}")
        p.locator('.fp-floor').last.click()
        expect(p.locator('.fp-guide-title')).to_be_visible()
        assert not p.locator('.fp-room,.fp-empty[role=alert],.fp-empty-text').count()
        label=p.locator('.fp-guide-title').inner_text()
        capture(p,folder,f"empty-{width}")
        expect(p.locator('.fp-guide-actions button')).to_have_count(3)
        p.locator('.fp-guide-actions button').nth(1).click()
        expect(p.locator('.size-room-dialog')).to_be_visible()
        p.locator('.size-room-dialog .el-dialog__headerbtn').click()
        p.locator('.fp-edit-btn').click()
        p.locator('.fp-floor').nth(1).click()
        expect(p.locator('.fp-guide-title')).not_to_have_text(label)
        expect(p.locator('.fp-guide-actions button')).to_have_count(4)
        p.locator('.fp-guide-actions button').last.click()
        expect(p.locator('.fp-existing').first).to_be_in_viewport()
        p.locator('.fp-existing').first.click()
        expect(p.locator('[aria-keyshortcuts=R]:visible')).to_have_attribute('aria-pressed','true')
        p.keyboard.press('Escape')
        p.locator('.fp-edit-btn').click()
        p.locator('.fp-floor').first.click()
        expect(p.locator('.fp-room')).to_have_count(1)
        p.locator('.fp-edit-btn').click()
        expect(p.locator('.fp-edit-strip')).to_be_visible()
        p.locator('.fp-room').first.click(force=True)
        expect(p.locator('#room-width')).to_be_visible()
        p.evaluate("""()=>{qa.houses.length=qa.rooms.length=qa.furnitures.length=0
          qaUser.userInfo={id:92,familyId:23,role:'MEMBER'};qaUser.userId=92;qaUser.familyId=23}""")
        expect(p.locator('.fp-empty-text')).to_be_visible()
        assert not p.locator('#room-width,.fp-svg,.fp-guide,.fp-floor,.fp-edit-strip,.fp-edit-btn').count()
        assert not p.evaluate("document.documentElement.classList.contains('fp-edit-focus')||qa.log.length||document.body.textContent.includes('南边的卧室')")
        capture(p,folder,f"switched-{width}")
        assert_width(p)
        assert not errors,errors
        print("V04",width,"failed load, retry, long text, 0F, negative, empty, account change",flush=True)
    except Exception:
        capture(p,folder,f"failed-states-{width}")
        print(p.locator("body").inner_text()[:250],errors,flush=True)
        raise
    finally:
        p.close()


def keyboard(browser,dist,folder):
    errors=[]
    p=browser.new_page(viewport=dict(width=1280,height=820),reduced_motion="reduce")
    p.on("pageerror",lambda e: errors.append(str(e)))
    p.set_default_timeout(45000)
    expect.set_options(timeout=30000)
    try:
        ui.offline_page(p, '<!doctype html><html class="theme-warm dark" style="font-size:20px"><meta name="viewport" content="width=device-width, initial-scale=1"><body>'
            '<main id="app" class="gc-main" style="height:820px"></main></body></html>')
        p.evaluate("""()=>{
          window.qaLang="zh";window.process={env:{NODE_ENV:"production"}}
          window.qaSetup=qa=>{
            qa.houses[0].floorPlans=JSON.stringify({'2':{scale:100}})
            qa.rooms.shift()
          }
        }""")
        ui.load_assets(p,dist)
        room=p.locator('.fp-room').first
        furn=p.locator('.fp-furn').first
        expect(room).to_have_accessible_name('房间 卧室，20.00 平方米')
        expect(furn).to_have_accessible_name('家具 书桌')
        p.locator('.fp-edit-btn').press('Enter')
        select=p.locator('[aria-keyshortcuts=V]:visible')
        expect(select).to_have_attribute('aria-pressed','true')
        for action in ('r','p','v'):
            p.keyboard.press(action)
            expect(p.locator('[aria-keyshortcuts='+action.upper()+']:visible')).to_have_attribute('aria-pressed','true')
        p.locator('.fp-svg').focus()
        p.keyboard.down('Space')
        expect(p.locator('.sheet-pan')).to_have_count(1)
        p.keyboard.up('Space')
        expect(p.locator('.sheet-pan')).to_have_count(0)
        expect(select).to_have_attribute('aria-pressed','true')
        room.focus()
        expect(room).to_be_focused()
        p.keyboard.press("Enter")
        expect(room).to_have_attribute('aria-pressed','true')
        expect(p.locator('#room-width')).to_be_visible()
        p.locator('#room-width').focus()
        p.keyboard.press("r")
        expect(select).to_have_attribute('aria-pressed','true')
        assert p.evaluate("!qa.log.length")
        room.focus()
        p.keyboard.press("ArrowRight")
        p.wait_for_function("()=>qa.log.length===1 && JSON.parse(qa.rooms[0].geometry)[0].x===1 && qa.furnitures[0].x===76")
        p.wait_for_timeout(180)
        room.focus()
        p.keyboard.press("Shift+ArrowDown")
        p.wait_for_function("()=>qa.log.length===2 && JSON.parse(qa.rooms[0].geometry)[0].y===10 && qa.furnitures[0].y===100")
        p.wait_for_timeout(180)
        room.focus()
        p.keyboard.press('Control+z')
        p.wait_for_function("()=>qa.log.length===3 && qa.furnitures[0].x===76 && qa.furnitures[0].y===90")
        p.wait_for_timeout(180)
        room.focus()
        p.keyboard.press('Control+z')
        p.wait_for_function("()=>qa.log.length===4 && qa.furnitures[0].x===75 && qa.furnitures[0].y===90")
        p.wait_for_timeout(180)
        furn.press('Space')
        expect(furn).to_have_attribute('aria-pressed','true')
        assert_width(p)
        if folder:
            folder.mkdir(parents=True,exist_ok=True)
            (folder/'keyboard-tree.txt').write_text(p.locator('body').aria_snapshot(),encoding='utf-8')
        capture(p,folder,'keyboard')
        p.keyboard.press("Escape")
        expect(furn).to_have_attribute('aria-pressed','false')
        # A second client saves before this keyboard move. The refresh should
        # identify the new names and shapes, never keep an undo for the stale move.
        p.evaluate("""()=>{
          qa.reject='/item/floor-plan/geometry';qa.rejectCode=409
          qa.rooms[0].name='客卧';qa.furnitures[0].name='新书桌';qa.houses[0].planVersion++
        }""")
        room.press('Enter')
        room.press('ArrowDown')
        banner=p.locator('.changed-objects')
        expect(banner).to_contain_text('客卧',timeout=8800)
        expect(room).to_have_class(re.compile('is-revised'))
        banner.locator('button').nth(1).click()
        expect(banner).to_contain_text('新书桌')
        expect(furn).to_have_class(re.compile('is-revised'))
        capture(p,folder,'conflict')
        banner.locator('button').last.click()
        expect(banner).to_have_count(0)
        room.press('Control+z')
        p.wait_for_timeout(350)
        assert p.evaluate("qa.log.length===5 && JSON.parse(qa.rooms[0].geometry)[0].y===0 && qa.furnitures[0].y===90")
        assert not errors,errors
        print("R01 conflict: stale edit rejected, two fresh names and outlines, no stale undo",flush=True)
        print("V03 keyboard, names, focus, 1cm, 10cm, two undo operations",flush=True)
    except Exception:
        capture(p,folder,f"failed-key")
        print(p.locator("body").inner_text()[:250],errors,p.evaluate("qa.log.length"),flush=True)
        raise
    finally:
        p.close()


def overlapping(browser, dist, folder, width):
    sample=json.loads(SAMPLE.read_text(encoding="utf-8"))
    plan=sample["plan"]
    plan["items"]=[]
    plan["furnitures"]=[dict(plan["furnitures"][1],name="底柜",id=601),
                         dict(plan["furnitures"][1],name="顶柜",id=602,x=131)]
    plan["rooms"].append(dict(plan["rooms"][0], id=603,name="叠放房",
                               geometry=json.dumps([dict(x=x,y=y) for x,y in [(300,100),(450,100),(450,300),(300,300)]])))
    errors=[]
    p=mount(browser,dist,width,844,errors,sample=sample)
    def tap(x,y):
        a,b=p.locator('.fp-room').first.evaluate("""(n,v)=>{
          const p=new DOMPoint(...v).matrixTransform(n.getScreenCTM());return [p.x,p.y]
        }""",[x,y])
        if width<800:p.touchscreen.tap(a,b)
        else:p.mouse.click(a,b)
    try:
        p.locator('.fp-edit-btn').first.click()
        p.locator('.fp-edit-strip').wait_for()
        p.wait_for_timeout(450)
        tap(378,210)
        choices=p.locator('.snap-choices .targets button')
        expect(choices).to_have_count(2,timeout=6000)
        expect(choices.filter(has_text='叠放房')).to_contain_text('3.00 m²')
        p.keyboard.press('Escape')
        expect(choices).to_have_count(0)
        expect(p.locator('.plan-inspect')).to_have_count(0)
        tap(213,207)
        expect(choices).to_have_count(2)
        expect(choices.first).to_contain_text('餐厨区')
        capture(p,folder,f'overlapping-{width}')
        choices.filter(has_text='底柜').click()
        expect(p.locator('.fp-furn[data-furn="601"]')).to_have_attribute('aria-pressed','true')
        expect(p.locator('.plan-inspect')).to_contain_text('底柜')
        assert p.evaluate('qa.log.length')==0 and not errors,errors
        print("F01 · overlapping",width,"2 rooms, 2 cabinets, choose underlying id 601, no writes",flush=True)
    except Exception:
        capture(p,folder,f'failed-overlap-{width}')
        print(p.locator('body').inner_text()[:230],errors,flush=True)
        raise
    finally:
        p.close()


def native_canvas(browser, folder):
    """Run the same offline document assembled by the Swift and Kotlin hosts."""
    src = ui.FRONTEND / "src/views/item"
    modules = []
    for stem in ("roomDesign", "scene/shaders", "scene/snapshot", "scene/geometry", "scene/renderer"):
        lines = (src / (stem + ".js")).read_text(encoding="utf-8").splitlines()
        modules.append("\n".join(line for line in lines if not line.lstrip().startswith("import ")))
    template = (src / "scene/native.html").read_text(encoding="utf-8")
    page = browser.new_page(viewport={"width": 389, "height": 520}, has_touch=True, is_mobile=True,
                            reduced_motion="reduce")
    traffic, errors = [], []
    page.route("**/*", lambda route: route.abort())
    page.on("request", lambda request: traffic.append(request.url))
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.set_default_timeout(45000)

    def send(action, **data):
        payload = base64.b64encode(json.dumps(data, ensure_ascii=False).encode()).decode("ascii")
        assert page.evaluate("([key,value])=>planFrame(key,value)", [action, payload]), action

    def receive(label, expected):
        # Android 和 iOS 均由可读标题唤醒，再一次读取本批事件。标题和焦点不能泄漏内部协议。
        expect(page).to_have_title(re.compile(r"^(户型图 · )?" + label + "$"), timeout=30000)
        assert page.evaluate("window.takePlanEvents()") == expected
        assert page.evaluate("window.takePlanEvents()") == []
        assert not re.search(r"plan/|[0-9]{6,}", page.title())

    def project(row, keys):
        # ID values travel as strings in both native apps, including values beyond Number.MAX_SAFE_INTEGER.
        return {key: str(2**53 + row[key]) if key in ("id", "roomId") else row[key]
                for key in keys.split() if key in row}

    try:
        page.set_content(template.replace("// IHOMY_MODULES", "\n".join(modules)))
        page.wait_for_function("() => !!window.planFrame")
        data = json.loads(SAMPLE.read_text(encoding="utf-8"))
        plan = data["plan"]
        layout = dict(floor=plan["floor"], scale=plan["scale"],
                      rooms=[project(row, "id geometry design") for row in plan["rooms"]],
                      furnitures=[project(row, "id roomId x y w h rotation type") for row in plan["furnitures"]])
        devices = [project(row, "id roomId domain x y height available state attributes")
                   for row in data["devices"]]
        send("load", **layout)
        page.locator("#ready").wait_for(state="hidden")
        receive("立体户型图已就绪", ["ready/0"])
        assert page.locator("canvas").bounding_box()["height"] == 520
        canvas = page.locator("canvas")
        expect(canvas).to_have_accessible_name("立体户型图，单指旋转，双指缩放")
        canvas.focus()
        expect(canvas).to_be_focused()
        send("state", devices=devices, pins=True)
        markers = page.locator(".marker:visible")
        expect(markers).to_have_count(7, timeout=30000)
        first = devices[0]
        point = markers.first.bounding_box()
        markers.first.tap()
        device_event = f"device/{first['id']}"
        receive("已选择设备", [device_event])
        # 快速连点时浏览器可合并标题通知。整批读取应保序，同一标记再点也能唤醒。
        previous = page.title()
        markers.first.evaluate("(node) => { node.click(); node.click() }")
        receive("已选择设备", [device_event, device_event])
        assert previous != page.title()
        send("state", devices=devices, focus=first["id"], room=first["roomId"])
        expect(markers).to_have_text(["1"])
        send("state", devices=devices)
        x, y = (point["x"] + point["width"]/2, point["y"] + point["height"]/2)
        page.touchscreen.tap(x, y)
        receive("已选择房间", [f"room/{first['roomId']}"])
        chosen = page.title()
        send("state", devices=devices, locked=True)
        page.touchscreen.tap(x, y)
        assert page.title() == chosen
        assert page.evaluate("window.takePlanEvents()") == []
        expect(canvas).to_have_accessible_name("立体户型图，视角已锁定")
        send("load", **layout)
        page.locator("#ready").wait_for(state="hidden")
        receive("立体户型图已就绪", ["ready/0"])
        send("state", devices=devices, pins=True, night=True)
        expect(markers).to_have_count(7, timeout=30000)
        expect(canvas).to_have_accessible_name("立体户型图，单指旋转，双指缩放")
        capture(page, folder, "native-device")
        desk = next(v for v in layout["furnitures"] if v["type"] == "书桌")
        send("state", devices=devices, pins=True, night=True,
             spot=dict(level="point", x=desk["x"]+12, y=desk["y"]+18,
                       roomId=desk["roomId"], furnitureId=desk["id"]))
        page.locator("#pin").wait_for()
        expect(markers).to_have_count(0)
        page.set_viewport_size({"width": 700, "height": 324})
        page.wait_for_function("() => document.querySelector('canvas').clientHeight === 324")
        capture(page, folder, "native-spot")
        send("state", devices=devices)
        send("reset")
        page.locator("#pin").wait_for(state="hidden")
        assert not page.evaluate("planFrame('dispose')")
        assert not page.evaluate("window.sceneFailed")
        # 单独拒绝 WebGL2。失效画布不能再报告首帧，恢复环境后新模型应正常就绪。
        page.goto("about:blank")
        page.set_content(template.replace("// IHOMY_MODULES", "\n".join(modules)))
        page.wait_for_function("() => !!window.planFrame")
        page.evaluate("""() => {
            const original = HTMLCanvasElement.prototype.getContext
            window.restoreGraphics = () => { HTMLCanvasElement.prototype.getContext = original }
            HTMLCanvasElement.prototype.getContext = function(kind, ...args) {
                return kind === 'webgl2' ? null : original.call(this, kind, ...args)
            }
        }""")
        payload = base64.b64encode(json.dumps(layout, ensure_ascii=False).encode()).decode("ascii")
        assert not page.evaluate("raw => planFrame('load', raw)", payload)
        receive("正在切换简化实景", ["fault/0"])
        assert page.evaluate("window.sceneFailed")
        expect(page.locator("#pin")).to_be_hidden()
        expect(page.locator(".marker")).to_have_count(0)
        page.evaluate("() => restoreGraphics()")
        send("load", **layout)
        receive("立体户型图已就绪", ["ready/0"])
        assert not page.evaluate("window.sceneFailed")
        # 用两行尖锐图案模拟局部边缘，其余采样保持真实。切换日夜后再注入整幅杂点。
        page.evaluate("""() => {
            const real = WebGL2RenderingContext.prototype.readPixels
            window.probe = { lines: 0, broken: false }
            WebGL2RenderingContext.prototype.readPixels = function(...args) {
                if (args[2] <= 1 || args[3] !== 1) return real.apply(this, args)
                window.probe.lines++
                if (!window.probe.broken && window.probe.lines > 2) return real.apply(this, args)
                const output = args[6]
                for (let i=0; i<output.length; i+=4) output.fill((i/4) % 2 ? 48 : 214, i, i+4)
            }
        }""")
        send("state", devices=devices, night=True)
        page.wait_for_function("() => probe.lines === 5")
        assert not page.evaluate("window.sceneFailed")
        send("left")
        page.wait_for_timeout(400)
        assert page.evaluate("probe.lines") == 5
        page.evaluate("() => { probe.broken = true }")
        send("state", devices=[], night=True, spot=dict(level="point", x=desk["x"]+12, y=desk["y"]+18,
                                                      roomId=desk["roomId"], furnitureId=desk["id"]))
        receive("正在切换简化实景", ["fault/0"])
        assert page.evaluate("window.sceneFailed")
        expect(page.locator("#pin")).to_be_hidden()
        expect(page.locator(".marker")).to_have_count(0)
        assert not page.evaluate("planFrame('dispose')")
        assert not traffic and not errors, (traffic, errors)
        print("R04 · H01 · H04 · native canvas, exact IDs, room and device picks, resize, isolated pin, no network",
              flush=True)
    finally:
        page.close()


def run(output):
    with TemporaryDirectory(prefix="item-scene-",dir=ui.FRONTEND) as folder:
        dist=ui.build_page(Path(folder))
        with sync_playwright() as pw:
            browser=pw.chromium.launch(args=["--enable-unsafe-swiftshader"])
            try:
                for width in (390, 1280):
                    drawing(browser,dist,output,width)
                    junction(browser,dist,output,width)
                    switching(browser,dist,output,width)
                    overlapping(browser,dist,output,width)
                for width in (320,390):
                    states(browser,dist,output,width)
                    many_levels(browser,dist,output,width)
                native_canvas(browser, output)
                keyboard(browser,dist,output)
                notch(browser,dist,output)
                polygon(browser,dist,output)
                resilience(browser,dist,output)
                matrix(browser,dist,output)
                scene(browser,dist,output,1440,900)
                scene(browser,dist,output,390,844)
                scene(browser,dist,output,375,812,fallback=True)
            finally: browser.close()


if __name__=="__main__":
    parser=ArgumentParser()
    parser.add_argument("--output",type=Path)
    run(parser.parse_args().output)
