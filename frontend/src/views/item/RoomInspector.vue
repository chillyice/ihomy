<template>
  <PlanInspector :name="room.name" :title="heading" @close="$emit('pick', null)">
    <div class="prop-group">
      <el-select
        v-if="choices.length > 1"
        :model-value="room.id"
        :aria-label="$t('windowTools.changeObject')"
        @change="(id) => $emit('pick', { ...selected, id })"
      >
        <el-option v-for="r in choices" :key="r.id" :label="r.name" :value="r.id" />
      </el-select>
      <template v-if="edge">
        <form @submit.prevent="apply" class="prop-group" @focusin="showInsert = false" @pointerdown="showInsert = false">
          <div>
            <label class="field-name" for="edit-wall">{{ $t('windowTools.newLength') }} (m)</label>
            <el-input id="edit-wall" v-model="length" inputmode="decimal" enterkeyhint="done" maxlength="12" clearable
              ><template #suffix>m</template></el-input
            >
          </div>
          <div class="prop-row">
            <span>{{ $t('windowTools.fixed') }}</span>
            <el-radio-group v-model="fixed" size="small"
              ><el-radio-button value="start">{{ $t('windowTools.startPoint') }}</el-radio-button
              ><el-radio-button value="end">{{ $t('windowTools.endPoint') }}</el-radio-button></el-radio-group
            >
          </div>
          <div class="prop-row">
            <span>{{ $t('windowTools.onlyRoom') }}</span
            ><el-switch v-model="isolated" :aria-label="$t('windowTools.onlyRoom')" />
          </div>
          <p v-if="!validLength || !result?.valid" class="prop-alert" role="alert">
            {{ $t(validLength ? 'windowTools.invalidWall' : 'windowTools.precisionError') }}
          </p>
          <el-button type="primary" native-type="submit" :disabled="!result?.valid || !result.changed">{{
            $t('windowTools.measureApply')
          }}</el-button>
          <div v-if="result?.valid && result.changed" class="prop-summary" aria-live="polite">
            <strong>{{ $t('windowTools.affected') }}</strong>
            <div v-for="c in result.changes" :key="c.id" class="prop-row">
              <span>{{ c.name }}</span
              ><b>{{ areaM(c.before, scale) }} → {{ areaM(c.after, scale) }} m²</b>
            </div>
          </div>
          <p v-if="result?.changed && result.detached.length" class="prop-note">
            {{ $t('windowTools.detachedConfirm', { names: result.detached.join($t('windowTools.nameSeparator')) }) }}
          </p>
          <p v-if="result?.changed && result.overlap.length" class="prop-alert">
            {{ $t('windowTools.overlapConfirm', { names: result.overlap.join($t('windowTools.nameSeparator')) }) }}
          </p>
          <p v-else class="prop-note">{{ $t('windowTools.alongEdge') }}</p>
        </form>
        <hr class="prop-divider" />
        <div @focusin="showInsert = true" @pointerdown="showInsert = true">
          <label class="field-name" for="edit-insert">{{ $t('windowTools.insertFrom') }} (m)</label>
          <div class="prop-row bend-fields">
            <el-input id="edit-insert" inputmode="decimal" v-model="insert" maxlength="10" />
            <el-button :disabled="!insertPoint" @click="bend(false)">{{ $t('windowTools.addBend') }}</el-button>
          </div>
          <p v-if="showInsert" :class="insertPoint ? 'prop-note' : 'prop-alert'" aria-live="polite">
            {{
              insertPoint
                ? $t('windowTools.splitLengths', { a: formatMetres(parse(insert)), b: formatMetres(original - parse(insert)) })
                : $t('windowTools.withinEdge', { m: formatMetres(original) })
            }}
          </p>
        </div>
      </template>
      <template v-else-if="corner">
        <div class="prop-row">
          <span>{{ $t('windowTools.onlyRoom') }}</span
          ><el-switch v-model="isolated" :aria-label="$t('windowTools.onlyRoom')" />
        </div>
        <p class="prop-note">{{ $t('windowTools.pointHelp') }}</p>
        <el-button v-if="!removing" type="danger" plain :disabled="poly.length <= 3" @click="removing = true">{{
          $t('windowTools.removeBend')
        }}</el-button>
        <template v-else>
          <div v-if="removal?.valid" class="prop-summary" aria-live="polite">
            <strong>{{ $t('windowTools.previewRemoval') }}</strong>
            <b>{{ areaM(poly, scale) }} → {{ areaM(removal.changes[0].after, scale) }} m²</b>
          </div>
          <p v-else class="prop-alert" role="alert">{{ $t('windowTools.invalidWall') }}</p>
          <div class="prop-buttons">
            <el-button @click="removing = false">{{ $t('common.cancel') }}</el-button>
            <el-button type="danger" :disabled="!removal?.valid" @click="bend(true)">{{ $t('windowTools.applyRemoval') }}</el-button>
          </div>
        </template>
      </template>
      <template v-else>
        <div class="prop-summary">
          <div class="prop-row">
            <span>{{ $t('windowTools.area') }}</span
            ><b class="room-area" :class="{ 'has-preview': projectedArea != null }" aria-live="polite">
              <span>{{ areaM(poly, scale) }}</span>
              <template v-if="projectedArea != null"> → {{ projectedArea }}</template>
              m²
            </b>
          </div>
          <details v-if="contents.length">
            <summary>{{ $t('windowTools.roomContents') }} · {{ contents.length }}</summary>
            <button
              type="button"
              class="inside-row"
              v-for="f in contents"
              :key="f.id"
              :disabled="!placed(f)"
              @click="emit('pick', { kind: 'furn', id: f.id })"
            >
              <span>{{ f.name }}</span
              ><small v-if="placed(f)">{{ (f.w / scale).toFixed(2) }} × {{ (f.h / scale).toFixed(2) }} m</small>
            </button>
          </details>
          <p v-if="outside" class="prop-alert">{{ $t('windowTools.roomIssue', { n: outside }) }}</p>
        </div>
        <RoomDimensions
          v-if="frame"
          :key="room.id"
          :frame="frame"
          :rooms="rooms"
          :room="room"
          :scale="scale"
          :furnitures="furnitures"
          v-model:isolated="isolated"
          @preview="showDimensions"
          @transform="emit('transform', $event)"
          @pick="emit('pick', $event)"
        />
        <div class="edges">
          <button v-for="(p, i) in poly" :key="i" @click="$emit('pick', { kind: 'edge', id: room.id, index: i })">
            <span>{{ $t('windowTools.edgeNumber', { n: i + 1 }) }}</span
            ><b>{{ (distance(p, poly[(i + 1) % poly.length]) / scale).toFixed(3) }} m</b>
          </button>
        </div>
        <p class="prop-note">{{ $t('windowTools.stayRoom') }}</p>
      </template>
      <NudgePad :disabled="removing" @move="(dx, dy) => $emit('nudge', dx, dy)" />
      <el-button v-if="canDesign && !corner" @click="$emit('design')"
        >{{ $t('planStudio.materials') }}<span v-if="review"> · {{ $t('planStudio.pendingReview') }}</span></el-button
      >
      <button v-if="edge || corner" type="button" class="return-room" @click="$emit('pick', { kind: 'room', id: room.id })">
        {{ $t('windowTools.inspectRoom') }}
      </button>
      <template v-else>
        <div class="prop-buttons">
          <el-button @click="$emit('rename')">{{ $t('common.edit') }}</el-button>
          <el-button @click="$emit('copy')">{{ $t('item.duplicate') }}</el-button>
        </div>
        <el-button @click="$emit('again')">{{ $t('windowTools.roomAgain') }}</el-button>
        <el-button @click="$emit('record')">{{ $t('windowTools.recordHere') }}</el-button>
        <el-button type="danger" text @click="$emit('clear')">{{ $t('windowTools.clearRoom') }}</el-button>
      </template>
    </div>
  </PlanInspector>
