<!-- 健康数据设置(V12.88,五段重排见 V13.87):连接 → 同步 → 导入 → 导出 → 隐私与数据。
     顺序就是使用顺序:先看本机怎么连(按系统只展示本系统的方法,iOS 与 Android 互不显示对方的),
     再拿通用上报令牌,补历史走「导入」,拿数据走「导出」,最后是同意与清除。
     上报令牌只够 /health/ingest 与 /health/ping,明文只在生成时显示一次;
     敏感指标同意开关与「谁看过我的数据」同页管理,授权以服务端为准。 -->
<template>
  <div>
    <!-- ① 原生端直连，iOS 保留快捷指令与导出包入口 -->
    <div v-if="entryKind !== HEALTH_ENTRY.OTHER" class="card settings-card health-connect">
      <div class="section-label">{{ connectTitle }}</div>

      <template v-if="entryKind === HEALTH_ENTRY.ANDROID_APP">
        <div class="share-tip">{{ $t('settings.health.connectHcHint') }}</div>
        <div v-if="native.provider" class="share-tip">
          {{
            $t('settings.health.androidSource', {
              source: native.provider === 'HUAWEI_HEALTH' ? $t('settings.health.sourceHuawei') : $t('settings.health.sourceHc'),
            })
          }}
        </div>

        <template v-if="native.available">
          <div class="connect-row">
            <span class="result-label">{{ $t('settings.health.androidGroups') }}</span>
            <div class="group-chips">
              <el-tag v-for="g in groups" :key="g" size="small" :type="isGranted(g) ? 'success' : 'info'">
                {{ groupText(g) }}
              </el-tag>
            </div>
            <el-button size="small" :loading="authorizing" @click="authorize">{{ $t('settings.health.androidAuthorize') }}</el-button>
          </div>

          <div class="privacy-row">
            <div class="privacy-text">
              <div class="row-title">{{ $t('settings.health.androidAuto') }}</div>
              <div class="share-tip">{{ $t('settings.health.androidAutoHint') }}</div>
            </div>
            <el-switch v-model="autoSync" :loading="savingAuto" @change="onAutoSyncChange" />
          </div>

          <div class="health-actions">
            <el-button type="primary" :loading="syncing" @click="syncNow">{{ $t('settings.health.androidSyncNow') }}</el-button>
            <span class="result-time">{{ lastSyncText }}</span>
          </div>

          <div v-if="syncResult" class="result-row">
            <el-tag size="small" type="success">{{ $t('settings.health.accepted') }} {{ syncResult.accepted || 0 }}</el-tag>
            <el-tag size="small" type="info">{{ $t('settings.health.duplicated') }} {{ syncResult.duplicated || 0 }}</el-tag>
            <el-tag size="small" type="warning">{{ $t('settings.health.rejected') }} {{ syncResult.rejected || 0 }}</el-tag>
          </div>
        </template>
        <div v-else class="share-tip android-missing">{{ $t(unavailableKey) }}</div>
      </template>

      <div v-else-if="entryKind === HEALTH_ENTRY.ANDROID_WEB" class="connect-row">
        <span class="share-tip">{{ $t('settings.health.connectAndroidWeb') }}</span>
        <router-link to="/app">
          <el-button size="small" type="primary" plain>{{ $t('settings.health.appDownload') }}</el-button>
        </router-link>
      </div>

      <template v-else>
        <AppleHealthSync v-if="appleApp" :key="appleOwnerId" :tokens="tokens" @changed="load" />
        <div class="connect-row">
          <span class="share-tip">{{ $t('settings.health.connectAppleHint') }}</span>
          <el-button size="small" type="primary" plain @click="openShortcutImport">{{
            $t('settings.health.connectAppleAction')
          }}</el-button>
          <span class="result-time">{{ lastIngestText }}</span>
        </div>
      </template>
    </div>

    <!-- ② 同步:通用关联方式(上报令牌),iOS 快捷指令也从这里取令牌 -->
    <div class="card settings-card health-sync" v-loading="loading">
      <div class="section-label">{{ $t('settings.health.syncTitle') }}</div>
      <div class="share-tip">{{ $t('settings.health.syncHint') }}</div>

      <div class="health-endpoint">
        <span class="endpoint-label">{{ $t('settings.health.endpoint') }}</span>
        <code class="endpoint-url">{{ endpoint }}</code>
      </div>

      <div class="health-actions">
        <el-input v-model="tokenName" :placeholder="$t('settings.health.namePlaceholder')" maxlength="50" clearable class="health-name" />
        <el-button type="primary" :loading="creating" @click="createToken">{{ $t('settings.health.create') }}</el-button>
        <el-button :loading="loading" @click="load">{{ $t('common.refresh') }}</el-button>
      </div>

      <div v-if="plainToken" class="plain-box">
        <div class="plain-title">{{ $t('settings.health.tokenOnce') }}</div>
        <div class="plain-row">
          <code class="plain-token">{{ plainToken }}</code>
          <el-button size="small" type="primary" plain @click="copyPlain">{{ $t('settings.health.copy') }}</el-button>
        </div>
      </div>

      <el-table v-if="tokens.length" :data="tokens" border stripe size="small" class="health-table">
        <el-table-column prop="name" :label="$t('settings.health.tokenName')" min-width="130" show-overflow-tooltip />
        <el-table-column :label="$t('settings.health.prefix')" width="110">
          <template #default="{ row }"
            ><code>{{ row.tokenPrefix }}…</code></template
          >
        </el-table-column>
        <el-table-column :label="$t('settings.health.lastUsed')" width="150">
          <template #default="{ row }">{{ formatDateTime(row.lastUsedAt) || $t('settings.health.never') }}</template>
        </el-table-column>
        <el-table-column :label="$t('settings.health.lastIngest')" width="150">
          <template #default="{ row }">{{ formatDateTime(row.lastIngestAt) || $t('settings.health.never') }}</template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="80" fixed="right">
          <template #default="{ row }">
            <el-tooltip :content="$t('settings.health.revoke')" placement="top" :show-after="300">
              <el-button size="small" text type="danger" @click="revoke(row)"
                ><el-icon><Delete /></el-icon
              ></el-button>
            </el-tooltip>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-else :description="$t('settings.health.empty')" :image-size="70" />

      <div v-if="lastResult" class="result-row">
        <span class="result-label">{{ $t('settings.health.lastResult') }}</span>
        <el-tag size="small" type="success">{{ $t('settings.health.accepted') }} {{ lastResult.accepted || 0 }}</el-tag>
        <el-tag size="small" type="info">{{ $t('settings.health.duplicated') }} {{ lastResult.duplicated || 0 }}</el-tag>
        <el-tag size="small" type="warning">{{ $t('settings.health.rejected') }} {{ lastResult.rejected || 0 }}</el-tag>
        <el-tag size="small" type="info">{{ $t('settings.health.skipped') }} {{ lastResult.skipped || 0 }}</el-tag>
        <span class="result-time">{{ formatDateTime(lastResult.at) }}</span>
      </div>
      <div v-if="rejectedDetail.length" class="share-tip reject-tip">
        <div v-for="d in rejectedDetail" :key="`${d.index}-${d.metric}`">
          {{ $t('settings.health.rejectLine', { index: d.index + 1, metric: d.metric, reason: d.reason }) }}
        </div>
      </div>
    </div>

    <!-- ③ 导入:Apple 健康导出包 + iOS 快捷指令(仅 iOS;Android 不显示苹果通道) -->
    <HealthImport v-if="showAppleImport" ref="importRef" />

    <!-- ④ 导出:近 90 天 CSV -->
    <HealthExport />

    <!-- ⑤ 隐私与数据 -->
    <div class="card settings-card health-privacy">
      <div class="section-label">{{ $t('settings.health.privacyTitle') }}</div>

      <div class="privacy-row">
        <div class="privacy-text">
          <div class="row-title">{{ $t('settings.health.reproductive') }}</div>
          <div class="share-tip">{{ $t('settings.health.reproductiveHint') }}</div>
        </div>
        <el-switch v-model="reproductive" :loading="savingConsent" @change="onConsentChange" />
      </div>

      <div class="privacy-row">
        <div class="privacy-text">
          <div class="row-title">{{ $t('settings.health.clearTitle') }}</div>
          <div class="share-tip">{{ $t('settings.health.clearHint') }}</div>
        </div>
        <div class="clear-row">
          <el-select v-model="clearSource" class="clear-select">
            <el-option v-for="s in SOURCES" :key="s.value" :label="$t(s.labelKey)" :value="s.value" />
          </el-select>
          <el-button :loading="clearing" @click="clearData">{{ $t('settings.health.clear') }}</el-button>
        </div>
      </div>

      <div class="privacy-row">
        <div class="privacy-text">
          <div class="row-title">{{ $t('settings.health.viewLog') }}</div>
          <div class="share-tip">{{ $t('settings.health.viewLogHint') }}</div>
        </div>
        <el-button size="small" :loading="loadingViewLog" @click="loadViewLog">{{ $t('settings.health.viewLogShow') }}</el-button>
      </div>

      <el-table v-if="viewLogs.length" :data="viewLogs" border stripe size="small">
        <el-table-column :label="$t('settings.health.viewlogViewer')" min-width="110">
          <template #default="{ row }">
            {{ row.anonymous ? $t('settings.health.viewlogAnonymous') : row.viewerName || row.viewerId }}
          </template>
        </el-table-column>
        <el-table-column :label="$t('settings.health.viewlogScope')" min-width="120">
          <template #default="{ row }">{{ scopeText(row) }}</template>
        </el-table-column>
        <el-table-column :label="$t('settings.health.viewlogTime')" width="160">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
      <div v-else-if="viewLogLoaded" class="share-tip">{{ $t('settings.health.viewLogEmpty') }}</div>
    </div>
  </div>
