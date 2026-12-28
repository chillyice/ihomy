<script setup>
import { onMounted, ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeApi } from '@/api'
import { readSecret, writeSecret } from './receipt'
import { deletionReceipt } from './policy'
import { confirmAction } from './confirm'
import './privacy.css'
import { exportArchive } from './archive'
const props = defineProps({ profile: Object, showReceiptHint: Boolean })
const mode = ref('')
function close() {
  mode.value = ''
  secret.value = ''
  exportSecret.value = ''
  plan.value = null
}
function open(next) {
  message.value = ''
  mode.value = next
}
const emit = defineEmits(['reload', 'withdraw'])
const { t } = useI18n()
const plan = ref(),
  secret = ref(''),
  exportSecret = ref(''),
  busy = ref(false),
  message = ref(''),
  status = ref(''),
  ticket = ref('')
const pending = computed(() => props.profile?.cases.some((e) => e.kind === 'DELETION' && e.state === 'PENDING'))
onMounted(async () => {
  ticket.value = await readSecret('receipt').catch(() => null)
})
async function run(fn) {
  if (busy.value) return
  busy.value = true
  message.value = ''
  try {
    await fn()
  } catch {
    message.value = t('store.retry')
  } finally {
    secret.value = ''
    exportSecret.value = ''
    busy.value = false
  }
}
async function load() {
  plan.value = await storeApi.preview()
  open('delete')
}
async function remove() {
  if (!(await confirmAction(t, t('store.DELETION'), t('store.impact')))) return
  const receipt = deletionReceipt()
  // Persist before sending, so a dropped response cannot lose the only copy.
  const previous = ticket.value
  await writeSecret('receipt', receipt)
  ticket.value = receipt
  status.value = ''
  try {
    await storeApi.deletion({ password: secret.value, version: plan.value.version, receipt })
  } catch (error) {
    // Restore the last receipt on a definitive rejection. Keep the new one on a network timeout.
    if (typeof error?.code === 'number' || error?.response?.status < 500) {
      await writeSecret('receipt', previous || null)
      ticket.value = previous
    }
    throw error
  }
  close()
  emit('reload')
}
async function forget() {
  await writeSecret('receipt', null)
  ticket.value = ''
  status.value = ''
}
async function download() {
  await exportArchive(exportSecret.value)
  close()
  message.value = t('store.done')
}
</script>
<template>
  <fieldset :disabled="busy" class="privacy-pane">
    <el-alert
      v-if="message && !mode"
      :title="message"
      :type="message === t('store.done') ? 'success' : 'warning'"
      :closable="false"
      show-icon
    />
    <section v-if="profile" class="card settings-card">
      <div class="section-label">{{ t('store.personalData') }}</div>
      <div class="privacy-line privacy-item export-row">
        <div class="privacy-copy">
          <strong>{{ t('store.export') }}</strong>
          <p class="privacy-note">{{ t('store.exportHint') }}</p>
        </div>
        <el-button plain @click="open('export')">{{ t('store.exportAction') }}</el-button>
      </div>
      <div class="privacy-item">
        <strong>{{ t('store.DELETION') }}</strong>
        <p class="privacy-note">{{ t('store.impact') }}</p>
        <p v-if="profile.hasReviewer === false" class="privacy-note">
          {{ t(profile.canQueueDeletion ? 'store.waitingReviewer' : 'store.noReviewer') }}
        </p>
        <div v-if="pending || profile.hasReviewer !== false || profile.canQueueDeletion" class="privacy-actions">
          <template v-if="pending"
            ><span class="privacy-note">{{ t('store.pendingHint') }}</span
            ><el-button @click="emit('withdraw')">{{ t('store.WITHDRAW') }}</el-button></template
          >
          <el-button v-else type="danger" plain :loading="busy" @click="run(load)">{{ t('store.preview') }}</el-button>
        </div>
      </div>
    </section>
    <section v-if="ticket || showReceiptHint" :class="profile ? 'card settings-card' : ''">
      <div class="section-label">{{ t('store.receipt') }}</div>
      <p v-if="!ticket" class="privacy-note">{{ t('store.noTicket') }}</p>
      <template v-else>
        <el-tag v-if="status" role="status">{{ t('store.' + status) }}</el-tag>
        <div class="privacy-actions">
          <el-button text type="danger" @click="run(forget)">{{ t('store.forget') }}</el-button>
          <el-button
            plain
            @click="
              run(async () => {
                status = await storeApi.receipt(ticket)
              })
            "
            >{{ t('store.receipt') }}</el-button
          >
        </div>
      </template>
    </section>
    <el-dialog
      :model-value="!!mode"
      :title="t(mode === 'delete' ? 'store.DELETION' : 'store.export')"
      class="dialog-sm"
      append-to-body
      destroy-on-close
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      :show-close="!busy"
      @close="close"
    >
      <form class="privacy-form" @submit.prevent="run(mode === 'delete' ? remove : download)">
        <el-alert v-if="message" type="warning" :closable="false" :title="message" />
        <template v-if="mode === 'delete' && plan">
          <div v-for="family in plan.plan" :key="family.family">
            <strong>{{ profile.families.find((m) => m.id === family.family)?.name }} · #{{ family.family }}</strong>
            <p class="privacy-note">{{ t('store.' + family.outcome, { id: family.next }) }}</p>
          </div>
          <p class="privacy-note">{{ t('store.photoTotal', { n: plan.photos }) }}</p>
          <el-input
            v-model="secret"
            type="password"
            show-password
            required
            autocomplete="current-password"
            :placeholder="t('store.verify')"
            :aria-label="t('store.verify')"
          />
        </template>
        <template v-else>
          <p class="privacy-note">{{ t('store.exportHint') }}</p>
          <el-input
            v-model="exportSecret"
            type="password"
            show-password
            required
            autocomplete="current-password"
            :placeholder="t('store.verify')"
            :aria-label="t('store.verify')"
          />
        </template>
        <div class="privacy-actions">
          <el-button :disabled="busy" @click="close">{{ t('store.cancel') }}</el-button>
          <el-button
            :loading="busy"
            :disabled="mode === 'delete' ? !secret : !exportSecret"
            native-type="submit"
            :type="mode === 'delete' ? 'danger' : 'primary'"
            >{{ t(mode === 'delete' ? 'store.delete' : 'store.exportAction') }}</el-button
          >
        </div>
      </form>
    </el-dialog>
  </fieldset>
</template>
