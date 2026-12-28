<template>
  <PageToolbar :card="false">
    <div class="place-tools">
      <el-input v-model="query" clearable :placeholder="searchLabel" :aria-label="searchLabel" :prefix-icon="Search" />
      <slot name="filter" />
      <div class="tb-right">
        <el-button type="primary" @click="$emit('add')">{{ addLabel }}</el-button>
      </div>
    </div>
  </PageToolbar>
  <el-empty v-if="!visible.length" :description="$t(rows.length || query ? 'windowTools.placesMiss' : 'windowTools.placesEmpty')" />
  <ul v-else-if="compactShell || isMobile" class="place-cards">
    <li v-for="row in visible" :key="row.id" class="place-card paper-surface">
      <div class="place-name">
        <slot name="icon" :row="row" />
        <strong>{{ row.name }}</strong>
      </div>
      <PlaceActions :row="row" :can-share="canShare" v-on="actions" />
      <div v-if="row.shared || detail(row) || row.note" class="place-meta">
        <el-tag v-if="row.shared" size="small" type="info">{{ $t('item.sharedFrom', { family: row.ownerFamilyName || '-' }) }}</el-tag>
        <span>{{ detail(row) }}</span>
        <span v-if="row.note" class="place-note">{{ row.note }}</span>
      </div>
    </li>
  </ul>
  <el-table v-else :data="visible" stripe row-key="id">
    <el-table-column :label="nameLabel" min-width="155">
      <template #default="{ row }">
        <span class="place-name"
          ><slot name="icon" :row="row" /><span>{{ row.name }}</span></span
        >
        <el-tag v-if="row.shared" size="small" type="info">{{ $t('item.sharedFrom', { family: row.ownerFamilyName || '-' }) }}</el-tag>
      </template>
    </el-table-column>
    <slot />
    <el-table-column :label="$t('common.actions')" :width="canShare ? 156 : 122">
      <template #default="{ row }"><PlaceActions :row="row" :can-share="canShare" v-on="actions" /></template>
    </el-table-column>
  </el-table>
</template>
<script setup>
import { computed } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { useDevice } from '@/composables/useDevice'
import PageToolbar from '@/components/PageToolbar.vue'
import PlaceActions from './PlaceActions.vue'
const props = defineProps({
  rows: { type: Array, required: true },
  nameLabel: { type: String, required: true },
  searchLabel: { type: String, required: true },
  addLabel: { type: String, required: true },
  detail: { type: Function, required: true },
  canShare: Boolean,
})
const emit = defineEmits(['add', 'share', 'edit', 'remove'])
const actions = { share: (r) => emit('share', r), edit: (r) => emit('edit', r), remove: (r) => emit('remove', r) }
const { compactShell, isMobile } = useDevice()
const query = defineModel('query', { default: '' })
const visible = computed(() => {
  const q = query.value.trim().toLocaleLowerCase()
  if (!q) return props.rows
  return props.rows.filter((r) =>
    [r.name, r.note, r.ownerFamilyName, props.detail(r)].some((value) => value?.toLocaleLowerCase().includes(q)),
  )
})
</script>
<style scoped>
.place-tools {
  display: flex;
  width: 100%;
  min-width: 0;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}
.place-tools > .el-input {
  width: min(100%, 255px);
  flex: 1 1 170px;
  max-width: 355px;
}
.place-tools :deep(.el-select) {
  width: min(240px, 100%);
}
.place-cards {
  display: grid;
  padding: 0;
  list-style: none;
  margin: 0;
  gap: 10px;
  grid-template-columns: repeat(auto-fill, minmax(min(320px, 100%), 1fr));
}
.place-card {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  align-content: start;
  column-gap: 4px;
  padding: 7px 8px 11px 14px;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 14px;
}
.place-name,
.place-meta {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  overflow-wrap: anywhere;
}
.place-name {
  color: var(--color-text);
  font-size: 15px;
  line-height: 1.55;
}
.place-meta {
  grid-column: 1/-1;
  flex-wrap: wrap;
  padding-right: 6px;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.6;
}
.place-meta :deep(.el-tag) {
  white-space: normal;
  height: auto;
  min-height: 22px;
}
.place-note {
  width: 100%;
  font-size: 13px;
}
@media (max-width: 719px) {
  .place-tools > .el-input {
    flex: 1 0 100%;
    max-width: none;
  }
  .place-tools :deep(.el-select) {
    flex: 1 1 105px;
    min-width: 0;
    max-width: 100%;
  }
}
</style>
