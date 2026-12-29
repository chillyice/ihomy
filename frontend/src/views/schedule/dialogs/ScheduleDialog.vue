<!-- 统一新增/编辑弹窗:只问日期(可空)、循环、提醒三件事,顶部实时显示推导出的类型。
     保存按 utils/scheduleType.classify 路由到既有接口(计划/提醒/纪念日),后端不做分类推断。 -->
<template>
  <el-dialog
    v-model="visible"
    append-to-body
    :title="isEdit ? $t('schedule.dialog.edit') : $t('schedule.dialog.create')"
    :show-close="!saving"
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving && !contentExpanded"
    width="min(480px, calc(100% - 24px))"
  >
    <div class="type-line">
      <span class="type-text">{{ $t('schedule.dialog.typeBadge', { type: typeText }) }}</span>
      <el-tag size="small">{{ typeText }}</el-tag>
    </div>

    <el-alert v-if="pendingShare" :title="$t('audience.saveFailed')" type="warning" :closable="false" show-icon />
    <el-form v-else :model="form" label-position="top" :disabled="saving">
      <el-form-item :label="$t('schedule.dialog.title')">
        <el-input v-model="form.title" maxlength="100" :placeholder="$t('schedule.dialog.titlePlaceholder')" />
      </el-form-item>
      <el-form-item v-if="showDatePicker" :label="$t('schedule.dialog.date')">
        <el-date-picker v-model="form.date" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        <div class="field-hint">{{ $t('schedule.dialog.dateOptional') }}</div>
      </el-form-item>

      <el-form-item :label="$t('schedule.dialog.remind')">
        <el-select v-model="form.remind" style="width: 100%">
          <el-option v-for="r in remindOptions" :key="r" :label="remindText(r)" :value="r" />
        </el-select>
      </el-form-item>

      <div v-if="form.remind !== 'NONE'" class="form-row">
        <el-form-item v-if="form.remind === 'ADVANCE'" :label="$t('schedule.dialog.advanceDays')">
          <el-select v-model="form.advanceDays" style="width: 100%">
            <el-option v-for="d in 30" :key="d" :label="$t('schedule.dialog.advanceDaysOption', { n: d })" :value="d" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('schedule.dialog.time')">
          <el-time-picker v-model="form.time" value-format="HH:mm" format="HH:mm" style="width: 100%" />
        </el-form-item>
      </div>

      <el-button v-if="!isEdit" class="extra-toggle" text :aria-expanded="extra" @click="extra = !extra">
        {{ $t(extra ? 'schedule.agenda.less' : 'schedule.agenda.more') }} <el-icon><ArrowUp v-if="extra" /><ArrowDown v-else /></el-icon>
      </el-button>
      <div v-show="isEdit || extra">
        <el-form-item :label="$t('schedule.dialog.content')">
          <ScheduleContentEditor
            ref="contentEditorRef"
            v-model="form.content"
            :maxlength="500"
            :placeholder="$t('schedule.dialog.contentPlaceholder')"
            @expanded-change="contentExpanded = $event"
          />
        </el-form-item>

        <el-form-item :label="$t('schedule.dialog.calendar')">
          <el-radio-group v-model="form.calendar" @change="onCalendarChange">
            <el-radio value="solar">{{ $t('schedule.dialog.solar') }}</el-radio>
            <el-radio value="lunar">{{ $t('schedule.dialog.lunar') }}</el-radio>
          </el-radio-group>
          <div class="field-hint">{{ $t('schedule.dialog.lunarScopeHint') }}</div>
        </el-form-item>

        <!-- 阳历:每年用月日选择器,每月只选日号（每月同日重复） -->
        <template v-if="form.calendar === 'solar' && showMonthDay">
          <div v-if="!monthlyDayOnly" class="form-row">
            <el-form-item :label="$t('schedule.dialog.monthLabel')">
              <el-select v-model="form.month" style="width: 100%" @change="clampDay">
                <el-option v-for="m in 12" :key="m" :label="$t('schedule.dialog.monthOption', { n: m })" :value="m" />
              </el-select>
            </el-form-item>
            <el-form-item :label="$t('schedule.dialog.dayLabel')">
              <el-select v-model="form.day" style="width: 100%">
                <el-option v-for="d in dayOptions" :key="d" :label="$t('schedule.dialog.dayOption', { n: d })" :value="d" />
              </el-select>
            </el-form-item>
          </div>
          <el-form-item v-else :label="$t('schedule.dialog.dayLabel')">
            <el-select v-model="form.day" style="width: 100%">
              <el-option v-for="d in dayOptions" :key="d" :label="$t('schedule.dialog.dayOption', { n: d })" :value="d" />
            </el-select>
          </el-form-item>
        </template>

        <!-- 农历:按农历年月日选择并换算公历;每月只选农历日号(遇闰月不触发) -->
        <template v-if="form.calendar === 'lunar'">
          <div v-if="showLunarYear" class="form-row">
            <el-form-item :label="$t('schedule.dialog.lunarYearLabel')">
              <el-select v-model="form.lunarYear" filterable style="width: 100%" @change="onLunarFieldChange">
                <el-option v-for="y in lunarYearOptions" :key="y" :label="$t('schedule.dialog.lunarYearOption', { n: y })" :value="y" />
              </el-select>
            </el-form-item>
            <el-form-item :label="$t('schedule.dialog.monthLabel')">
              <el-select v-model="form.month" style="width: 100%" @change="onLunarMonthChange">
                <el-option v-for="m in 12" :key="m" :label="$t('schedule.dialog.monthOption', { n: m })" :value="m" />
              </el-select>
            </el-form-item>
          </div>
          <el-form-item v-if="showLunarYear" :label="$t('schedule.dialog.dayLabel')">
            <el-select v-model="form.day" style="width: 100%" @change="onLunarFieldChange">
              <el-option v-for="d in dayOptions" :key="d" :label="$t('schedule.dialog.dayOption', { n: d })" :value="d" />
            </el-select>
          </el-form-item>
          <div v-else-if="!monthlyDayOnly" class="form-row">
            <el-form-item :label="$t('schedule.dialog.monthLabel')">
              <el-select v-model="form.month" style="width: 100%" @change="clampDay">
                <el-option v-for="m in 12" :key="m" :label="$t('schedule.dialog.monthOption', { n: m })" :value="m" />
              </el-select>
            </el-form-item>
            <el-form-item :label="$t('schedule.dialog.dayLabel')">
              <el-select v-model="form.day" style="width: 100%">
                <el-option v-for="d in dayOptions" :key="d" :label="$t('schedule.dialog.dayOption', { n: d })" :value="d" />
              </el-select>
            </el-form-item>
          </div>
          <el-form-item v-else :label="$t('schedule.dialog.dayLabel')">
            <el-select v-model="form.day" style="width: 100%">
              <el-option v-for="d in dayOptions" :key="d" :label="$t('schedule.dialog.dayOption', { n: d })" :value="d" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="showLunarLeap" :label="$t('schedule.dialog.leapMonth')">
            <el-switch v-model="form.isLeap" :active-value="1" :inactive-value="0" @change="onLunarFieldChange" />
          </el-form-item>
          <div v-if="showLunarYear && form.date" class="field-hint">
            {{ $t('schedule.dialog.lunarConverted', { date: form.date }) }}
          </div>
        </template>

        <el-form-item :label="$t('schedule.dialog.repeat')">
          <el-select v-model="form.repeat" style="width: 100%" @change="onRepeatChange">
            <el-option v-for="r in repeatOptions" :key="r" :label="repeatText(r)" :value="r" />
          </el-select>
          <div v-if="form.repeat !== 'NONE'" class="field-hint">
            {{ $t(form.calendar === 'lunar' ? 'schedule.dialog.repeatHintLunar' : 'schedule.dialog.repeatHint') }}
          </div>
        </el-form-item>

        <el-form-item v-if="kind === 'ANNIVERSARY'" :label="$t('schedule.dialog.members')">
          <el-select
            v-model="form.memberIds"
            multiple
            collapse-tags
            collapse-tags-tooltip
            clearable
            :placeholder="$t('schedule.dialog.membersPlaceholder')"
            style="width: 100%"
          >
            <el-option v-for="m in members" :key="m.id" :label="m.nickname || m.username" :value="m.id" />
          </el-select>
        </el-form-item>

        <!-- 提醒方式:仅「提醒/每日任务」可配,默认不选=App 内提醒,记住上次选择 -->
        <el-form-item v-if="showNotifyChannels" :label="$t('schedule.dialog.notifyChannels')">
          <el-checkbox-group v-model="form.notifyChannels">
            <el-checkbox value="EMAIL" :label="$t('schedule.dialog.notifyEmail')" />
            <el-checkbox value="APP" :label="$t('schedule.dialog.notifyApp')" />
          </el-checkbox-group>
          <div class="field-hint">{{ $t('schedule.dialog.notifyHint') }}</div>
        </el-form-item>

        <div v-if="planReminderHint" class="field-hint">{{ planReminderHint }}</div>
        <!-- 「给谁看」:纪念日/提醒可分享到亲友圈;计划与待办(计划本身)不参与分享 -->
        <div v-if="shareable && audience.state.loaded" class="audience-block">
          <AudiencePicker v-if="audience.state.canShare" v-model="audience.state.selected" :families="audience.state.families" />
          <p v-else class="field-hint">{{ $t('audience.canShareFalse') }}</p>
        </div>
        <div v-if="isEdit" class="field-hint">{{ $t('schedule.dialog.lockType') }}</div>
      </div>
    </el-form>

    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ $t(pendingShare ? 'common.close' : 'common.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" @click="pendingShare ? submit() : onSave()">{{
        $t(pendingShare ? 'common.retry' : 'common.save')
      }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
