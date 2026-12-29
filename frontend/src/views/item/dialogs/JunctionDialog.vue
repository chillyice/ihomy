<template>
  <el-dialog
    :model-value="true"
    :title="t('planStudio.junction')"
    class="junction-dialog dialog-md"
    append-to-body
    :close-on-click-modal="false"
    @close="emit('choose', null)"
  >
    <div class="junction-body">
      <div role="group" :aria-label="t('planStudio.walls')" class="options">
        <button v-for="name in ['alone', 'linked']" type="button" :key="name" :aria-pressed="chosen === name" @click="chosen = name">
          <strong>{{ t(name === 'alone' ? 'windowTools.onlyRoom' : 'planStudio.joinSections') }}</strong>
          <small>{{ t('planStudio.roomTotal', { n: model[name].changes.length }) }}</small>
        </button>
      </div>
      <div class="diagram">
        <svg :viewBox="viewBox" role="img" :aria-label="t('planStudio.wallDiagram')">
          <polygon class="base" v-for="c in shapes" :key="'was' + c.id" :points="pts(c.before)" />
          <polygon v-for="(c, i) in active.changes" :key="c.id" :class="{ source: i === 0 }" :points="pts(c.after)" />
          <polygon class="original" v-for="c in active.changes" :key="'old' + c.id" :points="pts(c.before)" />
        </svg>
        <span>{{ t('planStudio.dashed') }}</span>
      </div>
      <div class="outcomes" aria-live="polite">
        <div v-for="(c, i) in active.changes" :key="c.id" class="outcome">
          <span
            ><b>{{ i + 1 }}</b> {{ c.name }}</span
          >
          <strong>{{ areaM(c.before, scale) }} → {{ areaM(c.after, scale) }} m²</strong>
        </div>
        <p v-if="!chosen">{{ t('planStudio.chooseWalls') }}</p>
        <p v-if="!active.valid" class="warning" role="alert">{{ t('windowTools.invalidWall') }}</p>
        <p v-if="active.detached.length">{{ t('windowTools.detachedConfirm', { names: join(active.detached) }) }}</p>
        <p v-if="active.overlap.length" class="warning">{{ t('windowTools.overlapConfirm', { names: join(active.overlap) }) }}</p>
        <p v-if="active.blocked.length" class="warning" role="alert">
          {{ t('planStudio.moveFirst', { names: join(active.blocked.map((v) => v.name)) }) }}
        </p>
        <p v-if="active.changes.some((c) => c.before.length !== c.after.length)">{{ t('planStudio.splitSection') }}</p>
      </div>
    </div>
    <template #footer>
      <el-button @click="emit('choose', null)">{{ t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!chosen || !active.valid || !!active.blocked.length" @click="emit('choose', chosen)">
        {{ t('windowTools.measureApply') }}
      </el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { areaM } from '../planEdit'
import { pts } from '../floorPlanCanvasUtil'
const { t } = useI18n()
const props = defineProps({ model: { type: Object, required: true }, scale: { type: Number, required: true } })
const emit = defineEmits(['choose'])
const chosen = ref(props.model.initial)
const join = (names) => names.join(t('windowTools.nameSeparator'))
const active = computed(() => props.model[chosen.value || 'alone'])
const shapes = computed(() => props.model.linked.changes)
const viewBox = computed(() => {
  let x = Infinity,
    y = Infinity,
    x2 = -Infinity,
    y2 = -Infinity
  for (const c of shapes.value)
    for (const p of [...c.before, ...c.after]) {
      x = Math.min(p.x, x)
      y = Math.min(p.y, y)
      x2 = Math.max(p.x, x2)
      y2 = Math.max(p.y, y2)
    }
  const margin = Math.max(x2 - x, y2 - y) * 0.06
  return [x - margin, y - margin, x2 - x + margin * 2, y2 - y + margin * 2].join(' ')
})
</script>
<style scoped>
.junction-body {
  display: grid;
  gap: 12px;
  line-height: 1.55;
}
.options {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.options button {
  cursor: pointer;
  min-height: 54px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  display: grid;
  place-items: center;
  padding: 6px;
  color: var(--color-text);
  background: var(--color-card-2);
  font: inherit;
}
.options button[aria-pressed='true'] {
  color: white;
  background: #205b4c;
  border-color: #205b4c;
}
.diagram {
  position: relative;
  border-radius: 14px;
  background: var(--color-card-2);
  padding: 4px 8px 8px;
}
.diagram svg {
  display: block;
  width: 100%;
  height: clamp(94px, 21dvh, 186px);
}
.diagram span {
  display: block;
  text-align: center;
  color: var(--color-text-secondary);
  font-size: 0.8rem;
}
.diagram polygon {
  vector-effect: non-scaling-stroke;
  stroke-width: 2;
  fill: #d7ad6047;
  stroke: #bf8b3e;
}
.diagram .base {
  fill: var(--color-card);
  stroke: var(--color-border);
}
.diagram .source {
  fill: #38967a46;
  stroke: #38967a;
}
.diagram .original {
  fill: none;
  stroke: var(--color-text-secondary);
  stroke-width: 1.2;
  stroke-dasharray: 4 4;
}
.outcomes {
  display: grid;
  gap: 6px;
  font-size: 0.88rem;
}
.outcome {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.outcome span,
.outcomes p {
  overflow-wrap: anywhere;
}
.outcome b {
  display: inline-grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: 7px;
  background: #825a25;
  color: #fff;
}
.outcome:first-child b {
  background: #205b4c;
}
.outcome strong {
  font-variant-numeric: tabular-nums;
}
.outcomes p {
  margin: 0;
  color: var(--color-text-secondary);
}
.outcomes .warning {
  color: var(--el-color-danger);
}
@media (max-height: 500px) and (orientation: landscape) {
  .junction-body {
    grid-template-columns: 1fr 1fr;
  }
  .options {
    grid-column: 1/-1;
  }
}
</style>
