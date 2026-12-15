// 数字依次为 A3、B3、D4、E4、F♯4、A4、B4、D5、E5、F♯5。每格一个十六分音符。
// 「-」延长前音，「.」休止。每行四小节，依次为起、承、转、展开、回应。
// 四小节换一次主奏。相同旋律第二次出现时改用另一件乐器，和声、伴奏也跟着变。
const themes = {
  // 灶烟。饭桌旁先弹出 2、4、5 三音，笛子隔着院墙接下半句。
  home: {
    bpm: 78,
    chords: 'DDGb eGAD bDGA efGA bfeA GDBA GDGA eGAD',
    solo: 'zffzfzfz',
    tune: [
      '2--- 4-5- 5--- 4-.. | 3-2- 1--- 0--- .... | ..2- 4--- 6-5- 4-2- | 1--- --.. 0-1- 2-..',
      '3--- 5-6- 5--- 3-.. | 2-1- 2--- ..4- 3-2- | 3--- 2-1- 0--- 1--- | 2--- ---- .... ....',
      '1--- 2-3- 4--- 5-.. | ..6- 5--- 4-3- 2-.. | 2--- 4-5- 6--- 7-6- | 5--- ---- ..4- 5-..',
      '6--- --5- 4-2- 1--- | ..4- 5-6- 5--- 4-.. | 3--- --2- 3-5- 6--- | 5--- ---- .... 4-5-',
      '7--- 6-5- 4--- 2-.. | 5--- --4- 2-3- 4-.. | ..6- 5--- 4-2- 1--- | 3--- ---- .... 0-1-',
    ],
    strings: ['0... 1.3. 4... ..3.', '0... ..4. 3... 2...', '0... 2... ..3. 5...', '0... 1... 2... ....'],
    pulse: ['.... .... .... ....', '.... .... .... ....', '.... ..s. .... ..s.', '.... .... .... ....'],
  },
  // 田埂。短笛先行，隔拍回答的木梆让拾柴、放牧与垂钓都有轻快的步子。
  field: {
    bpm: 92,
    chords: 'DAGD GbeA DbGA GDAD GeDb GDAA GbeA GDAD',
    solo: 'fzlfzffl',
    tune: [
      '2-4- 5--- ..4- 5-6- | 5--- 3-2- 3--- .... | 2-4- 6-.. 5-4- 2--- | ..1- 2--- 4-2- 1-..',
      '2--- 4-5- 6-.. 5-6- | 7--- 6-5- ..4- 2-.. | 3-2- 1-.. 3-2- 1-0- | 2--- ---- .... 0-1-',
      '6-5- 4--- ..2- 4-5- | 4--- 5-6- 7--- 6-.. | 5-3- 2-.. 1-2- 3-5- | 4--- --.. .... 5-6-',
      '7-6- 5--- 6-.. 5-4- | 3-.. 2-3- 5--- ..6- | 5-4- 2-.. ..4- 5-6- | 5--- 4-2- 1--- ....',
      '2-4- 6--- ..5- 4-2- | 5-.. 4-5- 7--- 6-.. | 5-4- 3--- ..2- 3-4- | 5--- ---- .... 4-5-',
    ],
    strings: ['0... ..3. 1... 4.3.', '0... 2.4. ..3. ..1.', '0... ..3. 4... 1.2.', '0... 1.3. 4... ....'],
    pulse: ['d... ..s. .... k...', '.... k... ..s. ....', 'd... ..s. ..k. ..s.', '.... k... .... ....'],
  },
  // 案头。错开半拍的三弦与高音木片，偶尔给手上的工作让出一整拍。
  workshop: {
    bpm: 100,
    chords: 'bAGD eAbB bDGA beAD eGbf GAbB eGDA eAbB',
    solo: 'lzflzllz',
    tune: [
      '1-.. 2-4- ..5- 4-.. | 3-.. 0-.. 1-2- 3-.. | 2-4- 2-.. ..1- 2-.. | 4--- ..5- 4-2- 1-..',
      '3-.. 1-2- 3-.. 5-.. | 5-4- 3-.. 2-1- 0-.. | 1-2- 4--- ..2- 1-.. | 1--- .... .... 0-..',
      '1-.. 4-.. ..5- 6-5- | 3-2- 1-.. 3-.. ..5- | 5-4- 3-.. 2-.. 1-2- | 4--- ---- ..1- 2-..',
      '3-5- 6--- 5-4- 3-.. | 2-.. ..4- 6-5- 4-.. | 6-.. 4-.. 2-4- 5-6- | 5--- 4-.. ..2- 1-..',
      '2-4- 6-.. 5-.. 2-4- | 3-.. 5-.. ..3- 2-0- | 1-2- 4--- 6-.. 4-2- | 1--- ---- .... ....',
    ],
    strings: ['0... 3..4 ..1. 2...', '0... ..3. 1.2. ..4.', '0... 2.4. 3... ..1.', '0... 1... 2... ..3.'],
    pulse: ['d... K... ..s. k...', '.... k..s ..d. K...', 'd... ..k. .... k..s', '.... k... d... ....'],
  },
  // 渡口。四拍中划出 3+3+2 的摆动，长笛把起句带上一个八度。
  voyage: {
    bpm: 84,
    chords: 'bGDA eGAD bGDb eGAA GDbf ebAD GeDA eGAD',
    solo: 'ffzzfzff',
    tune: [
      '1--- --2- 4--- 5--- | 6--- --5- 4-2- .... | 2--- 4-5- 7--- --6- | 5--- ---- 3--- ....',
      '3--- 5-6- 5--- --3- | 2--- --1- 2--- 4--- | 3--- --2- 1-0- 1--- | 2--- ---- ---- ....',
      '4--- --2- 1--- 2-4- | 3--- 5-6- 5--- 3-.. | 2--- --4- 6--- --7- | 5--- ---- .... 5-6-',
      '7--- --6- 5--- 4-5- | 7--- 8-7- 6--- --5- | 4--- 2-4- 6--- --5- | 4--- ---- .... 2-4-',
      '3--- 5-6- 8--- --7- | 6--- --5- 4-2- .... | 3--- --4- 5--- 6--- | 5--- ---- .... 3-4-',
    ],
    strings: ['0... ..1. .... 3...', '0... ..4. .... 3.2.', '0... ..2. ..3. 4...', '0... ..1. .... 2...'],
    pulse: ['d... .... .... ..s.', '.... ..s. .... ....', 'd... .... ..s. d...', '.... .... .... ....'],
  },
  // 月井。低箫、泛音和来去很慢的笙，留出完整的无主旋律小节。
  night: {
    bpm: 64,
    chords: 'GeBD GmDD GeBb eGAA beGD fbeA GmBD GmDD',
    solo: 'cfzfcffc',
    tune: [
      '.... 2--- 4--- 5--- | 3--- ---- .... .... | 1--- ..2- 4--- .... | .... .... .... ....',
      '6--- --5- 4--- 2--- | .... 3--- --1- .... | 0--- 1-.. 2--- ---- | .... .... .... ....',
      '.... 1--- 2--- 3--- | 2--- ---- .... 4--- | 3--- --2- 1--- 2-.. | 0--- ---- .... ....',
      '.... 4--- 6--- 7--- | 5--- ---- .... .... | 2--- 4--- 5--- 6-.. | 5--- ---- .... ....',
      '4--- --2- 1--- .... | .... 2--- 4--- 6--- | 5--- --4- 3--- 1--- | 0--- ---- .... ....',
    ],
    strings: ['0... .... 3... ....', '0... .... ..2. ....', '0... .... 4... ..3.', '0... .... .... ....'],
    pulse: ['.... .... .... ....'],
  },
  // 山行。相同的音程缩短成切分音。低鼓与拨弦交错，第四小节收束。
  battle: {
    bpm: 120,
    chords: 'bGDA ebfB bGDA GeAB GAbf GDAB eAbG ebfB',
    solo: 'lzzlflzl',
    tune: [
      '1-.. 1-24 5--- 4-.. | 2-4- 6-.. 5-4- 2-.. | 2-.. 4-5- ..7- 6-5- | 3--- --.. 0-1- 2-3-',
      '3-5- ..6- 5-.. 3-2- | 1--- 2-4- 6-.. 4-2- | 4-2- 1-.. ..0- 1-2- | 1--- ---- .... 4-2-',
      '6-.. 4-2- 1-.. 2-4- | 3-5- ..6- 5--- 3-.. | 5--- ..3- 2-1- 0-.. | 1--- ---- ..4- 5-6-',
      '7--- 6-57 ..6- 5-4- | 3-5- 6-.. 5--- 4-2- | 4-6- ..7- 6-.. 4-2- | 4--- --.. 2-4- 5-6-',
      '7-.. 7-6- 5-4- 2-.. | 5-4- 2-.. 4-5- 6-7- | 8--- 7-6- 5-.. 3-2- | 1--- ---- .... 0-1-',
    ],
    strings: ['0... 2.1. ..2. 4.1.', '0... ..3. 1... 2.4.', '0.1. ..2. ..1. 3...', '0... 2... 1... 2...'],
    pulse: ['D... ..d. k... ..s.', 'd... k..s ..d. k...', 'D... ..k. d... ..d.', 'd... k... ..d. ....'],
  },
  // 夜渡。低音持续在羽音上盘旋，鼓皮从低到高，长笛在重拍之间进来。
  boss: {
    bpm: 134,
    chords: 'BbGB ebAB BbGb eGfB GeBA GeAb bAGB ebAB',
    solo: 'zlflfzll',
    tune: [
      '1--- ..1- 2-4- 5-.. | 6-.. 5-4- ..2- 1-.. | 2-4- 6--- 7-.. 6-5- | 4--- ---- ..2- 1-..',
      '3--- ..5- 6-5- 3-.. | 1-.. 2-4- 6-.. 7-6- | 5-4- 3-.. 2-1- 0-.. | 1--- ---- .... 1-11',
      '1-.. 4-.. 6-7- 6-.. | 5-.. 3-.. 2-4- 5-.. | 4--- 2-1- ..0- 1-2- | 1--- ---- .... 5-6-',
      '7--- --6- 5-4- 2-4- | 3-5- 6--- ..7- 8-7- | 6-.. 4-6- 7--- 6-5- | 3--- --.. 4-5- 6-7-',
      '9--- 8-7- 6-.. 7-6- | 5-.. 6-5- ..3- 2-3- | 5-6- 5-4- 3--- 2-0- | 1--- ---- .... 1-2-',
    ],
    strings: ['0... 1.2. 0... 2.1.', '0.2. ..1. 0... 4.3.', '0... 3.2. ..1. 2.1.', '0... 1... 2... ..1.'],
    pulse: ['D... ..d. T... d..t', 'D... t..t ..D. T...', 'D... ..T. d..t ..d.', 'D... T... ..d. t.t.'],
  },
}

