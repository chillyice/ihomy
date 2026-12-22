import wallet from '@/assets/games/homestead/materials-wallet.webp'
import { fieldArt, materialArt, observationArt } from './materialArt'
import harvest from '@/assets/games/homestead/production-harvest.webp'
import outfit from '@/assets/games/homestead/production-outfit.webp'
import meals from '@/assets/games/homestead/production-meals.webp'
import brews from '@/assets/games/homestead/production-brews.webp'
import kitchen from '@/assets/games/homestead/production-kitchen.webp'
import tonics from '@/assets/games/homestead/production-tonics.webp'
import lenses from '@/assets/games/homestead/production-lenses.webp'

const production = new Map()
function register(src, codes, side = 6) {
  codes.forEach((code, index) => {
    const x = ((index % side) * 100) / (side - 1)
    const y = (Math.floor(index / side) * 100) / (side - 1)
    production.set(code, { src, position: `${x}% ${y}%`, size: `${side * 100}% ${side * 100}%` })
  })
}

// 背包货币、探险商店箱匣和任务兑换礼包。
// prettier-ignore
register(wallet, [
  'COIN', 'EXPLORE_POINTS', 'TASK_TOKEN', 'QUEST_POINTS',
  'TICKETS', 'SHELLS', 'CHEST_WOOD', 'CHEST_IRON',
  'CHEST_SECRET', 'QEX_COMMON_PACK', 'QEX_FINE_PACK', 'QEX_PACK',
], 4)

// prettier-ignore
register(harvest, [
  'M2_RANCH_T1_E', 'M2_RANCH_T1_G', 'M2_FORAGE_T1_H', 'M2_FARM_T1_L', 'M2_WOOD_T2_MAIN', 'M2_STONE_T2_MAIN',
  'M2_STONE_T2_D', 'M2_RANCH_T2_MAIN', 'M2_RANCH_T2_G', 'M2_FORAGE_T2_MAIN', 'M2_FORAGE_T2_H', 'M2_WOOD_T3_A',
  'M2_STONE_T3_MAIN', 'M2_RANCH_T3_E', 'M2_RANCH_T3_G', 'M2_FORAGE_T3_MAIN', 'M2_FORAGE_T3_H', 'M2_FARM_T3_L',
  'M2_WOOD_T4_A', 'M2_STONE_T4_MAIN', 'M2_STONE_T4_C', 'M2_RANCH_T4_E', 'M2_RANCH_T4_G', 'M2_FORAGE_T4_H',
  'M2_RANCH_T5_E', 'M2_RANCH_T5_G', 'M2_FORAGE_T5_H', 'M2_FISHING_T5_J', 'M2_FARM_T5_L', 'M2_WOOD_T6_B',
  'M2_RANCH_T6_G', 'M2_FORAGE_T6_H', 'M2_FISHING_T6_I', 'M2_WOOD_T7_MAIN', 'M2_WOOD_T7_A', 'M2_STONE_T7_D',
])

// prettier-ignore
register(outfit, [
  'M2_RANCH_T7_E', 'M2_RANCH_T7_G', 'M2_FORAGE_T7_F', 'M2_FORAGE_T7_H', 'M2_FISHING_T7_J', 'M2_FARM_T7_L',
  'M2_STONE_T8_MAIN', 'M2_RANCH_T8_E', 'M2_RANCH_T8_G', 'M2_FORAGE_T8_H', 'M2_FISHING_T8_I', 'M2_FISHING_T8_J',
  'M2_FARM_T8_L', 'M2_RANCH_T9_E', 'M2_RANCH_T9_G', 'M2_FORAGE_T9_H', 'WOOD_CARE', 'WOOD_WORK',
  'STONE_CARE', 'STONE_WORK', 'RANCH_CARE', 'RANCH_WORK', 'FORAGE_CARE', 'FORAGE_WORK',
  'FISHING_CARE', 'FISHING_WORK', 'FARM_CARE', 'FARM_WORK', 'STAR_HILLSIDE_MAP', 'STAR_WETLAND_MAP',
  'STAR_WORKSHOP_MAP', 'STAR_VEIN_MAP', 'STAR_FERRY_MAP', 'STAR_PEAK_MAP', 'ESSENCE_STARGAZING', 'ESSENCE_GEMCUTTING',
])