// 表单始终只保留「标题/内容/日期/循环/提醒」这些原始开关,分类由 computed 推导;
// 编辑态锁住循环与提醒方式的可选范围,避免跨表搬迁导致数据丢失
import { computed, reactive, ref, watch } from 'vue'
import { ArrowDown, ArrowUp } from '@element-plus/icons-vue'
import { useScheduleSave } from '@/composables/useScheduleSave'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { anniversaryApi, planApi, publicApi, reminderApi } from '@/api'
import { classify, REPEAT, REPEAT_OPTIONS } from '@/utils/scheduleType'
import { isDateString, todayString } from '@/utils/scheduleCalendar'
import { loadLastChannels, normalizeChannels, saveLastChannels } from '@/utils/notifyChannels'
import { useAudience } from '@/composables/useAudience'
import AudiencePicker from '@/components/common/AudiencePicker.vue'
import ScheduleContentEditor from '../ScheduleContentEditor.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  initialDraft: { type: Object, default: null },
  /** 编辑:{ kind, record };新建为 null */
  item: { type: Object, default: null },
  /** 新建时的默认日期(点某日新增时带入) */
  initialTitle: { type: String, default: '' },
  defaultDate: { type: String, default: '' },
  members: { type: Array, default: () => [] },
})
const emit = defineEmits(['update:modelValue', 'saved'])
const { t } = useI18n()

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})
const { saving, pendingShare, submit, reset } = useScheduleSave(
  saveAudience,
  (saved) => emit('saved', saved),
  () => {
    ElMessage.success(t('schedule.dialog.saved'))
    visible.value = false
  },
)

