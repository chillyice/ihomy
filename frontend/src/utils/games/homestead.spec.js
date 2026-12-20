import { describe, expect, it } from 'vitest'
import { createI18n } from 'vue-i18n'
import zh from '../../i18n/zh-CN'
import en from '../../i18n/en'
import { guideTarget, itemRoutes } from './homesteadItems'
import {
  actionBonus,
  actionStage,
  actionState,
  battleDefenses,
  battleDropRows,
  bpToPercent,
  buffRemainingMs,
  chancePercent,
  costGap,
  ingredientBill,
  ingredientRuns,
  countdownParts,
  buildingProject,
  elapsedText,
  expeditionScore,
  fitsSlot,
  formatCompact,
  formatGearEffect,
  hasMaterials,
  msPerItem,
  pickName,
  processedItemCodes,
  progressOf,
  serviceEta,
  serviceJobProgress,
  snapshotAnchor,
  questRatio,
  questRemaining,
  sellCoinsWithBonus,
  slotFamily,
  speedBp,
  STAGE_FIRST,
  STAGE_SECOND,
  toolContribution,
  xpRatio,
} from './homestead'

// 动作样例与 content/homestead/actions.json 同形(只取算耗时用得到的字段)
const pickTwig = { code: 'PICK_TWIG', skill: 'WOOD', level: 1, seconds: 3, inputs: [], yields: [{ item: 'PINE_TWIG', qty: 1 }] }
const cookRice = {
  code: 'COOK_RICE',
  skill: 'COOKING',
  level: 1,
  seconds: 6,
  inputs: [{ item: 'PINE_TWIG', qty: 2 }],
  yields: [{ item: 'RICE_MEAL', qty: 1 }],
}
const fellCamphor = { code: 'FELL_CAMPHOR', skill: 'WOOD', level: 35, seconds: 12, inputs: [], yields: [] }
// 70 级工坊动作:要木作坊 Lv.5 才开
const planeBoard = {
  code: 'PLANE_BOARD',
  skill: 'WOOD',
  level: 70,
  seconds: 10,
  inputs: [{ item: 'DRY_WOOD', qty: 2 }],
  yields: [{ item: 'PLANK', qty: 1 }],
  requireBuilding: 'WORKSHOP_WOOD',
  requireBuildingLevel: 5,
}

