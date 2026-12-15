// 只从已同步的存档推导路标。阶段是建议，不是额外的解锁或发奖条件。
export function journeyStages({ content, inventory, coins, toolRows, buildingRows, victories, riverRevision, trailRevision, campaign }) {
  const materials = (list = []) => list.filter(({ item, qty }) => (inventory[item] || 0) < qty)
  const route = (name, pane, done = false) => ({ name, pane, done: Boolean(done) })
  function supply(list, all) {
    const need = list[0]
    if (!need) return null
    const job = content.actions.find((row) => row.code === all)
    const source =
      list.length > 1 && job
        ? job
        : content.actions.find((row) => row.yields?.length === 1 && row.yields[0].item === need.item && row.level === 1)
    if (!source) return null
    return { action: true, skill: source.skill, code: source.code, need, have: inventory[need.item] || 0 }
  }
  const axe = toolRows.find((row) => row.code === 'T_WOOD')
  const recipe = content.tools.find((row) => row.code === axe?.code)?.steps[0]
  const axeDone = axe?.tier > 0 || Boolean(axe?.pending)
  const yard = buildingRows.find((row) => row.code === 'LUMBER_YARD')
  const siteDone = yard?.level > 0 || Boolean(yard?.phaseText)
  const wood = (list) => supply(materials(list), 'G2_WOOD_T1_ALL')
  const craft = axeDone
    ? route('equip', 'GEAR', true)
    : { name: 'craft', craft: axe?.craftSkill || 'CRAFT', tool: axe?.code, ...(recipe && wood(recipe.materials)) }
  const site = { ...route('yard', 'YARD', siteDone), site: yard?.code, ...(!siteDone && wood(yard?.materials)) }
  const income = route('trade', 'TRADE')
  if (!craft.action && !axeDone && coins < recipe?.coins) craft.next = income
  if (!site.action && !siteDone && !yard?.ok && !yard?.alternate?.ok) site.next = income
  const win = victories > 0 || campaign.bossKills > 0
  const food = content.actions.find((row) => row.code === 'P2_FOOD_T1_FINISH_1')
  const prep = content.actions.find((row) => row.code === 'P2_FOOD_T1_PREP')
  function meal() {
    if (!food || !prep || win || inventory[food.yields[0].item] > 0) return route('meal', 'COOKING', true)
    const missing = materials(food.inputs)
    const job = missing.some((row) => row.item === prep.yields[0].item) ? prep : food
    const gathering = supply(materials(job.inputs), 'G2_FARM_T1_ALL')
    return { name: 'meal', action: true, skill: job.skill, code: job.code, ...gathering, direct: { pane: 'COOKING' } }
  }
  if (craft.action) craft.direct = { craft: craft.craft, tool: craft.tool }
  if (site.action) site.direct = { pane: site.pane, site: site.site }
  const actions = [
    [craft, site],
    [meal(), route('fight', 'DUNGEON', win)],
    [route('river', 'RIVER', riverRevision > 0), route('trail', 'TRAIL', trailRevision > 0)],
    [
      route('boss', 'DUNGEON', campaign.bossKills > 0),
      route(
        'master',
        'YARD',
        buildingRows.some((row) => row.group === 'YARD' && row.maxed),
      ),
      route(
        'artisan',
        'GEAR',
        toolRows.some((row) => row.maxed),
      ),
    ],
  ]
  return actions.map((goals, index) => ({ index, goals, done: goals.every((goal) => goal.done) }))
}