const pad2 = (n) => String(n).padStart(2, '0')

const blank = () => {
  const today = props.defaultDate && isDateString(props.defaultDate) ? props.defaultDate : todayString()
  const [, m, d] = today.split('-').map(Number)
  return {
    id: null,
    title: '',
    content: '',
    date: today,
    repeat: REPEAT.NONE,
    remind: 'NONE',
    // 新建时沿用本机上次选择(首次为空=默认不选);编辑由 fill 覆盖成该条记录的值
    notifyChannels: loadLastChannels(),
    time: '08:00',
    advanceDays: 3,
    calendar: 'solar',
    lunarYear: Number(today.slice(0, 4)),
    month: m,
    day: d,
    isLeap: 0,
    memberIds: [],
    /** 编辑计划时,原计划已存在托管提醒:保留不动,只提示 */
    planRemindTime: '',
    initialDate: '',
  }
}

const form = reactive(blank())
const contentEditorRef = ref(null)
const contentExpanded = ref(false)

// 从完整记录回填表单:ONCE 映射成 NONE,按历法取农历或公历月日
const fill = (it) => {
  const base = blank()
  if (!it) return base
  const { kind, record } = it
  if (kind === 'ANNIVERSARY') {
    return {
      ...base,
      id: record.id,
      title: record.name || '',
      repeat: record.recurring === 'MONTHLY' ? REPEAT.MONTHLY : REPEAT.YEARLY,
      calendar: record.calendar || 'solar',
      month: record.month || 1,
      day: record.day || 1,
      isLeap: record.isLeap || 0,
      remind: (record.remindDaysBefore || 0) > 0 ? 'ADVANCE' : 'NONE',
      advanceDays: record.remindDaysBefore || 3,
      time: record.remindTime ? String(record.remindTime).slice(0, 5) : '08:00',
      memberIds: Array.isArray(record.memberIds) ? [...record.memberIds] : [],
    }
  }
  if (kind === 'REMINDER' || kind === 'TASK') {
    // 循环提醒必须回填真实周期:否则每日/每周/每月任务打开编辑会显示「提醒」徽标,保存时还会退化成一次性
    const recurring = !!record.repeatType && record.repeatType !== 'ONCE'
    const yearly = record.repeatType === REPEAT.YEARLY
    const lunar = (record.calendar || 'solar') === 'lunar'
    let month = base.month
    let day = base.day
    if (lunar) {
      month = record.lunarMonth || base.month
      day = record.lunarDay || base.day
    } else if ((yearly || record.repeatType === REPEAT.MONTHLY) && record.remindDate) {
      // 阳历每年/每月从锚定公历日回填月日(每月只取日号)
      month = Number(record.remindDate.slice(5, 7))
      day = Number(record.remindDate.slice(8, 10))
    }
    return {
      ...base,
      id: record.id,
      title: record.title || '',
      content: record.content || '',
      date: record.remindDate || '',
      initialDate: record.remindDate || '',
      repeat: recurring ? record.repeatType : REPEAT.NONE,
      remind: 'ON_TIME',
      notifyChannels: normalizeChannels(record.notifyChannels),
      time: record.remindTime ? String(record.remindTime).slice(0, 5) : '08:00',
      calendar: lunar ? 'lunar' : 'solar',
      month,
      day,
      isLeap: record.isLeap || 0,
    }
  }
  // 计划 / 事项
  return {
    ...base,
    id: record.id,
    title: record.title || '',
    content: record.description || '',
    date: record.targetDate || '',
    initialDate: record.targetDate || '',
    calendar: record.calendar || 'solar',
    month: record.lunarMonth || base.month,
    day: record.lunarDay || base.day,
    isLeap: record.isLeap || 0,
    repeat: REPEAT.NONE,
    remind: 'NONE',
    planRemindTime: record.remindTime ? String(record.remindTime).slice(0, 5) : '',
  }
}

