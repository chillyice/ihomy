import { defineComponent, h, useId } from 'vue'

// 图鉴与缩略图共用同一张矢量工笔稿。0 是未制成的图样，1–9 依次增添构件、包边和嵌饰。
// 画布 96 × 96，轮廓用深褐勾线，局部以同一套木纹、钢面和錾金色阶着色。
const ink = '#392820'
const shade = '#351f2355'
const gleam = '#fff6cb'
const cord = '#bc4634'
const silk = '#19776b'
const gold = '#edb753'
const path = (d, fill, stroke = ink, width = 3.2) => h('path', { d, fill, stroke, 'stroke-width': width })
const line = (d, stroke = ink, width = 2) => path(d, 'none', stroke, width)
const tint = (d, fill = shade) => path(d, fill, 'none')
const oval = (cx, cy, rx, ry, fill, stroke = ink, width = 3) => h('ellipse', { cx, cy, rx, ry, fill, stroke, 'stroke-width': width })
const dot = (x, y, r, fill, stroke = ink, w = 2) => oval(x, y, r, r, fill, stroke, w)
const group = (transform, ...children) => h('g', { transform }, children)
const series = (n, draw) => Array.from({ length: n }, (_, i) => draw(i))
const sides = (draw) => [draw(), group('translate(96) scale(-1 1)', draw())]
const rivet = (x, y, r = 3.5) => [dot(x, y, r, gold), dot(x - 1, y - 1, r * 0.4, gleam, 'none')]
function jewel(x, y, size = 1) {
  return group(
    `translate(${x} ${y}) scale(${size})`,
    path('M-10 0 -4 -3 0 -11 4 -3 10 0 4 3 0 11 -4 3Z', gold, ink, 2),
    path('M0 -6 4 0 0 6 -4 0Z', silk, ink, 1.3),
    dot(-1, -2, 1.7, gleam, 'none'),
  )
}
function knot(x, y) {
  return group(
    `translate(${x} ${y})`,
    line('M0 0 Q1 4 -4 7', ink, 3),
    path('M-3 6 Q-2 15 -13 19 L-11 13 -17 14 Q-11 6 -3 6', cord, ink, 2),
    line('M-5 8 -11 14', '#ffc372', 1.5),
    rivet(-3, 6),
  )
}
const metalColors = [
  ['#cfbd94', '#b4a07e', '#887865'],
  ['#d3c7ac', '#9b9080', '#63524c'],
  ['#ece0ba', '#a1a39b', '#595e64'],
  ['#ede7d2', '#989b93', '#41434b'],
  ['#ffda80', '#d58946', '#8f4430'],
  ['#f5f4dc', '#93a9b0', '#414d62'],
  ['#e5f6ea', '#668c9c', '#34384c'],
  ['#fffffa', '#98cfe3', '#4f6791'],
  ['#8295aa', '#344257', '#171d34'],
  ['#cbfcd7', '#3baa95', '#114350'],
]
const woodColors = [
  ['#eacda7', '#bd7a42', '#8a492b'],
  ['#ffcc7e', '#a34e32', '#672c28'],
  ['#ffae79', '#8a3c35', '#46222c'],
]
function gradient(id, colors) {
  return h(
    'linearGradient',
    { id, x1: '10%', x2: '66%', y1: '3%', y2: '100%' },
    colors.map((color, i) => h('stop', { offset: [0, 0.54, 1][i], 'stop-color': color })),
  )
}

function longHandle({ t, wood, metal, band }, transform = 'rotate(40 48 48)') {
  return group(
    transform,
    path('M43 10 53 10 53 75 55 91 Q49 97 40 93 L43 74Z', wood),
    line('M46 15 46 72 44 87', '#ffd083', 2),
    t >= 2 && path('M42 59 54 56 54 80 41 83Z', t >= 6 ? silk : cord, ink, 2),
    t >= 2 && line('M43 65 53 62 M43 71 53 68 M42 77 53 74', t >= 6 ? gold : gleam, 1.7),
    t >= 3 && path('M39 25 57 25 55 41 48 45 41 41Z', metal, ink, 2.4),
    t >= 4 && line('M41 33 55 31 M42 38 54 36', band, 2.5),
    t >= 5 && path('M40 82 55 79 56 91 Q48 98 39 93Z', band, ink, 2.4),
    t >= 6 && rivet(48, 87, 3.8),
    t >= 7 && path('M40 44 48 50 56 44 55 55 48 59 41 55Z', band, ink, 2.4),
    t >= 8 && line('M44 86 48 90 53 85', gleam, 1.6),
    t >= 9 && jewel(48, 48, 0.85),
  )
}

