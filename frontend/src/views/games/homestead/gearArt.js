import gatheringWear from '@/assets/games/homestead/gear-craft-gathering.webp'
import tradeWear from '@/assets/games/homestead/gear-craft-trades.webp'
import domesticWear from '@/assets/games/homestead/gear-craft-domestic.webp'
import artisanWear from '@/assets/games/homestead/gear-craft-artisan.webp'
import craftPatterns from '@/assets/games/homestead/gear-craft-patterns.webp'
import riverRewards from '@/assets/games/homestead/river-rewards.svg'
import arsenal from '@/assets/games/homestead/gear-arsenal.svg'
import collection01 from '@/assets/games/homestead/gear-final-01.webp'
import collection02 from '@/assets/games/homestead/gear-final-02.webp'
import collection03 from '@/assets/games/homestead/gear-final-03.webp'
import collection04 from '@/assets/games/homestead/gear-final-04.webp'
import collection05 from '@/assets/games/homestead/gear-final-05.webp'
import collection06 from '@/assets/games/homestead/gear-final-06.webp'
import collection07 from '@/assets/games/homestead/gear-final-07.webp'
import collection08 from '@/assets/games/homestead/gear-final-08.webp'
import collection09 from '@/assets/games/homestead/gear-final-09.webp'
import collection10 from '@/assets/games/homestead/gear-final-10.webp'
import collection11 from '@/assets/games/homestead/gear-final-11.webp'
import collection12 from '@/assets/games/homestead/gear-final-12.webp'
import collection13 from '@/assets/games/homestead/gear-final-13.webp'
import collection14 from '@/assets/games/homestead/gear-final-14.webp'
import collection15 from '@/assets/games/homestead/gear-final-15.webp'
import collection16 from '@/assets/games/homestead/gear-final-16.webp'
import collection17 from '@/assets/games/homestead/gear-final-17.webp'
import collection18 from '@/assets/games/homestead/gear-final-18.webp'
import collection19 from '@/assets/games/homestead/gear-final-19.webp'
import collection20 from '@/assets/games/homestead/gear-final-20.webp'
import collection21 from '@/assets/games/homestead/gear-final-21.webp'
import collection22 from '@/assets/games/homestead/gear-final-22.webp'
import collection23 from '@/assets/games/homestead/gear-final-23.webp'
import collection24 from '@/assets/games/homestead/gear-final-24.webp'
import collection25 from '@/assets/games/homestead/gear-final-25.webp'
import martialHeirlooms from '@/assets/games/homestead/gear-martial-heirlooms.webp'
import mysticHeirlooms from '@/assets/games/homestead/gear-mystic-heirlooms.webp'
import hunterJewels from '@/assets/games/homestead/gear-hunter-jewels.webp'
import guardJewels from '@/assets/games/homestead/gear-guard-jewels.webp'
import wristCopper from '@/assets/games/homestead/gear-wrist-copper.webp'
import wristCelestial from '@/assets/games/homestead/gear-wrist-celestial.webp'
import ringsSilver from '@/assets/games/homestead/gear-rings-silver.webp'
import ringsCelestial from '@/assets/games/homestead/gear-rings-celestial.webp'
import charmSilver from '@/assets/games/homestead/gear-charm-silver.webp'
import charmArmory from '@/assets/games/homestead/gear-charm-armory.webp'
import shoulderHigh from '@/assets/games/homestead/gear-shoulder-high.webp'
import handsLow from '@/assets/games/homestead/gear-hands-low.webp'
import handsHigh from '@/assets/games/homestead/gear-hands-high.webp'
import waistLow from '@/assets/games/homestead/gear-waist-low.webp'
import waistHigh from '@/assets/games/homestead/gear-waist-high.webp'
import feetLow from '@/assets/games/homestead/gear-feet-low.webp'
import feetHigh from '@/assets/games/homestead/gear-feet-high.webp'
import cloakLow from '@/assets/games/homestead/gear-cloak-low.webp'
import cloakHigh from '@/assets/games/homestead/gear-cloak-high.webp'
import neckLow from '@/assets/games/homestead/gear-neck-low.webp'
import watchHeadwear from '@/assets/games/homestead/gear-watch-headwear.webp'
import celestialHeadwear from '@/assets/games/homestead/gear-celestial-headwear.webp'
import watchCoats from '@/assets/games/homestead/gear-watch-coats.webp'
import celestialCoats from '@/assets/games/homestead/gear-celestial-coats.webp'
import watchPauldrons from '@/assets/games/homestead/gear-watch-pauldrons.webp'
import watermill from '@/assets/games/homestead/gear-watermill.webp'
import hearthcraft from '@/assets/games/homestead/gear-hearthcraft.webp'
import tradecraft from '@/assets/games/homestead/gear-tradecraft.webp'
import masterwork from '@/assets/games/homestead/gear-masterwork.webp'
import rangedRelics from '@/assets/games/homestead/gear-ranged-relics.webp'
import tools from '@/assets/games/homestead/gear-tools.webp'
import workwear from '@/assets/games/homestead/gear-workwear.webp'
import travellers from '@/assets/games/homestead/gear-travellers.webp'
import guildwear from '@/assets/games/homestead/gear-guildwear.webp'
import fieldgear from '@/assets/games/homestead/gear-fieldgear.webp'
import trailGear from '@/assets/games/homestead/trail-gear.webp'
import wildGear from '@/assets/games/homestead/wild-gear.webp'

export const gearArt = new Map()

// 同名奖励装改为图样制作后带有 R_ 前缀，继续使用原画格。
export function gearArtwork(code) {
  if (code === 'R_FLOW_PENDANT') return gearArt.get('ALL_THINGS_FLOW_PENDANT')
  return gearArt.get(code) || (code?.startsWith('R_') ? gearArt.get(code.slice(2)) : undefined)
}

function registerSheet(sheet, rows, columns = 4, height = 4) {
  rows.forEach((row, y) => {
    row.forEach((code, x) => {
      gearArt.set(code, {
        backgroundImage: `url('${sheet}')`,
        backgroundPosition: `${(x * 100) / (columns - 1)}% ${(y * 100) / (height - 1)}%`,
        backgroundSize: `${columns * 100}% ${height * 100}%`,
      })
    })
  })
}

