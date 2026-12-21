<template>
  <div class="bag-actions">
    <FindRedemption
      v-if="item.redeemTargets?.length"
      :item="item"
      :busy="busy"
      :queue-full="queueFull"
      :service-eta-text="serviceEtaText"
      @redeem="redeemFind"
    />
    <div class="hs-item-acts">
      <button
        v-if="/^P2_\w+_T[1-9]_(CARE|FIELD|WORK)_ITEM$/.test(item.code)"
        type="button"
        class="hs-mini"
        @click="$emit('cargo', item.code)"
      >
        {{ $t('games.homestead.river.shipHere') }}
      </button>
      <button
        v-if="item.kitchenPrice > 0"
        type="button"
        class="hs-mini"
        :aria-pressed="shownMode === 'SUPPLY'"
        :disabled="busy || !kitchenLimit(market)"
        @click="openQty(item, 'SUPPLY')"
      >
        {{ kitchenLimit(market) ? saleLabel('supply', { n: Number(item.kitchenPrice).toLocaleString() }) : saleLabel('soldOut') }}
      </button>
      <button
        type="button"
        v-if="item.price > 0"
        class="hs-mini"
        :aria-pressed="shownMode === 'SELL'"
        :disabled="busy"
        @click="openQty(item, 'SELL')"
      >
        {{ $t('games.homestead.sell') }}
      </button>
      <button
        v-if="item.consumable"
        type="button"
        class="hs-mini"
        :aria-pressed="!!activePanel && shownMode === 'USE'"
        :disabled="busy"
        @click="openQty(item, 'USE')"
      >
        {{ $t('games.homestead.use') }}
      </button>
      <button v-if="item.packLabel" type="button" class="hs-mini" :disabled="busy" @click="$emit('pack', item.category, item.code)">
        {{ item.packLabel }}
      </button>
      <button
        v-if="item.directedSwap?.length"
        type="button"
        class="hs-mini"
        :aria-pressed="!!activePanel && shownMode === 'CONVERT'"
        :disabled="busy"
        @click="openQty(item, 'CONVERT')"
      >
        {{ $t(modeLabel('CONVERT')) }}
      </button>
      <button
        v-if="item.bargainRateBp > 0"
        type="button"
        class="hs-mini"
        :disabled="busy"
        :aria-pressed="!!activePanel && shownMode === 'TRADE'"
        @click="openQty(item, 'TRADE')"
      >
        {{ $t(modeLabel('TRADE')) }}
      </button>
    </div>
    <div v-if="activePanel" class="hs-qty-panel">
      <template v-if="qtyPanel.mode === 'CONVERT'">
        <label class="hs-recipe-line">
          {{ $t('games.homestead.remake.swapTarget') }}
          <select :value="qtyPanel.targetItemCode" @change="pickSwapTarget($event.target.value)">
            <option v-for="offer in item.directedSwap" :key="offer.targetItemCode" :value="offer.targetItemCode">
              {{ offer.name }} ×{{ offer.targetQty }}
            </option>
          </select>
        </label>
        <p v-if="swapOffer" class="hs-item-buff">{{ swapQuote }}</p>
      </template>
      <p v-if="swapLocked" class="bag-note">
        {{ $t('games.homestead.queue.lockedSwap', { level: item.tradeLevel, need: item.swapLevel }) }}
      </p>
      <QtyPicker
        v-if="qtyMax > 0 && !swapLocked && !mealQuote?.instant"
        :model-value="qtyValue"
        @update:model-value="$emit('update:qtyValue', $event)"
        :max="qtyMax"
        :unit-price="swapOffer?.coins || 0"
        :unit="$t('games.homestead.coins')"
        :hint="saleLabel(qtyPanel.mode === 'CONVERT' ? 'batches' : qtyPanel.mode === 'USE' ? 'servings' : 'limit', { n: qtyMax })"
      />
      <div v-if="!swapLocked" class="bag-summary">
        <template v-if="qtyPanel.mode === 'USE' && mealQuote">
          <p v-if="mealQuote.instant" :class="{ 'bag-note': aidHint }">
            {{ aidHint || (mealQuote.maxHp ? $t('games.homestead.arena.health', { hp: mealQuote.hp, max: mealQuote.maxHp }) : '') }}
          </p>
          <p v-else-if="mealQuote.full" class="bag-note">
            {{ saleLabel('full', { n: mealLimits.active, time: durationText(mealQuote.wait) }) }}
          </p>
          <p v-else-if="!mealQuote.count" class="bag-note">
            {{ saleLabel('cap', { cap: durationText(mealLimits.durationMs), time: durationText(mealQuote.wait) }) }}
          </p>
          <template v-else>
            <p v-if="mealQuote.remaining">
              {{ saleLabel('renew', { left: durationText(mealQuote.remaining), time: durationText(mealQuote.added) }) }}
            </p>
            <b>{{ saleLabel('duration', { time: durationText(mealQuote.after), left: item.qty - mealQuote.count }) }}</b>
            <p v-if="mealQuote.weaker" class="bag-note">
              {{ $t('games.homestead.growth.mealWeaker', { old: mealQuote.oldBp / 100, next: mealQuote.newBp / 100 }) }}
            </p>
          </template>
        </template>
        <template v-if="swapOffer">
          <b v-if="swapTotal"
            ><ReferenceIcon :code="item.code" :data-hs-item="item.code" />{{ item.name }} ×{{ swapTotal.give }} →
            <ReferenceIcon :code="swapOffer.targetItemCode" :data-hs-item="swapOffer.targetItemCode" />{{ swapOffer.name }} ×{{
              swapTotal.receive
            }}</b
          >
          <p v-if="swapTotal">{{ saleLabel('keep', { name: item.name, n: swapTotal.left }) }}</p>
          <p v-else class="bag-note">
            {{ saleLabel('short', { n: Math.max(0, swapOffer.sourceQty - item.qty), coins: Math.max(0, swapOffer.coins - coins) }) }}
          </p>
        </template>
        <template v-if="bargain">
          <b>{{ saleLabel('range', { low: bargain.low, high: bargain.high, direct: quickAmount }) }}</b>
          <p>{{ bargainHint }}</p>
        </template>
        <p v-if="serviceOrder && qtyMax > 0">{{ serviceEtaText(qtyPanel.mode, item.tier, count) }}</p>
        <p v-if="shownMode === 'SUPPLY'">{{ saleLabel('kitchenQuota', { n: kitchenLimit(market) }) }}</p>
        <p v-if="quote" aria-live="polite">{{ saleDetails }}</p>
        <template
          v-if="
            bagAvailable &&
            (bagAvailable.reserved || bagAvailable.free < qtyMax || (bagAvailable.tail != null && bagAvailable.tail < qtyMax))
          "
        >
          <p :class="{ 'bag-note': count > bagAvailable.free }">
            <template v-if="bagAvailable.reserved">{{ $t('games.homestead.queue.reserved', { n: bagAvailable.reserved }) }} · </template>
            {{ $t('games.homestead.queue.' + (swapOffer ? 'safeBatches' : 'safeNow'), { n: bagAvailable.free }) }}
          </p>
          <p v-if="bagAvailable.tail != null" :class="{ 'bag-note': count > bagAvailable.tail }">
            {{ $t('games.homestead.queue.' + (swapOffer ? 'tailSwap' : 'tailOffer'), { n: bagAvailable.tail }) }}
            <template v-if="bagAvailable.left != null && count <= bagAvailable.tail">
              · {{ $t('games.homestead.queue.tailRemain', { name: item.name, n: bagAvailable.left }) }}</template
            >
          </p>
          <div class="bag-fit">
            <button
              v-if="bagAvailable.free && count !== bagAvailable.free"
              type="button"
              class="hs-mini"
              :disabled="busy"
              @click="$emit('update:qtyValue', bagAvailable.free)"
            >
              {{ $t('games.homestead.queue.fitSafe') }}
            </button>
            <button
              v-if="bagAvailable.tail && bagAvailable.tail !== bagAvailable.free && count !== bagAvailable.tail"
              type="button"
              class="hs-mini"
              :disabled="busy"
              @click="$emit('update:qtyValue', bagAvailable.tail)"
            >
              {{ $t('games.homestead.queue.useTail') }}
            </button>
          </div>
        </template>
      </div>
      <button v-if="qtyMax > 0 && !swapLocked" type="button" class="hs-mini is-main" :disabled="busy" @click="confirmQty()">
        {{ mealQuote?.instant ? $t('games.homestead.meal.aid') : saleLabel('apply' + qtyPanel.mode, { qty: count }) }}
      </button>
      <button
        v-if="serviceOrder && qtyMax > 0 && !swapLocked"
        type="button"
        class="hs-mini"
        :disabled="busy || queueFull || qtyMax < 1"
        @click="confirmQty(true)"
      >
        {{ $t('games.homestead.queue.add') }}
      </button>
    </div>
  </div>
