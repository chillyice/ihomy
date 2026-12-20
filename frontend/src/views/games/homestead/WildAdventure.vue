<template>
  <div v-if="report" class="wild-result">
    <div class="wild-controls">
      <button v-if="!playing" type="button" class="hs-mini" @click="report = null">← {{ t('games.homestead.tabWild') }}</button>
      <button v-if="replay && !textMode" type="button" class="hs-mini" @click="playing ? finish(replay.id) : (playing = true)">
        {{ t(playing ? 'games.homestead.growth.skipBattle' : 'games.homestead.wildLink.replay') }}
      </button>
    </div>
    <BattleStage
      v-if="playing && replay && !textMode"
      :battle="replay"
      :table="battleTable"
      :name-of="monsterName"
      :locale="locale"
      @done="finish"
    />
    <BattleReport
      v-else
      :key="report.sequence"
      :reports="[report]"
      :text-mode="textMode"
      :monster-name="monsterName"
      :region-name="regionName"
      :item-name="itemName"
      :gear-name="gearName"
      :style-name="(code) => t('games.homestead.attackTypes.' + code)"
      @trail="leaveReport('trail', $event)"
      @inspect="emit('inspect', $event, reportOrigin())"
      @blueprint="leaveReport('blueprint', $event)"
    />
  </div>
  <div v-show="!report">
    <WildPane
      ref="routes"
      v-bind="$attrs"
      :resume="resume"
      @remember="emit('remember', $event)"
      :visit-wild="visit"
      :item-name="itemName"
      :gear-name="gearName"
      :text-mode="textMode"
      @report="review"
      @blueprint="$emit('blueprint', $event)"
      @trail="$emit('trail', $event)"
    />
  </div>
</template>

<script setup>
import { onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import WildPane from './WildPane.vue'
import BattleReport from './BattleReport.vue'
import BattleStage from './BattleStage.vue'
import { wildLabel, wildMonster } from './wildNames'

defineOptions({ inheritAttrs: false })
const emit = defineEmits(['trail', 'inspect', 'blueprint', 'remember'])
const props = defineProps({
  visitWild: { type: Function, required: true },
  itemName: Function,
  gearName: Function,
  textMode: Boolean,
  index: Array,
  battleTable: Object,
  ackBattle: Function,
  resume: Object,
})
const { t, locale } = useI18n()
const routes = ref(null)
const report = shallowRef(props.resume?.review ? props.resume.last?.report : null)
const replay = shallowRef(null)
const playing = ref(false)
const monsterName = (code) => wildMonster(props.index, code, locale.value) || code
const regionName = (code) => wildLabel(props.index, code, locale.value) || code
function reportOrigin() {
  return routes.value?.reportOrigin()
}
function leaveReport(event, value) {
  emit('remember', reportOrigin())
  emit(event, value)
}
// 回放不会再结算。自然播完、跳过和离开页面都只确认同一份战斗日志一次。
let pendingId
function finish(id) {
  if (id !== replay.value?.id) return
  playing.value = false
  if (id && id === pendingId) {
    pendingId = null
    props.ackBattle?.(id)
  }
}
watch(
  () => props.textMode,
  (text) => {
    if (text) finish(replay.value?.id)
  },
)
onBeforeUnmount(() => finish(replay.value?.id))
function review(value) {
  report.value = value
  playing.value = false
}
async function visit(data) {
  const result = await props.visitWild(data)
  if (['FIGHT', 'TREK'].includes(data?.action) && result?.battleReport) {
    const current = result.battleReport
    replay.value = result.battle?.region === current.region && result.battle?.at === current.at ? result.battle : null
    pendingId = replay.value?.id
    report.value = current
    playing.value = !!pendingId && !props.textMode
    if (!playing.value) finish(pendingId)
  }
  return result
}
</script>

<style scoped>
.wild-controls {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
</style>
