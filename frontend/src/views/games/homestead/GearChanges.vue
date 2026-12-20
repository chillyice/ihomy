<template>
  <div class="gear-comparison">
    <p v-if="!groups.length && !rows.thresholds.length">{{ $t('games.homestead.compareGear.same') }}</p>
    <table v-for="group in groups" :key="group.key">
      <thead>
        <tr>
          <th scope="col">{{ $t('games.homestead.compareGear.' + group.key) }}</th>
          <th scope="col">{{ $t('games.homestead.compareGear.before') }}</th>
          <th scope="col">{{ $t('games.homestead.compareGear.after') }}</th>
          <th scope="col">{{ $t('games.homestead.compareGear.change') }}</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="row in group.entries" :key="row.id">
          <th scope="row"><StatIcon :code="row.statCode" :size="16" /> {{ row.name }}</th>
          <td>{{ row.before }}</td>
          <td>{{ row.after }}</td>
          <td :class="row.delta > 0 ? 'gain' : 'loss'">{{ row.text }}</td>
        </tr>
      </tbody>
    </table>
    <p v-for="step in rows.thresholds" :key="step.id">
      <b :class="step.gained ? 'gain' : 'loss'">{{
        $t('games.homestead.compareGear.' + (step.gained ? 'activated' : 'lost'), { name: step.name, n: step.pieces })
      }}</b>
      {{ step.text }}
    </p>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { compareGear } from '@/utils/games/homesteadComparison'
import StatIcon from './StatIcon.vue'

const props = defineProps({
  snapshot: { type: Object, required: true },
  skills: { type: Array, required: true },
  sets: { type: Array, required: true },
})
const { t } = useI18n()
const rows = computed(() => compareGear(props.snapshot, props.skills, props.sets, t))
const groups = computed(() => ['work', 'combat'].map((key) => ({ key, entries: rows.value[key] })).filter((g) => g.entries.length))
</script>
<style scoped>
.gear-comparison {
  display: grid;
  min-width: 0;
  gap: 6px;
  font-size: 13px;
  line-height: 1.45;
  container-type: inline-size;
}
table {
  border-collapse: collapse;
  width: 100%;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
th,
td {
  text-align: end;
  padding: 4px 6px;
  border-bottom: 1px solid var(--color-border);
  white-space: nowrap;
}
th:first-child {
  width: 100%;
  white-space: normal;
  text-align: start;
  overflow-wrap: anywhere;
}
thead {
  background: color-mix(in srgb, var(--gs-accent) 9%, transparent);
}
tbody th {
  font-weight: 400;
}
.gain,
.loss {
  font-weight: 650;
  color: var(--gs-accent);
}
.loss {
  color: var(--el-color-danger);
}
p {
  margin: 0;
}
@container (max-width:350px) {
  table {
    font-size: 12px;
  }
  th,
  td {
    padding: 4px 3px;
  }
}
</style>
