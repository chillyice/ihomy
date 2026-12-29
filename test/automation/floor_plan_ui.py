"""Run the real item page in a browser with an isolated, in-memory transport."""
from argparse import ArgumentParser
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
import json

from playwright.sync_api import sync_playwright, expect

FRONTEND = Path(__file__).resolve().parents[2] / "frontend"

BUILD = """
import { build } from 'vite'
import vue from '@vitejs/plugin-vue'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
const here = fileURLToPath(new URL('.',import.meta.url))
const alias = Object.fromEntries(['api/request','utils/appBack','stores/user','stores/theme'].map(k=>['@/'+k,resolve(here,'transport.js')]))
await build({
  configFile:false, publicDir:false,
  plugins:[vue()],
  resolve:{alias:{...alias,'@':resolve('src')}},
  define:{'process.env.NODE_ENV':'"production"',__APP_VERSION__:'"qa"'},
  build:{outDir:resolve(here,'dist'),emptyOutDir:false,minify:false,
    rollupOptions:{external:['vue','element-plus','pdfjs-dist','pdfjs-dist/build/pdf.worker.min.mjs?url'],
      output:{globals:{vue:'Vue','element-plus':'ElementPlus'}}},
    lib:{entry:resolve(here,'page.js'),name:'floorTest',formats:['iife'],fileName:()=> 'page.js',cssFileName:'page'}}
})
"""

ENTRY = """
import { createApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import zh from '@/i18n/zh-CN'
import en from '@/i18n/en'
import Item from '@/views/item/Item.vue'
import { a11yClick } from '@/utils/a11y'
const router=createRouter({history:createMemoryHistory(),routes:[{path:'/item', component:Item}]})
const app=createApp(Item)
app.use(createPinia()).use(router).use(createI18n({legacy:false,locale:window.qaLang,messages:{en,zh}}))
app.use(window.ElementPlus)
app.directive('a11y-click',a11yClick)
window.qaRouter=router
router.push(window.qaPath||'/item').then(()=>app.mount('#app'))
"""

