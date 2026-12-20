import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'

// 采集地区(content/homestead/zones.json)是后端合成「地区动作」的原料:
// 每门采集技能每阶一个地区,地区动作的 yields 就是同阶野外采集动作的产出并集。
// 这里守住「地区—特产—配方」三边不脱节,免得只加地区忘了给新素材留用途。
const dir = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const load = (name) => JSON.parse(readFileSync(new URL(name, dir), 'utf8'))
const zones = load('zones.json')
const production = load('production-v2.json')
const actions = load('actions.json').actions
const items = load('items.json').items

const TIERS = [1, 13, 25, 37, 50, 62, 75, 88, 100]
const GATHER = ['WOOD', 'FORAGE', 'FISHING', 'STONE', 'RANCH', 'FARM']
const PROCESS = ['CRAFT', 'SEWING', 'FISHERY', 'SMITH', 'DAIRY', 'MILL']
const minimumYield = ({ skill, tier, line }) => {
  const main = line === 'MAIN'
  if (tier < 4) return main ? 4 : 8
  if (skill === 'RANCH') return main ? 4 : 6
  return main ? 6 : 8
}
const tierOf = (level) => {
  let tier = 0
  TIERS.forEach((from, i) => {
    if (level >= from) tier = i + 1
  })
  return tier
}

describe('homestead gathering zones', () => {
  it('covers every gather skill tier once and points the code at its tier', () => {
    expect(zones.zones).toHaveLength(GATHER.length * TIERS.length)
    for (const skill of GATHER) {
      const rows = zones.zones.filter((zone) => zone.skill === skill)
      expect(rows.map((zone) => zone.tier)).toEqual([1, 2, 3, 4, 5, 6, 7, 8, 9])
      for (const zone of rows) {
        expect(zone.code).toBe(`ZONE_${skill}_T${zone.tier}`)
        expect(zone.name).toBeTruthy()
        expect(zone.name_en).toBeTruthy()
      }
    }
  })

  it('adds one same-tier material per zone, obtainable by a single gather action and used by a recipe', () => {
    const itemCodes = new Set(items.map((item) => item.code))
    const actionCodes = new Set(actions.map((action) => action.code))
    expect(zones.items).toHaveLength(GATHER.length * TIERS.length)
    zones.items.forEach((item) => {
      expect(itemCodes.has(item.code)).toBe(false)
      expect(item.category).toBe('MATERIAL')
      expect(item.sell_price).toBeGreaterThan(0)
      expect(item.name).toBeTruthy()
      expect(item.name_en).toBeTruthy()
      itemCodes.add(item.code)
    })
    const extraCodes = [...zones.gather_actions, ...zones.processing].map((action) => action.code)
    expect(new Set(extraCodes).size).toBe(extraCodes.length)
    extraCodes.forEach((code) => expect(actionCodes.has(code)).toBe(false))
    for (const item of zones.items) {
      const gathered = zones.gather_actions.filter((action) => action.yields.some((out) => out.item === item.code))
      expect(gathered).toHaveLength(1)
      const making = gathered[0]
      expect(GATHER).toContain(making.skill)
      expect(making.inputs ?? []).toHaveLength(0)
      expect(making.yields).toHaveLength(1)
      expect(making.yields[0].qty).toBeGreaterThan(0)
      expect(making.yields[0].qty_max).toBeGreaterThanOrEqual(making.yields[0].qty)
      const material = production.materials.find((row) => row.legacyItem === item.code)
      const target = production.actions.find((row) => row.code === production.legacyGather[making.code])
      expect(material?.item).toBeTruthy()
      const tier = tierOf(making.level)
      const min = minimumYield(material)
      expect(target?.yields).toEqual([{ item: material.item, qty: min, qty_max: min * 2 }])
      expect(target.rares ?? []).toHaveLength(0)
      expect(tier).toBeGreaterThanOrEqual(1)
      expect(zones.zones.some((zone) => zone.skill === making.skill && zone.tier === tier)).toBe(true)
      // 稀有按界段挂:1/13/25 不出,37 起一份稀有,75 起再加 EPIC(与工作动作同一张稀有表)
      const expectedRares = tier <= 3 ? 0 : tier <= 6 ? 1 : 2
      expect(making.rares ?? []).toHaveLength(expectedRares)
      const used = zones.processing.filter((action) => (action.inputs ?? []).some((need) => need.item === item.code))
      expect(used).toHaveLength(1)
      expect(PROCESS).toContain(used[0].skill)
      expect(tierOf(used[0].level)).toBe(tierOf(making.level))
      used[0].yields.forEach((out) => expect(itemCodes.has(out.item)).toBe(true))
    }
  })

  it('shows the scene name and the exact three directed yield ranges in every live pool', () => {
    const byCode = new Map(production.actions.map((action) => [action.code, action]))
    for (const zone of zones.zones) {
      const prefix = 'G2_' + zone.skill + '_T' + zone.tier + '_'
      const scene = byCode.get(prefix + 'ALL')
      expect([scene.name, scene.name_en]).toEqual([zone.name, zone.name_en])
      const materials = production.materials.filter((row) => row.skill === zone.skill && row.tier === zone.tier)
      expect(materials).toHaveLength(3)
      expect(materials.filter((row) => row.line === 'MAIN')).toHaveLength(1)
      const pool = materials.map((material) => {
        const action = byCode.get(prefix + material.line)
        expect([action.name, action.name_en]).toEqual([material.name, material.nameEn])
        const qty = minimumYield(material)
        expect(action.yields).toEqual([{ item: material.item, qty, qty_max: qty * 2 }])
        return action.yields[0]
      })
      expect(scene.yields).toEqual(pool)
    }
  })

  it('keeps every zone pool a set of same-skill same-tier raw materials', () => {
    const known = new Set([...items, ...zones.items].map((item) => item.code))
    for (const zone of zones.zones) {
      const pool = new Set(
        [...actions, ...zones.gather_actions]
          .filter((action) => action.skill === zone.skill && !(action.inputs ?? []).length && !action.battle)
          .filter((action) => tierOf(action.level) === zone.tier)
          .flatMap((action) => action.yields.map((out) => out.item)),
      )
      expect(pool.size).toBeGreaterThanOrEqual(3)
      pool.forEach((code) => expect(known.has(code)).toBe(true))
    }
  })
})
