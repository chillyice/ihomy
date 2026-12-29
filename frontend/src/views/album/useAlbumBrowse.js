import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useAppStore } from '@/stores/app'
import { albumMemoryKey } from '@/utils/albumImages'

// 只在本次会话内记浏览位置，不写磁盘。退出、换家庭和切换分享上下文都会更新 generation。
let session
function browseSession(user) {
  const key = `${useAppStore().generation}:${albumMemoryKey(user)}`
  if (session?.key !== key) session = { key, filters: {}, listTop: 0, detail: null }
  return session
}

function scrollBox(root) {
  return root?.closest('.album-detail-pane, .gc-main') || document.scrollingElement
}

export function useAlbumBrowse(user, root, listPane) {
  const state = browseSession(user)
  const searchKeyword = ref(state.filters.keyword || '')
  const sourceFilter = ref(state.filters.source || '')
  const visibilityFilter = ref(state.filters.visibility || '')
  const listBox = () => listPane.value || scrollBox(root.value)
  onBeforeUnmount(() => {
    state.filters = { keyword: searchKeyword.value, source: sourceFilter.value, visibility: visibilityFilter.value }
    const box = listBox()
    if (box && box.clientHeight) state.listTop = box.scrollTop
  })
  const restoreList = () =>
    nextTick(() => {
      if (root.value && state.listTop) listBox().scrollTop = state.listTop
    })
  return { searchKeyword, sourceFilter, visibilityFilter, restoreList }
}

// WebKit 可能先重排，再派发最后一个 scroll。用旧网格的尺寸还原刚刚滚过的行。
// 只在这种时序下做估算，日常滚动直接按可见的真实卡片记录。
function photoBeforeResize(grid, scroll) {
  if (!grid || scroll < grid.start || grid.step <= 0) return null
  const distance = scroll - grid.start
  const row = Math.min(Math.floor(distance / grid.step), Math.ceil(grid.count / grid.columns) - 1)
  if (row < 0) return null
  const height = Math.max(1, grid.step - grid.gap)
  const offset = distance - row * grid.step
  // 如果窗口顶部正好在两排之间，下一排才是第一排可见的照片。
  if (offset >= height && (row + 1) * grid.columns < grid.count) return { index: (row + 1) * grid.columns, fraction: 0 }
  return { index: row * grid.columns, fraction: Math.min(0.9, offset / height) }
}

// 记录首张仍在视口内的照片。横竖屏列数变化时，直接恢复像素会落在另一排。
export function usePhotoPosition(user, sheet, albumId, shareToken) {
  const state = browseSession(user)
  const sheetWidth = ref(0)
  let box,
    observer,
    target,
    grid,
    lastScroll,
    restoring = false
  const top = () => (box === document.scrollingElement ? 0 : box.getBoundingClientRect().top)
  const wall = () => sheet.value?.querySelector('.album-body .photo-wall, .album-body .resource-list')
  const measure = () => {
    const el = wall()
    const count = el?.childElementCount
    if (!count) return null
    const style = getComputedStyle(el)
    const columns = style.display === 'grid' ? style.gridTemplateColumns.trim().split(/\s+/).length : 1
    const gap = parseFloat(style.rowGap) || 0
    const rect = el.getBoundingClientRect()
    return {
      el,
      album: String(albumId.value),
      count,
      columns,
      gap,
      start: rect.top - top() + box.scrollTop,
      step: (rect.height + gap) / Math.ceil(count / columns),
    }
  }
  const remember = () => {
    if (restoring || !box || !box.clientHeight || shareToken.value || !sheet.value) return
    const scroll = box.scrollTop
    // 恢复后的 scroll 不可用新一排的首张替换原来的照片。
    if (scroll === lastScroll) return
    const el = wall()
    const items = el?.children
    if (!items?.length) return
    const album = String(albumId.value)
    if (grid && grid.album !== album) return
    if (sheetWidth.value !== sheet.value.clientWidth) {
      if (lastScroll > scroll && scroll + box.clientHeight >= box.scrollHeight - 1) return
      if (el !== grid?.el || items.length !== grid.count || !scroll || box.scrollHeight <= box.clientHeight) return
      const previous = photoBeforeResize(grid, scroll)
      state.detail = { album, scroll, id: previous && items[previous.index]?.dataset.photo, fraction: previous?.fraction }
    } else {
      const y = top()
      let lo = 0,
        hi = items.length
      while (lo < hi) {
        const mid = Math.floor((lo + hi) / 2)
        if (items[mid].getBoundingClientRect().bottom <= y) lo = mid + 1
        else hi = mid
      }
      const row = items[lo]
      const rect = row?.getBoundingClientRect()
      // 只有首排上方的相册标题区按像素复位。行间留白也要跟随下一排照片。
      const fraction = rect && (lo > 0 || rect.top <= y) ? Math.max(0, y - rect.top) / Math.max(1, rect.height) : null
      state.detail = { album, scroll, id: row?.dataset.photo, fraction }
    }
    lastScroll = scroll
  }
  const restore = async () => {
    if (!sheet.value) return
    // 工具栏先按新栏宽折叠，再量照片位置。
    sheetWidth.value = sheet.value.clientWidth
    if (shareToken.value) return
    restoring = true
    await nextTick()
    const saved = state.detail
    if (box && sheet.value) {
      const el = wall()
      if (el && saved?.album === String(albumId.value)) {
        const row = saved.id && Array.from(el.children).find((item) => item.dataset.photo === saved.id)
        const rect = row?.getBoundingClientRect()
        box.scrollTop = rect && saved.fraction != null ? box.scrollTop + rect.top - top() + saved.fraction * rect.height : saved.scroll
      }
      lastScroll = box.scrollTop
      grid = measure()
    }
    restoring = false
  }
  onMounted(() => {
    sheetWidth.value = sheet.value.clientWidth
    if (!shareToken.value) {
      box = scrollBox(sheet.value)
      target = box === document.scrollingElement ? window : box
      target.addEventListener('scroll', remember, { passive: true })
    }
    if (typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(() => {
        if (!sheet.value) return
        if (sheetWidth.value === sheet.value.clientWidth) {
          if (!box || restoring) return
          const next = measure()
          // 返回双栏时，工具栏可能在首轮定位后才折到第二行。只补偿上方高度差，
          // 不抢走已经发生的手动滚动，也不将相册标题滚出视口。
          if (next && next.el === grid?.el && next.album === grid.album && box.scrollTop === lastScroll && lastScroll >= grid.start) {
            const shift = next.start - grid.start
            if (Math.abs(shift) > 0.5) {
              box.scrollTop = lastScroll + shift
              lastScroll = box.scrollTop
            }
          }
          grid = next
          return
        }
        remember()
        restore()
      })
      observer.observe(sheet.value)
    }
  })
  onBeforeUnmount(() => {
    remember()
    observer?.disconnect()
    target?.removeEventListener('scroll', remember)
    box = null
    grid = null
  })
  return { restorePosition: restore, sheetWidth }
}
