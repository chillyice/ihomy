<template>
  <ActionDialog v-model="open" :title="$t('games.homestead.sound.title')">
    <div class="hs-mixer">
      <div class="master-row">
        <b>{{ $t('games.homestead.sound.master') }}</b>
        <button type="button" class="hs-mini" :aria-pressed="gameMuted" @click="toggleMaster">
          <el-icon aria-hidden="true"><Mute v-if="gameMuted" /><Bell v-else /></el-icon>
          {{ gameMuted ? $t('games.unmute') : $t('games.mute') }}
        </button>
      </div>
      <section v-for="key in ['music', 'effects']" :key="key" class="mixer-lane">
        <div class="lane-label">
          <span>
            <el-icon aria-hidden="true"><Headset v-if="key === 'music'" /><Bell v-else /></el-icon>
            {{ $t('games.homestead.sound.' + key) }}
          </span>
          <button
            type="button"
            role="switch"
            class="sound-toggle"
            :aria-label="$t('games.homestead.sound.' + key)"
            :aria-checked="settings[key]"
            @click="toggle(key)"
          >
            <span>{{ $t(settings[key] ? 'games.homestead.sound.on' : 'games.homestead.sound.off') }}</span>
            <i aria-hidden="true"></i>
          </button>
        </div>
        <label class="volume-row">
          <input
            type="range"
            min="0"
            max="100"
            step="1"
            :aria-label="$t('games.homestead.sound.' + key + 'Volume')"
            v-model.number="settings[key + 'Volume']"
            :disabled="!settings[key]"
            @change="preview(key)"
          />
          <span>{{ settings[key + 'Volume'] }}%</span>
        </label>
        <select v-if="key === 'music'" v-model="settings.song" :aria-label="$t('games.homestead.sound.choose')" @change="unlock">
          <option value="auto">{{ $t('games.homestead.sound.auto') }} · {{ $t('games.homestead.sound.songs.' + scene) }}</option>
          <option v-for="id in songIds" :key="id" :value="id">{{ $t('games.homestead.sound.songs.' + id) }}</option>
        </select>
        <div v-else class="sample-row">
          <small>{{ $t('games.homestead.sound.feedback') }}</small>
          <button
            type="button"
            class="hs-mini"
            :disabled="!settings.effects || !settings.effectsVolume || gameMuted || state === 'unavailable'"
            @click="preview(key)"
          >
            {{ $t('games.homestead.sound.try') }}
          </button>
        </div>
      </section>
      <p role="status">
        <template v-if="state === 'unavailable'">{{ $t('games.homestead.sound.unavailable') }}</template>
        <template v-else-if="gameMuted">{{ $t('games.homestead.sound.muted') }}</template>
        <template v-else-if="otherMusic && settings.music">{{ $t('games.homestead.sound.other') }}</template>
        <template v-else>{{ $t('games.homestead.sound.saved') }}</template>
      </p>
    </div>
  </ActionDialog>
</template>

<script setup>
import { Headset, Bell, Mute } from '@element-plus/icons-vue'
import { gameMuted, toggleGameMuted } from '@/utils/games/gameSound'
import ActionDialog from './ActionDialog.vue'
import { songIds } from './homesteadAudio'
import { useHomesteadAudio } from './useHomesteadAudio'

const open = defineModel({ type: Boolean, default: false })
const { settings, scene, state, otherMusic, unlock, sample } = useHomesteadAudio()
function toggleMaster() {
  toggleGameMuted()
  unlock()
}
function preview(key) {
  unlock()
  if (key === 'effects') sample()
}
function toggle(key) {
  settings[key] = !settings[key]
  if (settings[key]) {
    if (!settings[key + 'Volume']) settings[key + 'Volume'] = 50
    preview(key)
  }
}
</script>
<style scoped>
.hs-mixer {
  display: grid;
  gap: 12px;
}
.master-row,
.lane-label,
.sample-row,
.volume-row,
.sound-toggle,
.lane-label > span,
.master-row button {
  display: flex;
  align-items: center;
  gap: 7px;
}
.master-row,
.sample-row,
.lane-label,
.volume-row {
  justify-content: space-between;
}
.mixer-lane {
  padding: 12px;
  min-width: 0;
  background: var(--hs-paper);
  border: 1px solid var(--hs-line);
  border-radius: 10px;
  box-shadow: var(--hs-inset);
}
.lane-label > span {
  color: var(--hs-wood-ink);
  font-weight: 700;
}
.volume-row {
  margin: 6px 0;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.volume-row input {
  flex: 1;
  min-width: 0;
  height: 30px;
  accent-color: var(--color-green);
  cursor: pointer;
}
.volume-row input:disabled {
  cursor: default;
}
.volume-row span {
  text-align: right;
  width: 44px;
}
.sound-toggle {
  min-height: 32px;
  cursor: pointer;
  background: none;
  color: var(--color-text-secondary);
  border: 0;
  padding: 0;
  font: inherit;
  font-size: 13px;
}
.sound-toggle i {
  display: flex;
  align-items: center;
  background: var(--color-text-secondary);
  height: 22px;
  width: 40px;
  border-radius: 15px;
}
.sound-toggle i::after {
  content: '';
  width: 16px;
  height: 16px;
  border-radius: 50%;
  margin-inline-start: 3px;
  background: var(--color-card);
}
.sound-toggle[aria-checked='true'] i {
  background: var(--color-green);
}
.sound-toggle[aria-checked='true'] i::after {
  transform: translateX(18px);
}
@media (prefers-reduced-motion: no-preference) {
  .sound-toggle i::after {
    transition: transform 0.16s ease;
  }
}
.mixer-lane select {
  border-radius: 6px;
  border: 1px solid var(--hs-line);
  width: 100%;
  height: 34px;
  color: var(--color-text);
  background: var(--color-card);
  padding: 0 6px;
  font: inherit;
  font-size: 13px;
}
.sample-row button {
  flex: none;
}
.sample-row small,
.hs-mixer p {
  margin: 0;
  font-size: 12px;
  line-height: 1.55;
  color: var(--color-text-secondary);
}
@media (max-height: 600px) {
  .hs-mixer {
    gap: 7px;
  }
  .mixer-lane {
    padding: 6px 10px;
  }
  .volume-row {
    margin: 2px 0;
  }
}
</style>
