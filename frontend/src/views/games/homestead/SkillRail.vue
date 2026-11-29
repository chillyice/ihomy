<template>
  <nav class="hs-navigation" :aria-label="$t('games.homestead.workshop.navigation')">
    <select
      class="hs-nav-select"
      :value="selected"
      :aria-label="$t('games.homestead.workshop.navigation')"
      @change="$emit('select', $event.target.value)"
    >
      <optgroup v-for="group in groups" :key="group.key" :label="group.name">
        <option v-for="entry in group.entries" :key="entry.code" :value="entry.code">
          {{ entry.name }} {{ entry.level ? $t('games.homestead.level', { n: entry.level }) : '' }}
        </option>
      </optgroup>
    </select>
    <div class="hs-directory">
      <section v-for="group in groups" :key="group.key">
        <h3>{{ group.name }}</h3>
        <button
          v-for="entry in group.entries"
          :key="entry.code"
          type="button"
          :aria-current="selected === entry.code ? 'page' : undefined"
          @click="$emit('select', entry.code)"
        >
          <span>{{ entry.name }}</span
          ><em v-if="entry.code === workingSkill" :title="$t('games.homestead.current')">●</em>
          <small v-if="entry.level">{{ entry.level }}</small>
        </button>
      </section>
    </div>
  </nav>
</template>
<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({ skillRows: Array, selected: String, workingSkill: String })
defineEmits(['select'])
const { t } = useI18n()
const groups = computed(() => {
  const stage = (s) =>
    ['COOKING', 'BREWING'].includes(s.code) ? 'finish' : s.kind === 'GATHER' ? 'gather' : s.kind === 'COMBAT' ? 'combat' : 'process'
  const pages = (map) => Object.entries(map).map(([code, key]) => ({ code, name: t('games.homestead.' + key) }))
  const groups = ['gather', 'process', 'finish', 'combat'].map((key) => ({
    key,
    name: t('games.homestead.workshop.' + key),
    entries: props.skillRows.filter((s) => stage(s) === key),
  }))
  groups[1].entries.push(...pages({ ENHANCE: 'gear.enhance' }))
  return [
    {
      key: 'yard',
      name: t('games.homestead.workshop.yard'),
      entries: pages({ BAG: 'tabBag', GEAR: 'tabGear', YARD: 'tabYard', QUEST: 'tabQuest', EXPLORE: 'tabExplore' }),
    },
    ...groups,
  ]
})
</script>
<style scoped>
.hs-navigation {
  min-height: 0;
  overflow: auto;
  background: color-mix(in srgb, var(--gs-accent) 8%, var(--color-card));
  border-inline-end: 1px solid var(--color-border);
  border-radius: 10px;
  padding: 8px 10px;
}
.hs-directory h3 {
  margin: 14px 8px 5px;
  color: var(--color-text-secondary);
  font-size: 11px;
  letter-spacing: 0.08em;
}
.hs-directory section:first-child h3 {
  margin-top: 4px;
}
.hs-directory button {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-height: 32px;
  border: 0;
  border-radius: 5px;
  padding: 5px 10px;
  background: none;
  color: inherit;
  text-align: start;
  font: inherit;
  font-size: 13px;
  cursor: pointer;
}
.hs-directory button:hover {
  background: rgb(var(--color-brand-rgb) / 7%);
}
.hs-directory button[aria-current] {
  color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 14%);
  font-weight: 700;
  box-shadow: inset 3px 0 var(--gs-accent);
}
.hs-directory small {
  margin-inline-start: auto;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-directory em {
  color: var(--gs-accent);
  font-size: 8px;
}
.hs-nav-select {
  display: none;
}
@container (max-width: 680px) {
  .hs-navigation {
    padding: 0;
    border: none;
    background: none;
    overflow: visible;
  }
  .hs-directory {
    display: none;
  }
  .hs-nav-select {
    display: block;
    width: 100%;
    height: 38px;
    border-radius: 7px;
    border: 1px solid var(--color-border);
    padding-inline: 10px;
    color: var(--color-text);
    background: var(--color-card);
    font: inherit;
  }
}
</style>
