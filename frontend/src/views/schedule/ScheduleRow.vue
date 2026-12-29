<!-- 日程单行:类型/来源徽标 + 时刻 + 标题 + 提醒/循环提示 + 完成控件 + 编辑/删除。
     月历的当日详情与清单模式共用,避免两处各写一份行渲染。
     贷款还款/理财到期/食材到期是只读来源:只显示来源徽标与提示,可点击跳原页面,无勾选/编辑/删除。
     清单保留类型徽标，选中日简化普通日程的重复标签。 -->
<template>
  <SwipeRow class="sched-swipe" :left-actions="leftActions" :right-actions="rightActions" :menu-items="menuItems" @action="onAction">
    <template #default="{ openMenu }">
      <div
        class="sched-row"
        :class="{ done, 'read-only': readOnly, simple, occasion: item.kind === 'ANNIVERSARY' }"
        v-a11y-click
        @click="$emit('open', item)"
      >
        <span class="sched-time">
          <el-icon v-if="item.kind === 'ANNIVERSARY'" size="18"><Present /></el-icon>
          <template v-else>{{ item.time?.slice(0, 5) || $t('schedule.allDay') }}</template>
        </span>
        <span class="sched-copy">
          <span v-if="simple" class="kind-label">{{ badgeText }}</span>
          <span class="sched-title">{{ item.title }}</span>
          <span v-if="!simple || hint || doneTag" class="sched-info">
            <span v-if="!simple" class="sched-badge" :class="badgeClass">{{ badgeText }}</span>
            <span v-if="hint" class="sched-hint">{{ hint }}</span>
            <span v-if="doneTag" class="sched-done">{{ doneTag }}</span>
          </span>
        </span>
        <span v-if="menuItems.length" class="sched-actions" @click.stop>
          <el-checkbox v-if="checkable" :aria-label="toggleLabel" :model-value="done" @change="onCheck" />
          <!-- 长按菜单的等价按钮(D4):没有可执行项时不显示,避免弹出空菜单 -->
          <el-tooltip :trigger-keys="[]" v-if="menuItems.length" :content="$t('common.more')" placement="top" :show-after="300">
            <el-button size="small" text :aria-label="$t('common.more')" @click.stop="openMenu($event)"
              ><el-icon><MoreFilled /></el-icon
            ></el-button>
          </el-tooltip>
        </span>
      </div>
    </template>
  </SwipeRow>
</template>

<script setup>
// 完成控件只给「提醒 / 每日任务 / 计划子任务」;纪念日、事项、计划走详情或跳原页;
// 只读来源(贷款/理财/食材)没有完成语义,一律不给勾选与改删。
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Present, MoreFilled } from '@element-plus/icons-vue'
import { typeOfKind } from '@/utils/scheduleType'
import { isReadOnlySource, sourceOf } from '@/utils/scheduleSource'
import { haptic } from '@/utils/haptics'
import SwipeRow from '@/components/ui/SwipeRow.vue'

const props = defineProps({
  /** /schedule/events 的一项 */
  item: { type: Object, required: true },
  /** 对应表的完整记录(纪念日看提前提醒天数,计划看子任务等),可为空 */
  record: { type: Object, default: null },
  /** 游客不显示编辑/删除 */
  canEdit: { type: Boolean, default: true },
  inDay: Boolean,
})
const emit = defineEmits(['open', 'edit', 'delete', 'toggle', 'toggle-task'])
const { t } = useI18n()

const type = computed(() => typeOfKind(props.item.kind))
// 只读来源(贷款/理财/食材/设备日历)+ 亲友圈分享来的条目:都只展示,不可改删/勾完成
const readOnly = computed(() => isReadOnlySource(props.item) || !!props.item.readOnly || !!props.record?.readOnly)
// 选中日里，礼物图标和时刻已能辨认常规事项。保留读屏类型和分享来源。
const simple = computed(() => props.inDay && !readOnly.value && ['ANNIVERSARY', 'REMINDER', 'ITEM'].includes(props.item.kind))
const sharedFrom = computed(() => props.item.sharedFrom || props.record?.sharedFrom || null)
const badgeText = computed(() =>
  isReadOnlySource(props.item) ? t('schedule.source.' + sourceOf(props.item)) : t('schedule.type.' + type.value),
)
const badgeClass = computed(() => (isReadOnlySource(props.item) ? sourceOf(props.item).toLowerCase() : type.value.toLowerCase()))

