<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('tools.title') }, { label: $t('tools.almanac.title') }]" />

    <PageToolbar>
      <div class="tb-left alm-nav">
        <el-button size="small" :icon="ArrowLeft" :aria-label="$t('tools.almanac.prevDay')" @click="step(-1)" />
        <el-date-picker
          v-model="date"
          size="small"
          type="date"
          value-format="YYYY-MM-DD"
          :clearable="false"
          :editable="false"
          :disabled-date="disabledDate"
          :placeholder="$t('tools.almanac.datePlaceholder')"
          style="width: 150px"
        />
        <el-button size="small" :aria-label="$t('tools.almanac.nextDay')" @click="step(1)">
          <el-icon><ArrowRight /></el-icon>
        </el-button>
        <el-button size="small" :disabled="date === today" @click="date = today">{{ $t('tools.almanac.today') }}</el-button>
      </div>
      <div class="tb-right">
        <span class="alm-hint">{{ $t('tools.almanac.privacy') }}</span>
      </div>
    </PageToolbar>

    <div class="card alm-hero">
      <div class="alm-hero-top">
        <div class="alm-date">
          <div class="alm-solar">{{ solar.date }}</div>
          <div class="alm-weekday">{{ solar.weekday }}</div>
        </div>
        <div class="alm-lunar">
          <div class="alm-lunar-label">{{ $t('tools.almanac.lunar') }}</div>
          <div class="alm-lunar-text">{{ almanac.lunar.fullText }}</div>
          <div class="alm-zodiac">
            <span class="alm-zodiac-label">{{ $t('tools.almanac.zodiac') }}</span>
            <span>{{ almanac.lunar.zodiac }}</span>
          </div>
        </div>
      </div>
      <div class="alm-badges">
        <span class="alm-badge" :class="almanac.dayGod.auspicious ? 'is-good' : 'is-bad'">
          {{ almanac.dayGod.auspicious ? $t('tools.almanac.auspicious') : $t('tools.almanac.inauspicious') }}
        </span>
        <span v-if="almanac.term" class="alm-badge is-term">{{ $t('tools.almanac.term') }} · {{ almanac.term }}</span>
        <span v-for="festival in almanac.festivals" :key="festival" class="alm-badge is-term">
          {{ $t('tools.almanac.festival') }} · {{ festival }}
        </span>
        <span v-if="almanac.nextTerm" class="alm-next">
          {{ $t('tools.almanac.nextTerm', { name: almanac.nextTerm.name, date: almanac.nextTerm.date }) }}
        </span>
      </div>
      <div class="alm-pillars">
        <span class="alm-pillars-label">{{ $t('tools.almanac.ganzhi') }}</span>
        <span class="alm-pillars-value">{{ almanac.pillars.text }}</span>
      </div>
    </div>

    <div class="alm-yiji">
      <div class="card alm-pane alm-yi">
        <span class="alm-seal">{{ $t('tools.almanac.yi') }}</span>
        <div class="alm-chips">
          <span v-for="item in almanac.yi" :key="item" class="alm-chip">{{ item }}</span>
        </div>
      </div>
      <div class="card alm-pane alm-ji">
        <span class="alm-seal">{{ $t('tools.almanac.ji') }}</span>
        <div class="alm-chips">
          <span v-for="item in almanac.ji" :key="item" class="alm-chip">{{ item }}</span>
        </div>
      </div>
    </div>

    <div class="alm-tiles">
      <div class="card alm-tile">
        <div class="alm-tile-label">{{ $t('tools.almanac.jianchu') }}</div>
        <div class="alm-tile-value">{{ almanac.jianchu }}</div>
      </div>
      <div class="card alm-tile">
        <div class="alm-tile-label">{{ $t('tools.almanac.dayGod') }}</div>
        <div class="alm-tile-value">{{ almanac.dayGod.name }}</div>
        <div class="alm-tile-sub" :class="almanac.dayGod.auspicious ? 'is-good' : 'is-bad'">
          {{ almanac.dayGod.auspicious ? $t('tools.almanac.pathGood') : $t('tools.almanac.pathBad') }}
        </div>
      </div>
      <div class="card alm-tile">
        <div class="alm-tile-label">{{ $t('tools.almanac.chongsha') }}</div>
        <div class="alm-tile-value">
          {{ $t('tools.almanac.chongValue', almanac.chong) }} {{ $t('tools.almanac.shaValue', { dir: almanac.sha }) }}
        </div>
      </div>
      <div class="card alm-tile">
        <div class="alm-tile-label">{{ $t('tools.almanac.nayin') }}</div>
        <div class="alm-tile-value">{{ almanac.nayin }}</div>
      </div>
    </div>

    <div class="card alm-pengzu">
      <div class="section-label">{{ $t('tools.almanac.pengzu') }}</div>
      <div v-for="line in almanac.pengzu" :key="line" class="alm-pengzu-line">{{ line }}</div>
    </div>

    <section class="alm-hours-section">
      <div class="section-label">{{ $t('tools.almanac.hours') }}</div>
      <div class="alm-hours">
        <div v-for="hour in almanac.hours" :key="hour.branch" class="card alm-hour" :class="hour.lucky ? 'is-lucky' : 'is-unlucky'">
          <div class="alm-hour-head">
            <span class="alm-hour-label">{{ hour.label }}</span>
            <span class="alm-hour-luck">{{ hour.lucky ? $t('tools.almanac.hourLucky') : $t('tools.almanac.hourUnlucky') }}</span>
          </div>
          <div class="alm-hour-ganzhi">{{ hour.ganZhi }}</div>
          <div class="alm-hour-range">{{ hour.range }}</div>
          <div class="alm-hour-god">{{ hour.god }}</div>
        </div>
      </div>
    </section>

    <p class="alm-note">{{ $t('tools.almanac.note') }}</p>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowLeft, ArrowRight } from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import { buildAlmanac, clampDate, formatSolarDate, shiftDate, todayDate } from '@/utils/tools/almanac'

