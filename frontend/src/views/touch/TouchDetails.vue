<template>
  <div class="tt-head tt-detail-top">
    <router-link class="tt-link" to="/touch">‹ {{ t('home') }}</router-link>
    <span v-if="card" class="tt-pill" :class="{ paused: !card.enabled }">{{
      t(card.enabled ? 'active' : card.targets.length ? 'disabled' : 'unbound')
    }}</span>
    <button v-if="card" class="tt-btn" @click="edit">
      <el-icon><Edit /></el-icon>{{ t('edit') }}
    </button>
  </div>
  <div v-if="error" class="card tt-notice" role="status">
    {{ t(error) }} <button class="tt-btn" @click="load">{{ t('retry') }}</button>
  </div>
  <div v-else-if="!card" class="card tt-notice">{{ t('loading') }}</div>
  <div v-else class="tt-split tt-detail">
    <div class="tt-stack">
      <section class="card tt-panel">
        <div :class="['tt-sheet', { 'tt-sticker': sticker }]">
          <TouchCover :card="card" :qr="qr" printed />
        </div>
        <div class="tt-print-actions">
          <div class="tt-format">
            <button
              v-for="format in ['card', 'label']"
              :key="format"
              class="tt-link"
              :aria-pressed="sticker === (format === 'label')"
              @click="sticker = format === 'label'"
            >
              {{ t(format) }}
            </button>
          </div>
          <button class="tt-link" :disabled="!qr" @click="print">
            <el-icon><Printer /></el-icon>{{ t('pdf') }}
          </button>
        </div>
        <p class="tt-muted tt-print-hint">{{ t(sticker ? 'stickerHint' : 'printHint') }}</p>
      </section>
      <teleport to="body">
        <div v-if="qr" class="tt-paper" :class="{ 'tt-sticker': sticker }" aria-hidden="true">
          <TouchCover :card="card" :qr="qr" printed />
        </div>
      </teleport>
    </div>
    <div class="tt-stack">
      <section class="card tt-panel">
        <h1 v-if="sticker" class="tt-sticker-title">{{ card.title }}</h1>
        <p v-if="route.query.saved === '1'" class="tt-feedback" role="status">{{ t('saved') }}</p>
        <p v-if="card.note" class="tt-note">{{ card.note }}</p>
        <ul v-if="card.targets.length" class="tt-list">
          <li v-for="(row, index) in card.targets" :key="index" class="tt-row">
            <span class="tt-icon" aria-hidden="true">{{ symbols[row.ref.kind] }}</span>
            <span class="tt-grow">{{ row.content ? row.content.title || t(row.ref.kind) : t('missing') }}</span>
            <span class="tt-muted">{{ t(row.ref.action) }}</span>
          </li>
        </ul>
        <p v-if="stale" class="tt-feedback">{{ t('stale') }}</p>
        <div v-if="card.enabled && !stale" class="tt-stack tt-main-actions">
          <TouchScanner :code="code" />
          <div class="tt-launch-actions">
            <router-link class="tt-btn" :to="'/n/' + code"
              ><el-icon><View /></el-icon>{{ t('open') }}</router-link
            >
            <TouchSend :card="card" />
          </div>
        </div>
        <button v-else-if="!card.targets.length || stale" class="tt-btn tt-primary" @click="edit">{{ t('change') }}</button>
        <button v-else class="tt-btn tt-primary" :disabled="saving" @click="change('ENABLE')">{{ t('enable') }}</button>
      </section>
      <section class="card tt-panel tt-settings">
        <details>
          <summary>{{ t('link') }}</summary>
          <textarea class="tt-address" readonly rows="2" :value="url" :aria-label="t('link')" @click="$event.target.select()" />
          <div class="tt-manage-buttons">
            <button class="tt-link" @click="copy">{{ t('copy') }}</button>
            <button class="tt-link" @click="share">{{ t('share') }}</button>
            <a v-if="qr && !hosted" class="tt-link" :href="qr" :download="'ihomy-' + code.slice(-6) + '.png'">{{ t('download') }}</a>
          </div>
          <p class="tt-muted">{{ t('linkHint') }}</p>
        </details>
        <details>
          <summary>{{ t('manage') }}</summary>
          <div class="tt-manage-buttons">
            <button v-if="card.enabled" class="tt-link" :disabled="saving" @click="change('DISABLE')">{{ t('disable') }}</button>
            <button v-if="card.targets.length" class="tt-link" :disabled="saving" @click="change('UNBIND')">{{ t('unbind') }}</button>
            <button class="tt-link tt-danger" :disabled="saving" @click="change('DELETE')">{{ t('delete') }}</button>
          </div>
        </details>
      </section>
    </div>
  </div>
</template>
<script setup>
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { View, Edit, Printer } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { touchApi } from '@/api'
import { isHostedPage as hosted } from '@/native/hostSession'
import { printCard, shareLink } from './nfc'
import { useTouchText } from './messages'
import { symbols, tagUrl } from './model'
import { makeQr } from './qr'
import TouchCover from './TouchCover.vue'
import TouchScanner from './TouchScanner.vue'
import TouchSend from './TouchSend.vue'
const props = defineProps({ code: { type: String, required: true } })
const { t } = useTouchText(),
  router = useRouter(),
  route = useRoute()
const familyId = useUserStore().userInfo.familyId
const qr = ref(''),
  sticker = ref(false),
  card = ref(null),
  error = ref(''),
  saving = ref(false)
const url = computed(() => tagUrl(props.code))
const stale = computed(() => card.value?.targets.some((x) => !x.content))
const edit = () => router.push({ path: '/touch', query: { edit: props.code } })
let active = true
async function load() {
  error.value = ''
  try {
    card.value = await touchApi.manage(props.code)
    if (!url.value) error.value = 'invalid'
    else if (!qr.value) qr.value = await makeQr(url.value)
  } catch (e) {
    error.value = e.code === 404 ? 'unavailable' : 'failed'
  }
}
async function change(action) {
  if (saving.value) return
  const prompt = { DELETE: 'confirmDelete', UNBIND: 'confirmUnbind', DISABLE: 'confirmDisable' }[action]
  if (
    prompt &&
    !(await ElMessageBox.confirm(t(prompt), { type: 'warning', confirmButtonText: t('confirm'), cancelButtonText: t('cancel') })
      .then(() => true)
      .catch(() => false))
  )
    return
  if (!active) return
  saving.value = true
  try {
    await touchApi.change({ familyId, code: props.code, revision: card.value.revision, change: action })
    if (!active) return
    if (action === 'DELETE') return router.replace('/touch')
    if (route.query.saved) return router.replace({ path: '/touch', query: { tag: props.code } })
    await load()
  } catch (e) {
    if (e.code === 409) error.value = 'conflicts'
  } finally {
    saving.value = false
  }
}
async function copy() {
  try {
    await navigator.clipboard.writeText(url.value)
    ElMessage.success(t('copied'))
  } catch {
    ElMessage.warning(t('manualCopy'))
  }
}
async function share() {
  const status = await shareLink(props.code, t('title'))
  if (status === 'copied') ElMessage.success(t(status))
  else if (!['ok', 'cancelled'].includes(status)) ElMessage.warning(t('manualCopy'))
}
async function print() {
  const status = await printCard(props.code)
  if (status !== 'ok') ElMessage.warning(t(status))
}
onMounted(load)
onBeforeUnmount(() => (active = false))
</script>
