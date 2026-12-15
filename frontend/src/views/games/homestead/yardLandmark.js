// 每座建筑按地基、屋架、瓦作、配楼与庭院分层绘制。构件的原点都取正面底边中心。
const ink = '#58382b'
const pine = '#53683b'
const gold = '#f4c368'
const ivory = '#fff0bd'
const red = '#b7442e'
const jade = '#46847a'
const blue = '#475f79'
const wood = 'url(#wood)'
const stone = 'url(#stone)'
const straw = 'url(#straw)'
const tiles = 'url(#tiles)'

const roofColors = {
  slate: ['#373e48', '#86868a', '#525161'],
  clay: ['#7c3d2c', '#ed9c61', '#c16948'],
  moss: ['#2a4841', '#83a58d', '#426d60'],
  blue: ['#2f4158', '#8ca3b8', '#4b617e'],
  violet: ['#423452', '#967696', '#684863'],
  bronze: ['#7b472d', '#ecc277', '#b27641'],
}
function gradient(id, [top, mid, bottom]) {
  return `<linearGradient id="${id}" x2="0" y2="1"><stop stop-color="${top}"/><stop offset=".62" stop-color="${mid}"/><stop offset="1" stop-color="${bottom}"/></linearGradient>`
}
const paints =
  gradient('wood', ['#f6c77e', '#b8773e', '#84522e']) +
  gradient('stone', ['#e8dcc2', '#b4a697', '#7c7368']) +
  gradient('straw', ['#855129', '#f5c56a', '#cc8a3c']) +
  gradient('water', ['#245054', '#41938b', '#77bfaa']) +
  gradient('pot', ['#cd7643', '#8e4333', '#65332b']) +
  gradient('fire', ['#ee6627', '#ffab36', '#fff6b8'])

function path(d, fill, stroke = ink, w = 1) {
  return `<path d="${d}" fill="${fill}" stroke="${stroke}" stroke-width="${w}"/>`
}
const line = (d, stroke, w) => path(d, 'none', stroke, w)
const oval = (cx, cy, rx, ry, fill, stroke = 'none', w = 1) =>
  `<ellipse cx="${cx}" cy="${cy}" rx="${rx}" ry="${ry}" fill="${fill}" stroke="${stroke}" stroke-width="${w}"/>`
const put = (x, y, s, part) => `<g transform="translate(${x} ${y}) scale(${s})">${part}</g>`
const repeat = (n, draw) => Array.from({ length: n }, (_, i) => draw(i)).join('')
const shade = (x, y, w, h) => oval(x, y, w, h, '#442d2452')
const beam = (d, w = 4) => line(d, ink, w + 1.6) + line(d, '#aa6036', w) + line(d, '#d99b59', w * 0.35)
const tuft =
  path('M-8 0L-12-5-6-4-7-10-2-5 2-14 3-5 9-9 7-4 14-6 10-1Z', '#84924d', pine, 0.8) + line('M-4-2l-2-3M1-3l1-5M4-2l3-3', '#d5d677', 1.3)
const plank =
  path('M-20-4L9-13 22-10V-6L-7 3-20 0Z', wood) + path('M-20-4L9-13 22-10-7-1Z', '#e7b576') + line('M-12-4L11-11M-7 0V2', '#895335', 0.7)
const brick =
  path('M-13-13L-3-18 13-16V-5L4 0-13-2Z', stone) +
  path('M-13-13L-3-18 13-16 4-11Z', '#ece2cc', '#716456', 0.7) +
  path('M4-11L13-16V-5L4 0Z', '#817972', '#655753', 0.7) +
  line('M-10-10L-7-10M-5-3l2-2 2 2', '#847469', 0.8)

function logPile(rows) {
  const log =
    path('M0 5L22 0Q28-2 23-10L0-5Z', wood) +
    line('M3-3L21-8', '#fbd597', 1.3) +
    oval(0, 0, 5.4, 5.7, '#e7b477', ink) +
    line('M3 1Q4-4 0-3T-2 2Q1 4 1 0', '#a76b3e', 1)
  return repeat(rows, (i) => repeat(rows - i, (j) => put((j - (rows - i - 1) / 2) * 10 - 9, -6 - i * 9, 1, log)))
}
function basket(color) {
  return (
    path('M-14-14L-11-3Q0 3 11-3L14-14Z', wood) +
    line('M-12-9Q0-3 12-9M-11-6Q0 0 11-6', '#e9bb72', 1.5) +
    line('M-7-11L-6-3M0-10V-2M7-11L6-3', '#88512e', 1.3) +
    oval(0, -14, 14, 4.6, '#edc586', ink) +
    oval(0, -14, 11.8, 3.3, color, '#855036')
  )
}
const grain =
  basket('#d78b2b') + path('M-11-15Q0-30 11-15Q0-10-11-15Z', straw, '#b67b34') + line('M-6-16l3-1M-1-19h2M4-16l2 1M-1-15h2', ivory, 1.8)
