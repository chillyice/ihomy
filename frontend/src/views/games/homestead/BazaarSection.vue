<template>
  <div class="hs-bazaar" :class="themeClass">
    <details class="hs-bazaar-hint">
      <summary>{{ t('games.homestead.bazaar.title') }} · {{ t('games.homestead.bazaar.marketsLabel') }}</summary>
      {{ t('games.homestead.bazaar.hint') }}
    </details>

    <p v-if="!markets.length" class="hs-empty">{{ t('games.homestead.bazaar.empty') }}</p>
    <template v-else>
      <nav class="hs-page-tabs hs-bazaar-tabs" :aria-label="t('games.homestead.bazaar.marketsLabel')">
        <button
          v-for="market in markets"
          :key="market.id"
          type="button"
          class="hs-filter-chip"
          :class="{ 'is-on': activeId === market.id, 'is-closed': !market.open }"
          :aria-pressed="activeId === market.id"
          @click="selectMarket(market.id)"
        >
          {{ market.name }}
          <small class="hs-bazaar-tab-state">{{
            market.open ? t('games.homestead.bazaar.openShort') : t('games.homestead.bazaar.closedShort')
          }}</small>
        </button>
      </nav>

      <template v-if="activeMarket">
        <header class="hs-bazaar-hero">
          <div class="hs-bazaar-hero-top">
            <h2 class="hs-pane-title">
              <span>{{ activeMarket.name }}</span>
              <em>{{ activeMarket.schedule }}</em>
            </h2>
            <span class="hs-bazaar-state" :class="{ 'is-open': activeMarket.open }">
              {{ activeMarket.open ? t('games.homestead.bazaar.openNow') : t('games.homestead.bazaar.closedNow') }}
            </span>
          </div>
          <p class="hs-bazaar-hint">{{ activeMarket.desc }}</p>
          <p v-if="activeMarket.open && resetText" class="hs-bazaar-reset">{{ resetText }}</p>
        </header>

        <p v-if="!activeMarket.open" class="hs-empty hs-bazaar-closed">
          {{ t('games.homestead.bazaar.closedHint', { name: activeMarket.name, when: nextOpenText }) }}
        </p>
        <template v-else>
          <nav class="stall-switch">
            <button
              v-for="key in ['all', 'basic', 'gear', 'rare', 'sellTitle']"
              :key="key"
              type="button"
              class="hs-filter-chip"
              :disabled="!counts[key] && key !== 'all' && key !== 'sellTitle'"
              :aria-pressed="stall === key"
              :class="{ 'is-on': stall === key }"
              @click="stall = key"
            >
              {{ t('games.homestead.bazaar.' + (key === 'all' ? 'title' : key)) }} <small>{{ counts[key] }}</small>
            </button>
          </nav>
          <p v-if="!activeMarket.offers.length" class="hs-empty">{{ t('games.homestead.bazaar.empty') }}</p>
          <template v-else>
            <div v-show="shows('basic')" class="hs-bazaar-group">
              <header class="hs-bazaar-group-head">
                <b>{{ t('games.homestead.bazaar.basic') }}</b>
                <span>{{ t('games.homestead.bazaar.basicHint', { n: basicOffers.length, max: basicMax }) }}</span>
              </header>
              <div class="hs-bazaar-grid">
                <article v-for="offer in basicOffers" :key="offer.code" class="hs-bazaar-item">
                  <header class="hs-bazaar-head">
                    <button type="button" class="hs-bazaar-name" :data-hs-item="offer.itemCode" @click="$emit('inspect', offer.itemCode)">
                      <ReferenceIcon :code="offer.itemCode" :size="22" />{{ offer.name }}
                    </button>
                    <em class="hs-token" data-hs-item="COIN">{{ compact(offer.price) }}</em>
                  </header>
                  <div class="hs-bazaar-tags">
                    <span class="hs-bazaar-tag">{{ t('games.homestead.bazaar.stock', { n: offer.maxQty }) }}</span>
                  </div>
                  <div class="hs-craft-foot">
                    <span v-if="!offer.affordable" class="hs-bazaar-lack">{{ t('games.homestead.bazaar.notEnough') }}</span>
                    <span v-else class="hs-bazaar-have">{{ t('games.homestead.bazaar.price', { n: compact(offer.price) }) }}</span>
                    <button type="button" class="hs-mini is-main" :disabled="busy || !offer.affordable" @click="openBuy(offer)">
                      {{ t('games.homestead.bazaar.buy') }}
                    </button>
                  </div>
                  <div v-if="buyPanel === offer.code" class="hs-qty-panel">
                    <QtyPicker v-model="buyQty" :max="offer.affordable" :unit-price="offer.price" :unit="coinUnit" />
                    <button type="button" class="hs-mini is-main" :disabled="busy" @click="confirmBuy(offer)">
                      {{ t('games.homestead.bazaar.confirmBuy') }}
                    </button>
                  </div>
                </article>
              </div>
            </div>

            <div v-show="shows('gear')" v-if="gearOffers.length" class="hs-bazaar-group">
              <header class="hs-bazaar-group-head">
                <b>{{ t('games.homestead.bazaar.gear') }}</b>
                <span>{{ t('games.homestead.bazaar.gearHint', { n: gearOffers.length }) }}</span>
              </header>
              <div class="hs-bazaar-grid">
                <article v-for="offer in gearOffers" :key="offer.code" class="hs-bazaar-item">
                  <header class="hs-bazaar-head">
                    <button type="button" class="hs-bazaar-name" :data-hs-item="offer.itemCode" @click="$emit('inspect', offer.itemCode)">
                      <ReferenceIcon :code="offer.itemCode" :size="22" />{{ offer.name }}
                    </button>
                    <em class="hs-token" data-hs-item="COIN">{{ compact(offer.price) }}</em>
                  </header>
                  <div class="hs-bazaar-tags">
                    <span v-if="offer.qualityName" class="hs-bazaar-tag is-quality">{{ offer.qualityName }}</span>
                    <span class="hs-bazaar-tag">{{ t('games.homestead.bazaar.stock', { n: offer.maxQty }) }}</span>
                  </div>
                  <div class="hs-craft-foot">
                    <span v-if="!offer.affordable" class="hs-bazaar-lack">{{ t('games.homestead.bazaar.notEnough') }}</span>
                    <span v-else class="hs-bazaar-have">{{ t('games.homestead.bazaar.price', { n: compact(offer.price) }) }}</span>
                    <button type="button" class="hs-mini is-main" :disabled="busy || !offer.affordable" @click="buyOne(offer)">
                      {{ t('games.homestead.bazaar.buy') }}
                    </button>
                  </div>
                </article>
              </div>
            </div>

            <div v-show="shows('rare')" v-if="rareOffers.length" class="hs-bazaar-group">
              <header class="hs-bazaar-group-head">
                <b>{{ t('games.homestead.bazaar.rare') }}</b>
                <span>{{ t('games.homestead.bazaar.rareHint', { n: rareOffers.length }) }}</span>
              </header>
              <div class="hs-bazaar-grid">
                <article v-for="offer in rareOffers" :key="offer.code" class="hs-bazaar-item is-rare">
                  <header class="hs-bazaar-head">
                    <button type="button" class="hs-bazaar-name" :data-hs-item="offer.itemCode" @click="$emit('inspect', offer.itemCode)">
                      <ReferenceIcon :code="offer.itemCode" :size="22" />{{ offer.name }}
                    </button>
                    <em class="hs-token" data-hs-item="COIN">{{ compact(offer.price) }}</em>
                  </header>
                  <div class="hs-bazaar-tags">
                    <span class="hs-bazaar-tag">{{ t('games.homestead.bazaar.stock', { n: offer.maxQty }) }}</span>
                  </div>
                  <div class="hs-craft-foot">
                    <span v-if="!offer.affordable" class="hs-bazaar-lack">{{ t('games.homestead.bazaar.notEnough') }}</span>
                    <span v-else class="hs-bazaar-have">{{ t('games.homestead.bazaar.price', { n: compact(offer.price) }) }}</span>
                    <button type="button" class="hs-mini is-main" :disabled="busy || !offer.affordable" @click="buyOne(offer)">
                      {{ t('games.homestead.bazaar.buy') }}
                    </button>
                  </div>
                </article>
              </div>
            </div>
          </template>

          <div v-show="shows('sellTitle')" class="hs-bazaar-sell">
            <header class="hs-bazaar-group-head">
              <b>{{ t('games.homestead.bazaar.sellTitle') }}</b>
              <span>{{ t('games.homestead.bazaar.sellHint') }}</span>
            </header>
            <div class="hs-bazaar-sell-cols">
              <section class="hs-bazaar-sell-col">
                <h3 class="hs-sub">{{ t('games.homestead.bazaar.sellItems') }}</h3>
                <p class="hs-bazaar-hint">{{ t('games.homestead.bazaar.sellItemsHint') }}</p>
                <div v-if="sellableRows.length" class="hs-bazaar-sell-list">
                  <div v-for="row in sellableRows" :key="row.code" class="hs-bazaar-row" :data-hs-item="row.code">
                    <button type="button" class="hs-bazaar-name" :data-hs-item="row.code" @click="$emit('inspect', row.code)">
                      <ReferenceIcon :code="row.code" :size="20" />{{ row.name }}
                    </button>
                    <span class="hs-bazaar-have">×{{ compact(row.qty) }}</span>
                    <span class="hs-bazaar-price">{{ t('games.homestead.bazaar.unit', { n: compact(row.price) }) }}</span>
                    <button type="button" class="hs-mini" :disabled="busy" @click="openSell(row)">
                      {{ t('games.homestead.bazaar.sell') }}
                    </button>
                    <div v-if="sellPanel === row.code" class="hs-qty-panel hs-bazaar-panel">
                      <QtyPicker v-model="sellQty" :max="row.qty" :unit-price="row.price" :unit="coinUnit" />
                      <button type="button" class="hs-mini is-main" :disabled="busy" @click="confirmSell(row)">
                        {{ t('games.homestead.bazaar.sellNow') }}
                      </button>
                    </div>
                  </div>
                </div>
                <p v-else class="hs-empty">{{ t('games.homestead.bazaar.noItems') }}</p>
              </section>

              <section class="hs-bazaar-sell-col">
                <h3 class="hs-sub">{{ t('games.homestead.bazaar.sellGear') }}</h3>
                <p class="hs-bazaar-hint">{{ t('games.homestead.bazaar.sellGearHint') }}</p>
                <div v-if="gearRows.length" class="hs-bazaar-sell-list">
                  <div v-for="row in gearRows" :key="row.id" class="hs-bazaar-row" :data-hs-item="row.code">
                    <button type="button" class="hs-bazaar-name" :data-hs-item="row.code" @click="$emit('inspect', row)">
                      <ReferenceIcon :code="row.code" :size="20" />{{ row.name }}
                    </button>
                    <span v-if="row.qualityText" class="hs-bazaar-tag">{{ row.qualityText }}</span>
                    <span v-if="row.enhance > 0" class="hs-bazaar-have">+{{ row.enhance }}</span>
                    <span class="hs-bazaar-price">{{ compact(row.sellPrice) }}</span>
                    <button type="button" class="hs-mini" :disabled="busy" @click="sellGear(row)">
                      {{ t('games.homestead.bazaar.sell') }}
                    </button>
                  </div>
                </div>
                <p v-else class="hs-empty">{{ t('games.homestead.bazaar.noGear') }}</p>
              </section>
            </div>
          </div>
        </template>
      </template>
    </template>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import QtyPicker from '@/components/games/QtyPicker.vue'
