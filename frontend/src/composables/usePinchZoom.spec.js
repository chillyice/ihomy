import { describe, it, expect, beforeEach } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { acquirePinchZoom, pinchZoomHeld, resetPinchZoom, usePinchZoomWhile } from './usePinchZoom'

describe('usePinchZoom', () => {
  beforeEach(() => resetPinchZoom())

  it('acquire 累加登记,释放幂等且不把计数减成负数', () => {
    const a = acquirePinchZoom()
    const b = acquirePinchZoom()
    expect(pinchZoomHeld.value).toBe(true)
    a()
    a()
    expect(pinchZoomHeld.value).toBe(true)
    b()
    expect(pinchZoomHeld.value).toBe(false)
    a()
    expect(pinchZoomHeld.value).toBe(false)
  })

  it('usePinchZoomWhile 跟随布尔源开关,并在作用域销毁时释放', async () => {
    const open = ref(false)
    const scope = effectScope()
    scope.run(() => usePinchZoomWhile(open))
    expect(pinchZoomHeld.value).toBe(false)

    open.value = true
    await nextTick()
    expect(pinchZoomHeld.value).toBe(true)

    open.value = false
    await nextTick()
    expect(pinchZoomHeld.value).toBe(false)

    open.value = true
    await nextTick()
    expect(pinchZoomHeld.value).toBe(true)

    scope.stop()
    expect(pinchZoomHeld.value).toBe(false)
  })

  it('两个浮层同时登记时,先关一个仍保持可缩放', async () => {
    const a = ref(true)
    const b = ref(true)
    const scope = effectScope()
    scope.run(() => {
      usePinchZoomWhile(a)
      usePinchZoomWhile(b)
    })
    expect(pinchZoomHeld.value).toBe(true)

    a.value = false
    await nextTick()
    expect(pinchZoomHeld.value).toBe(true)

    b.value = false
    await nextTick()
    expect(pinchZoomHeld.value).toBe(false)
    scope.stop()
  })
})
