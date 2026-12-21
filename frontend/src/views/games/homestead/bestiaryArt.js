import hunt from '@/assets/games/homestead/bestiary-hunt.webp'
import ward from '@/assets/games/homestead/bestiary-ward.webp'
import spirit from '@/assets/games/homestead/bestiary-spirit.webp'
import { wildPortrait } from './wildArt'

const sheets = { hunt, ward, spirit }

// 每组四行与图集逐格对应。
// prettier-ignore
const atlas = {
  hunt: [
    'HUNT_RABBIT', 'SHOOT_PHEASANT', 'TRACK_DEER', 'FIGHT_WOLF',
    'HUNT_BEAR', 'AMBUSH_TIGER', 'CHASE_LEOPARD', 'BIND_JIAO',
    'PIERCE_CLOUD', 'SLAY_DRAGON', 'BEAST_KING', 'HUNT_RITE',
    'HUNT_BOSS_1', 'HUNT_BOSS_4', 'HUNT_BOSS_7', 'MAP_RIDGE',
  ],
  ward: [
    'NIGHT_PATROL', 'GUARD_GRANARY', 'FIGHT_MOUNTAIN_SPIRIT', 'CALM_NIGHT_CRY',
    'GUARD_VILLAGE_GATE', 'GUARD_ANCESTRAL_HALL', 'FIGHT_YAKSHA', 'WARD_HOUSE',
    'ETERNAL_LAMP', 'ETERNAL_LIGHT', 'WARD_RITE', 'TEN_THOUSAND_LIGHTS',
    'WARD_BOSS_1', 'WARD_BOSS_4', 'WARD_BOSS_7', 'MAP_DEEP',
  ],
  spirit: [
    'CLEAN_HOUSE', 'DRIVE_FRIGHT', 'BREAK_CURSE', 'CAPTURE_DEMON',
    'CALM_SOUL', 'FERRY_GHOST', 'SLAY_PHANTOM', 'SEAL_DEMON',
    'SEAL_NINE_NETHER', 'PURGE_EVIL', 'TAIYI_CLEANSE', 'LUOTIAN_RITE',
    'EXORCISE_BOSS_1', 'EXORCISE_BOSS_4', 'EXORCISE_BOSS_7', 'MAP_GROVE',
  ],
}
const patrols = {
  HUNT_PATROL_2: 'GUARD_GRANARY',
  HUNT_PATROL_3: 'FIGHT_MOUNTAIN_SPIRIT',
  HUNT_PATROL_5: 'GUARD_VILLAGE_GATE',
  HUNT_PATROL_6: 'GUARD_ANCESTRAL_HALL',
  HUNT_PATROL_9: 'ETERNAL_LIGHT',
  WARD_PATROL_2: 'DRIVE_FRIGHT',
  WARD_PATROL_3: 'BREAK_CURSE',
  WARD_PATROL_5: 'CALM_SOUL',
  WARD_PATROL_6: 'FERRY_GHOST',
  WARD_PATROL_9: 'PURGE_EVIL',
  EXORCISE_PATROL_2: 'SHOOT_PHEASANT',
  EXORCISE_PATROL_3: 'TRACK_DEER',
  EXORCISE_PATROL_5: 'HUNT_BEAR',
  EXORCISE_PATROL_6: 'AMBUSH_TIGER',
  EXORCISE_PATROL_9: 'SLAY_DRAGON',
}

const portraits = new Map()
for (const [sheet, codes] of Object.entries(atlas)) {
  codes.forEach((code, index) => {
    const x = ((index % 4) * 100) / 3
    const y = (Math.floor(index / 4) * 100) / 3
    portraits.set(code, { backgroundImage: `url("${sheets[sheet]}")`, backgroundPosition: `${x}% ${y}%` })
  })
}
for (let index = 0; index < 16; index++) portraits.set(`WILD_${index}`, wildPortrait(index))

// 同种巡逻怪与原图共用立绘。点击查看掉落仍传本格原始编码。
export function bestiaryArt(code) {
  return portraits.get(patrols[code] || code)
}
