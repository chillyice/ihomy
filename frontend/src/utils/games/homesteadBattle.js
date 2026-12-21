// 小院慢生活·战斗回放:展示侧纯函数。
// 新服务端每场对局压成对象事件 {turn,actor,kind,skill,value,hp,mp,atMs,hits:[{slot,v,hp}]},
// 并带 foes:[{code,name,slot,hp0,hpMax,boss}] 的九宫格站位;旧日志是 8 元组且没有 foes,
// 这里统一读成一种形状,再还原成可播放的画面帧(不做任何数值模拟,伤害/回复/冷却全按日志走)。

/** 入场按轮扣款。这里只估算当前铜板能负担的轮数，不提前抵扣战利品。 */
export function battleBudget(fee, runs, coins) {
  const count = Number(runs)
  if (!(fee > 0) || !Number.isInteger(count) || count <= 1 || count > 9999) return null
  const total = fee * count
  return { total, affordable: Math.max(0, Math.floor((Number(coins) || 0) / fee)), short: total > coins }
}

/** 领阵怪物的普通掉落另算。整轮图样按当前难度、配装和已习得记录筛选。 */
export function battlePatterns({ rates, map, grade, rareBp, learned = [], progress = 0 }) {
  if (!map || !grade || !rates) return []
  const rows = []
  const clear = rates.clear?.[map.code]?.[grade.code]
  if (clear > 0 && rates.cap > 0)
    rows.push({ kind: 'clearPool', ppm: Math.min(rates.cap, Math.floor((clear * Math.max(0, 10000 + (Number(rareBp) || 0))) / 10000)) })
  const cliff = map.boss === 'HUNT_BOSS_4'
  if (cliff && rates.pattern && !learned.includes('BP_BLADE_OPEN')) rows.push({ kind: 'openingPlan', ppm: rates.pattern })
  // 第五胜本身已参与抽选。高难断崖或深处也可以直接抽选。
  const challenge = cliff && (map.deep || Number(grade.hp_bp) > 10000)
  if ((challenge || (map.tier >= 4 && progress >= 4)) && rates.special && !learned.includes('BP_BLADE_FOLD'))
    rows.push({ kind: 'foldPlan', ppm: rates.special })
  return rows
}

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
  RESTORE_MP: 11,
})

/** 急救、急饮和持续回复的净值由服务端按波汇总，不能把战技或吸血算入补给。 */
export function waveRecovery(wave, t) {
  return ['foodHp', 'drinkMp', 'regenHp', 'regenMp']
    .filter((key) => wave?.recovery?.[key] > 0)
    .map((key) => t('games.homestead.meal.' + key, { n: wave.recovery[key] }))
    .join(' · ')
}

/** 倒计时跨过复活时刻时展示服务端给出的气血，不改动快照。 */
export function projectedHp(campaign, now, max = campaign?.maxHp) {
  const recovered = campaign?.reviveAt > 0 && now >= campaign.reviveAt
  const hp = recovered ? (campaign.reviveHp ?? campaign.maxHp) : campaign?.hp
  return Math.min(Number(max) || 0, Math.max(0, Number(hp) || 0))
}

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
const CENTER_SLOT = 4

/** 事件统一形状:新日志是对象,旧日志是 8 元组;atMs 缺省时由调用方按序号折算 */
export function readEvent(row) {
  if (Array.isArray(row)) {
    const at = Number(row[7])
    return {
      turn: Number(row[0]) || 0,
      actor: Number(row[1]) === 1 ? 1 : 0,
      kind: Number(row[2]) || 0,
      skill: row[3] || '',
      value: Number(row[4]) || 0,
      hp: Number(row[5]) || 0,
      mp: Number(row[6]) || 0,
      atMs: Number.isFinite(at) ? at : null,
      hits: [],
    }
  }
  if (!row || typeof row !== 'object') return null
  const at = Number(row.atMs)
  return {
    turn: Number(row.turn) || 0,
    actor: Number(row.actor) === 1 ? 1 : 0,
    kind: Number(row.kind) || 0,
    skill: row.skill || '',
    value: Number(row.value) || 0,
    hp: Number(row.hp) || 0,
    mp: Number(row.mp) || 0,
    atMs: Number.isFinite(at) ? at : null,
    actorSlot: row.actorSlot,
    targetSlot: row.targetSlot,
    nextAtMs: Number(row.nextAtMs) || 0,
    hits: Array.isArray(row.hits) ? row.hits : [],
  }
}

