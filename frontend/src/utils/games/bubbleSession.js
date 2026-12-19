// 潮汐岛单机进度按成员保存在本机。房间对局不读写星数、纪录或同屏局面。
import { LEVEL_COUNT } from './bubbleEngine.js'
export const TURN_SIZE = 3

export function earnedStars(state) {
  if (state.mode !== 'story' || state.status !== 'won') return 0
  if (state.shots * 5 <= state.limit * 3) return 3
  return state.shots * 5 <= state.limit * 4 ? 2 : 1
}

export function readProgress(userId) {
  let data
  try {
    data = JSON.parse(localStorage.getItem(progressKey(userId)))
  } catch {
    // 损坏的记录及隐私模式均可从第一关开始。
  }
  const score = (n) => (Number.isSafeInteger(n) && n > 0 ? n : 0)
  return {
    stars: Array.from({ length: LEVEL_COUNT }, (_, i) => Math.min(3, score(data?.stars?.[i]))),
    scores: Array.from({ length: LEVEL_COUNT }, (_, i) => score(data?.scores?.[i])),
    endless: score(data?.endless),
  }
}

function progressKey(userId) {
  return 'ihomy:bubble:v1:' + (userId || 'guest')
}

export function recordProgress(userId, progress, state) {
  if (state.mode === 'story' && state.status === 'won') {
    const index = state.level - 1
    progress.stars[index] = Math.max(progress.stars[index], earnedStars(state))
    progress.scores[index] = Math.max(progress.scores[index], state.score)
  } else if (state.mode === 'endless' && state.score > progress.endless) {
    progress.endless = state.score
  } else return
  try {
    localStorage.setItem(progressKey(userId), JSON.stringify(progress))
  } catch {
    // 写入受限时仍保留本次游玩的进度。
  }
}

// 双人各自一张同种子棋盘。提前触线的一方停止，另一方仍可打完自己的份额。
export function nextPlayer(boards, player) {
  const other = 1 - player
  const playing = boards[player].status === 'playing'
  if (boards[other].status !== 'playing') return playing ? player : null
  return !playing || boards[player].shots % TURN_SIZE === 0 ? other : player
}
