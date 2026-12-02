export const PETLINK_LEVEL_TIME = 180
export const PETLINK_TIME_BONUS = 4

// 各难度的首关生命，提示和重排共用。
export const PETLINK_DIFFICULTIES = { easy: 12, normal: 6, hard: 3 }

export function petLinkLivesForLevel(difficulty, level) {
  return PETLINK_DIFFICULTIES[difficulty] + level - 1
}
