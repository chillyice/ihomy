<template>
  <div class="cd">
    <p v-if="bag.hint">{{ bag.hint }}</p>
    <div v-else class="cd-summary">
      <b v-if="bag.tier">T{{ bag.tier }}</b>
      <b>{{ $t('games.homestead.carry.slots', { n: bag.slots.length, max: bag.cap }) }}</b>
      <span v-if="bag.bonusText">{{ bag.bonusText }}</span>
    </div>
    <div v-if="bag.cap || bag.slots.length" class="cd-slots">
      <button
        v-for="slot in bag.slots"
        :key="slot.code"
        class="hs-doll-slot is-filled"
        type="button"
        :aria-pressed="selected === slot.code"
        :title="slot.name + ' ×' + slot.qty"
        @click="pick(slot.code)"
      >
        <span class="hs-bag-count">×{{ slot.qty }}</span>
        <span class="hs-doll-icon" aria-hidden="true">{{ bag.bag === 'FOOD' ? '🍲' : '🍵' }}</span>
        <span class="hs-stock-name hs-doll-name">{{ slot.name }}</span>
      </button>
      <button v-if="bag.slots.length < bag.cap" class="hs-doll-slot" type="button" :disabled="busy" @click="startPacking('')">
        <b aria-hidden="true">＋</b>{{ $t('games.homestead.carry.add') }}
      </button>
    </div>
    <div v-if="picked && !adding" class="cd-actions">
      <b>{{ picked.name }} ×{{ picked.qty }}</b>
      <button
        v-if="bag.cap && picked.kind !== 'RESTORE_MP'"
        type="button"
        class="hs-mini"
        :disabled="busy || !!blocked"
        @click="$emit('use', picked.code)"
      >
        {{ blocked || $t('games.homestead.carry.one') }}
      </button>
      <button type="button" class="hs-mini" :disabled="busy" @click="$emit('unpack', bag.bag, picked.slot)">
        {{ $t('games.homestead.carry.off') }}
      </button>
      <button
        v-if="bag.cap && options.some((item) => item.code === picked.code)"
        type="button"
        class="hs-mini"
        :disabled="busy"
        @click="startPacking(picked.code)"
      >
        {{ $t('games.homestead.carry.add') }}
      </button>
    </div>
    <p v-if="picked?.buffText && !adding">{{ picked.buffText }}</p>
    <div v-if="adding && bag.cap" class="cd-pack">
      <select v-if="options.length" v-model="code" :aria-label="$t('games.homestead.carry.pick')" @change="qty = 1">
        <option value="">{{ $t('games.homestead.carry.pick') }}</option>
        <option v-for="item in options" :key="item.code" :value="item.code">{{ item.name }} ×{{ item.qty }}</option>
      </select>
      <p v-else>{{ $t('games.homestead.carry.none') }}</p>
      <p v-if="supply?.buffText">{{ supply.buffText }}</p>
      <QtyPicker v-if="supply" v-model="qty" :max="supply.qty" :hint="$t('games.homestead.qtyHint', { n: supply.qty })" />
      <div class="cd-actions">
        <button type="button" class="hs-mini is-main" :disabled="busy || !supply" @click="pack">
          {{ $t('games.homestead.carry.add') }}
        </button>
        <button type="button" class="hs-mini" @click="adding = false">{{ $t('common.cancel') }}</button>
      </div>
    </div>
    <p v-if="bag.cap">{{ $t('games.homestead.carry.hint') }}</p>
    <p v-if="autoUsedText" role="status">{{ autoUsedText }}</p>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import QtyPicker from '@/components/games/QtyPicker.vue'

const props = defineProps({
  bag: { type: Object, required: true },
  initialItem: String,
  aidHint: String,
  carryables: { type: Array, default: () => [] },
  autoUsedText: String,
  busy: Boolean,
})
const emit = defineEmits(['pack', 'unpack', 'use'])
const selected = ref(props.initialItem || '')
const adding = ref(false)
const code = ref('')
const qty = ref(1)
const picked = computed(() => props.bag.slots.find((slot) => slot.code === selected.value))
const blocked = computed(() => (picked.value?.kind === 'HEAL' ? props.aidHint : ''))
const options = computed(() =>
  props.carryables.filter(
    (item) =>
      item.category === props.bag.bag &&
      item.qty > 0 &&
      (props.bag.slots.length < props.bag.cap || props.bag.slots.some((slot) => slot.code === item.code)),
  ),
)
const supply = computed(() => options.value.find((item) => item.code === code.value))
if (props.bag.cap && props.initialItem && options.value.some((item) => item.code === props.initialItem)) startPacking(props.initialItem)
function pick(itemCode) {
  selected.value = itemCode
  adding.value = false
}
function startPacking(itemCode) {
  code.value = itemCode
  qty.value = 1
  adding.value = true
}
function pack() {
  if (!supply.value) return
  emit('pack', props.bag.bag, code.value, Math.min(supply.value.qty, Math.max(1, Number(qty.value) || 1)))
  pick(code.value)
}
</script>

<style scoped>
.cd,
.cd-pack {
  display: grid;
  gap: 8px;
}
.cd-summary,
.cd-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
.cd-slots {
  display: grid;
  grid-template-columns: repeat(auto-fill, 55px);
  gap: 4px;
}
.cd-actions b {
  flex-basis: 100%;
}
.cd p,
.cd-summary span {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.cd select {
  max-width: 100%;
  min-height: 32px;
  color: var(--color-text);
  background: var(--color-card);
}
</style>