const { locale } = useI18n()

const today = todayDate()
const date = ref(today)

const solar = computed(() => formatSolarDate(date.value, locale.value))
const almanac = computed(() => buildAlmanac(date.value))

const step = (days) => {
  date.value = clampDate(shiftDate(date.value, days))
}

const disabledDate = (value) => {
  const year = value.getFullYear()
  return year < 1900 || year > 2100
}
</script>

<style scoped>
.alm-nav {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.alm-hint {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.alm-hero {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin-bottom: 16px;
  padding: 20px 22px;
  background:
    radial-gradient(circle at 100% 0, color-mix(in srgb, var(--color-accent) 10%, transparent), transparent 55%), var(--color-card);
}
.alm-hero-top {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
.alm-solar {
  font-size: 30px;
  font-weight: 700;
  letter-spacing: 0.5px;
  line-height: 1.15;
}
.alm-weekday {
  margin-top: 4px;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.alm-lunar {
  text-align: right;
}
.alm-lunar-label {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.alm-lunar-text {
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 1px;
  line-height: 1.2;
}
.alm-zodiac {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-accent);
}
.alm-zodiac-label {
  font-weight: 400;
  color: var(--color-text-secondary);
}
.alm-badges {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.alm-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.6;
}
.alm-badge.is-good,
.alm-tile-sub.is-good {
  background: color-mix(in srgb, var(--color-income) 14%, transparent);
  color: var(--color-income);
}
.alm-badge.is-bad,
.alm-tile-sub.is-bad {
  background: color-mix(in srgb, var(--color-danger) 14%, transparent);
  color: var(--color-danger);
}
.alm-badge.is-term {
  background: color-mix(in srgb, var(--color-accent) 12%, transparent);
  color: var(--color-accent);
}
.alm-next {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.alm-pillars {
  display: flex;
  align-items: center;
  gap: 10px;
  padding-top: 12px;
  border-top: 1px dashed var(--color-border);
  flex-wrap: wrap;
}
.alm-pillars-label {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.alm-pillars-value {
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 1px;
}
.alm-yiji {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 16px;
}
.alm-pane {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 16px 18px;
  min-width: 0;
}
.alm-seal {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 8px;
  font-size: 18px;
  font-weight: 700;
  color: #fff;
}
.alm-yi .alm-seal {
  background: var(--color-income);
}
.alm-ji .alm-seal {
  background: var(--color-danger);
}
.alm-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 8px;
  min-width: 0;
}
.alm-chip {
  padding: 2px 9px;
  border-radius: 6px;
  background: var(--color-bg-2);
  font-size: 13px;
  line-height: 1.6;
}
.alm-tiles {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}
.alm-tile {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  padding: 14px 16px;
}
.alm-tile-label {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.alm-tile-value {
  font-size: 17px;
  font-weight: 600;
  line-height: 1.4;
}
.alm-tile-sub {
  align-self: flex-start;
  padding: 0 6px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 1.6;
  margin-top: 2px;
}
.alm-pengzu {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 20px;
  padding: 16px 18px;
}
.alm-pengzu .section-label {
  margin: 0 0 2px;
}
.alm-pengzu-line {
  font-size: 14px;
  line-height: 1.7;
  letter-spacing: 0.5px;
}
.alm-hours-section {
  margin-bottom: 16px;
}
.alm-hours {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 10px;
}
.alm-hour {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  padding: 10px 12px;
  border-left: 3px solid transparent;
}
.alm-hour.is-lucky {
  border-left-color: var(--color-income);
}
.alm-hour.is-unlucky {
  border-left-color: color-mix(in srgb, var(--color-danger) 65%, transparent);
}
.alm-hour-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}
.alm-hour-label {
  font-size: 14px;
  font-weight: 600;
}
.alm-hour-luck {
  flex: none;
  padding: 0 6px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.6;
}
.alm-hour.is-lucky .alm-hour-luck {
  background: color-mix(in srgb, var(--color-income) 14%, transparent);
  color: var(--color-income);
}
.alm-hour.is-unlucky .alm-hour-luck {
  background: color-mix(in srgb, var(--color-danger) 12%, transparent);
  color: var(--color-danger);
}
.alm-hour-ganzhi {
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.5px;
}
.alm-hour-range,
.alm-hour-god {
  color: var(--color-text-secondary);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}
.alm-note {
  margin: 0;
  color: var(--color-text-tertiary);
  font-size: 12px;
  line-height: 1.6;
}
@media (max-width: 900px) {
  .alm-tiles {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .alm-hours {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .alm-hero {
    padding: 16px;
  }
  .alm-solar {
    font-size: 24px;
  }
  .alm-lunar {
    text-align: left;
  }
  .alm-lunar-text {
    font-size: 19px;
  }
  .alm-yiji {
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }
  .alm-tiles {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
  }
  .alm-hours {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 8px;
  }
  .alm-hour {
    padding: 8px 10px;
  }
}
</style>
