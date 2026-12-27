import themeUrl from '../../../assets/games/embermoon/moonfall.mp3'

// 噪声和振荡器的起止频率、时长、峰值、延迟。每个动作使用独立包络，叠加时不截断前一击。
const cues = {
  jump: [
    ['noise', 480, 1900, 0.13, 0.22],
    ['sine', 170, 390, 0.15, 0.07],
  ],
  double: [
    ['noise', 1700, 6900, 0.28, 0.15],
    ['sine', 490, 1090, 0.22, 0.075],
  ],
  dash: [
    ['noise', 5700, 190, 0.22, 0.45],
    ['sine', 175, 42, 0.24, 0.12],
  ],
  slash: [
    ['noise', 390, 5200, 0.115, 0.47],
    ['noise', 3900, 330, 0.13, 0.24, 0.045],
    ['sine', 1550, 510, 0.1, 0.038],
  ],
  hit: [
    ['noise', 5400, 620, 0.1, 0.64],
    ['sine', 260, 43, 0.16, 0.31],
    ['sine', 1670, 1430, 0.22, 0.054],
  ],
  kill: [
    ['noise', 2100, 110, 0.43, 0.42],
    ['sine', 118, 35, 0.33, 0.21],
  ],
  hurt: [
    ['triangle', 390, 56, 0.24, 0.21],
    ['noise', 2300, 140, 0.33, 0.44],
  ],
  fall: [['noise', 1700, 240, 0.6, 0.32]],
  death: [
    ['sine', 290, 49, 1, 0.16],
    ['noise', 2400, 130, 1, 0.22],
  ],
  respawn: [['noise', 250, 3000, 0.7, 0.18]],
  shot: [['triangle', 740, 185, 0.25, 0.051]],
  windup: [
    ['triangle', 90, 350, 0.55, 0.081],
    ['noise', 1300, 5100, 0.49, 0.1],
  ],
  rush: [
    ['noise', 3400, 150, 0.34, 0.38],
    ['sine', 140, 49, 0.33, 0.14],
  ],
  room: [['noise', 310, 1200, 0.5, 0.13]],
  shard: [
    ['sine', 1390, 1410, 0.46, 0.083],
    ['sine', 3230, 3210, 0.31, 0.026],
  ],
  pickup: [
    ['noise', 340, 4300, 0.82, 0.2],
    ['sine', 735, 750, 0.96, 0.1],
    ['sine', 1495, 1500, 0.73, 0.049, 0.09],
  ],
  save: [
    ['noise', 3000, 300, 0.7, 0.18],
    ['sine', 588, 586, 1.45, 0.103],
    ['sine', 1201, 1196, 0.88, 0.034],
  ],
  win: [
    ['sine', 295, 292, 2.8, 0.17],
    ['sine', 603, 600, 2.1, 0.066],
    ['noise', 210, 4100, 1.5, 0.2],
  ],
}

function voice(ctx, bus, noise, [kind, from, to, length, volume, delay = 0]) {
  const start = ctx.currentTime + delay
  const gain = ctx.createGain()
  gain.gain.setValueAtTime(0, start)
  gain.gain.linearRampToValueAtTime(volume, start + 0.008)
  gain.gain.exponentialRampToValueAtTime(0.0001, start + length)
  gain.connect(bus)

  let source
  let frequency
  if (kind === 'noise') {
    source = ctx.createBufferSource()
    source.buffer = noise
    const filter = ctx.createBiquadFilter()
    filter.type = 'bandpass'
    frequency = filter.frequency
    source.connect(filter).connect(gain)
  } else {
    source = ctx.createOscillator()
    source.type = kind
    frequency = source.frequency
    source.connect(gain)
  }
  frequency.setValueAtTime(from, start)
  frequency.exponentialRampToValueAtTime(to, start + length)
  source.start(start)
  source.stop(start + length)
}

async function playTheme(ctx, signal) {
  const res = await fetch(themeUrl, { signal })
  if (!res.ok) return
  const buffer = await ctx.decodeAudioData(await res.arrayBuffer())
  if (signal.aborted) return
  const music = ctx.createBufferSource()
  const gain = ctx.createGain()
  music.buffer = buffer
  music.loop = true
  gain.gain.setValueAtTime(0, ctx.currentTime)
  gain.gain.linearRampToValueAtTime(0.33, ctx.currentTime + 1.5)
  music.connect(gain).connect(ctx.destination)
  music.start()
}

export function createSound() {
  let ctx, bus, noise
  let paused = false
  let muted = false
  const controller = new AbortController()

  function sync() {
    if (!ctx || ctx.state === 'closed') return
    if (paused || muted) ctx.suspend().catch(() => {})
    else if (ctx.state !== 'running') ctx.resume().catch(() => {})
  }

  function unlock() {
    const Audio = window.AudioContext || window.webkitAudioContext
    if (!Audio || controller.signal.aborted) return
    if (!ctx) {
      try {
        ctx = new Audio()
      } catch {
        return
      }
      noise = ctx.createBuffer(1, ctx.sampleRate * 2, ctx.sampleRate)
      const channel = noise.getChannelData(0)
      for (let i = 0; i < channel.length; i++) channel[i] = Math.random() * 2 - 1
      bus = ctx.createGain()
      bus.gain.value = 0.77
      bus.connect(ctx.destination)
      // 短回声模拟石拱廊。音乐自带空间混响，单独直出。
      const echo = ctx.createDelay()
      const wet = ctx.createGain()
      echo.delayTime.value = 0.118
      wet.gain.value = 0.13
      bus.connect(echo).connect(wet).connect(ctx.destination)
      // 网络不可用、离开页面或缺少解码器时保留合成音效。
      playTheme(ctx, controller.signal).catch(() => {})
    }
    sync()
  }

  return {
    unlock,
    mute(value) {
      muted = value
      sync()
    },
    pause(value) {
      paused = value
      sync()
    },
    play({ type, kind }) {
      if (!ctx || paused || muted || controller.signal.aborted) return
      const cue = cues[type === 'pickup' && kind === 'shard' ? 'shard' : type]
      for (const layer of cue || []) voice(ctx, bus, noise, layer)
    },
    destroy() {
      controller.abort()
      if (ctx && ctx.state !== 'closed') ctx.close().catch(() => {})
      ctx = bus = noise = null
    },
  }
}