TRANSPORT = """
export const useThemeStore=()=>({theme:'warm'})
export const useUserStore=()=>window.qaUser||({isLoggedIn:!window.qaGuest,isGuest:!!window.qaGuest,userId:2,familyId:3,
  userInfo:window.qaGuest?null:{id:2,familyId:3},hasPerm:()=>true})
export const navigateBack=r=>r.back()
const room={id:11,houseId:1,floor:1,name:'书房',note:'原始备注',geometry:null}
const rooms=[room,{...room,id:12,name:'卧室',floor:2,geometry:JSON.stringify([{x:0,y:0},{x:500,y:0},{x:500,y:400},{x:0,y:400}])}]
const furnitures=[{id:21,name:'书桌',roomId:12,x:75,y:90,w:100,h:50,type:'书桌'}]
const houses=[{id:1,familyId:3,name:'我的家',planVersion:0,floorPlans:JSON.stringify({1:{scale:100},2:{scale:100}})}]
const find=(list,id)=>list.find(r=>r.id===Number(id))
const qa=window.qa={houses,rooms,furnitures,items:[],log:[],reject:null,failRead:false,receipts:{},previews:[]}
window.qaSetup?.(qa)
const reject=()=>{throw Object.assign(Error('rejected'),{code:qa.rejectCode||400})}
function saved(body,id){
 const planVersion=++houses[0].planVersion
 qa.receipts[body.requestId]={requestId:body.requestId,status:'SAVED',resultId:id,planVersion}
 if(qa.anotherWriter){
   qa.anotherWriter=false
   furnitures[0].note='Changed on another device'
   houses[0].planVersion++
 }
}
const copy=data=>JSON.parse(JSON.stringify(data))
export default {
  async get(path,{params,signal}={}){
    if(window.qaRequest)return window.qaRequest("GET",path,params,signal)
    qa.gets?.push(path)
    if(path==='/iot/plan/watch')return new Promise(resolve=>{
      qa.activeWatch=(qa.activeWatch||0)+1
      qa.maxWatch=Math.max(qa.activeWatch,qa.maxWatch||0)
      function done(){
        clearTimeout(timer)
        signal?.removeEventListener('abort',done)
        qa.activeWatch--
        resolve(false)
      }
      const timer=setTimeout(done,10000)
      signal?.addEventListener('abort',done,{once:true})
    })
    if(path==='/iot/plan'&&qa.unreachable)throw Error('QA_NETWORK_UNREACHABLE')
    if(path==='/iot/plan')return copy({
      planVersion:houses[0].planVersion,link:qa.devices?'live':'disabled',stamp:'qa',devices:qa.devices||[],
      manage:false,control:!!qa.devices,scenes:qa.scenes||[]
    })
    if(window.qaGuest)qa.log.push({path,method:"GET"})
    if(path.startsWith('/item/operations/'))return copy(qa.receipts[path.split('/').pop()]||{})
    if(path==='/item/house/list')return copy(houses)
    if(path==='/item/list'){
      if(qa.list)return copy(await qa.list(params?.keyword))
      return copy(params?.keyword&&qa.matches?qa.matches:qa.items)
    }
    if(path==='/item/room/list')return copy(rooms)
    if(path==='/item/furniture/list')return copy(furnitures)
    if(path==='/item/floor-plan'){
      if(qa.failRead)throw Error('offline')
      if(qa.readPlan)return copy(await qa.readPlan(params))
      const layer=rooms.filter(r=>r.floor===params.floor)
      return copy({houseId:params.houseId,floor:params.floor,planVersion:houses[0].planVersion,
           capabilities:qa.capabilities||['ITEM_REQUEST_V1'],rooms:layer,furnitures:furnitures.filter(f=>layer.some(r=>r.id===f.roomId)),items:qa.items,scale:100,imageUrl:null})
    }
    return []
  },
  async post(path,body,options) {
    if(window.qaRequest)return window.qaRequest("POST",path,body,options?.signal)
    if(path.startsWith('/iot/plan/')){
      const row=find(qa.devices,path.split('/')[3])
      qa.log.push(copy({path,body}))
      if(path.endsWith('/command')){
        await new Promise(resolve=>setTimeout(resolve,qa.ackDelay ?? 200))
        row.state=body.service==='turn_on'?'on':'off'
      }
      return copy({...row,confirmed:true})
    }
    if(path==='/item/ai/put-preview'){
     qa.previews.push(copy(body))
     return {requiresConfirmation:true,plan:{name:"钥匙",furnitureId:21},matches:copy(qa.matches)}
   }
   if(path==='/item/floor-plan/preview'){
      qa.previews.push(copy(body))
      return {previewId:'verified',rooms:rooms.filter(r=>body.roomIds?.includes(r.id)),furnitureCount:1,itemCount:0,scatterCount:0}
    }
    qa.log.push(copy({path,body}))
    await new Promise(resolve=>setTimeout(resolve,150))
    if(qa.reject===path)reject()
    if(path!=='/item/room')throw Error(path)
    const created={id:rooms.length+11,...copy(body)}
    rooms.push(created)
    saved(body,created.id)
    if(qa.drop){qa.failRead=true;qa.drop=false;throw Error('response lost')}
    return copy(created)
  },
  async put(path,body){
    if(window.qaRequest)return window.qaRequest("PUT",path,body)
    qa.log.push(copy({path,body}))
    if(qa.reject===path)reject()
    if(path==='/item/floor-plan/geometry'){
      for(const row of body.rooms)Object.assign(find(rooms,row.id),row)
      for(const row of body.furnitures)Object.assign(find(furnitures,row.id),row)
    }else if(path==='/item/floor-plan/reshape'){
      const source=find(rooms,body.sources[0].id)
      Object.assign(source,body.targets[0])
      if(body.targets.length===2){
        rooms.push({...source,id:31,...body.targets[1]})
        for(const f of furnitures.filter(f=>f.roomId===source.id)){
          const poly=JSON.parse(source.geometry),xs=poly.map(p=>p.x)
          if(f.x+f.w/2<Math.min(...xs)||f.x+f.w/2>Math.max(...xs))f.roomId=31
        }
      } else {
        for(const f of furnitures.filter(f=>f.roomId===body.sources[1].id))f.roomId=source.id
        rooms.splice(rooms.indexOf(find(rooms,body.sources[1].id)),1)
      }
    }else if(path.startsWith('/item/furniture/')){
      Object.assign(find(furnitures,path.split('/')[3]),body)
    }else if(path.endsWith('/geometry')){
      find(rooms,path.split('/')[3]).geometry=body.geometry
    }else if(path.startsWith('/item/room/')){
      Object.assign(find(rooms,path.split('/')[3]),body)
    }else if(path.endsWith('/levels')){
      const config=JSON.parse(houses[0].floorPlans)
      if(body.action==='ADD')config[body.targetFloor]={scale:100}
      if(body.action==='PATCH')Object.assign(config[body.floor],body.patch)
      if(body.action==='ORDER')config.floorOrder=body.floorOrder
      houses[0].floorPlans=JSON.stringify(config)
    }else throw Error(path)
    saved(body)
  }
}
"""


