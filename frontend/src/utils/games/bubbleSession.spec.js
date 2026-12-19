import { afterEach, describe, expect, it, vi } from 'vitest'
import { LEVEL_COUNT, createGame } from './bubbleEngine'
import { readProgress, recordProgress, earnedStars, nextPlayer } from './bubbleSession'
import messages from '@/components/games/bubble/messages'

afterEach(() => vi.unstubAllGlobals())

describe('潮汐岛的单机进度与同屏换手', () => {
  it('所有关卡都有中英名称和操作指引', () => {
    expect(Object.keys(messages.en).sort()).toEqual(Object.keys(messages['zh-CN']).sort())
    for (const text of Object.values(messages)) expect(text.names).toHaveLength(LEVEL_COUNT)
  })
  it('按发数评星，失败不计星', () => {
    const stage = { ...createGame(), status: 'won', limit: 10 }
    expect([6, 7, 8, 9, 10].map((shots) => earnedStars({ ...stage, shots }))).toEqual([3, 2, 2, 1, 1])
    expect(earnedStars({ ...stage, status: 'lost' })).toBe(0)
  })
  it('分数和星数各取最高，按成员隔离且同屏局不会覆盖', () => {
    const data = new Map()
    vi.stubGlobal('localStorage', { getItem: (k) => data.get(k), setItem: (k, v) => data.set(k, v) })
    const progress = readProgress(11)
    const game = { ...createGame({ level: 2 }), status: 'won', limit: 10, shots: 4, score: 380 }
    recordProgress(11, progress, game)
    recordProgress(11, progress, { ...game, shots: 9, score: 420 })
    recordProgress(11, progress, { ...game, mode: 'endless', score: 900 })
    recordProgress(11, progress, { ...game, mode: 'duel', score: 5000 })
    expect(readProgress(11).scores[1]).toBe(420)
    expect(readProgress(11).stars[1]).toBe(3)
    expect(readProgress(11).endless).toBe(900)
    expect(readProgress(12).scores[1]).toBe(0)
  })
  it('存储损坏或写满仍可玩', () => {
    vi.stubGlobal('localStorage', {
      getItem: () => '{',
      setItem: () => {
        throw new Error('full')
      },
    })
    const p = readProgress(1)
    recordProgress(1, p, { ...createGame({ mode: 'endless' }), score: 97 })
    expect(p.endless).toBe(97)
    expect(p.stars.every((s) => s === 0)).toBe(true)
  })
  it('双人每三发交接，首个出局时另一人不再交接，双方结束才结算', () => {
    const a = createGame({ mode: 'duel', seed: 988 })
    const b = { ...a }
    expect(nextPlayer([{ ...a, shots: 1 }, b], 0)).toBe(0)
    expect(nextPlayer([{ ...a, shots: 3 }, b], 0)).toBe(1)
    const lost = { ...a, shots: 7, status: 'lost' }
    expect(nextPlayer([lost, b], 0)).toBe(1)
    expect(nextPlayer([lost, { ...b, shots: 9 }], 1)).toBe(1)
    expect(nextPlayer([lost, { ...b, shots: 30, status: 'won' }], 1)).toBeNull()
  })
})
