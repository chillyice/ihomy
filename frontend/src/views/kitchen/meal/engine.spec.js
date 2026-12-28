import { describe, expect, it } from 'vitest'
import { blank, makeDish, supplies, consumption, schedule, parseOrder, rankRecipes } from './engine'
const recipe = (id, quantity, unit) => ({
  id,
  name: '菜' + id,
  ingredients: JSON.stringify([{ name: '盐', quantity, unit }]),
  steps: JSON.stringify([
    { content: '切菜', duration_seconds: 60 },
    { content: '炒菜', duration_seconds: 300 },
  ]),
})
const meal = () => {
  const result = blank('2026-12-28', 'DINNER')
  result.burners = 1
  result.dishes = [makeDish(recipe(1, 2, '克')), makeDish(recipe(2, 0.01, '斤'))]
  return result
}
describe('整餐协作', () => {
  it('合并已知单位且保留适量', () => {
    const m = meal()
    m.people = 2
    m.dishes.push(makeDish(recipe(3, '适量', '')))
    const rows = supplies(
      m,
      [
        { id: 2, name: '盐', quantity: 1, unit: '克' },
        { id: 1, name: '盐', quantity: 1, unit: '克', stored_at: '2020-01-01', shelf_life: 1 },
      ],
      Date.UTC(2026, 1, 1),
    )
    expect(rows[0]).toMatchObject({ quantity: 3.5, missing: 2.5, available: 1 })
    expect(rows[1]).toMatchObject({ quantity: '适量', missing: null })
    expect(consumption(rows)).toEqual([{ id: 2, amount: 1, name: '盐' }])
  })
  it('同一人或灶台不能同时占用，开始后随时重排', () => {
    const m = meal()
    const plan = schedule(m, 0)
    expect(plan).toHaveLength(4)
    expect(plan.at(-1).finish).toBe(+new Date('2026-12-28T18:30:00'))
    for (let i = 1; i < plan.length; i++) expect(plan[i].start).toBeGreaterThanOrEqual(plan[i - 1].finish)
    m.status = 'COOKING'
    m.dishes[0].done = true
    expect(schedule(m, 5000).map((x) => x.start)).toEqual([5000, 65000])
  })
  it('等待允许交错，但保留设备占用', () => {
    const m = meal()
    m.status = 'COOKING'
    m.dishes[0].timing[1] = { seconds: 600, passive: true, device: 'STOVE' }
    const plan = schedule(m, 0)
    expect(plan.at(-1).finish).toBe(960000)
    expect(plan.filter((x) => x.device === 'STOVE')[1].start).toBeGreaterThanOrEqual(660000)
  })
  it('排除不想吃的食材', () => {
    expect(rankRecipes([recipe(1, 1, '克')], meal(), [], { exclude: ['盐'] })).toEqual([])
  })
  it('点名切菜，延时和备料；否定句不执行', () => {
    expect(parseOrder('小厨，切换到清蒸鱼')).toEqual({ action: 'switch', name: '清蒸鱼' })
    expect(parseOrder('再加两分钟')).toMatchObject({ action: 'adjust', seconds: 120 })
    expect(parseOrder('番茄准备好了')).toEqual({ action: 'check', name: '番茄' })
    expect(parseOrder('不要切换到清蒸鱼')).toBeNull()
    expect(parseOrder('不要计时两分钟')).toBeNull()
  })
})
