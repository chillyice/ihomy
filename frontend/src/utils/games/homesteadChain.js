// 工料谱:从内容表展开一件物品的上下游链路(纯函数,只读蓝本,不碰存档)。
// 链接口径与图鉴「来源与用途」共用 itemRoutes,这里再补三件事:
// 1) 把配方段拆成「工序标题 + 原料/产物行」,并按配方递归到更上层/更下层;
// 2) 收口 itemRoutes 没覆盖的几类:宝石合成、兑换与换物;
// 3) 汇总「做 1 份要备哪些基础原料」。
// 数量一律折算成「每 1 份上一级需要多少」,小数保留两位,整数不带小数点。
import { itemRoutes } from './homesteadItems.js'

/** 物品链最多看 10 层物品(工序与物品各占一级),实测最长配方链 8 层,再深只可能是回环 */
const MAX_DEPTH = 20
/** 单侧行数上限:防病态配方把 DOM 撑爆,超出后只保留已展开的部分 */
const MAX_ROWS = 240

/** 配方类链接:它们能组成「工序 → 原料/产物」的链,其余链接是终点来源/去向 */
const PROCESS_KINDS = new Set(['action', 'gem'])

const num = (value) => {
  const n = Number(value)
  return Number.isFinite(n) ? n : 0
}

/** 展示用数量:整数原样,小数四舍五入到两位 */
export function roundQty(value) {
  const n = num(value)
  if (n <= 0) return 0
  if (Math.abs(n - Math.round(n)) < 1e-9) return Math.round(n)
  return Math.round(n * 100) / 100
}

/** 宝石合成料:普通材料 + 同族宝石 3:1,两者在链路上都是物品 */
function gemInputs(craft) {
  return [
    ...(craft?.materials || []).map((row) => ({ item: row.item, qty: num(row.qty) || 1 })),
    ...(craft?.gems || []).map((row) => ({ item: row.code, qty: num(row.qty) || 1 })),
  ].filter((row) => row.item)
}

function pushLink(routes, code, side, entry) {
  const list = routes[code]?.[side]
  if (list) list.push(entry)
  return list
}

function addUnique(map, code, process) {
  if (!process) return
  const list = map.get(code) || []
  if (!list.some((one) => one.code === process.code)) list.push(process)
  map.set(code, list)
}

function amountQty(list, code) {
  for (const row of list || []) {
    if (row.item === code) return num(row.qty)
  }
  return 0
}

/**
 * 把一条链接归一成工序:动作直接取 inputs/yields,宝石取 gems.json 的合成配方。
 * 非配方链接返回 null(由页面按来源/去向单独展示)。
 */
export function processOf(link) {
  if (!link) return null
  if (link.kind === 'action') {
    const action = link.def || {}
    return {
      kind: 'action',
      code: action.code,
      name: action.name,
      nameEn: action.nameEn,
      skill: action.skill,
      level: num(action.level),
      seconds: num(action.seconds),
      zone: !!action.zone,
      inputs: (action.inputs || []).map((row) => ({ item: row.item, qty: num(row.qty) })),
      outputs: (action.yields || []).map((row) => ({ item: row.item, qty: num(row.qty), qtyMax: num(row.qtyMax) })),
    }
  }
  if (link.kind === 'gem') {
    const gem = link.def || {}
    const craft = gem.craft || {}
    return {
      kind: 'gem',
      code: gem.code,
      name: gem.name,
      nameEn: gem.nameEn,
      skill: craft.skill || 'CRAFT',
      level: num(gem.tier),
      seconds: Math.round(num(craft.perMs) / 1000),
      zone: false,
      inputs: gemInputs(craft),
      outputs: [{ item: gem.code, qty: 1 }],
    }
  }
  return null
}

/**
 * 建链路索引:
 *   routes     item → { sources, uses }(itemRoutes 口径 + 下面补齐的几类)
 *   items      物品蓝本
 *   producers  item → 能做它的工序列表(多配方全收)
 *   consumers  item → 会消耗它的工序列表
 */
