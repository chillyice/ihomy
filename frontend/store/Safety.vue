<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeApi } from '@/api'
import Account from './Account.vue'
const props = defineProps({ profile: Object, user: Object, embedded: Boolean })
const emit = defineEmits(['act', 'reload'])
const { t } = useI18n()
const busy = ref(false),
  message = ref(''),
  reason = ref('ABUSE'),
  invite = ref(''),
  code = ref(''),
  appeal = ref(''),
  pair = ref(null),
  password = ref(''),
  checked = ref(false)
const other = computed(() => props.profile.members.filter((m) => m.id !== props.user.id))
const me = computed(() => props.profile.members.find((m) => m.id === props.user.id))
const records = computed(() =>
  props.profile.cases.filter((e) => ['OFFER', 'GUARDIAN', 'REPORT', 'DELETION', 'AGE', 'APPEAL'].includes(e.kind)),
)
function find(kind, id, state) {
  return props.profile.cases.some((e) => e.kind === kind && e.actorId === props.user.id && e.subjectId === id && e.state === state)
}
function act(action, target, note) {
  if (!window.confirm(t('store.' + action) + ' · ' + t('store.check'))) return
  emit('act', action, target, note)
}
async function run(fn) {
  if (busy.value) return
  busy.value = true
  message.value = ''
  try {
    await fn()
  } catch {
    message.value = t('store.retry')
  } finally {
    password.value = ''
    busy.value = false
  }
}
function selectPair(id) {
  pair.value = id
  code.value = ''
  password.value = ''
  checked.value = false
}
async function confirmPair() {
  if (!checked.value) return
  await storeApi.pair({ child: pair.value, password: password.value, version: props.profile.version, code: code.value })
  selectPair(null)
  emit('reload')
}
async function submitAppeal(id) {
  await storeApi.appeal(id, appeal.value)
  appeal.value = ''
  emit('reload')
}
</script>
<template>
  <h2 v-if="embedded" class="section-label">{{ $t('store.safety') }}</h2>
  <h1 v-else>{{ $t('store.safety') }}</h1>
  <fieldset :disabled="busy">
    <p v-if="message" role="status">{{ message }}</p>
    <section class="panel stack" v-if="me?.role === 'OWNER' && me.adult">
      <h2>{{ $t('store.inviteMember') }}</h2>
      <p>{{ $t('store.restricted') }}</p>
      <div class="row">
        <button
          v-for="role in ['MEMBER', 'CHILD']"
          :key="role"
          @click="
            run(async () => {
              invite = await storeApi.invite(role)
            })
          "
        >
          {{ $t('store.' + role) }}
        </button>
      </div>
      <template v-if="invite"
        ><strong class="pair-code">{{ invite }}</strong
        ><small>{{ $t('store.oneUse') }}</small></template
      >
    </section>
    <section v-if="other.length" class="panel">
      <h2>{{ $t('store.members') }}</h2>
      <p>{{ $t('store.scope') }}</p>
      <details v-for="m in other" :key="m.id">
        <summary>{{ m.nickname }} · #{{ m.id }}</summary>
        <div class="stack">
          <button v-if="find('BLOCK', m.id, 'ACTIVE')" @click="act('UNBLOCK', m.id)">{{ $t('store.UNBLOCK') }}</button>
          <button v-else @click="act('BLOCK', m.id)">{{ $t('store.BLOCK') }}</button>
          <div class="row">
            <select v-model="reason" :aria-label="t('store.REPORT')">
              <option v-for="k in ['ABUSE', 'PRIVACY', 'HARM', 'SPAM']" :key="k" :value="k">{{ $t('store.' + k) }}</option>
            </select>
            <button :disabled="find('REPORT', m.id, 'PENDING')" @click="act('REPORT', m.id, reason)">{{ $t('store.REPORT') }}</button>
          </div>
          <button v-if="me?.role === 'OWNER' && me.adult && m.adult && m.role === 'MEMBER'" @click="act('OFFER', m.id)">
            {{ $t('store.OFFER') }}
          </button>
          <template v-if="me?.adult && m.minor">
            <button v-if="find('GUARDIAN', m.id, 'APPROVED') || find('GUARDIAN', m.id, 'PENDING')" @click="act('RETRACT', m.id)">
              {{ $t('store.RETRACT') }}
            </button>
            <button v-else-if="pair !== m.id" @click="selectPair(m.id)">{{ $t('store.pair') }}</button>
            <form v-else class="stack" @submit.prevent="run(confirmPair)">
              <p>{{ $t('store.minorTerms') }}</p>
              <input v-model.trim="code" inputmode="numeric" pattern="[0-9]{8}" required maxlength="8" :placeholder="t('store.pairCode')" />
              <input v-model="password" type="password" required autocomplete="current-password" :placeholder="t('store.verify')" />
              <label><input type="checkbox" required v-model="checked" />{{ $t('store.guardianConsent') }}</label>
              <button class="primary">{{ $t('store.pair') }}</button>
            </form>
          </template>
        </div>
      </details>
    </section>
    <section v-if="records.length || profile.history?.length" class="panel stack">
      <h2>{{ $t('store.cases') }}</h2>
      <article v-for="e in records" :key="e.id">
        <p>
          #{{ e.id }} · {{ $t('store.' + e.kind) }} ·
          {{ other.find((m) => m.id === (e.actorId === user.id ? e.subjectId : e.actorId))?.nickname }} {{ $t('store.' + e.state) }}
        </p>
        <div v-if="e.kind === 'OFFER' && ['PENDING', 'ACCEPTED'].includes(e.state)" class="row">
          <button v-if="e.actorId === user.id" @click="act('CANCEL')">{{ $t('store.CANCEL') }}</button>
          <template v-else-if="e.state === 'PENDING'"
            ><button @click="act('ACCEPT', e.id)">{{ $t('store.ACCEPT') }}</button
            ><button @click="act('DECLINE', e.id)">{{ $t('store.DECLINE') }}</button></template
          >
        </div>
      </article>
      <article v-for="h in profile.history" :key="h.id">
        <strong>{{ $t('store.' + h.kind) }} · #{{ h.reference }} · {{ $t('store.' + h.state) }}</strong>
        <p>{{ h.note }}</p>
        <form
          v-if="
            h.kind === 'NOTICE' &&
            h.state === 'SUSPENDED' &&
            !records.some((e) => e.kind === 'APPEAL' && e.note.startsWith(h.reference + ' '))
          "
          class="stack"
          @submit.prevent="run(() => submitAppeal(h.reference))"
        >
          <textarea v-model.trim="appeal" required :placeholder="t('store.reason')" maxlength="180" />
          <button class="primary">{{ $t('store.appeal') }}</button>
        </form>
      </article>
    </section>
  </fieldset>
  <Account :profile="profile" @withdraw="act('WITHDRAW')" @reload="emit('reload')" />
</template>
