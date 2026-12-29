<!-- 智能家居中控:按房间分组展示家里设备(后端每分钟同步 Home Assistant 得来),常用设备可直接控制,点卡片看历史曲线 -->
<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('iot.title') }]" />

    <PageToolbar :min-pin-width="560">
      <div class="iot-tools">
        <div class="tb-left">
          <el-input v-model="keyword" size="small" clearable :aria-label="$t('iot.search')" :placeholder="$t('iot.search')">
            <template #prefix
              ><el-icon><Search /></el-icon
            ></template>
          </el-input>
        </div>
        <div class="tb-right">
          <el-button size="small" :loading="loading" @click="load">{{ $t('iot.refresh') }}</el-button>
          <el-button v-if="canManage" size="small" @click="openManage">{{ $t('iot.manageBtn') }}</el-button>
          <el-button v-if="canManage" size="small" type="primary" @click="openConfig">{{ $t('iot.setup') }}</el-button>
        </div>
      </div>
    </PageToolbar>

    <div v-loading="loading">
      <!-- 还没接入 / 没有可展示的设备 -->
      <div v-if="!groups.length && !keyword" class="card iot-empty paper-surface">
        <div class="iot-empty-title">{{ devices.length ? $t('iot.empty') : $t('iot.notConfigured') }}</div>
        <div class="iot-empty-hint">
          {{ devices.length ? $t('iot.emptyHint') : canManage ? $t('iot.notConfiguredHint') : $t('iot.noPermissionHint') }}
        </div>
        <el-button v-if="canManage" type="primary" @click="openConfig">{{ $t('iot.setup') }}</el-button>
      </div>
      <el-empty v-else-if="!groups.length" :description="$t('iot.search')" :image-size="80" />

      <template v-else>
        <div v-if="canManage && cfg.lastError" class="card iot-banner">{{ $t('iot.config.lastError') }}:{{ cfg.lastError }}</div>

        <section v-for="g in groups" :key="g.room || '_'">
          <div class="section-label">
            {{ g.room || $t('iot.noRoom') }}
            <span class="iot-count">{{ g.items.length }}</span>
          </div>
          <div class="iot-grid">
            <div v-for="d in g.items" :key="d.id" class="iot-card card" v-a11y-click @click="openHistory(d)">
              <div class="iot-card-top paper-heading">
                <span class="iot-name">{{ d.name }}</span>
                <el-tag v-if="d.visibility === 'PRIVATE'" size="small" type="warning" effect="plain">{{
                  $t('iot.manage.visibilityOwner')
                }}</el-tag>
                <el-tag size="small" effect="plain">{{ $t('iot.domain.' + d.domain) }}</el-tag>
              </div>

              <!-- 可调数值 -->
              <div v-if="isEditable(d)" class="iot-reading">
                <el-input-number
                  :model-value="numOf(d.state)"
                  size="small"
                  :controls="false"
                  :disabled="busyId === d.id"
                  style="width: 96px"
                  @click.stop
                  @change="(v) => v != null && control(d, 'set_value', { value: v })"
                />
                <span class="iot-unit">{{ d.unit }}</span>
              </div>

              <!-- 开关灯类 -->
              <div v-else-if="isSwitchable(d)" class="iot-reading">
                <span class="iot-value" :class="{ on: d.state === 'on' }">{{ stateText(d) }}</span>
                <el-switch
                  class="iot-switch"
                  :model-value="d.state === 'on'"
                  :loading="busyId === d.id"
                  @click.stop
                  @change="(v) => control(d, v ? 'turn_on' : 'turn_off')"
                />
              </div>

              <!-- 窗帘 -->
              <div v-else-if="d.domain === 'cover'" class="iot-reading iot-reading-col">
                <span class="iot-value">{{ stateText(d) }}</span>
                <div class="iot-actions">
                  <el-button size="small" :loading="busyId === d.id" @click.stop="control(d, 'open_cover')">{{
                    $t('iot.action.open')
                  }}</el-button>
                  <el-button size="small" :loading="busyId === d.id" @click.stop="control(d, 'close_cover')">{{
                    $t('iot.action.close')
                  }}</el-button>
                  <el-button v-if="d.state === 'opening' || d.state === 'closing'" size="small" @click.stop="control(d, 'stop_cover')">{{
                    $t('iot.action.stop')
                  }}</el-button>
                </div>
              </div>

              <!-- 门锁 -->
              <div v-else-if="d.domain === 'lock'" class="iot-reading iot-reading-col">
                <span class="iot-value" :class="{ on: d.state === 'unlocked' }">{{ stateText(d) }}</span>
                <div class="iot-actions">
                  <el-button size="small" :loading="busyId === d.id" @click.stop="control(d, d.state === 'locked' ? 'unlock' : 'lock')">
                    {{ d.state === 'locked' ? $t('iot.action.unlock') : $t('iot.action.lock') }}
                  </el-button>
                </div>
              </div>

              <!-- 播放器 -->
              <div v-else-if="d.domain === 'media_player'" class="iot-reading iot-reading-col">
                <span class="iot-value" :class="{ on: d.state === 'playing' }">{{ stateText(d) }}</span>
                <div class="iot-actions">
                  <el-button
                    size="small"
                    :loading="busyId === d.id"
                    @click.stop="control(d, d.state === 'playing' ? 'media_pause' : 'media_play')"
                  >
                    {{ d.state === 'playing' ? $t('iot.action.pause') : $t('iot.action.play') }}
                  </el-button>
                </div>
              </div>

              <!-- 传感器 / 空调等只读 -->
              <div v-else class="iot-reading">
                <span class="iot-value" :class="{ on: d.domain === 'binary_sensor' && d.state === 'on' }">{{ stateText(d) }}</span>
                <span v-if="d.unit" class="iot-unit">{{ d.unit }}</span>
              </div>

              <div class="iot-meta">{{ d.lastSeenAt ? formatDateTime(d.lastSeenAt) : '' }}</div>
            </div>
          </div>
        </section>
      </template>
    </div>

    <!-- 历史曲线 -->
    <el-dialog v-model="hist.visible" append-to-body :title="hist.device ? hist.device.name : ''" width="640px">
      <div class="hist-toolbar">
        <el-radio-group v-model="hist.hours" size="small" @change="loadHistory">
          <el-radio-button :value="24">{{ $t('iot.hours24') }}</el-radio-button>
          <el-radio-button :value="168">{{ $t('iot.hours168') }}</el-radio-button>
        </el-radio-group>
        <span v-if="hist.device" class="hist-now">{{ stateText(hist.device) }}{{ hist.device.unit ? ' ' + hist.device.unit : '' }}</span>
      </div>
      <div v-loading="hist.loading" class="hist-box">
        <template v-if="shape">
          <div class="hist-axis">
            <span>{{ shape.hi }}</span
            ><span>{{ shape.lo }}</span>
          </div>
          <svg class="hist-svg" :viewBox="'0 0 ' + shape.w + ' ' + shape.h" preserveAspectRatio="none" aria-hidden="true">
            <polyline
              :points="shape.line"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              vector-effect="non-scaling-stroke"
              stroke-linejoin="round"
            />
          </svg>
          <div class="hist-axis">
            <span>{{ shape.from }}</span
            ><span>{{ shape.to }}</span>
          </div>
        </template>
        <el-empty v-else-if="!hist.loading" :description="$t('iot.historyEmpty')" :image-size="80" />
      </div>
    </el-dialog>

    <!-- 管理设备:改名 / 分组 / 是否展示 -->
    <el-dialog v-model="manage.visible" append-to-body :title="$t('iot.manage.title')" width="min(820px, 96vw)">
      <div class="iot-hint">{{ $t('iot.manage.hint') }} {{ $t('planStudio.deviceNameReview') }}</div>
      <el-input
        v-model="manage.query"
        class="manage-find"
        :prefix-icon="Search"
        clearable
        :aria-label="$t('planStudio.deviceFilter')"
        :placeholder="$t('planStudio.deviceFilter')"
      />
      <div class="manage-list">
        <div v-for="row in matchingDevices" :key="row.id" class="manage-row" role="group" :aria-label="row.name + ' · ' + row.entityId">
          <label class="manage-name">
            <span>{{ $t('iot.manage.name') }}</span>
            <el-input
              v-model="manage.edits[row.id].name"
              maxlength="100"
              :aria-label="$t('iot.manage.name') + ' · ' + row.entityId"
              @change="(v) => saveDevice(row, { name: v })"
            />
            <small :title="row.entityId">{{ row.entityId }}</small>
          </label>
          <label>
            <span>{{ $t('iot.manage.room') }}</span>
            <el-input
              v-model="manage.edits[row.id].room"
              maxlength="50"
              clearable
              :aria-label="$t('iot.manage.room') + ' · ' + row.name"
              :placeholder="$t('iot.manage.roomPlaceholder')"
              @change="(v) => saveDevice(row, { room: v })"
            />
          </label>
          <label>
            <span>{{ $t('iot.manage.visibility') }}</span>
            <el-select
              :model-value="row.visibility || 'FAMILY'"
              :aria-label="$t('iot.manage.visibility') + ' · ' + row.name"
              @change="(v) => saveDevice(row, { visibility: v })"
            >
              <el-option value="FAMILY" :label="$t('iot.manage.visibilityFamily')" />
              <el-option value="PRIVATE" :label="$t('iot.manage.visibilityOwner')" />
            </el-select>
          </label>
          <div class="manage-plan">
            <router-link
              v-if="row.enabled && row.canPlace && !pending.has(row.id)"
              :to="{ path: '/item', query: { view: '3d', device: String(row.id) } }"
              :aria-label="$t('planStudio.deviceLink') + ' · ' + row.name"
            >
              <PlanGlyph name="cube" />{{ $t('planStudio.deviceLink') }}
            </router-link>
            <small v-else-if="pending.has(row.id)" role="status">{{ $t('common.loading') }}</small>
          </div>
          <div class="manage-show">
            <span>{{ $t('iot.manage.show') }}</span>
            <el-switch
              :model-value="row.enabled"
              :aria-label="$t('iot.manage.show') + ' · ' + row.name"
              @change="(v) => saveDevice(row, { enabled: v })"
            />
          </div>
        </div>
        <el-empty v-if="!matchingDevices.length" :description="$t('planStudio.noMatch')" :image-size="60" />
      </div>
    </el-dialog>

    <!-- 接入配置 -->
    <el-dialog v-model="cfgDlg.visible" append-to-body :title="$t('iot.config.title')" width="520px">
      <el-form label-position="top">
        <el-form-item :label="$t('iot.config.baseUrl')">
          <el-input v-model="cfgForm.baseUrl" clearable :placeholder="$t('iot.config.baseUrlPlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('iot.config.token')">
          <el-input v-model="cfgForm.token" type="password" show-password clearable :placeholder="$t('iot.config.tokenPlaceholder')" />
          <div v-if="cfg.hasToken" class="iot-hint">{{ $t('iot.config.tokenHint') }}</div>
        </el-form-item>
        <el-form-item>
          <el-switch v-model="cfgForm.enabled" :active-text="$t('iot.config.enabled')" />
        </el-form-item>
      </el-form>
      <div v-if="cfg.configured" class="iot-cfg-meta">
        <span>{{ $t('iot.config.lastSync') }}:{{ cfg.lastSyncAt ? formatDateTime(cfg.lastSyncAt) : $t('iot.config.never') }}</span>
        <span>{{ $t('iot.config.deviceCount', { n: cfg.deviceCount }) }}</span>
      </div>
      <div v-if="cfg.lastError" class="iot-banner">{{ $t('iot.config.lastError') }}:{{ cfg.lastError }}</div>
      <template #footer>
        <div class="iot-dlg-foot">
          <el-button v-if="cfg.configured" type="danger" text @click="onRemoveCfg">{{ $t('iot.config.remove') }}</el-button>
          <div class="iot-dlg-acts">
            <el-button @click="cfgDlg.visible = false">{{ $t('common.cancel') }}</el-button>
            <el-button :loading="testing" @click="onTest">{{ $t('iot.config.test') }}</el-button>
            <el-button type="primary" :loading="saving" @click="onSaveCfg">{{ $t('iot.config.save') }}</el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
