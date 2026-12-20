import { EVENT_KIND as K } from '@/utils/games/homesteadBattle.js'

// 回放读取结算帧，不从血量差倒推命中，也不在拖动进度或日志重绘时播放。
export function battleCue(frame, skill, pulse, attackType, style) {
  switch (frame.kind) {
    case K.END:
      return frame.value > 0 ? 'win' : 'loss'
    case K.INTERRUPT:
      return 'break'
    case K.CONTROL:
      return 'snare'
    case K.CAST:
      return 'cast'
    case K.DOT:
      return 'ember'
    case K.BUFF:
      return 'buff'
    case K.EAT:
    case K.RESTORE_MP:
      return 'eat'
    case K.HEAL:
      return 'heal'
    case K.REFLECT:
      return 'guard'
    case K.SKILL:
    case K.BASIC:
      if (skill?.type === 'RESTORE' || skill?.type === 'HEAL') return 'heal'
      if (!frame.value) return 'miss'
      if (pulse & 2) return style === 'BULWARK' ? 'guard' : style === 'TIDE' ? 'heal' : 'chain'
      if (pulse & 1) return 'surge'
      if (frame.actor === 1) return 'hit'
      if (frame.kind === K.SKILL) return 'art'
      if (attackType === 'BOW' || attackType === 'THROW') return 'flight'
      if (attackType === 'UNARMED') return 'strike'
      return 'swing'
    default:
      return null
  }
}

export function rewardCue(before, after) {
  if (!before || !after || after.offline?.completions) return null
  // 战斗自己在回放结尾报喜，避免提前泄露结果。
  if (after.battleReport || (after.battle?.id && after.battle.id !== before.battle?.id)) return null
  // 工作循环、逐件结算与生活技能升级均静默，保留战斗和手动领奖的反馈。
  if (after.player?.blueprints?.length > before.player?.blueprints?.length) return 'rare'
  if (after.combatSkills?.levelUps?.length) return 'level'
  if (after.weeklyClaim || after.opened || after.expedition?.fresh?.length) return 'reward'
  if (after.wildReceipt || after.trailReceipt || after.riverReceipt) return 'finish'
  return null
}

const noiseCache = new WeakMap()
function noiseBuffer(ctx) {
  if (noiseCache.has(ctx)) return noiseCache.get(ctx)
  const buffer = ctx.createBuffer(1, Math.ceil(ctx.sampleRate * 0.6), ctx.sampleRate)
  const channel = buffer.getChannelData(0)
  let seed = 127
  for (let i = 0; i < channel.length; i++) {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0
    channel[i] = seed / 2147483648 - 1
  }
  noiseCache.set(ctx, buffer)
  return buffer
}

