import { gearTier } from '@/utils/games/homesteadTier'
import { workCategory } from '@/utils/games/homesteadWorkList'
import { gearPurpose } from '@/utils/games/homesteadComparison'

// 一张卡对应一个可执行的工作。只索引当前技能的确定产物，不将额外掉落当作配方原料来源。
function craftState(row) {
  if (row.levelOk === false) return 'LOCKED'
  if (row.gate) return 'BUILDING'
  if (row.pending) return 'PENDING'
  if (row.maxed) return 'MAX'
  return row.ok || row.alternate?.ok ? 'READY' : 'MATERIALS'
}
export function productionNodes(actions, tools, gear, itemName) {
  const intermediate = new Set(actions.flatMap((row) => (row.inputs || []).map((x) => x.item)))
  const jobs = actions.map((row) => {
    const item = row.outputs?.[0]?.item
    const category = row.product?.category
    const stage = category && category !== 'MATERIAL' && !intermediate.has(item) ? 2 : row.stage === 'SECOND' ? 1 : 0
    return {
      id: 'job:' + row.code,
      code: row.code,
      art: item,
      name: (item && itemName(item)) || row.name,
      title: row.name,
      stage,
      tier: row.product?.tier,
      level: row.level,
      state: row.state,
      hint: row.tagText,
      muted: ['LOCKED', 'BUILDING'].includes(row.state),
      inputs: row.inputs || [],
      outputs: row.outputs || [],
      category: stage === 2 && category === 'PRODUCT' ? 'PRODUCT' : workCategory(row),
    }
  })
  const equipment = (row, tool) => ({
    id: 'craft:' + row.code,
    code: row.code,
    art: row.code,
    name: row.name,
    title: row.name,
    stage: 3,
    tier: tool ? row.tier : gearTier(row),
    level: row.requireLevel,
    state: craftState(row),
    hint: row.gate || row.pending || row.lackText,
    muted: row.levelOk === false || !!row.gate,
    inputs: row.craftCost?.materials || [],
    outputs: [],
    purpose: tool ? 'tool' : gearPurpose(row),
    type: row.attackType || (row.branch ? 'armor' : ''),
  })
  const seen = new Set()
  const duplicates = new Set()
  for (const job of jobs) {
    if (seen.has(job.name)) duplicates.add(job.name)
    seen.add(job.name)
  }
  for (const job of jobs) if (duplicates.has(job.name)) job.name = job.title
  return [...jobs, ...tools.map((row) => equipment(row, true)), ...gear.map((row) => equipment(row, false))]
}

export function productionGraph(nodes) {
  const byItem = new Map()
  const incoming = new Map()
  const outgoing = new Map()
  for (const node of nodes) {
    incoming.set(node.id, [])
    outgoing.set(node.id, [])
    for (const { item } of node.outputs) {
      if (!byItem.has(item)) byItem.set(item, new Set())
      byItem.get(item).add(node.id)
    }
  }
  for (const node of nodes) {
    for (const { item, qty } of node.inputs) {
      for (const from of byItem.get(item) || []) {
        if (from === node.id) continue
        const edge = { from, to: node.id, item, qty }
        incoming.get(node.id).push(edge)
        outgoing.get(from).push(edge)
      }
    }
  }
  return { incoming, outgoing }
}

// 两次单向遍历，不能从祖先转向其他后代，也不能把下游配方的其他原料带回来。
export function productionFocus(graph, selected) {
  const related = new Set()
  const edges = new Set()
  if (selected) {
    related.add(selected)
    for (const [index, key] of [
      [graph.incoming, 'from'],
      [graph.outgoing, 'to'],
    ]) {
      const seen = new Set([selected])
      for (const id of seen) {
        for (const edge of index.get(id) || []) {
          edges.add(edge)
          seen.add(edge[key])
          related.add(edge[key])
        }
      }
    }
  }
  return { related, edges: [...edges] }
}

export function searchJobs(content, skills, tools, gear, name, itemName) {
  const available = new Map(skills.map((row) => [row.code, row.name]))
  const results = []
  const jobs = content?.production?.gatheringJobs || []
  const gather = new Set(jobs.map((row) => row.skill))
  const targets = new Set(jobs.flatMap((row) => row.targets.map((t) => t.action)))
  const add = (skill, code, title, art, craft = false, extra = '') => {
    if (!available.has(skill)) return
    results.push({
      skill,
      skillName: available.get(skill),
      code,
      title,
      art,
      craft,
      query: [title, extra, code, available.get(skill)].join(' ').toLowerCase(),
    })
  }
  for (const action of content?.actions || []) {
    if (action.battle || ['TRADE', 'ENHANCE', 'CONVERT', 'SALVAGE'].includes(action.skill)) continue
    if (gather.has(action.skill) && !targets.has(action.code) && !action.gatherAll && !(action.level > 100 && !action.zone)) continue
    const products = action.yields || []
    add(action.skill, action.code, name(action), products[0]?.item, false, products.map((x) => itemName(x.item)).join(' '))
  }
  for (const gem of content?.gems || []) add('GEMCUTTING', gem.code, name(gem), gem.code, true)
  for (const row of [...tools.filter((t) => t.craftable), ...gear]) add(row.craftSkill, row.code, row.name, row.code, true, row.nextName)
  return results
}
