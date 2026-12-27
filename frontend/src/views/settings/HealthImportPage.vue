<template>
  <div class="page health-import-page">
    <HealthImport standalone />
  </div>
</template>

<script setup>
import HealthImport from './HealthImport.vue'
</script>

<style scoped>
.health-import-page :deep(.health-import) {
  padding: clamp(16px, 3vw, 24px);
}
</style>
