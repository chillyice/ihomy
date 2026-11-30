<template>
  <details class="hs-outfit">
    <summary>{{ $t('games.homestead.hands.title') }} · {{ summary }}</summary>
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
})
const { t } = useI18n()
const override = ref('')
watch([() => props.pane, () => props.workHands.group], () => {
  override.value = ''
})
const view = computed(
  () => override.value || (props.pane === 'GEAR' || props.pane === 'DUNGEON' || props.workHands.group === 'combat' ? 'combat' : 'work'),
)
const hands = computed(() => props.slotRows.filter((row) => row.code === 'WEAPON' || row.code === 'OFF_HAND'))
const recipes = computed(() => (props.pane === 'GEAR' || !props.workHands.secondary ? props.offhandRows : [props.workHands.secondary]))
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
</style>