</template>

<script setup>
import { computed, defineAsyncComponent, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete } from '@element-plus/icons-vue'
import { healthApi } from '@/api'
import { formatDateTime } from '@/utils/datetime'
import { HEALTH_ENTRY, healthEntryKind } from '@/utils/healthPlatform'
import { isIOSApp, isNativeApp, nativePlatform } from '@/utils/platform'
import { useUserStore } from '@/stores/user'
import { copyText as copyToClipboard } from '@/utils/clipboard'
import HealthImport from './HealthImport.vue'
import HealthExport from './HealthExport.vue'

const { t } = useI18n()
const AppleHealthSync = defineAsyncComponent(() => import('./AppleHealthSync.vue'))
const appleApp = isIOSApp()
const user = useUserStore()
const appleOwnerId = computed(() => (appleApp && user.isLoggedIn ? user.userInfo?.id : null))

// 入口形态决定「连接」段展示哪种方法;桌面浏览器整段不出现
const entryKind = healthEntryKind({
  isNative: isNativeApp(),
  nativePlatform: nativePlatform(),
  ua: typeof navigator === 'undefined' ? '' : navigator.userAgent,
  maxTouchPoints: typeof navigator === 'undefined' ? 0 : navigator.maxTouchPoints,
})
// 导出包与快捷指令都是苹果通道,安卓上不显示
const showAppleImport = computed(() => entryKind !== HEALTH_ENTRY.ANDROID_APP && entryKind !== HEALTH_ENTRY.ANDROID_WEB)

