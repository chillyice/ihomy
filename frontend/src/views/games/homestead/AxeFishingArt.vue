<template>
  <span ref="surface" class="outdoor" aria-hidden="true">
    <span v-if="wood" ref="stage" class="stage">
      <span ref="timber" class="timber">
        <img src="../../../assets/games/homestead/hands/outdoor/tree.webp" class="roots" alt="" />
        <span ref="stump" class="stump"></span>
        <img ref="crown" src="../../../assets/games/homestead/hands/outdoor/tree.webp" class="crown" alt="" />
        <span ref="cut" class="cut"></span>
      </span>
      <span ref="arm" class="arm">
        <i ref="guide" class="guide"></i>
        <span ref="swing" class="swing">
          <img src="../../../assets/games/homestead/hands/outdoor/axe.webp" class="axe" alt="" />
          <i ref="bead" class="bead"></i>
        </span>
      </span>
      <span ref="splinters" class="splinters"><i v-for="i in 12" :key="i"></i></span>
    </span>
    <span v-else ref="stage" class="stage">
      <span class="shallows"></span>
      <img ref="fish" class="fish" src="../../../assets/games/homestead/hands/outdoor/carp.webp" alt="" />
      <span ref="line" class="line"></span>
      <img ref="rod" class="rod" src="../../../assets/games/homestead/hands/outdoor/rod.webp" alt="" />
      <img ref="float" class="float" src="../../../assets/games/homestead/hands/outdoor/float.webp" alt="" />
      <span ref="wakes" class="wakes"><i v-for="i in 3" :key="i"></i></span>
      <span ref="spray" class="spray"><i v-for="i in 10" :key="i"></i></span>
    </span>
  </span>
</template>
<script setup>
import { ref } from 'vue'
import { chopBand, clamp } from './axeFishing'
defineProps({ wood: Boolean })
defineExpose({ paint })
const surface = ref(),
  stage = ref()
const timber = ref(),
  crown = ref(),
  cut = ref(),
  stump = ref(),
  arm = ref(),
  swing = ref(),
  guide = ref(),
  bead = ref(),
  splinters = ref()
const rod = ref(),
  line = ref(),
  float = ref(),
  fish = ref(),
  wakes = ref(),
  spray = ref()
const mix = (from, to, p) => from + (to - from) * p
const move = (x, y) => `translate(${x}px,${y}px)`
const rot = (angle) => ` rotate(${angle}rad)`

// 按手柄定位，所有尺寸都用同一套场景坐标。只在布局改变时读 DOM 尺寸。
let scale = 0
function paint(game, resized = false) {
  if (!surface.value || (game.wood ? !arm.value : !rod.value)) return
  if (resized || !scale) {
    const w = surface.value.clientWidth,
      h = surface.value.clientHeight
    scale = Math.min(w / 500, h / 320, 2.1)
    if (!scale) return
    const extra = clamp((h / scale - 320) / 360)
    stage.value.style.transform = `scale(${scale}) translateY(${extra * (game.wood ? 65 : 16)}px)`
    if (game.wood) timber.value.style.transform = `scale(${1 + 0.24 * extra},${1 + 0.4 * extra})`
  }
  if (game.wood) chop(game)
  else angle(game)
}

function chop(g) {
  const p = g.phase
  const settle = p === 'impact' || p === 'fall' ? g.age : 500
  const fall = p === 'done' ? 1 : p === 'fall' ? clamp((g.age - 120) / (g.gentle ? 400 : 730)) : 0
  const depth = g.hits / g.cuts
  const hit = settle < 440 && g.feedback === 'hit'
  const shake = g.gentle ? 0 : Math.sin(settle / 31) * 0.045 * clamp(1 - settle / 390)
  crown.value.style.transform = rot(g.gentle ? 0 : shake - fall * fall * 1.57)
  crown.value.style.opacity = 1 - clamp((fall - (g.gentle ? 0 : 0.65)) / (g.gentle ? 1 : 0.35))
  cut.value.style.transform = `scale(${0.09 + depth * 0.91},${0.16 + depth * 0.84})`
  cut.value.style.opacity = 1 - fall
  stump.value.style.opacity = clamp(fall * 5)

  const visible = p === 'ready' || p === 'lift'
  const { low, high } = chopBand(g)
  const good = p === 'lift' && g.power >= low && g.power <= high
  const lift = 0.21 + g.power * 1.5
  const tilt =
    p === 'swing'
      ? lift * (1 - clamp(g.age / (g.gentle ? 70 : 180)) ** 2)
      : p === 'lift'
        ? lift
        : p === 'ready'
          ? 0.34
          : mix(hit ? 0 : 0.16, 0.34, clamp((settle - 125) / 315))
  arm.value.style.opacity = 1 - clamp(fall * 6)
  arm.value.style.transform = move(-21 * Math.max(0, depth - (hit ? 1 / g.cuts : 0)), 0)
  swing.value.style.transform = rot(tilt)
  guide.value.style.opacity = bead.value.style.opacity = visible ? 1 : 0
  if (visible) {
    guide.value.style.setProperty('--from', low * 1.5 + 'rad')
    guide.value.style.setProperty('--to', high * 1.5 + 'rad')
    guide.value.style.setProperty('--gold', good ? '#fffdab' : '#ffb928')
    bead.value.style.background = good ? '#fffda0' : '#fff'
  }
  splinters.value.style.opacity = hit && !g.gentle ? 1 - settle / 440 : 0
  if (hit && !g.gentle) {
    const t = settle / 440
    Array.from(splinters.value.children).forEach((el, i) => {
      const x = t * (Math.sin(i * 12.2) * 90 + 54)
      const y = t * t * 157 - t * (117 + Math.cos(i * 17.6) * 73)
      el.style.transform = move(x, y) + rot(i * t)
    })
  }
}

