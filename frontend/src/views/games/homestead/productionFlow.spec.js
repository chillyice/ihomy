import { describe, it, expect } from 'vitest'
import { productionFocus, productionGraph, productionNodes, searchJobs } from './productionFlow'

const job = (code, inputs = [], category = 'MATERIAL') => ({
  code,
  skill: 'CRAFT',
  name: code,
  product: { category, tier: 5 },
  inputs: inputs.map((item) => ({ item, qty: 5 })),
  outputs: [{ item: code, qty: 6 }],
  stage: inputs.length ? 'SECOND' : 'FIRST',
})
const gear = (code) => ({
  code,
  craftSkill: 'CRAFT',
  name: code,
  requireLevel: 50,
  craftCost: {
    materials: [
      { item: '银杏板', qty: 1 },
      { item: '银杏柜', qty: 3 },
      { item: '铁扣', qty: 1 },
    ],
  },
})
const makeNodes = () =>
  productionNodes(
    [job('银杏板'), job('银杏柜', ['银杏板'], 'PRODUCT'), job('梁架', ['银杏板'])],
    [],
    [gear('秋杏护腕'), gear('秋杏挂坠')],
    (x) => x,
  )
describe('当前手艺的工序图', () => {
  it('材料不足仍可查看，等级与场地门槛优先于缺料', () => {
    const nodes = productionNodes(
      [{ ...job('木板'), state: 'MATERIALS' }],
      [{ ...gear('木锤'), ok: true }],
      [
        { ...gear('护腕'), levelOk: false, gate: '研习' },
        { ...gear('挂坠'), gate: '研习' },
        { ...gear('木戒'), ok: false },
      ],
      (x) => x,
    )
    expect(nodes.map((n) => [n.state, n.muted])).toEqual([
      ['MATERIALS', false],
      ['READY', false],
      ['LOCKED', true],
      ['BUILDING', true],
      ['MATERIALS', false],
    ])
  })
  it('点挂坠只沿上游走，保留板到柜、板到挂坠、柜到挂坠三条线', () => {
    const graph = productionGraph(makeNodes())
    const { related, edges } = productionFocus(graph, 'craft:秋杏挂坠')
    expect(related).toEqual(new Set(['job:银杏板', 'job:银杏柜', 'craft:秋杏挂坠']))
    expect(edges.map((x) => [x.from, x.to, x.qty])).toEqual([
      ['job:银杏板', 'craft:秋杏挂坠', 1],
      ['job:银杏柜', 'craft:秋杏挂坠', 3],
      ['job:银杏板', 'job:银杏柜', 5],
    ])
  })
  it('点柜展开全部用途，但不追溯银杏板的其他用途或跨页原料', () => {
    const nodes = makeNodes()
    expect(nodes.map((n) => n.stage)).toEqual([0, 2, 1, 3, 3])
    const { related, edges } = productionFocus(productionGraph(nodes), 'job:银杏柜')
    expect(related).toEqual(new Set(['job:银杏柜', 'job:银杏板', 'craft:秋杏挂坠', 'craft:秋杏护腕']))
    expect(edges).toHaveLength(3)
  })
  it('本页继续加工的成品先列入加工工序', () => {
    const rows = productionNodes([job('豆粉', [], 'PRODUCT'), job('豆面饼', ['豆粉'], 'FOOD')], [], [], (x) => x)
    expect(rows.map((n) => n.stage)).toEqual([0, 2])
  })
  it('跳过自身回收，环路只访问一次，清空选择恢复全部', () => {
    const graph = productionGraph(productionNodes([job('甲', ['甲', '乙']), job('乙', ['甲'])], [], [], (x) => x))
    expect(productionFocus(graph, 'job:甲').edges).toHaveLength(2)
    expect(productionFocus(graph, '').related.size).toBe(0)
  })
  it('只在琢石技能可用时提供宝石搜索', () => {
    const content = { gems: [{ code: 'GEM', name: '悟道石' }] }
    expect(
      searchJobs(
        content,
        [],
        [],
        [],
        (x) => x.name,
        () => '',
      ),
    ).toEqual([])
    expect(
      searchJobs(
        content,
        [{ code: 'GEMCUTTING', name: '琢石' }],
        [],
        [],
        (x) => x.name,
        () => '',
      )[0],
    ).toMatchObject({ craft: true, code: 'GEM', skill: 'GEMCUTTING' })
  })
  it('搜索工作名、产物和装备，只收录能从技能栏进入的项目', () => {
    const actions = [
      { code: 'MAKE', name: '打柜子', skill: 'CRAFT', yields: [{ item: 'CABINET' }] },
      { skill: 'OLD', code: 'OLD' },
      { battle: true, skill: 'CRAFT' },
    ]
    const rows = searchJobs(
      { actions },
      [{ code: 'CRAFT', name: '木作' }],
      [],
      [gear('秋杏挂坠')],
      (r) => r.name,
      () => '银杏柜',
    )
    expect(rows.map((r) => r.code)).toEqual(['MAKE', '秋杏挂坠'])
    expect(rows[0].query).toContain('打柜子 银杏柜')
    expect(rows[1].craft).toBe(true)
  })
})