const connectTitle = computed(() => (entryKind === HEALTH_ENTRY.IOS ? t('settings.health.connectApple') : t('settings.health.connectHc')))

const SOURCES = [
  { value: 'SHORTCUT', labelKey: 'settings.health.sourceShortcut' },
  { value: 'HEALTH_CONNECT', labelKey: 'settings.health.sourceHealthConnect' },
  { value: 'IOS_NATIVE', labelKey: 'settings.health.sourceNative' },
]

const loading = ref(false)
const creating = ref(false)
const clearing = ref(false)
const savingConsent = ref(false)
const loadingViewLog = ref(false)
const viewLogLoaded = ref(false)

const tokenName = ref('')
const tokens = ref([])
const lastResult = ref(null)
// 明文令牌只在生成的那一次回显,刷新页面即消失(库里只有哈希)
const plainToken = ref('')

const reproductive = ref(false)
const clearSource = ref('SHORTCUT')
const viewLogs = ref([])

// 手机直连(仅 Android 壳):原生桥按需加载,Web 端不注册插件、不进首屏包
let bridgeModule = null
const native = ref({ available: false, granted: [], last: null })
const groups = ref([])
const authorizing = ref(false)
const syncing = ref(false)
const savingAuto = ref(false)
const autoSync = ref(false)
const syncResult = ref(null)

const importRef = ref(null)

const loadBridge = async () => {
  if (!bridgeModule) bridgeModule = await import('@/native/health')
  return bridgeModule
}

const isGranted = (g) => (native.value.granted || []).includes(g)

const groupText = (g) => {
  const key = {
    SLEEP: 'androidGroupSleep',
    ACTIVITY: 'androidGroupActivity',
    VITALS: 'androidGroupVitals',
    BODY: 'androidGroupBody',
  }[g]
  return key ? t(`settings.health.${key}`) : g
}

// 华为机不可用时给具体原因:NO_APPID=服务端华为开通还在审核中,NO_HEALTH_APP=没装华为运动健康
const unavailableKey = computed(() => {
  const s = native.value.huaweiStatus
  if (s === 'NO_APPID') return 'settings.health.androidNoAppid'
  if (s === 'NO_HEALTH_APP') return 'settings.health.androidNoHealthApp'
  return 'settings.health.androidUnavailable'
})

