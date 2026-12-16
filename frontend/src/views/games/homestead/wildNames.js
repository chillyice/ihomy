import { pickName } from '@/utils/games/homestead'

export function wildLabel(index, code, locale) {
  const match = /^WILD_([0-3])_([AB])(_TREK)?$/.exec(code)
  if (!match) return ''
  const route = index?.find((row) => row.id === Number(match[1]))
  return route ? `${pickName(route, locale)} · ${match[2]}${match[3] ? (locale === 'en' ? ' · Trek' : ' · 远行') : ''}` : ''
}

export function wildMonster(index, code, locale) {
  const match = /^WILD_(\d+)$/.exec(code)
  if (!match) return ''
  const id = Number(match[1])
  const route = index?.find((row) => row.id === Math.floor(id / 4))
  const foe = route?.foes.find((row) => row.id === id)
  return foe ? pickName(foe, locale) : ''
}
