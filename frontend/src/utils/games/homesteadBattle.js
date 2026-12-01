// 小院慢生活·战斗回放:展示侧纯函数。
// 服务端把每场对局压成有界事件行 [回合, 出手者(0 你 / 1 敌), 类型码, 技能码, 数值, 血量, 蓝量],
// 这里只把它还原成可播放的画面帧,不做任何数值模拟(伤害/回复/冷却全按日志走,和服务端一致)。

export const EVENT_KIND = Object.freeze({
  BASIC: 0,
  SKILL: 1,
  HEAL: 2,
  BUFF: 3,
  DOT: 4,
  EAT: 5,
  REFLECT: 6,
  END: 7,
})

const ATTACK = 'ATTACK'

/** 带技能码的施放类事件(普攻/干粮/反伤/收尾不算),持续伤害的每轮结算也不算 */
const CAST_KINDS = new Set([EVENT_KIND.SKILL, EVENT_KIND.HEAL, EVENT_KIND.BUFF])

/** 普攻没有技能定义,也给一小段读条,两边都能看见出手在蓄力 */
const BASIC_CAST_MS = 800
const MIN_CAST_MS = 500
const MAX_CAST_MS = 5000
/** 读条结束到下一手之间的停顿,让这次结算在画面上停一下 */
export const CAST_HOLD_MS = 420
/** 持续伤害/反伤/干粮这类即时结算的停留时长 */
const TICK_MS = 650

/** content 的主动技能表统一成 code → 定义(玩家战斗技能 + 怪物技能模板) */
export function skillTable(content) {
  const table = new Map()
  for (const def of [...(content?.battleSkills || []), ...(content?.battleMonsterSkills || [])]) {
    if (def?.code) table.set(def.code, def)
  }
  return table
}

/** 血条/蓝条比例(0~1,上限兜底 0 不除零) */
export function ratio(value, max) {
  const top = Number(max) || 0
  if (top <= 0) return 0
  return Math.min(1, Math.max(0, (Number(value) || 0) / top))
}

/** 这一下打给了谁:'foe' 敌人挨打、'you' 自己挨打、null 只是增益/回复 */
export function hitSide(event, def) {
  const kind = event?.kind
  const actor = Number(event?.actor) === 1 ? 1 : 0
  if (kind === EVENT_KIND.DOT || kind === EVENT_KIND.REFLECT) return actor === 0 ? 'foe' : 'you'
  const attack = kind === EVENT_KIND.BASIC || (kind === EVENT_KIND.SKILL && (!def || def.type === ATTACK))
  if (!attack) return null
  return actor === 0 ? 'foe' : 'you'
}

/**
 * 把一波战斗还原成逐帧画面:
 * 帧 = { turn, actor, kind, skill, value, you:{hp,mp}, foe:{hp,mp}, cds:{code:剩余回合} }
 * 冷却口径同后端:玩家每轮出手先 −1,施放后重置为该技能的 cd_turns。
 */
export function waveFrames(wave, table) {
  const frames = []
  const cds = {}
  let youHp = Number(wave?.hp0) || 0
  let youMp = Number(wave?.mp0) || 0
  let foeHp = Number(wave?.ehp0) || 0
  let foeMp = Number(wave?.emp0) || 0
  let lastTurn = null
  for (const row of wave?.events || []) {
    const [turn, actor, kind, skill, value, hp, mp] = Array.isArray(row) ? row : []
    const def = skill ? table?.get(skill) : null
    if (actor === 0 && turn !== lastTurn) {
      lastTurn = turn
      for (const code of Object.keys(cds)) cds[code] = Math.max(0, cds[code] - 1)
    }
    if (actor === 0) {
      youHp = Math.max(0, Number(hp) || 0)
      youMp = Math.max(0, Number(mp) || 0)
    } else {
      foeHp = Math.max(0, Number(hp) || 0)
      foeMp = Math.max(0, Number(mp) || 0)
    }
    const amount = Number(value) || 0
    if (skill && CAST_KINDS.has(kind)) cds[skill] = Math.max(0, Number(def?.cdTurns) || 0)
    if (kind !== EVENT_KIND.END) {
      const side = hitSide({ kind, actor }, def)
      if (side === 'foe') foeHp = Math.max(0, foeHp - amount)
      else if (side === 'you') youHp = Math.max(0, youHp - amount)
    }
    frames.push({
      turn: Number(turn) || 0,
      actor: actor === 1 ? 1 : 0,
      kind,
      skill: skill || '',
      value: amount,
      you: { hp: youHp, mp: youMp },
      foe: { hp: foeHp, mp: foeMp },
      cds: { ...cds },
    })
  }
  return frames
}

/** 这一波实际施放过的技能(按首次出现的先后),对局画面的技能栏按它排 */
export function waveCasts(wave) {
  const seen = []
  for (const row of wave?.events || []) {
    const kind = row?.[2]
    const code = row?.[3]
    if (CAST_KINDS.has(kind) && code && !seen.includes(code)) seen.push(code)
  }
  return seen
}

/** 这一波有几只怪(服务端 count 为 2~5,单挑与老日志按 1) */
export function waveCount(wave) {
  return Math.max(1, Number(wave?.count) || 1)
}

/**
 * 这一手要读条多久(毫秒):技能按内容里的 cast_ms 收敛到 500~5000,
 * 普攻给固定短档;持续伤害/干粮/反伤/收尾都是即时结算,不读条返回 0。
 */
export function castMs(event, table) {
  if (!event) return 0
  const kind = Number(event.kind)
  if (kind === EVENT_KIND.END || kind === EVENT_KIND.DOT || kind === EVENT_KIND.EAT || kind === EVENT_KIND.REFLECT) return 0
  if (kind === EVENT_KIND.BASIC) return BASIC_CAST_MS
  const def = event.skill ? table?.get(event.skill) : null
  const raw = Number(def?.castMs) || 1500
  return Math.min(MAX_CAST_MS, Math.max(MIN_CAST_MS, raw))
}

/** 这一帧整段在画面上停多久:读条 + 结算停顿;即时结算给短档,收尾留一拍 */
export function frameDuration(event, table) {
  if (!event) return TICK_MS
  const kind = Number(event.kind)
  if (kind === EVENT_KIND.END) return 1000
  const cast = castMs(event, table)
  return cast > 0 ? cast + CAST_HOLD_MS : TICK_MS
}

/** 整场对局的合计(波数/胜场/输出/承伤/回合),战报与文字模式共用 */
export function battleTotals(battle) {
  const waves = battle?.waves || []
  let damage = 0
  let taken = 0
  let turns = 0
  let wins = 0
  for (const wave of waves) {
    damage += Number(wave?.damage) || 0
    taken += Number(wave?.taken) || 0
    turns += Number(wave?.turns) || 0
    if (wave?.won) wins++
  }
  return { waves: waves.length, wins, damage, taken, turns, won: waves.length > 0 && !!waves.at(-1)?.won }
}