// 行对应工种，列按 HomesteadCrafting.WORKWEAR_TIERS 排列。
function registerWorkwear(sheet, skills) {
  registerSheet(
    sheet,
    skills.map((skill) => [1, 4, 7, 9].map((tier) => `WORK_${skill}_${tier}`)),
  )
}
registerWorkwear(gatheringWear, ['WOOD', 'FORAGE', 'FISHING', 'STONE'])
registerWorkwear(tradeWear, ['RANCH', 'FARM', 'CRAFT', 'SMITH'])
registerWorkwear(domesticWear, ['SEWING', 'COOKING', 'BREWING', 'ALCHEMY'])
registerWorkwear(artisanWear, ['TRADE', 'ENHANCE', 'STARGAZING', 'GEMCUTTING'])
registerSheet(craftPatterns, [
  ['BLADE_OPEN', 'BLADE_GUARD', 'BLADE_FOLD'],
  ['REEL_FAST', 'WATER_GUARD', 'WATER_WRAP'],
])

registerSheet(riverRewards, [
  ['RIVER_REEDS', 'RIVER_LOOM', 'RIVER_KILN', 'RIVER_HERON'],
  ['RIVER_STARS', 'RIVER_BELL'],
])
registerSheet(
  wildGear,
  Array.from({ length: 4 }, (_, row) => Array.from({ length: 4 }, (_, column) => `WILD_GEAR_${row * 4 + column}`)),
)
const trailTrades = ['WOOD', 'STONE', 'RANCH', 'FORAGE', 'FISHING', 'FARM']
registerSheet(
  trailGear,
  ['A', 'B', 'PAIR'].map((part) => trailTrades.map((trade) => `TRAIL_${trade}_${part}`)),
  6,
  3,
)

registerSheet(tools, [
  ['T_WOOD', 'T_FORAGE', 'T_FISHING', 'T_STONE'],
  ['T_RANCH', 'T_FARM', 'T_COOKING', 'T_BREWING'],
  ['T_DAIRY', 'T_SEWING', 'T_CRAFT', 'T_ALCHEMY'],
  ['T_SMITH', 'T_SALVAGE', 'T_CONVERT', 'T_TRADE'],
])

registerSheet(workwear, [
  ['T_ENHANCE', 'T_FISHERY', 'T_MILL', 'OFF_GATHER'],
  ['OFF_PROCESS', 'OFF_SERVICE', 'STRAW_HAT', 'HERB_HAT'],
  ['EMBROIDERED_HOOD', 'CLOTH_APRON', 'LEATHER_APRON', 'BROCADE_ROBE'],
  ['LINEN_SLEEVES', 'CRAFTSMAN_GLOVES', 'SILVER_BRACERS', 'CLOTH_SHOES'],
])

registerSheet(travellers, [
  ['TRAVEL_BOOTS', 'CLOUD_SHOES', 'PINE_CHARM', 'AMBER_PENDANT'],
  ['STAR_BELL', 'FISH_BONE_NECKLACE', 'PEARL_NECKLACE', 'DEEPSEA_PENDANT'],
  ['PEBBLE_PADS', 'STONE_MANTLE', 'JADE_PAULDRON', 'WOOL_CLOAK'],
  ['CASHMERE_CLOAK', 'BROCADE_GREATCLOAK', 'WOOD_BRACELET', 'CHISEL_BRACER'],
])

registerSheet(guildwear, [
  ['CAMPHOR_WRISTRAP', 'STRAW_ROPE_BELT', 'BARREL_BELT', 'GINSENG_GIRDLE'],
  ['CHEESE_RING', 'BUTTER_RING', 'CREAM_SIGNET', 'TIDE_AMULET'],
  ['QUARRY_GUARD', 'SHEPHERD_CLOAK', 'GRAIN_WRISTBAND', 'BREWER_BELT'],
  ['HERD_RING', 'FOREST_CROWN', 'HUNTER_VEST', 'THORN_GLOVES'],
])

registerSheet(fieldgear, [
  ['MOSS_SANDALS', 'SPIRIT_BELL', 'LUNCHBOX', 'WATER_SKIN'],
  ['TASK_BADGE', 'TASK_BANNER', 'TASK_BRACER', 'STONE_KNIFE'],
  ['IRON_SWORD', 'STEEL_SWORD', 'STAR_SABRE', 'APPRENTICE_THRUST'],
  ['APPRENTICE_BASH', 'APPRENTICE_WOOD', 'APPRENTICE_BOW', 'APPRENTICE_CROSSBOW'],
])

registerSheet(watermill, [
  ['OILED_RAIN_BOOTS', 'SCALE_LEGGUARDS', 'DIVING_BOOTS', 'MERFOLK_TREADS'],
  ['TIDAL_WADERS', 'HEMP_WAIST_WRAP', 'BRAN_APRON', 'MILLSTONE_BELT'],
  ['WINDWHEEL_SASH', 'THOUSAND_TURN_GIRDLE', 'TANNER_PAULDRONS', 'IRONFILING_PAULDRONS'],
  ['QUENCH_PAULDRONS', 'HUNDRED_FORGE_PAULDRONS', 'FORGEHEARTH_MANTLE', 'HERB_CLOTH'],
])

registerSheet(hearthcraft, [
  ['CINNABAR_HEADSCARF', 'CLOUD_PATTERN_CROWN', 'NINE_TURN_LOTUS_CROWN', 'PURPLE_GOLD_CROWN'],
  ['ROUGH_CLOTH_GLOVES', 'COPPER_FINGER_GUARDS', 'DECONSTRUCT_GAUNTLETS', 'MYRIAD_SALVAGE_GLOVES'],
  ['PICKED_RELIC_GAUNTLETS', 'WOODEN_CHIPS', 'COPPER_COIN_STRING', 'SWAP_JADE_TABLET'],
  ['COSMOS_SWAP_PENDANT', 'ALL_THINGS_FLOW_PENDANT', 'COPPER_BEAD_RING', 'SILVER_SCALE_RING'],
])

registerSheet(tradecraft, [
  ['GOLD_ABACUS_RING', 'TREASURE_RUYI_RING', 'MIDAS_RING', 'LEATHER_BRACER'],
  ['FLAME_PATTERN_BAND', 'QUENCH_BRACERS', 'UNDYING_HEARTH_BRACERS', 'HEAVEN_CRAFT_ARMGUARD'],
  ['WOODCUTTER_VEST', 'TRAIL_TUNIC', 'KITCHEN_CLOTH', 'CHEF_TOQUE'],
  ['GRAIN_RING', 'HARVEST_RING', 'LOTUS_SILK_HOOD', 'MERMAID_SILK_COAT'],
])

registerSheet(masterwork, [
  ['STAR_THREAD_GLOVES', 'DRAGONSCALE_BOOTS', 'BOXWOOD_TOKEN', 'ASTRAL_PENDANT'],
  ['COLD_IRON_GUARDS', 'LOTUS_WEAVE_MANTLE', 'ROSEWOOD_CUFF', 'BROCADE_SASH'],
  ['CELESTIAL_SIGNET', 'G_BOW_13', 'G_BOW_25', 'G_BOW_50'],
  ['G_BOW_62', 'G_BOW_88', 'G_CROSSBOW_13', 'G_CROSSBOW_25'],
])

