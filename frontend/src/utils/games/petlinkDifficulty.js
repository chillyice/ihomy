// hintsPerLevel 为 null 时，每关可无限次提示。
export const PETLINK_DIFFICULTIES = {
  easy: { levelTime: 180, timeBonus: 4, hintsPerLevel: null, autoShuffleCost: 0 },
  normal: { levelTime: 150, timeBonus: 3, hintsPerLevel: null, autoShuffleCost: 1 },
  hard: { levelTime: 100, timeBonus: 1, hintsPerLevel: 2, autoShuffleCost: 1 },
}

export function petLinkShufflesForLevel(difficulty, level) {
  if (difficulty === 'hard') return 2
  return 6 + (level - 1) + Math.max(0, level - 4)
}
