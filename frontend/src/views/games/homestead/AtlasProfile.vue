<template>
  <ActionDialog v-model="open" :title="t('profile')">
    <template v-if="open">
      <div class="summary">
        <HomesteadCharacter class="figure" />
        <div>
          <div>
            {{ t('nickname') }}　<strong>{{ player }}</strong>
          </div>
          <div>
            {{ $t('games.homestead.appearance.gender') }}　{{ $t('games.homestead.appearance.' + profile.appearance.value.gender) }}
          </div>
          <div>{{ t('workLabel') }}　{{ work }}</div>
        </div>
      </div>
      <h3>{{ t('jobSkills') }}</h3>
      <div class="skills">
        <div v-for="skill in skills" :key="skill.code">
          <span>{{ skill.name }}</span
          ><b>Lv.{{ skill.level }}</b>
        </div>
      </div>
      <h3>{{ t('GEAR') }}</h3>
      <div class="gear" v-for="slot in profile.tiles.value" :key="slot.code">
        <span>{{ slot.name }}</span>
        <strong
          >{{ slot.item || slot.tool?.name || '—' }}<template v-if="slot.enhance"> +{{ slot.enhance }}</template></strong
        >
      </div>
    </template>
  </ActionDialog>
</template>
<script setup>
import { inject } from 'vue'
import { useI18n } from 'vue-i18n'
import { characterKey } from './characterProfile'
import { atlasMessages } from './atlasMessages'
import ActionDialog from './ActionDialog.vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
const open = defineModel({ type: Boolean, default: false })
defineProps({ player: String, work: String, skills: Array })
const profile = inject(characterKey)
</script>
<style scoped>
.summary,
.gear,
.skills div {
  display: flex;
  align-items: center;
  gap: 10px;
  overflow-wrap: anywhere;
}
.summary {
  line-height: 1.9;
}
.summary .figure {
  width: 28%;
  height: 110px;
  flex: none;
}
h3 {
  margin: 14px 0 4px;
  font-size: 16px;
  color: var(--color-green);
}
.skills {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(125px, 1fr));
  column-gap: 20px;
}
.gear,
.skills div {
  justify-content: space-between;
  padding: 6px 0;
  border-bottom: 1px solid var(--hs-line);
}
.skills b {
  font-size: 12px;
}
</style>
