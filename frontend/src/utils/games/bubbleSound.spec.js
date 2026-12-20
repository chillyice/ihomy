import { afterEach, describe, expect, it, vi } from 'vitest'
import { createBubbleSound } from './bubbleSound'
import { gameMuted } from './gameSound'

function setup() {
  const voices = []
  const param = () => ({ setValueAtTime: vi.fn(), linearRampToValueAtTime: vi.fn(), exponentialRampToValueAtTime: vi.fn() })
  const ctx = {
    currentTime: 0,
    state: 'running',
    createGain: () => ({ gain: param(), connect: vi.fn(), disconnect: vi.fn() }),
    createOscillator() {
      const voice = { frequency: param(), connect: vi.fn(), disconnect: vi.fn(), start: vi.fn(), stop: vi.fn() }
      voices.push(voice)
      return voice
    },
    close: vi.fn(async () => {}),
  }
  vi.stubGlobal('window', {
    AudioContext: class {
      constructor() {
        return ctx
      }
    },
  })
  const sound = createBubbleSound()
  sound.enable()
  return { ctx, sound, voices }
}

const hit = (state) => ({
  state: { status: 'playing', combo: 1, saved: 0, ...state },
  popped: [{}, {}, {}],
  cracked: [],
  dropped: [],
})
const pitch = (v) => v.frequency.setValueAtTime.mock.calls[0][0]

afterEach(() => {
  gameMuted.value = false
  vi.unstubAllGlobals()
})

describe('潮汐岛音效', () => {
  it('连击升调，第三击进入涨潮，蓄满不重复提示', () => {
    const { sound, voices } = setup()
    sound.impact(hit())
    const first = pitch(voices[0])
    sound.impact({ ...hit({ combo: 3 }), tideBonus: 50 })
    expect(pitch(voices[3])).toBeGreaterThan(first)
    expect(voices.slice(-3).map(pitch)).toEqual([392, 523, 784])
    sound.impact({ ...hit({ combo: 6 }), tideBonus: 50 })
    expect(voices.slice(-3).map(pitch)).toEqual([392, 523, 784])
    const count = voices.length
    sound.impact(hit({ charge: 100 }), { charge: 75 })
    expect(voices.length - count).toBe(4)
    sound.impact(hit({ charge: 100 }), { charge: 100 })
    expect(voices.length - count).toBe(7)
  })

  it('大范围爆破、坠落、解救和过关在弹窗前收尾，亮星逐级上行', () => {
    const { sound, voices } = setup()
    const many = Array(80).fill({})
    sound.arm()
    sound.fire({ bomb: true })
    sound.impact({ ...hit({ combo: 3, saved: 2, status: 'won' }), bomb: true, cracked: many, popped: many, dropped: many }, { saved: 0 })
    expect(voices.length).toBeLessThanOrEqual(24)
    expect(voices.slice(-4).map(pitch)).toEqual([262, 330, 392, 523])
    expect(voices.every((v) => v.stop.mock.calls[0][0] < 1)).toBe(true)
    voices.forEach((v) => v.onended())
    const notes = [1, 2, 3].map((i) => {
      const start = voices.length
      sound.star(i)
      return pitch(voices[start])
    })
    expect(notes).toEqual([523, 659, 784])
  })

  it('挂起期间不积压，静音立即切断已排音符，卸载后不重启', () => {
    const { ctx, sound, voices } = setup()
    ctx.state = 'suspended'
    sound.fire()
    ctx.state = 'running'
    gameMuted.value = true
    sound.click()
    expect(voices).toHaveLength(0)
    gameMuted.value = false
    sound.arm()
    sound.swap()
    sound.fire({ bomb: true })
    sound.impact(hit({ status: 'won' }))
    sound.mute(true)
    expect(voices.every((v) => v.disconnect.mock.calls.length && v.stop.mock.calls.length === 2)).toBe(true)
    const count = voices.length
    sound.star(3)
    sound.mute(false)
    sound.close()
    sound.close()
    sound.click()
    expect(voices).toHaveLength(count)
    expect(ctx.close).toHaveBeenCalledOnce()
  })
})
