import { describe, expect, it, vi } from 'vitest'
import {
  DEFAULT_ITEMS,
  ITEMS_LOCAL_KEY,
  MAX_ITEMS,
  addItem,
  countByItem,
  filterReport,
  groupByDay,
  lastByItem,
  loadItems,
  localDay,
  moveItem,
  openRecordState,
  parseItems,
  rangeOf,
  recordTime,
  removeItem,
  renameItem,
  saveItems,
  splitRecordedAt,
  timeOf,
  trendBars,
  ymd,
} from './quickRecord'

const memoryStorage = (initial = {}) => {
  const data = { ...initial }
  return {
    getItem: (k) => (k in data ? data[k] : null),
    setItem: vi.fn((k, v) => {
      data[k] = v
    }),
    data,
  }
}

describe('quickRecord 预设清单', () => {
  it('未配置/坏数据回落默认四项', () => {
    expect(parseItems(null)).toEqual(DEFAULT_ITEMS)
    expect(parseItems('')).toEqual(DEFAULT_ITEMS)
    expect(parseItems('{oops')).toEqual(DEFAULT_ITEMS)
    expect(parseItems('{"a":1}')).toEqual(DEFAULT_ITEMS)
    expect(DEFAULT_ITEMS.map((it) => it.name)).toEqual(['拉屎', '姨妈', '喝水', '洗澡'])
  })

  it('规范化:去空白、重名/重 key/非法项剔除、上限 20,空数组保留', () => {
    expect(parseItems('[]')).toEqual([])
    const list = parseItems(
      JSON.stringify([
        { key: 'a', name: '  喝水  ' },
        { key: 'b', name: '喝水' },
        { key: 'c', name: '' },
        { key: 'd', name: '名'.repeat(21) },
        { key: 'a', name: '重复 key' },
        { key: 'e', name: '  洒  水  ' },
        { key: 'f', name: '散步' },
      ]),
    )
    expect(list).toEqual([
      { key: 'a', name: '喝水' },
      { key: 'e', name: '洒 水' },
      { key: 'f', name: '散步' },
    ])
    const many = Array.from({ length: 30 }, (_, i) => ({ key: 'k' + i, name: '项' + i }))
    expect(parseItems(JSON.stringify(many))).toHaveLength(MAX_ITEMS)
  })

  it('本机读写沿用 userPref 本地键', () => {
    vi.useFakeTimers()
    try {
      const storage = memoryStorage()
      expect(loadItems(storage)).toEqual(DEFAULT_ITEMS)
      const next = [{ key: 'a', name: '喝水' }]
      saveItems(next, storage)
      expect(storage.setItem).toHaveBeenCalledWith(ITEMS_LOCAL_KEY, JSON.stringify(next))
      expect(loadItems(storage)).toEqual(next)
    } finally {
      vi.clearAllTimers()
      vi.useRealTimers()
    }
  })

  it('新增校验空名/超长/重名/满额,成功生成 key 并追加', () => {
    const base = [{ key: 'a', name: '喝水' }]
    expect(addItem(base, '  ')).toEqual({ ok: false, code: 'empty' })
    expect(addItem(base, '名'.repeat(21))).toEqual({ ok: false, code: 'tooLong' })
    expect(addItem(base, ' 喝水 ')).toEqual({ ok: false, code: 'duplicate' })
    const full = Array.from({ length: MAX_ITEMS }, (_, i) => ({ key: 'k' + i, name: '项' + i }))
    expect(addItem(full, '新项')).toEqual({ ok: false, code: 'full' })

    const result = addItem(base, ' 姨妈 ')
    expect(result.ok).toBe(true)
    expect(result.item.name).toBe('姨妈')
    expect(result.item.key).toMatch(/^[0-9a-z]{26}$/)
    expect(result.items).toEqual([...base, result.item])
  })

  it('改名与删除只改清单本身', () => {
    const base = [
      { key: 'a', name: '喝水' },
      { key: 'b', name: '洗澡' },
    ]
    expect(renameItem(base, 'a', '')).toEqual({ ok: false, code: 'empty' })
    expect(renameItem(base, 'a', '洗澡')).toEqual({ ok: false, code: 'duplicate' })
    expect(renameItem(base, 'z', '新的')).toEqual({ ok: false, code: 'missing' })
    const renamed = renameItem(base, 'a', '多喝水')
    expect(renamed.ok).toBe(true)
    expect(renamed.items).toEqual([
      { key: 'a', name: '多喝水' },
      { key: 'b', name: '洗澡' },
    ])
    expect(removeItem(base, 'a')).toEqual([{ key: 'b', name: '洗澡' }])
  })

  it('置顶和排序只调整原有列表顺序，保留跨端的稳定标识与名称', () => {
    const base = [...DEFAULT_ITEMS, { key: 'walk', name: '散步' }]
    const pinned = moveItem(base, 'walk', 0)
    expect(pinned.slice(0, 4)).toEqual([base[4], ...base.slice(0, 3)])
    expect(parseItems(JSON.stringify(pinned))).toEqual(pinned)
    expect(moveItem(pinned, 'walk', 4)).toEqual(base)
    expect(moveItem(base, 'walk', 5)).toEqual(base)
    expect(moveItem(base, 'unknown', 0)).toEqual(base)
    expect(base.at(-1).key).toBe('walk')
  })
})

