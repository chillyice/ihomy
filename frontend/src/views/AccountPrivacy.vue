<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ArrowLeft, Refresh, Lock } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { storeApi } from '@/api'
import { privacyMessages } from './privacyMessages'
import Safety from '../../store/Safety.vue'
import Account from '../../store/Account.vue'
import Review from '../../store/Review.vue'
import Policy from '../../store/Policy.vue'
import { deployment, version } from '../../store/policy'

const user = useUserStore()
const route = useRoute()
const router = useRouter()
const { t, locale, mergeLocaleMessage } = useI18n({ useScope: 'global' })
watch(locale, (lang) => mergeLocaleMessage(lang, { store: privacyMessages(lang) }), { immediate: true })
const profile = ref(null)
const busy = ref(false)
const reviewing = ref(route.query.review === '1')
const notice = ref('')
const agreed = ref(false)
const code = ref('')
let expiry
function clearCode() {
  clearTimeout(expiry)
  code.value = ''
}
onBeforeUnmount(() => {
  ++generation
  clearCode()
})
const loaded = ref(false)
const info = computed(() => user.userInfo || {})
const scope = computed(() => [user.isLoggedIn, info.value.id, info.value.familyId].join(':'))
const currentFamily = computed(() => profile.value?.families.find((row) => row.id === profile.value.familyId))
const pendingAge = computed(() => profile.value?.cases.some((item) => item.kind === 'AGE' && item.state === 'PENDING'))
const restricted = computed(() => profile.value?.suspended || (profile.value?.minor && !profile.value?.open))
let generation = 0
function reset() {
  profile.value = null
  agreed.value = false
  clearCode()
  notice.value = ''
}
async function reload(operation) {
  if (busy.value) return
  const run = ++generation
  busy.value = true
  notice.value = ''
  try {
    if (operation) await operation()
    if (run !== generation) return
    const [policy, data] = await Promise.all([storeApi.policy(), user.isLoggedIn ? storeApi.profile() : null])
    if (run !== generation) return
    if (
      policy.version !== version ||
      policy.dedicated !== false ||
      (data && (data.userId !== info.value.id || data.familyId !== (info.value.familyId || 0)))
    )
      throw new Error('scope')
    Object.assign(deployment, policy)
    profile.value = data
    if (data?.open || data?.suspended) clearCode()
    loaded.value = true
    if (operation && !code.value) notice.value = t('store.saved')
  } catch {
    if (run === generation) notice.value = t('store.pendingPolicy')
  } finally {
    if (run === generation) busy.value = false
  }
}
function logout() {
  user.logout()
  router.replace('/login')
}
function act(action, target, note) {
  if (action === 'REVOKE' && !window.confirm(t('store.revoke'))) return
  return reload(async () => {
    await storeApi.act(action, target, note)
    if (action === 'REVOKE') logout()
  })
}
async function issue() {
  const previous = scope.value
  await reload(async () => {
    const next = await storeApi.code()
    if (previous === scope.value) {
      clearCode()
      code.value = next
      expiry = setTimeout(clearCode, 600000)
    }
  })
}
async function switchHousehold(event) {
  const familyId = Number(event.target.value)
  await reload(() => user.switchFamily(familyId))
  if (profile.value) event.target.value = String(profile.value.familyId)
}
function leave() {
  if (reviewing.value) reviewing.value = false
  else if (!user.isLoggedIn) router.replace('/login')
  else if (user.isPureOps) router.replace('/ops')
  else if (profile.value?.minor) router.replace('/')
  else router.replace('/settings?tab=profile')
}
watch(scope, () => {
  ++generation
  busy.value = false
  reviewing.value = false
  reset()
  reload()
})
onMounted(async () => {
  await user.ensureUserInfo()
  reload()
})
</script>
<template>
  <main class="privacy-screen">
    <div class="privacy-center">
      <header class="row">
        <button v-if="!restricted" :aria-label="t('store.back')" @click="leave">
          <el-icon><ArrowLeft /></el-icon>{{ t('store.back') }}
        </button>
        <button v-else @click="logout">{{ t('store.logout') }}</button>
        <button :disabled="busy" @click="reload()">
          <el-icon><Refresh /></el-icon>{{ t('store.refresh') }}
        </button>
      </header>
      <div class="identity">
        <el-icon><Lock /></el-icon>
        <div>
          <h1>{{ t('privacyNav.title') }}</h1>
          <p v-if="user.isLoggedIn">
            {{ info.nickname || info.username }}<span v-if="currentFamily"> · {{ currentFamily.name }}</span>
          </p>
        </div>
      </div>
      <p v-if="notice || (busy && !loaded)" role="status">{{ notice || t('store.loading') }}</p>
      <fieldset :key="scope" :disabled="busy">
        <Review v-if="profile?.operator && reviewing" :user="info" @close="reviewing = false" />
        <template v-else>
          <section v-if="loaded" class="panel paper-surface policy-entry">
            <Policy :key="scope" />
          </section>
          <section v-if="profile" class="panel paper-surface stack">
            <div class="section-label">{{ t('agreement.household') }}</div>
            <button v-if="profile.operator" class="primary" @click="reviewing = true">{{ t('store.inbox') }} ›</button>
            <label v-if="profile.families.length > 1"
              >{{ t('store.choose') }}
              <select :value="profile.familyId" @change="switchHousehold($event)">
                <option v-for="family in profile.families" :key="family.id" :value="family.id">{{ family.name }}</option>
              </select>
            </label>
            <p v-if="profile.suspended" class="danger">{{ t('store.suspended') }}</p>
            <template v-else-if="profile.member && !profile.consent">
              <label><input v-model="agreed" type="checkbox" />{{ t('agreement.family') }}</label>
              <button class="primary" :disabled="!agreed" @click="act('CONSENT', undefined, version)">{{ t('agreement.enable') }}</button>
            </template>
            <template v-else-if="profile.member && !profile.verified">
              <h2>{{ t('store.age') }}</h2>
              <p v-if="pendingAge">{{ t('store.waitingReview') }}</p>
              <template v-else>
                <p>{{ t('store.confirmGroup') }}</p>
                <div class="row">
                  <button v-for="k in ['ADULT', 'MINOR']" :key="k" @click="act('AGE', undefined, k)">{{ t('store.' + k) }}</button>
                </div>
              </template>
            </template>
            <template v-else-if="profile.minor && !profile.open">
              <p>{{ t('store.pairing') }}</p>
              <strong v-if="code" class="pair-code">{{ code }}</strong>
              <button class="primary" @click="issue">{{ t('store.issue') }}</button>
            </template>
            <p v-else-if="profile.open" class="confirmed">{{ t('store.active') }}</p>
          </section>
          <Safety v-if="profile" embedded :profile="profile" :user="info" @act="act" @reload="reload()" />
          <Account v-else-if="!user.isLoggedIn" />
          <button v-if="profile?.consent" class="danger" @click="act('REVOKE')">{{ t('store.revoke') }}</button>
        </template>
      </fieldset>
    </div>
  </main>
