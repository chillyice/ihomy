import { computed, inject, onBeforeUnmount, onMounted, provide, reactive, ref, watch } from 'vue'
import { gameMuted } from '@/utils/games/gameSound'
import { createHomesteadAudio, readSoundSettings, saveSoundSettings, sceneFor } from './homesteadAudio'
import { battleCue, rewardCue } from './homesteadEffects'

const soundKey = Symbol('homestead-sound')
function localNight() {
  const hour = new Date().getHours()
  return hour >= 19 || hour < 6
}

export function provideHomesteadAudio({ shellEl, pane, activeSkill, activity, otherMusic }) {
  const settings = reactive(readSoundSettings())
  const state = ref('waiting')
  const night = ref(localNight())
  const hidden = ref(document.hidden)
  const fight = ref('')
  const scene = computed(
    () => fight.value || sceneFor(pane.value, activeSkill.value, activity.value?.paused ? null : activity.value?.skill, night.value),
  )
  const song = computed(() => (settings.song === 'auto' ? scene.value : settings.song))
  const music = computed(() => (!gameMuted.value && !hidden.value && !otherMusic.value && settings.music ? settings.musicVolume : 0))
  const effects = computed(() => (!gameMuted.value && !hidden.value && settings.effects ? settings.effectsVolume : 0))
  const engine = createHomesteadAudio((value) => {
    state.value = value
  })
  watch(settings, saveSoundSettings)
  watch([song, music, effects], ([id, score, sfx]) => engine.mix(id, score, sfx), { immediate: true, flush: 'sync' })

  // 只接受小院内的交互。离开后暂停调度，不在后台补播战斗和离线收益。
  function unlock() {
    if (state.value !== 'playing' && (music.value || effects.value)) engine.activate()
  }
  function visibility() {
    night.value = localNight()
    hidden.value = document.hidden
  }
  function hide() {
    hidden.value = true
  }
  let clock
  let root
  onMounted(() => {
    root = shellEl.value?.pageEl
    for (const evt of ['pointerup', 'keydown', 'click']) root?.addEventListener(evt, unlock, true)
    document.addEventListener('visibilitychange', visibility)
    window.addEventListener('pagehide', hide)
    window.addEventListener('pageshow', visibility)
    clock = setInterval(() => {
      night.value = localNight()
    }, 60000)
  })
  onBeforeUnmount(() => {
    clearInterval(clock)
    for (const evt of ['pointerup', 'keydown', 'click']) root?.removeEventListener(evt, unlock, true)
    document.removeEventListener('visibilitychange', visibility)
    window.removeEventListener('pagehide', hide)
    window.removeEventListener('pageshow', visibility)
    engine.dispose()
  })

  let stage
  const workEnabled = computed(() => !!effects.value && !fight.value)
  const api = {
    settings,
    scene,
    song,
    state,
    otherMusic,
    unlock,
    workEnabled,
    sample: () => engine.effect('finish'),
    work(skill) {
      if (workEnabled.value) engine.effect(skill, true)
    },
    reward(before, after) {
      if (effects.value) engine.effect(rewardCue(before, after))
    },
    stage(owner, value) {
      if (value) stage = owner
      if (stage === owner) fight.value = value
    },
    combat(frame, skill, pulse, attackType, style) {
      engine.effect(battleCue(frame, skill, pulse, attackType, style))
    },
  }
  provide(soundKey, api)
  return api
}

export const useHomesteadAudio = () => inject(soundKey, null)

// 常规山场和奇境复用舞台。仅在回放可见时接管配乐，详情弹窗不重启乐曲。
export function useBattleAudio(wave, finished) {
  const audio = useHomesteadAudio()
  if (!audio) return null
  const owner = Symbol('stage')
  watch(
    [wave, finished],
    ([current, done]) => {
      const boss = current?.boss || current?.foes?.some((foe) => foe.boss)
      audio.stage(owner, !done && current ? (boss ? 'boss' : 'battle') : '')
    },
    { immediate: true },
  )
  onBeforeUnmount(() => audio.stage(owner, ''))
  return audio
}
