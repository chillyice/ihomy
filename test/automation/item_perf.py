"""Reproduce the floor plan and finder benchmarks in an isolated Chromium page."""
from argparse import ArgumentParser
import json
import math
from pathlib import Path
from tempfile import TemporaryDirectory

from playwright.sync_api import sync_playwright

import floor_plan_ui as ui


# Same physical scale, point population, keywords and network delay for both revisions.
SEED = """
window.qaSetup=qa=>{
 const {rooms,furnitures}=qa
 const bx=6,by=5
 rooms.length=furnitures.length=0
 for(let idx=0;idx<bx*by;idx++){
  const x=(idx%bx)*540,y=Math.floor(idx/bx)*440
  const room={id:11+idx,name:'房间'+(idx+1),houseId:1,floor:1,familyId:3,geometry:JSON.stringify([{x,y},{x:x+500,y},{x:x+500,y:y+400},{x,y:y+400}])}
  rooms.push(room)
  for(let j=0;j<5;j++){
   furnitures.push({id:41+idx*5+j,roomId:room.id,name:'木柜'+j,x:x+12+j*96,y:y+28,w:84,h:60,type:'柜子',familyId:3})
  }
 }
 for(let i=0;i<1000;i++){
  const j=i%furnitures.length,f=furnitures[j],room=rooms[Math.floor(j/5)]
  qa.items.push({id:i+2000,houseId:1,furnitureId:f.id,familyId:3,name:(i%37===0?'钥匙':'物品')+(i+1),type:'OTHER',markSource:'MANUAL',locationVersion:0,relX:.2+(i%6)*.1,relY:.5,position:'第一层'})
 }
 qa.gets=[]
 qa.list=async kw=>{
   if(kw)await new Promise(r=>setTimeout(r,100))
   return qa.items.filter(i=>!kw||i.name.includes(kw)).map(item=>{
     const f=furnitures.find(v=>v.id===item.furnitureId)
     return {...item,furniture_id:f.id,furniture_name:f.name,room_id:f.roomId,floor:1,
       room_name:rooms.find(r=>r.id===f.roomId).name,can_edit:1,can_map:1,
       location_level:'point',house_id:1,house_name:qa.houses[0].name,rel_x:item.relX,
       rel_y:item.relY,mark_source:item.markSource}
   })
 }
}
"""

# Dispatch pointer moves in the renderer to exclude host-to-browser round trips.
# Measure actual frame spacing independently of the JS handler duration.
DRAG = """async length=>{
 const next=()=>new Promise(r=>requestAnimationFrame(r))
 const rooms=[...document.querySelectorAll('.fp-room')]
 const selected=rooms[14]
 if(!selected)throw Error('missing room '+rooms.length)
 const box=selected.getBoundingClientRect()
 const svg=selected.ownerSVGElement
 const start={x:box.x+.5*box.width,y:box.y+.62*box.height}
 const type=innerWidth<600?'touch':'mouse'
 const id=type==='touch'?6:1
 let last
 const move=(kind,x,y)=>{
  const t=performance.now()
  const e=new PointerEvent(kind,{bubbles:true,cancelable:true,isPrimary:true,pointerType:type,pointerId:id,
     button:kind==='pointermove'?-1:0,buttons:kind==='pointerup'?0:1,clientX:x,clientY:y})
  ;(kind==='pointerdown'?selected:svg).dispatchEvent(e)
  return performance.now()-t
 }
 const baseline=[]
 let prior=await next()
 for(let n=0;n<40;n++){let now=await next();baseline.push(now-prior);prior=now}
 const original=selected.getAttribute('points')
 const lastWrite=qa.log.length
 move('pointerdown',start.x,start.y)
 const begin=await next()
 last=begin
 // Keep the first 200 ms too. A single stall at the start can disappear in a 20 s percentile.
 const times=[],cost=[],startup=[],allFrames=[]
 let changed=0
 const amplitude=Math.max(9,Math.min(18,box.width*.3))
 let x=0,y=0
 do{
  const time=await next(),step=time-begin
  if(last){
   allFrames.push(time-last)
   if(last-begin<200)startup.push(time-last)
   if(step>200)times.push(time-last)
  }
  x=start.x+amplitude*(.23+Math.sin(step/920)*.77)
  y=start.y+amplitude*.72*Math.cos(step/1000)
  cost.push(move('pointermove',x,y))
  if(selected.getAttribute('points')!==original||selected.parentNode.getAttribute('transform')||selected.parentNode.style.transform)changed++
  last=time
 }while(last-begin<length)
 const writing=qa.log.length-lastWrite
 move('pointermove',start.x-10,start.y)
 move('pointerup',start.x-10,start.y)
 await new Promise(r=>setTimeout(r,620))
 return {times,cost,baseline,startup,allFrames,changed,writing,elapsed:last-begin,writes:qa.log.slice(lastWrite).map(z=>z.path),count:rooms.length,box:[box.width,box.height],
    buttons:[...document.querySelectorAll('.el-message-box__btns button,.el-dialog__footer button')].filter(e=>e.getClientRects().length).map(e=>e.innerText)}
}"""

