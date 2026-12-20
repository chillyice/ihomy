// 小院慢生活:展示侧纯函数。
// 只做「按服务端状态算显示」,不做任何收益模拟——产出/经验/稀有掉落一律以 /state 为准,
// 客户端重算收益会和服务端引擎漂移(见 docs/踩坑速查.md「放置游戏服务端权威」)。
// 数值口径与后端 HomesteadEngine / HomesteadConst 对齐:整数毫秒 + 基点(10000 = 100%)。
import { statMeta } from './homesteadStats.js'

export const SKILL_GATHER = 'GATHER'
export const SKILL_PROCESS = 'PROCESS'
export const SKILL_COMBAT = 'COMBAT'
export const SKILL_REFINE = 'REFINE'

/** 加工两段式的两档:只吃采集料 = 初步加工,吃到加工/精炼品 = 二次加工 */
export const STAGE_FIRST = 'FIRST'
export const STAGE_SECOND = 'SECOND'

/** 加工/精炼手艺产出过的物品,都算「素材」 */
export function processedItemCodes(skills = [], actions = []) {
  const makers = new Set(skills.filter((def) => def.kind === SKILL_PROCESS || def.kind === SKILL_REFINE).map((def) => def.code))
  const items = new Set()
  for (const action of actions) {
    if (!makers.has(action.skill)) continue
    for (const out of action.yields || []) items.add(out.item)
  }
  return items
}

/** 配方里只要用到一件素材,这一步就是二次加工 */
export function actionStage(action, processedItems = new Set()) {
  return (action.inputs || []).some((need) => processedItems.has(need.item)) ? STAGE_SECOND : STAGE_FIRST
}

/** 服务端常量镜像(与 HomesteadConst 一致,只在显示层用) */
export const SPEED_BASE_BP = 10000
export const LEVEL_STEP_BP = 100

/** 压缩数字(铜板/指数都能到很长的位数) */
export function formatCompact(value, locale = 'zh-CN') {
  const n = Number(value) || 0
  try {
    return new Intl.NumberFormat(locale, { notation: 'compact', maximumFractionDigits: 1 }).format(n)
  } catch {
    return String(Math.floor(n))
  }
}

/** 内容表里每条都有 name / nameEn,按当前语言取,缺英文名时回退中文 */
export function pickName(def, locale) {
  if (!def) return ''
  const en = typeof locale === 'string' && locale.toLowerCase().startsWith('en')
  return (en && def.nameEn) || def.name || ''
}

/** 内容表里的 desc / descEn 同口径 */
export function pickDesc(def, locale) {
  if (!def) return ''
  const en = typeof locale === 'string' && locale.toLowerCase().startsWith('en')
  return (en && def.descEn) || def.desc || ''
}

/** 基点转百分比文案用数值:150 → 1.5,200 → 2 */
export function bpToPercent(bp) {
  return Math.round(Math.max(0, Number(bp) || 0)) / 100
}

/** 概率基点转百分比:320 → 3.2,5 → 0.05 */
export function chancePercent(bp) {
  return bpToPercent(bp)
}

const COMBAT_AFFIX_ALIASES = { HIT: 'ACCURACY', EVADE: 'DODGE_MELEE' }

/** 战斗词缀的文案键:HIT/EVADE 是旧技能常量别名,其余与属性目录同名 */
function combatAffixLabel(kind) {
  const id = COMBAT_AFFIX_ALIASES[kind] || kind
  if (!statMeta(id)) return ''
  // 闪避在词缀里是三通道一起加,单用其中一条会误导,沿用旧的「闪避」
  if (kind === 'EVADE') return 'games.homestead.combatTime.EVADE'
  return 'games.homestead.stat.' + String(id).toLowerCase()
}

/**
 * 词缀/装备效果文案。
 * target=COMBAT 且 kind 是属性目录里的键 = 战斗词缀,只按 1/4 生效(后端 COMBAT_AFFIX_SCALE_BP);
 * 同一 target 下的 SPEED/XP 等生活效果仍按全值,文案走 effect.*。
 */
export function formatGearEffect(effect, t, te, targetLabel) {
  if (!effect) return ''
  if (effect.target === SKILL_COMBAT) {
    const label = combatAffixLabel(effect.kind)
    if (label && te(label)) {
      return t('games.homestead.combatTime.affix', {
        name: t(label),
        value: chancePercent(Math.floor(effect.bp / 4)),
      })
    }
  }
  const key = 'games.homestead.effect.' + effect.kind
  if (!te(key)) return ''
  const text = t(key, { p: chancePercent(effect.bp), h: Number(effect.hours) || 0 })
  if (!effect.target || effect.target === 'ALL' || effect.target === 'ACTION') return text
  return t('games.homestead.effectTargeted', { target: targetLabel(effect.target), text })
}

