<template>
  <CarryDock
    v-if="carryBags.length"
    :bags="carryBags"
    :carryables="carryables"
    :auto-used-text="carryAutoText"
    :busy="busy"
    @pack="packCarry"
    @unpack="unpackCarry"
    @use="useCarry"
  />

  <section v-if="marketOrders.length" class="hs-market">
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

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.bag') }}</span>
    <em v-if="itemKinds">{{ $t('games.homestead.kinds', { n: itemKinds }) }}</em>
  </h2>
  <p v-if="!bagGroups.length" class="hs-empty">{{ $t('games.homestead.bagEmpty') }}</p>
  <section v-for="group in bagGroups" :key="group.category" class="hs-bag-group">
    <h3 class="hs-sub">{{ $t('games.homestead.category.' + group.category) }}</h3>
    <div class="hs-bag-grid">
      <div v-for="item in group.rows" :key="item.code" class="hs-item">
        <div class="hs-item-top">
          <span class="hs-item-name">{{ item.name }}</span>
          <b class="hs-item-qty">×{{ compact(item.qty) }}</b>
          <span class="hs-item-price" :class="{ 'is-market': item.boosted }">
            {{ $t('games.homestead.sellPrice', { n: compact(item.price) }) }}
          </span>
        </div>
        <p v-if="item.buffText" class="hs-item-buff">{{ item.buffText }}</p>
        <div class="hs-item-acts">
          <button type="button" class="hs-mini" :disabled="busy" @click="openQty(item, 'SELL')">
            {{ $t('games.homestead.sell') }}
          </button>
          <button v-if="item.consumable" type="button" class="hs-mini is-main" :disabled="busy" @click="openQty(item, 'USE')">
            {{ $t('games.homestead.use') }}
          </button>
        </div>
        <div v-if="qtyPanel && qtyPanel.code === item.code" class="hs-qty-panel">
          <QtyPicker
            :model-value="qtyValue"
            @update:model-value="$emit('update:qtyValue', $event)"
            :max="qtyMax"
            :unit-price="qtyPanel.mode === 'SELL' ? item.price : 0"
            :unit="$t('games.homestead.coins')"
            :hint="$t('games.homestead.qtyHint', { n: qtyMax })"
          />
          <button type="button" class="hs-mini is-main" :disabled="busy" @click="confirmQty">
            {{ qtyPanel.mode === 'SELL' ? $t('games.homestead.sell') : $t('games.homestead.use') }}
          </button>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
// 物品页:随身段 + 赶集 + 背包分组。卖/用都开数量选择器,随身装填走 CarryDock 事件。
import CarryDock from '@/components/games/CarryDock.vue'
import QtyPicker from '@/components/games/QtyPicker.vue'

defineEmits(['update:qtyValue'])
defineProps({
  bagGroups: null,
  busy: null,
  carryAutoText: null,
  carryBags: null,
  carryables: null,
  coins: null,
  compact: null,
  confirmQty: null,
  itemKinds: null,
  market: null,
  marketBonusPercent: null,
  marketOrders: null,
  marketResetText: null,
  openQty: null,
  packCarry: null,
  pane: null,
  qtyMax: null,
  qtyPanel: null,
  qtyValue: null,
  unpackCarry: null,
  useCarry: null,
})
</script>