// 智能家居中控:读数/开关来自家里的 Home Assistant(后端每分钟同步),控制由 HA 执行后回写
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Search } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { iotApi } from '@/api'
import { useUserStore } from '@/stores/user'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import PlanGlyph from '../item/PlanGlyph.vue'
import { formatDateTime } from '@/utils/datetime'

const { t } = useI18n()
const userStore = useUserStore()

// 接入配置是家长权限,成员只看设备
const canManage = computed(() => userStore.hasPerm('storage:manage'))

const loading = ref(false)
const saving = ref(false)
const testing = ref(false)
const busyId = ref(null)
const keyword = ref('')
const devices = ref([])
const cfg = reactive({ configured: false, baseUrl: '', hasToken: false, enabled: true, lastSyncAt: null, lastError: null, deviceCount: 0 })
const cfgForm = reactive({ baseUrl: '', token: '', enabled: true })
const cfgDlg = reactive({ visible: false })
const manage = reactive({ visible: false, query: '', edits: {} })
function resetEdits() {
  manage.edits = Object.fromEntries(devices.value.map((d) => [d.id, { name: d.name || '', room: d.room || '' }]))
}
const pending = reactive(new Map())
const matchingDevices = computed(() => {
  const q = manage.query.trim().toLowerCase()
  return q ? devices.value.filter((d) => [d.name, d.room, d.entityId].some((v) => v?.toLowerCase().includes(q))) : devices.value
})
let epoch = 0,
  listSeq = 0,
  historySeq = 0,
  configSeq = 0
