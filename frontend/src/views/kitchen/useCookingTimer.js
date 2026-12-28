import { onScopeDispose, ref } from 'vue'
import { timeLeft } from './recipeSteps'

// 一个跟做会话只开一个计时。翻步、锁屏或页面在后台时按截止时间对账，不累减 tick。
export function useCookingTimer(onPreparation, restored, onChange) {
  let prepLead = 0
  const owner = ref(-1)
  const left = ref(0)
  const running = ref(false)
  const finished = ref(false)
  let end = 0
  let interval
  let sound

  if (restored?.owner >= 0) {
    owner.value = restored.owner
    end = restored.end
    prepLead = restored.lead
    left.value = end ? timeLeft(end, Date.now()) : restored.left
    finished.value = left.value === 0
    running.value = end > 0 && !finished.value
    if (running.value) {
      enableSound()
      interval = setInterval(() => tick(true), 250)
    }
  }
  function snapshot() {
    return { owner: owner.value, end: running.value ? end : 0, left: running.value ? 0 : left.value, lead: prepLead }
  }

  function enableSound() {
    try {
      sound ??= new AudioContext()
      sound.resume().catch(() => {})
    } catch {
      /* 无音频设备 */
    }
  }

  function ring() {
    try {
      if (sound?.state !== 'running') return
      const tone = sound.createOscillator()
      const gain = sound.createGain()
      tone.connect(gain).connect(sound.destination)
      const now = sound.currentTime
      tone.frequency.value = 830
      gain.gain.setValueAtTime(0.16, now)
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.9)
      tone.start()
      tone.stop(now + 1)
    } catch {
      /* 计时到点仍有文字提醒 */
    }
  }

  function tick(automatic = false) {
    if (!running.value) return
    left.value = timeLeft(end, Date.now())
    if (left.value === 0) {
      clearInterval(interval)
      running.value = false
      finished.value = true
      ring()
    } else if (automatic && left.value >= 10 && left.value <= prepLead && onPreparation?.(owner.value, left.value)) {
      prepLead = 0
      onChange?.()
    }
  }

  function toggle(index, seconds) {
    if (finished.value) return reset()
    if (running.value) {
      tick()
      clearInterval(interval)
      running.value = false
      onChange?.()
      return
    }
    if (owner.value === -1) {
      if (!seconds) return
      prepLead = seconds >= 60 ? 30 : seconds >= 30 ? 15 : 0
      owner.value = index
      left.value = seconds
    }
    enableSound()
    end = Date.now() + left.value * 1000
    running.value = true
    interval = setInterval(() => tick(true), 250)
    onChange?.()
  }

  function reset(save = true) {
    clearInterval(interval)
    running.value = finished.value = false
    prepLead = 0
    owner.value = -1
    left.value = end = 0
    sound?.close().catch(() => {})
    sound = null
    if (save) onChange?.()
  }

  onScopeDispose(() => reset(false))
  return { snapshot, owner, left, running, finished, toggle, reset, tick }
}
