<template>
  <header class="hs-now hs-page-head">
    <div class="hs-now-top">
      <img v-if="art" class="hs-yard-page-art" :src="art" alt="" width="36" height="36" />
      <div class="hs-now-text">
        <b class="hs-now-title">{{ title }}</b>
        <span v-if="desc" class="hs-now-sub">{{ desc }}</span>
      </div>
      <slot />
    </div>
    <slot name="extra" />
  </header>
</template>

<script setup>
// 院中事务通用页头:图标 + 页面名 + 一句简述,右侧放状态胶囊或操作按钮
defineProps({
  art: { type: String, default: '' },
  title: { type: String, required: true },
  desc: { type: String, default: '' },
})
</script>