const hist = reactive({ visible: false, device: null, hours: 24, points: [], loading: false })

const SWITCHABLE = new Set(['switch', 'light', 'fan', 'humidifier', 'input_boolean'])
const isSwitchable = (d) => SWITCHABLE.has(d.domain)
const isEditable = (d) => (d.domain === 'number' || d.domain === 'input_number') && numOf(d.state) != null

// 译码:命中 i18n 才回译文,否则回空串让调用方兜底(vue-i18n 缺键时返回的就是键本身)
const tr = (ns, v) => {
  if (v == null || v === '') return ''
  const s = t(ns + '.' + v)
  return s === ns + '.' + v ? '' : s
}
const stateText = (d) => {
  const order = d.domain === 'climate' ? ['iot.climate', 'iot.state'] : ['iot.state', 'iot.climate']
  for (const ns of order) {
    const s = tr(ns, d.state)
    if (s) return s
  }
  return String(d.state ?? '')
}

// 曲线取值:开关/门窗/播放状态映射成 0/1,能解析成数的直接用,解析不了的丢掉
const numOf = (v) => {
  if (v == null || v === '') return null
  if (v === 'on' || v === 'open' || v === 'unlocked' || v === 'playing') return 1
  if (v === 'off' || v === 'closed' || v === 'locked' || v === 'paused' || v === 'idle') return 0
  const n = parseFloat(v)
  return Number.isNaN(n) ? null : n
}
const fmtNum = (n) => (Number.isInteger(n) ? String(n) : n.toFixed(1))