registerSheet(rangedRelics, [
  ['G_CROSSBOW_50', 'G_CROSSBOW_62', 'G_CROSSBOW_88', 'G_THROW_13'],
  ['G_THROW_25', 'G_THROW_50', 'G_THROW_62', 'G_THROW_88'],
  ['G_FIRE_13', 'G_FIRE_25', 'G_FIRE_50', 'G_FIRE_62'],
  ['G_FIRE_88', 'G_WOOD_25', 'G_WOOD_50', 'G_WOOD_62'],
])

registerSheet(watchHeadwear, [
  ['G_HEAD_MELEE_1', 'G_HEAD_RANGED_1', 'G_HEAD_MAGIC_1', 'G_HEAD_COMMON_13'],
  ['G_HEAD_MELEE_13', 'G_HEAD_RANGED_13', 'G_HEAD_MAGIC_13', 'G_HEAD_COMMON_25'],
  ['G_HEAD_MELEE_25', 'G_HEAD_RANGED_25', 'G_HEAD_MAGIC_25', 'G_HEAD_MELEE_37'],
  ['G_HEAD_RANGED_37', 'G_HEAD_MAGIC_37', 'G_HEAD_COMMON_50', 'G_HEAD_MELEE_50'],
])

registerSheet(celestialHeadwear, [
  ['G_HEAD_RANGED_50', 'G_HEAD_MAGIC_50', 'G_HEAD_COMMON_62', 'G_HEAD_MELEE_62'],
  ['G_HEAD_RANGED_62', 'G_HEAD_MAGIC_62', 'G_HEAD_MELEE_75', 'G_HEAD_RANGED_75'],
  ['G_HEAD_MAGIC_75', 'G_HEAD_COMMON_88', 'G_HEAD_MELEE_88', 'G_HEAD_RANGED_88'],
  ['G_HEAD_MAGIC_88', 'G_HEAD_MELEE_100', 'G_HEAD_RANGED_100', 'G_HEAD_MAGIC_100'],
])

registerSheet(watchCoats, [
  ['G_BODY_MELEE_1', 'G_BODY_RANGED_1', 'G_BODY_MAGIC_1', 'G_BODY_COMMON_13'],
  ['G_BODY_MELEE_13', 'G_BODY_RANGED_13', 'G_BODY_MAGIC_13', 'G_BODY_COMMON_25'],
  ['G_BODY_MELEE_25', 'G_BODY_RANGED_25', 'G_BODY_MAGIC_25', 'G_BODY_MELEE_37'],
  ['G_BODY_RANGED_37', 'G_BODY_MAGIC_37', 'G_BODY_COMMON_50', 'G_BODY_MELEE_50'],
])

registerSheet(celestialCoats, [
  ['G_BODY_RANGED_50', 'G_BODY_MAGIC_50', 'G_BODY_COMMON_62', 'G_BODY_MELEE_62'],
  ['G_BODY_RANGED_62', 'G_BODY_MAGIC_62', 'G_BODY_MELEE_75', 'G_BODY_RANGED_75'],
  ['G_BODY_MAGIC_75', 'G_BODY_COMMON_88', 'G_BODY_MELEE_88', 'G_BODY_RANGED_88'],
  ['G_BODY_MAGIC_88', 'G_BODY_MELEE_100', 'G_BODY_RANGED_100', 'G_BODY_MAGIC_100'],
])

registerSheet(watchPauldrons, [
  ['G_SHOULDER_MELEE_1', 'G_SHOULDER_RANGED_1', 'G_SHOULDER_MAGIC_1', 'G_SHOULDER_COMMON_13'],
  ['G_SHOULDER_MELEE_13', 'G_SHOULDER_RANGED_13', 'G_SHOULDER_MAGIC_13', 'G_SHOULDER_COMMON_25'],
  ['G_SHOULDER_MELEE_25', 'G_SHOULDER_RANGED_25', 'G_SHOULDER_MAGIC_25', 'G_SHOULDER_MELEE_37'],
  ['G_SHOULDER_RANGED_37', 'G_SHOULDER_MAGIC_37', 'G_SHOULDER_COMMON_50', 'G_SHOULDER_MELEE_50'],
])

registerSheet(shoulderHigh, [
  ['G_SHOULDER_RANGED_50', 'G_SHOULDER_MAGIC_50', 'G_SHOULDER_COMMON_62', 'G_SHOULDER_MELEE_62'],
  ['G_SHOULDER_RANGED_62', 'G_SHOULDER_MAGIC_62', 'G_SHOULDER_MELEE_75', 'G_SHOULDER_RANGED_75'],
  ['G_SHOULDER_MAGIC_75', 'G_SHOULDER_COMMON_88', 'G_SHOULDER_MELEE_88', 'G_SHOULDER_RANGED_88'],
  ['G_SHOULDER_MAGIC_88', 'G_SHOULDER_MELEE_100', 'G_SHOULDER_RANGED_100', 'G_SHOULDER_MAGIC_100'],
])

registerSheet(handsLow, [
  ['G_HANDS_MELEE_1', 'G_HANDS_RANGED_1', 'G_HANDS_MAGIC_1', 'G_HANDS_COMMON_13'],
  ['G_HANDS_MELEE_13', 'G_HANDS_RANGED_13', 'G_HANDS_MAGIC_13', 'G_HANDS_COMMON_25'],
  ['G_HANDS_MELEE_25', 'G_HANDS_RANGED_25', 'G_HANDS_MAGIC_25', 'G_HANDS_MELEE_37'],
  ['G_HANDS_RANGED_37', 'G_HANDS_MAGIC_37', 'G_HANDS_COMMON_50', 'G_HANDS_MELEE_50'],
])

registerSheet(handsHigh, [
  ['G_HANDS_RANGED_50', 'G_HANDS_MAGIC_50', 'G_HANDS_COMMON_62', 'G_HANDS_MELEE_62'],
  ['G_HANDS_RANGED_62', 'G_HANDS_MAGIC_62', 'G_HANDS_MELEE_75', 'G_HANDS_RANGED_75'],
  ['G_HANDS_MAGIC_75', 'G_HANDS_COMMON_88', 'G_HANDS_MELEE_88', 'G_HANDS_RANGED_88'],
  ['G_HANDS_MAGIC_88', 'G_HANDS_MELEE_100', 'G_HANDS_RANGED_100', 'G_HANDS_MAGIC_100'],
])

