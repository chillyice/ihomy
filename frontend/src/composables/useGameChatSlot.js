import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'

// 单人游戏为收起态聊天保留一个可见位置。房间继续由牌桌管理，非游戏页仍用个人位置。
const activeSlot = shallowRef(null)

export function useGameChatSlot() {
  const slot = shallowRef(null)
  onMounted(() => {
    activeSlot.value = slot.value
  })
  onBeforeUnmount(() => {
    if (activeSlot.value === slot.value) activeSlot.value = null
  })
  return slot
}

export function useGameChatDock(dragging, pinnedRoom) {
  const detached = ref(false)
  watch(
    activeSlot,
    () => {
      detached.value = false
    },
    { flush: 'sync' },
  )
  watch(
    dragging,
    (moving) => {
      if (moving && activeSlot.value) detached.value = true
    },
    { flush: 'sync' },
  )
  return computed(() => (pinnedRoom.value || detached.value ? null : activeSlot.value))
}
