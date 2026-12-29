<!-- 替代横向堆叠的近期胶囊，始终保留查看全部的入口。 -->
<template>
  <button type="button" class="upcoming" @click="$emit('browse')">
    <el-icon><Clock /></el-icon>{{ $t('schedule.agenda.next') }}<el-icon><ArrowRight /></el-icon>
  </button>
  <button v-if="next" type="button" class="upcoming up-next" @click="$emit('pick', next)">
    <span>{{ dateLabel(next.date) }} {{ next.time?.slice(0, 5) }}</span
    ><span class="up-title">{{ next.title }}</span>
  </button>
  <button type="button" class="upcoming" @click="$emit('waiting')">
    <el-icon><FolderOpened /></el-icon>{{ $t('schedule.undated') }}<strong v-if="waiting">{{ waiting }}</strong>
  </button>
</template>
<script setup>
import { computed } from 'vue'
import { Clock, ArrowRight, FolderOpened } from '@element-plus/icons-vue'
import { useI18n } from 'vue-i18n'
import { addDays } from '@/utils/scheduleCalendar'
const props = defineProps({
  items: { type: Array, required: true },
  waiting: { type: Number, default: 0 },
  today: { type: String, required: true },
  clock: { type: String, required: true },
})
defineEmits(['pick', 'browse', 'waiting'])
const { t } = useI18n()
const next = computed(() =>
  props.items.find((it) => it.time && (it.date > props.today || (it.date === props.today && it.time.slice(0, 5) >= props.clock))),
)
const dateLabel = (date) =>
  date === props.today ? t('schedule.upcomingToday') : date === addDays(props.today, 1) ? t('schedule.upcomingTomorrow') : date.slice(5)
</script>
<style scoped>
.upcoming {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 44px;
  color: var(--leaf-ink);
  font: inherit;
  font-size: 13px;
  background: transparent;
  border: 0;
  border-radius: 8px;
  padding: 0 5px;
  cursor: pointer;
}
.upcoming:hover {
  background: var(--leaf-wash);
}
.upcoming:last-of-type {
  margin-left: auto;
}
.up-next {
  min-width: 0;
  flex: 1;
  white-space: nowrap;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.up-title {
  overflow: hidden;
  text-overflow: ellipsis;
}
@container (max-width:500px) {
  .up-next {
    display: none;
  }
  .upcoming {
    padding: 0 2px;
    gap: 3px;
    font-size: 12px;
  }
  .upcoming:first-child {
    margin-right: auto;
  }
}
</style>
