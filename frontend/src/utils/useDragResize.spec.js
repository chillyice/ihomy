import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useDragResize } from './useDragResize'

vi.mock('vue', () => ({
  ref: (value) => ({ value }),
  onMounted: (run) => run(),
  onUnmounted: () => {},
}))
vi.mock('@/utils/haptics', () => ({ haptic: () => {} }))

describe('浮标的默认位置与用户位置', () => {
  let handlers
  beforeEach(() => {
    handlers = {}
    vi.stubGlobal('window', {
      innerWidth: 1180,
      innerHeight: 820,
      addEventListener: (key, fn) => {
        handlers[key] = fn
      },
      removeEventListener: (key) => {
        delete handlers[key]
      },
    })
    vi.stubGlobal('localStorage', { getItem: vi.fn(), setItem: vi.fn(), removeItem: vi.fn() })
  })
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  const create = () =>
    useDragResize({
      w: 48,
      h: 48,
      storageKey: 'ball',
      defaultPosition: ({ width, height }) => ({ x: width - 64, y: height - 132 }),
    })
  function resize(w, h) {
    window.innerWidth = w
    window.innerHeight = h
    handlers.resize()
  }
  function press(ball) {
    const target = { classList: { contains: () => false } }
    const event = { pointerId: 1, button: 0, target, currentTarget: target, clientX: 1120, clientY: 700 }
    ball.onDragStart(event)
    return event
  }

  it('点击没有拖动时，分屏与再展开都靠边且不写入偏好', () => {
    const ball = create()
    const touch = press(ball)
    handlers.pointermove({ ...touch, clientX: 1119 })
    handlers.pointerup(touch)
    resize(390, 844)
    expect(ball.pos.value).toEqual({ x: 326, y: 712 })
    resize(0, 0)
    expect(ball.pos.value).toEqual({ x: 326, y: 712 })
    resize(1180, 820)
    expect(ball.pos.value).toEqual({ x: 1116, y: 688 })
    expect(localStorage.setItem).not.toHaveBeenCalled()
  })

  it('拖动后尊重手动位置，复位时用当前窗口重新定位', () => {
    const ball = create()
    const touch = press(ball)
    handlers.pointermove({ ...touch, clientX: 250, clientY: 350 })
    handlers.pointerup(touch)
    expect(localStorage.setItem).toHaveBeenCalledOnce()
    resize(820, 1180)
    expect(ball.pos.value).toEqual({ x: 246, y: 338 })
    ball.reset()
    expect(ball.pos.value).toEqual({ x: 756, y: 1048 })
    expect(localStorage.removeItem).toHaveBeenCalledWith('ball')
    resize(1180, 820)
    expect(ball.pos.value.x).toBe(1116)
  })

  it('仍兼容已保存的坐标及固定位置的浮窗', () => {
    localStorage.getItem.mockReturnValueOnce(JSON.stringify({ x: 82, y: 45, w: 48, h: 48 }))
    const ball = create()
    resize(820, 1180)
    expect(ball.pos.value).toEqual({ x: 82, y: 45 })
    const panel = useDragResize({ x: 120, y: 34, w: 340, h: 410 })
    resize(1180, 820)
    expect(panel.pos.value).toEqual({ x: 120, y: 34 })
    resize(320, 680)
    expect(panel.pos.value.x).toBe(0)
    expect(panel.size.value.w).toBe(320)
  })
})