/** 速度倍率(基点):生活技能等级走效率,速度只吃工具/装备/场地/buff 折叠后的加成(战斗另有等级速度) */
export function speedBp(_level, bonusBp = 0) {
  return SPEED_BASE_BP + Math.max(0, Number(bonusBp) || 0)
}

/** 单次动作耗时(毫秒):ceil(baseMs × 10000 / speedBp),至少 1ms(与后端同口径) */
export function msPerItem(action, _level, bonusBp = 0) {
  if (!action) return 0
  const baseMs = Math.max(1, Number(action.seconds) || 1) * 1000
  return Math.max(1, Math.ceil((baseMs * SPEED_BASE_BP) / speedBp(_level, bonusBp)))
}

/** Inspect server-provided defenses, including an unarmed row only while unarmed. */
export function battleDefenses(battle, equipped = 'UNARMED', stats) {
  // V16.72 起命中上限是服务端常量、stats 里不再下发 hitCapBp,缺省按 9900(后端 HIT_CAP_BP)
  const cap = stats?.hitCapBp ?? 9900
  return Object.entries(battle?.defenses || {})
    .filter(([type]) => type !== 'UNARMED' || equipped === type)
    .map(([type, defense]) => ({
      type,
      ...defense,
      hitBp: stats ? Math.min(cap, defense.hitBp + stats.hitBonusBp) : defense.hitBp,
      equipped: type === equipped,
    }))
}

/**
 * 对手掉落清单。战斗中展示领阵每次胜利的基础数量范围、难度、装备和保底。
 * 对齐服务端 resolveRun 的逐段取整，缺少战斗参数的旧快照沿用品类清单。
 */
export function battleDropRows(action, grade, bonusBp = 0, since = {}) {
  const rows = []
  const battle = action?.battle
  for (const drop of action?.yields || []) {
    if (!drop?.item) continue
    let qty = Math.max(1, Number(drop.qty) || 1)
    if (battle?.minLoot && battle.maxLoot) {
      const rate = (grade?.loot_bp ?? 10000) / 10000
      const min = Math.max(1, Math.floor(battle.minLoot * rate))
      const max = Math.max(min, Math.ceil(battle.maxLoot * rate))
      qty = min === max ? min : min + '–' + max
    }
    rows.push({ item: drop.item, qty, ppm: 1_000_000 })
  }
  for (const rare of action?.rares || []) {
    if (!rare?.item) continue
    const base = Number(rare.chancePpm) > 0 ? Number(rare.chancePpm) : Number(rare.chanceBp) > 0 ? Number(rare.chanceBp) * 100 : 0
    if (base <= 0) continue
    const adjusted = Math.floor((base * (grade?.rare_bp ?? 10000)) / 10000)
    const ppm = Math.min(1_000_000, Math.floor((adjusted * (10000 + bonusBp)) / 10000))
    const row = { item: rare.item, qty: Math.max(1, Number(rare.qty) || 1), ppm }
    if (rare.pity > 0) {
      row.left = Math.max(1, rare.pity - (since?.[rare.item] || 0))
      if (row.left === 1) row.ppm = 1_000_000
    }
    rows.push(row)
  }
  return rows
}

/**
 * 一件工具按阶数给出的加成(效果 × 当前阶 × 强化倍率):只用于展示其它动作的预估耗时/经验,
 * 真正的记账仍在服务端 HomesteadBonus,这里不参与任何收益计算。
 * multiplierBp 是强化倍率(10000 = +0,与 enhance.levels[n-1].bonusBp 同源),服务端逐条先乘阶再乘倍率。
 */
export function toolContribution(tool, tier, multiplierBp = 10000) {
  const out = { speed: 0, xp: 0, yield: 0, rare: 0, essence: 0, efficiency: 0, save: 0 }
  const level = Math.max(0, Number(tier) || 0)
  if (!tool || level <= 0) return out
  const multiplier = Math.max(10000, Number(multiplierBp) || 10000)
  for (const effect of tool.effects || []) {
    const key = String(effect?.kind || '').toLowerCase()
    if (!(key in out)) continue
    // 与后端 HomesteadBonus 同口径:从 min_tier 起按阶累加(如「5 阶起多收」不算前 4 阶),再乘强化倍率取整
    const minTier = Math.max(1, Number(effect.minTier ?? effect.min_tier) || 1)
    const bp = Math.max(0, Number(effect.bp) || 0) * Math.max(0, level - minTier + 1)
    out[key] += Math.floor((bp * multiplier) / 10000)
  }
  return out
}

