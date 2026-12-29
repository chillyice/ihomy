<script setup>
import { onMounted, ref, watch } from 'vue'
import { appIconImage, useAppIconStore } from '@/stores/appIcon'
import AgreementText from './AgreementText.vue'
const props = defineProps({ gate: Object, preview: Object })
const emit = defineEmits(['close', 'leave'])
// iOS Store 精简包只包含默认图标，与该渠道的页头保持一致。
const appIcon = import.meta.env.IHOMY_IOS_STORE ? { image: appIconImage('window-dark') } : useAppIconStore()
const dialog = ref(null)
const checked = ref(false)
watch(
  () => props.gate?.policy,
  () => {
    checked.value = false
  },
)
onMounted(() => dialog.value.showModal())
</script>
<template>
  <Teleport to="body">
    <dialog
      ref="dialog"
      class="agreement-dialog paper-surface"
      aria-labelledby="agreement-title"
      @cancel.prevent="preview && emit('close')"
    >
      <div class="sheet">
        <div class="heading">
          <img :src="appIcon.image" alt="ihomy" width="38" height="38" />
          <div>
            <h2 id="agreement-title">{{ $t('agreement.title') }}</h2>
            <p v-if="gate?.policy">{{ $t('agreement.intro') }}</p>
          </div>
        </div>
        <div v-if="preview || gate?.policy" class="reading" tabindex="0" autofocus>
          <AgreementText :policy="preview || gate.policy" />
        </div>
        <p v-else role="status">{{ $t(gate.failed ? 'agreement.failed' : 'agreement.loading') }}</p>
        <button v-if="preview" type="button" class="agree" @click="emit('close')">{{ $t('agreement.close') }}</button>
        <template v-else>
          <label v-if="gate.policy"><input type="checkbox" v-model="checked" :disabled="gate.saving" />{{ $t('agreement.accept') }}</label>
          <div v-if="gate.policy || gate.failed" class="actions">
            <button type="button" :disabled="gate.saving" @click="emit('leave')">{{ $t('agreement.leave') }}</button>
            <button v-if="gate.failed" type="button" class="agree" @click="gate.reload()">{{ $t('agreement.retry') }}</button>
            <button
              v-else
              type="button"
              class="agree"
              :disabled="!checked || gate.saving"
              @click="checked && gate.accept(gate.policy.agreement.version)"
            >
              {{ $t('agreement.confirm') }}
            </button>
          </div>
        </template>
      </div>
    </dialog>
  </Teleport>
</template>
<style scoped>
.agreement-dialog {
  width: min(540px, calc(100vw - 28px));
  max-width: none;
  outline: none;
  max-height: none;
  padding: 0;
  border: 1px solid var(--color-border, var(--line));
  border-radius: 18px;
  margin: auto;
  color: var(--color-text, var(--ink));
  background: var(--color-card, var(--panel));
  box-shadow: 0 20px 70px #2118082b;
}
.agreement-dialog::backdrop {
  background: var(--overlay-scrim, rgba(17, 30, 27, 0.56));
}
.sheet {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: clamp(16px, 4vw, 26px);
  max-height: 85vh;
  overscroll-behavior: contain;
  max-height: calc(94dvh - env(safe-area-inset-top) - env(safe-area-inset-bottom));
  box-sizing: border-box;
  overflow: auto;
}
.heading,
.actions,
.sheet label {
  display: flex;
  align-items: center;
  gap: 10px;
}
.heading img {
  border-radius: 10px;
}
.heading h2 {
  margin: 0;
  font-size: 20px;
  line-height: 1.35;
}
.sheet p {
  margin: 4px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--color-text-secondary, var(--muted));
}
.reading {
  min-height: 84px;
  overflow: auto;
  overscroll-behavior: contain;
  padding: 14px 16px;
  background: var(--color-bg, var(--paper));
  border: 1px solid var(--color-border, var(--line));
  border-radius: var(--radius, 10px);
}
.reading:focus-visible {
  outline: 2px solid var(--leaf-accent, var(--accent));
  outline-offset: 1px;
}
.sheet label {
  font-size: 14px;
  cursor: pointer;
}
.sheet input {
  flex: none;
  width: 18px;
  height: 18px;
  margin: 0;
  accent-color: var(--leaf-ink, var(--accent));
}
.actions {
  flex-wrap: wrap;
}
.sheet button {
  flex: 1 0 42%;
  min-height: 44px;
  border-radius: var(--radius, 10px);
  font: inherit;
  font-size: 14px;
  cursor: pointer;
  border: 1px solid var(--color-border, var(--line));
  background: transparent;
  color: inherit;
  padding: 9px;
}
.sheet .agree {
  background: var(--leaf-ink, var(--accent));
  color: var(--color-card, #fff);
  border: none;
  font-weight: 600;
}
.sheet button:disabled {
  opacity: 0.5;
  cursor: default;
}
</style>
