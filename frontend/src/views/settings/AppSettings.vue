<!-- 手机客户端设置(仅壳内可见):按「更新 / 游戏缓存 / 提醒 / 备份与安全 / 设备」分区。
     文案只讲用户能做什么,机制细节留在代码注释里。 -->
<template>
  <div v-if="isStore" class="card settings-card">
    <div class="section-label">{{ $t('appSettings.aboutTitle') }}</div>
    <div class="opt-meta">{{ $t('appSettings.currentVersion', { version: appVersion }) }}</div>
  </div>
  <!-- 应用与更新 -->
  <div v-else class="card settings-card">
    <div class="section-label">{{ $t('appSettings.section.update') }}</div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.aboutTitle') }}</div>
        <div class="opt-meta">
          {{ $t('appSettings.currentVersion', { version: appVersion }) }} ·
          {{ $t('appSettings.pageVersion', { version: pageVersion }) }}
        </div>
        <div class="opt-desc" role="status" aria-live="polite">{{ updateStatusText }}</div>
      </div>
      <el-button type="primary" plain :loading="updateBusy" :disabled="updateBusy" @click="onUpdateButton">
        {{ updateButtonText }}
      </el-button>
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.wifiUpdateTitle') }}</div>
        <div class="opt-desc">{{ isIOS ? $t('appSettings.wifiUpdateDescIos') : $t('appSettings.wifiUpdateDesc') }}</div>
      </div>
      <el-switch v-model="autoUpdate" :aria-label="$t('appSettings.wifiUpdateTitle')" @change="onAutoUpdateChange" />
    </div>
  </div>

  <GameCacheSettings />

  <!-- 提醒 -->
  <div class="card settings-card">
    <div class="section-label">{{ $t('appSettings.section.remind') }}</div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.unreadNotifyTitle') }}</div>
        <div class="opt-desc">{{ isIOS ? $t('appSettings.unreadNotifyDescIos') : $t('appSettings.unreadNotifyDesc') }}</div>
      </div>
      <el-switch v-model="unreadNotify" @change="onUnreadNotifyChange" />
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.dailyWeatherTitle') }}</div>
        <div class="opt-desc">{{ $t('appSettings.dailyWeatherDesc') }}</div>
        <div class="opt-extra">
          <el-time-select
            v-model="dailyWeatherTime"
            start="00:00"
            step="00:30"
            end="23:30"
            :disabled="!dailyWeather"
            :placeholder="$t('appSettings.dailyWeatherTimePlaceholder')"
            @change="onDailyWeatherTimeChange"
          />
          <el-button link :disabled="!dailyWeather" @click="onWeatherPreview">{{ $t('appSettings.dailyWeatherPreview') }}</el-button>
        </div>
      </div>
      <el-switch v-model="dailyWeather" @change="onDailyWeatherChange" />
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">
          {{ $t('appSettings.calendarTitle') }}
          <el-tag size="small" :type="status.granted ? 'success' : 'info'">
            {{ status.granted ? $t('appSettings.calendarGranted') : $t('appSettings.calendarNotGranted') }}
          </el-tag>
        </div>
        <div class="opt-desc">{{ $t('appSettings.calendarDesc') }}</div>
        <div class="opt-meta">
          {{ $t('appSettings.calendarCount', { n: status.count }) }} · {{ $t('appSettings.calendarLast') }}：{{ lastText }}
        </div>
        <div class="opt-extra">
          <el-button type="primary" plain :loading="busy" @click="onExport">{{ $t('appSettings.calendarExport') }}</el-button>
          <el-button :disabled="busy || !status.count" @click="onClear">{{ $t('appSettings.calendarClear') }}</el-button>
          <el-button link :disabled="busy" @click="load">{{ $t('appSettings.refresh') }}</el-button>
        </div>
      </div>
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.deviceCalendarTitle') }}</div>
        <div class="opt-desc">{{ $t('appSettings.deviceCalendarDesc') }}</div>
      </div>
      <el-switch v-model="deviceCalendar" @change="onDeviceCalendarChange" />
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.notifySettingsTitle') }}</div>
        <div class="opt-desc">{{ isIOS ? $t('appSettings.notifySettingsDescIos') : $t('appSettings.notifySettingsDesc') }}</div>
        <div class="opt-meta">{{ isIOS ? $t('appSettings.notifySettingsChannelsIos') : $t('appSettings.notifySettingsChannels') }}</div>
        <div class="opt-extra">
          <el-button @click="onOpenNotificationSettings">{{ $t('appSettings.notifySettingsOpen') }}</el-button>
        </div>
      </div>
    </div>
  </div>

  <!-- 备份与安全 -->
  <div class="card settings-card">
    <div class="section-label">{{ $t('appSettings.section.backup') }}</div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">
          {{ $t('appSettings.photoBackupTitle') }}
          <el-tag size="small" type="info">{{ $t('appSettings.photoBackupPending', { n: backupPending }) }}</el-tag>
        </div>
        <div class="opt-desc">{{ $t('appSettings.photoBackupDesc') }}</div>
        <div class="opt-desc">{{ $t('appSettings.photoBackupPartialHint') }}</div>
        <div class="opt-extra">
          <span class="opt-sub">
            <el-switch v-model="backupWifi" size="small" @change="onBackupWifiChange" />
            {{ $t('appSettings.photoBackupWifi') }}
          </span>
          <span class="opt-sub">
            <el-switch v-model="backupCharge" size="small" @change="onBackupChargeChange" />
            {{ $t('appSettings.photoBackupCharge') }}
          </span>
        </div>
        <div class="opt-meta">{{ $t('appSettings.photoBackupLast') }}：{{ backupLastText }}</div>
        <div v-if="pbState.running" class="opt-meta">
          {{ $t('appSettings.photoBackupRunning', { done: pbState.scanned }) }}
        </div>
        <div class="opt-extra">
          <el-button type="primary" plain :loading="pbState.running" @click="onBackupNow">
            {{ $t('appSettings.photoBackupNow') }}
          </el-button>
          <el-button :disabled="pbState.running || backupBusy" @click="onBackupFull">
            {{ $t('appSettings.photoBackupFull') }}
          </el-button>
          <el-button :disabled="pbState.running" @click="openFolderDialog">{{ $t('appSettings.photoBackupFolders') }}</el-button>
          <el-tag v-if="excludeFolders.length" size="small" type="info">
            {{ $t('appSettings.photoBackupFoldersExcluded', { n: excludeFolders.length }) }}
          </el-tag>
          <el-button v-if="pbState.running" @click="onBackupStop">{{ $t('appSettings.photoBackupStop') }}</el-button>
          <el-button link :disabled="pbState.running" @click="loadPhotoBackup">{{ $t('appSettings.refresh') }}</el-button>
        </div>
      </div>
      <el-switch v-model="backupOn" :disabled="backupBusy" @change="onBackupToggle" />
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">
          {{ $t('appSettings.vaultLockTitle') }}
          <el-tag size="small" :type="bioAvailable ? 'success' : 'info'">
            {{ bioAvailable ? $t('appSettings.vaultLockOn') : $t('appSettings.vaultLockNoHardware') }}
          </el-tag>
        </div>
        <div class="opt-desc">{{ $t('appSettings.vaultLockDesc') }}</div>
      </div>
      <el-switch v-model="vaultLock" :disabled="!bioAvailable" @change="onVaultLockChange" />
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">
          {{ $t('appSettings.appLockTitle') }}
          <el-tag size="small" :type="bioAvailable ? 'success' : 'info'">
            {{ bioAvailable ? $t('appSettings.vaultLockOn') : $t('appSettings.vaultLockNoHardware') }}
          </el-tag>
        </div>
        <div class="opt-desc">{{ $t('appSettings.appLockDesc') }}</div>
      </div>
      <el-switch v-model="appLockOn" :disabled="!bioAvailable" @change="onAppLockChange" />
    </div>
  </div>

  <!-- 设备与诊断 -->
  <div class="card settings-card">
    <div class="section-label">{{ $t('appSettings.section.device') }}</div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.hapticsTitle') }}</div>
        <div class="opt-desc">{{ $t('appSettings.hapticsDesc') }}</div>
      </div>
      <el-switch v-model="hapticsOn" @change="onHapticsChange" />
    </div>

    <div class="opt">
      <div class="opt-main">
        <div class="opt-title">{{ $t('appSettings.diagnosticsTitle') }}</div>
        <div class="opt-desc">{{ $t('appSettings.diagnosticsDesc') }}</div>
        <div class="opt-meta">
          <el-tag size="small" :type="diag.crashes ? 'warning' : 'info'">
            {{ $t('appSettings.diagnosticsCrashes', { n: diag.crashes }) }}
          </el-tag>
          <el-tag size="small" :type="diag.errors ? 'warning' : 'info'">
            {{ $t('appSettings.diagnosticsErrors', { n: diag.errors }) }}
          </el-tag>
        </div>
        <div class="opt-extra">
          <el-button
            type="primary"
            plain
            :loading="diagBusy"
            :disabled="diagBusy || (!diag.crashes && !diag.errors)"
            @click="onExportDiagnostics"
          >
            {{ $t('appSettings.diagnosticsExport') }}
          </el-button>
          <el-button :disabled="diagBusy || (!diag.crashes && !diag.errors)" @click="onClearDiagnostics">
            {{ $t('appSettings.diagnosticsClear') }}
          </el-button>
          <el-button link :disabled="diagBusy" @click="loadDiagnostics">{{ $t('appSettings.refresh') }}</el-button>
        </div>
      </div>
    </div>
  </div>

  <!-- 不同步的手机相册目录:勾选=跳过,不勾=全部备份 -->
  <el-dialog v-model="folderDialog.visible" :title="$t('appSettings.photoBackupFolders')" width="440px" append-to-body>
    <div v-loading="folderDialog.loading">
      <p class="opt-desc folder-hint">{{ $t('appSettings.photoBackupFoldersHint') }}</p>
      <el-checkbox-group v-if="folderDialog.folders.length" v-model="folderDialog.selected" class="folder-list">
        <el-checkbox v-for="f in folderDialog.folders" :key="f.id" :value="f.id" class="folder-item">
          <span class="folder-name">{{ f.name }}</span>
          <span class="folder-count">{{ $t('album.photoCount', { n: f.count }) }}</span>
        </el-checkbox>
      </el-checkbox-group>
      <el-empty v-else :description="folderDialog.error || $t('appSettings.photoBackupFoldersEmpty')" :image-size="60" />
    </div>
    <template #footer>
      <el-button @click="folderDialog.visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="folderDialog.loading" @click="saveFolderDialog">{{ $t('common.save') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, defineAsyncComponent, onMounted, reactive, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getWebVersion, isIOSApp } from '@/utils/platform'
