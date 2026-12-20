<template>
  <button v-if="profile" class="hs-mini edit-look" type="button" :disabled="profile.busy.value || !profile.account.value" @click="edit">
    {{ $t('games.homestead.appearance.edit') }}
  </button>
  <ActionDialog v-model="open" :title="$t('games.homestead.appearance.edit')">
    <template v-if="open">
      <div class="face-preview">
        <HomesteadCharacter
          :key="previewMode + movement"
          :appearance="draft"
          :tiles="previewTiles"
          :clip="previewClip"
          :attack="previewMode === 'combat' ? movement : undefined"
          :work-skill="previewMode === 'work' ? movement : undefined"
          :duration="previewMode === 'work' ? 1700 : 1250"
          repeat
        />
        <HomesteadCharacter portrait :appearance="draft" :tiles="[]" />
      </div>
      <div class="features">
        <label v-for="(options, field) in features" :key="field">
          {{ $t('games.homestead.appearance.' + field) }}
          <select :value="draft[field]" @change="changeFeature(field, $event.target.value)" :disabled="profile.busy.value">
            <option v-for="choice in options" :key="choice" :value="choice">{{ $t('games.homestead.appearance.' + choice) }}</option>
          </select>
        </label>
        <label v-for="field in ['eyeSpacing', 'mouthWidth']" :key="field">
          {{ $t('games.homestead.appearance.' + field) }}
          <input type="range" min="-3" max="3" step="1" v-model.number="draft[field]" :disabled="profile.busy.value" />
        </label>
      </div>
      <div class="features motion-picker">
        <label
          >{{ $t('games.homestead.appearance.motion') }}
          <select v-model="previewMode">
            <option v-for="mode in ['idle', 'combat', 'work']" :key="mode" :value="mode">
              {{ $t('games.homestead.appearance.' + mode) }}
            </option>
          </select>
        </label>
        <label v-if="previewMode !== 'idle'"
          >{{ $t(previewMode === 'work' ? 'games.homestead.appearance.job' : 'games.homestead.appearance.weapon') }}
          <select v-model="movement">
            <option v-for="(_, code) in previewMode === 'work' ? workActions : combatActions" :key="code" :value="code">
              {{ previewMode === 'work' ? profile.skillName(code) : $t('games.homestead.attackTypes.' + code) }}
            </option>
          </select>
        </label>
      </div>
      <p v-if="failed" role="alert">{{ $t('games.homestead.appearance.failed') }}</p>
    </template>
    <template #footer>
      <button type="button" class="hs-mini" @click="open = false">{{ $t('common.cancel') }}</button>
      <button type="button" class="hs-mini" :disabled="profile?.busy.value" @click="save">{{ $t('common.save') }}</button>
    </template>
  </ActionDialog>
</template>

<script setup>
import { computed, inject, ref, watch } from 'vue'
import ActionDialog from './ActionDialog.vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
import { combatActions, workActions } from './characterActions'
import { characterKey, features } from './characterProfile'

const profile = inject(characterKey, null)
const open = ref(false)
const draft = ref({})
const failed = ref(false)
const previewMode = ref('idle')
const movement = ref('THRUST')
watch(
  previewMode,
  (mode) => {
    movement.value = mode === 'work' ? 'WOOD' : 'THRUST'
  },
  { flush: 'sync' },
)
const previewClip = computed(() =>
  previewMode.value === 'idle' ? undefined : (previewMode.value === 'work' ? workActions : combatActions)[movement.value],
)
const sampleWeapons = { SLASH: 'IRON_SWORD', BLUNT: 'AR_HAMMER_50' }
const previewTiles = computed(() =>
  previewMode.value === 'combat' && movement.value !== 'UNARMED'
    ? [{ code: 'WEAPON', item: true, artCode: sampleWeapons[movement.value] || 'APPRENTICE_' + movement.value }]
    : [],
)
const presets = { male: { hair: 'bun', shape: 'classic' }, female: { hair: 'braid', shape: 'oval' } }
function changeFeature(field, value) {
  if (field === 'gender') {
    for (const key of Object.keys(presets[value])) {
      if (draft.value[key] === presets[draft.value.gender][key]) draft.value[key] = presets[value][key]
    }
  }
  draft.value[field] = value
}
watch(
  () => profile?.account.value,
  () => {
    open.value = false
  },
)
function edit() {
  draft.value = { ...profile.appearance.value }
  previewMode.value = 'idle'
  failed.value = false
  open.value = true
}
async function save() {
  try {
    if (await profile.save(draft.value)) open.value = false
  } catch {
    failed.value = true
  }
}
</script>

<style scoped>
.motion-picker {
  margin-top: 12px;
}
.edit-look {
  justify-self: end;
  max-width: 100%;
}
.face-preview {
  display: flex;
  align-items: center;
  justify-content: center;
  padding-bottom: 8px;
}
.face-preview > svg {
  width: 40%;
  height: 142px;
}
.features {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 12px;
}
.features label {
  display: grid;
  gap: 3px;
}
.features select {
  width: 100%;
  color: var(--color-text);
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  border-radius: 5px;
  padding: 5px;
}
</style>
