<template>
  <div
    class="hs-progress work-progress"
    role="progressbar"
    :aria-label="label"
    :aria-valuenow="percent"
    aria-valuemin="0"
    aria-valuemax="100"
  >
    <i ref="fill" class="hs-progress-fill" :style="fill?.animate ? null : { transform: 'translateX(' + (percent - 100) + '%)' }" />
  </div>
</template>

<script setup>
import { computed, inject, onBeforeUnmount, ref, watch } from 'vue'
import { workClock, workPercent } from './workProgress'

const props = defineProps({ timer: Object, label: { type: String, required: true } })
const fill = ref(null)
const tick = inject(workClock, null)
// 秒级时钟只供读屏与不支持原生动画的浏览器使用。视觉读条由合成器匀速推进。
const percent = computed(() => workPercent(props.timer, tick?.value ?? props.timer?.start ?? 0))
let animation
watch(
  [fill, () => props.timer?.start, () => props.timer?.unit, () => props.timer?.cycles],
  ([bar, start, unit, cycles]) => {
    animation?.cancel()
    if (!bar?.animate || !unit) return
    animation = bar.animate([{ transform: 'translateX(-100%)' }, { transform: 'translateX(0)' }], {
      duration: unit,
      iterations: cycles,
      easing: 'linear',
      fill: 'both',
    })
    animation.currentTime = Math.max(0, performance.now() - start)
  },
  { flush: 'post' },
)
onBeforeUnmount(() => animation?.cancel())
</script>

<style scoped>
.work-progress {
  flex: none;
  width: 100%;
  overflow: hidden;
  border-radius: 999px;
}
.hs-progress-fill {
  transform: translateX(-100%);
}
</style>
