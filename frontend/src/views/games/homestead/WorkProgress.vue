<template>
  <div
    class="hs-progress work-progress"
    role="progressbar"
    :aria-label="label"
    :aria-valuenow="percent"
    aria-valuemin="0"
    aria-valuemax="100"
  >
    <i v-if="previewTimer" class="hs-progress-fill hs-progress-preview" :style="previewStyle" aria-hidden="true" />
    <i ref="fill" class="hs-progress-fill" :style="fill?.animate ? null : { transform: 'translateX(' + (percent - 100) + '%)' }" />
  </div>
</template>

<script setup>
import { computed, inject, onBeforeUnmount, ref, watch } from 'vue'
import { workClock, workPercent } from './workProgress'

const props = defineProps({ timer: Object, label: { type: String, required: true }, previewTimer: Object })
const fill = ref(null)
const tick = inject(workClock, null)
// 秒级时钟只供读屏与不支持原生动画的浏览器使用。视觉读条由合成器匀速推进。
const now = computed(() => tick?.value ?? props.timer?.start ?? 0)
const percent = computed(() => workPercent(props.timer, now.value))
const previewPercent = computed(() =>
  props.previewTimer ? workPercent(props.previewTimer, tick?.value ?? props.previewTimer?.start ?? 0) : null,
)
const previewStyle = computed(() =>
  previewPercent.value == null ? null : { transform: 'translateX(' + (previewPercent.value - 100) + '%)' },
)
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
  position: relative;
  flex: none;
  width: 100%;
  overflow: hidden;
  border-radius: 999px;
}
.hs-progress-fill {
  position: relative;
  z-index: 1;
  transform: translateX(-100%);
}
.work-progress .hs-progress-preview {
  position: absolute;
  inset: 0;
  z-index: 0;
  background: repeating-linear-gradient(
    135deg,
    color-mix(in srgb, var(--gs-accent) 46%, transparent) 0 6px,
    color-mix(in srgb, var(--gs-accent) 24%, transparent) 6px 12px
  );
  box-shadow: none;
  transition: transform 0.9s linear;
}
@media (prefers-reduced-motion: reduce) {
  .work-progress .hs-progress-preview {
    transition: none;
  }
}
</style>