def build_page(root, frontend=FRONTEND):
    for name, source in (("build.mjs", BUILD), ("page.js", ENTRY), ("transport.js", TRANSPORT)):
        (root / name).write_text(source, encoding="utf-8")
    subprocess.run(["node", str(root / "build.mjs")], cwd=frontend, check=True)
    return root / "dist"


def offline_page(page, html):
    # A non-opaque origin exercises the actual per-account storage path.
    # Fulfil the document in memory. All subresource traffic stays blocked.
    url = "https://plan-qa.invalid/"
    page.route("**/*", lambda route: route.fulfill(body=html, content_type="text/html; charset=utf-8")
               if route.request.url == url and route.request.resource_type == "document" else route.abort())
    page.goto(url)


def load_assets(page, dist, frontend=FRONTEND):
    for name in ("vue/dist/vue.global.prod.js", "element-plus/dist/index.full.min.js"):
        page.add_script_tag(path=frontend / "node_modules" / name)
    for name in ("node_modules/element-plus/dist/index.css", "node_modules/element-plus/theme-chalk/dark/css-vars.css",
                 "src/styles/main.css", "src/styles/device.css"):
        page.add_style_tag(path=frontend / name)
    page.add_style_tag(path=dist / "page.css")
    page.add_script_tag(path=dist / "page.js")


def mount(browser, dist, width, dark, lang, *, guest=False):
    page = browser.new_page(viewport={"width": width, "height": 780}, has_touch=True)
    page.set_default_timeout(9000)
    page.on("pageerror",lambda e: print("Browser error",str(e)[:800],flush=True))
    mode = "mobile-sub-content" if width < 769 else "gc-main"
    offline_page(page, f'<html class="theme-warm {"dark" if dark else ""}"><body>'
                     f'<main id="app" class="{mode}" style="height:760px"></main></body></html>')
    page.evaluate("lang=>{window.qaLang=lang;window.process={env:{NODE_ENV:'production'}}}", lang)
    if guest:
        page.evaluate("window.qaGuest=true;window.qaPath='/item?focus=search'")
    load_assets(page, dist)
    if guest:
        return page
    page.locator(".fp-edit-btn").click()
    expect(page.locator(".fp-edit-strip")).to_be_visible()
    return page


def save_view(page, output, label):
    if output:
        page.screenshot(path=output / f'{label}-{page.viewport_size["width"]}.png')