// 钓线始终接在竿梢，抛物线落点、提竿角度与鱼的挣扎同步。
function angle(g) {
  const { phase: p, age, tension, progress, gentle } = g
  const flight = p === 'cast' ? 0 : p === 'flight' ? clamp(age / (gentle ? 250 : 780)) : 1
  const bite = p === 'bite',
    hooked = p === 'hooked',
    landed = p === 'land' || p === 'done'
  const leap = p === 'done' ? 1 : landed ? clamp(age / (gentle ? 440 : 770)) : 0
  const t = gentle ? 0 : age
  const dart = hooked ? Math.sin(t / 120) * tension : 0
  const flick = gentle ? 0 : Math.sin(flight * Math.PI)
  const turn = 0.24 - 0.34 * flight - 0.47 * flick - 0.18 * tension - 0.1 * dart + 0.18 * leap
  const tx = 433 - 164 * Math.cos(turn) + 251 * Math.sin(turn)
  const ty = 281 - 164 * Math.sin(turn) - 251 * Math.cos(turn)
  rod.value.style.transform = rot(turn)
  const x = mix(303, 166 + 121 * progress, flight) + dart * 25
  const water = 202 + 32 * progress
  const nod = p === 'drift' ? Math.sin(t / 150) * 2.7 : 0
  const y = mix(161, water, flight) - flick * 135 + nod + dart * 12 - leap * 119
  const sink = bite ? clamp(age / 182) * 50 : 0
  const floatAngle = nod * 0.03 - 0.8 * flick + 0.82 * dart
  float.value.style.opacity = p === 'miss' || landed ? 0 : 1
  float.value.style.transform = move(x, y + sink) + rot(floatAngle)
  float.value.style.clipPath = `inset(0 0 ${sink + 10 * flight}px)`
  const dx = x - tx,
    dy = y - ty
  line.value.style.opacity = p === 'miss' && g.feedback === 'snap' ? 0 : 1
  line.value.style.transform =
    move(tx, ty) + rot(Math.atan2(dy, dx)) + ` scale(${Math.hypot(dx, dy) / 100},${1 + flick * 2 - 0.78 * tension})`

  const approach = p === 'drift' ? 1 - clamp(age / g.wait) : 0
  const wet = flight === 1 && p !== 'miss'
  if (landed) {
    fish.value.style.transform = move(x, y) + rot(-0.26 - leap * 0.46 + 0.08 * Math.sin(t / 63)) + ` scale(${0.72 + leap * 0.54})`
    fish.value.style.opacity = 1
    fish.value.style.filter = 'drop-shadow(2px 6px 6px #08312a88)'
  } else {
    fish.value.style.opacity = wet ? 0.37 + 0.32 * (1 - approach) : 0
    fish.value.style.filter = 'brightness(.3) saturate(.38) blur(1px)'
    fish.value.style.transform = move(x - 76 * approach, water + 19) + rot(0.09 * Math.sin(t / 146)) + ' scale(.87,.41)'
  }
  wakes.value.style.transform = spray.value.style.transform = move(x, water)
  wakes.value.style.opacity = wet ? 1 - leap : 0
  if (wet)
    Array.from(wakes.value.children).forEach((ripple, i) => {
      const cycle = (i / 3 + t / (bite || hooked ? 800 : 1650)) % 1
      ripple.style.transform = 'scale(' + (0.13 + cycle * (bite || hooked ? 1.26 : 0.9)) + ')'
      ripple.style.opacity = 1 - cycle
      ripple.style.borderColor = bite ? '#ffeb9d' : '#fff7dd'
    })
  const splash = bite || hooked || (p === 'drift' && age < 370) || landed
  spray.value.style.opacity = splash ? 1 - leap : 0
  if (splash)
    Array.from(spray.value.children).forEach((drop, i) => {
      const f = gentle ? 0.32 : (age / 520 + i * 0.31) % 1
      const rise = (1 - f) * f * 4 * (6 + i * 3)
      drop.style.transform = move((i % 2 ? -1 : 1) * f * (42 + i * 3), -rise) + rot((i % 2 ? -1 : 1) * f)
    })
}
</script>
<style scoped>
.outdoor,
.stage,
.stage span,
.stage img,
.stage i {
  position: absolute;
  display: block;
  pointer-events: none;
  user-select: none;
  max-width: none;
}
.outdoor {
  inset: 0 0 56px;
  overflow: visible;
}
@container (max-height:570px) {
  .outdoor {
    bottom: 48px;
  }
}
.stage {
  left: calc(50% - 250px);
  top: calc(50% - 160px);
  width: 500px;
  height: 320px;
}
.timber {
  top: -137px;
  left: -4px;
  height: 452px;
  width: 267px;
  transform-origin: 59% 68%;
}
.roots,
.crown {
  inset: 0;
  width: 100%;
  height: 100%;
}
.roots {
  clip-path: inset(67.9% 0 0 0);
}
.crown {
  clip-path: inset(0 0 32% 0);
  transform-origin: 35% 68%;
}
.stump {
  width: 69px;
  height: 15px;
  left: 88px;
  top: 300px;
  border-radius: 50%;
  border: 3px solid #6b3b20;
  box-sizing: border-box;
  background: repeating-radial-gradient(ellipse, #f3c586 0 3px, #c0823f 6px);
}
.cut {
  width: 70px;
  height: 42px;
  left: 89px;
  top: 286px;
  background: linear-gradient(#ffe8a9, #773213 48%, #381709 50%, #ffd486 72%, #914f24);
  clip-path: polygon(0 50%, 40% 40%, 80% 6%, 75% 16%, 100% 0, 95% 50%, 100% 100%, 74% 77%, 73% 90%);
  transform-origin: right center;
}
.arm {
  top: 278px;
  left: 293px;
}
.swing {
  transform-origin: 0 0;
}
.axe {
  width: 178px;
  top: -151px;
  left: -144px;
  filter: drop-shadow(3px 4px 3px #24150dad);
}
.guide {
  --from: 0rad;
  --to: 0rad;
  --gold: #ffb928;
  width: 408px;
  height: 408px;
  top: -204px;
  left: -204px;
  border-radius: 50%;
  background: conic-gradient(
    from -41deg,
    #3b2114e8 0 var(--from),
    var(--gold) var(--from) var(--to),
    #3b2114e8 var(--to) 1.5rad,
    transparent 1.5rad
  );
  mask-image: radial-gradient(closest-side, transparent 93%, #000 94%);
}
.guide:after {
  content: '';
  position: absolute;
  inset: 5px;
  background: conic-gradient(from -41deg, #ffecc7 0 1.5rad, transparent 1.5rad);
  border-radius: 50%;
  mask-image: radial-gradient(closest-side, transparent 98%, #000 99%);
}
.bead {
  width: 14px;
  height: 14px;
  left: -165px;
  top: -128px;
  border: 2px solid #5b361a;
  border-radius: 50%;
  box-shadow: 0 0 6px #ffbd29;
}
.splinters {
  top: 170px;
  left: 142px;
}
.splinters i {
  width: 13px;
  height: 6px;
  background: linear-gradient(#fffbd2, #f4c572 60%, #9b4c29);
  clip-path: polygon(0 10%, 100% 40%, 20% 100%);
}
.splinters i:nth-child(odd) {
  width: 20px;
  height: 9px;
}
.shallows {
  left: -8px;
  top: 157px;
  width: 443px;
  height: 158px;
  background: radial-gradient(ellipse closest-side, #307568c9, #3385798c 63%, transparent);
}
.rod {
  width: 176px;
  left: 266px;
  top: 26px;
  transform-origin: 167px 255px;
  filter: drop-shadow(1px 2px 2px #062521a9);
}
.line {
  width: 100px;
  height: 12px;
  top: -6px;
  left: 0;
  border-radius: 50%;
  border-top: 2px solid #ffffe5;
  box-sizing: border-box;
  transform-origin: left center;
  filter: drop-shadow(0 0 1px #0f332e) drop-shadow(0 1px 1px #0f332e);
}
.float {
  height: 93px;
  left: -7.5px;
  top: -69px;
  transform-origin: 7.5px 69px;
  filter: drop-shadow(0 0 2px #341705);
}
.fish {
  width: 113px;
  left: -110px;
  top: -27px;
  transform-origin: 110px 27px;
}
.wakes,
.spray {
  top: 0;
  left: 0;
}
.wakes i {
  top: -13px;
  left: -76px;
  width: 152px;
  height: 26px;
  border: 3px solid;
  box-sizing: border-box;
  border-radius: 50%;
  box-shadow: 0 1px 1px #0841398a;
}
.spray i {
  width: 4px;
  height: 7px;
  border-radius: 65% 45% 60% 48%;
  background: linear-gradient(#fbfff3, #a7e8eb9e);
}
</style>
