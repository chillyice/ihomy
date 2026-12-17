import { describe, it, expect, vi, afterEach } from 'vitest'
import { EVENT_KIND as K } from '@/utils/games/homesteadBattle'
import { battleCue, rewardCue, playEffect } from './homesteadEffects'
import { createHomesteadAudio, readSoundSettings, saveSoundSettings, sceneFor, soundKey } from './homesteadAudio'

function contextMock() {
  const nodes = []
  const param = () => ({
    setValueAtTime: vi.fn(),
    linearRampToValueAtTime: vi.fn(),
    exponentialRampToValueAtTime: vi.fn(),
    setTargetAtTime: vi.fn(),
  })
  function node() {
    const n = {
      connect: vi.fn(),
      disconnect: vi.fn(),
      gain: param(),
      pan: param(),
      frequency: param(),
      Q: param(),
      delayTime: param(),
      playbackRate: param(),
      start: vi.fn(),
      stop: vi.fn(),
    }
    nodes.push(n)
    return n
  }
  return {
    nodes,
    state: 'running',
    currentTime: 0,
    sampleRate: 16000,
    destination: {},
    createBuffer: (channels, length, rate) => ({ duration: length / rate, getChannelData: () => new Float32Array(length) }),
    createGain: node,
    createOscillator: node,
    createBiquadFilter: node,
    createBufferSource: node,
    createDelay: node,
    createStereoPanner: node,
    suspend: vi.fn(async function () {
      this.state = 'suspended'
    }),
    resume: vi.fn(async function () {
      this.state = 'running'
    }),
    close: vi.fn(async function () {
      this.state = 'closed'
    }),
  }
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('homestead sound', () => {
  it('stores the two switches, volumes and track separately, ignoring corrupt data', () => {
    const store = new Map()
    vi.stubGlobal('localStorage', { getItem: (k) => store.get(k), setItem: (k, v) => store.set(k, v) })
    const initial = readSoundSettings()
    expect(initial.music && initial.effects).toBe(true)
    const selection = { ...initial, music: false, effects: true, musicVolume: 0, effectsVolume: 62, song: 'boss' }
    saveSoundSettings(selection)
    expect(readSoundSettings()).toEqual(selection)
    store.set(soundKey, '{"music":"false","effects":false,"musicVolume":500,"effectsVolume":-2,"song":"constructor"}')
    expect(readSoundSettings()).toMatchObject({ music: true, effects: false, musicVolume: 100, effectsVolume: 0, song: 'auto' })
    store.set(soundKey, 'bad')
    expect(readSoundSettings()).toEqual(initial)
    vi.stubGlobal('localStorage', null)
    expect(() => saveSoundSettings(selection)).not.toThrow()
    expect(readSoundSettings()).toEqual(initial)
  })
  it('chooses by the visible location and work, with a quiet evening back in the yard', () => {
    expect(sceneFor('VILLAGE', 'STONE', null, false)).toBe('home')
    expect(sceneFor('VILLAGE', 'WOOD', null, true)).toBe('night')
    expect(sceneFor('VILLAGE', null, 'FISHING', false)).toBe('field')
    expect(sceneFor('WORK', 'STARGAZING', 'WOOD', false)).toBe('night')
    expect(sceneFor('WORK', 'GEMCUTTING', 'FISHING', false)).toBe('workshop')
    expect(sceneFor('WILD', 'STONE', 'FORAGE', false)).toBe('voyage')
  })
  it('scores hits, misses, healing, flow and victory from recorded events', () => {
    expect(battleCue({ kind: K.BASIC, value: 7 }, null, 0, 'UNARMED')).toBe('strike')
    expect(battleCue({ kind: K.SKILL, value: 0 }, { type: 'RESTORE' })).toBe('heal')
    expect(battleCue({ kind: K.BASIC, value: 0 })).toBe('miss')
    expect(battleCue({ kind: K.BASIC, value: 2 }, null, 2, 'BOW', 'BULWARK')).toBe('guard')
    expect(battleCue({ kind: K.BASIC, value: 2 }, null, 3, 'BOW', 'GALE')).toBe('chain')
    expect(battleCue({ kind: K.END, value: 1 })).toBe('win')
    expect(battleCue({ kind: K.END, value: 0 })).toBe('loss')
    expect(battleCue({ kind: -1 })).toBeNull()
  })
  it('does not echo receipt polls, offline gains or spoil a replay', () => {
    const before = { player: { blueprints: [] }, serviceDone: { id: 5 } }
    const rare = { ...before, player: { blueprints: ['BP_WILD_GEAR_0'] } }
    expect(rewardCue(null, rare)).toBeNull()
    expect(rewardCue(before, rare)).toBe('rare')
    expect(rewardCue(before, { ...rare, battleReport: {} })).toBeNull()
    expect(rewardCue(before, { ...rare, offline: { completions: 7 } })).toBeNull()
    expect(rewardCue(before, before)).toBeNull()
    expect(rewardCue(before, { serviceDone: { id: 6 } })).toBeNull()
    expect(rewardCue(before, { workFinds: { T_WOOD: 1 } })).toBeNull()
    expect(rewardCue(before, { combatSkills: { levelUps: ['A'] } })).toBe('level')
    expect(rewardCue({ skills: [{ code: 'WOOD', level: 4 }] }, { skills: [{ code: 'WOOD', level: 5 }] })).toBeNull()
  })
  it('creates no audio nodes for gathering, crafting or services', () => {
    const ctx = contextMock()
    for (const cue of [
      'WOOD',
      'STONE',
      'FARM',
      'FISHING',
      'FORAGE',
      'RANCH',
      'SEWING',
      'CRAFT',
      'COOKING',
      'BREWING',
      'SMITH',
      'ALCHEMY',
      'GEMCUTTING',
      'STARGAZING',
      'TRADE',
      'ENHANCE',
      'CONVERT',
      'SALVAGE',
      'FISHERY',
      'DAIRY',
      'MILL',
      'EXCHANGE',
    ]) {
      playEffect(ctx, {}, cue)
      expect(ctx.nodes, cue).toHaveLength(0)
    }
  })
  it('waits for activation, stops muted buses, discards missed ticks and cleans up scene fades', async () => {
    vi.useFakeTimers()
    const ctx = contextMock(),
      factory = vi.fn(() => ctx)
    const engine = createHomesteadAudio(vi.fn(), factory)
    engine.mix('home', 0, 50)
    engine.effect('heal')
    expect(factory).not.toHaveBeenCalled()
    engine.activate()
    expect(vi.getTimerCount()).toBe(0)
    engine.effect('swing')
    const count = ctx.nodes.length
    expect(count).toBeGreaterThan(1)
    engine.effect('swing')
    expect(ctx.nodes.length).toBe(count)
    engine.mix('battle', 42, 0)
    expect(ctx.nodes[0].disconnect).toHaveBeenCalled()
    const before = ctx.nodes.length
    engine.effect('heal')
    expect(ctx.nodes.length).toBe(before)
    expect(vi.getTimerCount()).toBe(1)
    ctx.currentTime = 85
    vi.advanceTimersByTime(75)
    expect(ctx.nodes.length - before).toBeLessThan(50)
    engine.mix('boss', 42, 58)
    expect(vi.getTimerCount()).toBe(2)
    vi.advanceTimersByTime(750)
    expect(vi.getTimerCount()).toBe(1)
    engine.mix('boss', 0, 0)
    expect(vi.getTimerCount()).toBe(0)
    expect(ctx.suspend).toHaveBeenCalledOnce()
    engine.mix('home', 30, 50)
    await Promise.resolve()
    expect(ctx.resume).toHaveBeenCalledOnce()
    expect(factory).toHaveBeenCalledOnce()
    engine.dispose()
    expect(vi.getTimerCount()).toBe(0)
    expect(ctx.close).toHaveBeenCalledOnce()
    expect(ctx.onstatechange).toBeNull()
  })
  it('gracefully supports a browser without audio', () => {
    const report = vi.fn()
    const engine = createHomesteadAudio(report, () => {
      throw new Error('Unsupported')
    })
    engine.mix('home', 42, 58)
    engine.activate()
    engine.effect('win')
    expect(report).toHaveBeenCalledWith('unavailable')
    engine.dispose()
  })
})