describe('quickRecord 日期与报表整形', () => {
  it('从当日次数打开只看该日，从单条明细打开保留一周趋势', () => {
    const today = '2026-03-09'
    const props = { initialDate: '2026-03-08', initialTab: 'report' }
    expect(openRecordState(props, today, DEFAULT_ITEMS).range).toBe('day')
    expect(openRecordState({ ...props, initialRecordId: 7 }, today, DEFAULT_ITEMS).range).toBe('7')
  })

  it('跨外壳仅恢复本次所选日的补记与报表状态，已移除的预设不回填', () => {
    const day = '2026-03-08'
    const today = '2026-03-09'
    const items = [...DEFAULT_ITEMS, { key: 'walk', name: '散步' }]
    const props = { initialDate: day, initialTab: 'report', initialRecordId: 7, initialItemKey: 'walk' }
    const first = openRecordState(props, today, items)
    expect(first).toMatchObject({ day, manual: true, focusedId: 7, focusedDay: day, selectedItemKey: 'walk' })
    const draft = { ...first, tab: 'record', chosenKey: 'walk', manualTime: '07:25', range: '30', focusedId: null, selectedItemKey: '' }
    const restored = openRecordState({ ...props, initialDraft: draft }, today, items)
    expect(restored).toEqual({ ...draft, expanded: true })
    expect(openRecordState({ ...props, initialDraft: draft }, today, DEFAULT_ITEMS).chosenKey).toBe('')
    expect(openRecordState({ initialDate: today, initialDraft: draft }, today, items)).toMatchObject({
      chosenKey: '',
      manualTime: '',
      manual: false,
      expanded: false,
      tab: 'record',
      range: '7',
    })
    expect(openRecordState({ initialDate: today, initialDraft: { ...draft, day: today } }, today, items)).toMatchObject({
      chosenKey: 'walk',
      manualTime: '07:25',
      manual: true,
    })
  })

  it('跨年打开历史记录时，报表日期随所选日并能按整天筛选', () => {
    const day = localDay('2026-01-02')
    expect(rangeOf('7', day)).toEqual({ from: '2025-12-27', to: '2026-01-02' })
    expect(rangeOf('day', day)).toEqual({ from: '2026-01-02', to: '2026-01-02' })
    expect(rangeOf('month', day)).toEqual({ from: '2026-01-01', to: '2026-01-02' })
    expect(localDay('2026-02-29')).toBeNull()
    expect(ymd(localDay('2024-02-29'))).toBe('2024-02-29')
  })

  it('补记和改时使用本地年月日，拒绝无效值和未来时间，保留午夜', () => {
    const now = new Date(2026, 0, 2, 0, 1, 45)
    expect(recordTime('2026-01-02', '00:01', now)).toBe('2026-01-02 00:01:00')
    expect(recordTime('2026-01-01', '00:00', now)).toBe('2026-01-01 00:00:00')
    expect(recordTime('2026-01-02', '00:02', now)).toBeNull()
    expect(recordTime('2026-01-03', '00:00', now)).toBeNull()
    expect(recordTime('2026-01-01', '24:00', now)).toBeNull()
    expect(recordTime('2026-01-01', '', now)).toBeNull()
    expect(recordTime('0999-12-30', '12:00', now)).toBeNull()
  })

  it('同一份报表按事件筛选，柱图、计数、上次时间、按日明细均来自同一组记录', () => {
    const base = {
      days: [
        { date: '2026-02-01', count: 1 },
        { date: '2026-02-02', count: 2 },
      ],
      records: [
        { id: 1, itemKey: 'walk', recordedAt: '2026-02-01 14:32:00' },
        { id: 2, itemKey: 'water', recordedAt: '2026-02-02 02:32:00' },
        { id: 3, itemKey: 'water', recordedAt: '2026-02-02 05:45:00' },
      ],
    }
    expect(lastByItem(base.records)).toEqual({ walk: '2026-02-01 14:32:00', water: '2026-02-02 05:45:00' })
    expect(filterReport(base, '')).toBe(base)
    const report = filterReport(base, 'water')
    expect(report).toMatchObject({ total: 2, activeDays: 1, lastRecordedAt: '2026-02-02 05:45:00' })
    expect(report.days.map((d) => d.count)).toEqual([0, 2])
    expect(groupByDay(report.records)[0].items.map((r) => r.id)).toEqual([3, 2])
    expect(filterReport(base, 'missing')).toMatchObject({ total: 0, activeDays: 0, lastRecordedAt: null, records: [] })
    expect(base.days[0].count).toBe(1)
  })
  it('日期串按本地时间,不因 UTC 偏一天', () => {
    expect(ymd(new Date(2026, 0, 15, 23, 59))).toBe('2026-01-15')
    expect(ymd(new Date(2026, 0, 1, 0, 1))).toBe('2026-01-01')
  })

  it('报表范围:近 7 天 / 近 30 天 / 本月', () => {
    const now = new Date(2026, 0, 15, 10, 30)
    expect(rangeOf('7', now)).toEqual({ from: '2026-01-09', to: '2026-01-15' })
    expect(rangeOf('30', now)).toEqual({ from: '2025-12-17', to: '2026-01-15' })
    expect(rangeOf('month', now)).toEqual({ from: '2026-01-01', to: '2026-01-15' })
    expect(rangeOf('7', new Date(2026, 2, 1))).toEqual({ from: '2026-02-23', to: '2026-03-01' })
  })

  it('记录时间拆分与今日计数', () => {
    expect(splitRecordedAt('2026-10-30 14:32:05')).toEqual({ date: '2026-10-30', time: '14:32' })
    expect(timeOf('2026-10-30 08:05:00')).toBe('08:05')
    expect(countByItem([{ itemKey: 'water' }, { itemKey: 'water' }, { itemKey: 'walk' }, { itemKey: '' }])).toEqual({ water: 2, walk: 1 })
  })

  it('趋势柱按最大值归一,0 值给 0,非 0 至少 2px', () => {
    const bars = trendBars([
      { date: '2026-10-28', count: 0 },
      { date: '2026-10-29', count: 1 },
      { date: '2026-10-30', count: 4 },
    ])
    expect(bars.map((b) => b.label)).toEqual(['10/28', '10/29', '10/30'])
    expect(bars.map((b) => b.height)).toEqual(['0', 'max(2px, 25%)', 'max(2px, 100%)'])
    expect(trendBars([{ date: '2026-10-28', count: 0 }]).map((b) => b.height)).toEqual(['0'])
    expect(trendBars([])).toEqual([])
  })

  it('明细按日分组:日期降序、组内时间降序、缺日期跳过', () => {
    const groups = groupByDay([
      { id: 1, itemName: '喝水', recordedAt: '2026-10-29 09:00:00' },
      { id: 2, itemName: '喝水', recordedAt: '2026-10-30 08:00:00' },
      { id: 3, itemName: '散步', recordedAt: '2026-10-30 15:00:00' },
      { id: 4, itemName: '坏数据', recordedAt: '' },
    ])
    expect(groups.map((g) => g.date)).toEqual(['2026-10-30', '2026-10-29'])
    expect(groups[0].items.map((r) => r.id)).toEqual([3, 2])
    expect(groups[1].items.map((r) => r.id)).toEqual([1])
  })
})
