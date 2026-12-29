// 日程「记一笔」的纯逻辑:预设事件清单规范化/增删改、日期区间、趋势柱高、按日分组。
// 预设清单属于个人偏好,沿用 userPref(本机缓存 + 登录后与账号对齐,不占新表);
// 记录本身走 /schedule/record,个人私有,只归登录人本人。
import { readPref, writePref } from './userPref'
import { ulid } from './tools/generatorTool'

export const ITEMS_LOCAL_KEY = 'ihomy:schedule:quick-items:v1'
export const ITEMS_SERVER_KEY = 'schedule.quick.items.v1'
export const MAX_ITEMS = 20
export const FAVORITE_COUNT = 4
export const MAX_NAME_LENGTH = 20

/** 默认预设(稳定 key:换设备/首次加载一致,之后改名不影响历史快照) */
export const DEFAULT_ITEMS = [
  { key: 'default-poop', name: '拉屎' },
  { key: 'default-period', name: '姨妈' },
  { key: 'default-water', name: '喝水' },
  { key: 'default-shower', name: '洗澡' },
]

export const defaultItems = () => DEFAULT_ITEMS.map((it) => ({ ...it }))

export const normalizeName = (raw) =>
  String(raw ?? '')
    .replace(/\s+/g, ' ')
    .trim()

function sanitize(raw) {
  const out = []
  const seenKeys = new Set()
  const seenNames = new Set()
  for (const it of Array.isArray(raw) ? raw : []) {
    if (!it || typeof it !== 'object') continue
    const key = String(it.key ?? '').trim()
    const name = normalizeName(it.name)
    if (!key || !name || key.length > 64 || name.length > MAX_NAME_LENGTH) continue
    if (seenKeys.has(key) || seenNames.has(name)) continue
    seenKeys.add(key)
    seenNames.add(name)
    out.push({ key, name })
    if (out.length >= MAX_ITEMS) break
  }
  return out
}

/**
 * 解析本机存的那份清单:
 * null/空串/坏 JSON/非数组 → 默认四项;合法数组(含空数组,用户主动删光)按规范化结果保留。
 */
export function parseItems(raw) {
  if (raw == null || raw === '') return defaultItems()
  let data = raw
  if (typeof raw === 'string') {
    try {
      data = JSON.parse(raw)
    } catch (e) {
      return defaultItems()
    }
  }
  if (!Array.isArray(data)) return defaultItems()
  return sanitize(data)
}

export const loadItems = (storage) => parseItems(readPref(ITEMS_LOCAL_KEY, storage))

export function saveItems(items, storage) {
  writePref(ITEMS_LOCAL_KEY, ITEMS_SERVER_KEY, JSON.stringify(items), storage)
}

/** 新增预设:校验空名/超长/重名/满额;成功返回新数组与新项 */
export function addItem(items, rawName) {
  const list = sanitize(items)
  const name = normalizeName(rawName)
  if (!name) return { ok: false, code: 'empty' }
  if (name.length > MAX_NAME_LENGTH) return { ok: false, code: 'tooLong' }
  if (list.some((it) => it.name === name)) return { ok: false, code: 'duplicate' }
  if (list.length >= MAX_ITEMS) return { ok: false, code: 'full' }
  const item = { key: ulid().toLowerCase(), name }
  return { ok: true, item, items: [...list, item] }
}

/** 重命名预设:只改清单,不改历史记录里已存的名称快照 */
export function renameItem(items, key, rawName) {
  const list = sanitize(items)
  const name = normalizeName(rawName)
  if (!name) return { ok: false, code: 'empty' }
  if (name.length > MAX_NAME_LENGTH) return { ok: false, code: 'tooLong' }
  const index = list.findIndex((it) => it.key === key)
  if (index < 0) return { ok: false, code: 'missing' }
  if (list.some((it) => it.key !== key && it.name === name)) return { ok: false, code: 'duplicate' }
  const next = list.map((it, i) => (i === index ? { ...it, name } : it))
  return { ok: true, items: next }
}

/** 删除预设:只影响以后,不动已有记录 */
export function removeItem(items, key) {
  return sanitize(items).filter((it) => it.key !== key)
}

/** 前四项即常用项。只调整已有数组的顺序，跨端同步时仍保留原来的 key 和偏好格式。 */
export function moveItem(items, key, target) {
  const list = sanitize(items)
  const index = list.findIndex((it) => it.key === key)
  if (index < 0 || !Number.isInteger(target) || target < 0 || target >= list.length) return list
  const [item] = list.splice(index, 1)
  list.splice(target, 0, item)
  return list
}

/** 本地日期串 YYYY-MM-DD(不走 toISOString,避免 UTC 偏一天) */
export const ymd = (d) => {
  const date = d instanceof Date ? d : new Date(d)
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}

/** 本地日期选点。用年月日构造，避免 YYYY-MM-DD 被解析成 UTC 后日期偏移。 */
export function localDay(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value) || value < '1000-01-01') return null
  const [year, month, day] = value.split('-').map(Number)
  const date = new Date(year, month - 1, day)
  return ymd(date) === value ? date : null
}

