<template>
  <el-dialog
    v-model="visible"
    append-to-body
    :title="form.id ? $t('item.editItem') : $t('item.addItem')"
    width="min(94vw,520px)"
    :close-on-click-modal="false"
    :before-close="cancel"
    destroy-on-close
    class="item-dialog"
  >
    <el-form label-position="top" class="item-fields" :disabled="saving" @submit.prevent="save">
      <div v-if="conflicted" role="alert" class="moved">
        <p>{{ $t('windowTools.versionChanged') }}</p>
        <el-button type="primary" @click="loadLatest">{{ $t('windowTools.readCurrent') }}</el-button>
      </div>
      <el-form-item :label="$t('item.itemName')" required>
        <el-input v-model="form.name" maxlength="100" :placeholder="$t('item.itemNamePh')" autofocus clearable />
      </el-form-item>
      <el-form-item :label="$t('windowTools.pickAnchor')">
        <ItemDestination :choices="options" :model-value="anchorKey(form)" @update:model-value="choose" />
        <div v-if="changed" class="moved">
          <div>
            {{ $t('windowTools.oldLocation') }} · {{ previousPath }}<template v-if="original.position"> · {{ original.position }}</template>
          </div>
          <span>{{ $t('windowTools.keepText') }}</span>
        </div>
        <div class="item-pin-actions" v-if="current?.room">
          <el-button type="primary" text @click="pinRef.open(form, current.room)"
            ><el-icon><Location /></el-icon> {{ isManual(form) ? $t('windowTools.pinAgain') : $t('windowTools.placePin') }}</el-button
          >
          <el-button v-if="form.relX != null || form.relY != null" text @click="clearPin">{{ $t('windowTools.pinClear') }}</el-button>
        </div>
      </el-form-item>
      <el-form-item :label="$t('windowTools.placeInfo')">
        <el-input v-model="form.position" clearable maxlength="50" :placeholder="$t('item.positionPh')" />
      </el-form-item>
      <el-form-item :label="$t('visibility.label')">
        <VisibilityPicker v-model="form.visibility" :options="visibilityOptions" />
      </el-form-item>
      <el-form-item v-if="needsAudience(form.visibility) && audience.canShare" :label="$t('audience.label')">
        <AudiencePicker v-model="audience.selected" :families="audience.families" />
      </el-form-item>
      <details class="item-more">
        <summary>{{ $t('windowTools.itemExtras') }}</summary>
        <el-form-item :label="$t('item.itemImage')">
          <el-upload :show-file-list="false" :before-upload="upload" accept="image/*" :disabled="uploading">
            <img v-if="form.imageUrl" :src="form.imageUrl" class="item-image-preview" :alt="form.name || $t('item.itemImage')" />
            <el-button v-else :loading="uploading"
              ><el-icon><Plus /></el-icon> {{ $t('item.itemImage') }}</el-button
            >
          </el-upload>
          <el-button v-if="form.imageUrl" text @click="form.imageUrl = null">{{ $t('windowTools.photoClear') }}</el-button>
        </el-form-item>
        <el-form-item :label="$t('windowTools.otherNames')">
          <el-input v-model="form.aliases" maxlength="200" :placeholder="$t('windowTools.otherNamesPh')" />
        </el-form-item>
        <el-form-item :label="$t('item.itemType')">
          <el-select v-model="form.type">
            <el-option v-for="tp in itemTypes" :key="tp" :label="dictText(t, 'item_type', tp)" :value="tp" />
          </el-select>
        </el-form-item>
        <div class="item-measure">
          <el-form-item :label="$t('windowTools.itemCount')">
            <el-input-number v-model="form.quantity" :precision="2" :min="0" :max="99999999.99" :controls="false" inputmode="decimal" />
          </el-form-item>
          <el-form-item :label="$t('windowTools.itemUnit')"><el-input v-model="form.unit" maxlength="20" /></el-form-item>
        </div>
        <template v-if="form.type === 'INGREDIENT' || form.storedAt || form.shelfLife">
          <el-form-item :label="$t('windowTools.storedOn')">
            <el-date-picker v-model="form.storedAt" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" :editable="false" />
          </el-form-item>
          <div class="item-measure">
            <el-form-item :label="$t('windowTools.life')">
              <el-input-number v-model="form.shelfLife" :min="1" :max="2147483647" :precision="0" :controls="false" inputmode="numeric" />
            </el-form-item>
            <el-form-item :label="$t('windowTools.itemUnit')">
              <el-select :model-value="form.shelfLifeUnit || 'DAY'" @update:model-value="form.shelfLifeUnit = $event">
                <el-option
                  v-for="(k, u) in { DAY: 'itemDay', MONTH: 'itemMonth', YEAR: 'itemYear' }"
                  :key="u"
                  :label="$t('windowTools.' + k)"
                  :value="u"
                />
              </el-select>
            </el-form-item>
          </div>
        </template>
        <el-form-item :label="$t('item.note')"><el-input v-model="form.note" maxlength="500" type="textarea" :rows="2" /></el-form-item>
      </details>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="cancel()">{{ $t('common.cancel') }}</el-button>
      <el-button
        type="primary"
        :disabled="conflicted || uploading || !form.name?.trim() || !!writes.notice.value"
        :loading="saving"
        @click="save"
        >{{ $t('common.confirm') }}</el-button
      >
    </template>
  </el-dialog>
  <ItemPinDialog ref="pinRef" @save="usePin" />
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Location } from '@element-plus/icons-vue'
import { itemApi, audienceApi } from '@/api'
import { useI18n } from 'vue-i18n'
import { dictText } from '@/utils/dict'
import VisibilityPicker from '@/components/common/VisibilityPicker.vue'
import AudiencePicker from '@/components/common/AudiencePicker.vue'
import { visibilityOptions as buildVisibilityOptions, needsAudience } from '@/utils/visibility'
import { useAudience } from '@/composables/useAudience'

