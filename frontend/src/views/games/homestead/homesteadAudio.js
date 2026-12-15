import { scores, scheduleStep } from './homesteadScore'
import { playEffect } from './homesteadEffects'

export const soundKey = 'ihomy:homestead:sound:v1'
export const songIds = ['home', 'field', 'workshop', 'voyage', 'night', 'battle', 'boss']
const defaults = { music: true, effects: true, musicVolume: 42, effectsVolume: 58, song: 'auto' }

export function readSoundSettings() {
  try {
    const saved = JSON.parse(localStorage.getItem(soundKey))
    const result = { ...defaults }
    for (const key of ['music', 'effects']) {
      if (typeof saved?.[key] === 'boolean') result[key] = saved[key]
      const volume = key + 'Volume'
      if (Number.isFinite(saved?.[volume])) result[volume] = Math.max(0, Math.min(100, Math.round(saved[volume])))
    }
    if (songIds.includes(saved?.song)) result.song = saved.song
    return result
  } catch {
    return { ...defaults }
  }
}

export function saveSoundSettings(settings) {
  try {
    localStorage.setItem(soundKey, JSON.stringify(settings))
  } catch {
    // 禁用存储时仍保留本次游戏里的选择。
  }
}

const fieldSkills = new Set(['WOOD', 'STONE', 'RANCH', 'FORAGE', 'FISHING', 'FARM'])
const travels = new Set(['DUNGEON', 'EXPLORE', 'WILD', 'TRAIL', 'RIVER'])
const workshop = new Set(['TRADE', 'ENHANCE', 'CONVERT', 'GEMCUTTING', 'SALVAGE'])
export function sceneFor(pane, skill, activity, night) {
  if (travels.has(pane)) return 'voyage'
  if (workshop.has(pane)) return 'workshop'
  const work = pane === 'WORK' ? skill : pane === 'VILLAGE' ? activity : null
  if (work === 'STARGAZING') return 'night'
  if (work === 'DUNGEON') return 'voyage'
  if (work) return fieldSkills.has(work) ? 'field' : 'workshop'
  return night ? 'night' : 'home'
}

// 每个游戏实例独占一份音频图。手机浏览器首次手势前不创建 AudioContext。
export function createHomesteadAudio(report, createContext = () => new (window.AudioContext || window.webkitAudioContext)()) {
  let context = null,
    musicBus = null,
    voices = null,
    effectsBus = null,
    track = null,
    clock = null
  let unlocked = false,
    disposed = false,
    resuming = false,
    sleeping = false
  let scene = 'home',
    music = 0,
    effects = 0,
    variation = 0
  const tails = new Map()
  const positions = new Map()
  const played = new Map()
  function setLevel(param, level, lag = 0.025) {
    param.setTargetAtTime(level, context.currentTime, lag)
  }
  function channel(level) {
    const node = context.createGain()
    node.gain.value = level
    node.connect(context.destination)
    return node
  }
  function stopClock() {
    clearInterval(clock)
    clock = null
  }
  function endMusic() {
    stopClock()
    if (track) positions.set(track.id, track.tick)
    track?.out.disconnect()
    track = null
    tails.forEach((timeout, node) => {
      clearTimeout(timeout)
      node.disconnect()
    })
    tails.clear()
    voices?.disconnect()
    voices = null
    musicBus?.disconnect()
    musicBus = null
  }
  function endEffects() {
    effectsBus?.disconnect()
    effectsBus = null
    played.clear()
  }
  function tick() {
    if (!track || context.state !== 'running') return
    const { bpm, bars } = scores[track.id]
    const step = 15 / bpm
    const now = context.currentTime
    // 后台或主线程阻塞以后略过错过的拍子，不能一次挤出整段声音。
    if (track.next < now - 0.025) {
      const skip = Math.ceil((now - track.next) / step)
      track.tick = (track.tick + skip) % (bars * 16)
      track.next += skip * step
    }
    while (track.next < now + 0.17) {
      scheduleStep(context, track.out, track.id, track.tick, Math.max(now, track.next))
      track.tick = (track.tick + 1) % (bars * 16)
      track.next += step
    }
  }
  function playScene() {
    if (!musicBus) {
      musicBus = channel(music)
      voices = context.createGain()
      voices.connect(musicBus)
      // 两个不带反馈的短反射，余音和干声一起受音乐开关控制。
      for (const [seconds, level] of [
        [0.081, 0.105],
        [0.169, 0.065],
      ]) {
        const delay = context.createDelay(0.25),
          echo = context.createGain()
        delay.delayTime.value = seconds
        echo.gain.value = level
        voices.connect(delay)
        delay.connect(echo)
        echo.connect(musicBus)
      }
    }
    setLevel(musicBus.gain, music)
    if (track?.id !== scene) {
      if (track) {
        positions.set(track.id, track.tick)
        const previous = track.out
        setLevel(previous.gain, 0, 0.115)
        tails.set(
          previous,
          setTimeout(() => {
            previous.disconnect()
            tails.delete(previous)
          }, 720),
        )
      }
      const out = context.createGain()
      out.gain.value = 0
      out.connect(voices)
      setLevel(out.gain, 1, 0.115)
      // 临时进工坊、切后台或打完一场后，从上次的下一拍接着演奏。
      const beat = Math.ceil((positions.get(scene) || 0) / 4) * 4
      track = { id: scene, out, tick: beat % (scores[scene].bars * 16), next: context.currentTime + 0.025 }
      tick()
    }
    if (clock === null) clock = setInterval(tick, 72)
  }
  function reconcile() {
    if (disposed || !context) return
    if (!music) endMusic()
    if (!effects) endEffects()
    if (!music && !effects) {
      if (!sleeping) {
        sleeping = true
        context.suspend().catch(() => {})
      }
      report('off')
      return
    }
    if (context.state !== 'running') {
      stopClock()
      report('waiting')
      return
    }
    if (music) playScene()
    if (effects) {
      if (!effectsBus) effectsBus = channel(effects)
      else setLevel(effectsBus.gain, effects)
    }
    report('playing')
  }
  function activate() {
    if (disposed) return
    unlocked = true
    if (!music && !effects) return
    try {
      if (!context) {
        context = createContext()
        context.onstatechange = reconcile
      }
      if (context.state === 'running' && !sleeping) {
        reconcile()
        return
      }
      if (resuming && !sleeping) return
      sleeping = false
      resuming = true
      context
        .resume()
        .then(reconcile, () => {
          if (!disposed) report('waiting')
        })
        .finally(() => {
          resuming = false
        })
    } catch {
      report('unavailable')
    }
  }
  return {
    activate,
    mix(id, songVolume, soundVolume) {
      scene = id
      music = songVolume / 100
      effects = soundVolume / 100
      if (!unlocked || disposed) return
      if ((music || effects) && (!context || sleeping)) activate()
      else reconcile()
    },
    effect(cue, work = false) {
      if (!cue || !effects || !effectsBus || context?.state !== 'running' || disposed) return
      const now = context.currentTime
      // 连续伤害、连锁反弹或同时结算多件物品只提示一次。
      const cooldown = work ? 0.8 : 0.09
      if (now - (played.get(cue) ?? -Infinity) < cooldown) return
      played.set(cue, now)
      playEffect(context, effectsBus, cue, variation++)
    },
    dispose() {
      disposed = true
      endMusic()
      endEffects()
      if (context) {
        context.onstatechange = null
        context.close().catch(() => {})
        context = null
      }
    },
  }
}
