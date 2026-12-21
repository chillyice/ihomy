<template>
  <div v-if="compact && route && row.artLevel >= stages[0]" class="arts">
    <strong>{{ art(route + '.n') }}</strong> · {{ activeArt }}
    <span v-if="row.encounterBonus"> · {{ art('bonus', { n: row.encounterBonus }) }}</span>
    <p v-if="extra[route]">{{ art(extra[route]) }}</p>
  </div>
  <div v-else-if="route && !compact" class="arts">
    <strong>{{ art(route + '.n') }}</strong> · {{ art('weapon') }}
    <ol>
      <li v-for="(level, i) in stages" :key="level" :class="{ active: row.artLevel >= level }">
        <b :aria-label="level + ' · ' + art(row.artLevel >= level ? 'ready' : 'locked')">{{ level }}</b>
        <span>{{ art(route + '.s.' + i) }}</span>
      </li>
    </ol>
    <div v-if="row.artLevel >= 25">
      <b v-if="row.encounterBonus">{{ art('bonus', { n: row.encounterBonus }) }}</b>
      <p v-if="extra[route]">{{ art(extra[route]) }}</p>
    </div>
    <small>{{ art('basis') }}</small>
  </div>
  <div v-if="job" class="arts">
    <strong>{{ art(job.key + '.n') }}</strong> · {{ art(job.kind) }} · {{ art(job.key + '.d') }}
  </div>
  <div v-if="row.code === 'STAR_SABRE'" class="arts">
    <strong>{{ art('STAR_SABRE.n') }}</strong> · {{ art('STAR_SABRE.d') }}
  </div>
  <div v-if="row.special" class="arts">
    <strong>{{ art(row.special + '.n') }}</strong> · <template v-if="!compact">{{ art('special') }} · </template
    >{{ art(row.special + '.d') }}
    <small style="display: block" v-if="synergy[row.special]"
      >{{ art('combo', { set: art(synergy[row.special] + '.n') }) }} · {{ art('combo_' + row.special) }}</small
    >
  </div>
  <div v-else-if="!compact && row.imprintSlot" class="arts">{{ art('imprint') }}</div>
</template>
<script setup>
import { computed } from 'vue'
import { isRoute, stages, useArtText, workArt } from './artMessages'
const props = defineProps({ compact: Boolean, row: { type: Object, required: true } })
const art = useArtText()
const extra = { MAUL: 'shatter', LANCE: 'skewer', BOW_AIM: 'snipe', STAFF_WOOD: 'thorn', STAFF_EARTH: 'rock', BASTION_SHIELD: 'rebound' }
const synergy = {
  THUNDER: 'TREASURE',
  HUNT: 'MARKSMAN',
  VITAL: 'BASTION',
  SHELL: 'BASTION',
  MOON: 'VANGUARD',
  RAIN: 'MARKSMAN',
  BLOOM: 'ARCANIST',
  QUAKE: 'VANGUARD',
}
const route = computed(() => (isRoute(props.row.branch) ? props.row.branch : null))
const activeArt = computed(() =>
  stages
    .filter((level) => level <= props.row.artLevel)
    .map((_, i) => art(route.value + '.s.' + i))
    .join(' · '),
)
const job = computed(() => workArt(props.row))
</script>
<style scoped>
.arts {
  --ink: var(--gs-accent, var(--color-brand));
  margin-block: 8px;
  padding: 8px 12px;
  border-inline-start: 3px solid var(--ink);
  background: color-mix(in srgb, var(--ink) 6%, transparent);
  font-size: 12px;
  line-height: 1.55;
  text-align: start;
  white-space: normal;
  overflow-wrap: anywhere;
}
p {
  margin: 3px 0;
}
strong,
.active b {
  color: var(--ink);
}
ol {
  list-style: none;
  padding: 0;
  margin: 6px 0;
  display: grid;
  gap: 5px;
}
li {
  display: grid;
  grid-template-columns: 32px 1fr;
  gap: 8px;
  align-items: start;
  color: var(--color-text-secondary);
}
li b {
  text-align: center;
  border-radius: 12px;
  border: 1px dashed currentColor;
  font-variant-numeric: tabular-nums;
}
.active {
  color: var(--color-text-primary);
}
.active b {
  border-style: solid;
  background: color-mix(in srgb, var(--ink) 10%, transparent);
}
small {
  color: var(--color-text-secondary);
  font-size: 11px;
}
</style>