/** 一波的初始站位:新日志按 foes 上九宫格,旧日志合成中宫单怪(血量用整波合计) */
export function waveFoes(wave) {
  const list = Array.isArray(wave?.foes) ? wave.foes : []
  if (list.length) {
    return list.map((foe, index) => {
      const max = Math.max(1, Number(foe?.hpMax) || Number(foe?.hp0) || 1)
      const hp0 = Number(foe?.hp0)
      return {
        slot: Number.isFinite(Number(foe?.slot)) ? Number(foe.slot) : CENTER_SLOT,
        code: foe?.code || '',
        name: foe?.name || '',
        boss: !!foe?.boss,
        ...(foe?.readyAtMs > 0 ? { bar: openingBar(foe.slot, foe.readyAtMs) } : {}),
        hpMax: max,
        hp: Number.isFinite(hp0) ? Math.max(0, hp0) : max,
        index,
      }
    })
  }
  const max = Math.max(1, Number(wave?.ehpMax) || Number(wave?.ehp0) || 1)
  return [
    {
      slot: CENTER_SLOT,
      code: wave?.code || '',
      name: wave?.name || '',
      boss: !!wave?.boss,
      hpMax: max,
      hp: Math.max(0, Number(wave?.ehp0) || max),
      index: 0,
    },
  ]
}

/** 列优先、列内自上而下:与后端 HomesteadFormation.order 一致 */
export function slotOrder(slot) {
  const value = Number(slot)
  if (!Number.isFinite(value) || value < 0 || value > 8) return CENTER_SLOT * 3 + Math.floor(CENTER_SLOT / 3)
  return (value % 3) * 3 + Math.floor(value / 3)
}

/** 九宫格 9 格:按 slot 落到格子里,空位 foe 为 null(前端始终画满 3×3) */
export function formationCells(foes) {
  const list = Array.isArray(foes) ? foes : []
  return Array.from({ length: 9 }, (_, slot) => ({
    slot,
    foe: list.find((one) => Number(one?.slot) === slot) || null,
  }))
}

function frontIndex(foes) {
  let best = -1
  for (let i = 0; i < foes.length; i++) {
    if (foes[i].hp <= 0) continue
    if (best < 0 || slotOrder(foes[i].slot) < slotOrder(foes[best].slot)) best = i
  }
  return best
}

/** 没有逐格命中(旧日志)时把伤害记到最前一只,保证九宫格也会掉血 */
function damageFront(foes, amount) {
  const index = frontIndex(foes)
  if (index < 0) return
  foes[index].hp = Math.max(0, foes[index].hp - Math.max(0, Number(amount) || 0))
}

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
 * 帧 = { turn, actor, kind, skill, value, you:{hp,mp}, foe:{hp,mp}, foes:[{slot,hp,hpMax,boss,hit}],
 *        cds:{code:剩余回合}, ... }
 * 冷却口径同后端:玩家每轮出手先 −1,施放后重置为该技能的 cd_turns。
 */
