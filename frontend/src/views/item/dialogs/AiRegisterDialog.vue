<template>
  <el-dialog
    v-model="visible"
    append-to-body
    :title="$t('windowTools.registerWords')"
    width="min(94vw,512px)"
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    :show-close="!saving"
  >
    <p class="review-hint">{{ $t('windowTools.previewWords') }}</p>
    <el-input
      v-model="text"
      type="textarea"
      :rows="2"
      maxlength="200"
      :placeholder="$t('item.aiRegisterPh')"
      :disabled="saving"
      :aria-label="$t('windowTools.draftFromVoice')"
      @keydown.ctrl.enter="preview"
    />
    <div class="ai-voice-row">
      <el-button text :class="{ recording }" :disabled="saving || parsing" :loading="processing" @click="$emit('voice')">
        <el-icon><Microphone /></el-icon> {{ recording ? $t('item.voiceStop') : $t('item.voiceDictate') }}
      </el-button>
      <el-button v-if="!result" text :disabled="saving || parsing || processing || recording" @click="manual">{{
        $t('windowTools.useText')
      }}</el-button>
    </div>
    <p v-if="failed" role="alert" class="review-alert">{{ $t('windowTools.parseFailed') }}</p>
    <section v-if="result" class="put-review">
      <h3>
        {{ result.plan.name }} <small>{{ $t('windowTools.unconfirmed') }}</small>
      </h3>
      <p>{{ matches.length ? $t('windowTools.previewMatches', { n: matches.length }) : $t('windowTools.emptyMove') }}</p>
      <div class="review-options">
        <label v-for="it in matches" :key="it.id" :class="{ checked: sameId(choice, it.id) }">
          <input v-model="choice" type="radio" name="which-entry" :value="it.id" :disabled="saving" />
          <img v-if="it.imageUrl && !broken.has(it.id)" loading="lazy" :src="it.imageUrl" :alt="it.name" @error="broken.add(it.id)" />
          <span>
            <strong>{{ it.name }}</strong> <small>{{ it.aliases }}</small>
            <span
              >{{ placePath(it) || $t('windowTools.noAnchor') }}<template v-if="it.position"> · {{ it.position }}</template></span
            >
          </span>
        </label>
        <label :class="{ checked: choice === 'new' }">
          <input v-model="choice" type="radio" name="which-entry" value="new" :disabled="saving" />
          <strong>{{ $t('windowTools.previewNew') }}</strong>
        </label>
      </div>
      <el-form label-position="top" :disabled="saving" @submit.prevent>
        <el-form-item :label="$t('windowTools.newLocation')">
          <ItemDestination v-model="key" :choices="options" />
          <span v-if="!key" class="review-alert">{{ $t(ambiguous ? 'windowTools.previewMany' : 'windowTools.unclearTarget') }}</span>
        </el-form-item>
        <el-form-item :label="$t('windowTools.placeInfo')">
          <el-input v-model="position" maxlength="50" clearable :placeholder="$t('item.positionPh')" />
          <span v-if="selected?.position" class="review-hint">{{ $t('windowTools.previewBefore') }} · {{ selected.position }}</span>
        </el-form-item>
      </el-form>
      <p v-if="selected && key && anchorKey(selected) !== key && hasPair(selected)" class="review-alert">
        {{ $t('windowTools.previewRemove') }}
      </p>
    </section>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button v-if="!result" type="primary" :disabled="!text.trim() || recording || processing" :loading="parsing" @click="preview">{{
        $t('windowTools.previewCheck')
      }}</el-button>
      <el-button v-else type="primary" :disabled="!valid || recording || processing" :loading="saving" @click="commit">{{
        choice === 'new' ? $t('windowTools.previewNewGo') : $t('windowTools.previewMoveGo')
      }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { Microphone } from '@element-plus/icons-vue'
import { itemApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { anchorKey, sameId, placePath, normalizedItem, canEditItem, hasPair } from '../itemLocation'
import { destinations, relocation, versionsFor, snapshotVersions, allowsDestination } from '../itemDraft'
import { useItemWrites } from '../itemWrites'
import ItemDestination from './ItemDestination.vue'
const props = defineProps({
  recording: Boolean,
  processing: Boolean,
  houses: { type: Array, required: true },
  rooms: { type: Array, required: true },
  furnitures: { type: Array, required: true },
})
const emit = defineEmits(['voice', 'manual', 'saved'])
const { t } = useI18n(),
  writes = useItemWrites(),
  user = useUserStore()
const visible = defineModel({ type: Boolean }),
  text = defineModel('text', { type: String, default: '' })
const saving = ref(false),
  parsing = ref(false),
  result = ref(null),
  failed = ref(false)
const choice = ref(null),
  key = ref(''),
  position = ref(''),
  ambiguous = ref(false),
  broken = ref(new Set())
const matches = computed(() => (result.value?.matches ?? []).filter(canEditItem).map(normalizedItem))
const selected = computed(() => matches.value.find((i) => sameId(i.id, choice.value)))
const options = computed(() =>
  destinations(props.houses, props.rooms, props.furnitures, { none: t('windowTools.noAnchor'), library: t('item.library') }).filter((d) =>
    allowsDestination(selected.value, d, user.userInfo?.familyId),
  ),
)
const target = computed(() => options.value.find((d) => d.key === key.value))
const valid = computed(
  () => target.value && (choice.value === 'new' || selected.value?.locationVersion != null) && position.value.length <= 50,
)
let seq = 0,
  versions = {}
function reset() {
  ++seq
  parsing.value = false
  failed.value = false
  result.value = null
  choice.value = null
  key.value = ''
  ambiguous.value = false
  position.value = ''
}
watch([text, visible], reset, { flush: 'sync' })
onBeforeUnmount(reset)
watch(choice, (_, prior) => {
  const old = matches.value.find((i) => sameId(i.id, prior))
  const proposed = result.value?.plan?.position
  if ((!position.value && !prior) || position.value === (proposed || old?.position || ''))
    position.value = proposed || selected.value?.position || ''
  if (key.value && !target.value) key.value = ''
})
async function preview() {
  if (!text.value.trim() || parsing.value || saving.value || props.processing || props.recording) return
  reset()
  const request = seq
  parsing.value = true
  try {
    const data = await itemApi.putPreview({ text: text.value.trim() })
    if (seq !== request) return
    if (!data.requiresConfirmation || !data.plan?.name) {
      failed.value = true
      return
    }
    result.value = data
    versions = versionsFor(
      props.houses.map((h) => ({ houseId: h.id })),
      props.houses,
    )
    const p = data.plan
    const list = p.furnitureId != null ? props.furnitures : props.rooms
    const current = list.find((x) => sameId(x.id, p.furnitureId ?? p.roomId))
    ambiguous.value = current && list.some((x) => x.name === current.name && !sameId(x.id, current.id))
    if (current && !ambiguous.value) key.value = anchorKey(p)
    position.value = p.position || ''
    if (matches.value.length === 1) choice.value = matches.value[0].id
    else if (!matches.value.length) choice.value = 'new'
  } catch (e) {
    if (request === seq) {
      failed.value = true
      await writes.rejectChange(e)
    }
  } finally {
    if (seq === request) parsing.value = false
  }
}
function manual() {
  if (result.value || saving.value || parsing.value || props.processing || props.recording) return
  const note = text.value.trim()
  visible.value = false
  emit('manual', { name: '', note })
}
async function commit() {
  if (!valid.value || saving.value || !result.value) return
  const dest = target.value
  if (choice.value === 'new') {
    const p = result.value.plan
    const draft = { ...p, houseId: dest.houseId, roomId: dest.roomId, furnitureId: dest.furnitureId, position: position.value }
    visible.value = false
    emit('manual', draft)
    return
  }
  const entry = relocation(selected.value, dest, position.value)
  if (Object.keys(entry).length === 2) return ElMessage.info(t('windowTools.moveNoChange'))
  saving.value = true
  try {
    await writes.write('locations', { items: [entry], expectedPlanVersions: snapshotVersions([selected.value, dest], versions) }, null, {
      houseId: null,
    })
    emit('saved')
    if (!writes.notice.value) ElMessage.success(t('common.success'))
    visible.value = false
  } catch {
    /* 保留用户核对过的原始描述及候选项。 */
  } finally {
    saving.value = false
  }
}
</script>
<style scoped>
.ai-voice-row {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  margin-top: 6px;
}
.ai-voice-row .el-button {
  margin: 0;
  padding: 5px;
}
.ai-voice-row .recording,
.review-alert {
  color: var(--el-color-danger);
}
.put-review h3 {
  margin: 8px 0 0;
  font-size: 16px;
}
.put-review p,
.review-hint,
.review-alert {
  font-size: 13px;
  line-height: 1.55;
  margin: 5px 0 10px;
}
.review-hint,
.put-review small {
  color: var(--color-text-secondary);
  font-weight: 400;
}
.put-review h3 small {
  font-size: 12px;
}
.review-options {
  display: grid;
  gap: 6px;
  margin-bottom: 12px;
}
.review-options label {
  display: flex;
  gap: 10px;
  align-items: center;
  min-height: 44px;
  padding: 8px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  cursor: pointer;
  line-height: 1.5;
  overflow-wrap: anywhere;
}
.review-options img {
  width: 38px;
  height: 38px;
  border-radius: 8px;
  object-fit: cover;
}
.review-options input {
  accent-color: var(--color-brand);
  flex-shrink: 0;
}
.review-options label.checked {
  border-color: var(--color-brand);
  background: rgba(var(--color-brand-rgb), 0.07);
}
.review-options span span {
  display: block;
  color: var(--color-text-secondary);
  font-size: 13px;
}
</style>