</template>
<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import PlanInspector from './PlanInspector.vue'
import NudgePad from './NudgePad.vue'
import { editPreview, resizeOutline, adjustVertex, areaM, outlineOf, placed, fitsRoom } from './planEdit'
import { distance } from './roomDraft'
import RoomDimensions from './RoomDimensions.vue'
import { rectangleFrame } from './planEdit'
import { roomDesign } from './roomDesign'
const review = computed(() => roomDesign(props.room).review)
const props = defineProps({ canDesign: Boolean, rooms: Array, room: Object, selected: Object, furnitures: Array, scale: Number })
const emit = defineEmits(['pick', 'preview', 'transform', 'nudge', 'design', 'rename', 'copy', 'clear', 'record', 'again'])
const isolated = defineModel('isolated', { type: Boolean, default: false })
const { t } = useI18n()
const length = ref(''),
  insert = ref(''),
  fixed = ref('start')
const showInsert = ref(false),
  removing = ref(false)
const frame = computed(() => rectangleFrame(props.room, props.rooms, props.scale))
const poly = computed(() => outlineOf(props.room))
const projectedArea = ref(null)
function showDimensions(changes) {
  const shape = changes.find((change) => change.id === props.room.id)?.after
  projectedArea.value = shape ? areaM(shape, props.scale) : null
  emit('preview', changes)
}
const index = computed(() => props.selected.index ?? 0)
const edge = computed(() => props.selected.kind === 'edge' && !!poly.value[index.value])
const corner = computed(() => props.selected.kind === 'vertex')
const heading = computed(() =>
  t(edge.value ? 'windowTools.edgeNumber' : corner.value ? 'windowTools.pointNumber' : 'windowTools.inspectRoom', { n: index.value + 1 }),
)
const choices = computed(() => props.rooms.filter((r) => props.selected.options?.includes(r.id)))
const contents = computed(() => props.furnitures.filter((f) => f.roomId === props.room.id))
const outside = computed(() => contents.value.filter((f) => placed(f) && !fitsRoom(f, poly.value)).length)
const original = computed(() =>
  edge.value ? distance(poly.value[index.value], poly.value[(index.value + 1) % poly.value.length]) / props.scale : 0,
)
watch(
  [() => props.selected, () => props.room.geometry, original],
  () => {
    length.value = original.value.toFixed(3)
    insert.value = (original.value * (props.selected.at ?? 0.5)).toFixed(3)
    fixed.value = 'start'
    showInsert.value = edge.value && props.selected.at != null
    removing.value = false
  },
  { immediate: true },
)
const parse = (value) =>
  Number(
    String(value)
      .trim()
      .replace(/[,，。]/, '.'),
  )