const filtered = computed(() => {
  const k = keyword.value.trim().toLowerCase()
  if (!k) return devices.value
  return devices.value.filter((d) => (d.name || '').toLowerCase().includes(k) || (d.room || '').toLowerCase().includes(k))
})

const groups = computed(() => {
  const map = new Map()
  for (const d of filtered.value) {
    const key = d.room || ''
    if (!map.has(key)) map.set(key, [])
    map.get(key).push(d)
  }
  return [...map.entries()].map(([room, items]) => ({ room, items }))
})

const shape = computed(() => {
  const pts = hist.points || []
  const valid = []
  pts.forEach((p, i) => {
    const n = numOf(p.v)
    if (n != null) valid.push({ i, n })
  })
  if (!valid.length) return null
  const W = 600
  const H = 200
  const PAD = 24
  const nums = valid.map((o) => o.n)
  const lo = Math.min(...nums)
  const hi = Math.max(...nums)
  let min = lo
  let max = hi
  if (min === max) {
    min -= 1
    max += 1
  }
  const span = Math.max(pts.length - 1, 1)
  const x = (i) => PAD + (i / span) * (W - 2 * PAD)
  const y = (n) => H - PAD - ((n - min) / (max - min)) * (H - 2 * PAD)
  return {
    w: W,
    h: H,
    line: valid.map((o) => `${x(o.i).toFixed(1)},${y(o.n).toFixed(1)}`).join(' '),
    lo: fmtNum(lo),
    hi: fmtNum(hi),
    from: formatDateTime(pts[0].t),
    to: formatDateTime(pts[pts.length - 1].t),
  }
})