import { haptic, hapticsEnabled, setHapticsEnabled } from '@/utils/haptics'

const GameCacheSettings = defineAsyncComponent(() => import('./GameCacheSettings.vue'))
const { t } = useI18n()
/** 页面资源共用同一更新通道，原生安装包分别检查 APK 和 IPA。 */
const isStore = import.meta.env.IHOMY_IOS_STORE
const isIOS = isIOSApp()

const status = ref({ granted: false, count: 0, last: null })
const busy = ref(false)
/** 客户端版本:先给构建期版本号,进页后再取安装包 versionName 覆盖 */
const appVersion = ref(getWebVersion())
const pageVersion = getWebVersion()
const webUpdater = shallowRef(null)
const updateModule = shallowRef(null)
const web = computed(() => webUpdater.value?.webUpdateState)
const uc = computed(() => updateModule.value?.updateCenterState)
/** 保险箱指纹门:本机是否具备可用指纹/人脸 + 开关状态 */
const bioAvailable = ref(false)
const vaultLock = ref(false)
/** 诊断信息:崩溃份数 + 前端错误条数 */
const diag = ref({ crashes: 0, errors: 0 })
const diagBusy = ref(false)
/** 后台未读提醒(默认开,事实源在原生 WidgetPrefs) */
const unreadNotify = ref(true)
/** 每日天气(默认开):开关与时刻都存在原生,时刻按 HH:mm 展示 */
const dailyWeather = ref(true)
const dailyWeatherTime = ref('07:30')
/** 应用锁(默认关;本机无生物识别时禁用) */
const appLockOn = ref(false)
/** 触觉反馈(默认开):只影响语义动作的轻震,跟随系统触感开关 */
const hapticsOn = ref(hapticsEnabled())
/** 系统日历读取(默认关):开启后日程页会合并手机日历里的事项(只读) */
const deviceCalendar = ref(false)

