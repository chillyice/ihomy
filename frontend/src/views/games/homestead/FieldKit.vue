<template>
  <details class="hs-outfit">
    <summary>{{ $t('games.homestead.hands.title') }} · {{ summary }}</summary>
    <!-- 干活时想换套装:挑一套带上,不必回装备页 -->
    <div v-if="loadouts.length" class="hs-quick-loadout">
      <select v-model="picked" :aria-label="$t('games.homestead.gear.quickLoadout')">
        <option value="">{{ $t('games.homestead.gear.quickPick') }}</option>
        <option v-for="row in loadouts" :key="row.index" :value="String(row.index)">
          {{ row.name || $t('games.homestead.gear.loadoutN', { n: row.index }) }}
          <template v-if="row.boundSkill">· {{ skillName(row.boundSkill) }}</template>
          <template v-if="row.active">· {{ $t('games.homestead.gear.activeNow') }}</template>
        </option>
      </select>
      <button type="button" class="hs-mini is-main" :disabled="busy || !picked" @click="applyPicked">
        {{ $t('games.homestead.gear.loadoutApply') }}
      </button>
    </div>
    <div class="hs-work-choices">
      <button
        v-for="mode in ['work', 'combat']"
        :key="mode"
        type="button"
        class="hs-filter-chip"
        :class="{ 'is-on': view === mode }"
        :aria-pressed="view === mode"
        @click="override = mode"
      >
        {{ $t('games.homestead.hands.' + mode) }}
      </button>
    </div>
    <template v-if="view === 'combat'">
      <div class="hs-hand-pair">
        <article v-for="slot in hands" :key="slot.code" class="hs-hand">
          <small>{{ slot.name }}</small>
          <b>{{ slot.gear?.name || (slot.reserved ? $t('games.homestead.hands.occupied') : $t('games.homestead.slotEmpty')) }}</b>
          <span v-if="slot.attackType">{{ $t('games.homestead.attackTypes.' + slot.attackType) }}</span>
          <button v-if="slot.gear" type="button" class="hs-mini" :disabled="busy || slot.active" @click="selectHand(slot.code)">
            {{ $t(slot.active ? 'games.homestead.hands.selected' : 'games.homestead.hands.select') }}
          </button>
        </article>
      </div>
    </template>
    <template v-else>
      <div class="hs-hand-pair">
        <article class="hs-hand">
          <small>{{ $t('games.homestead.hands.main') }}</small
          ><b>{{ workHands.primary || $t('games.homestead.slotEmpty') }}</b>
        </article>
        <article class="hs-hand">
          <small>{{ $t('games.homestead.slot.OFF_HAND') }}</small>
          <b>{{ workHands.secondary?.rank ? workHands.secondary.name : $t('games.homestead.slotEmpty') }}</b>
          <span v-if="workHands.secondary?.rank">{{ workHands.secondary.bonusText }}</span>
        </article>
      </div>
      <details v-for="row in recipes" :key="row.code" class="hs-hand-recipe">
        <summary>{{ row.name }} · {{ $t('games.homestead.toolTier', { n: row.rank, max: 3 }) }}</summary>
        <p>{{ row.recipeEffect }}</p>
        <p v-if="row.pending" role="status">{{ row.pending }}</p>
        <template v-else-if="row.level">
          <p>{{ row.gate }}</p>
          <p>{{ row.cost }}</p>
          <button class="hs-mini" type="button" :disabled="busy || !row.ready" @click="craftWorkHand(row)">
            {{ $t('games.homestead.hands.build') }}
          </button>
        </template>
      </details>
    </template>
  </details>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({
  busy: Boolean,
  pane: String,
  workHands: Object,
  offhandRows: Array,
  slotRows: Array,
  selectHand: Function,
  craftWorkHand: Function,
  loadoutRows: { type: Array, default: () => [] },
  skills: { type: Array, default: () => [] },
  applyLoadout: Function,
})
const { t } = useI18n()
const override = ref('')
const picked = ref('')
watch([() => props.pane, () => props.workHands.group], () => {
  override.value = ''
})
const view = computed(() => override.value || (props.pane === 'DUNGEON' || props.workHands.group === 'combat' ? 'combat' : 'work'))
const hands = computed(() => props.slotRows.filter((row) => row.code === 'WEAPON' || row.code === 'OFF_HAND'))
const recipes = computed(() => (!props.workHands.secondary ? props.offhandRows : [props.workHands.secondary]))
/** 只能换「有件数」的预设;空预设换上等于全脱,不给这个口子 */
const loadouts = computed(() => props.loadoutRows.filter((row) => row.owned && row.pieces > 0))
const skillName = (code) => props.skills.find((row) => row.code === code)?.name || code
function applyPicked() {
  if (!picked.value) return
  props.applyLoadout?.(Number(picked.value))
  picked.value = ''
}
const summary = computed(() =>
  view.value === 'combat'
    ? hands.value.find((row) => row.active)?.gear?.name || t('games.homestead.attackTypes.UNARMED')
    : props.workHands.primary || t('games.homestead.hands.work'),
)
</script>
<style scoped>
.hs-outfit {
  border-block-end: 1px solid var(--color-border);
  padding-block: 0.4rem;
}
.hs-outfit summary {
  cursor: pointer;
}
.hs-outfit[open] > * + * {
  margin-block-start: 0.6rem;
}
.hs-hand-pair {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.5rem;
}
.hs-hand {
  display: grid;
  align-content: start;
  justify-items: start;
  gap: 0.25rem;
  border-inline-start: 2px solid var(--color-border);
  padding-inline-start: 0.5rem;
  overflow-wrap: anywhere;
}
.hs-hand-recipe p {
  margin-block: 0.3rem;
}
.hs-quick-loadout {
  display: flex;
  gap: 0.5rem;
  align-items: center;
}
.hs-quick-loadout select {
  flex: 1 1 auto;
  min-width: 0;
}
</style>
