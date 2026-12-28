<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('tools.title') }, { label: $t('tools.worldTime.title') }]" />

    <PageToolbar>
      <div class="tb-left">
        <el-input v-model="query" size="small" clearable :placeholder="$t('tools.worldTime.searchPlaceholder')" style="width: 220px" />
      </div>
      <div class="tb-right">
        <span class="desktop-hint wt-hint">{{ $t('tools.worldTime.privacy') }}</span>
      </div>
    </PageToolbar>

    <div class="card wt-now">
      <div class="wt-now-head">
        <span class="section-label">{{ $t('tools.worldTime.localNow') }}</span>
        <span class="wt-now-zone">{{ localTime.zone }} · {{ localTime.offset }}</span>
      </div>
      <div class="wt-now-main">
        <span class="wt-now-time">{{ localTime.time }}</span>
        <span class="wt-now-date">{{ localTime.date }} {{ localTime.weekday }}</span>
      </div>
    </div>

    <template v-if="groups.length">
      <section v-for="group in groups" :key="group.region" class="wt-section">
        <div class="section-label">{{ group.label }}</div>
        <div class="wt-grid">
          <div v-for="city in group.cities" :key="city.id" class="card wt-card" :class="{ 'is-local': city.zone === localZone }">
            <div class="wt-card-head">
              <span class="wt-city">{{ city.name }}</span>
              <span class="wt-offset">{{ city.time.offset }}</span>
            </div>
            <div class="wt-time">{{ city.time.time }}</div>
            <div class="wt-card-foot">
              <span class="wt-date">{{ city.time.date }} {{ city.time.weekday }}</span>
              <span v-if="city.time.dayDiff !== 0" class="wt-day" :class="city.time.dayDiff > 0 ? 'is-next' : 'is-prev'">
                {{ dayText(city.time.dayDiff) }}
              </span>
            </div>
            <div class="wt-zone">
              <span>{{ city.zone }}</span>
              <span v-if="city.zone === localZone" class="wt-local-tag">{{ $t('tools.worldTime.localTag') }}</span>
            </div>
          </div>
        </div>
      </section>
    </template>
    <div v-else class="card wt-empty">{{ $t('tools.worldTime.empty') }}</div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import { citiesByRegion, formatZoneTime, localTimeZone } from '@/utils/tools/worldTime'

const { t, locale } = useI18n()

const localZone = localTimeZone()
const now = ref(Date.now())
const query = ref('')
let timer = null

onMounted(() => {
  timer = setInterval(() => {
    now.value = Date.now()
  }, 1000)
})

onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
  timer = null
})

const localTime = computed(() => formatZoneTime(now.value, localZone, { locale: locale.value, referenceZone: localZone }))

const groups = computed(() => {
  const keyword = query.value.trim().toLowerCase()
  return citiesByRegion()
    .map(({ region, cities }) => {
      const label = t(`tools.worldTime.regions.${region}`)
      const items = cities
        .map((city) => ({
          ...city,
          name: t(`tools.worldTime.cities.${city.id}`),
          time: formatZoneTime(now.value, city.zone, { locale: locale.value, referenceZone: localZone }),
        }))
        .filter(
          (city) =>
            !keyword ||
            city.name.toLowerCase().includes(keyword) ||
            city.zone.toLowerCase().includes(keyword) ||
            label.toLowerCase().includes(keyword),
        )
      return { region, label, cities: items }
    })
    .filter((group) => group.cities.length > 0)
})

const dayText = (diff) => {
  if (diff === 1) return t('tools.worldTime.dayNext')
  if (diff === -1) return t('tools.worldTime.dayPrev')
  return diff > 0 ? t('tools.worldTime.dayAhead', { n: diff }) : t('tools.worldTime.dayBehind', { n: -diff })
}
</script>

<style scoped>
.wt-hint {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.wt-now {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 18px;
}
.wt-now-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.wt-now-head .section-label {
  margin: 0;
}
.wt-now-zone {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.wt-now-main {
  display: flex;
  align-items: baseline;
  gap: 14px;
  flex-wrap: wrap;
}
.wt-now-time {
  font-size: 34px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  letter-spacing: 1px;
  line-height: 1.1;
}
.wt-now-date {
  color: var(--color-text-secondary);
  font-size: 14px;
}
.wt-section + .wt-section {
  margin-top: 20px;
}
.wt-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 12px;
}
.wt-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}
.wt-card.is-local {
  box-shadow: inset 0 0 0 1px var(--color-accent);
}
.wt-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.wt-city {
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wt-offset {
  flex: none;
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--color-bg-2);
  color: var(--color-text-secondary);
  font-size: 11px;
}
.wt-time {
  font-size: 24px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  line-height: 1.15;
}
.wt-card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.wt-day {
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 11px;
}
.wt-day.is-next {
  background: rgba(var(--color-brand-rgb), 0.14);
  color: var(--color-accent);
}
.wt-day.is-prev {
  background: rgba(var(--color-brand-rgb), 0.08);
  color: var(--color-warning);
}
.wt-zone {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  color: var(--color-text-secondary);
  font-size: 11px;
}
.wt-local-tag {
  flex: none;
  color: var(--color-accent);
  font-weight: 600;
}
.wt-empty {
  padding: 28px 16px;
  color: var(--color-text-secondary);
  text-align: center;
}
@media (max-width: 640px) {
  .wt-now-time {
    font-size: 30px;
  }
  .wt-grid {
    grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
  }
}
</style>
