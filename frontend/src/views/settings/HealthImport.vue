<!-- 健康数据导入(设置 → 健康数据 → 导入)。两种「补历史」的做法放在同一张卡里:
     ① 导出包:iPhone「健康」导出的 导出.zip / export.xml 一次性灌进来,多年的历史也能导;
     ② 快捷指令:iOS 专属的自动上报(不装 App 的无奈之法),默认收起,只在 iOS 上出现。
     解析与归一全在浏览器里做(utils/health/appleHealthImport.js),只走既有的上报通道,
     数据落登录者本人,家庭成员照旧看不到。通用关联方式(上报令牌)在上面的「同步」卡。 -->
<template>
  <div ref="rootRef" class="card settings-card health-import" :data-import-phase="phase" :aria-busy="busy">
    <div class="section-label">{{ $t(standalone ? 'device.healthImportTitle' : 'settings.health.importTitle') }}</div>
    <p class="import-hint">{{ $t('device.healthImportLocal', { name: accountName }) }}</p>

    <div class="import-row">
      <el-button type="primary" :disabled="busy || !owner" @click="fileInput?.click()">
        <el-icon><UploadFilled /></el-icon>
        <span>{{ $t('settings.health.importPick') }}</span>
      </el-button>
      <span v-if="fileName" class="import-file">{{ fileName }}</span>
      <input :key="owner" ref="fileInput" type="file" accept=".zip,.xml" hidden @change="onFile" />
    </div>

    <el-alert v-if="fileError" :title="fileError" type="error" show-icon :closable="false" />
    <div v-if="phase === 'parse'" class="import-progress" role="status">
      <el-progress :percentage="parsePercent" :stroke-width="8" :show-text="false" />
      <span class="import-note">{{ $t('settings.health.importParsing') }}</span>
      <el-button text @click="reset">{{ $t('common.cancel') }}</el-button>
    </div>

    <template v-if="plan">
      <div class="result-row">
        <el-tag size="small" type="info">{{ $t('settings.health.importRange', { from: plan.from, to: plan.to }) }}</el-tag>
        <el-tag size="small" type="success">{{ $t('settings.health.importSamples', { count: plan.sampleRows }) }}</el-tag>
        <el-tag v-if="plan.sleepRows" size="small" type="success">{{
          $t('settings.health.importSleeps', { count: plan.sleepRows })
        }}</el-tag>
        <el-tag v-if="plan.workoutRows" size="small" type="success">{{
          $t('settings.health.importWorkouts', { count: plan.workoutRows })
        }}</el-tag>
      </div>
      <p v-if="!result" class="import-hint">{{ $t('settings.health.importPlanHint') }}</p>
    </template>

    <div v-if="phase === 'send'" class="import-progress" role="status">
      <el-progress :percentage="sendPercent" :stroke-width="8" :show-text="false" />
      <span class="import-note">{{ $t('settings.health.importSending', { done: sent, total }) }}</span>
    </div>

    <div v-if="result" class="result-row" role="status">
      <span class="result-label">{{ $t(result.failed ? 'settings.health.importResult' : 'settings.health.importCompleted') }}</span>
      <el-tag size="small" type="success">{{ $t('settings.health.accepted') }} {{ result.accepted }}</el-tag>
      <el-tag size="small" type="info">{{ $t('settings.health.duplicated') }} {{ result.duplicated }}</el-tag>
      <el-tag size="small" type="warning">{{ $t('settings.health.rejected') }} {{ result.rejected }}</el-tag>
      <el-tag size="small" type="info">{{ $t('settings.health.skipped') }} {{ result.skipped }}</el-tag>
      <el-tag v-if="result.failed" size="small" :type="result.paused ? 'warning' : 'danger'">{{
        $t('device.healthRemaining', { count: result.failed })
      }}</el-tag>
    </div>
    <el-alert v-if="result?.message" :type="result.paused ? 'info' : 'error'" :title="result.message" show-icon :closable="false" />

    <div class="import-row">
      <el-button v-if="plan && !result" type="primary" :loading="phase === 'send'" @click="startImport">{{
        $t('settings.health.importStart')
      }}</el-button>
      <el-button v-if="plan && !result && phase !== 'send'" @click="reset">{{ $t('common.cancel') }}</el-button>
      <el-button v-if="phase === 'send' && sent + 1 < total" :disabled="stopping" @click="stopping = true">{{
        $t(stopping ? 'device.healthStopping' : 'device.healthStop')
      }}</el-button>
      <el-button v-if="result?.failed" type="primary" :loading="phase === 'send'" @click="startImport">{{ $t('common.retry') }}</el-button>
      <el-button v-if="result?.failed" @click="reset">{{ $t('common.cancel') }}</el-button>
      <router-link v-if="result && !isHostedPage" to="/health">
        <el-button :type="result.failed ? 'default' : 'primary'">{{ $t('settings.health.importToReport') }}</el-button>
      </router-link>
    </div>

    <!-- 第二种办法:快捷指令自动上报(仅 iOS;默认收起,桌面看不到) -->
    <template v-if="showShortcut">
      <div class="import-divider" />
      <button type="button" class="method-toggle" @click="shortcutOpen = !shortcutOpen">
        <span class="row-title">{{ $t('settings.health.importShortcutTitle') }}</span>
        <el-icon class="toggle-icon" :class="{ open: shortcutOpen }"><ArrowDown /></el-icon>
      </button>
      <div class="shortcut-import-row">
        <el-button type="primary" tag="a" :href="shortcutFileUrl" target="_blank" rel="noopener noreferrer">
          <el-icon><Download /></el-icon>
          <span>{{ $t('settings.health.tplFileImport') }}</span>
        </el-button>
        <el-button plain @click="copyText(shortcutFileUrl)">{{ $t('settings.health.tplCopyLink') }}</el-button>
        <router-link class="tpl-more" to="/help#health">{{ $t('settings.health.tplMore') }}</router-link>
      </div>

      <p class="shortcut-hint">{{ $t('settings.health.importShortcutHint') }}</p>
      <div v-show="shortcutOpen" class="method-body">
        <ol class="tpl-steps">
          <li>{{ $t('settings.health.tplStep1') }}</li>
          <li>{{ $t('settings.health.tplStep2') }}</li>
          <li>{{ $t('settings.health.tplStep3') }}</li>
          <li>{{ $t('settings.health.tplStep4') }}</li>
        </ol>

        <div class="tpl-body">
          <div class="tpl-body-head">
            <span class="tpl-body-label">{{ $t('settings.health.tplBodyLabel') }}</span>
            <el-button size="small" type="primary" plain @click="copyText(TPL_BODY)">{{ $t('settings.health.copy') }}</el-button>
          </div>
          <pre class="tpl-code">{{ TPL_BODY }}</pre>
          <div class="share-tip">{{ $t('settings.health.tplBodyNote') }}</div>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, ref, shallowRef, watch, onBeforeUnmount, onMounted } from 'vue'