function farmTool({ t, wood, metal, band, edge }, code) {
  const fronts = {
    T_WOOD: () => [
      path(t >= 5 ? 'M34 10 Q51 18 74 5 Q87 17 81 49 Q66 28 34 29Z' : 'M34 11 67 8 Q77 19 75 38 Q60 28 34 28Z', metal),
      path(t >= 5 ? 'M70 8 Q79 22 75 42 L81 49 Q87 21 74 5Z' : 'M61 9 Q69 19 68 34 L75 38 Q77 18 67 8Z', edge, ink, 2),
      line('M54 19 62 16 66 23', gleam, 2.6),
      t >= 7 && line('M55 23 Q59 30 63 26 T69 31', band, 2.8),
    ],
    T_STONE: () => [
      path(t >= 5 ? 'M10 40 Q23 10 46 11 Q77 9 88 43 Q63 13 40 26 L26 32Z' : 'M12 38 Q25 11 48 12 Q71 11 82 38 Q45 10 12 38Z', metal),
      line('M26 24 Q42 10 68 21', gleam, 2.8),
      t >= 3 &&
        path(
          t >= 5
            ? 'M10 40 26 32 29 18 Q18 24 10 40 M88 43 70 28 68 16 Q81 23 88 43'
            : 'M12 38 29 28 31 17 Q18 23 12 38 M82 38 66 28 64 16 Q74 20 82 38',
          edge,
          ink,
          2,
        ),
      t >= 7 && line('M34 18 39 16 M56 16 62 17', band, 4),
    ],
    T_FARM: () => [
      path('M34 12 69 11 74 22 54 27 34 24Z', metal),
      path(t >= 5 ? 'M64 11 Q78 9 87 49 L59 54 Q72 32 64 11Z' : 'M62 12 71 11 80 44 60 47Z', metal),
      line('M69 17 73 35', gleam, 2.6),
      t >= 3 && path(t >= 5 ? 'M63 44 84 39 87 49 59 54Z' : 'M61 39 78 36 80 44 60 47Z', edge, ink, 2),
      t >= 7 && line('M69 34 73 28 78 34', band, 3),
    ],
  }
  return [
    longHandle({ t, wood, metal, band }),
    group(
      'rotate(40 48 48)',
      fronts[code](),
      path('M40 10 54 9 55 29 40 30Z', t >= 3 ? band : wood, ink, 2.5),
      t >= 2 && line('M42 13 53 17 M42 18 53 22 M42 23 52 27', ink),
      t >= 4 && rivet(47, 20, 4.7),
      t >= 6 && path('M35 9 30 12 29 27 36 29Z', band, ink, 2),
      t >= 8 && path('M35 10 26 6 29 19 23 29 36 26Z', gold, ink, 2),
      t >= 9 && jewel(47, 19, 1.2),
    ),
    t >= 6 && knot(45, 40),
  ]
}