def draw_room(page, output):
    tap = page.touchscreen.tap if page.viewport_size["width"] < 769 else page.mouse.click
    page.locator('.draw-action[aria-keyshortcuts="P"]:visible').click()
    expect(page.locator(".fp-floors")).to_have_count(0)
    canvas = page.locator(".fp-svg").bounding_box()
    for x, y in ((.12, .2), (.86, .2), (.86, .73), (.12, .73)):
        tap(canvas["x"]+canvas["width"]*x,canvas["y"]+canvas["height"]*y)
    expect(page.locator(".finish-shape")).to_be_enabled()
    save_view(page,output,"draw")
    page.locator(".finish-shape").click()
    dialog = page.locator(".el-dialog:visible")
    expect(dialog.locator(".room-summary")).to_be_visible()
    dialog.locator(".room-summary button").click()
    expect(dialog).to_have_count(0)
    expect(page.locator(".draft-dot.first")).to_be_visible()
    page.locator(".finish-shape").click()
    expect(dialog.locator(".room-summary")).to_be_visible()
    name = dialog.locator(".el-form-item .el-input__inner:not([readonly])").first
    name.fill("会客厅")
    page.evaluate("qa.reject='/item/room'")
    confirm = dialog.locator(".el-dialog__footer .el-button--primary")
    confirm.click()
    expect(dialog.locator(".room-failure")).to_be_visible()
    expect(name).to_have_value("会客厅")
    lost=page.viewport_size["width"]==1200
    page.evaluate("lost=>{qa.reject=null;qa.drop=lost}",lost)
    confirm.dblclick()
    if lost:
        page.wait_for_function("() => qa.rooms.length===3")
        notice=page.locator(".write-notice")
        expect(notice).to_be_visible()
        expect(page.locator(".fp-edit-btn")).to_be_disabled()
        page.evaluate("qa.failRead=false")
        notice.locator("button").click()
        expect(notice).to_have_count(0)
        assert page.evaluate("qa.rooms.length===3 && Object.keys(qa.receipts).length===1")
    expect(dialog).to_have_count(0)
    expect(page.locator(".fp-room-label").filter(has_text="会客厅")).to_be_visible()
    calls = page.evaluate("qa.log")
    assert len(calls)==2 and all(r["path"]=="/item/room" for r in calls),calls
    assert len(json.loads(calls[-1]["body"]["geometry"])) == 4
    page.locator('.draw-action[aria-keyshortcuts="R"]:visible').click()
    bounds = page.locator(".fp-svg").bounding_box()
    page.mouse.move(bounds["x"]+40,bounds["y"]+40)
    page.mouse.down()
    page.mouse.move(bounds["x"]+150,bounds["y"]+170,steps=6)
    page.mouse.up()
    overlap=page.locator(".el-message-box:visible")
    expect(overlap).to_be_visible()
    assert page.evaluate("qa.log.length")==2
    overlap.locator(".el-button--primary").click()
    dialog.locator(".room-target").click()
    page.locator(".el-select-dropdown__item:visible").filter(has_text="书房").click()
    expect(dialog.locator(".room-help")).to_be_visible()
    save_view(page, output, "link")
    confirm.click()
    expect(dialog).to_have_count(0)
    assert page.evaluate("qa.rooms.length===3 && qa.rooms[0].note==='原始备注' && !!qa.rooms[0].geometry")


def close_inspector(page):
    close = page.locator(".plan-inspect header button:last-child")
    if close.count() and close.is_visible():
        close.click()
        expect(close).to_have_count(0)
        page.wait_for_timeout(200)


