import { onMounted, onBeforeUnmount, shallowRef, toValue, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useDevice } from './useDevice'
import { DESK_FLOATS, deskLanes, deskSeatFits, placeDeskItems } from '@/utils/deskSpace'

const CENTER =
  '.gc-studio,.app-main > .page,.window-content :is(.mobile-tab-content,.mobile-sub-content) > .page,.elder-home,.login-card,.kada > .kwrap,.bp > .bpwrap'
const NAV = '.app-sidebar,.window-rail'
const BOARD = '.app-main > .home-page'
const CARD = '.home-page .dash-card'
const TABLET_PAGE = '.mobile-layout,.app-main'
const MODAL = '[aria-modal="true"],dialog[open],.el-overlay'
const CONTROL =
  'button,a[href],label,input,select,textarea,[role="button"],[role="tab"],[role="link"],[tabindex="0"],[contenteditable="true"]'
const BUSY = [
  '.photo-viewer',
  // 直接进入详情和分屏后保留的详情都要给每一行照片菜单留出完整的点击范围。
  '.mobile-sub-content .album-detail-view',
  '.el-image-viewer__wrapper',
  '.morning-overlay',
  '.call-overlay',
  '.reader-overlay',
  '.ss',
  '.game-shell',
  // 户型画布和寻物列表占满可用空间，桌沿入口会挡住边缘的选择和搜索按钮。
  '.fp-page',
  '.is-game-stage',
  '.gc-drag-ghost',
].join(',')
const EDITHOST = '.gc-home,.home-page,.gc-weatherbg'
const LANDMARKS = [CENTER, NAV, BOARD, CARD, TABLET_PAGE, MODAL, BUSY, EDITHOST, DESK_FLOATS, '.gc-side'].join(',')

function visibleRect(node) {
  const rect = node.getBoundingClientRect()
  return rect.width && rect.height && getComputedStyle(node).visibility !== 'hidden' ? rect : null
}

