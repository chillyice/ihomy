<template>
  <div class="practices">
    <button v-for="s in skills" :key="s.code" :class="{ active: s.code === working }" @click="$emit('select', s.code)">
      <img v-if="skillArt[s.code]" :src="skillArt[s.code]" alt="" /><span
        >{{ s.name }} <small v-if="s.code === working">{{ t('atWork') }}</small></span
      ><b>Lv. {{ s.level }}</b> <progress :aria-label="s.name" max="100" :value="s.maxed ? 100 : s.percent"></progress
      ><small>{{ s.maxed ? t('mastered') : s.xp + ' / ' + s.need }} ›</small>
    </button>
  </div>
</template>
<script setup>
import { useI18n } from 'vue-i18n'
import { atlasMessages } from './atlasMessages'
import { skillArt } from './skillArt'
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
defineProps({ skills: Array, working: String })
defineEmits(['select'])
</script>
<style scoped>
.practices {
  display: grid;
  gap: 12px;
  grid-template-columns: repeat(auto-fill, minmax(min(235px, 100%), 1fr));
}
.practices button {
  display: grid;
  grid-template-columns: 42px minmax(0, 1fr) auto;
  align-items: center;
  gap: 6px 12px;
  text-align: left;
  font-size: 16px;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  padding: 16px;
  border-radius: var(--hs-radius);
  color: var(--color-text);
  overflow-wrap: anywhere;
  cursor: pointer;
}
.practices button:is(.active, :hover) {
  border-color: #c09350;
  background: var(--hs-jade);
  color: var(--hs-on-jade);
  & progress {
    accent-color: #e4b96c;
  }
}
img {
  grid-row: span 2;
  width: 42px;
}
progress {
  grid-column: 2;
  min-width: 0;
  width: 100%;
  height: 8px;
  accent-color: #cb9746;
}
small,
b {
  font-size: 13px;
  text-align: right;
}
</style>
