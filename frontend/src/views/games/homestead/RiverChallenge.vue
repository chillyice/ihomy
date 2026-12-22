<template>
  <section class="challenge">
    <header>
      <MaterialIcon v-if="job" :code="job.item" />
      <BestiaryPortrait v-else-if="!textMode" :code="brief.code" />
      <RiverGlyph v-else name="FIGHT" />
      <div>
        <small>{{ job ? skillName(job.skill) : t('FIGHT') }} · {{ t('level', { n: brief.level }) }}</small>
        <strong>{{ name(brief) }}</strong>
      </div>
      <b v-if="brief.rush" class="risk">{{ t('rush') }}</b>
      <button v-if="report" type="button" class="hs-mini" @click="finished ? restart() : skip()">
        {{ t(finished ? 'replay' : 'skip') }}
      </button>
    </header>

    <template v-if="job">
      <div class="meter">
        <b>{{ t('target') }}</b>
        <span>{{ report ? current.total + ' / ' : '×' }}{{ job.goal }}</span>
        <span>{{ report ? seconds(current.atMs) + ' / ' : '' }}{{ t('seconds', { n: seconds(job.limitMs) }) }}</span>
      </div>
      <div
        v-if="report"
        class="track"
        role="progressbar"
        :aria-label="itemName(job.item)"
        :aria-valuenow="Math.min(current.total, job.goal)"
        :aria-valuemax="job.goal"
      >
        <i :style="{ transform: 'scaleX(' + Math.min(1, current.total / job.goal) + ')' }" />
      </div>
      <div v-if="report" class="rounds">
        <span v-for="(row, i) in report.rounds.slice(0, step)" :key="i"> +{{ row.total - (report.rounds[i - 1]?.total || 0) }} </span>
      </div>
      <template v-else>
        <span>{{ t('pace', { level: job.trained, s: seconds(job.perMs), n: job.efficiencyBp / 100 }) }}</span>
        <small>{{ t('yield', { n: job.minYield === job.maxYield ? job.minYield : job.minYield + '–' + job.maxYield }) }}</small>
        <b v-if="job.trained < brief.level" class="risk">{{ t('blocked', { skill: skillName(job.skill), n: brief.level }) }}</b>
      </template>
    </template>
    <template v-else>
      <BattleStage
        v-if="report?.wave"
        ref="stage"
        :key="playId"
        :battle="{ id: playId, waves: [report.wave] }"
        :table="battleTable"
        :locale="locale"
        :text-mode="textMode"
        :name-of="enemyName"
        @done="finished = true"
        @inspect-monster="inspect = $event"
      />
      <template v-if="!report || inspect">
        <div v-for="enemy in brief.battle.enemies" :key="enemy.slot" class="foe">
          <strong
            ><template v-if="brief.battle.enemies.length > 1">{{ name(enemy) }} · </template>{{ attack(enemy.move) }} · {{ t('life') }}
            {{ enemy.hp }}</strong
          >
          <span
            >{{ t('weak') }} {{ enemy.weak.map(attack).join(' / ') }} · {{ t('resist') }} {{ enemy.tough.map(attack).join(' / ') }}</span
          >
        </div>
        <span>{{ t('armed', { type: attack(brief.battle.weapon), level: brief.battle.level, hp: brief.battle.hp }) }}</span>
      </template>
    </template>
    <template v-if="!report">
      <strong v-if="brief.linked" class="link">{{ t(job ? 'linkedWork' : 'linkedFight') }}</strong>
      <small class="risk">{{ t(job ? 'workRisk' : 'fightRisk', { n: brief.risk }) }}</small>
    </template>
    <div v-else-if="finished" class="result" role="status">
      <strong :class="report.won && !lost ? 'link' : 'risk'">{{ t(lost ? 'lost' : report.won ? 'cleared' : 'failed') }}</strong>
      <span v-if="report.loss"> {{ t('life') }} −{{ report.loss }}</span>
      <template v-if="report.won && !lost">
        <span v-if="xp">{{ t('trained', { name: job ? skillName(job.skill) : t('training'), n: xp }) }}</span>
        <span v-for="(qty, code) in report.loot" :key="code"><MaterialIcon :code="code" /> {{ itemName(code) }} ×{{ qty }}</span>
      </template>
      <small v-else-if="!lost">{{ t(job ? 'retryWork' : 'retryFight') }}</small>
    </div>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import BestiaryPortrait from './BestiaryPortrait.vue'
