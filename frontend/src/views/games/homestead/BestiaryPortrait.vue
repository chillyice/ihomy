<template>
  <span v-if="art" class="bestiary-portrait" :style="art" aria-hidden="true" />
  <el-icon v-else class="bestiary-portrait is-placeholder" aria-hidden="true">
    <Location v-if="code.startsWith('MAP_')" /><Aim v-else />
  </el-icon>
</template>

<script>
import hunt from '@/assets/games/homestead/bestiary-hunt.webp'
import ward from '@/assets/games/homestead/bestiary-ward.webp'
import spirit from '@/assets/games/homestead/bestiary-spirit.webp'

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
</script>

<script setup>
import { computed } from 'vue'
import { Aim, Location } from '@element-plus/icons-vue'

const props = defineProps({ code: { type: String, required: true } })
const art = computed(() => {
  const code = patrols[props.code] || props.code
  for (const [sheet, codes] of Object.entries(atlas)) {
    const index = codes.indexOf(code)
    if (index < 0) continue
    const url = sheets[sheet]
    const x = ((index % 4) * 100) / 3
    const y = (Math.floor(index / 4) * 100) / 3
    return { backgroundImage: 'url("' + url + '")', backgroundPosition: x + '% ' + y + '%' }
  }
  return null
})
</script>

<style scoped>
.bestiary-portrait {
  display: inline-grid;
  place-items: center;
  width: 58px;
  height: 58px;
  background-size: 400% 400%;
  background-repeat: no-repeat;
}
.bestiary-portrait.is-placeholder {
  color: var(--gs-accent);
  font-size: 24px;
}
@media (max-height: 480px) {
  .bestiary-portrait {
    width: 34px;
    height: 34px;
  }
}
</style>
