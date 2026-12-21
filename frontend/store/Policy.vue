<template>
  <details>
    <summary>{{ $t('store.policy') }}</summary>
    <p>{{ version }}</p>
    <h3>{{ $t('store.privacy') }}</h3>
    <p>{{ $t('store.privacyText') }}</p>
    <p>{{ $t('store.rights') }}</p>
    <h3>{{ $t('store.terms') }}</h3>
    <p>{{ $t('store.termsText') }}</p>
    <h3>{{ $t('store.third') }}</h3>
    <p>{{ $t('store.thirdText') }}</p>
  </details>
</template>
<script setup>
import { version } from './policy'
</script>
