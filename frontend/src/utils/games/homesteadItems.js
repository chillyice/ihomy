// Index the same recipes the server uses so a changed ingredient changes its guide too.
export function itemRoutes(content) {
  const routes = Object.fromEntries((content?.items || []).map((item) => [item.code, { sources: [], uses: [] }]))
  function link(rows, side, kind, def, level) {
    for (const { item } of rows || []) {
      const list = routes[item]?.[side]
      if (list && !list.some((entry) => entry.kind === kind && entry.def?.code === def.code && entry.level === level)) {
        list.push({ kind, def, level })
      }
    }
  }
  const jobs = new Map((content?.production?.gatheringJobs || []).map((job) => [job.code, job]))
  const byAction = new Map(
    [...(content?.production?.compatibilityActions || []), ...(content?.actions || [])].map((row) => [row.code, row]),
  )
  const discoveries = new Set()
  for (const listed of content?.actions || []) {
    const job = jobs.get(listed.code)
    if (job?.targets.length > 1) {
      for (const target of job.targets) {
        const action = byAction.get(target.action)
        if (action) link(action.yields, 'sources', 'action', action)
      }
      continue
    }
    const action = listed
    link(action.yields, 'sources', 'action', action)
    link(action.rares, 'sources', 'rare', action)
    // 同阶几种采集目标共享一个进度，精通工法各自累积。发现无法按配方定量备料。
    for (const drop of action.discoveries || []) {
      const key = drop.key || [action.skill, action.level, drop.item].join('/')
      if (discoveries.has(key) || !routes[drop.item]) continue
      discoveries.add(key)
      routes[drop.item].sources.push({ kind: 'discovery', def: action, level: action.level, key })
    }
    link(action.inputs, 'uses', 'action', action)
  }
  // 技能精华:每一门技能的任意工作都按 ppm 掉精华,聚合成一个「来源」
  for (const action of content?.actions || []) {
    const essence = action.essence?.item
    if (!essence || !action.skill) continue
    const list = routes[essence]?.sources
    if (!list) continue
    let row = list.find((entry) => entry.kind === 'essence' && entry.skill === action.skill)
    if (!row) {
      row = { kind: 'essence', skill: action.skill, actions: [] }
      list.push(row)
    }
    row.actions.push(action)
  }

  // 怪物单独下发(不绑技能),图鉴按码合并后仍能取到战斗与掉落
  const actions = new Map([...(content?.actions || []), ...(content?.monsters || [])].map((action) => [action.code, action]))
  for (const dungeon of content?.dungeons || []) {
    for (const monster of [...dungeon.monsters, dungeon.boss]) {
      const action = actions.get(monster)
      if (!action?.battle) continue
      const encounter = {
        code: dungeon.code + '/' + monster,
        map: dungeon.code,
        monster,
        name: dungeon.name + ' · ' + action.battle.name,
        nameEn: dungeon.nameEn + ' · ' + action.battle.nameEn,
      }
      link(action.yields, 'sources', 'dungeon', encounter)
      link(action.rares, 'sources', 'dungeon', encounter)
    }
  }
  for (const gear of content?.equipment || []) {
    link(gear.craft?.materials, 'uses', 'craft', gear)
    link(gear.alternate?.materials, 'uses', 'craft', gear)
    link(gear.dismantle, 'sources', 'dismantle', gear)
  }
  for (const [defs, kind] of [
    [content?.tools, 'tool'],
    [content?.buildings, 'building'],
  ]) {
    for (const def of defs || []) {
      def.steps.forEach((step, i) => {
        link(step.materials, 'uses', kind, def, i + 1)
        link(step.alternate?.materials, 'uses', kind, def, i + 1)
      })
    }
  }
  for (const recipe of content?.researchCosts || []) link(recipe.materials, 'uses', 'research', { code: 'research' }, recipe.tier)
  const rarities = new Map((content?.rarities || []).map((rarity) => [rarity.code, rarity]))
  for (const recipe of content?.ascensionCosts || []) {
    const quality = rarities.get(recipe.quality)
    if (!quality) continue
    for (const { item } of recipe.materials) {
      const uses = routes[item]?.uses
      if (!uses) continue
      let use = uses.find((entry) => entry.kind === 'ascendQuality' && entry.def.code === quality.code)
      if (!use) {
        use = { kind: 'ascendQuality', def: quality, tiers: [] }
        uses.push(use)
      }
      use.tiers.push(recipe.gearTier)
    }
  }
  for (const level of content?.enhance?.levels || []) link(level.materials, 'uses', 'enhance', { code: 'enhance' }, level.level)
  for (const region of content?.regions || []) {
    link(region.supplies, 'uses', 'region', region)
    for (const event of region.events || []) link(event.loot, 'sources', 'region', region)
  }
  for (const shop of content?.shops || []) {
    if (shop.item) link([{ item: shop.item }], 'sources', 'shop', shop)
    link(shop.pool, 'sources', 'shop', shop)
  }
  return routes
}

