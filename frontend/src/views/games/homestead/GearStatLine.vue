<template>
  <template v-if="rows.length">
    <template v-for="(row, index) in rows" :key="row.id">
      <template v-if="index">{{ $t('games.homestead.listSep') }}</template>
      <span class="gear-stat"><StatIcon :code="row.id" :size="15" /> {{ $t(statKey(row.id)) }} {{ row.text }}</span>
    </template>
  </template>
  <template v-else>{{ fallback }}</template>
</template>

<script setup>
import { computed } from 'vue'
import { statKey, topStats } from '@/utils/games/homesteadStats'
import StatIcon from './StatIcon.vue'

const props = defineProps({ stats: Object, fallback: String })
const rows = computed(() => topStats(props.stats, Infinity))
</script>

<style scoped>
.gear-stat {
  display: inline-block;
  max-width: 100%;
  overflow-wrap: anywhere;
}
</style>
