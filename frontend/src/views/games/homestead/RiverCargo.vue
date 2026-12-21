<template>
  <div v-if="Object.keys(items).length" class="manifest">
    <span v-if="label">{{ label }}</span>
    <button
      v-for="(qty, item) in items"
      :key="item"
      type="button"
      :data-hs-item="item"
      :class="{ shortage: inventory && (inventory[item] || 0) < qty }"
      @click="$emit('inspect', item)"
    >
      <MaterialIcon :code="item" />
      <span>{{ itemName(item) }}</span>
      <b v-if="inventory">{{ t('stock', { held: inventory[item] || 0, need: qty }) }}</b>
      <b v-else>×{{ qty }}</b>
    </button>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'

defineProps({
  label: String,
  items: { type: Object, required: true },
  inventory: Object,
  itemName: { type: Function, required: true },
})
defineEmits(['inspect'])
const { t } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': { stock: '库存 {held} / 需 {need}' },
    en: { stock: 'Have {held} / need {need}' },
  },
})
</script>

<style scoped>
.manifest,
.manifest button {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  font-size: 12px;
}
.manifest {
  color: var(--color-text-secondary);
}
.manifest button {
  min-height: 32px;
  max-width: 100%;
  padding: 3px 8px;
  border: 1px solid var(--hs-line-soft);
  border-radius: 8px;
  background: var(--color-card);
  color: var(--color-text);
  cursor: pointer;
  text-align: left;
  --hs-material-size: 21px;
}
.manifest button:hover {
  border-color: var(--color-brand);
}
.shortage b {
  color: var(--color-expense);
}
</style>
