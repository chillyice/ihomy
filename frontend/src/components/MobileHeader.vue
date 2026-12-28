<template>
  <div class="mobile-header">
    <span class="header-title">{{ title }}</span>
    <span id="mobile-header-actions" class="header-right">
      <slot name="right" />
    </span>
  </div>
</template>

<script setup>
defineProps({ title: { type: String, default: '' } })
</script>

<style scoped>
.mobile-header {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  height: var(--mobile-header-space);
  padding-top: var(--safe-area-inset-top, env(safe-area-inset-top, 0px));
  display: flex;
  align-items: center;
  gap: 4px;
  padding-left: 16px;
  padding-right: 12px;
  background: var(--color-card);
  border-bottom: 1px solid var(--color-border);
  z-index: var(--z-nav);
}
.header-title {
  flex: 1;
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
