<template>
  <div class="place-actions">
    <el-tooltip v-if="canShare && !row.shared" :content="$t('item.shareHouse')" placement="top" :show-after="300">
      <el-button text :aria-label="$t('item.shareHouse') + ' ' + row.name" @click="$emit('share', row)"
        ><el-icon><Share /></el-icon
      ></el-button>
    </el-tooltip>
    <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
      <el-button text :aria-label="$t('common.edit') + ' ' + row.name" @click="$emit('edit', row)"
        ><el-icon><Edit /></el-icon
      ></el-button>
    </el-tooltip>
    <el-tooltip v-if="!row.shared" :content="$t('common.delete')" placement="top" :show-after="300">
      <el-button text type="danger" :aria-label="$t('common.delete') + ' ' + row.name" @click="$emit('remove', row)"
        ><el-icon><Delete /></el-icon
      ></el-button>
    </el-tooltip>
  </div>
</template>

<script setup>
import { Edit, Delete, Share } from '@element-plus/icons-vue'
defineProps({ row: { type: Object, required: true }, canShare: Boolean })
defineEmits(['edit', 'remove', 'share'])
</script>

<style scoped>
.place-actions {
  display: flex;
  align-items: center;
  gap: 2px;
}
.place-actions :deep(.el-button) {
  margin: 0;
  min-width: 36px;
  min-height: 36px;
  padding: 0;
}
.place-actions :deep(.el-icon) {
  font-size: 16px;
}
.place-card .place-actions :deep(.el-button) {
  min-width: 44px;
  min-height: 44px;
}
</style>
