// Coordinates are in stage pixels, with the origin at the feet and the actor facing right.
// Only static silhouettes go in the path cache. Ribbons and weapon trails deform every frame.
const ink = '#100f21'
const gold = '#ffcb65'
const light = '#fff6cb'
const tau = Math.PI * 2
const { sin, cos } = Math
const paths = new Map()

function shape(c, d, fill, stroke, weight = 1) {
  let path = d
  if (typeof d === 'string') {
    path = paths.get(d)
    if (!path) {
      path = new Path2D(d)
      paths.set(d, path)
    }
  }
  if (fill) {
    c.fillStyle = fill
    c.fill(path)
  }
  if (stroke) {
    c.strokeStyle = stroke
    c.lineWidth = weight
    c.stroke(path)
  }
}

function linear(c, x1, y1, x2, y2, ...colors) {
  const gradient = c.createLinearGradient(x1, y1, x2, y2)
  colors.forEach((color, i) => gradient.addColorStop(i / (colors.length - 1), color))
  return gradient
}

function glow(c, x, y, r, color, strength = 1) {
  c.save()
  c.globalAlpha *= Math.min(1, strength)
  c.globalCompositeOperation = 'lighter'
  const g = c.createRadialGradient(x, y, 0, x, y, r)
  g.addColorStop(0, color)
  g.addColorStop(1, '#00000000')
  c.fillStyle = g
  c.fillRect(x - r, y - r, r * 2, r * 2)
  c.restore()
}

function glare(c, x, y, w, h = w) {
  c.save()
  c.translate(x, y)
  c.scale(w, h)
  shape(c, 'M-1 0Q-.04 -.04 0 -1Q.04 -.04 1 0Q.04 .04 0 1Q-.04 .04 -1 0', light)
  c.restore()
}

function mirror(c, draw) {
  c.save()
  draw()
  c.scale(-1, 1)
  draw()
  c.restore()
}

function footShadow(c, width) {
  c.save()
  c.scale(1, 0.17)
  const g = c.createRadialGradient(0, 0, 1, 0, 0, width)
  g.addColorStop(0, '#050411ec')
  g.addColorStop(1, '#08061900')
  c.fillStyle = g
  c.fillRect(-width, -width, width * 2, width * 2)
  c.restore()
}

// Two tapered strips follow a delayed wave, lagging behind turns of the shoulders.
function scarf(c, t, running, vy, down) {
  c.save()
  c.translate(-9, -32)
  c.rotate((down ? -0.61 : 0) + Math.max(-0.58, Math.min(0.6, vy * 0.001)))
  c.scale(running ? 1.32 : 1, 1)
  for (const tail of [1, 0]) {
    const length = tail ? 43 : 67
    const vertical = (x) => {
      const u = x / length
      return u * (tail ? 7 : -9) + (2 + u * 5) * (sin(x * 0.11 - t * 5 + tail) + 0.36 * sin(x * 0.17 - t * 8))
    }
    const edge = (x) => (tail ? 4 : 6) * (1 - (0.68 * x) / length)
    const p = new Path2D()
    p.moveTo(0, 0)
    for (let x = 0; x < length; x += 2) p.lineTo(-x, vertical(x) - edge(x))
    p.lineTo(-length - 9, vertical(length) - 4)
    p.lineTo(-length + 6, vertical(length))
    p.lineTo(-length, vertical(length) + 2)
    for (let x = length; x >= 0; x -= 2) p.lineTo(-x, vertical(x) + edge(x))
    p.closePath()
    shape(c, p, tail ? '#ae173c' : linear(c, 0, 0, -length, 0, '#9b0629', '#fd352d', '#ff5542', '#da0539'), '#480c2b', 1.7)
    const trim = new Path2D()
    for (let x = 2; x < length; x += 2) trim.lineTo(-x, vertical(x) - edge(x) + 0.7)
    shape(c, trim, null, tail ? '#ef3446' : '#ffb066', 1.2)
  }
  c.restore()
}

