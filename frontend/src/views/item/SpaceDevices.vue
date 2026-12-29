<template>
  <section class="device-panel" :aria-label="t('planStudio.console')">
    <header class="console-title">
      <h3>{{ t(roomOnly ? 'planStudio.devices' : 'planStudio.console') }}</h3>
      <span v-if="!shared" class="link-state" :class="{ active: connected }" role="status">{{ t('planStudio.' + snapshot.link) }}</span>
    </header>
    <p v-if="shared" class="device-note">{{ t('planStudio.shared') }}</p>
    <template v-else>
      <div v-if="snapshot.link === 'disabled'" class="device-note">
        <p>{{ t('planStudio.noSetup') }}</p>
        <router-link v-if="snapshot.manage" to="/iot">{{ t('planStudio.setting') }}</router-link>
      </div>
      <button v-else-if="['offline', 'changed'].includes(snapshot.link)" class="console-button" @click="emit('reload')">
        {{ t('planStudio.retry') }}
      </button>
      <p v-else-if="!snapshot.control && connected" class="device-note">{{ t('planStudio.noControl') }}</p>
      <div v-if="devices.length && snapshot.control && (lights.length > 1 || snapshot.scenes?.length)" class="quick-actions">
        <template v-if="lights.length > 1">
          <button
            v-for="name in ['allOn', 'allOff']"
            :key="name"
            class="light-group"
            :disabled="!canAct || hasPending"
            @click="prepare(name)"
          >
            {{ t('planStudio.' + name) }}
          </button>
        </template>
        <button
          v-for="s in snapshot.scenes"
          :key="s.id"
          :title="s.name"
          :disabled="!canAct || hasPending"
          @click="prepare('sceneGroup', s)"
        >
          {{ s.name }}
        </button>
      </div>
      <p v-if="!devices.length && connected" class="device-note">{{ t(roomOnly ? 'planStudio.roomEmpty' : 'planStudio.noDevice') }}</p>
      <small v-if="bulk" class="batch-summary" role="status">{{ bulk }}</small>
      <div class="device-grid">
        <article
          v-for="d in devices"
          :key="d.id"
          :class="{ expanded: idEqual(selected, d.id), 'is-offline': !d.available }"
          :data-device-row="d.id"
        >
          <div class="device-row">
            <button class="device-name" :aria-expanded="idEqual(selected, d.id)" @click="choose(idEqual(selected, d.id) ? null : d.id)">
              <span class="device-light" :class="{ active: lit(d) }"><PlanGlyph :name="d.domain" /></span>
              <span class="device-label"
                ><strong>{{ d.name }}</strong
                ><small>{{ d.room }} · {{ caption(d) }}</small></span
              >
            </button>
            <button
              v-if="snapshot.control && d.controllable"
              class="device-toggle"
              role="switch"
              :aria-label="d.name"
              :aria-checked="lit(d)"
              :disabled="blocked(d)"
              @click="toggle(d, $event)"
            >
              <span />
            </button>
          </div>
          <small v-if="status[d.id]" class="receipt" :class="{ issue: ['unknown', 'failed'].includes(status[d.id]) }" role="status">{{
            t('planStudio.' + status[d.id])
          }}</small>
          <div v-if="idEqual(selected, d.id)" class="device-controls">
            <p>{{ d.name }} · {{ d.room }}</p>
            <template v-if="snapshot.control">
              <label v-if="d.domain === 'light' && dimmable(d)"
                >{{ t('planStudio.brightness') }} · {{ brightness(d) }}%
                <input
                  type="range"
                  min="1"
                  max="100"
                  step="1"
                  :aria-label="t('planStudio.brightness')"
                  :value="brightness(d)"
                  :disabled="blocked(d)"
                  @change="act(d, 'turn_on', { brightness: Math.round((Number($event.target.value) * 255) / 100) })"
                />
              </label>
              <label v-if="d.domain === 'cover' && d.attributes?.current_position != null && d.attributes?.supported_features & 4"
                >{{ t('planStudio.position') }} · {{ d.attributes.current_position }}%
                <input
                  type="range"
                  min="0"
                  max="100"
                  :aria-label="t('planStudio.position')"
                  :value="d.attributes.current_position"
                  :disabled="blocked(d)"
                  @change="act(d, 'set_cover_position', { position: Number($event.target.value) })"
                />
              </label>
              <template v-if="d.domain === 'climate'">
                <label v-if="d.attributes?.hvac_modes?.length"
                  >{{ t('planStudio.mode') }}
                  <select :value="d.state" :disabled="blocked(d)" @change="act(d, 'set_hvac_mode', { hvac_mode: $event.target.value })">
                    <option v-for="s in d.attributes.hvac_modes" :key="s" :value="s">{{ translated(s) }}</option>
                  </select>
                </label>
                <label v-if="Number.isFinite(d.attributes?.temperature)"
                  >{{ t('planStudio.temp') }} · {{ d.attributes.temperature }} {{ d.unit || '°C' }}
                  <input
                    type="range"
                    :aria-label="t('planStudio.temp')"
                    :min="d.attributes.min_temp ?? 5"
                    :max="d.attributes.max_temp ?? 40"
                    :step="d.attributes.target_temp_step || 0.5"
                    :value="d.attributes.temperature"
                    :disabled="blocked(d)"
                    @change="act(d, 'set_temperature', { temperature: Number($event.target.value) })"
                  />
                </label>
              </template>
              <button
                v-if="d.domain === 'media_player' && ['paused', 'playing'].includes(d.state)"
                :disabled="blocked(d)"
                class="console-button"
                @click="press(d, d.state === 'playing' ? 'media_pause' : 'media_play', $event)"
              >
                {{ t(d.state === 'playing' ? 'planStudio.pause' : 'planStudio.play') }}
              </button>
            </template>
            <button v-if="snapshot.manage" class="console-button" :disabled="saving || busy(d.id)" @click="bindRef?.show(d.id)">
              {{ t('planStudio.rebind') }}
            </button>
          </div>
        </article>
      </div>
      <button
        v-if="snapshot.manage && snapshot.choices?.length"
        class="console-button bind-button"
        :disabled="hasPending"
        @click="bindRef?.show()"
      >
        <PlanGlyph name="bind" />{{ t('planStudio.bind') }}<span v-if="review">{{ review }} {{ t('planStudio.pendingReview') }}</span>
      </button>
      <DeviceAnchorDialog
        v-if="snapshot.manage"
        ref="bindRef"
        :choices="snapshot.choices || []"
        :devices="snapshot.devices"
        :plan="plan"
        :busy="saving"
        :bind="bind"
      />
      <el-dialog
        v-if="group"
        :model-value="!!group"
        :title="group.scene?.name || t('planStudio.' + group.name)"
        width="min(420px,94vw)"
        append-to-body
        @close="group = null"
      >
        <p>{{ t('planStudio.groupHint', { n: group.rows.length }) }}</p>
        <ul class="affected">
          <li v-for="d in group.rows" :key="d.id">{{ d.room }} · {{ d.name }} · {{ caption(d) }}</li>
        </ul>
        <p v-if="group.scene">{{ t('planStudio.sceneNote') }}</p>
        <template #footer
          ><el-button @click="group = null">{{ t('common.cancel') }}</el-button>
          <el-button type="primary" :disabled="hasPending || !canAct" @click="runGroup">{{ t('planStudio.run') }}</el-button></template
        >
      </el-dialog>
    </template>
  </section>
