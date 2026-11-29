import { describe, it, expect } from 'vitest'
import { acceptUndoHotkey, isUndoHotkey } from './useUndoHotkey'

// 小游戏撤销键:Ctrl/⌘+Z。守住「哪些事件算 / 不算」以及「输入框与弹窗里放行」,
// 避免以后又把 Shift(重做)、裸字母或输入法组字收进来。
const key = (over = {}) => ({
  key: '',
  code: '',
  isComposing: false,
  keyCode: 0,
  altKey: false,
  ctrlKey: false,
  metaKey: false,
  shiftKey: false,
  target: null,
  ...over,
})

describe('isUndoHotkey', () => {
  it('Ctrl+Z / ⌘+Z 大小写都认', () => {
    expect(isUndoHotkey(key({ key: 'z', ctrlKey: true }))).toBe(true)
    expect(isUndoHotkey(key({ key: 'Z', ctrlKey: true }))).toBe(true)
    expect(isUndoHotkey(key({ key: 'z', metaKey: true }))).toBe(true)
  })

  it('非英文键盘布局按 e.code 兜住', () => {
    expect(isUndoHotkey(key({ key: 'я', code: 'KeyZ', ctrlKey: true }))).toBe(true)
  })

  it('裸 Z / Ctrl+Shift+Z(重做) / Ctrl+Alt+Z / 其它字母都不算', () => {
    expect(isUndoHotkey(key({ key: 'z' }))).toBe(false)
    expect(isUndoHotkey(key({ key: 'Z', ctrlKey: true, shiftKey: true }))).toBe(false)
    expect(isUndoHotkey(key({ key: 'z', ctrlKey: true, altKey: true }))).toBe(false)
    expect(isUndoHotkey(key({ key: 'y', ctrlKey: true }))).toBe(false)
    expect(isUndoHotkey(null)).toBe(false)
  })

  it('输入法组字中不抢', () => {
    expect(isUndoHotkey(key({ key: 'z', ctrlKey: true, isComposing: true }))).toBe(false)
    expect(isUndoHotkey(key({ key: 'z', ctrlKey: true, keyCode: 229 }))).toBe(false)
  })
})

describe('acceptUndoHotkey', () => {
  const fakeTarget = (match) => ({ closest: (sel) => (sel.includes(match) ? {} : null) })

  it('焦点在输入框 / 可编辑区里放行给浏览器', () => {
    expect(acceptUndoHotkey(key({ key: 'z', ctrlKey: true, target: fakeTarget('input') }))).toBe(false)
    expect(acceptUndoHotkey(key({ key: 'z', ctrlKey: true, target: fakeTarget('[contenteditable="true"]') }))).toBe(false)
  })

  it('普通元素上接走', () => {
    expect(acceptUndoHotkey(key({ key: 'z', ctrlKey: true, target: fakeTarget('div') }))).toBe(true)
  })

  it('非撤销键一律不接', () => {
    expect(acceptUndoHotkey(key({ key: 'z', target: fakeTarget('div') }))).toBe(false)
  })
})
