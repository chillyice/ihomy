<template>
  <div class="tt-scanner">
    <div class="tt-scan-buttons" :class="{ 'tt-write-buttons': code }">
      <button v-if="code && !checking && !unsupported" class="tt-btn tt-primary" :disabled="busy" @click="run('write')">
        <el-icon><Connection /></el-icon>{{ t('write') }}
      </button>
      <button v-if="!checking && !unsupported" class="tt-btn" :disabled="busy" @click="run('read')">
        <el-icon><Aim /></el-icon>{{ code ? t('verifyNow') : t('scan') }}
      </button>
      <button v-if="!code" class="tt-btn" :disabled="busy" @click="file.click()">
        <el-icon><Picture /></el-icon>{{ t('qrRead') }}
      </button>
      <slot v-if="!code" />
      <input v-if="!code" ref="file" type="file" accept="image/*" hidden @change="fromImage" />
    </div>
    <div v-if="!code" class="tt-scan-options">
      <label class="tt-forward"><input v-model="send" type="checkbox" />{{ t('sendScan') }}</label>
      <span v-if="unsupported" class="tt-muted">{{ t('noNfc') }}</span>
    </div>
    <p v-else-if="unsupported" class="tt-muted">{{ t('useQr') }}</p>
    <p v-if="status" role="status" class="tt-feedback">{{ t(status) }}</p>
    <el-dialog
      v-model="busy"
      class="dialog-sm"
      :title="t(mode === 'read' ? 'scan' : mode === 'decode' ? 'qrRead' : 'write')"
      :close-on-click-modal="false"
      :before-close="stop"
      append-to-body
    >
      <div class="tt-pulse" aria-hidden="true">
        <el-icon><Cellphone /></el-icon>
      </div>
      <p>{{ t(mode === 'read' ? 'scanHint' : mode === 'decode' ? 'loading' : 'writeHint') }}</p>
      <template #footer
        ><el-button size="large" @click="stop">{{ t('cancel') }}</el-button></template
      >
    </el-dialog>
    <el-dialog v-model="confirm" class="dialog-sm" :title="t('overwrite')" append-to-body>
      <p>{{ t(status === 'occupied' ? 'occupied' : 'checkTag') }}</p>
      <p>{{ t('overwriteWarn') }}</p>
      <template #footer>
        <el-button size="large" @click="confirm = false">{{ t('cancel') }}</el-button>
        <el-button size="large" type="danger" @click="overwriteTag">{{ t('overwrite') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { Aim, Cellphone, Connection, Picture } from '@element-plus/icons-vue'
import { availability, exchange } from './nfc'
import { readLink } from './model'
import { decodeQr } from './qr'
import { useTouchText } from './messages'
const props = defineProps({ code: String })
const router = useRouter()
const { t } = useTouchText()
const checking = ref(true)
const file = ref(null),
  send = ref(false),
  mode = ref(''),
  status = ref(''),
  busy = ref(false),
  confirm = ref(false),
  unsupported = ref(false)
let current,
  timeout,
  disposed = false
onMounted(async () => {
  const state = await availability()
  if (disposed) return
  checking.value = false
  unsupported.value = state === 'unsupported'
  if (state === 'off') status.value = 'off'
})
function overwriteTag() {
  confirm.value = false
  run('write', true)
}
function stop() {
  const job = current
  current = null
  clearTimeout(timeout)
  job?.abort()
  busy.value = false
}
onBeforeUnmount(() => {
  disposed = true
  stop()
})
function found(code) {
  if (props.code) status.value = code === props.code ? 'matched' : 'different'
  else router.push({ path: '/n/' + code, query: send.value ? { send: '1' } : {} })
}
async function run(kind, overwrite = false) {
  if (busy.value) return
  mode.value = kind
  busy.value = true
  status.value = ''
  const job = (current = new AbortController())
  timeout = setTimeout(() => {
    if (job === current) {
      stop()
      status.value = 'timeout'
    }
  }, 65000)
  const result = await exchange({ code: kind === 'write' ? props.code : null, overwrite, signal: job.signal })
  if (current !== job) return
  current = null
  clearTimeout(timeout)
  busy.value = false
  if (kind === 'read') job.abort()
  if (result.status === 'ok' && kind === 'read') found(result.code)
  else if (result.status !== 'cancelled') {
    unsupported.value = result.status === 'unsupported'
    status.value = unsupported.value ? '' : result.status
    confirm.value = ['checkTag', 'occupied'].includes(result.status) && kind === 'write' && !overwrite
  }
}
async function fromImage(e) {
  const photo = e.target.files?.[0]
  e.target.value = ''
  if (!photo || busy.value) return
  mode.value = 'decode'
  busy.value = true
  status.value = ''
  const job = (current = new AbortController())
  let code
  try {
    code = readLink(await decodeQr(photo))
  } catch {
    code = null
  }
  if (current !== job) return
  stop()
  if (code) found(code)
  else status.value = 'invalidQr'
}
</script>