const load = async () => {
  const turn = ++listSeq
  loading.value = true
  try {
    const [rows, config] = await Promise.all([iotApi.devices(), canManage.value ? iotApi.config().catch(() => null) : null])
    if (turn !== listSeq) return
    devices.value = rows || []
    resetEdits()
    if (config && canManage.value) Object.assign(cfg, config)
  } finally {
    if (turn === listSeq) loading.value = false
  }
}

// 控制:后端回的是控制后的设备行,原地替换卡片状态(失败由请求层统一提示)
const control = async (d, service, data) => {
  const session = epoch
  busyId.value = d.id
  try {
    const fresh = await iotApi.control({ entityId: d.entityId, service, data })
    if (session !== epoch) return
    const i = devices.value.findIndex((x) => x.id === d.id)
    if (i >= 0) devices.value[i] = fresh
    else if (!manage.visible) devices.value.push(fresh)
  } finally {
    if (session === epoch) busyId.value = null
  }
}

// 同一设备按修改顺序提交，每次只写本次改变的字段。账号切换后旧队列不能带着新身份继续。
const saveDevice = (row, change) => {
  const session = epoch
  const task = (pending.get(row.id) || Promise.resolve())
    .then(async () => {
      if (session !== epoch || !canManage.value) return
      try {
        const updated = await iotApi.updateDevice(row.id, change)
        if (session !== epoch) return
        const current = devices.value.find((d) => d.id === row.id)
        if (current) Object.assign(current, updated)
        const editor = manage.edits[row.id]
        if (editor) for (const key of ['name', 'room']) if (key in change && editor[key] === change[key]) editor[key] = updated[key] || ''
        if (pending.get(row.id) === task) ElMessage.success(t('iot.manage.saved'))
      } catch {
        if (session === epoch && pending.get(row.id) === task) await load().catch(() => {})
      }
    })
    .finally(() => {
      if (pending.get(row.id) === task) pending.delete(row.id)
    })
  pending.set(row.id, task)
}

const openManage = () => {
  resetEdits()
  manage.query = keyword.value
  manage.visible = true
}

const openHistory = (d) => {
  hist.device = d
  hist.hours = 24
  hist.visible = true
  loadHistory()
}

const loadHistory = async () => {
  if (!hist.device) return
  const turn = ++historySeq
  hist.points = []
  hist.loading = true
  try {
    const points = await iotApi.history(hist.device.id, hist.hours)
    if (turn === historySeq) hist.points = points || []
  } finally {
    if (turn === historySeq) hist.loading = false
  }
}