import MaterialIcon from './MaterialIcon.vue'
import BattleStage from './BattleStage.vue'
import RiverGlyph from './RiverGlyph.vue'
import messages from './riverVoyageMessages'

const emit = defineEmits(['playing'])
const props = defineProps({
  brief: Object,
  report: Object,
  skillName: Function,
  itemName: Function,
  battleTable: Object,
  textMode: Boolean,
  lost: Boolean,
})
const { t, locale } = useI18n({ useScope: 'local', messages })
const { t: globalT } = useI18n({ useScope: 'global' })
const name = (row) => (locale.value.startsWith('en') && row?.nameEn) || row?.name
const attack = (code) => globalT('games.homestead.attackTypes.' + (code || 'UNARMED'))
const enemyName = (code) => name(props.brief.battle.enemies.find((enemy) => enemy.code === code))
const job = computed(() => props.brief.job)
const xp = computed(() => (job.value ? props.report.xp : Object.values(props.report.professionXp || {}).reduce((a, b) => a + b, 0)))
const seconds = (ms) => Number((ms / 1000).toFixed(2))
const stage = ref(null)
const inspect = ref('')
const step = ref(0)
const finished = ref(false)
const playId = ref(0)
const current = computed(() => props.report?.rounds[step.value - 1] || { atMs: 0, total: 0 })
let timer
function skip() {
  clearTimeout(timer)
  if (job.value) step.value = props.report.rounds.length
  else stage.value?.jumpToEnd()
  finished.value = true
}
function restart() {
  clearTimeout(timer)
  playId.value++
  inspect.value = ''
  finished.value = false
  step.value = 0
  if (!props.report || !job.value) return
  if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches || !props.report.rounds.length) return skip()
  function advance() {
    step.value++
    if (step.value < props.report.rounds.length) timer = setTimeout(advance, 390)
    else finished.value = true
  }
  timer = setTimeout(advance, 240)
}
watch(finished, (done) => {
  if (props.report) emit('playing', !done)
})
watch(() => props.report, restart, { immediate: true })
onBeforeUnmount(() => clearTimeout(timer))
</script>

<style scoped>
.challenge {
  display: grid;
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
  gap: 9px;
  font-size: 13px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
header,
.meter,
.rounds,
.result {
  display: flex;
  align-items: center;
  gap: 5px 10px;
  flex-wrap: wrap;
}
header {
  --hs-material-size: 38px;
}
header > div {
  flex: 1;
  min-width: 7em;
}
header strong {
  display: block;
  font-size: 16px;
}
header :deep(.river-glyph) {
  width: 29px;
  height: 29px;
  color: var(--color-expense);
}
small {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.meter,
.foe {
  border-radius: 7px;
  padding: 7px 10px;
  background: var(--hs-paper);
  box-shadow: var(--hs-inset);
}
.meter span:last-child {
  margin-inline-start: auto;
  font-variant-numeric: tabular-nums;
}
.foe {
  display: grid;
  border-inline-start: 3px solid var(--color-expense);
}
.track {
  height: 10px;
  background: var(--hs-line);
  overflow: hidden;
  border-radius: 8px;
  box-shadow: var(--hs-inset);
}
.track i {
  display: block;
  width: 100%;
  height: 100%;
  background: var(--color-brand);
  transform-origin: left;
  transition: transform 240ms ease-out;
}
.rounds span,
.link {
  color: var(--color-brand);
  font-weight: 700;
}
.risk {
  color: var(--color-expense);
}
.result {
  padding-top: 8px;
  border-top: 1px dashed var(--hs-line);
}
.result span {
  white-space: normal;
}
@media (prefers-reduced-motion: reduce) {
  .track i {
    transition: none;
  }
}
</style>