// Reuse a layout while its page, viewport and object selection are stable.
export function useDeskSpace(items, plan) {
  const route = useRoute()
  const placements = shallowRef([])
  const sceneRevision = shallowRef(0)
  const { isTablet, isMobile } = useDevice()
  const modalOpen = shallowRef(false)
  const sceneAvailable = shallowRef(false)
  let running = false,
    refresh = true,
    frame = 0
  let nodes, resize, attributes, tree
  let controls = []
  let layout
  let measuredPlan

  function clearScene() {
    sceneAvailable.value = false
    if (layout) layout.host = null
    if (placements.value.length) placements.value = []
  }
  function collect() {
    const all = [...document.querySelectorAll(LANDMARKS)]
    const matching = (selector) => all.filter((node) => node.matches(selector))
    nodes = {
      tracked: new Set(all),
      centers: matching(CENTER),
      nav: matching(NAV),
      board: matching(BOARD),
      cards: matching(CARD),
      tabletPages: matching(TABLET_PAGE),
      rails: matching(NAV + ',.gc-side'),
      modals: matching(MODAL),
      busy: matching(BUSY),
      editHosts: matching(EDITHOST),
      floats: matching(DESK_FLOATS),
    }
    controls = [...document.querySelectorAll(CONTROL)].filter((node) => !node.closest('[data-desk-layer],.light-test-console,' + MODAL))
    resize.disconnect()
    attributes.disconnect()
    // 日照系统也会改 html 的内联变量，只有类名切换才可能改变整个页面的布局。
    attributes.observe(document.documentElement, { attributes: true, attributeFilter: ['class'] })
    for (const node of all) {
      resize.observe(node)
      attributes.observe(node, { attributes: true, attributeFilter: ['class', 'style', 'hidden', 'open'] })
    }
    refresh = false
  }
  function measure() {
    frame = 0
    if (refresh) collect()
    modalOpen.value = nodes.modals.some(visibleRect)
    if (
      document.fullscreenElement ||
      document.documentElement.matches('.game-wide,.fp-edit-focus') ||
      nodes.editHosts.some((node) => node.matches('.gc-editing,.edit-mode,.revealed')) ||
      nodes.busy.some(visibleRect)
    ) {
      clearScene()
      return
    }
    const board = nodes.board.find(visibleRect)
    // 单独显示看板时没有中心栏。保持 host 为节点或空值，避免切到寻物页时对 false 读取元素属性。
    let host = nodes.centers.find(visibleRect)
    if (!host && !board && (isTablet.value || isMobile.value)) host = nodes.tabletPages.find(visibleRect)
    const center = host && visibleRect(host)
    if (!center && !board) {
      clearScene()
      return
    }
    sceneAvailable.value = true
    const navRight = Math.max(0, ...nodes.nav.map((node) => visibleRect(node)?.right || 0))
    const width = document.documentElement.clientWidth
    const height = window.innerHeight
    const objects = toValue(items)
    const slots = toValue(plan)
    const keys = JSON.stringify(objects.map((item) => item.key))
    const withinMargin = !!host?.closest('.gc-wrap.desk-edges')
    const sameSeats =
      layout &&
      layout.withinMargin === withinMargin &&
      layout.plan === slots &&
      layout.keys === keys &&
      layout.width === width &&
      (layout.height === height || (isMobile.value && layout.seats.every((p) => p.y + p.size / 2 <= height)))
    // Keep the chosen viewport coordinates even when scrolling changes the controls beneath them.
    if (sameSeats && layout.path === route.fullPath && layout.host === (host || board) && layout.navRight === navRight) {
      if (layout.objects !== objects || layout.height !== height) {
        const byKey = new Map(objects.map((item) => [item.key, item]))
        placements.value = placements.value.map((p) => ({ ...p, height, item: byKey.get(p.item.key) }))
        layout.objects = objects
        layout.height = height
      }
      return
    }
    if (measuredPlan !== slots) {
      measuredPlan = slots
      sceneRevision.value++
    }
    const lanes = deskLanes(width, height, navRight, center, undefined, withinMargin)
    const cards = nodes.cards.map(visibleRect).filter(Boolean)
    const objectObstacles = nodes.floats.concat(nodes.rails).map(visibleRect).filter(Boolean)
    for (const node of controls) {
      const rect = node.getBoundingClientRect()
      // 大卡片由正文边界限制露出量，独立按钮和输入区保留完整点击面。
      const largeCard = rect.width > width / 2 || (rect.width >= 160 && rect.height >= 96)
      if (largeCard && !node.matches('input,textarea,select,[contenteditable="true"]')) continue
      if (rect.width && rect.height) objectObstacles.push(rect)
    }
    // 自由画板没有固定正文列，按候选高度附近的卡片实测剩余空间。
    const objectLanes = board && !center ? deskLanes(width, height, navRight, null, width) : lanes
    const seats = sameSeats ? layout.seats : placeDeskItems(objects, slots, objectLanes, objectObstacles, cards)
    const visible = sameSeats ? seats.filter((seat) => deskSeatFits(seat, objectLanes, objectObstacles, cards)) : seats
    layout = seats.length
      ? { path: route.fullPath, host: host || board, width, height, navRight, withinMargin, plan: slots, keys, objects, seats }
      : null
    const byKey = new Map(objects.map((item) => [item.key, item]))
    placements.value = visible.map((seat) => ({ ...seat, item: byKey.get(seat.item.key), width, height, navRight }))
  }
  function schedule() {
    if (running && !document.hidden && !frame) frame = requestAnimationFrame(measure)
  }
  function onTreeChange(records) {
    if (refresh) return schedule()
    const selectors = LANDMARKS + ',' + CONTROL
    const relevant = (node) =>
      node.nodeType === 1 &&
      !node.matches('[data-desk-layer]') &&
      (nodes.tracked.has(node) || node.matches(selectors) || node.querySelector(selectors))
    for (const mutation of records) {
      if (mutation.target.closest?.('[data-desk-layer],.sun-light-layer')) continue
      if ([...mutation.addedNodes, ...mutation.removedNodes].some(relevant)) {
        refresh = true
        schedule()
        return
      }
    }
  }
  function onVisibilityChange() {
    if (document.hidden) clearScene()
    else schedule()
  }
  function start() {
    running = true
    refresh = true
    resize = new ResizeObserver(schedule)
    attributes = new MutationObserver(schedule)
    tree = new MutationObserver(onTreeChange)
    tree.observe(document.body, { childList: true, subtree: true })
    window.addEventListener('resize', schedule)
    document.addEventListener('transitionend', onTransition)
    document.addEventListener('fullscreenchange', schedule)
    document.addEventListener('visibilitychange', onVisibilityChange)
    schedule()
  }
  function onTransition(event) {
    if (event.target.matches?.(LANDMARKS)) schedule()
  }
  function stop() {
    if (!running) return
    running = false
    resize.disconnect()
    controls = []
    attributes.disconnect()
    tree.disconnect()
    window.removeEventListener('resize', schedule)
    document.removeEventListener('transitionend', onTransition)
    document.removeEventListener('fullscreenchange', schedule)
    document.removeEventListener('visibilitychange', onVisibilityChange)
    cancelAnimationFrame(frame)
    frame = 0
    clearScene()
    layout = null
    nodes = null
  }
  watch([() => toValue(items), () => toValue(plan), () => route.fullPath], schedule, { flush: 'post' })
  onMounted(() => {
    watch(
      () => toValue(items).length > 0,
      (active) => (active ? start() : stop()),
      { immediate: true },
    )
  })
  onBeforeUnmount(stop)
  return { placements, modalOpen, sceneAvailable, sceneRevision }
}
