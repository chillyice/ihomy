<template>
  <details v-if="deployment.agreement">
    <summary>{{ $t('agreement.title') }}</summary>
    <AgreementText :policy="deployment" />
  </details>
</template>
<script setup>
import AgreementText from '@/components/privacy/AgreementText.vue'
import { deployment } from './policy'
</script>
