// 列表与等宽网格共用。只移动行本身的焦点，Enter / 空格仍由原有按钮或 v-a11y-click 处理。
export function nextItemIndex(key, index, length, columns = 1) {
  if (index < 0 || index >= length) return -1
  const offsets = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -columns, ArrowDown: columns }
  if (key === 'Home') return 0
  if (key === 'End') return length - 1
  if (!Object.hasOwn(offsets, key)) return -1
  const next = index + offsets[key]
  // 最后一排可能没有对应列，此时落在最后一张。
  if (key === 'ArrowDown' && next >= length && Math.floor(index / columns) < Math.floor((length - 1) / columns)) return length - 1
  return next < 0 || next >= length ? index : next
}

export function moveListFocus(event, selector, grid = false) {
  if (event.defaultPrevented || event.isComposing || event.shiftKey || event.ctrlKey || event.metaKey || event.altKey) return
  if (!/^(Arrow(Up|Down|Left|Right)|Home|End)$/.test(event.key) || !event.target.matches?.(selector)) return
  const rows = [...event.currentTarget.querySelectorAll(selector)]
  let columns = 1
  if (grid && rows.length) {
    const top = rows[0].getBoundingClientRect().top
    while (columns < rows.length && Math.abs(rows[columns].getBoundingClientRect().top - top) < 2) columns++
  }
  const next = nextItemIndex(event.key, rows.indexOf(event.target), rows.length, columns)
  if (next < 0) return
  event.preventDefault()
  event.stopPropagation()
  rows[next].focus({ preventScroll: true })
  rows[next].scrollIntoView({ block: 'nearest', inline: 'nearest' })
}
