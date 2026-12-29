<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Refresh, Document } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { storeApi } from '@/api'
import { usePrivacyMessages } from './usePrivacyMessages'
import AiConsentCard from './AiConsentCard.vue'
import Safety from '../../store/Safety.vue'
import { confirmAction } from '../../store/confirm'
import { version } from '../../store/policy'
import AgreementText from '@/components/privacy/AgreementText.vue'
import '../../store/privacy.css'

const user = useUserStore()
const router = useRouter()
const { t } = usePrivacyMessages()
const policyData = ref(null)
const reading = ref(false)
const profile = ref(null)
const busy = ref(false)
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
const info = computed(() => user.userInfo || {})
const scope = computed(() => [user.isLoggedIn, info.value.id, info.value.familyId].join(':'))
const currentFamily = computed(() => profile.value?.families.find((row) => row.id === profile.value.familyId))
const pendingAge = computed(() => profile.value?.cases.some((item) => item.kind === 'AGE' && item.state === 'PENDING'))
const restricted = computed(() => profile.value?.suspended || (profile.value?.minor && !profile.value?.open))
let generation = 0
function reset() {
  reading.value = false
  policyData.value = null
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
    policyData.value = policy
    profile.value = data
    if (data?.open || data?.suspended) clearCode()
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
async function act(action, target, note) {
  if (action === 'REVOKE' && !(await confirmAction(t, t('store.revoke')))) return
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
async function switchHousehold(id) {
  if (id !== profile.value?.familyId) await reload(() => user.switchFamily(id))
}
watch(scope, () => {
  ++generation
  busy.value = false
  reset()
  reload()
})
onMounted(async () => {
  await user.ensureUserInfo()
  reload()
})
</script>
<template>
  <div class="privacy-pane">
    <section class="card settings-card">
      <div class="privacy-line">
        <div class="section-label">{{ t('agreement.title') }}</div>
        <el-button text :icon="Refresh" :loading="busy" @click="reload()">{{ t('store.refresh') }}</el-button>
      </div>
      <el-alert v-if="notice" :type="notice === t('store.saved') ? 'success' : 'warning'" :closable="false" :title="notice" show-icon />
      <p v-if="busy && !profile" class="privacy-note" role="status">{{ t('store.loading') }}</p>
      <div v-if="policyData?.agreement" class="privacy-line privacy-item">
        <div class="privacy-copy">
          <div class="privacy-name">
            <el-icon><Document /></el-icon><strong>{{ t('agreement.edition', { edition: policyData.agreement.edition }) }}</strong>
          </div>
          <p class="privacy-note">{{ t('store.accountIntro') }}</p>
        </div>
        <el-button plain @click="reading = true">{{ t('store.readPolicy') }}</el-button>
      </div>
    </section>
    <el-dialog v-model="reading" class="dialog-md" :title="t('agreement.title')" append-to-body destroy-on-close>
      <AgreementText v-if="policyData?.agreement" :policy="policyData" />
    </el-dialog>
    <fieldset v-if="profile" :key="scope" :disabled="busy">
      <AiConsentCard
        v-if="profile.member && !profile.suspended && profile.familyId > 0"
        :user-id="profile.userId"
        :family-id="profile.familyId"
      />
      <section v-if="profile.member || profile.suspended || profile.families.length" class="card settings-card">
        <div class="section-label">{{ t('store.protection') }}</div>
        <div class="privacy-line">
          <div class="privacy-copy">
            <strong>{{ currentFamily?.name || info.nickname || info.username }}</strong>
            <p v-if="currentFamily" class="privacy-note">{{ info.nickname || info.username }}</p>
          </div>
          <el-select
            v-if="profile.families.length > 1"
            :model-value="profile.familyId"
            :disabled="busy"
            :aria-label="t('store.choose')"
            class="family-select"
            @change="switchHousehold"
          >
            <el-option v-for="family in profile.families" :key="family.id" :label="family.name" :value="family.id" />
          </el-select>
          <el-tag v-if="profile.open" type="success" effect="light">{{ t('store.active') }}</el-tag>
        </div>
        <el-alert v-if="profile.suspended" type="warning" :closable="false" :title="t('store.suspended')" show-icon />
        <template v-else-if="profile.member && !profile.consent">
          <p class="privacy-note">{{ t('store.familyHint') }}</p>
          <el-checkbox v-model="agreed">{{ t('agreement.family') }}</el-checkbox>
          <div class="privacy-actions">
            <el-button type="primary" :disabled="!agreed || busy" @click="act('CONSENT', undefined, version)">{{
              t('agreement.enable')
            }}</el-button>
          </div>
        </template>
        <template v-else-if="profile.member && !profile.verified">
          <p class="privacy-note">{{ t(pendingAge ? 'store.waitingReview' : 'store.confirmGroup') }}</p>
          <div v-if="!pendingAge" class="privacy-actions">
            <el-button v-for="k in ['ADULT', 'MINOR']" :key="k" plain @click="act('AGE', undefined, k)">{{ t('store.' + k) }}</el-button>
          </div>
        </template>
        <template v-else-if="profile.minor && !profile.open">
          <p class="privacy-note">{{ t('store.pairing') }}</p>
          <div class="privacy-actions">
            <strong v-if="code" class="privacy-code">{{ code }}</strong
            ><el-button type="primary" @click="issue">{{ t('store.issue') }}</el-button>
          </div>
        </template>
        <div v-if="restricted || profile.consent" class="privacy-actions">
          <el-button v-if="profile.consent" text type="danger" @click="act('REVOKE')">{{ t('store.revoke') }}</el-button>
          <el-button v-if="restricted" @click="logout">{{ t('store.logout') }}</el-button>
        </div>
      </section>
      <Safety embedded :profile="profile" :user="info" @act="act" @reload="reload()" />
    </fieldset>
  </div>
</template>
<style scoped>
.family-select {
  width: min(190px, 100%);
}
</style>