registerSheet(waistLow, [
  ['G_WAIST_MELEE_1', 'G_WAIST_RANGED_1', 'G_WAIST_MAGIC_1', 'G_WAIST_COMMON_13'],
  ['G_WAIST_MELEE_13', 'G_WAIST_RANGED_13', 'G_WAIST_MAGIC_13', 'G_WAIST_COMMON_25'],
  ['G_WAIST_MELEE_25', 'G_WAIST_RANGED_25', 'G_WAIST_MAGIC_25', 'G_WAIST_MELEE_37'],
  ['G_WAIST_RANGED_37', 'G_WAIST_MAGIC_37', 'G_WAIST_COMMON_50', 'G_WAIST_MELEE_50'],
])

registerSheet(waistHigh, [
  ['G_WAIST_RANGED_50', 'G_WAIST_MAGIC_50', 'G_WAIST_COMMON_62', 'G_WAIST_MELEE_62'],
  ['G_WAIST_RANGED_62', 'G_WAIST_MAGIC_62', 'G_WAIST_MELEE_75', 'G_WAIST_RANGED_75'],
  ['G_WAIST_MAGIC_75', 'G_WAIST_COMMON_88', 'G_WAIST_MELEE_88', 'G_WAIST_RANGED_88'],
  ['G_WAIST_MAGIC_88', 'G_WAIST_MELEE_100', 'G_WAIST_RANGED_100', 'G_WAIST_MAGIC_100'],
])

registerSheet(feetLow, [
  ['G_FEET_MELEE_1', 'G_FEET_RANGED_1', 'G_FEET_MAGIC_1', 'G_FEET_COMMON_13'],
  ['G_FEET_MELEE_13', 'G_FEET_RANGED_13', 'G_FEET_MAGIC_13', 'G_FEET_COMMON_25'],
  ['G_FEET_MELEE_25', 'G_FEET_RANGED_25', 'G_FEET_MAGIC_25', 'G_FEET_MELEE_37'],
  ['G_FEET_RANGED_37', 'G_FEET_MAGIC_37', 'G_FEET_COMMON_50', 'G_FEET_MELEE_50'],
])

registerSheet(feetHigh, [
  ['G_FEET_RANGED_50', 'G_FEET_MAGIC_50', 'G_FEET_COMMON_62', 'G_FEET_MELEE_62'],
  ['G_FEET_RANGED_62', 'G_FEET_MAGIC_62', 'G_FEET_MELEE_75', 'G_FEET_RANGED_75'],
  ['G_FEET_MAGIC_75', 'G_FEET_COMMON_88', 'G_FEET_MELEE_88', 'G_FEET_RANGED_88'],
  ['G_FEET_MAGIC_88', 'G_FEET_MELEE_100', 'G_FEET_RANGED_100', 'G_FEET_MAGIC_100'],
])

registerSheet(cloakLow, [
  ['G_CLOAK_MELEE_1', 'G_CLOAK_RANGED_1', 'G_CLOAK_MAGIC_1', 'G_CLOAK_COMMON_13'],
  ['G_CLOAK_MELEE_13', 'G_CLOAK_RANGED_13', 'G_CLOAK_MAGIC_13', 'G_CLOAK_COMMON_25'],
  ['G_CLOAK_MELEE_25', 'G_CLOAK_RANGED_25', 'G_CLOAK_MAGIC_25', 'G_CLOAK_MELEE_37'],
  ['G_CLOAK_RANGED_37', 'G_CLOAK_MAGIC_37', 'G_CLOAK_COMMON_50', 'G_CLOAK_MELEE_50'],
])

registerSheet(cloakHigh, [
  ['G_CLOAK_RANGED_50', 'G_CLOAK_MAGIC_50', 'G_CLOAK_COMMON_62', 'G_CLOAK_MELEE_62'],
  ['G_CLOAK_RANGED_62', 'G_CLOAK_MAGIC_62', 'G_CLOAK_MELEE_75', 'G_CLOAK_RANGED_75'],
  ['G_CLOAK_MAGIC_75', 'G_CLOAK_COMMON_88', 'G_CLOAK_MELEE_88', 'G_CLOAK_RANGED_88'],
  ['G_CLOAK_MAGIC_88', 'G_CLOAK_MELEE_100', 'G_CLOAK_RANGED_100', 'G_CLOAK_MAGIC_100'],
])

registerSheet(neckLow, [
  ['G_NECK_MELEE_1', 'G_NECK_RANGED_1', 'G_NECK_MAGIC_1', 'G_NECK_COMMON_13'],
  ['G_NECK_MELEE_13', 'G_NECK_RANGED_13', 'G_NECK_MAGIC_13', 'G_NECK_COMMON_25'],
  ['G_NECK_MELEE_25', 'G_NECK_RANGED_25', 'G_NECK_MAGIC_25', 'G_NECK_MELEE_37'],
  ['G_NECK_RANGED_37', 'G_NECK_MAGIC_37', 'G_NECK_COMMON_50', 'G_NECK_MELEE_50'],
])

registerSheet(martialHeirlooms, [
  ['HONED_THRUST', 'MASTER_THRUST', 'HEIRLOOM_THRUST', 'HONED_BASH'],
  ['MASTER_BASH', 'HEIRLOOM_BASH', 'HONED_SLASH', 'MASTER_SLASH'],
  ['HEIRLOOM_SLASH', 'APPRENTICE_METAL', 'HONED_METAL', 'MASTER_METAL'],
  ['HEIRLOOM_METAL', 'HONED_WOOD', 'MASTER_WOOD', 'HEIRLOOM_WOOD'],
])

registerSheet(mysticHeirlooms, [
  ['APPRENTICE_WATER', 'HONED_WATER', 'MASTER_WATER', 'HEIRLOOM_WATER'],
  ['APPRENTICE_FIRE', 'HONED_FIRE', 'MASTER_FIRE', 'HEIRLOOM_FIRE'],
  ['APPRENTICE_EARTH', 'HONED_EARTH', 'MASTER_EARTH', 'HEIRLOOM_EARTH'],
  ['HONED_BOW', 'MASTER_BOW', 'HEIRLOOM_BOW', 'HONED_CROSSBOW'],
])

registerSheet(hunterJewels, [
  ['MASTER_CROSSBOW', 'HEIRLOOM_CROSSBOW', 'APPRENTICE_THROW', 'HONED_THROW'],
  ['MASTER_THROW', 'HEIRLOOM_THROW', 'G_NECK_RANGED_50', 'G_NECK_MAGIC_50'],
  ['G_NECK_COMMON_62', 'G_NECK_MELEE_62', 'G_NECK_RANGED_62', 'G_NECK_MAGIC_62'],
  ['G_NECK_MELEE_75', 'G_NECK_RANGED_75', 'G_NECK_MAGIC_75', 'G_NECK_COMMON_88'],
])

