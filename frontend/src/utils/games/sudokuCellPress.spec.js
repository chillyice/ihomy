import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createSudokuCellPress } from './sudokuCellPress'

const mouse = { pointerType: 'mouse', pointerId: 1, isPrimary: true, button: 0 }
const touch = { pointerType: 'touch', pointerId: 2, isPrimary: true, button: 0 }
const legacyClick = { detail: 1 }
const keyboardClick = { detail: 0 }

describe('数独格子短按与长按', () => {
  let select
  let promote
  let press

  beforeEach(() => {
    vi.useFakeTimers()
    select = vi.fn()
    promote = vi.fn(() => true)
    press = createSudokuCellPress({ select, promote })
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  function tap(index, pointer) {
    press.down(index, pointer)
    press.end(pointer)
    press.click(index, { ...pointer, detail: 1 })
  }

  function hold(index, pointer) {
    press.down(index, pointer)
    vi.advanceTimersByTime(500)
  }

  it.each([mouse, touch])('$pointerType 短按只调用一次选格，快填笔记不会切换两次', (pointer) => {
    tap(3, pointer)
    vi.advanceTimersByTime(500)
    expect(select.mock.calls).toEqual([[3]])
    expect(promote).not.toHaveBeenCalled()
  })

  it.each([{ ...touch, detail: 1 }, legacyClick])('成功长按后抑制浏览器补发的 click（$pointerType）', (click) => {
    hold(4, touch)
    press.end(touch)
    press.click(4, click)
    expect(promote.mock.calls).toEqual([[4]])
    expect(select).not.toHaveBeenCalled()
  })

  it.each([
    ['同格', 4],
    ['另一格', 5],
  ])('鼠标长按后漏发 click，下一次点%s仍然生效', (_, index) => {
    hold(4, mouse)
    press.end(mouse)
    tap(index, mouse)
    expect(select.mock.calls).toEqual([[index]])
  })

  it('长按转正后指针被系统取消，浏览器补发的 click 也不能再落一次数（快填会误填当前数字）', () => {
    hold(4, touch)
    press.cancel(touch)
    press.click(4, { ...touch, detail: 1 })
    expect(promote.mock.calls).toEqual([[4]])
    expect(select).not.toHaveBeenCalled()
  })

  it('换题/读档整盘重置后不再拦下一次点击', () => {
    hold(4, touch)
    press.reset()
    tap(4, touch)
    expect(select.mock.calls).toEqual([[4]])
  })

  it('触控长按被系统取消后，第一次点回原格仍然生效', () => {
    hold(4, touch)
    press.cancel(touch)
    tap(4, { ...touch, pointerId: 3 })
    expect(select.mock.calls).toEqual([[4]])
  })

  it('键盘激活格子无需先有指针事件，即使这个格子上次长按后漏发 click', () => {
    hold(4, mouse)
    press.end(mouse)
    press.click(4, keyboardClick)
    expect(select.mock.calls).toEqual([[4]])
  })

  it('格内没有可转正的单候选时，长按释放仍会选中该格', () => {
    promote.mockReturnValue(false)
    hold(7, touch)
    press.end(touch)
    press.click(7, legacyClick)
    expect(select.mock.calls).toEqual([[7]])
  })

  it('第二根手指按下、离开或取消均不打断第一根手指的长按', () => {
    const second = { ...touch, pointerId: 3, isPrimary: false }
    press.down(1, touch)
    vi.advanceTimersByTime(300)
    press.down(2, second)
    press.end(second)
    press.cancel(second)
    vi.advanceTimersByTime(200)
    expect(promote.mock.calls).toEqual([[1]])
  })

  it('取消当前手势或重置棋盘时清除待触发的长按', () => {
    press.down(1, touch)
    press.cancel(touch)
    vi.advanceTimersByTime(500)
    press.down(2, mouse)
    press.cancel()
    vi.advanceTimersByTime(500)
    expect(promote).not.toHaveBeenCalled()
  })
})
