import { describe, expect, it } from 'vitest'
import { MORNING_SCENES } from '@/utils/morning'
import { pickMorningBackdrop, weatherBackdrop, pickVista } from './backdrops'

describe('weather window backdrops', () => {
  it.each(MORNING_SCENES)('has distinct day and night pictures for %s', (condition) => {
    const day = weatherBackdrop(condition, false)
    const night = weatherBackdrop(condition, true)
    expect(day).toBeTruthy()
    expect(night).toBeTruthy()
    expect(day).not.toBe(night)
  })

  it('keeps the window stable while the morning overlay alternates', () => {
    const first = pickMorningBackdrop('rain', false)
    const windowPhoto = weatherBackdrop('rain', false)
    const second = pickMorningBackdrop('rain', false)
    expect(second).not.toBe(first)
    expect([first, second]).toContain(windowPhoto)
    expect(weatherBackdrop('rain', false)).toBe(windowPhoto)
    expect(pickMorningBackdrop('rain', false)).toBe(first)
  })
})

describe('morning vistas', () => {
  it.each(MORNING_SCENES)('resolves %s in all light periods', (condition) => {
    for (const hour of [6, 11, 17, 21]) expect(pickVista(condition, hour === 21, hour)).toBeTruthy()
  })
  it('keeps dusk, snow and night coherent', () => {
    expect(pickVista('cloud', false, 17)).toContain('coast.webp')
    expect(pickVista('snow', false, 10)).toContain('alpine.webp')
    expect(pickVista('snow', true, 21)).toContain('city.webp')
    expect(pickVista('clear', true, 22)).toContain('beacon.webp')
  })
  it('rotates compatible daylight views', () => {
    expect(pickVista('clear', false, 10)).not.toBe(pickVista('clear', false, 10))
  })
})
