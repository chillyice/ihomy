<template>
  <header class="hs-now">
    <div class="hs-now-top">
      <img class="hs-yard-page-art" :src="yardPageArt.SHOP" alt="" width="36" height="36" />
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.shop.title') }}</b>
      </div>
      <span class="hs-exp-points">{{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }}</span>
    </div>
  </header>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.shop.upgrades') }}</span>
  </h2>
  <div class="hs-upgrade-grid">
    <article class="hs-upgrade-card">
      <header class="hs-upgrade-head">
        <b>{{ $t('games.homestead.queue.title') }}</b>
        <em>{{ $t('games.homestead.shop.queueNow', { n: queueSlots, max: queueMax }) }}</em>
      </header>
      <div class="hs-craft-foot">
        <span v-if="queueExpandCost > 0">{{ $t('games.homestead.shop.coinsCost', { n: compact(queueExpandCost) }) }}</span>
        <span v-else>{{ $t('games.homestead.queue.expandMax', { n: queueMax }) }}</span>
        <button v-if="queueExpandCost > 0" type="button" class="hs-mini is-main" :disabled="busy" @click="expandQueue()">
          {{ $t('games.homestead.shop.queueBuy') }}
        </button>
      </div>
    </article>
  </div>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.shop') }}</span>
  </h2>
  <div class="hs-shop-grid">
    <article v-for="row in shopRows" :key="row.code" class="hs-shop-item">
      <header class="hs-shop-head">
        <button type="button" class="shop-name" :data-hs-item="row.item || row.code" @click="$emit('inspect', row.item || row.code)">
          <ReferenceIcon :code="row.item || row.code" :size="25" />{{ row.name }}
        </button>
        <em>{{ $t('games.homestead.explore.pointsCost', { n: row.points }) }}</em>
      </header>
      <p class="hs-craft-line">{{ row.info }}</p>
      <div class="hs-craft-foot">
        <span>{{ row.ok ? '' : $t('games.homestead.explore.notEnough') }}</span>
        <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="openShopQty(row)">
          {{ $t('games.homestead.explore.exchange') }}
        </button>
      </div>
      <div v-if="shopPanel === row.code" class="hs-qty-panel">
        <QtyPicker
          :model-value="shopQty"
          @update:model-value="$emit('update:shopQty', $event)"
          :max="shopMax(row)"
          :unit-price="row.points"
          :unit="$t('games.homestead.points')"
        />
        <button type="button" class="hs-mini is-main" :disabled="busy" @click="confirmExchange(row)">
          {{ $t('games.homestead.explore.exchange') }}
        </button>
      </div>
    </article>
  </div>
</template>

<script setup>
import { yardPageArt } from './yardPageArt'
import ReferenceIcon from './ReferenceIcon.vue'
// 集市:只放「一次买断、所有技能通用」的永久升级与探险积分兑换,单件加工/洗练/加冕仍留在各个页面
import QtyPicker from '@/components/games/QtyPicker.vue'

defineProps({
  busy: Boolean,
  compact: null,
  points: null,
  queueSlots: Number,
  queueMax: Number,
  queueExpandCost: Number,
  expandQueue: null,
  shopRows: null,
  shopPanel: null,
  shopQty: null,
  shopMax: null,
  openShopQty: null,
  confirmExchange: null,
})
defineEmits(['update:shopQty', 'inspect'])
</script>

<style scoped>
.shop-name {
  cursor: pointer;
  font: inherit;
  font-weight: 700;
  color: inherit;
  text-align: start;
  padding: 0;
  border: none;
  background: none;
}
.shop-name:hover {
  color: var(--gs-accent);
}
.hs-upgrade-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 10px;
}
.hs-upgrade-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: color-mix(in srgb, var(--gs-accent) 5%, var(--color-card));
}
.hs-upgrade-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.hs-upgrade-head em {
  color: var(--color-text-secondary);
  font-size: 12px;
  font-style: normal;
}
.hs-upgrade-card .hs-craft-foot {
  margin-top: auto;
}
</style>
