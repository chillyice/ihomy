<template>
  <PageToolbar :card="false" :root-class="selectMode ? 'page-toolbar picking-items' : 'page-toolbar'">
    <div class="item-query" :class="{ picking: selectMode }">
      <template v-if="!selectMode">
        <div class="tb-left">
          <el-input
            v-model="keyword"
            :placeholder="$t('item.searchPh')"
            clearable
            :aria-label="$t('item.searchPh')"
            @keyup.enter="$emit('search')"
            @clear="$emit('search')"
          >
            <template #append
              ><el-button @click="$emit('search')">{{ $t('item.search') }}</el-button></template
            >
          </el-input>
        </div>
        <div class="tb-right">
          <el-button :disabled="!items.length" @click="$emit('toggle-select')">{{ $t('item.select') }}</el-button>
          <el-button @click="$emit('ai-register')">✨ {{ $t('item.aiRegister') }}</el-button>
          <el-button type="primary" @click="$emit('add')">{{ $t('item.addItem') }}</el-button>
        </div>
      </template>
      <div v-else class="tb-right">
        <span class="select-count" aria-live="polite"
          >{{ $t('item.selectedItems', { n: selectedIds.length })
          }}<small v-if="hidden"> · {{ $t('windowTools.moveHidden', { count: hidden }) }}</small></span
        >
        <el-button @click="$emit('toggle-select')">{{ $t('item.cancelSelect') }}</el-button>
        <el-button type="primary" :disabled="!selectedIds.length" @click="$emit('batch', hidden)">{{
          $t('windowTools.movable')
        }}</el-button>
      </div>
    </div>
  </PageToolbar>
  <div class="item-filters">
    <el-input
      v-if="selectMode"
      v-model="keyword"
      clearable
      :placeholder="$t('item.searchPh')"
      :aria-label="$t('item.searchPh')"
      @keyup.enter="$emit('search')"
      @clear="$emit('search')"
    >
      <template #append
        ><el-button @click="$emit('search')">{{ $t('item.search') }}</el-button></template
      >
    </el-input>
    <el-select v-model="filter" :aria-label="$t('windowTools.itemArea')">
      <el-option v-for="reason in reasons" :key="reason" :label="$t('windowTools.' + reason) + ' · ' + counts[reason]" :value="reason" />
    </el-select>
  </div>
  <el-empty
    v-if="!visibleRows.length"
    :description="filter === 'allItems' && !keyword ? $t('item.emptyItems') : $t('windowTools.furnNoMatch')"
  />
  <el-card
    v-a11y-click
    v-for="it in visibleRows"
    :key="it.id"
    shadow="hover"
    class="item-card paper-surface"
    :data-item-id="it.id"
    :class="{ 'is-pick': selectMode && canEditItem(it), selected: selectMode && selectedIds.includes(it.id) }"
    @click="selectMode ? canEditItem(it) && $emit('pick', it) : $emit('locate', it)"
  >
    <span v-if="selectMode && canEditItem(it)" class="pick-badge" :class="{ on: selectedIds.includes(it.id) }">
      <svg viewBox="0 0 16 16" width="12" height="12">
        <path d="M3 8.5 L6.5 12 L13 4.5" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
    </span>
    <div class="item-main">
      <img
        v-if="it.image_url && !broken.has(it.id)"
        loading="lazy"
        @error="broken.add(it.id)"
        :src="it.image_url"
        class="item-avatar"
        :alt="it.name || ''"
      />
      <span class="item-name">{{ it.name }}</span>
      <el-tag size="small">{{ dictText(t, 'item_type', it.type) }}</el-tag>
      <el-tag v-if="!canEditItem(it)" size="small" type="info">{{ $t('windowTools.readItem') }}</el-tag>
      <el-tag v-if="checkReason(it)" size="small" type="warning">{{ $t('windowTools.' + checkReason(it)) }}</el-tag>
    </div>
    <div v-if="it.position" class="item-description">{{ it.position }}</div>
    <div class="item-path">{{ placePath(it) || $t('windowTools.noAnchor') }}</div>
    <div class="item-ops" @click.stop>
      <TouchBind v-if="!selectMode && !it.sharedFrom && !it.shared" kind="ITEM" :id="it.id" compact />
      <el-button v-if="!selectMode || canSeePlan(it)" text type="primary" @click="$emit('locate', it)">{{
        $t(levelOf(it) !== 'text' ? 'windowTools.reviewLocation' : 'windowTools.readNote')
      }}</el-button>
      <template v-if="!selectMode && canEditItem(it)">
        <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
          <el-button :aria-label="$t('common.edit') + ' ' + it.name" text @click="$emit('edit', it)"
            ><el-icon><Edit /></el-icon
          ></el-button>
        </el-tooltip>
        <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
          <el-button :aria-label="$t('common.delete') + ' ' + it.name" text type="danger" @click="$emit('remove', it)"
            ><el-icon><Delete /></el-icon
          ></el-button>
        </el-tooltip>
      </template>
    </div>
  </el-card>
