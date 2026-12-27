import { describe, it, expect } from 'vitest'
import { advanceOutdoor, chopBand, chopPower, outdoorPress, outdoorRelease, outdoorRound } from './axeFishing'

function tick(game, time) {
  while (time > 0) {
    advanceOutdoor(game, Math.min(time, 20))
    time -= 20
  }
}
function chop(game, time) {
  outdoorPress(game)
  tick(game, time)
  outdoorRelease(game)
  tick(game, 700)
}
function cast(game) {
  outdoorPress(game, () => 0.5)
  outdoorRelease(game)
  tick(game, 820)
  expect(game.phase).toBe('drift')
}
function strike(game) {
  cast(game)
  tick(game, game.wait)
  expect(game.phase).toBe('bite')
  outdoorPress(game)
  expect(game.phase).toBe('hooked')
}
const tiers = [1, 2, 3, 4, 5, 6, 7, 8, 9]

describe('挥斧', () => {
  it('长按往返蓄力，可等下次经过金弧，触控取消时无落斧', () => {
    expect(chopPower(0)).toBe(0)
    expect(chopPower(1390)).toBe(1)
    expect(chopPower(2780)).toBe(0)
    const game = outdoorRound('WOOD')
    outdoorPress(game)
    tick(game, 900)
    outdoorRelease(game, true)
    tick(game, 1000)
    expect(game).toMatchObject({ phase: 'ready', power: 0, hits: 0, held: false })
    chop(game, 1910)
    expect(game).toMatchObject({ phase: 'ready', hits: 1, feedback: 'hit' })
  })
  it('过早、过晚均不加深切口，可原地重试', () => {
    const game = outdoorRound('WOOD')
    chop(game, 210)
    expect(game).toMatchObject({ phase: 'ready', hits: 0, feedback: 'weak' })
    chop(game, 1390)
    expect(game).toMatchObject({ phase: 'ready', hits: 0, feedback: 'over' })
    chop(game, 860)
    expect(game).toMatchObject({ phase: 'ready', hits: 1 })
  })
  it.each(tiers)('第 %i 阶逐次瞄准，最后一斧才倒树', (tier) => {
    for (const gentle of [false, true]) {
      const game = outdoorRound('WOOD', tier, 2, gentle)
      const cuts = tier < 6 ? 3 : 4
      for (let hit = 1; hit <= cuts; hit++) {
        const { low, high } = chopBand(game)
        chop(game, Math.round((low + high) * 0.5 * (gentle ? 1900 : 1390)))
        expect(game.hits).toBe(hit)
        if (hit < cuts) expect(game.phase).toBe('ready')
      }
      tick(game, 1200)
      outdoorPress(game)
      expect(game).toMatchObject({ phase: 'done', hits: cuts })
    }
  })
})

describe('钓鱼', () => {
  it('提早、错过、强拉断线后都能重抛', () => {
    const game = outdoorRound('FISHING')
    cast(game)
    outdoorPress(game)
    expect(game).toMatchObject({ phase: 'miss', feedback: 'early' })
    tick(game, 1000)
    cast(game)
    tick(game, game.wait + 2100)
    expect(game).toMatchObject({ phase: 'miss', feedback: 'late' })
    tick(game, 1000)
    strike(game)
    while (game.phase === 'hooked' && game.age < 5000) tick(game, 20)
    expect(game).toMatchObject({ phase: 'miss', feedback: 'snap', held: false })
    tick(game, 1000)
    cast(game)
    expect(game).toMatchObject({ progress: 0, tension: 0, feedback: '' })
  })
  it('长帧不会错过咬钩时机，提竿后不收线不会自动钓起', () => {
    const game = outdoorRound('FISHING')
    cast(game)
    tick(game, game.wait)
    advanceOutdoor(game, 30000)
    expect(game.phase).toBe('bite')
    outdoorPress(game)
    outdoorRelease(game)
    tick(game, 30000)
    expect(game).toMatchObject({ phase: 'hooked', progress: 0, tension: 0 })
  })
  it.each(tiers)('第 %i 阶高张力放线、低张力收线可钓起', (tier) => {
    for (const gentle of [false, true]) {
      const game = outdoorRound('FISHING', tier, 0, gentle)
      strike(game)
      for (let i = 0; i < 500 && game.phase === 'hooked'; i++) {
        if (game.tension >= 0.74) outdoorRelease(game)
        if (game.tension < 0.23) outdoorPress(game)
        tick(game, 20)
      }
      expect(game).toMatchObject({ phase: 'land', progress: 1, held: false })
      tick(game, 1200)
      outdoorPress(game)
      expect(game.phase).toBe('done')
    }
  })
})
