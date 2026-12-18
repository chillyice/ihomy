<template>
  <div class="apple-sync" :aria-busy="!!action">
    <div v-if="action === 'init'" class="hint">{{ $t('common.loading') }}</div>
    <template v-else>
      <template v-if="state.available">
        <div class="hint">{{ $t('settings.health.appleScope') }}</div>
        <div class="actions">
          <el-button :type="last.requested ? 'default' : 'primary'" :loading="action === 'access'" :disabled="!!action" @click="authorize">
            {{ $t('settings.health.appleAccess') }}
          </el-button>
          <el-button type="primary" :loading="action === 'sync' || !!last.syncing" :disabled="!!action || !last.requested" @click="syncNow">
            {{ $t('settings.health.appleSync') }}
          </el-button>
        </div>
        <div v-if="last.requested" class="hint">{{ $t('settings.health.appleManage') }}</div>
      </template>
      <div v-else class="hint">{{ $t(errorKey(state.status || 'UNAVAILABLE')) }}</div>

      <div v-if="state.available || last.auto" class="auto">
        <div>
          <div class="label">{{ $t('settings.health.appleAuto') }}</div>
          <div class="hint">{{ $t('settings.health.appleAutoHint') }}</div>
        </div>
        <el-switch
          :model-value="!!last.auto"
          :aria-label="$t('settings.health.appleAuto')"
          :loading="action === 'auto'"
          :disabled="!!action || (!last.auto && (!state.available || !last.requested))"
          @change="toggleAuto"
        />
      </div>

      <div class="hint" role="status" aria-live="polite">
        <template v-if="last.at">
          <div>{{ $t('settings.health.appleLast', { time: formatDateTime(last.at) }) }}</div>
          <div v-if="last.requests && last.accepted != null" class="summary">
            <el-tag type="success" size="small">{{ $t('settings.health.accepted') }} {{ last.accepted || 0 }}</el-tag>
            <el-tag type="info" size="small">{{ $t('settings.health.duplicated') }} {{ last.duplicated || 0 }}</el-tag>
            <el-tag v-if="last.rejected" type="warning" size="small">{{ $t('settings.health.rejected') }} {{ last.rejected }}</el-tag>
            <el-tag v-if="last.skipped" type="info" size="small">{{ $t('settings.health.skipped') }} {{ last.skipped }}</el-tag>
          </div>
          <div v-else-if="last.ok && !last.failedCount">{{ $t('settings.health.appleEmpty') }}</div>
          <div v-if="last.failedCount">{{ $t('settings.health.applePartial', { count: last.failedCount }) }}</div>
        </template>
        <div v-if="issue" class="issue">{{ $t(errorKey(issue)) }}</div>
        <div v-else-if="state.available && last.message" class="issue">{{ $t(errorKey(last.message)) }}</div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { formatDateTime } from '@/utils/datetime'
import {
  appleHealthStatus,
  disableAppleHealthAuto,
  enableAppleHealthAuto,
  requestAppleHealthAccess,
  syncAppleHealthNow,
} from '@/native/appleHealth'

const props = defineProps({ tokens: { type: Array, required: true } })
const emit = defineEmits(['changed'])
const { t } = useI18n()
const state = ref({})
const last = computed(() => state.value.last || {})
const action = ref('init')
const issue = ref('')

// 仅展示约定的错误类型，不把系统日志或网络原文带到界面上。
const errors = {
  MISSING_ENTITLEMENT: 'settings.health.appleSigning',
  UNSUPPORTED: 'settings.health.appleUnsupported',
  UNAVAILABLE: 'settings.health.appleUnavailable',
  AUTH_REQUIRED: 'settings.health.appleAuthRequired',
  LOGIN_REQUIRED: 'settings.health.appleLogin',
  BUSY: 'settings.health.appleBusy',
  NETWORK: 'settings.health.appleNetwork',
  REVOKE_FAILED: 'settings.health.appleRevokeFailed',
}
const errorKey = (code) => (typeof errors[code] === 'string' ? errors[code] : 'settings.health.appleFailed')

// 开启自动同步或回到前台时，原生可能刚开始查询。只在任务运行时继续刷新本机摘要。
let refreshTimer
let generation = 0
let disposed = false
async function reload(checkStart = false) {
  const revision = ++generation
  clearTimeout(refreshTimer)
  try {
    const next = await appleHealthStatus()
    if (disposed || generation !== revision) return
    const id = next.last?.tokenId
    // 直接从令牌列表吊销时，也清除本机排期和钥匙串。
    if (next.last?.auto && id && props.tokens.some((row) => row.revoked && String(row.id) === id)) {
      await disableAppleHealthAuto(id)
      next.last.auto = false
    }
    if (disposed || generation !== revision) return
    state.value = next
    if (next.last?.syncing || (checkStart && next.last?.auto)) refreshTimer = setTimeout(refresh, 2000)
  } catch (error) {
    if (disposed || generation !== revision) return
    state.value = { available: false, status: error?.message === 'LOGIN_REQUIRED' ? 'LOGIN_REQUIRED' : 'UNAVAILABLE' }
  }
}

async function run(kind, task) {
  if (action.value) return
  generation++
  clearTimeout(refreshTimer)
  action.value = kind
  issue.value = ''
  let result
  try {
    result = await task()
  } catch (error) {
    issue.value = errors[error?.code] ? error.code : errors[error?.message] ? error.message : 'SYNC_FAILED'
  } finally {
    if (!disposed) {
      await reload(kind === 'auto')
      action.value = ''
      if (kind === 'auto' || result?.requests) emit('changed')
    }
  }
}

const authorize = () => run('access', requestAppleHealthAccess)
const syncNow = () => run('sync', syncAppleHealthNow)
const toggleAuto = (on) => run('auto', () => (on ? enableAppleHealthAuto(t('settings.health.appleToken')) : disableAppleHealthAuto()))

function refresh() {
  if (!action.value && !document.hidden) reload()
}

function refreshAuto() {
  if (!action.value && !document.hidden) reload(true)
}

watch(() => props.tokens, refreshAuto)
onMounted(async () => {
  document.addEventListener('visibilitychange', refreshAuto)
  await reload(true)
  action.value = ''
})
onUnmounted(() => {
  disposed = true
  clearTimeout(refreshTimer)
  document.removeEventListener('visibilitychange', refreshAuto)
})
</script>

<style scoped>
.apple-sync {
  display: grid;
  gap: 12px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.actions,
.summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.actions .el-button {
  margin: 0;
}
.hint {
  font-size: 13px;
  line-height: 1.65;
  color: var(--color-text-secondary);
}
.hint:empty {
  display: none;
}
.auto {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.label {
  font-size: 14px;
  margin-bottom: 3px;
}
.summary {
  margin-top: 6px;
}
.issue {
  color: var(--el-color-danger);
}
</style>
