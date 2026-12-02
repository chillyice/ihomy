<template>
  <label class="hs-loadout-select">
    <span>{{ $t('games.homestead.gear.loadouts') }}</span>
    <select v-model="index">
      <option :value="null">{{ $t('games.homestead.gear.loadoutEmpty') }}</option>
      <option v-for="row in loadouts" :key="row.index" :value="row.index">
        {{ $t('games.homestead.gear.loadoutN', { n: row.index }) }}{{ row.name ? ' · ' + row.name : ''
        }}{{ row.skills?.total ? ' · ' + $t('games.homestead.gear.loadoutSkills', { n: row.skills.total }) : '' }}
      </option>
    </select>
  </label>
</template>
<script setup>
defineProps({ loadouts: { type: Array, default: () => [] } })
const index = defineModel({ type: Number, default: null })
</script>
<style scoped>
.hs-loadout-select {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}
.hs-loadout-select select {
  max-width: 100%;
  color: var(--color-text);
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  padding: 0.3rem;
  border-radius: 6px;
}
</style>