const REPEAT_KEY = { DAILY: 'repeatDaily', WEEKLY: 'repeatWeekly', MONTHLY: 'repeatMonthly', YEARLY: 'repeatYearly' }

// 提示优先级:分享来源 > 纪念日提前提醒 > 贷款期次 > 循环周期(当天时刻已在左侧显示)
const hint = computed(() => {
  if (sharedFrom.value) {
    return t('audience.sharedFrom', { name: sharedFrom.value.alias || sharedFrom.value.familyName || '' })
  }
  if (props.item.kind === 'ANNIVERSARY' && props.record?.remindDaysBefore > 0) {
    return t('schedule.remindAdvance', { n: props.record.remindDaysBefore })
  }
  if (readOnly.value && props.item.kind === 'LOAN' && props.item.period) {
    return t('schedule.source.loanPeriod', { n: props.item.period })
  }
  const calendar = props.item.calendar || props.record?.calendar
  if (props.item.repeat) {
    if (calendar === 'lunar' && props.item.repeat === 'MONTHLY') return t('schedule.dialog.repeatLunarMonthly')
    if (calendar === 'lunar' && props.item.repeat === 'YEARLY') return t('schedule.dialog.repeatLunarYearly')
    const key = REPEAT_KEY[props.item.repeat]
    return key ? t('schedule.dialog.' + key) : ''
  }
  if (props.record?.recurring === 'MONTHLY') {
    return calendar === 'lunar' ? t('schedule.dialog.repeatLunarMonthly') : t('schedule.dialog.repeatMonthly')
  }
  return ''
})

const done = computed(() => {
  if (props.item.kind === 'TASK') return !!props.item.done
  if (props.item.kind === 'REMINDER') return !!props.item.done
  if (props.item.kind === 'PLAN_TASK') return !!props.item.done
  return false
})

const doneTag = computed(() => {
  if (!done.value) return ''
  // 循环提醒的完成态按日记录:只有当天才说「今日已完成」,回看往日说「已完成」
  return props.item.kind === 'TASK' && props.item.doneToday ? t('schedule.doneToday') : t('schedule.done')
})

const checkable = computed(() => props.canEdit && !readOnly.value && ['REMINDER', 'TASK', 'PLAN_TASK'].includes(props.item.kind))
const editable = computed(() => props.canEdit && !readOnly.value && ['REMINDER', 'TASK', 'ANNIVERSARY', 'PLAN'].includes(props.item.kind))
const deletable = computed(() => props.canEdit && !readOnly.value && props.item.kind !== 'PLAN_TASK')

const onCheck = () => {
  haptic('tap')
  if (props.item.kind === 'PLAN_TASK') emit('toggle-task', props.item)
  else emit('toggle', props.item)
}

// 长按菜单与左右滑动共用同一份动作清单;删除的二次确认由父页统一做。
const toggleLabel = computed(() => (done.value ? t('schedule.actionUndone') : t('schedule.actionDone')))
const leftActions = computed(() => (checkable.value ? [{ key: 'toggle', label: toggleLabel.value, type: 'success' }] : []))
const rightActions = computed(() => (deletable.value ? [{ key: 'delete', label: t('common.delete'), type: 'danger' }] : []))
const menuItems = computed(() => {
  const items = []
  if (checkable.value) items.push({ key: 'toggle', label: toggleLabel.value })
  if (editable.value) items.push({ key: 'edit', label: t('common.edit') })
  if (deletable.value) items.push({ key: 'delete', label: t('common.delete'), type: 'danger' })
  return items
})
const onAction = (item) => {
  if (item.key === 'toggle') onCheck()
  else if (item.key === 'edit') emit('edit', props.item)
  else if (item.key === 'delete') emit('delete', props.item)
}
</script>

