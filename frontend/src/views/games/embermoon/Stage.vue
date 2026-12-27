<template>
  <div ref="stage" class="em-stage" @pointerdown="game?.unlock()" @contextmenu.prevent>
    <div class="em-surround" aria-hidden="true"><img :src="moon" alt="" /></div>
    <div v-if="!mode" class="em-heading">
      <strong>{{ t('title') }}</strong>
      <p>{{ t('goals.' + goal) }}</p>
    </div>
    <div class="em-frame">
      <canvas ref="canvas" tabindex="0" role="application" :aria-label="t('title')" />
      <div class="em-area" :class="{ 'em-boss': hud.boss }">
        <span>{{ hud.boss ? t('boss') : t('room.' + hud.room) }}</span>
        <div v-if="hud.boss" class="em-bar"><i :style="{ width: hud.boss * 100 + '%' }" /></div>
        <svg v-else viewBox="0 0 220 16" aria-hidden="true">
          <path d="M1 7L91 6L101 8L91 9ZM219 7L129 6L119 8L129 9ZM110 0L114 7L110 15L106 7ZM97 2L105 6L102 7ZM123 2L115 6L118 7Z" />
        </svg>
      </div>
      <div class="em-tools" :inert="!!mode">
        <button v-for="name in tools" :key="name" type="button" :title="t(name)" :aria-label="t(name)" @click="action(name)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="icons[name]" /></svg>
        </button>
      </div>
      <div v-if="notice && !mode" class="em-notice" role="status">{{ t(notice) }} {{ notice === 'shard' ? hud.shards + ' / 6' : '' }}</div>
      <button v-if="hud.hint && !mode" class="em-prompt" type="button" @click="interact">
        <kbd v-if="['save', 'enter'].includes(hud.hint)">E</kbd>
        {{ t({ wing: 'needWing', dash: 'needDash' }[hud.hint] || hud.hint) }}
      </button>
      <div class="em-guide">
        <span v-for="group in guide" :key="group[0]">
          <kbd v-for="code in group.slice(1)" :key="code">{{ code }}</kbd
          >{{ t(group[0]) }}
        </span>
      </div>
      <div v-if="mode" class="em-veil" @click.self="dismiss">
        <section class="em-panel" role="dialog" aria-modal="true" :aria-label="t(heading)">
          <div class="em-scroll">
            <div class="em-ornament" aria-hidden="true">
              <svg viewBox="0 0 160 42">
                <path
                  d="M1 25L50 23Q68 23 71 33Q66 26 49 26ZM159 25L110 23Q92 23 89 33Q94 26 111 26ZM80 4A16 16 0 1 0 94 27A14 14 0 1 1 80 4ZM87 4L89 13L96 15L89 17L87 25L85 17L78 15L85 13Z"
                />
              </svg>
            </div>
            <h2>{{ t(heading) }}</h2>
            <template v-if="mode === 'map'">
              <div class="em-map">
                <div
                  v-for="(room, id) in ROOMS"
                  :key="id"
                  class="em-room"
                  :class="{ 'em-known': hud.visited.includes(id), 'em-current': hud.room === id }"
                  :style="{ gridArea: room.map[1] + 1 + ' / ' + (room.map[0] + 1) }"
                >
                  <span :aria-label="hud.visited.includes(id) ? undefined : t('unknown')">{{
                    hud.visited.includes(id) ? t('room.' + id) : '···'
                  }}</span>
                  <i v-if="id === hud.checkpoint" :title="t('lamp')">♢</i>
                  <b v-if="id === hud.room" :title="t('here')">◆</b>
                </div>
              </div>
              <p class="em-legend">◆ {{ t('here') }}&emsp;♢ {{ t('lamp') }}&emsp;· {{ t('shards') }} {{ hud.shards }} / 6</p>
              <p>{{ t('goals.' + goal) }}</p>
            </template>
            <template v-else-if="mode === 'pause'">
              <p class="em-objective">{{ t('goals.' + goal) }}</p>
              <div class="em-keys">
                <span v-for="group in guide" :key="group[0]">
                  <kbd v-for="code in group.slice(1)" :key="code">{{ code }}</kbd
                  >{{ t(group[0]) }}
                </span>
              </div>
              <p>{{ t('tips') }}</p>
              <p class="em-legend">{{ t('auto') }}</p>
            </template>
            <template v-else-if="mode === 'victory'">
              <p>{{ t('ending') }}</p>
              <p class="em-legend">{{ t('shards') }}&emsp;{{ hud.shards }} / 6</p>
            </template>
            <p v-else-if="mode === 'dash' || mode === 'wing'">
              <kbd>{{ mode === 'dash' ? 'Shift' : 'Space' }}</kbd
              >{{ t(mode + 'Text') }}
            </p>
            <div class="em-buttons">
              <button v-if="mode === 'pause' || mode === 'victory'" type="button" @click="game.setMode('reset')">{{ t('restart') }}</button>
              <button v-if="mode === 'pause'" type="button" @click="game.setMode('map')">{{ t('map') }}</button>
              <button v-if="mode === 'reset'" type="button" @click="game.restart()">{{ t('restart') }}</button>
              <button v-if="mode !== 'victory'" type="button" class="em-primary" @click="dismiss">
                {{ t(mode === 'reset' ? 'cancel' : 'resume') }}
              </button>
            </div>
          </div>
        </section>
      </div>
    </div>
    <div v-if="!mode" class="em-touch">
      <button
        v-for="name in touchKeys"
        :key="name"
        :class="'em-' + name"
        type="button"
        :aria-label="t(name)"
        @pointerdown.prevent="press($event, name)"
        @pointerup="release"
        @lostpointercapture="release"
        @pointercancel="release"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="icons[name]" /></svg>
      </button>
    </div>
    <span v-if="!mode" class="em-rotate">{{ t('rotate') }}</span>
  </div>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { gameMuted, toggleGameMuted } from '@/utils/games/gameSound'
