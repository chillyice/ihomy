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
    <div v-if="buffs.length" class="boosts">
      <button
        v-for="buff in buffs"
        :key="buff.item"
        type="button"
        class="shortcut boost"
        :title="buff.name + ' · ' + buff.effect + ' · ' + buff.leftText"
        :aria-label="buff.name + ' · ' + buff.leftText"
        @click="panel = buff.item"
      >
        <MaterialIcon :code="buff.item" />
      </button>
    </div>
  </div>
  <ActionDialog v-model="visible" :title="t(selected ? 'buff' : 'construction')">
    <div v-if="panel === 'construction'" class="rows">
      <button class="project" v-for="row in projects" :key="row.code" @click="visit(row.code)">
        <strong>{{ row.name }} · {{ row.phaseText }} ›</strong>
        <WorkProgress v-if="row.timer" :timer="row.timer" :label="row.name" />
        <small v-if="row.scheduleText">{{ row.scheduleText }}</small>
        <small>{{ row.finishText }}</small>
      </button>
    </div>
    <div v-else-if="selected" class="rows">
      <div class="effect">
        <MaterialIcon :code="selected.item" />
        <div>
          <strong>{{ selected.name }}</strong>
          <div>{{ selected.effect }}</div>
          <small>{{ selected.timeLeft }}</small>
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
const selected = computed(() => props.buffs.find((buff) => buff.item === panel.value))
const visible = computed({
  get: () => !!panel.value,
  set: (shown) => {
    if (!shown) panel.value = ''
  },
})
watch(
  () => (panel.value === 'construction' ? props.projects.length > 0 : !!selected.value),
  (available) => {
    if (!available) panel.value = ''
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
  gap: 2px;
  padding: 2px 0 5px 5px;
  width: max-content;
  max-width: calc(100cqw - 40px);
}
.boosts {
  display: flex;
  min-width: 0;
  gap: 2px;
  padding: 4px;
  overflow-x: auto;
  pointer-events: auto;
  scrollbar-width: thin;
}
.shortcuts-row button.shortcut {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  min-width: 40px;
  min-height: 40px;
  border: none;
  isolation: isolate;
  background: none;
  color: #fff4d2;
  box-shadow: none;
  font-size: 17px;
  cursor: pointer;
  pointer-events: auto;
}
.shortcut::before {
  content: '';
  position: absolute;
  z-index: -1;
  inset: 0;
  background: var(--hs-ink-spot);
}
.boost:nth-child(odd)::before {
  transform: scaleX(-1);
}
.shortcuts-row button.boost {
  flex: none;
  --hs-material-size: 20px;
}
.shortcut b {
  position: absolute;
  top: 0;
  right: 0;
  padding-inline: 2px;
  box-sizing: border-box;
  background: #f3cd80;
  color: #352614;
  box-shadow: 0 1px 3px #20180666;
  border-radius: 12px;
  min-width: 14px;
  font: 700 11px/14px var(--hs-font);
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
