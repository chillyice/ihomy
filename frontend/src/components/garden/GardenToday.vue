<template>
  <div class="today">
    <header class="almanac">
      <div>
        <p v-if="season || calendar.termName" class="season">{{ [season, calendar.termName].filter(Boolean).join(' · ') }}</p>
        <h3>{{ t('garden.journal.today') }}</h3>
        <p class="summary">{{ t('garden.journal.growing', { n: journal.growingCount }) }}</p>
      </div>
      <img v-if="leaf" :src="leaf" alt="" class="pressed-leaf" />
    </header>
    <p v-if="calendar.weather?.text || calendar.nextTermName" class="forecast">
      <span v-if="calendar.weather?.text">{{ calendar.weather.text }}</span>
      <span v-if="calendar.nextTermName"
        >{{ t('garden.journal.nextTerm', { name: calendar.nextTermName }) }}
        <time v-if="calendar.nextTermDate" :datetime="calendar.nextTermDate">{{ calendar.nextTermDate }}</time>
      </span>
    </p>
    <section v-for="group in journal.groups" :key="group.key" class="rounds">
      <h4>
        <span class="ink-dot" :class="group.key"></span>{{ t('garden.journal.' + group.key) }} <small>{{ group.plots.length }}</small>
      </h4>
      <button
        v-for="p in group.plots"
        :key="p.id"
        type="button"
        class="round-row"
        :data-plot="p.id"
        :disabled="busy"
        @click="emit('visit', p.id)"
      >
        <span
          ><strong>{{ p.cropName || t('garden.journal.plant') }}</strong>
          <small
            >{{ t(p.venue === 'BACKYARD' ? 'garden.book.yard' : 'garden.book.own') }} ·
            {{ t(p.venue === 'BACKYARD' ? 'garden.book.bedNo' : 'garden.book.potNo', { n: p.slotNo + 1 }) }}</small
          >
        </span>
        <el-icon aria-hidden="true"><ArrowRight /></el-icon>
      </button>
    </section>
    <div v-if="!journal.groups.length" class="quiet">
      <p>{{ t(journal.growingCount ? 'garden.journal.rest' : 'garden.journal.empty') }}</p>
      <button
        v-if="journal.firstPot"
        type="button"
        :disabled="busy"
        :data-plot="journal.firstPot.id"
        @click="emit('visit', journal.firstPot.id)"
      >
        {{ t('gardenEntry.visitPot') }} <span aria-hidden="true">→</span>
      </button>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowRight } from '@element-plus/icons-vue'
import spring from '@/assets/windowdesk/leaf-spring.webp'
import summer from '@/assets/windowdesk/leaf-summer.webp'
import autumn from '@/assets/windowdesk/leaf-autumn.webp'
import winter from '@/assets/windowdesk/leaf-winter.webp'
import { summarizeGarden } from './gardenJournal'

const props = defineProps({ world: { type: Object, required: true }, busy: Boolean })
const emit = defineEmits(['visit'])
const { t } = useI18n()
const leaves = { SPRING: spring, SUMMER: summer, AUTUMN: autumn, WINTER: winter }
const calendar = computed(() => props.world.world || {})
const leaf = computed(() => leaves[calendar.value.season])
const season = computed(() => (leaf.value ? t('garden.journal.seasons.' + calendar.value.season) : calendar.value.seasonName))
const journal = computed(() => summarizeGarden(props.world.plots))
</script>

<style scoped>
.almanac {
  position: relative;
  isolation: isolate;
  overflow: hidden;
  padding: 18px 19px;
  border-block: 1px solid #b9bca1;
  background: linear-gradient(110deg, #e3e7d4, #eff0df);
}
.almanac > div {
  position: relative;
  z-index: 1;
  width: 77%;
}
.season {
  color: #536444;
  letter-spacing: 0.12em;
  font-weight: 650;
}
.almanac h3 {
  font-size: clamp(24px, 3.2vw, 35px);
  letter-spacing: -0.025em;
  line-height: 1.18;
  margin: 3px 0 9px;
  color: #344735;
}
.season,
.summary,
.forecast,
.round-row small {
  font-size: 13px;
  margin: 0;
  line-height: 1.5;
}
.summary {
  color: #465840;
}
.pressed-leaf {
  position: absolute;
  inset: 5% -3% 3% auto;
  width: 30%;
  height: 92%;
  object-fit: contain;
  transform: rotate(12deg);
}
.forecast {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 16px;
  padding: 9px 0;
  color: #626853;
}
.forecast time {
  font-variant-numeric: tabular-nums;
}
.rounds {
  margin-top: 20px;
}
.rounds h4 {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 15px;
  color: #493e30;
}
.rounds h4 small {
  font-variant-numeric: tabular-nums;
  font-weight: normal;
  color: #74684e;
}
.ink-dot {
  width: 9px;
  height: 9px;
  border-radius: 80% 10% 70% 20%;
  background: #82703f;
}
.ink-dot.water {
  background: #4a7783;
  border-radius: 80% 10% 70% 65%;
}
.round-row {
  display: flex;
  width: 100%;
  align-items: center;
  text-align: start;
  justify-content: space-between;
  min-height: 57px;
  gap: 16px;
  padding: 8px 8px 8px 17px;
  color: #403c30;
  background: transparent;
  border: 0;
  border-bottom: 1px dashed #c9c1a8;
  font: inherit;
  cursor: pointer;
}
.round-row:hover,
.round-row:focus-visible {
  background: #e9ead8;
}
.round-row strong,
.round-row small {
  display: block;
  overflow-wrap: anywhere;
}
.round-row small {
  margin-top: 2px;
  color: #6a6554;
}
.quiet {
  padding: 16px 3px;
  color: #5c5b49;
  line-height: 1.6;
}
.quiet button {
  min-height: 44px;
  padding: 6px 15px;
  background: #4e6751;
  color: #fffcef;
  border: 0;
  border-radius: 5px;
  font: inherit;
  cursor: pointer;
}
button:focus-visible {
  outline: 2px solid #385f4d;
  outline-offset: -2px;
}
</style>
