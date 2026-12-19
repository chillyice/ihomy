// 只在第一次绘制时生成各色玻璃球精灵。颜色之外，中心纹章也能区分球种。
export const BOMB = 9
export const colors = [
  null,
  ['#ffbdab', '#ff425d', '#b20a48', '#ff668a'],
  ['#fff8a4', '#ffcb23', '#df6700', '#ffde59'],
  ['#b2f8ff', '#22bfff', '#1548cb', '#45dfff'],
  ['#c5ffb2', '#3ee589', '#00836f', '#8fff8e'],
  ['#eccaff', '#b566fc', '#5714b6', '#f593ff'],
  ['#ffdcca', '#ff8a30', '#e43714', '#ffad54'],
  ['#ffffaf', '#ffaf1e', '#e65913', '#ffe067'],
  ['#b7d4da', '#7392a1', '#33406a', '#8dbed6'],
  ['#a09aff', '#5043a3', '#25145f', '#b576ff'],
]
const emblems = [
  '',
  'M0 9 C-19 -3 -5 -12 0 -5 C5 -12 19 -3 0 9Z',
  'M0 -10 Q2 -2 9 0 Q2 2 0 10 Q-2 2 -9 0 Q-2 -2 0 -10Z',
  'M0 -10 C-2 -6 -8 -2 -7 3 A7 7 0 0 0 7 3 C8 -2 2 -6 0 -10Z',
  'M-6 7 Q-11 -7 8 -8 Q9 7 -4 8 L3 -2Z',
  'M4 -9 A9 9 0 1 0 9 4 A8 8 0 0 1 4 -9Z',
  'M-3 -3 Q-12 -13 -3 -8 Q0 -15 3 -8 Q12 -13 6 -3 Q15 2 6 4 Q10 13 0 7 Q-10 13 -6 4 Q-15 2 -3 -3Z',
]
export function disc(ctx, x, y, radius, fill, stroke, lineWidth = 1) {
  ctx.beginPath()
  ctx.arc(x, y, radius, 0, Math.PI * 2)
  if (fill) {
    ctx.fillStyle = fill
    ctx.fill()
  }
  if (stroke) {
    ctx.strokeStyle = stroke
    ctx.lineWidth = lineWidth
    ctx.stroke()
  }
}
function oval(ctx, x, y, w, h, rotation, fill) {
  ctx.beginPath()
  ctx.ellipse(x, y, w, h, rotation, 0, Math.PI * 2)
  ctx.fillStyle = fill
  ctx.fill()
}
function shape(ctx, d, fill, stroke, width = 1) {
  const path = new Path2D(d)
  if (fill) {
    ctx.fillStyle = fill
    ctx.fill(path)
  }
  if (stroke) {
    ctx.strokeStyle = stroke
    ctx.lineWidth = width
    ctx.stroke(path)
  }
}
function surface(ctx, palette) {
  const grad = ctx.createRadialGradient(-5, -9, 0, 0, 0, 20)
  ;[0, 0.48, 0.85, 1].forEach((offset, i) => grad.addColorStop(offset, palette[i]))
  return grad
}
function starfish(ctx) {
  shape(ctx, 'M-4 -6 Q0 -20 4 -6 Q20 -7 7 3 Q12 18 0 9 Q-13 18 -7 3 Q-20 -7 -4 -6Z', '#ffbc2b', '#df630d', 2)
  oval(ctx, -3.6, 1, 1.35, 2, 0, '#732b34')
  oval(ctx, 3.6, 1, 1.35, 2, 0, '#732b34')
  shape(ctx, 'M-2 4 Q0 7 2 4', null, '#732b34', 1.2)
  disc(ctx, -6, 3, 1.4, '#ff8154')
  disc(ctx, 6, 3, 1.4, '#ff8154')
}
function createSprite(value) {
  const sprite = document.createElement('canvas')
  sprite.width = sprite.height = 192
  const ctx = sprite.getContext('2d')
  ctx.setTransform(4, 0, 0, 4, 96, 96)
  ctx.lineJoin = ctx.lineCap = 'round'
  const color = value % 10
  const palette = colors[color]
  disc(ctx, 0, 1.3, 19.5, '#00113891')
  if (color === 8) {
    shape(ctx, 'M-18 -6 L-9 -17 L6 -18 L17 -8 L18 6 L8 17 L-7 18 L-18 8Z', surface(ctx, palette), '#364666', 1.6)
    shape(ctx, 'M-18 -6 L-9 -17 L6 -18 L11 -13 L-5 -12 L-12 -4 L-12 5Z', '#c6eff990')
    shape(ctx, 'M-5 18 L9 6 L17 -6 L18 6 L8 17Z', '#28325f85')
    shape(ctx, 'M-6 -15 L-2 -5 L-5 0 L3 7 L1 13 M-5 0 L-10 1', null, '#2d437bae', 2)
    return sprite
  }
  disc(ctx, 0, 0, 19.3, color === 7 ? '#6ad5ff90' : surface(ctx, palette), color === 7 ? '#fff9a4' : palette[0], 1.15)
  oval(ctx, 0, -8, 14, 9, 0, '#ffffff25')
  shape(ctx, 'M-14 8 Q0 20 15 7 Q4 26 -14 8', '#ffffff52')
  if (emblems[color]) {
    ctx.translate(0, 1.5)
    shape(ctx, emblems[color], '#ffffff80', '#ffffff66', 0.7)
    ctx.translate(0, -1.5)
  } else if (color === 7) starfish(ctx)
  else if (color === BOMB) {
    shape(ctx, 'M3 -13 L-9 2 L-2 2 L-4 13 L10 -4 L3 -4Z', '#fff89e', '#ffae2f', 1.35)
    disc(ctx, 0, 0, 17, null, '#ffbc47', 1.5)
  }
  oval(ctx, -8.7, -11, 5.7, 2.65, -0.6, '#ffffffee')
  disc(ctx, -14, -4, 1.7, '#ffffffc0')
  oval(ctx, 11, 10, 3.3, 1.45, -0.72, '#ffffff96')
  if (value > 10) {
    shape(ctx, 'M-20 -11 L-5 -20 L14 -16 L20 2 L10 18 L-12 18 L-20 6Z', '#d4fcff3b', '#dbffff', 1.9)
    shape(ctx, 'M-20 -11 L-5 -20 L14 -16 L-8 -8 L-20 6Z M-12 18 L6 9 L14 -16 L20 2 L10 18Z', '#e7ffff9c')
    shape(ctx, 'M-5 -20 L-8 -8 L-3 -3 L-7 1 M6 9 L10 18 M6 9 L20 2', null, 'white', 1.2)
  }
  return sprite
}
const sprites = new Map()
export function drawOrb(ctx, x, y, value, radius = 20) {
  if (!sprites.has(value)) sprites.set(value, createSprite(value))
  const size = radius * 1.2
  ctx.drawImage(sprites.get(value), x - size, y - size, size * 2, size * 2)
}

