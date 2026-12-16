<template>
  <div v-if="report" class="wild-result">
    <div class="wild-controls">
      <button type="button" class="hs-mini" @click="report = null">← {{ t('games.homestead.tabWild') }}</button>
      <button v-if="replay && !textMode" type="button" class="hs-mini" @click="playing = !playing">
        {{ t(playing ? 'games.homestead.wildLink.report' : 'games.homestead.wildLink.replay') }}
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
      @trail="$emit('trail', $event)"
      @inspect="$emit('inspect', $event)"
      @blueprint="$emit('blueprint', $event)"
    />
  </div>
  <div v-show="!report">
    <WildPane
      v-bind="$attrs"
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
import { nextTick, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import WildPane from './WildPane.vue'
import BattleReport from './BattleReport.vue'
import BattleStage from './BattleStage.vue'
import { wildLabel, wildMonster } from './wildNames'

defineOptions({ inheritAttrs: false })
defineEmits(['trail', 'inspect', 'blueprint'])
const props = defineProps({
  visitWild: { type: Function, required: true },
  itemName: Function,
  gearName: Function,
  textMode: Boolean,
  index: Array,
  battleTable: Object,
  ackBattle: Function,
})
const { t, locale } = useI18n()
const report = shallowRef(null)
const replay = shallowRef(null)
const playing = ref(false)
const monsterName = (code) => wildMonster(props.index, code, locale.value) || code
const regionName = (code) => wildLabel(props.index, code, locale.value) || code
function finish(id) {
  props.ackBattle?.(id)
  playing.value = false
}
function review(value) {
  report.value = value
  playing.value = false
}
async function visit(data) {
  const result = await props.visitWild(data)
  if (['FIGHT', 'TREK'].includes(data?.action) && result?.battleReport) {
    const current = result.battleReport
    replay.value = result.battle?.region === current.region && result.battle?.at === current.at ? result.battle : null
    if (replay.value && !props.textMode) {
      playing.value = true
      report.value = current
      await nextTick()
    }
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
