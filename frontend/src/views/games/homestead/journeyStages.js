import { feeOf } from './battleGuide'
import { directSale } from './directSale'

// 以单次最低产出预填有限轮数。共同采集取几种材料所需轮数的最大值。
function gather(actions, inventory, needs, combined) {
  const missing = needs.filter((n) => (inventory[n.item] || 0) < n.qty)
  if (!missing.length) return null
  const first = missing[0]
  const job =
    (missing.length > 1 && actions.find((a) => a.code === combined)) ||
    actions.find((a) => a.yields?.length === 1 && a.yields[0].item === first.item && a.level === 1)
  if (!job) return null
  const runs = Math.max(
    ...missing.map((n) => Math.ceil((n.qty - (inventory[n.item] || 0)) / (job.yields.find((y) => y.item === n.item)?.qty || 1))),
  )
  return { action: true, skill: job.skill, code: job.code, runs, need: first, have: inventory[first.item] || 0 }
}

// 只卖首斧和木料场都不用的桑枝。按整单溢价算足额所需的最小数量。
function funding(state, cost) {
  const { inventory, bagGroups = [], coins, marketOrders, content } = state
  const gap = cost - coins
  if (!(gap > 0)) return null
  const code = 'MULBERRY_BRANCH'
  const base = content.items?.find((row) => row.code === code)?.sellPrice
  if (!base) return { name: 'trade', pane: 'TRADE', gap }
  const need = Math.ceil(gap / base)
  const item = bagGroups.flatMap((group) => group.rows).find((row) => row.code === code)
  if (item) {
    for (let qty = 1; qty <= Math.min(item.qty, need); qty++) {
      const offer = directSale(item, marketOrders, qty)
      if (offer?.coins >= gap) return { name: 'trade', pane: 'TRADE', sale: { code, qty }, gap }
    }
  }
  const supply = gather(content.actions, inventory, [{ item: code, qty: need }])
  return supply ? { ...supply, name: 'raise', gap } : { name: 'trade', pane: 'TRADE', gap }
}

// 用实际的巡山图样接到生活装备。玩家已有战斗装备时，不再要求回头做入门腕箍。
function trailCraft(state) {
  const { content, gearInstRows = [], inventory, trailWood, power, craftRows = [] } = state
  const cuff = trailWood && content.equipment?.find((row) => row.code === 'TRAIL_WOOD_A')
  if (!cuff || power > 0) return null
  const gear = gearInstRows.find((row) => row.code === cuff.code)
  if (gear) return gear.wornSlot ? null : { name: 'wearCuff', pane: 'GEAR', slot: cuff.slot }
  const job = { name: 'cuff', craft: cuff.craftSkill, tool: cuff.code }
  const pending = craftRows.find((row) => row.code === cuff.code)?.pending
  if (pending) return { ...job, pending, name: 'cuffWaiting' }
  const materials = cuff.craft.materials
  const missing = materials.filter((row) => (inventory[row.item] || 0) < row.qty)
  if (missing.length) {
    const source = gather(content.actions, inventory, missing.slice(0, 1))
    return source ? { ...source, name: 'cuffSupply' } : job
  }
  return funding(state, cuff.craft.coins) || job
}

// 整轮第一波就可能碰到最难的普通怪。先按战力和已胜记录选免费单挑，挑战入口仍可自由使用。
function practice(state, map) {
  if (!map || !state.content.monsters) return null
  const won = new Set((state.campaign.reports || []).filter((r) => r.won).map((r) => r.target))
  const foes = state.content.monsters
    .filter((row) => map.monsters.includes(row.code) && row.battle)
    .sort((a, b) => a.battle.power - b.battle.power)
  const highest = foes.findLastIndex((row) => won.has(row.code) || row.battle.power <= state.power)
  const target = foes[Math.max(state.victories ? 1 : 0, highest + 1)]
  if (!target) return null
  return { name: 'practice', pane: 'DUNGEON', target: target.code, enemy: target.battle, power: state.power }
}

