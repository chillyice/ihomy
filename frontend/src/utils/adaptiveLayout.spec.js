import { readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'
import { chatKeyboardFrame, compactDashboard, dashboardOrder, isWorkspace, lightScene } from './adaptiveLayout'
import { a11yClick } from './a11y'
import { moveListFocus, nextItemIndex } from './listNavigation'

describe('按内容与可用宽度适配', () => {
  it.each([
    [628, 1024, true],
    [768, 1024, true],
    [909, 800, true],
    [910, 620, false],
    [1250, 619, true],
    [1250, 900, false],
  ])('%d × %d 窗口保留首页内容', (w, h, compact) => {
    expect(compactDashboard(w, h)).toBe(compact)
  })
  it('紧凑布局排序不改动自由画布的数据', () => {
    const widgets = Object.freeze([
      { x: 0, y: 0.6, id: 1 },
      { x: 0.4, y: 0, id: 2 },
      { x: 0, y: 0, id: 3 },
    ])
    expect(dashboardOrder(widgets).map((w) => w.id)).toEqual([3, 2, 1])
    expect(widgets.map((w) => w.id)).toEqual([1, 2, 3])
  })
  it('阅读、工作与暖居首页按内容分配宽度与光影', () => {
    for (const path of ['/album', '/album/38', '/plan', '/book', '/storage/files', '/ops']) {
      expect(isWorkspace(path)).toBe(true)
      expect(lightScene(path)).toBe('work')
    }
    for (const path of ['/blog/hello', '/diary/book/1', '/library/edit/7']) {
      expect(isWorkspace(path)).toBe(false)
      expect(lightScene(path)).toBe('reading')
    }
    expect(isWorkspace('/album/shared/123')).toBe(false)
    expect(lightScene('/home')).toBe('ambient')
  })
})

describe('列表和照片墙键盘操作', () => {
  it('上下移动按实际列数，不完整末行仍可达，首尾不循环', () => {
    expect(nextItemIndex('ArrowDown', 2, 8, 3)).toBe(5)
    expect(nextItemIndex('ArrowDown', 5, 8, 3)).toBe(7)
    expect(nextItemIndex('ArrowDown', 7, 8, 3)).toBe(7)
    expect(nextItemIndex('ArrowUp', 6, 8, 3)).toBe(3)
    expect(nextItemIndex('ArrowLeft', 0, 8)).toBe(0)
    expect(nextItemIndex('ArrowRight', 0, 8)).toBe(1)
    expect(nextItemIndex('Home', 7, 8)).toBe(0)
    expect(nextItemIndex('End', 1, 8)).toBe(7)
    expect(nextItemIndex('Escape', 1, 8)).toBe(-1)
    expect(nextItemIndex('End', 0, 0)).toBe(-1)
  })
  it('输入法与嵌套菜单不会移动父列表焦点', () => {
    const read = vi.fn()
    const base = { key: 'ArrowDown', currentTarget: { querySelectorAll: read }, target: { matches: () => false } }
    moveListFocus(base, '.row')
    for (const modifier of ['altKey', 'shiftKey', 'isComposing', 'metaKey', 'ctrlKey', 'defaultPrevented']) {
      moveListFocus({ ...base, target: { matches: () => true }, [modifier]: true }, '.row')
    }
    expect(read).not.toHaveBeenCalled()
  })
  it('整行回车仅激活一次，嵌套按钮与输入不重复触发父卡', () => {
    const el = { hasAttribute: () => false, setAttribute: vi.fn(), click: vi.fn(), addEventListener: vi.fn(), removeEventListener: vi.fn() }
    a11yClick.mounted(el)
    const handler = el.addEventListener.mock.calls[0][1]
    const preventDefault = vi.fn()
    handler({ target: {}, key: 'Enter', preventDefault })
    handler({ target: el, key: ' ', isComposing: true, preventDefault })
    handler({ target: el, key: 'Enter', ctrlKey: true, preventDefault })
    expect(el.click).not.toHaveBeenCalled()
    handler({ target: el, key: 'Enter', preventDefault })
    expect(el.click).toHaveBeenCalledTimes(1)
    expect(preventDefault).toHaveBeenCalledTimes(1)
    a11yClick.unmounted(el)
    expect(el.removeEventListener).toHaveBeenCalledWith('keydown', handler)
  })
})

// ElTooltip 默认会拦截 Enter 和 Space。说明气泡不应抢走内部按钮的激活操作。
describe('操作按钮的键盘优先级', () => {
  it.each([
    'components/warm/WarmLayout.vue',
    'components/AppSidebar.vue',
    'components/chat/ChatComposer.vue',
    'views/album/Album.vue',
    'views/schedule/ScheduleRow.vue',
    'views/storage/FileRowActions.vue',
    'views/storage/FilePreviewPane.vue',
  ])('%s 内的悬停提示保留原生按键', (file) => {
    const source = readFileSync(new URL('../' + file, import.meta.url), 'utf8')
    for (const [, props, body] of source.matchAll(/<el-tooltip\b([^>]*)>([\s\S]*?)<\/el-tooltip>/g)) {
      if (/<(?:el-)?button\b|\bv-a11y-click\b/.test(body)) {
        expect(props, file).toMatch(/:trigger-keys="\[\]"/)
      }
    }
  })
})

describe('聊天键盘可用区域', () => {
  const page = { active: true, touch: true, restingHeight: 844, layoutHeight: 844, viewport: { height: 493, offsetTop: 117, scale: 1 } }
  it('使用可见视口偏移与高度，键盘收起后恢复', () => {
    expect(chatKeyboardFrame(page)).toEqual({ '--keyboard-top': '117px', '--keyboard-height': '493px' })
    expect(chatKeyboardFrame({ ...page, viewport: { height: 844 } })).toBeNull()
  })
  it('Android 窗口随键盘缩小也能适配，电脑改高度不触发', () => {
    const resized = { ...page, layoutHeight: 505, viewport: undefined }
    expect(chatKeyboardFrame(resized)).toEqual({ '--keyboard-top': '0px', '--keyboard-height': '505px' })
    expect(chatKeyboardFrame({ ...resized, touch: false })).toBeNull()
  })
  it('放大、退出输入和地址栏变化不触发', () => {
    expect(chatKeyboardFrame({ ...page, viewport: { height: 350, scale: 1.5 } })).toBeNull()
    expect(chatKeyboardFrame({ ...page, active: false })).toBeNull()
    expect(chatKeyboardFrame({ ...page, viewport: { height: 776 } })).toBeNull()
  })
})