/**
 * 某一动作吃到的加成:/state 的 bonus 是「当前动作」折叠好的总量,含它那件工具;
 * 换成别的工作时把当前工具那一份换掉(装备/场地/buff 视作共用)。纯展示,不做入账。
 */
export function actionBonus(stateBonus, currentTool, currentTier, tool, tier, currentMultiplierBp = 10000, multiplierBp = 10000) {
  const base = stateBonus || {}
  const mine = toolContribution(currentTool, currentTier, currentMultiplierBp)
  const own = toolContribution(tool, tier, multiplierBp)
  const fold = (key) => Math.max(0, (Number(base[key]) || 0) - mine[foldKey(key)] + own[foldKey(key)])
  return {
    speedBp: fold('speedBp'),
    xpBp: fold('xpBp'),
    yieldBp: fold('yieldBp'),
    rareBp: fold('rareBp'),
    essenceBp: fold('essenceBp'),
    efficiencyBp: fold('efficiencyBp'),
    saveBp: fold('saveBp'),
  }
}

/** bonus 视图的键(speedBp)与工具贡献的键(speed)对应关系 */
function foldKey(key) {
  return String(key || '').replace(/Bp$/, '')
}

/** 与 HomesteadBonus.saleQuote 一致。余数只加在整笔金额上，不能乘以件数。 */
export function sellAmount(price, sellBonusBp, carryBp = 0) {
  const base = Math.max(0, Number(price) || 0)
  const scaled = base * Math.max(0, Number(sellBonusBp) || 0) + (Number(carryBp) || 0)
  const extra = Math.floor(scaled / SPEED_BASE_BP)
  return { coins: base + extra, extra, carryBp: scaled % SPEED_BASE_BP }
}

export function sellCoinsWithBonus(price, sellBonusBp, carryBp) {
  return sellAmount(price, sellBonusBp, carryBp).coins
}

/** 从这项工作的实际产量区间取一个整件示例，整份必得，余数按概率再加一。 */
export function harvestExample(output, yieldBp) {
  const min = Number(output?.qty)
  if (!(yieldBp > 0 && min > 0)) return null
  const qty = Math.max(min, Math.min(8, Number(output.qtyMax) || min))
  const scaled = qty * yieldBp
  return { qty, percent: yieldBp / 100, guaranteed: Math.floor(scaled / 10000), chance: (scaled % 10000) / 100 }
}

// Map the server snapshot onto the browser's monotonic clock. The request bounds
// also handle sleep, clock changes and the first response on a new device.
export function snapshotAnchor(previous, serverNow, sent, received) {
  const predicted = previous && serverNow > 0 && previous.serverNow > 0 ? previous.at + serverNow - previous.serverNow : NaN
  if (predicted >= sent && predicted <= received) return predicted
  return sent + (received - sent) / 2
}

/**
 * 进度环:锚在服务端给的 progressMs 上按本地流逝插值。
 * elapsedMs 是从拿到 /state 到此刻的时长;返回比例、距下次产出的剩余毫秒与「已经够几次」。
 * 进度条、倒计时和到点对账共享这一个相位。
 */
export function progressOf(state, elapsedMs) {
  const perItem = Number(state?.msPerItem) || 0
  const progress = Math.max(0, Number(state?.player?.progressMs) || 0)
  if (!state?.player?.actionCode || perItem <= 0) {
    return { ratio: 0, remainingMs: 0, due: 0 }
  }
  const raw = progress + Math.max(0, Number(elapsedMs) || 0)
  const due = Math.floor(raw / perItem)
  const rest = raw - due * perItem
  return { ratio: Math.min(1, rest / perItem), remainingMs: perItem - rest, due }
}

/**
 * 服务类工作(换物/换钱/强化/分解/兑换/副本)的进度:锚在 /state 的 serviceJob 上按本地流逝插值。
 * job = {qty, perMs, done, remainingMs, unitElapsedMs};进度条按「当前这一件」走(ratio 0→1),
 * batchRatio 才是整批的完成度;unitRemainingMs 是这一件还剩多久。
 */
