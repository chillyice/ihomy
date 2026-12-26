<template>
  <canvas ref="surface" class="outdoor" aria-hidden="true"></canvas>
</template>
<script setup>
import { ref } from 'vue'
import { chopBand, clamp } from './axeFishing'
const surface = ref()
defineExpose({ paint })

const tau = Math.PI * 2
const mix = (a, b, t) => a + (b - a) * t
const bark = ['#7b4625', '#8c462c', '#653720', '#50352a', '#945628', '#694a45', '#84452d', '#744026', '#542f2a']
const leaves = ['#73a435', '#b26d16', '#4a7434', '#4e7435', '#d8911d', '#644a83', '#628642', '#ab4127', '#798d83']
let ctx
function paint(game) {
  const el = surface.value
  if (!el) return
  const w = el.clientWidth,
    top = -el.offsetTop,
    h = el.clientHeight - top
  if (w <= 0 || h <= 0) return
  const density = Math.min(2, window.devicePixelRatio || 1)
  const width = Math.round(w * density),
    height = Math.round(el.clientHeight * density)
  if (el.width !== width || el.height !== height) {
    el.width = width
    el.height = height
  }
  ctx = el.getContext('2d')
  ctx.setTransform(density, 0, 0, density, 0, 0)
  ctx.clearRect(0, 0, w, h + top)
  ctx.translate(0, top)
  ctx.lineJoin = ctx.lineCap = 'round'
  ctx.save()
  if (game.wood) forest(game, w, h, top)
  else river(game, w, h)
  ctx.restore()
}
function style(path, fill, ink, width) {
  if (fill) {
    ctx.fillStyle = fill
    ctx.fill(path)
  }
  if (ink) {
    ctx.strokeStyle = ink
    ctx.lineWidth = width
    ctx.stroke(path)
  }
}
function draw(d, fill, ink, width = 1) {
  style(new Path2D(d), fill, ink, width)
}
function stroke(d, color, width = 1) {
  draw(d, null, color, width)
}
function oval(x, y, rx, ry, fill, ink, width = 1, angle = 0) {
  const path = new Path2D()
  path.ellipse(x, y, rx, ry, angle, 0, tau)
  style(path, fill, ink, width)
}
function arc(x, y, r, start, end, color, width) {
  const path = new Path2D()
  path.arc(x, y, r, start, end)
  style(path, null, color, width)
}
function wash(x, y, u, v, ...colors) {
  const g = ctx.createLinearGradient(x, y, u, v)
  colors.forEach((c, i) => g.addColorStop(i / (colors.length - 1), c))
  return g
}
function seed(i) {
  const n = Math.sin(i * 42.51 + 23.2) * 49628
  return n - Math.floor(n)
}
function leaf(x, y, angle, length, color) {
  ctx.save()
  ctx.translate(x, y)
  ctx.rotate(angle)
  ctx.scale(length / 28, length / 28)
  draw('M0 0 Q10 -11 29 -2 Q13 9 0 0Z', color, '#2d351ea1', 0.85)
  stroke('M1 0Q15 -3 26 -2', '#f7e59992')
  ctx.restore()
}
function forest(g, w, h, top) {
  const s = Math.min(w / 510, h / 306, 2.1)
  const y = h * 0.56
  const crown = (y + top) / s,
    base = (h * 0.96 - y) / s
  const tone = bark[g.tier - 1] || bark[0]
  ctx.translate(w / 2 - 92 * s, y)
  ctx.scale(s, s)
  const fall = g.phase === 'done' ? 1 : g.phase === 'fall' ? clamp((g.age - 120) / 730) : 0
  const impact = g.phase === 'impact' || g.phase === 'fall' ? g.age : 1000
  const cut = Math.min(80, (80 * g.hits) / g.cuts)
  const depth = (80 * Math.max(0, g.hits - (impact < 1000 && g.feedback === 'hit' ? 1 : 0))) / g.cuts
  const notch = 4 + cut * 0.34
  const roots =
    'M-81 -9 Q-76 ' +
    (base - 28) +
    ' -115 ' +
    (base - 12) +
    ' l-28 15 50 -7 -12 12 49 -6 21 9 26 -10 69 3 -31 -13 Q-1 ' +
    (base - 30) +
    ' 0 -5 Z'
  oval(-43, base + 3, 126, 15, wash(-151, base, 87, base, '#30241d00', '#211c18a6', '#30241d00'))
  const wood = wash(-85, 0, 0, 0, '#3b271f', tone, '#cd9458', tone, '#573523')
  draw(roots, wood, '#392319', 2)
  for (let i = 0; i < 34; i++) {
    const x = -79 + seed(i) * 74
    const end = x + (x + 46) * seed(i + 193) * 0.97
    stroke(
      'M' + x + ' 0 Q' + x + ' ' + base * 0.89 + ' ' + end + ' ' + (base - 2),
      i % 2 ? '#371e1980' : '#ffce8080',
      0.6 + seed(i + 70) * 3,
    )
  }
  if (cut > 0) oval(-42, 2, 43, 12, wash(-80, 0, -6, 0, '#995020', '#e2a35a', '#ffe093'), '#5a331b', 1.8)
  for (let i = 0; i < 3; i++) if (cut > 0) oval(-43, 1, 8 + i * 11, 2 + i * 3, null, '#97512398', 1.2)
  for (let i = 0; i < 33; i++) {
    const left = i < 15
    leaf(
      (left ? -92 : 10) + (left ? -1 : 1) * seed(i) * 42,
      base + seed(i + 10) * 8,
      -Math.PI * seed(i + 1),
      14 + 24 * seed(i + 2),
      ['#b7b243', '#658033', '#335b28'][i % 3],
    )
  }
  ctx.save()
  ctx.translate(-79, 0)
  if (!g.gentle) ctx.rotate(-fall * fall * 1.72 + Math.sin(impact / 29) * 0.038 * clamp(1 - impact / 430))
  ctx.translate(79, 0)
  if (g.gentle && fall > 0) ctx.globalAlpha = 1 - fall
  const trunk = new Path2D(
    'M-80 0 Q-76 ' +
      -crown * 0.56 +
      ' -123 ' +
      (-crown - 10) +
      ' L-11 ' +
      (-crown - 10) +
      ' Q-8 ' +
      -crown * 0.58 +
      ' 2 ' +
      -notch +
      ' L' +
      -cut +
      ' 0Z',
  )
  const branch = -crown * 0.6
  stroke('M-30 ' + (branch + 28) + ' Q18 ' + branch + ' 28 ' + (branch - 42) + ' T106 ' + (branch - 90), '#472a19', 15)
  stroke('M-30 ' + (branch + 25) + ' Q18 ' + branch + ' 28 ' + (branch - 42) + ' T106 ' + (branch - 90), '#bb8245', 6)
  style(trunk, wood, '#2d1f17', 3)
  ctx.save()
  ctx.clip(trunk)
  for (let i = 0; i < 150; i++) {
    const v = seed(i + 60)
    const x = -seed(i) * 110 - 34 * v * v
    const y = -v * crown
    const len = seed(i + 31) * 85 + 8
    stroke(
      'M' + x + ' ' + y + 'q' + (seed(i + 81) * 16 - 5) + ' ' + len * 0.5 + ' ' + seed(i + 46) * 15 + ' ' + len,
      ['#442018b8', '#ffca7870', '#27191396', '#c8884777'][i % 4],
      seed(i + 89) * 5 + 0.5,
    )
  }
  for (const [x, dy] of [
    [-43, -86],
    [-70, -202],
  ]) {
    oval(x, dy, 11, 26, '#613a21', '#ca8b4e', 2, -0.17)
    oval(x, dy + 2, 7, 18, '#40281a', '#915a32', 2, -0.17)
    oval(x, dy + 6, 3, 7, '#281b14')
  }
  ctx.restore()
  for (let i = 0; i < 69; i++) {
    const x = seed(i + 3) * 204 - 103
    leaf(
      x,
      branch - 42 + seed(i + 193) * 58 - x * 0.37,
      (seed(i + 87) * 1.5 - 0.23) * Math.PI,
      19 + seed(i + 5) * 32,
      i % 3 === 0 ? '#384f27' : leaves[g.tier - 1],
    )
  }
  if (!fall) {
    draw('M-77 -39Q-35 -28 0 -41 L-1 -33Q-35 -20 -77 -32Z', '#a93323', '#672315', 1.1)
    stroke('M-75 -38Q-35 -26 0 -40', '#f3a75c', 1.2)
    draw('M-13 -36q-25 -22 -23 -3q3 6 23 3q26 -16 18 2q-3 6 -18 -2l-5 20 -7 -2Z', '#a63420', '#652311')
  }
  ctx.restore()
  if (!fall) {
    draw(
      'M1 ' + -notch + 'L' + (-cut - 3) + ' 0L1 ' + notch + 'Q-11 0 1 ' + -notch,
      wash(0, -notch, 0, notch, '#f8bc6f', '#954924', '#ffe299'),
      '#6a371c',
      1.7,
    )
    stroke('M-1 ' + (notch - 2) + 'L' + -cut + ' 0L-1 ' + (-notch + 3), '#ffe592', 2.2)
  }
  if (impact < 470 && g.feedback === 'hit') {
    const p = impact / 470
    ctx.save()
    ctx.globalAlpha = 1 - p
    for (let i = 0; i < 19; i++) {
      const x = -cut * 0.45 + p * (seed(i) * 194 - 52)
      const y = p * (seed(i + 49) * 110 - 152) + p * p * 146
      ctx.save()
      ctx.translate(x, y)
      ctx.rotate(p * i)
      draw('M-5 -3l15 3 -9 5Z', i % 2 ? '#ffd88a' : '#d28837', '#754024')
      ctx.restore()
    }
    ctx.restore()
  }
  if (!fall) {
    const band = chopBand(g)
    const good = g.phase === 'lift' && g.power >= band.low && g.power <= band.high
    const power = g.phase === 'lift' ? g.power : g.phase === 'swing' ? g.power * (1 - Math.pow(clamp(g.age / (g.gentle ? 70 : 180)), 2)) : 0
    const angle = (p) => 0.2 + p * 1.51
    const tilt =
      g.phase === 'impact' || g.phase === 'fall'
        ? mix(g.feedback === 'hit' ? 0 : 0.16, 0.36, clamp((g.age - 125) / 315))
        : g.phase === 'swing'
          ? angle(power) * clamp(1 - (g.age - 100) / 80)
          : g.phase === 'lift'
            ? angle(power)
            : 0.36
    ctx.translate(171 - depth * 0.43, 91)
    if (g.phase === 'ready' || g.phase === 'lift') {
      const a = Math.atan2(-91, -171)
      arc(0, 0, 211, a + angle(0), a + angle(1), '#302319bc', 12)
      arc(0, 0, 211, a + angle(0), a + angle(1), '#d0b380', 2)
      arc(0, 0, 211, a + angle(band.low), a + angle(band.high), good ? '#faffa4' : '#ffbf43', 11)
      arc(0, 0, 211, a + angle(band.low), a + angle(band.high), '#fff2b0', 3)
      const dot = a + tilt
      oval(Math.cos(dot) * 211, Math.sin(dot) * 211, 7, 7, good ? '#fff9a2' : '#fff8df', '#4c3219', 2)
    }
    ctx.rotate(tilt)
    ctx.translate(-171, -91)
    axe(good)
  }
}