def check_gestures(page):
    # Chromium generates real touch pointer events. A second finger must cancel
    # the first drag without persisting the temporary offsets.
    cdp = page.context.new_cdp_session(page)
    def touch(kind, *points):
        cdp.send("Input.dispatchTouchEvent", {
            "type": "touch" + kind,
            "touchPoints": [{"x":x, "y":y, "id":i+1} for i,(x,y) in enumerate(points)],
        })

    room = page.locator(".fp-room").first
    initial = room.get_attribute("points")
    bounds = room.evaluate("el=>el.getBoundingClientRect().toJSON()")
    count = page.evaluate("qa.log.length")
    x = bounds["x"] + bounds["width"] * .65
    y = bounds["y"] + bounds["height"] * .65
    desk = page.locator(".fp-furn").first
    original_desk = desk.bounding_box()
    touch("Start", (x,y))
    touch("Move", (x+21,y+19))
    # A translated SVG layer must really move on screen. Checking an attribute
    # alone misses delayed CSS transitions and is tied to the rendering strategy.
    page.wait_for_function(
        """([x,y])=>{const b=document.querySelector('.fp-room').getBoundingClientRect()
        return Math.abs(b.x-x-21)<1 && Math.abs(b.y-y-19)<1}""",
        arg=[bounds["x"], bounds["y"]])
    for key, delta in (("x",21),("y",19)):
        assert abs(desk.bounding_box()[key] - original_desk[key] - delta) < 1
    assert page.evaluate("qa.log.length") == count
    touch("Start", (x+21,y+19), (x-60,y-60))
    touch("Move", (x+22,y+20), (x-72,y-72))
    touch("End")
    expect(room).to_have_attribute("points", initial)
    assert room.evaluate("el=>!el.parentElement.style.transform")
    assert page.evaluate("qa.log.length") == count
    page.locator(".edit-fit:not(.manage-levels)").click()
    page.wait_for_timeout(500)

    bounds = room.evaluate("el=>el.getBoundingClientRect().toJSON()")
    x = bounds["x"] + bounds["width"] / 2
    y = bounds["y"]
    old = page.evaluate("qa.rooms[1].geometry")
    touch("Start", (x,y))
    touch("Move", (x,y+24))
    touch("End")
    page.wait_for_function("old=>qa.rooms[1].geometry!==old",arg=old)
    edited = json.loads(page.evaluate("qa.rooms[1].geometry"))
    before = json.loads(old)
    assert edited[0]["y"] > before[0]["y"] and edited[2]==before[2]
    assert not page.evaluate("qa.log.at(-1).body.furnitures")
    page.locator(".edit-actions button").nth(-2).click()
    page.wait_for_function("old=>qa.rooms[1].geometry===old",arg=old)
    cdp.detach()
    close_inspector(page)


def check_levels(page,output):
    page.locator(".manage-levels").click()
    dialog = page.locator(".el-dialog:visible")
    expect(dialog.locator(".level-line")).to_have_count(2)
    expect(dialog).to_be_visible()
    page.wait_for_timeout(400)
    save_view(page,output,"levels")
    page.evaluate("qa.reject='/item/house/1/levels'")
    dialog.locator(".level-new").click()
    expect(dialog.locator(".level-new")).to_be_enabled()
    expect(page.locator(".fp-level-picker")).to_contain_text("2F")
    expect(page.locator(".fp-room-label")).to_have_text("卧室")
    page.evaluate("qa.reject=null")
    dialog.locator(".level-new").click()
    expect(dialog).to_have_count(0)
    expect(page.locator(".fp-level-picker")).to_contain_text("3F")
    expect(page.locator(".fp-room")).to_have_count(0)


def check_length(page):
    before=page.evaluate("qa.rooms[1].geometry")
    expect(page.locator(".fp-main")).not_to_have_attribute("inert","")
    dim=page.locator(".fp-dim-editable").first
    if page.viewport_size["width"]<769:
        dim.tap()
    else:
        dim.click()
    prompt=page.locator(".plan-inspect")
    field=prompt.locator("#edit-wall")
    field.fill("-1")
    expect(prompt.locator("button[type=submit]")).to_be_disabled()
    expect(prompt.locator(".prop-alert").first).to_be_visible()
    field.fill("6")
    expect(page.locator(".active-length")).to_have_text("6.00 m")
    assert page.evaluate("qa.rooms[1].geometry") == before
    prompt.locator("button[type=submit]").click()
    page.wait_for_function("() => JSON.parse(qa.rooms[1].geometry)[1].x===600")
    assert [pt["x"] for pt in json.loads(page.evaluate("qa.rooms[1].geometry"))]==[0,600,600,0]
    page.locator(".edit-actions button").nth(-2).click()
    page.wait_for_function("old=>qa.rooms[1].geometry===old",arg=before)
    close_inspector(page)


