<template>
  <slot v-if="textMode" />
  <div v-else class="practice">
    <header class="hs-page-head">
      <h2>{{ t('SKILLS') }}</h2>
      <strong>{{ skills.length }} · {{ t('life') }}</strong>
    </header>
    <nav class="hs-page-tabs">
      <button
        v-for="key in ['life', 'combat']"
        :key="key"
        class="hs-filter-chip"
        :class="{ 'is-on': tab === key }"
        :aria-pressed="tab === key"
        @click="tab = key"
      >
        {{ t(key) }}
      </button>
    </nav>
    <div v-if="tab === 'life'" class="practices">
      <button v-for="s in skills" :key="s.code" :class="{ active: s.code === working }" @click="$emit('select', s.code)">
        <img v-if="skillArt[s.code]" :src="skillArt[s.code]" alt="" /><span
          >{{ s.name }} <small v-if="s.code === working">{{ t('atWork') }}</small></span
        ><b>Lv. {{ s.level }}</b> <progress max="100" :value="s.maxed ? 100 : s.percent"></progress
        ><small>{{ s.maxed ? t('mastered') : s.xp + ' / ' + s.need }} ›</small>
      </button>
    </div>
    <slot v-else />
  </div>
</template>
<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { atlasMessages } from './atlasMessages'
import { skillArt } from './skillArt'
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
const props = defineProps({ textMode: Boolean, skills: Array, working: String, focus: String })
defineEmits(['select'])
const tab = ref(props.focus ? 'combat' : 'life')
watch(
  () => props.focus,
  (code) => {
    if (code) tab.value = 'combat'
  },
)
</script>
<style scoped>
.practice {
  display: grid;
  gap: 14px;
}
.practices {
  display: grid;
  gap: 12px;
  grid-template-columns: repeat(auto-fill, minmax(min(235px, 100%), 1fr));
}
.practices button {
  display: grid;
  grid-template-columns: 42px 1fr auto;
  align-items: center;
  gap: 6px 12px;
  text-align: left;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  padding: 16px;
  border-radius: 14px;
  color: var(--color-text);
  cursor: pointer;
}
.practices button:is(.active, :hover) {
  border-color: #c09350;
  background: #183c34;
  color: #ffefcb;
}
img {
  grid-row: span 2;
  width: 42px;
}
progress {
  grid-column: 2;
  width: 100%;
  height: 8px;
  accent-color: #cb9746;
}
small,
b {
  font-size: 12px;
  text-align: right;
}
</style>