</template>
<script setup>
import { computed, toRef } from 'vue'
import { useI18n } from 'vue-i18n'
import ReferenceIcon from './ReferenceIcon.vue'
import FindRedemption from './FindRedemption.vue'
import QtyPicker from '@/components/games/QtyPicker.vue'
import { directSale, kitchenLimit, kitchenSale } from './directSale'
import { bargainRange, bargainUnit, swapTotals } from '@/utils/games/homesteadBag'
import { clampQty } from '@/utils/games/qty'
const { t } = useI18n({ useScope: 'global' })
const { t: saleLabel } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      total: '{name} ×{qty} · {coins} 铜板 · 余 {left}',
      supply: '客栈供货 · {n} 铜/份',
      applySUPPLY: '供货 {qty} 份',
      kitchenQuota: '共用赶集额度 · 今日还收 {n} 份',
      soldOut: '客栈今日已收满',
      applySELL: '确认卖出 {qty} 件',
      applyUSE: '确认使用 {qty} 份',
      applyTRADE: '开始议价 {qty} 件',
      applyCONVERT: '确认换 {qty} 批',
      servings: '最多 {n} 份',
      limit: '最多 {n} 件',
      batches: '最多 {n} 批',
      full: '已用满 {n} 种，{time} 后空出一个位置。可以给同一种料理续时。',
      cap: '最多保留 {cap}，{time} 后可再用一份。',
      renew: '还剩 {left}，本次续时 {time}',
      duration: '使用后持续 {time} · 余 {left} 份',
      keep: '换完还剩 {name} ×{n}',
      short: '凑一批还差 {n} 件物品、{coins} 铜板。',
      range: '议价 {low}–{high} 铜板 · 直售 {direct}',
      income: '已含加成 {extra} 铜板',
      extra: '{p}% 再得 1 铜板',
      bargainPrice: '谈成 {rate}% · 每件 {hit} 铜板{chance}，未成 {miss} 铜板',
      credit: '首件谈成含旧余额',
    },
    en: {
      total: '{qty} × {name} · {coins} coins · {left} left',
      supply: 'Supply inn · {n} coins each',
      applySUPPLY: 'Deliver {qty}',
      kitchenQuota: 'Shared market quota · {n} left today',
      soldOut: 'Inn quota reached',
      applySELL: 'Confirm sale of {qty}',
      applyUSE: 'Use {qty} servings',
      applyTRADE: 'Bargain for {qty}',
      applyCONVERT: 'Swap {qty} batches',
      servings: 'Up to {n} servings',
      limit: 'Up to {n}',
      batches: 'Up to {n} batches',
      full: 'All {n} slots are occupied. A slot opens in {time}. You can still renew an active meal.',
      cap: 'Maximum duration is {cap}. Use another serving in {time}.',
      renew: '{left} left, adding {time}',
      duration: 'Lasts {time} in total · {left} servings left',
      keep: 'Keep {n} × {name}',
      short: 'One batch needs {n} more items and {coins} more coins.',
      range: 'Bargain {low}–{high} coins · Sell now for {direct}',
      income: 'Includes {extra} bonus coins',
      extra: '{p}% chance of 1 more coin',
      bargainPrice: '{rate}% success · {hit} coins each{chance}, {miss} on failure',
      credit: 'Old credit applies to the first success',
    },
  },
})

