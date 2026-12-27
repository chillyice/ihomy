<template>
  <ul class="book-manager-list">
    <li v-for="row in rows" :key="row.id" class="book-manager-row">
      <div class="summary">
        <strong><slot name="title" :row="row" /></strong>
        <b><slot name="amount" :row="row" /></b>
      </div>
      <div class="details">
        <slot :row="row" />
        <div v-if="row.note">{{ row.note }}</div>
      </div>
      <div class="commands">
        <el-button text @click="$emit('edit', row)">{{ $t('common.edit') }}</el-button>
        <el-button text type="danger" @click="$emit('delete', row)">{{ $t('common.delete') }}</el-button>
      </div>
    </li>
  </ul>
</template>

<script setup>
defineProps({ rows: { type: Array, required: true } })
defineEmits(['edit', 'delete'])
</script>

<style scoped>
.book-manager-list {
  list-style: none;
  padding: 0;
  margin: 0;
}
.book-manager-row {
  padding: 12px 0 4px;
  border-top: 1px solid var(--color-border);
  overflow-wrap: anywhere;
}
.summary,
.commands {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 4px 12px;
}
.summary {
  justify-content: space-between;
  color: var(--color-text-primary);
  font-size: 15px;
  font-variant-numeric: tabular-nums;
}
.details {
  margin-top: 4px;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.5;
}
.commands {
  justify-content: flex-end;
}
.commands .el-button {
  min-height: 44px;
  min-width: 44px;
  margin-left: 0;
}
</style>
