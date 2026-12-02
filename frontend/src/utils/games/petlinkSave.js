// 宠物连连看进度存档:只做结构校验与序列化,localStorage 读写仍留在页面。
// 棋盘 = 140 格(10×14),每格 null 或 { id, type };同一宠物必须成对,type 上限随关卡变化。
// 坏档一律返回 null(当没存档处理),不阻断开新局。

import { PETLINK_DIFFICULTIES, PETLINK_LEVEL_TIME, petLinkLivesForLevel } from './petlinkDifficulty'

export const PETLINK_STORAGE_KEY = 'ihomy:games:petlink:v1'
export const PETLINK_ROWS = 10
export const PETLINK_COLS = 14
export const PETLINK_CELLS = PETLINK_ROWS * PETLINK_COLS
export const PETLINK_MAX_LEVEL = 9

// 关卡规则(宠物种类数)由棋盘内核唯一定义,这里只再导出,避免两份口径
import { typeCountOf } from './petlinkBoard'
export { typeCountOf }

const LEGACY_LEVEL_TIME = { easy: 180, normal: 150, hard: 100 }

function legacyShuffleLimit(difficulty, level) {
  if (difficulty === 'hard') return 2
  return 6 + (level - 1) + Math.max(0, level - 4)
}

/** 收成存档对象(棋盘逐格浅拷贝,避免后续原位移动改动已写出的对象) */
export function serializePetLinkState({ board, score, level, difficulty = 'normal', shufflesLeft, timeLeft, paused }) {
  return {
    board: board.map((tile) => (tile ? { id: tile.id, type: tile.type } : null)),
    score,
    level,
    difficulty,
    shufflesLeft,
    timeLeft,
    paused: !!paused,
  }
}

/** 校验并归一化存档;返回对象带 maxId,供页面恢复 tileSeq 计数 */
export function parsePetLinkState(raw) {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null
  const { board, score, level, difficulty = 'normal', shufflesLeft, timeLeft } = raw
  if (!Object.keys(PETLINK_DIFFICULTIES).includes(difficulty)) return null
  if (!Array.isArray(board) || board.length !== PETLINK_CELLS) return null
  if (!Number.isInteger(level) || level < 1 || level > PETLINK_MAX_LEVEL) return null
  if (!Number.isInteger(score) || score < 0) return null
  const livesPerLevel = petLinkLivesForLevel(difficulty, level)
  // 旧档有两种：最早没有难度，后来单独记录提示。只迁移旧规则允许的重排数。
  const legacy = raw.difficulty === undefined || 'hintsLeft' in raw
  const maxLives = legacy ? legacyShuffleLimit(difficulty, level) : livesPerLevel
  if (!Number.isInteger(shufflesLeft) || shufflesLeft < 0 || shufflesLeft > maxLives) return null
  const maxTime = legacy ? LEGACY_LEVEL_TIME[difficulty] : PETLINK_LEVEL_TIME
  if (!Number.isInteger(timeLeft) || timeLeft <= 0 || timeLeft > maxTime) return null

  const maxType = typeCountOf(level)
  const typeCounts = new Map()
  let tiles = 0
  let maxId = 0
  for (const tile of board) {
    if (tile === null) continue
    if (typeof tile !== 'object' || Array.isArray(tile)) return null
    if (!Number.isInteger(tile.id) || tile.id <= 0) return null
    if (!Number.isInteger(tile.type) || tile.type < 1 || tile.type > maxType) return null
    tiles += 1
    maxId = Math.max(maxId, tile.id)
    typeCounts.set(tile.type, (typeCounts.get(tile.type) || 0) + 1)
  }
  // 空盘(刚要过关)与奇数张都不算可续档
  if (!tiles || tiles % 2 !== 0) return null
  for (const count of typeCounts.values()) {
    if (count % 2 !== 0) return null
  }

  return {
    board: board.map((tile) => (tile ? { id: tile.id, type: tile.type } : null)),
    score,
    level,
    difficulty,
    shufflesLeft: Math.min(shufflesLeft, livesPerLevel),
    timeLeft,
    paused: !!raw.paused,
    maxId,
  }
}
