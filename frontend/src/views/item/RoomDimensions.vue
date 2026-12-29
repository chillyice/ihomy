<template>
  <form class="room-dims" @submit.prevent="commit" @keydown.enter="onEnter">
    <div class="prop-row">
      <strong>{{ t('planStudio.dimensions') }}</strong>
      <div class="units" role="group" :aria-label="t('windowTools.units')">
        <button v-for="unit in [1, 100]" type="button" :key="unit" :aria-pressed="factor === unit" @click="setUnit(unit)">
          {{ unit === 1 ? 'm' : 'cm' }}
        </button>
      </div>
    </div>
    <div v-for="k in ['width', 'depth']" :key="k" class="prop-row">
      <label :for="'room-' + k">{{ t('windowTools.' + k + 'Room') }}</label>
      <div class="stepper">
        <button type="button" :aria-label="t('planStudio.smaller', { name: t('windowTools.' + k + 'Room') })" @click="step(k, -1)">
          −
        </button>
        <input
          :id="'room-' + k"
          v-model="input[k]"
          inputmode="decimal"
          enterkeyhint="done"
          maxlength="10"
          :aria-invalid="value(k) == null"
          @keydown.up.prevent="step(k, 1)"
          @keydown.down.prevent="step(k, -1)"
        />
        <button type="button" :aria-label="t('planStudio.larger', { name: t('windowTools.' + k + 'Room') })" @click="step(k, 1)">+</button>
      </div>
    </div>
    <div class="prop-row">
      <span>{{ t('planStudio.walls') }}</span>
      <div class="units">
        <button type="button" :aria-pressed="!isolated" @click="isolated = false">{{ t('planStudio.linked') }}</button>
        <button type="button" :aria-pressed="isolated" @click="isolated = true">{{ t('windowTools.onlyRoom') }}</button>
      </div>
    </div>
    <div v-if="dirty" class="prop-row room-fix">
      <span>{{ t('windowTools.fixed') }}</span>
      <button type="button" @click="fixRight = !fixRight">{{ t('planStudio.' + (fixRight ? 'fixedRight' : 'fixedLeft')) }} ⇄</button>
      <button type="button" @click="fixBottom = !fixBottom">{{ t('planStudio.' + (fixBottom ? 'fixedBottom' : 'fixedTop')) }} ⇅</button>
    </div>
    <p class="prop-alert" role="alert" v-if="!valid">{{ t('windowTools.invalidWall') }}</p>
    <template v-else-if="dirty">
      <div class="prop-summary" aria-live="polite">
        <strong>{{ t('windowTools.affected') }}</strong>
        <div v-for="c in preview.changes" :key="c.id" class="prop-row">
          <span>{{ c.name }}</span>
          <b>{{ areaM(c.before, scale) }} → {{ areaM(c.after, scale) }} m²</b>
        </div>
        <p v-if="preview.detached.length" class="prop-note">
          {{ t('windowTools.detachedConfirm', { names: preview.detached.join(t('windowTools.nameSeparator')) }) }}
        </p>
        <p v-if="preview.overlap.length" class="prop-alert">
          {{ t('windowTools.overlapConfirm', { names: preview.overlap.join(t('windowTools.nameSeparator')) }) }}
        </p>
        <button type="button" class="prop-alert" v-for="f in blocked" :key="f.id" @click="emit('pick', { kind: 'furn', id: f.id })">
          {{ t('planStudio.moveFirst', { names: f.name }) }} ↗
        </button>
      </div>
    </template>
    <div class="prop-buttons apply-dimensions" v-if="dirty || !valid">
      <el-button @click="reset">{{ t('common.cancel') }}</el-button>
      <el-button type="primary" native-type="submit" :disabled="!valid || !dirty || !!blocked.length">{{
        t('windowTools.measureApply')
      }}</el-button>
    </div>
  </form>
</template>
<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { editPreview, resizeRectangle, strandedFurniture, areaM } from './planEdit'
const props = defineProps({ room: Object, rooms: Array, frame: Object, scale: Number, furnitures: Array })
const emit = defineEmits(['transform', 'pick', 'preview'])
const isolated = defineModel('isolated', { type: Boolean, default: false })
const { t } = useI18n()
const factor = ref(1),
  input = ref({}),
  fixRight = ref(false),
  fixBottom = ref(false)
