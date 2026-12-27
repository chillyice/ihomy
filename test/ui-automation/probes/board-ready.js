// 三种宿主对同一份虚构家庭数据执行，不采集文本、不改变局面。
() => {
  const box = (el) => {
    if (!el) return false
    const r = el.getBoundingClientRect()
    const style = getComputedStyle(el)
    return r.width > 0 && r.height > 0 && r.left >= -1 && r.top >= -1 &&
      r.right <= innerWidth + 1 && r.bottom <= innerHeight + 1 &&
      style.visibility === 'visible' && Number(style.opacity) > 0
  }
  const reachable = (el) => {
    if (!box(el) || el.disabled) return false
    const r = el.getBoundingClientRect()
    return el.contains(document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2))
  }
  const readable = (el) => box(el) && !!el.innerText.trim()
  const query = (selector) => document.querySelector(selector)
  const list = (selector) => Array.from(document.querySelectorAll(selector))

  if (location.pathname === '/games/2048') {
    const board = query('.bf-board')
    const slots = list('.bf-playfield .bf-slot')
    const tiles = list('.bf-playfield .bf-tile')
    const size = Math.sqrt(slots.length)
    const scores = list('.bf-chip-score b, .bf-chip-best b, .bf-shell .gs-stats b').filter(readable)
    const undo = list('.bf-meta-actions button, .bf-shell .gs-controls button').find(box)
    return reachable(board) && board.offsetWidth >= 120 && [4, 5, 6, 7, 8].includes(size) &&
      board.classList.contains('bf-size-' + size) && slots.every(box) &&
      tiles.length >= 2 && tiles.length <= slots.length &&
      tiles.every((tile) => readable(tile) && Number(tile.innerText) >= 2) &&
      scores.length === 2 && scores.every((el) => Number.isInteger(Number(el.innerText))) &&
      readable(undo) && reachable(query('.bf-shell .gs-new-game'))
  }

  if (location.pathname === '/games/huarong') {
    const board = query('.hr-rim')
    const pieces = list('.hr-grid button.hr-piece')
    const faces = list('.hr-grid .hr-face')
    const portraits = list('.hr-grid .hr-face img')
    const stats = list('.hr-stats dd')
    const actions = list('.hr-actions button')
    return box(board) && board.offsetWidth >= 120 && readable(query('.hr-gate')) &&
      pieces.length === 10 && pieces.every(box) && pieces.some((piece) => piece.matches('.free') && reachable(piece)) &&
      faces.length === 10 && faces.every((face) => box(face) && Number(getComputedStyle(face).opacity) === 1) &&
      portraits.length === 6 && portraits.every((img) => img.complete && img.naturalWidth > 0 && box(img)) &&
      readable(query('.hr-chapter h2')) && reachable(query('.hr-choose')) && readable(query('.hr-objective')) &&
      stats.length === 4 && stats.every(readable) && actions.length === 4 && actions.every(readable) &&
      actions.slice(2).every(reachable)
  }
  return false
}
