<template>
  <article class="earnings" :aria-label="art('profits')">
    <header>
      <div>
        <small>{{ art(active ? 'live' : 'recent') }}</small>
        <h3>{{ title }}</h3>
      </div>
      <button type="button" class="hs-mini" @click="$emit('back')">{{ art('back') }}</button>
    </header>
    <p v-if="!record">{{ art('noRounds') }}</p>
    <template v-else>
      <p class="rounds">{{ art('record', { n: record.rounds, wins: record.wins, waves: record.waves, time: elapsed }) }}</p>
      <div class="summary">
        <div>
          <small>{{ art('net') }}</small
          ><strong>{{ signed(record.coins - record.lostFees) }}</strong>
          <small>{{ art('fees', { coins: number(record.coins), fees: number(record.lostFees) }) }}</small>
        </div>
        <div>
          <small>{{ art('xp') }}</small
          ><strong>{{ signed(record.xp) }}</strong>
          <small>{{ art('training', { n: number(total(record.skillXp)) }) }}</small>
        </div>
      </div>
      <section v-for="group in groups" :key="group.key">
        <h4>
          {{ art(group.key) }} <span>{{ number(group.count) }}</span>
        </h4>
        <div class="items">
          <button
            v-for="[code, amount] in group.rows"
            type="button"
            :key="code"
            :class="{ cost: group.key === 'spent' }"
            @click="group.key === 'plans' ? $emit('blueprint', code) : $emit('inspect', code)"
          >
            <ReferenceIcon :code="group.key === 'plans' ? code.slice(3) : code" />
            <span>{{ group.key === 'plans' ? patternName(code) : itemName(code) || code }}</span>
            <b>{{ signed(group.key === 'spent' ? -amount : amount) }}</b>
          </button>
        </div>
      </section>
      <p v-if="!groups.length">{{ art('emptyBag') }}</p>
      <div class="experience">
        <section v-for="column in xpRows" :key="column.key">
          <h4>{{ art(column.key) }}</h4>
          <dl v-if="column.rows.length">
            <div v-for="[code, value] in column.rows" :key="code">
              <dt>{{ column.key === 'xp' ? $t('games.homestead.professions.' + code) : skillName(code) }}</dt>
              <dd>{{ signed(value) }}</dd>
            </div>
          </dl>
          <small v-else>{{ art('noXp') }}</small>
        </section>
      </div>
      <p class="note">{{ art('settled') }}</p>
    </template>
  </article>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useArtText } from './artMessages'
import ReferenceIcon from './ReferenceIcon.vue'

const props = defineProps({
  record: Object,
  active: Boolean,
  title: String,
  itemName: Function,
  patternName: Function,
  skillName: Function,
})
defineEmits(['inspect', 'blueprint', 'back'])
const art = useArtText()
const { locale } = useI18n()
const number = (n) => Number(n || 0).toLocaleString(locale.value)
const signed = (n) => (n > 0 ? '+' : '') + number(n)
const total = (bag) => Object.values(bag || {}).reduce((a, b) => a + b, 0)
const elapsed = computed(() => {
  const seconds = Math.floor((props.record?.durationMs || 0) / 1000)
  return [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60].map((n) => String(n).padStart(2, '0')).join(':')
})
const entries = (bag) =>
  Object.entries(bag || {})
    .filter(([, n]) => n > 0)
    .sort((a, b) => b[1] - a[1])
const groups = computed(() => {
  const e = props.record
  const loot = entries(e.loot)
  return [
    { key: 'books', rows: loot.filter(([code]) => code.startsWith('BOOK_')) },
    { key: 'goods', rows: loot.filter(([code]) => !code.startsWith('BOOK_')) },
    { key: 'plans', rows: (e.blueprints || []).map((code) => [code, 1]) },
    { key: 'spent', rows: entries(e.consumed) },
  ]
    .filter((g) => g.rows.length)
    .map((g) => ({ ...g, count: total(Object.fromEntries(g.rows)) }))
})
const xpRows = computed(() => [
  { key: 'xp', rows: entries(props.record.professionXp) },
  { key: 'skillXp', rows: entries(props.record.skillXp) },
])
</script>

<style scoped>
.earnings {
  color: var(--color-text-primary);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  min-width: 0;
  overflow-wrap: anywhere;
  padding: 4px 2px 12px;
}
header,
h4,
dl div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
h3,
h4,
p,
dl,
dd {
  margin: 0;
}
h3 {
  font-size: 18px;
  margin-block: 3px;
}
h4 {
  font-size: 13px;
  padding: 12px 0 7px;
  border-top: 1px dashed var(--hs-line, var(--color-border));
}
section {
  margin-top: 12px;
  min-width: 0;
}
small,
p {
  color: var(--color-text-secondary);
  line-height: 1.55;
  font-size: 12px;
}
.summary,
.experience {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}
.summary {
  padding: 12px 14px;
  margin-top: 10px;
  border-radius: 10px;
  background: var(--hs-tone, var(--color-bg-2));
  border: 1px solid var(--hs-line, var(--color-border));
}
strong {
  display: block;
  font-size: clamp(16px, 3vw, 22px);
  margin: 2px 0;
  line-height: 1.2;
}
.items {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 205px), 1fr));
  gap: 6px;
}
.items button {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  min-height: 38px;
  border: 1px solid var(--hs-line, var(--color-border));
  border-radius: 8px;
  text-align: start;
  padding: 5px 9px;
  color: inherit;
  background: var(--color-bg-2);
  font: inherit;
  cursor: pointer;
}
.items button:hover {
  border-color: var(--gs-accent, var(--color-brand));
}
.items button span {
  flex: 1;
}
b,
dd,
h4 span,
strong {
  color: var(--gs-accent, var(--color-brand));
}
.cost b {
  color: var(--color-text-secondary);
}
dl div {
  padding: 4px 0;
}
.note {
  margin-top: 16px;
}
@media (max-width: 480px) {
  .experience {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
  .summary {
    gap: 10px;
    padding: 10px;
  }
}
</style>
