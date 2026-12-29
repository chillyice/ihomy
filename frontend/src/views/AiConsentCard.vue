<script setup>
import { onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@/stores/user'
import { storeApi } from '@/api'
import { isDemoSite } from '@/workspace/site'
import { useAiConsent } from './useAiConsent'

const props = defineProps({ userId: { type: Number, required: true }, familyId: { type: Number, required: true } })
const user = useUserStore()
const { t, locale } = useI18n({ useScope: 'global' })
const { options, busy, failed, refresh, pending, choose, batch, chooseAll, confirm, cancel, dispose } = useAiConsent({
  userId: props.userId,
  familyId: props.familyId,
  current: (id, family) => !isDemoSite && user.isLoggedIn && user.userInfo?.id === id && user.userInfo.familyId === family,
  api: storeApi,
})
onBeforeUnmount(dispose)
const purpose = (row) => (locale.value === 'en' ? row.purposeEn : row.purpose)
const data = (row) => (locale.value === 'en' ? row.dataEn : row.data)
const label = (row) => [purpose(row), t(row.fallback ? 'store.aiBackup' : 'store.aiMain')].join(' · ')
</script>

<template>
  <section v-if="!isDemoSite" class="card settings-card">
    <div class="privacy-line">
      <div class="section-label">{{ t('store.aiTitle') }}</div>
      <el-button text :loading="busy" @click="refresh">{{ t(options || failed ? 'store.refresh' : 'store.aiView') }}</el-button>
    </div>
    <p class="privacy-note">{{ t('store.aiIntro') }}</p>
    <p class="privacy-note">{{ t('store.aiEffects') }}</p>
    <p v-if="failed" class="privacy-note" role="alert">{{ t('store.aiRetry') }}</p>
    <p v-else-if="options?.length === 0" class="privacy-note" role="status">{{ t('store.aiEmpty') }}</p>
    <div v-if="batch.length" class="ai-batch">
      <el-button type="primary" plain :disabled="busy" @click="chooseAll">{{ t('store.aiAllCount', { count: batch.length }) }}</el-button>
      <p class="privacy-note">{{ t('store.aiAllHint') }}</p>
    </div>
    <div v-for="row in options" :key="row.feature + row.fallback" class="privacy-item" role="group" :aria-label="label(row)">
      <div class="privacy-line">
        <div class="privacy-copy">
          <strong>{{ label(row) }}</strong>
          <p v-if="row.name" class="privacy-note recipient">
            <bdi>{{ row.name }}</bdi>
          </p>
          <p v-if="row.origin" class="privacy-note recipient" dir="ltr">{{ row.origin }}</p>
          <p class="privacy-note">{{ data(row) }}</p>
          <p class="privacy-note" role="status">{{ t('store.aiStatus' + row.status) }}</p>
        </div>
        <div class="privacy-actions">
          <el-button v-if="row.canAllow" type="primary" plain :disabled="busy" @click="choose(row, true)">{{
            t('store.aiAllow')
          }}</el-button>
          <el-button v-if="row.canRevoke" text type="danger" :disabled="busy" @click="choose(row, false)">{{
            t('store.aiRevoke')
          }}</el-button>
        </div>
      </div>
    </div>
    <el-dialog
      :model-value="!!pending"
      :title="t(pending?.rows ? 'store.aiAllTitle' : pending?.allow ? 'store.aiConfirm' : 'store.aiWithdraw')"
      class="dialog-sm"
      append-to-body
      destroy-on-close
      :close-on-click-modal="false"
      @update:model-value="cancel"
    >
      <div v-if="pending" class="ai-disclosure" tabindex="0">
        <p v-if="pending.rows">{{ t('store.aiAllHint') }}</p>
        <strong v-if="pending.rows?.some((row) => row.status === 'REVOKED')">{{ t('store.aiAllRegrant') }}</strong>
        <div v-for="row in pending.rows ?? [pending.row]" :key="row.feature + row.fallback" class="ai-model">
          <strong>{{ label(row) }}</strong>
          <p v-if="pending.rows">{{ t('store.aiStatus' + row.status) }}</p>
          <p v-if="row.name" class="recipient">
            <bdi>{{ row.name }}</bdi>
          </p>
          <p v-if="row.origin" class="recipient" dir="ltr">{{ row.origin }}</p>
          <p>{{ data(row) }}</p>
        </div>
        <p>{{ t('store.aiEffects') }}</p>
      </div>
      <template #footer>
        <el-button @click="cancel">{{ t('store.cancel') }}</el-button>
        <el-button v-if="pending" :type="pending.allow ? 'primary' : 'danger'" @click="confirm">{{
          t(pending.rows ? 'store.aiAll' : pending.allow ? 'store.aiAllow' : 'store.aiRevoke')
        }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.recipient {
  overflow-wrap: anywhere;
}
.ai-batch {
  margin-block: 12px;
}
.ai-model {
  display: grid;
  gap: 6px;
  min-width: 0;
}
.ai-model + .ai-model {
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
}
.ai-disclosure {
  display: grid;
  gap: 8px;
  max-height: 48dvh;
  overflow-y: auto;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.ai-disclosure p {
  margin: 0;
}
@media (max-width: 600px) {
  .privacy-item .privacy-line .privacy-copy {
    flex-basis: 100%;
  }
  .privacy-item .privacy-actions {
    margin-top: 0;
  }
}
</style>
