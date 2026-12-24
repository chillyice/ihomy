<template>
  <article class="hs-tool hs-building" :data-onsite="onsite || undefined" :class="{ 'is-maxed': row.maxed }">
    <div v-if="!onsite" class="hs-tool-head">
      <span class="hs-tool-name"><ReferenceIcon :code="row.code" :size="24" />{{ row.name }}</span>
      <b class="hs-tool-tier">{{ $t('games.homestead.yard.level', { n: row.level, max: row.maxLevel }) }}</b>
    </div>
    <i v-if="!onsite" class="hs-steps"><b v-for="step in row.maxLevel" :key="step" :class="{ 'is-on': step <= row.level }"></b></i>
    <p v-if="row.currentBenefit || row.nextBenefit" class="hs-tool-effect benefit">
      <span v-if="!onsite || row.currentBenefit"
        >{{ $t('games.homestead.yard.level', { n: row.level, max: row.maxLevel }) }} · {{ row.currentBenefit || '—' }}</span
      ><strong v-if="row.nextBenefit"
        >↗ {{ $t('games.homestead.yard.level', { n: row.level + 1, max: row.maxLevel }) }} · {{ row.nextBenefit }}</strong
      >
    </p>
    <p v-else-if="row.effectText" class="hs-tool-effect">{{ row.effectText }}</p>
    <p v-if="row.unlockText" class="hs-tool-desc">{{ row.unlockText }}</p>
    <p v-if="row.scheduleText" class="hs-tool-desc">{{ row.scheduleText }}</p>
    <WorkProgress v-if="row.timer" :timer="row.timer" :label="row.name" :preview-timer="previewTimer" />
    <div v-if="row.phaseText" class="hs-tool-foot site-timing">
      <strong>{{ row.phaseText }}</strong>
      <small v-if="row.phase === 'planning'">{{ book('planningLeft', { time: durationText(timeLeft - remainingMs) }) }}</small>
      <span v-if="Number.isFinite(timeLeft)">{{ book('siteLeft', { time: durationText(timeLeft) }) }}</span
      ><span>{{ row.finishText }}</span>
    </div>
    <div v-if="row.phaseText && row.acceleration" class="hs-accelerate">
      <div class="hs-accel-row">
        <span class="hs-accel-title">{{ $t('games.homestead.yard.accelTitle') }}</span>
        <span>{{ $t('games.homestead.yard.workers', { n: row.workers, max: row.maxWorkers }) }}</span>
        <span>{{ $t('games.homestead.yard.workerTotal', { total: durationText(row.workerTotalMs) }) }}</span>
      </div>

      <section v-if="row.workers < row.maxWorkers" class="hs-accel-block">
        <div class="hs-accel-row hs-accel-head">
          <span class="hs-accel-subtitle">{{ $t('games.homestead.yard.foodPickTitle') }}</span>
          <span class="hs-accel-token" :class="{ 'is-warn': insufficientCoins }">
            <ReferenceIcon code="COIN" :size="17" />{{ coinText }}
          </span>
        </div>
        <small class="hs-accel-hint">{{ $t('games.homestead.yard.foodHint') }}</small>
        <ItemTiles
          v-if="ownedFoodTiles.length"
          class="hs-accel-food-tiles"
          :rows="ownedFoodTiles"
          :selected="foodPick"
          :label="$t('games.homestead.yard.foodPickLabel')"
          @select="pickFood"
        >
          <template #marker="{ row }">
            <span class="hs-accel-need" :class="{ 'is-short': row.short }">{{
              $t('games.homestead.yard.foodNeedBadge', { n: row.need })
            }}</span>
          </template>
        </ItemTiles>
        <small v-else class="hs-accel-hint">{{ $t('games.homestead.yard.noFood') }}</small>
        <details v-if="otherFoodTiles.length" class="hs-accel-more">
          <summary>{{ $t('games.homestead.yard.moreFoods', { n: otherFoodTiles.length }) }}</summary>
          <small class="hs-accel-hint">{{ $t('games.homestead.yard.moreFoodsHint') }}</small>
          <ItemTiles class="hs-accel-food-tiles" :rows="otherFoodTiles" selected="" :label="$t('games.homestead.yard.moreFoodsLabel')">
            <template #marker="{ row }">
              <span class="hs-accel-need">{{ $t('games.homestead.yard.foodNeedBadge', { n: row.need }) }}</span>
            </template>
          </ItemTiles>
        </details>
        <div class="hs-accel-row hs-accel-hire">
          <span v-if="selectedFood" class="hs-accel-cost" :data-hs-item="selectedFood.item">
            <ReferenceIcon :code="selectedFood.item" :size="20" />{{ itemName(selectedFood.item) }} ×{{ selectedFood.needQty }}
          </span>
          <button type="button" class="hs-mini is-main" :disabled="!canHire" @click="hire(row.code)">
            {{ $t('games.homestead.yard.hire') }}
          </button>
        </div>
        <small v-if="insufficientCoins" class="hs-accel-hint is-warn">{{ $t('games.homestead.yard.notEnoughCoins') }}</small>
        <small v-else-if="workerSaved" class="hs-accel-hint">
          {{ $t('games.homestead.yard.workerEstimate', { time: durationText(workerSaved) }) }}
          <template v-if="workerSaved < timeLeft">
            · {{ $t('games.homestead.yard.workerAfter', { time: durationText(timeLeft - workerSaved) }) }}
          </template>
        </small>
      </section>
      <small v-else class="hs-accel-hint">{{ $t('games.homestead.yard.workerFull') }}</small>

      <section class="hs-accel-block">
        <span class="hs-accel-subtitle">{{ $t('games.homestead.yard.investPickTitle') }}</span>
        <ItemTiles
          v-if="investTiles.length"
          class="hs-accel-food-tiles"
          :rows="investTiles"
          :selected="pickedCodes"
          :label="$t('games.homestead.yard.investPickLabel')"
          @select="togglePick"
        >
          <template #marker="{ row }">
            <span v-if="row.pick > 0" class="hs-accel-picked">×{{ row.pick }}</span>
          </template>
        </ItemTiles>
        <small v-else class="hs-accel-hint">{{ $t('games.homestead.yard.noMaterials') }}</small>
        <div v-if="pickedInvest.length" class="hs-accel-picks">
          <span class="hs-accel-subtitle">{{ $t('games.homestead.yard.pickedTitle', { n: pickedCount }) }}</span>
          <div v-for="pick in pickedInvest" :key="pick.item" class="hs-accel-pick-item">
            <span class="hs-accel-pick-name" :data-hs-item="pick.item">
              <ReferenceIcon :code="pick.item" :size="22" />{{ itemName(pick.item) }}
            </span>
            <em class="hs-accel-pick-time"
              >−{{ durationText(Math.min(remainingMs, (effective.find((p) => p.item === pick.item)?.qty || 0) * pick.valueMs)) }}</em
            >
            <div class="hs-stepper">
              <button
                type="button"
                :aria-label="$t('games.homestead.yard.decrease', { name: itemName(pick.item) })"
                :disabled="busy || pick.qty <= 1"
                @click="setPickQty(pick.item, pick.qty - 1)"
              >
                −
              </button>
              <input
                type="text"
                inputmode="numeric"
                pattern="[0-9]*"
                autocomplete="off"
                :value="pick.qty"
                :aria-label="$t('games.homestead.yard.investQtyName', { name: itemName(pick.item) })"
                :disabled="busy"
                @focus="$event.target.select()"
                @input="onPickInput(pick.item, $event, pick.stock)"
                @blur="onPickBlur(pick.item, $event)"
              />
              <button
                type="button"
                :aria-label="$t('games.homestead.yard.increase', { name: itemName(pick.item) })"
                :disabled="busy || pick.qty >= pick.stock"
                @click="setPickQty(pick.item, pick.qty + 1)"
              >
                +
              </button>
            </div>
            <button
              type="button"
              class="hs-mini hs-accel-remove"
              :aria-label="$t('games.homestead.yard.removePick', { name: itemName(pick.item) })"
              :disabled="busy"
              @click="removePick(pick.item)"
            >
              ×
            </button>
          </div>
        </div>
        <small v-if="trimmed && pickedCount" class="hs-accel-hint is-warn" role="status">{{
          book('trimStock', { items: effective.map((p) => itemName(p.item) + ' ×' + p.qty).join(' · ') })
        }}</small>
        <div class="hs-accel-row hs-accel-invest">
          <button
            v-if="pickedInvest.length === 1"
            type="button"
            class="hs-mini fill-stock"
            :disabled="busy || !remainingMs"
            @click="setPickQty(pickedInvest[0].item, Math.ceil(remainingMs / pickedInvest[0].valueMs))"
          >
            {{ book('fillStock') }}
          </button>
          <button type="button" class="hs-mini is-main" :disabled="!canInvest" @click="invest(row.code)">
            {{ pickedCount ? $t('games.homestead.yard.investCount', { n: pickedCount }) : $t('games.homestead.yard.invest') }}
          </button>
        </div>
        <small v-if="investSaved" class="hs-accel-hint">
          {{ $t('games.homestead.yard.investEstimate', { time: durationText(investSaved) }) }}
          <template v-if="investSaved >= timeLeft"> · {{ $t('games.homestead.yard.finishNow') }}</template>
          <template v-else> · {{ $t('games.homestead.yard.investAfter', { time: durationText(timeLeft - investSaved) }) }}</template>
        </small>
        <small class="hs-accel-hint">{{ $t('games.homestead.yard.investHint') }}</small>
      </section>
    </div>
    <strong v-else-if="row.maxed" class="hs-tool-effect">{{ $t('games.homestead.yard.maxed') }}</strong>
    <div v-else class="hs-tool-foot">
      <span class="hs-tool-cost">
        <span v-if="onsite" class="coin-line"
          ><ReferenceIcon code="COIN" :size="18" />{{ $t('games.homestead.coins') }}<small>{{ book('stockNeed') }}</small
          ><b :class="{ shortage: coins < row.requiredCoins }">{{ coins }} / {{ row.requiredCoins }}</b></span
        >
        <template v-else
          ><ReferenceIcon code="COIN" :size="17" /> {{ row.costText }}
          <small v-if="row.requiredCoins">({{ coins }} / {{ row.requiredCoins }})</small></template
        >
        <button
          v-for="m in row.materials"
          type="button"
          :key="m.item"
          class="hs-mini"
          :data-hs-item="m.item"
          @click="$emit('inspect', m.item)"
        >
          <ReferenceIcon :code="m.item" :size="18" />{{ itemName(m.item) }}
          <b :class="{ shortage: (inventory[m.item] || 0) < m.qty }">{{ inventory[m.item] || 0 }} / {{ m.qty }}</b>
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
import { atlasMessages } from './atlasMessages'
import { fitInvestment } from './siteGrowth'
import { computed, inject, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ItemTiles from './ItemTiles.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import WorkProgress from './WorkProgress.vue'
import { workDuration, workClock } from './workProgress'

const props = defineProps({
  onsite: Boolean,
  row: Object,
  inventory: { type: Object, default: () => ({}) },
  itemName: Function,
  busy: Boolean,
  upgradeBuilding: Function,
  hireWorker: Function,
  investBuilding: Function,
  coins: Number,
})
defineEmits(['inspect'])
const tick = inject(workClock, null)
const { t: book } = useI18n({ useScope: 'local', messages: atlasMessages })
const { t, locale } = useI18n()
const durationText = (ms) => workDuration(ms, t)
const itemLabel = (code) => props.itemName?.(code) || code

const foodPick = ref('')
const foodTouched = ref(false)
const investPicks = ref({})

const allFoods = computed(() => props.row.acceleration?.foods || [])
const ownedFoods = computed(() => allFoods.value.filter((food) => Number(food.qty) > 0))
const sufficientFoods = computed(() =>
  ownedFoods.value.filter((food) => Number(food.needQty) > 0 && Number(food.qty) >= Number(food.needQty)),
)
const selectedFood = computed(() => sufficientFoods.value.find((food) => food.item === foodPick.value) || null)
const otherFoods = computed(() =>
  allFoods.value
    .filter((food) => !(Number(food.qty) > 0))
    .slice()
    .sort((a, b) => Number(a.valueMs) - Number(b.valueMs) || String(a.item).localeCompare(String(b.item))),
)

const ownedFoodTiles = computed(() =>
  ownedFoods.value
    .slice()
    .sort((a, b) => {
      const okA = Number(a.needQty) > 0 && Number(a.qty) >= Number(a.needQty)
      const okB = Number(b.needQty) > 0 && Number(b.qty) >= Number(b.needQty)
      if (okA !== okB) return okA ? -1 : 1
      return Number(a.needQty) - Number(b.needQty) || String(a.item).localeCompare(String(b.item))
    })
    .map((food) => {
      const qty = Number(food.qty) || 0
      const need = Number(food.needQty) || 0
      const short = qty < need
      const name = itemLabel(food.item)
      return {
        key: food.item,
        code: food.item,
        item: food.item,
        name,
        badge: qty,
        need,
        short,
        muted: short,
        disabled: short || props.busy,
        tileTitle: short
          ? t('games.homestead.yard.foodShortTile', { name, need, have: qty, short: need - qty })
          : t('games.homestead.yard.foodTile', { name, need, have: qty }),
      }
    }),
)
const otherFoodTiles = computed(() =>
  otherFoods.value.map((food) => {
    const need = Number(food.needQty) || 0
    const name = itemLabel(food.item)
    return {
      key: food.item,
      code: food.item,
      item: food.item,
      name,
      badge: '',
      need,
      muted: true,
      disabled: true,
      tileTitle: t('games.homestead.yard.foodTile', { name, need, have: 0 }),
    }
  }),
)

const investItems = computed(() => props.row.acceleration?.items || [])
const timeLeft = computed(() => {
  const timer = props.row.timer
  return timer && tick ? Math.max(0, timer.start + timer.unit - tick.value) : Infinity
})
const remainingMs = computed(() => Math.min(timeLeft.value, Math.max(0, Number(props.row.acceleration?.remainingMs) || 0)))
const workerSaved = computed(() => Math.min(remainingMs.value, Math.max(0, Number(props.row.acceleration?.workerSavedMs) || 0)))
const coinText = computed(() => Number(props.row.workerCoins || 0).toLocaleString(locale.value))
const insufficientCoins = computed(() => Number(props.coins || 0) < Number(props.row.workerCoins || 0))

watch(
  [() => props.row.code, () => props.row.workers, sufficientFoods],
  () => {
    if (!sufficientFoods.value.some((food) => food.item === foodPick.value)) {
      foodPick.value = sufficientFoods.value[0]?.item || ''
      foodTouched.value = false
    }
  },
  { immediate: true },
)
watch(
  () => props.row.code,
  () => {
    investPicks.value = {}
    foodTouched.value = false
  },
  { immediate: true },
)
watch(
  investItems,
  () => {
    const stock = new Map(investItems.value.map((it) => [it.item, Math.max(1, Number(it.qty) || 1)]))
    const next = {}
    for (const [item, qty] of Object.entries(investPicks.value)) {
      const max = stock.get(item)
      if (max == null) continue
      next[item] = Math.min(max, Math.max(1, Math.floor(Number(qty) || 1)))
    }
    investPicks.value = next
  },
  { immediate: true },
)

const pickedInvest = computed(() =>
  investItems.value
    .map((it) => {
      const qty = Math.floor(Number(investPicks.value[it.item]) || 0)
      if (qty <= 0) return null
      return {
        item: it.item,
        qty,
        stock: Math.max(1, Number(it.qty) || 1),
        valueMs: Number(it.valueMs) || 0,
      }
    })
    .filter(Boolean),
)
const effective = computed(() => fitInvestment(pickedInvest.value, remainingMs.value))
const trimmed = computed(
  () => effective.value.some((p) => p.qty !== investPicks.value[p.item]) || effective.value.length !== pickedInvest.value.length,
)
const pickedCount = computed(() => effective.value.reduce((sum, pick) => sum + pick.qty, 0))
const pickedCodes = computed(() => pickedInvest.value.map((pick) => pick.item))
const investTiles = computed(() =>
  investItems.value.map((it) => {
    const qty = Number(it.qty) || 0
    const pick = Number(investPicks.value[it.item]) || 0
    const valueMs = Number(it.valueMs) || 0
    const name = itemLabel(it.item)
    return {
      key: it.item,
      code: it.item,
      item: it.item,
      name,
      badge: qty,
      pick,
      disabled: props.busy,
      tileTitle: t('games.homestead.yard.investTile', { name, stock: qty, time: durationText(valueMs) }),
    }
  }),
)

const canHire = computed(
  () =>
    !props.busy &&
    !insufficientCoins.value &&
    remainingMs.value > 0 &&
    Number(props.row.workers || 0) < Number(props.row.maxWorkers || 0) &&
    workerSaved.value > 0 &&
    !!selectedFood.value,
)
const canInvest = computed(() => !props.busy && remainingMs.value > 0 && effective.value.length > 0)
const investSaved = computed(() => {
  if (!remainingMs.value) return 0
  const raw = pickedInvest.value.reduce((sum, pick) => sum + pick.qty * pick.valueMs, 0)
  return Math.min(remainingMs.value, raw)
})
const previewSaved = computed(() => {
  let saved = investSaved.value
  if (foodTouched.value && canHire.value && workerSaved.value > 0) {
    saved += Math.min(Math.max(0, remainingMs.value - saved), workerSaved.value)
  }
  return Math.min(remainingMs.value, saved)
})
const previewTimer = computed(() => {
  const timer = props.row.timer
  if (!timer || !(previewSaved.value > 0)) return null
  return { ...timer, start: timer.start - previewSaved.value }
})

function pickFood(row) {
  if (props.busy || row.disabled) return
  foodPick.value = row.item || row.code
  foodTouched.value = true
}
async function hire(code) {
  if (!canHire.value || !selectedFood.value) return
  const result = await props.hireWorker?.(code, selectedFood.value.item)
  if (result) foodTouched.value = false
}
function togglePick(row) {
  if (props.busy || row.disabled) return
  const item = row.item || row.code
  if (investPicks.value[item]) removePick(item)
  else investPicks.value = { ...investPicks.value, [item]: 1 }
}
function setPickQty(item, qty) {
  if (props.busy) return
  const row = investItems.value.find((it) => it.item === item)
  const max = Math.max(1, Number(row?.qty) || 1)
  const next = Math.min(max, Math.max(1, Math.floor(Number(qty) || 1)))
  investPicks.value = { ...investPicks.value, [item]: next }
}
function onPickInput(item, event, max) {
  const digits = String(event.target.value || '').replace(/\D/g, '')
  if (!digits) return
  const qty = Math.min(max, Math.max(1, Number(digits)))
  investPicks.value = { ...investPicks.value, [item]: qty }
  if (event.target.value !== String(qty)) event.target.value = String(qty)
}
function onPickBlur(item, event) {
  event.target.value = String(Math.max(1, Number(investPicks.value[item]) || 1))
}
function removePick(item) {
  if (props.busy) return
  const next = { ...investPicks.value }
  delete next[item]
  investPicks.value = next
}
async function invest(code) {
  if (!canInvest.value) return
  const items = effective.value.map((pick) => ({ item: pick.item, qty: pick.qty }))
  const result = await props.investBuilding?.(code, items)
  if (result) investPicks.value = {}
}
</script>

<style scoped>
.benefit {
  display: grid;
  gap: 4px;
}
.benefit strong {
  color: var(--gs-accent);
}
.shortage {
  color: var(--color-danger);
}
.hs-tool-foot {
  flex-wrap: wrap;
}
.hs-accelerate {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
  min-width: 0;
  padding-top: 8px;
  border-top: 1px dashed var(--color-border);
  font-size: 12px;
}
.hs-accel-block {
  display: grid;
  gap: 6px;
  min-width: 0;
}
.hs-accel-block + .hs-accel-block {
  padding-top: 8px;
  border-top: 1px dashed var(--color-border);
}
.hs-accel-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.hs-accel-head {
  justify-content: space-between;
}
.hs-accel-title,
.hs-accel-subtitle {
  font-weight: 600;
}
.hs-accel-token,
.hs-accel-cost,
.hs-accel-pick-name {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
  font-variant-numeric: tabular-nums;
}
.hs-accel-token.is-warn {
  color: var(--color-danger, #c4562e);
}
.hs-accelerate .hs-accel-food-tiles {
  max-height: 240px;
  overflow-y: auto;
  padding: 2px;
}
.hs-accelerate .hs-accel-more {
  min-width: 0;
}
.hs-accelerate .hs-accel-more summary {
  cursor: pointer;
  font-weight: 600;
  line-height: 1.5;
  color: var(--gs-accent);
}
.hs-accelerate .hs-accel-more[open] summary {
  margin-bottom: 4px;
}
.hs-accelerate .hs-accel-more .hs-accel-hint {
  display: block;
  margin-bottom: 4px;
}
.hs-accel-hire {
  justify-content: space-between;
}
.hs-accel-picks {
  display: grid;
  gap: 5px;
  padding: 7px 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: color-mix(in srgb, var(--color-card) 70%, transparent);
}
.hs-accel-pick-item {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto auto;
  align-items: center;
  gap: 6px;
}
.hs-accel-pick-name {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.hs-accel-pick-time {
  font-style: normal;
  font-weight: 700;
  color: var(--gs-accent);
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.hs-accelerate input {
  border: 1px solid var(--color-border);
  border-radius: 4px;
  background: var(--color-card);
  padding: 4px 6px;
  color: var(--color-text);
  font: inherit;
  min-width: 0;
}
.hs-stepper {
  display: inline-flex;
  align-items: center;
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-card);
}
.hs-stepper button {
  width: 26px;
  height: 28px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--color-text);
  font: inherit;
  font-size: 15px;
  font-weight: 700;
  cursor: pointer;
}
.hs-stepper button:disabled {
  cursor: default;
  opacity: 0.4;
}
.hs-accelerate .hs-stepper input {
  width: 38px;
  height: 28px;
  padding: 0;
  border: 0;
  border-inline: 1px solid var(--color-border);
  border-radius: 0;
  background: transparent;
  font-size: 12px;
  text-align: center;
  box-sizing: border-box;
}
.hs-accel-remove {
  min-width: 26px;
  padding: 0;
  line-height: 1;
}
.hs-accel-hint {
  color: var(--color-text-secondary);
  line-height: 1.45;
}
.hs-accel-hint.is-warn {
  color: var(--color-danger, #c4562e);
}
.hs-accel-need,
.hs-accel-picked {
  position: absolute;
  top: 2px;
  right: 3px;
  z-index: 2;
  padding: 0 4px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-card) 82%, transparent);
  color: var(--gs-accent);
  font-size: 9px;
  font-weight: 800;
  line-height: 14px;
  font-variant-numeric: tabular-nums;
  text-shadow: 0 1px 2px var(--color-card);
  pointer-events: none;
}
.hs-accel-need.is-short {
  color: var(--color-danger, #c4562e);
}
.hs-accel-picked {
  background: var(--gs-accent);
  color: white;
  text-shadow: none;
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

.hs-tool-foot.site-timing {
  display: flex;
  flex-wrap: wrap;
  white-space: normal;
  line-height: 1.55;
  gap: 4px 12px;
}
.site-timing small {
  flex-basis: 100%;
  order: 1;
  overflow-wrap: anywhere;
}

.hs-tool.hs-building[data-onsite] {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  padding: 0;
  gap: 7px;
  border: 0;
  background: none;
  box-shadow: none;
}
[data-onsite] :is(.hs-tool-effect, .hs-tool-desc, .hs-tool-cost, .hs-tool-foot) {
  font-size: 14px;
  line-height: 1.55;
}
[data-onsite] .hs-tool-desc {
  color: var(--color-text-secondary);
}
[data-onsite] .benefit strong {
  color: var(--color-brand);
}
[data-onsite] .hs-tool-foot:not(.site-timing),
[data-onsite] .hs-tool-cost {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  width: 100%;
  gap: 6px;
}
[data-onsite] .hs-tool-cost {
  border-top: 1px solid var(--color-border);
  padding-top: 8px;
}
.coin-line {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}
[data-onsite] .coin-line {
  padding: 0 10px;
  gap: 6px;
  font-size: 13px;
}
.coin-line small {
  text-align: right;
  font-size: 12px;
  color: var(--color-text-secondary);
}
[data-onsite] .hs-tool-cost :is(button, em) {
  grid-column: 1/-1;
  font-size: 13px;
}
[data-onsite] .hs-tool-cost button {
  display: flex;
  align-items: center;
  gap: 6px;
  justify-content: flex-start;
  background: var(--color-bg-2);
  min-height: 36px;
  border: none;
  padding: 6px 10px;
}
[data-onsite] .hs-tool-cost b:last-child {
  margin-left: auto;
}
[data-onsite] .hs-tool-foot > .hs-mini.is-main {
  width: 100%;
  min-height: 42px;
  font-size: 16px;
  background: #993e24;
  color: #fff4d7;
  border: 1px solid #78320d;
  box-shadow: inset 0 0 0 2px #e6bb78;
}
[data-onsite] .hs-tool-foot > .hs-mini.is-main:disabled {
  background: var(--color-bg-2);
  color: var(--color-text-tertiary);
  border-color: var(--color-border);
  box-shadow: none;
  opacity: 1;
}
</style>
