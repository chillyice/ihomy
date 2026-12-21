<script setup>
import { ref } from 'vue'
import { storeApi } from '@/api'
import { validPolicy } from './useAgreement'
import AgreementDialog from './AgreementDialog.vue'
const version = defineModel({ type: String, required: true })
const policy = ref(null)
const failed = ref(false)
const preview = ref(false)
async function load() {
  version.value = ''
  policy.value = null
  preview.value = false
  failed.value = false
  try {
    const result = await storeApi.policy()
    if (!validPolicy(result)) throw new Error('policy')
    policy.value = result
  } catch {
    failed.value = true
  }
}
load()
defineExpose({ load })
</script>
<template>
  <div class="registration-agreement">
    <template v-if="policy">
      <label
        ><input
          type="checkbox"
          v-model="version"
          :true-value="policy.agreement.version"
          false-value=""
          :aria-label="$t('agreement.accept')"
          required
        />{{ $t('agreement.read') }}</label
      >
      <button type="button" @click="preview = true">{{ $t('agreement.link') }}</button>
      <AgreementDialog v-if="preview" :preview="policy" @close="preview = false" />
    </template>
    <template v-else-if="failed"
      ><span role="alert">{{ $t('agreement.failed') }}</span
      ><button type="button" @click="load">{{ $t('agreement.retry') }}</button></template
    >
    <span v-else role="status">{{ $t('agreement.loading') }}</span>
  </div>
</template>
<style scoped>
.registration-agreement {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 3px;
  color: var(--color-text-secondary, var(--muted));
  font-size: 13px;
  line-height: 1.5;
  margin: 2px 0 6px;
}
.registration-agreement label {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  cursor: pointer;
  min-height: 36px;
}
.registration-agreement input {
  margin: 0;
  width: 17px;
  height: 17px;
  accent-color: var(--leaf-ink, var(--accent));
}
.registration-agreement button {
  min-height: 36px;
  padding: 0;
  background: transparent;
  color: var(--leaf-ink, var(--ink));
  font: inherit;
  cursor: pointer;
  font-weight: 600;
  border: 0;
}
.registration-agreement button:hover {
  text-decoration: underline;
}
</style>
