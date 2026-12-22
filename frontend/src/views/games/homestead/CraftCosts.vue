<template>
  <section class="cost">
    <div class="cost-title">
      <strong>{{ $t('games.homestead.workCard.cost') }}</strong>
      <span v-if="coins" class="hs-token" data-hs-item="COIN" :class="{ 'is-short': wallet < coins * count }">
        {{ $t('games.homestead.costCoins', { coins: (coins * count).toLocaleString() }) }}
        <template v-if="wallet < coins * count">
          · {{ $t('games.homestead.workCard.below', { n: (coins * count - wallet).toLocaleString() }) }}</template
        >
      </span>
    </div>
    <div class="materials">
      <button
        v-for="mat in amounts"
        :key="mat.item"
        type="button"
        :class="{ 'is-short': mat.missing }"
        :data-hs-item="mat.item"
        @click="$emit('inspect', mat.item)"
      >
        <span><MaterialIcon :code="mat.item" /> ×{{ mat.need.toLocaleString() }}</span>
        <b>{{ itemName(mat.item) }}</b>
        <small>{{
          $t(mat.missing ? 'games.homestead.workCard.below' : 'games.homestead.workCard.current', {
            n: (mat.missing || mat.have).toLocaleString(),
          })
        }}</small>
      </button>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import MaterialIcon from './MaterialIcon.vue'
const props = defineProps({
  coins: Number,
  wallet: Number,
  count: { type: Number, default: 1 },
  materials: Array,
  inventory: Object,
  itemName: Function,
})
defineEmits(['inspect'])
const amounts = computed(() =>
  (props.materials || []).map(({ item, qty, have }) => {
    const need = qty * props.count
    const stock = props.inventory ? (props.inventory[item] ?? 0) : (have ?? 0)
    return { item, need, have: stock, missing: Math.max(0, need - stock) }
  }),
)
</script>
<style scoped>
.cost {
  display: grid;
  gap: 7px;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.cost-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  flex-wrap: wrap;
}
.cost-title span,
small {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.materials {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}
.materials button {
  display: flex;
  align-items: center;
  text-align: center;
  flex-direction: column;
  justify-content: center;
  gap: 2px;
  min-height: 56px;
  padding: 6px;
  font: inherit;
  color: var(--color-text);
  background: var(--hs-tone);
  border: 1px solid transparent;
  cursor: pointer;
  border-radius: 10px;
  overflow-wrap: anywhere;
}
.materials button:only-child,
.materials button:nth-child(odd):last-child {
  flex-direction: row;
  grid-column: 1/-1;
  gap: 9px;
}
.materials button:nth-child(odd):last-child small {
  margin-inline-start: auto;
}
.materials span {
  --hs-material-size: 24px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-weight: 650;
}
.materials button.is-short {
  background: color-mix(in srgb, var(--color-danger) 8%, var(--color-card));
}
.materials button:is(:hover, :focus-visible) {
  border-color: var(--color-brand);
}
.cost-title .is-short,
.is-short small {
  color: var(--color-danger);
}
</style>