const extra = ref(false)
const readDraft = () =>
  saving.value || pendingShare.value
    ? null
    : {
        values: { ...form, memberIds: [...form.memberIds], notifyChannels: [...form.notifyChannels] },
        extra: extra.value,
        selected: [...audience.state.selected],
      }
defineExpose({ readDraft })
watch(
  () => props.modelValue,
  async (open) => {
    if (!open) {
      // 父弹窗被关闭时把内联编辑器一并收起
      contentEditorRef.value?.leaveExpanded?.()
      contentExpanded.value = false
      return
    }
    extra.value = false
    reset()
    Object.assign(form, fill(props.item))
    if (!props.item && props.initialTitle) form.title = props.initialTitle
    const draft = !props.item && props.initialDraft
    if (draft) {
      extra.value = draft.extra
      Object.assign(form, draft.values)
    }
    // 农历记录回显:完整日期按原公历日换算出农历年月日;每年/每月只补当前农历年(每月还补隐藏月份)
    if (form.calendar === 'lunar') {
      if (isFullLunar.value) await hydrateLunarFromDate()
      else await refreshLunarContext({ syncMonth: monthlyDayOnly.value })
    }
    // 编辑时载入该条已选的圈;新建只载圈列表(类型可能随表单变化,保存时再定)
    const editingType = !props.item ? 'reminder' : props.item.kind === 'ANNIVERSARY' ? 'anniversary' : 'reminder'
    await audience.load(props.item ? form.id : null, editingType)
    if (draft && audience.state.canShare) audience.state.selected = draft.selected
  },
)

