<template>
  <div class="cs-school">
    <button class="hs-filter-chip cs-entry" type="button" @click="showSchool">
      <b>{{ title }}</b>
      <span>{{ $t('games.homestead.level', { n: row.level }) }}</span>
    </button>
    <ActionDialog v-model="open" :title="title">
      <nav class="action-tabs" :aria-label="title">
        <button type="button" :aria-pressed="view === 'pool'" @click="view = 'pool'">{{ $t('games.homestead.battle.tabs.skill') }}</button>
        <button type="button" :aria-pressed="view === 'slots'" @click="view = 'slots'">
          {{ $t('games.homestead.battle.slots') }} · {{ draft.length }}/{{ maxSlots }}
        </button>
      </nav>
      <template v-if="view === 'pool'">
        <p v-if="row.xpToNext != null" class="cs-note">
          {{ $t('games.homestead.battle.schoolLevel', { n: row.level }) }} ·
          {{
            row.xpToNext > 0
              ? $t('games.homestead.professions.progress', { xp: row.xp, next: row.xpToNext })
              : $t('games.homestead.skillXpMax')
          }}
        </p>
        <template v-if="skill">
          <select
            class="cs-picker"
            :aria-label="$t('games.homestead.battle.tabs.skill')"
            :value="skill.code"
            @change="chosen = $event.target.value"
          >
            <option v-for="one in row.skills" :key="one.code" :value="one.code">{{ skillTitleOf(one.code) }}</option>
          </select>
          <p v-if="!skill.unlocked" class="cs-note">{{ $t('games.homestead.battle.needLevel', { n: skill.reqLevel }) }}</p>
          <p v-else-if="!skill.learned" class="cs-note">
            {{ $t('games.homestead.battle.needBook') }}
            <template v-if="skill.bookQty"> · {{ $t('games.homestead.battle.bookQty', { n: skill.bookQty }) }}</template>
          </p>
          <p v-else-if="skill.xpToNext" class="cs-note">
            {{ $t('games.homestead.battle.proficiency', { level: skill.level, max: maxLevel }) }} · {{ skill.xp }}/{{ skill.xpToNext }}
          </p>
          <p v-else class="cs-note">{{ $t('games.homestead.battle.proficiencyMax', { n: maxLevel }) }}</p>
          <button
            v-if="skill.unlocked && !skill.learned"
            type="button"
            class="hs-mini"
            :disabled="busy || !skill.bookQty"
            :title="skill.bookQty ? $t('games.homestead.battle.learnHint') : $t('games.homestead.battle.noBook')"
            @click="$emit('learn', skill.code)"
          >
            {{ $t('games.homestead.battle.learn') }}
          </button>
          <button
            v-else
            type="button"
            class="hs-mini"
            :disabled="!canPick(skill) || (full && !draft.includes(skill.code))"
            @click="$emit('toggle', skill)"
          >
            {{ $t(draft.includes(skill.code) ? 'games.homestead.battle.removeSlot' : 'games.homestead.battle.addSlot') }}
          </button>
        </template>
      </template>
      <template v-else-if="slot">
        <select class="cs-picker" :aria-label="$t('games.homestead.battle.slots')" :value="slot" @change="chosenSlot = $event.target.value">
          <option v-for="(code, index) in draft" :key="code" :value="code">{{ index + 1 }}. {{ skillTitleOf(code) }}</option>
        </select>
        <label class="cs-trigger">
          {{ $t('games.homestead.combatTime.trigger') }}
          <select :value="triggerOf(slot).kind" @change="setKind(slot, $event.target.value)">
            <option v-for="kind in triggerKinds" :key="kind" :value="kind" :disabled="kind === 'ON_CONTROL' && slot !== 'COMMON_CLEANSE'">
              {{ $t('games.homestead.combatTime.' + kind) }}
            </option>
          </select>
          <template v-if="threshold(triggerOf(slot).kind)">
            <input
              type="number"
              min="1"
              max="99"
              step="1"
              :aria-label="$t('games.homestead.combatTime.threshold')"
              :value="triggerOf(slot).value_bp / 100"
              @input="setThreshold(slot, $event.target.value)"
            />
            %
          </template>
        </label>
        <div class="cs-actions">
          <button type="button" class="hs-mini" :disabled="slotIndex === 0" @click="moveSlot(-1)">
            {{ $t('games.homestead.battle.moveUp') }}
          </button>
          <button type="button" class="hs-mini" :disabled="slotIndex === draft.length - 1" @click="moveSlot(1)">
            {{ $t('games.homestead.battle.moveDown') }}
          </button>
          <button type="button" class="hs-mini" @click="$emit('remove', slotIndex)">{{ $t('games.homestead.battle.removeSlot') }}</button>
        </div>
      </template>
      <p v-else class="cs-note">{{ $t('games.homestead.battle.defaultOrder') }}</p>
      <template #footer>
        <div class="action-buttons">
          <button type="button" class="hs-mini" :disabled="busy || (!draft.length && !saved.length)" @click="$emit('reset')">
            {{ $t('games.homestead.battle.resetOrder') }}
          </button>
          <button type="button" class="hs-card-go" :disabled="busy || !dirty" @click="$emit('save', draft.map(triggerOf))">
            {{ $t('games.homestead.battle.saveOrder') }}
          </button>
        </div>
      </template>
    </ActionDialog>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import ActionDialog from './ActionDialog.vue'
