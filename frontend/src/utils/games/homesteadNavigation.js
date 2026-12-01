const orderedGroups = ['gather', 'process', 'finish', 'service', 'combat']

export function groupedSkills(skills) {
  return orderedGroups
    .map((key) => ({
      key,
      entries: skills.filter((s) => s.group === key).sort((a, b) => a.sort - b.sort),
    }))
    .filter((group) => group.entries.length)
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
