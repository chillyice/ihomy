<template>
  <PlaceRows
    v-model:query="query"
    :rows="rooms"
    :name-label="$t('item.roomName')"
    :search-label="$t('windowTools.searchRooms')"
    :add-label="$t('item.addRoom')"
    :detail="path"
    @add="$emit('add')"
    @edit="$emit('edit', $event)"
    @remove="$emit('remove', $event)"
  >
    <template #filter>
      <el-select
        v-model="roomHouseFilter"
        :placeholder="$t('item.allHouses')"
        :aria-label="$t('item.allHouses')"
        clearable
        filterable
        @change="$emit('filter-change')"
      >
        <el-option v-for="h in houses" :key="h.id" :label="h.name" :value="h.id" />
      </el-select>
    </template>
    <el-table-column :label="$t('item.houseName')" min-width="124">
      <template #default="{ row }">{{ names.get(String(row.houseId)) || '-' }}</template>
    </el-table-column>
    <el-table-column :label="$t('item.floor')" width="90"
      ><template #default="{ row }">{{ floorLabel(row) || '-' }}</template></el-table-column
    >
    <el-table-column prop="note" :label="$t('item.note')" min-width="118" show-overflow-tooltip />
  </PlaceRows>
</template>

<script setup>
import { computed } from 'vue'
import PlaceRows from './PlaceRows.vue'
const query = defineModel('query', { default: '' })
const props = defineProps({ houses: { type: Array, default: () => [] }, rooms: { type: Array, default: () => [] } })
defineEmits(['filter-change', 'add', 'edit', 'remove'])
const roomHouseFilter = defineModel('roomHouseFilter', { default: null })
const names = computed(() => new Map(props.houses.map((h) => [String(h.id), h.name])))
const floorLabel = (room) => (room.floor == null ? '' : room.floor + 'F')
const path = (row) => [names.value.get(String(row.houseId)), floorLabel(row)].filter(Boolean).join(' › ')
</script>