// 每种乐器只在第一次演奏时合成一个单声道样本。变调和包络交给音频线程，
// 正常播放时无需 JavaScript 逐帧运算。上下文关闭后样本随 WeakMap 回收。
const sampleRate = 22050
const banks = new WeakMap()
const instruments = {
  // 采样基准音、秒数、起音、收尾、声场。筝、三弦、泛音、低弦。
  z: { root: 64, seconds: 2.5, attack: 0.003, tail: 0.44, pan: -0.19 },
  l: { root: 62, seconds: 1.9, attack: 0.003, tail: 0.23, pan: 0.22 },
  c: { root: 69, seconds: 3.2, attack: 0.012, tail: 0.6, pan: 0.3 },
  q: { root: 42, seconds: 2.2, attack: 0.009, tail: 0.3, pan: -0.04 },
  // 箫、笙
  f: { root: 69, seconds: 3.8, attack: 0.07, tail: 0.18, pan: 0.09 },
  r: { root: 57, seconds: 4.1, attack: 0.48, tail: 0.45, pan: -0.24 },
  // 鼓心、鼓边、木梆、沙粒
  d: { root: 38, seconds: 0.68, attack: 0.002, tail: 0.16, pan: 0 },
  t: { root: 49, seconds: 0.44, attack: 0.002, tail: 0.12, pan: 0.14 },
  k: { root: 72, seconds: 0.2, attack: 0.002, tail: 0.06, pan: 0.25 },
  s: { root: 72, seconds: 0.14, attack: 0.011, tail: 0.04, pan: -0.24 },
}