function axe(good) {
  ctx.save()
  ctx.shadowColor = '#39201580'
  ctx.shadowBlur = 6
  ctx.shadowOffsetY = 3
  draw(
    'M44 -48 Q77 -14 110 17 C129 35 159 75 199 91 L195 106 Q161 100 113 43 Q96 21 36 -29Z',
    wash(71, 16, 104, -11, '#5e331c', '#ce8746', '#e1b06d', '#754320'),
    '#3e2214',
    2.4,
  )
  ctx.shadowBlur = 0
  ctx.shadowOffsetY = 0
  stroke('M73 -3Q102 21 122 42T180 91', '#5e2c1f', 2)
  stroke('M75 -9Q102 11 133 45T185 90', '#ffe4a0', 1.6)
  for (let i = 0; i < 8; i++) {
    const x = 149 + i * 6,
      y = 67 + i * 4
    stroke('M' + x + ' ' + y + 'l-7 11', i % 3 === 0 ? '#bf934e' : '#402a24', 7)
    stroke('M' + x + ' ' + y + 'l-7 11', '#ce9464', 1.15)
  }
  draw(
    'M0 0 Q-12 -26 1 -52 L36 -44 L58 -70 L78 -54 L62 -21 Q37 -12 0 0Z',
    wash(15, -60, 31, -6, '#526370', '#bfcbc6', '#526571', '#253b49'),
    '#273234',
    2.6,
  )
  draw('M0 0Q-12 -26 1 -52L11 -49 Q4 -25 13 -4Z', good ? '#fff6b8' : '#eaf6ff', '#b8c5c6', 1.4)
  stroke('M12 -47L37 -41L58 -67L74 -53', '#fff8dc', 2)
  draw('M32 -46L48 -59L67 -34L57 -18Z', '#795134', '#30211a', 1.6)
  oval(50, -38, 5.5, 5.5, '#f0c770', '#312117', 1.5)
  ctx.restore()
}

