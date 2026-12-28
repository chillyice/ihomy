const preference = 'kitchen.follow.v1'
const integer = (n, low, high) => Number.isSafeInteger(n) && n >= low && n <= high

// 与 Android / iOS 一致，对详情接口的三个原始字段按 UTF-8 做 FNV-1a 变更检查。
export function cookingRevision({ ingredients, equipment, steps }) {
  let hash = 2166136261
  for (const byte of new TextEncoder().encode([ingredients, equipment, steps].join('\0'))) {
    hash = Math.imul(hash ^ byte, 16777619) >>> 0
  }
  return String(hash)
}

function decode(raw) {
  try {
    const rows = JSON.parse(raw || '[]')
    if (Array.isArray(rows)) return rows
  } catch {
    /* 忽略损坏的本地记录 */
  }
  return []
}

export function mergeCooking(rows, now = Date.now()) {
  const valid = rows
    .filter((row) => {
      const s = row?.state
      return (
        s &&
        integer(row.at, now - 604800000, now + 300000) &&
        /^\d{1,20}\.\d{1,20}$/.test(row.key) &&
        typeof row.rev === 'string' &&
        /^\d{1,10}$/.test(row.rev) &&
        Number(row.rev) <= 4294967295 &&
        integer(s.step, -1, 9999) &&
        integer(s.owner, -1, 9999) &&
        integer(s.left, 0, 86400) &&
        integer(s.end, 0, row.at + 86400000) &&
        [0, 15, 30].includes(s.lead) &&
        Array.isArray(s.checked) &&
        s.checked.length <= 200 &&
        s.checked.every((i) => integer(i, 0, 9999))
      )
    })
    .sort((a, b) => b.at - a.at || (a.key === b.key ? 0 : a.key < b.key ? -1 : 1))
  return valid.filter((row, i) => valid.findIndex((r) => r.key === row.key) === i).slice(0, 12)
}

export const clearedCooking = { step: -1, checked: [], owner: -1, end: 0, left: 0, lead: 0 }
let pending = Promise.resolve()

export function createCookingHistory({ uid, key, rev, current, api }) {
  const local = preference + ':' + (uid ?? 'guest')
  let fallback
  function rows() {
    try {
      return mergeCooking(decode(fallback ?? localStorage.getItem(local)))
    } catch {
      return mergeCooking(decode(fallback))
    }
  }
  function write(list) {
    fallback = JSON.stringify(list)
    try {
      localStorage.setItem(local, fallback)
      fallback = undefined
    } catch {
      /* 私密浏览下仍可在当前详情页继续 */
    }
  }
  function read(steps, items) {
    const s = rows().find((r) => r.key === key && r.rev === rev)?.state
    if (
      !s ||
      s.step < 0 ||
      s.step >= steps ||
      s.owner >= steps ||
      (s.owner < 0 && (s.end || s.left || s.lead)) ||
      new Set(s.checked).size !== s.checked.length ||
      s.checked.some((i) => i >= items)
    )
      return null
    return s
  }
  function sync() {
    if (uid == null) return Promise.resolve()
    pending = pending
      .then(async () => {
        if (!current()) return
        const prefs = await api.all()
        if (!current()) return
        const remote = decode(prefs[preference])
        const combined = mergeCooking([...remote, ...rows()])
        write(combined)
        const value = JSON.stringify(combined)
        if (value !== JSON.stringify(remote)) await api.save(preference, value)
      })
      .catch(() => {
        /* 断网时优先保留本机进度，下次打开详情重试 */
      })
    return pending
  }
  function save(state) {
    if (!current()) return
    const old = rows()
    const at = Math.max(Date.now(), (old.find((r) => r.key === key)?.at ?? 0) + 1)
    write(mergeCooking([{ key, rev, at, state }, ...old]))
    if (uid != null)
      setTimeout(() => {
        if (rows().find((r) => r.key === key)?.at === at) sync()
      }, 240)
  }
  return { read, save, sync }
}