const lastSyncText = computed(() => {
  const last = native.value.last
  if (!last || !last.at) return t('settings.health.androidNeverSync')
  const when = formatDateTime(last.at)
  return last.ok
    ? `${t('settings.health.androidLastSync')} ${when}`
    : `${t('settings.health.androidLastSync')} ${when} · ${last.message || ''}`
})

/** iOS 连接卡上的「最近上报」:取最近一次上报结果的时间,没有就说还没有 */
const lastIngestText = computed(() => {
  const at = lastResult.value?.at
  if (!at) return t('settings.health.lastIngestNone')
  return t('settings.health.lastIngestAt', { time: formatDateTime(at) })
})

const openShortcutImport = () => {
  importRef.value?.openShortcut?.()
}

const loadNative = async () => {
  if (entryKind !== HEALTH_ENTRY.ANDROID_APP) return
  const m = await loadBridge()
  groups.value = m.HEALTH_GROUPS
  try {
    native.value = await m.healthNativeStatus()
  } catch (e) {
    native.value = { available: false, granted: [], last: null }
  }
  autoSync.value = !!(native.value.last && native.value.last.auto)
}

const authorize = async () => {
  authorizing.value = true
  try {
    const m = await loadBridge()
    await m.requestHealthPermissions(groups.value)
    ElMessage.success(t('settings.health.androidAuthorized'))
    await loadNative()
  } catch (e) {
    ElMessage.error(e?.message || t('common.saveFailed'))
  } finally {
    authorizing.value = false
  }
}

/** 首次会回填 90 天,之后只补上次成功点之后的窗口(原生侧决定,这里只给上限) */
const syncNow = async () => {
  syncing.value = true
  try {
    const m = await loadBridge()
    syncResult.value = await m.syncHealthNow({ days: 90 })
    ElMessage.success(t('settings.health.androidSyncDone', { accepted: syncResult.value.accepted || 0 }))
    await loadNative()
  } catch (e) {
    ElMessage.error(t('settings.health.androidSyncFailed', { message: e?.message || '' }))
  } finally {
    syncing.value = false
  }
}

const onAutoSyncChange = async (on) => {
  savingAuto.value = true
  try {
    const m = await loadBridge()
    await m.setHealthAutoSync(on)
    ElMessage.success(t(on ? 'settings.health.androidAutoOn' : 'settings.health.androidAutoOff'))
    // 开启时会新生成一把长期令牌,刷新列表让它立刻可见
    if (on) await load()
    await loadNative()
  } catch (e) {
    autoSync.value = !on
    ElMessage.error(e?.message || t('common.saveFailed'))
  } finally {
    savingAuto.value = false
  }
}

// iOS 壳的 origin 是 capacitor://localhost，快捷指令需要真实服务地址。
const endpoint = computed(
  () => new URL(`${(import.meta.env.VITE_API_BASE || '/api').replace(/\/$/, '')}/health/ingest`, window.location.href).href,
)

const rejectedDetail = computed(() => {
  const list = lastResult.value?.rejectedDetail
  return Array.isArray(list) ? list.slice(0, 5) : []
})

const scopeText = (row) => {
  const key = {
    SHARE: 'viewlogScopeShare',
    OVERVIEW: 'viewlogScopeOverview',
    SLEEP: 'viewlogScopeSleep',
    METRIC: 'viewlogScopeMetric',
    EXPORT: 'viewlogScopeExport',
  }[row.scope]
  const base = key ? t(`settings.health.${key}`) : row.scope
  return row.metric ? `${base} · ${row.metric}` : base
}

const load = async () => {
  const ownerId = appleOwnerId.value
  loading.value = true
  try {
    const data = await healthApi.tokens()
    if (ownerId !== appleOwnerId.value) return
    tokens.value = data?.tokens || []
    lastResult.value = data?.lastResult || null
  } finally {
    loading.value = false
  }
}

const loadConsent = async () => {
  const ownerId = appleOwnerId.value
  try {
    const data = await healthApi.consent()
    if (ownerId !== appleOwnerId.value) return
    reproductive.value = !!data?.reproductive
  } catch (e) {
    /* 读不到就按默认关处理,不阻塞其它卡片 */
  }
}

const createToken = async () => {
  const ownerId = appleOwnerId.value
  creating.value = true
  try {
    const data = await healthApi.createToken(tokenName.value ? { name: tokenName.value } : {})
    if (ownerId !== appleOwnerId.value) return
    plainToken.value = data?.token || ''
    tokenName.value = ''
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('common.saveFailed'))
  } finally {
    creating.value = false
  }
}