/** 旧掉落装备只用于兼容存档。它的新版图样由来源码关联，不能把它当作仍在直接掉落。 */
export function equipmentSources(gear, definitions = []) {
  const links = []
  const pattern = gear.source === 'DROP' ? definitions.find((row) => row.blueprintSource === 'REWARD:' + gear.code) : gear
  if (pattern?.blueprintCode && pattern.blueprintSource !== 'BASIC') {
    links.push({
      key: pattern.blueprintType === 'MERGE' ? 'remake.merge' : 'remake.viewPattern',
      target: { type: 'blueprint', code: pattern.blueprintCode },
    })
  }
  if (gear.craft && gear.craftSkill && gear.source !== 'MERGE') {
    links.push({ key: 'guide.craft', target: guideTarget({ kind: 'craft', def: gear }) })
  } else if (gear.source === 'TASK') {
    links.push({ key: 'guide.quest', target: guideTarget({ kind: 'quest' }) })
  }
  return links
}

/** 图样的获取方式。按原图册保留野外地图和手札章节目标。 */
export function patternRoutes(entry, content) {
  const source = entry?.source
  if (!source || source === 'BASIC') return []
  if (source === 'RIVER') return [{ label: 'tabRiver', type: 'pane', code: 'RIVER', focus: entry.output.slice(6) }]
  if (source === 'TRAIL') {
    const [, skill, part] = entry.output.split('_')
    return [{ label: 'tabTrail', type: 'trail', skill, tab: 'book', step: ['A', 'B', 'PAIR'].indexOf(part) + 1 }]
  }
  if (source === 'WILD') {
    const id = Number(entry.output.split('_').at(-1))
    const map = Math.floor(id / 4)
    // 未完成合并图样时，先让玩家补另一条支路。
    const enemy = id % 4 === 3 && !entry.unlocked ? undefined : id % 4 < 2 ? id : id % 4 === 2 ? id + 1 : id - 1
    return [{ label: 'tabWild', type: 'wild', map, enemy }]
  }
  const fight = { label: 'tabDungeon', type: 'pane', code: 'DUNGEON' }
  const trip = { label: 'tabExplore', type: 'pane', code: 'EXPLORE' }
  if (source.startsWith('REWARD:')) {
    const original = source.slice('REWARD:'.length)
    const routes = []
    const match = (content?.dungeons || []).find((map) => map.tier >= entry.rewardTier && content.findRates?.clear?.[map.code])
    if (match) routes.push({ ...fight, map: match.code, monster: match.boss, region: match })
    for (const area of content?.regions || []) {
      if (area.gearPool?.includes(original)) routes.push({ ...trip, focus: area.code, region: area })
    }
    for (const box of content?.shops || []) {
      if (box.kind === 'CHEST' && box.patternPpm > 0 && box.gearRolls > 0)
        routes.push({ label: 'tabShop', type: 'pane', code: 'SHOP', focus: box.code, box })
    }
    return routes
  }
  if (source === 'QUEST' || source === 'TASK_BRACER') return [{ label: 'tabQuest', type: 'pane', code: 'QUEST' }]
  if (source === 'BATTLE' || source === 'BATTLE_CHALLENGE') return [{ ...fight, monster: 'HUNT_BOSS_4' }]
  if (source === 'EXPEDITION' || source === 'SURVEY') return [trip]
  return []
}

