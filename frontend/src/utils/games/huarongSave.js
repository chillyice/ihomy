import { LEVELS, movePiece } from './huarong'
import { saveStorage } from './saveFile'

export const SAVE_KEY = 'ihomy:games:huarong:v1'

export function newRun(level, best = null) {
  return { frames: [level.board], moves: [], cursor: 0, elapsed: 0, best }
}

// 只持久化走法。从关卡原阵回放校验，避免坏档生成一个看似合法却不可解的局面。
// frames 是内存中的历史快照，撤销、重做和分步演示都可以直接按下标取盘。
export function playMove(run, move) {
  const next = movePiece(run.frames[run.cursor], move)
  if (!next) return false
  run.moves.splice(run.cursor, run.moves.length - run.cursor, move)
  run.frames.splice(run.cursor + 1, run.frames.length - run.cursor - 1, next)
  run.cursor++
  return true
}

function restoreRun(level, data) {
  const best = Number.isSafeInteger(data?.best) && data.best >= level.par ? data.best : null
  const run = newRun(level, best)
  if (!Array.isArray(data?.moves) || !Number.isInteger(data.cursor) || data.cursor < 0 || data.cursor > data.moves.length) return run
  for (const move of data.moves) {
    if (!playMove(run, move)) return newRun(level, best)
  }
  run.cursor = data.cursor
  if (Number.isSafeInteger(data.elapsed) && data.elapsed >= 0) run.elapsed = data.elapsed
  return run
}

export function readProgress(storage = saveStorage()) {
  let saved
  try {
    saved = JSON.parse(storage?.getItem(SAVE_KEY) || 'null')
  } catch {
    // 禁用存储或格式损坏时仍可在本次会话内游玩。
  }
  const index = LEVELS.findIndex((level) => level.id === saved?.level)
  const runs = LEVELS.map((level) => restoreRun(level, saved?.runs?.[level.id]))
  return { index: Math.max(0, index), runs }
}

export function writeProgress({ index, runs }, storage = saveStorage()) {
  if (!storage) return false
  try {
    const saved = { level: LEVELS[index].id, runs: {} }
    runs.forEach(({ moves, cursor, elapsed, best }, i) => {
      saved.runs[LEVELS[i].id] = { moves, cursor, elapsed, best }
    })
    storage.setItem(SAVE_KEY, JSON.stringify(saved))
    return true
  } catch {
    return false
  }
}