function boot(c, x, y, angle, near) {
  c.save()
  c.translate(x, y)
  c.rotate(angle)
  shape(c, 'M-5 -2L4 -1 3 6 6 9 10 11 10 14 -5 14 -6 9Z', near ? '#273250' : '#14152a', ink, 2)
  shape(c, 'M-5 0L5 -2 4 3 -5 5Z', near ? '#57789b' : '#354566')
  shape(c, 'M-5 4L4 2 M-4 12L9 12', null, near ? gold : '#87523e', 1.5)
  c.restore()
}

function hood(c, t, blink) {
  c.save()
  c.rotate(0.05 * sin(t * 3))
  shape(
    c,
    'M-11 -7Q-29 -14 -31 -27Q-27 -24 -22 -23L-26 -30Q-13 -26 -12 -18L-12 -22Q-7 -16 -11 -7',
    linear(c, -28, -27, -12, -9, light, gold, '#d75b1f'),
    ink,
    1.8,
  )
  shape(c, 'M-29 -26Q-18 -21 -12 -10', null, '#b95727', 1.2)
  c.restore()
  // The cowl is folded around a dark opening rather than a flat face.
  shape(
    c,
    'M-24 -17Q-14 -14 -5 -18Q9 -22 17 -13Q21 -9 22 -2L25 5 21 5Q18 19 1 19Q-13 19 -21 12L-17 10 -24 9 -20 3Q-23 -1 -18 -9Z',
    linear(c, 0, -17, -10, 17, '#fffff8', '#fff3d4', '#9bb9cc', '#506891'),
    ink,
    2.4,
  )
  shape(c, 'M-22 -15Q-11 -11 -3 -17Q-15 -13 -18 3Q-19 -5 -16 -9ZM-21 8Q-12 5 -10 -4Q-9 4 -14 10L0 15 -13 14Z', '#7899b8')
  shape(c, 'M-21 -15Q-14 -13 -6 -16Q12 -23 20 -7', null, '#fffef1', 2)
  shape(c, 'M-11 13Q-5 -4 9 -10Q19 -8 21 2Q21 16 6 18Z', '#0a1021', '#96533f', 2)
  shape(c, 'M-14 12Q-5 -5 9 -11Q15 -11 21 -3L10 -6Q-3 -3 -10 14Z', '#ffe295')
  shape(c, 'M-6 10Q-3 -3 10 -6L20 -2Q10 1 6 7Z', '#242943')
  shape(c, 'M-5 -8L1 -14 4 -9 0 -3Z', '#c46c25', gold, 1.4)
  shape(c, 'M-2 -8L1 -12 2 -9 0 -6Z', light)
  if (!blink) {
    glow(c, 10, 6, 14, '#f55a05', 0.68)
    shape(c, 'M3 2Q10 2 7 11Q2 12 3 2M15 4Q20 0 18 9Q14 13 15 4', '#fffdac')
    shape(c, 'M4 3L6 4 6 9 5 9Z', '#fff')
  }
}

function blade(c, t, charged) {
  const length = charged ? 74 : 49
  c.save()
  shape(c, 'M-11 -2L4 -2 4 2 -11 2Z', '#672740', ink, 2)
  shape(c, 'M-14 0L-10 -4 -7 0 -10 4Z', gold, ink, 1.5)
  c.scale(length / 49, 1)
  shape(c, 'M4 -4L13 -5 49 -1 41 3 5 4Z', '#c4f7ff', ink, 1.8)
  shape(c, 'M7 0L47 -1 39 2 7 4Z', '#548ba6')
  shape(c, 'M7 -4L14 -4 49 -1 32 -1Z', '#fff')
  shape(c, 'M8 0L17 -2 28 -1 16 1Z', '#fff')
  const glint = (t * 0.56) % 1
  if (glint < 0.22 || charged) {
    const x = charged ? 46 : 10 + glint * 160
    glow(c, x, -2, 13, '#5eefff', 0.8)
    glare(c, x, -2, 5, 8)
  }
  c.restore()
  shape(c, 'M9 -11L4 -7 8 -4 14 0 8 4 4 7 9 11 1 8 0 1 0 -1 1 -8Z', gold, ink, 1.6)
  shape(c, 'M2 0L6 -3 10 0 6 3Z', '#25a8a2', light)
}

