<!-- 账户管理弹窗:现金/银行卡/支付宝等账户的列表、行内编辑删除与新增;删除被拦时后端消息由请求层原样提示 -->
<template>
  <el-dialog v-model="dialogVisible" append-to-body width="min(620px, 94vw)" :title="$t('book.account.manageTitle')">
    <div class="acct-bar">
      <span class="acct-count">{{ $t('book.account.count', { n: rows.length }) }}</span>
      <el-button type="primary" size="small" :disabled="loading || failed" @click="openEditor()">{{ $t('book.account.add') }}</el-button>
    </div>

    <el-empty v-if="failed" :description="$t('common.loadFailed')">
      <el-button :loading="loading" @click="load">{{ $t('common.retry') }}</el-button>
    </el-empty>
    <el-empty v-else-if="loading && !rows.length" :description="$t('common.loading')" />
    <BookManagerRows v-else-if="isMobile && rows.length" v-loading="loading" :rows="rows" @edit="openEditor" @delete="onDel">
      <template #title="{ row }">{{ row.name }}</template>
      <template #amount="{ row }">¥{{ money(row.balance) }}</template>
      <template #default="{ row }">
        <div>{{ [accountTypeLabel(row.accountType, t), row.institution, row.cardTail].filter(Boolean).join(' · ') }}</div>
        <div>{{ $t('book.account.initialBalance') }} ¥{{ money(row.initialBalance) }}</div>
      </template>
    </BookManagerRows>
    <el-table v-else-if="rows.length" v-loading="loading" :data="rows" size="small" max-height="380">
      <el-table-column prop="name" :label="$t('book.account.name')" min-width="110" show-overflow-tooltip />
      <el-table-column :label="$t('book.account.typeLabel')" width="90">
        <template #default="{ row }">{{ accountTypeLabel(row.accountType, t) }}</template>
      </el-table-column>
      <el-table-column prop="institution" :label="$t('book.account.institution')" min-width="100" show-overflow-tooltip />
      <el-table-column prop="cardTail" :label="$t('book.account.cardTail')" width="80" />
      <el-table-column :label="$t('book.account.initialBalance')" width="106" align="right">
        <template #default="{ row }">{{ money(row.initialBalance) }}</template>
      </el-table-column>
      <el-table-column :label="$t('book.account.balance')" width="106" align="right">
        <template #default="{ row }">{{ money(row.balance) }}</template>
      </el-table-column>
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

    <el-empty v-else :description="$t('book.account.empty')">
      <el-button type="primary" @click="openEditor()">{{ $t('book.account.addFirst') }}</el-button>
    </el-empty>

    <template #footer>
      <el-button @click="dialogVisible = false">{{ $t('common.close') }}</el-button>
    </template>

    <!-- 新增/编辑表单:字段与后端表单一一对应(名称/类型/开户行/尾号/期初/备注) -->
    <el-dialog
      v-model="editor.visible"
      append-to-body
      width="min(460px, 94vw)"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      :title="editor.form.id ? $t('book.account.edit') : $t('book.account.add')"
    >
      <el-form :model="editor.form" label-position="top" :disabled="saving">
        <el-form-item :label="$t('book.account.name')" required>
          <el-input v-model="editor.form.name" maxlength="50" :placeholder="$t('book.account.namePlaceholder')" />
        </el-form-item>
        <div class="form-row">
          <el-form-item :label="$t('book.account.typeLabel')" style="flex: 1">
            <el-select v-model="editor.form.accountType" style="width: 100%">
              <el-option v-for="tp in ACCOUNT_TYPES" :key="tp" :label="accountTypeLabel(tp, t)" :value="tp" />
            </el-select>
          </el-form-item>
          <el-form-item :label="$t('book.account.cardTail')" style="flex: 1">
            <el-input v-model="editor.form.cardTail" maxlength="10" :placeholder="$t('book.account.cardTailPlaceholder')" />
          </el-form-item>
        </div>
        <el-form-item :label="$t('book.account.institution')">
          <el-input v-model="editor.form.institution" maxlength="60" :placeholder="$t('book.account.institutionPlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('book.account.initialBalance')">
          <BookMoneyInput v-model="editor.form.initialBalance" signed :label="$t('book.account.initialBalance')" />
        </el-form-item>
        <el-form-item :label="$t('book.account.note')">
          <el-input v-model="editor.form.note" maxlength="200" :placeholder="$t('book.account.notePlaceholder')" />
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
// 账户管理:列表自带实时余额(后端按流水算),这里只负责增删改与刷新
import { reactive, ref } from 'vue'
import { useBookManager } from '../useBookManager'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Edit, Delete } from '@element-plus/icons-vue'

import { bookApi } from '@/api'
import { openingBalance } from '@/utils/bookMoney'
import BookMoneyInput from '../BookMoneyInput.vue'
import { useDevice } from '@/composables/useDevice'
import BookManagerRows from '../BookManagerRows.vue'
import { formatYuan } from '@/utils/money'
import { ACCOUNT_TYPES, accountTypeLabel, bookFormText } from '@/utils/bookLedger'

const props = defineProps({
  visible: { type: Boolean, default: false },
})
const emit = defineEmits(['update:visible', 'saved'])

const { t } = useI18n()
const { isMobile } = useDevice()
const saving = ref(false)
const editor = reactive({ visible: false, form: {} })

const { dialogVisible, rows, loading, failed, load, saved } = useBookManager(props, emit, async () => ({ rows: await bookApi.accounts() }))

const money = (v) => formatYuan(v)

const openEditor = (row) => {
  editor.visible = true
  editor.form = row
    ? {
        id: row.id,
        name: row.name,
        accountType: row.accountType || 'BANK',
        institution: row.institution || '',
        cardTail: row.cardTail || '',
        initialBalance: Number(row.initialBalance ?? 0),
        note: row.note || '',
      }
    : { id: null, name: '', accountType: 'BANK', institution: '', cardTail: '', initialBalance: 0, note: '' }
}

const onSave = async () => {
  if (saving.value) return
  const f = editor.form
  if (!f.name?.trim()) return ElMessage.warning(t('book.account.fillName'))
  const initialBalance = openingBalance(f.initialBalance)
  if (initialBalance == null) return ElMessage.warning(t('book.openingRange'))
  const data = {
    name: f.name.trim(),
    accountType: f.accountType,
    institution: bookFormText(f.institution, f.id != null),
    cardTail: bookFormText(f.cardTail, f.id != null),
    initialBalance,
    note: bookFormText(f.note, f.id != null),
  }
  saving.value = true
  try {
    if (f.id) await bookApi.updateAccount(f.id, data)
    else await bookApi.createAccount(data)
    ElMessage.success(t('common.saveSuccess'))
    editor.visible = false
    await saved()
  } finally {
    saving.value = false
  }
}

const onDel = async (row) => {
  try {
    await ElMessageBox.confirm(t('book.account.deleteMessage', { name: row.name }), t('common.deleteConfirm'), {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await bookApi.removeAccount(row.id)
    ElMessage.success(t('common.deleted'))
    await saved()
  } catch {
    // 账户下还有记录时后端返回 400,提示文案由 api/request.js 拦截器原样弹出,这里不再拼一遍
  }
}
</script>

<style scoped>
.acct-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 10px;
}
.acct-count {
  font-size: 12px;
  color: var(--color-text-secondary, #999);
}
.form-row {
  display: flex;
  gap: 12px;
}

@media (max-width: 768px) {
  .form-row {
    flex-direction: column;
    gap: 0;
  }
}
</style>
