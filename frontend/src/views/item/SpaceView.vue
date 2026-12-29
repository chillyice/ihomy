<template>
  <section ref="root" class="space" :class="{ expanded, searching, compact: collapsed }" :aria-label="t('planStudio.sceneTitle')">
    <div class="space-layout" :class="{ 'stage-only': expanded || focused }">
      <div ref="stage" class="space-stage" :class="{ night: view.night && !fault }">
        <canvas
          v-if="!fault"
          ref="canvas"
          class="space-canvas"
          tabindex="0"
          :aria-label="t('planStudio.instructions')"
          aria-keyshortcuts="ArrowLeft ArrowRight ArrowUp ArrowDown + - Home"
          :aria-description="reading"
          :class="{ locked: view.locked }"
        />
        <FloorPlanCanvas
          v-else
          ref="fallback"
          mode="view"
          :rooms="plan.rooms"
          :furnitures="plan.furnitures"
          :items="plan.items"
          :scale="plan.scale"
          :show-thumb="false"
          :highlight-item-ids="activeId != null ? [activeId] : []"
        />
        <div v-if="building" class="building" role="status">{{ t('planStudio.building') }}</div>
        <div v-if="fault" class="space-error" role="alert">
          {{ t(fault === 'empty' ? 'planStudio.noModel' : 'planStudio.noWebGL') }}
          <button v-if="fault !== 'empty'" @click="retry">{{ t('common.retry') }}</button>
        </div>
        <div class="space-top">
          <div class="space-pill floor-info">
            <button class="space-back" :aria-label="t('planStudio.back')" @click="emit('back')">
              <PlanGlyph name="plan" /><span>{{ t('planStudio.plan') }}</span>
            </button>
            <select
              v-if="floors.length > 1"
              :aria-label="t('windowTools.chooseFloor')"
              :value="plan.floor"
              @change="emit('floor', Number($event.target.value))"
            >
              <option v-for="level in floors" :key="level" :value="level">{{ level }}F</option>
            </select>
            <b v-else>{{ plan.floor }}F</b>
            <small>{{ t('planStudio.rooms', { n: shown.length }) }} · {{ area }} m²</small>
          </div>
          <div class="space-pill scene-actions">
            <button
              v-if="!fault"
              :aria-label="t(view.night ? 'planStudio.day' : 'planStudio.night')"
              :title="t(view.night ? 'planStudio.day' : 'planStudio.night')"
              :aria-pressed="view.night"
              @click="action(view.night ? 'day' : 'night')"
            >
              <PlanGlyph :name="view.night ? 'night' : 'day'" /><span>{{ t(view.night ? 'planStudio.night' : 'planStudio.day') }}</span>
            </button>
            <button :title="t('planStudio.more')" :aria-label="t('planStudio.more')" :aria-expanded="menu" @click="menu = !menu">
              <PlanGlyph name="tools" />
            </button>
          </div>
        </div>
        <button
          v-if="view.locked && !menu && !fault"
          class="unlock-view space-pill"
          :aria-label="t('planStudio.lockedHint')"
          @click="action('lock')"
        >
          <PlanGlyph name="lock" />{{ t('planStudio.unlock') }}
        </button>
        <section v-if="menu" class="space-menu" @keydown.esc.stop="menu = false">
          <div class="space-mini-buttons">
            <button v-if="!fault" @click="action('lock')">
              <PlanGlyph :name="view.locked ? 'unlock' : 'lock'" />{{ t(view.locked ? 'planStudio.unlock' : 'planStudio.lock') }}
            </button>
            <button @click="toggleExpanded">
              <PlanGlyph :name="expanded ? 'exit' : 'fullscreen'" />{{ t(expanded ? 'planStudio.exit' : 'planStudio.fullscreen') }}
            </button>
            <button v-if="!fault && !building" @click="exportGlb"><PlanGlyph name="cube" />{{ t('planStudio.export') }}</button>
          </div>
          <label v-if="!searching && devices.length"><input type="checkbox" v-model="showPins" />{{ t('planStudio.devicePins') }}</label>
          <details v-if="drawn.length > 1 && !searching">
            <summary>{{ t('planStudio.hidden') }}</summary>
            <label v-for="r in drawn" :key="r.id">
              <input
                type="checkbox"
                :checked="!hidden.includes(r.id)"
                :disabled="shown.length === 1 && !hidden.includes(r.id)"
                @change="toggleRoom(r.id)"
              />{{ r.name }}
            </label>
          </details>
          <small>{{ t('planStudio.sceneInfo') }}</small>
          <button @click="menu = false">{{ t('common.close') }}</button>
        </section>
        <div v-if="!fault" class="projected">
          <template v-if="!searching && !building">
            <button
              v-for="d in marked"
              :key="d.id"
              :ref="(e) => rememberMarker(e, d.id)"
              class="device-marker"
              :class="{
                chosen: idEqual(d.id, chosenDevice),
                active: d.available && ['on', 'playing', 'open', 'cool', 'heat'].includes(d.state),
                unavailable: !d.available,
              }"
              :aria-label="d.name"
              :title="d.name"
              @click="focusDevice(d.id)"
            >
              <PlanGlyph :name="d.domain" />
            </button>
          </template>
          <span v-show="location?.level === 'point'" ref="pin" class="found-pin" aria-hidden="true"><PlanGlyph name="bind" /></span>
        </div>
        <div v-if="!fault" class="orbit space-pill" role="group" :aria-label="t('planStudio.camera')">
          <template v-for="key in ['left', 'right', 'out', 'scale', 'in', 'flat', 'reset']" :key="key">
            <output v-if="key === 'scale'" :aria-label="reading">{{ Math.round(view.zoom * 100) }}%</output>
            <button
              v-else
              :aria-label="t('planStudio.' + key)"
              :title="t('planStudio.' + key)"
              :disabled="view.locked"
              @click="action(key)"
            >
              <PlanGlyph :name="key" />
            </button>
          </template>
        </div>
        <button v-if="expanded" class="exit-expanded space-pill" :aria-label="t('planStudio.exit')" @click="expanded = false">
          <PlanGlyph name="exit" />
        </button>
      </div>
      <!-- 独立寻物已有结果列表或手机定位条，避免重复显示并占用半幅画布。 -->
      <aside v-if="!expanded && !focused" ref="panel" class="space-panel">
        <button class="console-grip" :aria-expanded="!collapsed" @click="collapsed = !collapsed">
          <strong>{{ t(searching ? 'planStudio.find' : 'planStudio.console') }}</strong>
          <small
            v-if="!searching && !shared"
            class="mobile-state"
            :class="{ active: ['live', 'poll'].includes(snapshot.link) }"
            role="status"
            >{{ t('planStudio.' + snapshot.link) }}</small
          >
          <span>{{ collapsed ? '＋' : '−' }}</span>
        </button>
        <div class="panel-content">
          <template v-if="searching">
            <div class="space-row">
              <h3>{{ t('planStudio.find') }}</h3>
              <button @click="emit('clear')">{{ t('planStudio.stopFind') }}</button>
            </div>
            <p v-if="busy" role="status">{{ t('common.loading') }}</p>
            <button v-else-if="searchFailure" @click="emit('search')">{{ t('common.retry') }}</button>
            <p v-else-if="!results.length">{{ t('planStudio.noMatch') }}</p>
            <p v-else-if="!location && results.length > 1">{{ t('planStudio.same') }}</p>
            <button
              v-for="it in results"
              :key="it.id"
              class="space-match"
              :aria-pressed="idEqual(it.id, activeId)"
              @click="emit('result', it)"
            >
              <strong>{{ it.name }}</strong
              ><span>{{ it.position }}</span
              ><small>{{ placePath(it) }}</small>
              <small>{{ t('windowTools.' + levelCaption(it)) }}</small>
            </button>
          </template>
          <template v-else>
            <div v-if="roomScope" class="room-scope">
              <strong>{{ roomScope.name }}</strong
              ><button @click="chooseRoom(null)">{{ t('planStudio.overviewDevices') }} ×</button>
            </div>
            <p v-else-if="hidden.length" class="scope-note">{{ t('planStudio.filtered', { n: shown.length }) }}</p>
            <SpaceDevices
              ref="consoleRef"
              :plan="plan"
              :shared="shared"
              :snapshot="consoleSnapshot"
              :devices="listed"
              :room-only="!!roomScope"
              @select="chosenDevice = $event"
              :can-act="canAct"
              :saving="saving"
              :status="status"
              :busy="deviceBusy"
              :bind="bind"
              :command="command"
              :scene="scene"
              :initial-id="initialDevice"
              :resolve-device="resolveDevice"
              @reload="reload"
            />
            <section class="space-find">
              <h3>{{ t('planStudio.find') }}</h3>
              <form @submit.prevent="find(query)">
                <input
                  v-model="query"
                  type="search"
                  :placeholder="t('planStudio.findHint')"
                  :aria-label="t('planStudio.find')"
                  maxlength="100"
                />
                <button :disabled="!query.trim()" :aria-label="t('planStudio.find')"><PlanGlyph name="find" /></button>
              </form>
              <div class="space-shortcuts">
                <button v-for="name in hints" :key="name" @click="find(name)">{{ name }}</button>
              </div>
            </section>
          </template>
          <div class="space-mini-buttons bottom-buttons">
            <button @click="expanded = true"><PlanGlyph name="fullscreen" />{{ t('planStudio.fullscreen') }}</button>
            <button v-if="!fault" :disabled="building" @click="exportGlb">{{ t('planStudio.export') }}</button>
          </div>
          <small>{{ t('planStudio.instructions') }}</small>
          <small>{{ t('planStudio.sceneInfo') }}</small>
        </div>
      </aside>
    </div>
  </section>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessageBox } from 'element-plus'
