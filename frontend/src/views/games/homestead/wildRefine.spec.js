import { describe, expect, it } from 'vitest'
import { trekBlueprintRate, wildRefinePlan } from './wildRefine'

const recipe = { cost: { trophy: 1, kit: 1 }, reward: { field: 1, meal: 1 } }
const rate = { unit: 500, limit: 1300 }

describe('奇境战利品', () => {
  it('按最短缺的那一项计算可炼成组数，材料追溯保留整批需求', () => {
    const plan = wildRefinePlan(recipe, { trophy: 20, kit: 2 }, 3, rate)
    expect(plan).toMatchObject({
      max: 2,
      ready: false,
      cost: { trophy: 3, kit: 3 },
      reward: { field: 3, meal: 3 },
      xp: 1300,
    })
    expect(wildRefinePlan(recipe, { trophy: 20, kit: 2 }, 2, rate)).toMatchObject({ ready: true, xp: 1000 })
    expect(wildRefinePlan(recipe, { trophy: 20 }, 1, rate).max).toBe(0)
    expect(recipe.cost.kit).toBe(1)
  })

  it('限制单次组数，空白、非法输入不提交，满级不再承诺经验', () => {
    const inventory = { trophy: 100, kit: 150 }
    for (const n of ['', 0, -2, 1.5, 100, NaN]) {
      expect(wildRefinePlan(recipe, inventory, n, rate)).toMatchObject({ ready: false, valid: false, xp: 0 })
    }
    expect(wildRefinePlan(recipe, inventory, 99, { unit: 0, limit: 0 })).toMatchObject({ ready: true, max: 99, xp: 0 })
  })

  it('只显示当前路线可以抽到且尚未学会的图样池', () => {
    const charts = [
      { code: 'elite', learned: true },
      { code: 'boss', learned: false },
    ]
    expect(trekBlueprintRate({ patterns: ['elite'], patternPpm: 30000 }, charts)).toBe(0)
    expect(trekBlueprintRate({ patterns: ['elite', 'boss'], patternPpm: 40000 }, charts)).toBe(4)
    expect(trekBlueprintRate({ patterns: ['elite', 'boss'], patternPpm: 30000 }, charts)).toBe(3)
    expect(trekBlueprintRate({}, charts)).toBe(0)
  })
})