/** 复制统一入口:成功后提示;共用 utils/clipboard(内嵌壳/局域网 http 下 clipboard 不可用) */
const copyText = async (text) => {
  const ok = await copyToClipboard(text)
  if (ok) ElMessage.success(t('settings.health.copied'))
  else ElMessage.warning(t('settings.health.copyFailed'))
}

const copyPlain = () => copyText(plainToken.value)

const revoke = async (row) => {
  await ElMessageBox.confirm(t('settings.health.revokeConfirm', { name: row.name }), t('common.tip'), { type: 'warning' })
  try {
    await healthApi.revokeToken(row.id)
    if (plainToken.value && row.tokenPrefix && plainToken.value.startsWith(row.tokenPrefix)) plainToken.value = ''
    ElMessage.success(t('settings.health.revoked'))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('common.saveFailed'))
  }
}

/** 关掉开关时问一次「是否一并清除已采集数据」,取消=仅关闭、保留历史 */
const onConsentChange = async (on) => {
  savingConsent.value = true
  try {
    let clearData = false
    if (!on) {
      try {
        await ElMessageBox.confirm(t('settings.health.clearConsentConfirm'), t('common.tip'), {
          type: 'warning',
          confirmButtonText: t('settings.health.clearConsentYes'),
          cancelButtonText: t('settings.health.clearConsentNo'),
        })
        clearData = true
      } catch (e) {
        clearData = false
      }
    }
    await healthApi.saveConsent({ reproductive: on, clearData })
    reproductive.value = on
    ElMessage.success(t('settings.health.consentSaved'))
  } catch (e) {
    reproductive.value = !on
    ElMessage.error(e?.message || t('common.saveFailed'))
  } finally {
    savingConsent.value = false
  }
}

const clearData = async () => {
  await ElMessageBox.confirm(t('settings.health.clearConfirm'), t('common.tip'), { type: 'warning' })
  clearing.value = true
  try {
    const data = await healthApi.clearData(clearSource.value)
    ElMessage.success(t('settings.health.cleared', { count: (data?.samples || 0) + (data?.sleeps || 0) }))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('common.saveFailed'))
  } finally {
    clearing.value = false
  }
}

const loadViewLog = async () => {
  const ownerId = appleOwnerId.value
  loadingViewLog.value = true
  try {
    const data = await healthApi.viewLog(30)
    if (ownerId !== appleOwnerId.value) return
    viewLogs.value = Array.isArray(data) ? data : []
    viewLogLoaded.value = true
  } catch (e) {
    ElMessage.error(e?.message || t('common.saveFailed'))
  } finally {
    loadingViewLog.value = false
  }
}

watch(
  appleOwnerId,
  (ownerId) => {
    tokens.value = []
    lastResult.value = null
    tokenName.value = ''
    plainToken.value = ''
    viewLogs.value = []
    viewLogLoaded.value = false
    reproductive.value = false
    if (ownerId) {
      load()
      loadConsent()
    }
  },
  { flush: 'sync' },
)

onMounted(() => {
  load()
  loadConsent()
  loadNative()
})
</script>

<style scoped>
.health-sync {
  margin-top: 16px;
}
.connect-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
}
.android-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 12px 0;
}
.group-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.android-missing {
  margin-top: 10px;
}
.health-endpoint {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 12px 0;
}
.endpoint-label {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.endpoint-url {
  font-size: 12.5px;
  padding: 4px 8px;
  border-radius: 8px;
  background: var(--color-bg-2);
  word-break: break-all;
}
.health-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.health-name {
  width: 220px;
}
.plain-box {
  margin-top: 12px;
  padding: 12px;
  border-radius: 10px;
  border: 1px solid var(--el-color-success-light-5);
  background: var(--el-color-success-light-9);
}
.plain-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
}
.plain-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
.plain-token {
  flex: 1;
  min-width: 200px;
  font-size: 12.5px;
  word-break: break-all;
}
.health-table {
  margin-top: 12px;
}
.result-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
}
.result-label {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.result-time {
  font-size: 12.5px;
  color: var(--color-text-secondary);
}
.reject-tip {
  margin-top: 6px;
}
.privacy-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 10px 0;
}
.privacy-text {
  min-width: 0;
}
.row-title {
  font-size: 13.5px;
}
.clear-row {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-shrink: 0;
}
.clear-select {
  width: 160px;
}
.health-privacy {
  margin-top: 16px;
}
@media (max-width: 640px) {
  .health-name,
  .clear-select {
    width: 100%;
  }
  .health-actions {
    flex-direction: column;
    align-items: stretch;
  }
  .privacy-row {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
