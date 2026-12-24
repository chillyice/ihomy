<template>
  <ActionDialog v-model="open" :title="t('profile')">
    <template v-if="open">
      <div class="summary">
        <HomesteadCharacter class="figure" portrait :tiles="[]" />
        <div>
          <div>
            {{ t('nickname') }} <strong>{{ player }}</strong>
          </div>
          <div>
            {{ $t('games.homestead.appearance.gender') }}
            <button
              v-for="gender in features.gender"
              :key="gender"
              type="button"
              class="hs-mini"
              :aria-pressed="profile.appearance.value.gender === gender"
              :disabled="profile.busy.value"
              @click="selectGender(gender)"
            >
              {{ $t('games.homestead.appearance.' + gender) }}
            </button>
            <p v-if="failed" role="alert">{{ $t('games.homestead.appearance.failed') }}</p>
          </div>
          <div>{{ t('workLabel') }} {{ work }}</div>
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
import { inject, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { characterKey, features, changeFeature } from './characterProfile'
import { atlasMessages } from './atlasMessages'
import ActionDialog from './ActionDialog.vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
const open = defineModel({ type: Boolean, default: false })
defineProps({ player: String, work: String, skills: Array })
const profile = inject(characterKey)
const failed = ref(false)
async function selectGender(gender) {
  failed.value = false
  if (profile.appearance.value.gender === gender) return
  const draft = { ...profile.appearance.value }
  changeFeature(draft, 'gender', gender)
  try {
    failed.value = !(await profile.save(draft))
  } catch {
    failed.value = true
  }
}
</script>
<style scoped>
.summary button[aria-pressed='true'] {
  background: var(--gs-accent);
  color: white;
}
.summary button + button {
  margin-left: 4px;
}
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
