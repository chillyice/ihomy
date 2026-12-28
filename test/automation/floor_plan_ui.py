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
router.push('/item').then(()=>app.mount('#app'))
"""

TRANSPORT = """
export const useThemeStore=()=>({theme:'warm'})
export const useUserStore=()=>({isLoggedIn:true,isGuest:false,userId:2,familyId:3,hasPerm:()=>true})
export const navigateBack=()=>{}
const room={id:11,houseId:1,floor:1,name:'书房',note:'原始备注',geometry:null}
const rooms=[room,{...room,id:12,name:'卧室',floor:2,geometry:JSON.stringify([{x:0,y:0},{x:500,y:0},{x:500,y:400},{x:0,y:400}])}]
const furnitures=[{id:21,name:'书桌',roomId:12,x:75,y:90,w:100,h:50,type:'书桌'}]
const houses=[{id:1,name:'我的家',floorPlans:JSON.stringify({1:{scale:100},2:{scale:100}})}]
const find=(list,id)=>list.find(r=>r.id===Number(id))
const qa=window.qa={rooms,furnitures,log:[],reject:null,failRead:false}
const copy=data=>JSON.parse(JSON.stringify(data))
export default {
  async get(path,{params}={}){
    if(path==='/item/house/list')return copy(houses)
    if(path==='/item/room/list')return copy(rooms)
    if(path==='/item/furniture/list')return copy(furnitures)
    if(path==='/item/floor-plan'){
      if(qa.failRead)throw Error('offline')
      return copy({rooms:rooms.filter(r=>r.floor===params.floor),furnitures:params.floor===2?furnitures:[],items:[],scale:100,imageUrl:null})
    }
    return []
  },
  async post(path,body) {
    qa.log.push(copy({path,body}))
    await new Promise(resolve=>setTimeout(resolve,150))
    if(qa.reject===path)throw Error('failed create')
    if(path!=='/item/room')throw Error(path)
    const created={id:rooms.length+11,...copy(body)}
    rooms.push(created)
    if(qa.drop)throw Error('response lost')
    return copy(created)
  },
  async put(path,body){
    qa.log.push(copy({path,body}))
    if(qa.reject===path)throw Error('failed save')
    if(path==='/item/floor-plan/geometry'){
      for(const row of body.rooms)Object.assign(find(rooms,row.id),row)
      for(const row of body.furnitures)Object.assign(find(furnitures,row.id),row)
    }else if(path==='/item/floor-plan/reshape'){
      const source=find(rooms,body.sources[0].id)
      Object.assign(source,body.targets[0])
      if(body.targets.length===2)rooms.push({...source,id:31,...body.targets[1]})
      else rooms.splice(rooms.indexOf(find(rooms,body.sources[1].id)),1)
    }else if(path.endsWith('/geometry')){
      find(rooms,path.split('/')[3]).geometry=body.geometry
    }else if(path.endsWith('/floor-plans')){
      houses[0].floorPlans=body.floorPlans
    }else throw Error(path)
  }
}
"""


def mount(browser, dist, width, dark, lang):
    page = browser.new_page(viewport={"width": width, "height": 780}, has_touch=True)
    page.set_default_timeout(15000)
    page.route("**/*", lambda route: route.abort())
    mode = "mobile-sub-content" if width < 769 else "gc-main"
    page.set_content(f'<html class="theme-warm {"dark" if dark else ""}"><body>'
                     f'<main id="app" class="{mode}" style="height:760px"></main></body></html>')
    page.evaluate("lang=>{window.qaLang=lang;window.process={env:{NODE_ENV:'production'}}}", lang)
    for name in ("vue/dist/vue.global.prod.js", "element-plus/dist/index.full.min.js"):
        page.add_script_tag(path=FRONTEND / "node_modules" / name)
    for name in ("node_modules/element-plus/dist/index.css", "node_modules/element-plus/theme-chalk/dark/css-vars.css",
                 "src/styles/main.css", "src/styles/device.css"):
        page.add_style_tag(path=FRONTEND / name)
    page.add_style_tag(path=dist / "page.css")
    page.add_script_tag(path=dist / "page.js")
    page.locator(".fp-edit-btn").click()
    expect(page.locator(".fp-edit-strip")).to_be_visible()
    return page


def save_view(page, output, label):
    if output:
        page.screenshot(path=output / f'{label}-{page.viewport_size["width"]}.png')


def draw_room(page, output):
    tap = page.touchscreen.tap if page.viewport_size["width"] < 769 else page.mouse.click
    page.locator(".edit-actions button").nth(2).click()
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
    name = dialog.locator(".el-form-item .el-input__inner").first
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
        expect(dialog.locator(".room-failure")).to_be_visible()
        page.evaluate("qa.failRead=true")
        confirm.click()
        expect(dialog.locator(".room-failure")).to_be_visible()
        page.evaluate("qa.failRead=false")
        name.press("Enter")
    expect(dialog).to_have_count(0)
    expect(page.locator(".fp-room-label").filter(has_text="会客厅")).to_be_visible()
    calls = page.evaluate("qa.log")
    assert len(calls)==2 and all(r["path"]=="/item/room" for r in calls),calls
    assert len(json.loads(calls[-1]["body"]["geometry"])) == 4
    page.locator(".edit-actions button").nth(1).click()
    bounds = page.locator(".fp-svg").bounding_box()
    page.mouse.move(bounds["x"]+40,bounds["y"]+40)
    page.mouse.down()
    page.mouse.move(bounds["x"]+150,bounds["y"]+170,steps=6)
    page.mouse.up()
    dialog.locator(".room-target").click()
    page.locator(".el-select-dropdown__item:visible").filter(has_text="书房").click()
    expect(dialog.locator(".room-help")).to_be_visible()
    save_view(page, output, "link")
    confirm.click()
    expect(dialog).to_have_count(0)
    assert page.evaluate("qa.rooms.length===3 && qa.rooms[0].note==='原始备注' && !!qa.rooms[0].geometry")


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
    bounds = room.bounding_box()
    count = page.evaluate("qa.log.length")
    x = bounds["x"] + bounds["width"] * .65
    y = bounds["y"] + bounds["height"] * .65
    touch("Start", (x,y))
    touch("Move", (x+21,y+19))
    expect(room).not_to_have_attribute("points", initial)
    touch("Start", (x+21,y+19), (x-60,y-60))
    touch("Move", (x+22,y+20), (x-72,y-72))
    touch("End")
    expect(room).to_have_attribute("points", initial)
    assert page.evaluate("qa.log.length") == count
    page.locator(".edit-fit:not(.manage-levels)").click()
    page.wait_for_timeout(500)

    bounds = room.bounding_box()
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


def check_levels(page,output):
    page.locator(".manage-levels").click()
    dialog = page.locator(".el-dialog:visible")
    expect(dialog.locator(".level-line")).to_have_count(2)
    expect(dialog).to_be_visible()
    page.wait_for_timeout(400)
    save_view(page,output,"levels")
    page.evaluate("qa.reject='/item/house/1/floor-plans'")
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
    prompt=page.locator(".el-message-box:visible")
    field=prompt.locator("input")
    field.fill("-1")
    prompt.locator(".el-button--primary").click()
    expect(prompt.locator(".el-message-box__errormsg")).to_be_visible()
    field.fill("6")
    prompt.locator(".el-button--primary").click()
    expect(prompt).to_have_count(0)
    page.wait_for_function("() => JSON.parse(qa.rooms[1].geometry)[1].x===600")
    assert [pt["x"] for pt in json.loads(page.evaluate("qa.rooms[1].geometry"))]==[0,600,600,0]
    page.locator(".edit-actions button").nth(-2).click()
    page.wait_for_function("old=>qa.rooms[1].geometry===old",arg=before)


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
    page.locator(".fp-tool-ico").nth(1).click()
    boundary(x,top+55)
    boundary(x,bottom-45)
    expect(dialog.locator(".reshape-row")).to_have_count(1)
    fields.first.fill("卧室")
    confirm.click()
    expect(page.locator(".fp-room")).to_have_count(1)
    assert page.evaluate("qa.log.length")==count+2
    assert page.evaluate("qa.log.at(-1).body.sources.length")==2


def check_history(page, output):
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
    page.keyboard.press("Control+z")
    page.wait_for_function("old=>qa.rooms[1].geometry===old && qa.furnitures[0].x===75",arg=old)
    page.keyboard.press("Control+Shift+z")
    page.wait_for_function("old=>qa.rooms[1].geometry!==old && qa.furnitures[0].x!==75",arg=old)
    page.evaluate("qa.reject='/item/floor-plan/geometry';qa.failRead=true")
    move()
    expect(page.locator(".fp-status[role=alert]")).to_be_visible()
    page.evaluate("qa.failRead=false;qa.reject=null")
    page.locator(".fp-status button").click()
    expect(room).to_be_visible()
    expect(page.locator(".edit-actions button").last).to_be_disabled()


def run(output):
    if output:
        output.mkdir(parents=True,exist_ok=True)
    with TemporaryDirectory(prefix="item-ui-",dir=FRONTEND) as folder:
        root=Path(folder)
        for name,source in (("build.mjs",BUILD),("page.js",ENTRY),("transport.js",TRANSPORT)):
            (root/name).write_text(source,encoding="utf-8")
        subprocess.run(["node",str(root/"build.mjs")],cwd=FRONTEND,check=True)
        with sync_playwright() as pw:
            browser=pw.chromium.launch()
            for width,dark,lang in [(375,True,"zh"),(1200,False,"zh"),(320,False,"en")]:
                page=mount(browser,root/"dist",width,dark,lang)
                errors=[]
                page.on("pageerror",lambda e: errors.append(str(e)))
                try:
                    draw_room(page,output)
                    check_history(page,output)
                    if width==1200:
                        check_reshape(page,output)
                    check_levels(page,output)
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
