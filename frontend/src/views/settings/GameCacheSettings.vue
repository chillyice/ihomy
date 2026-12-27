<template>
  <section class="card settings-card" :aria-label="text('title')" :aria-busy="loading || clearing">
    <h3 class="section-label cache-row">
      {{ text('title') }}
      <span v-if="!loading && !failed" class="cache-size">{{ formatBytes(totalBytes) }}</span>
    </h3>
    <div v-if="loading" class="cache-note" role="status">{{ $t('common.loading') }}</div>
    <div v-else-if="failed" class="cache-row">
      <span class="cache-note" role="alert">{{ text('loadError') }}</span>
      <el-button @click="load">{{ $t('common.retry') }}</el-button>
    </div>
    <div v-else-if="!entries.length" class="cache-note" role="status">{{ text('empty') }}</div>
    <template v-else>
      <p class="cache-note">{{ text('hint') }}</p>
      <el-checkbox-group v-model="selected" :aria-label="text('title')" :disabled="clearing">
        <el-checkbox v-for="item in entries" :key="item.group" :value="item.group" class="cache-item">
          <span class="cache-name">{{ groupName(item.group) }}</span>
          <span class="cache-size">{{ formatBytes(item.bytes) }}</span>
        </el-checkbox>
      </el-checkbox-group>
      <div class="cache-row cache-actions">
        <el-checkbox
          :model-value="selected.length === entries.length"
          :indeterminate="selected.length > 0 && selected.length < entries.length"
          :disabled="clearing"
          @change="toggleAll"
        >
          {{ $t('common.selectAll') }}
        </el-checkbox>
        <el-button type="primary" plain :disabled="!selected.length" :loading="clearing" @click="clearSelected">
          {{ selected.length ? text('clearSize', { size: formatBytes(selectedBytes) }) : text('clear') }}
        </el-button>
      </div>
    </template>
  </section>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listGameCache, clearGameCache } from '@/native/gameCache'
import { formatBytes } from '@/utils/backupRules'

const { t } = useI18n({ useScope: 'global' })
const { t: text } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      title: '游戏缓存',
      empty: '本机暂无游戏缓存。玩游戏时会按需下载资源。',
      hint: '选择要清理的游戏资源。存档和进度会保留，下次玩时会按需重新下载。',
      loadError: '无法读取游戏缓存。',
      clear: '清理缓存',
      clearSize: '清理 {size}',
      confirm: '清理所选的 {size} 游戏资源？存档和进度会保留，下次玩时需要联网下载。',
      cleared: '已清理所选缓存',
      clearError: '未能清理全部所选缓存，请重试。',
      poker: '扑克牌面',
      emulator: '模拟器资源',
      other: '其他游戏资源',
    },
    en: {
      title: 'Game cache',
      empty: 'No games cached on this device. Resources download as you play.',
      hint: 'Choose which resources to remove. Your saves and progress stay intact. Games download resources again as needed.',
      loadError: 'Could not read the game cache.',
      clear: 'Clear cache',
      clearSize: 'Clear {size}',
      confirm:
        'Clear {size} of game resources? Your saves and progress will stay intact. You’ll need an internet connection to download these resources again.',
      cleared: 'Selected cache cleared',
      clearError: 'Some resources could not be cleared. Try again.',
      poker: 'Playing cards',
      emulator: 'Emulator resources',
      other: 'Other game resources',
    },
  },
})

function groupName(group) {
  if (group === 'arrow-escape') return t('games.arrowEscape.title')
  if (group === 'garden') return t('gardenEntry.name')
  if (['bubble', 'space-cadet', 'trex'].includes(group)) return t(`games.embedded.${group}.title`)
  if (['homestead', 'huarong', 'mahjong', 'petlink', 'embermoon'].includes(group)) return t(`games.${group}.title`)
  if (['emulator', 'poker', 'other'].includes(group)) return text(group)
  return group
}

const entries = ref([])
const selected = ref([])
const loading = ref(true)
const failed = ref(false)
const clearing = ref(false)
const totalBytes = computed(() => entries.value.reduce((sum, item) => sum + item.bytes, 0))
const selectedBytes = computed(() => entries.value.reduce((sum, item) => sum + (selected.value.includes(item.group) ? item.bytes : 0), 0))

function toggleAll(checked) {
  selected.value = checked ? entries.value.map((item) => item.group) : []
}

async function load() {
  loading.value = true
  failed.value = false
  try {
    entries.value = (await listGameCache()).sort((a, b) => b.bytes - a.bytes)
    selected.value = selected.value.filter((group) => entries.value.some((item) => item.group === group))
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}

async function clearSelected() {
  if (clearing.value || !selected.value.length) return
  const groups = [...selected.value]
  try {
    await ElMessageBox.confirm(text('confirm', { size: formatBytes(selectedBytes.value) }), text('title'), {
      type: 'warning',
      confirmButtonText: text('clear'),
      cancelButtonText: t('common.cancel'),
    })
  } catch {
    return
  }

  clearing.value = true
  try {
    await clearGameCache(groups)
    selected.value = []
    ElMessage.success(text('cleared'))
  } catch {
    ElMessage.error(text('clearError'))
  } finally {
    clearing.value = false
    await load()
  }
}

onMounted(load)
</script>

<style scoped>
.cache-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.cache-note {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 12.5px;
  line-height: 1.5;
}
.cache-item {
  width: 100%;
  min-height: 44px;
  height: auto;
  margin-right: 0;
}
.cache-item :deep(.el-checkbox__label) {
  display: flex;
  flex: 1;
  min-width: 0;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.cache-name {
  white-space: normal;
  overflow-wrap: anywhere;
}
.cache-size {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.cache-actions {
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
}
</style>
