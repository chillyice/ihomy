<template>
  <div class="step-video" :class="{ rotated: turns }">
    <div class="frame">
      <video
        ref="player"
        :controls="!turns"
        playsinline
        preload="metadata"
        :src="src"
        :aria-label="t('kitchen.stepVideo')"
        :class="{ sideways: turns % 2 }"
        :style="{ '--angle': turns * 90 + 'deg' }"
        @error="emit('error')"
        @play="playing = true"
        @pause="playing = false"
        @ended="playing = false"
        @durationchange="duration = Number.isFinite($event.target.duration) ? $event.target.duration : 0"
        @timeupdate="position = $event.target.currentTime"
      />
      <button
        type="button"
        class="turn"
        :title="t('kitchen.guide.rotateVideo')"
        :aria-label="t('kitchen.guide.rotateVideo')"
        @click="turns = (turns + 1) % 4"
      >
        <el-icon><RefreshRight /></el-icon>
      </button>
    </div>
    <div v-if="turns" class="video-controls">
      <button type="button" :aria-label="t(playing ? 'kitchen.guide.pauseVideo' : 'kitchen.guide.playVideo')" @click="toggle">
        <el-icon><VideoPause v-if="playing" /><VideoPlay v-else /></el-icon>
      </button>
      <input
        type="range"
        min="0"
        :max="duration"
        step="0.1"
        :value="position"
        :disabled="!duration"
        :aria-label="t('kitchen.guide.videoProgress')"
        @input="player.currentTime = $event.target.valueAsNumber"
      />
      <span>{{ clockText(Math.floor(position)) }}</span>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { RefreshRight, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import { clockText } from './recipeSteps'

// 个别浏览器会忽略手机录制的方向标记。只转画面，保留播放器和播放位置，控件仍然正向。
defineProps({ src: { type: String, required: true } })
const turns = defineModel({ type: Number, default: 0 })
const emit = defineEmits(['error'])
const { t } = useI18n()
const player = ref(null)
const position = ref(0)
const duration = ref(0)
const playing = ref(false)

async function toggle() {
  const video = player.value
  if (!video.paused) return video.pause()
  try {
    await video.play()
  } catch (e) {
    if (e.name !== 'AbortError') emit('error')
  }
}
</script>

<style scoped>
.step-video {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-width: 0;
  background: var(--color-bg);
  border-radius: 18px;
}
.frame {
  position: relative;
  flex: 1;
  min-height: 0;
  container-type: size;
  overflow: hidden;
}
video {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}
.rotated video {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%) rotate(var(--angle));
}
video.sideways {
  width: 100cqh;
  height: 100cqw;
}
.step-video button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  width: 44px;
  height: 44px;
  flex: none;
  border: none;
  border-radius: 50%;
  font-size: 23px;
  background: transparent;
  color: inherit;
  cursor: pointer;
  touch-action: manipulation;
}
.step-video .turn {
  position: absolute;
  left: 8px;
  top: 8px;
  color: var(--color-text);
  background: var(--color-card);
}
.video-controls {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-right: 10px;
  color: var(--leaf-ink);
  font-variant-numeric: tabular-nums;
}
.video-controls input {
  flex: 1;
  min-width: 0;
  height: 42px;
  accent-color: var(--leaf-ink);
}
</style>
