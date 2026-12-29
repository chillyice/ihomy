<template>
  <PlaceRows
    v-model:query="query"
    :rows="furnitures"
    :name-label="$t('item.furnitureName')"
    :search-label="$t('windowTools.furnSearch')"
    :add-label="$t('item.addFurniture')"
    :detail="detail"
    @add="$emit('add')"
    @edit="$emit('edit', $event)"
    @remove="$emit('remove', $event)"
  >
    <template #filter>
      <el-select
        v-model="roomFilter"
        :placeholder="$t('item.allRooms')"
        :aria-label="$t('item.allRooms')"
        clearable
        filterable
        @change="$emit('filter-change')"
      >
        <el-option v-for="r in rooms" :key="r.id" :label="location(r.id)" :value="r.id" />
      </el-select>
    </template>
    <template #icon="{ row }">
      <TouchBind v-if="!row.shared" kind="BOX" :id="row.id" compact />
      <svg viewBox="0 0 24 24" class="furn-ico-sm" aria-hidden="true">
        <component :is="pt.tag" v-for="(pt, i) in furnitureIcon(row.type)" :key="i" v-bind="pt.attrs" />
      </svg>
    </template>
    <el-table-column :label="$t('item.roomName')" min-width="205">
      <template #default="{ row }">{{ location(row.roomId) }}</template>
    </el-table-column>
    <el-table-column prop="type" :label="$t('item.furnitureType')" width="100" />
    <el-table-column prop="note" :label="$t('item.note')" min-width="110" show-overflow-tooltip />
  </PlaceRows>
</template>
<script setup>
import TouchBind from '@/components/TouchBind.vue'
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import PlaceRows from './PlaceRows.vue'
const query = defineModel('query', { default: '' })
import { furnitureIcon } from '@/utils/furnitureIcon'
import { placePath } from '@/utils/itemLookup'
const props = defineProps({
  houses: { type: Array, default: () => [] },
  rooms: { type: Array, default: () => [] },
  furnitures: { type: Array, default: () => [] },
})
const { t } = useI18n()
defineEmits(['filter-change', 'add', 'edit', 'remove'])
const roomFilter = defineModel('roomFilter', { default: null })
const names = computed(() => {
  const homes = new Map(props.houses.map((h) => [String(h.id), h.name]))
  return new Map(
    props.rooms.map((r) => [
      String(r.id),
      placePath({ house_id: r.houseId, house_name: homes.get(String(r.houseId)), floor: r.floor, room_name: r.name }),
    ]),
  )
})
const location = (id) => (id == null ? t('item.library') : names.value.get(String(id)) || t('windowTools.noAnchor'))
const detail = (row) => [location(row.roomId), row.type].filter(Boolean).join(' · ')
</script>
<style scoped>
.furn-ico-sm {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  fill: none;
  stroke: var(--color-brand);
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}
</style>
