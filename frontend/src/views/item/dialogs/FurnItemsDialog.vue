<template>
  <el-dialog v-model="visible" append-to-body :title="title" width="min(94vw,540px)" destroy-on-close>
    <div class="cabinet-controls">
      <el-input v-model="query" clearable :placeholder="$t('windowTools.furnQuery')" :aria-label="$t('windowTools.furnQuery')" />
      <el-button type="primary" :icon="Plus" @click="emit('add', cabinet)">{{ $t('item.addItem') }}</el-button>
      <el-button text :icon="Edit" @click="emit('edit-cabinet', cabinet)">{{ $t('item.editFurniture') }}</el-button>
      <el-button v-if="contents.length" text @click="toggleSelection">{{
        selecting ? $t('common.cancel') : $t('windowTools.movable')
      }}</el-button>
    </div>
    <div v-if="nearby.size" class="cluster-note">
      <span>{{ $t('windowTools.pinRange', { n: nearby.size }) }}</span>
      <el-button text type="primary" @click="nearby = new Set()">{{ $t('windowTools.fullCabinet') }}</el-button>
    </div>
    <ul class="cabinet-rows" v-if="filtered.length">
      <li v-for="it in filtered" :key="it.id">
        <el-checkbox
          v-if="selecting"
          :model-value="selected.includes(it.id)"
          @change="(checked) => (selected = updateSelection(selected, it.id, checked))"
          :aria-label="it.name"
          :disabled="!canEditItem(it)"
        />
        <img v-if="it.imageUrl && !failed.has(it.id)" loading="lazy" :src="it.imageUrl" :alt="it.name" @error="failed.add(it.id)" />
        <span v-else class="cabinet-art" aria-hidden="true">{{ it.name?.slice(0, 1) }}</span>
        <div class="cabinet-copy">
          <strong>{{ it.name }}</strong>
          <span>{{ it.position || $t('windowTools.itemNoText') }}</span>
          <button v-if="allowFocus && !selecting && isManual(it)" type="button" class="spot-link" @click="showLocation(it)">
            {{ $t('windowTools.showSpot') }}
          </button>
        </div>
        <template v-if="!selecting && canEditItem(it)">
          <el-button text :icon="Edit" :aria-label="$t('common.edit') + ' ' + it.name" @click="emit('edit', it)" />
          <el-button type="danger" text :icon="Delete" :aria-label="$t('common.delete') + ' ' + it.name" @click="emit('remove', it)" />
        </template>
        <span v-if="!canEditItem(it)">{{ $t('windowTools.readItem') }}</span>
      </li>
    </ul>
    <p v-else class="cabinet-empty">{{ query ? $t('windowTools.furnNoMatch') : $t('windowTools.furnEmpty') }}</p>
    <template v-if="selecting" #footer>
      <el-button type="primary" :disabled="!selected.length" @click="move"
        >{{ $t('windowTools.movable') }} · {{ selected.length }}</el-button
      >
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Plus, Edit, Delete } from '@element-plus/icons-vue'
import { sameId, normalizedItem, canEditItem, isManual, updateSelection } from '../itemLocation'
const props = defineProps({ allowFocus: Boolean, floorPlan: { type: Object, required: true } })
const emit = defineEmits(['add', 'edit', 'edit-cabinet', 'remove', 'batch', 'focus'])
const { t } = useI18n()
const nearby = ref(new Set())
const visible = ref(false),
  id = ref(),
  query = ref(''),
  selected = ref([]),
  selecting = ref(false),
  failed = ref(new Set())
const cabinet = computed(() => props.floorPlan.furnitures.find((x) => sameId(x.id, id.value)))
const contents = computed(() => props.floorPlan.items.map(normalizedItem).filter((it) => sameId(it.furnitureId, id.value)))
const title = computed(() => t('windowTools.inCabinet', { name: cabinet.value?.name || '', count: contents.value.length }))
const filtered = computed(() => {
  const q = query.value.trim().toLocaleLowerCase()
  return contents.value.filter(
    (it) =>
      (!nearby.value.size || nearby.value.has(it.id)) &&
      (!q || [it.name, it.aliases, it.position].some((v) => v?.toLocaleLowerCase().includes(q))),
  )
})
function toggleSelection() {
  selecting.value = !selecting.value
  selected.value = []
}
function showLocation(item) {
  visible.value = false
  emit('focus', item)
}
function move() {
  const rows = contents.value.filter((it) => selected.value.includes(it.id))
  emit('batch', rows, rows.length - filtered.value.filter((it) => selected.value.includes(it.id)).length)
}
function reset() {
  selecting.value = false
  selected.value = []
}
function open(value, group = []) {
  nearby.value = new Set(group)
  id.value = value
  reset()
  query.value = ''
  failed.value.clear()
  visible.value = !!cabinet.value
}
watch(cabinet, (c) => {
  if (!c) visible.value = false
})
defineExpose({ open, reset })
</script>
<style scoped>
.cluster-note {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.spot-link {
  border: 0;
  background: none;
  display: block;
  padding: 4px 0;
  min-height: 32px;
  cursor: pointer;
  color: var(--color-brand);
  font: inherit;
  text-align: start;
}
.cabinet-controls {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.cabinet-controls .el-input {
  width: 100%;
  margin-bottom: 5px;
}
.cabinet-controls .el-button {
  margin: 0;
  padding: 8px;
  min-height: 36px;
}
.cabinet-rows {
  padding: 0;
  margin: 12px 0 0;
  list-style: none;
  overflow: auto;
  max-height: min(48dvh, 480px);
}
.cabinet-rows li {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 0;
  border-top: 1px solid var(--color-border);
}
.cabinet-rows img,
.cabinet-art {
  display: grid;
  place-items: center;
  object-fit: cover;
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  border-radius: 10px;
  background: var(--color-card-2);
  color: var(--color-brand);
}
.cabinet-copy {
  display: grid;
  gap: 3px;
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
  line-height: 1.55;
}
.cabinet-copy span,
.cabinet-empty {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.cabinet-rows .el-button {
  min-width: 34px;
  min-height: 38px;
  padding: 6px;
  margin: 0;
}
.cabinet-empty {
  text-align: center;
  padding: 32px 0 24px;
}
</style>
