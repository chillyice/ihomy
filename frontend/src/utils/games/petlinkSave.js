// 宠物连连看进度存档:只做结构校验与序列化,localStorage 读写仍留在页面。
// 棋盘 = 140 格(10×14),每格 null 或 { id, type };同一宠物必须成对,type 上限随关卡变化。
// 坏档一律返回 null(当没存档处理),不阻断开新局。

import { PETLINK_DIFFICULTIES, petLinkShufflesForLevel } from './petlinkDifficulty'

export const PETLINK_STORAGE_KEY = 'ihomy:games:petlink:v1'
export const PETLINK_ROWS = 10
export const PETLINK_COLS = 14
export const PETLINK_CELLS = PETLINK_ROWS * PETLINK_COLS
export const PETLINK_MAX_LEVEL = 9
export const PETLINK_LEVEL_TIME = PETLINK_DIFFICULTIES.normal.levelTime

// 关卡规则(宠物种类数)由棋盘内核唯一定义,这里只再导出,避免两份口径
import { typeCountOf } from './petlinkBoard'
export { typeCountOf }

/** 收成存档对象(棋盘逐格浅拷贝,避免后续原位移动改动已写出的对象) */
export function serializePetLinkState({ board, score, level, difficulty = 'normal', hintsLeft = null, shufflesLeft, timeLeft, paused }) {
  return {
    board: board.map((tile) => (tile ? { id: tile.id, type: tile.type } : null)),
    score,
    level,
    difficulty,
    hintsLeft,
    shufflesLeft,
    timeLeft,
    paused: !!paused,
  }
}

/** 校验并归一化存档;返回对象带 maxId,供页面恢复 tileSeq 计数 */
export function parsePetLinkState(raw) {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null
  const { board, score, level, difficulty = 'normal', hintsLeft = null, shufflesLeft, timeLeft } = raw
  if (!Object.keys(PETLINK_DIFFICULTIES).includes(difficulty)) return null
  const { levelTime, hintsPerLevel } = PETLINK_DIFFICULTIES[difficulty]
  if (!Array.isArray(board) || board.length !== PETLINK_CELLS) return null
  if (!Number.isInteger(level) || level < 1 || level > PETLINK_MAX_LEVEL) return null
  if (!Number.isInteger(score) || score < 0) return null
  if (!Number.isInteger(shufflesLeft) || shufflesLeft < 0 || shufflesLeft > petLinkShufflesForLevel(difficulty, level)) return null
  if (!Number.isInteger(timeLeft) || timeLeft <= 0 || timeLeft > levelTime) return null
  if (hintsPerLevel === null) {
    if (hintsLeft !== null) return null
  } else if (!Number.isInteger(hintsLeft) || hintsLeft < 0 || hintsLeft > hintsPerLevel) return null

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
    hintsLeft,
    shufflesLeft,
    timeLeft,
    paused: !!raw.paused,
    maxId,
  }
}
