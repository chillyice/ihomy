<template>
  <div class="hs-picker">
    <p v-if="label" class="hs-picker-label">{{ label }}</p>
    <section v-for="group in groups" :key="group.key" class="hs-picker-group">
      <h4 v-if="groups.length > 1" class="hs-picker-group-name">{{ group.name }}</h4>
      <ItemTiles dashed :rows="group.rows" :selected="modelValue" :label="group.name" @select="pick($event)" />
    </section>
    <p v-if="!groups.length" class="hs-empty">{{ placeholder }}</p>
  </div>
</template>
<script setup>
// 服务类操作的统一入口:候选物品摆成虚线方框(和装备槽一个观感),点一下即选中,
// 不再把选项藏进下拉列表;具体消耗与开工按钮交给旁边常驻的操作卡。
import ItemTiles from './ItemTiles.vue'
defineProps({
  modelValue: { type: [String, Number], default: '' },
  label: String,
  placeholder: String,
  /** [{ key, name, rows: [{ key, name, badge, tier, icon }] }] */
  groups: { type: Array, default: () => [] },
})
const emit = defineEmits(['update:modelValue'])
function pick(row) {
  emit('update:modelValue', row.key ?? row.code ?? '')
}
</script>
<style scoped>
.hs-picker {
  display: grid;
  gap: 10px;
  min-width: 0;
}
.hs-picker-label {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 650;
}
.hs-picker-group {
  display: grid;
  gap: 5px;
  min-width: 0;
}
.hs-picker-group-name {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 650;
}
</style>