const herbs =
  basket(pine) +
  repeat(
    7,
    (i) =>
      `<g transform="translate(0 -14) rotate(${i * 21 - 63})">${path('M0 1Q-7-8-1-17Q5-10 0 1Z', i % 2 ? '#789338' : '#afbc53', pine, 0.8) + line('M0-3V-11', ivory, 0.7)}</g>`,
  ) +
  oval(-8, -22, 3, 2, red) +
  oval(6, -26, 2, 2, gold)
const sheaf =
  path('M-15-3Q-10-16-5-19L-10-31-6-30-4-36 0-33 4-37 6-29 11-30 6-19Q13-12 15-3Q1 2-15-3Z', straw) +
  line('M-10-5L-4-18-6-29M-3-3L-2-18 1-30M4-4L2-17 5-28M10-6L4-17', '#ffe087', 1.5) +
  line('M-6-18Q0-16 6-19M-6-21Q0-19 6-22', '#914122', 2)
function jar(color, cap = red) {
  return (
    path('M-7-22Q-7-19-11-17C-16-12-10-2-8-1Q0 1 8-1C10-2 16-12 11-17Q7-19 7-22Z', color) +
    line('M-8-16Q-12-13-8-7', '#ffffff88', 2.2) +
    path('M-10-19L-8-24Q0-27 8-24L11-18 6-19 3-16-1-18-6-16Z', cap) +
    oval(0, -24, 8, 2, '#d39b66', ink) +
    line('M-6-22H6', gold, 1.2)
  )
}
const wine = jar('url(#pot)') + path('M-5-10L0-15 5-10 0-5Z', red, gold, 0.8)
const milk = jar('#f1e8c5', blue) + line('M-12-13Q0-8 12-13M-10-6Q0-3 10-6', blue, 1.4)
const pail = basket('#68b8ad') + line('M-11-14C-12-33 12-33 11-14', '#7a492e', 2.4)
function rack(hang) {
  return beam('M-16-1V-36M16-1V-34M-21-35L21-32') + line('M-18-35L-14-32M13-33L17-30', ivory, 1.5) + hang
}
const cloth = (color) =>
  path('M-6-34Q-3-37 6-34Q4-19 6-8L-7-10Q-4-22-6-34Z', color) + line('M-4-30Q-3-22-5-14M-5-13L4-12', '#fff8cd9e', 1.5)
const dyeRack = rack(put(-7, 0, 1, cloth(blue)) + put(6, 1, 1, cloth(red)))
const fish =
  path('M0-32C-7-30-5-21-1-17L-4-11 0-13 4-11 1-17Q8-29 0-32Z', '#a6c1bd') +
  oval(-1, -28, 1, 1, ink) +
  line('M-2-25L3-24M-2-22L2-21', '#507178', 1.2)
const fishRack = rack(put(-10, -2, 1, fish) + put(-1, -1, 1, fish) + put(8, 0, 1, fish))
const board = rack(
  path('M-16-31L16-29V-9L-16-11Z', wood) +
    path('M-12-28L-1-27V-14L-12-15ZM3-26L12-25V-13L3-14Z', ivory) +
    line('M-9-24H-4M-9-21H-6M5-22H9M5-19H8', '#906748', 1.2) +
    oval(8, -16, 1.5, 1.5, red),
)
function tray(color) {
  return (
    beam('M-16-3L-12-24M16 0L12-22') +
    path('M-18-8L-13-26 13-24 18-6Z', wood) +
    path('M-15-10L-11-24 11-22 15-8Z', color, ivory) +
    repeat(4, (i) => line(`M${-9 + i * 6}-20l2 1m-4 3l2 1m-2 2h3`, gold, 1.7))
  )
}
const wheel =
  oval(0, -20, 19, 19, '#412f2977', ink, 4) +
  oval(0, -20, 19, 19, 'none', '#d99c57', 2.4) +
  repeat(6, (i) => `<g transform="rotate(${i * 30} 0 -20)">${beam('M-22-20H22', 2.2)}</g>`) +
  oval(0, -20, 5, 5, wood, ink) +
  oval(0, -20, 2, 2, ink)
const ox =
  path('M-16-17L-14-25Q-6-31 13-25L16-11 14-1 10-1 8-9-7-9-11 0-15-1Z', '#ab6233') +
  path('M-17-20L-23-23Q-23-17-17-16L-17-11Q-12-4-4-10L-3-15 2-18 3-22-3-21Q-9-26-17-20Z', '#cb8953') +
  path('M-16-21Q-26-22-19-31Q-20-25-13-24ZM-5-21Q6-23-1-30Q0-25-7-24Z', ivory) +
  oval(-11, -11, 6.6, 4, '#ecd4a7', ink) +
  line('M-15-17h1M-8-17h1M-13-11h.5M-10-11h.5', ink, 1.8) +
  line('M15-22Q20-12 18-8', ink, 2)

const flame =
  path('M-6 0Q-13-7-8-16L-5-11Q-2-19-4-25Q4-20 4-10L8-16Q14-7 6 0Z', 'url(#fire)', '#a84423', 1.2) +
  path('M-4 0Q-6-4 0-13Q5-5 4 0Z', ivory, 'none')
