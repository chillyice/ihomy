// 小院慢生活·战斗回放:展示侧纯函数。
// 服务端把每场对局压成有界事件行 [出手次数, 出手者(0 你 / 1 敌), 类型码, 技能码, 数值, 血量, 蓝量, 毫秒时间戳],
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
  CONTROL: 8,
  CAST: 9,
  INTERRUPT: 10,
})

const ATTACK = 'ATTACK'

/** 带技能码的施放类事件(普攻/干粮/反伤/收尾不算),持续伤害的每轮结算也不算 */
const CAST_KINDS = new Set([EVENT_KIND.SKILL, EVENT_KIND.HEAL, EVENT_KIND.BUFF])

/**
 * 读条边界:施法开始(CAST)与一次动作的完成。
 * 持续伤害(DOT)、控场(CONTROL)、反伤/干粮的连带事件和收尾(END)不重置读条——
 * 双方各自按自己的边界连续读条,一边停下等另一边的情况不存在。
 */
const BAR_KINDS = new Set([EVENT_KIND.CAST, EVENT_KIND.BASIC, EVENT_KIND.SKILL, EVENT_KIND.HEAL, EVENT_KIND.BUFF, EVENT_KIND.INTERRUPT])

const LEGACY_STEP_MS = 650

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
  const casting = [null, null]
  let frozenUntil = 0
  for (const row of wave?.events || []) {
    const [turn, actor, kind, skill, value, hp, mp, timestamp] = Array.isArray(row) ? row : []
    const def = skill ? table?.get(skill) : null
    const atMs = Number.isFinite(timestamp) ? timestamp : frames.length * LEGACY_STEP_MS
    for (let side = 0; side < casting.length; side++) {
      if (casting[side]?.end <= atMs) casting[side] = null
    }
    if (kind === EVENT_KIND.CAST) casting[actor] = { skill, atMs, duration: value, end: atMs + value }
    if (kind === EVENT_KIND.INTERRUPT || kind === EVENT_KIND.END) casting[actor] = null
    if (actor === 0) {
      youHp = Math.max(0, Number(hp) || 0)
      youMp = Math.max(0, Number(mp) || 0)
    } else {
      foeHp = Math.max(0, Number(hp) || 0)
      foeMp = Math.max(0, Number(mp) || 0)
    }
    const amount = Number(value) || 0
    if (actor === 0 && skill && (CAST_KINDS.has(kind) || kind === EVENT_KIND.INTERRUPT)) {
      cds[skill] = atMs + (Number(def?.cdMs) || (Number(def?.cdTurns) || 0) * 1000)
    }
    if (actor === 0 && kind === EVENT_KIND.CONTROL && (skill === 'STUN' || skill === 'BLIND')) {
      const end = atMs + (skill === 'BLIND' ? Math.min(2000, amount) : amount)
      const extra = Math.max(0, end - Math.max(frozenUntil, atMs))
      for (const code of Object.keys(cds)) if (cds[code] > atMs) cds[code] += extra
      frozenUntil = Math.max(frozenUntil, end)
    }
    if (actor === 0 && kind === EVENT_KIND.BUFF && def?.effects?.some((effect) => effect.stat === 'CLEANSE')) {
      const unused = Math.max(0, frozenUntil - atMs)
      for (const code of Object.keys(cds)) if (code !== skill) cds[code] -= unused
      frozenUntil = atMs
    }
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
      atMs,
      casting: [...casting],
      cds: Object.fromEntries(Object.entries(cds).map(([code, end]) => [code, Math.max(0, Math.ceil((end - atMs) / 1000))])),
    })
  }
  attachBars(frames)
  return frames
}

/**
 * 给每一帧算出双方各自正在读的那一段:从本方上一次边界(施法开始或动作完成)到下一次边界。
 * key 在整段内不变,组件据此让同一条读条一路走完;下一次边界不存在时该侧没有读条。
 */
function attachBars(frames) {
  const bounds = [[], []]
  for (const frame of frames) {
    if (BAR_KINDS.has(frame.kind)) bounds[frame.actor].push(frame)
  }
  const nextEnd = bounds.map((rows) =>
    rows.map((row, index) => {
      for (let k = index + 1; k < rows.length; k++) {
        if (rows[k].atMs > row.atMs) return rows[k].atMs
      }
      return null
    }),
  )
  for (const frame of frames) {
    frame.bars = bounds.map((rows, actor) => {
      let seg = -1
      for (let k = 0; k < rows.length; k++) {
        if (rows[k].atMs > frame.atMs) break
        seg = k
      }
      // 还没出手过:从开场 0 读到自己第一个动作
      if (seg < 0) {
        const first = rows[0]?.atMs ?? 0
        return first > 0 ? { key: actor + ':init', ms: first } : null
      }
      const end = nextEnd[actor][seg]
      return end == null ? null : { key: actor + ':' + seg, ms: end - rows[seg].atMs }
    })
  }
}

/** 开场读条:从 0 到双方各自第一个动作边界(旧档每行 650ms) */
export function waveStartBars(wave) {
  const first = [null, null]
  ;(wave?.events || []).forEach((row, index) => {
    const actor = Number(row?.[1]) === 1 ? 1 : 0
    if (!BAR_KINDS.has(row?.[2]) || first[actor] != null) return
    first[actor] = Number.isFinite(row?.[7]) ? row[7] : index * LEGACY_STEP_MS
  })
  return first.map((atMs, actor) => (atMs > 0 ? { key: actor + ':init', ms: atMs } : null))
}

/** 这一波实际施放过的技能(按首次出现的先后),对局画面的技能栏按它排 */
export function waveCasts(wave) {
  const seen = []
  for (const row of wave?.events || []) {
    const kind = row?.[2]
    const code = row?.[3]
    if ((CAST_KINDS.has(kind) || kind === EVENT_KIND.CAST) && code && !seen.includes(code)) seen.push(code)
  }
  return seen
}

/** 这一波有几只怪(服务端 count 为 2~5,单挑与老日志按 1) */
export function waveCount(wave) {
  return Math.max(1, Number(wave?.count) || 1)
}

/** New logs carry the server's event clock. Older rows use their sequence at 650ms per row. */
export function frameDuration(current, next) {
  return Math.max(0, (next?.atMs ?? current?.atMs ?? 0) - (current?.atMs ?? 0))
}

/** 整场对局的合计(波数/胜场/输出/承伤/回合),战报与文字模式共用 */
export function battleTotals(battle) {
  const waves = battle?.waves || []
  let damage = 0
  let taken = 0
  let turns = 0
  let wins = 0
  let durationMs = 0
  for (const wave of waves) {
    damage += Number(wave?.damage) || 0
    taken += Number(wave?.taken) || 0
    turns += Number(wave?.turns) || 0
    durationMs += wave?.durationMs ?? Math.max(0, ((wave?.events?.length || 0) - 1) * LEGACY_STEP_MS)
    if (wave?.won) wins++
  }
  return { waves: waves.length, wins, damage, taken, turns, durationMs, won: waves.length > 0 && !!waves.at(-1)?.won }
}