describe('homestead display helpers', () => {
  it('speed only counts folded bonus (skill level goes to efficiency)', () => {
    expect(speedBp(1, 0)).toBe(10000)
    expect(speedBp(2, 0)).toBe(10000)
    expect(speedBp(1, 4000)).toBe(14000)
    expect(speedBp(50, 4000)).toBe(14000)
    // 99 级也只吃 3000bp(工具/装备/场地折叠),等级不加速度
    expect(speedBp(99, 3000)).toBe(13000)
  })

  it('msPerItem matches backend integer rounding', () => {
    // 与 HomesteadEngineTest 里的期望值一一对应
    expect(msPerItem(pickTwig, 1, 0)).toBe(3000)
    expect(msPerItem(pickTwig, 2, 0)).toBe(3000)
    expect(msPerItem(pickTwig, 1, 4000)).toBe(2143)
    // 加成封顶 30000bp(服务端同口径):3000 × 10000 / 40000 = 750ms
    expect(msPerItem(pickTwig, 1, 30000)).toBe(750)
  })

  it('shows signed resistances and the equipped matchup from the server', () => {
    const defenses = { BOW: { hitBp: 8700, dodgeBp: 600, resistBp: -3000 }, UNARMED: { hitBp: 6300 } }
    expect(battleDefenses({ defenses }, 'BOW')).toEqual([{ type: 'BOW', ...defenses.BOW, equipped: true }])
    expect(battleDefenses({ defenses }).at(-1)).toEqual({ type: 'UNARMED', hitBp: 6300, equipped: true })
    expect(battleDefenses({ defenses }, 'BOW', { hitBonusBp: 400, hitCapBp: 9900 })[0].hitBp).toBe(9100)
    expect(battleDefenses({ defenses }, 'BOW', { hitBonusBp: 1500, hitCapBp: 9900 })[0].hitBp).toBe(9900)
    // 服务端不再下发 hitCapBp 时按 9900 兜底,不能算出 NaN
    expect(battleDefenses({ defenses }, 'BOW', { hitBonusBp: 1500 })[0].hitBp).toBe(9900)
    expect(battleDefenses(null)).toEqual([])
  })

  it('lists battle drops with guaranteed yields and rolled rares', () => {
    const rows = battleDropRows({
      yields: [{ item: 'FUR', qty: 2 }],
      rares: [
        { item: 'TOOTH', qty: 1, chancePpm: 2500 },
        { item: 'JADE', qty: 1 },
        { item: 'SHARD', qty: 3, chanceBp: 120 },
      ],
    })
    expect(rows).toEqual([
      { item: 'FUR', qty: 2, ppm: 1_000_000 },
      { item: 'TOOTH', qty: 1, ppm: 2500 },
      { item: 'SHARD', qty: 3, ppm: 12000 },
    ])
    expect(battleDropRows(null)).toEqual([])
  })

  it('uses the lead enemy quantity, difficulty, equipment and existing pity for battle forecasts', () => {
    const foe = {
      battle: { minLoot: 1, maxLoot: 2 },
      yields: [{ item: 'FUR', qty: 1 }],
      rares: [{ item: 'FANG', chancePpm: 1667, qty: 1, pity: 1200 }],
    }
    const grade = { loot_bp: 14000, rare_bp: 14000 }
    expect(battleDropRows(foe)[0].qty).toBe('1–2')
    expect(battleDropRows(foe, grade, 465, { FANG: 75 })).toEqual([
      { item: 'FUR', qty: '1–3', ppm: 1000000 },
      { item: 'FANG', qty: 1, ppm: 2441, left: 1125 },
    ])
    expect(battleDropRows(foe, grade, 0, { FANG: 1199 })[1]).toMatchObject({ ppm: 1000000, left: 1 })
    expect(battleDropRows(foe, grade, 0, { FANG: 1201 })[1].left).toBe(1)
  })

  it('tool contribution scales with tier and ignores unknown kinds', () => {
    const tool = {
      effects: [
        { kind: 'SPEED', bp: 300 },
        { kind: 'RARE', bp: 100 },
        { kind: 'SAVE', bp: 50 },
        { kind: 'MYSTERY', bp: 900 },
      ],
    }
    expect(toolContribution(tool, 0)).toEqual({ speed: 0, xp: 0, yield: 0, rare: 0, essence: 0, efficiency: 0, save: 0 })
    expect(toolContribution(tool, 3)).toEqual({ speed: 900, xp: 0, yield: 0, rare: 300, essence: 0, efficiency: 0, save: 150 })
    expect(toolContribution(null, 5).speed).toBe(0)
    // 效果从 min_tier 起才生效,按阶累加(与后端 HomesteadBonus 同口径)
    const gated = {
      effects: [
        { kind: 'YIELD', bp: 50, minTier: 5 },
        { kind: 'RARE', bp: 50, minTier: 7 },
      ],
    }
    expect(toolContribution(gated, 4)).toEqual({ speed: 0, xp: 0, yield: 0, rare: 0, essence: 0, efficiency: 0, save: 0 })
    expect(toolContribution(gated, 5).yield).toBe(50)
    expect(toolContribution(gated, 9).rare).toBe(150)
  })

  it('精华概率保留全身加成，切换工具不会变为 NaN', () => {
    const tool = { effects: [{ kind: 'ESSENCE', bp: 150 }] }
    expect(actionBonus({ essenceBp: 500 }, null, 0, null, 0).essenceBp).toBe(500)
    expect(actionBonus({ essenceBp: 500 }, tool, 2, null, 0).essenceBp).toBe(200)
    expect(actionBonus({ essenceBp: 500 }, null, 0, tool, 1).essenceBp).toBe(650)
  })

  it('action bonus swaps only the tool share of the folded total', () => {
    // 服务端给的 1000bp 里,当前动作那件工具贡献 400;换成本动作工具贡献 900 的另一个工作
    const stateBonus = { speedBp: 1000, xpBp: 500, yieldBp: 0, rareBp: 0, efficiencyBp: 0 }
    const currentTool = {
      effects: [
        { kind: 'SPEED', bp: 200 },
        { kind: 'XP', bp: 250 },
      ],
    }
    const otherTool = {
      effects: [
        { kind: 'SPEED', bp: 300 },
        { kind: 'XP', bp: 100 },
      ],
    }
    const same = actionBonus(stateBonus, currentTool, 2, currentTool, 2)
    expect(same.speedBp).toBe(1000)
    expect(same.xpBp).toBe(500)
    const other = actionBonus(stateBonus, currentTool, 2, otherTool, 3)
    expect(other.speedBp).toBe(1000 - 400 + 900)
    expect(other.xpBp).toBe(500 - 500 + 300)
    // 没有工具时扣掉当前工具那一份,但不为负
    expect(actionBonus({ speedBp: 100 }, currentTool, 2, null, 0).speedBp).toBe(0)
  })

  it('sell bonus floors like the backend', () => {
    expect(sellCoinsWithBonus(1000, 800)).toBe(1080)
    expect(sellCoinsWithBonus(7, 800)).toBe(7)
    expect(sellCoinsWithBonus(0, 800)).toBe(0)
    expect(sellCoinsWithBonus(1000, 0)).toBe(1000)
    expect(bpToPercent(150)).toBe(1.5)
    expect(bpToPercent(200)).toBe(2)
    expect(bpToPercent(220)).toBe(2.2)
    expect(bpToPercent(465)).toBe(4.65)
    expect(bpToPercent(1)).toBe(0.01)
    // 概率按两位小数:3.2% / 0.05%
    expect(chancePercent(320)).toBe(3.2)
    expect(chancePercent(5)).toBe(0.05)
    expect(chancePercent(5000)).toBe(50)
  })

  it('progress interpolates from server anchor', () => {
    const state = { player: { actionCode: 'PICK_TWIG', progressMs: 1000 }, msPerItem: 3000 }
    expect(progressOf(state, 0)).toEqual({ ratio: 1000 / 3000, remainingMs: 2000, due: 0 })
    // 刚好够一次 → 新一圈从头开始
    expect(progressOf(state, 2000)).toEqual({ ratio: 0, remainingMs: 3000, due: 1 })
    expect(progressOf(state, 3500)).toEqual({ ratio: 0.5, remainingMs: 1500, due: 1 })
    expect(progressOf(state, 5000).due).toBe(2)
  })

  it.each([
    ['zh-CN', '战斗·速度 +8%', '战斗·经验 +8%', '采集·速度 +8%', '仅战斗 · 生命窃取 +0.06%'],
    ['en', 'Combat · Speed +8%', 'Combat · XP +8%', 'Gathering · Speed +8%', 'Combat only · Life steal +0.06%'],
  ])('renders combat and work effects with their own scaling in %s', (locale, speed, xp, gather, drain) => {
    const { t, te } = createI18n({ legacy: false, locale, messages: { 'zh-CN': zh, en } }).global
    const format = (kind, target, bp) => formatGearEffect({ kind, target, bp }, t, te, (code) => t('games.homestead.effectTarget.' + code))
    expect(format('SPEED', 'COMBAT', 800)).toBe(speed)
    expect(format('XP', 'COMBAT', 800)).toBe(xp)
    expect(format('SPEED', 'GATHER', 800)).toBe(gather)
    expect(format('LIFESTEAL', 'COMBAT', 27)).toBe(drain)
  })

  it('idle player has no progress ring', () => {
    expect(progressOf({ player: { actionCode: null, progressMs: 0 }, msPerItem: 0 }, 9999)).toEqual({
      ratio: 0,
      remainingMs: 0,
      due: 0,
    })
  })

  it('service job progress walks one piece at a time instead of the whole batch', () => {
    const job = { qty: 10, perMs: 6000, done: 2, remainingMs: 48000, unitElapsedMs: 0 }
    expect(serviceJobProgress(job, 0)).toEqual({
      qty: 10,
      perMs: 6000,
      done: 2,
      remainingMs: 48000,
      unitRemainingMs: 6000,
      ratio: 0,
      batchRatio: 0.2,
      pieceRatio: 0,
    })
    // 再走 9 秒 → 3 件做完,第 4 件走了一半:条子按件走,整批比例只作附读数
    expect(serviceJobProgress(job, 9000)).toEqual({
      qty: 10,
      perMs: 6000,
      done: 3,
      remainingMs: 39000,
      unitRemainingMs: 3000,
      ratio: 0.5,
      batchRatio: 0.35,
      pieceRatio: 0.5,
    })
    // 服务端给的 unitElapsedMs 是这一件的锚点,本地只补流逝
    expect(serviceJobProgress({ qty: 4, perMs: 6000, done: 1, remainingMs: 18000, unitElapsedMs: 4500 }, 0).ratio).toBe(0.75)
    // 本地插值超过完成时刻:件数与剩余都封顶,等 /state 收尾
    expect(serviceJobProgress(job, 99000).done).toBe(10)
    expect(serviceJobProgress(job, 99000).remainingMs).toBe(0)
    expect(serviceJobProgress(job, 99000).ratio).toBe(1)
    expect(serviceJobProgress(job, 99000).unitRemainingMs).toBe(0)
    expect(serviceJobProgress(null).ratio).toBe(0)
  })

  it('工期已计入效率额外件数时，开工、重进和跨日不会提前增加完工件数', () => {
    const hour = 3600000
    const job = { qty: 100, perMs: hour, done: 0, remainingMs: 66 * hour, unitElapsedMs: 0 }
    expect(serviceJobProgress(job)).toMatchObject({ done: 0, batchRatio: 0 })
    const resumed = { ...job, done: 30, remainingMs: 45.5 * hour, unitElapsedMs: hour / 2 }
    expect(serviceJobProgress(resumed)).toMatchObject({ done: 30, ratio: 0.5, batchRatio: 0.305 })
    expect(serviceJobProgress(resumed, hour / 2)).toMatchObject({ done: 31, remainingMs: 45 * hour, ratio: 0 })
    expect(serviceJobProgress(resumed, 45.5 * hour)).toMatchObject({ done: 100, remainingMs: 0, ratio: 1, batchRatio: 1 })
    expect(serviceJobProgress({ qty: 3, perMs: hour, done: 1, unitElapsedMs: hour / 2 }).remainingMs).toBe(1.5 * hour)
  })

  it('service eta reads the nine-row table by tier and multiplies by quantity', () => {
    const times = { CONVERT: [5000, 6000, 8000], REDEEM: 10000, EXCHANGE: 30000 }
    expect(serviceEta(times, 'CONVERT', 1, 1)).toBe(5000)
    expect(serviceEta(times, 'CONVERT', 2, 3)).toBe(18000)
    // 阶位越界钳到表尾,件数至少按 1 件算
    expect(serviceEta(times, 'CONVERT', 99, 0)).toBe(8000)
    expect(serviceEta(times, 'REDEEM', 5, 1)).toBe(10000)
    expect(serviceEta(times, 'EXCHANGE', 1, 2)).toBe(60000)
    expect(serviceEta(times, 'MISSING', 1, 1)).toBe(0)
    expect(serviceEta(null, 'CONVERT', 1, 1)).toBe(0)
  })

  it('action state walks level → building → materials', () => {
    const inventory = { PINE_TWIG: 1 }
    expect(actionState(fellCamphor, 1, inventory)).toBe('LOCKED')
    expect(actionState(cookRice, 1, inventory)).toBe('MATERIALS')
    expect(actionState(cookRice, 1, { PINE_TWIG: 2 })).toBe('READY')
    expect(actionState(pickTwig, 1, {})).toBe('READY')
    expect(actionState(null, 50, {})).toBe('LOCKED')
    // 70 级工坊动作:等级够但场地没到 5 级是 BUILDING,不是 MATERIALS
    expect(actionState(planeBoard, 70, { DRY_WOOD: 9 }, 4)).toBe('BUILDING')
    expect(actionState(planeBoard, 70, { DRY_WOOD: 9 }, 5)).toBe('READY')
    expect(actionState(planeBoard, 70, {}, 5)).toBe('MATERIALS')
  })

  it('gather actions never need materials', () => {
    expect(hasMaterials(pickTwig, {})).toBe(true)
    expect(hasMaterials(cookRice, {})).toBe(false)
  })

  it('cost gap reports coins and materials for tool/gear/building steps', () => {
    const step = { coins: 30, materials: [{ item: 'DRY_WOOD', qty: 4 }] }
    const poor = costGap(step, 10, { DRY_WOOD: 1 })
    expect(poor.ok).toBe(false)
    expect(poor.maxed).toBe(false)
    expect(poor.missingCoins).toBe(20)
    expect(poor.missingItems).toEqual([{ item: 'DRY_WOOD', qty: 4 }])
    expect(costGap(step, 30, { DRY_WOOD: 4 }).ok).toBe(true)
    const materials = [
      { item: 'BASE', qty: 6, legacyItem: 'OLD', legacyQty: 2 },
      { item: 'BASE', qty: 1 },
    ]
    const stock = { BASE: 4, OLD: 1 }
    expect(ingredientBill(materials, stock)).toEqual([
      { item: 'OLD', qty: 1 },
      { item: 'BASE', qty: 4 },
    ])
    expect(actionState({ inputs: materials }, 1, stock)).toBe('READY')
    expect(costGap({ materials }, 0, { BASE: 3, OLD: 1 }).ok).toBe(false)
    expect(ingredientRuns(materials, { BASE: 11, OLD: 1 })).toBe(2)
    // 到顶(没有下一级 step)按 maxed 处理,前端据此显示「已到顶」
    expect(costGap(null, 9999, {})).toEqual({ ok: false, maxed: true, missingCoins: 0, missingItems: [] })
  })

  it('xp ratio clamps and max level reads full', () => {
    expect(xpRatio({ xp: 25, xpToNext: 50 })).toBe(0.5)
    expect(xpRatio({ xp: 80, xpToNext: 50 })).toBe(1)
    expect(xpRatio({ xp: 0, xpToNext: 0 })).toBe(1)
  })

  it('shows the construction phase at each server deadline until the server confirms completion', () => {
    const day = 86400000
    const site = { constructionAt: 10 * day, finishAt: 31 * day }
    expect(buildingProject({}, 0)).toBeNull()
    expect(buildingProject(site, 0)).toEqual({
      phase: 'planning',
      remaining: { days: 31, clock: '00:00:00' },
      planning: { days: 10, clock: '00:00:00' },
    })
    expect(buildingProject(site, 10 * day - 1).planning.clock).toBe('00:00:01')
    expect(buildingProject(site, 10 * day)).toEqual({
      phase: 'constructing',
      remaining: { days: 21, clock: '00:00:00' },
      planning: null,
    })
    expect(buildingProject(site, 31 * day - 1).remaining).toEqual({ days: 0, clock: '00:00:01' })
    expect(buildingProject(site, 31 * day)).toEqual({ phase: 'confirming' })
  })

  it('keeps the completion countdown continuous across the planning boundary and when reopening a site', () => {
    const site = { constructionAt: 5100, finishAt: 86543210 }
    expect(buildingProject(site, 5099).remaining).toEqual({ days: 1, clock: '00:02:19' })
    expect(buildingProject(site, 5100).remaining).toEqual({ days: 1, clock: '00:02:19' })
    expect(buildingProject(site, 86543210 - 59400).remaining.clock).toBe('00:01:00')
    expect(buildingProject(site, 86543210 - 58400).remaining.clock).toBe('00:00:59')
    expect(buildingProject({ constructionAt: 0, finishAt: 86400000 }, 1000).remaining.clock).toBe('23:59:59')
    expect(buildingProject({ finishAt: '0' }, 12)).toBeNull()
  })

  it('buff countdown anchors on server remainingMs', () => {
    expect(buffRemainingMs({ remainingMs: 90_000 }, 0)).toBe(90_000)
    expect(buffRemainingMs({ remainingMs: 90_000 }, 30_000)).toBe(60_000)
    expect(buffRemainingMs({ remainingMs: 1000 }, 5000)).toBe(0)
    expect(countdownParts(90_000)).toEqual({ minutes: 1, seconds: 30 })
    expect(countdownParts(59_999)).toEqual({ minutes: 0, seconds: 59 })
    expect(countdownParts(-1)).toEqual({ minutes: 0, seconds: 0 })
  })

  it('names fall back to chinese without english', () => {
    expect(pickName({ name: '拾柴', nameEn: 'Woodcutting' }, 'en-US')).toBe('Woodcutting')
    expect(pickName({ name: '拾柴' }, 'en')).toBe('拾柴')
    expect(pickName({ name: '拾柴' }, 'zh-CN')).toBe('拾柴')
    expect(pickName(null, 'en')).toBe('')
  })

  it('elapsed text rounds to minutes and hours', () => {
    expect(elapsedText(30_000)).toEqual({ unit: 'minute', value: 1 })
    expect(elapsedText(90 * 60_000)).toEqual({ unit: 'hourMinute', value: 1, rest: 30 })
    expect(elapsedText(2 * 3600_000)).toEqual({ unit: 'hour', value: 2, rest: 0 })
  })

  it('compact numbers survive locale differences', () => {
    expect(formatCompact(0)).toBe('0')
    expect(formatCompact(1000)).toMatch(/1/)
  })

  it('expedition score folds level weight and worn power', () => {
    // 与后端 HomesteadConst.EXPEDITION_LEVEL_WEIGHT 同口径:每级 3 分 + 穿戴战力
    expect(expeditionScore(5, 20)).toBe(35)
    expect(expeditionScore(0, 0)).toBe(0)
    expect(expeditionScore('12', '40')).toBe(76)
    expect(expeditionScore(-3, -1)).toBe(0)
  })

  it('ring slots share one gear family', () => {
    expect(slotFamily('RING_A')).toBe('RING')
    expect(slotFamily('RING_B')).toBe('RING')
    expect(slotFamily('HEAD')).toBe('HEAD')
    expect(slotFamily('')).toBe('')
    // 蓝本挂在家族上,两格戒指都能穿同一件
    expect(fitsSlot('RING_A', 'RING')).toBe(true)
    expect(fitsSlot('RING_B', 'RING')).toBe(true)
    expect(fitsSlot('HEAD', 'RING')).toBe(false)
    expect(fitsSlot('', 'HEAD')).toBe(false)
    expect(fitsSlot('HEAD', '')).toBe(false)
  })

  it('quest progress stays inside 0..1 and honors overshoot', () => {
    expect(questRatio(0, 10)).toBe(0)
    expect(questRatio(5, 10)).toBe(0.5)
    expect(questRatio(12, 10)).toBe(1)
    expect(questRatio(5, 0)).toBe(0)
    expect(questRatio('3', '12')).toBe(0.25)
    // 交付任务的进度跟着库存走:卖光材料就当没攒
    expect(questRatio(-2, 10)).toBe(0)
    expect(questRemaining(4, 10)).toBe(6)
    expect(questRemaining(12, 10)).toBe(0)
    expect(questRemaining(0, 0)).toBe(0)
  })
})

