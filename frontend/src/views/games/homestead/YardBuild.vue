<template>
  <article class="hs-tool hs-building" :class="{ 'is-maxed': row.maxed }">
    <div class="hs-tool-head">
      <span class="hs-tool-name"><ReferenceIcon :code="row.code" :size="24" />{{ row.name }}</span>
      <b class="hs-tool-tier">{{ $t('games.homestead.yard.level', { n: row.level, max: row.maxLevel }) }}</b>
    </div>
    <i class="hs-steps"><b v-for="step in row.maxLevel" :key="step" :class="{ 'is-on': step <= row.level }"></b></i>
    <p v-if="row.effectText" class="hs-tool-effect">{{ row.effectText }}</p>
    <p v-if="row.unlockText" class="hs-tool-desc">{{ row.unlockText }}</p>
    <p v-if="row.scheduleText" class="hs-tool-desc">{{ row.scheduleText }}</p>
    <WorkProgress v-if="row.timer" :timer="row.timer" :label="row.name" />
    <div v-if="row.phaseText" class="hs-tool-foot">
      <strong>{{ row.phaseText }}</strong>
      <span>{{ row.finishText }}</span>
    </div>
    <div v-if="row.phaseText && row.acceleration" class="hs-accelerate">
      <div class="hs-accel-row">
        <span class="hs-accel-title">{{ $t('games.homestead.yard.accelTitle') }}</span>
        <span>{{ $t('games.homestead.yard.workers', { n: row.workers, max: row.maxWorkers }) }}</span>
        <span>{{ $t('games.homestead.yard.workerTotal', { total: durationText(row.workerTotalMs) }) }}</span>
      </div>
      <template v-if="row.workers < row.maxWorkers">
        <div class="hs-accel-row">
          <select v-model="foodPick" :disabled="busy || !foodOptions.length">
            <option v-if="!foodOptions.length" value="">{{ $t('games.homestead.yard.noFood') }}</option>
            <option v-for="food in foodOptions" :key="food.item" :value="food.item">{{ itemName(food.item) }} ×{{ food.qty }}</option>
          </select>
          <button type="button" class="hs-mini is-main" :disabled="!canHire" @click="hireWorker(row.code, foodPick)">
            {{
              $t('games.homestead.yard.hireWorker', {
                coins: coinText,
                food: itemName(selectedFood?.item || ''),
                qty: Number(selectedFood?.needQty) || 0,
              })
            }}
          </button>
        </div>
        <small v-if="insufficientCoins" class="hs-accel-hint is-warn">{{ $t('games.homestead.yard.notEnoughCoins') }}</small>
        <small v-else-if="workerSaved" class="hs-accel-hint">{{
          $t('games.homestead.yard.workerEstimate', { time: durationText(workerSaved) })
        }}</small>
      </template>
      <small v-else class="hs-accel-hint">{{ $t('games.homestead.yard.workerFull') }}</small>
      <div class="hs-accel-row">
        <select v-model="investPick" :disabled="busy || !investItems.length">
          <option v-if="!investItems.length" value="">{{ $t('games.homestead.yard.noMaterials') }}</option>
          <option v-for="it in investItems" :key="it.item" :value="it.item">
            {{ itemName(it.item) }} ×{{ it.qty }} ·
            {{ $t('games.homestead.yard.investValue', { time: durationText(it.valueMs) }) }}
          </option>
        </select>
        <input
          v-model.number="investQty"
          type="number"
          min="1"
          :max="investMax"
          :aria-label="$t('games.homestead.yard.investQty')"
          :disabled="busy || !investItem"
        />
        <button type="button" class="hs-mini" :disabled="!canInvest" @click="invest(row.code)">
          {{ $t('games.homestead.yard.invest') }}
        </button>
      </div>
      <small v-if="investSaved" class="hs-accel-hint">{{
        $t('games.homestead.yard.investEstimate', { time: durationText(investSaved) })
      }}</small>
      <small class="hs-accel-hint">{{ $t('games.homestead.yard.investHint') }}</small>
    </div>
    <div v-else class="hs-tool-foot">
      <span class="hs-tool-cost">
        <ReferenceIcon code="COIN" :size="17" /> {{ row.costText }}
        <button
          v-for="m in row.materials"
          type="button"
          :key="m.item"
          class="hs-mini"
          :data-hs-item="m.item"
          @click="$emit('inspect', m.item)"
        >
          <ReferenceIcon :code="m.item" :size="18" />{{ itemName(m.item) }} ×{{ m.qty }}
        </button>
        <em v-if="row.lackText">{{ $t('games.homestead.costLack', { list: row.lackText }) }}</em>
      </span>
      <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="upgradeBuilding(row.code)">
        {{
          row.maxed
            ? $t('games.homestead.yard.maxed')
            : row.level > 0
              ? $t('games.homestead.yard.upgrade')
              : $t('games.homestead.yard.build')
        }}
      </button>
      <template v-if="row.alternate">
        <span class="hs-tool-cost">{{ row.alternate.text }}</span>
        <button type="button" class="hs-mini" :disabled="busy || !row.alternate.ok" @click="upgradeBuilding(row.code, true)">
          {{ $t('games.homestead.services.useFind', { name: row.alternate.name }) }}
        </button>
      </template>
    </div>
  </article>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ReferenceIcon from './ReferenceIcon.vue'