export function chainIndex(content) {
  const routes = itemRoutes(content)
  const items = new Map((content?.items || []).map((def) => [def.code, def]))

  // 宝石合成:gems.json 是独立蓝本,itemRoutes 只覆盖动作与装备
  for (const gem of content?.gems || []) {
    const craft = gem.craft
    if (!gem.code || !craft) continue
    pushLink(routes, gem.code, 'sources', { kind: 'gem', def: gem })
    for (const input of gemInputs(craft)) pushLink(routes, input.item, 'uses', { kind: 'gem', def: gem })
  }

  // 兑换与换物是一对多:两个方向都要能查到
  for (const def of content?.items || []) {
    for (const target of new Set(def.redeemTargets || [])) {
      pushLink(routes, target, 'sources', { kind: 'redeem', def })
      pushLink(routes, def.code, 'uses', { kind: 'redeem', def, target })
    }
    for (const other of new Set(def.swapPool || [])) {
      if (other === def.code) continue
      const offer = def.directedSwap?.find((row) => row.targetItemCode === other)
      const link = { kind: 'swap', def, other, offer }
      pushLink(routes, def.code, 'uses', link)
      pushLink(routes, other, 'sources', link)
    }
  }

  const producers = new Map()
  const consumers = new Map()
  for (const [code, sides] of Object.entries(routes)) {
    for (const link of sides.sources) addUnique(producers, code, processOf(link))
    for (const link of sides.uses) addUnique(consumers, code, processOf(link))
  }
  return { routes, items, producers, consumers }
}

// 只把与中心物品直接相连的节点画在图上。完整配方保留在所属分组，按需展开。
function processGroup(process, skills) {
  if (process.skill === 'STARGAZING') return 'observe'
  if (process.skill === 'SALVAGE') return 'salvage'
  if (process.zone || skills[process.skill]?.kind === 'GATHER' || !process.inputs.length) return 'gather'
  return 'make'
}

export function chainGroups(view, side, skills = {}, crafts = []) {
  const up = side === 'up'
  const groups = new Map()
  function group(kind) {
    if (!groups.has(kind)) groups.set(kind, { kind, nodes: [], recipes: [] })
    return groups.get(kind)
  }
  for (const block of view[side].blocks) {
    const { process, related } = block
    const bucket = group(processGroup(process, skills))
    const amounts = up ? process.inputs : process.outputs
    if (!amounts.length) {
      bucket.nodes.push({ kind: 'process', process, related })
      continue
    }
    bucket.recipes.push(block)
    // 深层配方有行数预算，不能用截断后的树反推直连物品。
    for (const row of amounts) {
      const qty = related ? roundQty(row.qty / related) : null
      bucket.nodes.push({ kind: 'item', code: row.item, qty, process })
    }
  }
  for (const link of view[side].others) {
    if (link.kind === 'redeem' || link.kind === 'swap') {
      const code = up ? link.def.code : link.target || link.other
      group(link.kind).nodes.push({ kind: 'item', code, offer: link.offer })
    } else {
      group(link.kind).nodes.push(link)
    }
  }
  const def = view.item
  if (def?.serviceSkill) {
    const kind = up ? 'find' : 'findUse'
    group(kind).nodes.push({ kind, def })
  }
  if (!up) {
    for (const craft of crafts) group('compatible').nodes.push({ kind: 'compatible', def: craft })
    if (def?.buff) group('consume').nodes.push({ kind: 'consume', def })
    if (num(def?.sellPrice) > 0) group('sell').nodes.push({ kind: 'sell', def })
  }
  return [...groups.values()]
}