import { useItemWrites, responseCode } from '../itemWrites'
import { useUserStore } from '@/stores/user'
import { anchorKey, isManual, sameId, canEditItem, placePath } from '../itemLocation'
import { allowsDestination, itemDraft, itemPatch, changeTarget, destinations, versionsFor, snapshotVersions } from '../itemDraft'
import ItemDestination from './ItemDestination.vue'
import ItemPinDialog from './ItemPinDialog.vue'
const props = defineProps({
  houses: { type: Array, default: () => [] },
  rooms: { type: Array, default: () => [] },
  furnitures: { type: Array, default: () => [] },
  itemTypes: { type: Array, default: () => [] },
})
const emit = defineEmits(['saved'])
const { t } = useI18n()

const visible = ref(false)
const form = ref({})

const visibilityOptions = computed(() => buildVisibilityOptions(t))
const { state: audience, load: loadAudience } = useAudience('item')

const writes = useItemWrites(),
  saving = ref(false),
  uploading = ref(false),
  pinRef = ref(null)
const original = ref({}),
  conflicted = ref(false)
async function loadLatest() {
  const stamp = session
  if (
    dirty.value &&
    !(await ElMessageBox.confirm(t('windowTools.replaceDraft'), t('common.warning'), { type: 'warning' }).catch(() => false))
  )
    return
  if (stamp !== session || !visible.value) return
  if (!original.value.id) {
    open(original.value)
    return
  }
  saving.value = true
  try {
    const fresh = (await itemApi.list({})).find((it) => sameId(it.id, original.value.id))
    if (stamp !== session || !visible.value) return
    if (!fresh || !canEditItem(fresh)) {
      await writes.rejectChange({ code: 404 })
      return
    }
    open(fresh)
  } catch (e) {
    if (stamp === session) await writes.rejectChange(e)
  } finally {
    saving.value = false
  }
}
const user = useUserStore()
const options = computed(() =>
  destinations(props.houses, props.rooms, props.furnitures, {
    none: t('windowTools.noAnchor'),
    library: t('item.library'),
  }).filter((d) => allowsDestination(original.value, d, user.userInfo?.familyId)),
)
const current = computed(() => options.value.find((d) => d.key === anchorKey(form.value)))
const changed = computed(() => original.value.id && anchorKey(original.value) !== anchorKey(form.value))
const previousPath = computed(
  () => options.value.find((d) => d.key === anchorKey(original.value))?.label || placePath(original.value) || t('windowTools.noAnchor'),
)
let session = 0,
  versions = {},
  initialSelection = '',
  initialForm = ''