const hearth =
  path('M-20-4L-18-20 10-19 18-23 20-8 12-1Z', stone) +
  path('M-11-3Q-12-19 4-13L6-2Z', ink) +
  put(-3, -3, 0.58, flame) +
  path('M-18-25H15Q12-15 0-16Q-15-16-18-25Z', '#514a46') +
  path('M-19-25Q-16-35 15-28L17-25Z', stone) +
  beam('M-5-31L1-31', 3) +
  line('M-20-24L-23-23M15-25H21', ink, 2.4)
const anvil =
  put(0, 0, 0.92, brick) +
  path('M-18-28L17-27Q16-22 6-20Q2-17 10-14L-11-15Q-3-18-10-21L-17-23Z', '#526172') +
  line('M-15-26L14-25', '#c8d3d4', 2)
const table =
  beam('M-17-2V-16M13 0V-14M20-5V-17') + path('M-22-20L-9-24 23-21V-17L12-12-22-15Z', wood) + path('M-22-20L-9-24 23-21 12-16Z', '#f1bd76')
const bench = table + put(-5, -19, 0.72, plank) + line('M-9-7L10-6', '#884f2e', 2.4)
const chest =
  path('M-17-4V-23L-6-27 17-24V-6L7-1Z', wood) +
  path('M-17-23L-6-27 17-24 7-20Z', '#dd995e') +
  line('M-16-15L7-12 17-16M6-20V-2M-13-21V-5M2-19V-4', ink, 1.8) +
  path('M-8-17L-2-16V-9L-8-10Z', gold)
const target =
  beam('M-11-1L0-27 11-2M0-27V-7') +
  oval(0, -25, 16, 16, straw, ink, 1.7) +
  oval(0, -25, 12.5, 12.5, ivory, red, 2.5) +
  oval(0, -25, 7, 7, ivory, red, 2) +
  oval(0, -25, 3, 3, red)
const drum =
  beam('M-12-1L10-20M10-1L-12-19') +
  path('M-15-26Q-11-35 9-35Q22-34 18-16Q16-9 5-9L-5-8Z', red) +
  oval(-4, -21, 14, 14, gold, ink, 1.5) +
  oval(-4, -21, 11, 11, ivory, red) +
  line('M12-31Q17-17 10-12M-8-22L0-20', '#753824', 1.6) +
  oval(0, -20, 2, 2, ink)
const gong = rack(oval(0, -20, 12, 12, straw, ink, 2) + oval(0, -20, 8, 8, 'none', '#a15c26', 1.5) + oval(0, -20, 4, 4, gold, ink))
const brazier = path('M-12-18L-6-7-8 0-2-2 0-7 4 0 8-2 6-8 13-18Z', blue) + line('M-10-15H10M-5-8H6', gold, 1.8) + put(0, -18, 0.9, flame)
const censer =
  path('M-11-3L-9-8C-18-10-16-20-9-24H9C16-20 18-10 9-8L11-3 7-2 5-7H-5L-7-1Z', jade) +
  oval(0, -24, 14, 4, straw, ink) +
  path('M-9-25Q-4-36 0-31Q4-36 9-25Z', jade) +
  oval(0, -34, 3, 3, gold, ink) +
  line('M-13-15Q-23-19-15-23M13-15Q23-19 15-23M-10-20Q0-15 10-20M-9-10H9', gold, 2) +
  oval(0, -14, 3, 3, gold)
const lotus =
  oval(0, 0, 14, 4, '#748e47', pine) +
  repeat(
    5,
    (i) =>
      `<g transform="rotate(${(i - 2) * 33})">${path('M0 0Q-8-4 0-17Q9-6 0 0Z', i === 2 ? '#f7b3b0' : '#ed7e80', '#923e4b', 0.85)}</g>`,
  ) +
  oval(0, -4, 4, 2, gold)
function pearl(color) {
  return (
    put(0, 0, 1, brick) +
    oval(0, -25, 13, 13, color, ink, 1.5) +
    line('M-9-25Q-9-33-2-34', '#faf5db', 3) +
    path('M-15-20L-7-15 0-22 7-15 15-20 9-10-8-10Z', straw)
  )
}
const lantern =
  line('M0-27V-20M0-6V0', ink, 1.4) +
  oval(0, -13, 6.8, 8.5, red, ink) +
  oval(0, -13, 3.8, 7.5, '#ff9348', '#c35e31') +
  line('M-3-21H3M-3-5H3M0-3V1', gold, 2.2)
const rockery =
  path('M-17-3L-15-19-9-16-4-34 5-29 12-13 18-12 16-2 5 1Z', stone) +
  path('M-4-34L1-17-4-2 12-2 9-18 5-29Z', '#7e796d', '#6d6357') +
  line('M-14-14L-14-8M-5-29L-8-13M13-10L14-5', '#ebe8cf', 2) +
  put(-11, -1, 0.6, tuft)
const tree =
  path('M-8 0Q-2-2-5-14L-13-25-3-20Q5-24 4-40L9-37 6-26 16-31 13-26Q2-19 2-11L6-1Z', wood) +
  repeat(5, (i) => {
    const [x, y] = [
      [-12, -22],
      [12, -26],
      [-6, -32],
      [8, -38],
      [0, -43],
    ][i]
    return put(
      x,
      y,
      i === 4 ? 0.76 : 1,
      path('M-14 3Q-20-4-10-5Q-9-12 0-8Q6-13 10-5Q20 1 11 3L0 5Z', i % 2 ? '#516e48' : '#758c47', '#344b39') +
        line('M-12-2L-7-4M-5-5L1-6M3-6L9-3', '#bfbd68', 2.5),
    )
  })