import moon from '@/assets/games/embermoon/moon.webp'
import { ROOMS } from './world.js'
import { runGame } from './play.js'
import { messages } from './text.js'

const props = defineProps({ storageKey: { type: String, required: true }, standalone: Boolean, suspended: Boolean })
const { t } = useI18n({ useScope: 'local', messages, fallbackLocale: 'zh-CN' })
const icons = {
  map: 'M2 5l7-3 6 3 7-3v17l-7 3-6-3-7 3z M9 2v17 M15 5v17',
  pause: 'M7 4h3v16H7z M15 4h3v16h-3z',
  full: 'M3 9V3h6 M15 3h6v6 M21 15v6h-6 M9 21H3v-6',
  sound: 'M3 9h4l5-5v16l-5-5H3z M16 8q4 4 0 8 M19 4q8 8 0 16',
  muted: 'M3 9h4l5-5v16l-5-5H3z M16 9l6 6 M16 15l6-6',
  left: 'M16 4l-9 8 9 8',
  right: 'M8 4l9 8-9 8',
  jump: 'M12 20V4m-8 8 8-8 8 8',
  attack: 'M3 21l5-5m-4-4 8 8m-5-6L17 4l5-2-2 6-10 9',
  dash: 'M4 5l7 7-7 7m9-14 7 7-7 7',
  interact: 'M20 5v10H4m5 5-5-5 5-5',
}
const stage = ref(null),
  canvas = ref(null)
const mode = ref(''),
  notice = ref(''),
  hud = shallowRef({ room: 0 })
let game
const heading = computed(() => ({ pause: 'menu', wing: 'wingGet', dash: 'dashGet' })[mode.value] || mode.value)
const tools = computed(() => (props.standalone ? ['map', gameMuted.value ? 'muted' : 'sound', 'full', 'pause'] : ['map', 'pause']))
const guide = computed(() => [
  ['move', 'A', 'D'],
  ['jump', 'Space'],
  ['attack', 'J'],
  ...(hud.value.dash ? [['dash', 'Shift']] : []),
  ['interact', 'E'],
  ['map', 'M'],
])
const touchKeys = computed(() => [
  'left',
  'right',
  ...(hud.value.dash ? ['dash'] : []),
  'attack',
  'jump',
  ...(hud.value.hint ? ['interact'] : []),
])
const goal = computed(() => {
  const { room, wing, dash } = hud.value
  if (room >= 4) return room
  if (room === 3) return dash ? 3 : 2
  return wing ? 1 : 0
})
function action(name) {
  if (name === 'full') {
    if (document.fullscreenElement) document.exitFullscreen().catch(() => {})
    else stage.value.requestFullscreen?.().catch(() => {})
  } else if (name === 'sound' || name === 'muted') toggleGameMuted()
  else game.toggle(name)
  canvas.value.focus({ preventScroll: true })
}
function dismiss() {
  if (mode.value === 'victory') return
  game.setMode(mode.value === 'reset' ? (hud.value.won ? 'victory' : 'pause') : '')
}
function interact() {
  game.press('use', 'interact')
  game.release('use')
  canvas.value.focus({ preventScroll: true })
}
function press(e, name) {
  e.currentTarget.setPointerCapture(e.pointerId)
  game.press(e.pointerId, name)
}
function release(e) {
  game.release(e.pointerId)
}
onMounted(() => {
  game = runGame(canvas.value, props.storageKey, {
    mode: (m) => {
      mode.value = m
    },
    hud: (v) => {
      hud.value = v
    },
    notice: (n) => {
      notice.value = n
    },
  })
  game.mute(gameMuted.value)
  game.suspendForRules(props.suspended)
})
watch(
  () => props.suspended,
  (value) => game?.suspendForRules(value),
)
watch(gameMuted, (val) => game?.mute(val))
onBeforeUnmount(() => game?.destroy())
</script>

<style scoped src="./stage.css"></style>