// prettier-ignore
register(meals, [
  'P2_FOOD_T1_BASE', 'P2_FOOD_T1_1', 'P2_FOOD_T1_2', 'P2_FOOD_T2_BASE', 'P2_FOOD_T2_1', 'P2_FOOD_T2_2',
  'P2_FOOD_T3_BASE', 'P2_FOOD_T3_1', 'P2_FOOD_T3_2', 'P2_FOOD_T4_BASE', 'P2_FOOD_T4_MIX_BASE', 'P2_FOOD_T4_1',
  'P2_FOOD_T4_2', 'P2_FOOD_T5_BASE', 'P2_FOOD_T5_MIX_BASE', 'P2_FOOD_T5_1', 'P2_FOOD_T5_2', 'P2_FOOD_T6_BASE',
  'P2_FOOD_T6_MIX_BASE', 'P2_FOOD_T6_1', 'P2_FOOD_T6_2', 'P2_FOOD_T7_BASE', 'P2_FOOD_T7_MIX_BASE', 'P2_FOOD_T7_MATURE_BASE',
  'P2_FOOD_T7_1', 'P2_FOOD_T7_2', 'P2_FOOD_T8_BASE', 'P2_FOOD_T8_MIX_BASE', 'P2_FOOD_T8_MATURE_BASE', 'P2_FOOD_T8_1',
  'P2_FOOD_T8_2', 'P2_FOOD_T9_BASE', 'P2_FOOD_T9_MIX_BASE', 'P2_FOOD_T9_MATURE_BASE', 'P2_FOOD_T9_1', 'P2_FOOD_T9_2',
])

// prettier-ignore
register(brews, [
  'P2_DRINK_T1_BASE', 'P2_DRINK_T1_1', 'P2_DRINK_T1_2', 'P2_DRINK_T2_BASE', 'P2_DRINK_T2_1', 'P2_DRINK_T2_2',
  'P2_DRINK_T3_BASE', 'P2_DRINK_T3_1', 'P2_DRINK_T3_2', 'P2_DRINK_T4_BASE', 'P2_DRINK_T4_MIX_BASE', 'P2_DRINK_T4_1',
  'P2_DRINK_T4_2', 'P2_DRINK_T5_BASE', 'P2_DRINK_T5_MIX_BASE', 'P2_DRINK_T5_1', 'P2_DRINK_T5_2', 'P2_DRINK_T6_BASE',
  'P2_DRINK_T6_MIX_BASE', 'P2_DRINK_T6_1', 'P2_DRINK_T6_2', 'P2_DRINK_T7_BASE', 'P2_DRINK_T7_MIX_BASE', 'P2_DRINK_T7_MATURE_BASE',
  'P2_DRINK_T7_1', 'P2_DRINK_T7_2', 'P2_DRINK_T8_BASE', 'P2_DRINK_T8_MIX_BASE', 'P2_DRINK_T8_MATURE_BASE', 'P2_DRINK_T8_1',
  'P2_DRINK_T8_2', 'P2_DRINK_T9_BASE', 'P2_DRINK_T9_MIX_BASE', 'P2_DRINK_T9_MATURE_BASE', 'P2_DRINK_T9_1', 'P2_DRINK_T9_2',
])

const tiers = (key) => Array.from({ length: 9 }, (_, i) => key.replace('{tier}', i + 1))
register(lenses, tiers('POLISHED_LENS_T{tier}'), 3)
// 每组九阶，依次为奶汤、丰收、巧作、寻珍、开料、百工、回灵、养神。
register(kitchen, [
  ...tiers('P2_FOOD_T{tier}_5'),
  ...tiers('P2_FOOD_T{tier}_3'),
  ...tiers('P2_FOOD_T{tier}_4'),
  ...tiers('P2_DRINK_T{tier}_3'),
])
register(
  tonics,
  [4, 5, 6, 7].flatMap((kind) => tiers('P2_DRINK_T{tier}_' + kind)),
)

export function itemArt(code) {
  if (typeof code !== 'string' || !code) return undefined
  if (materialArt[code]) return materialArt[code]
  if (code.startsWith('STAR_') && code.endsWith('_LOG')) return observationArt[code.split('_')[1]]
  // 同一种补给只随阶位提升效果，保留统一的物品形象。
  const supply = /^P2_([A-Z]+)_T[1-9]_(CARE|WORK|FIELD)_ITEM$/.exec(code)
  if (supply) return supply[2] === 'FIELD' ? fieldArt[supply[1]] : production.get(supply[1] + '_' + supply[2])
  return production.get(code)
}
