// 图鉴/物品栏共用的纯函数:把内容表(蓝本)与存档(持有)拼成可检索的条目清单。
// 物品、工具、装备三类都在这里归并——图鉴查全部,物品栏只取已拥有的那一份。
import { gearTier } from './homesteadTier.js'

/** 物品分类的展示顺序(与后端 ItemDef 的分类常量一致,顺序即图鉴分组顺序) */
export const CODEX_ITEM_CATEGORIES = ['MATERIAL', 'RARE', 'PRODUCT', 'FOOD', 'DRINK', 'SUPPLY', 'BOOSTER', 'REPAIR', 'BOOK']

/** 图鉴筛选页:全部 + 九类物品 + 工具 + 装备 */
export const CODEX_TABS = ['ALL', ...CODEX_ITEM_CATEGORIES, 'TOOL', 'GEAR']

const CATEGORY_ORDER = new Map(CODEX_TABS.map((key, index) => [key, index]))

/**
 * 全量图鉴条目。kind 只有 ITEM/TOOL/GEAR;qty 对工具是「是否制造过」(1/0),
 * 对装备是同蓝本持有件数,对物品是背包数量。
 */
export function codexEntries(content, state) {
  const itemByCode = new Map((content?.items || []).map((def) => [def.code, def]))
  const qtyByItem = {}
  for (const row of state?.items || []) qtyByItem[row.code] = (qtyByItem[row.code] || 0) + (Number(row.qty) || 0)
  const tierByTool = {}
  for (const row of state?.tools || []) tierByTool[row.code] = Number(row.tier) || 0
  const ownedByGear = {}
  for (const row of state?.gear || []) ownedByGear[row.code] = (ownedByGear[row.code] || 0) + 1

  const entries = []
  for (const def of content?.items || []) {
    const qty = qtyByItem[def.code] || 0
    entries.push({
      key: 'ITEM:' + def.code,
      code: def.code,
      kind: 'ITEM',
      category: def.category || 'MATERIAL',
      name: def.name || def.code,
      nameEn: def.nameEn || '',
      qty,
      owned: qty > 0,
      tier: Number(def.tier) || 0,
      price: Number(def.sellPrice) || 0,
    })
  }
  for (const def of content?.tools || []) {
    const tier = tierByTool[def.code] || 0
    entries.push({
      key: 'TOOL:' + def.code,
      code: def.code,
      kind: 'TOOL',
      category: 'TOOL',
      name: def.name || def.code,
      nameEn: def.nameEn || '',
      qty: tier > 0 ? 1 : 0,
      owned: tier > 0,
      tier,
      price: 0,
    })
  }
  // 曾经直接掉落、现在改由图样制作的同名装备，只有旧件仍在背包时才额外列出。
  const replaced = new Set((content?.equipment || []).map((def) => def.blueprintSource).filter(Boolean))
  for (const def of content?.equipment || []) {
    const qty = ownedByGear[def.code] || 0
    const oldReward = def.source === 'DROP' && replaced.has('REWARD:' + def.code)
    if (oldReward && !qty) continue
    entries.push({
      oldReward,
      key: 'GEAR:' + def.code,
      code: def.code,
      kind: 'GEAR',
      category: 'GEAR',
      name: def.name || def.code,
      nameEn: def.nameEn || '',
      qty,
      owned: qty > 0,
      tier: gearTier(def),
      price: 0,
      slot: def.slot || '',
      // 材质是蓝本维度(同格两件互为独立蓝本),主材版/特产版靠它区分
      material: def.material || '',
      materialName: itemByCode.get(def.material)?.name || def.material || '',
    })
  }
  return entries
}

/** 图鉴装备页签的材质筛选项:只列当前条目里出现过的材质,按名称码位排序(与本机 locale 无关) */
export function codexGearMaterials(entries) {
  const names = new Map()
  for (const entry of entries || []) {
    if (entry.kind !== 'GEAR' || !entry.material) continue
    if (!names.has(entry.material)) names.set(entry.material, entry.materialName || entry.material)
  }
  return [...names]
    .map(([code, name]) => ({ code, name }))
    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : a.code < b.code ? -1 : a.code > b.code ? 1 : 0))
}

/** 按页签 + 关键词(编码/中英名称,不分大小写)过滤;material 只筛装备(材质码),'ALL' 表示不筛 */
export function filterCodex(entries, tab = 'ALL', keyword = '', material = '') {
  const needle = String(keyword || '')
    .trim()
    .toLowerCase()
  const materialCode = material === 'ALL' ? '' : material
  return (entries || []).filter((entry) => {
    if (tab !== 'ALL' && entry.category !== tab) return false
    if (materialCode && (entry.kind !== 'GEAR' || entry.material !== materialCode)) return false
    if (!needle) return true
    return [entry.code, entry.name, entry.nameEn].some((value) =>
      String(value || '')
        .toLowerCase()
        .includes(needle),
    )
  })
}

/** 分组顺序固定为 素材→特产→成品→…→工具→装备,空分组不出现 */
export function groupCodex(entries) {
  const order = (entry) => CATEGORY_ORDER.get(entry.category) ?? CODEX_TABS.length
  return [...(entries || [])]
    .sort((a, b) => order(a) - order(b))
    .reduce((groups, entry) => {
      const last = groups.at(-1)
      if (last?.category === entry.category) last.rows.push(entry)
      else groups.push({ category: entry.category, rows: [entry] })
      return groups
    }, [])
}

/** 顶部计数:图鉴看总数与持有数,物品栏只用持有数 */
export function codexCounts(entries) {
  const rows = entries || []
  const count = (kind, owned) => rows.filter((entry) => entry.kind === kind && (!owned || entry.owned)).length
  return {
    items: count('ITEM'),
    tools: count('TOOL'),
    gears: count('GEAR'),
    ownedItems: count('ITEM', true),
    ownedTools: count('TOOL', true),
    ownedGears: count('GEAR', true),
  }
}

/** 卖价参考:每个蓝本已持有实例里的最高卖价(卖价由服务端下发,前端只取最大值) */
export function bestSellByCode(gearRows) {
  const out = {}
  for (const row of gearRows || []) {
    const price = Number(row?.sellPrice) || 0
    if (!row?.code || price <= 0) continue
    out[row.code] = Math.max(out[row.code] || 0, price)
  }
  return out
}

/** 一键估价:穿在身上的、锁着的、还有升品在做的都卖不掉,只累加能卖的那部分 */
export function canSellGear(row) {
  return !!row && !row.wornSlot && !row.locked && !row.pending && Number(row.sellPrice) > 0
}
export function sellableGear(rows) {
  let count = 0
  let coins = 0
  for (const row of rows || []) {
    const price = Number(row?.sellPrice) || 0
    if (!canSellGear(row)) continue
    count += 1
    coins += price
  }
  return { count, coins }
}
