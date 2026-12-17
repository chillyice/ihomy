<template>
  <h2 class="hs-pane-title">
    <img v-if="serviceArt" class="hs-heading-art" :src="serviceArt" alt="" width="44" height="44" />
    <span>{{ $t(serviceMode ? modeLabel(serviceMode) : 'games.homestead.bag') }}</span>
    <em v-if="!serviceMode && itemKinds">{{ $t('games.homestead.kinds', { n: itemKinds }) }}</em>
  </h2>
  <p v-if="!visibleGroups.length" class="hs-empty">
    {{ $t(serviceMode ? 'games.homestead.services.empty' : 'games.homestead.bagEmpty') }}
  </p>
  <div v-if="visibleGroups.length" :class="serviceMode ? 'hs-service' : 'hs-bench'">
    <div v-if="!serviceMode">
      <section v-for="group in visibleGroups" :key="group.category" class="hs-bag-group">
        <h3 class="hs-sub">{{ $t('games.homestead.category.' + group.category) }}</h3>
        <ItemTiles
          :rows="group.rows.map((row) => ({ ...row, badge: compact(row.qty) }))"
          :selected="item?.code"
          :label="$t('games.homestead.category.' + group.category)"
          @select="selected = $event.code"
        />
      </section>
    </div>
    <div v-else class="hs-picker-col">
      <!-- 助手工具是服务加成的大头:没制作也要占一格,让玩家知道这门服务该做什么 -->
      <section v-if="serviceTool" class="hs-bag-group hs-service-tool">
        <h3 class="hs-sub">
          {{ $t('games.homestead.services.toolTitle') }}
          <em>{{ serviceTool.tier > 0 ? 'T' + serviceTool.tier : $t('games.homestead.services.toolMissing') }}</em>
        </h3>
        <ItemTiles
          :rows="[
            {
              key: 'TOOL:' + serviceTool.code,
              code: serviceTool.code,
              name: serviceTool.name,
              tier: serviceTool.tier,
              badge: serviceTool.tier > 0 ? 'T' + serviceTool.tier : '',
              muted: !serviceTool.tier,
            },
          ]"
          :dashed="!serviceTool.tier"
          selected=""
          :label="$t('games.homestead.services.toolTitle')"
          @select="pickOwned"
        />
        <p class="hs-empty">
          {{ serviceTool.tier > 0 ? serviceTool.effectText : $t('games.homestead.services.toolHint') }}
        </p>
        <p v-if="serviceTool.tier > 0 && serviceTool.wornSlot !== 'WEAPON'" class="hs-empty">
          {{ $t('games.homestead.services.toolWearHint') }}
        </p>
      </section>
      <ItemPicker
        :model-value="selected"
        :label="$t('games.homestead.picker.item')"
        :placeholder="$t('games.homestead.picker.choose', { n: pickCount })"
        :groups="pickerGroups"
        @update:model-value="pickService"
      />
    </div>
    <div v-if="item && !serviceMode" class="hs-inspector">
      <h3>{{ item.name }}</h3>
      <button class="hs-mini" @click="$emit('inspect', item.code)">{{ $t('games.homestead.workshop.itemGuide') }}</button>
      <button
        v-if="/^P2_\w+_T[1-9]_(CARE|FIELD|WORK)_ITEM$/.test(item.code)"
        type="button"
        class="hs-mini"
        @click="$emit('cargo', item.code)"
      >
        {{ $t('games.homestead.river.shipHere') }}
      </button>
      <p v-if="!serviceMode && item.price > 0">{{ $t('games.homestead.sellPrice', { n: compact(item.price) }) }}</p>
      <p v-if="item.buffText" class="hs-item-buff">{{ item.buffText }}</p>
      <FindRedemption
        v-if="!serviceMode && item.redeemTargets?.length"
        :item="item"
        :busy="busy"
        :queue-full="queueFull"
        :service-eta-text="serviceEtaText"
        @redeem="redeemFind"
      />
      <div class="hs-item-acts">
        <button type="button" v-if="!serviceMode && item.price > 0" class="hs-mini" :disabled="busy" @click="openQty(item, 'SELL')">
          {{ $t('games.homestead.sell') }}
        </button>
        <button v-if="!serviceMode && item.consumable" type="button" class="hs-mini is-main" :disabled="busy" @click="openQty(item, 'USE')">
          {{ $t('games.homestead.use') }}
        </button>
        <button
          v-if="serviceMode !== 'TRADE' && item.directedSwap?.length"
          type="button"
          class="hs-mini"
          :disabled="busy || item.directedSwap.every((offer) => coins < offer.coins)"
          @click="openQty(item, 'CONVERT')"
        >
          {{ $t(modeLabel('CONVERT')) }}
        </button>
        <button
          v-if="serviceMode !== 'CONVERT' && item.bargainRateBp > 0"
          type="button"
          class="hs-mini"
          :disabled="busy"
          @click="openQty(item, 'TRADE')"
        >
          {{ $t(modeLabel('TRADE')) }}
        </button>
      </div>
      <p v-if="shownMode === 'TRADE'">{{ bargainHint }}</p>
      <div v-if="qtyPanel && qtyPanel.code === item.code" class="hs-qty-panel">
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
        <QtyPicker
          :model-value="qtyValue"
          @update:model-value="$emit('update:qtyValue', $event)"
          :max="qtyMax"
          :unit-price="swapOffer?.coins || 0"
          :unit="$t('games.homestead.coins')"
          :hint="$t('games.homestead.qtyHint', { n: qtyMax })"
        />
        <p v-if="qtyPanel.mode === 'CONVERT' || qtyPanel.mode === 'TRADE'" class="hs-item-buff">
          {{ $t('games.homestead.serviceJob.etaHint', { eta: serviceEtaText(qtyPanel.mode, item.tier, qtyValue) }) }}
        </p>
        <p v-if="quote" class="hs-item-buff" aria-live="polite">
          {{ saleDetails }}
        </p>
        <button type="button" class="hs-mini is-main" :disabled="busy || qtyMax < 1" @click="confirmQty()">
          {{ quote ? saleLabel('submit', { qty: quote.count }) : $t(modeLabel(qtyPanel.mode)) }}
        </button>
        <button
          v-if="qtyPanel.mode === 'CONVERT' || qtyPanel.mode === 'TRADE'"
          type="button"
          class="hs-mini"
          :disabled="busy || queueFull || qtyMax < 1"
          @click="confirmQty(true)"
        >
          {{ $t('games.homestead.queue.add') }}
        </button>
      </div>
    </div>
    <!-- 还没挑物品时也留一张常驻操作卡:虚线框是选物品的地方,开工按钮不跟着选择消失;关掉弹窗后可从这张卡再打开 -->
    <div v-else-if="serviceMode" class="hs-inspector is-idle">
      <h3>{{ item ? item.name : $t('games.homestead.picker.idleTitle') }}</h3>
      <p class="hs-empty">{{ $t('games.homestead.picker.itemHint') }}</p>
      <div class="hs-item-acts">
        <button v-if="item" type="button" class="hs-mini is-main" :disabled="busy" @click="serviceOpen = true">
          {{ $t(modeLabel(serviceMode)) }}
        </button>
        <button v-else type="button" class="hs-mini is-main" disabled>{{ $t(modeLabel(serviceMode)) }}</button>
      </div>
    </div>
    <!-- 换物/换钱:点虚线方框里的物品弹窗看详情与开工按钮,页内只留选物区 -->
    <ActionDialog v-if="serviceMode" v-model="serviceOpen" :title="item?.name || ''">
      <template v-if="item">
        <button class="hs-mini" @click="$emit('inspect', item.code)">{{ $t('games.homestead.workshop.itemGuide') }}</button>
        <p v-if="item.buffText" class="hs-item-buff">{{ item.buffText }}</p>
        <div class="hs-item-acts">
          <button
            v-if="serviceMode === 'TRADE' && item.price > 0"
            type="button"
            class="hs-mini"
            :aria-pressed="!!quote"
            :disabled="busy"
            @click="openQty(item, 'SELL')"
          >
            {{ saleLabel('direct') }}
          </button>
          <button
            v-if="serviceMode !== 'TRADE' && item.directedSwap?.length"
            type="button"
            class="hs-mini"
            :disabled="busy || item.directedSwap.every((offer) => coins < offer.coins)"
            @click="openQty(item, 'CONVERT')"
          >
            {{ $t(modeLabel('CONVERT')) }}
          </button>
          <button
            v-if="serviceMode !== 'CONVERT' && item.bargainRateBp > 0"
            type="button"
            class="hs-mini"
            :disabled="busy"
            @click="openQty(item, 'TRADE')"
          >
            {{ $t(modeLabel('TRADE')) }}
          </button>
        </div>
        <p v-if="serviceMode === 'TRADE'" class="hs-item-buff">{{ saleLabel('offer') }}</p>
        <p v-if="shownMode === 'TRADE'" class="hs-item-buff">
          {{ bargainHint }}
        </p>
        <div v-if="qtyPanel && qtyPanel.code === item.code" class="hs-qty-panel">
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
          <QtyPicker
            :model-value="qtyValue"
            @update:model-value="$emit('update:qtyValue', $event)"
            :max="qtyMax"
            :unit-price="swapOffer?.coins || 0"
            :unit="$t('games.homestead.coins')"
            :hint="$t('games.homestead.qtyHint', { n: qtyMax })"
          />
          <p v-if="qtyPanel.mode === 'CONVERT' || qtyPanel.mode === 'TRADE'" class="hs-item-buff">
            {{ $t('games.homestead.serviceJob.etaHint', { eta: serviceEtaText(qtyPanel.mode, item.tier, qtyValue) }) }}
          </p>
          <p v-if="quote" class="hs-item-buff" aria-live="polite">
            {{ saleDetails }}
          </p>
          <button type="button" class="hs-mini is-main" :disabled="busy || qtyMax < 1" @click="confirmQty()">
            {{ quote ? saleLabel('submit', { qty: quote.count }) : $t(modeLabel(qtyPanel.mode)) }}
          </button>
          <button
            v-if="qtyPanel.mode === 'CONVERT' || qtyPanel.mode === 'TRADE'"
            type="button"
            class="hs-mini"
            :disabled="busy || queueFull || qtyMax < 1"
            @click="confirmQty(true)"
          >
            {{ $t('games.homestead.queue.add') }}
          </button>
        </div>
      </template>
    </ActionDialog>
  </div>
  <section v-if="!serviceMode && ownedToolRows.length" class="hs-bag-group">
    <h3 class="hs-sub">{{ $t('games.homestead.category.TOOL') }}</h3>
    <ItemTiles :rows="ownedToolRows" selected="" :label="$t('games.homestead.category.TOOL')" @select="pickOwned" />
  </section>
  <section v-if="!serviceMode && ownedGearRows.length" class="hs-bag-group">
    <h3 class="hs-sub">{{ $t('games.homestead.category.GEAR') }}</h3>
    <ItemTiles :rows="ownedGearRows" selected="" :label="$t('games.homestead.category.GEAR')" @select="pickOwned" />
  </section>

  <section v-if="!serviceMode && marketOrders.length" class="hs-market">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.market.title') }}</span>
      <em>{{ marketResetText }}</em>
    </h2>
    <p class="hs-market-hint">{{ $t('games.homestead.market.hint', { p: marketBonusPercent, n: market.quota }) }}</p>
    <div v-for="row in marketOrders" :key="row.code" class="hs-market-row" :class="{ 'is-done': !row.remaining }">
      <span class="hs-market-name">{{ row.name }}</span>
      <b class="hs-market-price">{{ compact(row.price) }}</b>
      <span class="hs-market-left">
        {{ row.remaining ? $t('games.homestead.market.left', { n: row.remaining }) : $t('games.homestead.market.soldOut') }}
      </span>
    </div>
  </section>
