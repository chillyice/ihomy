import { afterEach, describe, expect, it, vi } from 'vitest'
import { usePhotoPosition } from './useAlbumBrowse'

const ctx = vi.hoisted(() => ({ generation: 1 }))
vi.mock('@/stores/app', () => ({ useAppStore: () => ctx }))
vi.mock('vue', () => ({
  onMounted: (cb) => cb(),
  onBeforeUnmount: (cb) => {
    ctx.unmount = cb
  },
  nextTick: () => Promise.resolve(),
  ref: (value) => ({ value }),
}))

// 用两列/三列/两列模拟真实照片墙，位置均相对于内部滚动容器。
function album(id = 9, shared = false) {
  let resize
  const metrics = { cols: 2, height: 350, start: 130 }
  const box = {
    scrollTop: 0,
    scrollHeight: 9500,
    clientHeight: 600,
    getBoundingClientRect: () => ({ top: 50 }),
    addEventListener: (_, fn) => {
      box.scroll = fn
    },
    removeEventListener: vi.fn(),
  }
  const grid = {
    childElementCount: 54,
    getBoundingClientRect: () => ({
      top: 50 + metrics.start - box.scrollTop,
      height: (metrics.height + 10) * (54 / metrics.cols) - 10,
    }),
    children: Array.from({ length: 54 }, (_, i) => ({
      dataset: { photo: String(i + 1000) },
      getBoundingClientRect: () => {
        const top = grid.getBoundingClientRect().top + Math.floor(i / metrics.cols) * (metrics.height + 10)
        return { top, bottom: top + metrics.height, height: metrics.height }
      },
    })),
  }
  const sheet = { clientWidth: 620, closest: () => box, querySelector: () => grid }
  vi.stubGlobal('document', { scrollingElement: {} })
  vi.stubGlobal('getComputedStyle', () => ({ display: 'grid', gridTemplateColumns: '200px '.repeat(metrics.cols), rowGap: '10px' }))
  vi.stubGlobal(
    'ResizeObserver',
    class {
      constructor(cb) {
        resize = cb
      }
      observe() {}
      disconnect() {}
    },
  )
  const { restorePosition: load, sheetWidth } = usePhotoPosition(
    { id: 5, familyId: 7 },
    { value: sheet },
    { value: id },
    { value: shared ? 'share' : '' },
  )
  async function rotate(late) {
    Object.assign(metrics, { cols: 3, height: 250, start: 165 })
    sheet.clientWidth = 740
    if (late) box.scroll()
    resize()
    await Promise.resolve()
  }
  function shiftHeader(delta) {
    metrics.start += delta
    resize()
  }
  return { box, load, rotate, sheetWidth, shiftHeader }
}

afterEach(() => {
  ctx.unmount()
  ctx.generation++
  vi.unstubAllGlobals()
})

describe('相册位置', () => {
  it.each(['正常滚动', '滚动事件晚于转屏', '先收到布局通知'])('%s 后继续跟随原照片', async (timing) => {
    const { box, load, rotate, sheetWidth } = album()
    await load()
    expect(sheetWidth.value).toBe(620)
    box.scrollTop = 1385 // 第七张在第四排，已滚过一半
    if (timing === '正常滚动') box.scroll()
    await rotate(timing === '滚动事件晚于转屏')
    expect(sheetWidth.value).toBe(740)
    expect(box.scrollTop).toBe(165 + 2 * 260 + 125)
    box.scroll()
    ctx.unmount()
    const narrow = album()
    await narrow.load()
    expect(narrow.box.scrollTop).toBe(1385)
  })
  it.each(['正常滚动', '滚动事件晚于转屏', '先收到布局通知'])('%s 在两排间的留白保留下一排照片', async (timing) => {
    const { box, load, rotate } = album()
    await load()
    box.scrollTop = 130 + 3 * 360 - 4 // 视口从第四排前的 4 像素处开始
    if (timing === '正常滚动') box.scroll()
    await rotate(timing === '滚动事件晚于转屏')
    expect(box.scrollTop).toBe(165 + 2 * 260)
    box.scroll()
    ctx.unmount()
    const narrow = album()
    await narrow.load()
    expect(narrow.box.scrollTop).toBe(130 + 3 * 360)
  })
  it('相册标题还在视口内时不跳到首张照片', async () => {
    const { box, load, rotate } = album()
    await load()
    box.scrollTop = 55
    box.scroll()
    await rotate(false)
    expect(box.scrollTop).toBe(55)
  })
  it('双栏加载后工具栏再折行，照片留在原处且不重复补偿', async () => {
    const { box, load, shiftHeader } = album()
    await load()
    box.scrollTop = 1385
    box.scroll()
    shiftHeader(38)
    expect(box.scrollTop).toBe(1423)
    box.scroll()
    shiftHeader(0)
    expect(box.scrollTop).toBe(1423)
    shiftHeader(-38)
    expect(box.scrollTop).toBe(1385)
  })
  it('同宽重排不干预标题浏览或尚未派发的手动滚动', async () => {
    const { box, load, shiftHeader } = album()
    await load()
    box.scrollTop = 55
    box.scroll()
    shiftHeader(38)
    expect(box.scrollTop).toBe(55)
    box.scrollTop = 1300
    shiftHeader(-38)
    expect(box.scrollTop).toBe(1300)
  })
  it('已选照片不带入其他相册、分享链接或另一家庭', async () => {
    const first = album()
    await first.load()
    first.box.scrollTop = 1385
    first.box.scroll()
    ctx.unmount()
    for (const [id, shared] of [
      [11, false],
      [9, true],
      [9, false],
    ]) {
      if (id === 9 && !shared) ctx.generation++
      const other = album(id, shared)
      await other.load()
      expect(other.box.scrollTop).toBe(0)
      ctx.unmount()
    }
  })
})
