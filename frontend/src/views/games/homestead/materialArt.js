import woodland from '@/assets/games/homestead/materials-woodland.webp'
import riverstone from '@/assets/games/homestead/materials-riverstone.webp'
import farmstead from '@/assets/games/homestead/materials-farmstead.webp'
import grove from '@/assets/games/homestead/materials-grove.webp'
import waterside from '@/assets/games/homestead/materials-waterside.webp'
import pasture from '@/assets/games/homestead/materials-pasture.webp'

// Each line matches one row of the painted 4 × 4 sheet.
// prettier-ignore
const sheets = [
  [woodland, [
    'PINE_TWIG', 'SMALL_TIMBER', 'MULBERRY_BRANCH', 'DRY_WOOD',
    'WILLOW', 'JUJUBE_WOOD', 'WILD_BERRY', 'FLAX',
    'NETTLE', 'MINT', 'COTTON', 'JUTE',
    'WOOD_PLANK', 'WOODEN_BUCKET', 'LINEN_CLOTH', 'BERRY_WINE',
  ]],
  [riverstone, [
    'STREAM_FISH', 'POND_SNAIL', 'LOACH', 'RIVER_SHRIMP',
    'RIVER_CLAM', 'CRUCIAN', 'IRON_ORE', 'PEBBLE',
    'FLINT', 'WHETSTONE', 'COAL', 'GRAPHITE',
    'SALTED_MINNOW', 'DRIED_MINNOW', 'ROUGH_GRIND', 'IRON_INGOT',
  ]],
  [farmstead, [
    'MILK', 'EGG', 'DONKEY_MILK', 'CREAM',
    'WOOL', 'SHEEP_TAIL_FAT', 'BEAN', 'SCALLION',
    'PEA', 'WHEAT', 'HOPS', 'OAT',
    'FRESH_CHEESE', 'EGG_CUSTARD', 'BEAN_MEAL', 'SOY_MILK',
  ]],
  [grove, [
    'PINE_LOG', 'BAMBOO', 'CYPRESS_WOOD', 'CAMPHOR_WOOD',
    'RATTAN', 'NANMU_WOOD', 'MUSHROOM', 'SILK_LEAF',
    'KOZO_BARK', 'WILD_HONEY', 'RAMIE', 'SISAL',
    'BAMBOO_ROD', 'CAMPHOR_BEAM', 'SILK_BOLT', 'RAMIE_CLOTH',
  ]],
  [waterside, [
    'ROCK_FISH', 'CRAYFISH', 'MANDARIN_FISH', 'SILVER_FISH',
    'RIVER_CRAB', 'BLACK_CARP', 'INKSTONE', 'BLUESTONE',
    'DOLOMITE', 'JADE_ORE', 'CLAY', 'OPAL',
    'ROCKFISH_FILLET', 'SILVER_FISH_SAUCE', 'QUENCH_OIL', 'BLADE_PASTE',
  ]],
  [pasture, [
    'EWE_MILK', 'GOOSE_EGG', 'ROE_MILK', 'BUFFALO_MILK',
    'DUCK_EGG', 'REINDEER_MILK', 'MILLET', 'GINGER',
    'SORGHUM', 'BARLEY', 'PLUM', 'JOB_EARS',
    'EWE_CURD', 'BUFFALO_CURD', 'MILLET_FLOUR', 'BARLEY_GRITS',
  ]],
]

export const materialArt = Object.create(null)
for (const [src, codes] of sheets) {
  codes.forEach((code, index) => {
    const x = ((index % 4) * 100) / 3
    const y = (Math.floor(index / 4) * 100) / 3
    materialArt[code] = { src, position: `${x}% ${y}%` }
  })
}