export function serviceJobProgress(job, elapsedMs = 0) {
  if (!job) {
    return { qty: 0, perMs: 0, done: 0, remainingMs: 0, unitRemainingMs: 0, ratio: 0, batchRatio: 0, pieceRatio: 0 }
  }
  const qty = Math.max(1, Number(job.qty) || 1)
  const perMs = Math.max(1, Number(job.perMs) || 1)
  const add = Math.max(0, Number(elapsedMs) || 0)
  const confirmed = Math.max(0, Number(job.done) || 0)
  const partial = Math.max(0, Number(job.unitElapsedMs) || 0)
  // 预计工期已包含未来的效率加成。不能用缩短的工期反推已做件数，否则刚开工便会显示完成了好几件。
  const remainingMs = Math.max(0, (job.remainingMs ?? (qty - confirmed) * perMs - partial) - add)
  const finished = confirmed >= qty || remainingMs === 0
  const done = finished ? qty : Math.min(qty - 1, confirmed + Math.floor((partial + add) / perMs))
  const unitElapsed = finished ? perMs : (partial + add) % perMs
  const unitRatio = finished ? 1 : unitElapsed / perMs
  return {
    qty,
    perMs,
    done,
    remainingMs,
    unitRemainingMs: finished ? 0 : perMs - unitElapsed,
    ratio: unitRatio,
    batchRatio: finished ? 1 : (done + unitRatio) / qty,
    pieceRatio: unitRatio,
  }
}

/**
 * 一次服务要花多久(毫秒):九阶表按阶取单件再乘件数;REDEEM/EXCHANGE 是固定毫秒。
 * times 来自 /state 的 serviceTimes,单件毫秒在服务端开工时算一次,这里只做开工前的预估。
 */
export function serviceEta(times, kind, tier = 1, qty = 1) {
  const row = times?.[kind]
  let perMs
  if (Array.isArray(row)) {
    if (!row.length) return 0
    const index = Math.min(row.length, Math.max(1, Number(tier) || 1)) - 1
    perMs = Number(row[index]) || 0
  } else {
    perMs = Number(row) || 0
  }
  return Math.max(0, Math.round(perMs * Math.max(1, Number(qty) || 1)))
}

/** Use the same old-stock-first bill as the workshop, including shared replacement stacks. */
export function ingredientBill(inputs, inventory, units = 1) {
  const bill = new Map()
  for (const need of inputs || []) {
    let remaining = need.qty * units
    if (need.legacyItem && need.legacyQty > 0) {
      const available = Math.max(0, (inventory?.[need.legacyItem] || 0) - (bill.get(need.legacyItem) || 0))
      const old = Math.min(available, need.legacyQty * units)
      if (old) bill.set(need.legacyItem, (bill.get(need.legacyItem) || 0) + old)
      remaining -= old * (need.qty / need.legacyQty)
    }
    if (remaining > 0) bill.set(need.item, (bill.get(need.item) || 0) + remaining)
  }
  return Array.from(bill, ([item, qty]) => ({ item, qty }))
}

export function ingredientRuns(inputs, inventory) {
  if (!inputs?.length) return 0
  let high = Math.min(
    ...inputs.map((need) => {
      const old = need.legacyQty ? (inventory?.[need.legacyItem] || 0) * (need.qty / need.legacyQty) : 0
      return Math.floor(((inventory?.[need.item] || 0) + old) / need.qty)
    }),
  )
  let low = 0
  while (low < high) {
    const runs = Math.ceil((low + high) / 2)
    if (ingredientBill(inputs, inventory, runs).every((need) => (inventory?.[need.item] || 0) >= need.qty)) low = runs
    else high = runs - 1
  }
  return low
}

/** 材料够不够看(action.inputs 全部满足) */
export function hasMaterials(action, inventory) {
  if (!action?.inputs?.length) return true
  return ingredientBill(action.inputs, inventory).every((need) => (inventory?.[need.item] || 0) >= need.qty)
}

/**
 * 动作状态:LOCKED 等级不够 / BUILDING 场地没升到 / MATERIALS 材料不足 / READY 可开工。
 * 与后端校验同一顺序(先等级、再场地、再材料),前端只用来禁用按钮与提示。
 */
export function actionState(action, skillLevel, inventory, buildingLevel = 0) {
  if (!action) return 'LOCKED'
  if ((Number(skillLevel) || 0) < (Number(action.level) || 1)) return 'LOCKED'
  if (action.requireBuilding && (Number(buildingLevel) || 0) < (Number(action.requireBuildingLevel) || 1)) {
    return 'BUILDING'
  }
  if (!hasMaterials(action, inventory)) return 'MATERIALS'
  return 'READY'
}

