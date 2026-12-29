// 双指缩放视口登记:手机/平板默认禁止页面缩放(表单、游戏里避免误触),
// 图片查看器、电子书阅读器等页内浮层打开时登记,App.vue 据此临时放开 viewport 缩放。
import { computed, ref, watch } from 'vue'

const holds = ref(0)

/** 是否正有浮层需要双指缩放(供 App.vue 切换 viewport) */
export const pinchZoomHeld = computed(() => holds.value > 0)

/** 登记一次缩放需求,返回幂等的释放函数(可放心放进 onBeforeUnmount / watch onCleanup) */
export function acquirePinchZoom() {
  holds.value++
  let released = false
  return () => {
    if (released) return
    released = true
    holds.value = Math.max(0, holds.value - 1)
  }
}

/** 在 source 为真期间持有缩放登记;组件卸载或 source 转假时自动释放 */
export function usePinchZoomWhile(source) {
  watch(
    source,
    (active, _old, onCleanup) => {
      if (active) onCleanup(acquirePinchZoom())
    },
    { immediate: true },
  )
}

/** 仅测试用:清空跨用例残留的登记计数 */
export function resetPinchZoom() {
  holds.value = 0
}
