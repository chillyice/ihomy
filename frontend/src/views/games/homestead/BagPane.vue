<template>
  <PageHead
    :art="serviceMode ? serviceArt : yardPageArt.BAG"
    :title="$t(serviceMode ? modeLabel(serviceMode) : 'games.homestead.tabBag')"
    :desc="serviceMode ? '' : $t('games.homestead.pageDesc.BAG')"
  >
    <span v-if="!serviceMode && itemKinds" class="hs-page-chip">{{ $t('games.homestead.kinds', { n: itemKinds }) }}</span>
  </PageHead>
  <section v-if="!serviceMode" class="pack-control">
    <input type="search" v-model.trim="search" :placeholder="book('searchBag')" :aria-label="book('searchBag')" />
    <button
      class="hs-filter-chip"
      v-for="name in packs"
      :key="name"
      :class="{ 'is-on': pack === name }"
      :aria-pressed="pack === name"
      @click="pack = name"
    >
      {{ name === 'all' ? book('all') : $t('games.homestead.bagSection.' + name) }}
    </button>
  </section>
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
    <section v-if="wallet.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.CURRENCY') }}</h3>
      <ItemTiles :rows="wallet" selected="" :label="$t('games.homestead.bagSection.CURRENCY')" @select="$emit('inspect', $event)" />
    </section>
    <section v-if="chests.length" class="hs-bag-group">
      <h3 class="hs-sub">{{ $t('games.homestead.bagSection.CHEST') }}</h3>
      <ItemTiles :rows="chests" selected="" :label="$t('games.homestead.bagSection.CHEST')" @select="$emit('inspect', $event)">
        <template #default="{ row }">
          <span class="hs-tile-art" aria-hidden="true">
            <ReferenceIcon :code="row.code" :size="38" />
          </span>
          <span class="hs-tile-name">{{ row.name }}</span>
          <small v-if="row.badge" class="hs-tile-count">{{ row.badge }}</small>
        </template>
      </ItemTiles>
    </section>
    <GearInventoryGroup
      v-if="tools.length"
      :rows="tools"
      :label="$t('games.homestead.bagSection.TOOL')"
      @inspect="$emit('inspect', $event)"
    />
    <GearInventoryGroup
      v-if="pieces.length"
      :rows="pieces"
      :label="$t('games.homestead.bagSection.GEAR')"
      @inspect="$emit('inspect', $event)"
    />
    <p v-if="!itemSections.length && !tools.length && !pieces.length && !chests.length && !wallet.length" class="hs-empty">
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
</template>
<script setup>
import PageHead from './PageHead.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
import { directSale } from './directSale'
import { mealBuffs } from '@/utils/games/homesteadBag'
import { offhandIcon } from '@/utils/games/homesteadDoll'
import ItemTiles from './ItemTiles.vue'
import GearInventoryGroup from './GearInventoryGroup.vue'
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
  marketOrders: null,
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
const completeSections = computed(() => {
  if (props.serviceMode) return visibleGroups.value
  const allRows = (props.bagGroups || []).flatMap((group) => group.rows)
  return ITEM_SECTIONS.map(([category, kinds]) => ({
    category,
    rows: allRows.filter((row) => kinds.includes(row.category || 'MATERIAL')),
  })).filter((group) => group.rows.length)
})
import { atlasMessages } from './atlasMessages'
const { t: book } = useI18n({ useScope: 'local', messages: atlasMessages })
const pack = ref('all'),
  search = ref('')
const ownedToolRows = computed(() => [
  ...props.toolRows.filter((row) => row.tier > 0),
  ...props.offhandRows.filter((row) => row.rank > 0).map((row) => ({ ...row, icon: offhandIcon(row.code) })),
])
const packs = computed(() => [
  'all',
  ...(props.walletRows?.length ? ['CURRENCY'] : []),
  ...(props.chestRows?.length ? ['CHEST'] : []),
  ...(ownedToolRows.value.length ? ['TOOL'] : []),
  ...(props.gearRows.length ? ['GEAR'] : []),
  ...completeSections.value.map((g) => g.category),
])
watch(packs, (keys) => {
  if (!keys.includes(pack.value)) pack.value = 'all'
})
const matches = (list, category) =>
  pack.value !== 'all' && pack.value !== category
    ? []
    : (list || []).filter(
        (r) => !search.value || [r.name, r.label, r.code].some((n) => n?.toLowerCase().includes(search.value.toLowerCase())),
      )
const wallet = computed(() => matches(props.walletRows, 'CURRENCY'))
const chests = computed(() => matches(props.chestRows, 'CHEST'))
const pieces = computed(() => matches(props.gearRows, 'GEAR'))
const tools = computed(() => matches(ownedToolRows.value, 'TOOL'))
const itemSections = computed(() =>
  completeSections.value.map((g) => ({ ...g, rows: matches(g.rows, g.category) })).filter((g) => g.rows.length),
)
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