function sweep(c, time, combo) {
  const u = Math.min(1, Math.max(0, (time - 0.025) / 0.19))
  const a = -1.52 + u * 3
  const b = a - u * 2.7
  if (!u) return
  c.save()
  c.translate(5, -35)
  if (combo) c.scale(1, -1)
  c.globalAlpha *= Math.max(0, Math.min(1, (0.28 - time) * 10))
  c.scale(1, 0.56)
  c.globalCompositeOperation = 'lighter'
  const trail = new Path2D()
  trail.arc(0, 0, 112, b, a)
  for (let i = 1; i <= 16; i++) {
    const f = i / 16,
      angle = a - (a - b) * f
    const r = 112 - (1 - f) * 42
    trail.lineTo(r * cos(angle), r * sin(angle))
  }
  const flash = c.createRadialGradient(0, 0, 70, 0, 0, 112)
  flash.addColorStop(0, '#12459000')
  flash.addColorStop(0.68, '#32daec92')
  flash.addColorStop(1, '#fffae5')
  shape(c, trail, flash)
  for (let i = 0; i < 3; i++) {
    const p = new Path2D()
    p.arc(0, 0, 112 + i * 7, b + i * 0.15, Math.max(a - i * 0.1, b + i * 0.15))
    shape(c, p, null, i === 0 ? '#ffffdd' : '#8de7ea94', i === 0 ? 4 : 1.6)
  }
  c.restore()
}

function wings(c, remain) {
  const u = 1 - remain / 0.3
  c.save()
  c.globalAlpha *= sin(Math.PI * Math.sqrt(u))
  c.translate(-1, -30)
  c.globalCompositeOperation = 'lighter'
  mirror(c, () => {
    c.save()
    c.rotate(-0.8 + 1.6 * u)
    for (let i = 0; i < 5; i++) {
      c.rotate(0.23)
      shape(c, 'M4 3Q21 -23 75 -27Q39 -3 4 3', linear(c, 0, 0, 60, -26, '#11b7ed42', '#91effc', '#fffbb8'))
      c.scale(0.88, 0.9)
    }
    c.restore()
  })
  c.restore()
}