function basket({ t, metal, wood, band }, milk = false) {
  const arch = 'M16 45 Q12 11 48 11 Q83 11 80 45'
  return [
    line(arch, ink, 11),
    line(arch, t >= 4 ? band : wood, 5),
    t >= 2 && line('M32 14 Q48 7 64 14', t >= 6 ? cord : ink, 7),
    t >= 3 && line('M37 10 39 15 M46 8 47 13 M55 9 56 14', gleam),
    path(milk ? 'M15 38 81 38 75 82 Q47 92 21 82Z' : 'M7 43 Q47 36 89 43 L74 79 Q49 89 22 79Z', milk || t < 8 ? wood : metal),
    oval(48, 41, milk ? 33 : 39, 10, '#78503b'),
    milk
      ? oval(48, 44, 28, 5, gleam, ink, 1.6)
      : group(
          '',
          path('M45 47 Q25 46 21 24 Q45 24 45 47', silk),
          path('M42 47 Q42 22 68 19 Q68 40 42 47', '#86ac56'),
          line('M48 40 59 29 M36 39 29 31', gleam),
          t >= 5 && path('M53 47 Q72 23 85 33 Q82 47 53 47', silk),
          t >= 7 &&
            group(
              'translate(53 33)',
              series(5, (i) => group('rotate(' + i * 72 + ')', oval(0, -8, 5, 7, t >= 9 ? gleam : cord, ink, 1.5))),
              rivet(0, 0),
            ),
        ),
    line('M23 51 31 80 M38 53 41 83 M59 53 56 83 M73 51 66 80', '#75442f', 2.4),
    t >= 2 && line('M16 59 Q46 69 80 59 M19 68 Q48 78 77 68', milk ? band : gleam, 3),
    t >= 3 && path('M15 67 Q48 77 81 67 L78 77 Q48 87 18 77Z', band, ink, 2.4),
    path('M8 39 Q46 55 88 39 L86 49 Q48 65 10 49Z', t >= 4 ? band : wood),
    line('M17 46 Q40 54 62 51', gleam),
    t >= 4 && sides(() => path('M7 39 15 34 22 43 14 51 9 49Z', band, ink, 2.4)),
    t >= 5 && sides(() => [rivet(22, 51), rivet(27, 74)]),
    t >= 6 && path('M34 54 49 57 59 54 58 75 47 81 36 75Z', t >= 8 ? metal : cord, ink, 2.4),
    t >= 7 && jewel(47, 66),
    t >= 8 && knot(72, 54),
    t >= 9 && sides(() => path('M17 40 3 31 6 46 18 51Z', gold, ink, 2)),
  ]
}

function crook({ t, wood, metal, band }, code) {
  const rod = code === 'T_FISHING'
  const shepherd = code === 'T_RANCH'
  const stem = rod
    ? 'M17 81 Q41 12 85 11'
    : shepherd
      ? 'M23 84 Q31 56 48 26 C62 -4 96 16 77 35 Q65 44 60 31'
      : 'M16 79 58 26 Q75 6 86 33 L87 44'
  return [
    line(stem, ink, rod ? 10 : 14),
    line(stem, rod || (shepherd && t <= 7) ? wood : metal, rod ? 4 : 8),
    line(rod ? 'M24 61 Q47 14 82 10' : shepherd ? 'M42 34 Q60 0 77 18' : 'M42 43 Q74 1 82 30', gleam),
    rod && [
      line('M84 12 Q89 42 73 70 Q69 82 64 72', t >= 7 ? silk : ink, 2.4),
      oval(80, 52, 5, 10, cord, ink, 2.5),
      line('M76 52 84 54', gleam),
      t >= 2 && dot(48, 27, 5, band),
      t >= 3 && dot(65, 17, 4, band),
      t >= 5 && dot(45, 58, 14, metal, ink, 3.2),
      t >= 5 && rivet(45, 58, 6),
      t >= 6 && line('M45 58 51 65 61 62', band, 4.2),
      t >= 7 && path('M72 30 88 23 85 34 91 45 79 42Z', metal, ink, 2.2),
      t >= 8 && jewel(45, 58),
      t >= 9 && path('M65 20 62 7 73 11 80 2 82 14Z', gold, ink, 2),
    ],
    shepherd && [
      t >= 3 && line('M48 30 Q55 19 63 17 M40 42 46 45 M36 50 42 53', band, 4),
      t >= 4 && line('M67 36 66 44'),
      t >= 4 && path('M53 62 Q57 59 57 53 A10 10 0 0 1 77 53 L81 62Z', t >= 7 ? metal : band),
      t >= 4 && rivet(67, 64, 3.8),
      t >= 6 && line('M60 56 75 54', gold, 3.4),
      t >= 7 && jewel(66, 21),
      t >= 9 && path('M60 13 54 4 67 8 77 3 76 14Z', gold, ink, 2),
    ],
    !rod &&
      !shepherd && [
        path('M79 32 91 31 91 52 86 47 79 55Z', t >= 3 ? band : metal),
        t >= 3 && path('M50 24 61 32 56 39 44 30Z', band, ink, 2),
        t >= 5 && line('M79 34 90 35 M81 40 90 41', gleam),
        t >= 7 && path('M65 15 67 6 76 14 72 26 61 31Z', metal),
        t >= 9 && jewel(71, 19),
      ],
    group(
      rod ? 'translate(22 69) rotate(23)' : shepherd ? 'translate(27 68) rotate(24)' : 'translate(25 68) rotate(37)',
      path('M-6 -15 6 -15 8 17 -8 17Z', t >= 2 ? cord : wood),
      t >= 2 && line('M-6 -10 6 -7 M-6 -3 6 1 M-6 4 6 8', t >= 5 ? gold : gleam),
      t >= 4 && path('M-8 -17 8 -17 8 -10 -8 -10Z', band, ink, 2),
      t >= 5 && path('M-9 10 9 10 8 20 -8 20Z', metal, ink, 2),
      t >= 8 && jewel(0, 0, 0.92),
    ),
    t >= 6 && knot(46, 34),
  ]
}

