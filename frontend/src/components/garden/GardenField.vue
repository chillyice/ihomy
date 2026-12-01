<template>
  <div class="field-plan">
    <img class="yard-wall" :src="yardWall" width="1080" height="360" alt="" />
    <div class="beds" role="group" :aria-label="t('garden.book.yard')">
      <button
        v-for="plot in plots"
        :key="plot.id"
        type="button"
        class="bed"
        :class="{ dry: plot.thirsty, ripe: plot.harvestable }"
        :data-plot="plot.id"
        :disabled="busy"
        @click="emit('visit', plot.id)"
      >
        <span class="bed-number">{{ t('garden.book.bedNo', { n: plot.slotNo + 1 }) }}</span>
        <span class="bed-sketch" aria-hidden="true">
          <i class="specimen soil"></i>
          <i v-if="plot.cropCode && plot.stage > 0" class="specimen plant" :style="plantStyle(plot)"></i>
        </span>
        <strong class="name">{{ plot.cropName || (plot.cropCode ? plot.cropCode : t('garden.book.emptyBed')) }}</strong>
        <span class="condition">{{ status(plot) }}</span>
      </button>
    </div>
  </div>
</template>

<script setup>
import { useI18n } from 'vue-i18n'
import yardWall from '@/assets/garden/yard-wall.webp'
import specimens from '@/assets/garden/yard-specimens.webp'

defineProps({ plots: { type: Array, required: true }, busy: Boolean })
const emit = defineEmits(['visit'])
const { t } = useI18n()
const specimenSheet = `url("${specimens}")`
// The atlas contains one soil study and seven plant silhouettes. A sown bed shows bare earth.
const shapes = { ROSETTE: 4, FLOAT: 4, TRAP: 4, MAT: 4, BUSH: 5, TREE: 6, CLIMB: 7, HANGING: 7, CRAWL: 7, ERECT: 7 }
const stageSize = [0, 0.29, 0.58, 0.76, 0.89, 1]
function plantStyle(plot) {
  const stage = Math.min(5, plot.stage)
  let tile = shapes[plot.form] ?? 5
  if (plot.cropCode === 'CATGRASS') tile = stage <= 3 ? 2 : 3
  else if (stage === 1) tile = 1
  return {
    '--sheet-x': `${((tile % 4) * 100) / 3}%`,
    '--sheet-y': tile < 4 ? '0%' : '100%',
    '--plant-scale': stageSize[stage],
  }
}
function status(plot) {
  if (plot.harvestable) return t('garden.book.ripe')
  if (plot.thirsty) return t('garden.book.dry')
  return plot.cropCode ? t('garden.book.stageNames.' + (plot.stage ?? 0)) : t('garden.book.soil')
}
</script>

<style scoped>
.field-plan {
  --field-muted: #645541;
  --field-line: #b6a783;
  --field-focus: #435b42;
  --field-sage: #687a52;
  --field-clay: #9c603e;
  --field-rose: #96574f;
}
.yard-wall {
  display: block;
  width: 100%;
  height: auto;
  max-height: 136px;
  object-fit: cover;
  object-position: center 62%;
  mix-blend-mode: multiply;
}
.beds {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  margin: 0 2px 6px;
  border-block: 1px solid var(--field-line);
}
.bed {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  justify-items: start;
  align-content: end;
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
  padding: 8px clamp(8px, 2vw, 15px) 11px;
  text-align: start;
  font: inherit;
  color: inherit;
  border: none;
  background: transparent;
  cursor: pointer;
  touch-action: manipulation;
}
.bed:nth-child(even) {
  border-inline-start: 1px dashed var(--field-line);
}
.bed:nth-child(n + 3) {
  border-block-start: 1px dashed var(--field-line);
}
.bed::after {
  content: '';
  position: absolute;
  right: 12px;
  top: 15px;
  width: 5px;
  height: 5px;
  transform: rotate(-45deg);
  border-inline-end: 1.5px solid var(--field-muted);
  border-block-end: 1.5px solid var(--field-muted);
}
.bed:not(:disabled):hover,
.bed:focus-visible {
  background: #adba8421;
}
.bed:focus-visible {
  outline: 2px solid var(--field-focus);
  outline-offset: -3px;
}
.bed:disabled {
  opacity: 0.72;
  cursor: wait;
}
.bed-number {
  padding-inline-end: 12px;
  color: var(--field-muted);
  font-size: 0.75rem;
  line-height: 1.45;
  font-variant-numeric: tabular-nums;
}
.bed-sketch {
  position: relative;
  width: min(91px, 100%);
  height: 76px;
  justify-self: center;
  isolation: isolate;
}
.specimen {
  position: absolute;
  bottom: 0;
  left: 50%;
  translate: -50% 0;
  aspect-ratio: 1;
  background-image: v-bind(specimenSheet);
  background-repeat: no-repeat;
  background-size: 400% 200%;
}
.soil {
  width: 100%;
  height: 53px;
  background-position: 0 0;
}
.plant {
  --sheet-x: 0%;
  --sheet-y: 0%;
  --plant-scale: 1;
  bottom: 9px;
  width: min(65px, 78%);
  background-position: var(--sheet-x) var(--sheet-y);
  transform-origin: 50% 98%;
  transform: scale(var(--plant-scale));
}
.bed:nth-child(even) .soil {
  scale: -1 1;
}
.dry .plant {
  scale: 1.05 0.78;
  filter: saturate(0.7);
}
.name {
  margin-block-start: 4px;
  font-size: 0.94rem;
  line-height: 1.4;
  overflow-wrap: anywhere;
}
.condition {
  display: flex;
  align-items: baseline;
  gap: 5px;
  margin-block-start: 2px;
  color: var(--field-muted);
  font-size: 0.78rem;
  line-height: 1.4;
}
.condition::before {
  content: '';
  align-self: center;
  flex: 0 0 6px;
  height: 6px;
  border-radius: 100% 0;
  background: var(--field-sage);
}
.dry .condition::before {
  height: 8px;
  border-radius: 70% 20% 65% 55%;
  background: var(--field-clay);
}
.ripe .condition::before {
  width: 6px;
  border-radius: 50%;
  background: var(--field-rose);
}
</style>
