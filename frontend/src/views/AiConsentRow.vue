<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const props = defineProps({ row: { type: Object, required: true }, full: Boolean })
const { t, locale } = useI18n({ useScope: 'global' })
const purpose = computed(() => (locale.value === 'en' ? props.row.purposeEn : props.row.purpose))
const label = computed(() => [purpose.value, t(props.row.fallback ? 'store.aiBackup' : 'store.aiMain')].join(' · '))
const status = computed(() => t('store.aiStatus' + props.row.status))
const compactStatus = computed(() => {
  switch (props.row.status) {
    case 'ASK':
      return t('store.aiPending')
    case 'CHANGED':
      return t('store.aiChanged')
    case 'UNAVAILABLE':
      return t('store.aiUnavailable')
    default:
      return status.value
  }
})
</script>

<template>
  <component :is="full ? 'div' : 'details'" class="ai-model">
    <summary v-if="!full" :aria-label="[label, status].join(' · ')" :title="label">
      <strong class="ai-purpose">{{ purpose }}</strong>
      <span class="ai-role">{{ t(row.fallback ? 'store.aiShortBackup' : 'store.aiShortMain') }}</span>
      <span class="ai-state" :class="{ allowed: row.status === 'ALLOWED' }">{{ compactStatus }}</span>
    </summary>
    <div class="ai-detail">
      <strong>{{ label }}</strong>
      <p v-if="row.name" class="recipient">
        <bdi>{{ row.name }}</bdi>
      </p>
      <p v-if="row.origin" class="recipient" dir="ltr">{{ row.origin }}</p>
      <p>{{ locale === 'en' ? row.dataEn : row.data }}</p>
      <p v-if="!full && row.status === 'CHANGED'">{{ status }}</p>
      <slot />
    </div>
  </component>
</template>

<style scoped>
.ai-model {
  min-width: 0;
  border-top: 1px solid var(--color-border);
}
div.ai-model {
  border: none;
}
summary {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 48px;
  cursor: pointer;
  list-style: none;
  color: var(--color-text-secondary);
  font-size: 12px;
  white-space: nowrap;
}
summary::-webkit-details-marker {
  display: none;
}
summary::after {
  content: '';
  width: 7px;
  height: 7px;
  border: solid currentColor;
  border-width: 0 1.5px 1.5px 0;
  transform: rotate(-45deg);
  margin-inline: 1px 3px;
  flex: none;
}
[open] > summary::after {
  transform: rotate(45deg);
}
.ai-purpose {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  font-weight: 600;
  font-size: 14px;
  color: var(--color-text);
}
.ai-role {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--color-bg);
}
.ai-state.allowed {
  color: var(--color-primary);
  font-weight: 600;
}
.ai-detail {
  display: grid;
  gap: 5px;
  overflow-wrap: anywhere;
  line-height: 1.65;
}
details .ai-detail {
  color: var(--color-text-secondary);
  font-size: 13px;
  padding-bottom: 12px;
}
.ai-detail p {
  margin: 0;
}
</style>