const isEdit = computed(() => !!form.id)
const editingKind = computed(() => props.item?.kind || null)
const kind = computed(() =>
  classify({
    hasDate: form.repeat === REPEAT.YEARLY || form.repeat === REPEAT.MONTHLY || !!form.date,
    repeat: form.repeat,
    remind: form.remind,
  }),
)
const typeText = computed(() => t('schedule.type.' + kind.value))

// 只有落到 family_reminder 的类型(提醒/每日任务)才有「提醒方式」;纪念日提前提醒与计划不写这张表
const showNotifyChannels = computed(() => form.remind !== 'NONE' && (kind.value === 'REMINDER' || kind.value === 'TASK'))

// 「给谁看」:只有纪念日与提醒(family_anniversary / family_reminder)可分享,计划与待办不参与
const audience = useAudience('reminder')
const shareable = computed(() => ['ANNIVERSARY', 'REMINDER', 'TASK'].includes(kind.value))

// 每月循环统一只选日号:阳历按公历日号,农历按农历日号(遇闰月不触发)
const monthlyDayOnly = computed(() => form.repeat === REPEAT.MONTHLY)
// 每年循环与每月只选日号时用月/日选择器代替日期选择器
const showMonthDay = computed(() => form.repeat === REPEAT.YEARLY || monthlyDayOnly.value)
const showDatePicker = computed(() => form.calendar === 'solar' && !showMonthDay.value)
// 农历完整日期(计划/一次性/每日/每周)要选农历年月日再换算公历;每年/每月只取农历月日或日号
const isFullLunar = computed(() => !(form.repeat === REPEAT.YEARLY || monthlyDayOnly.value))
const showLunarYear = computed(() => form.calendar === 'lunar' && isFullLunar.value)
const showLunarLeap = computed(() => form.calendar === 'lunar' && !monthlyDayOnly.value)
const lunarYearOptions = Array.from({ length: 201 }, (_, i) => 1900 + i)

// 该月最大天数:农历每月最多 30;按日号循环的月份未选可给到 31;阳历按月份(2024 是闰年,2 月给到 29)。
// 已有值超界时保留在选项里,不静默改动旧数据
const maxDay = () => {
  if (form.calendar === 'lunar') return 30
  if (monthlyDayOnly.value) return 31
  return new Date(Date.UTC(2024, form.month, 0)).getUTCDate()
}
const dayOptions = computed(() => Math.max(maxDay(), form.day || 0))
const clampDay = () => {
  const max = maxDay()
  if (form.day > max) form.day = max
}

// 编辑态只允许同类型内调整:选项范围按原始分类收窄
const repeatOptions = computed(() => {
  const k = editingKind.value
  if (!k) return REPEAT_OPTIONS
  if (k === 'ANNIVERSARY') return [REPEAT.YEARLY, REPEAT.MONTHLY]
  if (k === 'TASK') return [REPEAT.DAILY, REPEAT.WEEKLY, REPEAT.MONTHLY, REPEAT.YEARLY]
  return [REPEAT.NONE]
})

const remindOptions = computed(() => {
  const k = editingKind.value
  if (!k) return form.repeat === REPEAT.YEARLY || form.repeat === REPEAT.MONTHLY ? ['NONE', 'ON_TIME', 'ADVANCE'] : ['NONE', 'ON_TIME']
  if (k === 'ANNIVERSARY') return ['NONE', 'ADVANCE']
  if (k === 'REMINDER' || k === 'TASK') return ['ON_TIME']
  return ['NONE']
})

