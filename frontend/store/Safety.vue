<script setup>
import { computed, ref } from 'vue'
import Communication from './Communication.vue'
import { useI18n } from 'vue-i18n'
import { storeApi } from '@/api'
import { confirmAction } from './confirm'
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
const previous = computed(() => [
  ...new Set(
    props.profile.cases
      .filter(
        (e) =>
          ['DM_DENY', 'CALL_DENY', 'ROOM_HIDE'].includes(e.kind) &&
          e.state === 'ACTIVE' &&
          e.actorId === props.user.id &&
          !other.value.some((m) => m.id === e.subjectId),
      )
      .map((e) => e.subjectId),
  ),
])
const me = computed(() => props.profile.members.find((m) => m.id === props.user.id))
const records = computed(() =>
  props.profile.cases.filter((e) => ['OFFER', 'GUARDIAN', 'REPORT', 'DELETION', 'AGE', 'APPEAL'].includes(e.kind)),
)
function find(kind, id, state) {
  return props.profile.cases.some((e) => e.kind === kind && e.actorId === props.user.id && e.subjectId === id && e.state === state)
}
async function act(action, target, note) {
  if (!(await confirmAction(t, t('store.' + (note?.startsWith('OFF:') ? 'undo' : '') + action)))) return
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
function changeMember() {
  selectPair(null)
  reason.value = 'ABUSE'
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
  <h1 v-if="!embedded">{{ t('store.safety') }}</h1>
  <fieldset class="privacy-pane" :disabled="busy">
    <el-alert v-if="message" :title="message" type="warning" show-icon :closable="false" />
    <section v-if="me?.role === 'OWNER' && me.adult" class="card settings-card">
      <div class="section-label">{{ t('store.inviteMember') }}</div>
      <p class="privacy-note">{{ t('store.restricted') }}</p>
      <div class="privacy-actions">
        <el-button
          v-for="role in ['MEMBER', 'CHILD']"
          :key="role"
          plain
          @click="
            run(async () => {
              invite = await storeApi.invite(role)
            })
          "
          >{{ t('store.' + role) }}</el-button
        >
      </div>
      <div v-if="invite" class="privacy-line">
        <strong class="privacy-code">{{ invite }}</strong
        ><span class="privacy-note">{{ t('store.oneUse') }}</span>
      </div>
    </section>
    <section v-if="previous.length" class="card settings-card">
      <div class="section-label">{{ t('store.communicationSafety') }}</div>
      <Communication v-for="peer in previous" :key="peer" :profile="profile" :peer="peer" restore @change="act" />
    </section>
    <section v-if="other.length" class="card settings-card">
      <div class="section-label">{{ t('store.members') }}</div>
      <p class="privacy-note">{{ t('store.scope') }}</p>
      <el-collapse accordion class="privacy-members" @change="changeMember">
        <el-collapse-item v-for="m in other" :key="m.id" :name="m.id">
          <template #title
            ><span class="privacy-name"
              ><strong>{{ m.nickname }}</strong
              ><span class="privacy-note">#{{ m.id }}</span></span
            ></template
          >
          <div class="privacy-line">
            <Communication :profile="profile" :peer="m.id" @change="act" />
            <el-button v-if="find('BLOCK', m.id, 'ACTIVE')" plain @click="act('UNBLOCK', m.id)">{{ t('store.UNBLOCK') }}</el-button>
            <el-button v-else plain @click="act('BLOCK', m.id)">{{ t('store.BLOCK') }}</el-button>
            <el-button v-if="me?.role === 'OWNER' && me.adult && m.adult && m.role === 'MEMBER'" plain @click="act('OFFER', m.id)">{{
              t('store.OFFER')
            }}</el-button>
            <template v-if="me?.adult && m.minor">
              <el-button
                v-if="find('GUARDIAN', m.id, 'APPROVED') || find('GUARDIAN', m.id, 'PENDING')"
                plain
                @click="act('RETRACT', m.id)"
                >{{ t('store.RETRACT') }}</el-button
              >
              <el-button v-else type="primary" @click="selectPair(m.id)">{{ t('store.pair') }}</el-button>
            </template>
          </div>
          <div class="privacy-actions">
            <el-select v-model="reason" class="reason-select" :aria-label="t('store.REPORT')">
              <el-option v-for="k in ['ABUSE', 'PRIVACY', 'HARM', 'SPAM']" :key="k" :value="k" :label="t('store.' + k)" />
            </el-select>
            <el-button plain type="danger" :disabled="find('REPORT', m.id, 'PENDING')" @click="act('REPORT', m.id, reason)">{{
              t('store.REPORT')
            }}</el-button>
          </div>
        </el-collapse-item>
      </el-collapse>
    </section>
    <section v-if="records.length || profile.history?.length" class="card settings-card">
      <div class="section-label">{{ t('store.cases') }}</div>
      <article v-for="e in records" :key="e.id" class="privacy-item">
        <div class="privacy-line">
          <div class="privacy-copy">
            <strong>{{ t('store.' + e.kind) }} · #{{ e.id }}</strong>
            {{ other.find((m) => m.id === (e.actorId === user.id ? e.subjectId : e.actorId))?.nickname }}
          </div>
          <el-tag type="info" size="small">{{ t('store.' + e.state) }}</el-tag>
        </div>
        <div v-if="e.kind === 'OFFER' && ['PENDING', 'ACCEPTED'].includes(e.state)" class="privacy-actions">
          <el-button v-if="e.actorId === user.id" @click="act('CANCEL')">{{ t('store.CANCEL') }}</el-button>
          <template v-else-if="e.state === 'PENDING'">
            <el-button @click="act('DECLINE', e.id)">{{ t('store.DECLINE') }}</el-button>
            <el-button type="primary" @click="act('ACCEPT', e.id)">{{ t('store.ACCEPT') }}</el-button>
          </template>
        </div>
      </article>
      <article v-for="h in profile.history" :key="h.id" class="privacy-item">
        <div class="privacy-line">
          <strong class="privacy-copy">{{ t('store.' + h.kind) }} · #{{ h.reference }}</strong
          ><el-tag type="info" size="small">{{ t('store.' + h.state) }}</el-tag>
        </div>
        <p class="privacy-note">{{ h.note }}</p>
        <form
          v-if="
            h.kind === 'NOTICE' &&
            h.state === 'SUSPENDED' &&
            !records.some((e) => e.kind === 'APPEAL' && e.note.startsWith(h.reference + ' '))
          "
          class="privacy-form"
          @submit.prevent="run(() => submitAppeal(h.reference))"
        >
          <el-input
            type="textarea"
            v-model.trim="appeal"
            required
            :placeholder="t('store.reason')"
            :aria-label="t('store.reason')"
            maxlength="180"
            show-word-limit
          />
          <div class="privacy-actions">
            <el-button type="primary" native-type="submit" :disabled="!appeal">{{ t('store.appeal') }}</el-button>
          </div>
        </form>
      </article>
    </section>
  </fieldset>
  <el-dialog
    :model-value="pair !== null"
    :title="t('store.pair')"
    class="dialog-sm"
    append-to-body
    destroy-on-close
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    :show-close="!busy"
    @close="selectPair(null)"
  >
    <form class="privacy-form" @submit.prevent="run(confirmPair)">
      <strong>{{ other.find((m) => m.id === pair)?.nickname }}</strong>
      <p class="privacy-note">{{ t('store.minorTerms') }}</p>
      <el-input
        v-model.trim="code"
        inputmode="numeric"
        pattern="[0-9]{8}"
        required
        maxlength="8"
        :placeholder="t('store.pairCode')"
        :aria-label="t('store.pairCode')"
      />
      <el-input
        v-model="password"
        type="password"
        required
        autocomplete="current-password"
        :placeholder="t('store.verify')"
        :aria-label="t('store.verify')"
      />
      <el-checkbox v-model="checked">{{ t('store.guardianConsent') }}</el-checkbox>
      <el-alert v-if="message" type="warning" :title="message" :closable="false" />
      <div class="privacy-actions">
        <el-button :disabled="busy" @click="selectPair(null)">{{ t('store.cancel') }}</el-button
        ><el-button type="primary" :disabled="!checked || !password || code.length !== 8" :loading="busy" native-type="submit">{{
          t('store.pair')
        }}</el-button>
      </div>
    </form>
  </el-dialog>
  <Account :profile="profile" @withdraw="act('WITHDRAW')" @reload="emit('reload')" />
</template>
<style scoped>
.privacy-members {
  margin-top: 12px;
  --el-collapse-header-bg-color: transparent;
  --el-collapse-content-bg-color: transparent;
}
.reason-select {
  flex: 1;
  min-width: 120px;
  max-width: 260px;
}
</style>