import { outlineOf } from './planEdit'
import { polyArea } from './floorPlanCanvasUtil'
import { placePath, levelCaption, locateInPlan } from './itemLocation'
import FloorPlanCanvas from './FloorPlanCanvas.vue'
import PlanGlyph from './PlanGlyph.vue'
import SpaceDevices from './SpaceDevices.vue'
import { usePlanDevices, idEqual } from './usePlanDevices'
import { createScene } from './scene/renderer.js'
import { sceneSnapshot } from './scene/snapshot.js'
import GeometryWorker from './scene/geometryWorker.js?worker&inline'

const props = defineProps({
  plan: Object,
  shared: Boolean,
  floors: Array,
  activeId: [String, Number],
  searching: Boolean,
  searchFailure: Boolean,
  focused: Boolean,
  results: Array,
  busy: Boolean,
  initialDevice: [Number, String],
  resolveDevice: Function,
})
const emit = defineEmits(['back', 'floor', 'reload', 'clear', 'search', 'result'])
const { t } = useI18n()
const canvas = ref(null),
  root = ref(null),
  pin = ref(null),
  stage = ref(null),
  fallback = ref(null),
  consoleRef = ref(null),
  panel = ref(null)
const expanded = ref(false),
  menu = ref(false),
  collapsed = ref(false),
  building = ref(true),
  fault = ref(''),
  showPins = ref(false)
