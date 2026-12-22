<template>
  <section class="challenge">
    <header>
      <WorkIllustration
        v-if="live && !textMode"
        :skill="job.skill"
        :paused="!live.nextMs || live.nextMs < (live.rounds.length + 1) * job.perMs"
      />
      <MaterialIcon v-else-if="job" :code="job.item" />
      <BestiaryPortrait v-else-if="!textMode" :code="brief.code" />
      <RiverGlyph v-else name="FIGHT" />
      <div>
        <small v-if="!job">{{ t('FIGHT') }} · {{ t('level', { n: brief.level }) }}</small>
        <small v-else-if="!report">{{ t('workingOn') }}</small>
        <strong>{{ name(brief) }}</strong>
      </div>
      <b v-if="brief.rush" class="risk">{{ t('rush') }}</b>
      <button v-if="report && !job" type="button" class="hs-mini" @click="finished ? restart() : skip()">
        {{ t(finished ? 'replay' : 'skip') }}
      </button>
    </header>

    <RiverWork v-if="job" v-bind="{ brief, live, report, skillName, busy, life }" @push="$emit('push')" />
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
    <template v-if="!report && !live">
      <strong v-if="brief.linked" class="link">{{ t(job ? 'linkedWork' : 'linkedFight') }}</strong>
      <small class="risk">{{ t(job ? 'workRisk' : 'fightRisk', { n: brief.risk }) }}</small>
    </template>
    <div v-else-if="report && (job || finished)" class="result" role="status">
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
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import BestiaryPortrait from './BestiaryPortrait.vue'
import MaterialIcon from './MaterialIcon.vue'
import BattleStage from './BattleStage.vue'
import WorkIllustration from './WorkIllustration.vue'
import RiverWork from './RiverWork.vue'
import RiverGlyph from './RiverGlyph.vue'
import messages from './riverVoyageMessages'

const emit = defineEmits(['playing', 'push'])
const props = defineProps({
  brief: Object,
  report: Object,
  live: Object,
  life: Number,
  busy: Boolean,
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
const stage = ref(null)
const inspect = ref('')
const finished = ref(false)
const playId = ref(0)
function skip() {
  stage.value?.jumpToEnd()
  finished.value = true
}
function restart() {
  playId.value++
  inspect.value = ''
  finished.value = false
}
watch(finished, (done) => {
  if (props.report) emit('playing', !done)
})
watch(() => props.report, restart, { immediate: true })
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
.foe {
  border-radius: 7px;
  padding: 7px 10px;
  background: var(--hs-paper);
  box-shadow: var(--hs-inset);
  display: grid;
  border-inline-start: 3px solid var(--color-expense);
}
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
</style>
