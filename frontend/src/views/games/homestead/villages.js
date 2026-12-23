import { trainingPlots } from './trainingPeak'
import { regionalSites } from './regionalSites'
export const villageTiles = { green: 0, fisher: 1, mine: 2, town: 4, pass: 5, sanctuary: 6, school: 7, waters: 8 }
export const villageParents = {
  estate: 'home',
  green: 'field',
  fisher: 'sheaf',
  mine: 'cliff',
  dojo: 'river',
  pass: 'citadel',
  sanctuary: 'snow',
  school: 'river',
  waters: 'town',
}
export const villagePins = {
  estate: [
    [23, 41, 'store', 'site:GRANARY'],
    [50, 39, 'wellSite', 'site:WELL'],
    [74, 44, 'drySite', 'site:DRYING_YARD'],
    [28, 70, 'notice', 'site:TASK_DESK'],
    [52, 69, 'school'],
    [76, 70, 'build', 'YARD'],
  ],
  green: [
    [24, 38, 'timber', 'site:LUMBER_YARD'],
    [50, 34, 'herbs', 'site:HERB_SHED'],
    [76, 38, 'grain', 'stall:GRAIN'],
    [20, 70, 'barn', 'site:BARN'],
    [40, 74, 'thresh', 'site:THRESHING_FLOOR'],
    [62, 68, 'hillPath', 'trip:HILL_PATH'],
    [83, 75, 'groveTrip', 'trip:BAMBOO_HOLLOW'],
  ],
  fisher: [
    [24, 39, 'pondSite', 'site:FISH_POND'],
    [48, 38, 'harvest', 'stall:HARVEST'],
    [73, 41, 'waters'],
    [37, 71, 'creek', 'trip:CREEK_VALLEY'],
    [64, 72, 'mistTrip', 'trip:MIST_CLIFF'],
  ],
  mine: [
    [25, 42, 'quarry', 'site:STONE_SHOP'],
    [51, 39, 'mountain', 'stall:MOUNTAIN'],
    [76, 43, 'forge', 'SMITH'],
    [36, 73, 'mineTrip', 'trip:OLD_MINE'],
    [66, 73, 'pineTrip', 'trip:PINE_RIDGE'],
  ],
  dojo: Object.entries(trainingPlots).map(([code, [x, y]]) => [x, y, code, 'site:' + code]),
  pass: [
    [24, 46, 'quench', 'ENHANCE'],
    [51, 42, 'salvage', 'SALVAGE'],
    [77, 46, 'trade', 'TRADE'],
    [36, 74, 'secret', 'trip:SECRET_REALM'],
    [66, 74, 'skyTrip', 'trip:SKY_PEAK'],
  ],
  sanctuary: [
    [25, 42, 'alchemy', 'ALCHEMY'],
    [50, 39, 'dojo'],
    [76, 43, 'forge', 'SMITH'],
    [35, 72, 'snowTrip', 'trip:SNOW_RIDGE'],
    [64, 72, 'iceTrip', 'trip:FROST_CAVE'],
  ],
  school: [
    [28, 51, 'academy', 'site:ACADEMY'],
    [52, 53, 'students', 'APPRENTICE'],
    [74, 48, 'notice', 'site:TASK_DESK'],
  ],
  waters: ['REEDS', 'LOOM', 'KILN', 'HERON', 'STARS', 'BELL'].map((c, i) => [17 + (i % 3) * 33, i < 3 ? 40 : 79, c, 'sail:' + c]),
}
export const icons = {
  green: 4,
  fisher: 5,
  mine: 6,
  pass: 7,
  sanctuary: 8,
  dojo: 9,
  school: 14,
  waters: 5,
  estate: 15,
  market: 0,
  craftFair: 1,
  grain: 0,
  mountain: 2,
  harvest: 3,
  pier: 11,
  salvage: 12,
  trade: 13,
  build: 15,
}
export function mapIcon(key, to) {
  if (to?.startsWith('trip:')) return 10
  return icons[key] ?? 15
}
export function mapSite(to, rows) {
  if (to?.startsWith('site:')) return rows.find((r) => r.code === to.slice(5))
  const skill = to === 'wood' ? 'CRAFT' : to
  return rows.find((r) => r.group === 'YARD' && r.skill && r.skill === skill)
}

