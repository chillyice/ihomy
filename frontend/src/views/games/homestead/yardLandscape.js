import { districts, height, span, yards } from './yardMap'

// 一次绘成的长卷底景。纹理与树形依地段固定，等级、计时和点选都不重绘地貌。
export function paintYard(canvas) {
  const width = districts.length * span
  const ratio = Math.min(1.75, window.devicePixelRatio || 1)
  canvas.width = Math.round(width * ratio)
  canvas.height = Math.round(height * ratio)
  const c = canvas.getContext('2d')
  if (!c) return
  c.scale(canvas.width / width, canvas.height / height)
  c.lineCap = c.lineJoin = 'round'
  let seed = 1828
  const rand = (max = 1) => {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0
    return (seed / 4294967296) * max
  }
  const { sin, cos, PI } = Math
  function wash(top, bottom, ...colors) {
    const g = c.createLinearGradient(0, top, 0, bottom)
    colors.forEach((value, i) => g.addColorStop(i / (colors.length - 1), value))
    return g
  }
  function dot(x, y, w, h, ink, angle = 0) {
    c.beginPath()
    c.ellipse(x, y, w, h, angle, 0, PI * 2)
    c.fillStyle = ink
    c.fill()
  }
  function path(points, ink, size = 0) {
    c.beginPath()
    for (const [x, y] of points) c.lineTo(x, y)
    if (size) {
      c.lineWidth = size
      c.strokeStyle = ink
      c.stroke()
    } else {
      c.closePath()
      c.fillStyle = ink
      c.fill()
    }
  }
  function curve(x, y, w, h, ink, size) {
    c.beginPath()
    c.moveTo(x, y)
    c.quadraticCurveTo(x + w * 0.5, y + h, x + w, y)
    c.strokeStyle = ink
    c.lineWidth = size
    c.stroke()
  }
  const across = (fn, step = 3) => Array.from({ length: Math.ceil(width / step) + 1 }, (_, i) => [i * step, fn(i * step)])
  const fillBelow = (points, ink) => path([...points, [width, height], [0, height]], ink)
  const road = (x) => 237 + 11 * sin(x / 100) - 6 * cos(x / 54)
  const river = (x) => 378 + 11 * cos(x / 78) + 4 * sin(x / 36)
  function tree(x, y, size, kind = 0) {
    const [dark, mid, top] = [
      ['#375c49', '#5c8053', '#98a451'],
      ['#66472d', '#b25b2c', '#e7a443'],
      ['#375750', '#467462', '#7c9a66'],
      ['#7e5140', '#c57857', '#ebb791'],
      ['#5d692d', '#a59935', '#e4c04e'],
    ][kind]
    const lean = (rand() - 0.5) * size * 0.38
    dot(x + 3, y, size * 0.36, size * 0.07, '#35422a3a')
    path(
      [
        [x - 2, y],
        [x + lean * 0.38 - 1.6, y - size * 0.34],
        [x + lean, y - size * 0.78],
        [x + 0.8 + lean * 0.38, y - size * 0.34],
        [x + 2.6, y],
      ],
      '#574330',
    )
    const pine = kind === 2
    for (let i = 0; i < 6; i++) {
      const dx = (i % 2 ? 1 : -1) * size * (6 - i) * 0.032
      const ax = x + (lean * (i + 4)) / 9,
        ay = y - size * (0.38 + i * 0.105)
      path(
        [
          [ax - dx * 0.2, ay + size * 0.15],
          [ax + dx, ay + 2],
          [ax + dx * 1.35, ay],
        ],
        '#503f2d',
        Math.max(1, size * 0.023),
      )
      const w = size * (pine ? 0.23 : 0.24) * (1 - i * 0.085)
      const h = w * (pine ? 0.44 : 0.78)
      dot(ax + dx, ay + 1, w, h, dark)
      for (let j = 0; j < 20; j++) {
        const a = rand(PI * 2)
        const r = Math.sqrt(rand())
        const off = r * sin(a)
        dot(
          ax + dx + w * r * cos(a),
          ay + h * off,
          w * (0.16 + rand(0.4)),
          h * (0.2 + rand(0.48)),
          off < -0.35 ? top : off > 0.41 ? dark : mid,
          rand(0.5) - 0.25,
        )
      }
      for (let j = 0; j < 20; j++)
        dot(ax + dx + rand(2 * w) - w, ay - h * 0.67 + rand(h), rand(1.5), rand(1), rand() > 0.42 ? top : '#f5e19883')
    }
  }
  function rock(x, y, s) {
    dot(x, y + 1, s * 1.18, s * 0.28, '#4e4b3240')
    path(
      [
        [x - s, y],
        [x - s * 0.52, y - s * 0.95],
        [x + s * 0.37, y - s * 0.8],
        [x + s, y],
        [x + s * 0.08, y + s * 0.23],
      ],
      '#6e7564',
    )
    path(
      [
        [x - s, y],
        [x - s * 0.52, y - s * 0.95],
        [x + s * 0.37, y - s * 0.8],
        [x - 0.15 * s, y - s * 0.38],
      ],
      '#a6af90',
    )
    path(
      [
        [x - s * 0.52, y - s * 0.95],
        [x - s * 0.13, y - s * 0.8],
        [x + s * 0.37, y - s * 0.8],
        [x + 0.06 * s, y - s * 0.67],
      ],
      '#e0d9a7',
    )
  }
  // 远山、晨雾、塔影与归雁
  c.fillStyle = wash(0, 105, '#d7e2d5', '#fcf0ce', '#f3e7c6')
  c.fillRect(0, 0, width, height)
  dot(248, 36, 21, 21, '#e68860')
  for (let i = 0; i < 170; i++) dot(rand(width), rand(95), rand(130), rand(5), '#fff9e536')
  for (let j = 0; j < 3; j++) {
    const ridge = (x) => 40 + j * 24 + 18 * sin(x / 69 + j * 3) + 9 * cos(x / 29 - j) + 4 * sin(x / 11) + 2 * sin(x / 4 + j)
    const points = across((x) => ridge(x) + rand(3), 2)
    const inks = ['#839d94', '#58857d', '#51736a']
    fillBelow(points, wash(18 + j * 22, 88 + j * 18, inks[j], '#c4cdb0', '#eef0d3'))
    for (let i = 0; i < 1200; i++) {
      const x = rand(width),
        y = ridge(x)
      path(
        [
          [x, y + 2],
          [x - 3 - rand(6), y + 9 + rand(16)],
          [x - 1, y + 7],
        ],
        '#284c4511',
      )
    }
    if (j === 1)
      for (const offset of [0, 2, 4]) {
        const x = offset * span + 517,
          y = ridge(x) + 6
        for (let k = 0; k < 4; k++) {
          const v = y - k * 8,
            w = 15 - 2 * k
          path(
            [
              [x - w * 0.46, v + 4],
              [x - w * 0.46, v - 7],
              [x + w * 0.46, v - 7],
              [x + w * 0.46, v + 4],
            ],
            '#688178',
          )
          path(
            [
              [x - w, v - 9],
              [x - w * 0.4, v - 9],
              [x, v - 14],
              [x + w * 0.4, v - 9],
              [x + w, v - 9],
              [x + w * 0.66, v - 5],
              [x - w * 0.66, v - 5],
            ],
            '#496c65',
          )
          for (let l = -1; l <= 1; l++) dot(x + l * 3, v - 3, 0.6, 1.4, '#e2d9a8')
        }
        path(
          [
            [x, y - 35],
            [x, y - 45],
          ],
          '#405f58',
          1,
        )
      }
    if (j === 2)
      for (let i = 0; i < 1600; i++) {
        const x = rand(width),
          y = ridge(x) + 4
        path(
          [
            [x - 3, y],
            [x, y - 4 - rand(8)],
            [x + 3, y],
          ],
          '#3c675a70',
        )
      }
    for (let i = 0; i < 130; i++) dot(rand(width), 51 + j * 18 + rand(32), rand(134), rand(6), '#fffbe132')
  }
  for (let j = 0; j < districts.length; j++)
    for (let i = 0; i < 6; i++) {
      const x = j * span + 320 + rand(145),
        y = 14 + rand(37),
        s = 2 + rand(4)
      path(
        [
          [x - s, y - s * 0.5],
          [x - s * 0.35, y - s * 0.38],
          [x, y],
          [x + s * 0.44, y - s * 0.75],
          [x + s, y - s * 0.99],
        ],
        '#334e46',
        1,
      )
    }
  // 田埂与梯田
  const edge = across((x) => 122 + 8 * sin(x / 145) + 5 * cos(x / 48))
  fillBelow(edge, wash(120, 380, '#b3bb7e', '#dbd795', '#c1c07a', '#a7b472'))
  for (let i = 0; i < 1800; i++) {
    const x = rand(width),
      y = rand(258) + 123
    dot(x, y, rand(90), rand(14), ['#fbebae24', '#57855814', '#b58f3a12'][i % 3], 0.09 * sin(x / 65))
  }
  for (let i = 0; i < 32; i++) {
    const x = rand(width),
      y = 145 + rand(195)
    for (let l = 0; l < 6; l++) {
      const field = [
        [x - 43, y + l * 7],
        [x + 28, y + l * 7 - 8],
        [x + 61, y + l * 7 - 1],
        [x - 10, y + l * 7 + 6],
      ]
      path(field, i % 2 ? '#aa983469' : '#7b964878')
      path(field.slice(0, 2), '#f1dc8baa', 1.8)
    }
  }
  for (let i = 0; i < 4600; i++) {
    const x = rand(width),
      y = rand(250) + 127
    path(
      [
        [x - 2, y - 2],
        [x, y],
        [x + 2, y - 3],
      ],
      i % 2 ? '#5c712e4a' : '#fff4bf8a',
      0.9,
    )
  }
  function trail(points, w) {
    path(points, '#98714259', w + 3)
    path(points, '#eed298', w)
    path(points, '#f8e1ae', w * 0.55)
  }
  for (const { x, y } of yards) {
    trail(
      [
        [x, y],
        [x - 22, y + (road(x) - y) * 0.38],
        [x - 33, road(x - 33)],
      ],
      12,
    )
    dot(x, y - 6, 75, 27, '#ab955671')
    dot(x, y - 8, 72, 25, '#ebd298')
    for (let i = 0; i < 105; i++) {
      const a = rand(PI * 2),
        r = rand()
      dot(x + r * 72 * sin(a), y - 7 + r * 26 * cos(a), rand(3), rand(1.3), '#98653340')
    }
  }
  trail(across(road), 19)
  for (let i = 0; i < 2000; i++) {
    const x = rand(width)
    dot(x, road(x) + rand(18) - 9, rand(3), rand(1.5), i % 2 ? '#b9996361' : '#fff8d8a9')
  }
  // 河岸水色、水纹与往来舟桥
  const bank = across((x) => river(x) + rand(3))
  fillBelow(bank, '#7f784c')
  fillBelow(
    bank.map(([x, y]) => [x, y + 6]),
    wash(365, height, '#629787', '#80bbb0', '#5b9c9b'),
  )
  path(bank, '#ead995', 2.4)
  for (let i = 0; i < 1800; i++) {
    const x = rand(width),
      y = river(x) + 7 + rand(63)
    dot(x, y, rand(14), 0.3 + rand(0.9), i % 3 ? '#d4ecce77' : '#37736f43')
  }
  for (let i = 0; i < 550; i++) {
    const x = rand(width)
    rock(x, river(x) + 3, 2 + rand(7))
  }
  function skiff(x, y) {
    dot(x, y + 3, 42, 4, '#30565080')
    path(
      [
        [x - 40, y - 9],
        [x - 24, y - 5],
        [x + 24, y - 5],
        [x + 39, y - 9],
        [x + 26, y + 1],
        [x - 30, y + 1],
      ],
      '#5c3620',
    )
    path(
      [
        [x - 38, y - 9],
        [x - 17, y - 5],
        [x + 23, y - 5],
        [x + 36, y - 9],
      ],
      '#e4ae61',
      2,
    )
    dot(x + 6, y - 11, 13, 9, '#69411e')
    for (let i = 0; i < 19; i++) curve(x - 5 + i * 0.9, y - 6, 21, -26, i % 5 ? '#c29756' : '#754927', 2)
    path(
      [
        [x - 16, y - 5],
        [x - 16, y - 29],
        [x - 11, y - 29],
      ],
      '#64492a',
      1.8,
    )
    dot(x - 10, y - 23, 3, 5, '#c74423')
    dot(x - 11, y - 24, 1, 3, '#fecf70')
    for (let i = 0; i < 4; i++) dot(x - 14 + rand(28), y + 5 + rand(6), rand(26), 0.65, '#feefbb')
  }
  for (let j = 0; j < districts.length; j++) {
    const base = span * j
    const x = base + 340,
      y = river(x)
    trail(
      [
        [x - 55, road(x - 55)],
        [x - 41, 272],
        [x + 2, 315],
        [x, y],
      ],
      17,
    )
    for (let i = 0; i < 21; i++) {
      const v = y - 8 + i * 3.6,
        k = Math.sin((i / 20) * PI),
        h = v - 10 * k
      path(
        [
          [x - 21, h],
          [x + 20, h],
        ],
        i % 2 ? '#a16a38' : '#be8850',
        4,
      )
      if (i % 4 === 0) {
        for (const z of [-19, 19]) {
          path(
            [
              [x + z, h + 3],
              [x + z, h - 14],
            ],
            '#723f2b',
            3,
          )
          dot(x + z, h - 14, 2.4, 1.9, '#f3c878')
        }
      }
    }
    for (const z of [-19, 19])
      path(
        Array.from({ length: 21 }, (_, i) => [x + z, y - 17 + i * 3.6 - 10 * sin((i / 20) * PI)]),
        '#833b25',
        2.5,
      )
    skiff(base + 583, river(base + 583) + 31)
    for (let k = 0; k < 28; k++) {
      const a = base + rand(span)
      tree(a, 132 + rand(19), 24 + rand(35), k % 4 === 0 ? (j + 1) % 5 : 2)
    }
    for (let k = 0; k < 3; k++) {
      const a = base + k * 260
      for (const [u, v] of [
        [214, 187],
        [51, 328],
      ]) {
        rock(a + u - 16, v, 10)
        for (let l = 0; l < 3; l++) tree(a + u + 23 * l - 18, v + rand(12), 45 + rand(45), l === 1 ? 2 : [0, 4, 0, 1, 3][j])
      }
      for (let l = 0; l < 10; l++) {
        const b = a + 20 + rand(220)
        const v = river(b) - 2
        for (let n = 0; n < 6; n++)
          path(
            [
              [b, v],
              [b + rand(12) - 6, v - rand(13)],
            ],
            '#707c36',
            1.5,
          )
      }
    }
    for (let l = 0; l < 9; l++) {
      const a = base + 42 + rand(91)
      tree(a, height + 19, 40 + rand(37), l % 2 ? 0 : 1)
    }
  }
  for (let i = 0; i < (width * height) / 22; i++) {
    c.fillStyle = i % 2 ? '#47412813' : '#fffde921'
    c.fillRect(rand(width), rand(height), 1.25, 1.15)
  }
}
