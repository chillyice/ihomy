<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({ profile: Object, user: Object })
const emit = defineEmits(['act'])
const { t } = useI18n()
const password = ref(''),
  reason = ref('ABUSE')
const other = computed(() => props.profile.members.filter((m) => m.id !== props.user.id))
const me = computed(() => props.profile.members.find((m) => m.id === props.user.id))
const records = computed(() => props.profile.cases.filter((e) => ['OFFER', 'GUARDIAN', 'REPORT', 'DELETION'].includes(e.kind)))
function find(kind, subject, state) {
  return props.profile.cases.some(
    (e) => e.kind === kind && e.actorId === props.user.id && e.subjectId === subject && (!state || e.state === state),
  )
}
function act(action, target, note) {
  if (!window.confirm(t('store.' + action) + ' · ' + t('store.check'))) return
  emit('act', action, target, note, action === 'DELETE' ? password.value : undefined)
  password.value = ''
}
</script>
<template>
  <h1>{{ $t('store.safety') }}</h1>
  <section class="panel" v-if="other.length">
    <h2>{{ $t('store.members') }}</h2>
    <p>{{ $t('store.scope') }}</p>
    <details v-for="m in other" :key="m.id">
      <summary>{{ m.nickname }}</summary>
      <div class="stack">
        <button v-if="find('BLOCK', m.id, 'ACTIVE')" @click="act('UNBLOCK', m.id)">{{ $t('store.UNBLOCK') }}</button>
        <button v-else @click="act('BLOCK', m.id)">{{ $t('store.BLOCK') }}</button>
        <div class="row">
          <select v-model="reason" :aria-label="$t('store.REPORT')">
            <option v-for="k in ['ABUSE', 'PRIVACY', 'HARM', 'SPAM']" :key="k" :value="k">{{ $t('store.' + k) }}</option>
          </select>
          <button @click="act('REPORT', m.id, reason)">{{ $t('store.REPORT') }}</button>
        </div>
        <button v-if="me?.role === 'OWNER' && me.adult && m.adult && m.role === 'MEMBER'" @click="act('OFFER', m.id)">
          {{ $t('store.OFFER') }}
        </button>
        <template v-if="me?.adult && m.minor">
          <button v-if="find('GUARDIAN', m.id, 'APPROVED') || find('GUARDIAN', m.id, 'PENDING')" @click="act('RETRACT', m.id)">
            {{ $t('store.RETRACT') }}
          </button>
          <button v-else @click="act('GUARDIAN', m.id, profile.version)">{{ $t('store.GUARDIAN') }}</button>
        </template>
      </div>
    </details>
  </section>
  <section v-if="records.length" class="panel">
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
  </section>
  <section class="panel stack">
    <h2>{{ $t('store.DELETION') }}</h2>
    <p>{{ $t('store.impact') }}</p>
    <div v-for="f in profile.families" :key="f.id">
      {{ f.name }} · {{ $t('store.people', { n: f.members }) }} {{ f.role === 'OWNER' ? $t('store.owner') : '' }}
    </div>
    <button v-if="find('DELETION', 0, 'PENDING')" @click="act('WITHDRAW')">{{ $t('store.WITHDRAW') }}</button>
    <form v-else class="stack" @submit.prevent="act('DELETE')">
      <input v-model="password" required type="password" autocomplete="current-password" :placeholder="$t('store.password')" /><button
        class="danger"
      >
        {{ $t('store.delete') }}
      </button>
    </form>
  </section>
</template>
