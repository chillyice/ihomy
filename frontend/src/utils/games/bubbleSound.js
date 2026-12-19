import { gameMuted } from './gameSound'

// 手势内解锁音频。每个泡泡短促上滑，连续消除按五声音阶上行。
export function createBubbleSound() {
  let ctx
  let output
  function enable() {
    if (gameMuted.value) return
    try {
      if (!ctx) {
        const Audio = window.AudioContext || window.webkitAudioContext
        if (!Audio) return
        ctx = new Audio()
        output = ctx.createGain()
        output.connect(ctx.destination)
      }
      if (ctx.state === 'suspended') ctx.resume().catch(() => {})
    } catch {
      // 无音频设备或嵌入浏览器禁用 Web Audio 时正常游玩。
    }
  }

  function tone(start, end, duration, delay = 0, volume = 0.07) {
    if (!output || gameMuted.value) return
    const time = ctx.currentTime + delay
    const oscillator = ctx.createOscillator()
    const envelope = ctx.createGain()
    oscillator.frequency.setValueAtTime(start, time)
    oscillator.frequency.exponentialRampToValueAtTime(end, time + duration)
    envelope.gain.setValueAtTime(0, time)
    envelope.gain.linearRampToValueAtTime(volume, time + 0.009)
    envelope.gain.exponentialRampToValueAtTime(0.0001, time + duration)
    oscillator.connect(envelope)
    envelope.connect(output)
    oscillator.start(time)
    oscillator.stop(time + duration)
  }
  function impact({ state, popped, dropped, cracked, bomb }) {
    if (bomb) tone(220, 36, 0.42, 0, 0.22)
    if (cracked.length) tone(1540, 900, 0.19)
    if (!popped.length) tone(280, 150, 0.12)
    const notes = [392, 440, 523, 659, 784, 880, 1046, 1318]
    const base = notes[Math.min(7, Math.max(0, state.combo - 1))]
    for (let i = 0; i < Math.min(popped.length, 6); i++) tone(base * 0.68, base * (1.9 + i * 0.1), 0.14, i * 0.029, 0.08)
    if (dropped.length) for (let i = 0; i < 4; i++) tone(notes[6 - i], notes[5 - i], 0.2, 0.14 + i * 0.049)
    if (state.status === 'won' || state.status === 'lost') {
      const ending = state.status === 'won' ? [523, 659, 784, 1046] : [440, 330, 262]
      ending.forEach((f, i) => tone(f, f * 1.005, i === ending.length - 1 ? 0.65 : 0.25, 0.28 + i * 0.093, 0.105))
    }
  }
  return {
    enable,
    impact,
    fire: () => tone(330, 760, 0.16),
    click: () => {
      enable()
      tone(560, 860, 0.13)
    },
    mute: (value) => {
      if (output) output.gain.value = value ? 0 : 1
    },
    close: () => ctx?.close().catch(() => {}),
  }
}
