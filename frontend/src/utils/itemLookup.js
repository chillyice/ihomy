export const sameId = (a, b) => a != null && b != null && String(a) === String(b)
export const canSeePlan = (row) => hasFloor(row) && Number(row.can_map) !== 0
export function orderMatches(rows, query, houseId) {
  const q = query.toLocaleLowerCase().trim()
  const rank = (r) => {
    const name = String(r.name || '').toLocaleLowerCase()
    const alias = String(r.aliases || '').toLocaleLowerCase()
    if (name === q) return 0
    if (alias.split(/[,，/、|]/).some((s) => s.trim() === q)) return 1
    if (name.includes(q)) return 2
    if (alias.includes(q)) return 3
    const i = ['position', 'furniture_name', 'room_name', 'house_name'].findIndex((k) => r[k]?.toLocaleLowerCase().includes(q))
    return i < 0 ? 8 : i + 4
  }
  const seen = new Set()
  return rows
    .filter((r) => {
      const key = String(r.id)
      if (seen.has(key)) return false
      seen.add(key)
      return true
    })
    .map((r, index) => ({ r, index, rank: rank(r) }))
    .sort((a, b) => a.rank - b.rank || Number(sameId(b.r.house_id, houseId)) - Number(sameId(a.r.house_id, houseId)) || a.index - b.index)
    .map(({ r }) => r)
}
export function hasFloor(item) {
  return item.house_id != null && item.floor != null && String(item.floor).trim() !== '' && Number.isInteger(Number(item.floor))
}
export function placePath(item) {
  return [item.house_name, hasFloor(item) ? item.floor + 'F' : '', item.room_name, item.furniture_name].filter(Boolean).join(' › ')
}

export function compactPlace(item) {
  return [item.position, placePath(item)].filter(Boolean).join(' · ')
}

export function levelForPreview(row) {
  if (!canSeePlan(row)) return 'text'
  if (row.location_level) return row.location_level
  return row.furniture_id != null && Number(row.furniture_placed) === 1 ? 'furniture' : 'room'
}
