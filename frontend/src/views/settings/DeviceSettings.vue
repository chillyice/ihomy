<template>
  <div class="device-panel">
    <section class="card settings-card">
      <div class="device-row">
        <h2 class="section-label">{{ t('device.access') }}</h2>
        <el-button text :loading="busy" @click="refresh">{{ t('device.refresh') }}</el-button>
      </div>
      <p class="desktop-hint hint">{{ t('device.intro') }}</p>
      <div v-for="name in permissions" :key="name" class="device-row">
        <span class="device-title">{{ t('device.' + name) }}</span>
        <el-tag round :type="tone(status[name])">{{ t('device.' + (status[name] || 'unknown')) }}</el-tag>
        <el-button text type="primary" :aria-label="t('device.' + name) + ' · ' + action(name)" @click="manage(name)">{{
          action(name)
        }}</el-button>
      </div>
      <p class="desktop-hint hint">{{ t('device.healthHint') }}</p>
    </section>
    <section class="card settings-card" aria-live="polite">
      <h2 class="section-label">{{ t('device.diagnostics') }}</h2>
      <p class="hint">{{ ios ? 'iOS' : 'Android' }} · ihomy {{ status.version || '—' }} ({{ status.build || '—' }})</p>
      <div v-for="name in ios ? ['widget', 'live'] : ['widget']" :key="name" class="device-row">
        <span class="device-title">{{ t('device.' + name) }}</span
        ><el-tag round :type="tone(status[name])">{{ t('device.' + (status[name] || 'unknown')) }}</el-tag>
      </div>
      <p v-if="status.reason" class="hint">{{ t('device.' + status.reason) }}</p>
    </section>
    <section class="card settings-card">
      <h2 class="section-label">{{ t('device.readability') }}</h2>
      <div v-for="key in ['motion', 'larger']" :key="key" class="device-row">
        <span class="device-title">{{ t('device.' + key) }}</span
        ><el-switch v-model="prefs[key]" :aria-label="t('device.' + key)" @change="change(key)" />
      </div>
    </section>
  </div>
</template>
<script setup>
import { onMounted, onBeforeUnmount, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { LocalNotifications } from '@capacitor/local-notifications'
import { isIOSApp } from '@/utils/platform'
import { applyReading, deviceBridge, inspectDevice } from '@/native/device'
const { t } = useI18n(),
  router = useRouter(),
  ios = isIOSApp()
const permissions = ['camera', 'microphone', 'photos', 'notifications', 'calendar', 'health', 'biometric']
const status = ref({}),
  busy = ref(false)
const prefs = reactive(Object.fromEntries(['motion', 'larger'].map((k) => [k, localStorage.getItem('ihomy:' + k) === '1'])))
function change(k) {
  localStorage.setItem('ihomy:' + k, prefs[k] ? '1' : '0')
  applyReading()
}
const tone = (value) => (['granted', 'available'].includes(value) ? 'success' : value === 'limited' ? 'warning' : 'info')
const action = (name) =>
  t(
    name === 'health'
      ? 'device.manage'
      : name === 'notifications' && status.value.notifications === 'prompt'
        ? 'device.ask'
        : 'device.settings',
  )
async function manage(name) {
  try {
    if (name === 'health') return router.push({ path: '/settings', query: { tab: 'health' } })
    if (name === 'notifications' && status.value.notifications === 'prompt') {
      await LocalNotifications.requestPermissions()
      return refresh()
    }
    await deviceBridge.openSettings()
  } catch {
    ElMessage.warning(t('device.unavailable'))
  }
}
async function refresh() {
  if (busy.value || document.hidden) return
  busy.value = true
  try {
    status.value = await inspectDevice()
  } finally {
    busy.value = false
  }
}
onMounted(() => {
  refresh()
  document.addEventListener('visibilitychange', refresh)
})
onBeforeUnmount(() => document.removeEventListener('visibilitychange', refresh))
</script>
<style scoped>
.device-panel {
  display: grid;
  gap: 16px;
}
.settings-card {
  padding: 18px 20px;
  min-width: 0;
}
.device-row {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 52px;
  flex-wrap: wrap;
}
.device-row + .device-row {
  border-top: 1px solid var(--el-border-color-lighter);
}
.device-title,
.section-label {
  flex: 1;
  margin: 0;
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 0.94em;
  line-height: 1.7;
  margin: 6px 0;
}
</style>