def check_reshape(page,output):
    # Draw a vertical split across the bedroom, then merge the same wall.
    def boundary(x,y):
        page.mouse.move(x,y,steps=6)
        page.mouse.click(x,y)
    room=page.locator(".fp-room").first
    bounds=room.bounding_box()
    count=page.evaluate("qa.log.length")
    x=bounds["x"]+bounds["width"]*.56
    top=bounds["y"]+2
    bottom=bounds["y"]+bounds["height"]-2
    def split():
        boundary(x,top)
        boundary(x,bottom)
    page.locator(".fp-tool-ico").first.click()
    split()
    dialog=page.locator(".el-dialog:visible")
    expect(dialog.locator(".reshape-row")).to_have_count(2)
    dialog.locator(".el-dialog__footer .el-button").first.click()
    expect(dialog).to_have_count(0)
    assert page.evaluate("qa.log.length")==count
    split()
    fields=dialog.locator(".reshape-row input")
    fields.first.fill("客房")
    fields.last.fill("衣帽间")
    expect(page.locator(".el-message")).to_have_count(0,timeout=9000)
    page.wait_for_timeout(450)
    save_view(page,output,"split")
    confirm=dialog.locator(".el-dialog__footer .el-button--primary")
    confirm.click()
    expect(page.locator(".fp-room")).to_have_count(2)
    assert page.evaluate("qa.log.length")==count+1
    call=page.evaluate("qa.log.at(-1)")
    assert call["path"]=="/item/floor-plan/reshape"
    assert call["body"]["sources"][0]["id"]==12
    assert [r["name"] for r in call["body"]["targets"]]==["客房","衣帽间"]
    expect(page.locator(".edit-actions button").nth(-2)).to_be_disabled()
    # Resizing the top of a shared wall must also move the bottom junction.
    origin=page.evaluate("qa.rooms.filter(r=>r.floor===2).map(r=>r.geometry)")
    def shared_wall():
        # The inspector changes the available viewport. Read the actual bounding boxes on each side.
        page.wait_for_timeout(350)
        points=page.locator(".fp-room").evaluate_all("""rs=>rs.map(r=>Array.from(r.points,p=>{
          const v=new DOMPoint(p.x,p.y).matrixTransform(r.getScreenCTM())
          return [v.x,v.y]
        }))""")
        a,b=points
        common=sorted([p for p in a if p in b],key=lambda p:p[1])
        assert len(common)==2,points
        return common[0][0],common[0][1],common[1][1]
    x,top,bottom=shared_wall()
    page.mouse.move(x,top,steps=6)
    page.mouse.down()
    page.mouse.move(x+18,top+14,steps=5)
    page.mouse.up()
    page.wait_for_function("() => qa.log.at(-1)?.body.rooms?.length===2")
    after=page.evaluate("qa.log.at(-1).body.rooms")
    a,b=[json.loads(r["geometry"]) for r in after]
    shared=[pt for pt in a if pt in b]
    assert len(shared)==2 and abs(shared[0]["x"]-shared[1]["x"])<0.001,after
    page.locator(".edit-actions button").nth(-2).click()
    page.wait_for_function("old=>qa.rooms.filter(r=>r.floor===2).every((r,i)=>r.geometry===old[i])",arg=origin)
    count+=2
    close_inspector(page)
    page.locator(".fp-tool-ico").nth(1).click()
    x,top,bottom=shared_wall()
    boundary(x,top+55)
    boundary(x,bottom-45)
    expect(dialog.locator(".reshape-row")).to_have_count(1)
    fields.first.fill("卧室")
    confirm.click()
    expect(page.locator(".fp-room")).to_have_count(1)
    assert page.evaluate("qa.log.length")==count+2
    assert page.evaluate("qa.log.at(-1).body.sources.length")==2


