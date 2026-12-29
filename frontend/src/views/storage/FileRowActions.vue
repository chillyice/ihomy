<template>
  <el-button
    v-if="compact"
    size="small"
    text
    class="file-more"
    aria-haspopup="menu"
    :aria-label="$t('common.more') + ' · ' + name"
    :title="$t('common.more')"
    @click.stop="$emit('open', $event)"
    ><el-icon><MoreFilled /></el-icon
  ></el-button>
  <template v-else>
    <el-tooltip :trigger-keys="[]" v-for="it in items" :key="it.key" :content="it.label" placement="top" :show-after="300">
      <el-button size="small" text :aria-label="it.label + ' · ' + name" @click.stop="it.run()">
        <el-icon><component :is="it.icon" /></el-icon>
      </el-button>
    </el-tooltip>
  </template>
</template>

<script setup>
import { MoreFilled } from '@element-plus/icons-vue'
defineProps({ compact: Boolean, name: String, items: { type: Array, required: true } })
defineEmits(['open'])
</script>

<style scoped>
.file-more.el-button {
  min-width: 44px;
  min-height: 44px;
  font-size: 17px;
}
</style>