// 提前提醒只对「每年/每月循环」有意义:切回其它周期时回落为不提醒。
// 用 @change 而不是 watch:程序化回填表单(打开编辑)不该触发这套联动
const onRepeatChange = async (r) => {
  // 循环必须有起点:没选日期时默认今天,避免出现「有周期但没有日期」的半截状态
  if (r !== REPEAT.NONE && r !== REPEAT.YEARLY && !form.date) form.date = todayString()
  if (r !== REPEAT.YEARLY && r !== REPEAT.MONTHLY && form.remind === 'ADVANCE' && !editingKind.value) form.remind = 'NONE'
  if (r === REPEAT.YEARLY && form.calendar === 'solar' && form.date) seedMonthDay()
  if (r === REPEAT.MONTHLY && form.calendar === 'solar' && form.date) form.day = Number(form.date.slice(8, 10))
  clampDay()
  // 农历从每年/每月切到完整日期(一次性/每日/每周)时,按已选农历月日重算公历日期
  if (form.calendar === 'lunar' && isFullLunar.value) await onLunarFieldChange()
}

const seedMonthDay = () => {
  if (!isDateString(form.date)) return
  form.month = Number(form.date.slice(5, 7))
  form.day = Number(form.date.slice(8, 10))
}

// 农历记录回显/切换历法时统一换算:公历 -> 农历字段(不改公历日期)
const applyLunar = (res) => {
  if (!res) return
  if (res.lunarYear) form.lunarYear = res.lunarYear
  if (res.lunarMonth) form.month = res.lunarMonth
  if (res.lunarDay) form.day = res.lunarDay
  form.isLeap = res.isLeap ? 1 : 0
}
const hydrateLunarFromDate = async () => {
  try {
    applyLunar(await publicApi.calendarConvert({ date: form.date || todayString() }))
  } catch {
    // 转换失败保留原值,保存时再校验
  }
}
// 农历每年/每月的隐藏农历年(以及每月隐藏的月份)补成当前农历年月,避免切到完整农历日期时用错年/月
const refreshLunarContext = async ({ syncMonth = false } = {}) => {
  try {
    const res = await publicApi.calendarConvert({ date: todayString() })
    if (res?.lunarYear) form.lunarYear = res.lunarYear
    if (syncMonth && res?.lunarMonth) form.month = res.lunarMonth
  } catch {
    // 取不到今天的农历时沿用当前月份锚点
  }
}
const convertLunarToSolar = async () => {
  const res = await publicApi.calendarConvert({
    year: form.lunarYear,
    month: form.month,
    day: form.day,
    leap: form.isLeap ? 1 : 0,
  })
  return res?.date || ''
}
const onLunarFieldChange = async () => {
  if (!showLunarYear.value) return
  try {
    const date = await convertLunarToSolar()
    if (date) form.date = date
  } catch {
    // 非法农历日期由保存时拦截(请求拦截器已提示)
  }
}
const onLunarMonthChange = () => {
  clampDay()
  onLunarFieldChange()
}

const onCalendarChange = async (c) => {
  if (c === 'solar') {
    // 上一态是农历完整日期:换算回公历写入日期;日期不存在时留在农历并提示
    if (isFullLunar.value) {
      try {
        const date = await convertLunarToSolar()
        if (!date) throw new Error('invalid-lunar')
        form.date = date
      } catch {
        form.calendar = 'lunar'
        return ElMessage.warning(t('schedule.dialog.invalidDate'))
      }
    }
    clampDay()
    return
  }
  // 切到农历:完整日期按当前公历日换算农历;每年/每月只补农历年(与隐藏月份),保留用户已选的月日
  if (isFullLunar.value) {
    if (!form.date) form.date = todayString()
    await hydrateLunarFromDate()
  } else {
    await refreshLunarContext({ syncMonth: monthlyDayOnly.value })
    if (monthlyDayOnly.value) form.isLeap = 0
  }
  clampDay()
}

const REPEAT_KEY = {
  [REPEAT.NONE]: 'repeatNone',
  [REPEAT.DAILY]: 'repeatDaily',
  [REPEAT.WEEKLY]: 'repeatWeekly',
  [REPEAT.MONTHLY]: 'repeatMonthly',
  [REPEAT.YEARLY]: 'repeatYearly',
}
const repeatText = (r) => {
  if (form.calendar === 'lunar' && r === REPEAT.MONTHLY) return t('schedule.dialog.repeatLunarMonthly')
  if (form.calendar === 'lunar' && r === REPEAT.YEARLY) return t('schedule.dialog.repeatLunarYearly')
  return t('schedule.dialog.' + (REPEAT_KEY[r] || 'repeatNone'))
}
const remindText = (r) =>
  t(
    {
      NONE: 'schedule.dialog.remindNone',
      ON_TIME: 'schedule.dialog.remindOnTime',
      ADVANCE: 'schedule.dialog.remindAdvance',
    }[r] || 'schedule.dialog.remindNone',
  )

