import { describe, expect, it } from 'vitest'
import { EVENT_KIND as K, frameDuration, waveFrames } from '@/utils/games/homesteadBattle.js'
import { combatActions, combatReactions, reactionPose } from './characterCombatActions'
import { combatCues } from './characterCombatTimeline'
import { actionFrames, stageGrip } from './characterRig'

const table = new Map([
  ['FIRE', { type: 'ATTACK', channel: 'MAGIC' }],
  ['MEND', { type: 'HEAL' }],
  ['FOCUS', { type: 'RESTORE' }],
  ['WALL', { type: 'BUFF', effects: [{ stat: 'GUARD' }] }],
  ['HEAVY', { type: 'ATTACK', school: 'DEFENSE' }],
  ['POISON', { type: 'DOT' }],
])
const frame = (kind, actor = 0, skill = '', value = 20, atMs = 100) => ({ kind, actor, skill, value, atMs })
const cue = (event, wild) => combatCues([event], table, 'UNARMED', wild, true)[0]
const amount = (angle) => Number(angle.match(/rotate\(([^)]+)deg\)/)[1])
const shift = (weight) => weight.match(/-?[.\d]+/g).map(Number)

describe('combat choreography', () => {
  it('keeps the existing attack for each equipped channel', () => {
    for (const [channel, original] of Object.entries(combatActions)) {
      const attack = combatCues([frame(K.BASIC)], table, channel, null, true)[0]
      expect(attack.clip).toBe(original)
      expect(attack.duration).toBe(650)
    }
  })

  it.each([
    [frame(K.CAST, 0, 'FIRE', 1735), 'GATHER'],
    [frame(K.SKILL, 0, 'FIRE'), 'SPELL'],
    [frame(K.SKILL, 0, 'HEAVY'), 'COUNTER'],
    [frame(K.SKILL, 0, 'FOCUS'), 'FOCUS'],
    [frame(K.HEAL, 0, 'MEND'), 'HEAL'],
    [frame(K.BUFF, 0, 'WALL'), 'GUARD'],
    [frame(K.BUFF, 0, 'POISON'), 'SPELL'],
    [frame(K.EAT), 'EAT'],
    [frame(K.REFLECT), 'COUNTER'],
    [frame(K.INTERRUPT), 'STAGGER'],
    [frame(K.CONTROL, 0, 'STUN'), 'STAGGER'],
    [frame(K.BASIC, 1, '', 0), 'DODGE'],
    [frame(K.SKILL, 1, 'FIRE'), 'HIT'],
    [frame(K.END, 0, '', 1), 'VICTORY'],
    [frame(K.END, 0, '', 0), 'DEFEAT'],
  ])('maps a settled event to its own motion: %s → %s', (event, name) => {
    const motion = cue(event)
    expect(motion.name).toBe(name)
    expect(motion.clip).toBe(combatReactions[name])
    expect(motion.clip.release).toBe(false)
  })

  it('keeps the server clock, the cast duration and the final strike even for simultaneous legacy events', () => {
    const frames = waveFrames(
      {
        events: [
          [0, 0, K.CAST, 'FIRE', 1735, 90, 15, 700],
          [1, 1, K.BASIC, '', 10, 50, 0, 1000],
          [2, 0, K.HEAL, 'FIRE', 4, 84, 15, 2435],
          [2, 0, K.SKILL, 'FIRE', 50, 84, 15, 2435],
          [3, 0, K.END, '', 1, 84, 15, 2435],
        ],
      },
      table,
    )
    const before = JSON.stringify(frames)
    const sequence = combatCues(frames, table, 'UNARMED', null, true)
    expect(sequence[0]).toMatchObject({ name: 'GATHER', duration: 1735 })
    expect(sequence.slice(1, 4).filter(Boolean)).toHaveLength(0)
    expect(sequence[4]).toMatchObject({ name: 'SPELL', finish: { name: 'VICTORY' } })
    expect(JSON.stringify(frames)).toBe(before)
    expect(frameDuration(frames[3], frames[4])).toBe(0)
    expect(combatCues(frames, table, 'UNARMED', null, false)[4].finish).toBeUndefined()
  })

  it('does not re-cast on damage ticks, enemy preparation or an opponent being controlled', () => {
    expect(cue(frame(K.DOT))).toBeUndefined()
    expect(cue(frame(K.CAST, 1))).toBeUndefined()
    expect(cue(frame(K.CONTROL, 1))).toBeUndefined()
    expect(cue(frame(K.SKILL, 1, 'FOCUS'))).toBeUndefined()
    expect(cue(frame(K.HEAL, 0, '', 0))).toBeUndefined()
  })

  it('shows actual style pulses, and lets an ordinary counter play when no guard was recorded', () => {
    const events = [frame(K.BASIC, 1, '', 0), frame(K.REFLECT)]
    const guard = { style: 'BULWARK', pulses: [3] }
    expect(combatCues(events, table, 'UNARMED', guard, true)[1].name).toBe('GUARD')
    expect(combatCues(events, table, 'UNARMED', null, true)[1].name).toBe('COUNTER')
    expect(cue(events[0], { style: 'BULWARK', pulses: [1] }).name).toBe('DODGE')
    expect(cue(frame(K.BASIC), { style: 'GALE', pulses: [2] }).name).toBe('GALE')
    expect(cue(frame(K.SKILL), { style: 'EMBER', pulses: [2] }).name).toBe('EMBER')
  })
})