// 相册自动备份:开关与进度都在 native/photoBackup 里,这里只做界面与回填
const backupOn = ref(false)
const backupWifi = ref(true)
const backupCharge = ref(false)
const backupPending = ref(0)
const backupBusy = ref(false)
const backupLast = ref({ at: 0, created: 0 })
// 不同步的相册目录(空 = 全部备份);目录清单在对话框打开时向原生要
const excludeFolders = ref([])
const folderDialog = reactive({ visible: false, loading: false, folders: [], selected: [], error: '' })
const pbState = ref({ running: false, scanned: 0, created: 0, skipped: 0, failed: 0, phase: 'idle' })

const backupModule = () => import('@/native/photoBackup')

/** 授权引导按平台给系统设置的路径(iOS 在「设置 → ihomy」里) */
const permissionGuideText = computed(() => (isIOS ? t('appSettings.permissionGuideIos') : t('appSettings.permissionGuide')))

const backupLastText = computed(() => {
  const last = backupLast.value || pbState.value
  const at = last && last.at ? last.at : 0
  if (!at) return t('appSettings.photoBackupNever')
  const d = new Date(at)
  const pad = (n) => String(n).padStart(2, '0')
  const time = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
  return t('appSettings.photoBackupLastValue', { time, n: last.created || 0 })
})

