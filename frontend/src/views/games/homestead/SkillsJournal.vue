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
    <LifeSkills v-if="tab === 'life'" :skills="skills" :working="working" @select="$emit('select', $event)" />
    <slot v-else />
  </div>
</template>
<script setup>
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { atlasMessages } from './atlasMessages'
import LifeSkills from './LifeSkills.vue'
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
</style>
