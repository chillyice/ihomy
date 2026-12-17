import { describe, expect, it } from 'vitest'
import { projectTiming, workPercent, workTiming } from './workProgress'

describe('工作进度时间轴', () => {
  it('单件时长固定，循环按服务端给出的本件进度校准', () => {
    const timer = workTiming(2000, 4000, 1000)
    expect(workPercent(timer, 2000)).toBe(25)
    expect(workPercent(timer, 3000)).toBe(50)
    expect(workPercent(timer, 5000)).toBe(0)
    expect(workPercent(timer, 9100)).toBe(2)
    expect(timer.unit).toBe(4000)
  })

  it('有限工作逐件循环，最后一件满格等待对账，缺料时归零', () => {
    const timer = workTiming(1000, 2000, 500, 2)
    expect(workPercent(timer, 2500)).toBe(0)
    expect(workPercent(timer, 3500)).toBe(50)
    expect(workPercent(timer, 4500)).toBe(100)
    expect(workPercent(timer, 29000)).toBe(100)
    expect(workPercent(null, 500)).toBe(0)
    expect(workTiming(1000, 0)).toBeNull()
  })

  it('工期只看整段时间和服务端截止时刻，重新进入场地时恢复同一进度', () => {
    const day = 86400000
    const original = projectTiming(100, day, 3 * day, 2 * day)
    const resumed = projectTiming(4500, 2 * day, 3 * day, 2 * day)
    expect(workPercent(original, 100 + day)).toBe(50)
    expect(workPercent(resumed, 4500)).toBe(50)
    expect(workPercent(resumed, 4500 + day)).toBe(100)
    expect(projectTiming(1, day, 0, day)).toBeNull()
  })
})
