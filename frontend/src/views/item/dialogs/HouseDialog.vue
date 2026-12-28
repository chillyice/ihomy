<template>
  <el-dialog
    v-model="visible"
    :show-close="!saving"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    append-to-body
    :title="form.id ? $t('item.editHouse') : $t('item.addHouse')"
    width="420px"
  >
    <el-form :disabled="saving" label-position="top">
      <el-form-item :label="$t('item.houseName')">
        <el-input maxlength="50" v-model="form.name" :placeholder="$t('item.houseNamePh')" />
      </el-form-item>
      <el-form-item :label="$t('item.houseAddress')">
        <el-input maxlength="200" v-model="form.address" :placeholder="$t('item.houseAddressPh')" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!form.name?.trim()" :loading="saving" @click="save">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useItemWrites } from '../itemWrites'
import { useI18n } from 'vue-i18n'

const emit = defineEmits(['saved'])
const { t } = useI18n()

const visible = ref(false),
  saving = ref(false),
  writes = useItemWrites()
const form = ref({})

const open = (f) => {
  form.value = { ...f }
  visible.value = true
}
const save = async () => {
  if (saving.value || !form.value.name?.trim()) return

  saving.value = true
  try {
    const { id, ...body } = form.value
    body.name = body.name.trim()
    const result = await writes.write(id ? 'updateHouse' : 'addHouse', body, id, { houseId: id ?? null })
    visible.value = false
    if (!writes.notice.value) ElMessage.success(t('common.success'))
    emit('saved', id ?? result?.id)
  } catch {
    /* 出错保留填写内容。 */
  } finally {
    saving.value = false
  }
}

defineExpose({ open })
</script>