registerSheet(guardJewels, [
  ['G_NECK_MELEE_88', 'G_NECK_RANGED_88', 'G_NECK_MAGIC_88', 'G_NECK_MELEE_100'],
  ['G_NECK_RANGED_100', 'G_NECK_MAGIC_100', 'G_WRIST_MELEE_1', 'G_WRIST_RANGED_1'],
  ['G_WRIST_MAGIC_1', 'G_WRIST_COMMON_13', 'G_WRIST_MELEE_13', 'G_WRIST_RANGED_13'],
  ['G_WRIST_MAGIC_13', 'G_WRIST_COMMON_25', 'G_WRIST_MELEE_25', 'G_WRIST_RANGED_25'],
])

registerSheet(wristCopper, [
  ['G_WRIST_MAGIC_25', 'G_WRIST_MELEE_37', 'G_WRIST_RANGED_37', 'G_WRIST_MAGIC_37'],
  ['G_WRIST_COMMON_50', 'G_WRIST_MELEE_50', 'G_WRIST_RANGED_50', 'G_WRIST_MAGIC_50'],
  ['G_WRIST_COMMON_62', 'G_WRIST_MELEE_62', 'G_WRIST_RANGED_62', 'G_WRIST_MAGIC_62'],
  ['G_WRIST_MELEE_75', 'G_WRIST_RANGED_75', 'G_WRIST_MAGIC_75', 'G_WRIST_COMMON_88'],
])

registerSheet(wristCelestial, [
  ['G_WRIST_MELEE_88', 'G_WRIST_RANGED_88', 'G_WRIST_MAGIC_88', 'G_WRIST_MELEE_100'],
  ['G_WRIST_RANGED_100', 'G_WRIST_MAGIC_100', 'G_RING_MELEE_1', 'G_RING_RANGED_1'],
  ['G_RING_MAGIC_1', 'G_RING_COMMON_13', 'G_RING_MELEE_13', 'G_RING_RANGED_13'],
  ['G_RING_MAGIC_13', 'G_RING_COMMON_25', 'G_RING_MELEE_25', 'G_RING_RANGED_25'],
])

registerSheet(ringsSilver, [
  ['G_RING_MAGIC_25', 'G_RING_MELEE_37', 'G_RING_RANGED_37', 'G_RING_MAGIC_37'],
  ['G_RING_COMMON_50', 'G_RING_MELEE_50', 'G_RING_RANGED_50', 'G_RING_MAGIC_50'],
  ['G_RING_COMMON_62', 'G_RING_MELEE_62', 'G_RING_RANGED_62', 'G_RING_MAGIC_62'],
  ['G_RING_MELEE_75', 'G_RING_RANGED_75', 'G_RING_MAGIC_75', 'G_RING_COMMON_88'],
])

registerSheet(ringsCelestial, [
  ['G_RING_MELEE_88', 'G_RING_RANGED_88', 'G_RING_MAGIC_88', 'G_RING_MELEE_100'],
  ['G_RING_RANGED_100', 'G_RING_MAGIC_100', 'G_CHARM_MELEE_1', 'G_CHARM_RANGED_1'],
  ['G_CHARM_MAGIC_1', 'G_CHARM_COMMON_13', 'G_CHARM_MELEE_13', 'G_CHARM_RANGED_13'],
  ['G_CHARM_MAGIC_13', 'G_CHARM_COMMON_25', 'G_CHARM_MELEE_25', 'G_CHARM_RANGED_25'],
])

registerSheet(charmSilver, [
  ['G_CHARM_MAGIC_25', 'G_CHARM_MELEE_37', 'G_CHARM_RANGED_37', 'G_CHARM_MAGIC_37'],
  ['G_CHARM_COMMON_50', 'G_CHARM_MELEE_50', 'G_CHARM_RANGED_50', 'G_CHARM_MAGIC_50'],
  ['G_CHARM_COMMON_62', 'G_CHARM_MELEE_62', 'G_CHARM_RANGED_62', 'G_CHARM_MAGIC_62'],
  ['G_CHARM_MELEE_75', 'G_CHARM_RANGED_75', 'G_CHARM_MAGIC_75', 'G_CHARM_COMMON_88'],
])

registerSheet(charmArmory, [
  ['G_CHARM_MELEE_88', 'G_CHARM_RANGED_88', 'G_CHARM_MAGIC_88', 'G_CHARM_MELEE_100'],
  ['G_CHARM_RANGED_100', 'G_CHARM_MAGIC_100', 'G_THRUST_13', 'G_THRUST_25'],
  ['G_THRUST_50', 'G_THRUST_62', 'G_THRUST_88', 'G_BASH_13'],
  ['G_BASH_25', 'G_BASH_50', 'G_BASH_62', 'G_BASH_88'],
])

registerSheet(collection01, [
  ['G_SLASH_25', 'G_SLASH_50', 'G_SLASH_62', 'G_SLASH_88'],
  ['G_METAL_13', 'G_METAL_25', 'G_METAL_50', 'G_METAL_62'],
  ['G_METAL_88', 'G_WOOD_13', 'G_WOOD_88', 'G_WATER_13'],
  ['G_WATER_25', 'G_WATER_50', 'G_WATER_62', 'G_WATER_88'],
])

registerSheet(collection02, [
  ['G_EARTH_13', 'G_EARTH_25', 'G_EARTH_50', 'G_EARTH_62'],
  ['G_EARTH_88', 'G_HEAD_COMMON_13_ALT', 'G_HEAD_MELEE_13_ALT', 'G_HEAD_RANGED_13_ALT'],
  ['G_HEAD_MAGIC_13_ALT', 'G_HEAD_COMMON_25_ALT', 'G_HEAD_MELEE_25_ALT', 'G_HEAD_RANGED_25_ALT'],
  ['G_HEAD_MAGIC_25_ALT', 'G_HEAD_MELEE_37_ALT', 'G_HEAD_RANGED_37_ALT', 'G_HEAD_MAGIC_37_ALT'],
])