export function journeyStages(state) {
  const { content, inventory, toolRows, buildingRows, victories, ferryStarted, trailDelivered, campaign, carryBags = [] } = state
  const route = (name, pane, done = false) => ({ name, pane, done: Boolean(done) })
  const wood = (list = []) => gather(content.actions, inventory, list, 'G2_WOOD_T1_ALL')
  const axe = toolRows.find((row) => row.code === 'T_WOOD')
  const recipe = content.tools.find((row) => row.code === axe?.code)?.steps[0]
  const yard = buildingRows.find((row) => row.code === 'LUMBER_YARD')
  const siteDone = yard?.level > 0 || Boolean(yard?.phaseText)
  const axeDone = axe?.tier > 0
  const craft = { name: 'craft', craft: axe?.craftSkill || 'CRAFT', tool: axe?.code, done: axeDone }
  if (!axeDone) {
    if (axe?.pending) craft.next = { ...route('waiting', craft.craft), pending: axe.pending }
    else craft.next = wood(recipe?.materials) || funding(state, recipe?.coins)
    if (craft.next?.action && !craft.next.name) craft.next.name = 'wood'
  }
  const equip = { ...route('equip', 'GEAR', siteDone || axe?.wornSlot === 'WEAPON'), hand: true }
  const site = { ...route('yard', 'YARD', siteDone), site: yard?.code }
  if (!siteDone) {
    const cost = content.buildings?.find((b) => b.code === yard?.code)?.steps[0]?.coins
    site.next = wood(yard?.materials) || (!yard?.ok && !yard?.alternate?.ok && funding(state, cost))
    if (site.next?.action && !site.next.name) site.next.name = 'timber'
  }
  const win = victories > 0 || campaign.bossKills > 0
  const food = content.actions.find((row) => row.code === 'P2_FOOD_T1_FINISH_1')
  const prep = content.actions.find((row) => row.code === 'P2_FOOD_T1_PREP')
  const box = carryBags.find((b) => b.bag === 'FOOD')
  function meal() {
    const ready = food && (inventory[food.yields[0].item] > 0 || box?.slots.some((slot) => slot.qty > 0))
    if (!food || !prep || ready) return route('meal', 'COOKING', true)
    const flour = food.inputs.find((row) => row.item === prep.yields[0].item)
    const batches = Math.ceil((flour.qty - (inventory[flour.item] || 0)) / prep.yields[0].qty)
    const other = food.inputs.filter((row) => row !== flour)
    const needs = batches > 0 ? [...prep.inputs.map((n) => ({ ...n, qty: n.qty * batches })), ...other] : other
    const job = batches > 0 ? prep : food
    return {
      name: 'meal',
      action: true,
      skill: job.skill,
      code: job.code,
      runs: Math.max(batches, 1),
      ...gather(content.actions, inventory, needs, 'G2_FARM_T1_ALL'),
    }
  }
  const firstMap = content.dungeons?.[0]
  const boss = { ...route('boss', 'DUNGEON', campaign.bossKills > 0), target: firstMap?.boss, fee: feeOf(firstMap) }
  if (!boss.done) boss.next = trailCraft(state) || practice(state, firstMap)
  if (!boss.done && !boss.next && boss.fee > state.coins) {
    const prep = funding(state, boss.fee)
    if (prep) boss.next = { ...prep, name: prep.sale ? 'ticket' : prep.action ? 'ticketWood' : 'trade', fee: boss.fee }
  }
  const highest = buildingRows.filter((row) => row.group === 'YARD').sort((a, b) => b.level - a.level)[0]
  const best = toolRows.slice().sort((a, b) => b.tier - a.tier)[0]
  const work = route(
    'artisan',
    'GEAR',
    toolRows.some((row) => row.maxed),
  )
  if (best) Object.assign(work, { craft: best.craftSkill, tool: best.code, subject: best.name, rank: best.tier })
  const book = state.combatSkills?.schools?.flatMap((row) => row.skills || []).find((row) => row.code === 'COMMON_STRIKE')
  const skillStep = win && book && (book.bookQty || book.learned) && !boss.done && !state.combatSkills.order?.length
  const actions = [
    [craft, equip, site],
    [route('fight', 'DUNGEON', win), ...(skillStep ? [route('learn', 'SKILLS')] : []), { ...meal(), optional: true }],
    [route('river', 'RIVER', ferryStarted), route('trail', 'TRAIL', trailDelivered)],
    [
      boss,
      ...(!boss.done && boss.next?.enemy
        ? [
            { ...route('outfit', 'GEAR'), optional: true },
            { name: 'sew', craft: 'SEWING', tool: 'STRAW_HAT', optional: true },
          ]
        : []),
      { ...route('master', 'YARD', highest?.maxed), site: highest?.code, subject: highest?.name, rank: highest?.level },
      work,
    ],
  ]
  return actions.map((goals, index) => ({ index, goals, done: goals.every((goal) => goal.done || goal.optional) }))
}