const fraction = computed(() => parse(insert.value) / original.value)
const formatMetres = (m) => Number(m.toFixed(3))
const precise = (v) => /^\d+([.,，。]\d{1,3})?$/.test(v.trim()) && parse(v) > 0 && parse(v) <= 1000
const validLength = computed(() => precise(length.value))
const insertPoint = computed(() => {
  if (!edge.value || !precise(insert.value)) return null
  const after = adjustVertex(poly.value, index.value, false, fraction.value)
  return after.length && Math.min(parse(insert.value), original.value - parse(insert.value)) * props.scale >= 0.01
    ? after[index.value + 1]
    : null
})
const removal = computed(() =>
  corner.value && poly.value.length > 3 && removing.value
    ? editPreview(props.rooms, props.room, adjustVertex(poly.value, index.value, true))
    : null,
)
const result = computed(() => {
  if (!edge.value || !validLength.value) return null
  const after =
    parse(length.value) === formatMetres(original.value)
      ? poly.value
      : resizeOutline(poly.value, index.value, parse(length.value), props.scale, fixed.value)
  return editPreview(props.rooms, props.room, after, isolated.value)
})
watch(
  [result, showInsert, insertPoint, removal],
  ([v, inserting, at, removed]) => {
    if (inserting) return emit('preview', at ? [{ id: props.room.id, insertion: at }] : [])
    if (removed) return emit('preview', removed.valid ? removed.changes.map((c) => ({ ...c, removed: poly.value[index.value] })) : [])
    emit('preview', v?.valid && v.changed ? v.changes.map((c) => (c.id === props.room.id ? { ...c, fixed: fixed.value } : c)) : [])
  },
  { immediate: true },
)
onBeforeUnmount(() => emit('preview', []))
function apply() {
  const v = result.value
  if (v?.valid && v.changed) emit('transform', { id: props.room.id, after: v.changes[0].after, detach: isolated.value })
}
function bend(remove) {
  if (remove ? !removal.value?.valid : !insertPoint.value) return
  const after = adjustVertex(poly.value, index.value, remove, fraction.value)
  emit('transform', {
    id: props.room.id,
    after,
    select: remove ? { kind: 'room', id: props.room.id } : { kind: 'vertex', id: props.room.id, index: index.value + 1 },
  })
}
</script>
<style scoped>
@media (max-width: 899px) and (max-height: 650px) {
  form.prop-group > div:first-child {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  form.prop-group .field-name {
    flex: 0 0 42%;
    margin: 0;
  }
}
.compact form.prop-group > div:first-child {
  display: flex;
  align-items: center;
  gap: 12px;
}
.compact form.prop-group .field-name {
  flex: 0 0 42%;
  margin: 0;
}
.bend-fields .el-input {
  flex: 1;
  min-width: 0;
}
.bend-fields .el-button {
  flex: none;
  padding-inline: 10px;
  max-width: 57%;
  margin: 0;
  white-space: nowrap;
}
.edges {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 7px;
}
.edges button,
.return-room {
  border: 1px solid var(--color-border);
  background: var(--color-card-2);
  cursor: pointer;
  font: inherit;
  color: var(--color-text);
  text-align: left;
  padding: 7px 10px;
  border-radius: 9px;
}
.edges span,
.edges b {
  display: block;
  font-variant-numeric: tabular-nums;
}
.edges span {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.edges button:hover,
.return-room:hover {
  border-color: var(--color-brand);
}
.return-room {
  text-align: center;
}
.prop-summary details summary {
  cursor: pointer;
  padding: 7px 0;
}
.inside-row {
  display: flex;
  width: 100%;
  background: none;
  border: none;
  justify-content: space-between;
  align-items: center;
  color: inherit;
  min-height: 44px;
  text-align: start;
  gap: 4px;
  cursor: pointer;
}
.inside-row small {
  white-space: nowrap;
}
.inside-row span {
  min-width: 0;
  overflow-wrap: anywhere;
}
.prop-summary .prop-row:first-child b {
  font-size: 1.28rem;
  font-variant-numeric: tabular-nums;
}
.prop-summary .prop-row:first-child .room-area.has-preview {
  color: var(--color-brand);
  font-size: 1.05rem;
  text-align: end;
  flex: 0 1 auto;
}
.room-area.has-preview span {
  color: var(--color-text-secondary);
  font-weight: 500;
}
</style>
