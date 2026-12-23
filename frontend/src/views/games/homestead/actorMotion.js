export const cycles = {
  greeting: ['idle', 0, 6200],
  MILL: ['shops', 0, 1800],
  DAIRY: ['shops', 1, 1500],
  FISHERY: ['shops', 2, 2200],
  SALVAGE: ['shops', 3, 1700],
  WOOD: ['field', 0, 1600],
  STONE: ['field', 1, 1500],
  FARM: ['field', 2, 1700],
  FISHING: ['fish', 0, 3000],
  COOKING: ['studio', 0, 1700],
  SMITH: ['studio', 1, 1300],
  SEWING: ['studio', 2, 1900],
  ALCHEMY: ['studio', 3, 2100],
  BREWING: ['studio', 3, 2300],
  CRAFT: ['saw', 0, 1150],
  FORAGE: ['gather', 0, 2100],
  RANCH: ['ranch', 0, 2400],
  spell: ['spell', 0, 710],
  duel: ['duel', 0, 750],
  melee: ['melee', 0, 690],
}

export function actorFrames(skill) {
  const [sheet, row, ms] = Object.hasOwn(cycles, skill) ? cycles[skill] : cycles.greeting
  const size = ['studio', 'field', 'shops'].includes(sheet) ? 4 : 2
  const frames = sheet === 'idle' ? [0, 1, 2, 1] : [0, 1, 2, 3]
  const positions = frames.map((i) => ((i % size) * 100) / (size - 1) + '% ' + ((row + Math.floor(i / size)) * 100) / (size - 1) + '%')
  return { sheet, ms, size, positions }
}
