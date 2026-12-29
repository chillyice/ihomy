import { addDays, isDateString, monthKey, shiftMonth } from './scheduleCalendar'
import { sourceOf } from './scheduleSource'

// 已授权的设备日程仍是安排。三个到期来源可在本机单独选择是否标点。
export const isDue = (item) => ['LOAN', 'FINANCE', 'ITEM_EXPIRY'].includes(sourceOf(item))

export const hasAgenda = (items = [], dueDots = false) =>
  items.some((item) => item.kind !== 'RECORD' && !item.done && (dueDots || !isDue(item)))

// 输入已经按时刻排序，保留各组内的顺序。个人记录只交给专用面板。
export function groupAgenda(items) {
  const groups = { anniversaries: [], schedule: [], due: [], done: [], records: [] }
  for (const item of items) {
    if (item.kind === 'RECORD') groups.records.push(item)
    else if (item.done) groups.done.push(item)
    else if (isDue(item)) groups.due.push(item)
    else if (item.kind === 'ANNIVERSARY') groups.anniversaries.push(item)
    else groups.schedule.push(item)
  }
  return groups
}

export function visibleDates(grid, selected, week) {
  if (!week) return grid
  const position = grid.findIndex((cell) => cell.date === selected)
  const index = position < 0 ? 0 : Math.floor(position / 7) * 7
  return grid.slice(index, index + 7)
}

export function stepDate(selected, delta, week) {
  if (week) return addDays(selected, delta * 7)
  const [y, m, d] = selected.split('-').map(Number)
  const next = shiftMonth(y, m, delta)
  const end = new Date(Date.UTC(next.year, next.month, 0)).getUTCDate()
  return monthKey(next.year, next.month) + '-' + String(Math.min(d, end)).padStart(2, '0')
}

export function upcomingDays(items) {
  const days = {}
  for (const it of items) {
    if (isDateString(it.date) && it.kind !== 'RECORD' && !it.done) (days[it.date] ??= []).push(it)
  }
  return days
}

const prefKey = 'ihomy:schedule:display:v1'
export function loadDisplayPrefs() {
  const prefs = { week: true, lunar: true, dueDots: false, counts: true }
  try {
    const saved = JSON.parse(localStorage.getItem(prefKey))
    for (const k of Object.keys(prefs)) if (typeof saved?.[k] === 'boolean') prefs[k] = saved[k]
  } catch {
    /* 无法读取时仍可使用默认视图 */
  }
  return prefs
}
export function saveDisplayPrefs(prefs) {
  try {
    localStorage.setItem(prefKey, JSON.stringify(prefs))
  } catch {
    /* 仅在本次访问生效 */
  }
}
