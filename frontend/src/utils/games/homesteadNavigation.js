const orderedGroups = ['gather', 'process', 'finish', 'service', 'combat']

export function groupedSkills(skills) {
  return orderedGroups
    .map((key) => ({
      key,
      entries: skills.filter((s) => s.group === key).sort((a, b) => a.sort - b.sort),
    }))
    .filter((group) => group.entries.length)
}

/** Navigation uses the server's profession order. Combat schools remain available to the skill book. */
export function railGroups(skills, professions, t) {
  const groups = groupedSkills(skills)
    .filter((group) => group.key !== 'combat')
    .map((group) => ({ ...group, name: t('games.homestead.workshop.' + group.key) }))
  const combatEntries = professions.map((row) => ({
    ...row,
    code: 'PROF:' + row.code,
    profession: row.code,
    name: t('games.homestead.professions.' + row.code),
    need: row.nextXp,
    percent: row.nextXp > 0 ? (row.xp * 100) / row.nextXp : 100,
  }))
  // 探险并入战斗属性:战斗的入口只保留在这里(院中事务不再单列)
  combatEntries.push({ code: 'EXPLORE', name: t('games.homestead.tabExplore') })
  groups.push({ key: 'combat', name: t('games.homestead.professions.group'), entries: combatEntries })
  return groups
}

/** 院中事务的桌面目录与移动端菜单共用此顺序。 */
export const yardPages = {
  BAG: 'tabBag',
  GEAR: 'tabGear',
  SKILLS: 'battle.tabs.skill',
  TRAIL: 'tabTrail',
  WILD: 'tabWild',
  YARD: 'tabYard',
  RIVER: 'tabRiver',
  QUEST: 'tabQuest',
  WEEKLY: 'tabWeekly',
  APPRENTICE: 'tabApprentice',
  SHOP: 'tabShop',
  CODEX: 'tabCodex',
  CHAIN: 'tabChain',
}