import { useUserStore } from '@/stores/user'
import { isHostedPage } from '@/native/hostSession'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { ArrowDown, Download, UploadFilled } from '@element-plus/icons-vue'
import { healthApi } from '@/api'
import { SERVER_ORIGIN } from '@/utils/assetUrl'
import { copyText as copyToClipboard } from '@/utils/clipboard'
import { HEALTH_ENTRY, healthEntryKind } from '@/utils/healthPlatform'
import { isNativeApp, nativePlatform } from '@/utils/platform'
import { SHORTCUT_BODY } from '@/utils/healthShortcut'
import {
  IMPORT_PROVIDER,
  buildImportPlan,
  createCollector,
  feedChunk,
  sleepPayload,
  streamExportText,
} from '@/utils/health/appleHealthImport'

defineProps({ standalone: Boolean })
const { t } = useI18n()
const user = useUserStore()
const owner = computed(() => (user.isLoggedIn && user.userInfo?.id ? [user.userInfo.id, user.userInfo.familyId].join(':') : ''))
const accountName = computed(() => user.userInfo?.nickname || user.userInfo?.username || t('settings.cat.profile'))

// 快捷指令只有 iPhone 用得上;iPad/桌面不显示,免得整段步骤白占屏
const entryKind = healthEntryKind({
  isNative: isNativeApp(),
  nativePlatform: nativePlatform(),
  ua: typeof navigator === 'undefined' ? '' : navigator.userAgent,
  maxTouchPoints: typeof navigator === 'undefined' ? 0 : navigator.maxTouchPoints,
})
const showShortcut = computed(() => !isHostedPage && entryKind === HEALTH_ENTRY.IOS)

// 请求体示例与帮助页共用(utils/healthShortcut.js),这里有复制按钮直接取用
const TPL_BODY = SHORTCUT_BODY

// iOS 可从「文件」打开已签名的 .shortcut。原生壳内应下载服务端文件。
const shortcutFileUrl = computed(() => {
  const origin = SERVER_ORIGIN || (typeof window === 'undefined' ? '' : window.location.origin)
  return `${origin}/shortcuts/ihomy-health.shortcut`
})

