<template>
  <button
    v-if="!isChild"
    type="button"
    class="search-trigger"
    :class="{ compact }"
    aria-haspopup="dialog"
    aria-keyshortcuts="Control+k Meta+k"
    :aria-label="$t('command.placeholder')"
    :title="$t('command.placeholder')"
    @click="openPalette"
  >
    <el-icon aria-hidden="true"><Search /></el-icon>
    <template v-if="!compact">
      <span>{{ $t('common.search') }}</span>
      <kbd v-if="hasPointer">{{ shortcut }}</kbd>
    </template>
  </button>
</template>

<script setup>
import { Search } from '@element-plus/icons-vue'
import { useDevice } from '@/composables/useDevice'
import { useDisplayMode } from '@/composables/useDisplayMode'
import { openPalette } from '@/composables/useHotkeys'

defineProps({ compact: Boolean })
const { isChild } = useDisplayMode()
const { hasPointer } = useDevice()
const shortcut = /Mac|iPad|iPhone/.test(navigator.platform) ? '⌘ K' : 'Ctrl K'
</script>

<style scoped>
.search-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  gap: 7px;
  min-height: 36px;
  min-width: 36px;
  padding: 0 10px;
  background: var(--color-card);
  color: var(--color-text);
  border: 1px solid var(--color-border);
  border-radius: 10px;
  font: inherit;
  font-size: 13px;
  white-space: nowrap;
  cursor: pointer;
}
.search-trigger:hover,
.search-trigger:focus-visible {
  color: var(--leaf-ink);
  border-color: var(--leaf-accent);
}
.search-trigger.compact {
  padding: 0;
  background: transparent;
  border-color: transparent;
}
.search-trigger .el-icon {
  font-size: 17px;
}
.search-trigger kbd {
  font: inherit;
  font-size: 12px;
  color: var(--color-text-secondary);
  margin-left: 4px;
}
@media (any-pointer: coarse), (max-width: 768px) {
  .search-trigger {
    min-height: 44px;
    min-width: 44px;
  }
}
</style>