const hidden = ref([]),
  query = ref(''),
  view = shallowRef({ spin: 0, elevation: 68.5, zoom: 1, night: false, locked: false })
const reading = computed(() =>
  t('planStudio.cameraReading', {
    spin: Math.round(view.value.spin % 360),
    tilt: Math.round(view.value.elevation),
    zoom: Math.round(view.value.zoom * 100),
  }),
)
const {
  snapshot,
  devices,
  status,
  saving,
  canAct,
  busy: deviceBusy,
  refresh,
  bind,
  command,
  scene,
} = usePlanDevices(props, () => emit('reload'))
const drawn = computed(() => props.plan.rooms.filter((r) => outlineOf(r).length >= 3))
const shown = computed(() => drawn.value.filter((r) => !hidden.value.includes(r.id)))
const roomScope = ref(null),
  chosenDevice = ref(null)
const listed = computed(() =>
  devices.value.filter(
    (d) => (!roomScope.value || idEqual(roomScope.value.id, d.roomId)) && !hidden.value.some((id) => idEqual(id, d.roomId)),
  ),
)
const marked = computed(() => listed.value.filter((d) => showPins.value || idEqual(d.id, chosenDevice.value)))
const consoleSnapshot = computed(() => {
  const value = snapshot.value
  if (!roomScope.value && !hidden.value.length) return value
  const scope = new Set(listed.value.map((d) => String(d.id)))
  return { ...value, scenes: value.scenes?.filter((s) => s.ids.every((id) => scope.has(String(id)))) || [] }
})
const area = computed(() => (shown.value.reduce((sum, r) => sum + polyArea(outlineOf(r)), 0) / (props.plan.scale || 100) ** 2).toFixed(2))
const hints = computed(() => [...new Set(props.plan.items.map((i) => i.name).filter(Boolean))].slice(0, 4))
const location = computed(() => {
  const it = props.plan.items.find((i) => idEqual(i.id, props.activeId))
  if (!it) return null
  const index = (rows) => Object.fromEntries(rows.map((r) => [r.id, r]))
  return locateInPlan(it, index(props.plan.rooms), index(props.plan.furnitures))
})
const marks = new Map()
function rememberMarker(el, id) {
  if (el) marks.set(id, el)
  else marks.delete(id)
}
function position(el, p, w, h) {
  if (!el) return
  el.hidden = !p || p[0] < 0 || p[0] > w || p[1] < 0 || p[1] > h
  if (!el.hidden) el.style.transform = 'translate3d(' + p[0] + 'px,' + p[1] + 'px,0)'
}
function project({ point, markers, w, h }) {
  position(pin.value, point, w, h)
  for (const el of marks.values()) el.hidden = true
  for (const m of markers) position(marks.get(m.id), m.point, w, h)
}
function focusDevice(id) {
  expanded.value = false
  collapsed.value = false
  nextTick(() => consoleRef.value?.focus(id))
}
function toggleExpanded() {
  expanded.value = !expanded.value
  menu.value = false
}
function chooseRoom(room) {
  roomScope.value = room
  chosenDevice.value = null
  expanded.value = false
  collapsed.value = false
  nextTick(() => {
    consoleRef.value?.focus(null)
    const scroll = panel.value?.querySelector('.panel-content')
    if (scroll) scroll.scrollTop = 0
  })
}
function pickRoom(id) {
  if (props.searching || props.shared || menu.value || building.value) return
  const room = shown.value.find((r) => idEqual(r.id, id))
  if (room) chooseRoom(idEqual(room.id, roomScope.value?.id) ? null : room)
}
function find(name) {
  if (!name?.trim()) return
  emit('search', name.trim())
}
function reload() {
  if (snapshot.value.link === 'changed') emit('reload')
  else refresh()
}
function toggleRoom(id) {
  if (idEqual(roomScope.value?.id, id)) chooseRoom(null)
  hidden.value = hidden.value.includes(id) ? hidden.value.filter((v) => v !== id) : [...hidden.value, id]
}
const action = (key) => renderer?.action(key)
let renderer,
  worker,
  alive = true,
  buildId = 0,
  savedCamera = null