// 按 1440 × 810 原画取点。沿海岸、山脊与水道描边，点击和裁图使用同一条闭合路径。
function trace(width, height, outline, sourceWidth = 1440) {
  const points = outline.split(' ').map((pair) => pair.split(',').map(Number))
  // 转角最多切掉四个原画像素，屋檐、塔尖这些短边保留大半。
  const project = (x, y) =>
    [Math.round((x / sourceWidth) * width * 10) / 10, Math.round((y / ((sourceWidth * 9) / 16)) * height * 10) / 10].join(' ')
  const near = ([x, y], [u, v]) => {
    const t = Math.min(0.35, sourceWidth / 360 / Math.hypot(u - x, v - y))
    return project(x + (u - x) * t, y + (v - y) * t)
  }
  return (
    points
      .map((p, i) => (i ? 'L' : 'M') + near(p, points.at(i - 1)) + 'Q' + project(...p) + ' ' + near(p, points[(i + 1) % points.length]))
      .join('') + 'Z'
  )
}
export const worldEdges = {
  cliff: trace(
    660,
    371,
    '0,61 37,68 70,46 102,23 133,25 157,34 157,47 199,32 231,31 252,20 264,28 270,59 289,55 342,61 349,88 373,83 389,108 417,77 438,77 450,106 464,114 478,140 475,158 450,156 437,166 407,158 373,173 338,176 304,153 275,155 236,195 199,207 166,187 138,199 126,187 100,180 123,168 103,155 69,151 46,136 3,124',
  ),
  snow: trace(
    660,
    371,
    '322,43 352,23 391,34 416,23 441,30 464,55 509,43 526,31 550,35 568,25 584,46 608,39 638,53 673,27 702,35 724,18 748,28 791,1 828,28 847,34 893,22 940,43 964,34 997,63 1066,23 1111,44 1125,70 1077,83 1064,110 1013,126 978,125 914,178 838,189 807,169 767,171 727,158 667,179 591,164 551,122 505,137 463,89 441,65 414,67 391,92 354,81',
  ),
  ridge: trace(
    660,
    371,
    '946,169 984,142 1021,133 1052,136 1077,118 1116,127 1110,110 1154,95 1164,66 1197,65 1217,84 1244,69 1281,81 1319,55 1361,50 1388,74 1440,82 1440,216 1402,213 1369,231 1314,223 1262,236 1235,229 1201,244 1170,240 1142,250 1119,244 1060,270 1015,243 984,238 967,212 1027,217 1054,196 987,188',
  ),
  peach: trace(
    660,
    371,
    '0,201 36,179 70,195 89,214 125,230 170,213 191,230 214,215 251,238 294,189 331,200 365,180 398,201 432,223 487,234 518,275 487,288 456,323 422,337 436,365 455,391 458,426 411,432 374,456 303,444 279,454 222,432 171,440 140,433 114,412 73,402 60,362 0,337',
  ),
  river: trace(
    660,
    371,
    '449,362 469,339 500,339 481,319 504,298 544,273 581,264 609,278 640,263 668,240 704,254 739,233 790,236 819,228 840,247 872,238 919,249 937,231 952,212 968,229 963,253 999,269 1017,266 1046,297 1035,314 1047,331 1024,349 990,357 971,380 881,401 828,400 803,388 785,374 723,376 710,405 748,419 769,444 725,460 655,471 571,451 528,435 479,424 497,408 468,388',
  ),
  citadel: trace(
    660,
    371,
    '1040,402 1056,356 1059,322 1072,304 1105,308 1128,269 1161,281 1174,261 1202,281 1216,257 1248,240 1281,253 1296,238 1349,269 1374,247 1410,217 1440,220 1440,403 1395,412 1338,430 1294,414 1250,421 1201,402 1168,412 1128,398 1090,422',
  ),
  field: trace(
    660,
    371,
    '0,347 37,355 78,378 113,395 134,439 183,442 213,457 236,449 262,469 304,452 336,476 378,454 403,477 369,510 344,522 366,554 388,574 382,598 420,621 436,674 481,705 446,739 486,784 423,789 370,776 320,793 233,772 198,784 171,755 142,770 100,750 79,726 28,720 40,690 0,672',
  ),
  sheaf: trace(
    660,
    371,
    '348,534 393,493 419,458 453,440 472,424 506,442 526,470 557,470 584,489 605,478 642,501 661,528 714,546 698,573 729,583 720,612 758,629 727,662 698,687 687,718 636,740 572,755 540,779 456,747 471,698 433,673 419,616 381,597 387,568',
  ),
  ferry: trace(
    660,
    371,
    '667,751 701,712 698,689 729,660 763,636 723,614 730,578 704,566 710,539 675,508 712,476 739,493 773,481 821,449 866,472 916,440 971,427 1009,467 1047,479 1077,498 1061,514 1017,532 1027,560 1071,577 1099,621 1063,651 1036,695 1000,720 1020,761 950,793 869,769 839,790 764,755 722,758',
  ),
  lake: trace(
    660,
    371,
    '985,399 1009,380 1065,416 1088,445 1127,420 1198,415 1270,435 1319,446 1352,421 1383,433 1428,405 1440,411 1440,696 1411,712 1424,733 1370,727 1327,759 1300,751 1271,769 1222,743 1170,757 1121,741 1086,752 1010,722 1039,684 1077,671 1100,620 1069,576 1015,539 1080,499 1030,469 1001,430',
  ),
}
const regionalEdges = Object.fromEntries(
  Object.entries(regionalSites).map(([id, sites]) => [
    id,
    Object.fromEntries(Object.entries(sites).map(([key, [, , outline]]) => [key, trace(400, 225, outline, 500)])),
  ]),
)
const details = {
  academy: 'M25 42H107V98L89 110 26 96Z',
  students: 'M134 106L157 95 173 96 178 64 221 64 227 95 271 99 265 134 139 136Z',
  notice: 'M286 36H347L352 110 294 108Z',
}
export function terrainEdge(id, key, x, y) {
  if (id === 'world') return worldEdges[key]
  const exact = regionalEdges[id]?.[key.startsWith('ZONE_') ? key.split('_')[1] : key] || details[key]
  if (exact) return exact
  if (id === 'waters')
    return (
      'M' +
      (x * 4 - 55) +
      ' ' +
      (y * 2.25 - 17) +
      'q4 -18 13 -20l12 -19 11 6 16 -26 11 19 10 -6 15 19 10 -1q23 24 7 32t-30 4q-12 14 -33 5t-42 -13Z'
    )
  return 'M' + (x * 4 - 34) + ' ' + y * 2.25 + 'q-8 -8 2 -17t17 -14q12 -10 18 -5l11 -5 12 13q17 -2 13 16t-24 19q-17 8 -34 -1Z'
}
