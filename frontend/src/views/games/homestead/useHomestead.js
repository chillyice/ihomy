// 小院慢生活(放置):页面状态、轮询、写操作与展示行的唯一来源。
// 页面 Homestead.vue 只做 GameShell 编排与页签切换,各面板组件从这里拿数据、回调也回这里。
// 产出/经验/稀有掉落/探险判定一律以服务端为准(utils/games/homestead.js 只放展示侧纯函数),
// 本地不模拟收益 —— 否则会和 HomesteadEngine 变成两套引擎,离线回来数字对不上。
// 内容表(蓝本/区域/商店)走独立端点并按 contentVersion 复用,60 秒轮询只带存档本身。
import { projectEffects } from './siteGrowth'
import { computed, h, onBeforeUnmount, onMounted, provide, ref } from 'vue'
import {
  nextProjectFinish,
  projectTiming,
  serviceTiming,
  siteSchedule,
  workClock,
  workDuration,
  workPercent,
  workTiming,
} from './workProgress'
import { createWorkSync, useWorkGains } from './useWorkGains'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from '@/utils/overlayFeedback'
import { homesteadApi } from '@/api'
import { essencePercent } from './workRegions'
import { USE_MAX, affordableQty, clampQty } from '@/utils/games/qty'
import { kitchenLimit } from './directSale'
import { bagAvailability, consumeLimits, mealPlan } from '@/utils/games/homesteadBag'
import { carriedMeal, firstAid, mealDescription } from '@/utils/games/homesteadMeals'
import { readPref, syncPref, writePref } from '@/utils/userPref'
import {
  actionLines,
  diffEntry,
  logLine,
  padWide,
  parseCommand,
  questLines,
  queueLines,
  skillLines,
  workLines,
} from '@/utils/games/homesteadText'
import {
  actionBonus,
  actionStage,
  actionState,
  battleDefenses,
  bpToPercent,
  buffRemainingMs,
  costGap,
  countdownParts,
  buildingProject,
  elapsedText,
  expeditionScore,
  formatCompact,
  formatGearEffect,
  ingredientBill,
  ingredientRuns,
  msPerItem,
  pickDesc,
  pickName,
  processedItemCodes,
  serviceEta,
  serviceJobProgress,
  snapshotAnchor,
  questRatio,
  sellCoinsWithBonus,
  slotFamily,
  xpRatio,
} from '@/utils/games/homestead'

/**
 * 返回页面与面板需要的全部状态、展示行与操作。
 * 结构化约定:返回的都是 ref/computed/函数,页面解构后模板照旧自动解包。
 */
import { groupedSkills } from '@/utils/games/homesteadNavigation.js'
import { craftEffectLines, selectedMaterial } from './craftMaterials'
import { EFFECT_STATS, gearBonusRows, offhandBonusRows, toolBonusRows } from './toolBonuses'
import { inspectionFor } from './itemDetail'
import { upgradeCandidates } from '@/utils/games/homesteadComparison'
import { armament, inheritedPieces } from './weaponRoutes'
import { productUses } from '@/utils/games/homesteadWorkList'
import { plannedMaterials, queueAdmission, queuePortion } from '@/utils/games/homesteadPlan.js'
import { equipmentSources, guideTarget, itemRoutes, skillBookSources, fixedBooks } from '@/utils/games/homesteadItems.js'
import { COMBAT_SCHOOLS } from '@/utils/games/combatSkillBar.js'
import { statKey, topStats, GEAR_SCHOOLS } from '@/utils/games/homesteadStats.js'
import { bestSellByCode, canSellGear, codexEntries, sellableGear } from '@/utils/games/homesteadCodex.js'
import { battleTotals, skillTable } from '@/utils/games/homesteadBattle.js'
import { offhandIcon } from '@/utils/games/homesteadDoll.js'

