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
  for (const action of content?.actions || []) {
    link(action.yields, 'sources', 'action', action)
    link(action.rares, 'sources', 'rare', action)
    link(action.inputs, 'uses', 'action', action)
  }
  const actions = new Map((content?.actions || []).map((action) => [action.code, action]))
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