// zip 解不开时给的具体说法(不同浏览器/压缩方式分开讲,别只丢一句「失败」)
const ZIP_HINTS = {
  ZIP_NO_EOCD: 'importErrZip',
  ZIP_NO_XML: 'importErrZipXml',
  ZIP_UNSUPPORTED: 'importErrZipType',
  ZIP_NO_INFLATE: 'importErrZipBrowser',
}

const rootRef = ref(null)
const fileInput = ref(null)
const fileError = ref('')
const fileName = ref('')
const phase = ref('idle') // idle | parse | plan | send
const parsePercent = ref(0)
const sendPercent = ref(0)
const sent = ref(0)
const total = ref(0)
const plan = shallowRef(null)
const stopping = ref(false)
let operation = null
const active = (op) => op && op === operation && !op.signal.aborted && !!owner.value
const result = ref(null)
const shortcutOpen = ref(false)
// 上传进度与累计结果:失败后重试从断点继续,已送达的批次不重发;换文件时由 reset 清空
let batchCursor = 0
let batchAcc = null

const busy = computed(() => phase.value === 'parse' || phase.value === 'send')

/** 本机时区偏移 +08:00:导出包里的时间自带偏移,这里只是兜底(存疑时间用它) */
const tzOffset = () => {
  const min = -new Date().getTimezoneOffset()
  const abs = Math.abs(min)
  const p = (n) => String(n).padStart(2, '0')
  return `${min < 0 ? '-' : '+'}${p(Math.floor(abs / 60))}:${p(abs % 60)}`
}

const errorText = (err) => {
  const key = ZIP_HINTS[err?.message]
  return key ? t(`settings.health.${key}`) : t('settings.health.importErrGeneric', { message: err?.message || '' })
}

/** 复制统一入口:成功后提示;共用 utils/clipboard(内嵌壳/局域网 http 下 clipboard 不可用) */
const copyText = async (text) => {
  const ok = await copyToClipboard(text)
  if (ok) ElMessage.success(t('settings.health.copied'))
  else ElMessage.warning(t('settings.health.copyFailed'))
}

const reset = () => {
  operation?.abort()
  operation = null
  stopping.value = false
  phase.value = 'idle'
  plan.value = null
  result.value = null
  fileName.value = ''
  fileError.value = ''
  parsePercent.value = 0
  sendPercent.value = 0
  sent.value = 0
  total.value = 0
  batchCursor = 0
  batchAcc = null
}

// 已选文件和剩余批次不跟随切家、账户切换或关闭导入窗口。
watch(owner, reset, { flush: 'sync' })
onMounted(() => {
  window.addEventListener('pagehide', reset)
  window.addEventListener('ihomy-close-health-import', reset)
})
onBeforeUnmount(() => {
  reset()
  window.removeEventListener('pagehide', reset)
  window.removeEventListener('ihomy-close-health-import', reset)
})

/** 选文件后先只解析,把「要导多少」摆给用户看,再让他点开始 */
const onFile = async (e) => {
  const file = e.target?.files?.[0]
  // 清掉 value:同一份文件改完再选一次也能触发 change
  if (e.target) e.target.value = ''
  if (!file || busy.value || !owner.value || e.target !== fileInput.value) return
  reset()
  if (!/\.(zip|xml)$/i.test(file.name)) {
    fileError.value = t('settings.health.importNoFile')
    return
  }
  const op = new AbortController()
  operation = op
  fileName.value = file.name
  phase.value = 'parse'
  try {
    const collector = createCollector()
    const stream = streamExportText(file, {
      signal: op.signal,
      onProgress: (p) => {
        if (!active(op)) return
        parsePercent.value = Math.min(99, Math.round(p * 100))
      },
    })
    let end = ''
    for await (const text of stream) {
      if (!active(op)) return
      feedChunk(collector, text)
      end = (end + text).trimEnd().slice(-48)
    }
    if (!active(op)) return
    if (!/<\/HealthData\s*>$/.test(end)) {
      reset()
      fileError.value = t('device.healthIncomplete')
      return
    }
    parsePercent.value = 100
    const built = buildImportPlan(collector)
    if (!built) {
      reset()
      fileError.value = t('settings.health.importEmpty')
      return
    }
    plan.value = built
    phase.value = 'plan'
  } catch (err) {
    if (!active(op)) return
    reset()
    fileError.value = errorText(err)
  }
}

/** 按顺序取出第 index 个请求体:样本 → 睡眠 → 训练,与解析阶段的批次顺序一致 */
const requestBodyAt = (p, index) => {
  const sampleCount = p.sampleBatches.length
  const sleepCount = p.sleepBatches.length
  if (index < sampleCount) return { samples: p.sampleBatches[index] }
  if (index < sampleCount + sleepCount) return { sleep: sleepPayload(p.sleepBatches[index - sampleCount]) }
  return { workouts: p.workoutBatches[index - sampleCount - sleepCount] }
}