export function waveFrames(wave, table) {
  const frames = []
  const cds = {}
  // 水囊可在读条之前救急，也可在扣蓝后补充。两种都只影响本次施法结束时开始的冷却。
  const flaskCasts = new Set()
  const foes = waveFoes(wave)
  let youHp = Number(wave?.hp0) || 0
  let youMp = Number(wave?.mp0) || 0
  let foeMp = Number(wave?.emp0) || 0
  const casting = [null, null]
  let frozenUntil = 0
  for (const row of wave?.events || []) {
    const event = readEvent(row)
    if (!event) continue
    const { turn, actor, kind, skill, value: amount, hp, mp } = event
    const def = skill ? table?.get(skill) : null
    const atMs = Number.isFinite(event.atMs) ? event.atMs : frames.length * LEGACY_STEP_MS
    const hits = []
    for (let side = 0; side < casting.length; side++) {
      if (casting[side]?.end <= atMs) casting[side] = null
    }
    if (kind === EVENT_KIND.CAST) casting[actor] = { skill, atMs, duration: amount, end: atMs + amount }
    if (kind === EVENT_KIND.INTERRUPT || kind === EVENT_KIND.END) casting[actor] = null
    if (actor === 0) {
      youHp = Math.max(0, Number(hp) || 0)
      youMp = Math.max(0, Number(mp) || 0)
    } else {
      foeMp = Math.max(0, Number(mp) || 0)
      // 旧日志/单挑没有逐格命中,hp 就是这只怪自己的血量;多怪时 hp 只是合计,不动分格
      if (!event.hits.length && foes.length === 1) foes[0].hp = Math.max(0, Number(hp) || 0)
    }
    if (actor === 0 && skill && kind === EVENT_KIND.RESTORE_MP) flaskCasts.add(skill)
    if (actor === 0 && skill === 'ART_RAIN' && cds.HUNT_RAIN) cds.HUNT_RAIN = Math.max(atMs, cds.HUNT_RAIN - amount)
    if (actor === 0 && skill && !skill.startsWith('ART_') && (CAST_KINDS.has(kind) || kind === EVENT_KIND.INTERRUPT)) {
      const base = Number(def?.cdMs) || (Number(def?.cdTurns) || 0) * 1000
      const gear = kind === EVENT_KIND.INTERRUPT ? 0 : Number(wave?.cooldownBp) || 0
      const duration = Math.floor((base * (10000 - gear)) / 10000)
      cds[skill] = atMs + (flaskCasts.delete(skill) ? Math.floor((duration * 9) / 10) : duration)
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
    // 逐格血量:新日志直接取命中目标的剩余血量,旧日志把伤害记到最前一只
    for (const hit of event.hits) {
      const slot = Number(hit?.slot)
      const foe = foes.find((one) => one.slot === slot)
      if (!foe) continue
      foe.hp = Math.max(0, Number(hit?.hp) || 0)
      hits.push({ slot, value: Math.max(0, Number(hit?.v) || 0) })
    }
    if (!event.hits.length && kind !== EVENT_KIND.END) {
      const side = hitSide({ kind, actor }, def)
      if (side === 'foe') damageFront(foes, amount)
      else if (side === 'you') youHp = Math.max(0, youHp - amount)
    }
    frames.push({
      turn: Number(turn) || 0,
      actor,
      kind,
      skill: skill || '',
      value: amount,
      actorSlot: event.actorSlot,
      targetSlot: event.targetSlot,
      nextAtMs: event.nextAtMs,
      you: { hp: youHp, mp: youMp },
      foe: { hp: foes.reduce((sum, foe) => sum + Math.max(0, foe.hp), 0), mp: foeMp },
      foes: foes.map((foe) => ({
        index: foe.index,
        slot: foe.slot,
        code: foe.code,
        name: foe.name,
        boss: foe.boss,
        hp: foe.hp,
        hpMax: foe.hpMax,
        hit: hits.find((one) => one.slot === foe.slot)?.value || 0,
      })),
      atMs,
      casting: [...casting],
      cds: Object.fromEntries(Object.entries(cds).map(([code, end]) => [code, Math.max(0, Math.ceil((end - atMs) / 1000))])),
    })
  }
  if (wave?.playerReadyAtMs > 0 && wave.foes?.every((foe) => foe.readyAtMs > 0)) attachActorBars(wave, frames)
  else attachBars(frames)
  return frames
}

function openingBar(slot, readyAtMs) {
  return { key: slot + ':start', ms: readyAtMs, end: readyAtMs, start: 0 }
}

// 新战报给出每个时钟的下次出手时间。普通受击、吸血、反伤和其他人的动作都不换条。
function attachActorBars(wave, frames) {
  const clocks = new Map(wave.foes.map((foe) => [foe.slot, openingBar(foe.slot, foe.readyAtMs)]))
  clocks.set(-1, openingBar(-1, wave.playerReadyAtMs))
  for (const [index, frame] of frames.entries()) {
    const { actorSlot: slot, atMs, nextAtMs: end, kind, skill } = frame
    const prev = clocks.get(slot)
    if (kind === EVENT_KIND.END) clocks.clear()
    else if (prev && end > atMs) {
      const key = slot + ':' + index
      if (kind === EVENT_KIND.CONTROL && (end > prev.end || prev.interrupted)) {
        // 没打断技能时保留已读进度，只把这次控制新增的冻结时间加到剩余时长。
        const delay =
          Math.max(0, prev.start - atMs) +
          (prev.interrupted ? (skill === 'STUN' ? frame.value : skill === 'BLIND' ? Math.min(2000, frame.value) : 0) : end - prev.end)
        const from = prev.interrupted ? 0 : (prev.from || 0) + (1 - (prev.from || 0)) * ratio(atMs - prev.start, prev.ms)
        clocks.set(slot, { key, start: atMs + delay, end, ms: Math.max(1, end - atMs - delay), delay, from })
      } else if (kind === EVENT_KIND.INTERRUPT || prev.end !== end) {
        clocks.set(slot, {
          key,
          start: atMs,
          end,
          ms: end - atMs,
          cast: kind === EVENT_KIND.CAST ? skill : '',
          interrupted: kind === EVENT_KIND.INTERRUPT,
        })
      }
    }
    for (const foe of frame.foes) {
      if (foe.hp <= 0) clocks.delete(foe.slot)
      foe.bar = clocks.get(foe.slot) || null
    }
    // 九宫格按格子显示。单挑的敌方条与九宫格取相同的服务端时钟。
    frame.bars = [frame.you.hp > 0 ? clocks.get(-1) || null : null, frame.foes.length === 1 ? frame.foes[0].bar : null]
  }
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
  if (wave?.playerReadyAtMs > 0 && wave.foes?.every((foe) => foe.readyAtMs > 0)) {
    const first = wave.foes[0]
    return [openingBar(-1, wave.playerReadyAtMs), wave.foes.length === 1 ? openingBar(first.slot, first.readyAtMs) : null]
  }
  const first = [null, null]
  ;(wave?.events || []).forEach((row, index) => {
    const event = readEvent(row)
    if (!event || !BAR_KINDS.has(event.kind) || first[event.actor] != null) return
    first[event.actor] = Number.isFinite(event.atMs) ? event.atMs : index * LEGACY_STEP_MS
  })
  return first.map((atMs, actor) => (atMs > 0 ? { key: actor + ':init', ms: atMs } : null))
}

/** 这一波实际施放过的技能(按首次出现的先后),对局画面的技能栏按它排 */
export function waveCasts(wave) {
  const seen = []
  for (const row of wave?.events || []) {
    const event = readEvent(row)
    if (!event) continue
    if (event.skill?.startsWith('ART_')) continue
    if ((CAST_KINDS.has(event.kind) || event.kind === EVENT_KIND.CAST) && event.skill && !seen.includes(event.skill)) {
      seen.push(event.skill)
    }
  }
  return seen
}

/** 这一波有几只怪(服务端 foes 给了按站位算,单挑与老日志按 count/1) */
export function waveCount(wave) {
  if (Array.isArray(wave?.foes) && wave.foes.length) return wave.foes.length
  return Math.max(1, Number(wave?.count) || 1)
}

/** New logs carry the server's event clock. Older rows use their sequence at 650ms per row. */
export function frameDuration(current, next) {
  const delta = Math.max(0, (next?.atMs ?? current?.atMs ?? 0) - (current?.atMs ?? 0))
  // 旧存档的长战斗可能只剩首段事件与结局，省去截断后的空白。
  return next?.kind === EVENT_KIND.END && delta > 5000 ? 0 : delta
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

// 接到结算时先保存本轮，等战场播完再更新战果。中止播放和无动画模式也只入账一次。
export function battleSession() {
  let pending = null
  return {
    result: { rounds: 0, wins: 0, waves: 0, xp: 0, coins: 0, loot: {}, consumed: {}, professionXp: {}, blueprints: [] },
    receive(report, id, levelUps = []) {
      pending = { report, id, levelUps }
    },
    reveal(id) {
      if (!pending || (id && pending.id !== id)) return null
      const { report, levelUps } = pending
      pending = null
      const totals = this.result
      totals.rounds++
      totals.waves += report.waves?.length || 0
      if (report.won) totals.wins++
      totals.xp += Number(report.xp) || 0
      totals.coins += Number(report.coins) || 0
      for (const code of report.blueprints || []) if (!totals.blueprints.includes(code)) totals.blueprints.push(code)
      for (const bucket of ['loot', 'consumed', 'professionXp']) {
        for (const [code, n] of Object.entries(report[bucket] || {})) {
          totals[bucket][code] = (totals[bucket][code] || 0) + Number(n)
        }
      }
      return { report, levelUps }
    },
  }
}

// 切回战场只读最近的同一任务战报，绝不靠回放完成事件触发下一场。
export function campaignRounds(campaign, job, after = -1) {
  if (!job) return []
  return (campaign?.reports || [])
    .filter(
      (row) =>
        row.sequence > after &&
        row.region === job.region &&
        (row.target || '') === (job.monster || '') &&
        (row.difficulty || 'NORMAL') === (job.difficulty || 'NORMAL'),
    )
    .slice(0, job.done)
    .reverse()
}

// 回到已经开打的场次，跳过之前各波和所有已结算的同刻事件。
export function replayPosition(waves, elapsed) {
  let offset = Math.max(0, Number(elapsed) || 0)
  let wave = 0
  while (wave + 1 < waves.length) {
    const duration = Number(waves[wave].durationMs) || Number(waves[wave].events?.at(-1)?.atMs) || 0
    if (offset < duration) break
    wave++
    offset -= duration
  }
  return { wave, offset }
}
