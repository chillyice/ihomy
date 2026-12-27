<!-- 周期账目弹窗:维护「每月房租/工资」这类固定收支模板,到点自动生成普通流水;可暂停/恢复/删除 -->
<template>
  <el-dialog v-model="dialogVisible" append-to-body width="min(720px, 94vw)" :title="$t('book.recurring.manageTitle')">
    <div class="rc-bar">
      <span class="rc-count">{{ $t('book.recurring.count', { n: rows.length }) }}</span>
      <div class="rc-actions">
        <el-button size="small" :loading="running" :disabled="loading || failed" @click="onRun">{{ $t('book.recurring.run') }}</el-button>
        <el-button type="primary" size="small" :disabled="loading || failed" @click="openEditor()">{{
          $t('book.recurring.add')
        }}</el-button>
      </div>
    </div>

    <el-empty v-if="failed" :description="$t('common.loadFailed')">
      <el-button :loading="loading" @click="load">{{ $t('common.retry') }}</el-button>
    </el-empty>
    <el-empty v-else-if="loading && !rows.length" :description="$t('common.loading')" />
    <div v-else v-loading="loading">
      <ul v-if="isMobile && rows.length" class="rc-list">
        <li v-for="row in rows" :key="row.id" class="rc-item">
          <div class="rc-summary">
            <strong>{{ row.category }}</strong>
            <span :class="row.type === 'INCOME' ? 'is-income' : 'is-expense'"
              >{{ row.type === 'INCOME' ? '+' : '-' }}{{ money(row.amount) }}</span
            >
          </div>
          <div class="rc-dates">{{ periodLabel(row.period) }} · {{ rangeText(row) }}</div>
          <div class="rc-next">
            <span v-if="row.enabled && row.nextDate">{{ $t('book.recurring.nextDate') }} {{ row.nextDate }}</span>
            <span v-else class="rc-muted">{{ row.enabled ? $t('book.recurring.finished') : $t('book.recurring.paused') }}</span>
          </div>
          <div class="rc-commands">
            <el-button text @click="openEditor(row)">{{ $t('common.edit') }}</el-button>
            <el-button text @click="onToggle(row)">{{ row.enabled ? $t('book.recurring.pause') : $t('book.recurring.resume') }}</el-button>
            <el-button text type="danger" @click="onDel(row)">{{ $t('common.delete') }}</el-button>
          </div>
        </li>
      </ul>
      <el-table v-else-if="rows.length" :data="rows" size="small" max-height="420">
        <el-table-column :label="$t('book.recurring.category')" min-width="100" show-overflow-tooltip>
          <template #default="{ row }">{{ row.category }}</template>
        </el-table-column>
        <el-table-column :label="$t('book.recurring.amount')" width="110" align="right">
          <template #default="{ row }">
            <span :class="row.type === 'INCOME' ? 'is-income' : 'is-expense'"
              >{{ row.type === 'INCOME' ? '+' : '-' }}{{ money(row.amount) }}</span
            >
          </template>
        </el-table-column>
        <el-table-column :label="$t('book.recurring.periodLabel')" width="90">
          <template #default="{ row }">{{ periodLabel(row.period) }}</template>
        </el-table-column>
        <el-table-column :label="$t('book.recurring.range')" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ rangeText(row) }}</template>
        </el-table-column>
        <el-table-column :label="$t('book.recurring.nextDate')" width="110">
          <template #default="{ row }">
            <span v-if="row.enabled && row.nextDate">{{ row.nextDate }}</span>
            <!-- 启用但算不出下次 = 已过结束日;别再显示「已暂停」让人以为模板没生效 -->
            <span v-else-if="row.enabled" class="rc-muted">{{ $t('book.recurring.finished') }}</span>
            <span v-else class="rc-muted">{{ $t('book.recurring.paused') }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="120" fixed="right">
          <template #default="{ row }">
            <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
              <el-button size="small" text :aria-label="$t('common.edit')" @click="openEditor(row)"
                ><el-icon><Edit /></el-icon
              ></el-button>
            </el-tooltip>
            <el-tooltip :content="row.enabled ? $t('book.recurring.pause') : $t('book.recurring.resume')" placement="top" :show-after="300">
              <el-button
                size="small"
                text
                :aria-label="row.enabled ? $t('book.recurring.pause') : $t('book.recurring.resume')"
                @click="onToggle(row)"
                ><el-icon><VideoPause v-if="row.enabled" /><VideoPlay v-else /></el-icon
              ></el-button>
            </el-tooltip>
            <el-tooltip :content="$t('common.delete')" placement="top" :show-after="300">
              <el-button size="small" text type="danger" :aria-label="$t('common.delete')" @click="onDel(row)"
                ><el-icon><Delete /></el-icon
              ></el-button>
            </el-tooltip>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-else :description="$t('book.recurring.empty')">
        <el-button type="primary" @click="openEditor()">{{ $t('book.recurring.addFirst') }}</el-button>
      </el-empty>
    </div>

    <div class="rc-note">{{ $t('book.recurring.note') }}</div>

    <template #footer>
      <el-button @click="dialogVisible = false">{{ $t('common.close') }}</el-button>
    </template>

    <!-- 新增/编辑模板 -->
    <el-dialog
      v-model="editor.visible"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      append-to-body
      width="min(460px, 94vw)"
      :title="editor.form.id ? $t('book.recurring.edit') : $t('book.recurring.add')"
    >
      <el-form :model="editor.form" label-position="top" :disabled="saving">
        <el-form-item :label="$t('book.typeLabel')">
          <el-radio-group v-model="editor.form.type">
            <el-radio value="EXPENSE">{{ $t('book.type.EXPENSE') }}</el-radio>
            <el-radio value="INCOME">{{ $t('book.type.INCOME') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <div class="form-row">
          <el-form-item :label="$t('book.amount')" style="flex: 1">
            <BookMoneyInput v-model="editor.form.amount" :step="100" :label="$t('book.amount')" />
          </el-form-item>
          <el-form-item :label="$t('book.recurring.periodLabel')" style="flex: 1">
            <el-select v-model="editor.form.period" style="width: 100%">
              <el-option v-for="p in PERIODS" :key="p" :label="periodLabel(p)" :value="p" />
            </el-select>
          </el-form-item>
        </div>
        <div class="form-row">
          <el-form-item :label="$t('book.recurring.startDate')" style="flex: 1">
            <el-date-picker v-model="editor.form.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item :label="$t('book.recurring.endDate')" style="flex: 1">
            <el-date-picker v-model="editor.form.endDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item :label="$t('book.account.field')">
          <el-select v-model="editor.form.accountId" clearable :placeholder="$t('book.account.optional')" style="width: 100%">
            <el-option v-for="a in accounts" :key="a.id" :label="a.name" :value="a.id" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('book.category')">
          <el-select
            v-model="editor.form.category"
            filterable
            allow-create
            default-first-option
            :placeholder="$t('book.categoryPlaceholder')"
            style="width: 100%"
          >
            <el-option v-for="c in CATEGORIES" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('book.remark')">
          <el-input v-model="editor.form.remark" maxlength="200" :placeholder="$t('book.remarkPlaceholder')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="editor.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">{{ $t('common.save') }}</el-button>
      </template>
    </el-dialog>
  </el-dialog>
</template>

<script setup>
// 周期模板管理:列表 + 新增/编辑 + 暂停恢复 + 删除 + 立即生成账目(按模板从起始日补齐缺的期次,已记过的不重复)
import { reactive, ref } from 'vue'
import { useBookManager } from '../useBookManager'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Edit, Delete, VideoPlay, VideoPause } from '@element-plus/icons-vue'

import { bookApi } from '@/api'
import { bookAmount } from '@/utils/bookMoney'
import BookMoneyInput from '../BookMoneyInput.vue'
import { useDevice } from '@/composables/useDevice'
import { formatYuan } from '@/utils/money'
import { BOOK_CATEGORIES, bookFormText } from '@/utils/bookLedger'
import { todayString } from '@/utils/scheduleCalendar'

const props = defineProps({
  visible: { type: Boolean, default: false },
})
const emit = defineEmits(['update:visible', 'saved'])

const { t } = useI18n()
const { isMobile } = useDevice()
const PERIODS = ['DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY']
const CATEGORIES = BOOK_CATEGORIES

const saving = ref(false)
const running = ref(false)
const editor = reactive({ visible: false, form: {} })

const { dialogVisible, rows, accounts, loading, failed, load, saved } = useBookManager(props, emit, async () => {
  const [rows, accounts] = await Promise.all([bookApi.recurring(), bookApi.accounts()])
  return { rows, accounts }
})

const money = (v) => formatYuan(v)
const periodLabel = (p) => t(`book.recurring.period.${p}`)
const rangeText = (row) => (row.endDate ? `${row.startDate} ~ ${row.endDate}` : `${row.startDate}${t('book.recurring.ongoing')}`)

const openEditor = (row) => {
  editor.visible = true
  editor.form = row
    ? {
        id: row.id,
        type: row.type,
        amount: Number(row.amount ?? 0),
        category: row.category || '其他',
        accountId: row.accountId ?? null,
        remark: row.remark || '',
        period: row.period || 'MONTHLY',
        startDate: row.startDate,
        endDate: row.endDate || null,
        enabled: row.enabled ?? 1,
      }
    : {
        id: null,
        type: 'EXPENSE',
        amount: undefined,
        category: '其他',
        accountId: null,
        remark: '',
        period: 'MONTHLY',
        startDate: todayString(),
        endDate: null,
        enabled: 1,
      }
}

const onSave = async () => {
  if (saving.value) return
  const f = editor.form
  const amount = bookAmount(f.amount)
  if (amount == null) return ElMessage.warning(t(f.amount == null || f.amount === '' ? 'book.fillAmount' : 'book.amountRange'))
  if (!f.startDate) return ElMessage.warning(t('book.recurring.fillStart'))
  if (f.endDate && f.endDate < f.startDate) return ElMessage.warning(t('book.recurring.endBeforeStart'))
  const data = {
    type: f.type,
    amount,
    category: f.category,
    accountId: f.accountId || null,
    remark: bookFormText(f.remark, f.id != null),
    period: f.period,
    startDate: f.startDate,
    endDate: f.endDate || (f.id != null ? null : undefined),
    enabled: f.enabled,
  }
  saving.value = true
  try {
    // 新建保存后后端会按起始日补历史期次;从未生成过的旧模板在编辑保存时也会回补,提示补了几笔
    const res = f.id ? await bookApi.updateRecurring(f.id, data) : await bookApi.createRecurring(data)
    const n = Number(f.id ? res : res?.generated) || 0
    ElMessage.success(n > 0 ? t('book.recurring.createdWithHistory', { n }) : t('common.saveSuccess'))
    editor.visible = false
    await saved()
  } finally {
    saving.value = false
  }
}

const onToggle = async (row) => {
  await bookApi.setRecurringEnabled(row.id, row.enabled ? 0 : 1)
  ElMessage.success(t('common.saveSuccess'))
  await saved()
}

const onDel = async (row) => {
  try {
    await ElMessageBox.confirm(t('book.recurring.deleteMessage', { category: row.category }), t('common.deleteConfirm'), {
      type: 'warning',
    })
  } catch {
    return
  }
  await bookApi.removeRecurring(row.id)
  ElMessage.success(t('common.deleted'))
  await saved()
}

const onRun = async () => {
  try {
    await ElMessageBox.confirm(t('book.recurring.runConfirm'), t('book.recurring.runConfirmTitle'), { type: 'info' })
  } catch {
    return
  }
  running.value = true
  try {
    const data = await bookApi.runRecurring()
    ElMessage.success(t('book.recurring.runDone', { n: data?.generated ?? 0 }))
    await saved()
  } finally {
    running.value = false
  }
}
</script>

<style scoped>
.rc-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.rc-count {
  font-size: 12px;
  color: var(--color-text-secondary, #999);
}
.rc-list {
  list-style: none;
  padding: 0;
  margin: 0;
}
.rc-item {
  padding: 12px 0 4px;
  border-top: 1px solid var(--color-border);
  overflow-wrap: anywhere;
}
.rc-summary {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 12px;
  color: var(--color-text-primary);
  font-size: 15px;
  font-variant-numeric: tabular-nums;
}
.rc-dates,
.rc-next {
  margin-top: 4px;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.5;
}
.rc-commands {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
}
.rc-commands .el-button {
  min-height: 44px;
  min-width: 44px;
  margin-left: 0;
}
.rc-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.rc-actions .el-button + .el-button {
  margin-left: 0;
}
.rc-muted {
  color: var(--color-text-tertiary, #b5a98c);
  font-size: 12px;
}
.rc-note {
  margin-top: 10px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--color-text-secondary, #999);
}
.is-income {
  color: var(--color-income);
  font-weight: 600;
}
.is-expense {
  color: var(--color-expense);
  font-weight: 600;
}
.form-row {
  display: flex;
  gap: 12px;
}
@media (max-width: 560px) {
  .form-row {
    flex-direction: column;
    gap: 0;
  }
  .rc-bar {
    flex-wrap: wrap;
  }
}
</style>