function pennant(color) {
  return (
    beam('M-2 0V-50', 2) +
    path('M-1-45Q11-51 26-42L19-38 27-32Q11-39-1-30Z', color) +
    line('M2-43Q12-46 19-42M2-33L14-36', gold, 1.3) +
    oval(-2, -51, 2, 3, gold, ink)
  )
}
const group = (a, b) => put(8, -5, 0.9, a) + put(-9, 0, 0.8, b)
const stones = group(brick, brick) + put(2, -11, 0.86, brick)
const logs = logPile(3)
const tea = jar(jade, gold)
const bouquets = group(herbs, grain)
const potRack = put(0, -1, 0.94, table) + put(-9, -20, 0.6, wine) + put(6, -19, 0.73, tea)
const scrolls =
  table +
  put(-8, -20, 0.68, path('M-9 0L-10-18 4-17 11-20 10-3 4 1Z', ivory) + line('M-5-16L-3-3M1-16L2-3', '#a27752')) +
  put(6, -19, 0.42, chest)
const ash = group(pail, anvil)
const flag = pennant(red)

// 主体形制、瓦色、前景招牌陈设、配楼旁的第二组陈设。
const sites = {
  LUMBER_YARD: ['shed', 'slate', logs, bench],
  HERB_SHED: ['shed', 'moss', tray(pine), bouquets],
  FISH_POND: ['pond', 'moss', lotus, fishRack],
  STONE_SHOP: ['shop', 'slate', stones, rockery],
  BARN: ['shed', 'clay', ox, sheaf],
  THRESHING_FLOOR: ['farm', 'bronze', sheaf, tray('#ce853c')],
  STOVE_HOUSE: ['kiln', 'slate', hearth, grain],
  WINE_CELLAR: ['cellar', 'moss', group(wine, wine), potRack],
  DAIRY_HOUSE: ['shop', 'clay', group(milk, milk), ox],
  DYE_WORKS: ['shed', 'blue', dyeRack, group(basket(blue), basket(red))],
  WORKSHOP: ['shop', 'bronze', bench, logs],
  GRANARY: ['loft', 'slate', group(grain, grain), chest],
  DRYING_YARD: ['farm', 'clay', tray('#a74829'), tray('#d7a33f')],
  WELL: ['well', 'blue', pail, rockery],
  ALCHEMY_LAB: ['kiln', 'violet', censer, herbs],
  SMITHY: ['kiln', 'clay', anvil, hearth],
  SALVAGE_SHED: ['shed', 'bronze', group(wheel, chest), stones],
  TASK_DESK: ['stall', 'moss', board, scrolls],
  VITALITY: ['hall', 'clay', drum, brazier],
  QI: ['hall', 'moss', pearl('#5ebfba'), lotus],
  SPIRIT: ['altar', 'violet', pearl('#9671b1'), censer],
  ATTACK: ['court', 'clay', gong, drum],
  MELEE: ['hall', 'slate', flag, gong],
  RANGED: ['court', 'blue', target, flag],
  MAGIC: ['altar', 'blue', brazier, pearl('#65b7d2')],
  MILL_HOUSE: ['loft', 'bronze', wheel, grain],
  FISHERY_SHED: ['shed', 'blue', fishRack, pail],
  CONVERT_STAND: ['stall', 'bronze', potRack, group(chest, grain)],
  TRADE_OFFICE: ['loft', 'moss', chest, scrolls],
  QUENCH_ROOM: ['kiln', 'blue', ash, brazier],
}

const fence =
  beam('M-25-13L25-10M-25-7L25-4', 2.4) +
  repeat(4, (i) => put(-24 + i * 16, -3 + i, 1, beam('M0 0V-16', 3) + line('M-1-12L1-10', '#f5d485', 1.4)))
const ground =
  path(
    'M7 90Q16 85 12 81L30 71 59 65 103 66 137 74 144 80 154 86 149 92 134 99 129 103 107 104 97 108 79 105 53 107 39 103 24 103 22 99 9 97Z',
    '#ac8c5880',
    'none',
  ) +
  path('M14 89Q29 68 67 70Q135 68 149 86Q141 102 92 104L34 99Z', '#dec088bb', 'none') +
  line('M32 98l8 1M9 95h5M48 102h6M118 100l9-1M132 96l6-3M91 102l5-1M23 95h8', '#f4e3b5', 1.4) +
  put(19, 98, 0.72, tuft) +
  put(137, 94, 0.8, tuft) +
  put(48, 105, 0.55, tuft) +
  put(107, 103, 0.5, tuft)
const steps =
  path('M-18 1L16 3 26 19 24 23-25 20-25 16Z', stone) +
  path('M-19 9V5L-15 0 16 2 19 7V11Z', stone) +
  line('M-20 11L20 14M-23 16L25 19M-16 5L18 7', ivory, 1.3) +
  line('M-20 12L20 15M-24 17L25 20M-16 6L18 8', '#776655', 1)
