<template>
  <div v-if="rows.length || available" class="finds">
    <button v-if="available" type="button" class="hs-mini is-main" :disabled="busy" @click="$emit('claim')">
      {{ $t('games.homestead.growth.allClaim', { n: available }) }}
    </button>
    <details v-if="rows.length">
      <summary>{{ $t('games.homestead.remake.discoveries') }} · {{ $t('games.homestead.growth.sites', { n: rows.length }) }}</summary>
      <small>{{ $t('games.homestead.growth.areas') }}</small>
      <ul>
        <li v-for="row in rows" :key="row.key">
          <button type="button" class="find-name" :data-hs-item="row.item" @click="$emit('inspect', row.item)">
            <MaterialIcon :code="row.item" /> {{ itemName(row.item) }}
          </button>
          <div>
            <span v-if="row.available">{{ $t('games.homestead.growth.ready', { n: row.available }) }}</span>
            <span v-else>{{ +row.percent.toFixed(4) }}%</span>
            <progress :value="row.percent" max="100" :aria-label="itemName(row.item)" />
          </div>
          <button type="button" v-if="row.action" class="hs-mini" @click="$emit('work', row.action)">
            {{ pickName(row.action, locale) }} ↗
          </button>
        </li>
      </ul>
    </details>
  </div>
</template>
<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'
import { pickName } from '@/utils/games/homestead'
import { discoveryOverview } from '@/utils/games/homesteadGrowth'
const props = defineProps({ skill: String, progress: Array, actions: Array, itemName: Function, busy: Boolean })
defineEmits(['work', 'inspect', 'claim'])
const { locale } = useI18n()
const rows = computed(() => discoveryOverview(props.actions, props.progress, props.skill))
const available = computed(() => props.progress.reduce((s, r) => s + (r.available || 0), 0))
</script>
<style scoped>
.finds {
  font-size: 13px;
  margin: 6px 0 10px;
}
.finds > button {
  margin: 0 6px 4px 0;
}
summary {
  cursor: pointer;
  color: var(--gs-accent);
  padding-block: 3px;
}
small {
  font-size: 12px;
  color: var(--color-text-secondary);
}
ul {
  list-style: none;
  padding: 0;
  margin: 6px 0;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 300px), 1fr));
  gap: 4px 14px;
}
li {
  display: grid;
  gap: 6px;
  grid-template-columns: minmax(0, 1.3fr) minmax(68px, 1fr) minmax(0, 1fr);
  align-items: center;
  padding: 5px 0;
  border-bottom: 1px solid var(--hs-line);
}
li > div {
  display: grid;
  gap: 3px;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
progress {
  max-width: 100%;
  height: 6px;
  accent-color: var(--gs-accent);
}
.find-name {
  --hs-material-size: 22px;
  display: flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  background: none;
  color: var(--color-text);
  text-align: start;
  font: inherit;
  border: 0;
  padding: 0;
}
.find-name:hover {
  color: var(--gs-accent);
}
li button {
  white-space: normal;
  overflow-wrap: anywhere;
}
</style>
