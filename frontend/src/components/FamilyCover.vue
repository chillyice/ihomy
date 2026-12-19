<template>
  <el-avatar v-if="size" v-bind="$attrs" :size="size" shape="square" :src="image || undefined" :alt="alt"><slot /></el-avatar>
  <img v-else-if="image || fallback" v-bind="$attrs" :key="image" :src="image || fallback" :alt="alt" @error="image = ''" />
  <slot v-else />
</template>

<script setup>
import { useFamilyCover } from '@/composables/useFamilyCover'

defineOptions({ inheritAttrs: false })
const props = defineProps({
  src: String,
  alt: { type: String, default: '' },
  fallback: String,
  size: Number,
})
const image = useFamilyCover(() => props.src)
</script>
