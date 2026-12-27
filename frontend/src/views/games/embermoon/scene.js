import moon from '@/assets/games/embermoon/moon.webp'
import garden from '@/assets/games/embermoon/garden.webp'
import bridge from '@/assets/games/embermoon/bridge.webp'
import red from '@/assets/games/embermoon/red.webp'
import tower from '@/assets/games/embermoon/tower.webp'
import abyss from '@/assets/games/embermoon/abyss.webp'
import { drawActors } from './actors.js'
import { ROOMS } from './world.js'
import { paint, dot, seeded, gradient, haze, terrain } from './terrain.js'
import { portal, pickup, star, lantern, shard, sigil } from './relics.js'

const settings = [moon, bridge, garden, tower, abyss, red]
const gold = '#f5cb86'
const ink = '#070f22'
const frost = '#b1fff3'

function dust(ctx, id, t, close) {
  const rng = seeded(id * 321 + 688)
  const red = id >= 4
  for (let i = 0; i < (close ? 32 : 116); i++) {
    const r = rng() ** 2
    const speed = close ? 38 + 32 * r : 6 + 18 * r
    const x = ((rng() * 1450 + t * speed + Math.sin(t + i) * 27) % 1450) - 90
    const y = ((rng() * 800 + (((close ? t : -t) * speed * 0.57) % 800) + 800) % 800) - 45 + Math.sin(t * 1.35 + i) * 13
    const a = 2.4 * t + i * 13
    ctx.globalAlpha = 0.6 + 0.34 * Math.sin(a)
    if (close) {
      ctx.save()
      ctx.translate(x, y)
      ctx.rotate(a * 0.55)
      const scale = 3 + 6 * r
      ctx.scale(scale, scale * (0.2 + 0.65 * Math.sin(a)))
      paint(ctx, 'M-1 0Q-.6 -1.1 1 0Q.2 .9 -1 0', i % 3 === 0 ? '#ff8e69' : '#fc2649')
      ctx.restore()
    } else {
      const col = red || i % 3 === 0 ? '#ffdd8e' : '#d7ffff'
      dot(ctx, x, y, r * 1.65 + 0.54, col)
      if (r > 0.64) haze(ctx, x, y, 10 * r, red || i % 3 === 0 ? '#ffb23594' : '#8cffffa1')
    }
  }
  ctx.globalAlpha = 1
}

function backdrop(ctx, img, id, t, camera) {
  const red = id >= 4
  if (img?.naturalWidth) {
    const scale = 1.04
    ctx.drawImage(img, -640 * (scale - 1) - camera, -360 * (scale - 1), 1280 * scale, 720 * scale)
  } else {
    ctx.fillStyle = gradient(ctx, 0, 720, ink, red ? '#aa3e51' : '#127580', ink)
    ctx.fillRect(0, 0, 1280, 720)
  }
  ctx.fillStyle = gradient(ctx, 0, 177, '#03081ad9', '#05081c40', '#05081c00')
  ctx.fillRect(0, 0, 1280, 177)
  ctx.fillStyle = gradient(ctx, 525, 195, '#040a1a00', '#07102480', '#030718f8')
  ctx.fillRect(0, 525, 1280, 195)
  for (let j = 0; j < 3; j++) {
    ctx.save()
    ctx.translate(640 + Math.sin(j * 3 + t * 0.22) * 360, 481 + j * 28)
    ctx.scale(1, 0.17)
    haze(ctx, 0, 0, 450, red ? '#ffb78538' : '#bcf7ff46')
    ctx.restore()
  }
  // Fireflies in the air, ripples in the pits.
  const rng = seeded(26)
  for (let i = 0; i < 42; i++) {
    const y = 645 + rng() * 42
    const x = 640 + Math.sin(t * 0.64 + i) * 300 + rng() * 225
    ctx.fillStyle = red ? '#fabe695e' : '#a2ffe770'
    ctx.fillRect(x, y, 4 + 12 * Math.sin(i + t), 1)
  }
  dust(ctx, id, t, false)
}