import ReferenceIcon from './ReferenceIcon.vue'

const props = defineProps({
  initialMarket: String,
  markets: { type: Array, default: () => [] },
  resetText: { type: String, default: '' },
  sellRows: { type: Array, default: () => [] },
  gearRows: { type: Array, default: () => [] },
  busy: Boolean,
  compact: Function,
  buyOffer: Function,
  sellItem: Function,
  sellGear: Function,
})
defineEmits(['inspect'])
const { t } = useI18n()

const stall = ref('all')
const shows = (key) => stall.value === 'all' || stall.value === key
const counts = computed(() => ({
  all: offers.value.length,
  basic: basicOffers.value.length,
  gear: gearOffers.value.length,
  rare: rareOffers.value.length,
  sellTitle: sellableRows.value.length + props.gearRows.length,
}))
const activeId = ref(props.initialMarket || '')
function selectMarket(id) {
  activeId.value = id
  stall.value = 'all'
  buyPanel.value = ''
  sellPanel.value = ''
}
const buyPanel = ref('')
const buyQty = ref(1)
const sellPanel = ref('')
const sellQty = ref(1)

watch(
  () => props.markets,
  (markets) => {
    if (!markets?.length) {
      activeId.value = props.initialMarket || ''
      return
    }
    if (markets.some((market) => market.id === activeId.value)) return
    const firstOpen = markets.find((market) => market.open)
    activeId.value = (firstOpen || markets[0]).id
  },
  { immediate: true },
)
watch(activeId, () => {
  buyPanel.value = ''
  sellPanel.value = ''
})