registerSheet(collection03, [
  ['G_HEAD_COMMON_50_ALT', 'G_HEAD_MELEE_50_ALT', 'G_HEAD_RANGED_50_ALT', 'G_HEAD_MAGIC_50_ALT'],
  ['G_HEAD_COMMON_62_ALT', 'G_HEAD_MELEE_62_ALT', 'G_HEAD_RANGED_62_ALT', 'G_HEAD_MAGIC_62_ALT'],
  ['G_HEAD_MELEE_75_ALT', 'G_HEAD_RANGED_75_ALT', 'G_HEAD_MAGIC_75_ALT', 'G_HEAD_COMMON_88_ALT'],
  ['G_HEAD_MELEE_88_ALT', 'G_HEAD_RANGED_88_ALT', 'G_HEAD_MAGIC_88_ALT', 'G_HEAD_MELEE_100_ALT'],
])

registerSheet(collection04, [
  ['G_HEAD_RANGED_100_ALT', 'G_HEAD_MAGIC_100_ALT', 'G_BODY_COMMON_13_ALT', 'G_BODY_MELEE_13_ALT'],
  ['G_BODY_RANGED_13_ALT', 'G_BODY_MAGIC_13_ALT', 'G_BODY_COMMON_25_ALT', 'G_BODY_MELEE_25_ALT'],
  ['G_BODY_RANGED_25_ALT', 'G_BODY_MAGIC_25_ALT', 'G_BODY_MELEE_37_ALT', 'G_BODY_RANGED_37_ALT'],
  ['G_BODY_MAGIC_37_ALT', 'G_BODY_COMMON_50_ALT', 'G_BODY_MELEE_50_ALT', 'G_BODY_RANGED_50_ALT'],
])

registerSheet(collection05, [
  ['G_BODY_MAGIC_50_ALT', 'G_BODY_COMMON_62_ALT', 'G_BODY_MELEE_62_ALT', 'G_BODY_RANGED_62_ALT'],
  ['G_BODY_MAGIC_62_ALT', 'G_BODY_MELEE_75_ALT', 'G_BODY_RANGED_75_ALT', 'G_BODY_MAGIC_75_ALT'],
  ['G_BODY_COMMON_88_ALT', 'G_BODY_MELEE_88_ALT', 'G_BODY_RANGED_88_ALT', 'G_BODY_MAGIC_88_ALT'],
  ['G_BODY_MELEE_100_ALT', 'G_BODY_RANGED_100_ALT', 'G_BODY_MAGIC_100_ALT', 'G_SHOULDER_COMMON_13_ALT'],
])

registerSheet(collection06, [
  ['G_SHOULDER_MELEE_13_ALT', 'G_SHOULDER_RANGED_13_ALT', 'G_SHOULDER_MAGIC_13_ALT', 'G_SHOULDER_COMMON_25_ALT'],
  ['G_SHOULDER_MELEE_25_ALT', 'G_SHOULDER_RANGED_25_ALT', 'G_SHOULDER_MAGIC_25_ALT', 'G_SHOULDER_MELEE_37_ALT'],
  ['G_SHOULDER_RANGED_37_ALT', 'G_SHOULDER_MAGIC_37_ALT', 'G_SHOULDER_COMMON_50_ALT', 'G_SHOULDER_MELEE_50_ALT'],
  ['G_SHOULDER_RANGED_50_ALT', 'G_SHOULDER_MAGIC_50_ALT', 'G_SHOULDER_COMMON_62_ALT', 'G_SHOULDER_MELEE_62_ALT'],
])

registerSheet(collection07, [
  ['G_SHOULDER_RANGED_62_ALT', 'G_SHOULDER_MAGIC_62_ALT', 'G_SHOULDER_MELEE_75_ALT', 'G_SHOULDER_RANGED_75_ALT'],
  ['G_SHOULDER_MAGIC_75_ALT', 'G_SHOULDER_COMMON_88_ALT', 'G_SHOULDER_MELEE_88_ALT', 'G_SHOULDER_RANGED_88_ALT'],
  ['G_SHOULDER_MAGIC_88_ALT', 'G_SHOULDER_MELEE_100_ALT', 'G_SHOULDER_RANGED_100_ALT', 'G_SHOULDER_MAGIC_100_ALT'],
  ['G_HANDS_COMMON_13_ALT', 'G_HANDS_MELEE_13_ALT', 'G_HANDS_RANGED_13_ALT', 'G_HANDS_MAGIC_13_ALT'],
])

registerSheet(collection08, [
  ['G_HANDS_COMMON_25_ALT', 'G_HANDS_MELEE_25_ALT', 'G_HANDS_RANGED_25_ALT', 'G_HANDS_MAGIC_25_ALT'],
  ['G_HANDS_MELEE_37_ALT', 'G_HANDS_RANGED_37_ALT', 'G_HANDS_MAGIC_37_ALT', 'G_HANDS_COMMON_50_ALT'],
  ['G_HANDS_MELEE_50_ALT', 'G_HANDS_RANGED_50_ALT', 'G_HANDS_MAGIC_50_ALT', 'G_HANDS_COMMON_62_ALT'],
  ['G_HANDS_MELEE_62_ALT', 'G_HANDS_RANGED_62_ALT', 'G_HANDS_MAGIC_62_ALT', 'G_HANDS_MELEE_75_ALT'],
])

registerSheet(collection09, [
  ['G_HANDS_RANGED_75_ALT', 'G_HANDS_MAGIC_75_ALT', 'G_HANDS_COMMON_88_ALT', 'G_HANDS_MELEE_88_ALT'],
  ['G_HANDS_RANGED_88_ALT', 'G_HANDS_MAGIC_88_ALT', 'G_HANDS_MELEE_100_ALT', 'G_HANDS_RANGED_100_ALT'],
  ['G_HANDS_MAGIC_100_ALT', 'G_WAIST_COMMON_13_ALT', 'G_WAIST_MELEE_13_ALT', 'G_WAIST_RANGED_13_ALT'],
  ['G_WAIST_MAGIC_13_ALT', 'G_WAIST_COMMON_25_ALT', 'G_WAIST_MELEE_25_ALT', 'G_WAIST_RANGED_25_ALT'],
])

registerSheet(collection10, [
  ['G_WAIST_MAGIC_25_ALT', 'G_WAIST_MELEE_37_ALT', 'G_WAIST_RANGED_37_ALT', 'G_WAIST_MAGIC_37_ALT'],
  ['G_WAIST_COMMON_50_ALT', 'G_WAIST_MELEE_50_ALT', 'G_WAIST_RANGED_50_ALT', 'G_WAIST_MAGIC_50_ALT'],
  ['G_WAIST_COMMON_62_ALT', 'G_WAIST_MELEE_62_ALT', 'G_WAIST_RANGED_62_ALT', 'G_WAIST_MAGIC_62_ALT'],
  ['G_WAIST_MELEE_75_ALT', 'G_WAIST_RANGED_75_ALT', 'G_WAIST_MAGIC_75_ALT', 'G_WAIST_COMMON_88_ALT'],
])