</template>
<style>
.privacy-screen {
  min-height: 100vh;
  min-height: 100dvh;
  background: var(--color-bg);
}
.privacy-center {
  width: min(100%, 720px);
  margin: auto;
  padding: calc(16px + env(safe-area-inset-top)) max(16px, env(safe-area-inset-right)) calc(42px + env(safe-area-inset-bottom))
    max(16px, env(safe-area-inset-left));
  box-sizing: border-box;
  overflow-wrap: anywhere;
  color: var(--color-text);
  line-height: 1.6;
  font-size: 15px;
}
.privacy-center .section-label {
  margin-bottom: 0;
}
.privacy-center .policy-entry {
  padding-block: 12px;
  border-inline-start: 4px solid var(--leaf-accent);
}
.privacy-center .policy-entry summary {
  color: var(--leaf-ink);
  font-size: 16px;
}
.privacy-center header.row button {
  background: transparent;
  border-color: transparent;
  padding-inline: 4px;
  color: var(--leaf-ink);
}
.privacy-center .identity {
  display: flex;
  align-items: center;
  gap: 14px;
  margin: 26px 0;
}
.privacy-center .identity > .el-icon {
  flex: none;
  font-size: 25px;
  padding: 13px;
  border-radius: 50%;
  background: var(--leaf-wash);
  color: var(--leaf-ink);
  box-sizing: content-box;
}
.privacy-center h1 {
  font-size: 21px;
  margin: 24px 0 12px;
}
.privacy-center .identity h1 {
  font-size: 25px;
  margin: 0;
}
.privacy-center h2,
.privacy-center h3 {
  font-size: 17px;
  margin: 0;
}
.privacy-center p {
  margin: 4px 0;
  color: var(--color-text-secondary);
}
.privacy-center fieldset {
  border: none;
  margin: 0;
  padding: 0;
  min-width: 0;
}
.privacy-center .panel {
  padding: clamp(16px, 4vw, 25px);
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-card);
  margin: 14px 0;
}
.privacy-center .row {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  justify-content: space-between;
  align-items: center;
}
.privacy-center .stack {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
}
.privacy-center details + details,
.privacy-center article + article {
  border-top: 1px solid var(--color-border);
  padding-top: 10px;
  margin-top: 10px;
}
.privacy-center summary {
  cursor: pointer;
  font-weight: 600;
  line-height: 2;
  padding: 6px 0;
}
.privacy-center details[open] h3 {
  margin-top: 16px;
}
.privacy-center details[open] .stack {
  margin-top: 12px;
}
.privacy-center :is(button, input:not([type='checkbox'], [type='radio']), select, textarea) {
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  padding: 9px 13px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  box-sizing: border-box;
  min-width: 0;
  max-width: 100%;
  min-height: 44px;
}
.privacy-center button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  cursor: pointer;
}
.privacy-center button:not(:disabled):hover,
.privacy-center button:focus-visible {
  border-color: var(--leaf-accent);
}
.privacy-center button:disabled {
  opacity: 0.55;
  cursor: default;
}
.privacy-center button.primary {
  color: var(--leaf-ink);
  background: var(--leaf-wash);
  font-weight: 600;
}
.privacy-center label {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 42px;
}
.privacy-center :is(input[type='checkbox'], input[type='radio']) {
  accent-color: var(--leaf-accent);
  flex: none;
  width: 18px;
  height: 18px;
}
.privacy-center .ticket {
  display: grid;
  text-align: left;
  justify-content: stretch;
  gap: 6px;
}
.privacy-center .danger {
  color: var(--color-expense);
}
.privacy-center .confirmed,
.privacy-center a {
  color: var(--leaf-ink);
}
.privacy-center .pair-code {
  text-align: center;
  letter-spacing: 0.12em;
  font-size: 25px;
  font-variant-numeric: tabular-nums;
}
</style>