function crest(ctx, w) {
  ctx.save()
  ctx.translate(66, 60)
  ctx.shadowColor = '#030916'
  ctx.shadowBlur = 6
  const g = gradient(ctx, -31, 62, '#fff8d7', '#d6ae6e', '#aa7345', '#ffe5ab')
  const hp = w.hero.hp
  const length = w.hero.maxHp * 34 + 39
  paint(ctx, 'M18 -11h' + length + 'l10 11l-10 11h-' + length + 'Z', '#070e20b3')
  for (const s of [-1, 1]) {
    ctx.save()
    ctx.scale(1, s)
    paint(ctx, 'M14 13Q40 26 66 16L' + length + ' 15l23 -3l-12 5H66Q32 31 14 13', g)
    ctx.restore()
  }
  for (let i = 0; i < w.hero.maxHp; i++) {
    ctx.save()
    ctx.translate(51 + i * 34, 0)
    paint(
      ctx,
      'M0 -9C-12 -23 -25 -5 0 12C25 -5 12 -23 0 -9Z',
      i < hp ? gradient(ctx, -11, 24, '#ffb078', '#f94049', '#ad0c30') : '#161f35',
      i < hp ? '#ffe9b6' : '#957d67',
      1.45,
    )
    if (i < hp) paint(ctx, 'M-10 -5Q-10 -11 -4 -10L-7 -7Z', '#fff2c3')
    ctx.restore()
  }
  star(ctx, length + 14, 0, 9, gold)
  ctx.shadowBlur = 0
  dot(ctx, 0, 0, 34, ink)
  for (const s of [-1, 1]) {
    ctx.save()
    ctx.scale(s, 1)
    paint(ctx, 'M0 -46L9 -32Q32 -25 33 -3Q34 16 17 26L4 34L0 46L0 35C39 20 40 -17 10 -28L0 -23Z', g)
    paint(ctx, 'M10 -27Q27 -43 43 -37Q28 -36 24 -25L40 -31Q36 -18 25 -17ZM12 33Q31 22 33 12L37 21L44 20Q35 33 12 33', g)
    paint(ctx, 'M18 -21Q42 2 17 23M4 28Q29 18 27 -3', null, g, 1.3)
    ctx.restore()
  }
  haze(ctx, 0, 0, 29, '#39bebdc2')
  paint(ctx, 'M8 -19A20 20 0 1 0 19 9A17 17 0 1 1 8 -19', '#fff1bb')
  star(ctx, 7, -5, 13, '#fff9d6')
  star(ctx, 0, -36, 6, frost)
  ctx.translate(54, 39)
  ctx.shadowColor = ink
  ctx.shadowBlur = 5
  shard(ctx, 0.65)
  ctx.fillStyle = '#ffedcd'
  ctx.font = '600 20px system-ui'
  ctx.fillText(String(w.shards), 16, 7)
  ctx.font = '500 15px system-ui'
  ctx.fillStyle = '#d2e0e9'
  ctx.fillText('/ 6', 33, 6)
  ctx.translate(76, 0)
  for (const k of ['wing', 'dash']) {
    if (!w[k]) continue
    ctx.globalAlpha = (k === 'dash' ? w.hero.dashCooldown > 0 : w.hero.double) ? 0.44 : 1
    ctx.save()
    ctx.scale(0.62, 0.62)
    sigil(ctx, k)
    ctx.restore()
    ctx.translate(37, 0)
  }
  ctx.restore()
}

function exits(ctx, room, t) {
  for (const s of [-1, 1]) {
    if ((s === 1 ? room.right : room.left) === null) continue
    ctx.save()
    ctx.translate(s === 1 ? 1255 : 25, 525)
    ctx.scale(s, 1)
    haze(ctx, 0, 0, 35, '#0c102bab')
    ctx.translate(Math.sin(t * 3) * 3, 0)
    paint(ctx, 'M-7 -13L6 0L-7 13L0 0Z', '#ffedb9')
    paint(ctx, 'M-15 -9L-6 0L-15 9L-10 0Z', gold)
    ctx.restore()
  }
}

function effects(ctx, bits, dt) {
  ctx.save()
  ctx.globalCompositeOperation = 'lighter'
  for (let i = bits.length - 1; i >= 0; i--) {
    const b = bits[i]
    b.life -= dt
    if (b.life <= 0) {
      bits.splice(i, 1)
      continue
    }
    const f = b.life / b.max
    b.x += b.vx * dt
    b.y += b.vy * dt
    b.vy += 550 * dt
    ctx.globalAlpha = f
    ctx.strokeStyle = b.c
    ctx.lineWidth = b.r
    ctx.beginPath()
    ctx.moveTo(b.x, b.y)
    ctx.lineTo(b.x - b.vx * 0.028 * f, b.y - b.vy * 0.028 * f)
    ctx.stroke()
    if (i % 3 === 0) star(ctx, b.x, b.y, b.r * 2, b.c)
  }
  ctx.restore()
}

