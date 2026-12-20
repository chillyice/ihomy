import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createGame, shoot, MAX_ANGLE } from './bubbleEngine'
import { drawLauncher, drawOrb } from './bubbleArt'
import { paintBoard, shotAnimation } from './bubblePainter'

vi.mock('./bubbleArt', async (original) => ({
  ...(await original()),
  drawLauncher: vi.fn(),
  drawOrb: vi.fn(),
}))

// 只记录画笔指令，不依赖浏览器或本机特定的抗锯齿实现。
function canvas() {
  const methods = 'clearRect setLineDash beginPath moveTo lineTo stroke fill save restore translate rotate ellipse arc quadraticCurveTo'
  return {
    ...Object.fromEntries(methods.split(' ').map((key) => [key, vi.fn()])),
    createRadialGradient: vi.fn(() => ({ addColorStop: vi.fn() })),
  }
}

function frame(shot, time, trails = []) {
  const ctx = canvas()
  paintBoard(ctx, { state: shot.result.state, angle: 0, active: false, trails }, shot, shot.started + shot.duration + time)
  expect(ctx.save.mock.calls.length).toBe(ctx.restore.mock.calls.length)
  return ctx
}

function fixture() {
  const before = createGame({ level: 6 })
  const result = shoot(before, { angle: 0 })
  const p = result.path.at(-1)
  result.popped = [
    { ...p, value: 1 },
    { x: p.x - 100, y: p.y, value: 2 },
  ]
  result.dropped = [
    { x: 31, y: 145, value: 7 },
    { x: 73, y: 174, value: 5 },
  ]
  result.cracked = [{ x: 55, y: 224, value: 12 }]
  return shotAnimation(before, result, false)
}

describe('潮汐岛 · 命中特效', () => {
  beforeEach(() => vi.clearAllMocks())

  it('每个反弹点各喷射一次，吸附段不产生额外反弹', () => {
    const before = createGame()
    const result = shoot(before, { angle: MAX_ANGLE })
    const shot = shotAnimation(before, result, false)
    const bounces = result.path.slice(1, -2)
    expect(bounces.length).toBeGreaterThan(0)
    expect(shot.jets).toHaveLength(bounces.length + 1)
    for (const p of bounces) {
      const jet = shot.jets.find((j) => j.y === p.y)
      expect(jet.at).toBeLessThan(shot.duration)
      const ctx = frame(shot, jet.at - shot.duration + 1)
      expect(ctx.translate).toHaveBeenCalledWith(jet.x, jet.y)
    }
  })

  it('中心先爆，远端后爆，海星与碎冰均有独立轨迹', () => {
    const shot = fixture()
    const { bursts, bits } = shot.splash
    expect(bursts[0].delay).toBe(0)
    expect(bursts[1].delay).toBeGreaterThan(50)
    expect(bits.some((p) => p.ice)).toBe(true)
    const ctx = frame(shot, 315)
    expect(ctx.quadraticCurveTo).toHaveBeenCalled()
    expect(drawOrb.mock.calls.some(([, x, y, val, r]) => val === 7 && x !== 31 && y < 145 && r > 20)).toBe(true)
  })

  it('连射时只接续上一发的余波，900ms 后无残留', () => {
    const first = fixture()
    const second = fixture()
    const at = first.started + first.duration
    second.started = at + 120
    const gap = second.duration + 120
    const overlap = frame(second, 290 - gap, [first])
    expect(drawLauncher).toHaveBeenCalledOnce()
    // 第二发本身也在喷射和消除，比较叠加前后的绘制量。
    const solo = frame(second, 290 - gap)
    expect(overlap.quadraticCurveTo.mock.calls.length).toBeGreaterThan(solo.quadraticCurveTo.mock.calls.length)
    const expired = frame(second, 910 - gap, [first])
    expect(expired.quadraticCurveTo.mock.calls).toEqual(frame(second, 910 - gap).quadraticCurveTo.mock.calls)
  })

  it('减少动态效果时不渲染尾焰、冲击波、旧特效、位移和后坐力', () => {
    const before = { ...createGame(), charge: 100 }
    const result = shoot(before, { angle: 0, bomb: true })
    const normal = shotAnimation(before, result, false)
    const reduced = shotAnimation(before, result, true)
    reduced.started = normal.started + normal.duration
    expect(frame(normal, 50).createRadialGradient).toHaveBeenCalled()
    for (const time of [-20, 50]) {
      const ctx = frame(reduced, time, [normal])
      expect(ctx.createRadialGradient).not.toHaveBeenCalled()
      expect(ctx.quadraticCurveTo).not.toHaveBeenCalled()
      expect(drawLauncher.mock.lastCall.at(-1)).toBe(0)
    }
  })
})
