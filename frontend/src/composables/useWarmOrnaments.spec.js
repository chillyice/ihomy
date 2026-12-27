import { describe, expect, it, vi } from 'vitest'
import { createApp, ref, shallowRef } from 'vue'
import { warmOrnaments, useWarmOrnaments } from './useWarmOrnaments'
import { WARM_HOLIDAY_KEY } from './useWarmHoliday'

vi.mock('@/api', () => ({ publicApi: {}, scheduleApi: {} }))

const rows = Array.from({ length: 18 }, (_, id) => ({ id }))

describe('暖居节日小物', () => {
  it('同一次浏览的图案稳定，换种子后重新搭配，每轮十二种不重复', () => {
    const draw = (seed) => [...warmOrnaments(rows, 'home', false, seed).values()]
    const order = draw(25)
    expect(draw(25)).toEqual(order)
    expect(draw(26)).not.toEqual(order)
    expect(new Set(order.slice(0, 12)).size).toBe(12)
    expect(order[12]).toBe(order[0])
  })

  it('侧栏与相邻的正文卡片优先用不同图案', () => {
    const sidebar = warmOrnaments(rows.slice(0, 4), 'sidebar', true, 12)
    const cards = warmOrnaments(rows.slice(0, 9), 'diary', false, 12)
    for (const name of sidebar.values()) expect([...cards.values()]).not.toContain(name)
  })

  it('长列表首项有图案，每三项留一项空白，追加内容不改变已有纸角', () => {
    const list = warmOrnaments(rows, 'feed', true, 10)
    expect(list.has(rows[0])).toBe(true)
    for (let i = 0; i < rows.length; i += 3) {
      expect(rows.slice(i, i + 3).filter((row) => list.has(row))).toHaveLength(2)
    }
    const first = warmOrnaments(rows.slice(0, 8), 'feed', true, 10)
    for (const row of rows.slice(0, 8)) expect(first.get(row)).toBe(list.get(row))
  })

  it('跟随外壳跨日启停，离开节日立即清掉分配', () => {
    const holiday = ref(null)
    const app = createApp({})
    app.provide(WARM_HOLIDAY_KEY, holiday)
    const ornaments = app.runWithContext(() => useWarmOrnaments(shallowRef(rows), 'album', true))
    expect(ornaments.value).toBeNull()
    holiday.value = 'christmas'
    expect(ornaments.value.size).toBe(12)
    holiday.value = 'birthday'
    const order = [...ornaments.value.values()]
    expect([...new Set(order)].sort()).toEqual(['fourth', 'main', 'second', 'third'])
    expect(order[0]).not.toBe('main')
    expect(order.slice(0, 4)).toEqual(order.slice(4, 8))
    holiday.value = null
    expect(ornaments.value).toBeNull()
  })
})