registerSheet(collection11, [
  ['G_WAIST_MELEE_88_ALT', 'G_WAIST_RANGED_88_ALT', 'G_WAIST_MAGIC_88_ALT', 'G_WAIST_MELEE_100_ALT'],
  ['G_WAIST_RANGED_100_ALT', 'G_WAIST_MAGIC_100_ALT', 'G_FEET_COMMON_13_ALT', 'G_FEET_MELEE_13_ALT'],
  ['G_FEET_RANGED_13_ALT', 'G_FEET_MAGIC_13_ALT', 'G_FEET_COMMON_25_ALT', 'G_FEET_MELEE_25_ALT'],
  ['G_FEET_RANGED_25_ALT', 'G_FEET_MAGIC_25_ALT', 'G_FEET_MELEE_37_ALT', 'G_FEET_RANGED_37_ALT'],
])

registerSheet(collection12, [
  ['G_FEET_MAGIC_37_ALT', 'G_FEET_COMMON_50_ALT', 'G_FEET_MELEE_50_ALT', 'G_FEET_RANGED_50_ALT'],
  ['G_FEET_MAGIC_50_ALT', 'G_FEET_COMMON_62_ALT', 'G_FEET_MELEE_62_ALT', 'G_FEET_RANGED_62_ALT'],
  ['G_FEET_MAGIC_62_ALT', 'G_FEET_MELEE_75_ALT', 'G_FEET_RANGED_75_ALT', 'G_FEET_MAGIC_75_ALT'],
  ['G_FEET_COMMON_88_ALT', 'G_FEET_MELEE_88_ALT', 'G_FEET_RANGED_88_ALT', 'G_FEET_MAGIC_88_ALT'],
])

registerSheet(collection13, [
  ['G_FEET_MELEE_100_ALT', 'G_FEET_RANGED_100_ALT', 'G_FEET_MAGIC_100_ALT', 'G_CLOAK_COMMON_13_ALT'],
  ['G_CLOAK_MELEE_13_ALT', 'G_CLOAK_RANGED_13_ALT', 'G_CLOAK_MAGIC_13_ALT', 'G_CLOAK_COMMON_25_ALT'],
  ['G_CLOAK_MELEE_25_ALT', 'G_CLOAK_RANGED_25_ALT', 'G_CLOAK_MAGIC_25_ALT', 'G_CLOAK_MELEE_37_ALT'],
  ['G_CLOAK_RANGED_37_ALT', 'G_CLOAK_MAGIC_37_ALT', 'G_CLOAK_COMMON_50_ALT', 'G_CLOAK_MELEE_50_ALT'],
])

registerSheet(collection14, [
  ['G_CLOAK_RANGED_50_ALT', 'G_CLOAK_MAGIC_50_ALT', 'G_CLOAK_COMMON_62_ALT', 'G_CLOAK_MELEE_62_ALT'],
  ['G_CLOAK_RANGED_62_ALT', 'G_CLOAK_MAGIC_62_ALT', 'G_CLOAK_MELEE_75_ALT', 'G_CLOAK_RANGED_75_ALT'],
  ['G_CLOAK_MAGIC_75_ALT', 'G_CLOAK_COMMON_88_ALT', 'G_CLOAK_MELEE_88_ALT', 'G_CLOAK_RANGED_88_ALT'],
  ['G_CLOAK_MAGIC_88_ALT', 'G_CLOAK_MELEE_100_ALT', 'G_CLOAK_RANGED_100_ALT', 'G_CLOAK_MAGIC_100_ALT'],
])

registerSheet(collection15, [
  ['G_NECK_COMMON_13_ALT', 'G_NECK_MELEE_13_ALT', 'G_NECK_RANGED_13_ALT', 'G_NECK_MAGIC_13_ALT'],
  ['G_NECK_COMMON_25_ALT', 'G_NECK_MELEE_25_ALT', 'G_NECK_RANGED_25_ALT', 'G_NECK_MAGIC_25_ALT'],
  ['G_NECK_MELEE_37_ALT', 'G_NECK_RANGED_37_ALT', 'G_NECK_MAGIC_37_ALT', 'G_NECK_COMMON_50_ALT'],
  ['G_NECK_MELEE_50_ALT', 'G_NECK_RANGED_50_ALT', 'G_NECK_MAGIC_50_ALT', 'G_NECK_COMMON_62_ALT'],
])

registerSheet(collection16, [
  ['G_NECK_MELEE_62_ALT', 'G_NECK_RANGED_62_ALT', 'G_NECK_MAGIC_62_ALT', 'G_NECK_MELEE_75_ALT'],
  ['G_NECK_RANGED_75_ALT', 'G_NECK_MAGIC_75_ALT', 'G_NECK_COMMON_88_ALT', 'G_NECK_MELEE_88_ALT'],
  ['G_NECK_RANGED_88_ALT', 'G_NECK_MAGIC_88_ALT', 'G_NECK_MELEE_100_ALT', 'G_NECK_RANGED_100_ALT'],
  ['G_NECK_MAGIC_100_ALT', 'G_WRIST_COMMON_13_ALT', 'G_WRIST_MELEE_13_ALT', 'G_WRIST_RANGED_13_ALT'],
])

registerSheet(collection17, [
  ['G_WRIST_MAGIC_13_ALT', 'G_WRIST_COMMON_25_ALT', 'G_WRIST_MELEE_25_ALT', 'G_WRIST_RANGED_25_ALT'],
  ['G_WRIST_MAGIC_25_ALT', 'G_WRIST_MELEE_37_ALT', 'G_WRIST_RANGED_37_ALT', 'G_WRIST_MAGIC_37_ALT'],
  ['G_WRIST_COMMON_50_ALT', 'G_WRIST_MELEE_50_ALT', 'G_WRIST_RANGED_50_ALT', 'G_WRIST_MAGIC_50_ALT'],
  ['G_WRIST_COMMON_62_ALT', 'G_WRIST_MELEE_62_ALT', 'G_WRIST_RANGED_62_ALT', 'G_WRIST_MAGIC_62_ALT'],
])