</template>

<script setup>
import TouchBind from '@/components/TouchBind.vue'
import { computed, ref } from 'vue'
import { placePath, canEditItem, canSeePlan, levelOf, checkReason } from '../itemLocation'
import { useI18n } from 'vue-i18n'
import { Edit, Delete } from '@element-plus/icons-vue'
import { dictText } from '@/utils/dict'
import PageToolbar from '@/components/PageToolbar.vue'

const { t } = useI18n()

const props = defineProps({
  items: { type: Array, default: () => [] },
  selectMode: Boolean,
  selectedIds: { type: Array, default: () => [] },
})
defineEmits(['search', 'toggle-select', 'pick', 'add', 'ai-register', 'batch', 'edit', 'remove', 'locate'])
const keyword = defineModel('keyword', { default: '' })
const reasons = ['allItems', 'organize', 'unassigned', 'notPlaced', 'verifyMark', 'adjustBox']
const filter = defineModel('filter', { default: 'allItems' })
const broken = ref(new Set())
const matches = (item, reason) => reason === 'allItems' || (reason === 'organize' ? !!checkReason(item) : checkReason(item) === reason)
const counts = computed(() => Object.fromEntries(reasons.map((k) => [k, props.items.filter((it) => matches(it, k)).length])))
const visibleRows = computed(() => props.items.filter((it) => matches(it, filter.value)))
const hidden = computed(() => {
  const ids = new Set(visibleRows.value.map((it) => it.id))
  return props.selectedIds.filter((id) => !ids.has(id)).length
})
</script>

<style scoped>
.item-query {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  min-width: 0;
  flex-wrap: wrap;
}
.item-query .tb-left {
  flex: 1 1 232px;
  max-width: 355px;
  min-width: 0;
}
.fp-page .item-query .tb-right {
  flex-wrap: wrap;
  white-space: normal;
  overflow: visible;
}
.item-query .tb-right :deep(.el-button) {
  margin: 0;
}
.item-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}
.item-filters .el-select {
  width: min(230px, 100%);
}
.item-filters .el-input {
  width: min(260px, 100%);
}
.item-description {
  font-size: 14px;
  line-height: 1.55;
  margin-top: 8px;
}
.item-card {
  overflow-wrap: anywhere;
  position: relative;
  margin-bottom: 12px;
}
.item-card.is-pick {
  cursor: pointer;
}
.item-card.selected {
  outline: 2px solid var(--leaf-accent);
  outline-offset: -2px;
}
.select-count {
  font-size: 13px;
  color: var(--color-text-secondary);
  margin-right: 8px;
}
.item-main {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
/* 物品头像(列表卡片) */
.item-avatar {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  object-fit: cover;
  flex-shrink: 0;
}
.item-name {
  font-size: 16px;
  font-weight: 600;
}
.item-path {
  color: var(--color-text-secondary);
  font-size: 13px;
  margin-top: 4px;
}
.item-ops {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  margin-top: 8px;
}
.item-ops :deep(.el-button) {
  padding: 5px 6px;
  min-width: 36px;
  min-height: 36px;
}
.item-ops :deep(.el-button + .el-button) {
  margin-left: 4px;
}
@media (max-width: 719px) {
  .item-query .tb-left,
  .item-query .tb-right {
    flex: 1 0 100%;
    max-width: 100%;
  }
  .item-query .tb-right :deep(.el-button) {
    padding-inline: 10px;
    white-space: normal;
    line-height: 1.35;
    height: auto;
  }
  .item-filters :deep(.el-button),
  .item-filters :deep(.el-input__wrapper),
  .item-filters :deep(.el-select__wrapper) {
    min-height: 44px;
    min-width: 44px;
  }
  .item-card :deep(.el-card__body) {
    padding: 14px;
  }
  .select-count {
    margin-right: auto;
    overflow-wrap: anywhere;
  }
  .item-filters .el-select,
  .item-filters .el-input {
    width: 100%;
  }
  .item-ops :deep(.el-button) {
    margin: 0;
  }
}
</style>