// 原生模块动态引入:Capacitor 运行时只在壳内用到,不进首屏包
const native = () => import('@/native/calendarExport')

const lastText = computed(() => {
  const last = status.value.last
  if (!last) return t('appSettings.calendarNever')
  const d = new Date(last.at)
  const pad = (n) => String(n).padStart(2, '0')
  const time = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
  return t('appSettings.calendarLastValue', { time, n: last.inserted || 0 })
})

async function load() {
  try {
    const m = await native()
    status.value = await m.calendarStatus()
    deviceCalendar.value = m.deviceCalendarEnabled()
  } catch (e) {
    console.warn('[appSettings] 读取日历状态失败', e)
  }
}

// 系统日历读取:开启时先要读权限,被拒就回到关闭(不静默假装成功)
async function onDeviceCalendarChange(v) {
  try {
    const m = await native()
    if (v) {
      const ok = await m.requestCalendarPermission().catch(() => false)
      if (!ok) {
        deviceCalendar.value = false
        ElMessage.warning(t('appSettings.deviceCalendarDenied'))
        return
      }
    }
    m.setDeviceCalendarEnabled(!!v)
    ElMessage.success(t('appSettings.deviceCalendarSaved'))
  } catch (e) {
    console.warn('[appSettings] 设置系统日历读取失败', e)
    deviceCalendar.value = false
  }
}

async function onExport() {
  busy.value = true
  try {
    const m = await native()
    const out = await m.exportToCalendar()
    ElMessage.success(t('appSettings.exportOk', { n: out.inserted || 0 }))
    if (out.truncated) ElMessage.warning(t('appSettings.exportTruncated'))
    await load()
  } catch (e) {
    if (String(e && e.message) === 'permission') {
      ElMessageBox.alert(permissionGuideText.value, t('appSettings.permissionTitle'), { type: 'warning' })
    } else if (String(e && e.message) === 'guest') {
      ElMessage.warning(t('appSettings.guestOnly'))
    } else {
      console.warn('[appSettings] 导出日历失败', e)
      ElMessage.error(t('appSettings.fail'))
    }
  } finally {
    busy.value = false
  }
}

async function onClear() {
  busy.value = true
  try {
    const m = await native()
    const out = await m.clearCalendar()
    ElMessage.success(t('appSettings.clearOk', { n: out.removed || 0 }))
    await load()
  } catch (e) {
    if (String(e && e.message) === 'permission') {
      ElMessageBox.alert(permissionGuideText.value, t('appSettings.permissionTitle'), { type: 'warning' })
    } else {
      console.warn('[appSettings] 清空日历失败', e)
      ElMessage.error(t('appSettings.fail'))
    }
  } finally {
    busy.value = false
  }
}

// 指纹门开关:读写都在 native/biometric 里,这里只做界面与状态回填
const bio = () => import('@/native/biometric')

async function loadBiometric() {
  try {
    const m = await bio()
    const st = await m.biometricStatus()
    bioAvailable.value = !!(st && st.available)
    vaultLock.value = bioAvailable.value && m.vaultLockEnabled()
    // 本机指纹被移除/关闭(录入被删)时顺手关掉开关,否则下次进保险箱会被挡在锁屏且验不过
    if (!bioAvailable.value && m.vaultLockEnabled()) m.setVaultLockEnabled(false)
  } catch (e) {
    bioAvailable.value = false
    vaultLock.value = false
  }
}

function onVaultLockChange(v) {
  bio().then((m) => m.setVaultLockEnabled(!!v))
}

// 应用锁:开关存 localStorage;本机无可用指纹/被移除时自动关闭,避免永久锁死
const appLockModule = () => import('@/native/appLock')

async function loadAppLock() {
  try {
    const m = await appLockModule()
    appLockOn.value = bioAvailable.value && m.appLockEnabled()
    if (!bioAvailable.value && m.appLockEnabled()) m.setAppLockEnabled(false)
  } catch (e) {
    appLockOn.value = false
  }
}

function onAppLockChange(v) {
  appLockModule().then((m) => m.setAppLockEnabled(!!v))
}

