import { describe, expect, it } from 'vitest'
import { createWorld, ROOMS, serialize, step } from './world.js'

function run(world, frames, keys = {}) {
  const events = []
  for (let i = 0; i < frames; i++) {
    for (const event of step(world, keys)) events.push(event.type)
  }
  return events
}

describe('Embermoon', () => {
  it('keeps spawn safe and rejects a corrupt checkpoint', () => {
    const w = createWorld({ version: 1, checkpoint: 48, collected: ['dash'] })
    run(w, 60 * 45)
    expect(w.hero).toMatchObject({ x: 300, y: 580, hp: 5 })
    expect(w.dash).toBe(false)
    expect(w.visited).toEqual([0])
  })

  it('allows a late jump off the edge but no second jump without wings', () => {
    const w = createWorld()
    w.hero.x = 741
    run(w, 5, { right: true })
    expect(w.hero.grounded).toBe(false)
    expect(run(w, 1, { jump: true })).toContain('jump')
    run(w, 10)
    expect(run(w, 1, { jump: true, dash: true })).toEqual([])
  })

  it('changes jump height on release', () => {
    const tap = createWorld()
    const hold = createWorld()
    step(tap, { jump: true })
    run(tap, 23)
    run(hold, 24, { jump: true })
    expect(tap.hero.y - hold.hero.y).toBeGreaterThan(40)
  })

  it('buffers an early jump and does not repeat it when held', () => {
    const w = createWorld()
    run(w, 47, { jump: true })
    run(w, 1)
    expect(w.hero.grounded).toBe(false)
    expect(run(w, 90, { jump: true })).toEqual(['jump'])
    expect(w.hero.grounded).toBe(true)
  })

  it('keeps the high door sealed until wings are acquired', () => {
    const w = createWorld()
    Object.assign(w.hero, ROOMS[0].doors[0])
    step(w, { interact: true })
    expect(w.prompt).toBe('wing')
    expect(w.room).toBe(0)
  })

  it('returns to solid ground after a fall and preserves pickups on death and reload', () => {
    const w = createWorld()
    w.hero.x = 650
    step(w)
    expect(run(w, 36, { jump: true, right: true })).toContain('pickup')
    const snapshot = serialize(w)
    expect(run(w, 40)).toContain('fall')
    expect(w.hero).toMatchObject({ x: 650, hp: 4 })
    w.hero.hp = 1
    w.hero.x = 815
    expect(run(w, 100)).toEqual(expect.arrayContaining(['fall', 'death', 'respawn']))
    expect(w.hero.hp).toBe(5)
    expect(w.items).toEqual([])
    expect(createWorld(snapshot)).toMatchObject({ shards: 1, items: [] })
  })

  it('refills health at a lamp once per press', () => {
    const w = createWorld()
    w.hero.hp = 2
    w.hero.x = ROOMS[0].lamp.x
    expect(run(w, 12, { interact: true })).toEqual(['save'])
    expect(w.hero.hp).toBe(5)
  })

  // Traverse the actual geometry and combat with controller inputs only.
  it('can obtain every collectible, return to the hub and beat both boss phases', () => {
    const w = createWorld()
    const fight = (n, keys = {}) => run(w, n, { attack: true, ...keys })
    const walk = (x) => {
      const direction = Math.sign(x - w.hero.x)
      for (let i = 0; i < 300 && direction * (x - w.hero.x) > 1; i++) {
        fight(1, { left: direction < 0, right: direction > 0, jump: w.hero.vy < 0 })
      }
    }
    const cross = (room) => {
      const right = room > w.room
      walk(right ? 1235 : 41)
      fight(18, { right, left: !right })
      expect(w.room).toBe(room)
    }
    const leap = (x, twice = false) => {
      const right = x > w.hero.x
      const direction = { right, left: !right }
      fight(1, { ...direction, jump: true })
      if (twice) {
        fight(21, { ...direction, jump: true })
        fight(2, direction)
        fight(1, { ...direction, jump: true })
      }
      walk(x)
      fight(14)
    }
    const enter = (room) => {
      step(w, { interact: true })
      step(w)
      expect(w.room).toBe(room)
    }
    const jumpRight = () => fight(1, { right: true, jump: true })

    walk(633)
    jumpRight()
    cross(1)
    walk(332)
    jumpRight()
    walk(690)
    jumpRight()
    cross(2)
    walk(330)
    leap(554)
    leap(826)
    leap(1100)
    expect(w.wing).toBe(true)

    // Drop behind the wing shrine, then return via the hidden upper platforms.
    fight(29, { right: true })
    fight(33)
    walk(1090)
    walk(922)
    fight(1, { left: true, jump: true })
    cross(1)
    walk(920)
    leap(546, true)
    leap(143)
    expect(w.heart).toBe(true)
    cross(0)
    fight(18, { jump: true })
    fight(7)
    fight(16, { jump: true })
    walk(1100)
    fight(25)
    enter(3)

    walk(427)
    leap(785, true)
    walk(686)
    leap(327, true)
    expect(w.dash).toBe(true)
    walk(490)
    jumpRight()
    walk(1150)
    fight(23)
    enter(4)

    walk(320)
    jumpRight()
    fight(21, { right: true, jump: true })
    fight(2, { right: true })
    jumpRight()
    fight(14, { right: true, jump: true })
    step(w, { right: true, dash: true })
    cross(5)
    expect(w.shards).toBe(6)
    expect(w.hero.maxHp).toBe(7)
    const boss = w.enemies[0]
    for (let i = 0; i < 1200 && !w.won; i++) {
      const dx = boss.x - w.hero.x
      fight(1, { left: dx < -66, right: dx > 66 })
    }
    expect(boss.phase).toBe(2)
    expect(w.won).toBe(true)
    expect(createWorld(serialize(w))).toMatchObject({ room: 5, won: true, enemies: [] })
  })
})