const base =
  path('M-38-6L-16-18 54-13V-6L34 7-38 2Z', stone) +
  path('M-38-5L-16-18 54-13 34 0Z', '#cec0a3') +
  line('M-22-3V2M-6-2V3M11-1V5M29 0V6M41-4V1M49-10V-4', '#73635b', 0.9)
const frame =
  beam('M-32-3V-38M-11-3V-37M11-1V-36M31 1V-34M49-10V-44M-13-15V-49', 4.5) +
  beam('M-34-38L32-33 50-45-14-50Z', 4) +
  beam('M-32-23L-19-36M17-33L31-20M31-20L49-41', 2) +
  line('M-34-4h5M-13-3h5M9-2h5M29 0h5M47-10h5', '#e0cc99', 4)
const windowPanel =
  path('M-8-26L8-25V-9L-8-10Z', '#ffdf94', ink, 2) + line('M-8-20L8-19M-8-16L8-15M-5-25V-10M0-25V-10M5-25V-10', '#8c4b33', 1.3)
const doors =
  path('M-10-25L10-24V1L-10-1Z', wood) +
  line('M-7-21L-4-21V-14H-7ZM4-21H7V-14H4ZM0-23V0M-8-10L8-9', ink, 1.5) +
  line('M-3-7H-2M3-7H4', gold, 2.2)
const arch =
  path('M-25-3V-15C-25-49 25-46 25-14V0Z', stone) +
  path('M-18-3V-13C-18-39 18-36 18-12V0Z', '#452b22') +
  line('M-26-12H-18M-23-23L-17-20M-15-33L-10-26M0-37V-29M15-31L10-25M23-20L16-17M25-9H17', '#726256', 1.4)
const curtain =
  path('M-33-36L32-32V-22L23-20 14-22 5-20-4-23-13-22-22-25-33-24Z', red) +
  line('M-25-33V-25M-15-32V-24M-5-31V-24M5-31V-21M15-30V-22M25-29V-21', '#e18049', 2) +
  line('M-32-26L32-22', gold, 1.4)
const chimney =
  path('M-9 0L-7-32 8-31 10-1Z', stone) +
  path('M2-30L7-33 10-4 3-1Z', '#8a7966') +
  path('M-11-30V-36L-5-40 11-38V-33L4-29Z', wood) +
  line('M-7-23L3-22M-7-15L3-14M-4-22V-15M3-22L8-25', '#7a6659', 1.3) +
  line('M-4-41Q-12-47-5-53T-5-63M5-42Q0-47 4-50', '#fff8de99', 3.3)

// 檐口落在屋架最前方，向右露出山墙。弧形垄瓦沿坡面逐道排布。
function roof(tiled, ornate) {
  const skin = tiled ? tiles : straw
  const highlight = tiled ? '#e1e2cf99' : '#ffe6a3'
  const ridge = 'M-26-63Q-21-60-15-60L33-57Q40-57 43-61'
  return (
    path('M-42-43Q-28-35 31-36L59-48 53-41 32-28-37-34Z', '#4a332a') +
    path('M29-56L39-58Q50-44 62-51L38-35 21-40Z', skin) +
    path('M-22-61Q-25-50-44-44Q-25-33 39-38Q30-44 37-58Z', skin) +
    line('M-27-53Q-6-49 33-50M-36-47Q-9-41 34-44', '#322f3266', 1.4) +
    repeat(16, (i) => {
      const x = -21 + i * 3.7
      const y = -60 + i * 0.2
      const endX = -41 + i * 5.2
      const endY = -43 + i * 0.82 - i * i * 0.032
      const d = `M${x.toFixed(1)} ${y.toFixed(1)}q-2 10 ${(endX - x).toFixed(1)} ${(endY - y).toFixed(1)}`
      return line(d, '#41352d77', tiled ? 2.7 : 1.9) + `<g transform="translate(1 0)">${line(d, highlight, 1.1)}</g>`
    }) +
    line('M41-55Q47-47 54-48M39-51Q45-44 50-45M38-46L44-43', highlight, 1.2) +
    line('M-44-44Q-22-34 39-38L61-51', '#382d2a', 2.4) +
    line('M-43-44Q-22-35 39-39L60-51', ornate ? gold : highlight, 1.4) +
    line(ridge, ink, 5) +
    line(ridge, tiled ? '#8a7860' : '#b77d3b', 3.3) +
    line(ridge, ornate ? gold : ivory, 1) +
    (tiled
      ? line('M-44-44Q-26-49-22-61M37-58Q31-48 39-39M40-58Q50-46 62-51', '#373132', 3.8) +
        line('M-44-45Q-26-50-22-62M37-59Q31-49 39-40M40-59Q50-47 62-52', ornate ? gold : '#bdab8e', 1.4)
      : '') +
    (ornate
      ? path('M-32-63L-35-70-27-65-24-69-20-62-22-59ZM37-59L39-66 44-64 49-69 47-61 41-57Z', gold) +
        line('M-41-42Q-35-33-29-39M26-36Q33-29 37-38', gold, 2.4)
      : '')
  )
}
const strawRoof = roof(false, false)
const tileRoof = roof(true, false)
const giltRoof = roof(true, true)
const balcony =
  path('M-32 1V-30L32-26 48-38V-8L32 4Z', '#d7995c') +
  path('M32-27L48-38V-8L32 4Z', '#9b6447') +
  put(-20, 1, 1, windowPanel) +
  put(0, 2, 1, windowPanel) +
  put(20, 3, 1, windowPanel) +
  beam('M-32 0V-32M32 4V-29M-11 0V-31M11 1V-30') +
  beam('M-36-10L34-6 49-16M-36-2L34 2 49-8', 2.5) +
  line('M-23-8V-2M-14-8V-1M-5-8V-1M4-7V0M13-7V0M22-6V1M37-8V-1M42-11V-3', '#834434', 2.4)
