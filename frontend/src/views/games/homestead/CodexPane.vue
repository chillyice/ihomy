<template>
  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.codex.title') }}</span>
    <em>{{ $t('games.homestead.codex.counts', { i: counts.items, t: counts.tools, g: counts.gears }) }}</em>
  </h2>
  <div class="hs-codex-bar">
    <input
      v-model="keyword"
      class="hs-codex-search"
      type="search"
      :placeholder="$t('games.homestead.codex.search')"
      :aria-label="$t('games.homestead.codex.search')"
    />
    <div class="hs-codex-tabs">
      <button
        v-for="tab in CODEX_TABS"
        :key="tab"
        type="button"
        class="hs-mini"
        :class="{ 'is-main': tab === activeTab }"
        :aria-pressed="tab === activeTab"
        @click="activeTab = tab"
      >
        {{ tabLabel(tab) }}
      </button>
    </div>
    <!-- 装备页签加材质筛选:同格主材版/特产版是两件独立蓝本,按材质只看一版 -->
    <select
      v-if="activeTab === 'GEAR' && materialOptions.length"
      v-model="materialPick"
      class="hs-codex-material"
      :aria-label="$t('games.homestead.gear.material')"
    >
      <option value="ALL">{{ $t('games.homestead.gear.materialAll') }}</option>
      <option v-for="option in materialOptions" :key="option.code" :value="option.code">{{ option.name }}</option>
    </select>
  </div>
  <p v-if="!groups.length" class="hs-empty">{{ $t('games.homestead.codex.empty') }}</p>
  <section v-for="group in groups" :key="group.category" class="hs-codex-group">
    <h3 class="hs-sub">
      {{ $t('games.homestead.category.' + group.category) }}
      <em>{{ $t('games.homestead.codex.groupCount', { n: group.rows.length }) }}</em>
    </h3>
    <ItemTiles
      :rows="group.rows.slice(0, limit(group)).map(toTile)"
      :selected="selected"
      :label="$t('games.homestead.category.' + group.category)"
      @select="pick"
    />
    <div v-if="group.rows.length > step" class="codex-more">
      <button v-if="limit(group) < group.rows.length" class="hs-mini" type="button" @click="limits[group.category] = limit(group) + step">
        {{ $t('games.homestead.codex.more', { n: Math.min(group.rows.length - limit(group), step) }) }}
      </button>
      <button v-if="limit(group) > step" class="hs-mini" type="button" @click="limits[group.category] = step">
        {{ $t('games.homestead.codex.less') }}
      </button>
    </div>
  </section>
</template>
<script setup>
// 图鉴:按内容表(蓝本)列出全部物品/工具/装备,未拥有的也能查到;点条目开「来源与用途」。
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { CODEX_TABS, codexCounts, codexGearMaterials, filterCodex, groupCodex } from '@/utils/games/homesteadCodex.js'

import { pickName } from '@/utils/games/homestead'
import ItemTiles from './ItemTiles.vue'

const props = defineProps({
  entries: { type: Array, default: () => [] },
})
const emit = defineEmits(['inspect'])
const { t, locale } = useI18n()
const keyword = ref('')
const activeTab = ref('ALL')
const selected = ref('')
const materialPick = ref('ALL')
const step = 18
const limits = ref({})
const limit = (group) => limits.value[group.category] || step
watch([keyword, activeTab, materialPick], () => {
  limits.value = {}
})
const counts = computed(() => codexCounts(props.entries))
const materialOptions = computed(() => codexGearMaterials(props.entries))
const groups = computed(() =>
  groupCodex(filterCodex(props.entries, activeTab.value, keyword.value, activeTab.value === 'GEAR' ? materialPick.value : '')),
)
const tabLabel = (tab) => (tab === 'ALL' ? t('games.homestead.codex.all') : t('games.homestead.category.' + tab))
function toTile(entry) {
  return {
    key: entry.key,
    code: entry.code,
    name: entry.oldReward ? t('games.homestead.remake.oldReward', { name: pickName(entry, locale.value) }) : pickName(entry, locale.value),
    tier: entry.kind === 'ITEM' ? entry.tier : 0,
    badge: entry.kind === 'TOOL' ? (entry.tier > 0 ? 'T' + entry.tier : '') : entry.qty > 0 ? String(entry.qty) : '',
    muted: !entry.owned,
  }
}
function pick(row) {
  selected.value = row.key
  emit('inspect', row.code)
}
</script>
<style scoped>
.codex-more {
  display: flex;
  gap: 8px;
  margin-top: 8px;
  justify-content: center;
}
.hs-codex-bar {
  display: grid;
  gap: 8px;
  margin-bottom: 12px;
}
.hs-codex-search {
  width: 100%;
  max-width: 320px;
  padding: 7px 10px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
}
.hs-codex-search:focus {
  outline: none;
  border-color: var(--gs-accent);
}
.hs-codex-material {
  justify-self: start;
  min-width: 160px;
  padding: 7px 10px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
}
.hs-codex-material:focus {
  outline: none;
  border-color: var(--gs-accent);
}
.hs-codex-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.hs-codex-group + .hs-codex-group {
  margin-top: 14px;
}
.hs-codex-group .hs-sub em {
  margin-left: 6px;
  font-style: normal;
  font-weight: 400;
  color: var(--color-text-secondary);
}
</style>
