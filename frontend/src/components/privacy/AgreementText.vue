<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({ policy: { type: Object, required: true } })
const { locale } = useI18n()
const sections = computed(() => props.policy.agreement.sections[locale.value] || props.policy.agreement.sections['zh-CN'])
</script>
<template>
  <div class="agreement-text">
    <small
      >{{ $t('agreement.edition', { edition: policy.agreement.edition })
      }}<template v-if="policy.region"> · {{ policy.region }}</template></small
    >
    <section v-for="section in sections" :key="section.title">
      <h3>{{ section.title }}</h3>
      <p v-if="section.retention && policy.backupDays">{{ section.retention.replace('{days}', policy.backupDays) }}</p>
      <template v-else
        ><p v-for="paragraph in section.paragraphs" :key="paragraph">{{ paragraph }}</p></template
      >
    </section>
  </div>
</template>
<style scoped>
.agreement-text {
  font-size: 14px;
  line-height: 1.8;
  overflow-wrap: anywhere;
  color: var(--color-text-secondary, var(--muted));
  text-align: start;
}
.agreement-text h3 {
  font-size: 15px;
  margin: 17px 0 4px;
  color: var(--color-text, var(--ink));
}
.agreement-text p {
  margin: 0;
}
.agreement-text small {
  font-size: 12px;
  color: var(--leaf-ink, var(--muted));
}
</style>