function drawHero(c, h, t) {
  const running = h.action === 'run'
  const dash = h.action === 'dash'
  const slash = h.action === 'attack'
  const down = h.action === 'dead'
  const stride = running ? sin(t * 19) : 0
  const forward = slash ? Math.min(1, h.time * 10) : 0
  const lift = down ? 13 : dash ? 8 : running ? -Math.abs(stride) * 3 : sin(t * 3) * 1.3
  const lunge = (running ? 4 : dash ? 10 : forward * 4) - h.hurt * 32

  if (h.grounded) footShadow(c, 33)
  if (h.wingTime > 0) wings(c, h.wingTime)
  if (dash) {
    c.save()
    c.globalCompositeOperation = 'lighter'
    const tail = Math.min(1, h.time * 14)
    c.scale(tail, 1)
    shape(c, 'M13 -38L-160 -37 -19 -33 -103 -14 -21 -24 9 -20Z', linear(c, 0, 0, -160, 0, '#66ffe5', '#19ddff00'))
    for (let i = 1; i <= 3; i++) {
      c.save()
      c.globalAlpha *= 0.36 / i
      c.translate(-34 * i, -32)
      c.rotate(0.28)
      hood(c, t, false)
      c.restore()
    }
    c.restore()
  }
  if (h.invincible > 0 && !dash && !down && sin(t * 32) < 0) c.globalAlpha *= 0.6
  const jump = !h.grounded && !down
  const front = jump ? 6 : stride * 10
  const back = jump ? -9 : -stride * 10
  boot(c, -7 + back, -14 - (jump ? 6 : Math.max(0, cos(t * 19) * (running ? 6 : 0))), jump ? 0.83 : -back * 0.065, false)
  boot(
    c,
    6 + front,
    -14 - (jump && h.vy < 0 ? 6 : Math.max(0, -cos(t * 19) * (running ? 6 : 0))),
    jump && h.vy < 0 ? -0.47 : -front * 0.045,
    true,
  )
  c.save()
  c.translate(lunge, lift)
  scarf(c, t, running || dash, h.vy, down)
  c.save()
  c.translate(-lunge * 0.6, 0)
  c.rotate(dash ? 0.4 : running ? 0.14 : 0)
  shape(
    c,
    'M-11 -31L9 -31 17 -13 8 -8 3 -12 -3 -5 -8 -9 -24 -8 -17 -16 -22 -13Z',
    linear(c, -13, -31, 2, -7, '#16203e', '#304c70', '#13182f'),
    ink,
    2.4,
  )
  shape(c, 'M-20 -9L-8 -13 -3 -8 2 -15 10 -11 15 -14 M-9 -21L11 -22', null, gold, 1.3)
  shape(c, 'M-12 -30Q-18 -26 -15 -19L-5 -21 -5 -28Z', '#53789c', ink, 2)
  shape(c, 'M-15 -25L-7 -26', null, '#b3f3ff', 1.8)
  c.restore()
  c.save()
  c.translate(0, -47)
  c.rotate(down ? 0.46 : dash ? 0.37 : h.hurt > 0 ? -0.24 : running ? 0.14 : 0)
  hood(c, t, down || t % 3.9 > 3.82)
  c.restore()
  shape(c, 'M-18 -35Q1 -29 17 -32L12 -26Q-1 -22 -12 -28L-20 -23Z', '#e41b33', '#511029', 1.8)
  shape(c, 'M-15 -34Q0 -29 14 -31', null, '#ff9348', 2)
  shape(c, 'M-11 -31L-7 -28 -11 -24 -15 -27Z', gold, light)
  c.restore()

  if (slash) sweep(c, h.time, h.combo)
  const angle = slash
    ? (h.combo ? -1 : 1) * (-1.65 + 3.1 * Math.min(1, h.time / 0.215))
    : dash
      ? -0.09
      : down
        ? 0.15
        : jump
          ? -0.34
          : 0.32 + sin(t * 3) * 0.035
  const handX = lunge + 12 + forward * 11
  const handY = lift - 22 - (slash ? 10 : 0) - (jump ? 2 : 0)
  if (slash) {
    c.save()
    c.translate(handX, handY)
    shape(c, 'M-24 8L-11 -3 -5 -1 -10 6 -21 11Z', '#33415e', ink, 2)
    shape(c, 'M-17 1L-14 8', null, gold, 2)
    c.restore()
  }
  c.save()
  c.translate(handX, handY)
  c.rotate(angle)
  blade(c, t, slash || dash)
  shape(c, 'M-13 -2L-7 -7 -1 -4 0 2 -5 5 -11 3Z', '#283553', ink, 2)
  shape(c, 'M-11 -2L-7 -5 -2 -3M-4 -1L-3 3', null, gold, 1.7)
  c.restore()
  if (h.hurt > 0) glow(c, 0, -31, 47, '#ffa598', h.hurt * 7)
}

function warning(c, x, y, progress) {
  const r = 21 * (1 - progress) + 5
  c.save()
  c.translate(x, y)
  c.globalAlpha *= 0.45 + 0.55 * progress
  const p = new Path2D()
  p.arc(0, 0, r, 0, tau)
  shape(c, p, null, '#ffb457', 1.6)
  glow(c, 0, 0, 24, '#fe310c')
  glare(c, 0, 0, 15 + progress * 19, 13)
  c.restore()
}

