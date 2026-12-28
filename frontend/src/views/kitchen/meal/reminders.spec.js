import { describe, it, expect, vi } from 'vitest'
import { planFor, occurrences, syncNotifications } from './reminders'
const host = vi.hoisted(() => vi.fn())
vi.mock('@/native/hostSession', () => ({ isHostedPage: true, hostSession: host }))
vi.mock('@/api/request', () => ({ default: {} }))
vi.mock('../dishTasks', () => ({ requestDishAlerts: vi.fn() }))
const meal = () => ({
  day: '2026-12-29',
  slot: 'LUNCH',
  status: 'COOKING',
  primaryDevice: 'android-A',
  revision: 14,
  dishes: [{ id: 7, recipe: { name: '清蒸鱼', steps: 'private' } }],
  alarms: [
    { id: 'fish', dishId: 7, end: 100000, label: '出锅', interval: 30, repeats: 2 },
    { id: 'paused', dishId: 7, end: 0, left: 5 },
  ],
})
describe('整餐提醒交接', () => {
  it('冻结提醒仅发送必要字段，暂停和完成不再排程', () => {
    const m = meal()
    const plan = planFor(m)
    expect(plan.alarms).toHaveLength(1)
    expect(JSON.stringify(plan)).not.toContain('private')
    expect(occurrences(plan).map((a) => a.end)).toEqual([100000, 130000, 160000])
    expect(planFor({ ...m, status: 'DONE' }).alarms).toEqual([])
  })
  it('原生回执必须明确，交出主设备保留截止时间和版本', async () => {
    const m = meal()
    m.primaryDevice = 'ios-B'
    host.mockResolvedValueOnce({ scheduled: true }).mockResolvedValueOnce({ scheduled: false })
    expect(await syncNotifications(m, 'android-A', '9:7', 'test')).toBe('nativeAlerts')
    const plan = JSON.parse(host.mock.calls[0][3])
    expect(plan).toMatchObject({ revision: 14, primaryDevice: 'ios-B', alarms: [{ end: 100000 }] })
    expect(await syncNotifications(m, 'ios-B', '9:7', 'test')).toBe('alertError')
  })
})