const planReminderHint = computed(() => {
  if (!isEdit.value || !form.planRemindTime) return ''
  return t('schedule.dialog.planReminderKept', { time: form.planRemindTime })
})

// 每年(阳历)提醒的锚定公历日:从今年起找第一个「该月日存在且不早于今天」的年份。
// 不能直接写今年的日期:2/29 在平年是非法日期,退化成今天会让每年循环悄悄变成「今天这个月日」
const anchorSolar = () => {
  const today = todayString()
  const baseYear = Number(today.slice(0, 4))
  for (let i = 0; i <= 8; i++) {
    const candidate = `${baseYear + i}-${pad2(form.month)}-${pad2(form.day)}`
    if (isDateString(candidate) && candidate >= today) return candidate
  }
  return ''
}

// 阳历每月循环的锚定公历日:从本月起找第一个存在该日号且不早于今天的月份(31 号跳过小月)
const anchorSolarMonthly = () => {
  const today = todayString()
  const baseYear = Number(today.slice(0, 4))
  const baseMonth = Number(today.slice(5, 7))
  for (let i = 0; i < 13; i++) {
    const month = ((baseMonth - 1 + i) % 12) + 1
    const year = baseYear + Math.floor((baseMonth - 1 + i) / 12)
    const max = new Date(Date.UTC(year, month, 0)).getUTCDate()
    if (form.day > max) continue
    const candidate = `${year}-${pad2(month)}-${pad2(form.day)}`
    if (candidate >= today) return candidate
  }
  return ''
}