/** 递归展开一侧的配方行:配方标题与原料/产物行交错,带缩进层级 */
function expandSide(index, code, factor, depth, dir, maxDepth, budget, path, rows) {
  if (depth > maxDepth) return
  const map = dir === 'up' ? index.producers : index.consumers
  for (const process of map.get(code) || []) {
    if (budget.left <= 0) return
    const related = dir === 'up' ? amountQty(process.outputs, code) : amountQty(process.inputs, code)
    if (!related) continue
    rows.push({ type: 'recipe', process, depth, produceQty: roundQty(related) })
    budget.left -= 1
    for (const amount of dir === 'up' ? process.inputs : process.outputs) {
      if (budget.left <= 0) return
      const qty = (factor * amount.qty) / related
      const more = map.get(amount.item) || []
      const row = { type: 'item', code: amount.item, qty: roundQty(qty), depth: depth + 1, alt: more.length }
      rows.push(row)
      budget.left -= 1
      if (path.has(amount.item)) {
        row.cycle = true
        continue
      }
      if (!more.length) {
        row.raw = true
        continue
      }
      path.add(amount.item)
      expandSide(index, amount.item, qty, depth + 2, dir, maxDepth, budget, path, rows)
      path.delete(amount.item)
    }
  }
}

/** 一侧视图:每条工序一块(标题 + 行),另一类是采集/掉落/装备制造这些终点链接 */
function sideView(index, code, dir, maxDepth, budget) {
  const map = dir === 'up' ? index.producers : index.consumers
  const blocks = (map.get(code) || []).map((process) => {
    const related = dir === 'up' ? amountQty(process.outputs, code) : amountQty(process.inputs, code)
    const rows = []
    const path = new Set([code])
    for (const amount of dir === 'up' ? process.inputs : process.outputs) {
      if (budget.left <= 0) break
      const qty = related > 0 ? amount.qty / related : 1
      rows.push({ type: 'item', code: amount.item, qty: roundQty(qty), depth: 0, alt: (map.get(amount.item) || []).length })
      budget.left -= 1
      expandSide(index, amount.item, qty, 1, dir, maxDepth, budget, path, rows)
    }
    return { process, related: roundQty(related), rows }
  })
  const others = (index.routes[code]?.[dir === 'up' ? 'sources' : 'uses'] || []).filter((link) => !PROCESS_KINDS.has(link.kind))
  return { blocks, others }
}

/**
 * 「做 1 份」要备的基础原料合计。
 * 多配方时取内容表里的第一条(页面会注明),回环与过深链直接截停。
 */
export function baseMaterials(index, code, { maxItems = 40 } = {}) {
  const totals = new Map()
  const path = new Set()
  const walk = (item, amount, hop) => {
    if (hop > MAX_DEPTH || !(amount > 0) || path.has(item)) return
    const producers = index.producers.get(item) || []
    if (!producers.length) {
      totals.set(item, (totals.get(item) || 0) + amount)
      return
    }
    const process = producers[0]
    // 采集/直接获得(配方没有投入)本身就是基础原料
    if (!process.inputs.length) {
      totals.set(item, (totals.get(item) || 0) + amount)
      return
    }
    const out = amountQty(process.outputs, item)
    if (!out) return
    path.add(item)
    for (const input of process.inputs) walk(input.item, (amount * input.qty) / out, hop + 1)
    path.delete(item)
  }
  walk(code, 1, 0)
  return [...totals]
    .map(([item, qty]) => ({ code: item, qty: roundQty(qty) }))
    .sort((a, b) => b.qty - a.qty || (a.code < b.code ? -1 : 1))
    .slice(0, maxItems)
}

/** 页面要的一整份视图:上游块、下游块、终点链接与基础原料合计 */
export function chainView(index, code, { maxDepth = MAX_DEPTH, maxRows = MAX_ROWS } = {}) {
  const item = index?.items?.get(code) || null
  if (!index || !code) return null
  const budget = { left: maxRows }
  return {
    code,
    item,
    tier: num(item?.tier),
    up: sideView(index, code, 'up', maxDepth, budget),
    down: sideView(index, code, 'down', maxDepth, budget),
    base: baseMaterials(index, code),
    truncated: budget.left <= 0,
  }
}
