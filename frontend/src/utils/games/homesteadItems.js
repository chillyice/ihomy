// Index the same recipes the server uses so a changed ingredient changes its guide too.
export function itemRoutes(content) {
  const routes = Object.fromEntries((content?.items || []).map((item) => [item.code, { sources: [], uses: [] }]))
  function link(rows, side, kind, def, level) {
    for (const { item } of rows || []) {
      const list = routes[item]?.[side]
      if (list && !list.some((entry) => entry.kind === kind && entry.def.code === def.code && entry.level === level)) {
        list.push({ kind, def, level })
      }
    }
  }
  const jobs = new Map((content?.production?.gatheringJobs || []).map((job) => [job.code, job]))
  const byAction = new Map(
    [...(content?.production?.compatibilityActions || []), ...(content?.actions || [])].map((row) => [row.code, row]),
  )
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
    link(action.inputs, 'uses', 'action', action)
  }
  // 怪物单独下发(不绑技能),图鉴按码合并后仍能取到战斗与掉落
  const actions = new Map([...(content?.actions || []), ...(content?.monsters || [])].map((action) => [action.code, action]))
  for (const dungeon of content?.dungeons || []) {
    for (const monster of [...dungeon.monsters, dungeon.boss]) {
      const action = actions.get(monster)
      if (!action?.battle) continue
      const encounter = {
        code: dungeon.code + '/' + monster,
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

/**
 * 图鉴里「来源 / 用途」这一行该跳到哪:技能进工作页的对应技能,其余进对应页签。
 * 没有对应功能的返回 null,页面只展示文字不渲染跳转。
 */
export function guideTarget(entry) {
  if (!entry) return null
  const skill = (code) => (code ? { type: 'skill', code } : null)
  const pane = (code) => ({ type: 'pane', code })
  switch (entry.kind) {
    case 'action':
    case 'rare':
      if (entry.def?.skill && entry.def.code?.startsWith('G2_')) return { type: 'skill', code: entry.def.skill, action: entry.def.code }
      return skill(entry.def?.skill)
    case 'craft':
    case 'tool':
      return skill(entry.def?.craftSkill)
    case 'building':
      return pane('YARD')
    case 'region':
      return pane('EXPLORE')
    case 'shop':
      return pane('SHOP')
    case 'dungeon':
    case 'battle':
      return pane('DUNGEON')
    case 'research':
      return pane('WORK')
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