const openConfig = async () => {
  const turn = ++configSeq
  cfgDlg.visible = true
  cfgForm.token = ''
  try {
    const v = await iotApi.config()
    if (turn !== configSeq) return
    Object.assign(cfg, v)
    cfgForm.baseUrl = v.baseUrl || ''
    cfgForm.enabled = v.enabled !== false
  } catch {
    /* 读不到就按未接入渲染 */
  }
}

const onSaveCfg = async () => {
  const session = epoch
  saving.value = true
  try {
    const next = await iotApi.saveConfig({ baseUrl: cfgForm.baseUrl, token: cfgForm.token, enabled: cfgForm.enabled })
    if (session !== epoch) return
    Object.assign(cfg, next)
    cfgForm.token = ''
    cfgDlg.visible = false
    ElMessage.success(t('common.saveSuccess'))
    await load()
  } finally {
    if (session === epoch) saving.value = false
  }
}

// 先测连通再保存:令牌留空表示沿用已保存的那把
const onTest = async () => {
  const session = epoch
  testing.value = true
  try {
    const r = await iotApi.test({ baseUrl: cfgForm.baseUrl, token: cfgForm.token })
    if (session !== epoch) return
    if (r.ok) {
      ElMessage.success(`${t('iot.config.testOk')}${r.locationName ? ': ' + r.locationName : ''}${r.version ? ' (' + r.version + ')' : ''}`)
    } else {
      ElMessage.error(r.message || t('iot.config.testFail'))
    }
  } finally {
    if (session === epoch) testing.value = false
  }
}

const onRemoveCfg = async () => {
  const session = epoch
  await ElMessageBox.confirm(t('iot.config.removeConfirm'), t('iot.config.remove'), { type: 'warning', closeOnClickModal: true })
  if (session !== epoch || !canManage.value) return
  await iotApi.removeConfig()
  if (session !== epoch) return
  Object.assign(cfg, { configured: false, baseUrl: '', hasToken: false, lastSyncAt: null, lastError: null, deviceCount: 0 })
  cfgDlg.visible = false
  ElMessage.success(t('common.deleted'))
  await load()
}

function invalidate() {
  epoch++
  listSeq++
  historySeq++
  configSeq++
  pending.clear()
}
watch(
  () => [userStore.isLoggedIn, userStore.userInfo?.id, userStore.userInfo?.familyId, userStore.userInfo?.role, canManage.value].join('/'),
  () => {
    invalidate()
    devices.value = []
    cfgDlg.visible = manage.visible = hist.visible = false
    manage.edits = {}
    keyword.value = manage.query = ''
    hist.device = busyId.value = null
    hist.points = []
    loading.value = testing.value = saving.value = hist.loading = false
    Object.assign(cfgForm, { baseUrl: '', token: '', enabled: true })
    Object.assign(cfg, {
      configured: false,
      baseUrl: '',
      hasToken: false,
      enabled: true,
      lastSyncAt: null,
      lastError: null,
      deviceCount: 0,
    })
    if (userStore.isLoggedIn) void load()
  },
  { immediate: true },
)
onBeforeUnmount(invalidate)
</script>

