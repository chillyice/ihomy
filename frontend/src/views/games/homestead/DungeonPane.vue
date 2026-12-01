<template>
  <section v-if="region" class="arena">
    <nav class="arena-tabs">
      <button v-for="key in TABS" :key="key" type="button" class="arena-tab" :class="{ on: tab === key }" @click="$emit('update:tab', key)">
        {{ $t('games.homestead.battle.tabs.' + key.toLowerCase()) }}
      </button>
    </nav>

    <template v-if="tab === 'FIELD'">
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
    </template>

    <template v-else-if="tab === 'STAGE'">
      <BattleStage v-if="lastBattle" :battle="lastBattle" :table="battleTable" :name-of="monsterName" :locale="locale" @done="ackBattle" />
      <p v-else class="hs-inspector">{{ $t('games.homestead.battle.empty') }}</p>
    </template>

    <template v-else-if="tab === 'LOG'">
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
      <p v-else class="hs-inspector">{{ $t('games.homestead.battle.noReports') }}</p>
    </template>

    <template v-else-if="tab === 'SKILL'">
      <article v-for="row in schoolRows" :key="row.school" class="hs-inspector">
        <h3>{{ skillName(row.school) }} · {{ $t('games.homestead.battle.schoolLevel', { n: row.level }) }}</h3>
        <p class="arena-note">{{ $t('games.homestead.battle.slotHint', { n: combatSkills.maxSlots }) }}</p>
        <ol class="bs-order">
          <li v-for="(code, index) in draft[row.school]" :key="code">
            <span>{{ index + 1 }}. {{ skillTitleOf(code) }}</span>
            <button type="button" class="hs-mini" :disabled="index === 0" @click="move(row.school, index, -1)">↑</button>
            <button type="button" class="hs-mini" :disabled="index === draft[row.school].length - 1" @click="move(row.school, index, 1)">
              ↓
            </button>
            <button type="button" class="hs-mini" @click="removeSlot(row.school, index)">×</button>
          </li>
        </ol>
        <p v-if="!draft[row.school].length" class="arena-note">{{ $t('games.homestead.battle.defaultOrder') }}</p>
        <div class="bs-pool">
          <button
            v-for="one in row.skills"
            :key="one.code"
            type="button"
            class="bs-pick"
            :class="{ on: draft[row.school].includes(one.code) }"
            :disabled="!one.unlocked || (isFull(row.school) && !draft[row.school].includes(one.code))"
            @click="toggle(row, one)"
          >
            <b>{{ skillTitleOf(one.code) }}</b>
            <em v-if="!one.unlocked">{{ $t('games.homestead.battle.needLevel', { n: one.reqLevel }) }}</em>
            <em v-else-if="one.xpToNext">
              {{ $t('games.homestead.battle.proficiency', { level: one.level, max: combatSkills.maxLevel }) }} · {{ one.xp }}/{{
                one.xpToNext
              }}
            </em>
            <em v-else>{{ $t('games.homestead.battle.proficiencyMax', { n: combatSkills.maxLevel }) }}</em>
          </button>
        </div>
        <div class="hs-recipe-line">
          <button type="button" class="hs-card-go" :disabled="!dirty(row.school)" @click="save(row.school)">
            {{ $t('games.homestead.battle.saveOrder') }}
          </button>
          <button type="button" class="hs-mini" :disabled="!draft[row.school].length" @click="reset(row.school)">
            {{ $t('games.homestead.battle.resetOrder') }}
          </button>
        </div>
      </article>
    </template>
  </section>
</template>
<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { battleDefenses, pickName } from '@/utils/games/homestead.js'
import BattleStage from './BattleStage.vue'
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
  // 战斗回放与主动技能栏(useHomestead 派生)
  battle: Object,
  battleTable: Object,
  combatSkills: Object,
  skillName: Function,
  tab: { type: String, default: 'FIELD' },
  ackBattle: Function,
  saveCombatSlots: Function,
})
defineEmits(['inspect', 'update:tab'])
const { t, locale } = useI18n()
const TABS = ['FIELD', 'STAGE', 'LOG', 'SKILL']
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

// 战场只留最近一份非空日志:播完 ack 清的是服务端那份,面板里的回放还能重看
const lastBattle = ref(null)
watch(
  () => props.battle,
  (value) => {
    if (value?.id) lastBattle.value = value
  },
  { immediate: true },
)

// ---------- 技能栏编排:草稿 + 已保存副本,服务端顺序变了才覆盖草稿 ----------
const draft = reactive({ HUNT: [], WARD: [], EXORCISE: [] })
const saved = reactive({ HUNT: [], WARD: [], EXORCISE: [] })
watch(
  () => props.combatSkills,
  (view) => {
    for (const row of view?.schools || []) {
      const incoming = row.order || []
      const before = saved[row.school] || []
      const untouched = draft[row.school].length === before.length && draft[row.school].every((code, i) => code === before[i])
      if (untouched || !draft[row.school].length) draft[row.school] = [...incoming]
      saved[row.school] = [...incoming]
    }
  },
  { immediate: true },
)
const schoolRows = computed(() => props.combatSkills?.schools || [])
const skillTitleOf = (code) => pickName(props.battleTable?.get(code), locale.value) || code
const isFull = (school) => draft[school].length >= (props.combatSkills?.maxSlots || 5)
const dirty = (school) => {
  const now = draft[school] || []
  const before = saved[school] || []
  return now.length !== before.length || now.some((code, i) => code !== before[i])
}
const move = (school, index, step) => {
  const list = draft[school]
  const to = index + step
  if (to < 0 || to >= list.length) return
  const [code] = list.splice(index, 1)
  list.splice(to, 0, code)
}
const removeSlot = (school, index) => draft[school].splice(index, 1)
const toggle = (row, one) => {
  const list = draft[row.school]
  const at = list.indexOf(one.code)
  if (at >= 0) list.splice(at, 1)
  else if (one.unlocked && !isFull(row.school)) list.push(one.code)
}
const save = (school) => props.saveCombatSlots?.(school, [...draft[school]])
// 空列表 = 交还服务端默认编排(流派专属在前,再补通用技能)
const reset = (school) => props.saveCombatSlots?.(school, [])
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
.arena-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.arena-tab {
  padding: 4px 12px;
  font-size: 13px;
  color: var(--color-text-secondary);
  background: transparent;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  cursor: pointer;
}
.arena-tab.on {
  color: var(--color-text);
  border-color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 8%);
}
.arena-note {
  font-size: 12px;
  color: var(--color-text-secondary);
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
.bs-order {
  display: grid;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.bs-order li {
  display: flex;
  gap: 6px;
  align-items: center;
  min-width: 0;
}
.bs-order li span {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bs-pool {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.bs-pick {
  display: inline-grid;
  gap: 1px;
  padding: 4px 10px;
  font-size: 12px;
  text-align: start;
  color: var(--color-text);
  background: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  cursor: pointer;
}
.bs-pick em {
  font-style: normal;
  color: var(--color-text-tertiary);
}
.bs-pick.on {
  border-color: var(--gs-accent);
}
.bs-pick:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
</style>
