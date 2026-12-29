import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { useCookingTimer } from './useCookingTimer'
import { useRecipeSpeech } from './useRecipeSpeech'

describe('recipe speech lifecycle', () => {
  let scope, speech, onCommand, engines, parts
  beforeEach(() => {
    vi.useFakeTimers()
    engines = []
    parts = []
    class Recognition {
      start() {
        engines.push(this)
      }
      abort() {
        this.aborted = true
        this.onend()
      }
      result(text, final = true) {
        this.onresult({ resultIndex: 0, results: [{ isFinal: final, 0: { transcript: text } }] })
      }
    }
    vi.stubGlobal('document', { hidden: false })
    vi.stubGlobal('window', {
      isSecureContext: true,
      webkitSpeechRecognition: Recognition,
      SpeechSynthesisUtterance: class {
        constructor(text) {
          this.text = text
        }
      },
      speechSynthesis: {
        speak(part) {
          parts.push(part)
        },
        cancel: vi.fn(() => parts.at(-1)?.onerror()),
      },
    })
    scope = effectScope()
    onCommand = vi.fn(({ action }) => {
      if (action === 'read') {
        speech.reading.value = true
        speech.say('第一步，备料')
      }
    })
    speech = scope.run(() =>
      useRecipeSpeech(
        () => 'zh-CN',
        (k) => k,
        onCommand,
      ),
    )
  })
  afterEach(() => {
    scope.stop()
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })
  function afterIntro() {
    speech.startMic()
    expect(engines[0].lang).toBe('zh-CN')
    engines[0].onstart()
    expect(engines[0].aborted).toBe(true)
    expect(parts[0].text).toBe('第一步，备料')
    vi.advanceTimersByTime(900)
    expect(engines).toHaveLength(1)
    parts[0].onend()
    vi.advanceTimersByTime(500)
    engines[1].onstart()
    expect(speech.listening.value).toBe(true)
    onCommand.mockClear()
    return engines[1]
  }

  it('filters kitchen conversation, weak results and repeated actions without blocking mic off', () => {
    afterIntro()
    speech.noisy.value = true
    function hear(transcript, confidence) {
      engines.at(-1).onresult({ resultIndex: 0, results: [{ isFinal: true, 0: { transcript, confidence } }] })
      vi.advanceTimersByTime(750)
      if (speech.microphone.value) engines.at(-1).onstart()
    }
    for (const text of ['下一步', '小厨不要下一步', '问小厨下一步', '小厨', '小厨计时1,5分钟']) hear(text)
    expect(speech.notice.value).toBe('')
    speech.reading.value = false
    hear('小厨下一步', 0.4)
    expect(speech.notice.value).toBe('retryCommand')
    expect(onCommand).not.toHaveBeenCalled()
    hear('小 厨，下一步', 0)
    hear('小厨下1步')
    expect(onCommand).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(300)
    hear('小厨下一步', 0.9)
    hear('小厨计时一分半')
    hear('关闭语音', 0.1)
    expect(onCommand.mock.calls.map(([cmd]) => cmd)).toEqual([
      { action: 'next' },
      { action: 'next' },
      { action: 'start', value: 90 },
      { action: 'micOff' },
    ])
  })

  it('checks noisy alternatives without guessing the action and limits spoken retries', () => {
    afterIntro()
    speech.noisy.value = true
    function hear(...words) {
      const result = words.map((transcript) => ({ transcript }))
      result.isFinal = true
      engines.at(-1).onresult({ resultIndex: 0, results: [result] })
      if (!speech.speaking.value) {
        vi.advanceTimersByTime(750)
        engines.at(-1).onstart()
      }
    }
    for (const text of ['下一步', '小厨不要下一步', '小厨下一步再放盐', '小初上一步']) hear(text, '小厨下一步')
    expect(onCommand).not.toHaveBeenCalled()
    expect(parts).toHaveLength(1)
    hear('小厨计时三分钟', '小厨计时十分钟')
    expect(parts.at(-1).text).toBe('retryCommand')
    expect(speech.listening.value).toBe(false)
    parts.at(-1).onend()
    vi.advanceTimersByTime(750)
    engines.at(-1).onstart()
    hear('小厨下一步', '小厨上一步')
    expect(parts).toHaveLength(2)
    expect(onCommand).not.toHaveBeenCalled()
    hear('小初下一步', '小厨下1步')
    hear('小厨计时三分钟', '小厨计时3分钟')
    hear('关闭语音', '小厨下一步')
    expect(onCommand.mock.calls.map(([cmd]) => cmd)).toEqual([{ action: 'next' }, { action: 'start', value: 180 }, { action: 'micOff' }])
  })

  it('uses kitchen hints only where supported and retries without hints', () => {
    window.webkitSpeechRecognition.prototype.phrases = []
    window.SpeechRecognitionPhrase = class {
      constructor(text) {
        this.text = text
      }
    }
    speech.noisy.value = true
    speech.startMic()
    expect(engines[0].maxAlternatives).toBe(3)
    expect(engines[0].phrases[0].text).toBe('小厨下一步')
    engines[0].onerror({ error: 'phrases-not-supported' })
    vi.advanceTimersByTime(350)
    expect(engines[1].phrases).toEqual([])
    engines[1].onstart()
    expect(onCommand).toHaveBeenCalledWith({ action: 'read' })
  })

  it('scores background triggers, misses and wrong durations without issuing real commands', () => {
    speech.startTrial(true)
    const ready = (delay = 750) => {
      vi.advanceTimersByTime(delay)
      engines.at(-1).onstart()
    }
    ready(0)
    engines.at(-1).result('小厨下一步')
    ready()
    const old = engines.at(-1)
    ready(6000)
    old.result('小厨下一步')
    expect(speech.trial.value.round).toBe(1)
    engines.at(-1).result('小厨下一步')
    ready()
    ready(8750)
    engines.at(-1).result('小厨计时十分钟')
    expect(speech.trial.value).toEqual({ round: 4, hits: 1, wrong: 1, misses: 1, ambient: 1 })
    expect(speech.microphone.value).toBe(false)
    expect(parts).toHaveLength(0)
    expect(onCommand).not.toHaveBeenCalled()
  })

  it('checks all three phrases and closes the microphone on completion or interruption', () => {
    speech.startTrial(false)
    engines[0].onstart()
    vi.advanceTimersByTime(6000)
    for (const word of ['下一步', '读用料', '计时三分钟']) {
      vi.advanceTimersByTime(450)
      engines.at(-1).onstart()
      engines.at(-1).result(word)
    }
    expect(speech.trial.value.hits).toBe(3)
    expect(speech.microphone.value).toBe(false)
    speech.startTrial(true)
    const old = engines.at(-1)
    old.onstart()
    speech.background()
    old.result('小厨下一步')
    vi.advanceTimersByTime(20000)
    expect(engines.at(-1)).toBe(old)
    expect(speech.trial.value).toBeNull()
    expect(onCommand).not.toHaveBeenCalled()
  })

  it('rejects a conflicting negative alternative', () => {
    const engine = afterIntro()
    speech.noisy.value = true
    engine.onresult({ resultIndex: 0, results: [{ isFinal: true, 0: { transcript: '小厨下一步' }, 1: { transcript: '小厨不要下一步' } }] })
    expect(onCommand).not.toHaveBeenCalled()
  })

  it('rejects conflicting ingredient or scope candidates and accepts a follow-up question', () => {
    afterIntro()
    speech.reading.value = false
    speech.noisy.value = true
    for (const pair of [
      ['小厨盐放多少', '小厨糖放多少'],
      ['小厨盐放多少', '小厨盐一共放多少'],
      ['小厨下一步怎么做', '小厨下一步'],
      ['小厨那什么时候放', '小厨那第几步放'],
    ]) {
      engines.at(-1).onresult({ resultIndex: 0, results: [{ isFinal: true, 0: { transcript: pair[0] }, 1: { transcript: pair[1] } }] })
      vi.advanceTimersByTime(750)
      engines.at(-1).onstart()
    }
    expect(onCommand).toHaveBeenCalledTimes(1)
    expect(onCommand).toHaveBeenCalledWith({ action: 'ask', kind: 'when', value: '' })
  })

  it('defers preparation while hearing speech or playing media and respects mute and background', () => {
    const active = afterIntro()
    active.onspeechstart()
    expect(speech.preparation('15秒', '鸡蛋')).toBe(false)
    speech.block(true)
    expect(speech.preparation('15秒', '鸡蛋')).toBe(false)
    speech.block(false)
    document.hidden = true
    expect(speech.preparation('15秒', '鸡蛋')).toBe(false)
    document.hidden = false
    speech.reading.value = false
    expect(speech.preparation('15秒', '鸡蛋')).toBe(true)
    expect(speech.notice.value).toBe('prepareSoon')
    expect(parts).toHaveLength(1)
    speech.message()
    speech.reading.value = true
    expect(speech.preparation('15秒', '鸡蛋')).toBe(true)
    expect(parts.at(-1).text).toBe('prepareSoon')
    expect(speech.preparation('14秒', '鸡蛋')).toBe(false)
  })

  it('prepares once per eligible timer, even after pause and resume, never on a stale deadline', () => {
    const notify = vi.fn(() => true)
    const timer = scope.run(() => useCookingTimer(notify))
    for (const [duration, lead] of [
      [30, 15],
      [59, 15],
      [60, 30],
      [120, 30],
    ]) {
      notify.mockClear()
      timer.toggle(2, duration)
      vi.advanceTimersByTime((duration - lead) * 1000 - 250)
      expect(notify).not.toHaveBeenCalled()
      vi.advanceTimersByTime(250)
      expect(notify).toHaveBeenCalledWith(2, lead)
      timer.toggle(3, 0)
      vi.advanceTimersByTime(4000)
      timer.toggle(3, 0)
      vi.advanceTimersByTime(3000)
      expect(notify).toHaveBeenCalledTimes(1)
      timer.reset()
    }
    notify.mockClear()
    timer.toggle(1, 29)
    vi.advanceTimersByTime(30000)
    expect(timer.finished.value).toBe(true)
    timer.reset()
    timer.toggle(1, 60)
    vi.setSystemTime(Date.now() + 55000)
    vi.advanceTimersByTime(6000)
    expect(timer.finished.value).toBe(true)
    expect(notify).not.toHaveBeenCalled()
  })

  it('retries a missed preparation window only while there is still time', () => {
    const notify = vi.fn(() => false)
    const timer = scope.run(() => useCookingTimer(notify))
    timer.toggle(0, 30)
    vi.advanceTimersByTime(15000)
    expect(notify).toHaveBeenCalledWith(0, 15)
    notify.mockReturnValue(true)
    vi.advanceTimersByTime(3000)
    expect(notify).toHaveBeenCalledTimes(2)
    timer.reset()
    vi.advanceTimersByTime(30000)
    expect(notify).toHaveBeenCalledTimes(2)
  })

  it('never extends the idle timeout for unaddressed kitchen chatter', () => {
    let current = afterIntro()
    speech.noisy.value = true
    for (let i = 0; i < 18 && speech.microphone.value; i++) {
      current.result('取消计时')
      vi.advanceTimersByTime(800)
      current = engines.at(-1)
      current.onstart()
      vi.advanceTimersByTime(9200)
    }
    expect(onCommand).not.toHaveBeenCalled()
    expect(speech.microphone.value).toBe(false)
    expect(speech.notice.value).toBe('idle')
  })

  it('can read without mic access and cancels stale chunks on manual navigation', () => {
    const end = vi.fn()
    speech.say('用料很长。'.repeat(60), end)
    const old = parts[0]
    expect(old.text.length).toBeLessThan(60)
    old.onend()
    expect(parts).toHaveLength(2)
    speech.say('新步骤')
    parts[1].onend()
    expect(parts).toHaveLength(3)
    expect(end).not.toHaveBeenCalled()
    parts[2].onend()
    expect(speech.speaking.value).toBe(false)
    expect(engines).toHaveLength(0)
    expect(speech.notice.value).toBe('')
  })
  it('ignores partial results, duplicate events and playback echo, resumes after playback stops', () => {
    const sr = afterIntro()
    sr.result('下一步', false)
    expect(onCommand).not.toHaveBeenCalled()
    sr.result('下一步')
    sr.result('下一步')
    sr.onerror({ error: 'not-allowed' })
    expect(onCommand).toHaveBeenCalledExactlyOnceWith({ action: 'next' })
    vi.advanceTimersByTime(600)
    const media = engines.at(-1)
    media.onstart()
    speech.block(true)
    media.result('取消计时')
    vi.advanceTimersByTime(900)
    expect(engines).toHaveLength(3)
    expect(speech.listening.value).toBe(false)
    expect(onCommand).toHaveBeenCalledTimes(1)
    speech.block(false)
    vi.advanceTimersByTime(500)
    expect(engines).toHaveLength(4)
    engines[3].result('不要下一步')
    expect(onCommand).toHaveBeenCalledTimes(1)
    expect(speech.notice.value).toBe('unclear')
  })
  it('does not request access on mount, and never loops on permission or network failures', () => {
    expect(engines).toHaveLength(0)
    for (const [error, message] of [
      ['not-allowed', 'denied'],
      ['network', 'network'],
      ['audio-capture', 'failed'],
    ]) {
      speech.startMic()
      const current = engines.at(-1)
      current.onerror({ error })
      current.onend()
      expect(speech.notice.value).toBe(message)
      vi.advanceTimersByTime(5000)
      expect(engines.at(-1)).toBe(current)
      expect(speech.microphone.value).toBe(false)
      expect(speech.reading.value).toBe(false)
    }
    window.isSecureContext = false
    speech.startMic()
    expect(speech.notice.value).toBe('secure')
    window.isSecureContext = true
    delete window.webkitSpeechRecognition
    speech.startMic()
    expect(speech.notice.value).toBe('unavailable')
    expect(engines).toHaveLength(3)
    expect(onCommand).not.toHaveBeenCalled()
  })
  it('lets a tap retry blocked narration without enabling the microphone', () => {
    speech.reading.value = true
    speech.say('第一步')
    parts[0].onerror({ error: 'not-allowed' })
    expect(speech.notice.value).toBe('tapRead')
    expect(speech.reading.value).toBe(false)
    speech.reading.value = true
    speech.say('第一步')
    expect(speech.notice.value).toBe('')
    parts[1].onend()
    expect(speech.reading.value).toBe(true)
    expect(speech.microphone.value).toBe(false)
    expect(engines).toHaveLength(0)
  })
  it('separates a missing speech API, a blocked call and an unavailable voice', () => {
    window.speechSynthesis.speak = () => {
      throw Object.assign(new Error(), { name: 'NotAllowedError' })
    }
    speech.say('第一步')
    expect(speech.notice.value).toBe('tapRead')
    window.speechSynthesis.speak = (part) => part.onerror({ error: 'voice-unavailable' })
    speech.say('第一步')
    expect(speech.notice.value).toBe('noVoice')
    delete window.speechSynthesis
    speech.say('第一步')
    expect(speech.notice.value).toBe('readUnavailable')
    expect(speech.speaking.value).toBe(false)
    expect(speech.microphone.value).toBe(false)
  })
  it('falls back to commands when narration is unsupported or has stalled', () => {
    const sr = afterIntro()
    speech.say('试读')
    expect(sr.aborted).toBe(true)
    vi.advanceTimersByTime(15000)
    expect(speech.speaking.value).toBe(false)
    expect(speech.reading.value).toBe(false)
    expect(speech.notice.value).toBe('noVoice')
    delete window.SpeechSynthesisUtterance
    speech.say('试读')
    vi.advanceTimersByTime(500)
    engines.at(-1).onstart()
    expect(speech.listening.value).toBe(true)
  })
  it('restarts on silence with an idle limit, never after going into the background or disposal', () => {
    let current = afterIntro()
    for (let i = 0; i < 17; i++) {
      vi.advanceTimersByTime(10000)
      current.onerror({ error: 'no-speech' })
      vi.advanceTimersByTime(600)
      if (speech.microphone.value) {
        current = engines.at(-1)
        current.onstart()
      }
    }
    expect(speech.microphone.value).toBe(false)
    expect(speech.notice.value).toBe('idle')
    speech.startMic()
    const pending = engines.at(-1)
    speech.background()
    pending.onstart()
    pending.result('下一步')
    expect(onCommand).not.toHaveBeenCalled()
    speech.startMic()
    engines.at(-1).onstart()
    scope.stop()
    parts.at(-1).onend()
    vi.advanceTimersByTime(200000)
    expect(speech.microphone.value).toBe(false)
    expect(speech.speaking.value).toBe(false)
    expect(vi.getTimerCount()).toBe(0)
  })
})
