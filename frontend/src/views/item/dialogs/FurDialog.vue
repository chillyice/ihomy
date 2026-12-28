<template>
  <el-dialog
    v-model="visible"
    :show-close="!saving"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    append-to-body
    :title="form.id ? $t('item.editFurniture') : $t('item.addFurniture')"
    width="420px"
  >
    <el-form :disabled="saving" label-position="top">
      <el-form-item :label="$t('item.roomName')">
        <el-select
          v-model="form.roomId"
          :disabled="form._placed"
          filterable
          :clearable="!form.id"
          :placeholder="$t('item.pickRoom')"
          style="width: 100%"
        >
          <el-option v-for="r in allowedRooms" :key="r.id" :label="roomName(r)" :value="r.id" />
        </el-select>
        <span v-if="form._placed" class="el-text el-text--info">{{ $t('windowTools.placedRoomHint') }}</span>
      </el-form-item>
      <el-form-item :label="$t('item.furnitureName')">
        <el-input maxlength="50" v-model="form.name" :placeholder="$t('item.furnitureNamePh')" />
      </el-form-item>
      <el-form-item :label="$t('item.furnitureType')">
        <el-select
          v-model="form.type"
          filterable
          allow-create
          default-first-option
          :placeholder="$t('item.furnitureType')"
          style="width: 100%"
        >
          <el-option v-for="tp in furnitureTypes" :key="tp" :label="tp" :value="tp" />
        </el-select>
      </el-form-item>
      <el-form-item :label="$t('item.note')">
        <el-input maxlength="255" v-model="form.note" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!form.name?.trim()" :loading="saving" @click="save">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { useItemWrites } from '../itemWrites'
import { useI18n } from 'vue-i18n'

const props = defineProps({
  houses: { type: Array, default: () => [] },
  rooms: { type: Array, default: () => [] },
  furnitureTypes: { type: Array, default: () => [] },
})
const emit = defineEmits(['saved'])
const { t } = useI18n()

const visible = ref(false),
  saving = ref(false),
  writes = useItemWrites()
const form = ref({})
const originalRoom = ref(null)
const getRoom = (id) => props.rooms.find((x) => x.id === id)
const allowedRooms = computed(() =>
  originalRoom.value ? props.rooms.filter((r) => r.houseId === originalRoom.value.houseId) : props.rooms,
)
const roomName = (r) =>
  [props.houses.find((h) => h.id === r.houseId)?.name, r.floor != null ? r.floor + 'F' : null, r.name].filter(Boolean).join(' · ')

const open = (f) => {
  originalRoom.value = f.id ? getRoom(f.roomId) : null
  form.value = { ...f }
  visible.value = true
}
const save = async () => {
  if (saving.value || !form.value.name?.trim()) return
  if (form.value.type?.length > 20) return ElMessage.warning(t('windowTools.lengthError'))
  saving.value = true
  try {
    const { id, ...body } = form.value
    delete body._placed
    body.name = body.name.trim()
    const result = await writes.write(id ? 'updateFurniture' : 'addFurniture', body, id, { houseId: getRoom(body.roomId)?.houseId ?? null })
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