const emit = defineEmits(['update:qtyValue', 'swap-target', 'cargo', 'pack'])
const props = defineProps({
  item: { type: Object, required: true },
  mealQuote: Object,
  aidHint: String,
  bagAvailable: Object,
  mealLimits: Object,
  durationText: Function,
  busy: null,
  coins: null,
  compact: null,
  confirmQty: null,
  market: null,
  marketOrders: null,
  openQty: null,
  redeemFind: Function,
  qtyMax: null,
  qtyPanel: null,
  queueFull: Boolean,
  qtyValue: null,
  serviceEtaText: Function,
})
const item = toRef(props, 'item')
const activePanel = computed(() => (props.qtyPanel && props.qtyPanel.code === item.value?.code ? props.qtyPanel : null))
const count = computed(() => (props.qtyMax > 0 ? clampQty(props.qtyValue, { max: props.qtyMax }) : 0))
const serviceOrder = computed(() => ['TRADE', 'CONVERT'].includes(activePanel.value?.mode))
const bargain = computed(() => (activePanel.value?.mode === 'TRADE' ? bargainRange(item.value, count.value) : null))
const quickAmount = computed(() => {
  const quick = directSale(item.value, props.marketOrders, count.value)
  if (!quick) return '—'
  return quick.carryBp ? quick.coins + '–' + (quick.coins + 1) : quick.coins
})
const bargainHint = computed(() => {
  const row = item.value
  if (!row) return ''
  const first = bargainUnit(row)
  if (!first) return ''
  const legacy = row.sellCarryBp > 0 && count.value > 1
  const unit = legacy ? bargainUnit(row, 0) : first
  const hint = saleLabel('bargainPrice', {
    rate: row.bargainRateBp / 100,
    hit: unit.hit,
    chance: unit.chance ? ' + ' + saleLabel('extra', { p: unit.chance }) : '',
    miss: unit.miss,
  })
  return legacy ? hint + ' · ' + saleLabel('credit') : hint
})
const quote = computed(() => {
  if (activePanel.value?.mode === 'SUPPLY') return kitchenSale(item.value, props.market, props.qtyValue)
  return activePanel.value?.mode === 'SELL' ? directSale(item.value, props.marketOrders, props.qtyValue) : null
})
const saleDetails = computed(() => {
  const row = item.value
  const sale = quote.value
  if (!sale || !row) return ''
  const total = saleLabel('total', {
    name: row.name,
    qty: sale.count,
    coins: sale.coins.toLocaleString(),
    left: sale.left.toLocaleString(),
  })
  return [total, sale.extra && saleLabel('income', { extra: sale.extra }), sale.carryBp && saleLabel('extra', { p: sale.carryBp / 100 })]
    .filter(Boolean)
    .join(' · ')
})
const swapOffer = computed(() =>
  props.qtyPanel?.mode === 'CONVERT'
    ? item.value?.directedSwap?.find((offer) => offer.targetItemCode === props.qtyPanel.targetItemCode)
    : undefined,
)
const swapLocked = computed(() => !!swapOffer.value && !swapOffer.value.legacy && item.value.tradeLevel < item.value.swapLevel)
const swapTotal = computed(() => swapTotals(item.value, swapOffer.value, count.value))
const swapQuote = computed(() =>
  swapOffer.value
    ? t(swapOffer.value.legacy ? 'games.homestead.remake.reclaimQuote' : 'games.homestead.remake.swapQuote', {
        source: props.compact(swapOffer.value.sourceQty),
        target: props.compact(swapOffer.value.targetQty),
        coins: props.compact(swapOffer.value.coins),
      })
    : '',
)
function pickSwapTarget(target) {
  emit('swap-target', target)
  emit('update:qtyValue', 1)
}
const shownMode = computed(() => (props.qtyPanel?.code === item.value?.code ? props.qtyPanel?.mode : null))
const modeLabel = (mode) =>
  ({
    CONVERT: 'games.homestead.services.convert',
    TRADE: 'games.homestead.services.bargain',
  })[mode]
</script>

<style scoped>
.bag-actions {
  display: grid;
  gap: 10px;
}
.hs-item-acts:empty {
  display: none;
}
.hs-item-acts [aria-pressed='true'] {
  border-color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 15%, var(--color-card));
}
.bag-summary {
  flex: 1 0 100%;
  min-width: 0;
  display: grid;
  gap: 3px;
  font-size: 12px;
  color: var(--color-text-secondary);
  line-height: 1.55;
  font-variant-numeric: tabular-nums;
}
.bag-summary p {
  margin: 0;
}
.bag-summary b {
  color: var(--gs-accent);
  font-size: 13px;
}
.bag-fit {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.bag-fit:empty {
  display: none;
}
.bag-note {
  margin: 0;
  line-height: 1.55;
  font-size: 12px;
  color: var(--color-warning);
}
</style>