function beetle(c, a, t, windup, rushing) {
  footShadow(c, 42)
  const stride = a.action === 'run' ? sin(t * 25) * 5 : 0
  for (let i = -1; i <= 1; i++) {
    c.save()
    c.translate(i * 17 + (i ? stride : -stride), i ? -1 : 0)
    shape(c, 'M-4 -19L-9 -11 -12 0 -7 -1 -3 -9 5 -14Z', ink, '#8e5e6a', 1)
    c.restore()
  }
  c.translate(-windup * 7, windup * 6 + sin(t * 6) * 1.2)
  if (rushing) {
    shape(c, 'M8 -42L-107 -18 -14 -24 -73 -7 8 -9Z', linear(c, 0, 0, -89, 0, '#fb4324', '#ff370000'))
  }
  shape(c, 'M-27 -12Q-27 -36 -6 -37Q19 -39 24 -20L31 -9Q8 -4 -3 -7Z', ink, '#3a1c30', 2)
  shape(
    c,
    'M-30 -17L-36 -29 -26 -25 -32 -44 -15 -37 -11 -50 -3 -40Q13 -39 22 -28Q3 -15 -30 -17Z',
    linear(c, 0, -42, 0, -16, '#dd4357', '#952148', '#180e2f'),
    ink,
    2.8,
  )
  shape(c, 'M-30 -40L-16 -32 -11 -44 -5 -37Q-3 -28 4 -24L-7 -27 -14 -21 -17 -28 -27 -26Z', '#f56558')
  shape(c, 'M-28 -18Q-22 -30 -15 -32L-9 -27 -6 -35 10 -34Q-3 -29 1 -21Z', '#471637')
  shape(c, 'M-32 -19Q-20 -14 0 -20L-5 -29 10 -23', null, '#ff9b74', 1.7)
  shape(
    c,
    'M0 -21Q9 -37 18 -38L19 -31Q34 -32 36 -46Q42 -24 22 -19L16 -11Z',
    linear(c, 0, -15, 29, -34, '#272346', '#623353', '#fd9c72'),
    ink,
    2,
  )
  shape(c, 'M21 -11Q36 -11 40 -23L38 -10 29 -6Z', '#ffc986', ink, 1.6)
  glow(c, 16, -17, 16, '#fc2502')
  shape(c, 'M8 -20L21 -17 15 -13Z', '#fff97f')
  if (windup) warning(c, 24, -17, windup)
}

function moth(c, a, t, windup) {
  c.translate(0, -24)
  c.rotate(windup ? -0.23 : 0.1)
  mirror(c, () => {
    c.save()
    c.rotate(0.33 * sin(t * 16) - 0.35 * windup)
    shape(
      c,
      'M1 0Q15 -15 43 -24L38 -10 43 -10 32 -1Q39 16 22 17L25 31 9 18Z',
      linear(c, 28, -15, 12, 16, '#f68d8f', '#be345b', '#511e46'),
      ink,
      2.4,
    )
    shape(c, 'M2 -1Q25 -15 39 -20L31 -8 37 -9 26 -2Q34 10 18 13L20 21 9 9Z', '#3c183a')
    shape(c, 'M4 -2Q16 -9 32 -15Q25 -2 4 -2M6 3Q27 -4 23 5Q17 14 6 3', '#ef4775')
    shape(c, 'M11 4Q15 0 20 3Q17 10 11 4', gold)
    c.restore()
    shape(c, 'M1 -8Q5 -30 16 -22Q8 -17 6 -8 M3 6L14 12 9 21 10 13 3 12', ink, ink, 1)
  })
  shape(c, 'M-7 -7Q-5 -13 8 -8Q15 -2 9 6L0 21 -9 4Z', ink, '#d56e64', 1.8)
  shape(c, 'M-10 -13L2 -6 11 -14 8 -4 1 4 -9 -4Z', '#fdbd8c', ink, 1.8)
  glow(c, 3, 1, 16, '#fb2c4d')
  shape(c, 'M-5 -3L1 0 9 -4 3 5 -1 5Z', light)
  if (windup) warning(c, 7, 3, windup)
  if (a.action === 'attack') glow(c, 4, 0, 32, '#ff774f')
}

