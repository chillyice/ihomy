const orderedGroups = ['gather', 'process', 'service', 'combat']

export function groupedSkills(skills) {
  const sortedEntries = (key) => skills.filter((skill) => skill.group === key).sort((a, b) => a.sort - b.sort)
  return orderedGroups
    .map((key) => {
      const entries = sortedEntries(key)
      // 老版内容仍给灶台、酿坊和炼丹单独编号，合并时保持它们在制造技能之后。
      if (key === 'process') entries.push(...sortedEntries('finish'))
      return { key, entries }
    })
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
  // 直接进入战斗与从任务、掉落跳到备战使用同一个选项。职业项保留各自的修为焦点。
  combatEntries.unshift(
    { code: 'DUNGEON', name: t('games.homestead.tabDungeon') },
    { code: 'EXPLORE', name: t('games.homestead.tabExplore') },
  )
  groups.push({ key: 'combat', name: t('games.homestead.professions.group'), entries: combatEntries })
  return groups
}

/** 院中事务的桌面目录与移动端菜单共用此顺序。 */
export const journeys = { TRAIL: 'tabTrail', WILD: 'tabWild', RIVER: 'tabRiver' }

export const yardPages = {
  BAG: 'tabBag',
  GEAR: 'tabGear',
  SKILLS: 'battle.tabs.skill',
  YARD: 'tabYard',
  QUEST: 'tabQuest',
  WEEKLY: 'tabWeekly',
  APPRENTICE: 'tabApprentice',
  SHOP: 'tabShop',
  CODEX: 'tabCodex',
  CHAIN: 'tabChain',
}
