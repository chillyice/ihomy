import { fieldArt, materialArt, observationArt, starLensArt } from './materialArt'

// Production variants reuse the nearest illustrated material or preparation in the same family.
const main = { WOOD: 'SMALL_TIMBER', STONE: 'IRON_ORE', RANCH: 'MILK', FORAGE: 'WILD_BERRY', FISHING: 'STREAM_FISH', FARM: 'RICE' }
const lines = {
  A: 'PINE_TWIG',
  B: 'JUJUBE_WOOD',
  C: 'FLINT',
  D: 'OPAL',
  E: 'WOOL',
  F: 'RAMIE',
  G: 'CREAM',
  H: 'MINT',
  I: 'RIVER_CLAM',
  J: 'LOACH',
  K: 'OAT',
  L: 'HOPS',
}
const supplies = {
  WOOD: { CARE: 'WOOD_PLANK', WORK: 'PINE_TWIG' },
  STONE: { CARE: 'WHETSTONE', WORK: 'ROUGH_GRIND' },
  RANCH: { CARE: 'JIAO_SINEW', WORK: 'GHEE' },
  FORAGE: { CARE: 'RATTAN', WORK: 'RAMIE' },
  FISHING: { CARE: 'GEAR_OIL', WORK: 'SILVER_FISH_SAUCE' },
  FARM: { CARE: 'SESAME_OIL', WORK: 'MALT' },
}
const meals = [
  'SCALLION_CAKE',
  'RICE_CAKE',
  'ROCKFISH_STRIPS',
  'FIELD_RATION',
  'CURED_STURGEON',
  'RICE_CAKE',
  'SMOKED_EEL',
  'SHARK_WAFERS',
  'CURED_DRAGON_ROE',
]
const drinks = ['BERRY_WINE', 'HOP_ALE', 'PLUM_WINE', 'BARLEY_TEA', 'HERB_ALE', 'HUA_DIAO', 'AGED_WINE', 'LOTUS_WINE', 'PEACH_SPIRIT']

export function itemArt(code) {
  if (typeof code !== 'string' || !code) return undefined
  if (materialArt[code]) return materialArt[code]
  const [family, skill, band, role, stage] = code.split('_')
  if (family === 'POLISHED' && skill === 'LENS') return starLensArt
  if (family === 'M2') return materialArt[role === 'MAIN' ? main[skill] : lines[role]]
  if (family === 'STAR') return band === 'MAP' ? materialArt.BOOK_WARD_ORDERS : observationArt[skill] || materialArt.WATCH_TALISMAN
  if (family === 'P2' && role === 'FIELD') return fieldArt[skill]
  if (code === 'ESSENCE_GEMCUTTING') return materialArt.ESSENCE_SMITH
  if (code === 'ESSENCE_STARGAZING') return materialArt.ESSENCE_ALCHEMY
  if (family !== 'P2') return undefined
  const tier = Number(band?.slice(1)) || 1
  if (skill === 'FOOD' || skill === 'DRINK') {
    const drink = skill === 'DRINK'
    if (role === 'BASE') return materialArt[drink ? 'BERRY_MASH' : tier === 1 ? 'BEAN_MEAL' : 'ROCKFISH_FILLET']
    if (stage === 'BASE') return materialArt[drink ? 'MALT' : 'SALTED_MINNOW']
    return materialArt[(drink ? drinks : meals)[tier - 1]]
  }
  return materialArt[supplies[skill]?.[role]]
}
