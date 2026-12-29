<!-- 页面统一工具栏包装:暖居下滚动后胞吐进顶栏(.gc-pin)实现「膜泡与细胞膜融合,组件扩散进顶栏」;光尘/非暖居原样渲染 -->
<template>
  <!-- defer:直达 URL 首屏加载时,外壳(.gc-pin)与页面在同一次渲染里构建,teleport 解析时
       .gc-pin 尚未插入 document,不加 defer 工具栏会整个消失(SPA 内导航不受影响) -->
  <Teleport to=".gc-pin" :disabled="teleportDisabled" defer>
    <div :class="rootClasses" ref="toolbarEl">
      <slot />
    </div>
  </Teleport>
  <!-- 占位:正向瞬时占位+渐隐(内容平滑上移),反向渐显(内容平滑下移),toolbar 回位后瞬时消失;always 时不占位 -->
  <div ref="holderEl" class="toolbar-holder" :style="{ height: holderH + 'px' }"></div>
</template>

<script setup>
import { inject, ref, watch, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'

const props = defineProps({
  card: { type: Boolean, default: true },
  rootClass: { type: String, default: '' },
  holderMargin: { type: Number, default: 12 },
  always: { type: Boolean, default: false },
  minPinWidth: { type: Number, default: 0 },
})

const scrolled = inject('gc-scrolled', null)
const pinned = inject('gc-pinned', null)
// 胞吐是暖居外壳专属(gc-scrolled 仅 WarmLayout provide):光尘等无 .gc-pin 的环境
// 强制原位渲染,否则 teleport 目标缺失会导致工具栏整个消失
const inWarm = computed(() => scrolled !== null && pinned !== null)
// 顶栏剩余宽度还受侧栏、家庭名和右侧操作影响，不能直接用窗口宽度推断。
const pinWidth = ref(0)
const canPin = computed(() => inWarm.value && pinWidth.value >= props.minPinWidth)
const teleportDisabled = computed(() => !canPin.value || !(props.always || pinned.value))
let pinObserver
onMounted(() => {
  if (!inWarm.value || !props.minPinWidth) return
  const pin = document.querySelector('.gc-pin')
  if (!pin) return
  pinWidth.value = pin.clientWidth
  pinObserver = new ResizeObserver(([entry]) => {
    pinWidth.value = entry.contentRect.width
  })
  pinObserver.observe(pin)
})
onBeforeUnmount(() => pinObserver?.disconnect())
const toolbarEl = ref(null)
const holderEl = ref(null)
const holderH = ref(0)

// 根元素 class:rootClass 指定时用它(如 fp-topbar),否则 page-toolbar(+card)
const rootClasses = computed(() => {
  if (props.rootClass) return [props.rootClass]
  return props.card ? ['page-toolbar', 'card'] : ['page-toolbar']
})

const toolbarH = () => (toolbarEl.value?.offsetHeight ?? 0) + props.holderMargin

// 正向:瞬时占位(高度=工具栏高+下边距)抵消内容上移,下一帧渐隐到 0,内容平滑上移
// 反向:渐显到工具栏高度,内容平滑下移(给 toolbar 让位);光尘下源为 null,getter 恒 undefined 不触发
watch(
  () => scrolled?.value,
  async (val) => {
    if (props.always || !canPin.value) return
    if (val) {
      if (holderEl.value) holderEl.value.style.transition = 'none'
      holderH.value = toolbarH()
      await nextTick()
      requestAnimationFrame(() => {
        if (holderEl.value) holderEl.value.style.transition = 'height .45s cubic-bezier(.4,0,.2,1)'
        holderH.value = 0
      })
    } else {
      if (holderEl.value) holderEl.value.style.transition = 'none'
      holderH.value = 0
      await nextTick()
      requestAnimationFrame(() => {
        if (holderEl.value) holderEl.value.style.transition = 'height .45s cubic-bezier(.4,0,.2,1)'
        holderH.value = toolbarH()
      })
    }
  },
)

// toolbar 回位时(pinned=false),holder 瞬时消失,抵消 toolbar 回来带来的内容下移
watch(
  () => pinned?.value,
  (val) => {
    if (!val && !props.always) {
      if (holderEl.value) holderEl.value.style.transition = 'none'
      holderH.value = 0
    }
  },
)
</script>

<style scoped>
.toolbar-holder {
  overflow: hidden;
}
/* 物品定位顶栏容器样式(原 Item.vue scoped,Teleport 后元素带 PageToolbar data-v,需在此定义) */
.fp-topbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
}
/* 小游戏页顶栏容器样式(返回+全屏,与物品定位 .fp-topbar 同构) */
.game-topbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
}
</style>
