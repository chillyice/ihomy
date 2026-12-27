// Paint static scenery into a room-sized cache. All geometry is in world pixels.
export function seeded(seed) {
  return () => {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0
    return seed / 4294967296
  }
}

export function paint(ctx, d, fill, line, width = 1) {
  const shape = typeof d === 'string' ? new Path2D(d) : d
  if (fill) {
    ctx.fillStyle = fill
    ctx.fill(shape)
  }
  if (line) {
    ctx.lineWidth = width
    ctx.strokeStyle = line
    ctx.stroke(shape)
  }
}
export function haze(ctx, x, y, radius, color) {
  const g = ctx.createRadialGradient(x, y, 0, x, y, radius)
  g.addColorStop(0, color)
  g.addColorStop(1, 'transparent')
  ctx.fillStyle = g
  ctx.fillRect(x - radius, y - radius, radius * 2, radius * 2)
}
export function gradient(ctx, y, h, ...colors) {
  const g = ctx.createLinearGradient(0, y, 0, y + h)
  colors.forEach((v, i) => g.addColorStop(i / (colors.length - 1), v))
  return g
}
export function dot(ctx, x, y, r, c) {
  ctx.fillStyle = c
  ctx.beginPath()
  ctx.arc(x, y, r, 0, Math.PI * 2)
  ctx.fill()
}
function leaf(ctx, x, y, angle, length, color, width = 0.23) {
  ctx.save()
  ctx.translate(x, y)
  ctx.rotate(angle)
  ctx.scale(length, length * width)
  paint(ctx, 'M0 0Q.4 -1.35 1 -.15Q.48 .9 0 0', color)
  ctx.restore()
}

function creeper(ctx, x, y, length, rng, ink, mid) {
  const phase = rng() * 6
  let px = x,
    py = y
  for (let i = 6; i < length; i += 6) {
    const u = x + Math.sin(phase + i * 0.076) * 5
    paint(ctx, 'M' + px + ' ' + py + 'L' + u + ' ' + (y + i), null, ink, 1.3)
    const s = rng() > 0.5 ? 1 : -1
    if (rng() < 0.78) leaf(ctx, u, y + i, 1.48 + s * rng(), (6 + 11 * rng()) * (1 - (i / length) * 0.7), rng() < 0.22 ? mid : ink, 0.4)
    px = u
    py = y + i
  }
}

// A mass of tangled grasses interspersed with clusters of tiny red lilies.
function meadow(ctx, x, y, w, rng, ink, mid, bright, rim) {
  const seed = rng() * 20
  for (let i = 0; i < w; i += 0.72 + rng() * 1.8) {
    const tuft = (Math.sin(i * 0.05 + seed) + 0.5 * Math.sin(i * 0.18) + 2) * 0.5
    const l = (2 + 18 * rng() ** 2) * tuft
    leaf(ctx, x + i, y + 3, -2.36 + rng() * 1.7, l, rng() > 0.35 ? mid : ink, 0.12)
    if (rng() < 0.28) leaf(ctx, x + i, y + 2, -2.8 + rng() * 2.2, l * 1.3, bright, 0.16)
    if (rng() > 0.74) dot(ctx, x + i, y - 1 - rng() * 3, rng() * 1.2, rim)
  }
  for (let i = 0; i < w / 116; i++) {
    const tx = x + 10 + rng() * (w - 20)
    const size = 0.6 + rng() * 0.75
    for (let j = 0; j < 7; j++) {
      const px = tx + j * 3,
        py = y - 8
      const u = px + (j - 2) * 5 * size
      const v = py - (6 + rng() * 25) * size
      paint(ctx, 'M' + px + ' ' + y + 'Q' + px + ' ' + v + ' ' + u + ' ' + v, null, mid, 1)
      for (let k = 0; k < 4; k++) leaf(ctx, px, py + rng() * 10, -3 + rng() * 2.9, (6 + rng() * 14) * size, k % 2 ? ink : bright, 0.24)
      if (j % 3 === 0) continue
      for (let k = 0; k < 6; k++) {
        const c = ['#811333', '#ad123e', '#ec2441', '#ff4954', '#ffa062', '#ff3552'][k]
        leaf(ctx, u, v, -3.45 + k * 0.67, (3 + rng() * 5) * size, c, 0.44)
      }
      dot(ctx, u, v - 2, 1.15, '#ffd48c')
    }
  }
}