const onSave = async () => {
  if (saving.value) return
  const k = kind.value
  const yearly = form.repeat === REPEAT.YEARLY
  const monthly = form.repeat === REPEAT.MONTHLY
  const lunar = form.calendar === 'lunar'
  const dayOnly = monthlyDayOnly.value
  const lunarFull = lunar && showLunarYear.value
  if (!form.title?.trim()) return ElMessage.warning(t('schedule.dialog.fillTitle'))
  if (lunar && (dayOnly ? !form.day : !form.month || !form.day)) {
    return ElMessage.warning(t('schedule.dialog.needLunar'))
  }
  if (form.remind !== 'NONE' && !form.time) return ElMessage.warning(t('schedule.dialog.needTime'))
  if (form.content && form.content.length > 500) {
    return ElMessage.warning(t('schedule.dialog.contentTooLong', { max: 500 }))
  }
  // 农历完整日期先换算出公历日:校验农历日期真实存在,并把结果作为日期/提醒锚点/目标日
  let resolvedDate = form.date
  if (lunarFull) {
    try {
      resolvedDate = await convertLunarToSolar()
    } catch {
      return
    }
    if (!resolvedDate) return ElMessage.warning(t('schedule.dialog.invalidDate'))
    form.date = resolvedDate
  }
  if (!yearly && !dayOnly && form.repeat !== REPEAT.NONE && !resolvedDate) {
    return ElMessage.warning(t('schedule.dialog.needDate'))
  }
  if ((k === 'REMINDER' || k === 'TASK') && !yearly && !dayOnly && !resolvedDate) {
    return ElMessage.warning(t('schedule.dialog.needDate'))
  }
  if (isEdit.value && form.initialDate && !form.date && (k === 'PLAN' || k === 'ITEM')) {
    return ElMessage.warning(t('schedule.dialog.dateLocked'))
  }
  // 阳历每年/每月的锚定日必须真实存在(2/30 这类组合永远等不到)
  const solarAnchor = k === 'TASK' && yearly && !lunar ? anchorSolar() : ''
  const solarMonthlyAnchor = k === 'TASK' && monthly && !lunar ? anchorSolarMonthly() : ''
  if (k === 'TASK' && ((yearly && !lunar && !solarAnchor) || (monthly && !lunar && !solarMonthlyAnchor))) {
    return ElMessage.warning(t('schedule.dialog.invalidDate'))
  }

  return submit(async () => {
    let savedId = form.id
    if (k === 'PLAN' || k === 'ITEM') {
      const withDate = k === 'ITEM'
      const payload = {
        title: form.title.trim(),
        description: form.content || '',
        targetDate: withDate ? resolvedDate : null,
        calendar: withDate && lunar ? 'lunar' : 'solar',
        lunarMonth: withDate && lunar ? form.month : null,
        lunarDay: withDate && lunar ? form.day : null,
        isLeap: withDate && lunar ? form.isLeap : 0,
        // null=不改动计划托管的提醒:本弹窗不新增计划提醒(那是「提醒」类型的职责)
        remindTime: null,
      }
      if (form.id) await planApi.update(form.id, payload)
      else savedId = (await planApi.create(payload))?.id
    } else if (k === 'REMINDER' || k === 'TASK') {
      const lunarDayOnly = lunar && monthly
      // 农历每年/农历每月只按月日或日号判定,remind_date 只是展示锚点:
      // 编辑时沿用原锚点,别每次保存都把锚点改成今天
      const remindDate =
        yearly && !lunar
          ? solarAnchor
          : monthly && !lunar
            ? solarMonthlyAnchor
            : (yearly && lunar) || lunarDayOnly
              ? form.initialDate || todayString()
              : resolvedDate
      const payload = {
        title: form.title.trim(),
        content: form.content || '',
        remindDate,
        remindTime: `${form.time}:00`,
        repeatType: k === 'REMINDER' ? 'ONCE' : form.repeat,
        calendar: lunar ? 'lunar' : 'solar',
        // 农历每月只留 lunarDay,lunarMonth 置空;其余农历周期按月日记录
        lunarMonth: lunar && !monthly ? form.month : null,
        lunarDay: lunar ? form.day : null,
        isLeap: lunar && !monthly ? form.isLeap : 0,
        // 空数组=仅应用内(后端同口径);提交即记住本次选择,下次新建默认沿用
        notifyChannels: normalizeChannels(form.notifyChannels),
      }
      if (form.id) await reminderApi.update(form.id, payload)
      else savedId = (await reminderApi.create(payload))?.id
      saveLastChannels(form.notifyChannels)
    } else {
      const payload = {
        name: form.title.trim(),
        calendar: form.calendar,
        month: form.month || 1,
        day: form.day,
        isLeap: lunar && !monthly ? form.isLeap : 0,
        memberIds: form.memberIds,
        // 新口径走 repeatType;recurring 保留旧字段兼容(1=每年,0=每月)
        recurring: monthly ? 0 : 1,
        repeatType: form.repeat,
        remindDaysBefore: form.remind === 'ADVANCE' ? form.advanceDays : 0,
        remindTime: form.remind === 'ADVANCE' ? form.time : null,
      }
      if (form.id) await anniversaryApi.update(form.id, payload)
      else savedId = (await anniversaryApi.create(payload))?.id
    }
    return { kind: k, id: savedId }
  })
}

/**
 * 保存分享范围:新建没勾圈就不发请求;编辑时按面板现状整体覆盖(勾选全取消=收回)。
 * 面板被判定为「不能分享」时不动已有分享,避免一次保存顺手清空。
 */
async function saveAudience(k, savedId) {
  if (!savedId || !audience.state.loaded || !audience.state.canShare) return
  if (!['ANNIVERSARY', 'REMINDER', 'TASK'].includes(k)) return
  if (!audience.state.selected.length && !isEdit.value) return
  const type = k === 'ANNIVERSARY' ? 'anniversary' : 'reminder'
  const data = await audience.save(savedId, audience.state.selected, type)
  if (data?.targetCount === 0 && audience.state.selected.length) ElMessage.warning(t('audience.noTarget'))
}
</script>

<style scoped>
.type-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.field-hint {
  margin-top: 4px;
  font-size: 12px;
  color: var(--color-text-secondary);
  line-height: 1.5;
}
.audience-block {
  margin: 4px 0 10px;
}
.extra-toggle {
  min-height: 44px;
  color: var(--leaf-ink);
  margin-bottom: 8px;
}
</style>
