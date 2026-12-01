<template>
  <section class="cd">
    <header class="cd-head">
      <h2 class="cd-title">{{ $t('games.homestead.carry.title') }}</h2>
      <em v-if="autoUsedText" class="cd-auto">{{ autoUsedText }}</em>
    </header>
    <p class="cd-hint">{{ $t('games.homestead.carry.hint') }}</p>
    <div class="cd-bags">
      <article v-for="bag in bags" :key="bag.bag" class="cd-bag">
        <div class="cd-bag-head">
          <b class="cd-bag-name">{{ bag.label }}</b>
          <span class="cd-bag-count">{{ $t('games.homestead.carry.slots', { n: bag.slots.length, max: bag.cap }) }}</span>
          <span v-if="bag.bonusText" class="cd-bag-bonus">{{ bag.bonusText }}</span>
          <span v-else class="cd-bag-plain">{{ $t('games.homestead.carry.noGear') }}</span>
        </div>
        <div class="cd-grid">
          <div v-for="slot in bag.slots" :key="slot.slot" class="cd-slot">
            <b class="cd-slot-name">{{ slot.name }}</b>
            <span class="cd-slot-qty">×{{ slot.qty }}</span>
            <span class="cd-slot-acts">
              <button type="button" class="cd-mini" :disabled="busy" @click="useOne(slot.code)">
                {{ $t('games.homestead.carry.one') }}
              </button>
              <button type="button" class="cd-mini" :disabled="busy" @click="unpack(bag, slot)">
                {{ $t('games.homestead.carry.off') }}
              </button>
            </span>
          </div>
          <button v-if="bag.slots.length < bag.cap" type="button" class="cd-add" :disabled="busy" @click="open(bag)">
            + {{ $t('games.homestead.carry.add') }}
          </button>
          <span v-else class="cd-full">{{ $t('games.homestead.carry.full') }}</span>
        </div>
        <div v-if="adding === bag.bag" class="cd-add-row">
          <p v-if="!options(bag).length" class="cd-none">{{ $t('games.homestead.carry.none') }}</p>
          <template v-else>
            <select v-model="code" class="cd-select" :aria-label="$t('games.homestead.carry.pick')">
              <option value="">{{ $t('games.homestead.carry.pick') }}</option>
              <option v-for="row in options(bag)" :key="row.code" :value="row.code">{{ row.name }} ×{{ row.qty }}</option>
            </select>
            <QtyPicker v-if="code" v-model="qty" :max="maxOf(code)" :hint="$t('games.homestead.qtyHint', { n: maxOf(code) })" />
            <span class="cd-add-acts">
              <button type="button" class="cd-mini is-main" :disabled="busy || !code" @click="pack(bag)">
                {{ $t('games.homestead.carry.add') }}
              </button>
              <button type="button" class="cd-mini" @click="close">{{ $t('common.cancel') }}</button>
            </span>
          </template>
        </div>
      </article>
    </div>
  </section>
</template>

<script setup>
// 随身行囊:两袋(食盒装吃的/水囊装喝的),一格叠一种。
// 只管展示与选货;整袋格位算术(同种叠格、空位补号、卸下重排)在页面里唯一一处,组件只发意图。
import { ref } from 'vue'
import QtyPicker from '@/components/games/QtyPicker.vue'

const props = defineProps({
  bags: { type: Array, default: () => [] },
  carryables: { type: Array, default: () => [] },
  autoUsedText: { type: String, default: '' },
  busy: { type: Boolean, default: false },
})
const emit = defineEmits(['pack', 'unpack', 'use'])

const adding = ref('')
const code = ref('')
const qty = ref(1)

function options(bag) {
  return props.carryables.filter((row) => row.category === bag.bag && row.qty > 0)
}
function maxOf(itemCode) {
  const row = props.carryables.find((one) => one.code === itemCode)
  return Math.max(1, Number(row?.qty) || 1)
}
function open(bag) {
  adding.value = bag.bag
  code.value = ''
  qty.value = 1
}
function close() {
  adding.value = ''
  code.value = ''
  qty.value = 1
}
function pack(bag) {
  if (!code.value) return
  emit('pack', bag.bag, code.value, Number(qty.value) || 1)
  close()
}
function unpack(bag, target) {
  emit('unpack', bag.bag, target.slot)
  close()
}
function useOne(itemCode) {
  emit('use', itemCode)
}
</script>

<style scoped>
.cd {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
}
.cd-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.cd-title {
  margin: 0;
  color: var(--color-text);
  font-size: 15px;
  font-weight: 600;
}
.cd-auto {
  color: var(--gs-accent, var(--color-brand));
  font-size: 12px;
  font-style: normal;
}
.cd-hint {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.5;
}
.cd-bags {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.cd-bag {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  padding: 10px;
  border: 1px dashed var(--color-border);
  border-radius: var(--radius);
}
.cd-bag-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 8px;
}
.cd-bag-name {
  color: var(--color-text);
  font-size: 13px;
}
.cd-bag-count {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.cd-bag-bonus {
  color: var(--gs-accent, var(--color-brand));
  font-size: 12px;
}
.cd-bag-plain {
  color: var(--color-text-tertiary);
  font-size: 12px;
}
.cd-grid {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.cd-slot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  padding: 6px 8px;
  border-radius: 8px;
  background: rgba(var(--color-brand-rgb), 0.06);
}
.cd-slot-name {
  min-width: 0;
  flex: 1 1 auto;
  color: var(--color-text);
  font-size: 12px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cd-slot-qty {
  color: var(--color-text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.cd-slot-acts {
  display: flex;
  gap: 4px;
}
.cd-add {
  height: 30px;
  border: 1px dashed var(--color-border);
  border-radius: 8px;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.cd-add:hover {
  border-color: var(--gs-accent, var(--color-brand));
  color: var(--gs-accent, var(--color-brand));
}
.cd-full {
  color: var(--color-text-tertiary);
  font-size: 12px;
}
.cd-add-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: 6px;
  border-top: 1px dashed var(--color-border);
}
.cd-none {
  margin: 0;
  color: var(--color-text-tertiary);
  font-size: 12px;
}
.cd-select {
  height: 32px;
  padding: 0 6px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-text);
  font: inherit;
  font-size: 12px;
}
.cd-add-acts {
  display: flex;
  gap: 6px;
}
.cd-mini {
  height: 26px;
  padding: 0 8px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.cd-mini.is-main {
  border-color: transparent;
  background: var(--gs-accent, var(--color-brand));
  color: var(--color-brand-text);
}
.cd-mini:disabled {
  opacity: 0.5;
  cursor: default;
}
@media (max-width: 720px) {
  .cd-bags {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
