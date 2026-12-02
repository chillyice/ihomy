<template>
  <section v-if="gains && Object.keys(gains).length" class="prof-gains">
    <strong>{{ $t('games.homestead.professions.gains') }}</strong>
    <dl>
      <div v-for="(xp, code) in gains" :key="code">
        <dt><PlaceArt :code="code" :size="18" /> {{ $t('games.homestead.professions.' + code) }}</dt>
        <dd>+{{ xp }}</dd>
      </div>
    </dl>
  </section>
</template>
<script setup>
import PlaceArt from './PlaceArt.vue'

defineProps({ gains: Object })
</script>
<style scoped>
.prof-gains {
  margin-block: 0.6em;
}
.prof-gains dl {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 5.5em), 1fr));
  gap: 4px;
  margin: 0.4em 0 0;
}
.prof-gains dl > div {
  padding: 4px 8px;
  border-radius: 6px;
  background: var(--color-card);
  border: 1px solid var(--hs-line-soft);
}
.prof-gains dt {
  color: var(--color-text-secondary);
}
.prof-gains dd {
  margin: 0;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
</style>