describe('material guide', () => {
  it('shows the monster, research band and exact equipment tiers for each rare material', () => {
    const agate = [{ item: 'AGATE', qty: 1 }]
    const guide = itemRoutes({
      items: [{ code: 'AGATE' }, { code: 'STAMP' }],
      actions: [{ code: 'WOLF', battle: { name: '狼', nameEn: 'Wolf' }, rares: agate }],
      dungeons: [{ code: 'FOREST', name: '林地', nameEn: 'Forest', monsters: ['WOLF'], boss: 'BOSS' }],
      tools: [{ code: 'PICK', steps: [{ materials: agate, alternate: { materials: [{ item: 'STAMP', qty: 1 }] } }] }],
      researchCosts: [{ tier: 7, materials: agate }],
      rarities: [{ code: 'RARE' }],
      ascensionCosts: [7, 8, 9].map((gearTier) => ({ gearTier, quality: 'RARE', materials: agate })),
    })
    expect(guide.AGATE.sources.map((row) => [row.kind, row.def.code])).toEqual([
      ['rare', 'WOLF'],
      ['dungeon', 'FOREST/WOLF'],
    ])
    expect(guide.AGATE.uses).toContainEqual(expect.objectContaining({ kind: 'research', level: 7 }))
    expect(guide.AGATE.uses).toContainEqual({ kind: 'ascendQuality', def: { code: 'RARE' }, tiers: [7, 8, 9] })
    expect(guide.STAMP.uses).toContainEqual(expect.objectContaining({ kind: 'tool', level: 1 }))
  })
})