// 触觉反馈:开关只存本机;打开时立刻震一下,让用户知道手感是什么
function onHapticsChange(v) {
  setHapticsEnabled(!!v)
  if (v) haptic('tap')
}

// 后台未读提醒:开关状态存在原生(Worker 直接读),这里只做界面回填
const widgetNative = () => import('@/native/widgets')

/** Wi-Fi 自动下载更新(默认开):热更与安装包共用这个开关,原生排期/自动安装按同名偏好执行 */
const autoUpdate = ref(true)
const updaterNative = () => (import.meta.env.IHOMY_IOS_STORE ? null : import('@/native/updater'))

async function loadAutoUpdate() {
  if (import.meta.env.IHOMY_IOS_STORE) return
  try {
    if (isIOS) {
      const m = await import('@/native/iosUpdate')
      autoUpdate.value = m.iosAutoCheckEnabled()
    } else {
      const m = await updaterNative()
      const st = await m.getAutoUpdate()
      autoUpdate.value = !!st.enabled
    }
    webUpdater.value?.setWebAutoUpdate(autoUpdate.value)
  } catch (e) {
    autoUpdate.value = !isIOS
  }
}

async function onAutoUpdateChange(v) {
  if (import.meta.env.IHOMY_IOS_STORE) return
  const enabled = !!v
  try {
    if (isIOS) {
      const m = await import('@/native/iosUpdate')
      m.setIosAutoCheck(enabled)
    } else {
      const m = await updaterNative()
      await m.setAutoUpdate(enabled)
    }
    webUpdater.value?.setWebAutoUpdate(enabled)
    if (enabled && updateModule.value) {
      if (isIOS) updateModule.value.onAppReady?.()
      else updateModule.value.autoCheckUpdate({ force: true })
    }
  } catch (e) {
    autoUpdate.value = !enabled
    ElMessage.error(t('appSettings.fail'))
  }
}

async function loadUnreadNotify() {
  try {
    const m = await widgetNative()
    unreadNotify.value = await m.getUnreadNotifyEnabled()
  } catch (e) {
    unreadNotify.value = true
  }
}

async function onUnreadNotifyChange(v) {
  // 开关是前台服务与 WorkManager 兜底共用的唯一事实源:先落偏好,再同步服务
  const m = await import('@/native/live')
  await m.setBackgroundLiveEnabled(!!v)
  if (!v) return
  // 打开时顺手要一次通知权限:13+ 没这个权限前台服务仍在跑,但通知不会出现
  try {
    const { LocalNotifications } = await import('@capacitor/local-notifications')
    const perm = await LocalNotifications.checkPermissions()
    if (perm.display !== 'granted') {
      const req = await LocalNotifications.requestPermissions()
      if (req.display !== 'granted') ElMessage.warning(t('appSettings.unreadNotifyDenied'))
    }
  } catch (e) {
    // 权限询问失败不改变开关本身,系统设置里仍可手动补
    console.warn('[appSettings] 通知权限询问失败', e)
  }
}

const DEFAULT_WEATHER_MINUTE = 7 * 60 + 30

/** 原生存分钟数(0–1439),界面用 HH:mm;非法值回落到 07:30 */
function minuteToTime(minute) {
  const m = Number.isFinite(minute) && minute >= 0 && minute < 1440 ? minute : DEFAULT_WEATHER_MINUTE
  const hh = String(Math.floor(m / 60)).padStart(2, '0')
  const mm = String(m % 60).padStart(2, '0')
  return `${hh}:${mm}`
}

function timeToMinute(time) {
  const [hh, mm] = String(time || '')
    .split(':')
    .map(Number)
  if (!Number.isFinite(hh) || !Number.isFinite(mm)) return DEFAULT_WEATHER_MINUTE
  return hh * 60 + mm
}

async function loadDailyWeather() {
  try {
    const m = await widgetNative()
    const st = await m.getDailyWeather()
    dailyWeather.value = !!st.enabled
    dailyWeatherTime.value = minuteToTime(st.minute)
  } catch (e) {
    dailyWeather.value = true
    dailyWeatherTime.value = minuteToTime(DEFAULT_WEATHER_MINUTE)
  }
}

