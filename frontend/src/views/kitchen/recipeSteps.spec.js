import { describe, expect, it, vi, afterEach } from 'vitest'
import { effectScope } from 'vue'
import { asIngredient, clockText, recipeRows, recipeStep, savedSteps } from './recipeSteps'
import { useCookingTimer } from './useCookingTimer'

describe('recipe steps across clients', () => {
  it('round trips a recording with no text, a legacy photo, and independent amounts', () => {
    const audio = '/files/recipes/7/123_abc.m4a'
    const raw = JSON.stringify([
      { order: 1, image_url: '/files/dish.jpg' },
      { audio_url: audio },
      { heat: 'MEDIUM', timer_seconds: 90, ingredients: [{ name: '油', quantity: 1, unit: '勺' }] },
      { content: '  ' },
      {},
      { timer_seconds: 30 },
    ])
    const loaded = recipeRows(raw).map(recipeStep)
    const saved = JSON.parse(savedSteps(loaded))
    expect(saved).toHaveLength(4)
    expect(saved[0]).toMatchObject({ order: 1, image_url: '/files/dish.jpg' })
    expect(saved[1]).toMatchObject({ audio_url: audio, content: '' })
    expect(saved[2]).toMatchObject({ heat: 'MEDIUM', timer_seconds: 90, ingredients: [{ name: '油', quantity: '1', unit: '勺' }] })
    expect(saved[3].timer_seconds).toBe(30)
    const before = { name: '盐', quantity: 0, unit: '克' }
    expect(asIngredient(before).quantity).toBe('0')
    expect(before.quantity).toBe(0)
  })
  it('ignores malformed data and keeps a recipe readable', () => {
    for (const raw of [null, 'null', '{', '{}', '[null,1,"abc"]']) expect(recipeRows(raw)).toEqual([])
    expect(recipeStep({ heat: 'unknown', timer_seconds: 86400, ingredients: {} })).toMatchObject({
      heat: '',
      timer_seconds: 0,
      ingredients: [],
    })
    expect(clockText(60)).toBe('01:00')
    expect(clockText(3661)).toBe('01:01:01')
  })
})

describe('step timer', () => {
  afterEach(() => {
    vi.useRealTimers()
  })
  it('keeps its owner after moving, supports pause, and catches up after sleep', () => {
    vi.useFakeTimers()
    const scope = effectScope()
    const timer = scope.run(() => useCookingTimer())
    timer.toggle(2, 90)
    vi.advanceTimersByTime(6000)
    expect(timer.left.value).toBe(84)
    timer.toggle(3, 10)
    vi.advanceTimersByTime(5000)
    expect(timer.left.value).toBe(84)
    timer.toggle(3, 10)
    expect(timer.owner.value).toBe(2)
    vi.setSystemTime(Date.now() + 85000)
    timer.tick()
    expect(timer.left.value).toBe(0)
    expect(timer.finished.value).toBe(true)
    timer.reset()
    expect(timer.owner.value).toBe(-1)
    timer.toggle(3, 10)
    scope.stop()
    expect(vi.getTimerCount()).toBe(0)
  })
})