const startImport = async () => {
  const op = operation
  if (!plan.value || busy.value || !active(op)) return
  stopping.value = false
  if (!batchAcc) batchAcc = { accepted: 0, duplicated: 0, rejected: 0, skipped: 0, failed: 0, message: '' }
  const acc = batchAcc
  acc.paused = false

  phase.value = 'send'
  total.value = plan.value.requests
  sent.value = batchCursor
  sendPercent.value = total.value ? Math.round((sent.value / total.value) * 100) : 0
  result.value = null
  try {
    while (batchCursor < total.value) {
      if (!active(op)) return
      if (stopping.value) {
        acc.failed = total.value - batchCursor
        acc.paused = true
        acc.message = t('device.healthStopped')
        return
      }
      const data = await healthApi.ingest(
        {
          provider: IMPORT_PROVIDER,
          timezone: tzOffset(),
          ...requestBodyAt(plan.value, batchCursor),
        },
        { signal: op.signal, isBackgroundRead: () => true },
      )
      if (!active(op)) return
      acc.accepted += data?.accepted || 0
      acc.duplicated += data?.duplicated || 0
      acc.rejected += data?.rejected || 0
      acc.skipped += data?.skipped || 0
      batchCursor += 1
      sent.value = batchCursor
      sendPercent.value = Math.round((batchCursor / total.value) * 100)
    }
    acc.failed = 0
    acc.message = ''
  } catch (err) {
    if (!active(op)) return
    // 中途断了也算一次结果:已受理的批次不会回滚,点重试从断点继续剩余批次
    acc.failed = Math.max(1, total.value - batchCursor)
    acc.message = t('settings.health.importInterrupted', { message: err?.message || t('common.failed') })
  } finally {
    if (active(op)) {
      result.value = { ...acc }
      stopping.value = false
      phase.value = 'idle'
    }
  }
}

/** 「连接 Apple 健康」那边的主按钮:滚到这张卡并把快捷指令那段展开 */
const openShortcut = () => {
  if (!showShortcut.value) return
  shortcutOpen.value = true
  rootRef.value?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
}

defineExpose({ openShortcut })
</script>

<style scoped>
.health-import {
  margin-top: 16px;
}
.import-hint,
.reject-tip {
  margin: 10px 0;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.result-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  margin: 10px 0;
}
.result-row :deep(.el-tag) {
  max-width: 100%;
  height: auto;
  min-height: 24px;
  white-space: normal;
  overflow-wrap: anywhere;
}
.result-label {
  font-size: 13px;
}
.import-row :deep(.el-button + .el-button) {
  margin-left: 0;
}
.import-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 12px 0;
}
.import-file {
  font-size: 12.5px;
  color: var(--color-text-secondary);
  word-break: break-all;
}
.import-progress {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 8px 0 12px;
}
.import-progress :deep(.el-progress) {
  flex: 1;
}
.import-note {
  flex-shrink: 0;
  font-size: 12.5px;
  color: var(--color-text-secondary);
}
.import-divider {
  margin: 16px 0 12px;
  border-top: 1px solid var(--color-border);
}
.method-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 0;
  border: none;
  background: none;
  color: inherit;
  cursor: pointer;
}
.toggle-icon {
  font-size: 12px;
  color: var(--color-text-secondary);
  transition: transform 0.2s;
}
.toggle-icon.open {
  transform: rotate(180deg);
}
.shortcut-hint {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.shortcut-import-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  margin-top: 8px;
}
.method-body {
  margin-top: 6px;
}
.tpl-more {
  margin-left: 6px;
  color: var(--color-primary);
  white-space: nowrap;
}
.tpl-steps {
  margin: 10px 0 0;
  padding-left: 20px;
  font-size: 13px;
  line-height: 1.9;
  color: var(--color-text-primary);
}
.tpl-body {
  margin-top: 12px;
}
.tpl-body-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
}
.tpl-body-label {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.tpl-code {
  margin: 0 0 6px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--color-border);
  background: var(--color-bg-2);
  font-size: 12px;
  line-height: 1.6;
  white-space: pre;
  overflow-x: auto;
}
@media (max-width: 640px) {
  .import-progress {
    flex-wrap: wrap;
  }
  .import-progress :deep(.el-progress) {
    flex-basis: 100%;
  }
  .import-row :deep(.el-button) {
    min-height: 44px;
  }
  .import-row a .el-button {
    width: 100%;
  }
  .import-row {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
