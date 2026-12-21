<!-- 日程内容只读/勾选视图:把存储文本按行渲染成富文本;`- [ ]` / `- [x]` 行显示为可点选并划掉的条目 -->
<template>
  <div class="sched-content">
    <template v-for="(line, index) in lines" :key="index">
      <div v-if="line.type === 'task'" class="sc-task" :class="{ done: line.checked }">
        <el-checkbox :model-value="line.checked" :disabled="!interactive" @change="(checked) => onToggle(index, checked)" />
        <span class="sc-task-text" v-html="line.html"></span>
      </div>
      <div v-else-if="line.text" class="sc-line" v-html="line.html"></div>
      <div v-else class="sc-blank" aria-hidden="true"></div>
    </template>
  </div>
</template>

<script setup>
// 勾选状态写回 `- [x]` / `- [ ]`,由上层持久化;只读/未登录时复选框禁用
import { computed } from 'vue'
import { renderInlineMarkdown } from '@/utils/markdown'
import { parseScheduleContent, toggleScheduleTask } from '@/utils/scheduleContent'

const props = defineProps({
  content: { type: String, default: '' },
  /** 是否允许点击勾选(只读条目/游客为 false) */
  interactive: { type: Boolean, default: false },
})
const emit = defineEmits(['toggle'])

const lines = computed(() => parseScheduleContent(props.content).map((line) => ({ ...line, html: renderInlineMarkdown(line.text || '') })))

const onToggle = (index, checked) => {
  if (!props.interactive) return
  const next = toggleScheduleTask(props.content, index, checked)
  emit('toggle', { index, checked: !!checked, content: next })
}
</script>

<style scoped>
.sched-content {
  min-width: 0;
  display: grid;
  gap: 4px;
  font-size: 13px;
  line-height: 1.65;
  color: var(--color-text);
}
.sc-line {
  word-break: break-word;
  white-space: pre-wrap;
}
.sc-task {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  min-width: 0;
}
.sc-task :deep(.el-checkbox) {
  height: 21px;
  margin-right: 0;
  flex-shrink: 0;
}
.sc-task-text {
  flex: 1;
  min-width: 0;
  word-break: break-word;
  white-space: pre-wrap;
  padding-top: 1px;
}
.sc-task.done .sc-task-text {
  text-decoration: line-through;
  color: var(--color-text-secondary);
}
.sc-blank {
  height: 8px;
}
</style>
