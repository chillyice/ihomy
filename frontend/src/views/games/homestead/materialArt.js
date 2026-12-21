import riverRewards from '@/assets/games/homestead/river-rewards.svg'
import routeBooks from '@/assets/games/homestead/materials-routes.svg'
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
import hearth from '@/assets/games/homestead/materials-hearth.webp'
import pantry from '@/assets/games/homestead/materials-pantry.webp'
import teaTable from '@/assets/games/homestead/materials-tea-table.webp'
import wineCellar from '@/assets/games/homestead/materials-wine-cellar.webp'
import huntingLodge from '@/assets/games/homestead/materials-hunting-lodge.webp'
import nightWatch from '@/assets/games/homestead/materials-night-watch.webp'
import workyard from '@/assets/games/homestead/materials-workyard.webp'
import joinery from '@/assets/games/homestead/materials-joinery.webp'
import apothecary from '@/assets/games/homestead/materials-apothecary.webp'
import relics from '@/assets/games/homestead/materials-relics.webp'
import heirlooms from '@/assets/games/homestead/materials-heirlooms.webp'
import treasures from '@/assets/games/homestead/materials-treasures.webp'
import tradeTokens from '@/assets/games/homestead/materials-trade-tokens.webp'
import foundryTreasures from '@/assets/games/homestead/materials-foundry-treasures.webp'
import keepsakes from '@/assets/games/homestead/materials-keepsakes.webp'
import trailSupplies from '@/assets/games/homestead/materials-trail-supplies.webp'
import wildLoot from '@/assets/games/homestead/wild-loot.webp'
import summitGifts from '@/assets/games/homestead/materials-summit-gifts.webp'
import masterWorks from '@/assets/games/homestead/materials-master-works.webp'
import silkRoad from '@/assets/games/homestead/materials-silk-road.webp'
import guides from '@/assets/games/homestead/materials-guides.webp'
import netKitchen from '@/assets/games/homestead/materials-net-kitchen.webp'
import millKitchen from '@/assets/games/homestead/materials-mill-kitchen.webp'
import pastureKitchen from '@/assets/games/homestead/materials-pasture-kitchen.webp'
import fieldKits from '@/assets/games/homestead/materials-field-kits.webp'
import workshopCharms from '@/assets/games/homestead/materials-workshop-charms.webp'
import travellersCharms from '@/assets/games/homestead/materials-travellers-charms.webp'
import martialLibrary from '@/assets/games/homestead/materials-martial-library.webp'
import spiritLibrary from '@/assets/games/homestead/materials-spirit-library.webp'
import warriorLibrary from '@/assets/games/homestead/materials-warrior-library.webp'

import skillEssences from '@/assets/games/homestead/materials-skill-essences.webp'
import cutGems from '@/assets/games/homestead/materials-cut-gems.webp'
import wardGemsAndEssences from '@/assets/games/homestead/materials-ward-gems-and-essences.webp'