export function createScene(canvas, reduce) {
  const ctx = canvas.getContext('2d', { alpha: false })
  const cache = document.createElement('canvas')
  const layer = cache.getContext('2d')
  const images = new Map()
  const bits = []
  let cachedId = -1,
    shake = 0,
    flash = 0,
    shade = 0,
    camera = 0,
    scale = 1
  function load(id) {
    const src = settings[id]
    if (!images.has(src)) {
      const img = new Image()
      img.src = src
      images.set(src, img)
    }
    return images.get(src)
  }
  const first = load(0)
  function resize() {
    scale = Math.min(2, Math.max(1, (canvas.clientWidth * (window.devicePixelRatio || 1)) / 1280))
    cache.width = canvas.width = Math.round(1280 * scale)
    cache.height = canvas.height = Math.round(720 * scale)
    cachedId = -1
  }
  function event({ type, x, y }) {
    if (type === 'room' || type === 'respawn') {
      bits.length = 0
      shade = 1
      return
    }
    if (type === 'hurt' || type === 'fall' || type === 'death') {
      shake = 10
      flash = 0.62
    } else if (type === 'kill' || type === 'hit') shake = type === 'kill' ? 7 : 4
    const count = { save: 32, win: 110, jump: 9, double: 20, dash: 14, hit: 23, kill: 39, pickup: 33, hurt: 22, death: 60 }[type]
    if (!count) return
    for (let i = 0; i < count; i++) {
      const a = Math.random() * Math.PI * 2
      const v = (70 + Math.random() * 390) * (count < 20 ? 0.45 : 1)
      const max = 0.22 + Math.random() * (count >= 30 ? 0.68 : 0.27)
      bits.push({
        x,
        y,
        vx: Math.cos(a) * v,
        vy: Math.sin(a) * v - 90,
        max,
        life: max,
        r: 1 + Math.random() * 2.2,
        c: i % 3 === 0 ? frost : type === 'hurt' ? '#ff3430' : gold,
      })
    }
  }
  function draw(w, t, dt) {
    const id = w.room,
      room = ROOMS[id]
    if (cachedId !== id) {
      layer.setTransform(scale, 0, 0, scale, 0, 0)
      layer.clearRect(0, 0, 1280, 720)
      terrain(layer, room, id)
      for (const to of [room.left, room.right, ...room.doors.map((d) => d.to)]) if (to != null) load(to)
      cachedId = id
    }
    ctx.setTransform(scale, 0, 0, scale, 0, 0)
    ctx.save()
    if (!reduce && shake > 0.15) ctx.translate((Math.random() - 0.5) * shake, (Math.random() - 0.5) * shake)
    shake *= Math.exp(-dt * 17)
    camera += ((w.hero.x - 300) * 0.018 - camera) * Math.min(1, dt * 4)
    backdrop(ctx, load(id), id, reduce ? 0 : t, reduce ? 0 : camera)
    ctx.drawImage(cache, 0, 0, 1280, 720)
    for (const d of room.doors) portal(ctx, d, !d.need || w[d.need], t)
    if (room.lamp) lantern(ctx, room.lamp, t)
    for (const item of w.items) pickup(ctx, item, t)
    exits(ctx, room, t)
    drawActors(ctx, w, t)
    effects(ctx, bits, dt)
    if (!reduce) dust(ctx, id, t, true)
    ctx.restore()
    if (flash > 0) {
      ctx.fillStyle = gradient(ctx, 0, 720, '#cf122ec9', '#ff69701a', '#cf122ec9')
      ctx.globalAlpha = flash
      ctx.fillRect(0, 0, 1280, 720)
      ctx.globalAlpha = 1
      flash = Math.max(0, flash - 2 * dt)
    }
    crest(ctx, w)
    if (shade > 0) {
      ctx.globalAlpha = shade
      ctx.fillStyle = ink
      ctx.fillRect(0, 0, 1280, 720)
      ctx.globalAlpha = 1
      shade = Math.max(0, shade - dt * 4)
    }
  }
  resize()
  return { draw, resize, event, first }
}
