<template>
  <details ref="sheet" class="hs-inspector prof-sheet" @toggle="onToggle">
    <summary>
      <strong>{{ $t('games.homestead.professions.title') }}</strong>
      <i18n-t keypath="games.homestead.professions.combatLevel" scope="global" tag="span">
        <template #n
          ><b>{{ professions.combatLevel }}</b></template
        >
      </i18n-t>
    </summary>
    <dl class="prof-rows">
      <div v-for="row in professions.rows" :key="row.code" :class="{ 'is-focused': focus === row.code }" tabindex="-1">
        <dt :title="$t('games.homestead.professions.desc.' + row.code)">
          <span aria-hidden="true">{{ row.icon }}</span> {{ $t('games.homestead.professions.' + row.code) }}
        </dt>
        <dd>
          <b>{{ $t('games.homestead.level', { n: row.level }) }}</b>
          <small>{{
            row.nextXp > 0
              ? $t('games.homestead.professions.progress', { xp: row.xp, next: row.nextXp })
              : $t('games.homestead.professions.mastered')
          }}</small>
        </dd>
        <dd v-if="row.code === focus" class="prof-description">{{ $t('games.homestead.professions.desc.' + row.code) }}</dd>
      </div>
    </dl>
    <dl class="prof-derived">
      <div v-for="key in derivedKeys" :key="key">
        <dt>{{ $t('games.homestead.professions.stats.' + key) }}</dt>
        <dd>{{ displayStat(key) }}</dd>
      </div>
    </dl>
    <dl v-if="professions.traits" class="prof-derived">
      <div v-for="[key, label] in secondary" :key="key">
        <dt>{{ $t('games.homestead.combatTime.' + label) }}</dt>
        <dd>{{ secondaryValue(key) }}</dd>
      </div>
    </dl>
    <dl v-if="schools.length" class="prof-rows">
      <div v-for="row in schools" :key="row.school">
        <dt>{{ skillName(row.school) }}</dt>
        <dd>
          <b>{{ $t('games.homestead.level', { n: row.level }) }}</b>
          <small v-if="row.xpToNext != null">{{
            row.xpToNext > 0
              ? $t('games.homestead.professions.progress', { xp: row.xp, next: row.xpToNext })
              : $t('games.homestead.skillXpMax')
          }}</small>
        </dd>
      </div>
    </dl>
  </details>
</template>

<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

const props = defineProps({ professions: Object, focus: String, schools: { type: Array, default: () => [] }, skillName: Function })
const emit = defineEmits(['clear-focus'])
const { t } = useI18n()
const sheet = ref(null)
const derivedKeys = ['maxHp', 'maxMp', 'armor', 'elementResist', 'hitBp', 'intervalMs', 'critBp', 'damage']
const secondary = [
  ['lifeStealBp', 'LIFESTEAL'],
  ['blockBp', 'block'],
  ['controlResistBp', 'resist'],
  ['pierceBp', 'PIERCE'],
  ['hasteBp', 'haste'],
  ['mpRegenTenths', 'regen'],
  ['hitBonusBp', 'HIT'],
  ['critBp', 'CRIT'],
  ['evadeBp', 'EVADE'],
  ['reflectBp', 'REFLECT'],
]
function secondaryValue(key) {
  const value = Number(props.professions.traits[key]) || 0
  if (key === 'mpRegenTenths') return t('games.homestead.combatTime.perSecond', { n: value / 10 })
  const raw = props.professions.weaponTraits?.[key === 'hitBonusBp' ? 'hitBp' : key] || 0
  return raw ? t('games.homestead.combatTime.fromWeapon', { total: value / 100, weapon: raw / 100 }) : value / 100 + '%'
}
function displayStat(key) {
  const value = props.professions.derived?.[key]
  if (value == null) return '—'
  if (key === 'intervalMs') return t('games.homestead.professions.seconds', { n: Number((value / 1000).toFixed(3)) })
  if (key === 'hitBp' || key === 'critBp') return value / 100 + '%'
  return value
}
watch(
  [() => props.focus, sheet],
  ([focus, element]) => {
    if (!focus || !element) return
    element.open = true
    const row = element.querySelector('.is-focused')
    row?.focus({ preventScroll: true })
    row?.scrollIntoView({ block: 'nearest' })
  },
  { flush: 'post' },
)
function onToggle(event) {
  if (!event.currentTarget.open && props.focus) emit('clear-focus')
}
</script>

<style scoped>
.prof-sheet summary {
  cursor: pointer;
}
.prof-sheet summary span {
  margin-inline-start: 0.75em;
  color: var(--color-text-secondary);
}
.prof-sheet summary b {
  color: var(--color-text);
  font-size: 1.4em;
  font-variant-numeric: tabular-nums;
}
.prof-rows,
.prof-derived {
  margin: 0.75em 0 0;
}
.prof-rows > div,
.prof-derived > div {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.25em 0.6em;
  padding: 5px 8px;
  border-bottom: 1px solid var(--hs-line-soft);
}
.prof-rows dd,
.prof-derived dd {
  margin: 0;
  font-variant-numeric: tabular-nums;
}
.prof-rows small {
  margin-inline-start: 0.7em;
  color: var(--color-text-secondary);
}
.prof-rows .is-focused {
  background: color-mix(in srgb, var(--tier-9) 12%, var(--color-card));
  border-radius: 6px;
}
.prof-description {
  flex-basis: 100%;
  color: var(--color-text-secondary);
}
.prof-derived {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 12em), 1fr));
  gap: 0 0.75em;
}
</style>
