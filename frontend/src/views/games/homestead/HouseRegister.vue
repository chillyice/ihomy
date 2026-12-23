<template>
  <section class="register">
    <header class="hs-page-head">
      <h2>{{ t('HONORS') }}</h2>
      <button @click="load" :disabled="loading">{{ t('refresh') }}</button>
    </header>
    <nav class="hs-page-tabs">
      <button
        v-for="key in ['medals', 'ranking']"
        :key="key"
        class="hs-filter-chip"
        :class="{ 'is-on': tab === key }"
        :aria-pressed="tab === key"
        @click="tab = key"
      >
        {{ t(key) }} · {{ key === 'medals' ? unlocked + ' / ' + medals.length : ranking.length }}
      </button>
    </nav>
    <p v-if="loading" role="status">{{ $t('common.loading') }}</p>
    <p v-else-if="failed.includes(tab)" role="alert">
      {{ $t('games.homestead.loadFailed') }} <button class="hs-mini" @click="load">{{ $t('common.retry') }}</button>
    </p>
    <template v-else-if="tab === 'medals'">
      <div v-if="medals.length" class="badges">
        <article v-for="m in medals" :key="m.code" :class="{ earned: m.unlocked }">
          <span aria-hidden="true">{{ m.icon }}</span>
          <div>
            <strong>{{ $t(catalogKeys(m.code).name) }}</strong>
            <p>{{ $t(catalogKeys(m.code).desc) }}</p>
            <progress :value="m.unlocked ? 100 : progressPercent(m)" max="100" :aria-label="$t(catalogKeys(m.code).name)"></progress>
            <small v-if="m.unlocked">{{ $t('achievements.unlockedAt', { date: unlockDate(m.unlockedAt) }) }} · +{{ m.score }}</small>
            <small v-else>{{ m.progress }} / {{ m.threshold }}</small>
          </div>
        </article>
      </div>
      <p v-else>{{ t('emptyRecords') }}</p>
    </template>
    <template v-else>
      <ol v-if="ranking.length">
        <li v-for="r in ranking" :key="r.userId" :class="{ earned: r.isMe }">
          <b>{{ r.rank }}</b>
          <div>
            <strong>{{ r.name }} {{ r.isMe ? t('myself') : '' }}</strong
            ><small>{{ t('effort', { n: r.totalActions, level: r.combatLevel }) }}</small>
          </div>
          <span
            >{{ t('score') }} <b>{{ Number(r.score).toLocaleString(locale) }}</b></span
          >
        </li>
      </ol>
      <p v-else>{{ t('emptyRecords') }}</p>
    </template>
  </section>
</template>
<script setup>
import { computed, ref, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { achievementsApi, homesteadApi } from '@/api'
import { catalogKeys, progressPercent, unlockDate } from '@/utils/achievements'
import { atlasMessages } from './atlasMessages'
const { t, locale } = useI18n({ useScope: 'local', messages: atlasMessages })
const tab = ref('medals'),
  ranking = ref([]),
  medals = ref([]),
  failed = ref([]),
  loading = ref(false)
const unlocked = computed(() => medals.value.filter((m) => m.unlocked).length)
async function load() {
  loading.value = true
  failed.value = []
  try {
    const [a, b] = await Promise.allSettled([achievementsApi.overview(), homesteadApi.ranking()])
    if (a.status === 'fulfilled') medals.value = (a.value?.items || []).filter((m) => m.code.startsWith('homestead_'))
    else failed.value.push('medals')
    if (b.status === 'fulfilled') ranking.value = b.value?.ranking || []
    else failed.value.push('ranking')
  } finally {
    loading.value = false
  }
}
onMounted(load)
</script>
<style scoped>
.register {
  display: grid;
  gap: 14px;
}
header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
header button {
  border: 1px solid #cbad6d;
  background: #163931;
  color: #ffe5ae;
  padding: 9px 16px;
  border-radius: 12px;
  cursor: pointer;
}
.badges {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(275px, 100%), 1fr));
  gap: 12px;
}
article,
li {
  display: flex;
  gap: 14px;
  padding: 18px;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-card);
  align-items: center;
}
article > span,
li > b {
  font-size: 30px;
}
article div,
li div {
  flex: 1;
}
small {
  display: block;
  font-variant-numeric: tabular-nums;
}
p {
  margin: 6px 0;
  font-size: 13px;
}
progress {
  width: 100%;
  height: 8px;
  accent-color: #47836b;
}
ol {
  display: grid;
  gap: 10px;
  padding: 0;
}
.earned {
  color: #fff0ca;
  background: linear-gradient(120deg, #193a30, #265548);
  border-color: #b89052;
}
.earned progress {
  accent-color: #f0bb62;
}
</style>
