import { onScopeDispose, ref } from 'vue'
import { cookCommand } from './recipeCommands'

// 不保存听到的文字。每轮仅接收一个最终结果，旧引擎延迟返回的结果不能操作新步骤。
export function useRecipeSpeech(language, voice, onCommand, parse = cookCommand) {
  const noisy = ref(false)
  let lastAction, acceptedAt
  let lastRetry = -Infinity
  let hintsUnsupported = false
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
  const trial = ref(null)
  let roundTimeout
  let rapidEnds = 0

  let hearing = false

  function dishDue(text) {
    if (disposed || document.hidden || blocked || hearing || speaking.value || notice.value) return false
    message('otherDish', { text })
    if (reading.value || microphone.value) say(text)
    return true
  }

  function preparation(time, items) {
    if (disposed || document.hidden || blocked || hearing || speaking.value || notice.value) return false
    message('prepareSoon', { time, items })
    if (reading.value) say(notice.value)
    return true
  }

  function message(key, vars) {
    clearTimeout(clearNotice)
    notice.value = key ? voice(key, vars) : ''
    if (key)
      clearNotice = setTimeout(() => {
        notice.value = ''
      }, 6000)
  }

  function dropEngine() {
    hearing = false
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
    clearTimeout(roundTimeout)
    roundTimeout = undefined
    if (trial.value?.round !== 4) trial.value = null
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

  function setHints(current) {
    if (!noisy.value || hintsUnsupported || !window.SpeechRecognitionPhrase || !('phrases' in current)) return false
    const hints =
      current.lang === 'en-US'
        ? [
            'Chef next step',
            'Chef previous step',
            'Chef what do I do next',
            'Chef where was I',
            'Chef what should I prepare next',
            'Chef repeat',
            'Chef ingredients',
            'Chef start timer',
            'Chef pause timer',
            'Chef resume timer',
            'Chef time left',
            'stop listening',
          ]
        : [
            '小厨下一步',
            '小厨上一步',
            '小厨下一步怎么做',
            '小厨刚才做到哪一步了',
            '小厨下一步准备什么',
            '小厨什么时候放',
            '小厨放多少',
            '小厨再读一遍',
            '小厨读用料',
            '小厨全部用料',
            '小厨开始计时',
            '小厨暂停计时',
            '小厨继续计时',
            '小厨还剩多久',
            '关闭语音',
          ]
    try {
      current.phrases = hints.map((text) => new window.SpeechRecognitionPhrase(text, 3))
      return true
    } catch {
      hintsUnsupported = true
      return false
    }
  }

  function noisyCommand(result, english) {
    const text = result[0]?.transcript ?? ''
    if (text.length > 80) return
    const prefix = english ? /^\s*chef[\s,.!?]+/i : /^\s*小\s*厨[\s，,。！？!、]*/
    const phrase = text.replace(prefix, '')
    const addressed = text !== phrase
    const body = english || addressed ? phrase : text.replace(/^\s*小\s*[初出橱楚][\s，,。！？!、]*/, '')
    const command = parse(body)
    if (command?.action === 'micOff') return cookCommand(phrase)
    if (!command || text === body) return
    const same = (other) =>
      command.action === other.action &&
      command.kind === other.kind &&
      command.value === other.value &&
      command.name === other.name &&
      command.seconds === other.seconds &&
      command.label === other.label
    // 备选只能印证称呼，禁止用次选替换主结果的意思或计时数字。
    const others = []
    let veto = false
    for (let i = 1; i < 3; i++) {
      const candidate = result[i]?.transcript
      if (!candidate || candidate.length > 80 || !prefix.test(candidate)) continue
      const candidateBody = candidate.replace(prefix, '')
      if (/^(?:不|don't\b|do not\b)/i.test(candidateBody)) veto = true
      const other = parse(candidateBody)
      if (other) others.push(other)
    }
    if (!addressed && !others.some(same)) return
    const now = performance.now()
    if (lastAction && same(lastAction) && now - acceptedAt < 1800) return
    const confidence = result[0].confidence
    if ((confidence > 0 && confidence < 0.55) || veto || others.some((other) => !same(other))) {
      if (now - lastRetry >= 8000) {
        lastRetry = now
        message('retryCommand')
        if (reading.value) say(voice('retryCommand'))
      }
      return
    }
    lastAction = command
    acceptedAt = now
    return command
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
      current.maxAlternatives = noisy.value ? 3 : 1
      const hinted = setHints(current)
      function retryWithoutHints() {
        hintsUnsupported = true
        dropEngine()
        schedule(350)
      }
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
        } else {
          listening.value = true
          if (trial.value && roundTimeout === undefined) {
            roundTimeout = setTimeout(() => score(null), trial.value.round === 0 ? 6000 : 8000)
          }
        }
      }
      current.onspeechstart = () => {
        if (engine === current) hearing = true
      }
      current.onresult = (event) => {
        if (engine !== current || document.hidden) return
        const result = event.results[event.resultIndex]
        if (!result?.isFinal) return
        dropEngine()
        const text = result[0]?.transcript ?? ''
        const prefix = language() === 'en-US' ? /^\s*chef[\s,.!?]+/i : /^\s*小\s*厨[\s，,。！？!、]*/
        const phrase = text.replace(prefix, '')
        const command = noisy.value ? noisyCommand(result, current.lang === 'en-US') : text.length <= 80 && parse(phrase)
        if (!command && noisy.value) return schedule(350)
        if (command) {
          refreshIdle()
          message()
          if (trial.value) score(command)
          else onCommand(command)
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
        if (hinted && error === 'phrases-not-supported') return retryWithoutHints()
        if (error === 'no-speech' || error === 'aborted') return ended()
        if (error === 'not-allowed' || error === 'service-not-allowed') stopMic('denied')
        else stopMic(error === 'network' ? 'network' : 'failed')
      }
      current.onend = ended
      listenTimeout = setTimeout(() => stopMic('failed'), 30000)
      try {
        current.start()
      } catch (error) {
        if (hinted && error.name === 'NotSupportedError') return retryWithoutHints()
        throw error
      }
    } catch (error) {
      stopMic(error.name === 'NotAllowedError' ? 'denied' : 'failed')
    }
  }

  function score(command) {
    const sample = trial.value
    if (!sample || roundTimeout === undefined) return
    if (command?.action === 'micOff') return stopMic()
    if (!sample.round && command) {
      sample.ambient++
      return
    }
    const expected = [null, 'next', 'ingredients', 'start'][sample.round]
    if (expected) {
      if (!command) sample.misses++
      else if (command.action === expected && (expected !== 'start' || command.value === 180)) sample.hits++
      else sample.wrong++
    }
    clearTimeout(roundTimeout)
    roundTimeout = undefined
    sample.round++
    message()
    if (sample.round === 4) return stopMic()
    // 换题时销毁上一轮识别器，迟到的结果不能给下一句计分。
    dropEngine()
    schedule()
  }

  function startTrial(withPrefix) {
    noisy.value = withPrefix
    startMic(true)
  }

  function startMic(testing = false) {
    if (disposed || document.hidden || microphone.value || blocked) return
    if (window.isSecureContext === false) return message('secure')
    message()
    stopSpeech()
    lastAction = undefined
    lastRetry = -Infinity
    microphone.value = true
    trial.value = testing === true ? { round: 0, hits: 0, wrong: 0, misses: 0, ambient: 0 } : null
    intro = !trial.value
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
    if (notice.value === voice('tapRead')) message('')
    function finish(failed, reason = 'noVoice') {
      clearTimeout(speechTimeout)
      utterance = null
      speaking.value = false
      if (failed) {
        reading.value = false
        message(reason)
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
        part.onerror = (event) => {
          if (part === utterance) finish(true, event?.error === 'not-allowed' ? 'tapRead' : 'noVoice')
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
      } catch (error) {
        finish(true, error?.name === 'NotAllowedError' ? 'tapRead' : 'noVoice')
      }
    }
    if (typeof window.SpeechSynthesisUtterance !== 'function' || typeof window.speechSynthesis?.speak !== 'function') {
      return finish(true, 'readUnavailable')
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
  return {
    trial,
    startTrial,
    noisy,
    reading,
    microphone,
    listening,
    speaking,
    notice,
    preparation,
    dishDue,
    startMic,
    stopMic,
    say,
    stopSpeech,
    message,
    block,
    background,
  }
}
