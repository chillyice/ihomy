<template>
  <el-dialog append-to-body v-model="visible" :title="$t('windowTools.movable')" width="min(94vw,470px)" :close-on-click-modal="false">
    <el-form label-position="top" :disabled="saving" @submit.prevent>
      <el-form-item :label="$t('windowTools.newLocation')">
        <ItemDestination v-model="key" :choices="options" />
      </el-form-item>
      <div class="move-note" role="status">
        <strong>{{ $t('windowTools.moveSummary', { count: rows.length, pins: lostPins }) }}</strong>
        <div v-if="hidden">{{ $t('windowTools.moveHidden', { count: hidden }) }}</div>
      </div>
      <ul class="move-list">
        <li v-for="row in rows" :key="row.id">
          <strong>{{ row.name }}</strong>
          <span
            >{{ previous(row) }}<template v-if="row.position"> · {{ row.position }}</template></span
          >
        </li>
      </ul>
      <p role="alert" v-if="failed || blocked" class="move-feedback">{{ $t('windowTools.moveBlocked') }}</p>
      <p v-else-if="destination && !changed" class="move-feedback">{{ $t('windowTools.moveNoChange') }}</p>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" :disabled="!changed || blocked || !!writes.notice.value" @click="save">{{
        $t('common.confirm')
      }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import { anchorKey, canEditItem, hasPair, normalizedItem, placePath } from '../itemLocation'
import { useUserStore } from '@/stores/user'
import { allowsDestination, destinations, relocation, versionsFor, snapshotVersions } from '../itemDraft'
import { useItemWrites } from '../itemWrites'
import ItemDestination from './ItemDestination.vue'
const props = defineProps({
  houses: { type: Array, required: true },
  rooms: { type: Array, required: true },
  furnitures: { type: Array, required: true },
})
const emit = defineEmits(['applied'])
const { t } = useI18n()
const writes = useItemWrites()
const key = ref(''),
  visible = ref(false),
  saving = ref(false),
  failed = ref(false),
  hidden = ref(0),
  rows = ref([])
const options = computed(() =>
  destinations(props.houses, props.rooms, props.furnitures, { none: t('windowTools.noAnchor'), library: t('item.library') }),
)
const byKey = computed(() => new Map(options.value.map((x) => [x.key, x])))
const destination = computed(() => byKey.value.get(key.value))
const changed = computed(() => !!destination.value && rows.value.some((r) => anchorKey(r) !== key.value))
const lostPins = computed(() => (destination.value ? rows.value.filter((r) => hasPair(r) && anchorKey(r) !== key.value).length : 0))
const previous = (r) => byKey.value.get(anchorKey(r))?.label || placePath(r) || t('windowTools.verifyMark')
const user = useUserStore()
const blocked = computed(
  () =>
    !rows.value.length ||
    rows.value.some(
      (r) => !canEditItem(r) || r.locationVersion == null || !allowsDestination(r, destination.value, user.userInfo?.familyId),
    ),
)
let versions = {}
function open(selected, hiddenCount = 0) {
  if (selected.length > 200) return ElMessage.warning(t('windowTools.moveLimit'))
  rows.value = selected.map(normalizedItem)
  hidden.value = hiddenCount
  versions = versionsFor(
    props.houses.map((h) => ({ houseId: h.id })),
    props.houses,
  )
  key.value = ''
  visible.value = true
  failed.value = false
}
async function save() {
  if (!changed.value || blocked.value || saving.value) return
  saving.value = true
  try {
    const items = rows.value.map((row) => relocation(row, destination.value))
    await writes.write('locations', { items, expectedPlanVersions: snapshotVersions([...rows.value, destination.value], versions) }, null, {
      houseId: null,
    })
    visible.value = false
    emit('applied')
    if (!writes.notice.value) ElMessage.success(t('common.success'))
  } catch {
    failed.value = true
  } finally {
    saving.value = false
  }
}
defineExpose({ open })
</script>
<style scoped>
.move-note {
  padding: 12px;
  border-radius: 10px;
  background: var(--color-card-2);
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.move-list {
  list-style: none;
  margin: 10px 0 0;
  padding: 0;
  max-height: 30dvh;
  overflow: auto;
}
.move-list li {
  display: grid;
  gap: 4px;
  padding: 8px 0;
  border-bottom: 1px solid var(--color-border);
  overflow-wrap: anywhere;
}
.move-list span {
  font-size: 12px;
  line-height: 1.5;
  color: var(--color-text-secondary);
}
.move-feedback {
  color: var(--el-color-danger);
  font-size: 13px;
}
</style>