const fmt = (n, unit = factor.value) => {
  const decimals = unit === 1 ? 3 : 1
  const s = (n * unit).toFixed(decimals)
  return unit === 1 ? s.replace(/(\.\d\d)0$/, '$1') : s.replace(/\.0$/, '')
}
function reset() {
  const f = props.frame
  input.value = { width: fmt(f.width), depth: fmt(f.depth) }
  fixRight.value = f.fixRight
  fixBottom.value = f.fixBottom
}
watch(() => [props.room.id, props.room.geometry, props.scale], reset, { immediate: true })
function value(k) {
  const text = String(input.value[k] ?? '')
    .trim()
    .replace(/[,，。]/, '.')
  const n = Number(text) / factor.value
  const ok = factor.value === 1 ? /^\d+(\.\d{1,3})?$/ : /^\d+(\.\d)?$/
  if (!ok.test(text) || n <= 0 || n > 1000) return null
  return fmt(n) === fmt(props.frame[k]) ? props.frame[k] : n
}
function step(k, d) {
  const v = value(k) ?? props.frame[k]
  input.value[k] = fmt(Math.min(1000, Math.max(0.001, v + d * 0.01)))
}
function setUnit(next) {
  if (factor.value === next) return
  const w = value('width'),
    h = value('depth')
  if (w == null || h == null) return
  input.value = { width: fmt(w, next), depth: fmt(h, next) }
  factor.value = next
}
const preview = computed(() => {
  const poly = resizeRectangle(
    { ...props.frame, fixRight: fixRight.value, fixBottom: fixBottom.value },
    value('width'),
    value('depth'),
    props.scale,
  )
  return poly.length ? editPreview(props.rooms, props.room, poly, isolated.value, false, true) : null
})
const valid = computed(() => !!preview.value?.valid)
const dirty = computed(() => !!preview.value?.changed)
const blocked = computed(() => (valid.value && dirty.value ? strandedFurniture(preview.value.changes, props.furnitures) : []))
watch(preview, (v) => emit('preview', v?.valid && v.changed ? v.changes : []))
onBeforeUnmount(() => emit('preview', []))
function onEnter(e) {
  if (e.isComposing || e.keyCode === 229 || e.repeat) e.preventDefault()
}
function commit() {
  if (valid.value && dirty.value && !blocked.value.length)
    emit('transform', { id: props.room.id, after: preview.value.changes[0].after, detach: isolated.value, normalOnly: true })
}
</script>
<style scoped>
.room-dims {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 8px;
}
.room-dims .prop-row {
  align-items: center;
}
.units,
.stepper {
  display: flex;
  align-items: center;
  min-width: 0;
  background: var(--color-card-2);
  border-radius: 11px;
  padding: 2px;
}
.room-dims button:not(.el-button),
.stepper input {
  background: transparent;
  border: none;
  font: inherit;
  color: inherit;
  min-height: 36px;
  border-radius: 9px;
  min-width: 36px;
}
.room-dims button:not(.el-button) {
  cursor: pointer;
  padding: 4px 8px;
}
.room-dims button[aria-pressed='true'],
.room-dims .stepper button:not(.el-button) {
  background: var(--color-card);
  color: var(--color-brand);
  box-shadow: 0 1px 5px #242b2317;
  font-weight: 650;
}
.stepper input {
  width: 72px;
  font-size: 1rem;
  text-align: center;
  font-variant-numeric: tabular-nums;
}
.stepper input[aria-invalid='true'] {
  outline: 1px solid var(--el-color-danger);
}
.room-dims .prop-summary button.prop-alert {
  color: var(--color-danger);
  text-align: start;
}
.room-dims .prop-row b {
  white-space: nowrap;
}
.room-dims .prop-row span {
  min-width: 0;
  overflow-wrap: anywhere;
}
@media (max-width: 899px) and (min-height: 340px) {
  .apply-dimensions {
    position: sticky;
    bottom: calc(-1 * var(--inspector-inset, 0px));
    z-index: var(--z-content);
    background: var(--color-card);
    padding-block: 6px max(6px, var(--inspector-inset, 0px));
    box-shadow: 0 -7px 8px -8px rgba(var(--color-brand-rgb), 0.26);
  }
  .room-dims input,
  .room-dims button:not(.el-button) {
    scroll-margin-bottom: 60px;
  }
}
@media (pointer: coarse) {
  .room-dims button:not(.el-button),
  .stepper input {
    min-width: 44px;
    min-height: 44px;
  }
}
</style>
