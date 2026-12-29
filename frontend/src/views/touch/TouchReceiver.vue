<template>
  <router-link class="tt-link" to="/touch">‹ {{ t('back') }}</router-link>
  <section class="card tt-notice tt-receive">
    <el-icon class="tt-empty-icon"><Monitor /></el-icon>
    <template v-if="incoming">
      <h1>{{ t('received') }}</h1>
      <div class="tt-row">
        <button class="tt-btn tt-primary" @click="accept">{{ t('accept') }}</button>
        <button class="tt-btn" @click="incoming = null">{{ t('dismiss') }}</button>
      </div>
    </template>
    <template v-else-if="channel">
      <h1>{{ t('ready') }}</h1>
      <strong>{{ name }} · {{ channel.id.slice(-4) }}</strong>
      <p>{{ t('receiving') }}</p>
      <button class="tt-btn" @click="stop">{{ t('stop') }}</button>
    </template>
    <template v-else>
      <h1>{{ t('receive') }}</h1>
      <p>{{ t('receivePrompt') }}</p>
      <form class="tt-stack" @submit.prevent="start">
        <label>{{ t('receiverName') }}<el-input v-model="name" maxlength="32" size="large" :aria-label="t('receiverName')" /></label>
        <button class="tt-btn tt-primary" :disabled="starting || !name.trim()">{{ t('start') }}</button>
      </form>
      <p v-if="error" role="status">{{ t('expired') }}</p>
    </template>
  </section>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { Monitor } from '@element-plus/icons-vue'
import { useRouter } from 'vue-router'
import { touchApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useTouchText } from './messages'
import { validCode } from './model'
const { t } = useTouchText(),
  router = useRouter()
const familyId = useUserStore().userInfo.familyId
const name = ref(t(window.innerWidth >= 700 ? 'tablet' : 'phone')),
  channel = ref(null),
  incoming = ref(null),
  starting = ref(false),
  error = ref(false)
let timer,
  epoch = 0
async function start() {
  if (starting.value || !name.value.trim()) return
  const n = ++epoch
  starting.value = true
  error.value = false
  try {
    const lease = { ...(await touchApi.start(familyId, name.value.trim())), familyId }
    if (n !== epoch) {
      touchApi.stop(lease).catch(() => {})
      return
    }
    channel.value = lease
    timer = setTimeout(() => poll(n), 1500)
  } catch {
    if (n === epoch) error.value = true
  } finally {
    starting.value = false
  }
}
async function poll(n) {
  if (n !== epoch || !channel.value) return
  try {
    const item = await touchApi.poll(channel.value)
    if (n !== epoch) return
    if (validCode(item?.code)) {
      incoming.value = item
      stop()
    } else timer = setTimeout(() => poll(n), 3500)
  } catch {
    if (n === epoch) {
      error.value = true
      stop()
    }
  }
}
function stop() {
  epoch++
  clearTimeout(timer)
  const lease = channel.value
  channel.value = null
  if (lease) touchApi.stop(lease).catch(() => {})
}
function visibility() {
  if (document.hidden) stop()
}
function accept() {
  const item = incoming.value
  router.replace({ path: '/n/' + item.code, query: { v: String(item.revision) } })
}
onMounted(() => document.addEventListener('visibilitychange', visibility))
onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange', visibility)
  stop()
})
</script>