const hz = (note) => 440 * 2 ** ((note - 69) / 12)

// 二阶谐振器。每个分音各自衰减，高频先散去，留下琴身的低频共鸣。
function partial(samples, frequency, level, decay) {
  const angle = (2 * Math.PI * frequency) / sampleRate
  const radius = Math.exp(-1 / (decay * sampleRate))
  const a = 2 * radius * Math.cos(angle)
  const b = radius * radius
  let x = Math.sin(angle) * level
  let y = 0
  for (let i = 0; i < samples.length; i++) {
    samples[i] += x
    const next = a * x - b * y
    y = x
    x = next
  }
}

// [频率比，振幅，衰减时间]。成对的微偏音让长弦和金属泛音有细微的拍频。
const resonances = {
  z: [
    [1, 0.58, 0.54],
    [1.004, 0.17, 0.29],
    [2.002, 0.27, 0.21],
    [3.008, 0.15, 0.32],
    [4.015, 0.07, 0.08],
    [5.04, 0.12, 0.1],
    [7.09, 0.08, 0.06],
    [9.14, 0.04, 0.035],
  ],
  l: [
    [1, 0.54, 0.32],
    [2.006, 0.34, 0.18],
    [3.018, 0.18, 0.22],
    [4.02, 0.04, 0.16],
    [5.07, 0.1, 0.09],
    [6.11, 0.08, 0.07],
    [8.14, 0.06, 0.04],
  ],
  c: [
    [1, 0.47, 0.78],
    [1.006, 0.21, 0.4],
    [2.01, 0.13, 0.31],
    [2.71, 0.1, 0.27],
    [4.13, 0.07, 0.15],
    [5.45, 0.06, 0.1],
  ],
  q: [
    [1, 0.6, 0.47],
    [2, 0.27, 0.31],
    [3, 0.14, 0.18],
    [4.004, 0.075, 0.13],
    [6.01, 0.04, 0.07],
  ],
  r: [
    [1, 0.39, 3.5],
    [1.005, 0.22, 3.6],
    [2, 0.19, 3],
    [3, 0.09, 2.8],
    [4.003, 0.04, 2.5],
  ],
  f: [
    [1, 0.71, 4],
    [2, 0.16, 2],
    [3, 0.085, 2.4],
    [4, 0.05, 1],
    [6, 0.024, 0.48],
  ],
  k: [
    [1, 0.66, 0.032],
    [1.48, 0.31, 0.019],
    [2.86, 0.17, 0.013],
    [4.3, 0.08, 0.009],
  ],
}

