<template>
  <h2 class="hs-pane-title">
    <img v-if="serviceArt" class="hs-heading-art" :src="serviceArt" alt="" width="44" height="44" />
    <span>{{ $t(serviceMode ? modeLabel(serviceMode) : 'games.homestead.bag') }}</span>
    <em v-if="!serviceMode && itemKinds">{{ $t('games.homestead.kinds', { n: itemKinds }) }}</em>
  </h2>
  <section v-if="!serviceMode && meals.length" class="bag-meals">
    <strong>{{ saleLabel('active', { n: meals.length, max: mealLimits.active }) }}</strong>
    <div v-for="buff in meals" :key="buff.item" :data-hs-item="buff.item">
      <span><ReferenceIcon :code="buff.item" />{{ buff.name }} · {{ buff.effect }}</span>
      <b>{{ buff.timeLeft }}</b>
    </div>
  </section>
  <template v-if="!serviceMode">
    <section v-if="walletRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.CURRENCY') }}</h3>
      <ItemTiles :rows="walletRows" selected="" :label="$t('games.homestead.bagSection.CURRENCY')" @select="openWallet" />
    </section>
    <section v-if="chestRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.CHEST') }}</h3>
      <ItemTiles :rows="chestRows" selected="" :label="$t('games.homestead.bagSection.CHEST')" @select="openChest">
        <template #default="{ row }">
          <ReferenceIcon :code="row.code" :size="28" />
          <span class="hs-tile-name">{{ row.name }}</span>
          <small v-if="row.badge" class="hs-tile-count">{{ row.badge }}</small>
        </template>
      </ItemTiles>
    </section>
    <section v-if="ownedToolRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.TOOL') }}</h3>
      <ItemTiles :rows="ownedToolRows" selected="" :label="$t('games.homestead.bagSection.TOOL')" @select="pickOwned" />
    </section>
    <section v-if="ownedGearRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.GEAR') }}</h3>
      <ItemTiles :rows="ownedGearRows" selected="" :label="$t('games.homestead.bagSection.GEAR')" @select="pickOwned" />
    </section>
    <p v-if="!itemSections.length && !ownedToolRows.length && !ownedGearRows.length" class="hs-empty">
      {{ $t('games.homestead.bagEmpty') }}
    </p>
  </template>
  <p v-if="serviceMode && !visibleGroups.length" class="hs-empty">
    {{ $t('games.homestead.services.empty') }}
  </p>
  <div v-if="serviceMode ? visibleGroups.length : itemSections.length" :class="serviceMode ? 'hs-service' : 'hs-bench'">
    <div v-if="!serviceMode">
      <section v-for="group in itemSections" :key="group.category" class="hs-bag-group">
        <h3 class="hs-sub">{{ $t('games.homestead.bagSection.' + group.category) }}</h3>
        <ItemTiles
          :rows="group.rows.map((row) => ({ ...row, badge: compact(row.qty) }))"
          :selected="item?.code"
          :label="$t('games.homestead.bagSection.' + group.category)"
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
    <div v-if="serviceMode && item" class="hs-item-acts">
      <button type="button" class="hs-mini" :disabled="busy" :data-hs-item="item.code" @click="serviceOpen = true">
        <ReferenceIcon :code="item.code" />{{ item.name }} · {{ $t(modeLabel(serviceMode)) }} ↗
      </button>
    </div>
    <!-- 背包与服务共用同一份报价、数量和确认动作。 -->
    <component
      v-if="item"
      :is="serviceMode ? ActionDialog : 'div'"
      :class="{ 'hs-inspector': !serviceMode }"
      v-bind="serviceMode ? { modelValue: serviceOpen, title: item.name } : {}"
      @update:model-value="serviceOpen = $event"
    >
      <div class="bag-heading">
        <h3 v-if="!serviceMode" :data-hs-item="item.code"><ReferenceIcon :code="item.code" :size="26" />{{ item.name }}</h3>
        <b>{{ saleLabel('have', { n: item.qty }) }}</b>
        <button class="hs-mini" @click="$emit('inspect', item.code)">{{ $t('games.homestead.workshop.itemGuide') }}</button>
      </div>
      <button
        v-if="!serviceMode && /^P2_\w+_T[1-9]_(CARE|FIELD|WORK)_ITEM$/.test(item.code)"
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
        <button
          v-if="!serviceMode && item.kitchenPrice > 0"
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
          v-if="serviceMode !== 'CONVERT' && item.price > 0"
          class="hs-mini"
          :aria-pressed="!!quote"
          :disabled="busy"
          @click="openQty(item, 'SELL')"
        >
          {{ serviceMode ? saleLabel('direct') : $t('games.homestead.sell') }}
        </button>
        <button
          v-if="!serviceMode && item.consumable"
          type="button"
          class="hs-mini"
          :aria-pressed="!!activePanel && shownMode === 'USE'"
          :disabled="busy"
          @click="openQty(item, 'USE')"
        >
          {{ $t('games.homestead.use') }}
        </button>
        <button
          v-if="!serviceMode && item.packLabel"
          type="button"
          class="hs-mini"
          :disabled="busy"
          @click="$emit('pack', item.category, item.code)"
        >
          {{ item.packLabel }}
        </button>
        <button
          v-if="serviceMode !== 'TRADE' && item.directedSwap?.length"
          type="button"
          class="hs-mini"
          :aria-pressed="!!activePanel && shownMode === 'CONVERT'"
          :disabled="busy"
          @click="openQty(item, 'CONVERT')"
        >
          {{ $t(modeLabel('CONVERT')) }}
        </button>
        <button
          v-if="serviceMode !== 'CONVERT' && item.bargainRateBp > 0"
          type="button"
          class="hs-mini"
          :disabled="busy"
          :aria-pressed="!!activePanel && shownMode === 'TRADE'"
          @click="openQty(item, 'TRADE')"
        >
          {{ $t(modeLabel('TRADE')) }}
        </button>
      </div>
      <p v-if="serviceMode === 'TRADE' && !activePanel" class="hs-item-buff">{{ saleLabel('offer') }}</p>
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
    </component>
  </div>
  <section v-if="!serviceMode && marketOrders.length" class="hs-market">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.market.title') }}</span>
      <em>{{ marketResetText }}</em>
    </h2>
    <p class="hs-market-hint">{{ $t('games.homestead.market.hint', { p: marketBonusPercent, n: market.quota }) }}</p>
    <div v-for="row in marketOrders" :key="row.code" class="hs-market-row" :class="{ 'is-done': !row.remaining }" :data-hs-item="row.code">
      <span class="hs-market-name"><ReferenceIcon :code="row.code" />{{ row.name }}</span>
      <b class="hs-market-price">{{ compact(row.price) }}</b>
      <span class="hs-market-left">
        {{ row.remaining ? $t('games.homestead.market.left', { n: row.remaining }) : $t('games.homestead.market.soldOut') }}
      </span>
    </div>
  </section>

  <ActionDialog v-if="walletDetail" v-model="walletOpen" :title="walletDetail.name">
    <div class="wallet-detail">
      <p class="wallet-balance">
        <span class="wallet-icon" aria-hidden="true">{{ walletDetail.icon }}</span>
        <b>{{ $t('games.homestead.bagWallet.balance', { n: compact(walletDetail.qty) }) }}</b>
      </p>
      <p class="wallet-desc">{{ $t('games.homestead.bagWallet.' + walletDetail.code + '.desc') }}</p>
      <div class="hs-item-acts">
        <button v-if="walletDetail.code !== 'COIN'" type="button" class="hs-mini is-main" @click="goWallet(walletDetail.code)">
          {{ $t('games.homestead.bagWallet.' + walletDetail.code + '.action') }} ↗
        </button>
        <button type="button" class="hs-mini" @click="walletOpen = false">
          {{ $t('common.close') }}
        </button>
      </div>
    </div>
  </ActionDialog>
  <ActionDialog v-if="chestDetail" v-model="chestOpen" :title="chestDetail.name">
    <div class="wallet-detail">
      <p class="wallet-chest">
        <ReferenceIcon :code="chestDetail.code" :size="44" />
        <b>{{ $t('games.homestead.explore.pointsCost', { n: chestDetail.points }) }}</b>
      </p>
      <p class="wallet-desc">{{ chestDetail.desc }}</p>
      <p v-if="chestDetail.info" class="wallet-desc">{{ chestDetail.info }}</p>
      <p class="wallet-note">{{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }}</p>
      <div class="hs-item-acts">
        <button type="button" class="hs-mini is-main" @click="goChest(chestDetail.code)">
          {{ $t('games.homestead.bagWallet.CHEST.action') }} ↗
        </button>
        <button type="button" class="hs-mini" @click="chestOpen = false">
          {{ $t('common.close') }}
        </button>
      </div>
    </div>
  </ActionDialog>
