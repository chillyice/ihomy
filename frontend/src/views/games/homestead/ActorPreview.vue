<template>
  <slot v-if="trying || outfit" />
  <button v-else class="motion-entry" type="button" :aria-label="t('motionBook')" @click="show">
    <PaintedActor skill="greeting" />
    <span>{{ t('motionBook') }} ↗</span>
  </button>
  <button v-if="!trying" type="button" class="hs-mini" @click="outfit = !outfit">{{ t(outfit ? 'artMode' : 'outfitMode') }}</button>
  <ActionDialog v-model="open" :title="t('motionBook')">
    <div v-if="open" class="motion-book">
      <div class="motion-stage" :style="{ backgroundImage: 'url(' + backdrop + ')' }">
        <PaintedActor :key="selected" :skill="selected" :paused="paused" :duration="combat ? 1250 : undefined" />
      </div>
      <div class="controls">
        <select v-model="selected" :aria-label="t('motionBook')">
          <option v-for="key in Object.keys(cycles)" :key="key" :value="key">
            {{ te(key) ? t(key) : profile?.skillName(key) || key }}
          </option>
        </select>
        <button type="button" class="hs-mini play" @click="paused = !paused">{{ t(paused ? 'runMotion' : 'stopMotion') }}</button>
        <small>{{ t('stillMotion') }}</small>
      </div>
    </div>
  </ActionDialog>
</template>
<script setup>
import { computed, inject, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { characterKey } from './characterProfile'
import { atlasMessages } from './atlasMessages'
import { cycles } from './actorMotion'
import ActionDialog from './ActionDialog.vue'
import PaintedActor from './PaintedActor.vue'
import yard from '../../../assets/games/homestead/atlas/home.webp'
import trail from '../../../assets/games/homestead/atlas/hunt.webp'
import field from '../../../assets/games/homestead/atlas/mulberry.webp'
defineProps({ trying: Boolean })
const { t, te } = useI18n({ useScope: 'local', messages: atlasMessages })
const profile = inject(characterKey, null)
const open = ref(false),
  outfit = ref(false),
  paused = ref(false),
  selected = ref('greeting')
const combat = computed(() => ['melee', 'duel', 'spell'].includes(selected.value))
const backdrop = computed(() =>
  combat.value ? trail : ['FORAGE', 'FARM', 'WOOD', 'FISHING', 'STONE', 'RANCH'].includes(selected.value) ? field : yard,
)
function show() {
  paused.value = false
  open.value = true
}
</script>
<style scoped>
.motion-entry {
  border: none;
  background: radial-gradient(ellipse, #f6d88769, transparent 71%);
  cursor: pointer;
  color: inherit;
  font: inherit;
  font-size: 12px;
  padding: 4px 0;
  display: grid;
  justify-items: center;
  gap: 4px;
  overflow: hidden;
}
.motion-entry .painted-actor {
  height: clamp(128px, 20vh, 188px);
  grid-area: 1/1;
  justify-self: center;
}
.motion-entry {
  grid-template-columns: minmax(0, 1fr);
}
.motion-stage {
  display: grid;
  place-items: end center;
  height: min(48dvh, 370px);
  border-radius: 14px;
  isolation: isolate;
  position: relative;
  overflow: hidden;
  background: 30% center/cover;
}
.motion-stage::before {
  content: '';
  position: absolute;
  inset: 0;
  backdrop-filter: blur(3px);
  background: linear-gradient(#1b30262b, #1d2c2566 70%, #10221fab);
}
.motion-stage .painted-actor {
  position: absolute;
  bottom: 6%;
  height: min(86%, 85vw);
  filter: drop-shadow(1px 5px 5px #26170ab3);
}
.controls {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
}
.controls select {
  flex: 1;
  min-width: 0;
  background: var(--color-card);
  color: inherit;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 8px;
}
.controls small {
  display: none;
}
@media (prefers-reduced-motion: reduce) {
  .controls .play {
    display: none;
  }
  .controls small {
    display: block;
  }
}
</style>
