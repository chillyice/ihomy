import { gameMuted } from './gameSound'

// C 大调五声音阶。弹射、破泡与结算共用音高，让短时间内重叠的声音也能和谐。
const NOTES = [262, 294, 330, 392, 440, 523, 587, 659, 784, 880, 1047]
const MAX_VOICES = 24

export function createBubbleSound() {
  let ctx
  let output
  let muted = false
  let closed = false
  const voices = new Set()

  function enable() {
    if (closed || muted || gameMuted.value) return
    try {
      if (!ctx) {
        const Audio = window.AudioContext || window.webkitAudioContext
        if (!Audio) return
        ctx = new Audio()
        output = ctx.createGain()
        output.gain.value = 0.65
        output.connect(ctx.destination)
      }
      if (ctx.state === 'suspended' || ctx.state === 'interrupted') ctx.resume().catch(() => {})
    } catch {
      // 无音频设备或嵌入浏览器禁用 Web Audio 时正常游玩。
    }
  }

  // 只用音频时钟排拍。挂起时不排队，防止切回前台后积压的击球声同时爆响。
  function tone(start, end, duration, delay = 0, volume = 0.08, type = 'sine') {
    if (!output || closed || muted || gameMuted.value || ctx.state !== 'running' || voices.size >= MAX_VOICES) return
    const time = ctx.currentTime + delay
    const oscillator = ctx.createOscillator()
    const envelope = ctx.createGain()
    oscillator.type = type
    oscillator.frequency.setValueAtTime(start, time)
    oscillator.frequency.exponentialRampToValueAtTime(end, time + duration * 0.52)
    envelope.gain.setValueAtTime(0, time)
    envelope.gain.linearRampToValueAtTime(volume, time + 0.006)
    envelope.gain.exponentialRampToValueAtTime(volume * 0.42, time + duration * 0.3)
    envelope.gain.exponentialRampToValueAtTime(0.0001, time + duration)
    oscillator.connect(envelope)
    envelope.connect(output)
    voices.add(oscillator)
    oscillator.onended = () => {
      voices.delete(oscillator)
      oscillator.disconnect()
      envelope.disconnect()
    }
    oscillator.start(time)
    oscillator.stop(time + duration)
  }

  function chime(notes, delay, step = 0.07) {
    notes.forEach((f, i) => tone(f, f, i === notes.length - 1 ? 0.34 : 0.18, delay + i * step, 0.092, 'triangle'))
  }

  function impact({ state, popped, dropped, cracked, bomb, tideBonus }, before = {}) {
    if (bomb) {
      tone(185, 46, 0.39, 0, 0.25)
      tone(294, 98, 0.19, 0.025, 0.12, 'triangle')
    } else if (!popped.length) tone(330, 165, 0.13)
    if (cracked.length) tone(1175, 784, 0.15, 0.045, 0.05, 'triangle')

    // 大片消除只取五颗作节奏。连击逐级升调，第三次多一层低八度和弦。
    const root = NOTES[Math.min(8, state.combo)]
    for (let i = 0; i < Math.min(5, popped.length); i++) {
      tone(root * 0.8, root * (i % 2 ? 1.5 : 1), 0.135, i * 0.033, 0.09)
    }
    if (state.combo >= 3) {
      tone(root / 2, root / 2, 0.31, 0, 0.13, 'triangle')
      // 奖励恰好收局时把旋律留给过关音，避免与救援声挤在一起。
      if (tideBonus && state.status === 'playing') chime([392, 523, 784], 0.1, 0.053)
    }
    // 坠落先下行，救到海星再回升。只在充满的那一发提示一次。
    const rescued = state.saved > (before.saved ?? 0)
    for (let i = 0; i < Math.min(dropped.length, rescued ? 3 : 5); i++) {
      const pitch = NOTES[8 - i]
      tone(pitch, pitch * 0.97, 0.16, 0.14 + i * 0.044, 0.065)
    }
    if (rescued) chime([659, 784, 1047], 0.27)
    if (state.charge === 100 && before.charge < 100 && state.status === 'playing') {
      tone(784, 1047, 0.28, rescued ? 0.53 : 0.35, 0.105)
    }
    // 过关旋律收在约 900ms，留出空间给弹窗逐颗亮星。
    if (state.mode === 'duel' && state.status === 'won') chime([392, 523], 0.3)
    else if (state.status === 'won') chime([262, 330, 392, 523], 0.38, 0.085)
    else if (state.status === 'lost') chime([392, 330, 262], 0.3, 0.13)
    else if (state.wave > before.wave) chime([392, 523, 659], 0.39)
  }

  function stopAll() {
    for (const voice of voices) {
      voice.disconnect()
      voice.stop()
    }
    voices.clear()
  }

  return {
    enable,
    impact,
    fire: ({ color, bomb } = {}) => {
      tone(bomb ? 220 : 330, bomb ? 65 : 147, 0.11, 0, 0.13, 'triangle')
      tone(262, bomb ? 523 : NOTES[4 + (color || 1)], 0.17, 0.018)
    },
    arm: () => {
      enable()
      tone(131, 392, 0.28, 0, 0.13, 'triangle')
      tone(523, 784, 0.18, 0.075)
    },
    swap: () => {
      enable()
      tone(659, 392, 0.1)
      tone(392, 659, 0.11, 0.055)
    },
    star: (i) => {
      const f = [523, 659, 784][i - 1]
      if (!f) return
      tone(f, f, 0.45, 0, 0.14, 'triangle')
      tone(f * 2, f * 2, 0.19, 0.012, 0.035)
      if (i === 3) tone(1047, 1047, 0.5, 0.105)
    },
    click: () => {
      enable()
      tone(560, 860, 0.13)
    },
    mute: (value) => {
      muted = value
      if (value) stopAll()
    },
    close: () => {
      if (closed) return
      closed = true
      stopAll()
      ctx?.close().catch(() => {})
    },
  }
}