function pinion(c, t, flare) {
  c.save()
  c.rotate(-0.05 + 0.12 * sin(t * 4) - flare * 0.31)
  c.globalCompositeOperation = 'lighter'
  for (let i = 0; i < 6; i++) {
    c.save()
    c.rotate(i * 0.23 + 0.06 * sin(i + t * 7))
    c.scale(1.15 - 0.098 * i, 1)
    shape(
      c,
      'M23 2Q46 -34 88 -36L74 -29Q102 -31 132 -72Q112 -34 119 -27L109 -31Q86 -3 23 2',
      linear(c, 29, 0, 131, -40, '#ffb11a00', '#ed252394', '#ed082411'),
    )
    shape(c, 'M42 -9Q81 -28 86 -23Q100 -27 119 -52Q103 -23 42 -9', linear(c, 52, 0, 103, -38, '#ff310a4d', '#ff7015e1'))
    c.restore()
  }
  c.restore()
}

function greave(c, x, y, angle) {
  c.save()
  c.translate(x, y)
  c.rotate(angle)
  shape(c, 'M-12 -46L12 -49 6 -28 10 -11 23 -4 23 0 -12 0 -14 -12 -9 -25Z', ink, '#553c53', 2)
  shape(c, 'M-13 -50L7 -40 16 -45 8 -17 1 -11 -7 -28Z', linear(c, -13, 0, 12, 0, '#2d2845', '#655074', '#232037'), ink, 3)
  shape(c, 'M-10 -40L3 -33 15 -42M-6 -26L2 -20 11 -29M-9 -6L14 -9 22 -5', null, '#f29757', 2)
  c.restore()
}

function thornBlade(c, rushing, charge) {
  const edge = linear(c, 6, 0, 112, 0, '#ff4521', gold, light)
  shape(c, 'M-40 0L-31 -7 -28 -3 5 -3 5 3 -28 3 -31 7Z', '#55243e', ink, 3)
  if (rushing) {
    c.save()
    c.globalCompositeOperation = 'lighter'
    shape(c, 'M-48 -35L119 0 -48 43 -5 19 -82 1 -8 -19Z', linear(c, -67, -4, 102, 0, '#bd090600', '#fa2e1f86', '#ffb090'))
    c.restore()
  }
  shape(c, 'M5 0L28 -15 25 -9 47 -14 42 -9 115 0 42 9 47 14 25 9 28 15Z', '#50132d', ink, 3)
  shape(c, 'M8 0L33 -6 106 0 33 6Z', '#e12b2a')
  shape(c, 'M11 0L29 -12 25 -8 42 -11 38 -7 107 0 38 7 42 11 25 8 29 12Z', null, edge, 2)
  shape(c, 'M19 0L38 -2 96 0 38 2Z', light)
  shape(c, 'M17 -26L0 -16 3 0 0 16 17 26 10 16 22 17 14 10 30 0 14 -10 22 -17 10 -16Z', '#a54438', gold, 2)
  shape(c, 'M5 0L13 -9 25 0 13 9Z', ink, gold, 1.8)
  shape(c, 'M9 0L14 -5 19 0 14 5Z', '#ff5933')
  glow(c, 23, 0, 32, '#ff4a14', 0.75)
  if (charge) warning(c, 104, 0, charge)
  if (rushing) glare(c, 107, 0, 19, 11)
}

function helm(c, t, charge) {
  c.save()
  c.translate(5, -124)
  c.rotate(0.05 * sin(t * 2.7) + charge * 0.18)
  shape(c, 'M-25 -22L-13 -30 11 -32 23 -19 20 -2 14 12 7 19 -14 9 -21 1Z', ink, '#b76043', 2)
  shape(c, 'M-22 -15L-7 -4 -18 -27 4 -12 10 -27 15 -14 31 -35 24 -13 14 -6 9 1 4 -6 -10 -10 -5 4 -19 -3Z', '#903336', gold, 1.6)
  shape(
    c,
    'M-18 -14Q-39 -25 -37 -55L-26 -34 -19 -45 -6 -26 -4 -58 8 -33 19 -52 23 -34 32 -43 21 -20 10 -11 8 -5Z',
    linear(c, -27, -37, 24, -17, '#76303e', '#ea9941', light),
    ink,
    2.4,
  )
  shape(c, 'M-34 -43L-24 -26 -19 -34 -5 -21 -2 -39 7 -24 17 -38 16 -20 8 -12Z', '#93293c')
  shape(c, 'M3 -22L8 -34 13 -22 8 -11Z', '#ff5127', light, 1.8)
  shape(c, 'M-15 -1L4 5 10 16 0 11 -17 6 -25 -4Z', '#583449', '#eaa958', 1.8)
  shape(c, 'M-4 -5L8 -2 20 -7 15 0 8 2Z', '#ffb228')
  glow(c, 10, -3, 24, '#f73205')
  glare(c, 11, -3, 21, 5)
  c.restore()
}