registerSheet(collection18, [
  ['G_WRIST_MELEE_75_ALT', 'G_WRIST_RANGED_75_ALT', 'G_WRIST_MAGIC_75_ALT', 'G_WRIST_COMMON_88_ALT'],
  ['G_WRIST_MELEE_88_ALT', 'G_WRIST_RANGED_88_ALT', 'G_WRIST_MAGIC_88_ALT', 'G_WRIST_MELEE_100_ALT'],
  ['G_WRIST_RANGED_100_ALT', 'G_WRIST_MAGIC_100_ALT', 'G_RING_COMMON_13_ALT', 'G_RING_MELEE_13_ALT'],
  ['G_RING_RANGED_13_ALT', 'G_RING_MAGIC_13_ALT', 'G_RING_COMMON_25_ALT', 'G_RING_MELEE_25_ALT'],
])

registerSheet(collection19, [
  ['G_RING_RANGED_25_ALT', 'G_RING_MAGIC_25_ALT', 'G_RING_MELEE_37_ALT', 'G_RING_RANGED_37_ALT'],
  ['G_RING_MAGIC_37_ALT', 'G_RING_COMMON_50_ALT', 'G_RING_MELEE_50_ALT', 'G_RING_RANGED_50_ALT'],
  ['G_RING_MAGIC_50_ALT', 'G_RING_COMMON_62_ALT', 'G_RING_MELEE_62_ALT', 'G_RING_RANGED_62_ALT'],
  ['G_RING_MAGIC_62_ALT', 'G_RING_MELEE_75_ALT', 'G_RING_RANGED_75_ALT', 'G_RING_MAGIC_75_ALT'],
])

registerSheet(collection20, [
  ['G_RING_COMMON_88_ALT', 'G_RING_MELEE_88_ALT', 'G_RING_RANGED_88_ALT', 'G_RING_MAGIC_88_ALT'],
  ['G_RING_MELEE_100_ALT', 'G_RING_RANGED_100_ALT', 'G_RING_MAGIC_100_ALT', 'G_CHARM_COMMON_13_ALT'],
  ['G_CHARM_MELEE_13_ALT', 'G_CHARM_RANGED_13_ALT', 'G_CHARM_MAGIC_13_ALT', 'G_CHARM_COMMON_25_ALT'],
  ['G_CHARM_MELEE_25_ALT', 'G_CHARM_RANGED_25_ALT', 'G_CHARM_MAGIC_25_ALT', 'G_CHARM_MELEE_37_ALT'],
])

registerSheet(collection21, [
  ['G_CHARM_RANGED_37_ALT', 'G_CHARM_MAGIC_37_ALT', 'G_CHARM_COMMON_50_ALT', 'G_CHARM_MELEE_50_ALT'],
  ['G_CHARM_RANGED_50_ALT', 'G_CHARM_MAGIC_50_ALT', 'G_CHARM_COMMON_62_ALT', 'G_CHARM_MELEE_62_ALT'],
  ['G_CHARM_RANGED_62_ALT', 'G_CHARM_MAGIC_62_ALT', 'G_CHARM_MELEE_75_ALT', 'G_CHARM_RANGED_75_ALT'],
  ['G_CHARM_MAGIC_75_ALT', 'G_CHARM_COMMON_88_ALT', 'G_CHARM_MELEE_88_ALT', 'G_CHARM_RANGED_88_ALT'],
])

registerSheet(collection22, [
  ['G_CHARM_MAGIC_88_ALT', 'G_CHARM_MELEE_100_ALT', 'G_CHARM_RANGED_100_ALT', 'G_CHARM_MAGIC_100_ALT'],
  ['G_THRUST_13_ALT', 'G_THRUST_25_ALT', 'G_THRUST_50_ALT', 'G_THRUST_62_ALT'],
  ['G_THRUST_88_ALT', 'G_BASH_13_ALT', 'G_BASH_25_ALT', 'G_BASH_50_ALT'],
  ['G_BASH_62_ALT', 'G_BASH_88_ALT', 'G_SLASH_25_ALT', 'G_SLASH_50_ALT'],
])

registerSheet(collection23, [
  ['G_SLASH_62_ALT', 'G_SLASH_88_ALT', 'G_METAL_13_ALT', 'G_METAL_25_ALT'],
  ['G_METAL_50_ALT', 'G_METAL_62_ALT', 'G_METAL_88_ALT', 'G_WOOD_13_ALT'],
  ['G_WOOD_25_ALT', 'G_WOOD_50_ALT', 'G_WOOD_62_ALT', 'G_WOOD_88_ALT'],
  ['G_WATER_13_ALT', 'G_WATER_25_ALT', 'G_WATER_50_ALT', 'G_WATER_62_ALT'],
])

registerSheet(collection24, [
  ['G_WATER_88_ALT', 'G_FIRE_13_ALT', 'G_FIRE_25_ALT', 'G_FIRE_50_ALT'],
  ['G_FIRE_62_ALT', 'G_FIRE_88_ALT', 'G_EARTH_13_ALT', 'G_EARTH_25_ALT'],
  ['G_EARTH_50_ALT', 'G_EARTH_62_ALT', 'G_EARTH_88_ALT', 'G_BOW_13_ALT'],
  ['G_BOW_25_ALT', 'G_BOW_50_ALT', 'G_BOW_62_ALT', 'G_BOW_88_ALT'],
])

registerSheet(collection25, [
  ['G_CROSSBOW_13_ALT', 'G_CROSSBOW_25_ALT', 'G_CROSSBOW_50_ALT', 'G_CROSSBOW_62_ALT'],
  ['G_CROSSBOW_88_ALT', 'G_THROW_13_ALT', 'G_THROW_25_ALT', 'G_THROW_50_ALT'],
  ['G_THROW_62_ALT', 'G_THROW_88_ALT'],
])

// 武库每行从左到右为四个等级，单手锤单列九档，沿用同一图集坐标系。
const routes = [
  'BOW_AIM',
  'BOW_VOLLEY',
  'CROSSBOW_RAPID',
  'CROSSBOW_CRIT',
  'MAUL',
  'LANCE',
  'GREATSWORD',
  'STAFF_METAL',
  'STAFF_WOOD',
  'STAFF_WATER',
  'STAFF_FIRE',
  'STAFF_EARTH',
  'PLATE',
  'RAIDER',
  'ROBE',
  'LIGHT',
  'MYSTIC',
]
const arsenalRow = (route) => [25, 50, 75, 100].map((level) => `AR_${route}_${level}`)
registerSheet(
  arsenal,
  [
    ...routes.map(arsenalRow),
    ['AR_HAMMER_1', 'AR_HAMMER_13', 'AR_HAMMER_25', 'AR_HAMMER_37'],
    ['AR_HAMMER_50', 'AR_HAMMER_62', 'AR_HAMMER_75', 'AR_HAMMER_88'],
    ['AR_HAMMER_100'],
    ...['BASTION_SHIELD', 'RICOCHET'].map(arsenalRow),
  ],
  4,
  22,
)