/** 输入控件采用分钟精度，提交时间为日程服务要求的本地时间。 */
export function recordTime(date, time, now = new Date()) {
  if (!localDay(date) || !/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) return null
  if (`${date} ${time}` > `${ymd(now)} ${now.toTimeString().slice(0, 5)}`) return null
  return `${date} ${time}:00`
}

/** 仅恢复本次选日的临时输入。外层负责按路由、个人和家庭隔离，不从本地存储读取草稿。 */
export function openRecordState(props, today, items) {
  const day = localDay(props.initialDate) ? props.initialDate : today
  const draft = props.initialDraft?.day === day ? props.initialDraft : null
  const manual = day !== today || !!draft?.manual
  const selectedIndex = manual ? items.findIndex((it) => it.key === draft?.chosenKey) : -1
  const tab = (draft?.tab ?? props.initialTab) === 'report' ? 'report' : 'record'
  const focusedId = draft ? draft.focusedId : tab === 'report' ? props.initialRecordId : null
  return {
    day,
    manual,
    chosenKey: selectedIndex >= 0 ? items[selectedIndex].key : '',
    manualTime: manual ? draft?.manualTime || '' : '',
    expanded: !!draft?.expanded || selectedIndex >= FAVORITE_COUNT,
    tab,
    range: draft?.range || (tab === 'report' && focusedId == null && props.initialDate ? 'day' : '7'),
    focusedId,
    focusedDay: draft ? draft.focusedDay : focusedId != null ? day : '',
    selectedItemKey: draft?.selectedItemKey ?? props.initialItemKey ?? '',
  }
}

/** 报表的结束日跟随所选日期，默认今天。 */
export function rangeOf(kind, now = new Date()) {
  const end = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  let start
  if (kind === 'day') {
    start = end
  } else if (kind === 'month') {
    start = new Date(end.getFullYear(), end.getMonth(), 1)
  } else {
    const days = kind === '30' ? 30 : 7
    start = new Date(end.getFullYear(), end.getMonth(), end.getDate() - (days - 1))
  }
  return { from: ymd(start), to: ymd(end) }
}

/** 记录时间串 "yyyy-MM-dd HH:mm:ss" → {date, time} */
export function splitRecordedAt(value) {
  const text = String(value || '')
  return { date: text.slice(0, 10), time: text.slice(11, 16) }
}

export const timeOf = (value) => splitRecordedAt(value).time

/** 今日各预设已记次数 {itemKey: count} */
export function countByItem(records = []) {
  const map = Object.create(null)
  for (const r of records || []) {
    if (!r?.itemKey) continue
    map[r.itemKey] = (map[r.itemKey] || 0) + 1
  }
  return map
}

/** 各项上次记录时间不依赖列表顺序，适用于补记插入和改时。 */
export function lastByItem(records = []) {
  const map = Object.create(null)
  for (const r of records) {
    if (r?.itemKey && r.recordedAt > (map[r.itemKey] || '')) map[r.itemKey] = r.recordedAt
  }
  return map
}

/** 区间报表已包含全部明细。切换事件沿用同一份快照，避免重复请求和筛选竞态。 */
export function filterReport(report, key) {
  if (!report || !key) return report
  const records = report.records.filter((row) => row.itemKey === key)
  const counts = new Map()
  for (const row of records) {
    const { date } = splitRecordedAt(row.recordedAt)
    counts.set(date, (counts.get(date) || 0) + 1)
  }
  return {
    ...report,
    records,
    days: report.days.map(({ date }) => ({ date, count: counts.get(date) || 0 })),
    total: records.length,
    activeDays: counts.size,
    lastRecordedAt: lastByItem(records)[key] || null,
  }
}

/** 报表每日趋势柱:按最大值归一;0 值给 0(平基线),非 0 至少 2px 免得看不见 */
export function trendBars(days = []) {
  const list = Array.isArray(days) ? days : []
  const peak = list.reduce((m, d) => Math.max(m, Number(d?.count) || 0), 0)
  return list.map((d) => {
    const date = String(d?.date || '')
    const count = Number(d?.count) || 0
    const parts = date.split('-')
    const label = parts.length === 3 ? `${Number(parts[1])}/${Number(parts[2])}` : date
    const height = peak <= 0 || count <= 0 ? '0' : `max(2px, ${Math.round((count / peak) * 1000) / 10}%)`
    return { key: date, date, label, count, height }
  })
}

/** 明细按日分组(日期降序,组内按记录时间降序) */
export function groupByDay(records = []) {
  const groups = []
  const map = new Map()
  for (const r of records || []) {
    const date = splitRecordedAt(r?.recordedAt).date
    if (!date) continue
    if (!map.has(date)) {
      const group = { date, items: [] }
      map.set(date, group)
      groups.push(group)
    }
    map.get(date).items.push(r)
  }
  groups.sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : 0))
  groups.forEach((g) => {
    g.items.sort((x, y) => {
      const xt = String(x.recordedAt || '')
      const yt = String(y.recordedAt || '')
      if (xt !== yt) return xt < yt ? 1 : -1
      return (y.id || 0) - (x.id || 0)
    })
  })
  return groups
}