export function useHomestead(onSettlement) {
  /** 站在页面里对账的节奏:数字 1 秒重画一次,状态 60 秒拉一次(写操作直接回全量状态) */
  const TICK_MS = 100
  const POLL_MS = 60000
  /** 本地插值到点后提前对账,两次请求至少隔这么久(服务端才是入账方,这里只是让数字早点跟上) */
  const DUE_SYNC_GAP_MS = 1500
  /** 选装目标(与后端 HomesteadService.AUTO_FOCUS 同口径) */
  const AUTO_FOCUS = ['SPEED', 'XP', 'RARE', 'YIELD', 'POWER']
  const BAG_CATEGORIES = ['MATERIAL', 'PRODUCT', 'FOOD', 'DRINK', 'RARE', 'SUPPLY', 'BOOSTER', 'REPAIR', 'BOOK']

  const { t, te, locale } = useI18n()
  /** 装备工艺档位名(T1 学徒…T9 宗师),档位只可能是 1/3/5/7/9 */
  const bandName = (tier) => {
    const key = 'games.homestead.workshop.gearBand.T' + tier
    return te(key) ? t(key) : ''
  }

  const shellEl = ref(null)
  const isFullscreen = computed(() => !!shellEl.value?.isFullscreen)

  const state = ref(null)
  const content = ref(null)
  const loading = ref(true)
  const loadError = ref(false)
  const busy = ref(false)
  const contentLoading = ref(false)
  /** 图形模式从小院开工，详细玩法和文字模式继续共用原有导航。 */
  const pane = ref('VILLAGE')
  const selectedSkill = ref('')
  const filterFamily = ref('ALL')
  const filterSchool = ref('ALL')

  /** 进度条动画锚点:拿到 /state 的本地时刻;nowTick 每秒推进(只喂数字与到点对账) */
  const anchorAt = ref(performance.now())
  const nowTick = ref(anchorAt.value)
  provide(workClock, nowTick)
  let syncedAt = 0

  const offlineOpen = ref(false)
  const offlineInfo = ref(null)
  const reportOpen = ref(false)
  const reportInfo = ref(null)
  const openedOpen = ref(false)
  const openedInfo = ref(null)
  const loadoutNames = ref({})
  /** 已经提示过的服务回执 id:轮询再次带回来同一份时不再重复弹 */
  let ackedReceiptId = ''

  // ---------- 内容表与服务端状态 ----------
  const player = computed(() => state.value?.player || {})
  const coins = computed(() => Number(player.value.coins) || 0)
  const points = computed(() => Number(player.value.explorePoints) || 0)
  const power = computed(() => Number(state.value?.power) || 0)
  /** 穿戴属性摘要(服务端按件折成 stats 表,这里按目录顺序取前三条当招牌 chip) */
  const attributeSummary = computed(() =>
    topStats(state.value?.stats, 3).map((row) => ({ id: row.id, label: t(statKey(row.id)), text: row.text })),
  )
  const combat = computed(() => state.value?.combat || null)
  const attackStyle = computed(() => state.value?.attackType || 'UNARMED')
  const styleName = (type) => t('games.homestead.attackTypes.' + type)
  const weaponSlotName = (def) => (def.attackType ? slotName(def.slot) + ' · ' + styleName(def.attackType) : slotName(def.slot))
  const index = computed(() => Number(state.value?.index) || 0)
  const currentCode = computed(() => player.value.actionCode || null)
  const compact = (value) => formatCompact(value, locale.value)
  const listSep = computed(() => t('games.homestead.listSep'))

  const byCode = (list) => {
    const out = {}
    for (const def of list || []) out[def.code] = def
    return out
  }
  const skillMap = computed(() => byCode(content.value?.skills))
  const itemMap = computed(() => byCode(content.value?.items))
  /** 工作动作与怪物分开下发(怪物不绑生活技能),界面按码取名字/战斗数据时共用一张索引 */
  const actionMap = computed(() => byCode([...(content.value?.actions || []), ...(content.value?.monsters || [])]))
  /** 装备索引:网格蓝本 + 合并蓝本(合并产物只出现在实例里,不进制作表/图鉴计数) */
  const gearMap = computed(() => byCode([...(content.value?.equipment || []), ...(content.value?.merges || [])]))
  /** 合并配方按输入蓝本反查:主材版与特产版都能找到自己那条配方 */
  const mergeByFrom = computed(() => {
    const out = {}
    for (const recipe of content.value?.merges || []) {
      for (const code of recipe.from || []) out[code] = recipe
    }
    return out
  })
  const toolMap = computed(() => byCode(content.value?.tools))
  const buildingMap = computed(() => byCode(content.value?.buildings))
  const rarityMap = computed(() => byCode(content.value?.rarities))
  const setMap = computed(() => byCode(content.value?.sets))
  const regionMap = computed(() => byCode(content.value?.regions))
  /** 战斗队列要按地图码回名字:原图与深处副本共用一张索引 */
  const dungeonLabelMap = computed(() => byCode([...(content.value?.dungeons || []), ...(content.value?.deepDungeons || [])]))
  /** 工具索引:一门技能一件(tool.skill);旧内容按单个动作(tool.action),两种键都建 */
  const toolIndex = computed(() => {
    const out = {}
    for (const tool of content.value?.tools || []) {
      if (tool.action) out['action:' + tool.action] = tool
      if (tool.skill) out['skill:' + tool.skill] = tool
    }
    return out
  })
  const toolOf = (action) => (action ? toolIndex.value['action:' + action.code] || toolIndex.value['skill:' + action.skill] || null : null)
  const gearFamilies = computed(() => content.value?.gearFamilies || [])
  const loadoutFree = computed(() => Number(content.value?.loadoutFree) || 2)
  /** 换装预设上限(服务端 /content 下发,兜底取 50) */
  const loadoutMax = computed(() => Number(content.value?.loadoutMax) || 50)
  const rerollCoins = computed(() => Number(content.value?.rerollCoins) || 0)
  const rerollQty = computed(() => Number(content.value?.rerollQty) || 0)
  const rerollCostText = computed(() =>
    t('games.homestead.gear.rerollCost', {
      coins: compact(rerollCoins.value),
      item: itemName(content.value?.rerollItem),
      qty: rerollQty.value,
    }),
  )
  // 洗练与加冕的花费都由 /content 的 costs 下发,界面不写死数值
  const costMeta = computed(() => content.value?.costs || {})
  const refineItem = computed(() => costMeta.value.refineItem || 'QUENCH_STONE')
  const refineQty = computed(() => Number(costMeta.value.refineQty) || 1)
  const crownMeta = computed(() => ({
    toolItem: costMeta.value.crownToolItem || 'METEOR_CRYSTAL',
    toolQty: Number(costMeta.value.crownToolQty) || 0,
    toolCoins: Number(costMeta.value.crownToolCoins) || 0,
    toolSpeedBp: Number(costMeta.value.crownToolSpeedBp) || 0,
    setItem: costMeta.value.crownSetItem || 'HEAVEN_ESSENCE',
    setQty: Number(costMeta.value.crownSetQty) || 0,
    setCoins: Number(costMeta.value.crownSetCoins) || 0,
    setPieces: Number(costMeta.value.crownSetPieces) || 9,
    wearFactor: Number(costMeta.value.crownWearFactor) || 2,
  }))
  const crownToolCostText = computed(() =>
    t('games.homestead.gear.crownToolCost', {
      item: itemName(crownMeta.value.toolItem),
      qty: crownMeta.value.toolQty,
      coins: compact(crownMeta.value.toolCoins),
    }),
  )
  const crownSetCostText = computed(() =>
    t('games.homestead.gear.crownSetCost', {
      item: itemName(crownMeta.value.setItem),
      qty: crownMeta.value.setQty,
      coins: compact(crownMeta.value.setCoins),
    }),
  )

  const itemName = (code) => pickName(itemMap.value[code], locale.value)
  /** 七维码自带 i18n 名(探险事件、场地效果目标等处会直接给七维码) */
  const PROFESSION_CODES = ['VITALITY', 'QI', 'SPIRIT', 'ATTACK', 'MELEE', 'RANGED', 'MAGIC']
  const skillName = (code) =>
    pickName(skillMap.value[code], locale.value) ||
    (PROFESSION_CODES.includes(code) ? t('games.homestead.professions.' + code) : '') ||
    (COMBAT_SCHOOLS.includes(code) ? t('games.homestead.battle.schools.' + code) : '')
  /** 工具按当前阶取名:names[tier-1],未配置或越界回退基础名(tier 0 显示一阶名) */
  const toolName = (tool, tier = 0) => {
    if (!tool) return ''
    const en = typeof locale.value === 'string' && locale.value.toLowerCase().startsWith('en')
    const list = (en ? tool.namesEn : tool.names) || []
    const index = Math.max(1, Number(tier) || 0) - 1
    return list[index] || pickName(tool, locale.value)
  }
  const slotName = (slot) => {
    const key = 'games.homestead.slot.' + slot
    return te(key) ? t(key) : slot
  }
  const rarityNameOf = (code) => (code ? pickName(rarityMap.value[code], locale.value) : '')
  const eventKindLabel = (kind) => {
    const key = 'games.homestead.eventKind.' + kind
    return te(key) ? t(key) : kind
  }

  const levelBySkill = computed(() => {
    const out = {}
    for (const row of state.value?.skills || []) out[row.code] = Number(row.level) || 1
    return out
  })
  const tierByTool = computed(() => {
    const out = {}
    for (const row of state.value?.tools || []) out[row.code] = Number(row.tier) || 0
    return out
  })
  const enhanceByTool = computed(() => {
    const out = {}
    for (const row of state.value?.tools || []) out[row.code] = Number(row.enhance) || 0
    return out
  })
  /** 工具强化倍率(服务端工具加成 = 效果 × 阶数 × 这个倍率):预估工具加成时要一起算 */
  const toolMultiplierBp = (code) => {
    const level = enhanceByTool.value[code] || 0
    const levels = enhanceMeta.value.levels || []
    return 10000 + (levels[level - 1]?.bonusBp || 0)
  }
  const levelByBuilding = computed(() => {
    const out = {}
    for (const row of state.value?.buildings || []) out[row.code] = Number(row.level) || 0
    return out
  })
  const inventory = computed(() => {
    const out = {}
    for (const row of state.value?.items || []) out[row.code] = Number(row.qty) || 0
    return out
  })
  const instById = computed(() => {
    const out = {}
    for (const row of state.value?.gear || []) out[row.id] = row
    return out
  })
  const wornBySlot = computed(() => {
    const out = {}
    for (const row of state.value?.wear || []) out[row.slot] = row.gearId || null
    return out
  })
  /** 手位穿着的工具编码(工具也是装备:同一格 gearId 为空、toolCode 有值) */
  const wornToolCodes = computed(() => {
    const out = {}
    for (const row of state.value?.wear || []) {
      if (row.toolCode) out[row.slot] = row.toolCode
    }
    return out
  })
  const ownedByCode = computed(() => {
    const out = {}
    for (const row of state.value?.gear || []) out[row.code] = (out[row.code] || 0) + 1
    return out
  })
  /** 图鉴用:每个蓝本已持有实例里的最高卖价(价由服务端下发,前端只取最大值) */
  const gearBestSell = computed(() => bestSellByCode(state.value?.gear))
  const levelOf = (skillCode) => levelBySkill.value[skillCode] || 1
  const buildingLevel = (code) => (code ? levelByBuilding.value[code] || 0 : 0)
  /** 服务端折叠好的当前动作加成(工具 + 穿戴 + 场地 + 生效 buff) */
  const bonus = computed(() => state.value?.bonus || {})
  const skillEssence = computed(() => Object.fromEntries((state.value?.skills || []).map((row) => [row.code, row.essenceBp])))
  const riverBonuses = computed(() => Object.fromEntries((state.value?.skills || []).map((row) => [row.code, row.riverBonus || {}])))
  const trailSpeeds = computed(() => Object.fromEntries((state.value?.skills || []).map((row) => [row.code, row.trailSpeedBp || 0])))
  const riverBenefits = computed(() => {
    const kinds = { speedBp: 'SPEED', xpBp: 'XP', yieldBp: 'YIELD', saveBp: 'SAVE' }
    return Object.entries(riverBonuses.value[activeSkill.value] || {})
      .filter(([, value]) => value > 0)
      .map(([key, value]) => t('games.homestead.river.' + kinds[key]) + ' +' + bpToPercent(value) + '%')
      .join(' · ')
  })

  const skills = computed(() =>
    (state.value?.skills || []).map((row) => {
      const def = skillMap.value[row.code] || {}
      return {
        code: row.code,
        name: pickName(def, locale.value),
        icon: def.icon || '·',
        kind: def.kind || 'GATHER',
        group: def.group || 'gather',
        sort: def.sort || 0,
        level: Number(row.level) || 1,
        percent: xpRatio(row) * 100,
        xp: Math.max(0, Number(row.xp) || 0),
        need: Math.max(0, Number(row.xpToNext) || 0),
        maxed: Number(row.xpToNext) <= 0,
      }
    }),
  )
  const retiredSkills = new Set(['MILL', 'FISHERY', 'DAIRY', 'CONVERT', 'SALVAGE'])
  const skillRows = computed(() => (content.value?.production ? skills.value.filter((row) => !retiredSkills.has(row.code)) : skills.value))

  const currentAction = computed(() => (currentCode.value ? actionMap.value[currentCode.value] || null : null))
  const currentSkillKind = computed(() => {
    const def = skillMap.value[currentAction.value?.skill]
    return def?.kind || (currentAction.value?.battle ? 'COMBAT' : '')
  })
  const currentTool = computed(() => toolOf(currentAction.value))
  const currentTier = computed(() => (currentTool.value ? tierByTool.value[currentTool.value.code] || 0 : 0))
  const workingSkill = computed(() => currentAction.value?.skill || '')
  const activeSkill = computed(() => selectedSkill.value || workingSkill.value || skills.value[0]?.code || '')
  const currentIcon = computed(() => {
    const def = skillMap.value[currentAction.value?.skill || activeSkill.value]
    return def?.icon || '🌾'
  })

  /**
   * 某一门工作吃到的加成:从服务端给的总量里换掉「当前动作的工具」那一份。
   * 服务端只把真正穿在主手的工具算进 bonus,没穿的工具这里也按 0 换,预览才和服务端同口径。
   */
  const bonusOf = (actionCode) => {
    const tool = toolOf(actionMap.value[actionCode])
    const main = wornToolCodes.value.WEAPON
    const mine = currentTool.value && main === currentTool.value.code ? currentTier.value : 0
    const own = tool && main === tool.code ? tierByTool.value[tool.code] || 0 : 0
    const preview = { ...bonus.value }
    const origin = riverBonuses.value[currentAction.value?.skill]
    const target = riverBonuses.value[actionMap.value[actionCode]?.skill]
    for (const key of ['speedBp', 'xpBp', 'yieldBp', 'saveBp']) {
      preview[key] = (preview[key] || 0) - (origin?.[key] || 0) + (target?.[key] || 0)
    }
    preview.speedBp += (trailSpeeds.value[actionMap.value[actionCode]?.skill] || 0) - (trailSpeeds.value[currentAction.value?.skill] || 0)
    return actionBonus(
      preview,
      currentTool.value,
      mine,
      tool,
      own,
      mine > 0 ? toolMultiplierBp(currentTool.value?.code) : 10000,
      own > 0 ? toolMultiplierBp(tool?.code) : 10000,
    )
  }
  /**
   * 稀有概率:基础 ppm/bp 折成百分比,再乘 RARE 加成(与 HomesteadEngine 同口径,封顶 100%);
   * 稀有引子覆盖这一步时直接 100%。
   */
  const rarePercent = (rare, rareBp = 0, guaranteed = false) => {
    if (guaranteed) return 100
    const percent = Number(rare?.chancePpm) > 0 ? Number(rare.chancePpm) / 10000 : (Number(rare?.chanceBp) || 0) / 100
    const scaled = (percent * (10000 + Math.max(0, Number(rareBp) || 0))) / 10000
    return Math.min(100, Math.round(scaled * 10000) / 10000)
  }

  /** 稀有引子(RARE_GUARANTEE)是否覆盖这门技能:target 可以是 ALL / 技能码 / 技能类别 */
  const rareGuaranteed = (skill) => {
    const kind = skillMap.value[skill]?.kind
    return (state.value?.buffs || []).some(
      (buff) => buff.kind === 'RARE_GUARANTEE' && (buff.target === 'ALL' || buff.target === skill || buff.target === kind),
    )
  }

  const xpText = (baseXp, xpBp) => {
    const base = Number(baseXp) || 0
    if (base <= 0) return 0
    return Math.max(1, Math.floor((base * (10000 + Math.max(0, Number(xpBp) || 0))) / 10000))
  }
  const perText = (ms) => {
    const value = Math.max(0, Number(ms) || 0)
    return value % 1000 === 0 ? String(value / 1000) : (value / 1000).toFixed(1)
  }
  const pad2 = (value) => String(Math.max(0, Number(value) || 0)).padStart(2, '0')

  const perItemMs = computed(() =>
    currentAction.value ? msPerItem(currentAction.value, levelOf(currentAction.value.skill), bonus.value.speedBp) : 0,
  )
  const currentPerMs = computed(() => Number(state.value?.msPerItem) || perItemMs.value)
  const currentXp = computed(() =>
    levelOf(currentAction.value?.skill) >= content.value?.maxLevel ? 0 : xpText(currentAction.value?.xp, bonus.value.xpBp),
  )
  /** 数量文案:有区间上限时显示 ×5–10(采集按件掷点) */
  function qtyText(amount) {
    const min = Number(amount?.qty) || 0
    const max = Number(amount?.qtyMax) || 0
    return max > min ? `×${min}–${max}` : `×${min}`
  }

  const currentYieldText = computed(() => {
    const job = currentAction.value
    const outputs = (job?.yields || []).map((out) => `${itemName(out.item)} ${qtyText(out)}`)
    return outputs.join(job?.gatherAll ? ' / ' : listSep.value)
  })

  const elapsedMs = computed(() => Math.max(0, nowTick.value - anchorAt.value))
  /** 材料断了就不再让进度条空转(服务端那一刻的 progressMs 是 0,动画只是误导) */
  const currentMaterialsOut = computed(() => {
    if (!currentAction.value) return false
    return (
      actionState(
        currentAction.value,
        levelOf(currentAction.value.skill),
        inventory.value,
        buildingLevel(currentAction.value.requireBuilding),
      ) === 'MATERIALS'
    )
  })
  // ---------- 服务类工作(换物/换钱/强化/分解/兑换/副本):单工作位,逐件补算 ----------
  // 开工即占工作位,产出只在每件走完时入账;读条以服务端冻结的单件时长和相位为准。
  const serviceJob = computed(() => state.value?.serviceJob || null)
  const serviceTimes = computed(() => state.value?.serviceTimes || {})
  /** 制造单件工期:服务端按本门手艺(等级/工具/装备/场地/buff)算好的表,按阶取;取不到返回 0,由调用方回落内容基准 */
  const craftMs = (kind, skill, tier) => {
    const rows = serviceTimes.value?.craft?.[skill]?.[kind]
    const value = Array.isArray(rows) ? Number(rows[Math.max(0, (Number(tier) || 1) - 1)]) : 0
    return Number.isFinite(value) && value > 0 ? value : 0
  }
  const serviceProgress = computed(() => serviceJobProgress(serviceJob.value, elapsedMs.value))
  const serviceKindText = (kind) => t('games.homestead.serviceJob.kinds.' + kind)
  /** 最近一次完成回执的逐件结果:开工的那条消失后,详情页还能回看做过什么 */
  const serviceReceiptRuns = ref({ id: '', kind: '', runs: [] })
  /** 详情页「结果」页签:在途任务看当前这趟,做完看最近一次回执 */
  const serviceRunRows = computed(() => {
    const job = serviceJob.value
    if (job) return { id: job.id, kind: job.kind, runs: job.runs || [] }
    return serviceReceiptRuns.value
  })
  /** 逐件结果的文案:成功与失败都各自一行,不并进整批摘要 */
  function serviceRunText(run, kind, target = '') {
    const no = Number(run?.no) || 0
    const items = Object.entries(run?.items || {})
      .filter(([, qty]) => Number(qty) > 0)
      .map(([code, qty]) => `${itemName(code)} ×${qty}`)
      .join(listSep.value)
    switch (kind) {
      case 'CONVERT':
        return run?.ok
          ? t('games.homestead.serviceJob.runs.convertOk', { no, items: items || '—' })
          : t('games.homestead.serviceJob.runs.convertFail', { no })
      case 'TRADE':
        return t(run?.ok ? 'games.homestead.serviceJob.runs.tradeHit' : 'games.homestead.serviceJob.runs.tradeMiss', {
          no,
          coins: Number(run?.coins) || 0,
        })
      case 'ENHANCE':
        return t(run?.ok ? 'games.homestead.serviceJob.runs.enhanceOk' : 'games.homestead.serviceJob.runs.enhanceFail', {
          no,
          from: Number(run?.from) || 0,
          to: Number(run?.to) || 0,
        })
      case 'SALVAGE':
        return t('games.homestead.serviceJob.runs.salvageOk', { no, items: items || '—' })
      case 'GEAR':
        return t('games.homestead.serviceJob.runs.gearOk', { no, items: items || '—' })
      case 'TOOL': {
        const tool = (content.value?.tools || []).find((one) => one.code === target)
        const name = tool ? toolName(tool, Number(run?.to) || 0) : 'T' + (Number(run?.to) || 0)
        return t('games.homestead.serviceJob.runs.levelOk', { no, name })
      }
      case 'HAND': {
        const key = 'games.homestead.hands.' + target
        const name = target && te(key) ? t(key) : 'T' + (Number(run?.to) || 0)
        return t('games.homestead.serviceJob.runs.levelOk', { no, name })
      }
      default:
        return items ? t('games.homestead.serviceJob.runs.gain', { no, items }) : ''
    }
  }
  // 逐件结果只播报一次:按任务 id 记住已展示到第几次(服务端只留最近 200 条)
  let seenServiceRuns = { id: '', last: 0 }
  function syncServiceRuns(source) {
    if (!source?.id) return
    if (seenServiceRuns.id !== source.id) seenServiceRuns = { id: source.id, last: 0 }
    for (const run of source.runs || []) {
      const no = Number(run?.no) || 0
      if (no <= seenServiceRuns.last) continue
      seenServiceRuns.last = no
      if (!textMode.value) continue
      const text = serviceRunText(run, source.kind, source.target)
      if (text) pushTextLog({ text, tone: run.ok ? undefined : 'warn' })
    }
  }
  /** 预估一次服务要多久:九阶表按阶取单件 × 件数(REDEEM/EXCHANGE 是固定毫秒) */
  const serviceEtaMs = (kind, tier = 1, qty = 1) => serviceEta(serviceTimes.value, kind, tier, qty)
  const durationText = (ms) => workDuration(ms, t)
  const etaText = (ms) => t('games.homestead.materialsPlan.totalTime', { time: durationText(ms) })
  const serviceEtaText = (kind, tier = 1, qty = 1) => etaText(serviceEtaMs(kind, tier, qty))
  /** 在途服务的对象名:副本按地区、强化/分解按实例、兑换按商品、其余按物品 */
  function serviceTargetLabel(kind, target, swapTarget) {
    const code = String(target || '')
    if (kind === 'CONVERT' && swapTarget) return itemName(code) + ' → ' + itemName(swapTarget)
    if (kind === 'DUNGEON') return pickName(regionMap.value[code], locale.value) || code
    if (kind === 'EXCHANGE') {
      const row = (questInfo.value?.exchange || []).find((one) => one.code === code)
      if (!row) return code
      return pickName((row.kind === 'GEAR' ? gearMap.value[row.item] : itemMap.value[row.item]) || null, locale.value) || code
    }
    if (kind === 'ENHANCE' || kind === 'SALVAGE') {
      const gear = (state.value?.gear || []).find((one) => String(one.id) === code)
      if (gear) return pickName(gearMap.value[gear.code], locale.value) || code
      const tool = (content.value?.tools || []).find((one) => one.code === code)
      if (tool) return toolName(tool, tierByTool.value[tool.code] || 0) || code
    }
    if (kind === 'TOOL') {
      const tool = (content.value?.tools || []).find((one) => one.code === code)
      return tool ? toolName(tool, (tierByTool.value[code] || 0) + 1) || code : code
    }
    if (kind === 'GEAR') return pickName(gearMap.value[code], locale.value) || code
    if (kind === 'HAND') return t('games.homestead.hands.' + code)
    return itemName(code)
  }
  const serviceTargetName = computed(() => {
    const job = serviceJob.value
    return job ? serviceTargetLabel(job.kind, job.target, job.swapTarget) : ''
  })

  /** 以开工后的服务端预计时长为准，包含效率带来的额外件数。 */
  const startedEta = (res) => serviceJobProgress(res?.serviceJob).remainingMs

  /** 同一件东西正在读条时的提示(制造与副手共用服务工作位) */
  function servicePendingText(kind, target) {
    const job = serviceJob.value
    if (!job || job.kind !== kind || String(job.target) !== String(target)) return ''
    if (job.perMs >= 60000) {
      return [
        t('games.homestead.queue.serviceProgress', { done: job.done, n: job.qty }),
        t('games.homestead.workshop.perItem', { eta: durationText(job.perMs) }),
      ].join(' · ')
    }
    return t('games.homestead.workshop.crafting', { done: job.done, qty: job.qty, s: perText(job.perMs) })
  }

  const buffRows = computed(() =>
    (state.value?.buffs || [])
      .map((buff) => {
        const remainingMs = buffRemainingMs(buff, elapsedMs.value)
        const left = countdownParts(remainingMs)
        return {
          item: buff.item,
          name: itemName(buff.item),
          kind: buff.kind,
          target: buff.target,
          expireAt: buff.expireAt,
          bp: Number(buff.bp) || 0,
          remainingMs,
          targetName: targetLabel(buff.target),
          effect: mealDescription(buff, t, targetLabel, true),
          timeLeft: t('games.homestead.growth.mealLeft', { time: durationText(remainingMs) }),
          leftText: t('games.homestead.buffLeft', {
            m: left.minutes,
            s: String(left.seconds).padStart(2, '0'),
          }),
        }
      })
      .filter((buff) => buff.remainingMs > 0),
  )

  const actionsFor = (skill) =>
    (content.value?.actions || [])
      .filter((def) => def.skill === skill)
      .sort((a, b) => (a.requireBuilding ? 9000 : 0) + a.level - ((b.requireBuilding ? 9000 : 0) + b.level))
  const activeActions = computed(() => actionsFor(activeSkill.value))

  /** 加工/精炼产出的都算「素材」:配方里只要用到一个,这一步就算二次加工 */
  const processedItems = computed(() => processedItemCodes(content.value?.skills, content.value?.actions))

  const discoveryIndex = computed(() => new Map((state.value?.gatheringDiscoveries || []).map((r) => [r.key, r])))
  const stateOfAction = (def) => actionState(def, levelOf(def.skill), inventory.value, buildingLevel(def.requireBuilding))
  const buildActionRows = (defs) =>
    defs.map((def) => {
      const level = levelOf(def.skill)
      const own = bonusOf(def.code)
      const perItem = msPerItem(def, level, own.speedBp)
      const inputs = ingredientBill(def.inputs, inventory.value)
      const missing = inputs.filter((need) => (inventory.value[need.item] || 0) < need.qty)
      const amountText = (need) => `${itemName(need.item)} ${qtyText(need)}`
      const state_ = stateOfAction(def)
      const tool = toolOf(def)
      const tier = tool ? tierByTool.value[tool.code] || 0 : 0
      const rares = [...(def.rares || (def.rare ? [def.rare] : [])), ...(def.discoveries || [])]
      let tagText = ''
      if (state_ === 'LOCKED') tagText = t('games.homestead.actionLocked', { n: def.level })
      else if (state_ === 'BUILDING') {
        const building = buildingMap.value[def.requireBuilding]
        tagText = t('games.homestead.actionBuilding', {
          name: building ? pickName(building, locale.value) : '',
          n: def.requireBuildingLevel,
        })
      } else if (state_ === 'MATERIALS') tagText = t('games.homestead.actionLack')
      const battle = def.battle || null
      // 场景工作每种材料各自独立按 1/n 判定，全未命中时等权保底一种；数量与同阶定向采集相同。
      const zone = !!def.zone
      const pool = zone ? def.yields || [] : []
      const product = !zone && !def.gatherAll ? itemMap.value[def.yields?.[0]?.item] : null
      return {
        code: def.code,
        skill: def.skill,
        name: pickName(def, locale.value),
        level: Number(def.level) || 1,
        definition: def,
        skillName: skillName(def.skill),
        skillKind: skillMap.value[def.skill]?.kind,
        product,
        kitchenRemaining: product?.kitchenPrice ? kitchenLimit(state.value?.market) : 0,
        brief: workBrief(def, product, inputs),
        currentLevel: level,
        maxed: level >= content.value.maxLevel,
        xp: level >= content.value.maxLevel ? 0 : xpText(def.xp, own.xpBp),
        rawInputs: def.inputs || [],
        per: perText(perItem),
        perMs: perItem,
        state: state_,
        tagText,
        current: currentCode.value === def.code,
        stage: actionStage(def, processedItems.value),
        zone,
        gatherAll: !!def.gatherAll,
        zoneTier: Number(def.tier) || 0,
        poolRows: pool.map((out) => ({
          item: out.item,
          name: itemName(out.item),
          percent: Math.round(1000 / pool.length) / 10,
          qty: out.qty,
          qtyMax: out.qtyMax,
        })),
        inputs: inputs.map((need) => ({ ...need, name: itemName(need.item), have: inventory.value[need.item] || 0 })),
        productEffects: product?.buff ? [buffDescription(product.buff, product.carry)] : [],
        gatherBonusName: def.gatherBonus?.item ? itemName(def.gatherBonus.item) : '',
        outputs: (def.yields || []).map((out) => ({ ...out, name: itemName(out.item) })),
        inputsText: inputs.map(amountText).join(listSep.value),
        outputsText: (def.yields || []).map(amountText).join(listSep.value),
        rareRows: rares.map((rare) => ({
          item: rare.item,
          name: itemName(rare.item),
          // 稀有概率要含 RARE 加成与引子保底(服务端按 ppm×(10000+rareBp)/10000 掷,封顶 100%)
          progress: def.discoveries?.includes(rare),
          key: rare.key,
          threshold: rare.threshold,
          qty: rare.qty,
          points: discoveryIndex.value.get(rare.key)?.points || 0,
          available: discoveryIndex.value.get(rare.key)?.available || 0,
          percent: rarePercent(
            rare,
            def.discoveries?.includes(rare) ? Math.min(5000, own.rareBp || 0) : own.rareBp,
            rareGuaranteed(def.skill),
          ),
          text: amountText(rare),
        })),
        // 技能精华走副产物通道(不在 rares 里):服务端给 item + ppm,命中时获得 1 件
        essenceRows: def.essence
          ? [
              {
                item: def.essence.item,
                name: itemName(def.essence.item),
                ppm: def.essence.ppm,
                percent: essencePercent(def.essence.ppm, skillEssence.value[def.skill] ?? own.essenceBp),
              },
            ]
          : [],
        missingText: missing.map((need) => `${itemName(need.item)} ×${need.qty - (inventory.value[need.item] || 0)}`).join(listSep.value),
        toolText: tool ? toolName(tool, tier) + ' · ' + t('games.homestead.toolTier', { n: tier, max: (tool.steps || []).length }) : '',
        // 工作弹窗里点这行工具名能打开它的完整详情(图标/描述/属性/来源用途)
        toolCode: tool?.code || '',
        toolStatus: !tier ? 'unmade' : wornToolCodes.value.WEAPON !== tool?.code ? 'unworn' : '',
        battleText: battle
          ? [
              pickName(battle, locale.value),
              t('games.homestead.battleKind.' + battle.kind),
              t('games.homestead.enemyMove', { style: styleName(battle.move) }),
            ].join(' · ')
          : '',
        // 战斗动作只从战斗页发起,工作清单里不再列(入口合并)
        battle: !!battle,
        defenseRows: battleDefenses(battle, attackStyle.value, state.value?.campaign?.stats).map((entry) => ({
          ...entry,
          name: styleName(entry.type),
        })),
        weakText: Object.entries(battle?.defenses || {})
          .filter(([, value]) => value.resistBp < 0)
          .map(([type]) => styleName(type))
          .join(listSep.value),
      }
    })
  const gatheringJobs = computed(() => (content.value?.production?.gatheringJobs || []).filter((row) => row.skill === activeSkill.value))
  const gatheringRows = computed(() =>
    buildActionRows([
      ...gatheringJobs.value.flatMap((row) => row.targets.map((target) => actionMap.value[target.action]).filter(Boolean)),
      ...activeActions.value.filter((def) => def.gatherAll || (def.level > 100 && !def.zone)),
    ]),
  )
  const actionRows = computed(() => (gatheringJobs.value.length ? gatheringRows.value : buildActionRows(activeActions.value)))
  // 小游戏锁定场地与目标。翻开技能簿、队头换活都不应改掉眼前这局。
  function siteActions(skill, tier) {
    const jobs = content.value?.production?.gatheringJobs || []
    const local = jobs.filter((j) => j.skill === skill && Number(j.tier) === tier)
    if (local.length)
      return buildActionRows(local.flatMap((j) => j.targets.map((target) => actionMap.value[target.action]).filter(Boolean)))
    return buildActionRows(actionsFor(skill).filter((def) => !def.gatherAll))
  }
  const salvageRows = computed(() =>
    pane.value === 'ENHANCE' ? buildActionRows((content.value?.actions || []).filter((row) => row.skill === 'SALVAGE')) : [],
  )

  // 小院按当前等级推荐可做的工作，采集优先最高已解锁主材。
  const idleCandidates = computed(() =>
    ['WOOD', 'FISHING', 'COOKING', 'FARM'].map((skill) => {
      const jobs = content.value?.production?.gatheringJobs?.filter((row) => row.skill === skill)
      if (jobs?.length)
        return jobs
          .filter((j) => j.targets.length === 1)
          .map((j) => actionMap.value[j.targets[0].action])
          .filter(Boolean)
          .sort((a, b) => b.level - a.level)
      return (content.value?.actions || [])
        .filter((def) => def.skill === skill && !def.zone && !def.battle)
        .sort((a, b) => a.level - b.level)
    }),
  )
  const idleChoices = computed(() =>
    buildActionRows(
      idleCandidates.value
        .map(
          (group) =>
            group.filter((def) => stateOfAction(def) === 'READY').sort((a, b) => b.level - a.level)[0] ||
            group.find((def) => stateOfAction(def) === 'MATERIALS') ||
            group[0],
        )
        .filter(Boolean),
    ),
  )

  // ---------- 技能动作队列(队头就是正在做的那件) ----------
  /** 队列格子记的配装序号 → 配装名(没选配装或那套已删就返回空,小院首页据此决定显不显示) */
  function loadoutNameOf(index) {
    const want = Number(index) || 0
    if (!want) return ''
    const row = (state.value?.loadouts || []).find((one) => Number(one.index) === want)
    return row?.name || ''
  }
  // 定向工作显示产物，整区采集保留地点或技能图，不把随机池首项当作固定产物。
  const actionArtCode = (def) => (def?.zone ? def.code : def?.gatherAll ? null : def?.yields?.[0]?.item)
  function queueArtCode(row, def) {
    if (row.region) return row.region
    if (row.foodOrder) return row.foodOrder.item
    if (def) return actionArtCode(def)
    const target = row.serviceTarget
    if (row.serviceKind === 'EXCHANGE') return questInfo.value.exchange?.find((one) => one.code === target)?.item
    if (row.serviceKind === 'ENHANCE' || row.serviceKind === 'SALVAGE')
      return state.value?.gear?.find((gear) => String(gear.id) === String(target))?.code || target
    return row.swapTarget || target
  }
  // 战斗任务没有动作码,靠 region(可空)+monster(可空=整区/副本整轮)识别;名字拼「对手 · 地图」
  const queueRows = computed(() =>
    (state.value?.player?.queue || []).map((row, index) => {
      const battle = !!row.region
      const kind = row.serviceKind || ''
      const service = kind ? { kind, target: row.serviceTarget || '', qty: Math.max(1, Number(row.serviceQty) || 1) } : null
      const def = battle || service ? null : actionMap.value[row.action]
      const map = battle ? dungeonLabelMap.value[row.region] : null
      const foe = battle && row.monster ? pickName(actionMap.value[row.monster]?.battle, locale.value) : ''
      const mapName = map ? pickName(map, locale.value) : row.region
      const foodOrder = row.foodOrder
      const name = battle
        ? foe
          ? `${foe} · ${mapName}`
          : mapName
        : service
          ? `${serviceKindText(service.kind)} · ${serviceTargetLabel(service.kind, service.target, row.swapTarget)}`
          : foodOrder
            ? t('games.homestead.remake.batchProgress', {
                name: itemName(foodOrder.item),
                step: foodOrder.stage + 1,
                total: foodOrder.stages.length,
              })
            : def
              ? pickName(def, locale.value)
              : row.action
      return {
        action: row.action,
        artCode: queueArtCode(row, def),
        skill: def?.skill || kind,
        entryId: row.entryId,
        supply: row.supply,
        shortfall: [
          ...Object.entries(row.supply?.missing || {}).map(([item, qty]) => itemName(item) + ' ×' + qty),
          row.supply?.missingCoins ? t('games.homestead.coins') + ' ×' + row.supply.missingCoins : '',
        ]
          .filter(Boolean)
          .join(listSep.value),
        batchLimit: Number(row.batchLimit) || (row.tradeBatch ? 9999 : 0),
        batchCost:
          ['GEAR', 'TOOL'].includes(kind) && row.supply
            ? [
                ...Object.entries(row.supply.costs || {}).map(([item, qty]) => itemName(item) + ' ×' + qty),
                row.supply.coins ? t('games.homestead.coins') + ' ×' + row.supply.coins : '',
              ]
                .filter(Boolean)
                .join(listSep.value)
            : '',
        batchChoices: Object.values(row.craftChoices || {})
          .map((code) => itemName(code))
          .join(listSep.value),
        swap: row.swapTarget
          ? {
              source: itemName(row.serviceTarget),
              target: itemName(row.swapTarget),
              unit: row.sourceQty,
              output: row.targetQty,
              fee: row.swapFee,
            }
          : null,
        foodOrder,
        index: Number.isFinite(Number(row.index)) ? Number(row.index) : index,
        battle,
        service,
        serviceKind: kind || null,
        serviceTarget: row.serviceTarget || null,
        nextAt: Number(row.nextAt) || 0,
        region: row.region || null,
        monster: row.monster || null,
        difficulty: row.difficulty || null,
        loadout: row.loadout ?? null,
        loadoutName: loadoutNameOf(row.loadout),
        name,
        // 服务任务没有次数上限的概念:qty 就是这一趟要做的件数
        times: service ? service.qty : Number(row.times) || 0,
        done: Number(row.done) || 0,
        // 被「立即执行」顶下去时攒下的半件进度,轮回来接着做
        progressMs: Number(index === 0 && def ? state.value.player.progressMs : row.progressMs) || 0,
        current: index === 0,
      }
    }),
  )
  const queueSlots = computed(() => Number(state.value?.player?.queueSlots) || 1)
  const queueMax = computed(() => Number(state.value?.player?.queueMax) || queueSlots.value)
  const queueExpandCost = computed(() => Number(state.value?.player?.queueExpandCost) || 0)
  const queueFull = computed(() => queueRows.value.length >= queueSlots.value)

  /**
   * 正在做的工作还能做几次:本批剩余次数与背包材料(加工/制作按 inputs 折算)取更紧的一个。
   * 采集类不耗材料，次数为 0 时明确提示一直做。
   */
  const actionLimits = computed(() => {
    const head = queueRows.value.find((row) => !row.battle && row.action === currentCode.value)
    const batch = Number(head?.times) || 0
    const batchLeft = batch > 0 ? Math.max(0, batch - (Number(head?.done) || 0)) : 0
    const inputs = currentAction.value?.inputs || []
    const material = inputs.length ? ingredientRuns(inputs, inventory.value) : 0
    return { head, batchLeft, material }
  })
  const currentTimer = computed(() => {
    if (currentAction.value) {
      if (currentMaterialsOut.value) return null
      const { batchLeft, material } = actionLimits.value
      return workTiming(
        anchorAt.value,
        currentPerMs.value,
        state.value.player.progressMs,
        Math.min(batchLeft || Infinity, material || Infinity),
      )
    }
    return serviceTiming(anchorAt.value, serviceJob.value)
  })
  const currentCostText = computed(() => {
    const job = serviceJob.value
    if (job && job.perMs * job.qty >= 60000) {
      const left = serviceProgress.value.remainingMs
      return left > 0 ? etaText(left) : t('games.homestead.prepStatus.toFinish')
    }
    const ms = currentAction.value ? currentPerMs.value : job?.perMs
    return ms >= 60000 ? durationText(ms) : t('games.homestead.village.cost', { n: perText(ms) })
  })
  const currentRunsText = computed(() => {
    if (currentAction.value) {
      const { head, batchLeft, material } = actionLimits.value
      const remaining =
        batchLeft && (!material || batchLeft <= material)
          ? t('games.homestead.runs.batch', { n: batchLeft })
          : material > 0
            ? t('games.homestead.runs.material', { n: material })
            : ''
      // 更新前入队的餐饮工单继续显示成品和当前工序。
      return head?.foodOrder
        ? [head.name, remaining].filter(Boolean).join(' · ')
        : remaining || (head && !head.times ? t('games.homestead.queue.endless') : '')
    }
    if (serviceJob.value) {
      const left = Math.max(0, serviceProgress.value.qty - serviceProgress.value.done)
      return left > 0 ? t('games.homestead.runs.batch', { n: left }) : ''
    }
    return ''
  })

  // ---------- 物品栏 ----------
  const market = computed(() => state.value?.market || { quota: 0, orders: [] })
  const marketOrderMap = computed(() => {
    const out = {}
    for (const order of market.value.orders || []) out[order.code] = order
    return out
  })
  const marketBonusPercent = computed(() => Math.round((Number(market.value.bonusBp) || 0) / 100) - 100)
  const marketOrders = computed(() =>
    (market.value.orders || []).map((order) => ({
      code: order.code,
      name: itemName(order.code),
      price: Number(order.price) || 0,
      remaining: Number(order.remaining) || 0,
    })),
  )
  /** 换货倒计时:以服务端 serverNow 为锚,本地只补流逝(和进度条同一套口径) */
  const marketResetText = computed(() => {
    const resetAt = Number(market.value.resetAt) || 0
    const serverNow = Number(state.value?.serverNow) || 0
    if (!resetAt || !serverNow) return ''
    const left = resetAt - serverNow - elapsedMs.value
    if (left <= 0) return t('games.homestead.market.soon')
    const hours = Math.floor(left / 3600000)
    const minutes = Math.floor((left % 3600000) / 60000)
    return hours > 0
      ? t('games.homestead.market.resetHours', { h: hours, m: minutes })
      : t('games.homestead.market.resetMinutes', { m: Math.max(1, minutes) })
  })

  // ---------- 大集(多个主题集市按「逢几开集」轮换,每个集市货单和随机价格独立) ----------
  const bazaar = computed(() => state.value?.bazaar || { markets: [], resetAt: 0 })
  const bazaarOfferView = (offer) => {
    const isGear = offer.kind === 'GEAR'
    const def = isGear ? gearMap.value[offer.itemCode] : itemMap.value[offer.itemCode]
    const rarity = offer.quality ? rarityMap.value[offer.quality] : null
    const qty = Math.max(1, Number(offer.maxQty) || 1)
    const price = Number(offer.price) || 0
    return {
      ...offer,
      kind: offer.kind,
      itemCode: offer.itemCode,
      quality: offer.quality || '',
      qualityName: rarity ? pickName(rarity, locale.value) : '',
      name: pickName(def || {}, locale.value) || offer.itemCode,
      price,
      basePrice: Number(offer.basePrice) || 0,
      maxQty: qty,
      affordable: price > 0 ? Math.min(qty, Math.floor(coins.value / price)) : qty,
    }
  }
  const bazaarText = (marketId, field) => {
    const key = `games.homestead.bazaar.markets.${marketId}.${field}`
    return te(key) ? t(key) : ''
  }
  const bazaarMarkets = computed(() =>
    (bazaar.value.markets || []).map((market) => {
      const id = market.id
      const offers = (market.offers || []).map(bazaarOfferView)
      return {
        ...market,
        id,
        theme: String(market.theme || id || '').toLowerCase(),
        days: Array.isArray(market.days) ? market.days.map(Number) : [],
        open: !!market.open,
        nextOpenInDays: Math.max(0, Number(market.nextOpenInDays) || 0),
        name: bazaarText(id, 'name') || id,
        schedule: bazaarText(id, 'schedule'),
        desc: bazaarText(id, 'desc'),
        offers,
      }
    }),
  )
  const bazaarOffers = computed(() => bazaarMarkets.value.filter((market) => market.open).flatMap((market) => market.offers))
  const bazaarResetText = computed(() => {
    const resetAt = Number(bazaar.value.resetAt) || 0
    const serverNow = Number(state.value?.serverNow) || 0
    if (!resetAt || !serverNow) return ''
    const left = resetAt - serverNow - elapsedMs.value
    if (left <= 0) return t('games.homestead.bazaar.resetSoon')
    const hours = Math.floor(left / 3600000)
    const minutes = Math.floor((left % 3600000) / 60000)
    return hours > 0
      ? t('games.homestead.bazaar.resetHours', { h: hours, m: minutes })
      : t('games.homestead.bazaar.resetMinutes', { m: Math.max(1, minutes) })
  })

  /** 加成效果文案(工具/装备/场地/词缀/套装共用):基点转百分比,带目标时前置「采集·」或技能名 */
  const targetLabel = (target) => {
    if (PROFESSION_CODES.includes(target)) return skillName(target)
    if (skillMap.value[target]) return pickName(skillMap.value[target], locale.value)
    const key = 'games.homestead.effectTarget.' + target
    return te(key) ? t(key) : target
  }
  const buffDescription = (buff, carryable = true) => mealDescription(buff, t, targetLabel, false, carryable)
  const packLabel = (bag) => t('games.homestead.meal.pack', { bag: t('games.homestead.carry.' + (bag === 'DRINK' ? 'skin' : 'box')) })
  function workBrief(def, product, inputs) {
    if (def.zone || def.gatherAll) return t('games.homestead.workCard.random')
    const desc = pickDesc(product || def, locale.value)
    if (desc) return desc
    const uses = productUses(product?.code, guideIndex.value).map(itemName)
    const main = inputs[0]?.item
    if (product?.code?.startsWith('POLISHED_LENS_') && main) return t('games.homestead.workCard.lens', { name: itemName(main) })
    if (product?.buff && main) {
      const kind = ['FOOD', 'DRINK'].includes(product.category) ? product.category : 'BOOSTER'
      return t('games.homestead.workCard.made' + kind, { name: itemName(main) })
    }
    if (uses.length) return t('games.homestead.workCard.usedFor', { names: uses.join(listSep.value) })
    if (product?.protectionMaterial) return t('games.homestead.workCard.protection')
    if (main) return t('games.homestead.workCard.made', { name: itemName(main) })
    return t('games.homestead.workCard.source', { name: skillName(def.skill) })
  }
  const effectText = (effect) => formatGearEffect(effect, t, te, targetLabel)
  const effectsText = (list) => (list || []).map(effectText).filter(Boolean).join(listSep.value)
  /** 详情弹窗图标:装备/工具有拼贴图,物品有材料图,都没有时退回品类符号 */
  const GUIDE_GLYPHS = {
    MATERIAL: '📦',
    PRODUCT: '🧺',
    FOOD: '🍲',
    DRINK: '🍵',
    RARE: '💎',
    SUPPLY: '🎒',
    BOOSTER: '🧪',
    REPAIR: '🔧',
    BOOK: '📖',
    TOOL: '🛠️',
    GEAR: '🛡️',
  }
  const guideGlyph = (code = '', category = '') => {
    if (code.startsWith('GEM_')) return '💎'
    if (code.startsWith('ESSENCE_')) return '✨'
    return GUIDE_GLYPHS[category] || '📦'
  }
  /**
   * 工具效果实际数值:与 HomesteadBonus 同口径,按「当前阶 − min_tier + 1」线性叠加,
   * 再乘强化倍率(multiplierBp);还没到起始阶的只报解锁阶数,免得把未生效的数值当现值。
   */
  const toolEffectLines = (tool, tier, multiplierBp = 10000, showLocked = true) => {
    const shown = Math.max(1, Number(tier) || 0)
    return (tool.effects || [])
      .map((effect) => {
        const minTier = Number(effect.minTier) || 1
        if (shown < minTier) return showLocked ? t('games.homestead.guide.toolEffectLocked', { text: effectText(effect), n: minTier }) : ''
        const bp = Math.floor(((Number(effect.bp) || 0) * (shown - minTier + 1) * multiplierBp) / 10000)
        return effectText({ ...effect, bp })
      })
      .filter(Boolean)
  }
  /** 宝石:内容表一份、按 code 索引;战斗族走属性目录文本,工作族复用装备效果文案 */
  const gemMap = computed(() => Object.fromEntries((content.value?.gems || []).map((gem) => [gem.code, gem])))
  const gemEffectText = (gem) =>
    ((gem && gem.effects) || [])
      .map((effect) => (gem.combat ? `${t(statKey(effect.kind))} +${Number(effect.bp) || 0}` : effectText(effect)))
      .filter(Boolean)
      .join(listSep.value)

  const guideIndex = computed(() => itemRoutes(content.value))
  const bookSources = computed(() => {
    const sources = skillBookSources(content.value)
    return Object.fromEntries(
      Object.entries(sources).map(([book, entries]) => [
        book,
        entries.map(({ region, def, target, ppm }) => ({
          text: [region && pickName(region, locale.value), pickName(def, locale.value), ppm / 10000 + '%'].filter(Boolean).join(' · '),
          target,
        })),
      ]),
    )
  })
  const gatherMinimum = computed(() =>
    Object.fromEntries((state.value?.skills || []).filter((s) => s.gatherMinimumRuns).map((s) => [s.code, s.gatherMinimumRuns])),
  )
  function planMaterials(inputs, runs = 1, before = state.value?.player?.queueStock, shares = 1) {
    const plan = plannedMaterials(
      inputs,
      runs,
      inventory.value,
      guideIndex.value,
      (def) => (content.value?.production && retiredSkills.has(def.skill) ? 'HIDDEN' : stateOfAction(def)),
      gatherMinimum.value,
      queueRows.value,
      before,
      shares,
    )
    return {
      ...plan,
      bill: plan.bill.map((row) => ({ ...row, name: itemName(row.item) })),
      steps: plan.steps.map((step) => {
        const def = step.action
        return {
          ...step,
          name: itemName(step.item),
          skillName: def ? skillName(def.skill) : '',
          workName: def ? pickName(def, locale.value) : '',
          gate:
            step.state === 'LOCKED'
              ? t('games.homestead.materialsPlan.goLevel', { skill: skillName(def.skill), n: def.level })
              : step.state === 'BUILDING'
                ? t('games.homestead.actionBuilding', {
                    name: pickName(buildingMap.value[def.requireBuilding], locale.value),
                    n: def.requireBuildingLevel,
                  })
                : '',
        }
      }),
    }
  }
  const planWork = (code, runs, before) => {
    const def = actionMap.value[code]
    const shares = Math.max(1, Number(gatherMinimum.value[def?.skill]?.[def?.level]) || 1)
    return planMaterials(def?.inputs, runs, before, shares)
  }
  const inspection = ref(null)
  /** 全量图鉴条目:内容表 + 持有状态,页面图鉴页签与物品栏共用这份 */
  const codex = computed(() => codexEntries(content.value, state.value))
  /** 跳转目标:技能进工作页的对应技能,物品就地换一份详情 */
  const skillTarget = (code) => (code ? { type: 'skill', code } : null)
  /** 制造材料分组:点每一件都能打开它自己的详情 */
  const materialGroup = (materials) => {
    const rows = (materials || [])
      .map((one) => ({ code: one.item, name: itemName(one.item), qty: Number(one.qty) || 0 }))
      .filter((row) => row.code)
    return rows.length ? [{ label: t('games.homestead.guide.materials'), rows }] : []
  }
  /** 工具详情:来源是「哪个工坊制造升阶」,用途是「给哪门技能用」,效果按当前阶与强化倍率算实值 */
  const toolGuide = (tool) => {
    const tier = tierByTool.value[tool.code] || 0
    const steps = tool.steps || []
    const step = steps[Math.max(tier - 1, 0)]
    const owned = (state.value?.tools || []).find((one) => one.code === tool.code) || {}
    const enhance = Number(owned.enhance) || 0
    const multiplierBp = 10000 + (enhanceMeta.value.levels[enhance - 1]?.bonusBp || 0)
    const effectLines = toolEffectLines(tool, tier, multiplierBp)
    const enhanceNote =
      enhance > 0 && tier > 0
        ? t('games.homestead.guide.toolEnhanceNote', { n: enhance, x: Number((multiplierBp / 10000).toFixed(2)) })
        : ''
    const skillLine = t('games.homestead.codex.toolSkill', { skill: skillName(tool.skill) })
    return {
      code: tool.code,
      icon: '🛠️',
      name: toolName(tool, tier),
      nameEn: tool.nameEn || '',
      kind: 'TOOL',
      category: 'TOOL',
      desc: pickDesc(tool, locale.value),
      owned: tier > 0 ? t('games.homestead.codex.ownedTool', { n: tier }) : t('games.homestead.codex.notOwned'),
      meta: [
        {
          label: t('games.homestead.compareGear.tier'),
          value: tier > 0 ? t('games.homestead.guide.toolTierValue', { n: tier }) : t('games.homestead.codex.notOwned'),
        },
        { label: t('games.homestead.guide.price'), value: t('games.homestead.guide.noPrice') },
      ],
      // 悬停浮卡只放最直观的效果与归属,完整来源/用途留给点击详情
      hoverStats: [
        ...effectLines,
        ...craftEffectLines(owned.craftSpec, t, te).map((effect) => t('games.homestead.prepStatus.onlyBonus', { effect })),
        skillLine,
        enhanceNote,
      ].filter(Boolean),
      sources: [
        {
          text: t('games.homestead.codex.toolSource', { skill: skillName(tool.craftSkill) }),
          target: guideTarget({ kind: 'tool', def: tool }),
        },
      ],
      uses: [
        { text: t('games.homestead.codex.toolUse', { skill: skillName(tool.skill) }), target: skillTarget(tool.skill) },
        { text: t('games.homestead.guide.enhance'), target: guideTarget({ kind: 'enhance' }) },
      ],
      related: materialGroup(step?.materials),
    }
  }
  /** 装备详情:部位/套装/战力/效果在前,来源区分制造与掉落,用途给强化、分解与卖出 */
  const gearGuide = (gear) => {
    const bag = tiersForBag(gear.slot)
    const owned = ownedByCode.value[gear.code] || 0
    const bestSell = gearBestSell.value[gear.code] || 0
    const setName = gear.set ? pickName(setMap.value[gear.set], locale.value) : ''
    const craftSkill = gear.craftSkill || gear.craft?.skill
    const attr = attrLines(gear.stats)
    const powerLine = bag ? null : { code: 'powerBp', text: t('games.homestead.codex.gearPower', { n: Number(gear.power) || 0 }) }
    const effectLines = (gear.effects || []).map(effectText)
    return {
      code: gear.code,
      icon: '🛡️',
      name: pickName(gear, locale.value),
      nameEn: gear.nameEn || '',
      kind: 'GEAR',
      category: 'GEAR',
      desc: pickDesc(gear, locale.value),
      owned: owned > 0 ? t('games.homestead.codex.ownedGear', { n: owned }) : t('games.homestead.codex.notOwned'),
      meta: [
        {
          label: t('games.homestead.prepStatus.requirement'),
          value: [
            craftSkill && skillName(craftSkill),
            t('games.homestead.level', { n: Number(gear.requireLevel) || 1 }),
            gear.band > 1 && 'T' + gear.band + ' ' + bandName(gear.band),
          ]
            .filter(Boolean)
            .join(' '),
        },
        {
          label: t('games.homestead.guide.price'),
          value: bestSell > 0 ? t('games.homestead.guide.priceValue', { n: compact(bestSell) }) : t('games.homestead.guide.priceUnknown'),
        },
      ],
      equipment: { ...armament(gear), code: gear.code, stats: gear.stats, power: gear.power, slotName: weaponSlotName(gear), setName },
      hoverStats: [...attr, ...effectLines, powerLine].filter(Boolean),
      sources: equipmentSources(gear, content.value.equipment).map(({ key, target }) => ({
        text: t('games.homestead.' + key),
        target,
      })),
      uses: [
        {
          text: t(bag ? 'games.homestead.guide.ascend' : 'games.homestead.guide.enhance'),
          target: guideTarget({ kind: bag ? 'ascend' : 'enhance' }),
        },
        { text: t('games.homestead.guide.dismantle'), target: guideTarget({ kind: 'dismantle' }) },
        { text: t('games.homestead.guide.sellGear'), target: guideTarget({ kind: 'enhance' }) },
      ],
      related: materialGroup(gear.craft?.materials),
    }
  }
  /** 按物品码取详情:点击详情与悬停浮卡共用同一份数据 */
  const guideFor = (code) => {
    if (!code) return null
    if (!itemMap.value[code] && toolMap.value[code]) return toolGuide(toolMap.value[code])
    if (!itemMap.value[code] && gearMap.value[code]) return gearGuide(gearMap.value[code])
    const def = itemMap.value[code]
    if (!def) {
      const offhand = offhandRows.value.find((row) => row.code === code)
      if (offhand)
        return {
          code,
          name: offhand.name,
          icon: offhandIcon(code),
          kind: 'TOOL',
          category: 'TOOL',
          hoverStats: [offhand.bonusText],
          related: materialGroup(offhand.materials),
        }
      return walletRows.value.find((row) => row.code === code) || chestRows.value.find((row) => row.code === code) || null
    }
    const links = guideIndex.value[def.code] || { sources: [], uses: [] }
    /** 一行来源/用途:文本 + 可跳转目标(没有对应功能就只展示文字) */
    const line = (entry) => {
      const name = pickName(entry.def, locale.value)
      if (entry.kind === 'research') {
        return { text: t('games.homestead.workshop.study', { n: entry.level, name: bandName(entry.level) }), target: guideTarget(entry) }
      }
      if (entry.kind === 'ascendQuality') {
        const tiers = entry.tiers.map((tier) => 'T' + tier)
        const consecutive = entry.tiers.every((tier, index) => tier === entry.tiers[0] + index)
        const range = consecutive && tiers.length > 1 ? tiers[0] + '–' + tiers.at(-1) : tiers.join(listSep.value)
        return { text: t('games.homestead.guide.ascendQuality', { quality: name, tiers: range }), target: guideTarget(entry) }
      }
      if (entry.kind === 'essence') {
        return {
          text: [skillName(entry.skill), t('games.homestead.chain.essenceCount', { n: entry.actions.length })].join(' · '),
          target: guideTarget(entry),
        }
      }
      if (entry.kind === 'discovery') {
        const row = discoveryIndex.value.get(entry.key)
        const progress = row?.available
          ? t('games.homestead.growth.available')
          : row?.points && row.threshold > 0
            ? t('games.homestead.growth.progress', { n: Number(((row.points * 100) / row.threshold).toFixed(4)) })
            : ''
        return {
          text: [
            t('games.homestead.remake.discoveries'),
            skillName(entry.def.skill),
            name,
            t('games.homestead.level', { n: entry.level }),
            progress,
          ]
            .filter(Boolean)
            .join(' · '),
          target: guideTarget(entry),
        }
      }
      const label = t('games.homestead.guide.' + entry.kind)
      const trade = entry.kind === 'action' || entry.kind === 'rare' ? entry.def.skill : entry.def.craftSkill
      return {
        text: [label, trade && skillName(trade), name, entry.level ? t('games.homestead.level', { n: entry.level }) : '']
          .filter(Boolean)
          .join(' · '),
        target: guideTarget(entry),
      }
    }
    const uses = links.uses.map(line)
    const sources = links.sources.map(line)
    const crossing = content.value?.riverSources?.find((row) => row.material === def.code)
    if (crossing) {
      const target = { type: 'pane', code: 'RIVER', focus: crossing.code }
      sources.push({ text: t('games.homestead.tabRiver') + ' · ' + pickName(crossing, locale.value), target })
      uses.push({ text: pickName({ name: crossing.art, nameEn: crossing.artEn }, locale.value), target })
    }
    for (const map of content.value?.wildIndex || []) {
      const region = pickName(map, locale.value)
      for (const rival of map.foes) {
        const target = { type: 'wild', map: map.id, enemy: rival.id }
        if (rival.drop === def.code)
          sources.push({ text: t('games.homestead.wildLink.hunt', { region, foe: pickName(rival, locale.value) }), target })
        if (rival.refine.cost[def.code] || rival.refine.reward[def.code]) {
          const text = t('games.homestead.wildLink.refine', { region, drop: itemName(rival.drop) })
          ;(rival.refine.cost[def.code] ? uses : sources).push({ text, target })
        }
      }
    }
    for (const meal of content.value?.wildMeals || []) {
      if (meal.cost[def.code])
        uses.push({
          text: t('games.homestead.wildLink.meal', { name: pickName(meal, locale.value) }),
          target: { type: 'wild', style: meal.code },
        })
    }
    if (def.serviceSkill) {
      const pane = ['CONVERT', 'TRADE', 'ENHANCE'].includes(def.serviceSkill) ? def.serviceSkill : 'BAG'
      sources.push({
        text: t('games.homestead.services.findSource', { skill: skillName(def.serviceSkill), interval: def.interval }),
        target: { type: 'pane', code: pane },
      })
      uses.push({ text: t('games.homestead.services.findUse.' + def.serviceSkill), target: { type: 'pane', code: pane } })
    }
    const stats = []
    if (def.buff) stats.push(buffDescription(def.buff, def.carry))
    if (Number(def.expectedHours) > 0 && links.sources.some((row) => row.kind !== 'dungeon' && row.kind !== 'battle'))
      sources.push({ text: t('games.homestead.guide.rareExpected', { hours: def.expectedHours }) })
    if (def.buff && def.buff.kind !== 'RESTORE_MP' && def.category !== 'REPAIR') {
      uses.push({ text: t('games.homestead.guide.eatBuff'), target: { type: 'pane', code: 'BAG' } })
    }
    if (def.carry) uses.push({ text: packLabel(def.category), target: { type: 'carry', code: def.category, item: def.code } })
    for (const link of content.value?.trailUses?.[def.code] || []) {
      uses.push({
        text: t('games.homestead.trailLink.' + link.tab, { skill: skillName(link.skill), n: link.step, qty: link.quantity }),
        target: { type: 'trail', ...link },
      })
    }
    if (def.category === 'BOOK') {
      sources.push(...(bookSources.value[def.code] || []))
      const skill = [
        ...(combatSkills.value?.passives || []),
        ...(combatSkills.value?.schools || []).flatMap((group) => group.skills || []),
      ].find((row) => row.book === def.code)
      uses.push({
        text: t(skill?.learned ? 'games.homestead.battle.skillBoard.detail' : 'games.homestead.guide.learnBook'),
        target: { type: 'pane', code: 'SKILLS', focus: skill?.code },
      })
    }
    const extra = [
      [enhanceMeta.value.repairItem, 'repair', 'GEAR'],
      [enhanceMeta.value.charmItem, 'protect', 'GEAR'],
      [enhanceMeta.value.ascendItem, 'ascend', 'GEAR'],
      [content.value?.rerollItem, 'reroll', 'GEAR'],
      [costMeta.value.refineItem, 'refine', 'GEAR'],
      [costMeta.value.crownToolItem, 'crown', 'GEAR'],
      [costMeta.value.crownSetItem, 'crown', 'GEAR'],
      ['RARE_SHARD', 'exchange', 'QUEST'],
    ]
    for (const [itemCode, key, pane] of extra) {
      if (itemCode === def.code) uses.push({ text: t('games.homestead.guide.' + key), target: { type: 'pane', code: pane } })
    }
    if (def.code === 'TASK_CRYSTAL') {
      uses.push({ text: t('games.homestead.quest.taskGear'), target: { type: 'pane', code: 'QUEST' } })
    }
    if (['RARE_SHARD', 'TASK_CRYSTAL'].includes(def.code))
      sources.push({ text: t('games.homestead.guide.quest'), target: { type: 'pane', code: 'QUEST' } })
    if (def.code === enhanceMeta.value.repairItem)
      sources.unshift({ text: t('games.homestead.guide.battle'), target: { type: 'pane', code: 'DUNGEON' } })
    const related = []
    if (def.swapPool?.length) {
      related.push({
        label: t('games.homestead.guide.swapPool'),
        rows: def.swapPool.map((one) => ({ code: one, name: itemName(one) })),
      })
    }
    if (def.redeemTargets?.length) {
      related.push({
        label: t('games.homestead.guide.redeemTargets'),
        rows: def.redeemTargets.map((one) => ({ code: one, name: itemName(one) })),
      })
    }
    const qty = inventory.value[def.code] || 0
    const price = sellCoinsWithBonus(def.sellPrice || 0, bonus.value.sellBonusBp, bonus.value.sellCarryBp)
    const meta = []
    const tier = Number(def.tier) || 0
    if (tier > 0) meta.push({ label: t('games.homestead.compareGear.tier'), value: 'T' + tier })
    // 物品稀有档写作 RARE/EPIC/LEGEND,装备品质码是 RARE/EPIC/LEGENDARY,展示统一取品质名
    const rarityName = rarityNameOf(def.rarity === 'LEGEND' ? 'LEGENDARY' : def.rarity)
    if (rarityName) meta.push({ label: t('games.homestead.guide.rarity'), value: rarityName })
    meta.push({
      label: t('games.homestead.guide.price'),
      value: price > 0 ? t('games.homestead.guide.priceValue', { n: compact(price) }) : t('games.homestead.guide.noPrice'),
    })
    const dedupe = (rows) => rows.filter((row, index) => rows.findIndex((one) => one.text === row.text) === index)
    // 材料/食材这类物品内容表里没有单独的描述,按品类给一句通用说明,保证详情四段齐全
    const descKey = 'games.homestead.guide.itemDesc.' + def.category
    return {
      code: def.code,
      icon: guideGlyph(def.code, def.category),
      name: itemName(def.code),
      nameEn: def.nameEn || '',
      kind: 'ITEM',
      tier,
      qty,
      price,
      rarityName,
      category: def.category,
      desc:
        pickDesc(def, locale.value) ||
        (def.category === 'PRODUCT' && !price ? t('games.homestead.materialsPlan.notSold') : te(descKey) ? t(descKey) : ''),
      owned: qty > 0 ? t('games.homestead.codex.ownedQty', { n: qty }) : '',
      meta,
      bonusText: stats.join(listSep.value),
      bonusIcon:
        EFFECT_STATS[def.buff?.kind] ||
        { HEAL: 'HP', RESTORE_MP: 'MP', REGEN_HP: 'HP_REGEN', REGEN_MP: 'MP_REGEN', RARE_GUARANTEE: 'rareBp' }[def.buff?.kind],
      hoverStats: stats,
      sources: dedupe(sources),
      uses: dedupe(uses),
      related,
    }
  }
  // 详情只保存定位信息，每次对账后重新取当前实例、工具阶位与库存。
  const guide = computed(() => {
    const current = inspection.value
    if (!current) return null
    const { code, id } = current
    const base = guideFor(code)
    if (!base) return null
    if (base.kind === 'TOOL') {
      const tool = toolRows.value.find((row) => row.code === code)
      const offhand = !tool && offhandRows.value.find((row) => row.code === code)
      const row = tool || offhand
      if (!row) return null
      const skill = tool?.skill || offhand?.trade
      return {
        ...base,
        tool: row,
        tier: tool?.tier || offhand?.rank,
        enhance: tool?.enhance,
        skill,
        skillName: skillName(skill),
        wornSlot: row.wornSlot,
        slotName: t(tool ? 'games.homestead.hands.main' : 'games.homestead.slot.OFF_HAND'),
        bonuses: tool ? tool.bonusRows : offhandBonusRows(code, offhand.bonusBp),
        materials: tool?.craftSpec?.selections,
      }
    }
    if (base.kind === 'GEAR') {
      const def = gearMap.value[code]
      const instances = gearInstRows.value.filter((piece) => piece.code === code)
      const piece = instances.find((row) => row.id === id)
      // 卖出、合并、分解后禁止改指同蓝本的另一件。
      if (id != null && !piece) return null
      const equipment = piece || base.equipment
      const spec = piece?.craftSpec
      const active = spec?.stances?.[spec.stance] || spec
      const gems = (piece?.gems || []).flatMap((slot) => (slot.combat ? [] : gemMap.value[slot.code]?.effects || []))
      const skill = def.line || def.skill
      return {
        ...base,
        equipment,
        piece,
        instances: current.choose ? instances : [],
        skill,
        skillName: skillName(skill),
        tier: piece?.carryTier || piece?.tier || def.band,
        enhance: piece?.enhance,
        slotName: equipment.slotName,
        wornSlot: piece?.wornSlot,
        bonuses: gearBonusRows(piece?.workEffects || def.effects, spec, gems, skill),
        materials: active?.selections,
        bonusText: !piece?.attrsText && piece?.combatAffixText,
        trail: piece?.wornSlot && /^TRAIL_([A-Z]+)_(?:A|B|PAIR)$/.exec(piece.code)?.[1],
      }
    }
    if (base.kind === 'ITEM') {
      const item = bagGroups.value.flatMap((group) => group.rows).find((row) => row.code === code && row.qty > 0)
      if (current.bag) {
        const bag = carryBags.value.find((row) => row.bag === current.bag)
        const carried = bag?.slots.find((slot) => slot.code === code)
        if (!carried) return null
        return {
          ...base,
          bag,
          carried,
          qty: carried.qty,
          slotName: bag.label,
          bonusText: carried.buffText,
          price: 0,
          canAdd: bag.cap && !!item,
        }
      }
      const gem = gemMap.value[code]
      return { ...base, item, price: item?.price ?? base.price, bonusText: gem ? gemEffectText(gem) : base.bonusText }
    }
    return base
  })
  const serviceFinds = computed(() => {
    const skill = pane.value === 'WORK' ? activeSkill.value : pane.value
    return (content.value?.items || []).filter((item) => item.serviceSkill === skill)
  })
  const inspectItem = (input) => {
    if (!input) return
    const code = typeof input === 'string' ? input : input.code
    inspection.value = inspectionFor(input, gearMap.value[code] ? gearInstRows.value : [])
  }
  const bagGroups = computed(() =>
    BAG_CATEGORIES.map((category) => ({
      category,
      rows: (state.value?.items || [])
        .filter((row) => (itemMap.value[row.code]?.category || 'MATERIAL') === category)
        .map((row) => {
          const def = itemMap.value[row.code] || {}
          const order = marketOrderMap.value[row.code]
          const boosted = !!order && Number(order.remaining) > 0
          const buff = def.buff
          return {
            code: row.code,
            name: pickName(def, locale.value),
            qty: Number(row.qty) || 0,
            // 赶集日额度内显示溢价,再叠上卖价加成(实际入账仍以服务端返回为准)
            price: sellCoinsWithBonus((boosted ? order.price : def.sellPrice) || 0, bonus.value.sellBonusBp, bonus.value.sellCarryBp),
            basePrice: def.sellPrice || 0,
            kitchenPrice: def.kitchenPrice || 0,
            sellBonusBp: bonus.value.sellBonusBp,
            sellCarryBp: bonus.value.sellCarryBp,
            bargainPremiumBp: bonus.value.bargainPremiumBp,
            bargainSaveBp: bonus.value.bargainSaveBp,
            boosted,
            tier: def.tier || 0,
            spare: state.value?.player?.queueSpare?.[row.code],
            tailQty: state.value?.player?.queueStock != null ? (state.value.player.queueStock[row.code] ?? row.qty) : null,
            tailCoins: state.value?.player?.queueCoins,
            tradeLevel: levelOf('TRADE'),
            swapLevel: content.value?.tierLevels?.[Math.max(1, def.tier || 1) - 1] || 1,
            swapFee: def.swapFee || 0,
            swapNames: (def.swapPool || []).map(itemName),
            directedSwap: (def.directedSwap || []).map((offer) => ({ ...offer, name: itemName(offer.targetItemCode) })),
            conversionRateBp: row.conversionRateBp,
            bargainRateBp: row.bargainRateBp,
            buff,
            consumable: !!buff && buff.kind !== 'RESTORE_MP' && def.category !== 'REPAIR',
            packLabel: def.carry ? packLabel(def.category) : '',
            category: def.category,
            serviceSkill: def.serviceSkill,
            redeemTargets: (def.redeemTargets || []).map((code) => ({ code, name: itemName(code) })),
            buffText: buff ? buffDescription(buff, def.carry) : '',
          }
        }),
    })).filter((group) => group.rows.length > 0),
  )
  const itemKinds = computed(() => bagGroups.value.reduce((sum, group) => sum + group.rows.length, 0))
  const protectionOptions = computed(() =>
    (state.value?.items || [])
      .map(({ code, qty }) => ({ code, qty, tier: itemMap.value[code]?.tier, name: itemName(code) }))
      .filter((row) => row.tier > 0 && itemMap.value[row.code].protectionMaterial)
      .sort((left, right) => right.tier - left.tier),
  )
  const protectionRules = computed(() => content.value?.protection)

  // ---------- 随身行囊 ----------
  const carryTiers = computed(() => (content.value?.carryTiers || []).map((row) => ({ ...row, qualityName: rarityNameOf(row.quality) })))
  const tiersForBag = (slot) => (slot === 'BOX' || slot === 'SKIN' ? carryTiers.value : null)
  /** 两袋(食盒/水囊)的容量、增幅与格内物品;名字与增幅文案在这里拼好,组件只管排版 */
  const carryBags = computed(() =>
    (state.value?.carry?.bags || []).map((bag) => {
      const code = bag.bag === 'DRINK' ? 'WATER_SKIN' : 'LUNCHBOX'
      const label = t('games.homestead.carry.' + (bag.bag === 'DRINK' ? 'skin' : 'box'))
      const cap = Number(bag.cap) || 0
      const owned = !!ownedByCode.value[code]
      return {
        bag: bag.bag,
        owned,
        code,
        workshop: gearMap.value[code]?.craftSkill,
        label,
        cap,
        tier: bag.tier,
        gearId: bag.gearId,
        enhance: Number(instById.value[bag.gearId]?.enhance) || 0,
        status: cap ? '' : t(owned ? 'games.homestead.carry.unequipped' : 'games.homestead.carry.uncrafted'),
        hint: cap
          ? ''
          : t(owned ? 'games.homestead.carry.needEquip' : 'games.homestead.carry.needCraft', {
              bag: label,
              skill: skillName(gearMap.value[code]?.craftSkill),
            }),
        bonusText:
          Number(bag.bonusBp) > 0
            ? t(bag.bag === 'FOOD' ? 'games.homestead.carry.foodBonus' : 'games.homestead.carry.drinkBonus', {
                p: bpToPercent(bag.bonusBp),
              })
            : '',
        slots: (bag.slots || []).map((slot) => {
          const buff = itemMap.value[slot.code]?.buff
          return {
            slot: Number(slot.slot) || 0,
            code: slot.code,
            qty: Number(slot.qty) || 0,
            name: itemName(slot.code),
            kind: buff?.kind,
            buffText: buffDescription(carriedMeal(buff, bag.bonusBp)),
          }
        }),
      }
    }),
  )
  /** 能往行囊里装的:内容表标了 carry 的随身物(食盒只吃食、水囊只饮品) */
  const carryables = computed(() =>
    (state.value?.items || [])
      .filter((row) => itemMap.value[row.code]?.carry)
      .map((row) => ({
        code: row.code,
        name: itemName(row.code),
        category: itemMap.value[row.code]?.category || '',
        buffText: buffDescription(
          carriedMeal(
            itemMap.value[row.code]?.buff,
            state.value?.carry?.bags?.find((bag) => bag.bag === itemMap.value[row.code]?.category)?.bonusBp,
          ),
        ),
        qty: Number(row.qty) || 0,
      })),
  )
  /** 本次请求结算时自动续用了几份(服务端只在动作进行中返回非零) */
  const carryAutoText = computed(() => {
    const used = state.value?.carry?.autoUsed || {}
    const parts = ['FOOD', 'DRINK']
      .filter((bag) => Number(used[bag]) > 0)
      .map((bag) => `${t('games.homestead.carry.' + (bag === 'DRINK' ? 'skin' : 'box'))} ×${Number(used[bag])}`)
    return parts.length ? t('games.homestead.carry.autoUsed', { list: parts.join(listSep.value) }) : ''
  })

  // ---------- 工具 ----------
  /** 花费文案 + 缺口文案(工具/装备/场地共用) */
  function costTextOf(step) {
    if (!step) return ''
    const mats = ingredientBill(step.materials, inventory.value).map((need) => `${itemName(need.item)} ×${need.qty}`)
    return mats.length
      ? t('games.homestead.costItems', { coins: compact(step.coins), items: mats.join(listSep.value) })
      : t('games.homestead.costCoins', { coins: compact(step.coins) })
  }
  function alternateCost(recipe, allowed) {
    const find = recipe?.find || recipe?.materials?.at(-1)?.item
    if (!find || !inventory.value[find]) return null
    return { text: costTextOf(recipe), name: itemName(find), ok: allowed && costGap(recipe, coins.value, inventory.value).ok }
  }
  function lackTextOf(gap) {
    const rows = []
    if (gap.missingCoins > 0) rows.push(`${t('games.homestead.coins')} ×${compact(gap.missingCoins)}`)
    for (const need of gap.missingItems || []) {
      rows.push(`${itemName(need.item)} ×${need.qty - (inventory.value[need.item] || 0)}`)
    }
    return rows.join(listSep.value)
  }

  /** 工具面板:一门技能只有一件工具,按当前技能取(不再按动作逐个列) */
  function projectText(kind, target) {
    const project = state.value?.player?.projects?.find((row) => row.kind === kind && row.target === String(target))
    if (!project) return ''
    const minutes = Math.max(0, Math.ceil((project.finishAt - project.startedAt) / 60000))
    const duration = t('games.homestead.workshop.projectTime', {
      days: Math.floor(minutes / 1440),
      hours: Math.floor((minutes % 1440) / 60),
      minutes: minutes % 60,
    })
    return duration + ' · ' + t('games.homestead.yard.finishAt', { date: new Date(project.finishAt).toLocaleString(locale.value) })
  }
  const research = computed(() => {
    const player = state.value?.player || {}
    const next = player.research
    const gap = costGap(next, coins.value, inventory.value)
    const tier = player.gearCraftTier || 1
    const project = player.projects?.find((row) => row.kind === 'RESEARCH' && row.target === 'GEAR')
    const upcoming = (content.value?.researchCosts || []).filter((row) => row.tier > tier)
    const costs = next ? [next, ...upcoming.filter((row) => row.tier > next.tier)] : []
    const owned = (state.value?.gear || []).map((row) => gearMap.value[row.code]).filter(Boolean)
    return {
      tier,
      next,
      stages: costs.map((cost) => ({
        ...cost,
        owned: owned.filter((row) => row.band === cost.tier).map((row) => pickName(row, locale.value)),
      })),
      finishAt: project?.finishAt,
      pending: project
        ? t('games.homestead.prepStatus.studyFinish', { date: new Date(project.finishAt).toLocaleString(locale.value) })
        : '',
      lackText: lackTextOf(gap),
      ok: !!next && gap.ok,
    }
  })
  async function researchGear(tier) {
    const current = research.value.next
    if (!current || current.tier !== tier || research.value.pending || !research.value.ok) return null
    if (
      !(await confirmWork(
        t('games.homestead.prepStatus.studyAsk', { coins: current.coins.toLocaleString(), days: current.days }),
        t('games.homestead.workshop.study', { n: tier, name: bandName(tier) }),
        t('games.homestead.prepStatus.startStudy'),
      ))
    )
      return null
    return runOp((key) => homesteadApi.researchGear(tier, key))
  }
  const toolRows = computed(() =>
    (content.value?.tools || []).map((tool) => {
      const tier = tierByTool.value[tool.code] || 0
      const row = (state.value?.tools || []).find((one) => one.code === tool.code) || {}
      const steps = tool.steps || []
      const step = row.nextCost ? { ...steps[tier], ...row.nextCost } : steps[tier] || null
      const gap = costGap(step, coins.value, inventory.value)
      const levelOk = levelOf(tool.craftSkill) >= (step?.requireLevel || tool.requireLevel || 1)
      const siteOk = buildingLevel(step?.workshop) >= (step?.workshopLevel || 0)
      const pending = projectText('TOOL', tool.code) || servicePendingText('TOOL', tool.code)
      const enhance = Number(row.enhance) || 0
      const wornLevel = Number(row.wornLevel) || 0
      const wornDown = Math.max(0, wornLevel - enhance)
      const rate = Number(row.enhanceRate) || 0
      const maxEnhance = (enhanceMeta.value.levels || []).length
      const repairCost = wornDown > 0 ? repairCostOf(enhance) : 0
      // 保养件(磨刀石/护具油/炉膛灰):有库存时修具优先消耗它,修掉 1 级并挂 30 分钟磨损守卫
      const maintainItem = row.maintainItem || ''
      const maintainQty = Number(row.maintainQty) || 0
      // 下一阶的单件读条时长:优先服务端按本门手艺加成算好的表,内容表里的基准值只作兜底
      const perMs = craftMs('TOOL', tool.craftSkill, tier + 1) || Number(step?.perMs) || 0
      const multiplier = 10000 + (enhanceMeta.value.levels[enhance - 1]?.bonusBp || 0)
      const base = toolEffectLines(tool, tier, multiplier, false)
      const auxiliary = craftEffectLines(row.craftSpec, t, te)
      const bonusRows = toolBonusRows(tool.effects, tier, multiplier, row.craftSpec, row.crowned ? crownMeta.value.toolSpeedBp : 0)
      const currentEffect = [...base, ...auxiliary].join(listSep.value)
      return {
        code: tool.code,
        skill: tool.skill,
        craftable: tool.craftable !== false,
        craftSkill: tool.craftSkill,
        skillName: skillName(tool.skill),
        name: toolName(tool, tier),
        nextName: toolName(tool, Math.min(steps.length, tier + 1)),
        subText: pickDesc(tool, locale.value),
        craftSpec: row.craftSpec,
        bonusRows,
        tier,
        max: steps.length,
        maxed: gap.maxed,
        ok: gap.ok && levelOk && siteOk && !pending,
        alternate: alternateCost(step?.alternate, levelOk && siteOk && !pending),
        pending,
        days: step?.days,
        perMs,
        eta: perMs ? etaText(perMs) : step?.days != null ? t('games.homestead.workshop.days', { n: step.days }) : '',
        gate:
          !siteOk && step?.workshopLevel > 0
            ? t('games.homestead.workshop.siteGate', {
                name: pickName(buildingMap.value[step.workshop], locale.value),
                n: step.workshopLevel,
              })
            : '',
        skillGate: step
          ? t('games.homestead.workshop.siteGate', { name: skillName(tool.craftSkill), n: step.requireLevel || tool.requireLevel || 1 })
          : '',
        craftCost: step,
        lackText: lackTextOf(gap),
        levelOk,
        requireLevel: step?.requireLevel || Number(tool.requireLevel) || 1,
        effectText: currentEffect,
        currentEffect,
        baseEffect: base.join(listSep.value),
        nextEffect: toolEffectLines(tool, Math.min(steps.length, tier + 1), multiplier, false).join(listSep.value),
        enhance,
        maxEnhance,
        enhanceRate: rate,
        rateText: rate > 0 && enhance < maxEnhance ? t('games.homestead.enhance.rate', { p: rate / 100 }) : '',
        wornDown,
        wornText: wornDown > 0 ? t('games.homestead.enhance.worn', { n: enhance, was: wornLevel }) : '',
        canEnhance: tier > 0 && enhance < maxEnhance && costGap(enhanceMeta.value.levels[enhance], coins.value, inventory.value).ok,
        multiplierBp: 10000 + (enhanceMeta.value.levels[enhance - 1]?.bonusBp || 0),
        nextMultiplierBp: 10000 + (enhanceMeta.value.levels[Math.min(enhance, maxEnhance - 1)]?.bonusBp || 0),
        enhanceCost: enhanceMeta.value.levels[enhance],
        enhanceLackText: lackTextOf(costGap(enhanceMeta.value.levels[enhance], coins.value, inventory.value)),
        repairCost,
        maintainItem,
        maintainQty,
        canRepair: wornDown > 0 && repairCost > 0 && (maintainQty > 0 || repairStoneQty.value >= repairCost),
        repairHint:
          wornDown > 0
            ? maintainQty > 0
              ? t('games.homestead.enhance.repairMaintainHint', { name: itemName(maintainItem), n: maintainQty })
              : t('games.homestead.enhance.repairHint', { n: repairCost, have: repairStoneQty.value })
            : '',
        crowned: !!row.crowned,
        // 工具也是装备:穿在哪格('WEAPON'/'OFF_HAND'),没穿为空
        wornSlot: row.wornSlot || '',
        // 加冕:升到最高阶之后一次性投入,永久 +2% 速度并把磨损阈值翻倍
        canCrown: gap.maxed && !row.crowned,
        crownOk:
          gap.maxed &&
          !row.crowned &&
          coins.value >= crownMeta.value.toolCoins &&
          (inventory.value[crownMeta.value.toolItem] || 0) >= crownMeta.value.toolQty,
      }
    }),
  )

  // ---------- 装备 ----------
  const setsState = computed(() => state.value?.sets || [])
  const loadoutsState = computed(() => state.value?.loadouts || [])

  /** 手位穿着的工具(工具也是装备):纸娃娃与手位详情只展示真正穿在手上的那件 */
  const wornToolBySlot = computed(() => {
    const out = {}
    for (const tool of toolRows.value) {
      if (tool.wornSlot === 'WEAPON' && tool.tier > 0) {
        out.WEAPON = {
          code: tool.code,
          name: tool.name,
          icon: skillMap.value[tool.skill]?.icon || '🛠️',
          enhance: Number(tool.enhance) || 0,
          tier: tool.tier,
        }
      }
    }
    const off = offhandRows.value.find((row) => row.wornSlot === 'OFF_HAND' && row.rank > 0)
    if (off) {
      out.OFF_HAND = { code: off.code, name: off.name, icon: offhandIcon(off.code), bonusText: off.bonusText, rank: off.rank }
    }
    return out
  })

  const slotRows = computed(() =>
    (content.value?.gearSlots || []).map((slot) => {
      const gearId = wornBySlot.value[slot]
      const inst = gearId ? instById.value[gearId] : null
      const def = inst ? gearMap.value[inst.code] || {} : null
      return {
        code: slot,
        family: slotFamily(slot),
        name: slot === 'WEAPON' ? t('games.homestead.hands.main') : slotName(slot),
        active: state.value?.activeHand === slot,
        attackType: def?.attackType,
        twoHanded: def?.twoHanded,
        reserved: slot === 'OFF_HAND' && !!gearMap.value[instById.value[wornBySlot.value.WEAPON]?.code]?.twoHanded,
        // 工具就是装备:同一格只放武器或工具,穿了工具手位就不再显示武器
        tool: wornToolBySlot.value[slot] || null,
        gear: inst
          ? {
              id: inst.id,
              code: inst.code,
              name: pickName(def, locale.value),
              quality: inst.quality,
              enhance: Number(inst.enhance) || 0,
              power: Number(inst.power) || 0,
            }
          : null,
      }
    }),
  )

  const offhandRows = computed(() =>
    (state.value?.offhandTools || []).map((row) => ({
      ...row,
      name: t('games.homestead.hands.' + row.code),
      bonusText: t('games.homestead.hands.effect.' + row.code, { n: row.bonusBp / 100 }),
      recipeEffect: t('games.homestead.hands.effect.' + row.code, {
        n: row.nextBonusBp == null ? row.bonusBp / 100 : row.bonusBp / 100 + '% → +' + row.nextBonusBp / 100,
      }),
      pending: projectText('TOOL', row.code) || servicePendingText('HAND', row.code),
      gate: row.level
        ? [
            t('games.homestead.workshop.siteGate', { name: skillName(row.trade), n: row.level }),
            t('games.homestead.workshop.siteGate', { name: pickName(buildingMap.value[row.workshop], locale.value), n: row.workshopLevel }),
            row.perMs ? etaText(row.perMs) : t('games.homestead.workshop.days', { n: row.days }),
          ].join(' · ')
        : '',
      cost: row.materials ? costTextOf(row) : '',
    })),
  )
  const workHands = computed(() => {
    // 工具也是装备:纸娃娃只看穿在手上的那件,不再按当前技能自动挂
    const main = toolRows.value.find((one) => one.wornSlot === 'WEAPON' && one.tier > 0)
    const off = offhandRows.value.find((one) => one.wornSlot === 'OFF_HAND' && one.rank > 0)
    return {
      primary: main ? main.name + ' · ' + t('games.homestead.toolTier', { n: main.tier, max: main.max }) : '',
      primaryIcon: main ? skillMap.value[main.skill]?.icon || '🛠️' : '',
      primaryEnhance: main ? main.enhance : 0,
      secondary: off || null,
    }
  })

  const setRows = computed(() =>
    setsState.value.map((row) => {
      const def = setMap.value[row.code] || {}
      return {
        code: row.code,
        name: pickName(def, locale.value),
        pieces: Number(row.pieces) || 0,
        battle: !!row.battle,
        crowned: !!row.crowned,
        canCrown: !!row.canCrown,
        crownOk:
          !!row.canCrown &&
          coins.value >= crownMeta.value.setCoins &&
          (inventory.value[crownMeta.value.setItem] || 0) >= crownMeta.value.setQty,
        steps: (row.steps || []).map((step) => ({
          pieces: Number(step.pieces) || 0,
          active: !!step.active,
          // 套装档位现在既有生活效果也有战斗属性,两段拼一行展示
          text: [effectsText(step.effects), attrsTextOf(step.stats)].filter(Boolean).join(' · '),
        })),
      }
    }),
  )

  const loadoutRows = computed(() =>
    loadoutsState.value.map((row) => ({
      index: row.index,
      name: row.name || '',
      pieces: Object.keys(row.items || {}).length,
      skills: row.skills,
    })),
  )
  /** 下一条配装的位置与价格;null = 50 套已建满 */
  const loadoutNext = computed(() => {
    const next = state.value?.loadoutNext
    return next ? { index: Number(next.index) || 0, price: Number(next.price) || 0 } : null
  })

  function syncLoadoutNames(rows) {
    for (const row of rows || []) {
      if (!loadoutNames.value[row.index] && row.name) loadoutNames.value[row.index] = row.name
    }
  }

  /** 预设名称输入框:组件把输入写回这里(v-model 落在 prop 对象成员上会触发 no-mutating-props) */
  function setLoadoutName(index, value) {
    loadoutNames.value[index] = value
  }

  /**
   * 属性摘要:stats 是服务端下发的「属性 id → 数值」表(键名与 CombatStat 同名,顺序即目录顺序)。
   * limit 只影响装备页那一行招牌,详情/套装里给全量。
   */
  function attrLines(stats, limit = 99) {
    if (!stats) return []
    return topStats(stats, limit).map((row) => ({ code: row.id, text: t(statKey(row.id)) + ' ' + row.text }))
  }

  function attrsTextOf(stats, limit = 99) {
    return attrLines(stats, limit)
      .map((row) => row.text)
      .join(listSep.value)
  }

  /** 分解产出按品质倍率折算,和后端 HomesteadLoot.dismantle 同一口径(只用于预览) */
  function dismantleTextOf(def, quality) {
    const mult = Number(rarityMap.value[quality]?.multBp) || 10000
    const rows = (def.dismantle || []).map((need) => `${itemName(need.item)} ×${Math.max(1, Math.floor((need.qty * mult) / 10000))}`)
    return rows.join(listSep.value)
  }

  // ---------- 强化 / 磨损修复 / 升品(曲线由服务端下发,界面不写死数值) ----------
  const enhanceMeta = computed(() => content.value?.enhance || { levels: [], charmItem: '', repairItem: '' })
  const charmCode = computed(() => enhanceMeta.value.charmItem || '')
  const charmQty = computed(() => (charmCode.value ? inventory.value[charmCode.value] || 0 : 0))
  const repairStoneCode = computed(() => enhanceMeta.value.repairItem || '')
  const repairStoneQty = computed(() => (repairStoneCode.value ? inventory.value[repairStoneCode.value] || 0 : 0))
  /** 护符开关按装备实例记:开着只是在失败时多消耗一枚护符,成功不扣 */
  const charmIds = ref([])
  const isCharm = (id) => charmIds.value.includes(id)
  function toggleCharm(id) {
    charmIds.value = isCharm(id) ? charmIds.value.filter((one) => one !== id) : [...charmIds.value, id]
  }
  /** 磨损欠账:wornLevel 是「曾经到过的最高级」,与当前 enhance 的差就是要修的级数 */
  function repairCostOf(enhance) {
    const levels = enhanceMeta.value.levels || []
    if (!levels.length) return 0
    const level = Math.min(Math.max(Number(enhance) + 1, 1), levels.length)
    return Number(levels[level - 1]?.repairCost) || 0
  }

  const gearInstRows = computed(() =>
    (state.value?.gear || []).map((row) => {
      const def = gearMap.value[row.code] || {}
      const rarity = rarityMap.value[row.quality] || {}
      const bagTiers = tiersForBag(def.slot)
      const bagTier = bagTiers?.find((one) => one.tier === row.carryTier)
      const max = bagTiers
        ? Number(bagTier?.maxEnhance) || 0
        : def.blueprintType
          ? enhanceMeta.value.levels.length
          : (def.steps || []).length
      const enhance = bagTiers && !max ? 0 : Number(row.enhance) || 0
      const wornLevel = bagTiers && !max ? 0 : Number(row.wornLevel) || 0
      const wornDown = Math.max(0, wornLevel - enhance)
      const rate = Number(row.enhanceRate) || 0
      const baseStep = max > enhance ? enhanceMeta.value.levels[enhance] : null
      const step = baseStep ? { ...baseStep, coins: row.nextEnhanceCoins ?? baseStep.coins } : null
      const gap = costGap(step, coins.value, inventory.value)
      const levelOk = levelOf(def.skill) >= (Number(def.requireLevel) || 1)
      const pending = projectText('ASCEND', row.id)
      const activeSpec = row.craftSpec?.stances?.[row.craftSpec.stance] || row.craftSpec
      const auxiliary = selectedMaterial(activeSpec)
      const workEffects = bagTiers
        ? []
        : [...(row.effects || def.effects || []), ...(row.affixes || [])].filter((e) => e.target !== 'COMBAT')
      const baseWorkText = effectsText(workEffects)
      const headline = workEffects.find((e) => e.bp > 0 && te('games.homestead.buffKind.' + e.kind))
      const extraWork = activeSpec?.effects?.length ? craftEffectLines({ effects: activeSpec.effects }, t, te) : []
      const bandOk = (def.band || 1) <= research.value.tier
      const rerollable = !bagTiers && (Number(rarity.affixes) || 0) > 0
      const rerollOk =
        rerollable &&
        !row.locked &&
        coins.value >= rerollCoins.value &&
        (inventory.value[content.value?.rerollItem] || 0) >= rerollQty.value
      // 洗练只重掷三维与战力档,锁着或本身没属性时不给点
      const taskGear = def.source === 'TASK'
      const refineMaterial = taskGear ? 'TASK_CRYSTAL' : refineItem.value
      const refineOk = !row.locked && (taskGear || Number(row.power) > 0) && (inventory.value[refineMaterial] || 0) >= refineQty.value
      const repairCost = wornDown > 0 ? repairCostOf(enhance) : 0
      const ascRarities = content.value?.rarities || []
      const qualityIndex = ascRarities.findIndex((one) => one.code === row.quality)
      const ascendGap = costGap(row.ascendCost, coins.value, inventory.value)
      const ascendTop = bagTiers
        ? !row.ascendTier
        : qualityIndex < 0 || qualityIndex + 1 >= ascRarities.length || ascRarities[qualityIndex + 1]?.code === 'LEGENDARY'
      // 合并(计划 §P4):同格主材版/特产版成对,产物是第三件蓝本;成本含配方材料与本线稀有
      const mergeRecipe = def.code ? mergeByFrom.value[def.code] || null : null
      const mergeCost = mergeRecipe
        ? { coins: mergeRecipe.coins, materials: [...(mergeRecipe.materials || []), ...(mergeRecipe.advanced || [])] }
        : null
      const mergeGap = costGap(mergeCost, coins.value, inventory.value)
      return {
        tier: row.tier || 1,
        id: row.id,
        code: row.code,
        craftSpec: row.craftSpec,
        reservedForMerge: row.reservedForMerge,
        inSavedLoadout: row.inSavedLoadout,
        unique: taskGear,
        gemCount: (row.gems || []).filter((gem) => gem.code).length,
        auxName: auxiliary ? itemName(auxiliary) : '',
        ascendFinish: pending
          ? state.value?.player?.projects?.find((project) => project.kind === 'ASCEND' && project.target === String(row.id))?.finishAt
          : 0,
        canCraftPad: !taskGear && !!def.craft && !!def.craftSkill && row.quality === 'COMMON' && !def.feedTier,
        name: pickName(def, locale.value),
        family: def.slot,
        school: row.school || def.school || 'COMMON',
        line: def.line || null,
        bagTiers,
        carryTier: row.carryTier,
        carryBonusBp: row.carryBonusBp,
        nextCarryBonusBp: row.nextCarryBonusBp,
        ascendTier: row.ascendTier,
        slotName: weaponSlotName(def),
        // 蓝本材质(主材版/特产版):背包筛选与详情展示用,旧蓝本没有该字段时留空
        material: def.material || '',
        materialName: def.material ? itemName(def.material) : '',
        quality: row.quality,
        qualityText: pickName(rarity, locale.value),
        power: Number(row.power) || 0,
        enhance,
        max,
        wornLevel,
        multiplierBp: row.enhanceMultiplierBp,
        nextMultiplierBp: row.nextMultiplierBp,
        wornDown,
        enhanceRate: rate,
        rateText: rate > 0 && max > enhance ? t('games.homestead.enhance.rate', { p: rate / 100 }) : '',
        wornText: wornDown > 0 ? t('games.homestead.enhance.worn', { n: enhance, was: wornLevel }) : '',
        repairCost,
        canRepair: wornDown > 0 && repairCost > 0 && repairStoneQty.value >= repairCost,
        repairHint: wornDown > 0 ? t('games.homestead.enhance.repairHint', { n: repairCost, have: repairStoneQty.value }) : '',
        wornSlot: row.wornSlot || null,
        locked: !!row.locked,
        pending,
        band: def.band,
        bandOk,
        levelOk,
        needLevel: Number(def.requireLevel) || 1,
        needSkill: def.skill ? skillName(def.skill) : '',
        craftSkill: def.craftSkill,
        ascendCost: row.ascendCost,
        // 升品要几件垫子:普通装备 2 件,任务装备是孤品升阶不用垫子
        ascendMaterials: Number(row.ascendMaterials ?? 2),
        ascendReady: !!row.ascendCost && ascendGap.ok,
        ascendLack: lackTextOf(ascendGap),
        canWear: levelOk && bandOk && !pending && !row.reservedForMerge,
        weapon: !!def.attackType,
        ...armament(def),
        special: row.special,
        hasAffixes: !!row.affixes?.length,
        offBlocked: !!slotRows.value.find((slot) => slot.code === 'WEAPON')?.twoHanded,
        // 副手无论是武器还是工作工具,双手武器都穿不上(后端会顺手把副手工具卸掉)
        mainBlocked: !!def.twoHanded && !!(wornBySlot.value.OFF_HAND || wornToolCodes.value.OFF_HAND),
        canEnhance: !pending && !!step && gap.ok,
        enhanceCost: step,
        enhanceLackText: step ? lackTextOf(gap) : '',
        // 垫子筛选仍需判断所有词缀。展示时拆开生活和战斗，实例效果已由服务端计入品质和强化。
        affixText: bagTiers ? '' : effectsText(row.affixes),
        workEffects,
        baseWorkText,
        workBadge: headline ? t('games.homestead.buffKind.' + headline.kind) + ' +' + bpToPercent(headline.bp) + '%' : '',
        workText: [baseWorkText, ...extraWork].filter(Boolean).join(listSep.value),
        combatAffixText: bagTiers ? '' : effectsText((row.affixes || []).filter((e) => e.target === 'COMBAT')),
        stats: row.stats,
        attrsText: bagTiers ? '' : attrsTextOf(row.stats),
        setName: def.set ? pickName(setMap.value[def.set], locale.value) : '',
        dismantleText: dismantleTextOf(def, row.quality),
        // 卖价只认服务端下发的 sellPrice(阶层 × 品质 × 强化,含卖价加成),前端不重算
        sellPrice: Number(row.sellPrice) || 0,
        sellRollBp: Number(row.sellRollBp) || 0,
        canReroll: !pending && rerollOk,
        rerollable,
        canRefine: !bagTiers && !pending && refineOk,
        refineCostText: t('games.homestead.gear.refineCost', { item: itemName(refineMaterial), qty: refineQty.value }),
        refined: !!row.refine,
        // 升品:顶上品质、穿在身上、锁着都不能升;垫子要同部位同品质且不在身上
        ascendTop,
        ascendBase: !row.reservedForMerge && !pending && !ascendTop && !row.locked && !row.wornSlot,
        // 合并:带词缀/锁定/穿戴中/升品中都不能合;成本与缺口同升品一样按内容表算
        mergeRecipe,
        mergeProductName: mergeRecipe ? pickName(gearMap.value[mergeRecipe.code], locale.value) || '' : '',
        mergeCost,
        mergeReady: !!mergeRecipe && mergeGap.ok,
        mergeLack: mergeRecipe ? lackTextOf(mergeGap) : '',
        canMerge: !!mergeRecipe && !row.locked && !row.wornSlot && !row.reservedForMerge && !(row.affixes || []).length && !pending,
        // 宝石槽:槽数与单槽上限按蓝本档位由服务端推导;空槽只有 slot,已镶的带名称/阶位/效果
        gemSlots: Number(row.gemSlots) || 0,
        gemMaxTier: Number(row.gemMaxTier) || 0,
        gems: (row.gems || []).map((slot) => {
          const gem = slot.code ? gemMap.value[slot.code] : null
          return {
            slot: slot.slot,
            code: slot.code || '',
            name: gem ? pickName(gem, locale.value) : '',
            tier: Number(slot.tier) || 0,
            family: slot.family || '',
            combat: !!slot.combat,
            effectText: gem ? gemEffectText(gem) : '',
          }
        }),
      }
    }),
  )

  /** 增益气泡:各加成来源里真正在意的名字(穿过的主手工具/副手/穿戴装备/已建场地)。 */
  // 与工作预览明细的来源编码对齐，避免把所有穿戴都标成每一项增益的来源。
  const bonusProviderNames = computed(() => {
    const tool = workHands.value.primary ? workHands.value.primary.split(' · ')[0] : ''
    const offhand = workHands.value.secondary?.name || ''
    const names = { TOOL: tool ? [tool] : [], OFFHAND: offhand ? [offhand] : [] }
    for (const gear of gearInstRows.value) {
      names['GEAR/' + gear.code] = gear.name
    }
    for (const set of setRows.value) names['SET/' + set.code] = set.name
    for (const row of state.value?.buildings || []) {
      if (row.level > 0) names['BUILDING/' + row.code] = pickName(buildingMap.value[row.code], locale.value)
    }
    return names
  })

  const gearRows = computed(() =>
    gearInstRows.value
      .filter((row) => filterFamily.value === 'ALL' || row.family === filterFamily.value)
      .filter((row) => filterSchool.value === 'ALL' || row.school === filterSchool.value)
      .sort((a, b) => b.power - a.power || a.id - b.id),
  )

  /** 一键估价:没穿、没锁、没有进行中升品的装备才卖得掉,合计按服务端下发的卖价累加 */
  const gearSellable = computed(() => sellableGear(gearInstRows.value))

  /** 大集卖出区:背包里能卖的道具 + 闲置可卖装备 */
  const bazaarSellRows = computed(() => bagGroups.value.flatMap((group) => group.rows).filter((row) => row.qty > 0 && row.price > 0))
  const bazaarGearRows = computed(() => gearInstRows.value.filter(canSellGear))

  // 升品面板:一次只开一件,垫子从同部位同品质里选两件
  const ascendPanel = ref(0)
  const ascendPick = ref([])
  // 强化页预选:任务装备条的「强化」按钮把实例 id 带过去
  const enhanceFocus = ref(0)
  const ascendPads = computed(() => {
    if (!ascendPanel.value) return []
    const base = gearInstRows.value.find((row) => row.id === ascendPanel.value)
    return upgradeCandidates(gearInstRows.value, base)
  })
  function openAscend(row) {
    mergePanel.value = 0
    mergePick.value = 0
    ascendPanel.value = ascendPanel.value === row.id ? 0 : row.id
    ascendPick.value = []
  }
  function togglePad(id) {
    if (ascendPick.value.includes(id)) ascendPick.value = ascendPick.value.filter((one) => one !== id)
    else if (ascendPick.value.length < 2) ascendPick.value = [...ascendPick.value, id]
  }
  const ascendCostText = computed(() => {
    const recipe = gearInstRows.value.find((row) => row.id === ascendPanel.value)?.ascendCost
    return recipe
      ? t('games.homestead.costCoins', { coins: compact(recipe.coins) }) + ' · ' + t('games.homestead.workshop.days', { n: recipe.days })
      : ''
  })
  function upgradeLabel(row) {
    return [
      row.enhance ? '+' + row.enhance : '',
      row.name,
      row.qualityText,
      row.auxName,
      row.carryTier ? 'T' + row.carryTier : t('games.homestead.gear.powerShort', { n: row.power }),
      row.gemCount ? t('games.homestead.compareGear.gemCount', { n: row.gemCount }) : '',
      row.inSavedLoadout ? t('games.homestead.compareGear.savedPiece') : '',
      row.unique ? t('games.homestead.compareGear.uniquePiece') : '',
    ]
      .filter(Boolean)
      .join(' · ')
  }

  function consumeDetails(cost, pieces, candidates) {
    return [
      [t('games.homestead.costCoins', { coins: cost.coins }), ...(cost.materials || []).map((m) => itemName(m.item) + ' ×' + m.qty)].join(
        ' · ',
      ),
      pieces.length ? t('games.homestead.compareGear.usedPieces', { n: pieces.length }) : '',
      ...pieces.map((piece, i) => (candidates?.findIndex((row) => row.id === piece.id) ?? i) + 1 + '. ' + upgradeLabel(piece)),
      pieces.some((piece) => piece.gemCount)
        ? t('games.homestead.compareGear.returnGems', { n: pieces.reduce((sum, piece) => sum + piece.gemCount, 0) })
        : '',
      pieces.some((piece) => piece.inSavedLoadout) ? t('games.homestead.compareGear.savedLoss') : '',
    ]
      .filter(Boolean)
      .join('\n')
  }
  async function confirmAscend(row) {
    const need = Number(row.ascendMaterials ?? 2)
    if (!row.ascendBase || !row.ascendReady || ascendPick.value.length !== need) return
    const ids = [...ascendPick.value]
    const pads = ids.map((id) => ascendPads.value.find((piece) => piece.id === id))
    if (pads.some((piece) => !piece)) return
    const title = t(
      row.ascendTier
        ? 'games.homestead.carry.upgradeTo'
        : row.ascendMaterials
          ? 'games.homestead.enhance.ascend'
          : 'games.homestead.enhance.ascendTask',
      { n: row.ascendTier },
    )
    const details = [
      t('games.homestead.compareGear.keepBase', { name: upgradeLabel(row), days: row.ascendCost.days }),
      row.bagTiers ? '' : t('games.homestead.compareGear.rerollOnUpgrade'),
      consumeDetails(row.ascendCost, pads, ascendPads.value),
    ]
      .filter(Boolean)
      .join('\n')
    if (!(await confirmWork(details, title, t('games.homestead.compareGear.startUpgrade'))) || ascendPanel.value !== row.id) return
    const res = await runOp((key) => homesteadApi.ascendGear(row.id, ids, key))
    if (res) {
      ascendPanel.value = 0
      ascendPick.value = []
    }
  }

  // 合并面板:一次只开一件,另一版从同蓝本对里挑一件(主材版/特产版各自一条配方)
  const mergePanel = ref(0)
  const mergePick = ref(0)
  const mergePartners = computed(() => {
    if (!mergePanel.value) return []
    const base = gearInstRows.value.find((row) => row.id === mergePanel.value)
    if (!base || !base.mergeRecipe) return []
    const other = (base.mergeRecipe.from || []).find((code) => code !== base.code)
    if (!other) return []
    return gearInstRows.value.filter((row) => row.id !== base.id && row.code === other && row.canMerge)
  })
  function openMerge(row) {
    ascendPanel.value = 0
    ascendPick.value = []
    mergePanel.value = mergePanel.value === row.id ? 0 : row.id
    mergePick.value = 0
  }
  function toggleMergePartner(id) {
    mergePick.value = mergePick.value === id ? 0 : id
  }
  async function confirmMerge(row) {
    const partner = mergePartners.value.find((one) => one.id === mergePick.value)
    if (!row.canMerge || !row.mergeReady || !partner) return
    const title = t('games.homestead.merge.product', { name: row.mergeProductName })
    if (
      !(await confirmWork(consumeDetails(row.mergeCost, [row, partner]), title, t('games.homestead.compareGear.mergeConfirm'))) ||
      mergePanel.value !== row.id
    )
      return
    const res = await runWork((key) => homesteadApi.mergeGear(row.id, partner.id, key))
    if (res) {
      mergePanel.value = 0
      mergePick.value = 0
      noticeStarted('GEAR', row.mergeProductName, startedEta(res), false)
    }
  }

  /** 一次能排多少件:铜板与材料共同封顶(至少 1;服务端逐件扣料,断料会停在已做件数上) */
  function craftMaxQty(step, coins, inventory) {
    if (!step) return 1
    let max = 999
    if (Number(step.coins) > 0) max = Math.min(max, Math.floor(Number(coins) / Number(step.coins)))
    for (const need of step.materials || []) {
      const have = Number(inventory?.[need.item]) || 0
      max = Math.min(max, Math.floor(have / Math.max(1, Number(need.qty) || 1)))
    }
    return Math.max(1, max)
  }

  const craftRows = computed(() =>
    (content.value?.equipment || [])
      .filter((def) => def.craft)
      .map((def) => {
        const pending = projectText('CRAFT', def.code) || servicePendingText('GEAR', def.code)
        const bandOk = (def.band || 1) <= research.value.tier
        const craftable = !!def.craft
        const gap = costGap(def.craft, coins.value, inventory.value)
        const levelOk = levelOf(def.craftSkill) >= (Number(def.requireLevel) || 1)
        // 传承料:四阶起要吃同部位上一档的打造装(规则派生,后端 feedTier);没指定具体件时按池子自动挑
        const feedTier = Number(def.feedTier) || 0
        const feedReady = feedTier
          ? gearInstRows.value.filter((row) => {
              const src = gearMap.value[row.code]
              return (
                src &&
                src.source === 'CRAFT' &&
                row.tier === feedTier &&
                row.family === def.slot &&
                !row.locked &&
                !row.wornSlot &&
                !row.affixText &&
                !row.pending
              )
            }).length
          : 0
        // 单件读条时长:优先服务端按本门手艺加成算好的表,内容表里的基准值只作兜底
        const perMs = craftMs('GEAR', def.craftSkill, Number(def.band) || 1) || Number(def.perMs) || 0
        return {
          code: def.code,
          craftSkill: def.craftSkill,
          ...armament(def),
          inheritFrom: def.previousGear ? inheritedPieces(gearInstRows.value, def.previousGear) : [],
          family: def.slot,
          blueprintCode: def.blueprintCode,
          blueprintSource: def.blueprintSource,
          bagTiers: tiersForBag(def.slot),
          desc: pickDesc(def, locale.value),
          name: pickName(def, locale.value),
          slotName: weaponSlotName(def),
          power: Number(def.power) || 0,
          stats: def.stats,
          attrsText: attrsTextOf(def.stats),
          // 材质是蓝本维度:同格两件(主材版/特产版)靠它区分,名称前缀也已不同
          material: def.material || '',
          materialName: def.material ? itemName(def.material) : '',
          setName: def.set ? pickName(setMap.value[def.set], locale.value) : '',
          effectText: effectsText(def.effects),
          craftable,
          qualityFloor: rarityNameOf(def.source === 'DROP' ? 'FINE' : 'COMMON'),
          owned: ownedByCode.value[def.code] || 0,
          levelOk,
          requireLevel: Number(def.requireLevel) || 1,
          craftCost: def.craft,
          lackText: craftable ? lackTextOf(gap) : '',
          pending,
          days: def.days,
          band: def.band || 1,
          perMs,
          // 单件读条时长与服务端冻结的开工件数
          eta: perMs ? etaText(perMs) : def.days != null ? t('games.homestead.workshop.days', { n: def.days }) : '',
          maxQty: craftMaxQty(def.craft, coins.value, inventory.value),
          feedTier,
          feedReady,
          feedNeed: feedTier ? t('games.homestead.gear.feedNeed', { tier: feedTier, n: feedReady }) : '',
          unique: def.source === 'TASK',
          gate: bandOk ? '' : t('games.homestead.workshop.bandGate', { n: def.band || 1, name: bandName(def.band || 1) }),
          skillGate: t('games.homestead.workshop.siteGate', { name: skillName(def.craftSkill), n: def.requireLevel || 1 }),
          ok: craftable && gap.ok && levelOk && !pending && bandOk && (!feedTier || feedReady > 0),
          alternate: alternateCost(def.alternate, levelOk && !pending && bandOk),
        }
      }),
  )

  // ---------- 宝石(工作式合成,产物进背包) ----------
  const gemRows = computed(() =>
    (content.value?.gems || []).map((gem) => {
      const craft = gem.craft || {}
      const band = Number(craft.band) || Math.max(1, 2 * (Number(gem.tier) || 1) - 1)
      // 低阶宝石按物品扣,与常规素材同列进配方,方便复用现有的缺料文案与最大件数
      const materials = state.value?.gemMaterials?.[gem.code] || [
        ...(craft.materials || []),
        ...(craft.gems || []).map((input) => ({ item: input.code, qty: input.qty })),
      ]
      const step = { coins: Number(craft.coins) || 0, materials }
      const levelOk = levelOf(craft.skill) >= (gem.requireLevel || 1) || (state.value?.gemLegacyTier || 0) >= gem.tier
      const gap = costGap(step, coins.value, inventory.value)
      const pending = servicePendingText('GEAR', gem.code)
      const perMs = craftMs('GEAR', craft.skill || 'CRAFT', band) || Number(craft.perMs) || 0
      return {
        code: gem.code,
        name: pickName(gem, locale.value),
        tier: Number(gem.tier) || 1,
        family: gem.family,
        combat: !!gem.combat,
        have: Number(inventory.value[gem.code]) || 0,
        requireLevel: gem.requireLevel || 1,
        levelOk,
        effectText: gemEffectText(gem),
        craft: step,
        craftCost: step,
        inputs: (craft.gems || []).map((input) => ({ code: input.code, name: itemName(input.code), qty: input.qty })),
        band,
        perMs,
        eta: perMs ? etaText(perMs) : '',
        maxQty: state.value?.gemMaxQty?.[gem.code] ?? craftMaxQty(step, coins.value, inventory.value),
        lackText: lackTextOf(gap),
        pending,
        ok: gap.ok && levelOk && !pending,
      }
    }),
  )

  // ---------- 场地 ----------
  const nextFinish = computed(() => nextProjectFinish(state.value))
  // 施工状态只在筹建结束或竣工时变化，不要每秒重新生成全部场地与材料清单。
  const sitePhaseAt = computed(() => {
    let checkpoint = Number(state.value?.serverNow) || 0
    const now = checkpoint + elapsedMs.value
    for (const site of state.value?.buildings || []) {
      if (site.constructionAt > checkpoint && site.constructionAt <= now) checkpoint = site.constructionAt
      if (site.finishAt > checkpoint && site.finishAt <= now) checkpoint = site.finishAt
    }
    return checkpoint
  })
  function buildSchedule(step) {
    if (!step) return ''
    const days = (value) => {
      const n = Number(value) || 0
      return Number.isInteger(n) ? n : Math.round(n * 10) / 10
    }
    if (!step.planningDays) return t('games.homestead.yard.buildOnly', { build: days(step.buildingDays) })
    return t('games.homestead.yard.schedule', { plan: days(step.planningDays), build: days(step.buildingDays) })
  }
  const buildingRows = computed(() =>
    (content.value?.buildings || []).map((def) => {
      const level = buildingLevel(def.code)
      const maxLevel = Number(def.maxLevel) || (def.steps || []).length || 10
      const maxed = level >= maxLevel
      const step = maxed ? null : def.steps?.[level]
      const gap = costGap(step, coins.value, inventory.value)
      const action = def.unlockAction ? actionMap.value[def.unlockAction] : null
      const site = state.value?.buildings?.find((row) => row.code === def.code)
      const project = site?.finishAt ? buildingProject(site, sitePhaseAt.value) : null
      const schedule = siteSchedule(site, step)
      const phaseText = project ? t('games.homestead.yard.' + project.phase, { n: site.targetLevel }) : ''
      const finishText = project ? t('games.homestead.yard.finishAt', { date: new Date(site.finishAt).toLocaleString(locale.value) }) : ''
      return {
        code: def.code,
        name: pickName(def, locale.value),
        icon: def.icon || '🏠',
        /** YARD=可升级场地,DECOR=1 级工坊摆件 */
        group: def.group || 'YARD',
        skill: def.skill,
        level,
        maxLevel,
        maxed,
        currentBenefit: level ? effectsText(projectEffects(def.effects, level)) : '',
        nextBenefit: maxed ? '' : effectsText(projectEffects(def.effects, level + 1)),
        requiredCoins: Number(step?.coins) || 0,
        ok: !project && !maxed && gap.ok,
        alternate: alternateCost(step?.alternate, !project && !maxed),
        phase: project?.phase,
        phaseText,
        finishText,
        workers: Number(site?.workers) || 0,
        maxWorkers: Number(site?.maxWorkers) || 0,
        workerTotalMs: Number(site?.workerTotalMs) || 0,
        workerShareMs: Number(site?.workerShareMs) || 0,
        workerCoins: Number(site?.workerCoins) || 0,
        acceleration: site?.acceleration || null,
        scheduleText: buildSchedule(schedule),
        timer:
          project && schedule
            ? projectTiming(
                anchorAt.value,
                state.value.serverNow,
                site.finishAt,
                (schedule.planningDays + schedule.buildingDays) * 86400000,
              )
            : null,
        costText: step ? t('games.homestead.costCoins', { coins: compact(step.coins) }) : '',
        materials: step?.materials || [],
        lackText: maxed ? '' : lackTextOf(gap),
        effectText: effectsText(def.effects),
        unlockText: action ? t('games.homestead.yard.unlock', { name: pickName(action, locale.value) }) : '',
      }
    }),
  )

  // ---------- 探险 / 手记 / 开箱 ----------
  const expedition = computed(
    () =>
      state.value?.expedition || {
        limit: 0,
        used: 0,
        resetAt: 0,
        active: null,
        history: [],
        fresh: [],
      },
  )
  const activeTrip = computed(() => expedition.value.active || null)
  const activeRegionName = computed(() => {
    const code = activeTrip.value?.region
    return code ? pickName(regionMap.value[code], locale.value) : ''
  })
  const tripTimer = computed(() => {
    const trip = activeTrip.value
    if (!trip) return null
    return projectTiming(anchorAt.value, state.value.serverNow, trip.endsAt, regionMap.value[trip.region]?.minutes * 60000)
  })
  const tripRemaining = computed(() => {
    const end = Number(activeTrip.value?.endsAt)
    return end ? durationText(end - state.value.serverNow - elapsedMs.value) : ''
  })
  /** 每日余次的重置时刻:以服务端 serverNow 为锚,本地只补流逝 */
  const expResetText = computed(() => {
    const resetAt = Number(expedition.value.resetAt) || 0
    const serverNow = Number(state.value?.serverNow) || 0
    if (!resetAt || !serverNow) return '—'
    const left = Math.max(0, resetAt - serverNow - elapsedMs.value)
    const hours = Math.floor(left / 3600000)
    const minutes = Math.floor((left % 3600000) / 60000)
    return `${pad2(hours)}:${pad2(minutes)}`
  })

  // ---------- 任务板 ----------
  // 任务内容由服务端按 (账号, 生成轮次, 行号, 刷新次数) 现算,这里只渲染 /state 给的 quest 段:
  // 每 8 小时补一条、默认上限 10 条(可扩容到 50 条);刷新成本按这条已刷次数逐次翻倍。
  const questInfo = computed(
    () =>
      state.value?.quest || {
        enabled: false,
        slots: [],
        exchange: [],
        visitor: { min: 1, max: 3, claimed: true, gift: [] },
        taskGear: [],
        blockCosts: [],
        maxTasks: 10,
        maxTasksMax: 50,
        maxTaskCosts: [],
        blocks: 0,
        blockOwned: 0,
        blockMax: 10,
        blockSkillSlots: 0,
        blockSkillSlotMax: 9,
        blockSlots: [],
        blockSkillOptions: [],
        combatBlock: false,
        combatBlockUnlocked: false,
        count: 0,
        spawnHours: 8,
        nextSpawnAt: 0,
        taskWorkSpeedBp: 0,
        taskWorkXpBp: 0,
        taskDamageBp: 0,
        setBonusBp: 0,
        setRewardBp: 0,
      },
  )
  const questResetText = computed(() => {
    const resetAt = Number(questInfo.value.nextSpawnAt) || 0
    const serverNow = Number(state.value?.serverNow) || 0
    if (!resetAt || !serverNow) return '—'
    const left = Math.max(0, resetAt - serverNow - elapsedMs.value)
    const hours = Math.floor(left / 3600000)
    const minutes = Math.floor((left % 3600000) / 60000)
    if (hours > 0) return `${pad2(hours)}:${pad2(minutes)}`
    return `${pad2(minutes)}:${pad2(Math.floor((left % 60000) / 1000))}`
  })
  function questTargetText(quest) {
    if (quest.type === 'DELIVER') {
      return t('games.homestead.quest.targetDeliver', { name: itemName(quest.item), n: quest.target })
    }
    if (quest.type === 'HUNT') {
      const target = pickName(actionMap.value[quest.action]?.battle, locale.value) || pickName(actionMap.value[quest.action], locale.value)
      return t('games.homestead.quest.targetHunt', { name: target, n: quest.hits })
    }
    const name = pickName(actionMap.value[quest.action], locale.value)
    return t('games.homestead.quest.targetCount', { name, n: quest.target })
  }
  const blockSkillRows = computed(() => {
    const info = questInfo.value
    const options = (info.blockSkillOptions || []).map((opt) => ({
      code: opt.code,
      kind: opt.kind,
      icon: opt.icon || skillMap.value[opt.code]?.icon || '·',
      name: skillName(opt.code),
    }))
    return (info.blockSlots || []).map((slot, index) => {
      const code = slot.skillCode || ''
      const opt = options.find((one) => one.code === code)
      return {
        slot: Number(slot.slot ?? index),
        unlocked: !!slot.unlocked,
        skillCode: code,
        skillName: opt ? opt.name : code ? skillName(code) : '',
        skillIcon: opt ? opt.icon : code ? skillMap.value[code]?.icon || '·' : '',
      }
    })
  })
  const blockSkillOptions = computed(() =>
    (questInfo.value.blockSkillOptions || []).map((opt) => ({
      code: opt.code,
      kind: opt.kind,
      icon: opt.icon || skillMap.value[opt.code]?.icon || '·',
      name: skillName(opt.code),
    })),
  )
  const questSlotRows = computed(() => {
    const info = questInfo.value
    return (info.slots || []).map((slot, index) => {
      const row = {
        slot: Number(slot.slot ?? index),
        state: String(slot.state || 'IDLE'),
        mapName: '',
        refreshCost: Number(slot.refreshCost) || 0,
        nonce: Number(slot.nonce) || 0,
        tone: 'idle',
        name: '—',
        rarity: '',
        type: '',
        skill: '',
        action: '',
        targetText: '',
        metaText: '',
        rewardText: '',
        materialText: '',
        rewards: [],
        progress: 0,
        total: 0,
        ratio: 0,
        claimable: false,
        remaining: 0,
        runs: 0,
        goable: false,
        note: '',
      }
      const quest = slot.quest || null
      if (!quest) return row
      const progress = Number(quest.progress) || 0
      const total = Number(quest.target) || 0
      row.name = t('games.homestead.quest.type.' + quest.type)
      row.rarity = quest.rarity || ''
      row.type = quest.type || ''
      row.skill = quest.targetCode || ''
      row.action = quest.action || ''
      row.mapName = quest.map ? pickName(quest.map, locale.value) : ''
      row.progress = progress
      row.total = total
      row.ratio = questRatio(progress, total)
      row.claimable = !!quest.claimable
      row.remaining = Number(slot.remaining) || 0
      row.runs = Number(slot.runs) || 0
      // 前往按钮常驻:材料不够等条件不满足(runs=0)时也要能过去看缺口,预填次数才按 runs 收窄
      row.goable = row.state === 'ACTIVE' && !row.claimable && !!row.action
      row.tone = row.state === 'IDLE' ? 'idle' : row.claimable ? 'claim' : 'active'
      row.targetText = questTargetText(quest)
      row.metaText = [
        row.mapName,
        quest.boss ? t('games.homestead.battleKind.BOSS') : '',
        t('games.homestead.quest.minutes', { n: Number(quest.minutes) || 0 }),
      ]
        .filter(Boolean)
        .join(' · ')
      row.artCode = quest.map?.code || quest.item || actionArtCode(actionMap.value[quest.action])
      row.materials = quest.materials
      const rewards = []
      const coins = Number(quest.coins) || 0
      if (coins > 0) rewards.push({ key: 'coins', text: t('games.homestead.quest.rewardCoins', { n: compact(coins) }) })
      const tokens = Number(quest.tokens) || 0
      if (tokens > 0) rewards.push({ key: 'tokens', text: t('games.homestead.quest.rewardToken', { n: tokens }) })
      if (quest.xp) rewards.push({ key: 'xp', text: xpText(quest.xp, 0) + ' XP' })
      for (const one of quest.materials || []) {
        rewards.push({ key: 'item-' + one.item, code: one.item, text: itemName(one.item) + ' ×' + one.qty })
      }
      row.rewards = rewards
      row.rewardText = t('games.homestead.quest.rewardLine', {
        coins: compact(quest.coins),
        tokens: quest.tokens,
      })
      if (quest.xp) row.rewardText += ' · ' + xpText(quest.xp, 0) + ' XP'
      const mats = (quest.materials || []).map((one) => `${itemName(one.item)} ×${one.qty}`)
      row.materialText = mats.length ? t('games.homestead.quest.materialLine', { list: mats.join(' · ') }) : ''
      if (row.state === 'QUEUED') row.note = t('games.homestead.quest.queued')
      else if (row.claimable) row.note = t('games.homestead.quest.claimable')
      return row
    })
  })
  const taskGearRows = computed(() => {
    const gearRows = state.value?.gear || []
    const fullOf = (id) => gearInstRows.value.find((one) => one.id === id) || null
    // 任务装备条只负责打开对应实例，操作与装备页共用。
    const stripOf = (one) => {
      const full = fullOf(one.id)
      return {
        id: one.id,
        code: one.code,
        name: full ? full.name : pickName(gearMap.value[one.code], locale.value),
        enhance: full ? full.enhance : Number(one.enhance) || 0,
        qualityText: full ? full.qualityText : '',
      }
    }
    return (questInfo.value.taskGear || []).map((slot) => {
      const wornRow = slot.gearId ? gearRows.find((one) => one.id === slot.gearId) : null
      const owned = gearRows
        .filter((one) => {
          const def = gearMap.value[one.code]
          return def && def.slot === slot.slot && !one.wornSlot
        })
        .map(stripOf)
      return {
        slot: slot.slot,
        slotName: t('games.homestead.quest.gearSlot.' + slot.slot),
        worn: wornRow ? stripOf(wornRow) : null,
        owned,
      }
    })
  })
  const exchangeRows = computed(() =>
    (questInfo.value.exchange || []).map((row) => {
      const gearDef = row.kind === 'GEAR' ? gearMap.value[row.item] : null
      const itemDef = row.kind === 'ITEM' ? itemMap.value[row.item] : null
      if (row.kind === 'UPGRADE') {
        return {
          ...row,
          name: t('games.homestead.quest.upgrades.' + row.code),
          desc: t('games.homestead.quest.upgradeLevel', { level: row.level, max: row.qty }),
          soldOut: row.owned,
          ok: row.affordable && !row.owned,
          note: row.owned ? t('games.homestead.quest.owned') : '',
        }
      }
      let name = row.kind === 'PACK' ? t('games.homestead.quest.packs.' + row.pool) : t('games.homestead.quest.kinds.' + row.kind)
      if (gearDef || itemDef) name = pickName(gearDef || itemDef, locale.value)
      if (row.blueprint) name = t('games.homestead.remake.supplyPack', { name })
      let desc = t('games.homestead.quest.fixedDesc', { name: itemName(row.item), qty: row.qty })
      if (row.kind === 'PACK') desc = t('games.homestead.quest.packDesc', { n: row.materials })
      else if (row.kind === 'SYNTH') {
        desc = t('games.homestead.quest.synthDesc', {
          item: itemName(row.item),
          qty: row.qty,
          n: Math.max(1, Number(row.materials) || 0),
        })
      } else if (row.blueprint) {
        desc = [
          ...Object.entries(row.supplies || {}).map(([code, qty]) => itemName(code) + ' ×' + qty),
          t('games.homestead.remake.planChance', { n: (row.patternPpm || 0) / 10000 }),
        ].join(' · ')
      } else if (gearDef) {
        desc = (gearDef.effects || []).map(effectText).join(' · ')
      }
      const soldOut = Number(row.remaining) === 0
      const ok = !soldOut && !!row.affordable && !row.owned
      let note = ''
      if (row.owned) note = t('games.homestead.quest.owned')
      else if (soldOut) note = t('games.homestead.quest.soldOut')
      else if (!row.affordable) note = t('games.homestead.quest.notEnough')
      return {
        code: row.code,
        item: row.item,
        kind: row.kind,
        tokens: Number(row.tokens) || 0,
        name,
        desc,
        soldOut,
        ok,
        note,
        remainText:
          Number(row.remaining) < 0 ? t('games.homestead.quest.unlimited') : t('games.homestead.quest.remain', { n: row.remaining }),
      }
    }),
  )
  const acceptQuest = (slot) => runOp((key) => homesteadApi.questAccept(slot, key))
  const claimQuest = (slot) => runOp((key) => homesteadApi.questClaim(slot, key))
  const abandonQuest = (slot) => runOp((key) => homesteadApi.questAbandon(slot, key))
  const refreshQuest = (slot) => runOp((key) => homesteadApi.questRefresh(slot, key))
  const deleteQuest = (slot) => runOp((key) => homesteadApi.questDelete(slot, key))
  /** 屏蔽槽:前 9 格选/清技能,第 10 格开关讨伐屏蔽 */
  const setBlockSlot = (slot, skillCode) => runOp((key) => homesteadApi.questBlockSlot(slot, skillCode, key))
  const setBlockCombat = (blocked) => runOp((key) => homesteadApi.questBlockCombat(blocked, key))
  const questGift = () => runOp((key) => homesteadApi.questGift(questInfo.value.giftSeq, key))
  const claimVisitorRow = () => runOp((key) => homesteadApi.questVisitor(key))
  const exchangeQuestRow = (row) =>
    runOp((key) =>
      row.kind === 'UPGRADE' ? homesteadApi.questUpgrade(row.code, row.level, key) : homesteadApi.questExchange(row.code, key),
    )

  // ---------- 学徒 ----------
  /** 学徒页:每门技能一行(未雇的也在),hired 行带待领取产出与攒取进度 */
  const apprentice = computed(
    () =>
      state.value?.apprentice || {
        unlocked: false,
        academyLevel: 0,
        slots: 0,
        slotsUsed: 0,
        categoryOpen: {},
        pipelineOpen: false,
        pipelineLevel: 0,
        pipelineSlots: 0,
        pipelineExpandCost: 0,
        pipelines: [],
        hireCoins: 0,
        hireTiers: [],
        upgradeTracks: [],
        keepBp: 4000,
        capHours: 8,
        rows: [],
      },
  )
  const hireApprentice = (row, action, tier = 1) => runOp((key) => homesteadApi.apprenticeHire(row.skill, key, action || undefined, tier))
  const upgradeApprentice = (row, track) => runOp((key) => homesteadApi.apprenticeUpgrade(row.skill, track, key))
  const assignApprenticePipeline = (row, pipelineId) => runOp((key) => homesteadApi.apprenticeAssignPipeline(row.skill, pipelineId, key))
  const saveApprenticePipeline = (payload) => runOp((key) => homesteadApi.apprenticeSavePipeline(payload, key))
  async function deleteApprenticePipeline(row) {
    const label = t('games.homestead.apprentice.pipeline.delete')
    const name = row.name || t('games.homestead.apprentice.pipeline.defaultName')
    if (!(await confirmWork(t('games.homestead.apprentice.pipeline.deleteAsk', { name }), label, label))) return
    await runOp((key) => homesteadApi.apprenticeDeletePipeline(row.id, key))
  }
  const expandApprenticePipeline = () => runOp((key) => homesteadApi.apprenticeExpandPipeline(key))
  function showApprenticeReceipts(items) {
    if (!items?.length) return
    const list = items.map((one) => itemName(one.item) + ' ×' + one.qty).join(listSep.value)
    const text = t('games.homestead.apprentice.collected', { list })
    if (textMode.value) pushTextLog({ text })
    else ElMessage.success(text)
  }
  async function collectApprentice(row) {
    const res = await runOp((key) => (row ? homesteadApi.apprenticeCollect(row.skill, key) : homesteadApi.apprenticeCollectAll(key)))
    showApprenticeReceipts(res?.apprenticeCollect?.items)
    return res
  }
  async function dismissApprentice(row) {
    const label = t('games.homestead.apprentice.dismiss')
    const tier = (apprentice.value.hireTiers || []).find((one) => Number(one.tier) === Number(row.tier))
    const coins = tier?.coins ?? apprentice.value.hireCoins
    const message = t('games.homestead.apprentice.dismissAsk', { name: skillName(row.skill), coins })
    if (!(await confirmWork(message, label, label))) return
    const res = await runOp((key) => homesteadApi.apprenticeDismiss(row.skill, key))
    showApprenticeReceipts(res?.apprenticeDismiss?.items)
  }

  // ---------- 技能周常 ----------
  /** 周常页:19 门技能各一行;周一零点换周,换周后进度从零重来 */
  const weekly = computed(() => state.value?.weekly || { weekKey: '', resetsAt: 0, crystal: 0, rows: [] })
  /** 换周倒计时:与任务板刷新同一套服务端时间口径 */
  const weeklyResetText = computed(() => {
    const resetAt = Number(weekly.value.resetsAt) || 0
    const serverNow = Number(state.value?.serverNow) || 0
    if (!resetAt || !serverNow) return '—'
    const left = Math.max(0, resetAt - serverNow - elapsedMs.value)
    const time = durationText(left)
    return locale.value.startsWith('zh') ? time.replaceAll(' ', '') : time
  })
  const claimWeekly = async (row) => {
    const res = await runOp((key) => homesteadApi.weeklyClaim(row.skill, key))
    const receipt = res?.weeklyClaim
    if (!receipt) return
    const parts = receipt.xp > 0 ? [t('games.homestead.weekly.xpGain', { xp: Number(receipt.xp).toLocaleString() })] : []
    if (Number(receipt.crystal) > 0) parts.push(t('games.homestead.weekly.crystalGain', { n: receipt.crystal }))
    if (receipt.item) parts.push(`${itemName(receipt.item)} ×1`)
    if (receipt.skill === 'ALL') {
      const extras = Object.entries(receipt.items || {}).reduce((n, [item, qty]) => n + (item === 'TASK_CRYSTAL' ? 0 : Number(qty)), 0)
      if (extras) parts.push(t('games.homestead.weekly.extraGain', { n: extras }))
    }
    const text =
      receipt.skill === 'ALL'
        ? t('games.homestead.weekly.batch', { n: receipt.count, list: parts.join(' · ') })
        : t('games.homestead.weekly.claimedMsg', { name: skillName(receipt.skill), list: parts.join(' · ') })
    if (textMode.value) pushTextLog({ text })
    else ElMessage.success(text)
  }

  /** 区域的派遣条件:余次 → 在途 → 技能 → 战力 → 路费,顺序与后端校验一致 */
  const regionRows = computed(() =>
    (content.value?.regions || []).map((def) => {
      const level = levelOf(def.skill)
      const levelOk = level >= (Number(def.requireLevel) || 1)
      const powerOk = power.value >= (Number(def.powerFloor) || 0)
      const quotaOk = expedition.value.used < expedition.value.limit
      const idleOk = !activeTrip.value
      const provisions = expedition.value?.suppliesByRegion?.[def.code] || def.supplies || []
      const feeGap = costGap({ coins: def.feeCoins, materials: provisions }, coins.value, inventory.value)
      let reason = ''
      if (!quotaOk) reason = t('games.homestead.explore.noQuota')
      else if (!idleOk) reason = t('games.homestead.explore.busy')
      else if (!levelOk) reason = t('games.homestead.explore.lowLevel', { skill: skillName(def.skill), n: def.requireLevel - level })
      else if (!powerOk) reason = t('games.homestead.explore.lowPower', { n: def.powerFloor - power.value })
      else if (!feeGap.ok) reason = t('games.homestead.explore.noFee', { list: lackTextOf(feeGap) })
      return {
        code: def.code,
        name: pickName(def, locale.value),
        minutes: Number(def.minutes) || 0,
        skillName: skillName(def.skill),
        requireLevel: Number(def.requireLevel) || 1,
        powerFloor: Number(def.powerFloor) || 0,
        skill: def.skill,
        level,
        levelOk,
        powerOk,
        missingSupply: quotaOk && idleOk && levelOk && powerOk ? feeGap.missingItems[0]?.item : null,
        expectScore: expeditionScore(level, power.value),
        fieldSupplies: (expedition.value.fieldSupplies || [])
          .filter((kit) => def.events?.some((event) => event.kind === kit.eventKind))
          .map((kit) => ({ ...kit, name: itemName(kit.item), event: eventKindLabel(kit.eventKind) })),
        patternPpm: def.gearPool?.length ? content.value.findRates?.special : 0,
        feeCoins: Number(def.feeCoins) || 0,
        supplies: provisions,
        events: (def.events || []).map((event, i) => ({
          key: def.code + '-' + i,
          label: eventKindLabel(event.kind),
          difficulty: Number(event.difficulty) || 0,
        })),
        ok: quotaOk && idleOk && levelOk && powerOk && feeGap.ok,
        reason,
      }
    }),
  )

  const shopRows = computed(() =>
    (content.value?.shops || []).map((def) => {
      const chest = String(def.kind) === 'CHEST'
      return {
        code: def.code,
        item: def.item,
        kind: def.kind,
        name: pickName(def, locale.value),
        points: Number(def.points) || 0,
        info: chest
          ? [
              ...fixedBooks(def.books, def.bookPpm).map((row) => itemName(row.item) + ' ' + row.ppm / 10000 + '%'),
              def.gearRolls > 0 && t('games.homestead.explore.chestInfo', { n: def.gearRolls, rate: def.patternPpm / 10000 }),
            ]
              .filter(Boolean)
              .join(' · ')
          : t('games.homestead.explore.itemInfo', { name: itemName(def.item), n: def.qty }),
        desc: pickDesc(def, locale.value),
        ok: points.value >= (Number(def.points) || 0),
      }
    }),
  )

  const riverWallet = ref({ tickets: 0, shells: 0, loaded: false })
  const walletRows = computed(() => {
    const rows = [
      { code: 'COIN', icon: '🪙', qty: Number(coins.value) || 0 },
      { code: 'EXPLORE_POINTS', icon: '⭐', qty: Number(points.value) || 0 },
      { code: 'TASK_TOKEN', icon: '🎟', qty: Number(questInfo.value?.taskToken) || 0 },
      { code: 'QUEST_POINTS', icon: '🎁', qty: Number(questInfo.value?.points) || 0 },
    ]
    if (state.value?.expansions?.RIVER?.open) {
      rows.push(
        { code: 'TICKETS', icon: '🎫', qty: Number(riverWallet.value?.tickets) || 0 },
        { code: 'SHELLS', icon: '🐚', qty: Number(riverWallet.value?.shells) || 0 },
      )
    }
    return rows.map((row) => ({
      kind: 'CURRENCY',
      category: 'CURRENCY',
      desc: t('games.homestead.bagWallet.' + row.code + '.desc'),
      source: t('games.homestead.bagWallet.' + row.code + '.source'),
      key: 'CUR:' + row.code,
      code: row.code,
      name: t('games.homestead.bagWallet.' + row.code + '.name'),
      icon: row.icon,
      qty: row.qty,
      badge: compact(row.qty),
      owned: t('games.homestead.bagWallet.balance', { n: compact(row.qty) }),
    }))
  })
  const chestRows = computed(() =>
    (shopRows.value || [])
      .filter((row) => String(row.kind) === 'CHEST')
      .map((row) => ({
        kind: 'CHEST',
        category: 'CHEST',
        icon: '🎁',
        key: 'CHEST:' + row.code,
        code: row.code,
        name: row.name,
        points: Number(row.points) || 0,
        info: row.info,
        desc: row.desc,
        badge: t('games.homestead.bagWallet.chestCost', { n: compact(Number(row.points) || 0) }),
      })),
  )

  /** 百工渡代币余额:未开放时不请求;进入物品页时按需刷新,失败静默保留旧值 */
  async function loadRiverWallet() {
    if (!state.value?.expansions?.RIVER?.open) {
      riverWallet.value = { tickets: 0, shells: 0, loaded: false }
      return
    }
    try {
      const data = await homesteadApi.river(true)
      riverWallet.value = {
        tickets: Number(data?.tickets) || 0,
        shells: Number(data?.voyageShop?.shells) || 0,
        loaded: true,
      }
    } catch {
      /* 未达到条件或网络失败时保留现有余额,不弹错 */
    }
  }

  const tripHistory = computed(() =>
    (expedition.value.history || []).map((row) => {
      const report = row.report || {}
      const steps = report.steps || []
      return {
        id: row.id,
        name: pickName(regionMap.value[row.region], locale.value) || report.regionName || row.region,
        passed: steps.filter((step) => step.passed).length,
        total: steps.length,
        points: Number(report.points) || 0,
        report,
      }
    }),
  )

  /** 词缀串(落库/报告里的紧凑格式 SPEED:ALL:120)与快照里的对象数组统一成 {kind,target,bp} */
  function parseAffixes(raw) {
    if (Array.isArray(raw)) return raw
    if (!raw) return []
    return String(raw)
      .split(',')
      .map((part) => {
        const [kind, target, bp] = part.split(':')
        if (!kind) return null
        return { kind, target: target || 'ALL', bp: Number(bp) || 0 }
      })
      .filter(Boolean)
  }
  const affixTextOf = (raw) => parseAffixes(raw).map(effectText).filter(Boolean).join(listSep.value)

  const reportName = computed(() => {
    const info = reportInfo.value
    if (!info) return ''
    return pickName(regionMap.value[info.region], locale.value) || info.regionName || info.region || ''
  })
  const reportSteps = computed(() =>
    (reportInfo.value?.steps || []).map((step) => {
      const gains = []
      if (step.supplyScore > 0) gains.push(t('games.homestead.explore.fieldScore', { n: step.supplyScore }))
      if (step.item) gains.push(t('games.homestead.explore.reportItem', { name: itemName(step.item), n: step.qty }))
      if (step.gear) {
        gains.push(
          t('games.homestead.explore.reportGearInline', {
            name: pickName(gearMap.value[step.gear.code], locale.value),
            q: rarityNameOf(step.gear.quality),
          }),
        )
      }
      if (Number(step.points) > 0) gains.push(t('games.homestead.explore.reportPointGain', { n: step.points }))
      return {
        index: Number(step.index) || 0,
        label: `${eventKindLabel(step.kind)} · ${skillName(step.skill)}`,
        difficulty: Number(step.difficulty) || 0,
        score: Number(step.score) || 0,
        passed: !!step.passed,
        gainText: gains.join(listSep.value),
      }
    }),
  )
  const reportItems = computed(() =>
    Object.entries(reportInfo.value?.items || {}).map(([code, qty]) => ({
      code,
      name: itemName(code),
      qty: Number(qty) || 0,
    })),
  )
  // 探险手记的 gear 是实例数组;副本战报里的 gear 是单个编码串(走战场页签),这里只吃数组
  const reportGear = computed(() =>
    (Array.isArray(reportInfo.value?.gear) ? reportInfo.value.gear : []).map((row) => ({
      code: row.code,
      name: pickName(gearMap.value[row.code], locale.value),
      quality: rarityNameOf(row.quality),
      affixText: affixTextOf(row.affixes),
    })),
  )
  const blueprintName = (code) => pickName(gearMap.value[code.replace(/^BP_/, '')], locale.value) || code
  const reportBlueprints = computed(() => (reportInfo.value?.blueprints || []).map(blueprintName))
  const openedRows = computed(() => {
    const info = openedInfo.value
    if (!info) return []
    const rows = Object.entries(info.items || {}).map(([code, qty]) => ({
      key: 'i-' + code,
      item: code,
      text: t('games.homestead.explore.reportItem', { name: itemName(code), n: qty }),
    }))
    for (const code of info.blueprints || []) {
      rows.push({
        key: code,
        gear: code.replace(/^BP_/, ''),
        text: t('games.homestead.remake.learnedPattern', { name: blueprintName(code) }),
      })
    }
    ;(info.gear || []).forEach((row, i) => {
      const affix = affixTextOf(row.affixes)
      rows.push({
        key: 'g-' + i,
        gear: row.code,
        text:
          t('games.homestead.explore.reportGear', {
            name: pickName(gearMap.value[row.code], locale.value),
            q: rarityNameOf(row.quality),
          }) + (affix ? ' · ' + affix : ''),
      })
    })
    return rows
  })

  // ---------- 离线摘要文案 ----------
  const offlineTime = computed(() => {
    if (!offlineInfo.value) return ''
    const span = elapsedText(offlineInfo.value.elapsedMs)
    if (span.unit !== 'minute' && span.value >= 24) return durationText(offlineInfo.value.elapsedMs)
    if (span.unit === 'minute') return t('games.homestead.duration.minute', { n: span.value })
    if (span.unit === 'hourMinute') return t('games.homestead.duration.hourMinute', { h: span.value, m: span.rest })
    return t('games.homestead.duration.hour', { n: span.value })
  })
  const offlineItemRows = computed(() =>
    (offlineInfo.value?.items || [])
      .filter((row) => Number(row.qty) > 0)
      .map((row) => ({ code: row.code, name: itemName(row.code), qty: Number(row.qty), extraYield: row.extraYield })),
  )
  // 经验按服务端给的「工作所属技能」逐条列;老存档只回总量时退回当前工作的技能
  const offlineXpRows = computed(() => {
    const rows = (offlineInfo.value?.skillXp || []).filter((row) => Number(row.xp) > 0)
    const list = rows.length
      ? rows
      : (Number(offlineInfo.value?.xpGained) || 0) > 0 && currentAction.value
        ? [{ skill: currentAction.value.skill, xp: offlineInfo.value.xpGained, levelUps: offlineInfo.value.levelUps }]
        : []
    return list.map((row) => {
      const def = skillMap.value[row.skill] || {}
      return {
        skill: row.skill,
        name: pickName(def, locale.value) || row.skill,
        icon: def.icon || '✨',
        xp: Number(row.xp) || 0,
        levelUps: Number(row.levelUps) || 0,
      }
    })
  })

  // ---------- 取数与写操作 ----------
  const opKey = () =>
    globalThis.crypto?.randomUUID ? globalThis.crypto.randomUUID() : `${Date.now()}-${Math.random().toString(16).slice(2)}`

  const { workGains, workTotals, workSkillXp, showGains, clearGains, resetTotals } = useWorkGains(
    (code) => pickName(itemMap.value[code] || gearMap.value[code] || gemMap.value[code], locale.value),
    () => t('games.homestead.coins'),
  )

  function applyState(res, sent, received) {
    if (!res) return
    onSettlement?.(prevSnapshot, res)
    if (prevSnapshot?.player?.blueprints && res.player?.blueprints) {
      const previous = new Set(prevSnapshot.player.blueprints)
      // 图形战报在最后一击后列出新图样，提前弹出会剧透整场战果。文字模式仍逐条记入日志。
      if (!textMode.value) for (const code of res.battleReport?.blueprints || []) previous.add(code)
      const learned = res.player.blueprints.filter((code) => !previous.has(code)).map(blueprintName)
      if (learned.length) {
        const message = t('games.homestead.remake.learnedPattern', { name: learned.join(listSep.value) })
        if (textMode.value) pushTextLog({ text: message, tone: 'rare' })
        else ElMessage.success(message)
      }
    }
    if (res.saleCoins != null) {
      const text = [
        t('games.homestead.preparation.salePaid', { n: res.saleCoins.toLocaleString() }),
        res.saleExtra > 0 && t('games.homestead.preparation.extraSale', { n: res.saleExtra.toLocaleString() }),
      ]
        .filter(Boolean)
        .join(' · ')
      if (textMode.value) pushTextLog({ text, tone: res.saleExtra > 0 ? 'rare' : undefined })
      else ElMessage.success(text)
    }
    if (!prevSnapshot?.player?.queue?.length && res.player?.queue?.length) resetTotals()
    if (!textMode.value) showGains(res)
    else if (res.extraYield && !res.offline && prevSnapshot) {
      pushTextLog({ text: t('games.homestead.preparation.extraHarvest', { items: receiptItems(res.extraYield) }), tone: 'rare' })
    }
    // 文字模式的日志流:只记这两次请求之间的进项(物品/经验/铜板/升级),第一次加载不记
    if (textMode.value && prevSnapshot) {
      pushTextLog(
        diffEntry(prevSnapshot, res, {
          itemName,
          isRare: (code) => itemMap.value[code]?.category === 'RARE',
          skillName,
          coinUnit: t('games.homestead.coins'),
          xpUnit: t('games.homestead.bonus.xp'),
        }),
      )
    }
    anchorAt.value = snapshotAnchor(state.value && { at: anchorAt.value, serverNow: state.value.serverNow }, res.serverNow, sent, received)
    state.value = res
    prevSnapshot = res
    nowTick.value = performance.now()
    // 内容表按 contentVersion 复用:服务端换了内容(扩表/调数值)就悄悄再拉一次
    if (content.value && res.contentVersion !== content.value.version) loadContent(true)
    if (!selectedSkill.value) {
      const skills = content.value?.skills || []
      const active = res.player?.actionCode
      selectedSkill.value = actionMap.value[active]?.skill || skills[0]?.code || ''
    }
    syncLoadoutNames(res.loadouts)
    if (res.offline && res.offline.completions > 0) {
      offlineInfo.value = res.offline
      // 文字模式不弹窗:离线收益已经在日志流里以进项体现
      if (!textMode.value) offlineOpen.value = true
    }
    // 本次请求新结算完的探险:只弹最近一趟,其余在手记列表里翻
    const fresh = res.expedition?.fresh || []
    if (fresh.length && !reportOpen.value) {
      const latest = fresh[fresh.length - 1]
      if (latest?.report) {
        if (textMode.value) {
          pushTextLog({
            text: `${pickName(regionMap.value[latest.report.region], locale.value)} · ${t('games.homestead.explore.reportPoints', { n: latest.report.points })}`,
          })
        } else {
          openReport(latest.report)
        }
      }
    }
    // 兑换开箱结果只出现在兑换那一次响应里
    if (res.opened) {
      openedInfo.value = res.opened
      if (!textMode.value) openedOpen.value = true
    }
    // 服务做完(或中途停下)的回执:展示一次再确认掉,副本切到战场开演
    const done = res.serviceDone
    if (done?.id && done.id !== ackedReceiptId) {
      ackedReceiptId = done.id
      serviceReceiptRuns.value = { id: done.id, kind: done.kind, runs: done.runs || [] }
      showServiceReceipt(done)
    }
    // 在途服务的逐件结果:刷新一次就播报新做完的那几件(文字模式各占一行)
    syncServiceRuns(res.serviceJob)
    // 主动技能用即成长:熟练度打满自动升级,升级只在发生的那一次快照里出现
    const ups = res.combatSkills?.levelUps || []
    if (ups.length) {
      const names = ups.map((code) => pickName(battleTable.value.get(code), locale.value) || code).join(listSep.value)
      if (textMode.value) pushTextLog({ text: t('games.homestead.battle.levelUp', { list: names }) })
      else if (!res.battleReport) ElMessage.success(t('games.homestead.battle.levelUp', { list: names }))
    }
  }

  /** 回执里的物品清单:gained/consumed 都是 {code: qty} */
  const receiptItems = (map) =>
    Object.entries(map || {})
      .filter(([, qty]) => Number(qty) > 0)
      .map(([code, qty]) => `${itemName(code)} ×${qty}`)
      .join(listSep.value)

  /** 服务完成回执的文案:每类一句结果,中途停工再补一句原因与做成几件 */
  function serviceReceiptText(receipt) {
    const summary = receipt.summary || {}
    let text = ''
    switch (receipt.kind) {
      case 'CONVERT':
        text = t('games.homestead.services.conversionResult', {
          successes: Number(summary.successes) || 0,
          failed: Number(summary.failed) || 0,
          returned: Number(summary.returned) || 0,
          items: receiptItems(summary.gained) || '—',
        })
        break
      case 'TRADE':
        text = t('games.homestead.services.bargainResult', {
          hits: Number(summary.hits) || 0,
          misses: Number(summary.misses) || 0,
          earned: Number(summary.coins) || 0,
        })
        break
      case 'ENHANCE':
        if (Number(summary.attempts) > 0) {
          text = t('games.homestead.workshop.enhanced', {
            name: serviceTargetName.value,
            from: Number(summary.from) || 0,
            to: Number(summary.to) || 0,
          })
        }
        break
      case 'SALVAGE':
        text = t('games.homestead.serviceJob.salvageResult', { items: receiptItems(summary.gained) || '—' })
        break
      case 'EXCHANGE': {
        const gearName = summary.gear ? pickName(gearMap.value[summary.gear], locale.value) : ''
        text = t('games.homestead.serviceJob.exchangeResult', {
          items: [receiptItems(summary.gained), gearName].filter(Boolean).join(listSep.value) || '—',
        })
        break
      }
      case 'REDEEM':
        text = t('games.homestead.serviceJob.redeemResult', { items: receiptItems(summary.gained) || '—' })
        break
      case 'TOOL': {
        const tool = (content.value?.tools || []).find((one) => one.code === summary.tool)
        const tier = Math.max(0, (Number(summary.to) || 1) - 1)
        text = t('games.homestead.serviceJob.toolResult', {
          name: tool ? toolName(tool, tier) : receipt.target || '',
          xp: Number(summary.xp) || 0,
        })
        break
      }
      case 'HAND':
        text = t('games.homestead.serviceJob.toolResult', {
          name: t('games.homestead.hands.' + (summary.tool || receipt.target)),
          xp: Number(summary.xp) || 0,
        })
        break
      case 'GEAR': {
        const gear = gearMap.value[summary.gear]
        text = t('games.homestead.serviceJob.gearResult', {
          name: gear ? pickName(gear, locale.value) : summary.gear || '',
          n: Number(receipt.done) || 0,
          xp: Number(summary.xp) || 0,
        })
        break
      }
      default:
        break
    }
    const found = receiptItems(summary.finds)
    if (found) text = [text, t('games.homestead.services.findResult', { items: found })].filter(Boolean).join(' ')
    // 技能精华走服务副产物通道,与特产并列报出来
    const essenceFound = receiptItems(summary.essence)
    if (essenceFound) text = [text, t('games.homestead.services.essenceResult', { items: essenceFound })].filter(Boolean).join(' ')
    if (receipt.stopped) {
      const reason = te('games.homestead.serviceJob.reasons.' + receipt.reason)
        ? t('games.homestead.serviceJob.reasons.' + receipt.reason)
        : receipt.reason
      text = [text, t('games.homestead.serviceJob.stopped', { done: receipt.done, qty: receipt.qty, reason })].filter(Boolean).join(' ')
    }
    return text
  }

  function showServiceReceipt(receipt) {
    const summary = receipt.summary || {}
    // 收尾前没轮询到的那些件也要各占一行落进日志(按 id 去重,不会与在途时重复)
    syncServiceRuns({ id: receipt.id, kind: receipt.kind, runs: receipt.runs })
    if (receipt.kind === 'DUNGEON' && summary.report) {
      const report = summary.report
      // 副本的逐回合日志随这次快照一起回来:图形模式直接切到「战场」开演,文字模式只写摘要
      const totals = battleTotals(battle.value)
      if (textMode.value) {
        pushTextLog({ text: t('games.homestead.battle.textSummary', { ...totals, seconds: totals.durationMs / 1000 }) })
        pushTextLog({ text: t('games.homestead.arena.reward', { xp: report.xp || 0, coins: report.coins || 0 }) })
      } else {
        pane.value = 'DUNGEON'
        dungeonTab.value = 'STAGE'
      }
    } else {
      const text = serviceReceiptText(receipt)
      if (text) {
        if (textMode.value) pushTextLog({ text, tone: receipt.stopped ? 'warn' : undefined })
        else if (receipt.stopped) ElMessage.warning(text)
        else ElMessage.success(text)
      }
    }
    // 确认回执:失败不影响结算,下次轮询会再展示一次
    homesteadApi.serviceAck(receipt.id).catch(() => {})
  }

  async function loadContent(force) {
    if (contentLoading.value) return
    if (!force && content.value) return
    contentLoading.value = true
    try {
      const res = await homesteadApi.content()
      if (!res) return
      content.value = res
      if (!selectedSkill.value) selectedSkill.value = res.skills?.[0]?.code || ''
    } catch {
      /* 首屏由 loadState 统一给重试入口;轮询时静默等下一次 */
    } finally {
      contentLoading.value = false
    }
  }

  async function loadState() {
    loadError.value = false
    loading.value = true
    const sent = performance.now()
    try {
      const [snapshot, contentRes] = await Promise.all([
        homesteadApi.state().then((res) => ({ res, received: performance.now() })),
        content.value ? Promise.resolve(content.value) : homesteadApi.content(),
      ])
      if (contentRes && !content.value) content.value = contentRes
      applyState(snapshot.res, sent, snapshot.received)
    } catch {
      // 拦截器已经提示过,这里只负责给页面一个重试入口
      loadError.value = true
    } finally {
      loading.value = false
    }
  }

  const workSync = createWorkSync(() => homesteadApi.state(), applyState)
  function refreshState() {
    if (busy.value || loading.value) return
    syncedAt = Date.now()
    return workSync.refresh()
  }

  /** 写操作统一入口:结果直接是全量状态,不用再补一次 /state */
  async function runOp(call) {
    if (busy.value) return null
    busy.value = true
    try {
      return await workSync.write(() => call(opKey()))
    } catch {
      /* 拦截器已提示失败原因(等级不够/材料不够/铜板不够等) */
      return null
    } finally {
      busy.value = false
    }
  }

  /** 开工提示:服务类工作要等做完才入账,先告诉玩家这一趟占多久;排队时只说排到第几格之后 */
  function noticeStarted(kind, name, etaMs, queued = false) {
    const text =
      queued && queueRows.value.length > 1
        ? t('games.homestead.queue.added', { kind: serviceKindText(kind), name })
        : t('games.homestead.serviceJob.started', { kind: serviceKindText(kind), name, eta: etaText(etaMs) })
    if (textMode.value) pushTextLog({ text })
    else ElMessage.info(text)
  }

  // ---------- 调试面板(仅 app.dev-tools-enabled=true 的测试环境;生产 content 不带 devTools) ----------
  const devTools = computed(() => !!content.value?.devTools)
  const devMaxLevel = computed(() => Number(content.value?.maxLevel) || 1)
  /** 装备品质下拉:内容表的稀有度顺序即品质高低 */
  const devRarities = computed(() => (content.value?.rarities || []).map((row) => ({ code: row.code, name: pickName(row, locale.value) })))
  /** 材料下拉:物品目录 + 当前持有数(数量为 0 的也列出来,方便直接发) */
  const devItems = computed(() =>
    (content.value?.items || []).map((row) => ({
      code: row.code,
      name: pickName(row, locale.value),
      qty: Number(inventory.value[row.code]) || 0,
    })),
  )
  /** 技能下拉:等级/经验取当前存档,供面板回填 */
  const devSkills = computed(() =>
    (content.value?.skills || []).map((row) => {
      const cur = (state.value?.skills || []).find((one) => one.code === row.code) || {}
      return {
        code: row.code,
        name: pickName(row, locale.value),
        level: Number(cur.level) || 1,
        xp: Number(cur.xp) || 0,
      }
    }),
  )
  /** 工具下拉:副手工具(阶 0–3)+ 制造工具(阶 0–9) */
  const devToolList = computed(() => {
    const hands = (state.value?.offhandTools || []).map((row) => ({
      code: row.code,
      name: t('games.homestead.hands.' + row.code),
      hand: true,
      tier: Number(row.rank) || 0,
      enhance: 0,
      wear: 0,
    }))
    const tools = (content.value?.tools || []).map((row) => {
      const cur = (state.value?.tools || []).find((one) => one.code === row.code) || {}
      return {
        code: row.code,
        name: toolName(row, Number(cur.tier) || 0),
        hand: false,
        tier: Number(cur.tier) || 0,
        enhance: Number(cur.enhance) || 0,
        wear: Number(cur.wear) || 0,
      }
    })
    return [...hands, ...tools]
  })
  const devGears = computed(() => (content.value?.equipment || []).map((row) => ({ code: row.code, name: pickName(row, locale.value) })))
  const devSetItem = (itemCode, qty) => runOp(() => homesteadApi.devItem(itemCode, qty))
  const devSetWallet = (nextCoins, nextPoints, voyage) => runOp(() => homesteadApi.devWallet(nextCoins, nextPoints, voyage))
  const devSetSkill = (skillCode, level, xp) => runOp(() => homesteadApi.devSkill(skillCode, level, xp))
  const devSetTool = (toolCode, tier, enhance, wear) => runOp(() => homesteadApi.devTool(toolCode, tier, enhance, wear))
  const devGrantGear = (gearCode, quality, enhance) => runOp(() => homesteadApi.devGear(gearCode, quality, enhance))
  /** 初始化存档:清空本账号全部小院数据,回到什么也没有的初始玩家 */
  const devReset = () => runOp(() => homesteadApi.devReset())

  const campaign = computed(() => state.value?.campaign || {})
  const professions = computed(() => state.value?.professions)
  /** 地图卡片与战报标签共用一套派生:名字 / 门槛是否够 */
  const mapRegion = (region) => ({
    ...region,
    label: pickName(region, locale.value),
    rank: Number(region.rank),
  })
  const dungeons = computed(() => (content.value?.dungeons || []).map(mapRegion))
  /** 副本是同一批地图的精英版(门槛更高、怪更硬、奖励更好) */
  const deepDungeons = computed(() => (content.value?.deepDungeons || []).map(mapRegion))
  const arenaClock = computed(() => Number(state.value?.serverNow || 0) + elapsedMs.value)
  /** 休养中:排队战斗这会儿打不起来,快速对账先歇着,复活后自然接上 */
  const campaignResting = computed(() => Number(campaign.value?.reviveAt || 0) > arenaClock.value)

  // ---------- 战斗回放:最近一场的逐回合日志 + 各流派主动技能栏 ----------
  const battle = computed(() => state.value?.battle || null)
  const combatSkills = computed(() => state.value?.combatSkills || null)
  /** 日志里只有技能码,名字/图标/说明从内容表取 */
  const battleTable = computed(() => skillTable(content.value))
  /** 副本跑完自动切到「战场」页签;挂机战斗只更新,不抢页签 */
  const dungeonTab = ref('FIELD')
  /** 播完确认掉服务端那份日志(不清响应,面板自己留最后一份) */
  const ackBattle = (id) => {
    if (id) homesteadApi.battleAck(id).catch(() => {})
  }
  const saveCombatSlots = (slots, triggers) => runOp((key) => homesteadApi.combatSkills(slots, key, triggers))
  /** 学一门主动技能:扣掉背包里那本书,返回的技能表里 learned/bookQty 随之更新 */
  const learnCombatSkill = (code) => runOp((key) => homesteadApi.learnSkill(code, key))

  /** 单场直接取战报；持续战斗与限次连战统一由服务端计时。 */
  const runDungeon = (region, monster, difficulty, loadoutIndex) =>
    runOp((key) => homesteadApi.dungeon(region, monster, campaign.value.seq, key, difficulty, loadoutIndex))
  /** 战斗排到队尾(单挑/整区/副本整轮):轮到就由服务端自动开打,返回 queueRan=本次自动打了几场 */
  const queueDungeon = (region, monster, difficulty, loadoutIndex, times, immediate = false) => {
    const call = (key) => homesteadApi.queueBattle({ regionCode: region, monster, difficulty, loadoutIndex, times, immediate }, key)
    return immediate ? runOp(call) : runWork(call, true)
  }
  const startAction = async (code, times = 0, loadoutIndex) => {
    const def = actionMap.value[code]
    if (!def || stateOfAction(def) !== 'READY') return
    const res = await runWork((key) => homesteadApi.action(code, times, key, loadoutIndex), false, code)
    if (res?.loadoutApplied) ElMessage.success(t('games.homestead.preparation.changed', { n: res.loadoutApplied }))
    // 开战补给回执:服务端从随身水囊自动喝了 1 份(§11.6),图形模式弹提示、文字模式写日志
    const drink = res?.carryUsed?.item
    if (!drink) return res
    const text = t('games.homestead.carry.battleDrink', { item: itemName(drink) })
    if (textMode.value) pushTextLog({ text })
    else ElMessage.info(text)
    return res
  }
  /** 把动作排到队尾(队头=正在做);配装随这一格记下,轮到它时服务端自动换上 */
  const enqueueAction = async (code, times = 0, loadoutIndex = null) => {
    const def = actionMap.value[code]
    if (!def) return
    const atTail = def.inputs?.length ? planWork(code, times || 1).atTail : null
    const { allowed, check } = queueAdmission(stateOfAction(def), times, atTail)
    if (!allowed) return null
    const result = await runWork((key) => homesteadApi.queue(code, times, key, loadoutIndex, check), true)
    return checkSupplyResult(result)
  }
  async function enqueuePlan(sequence, outfit) {
    const portion = queuePortion(sequence, outfit)
    if (busy.value || !portion) return null
    const before = queueKey()
    const steps = portion.jobs.map(({ actionCode, times }) => ({ actionCode, times }))
    const list = portion.jobs.map((job) => t('games.homestead.queue.sequenceStep', { name: job.name, n: job.times })).join(' → ')
    const yes = await confirmWork(
      t(portion.complete ? 'games.homestead.queue.sequenceAsk' : 'games.homestead.queue.prepAsk', {
        n: steps.length,
        list,
        name: sequence.jobs.at(-1).name,
      }),
      t(portion.complete ? 'games.homestead.queue.sequenceTitle' : 'games.homestead.queue.prepTitle'),
      t('games.homestead.queue.sequenceConfirm'),
    )
    if (!yes) return null
    if (before !== queueKey()) return queueChanged()
    const result = await runWork(
      (key) =>
        steps.length === 1
          ? homesteadApi.queue(steps[0].actionCode, steps[0].times, key, null, true)
          : homesteadApi.queuePlan(steps, portion.outfit, key),
      true,
    )
    if (!checkSupplyResult(result)) return null
    ElMessage.success(t('games.homestead.queue.sequenceAdded', { n: steps.length }))
    return result
  }
  function checkSupplyResult(result) {
    if (result?.queueChanged) return queueChanged()
    if (!result?.supplyChanged) return result
    ElMessage.warning(t('games.homestead.queue.supplyChanged'))
    return null
  }
  // 直接开工会占用队头。先提示具体会被移出的工作，确认期间顺序改变则取消。
  const queueKey = () => queueRows.value.map((row) => row.entryId).join('|')
  function queueChanged() {
    ElMessage.warning(t('games.homestead.queue.changed'))
    return null
  }
  async function runWork(call, queued = false, action = '') {
    if (busy.value) return null
    const before = queueKey()
    const rows = queueRows.value
    if (!queued && queueFull.value && !rows.some((row) => action && row.action === action && !row.foodOrder)) {
      const names = rows
        .slice(queueSlots.value - 1)
        .map((row) => row.name)
        .join(' · ')
      const ok = await confirmWork(
        t('games.homestead.queue.replaceAsk', { name: names }),
        t('games.homestead.queue.full'),
        t('games.homestead.queue.replace'),
      )
      if (!ok) return null
      if (before !== queueKey()) return queueChanged()
    }
    const result = await runOp(call)
    if (result && queued && before !== queueKey()) {
      const blocker = queueRows.value.slice(0, -1).find((row) => !row.times)
      if (blocker) {
        const text = t('games.homestead.queue.blocked', { name: blocker.name })
        if (textMode.value) pushTextLog({ text, tone: 'warn' })
        else ElMessage.warning(text)
      }
    }
    return result
  }
  async function expandQueue() {
    const cost = queueExpandCost.value
    if (!cost || busy.value) return null
    const title = t('games.homestead.queue.expandConfirm')
    if (!(await confirmWork(t('games.homestead.queue.expandAsk', { cost, n: queueSlots.value + 1 }), title, title))) return null
    if (cost !== queueExpandCost.value) return queueChanged()
    return runOp((key) => homesteadApi.expandQueue(key))
  }
  async function editQueue(call) {
    const res = await runOp(call)
    return res?.queueChanged ? queueChanged() : res
  }
  async function moveQueueRow(row, to) {
    const before = queueKey()
    const affected = queueRows.value.slice(Math.min(row.index, to), Math.max(row.index, to) + 1).find((job) => job.supply?.waiting)
    if (affected) {
      const title = t('games.homestead.queue.moveTitle')
      if (!(await confirmWork(t('games.homestead.queue.moveSupply', { name: affected.name }), title, title))) return null
      if (before !== queueKey()) return queueChanged()
    }
    return editQueue((key) => homesteadApi.moveQueue(row.index, to, key, row.entryId))
  }
  async function changeQueueTimes(row, remaining) {
    const before = queueKey()
    if (row.supply && remaining > row.supply.available) {
      const confirmed = await confirmWork(
        t('games.homestead.queue.editShort', { n: row.supply.available }),
        t('games.homestead.queue.edit'),
        t('games.homestead.queue.save'),
      )
      if (!confirmed) return null
      if (before !== queueKey()) return queueChanged()
    }
    return editQueue((key) => homesteadApi.changeQueueTimes(row.index, row.entryId, remaining, key))
  }
  const removeJob = (row) => editQueue((key) => homesteadApi.removeQueue(row.index, key, row.entryId))
  async function removeQueueRow(row) {
    const next = row.current && queueRows.value[1]
    const before = queueKey()
    const title = t(next ? 'games.homestead.queue.stopHead' : 'games.homestead.queue.remove')
    const prompt = next
      ? t('games.homestead.queue.stopAsk', { name: row.name, next: next.name })
      : t('games.homestead.queue.removeAsk', { name: row.name })
    const dependent = queueRows.value.slice(row.index + 1).find((job) => job.supply?.waiting)
    const message = dependent ? prompt + ' ' + t('games.homestead.queue.dropSupply', { name: dependent.name }) : prompt
    if (!(await confirmWork(message, title, title))) return null
    if (before !== queueKey()) return queueChanged()
    return removeJob(row)
  }
  // 只收当前这件，后续工作照常接手。全部结束需要在队列内单独确认。
  const stopAction = () => {
    const [head, next] = queueRows.value
    if (!head) return runOp((key) => homesteadApi.stop(key))
    return next ? removeQueueRow(head) : removeJob(head)
  }
  async function clearQueue() {
    const before = queueKey()
    const title = t('games.homestead.queue.clear')
    if (!(await confirmWork(t('games.homestead.queue.clearAsk', { n: queueRows.value.length }), title, title))) return null
    if (before !== queueKey()) return queueChanged()
    return runOp((key) => homesteadApi.stop(key))
  }
  const sellItem = (code, qty) => {
    if (qty > 0) return runOp((key) => homesteadApi.sell(code, qty, key))
  }
  const aidStatus = computed(() => firstAid(campaign.value, arenaClock.value))
  const aidHint = computed(() => {
    const { block, wait } = aidStatus.value
    return block ? t('games.homestead.meal.' + block, { time: durationText(wait) }) : ''
  })
  async function eatItem(code, qty = 1, source) {
    const kind = itemMap.value[code]?.buff?.kind
    if (kind === 'RESTORE_MP' || (kind === 'HEAL' && aidHint.value)) {
      const text = kind === 'RESTORE_MP' ? packLabel('DRINK') : aidHint.value
      if (textMode.value) pushTextLog({ text, tone: 'warn' })
      else ElMessage.info(text)
      return
    }
    const result = await runOp((key) => homesteadApi.consume(code, kind === 'HEAL' ? 1 : qty, key, source))
    const used = result?.consume
    if (used?.qty || used?.healed) {
      const msg = used.healed
        ? t('games.homestead.meal.healed', { n: used.healed })
        : t('games.homestead.growth.mealUsed', { name: itemName(used.itemCode), n: used.qty })
      if (textMode.value) pushTextLog({ text: msg })
      else ElMessage.success(msg)
    }
    return result
  }

  // ---------- 数量选择(卖 / 用 / 兑换共用一处状态,同时只开一个面板) ----------
  const qtyPanel = ref(null)
  const qtyValue = ref(1)
  const shopPanel = ref('')
  const shopQty = ref(1)

  function openQty(item, mode) {
    if (qtyPanel.value?.code === item.code && qtyPanel.value?.mode === mode) {
      qtyPanel.value = null
      return
    }
    const offers = mode === 'CONVERT' ? item.directedSwap || [] : []
    const offer = offers.find((row) => row.sourceQty <= item.qty && row.coins <= coins.value) || offers[0]
    qtyPanel.value = { code: item.code, mode, targetItemCode: offer?.targetItemCode }
    qtyValue.value = 1
  }
  const mealLimits = computed(() => consumeLimits(content.value?.consumeLimits))
  const mealQuote = computed(() => {
    const panel = qtyPanel.value
    if (panel?.mode !== 'USE') return null
    const row = bagGroups.value.flatMap((group) => group.rows).find((row) => row.code === panel.code)
    return mealPlan(row, buffRows.value, qtyValue.value, mealLimits.value, campaign.value, arenaClock.value)
  })
  /** 料理按整份和剩余时长计算，卖出和换物按库存及可负担批次计算。 */
  const qtyMax = computed(() => {
    const panel = qtyPanel.value
    if (!panel) return 1
    const row = (state.value?.items || []).find((one) => one.code === panel.code)
    const have = Math.max(0, Number(row?.qty) || 0)
    if (panel.mode === 'USE') return mealQuote.value?.max || 0
    if (panel.mode === 'SUPPLY') return Math.min(have, kitchenLimit(market.value))
    if (panel.mode === 'CONVERT') {
      const offer = itemMap.value[panel.code]?.directedSwap?.find((row) => row.targetItemCode === panel.targetItemCode)
      return offer ? Math.min(9999, Math.floor(have / offer.sourceQty), offer.coins > 0 ? Math.floor(coins.value / offer.coins) : 9999) : 0
    }
    return Math.min(have, 9999)
  })
  const bagAvailable = computed(() => {
    const panel = qtyPanel.value
    if (!panel) return null
    const row = bagGroups.value.flatMap((group) => group.rows).find((row) => row.code === panel.code)
    return bagAvailability(row, panel, qtyMax.value, qtyValue.value)
  })
  /** queued=true 是换物/换钱的「加入队列」:排到队尾,正在做的活不被打断 */
  async function confirmQty(queued = false) {
    const panel = qtyPanel.value
    if (!panel || qtyMax.value < 1) return
    const count = clampQty(qtyValue.value, { max: qtyMax.value })
    const available = bagAvailable.value
    const safe = queued ? available?.tail : available?.free
    if (safe != null && count > safe) {
      const before = queueKey()
      const warning = t(queued ? 'games.homestead.queue.tailSpend' : 'games.homestead.queue.spend', { n: safe, name: itemName(panel.code) })
      const label = t('games.homestead.queue.spendAnyway')
      if (!(await confirmWork(warning, t('games.homestead.queue.stock'), label))) return
      if (before !== queueKey() || panel !== qtyPanel.value) return queueChanged()
    }
    let result
    if (panel.mode === 'SELL') result = await sellItem(panel.code, count)
    else if (panel.mode === 'SUPPLY') result = await runOp((key) => homesteadApi.sell(panel.code, count, key, 'SUPPLY'))
    else if (panel.mode === 'CONVERT' || panel.mode === 'TRADE') result = await runTrade(panel, count, queued)
    else {
      const meal = mealQuote.value
      if (meal?.weaker) {
        const warning = t('games.homestead.growth.mealWeaker', { old: bpToPercent(meal.oldBp), next: bpToPercent(meal.newBp) })
        const label = t('games.homestead.growth.mealExtend')
        if (!(await confirmWork(warning, itemName(panel.code), label)) || panel !== qtyPanel.value) return
      }
      result = await eatItem(panel.code, count)
    }
    // 中途取消插队或请求失败时保留本单，避免重选物品、目标和数量。
    if (result && qtyPanel.value === panel) qtyPanel.value = null
  }

  /** 以物换物 / 议价出售:开工占工作位,每件走完才扣料扣钱、掷点入账 */
  async function runTrade(panel, count, queued = false) {
    const kind = panel.mode === 'CONVERT' ? 'CONVERT' : 'TRADE'
    const tier = Number(itemMap.value[panel.code]?.tier) || 1
    const res =
      panel.mode === 'CONVERT'
        ? await runWork((key) => homesteadApi.convert(panel.code, count, key, queued, panel.targetItemCode), queued)
        : await runWork((key) => homesteadApi.sell(panel.code, count, key, 'BARGAIN', queued), queued)
    if (res) noticeStarted(kind, itemName(panel.targetItemCode || panel.code), serviceEtaMs(kind, tier, count), queued)
    return res
  }

  function openShopQty(row) {
    shopPanel.value = shopPanel.value === row.code ? '' : row.code
    shopQty.value = 1
  }
  /** 兑换上限 = 探险券够买几份(单价 0 不限制,服务端仍会拦) */
  const shopMax = (row) => affordableQty(points.value, Number(row.points) || 0)
  function confirmExchange(row) {
    const count = clampQty(shopQty.value, { max: shopMax(row) })
    shopPanel.value = ''
    runOp((key) => homesteadApi.exchange(row.code, count, key))
  }
  /** 随身行囊:整袋全量提交(差额守恒),取用走 /consume 的 CARRY 来源 */
  const submitCarry = (bag, slots) => runOp((key) => homesteadApi.carry(bag, slots, key))
  const useCarry = (code) => eatItem(code, 1, 'CARRY')
  const redeemFind = async (token, target, queued = false) => {
    const res = await runWork((key) => homesteadApi.redeemFind(token, target, key, queued), queued)
    if (res) noticeStarted('REDEEM', itemName(token), serviceEtaMs('REDEEM', 1, 1), queued)
  }
  // 制造都要读条:开工只占工作位,每做完一件才扣料入账;工具/副手一件一阶,装备可一次排多件
  const craftTool = async (code, useFind = false, queued = false, selections, replace = false) => {
    const tier = tierByTool.value[code] || 0
    const res = await runWork((key) => homesteadApi.tool(code, key, tier, useFind, queued, selections, replace), queued)
    if (res) {
      const name = toolRows.value.find((row) => row.code === code)?.name || code
      noticeStarted('TOOL', name, startedEta(res), queued)
    }
    return res
  }
  const upgradeBuilding = (code, useFind = false) => {
    const level = buildingLevel(code)
    return runOp((key) => homesteadApi.building(code, key, level, useFind))
  }
  const hireWorker = (code, foodItem) => {
    const level = buildingLevel(code)
    return runOp((key) => homesteadApi.buildingWorker(code, key, level, foodItem))
  }
  const investBuilding = (code, items) => {
    const level = buildingLevel(code)
    return runOp((key) => homesteadApi.buildingInvest(code, key, level, items))
  }
  // ---------- 装备 ----------
  const craftGear = async (code, useFind = false, qty = 1, queued = false, selections, feedIds) => {
    const res = await runWork((key) => homesteadApi.craftGear(code, key, useFind, qty, queued, feedIds, selections), queued)
    if (res) noticeStarted('GEAR', pickName(gearMap.value[code], locale.value) || code, startedEta(res), queued)
    return res
  }
  /** 宝石合成:同样是工作、按件读条走工坊队列,产物直接进背包 */
  const craftGem = async (code, qty = 1, queued = false) => {
    const res = await runWork((key) => homesteadApi.craftGem(code, key, qty, queued), queued)
    if (res) noticeStarted('GEAR', pickName(gemMap.value[code], locale.value) || code, startedEta(res), queued)
    return res
  }
  /** 镶嵌:背包 → 槽位,即时免费;取下反向,守恒由服务端保证 */
  const socketGem = (row, slot, gemCode) => runOp((key) => homesteadApi.socketGem(row.id, gemCode, slot, key))
  const removeGem = (row, slot) => runOp((key) => homesteadApi.removeGem(row.id, slot, key))
  /** 强化一手:开工占工作位,走完才掷点扣费改等级;结果随完成回执来 */
  const enhanceGear = async (row, materials = [], minProtectLevel = 0, queued = false) => {
    const res = await runWork((key) => homesteadApi.enhanceGear(row.id, isCharm(row.id), key, materials, minProtectLevel, queued), queued)
    if (res) noticeStarted('ENHANCE', row.name, serviceEtaMs('ENHANCE', row.tier, 1), queued)
    return res
  }
  const repairGear = (row) => runOp((key) => homesteadApi.repairEnhance('GEAR', String(row.id), key))
  const enhanceToolRow = async (tool, materials = [], minProtectLevel = 0, queued = false) => {
    const res = await runWork(
      (key) => homesteadApi.enhanceTool(tool.skill, isCharm('TOOL:' + tool.code), key, materials, minProtectLevel, queued),
      queued,
    )
    if (res) noticeStarted('ENHANCE', tool.name, serviceEtaMs('ENHANCE', tool.tier, 1), queued)
    return res
  }
  const repairTool = async (tool) => {
    const res = await runOp((key) => homesteadApi.repairEnhance('TOOL', tool.code, key))
    // 保养件修具:回执带 maintain,提示用的是哪一件并说清磨损守卫已挂上
    const maintain = res?.enhance?.maintain
    if (maintain) ElMessage.info(t('games.homestead.enhance.repairMaintainDone', { name: itemName(maintain) }))
    return res
  }
  /** 服务加急券:按在途服务的门类自动挑券,一张立刻完成当前这一件 */
  const RUSH_TICKETS = { CONVERT: 'CONVERT_RUSH', TRADE: 'TRADE_RUSH', ENHANCE: 'ENHANCE_RUSH', SALVAGE: 'SALVAGE_RUSH' }
  const rushTicket = computed(() => {
    const code = RUSH_TICKETS[serviceJob.value?.kind]
    if (!code) return null
    return { code, qty: inventory.value[code] || 0, name: itemName(code) }
  })
  const rushService = async () => {
    const kind = serviceJob.value?.kind
    if (!kind || !RUSH_TICKETS[kind]) return null
    return runOp((key) => homesteadApi.rushService(kind, key))
  }
  /** 穿上:按蓝本家族自动落到空格(戒指先左手再右手),不需要先选槽 */
  const wearGear = (row, slot = '') => runOp((key) => homesteadApi.wear(slot, row.id, key))
  /** 穿工具(工具也是装备):主手工具落 WEAPON、副手工具落 OFF_HAND,同格武器自动卸下 */
  const wearTool = (tool, slot = '') => runOp((key) => homesteadApi.wear(slot || tool.wornSlot || '', null, key, tool.code))
  const unwearTool = (slot) => runOp((key) => homesteadApi.wear(slot, null, key))
  const selectHand = (slot) => runOp((key) => homesteadApi.selectHand(slot, key))
  const craftWorkHand = async (row, queued = false) => {
    const res = await runWork((key) => homesteadApi.tool(row.code, key, row.rank, false, queued), queued)
    if (res) noticeStarted('HAND', row.name, startedEta(res), queued)
    return res
  }
  const unwearSlot = (slot) => runOp((key) => homesteadApi.wear(slot.code, null, key))
  const unwearInstance = (row) => runOp((key) => homesteadApi.wear(row.wornSlot, null, key))
  const toggleLock = (row) => runOp((key) => homesteadApi.lockGear(row.id, !row.locked, key))
  const rerollGear = (row) => runOp((key) => homesteadApi.rerollGear(row.id, key))
  const refineGear = (row) => runOp((key) => homesteadApi.refineGear(row.id, key))
  const crownTool = (tool) => runOp((key) => homesteadApi.crownTool(tool.code, key))
  const crownSet = (row) => runOp((key) => homesteadApi.crownSet(row.code, key))
  const autoWear = (focus, skill, stamp) => runOp((key) => homesteadApi.autoGear(focus, key, skill, stamp))
  const saveLoadout = (index) => runOp((key) => homesteadApi.saveLoadout(index, (loadoutNames.value[index] || '').trim(), key))
  const applyLoadout = (index, expected) => runOp((key) => homesteadApi.applyLoadout(index, key, expected))
  /** 新建配装:把当前穿戴整套存成一条,名称之后可改 */
  const createLoadout = () => runOp((key) => homesteadApi.createLoadout(key))

  // ---------- 全部属性 ----------
  /** 只读快照:服务端把装备/词条/套装/工具/副手/料理 buff/行囊/场地全折进 Bonus,界面不自己算 */
  const statSheet = ref(null)
  const statsLoading = ref(false)
  let statsRequest = 0
  const openGearStats = async (skill = '') => {
    const id = ++statsRequest
    statsLoading.value = true
    try {
      const res = await homesteadApi.stats(skill || '')
      if (id === statsRequest) statSheet.value = res || null
    } catch {
      if (id === statsRequest) statSheet.value = null
    } finally {
      if (id === statsRequest) statsLoading.value = false
    }
  }

  async function dismantleGear(row, queued = false) {
    try {
      await ElMessageBox.confirm(
        t('games.homestead.gear.dismantleAsk', { name: row.name, list: row.dismantleText }),
        t('games.homestead.gear.dismantle'),
        {
          type: 'warning',
          customClass: 'hs-dialog',
          confirmButtonText: t('games.homestead.gear.dismantle'),
          cancelButtonText: t('common.cancel'),
        },
      )
    } catch {
      return
    }
    const res = await runWork((key) => homesteadApi.dismantleGear(row.id, key, queued), queued)
    if (res) noticeStarted('SALVAGE', row.name, serviceEtaMs('SALVAGE', row.tier, 1), queued)
  }

  /** 大集买入:成功后提示买到的货品(装备带品质名) */
  async function buyBazaarOffer(offer, qty = 1) {
    if (!offer?.code) return null
    const max = Math.max(1, Number(offer.maxQty) || 1)
    const count = clampQty(qty, { max })
    const result = await runOp((key) => homesteadApi.bazaarBuy(offer.code, count, key))
    if (result) {
      const name = offer.kind === 'GEAR' && offer.qualityName ? `${offer.qualityName}·${offer.name}` : offer.name
      ElMessage.success(t('games.homestead.bazaar.bought', { name, n: count }))
    }
    return result
  }

  /** 卖出装备:即时成交换铜板,价格只读服务端下发的 sellPrice */
  async function sellGear(row) {
    try {
      await ElMessageBox.confirm(
        t(row.sellRollBp ? 'games.homestead.gear.sellAskRoll' : 'games.homestead.gear.sellAsk', {
          name: row.name,
          n: row.sellPrice.toLocaleString(),
          p: row.sellRollBp / 100,
        }),
        t('games.homestead.gear.sell'),
        {
          type: 'warning',
          customClass: 'hs-dialog',
          confirmButtonText: t('games.homestead.gear.sell'),
          cancelButtonText: t('common.cancel'),
        },
      )
    } catch {
      return
    }
    await runOp((key) => homesteadApi.sellGear(row.id, key))
  }

  // ---------- 探险 ----------
  const dispatch = (row, fieldItem) => runOp((key) => homesteadApi.startExpedition(row.code, key, fieldItem))
  function openReport(report) {
    if (!report) return
    reportInfo.value = report
    reportOpen.value = true
  }

  // ---------- 随身行囊:装/卸的格位算术只此一处(组件与文字命令共用) ----------
  function packCarry(bagCode, code, qty = 1) {
    const bag = carryBags.value.find((one) => one.bag === bagCode)
    if (!bag?.cap || !code) return false
    const slots = bag.slots.map((slot) => ({ slot: slot.slot, code: slot.code, qty: Number(slot.qty) }))
    const same = slots.find((slot) => slot.code === code)
    if (same) {
      same.qty += qty
    } else {
      if (slots.length >= bag.cap) return false
      const used = new Set(slots.map((slot) => slot.slot))
      let slot = 1
      while (used.has(slot)) slot++
      slots.push({ slot, code, qty })
    }
    submitCarry(bagCode, slots)
    return true
  }
  function unpackCarry(bagCode, slotNo) {
    const bag = carryBags.value.find((one) => one.bag === bagCode)
    if (!bag || !bag.slots.some((slot) => slot.slot === slotNo)) return false
    const slots = bag.slots
      .filter((slot) => slot.slot !== slotNo)
      .map((slot, i) => ({ slot: i + 1, code: slot.code, qty: Number(slot.qty) }))
    submitCarry(bagCode, slots)
    return true
  }

  // ---------- 文字模式(计划 §12.4) ----------
  // 同一份 state、同一轮询、同一批接口,只换渲染层:排版与命令解析全在 utils/games/homesteadText.js。
  // 本机键按站点惯例带 ihomy: 前缀;同步到账号的键是点分小写(服务端校验键格式)
  const TEXT_LOCAL_KEY = 'ihomy:homestead:text:v1'
  const TEXT_SERVER_KEY = 'homestead.text.v1'
  const TEXT_LOG_MAX = 120
  const route = useRoute()
  /** ?mode=text 深链只决定初始状态,优先级高于偏好;后续切换只写偏好、不改 URL */
  const textDeepLink = String(route.query.mode || '').toLowerCase() === 'text'
  const textMode = ref(false)
  const textLog = ref([])
  /** 上一次快照:用来算「这两次请求之间进了什么货」,第一次加载不出日志 */
  let prevSnapshot = null
  /** 进页时的标题,离页时原样还回去(路由守卫下一次导航还会再设) */
  let titleBeforeText = ''

  const clockNow = () => new Date().toTimeString().slice(0, 8)
  function pushTextLog(entry) {
    if (!entry || !entry.text) return
    textLog.value.push({ time: clockNow(), ...entry })
    if (textLog.value.length > TEXT_LOG_MAX) textLog.value.splice(0, textLog.value.length - TEXT_LOG_MAX)
  }

  /** html.ht-mode 关掉光影与装饰层;标签页标题在文字模式下只留 ihomy */
  function applyTextChrome(on) {
    const root = globalThis.document?.documentElement
    if (root) root.classList.toggle('ht-mode', !!on)
    globalThis.document?.title && (globalThis.document.title = on ? 'ihomy' : t('games.homestead.title'))
  }
  function setTextMode(on) {
    const next = !!on
    if (next === textMode.value) return
    textMode.value = next
    if (next) clearGains()
    applyTextChrome(next)
    writePref(TEXT_LOCAL_KEY, TEXT_SERVER_KEY, next ? '1' : '0')
  }

  const textBlocks = computed(() => {
    if (!textMode.value) return []
    const groups = groupedSkills(skillRows.value).map(({ key, entries }) => ({
      key,
      title: t('games.homestead.workshop.' + key),
      rows: entries.map((row) => {
        const raw = (state.value?.skills || []).find((one) => one.code === row.code)
        return { code: row.code, name: row.name, level: row.level, maxed: row.maxed, xp: raw?.xp || 0, need: raw?.xpToNext || 0 }
      }),
    }))
    // 技能行点一下就切到这门技能(服务门的换物/换钱/强化只在图形页有界面,这里不给动作)
    const skillPickSeq = []
    for (const group of groups) {
      if (!group.rows.length) continue
      skillPickSeq.push(null)
      for (const row of group.rows) {
        skillPickSeq.push(['gather', 'process'].includes(group.key) ? { type: 'skill', code: row.code } : null)
      }
    }
    const pct = workPercent(currentTimer.value, nowTick.value)
    const workRows = currentAction.value
      ? workLines({
          name: pickName(currentAction.value, locale.value),
          progressText: currentCostText.value,
          done: pct,
          total: 100,
          detail: t('games.homestead.actionMeta', { s: perText(currentPerMs.value), xp: currentXp.value }),
        })
      : serviceJob.value
        ? workLines({
            name: serviceKindText(serviceJob.value.kind) + ' · ' + serviceTargetName.value,
            progressText: currentCostText.value,
            done: pct,
            total: 100,
            detail: t('games.homestead.serviceJob.meta', {
              s: perText(serviceJob.value.perMs),
              done: serviceProgress.value.done,
              qty: serviceProgress.value.qty,
            }),
          })
        : [t('games.homestead.textMode.idle')]
    // 战斗只从战斗页发起,文字模式也不列战斗动作(入口合并)
    const listedActions = actionRows.value.filter((row) => !row.battle)
    const actionTextRows = actionLines(
      listedActions.map((row, i) => ({
        index: i + 1,
        name: row.name,
        timeText: row.per + 's',
        xpText: row.xp + 'xp',
        locked: row.state === 'LOCKED' || row.state === 'BUILDING',
        lockedText: t('games.homestead.textMode.locked', { n: row.level }),
        running: row.current,
      })),
      { running: t('games.homestead.textMode.running'), lockedPrefix: '' },
    )
    // 背包一行一件,行尾按可用性给 [卖][用][装],点一下按 1 份执行(卖/用二次确认)
    const bagRows = bagGroups.value
      .flatMap((group) => group.rows)
      .sort((a, b) => b.qty - a.qty)
      .slice(0, 40)
      .map((row) => {
        const ops = []
        if (row.price > 0) ops.push({ label: t('games.homestead.sell'), action: { type: 'bag', op: 'SELL', code: row.code } })
        if (row.consumable) ops.push({ label: t('games.homestead.use'), action: { type: 'bag', op: 'USE', code: row.code } })
        if (itemMap.value[row.code]?.carry)
          ops.push({ label: t('games.homestead.carry.add'), action: { type: 'bag', op: 'PACK', code: row.code } })
        return { text: '  ' + padWide(row.name, 14) + 'x' + row.qty, ops, tone: row.boosted ? 'level' : '' }
      })
    const carryTitle = carryBags.value
      .map((bag) => bag.bonusText)
      .filter(Boolean)
      .join(' ')
    // 随身一格一行:有东西的给 [卸下],空格只写「空」
    const carryHead = [...carryBags.value.map((bag) => `${bag.label} ${bag.status || bag.slots.length + '/' + bag.cap}`), carryTitle]
      .filter(Boolean)
      .join('   ')
    const carrySlotRows = []
    for (const bag of carryBags.value) {
      const short = bag.bag === 'DRINK' ? '饮' : '食'
      for (const slot of bag.slots) {
        carrySlotRows.push({
          text: `  [${short}${slot.slot}] ${slot.name} x${slot.qty}`,
          ops: [{ label: t('games.homestead.carry.off'), action: { type: 'carry', bag: bag.bag, slot: slot.slot } }],
        })
      }
      for (let i = 1; i <= Math.max(0, bag.cap - bag.slots.length); i++) {
        carrySlotRows.push({ text: `  [${short}${bag.slots.length + i}] ${t('games.homestead.carry.empty')}`, tone: 'dim' })
      }
    }
    const questRows = questLines(
      questSlotRows.value.map((row, position) => ({
        index: position + 1,
        name: row.name,
        meta: row.targetText,
        progress: row.progress,
        total: row.total,
        note: row.note,
      })),
    )
    // 任务行行尾给可点的「领取」/「前往」,其余状态只读
    const questOpsOf = (row) => {
      if (row.claimable) return [{ label: t('games.homestead.quest.claim'), action: { type: 'questClaim', slot: row.slot } }]
      if (row.goable) return [{ label: t('games.homestead.quest.go'), action: { type: 'questGo', slot: row.slot } }]
      return []
    }
    // 现在付得起材料/铜板、又没在施工的场地:行尾 [建造]/[升级] 直接开工,[省事] 走引子
    const buildRows = buildingRows.value
      .filter((row) => !row.phaseText && !row.maxed && (row.ok || row.alternate?.ok))
      .map((row) => ({
        text:
          '  ' +
          padWide(row.name, 12) +
          t('games.homestead.yard.level', { n: row.level, max: row.maxLevel }) +
          '  ' +
          row.costText +
          (row.lackText ? '  ' + t('games.homestead.costLack', { list: row.lackText }) : ''),
        ops: [
          {
            label: t(row.level > 0 ? 'games.homestead.yard.upgrade' : 'games.homestead.yard.build'),
            action: { type: 'building', code: row.code },
          },
          ...(row.alternate?.ok
            ? [
                {
                  label: t('games.homestead.services.useFind', { name: row.alternate.name }),
                  action: { type: 'building', code: row.code, useFind: true },
                },
              ]
            : []),
        ],
      }))
    return [
      {
        key: 'skills',
        title: t('games.homestead.textMode.skills'),
        rows: skillLines(groups).map((text, i) => ({ text, action: skillPickSeq[i] })),
      },
      ...(buildingRows.value.some((site) => site.phaseText)
        ? [
            {
              key: 'construction',
              title: t('games.homestead.yard.title'),
              rows: buildingRows.value
                .filter((site) => site.phaseText)
                .map((site) => ({
                  text: [site.name, site.phaseText, site.scheduleText, site.finishText].filter(Boolean).join(' · '),
                })),
            },
          ]
        : []),
      ...(buildRows.length ? [{ key: 'build', title: t('games.homestead.textMode.build'), rows: buildRows }] : []),
      {
        key: 'work',
        title: t('games.homestead.textMode.work'),
        rows: [
          ...workRows.map((text, i) => ({
            text,
            bar: i === 0 ? { pct } : null,
            // 点「收工」行首的按钮停下;进度行本身保持 progressbar 语义
            ops:
              i === 0 && (currentAction.value || serviceJob.value) ? [{ label: t('games.homestead.stop'), action: { type: 'stop' } }] : [],
          })),
          // 队头已经在上一行,这里只补「接下来」那几件
          ...queueLines(queueRows.value, {
            title: t('games.homestead.queue.title'),
            slots: queueSlots.value,
            endless: t('games.homestead.queue.endless'),
          }).map((text) => ({ text })),
        ],
      },
      {
        key: 'actions',
        title: t('games.homestead.textMode.actions'),
        rows: actionTextRows.flatMap((text, i) => {
          const row = listedActions[i]
          return [
            {
              text,
              // 可开工点整行就开始,进行中的点一下收工
              action: row.state === 'READY' ? { type: 'action', code: row.code } : row.current ? { type: 'stop' } : null,
            },
            ...(row.battleText ? [{ text: [row.battleText, t('games.homestead.weakTo', { types: row.weakText })].join(' · ') }] : []),
            ...row.rareRows.map((rare) => ({
              text: t('games.homestead.actionRare', { p: rare.percent, list: rare.text }),
              action: { type: 'inspect', code: rare.item },
              tone: 'rare',
            })),
            ...row.essenceRows.map((essence) => ({
              text: t('games.homestead.actionEssence', { p: essence.percent, list: essence.name }),
              action: { type: 'inspect', code: essence.item },
              tone: 'rare',
            })),
          ]
        }),
      },
      {
        key: 'hands',
        title: t('games.homestead.hands.title'),
        rows: [
          ...slotRows.value
            .filter((row) => row.tool || (row.gear && row.attackType))
            .map((row) => ({
              // 工具也是装备:穿在手上的工具要跟武器一样列出来,不能只剩空手
              text: (row.tool ? [row.name, row.tool.name, row.tool.bonusText || ''] : [row.name, row.gear.name, styleName(row.attackType)])
                .concat(row.active ? [t('games.homestead.hands.selected')] : [])
                .filter(Boolean)
                .join(' · '),
              action: row.gear && row.attackType ? { type: 'attackHand', code: row.code } : null,
            })),
          ...offhandRows.value.map((row) => ({
            text: [row.name, row.recipeEffect, row.pending || row.gate, row.cost].filter(Boolean).join(' · '),
            action: row.ready && !row.pending ? { type: 'workHand', code: row.code } : null,
          })),
        ],
      },
      {
        key: 'bag',
        title: t('games.homestead.textMode.bag'),
        rows: bagRows.length ? bagRows : [{ text: '  —', tone: 'dim' }],
      },
      {
        key: 'carry',
        title: t('games.homestead.textMode.carry'),
        rows: carryHead ? [{ text: '  ' + carryHead }, ...carrySlotRows] : carrySlotRows,
      },
      {
        key: 'quest',
        title: t('games.homestead.textMode.quest'),
        rows: [
          {
            text:
              '  ' +
              t('games.homestead.textMode.questToken', {
                n: compact(questInfo.value.taskToken || 0),
                time: questResetText.value,
              }),
          },
          ...questRows.map((text, i) => ({ text, ops: questOpsOf(questSlotRows.value[i]) })),
        ],
      },
    ]
  })
  const textLogRows = computed(() => textLog.value.map((entry) => ({ text: logLine(entry), tone: entry.tone })))

  /** 共用确认弹窗，提示队列与资产变动 */
  async function confirmWork(message, title, confirmText) {
    try {
      const body =
        typeof message === 'string' && message.includes('\n')
          ? h(
              'div',
              { class: 'hs-confirm-lines' },
              message.split('\n').map((line) => h('div', line)),
            )
          : message
      await ElMessageBox.confirm(body, title, {
        type: 'warning',
        customClass: 'hs-dialog',
        confirmButtonText: confirmText,
        cancelButtonText: t('common.cancel'),
      })
      return true
    } catch {
      return false
    }
  }

  /** 背包行尾的 [卖][用][装]:卖/用按 1 份执行并先确认,装是搬进随身(可逆) */
  async function pickBag(action) {
    if (busy.value) return
    const code = action.code
    const def = itemMap.value[code] || {}
    if (action.op === 'PACK') {
      const bagCode = def.category === 'DRINK' ? 'DRINK' : 'FOOD'
      if (packCarry(bagCode, code, 1)) return
      const bag = carryBags.value.find((one) => one.bag === bagCode)
      const label = t('games.homestead.carry.' + (bagCode === 'DRINK' ? 'skin' : 'box'))
      pushTextLog({ text: bag?.hint || t('games.homestead.textMode.noRoom', { bag: label }), tone: 'warn' })
      return
    }
    const sell = action.op === 'SELL'
    const verb = t(sell ? 'games.homestead.sell' : 'games.homestead.use')
    const ok = await confirmWork(
      t(sell ? 'games.homestead.textMode.sellAsk' : 'games.homestead.textMode.useAsk', { name: itemName(code) }),
      verb,
      verb,
    )
    if (!ok) return
    if (sell) sellItem(code, 1)
    else eatItem(code, 1)
  }

  /** 场地行尾的 [建造]/[升级]/[省事]:先确认再交付,竣工仍由服务端按时间推 */
  async function pickBuilding(action) {
    if (busy.value) return
    const row = buildingRows.value.find((one) => one.code === action.code)
    if (!row) return
    const useFind = !!action.useFind
    if (useFind ? !row.alternate?.ok : !row.ok) return
    const title = t(row.level > 0 ? 'games.homestead.yard.upgrade' : 'games.homestead.yard.build')
    const ok = await confirmWork(
      t('games.homestead.textMode.buildAsk', {
        name: row.name,
        level: row.level + 1,
        cost: useFind
          ? row.alternate.text
          : [row.costText, ...row.materials.map((m) => itemName(m.item) + ' ×' + m.qty)].join(listSep.value),
      }),
      title,
      title,
    )
    const latest = buildingRows.value.find((one) => one.code === row.code)
    if (ok && !busy.value && latest?.level === row.level && (useFind ? latest.alternate?.ok : latest.ok)) {
      return upgradeBuilding(row.code, useFind)
    }
  }

  /** 点文字行:动作行点一下就等于按 1–9(锁住的没动作) */
  function onTextPick(action) {
    if (!action) return
    if (action.type === 'inspect') inspectItem(action.code)
    else if (action.type === 'attackHand') selectHand(action.code)
    else if (action.type === 'workHand') {
      const row = offhandRows.value.find((one) => one.code === action.code)
      if (row?.ready && !row.pending) craftWorkHand(row)
    } else if (action.type === 'stop') stopAction()
    else if (action.type === 'action') startAction(action.code)
    else if (action.type === 'carry') unpackCarry(action.bag, action.slot)
    else if (action.type === 'questClaim') claimQuest(action.slot)
    else if (action.type === 'bag') pickBag(action)
    else if (action.type === 'building') pickBuilding(action)
  }

  function textNoItem(name) {
    pushTextLog({ text: t('games.homestead.textMode.noItem', { name }), tone: 'warn' })
  }

  /** 提示符命令:买/卖/用/装/卸/做/停,校验与图形模式共用同一批接口 */
  function runTextCommand(text) {
    const cmd = parseCommand(text)
    if (!cmd) return
    if (cmd.kind === 'UNKNOWN') {
      pushTextLog({ text: t('games.homestead.textMode.unknown') + ': ' + cmd.raw, tone: 'warn' })
      return
    }
    if (cmd.kind === 'STOP') {
      stopAction()
      return
    }
    if (cmd.kind === 'START') {
      if (actionRows.value.some((one) => one.name === cmd.name && one.battle)) {
        pushTextLog({ text: t('games.homestead.textMode.battleOnly'), tone: 'warn' })
        return
      }
      const row = actionRows.value.find((one) => one.name === cmd.name)
      if (!row) return textNoItem(cmd.name)
      startAction(row.code)
      return
    }
    if (cmd.kind === 'UNPACK') {
      const bag = cmd.bag ? carryBags.value.find((one) => one.bag === cmd.bag) : null
      const target = bag && bag.slots.some((slot) => slot.slot === cmd.slot)
      if (!target) {
        pushTextLog({ text: t('games.homestead.textMode.noItem', { name: t('games.homestead.textMode.carry') }), tone: 'warn' })
        return
      }
      unpackCarry(cmd.bag, cmd.slot)
      return
    }
    const bagRow = (state.value?.items || []).find((row) => itemName(row.code) === cmd.name)
    if (cmd.kind === 'SELL') {
      if (!bagRow) return textNoItem(cmd.name)
      sellItem(bagRow.code, clampQty(cmd.qty, { max: Number(bagRow.qty) || 1 }))
      return
    }
    if (cmd.kind === 'USE') {
      if (!bagRow) return textNoItem(cmd.name)
      eatItem(bagRow.code, clampQty(cmd.qty, { max: Math.min(Number(bagRow.qty) || 1, USE_MAX) }))
      return
    }
    if (cmd.kind === 'PACK') {
      const item = carryables.value.find((row) => row.name === cmd.name)
      if (!item) return textNoItem(cmd.name)
      const bagCode = item.category === 'DRINK' ? 'DRINK' : 'FOOD'
      const count = clampQty(cmd.qty, { max: Number(item.qty) || 1 })
      if (!packCarry(bagCode, item.code, count)) {
        const bag = carryBags.value.find((one) => one.bag === bagCode)
        const label = t('games.homestead.carry.' + (bagCode === 'DRINK' ? 'skin' : 'box'))
        pushTextLog({ text: bag?.hint || t('games.homestead.textMode.noRoom', { bag: label }), tone: 'warn' })
      }
      return
    }
    if (cmd.kind === 'BUY') {
      const row = shopRows.value.find((one) => one.name === cmd.name)
      if (!row) return textNoItem(cmd.name)
      runOp((key) => homesteadApi.exchange(row.code, clampQty(cmd.qty, { max: shopMax(row) }), key))
    }
  }

  /** Alt+T 切文字/图形;文字模式下 1–9 选动作、空格暂停/继续(焦点在输入框时不接管) */
  function onTextHotkey(event) {
    const el = event.target
    if (el?.closest?.('[role="dialog"]')) return
    const tag = el && el.tagName ? el.tagName : ''
    const typing = tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || !!el?.isContentEditable
    if (event.altKey && !event.ctrlKey && !event.metaKey && String(event.key || '').toLowerCase() === 't') {
      if (typing) return
      event.preventDefault()
      setTextMode(!textMode.value)
      return
    }
    if (!textMode.value || pane.value !== 'WORK' || typing || event.altKey || event.ctrlKey || event.metaKey) return
    if (/^[1-9]$/.test(event.key)) {
      const row = actionRows.value[Number(event.key) - 1]
      if (row && row.state === 'READY') {
        event.preventDefault()
        startAction(row.code)
      }
      return
    }
    if (event.code === 'Space') {
      event.preventDefault()
      if (currentAction.value) stopAction()
      else {
        const ready = actionRows.value.find((row) => row.state === 'READY')
        if (ready) startAction(ready.code)
      }
    }
  }

  // ---------- 生命周期 ----------
  let tickTimer = 0
  let pollTimer = 0

  const tick = () => {
    if (document.hidden) return
    const now = performance.now()
    if (now - nowTick.value >= 1000) nowTick.value = now
    // 建造、研习和升品不占工作位。空闲或切到其他页也在到期时对账，服务端确认后才升阶。
    if (Date.now() - syncedAt <= DUE_SYNC_GAP_MS) return
    const timer = currentTimer.value
    const tripDue = activeTrip.value?.endsAt <= arenaClock.value
    const projectDue = nextFinish.value <= arenaClock.value
    if (projectDue || tripDue || (timer && now >= timer.start + timer.unit)) refreshState()
    else if (queueRows.value[0]?.battle && queueRows.value[0].nextAt > 0 && queueRows.value[0].nextAt <= arenaClock.value) refreshState()
  }
  const onVisibility = () => {
    if (document.visibilityState === 'visible') refreshState()
    else clearGains()
  }

  onMounted(async () => {
    loadState()
    tickTimer = window.setInterval(tick, TICK_MS)
    pollTimer = window.setInterval(refreshState, POLL_MS)
    document.addEventListener('visibilitychange', onVisibility)
    window.addEventListener('focus', refreshState)
    window.addEventListener('keydown', onTextHotkey)
    titleBeforeText = document.title
    textMode.value = textDeepLink || readPref(TEXT_LOCAL_KEY) === '1'
    applyTextChrome(textMode.value)
    // 跨设备同步:服务端偏好优先(深链除外);游客在 syncPref 内部被挡掉,只留本机
    const remote = await syncPref(TEXT_LOCAL_KEY, TEXT_SERVER_KEY)
    if (remote != null && !textDeepLink) {
      textMode.value = remote === '1'
      applyTextChrome(textMode.value)
    }
  })

  onBeforeUnmount(() => {
    window.clearInterval(tickTimer)
    window.clearInterval(pollTimer)
    document.removeEventListener('visibilitychange', onVisibility)
    window.removeEventListener('focus', refreshState)
    window.removeEventListener('keydown', onTextHotkey)
    // 离页时把 ht-mode 与标题盖回去(路由守卫会在下一次导航再设标题)
    document.documentElement.classList.remove('ht-mode')
    if (document.title === 'ihomy') document.title = titleBeforeText || t('games.homestead.title')
  })

  return {
    AUTO_FOCUS,
    gatheringRows,
    gatheringJobs,
    salvageRows,
    starProgress: computed(() => state.value?.starRoutes || []),
    discoveryRows: computed(() => state.value?.gatheringDiscoveries || []),
    claimDiscoveries: async () => {
      const result = await runOp((key) => homesteadApi.claimDiscoveries(key))
      const names = Object.entries(result?.discoveryClaimed || {}).map(([code, n]) => itemName(code) + ' ×' + n)
      if (names.length) ElMessage.success(t('games.homestead.growth.claimedItems', { items: names.join(listSep.value) }))
    },
    readStars: (route) => runOp((key) => homesteadApi.readStars(route, key)),
    visitRiver: (data) => runOp((key) => homesteadApi.visitRiver(data, key)),
    visitTrail: (data) => runOp((key) => homesteadApi.visitTrail(data, key)),
    visitWild: (data) => (data ? runOp((key) => homesteadApi.visitWild(data, key)) : homesteadApi.wild()),
    wildRevision: computed(() => state.value?.wildRevision),
    campaignResting,
    expansions: computed(() => state.value?.expansions || {}),
    trailRevision: computed(() => state.value?.trailRevision),
    trailSupply: computed(() => state.value?.trailSupply),
    trailSpeeds,
    ferryStarted: computed(() => (state.value?.skills || []).some((row) => row.kind === 'GATHER' && row.riverBonus?.speedBp > 0)),
    learnedPatterns: computed(() => player.value.blueprints || []),
    trailWood: computed(() => (player.value.blueprints || []).includes('BP_TRAIL_WOOD_A')),
    trailDelivered: computed(() =>
      state.value?.trailDelivered != null
        ? state.value.trailDelivered > 0
        : (player.value.blueprints || []).some((code) => code.startsWith('BP_TRAIL_')),
    ),
    victories: computed(() => Number(player.value.totalWins) || 0),
    riverRevision: computed(() => state.value?.riverRevision),
    riverBenefits,
    visitStars: (route) => runOp((key) => homesteadApi.visitStars(route, key)),
    mergeBlueprint: (code, first, second, queued = false) =>
      runWork((key) => homesteadApi.mergeGear(first, second, key, code, queued), queued),
    assignApprentice: (skill, action, config) => runOp((key) => homesteadApi.assignApprentice(skill, action, config, key)),
    changeStance: (gearId, stance) => runOp((key) => homesteadApi.gearStance(gearId, stance, key)),
    snapshotTime: computed(() => state.value?.serverNow),
    campaign,
    professions,
    dungeons,
    difficulties: computed(() => content.value?.difficulties || []),
    deepDungeons,
    arenaClock,
    runDungeon,
    queueDungeon,
    actionMap,
    gearMap,
    battle,
    combatSkills,
    battleTable,
    dungeonTab,
    ackBattle,
    saveCombatSlots,
    learnCombatSkill,
    skillName,
    loadState,
    pickName,
    bpToPercent,
    dismantleGear,
    sellGear,
    sellItem,
    inspection,
    walletRows,
    chestRows,
    guide,
    guideFor,
    targetLabel,
    codex,
    bookSources,
    content,
    inspectItem,
    planWork,
    planMaterials,
    serviceFinds,
    gearInstRows,
    gearSellable,
    locale,
    shellEl,
    isFullscreen,
    loading,
    loadError,
    busy,
    pane,
    selectedSkill,
    filterFamily,
    filterSchool,
    gearSchools: GEAR_SCHOOLS,
    offlineOpen,
    offlineInfo,
    reportOpen,
    reportInfo,
    openedOpen,
    loadoutNames,
    setLoadoutName,
    coins,
    points,
    power,
    attributeSummary,
    combat,
    attackStyle,
    index,
    currentCode,
    compact,

    gearFamilies,
    loadoutFree,
    rerollCostText,
    crownMeta,
    crownToolCostText,
    crownSetCostText,
    itemName,
    slotName,
    attrsTextOf,
    skillRows,
    currentAction,
    currentSkillKind,
    workingSkill,
    activeSkill,
    currentIcon,
    currentCostText,
    currentXp,
    currentYieldText,
    workGains,
    workTotals,
    workSkillXp,
    bonus,
    bonusProviderNames,
    currentMaterialsOut,
    currentRunsText,
    currentTimer,
    serviceJob,
    serviceTargetName,
    serviceKindText,
    serviceRunRows,
    serviceRunText,
    serviceEtaText,
    etaText,
    durationText,
    buffRows,
    mealLimits,
    mealQuote,
    aidHint,
    bagAvailable,
    actionRows,
    siteActions,
    idleChoices,
    inventory,
    bazaar,
    bazaarOffers,
    bazaarMarkets,
    bazaarResetText,
    bazaarSellRows,
    bazaarGearRows,
    buyBazaarOffer,
    market,
    marketBonusPercent,
    marketOrders,
    marketResetText,
    bagGroups,
    protectionOptions,
    protectionRules,
    itemKinds,
    carryBags,
    carryables,
    carryAutoText,
    toolRows,
    offhandRows,
    workHands,
    selectHand,
    craftWorkHand,
    slotRows,
    setRows,
    loadoutRows,
    loadoutNext,
    charmQty,
    isCharm,
    toggleCharm,
    gearRows,
    ascendPanel,
    ascendPick,
    ascendPads,
    upgradeLabel,
    openAscend,
    togglePad,
    ascendCostText,
    confirmAscend,
    mergePanel,
    mergePick,
    mergePartners,
    openMerge,
    toggleMergePartner,
    confirmMerge,
    // 强化页的预选实例(任务装备条点「强化」时带过去,页内选中后当次用完即清)
    enhanceFocus,
    craftRows,
    gemRows,
    research,
    researchGear,
    buildingRows,
    expedition,
    activeTrip,
    activeRegionName,
    tripTimer,
    tripRemaining,
    expResetText,
    questInfo,
    questResetText,
    questSlotRows,
    blockSkillRows,
    blockSkillOptions,
    taskGearRows,
    exchangeRows,
    acceptQuest,
    claimQuest,
    abandonQuest,
    refreshQuest,
    deleteQuest,
    setBlockSlot,
    setBlockCombat,
    claimVisitorRow,
    questGift,
    exchangeQuestRow,
    apprentice,
    hireApprentice,
    collectApprentice,
    dismissApprentice,
    upgradeApprentice,
    assignApprenticePipeline,
    saveApprenticePipeline,
    deleteApprenticePipeline,
    expandApprenticePipeline,
    weekly,
    weeklyResetText,
    claimWeekly,
    regionRows,
    shopRows,
    riverWallet,
    loadRiverWallet,
    tripHistory,
    reportName,
    reportSteps,
    reportItems,
    reportGear,
    reportBlueprints,
    openedRows,
    offlineTime,
    offlineItemRows,
    offlineXpRows,
    startAction,
    enqueueAction,
    enqueuePlan,
    expandQueue,
    moveQueueRow,
    removeQueueRow,
    changeQueueTimes,
    clearQueue,
    queueRows,
    queueSlots,
    queueMax,
    queueExpandCost,
    queueFull,
    stopAction,
    qtyPanel,
    qtyValue,
    shopPanel,
    shopQty,
    openQty,
    qtyMax,
    confirmQty,
    openShopQty,
    shopMax,
    confirmExchange,
    useCarry,
    redeemFind,
    craftTool,
    upgradeBuilding: (code, useFind) => pickBuilding({ code, useFind }),
    hireWorker,
    investBuilding,
    craftGear,
    craftGem,
    socketGem,
    removeGem,
    enhanceGear,
    repairGear,
    enhanceToolRow,
    repairTool,
    rushTicket,
    rushService,
    wearGear,
    wearTool,
    unwearTool,
    unwearSlot,
    unwearInstance,
    toggleLock,
    rerollGear,
    refineGear,
    crownTool,
    crownSet,
    autoWear,
    saveLoadout,
    applyLoadout,
    createLoadout,
    loadoutMax,
    statSheet,
    statsLoading,
    openGearStats,
    dispatch,
    openReport,
    packCarry,
    unpackCarry,
    textMode,
    setTextMode,
    textBlocks,
    textLogRows,
    onTextPick,
    runTextCommand,
    devTools,
    devMaxLevel,
    devRarities,
    devItems,
    devSkills,
    devToolList,
    devGears,
    devSetItem,
    devSetWallet,
    devSetSkill,
    devSetTool,
    devGrantGear,
    devReset,
  }
}
