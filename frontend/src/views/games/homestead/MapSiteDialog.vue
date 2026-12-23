<template>
  <ActionDialog :model-value="!!row" :title="row?.name || ''" @update:model-value="!$event && emit('close')">
    <section v-if="row" class="onsite">
      <template v-if="isTraining(row.code)">
        <div class="comparison" aria-live="polite">
          <SitePreview :row="row" :level="row.level" :title="stageName(row.level, true)" />
          <SitePreview v-if="previewLevel !== row.level" :row="row" :level="previewLevel" :title="stageName(previewLevel)" />
        </div>
        <div class="practice-scale" role="group" :aria-label="t('practicePreview')">
          <button
            v-for="level in row.maxLevel"
            :key="level"
            type="button"
            :aria-pressed="level === previewLevel"
            :aria-label="stageName(level)"
            :title="stageName(level)"
            @click="picked = level"
          >
            {{ level }}
          </button>
        </div>
      </template>
      <div v-else class="comparison">
        <SitePreview :row="row" :level="row.level" :title="row.name + ' · ' + row.level" />
        <SitePreview v-if="!row.maxed" :row="row" :level="row.level + 1" :title="'→ ' + (row.level + 1)" />
      </div>
      <button v-if="siteDestination(row)" type="button" class="hs-mini is-main" @click="emit('enter', siteDestination(row))">
        {{ t('enterSite') }} · {{ row.name }} ↗
      </button>
      <YardBuild :key="row.code" :row="row" v-bind="$attrs" @inspect="emit('inspect', $event)" />
      <button v-if="partner" type="button" class="hs-mini" @click="emit('switch', partner.code)">
        {{ partner.name }} · {{ partner.level }} / {{ partner.maxLevel }} ↗
      </button>
    </section>
  </ActionDialog>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { isTraining } from './trainingPeak'
import { useI18n } from 'vue-i18n'
import { atlasMessages } from './atlasMessages'
import ActionDialog from './ActionDialog.vue'
import SitePreview from './SitePreview.vue'
import YardBuild from './YardBuild.vue'
import { siteDestination } from './siteGrowth'
defineOptions({ inheritAttrs: false })
const props = defineProps({ row: Object, rows: Array })
const emit = defineEmits(['switch', 'close', 'enter', 'inspect'])
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
const picked = ref()
watch([() => props.row?.code, () => props.row?.level], () => {
  picked.value = undefined
})
const previewLevel = computed(() => picked.value ?? Math.min(props.row.maxLevel, props.row.level + 1))
function stageName(level, current = false) {
  if (!level) return t('practiceEmpty')
  return (
    t(current ? 'practiceNow' : 'practicePreview') + ' ' + level + ' · ' + t('practiceStage.' + props.row.code + '[' + (level - 1) + ']')
  )
}
const partner = computed(() => props.row?.skill && props.rows.find((r) => r.group !== props.row.group && r.skill === props.row.skill))
</script>
<style scoped>
.onsite {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
}
.comparison {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 5px;
}
.practice-scale {
  display: grid;
  grid-template-columns: repeat(10, minmax(0, 1fr));
  gap: 2px;
}
.practice-scale button {
  cursor: pointer;
  padding: 0;
  min-height: 32px;
  border: 0;
  background: transparent;
  color: inherit;
  font: 600 16px/1 serif;
}
.practice-scale button:is(:hover, :focus-visible) {
  box-shadow: inset 0 -2px #ac4528;
}
.practice-scale button[aria-pressed='true'] {
  color: #fff6d8;
  background: radial-gradient(ellipse closest-side, #922f1e 74%, transparent);
}
.comparison > :only-child {
  grid-column: span 2;
}
.onsite :deep(.hs-tool) {
  width: 100%;
  min-width: 0;
}
</style>
