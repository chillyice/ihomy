// 世界时间的纯逻辑:主要城市/地区清单与按 IANA 时区格式化当前时间。
// 时间换算交给 Intl(自动处理夏令时),不依赖网络与当前时区;页面只需传入毫秒时间戳。

export const WORLD_REGIONS = ['asia', 'europe', 'americas', 'oceania', 'africa']

// 城市 id 与 i18n tools.worldTime.cities.<id> 对应;zone 为 IANA 名称
export const WORLD_CITIES = [
  { id: 'beijing', zone: 'Asia/Shanghai', region: 'asia' },
  { id: 'hongkong', zone: 'Asia/Hong_Kong', region: 'asia' },
  { id: 'taipei', zone: 'Asia/Taipei', region: 'asia' },
  { id: 'tokyo', zone: 'Asia/Tokyo', region: 'asia' },
  { id: 'seoul', zone: 'Asia/Seoul', region: 'asia' },
  { id: 'singapore', zone: 'Asia/Singapore', region: 'asia' },
  { id: 'bangkok', zone: 'Asia/Bangkok', region: 'asia' },
  { id: 'newdelhi', zone: 'Asia/Kolkata', region: 'asia' },
  { id: 'dubai', zone: 'Asia/Dubai', region: 'asia' },

  { id: 'london', zone: 'Europe/London', region: 'europe' },
  { id: 'paris', zone: 'Europe/Paris', region: 'europe' },
  { id: 'berlin', zone: 'Europe/Berlin', region: 'europe' },
  { id: 'rome', zone: 'Europe/Rome', region: 'europe' },
  { id: 'madrid', zone: 'Europe/Madrid', region: 'europe' },
  { id: 'moscow', zone: 'Europe/Moscow', region: 'europe' },
  { id: 'istanbul', zone: 'Europe/Istanbul', region: 'europe' },
  { id: 'reykjavik', zone: 'Atlantic/Reykjavik', region: 'europe' },

  { id: 'newYork', zone: 'America/New_York', region: 'americas' },
  { id: 'chicago', zone: 'America/Chicago', region: 'americas' },
  { id: 'losAngeles', zone: 'America/Los_Angeles', region: 'americas' },
  { id: 'toronto', zone: 'America/Toronto', region: 'americas' },
  { id: 'vancouver', zone: 'America/Vancouver', region: 'americas' },
  { id: 'mexicoCity', zone: 'America/Mexico_City', region: 'americas' },
  { id: 'saoPaulo', zone: 'America/Sao_Paulo', region: 'americas' },
  { id: 'buenosAires', zone: 'America/Argentina/Buenos_Aires', region: 'americas' },

  { id: 'sydney', zone: 'Australia/Sydney', region: 'oceania' },
  { id: 'melbourne', zone: 'Australia/Melbourne', region: 'oceania' },
  { id: 'perth', zone: 'Australia/Perth', region: 'oceania' },
  { id: 'auckland', zone: 'Pacific/Auckland', region: 'oceania' },

  { id: 'cairo', zone: 'Africa/Cairo', region: 'africa' },
  { id: 'johannesburg', zone: 'Africa/Johannesburg', region: 'africa' },
  { id: 'nairobi', zone: 'Africa/Nairobi', region: 'africa' },
  { id: 'lagos', zone: 'Africa/Lagos', region: 'africa' },
]

const pad2 = (value) => String(value).padStart(2, '0')

const numberLocale = (locale) => (String(locale).startsWith('en') ? 'en-US' : 'zh-CN')

const formatCache = new Map()
const weekdayCache = new Map()

function zoneFormatter(timeZone, locale) {
  const key = `${locale}|${timeZone}`
  let formatter = formatCache.get(key)
  if (!formatter) {
    formatter = new Intl.DateTimeFormat(numberLocale(locale), {
      timeZone,
      hourCycle: 'h23',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
    })
    formatCache.set(key, formatter)
  }
  return formatter
}

function weekdayFormatter(timeZone, locale) {
  const key = `${locale}|${timeZone}`
  let formatter = weekdayCache.get(key)
  if (!formatter) {
    formatter = new Intl.DateTimeFormat(numberLocale(locale), { timeZone, weekday: 'long' })
    weekdayCache.set(key, formatter)
  }
  return formatter
}

function zoneParts(ms, timeZone, locale) {
  const parts = {}
  for (const part of zoneFormatter(timeZone, locale).formatToParts(new Date(ms))) {
    if (part.type !== 'literal') parts[part.type] = part.value
  }
  const year = Number(parts.year)
  const month = Number(parts.month)
  const day = Number(parts.day)
  const hour = Number(parts.hour) % 24
  const minute = Number(parts.minute)
  const second = Number(parts.second)
  return {
    year,
    month,
    day,
    hour,
    minute,
    second,
    date: `${String(year).padStart(4, '0')}-${pad2(month)}-${pad2(day)}`,
    time: `${pad2(hour)}:${pad2(minute)}:${pad2(second)}`,
  }
}

/** 把 UTC 偏移分钟数格式化成 UTC+08:00 / UTC-03:30;0 偏移显示 UTC。 */
export function formatOffset(minutes) {
  if (!Number.isFinite(minutes)) return ''
  if (minutes === 0) return 'UTC'
  const sign = minutes > 0 ? '+' : '-'
  const abs = Math.abs(minutes)
  return `UTC${sign}${pad2(Math.floor(abs / 60))}:${pad2(abs % 60)}`
}

/** 某时刻在指定时区的 UTC 偏移(分钟);夏令时由 Intl 自动处理。 */
export function offsetMinutes(ms, timeZone) {
  const parts = zoneParts(ms, timeZone, 'en')
  const asUtc = Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute, parts.second)
  const utcSeconds = Math.floor(ms / 1000) * 1000
  return Math.round((asUtc - utcSeconds) / 60_000)
}

function dayIndex(ms, timeZone) {
  const parts = zoneParts(ms, timeZone, 'en')
  return Math.round(Date.UTC(parts.year, parts.month - 1, parts.day) / 86_400_000)
}

/**
 * 格式化某时区的时间。
 * options.locale 决定星期与本地化写法;options.referenceZone 用于计算日差(缺省为本机时区)。
 * 返回 { zone, date, time, weekday, offsetMinutes, offset, dayDiff }。
 */
export function formatZoneTime(ms, timeZone, options = {}) {
  const { locale = 'zh-CN', referenceZone } = options
  const parts = zoneParts(ms, timeZone, locale)
  const minutes = offsetMinutes(ms, timeZone)
  const refZone = referenceZone || Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  const dayDiff = dayIndex(ms, timeZone) - dayIndex(ms, refZone)
  return {
    zone: timeZone,
    date: parts.date,
    time: parts.time,
    weekday: weekdayFormatter(timeZone, locale).format(new Date(ms)),
    offsetMinutes: minutes,
    offset: formatOffset(minutes),
    dayDiff,
  }
}

/** 当前运行环境的 IANA 时区;异常环境回落 UTC。 */
export function localTimeZone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    return 'UTC'
  }
}

/** 按区域分组城市,便于页面按洲渲染;顺序固定为 WORLD_REGIONS。 */
export function citiesByRegion(cities = WORLD_CITIES) {
  return WORLD_REGIONS.map((region) => ({ region, cities: cities.filter((city) => city.region === region) })).filter(
    (group) => group.cities.length > 0,
  )
}