function pot({ t, metal, band, edge }, elixir = false) {
  return [
    elixir && [
      sides(() => path('M22 63 37 67 26 89 17 89Z', band)),
      t >= 4 && path('M41 69 55 69 52 93 44 93Z', band),
      path('M18 37 Q48 4 78 37Z', t < 3 ? cord : metal),
      t >= 2 && path('M37 18 Q43 11 48 18 Q55 11 59 18 L57 23 39 23Z', band),
      t >= 3 && dot(48, 11, 7, band),
      t >= 5 && line('M29 33 Q48 17 66 33', gleam, 2.8),
      t >= 8 && jewel(48, 13),
    ],
    sides(() => [
      path(
        elixir ? 'M24 37 C13 19 0 22 5 41 L20 53 24 46 Q1 29 20 34Z' : 'M18 40 Q-1 16 3 44 L17 53 20 46 9 39 Q9 34 17 44Z',
        band,
        ink,
        2.6,
      ),
      t >= 3 && path('M7 39 3 31 7 20 13 29 10 38Z', band, ink, 2),
      t >= 8 && path('M6 38 14 20 16 8 24 22 15 32 18 42Z', gold, ink, 2),
    ]),
    path(
      elixir ? 'M20 35 C-13 82 109 100 76 35Z' : t >= 2 ? 'M9 38 Q12 76 48 79 Q82 76 87 38Z' : 'M9 38 Q21 71 48 72 Q77 71 87 38Z',
      elixir && t < 3 ? cord : metal,
    ),
    tint('M17 45 Q35 80 77 55 Q60 76 38 70 Q23 65 17 45'),
    elixir ? path('M13 32 83 32 79 43 17 43Z', band) : oval(48, 38, 39, 12, '#423742'),
    !elixir && line('M14 37 Q28 26 64 31', edge, 3),
    t >= 4 && line('M16 44 Q48 60 80 44', band, 3),
    t >= 5 && sides(() => line('M21 51 Q39 70 39 58 C36 50 26 57 34 59', band, 3)),
    t >= 6 && path('M29 68 Q48 74 67 68 L61 78 Q48 82 35 78Z', band, ink, 2.4),
    t >= 7 && jewel(48, 57, 1.3),
    t >= 9 && sides(() => [path('M21 53 10 47 Q25 75 35 70 Q20 65 21 53', gold, ink, 1.7), rivet(16, 35)]),
  ]
}

