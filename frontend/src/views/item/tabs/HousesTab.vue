<template>
  <PlaceRows
    v-model:query="query"
    :rows="houses"
    :name-label="$t('item.houseName')"
    :search-label="$t('windowTools.searchHomes')"
    :add-label="$t('item.addHouse')"
    :can-share="canShare"
    :detail="(row) => row.address"
    @add="$emit('add')"
    @share="$emit('share', $event)"
    @edit="$emit('edit', $event)"
    @remove="$emit('remove', $event)"
  >
    <el-table-column prop="address" :label="$t('item.houseAddress')" min-width="180" show-overflow-tooltip />
  </PlaceRows>
</template>

<script setup>
import PlaceRows from './PlaceRows.vue'
const query = defineModel('query', { default: '' })
defineProps({ houses: { type: Array, default: () => [] }, canShare: Boolean })
defineEmits(['add', 'share', 'edit', 'remove'])
</script>