const props = defineProps({
  row: { type: Object, required: true },
  title: { type: String, default: '' },
  draft: { type: Array, default: () => [] },
  saved: { type: Array, default: () => [] },
  maxSlots: { type: Number, default: 5 },
  maxLevel: { type: Number, default: 1 },
  skillTitleOf: { type: Function, required: true },
  busy: Boolean,
})
const emit = defineEmits(['move', 'remove', 'toggle', 'save', 'reset', 'learn'])
const open = ref(false)
const view = ref('pool')
const chosen = ref('')
const chosenSlot = ref('')
const skill = computed(() => props.row.skills?.find((one) => one.code === chosen.value) || props.row.skills?.[0])
const slot = computed(() => (props.draft.includes(chosenSlot.value) ? chosenSlot.value : props.draft[0]))
const slotIndex = computed(() => props.draft.indexOf(slot.value))
function moveSlot(step) {
  chosenSlot.value = slot.value
  emit('move', slotIndex.value, step)
}
function showSchool() {
  view.value = 'pool'
  open.value = true
}
const full = computed(() => props.draft.length >= props.maxSlots)
/** 排进技能栏要同时满足:流派等级到了、也学过那本技能书 */
const canPick = (one) => !!one.unlocked && !!one.learned
const triggerKinds = ['ALWAYS', 'SELF_HP_BELOW', 'SELF_MP_BELOW', 'ON_CONTROL', 'FOE_BOSS']
const always = { kind: 'ALWAYS', value_bp: null }
const edits = ref({})
const threshold = (kind) => kind === 'SELF_HP_BELOW' || kind === 'SELF_MP_BELOW'
const savedTrigger = (code) => props.row.triggers?.[props.saved.indexOf(code)] || always
const triggerOf = (code) => edits.value[code] || savedTrigger(code)
function setKind(code, kind) {
  edits.value[code] = { kind, value_bp: threshold(kind) ? 5000 : null }
}
function setThreshold(code, value) {
  edits.value[code] = { kind: triggerOf(code).kind, value_bp: Math.max(100, Math.min(9900, Math.round(Number(value) * 100))) }
}
watch(
  () => JSON.stringify([props.row.school, props.saved, props.row.triggers]),
  () => {
    edits.value = {}
  },
)
const dirty = computed(() => {
  const now = props.draft
  const before = props.saved
  return (
    now.length !== before.length ||
    now.some(
      (code, i) =>
        code !== before[i] || triggerOf(code).kind !== savedTrigger(code).kind || triggerOf(code).value_bp !== savedTrigger(code).value_bp,
    )
  )
})
</script>
<style scoped>
.cs-entry,
.cs-actions,
.cs-trigger {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.cs-entry {
  gap: 10px;
}
.cs-entry span,
.cs-note {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.cs-note,
.cs-picker,
.cs-trigger,
.cs-actions {
  margin: 8px 0;
}
.cs-picker,
.cs-trigger select,
.cs-trigger input {
  min-width: 0;
  max-width: 100%;
  border: 1px solid var(--hs-line);
  border-radius: 7px;
  padding: 5px 8px;
  color: var(--color-text);
  background: var(--color-card);
  font: inherit;
}
.cs-picker {
  width: 100%;
  box-sizing: border-box;
}
.cs-trigger input {
  width: 4em;
}
</style>