async function onDailyWeatherChange(v) {
  const m = await widgetNative()
  await m.setDailyWeatherEnabled(!!v)
  if (!v) return
  // 打开开关顺手要一次通知权限:否则第二天早上什么都不会出现,用户会以为坏了
  try {
    const { LocalNotifications } = await import('@capacitor/local-notifications')
    const perm = await LocalNotifications.checkPermissions()
    if (perm.display !== 'granted') {
      const req = await LocalNotifications.requestPermissions()
      if (req.display !== 'granted') ElMessage.warning(t('appSettings.dailyWeatherPreviewDenied'))
    }
  } catch (e) {
    // 权限询问失败不改变开关本身,系统设置里仍可手动补
    console.warn('[appSettings] 通知权限询问失败', e)
  }
}

function onDailyWeatherTimeChange(v) {
  if (!v) return
  widgetNative().then((m) => m.setDailyWeatherMinute(timeToMinute(v)))
}

// 系统通知设置:直达本 App 的通知页,4 条通道的开关交给系统管理(不重建通道)
async function onOpenNotificationSettings() {
  try {
    const m = await widgetNative()
    await m.openNotificationSettings()
  } catch (e) {
    console.warn('[appSettings] 打开系统通知设置失败', e)
    ElMessage.error(t('appSettings.fail'))
  }
}

async function onWeatherPreview() {
  try {
    const m = await widgetNative()
    await m.previewDailyWeather()
    ElMessage.success(t('appSettings.dailyWeatherPreviewSent'))
  } catch (e) {
    const msg = String(e && e.message)
    if (msg.includes('permission')) ElMessage.warning(t('appSettings.dailyWeatherPreviewDenied'))
    else if (msg.includes('network')) ElMessage.warning(t('appSettings.dailyWeatherPreviewOffline'))
    else ElMessage.error(t('appSettings.fail'))
  }
}

// 相册自动备份:所有状态都在原生模块里,这里只回填与触发
async function loadPhotoBackup() {
  try {
    const m = await backupModule()
    pbState.value = m.photoBackupState
    backupOn.value = m.photoBackupEnabled()
    backupWifi.value = m.wifiOnlyEnabled()
    backupCharge.value = m.chargeOnlyEnabled()
    backupLast.value = m.photoBackupLast()
    excludeFolders.value = m.excludedPhotoFolders()
    backupPending.value = await m.photoBackupPending()
  } catch (e) {
    console.warn('[appSettings] 读取备份状态失败', e)
  }
}

function onBackupToggle(v) {
  backupModule().then((m) => {
    m.setPhotoBackupEnabled(!!v)
    backupOn.value = !!v
    if (v) {
      // 开启当场会尝试一次:成功后把待备份数刷掉
      setTimeout(loadPhotoBackup, 1200)
    }
  })
}

function onBackupWifiChange(v) {
  backupModule().then((m) => m.setWifiOnly(!!v))
}

function onBackupChargeChange(v) {
  backupModule().then((m) => m.setChargeOnly(!!v))
}

function backupResultMessage(out) {
  const o = out || {}
  if (o.reason === 'permission')
    ElMessageBox.alert(t('appSettings.photoBackupPermission'), t('appSettings.photoBackupTitle'), { type: 'warning' })
  else if (o.reason === 'network') ElMessage.warning(t('appSettings.photoBackupNoNetwork'))
  else if (o.reason === 'charging') ElMessage.warning(t('appSettings.photoBackupNoCharge'))
  else if (o.reason === 'error') ElMessage.error(t('appSettings.photoBackupFailed', { created: pbState.value.created || 0 }))
  else if (o.reason) return
  else if (pbState.value.phase === 'stopped') ElMessage.info(t('appSettings.photoBackupStopped', { created: o.created || 0 }))
  else ElMessage.success(t('appSettings.photoBackupDone', { created: o.created || 0, skipped: o.skipped || 0 }))
}

async function onBackupNow() {
  backupBusy.value = true
  try {
    const m = await backupModule()
    const out = await m.runPhotoBackup()
    backupResultMessage(out)
  } catch (e) {
    console.warn('[appSettings] 备份失败', e)
    ElMessage.error(t('appSettings.photoBackupFailed', { created: 0 }))
  } finally {
    backupBusy.value = false
    await loadPhotoBackup()
  }
}

async function onBackupFull() {
  try {
    await ElMessageBox.confirm(t('appSettings.photoBackupFullConfirm'), t('appSettings.photoBackupTitle'), {
      type: 'warning',
      confirmButtonText: t('appSettings.photoBackupFull'),
      cancelButtonText: t('common.cancel'),
    })
  } catch (e) {
    return
  }
  backupBusy.value = true
  try {
    const m = await backupModule()
    const out = await m.runPhotoBackup({ full: true })
    backupResultMessage(out)
  } catch (e) {
    console.warn('[appSettings] 全量备份失败', e)
    ElMessage.error(t('appSettings.photoBackupFailed', { created: 0 }))
  } finally {
    backupBusy.value = false
    await loadPhotoBackup()
  }
}

