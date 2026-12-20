import { describe, expect, it } from 'vitest'
import { apprenticeProjection, apprenticeStock, usefulStock, gatherTargets } from './homesteadApprentice'

describe('学徒派工与待领估算', () => {
  const job = { code: 'G2_WOOD_T7_MAIN', seconds: 24, yields: [{ item: 'WOOD', qty: 4, qtyMax: 8 }] }
  const row = { skill: 'WOOD', hired: true, action: job.code, perMs: 24000, lastSettleAt: 10000, pendingCapMs: 43200000 }
  it('使用学徒实耗时而非玩家的耗时，够一整批才开放收取', () => {
    const first = apprenticeProjection(row, job, 4000, 69999)
    expect(first).toMatchObject({ cycleMs: 60000, ready: false, nextMs: 1, runs: 0, outputs: [{ item: 'WOOD', qty: 6, hourly: 360 }] })
    expect(apprenticeProjection(row, job, 4000, 70000)).toMatchObject({
      ready: true,
      unconfirmed: true,
      nextMs: 60000,
      stock: [{ item: 'WOOD', qty: 6 }],
    })
  })
  it('服务端快照包含先前改派的库存，单次离线最多计入十二小时', () => {
    const pending = [
      { item: 'TWIG', qty: 2 },
      { item: 'WOOD', qty: 6 },
    ]
    expect(apprenticeProjection({ ...row, pending }, job, 4000, 90000000).stock).toEqual([
      { item: 'TWIG', qty: 2 },
      { item: 'WOOD', qty: 4326 },
    ])
    expect(pending[1].qty).toBe(6)
    expect(apprenticeProjection({ ...row, pending, lastSettleAt: 70000 }, job, 4000, 70001)).toMatchObject({
      ready: true,
      unconfirmed: false,
      stock: pending,
    })
  })
  it('切换候选目标用所选配方，不推算随机货品', () => {
    const pre = apprenticeProjection(
      { ...row, hired: false, cycleMs: 60000 },
      { ...job, code: 'OTHER', seconds: 3, yields: [{ item: 'X', qty: 4, qtyMax: 7 }] },
      4000,
      90000,
    )
    expect(pre).toMatchObject({ cycleMs: 7500, outputs: [{ item: 'X', qty: 6, hourly: 2880 }], ready: false })
    expect(apprenticeProjection({ ...row, randomPool: true }, job, 4000, 70000)).toMatchObject({ stock: [], ready: true, random: true })
  })
  it('配方只给缺口提供收取入口，同一学徒的多种材料合并领，已排够的不重复推荐', () => {
    const apprentice = {
      keepBp: 4000,
      rows: [
        { ...row, pending: [{ item: 'TWIG', qty: 2 }] },
        { ...row, skill: 'OLD', hired: false },
      ],
    }
    const stock = apprenticeStock(apprentice, { [job.code]: job }, 70000)
    const wood = { item: 'WOOD', name: '木', missing: 4 }
    const twig = { item: 'TWIG', name: '枝', missing: 2 }
    expect(usefulStock([wood, twig], stock)).toEqual([{ item: 'WOOD', skill: 'WOOD', qty: 6, projected: true, name: '木' }])
    expect(usefulStock([{ ...wood, covered: true }], stock)).toEqual([])
    expect(usefulStock([{ ...wood, missing: 0, tailMissing: 2 }], stock)).toHaveLength(1)
    expect(usefulStock([wood], apprenticeStock(apprentice, { [job.code]: job }, 69999))).toEqual([])
    expect(apprentice.rows[0].pending).toHaveLength(1)
  })
  it('只列出已解锁的定向目标，去重并保留阶数', () => {
    const a = { level: 1, skill: 'WOOD', tier: 1, targets: [{ item: 'X', action: 'a' }] }
    expect(gatherTargets([a, a, { ...a, level: 13, targets: [{ item: 'Y', action: 'b' }] }], [{ code: 'WOOD', level: 12 }])).toEqual({
      WOOD: [{ item: 'X', action: 'a', tier: 1 }],
    })
  })
})