// Each line matches one row of the painted 4 × 4 sheet.
// prettier-ignore
const sheets = [
  [routeBooks, [
    'BOOK_MELEE_NEEDLE', 'BOOK_MELEE_CRESCENT', 'BOOK_WARD_RAMPART', 'BOOK_MELEE_QUAKE',
    'BOOK_HUNT_LONGBOW', 'BOOK_HUNT_VOLLEY', 'BOOK_HUNT_RICOCHET', 'BOOK_EXORCISE_GOLD',
    'BOOK_EXORCISE_BLOOM', 'BOOK_EXORCISE_TIDE', 'BOOK_EXORCISE_FLARE', 'BOOK_EXORCISE_ROCK',
  ]],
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
  [hearth, [
    'RICE_MEAL', 'FISH_SOUP', 'MUSHROOM_STEW', 'HONEY_FRUIT',
    'HERBAL_FEAST', 'BUDDHA_JUMP', 'EIGHT_TREASURE', 'IMPERIAL_DISH',
    'IMMORTAL_BANQUET', 'FIELD_RATION', 'HERBAL_MEAL', 'NINE_TREASURE_STEW',
    'FEAST_OF_VALOR', 'AGED_CHEESE', 'CREAM_CAKE', 'SHRIMP_FLOSS',
  ]],
  [pantry, [
    'ROCKFISH_STRIPS', 'SILVER_FISH_CRISPS', 'STURGEON_FLOSS', 'KOI_JELLY',
    'SMOKED_EEL', 'SHARK_WAFERS', 'CURED_DRAGON_ROE', 'MILLET_CRACKER',
    'BUCKWHEAT_CAKE', 'RICE_CAKE', 'SESAME_CRISPS', 'PEACH_RICE_CAKE',
    'SCALLION_CAKE', 'CLAM_SOUP', 'GINGER_FISH', 'PLUM_STEW',
  ]],
  [teaTable, [
    'YAK_YOGURT', 'PERILLA_PRAWNS', 'GHEE_CANDY', 'RED_BEAN_RATION',
    'LOTUS_PORRIDGE', 'MARE_CHEESE', 'DATE_STEW', 'JADE_PUDDING',
    'PEACH_DESSERT', 'MINT_DEW', 'SPRING_BREW', 'AGED_WINE',
    'GINSENG_BREW', 'HUA_DIAO', 'NU_ER_HONG', 'DRAGON_BREW',
  ]],
  [wineCellar, [
    'IMMORTAL_BREW', 'BRAVE_WINE', 'FIRE_BREW', 'MILK_TEA',
    'BUTTER_TEA', 'BARLEY_TEA', 'SESAME_SOUP', 'HOP_ALE',
    'GINGER_ALE', 'PLUM_WINE', 'HERB_ALE', 'LOTUS_WINE',
    'DATE_LIQUEUR', 'PEACH_SPIRIT',
  ]],
  [huntingLodge, [
    'RABBIT_FUR', 'PHEASANT_FEATHER', 'DEER_ANTLER', 'WOLF_FANG',
    'BEAR_GALL', 'TIGER_BONE', 'LEOPARD_HIDE', 'JIAO_SINEW',
    'DRAGON_SCALE', 'NIGHT_DEW', 'LAMP_FLOWER', 'WATCH_TALISMAN',
    'BRONZE_BELL', 'CINNABAR', 'PEACH_NAIL', 'SOUL_NAIL',
  ]],
  [nightWatch, [
    'QILIN_LAMP', 'ETERNAL_WICK', 'TALISMAN_ASH', 'YIN_JADE',
    'DEMON_CRYSTAL', 'GHOST_ORCHID', 'SOUL_FIRE', 'DEMON_SEAL',
    'PURE_LOTUS', 'MOONSTONE', 'NINE_NETHER_PEARL', 'DIVINE_EDGE',
    'MYRIAD_STEEL', 'WOOD_SCRAP', 'OLD_NAIL', 'RAG_SCRAP',
  ]],
  [workyard, [
    'BROKEN_STRING', 'COPPER_DROSS', 'PARTS_CRATE', 'COPPER_INGOT',
    'SILVER_INGOT', 'MITHRIL_INGOT', 'STEEL_INGOT', 'TIMBER_TRUSS',
    'IRON_BRACKET', 'BERRY_MASH', 'MALT', 'TASK_CRYSTAL',
    'ARROW', 'LAMP_OIL', 'TALISMAN_PAPER', 'POTION',
  ]],
  [joinery, [
    'WOOL_CLOTH', 'PADDED_COAT', 'SILKWORM_ROBE', 'WOODEN_BASIN',
    'WOODEN_STOOL', 'STONE_MILL', 'WOODEN_BOX', 'REDWOOD_CABINET',
    'CARVED_SHELF', 'SANDALWOOD_SCREEN', 'MECHANISM_BOX', 'LU_BAN_LOCK',
    'STOP_BLEED', 'EYE_DEW', 'LIGHT_BODY', 'CALM_OINTMENT',
  ]],
  [apothecary, [
    'POISON_VENOM', 'REJUVENATE_PILL', 'BARRIER_PILL', 'NINE_TURN_PILL',
    'TAIYI_PILL', 'PHILOSOPHER_ELIXIR', 'TAIYI_GOLD', 'QUENCH_STONE',
    'FORGE_CHARM', 'FIELD_WRAP', 'WOOL_SASH', 'SILK_POUCH',
    'LATCH', 'HUNTER_HOOD', 'WOOD_GOUGE', 'TRAVEL_CAPE',
  ]],
  [relics, [
    'COLD_CHISEL', 'SADDLE_BAG', 'LAMP_STAND', 'STAR_BEARING',
    'REPAIR_STONE', 'PINE_RESIN', 'DRAGON_AMBER', 'FOUR_LEAF',
    'NINE_LEAF_GANODERMA', 'PEARL', 'NIGHT_PEARL', 'AGATE',
    'STAR_DUST', 'AMBER', 'GOLDEN_EGG', 'OLD_COIN',
  ]],
  [heirlooms, [
    'FIVE_COLOR_COTTON', 'STAR_SHARD', 'CHEF_SCROLL', 'WINE_YEAST_CRYSTAL',
    'IMMORTAL_DEW', 'MILK_GOLD', 'SNOW_MILK_CRYSTAL', 'GOLD_SILK',
    'TENCEL_COCOON', 'LU_BAN_RULER', 'HEAVEN_CRAFT_SCROLL', 'BEAST_KING_TOOTH',
    'DRAGON_SCALE_SHARD', 'ETERNAL_WICK_CORE', 'HOUSE_GUARD_BELL', 'SOUL_CALM_JADE',
  ]],
  [treasures, [
    'NINE_NETHER_HEART', 'HERB_ESSENCE', 'NINE_TURN_CINNABAR', 'TAIYI_TRUE_WATER',
    'STAR_VEIN_IRON', 'METEOR_CRYSTAL', 'HEAVEN_ESSENCE', 'MITHRIL_DUST',
    'SPIRIT_IRON_INGOT', 'ANCIENT_CORE', 'RARE_SHARD', 'FISH_MAW',
    'WHEAT_GERM_OIL', 'HUNT_SHARD_1', 'HUNT_SHARD_4', 'HUNT_SHARD_7',
  ]],
  [tradeTokens, [
    'GOODS_TALLY_1', 'GOODS_TALLY_2', 'GOODS_TALLY_3', 'GOODS_TALLY_4',
    'GOODS_TALLY_5', 'GOODS_TALLY_6', 'GOODS_TALLY_7', 'GOODS_TALLY_8',
    'GOODS_TALLY_9', 'GUILD_VOUCHER_1', 'GUILD_VOUCHER_2', 'GUILD_VOUCHER_3',
    'GUILD_VOUCHER_4', 'GUILD_VOUCHER_5', 'GUILD_VOUCHER_6', 'GUILD_VOUCHER_7',
  ]],
  [foundryTreasures, [
    'GUILD_VOUCHER_8', 'GUILD_VOUCHER_9', 'QUENCH_CRYSTAL_1', 'QUENCH_CRYSTAL_2',
    'QUENCH_CRYSTAL_3', 'QUENCH_CRYSTAL_4', 'QUENCH_CRYSTAL_5', 'QUENCH_CRYSTAL_6',
    'QUENCH_CRYSTAL_7', 'QUENCH_CRYSTAL_8', 'QUENCH_CRYSTAL_9', 'INTACT_PART_1',
    'INTACT_PART_2', 'INTACT_PART_3', 'INTACT_PART_4', 'INTACT_PART_5',
  ]],
  [keepsakes, [
    'INTACT_PART_6', 'INTACT_PART_7', 'INTACT_PART_8', 'INTACT_PART_9',
    'WARD_SHARD_1', 'WARD_SHARD_4', 'WARD_SHARD_7', 'EXORCISE_SHARD_1',
    'EXORCISE_SHARD_4', 'EXORCISE_SHARD_7',
  ]],
  [summitGifts, [
    'MILLENNIUM_EBONY', 'JADE_LOTUS', 'DRAGON_SINEW', 'SKY_PATCH_STONE',
    'QILIN_HORN_HEART', 'AUSPICIOUS_GRAIN', 'FLAVOR_CRYSTAL', 'CENTURY_WINE_HEART',
    'JADE_MILK_DEW', 'STURGEON_ROE_CRYSTAL', 'MERMAID_TEAR', 'GOLDEN_WHEAT_EAR',
    'NINE_TURN_WHEAT', 'FROST_CORE', 'PRIMORDIAL_HEAVEN', 'HEAVEN_DAMASK',
  ]],
  [masterWorks, [
    'GINKGO_CABINET', 'LINDEN_SHELF', 'SANDAL_SCREEN', 'GOLDEN_NANMU_BOX',
    'PURPLE_SANDAL_LOCK', 'MASTER_WORK_BOX', 'NANMU_SHELF', 'OPAL_CLASP',
    'GRAPHITE_SAND', 'DOLOMITE_OIL', 'OPAL_PASTE', 'FLUORITE_STEEL',
    'TOURMALINE_IRON', 'OBSIDIAN_IRON', 'TOURMALINE_STONE', 'QINGMA_PAPER',
  ]],
  [silkRoad, [
    'KOZO_SILK', 'SISAL_SHIRT', 'DRAGON_BROCADE', 'QINGMA_SILK',
    'SPIDER_GAUZE', 'ICE_SATIN', 'HEAVEN_ROBE', 'PEACOCK_THREAD',
    'JUTE_CLOTH', 'SISAL_CLOTH', 'DRAGON_HOOD', 'SPIDER_CAPE',
    'ICE_SADDLE_BAG', 'FROST_LAMP', 'PRIMORDIAL_BEARING',
  ]],
  [guides, [
    'WOOD_RARE_PRIMER', 'FORAGE_RARE_PRIMER', 'FISHING_RARE_PRIMER', 'STONE_RARE_PRIMER',
    'RANCH_RARE_PRIMER', 'FARM_RARE_PRIMER', 'COOKING_RARE_PRIMER', 'BREWING_RARE_PRIMER',
    'DAIRY_RARE_PRIMER', 'FISHERY_RARE_PRIMER', 'MILL_RARE_PRIMER', 'SEWING_RARE_PRIMER',
    'JUJUBE_STRIP', 'CYPRESS_ROD', 'NANMU_BEAM', 'GINKGO_BOARD',
  ]],
  [netKitchen, [
    'CRUCIAN_PASTE', 'CRUCIAN_FLOSS', 'MANDARIN_FILLET', 'MANDARIN_STRIPS',
    'BLACK_CARP_SAUCE', 'BLACK_CARP_CRISPS', 'COD_DRIED', 'COD_FLOSS',
    'BUTTERFLIED_SEA_BASS', 'SEA_BASS_JELLY', 'CURED_TUNA', 'SMOKED_TUNA',
    'SAILFISH_FLAKES', 'SAILFISH_WAFERS', 'SPIRIT_EEL_ROE', 'CURED_SPIRIT_ROE',
  ]],
  [millKitchen, [
    'OAT_FLOUR', 'OAT_CRISP', 'SORGHUM_FLOUR', 'SORGHUM_CRACKER',
    'JOB_EARS_GRITS', 'JOB_EARS_TEA', 'GORGON_FLOUR', 'GORGON_CAKE',
    'GLUTINOUS_FLOUR', 'GLUTINOUS_BALL', 'PROSO_OIL', 'PROSO_PASTRY',
    'BLOOD_RICE_PASTE', 'BLOOD_RICE_SOUP', 'SPIRIT_RICE_FLOUR', 'SPIRIT_RICE_CAKE',
  ]],
  [pastureKitchen, [
    'SHEEP_FAT_GHEE', 'SHEEP_MILK_TEA', 'ROE_MILK_CURD', 'AGED_ROE_CHEESE',
    'REINDEER_CHEESE', 'REINDEER_CAKE', 'ALPACA_CHEESE', 'ALPACA_YOGURT',
    'CAMEL_GHEE', 'CAMEL_CANDY', 'DEER_MARROW_CURD', 'DEER_MARROW_TEA',
    'MINK_MILK_SKIN', 'MINK_MILK_ROLL', 'PHOENIX_MARROW_MILK', 'PHOENIX_JADE_JELLY',
  ]],
  [fieldKits, [
    'FLUORITE_GOUGE', 'LINDEN_BOARD', 'SANDAL_DOWEL', 'OBSIDIAN_CHISEL',
    'GOLDEN_NANMU_BOARD', 'PURPLE_SANDAL_BLANK',
  ]],
  [wildLoot, [
    'WILD_DROP_0', 'WILD_DROP_1', 'WILD_DROP_2', 'WILD_DROP_3',
    'WILD_DROP_4', 'WILD_DROP_5', 'WILD_DROP_6', 'WILD_DROP_7',
    'WILD_DROP_8', 'WILD_DROP_9', 'WILD_DROP_10', 'WILD_DROP_11',
    'WILD_DROP_12', 'WILD_DROP_13', 'WILD_DROP_14', 'WILD_DROP_15',
  ]],
  [trailSupplies, [
    'GRINDSTONE', 'GEAR_OIL', 'HEARTH_ASH', 'CONVERT_RUSH',
    'MILL_WIND_WHISTLE', 'FISHERY_SALT_JAR', 'CONVERT_TOKEN_DIE', 'TRADE_ABACUS_RULER',
    'ENHANCE_QUENCH_POWDER', 'TRADE_RUSH', 'ENHANCE_RUSH', 'SALVAGE_RUSH',
  ]],
  [workshopCharms, [
    'WOOD_RESIN_INCENSE', 'FORAGE_HERB_SACHET', 'FISHING_BAIT_BOX', 'STONE_SALT_CHARM',
    'RANCH_GRASS_SMOKE', 'FARM_CHAFF_CAKE', 'COOKING_MUSHROOM_SAUCE', 'BREWING_YEAST_SACHET',
    'DAIRY_MILK_INCENSE', 'SEWING_GOLD_NEEDLE', 'CRAFT_LUBAN_SEAL', 'HUNT_WIND_WHISTLE',
    'WARD_CALM_INCENSE', 'EXORCISE_CINNABAR_SEAL', 'ALCHEMY_SPIRIT_OINTMENT', 'SMITH_EDGE_OIL',
  ]],
  [travellersCharms, [
    'SALVAGE_DUST_POWDER', 'BATTLE_BRAVE_WINE', 'AWAKEN_INCENSE', 'CALM_INCENSE',
    'WEALTH_INCENSE', 'LUCK_INCENSE', 'IRONWALL_PASTE', 'GALE_PILL',
    'HERB_OIL', 'MINT_PASTE', 'MUSHROOM_EXTRACT', 'HONEY_BALM',
    'GINSENG_EXTRACT', 'LINGZHI_EXTRACT', 'LOTUS_BALM', 'CLOUDBERRY_OIL',
  ]],
  [martialLibrary, [
    'BOOK_COMMON_STRIKE', 'BOOK_COMMON_GALE', 'BOOK_COMMON_FURY', 'BOOK_COMMON_BULWARK',
    'BOOK_COMMON_HEAL', 'BOOK_COMMON_FOCUS', 'BOOK_HUNT_AIM', 'BOOK_HUNT_PIERCE',
    'BOOK_HUNT_POISON', 'BOOK_HUNT_SNARE', 'BOOK_HUNT_MARK', 'BOOK_HUNT_HOUND',
    'BOOK_HUNT_RAIN', 'BOOK_HUNT_KING', 'BOOK_WARD_BASH', 'BOOK_WARD_VIGIL',
  ]],
  [spiritLibrary, [
    'BOOK_WARD_RIPOSTE', 'BOOK_WARD_BLIND', 'BOOK_WARD_LANTERN', 'BOOK_WARD_ORDERS',
    'BOOK_WARD_SWEEP', 'BOOK_WARD_BASTION', 'BOOK_EXORCISE_TALISMAN', 'BOOK_EXORCISE_FIRE',
    'BOOK_EXORCISE_CALM', 'BOOK_EXORCISE_BURN', 'BOOK_EXORCISE_THUNDER', 'BOOK_EXORCISE_BREATH',
    'BOOK_EXORCISE_PURGE', 'BOOK_EXORCISE_EDICT', 'BOOK_COMMON_CLEANSE', 'BOOK_WARD_SILENCE',
  ]],
  [warriorLibrary, [
    'BOOK_EXORCISE_STUN', 'BOOK_MELEE_CLEAVE', 'BOOK_MELEE_RUPTURE', 'BOOK_MELEE_BLEED',
    'BOOK_MELEE_TRIP', 'BOOK_MELEE_TAUNT', 'BOOK_MELEE_BLADE', 'BOOK_MELEE_WHIRL',
    'BOOK_MELEE_EXECUTE', 'BOOK_PASSIVE_IRONBODY', 'BOOK_PASSIVE_KEEN', 'BOOK_PASSIVE_SWIFT',
    'BOOK_PASSIVE_CRUEL', 'BOOK_PASSIVE_BLOOD',
  ]],
  [skillEssences, [
    'ESSENCE_WOOD', 'ESSENCE_FORAGE', 'ESSENCE_FISHING', 'ESSENCE_STONE',
    'ESSENCE_RANCH', 'ESSENCE_FARM', 'ESSENCE_COOKING', 'ESSENCE_BREWING',
    'ESSENCE_DAIRY', 'ESSENCE_FISHERY', 'ESSENCE_MILL', 'ESSENCE_SEWING',
    'ESSENCE_CRAFT', 'ESSENCE_ALCHEMY', 'ESSENCE_SMITH', 'ESSENCE_SALVAGE',
  ]],
  [cutGems, [
    'GEM_XP_T1', 'GEM_XP_T2', 'GEM_XP_T3', 'GEM_XP_T4',
    'GEM_WEALTH_T1', 'GEM_WEALTH_T2', 'GEM_WEALTH_T3', 'GEM_WEALTH_T4',
    'GEM_SPEED_T1', 'GEM_SPEED_T2', 'GEM_SPEED_T3', 'GEM_SPEED_T4',
    'GEM_ATK_T1', 'GEM_ATK_T2', 'GEM_ATK_T3', 'GEM_ATK_T4',
  ]],
  [wardGemsAndEssences, [
    'GEM_DEF_T1', 'GEM_DEF_T2', 'GEM_DEF_T3', 'GEM_DEF_T4',
    'ESSENCE_CONVERT', 'ESSENCE_TRADE', 'ESSENCE_ENHANCE',
  ]],
]

export const materialArt = Object.create(null)
function materialCell(src, index) {
  const x = ((index % 4) * 100) / 3
  const y = (Math.floor(index / 4) * 100) / 3
  return { src, position: `${x}% ${y}%` }
}
for (const [src, codes] of sheets) {
  codes.forEach((code, index) => {
    materialArt[code] = materialCell(src, index)
  })
}

// 同名出行用品各阶共用一格，品阶由物品名称展示。
export const fieldArt = Object.fromEntries(
  ['WOOD', 'STONE', 'RANCH', 'FORAGE', 'FISHING', 'FARM'].map((skill, i) => [skill, materialCell(fieldKits, 6 + i)]),
)
export const starLensArt = materialCell(fieldKits, 15)
export const observationArt = Object.fromEntries(['WILD', 'CRAFT', 'TRAVEL'].map((kind, i) => [kind, materialCell(fieldKits, 12 + i)]))

;['REEDS', 'LOOM', 'KILN', 'HERON', 'STARS', 'BELL'].forEach((route, index) => {
  materialArt['RIVER_MAT_' + route] = materialCell(riverRewards, index + 6)
})
