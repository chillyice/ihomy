import { describe, it, expect } from 'vitest'
import { newHearth, heatStep, inZone, pressHearth, hearthReady, tendHearth } from './hearth'
function step(s, pressed, n = 1) {
  pressHearth(s, pressed)
  for (let i = 0; i < n; i++) heatStep(s, 0.05)
}
describe('灶火与酒坛', () => {
  it('冷锅、火力不足和烧焦都不能跳过步骤', () => {
    const s = newHearth('COOKING', 1, 1)
    expect(tendHearth(s)).toBe(false)
    step(s, true, 24)
    expect(inZone(s)).toBe(true)
    expect(tendHearth(s)).toBe(false)
    step(s, false, 90)
    expect(s.progress).toBe(0)
    step(s, true, 72)
    expect(s.phase).toBe('burn')
    expect(tendHearth(s)).toBe(false)
  })
  it('酒液需要分两次注入，过量后必须重新来过', () => {
    const s = newHearth('BREWING', 1, 1)
    step(s, true, 30)
    step(s, false, 40)
    expect(s.value).toBeCloseTo(31.5)
    expect(tendHearth(s)).toBe(true)
    expect(tendHearth(s)).toBe(false)
    step(s, true, 60)
    expect(s.phase).toBe('spill')
    expect(tendHearth(s)).toBe(false)
  })
  for (const skill of ['BREWING', 'COOKING']) {
    it(skill + ' 各阶的目标可以靠真实按下与松手完成，成局后不能再触发', () => {
      for (let tier = 1; tier <= 9; tier++) {
        for (let round = 1; round <= 7; round++) {
          const s = newHearth(skill, tier, round)
          for (let index = 0; index < 3; index++) {
            const [low, high] = s.zones[index]
            for (let i = 0; i < 200 && !hearthReady(s); i++) {
              const rise = s.value < (low + high) / 2
              step(s, s.brew && index === 2 ? !rise : rise)
            }
            expect(tendHearth(s)).toBe(true)
          }
          expect(s.phase).toBe('done')
          expect(tendHearth(s)).toBe(false)
        }
      }
    })
  }
})
