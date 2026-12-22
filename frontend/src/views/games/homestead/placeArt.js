import academy from '@/assets/games/homestead/growth/ACADEMY.webp'
import orchards from '@/assets/games/homestead/places-orchards.webp'
import waters from '@/assets/games/homestead/places-waters.webp'
import pastures from '@/assets/games/homestead/places-pastures.webp'
import journeys from '@/assets/games/homestead/places-journeys.webp'
import battlefields from '@/assets/games/homestead/places-battlefields.webp'
import homesteads from '@/assets/games/homestead/places-homesteads.webp'
import courtyards from '@/assets/games/homestead/places-courtyards.webp'

// Codes follow the artwork from left to right, then top to bottom.
// prettier-ignore
const sheets = [
  [academy, ['ACADEMY']],
  [orchards, [
    'ZONE_WOOD_T1', 'ZONE_WOOD_T2', 'ZONE_WOOD_T3', 'ZONE_WOOD_T4',
    'ZONE_WOOD_T5', 'ZONE_WOOD_T6', 'ZONE_WOOD_T7', 'ZONE_WOOD_T8',
    'ZONE_WOOD_T9', 'ZONE_FORAGE_T1', 'ZONE_FORAGE_T2', 'ZONE_FORAGE_T3',
    'ZONE_FORAGE_T4', 'ZONE_FORAGE_T5', 'ZONE_FORAGE_T6', 'ZONE_FORAGE_T7',
  ]],
  [waters, [
    'ZONE_FORAGE_T8', 'ZONE_FORAGE_T9', 'ZONE_FISHING_T1', 'ZONE_FISHING_T2',
    'ZONE_FISHING_T3', 'ZONE_FISHING_T4', 'ZONE_FISHING_T5', 'ZONE_FISHING_T6',
    'ZONE_FISHING_T7', 'ZONE_FISHING_T8', 'ZONE_FISHING_T9', 'ZONE_STONE_T1',
    'ZONE_STONE_T2', 'ZONE_STONE_T3', 'ZONE_STONE_T4', 'ZONE_STONE_T5',
  ]],
  [pastures, [
    'ZONE_STONE_T6', 'ZONE_STONE_T7', 'ZONE_STONE_T8', 'ZONE_STONE_T9',
    'ZONE_RANCH_T1', 'ZONE_RANCH_T2', 'ZONE_RANCH_T3', 'ZONE_RANCH_T4',
    'ZONE_RANCH_T5', 'ZONE_RANCH_T6', 'ZONE_RANCH_T7', 'ZONE_RANCH_T8',
    'ZONE_RANCH_T9', 'ZONE_FARM_T1', 'ZONE_FARM_T2', 'ZONE_FARM_T3',
  ]],
  [journeys, [
    'ZONE_FARM_T4', 'ZONE_FARM_T5', 'ZONE_FARM_T6', 'ZONE_FARM_T7',
    'ZONE_FARM_T8', 'ZONE_FARM_T9', 'HILL_PATH', 'CREEK_VALLEY',
    'PINE_RIDGE', 'MIST_CLIFF', 'OLD_MINE', 'SNOW_RIDGE',
    'BAMBOO_HOLLOW', 'SECRET_REALM', 'FROST_CAVE', 'SKY_PEAK',
  ]],
  [battlefields, [
    'HUNT_1', 'HUNT_4', 'HUNT_7', 'WARD_1',
    'WARD_4', 'WARD_7', 'EXORCISE_1', 'EXORCISE_4',
    'EXORCISE_7', 'HUNT_1_DEEP', 'HUNT_4_DEEP', 'HUNT_7_DEEP',
    'WARD_1_DEEP', 'WARD_4_DEEP', 'WARD_7_DEEP', 'EXORCISE_1_DEEP',
  ]],
  [homesteads, [
    'EXORCISE_4_DEEP', 'EXORCISE_7_DEEP', 'LUMBER_YARD', 'HERB_SHED',
    'FISH_POND', 'STONE_SHOP', 'BARN', 'THRESHING_FLOOR',
    'STOVE_HOUSE', 'WINE_CELLAR', 'DAIRY_HOUSE', 'DYE_WORKS',
    'WORKSHOP', 'GRANARY', 'DRYING_YARD', 'WELL',
  ]],
  [courtyards, [
    'HUNTING_LODGE', 'WATCHTOWER', 'ALTAR', 'ALCHEMY_LAB',
    'SMITHY', 'SALVAGE_SHED', 'TASK_DESK', 'VITALITY',
    'QI', 'SPIRIT', 'ATTACK', 'MELEE',
    'RANGED', 'MAGIC',
  ]],
]

export const placeArt = Object.create(null)
for (const [src, codes] of sheets) {
  codes.forEach((code, index) => {
    const x = ((index % 4) * 100) / 3
    const y = (Math.floor(index / 4) * 100) / 3
    placeArt[code] = { src, position: `${x}% ${y}%` }
  })
}
