import { paint, dot, haze, gradient } from './terrain.js'

const gold = '#ecc077',
  ivory = '#fff4c6',
  ink = '#101327',
  ice = '#88ffff'
export function star(ctx, x, y, r, color) {
  ctx.save()
  ctx.translate(x, y)
  ctx.scale(r, r)
  paint(ctx, 'M0 -1Q.05 -.05 .72 0Q.06 .06 0 1Q-.06 .06 -.72 0Q-.06 -.06 0 -1', color)
  ctx.restore()
}

function halo(ctx, radius, color, width = 1) {
  ctx.strokeStyle = color
  ctx.lineWidth = width
  ctx.beginPath()
  ctx.arc(0, 0, radius, 0, Math.PI * 2)
  ctx.stroke()
}

export function lantern(ctx, { x, y }, t) {
  const pulse = Math.sin(t * 3)
  ctx.save()
  ctx.translate(x, y)
  haze(ctx, 0, -12, 110, '#ffb44c69')
  // An ornate bronze reliquary, flanked by votive candles.
  for (const s of [-1, 1]) {
    ctx.save()
    ctx.scale(s, 1)
    for (let i = 0; i < 5; i++) {
      const px = 34 + 7 * i,
        py = -13 - (((i * 3 + s) * 5) % 17)
      ctx.fillStyle = gradient(ctx, py, -py, '#f5c780', '#311928')
      ctx.fillRect(px - 2, py, 4, -py)
      dot(ctx, px, py - 3, 2, ivory)
      star(ctx, px, py - 5, 4 + Math.sin(7 * t + i), ivory)
      haze(ctx, px, py - 3, 15, '#ff8b338c')
    }
    paint(ctx, 'M-1 -5L33 -5L29 -16L20 -20L19 -27L10 -31L7 -55L22 -68Q37 -69 36 -90Q26 -78 19 -82L12 -120L0 -156Z', ink, gold, 1.3)
    paint(ctx, 'M0 -38L6 -54L0 -65M8 -49Q59 -52 39 -110C64 -81 45 -44 8 -44M0 -122L9 -100L13 -109L6 -127L0 -148', '#915832', gold, 1.4)
    paint(ctx, 'M16 -126Q42 -93 20 -70Q57 -97 16 -126M19 -58Q43 -58 38 -34Q33 -54 19 -58M28 -19L4 -16L0 -20M0 -28L15 -26L9 -24', gold)
    ctx.restore()
  }
  ctx.translate(0, -94)
  halo(ctx, 31, '#ffb76580')
  halo(ctx, 28, '#ffb76570')
  haze(ctx, 0, 0, 94 + pulse * 10, '#ff7b13cc')
  haze(ctx, 0, 0, 46, '#ffda49')
  ctx.scale(1, 1 + pulse * 0.09)
  paint(ctx, 'M0 -36C6 -19 20 -8 12 7Q10 19 0 22C-32 10 -3 -12 0 -36', '#ffad31', gold)
  paint(ctx, 'M-2 -23Q19 2 0 17Q-14 3 -2 -23', ivory)
  star(ctx, 0, 0, 19, 'white')
  for (let i = 0; i < 10; i++) {
    const f = (t * 0.42 + i * 0.18) % 1
    dot(ctx, Math.sin(i * 54 + t * 2) * (9 + 21 * f), 10 - 80 * f, 1.9 * (1 - f), ivory)
  }
  ctx.restore()
}

export function portal(ctx, door, open, t) {
  ctx.save()
  ctx.translate(door.x, door.y - 76)
  const c = open ? ice : gold
  ctx.fillStyle = gradient(ctx, -52, 128, '#0c173400', open ? '#09618c91' : '#211738', open ? '#80efffe5' : '#bc614968')
  ctx.fillRect(-32, -46, 64, 120)
  haze(ctx, 0, 0, 80, open ? '#30fff882' : '#faae5033')
  halo(ctx, 23, c)
  halo(ctx, 19, c, 0.65)
  if (open) {
    for (let i = 0; i < 13; i++) {
      const f = (i * 0.081 + t * 0.37) % 1
      star(ctx, Math.sin(i * 83 + f) * 26, 75 - f * 126, Math.sin(f * Math.PI) * 4, ice)
    }
    star(ctx, 0, 0, 18, ivory)
    star(ctx, 0, 0, 12, ice)
  } else {
    paint(ctx, 'M-10 -3H10V11H-10ZM-6 -3V-7A6 6 0 1 1 6 -7V-3', ink, c, 2)
    star(ctx, 0, 4, 5, ivory)
  }
  for (const s of [-1, 1]) star(ctx, 0, s * 24, 6, ivory)
  ctx.restore()
}

export function shard(ctx, scale = 1) {
  ctx.save()
  ctx.scale(scale, scale)
  paint(ctx, 'M0 -19L11 -3L0 19L-11 -3Z', '#095b87', '#c1fff8', 1.8)
  paint(ctx, 'M0 -19L0 19L-10 -3Z', '#74fcfa')
  paint(ctx, 'M0 -19L0 3L10 -3Z', '#29b4d2')
  paint(ctx, 'M0 -17L-10 -3L0 3Z', '#ecffff')
  paint(ctx, 'M0 16L4 -4L0 -14L-4 -3Z', '#f4ffff')
  ctx.restore()
}
export function sigil(ctx, kind) {
  if (kind === 'heart') {
    paint(ctx, 'M0 14C-32 -6 -12 -24 0 -10C12 -24 32 -6 0 14', '#fa3459', ivory, 2)
  } else if (kind === 'wing') {
    for (const s of [-1, 1]) {
      ctx.save()
      ctx.scale(s, 1)
      paint(ctx, 'M1 7Q0 -7 23 -16Q23 -8 12 -3L21 -6Q18 2 9 3L15 3L5 10Z', ivory)
      ctx.restore()
    }
  } else paint(ctx, 'M-17 -12L-7 -12L5 0L-7 12L-17 12L-5 0ZM0 -12L10 -12L22 0L10 12H0L12 0Z', ivory)
}
export function pickup(ctx, { x, y, kind }, t) {
  ctx.save()
  ctx.translate(x, y + 5 * Math.sin(t * 2.7 + x))
  const small = kind === 'shard'
  haze(ctx, 0, 0, small ? 51 : 72, small ? '#29ffe9c2' : '#ffb448de')
  if (small) {
    halo(ctx, 23, '#d4ffff70')
    shard(ctx)
  } else {
    dot(ctx, 0, 0, 30, '#171332d9')
    halo(ctx, 29, gold, 2)
    halo(ctx, 34, ivory, 0.7)
    sigil(ctx, kind)
  }
  for (let i = 0; i < 4; i++) {
    const a = t * 1.3 + (i * Math.PI) / 2,
      r = small ? 23 : 34
    star(ctx, Math.cos(a) * r, Math.sin(a) * r, 4 + 2 * Math.cos(a * 3), ivory)
  }
  ctx.restore()
}