// 鼓皮受力后音高先降再稳，鼓边多一层短促的高频。
function drum(samples, pitch) {
  let phase = 0
  let bend = 1.35
  let body = 0.73
  const step = (2 * Math.PI * pitch) / sampleRate
  for (let i = 0; i < samples.length; i++) {
    phase += step * (1 + bend)
    samples[i] += Math.sin(phase) * body
    bend *= 0.996
    body *= 0.99961
  }
  partial(samples, pitch * 1.58, 0.23, 0.12)
  partial(samples, pitch * 2.32, 0.14, 0.044)
}

function sample(ctx, voice) {
  let bank = banks.get(ctx)
  if (!bank) {
    bank = new Map()
    banks.set(ctx, bank)
  }
  if (bank.has(voice)) return bank.get(voice)
  const { root, seconds } = instruments[voice]
  const buffer = ctx.createBuffer(1, Math.ceil(sampleRate * seconds), sampleRate)
  const data = buffer.getChannelData(0)
  const pitch = hz(root)
  if (voice === 'd' || voice === 't') drum(data, pitch)
  for (const [ratio, level, decay] of resonances[voice] || []) {
    partial(data, pitch * ratio, level, decay)
  }

  // 箫的气流、拨片与鼓槌的触弦声来自可复现的同一段噪声。
  const breath = voice === 'f'
  const brush = voice === 's'
  let seed = 43
  let fast = 0
  let slow = 0
  let level = brush ? 0.85 : breath ? 0.26 : 0.15
  const fade = breath ? 0.99955 : brush ? 0.9988 : 0.996
  for (let i = 0; i < data.length; i++) {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0
    const noise = seed / 2147483648 - 1
    fast += (noise - fast) * 0.52
    slow += (noise - slow) * 0.14
    level *= fade
    data[i] += (brush ? noise - fast : fast - slow) * (level + (breath ? 0.078 : 0))
  }
  // 分数帧起音时音源可能比增益自动化早一个采样点，先从零接入。
  for (let i = 0; i < 12; i++) data[i] *= i / 12
  bank.set(voice, buffer)
  return buffer
}

