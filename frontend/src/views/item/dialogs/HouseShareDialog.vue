<template>
  <el-dialog
    v-model="visible"
    append-to-body
    class="dialog-md"
    :title="$t('item.shareHouse')"
    :show-close="!saving"
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
  >
    <p class="share-tip">{{ $t('item.shareHouseTip', { house: house?.name || '' }) }}</p>
    <p v-if="loading" role="status">{{ $t('windowTools.shareRead') }}</p>
    <div v-else-if="failed" role="alert">
      <p>{{ $t('windowTools.shareUnread') }}</p>
      <el-button @click="load">{{ $t('windowTools.reloadPlan') }}</el-button>
    </div>
    <template v-else>
      <el-checkbox-group v-if="candidates.length" v-model="checked" :disabled="saving" class="share-families">
        <el-checkbox v-for="f in candidates" :key="f.familyId" :value="f.familyId" :label="f.name" />
      </el-checkbox-group>
      <el-empty v-else :image-size="60" :description="$t('item.shareHouseNoCandidate')" />
      <p v-if="revokeNames" class="share-warning" role="status">{{ $t('windowTools.shareRemove') }} · {{ revokeNames }}</p>
      <p v-if="house?.planVersion == null || !writes.supported.value" role="status">{{ $t('windowTools.oldService') }}</p>
    </template>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!canSave" :loading="saving" @click="save">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, computed, onBeforeUnmount, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { itemApi, authApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useI18n } from 'vue-i18n'
import { sameId } from '@/utils/itemLookup'
import { useItemWrites, responseCode } from '../itemWrites'

const { t } = useI18n()
const user = useUserStore()
const writes = useItemWrites()
const visible = ref(false)
const saving = ref(false)
const loading = ref(false)
const failed = ref(false)
const house = ref(null)
const candidates = ref([])
const checked = ref([])
const previous = ref([])
const removed = computed(() => previous.value.filter((s) => !checked.value.some((id) => sameId(id, s.familyId))))
const revokeNames = computed(() => removed.value.map((s) => s.familyName || t('windowTools.shareOther', { id: s.familyId })).join(' · '))
const canSave = computed(
  () =>
    visible.value &&
    !saving.value &&
    !failed.value &&
    !loading.value &&
    writes.supported.value &&
    !writes.notice.value &&
    house.value?.planVersion != null &&
    (removed.value.length > 0 || checked.value.length !== previous.value.length),
)
let sequence = 0
watch(
  visible,
  (open) => {
    if (!open) sequence++
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => {
  sequence++
})

function open(row) {
  // 保存使用打开时的版本。后台刷新不应替换当前清单对应的版本。
  house.value = { id: row.id, name: row.name, planVersion: row.planVersion }
  visible.value = true
  return load()
}

async function load() {
  const request = ++sequence
  candidates.value = []
  checked.value = []
  previous.value = []
  failed.value = false
  loading.value = true
  try {
    const [families, shares] = await Promise.all([authApi.families(), itemApi.houseShares(house.value.id)])
    if (sequence !== request) return
    if (!Array.isArray(families) || !Array.isArray(shares)) throw Error('missing grant list')
    candidates.value = families.filter((f) => !sameId(f.familyId, user.userInfo?.familyId))
    previous.value = shares
    checked.value = candidates.value.filter((f) => shares.some((s) => sameId(s.familyId, f.familyId))).map((f) => f.familyId)
  } catch (e) {
    if (sequence !== request) return
    failed.value = true
    await writes.rejectChange(e)
  } finally {
    if (sequence === request) loading.value = false
  }
}

async function save() {
  if (!canSave.value) return
  const { id, name, planVersion } = house.value
  const request = sequence
  const familyIds = [...checked.value]
  saving.value = true
  try {
    if (revokeNames.value) {
      const confirmed = await ElMessageBox.confirm(
        t('windowTools.shareVerify', { name }) + '\n' + revokeNames.value,
        t('windowTools.shareRevoke'),
        { type: 'warning', confirmButtonText: t('windowTools.shareRevoke'), cancelButtonText: t('common.cancel') },
      ).then(
        () => true,
        () => false,
      )
      if (!confirmed || request !== sequence) return
    }
    await writes.write('saveHouseShares', { familyIds, expectedPlanVersions: { [id]: planVersion } }, id, { houseId: id })
    if (sequence !== request) return
    if (!writes.notice.value) ElMessage.success(t('common.success'))
    visible.value = false
  } catch (e) {
    if (sequence === request && [401, 403, 404, 409].includes(responseCode(e))) visible.value = false
  } finally {
    saving.value = false
  }
}
defineExpose({ open })
</script>

<style scoped>
.share-tip {
  margin: 0 0 14px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.6;
}
.share-warning {
  color: var(--el-color-warning);
  overflow-wrap: anywhere;
}
.share-families {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 20px;
}
.share-families :deep(.el-checkbox) {
  min-height: 44px;
  max-width: 100%;
  margin: 0;
  white-space: normal;
}
.share-families :deep(.el-checkbox__label) {
  overflow-wrap: anywhere;
}
</style>
