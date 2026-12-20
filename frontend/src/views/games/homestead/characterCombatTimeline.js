import { EVENT_KIND as K } from '@/utils/games/homesteadBattle.js'
import { combatActions, reactionPose } from './characterCombatActions'

const defensive = new Set(['DEFENSE', 'GUARD', 'REFLECT'])

// 只读已结算的帧。格挡须有磐阵回锋的触发记录，常规反伤以 REFLECT 事件为准。
function motion(frame, skill, attack, style, reaction) {
  const { kind, actor, value } = frame
  if (actor === 1) {
    if (kind !== K.BASIC && (kind !== K.SKILL || (skill && skill.type !== 'ATTACK'))) return
    if (style === 'BULWARK') return reaction('GUARD', 560, 9)
    if (frame.casting?.[0]) return
    return value > 0 ? reaction('HIT', 380, 3) : reaction('DODGE', 510, 5)
  }
  switch (kind) {
    case K.CAST:
      return reaction('GATHER', value > 0 ? value : 650, 6)
    case K.INTERRUPT:
    case K.CONTROL:
      return reaction('STAGGER', 630, 10)
    case K.REFLECT:
      return reaction('COUNTER', 580, 7)
    case K.EAT:
    case K.RESTORE_MP:
      return reaction('EAT', 750, 4)
    case K.HEAL:
      // 吸血的恢复先记入日志，随后同一时刻的原招式仍应完整演出。
      if (value > 0 || skill?.type === 'HEAL') return reaction('HEAL', 780, 5)
      return
    case K.BUFF:
      if (skill?.type === 'DEBUFF' || skill?.type === 'DOT') return reaction('SPELL', 710, 7)
      if (skill?.effects?.some((effect) => defensive.has(effect.stat))) return reaction('GUARD', 640, 7)
      return reaction('FOCUS', 690, 7)
    case K.SKILL:
      if (skill?.type === 'RESTORE') return reaction('FOCUS', 800, 7)
      if (skill?.type === 'HEAL') return reaction('HEAL', 780, 7)
      if (skill?.channel === 'MAGIC' || skill?.school === 'EXORCISE') return reaction('SPELL', 690, 8)
      if (skill?.school === 'DEFENSE') return reaction('COUNTER', 620, 8)
      break
    case K.BASIC:
      break
    default:
      return
  }
  const name = style === 'GALE' || style === 'EMBER' ? style : 'ATTACK'
  return { name, clip: combatActions[attack] || combatActions.UNARMED, duration: 650, priority: 8 }
}

/**
 * 同毫秒的多条战报合用一次角色表演，逐条事件、血条与读条仍沿用原时钟。
 * 结局若和最后一击同刻，先让最后一击落下，再收势。中间波不抢下一波的时间。
 */
export function combatCues(frames, table, attack, wild, lastWave, nearLead = false) {
  const cues = []
  const reaction = (name, duration, priority) => ({ name, clip: reactionPose(name, nearLead), duration, priority })
  for (let i = 0; i < frames.length;) {
    const time = frames[i].atMs
    let best, finish
    do {
      const frame = frames[i]
      if (frame.kind === K.END) {
        if (lastWave) finish = reaction(frame.value > 0 ? 'VICTORY' : 'DEFEAT', 900, 0)
      } else {
        const style = wild?.pulses?.[i] & 2 ? wild.style : ''
        const action = motion(frame, table?.get(frame.skill), attack, style, reaction)
        if (action && (!best || action.priority > best.priority)) best = action
      }
      i++
    } while (i < frames.length && frames[i].atMs === time)
    if (best && finish) best.finish = finish
    if (best || finish) cues[i - 1] = best || finish
  }
  return cues
}
