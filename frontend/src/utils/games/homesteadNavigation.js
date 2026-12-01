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
  if (professions.length) {
    groups.push({
      key: 'combat',
      name: t('games.homestead.professions.group'),
      entries: professions.map((row) => ({
        ...row,
        code: 'PROF:' + row.code,
        name: row.icon + ' ' + t('games.homestead.professions.' + row.code),
        need: row.nextXp,
        percent: row.nextXp > 0 ? (row.xp * 100) / row.nextXp : 100,
      })),
    })
  }
  return groups
}

export const yardPages = {
  YARD: 'tabYard',
  BAG: 'tabBag',
  CODEX: 'tabCodex',
  GEAR: 'tabGear',
  SHOP: 'tabShop',
  QUEST: 'tabQuest',
  EXPLORE: 'tabExplore',
  DUNGEON: 'tabDungeon',
}
