"""Measure a locally rendered model under continuous pointer movement and repeated light updates.

Use the same Chromium channel as the floor-plan benchmark, or pass --channel msedge
to exercise the installed Edge graphics stack. The fixture never contacts a home.
"""
from argparse import ArgumentParser
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
from threading import Thread

from playwright.sync_api import sync_playwright
from item_perf import summary

STATIC = Path(__file__).resolve().parents[2] / "frontend/src/views/item"
SAMPLE = Path(__file__).parent / "fixtures/item_scene.json"


class LocalModules(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


SETUP = """async ({plan,devices,lite})=>{
  document.body.innerHTML='<canvas style="height:100vh;width:100vw"></canvas>'
  document.body.style.margin=0
  window.canvas=document.querySelector('canvas')
  window.ticks=[];window.hits=[];window.failure=null
  window.lights=devices.filter(x=>x.domain==='light')
  const start=performance.now()
  const {sceneSnapshot}=await import('./scene/snapshot.js')
  const {buildModel}=await import('./scene/geometry.js')
  const {createScene}=await import('./scene/renderer.js')
  const before=performance.now(),model=buildModel(sceneSnapshot(plan),lite)
  const built=performance.now()
  window.r=createScene(canvas,{lite,onFrame:f=>{
      ticks.push({t:performance.now(),fast:f.fast,spin:f.spin})
      if(window.readback) {
        window.readback=false
        window.proof=new Uint8Array(canvas.width*canvas.height*4)
        gl.readPixels(0,0,canvas.width,canvas.height,gl.RGBA,gl.UNSIGNED_BYTE,proof)
      }
    },
    onPick:id=>hits.push(id),onError:e=>window.failure=e.message})
  r.install(model);r.syncDevices(lights)
  canvas.addEventListener('pointerdown',e=>window.dragID=e.pointerId)
  const gl=canvas.getContext('webgl2')
  const ext=gl.getExtension('WEBGL_debug_renderer_info')
  return {renderer:ext?gl.getParameter(ext.UNMASKED_RENDERER_WEBGL):gl.getParameter(gl.RENDERER),
    rooms:plan.rooms.length,furniture:plan.furnitures.length,lights:lights.length,vertexCount:model.vertexCount,
    importMs:before-start,meshMs:built-before,start,userAgent:navigator.userAgent}
}"""

# Real pointerdown and pointerup around the JS loop. Deliver pointermove on each
# animation frame without Playwright or the OS adding a round trip to every frame.
ORBIT = """async seconds=>{
 const frame=()=>new Promise(r=>requestAnimationFrame(r))
 const intervals=[],first=await frame()
 let last=first
 ticks.length=0
 do{
   const t=await frame()
   intervals.push(t-last);last=t
   const x=(t-first)/1000
   canvas.dispatchEvent(new PointerEvent('pointermove',{pointerId:dragID,pointerType:'mouse',
     clientX:innerWidth/2+Math.min(280,innerWidth*.45)*Math.sin(2.4*x),
     clientY:innerHeight/2-55*Math.cos(1.7*x),buttons:1,bubbles:true}))
 }while(last-first<1000*seconds)
 await frame()
 return {intervals,frames:ticks.slice(),hits:hits.slice(),size:[canvas.width,canvas.height]}
}"""

TAPS = """async ()=>{
 const next=()=>new Promise(r=>requestAnimationFrame(r))
 const times=[]
 for(let i=0;i<16;i++){
   const index=i%4
   lights[index]={...lights[index],state:lights[index].state==='on'?'off':'on'}
   const start=performance.now(),n=ticks.length
   r.syncDevices(lights)
   do {await next()} while(n===ticks.length && !failure)
   await next()
   times.push(performance.now()-start)
 }
 return times
}"""


# Read the presented image in onFrame, synchronously before the browser discards
# the drawing buffer. A forced full redraw of the same view must agree.
CHECK = """async ()=>{
 const next=()=>new Promise(r=>requestAnimationFrame(r))
 async function capture(fn) {
   window.proof=null;window.readback=true
   fn()
   while (!proof && !failure) await next()
   if (failure) throw new Error(failure)
   return proof
 }
 const checks=[]
 for (let i=0;i<4;i++) {
   if (i===2) await capture(()=>r.action('night'))
   const original=lights[i]
   lights[i]={...original,state:original.state==='on'?'off':'on'}
   const partial=await capture(()=>r.syncDevices(lights))
   const entire=await capture(()=>r.repaint())
   let worst=0,changed=0
   for(let j=0;j<entire.length;j++) {
     const delta=Math.abs(entire[j]-partial[j])
     if (delta) changed++
     if (delta>worst) worst=delta
   }
   checks.push({index:i,maxDifference:worst,nonIdentical:changed})
 }
 const before=ticks.length
 r.syncDevices(lights.map(d=>({...d, updatedAt:'heartbeat'})))
 const synchronous=ticks.length===before+1
 await next()
 await next()
 return {checks,markerOnly:synchronous && ticks.length===before+1}
}"""


def measure(browser, origin, folder, seconds, w, h, lite):
    p = browser.new_page(viewport=dict(width=w, height=h), reduced_motion="reduce")
    errors = []
    p.set_default_timeout(120000)
    p.on("pageerror", lambda e: errors.append(str(e)))
    try:
        p.goto(origin)
        result = p.evaluate(SETUP, {**json.loads(SAMPLE.read_text(encoding="utf-8")), "lite": lite})
        assert (result["rooms"], result["furniture"], result["lights"]) == (4, 20, 4)
        p.wait_for_function("()=>ticks.length>0 || failure")
        assert not p.evaluate("window.failure")
        result["firstFrameMs"] = p.evaluate("ticks[0].t") - result.pop("start")
        p.wait_for_timeout(500)
        p.mouse.move(w/2, h/2)
        p.mouse.down()
        result["orbit"] = p.evaluate(ORBIT, seconds)
        p.mouse.up()
        p.wait_for_function("()=>ticks.length && !ticks.at(-1).fast")
        assert not errors, errors[:2]
        frames = result["orbit"]["frames"]
        assert not p.evaluate("hits.length") and len({f["spin"] for f in frames}) > 2
        result["lightUpdates"] = p.evaluate(TAPS)
        result["summary"] = {
            "intervals": summary(result["orbit"]["intervals"]),
            "draws": summary([b["t"]-a["t"] for a,b in zip(frames, frames[1:])]),
            "lightUpdates": summary(result["lightUpdates"]),
        }
        n = p.evaluate("ticks.length")
        p.wait_for_timeout(800)
        assert p.evaluate("ticks.length") == n
        assert not errors and not p.evaluate("window.failure"), errors[:2]
        proof = result["comparison"] = p.evaluate(CHECK)
        assert not errors and not p.evaluate("window.failure"), errors[:2]
        assert proof["markerOnly"] and all(c["maxDifference"] <= 1 for c in proof["checks"]), proof
        folder.mkdir(exist_ok=True, parents=True)
        (folder/f"scene-{w}.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
        print(result["renderer"], w, result["summary"], proof, flush=True)
        p.evaluate("r.dispose()")
    finally:
        p.close()


def run(output, channel, seconds, lite=False):
    with ThreadingHTTPServer(("127.0.0.1", 0), partial(LocalModules, directory=str(STATIC))) as server:
        Thread(target=server.serve_forever, daemon=True).start()
        origin = "http://127.0.0.1:"+str(server.server_port)+"/"
        try:
            with sync_playwright() as pw:
                args = [] if channel else ["--enable-unsafe-swiftshader"]
                browser = pw.chromium.launch(channel=channel, args=args, timeout=120000)
                try:
                    measure(browser, origin, output, seconds, 1100, 740, lite)
                    measure(browser, origin, output, seconds, 390, 520, True)
                finally:
                    browser.close()
        finally:
            server.shutdown()


if __name__ == "__main__":
    parser = ArgumentParser()
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--seconds", type=int, default=20)
    parser.add_argument("--channel")
    parser.add_argument("--lite", action="store_true")
    args = parser.parse_args()
    run(args.output, args.channel, args.seconds, args.lite)