function ladle({ t, wood, metal, band }) {
  const mat = t >= 4 ? metal : wood
  return [
    path('M30 61 Q64 31 72 10 Q81 3 88 16 L42 66Z', mat),
    line('M46 51 Q68 31 78 12', gleam, 2.7),
    t >= 2 && path('M64 24 73 7 Q80 0 90 14 L76 32Z', wood),
    t >= 3 && line('M66 21 78 29 M71 15 83 22', band, 3.5),
    t >= 5 && dot(81, 13, 4, ink),
    path('M8 57 Q6 95 39 85 Q64 78 58 56Z', mat),
    oval(33, 57, 25, 11, '#80533b'),
    t >= 4 && oval(33, 59, 20, 6, t >= 9 ? '#9aecc9' : '#efb852', ink, 2),
    line('M14 61 Q29 72 50 63', gleam, 2.8),
    t >= 5 && line('M56 35 65 43 M51 41 59 48', band, 4),
    t >= 6 && line('M12 69 Q32 82 57 66', band, 4),
    t >= 7 && jewel(35, 76, 0.9),
    t >= 8 && knot(81, 16),
    t >= 9 && path('M13 46 Q16 32 30 38 Q29 46 13 46 M32 39 Q28 22 44 19 Q44 34 32 39', silk, ink, 2),
  ]
}

function shuttle({ t, wood, metal, band }) {
  return [
    group(
      'rotate(-36 48 48)',
      path('M-3 48 Q18 18 48 25 Q82 22 100 48 Q71 78 46 70 Q19 76 -3 48Z', t < 4 ? wood : metal),
      path('M16 48 Q42 20 81 48 Q50 75 16 48', ink),
      line('M4 48 Q29 22 56 29', gleam, 2.8),
      line('M24 47 73 47', gold, 5),
      t >= 2 && sides(() => path('M7 39 18 42 23 57 12 60 -3 48Z', band, ink, 2.3)),
      series(t >= 3 ? 7 : 4, (i) => oval(34 + i * 4, 48, 4, 13 - (i % 2), t >= 6 && i % 2 ? gold : cord, ink, 1.5)),
      t >= 4 && sides(() => rivet(11, 49)),
      t >= 5 && line('M22 61 Q51 75 76 61', band, 3.3),
      t >= 7 && sides(() => jewel(10, 48, 0.85)),
      t >= 8 && line('M27 33 Q47 22 68 33', gold, 3),
    ),
    line('M51 46 Q59 88 82 66 T83 81', cord, 4),
    t >= 6 && dot(83, 81, 4, band),
    t >= 9 && knot(83, 72),
  ]
}

function bench({ t, wood, metal, band, edge }, code) {
  const plane = code === 'T_CRAFT'
  const gem = code === 'T_GEMCUTTING'
  return [
    path('M7 64 68 47 90 61 90 75 29 91 7 80Z', wood),
    path('M7 64 68 47 90 61 29 78Z', t >= 3 ? band : wood),
    line('M29 78 29 90 M9 69 25 78', ink),
    t >= 2 && path('M7 70 29 81 90 66 90 74 29 90 7 80Z', band, ink, 2.2),
    t >= 2 && line('M36 85 85 72', gleam),
    t >= 3 && rivet(18, 76),
    plane
      ? [
          path('M26 61 24 31 44 31 53 56Z', wood),
          path('M32 63 53 20 72 16 53 58Z', metal),
          path('M49 29 54 18 72 13 68 25Z', edge, ink, 2.4),
          line('M38 43 58 38', ink, 8),
          line('M36 42 58 37', band, 4),
          t >= 4 && path('M28 34 22 17 Q22 10 34 11 L43 33Z', wood),
          t >= 5 && line('M47 58 C56 47 78 45 76 33 S56 42 77 44', gold, 4),
          t >= 7 && line('M9 65 29 75 39 71', band, 4),
          t >= 8 && jewel(32, 23, 0.9),
        ]
      : [
          oval(63, 39, 26, 30, gem ? metal : '#888179'),
          path('M67 10 37 16 Q7 24 19 53 Q28 74 52 69 L72 66 Q43 50 67 10Z', gem ? metal : edge),
          oval(38, 43, 23, 27, t >= 3 ? metal : '#999388'),
          oval(38, 43, 15, 19, t >= 4 ? band : shade, ink, 2),
          dot(38, 43, 8, wood),
          line('M24 28 Q34 15 46 23', gleam, 2.7),
          t >= 2 && path('M30 43 39 42 49 73 23 78Z', wood),
          t >= 4 && rivet(35, 44, 5.3),
          t >= 5 && line('M35 44 17 51 9 44', ink, 8),
          t >= 5 && line('M35 44 17 51 9 44', gold, 4),
          t >= 6 && line('M57 14 Q80 20 71 59', band, 4),
          t >= 7 && series(3, (i) => rivet(57 + 2 * (i % 2), 31 + i * 11, 2.8)),
          t >= 8 && path('M75 41 83 59 75 67 65 64Z', band, ink, 2.4),
          gem && path('M43 14 54 2 76 2 88 15 65 37Z', silk),
          gem && line('M47 13 83 14 M54 6 65 31 76 6 M59 13 65 6 72 13', gleam),
          gem && path('M80 28 90 17 89 56 74 64Z', band, ink, 2.3),
          gem && t >= 3 && line('M73 33 83 41 M67 39 69 48', gold, 3.8),
          t >= 9 && jewel(35, 43),
        ],
    t >= 6 && path('M67 68 78 65 78 78 67 81Z', band, ink, 2.2),
    t >= 9 && jewel(72, 73, 0.8),
  ]
}