<style scoped>
.iot-tools {
  display: grid;
  width: 100%;
  min-width: 0;
  grid-template-columns: minmax(0, 260px) auto;
  justify-content: space-between;
  gap: 10px;
}
.iot-tools .tb-left {
  min-width: 0;
}
.iot-tools .tb-right {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.iot-tools .tb-right .el-button {
  margin: 0;
}
@media (max-width: 760px) {
  .iot-tools .tb-right .el-button,
  .iot-tools .tb-left :deep(.el-input__wrapper) {
    height: 44px;
    min-width: 44px;
  }
}
@media (max-width: 528px) {
  .iot-tools {
    grid-template-columns: minmax(0, 1fr);
    gap: 8px;
  }
  .iot-tools .tb-left,
  .iot-tools .tb-right {
    width: 100%;
  }
  .iot-tools .tb-right .el-button {
    flex: 1;
    padding-inline: 6px;
  }
}
.manage-find {
  margin: 12px 0 4px;
}
.manage-list {
  max-height: min(57dvh, 590px);
  overflow: auto;
  overscroll-behavior: contain;
}
.manage-row {
  display: grid;
  grid-template-columns: minmax(0, 1.3fr) minmax(0, 1fr) minmax(128px, 1fr) minmax(105px, 0.7fr) 64px;
  align-items: start;
  gap: 12px;
  padding: 14px 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.manage-row label,
.manage-show {
  min-width: 0;
  display: grid;
  gap: 5px;
  color: var(--el-text-color-regular);
  font-size: 12px;
}
.manage-row small {
  color: var(--el-text-color-secondary);
  overflow-wrap: anywhere;
  font-size: 12px;
}
.manage-show {
  justify-items: center;
}
.manage-plan {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  margin-top: 16px;
}
.manage-plan a {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  min-width: 44px;
  gap: 6px;
  padding: 0 6px;
  color: var(--color-brand);
  font-weight: 600;
  text-align: center;
  text-decoration: none;
  font-size: 13px;
  border-radius: 10px;
}
.manage-plan a:is(:hover, :focus-visible) {
  background: color-mix(in srgb, var(--color-brand) 10%, transparent);
}
.manage-plan svg {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
}
@media (max-width: 760px) {
  .manage-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
    padding: 14px 1px;
  }
  .manage-name {
    grid-column: 1/-1;
  }
  .manage-plan {
    margin: 0;
    justify-content: start;
  }
  .manage-show {
    display: flex;
    align-items: center;
    justify-content: flex-end;
    min-height: 44px;
    gap: 8px;
  }
  .manage-row :deep(.el-input__wrapper),
  .manage-row :deep(.el-select__wrapper),
  .manage-find :deep(.el-input__wrapper),
  .manage-show :deep(.el-switch) {
    min-height: 44px;
    height: 44px;
  }
  .manage-plan a {
    background: color-mix(in srgb, var(--color-brand) 8%, transparent);
    padding: 0 9px;
  }
}
@media (max-height: 500px) {
  .manage-list {
    max-height: 45dvh;
  }
}
.iot-empty {
  padding: 56px 24px;
  text-align: center;
}
.iot-empty-title {
  font-size: 16px;
  font-weight: 600;
}
.iot-empty-hint {
  margin: 8px auto 18px;
  max-width: 460px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.iot-banner {
  margin-bottom: 12px;
  padding: 10px 14px;
  font-size: 13px;
  color: var(--el-color-warning);
}
.iot-count {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 400;
  color: var(--el-text-color-secondary);
}
.iot-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 12px;
  margin-bottom: 18px;
}
.iot-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px 16px;
  cursor: pointer;
  contain: layout style;
  transition: transform 0.18s ease;
}
.iot-card:hover {
  transform: translateY(-2px);
}
.iot-card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.iot-name {
  overflow: hidden;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.iot-reading {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 34px;
}
.iot-reading-col {
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
}
.iot-value {
  font-size: 26px;
  font-weight: 600;
  line-height: 1.1;
}
.iot-value.on {
  color: var(--el-color-primary);
}
.iot-unit {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.iot-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.iot-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.iot-switch {
  margin-left: auto;
}
.iot-meta {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.iot-hint {
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.iot-cfg-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.iot-dlg-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.iot-dlg-acts {
  display: flex;
  gap: 8px;
}
.hist-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}
.hist-now {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.hist-box {
  min-height: 220px;
}
.hist-axis {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.hist-svg {
  display: block;
  width: 100%;
  height: 200px;
  margin: 4px 0;
  color: var(--el-color-primary);
}

@media (max-width: 768px) {
  .iot-grid {
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  }
  .iot-value {
    font-size: 22px;
  }
}
</style>