def check_pin_group(page, output):
    # A tap must not click a button on the newly opened sheet at the same pixel.
    count = page.evaluate("qa.log.length")
    page.locator(".fp-edit-btn").click()
    expect(page.locator(".fp-edit-strip")).to_have_count(0)
    synthetic = []
    page.on("console", lambda log: synthetic.append(log.text) if "Invalid prop" in log.text else None)
    page.evaluate("""() => {
      window.qa.accidental = []
      document.addEventListener('click',e=>{
        if(e.target.closest('.cabinet-rows')) qa.accidental.push(e.target.tagName)
      },true)
    }""")
    page.locator(".fp-furn").first.tap()
    rows = page.locator(".cabinet-rows li")
    expect(rows).to_have_count(3)
    assert page.evaluate("qa.accidental") == []
    page.locator(".cabinet-controls button").last.tap()
    checks = rows.locator(".el-checkbox")
    checks.first.tap()
    checks.last.tap()
    expect(rows.locator(".is-checked.el-checkbox")).to_have_count(2)
    assert not synthetic
    page.locator(".el-dialog:visible .el-dialog__headerbtn").last.tap()
    expect(rows).to_have_count(0)
    stack = page.locator(".location-point.is-stack")
    expect(stack.locator(".item-stack-label")).to_have_text("2")
    stack.locator(".item-stack").tap()
    expect(rows).to_have_count(2)
    save_view(page,output,"stack")
    rows.last.locator(".spot-link").tap()
    expect(page.locator(".fp-item-ping")).to_have_count(1)
    assert page.evaluate("qa.log.length") == count


def check_history(page, output):
    if page.viewport_size["width"] < 769:
        page.evaluate("""() => {
          qa.items = [0.08,0.10,0.91].map((x,i)=>({name:'Key '+i, id:50+i, markSource:'MANUAL',
            relX:x, relY:i<2 ? .14 : .89, furnitureId:21, locationVersion:0, can_edit:1}))
        }""")
    page.locator(".fp-level-picker").click()
    page.locator(".el-select-dropdown__item:visible").filter(has_text="2F").click()
    room = page.locator(".fp-room-label").filter(has_text="卧室")
    expect(room).to_be_visible()
    page.wait_for_timeout(650)
    expect(page.locator(".el-message")).to_have_count(0,timeout=9000)
    save_view(page,output,"edit")
    assert page.locator(".edit-actions").evaluate("e => e.scrollWidth <= e.clientWidth+1")
    if page.viewport_size["width"] < 769:
        check_gestures(page)
    check_length(page)
    def move():
        bounds = page.locator(".fp-room").first.bounding_box()
        x,y=bounds["x"]+bounds["width"]*.65,bounds["y"]+bounds["height"]*.65
        page.mouse.move(x, y)
        page.mouse.down()
        page.mouse.move(x+18,y+13,steps=5)
        page.mouse.up()
    old = page.evaluate("qa.rooms[1].geometry")
    move()
    page.wait_for_function("() => !!qa.log.at(-1)?.body.furnitures?.length")
    body=page.evaluate("qa.log.at(-1).body")
    assert body["floor"]==2 and body["houseId"]==1
    assert len(body["rooms"])==len(body["furnitures"])==1
    assert body["rooms"][0]["geometry"]!=old and body["furnitures"][0]["x"]!=75
    expect(page.locator(".fp-main")).not_to_have_attribute("inert","")
    page.keyboard.press("Control+z")
    page.wait_for_function("old=>qa.rooms[1].geometry===old && qa.furnitures[0].x===75",arg=old)
    page.keyboard.press("Control+Shift+z")
    page.wait_for_function("old=>qa.rooms[1].geometry!==old && qa.furnitures[0].x!==75",arg=old)
    # S10. A second device commits after the first transaction but before its readback.
    expect(page.locator(".edit-actions button").nth(-2)).to_be_enabled()
    version = page.evaluate("qa.anotherWriter=true;qa.houses[0].planVersion")
    page.keyboard.press("Control+z")
    page.wait_for_function("previous => qa.houses[0].planVersion === previous + 2", arg=version)
    expect(page.locator(".fp-main")).not_to_have_attribute("inert", "")
    expect(page.locator(".edit-actions button").nth(-2)).to_be_disabled()
    expect(page.locator(".edit-actions button").last).to_be_disabled()
    count = page.evaluate("qa.log.length")
    page.keyboard.press("Control+Shift+z")
    page.wait_for_timeout(220)
    assert page.evaluate("qa.log.length") == count
    assert page.evaluate("qa.furnitures[0].note") == "Changed on another device"
    page.evaluate("qa.reject='/item/floor-plan/geometry';qa.failRead=true")
    move()
    expect(page.locator(".fp-status[role=alert]")).to_be_visible()
    page.evaluate("qa.failRead=false;qa.reject=null")
    page.locator(".fp-status button").click()
    expect(room).to_be_visible()
    expect(page.locator(".edit-actions button").last).to_be_disabled()
    if page.viewport_size["width"] < 769:
        check_pin_group(page, output)
        page.locator(".fp-edit-btn").tap()
        expect(page.locator(".fp-edit-strip")).to_be_visible()


