<template>
  <div class="freight">
    <div class="ports" role="group" :aria-label="label('select')">
      <button
        v-for="site in river.quay.places"
        :key="site.skill"
        type="button"
        class="hs-filter-chip"
        :class="{ 'is-on': site.skill === skill }"
        :aria-pressed="site.skill === skill"
        @click="choose(site.skill)"
      >
        {{ pickName(site, locale) }} · {{ site.level }}/4
      </button>
    </div>
    <template v-if="port.limit">
      <p>{{ label('shipping') }}</p>
      <div class="line">
        <strong>{{ label('limit', { n: remaining, max: port.limit }) }}</strong>
        <select v-model.number="tier" :aria-label="label('goods')" @change="pickTier">
          <option v-for="row in tiers" :key="row.tier" :value="row.tier">T{{ row.tier }} · {{ label('ready', { n: row.boxes }) }}</option>
        </select>
      </div>
      <div class="options">
        <button
          v-for="entry in options"
          :key="entry.item"
          type="button"
          :aria-pressed="entry.item === selected"
          :data-hs-item="entry.item"
          @click="selected = entry.item"
        >
          <span><MaterialIcon :code="entry.item" />{{ itemName(entry.item) }}</span>
          <small>{{ label('have', { n: stock(entry) }) }} · {{ label('crate', { n: entry.size }) }}</small>
          <b class="hs-token" data-hs-item="TICKETS"
            >{{ label('payment', { n: entry.price }) }} <em v-if="entry.wanted">{{ label('wanted') }}</em></b
          >
        </button>
      </div>
      <div class="line">
        <label
          >{{ label('amount') }} <input type="number" v-model.number="crates" :disabled="!maxCrates || busy" min="1" :max="maxCrates"
        /></label>
        <button type="button" class="hs-mini" :disabled="!maxCrates || busy" @click="crates = maxCrates">{{ label('max') }}</button>
        <button type="button" class="hs-mini" @click="prepare">{{ label('chain') }} ↗</button>
      </div>
      <div class="line">
        <b class="hs-token" data-hs-item="TICKETS">{{ label('total', { n: count * current.size, tokens: count * current.price }) }}</b>
        <button v-if="!confirm" type="button" class="hs-mini is-main" :disabled="busy || !valid" @click="confirm = true">
          {{ label(!remaining ? 'noSpace' : !maxCrates ? 'noStock' : 'send') }}
        </button>
        <template v-else>
          <button type="button" class="hs-mini is-main" :disabled="busy || !valid" @click="send">{{ label('confirm') }}</button>
          <button type="button" class="hs-mini" @click="confirm = false">{{ label('cancel') }}</button>
        </template>
      </div>
    </template>
    <div v-else class="line">
      {{ label('locked', { place: pickName(place, locale) }) }}
      <button type="button" class="hs-mini is-main" @click="$emit('restore', skill)">{{ label('open') }} ↗</button>
    </div>
    <h3 class="hs-sub">{{ label('supply') }}</h3>
    <div class="goods">
      <article v-for="offer in river.goods" :key="offer.item">
        <button type="button" class="product" :data-hs-item="offer.item" @click="$emit('inspect', offer.item)">
          <MaterialIcon :code="offer.item" />{{ itemName(offer.item) }}
        </button>
        <small>{{ label('have', { n: stock(offer) }) }}</small>
        <div class="line">
          <input
            type="number"
            v-model.number="amounts[offer.item]"
            :aria-label="itemName(offer.item) + ' · ' + label('itemQty')"
            min="1"
            :max="Math.floor(river.tickets / offer.price)"
          />
          <button
            type="button"
            class="hs-mini"
            :disabled="busy || !canBuy(offer)"
            data-hs-item="TICKETS"
            @click="$emit('act', { action: 'FERRY_BUY', target: offer.item, quantity: amounts[offer.item] })"
          >
            {{ label('exchange') }} · {{ label('tokens', { n: offer.price * (amounts[offer.item] || 0) }) }}
          </button>
        </div>
      </article>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import MaterialIcon from './MaterialIcon.vue'