import WorkProgress from './WorkProgress.vue'
import { workDuration } from './workProgress'

const props = defineProps({
  row: Object,
  itemName: Function,
  busy: Boolean,
  upgradeBuilding: Function,
  hireWorker: Function,
  investBuilding: Function,
  coins: Number,
})
defineEmits(['inspect'])
const { t } = useI18n()

const foodPick = ref('')
const investPick = ref('')
const investQty = ref(1)

const foodOptions = computed(() =>
  (props.row.acceleration?.foods || []).filter((food) => Number(food.needQty) > 0 && Number(food.qty) >= Number(food.needQty)),
)
const selectedFood = computed(() => foodOptions.value.find((food) => food.item === foodPick.value) || null)
const investItems = computed(() => props.row.acceleration?.items || [])
const investItem = computed(() => investItems.value.find((it) => it.item === investPick.value) || null)
const investMax = computed(() => Math.max(1, Number(investItem.value?.qty) || 1))
const investAmount = computed(() => Math.min(investMax.value, Math.max(1, Math.floor(Number(investQty.value) || 1))))
const remainingMs = computed(() => Math.max(0, Number(props.row.acceleration?.remainingMs) || 0))
const workerSaved = computed(() => Math.max(0, Number(props.row.acceleration?.workerSavedMs) || 0))
const coinText = computed(() => Number(props.row.workerCoins || 0).toLocaleString())
const insufficientCoins = computed(() => Number(props.coins) < Number(props.row.workerCoins || 0))

watch(
  [() => props.row.code, () => props.row.workers, foodOptions],
  () => {
    if (!foodOptions.value.some((food) => food.item === foodPick.value)) {
      foodPick.value = foodOptions.value[0]?.item || ''
    }
  },
  { immediate: true },
)
watch(
  [() => props.row.code, investItems],
  () => {
    if (!investItems.value.some((it) => it.item === investPick.value)) {
      investPick.value = investItems.value[0]?.item || ''
    }
    investQty.value = 1
  },
  { immediate: true },
)

const canHire = computed(
  () =>
    !props.busy &&
    !insufficientCoins.value &&
    Number(props.row.workers || 0) < Number(props.row.maxWorkers || 0) &&
    workerSaved.value > 0 &&
    !!selectedFood.value,
)
const canInvest = computed(() => !props.busy && !!investItem.value && remainingMs.value > 0)
const investSaved = computed(() => {
  const item = investItem.value
  const remaining = remainingMs.value
  if (!item || !remaining) return 0
  return Math.min(remaining, investAmount.value * Number(item.valueMs || 0))
})
const durationText = (ms) => workDuration(ms, t)
function invest(code) {
  if (!investItem.value) return
  props.investBuilding?.(code, [{ item: investItem.value.item, qty: investAmount.value }])
}
</script>

<style scoped>
.hs-tool-foot {
  flex-wrap: wrap;
}
.hs-accelerate {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
  padding-top: 8px;
  border-top: 1px dashed var(--color-border);
  font-size: 12px;
}
.hs-accel-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.hs-accel-title {
  font-weight: 600;
}
.hs-accelerate select,
.hs-accelerate input {
  border: 1px solid var(--color-border);
  border-radius: 4px;
  background: var(--color-card);
  padding: 4px 6px;
  color: var(--color-text);
  font: inherit;
  min-width: 0;
}
.hs-accelerate select {
  flex: 1 1 140px;
  max-width: 100%;
}
.hs-accelerate input {
  width: 74px;
}
.hs-accel-hint {
  color: var(--color-text-secondary);
  line-height: 1.45;
}
.hs-accel-hint.is-warn {
  color: var(--color-danger, #c4562e);
}
.hs-tool-cost {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.hs-tool-cost em {
  flex-basis: 100%;
}
.illustrated.hs-building {
  border: 0;
  background: none;
  padding: 0;
  gap: 6px;
  justify-content: center;
  min-width: 0;
}
.illustrated .hs-tool-name {
  font-size: 17px;
}
.illustrated .hs-tool-tier,
.illustrated .hs-tool-desc,
.illustrated .hs-tool-cost,
.illustrated .hs-tool-effect {
  font-size: 13px;
}
.illustrated .hs-tool-desc {
  color: var(--color-text-secondary);
}
.illustrated .hs-tool-foot {
  gap: 8px;
  font-size: 13px;
}
.illustrated .hs-tool-foot > .hs-mini {
  min-height: 34px;
  padding-inline: 16px;
  font-size: 13px;
}
.illustrated .hs-tool-cost {
  flex: 1 1 60%;
}
.illustrated .hs-steps {
  max-width: 230px;
}
</style>
