<template>
  <PageHead :art="yardPageArt.SHOP" :title="$t('games.homestead.shop.title')" :desc="$t('games.homestead.pageDesc.SHOP')">
    <span class="hs-page-chip hs-token" data-hs-item="EXPLORE_POINTS">{{
      $t('games.homestead.explore.pointsNow', { n: compact(points) })
    }}</span>
  </PageHead>

  <nav class="hs-page-tabs hs-shop-tabs" :aria-label="$t('games.homestead.shop.tabsLabel')">
    <button
      v-for="tab in shopTabs"
      :key="tab.key"
      type="button"
      class="hs-filter-chip"
      :class="{ 'is-on': activeTab === tab.key && !tab.target, 'is-jump': tab.target }"
      :aria-pressed="!tab.target && activeTab === tab.key"
      @click="selectTab(tab)"
    >
      {{ tab.label }}
      <span v-if="tab.target" class="hs-shop-jump" aria-hidden="true">↗</span>
    </button>
  </nav>
  <p v-if="activeTab !== 'bazaar'" class="desktop-hint hs-shop-tabs-hint">{{ $t('games.homestead.shop.tabsHint') }}</p>

  <BazaarSection
    :initial-market="initialMarket"
    v-if="activeTab === 'bazaar'"
    :markets="bazaarMarkets"
    :reset-text="bazaarResetText"
    :sell-rows="bazaarSellRows"
    :gear-rows="bazaarGearRows"
    :busy="busy"
    :compact="compact"
    :buy-offer="buyBazaarOffer"
    :sell-item="sellItem"
    :sell-gear="sellGear"
    @inspect="$emit('inspect', $event)"
  />

  <section v-else-if="activeTab === 'vouchers'" class="hs-shop-section">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.explore.shop') }}</span>
      <em>{{ $t('games.homestead.shop.vouchersDesc') }}</em>
    </h2>
    <div class="hs-shop-grid">
      <article v-for="row in shopRows" :key="row.code" class="hs-shop-item">
        <header class="hs-shop-head">
          <button type="button" class="shop-name" :data-hs-item="row.item || row.code" @click="$emit('inspect', row.item || row.code)">
            <ReferenceIcon :code="row.item || row.code" :size="25" />{{ row.name }}
          </button>
          <em class="hs-token" data-hs-item="EXPLORE_POINTS">{{ $t('games.homestead.explore.pointsCost', { n: row.points }) }}</em>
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
  </section>

  <section v-else-if="activeTab === 'upgrades'" class="hs-shop-section">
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
        <p class="hs-upgrade-hint">{{ $t('games.homestead.shop.queueHint') }}</p>
        <div class="hs-craft-foot">
          <span v-if="queueExpandCost > 0" class="hs-token" data-hs-item="COIN">{{
            $t('games.homestead.shop.coinsCost', { n: compact(queueExpandCost) })
          }}</span>
          <span v-else>{{ $t('games.homestead.queue.expandMax', { n: queueMax }) }}</span>
          <button v-if="queueExpandCost > 0" type="button" class="hs-mini is-main" :disabled="busy" @click="expandQueue()">
            {{ $t('games.homestead.shop.queueBuy') }}
          </button>
        </div>
      </article>
    </div>
  </section>
</template>

<script setup>
import PageHead from './PageHead.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import BazaarSection from './BazaarSection.vue'
import QtyPicker from '@/components/games/QtyPicker.vue'
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { yardPageArt } from './yardPageArt'

// 集市:按商店分标签页,大集、探险券兑换、永久升级留在本页;
// 委托令牌兑换所、百工渡商行与货船保留原页面,只在这里提供入口
const props = defineProps({
  initialMarket: String,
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
  bazaarMarkets: { type: Array, default: () => [] },
  bazaarResetText: null,
  bazaarSellRows: { type: Array, default: () => [] },
  bazaarGearRows: { type: Array, default: () => [] },
  riverOpen: Boolean,
  buyBazaarOffer: null,
  sellItem: null,
  sellGear: null,
})
const emit = defineEmits(['update:shopQty', 'inspect', 'goto'])
const { t } = useI18n()
const activeTab = ref('bazaar')

const shopTabs = computed(() => {
  const tabs = [
    { key: 'bazaar', label: t('games.homestead.bazaar.title') },
    { key: 'vouchers', label: t('games.homestead.explore.shop') },
    { key: 'upgrades', label: t('games.homestead.shop.upgrades') },
    { key: 'QUEST_EXCHANGE', label: t('games.homestead.shop.questName'), target: 'QUEST_EXCHANGE' },
  ]
  if (props.riverOpen) {
    tabs.push(
      { key: 'RIVER_SHOP', label: t('games.homestead.shop.riverShopName'), target: 'RIVER_SHOP' },
      { key: 'RIVER_CARGO', label: t('games.homestead.shop.riverCargoName'), target: 'RIVER_CARGO' },
    )
  }
  return tabs
})

function selectTab(tab) {
  if (tab.target) {
    emit('goto', tab.target)
    return
  }
  activeTab.value = tab.key
}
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
.hs-shop-tabs {
  margin-bottom: 4px;
}
.hs-shop-tabs .hs-filter-chip.is-jump {
  border-style: dashed;
  color: var(--color-text-secondary);
}
.hs-shop-jump {
  font-size: 10px;
  line-height: 1;
  opacity: 0.75;
}
.hs-shop-tabs-hint {
  margin: 0 0 10px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--color-text-tertiary);
}
.hs-shop-section {
  min-width: 0;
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
.hs-upgrade-hint {
  margin: 0;
  font-size: 11px;
  line-height: 1.5;
  color: var(--color-text-tertiary);
}
.hs-upgrade-card .hs-craft-foot {
  margin-top: auto;
}
</style>
