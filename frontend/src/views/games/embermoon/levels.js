// Coordinates in the 1280 × 720 stage. Floors and ledges both allow jumping through
// from below. A door always arrives at the matching door in the other room.
const floor = (x, y, w) => ({ x, y, w, ground: true })
const ledge = (x, y, w) => ({ x, y, w, ground: false })
const door = (x, y, to, need = '') => ({ x, y, to, need })
const item = (id, x, y, kind = 'shard') => ({ id, kind, x, y })
const beetle = (x, y, min, max) => ({ kind: 'beetle', x, y, min, max })
const moth = (x, y) => ({ kind: 'moth', x, y })

export const ROOMS = [
  {
    map: [0, 1],
    left: null,
    right: 1,
    platforms: [floor(0, 580, 736), floor(888, 580, 392), ledge(924, 302, 306)],
    lamp: { x: 152, y: 580 },
    doors: [door(1110, 302, 3, 'wing')],
    items: [item('moon', 800, 420)],
    enemies: [beetle(1040, 580, 926, 1196)],
  },
  {
    map: [1, 1],
    left: 0,
    right: 2,
    platforms: [floor(0, 580, 378), floor(518, 536, 216), floor(892, 580, 388), ledge(64, 284, 218), ledge(448, 254, 192)],
    lamp: null,
    doors: [],
    items: [item('bridge', 624, 472), item('vault', 542, 198), item('heart', 142, 225, 'heart')],
    enemies: [moth(700, 382), beetle(1054, 580, 935, 1172)],
  },
  {
    map: [2, 1],
    left: 1,
    right: null,
    platforms: [floor(0, 580, 708), floor(866, 580, 414), ledge(406, 458, 201), ledge(700, 336, 184), ledge(978, 220, 244)],
    lamp: { x: 170, y: 580 },
    doors: [],
    items: [item('garden', 1104, 515), item('wing', 1104, 163, 'wing')],
    enemies: [beetle(528, 580, 368, 666), moth(932, 356)],
  },
  {
    map: [0, 0],
    left: null,
    right: null,
    platforms: [floor(0, 580, 522), floor(678, 580, 602), ledge(670, 350, 240), ledge(224, 224, 244)],
    lamp: null,
    doors: [door(124, 580, 0), door(1156, 580, 4, 'dash')],
    items: [item('tower', 796, 292), item('dash', 324, 168, 'dash')],
    enemies: [beetle(942, 580, 736, 1060), moth(488, 345)],
  },
  {
    map: [1, 0],
    left: null,
    right: 5,
    platforms: [floor(0, 580, 378), floor(894, 580, 386)],
    lamp: null,
    doors: [door(124, 580, 3)],
    items: [item('abyss', 640, 260)],
    enemies: [beetle(1072, 580, 974, 1160)],
  },
  {
    map: [2, 0],
    left: 4,
    right: null,
    platforms: [floor(0, 580, 1280)],
    lamp: { x: 148, y: 580 },
    doors: [],
    items: [],
    enemies: [{ kind: 'boss', x: 974, y: 580 }],
  },
]

export const SHARDS = ROOMS.flatMap((room) => room.items).filter((i) => i.kind === 'shard')