def check_registration(page, output):
    """S07 / S08 — selecting one of two items also narrows writable destinations."""
    page.locator(".fp-edit-btn").first.click()
    expect(page.locator(".fp-edit-strip")).to_have_count(0)
    page.evaluate("""async()=>{
      qa.matches=[{id:61,family_id:3,name:'钥匙',can_edit:1,location_version:0,position:'第一格'},
                  {id:62,family_id:7,name:'钥匙',can_edit:1,location_version:1,position:'第二格'}]
      await qaRouter.push('/item?focus=search')
    }""")
    text = page.locator(".fp-search input")
    text.fill("钥匙")
    text.press("Enter")
    expect(page.locator(".search-summary article")).to_have_count(2)
    before = page.evaluate("qa.log.length")
    page.locator(".result-register").click()
    dialog = page.locator(".el-dialog:visible").last
    expect(dialog.locator(".ai-voice-row button")).to_have_count(2)
    dialog.locator("textarea").fill("把钥匙放入书桌")
    button = dialog.locator(".el-dialog__footer button").last
    button.click()
    options = dialog.locator(".review-options label")
    expect(options).to_have_count(3)
    expect(dialog.locator(".ai-voice-row button")).to_have_count(1)
    expect(button).to_be_disabled()
    options.filter(has_text="第一格").click()
    expect(button).to_be_enabled()
    expect(dialog.locator(".location-picked")).to_contain_text("书桌")
    options.filter(has_text="第二格").click()
    expect(button).to_be_disabled()
    expect(dialog.locator(".location-picked")).to_have_count(0)
    save_view(page, output, "register")
    dialog.locator(".el-dialog__footer button").first.click()
    expect(dialog).to_be_hidden()
    assert page.evaluate("qa.log.length") == before


def check_guest(browser, dist, output):
    page = mount(browser, dist, 320, False, "zh", guest=True)
    try:
        start = page.locator(".fp-guest-start")
        expect(start).to_be_visible()
        assert "redirect=/item?focus=search" in start.get_attribute("href")
        expect(page.locator(".fp-topbar,.fp-list,.fp-main")).to_have_count(0)
        assert page.evaluate("qa.log") == []
        save_view(page, output, "guest")
    finally:
        page.close()


def run(output):
    if output:
        output.mkdir(parents=True,exist_ok=True)
    with TemporaryDirectory(prefix="item-ui-",dir=FRONTEND) as folder:
        dist = build_page(Path(folder))
        with sync_playwright() as pw:
            browser=pw.chromium.launch()
            check_guest(browser,dist,output)
            for width,dark,lang in [(375,True,"zh"),(1200,False,"zh"),(320,False,"en")]:
                page=mount(browser,dist,width,dark,lang)
                errors=[]
                page.on("pageerror",lambda e: errors.append(str(e)))
                try:
                    draw_room(page,output)
                    check_history(page,output)
                    if width==1200:
                        check_reshape(page,output)
                    check_levels(page,output)
                    if width==375:
                        check_registration(page, output)
                    assert not errors,errors
                    print("passed",width,lang)
                except Exception:
                    print(page.locator("body").inner_text()[:400])
                    print(page.evaluate("()=>[document.activeElement.tagName,document.activeElement.className,qa.log.at(-1),document.querySelectorAll('.el-overlay:not([style*=\"display: none\"]) [role=dialog]').length]"))
                    save_view(page,output,"failed")
                    raise
                finally:
                    page.close()


if __name__=="__main__":
    parser=ArgumentParser()
    parser.add_argument("--output",type=Path)
    run(parser.parse_args().output)