function fail(reason = 'gpu') {
  if (!alive) return
  fault.value = reason
  building.value = false
  renderer?.dispose()
  renderer = null
  if (props.activeId != null) nextTick(() => fallback.value?.focusItem(props.activeId))
}
function install(model, id, lite) {
  if (!alive || id !== buildId) return
  try {
    if (!renderer)
      renderer = createScene(canvas.value, {
        lite,
        onFrame: project,
        onPick: pickRoom,
        onError: () => fail(),
        onSettle: (v) => {
          view.value = v
        },
      })
    renderer.install(model)
    renderer.syncDevices(devices.value)
    renderer.locate(location.value)
    building.value = false
  } catch {
    fail()
  }
}
async function rebuild() {
  const id = ++buildId
  worker?.terminate()
  worker = null
  if (!shown.value.length) return fail('empty')
  building.value = true
  fault.value = ''
  await nextTick()
  if (!alive || id !== buildId) return
  try {
    const home = sceneSnapshot(props.plan, hidden.value)
    const lite = home.fs.length > 44 || (navigator.deviceMemory ?? 8) < 4
    async function localBuild() {
      if (!alive || id !== buildId) return
      try {
        const { buildModel } = await import('./scene/geometry.js')
        if (alive && id === buildId) install(buildModel(home, lite), id, lite)
      } catch {
        if (alive && id === buildId) fail()
      }
    }
    try {
      worker = new GeometryWorker()
      worker.onmessage = ({ data }) => {
        if (!alive || id !== buildId) return
        worker.terminate()
        worker = null
        if (data.failed) fail()
        else install(data.model, id, lite)
      }
      worker.onerror = (e) => {
        e.preventDefault()
        if (id === buildId) {
          worker?.terminate()
          worker = null
          void localBuild()
        }
      }
      worker.postMessage({ home, lite })
    } catch {
      void localBuild()
    }
  } catch {
    fail()
  }
}
function retry() {
  void rebuild()
}
watch(() => [props.plan.houseId, props.plan.floor, props.plan.planVersion, hidden.value].join(':'), rebuild)
watch(devices, () => nextTick(() => renderer?.syncDevices(devices.value)))
watch(marked, () => nextTick(() => renderer?.projectMarkers()))
watch(
  location,
  (current, prior) => {
    if (!prior && current && renderer) savedCamera = renderer.view()
    if (fault.value && current) nextTick(() => fallback.value?.focusItem(props.activeId))
    renderer?.locate(current)
    if (!current && savedCamera) {
      renderer?.restore(savedCamera)
      savedCamera = null
    }
    if (current) panel.value?.querySelector('[aria-pressed="true"]')?.scrollIntoView?.({ block: 'nearest' })
  },
  { flush: 'post' },
)
watch(
  () => props.searching,
  (yes) => {
    if (yes) {
      hidden.value = []
      collapsed.value = false
      expanded.value = false
      menu.value = false
      roomScope.value = null
      chosenDevice.value = null
    }
  },
)
watch(expanded, (yes) => {
  if (yes) chosenDevice.value = null
})
async function exportGlb() {
  if (!renderer?.model()) return
  menu.value = false
  try {
    await ElMessageBox.confirm(t('planStudio.exportHint'), t('planStudio.export'), {
      confirmButtonText: t('planStudio.export'),
      cancelButtonText: t('common.cancel'),
    })
  } catch {
    return
  }
  const { makeGLB } = await import('./scene/exportModel.js')
  if (!alive || !renderer?.model()) return
  const a = document.createElement('a')
  a.href = URL.createObjectURL(makeGLB(renderer.model()))
  a.download = 'ihomy-' + props.plan.floor + 'F.glb'
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 30000)
}
function back() {
  if (menu.value) {
    menu.value = false
    return true
  }
  if (expanded.value) {
    expanded.value = false
    return true
  }
  return false
}
function onKey(e) {
  if (
    e.key === 'Escape' &&
    !e.isComposing &&
    !e.defaultPrevented &&
    !document.querySelector('.el-overlay:not([style*="display: none"]) [role=dialog]')
  ) {
    if (!back()) emit('back')
  }
}
onMounted(() => {
  window.addEventListener('keydown', onKey)
  void rebuild()
})
onBeforeUnmount(() => {
  alive = false
  window.removeEventListener('keydown', onKey)
  worker?.terminate()
  renderer?.dispose()
  marks.clear()
})
defineExpose({ back })
</script>
<style scoped src="./spaceView.css"></style>
