<template>
  <div class="tt-head tt-home-head">
    <h1 :class="{ 'tt-personal': manage }">
      <span class="tt-screen-title">{{ t('title') }}</span>
      <span v-if="manage" class="tt-personal-title">{{ t('home') }}</span>
    </h1>
    <button v-if="manage" class="tt-btn tt-primary" @click="go({ new: '1' })">
      <el-icon><Plus /></el-icon>{{ t('new') }}
    </button>
  </div>
  <div class="tt-hub">
    <aside class="tt-stack">
      <section class="card tt-panel tt-scan-panel">
        <TouchScanner>
          <button class="tt-btn" @click="go({ receive: '1' })">
            <el-icon><Monitor /></el-icon>{{ t('receive') }}
          </button>
        </TouchScanner>
      </section>
    </aside>
    <section v-if="manage" class="tt-stack">
      <div class="tt-head tt-small">
        <h2 class="section-label tt-list-heading">{{ t('home') }}</h2>
        <form class="tt-search" @submit.prevent="load()">
          <el-input v-model="search" clearable maxlength="64" :placeholder="t('search')" :aria-label="t('search')" @clear="load()" />
          <button class="tt-btn" :aria-label="t('searchBtn')">
            <el-icon><Search /></el-icon>
          </button>
        </form>
      </div>
      <div v-if="rows.length" class="tt-grid">
        <article v-for="row in rows" :key="row.code" class="card tt-tile">
          <button class="tt-summary" @click="go({ tag: row.code })">
            <span class="tt-mark" :data-palette="row.theme" aria-hidden="true">{{ row.glyph || '🏷️' }}</span>
            <span class="tt-grow">
              <strong>{{ row.title }}</strong>
              <span class="tt-muted"
                >{{ row.count ? t('count', { n: row.count }) : t('unbound')
                }}<template v-if="row.opens"> · {{ t('visits', { n: row.opens }) }}</template></span
              >
            </span>
            <span v-if="row.count" class="tt-pill" :class="{ paused: !row.enabled }">{{ t(row.enabled ? 'active' : 'disabled') }}</span>
            <el-icon><ArrowRight /></el-icon>
          </button>
          <div class="tt-tile-ops">
            <button
              v-if="row.recent?.length"
              class="tt-link tt-recent"
              :aria-expanded="historyCode === row.code"
              @click="historyCode = historyCode === row.code ? '' : row.code"
            >
              {{ t('recent') }} <span aria-hidden="true">{{ historyCode === row.code ? '▴' : '▾' }}</span>
            </button>
            <span class="tt-grow"></span>
            <button v-if="row.enabled" class="tt-link" @click="router.push('/n/' + row.code)">{{ t('open') }}</button>
            <button class="tt-link" @click="go({ tag: row.code })">{{ row.enabled ? t('qr') : t('returnTags') }}</button>
          </div>
          <div v-if="historyCode === row.code" class="tt-history">
            <time v-for="(stamp, index) in row.recent" :key="index" class="tt-muted">{{
              new Date(stamp * 1000).toLocaleString(locale)
            }}</time>
            <p class="tt-muted">{{ t('logHint') }}</p>
          </div>
        </article>
      </div>
      <div v-else-if="!busy && !error" class="card tt-notice">
        <template v-if="!lastSearch">
          <el-icon class="tt-empty-icon"><PriceTag /></el-icon>
          <h2>{{ t('first') }}</h2>
          <p>{{ t('samples') }}</p>
          <div class="tt-shortcuts">
            <button v-for="kind in ['TODAY_MEALS', 'RECIPE', 'ALBUM', 'MESSAGE']" :key="kind" class="tt-btn" @click="go({ kind })">
              <span aria-hidden="true">{{ symbols[kind] }}</span
              >{{ t(kind) }}
            </button>
          </div>
        </template>
        <p v-else>{{ t('empty') }}</p>
      </div>
      <p v-if="busy" role="status">{{ t('loading') }}</p>
      <button v-else-if="error" class="tt-btn" @click="load()">{{ t('retry') }}</button>
      <button v-else-if="before" class="tt-btn" @click="load(true)">{{ t('more') }}</button>
    </section>
    <p v-else class="tt-muted">{{ t('restricted') }}</p>
  </div>
</template>
<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Plus, Search, Monitor, ArrowRight, PriceTag } from '@element-plus/icons-vue'
import { touchApi } from '@/api'
import { useTouchText } from './messages'
import { symbols } from './model'
import TouchScanner from './TouchScanner.vue'
const props = defineProps({ manage: Boolean })
const { t, locale } = useTouchText()
const router = useRouter()
const historyCode = ref('')
const search = ref(''),
  lastSearch = ref(''),
  rows = ref([]),
  before = ref(null),
  busy = ref(false),
  error = ref(false)
const go = (query) => router.push({ path: '/touch', query })
let sequence = 0
async function load(more = false) {
  const n = ++sequence,
    term = more ? lastSearch.value : search.value.trim()
  busy.value = true
  error.value = false
  try {
    const page = await touchApi.mine(term, more ? before.value : null)
    if (n !== sequence) return
    rows.value = more ? [...rows.value, ...page.rows] : page.rows
    before.value = page.before
    lastSearch.value = term
  } catch {
    if (n === sequence) error.value = true
  } finally {
    if (n === sequence) busy.value = false
  }
}
onMounted(() => {
  if (props.manage) load()
})
</script>
