import { describe, it, expect } from 'vitest'
import { suggestedJobs, weeklyPlan, offlineBatch, discoveryOverview, discoveryEstimate, discoveryBatch } from './homesteadGrowth'

describe('采集发现与周常', () => {
  it('整批的发现只算新攒够的份数，旧的待领取数和本批进度余数不重复算', () => {
    const drop = { threshold: 100000, points: 220000, qty: 2 }
    expect(discoveryBatch(drop, 10000, 15000, 3)).toEqual({ low: 0, high: 2 })
    expect(discoveryBatch(drop, 10000, 15000, 4)).toEqual({ low: 2, high: 2 })
    expect(discoveryBatch(drop, 10000, 15000, 2)).toBeNull()
    expect(discoveryBatch(drop, 100000, 0, 2)).toEqual({ low: 4, high: 4 })
    expect(discoveryBatch(drop, 10000, 0, 0)).toBeNull()
  })
  it('离线建议按实际时长取整轮，采集填轮数，加工只计保底份数', () => {
    const preview = { capHours: 24, perMs: 50792, efficiencyBp: 14100 }
    const rounds = Math.floor(86400000 / 50792)
    expect(offlineBatch(preview, 9999)).toEqual({ hours: 24, count: rounds })
    expect(offlineBatch({ ...preview, stockLimited: true }, 9999)).toEqual({ hours: 24, count: rounds * 2 })
    expect(offlineBatch(preview, rounds)).toBeNull()
    expect(offlineBatch(preview, 0)).toBeNull()
    expect(offlineBatch({ ...preview, perMs: 1000 }, 9999)).toBeNull()
    expect(offlineBatch(null, 9999)).toBeNull()
  })
  it('周常先减队列里的剩余工作，优先足量，不把不可做的高阶动作推荐为可做', () => {
    const row = { target: 40, progress: 31, skill: 'COOKING' }
    const base = { code: 'DOUGH', state: 'READY', level: 1, inputs: [{ item: 'A', qty: 1 }] }
    const jobs = [base, { ...base, level: 13, code: 'RICE', inputs: [{ item: 'B', qty: 1 }] }, { ...base, level: 100, state: 'LOCKED' }]
    const queue = [{ action: 'DOUGH', times: 7, done: 2 }]
    expect(weeklyPlan(row, jobs, { A: 7, B: 2 }, queue)).toEqual({ code: 'DOUGH', skill: 'COOKING', runs: 4 })
    expect(weeklyPlan(row, jobs, { A: 7, B: 4 }, queue)).toMatchObject({ code: 'RICE', runs: 4 })
    expect(weeklyPlan(row, jobs, { A: 7 }, [{ action: 'DOUGH', times: 0 }])).toBeNull()
    expect(suggestedJobs([{ ...base, code: 'RANDOM', zone: true }, base]).map((a) => a.code)).toEqual(['DOUGH'])
  })
  it('手札劳作优先交付所需的配方，受缺口、队列和库存限制，不会把 12 次劳作全做成只缺两次的成品', () => {
    const row = { target: 12, progress: 0, skill: 'CRAFT' }
    const pack = { code: 'BRACE', skill: 'CRAFT', level: 13, state: 'READY', inputs: [{ item: 'A', qty: 2 }] }
    const jobs = [pack, { ...pack, code: 'TOOL', level: 75, inputs: [{ item: 'B', qty: 1 }] }]
    const steps = [
      { action: pack, remaining: 2 },
      { action: { code: 'OTHER', skill: 'FARM' }, remaining: 18 },
    ]
    expect(weeklyPlan(row, jobs, { A: 10, B: 50 }, [], steps)).toMatchObject({ code: 'BRACE', runs: 2 })
    expect(weeklyPlan(row, jobs, { A: 3, B: 50 }, [], steps)).toMatchObject({ code: 'BRACE', runs: 1 })
    expect(weeklyPlan(row, jobs, { A: 10, B: 50 }, [{ action: 'TOOL', times: 11, done: 0 }], steps)).toMatchObject({
      code: 'BRACE',
      runs: 1,
    })
    expect(weeklyPlan(row, jobs, { A: 10, B: 50 }, [], [{ ...steps[0], remaining: 0 }])).toMatchObject({ code: 'TOOL', runs: 12 })
  })
  it('同场景发现合并，精修进度分开，按效率估算下一件，不混入他门手艺', () => {
    const jobs = [
      ['WOOD', 'a'],
      ['WOOD', 'a'],
      ['WOOD', 'b'],
      ['FARM', 'c'],
    ].map(([skill, key]) => ({ skill, discoveries: [{ key }] }))
    const rows = [
      { key: 'a', threshold: 1000000, points: 10000 },
      { key: 'b', threshold: 2000000, points: 2100000, available: 1 },
      { key: 'c', threshold: 100000, points: 24000 },
    ]
    const overview = discoveryOverview(jobs, rows, 'WOOD')
    expect(overview.map((r) => r.key)).toEqual(['b', 'a'])
    expect(discoveryEstimate(rows[0], 10000, 12000)).toEqual({ fastest: 33, slowest: 50, percent: 1, perUnit: 1 })
    expect(discoveryEstimate(rows[1], 2000000, 0)).toEqual({ fastest: 1, slowest: 1, percent: 5, perUnit: 100 })
  })
})