function boss(c, a, t, windup, rushing) {
  const enrage = a.phase === 2
  const nova = a.move === 'nova'
  const spread = nova ? windup : 0
  const gait = a.action === 'run' ? sin(t * 12) : 0
  const bend = windup * 8 + (rushing ? 12 : 0) + sin(t * 3) * 2
  const lunge = rushing ? 22 : -windup * 11
  footShadow(c, 80)
  if (enrage || spread > 0) {
    c.save()
    c.translate(lunge, -103 + bend)
    c.globalAlpha *= enrage ? 1 : spread
    mirror(c, () => pinion(c, t, spread))
    c.restore()
  }
  // The split cloak trails behind the shoulders, with the feet staying planted.
  c.save()
  c.translate(lunge, bend)
  c.rotate(rushing ? 0.38 : 0.05 * sin(t * 5))
  shape(
    c,
    'M20 -110Q-49 -131 -64 -66Q-80 -25 -112 -43L-91 -25 -109 -25Q-80 -5 -53 -21L-59 -11 -21 -32 32 -18Z',
    linear(c, -67, -107, -62, -12, '#b11d46', '#4e1943', '#1c102c'),
    ink,
    3,
  )
  shape(c, 'M-94 -28Q-54 -27 -50 -68L-53 -47 -20 -84Q-48 -17 -94 -28', '#741634')
  shape(c, 'M-100 -33Q-78 -17 -54 -48M-90 -17L-43 -22', null, '#e65949', 1.6)
  c.restore()
  greave(c, -28 + gait * 12, -Math.max(gait * 7, 0), -0.2 - gait * 0.2)
  greave(c, 21 - gait * 12, -Math.max(-gait * 7, 0), 0.09 + gait * 0.2)
  c.save()
  c.translate(lunge, bend)
  shape(
    c,
    'M-32 -102L24 -108 29 -66 43 -28 14 -32 0 -13 -14 -34 -47 -27 -25 -72Z',
    linear(c, -20, -83, -10, -20, '#51405f', '#201329', ink),
    ink,
    3.8,
  )
  shape(c, 'M-25 -70L-41 -33 -14 -41 0 -21 12 -46 37 -35 26 -68', null, '#c27a5c', 2)
  shape(c, 'M-27 -87L-3 -64 25 -86 9 -53 -3 -46 -16 -55Z', '#965037', ink, 2)
  shape(c, 'M-15 -62L-3 -56 10 -65M-6 -54L-3 -49 1 -55', null, '#f1a55f', 1.8)
  c.save()
  c.translate(-42, -84)
  c.rotate(0.28 + 0.26 * windup + 0.1 * sin(t * 4))
  shape(c, 'M-8 -7L9 -4 5 17 10 29 7 39 5 31 1 43 -2 32 -7 41 -10 29 -15 12Z', linear(c, -13, 0, 7, 0, '#7f405c', '#3d2749', ink), ink, 2.4)
  shape(c, 'M-15 9L-4 14 7 10 -6 22ZM-9 24L-1 28 9 23', null, '#ee9357', 2)
  c.restore()
  shape(c, 'M-31 -115L1 -105 38 -117 24 -81 -3 -65 -24 -81Z', linear(c, -19, -112, 17, -69, '#73658a', '#252039', '#160f26'), ink, 3)
  shape(c, 'M-26 -94L0 -75 28 -96M-34 -110L0 -85 32 -109', null, '#c48860', 2)
  shape(c, 'M-9 -92L0 -106 10 -92 0 -77Z', '#ad1427', gold, 2)
  glow(c, 0, -93, 22, '#ff5520')
  shape(c, 'M-4 -93L1 -101 6 -93 1 -84Z', light)
  mirror(c, () => {
    shape(
      c,
      'M19 -106Q37 -125 58 -136L52 -117 62 -119 58 -109 69 -94 43 -79 24 -91Z',
      linear(c, 33, -115, 43, -88, '#9b5266', '#39243d', '#241833'),
      ink,
      3,
    )
    shape(c, 'M24 -106L54 -129 43 -110 58 -113 52 -106 64 -96 45 -101 39 -92Z', '#d58d54')
    shape(c, 'M28 -96L43 -84 63 -94', null, gold, 2)
  })
  helm(c, t, windup)
  c.restore()

  const sx = lunge + 32 + (rushing ? 3 : 0)
  const sy = bend - 58 - (nova ? spread * 50 : windup * 11)
  const arm = new Path2D()
  arm.moveTo(lunge + 42, bend - 87)
  arm.lineTo(lunge + 48, bend - 72)
  arm.lineTo(sx, sy)
  shape(c, arm, null, ink, 23)
  shape(c, arm, null, '#5e3b59', 15)
  c.save()
  c.translate(sx, sy)
  c.rotate(rushing ? -0.04 : 0.43 - windup * (nova ? 1.83 : 1.04))
  thornBlade(c, rushing, nova ? 0 : windup)
  shape(c, 'M-20 -7L0 -12 1 10 -12 10 -21 3Z', '#523853', ink, 3)
  shape(c, 'M-14 -7L-10 5M-6 -8L-3 6', null, gold, 2)
  c.restore()
  if (spread) {
    c.save()
    c.translate(0, -82)
    c.rotate(t * 2)
    for (let i = 0; i < 8; i++) {
      c.rotate(tau / 8)
      const r = 125 - 55 * spread
      glow(c, r, 0, 25, '#fe4313', spread)
      glare(c, r, 0, 12 * spread, 5 * spread)
    }
    warning(c, 0, 0, spread)
    c.restore()
  }
}

