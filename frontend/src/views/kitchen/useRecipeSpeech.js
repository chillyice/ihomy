import { onScopeDispose, ref } from 'vue'
import { cookCommand } from './recipeCommands'

// 不保存听到的文字。每轮仅接收一个最终结果，旧引擎延迟返回的结果不能操作新步骤。
export function useRecipeSpeech(language, voice, onCommand) {
  const noisy = ref(false)
  let lastAction, acceptedAt
  const reading = ref(false)
  const microphone = ref(false)
  const listening = ref(false)
  const speaking = ref(false)
  const notice = ref('')
  let engine, utterance
  let restart, idle, listenTimeout, speechTimeout, clearNotice
  let disposed = false
  let blocked = false
  let intro = false
  let rapidEnds = 0

  function message(key) {
    clearTimeout(clearNotice)
    notice.value = key ? voice(key) : ''
    if (key)
      clearNotice = setTimeout(() => {
        notice.value = ''
      }, 6000)
  }

  function dropEngine() {
    clearTimeout(restart)
    clearTimeout(listenTimeout)
    listening.value = false
    const old = engine
    engine = null
    try {
      old?.abort()
    } catch {
      /* 浏览器已结束这一轮收音 */
    }
  }

  function stopMic(reason) {
    microphone.value = false
    intro = false
    clearTimeout(idle)
    dropEngine()
    if (reason) message(reason)
  }

  function refreshIdle() {
    clearTimeout(idle)
    rapidEnds = 0
    idle = setTimeout(() => stopMic('idle'), 180000)
  }

  function canListen() {
    return microphone.value && !engine && !disposed && !document.hidden && !blocked && !speaking.value
  }

  function schedule(delay = noisy.value ? 750 : 450) {
    clearTimeout(restart)
    if (canListen()) restart = setTimeout(listen, delay)
  }

  function listen() {
    if (!canListen()) return
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition
    if (!Recognition) return stopMic('unavailable')
    const started = Date.now()
    try {
      const current = new Recognition()
      engine = current
      current.lang = language()
      current.continuous = false
      current.interimResults = false
      current.maxAlternatives = 1
      current.onstart = () => {
        if (engine !== current) return
        clearTimeout(listenTimeout)
        listenTimeout = setTimeout(() => {
          dropEngine()
          schedule()
        }, 60000)
        // 先获得浏览器授权，拒绝时不擅自开启自动朗读。
        if (intro) {
          intro = false
          dropEngine()
          onCommand({ action: 'read' })
          schedule()
        } else listening.value = true
      }
      current.onresult = (event) => {
        if (engine !== current || document.hidden) return
        const result = event.results[event.resultIndex]
        if (!result?.isFinal) return
        dropEngine()
        const text = result[0]?.transcript ?? ''
        const prefix = language() === 'en-US' ? /^\s*chef[\s,.!?]+/i : /^\s*小\s*厨[\s，,。！？!、]*/
        const phrase = text.replace(prefix, '')
        const command = text.length <= 80 && cookCommand(phrase)
        // 仅记录动作和参数。没有置信度的浏览器也能使用前缀和重复保护。
        if (noisy.value && command?.action !== 'micOff') {
          const confidence = result[0]?.confidence
          if (!command || text === phrase || (confidence > 0 && confidence < 0.55)) return schedule()
          const key = command.action + '/' + (command.value ?? '')
          const now = performance.now()
          if (lastAction === key && now - acceptedAt < 1800) return schedule()
          lastAction = key
          acceptedAt = now
        }
        if (command) {
          refreshIdle()
          message()
          onCommand(command)
        } else message('unclear')
        schedule()
      }
      function ended() {
        if (engine !== current) return
        dropEngine()
        rapidEnds = Date.now() - started < 900 ? rapidEnds + 1 : 0
        if (rapidEnds >= 3) stopMic('failed')
        else schedule(600)
      }
      current.onerror = ({ error }) => {
        if (engine !== current) return
        if (error === 'no-speech' || error === 'aborted') return ended()
        if (error === 'not-allowed' || error === 'service-not-allowed') stopMic('denied')
        else stopMic(error === 'network' ? 'network' : 'failed')
      }
      current.onend = ended
      listenTimeout = setTimeout(() => stopMic('failed'), 30000)
      current.start()
    } catch (error) {
      stopMic(error.name === 'NotAllowedError' ? 'denied' : 'failed')
    }
  }

  function startMic() {
    if (disposed || document.hidden || microphone.value || blocked) return
    if (window.isSecureContext === false) return message('secure')
    message()
    stopSpeech()
    lastAction = undefined
    microphone.value = true
    intro = true
    refreshIdle()
    listen()
  }

  // Safari / Chromium 均可能在 cancel 之后补发 end 或 error。先作废身份，再停止自己的朗读。
  function stopSpeech() {
    clearTimeout(speechTimeout)
    const previous = utterance
    utterance = null
    speaking.value = false
    if (previous) window.speechSynthesis?.cancel()
    schedule()
  }

  function say(text, onEnd) {
    if (disposed || document.hidden || blocked || !text) return
    stopSpeech()
    dropEngine()
    speaking.value = true
    function finish(failed) {
      clearTimeout(speechTimeout)
      utterance = null
      speaking.value = false
      if (failed) {
        reading.value = false
        message('noVoice')
      }
      onEnd?.()
      schedule()
    }
    function next(rest) {
      if (!rest) return finish(false)
      // 长句分段，避免浏览器吞掉长文本。优先从标点处分开，不拆开代理对。
      const chars = Array.from(rest.slice(0, 130))
      const limit = language() === 'en-US' ? 110 : 48
      const end = chars.length <= limit ? chars.length : chars.slice(0, limit).findLastIndex((c) => /[。！？，,.!? \n]/.test(c)) + 1
      const chunk = chars.slice(0, end > limit / 3 || chars.length <= limit ? end : limit).join('')
      try {
        const part = new window.SpeechSynthesisUtterance(chunk)
        part.lang = language()
        part.rate = 0.96
        utterance = part
        part.onend = () => {
          if (part !== utterance) return
          clearTimeout(speechTimeout)
          next(rest.slice(chunk.length).trimStart())
        }
        part.onerror = () => {
          if (part === utterance) finish(true)
        }
        speechTimeout = setTimeout(
          () => {
            if (utterance !== part) return
            stopSpeech()
            finish(true)
          },
          12000 + chunk.length * 700,
        )
        window.speechSynthesis.speak(part)
      } catch {
        finish(true)
      }
    }
    next(text.trim())
  }

  function block(value) {
    if (blocked === value) return
    blocked = value
    if (value) {
      dropEngine()
      stopSpeech()
    } else schedule()
  }

  function background() {
    stopMic()
    stopSpeech()
  }
  onScopeDispose(() => {
    disposed = true
    background()
    clearTimeout(clearNotice)
  })
  return { noisy, reading, microphone, listening, speaking, notice, startMic, stopMic, say, stopSpeech, message, block, background }
}
