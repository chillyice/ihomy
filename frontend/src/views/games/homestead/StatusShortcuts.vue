<template>
  <div v-if="projects.length || buffs.length" class="shortcuts-row">
    <button
      v-if="projects.length"
      class="shortcut"
      :title="t('construction')"
      :aria-label="t('construction') + ' ' + projects.length"
      @click="panel = 'construction'"
    >
      <GearIcon code="AR_HAMMER_1" />
      <b>{{ projects.length }}</b>
    </button>
    <button
      v-if="buffs.length"
      class="shortcut boost"
      :title="first.name + ' · ' + first.effect"
      :aria-label="t('buff') + ' ' + buffs.length + ' ' + first.name + ' ' + first.leftText"
      @click="panel = 'buff'"
    >
      <MaterialIcon :code="first.item" />
      <span>{{ first.leftText }}</span>
      <b v-if="buffs.length > 1">{{ buffs.length }}</b>
    </button>
  </div>
  <ActionDialog v-model="visible" :title="t(panel || 'construction')">
    <div v-if="panel === 'construction'" class="rows">
      <button class="project" v-for="row in projects" :key="row.code" @click="visit(row.code)">
        <strong>{{ row.name }} · {{ row.phaseText }} ›</strong>
        <WorkProgress v-if="row.timer" :timer="row.timer" :label="row.name" />
        <small v-if="row.scheduleText">{{ row.scheduleText }}</small>
        <small>{{ row.finishText }}</small>
      </button>
    </div>
    <div class="rows" v-else-if="panel === 'buff'">
      <div class="effect" v-for="b in buffs" :key="b.item + ':' + b.target">
        <MaterialIcon :code="b.item" />
        <div>
          <strong>{{ b.name }}</strong>
          <div>{{ b.effect }}</div>
          <small>{{ b.timeLeft }}</small>
        </div>
      </div>
    </div>
  </ActionDialog>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { atlasMessages } from './atlasMessages'
import ActionDialog from './ActionDialog.vue'
import GearIcon from './GearIcon.vue'
import MaterialIcon from './MaterialIcon.vue'
import WorkProgress from './WorkProgress.vue'
const props = defineProps({ projects: Array, buffs: Array })
const emit = defineEmits(['site'])
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
const panel = ref('')
const first = computed(() => props.buffs.reduce((soon, b) => (!soon || b.remainingMs < soon.remainingMs ? b : soon), null))
const visible = computed({
  get: () => !!panel.value,
  set: (shown) => {
    if (!shown) panel.value = ''
  },
})
watch(
  () => (panel.value === 'buff' ? props.buffs.length : props.projects.length),
  (n) => {
    if (!n) panel.value = ''
  },
)
function visit(code) {
  panel.value = ''
  emit('site', code)
}
</script>
<style scoped>
.shortcuts-row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 0 5px 5px;
  flex-wrap: wrap;
}
.shortcuts-row button.shortcut {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 4px;
  min-width: 40px;
  min-height: 40px;
  border-radius: 50%;
  border: 1px solid #e3c388;
  background: #17382fee;
  color: #fff4d2;
  box-shadow:
    inset 0 0 0 2px #916d394d,
    0 2px 4px #10271a66;
  font-size: 23px;
  cursor: pointer;
  pointer-events: auto;
}
.shortcuts-row button.boost {
  border-radius: 24px;
  padding: 4px 11px 4px 6px;
  font-size: 14px;
  --hs-material-size: 26px;
}
.shortcut b {
  position: absolute;
  top: -4px;
  right: -4px;
  background: #973c28;
  color: #fff7d9;
  border: 1px solid #f6d692;
  border-radius: 12px;
  min-width: 16px;
  font: 700 12px/16px var(--hs-font);
  text-align: center;
}
.shortcut:focus-visible {
  outline: 2px solid #ffe4a0;
  outline-offset: 2px;
}
.rows,
.project {
  display: grid;
  gap: 8px;
}
.project,
.effect {
  background: var(--color-card-2);
  border: 1px solid var(--color-border);
  border-radius: 10px;
  padding: 12px;
  color: var(--color-text);
  text-align: left;
  font-size: 16px;
}
.project {
  cursor: pointer;
}
.project:hover {
  border-color: var(--color-brand);
}
.project .work-progress {
  height: 6px;
  background: var(--color-border);
}
.project :deep(.hs-progress-fill) {
  display: block;
  height: 100%;
  background: var(--color-brand);
}
.effect {
  display: flex;
  align-items: center;
  gap: 12px;
  line-height: 1.55;
  --hs-material-size: 36px;
}
.rows small {
  color: var(--color-text-secondary);
}
</style>