const activeMarket = computed(() => props.markets.find((market) => market.id === activeId.value) || null)
const themeClass = computed(() => (activeMarket.value ? `is-${activeMarket.value.theme}` : ''))
const offers = computed(() => activeMarket.value?.offers || [])
const basicOffers = computed(() => offers.value.filter((offer) => offer.kind === 'BASIC'))
const gearOffers = computed(() => offers.value.filter((offer) => offer.kind === 'GEAR'))
const rareOffers = computed(() => offers.value.filter((offer) => offer.kind === 'RARE'))
const basicMax = computed(() => Math.max(0, ...basicOffers.value.map((offer) => Number(offer.maxQty) || 0)))
const sellableRows = computed(() => props.sellRows.filter((row) => row.qty > 0 && row.price > 0))
const coinUnit = computed(() => t('games.homestead.bazaar.coin'))
const nextOpenText = computed(() => {
  const days = activeMarket.value?.nextOpenInDays || 0
  if (days <= 1) return t('games.homestead.bazaar.nextTomorrow')
  return t('games.homestead.bazaar.nextDays', { n: days })
})

function clampQty(value, max) {
  const n = Math.floor(Number(value) || 0)
  return Math.max(1, Math.min(Math.max(1, max), n || 1))
}

function openBuy(offer) {
  if (props.busy || !offer.affordable) return
  if (buyPanel.value === offer.code) {
    buyPanel.value = ''
    return
  }
  buyPanel.value = offer.code
  buyQty.value = 1
}

