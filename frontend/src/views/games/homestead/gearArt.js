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

export const gearArt = new Map()

function registerSheet(sheet, rows) {
  rows.forEach((row, y) => {
    row.forEach((code, x) => {
      gearArt.set(code, { backgroundImage: `url('${sheet}')`, backgroundPosition: `${(x * 100) / 3}% ${(y * 100) / 3}%` })
    })
  })
}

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
