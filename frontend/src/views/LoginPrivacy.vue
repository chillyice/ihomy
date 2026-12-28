<script setup>
import { ref } from 'vue'
import { storeApi } from '@/api'
import AgreementText from '@/components/privacy/AgreementText.vue'
import { validPolicy } from '@/components/privacy/useAgreement'
import { usePrivacyMessages } from './usePrivacyMessages'
import Account from '../../store/Account.vue'
const emit = defineEmits(['close'])
const { t } = usePrivacyMessages()
const tab = ref('policy')
const policy = ref(null)
const failed = ref(false)
async function load() {
  failed.value = false
  try {
    const data = await storeApi.policy()
    if (!validPolicy(data)) throw new Error('policy')
    policy.value = data
  } catch {
    failed.value = true
  }
}
load()
</script>
<template>
  <el-dialog :model-value="true" class="dialog-md" append-to-body :title="t('privacyNav.policy')" @closed="emit('close')">
    <el-tabs v-model="tab">
      <el-tab-pane name="policy" :label="t('agreement.title')">
        <a class="support-link" href="/support" target="_blank" rel="noopener noreferrer">{{ t('privacyNav.support') }} ↗</a>
        <AgreementText v-if="policy" :policy="policy" />
        <div v-else-if="failed" role="alert">
          {{ t('agreement.failed') }} <el-button text @click="load">{{ t('agreement.retry') }}</el-button>
        </div>
        <p v-else role="status">{{ t('agreement.loading') }}</p>
      </el-tab-pane>
      <el-tab-pane name="receipt" lazy :label="t('store.receipt')"><Account show-receipt-hint /></el-tab-pane>
    </el-tabs>
  </el-dialog>
</template>
<style scoped>
.support-link {
  display: inline-block;
  padding: 6px 0 12px;
  color: var(--leaf-ink);
}
</style>