const props = defineProps({
  river: Object,
  busy: Boolean,
  inventory: Object,
  itemName: Function,
  initialSite: String,
  initialCargo: String,
})
const emit = defineEmits(['act', 'restore', 'supply', 'inspect', 'remember'])
const { t, locale } = useI18n()
const label = (key, params) => t('games.homestead.river.' + key, params || {})
const stock = (row) => props.inventory[row.item] || 0
const skill = ref(props.initialSite)
const tier = ref(1)
const selected = ref('')
const crates = ref(1)
const confirm = ref(false)
const amounts = reactive(Object.fromEntries(props.river.goods.map((row) => [row.item, 1])))
const port = computed(() => props.river.wharves.find((row) => row.skill === skill.value))
const place = computed(() => props.river.quay.places.find((row) => row.skill === skill.value))
const remaining = computed(() => Math.max(0, port.value.limit - port.value.sent))
const tiers = computed(() => {
  const rows = new Map()
  for (const cargo of port.value.cargo) rows.set(cargo.tier, (rows.get(cargo.tier) || 0) + Math.floor(stock(cargo) / cargo.size))
  return Array.from(rows, ([tier, boxes]) => ({ tier, boxes: Math.min(boxes, remaining.value) }))
})
const options = computed(() => port.value.cargo.filter((row) => row.tier === tier.value))
const current = computed(() => options.value.find((row) => row.item === selected.value) || options.value[0])
const maxCrates = computed(() => Math.min(remaining.value, Math.floor(stock(current.value) / current.value.size)))
const count = computed(() => (Number.isInteger(crates.value) && crates.value > 0 && crates.value <= maxCrates.value ? crates.value : 0))
const valid = computed(() => count.value > 0)
function prepare() {
  const item = selected.value
  const cost = { [item]: (count.value || 1) * current.value.size }
  const focus = { tab: 'cargo', skill: skill.value, cargo: item }
  emit('supply', item, supplyGoal('RIVER', label('cargo'), cost, focus))
}
function choose(code, focus) {
  confirm.value = false
  skill.value = code
  const best =
    port.value.cargo.find((row) => row.item === focus) ||
    port.value.cargo.filter((row) => stock(row) >= row.size).sort((a, b) => stock(b) - stock(a))[0] ||
    port.value.cargo.find((row) => row.wanted)
  tier.value = best.tier
  selected.value = best.item
}
defineExpose({ choose })
function pickTier() {
  selected.value = (options.value.find((row) => stock(row) >= row.size) || options.value.find((row) => row.wanted)).item
}
choose(props.initialSite, props.initialCargo)
watch([skill, selected], ([code, item]) => emit('remember', { skill: code, cargo: item }), { immediate: true })
watch([selected, () => props.river.version], () => {
  crates.value = 1
  confirm.value = false
})
watch([crates, maxCrates, () => props.river.day], () => {
  confirm.value = false
})
function send() {
  if (!valid.value) return
  confirm.value = false
  emit('act', { action: 'FERRY_SEND', target: selected.value, quantity: count.value })
}
function canBuy(row) {
  const qty = amounts[row.item]
  return Number.isInteger(qty) && qty > 0 && qty <= 100000 && qty * row.price <= props.river.tickets
}
</script>

<style scoped>
.freight {
  display: grid;
  gap: 12px;
  min-width: 0;
}
.freight p,
.freight small {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.55;
}
.line,
.ports,
.product,
.options span {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.options,
.goods {
  display: grid;
  gap: 8px;
  grid-template-columns: repeat(auto-fit, minmax(min(204px, 100%), 1fr));
}
.options button,
.goods article {
  padding: 10px;
  display: grid;
  gap: 8px;
  background: var(--hs-paper);
  border: 1px solid var(--hs-line);
  box-shadow: var(--hs-inset);
  border-radius: 10px;
  text-align: left;
  color: inherit;
  font: inherit;
  min-width: 0;
}
.options button,
.product {
  cursor: pointer;
}
.options [aria-pressed='true'] {
  border-color: var(--color-brand);
  box-shadow: inset 0 0 0 1px var(--color-brand);
}
.options b {
  font-size: 12px;
}
.options em {
  color: var(--color-brand);
  font-style: normal;
}
.product {
  border: none;
  background: none;
  padding: 0;
  color: inherit;
  font: inherit;
}
input,
select {
  color: var(--color-text);
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  padding: 6px;
  border-radius: 6px;
  font-size: 14px;
}
input {
  width: 64px;
}
</style>
