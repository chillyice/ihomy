<template>
  <h2 class="hs-pane-title">
    <img v-if="serviceArt" class="hs-heading-art" :src="serviceArt" alt="" width="44" height="44" />
    <span>{{ $t(serviceMode ? modeLabel(serviceMode) : 'games.homestead.bag') }}</span>
    <em v-if="!serviceMode && itemKinds">{{ $t('games.homestead.kinds', { n: itemKinds }) }}</em>
  </h2>
  <section v-if="!serviceMode && meals.length" class="bag-meals">
    <strong
      >{{ $t('games.homestead.bagSection.FOOD') }} · {{ $t('games.homestead.bagSection.DRINK') }} {{ meals.length }}/{{
        mealLimits.active
      }}</strong
    >
    <div v-for="buff in meals" :key="buff.item" :data-hs-item="buff.item">
      <button type="button" class="bag-link" @click="$emit('inspect', buff.item)">
        <ReferenceIcon :code="buff.item" />{{ buff.name }} · {{ buff.effect }}
      </button>
      <b>{{ buff.timeLeft }}</b>
    </div>
  </section>
  <template v-if="!serviceMode">
    <section v-if="walletRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.CURRENCY') }}</h3>
      <ItemTiles :rows="walletRows" selected="" :label="$t('games.homestead.bagSection.CURRENCY')" @select="$emit('inspect', $event)" />
    </section>
    <section v-if="chestRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.CHEST') }}</h3>
      <ItemTiles :rows="chestRows" selected="" :label="$t('games.homestead.bagSection.CHEST')" @select="$emit('inspect', $event)">
        <template #default="{ row }">
          <ReferenceIcon :code="row.code" :size="28" />
          <span class="hs-tile-name">{{ row.name }}</span>
          <small v-if="row.badge" class="hs-tile-count">{{ row.badge }}</small>
        </template>
      </ItemTiles>
    </section>
    <section v-if="ownedToolRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.TOOL') }}</h3>
      <ItemTiles :rows="ownedToolRows" selected="" :label="$t('games.homestead.bagSection.TOOL')" @select="$emit('inspect', $event)" />
    </section>
    <section v-if="ownedGearRows.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.GEAR') }}</h3>
      <ItemTiles :rows="ownedGearRows" selected="" :label="$t('games.homestead.bagSection.GEAR')" @select="$emit('inspect', $event)" />
    </section>
    <p v-if="!itemSections.length && !ownedToolRows.length && !ownedGearRows.length" class="hs-empty">
      {{ $t('games.homestead.bagEmpty') }}
    </p>
  </template>
  <p v-if="serviceMode && !visibleGroups.length" class="hs-empty">
    {{ $t('games.homestead.services.empty') }}
  </p>
  <div v-if="serviceMode ? visibleGroups.length : itemSections.length" :class="serviceMode ? 'hs-service' : 'bag-items'">
    <div v-if="!serviceMode">
      <section v-for="group in itemSections" :key="group.category" class="hs-bag-group">
        <h3 class="hs-sub">{{ $t('games.homestead.bagSection.' + group.category) }}</h3>
        <ItemTiles
          :rows="group.rows.map((row) => ({ ...row, badge: compact(row.qty) }))"
          selected=""
          :label="$t('games.homestead.bagSection.' + group.category)"
          @select="$emit('inspect', $event.code)"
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
          @select="$emit('inspect', $event)"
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
      <button type="button" class="hs-mini" :disabled="busy" :data-hs-item="item.code" @click="pickService(item.code)">
        <ReferenceIcon :code="item.code" />{{ item.name }} · {{ $t(modeLabel(serviceMode)) }} ↗
      </button>
    </div>
  </div>
  <section v-if="!serviceMode && marketOrders.length" class="hs-market">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.market.title') }}</span>
      <em>{{ marketResetText }}</em>
    </h2>
    <p class="hs-market-hint">{{ $t('games.homestead.market.hint', { p: marketBonusPercent, n: market.quota }) }}</p>
    <div v-for="row in marketOrders" :key="row.code" class="hs-market-row" :class="{ 'is-done': !row.remaining }" :data-hs-item="row.code">
      <button type="button" class="bag-link hs-market-name" @click="$emit('inspect', row.code)">
        <ReferenceIcon :code="row.code" />{{ row.name }}
      </button>
      <b class="hs-market-price">{{ compact(row.price) }}</b>
      <span class="hs-market-left">
        {{ row.remaining ? $t('games.homestead.market.left', { n: row.remaining }) : $t('games.homestead.market.soldOut') }}
      </span>
    </div>
  </section>
</template>
<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
import { directSale } from './directSale'
import { mealBuffs } from '@/utils/games/homesteadBag'
import { offhandIcon } from '@/utils/games/homesteadDoll'
import ItemTiles from './ItemTiles.vue'
import ItemPicker from './ItemPicker.vue'
import { ref, computed, watch, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
const { t } = useI18n({ useScope: 'global' })
const selected = ref('')

const emit = defineEmits(['update:qtyValue', 'inspect'])
const props = defineProps({
  walletRows: Array,
  chestRows: Array,
  offhandRows: Array,
  bagGroups: null,
  mealLimits: Object,
  buffRows: Array,
  busy: null,
  compact: null,
  itemKinds: null,
  market: null,
  marketBonusPercent: null,
  marketOrders: null,
  marketResetText: null,
  openQty: null,
  serviceMode: { type: String, default: '' },
  serviceArt: String,
  initialSale: Object,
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

const item = computed(() => rows.value.find((row) => row.code === selected.value))
const meals = computed(() => mealBuffs(props.buffRows))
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
  },
)
function pickService(code, mode = props.serviceMode) {
  selected.value = code
  if (!item.value) return
  props.openQty(item.value, mode)
  emit('inspect', code)
}
const ownedToolRows = computed(() =>
  [
    ...props.toolRows,
    ...props.offhandRows.filter((row) => row.rank > 0).map((row) => ({ ...row, tier: row.rank, icon: offhandIcon(row.code) })),
  ]
    .filter((row) => row.tier > 0)
    .map((row) => ({
      key: 'TOOL:' + row.code,
      code: row.code,
      icon: row.icon,
      name: row.name,
      tier: row.tier,
      badge: 'T' + row.tier,
    })),
)
const ownedGearRows = computed(() =>
  (props.gearRows || []).map((row) => ({
    key: 'GEAR:' + row.id,
    id: row.id,
    code: row.code,
    name: row.name,
    badge: row.carryTier ? 'T' + row.carryTier : Number(row.enhance) > 0 ? '+' + row.enhance : '',
  })),
)
const modeLabel = (mode) =>
  ({
    CONVERT: 'games.homestead.services.convert',
    TRADE: 'games.homestead.services.bargain',
  })[mode]
</script>

<style scoped>
.bag-link {
  cursor: pointer;
  background: none;
  padding: 0;
  border: 0;
  text-align: start;
  color: inherit;
  font: inherit;
}
.bag-link:hover {
  color: var(--gs-accent);
}
.bag-meals > div {
  display: flex;
  align-items: center;
  gap: 4px 10px;
  flex-wrap: wrap;
  justify-content: space-between;
}
.bag-meals {
  display: grid;
  gap: 4px;
  padding: 0 2px 6px;
  color: var(--color-text-secondary);
  font-size: 12px;
}

.bag-meals b {
  color: var(--gs-accent);
  font-variant-numeric: tabular-nums;
  font-size: 12px;
}
</style>
