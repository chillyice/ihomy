export function hasFloor(item) {
  return item.house_id != null && item.floor != null && String(item.floor).trim() !== '' && Number.isInteger(Number(item.floor))
}
export function placePath(item) {
  return [item.house_name, hasFloor(item) ? item.floor + 'F' : '', item.room_name, item.furniture_name].filter(Boolean).join(' › ')
}
export function groupLocations(rows, fallback) {
  const groups = new Map()
  for (const row of rows) {
    const key = JSON.stringify([row.house_id, row.floor, row.room_id ?? row.room_name])
    if (!groups.has(key)) groups.set(key, { key, label: placePath({ ...row, furniture_name: null }) || fallback, count: 0, items: [] })
    const group = groups.get(key)
    group.items.push(row)
    group.count++
  }
  return [...groups.values()]
}
