<template>
  <section
    v-if="household(user)"
    class="card kitchen-clock"
    aria-keyshortcuts="Alt+T"
    @contextmenu.prevent="open"
    @pointerdown="hold"
    @pointerup="release"
    @pointerleave="release"
    @pointercancel="release"
    @pointermove="move"
    @keydown.esc="menu = false"
  >
    <span class="section-label"
      ><el-icon><Timer /></el-icon> {{ t('device.timer') }}</span
    >
    <template v-if="until"
      ><strong role="timer">{{ remaining }}</strong
      ><el-button plain @click="setTimer(0)">{{ t('device.stop') }}</el-button></template
    >
    <template v-else>
      <el-button v-for="m in [3, 5, 10]" :key="m" round @click="setTimer(m)">{{ t('device.minute', { n: m }) }}</el-button>
    </template>
    <el-button circle :aria-label="t('device.actions')" :icon="MoreFilled" @click="open" />
    <el-dialog v-model="menu" class="dialog-sm" append-to-body :title="t('device.timer')">
      <div class="timer-actions">
        <el-input-number v-model="minutes" :disabled="!!until" :min="1" :max="360" :precision="0" :aria-label="t('device.input')" />
        <el-button type="primary" :disabled="!until && !minutes" @click="confirmTimer">{{
          t(until ? 'device.stop' : 'device.start')
        }}</el-button>
        <el-button v-if="recipe" @click="share">{{ t('device.share') }}</el-button>
      </div></el-dialog
    >
  </section>
</template>
<script setup>
import { onMounted, onBeforeUnmount, ref, computed, watch } from 'vue'
import { Timer, MoreFilled } from '@element-plus/icons-vue'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@/stores/user'
import { until, setTimer, household, installTimer } from '@/native/kitchenTimer'
import { play } from '@/native/haptics'
const props = defineProps({ recipe: String })
const user = useUserStore(),
  { t } = useI18n()
const now = ref(Date.now()),
  menu = ref(false),
  minutes = ref(15)
// 即使厨房页已打开很久，也从本次启动时刻显示首帧倒计时。
watch(
  until,
  () => {
    now.value = Date.now()
  },
  { flush: 'sync' },
)
const remaining = computed(() => {
  const secs = Math.max(0, Math.ceil((until.value - now.value) / 1000))
  return Math.floor(secs / 60) + ':' + String(secs % 60).padStart(2, '0')
})
let ticker, press, x, y
onMounted(() => {
  installTimer()
  window.addEventListener('keydown', keyTimer)
  ticker = setInterval(() => {
    if (until.value) now.value = Date.now()
  }, 1000)
})
onBeforeUnmount(() => {
  window.removeEventListener('keydown', keyTimer)
  clearInterval(ticker)
  release()
})
function keyTimer(event) {
  if (
    event.defaultPrevented ||
    event.repeat ||
    event.isComposing ||
    !event.altKey ||
    event.code !== 'KeyT' ||
    !household(user) ||
    event.target?.closest?.('input,textarea,[contenteditable=true]')
  )
    return
  event.preventDefault()
  open()
}
function confirmTimer() {
  setTimer(until.value ? 0 : minutes.value)
  menu.value = false
}
function hold(e) {
  release()
  if (e.target.closest('button,input')) return
  x = e.clientX
  y = e.clientY
  press = setTimeout(open, 550)
}
function move(e) {
  if (Math.hypot(e.clientX - x, e.clientY - y) > 10) release()
}
function release() {
  clearTimeout(press)
}
function open() {
  release()
  if (!menu.value) play('tap')
  menu.value = true
}
async function share() {
  const { Share } = await import('@capacitor/share')
  menu.value = false
  await Share.share({ title: 'ihomy', text: props.recipe }).catch(() => {})
}
</script>
<style scoped>
.kitchen-clock,
.timer-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.kitchen-clock {
  margin: 16px 0;
  padding: 14px 18px;
  font-variant-numeric: tabular-nums;
}
.kitchen-clock .section-label {
  margin: 0 auto 0 0;
}
.kitchen-clock .el-button,
.timer-actions .el-button {
  margin: 0;
  min-height: 44px;
  min-width: 44px;
}
.kitchen-clock strong {
  color: var(--el-color-primary);
  font-size: 1.35em;
}
</style>