async function confirmBuy(offer) {
  const count = clampQty(buyQty.value, offer.affordable)
  const result = await props.buyOffer(offer, count)
  if (result && buyPanel.value === offer.code) buyPanel.value = ''
}

function buyOne(offer) {
  if (props.busy || !offer.affordable) return
  props.buyOffer(offer, 1)
}

function openSell(row) {
  if (props.busy || !(row.qty > 0)) return
  if (sellPanel.value === row.code) {
    sellPanel.value = ''
    return
  }
  sellPanel.value = row.code
  sellQty.value = 1
}

async function confirmSell(row) {
  const count = clampQty(sellQty.value, row.qty)
  const result = await props.sellItem(row.code, count)
  if (result && sellPanel.value === row.code) sellPanel.value = ''
}
</script>

<style scoped>
.hs-bazaar {
  --hs-bazaar-accent: var(--gs-accent);
  --hs-bazaar-pattern: none;
  min-width: 0;
}
.hs-bazaar.is-grain {
  --hs-bazaar-accent: #5f8f4e;
  --hs-bazaar-pattern: repeating-linear-gradient(135deg, transparent 0 8px, color-mix(in srgb, #5f8f4e 8%, transparent) 8px 9px);
}
.hs-bazaar.is-craft {
  --hs-bazaar-accent: #a66b35;
  --hs-bazaar-pattern: repeating-linear-gradient(90deg, transparent 0 12px, color-mix(in srgb, #a66b35 8%, transparent) 12px 13px);
}
.hs-bazaar.is-mountain {
  --hs-bazaar-accent: #4f7895;
  --hs-bazaar-pattern: linear-gradient(180deg, color-mix(in srgb, #4f7895 12%, transparent), transparent 65%);
}
.hs-bazaar.is-harvest {
  --hs-bazaar-accent: #b4553d;
  --hs-bazaar-pattern: linear-gradient(
    120deg,
    color-mix(in srgb, #b4553d 12%, transparent),
    transparent 55%,
    color-mix(in srgb, #d3a13d 10%, transparent)
  );
}
.hs-bazaar-hint {
  margin: 0 0 6px;
  font-size: 11.5px;
  line-height: 1.55;
  color: var(--color-text-tertiary);
}
.hs-bazaar-tabs {
  margin: 2px 0 8px;
}
.hs-bazaar-tabs .hs-filter-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.hs-bazaar-tabs .hs-filter-chip.is-closed {
  color: var(--color-text-tertiary);
}
.hs-bazaar-tab-state {
  font-size: 9.5px;
  line-height: 1;
  font-weight: 500;
  color: var(--color-text-tertiary);
}
.hs-bazaar-tabs .hs-filter-chip.is-on .hs-bazaar-tab-state {
  color: var(--color-text-secondary);
}
.hs-bazaar-hero {
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin-bottom: 9px;
  padding: 9px 11px;
  border: 1px solid color-mix(in srgb, var(--hs-bazaar-accent) 38%, var(--hs-line-soft));
  border-radius: var(--hs-radius, 10px);
  background: var(--hs-bazaar-pattern), var(--hs-grain), var(--hs-paper, rgba(var(--color-card-rgb), 0.55));
}
.hs-bazaar.is-grain .hs-bazaar-hero {
  border-left: 4px solid var(--hs-bazaar-accent);
}
.hs-bazaar.is-craft .hs-bazaar-hero {
  border-style: dashed;
  border-left: 3px solid var(--hs-bazaar-accent);
}
.hs-bazaar.is-mountain .hs-bazaar-hero {
  border-top: 3px solid var(--hs-bazaar-accent);
}
.hs-bazaar.is-harvest .hs-bazaar-hero {
  border-top: 3px double var(--hs-bazaar-accent);
  box-shadow: inset 0 1px 0 color-mix(in srgb, var(--hs-bazaar-accent) 20%, transparent);
}
.hs-bazaar-hero-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.hs-bazaar-hero .hs-pane-title {
  margin: 0;
}
.hs-bazaar-hero .hs-pane-title em {
  color: var(--hs-bazaar-accent);
}
.hs-bazaar-state {
  flex: 0 0 auto;
  padding: 1px 7px;
  border: 1px solid var(--hs-line-soft);
  border-radius: 999px;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--color-text-tertiary);
}
.hs-bazaar-state.is-open {
  border-color: color-mix(in srgb, var(--hs-bazaar-accent) 55%, var(--hs-line-soft));
  background: color-mix(in srgb, var(--hs-bazaar-accent) 12%, transparent);
  color: var(--hs-bazaar-accent);
  font-weight: 700;
}
.hs-bazaar-reset {
  margin: 0;
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--color-text-tertiary);
}
.hs-bazaar-closed {
  padding: 10px 12px;
  border: 1px dashed var(--hs-line-soft);
  border-radius: var(--hs-radius, 10px);
  background: rgba(var(--color-card-rgb), 0.35);
}
.hs-bazaar-group {
  margin-bottom: 10px;
}
.hs-bazaar-group-head {
  display: flex;
  align-items: baseline;
  gap: 6px 10px;
  flex-wrap: wrap;
  margin-bottom: 5px;
}
.hs-bazaar-group-head b {
  font-size: 12.5px;
  font-weight: 800;
}
.hs-bazaar-group-head span {
  font-size: 11px;
  line-height: 1.45;
  color: var(--color-text-tertiary);
}
.hs-bazaar-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 6px;
}
.hs-bazaar-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 9px;
  border: 1px solid color-mix(in srgb, var(--hs-bazaar-accent) 22%, var(--hs-line-soft));
  border-radius: var(--hs-radius, 10px);
  background: var(--hs-paper, rgba(var(--color-card-rgb), 0.55));
}
.hs-bazaar-item.is-rare {
  border-color: color-mix(in srgb, var(--color-warning) 45%, var(--hs-line-soft));
  background: color-mix(in srgb, var(--color-warning) 7%, var(--hs-paper, var(--color-card)));
}
.hs-bazaar-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  font-size: 12px;
}
.hs-bazaar-head em {
  flex: 0 0 auto;
  font-style: normal;
  font-size: 11px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.hs-bazaar-name {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  padding: 0;
  border: none;
  background: none;
  color: inherit;
  font: inherit;
  font-weight: 700;
  text-align: start;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.hs-bazaar-name:hover {
  color: var(--hs-bazaar-accent);
}
.hs-bazaar-tags {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}
.hs-bazaar-tag {
  padding: 1px 6px;
  border: 1px solid var(--hs-line-soft);
  border-radius: 999px;
  background: rgba(var(--color-card-rgb), 0.55);
  font-size: 10.5px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}
.hs-bazaar-tag.is-quality {
  border-color: color-mix(in srgb, var(--hs-bazaar-accent) 55%, var(--hs-line-soft));
  color: var(--hs-bazaar-accent);
  font-weight: 700;
}
.hs-bazaar-item .hs-craft-foot {
  margin-top: auto;
}
.hs-bazaar-have,
.hs-bazaar-lack {
  font-size: 11px;
  line-height: 1.45;
  font-variant-numeric: tabular-nums;
}
.hs-bazaar-have {
  color: var(--color-text-secondary);
}
.hs-bazaar-lack {
  color: var(--el-color-danger);
}
.hs-bazaar-price {
  flex: 0 0 auto;
  font-size: 11px;
  font-weight: 700;
  color: var(--hs-bazaar-accent);
  font-variant-numeric: tabular-nums;
}
.hs-bazaar-sell {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--hs-line-soft);
}
.hs-bazaar-sell-cols {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.hs-bazaar-sell-col {
  min-width: 0;
}
.hs-bazaar-sell-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 300px;
  overflow: auto;
  padding-right: 2px;
}
.hs-bazaar-row {
  display: flex;
  align-items: center;
  gap: 5px 7px;
  flex-wrap: wrap;
  padding: 5px 7px;
  border: 1px solid var(--hs-line-soft);
  border-radius: 8px;
  background: rgba(var(--color-card-rgb), 0.4);
  font-size: 12px;
}
.hs-bazaar-row .hs-bazaar-name {
  flex: 1 1 120px;
}
.hs-bazaar-panel {
  flex: 1 1 100%;
}
@media (max-width: 720px) {
  .hs-bazaar-sell-cols {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