function onBackupStop() {
  backupModule().then((m) => m.stopPhotoBackup())
}

// ---- 不同步的相册目录 ----
async function openFolderDialog() {
  folderDialog.visible = true
  folderDialog.loading = true
  folderDialog.selected = [...excludeFolders.value]
  folderDialog.error = ''
  try {
    const m = await backupModule()
    folderDialog.folders = await m.photoBackupFolders()
    if (!folderDialog.folders.length) folderDialog.error = t('appSettings.photoBackupFoldersEmpty')
  } catch (e) {
    folderDialog.folders = []
    folderDialog.error =
      e && e.code === 'permission'
        ? t('appSettings.photoBackupFoldersPermission')
        : e && e.code === 'native'
          ? t('appSettings.photoBackupFoldersNative')
          : t('appSettings.photoBackupFoldersEmpty')
  } finally {
    folderDialog.loading = false
  }
}

async function saveFolderDialog() {
  try {
    const m = await backupModule()
    m.setExcludedPhotoFolders(folderDialog.selected)
    excludeFolders.value = [...folderDialog.selected]
    folderDialog.visible = false
    // 待备份数按新目录口径重算
    backupPending.value = await m.photoBackupPending()
    ElMessage.success(t('common.saved'))
  } catch (e) {
    ElMessage.error(t('common.saveFailed'))
  }
}

// 诊断信息:只读摘要;导出走系统分享,清空会删掉原生里的崩溃与错误文件
const diagModule = () => import('@/native/diagnostics')

async function loadDiagnostics() {
  try {
    const m = await diagModule()
    diag.value = await m.diagnosticsSummary()
  } catch (e) {
    diag.value = { crashes: 0, errors: 0 }
  }
}

async function onExportDiagnostics() {
  diagBusy.value = true
  try {
    const m = await diagModule()
    await m.exportDiagnostics()
  } catch (e) {
    console.warn('[appSettings] 导出诊断信息失败', e)
    ElMessage.error(t('appSettings.diagnosticsFail'))
  } finally {
    diagBusy.value = false
    loadDiagnostics()
  }
}

async function onClearDiagnostics() {
  try {
    await ElMessageBox.confirm(t('appSettings.diagnosticsClearConfirm'), t('appSettings.diagnosticsTitle'), {
      type: 'warning',
      confirmButtonText: t('appSettings.diagnosticsClear'),
      cancelButtonText: t('common.cancel'),
    })
  } catch (e) {
    return
  }
  diagBusy.value = true
  try {
    const m = await diagModule()
    const removed = await m.clearDiagnostics()
    ElMessage.success(t('appSettings.diagnosticsClearOk', { n: removed }))
  } catch (e) {
    console.warn('[appSettings] 清空诊断信息失败', e)
    ElMessage.error(t('appSettings.diagnosticsFail'))
  } finally {
    diagBusy.value = false
    loadDiagnostics()
  }
}

/** 原生版本来自安装包，页面版本来自实际加载的资源。 */
async function loadVersion() {
  try {
    const m = await import('@/native/version')
    const raw = await m.getAppVersion()
    appVersion.value = /^\d+\.\d+$/.test(raw) ? 'V' + raw : raw
  } catch (e) {
    /* 保留构建期版本号 */
  }
}

const canDownloadUpdate = computed(() => {
  const target = uc.value?.target
  return !!target && target.kind !== 'none' && target.kind !== 'pending'
})

const updateButtonText = computed(() => (canDownloadUpdate.value ? t('appSettings.downloadUpdate') : t('appSettings.checkUpdate')))

const updateBusy = computed(() => !!(uc.value?.checking || uc.value?.downloading || web.value?.checking || web.value?.downloading))

const updateStatusText = computed(() => {
  if (web.value?.downloading) return t('appSettings.pageDownloading')
  if (web.value?.pendingVersion) return t('appSettings.pagePending', { version: web.value.pendingVersion })
  if (web.value?.failedVersion) return t('appSettings.pageRollback', { version: web.value.failedVersion })
  const state = uc.value
  if (state?.phase === 'available' && state.target) {
    const target = state.target
    if (target.kind === 'web' || target.kind === 'legacy-web') {
      return t('appSettings.updateFoundWeb', { version: target.version })
    }
    if (target.kind === 'apk') return t('appSettings.updateFoundApk', { version: target.version })
    if (target.kind === 'ios') return t('appSettings.updateFoundIos', { version: target.version })
  }
  if (state?.phase === 'downloaded') return t('appSettings.updateDownloaded')
  if (state?.phase === 'latest') return t('appSettings.updateLatest')
  if (state?.phase === 'error') {
    const issue = state.issue || web.value?.issue || 'check'
    if (['check', 'manifest', 'verification', 'archive', 'download'].includes(issue)) {
      return t(`appSettings.pageIssue.${issue}`)
    }
    return t('appUpdate.checkFailed')
  }
  return isIOS ? t('appSettings.updateDescIos') : t('appSettings.updateDesc')
})