<style scoped>
/* 手势外壳跟行同圆角:左滑露出的操作区被同一圈裁切,不会露出直角 */
.sched-swipe {
  border-radius: 10px;
}
.sched-swipe :deep(.swipe-actions) {
  /* 避免下层操作的颜色穿过圆角抗锯齿边缘。 */
  inset-block: 1px;
  clip-path: inset(0 1px round 10px);
}
.kind-label {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
}
.sched-row.simple {
  padding-block: 5px;
  min-height: 52px;
}
.sched-row.simple .sched-title {
  font-size: 15px;
}
.sched-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 6px;
  border-radius: 10px;
  background: var(--color-card);
  border: 1px solid transparent;
  min-width: 0;
  cursor: pointer;
}
.sched-row.done .sched-title {
  color: var(--color-text-secondary);
}
.sched-row.occasion {
  background: color-mix(in srgb, var(--color-accent) 8%, var(--color-card));
  color: var(--color-accent);
}
.sched-row.occasion .sched-title,
.sched-row.occasion .sched-time {
  color: var(--color-accent);
}
.sched-row.occasion .sched-time {
  display: flex;
  justify-content: center;
}
.sched-copy {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  gap: 4px;
  overflow-wrap: anywhere;
}
.sched-info {
  display: flex;
  gap: 3px 7px;
  align-items: center;
  flex-wrap: wrap;
}
.sched-time {
  text-align: center;
}

/* 只读来源(贷款/理财/食材):虚线边提示「这里只看看,改要去原页面」,配色沿用主题不另起色板 */
.sched-row.read-only {
  border-color: var(--color-border);
  border-style: dashed;
}
.sched-row.done .sched-title {
  text-decoration: line-through;
}
.sched-badge {
  flex-shrink: 0;
  font-size: 11px;
  line-height: 18px;
  padding: 0 8px;
  border-radius: 9px;
  background: rgba(var(--color-brand-rgb), 0.16);
  color: var(--color-brand-hover);
  white-space: nowrap;
}
.sched-badge.anniversary {
  background: rgba(230, 162, 60, 0.16);
  color: var(--color-warning);
}
.sched-badge.task {
  background: rgba(168, 72, 58, 0.12);
  color: var(--color-accent);
}
.sched-badge.plan {
  background: rgba(31, 58, 95, 0.08);
  color: var(--color-text-secondary);
}
.sched-badge.loan {
  background: rgba(31, 107, 74, 0.14);
  color: #2c7a58;
}
.sched-badge.finance {
  background: rgba(108, 76, 158, 0.14);
  color: #6b4c9e;
}
.sched-badge.item_expiry {
  background: rgba(122, 138, 40, 0.16);
  color: #6d7c1f;
}
.sched-badge.record {
  background: rgba(64, 120, 160, 0.14);
  color: #3d7ea6;
}
/* 暮色:半透明底不变,只把固定深色文字提亮一档,保证深色卡片上可读 */
html.dark .sched-badge.anniversary {
  color: #e8c06a;
}
html.dark .sched-badge.loan {
  color: #6fc79c;
}
html.dark .sched-badge.finance {
  color: #b79ae0;
}
html.dark .sched-badge.record {
  color: #8cc0e0;
}
html.dark .sched-badge.item_expiry {
  color: #b3c45c;
}
.sched-time {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
  font-size: 13px;
  color: var(--color-brand-hover);
  min-width: 40px;
}
.sched-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
  min-width: 0;
  line-height: 1.55;
  white-space: normal;
}
.sched-hint,
.sched-done {
  min-width: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.sched-done {
  color: var(--color-brand-hover);
}
.sched-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.sched-actions :deep(.el-button) {
  padding: 4px 5px;
}

.sched-actions :deep(.el-button),
.sched-actions :deep(.el-checkbox) {
  min-width: 34px;
  min-height: 34px;
  justify-content: center;
  margin: 0;
}
@media (any-pointer: coarse), (max-width: 768px) {
  .sched-row {
    gap: 6px;
    padding: 7px 0;
  }
  .sched-actions :deep(.el-button),
  .sched-actions :deep(.el-checkbox) {
    min-width: 44px;
    min-height: 44px;
  }
}
@media (min-width: 1000px) {
  .list-group .sched-copy {
    flex-direction: row;
    align-items: center;
    gap: 12px;
  }
}
</style>