const gate =
  beam('M-30-14L-31-40M31-13L31-39M-39-29L40-24M-32-17L-19-27M31-12L20-24', 3.4) +
  path('M-12-32L12-31V-21L-12-22Z', jade, gold, 1.4) +
  path('M-5-27L0-31 5-27 0-23Z', gold)
const stairs = put(1, 1, 1, steps)
const lanternPair = put(-31, -7, 0.93, lantern) + put(30, -3, 0.93, lantern)
function facade(type, level, secondary) {
  if (level < 5) return frame
  const open = type === 'shed' || type === 'stall'
  const shadeBack =
    path('M-33-36L-12-50 50-45V-10L32 1-32-3Z', '#594033') +
    path('M-32-3L-13-15 49-10 33 0Z', wood) +
    line('M-11-46V-16M0-45V-15M11-45V-14M22-44V-13M33-44V-12', '#7f5741', 1.5)
  const walls =
    path('M-33-3V-37L31-33 49-45V-11L31 1Z', type === 'loft' ? wood : '#edd4a1') +
    path('M31-33L49-45V-11L31 1Z', '#b48359') +
    line('M36-11L46-18M36-16L46-23M36-21L46-28', '#553529', 2)
  let front = open ? put(1, -6, 0.85, secondary) : put(-21, -1, 1, windowPanel) + put(21, 1, 1, windowPanel) + doors
  if (type === 'kiln') front = put(-4, -2, 0.85, arch) + put(-4, -3, 0.92, flame) + put(22, 0, 0.85, windowPanel)
  return (open ? shadeBack : walls) + front + frame + (type === 'stall' ? curtain : '')
}

const fountain =
  rockery +
  path('M-7-27Q-3-31 6-28Q11-13 6 3H-8Q-4-10-7-27Z', '#70c1b2', '#396765') +
  line('M-5-25Q-1-25-3-5M0-24Q5-20 1-3M-10 2Q-8-3-4 0M-3 3Q4-2 8 1', ivory, 1.8)
const bridge = path('M-38 0Q-12-34 34-2L33 4Q-7-22-35 5Z', wood) + beam('M-34-4Q-12-37 34-9M-34 0V-11M-15-10V-23M8-11V-23M32-3V-13', 2.4)
const ripple = line('M-8 1Q-4 3 5 1M-1 5L10 4', '#f2eab8aa', 1.2)
const carp = path('M-9-3Q-6-5 3 0L10-2 7 1 8 4 3 2Q-11 5-9-3Z', ivory, '#437e70', 0.6) + line('M-7-2L-5 0M0 0L2 1', '#f27632', 2.8)
function pond(level) {
  const rim =
    oval(0, 0, 55, 22, stone, '#655243', 1.5) +
    oval(0, -5, 55, 22, '#ccc0a6', '#75675d') +
    oval(0, -5, 46, 16, 'url(#water)', '#74675c', 1.5) +
    repeat(11, (i) => line(`M${-49 + i * 9.8} ${(12 - (i - 5) ** 2 * 0.56).toFixed(1)}l${i - 5} 3v5`, '#887865', 1.1))
  return (
    put(
      78,
      83,
      level === 1 ? 0.79 : 1,
      rim +
        put(-5, -1, 1, ripple) +
        put(22, -12, 0.8, carp) +
        put(-22, -9, 0.82, lotus) +
        (level >= 2 ? put(25, 2, 0.75, lotus) + put(-16, 4, 1, carp) + put(3, -11, 0.55, carp) : ''),
    ) +
    (level >= 3 ? put(41, 76, 1, level >= 7 ? fountain : rockery) : '') +
    (level >= 4 ? put(63, 80, 0.97, bridge) : '') +
    (level >= 6
      ? put(
          107,
          73,
          0.65,
          base +
            frame +
            (level >= 8 ? gate : '') +
            (level === 10 ? giltRoof : level >= 8 ? tileRoof : strawRoof) +
            (level >= 9 ? lanternPair : ''),
        )
      : '')
  )
}
const wellStone =
  path('M-23-8L-26-26-9-34 15-32 26-23 23-5 6 1-13-1Z', stone) +
  path('M-26-26L-9-34 15-32 26-23 9-16-13-18Z', '#e7d8b7') +
  oval(0, -25, 19, 5.5, '#295051', ink) +
  line('M-13-18V-2M9-16L7 0M-23-17L-14-10 8-8 25-15M-3-17V-9M-18-15V-6M17-12V-3', '#756256', 1.2)
