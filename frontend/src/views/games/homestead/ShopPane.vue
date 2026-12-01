<template>
  <header class="hs-now">
    <div class="hs-now-top">
      <span class="hs-now-icon" aria-hidden="true">🏪</span>
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.shop.title') }}</b>
        <span class="hs-now-sub">{{ $t('games.homestead.shop.hint') }}</span>
      </div>
      <span class="hs-exp-points">{{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }}</span>
    </div>
  </header>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.shop.upgrades') }}</span>
    <em>{{ $t('games.homestead.shop.upgradesHint') }}</em>
  </h2>
  <div class="hs-upgrade-grid">
    <article class="hs-upgrade-card">
      <header class="hs-upgrade-head">
        <b>{{ $t('games.homestead.queue.title') }}</b>
        <em>{{ $t('games.homestead.shop.queueNow', { n: queueSlots, max: queueMax }) }}</em>
      </header>
      <p class="hs-craft-line">{{ $t('games.homestead.shop.queueHint') }}</p>
      <div class="hs-craft-foot">
        <span v-if="queueExpandCost > 0">{{ $t('games.homestead.shop.coinsCost', { n: compact(queueExpandCost) }) }}</span>
        <span v-else>{{ $t('games.homestead.queue.expandMax', { n: queueMax }) }}</span>
        <button v-if="queueExpandCost > 0" type="button" class="hs-mini is-main" :disabled="busy" @click="expandQueue()">
          {{ $t('games.homestead.shop.queueBuy') }}
        </button>
      </div>
    </article>
    <article class="hs-upgrade-card">
      <header class="hs-upgrade-head">
        <b>{{ $t('games.homestead.gear.loadouts') }}</b>
        <em>{{ $t('games.homestead.gear.loadoutUsed', { n: ownedLoadouts.length, max: loadoutMax }) }}</em>
      </header>
      <p class="hs-craft-line">{{ $t('games.homestead.shop.loadoutHint') }}</p>
      <div class="hs-craft-foot">
        <span v-if="nextLoadout">{{ $t('games.homestead.shop.coinsCost', { n: compact(nextLoadout.price) }) }}</span>
        <span v-else>{{ $t('games.homestead.gear.loadoutCap', { n: loadoutMax }) }}</span>
        <button v-if="nextLoadout" type="button" class="hs-mini is-main" :disabled="busy" @click="buyLoadout(nextLoadout.index)">
          {{ $t('games.homestead.shop.loadoutBuy', { n: nextLoadout.index }) }}
        </button>
      </div>
    </article>
  </div>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.shop') }}</span>
    <em>{{ $t('games.homestead.explore.shopHint') }}</em>
  </h2>
  <div class="hs-shop-grid">
    <article v-for="row in shopRows" :key="row.code" class="hs-shop-item">
      <header class="hs-shop-head">
        <b>{{ row.name }}</b>
        <em>{{ $t('games.homestead.explore.pointsCost', { n: row.points }) }}</em>
      </header>
      <p class="hs-craft-line">{{ row.info }}</p>
      <p v-if="row.desc" class="hs-craft-line">{{ row.desc }}</p>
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
// 集市:只放「一次买断、所有技能通用」的永久升级与探险积分兑换,单件加工/洗练/加冕仍留在各个页面
import { computed } from 'vue'
import QtyPicker from '@/components/games/QtyPicker.vue'

const props = defineProps({
  busy: Boolean,
  compact: null,
  points: null,
  queueSlots: Number,
  queueMax: Number,
  queueExpandCost: Number,
  expandQueue: null,
  loadoutRows: { type: Array, default: () => [] },
  loadoutMax: Number,
  buyLoadout: null,
  shopRows: null,
  shopPanel: null,
  shopQty: null,
  shopMax: null,
  openShopQty: null,
  confirmExchange: null,
})
defineEmits(['update:shopQty'])

const ownedLoadouts = computed(() => props.loadoutRows.filter((row) => row.owned))
/** 集市只卖「下一套」,价格由服务端随 loadouts 下发 */
const nextLoadout = computed(() => props.loadoutRows.find((row) => !row.owned) || null)
</script>

<style scoped>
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
