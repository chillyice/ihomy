<template>
  <details>
    <summary>{{ $t('store.policy') }}</summary>
    <p>{{ version }}</p>
    <h3>{{ $t('store.contact') }}</h3>
    <p>
      {{ $t('store.operator') }} · <a :href="'mailto:' + operatorEmail">{{ operatorEmail }}</a>
    </p>
    <p v-if="deployment.region">{{ $t('store.location', { region: deployment.region }) }}</p>
    <h3>{{ $t('store.privacy') }}</h3>
    <p>{{ $t('store.privacyText') }}</p>
    <p>{{ $t('store.rights') }}</p>
    <h3>{{ $t('store.terms') }}</h3>
    <p>{{ $t('store.termsText') }}</p>
    <p>{{ $t('store.minorTerms') }}</p>
    <p v-if="!deployment.backupDays">{{ $t('store.retentionPending') }}</p>
    <p v-else>{{ $t('store.retention', { days: deployment.backupDays }) }}</p>
    <h3>{{ $t('store.third') }}</h3>
    <p>{{ $t('store.thirdText') }}</p>
  </details>
</template>
<script setup>
import { version, operatorEmail, deployment } from './policy'
</script>
