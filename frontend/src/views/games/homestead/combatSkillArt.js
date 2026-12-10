import commonHunt from '@/assets/games/homestead/combat-common-hunt.webp'

// Each row follows the artwork from left to right. The last cell is empty.
const rows = [
  ['COMMON_STRIKE', 'COMMON_GALE', 'COMMON_FURY', 'COMMON_BULWARK'],
  ['COMMON_HEAL', 'COMMON_FOCUS', 'COMMON_CLEANSE', 'HUNT_AIM'],
  ['HUNT_PIERCE', 'HUNT_POISON', 'HUNT_SNARE', 'HUNT_MARK'],
  ['HUNT_HOUND', 'HUNT_RAIN', 'HUNT_KING'],
]

export const combatSkillArt = new Map()
rows.forEach((row, y) => {
  row.forEach((code, x) => {
    combatSkillArt.set(code, { backgroundImage: `url('${commonHunt}')`, backgroundPosition: `${(x * 100) / 3}% ${(y * 100) / 3}%` })
  })
})