function play(ctx, output, voice, note, volume, time, length) {
  const spec = instruments[voice]
  const source = ctx.createBufferSource()
  source.buffer = sample(ctx, voice)
  const speed = 2 ** ((note - spec.root) / 12)
  source.playbackRate.setValueAtTime(speed, time)
  const duration = Math.min(length + spec.tail, (spec.seconds * 0.94) / speed)
  const attack = Math.min(spec.attack, duration * 0.34)
  const end = time + duration
  if (voice === 'f') {
    // 每句开头略低，托住长音再逐渐加上揉音，不额外创建低频振荡器。
    const pitch = source.detune
    pitch.setValueAtTime(-26, time)
    pitch.linearRampToValueAtTime(2, time + attack * 1.6)
    for (let at = time + 0.26, sign = 1; at < end; at += 0.102, sign *= -1) {
      pitch.linearRampToValueAtTime(sign * Math.min(11, (at - time) * 16), at)
    }
  }
  const envelope = ctx.createGain()
  const amp = envelope.gain
  amp.value = 0
  amp.setValueAtTime(0, time)
  amp.linearRampToValueAtTime(volume, time + attack)
  amp.linearRampToValueAtTime(volume * 0.85, Math.max(time + attack, end - spec.tail))
  amp.linearRampToValueAtTime(0, end)
  source.connect(envelope)
  const pan = spec.pan && ctx.createStereoPanner ? ctx.createStereoPanner() : null
  if (pan) {
    pan.pan.setValueAtTime(spec.pan, time)
    envelope.connect(pan)
    pan.connect(output)
  } else {
    envelope.connect(output)
  }
  source.start(time)
  source.stop(end + 0.005)
}

// 下方和弦从低到高。B 是低音持续的羽调空五度，m 为属和弦挂留。
const chords = {
  D: [38, 45, 50, 54, 57, 62],
  G: [43, 50, 55, 59, 62, 66],
  A: [45, 52, 57, 61, 64, 69],
  b: [35, 42, 47, 50, 54, 59],
  B: [35, 42, 47, 54, 59, 66],
  e: [40, 47, 52, 55, 59, 64],
  f: [42, 49, 54, 57, 61, 66],
  m: [45, 52, 57, 62, 64, 69],
}
const melody = [57, 59, 62, 64, 66, 69, 71, 74, 76, 78]
const phrases = [0, 1, 0, 2, 3, 4, 3, 1]
const leadLevel = { z: 0.235, l: 0.24, f: 0.155, c: 0.18 }
const beatLevel = { d: 0.2, t: 0.145, k: 0.081, s: 0.12 }

