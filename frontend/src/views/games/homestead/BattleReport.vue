<template>
  <article v-if="chosen" class="battle-report">
    <strong v-if="entries.length === 1" class="report-summary">
      {{ chosen.name }} · {{ $t(report.won ? 'games.homestead.arena.win' : 'games.homestead.arena.loss') }} · {{ chosen.time }}
    </strong>
    <label v-else class="report-picker">
      <span>{{ $t('games.homestead.arena.history') }}</span>
      <select :value="chosen.key" @change="selection = $event.target.value">
        <option v-for="entry in entries" :key="entry.key" :value="entry.key">
          {{ entry.name }} · {{ $t(entry.report.won ? 'games.homestead.arena.win' : 'games.homestead.arena.loss') }} · {{ entry.time }}
        </option>
      </select>
    </label>
    <p class="report-summary">
      <span>{{ $t('games.homestead.preparation.' + (report.difficulty || 'NORMAL')) }}</span>
      <span v-if="report.loadoutApplied">{{ $t('games.homestead.preparation.changed', { n: report.loadoutApplied }) }}</span>
      <strong v-if="report.xp || report.coins">{{
        $t('games.homestead.arena.reward', { xp: report.xp || 0, coins: report.coins || 0 })
      }}</strong>
    </p>
    <strong v-if="wildSummary" class="report-summary report-wild-summary">{{ wildSummary }}</strong>
    <div v-if="highlights.length" class="report-choices">
      <template v-for="row in highlights" :key="row.key">
        <button
          v-if="row.blueprint"
          type="button"
          class="hs-mini report-pattern"
          :data-hs-item="row.blueprint.slice(3)"
          @click="$emit('blueprint', row.blueprint)"
        >
          <ReferenceIcon :code="row.blueprint.slice(3)" /> {{ row.name }} ↗
        </button>
        <button v-else-if="row.item" type="button" class="hs-mini" :data-hs-item="row.item" @click="$emit('inspect', row.item)">
          <ReferenceIcon :code="row.item" /> {{ row.name }} {{ row.value }}
        </button>
        <strong v-else>{{ row.name }} {{ row.value }}</strong>
      </template>
    </div>
    <div v-if="advice" class="report-summary">
      <span>{{ $t('games.homestead.trailLink.hints.' + advice) }}</span>
      <button type="button" class="hs-mini" @click="$emit('trail', advice)">{{ $t('games.homestead.trailLink.kits.' + advice) }} ↗</button>
    </div>
    <div class="report-choices">
      <button v-if="waves.length" type="button" class="hs-mini" aria-haspopup="dialog" @click="show('WAVES')">
        {{ $t('games.homestead.arena.waves') }} ({{ waves.length }})
      </button>
      <button v-if="rewards.length" type="button" class="hs-mini" aria-haspopup="dialog" @click="show('REWARDS')">
        {{ $t('games.homestead.arena.loot') }} ({{ rewards.length }})
      </button>
    </div>
    <ActionDialog
      v-model="open"
      :title="chosen.name + ' · ' + $t(detail === 'WAVES' ? 'games.homestead.arena.waves' : 'games.homestead.arena.loot')"
    >
      <div v-if="detail === 'WAVES' && wave" class="report-detail">
        <label class="report-picker">
          <span>{{ $t('games.homestead.battle.waveOf', { n: page, total: waves.length }) }}</span>
          <select v-model="page">
            <option v-for="(row, index) in waves" :key="index" :value="index + 1">{{ index + 1 }} · {{ monsterName(row.monster) }}</option>
          </select>
        </label>
        <div v-if="wild" class="report-wild">
          <span v-if="!textMode" class="report-beast" :style="wildPortrait(wild.id)" aria-hidden="true"></span>
          <div>
            <strong>{{ wild.style }} · {{ wild.links }}</strong>
            <p>{{ wild.player }} · {{ wild.enemy }}</p>
            <small v-if="wild.supplies">{{ wild.supplies }}</small>
          </div>
        </div>
        <strong v-if="wave.result.attackType">{{ styleName(wave.result.attackType) }}</strong>
        <p v-if="wave.supply">
          {{
            $t('games.homestead.trailLink.used', { name: $t('games.homestead.trailLink.kits.' + wave.supply.skill), n: wave.supply.left })
          }}
          <strong v-if="wave.supply.resonance"> · {{ $t('games.homestead.trailLink.resonance') }}</strong>
          <strong v-if="wave.supply.recovered"> · {{ $t('games.homestead.trailLink.recovered') }}</strong>
        </p>
        <p v-if="wave.supply?.triggered">
          <strong>{{
            $t('games.homestead.trailLink.usedTactic', { name: $t('games.homestead.trailLink.tacticNames.' + wave.supply.skill) })
          }}</strong>
          · {{ $t('games.homestead.trailLink.tactics.' + wave.supply.skill) }}
        </p>
        <p>
          {{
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
        </p>
      </div>
      <div v-else class="report-detail">
        <div v-for="row in highlights" :key="row.key" class="report-reward">
          <button v-if="row.item" type="button" class="hs-mini" :data-hs-item="row.item" @click="$emit('inspect', row.item)">
            <ReferenceIcon :code="row.item" /> {{ row.name }}
          </button>
          <button
            v-else-if="row.blueprint"
            type="button"
            class="hs-mini"
            :data-hs-item="row.blueprint.slice(3)"
            @click="$emit('blueprint', row.blueprint)"
          >
            <ReferenceIcon :code="row.blueprint.slice(3)" /> {{ row.name }} ↗
          </button>
          <span v-else>{{ row.name }}</span>
          <strong>{{ row.value }}</strong>
        </div>
        <template v-if="gains.length">
          <strong>{{ $t('games.homestead.professions.gains') }}</strong>
          <div class="report-gains">
            <div v-for="row in gains" :key="row.key" class="report-reward">
              <span><PlaceArt :code="row.profession" :size="18" /> {{ row.name }}</span>
              <strong>{{ row.value }}</strong>
            </div>
          </div>
        </template>
      </div>
      <template v-if="pageCount > 1" #footer>
        <el-pagination
          size="small"
          layout="prev, slot, next"
          :page-size="1"
          :total="pageCount"
          v-model:current-page="page"
          class="report-pages"
        >
          <span>{{ page }} / {{ pageCount }}</span>
        </el-pagination>
      </template>
    </ActionDialog>
  </article>
  <p v-else class="hs-inspector">{{ $t('games.homestead.battle.noReports') }}</p>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ActionDialog from './ActionDialog.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import PlaceArt from './PlaceArt.vue'
import { wildPortrait } from './wildArt'
import { useWildBattle } from './wildBattleMessages'

const props = defineProps({
  reports: { type: Array, default: () => [] },
  textMode: Boolean,
  itemName: { type: Function, required: true },
  gearName: { type: Function, required: true },
  monsterName: { type: Function, required: true },
  regionName: { type: Function, required: true },
  styleName: { type: Function, required: true },
})
defineEmits(['inspect', 'trail', 'blueprint'])
const { locale, t } = useI18n()
const { describe, summary } = useWildBattle()
const selection = ref('')
const entries = computed(() =>
  (props.reports || []).map((report) => ({
    key: [report.at, report.region, report.target, report.sequence].join('/'),
    report,
    name: report.region ? props.regionName(report.region) : props.monsterName(report.target),
    time: new Date(report.at).toLocaleTimeString(locale.value),
  })),
)
const chosen = computed(() => entries.value.find((entry) => entry.key === selection.value) || entries.value[0])
const report = computed(() => chosen.value?.report)
const waves = computed(() => report.value?.waves || [])
const wildSummary = computed(() => summary(waves.value))
const advice = computed(() => {
  const last = waves.value.at(-1)
  const result = last?.result
  if (!result) return ''
  if (result.swings >= 4 && result.hits * 4 < result.swings * 3) return 'WOOD'
  if (result.meals > 0) return 'RANCH'
  if (!result.won && result.damageTaken > 0) return 'STONE'
  if (last.boss) return 'FARM'
  if (result.hits >= 6 && result.crits === 0) return 'FISHING'
  return ''
})
const rewards = computed(() => {
  const result = report.value
  if (!result) return []
  return [
    ...Object.entries(result.loot || {}).map(([item, qty]) => ({
      key: 'item:' + item,
      item,
      name: props.itemName(item),
      value: '×' + qty,
    })),
    ...(result.gear ? [{ key: 'gear', name: props.gearName(result.gear), value: '×1' }] : []),
    ...(result.blueprints || []).map((code) => ({
      key: code,
      blueprint: code,
      name: t('games.homestead.remake.learnedPattern', { name: props.gearName(code.replace(/^BP_/, '')) || code }),
      value: '',
    })),
    ...Object.entries(result.professionXp || {}).map(([code, xp]) => ({
      key: 'profession:' + code,
      profession: code,
      name: t('games.homestead.professions.' + code),
      value: '+' + xp,
    })),
  ]
})
const detail = ref('WAVES')
const open = ref(false)
const page = ref(1)
const highlights = computed(() => rewards.value.filter((row) => !row.profession))
const gains = computed(() => rewards.value.filter((row) => row.profession))
const pageCount = computed(() => (detail.value === 'WAVES' ? waves.value.length : 1))
const wave = computed(() => waves.value[page.value - 1])
const wild = computed(() => describe(wave.value))
function show(kind) {
  selection.value = chosen.value.key
  detail.value = kind
  page.value = 1
  open.value = true
}
watch(
  () => chosen.value?.key,
  () => {
    open.value = false
    page.value = 1
  },
)
</script>

<style scoped>
.battle-report,
.report-detail {
  display: grid;
  gap: 9px;
  align-content: start;
}
.report-picker,
.report-summary,
.report-choices {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
}
.report-picker {
  color: var(--color-text-secondary);
  font-size: 13px;
}
.report-gains {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(126px, 100%), 1fr));
  gap: 4px 12px;
}
.report-reward span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.report-pattern {
  color: var(--gs-accent, var(--color-brand));
}
.report-wild-summary {
  color: var(--gs-accent, var(--color-brand));
}
.report-wild {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px;
  border-block: 1px solid var(--hs-line, var(--color-border));
  background: var(--hs-paper, var(--color-card));
  font-size: 13px;
  line-height: 1.65;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.report-wild small {
  color: var(--color-text-secondary);
}
.report-beast {
  flex: 0 0 clamp(56px, 16vw, 82px);
  aspect-ratio: 1;
  border-radius: 22%;
  box-shadow: var(--hs-inset);
}
.report-picker select {
  min-width: 0;
  max-width: 100%;
  min-height: 32px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 4px 8px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
}
.report-summary,
.report-detail p {
  margin: 0;
  font-size: 13px;
  line-height: 1.55;
}
.report-reward {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 32px;
  border-bottom: 1px solid var(--color-border);
  font-size: 13px;
}
.report-reward strong,
.report-pages {
  font-variant-numeric: tabular-nums;
}
.report-pages {
  justify-content: center;
  gap: 8px;
}
@media (max-height: 530px) and (orientation: landscape) {
  .battle-report {
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: center;
    gap: 5px;
  }
  .report-summary {
    grid-column: 1 / -1;
  }
  .report-choices {
    grid-area: 1/2;
  }
}
</style>