/** 同一个按钮:先检查,发现新内容后变成「下载更新」,点击按热更优先下载。 */
async function onUpdateButton() {
  if (import.meta.env.IHOMY_IOS_STORE || !updateModule.value) return
  const m = updateModule.value
  const state = m.updateCenterState
  const target = state.target
  if (target && target.kind !== 'none' && target.kind !== 'pending') {
    const kind = target.kind
    const ok = await m.downloadUpdate()
    if (!ok) {
      if (kind !== 'ios') ElMessage.warning(t('appSettings.pageFailed'))
      return
    }
    if (state.phase === 'downloaded' && state.target) {
      ElMessage.success(t('appSettings.pagePending', { version: state.target.version }))
    } else if (state.phase === 'error') {
      ElMessage.warning(t('appSettings.pageFailed'))
    }
    await loadVersion()
    return
  }
  const result = await m.checkForUpdate()
  if (!result) {
    ElMessage.warning(t('appUpdate.checkFailed'))
    return
  }
  if (result.kind === 'none') ElMessage.success(t('appSettings.updateLatest'))
  else if (result.kind === 'pending') ElMessage.success(t('appSettings.pagePending', { version: result.version }))
  else if (result.kind === 'web' || result.kind === 'legacy-web') {
    ElMessage.info(t('appSettings.updateFoundWeb', { version: result.version }))
  } else if (result.kind === 'apk') ElMessage.info(t('appSettings.updateFoundApk', { version: result.version }))
  else if (result.kind === 'ios') ElMessage.info(t('appSettings.updateFoundIos', { version: result.version }))
  await loadVersion()
}

async function loadUpdateModules() {
  if (import.meta.env.IHOMY_IOS_STORE) return
  try {
    const [w, u] = await Promise.all([import('@/native/webUpdate'), import('@/native/updateCenter')])
    webUpdater.value = w
    updateModule.value = u
  } catch (e) {
    console.warn('[appSettings] 加载更新模块失败', e)
  }
}

onMounted(async () => {
  load()
  loadVersion()
  if (!import.meta.env.IHOMY_IOS_STORE) loadUpdateModules().then(loadAutoUpdate)
  loadDiagnostics()
  loadUnreadNotify()
  loadDailyWeather()
  loadPhotoBackup()
  await loadBiometric()
  await loadAppLock()
})
</script>

<style scoped>
.settings-card {
  margin-bottom: 16px;
  background: var(--color-card);
}
/* 不同步目录选择:一行一个目录,名称与张数分开对齐 */
.folder-hint {
  margin: 0 0 10px;
}
.folder-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-height: 320px;
  overflow-y: auto;
}
.folder-item {
  width: 100%;
  margin-right: 0;
  height: auto;
  padding: 6px 0;
}
.folder-item :deep(.el-checkbox__label) {
  display: flex;
  justify-content: space-between;
  width: 100%;
  gap: 12px;
}
.folder-count {
  font-size: 12px;
  color: var(--color-text-secondary);
}
/* 一行一项:左侧标题/说明,右侧开关;动作按钮排在说明下 */
.opt {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 12px 0;
}
.opt-main {
  flex: 1;
  min-width: 0;
}
.opt-title {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 14.5px;
  font-weight: 500;
  color: var(--color-text);
  line-height: 1.5;
}
.opt-desc {
  margin-top: 2px;
  font-size: 12.5px;
  color: var(--color-text-secondary);
  line-height: 1.5;
}
.opt-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 6px;
  font-size: 12.5px;
  color: var(--color-text-secondary);
}
.opt-extra {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 10px;
}
.opt-sub {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--color-text-secondary);
}
/* 开关固定在右侧,不被长说明挤扁 */
.opt :deep(.el-switch) {
  flex-shrink: 0;
}
@media (max-width: 768px) {
  .opt-extra :deep(.el-button) {
    margin-left: 0;
  }
}
</style>