const crank =
  beam('M-23-12V-59M23-10V-56M-31-43L32-40M30-40L35-34', 4.5) +
  line('M0-42V-25', '#e8b66d', 1.8) +
  repeat(5, (i) => line(`M${-7 + i * 3}-46l1 9`, gold, 1.9))
function well(level) {
  const cover =
    level >= 4
      ? put(
          -4,
          -31,
          0.79,
          (level >= 6 ? gate : '') + (level >= 10 ? giltRoof : level >= 6 ? tileRoof : strawRoof) + (level >= 8 ? lanternPair : ''),
        )
      : ''
  return put(
    75,
    91,
    level < 4 ? 1.12 : 1,
    (level >= 7 ? put(-39, 2, 0.8, basket(jade)) : '') + wellStone + (level >= 3 ? crank : '') + cover,
  )
}
function court(level, type, main, second) {
  const farm = type === 'farm'
  const altar = type === 'altar'
  const roofFrame = level >= 3 ? frame : ''
  const top = level === 10 ? giltRoof : level >= 6 ? tileRoof : strawRoof
  const floor = put(0, -4, 1.14, base) + (level >= 5 ? stairs : '')
  const altarBase = put(3, -7, 0.9, base) + put(1, -13, 0.69, base)
  return put(
    74,
    85,
    1,
    floor +
      (altar ? altarBase : '') +
      put(2, -16, 0.84, roofFrame + (level >= 4 ? gate + top : '') + (level === 10 ? lanternPair : '')) +
      put(-4, -4, altar ? 1.36 : 1.24, main) +
      (level >= 5 ? put(44, 0, 0.92, second) : '') +
      (level >= 7 ? put(-40, -3, 1, altar ? brazier : farm ? sheaf : pennant(blue)) : '') +
      (level >= 8
        ? put(48, farm ? -22 : -11, 1.12, farm ? beam('M-16-5V18M16-5V19M-16-4L16-2', 2) + tray(pine) : pennant(altar ? jade : red))
        : ''),
  )
}

const loftFrame = path('M-34-4V-36L34-33V0Z', '#55372c') + beam('M-31-3V-38M31 0V-35M-34-3L34 1')
const canopy =
  path('M-35-32L30-29 46-23 42-18 33-20 27-16 19-19 12-17 2-20-5-18-15-21-26-20-36-23-46-22Z', red) +
  path('M-31-32L-23-32-26-20-36-23ZM-14-31L-5-31-5-18-15-21ZM3-30L10-30 12-17 2-20ZM20-29L27-29 33-20 19-19Z', ivory, 'none') +
  line('M-45-24L45-20', gold, 1.3)
const vault =
  path('M-50 1C-54-64-23-76 25-63Q52-55 49 1Z', stone) +
  path('M-42-34Q-32-69 7-64Q47-67 46-26L36-34 34-28 25-40-26-41-34-29-34-36Z', '#7f9956') +
  put(-25, -52, 0.89, tuft) +
  put(13, -58, 0.9, tuft) +
  put(38, -41, 0.67, tuft) +
  put(-2, -4, 1.34, arch) +
  put(-18, -5, 0.82, wine) +
  put(4, -3, 0.96, wine)

function workshop(level, type, main, secondary, code) {
  const scale = level >= 8 ? (type === 'kiln' ? 0.92 : 0.87) : 1
  const top = level === 10 ? giltRoof : level >= 6 ? tileRoof : strawRoof
  const loft = type === 'loft'
  const shed = type === 'shed'
  const hall = type === 'hall'
  const stall = type === 'stall'
  const cellar = type === 'cellar'
  const kiln = type === 'kiln'
  const extension = level >= 7 ? put(115, 81, 0.63, base + facade('shop', 6, secondary) + tileRoof) : ''
  const windows = cellar && level >= 5 ? '' : facade(type, level, secondary)
  let front = windows + (level >= 4 ? top : '') + (level >= 6 ? gate : '') + (level >= 9 ? lanternPair : '')
  let upper = ''
  if (cellar && level >= 5) front = vault + (level >= 6 ? put(0, -29, 0.61, top) : '') + (level >= 9 ? lanternPair : '')
  if (stall && level >= 5) front += canopy
  if (kiln && level >= 4) upper += put(50, level >= 8 ? -34 : -28, 0.86, chimney)
  if (level >= 8) {
    if (kiln) upper += put(-39, -37, 0.88, chimney) + put(23, -36, 0.86, chimney)
    else if (cellar) upper += put(12, -44, 0.53, frame + top)
    else if (stall) upper += put(-11, -43, 0.92, pennant(red)) + put(16, -43, 0.78, pennant(jade))
    else if (shed)
      upper += put(
        5,
        -52,
        0.645,
        loftFrame + put(-15, -8, 0.71, code === 'BARN' ? sheaf : main) + put(13, -7, 0.62, code === 'BARN' ? sheaf : main) + top,
      )
    else upper += put(6, -49, hall ? 0.68 : 0.61, balcony + top)
  }
  const columns = loft && level >= 5 ? beam('M-30-13V-1M-12-12V0M14-10V2M30-9V2M47-20V-12', 5) + beam('M-30-2L-11-12M13-1L31-11', 2.5) : ''
  const height = loft && level >= 5 ? -9 : 0
  return (
    extension +
    put(level >= 7 ? 61 : 70, 84, scale, base + columns + put(0, height, loft ? 0.9 : 1, upper + front) + (level >= 6 ? stairs : ''))
  )
}

