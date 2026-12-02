import woodland from '@/assets/games/homestead/materials-woodland.webp'
import riverstone from '@/assets/games/homestead/materials-riverstone.webp'
import farmstead from '@/assets/games/homestead/materials-farmstead.webp'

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
]

export const materialArt = Object.create(null)
for (const [src, codes] of sheets) {
  codes.forEach((code, index) => {
    const x = ((index % 4) * 100) / 3
    const y = (Math.floor(index / 4) * 100) / 3
    materialArt[code] = { src, position: `${x}% ${y}%` }
  })
}
