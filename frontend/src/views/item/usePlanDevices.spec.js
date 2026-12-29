import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, reactive } from 'vue'
import { iotApi } from '@/api'
import { usePlanDevices } from './usePlanDevices'

vi.mock('vue', async (original) => {
  const vue = await original()
  return { ...vue, onMounted: (run) => run(), onBeforeUnmount: vue.onScopeDispose }
})
vi.mock('@/api', () => ({ iotApi: { plan: vi.fn(), watchPlan: vi.fn(), planCommand: vi.fn() } }))

const light = { id: 8, roomId: 2, available: true, controllable: true, anchorVersion: 4, state: 'off' }
const live = (planVersion) => ({ planVersion, link: 'live', control: true, devices: [light] })

describe('户型和家庭设备的版本同步', () => {
  let scope, props
  beforeEach(() => {
    vi.useFakeTimers()
    vi.stubGlobal('window', new EventTarget())
    vi.stubGlobal('document', Object.assign(new EventTarget(), { hidden: false }))
    scope = effectScope()
    props = reactive({ plan: { houseId: 5, floor: 1, planVersion: 12 } })
  })
  afterEach(() => {
    scope.stop()
    vi.unstubAllGlobals()
    vi.useRealTimers()
    vi.resetAllMocks()
  })

  it('同层持续错版只重读一次，保留重试并阻止旧设备指令，恢复后可响应下一次变更', async () => {
    iotApi.plan.mockResolvedValue(live(13))
    const changed = vi.fn(() => {
      // 父级拿到的数据仍是旧版本，模拟请求完成后的整体替换。
      if (changed.mock.calls.length < 4) props.plan = { ...props.plan }
    })
    const session = scope.run(() => usePlanDevices(props, changed))
    await vi.advanceTimersByTimeAsync(5000)
    expect(changed).toHaveBeenCalledTimes(1)
    expect(iotApi.plan).toHaveBeenCalledTimes(2)
    expect(session.snapshot.value.link).toBe('changed')
    expect(session.devices.value).toEqual([])
    expect(session.canAct.value).toBe(false)
    await session.command(light, 'turn_on')
    expect(iotApi.planCommand).not.toHaveBeenCalled()
    props.plan = { ...props.plan, planVersion: 13 }
    await vi.advanceTimersByTimeAsync(0)
    expect(session.canAct.value).toBe(true)
    expect(session.devices.value).toEqual([light])
    iotApi.plan.mockResolvedValue(live(14))
    await session.refresh()
    await vi.advanceTimersByTimeAsync(1000)
    expect(changed).toHaveBeenCalledTimes(2)
    expect(session.canAct.value).toBe(false)
  })

  it('自动重读只限当前房屋楼层，寻物或共享期间不读取设备', async () => {
    iotApi.plan.mockResolvedValue(live(13))
    const changed = vi.fn()
    const session = scope.run(() => usePlanDevices(props, changed))
    await vi.advanceTimersByTimeAsync(0)
    props.plan = { ...props.plan, floor: 2 }
    await vi.advanceTimersByTimeAsync(0)
    props.plan = { ...props.plan, houseId: 6 }
    await vi.advanceTimersByTimeAsync(0)
    expect(changed).toHaveBeenCalledTimes(3)
    props.searching = true
    props.plan = { ...props.plan, planVersion: 13 }
    props.shared = true
    props.searching = false
    await session.refresh()
    expect(iotApi.plan).toHaveBeenCalledTimes(3)
    expect(session.canAct.value).toBe(false)
    props.shared = false
    await vi.advanceTimersByTimeAsync(0)
    expect(session.canAct.value).toBe(true)
  })
})
