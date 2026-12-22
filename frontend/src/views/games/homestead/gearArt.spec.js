import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { OFFHAND_ICONS } from '@/utils/games/homesteadDoll'
import { gearArt, gearArtwork } from './gearArt'

const dir = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const read = (file) => JSON.parse(readFileSync(new URL(file, dir), 'utf8'))

const crafting = readFileSync(new URL('../../../java/com/ihomy/homestead/content/HomesteadCrafting.java', dir), 'utf8')
const tiers = crafting
  .match(/WORKWEAR_TIERS = List\.of\(([^)]+)\)/)[1]
  .split(',')
  .map(Number)
const patterns = [
  ...crafting.matchAll(/(?:cloneAs\(sword, |buildWorkwear\(fishing, 4, |registerMerge\(frames, book, \w+, )"([A-Z_]+)"/g),
].map((match) => match[1])

// 武库由服务端运行时生成，目录文件只列原有装备。
const arsenal = readFileSync(new URL('../../../java/com/ihomy/homestead/content/HomesteadArsenal.java', dir), 'utf8')
const branches = [...arsenal.matchAll(/^\s+([A-Z_]+)\((?:AttackType\.|"(?:MELEE|RANGED|MAGIC)")/gm)].map((match) => match[1])
const arsenalCodes = branches.flatMap((branch) => {
  const levels = branch === 'HAMMER' ? [1, 13, 25, 37, 50, 62, 75, 88, 100] : [25, 50, 75, 100]
  return levels.map((level) => `AR_${branch}_${level}`)
})

it('illustrates every catalog item and tool with a dedicated cell', () => {
  const trailCodes = new Set(
    read('crafting-v2.json').trail.flatMap(({ skill }) => ['A', 'B', 'PAIR'].map((part) => `TRAIL_${skill}_${part}`)),
  )
  expect(patterns).toHaveLength(6)
  const codes = [
    ...read('crafting-v2.json').workwear.flatMap(({ skill }) => tiers.map((tier) => `WORK_${skill}_${tier}`)),
    ...patterns,
    ...read('equipment.json').slots.map((row) => row.code),
    ...read('tools.json').tools.map((row) => row.code),
    ...trailCodes,
    'RIVER_REEDS',
    'RIVER_LOOM',
    'RIVER_KILN',
    'RIVER_HERON',
    'RIVER_STARS',
    'RIVER_BELL',
    ...arsenalCodes,
    ...read('wilds.json').enemies.map(({ id }) => `WILD_GEAR_${id}`),
    ...Object.keys(OFFHAND_ICONS),
  ]
  expect(new Set(gearArt.keys())).toEqual(new Set(codes))
  const positions = [0, 100 / 3, 200 / 3, 100]
  const validCells = new Set(positions.flatMap((x) => positions.map((y) => `${x}% ${y}%`)))
  const occupied = new Set()
  const weaponCells = new Set(positions.flatMap((x) => Array.from({ length: 22 }, (_, y) => x + '% ' + (y * 100) / 21 + '%')))
  const trailCells = new Set([0, 20, 40, 60, 80, 100].flatMap((x) => [0, 50, 100].map((y) => `${x}% ${y}%`)))
  for (const [code, { backgroundImage, backgroundPosition, backgroundSize }] of gearArt) {
    const trail = trailCodes.has(code)
    const weapon = code.startsWith('AR_')
    expect(backgroundSize, code).toBe(weapon ? '400% 2200%' : trail ? '600% 300%' : '400% 400%')
    expect((weapon ? weaponCells : trail ? trailCells : validCells).has(backgroundPosition), code).toBe(true)
    const cell = `${backgroundImage} ${backgroundPosition}`
    expect(occupied.has(cell), code).toBe(false)
    occupied.add(cell)
  }
})

it('奖励装备图样沿用原件图标，不产生新的图集格', () => {
  expect(gearArtwork('R_TIDE_AMULET')).toBeTruthy()
  expect(gearArtwork('R_TIDE_AMULET')).toBe(gearArt.get('TIDE_AMULET'))
  expect(gearArtwork('R_FLOW_PENDANT')).toBe(gearArt.get('ALL_THINGS_FLOW_PENDANT'))
  expect(gearArtwork('R_UNKNOWN')).toBeUndefined()
})

it('武库图集的分支与等级逐格对应，奖励图样也可取图', () => {
  const svg = readFileSync(new URL('../../../assets/games/homestead/gear-arsenal.svg', import.meta.url), 'utf8')
  expect(arsenalCodes).toHaveLength(85)
  for (const code of arsenalCodes) {
    const art = gearArtwork(code)
    const [x, y] = art.backgroundPosition.split(' ').map(parseFloat)
    expect(svg, code).toContain(
      'id="' + code + '" transform="translate(' + Math.round((x * 3 * 80) / 100) + ' ' + Math.round((y * 21 * 80) / 100) + ')"',
    )
    expect(gearArtwork('R_' + code)).toBe(art)
  }
})
