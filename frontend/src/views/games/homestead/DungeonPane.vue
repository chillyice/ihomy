<template>
  <section v-if="region" class="arena">
    <header class="hs-inspector">
      <b>{{ $t('games.homestead.arena.health', { hp: campaign.hp, max: campaign.maxHp }) }}</b>
      <progress :value="campaign.hp" :max="campaign.maxHp" :aria-label="$t('games.homestead.arena.hp')" />
      <p v-if="campaign.stats">
        {{ styleName(attackStyle) }} ·
        {{
          $t('games.homestead.arena.stats', {
            attack: campaign.attack?.[region.skill],
            speed: +(campaign.stats.speedBp / 10000).toFixed(2),
            crit: campaign.stats.critBp / 100,
            hit: campaign.stats.hitBonusBp / 100,
          })
        }}
      </p>
      <p v-if="campaign.stats">
        {{
          $t('games.homestead.arena.protection', {
            evade: campaign.stats.evadeBp / 100,
            armor: campaign.stats.physicalResistBp / 100,
            ward: campaign.stats.magicResistBp / 100,
          })
        }}
      </p>
      <p v-if="remaining(campaign.reviveAt)">{{ $t('games.homestead.arena.revive', { s: remaining(campaign.reviveAt) }) }}</p>
      <p v-if="remaining(campaign.readyAt)">{{ $t('games.homestead.arena.travel', { s: remaining(campaign.readyAt) }) }}</p>
    </header>
    <article class="hs-inspector">
      <label
        >{{ $t('games.homestead.tabDungeon') }}
        <select v-model="selected" class="arena-select">
          <option v-for="r in dungeons" :key="r.code" :value="r.code">{{ r.label }} · {{ r.skillName }} {{ r.level }}</option>
        </select>
      </label>
      <p>{{ $t('games.homestead.arena.itinerary', { fee }) }} {{ travel(region.code) }}</p>
      <button type="button" class="hs-card-go" :disabled="blocked || coins < fee" @click="runDungeon(region.code)">
        {{ $t('games.homestead.arena.depart', { eta: travel(region.code) }) }}
      </button>
      <p v-if="!region.open">{{ $t('games.homestead.arena.locked', { skill: region.skillName, level: region.level }) }}</p>
      <label
        >{{ $t('games.homestead.arena.opponent') }}
        <select v-model="chosen" class="arena-select">
          <option v-for="code in pool" :key="code" :value="code">
            {{ monsterName(code) }}{{ code === region.boss ? ' · ' + $t('games.homestead.battleKind.BOSS') : '' }}
          </option>
        </select>
      </label>
      <template v-if="action">
        <p>{{ $t('games.homestead.enemyMove', { style: styleName(action.battle.move) }) }} · {{ travel(action.code) }}</p>
        <table class="arena-table">
          <thead>
            <tr>
              <th v-for="key in ['style', 'hit', 'evade', 'resist']" :key="key">{{ $t('games.homestead.defenseColumns.' + key) }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in defenses" :key="row.type">
              <th>{{ styleName(row.type) }}{{ row.equipped ? ' ✓' : '' }}</th>
              <td>{{ row.hitBp / 100 }}%</td>
              <td>{{ row.dodgeBp / 100 }}%</td>
              <td>{{ row.resistBp / 100 }}%</td>
            </tr>
          </tbody>
        </table>
        <div class="hs-recipe-line">
          <strong>{{ $t('games.homestead.workshop.outputs') }}</strong>
          <button v-for="item in drops" :key="item" type="button" class="hs-mini" @click="$emit('inspect', item)">
            {{ itemName(item) }}
          </button>
        </div>
        <button type="button" class="hs-card-go" :disabled="blocked" @click="runDungeon(region.code, action.code)">
          {{ $t('games.homestead.arena.departOne', { eta: travel(action.code) }) }}
        </button>
      </template>
    </article>
    <article v-if="campaign.reports?.length" class="hs-inspector">
      <h3>{{ $t('games.homestead.arena.history') }}</h3>
      <details v-for="(report, index) in campaign.reports" :key="report.at + '-' + index" :open="index === 0">
        <summary>
          {{ report.region ? dungeons.find((r) => r.code === report.region)?.label : monsterName(report.target) }} ·
          {{ $t(report.won ? 'games.homestead.arena.win' : 'games.homestead.arena.loss') }} ·
          {{ new Date(report.at).toLocaleTimeString(locale) }}
        </summary>
        <ol>
          <li v-for="(wave, i) in report.waves" :key="i">
            {{ monsterName(wave.monster) }} · <template v-if="wave.result.attackType">{{ styleName(wave.result.attackType) }} · </template
            >{{
              $t('games.homestead.arena.wave', {
                hp: wave.result.hp,
                damage: wave.result.damage,
                taken: wave.result.damageTaken ?? 0,
                hits: wave.result.hits,
                misses: wave.result.swings - wave.result.hits,
                crits: wave.result.crits,
                meals: wave.result.meals,
              })
            }}
          </li>
        </ol>
        <p v-if="report.xp || report.coins">{{ $t('games.homestead.arena.reward', { xp: report.xp, coins: report.coins }) }}</p>
        <div class="hs-recipe-line">
          <button v-for="(qty, item) in report.loot" :key="item" class="hs-mini" @click="$emit('inspect', item)">
            {{ itemName(item) }} ×{{ qty }}
          </button>
          <b v-if="report.gear">{{ pickName(gearMap[report.gear], locale) }}</b>
        </div>
      </details>
    </article>
  </section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { battleDefenses, pickName } from '@/utils/games/homestead.js'
const props = defineProps({
  campaign: Object,
  dungeons: Array,
  arenaClock: Number,
  runDungeon: Function,
  actionMap: Object,
  gearMap: Object,
  attackStyle: String,
  coins: Number,
  busy: Boolean,
  itemName: Function,
  serviceJob: Object,
})
defineEmits(['inspect'])
const { t, locale } = useI18n()
const selected = ref('HUNT_1'),
  chosen = ref('')
const region = computed(() => props.dungeons.find((r) => r.code === selected.value) || props.dungeons[0])
const pool = computed(() => (region.value ? [...region.value.monsters, region.value.boss] : []))
watch(
  pool,
  (list) => {
    if (!list.includes(chosen.value)) chosen.value = list[0]
  },
  { immediate: true },
)
const action = computed(() => props.actionMap[chosen.value])
const monsterName = (code) => pickName(props.actionMap[code]?.battle, locale.value)
const styleName = (type) => t('games.homestead.attackTypes.' + type)
const defenses = computed(() => battleDefenses(action.value?.battle, props.attackStyle, props.campaign?.stats))
const drops = computed(() => [...new Set([...(action.value?.yields || []), ...(action.value?.rares || [])].map((x) => x.item))])
const fee = computed(() => 15 * region.value.tier ** 2)
const remaining = (at) => Math.max(0, Math.ceil(((at || 0) - props.arenaClock) / 1000))
const travel = (code) => t('games.homestead.arena.journey', { m: Math.ceil((region.value.travelMs?.[code] || 0) / 60000) })
const wait = computed(() => Math.max(0, Math.ceil((Math.max(props.campaign.readyAt, props.campaign.reviveAt) - props.arenaClock) / 1000)))
// 副本也占单工作位:有服务任务在跑时先不让人另开一趟
const blocked = computed(() => props.busy || !!props.serviceJob || !region.value?.open || wait.value > 0)
</script>
<style scoped>
.arena {
  display: grid;
  gap: 12px;
  min-width: 0;
}
.arena .hs-inspector {
  display: grid;
  gap: 8px;
  min-width: 0;
}
.arena progress,
.arena-select {
  display: block;
  width: 100%;
  max-width: 100%;
}
.arena-select {
  padding: 0.5rem;
  color: var(--color-text);
  background: var(--color-card);
}
.arena p,
.arena h3 {
  margin: 0;
}
.arena-table {
  width: 100%;
  font-variant-numeric: tabular-nums;
}
.arena-table td,
.arena-table th {
  text-align: end;
}
.arena-table th:first-child {
  text-align: start;
}
.arena summary {
  cursor: pointer;
}
</style>
