<template>
  <section v-if="rows.length" class="dish-list card">
    <div class="dish-heading">
      <h2 class="section-label">{{ tDish('dishes') }} · {{ rows.length }}</h2>
      <el-button v-if="!enabled && available" text @click="enable">{{ tDish('enableDishes') }}</el-button>
    </div>
    <p>{{ tDish(enabled ? 'dishWebLimit' : 'dishWebSilent') }}</p>
    <button
      v-for="row in rows"
      :key="row.id"
      type="button"
      class="dish-row"
      :class="{ due: row.end ? row.end <= now : !row.left }"
      @click="$router.push('/kitchen/recipe/' + row.id)"
    >
      <el-icon><Timer /></el-icon>
      <span>{{ dishLabel(row, now) }}</span>
      <el-icon><ArrowRight /></el-icon>
    </button>
  </section>
</template>
<script setup>
import { computed, ref, onUnmounted, watch } from 'vue'
import { Timer, ArrowRight } from '@element-plus/icons-vue'
import { canNotify, dishList, dishLabel, installDishes, requestDishAlerts, tDish } from './dishTasks'
installDishes()
const now = ref(Date.now())
const rows = computed(() => dishList(now.value))
const enabled = ref(canNotify())
const available = ref(typeof Notification !== 'undefined' && window.isSecureContext && Notification.permission === 'default')
async function enable() {
  enabled.value = await requestDishAlerts()
  available.value = false
}
let timer
watch(
  () => rows.value.length,
  (n) => {
    clearInterval(timer)
    if (n)
      timer = setInterval(() => {
        now.value = Date.now()
        enabled.value = canNotify()
      }, 1000)
  },
  { immediate: true },
)
onUnmounted(() => clearInterval(timer))
</script>
<style scoped>
.dish-list {
  margin-bottom: 16px;
  padding: 14px 18px;
}
.dish-heading,
.dish-row {
  display: flex;
  align-items: center;
  gap: 12px;
  justify-content: space-between;
}
.dish-heading h2 {
  margin: 0;
}
.dish-list p {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  margin: 8px 0;
}
.dish-row {
  padding: 10px 0;
  width: 100%;
  min-height: 50px;
  cursor: pointer;
  background: transparent;
  color: inherit;
  font: inherit;
  border: 0;
  border-top: 1px solid var(--el-border-color-lighter);
  text-align: left;
}
.dish-row span {
  flex: 1;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
}
.dish-row.due {
  font-weight: 700;
  color: var(--el-color-danger);
}
</style>