function placed(x, y, s, part) {
  return put(x, y, s, shade(2, 0, 21, 4) + part)
}
const stakes = put(36, 85, 0.82, beam('M0 0V-13', 4)) + put(60, 73, 0.85, beam('M0 0V-12', 4)) + put(115, 88, 0.87, beam('M0 0V-15', 4))
function yard([type, , main, secondary], level, code) {
  const outdoor = type === 'court' || type === 'altar' || type === 'farm'
  if (level === 0) return ground + stakes + placed(92, 94, 0.88, plank) + placed(65, 92, 0.85, code === 'LUMBER_YARD' ? logPile(2) : main)
  const landscape =
    ground +
    shade(83, 83, 59, 15) +
    (level >= 2 ? put(40, 76, 1.11, fence) + put(115, 74, 0.98, fence) : '') +
    (level >= 7 ? put(27, 75, 0.78, tree) : '') +
    (level >= 9 ? put(129, 76, 0.98, tree) + put(32, 99, 0.94, fence) : '')
  const extra = level === 10 ? put(27, 96, 1.16, lanternPost) + put(138, 96, 1.12, lanternPost) : ''
  let house
  if (type === 'pond') house = pond(level)
  else if (type === 'well') house = well(level)
  else if (outdoor) house = court(level, type, main, secondary)
  else if (level < 3) house = put(73, 85, 0.92, base) + put(103, 79, 0.73, table) + placed(64, 88, 1.17, main)
  else house = workshop(level, type, main, secondary, code)
  const work =
    outdoor || type === 'pond' || (level < 3 && type !== 'well')
      ? ''
      : placed(level >= 9 ? 44 : 40, 97, code === 'MILL_HOUSE' && level >= 5 ? 1.36 : 1.03, main)
  const side = outdoor || level < 5 ? '' : placed(113, level >= 8 ? 99 : 96, level >= 8 ? 1.04 : 0.88, secondary)
  const garden = level === 10 ? put(18, 97, 0.77, tuft) + put(131, 101, 0.72, tuft) + put(98, 105, 0.51, lotus) : ''
  return landscape + house + extra + work + side + garden
}
const lanternPost = beam('M-2 0V-35M-9-34H10', 3) + put(6, -11, 0.85, lantern)

const coins = repeat(3, (i) =>
  put(
    10 * (i - 1),
    i === 1 ? 2 : 0,
    1.05,
    repeat(3, (j) => oval(0, -29 + 6 * j, 4.5, 4.5, gold, ink) + path(`M-1 ${-30 + 6 * j}h2v2h-2Z`, ink)),
  ),
)
const decor = {
  DECOR_WOOD: group(bench, logs),
  DECOR_FORAGE: group(tray(pine), herbs),
  DECOR_FISHING: rack(put(1, -2, 0.96, pail)),
  DECOR_STONE: group(stones, chest),
  DECOR_RANCH: group(sheaf, grain),
  DECOR_FARM: group(jar('#be7843', gold), grain),
  DECOR_COOKING: board + put(0, -1, 0.58, hearth),
  DECOR_BREWING: group(wine, jar('url(#pot)')),
  DECOR_DAIRY: table + put(0, -18, 0.78, milk),
  DECOR_FISHERY: fishRack,
  DECOR_MILL: group(wheel, lanternPost),
  DECOR_SEWING: group(dyeRack, chest),
  DECOR_CRAFT: bench + put(8, -21, 0.55, chest),
  DECOR_ALCHEMY: group(censer, basket(straw)),
  DECOR_SMITH: anvil,
  DECOR_SALVAGE: group(tray('#706667'), wheel),
  DECOR_CONVERT: board + put(6, -1, 0.75, chest),
  DECOR_TRADE: rack(coins),
  DECOR_ENHANCE: group(pail, basket(jade)),
}

export function yardLandmarkSvg(code, level, maxLevel = 10) {
  const isDecoration = Object.hasOwn(decor, code)
  const site = Object.hasOwn(sites, code) ? sites[code] : sites.LUMBER_YARD
  const stage = Math.round(Math.min(1, Math.max(0, level || 0) / (maxLevel > 0 ? maxLevel : 10)) * 10)
  let scene
  if (isDecoration) {
    scene =
      ground +
      stakes +
      placed(81, 93, stage > 0 ? 1.95 : 0.84, decor[code]) +
      (stage > 0 ? put(116, 96, 0.86, tuft) + put(37, 95, 0.82, tuft) : put(99, 93, 0.7, plank))
  } else {
    scene = yard(site, stage, code)
  }
  const palette = paints + gradient('tiles', roofColors[site[1]])
  return `<svg xmlns="http://www.w3.org/2000/svg" width="160" height="120" viewBox="0 0 160 120" stroke-linecap="round" stroke-linejoin="round"><defs>${palette}</defs><g transform="translate(0 5)">${scene}</g></svg>`
}
