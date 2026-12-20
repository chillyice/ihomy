<template>
  <ActionDialog v-model="open" :title="$t('games.homestead.compareGear.autoPreview', { goal })">
    <div class="recommend">
      <label v-if="!preset && focus !== 'POWER'" class="picker">
        {{ $t('games.homestead.compareGear.target') }}
        <select v-model="skill" :disabled="busy">
          <option value="">{{ $t('games.homestead.compareGear.combined') }}</option>
          <option v-for="row in options" :key="row.code" :value="row.code">
            {{ row.name }} · {{ $t('games.homestead.level', { n: row.level }) }}
          </option>
        </select>
      </label>
      <p v-if="preset">{{ $t('games.homestead.compareGear.presetHint') }}</p>
      <p v-else-if="focus === 'POWER'">{{ $t('games.homestead.compareGear.powerHint') }}</p>
      <p v-else>{{ $t('games.homestead.compareGear.' + (skill ? 'skillHint' : 'combinedHint')) }}</p>
      <p v-if="preview?.unavailable?.length" class="notice">
        {{ $t('games.homestead.compareGear.omitted', { names: preview.unavailable.map((code) => slotName(code)).join(' · ') }) }}
      </p>
      <p v-if="preset && preview?.skills?.total">{{ $t('games.homestead.gear.loadoutSkills', { n: preview.skills.total }) }}</p>
      <p v-if="changed" class="notice" role="status">{{ $t('games.homestead.compareGear.reevaluate') }}</p>
      <div v-if="failed">
        {{ $t('games.homestead.compareGear.failed') }}
        <button type="button" class="hs-mini" @click="retry++">{{ $t('common.retry') }}</button>
      </div>
      <p v-else-if="!preview" role="status">{{ $t('common.loading') }}</p>
      <p v-else-if="!changes.length" role="status">{{ $t('games.homestead.compareGear.' + reason) }}</p>
      <template v-else>
        <dl class="changes">
          <div v-for="row in changes" :key="row.slot">
            <dt>{{ slotName(row.slot) }}</dt>
            <dd>
              {{ label(row.currentId, row.currentTool) }} → <b>{{ label(row.nextId, row.nextTool) }}</b>
            </dd>
          </div>
        </dl>
        <GearChanges :snapshot="preview" :skills="skills" :sets="sets" />
      </template>
    </div>
    <template #footer>
      <button type="button" class="hs-mini" :disabled="busy" @click="open = false">
        {{ $t(canApply ? 'common.cancel' : 'common.close') }}
      </button>
      <button v-if="canApply" type="button" class="hs-mini is-main" :disabled="busy" @click="confirm">
        {{ preset ? $t('games.homestead.gear.loadoutApply') : $t('games.homestead.compareGear.readyWear', { n: changes.length }) }}
      </button>
    </template>
  </ActionDialog>
</template>

<script setup>
import { computed, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import ActionDialog from './ActionDialog.vue'
import GearChanges from './GearChanges.vue'

const focus = defineModel({ type: String, default: '' })
const preset = defineModel('preset', { type: Number, default: 0 })
const props = defineProps({
  applyPreset: Function,
  skills: { type: Array, required: true },
  workSkill: String,
  outfit: String,
  pieces: { type: Array, required: true },
  tools: { type: Array, required: true },
  slotName: { type: Function, required: true },
  sets: { type: Array, required: true },
  busy: Boolean,
  apply: { type: Function, required: true },
})
const emit = defineEmits(['applied'])
const { t } = useI18n()
const skill = ref('')
const preview = shallowRef(null)
const changed = ref(false)
const failed = ref(false)
const retry = ref(0)
const open = computed({
  get: () => !!focus.value || !!preset.value,
  set: (v) => {
    if (!v) {
      focus.value = ''
      preset.value = 0
    }
  },
})
const goal = computed(() =>
  preset.value ? t('games.homestead.gear.loadoutN', { n: preset.value }) : focus.value ? t('games.homestead.gear.auto.' + focus.value) : '',
)
const options = computed(() => props.skills.filter((s) => focus.value !== 'YIELD' || s.kind === 'GATHER'))
const changes = computed(() => preview.value?.changes || [])
const canApply = computed(() => !failed.value && (changes.value.length || (preset.value && preview.value)))
const reason = computed(() => {
  if (preset.value) return 'samePreset'
  if (!skill.value) return 'sameOutfit'
  return focus.value === 'XP' && options.value.find((s) => s.code === skill.value)?.maxed ? 'noXp' : 'noBenefit'
})
function label(id, tool) {
  const item = id ? props.pieces.find((g) => g.id === id) : null
  if (item) return [item.enhance ? '+' + item.enhance : '', item.name, item.qualityText].filter(Boolean).join(' ')
  const hand = tool ? props.tools.find((row) => row.code === tool) : null
  if (hand) return hand.name + ' ' + hand.tierText
  return t('games.homestead.compareGear.emptySlot')
}

watch(
  focus,
  (mode) => {
    changed.value = false
    if (mode) skill.value = mode !== 'POWER' && options.value.some((s) => s.code === props.workSkill) ? props.workSkill : ''
  },
  { immediate: true },
)
watch(
  [focus, skill, () => props.outfit, retry, preset],
  async ([mode, target, , , index], previous, cleanup) => {
    let valid = true
    cleanup(() => {
      valid = false
    })
    preview.value = null
    failed.value = false
    if (!mode && !index) return
    if (previous?.[0] === mode && previous?.[1] === target && previous?.[2] !== props.outfit) changed.value = true
    if (previous?.[1] !== target) changed.value = false
    try {
      const result = index ? await homesteadApi.previewLoadout(index) : await homesteadApi.previewAutoGear(mode, target)
      if (!valid) return
      if (!result?.stamp || (index ? result.index !== index : result.focus !== mode || result.skill !== target)) failed.value = true
      else preview.value = result
    } catch {
      if (valid) failed.value = true
    }
  },
  { immediate: true },
)
async function confirm() {
  const plan = preview.value
  if (!plan || !canApply.value || props.busy) return
  const result = preset.value ? await props.applyPreset(plan.index, plan.stamp) : await props.apply(plan.focus, plan.skill, plan.stamp)
  if (!result) return
  if (result.gearPlanChanged) {
    changed.value = true
    retry.value++
    return
  }
  open.value = false
  emit('applied')
}
</script>
<style scoped>
.recommend {
  display: grid;
  min-width: 0;
  gap: 10px;
  color: var(--color-text);
  font-size: 13px;
  line-height: 1.55;
}
.picker {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
select {
  flex: 1 1 152px;
  min-width: 0;
  max-width: 100%;
  min-height: 34px;
  border: 1px solid var(--hs-line);
  border-radius: 8px;
  padding: 4px;
  background: var(--color-card);
  color: inherit;
}
p,
.changes,
dd {
  margin: 0;
}
p,
dt {
  color: var(--color-text-secondary);
}
.notice {
  color: var(--el-color-warning);
}
.changes > div {
  display: grid;
  grid-template-columns: minmax(42px, auto) minmax(0, 1fr);
  gap: 4px 8px;
  padding: 6px 0;
  border-bottom: 1px solid var(--hs-line);
  overflow-wrap: anywhere;
}
.changes b {
  color: var(--gs-accent);
}
</style>
