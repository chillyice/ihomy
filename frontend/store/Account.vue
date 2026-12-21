<script setup>
import { onMounted, ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeApi } from '@/api'
import { readSecret, writeSecret } from './receipt'
import { deletionReceipt } from './policy'
import { exportArchive } from './archive'
const props = defineProps({ profile: Object })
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
}
async function remove() {
  if (!window.confirm(t('store.impact'))) return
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
  plan.value = null
  emit('reload')
}
async function forget() {
  await writeSecret('receipt', null)
  ticket.value = ''
  status.value = ''
}
async function download() {
  await exportArchive(exportSecret.value)
  message.value = t('store.done')
}
</script>
<template>
  <fieldset :disabled="busy">
    <p v-if="message" role="status">{{ message }}</p>
    <template v-if="props.profile">
      <section class="panel">
        <details>
          <summary>{{ $t('store.export') }}</summary>
          <form class="stack" @submit.prevent="run(download)">
            <p>{{ $t('store.exportHint') }}</p>
            <input type="password" required autocomplete="current-password" :placeholder="t('store.verify')" v-model="exportSecret" />
            <button class="primary">{{ $t('store.export') }}</button>
          </form>
        </details>
      </section>
      <section class="panel stack">
        <h2>{{ $t('store.DELETION') }}</h2>
        <p>{{ $t('store.impact') }}</p>
        <button v-if="pending" @click="emit('withdraw')">{{ $t('store.WITHDRAW') }}</button>
        <p v-else-if="profile.hasReviewer === false">{{ $t('store.noReviewer') }}</p>
        <button v-else-if="!plan" @click="run(load)">{{ $t('store.preview') }}</button>
        <form v-else class="stack" @submit.prevent="run(remove)">
          <div v-for="f in plan.plan" :key="f.family">
            <strong>{{ profile.families.find((m) => m.id === f.family)?.name }} · #{{ f.family }}</strong>
            <p>{{ $t('store.' + f.outcome, { id: f.next }) }}</p>
          </div>
          <p>{{ $t('store.photoTotal', { n: plan.photos }) }}</p>
          <input type="password" required autocomplete="current-password" :placeholder="t('store.password')" v-model="secret" />
          <button type="submit" class="danger">{{ $t('store.delete') }}</button>
        </form>
      </section>
    </template>
    <section v-if="ticket" class="panel stack">
      <button
        @click="
          run(async () => {
            status = await storeApi.receipt(ticket)
          })
        "
      >
        {{ $t('store.receipt') }}
      </button>
      <strong v-if="status" role="status">{{ $t('store.' + status) }}</strong>
      <button @click="run(forget)">{{ $t('store.forget') }}</button>
    </section>
  </fieldset>
</template>
