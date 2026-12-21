<template>
  <section v-if="steps?.length" class="material-steps" :class="{ compact }">
    <h3 v-if="!compact">{{ $t('games.homestead.materialsPlan.prep', { n: steps.length }) }}</h3>
    <ApprenticePickup v-if="!hidePickup" :steps="steps" :busy="busy" />
    <ol>
      <li v-for="(step, i) in steps" :key="step.item">
        <span class="step-index">{{ i + 1 }}</span>
        <button type="button" class="item" :data-hs-item="step.item" @click="$emit('inspect', step.item)">
          <MaterialIcon :code="step.item" /> {{ step.name }}
        </button>
        <span v-if="step.tailMissing && step.tailMissing !== step.missing" class="short">{{
          $t('games.homestead.queue.shortAtTail', { n: step.tailMissing })
        }}</span>
        <span v-else class="short">{{ $t('games.homestead.materialsPlan.missing', { n: step.missing }) }}</span>
        <span v-if="step.covered && !step.pending" class="in-queue">{{ $t('games.homestead.queue.planned') }}</span>
        <span v-if="step.endless || step.pending" class="in-queue">
          {{ step.endless ? $t('games.homestead.prepStatus.endless') : $t('games.homestead.prepStatus.queued', { n: step.pending }) }}
        </span>
        <button
          v-if="!step.covered && (!step.action || step.remaining > 0)"
          type="button"
          class="hs-mini"
          :disabled="busy"
          :title="step.workName || step.name"
          :data-hs-item="step.item"
          @click="step.action ? $emit('trace', step) : $emit('inspect', step.item)"
        >
          {{
            step.gate ||
            (step.action
              ? $t(step.pending ? 'games.homestead.prepStatus.more' : 'games.homestead.materialsPlan.goStep', {
                  skill: step.skillName,
                  n: Math.min(9999, step.remaining),
                })
              : $t('games.homestead.materialsPlan.goGuide'))
          }}
          ↗
        </button>
        <small v-if="step.remaining > 9999">{{ $t('games.homestead.materialsPlan.stepLimit', { n: step.remaining }) }}</small>
      </li>
    </ol>
    <small>{{ $t('games.homestead.materialsPlan.help') }}</small>
  </section>
</template>

<script setup>
import ApprenticePickup from './ApprenticePickup.vue'
import MaterialIcon from './MaterialIcon.vue'
defineProps({ steps: Array, busy: Boolean, hidePickup: Boolean, compact: Boolean })
defineEmits(['inspect', 'trace'])
</script>

<style scoped>
.material-steps {
  margin: 10px 0 6px;
  padding: 10px 0 0;
  border-top: 1px solid var(--hs-line);
  font-size: 13px;
}
.material-steps.compact {
  margin-top: 0;
  border-top: 0;
  padding: 2px 0;
}
.material-steps h3 {
  margin: 0 0 6px;
  font-size: 13px;
}
.material-steps ol {
  margin: 0;
  padding: 0;
  display: grid;
  gap: 6px;
  list-style: none;
}
.material-steps li,
.item {
  display: flex;
  align-items: center;
  gap: 6px;
}
.material-steps li {
  flex-wrap: wrap;
}
.item {
  --hs-material-size: 20px;
  font: inherit;
  font-weight: 600;
  min-width: 0;
  min-height: 32px;
  max-width: 100%;
  border: 0;
  padding: 0;
  color: var(--color-text);
  background: none;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.item:hover {
  color: var(--gs-accent);
}
.step-index,
.material-steps small {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.material-steps small {
  display: block;
  margin-top: 5px;
  line-height: 1.55;
}
.material-steps .hs-mini {
  margin-left: auto;
  max-width: 100%;
  min-height: 30px;
  white-space: normal;
}
.in-queue {
  color: var(--gs-accent);
  margin-left: auto;
  font-size: 12px;
}
.short {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--el-color-danger);
}
</style>