describe('guide jump targets', () => {
  it('sends work and craft lines to their skill, other features to their pane', () => {
    expect(guideTarget({ kind: 'action', def: { skill: 'WOOD' } })).toEqual({ type: 'skill', code: 'WOOD' })
    expect(guideTarget({ kind: 'rare', def: { skill: 'MINE' } })).toEqual({ type: 'skill', code: 'MINE' })
    expect(guideTarget({ kind: 'craft', def: { craftSkill: 'SMITH' } })).toEqual({ type: 'skill', code: 'SMITH' })
    expect(guideTarget({ kind: 'tool', def: { craftSkill: 'SEW' } })).toEqual({ type: 'skill', code: 'SEW' })
    expect(guideTarget({ kind: 'dungeon', def: { code: 'FOREST/WOLF' } })).toEqual({ type: 'pane', code: 'DUNGEON' })
    expect(guideTarget({ kind: 'research', level: 3 })).toEqual({ type: 'pane', code: 'RESEARCH' })
    expect(guideTarget({ kind: 'region', def: { code: 'HILL' } })).toEqual({ type: 'pane', code: 'EXPLORE', focus: 'HILL' })
    expect(guideTarget({ kind: 'shop', def: { code: 'TRADER' } })).toEqual({ type: 'pane', code: 'SHOP', focus: 'TRADER' })
    expect(guideTarget({ kind: 'building', def: { code: 'BARN' } })).toEqual({ type: 'pane', code: 'YARD', focus: 'BARN' })
    expect(guideTarget({ kind: 'ascendQuality', def: { code: 'EPIC' } })).toEqual({ type: 'pane', code: 'GEAR' })
    expect(guideTarget({ kind: 'enhance' })).toEqual({ type: 'pane', code: 'GEAR' })
    expect(guideTarget({ kind: 'exchange' })).toEqual({ type: 'pane', code: 'QUEST' })
    expect(guideTarget(null)).toBeNull()
    expect(guideTarget({ kind: 'unknown' })).toBeNull()
    // 技能码缺失时宁可不跳,也不要给一个空技能页
    expect(guideTarget({ kind: 'action', def: { skill: '' } })).toBeNull()
  })
})

