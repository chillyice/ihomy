import woodland from '@/assets/games/homestead/materials-woodland.webp'
import riverstone from '@/assets/games/homestead/materials-riverstone.webp'
import farmstead from '@/assets/games/homestead/materials-farmstead.webp'
import grove from '@/assets/games/homestead/materials-grove.webp'
import waterside from '@/assets/games/homestead/materials-waterside.webp'
import pasture from '@/assets/games/homestead/materials-pasture.webp'
import highwood from '@/assets/games/homestead/materials-highwood.webp'
import deepwater from '@/assets/games/homestead/materials-deepwater.webp'
import uplands from '@/assets/games/homestead/materials-uplands.webp'
import canopy from '@/assets/games/homestead/materials-canopy.webp'
import ocean from '@/assets/games/homestead/materials-ocean.webp'
import meadows from '@/assets/games/homestead/materials-meadows.webp'
import summit from '@/assets/games/homestead/materials-summit.webp'
import granary from '@/assets/games/homestead/materials-granary.webp'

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
  [highwood, [
    'REDWOOD', 'ELM', 'GINKGO_WOOD', 'SUNKEN_WOOD',
    'FIR', 'BASSWOOD', 'GINSENG', 'DRAGON_GRASS',
    'DRAGON_BEARD', 'DENDROBIUM', 'KUDZU', 'QINGMA',
    'REDWOOD_VENEER', 'FIR_PANEL', 'BROCADE', 'SHU_BROCADE',
  ]],
  [deepwater, [
    'STURGEON', 'LAKE_PRAWN', 'COD', 'KOI',
    'WHITEBAIT', 'SEA_BASS', 'QUARTZ', 'COPPER_ORE',
    'FLUORITE', 'INK_JADE', 'TIN_ORE', 'TOURMALINE',
    'CURED_STURGEON', 'KOI_BROTH', 'STAR_STEEL', 'DARK_IRON',
  ]],
  [uplands, [
    'YAK_MILK', 'CASHMERE', 'ALPACA_MILK', 'CAMEL_MILK',
    'CAMEL_WOOL', 'CAMEL_FAT', 'BUCKWHEAT', 'PERILLA',
    'GORGON_NUT', 'RICE', 'RED_BEAN', 'GLUTINOUS_RICE',
    'CASHMERE_CHEESE', 'GHEE', 'BUCKWHEAT_FLOUR', 'RICE_FLOUR',
  ]],
  [canopy, [
    'AGARWOOD', 'BOXWOOD', 'SANDALWOOD', 'BOXWOOD_DOWEL',
    'BLACK_EBONY', 'LACQUER_WOOD', 'GOLDEN_NANMU', 'LACQUER_BOARD',
    'LINGZHI', 'WILD_COCOON', 'SPIDER_SILK', 'MERMAID_SILK',
    'SNOW_LOTUS', 'KAPOK', 'ICE_SILK', 'DRAGON_SATIN',
  ]],
  [ocean, [
    'EEL', 'MUSSEL', 'TUNA', 'BUTTERFLIED_EEL',
    'SHARK', 'SQUID', 'SAILFISH', 'SHARK_FLAKES',
    'METEOR_IRON', 'EMERY', 'OBSIDIAN', 'COLD_IRON',
    'STAR_CORE_STONE', 'MICA', 'FROST_JADE', 'METEOR_CORE',
  ]],
  [meadows, [
    'DEER_MILK', 'MUSK', 'DEER_MARROW', 'DEER_CURD',
    'MARE_MILK', 'FERRET_DOWN', 'MINK_MILK', 'MILK_SKIN',
    'SESAME', 'LOTUS_SEED', 'PROSO_MILLET', 'SESAME_OIL',
    'BLACK_SESAME', 'RED_DATE', 'BLOOD_RICE', 'SESAME_PASTE',
  ]],
  [summit, [
    'IRON_BIRCH', 'ROSEWOOD', 'PURPLE_SANDAL', 'ROSEWOOD_BLOCK',
    'CLOUDBERRY', 'LOTUS_FIBER', 'NINE_HEAVEN_SILK', 'LOTUS_SILK',
    'DRAGON_FISH', 'CORAL_CRAB', 'SPIRIT_EEL', 'DRAGON_ROE',
    'TUNGSTEN_ORE', 'CRYSTAL_SAND', 'PRIMORDIAL_STONE', 'HEAVEN_STONE',
  ]],
  [granary, [
    'QILIN_MILK', 'QILIN_HORN', 'PHOENIX_MARROW', 'JADE_MILK',
    'COLD_RICE', 'IMMORTAL_PEACH', 'SPIRIT_RICE', 'FINE_RICE_FLOUR',
    'WILLOW_STRIP', 'COTTON_CLOTH', 'SHRIMP_PASTE', 'IRON_SAND',
    'BUTTER', 'WHEAT_FLOUR',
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