function arrange(scene, theme) {
  const { bpm } = theme
  const chart = theme.chords.replaceAll(' ', '')
  const bars = chart.length
  const tickSeconds = 15 / bpm
  const notes = Array.from({ length: bars * 16 }, () => [])
  const lines = theme.tune.map((line) => line.replaceAll(' ', '').split('|'))
  const forceful = scene === 'battle' || scene === 'boss'
  for (let bar = 0; bar < bars; bar++) {
    const phrase = Math.floor(bar / 4)
    const line = lines[phrases[phrase]][bar % 4]
    const voice = theme.solo[phrase]
    const chord = chords[chart[bar]]
    const turn = bar % 4 === 3
    const pattern = turn ? 3 : (bar + phrase) % 3
    const strings = theme.strings[pattern].replaceAll(' ', '')
    const beat = theme.pulse[pattern % theme.pulse.length].replaceAll(' ', '')
    const lift = [0.94, 1, 0.9, 1, 1.07, 1.03, 0.97, 0.93][phrase]
    for (let i = 0; i < 16; i++) {
      const cursor = 16 * bar + i
      // 只稍稍拖后反拍，鼓的重拍落在格线上。相同段落每次循环都能对齐。
      const swing = i % 4 === 2 ? tickSeconds * (forceful ? 0.026 : 0.078) : 0
      const touch = (0.945 + Math.sin(cursor * 17) * 0.055) * lift
      const add = (instrument, note, volume, steps, delay = 0) => {
        notes[cursor].push([instrument, note, volume * touch, delay + swing, steps * tickSeconds])
      }
      if (line[i] !== '-' && line[i] !== '.') {
        let span = 1
        while (line[i + span] === '-') span++
        const note = melody[Number(line[i])]
        add(voice, note, leadLevel[voice] * (span === 1 ? 0.74 : 1), span * 0.83, 0.012)
      }
      if (strings[i] !== '.') {
        const degree = Number(strings[i])
        if (degree < 2) {
          add('q', chord[degree], degree === 0 ? 0.205 : 0.146, forceful ? 2 : 3.8)
        } else {
          add(voice === 'z' ? 'l' : 'z', chord[degree], forceful ? 0.14 : 0.129, 2.4, 0.005)
        }
      }
      if (beat[i] !== '.') {
        const hit = beat[i].toLowerCase()
        const accent = beat[i] === hit ? 0.72 : 1
        add(hit, instruments[hit].root + (accent === 1 ? -1 : 0), beatLevel[hit] * accent, 3)
      }
      // 展开段与夜景用一对笙簧衬底，错开入声。收句时只留下尾韵。
      if ((scene === 'night' || scene === 'voyage' || phrase === 4 || phrase === 5) && !turn) {
        if (i === 0) add('r', chord[2], 0.082, 11)
        if (i === 1) add('r', chord[4], 0.056, 10)
      }
      if (i === 10 && turn && phrase % 2 === 1 && !forceful) {
        add('c', chord[2] + 12, 0.105, 4)
      }
    }
  }
  return { bpm, bars, notes }
}

const parts = Object.entries(themes).map(([scene, theme]) => [scene, arrange(scene, theme)])
export const scores = Object.fromEntries(parts.map(([scene, { bpm, bars }]) => [scene, { bpm, bars }]))
const music = Object.fromEntries(parts)

/** 每小节 16 个十六分音符。宿主负责调度、场景淡变与总线音量。 */
export function scheduleStep(ctx, output, scene, tick, time) {
  const voices = music[scene]?.notes?.[tick]
  if (!voices) return
  for (const [voice, note, volume, delay, length] of voices) {
    play(ctx, output, voice, note, volume, time + delay, length)
  }
}