// 贝壳铜炮，旋转部分与瞄准轨迹共用同一弧度。
export function drawLauncher(ctx, x, y, angle, orb, recoil) {
  ctx.save()
  ctx.translate(x, y)
  ctx.lineJoin = 'round'
  ctx.lineCap = 'round'
  oval(ctx, 0, 34, 52, 9, 0, '#00143f68')
  shape(ctx, 'M-46 29 Q-46 18 -32 18 L32 18 Q46 18 46 29 Q46 36 38 36 H-38 Q-46 36 -46 29Z', '#246498', '#071e4b', 3)
  shape(ctx, 'M-42 26 H42', null, '#69dfde', 4)
  for (const sign of [-1, 1]) {
    ctx.save()
    ctx.scale(sign, 1)
    shape(ctx, 'M29 22 Q48 8 44 -10 Q32 -4 22 -6Z', '#47decb', '#153669', 3)
    shape(ctx, 'M30 11 L38 0', null, '#bdffdf', 2)
    ctx.restore()
  }
  ctx.rotate(angle)
  ctx.translate(0, recoil)
  const metallic = ctx.createLinearGradient(-21, 0, 21, 0)
  ;['#dc6524', '#ffca50', '#fff5a2', '#ffc748', '#ca551e'].forEach((v, i) => metallic.addColorStop(i / 4, v))
  shape(ctx, 'M-16 -42 H16 L23 -14 H-23Z', metallic, '#122e56', 3)
  shape(ctx, 'M-16 -34 H16 V-26 H-16Z', '#13959d', '#123a67', 1.5)
  shape(ctx, 'M-21 -48 Q-22 -49 -18 -49 H18 Q22 -49 22 -46 V-40 Q22 -37 18 -37 H-18 Q-22 -37 -22 -41Z', metallic, '#183565', 2.4)
  disc(ctx, 0, 0, 31, metallic, '#0e2d5a', 3)
  disc(ctx, 0, 0, 25.5, '#111f52', '#fff1a7', 1.6)
  ctx.rotate(-angle)
  if (orb) drawOrb(ctx, 0, 0, orb, 22)
  ctx.restore()
}
