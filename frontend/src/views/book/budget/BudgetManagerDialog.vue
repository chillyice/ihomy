<!-- 预算管理弹窗:按支出分类维护月度额度;分类可自由输入,重名由后端拒绝并原样提示 -->
<template>
  <el-dialog v-model="dialogVisible" append-to-body width="min(560px, 94vw)" :title="$t('book.budget.manageTitle')">
    <div class="bdg-bar">
      <span class="bdg-count">{{ $t('book.budget.count', { n: rows.length }) }}</span>
      <el-button type="primary" size="small" :disabled="loading || failed" @click="openEditor()">{{ $t('book.budget.add') }}</el-button>
    </div>

    <el-empty v-if="failed" :description="$t('common.loadFailed')">
      <el-button :loading="loading" @click="load">{{ $t('common.retry') }}</el-button>
    </el-empty>
    <el-empty v-else-if="loading && !rows.length" :description="$t('common.loading')" />
    <BookManagerRows v-else-if="isMobile && rows.length" v-loading="loading" :rows="rows" @edit="openEditor" @delete="onDel">
      <template #title="{ row }">{{ row.category }}</template>
      <template #amount="{ row }">¥{{ money(row.amount) }}</template>
    </BookManagerRows>
    <el-table v-else-if="rows.length" v-loading="loading" :data="rows" size="small" max-height="380">
      <el-table-column prop="category" :label="$t('book.budget.category')" min-width="110" show-overflow-tooltip />
      <el-table-column :label="$t('book.budget.amount')" width="120" align="right">
        <template #default="{ row }">¥{{ money(row.amount) }}</template>
      </el-table-column>
      <el-table-column prop="note" :label="$t('book.budget.note')" min-width="140" show-overflow-tooltip />
      <el-table-column :label="$t('common.actions')" width="84" fixed="right">
        <template #default="{ row }">
          <el-tooltip :content="$t('common.edit')" placement="top" :show-after="300">
            <el-button size="small" text :aria-label="$t('common.edit')" @click="openEditor(row)"
              ><el-icon><Edit /></el-icon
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

    <el-empty v-else :description="$t('book.budget.empty')">
      <el-button type="primary" @click="openEditor()">{{ $t('book.budget.addFirst') }}</el-button>
    </el-empty>

    <template #footer>
      <el-button @click="dialogVisible = false">{{ $t('common.close') }}</el-button>
    </template>

    <!-- 新增/编辑:分类 + 每月预算 + 备注 -->
    <el-dialog
      v-model="editor.visible"
      append-to-body
      width="min(420px, 94vw)"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      :title="editor.form.id ? $t('book.budget.edit') : $t('book.budget.add')"
    >
      <el-form :model="editor.form" label-position="top" :disabled="saving">
        <el-form-item :label="$t('book.budget.category')" required>
          <el-select
            v-model="editor.form.category"
            filterable
            allow-create
            default-first-option
            :placeholder="$t('book.budget.categoryPlaceholder')"
            style="width: 100%"
          >
            <el-option v-for="c in BOOK_CATEGORIES" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('book.budget.amount')" required>
          <BookMoneyInput v-model="editor.form.amount" :step="100" :label="$t('book.budget.amount')" />
        </el-form-item>
        <el-form-item :label="$t('book.budget.note')">
          <el-input v-model="editor.form.note" maxlength="200" :placeholder="$t('book.budget.notePlaceholder')" />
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
// 预算管理:列表只展示额度,当月已花/超支在记账本页的预算卡里看
import { reactive, ref } from 'vue'
import { useBookManager } from '../useBookManager'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Edit, Delete } from '@element-plus/icons-vue'

import { bookApi } from '@/api'
import { bookAmount } from '@/utils/bookMoney'
import BookMoneyInput from '../BookMoneyInput.vue'
import { useDevice } from '@/composables/useDevice'
import BookManagerRows from '../BookManagerRows.vue'
import { formatYuan } from '@/utils/money'
import { BOOK_CATEGORIES, bookFormText } from '@/utils/bookLedger'

const props = defineProps({
  visible: { type: Boolean, default: false },
})
const emit = defineEmits(['update:visible', 'saved'])

const { t } = useI18n()
const { isMobile } = useDevice()
const saving = ref(false)
const editor = reactive({ visible: false, form: {} })

const { dialogVisible, rows, loading, failed, load, saved } = useBookManager(props, emit, async () => ({
  rows: (await bookApi.budget())?.items,
}))

const money = (v) => formatYuan(v)

const openEditor = (row) => {
  editor.visible = true
  editor.form = row
    ? { id: row.id, category: row.category, amount: Number(row.amount ?? 0), note: row.note || '' }
    : { id: null, category: '', amount: undefined, note: '' }
}

const onSave = async () => {
  if (saving.value) return
  const f = editor.form
  if (!f.category?.trim()) return ElMessage.warning(t('book.budget.fillCategory'))
  const amount = bookAmount(f.amount)
  if (amount == null) return ElMessage.warning(t(f.amount == null || f.amount === '' ? 'book.budget.fillAmount' : 'book.amountRange'))
  const data = { category: f.category.trim(), amount, note: bookFormText(f.note, f.id != null) }
  saving.value = true
  try {
    if (f.id) await bookApi.updateBudget(f.id, data)
    else await bookApi.createBudget(data)
    ElMessage.success(t('common.saveSuccess'))
    editor.visible = false
    await saved()
  } catch {
    // 分类重名时后端返回 400,提示文案由 api/request.js 拦截器原样弹出,这里不再拼一遍
  } finally {
    saving.value = false
  }
}

const onDel = async (row) => {
  try {
    await ElMessageBox.confirm(t('book.budget.deleteMessage', { category: row.category }), t('common.deleteConfirm'), {
      type: 'warning',
    })
  } catch {
    return
  }
  await bookApi.removeBudget(row.id)
  ElMessage.success(t('common.deleted'))
  await saved()
}
</script>

<style scoped>
.bdg-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 10px;
}
.bdg-count {
  font-size: 12px;
  color: var(--color-text-secondary, #999);
}
</style>