</template>

<script setup>
// 物品页:赶集 + 背包分组。卖/用都开数量选择器;随身行囊在装备页。
import QtyPicker from '@/components/games/QtyPicker.vue'
import { directSale } from './directSale'

import ItemTiles from './ItemTiles.vue'
import ItemPicker from './ItemPicker.vue'
import ActionDialog from './ActionDialog.vue'
import { ref, computed, watch, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import FindRedemption from './FindRedemption.vue'
const { t } = useI18n({ useScope: 'global' })
const { t: saleLabel } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      direct: '直接卖出',
      offer: '直售立即到账，不占工作位。议价需要时间，成交价会有高低。',
      total: '卖出 {name} ×{qty}，预计到账 {coins} 铜板，剩余 {left} 件。',
      submit: '确认卖出 {qty} 件',
      income: '卖价 +{rate}% · 本单含额外 {extra} 铜板。余数 {previous} → {next}，累计满 1 铜板自动到账。',
      premium: '谈成时额外溢价 +{rate}%，不足 1 铜板的加成会累计。目前余数 {carry} 铜板。',
    },
    en: {
      direct: 'Sell now',
      offer: 'Sell now without using a work slot, or spend time bargaining for a variable price.',
      total: 'Sell {qty} × {name} for about {coins} coins. Keep {left}.',
      submit: 'Confirm sale of {qty}',
      income: '+{rate}% price · Includes {extra} bonus coins. Remainder {previous} → {next}. Each whole coin is paid automatically.',
      premium: 'Successful bargains earn an extra {rate}%. Fractions add up to whole coins. Current remainder {carry}.',
    },
  },
})
const selected = ref('')
// 换物/换钱选中物品就弹详情弹窗;页内只留虚线选物区和空闲提示卡
const serviceOpen = ref(false)
const emit = defineEmits(['update:qtyValue', 'inspect', 'swap-target', 'cargo'])
const props = defineProps({
  bagGroups: null,
  busy: null,
  coins: null,
  compact: null,
  confirmQty: null,
  itemKinds: null,
  market: null,
  marketBonusPercent: null,
  marketOrders: null,
  marketResetText: null,
  openQty: null,
  redeemFind: Function,
  pane: null,
  qtyMax: null,
  qtyPanel: null,
  queueFull: Boolean,
  qtyValue: null,
  serviceMode: { type: String, default: '' },
  serviceArt: String,
  initialSale: Object,
  serviceEtaText: Function,
  serviceTool: { type: Object, default: null },
  toolRows: { type: Array, default: () => [] },
  gearRows: { type: Array, default: () => [] },
})
const visibleGroups = computed(() => {
  if (!props.serviceMode) return props.bagGroups
  return props.bagGroups
    .map((group) => ({
      ...group,
      rows: group.rows.filter((row) => (props.serviceMode === 'CONVERT' ? row.directedSwap?.length : row.bargainRateBp > 0)),
    }))
    .filter((group) => group.rows.length)
})
const rows = computed(() => visibleGroups.value.flatMap((group) => group.rows))
// 服务页要先从选择框挑物品;普通背包仍默认展示第一件的详情
const item = computed(
  () => rows.value.find((row) => row.code === selected.value) || (props.serviceMode ? null : visibleGroups.value[0]?.rows[0]),
)
const bargainHint = computed(() => {
  const row = item.value
  if (!row) return ''
  const premium = Number(row.bargainPremiumBp) || 0
  const hint = t('games.homestead.services.bargainHint', {
    rate: row.bargainRateBp / 100,
    hit: (15000 + premium) / 100,
    miss: Math.min(10000, 7000 + (Number(row.bargainSaveBp) || 0)) / 100,
  })
  return premium ? hint + ' ' + saleLabel('premium', { rate: premium / 100, carry: (row.sellCarryBp || 0) / 10000 }) : hint
})
const quote = computed(() =>
  props.qtyPanel?.mode === 'SELL' && props.qtyPanel.code === item.value?.code
    ? directSale(item.value, props.marketOrders, props.qtyValue)
    : null,
)
const saleDetails = computed(() => {
  const row = item.value
  const sale = quote.value
  if (!sale || !row) return ''
  const total = saleLabel('total', { name: row.name, qty: sale.count, coins: sale.coins, left: sale.left })
  return row.sellBonusBp > 0 || row.sellCarryBp > 0
    ? total +
        ' ' +
        saleLabel('income', {
          rate: (row.sellBonusBp || 0) / 100,
          extra: sale.extra,
          previous: (row.sellCarryBp || 0) / 10000,
          next: sale.carryBp / 10000,
        })
    : total
})
onMounted(() => {
  const sale = props.initialSale
  if (props.serviceMode !== 'TRADE' || !sale || !(sale.qty > 0)) return
  const row = rows.value.find((row) => row.code === sale.code)
  const order = directSale(row, props.marketOrders, sale.qty)
  if (!order) return
  pickService(row.code)
  props.openQty(row, 'SELL')
  emit('update:qtyValue', order.count)
})
const pickCount = computed(() => rows.value.length)
const swapOffer = computed(() =>
  props.qtyPanel?.mode === 'CONVERT'
    ? item.value?.directedSwap?.find((offer) => offer.targetItemCode === props.qtyPanel.targetItemCode)
    : undefined,
)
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
const pickerGroups = computed(() =>
  visibleGroups.value.map((group) => ({
    key: group.category,
    name: t('games.homestead.category.' + group.category),
    rows: group.rows.map((row) => ({ key: row.code, name: row.name, badge: '×' + row.qty, tier: row.tier })),
  })),
)
// 换物台与议价出售各是一份可选清单,切过去要重新挑
watch(
  () => props.serviceMode,
  () => {
    selected.value = ''
    serviceOpen.value = false
  },
)
// 确认开工后数量面板收起,弹窗跟着关掉;取消也是同一个收尾
watch(
  () => props.qtyPanel,
  (now, before) => {
    if (before && !now) serviceOpen.value = false
  },
)
function pickService(code) {
  selected.value = code
  serviceOpen.value = true
}

/** 工具与装备也是产物,并进物品栏一起看;工具只展示阶数,不吃买卖按钮 */
const ownedToolRows = computed(() =>
  (props.toolRows || [])
    .filter((row) => Number(row.tier) > 0)
    .map((row) => ({ key: 'TOOL:' + row.code, code: row.code, name: row.name, tier: row.tier, badge: 'T' + row.tier })),
)
const ownedGearRows = computed(() =>
  (props.gearRows || []).map((row) => ({
    key: 'GEAR:' + row.id,
    code: row.code,
    name: row.name,
    badge: row.carryTier ? 'T' + row.carryTier : Number(row.enhance) > 0 ? '+' + row.enhance : '',
  })),
)
function pickOwned(row) {
  emit('inspect', row.code)
}

const shownMode = computed(() => (props.qtyPanel?.code === item.value?.code ? props.qtyPanel?.mode : props.serviceMode))
const modeLabel = (mode) =>
  ({
    SELL: 'games.homestead.sell',
    USE: 'games.homestead.use',
    CONVERT: 'games.homestead.services.convert',
    TRADE: 'games.homestead.services.bargain',
  })[mode]
</script>