describe('combat rig', () => {
  it('joins gathering to release without a pose jump and holds distinct final silhouettes', () => {
    for (const nearLead of [false, true]) {
      const rig = (name) => actionFrames(reactionPose(name, nearLead), nearLead, false)
      expect(rig('GATHER').at(-1).transforms).toEqual(rig('SPELL')[0].transforms)
      const win = rig('VICTORY').at(-1).transforms
      const loss = rig('DEFEAT').at(-1).transforms
      expect(amount(win.neck)).toBeLessThan(0)
      expect(amount(loss.neck)).toBeGreaterThan(10)
      expect(shift(loss.weight)[1]).toBeGreaterThan(shift(win.weight)[1])
    }
    expect(stageGrip(combatReactions.SPELL, false).x - stageGrip(combatReactions.GATHER, false).x).toBeGreaterThan(75)
  })

  it('keeps a planted foot, both hands in the stage and identical anatomy with either hand active', () => {
    for (const [name, clip] of Object.entries(combatReactions)) {
      expect(clip.timing).toHaveLength(4)
      expect(clip.timing).toEqual([...clip.timing].sort((a, b) => a - b))
      const left = actionFrames(reactionPose(name, true), true, false)
      const right = actionFrames(clip, false, false)
      expect(left).toHaveLength(right.length)
      for (const [i, { transforms: t }] of right.entries()) {
        expect(left[i].transforms.support).toBe(t.arm)
        expect(left[i].transforms.arm).toBe(t.support)
        const [dx, dy] = shift(t.weight)
        // 脚踝到髋部 117 个画布单位，任一脚的水平位移须控制在 2 个单位内。
        const drift = (leg) => Math.abs(dx - 117 * Math.sin((amount(leg) * Math.PI) / 180))
        expect(Math.min(drift(t.frontLeg), drift(t.backLeg)), name).toBeLessThan(2)
        expect(523 + dy).toBeLessThan(543)
      }
      for (let i = 0; i < 4; i++) {
        for (const near of [false, true]) {
          const point = stageGrip(reactionPose(name, near), near, i)
          expect(point.x).toBeGreaterThan(-28)
          expect(point.x).toBeLessThan(627)
          expect(point.y).toBeGreaterThan(-12)
          expect(point.y).toBeLessThan(543)
        }
      }
    }
  })
})