function anvil({ t, metal, band, edge }) {
  return [
    path('M24 37 Q42 58 22 67 L16 72 16 83 81 83 79 71 Q56 58 69 38Z', metal),
    tint('M28 42 67 42 62 57 42 53 31 58Z'),
    path(
      t >= 3 ? 'M2 19 20 24 22 16 73 16 75 23 94 18 Q86 42 66 44 L30 44 Q9 40 2 19Z' : 'M3 19 23 24 23 16 83 16 80 43 32 43 Q9 42 3 19Z',
      metal,
    ),
    line('M9 26 Q20 31 25 29 L27 21 66 21', gleam, 3),
    t >= 2 && path('M22 14 74 14 74 25 22 25Z', edge, ink, 2.6),
    t >= 4 && line('M19 74 77 74', band, 5),
    t >= 5 && sides(() => [rivet(28, 34), rivet(29, 75)]),
    t >= 6 && path('M32 58 63 58 70 67 26 67Z', band, ink, 2.5),
    t >= 7 && line('M35 30 Q48 50 61 30', band, 3),
    t >= 8 && jewel(48, 39, 1.3),
    t >= 9 && sides(() => path('M21 70 11 63 20 82 32 70Z', gold, ink, 2.5)),
  ]
}

function scales({ t, wood, metal, band }) {
  return [
    path('M43 14 53 14 55 74 69 82 69 87 27 87 27 82 41 74Z', t >= 3 ? metal : wood),
    sides(() => [
      line('M5 56 18 26 31 56 M18 26 18 56', ink, 2.3),
      path('M3 54 34 54 Q18 81 3 54Z', t >= 2 ? band : wood),
      t >= 3 && line('M7 57 29 57', gleam),
      t >= 5 && path('M7 53 10 43 25 43 30 53Z', t >= 7 ? silk : gold, ink, 2),
      t >= 7 && line('M18 45 17 51 M10 46 22 49', gleam),
      t >= 8 && path('M32 26 21 15 34 17 44 23Z', band, ink, 2.4),
    ]),
    path('M9 21 44 24 52 24 87 21 83 30 50 34 13 30Z', t >= 3 ? metal : wood),
    dot(48, 28, 8, band),
    t >= 2 && rivet(48, 27),
    t >= 4 && sides(() => rivet(17, 26)),
    t >= 5 && dot(48, 12, 8, silk),
    t >= 6 && line('M40 68 56 68 M42 62 54 62', band, 4),
    t >= 7 && jewel(48, 28),
    t >= 9 && jewel(48, 11),
  ]
}