/**
 * 花费缺口:铜板与材料各差多少。工具/装备/场地三处共用(都带 {coins, materials})。
 * 返回 ok 表示当场就能付得起。
 */
export function costGap(step, coins, inventory) {
  if (!step) return { ok: false, maxed: true, missingCoins: 0, missingItems: [] }
  const missingCoins = Math.max(0, (Number(step.coins) || 0) - (Number(coins) || 0))
  const missingItems = ingredientBill(step.materials, inventory).filter((need) => (inventory?.[need.item] || 0) < need.qty)
  return { ok: missingCoins === 0 && missingItems.length === 0, maxed: false, missingCoins, missingItems }
}

/** 技能经验条比例(满级视为 1) */
export function xpRatio(skill) {
  const need = Number(skill?.xpToNext) || 0
  if (need <= 0) return 1
  return Math.min(1, Math.max(0, (Number(skill?.xp) || 0) / need))
}

/** 离线时长文案(秒级足够,按分钟/小时取整) */
export function elapsedText(elapsedMs) {
  const minutes = Math.floor((Number(elapsedMs) || 0) / 60000)
  if (minutes < 60) return { unit: 'minute', value: Math.max(1, minutes) }
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return { unit: rest > 0 ? 'hourMinute' : 'hour', value: hours, rest }
}

/** 料理 buff 剩余毫秒:以服务端 remainingMs 为锚,本地只补流逝 */
export function buffRemainingMs(buff, elapsedMs) {
  return Math.max(0, (Number(buff?.remainingMs) || 0) - Math.max(0, Number(elapsedMs) || 0))
}

/** 倒计时文案拆成「分:秒」两段(最后一分钟按秒走) */
export function countdownParts(ms) {
  const total = Math.max(0, Math.floor((Number(ms) || 0) / 1000))
  return { minutes: Math.floor(total / 60), seconds: total % 60 }
}

// 两段工期都锚定服务端截止时刻。按秒向上取整，避免最后一分钟不动或提前显示竣工。
function buildingTime(ms) {
  const seconds = Math.max(0, Math.ceil(ms / 1000))
  const clock = [Math.floor(seconds / 3600) % 24, Math.floor(seconds / 60) % 60, seconds % 60]
    .map((n) => String(n).padStart(2, '0'))
    .join(':')
  return { days: Math.floor(seconds / 86400), clock }
}

export function buildingProject(row, serverNow) {
  const finish = Number(row?.finishAt)
  if (!(finish > 0)) return null
  if (serverNow >= finish) return { phase: 'confirming' }
  const planning = row.constructionAt > serverNow
  return {
    phase: planning ? 'planning' : 'constructing',
    remaining: buildingTime(finish - serverNow),
    planning: planning ? buildingTime(row.constructionAt - serverNow) : null,
  }
}

/** 探险事件判定:每级技能折 3 分(与后端 HomesteadConst.EXPEDITION_LEVEL_WEIGHT 同口径) */
export const EXPEDITION_LEVEL_WEIGHT = 3

/** 探险事件的预计评分(还不含服务端那 ±10% 的确定性抖动),界面先亮个底 */
export function expeditionScore(level, power) {
  const lv = Math.max(0, Number(level) || 0)
  const pw = Math.max(0, Number(power) || 0)
  return lv * EXPEDITION_LEVEL_WEIGHT + pw
}

/** 穿戴格 → 蓝本家族:RING_A / RING_B 都归 RING,其余同名(戒指两格通用) */
export function slotFamily(slot) {
  if (!slot) return ''
  const code = String(slot)
  if (['OFF_HAND', 'MAIN_HAND'].includes(code)) return 'WEAPON'
  return code.startsWith('RING') ? 'RING' : code
}

/** 这件蓝本放得进这个格吗(按家族比,不看具体是左戒还是右戒) */
export function fitsSlot(slot, family) {
  return !!slot && !!family && slotFamily(slot) === family
}

/** 任务进度比例(0–1):目标为 0 视为还没开始,超额完成按 1 封顶 */
export function questRatio(progress, target) {
  const need = Number(target) || 0
  if (need <= 0) return 0
  return Math.min(1, Math.max(0, (Number(progress) || 0) / need))
}

/** 任务还差多少:超额完成返回 0(交付任务的材料随时可卖,进度会随库存回退) */
export function questRemaining(progress, target) {
  return Math.max(0, (Number(target) || 0) - (Number(progress) || 0))
}
