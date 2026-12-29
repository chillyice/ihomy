<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@/stores/user'
import { storeApi } from '@/api'
import { isDemoSite } from '@/workspace/site'
import { useAiConsent } from './useAiConsent'
import AiConsentRow from './AiConsentRow.vue'

const props = defineProps({ userId: { type: Number, required: true }, familyId: { type: Number, required: true } })
const user = useUserStore()
const { t } = useI18n({ useScope: 'global' })
const { options, busy, failed, refresh, pending, choose, batch, revocable, chooseAll, chooseRevokeAll, confirm, cancel, dispose } =
  useAiConsent({
    userId: props.userId,
    familyId: props.familyId,
    current: (id, family) => !isDemoSite && user.isLoggedIn && user.userInfo?.id === id && user.userInfo.familyId === family,
    api: storeApi,
  })
onBeforeUnmount(dispose)
const showGuide = ref(false)
const dialogTitle = computed(() => {
  const decision = pending.value
  if (decision?.rows) return t(decision.allow ? 'store.aiAllTitle' : 'store.aiRevokeAllTitle')
  return t(decision?.allow ? 'store.aiConfirm' : 'store.aiWithdraw')
})
const confirmText = computed(() => {
  const decision = pending.value
  if (decision?.rows) return t(decision.allow ? 'store.aiAll' : 'store.aiConfirmRevokeAll')
  return t(decision?.allow ? 'store.aiAllow' : 'store.aiRevoke')
})
</script>

<template>
  <section v-if="!isDemoSite" class="card settings-card">
    <div class="privacy-line ai-heading">
      <button type="button" class="ai-info" :aria-expanded="showGuide" :aria-label="t('store.aiAbout')" @click="showGuide = !showGuide">
        <span class="section-label">{{ t('store.aiTitle') }}</span>
        <span aria-hidden="true" class="ai-icon">i</span>
      </button>
      <el-button text :loading="busy" @click="refresh">{{ t(options || failed ? 'store.refresh' : 'store.aiView') }}</el-button>
    </div>
    <div v-if="showGuide" class="ai-guide">
      <p class="privacy-note">{{ t('store.aiIntro') }}</p>
      <p class="privacy-note">{{ t('store.aiEffects') }}</p>
    </div>
    <p v-if="failed" class="privacy-note" role="alert">{{ t('store.aiRetry') }}</p>
    <p v-else-if="options?.length === 0" class="privacy-note" role="status">{{ t('store.aiEmpty') }}</p>
    <div v-if="batch.length || revocable.length" class="ai-batch">
      <el-button type="primary" plain :disabled="busy || !batch.length" @click="chooseAll">{{
        t('store.aiAllCount', { count: batch.length })
      }}</el-button>
      <el-button type="danger" plain :disabled="busy || !revocable.length" @click="chooseRevokeAll">{{
        t('store.aiRevokeAllCount', { count: revocable.length })
      }}</el-button>
    </div>
    <AiConsentRow v-for="row in options" :key="row.feature + row.fallback" :row="row">
      <div v-if="row.canAllow || row.canRevoke" class="privacy-actions">
        <el-button v-if="row.canAllow" type="primary" plain :disabled="busy" @click="choose(row, true)">{{ t('store.aiAllow') }}</el-button>
        <el-button v-if="row.canRevoke" text type="danger" :disabled="busy" @click="choose(row, false)">{{
          t('store.aiRevoke')
        }}</el-button>
      </div>
    </AiConsentRow>
    <el-dialog
      :model-value="!!pending"
      :title="dialogTitle"
      class="dialog-sm"
      append-to-body
      destroy-on-close
      :close-on-click-modal="false"
      @update:model-value="cancel"
    >
      <div v-if="pending" class="ai-disclosure" tabindex="0">
        <template v-if="pending.rows">
          <details v-if="pending.allow" class="ai-guide">
            <summary>{{ t('store.aiAllHint') }}</summary>
            <p>{{ t('store.aiIntro') }}</p>
            <p>{{ t('store.aiEffects') }}</p>
          </details>
          <p v-else class="ai-guide">{{ t('store.aiEffects') }}</p>
          <strong v-if="pending.allow && pending.rows.some((row) => row.status === 'REVOKED')" class="ai-warning">{{
            t('store.aiAllRegrant')
          }}</strong>
          <AiConsentRow v-for="row in pending.rows" :key="row.feature + row.fallback" :row="row" />
        </template>
        <template v-else>
          <AiConsentRow :row="pending.row" full />
          <p>{{ t('store.aiEffects') }}</p>
        </template>
      </div>
      <template #footer>
        <el-button @click="cancel">{{ t('store.cancel') }}</el-button>
        <el-button v-if="pending" :type="pending.allow ? 'primary' : 'danger'" @click="confirm">{{ confirmText }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.privacy-line.ai-heading {
  justify-content: space-between;
  flex-wrap: nowrap;
  gap: 8px;
}
.ai-info {
  display: flex;
  gap: 6px;
  min-height: 44px;
  align-items: center;
  background: none;
  padding: 0;
  border: none;
  color: inherit;
  font: inherit;
  cursor: pointer;
  text-align: start;
}
.ai-info .section-label {
  margin: 0;
}
.ai-icon {
  width: 16px;
  height: 16px;
  flex: none;
  text-align: center;
  color: var(--color-text-secondary);
  border: 1px solid currentColor;
  border-radius: 50%;
  font-size: 12px;
  line-height: 14px;
}
.ai-info[aria-expanded='true'] .ai-icon {
  color: var(--color-primary);
  background: var(--color-bg);
}
.ai-batch {
  display: flex;
  gap: 8px;
  margin-block: 10px;
}
.ai-batch .el-button {
  flex: 1;
  max-width: 154px;
  min-width: 0;
  min-height: 44px;
  margin: 0;
  padding-inline: 6px;
  font-size: 13px;
}
.ai-model .privacy-actions {
  margin-top: 4px;
}
.ai-guide {
  font-size: 13px;
  margin-bottom: 8px;
  color: var(--color-text-secondary);
}
.ai-guide summary {
  cursor: pointer;
  padding-block: 8px;
}
.ai-guide p {
  margin: 4px 0;
}
.ai-warning {
  display: block;
  color: var(--color-warning);
  font-size: 13px;
  margin-bottom: 8px;
}
.ai-disclosure {
  max-height: 48dvh;
  overflow-y: auto;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.ai-disclosure > p {
  margin: 8px 0 0;
}
</style>
