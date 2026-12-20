import { describe, expect, it } from 'vitest'
import { createI18n } from 'vue-i18n'
import zh from '@/i18n/zh-CN'
import en from '@/i18n/en'
import { nextProjectFinish, projectTiming, serviceTiming, siteSchedule, workDuration, workPercent, workTiming } from './workProgress'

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

  it('已开工场地使用原日程，新建或旧快照用目录日程，超过 32 位的工期可跨日恢复', () => {
    const day = 86400000
    const step = { planningDays: 26, buildingDays: 50 }
    const start = Date.UTC(2026, 11, 20)
    const site = { startedAt: start, constructionAt: start + 10 * day, finishAt: start + 31 * day }
    const schedule = siteSchedule(site, step)
    expect(schedule).toEqual({ planningDays: 10, buildingDays: 21 })
    expect(siteSchedule(null, step)).toBe(step)
    expect(siteSchedule({ finishAt: site.finishAt }, step)).toBe(step)
    expect(siteSchedule({ ...site, constructionAt: start }, step)).toEqual({ planningDays: 0, buildingDays: 31 })
    const timer = projectTiming(123, start + 15.5 * day, site.finishAt, (schedule.planningDays + schedule.buildingDays) * day)
    expect(workPercent(timer, 123)).toBe(50)
    expect(workPercent(timer, 123 + 15.5 * day)).toBe(100)
  })

  it('空闲时也按建造、研习、升品中最早完工的时刻对账', () => {
    const buildings = [{ finishAt: 0 }, { finishAt: 300 }]
    const player = {
      projects: [
        { kind: 'RESEARCH', finishAt: 200 },
        { kind: 'ASCEND', finishAt: 100 },
      ],
    }
    expect(nextProjectFinish({ buildings, player })).toBe(100)
    expect(nextProjectFinish({ buildings })).toBe(300)
    expect(nextProjectFinish({ player })).toBe(100)
    expect(nextProjectFinish(null)).toBe(Infinity)
  })

  it('服务工单按预计轮数走完后满格等对账，效率额外件数不增加读条次数', () => {
    const job = { qty: 6, done: 2, perMs: 180000, unitElapsedMs: 60000, remainingMs: 300000 }
    const timer = serviceTiming(0, job)
    expect(timer.cycles).toBe(2)
    expect(workPercent(timer, 0)).toBe(33)
    expect(workPercent(timer, 120000)).toBe(0)
    expect(workPercent(timer, 300000)).toBe(100)
    expect(serviceTiming(0, { ...job, remainingMs: undefined }).cycles).toBe(4)
    expect(workPercent(serviceTiming(0, { ...job, done: 6, remainingMs: 0 }), 0)).toBe(100)
  })

  it.each([
    ['zh-CN', '1 秒', '5 分 48 秒', '7 小时 15 分', '96 天 6 小时'],
    ['en', '1s', '5m 48s', '7h 15m', '96d 6h'],
  ])('长单与跨日工期以两级单位显示，最后不足一秒不提前结束 (%s)', (locale, second, minute, hour, day) => {
    const { t } = createI18n({ legacy: false, locale, messages: { 'zh-CN': zh, en } }).global
    expect(workDuration(1, t)).toBe(second)
    expect(workDuration(348000, t)).toBe(minute)
    expect(workDuration(435 * 60000, t)).toBe(hour)
    expect(workDuration((96 * 24 + 6) * 3600000, t)).toBe(day)
  })
})