describe('work clock reconciliation', () => {
  it('retains the server phase through delayed reads and maps the next action to its own duration', () => {
    const start = snapshotAnchor(null, 10000, 40, 80)
    const at = snapshotAnchor({ at: start, serverNow: 10000 }, 11200, 1200, 1500)
    expect(at).toBe(1260)
    const state = { player: { actionCode: 'SMELT_IRON', progressMs: 100 }, msPerItem: 2000 }
    expect(progressOf(state, 1560 - at)).toEqual({ ratio: 0.2, remainingMs: 1600, due: 0 })
    expect(snapshotAnchor({ at, serverNow: 11200 }, 500, 1600, 1700)).toBe(1650)
  })
})

describe('two-stage processing split', () => {
  const skills = [
    { code: 'WOOD', kind: 'GATHER' },
    { code: 'CRAFT', kind: 'PROCESS' },
    { code: 'SMITH', kind: 'REFINE' },
    { code: 'SALVAGE', kind: 'SERVICE' },
  ]
  const actions = [
    { code: 'GATHER_WOOD', skill: 'WOOD', inputs: [], yields: [{ item: 'SMALL_TIMBER', qty: 1 }] },
    { code: 'SAW_PLANK', skill: 'CRAFT', inputs: [{ item: 'SMALL_TIMBER', qty: 2 }], yields: [{ item: 'WOOD_PLANK', qty: 1 }] },
    { code: 'COOPER_BUCKET', skill: 'CRAFT', inputs: [{ item: 'WOOD_PLANK', qty: 3 }], yields: [{ item: 'WOODEN_BUCKET', qty: 1 }] },
    { code: 'GRIND_ROUGH', skill: 'SMITH', inputs: [{ item: 'IRON_ORE', qty: 1 }], yields: [{ item: 'ROUGH_GRIND', qty: 1 }] },
    {
      code: 'SMELT_IRON',
      skill: 'SMITH',
      inputs: [
        { item: 'ROUGH_GRIND', qty: 1 },
        { item: 'IRON_ORE', qty: 1 },
      ],
      yields: [{ item: 'IRON_INGOT', qty: 1 }],
    },
    { code: 'RECYCLE_GEAR', skill: 'SALVAGE', inputs: [], yields: [{ item: 'WOOD_SCRAP', qty: 1 }] },
    { code: 'GLUE_SCRAP', skill: 'CRAFT', inputs: [{ item: 'WOOD_SCRAP', qty: 1 }], yields: [] },
  ]
  it('counts processing and refining outputs as materials, but not gathering or salvage finds', () => {
    const items = processedItemCodes(skills, actions)
    expect([...items].sort()).toEqual(['IRON_INGOT', 'ROUGH_GRIND', 'WOODEN_BUCKET', 'WOOD_PLANK'])
    expect(items.has('WOOD_SCRAP')).toBe(false)
  })
  it('puts actions fed only by gathered goods first and material consumers second', () => {
    const items = processedItemCodes(skills, actions)
    expect(actionStage(actions[1], items)).toBe(STAGE_FIRST)
    expect(actionStage(actions[2], items)).toBe(STAGE_SECOND)
    expect(actionStage(actions[3], items)).toBe(STAGE_FIRST)
    expect(actionStage(actions[4], items)).toBe(STAGE_SECOND)
    expect(actionStage(actions[6], items)).toBe(STAGE_FIRST)
  })
})
