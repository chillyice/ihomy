<script setup>
import { ref, onMounted, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeApi } from '@/api'
const props = defineProps({ user: Object })
const emit = defineEmits(['close'])
const { t } = useI18n()
const decisions = {
  REPORT: ['RESOLVED', 'DISMISSED', 'SUSPENDED'],
  APPEAL: ['RESTORED', 'UPHELD'],
  AGE: ['ADULT', 'MINOR', 'DECLINED'],
  GUARDIAN: ['APPROVED', 'DECLINED'],
  DELETION: ['DECLINED', 'ERASE'],
  RECOVERY: ['RESTORED'],
}
const rows = ref([]),
  busy = ref(false),
  more = ref(false),
  issue = ref(false),
  selected = ref(),
  choice = ref(''),
  reason = ref(''),
  password = ref(''),
  successor = ref('')
const choices = computed(() => decisions[selected.value?.kind] || [])
async function load(append = false) {
  if (busy.value) return
  busy.value = true
  issue.value = false
  try {
    const page = await storeApi.inbox(append ? rows.value[rows.value.length - 1]?.id : 0)
    rows.value = append ? rows.value.concat(page) : page
    more.value = page.length === 50
  } catch {
    issue.value = true
  } finally {
    busy.value = false
  }
}
function select(item) {
  selected.value = item
  choice.value = ''
  password.value = ''
  reason.value = ''
  successor.value = ''
  issue.value = false
}
async function submit() {
  const row = selected.value
  if (!row || busy.value || !window.confirm(t('store.check'))) return
  busy.value = true
  issue.value = false
  try {
    if (row.state === 'RETRY') await storeApi.retry(row.id)
    else
      await storeApi.decision(row.id, {
        decision: choice.value,
        reason: reason.value,
        password: password.value || undefined,
        successor: successor.value || undefined,
      })
    select(null)
    busy.value = false
    await load()
  } catch {
    issue.value = true
  } finally {
    password.value = ''
    busy.value = false
  }
}
onMounted(() => load())
</script>
<template>
  <fieldset :disabled="busy">
    <div class="row">
      <button @click="selected ? select(null) : emit('close')">‹ {{ $t(selected ? 'store.inbox' : 'store.settings') }}</button
      ><button v-if="!selected" @click="load()">{{ $t('store.refresh') }}</button>
    </div>
    <h1>{{ $t('store.inbox') }}</h1>
    <p v-if="issue" role="status">{{ $t('store.retry') }}</p>
    <template v-if="!selected">
      <section class="panel stack">
        <div class="row">
          <h2>{{ $t('store.pending') }}</h2>
          <strong>{{ rows.length }}{{ more ? '+' : '' }}</strong>
        </div>
        <p v-if="!busy && !rows.length && !issue">{{ $t('store.noCases') }}</p>
        <button
          v-for="r in rows"
          :key="r.id"
          class="ticket"
          :disabled="r.actor === props.user.id || r.subject === props.user.id"
          @click="select(r)"
        >
          <span class="row"
            ><strong>{{ $t('store.' + r.kind) }} · #{{ r.id }}</strong
            ><small v-if="r.overdue" class="danger">{{ $t('store.overdue') }}</small></span
          >
          <span>{{ r.household }} {{ r.applicant || '#' + r.actor }} {{ r.member ? '→ ' + r.member : '' }}</span>
          <small>{{ String(r.createdAt).replace('T', ' ').slice(0, 16) }} · {{ $t('store.' + r.state) }} ›</small>
        </button>
        <button v-if="more" @click="load(true)">{{ $t('store.next') }}</button>
      </section>
    </template>
    <form v-else class="panel stack" @submit.prevent="submit">
      <h2>{{ $t('store.' + selected.kind) }} · #{{ selected.id }}</h2>
      <strong
        >{{ selected.household }} {{ selected.applicant }} #{{ selected.actor }}
        <span v-if="selected.subject">→ {{ selected.member }} #{{ selected.subject }}</span></strong
      >
      <p v-if="selected.note">{{ ['AGE', 'REPORT'].includes(selected.kind) ? t('store.' + selected.note) : selected.note }}</p>
      <p>{{ $t('store.reviewHint') }}</p>
      <template v-if="selected.state !== 'RETRY'">
        <label v-for="key in choices" :key="key"
          ><input type="radio" v-model="choice" :value="key" name="decision" required />{{ $t('store.' + key) }}</label
        >
        <input
          v-if="selected.kind === 'RECOVERY'"
          v-model.number="successor"
          type="number"
          min="1"
          required
          :placeholder="t('store.successor')"
        />
        <textarea v-model.trim="reason" maxlength="180" required :placeholder="t('store.reason')" rows="3" />
        <input
          v-if="choice === 'ERASE' || selected.kind === 'RECOVERY'"
          v-model="password"
          type="password"
          required
          autocomplete="current-password"
          :placeholder="t('store.verify')"
        />
      </template>
      <button class="primary">{{ $t(selected.state === 'RETRY' ? 'store.RETRY' : 'store.decision') }}</button>
    </form>
  </fieldset>
</template>
