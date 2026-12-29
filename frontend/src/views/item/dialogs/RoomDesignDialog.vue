<template>
  <el-dialog
    :model-value="true"
    append-to-body
    class="dialog-lg"
    :title="room.name + ' · ' + t('planStudio.materials')"
    :show-close="!saving"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    @close="emit('close')"
  >
    <div class="finishes" :inert="saving">
      <section>
        <svg :viewBox="bounds" class="preview-room" :aria-label="t('planStudio.wallPreview')">
          <polygon :points="points.map((p) => [p.x, p.y].join(',')).join(' ')" :fill="floorColors[draft.floor]" fill-opacity=".72" />
          <g
            v-for="(w, i) in walls"
            :key="i"
            v-a11y-click
            :aria-label="t('planStudio.edge', { n: i + 1 })"
            :aria-pressed="edge === i"
            @click="chooseWall(i)"
          >
            <path :d="w.path" :stroke="edge === i ? '#136955' : '#45534d'" :stroke-width="unit * (edge === i ? 6 : 3)" />
            <path :d="w.path" stroke="transparent" :stroke-width="unit * 25" />
            <circle :cx="w.mx" :cy="w.my" :r="unit * 10" :fill="edge === i ? '#136955' : '#fff'" />
            <text
              :x="w.mx"
              :y="w.my + unit * 4"
              :font-size="unit * 12"
              font-weight="600"
              text-anchor="middle"
              :fill="edge === i ? 'white' : '#324139'"
            >
              {{ i + 1 }}
            </text>
          </g>
          <WallSymbols :marks="marks" :scale="scale" :active="index" />
          <circle
            v-if="points[edge]"
            :cx="points[edge].x"
            :cy="points[edge].y"
            :r="unit * 5"
            fill="#efb04d"
            stroke="#563b18"
            :stroke-width="unit"
          />
        </svg>
        <span class="sub">{{ t('planStudio.wallPreview') }}</span>
        <h4>{{ t('planStudio.finish') }}</h4>
        <div class="swatches">
          <button v-for="name in finishes" :key="name" :aria-pressed="draft.floor === name" @click="draft.floor = name">
            <i :style="{ backgroundColor: floorColors[name] }" />{{ t('planStudio.' + name) }}
          </button>
        </div>
        <label class="height"
          >{{ t('planStudio.height') }} (m)
          <el-input-number
            v-model="draft.height"
            :controls="false"
            :min="1"
            :max="12"
            :precision="2"
            placeholder="2.70"
            inputmode="decimal"
          />
        </label>
        <span class="sub">{{ t('planStudio.actual') }}</span>
      </section>
      <section class="opening-list">
        <p v-if="wasReview" role="alert">{{ t('planStudio.review') }}</p>
        <label class="wall-select"
          >{{ t('planStudio.wall') }}
          <select v-model="edge" @change="assignWall(edge)">
            <option v-for="(w, i) in walls" :key="i" :value="i">
              {{ t('planStudio.edge', { n: i + 1 }) }} · {{ w.length.toFixed(2) }} m
            </option>
          </select>
        </label>
        <div class="open-buttons" :aria-label="t('planStudio.opening')">
          <button v-for="type in ['door', 'window', 'open']" :key="type" :disabled="draft.openings.length >= 64" @click="add(type)">
            ＋ {{ t('planStudio.' + type) }}
          </button>
        </div>
        <div class="tabs">
          <button
            v-for="(o, i) of draft.openings"
            :key="i"
            :class="{ bad: bad.includes(i) }"
            :aria-pressed="i === index"
            @click="select(i)"
          >
            {{ bad.includes(i) ? '! ' : '' }}{{ o.edge + 1 }} · {{ t('planStudio.' + o.type) }} {{ i + 1 }}
          </button>
        </div>
        <div v-if="current" class="opening-fields">
          <label v-for="k in fields" :key="k"
            >{{ t('planStudio.' + (k === 'height' ? 'openingHeight' : k)) }} (m)
            <el-input-number
              v-model="current[k]"
              :aria-label="t('planStudio.' + (k === 'height' ? 'openingHeight' : k))"
              :controls="false"
              inputmode="decimal"
              :step="0.01"
              :min="k === 'width' || k === 'height' ? 0.1 : 0"
              :max="{ offset: 1000, width: 50, height: 12, sill: 10 }[k]"
              :precision="3"
            />
          </label>
          <button v-if="current.type === 'door'" @click="current.swing *= -1">
            {{ t('planStudio.invert') }} · {{ t('planStudio.swing') }}
          </button>
          <button @click="remove">{{ t('planStudio.remove') }}</button>
        </div>
        <span v-else class="sub">{{ t('planStudio.noOpening') }}</span>
        <p v-if="bad.length" role="alert">{{ t('planStudio.openingError') }}</p>
      </section>
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">{{ t('common.cancel') }}</el-button>
      <el-button :disabled="!valid" :loading="saving" type="primary" @click="save">{{ t('planStudio.save') }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { outlineOf } from '../planEdit'
import { finishes, roomDesign, wallOpenings, floorColors } from '../roomDesign'
import WallSymbols from '../WallSymbols.vue'
const props = defineProps({ room: Object, scale: Number, edge: Number, saving: Boolean })
const emit = defineEmits(['save', 'close'])
const { t } = useI18n()
const points = outlineOf(props.room)
const xs = points.map((p) => p.x),
  ys = points.map((p) => p.y)
const width = Math.max(...xs) - Math.min(...xs),
  height = Math.max(...ys) - Math.min(...ys)
const unit = Math.max(width / 240, height / 160, 0.0001)
const bounds = [Math.min(...xs) - 18 * unit, Math.min(...ys) - 18 * unit, width + 36 * unit, height + 36 * unit].join(' ')
const walls = points.map((a, i) => {
  const b = points[(i + 1) % points.length]
  return {
    path: 'M' + a.x + ' ' + a.y + ' L' + b.x + ' ' + b.y,
    length: Math.hypot(b.x - a.x, b.y - a.y) / props.scale,
    mx: (a.x + b.x) / 2,
    my: (a.y + b.y) / 2,
  }
})
const draft = ref(roomDesign(props.room))
const wasReview = draft.value.review
draft.value.review = false
const initial = JSON.stringify(draft.value)
const edge = ref(props.edge ?? 0),
  index = ref(draft.value.openings.findIndex((o) => o.edge === edge.value))
const current = computed(() => draft.value.openings[index.value])
const fields = computed(() => (current.value?.type === 'window' ? ['offset', 'width', 'sill', 'height'] : ['offset', 'width', 'height']))
const marks = computed(() => wallOpenings(draft.value, points, props.scale))
const bad = computed(() => draft.value.openings.map((_, i) => i).filter((i) => !marks.value.some((m) => m.index === i)))
const valid = computed(() => !bad.value.length && (wasReview || JSON.stringify(draft.value) !== initial))
function chooseWall(i) {
  edge.value = i
  index.value = draft.value.openings.findIndex((o) => o.edge === i)
}
function assignWall(i) {
  if (current.value) current.value.edge = i
  else chooseWall(i)
}
function select(i) {
  index.value = i
  const next = current.value?.edge
  if (walls[next]) edge.value = next
}
function add(type) {
  const win = type === 'window'
  const total = walls[edge.value].length
  const width = Math.max(0.1, Math.min(Math.floor(total * 100) / 100, win ? 1.5 : 0.9))
  const offset = Math.max(0, Number(((total - width) / 2).toFixed(3)))
  draft.value.openings.push({ edge: edge.value, type, width, offset, sill: win ? 0.9 : 0, height: win ? 1.45 : 2.1, swing: 1 })
  select(draft.value.openings.length - 1)
}
function remove() {
  draft.value.openings.splice(index.value, 1)
  select(Math.min(index.value, draft.value.openings.length - 1))
}
function save() {
  if (valid.value && !props.saving) emit('save', { ...draft.value, height: draft.value.height ?? null })
}
</script>
<style scoped>
.finishes {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
  max-height: 62dvh;
  overflow: auto;
  overscroll-behavior: contain;
}
.preview-room {
  background: #f6f5ee;
  width: 100%;
  height: clamp(128px, 25dvh, 246px);
  border-radius: 16px;
  cursor: pointer;
}
.finishes :is(button, select) {
  border: 1px solid var(--color-border);
  border-radius: 9px;
  font: inherit;
  color: var(--color-text);
  background: var(--color-card);
  min-height: 44px;
  padding: 4px 8px;
  cursor: pointer;
}
.finishes button[aria-pressed='true'] {
  border-color: #297860;
  background: #e2f1e9;
  color: #195544;
  box-shadow: inset 0 0 0 1px #297860;
}
.finishes h4 {
  margin: 12px 0 6px;
}
.sub {
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}
.swatches,
.open-buttons,
.tabs {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
}
.swatches button {
  flex: 1;
  padding: 4px;
  min-width: 50px;
  font-size: 0.81rem;
}
.swatches i {
  display: block;
  width: 100%;
  height: 22px;
  border-radius: 4px;
  margin-bottom: 3px;
}
.height,
.wall-select {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 10px 0 6px;
}
.height :deep(.el-input-number) {
  width: 50%;
}
.tabs {
  margin: 14px 0 8px;
  overflow: auto;
  max-height: 104px;
}
.opening-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.opening-fields :deep(.el-input-number) {
  display: flex;
  width: 100%;
  margin-top: 5px;
}
.finishes button.bad,
.finishes [role='alert'] {
  color: var(--el-color-danger);
  border-color: currentColor;
}
@media (max-width: 680px) {
  .finishes {
    grid-template-columns: minmax(0, 1fr);
    gap: 10px;
  }
  .preview-room {
    height: 142px;
  }
  .wall-select select {
    max-width: 70%;
  }
}
</style>