function ledge(ctx, p, palette, rng) {
  const { x, y, w, ground } = p
  const [ink, mid, bright, rim] = palette
  const height = ground ? 740 - y : 32
  ctx.save()
  ctx.translate(x, y)
  // Ruined blades of stone beneath the coping.
  for (let i = 1; i < w - 10;) {
    const l = Math.min(14 + rng() * 45, w - i)
    const h = ground ? height : 15 + rng() ** 2 * 37 + 18 * Math.sin((Math.PI * i) / w)
    const path = 'M' + i + ' 6h' + l + 'l-3 ' + h * 0.73 + 'l-' + l * 0.56 + ' ' + h * 0.27 + 'l-' + l * 0.34 + ' -6Z'
    paint(ctx, path, ink)
    paint(ctx, 'M' + (i + 1) + ' 12l' + l * 0.34 + ' 2l-4 ' + h * 0.55 + 'Z', mid)
    i += l - 0.4
  }
  if (ground) {
    ctx.fillStyle = gradient(ctx, 0, 110, mid, ink, '#030815')
    ctx.fillRect(1, 6, w - 2, height)
    for (let row = 0; row < 5; row++) {
      const top = row * 24 + 16
      for (let i = 2; i < w - 3;) {
        const l = Math.min(28 + rng() * 60, w - i - 1)
        const d = 'M' + i + ' ' + top + 'l' + l * 0.81 + ' -1l' + l * 0.19 + ' 5l-3 15l-' + (l - 6) + ' 3l-3 -6Z'
        paint(ctx, d, rng() < 0.75 ? ink : mid, '#040b19', 1.8)
        paint(ctx, 'M' + (i + 4) + ' ' + (top + 2) + 'h' + l * 0.69 + 'l-10 2Z', mid)
        i += l
      }
    }
    ctx.fillStyle = gradient(ctx, 18, 80, '#02081a00', '#030715bf', '#020514fa')
    ctx.fillRect(1, 18, w - 2, height)
  }
  ctx.fillStyle = ink
  ctx.fillRect(0, 0, w, 18)
  for (let i = 0; i < w - 3;) {
    const l = Math.min(27 + rng() * 52, w - i)
    const d = 'M' + (i + 1) + ' 1h' + (l - 2) + 'l-2 10l-6 3h-' + Math.max(1, l - 15) + 'l-5 -3Z'
    paint(ctx, d, gradient(ctx, 0, 14, bright, mid, ink))
    paint(ctx, 'M' + (i + 1) + ' 1h' + (l - 2) + 'l-6 2h-' + Math.max(0, l - 12) + 'Z', rim)
    for (let j = 0; j < l * 0.22; j++) leaf(ctx, i + rng() * l, 4 + rng() * 9, rng() * 0.6 - 0.3, rng() * 8, rng() < 0.5 ? mid : ink, 0.35)
    i += l
  }
  ctx.fillStyle = mid
  ctx.fillRect(3, 16, w - 6, 1.3)
  for (let i = 2; i < w; i += rng() * 39 + 7) {
    const l = 12 + rng() ** 2 * (ground ? 107 : 70)
    creeper(ctx, i, 4, l, rng, ink, mid)
  }
  meadow(ctx, 0, 0, w, rng, ...palette)
  ctx.restore()
}

function gate(ctx, door, palette) {
  ctx.save()
  ctx.translate(door.x, door.y)
  const [ink, mid, bright] = palette
  const brass = '#c29c62'
  haze(ctx, 0, -80, 135, '#0b132fc0')
  for (const s of [-1, 1]) {
    ctx.save()
    ctx.scale(s, 1)
    paint(ctx, 'M0 0V-171Q20 -157 52 -131V-164L61 -133V-111L72 -118L62 -92V0Z', ink, mid, 3)
    paint(ctx, 'M3 -2V-158Q43 -129 43 -95V0', mid, bright, 2)
    paint(ctx, 'M0 -8V-146Q39 -120 39 -92V-3', ink, brass, 1.4)
    paint(ctx, 'M0 -139Q33 -116 33 -90V-5M55 -124V-13M60 -119V-13M1 -169L14 -183L3 -153', null, bright, 1)
    paint(ctx, 'M44 -2V-101L38 -108H67L61 -98V-20L69 -8V-2Z', ink, mid, 2)
    paint(ctx, 'M47 -98V-24L51 -43V-94ZM56 -160L58 -140L53 -129ZM39 -109H67L58 -105H45Z', brass)
    for (let i = 0; i < 3; i++) paint(ctx, 'M40 ' + -i * 5 + 'h28l-3 -4h-22Z', mid, ink)
    paint(ctx, 'M0 -195L7 -173L0 -156L-1 -173Z', ink, brass)
    ctx.restore()
  }
  ctx.restore()
}

// Closest foliage silhouettes frame the corners, below the playfield.
function fronds(ctx, rng, ink) {
  for (const flip of [-1, 1]) {
    ctx.save()
    ctx.translate(flip === 1 ? 0 : 1280, 720)
    ctx.scale(flip, 1)
    for (let j = 0; j < 14; j++) {
      const x = rng() * 250 - 55
      const l = (1.03 - x / 320) * (30 + rng() * 125)
      const off = l * (rng() - 0.36)
      for (let i = 0; i < 17; i++) {
        const f = i / 17
        const u = x + off * f * f,
          v = -f * l
        for (const s of [-1, 1]) leaf(ctx, u, v, -1.7 + s * (1.12 - f * 0.63), (1 - f) * 38 + 6, ink, 0.2)
      }
    }
    ctx.restore()
  }
}

const cold = ['#071428', '#16354a', '#34777b', '#a4edd7']
const violet = ['#0f102b', '#29284d', '#6958a5', '#c6efff']
const hot = ['#1b0b20', '#492035', '#95434c', '#ffbe82']
export function terrain(ctx, room, id) {
  const palette = [cold, violet, violet, cold, hot, hot][id]
  const rng = seeded(id * 543 + 276)
  for (const door of room.doors) gate(ctx, door, palette)
  for (const p of room.platforms) ledge(ctx, p, palette, rng)
  fronds(ctx, rng, '#020512')
}