QUERY = """async kw=>{
 const after=()=>new Promise(resolve=>requestAnimationFrame(resolve))
 const input=document.querySelector('.fp-search input')
 input.focus()
 input.value=kw
 input.dispatchEvent(new Event('input',{bubbles:true}))
 await after()
 const t=performance.now()
 const prev=qa.gets.length
 input.dispatchEvent(new KeyboardEvent('keyup',{key:'Enter',bubbles:true,code:'Enter'}))
 await after()
 let first
 while(performance.now()-t<5000){
  await after()
  first=[...document.querySelectorAll('.search-summary article,.fp-result-name,.fp-result,.item-result-row,.finder-hit')].find(e=>e.textContent.includes(kw)&&e.getClientRects().length)
  if(first)break
 }
 await after()
 return {dt:performance.now()-t,first:first?.innerText?.slice(0,20),paths:qa.gets.slice(prev)}
}"""
TERMS = ["钥匙", "物品158", "物品99", "物品825", "物品687", "物品401"]


def summary(values):
    ordered = sorted(values)
    assert ordered, "No usable samples"
    stats = {"median": 0.5, "p95": 0.95, "p99": 0.99, "max": 1.0}
    return {key: round(ordered[math.ceil(q * len(ordered)) - 1], 2)
            for key, q in stats.items()} | {"samples": len(ordered)}


def mount(page, frontend, dist, width, height, path="/item"):
    mode = "mobile-sub-content" if width < 769 else "gc-main"
    page.set_default_timeout(30000)
    ui.offline_page(page, f'<html class="theme-warm"><head>'
                     '<meta name="viewport" content="width=device-width, initial-scale=1"></head><body>'
                     f'<main id="app" class="{mode}" style="height:{height - 24}px"></main></body></html>')
    page.evaluate("path=>{window.qaPath=path;window.qaLang='zh';window.process={env:{NODE_ENV:'production'}}}", path)
    page.evaluate("()=>{" + SEED + "}")
    ui.load_assets(page, dist, frontend)
    page.locator(".fp-topbar").first.wait_for()
    assert page.evaluate("()=>[qa.rooms.length, qa.furnitures.length, qa.items.length]") == [30, 150, 1000]


def drag(page, output, seconds):
    page.locator(".fp-edit-btn").click()
    page.locator(".fp-edit-strip").wait_for()
    page.wait_for_timeout(860)
    page.screenshot(path=output)
    data = page.evaluate(DRAG, seconds * 1000)
    output.with_suffix(".samples.json").write_text(json.dumps(data),encoding="utf-8")
    for name in ("baseline", "times", "cost", "startup", "allFrames"):
        data[name] = summary(data[name])
    if data["buttons"]:
        page.locator(".el-message-box__btns button:visible").last.click(timeout=5500)
        page.wait_for_timeout(450)
    data["writes_final"] = page.evaluate("()=>qa.log.map(z=>z.path)")
    assert data["writing"] == 0 and data["changed"] > 0, data
    assert data["writes_final"] == ["/item/floor-plan/geometry"], data
    return data


def search(page, term):
    page.wait_for_timeout(200)
    row = []
    for warm in (False, True):
        if warm:
            query = page.locator(".fp-search input")
            query.fill("")
            query.press("Enter")
            page.wait_for_timeout(170)
            assert not page.locator(".search-summary article,.fp-result-name").count()
        data = page.evaluate(QUERY, term)
        assert data.get("first") and "/item/list" in data["paths"], (term, data)
        row.append(data["dt"])
        assert data["paths"].count("/item/list") == 1, data
    return row


def run(frontend, output, seconds, queries):
    output.mkdir(parents=True, exist_ok=True)

    def save(name, value):
        (output / (name + ".json")).write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding="utf-8")
        print(name, {k: v for k, v in value.items() if isinstance(v, dict)}, flush=True)

    with TemporaryDirectory(prefix="item-perf-", dir=frontend) as folder:
        dist = ui.build_page(Path(folder), frontend)
        with sync_playwright() as pw:
            browser = pw.chromium.launch()
            errors = []

            def open_page(width, height, path="/item"):
                page = browser.new_page(viewport={"width": width, "height": height}, has_touch=True,
                                        reduced_motion="reduce")
                page.on("pageerror", lambda exc: errors.append(str(exc)))
                mount(page, frontend, dist, width, height, path)
                return page

            try:
                for width, height in ((1280, 800), (390, 844)):
                    page = open_page(width, height)
                    data = drag(page, output / f"pressure-{width}.png", seconds)
                    save(f"drag{width}", data)
                    page.context.close()
                rows = []
                for i in range(queries):
                    page = open_page(1280, 800, "/item?focus=search")
                    rows.append(search(page, TERMS[i % len(TERMS)]))
                    page.context.close()
                save("query", {"cold": summary([r[0] for r in rows]), "warm": summary([r[1] for r in rows]),
                               "sample_ms": rows, "rtt": 100, "series": TERMS, "list_requests": 2*len(rows)})
                assert not errors, errors[:2]
            finally:
                browser.close()


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--frontend", type=Path, default=ui.FRONTEND)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--seconds", type=int, default=20)
    parser.add_argument("--queries", type=int, default=30)
    args = parser.parse_args()
    if args.seconds < 1 or args.queries < 1:
        parser.error("--seconds and --queries must be positive")
    run(args.frontend.resolve(strict=True), args.output, args.seconds, args.queries)
