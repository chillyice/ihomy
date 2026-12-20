import { gameMuted } from '@/utils/games/gameSound'

// 首次交互后才创建音频上下文，静音与其他小游戏共用开关。
export function createSounds() {
  let audio
  const tunes = {
    select: [
      [523, 0, 0.082],
      [784, 0.048, 0.12],
    ],
    back: [
      [659, 0, 0.11],
      [440, 0.055, 0.12],
    ],
    bump: [
      [163, 0, 0.078],
      [122, 0.06, 0.12],
    ],
    tip: [
      [880, 0, 0.14],
      [1175, 0.085, 0.24],
    ],
    win: [
      [523, 0, 0.18],
      [659, 0.083, 0.18],
      [784, 0.17, 0.22],
      [1047, 0.255, 0.35],
      [1318, 0.4, 0.5],
    ],
  }
  const notes = [523.25, 587.33, 659.26, 783.99, 880, 1046.5, 1174.66, 1318.51]
  function init() {
    if (gameMuted.value) return
    try {
      audio ??= new (window.AudioContext || window.webkitAudioContext)()
      if (audio.state === 'suspended') audio.resume().catch(() => {})
    } catch {
      /* 无法创建音频上下文时，保持静音。 */
    }
  }
  function play(name, i = 0) {
    if (gameMuted.value) return
    init()
    if (!audio) return
    const tone = notes[i % notes.length]
    const tune = tunes[name] || [
      [tone, 0, 0.155],
      [tone * 1.5, 0.046, 0.138],
    ]
    const t = audio.currentTime
    for (const [hz, delay, d] of tune) {
      const o = audio.createOscillator(),
        g = audio.createGain(),
        a = t + delay
      const bump = name === 'bump'
      o.type = bump ? 'triangle' : 'sine'
      o.frequency.setValueAtTime(hz * (bump ? 1.35 : 0.938), a)
      o.frequency.exponentialRampToValueAtTime(hz, a + 0.027)
      g.gain.setValueAtTime(0.0001, a)
      g.gain.exponentialRampToValueAtTime(bump ? 0.09 : 0.061, a + 0.009)
      g.gain.exponentialRampToValueAtTime(0.0001, a + d + 0.07)
      o.connect(g)
      g.connect(audio.destination)
      o.start(a)
      o.stop(a + d + 0.09)
    }
  }

  function close() {
    audio?.close().catch(() => {})
    audio = null
  }
  return { play, init, close }
}