function abacus({ t, wood, metal, band }) {
  return [
    group(
      'rotate(-10 48 48)',
      path('M7 16 89 16 89 81 7 81Z', t >= 4 && t < 7 ? metal : wood),
      path('M13 22 83 22 83 74 13 74Z', '#402936', ink, 2),
      series(5, (i) =>
        group(
          'translate(' + (20 + i * 14) + ' 0)',
          line('M0 24 0 74', t >= 3 ? gold : gleam, 2.8),
          series(t >= 2 ? 4 : 3, (j) =>
            oval(0, j === 0 ? 29 + (i % 2) * 4 : 40 + j * 8 + (i % 2) * 4, 6.6, 4.6, t >= 6 ? silk : j === 0 ? cord : wood, ink, 1.6),
          ),
          t >= 6 && line('M-3 56 0 56 M-3 64 0 64', gleam),
        ),
      ),
      path('M10 38 86 38 86 44 10 44Z', t >= 3 ? band : wood, ink, 2),
      t >= 3 && sides(() => path('M7 34 19 41 7 48Z', band, ink, 2)),
      t >= 4 && sides(() => line('M11 24 11 33 M11 49 11 72', gleam, 2.8)),
      t >= 5 && sides(() => [rivet(11, 20), rivet(11, 77)]),
      t >= 7 && line('M21 19 73 19 M21 77 73 77', gold, 2.4),
      t >= 8 && sides(() => path('M6 17 28 17 18 23 13 36 6 36Z', band, ink, 2)),
      t >= 9 && jewel(48, 41, 1.1),
    ),
    t >= 7 && knot(82, 68),
  ]
}

function tongs({ t, wood, metal, band }) {
  return [
    group(
      'rotate(28 48 48)',
      sides(() => [
        path('M38 6 Q7 26 47 52 L60 93 69 91 55 48 Q18 22 43 15Z', metal),
        line('M31 17 Q22 29 47 47', gleam, 2.4),
        t >= 2 && path('M48 9 37 4 32 17 44 18Z', t >= 3 ? band : metal, ink, 2.6),
        t >= 3 && path('M23 15 34 7 41 12 35 25Z', band, ink, 2.2),
        t >= 4 && path('M56 65 63 61 73 91 61 95Z', t >= 6 ? wood : cord, ink, 2.6),
        t >= 5 && line('M58 67 63 66 M60 74 66 73 M62 81 68 80', band, 3),
        t >= 7 && path('M24 24 17 19 22 35 33 37Z', band, ink, 2.5),
        t >= 8 && rivet(65, 86),
      ]),
      dot(48, 48, 9, band),
      rivet(48, 48, 4.3),
      t >= 6 && line('M34 59 61 59', metal, 5),
      t >= 9 && jewel(48, 48, 1.3),
    ),
  ]
}

function net({ t, wood, metal, band }) {
  return [
    line('M15 88 47 56', ink, 14),
    line('M15 88 47 56', wood, 7),
    path('M23 32 Q13 86 61 80 Q84 76 88 32Z', t >= 5 ? '#90bdbf' : '#e4cc97'),
    series(t >= 3 ? 5 : 3, (i) =>
      line(
        'M' + (28 + i * 10) + ' 47 l' + (24 - i * 2) + ' 29 M' + (34 + i * 12) + ' 47 l-' + (6 + i * 5) + ' 28',
        t >= 7 ? gleam : ink,
        1.7,
      ),
    ),
    oval(56, 32, 34, 21, '#674d41', ink, 9),
    oval(56, 32, 34, 21, 'none', t >= 4 ? band : wood, 4),
    line('M32 23 Q46 10 72 16', gleam),
    t >= 2 && path('M20 71 29 80 40 69 32 60Z', t >= 5 ? metal : cord),
    t >= 4 && line('M30 32 52 50 M41 19 71 49 M60 15 83 37', band),
    t >= 5 && line('M31 43 53 15 M47 51 73 18 M64 52 85 28', band),
    t >= 6 && [rivet(32, 46), rivet(79, 46)],
    t >= 7 && knot(73, 57),
    t >= 8 && jewel(31, 68, 0.93),
    t >= 9 && path('M36 34 Q50 16 70 31 L80 24 77 39 70 35 Q48 47 36 34Z', gold, ink, 2.4),
    t >= 9 && dot(46, 32, 2, ink),
  ]
}

