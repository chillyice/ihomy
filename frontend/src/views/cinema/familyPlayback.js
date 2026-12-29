// Family uploads have no Jellyfin watch state. Keep a single bounded preference containing
// only positions and scoped numeric ids. Media library items use their own playback profile.
const pref = 'cinema.resume.v1'
export function mergePositions(rows) {
  const values = new Map()
  for (const row of rows) {
    if (
      !/^\d{1,19}\.\d{1,19}$/.test(row?.key) ||
      !Number.isSafeInteger(row.at) ||
      !Number.isFinite(row.seconds) ||
      row.seconds < 0 ||
      row.seconds > 604800
    )
      continue
    if (!values.has(row.key) || values.get(row.key).at < row.at) values.set(row.key, { key: row.key, seconds: row.seconds, at: row.at })
  }
  return [...values.values()].sort((a, b) => b.at - a.at).slice(0, 40)
}
function decode(value) {
  try {
    const rows = JSON.parse(value)
    return Array.isArray(rows) ? rows : []
  } catch {
    return []
  }
}
export function familyPlayback({ api, current, family, id }) {
  const key = family + '.' + id
  let last = 0,
    pending = Promise.resolve(),
    rows = [],
    started = false
  async function load() {
    if (!current()) return
    try {
      const data = await api.all()
      if (current()) rows = mergePositions(decode(data[pref]))
    } catch {
      /* Playback does not require preferences. */
    }
  }
  function restore(el) {
    if (!current()) return
    const saved = rows.find((row) => row.key === key)?.seconds ?? 0
    if (saved > 0 && saved < el.duration - 1) {
      try {
        el.currentTime = saved
      } catch {
        /* The stream may not allow seeking. */
      }
    }
    started = true
    last = saved
  }
  function track(el, flush = false) {
    if (!el || !started || !current() || !Number.isFinite(el.duration) || !Number.isFinite(el.currentTime) || el.duration <= 0) return
    const seconds = el.ended || el.duration - el.currentTime < 1 ? 0 : Math.floor(el.currentTime)
    if (seconds === last || (!flush && Math.abs(seconds - last) < 15)) return
    last = seconds
    const at = Math.max(Date.now(), (rows.find((row) => row.key === key)?.at ?? 0) + 1)
    rows = mergePositions([{ key, seconds, at }, ...rows])
    pending = pending
      .then(async () => {
        if (!current()) return
        const data = await api.all()
        if (!current()) return
        rows = mergePositions([...rows, ...decode(data[pref])])
        const value = JSON.stringify(rows)
        if (value !== data[pref]) await api.save(pref, value)
      })
      .catch(() => {})
    return pending
  }
  return { load, restore, track }
}