</template>

<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
// 物品页:赶集 + 背包分组。卖/用都开数量选择器;随身行囊在装备页。
import QtyPicker from '@/components/games/QtyPicker.vue'
import { directSale, kitchenLimit, kitchenSale } from './directSale'
import { mealBuffs, bargainRange, bargainUnit, swapTotals } from '@/utils/games/homesteadBag'
import { clampQty } from '@/utils/games/qty'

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
      offer: '直售立即到账，议价占用工作位。',
      total: '{name} ×{qty} · {coins} 铜板 · 余 {left}',
      supply: '客栈供货 · {n} 铜/份',
      applySUPPLY: '供货 {qty} 份',
      kitchenQuota: '共用赶集额度 · 今日还收 {n} 份',
      soldOut: '客栈今日已收满',
      applySELL: '确认卖出 {qty} 件',
      applyUSE: '确认使用 {qty} 份',
      applyTRADE: '开始议价 {qty} 件',
      applyCONVERT: '确认换 {qty} 批',
      have: '持有 {n}',
      servings: '最多 {n} 份',
      limit: '最多 {n} 件',
      batches: '最多 {n} 批',
      active: '饮食增益 {n}/{max}',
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
      direct: 'Sell now',
      offer: 'Sell instantly or use a work slot to bargain.',
      total: '{qty} × {name} · {coins} coins · {left} left',
      supply: 'Supply inn · {n} coins each',
      applySUPPLY: 'Deliver {qty}',
      kitchenQuota: 'Shared market quota · {n} left today',
      soldOut: 'Inn quota reached',
      applySELL: 'Confirm sale of {qty}',
      applyUSE: 'Use {qty} servings',
      applyTRADE: 'Bargain for {qty}',
      applyCONVERT: 'Swap {qty} batches',
      have: 'Owned {n}',
      servings: 'Up to {n} servings',
      limit: 'Up to {n}',
      batches: 'Up to {n} batches',
      active: 'Food and drink {n}/{max}',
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
const selected = ref('')
// 换物/换钱选中物品就弹详情弹窗;页内只留虚线选物区和空闲提示卡
const serviceOpen = ref(false)
const emit = defineEmits(['update:qtyValue', 'inspect', 'swap-target', 'cargo', 'pack', 'wallet', 'chest'])
const props = defineProps({
  bagGroups: null,
  mealQuote: Object,
  aidHint: String,
  bagAvailable: Object,
  mealLimits: Object,
  buffRows: Array,
  durationText: Function,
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
  points: null,
  questInfo: null,
  redeemFind: Function,
  pane: null,
  qtyMax: null,
  qtyPanel: null,
  queueFull: Boolean,
  qtyValue: null,
  riverOpen: Boolean,
  serviceMode: { type: String, default: '' },
  serviceArt: String,
  initialSale: Object,
  serviceEtaText: Function,
  serviceTool: { type: Object, default: null },
  shopRows: { type: Array, default: () => [] },
  toolRows: { type: Array, default: () => [] },
  gearRows: { type: Array, default: () => [] },
  wallet: Object,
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
// 物品页展示口径:食物/饮品/消耗品/素材;素材合并 MATERIAL、PRODUCT、RARE
const ITEM_SECTIONS = [
  ['FOOD', ['FOOD']],
  ['DRINK', ['DRINK']],
  ['CONSUMABLE', ['SUPPLY', 'BOOSTER', 'REPAIR', 'BOOK']],
  ['MATERIAL', ['MATERIAL', 'PRODUCT', 'RARE']],
]
const itemSections = computed(() => {
  if (props.serviceMode) return visibleGroups.value
  const allRows = (props.bagGroups || []).flatMap((group) => group.rows)
  return ITEM_SECTIONS.map(([category, kinds]) => ({
    category,
    rows: allRows.filter((row) => kinds.includes(row.category || 'MATERIAL')),
  })).filter((group) => group.rows.length)
})
const rows = computed(() => (props.serviceMode ? visibleGroups.value : itemSections.value).flatMap((group) => group.rows))
// 服务页要先从选择框挑物品;普通背包仍默认展示第一件的详情
const item = computed(() => rows.value.find((row) => row.code === selected.value) || (props.serviceMode ? null : rows.value[0]))
const walletRows = computed(() => {
  const rows = [
    { code: 'COIN', icon: '🪙', qty: Number(props.coins) || 0 },
    { code: 'EXPLORE_POINTS', icon: '⭐', qty: Number(props.points) || 0 },
    { code: 'TASK_TOKEN', icon: '🎟', qty: Number(props.questInfo?.taskToken) || 0 },
    { code: 'QUEST_POINTS', icon: '🎁', qty: Number(props.questInfo?.points) || 0 },
  ]
  if (props.riverOpen) {
    rows.push(
      { code: 'TICKETS', icon: '🎫', qty: Number(props.wallet?.tickets) || 0 },
      { code: 'SHELLS', icon: '🐚', qty: Number(props.wallet?.shells) || 0 },
    )
  }
  return rows.map((row) => ({
    key: 'CUR:' + row.code,
    code: row.code,
    name: t('games.homestead.bagWallet.' + row.code + '.name'),
    icon: row.icon,
    qty: row.qty,
    badge: props.compact(row.qty),
  }))
})
const chestRows = computed(() =>
  (props.shopRows || [])
    .filter((row) => String(row.kind) === 'CHEST')
    .map((row) => ({
      key: 'CHEST:' + row.code,
      code: row.code,
      name: row.name,
      points: Number(row.points) || 0,
      info: row.info,
      desc: row.desc,
      badge: t('games.homestead.bagWallet.chestCost', { n: props.compact(Number(row.points) || 0) }),
    })),
)
const walletOpen = ref(false)
const walletCode = ref('')
const walletDetail = computed(() => walletRows.value.find((row) => row.code === walletCode.value) || null)
const chestOpen = ref(false)
const chestCode = ref('')
const chestDetail = computed(() => chestRows.value.find((row) => row.code === chestCode.value) || null)
function openWallet(row) {
  walletCode.value = row.code
  walletOpen.value = true
}
function openChest(row) {
  chestCode.value = row.code
  chestOpen.value = true
}
function goWallet(code) {
  walletOpen.value = false
  emit('wallet', code)
}
function goChest(code) {
  chestOpen.value = false
  emit('chest', code)
}
const meals = computed(() => mealBuffs(props.buffRows))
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
onMounted(() => {
  const sale = props.initialSale
  if (props.serviceMode !== 'TRADE' || !sale || !(sale.qty > 0)) return
  const row = rows.value.find((row) => row.code === sale.code)
  const order = directSale(row, props.marketOrders, sale.qty)
  if (!order) return
  pickService(row.code, 'SELL')
  emit('update:qtyValue', order.count)
})
const pickCount = computed(() => rows.value.length)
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
function pickService(code, mode = props.serviceMode) {
  selected.value = code
  if (item.value && (props.qtyPanel?.code !== code || props.qtyPanel.mode !== mode)) props.openQty(item.value, mode)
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
    CONVERT: 'games.homestead.services.convert',
    TRADE: 'games.homestead.services.bargain',
  })[mode]
</script>

<style scoped>
.bag-heading,
.bag-meals > div {
  display: flex;
  align-items: center;
  gap: 4px 10px;
  flex-wrap: wrap;
  justify-content: space-between;
}
.bag-heading h3 {
  flex: 1 1 auto;
  margin: 0;
}
.bag-meals {
  display: grid;
  gap: 4px;
  padding: 0 2px 6px;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.bag-meals b,
.bag-heading b {
  color: var(--gs-accent);
  font-variant-numeric: tabular-nums;
  font-size: 12px;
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
.wallet-detail {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.wallet-balance,
.wallet-chest {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.wallet-balance b,
.wallet-chest b {
  color: var(--gs-accent);
  font-size: 15px;
  font-variant-numeric: tabular-nums;
}
.wallet-icon {
  font-size: 26px;
  line-height: 1;
}
.wallet-desc,
.wallet-note {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
}
.wallet-note {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.wallet-detail .hs-item-acts {
  margin-top: 2px;
}
</style>