</template>

<script setup>
import { computed, ref, watch, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import DeviceAnchorDialog from './dialogs/DeviceAnchorDialog.vue'
import PlanGlyph from './PlanGlyph.vue'
import { idEqual } from './usePlanDevices'

const props = defineProps({
  plan: Object,
  snapshot: Object,
  devices: Array,
  shared: Boolean,
  canAct: Boolean,
  saving: Boolean,
  status: Object,
  roomOnly: Boolean,
  busy: Function,
  bind: Function,
  command: Function,
  scene: Function,
  initialId: [Number, String],
  resolveDevice: Function,
})
const emit = defineEmits(['reload', 'select'])
const { t, te } = useI18n()
const selected = ref(null),
  group = ref(null),
  bindRef = ref(null)
const affected = ref([]),
  affectedScene = ref(false)
const bulk = computed(() => {
  const ids = affected.value
  if (!ids.length || ids.some((id) => !props.devices.some((d) => idEqual(id, d.id)))) return ''
  const waiting = ids.filter((id) => props.busy(id)).length
  if (waiting) return t('planStudio.working', { n: waiting })
  const scene = affectedScene.value
  const count = ids.filter((id) => props.status[id] === (scene ? 'observed' : 'confirmed')).length
  return t(scene ? 'planStudio.groupRead' : 'planStudio.groupResult', { ok: count, bad: ids.length - count })
})
const connected = computed(() => ['live', 'poll'].includes(props.snapshot.link))
const review = computed(() => props.snapshot.choices?.filter((d) => d.review).length || 0)
const lights = computed(() => props.devices.filter((d) => d.domain === 'light' && d.available && d.controllable))
const hasPending = computed(() => props.saving || props.devices.some((d) => props.busy(d.id)))
const blocked = (d) => !props.canAct || !d.available || props.busy(d.id) || props.saving || !d.controllable
const dimmable = (d) => d.attributes?.brightness != null || d.attributes?.supported_color_modes?.some((s) => s !== 'onoff')
const lit = (d) =>
  !!d.available &&
  ['on', 'playing', 'paused', 'idle', 'heat', 'cool', 'dry', 'auto', 'heat_cool', 'fan_only', 'open', 'opening'].includes(d.state)
const brightness = (d) => Math.round(((d.attributes?.brightness ?? (lit(d) ? 255 : 0)) * 100) / 255)
const translated = (s) => (te('planStudio.' + s) ? t('planStudio.' + s) : s)
function caption(d) {
  if (!d.available) return t('planStudio.unavailable')
  const s = d.state
  if (d.domain === 'cover' && d.attributes?.current_position != null) return d.attributes.current_position + '%'
  if (d.domain === 'climate')
    return [translated(s), d.attributes?.temperature != null ? d.attributes.temperature + (d.unit || '°C') : ''].join(' ')
  if (d.domain === 'light' && s === 'on' && d.attributes?.brightness != null) return brightness(d) + '%'
  if (s === 'open') return t('planStudio.opened')
  if (['opening', 'closing'].includes(s)) return t('planStudio.' + s + 'State')
  if (s === 'on') return t('planStudio.enabled')
  return translated(s) + (d.unit ? ' ' + d.unit : '')
}
function choose(id) {
  selected.value = id
  emit('select', id)
}
function focus(id) {
  choose(id)
  if (id == null) return
  nextTick(() => {
    const el = Array.from(document.querySelectorAll('[data-device-row]')).find((el) => idEqual(el.dataset.deviceRow, id))
    el?.scrollIntoView({ block: 'nearest' })
  })
}
defineExpose({ focus })
function act(d, service, data = {}) {
  if (!blocked(d)) {
    affected.value = []
    void props.command(d, service, data)
  }
}
// 局域网可能在双击的两次按下之间就给出新状态，不能用新状态把第二下解释成反向指令。
const presses = new Map()
function press(d, service, event) {
  if (blocked(d)) return
  const key = String(d.id)
  const now = performance.now()
  if (event.detail > 1 || now - (presses.get(key) ?? -Infinity) < 450) return
  presses.set(key, now)
  act(d, service)
}
function toggle(d, event) {
  const service = d.domain === 'cover' ? (lit(d) ? 'close_cover' : 'open_cover') : lit(d) ? 'turn_off' : 'turn_on'
  press(d, service, event)
}
function prepare(name, scene) {
  const rows = scene ? props.devices.filter((d) => scene.ids.some((id) => idEqual(id, d.id))) : lights.value
  if (rows.length) group.value = { name, scene, rows }
}
function runGroup() {
  const action = group.value
  group.value = null
  if (!action || !props.canAct || hasPending.value) return
  affected.value = action.rows.map((d) => d.id)
  affectedScene.value = !!action.scene
  if (action.scene) void props.scene(action.scene)
  else for (const row of action.rows) if (!blocked(row)) void props.command(row, action.name === 'allOn' ? 'turn_on' : 'turn_off', {})
}
let resolved = false
watch(
  () => [props.snapshot, props.initialId],
  async ([data, id]) => {
    if (!data.control || affected.value.some((id) => !props.devices.some((d) => idEqual(d.id, id)))) affected.value = []
    if (selected.value != null && !props.devices?.some((d) => idEqual(d.id, selected.value))) choose(null)
    if (
      group.value &&
      (!data.control ||
        group.value.rows.some(
          (row) => !props.devices.some((d) => d.available && idEqual(d.id, row.id) && idEqual(d.anchorVersion, row.anchorVersion)),
        ) ||
        (group.value.scene && !data.scenes.some((s) => idEqual(s.id, group.value.scene.id))))
    )
      group.value = null
    const target = !resolved && id && data.choices?.find((d) => idEqual(d.id, id))
    if (target) {
      resolved = true
      if (props.resolveDevice && !props.resolveDevice(target)) return
      await nextTick()
      if (props.snapshot.manage && props.snapshot.choices?.some((d) => idEqual(d.id, id))) bindRef.value?.show(id)
    }
  },
  { immediate: true },
)
</script>
<style scoped>
.device-panel {
  min-width: 0;
}
.console-title,
.device-row,
.device-name,
.quick-actions,
.console-button {
  display: flex;
  align-items: center;
  gap: 8px;
}
.console-title {
  justify-content: space-between;
  margin: 0 0 12px;
}
.console-title h3 {
  margin: 0;
  font-size: 1.04rem;
  letter-spacing: -0.02em;
}
.link-state {
  font-size: 0.77rem;
  color: var(--space-muted);
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.link-state::before {
  content: '';
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #c3772d;
}
.link-state.active::before {
  background: var(--space-green);
}
.device-note,
.device-controls p {
  margin: 6px 0;
  color: var(--space-muted);
  font-size: 0.83rem;
  line-height: 1.6;
}
.device-note a {
  color: var(--space-green);
  text-decoration: underline;
}
.device-panel button {
  cursor: pointer;
  background: transparent;
  color: inherit;
  border: 0;
  font: inherit;
  padding: 0;
  min-height: 44px;
}
.device-panel button:disabled {
  opacity: 0.52;
  cursor: default;
}
.quick-actions {
  border-radius: 11px;
  padding: 3px;
  gap: 4px;
  background: var(--space-soft);
  flex-wrap: wrap;
  max-height: 186px;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.quick-actions button {
  flex: 1 1 112px;
  min-width: 0;
  padding: 4px 6px;
  max-width: 100%;
  overflow-wrap: anywhere;
  font-size: 0.81rem;
  border-radius: 9px;
}
.quick-actions .light-group {
  flex-basis: calc(50% - 2px);
}
.quick-actions button:hover,
.console-button:hover {
  background: var(--space-paper);
  color: var(--space-green);
}
.device-grid article {
  min-width: 0;
  border-bottom: 1px solid var(--space-line);
  padding: 4px 0;
}
.device-row {
  gap: 4px;
}
.device-name {
  min-width: 0;
  flex: 1;
  text-align: left;
}
.device-light {
  flex: none;
  display: grid;
  place-items: center;
  background: var(--space-soft);
  color: var(--space-muted);
  width: 32px;
  height: 32px;
  border-radius: 10px;
}
.device-light.active {
  background: #f6e5cb;
  color: #995400;
}
.device-label {
  min-width: 0;
  display: grid;
  gap: 2px;
  line-height: 1.45;
}
.device-label strong,
.device-label small {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.device-label strong {
  font-size: 0.85rem;
  font-weight: 600;
}
.device-label small {
  color: var(--space-muted);
  font-size: 0.74rem;
}
.device-toggle {
  width: 44px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
}
.device-toggle span {
  position: relative;
  width: 35px;
  height: 21px;
  border-radius: 22px;
  background: #a0a9a4;
}
.device-toggle span::after {
  position: absolute;
  content: '';
  background: white;
  width: 15px;
  height: 15px;
  left: 3px;
  top: 3px;
  border-radius: 50%;
}
.device-toggle[aria-checked='true'] span {
  background: var(--space-active);
}
.device-toggle[aria-checked='true'] span::after {
  transform: translateX(14px);
}
.device-controls {
  display: grid;
  gap: 8px;
  padding: 2px 6px 9px;
  font-size: 0.83rem;
}
.device-controls p {
  overflow-wrap: anywhere;
}
.device-controls select,
.device-controls input {
  display: block;
  width: 100%;
  margin: 0;
  accent-color: var(--space-green);
  min-height: 40px;
}
.device-controls select {
  background: var(--space-paper);
  color: inherit;
  border: 1px solid var(--space-line);
  border-radius: 10px;
}
.batch-summary {
  display: block;
  color: var(--space-muted);
  margin: 8px 0 2px;
  font-size: 0.81rem;
}
.receipt {
  color: var(--space-green);
  display: block;
  text-align: right;
  font-size: 0.78rem;
}
.receipt.issue {
  color: var(--el-color-warning-dark-2);
}
.device-panel .console-button {
  font-size: 0.82rem;
  border: 1px solid var(--space-line);
  border-radius: 10px;
  justify-content: center;
  padding: 0 10px;
  width: 100%;
}
.bind-button {
  margin-top: 12px;
}
.affected {
  overflow: auto;
  max-height: 36dvh;
}
@container space (min-width:350px) and (max-width:849px) and (min-height:460px) {
  .device-grid {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    column-gap: 12px;
  }
  .device-grid article.expanded {
    grid-column: 1/-1;
  }
  .device-light {
    width: 27px;
    height: 27px;
    border-radius: 8px;
  }
  .device-name {
    gap: 5px;
  }
  .device-label strong {
    font-size: 0.8rem;
  }
  .device-row {
    gap: 0;
  }
}
</style>
