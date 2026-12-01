<template>
  <div class="hs-picker">
    <label class="hs-picker-label">
      <span>{{ label }}</span>
      <select class="hs-picker-select" :value="modelValue ?? ''" @change="$emit('update:modelValue', $event.target.value)">
        <option value="">{{ placeholder }}</option>
        <optgroup v-for="group in groups" :key="group.key" :label="group.name">
          <option v-for="row in group.rows" :key="row.key" :value="row.key">{{ row.label }}</option>
        </optgroup>
      </select>
    </label>
  </div>
</template>
<script setup>
// 服务类操作的统一入口:先在一个选择框里挑出要处理的物品,选中后才展开操作面板。
defineProps({
  modelValue: { type: [String, Number], default: '' },
  label: String,
  placeholder: String,
  /** [{ key, name, rows: [{ key, label }] }] */
  groups: { type: Array, default: () => [] },
})
defineEmits(['update:modelValue'])
</script>
<style scoped>
.hs-picker {
  display: grid;
}
.hs-picker-label {
  display: grid;
  gap: 5px;
}
.hs-picker-label > span {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.hs-picker-select {
  width: 100%;
  height: 40px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding-inline: 10px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
  font-size: 14px;
}
.hs-picker-select:focus-visible {
  outline: 2px solid var(--gs-accent);
  outline-offset: 1px;
}
</style>