// 与服务端单本判定一致。已学/已有不改变其余各书的概率。
export function fixedBooks(books, rate) {
  if (!books?.length || !rate) return []
  const ppm = Math.floor(rate / books.length)
  return books.map((item) => ({ item, ppm, qty: 1 }))
}

export function monsterBooks(action, map, monster, rates, grade = 'NORMAL') {
  const boss = map?.boss === monster
  const key = map?.deep ? (boss ? 'deepBoss' : 'deep') : boss ? 'boss' : 'normal'
  const ppm = rates?.battle?.[grade]?.[key] ?? (grade === 'NORMAL' && !map?.deep ? (boss ? rates?.bossBook : rates?.book) : 0)
  return fixedBooks(action?.battle?.books, ppm)
}

/** 按书反查具体来源。普通地图展示基准掉率，进入备战后随难度变化。 */
export function skillBookSources(content) {
  const sources = {}
  function link(rows, def, target, region) {
    for (const { item, ppm } of rows) (sources[item] ||= []).push({ def, region, target, ppm })
  }
  const foes = new Map((content?.monsters || []).map((action) => [action.code, action]))
  for (const map of content?.dungeons || []) {
    for (const monster of [...(map.monsters || []), map.boss]) {
      const action = foes.get(monster)
      if (!action) continue
      link(
        monsterBooks(action, map, monster, content.findRates),
        action.battle,
        guideTarget({ kind: 'dungeon', def: { map: map.code, monster } }),
        map,
      )
    }
  }
  for (const map of content?.wildIndex || []) {
    for (const foe of map.foes) {
      link(fixedBooks(foe.books, foe.bookPpm), foe, { type: 'wild', map: map.id, enemy: foe.id }, map)
    }
  }
  for (const box of content?.shops || []) {
    if (box.kind === 'CHEST') link(fixedBooks(box.books, box.bookPpm), box, guideTarget({ kind: 'shop', def: box }))
  }
  return sources
}

/**
 * 图鉴里「来源 / 用途」这一行该跳到哪:技能进工作页的对应技能,其余进对应页签。
 * 没有对应功能的返回 null,页面只展示文字不渲染跳转。
 */
export function guideTarget(entry) {
  if (!entry) return null
  const skill = (code) => (code ? { type: 'skill', code } : null)
  const pane = (code) => ({ type: 'pane', code })
  const focus = (code) => (entry.def?.code ? { ...pane(code), focus: entry.def.code } : pane(code))
  switch (entry.kind) {
    case 'essence':
      return skill(entry.skill)
    case 'action':
    case 'rare':
    case 'discovery':
      if (entry.def?.skill && entry.def.code && !entry.def.battle) return { type: 'skill', code: entry.def.skill, action: entry.def.code }
      return skill(entry.def?.skill)
    case 'craft':
    case 'tool':
      if (entry.def?.craftSkill && entry.def.code) return { type: 'skill', code: entry.def.craftSkill, output: entry.def.code }
      return skill(entry.def?.craftSkill)
    case 'building':
      return focus('YARD')
    case 'region':
      return focus('EXPLORE')
    case 'shop':
      return focus('SHOP')
    case 'dungeon':
      return entry.def?.monster ? { ...pane('DUNGEON'), map: entry.def.map, monster: entry.def.monster } : pane('DUNGEON')
    case 'battle':
      return pane('DUNGEON')
    case 'research':
      return pane('RESEARCH')
    case 'enhance':
    case 'reroll':
    case 'refine':
    case 'crown':
    case 'ascend':
    case 'ascendQuality':
    case 'dismantle':
      return pane('GEAR')
    case 'exchange':
    case 'quest':
      return pane('QUEST')
    default:
      return null
  }
}