function telescope({ t, wood, metal, band }) {
  return [
    line('M19 87 50 48 72 86 M49 50 47 89', ink, 10),
    line('M19 87 50 48 72 86 M49 50 47 89', t >= 5 ? metal : wood, 5),
    t >= 4 && line('M29 74 65 74', band, 4),
    group(
      'rotate(-27 46 39)',
      path('M3 35 37 33 37 48 3 47Z', metal),
      path('M18 32 79 22 79 56 18 49Z', t >= 4 ? metal : wood),
      path('M6 31 16 31 16 51 6 51Z', band),
      t >= 2 && path('M63 21 81 19 81 58 63 57Z', band),
      oval(80, 39, 10, 19, silk, ink, 3.8),
      line('M76 37 Q79 13 86 33', gleam, 2.8),
      line('M23 34 58 29', gleam, 2.8),
      t >= 3 && line('M26 32 26 48 M58 28 58 51', band, 4),
      t >= 6 && line('M28 27 55 23', ink, 6),
      t >= 7 && jewel(42, 40),
      t >= 8 && line('M29 48 42 43 56 51', gold, 2.4),
    ),
    dot(48, 54, 9, band),
    t >= 5 && rivet(48, 54),
    t >= 9 && jewel(48, 54, 1.2),
  ]
}

const designs = {
  T_WOOD: farmTool,
  T_STONE: farmTool,
  T_FARM: farmTool,
  T_FORAGE: (paint) => basket(paint),
  T_DAIRY: (paint) => basket(paint, true),
  T_FISHING: crook,
  T_RANCH: crook,
  T_SALVAGE: crook,
  T_COOKING: (paint) => pot(paint),
  T_ALCHEMY: (paint) => pot(paint, true),
  T_BREWING: ladle,
  T_SEWING: shuttle,
  T_CRAFT: bench,
  T_MILL: bench,
  T_GEMCUTTING: bench,
  T_SMITH: anvil,
  T_CONVERT: scales,
  T_TRADE: abacus,
  T_ENHANCE: tongs,
  T_FISHERY: net,
  T_STARGAZING: telescope,
}
export const isTieredTool = (code) => Object.hasOwn(designs, code)

export default defineComponent({
  name: 'ToolArt',
  props: { code: String, tier: Number, crowned: Boolean },
  setup(props) {
    // 局部渐变须用实例 ID，否则同屏预览会互相覆盖。
    const id = 'tool-' + useId()
    const metal = 'url(#' + id + '-metal)'
    const wood = 'url(#' + id + '-wood)'
    return () => {
      if (!isTieredTool(props.code)) return null
      const t = Math.max(0, Math.min(9, Math.floor(props.tier) || 0))
      const band = t < 4 ? '#bd8851' : t === 5 ? '#91a5b0' : t === 7 ? '#d2f4ff' : gold
      const edge = t === 9 ? gold : t >= 7 ? '#bbfaff' : t >= 4 ? gleam : '#ddd3c1'
      const paint = { t, wood, metal, band, edge }
      return h(
        'svg',
        {
          'aria-hidden': true,
          'data-tool': props.code,
          'data-tier': t,
          viewBox: '0 0 96 96',
          'stroke-linecap': 'round',
          'stroke-linejoin': 'round',
          style: t === 0 ? { opacity: 0.68, filter: 'sepia(1)' } : undefined,
        },
        [
          h('defs', [gradient(id + '-wood', woodColors[t >= 8 ? 2 : t >= 5 ? 1 : 0]), gradient(id + '-metal', metalColors[t])]),
          t === 0 && path('M7 25 7 8 24 8 M73 88 89 88 89 70', 'none', '#897159', 3),
          group('translate(2 2) scale(.96)', designs[props.code](paint, props.code)),
          t >= 9 &&
            (props.crowned
              ? [path('M4 8 13 14 19 3 26 14 35 8 31 27 8 27Z', gold, ink, 2.4), line('M9 22 30 22', gleam), dot(19, 17, 4, cord)]
              : path('M18 5 21 13 29 16 21 19 18 27 15 19 7 16 15 13Z', gleam, '#9b592d', 1.8)),
        ],
      )
    }
  },
})