const selected = () => JSON.stringify(audience.selected.map(String).sort())
const dirty = computed(
  () => visible.value && (JSON.stringify(form.value) !== initialForm || (initialSelection && selected() !== initialSelection)),
)
function open(row = {}) {
  if (!canEditItem(row)) return
  const stamp = ++session
  conflicted.value = false
  uploading.value = false
  original.value = itemDraft(row)
  const target = options.value.find((d) => d.key === anchorKey(original.value))
  if (target) Object.assign(original.value, { houseId: target.houseId, roomId: target.roomId })
  form.value = { ...original.value }
  versions = versionsFor([form.value], props.houses)
  initialForm = JSON.stringify(form.value)
  initialSelection = ''
  visible.value = true
  loadAudience(row.id ?? null, 'item', { applyDefaults: !row.id }).then(() => {
    if (stamp === session) initialSelection = selected()
  })
}
function choose(key) {
  const target = options.value.find((d) => d.key === key)
  if (!target) return
  form.value = changeTarget(form.value, target, original.value)
  versions = { ...versionsFor([target], props.houses), ...versions }
}
function clearPin() {
  Object.assign(form.value, { relX: null, relY: null, markSource: 'NONE' })
}
function usePin(pin, version) {
  if (version != null) versions[form.value.houseId] = version
  Object.assign(form.value, pin)
}
async function cancel() {
  if (saving.value) return
  if (
    dirty.value &&
    !(await ElMessageBox.confirm(t('windowTools.itemUnsaved'), t('common.warning'), { type: 'warning' }).catch(() => false))
  )
    return
  session++
  visible.value = false
}
async function upload(file) {
  const id = session
  uploading.value = true
  try {
    const result = await itemApi.uploadImage(file)
    if (id === session) form.value.imageUrl = result.url
  } catch {
    /* 上传失败保留旧图，公共拦截器显示原因。 */
  } finally {
    if (id === session) uploading.value = false
  }
  return false
}
async function save() {
  if (saving.value || conflicted.value || uploading.value) return
  const draft = form.value
  if (!draft.name?.trim()) return ElMessage.warning(t('item.itemNameRequired'))
  if (draft.shelfLife && draft.shelfLife !== original.value.shelfLife && !draft.shelfLifeUnit) draft.shelfLifeUnit = 'DAY'
  const body = itemPatch(original.value, draft)
  const changedAudience = audience.loaded && audience.canShare && (!draft.id || body.visibility != null || initialSelection !== selected())
  const recipients = changedAudience ? (needsAudience(draft.visibility) ? [...audience.selected] : []) : null
  const after = async (result) => {
    const id = draft.id ?? result?.id
    if (!id || !recipients || (!draft.id && !recipients.length)) return
    try {
      const res = await audienceApi.save('item', id, recipients)
      if (recipients.length && res?.targetCount === 0) ElMessage.info(t('audience.noTarget'))
    } catch {
      ElMessage.warning(t('audience.saveFailed'))
    }
  }
  saving.value = true
  try {
    if (!draft.id || Object.keys(body).length > 1 || changedAudience) {
      const previousVersion = versions[original.value.houseId]
      const saved = await writes.write(
        draft.id ? 'update' : 'create',
        { ...body, expectedPlanVersions: snapshotVersions([original.value, draft].filter(Boolean), versions) },
        draft.id,
        { houseId: draft.houseId, after },
      )
      emit('saved', { id: draft.id ?? saved?.id, before: original.value, body, previousVersion })
      if (!writes.notice.value) ElMessage.success(t('common.success'))
    }
    visible.value = false
  } catch (e) {
    conflicted.value = responseCode(e) === 409
  } finally {
    saving.value = false
  }
}
defineExpose({ open, dirty, visible })
</script>
<style scoped>
.item-fields :deep(.el-form-item) {
  margin-bottom: 13px;
}
.item-fields :deep(.el-form-item__label) {
  margin: 0 0 5px;
  line-height: 1.55;
}
.item-fields :deep(.el-form-item__content) {
  min-width: 0;
}
.item-fields :deep(.el-input-number),
.item-fields :deep(.el-date-editor.el-input) {
  width: 100%;
}
.item-measure {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.item-image-preview {
  display: block;
  width: 112px;
  height: 80px;
  object-fit: cover;
  border-radius: 10px;
}
.item-pin-actions {
  width: 100%;
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.item-pin-actions .el-button {
  margin: 0;
  min-height: 36px;
  padding: 5px;
}
.item-pin-actions .el-icon {
  margin-right: 4px;
}
.moved {
  width: 100%;
  background: var(--color-card-2);
  border-left: 3px solid var(--color-brand);
  border-radius: 8px;
  padding: 8px;
  font-size: 13px;
  overflow-wrap: anywhere;
  line-height: 1.6;
  margin: 5px 0;
}
.moved span {
  color: var(--color-text-secondary);
}
.item-more {
  border-top: 1px solid var(--color-border);
}
.item-more summary {
  cursor: pointer;
  padding: 12px 0;
  color: var(--color-brand);
  min-height: 42px;
}
</style>
