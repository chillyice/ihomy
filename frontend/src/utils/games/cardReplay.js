// 纸牌「破局」回放的公共小工具:解法校验与回放节奏。
// 三种纸牌(接龙/蜘蛛/空当接龙)共用同一套节奏,解法由各自的 solver 生成。

/** 整条解法回放的近似总时长(毫秒) */
export const REPLAY_TOTAL_MS = 5000
/** 单步最短/最长间隔:长解法压缩节奏,短解法留出可读停格 */
export const REPLAY_MIN_STEP_MS = 24
export const REPLAY_MAX_STEP_MS = 200

/** 按解法步数算单步回放间隔 */
export function replayStepDelay(stepCount, totalMs = REPLAY_TOTAL_MS) {
  const n = Math.max(1, Number(stepCount) || 0)
  return Math.max(REPLAY_MIN_STEP_MS, Math.min(REPLAY_MAX_STEP_MS, Math.floor(totalMs / n)))
}

/** 可被取消令牌轮询打断的等待 */
export function replayWait(ms) {
  return new Promise((resolve) => {
    setTimeout(resolve, Math.max(0, ms))
  })
}

/**
 * 用页面引擎逐步重放解法,确认整条解法合法且最终通关。
 * @param {Object} state 起始局面(必须是 PLAYING)
 * @param {Array} steps solver 返回的走法
 * @param {(state: Object, step: Object) => Object|null} applyStep 引擎的合法移动函数
 * @param {(state: Object) => boolean} [isWon] 引擎的通关判断(0 步解法兜底)
 * @returns {Object|null} 最终通关状态;不合法/未通关返回 null
 */
export function verifyReplay(state, steps, applyStep, isWon) {
  if (!state || state.status !== 'PLAYING' || !Array.isArray(steps)) return null
  let current = state
  for (let i = 0; i < steps.length; i++) {
    const next = applyStep(current, steps[i])
    if (!next) return null
    current = next
    if (i < steps.length - 1 && current.status !== 'PLAYING') return null
    if (i === steps.length - 1 && current.status !== 'WON' && !(typeof isWon === 'function' && isWon(current))) return null
  }
  if (steps.length === 0) return typeof isWon === 'function' && isWon(current) ? current : null
  return current
}