function river(g, w, h) {
  const s = Math.min(w / 425, h / 320, 1.9)
  const { phase: p, age, tension, progress, gentle } = g
  const flight = p === 'cast' ? 0 : p === 'flight' ? clamp(age / (gentle ? 250 : 780)) : 1
  const bite = p === 'bite'
  const hooked = p === 'hooked'
  const landed = p === 'land' || p === 'done'
  const leap = p === 'done' ? 1 : p === 'land' ? clamp(age / (gentle ? 560 : 760)) : 0
  const strokeTime = gentle ? 0 : age
  const wriggle = hooked ? Math.sin(strokeTime / 125) * tension : 0
  const nod = p === 'drift' ? Math.sin(strokeTime / 128) * 2 : 0
  const water = h * 0.63
  const reach = Math.min(w * 0.28, 226 * s)
  const hand = w * 0.5 + 1.12 * reach
  const shore = w * 0.5 - reach * 0.53
  const x = mix(w * 0.5 + 0.42 * reach, shore + 0.84 * reach * progress, flight) + wriggle * 27 * s
  const arcY = gentle ? 0 : 4 * flight * (1 - flight) * Math.min(h * 0.45, 139 * s)
  const sink = bite ? clamp(age / 185) : 0
  const y = mix(water * 0.82, water + progress * 33 * s, flight) - arcY + (nod + sink * 31 + wriggle * 12) * s - leap * h * 0.36
  const bend = hooked ? 32 * tension + 14 * wriggle : 0
  const flick = gentle ? 0 : Math.sin(flight * Math.PI)
  const tx = mix(w * 0.5 + 0.43 * reach, w * 0.5 + 0.18 * reach, flight) - flick * reach * 0.45 - (bend * 0.4 - leap * 30) * s
  const ty = h * 0.125 + (bend + flick * 50) * s
  const hx = hand,
    hy = h * 0.78
  const cx = hx - 42 * s,
    cy = ty + (85 - 1.6 * bend - flick * 42) * s

  // 波光在岸边隐去，保留原画里的远山和码头。
  ctx.save()
  ctx.translate(w * 0.5, water + 37 * s)
  ctx.scale(s, s * 0.33)
  const pool = ctx.createRadialGradient(0, 0, 10, 0, 0, 273)
  pool.addColorStop(0, '#1c594ebf')
  pool.addColorStop(0.7, '#307f72a1')
  pool.addColorStop(1, '#468e7c00')
  oval(0, 0, 280, 280, pool)
  ctx.restore()
  for (let i = 0; i < 38; i++) {
    const u = w * 0.5 + s * (seed(i) * 401 - 213 + Math.sin(strokeTime / 600 + i) * 4)
    const v = water + s * (seed(i + 2) * 118 - 33)
    const len = s * (6 + seed(i + 4) * 38)
    stroke('M' + u + ' ' + v + 'q' + len * 0.6 + ' ' + -s * 3 + ' ' + len + ' 0', i % 3 ? '#e1f4d791' : '#23635783', s * 1.35)
  }
  for (const [u, v, r] of [
    [-176, 48, 31],
    [-154, 64, 16],
    [132, 74, 24],
    [116, 53, 12],
  ]) {
    ctx.save()
    ctx.translate(w * 0.5 + u * s, water + v * s)
    ctx.scale((s * r) / 28, (s * r) / 28)
    oval(0, 2, 28, 8, '#103b32a1')
    draw('M-28 0C-28 -11 18 -11 27 -3L0 0L28 1C22 10 -28 11 -28 0', wash(0, -6, 0, 7, '#b3c55c', '#69944e', '#47683e'), '#344e35')
    stroke('M-26 -1Q-20 -7 -3 -7M-2 0L10 6M-2 0L-19 4', '#f8ed91ae', 1.3)
    ctx.restore()
  }
  if (p === 'drift' || bite || hooked || p === 'miss' || landed) {
    const approach = p === 'drift' ? 1 - clamp(age / g.wait) : 0
    const lunge = bite ? Math.sin(strokeTime / 142) * 7 : 0
    ctx.save()
    ctx.translate(x - (82 * approach + 36 + lunge) * s, water + (21 + 29 * progress - 6 * sink) * s)
    ctx.scale(s, s * 0.56)
    ctx.globalAlpha = landed ? 0.48 * (1 - leap) : 0.24 + 0.27 * (1 - approach)
    ctx.rotate(0.1 * Math.sin(strokeTime / 246))
    draw('M37 0Q21 -26 -20 -6L-41 -17L-34 2L-40 15L-19 6Q15 25 37 0', '#0b302d')
    ctx.restore()
    for (let i = 0; i < 3; i++) {
      const cycle = gentle ? i / 3 : (i / 3 + age / (bite || hooked ? 785 : 1720)) % 1
      const r = s * (10 + cycle * (bite || hooked ? 83 : 57))
      ctx.save()
      ctx.globalAlpha = 1 - cycle
      oval(x, water + 33 * progress * s, r, r * 0.18, null, bite ? '#ffeb9d' : '#fffad3', s * 2.7)
      ctx.restore()
    }
    if (bite || hooked || (p === 'drift' && age < 380) || landed) {
      for (let i = 0; i < 16; i++) {
        const f = gentle ? 0.3 : (strokeTime / 520 + seed(i + 7)) % 1
        const rise = (1 - f) * f * 4 * (6 + seed(i + 11) * 26)
        oval(
          x + (seed(i) - 0.5) * f * 125 * s,
          water + (33 * progress - rise) * s,
          1.6 * s,
          (2 + seed(i) * 2) * s,
          '#e6fff6c1',
          null,
          1,
          seed(i) - 0.5,
        )
      }
    }
  }
  if (!(p === 'miss' && g.feedback === 'snap')) {
    const sag = (14 + flick * 43 - 11 * tension) * s
    const tip = bite ? water : y
    const line = 'M' + tx + ' ' + ty + 'Q' + (x + (tx - x) * 0.51) + ' ' + ((tip + ty) * 0.5 + sag) + ' ' + x + ' ' + tip
    stroke(line, '#10332fa6', 3 * s)
    stroke(line, '#fff6d5', 1.5 * s)
  }
  ctx.save()
  ctx.translate(x, y)
  ctx.scale(s, s)
  if (landed) {
    ctx.rotate(0.5 + leap * 0.25 + 0.1 * Math.sin(strokeTime / 79))
    ctx.scale(1 + leap * 0.4, 1 + leap * 0.4)
    fish(g)
  } else if (p !== 'miss') {
    if (bite) {
      ctx.beginPath()
      ctx.rect(-50, -100, 100, 106 - 31 * sink)
      ctx.clip()
    }
    ctx.rotate(-flick * 0.89 + nod * 0.034 + wriggle * 0.83)
    stroke('M0 -46L0 12', '#412e22', 4)
    stroke('M0 -44L0 9', '#ffefe0', 2)
    for (let i = 0; i < 3; i++) stroke('M0 ' + (-45 + i * 9) + 'v4', '#df4020', 3)
    draw('M0 8Q-15 -4 0 -24Q15 -4 0 8Z', wash(-8, 0, 7, 0, '#862a17', '#ff5f25', '#c11e0e'), '#602010', 1.4)
    oval(0, -6, 7.1, 2.4, '#ffe9b6')
    oval(-2, -14, 1.8, 3.8, '#ffecb6')
  }
  ctx.restore()
  if (bite || p === 'drift' || hooked) oval(x, water + 33 * progress * s, s * 15, s * 3.4, null, '#fffce2', s * 1.6)
  // 竿节、绕线轮随收线转动；同一条曲线连接梢和握把。
  const rod = 'M' + tx + ' ' + ty + 'Q' + cx + ' ' + cy + ' ' + hx + ' ' + hy
  stroke(rod, '#352219', s * 9)
  stroke(rod, '#a7682e', s * 6)
  stroke(rod, '#efc477', s * 2.5)
  for (let i = 0; i < 9; i++) {
    const m = i / 9,
      n = 1 - m
    const bx = tx * n * n + 2 * n * m * cx + hx * m * m
    const by = ty * n * n + 2 * n * m * cy + hy * m * m
    ctx.save()
    ctx.translate(bx, by)
    ctx.scale(s, s)
    ctx.rotate(Math.atan2(n * (cy - ty) + m * (hy - cy), n * (cx - tx) + m * (hx - cx)))
    stroke('M0 -4V4', '#492a19', 6)
    stroke('M0 -4V4', '#e4bc70', 1.3)
    if (i === 0) oval(-5, 0, 4, 4, null, '#744326', 2.5)
    ctx.restore()
  }
  ctx.save()
  ctx.translate(hx, hy)
  ctx.scale(s, s)
  ctx.rotate(Math.atan2(hy - cy, hx - cx) - Math.PI / 2)
  draw('M-6 -30L6 -30L9 47Q0 53 -9 47Z', wash(-8, 0, 8, 0, '#37261a', '#946337', '#422912'), '#3c2417', 2)
  for (let i = 0; i < 11; i++) stroke('M-6 ' + (-25 + i * 7) + 'l12 2', i % 3 ? '#c98645' : '#f3bf6e', 2.4)
  oval(-16, -11, 19, 19, '#66482c', '#291c14', 2.6)
  oval(-16, -11, 15, 15, '#af7836', '#e9c07c', 2)
  ctx.translate(-16, -11)
  ctx.rotate(progress * 37)
  stroke('M-12 0H12M0 -12V12', '#64401b', 4)
  oval(0, 0, 5, 5, '#ddd8b3', '#56422e', 2)
  oval(0, -12, 4, 4, '#351e10', '#bd9862', 1.5)
  ctx.restore()
}
function fish(g) {
  const body = ['#739991', '#b39148', '#7b8b97', '#a06d41'][g.tier % 4]
  const fin = wash(0, -24, 0, 19, '#475844', '#c68046', '#ffcca0')
  ctx.save()
  ctx.translate(-63, 3)
  if (!g.gentle) ctx.rotate(0.31 * Math.sin(g.age / 67))
  draw('M0 0Q-16 -14 -31 -16L-25 0L-31 16Q-13 15 0 0Z', fin, '#4e4024', 1.5)
  ctx.restore()
  draw('M-51 -7Q-46 -25 -18 -27L-22 -8ZM-33 12L-48 24L-45 8Z', fin, '#404831', 1.5)
  draw('M0 0Q-15 -29 -69 1Q-20 35 0 0Z', wash(0, -16, 0, 19, '#203d36', body, '#fff5ce', '#ffbd6d'), '#354834', 1.6)
  for (let i = 0; i < 6; i++) for (let j = 0; j < 3; j++) arc(-25 - i * 5 + j * 2, -6 - i * 0.2 + j * 6, 4, 0.2, 2.8, '#fff2ca89', 1)
  draw('M-21 6L-35 19Q-20 17 -21 6Z', fin, '#6c4a26')
  stroke('M-15 -8Q-22 5 -12 12M-1 0L-6 2', '#414e3e', 1.5)
  oval(-9, -2, 4, 4, '#f8e4ae', '#394132')
  oval(-8, -2, 2.6, 2.6, '#232019')
  oval(-8, -3, 1, 1, '#ffffe7')
}
</script>
<style scoped>
.outdoor {
  position: absolute;
  left: 0;
  top: -106px;
  width: 100%;
  height: calc(100% + 50px);
  pointer-events: none;
  mask-image: linear-gradient(to bottom, transparent, black 105px);
}
@container (max-height:570px) {
  .outdoor {
    top: -65px;
    height: calc(100% + 17px);
    mask-image: linear-gradient(to bottom, transparent, black 65px);
  }
}
</style>
