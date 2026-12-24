<template>
  <ActionDialog v-model="open" width="min(690px, calc(100vw - 24px))" :title="t('profile')">
    <template v-if="open">
      <div class="summary">
        <div class="portrait"><HomesteadCharacter class="figure" portrait :tiles="[]" /></div>
        <div>
          <div class="name">
            <small>{{ t('nickname') }}</small> <strong>{{ player }}</strong>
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
          <div class="work">
            <small>{{ t('workLabel') }}</small> {{ work }}
          </div>
        </div>
      </div>
      <div class="action-tabs">
        <button v-for="key in ['life', 'GEAR']" :key="key" type="button" :aria-pressed="tab === key" @click="tab = key">
          {{ t(key) }}
        </button>
      </div>
      <LifeSkills v-if="tab === 'life'" :skills="skills" :working="working" @select="visit" />
      <template v-else>
        <div class="outfit">
          <div class="slot" v-for="slot in profile.tiles.value" :key="slot.code" :class="{ empty: !slot.artCode }">
            <div class="art">
              <GearIcon
                v-if="slot.artCode"
                :code="slot.artCode"
                :tier="slot.tool?.tier || slot.tool?.rank"
                :fallback="slot.tool?.icon || slot.gear?.icon || slot.name?.slice(0, 1)"
              />
              <span v-else aria-hidden="true">—</span>
            </div>
            <div>
              <small>{{ slot.name }}</small>
              <div>
                {{ slot.item || slot.tool?.name || $t(slot.reserved ? 'games.homestead.hands.occupied' : 'games.homestead.slotEmpty') }}
                <b v-if="slot.enhance">+{{ slot.enhance }}</b>
              </div>
            </div>
          </div>
        </div>
        <button class="gear-link" @click="visit('GEAR')">{{ t('GEAR') }} ›</button>
      </template>
    </template>
  </ActionDialog>
</template>
<script setup>
import { inject, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { characterKey, features, changeFeature } from './characterProfile'
import { atlasMessages } from './atlasMessages'
import LifeSkills from './LifeSkills.vue'
import GearIcon from './GearIcon.vue'
import ActionDialog from './ActionDialog.vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
const { t } = useI18n({ useScope: 'local', messages: atlasMessages })
const open = defineModel({ type: Boolean, default: false })
const emit = defineEmits(['visit'])
const tab = ref('life')
watch(open, (visible) => {
  if (visible) {
    tab.value = 'life'
    failed.value = false
  }
})
function visit(target) {
  open.value = false
  emit('visit', target)
}
defineProps({ working: String, player: String, work: String, skills: Array })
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
.summary {
  display: flex;
  align-items: center;
  gap: clamp(12px, 4vw, 28px);
  padding: 12px 4%;
  overflow-wrap: anywhere;
  background: var(--hs-grain), var(--hs-paper);
  border-block: 1px solid var(--color-border);
  line-height: 1.75;
}
.portrait {
  width: clamp(82px, 21vw, 112px);
  aspect-ratio: 1;
  flex: none;
  border-radius: 50%;
  overflow: hidden;
  background: radial-gradient(circle, #f9edcc, #c9ad76);
  border: 2px solid var(--hs-brass);
  box-shadow:
    0 0 0 3px var(--color-card),
    0 0 0 4px var(--color-border);
}
.portrait .figure {
  width: 100%;
  height: 100%;
  display: block;
}
.name strong {
  font-size: 22px;
  letter-spacing: 0.04em;
}
small {
  color: var(--color-text-secondary);
  font-size: 13px;
  margin-right: 6px;
}
.work {
  font-weight: 600;
}
.action-tabs {
  margin: 14px 0;
  position: sticky;
  top: 0;
  z-index: 1;
}
.outfit {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(175px, 100%), 1fr));
  gap: 10px;
}
.slot {
  display: flex;
  align-items: center;
  gap: 10px;
  border: 1px solid var(--color-border);
  padding: 10px;
  border-radius: 12px;
  overflow-wrap: anywhere;
  background: var(--color-card);
}
.art {
  display: grid;
  place-items: center;
  flex: none;
  width: 44px;
  height: 44px;
  background: var(--color-bg-2);
  border: 1px solid var(--hs-brass);
  border-radius: 8px;
  font-size: 28px;
}
.empty .art {
  border: 1px dashed var(--color-border);
  font-size: 16px;
}
.empty {
  color: var(--color-text-tertiary);
}
.slot b {
  color: var(--hs-gold);
}
.gear-link {
  display: block;
  margin: 14px auto 0;
  padding: 8px 28px;
  border-radius: 8px;
  border: 1px solid var(--color-brand);
  color: var(--color-brand);
  background: var(--color-card);
  cursor: pointer;
  font-size: 16px;
}
</style>