// 短促的接触声由带通噪声和物体共振叠加，每次出招略微改变音高。
export function playEffect(ctx, output, cue, variation = 0) {
  const start = ctx.currentTime + 0.004
  const tuning = [1, 1.027, 0.986, 1.009][variation % 4]
  function envelope(source, endNode, offset, length, volume, rise) {
    const gain = ctx.createGain(),
      time = start + offset
    gain.gain.value = 0
    gain.gain.setValueAtTime(0, time)
    gain.gain.linearRampToValueAtTime(volume, time + rise)
    gain.gain.exponentialRampToValueAtTime(0.0001, time + length)
    endNode.connect(gain)
    gain.connect(output)
    source.start(time)
    source.stop(time + length + 0.005)
  }
  function tone(hz, seconds, gain, delay = 0, end = hz, type = 'sine', rise = 0.004) {
    const note = ctx.createOscillator()
    note.type = type
    note.frequency.setValueAtTime(hz, start + delay)
    if (end !== hz) note.frequency.exponentialRampToValueAtTime(end, start + delay + seconds * 0.74)
    envelope(note, note, delay, seconds, gain, rise)
  }
  function swish(from, to, seconds, gain, delay = 0, attack = 0.005) {
    const src = ctx.createBufferSource(),
      filter = ctx.createBiquadFilter()
    src.buffer = noiseBuffer(ctx)
    filter.type = 'bandpass'
    filter.Q.value = 1.35
    filter.frequency.setValueAtTime(from * tuning, start + delay)
    filter.frequency.exponentialRampToValueAtTime(to * tuning, start + delay + seconds)
    src.connect(filter)
    envelope(src, filter, delay, seconds, gain, attack)
  }
  function bell(base, length = 0.48, gain = 0.12, delay = 0) {
    tone(base, length, gain, delay)
    tone(base * 2.013, length * 0.46, gain * 0.32, delay)
    tone(base * 3.94, length * 0.19, gain * 0.09, delay)
  }
  function wood(base, delay = 0) {
    tone(base * tuning, 0.135, 0.18, delay, base * 0.7, 'triangle')
    tone(base * 2.31, 0.064, 0.076, delay)
    swish(2400, 480, 0.077, 0.32, delay)
  }
  function metal(base, delay = 0) {
    tone(base * tuning, 0.28, 0.084, delay)
    tone(base * 1.52, 0.23, 0.055, delay)
    tone(base * 2.74, 0.19, 0.021, delay)
    swish(3700, 1800, 0.058, 0.18, delay)
  }
  function drop(base, delay = 0) {
    tone(base * tuning, 0.115, 0.118, delay, base * 2.3, 'sine', 0.009)
  }
  function notes(series, spacing = 0.092, strength = 0.104) {
    for (const [index, note] of series.entries()) bell(440 * 2 ** ((note - 69) / 12), 0.51, strength, index * spacing)
  }

  switch (cue) {
    case 'strike':
    case 'hit':
      swish(1300, 180, 0.135, 0.42)
      tone(cue === 'strike' ? 193 : 141, 0.225, 0.21, 0, 52, 'triangle')
      break
    case 'miss':
      swish(2150, 380, 0.21, 0.19, 0, 0.052)
      break
    case 'flight':
      swish(4200, 650, 0.16, 0.22)
      tone(385, 0.111, 0.063, 0, 197, 'triangle')
      break
    case 'swing':
      swish(2950, 430, 0.19, 0.31)
      metal(624, 0.026)
      break
    case 'cast':
      swish(510, 2900, 0.43, 0.13, 0, 0.12)
      tone(261, 0.37, 0.056, 0, 523, 'sine', 0.13)
      break
    case 'guard':
      metal(433)
      metal(685, 0.053)
      break
    case 'art':
    case 'surge':
    case 'chain':
      swish(2240, 260, 0.31, 0.36)
      tone(285, 0.27, 0.22, 0, 52, 'triangle')
      if (cue === 'chain') notes([74, 81], 0.064, 0.074)
      else if (cue === 'surge') tone(149, 0.45, 0.145, 0.05, 69)
      else metal(778, 0.052)
      break
    case 'snare':
    case 'break':
      swish(3650, 350, 0.179, 0.3)
      tone(495, 0.19, 0.09, 0, 135, 'triangle')
      break
    case 'heal':
      notes([71, 76], 0.093, 0.084)
      break
    case 'buff':
      notes([69, 74, 78], 0.061, 0.066)
      break
    case 'eat':
      swish(2800, 1100, 0.072, 0.191)
      drop(423, 0.08)
      break
    case 'ember':
      swish(1600, 430, 0.16, 0.16)
      break
    case 'win':
      notes([62, 69, 74, 78, 81], 0.088)
      break
    case 'loss':
      notes([62, 57, 52], 0.155, 0.085)
      break
    case 'rare':
      notes([81, 78, 86, 90], 0.108, 0.074)
      break
    case 'level':
      notes([66, 69, 71, 78], 0.089)
      break
    case 'reward':
      notes([74, 81, 83], 0.092)
      break
    case 'finish':
      notes([69, 76], 0.091)
      break
    case 'page':
      wood(488)
      break
  }
}
