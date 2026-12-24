<template>
  <div class="job-search" @keydown.esc="clearSearch">
    <input
      v-model="query"
      type="search"
      :aria-label="label('find')"
      :placeholder="label('find')"
      @keydown.enter.prevent="choose(results[0])"
    />
    <div v-if="query.trim()" class="results">
      <button v-for="row in results" :key="row.skill + row.code" type="button" @click="choose(row)">
        <ReferenceIcon :code="row.art" :size="29" />
        <span
          >{{ row.title }}<small>{{ row.skillName }}</small></span
        >
      </button>
      <p v-if="!results.length" role="status">{{ $t('games.homestead.codex.empty') }}</p>
    </div>
  </div>
</template>
<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import ReferenceIcon from './ReferenceIcon.vue'
import { searchJobs } from './productionFlow'
import { pickName } from '@/utils/games/homestead'
const props = defineProps({ content: Object, tools: Array, gear: Array, skills: Array, itemName: Function })
const emit = defineEmits(['choose'])
const query = ref('')
function clearSearch(event) {
  if (!query.value) return
  event.preventDefault()
  event.stopPropagation()
  query.value = ''
  event.currentTarget.querySelector('input')?.focus()
}
const { locale, t: label } = useI18n({
  useScope: 'local',
  messages: { 'zh-CN': { find: '搜索物品或工作' }, en: { find: 'Find item or job' } },
})
const index = computed(() =>
  searchJobs(props.content, props.skills, props.tools, props.gear, (row) => pickName(row, locale.value), props.itemName),
)
const results = computed(() => {
  const q = query.value.trim().toLowerCase()
  if (!q) return []
  return index.value
    .filter((row) => row.query.includes(q))
    .sort((a, b) => Number(b.title.toLowerCase() === q) - Number(a.title.toLowerCase() === q))
})
function choose(row) {
  if (!row) return
  query.value = ''
  emit('choose', row)
}
</script>
<style scoped>
.job-search {
  margin: 0 0 8px;
  min-width: 0;
}
input {
  display: block;
  width: 100%;
  min-width: 0;
  font: inherit;
  font-size: 13px;
  border: 1px solid var(--hs-line-soft);
  background: var(--color-bg);
  color: var(--color-text);
  border-radius: 7px;
  padding: 8px 10px;
}
.results {
  max-height: 46dvh;
  overflow: auto;
  overscroll-behavior: contain;
  background: var(--color-card);
  border-radius: 6px;
  scrollbar-width: thin;
}
.results button {
  display: flex;
  align-items: center;
  text-align: left;
  gap: 6px;
  width: 100%;
  cursor: pointer;
  color: var(--color-text);
  background: transparent;
  border: none;
  border-bottom: 1px solid var(--hs-line);
  font: inherit;
  font-size: 13px;
  padding: 7px 4px;
  overflow-wrap: anywhere;
}
.results button:hover,
.results button:focus-visible {
  background: var(--hs-tone);
  color: var(--hs-gold);
}
small {
  display: block;
  color: var(--color-text-secondary);
}
</style>