function projectile(c, p, t) {
  c.save()
  c.translate(p.x, p.y)
  c.rotate(Math.atan2(p.vy, p.vx))
  c.scale(p.r / 10, p.r / 10)
  const nova = p.kind === 'nova'
  const aura = nova ? '#fd3920' : '#ff2467'
  glow(c, 0, 0, 29, aura)
  shape(c, 'M8 0Q0 -18 -46 0Q-25 -3 -12 3L-25 6Q-2 11 8 0', linear(c, -42, 0, 0, 0, aura + '00', aura))
  c.rotate(t * 7)
  shape(c, 'M-12 0L-4 -5 0 -12 4 -5 12 0 4 5 0 12 -4 5Z', aura, nova ? '#ffbf43' : '#ff9fc6', 1.8)
  shape(c, 'M0 -7L6 0 0 7 -6 0Z', light)
  c.restore()
}

export function drawActors(c, world, t) {
  c.save()
  c.lineJoin = 'round'
  c.lineCap = 'round'
  for (const a of world.enemies) {
    if (a.hp <= 0) continue
    c.save()
    c.translate(a.x, a.y)
    c.scale(a.face, 1)
    const windup = a.action === 'windup' ? Math.min(1, a.time / a.duration) : 0
    const rushing = a.action === 'attack' && a.move === 'rush'
    const big = a.kind === 'boss'
    if (big) boss(c, a, t, windup, rushing)
    else if (a.kind === 'beetle') beetle(c, a, t, windup, rushing)
    else moth(c, a, t, windup)
    if (a.hurt > 0) glow(c, 0, big ? -80 : -26, big ? 110 : 52, '#fff0cc', a.hurt * 7)
    c.restore()
  }
  for (const p of world.shots) projectile(c, p, t)
  const h = world.hero
  c.translate(h.x, h.y)
  c.scale(h.face, 1)
  drawHero(c, h, t)
  c.restore()
}
